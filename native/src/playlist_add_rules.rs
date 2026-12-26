//! What appending many tracks to a playlist has to respect, apart from the
//! network so it can be tested on its own:
//! `rustc --edition 2021 --test native/src/playlist_add_rules.rs`.
//!
//! L5 (a whole album or playlist into another playlist): the tracks go in
//! chunks, one change per chunk, sent once. One song alone is a chunk of one.
//! An append is not idempotent on Spotify's side (see `playlists.rs`, "Exactly
//! one attempt"), so whether a chunk went in is read from the rows rather than
//! assumed, and a chunk whose outcome is unknown is never sent again blind.
//!
//! In doubt the append stops and says so. There is no guessing from the length
//! alone, nor from a list that somebody else has changed meanwhile.

/// How many tracks one change carries: Spotify's own clients add at most a
/// hundred at a time, and so did the Web API's endpoint.
pub const CHUNK: usize = 100;

/// The rows `start..start + n`, when all of them are among `items`, which start at `pos`.
fn at<'a, 'b>(start: usize, n: usize, pos: usize, items: &'a [&'b str]) -> Option<&'a [&'b str]> {
    let from = start.checked_sub(pos)?;
    items.get(from..from.checked_add(n)?)
}

/// Whether `chunk`, sent to the end of a list of `place` rows, is seen there: in
/// its place, and with nothing else come or gone.
pub fn landed(place: usize, chunk: &[&str], length: Option<usize>, pos: usize, items: &[&str]) -> bool {
    length == place.checked_add(chunk.len()) && at(place, chunk.len(), pos, items) == Some(chunk)
}

/// Where `chunk` will be told by, once sent to the end of a list of `length`
/// rows: `None` when these are its last rows already, or when those are not
/// among `items` and may be. Then a list pushed down by somebody else's songs
/// shows them in that place just as well.
pub fn place(length: usize, chunk: &[&str], pos: usize, items: &[&str]) -> Option<usize> {
    let Some(last) = length.checked_sub(chunk.len()) else { return Some(length) };
    at(last, chunk.len(), pos, items).filter(|end| *end != chunk).map(|_| length)
}

/// The list a chunk nobody answered for was sent to, and its [`place`] there.
/// The app keeps it as it is written, and hands it back when the listener has
/// the append carry on.
#[derive(Debug, PartialEq, Eq, Clone)]
pub struct Mark {
    pub place: Option<usize>,
    pub revision: Vec<u8>,
}

impl Mark {
    /// Whether the chunk can be sent again to the list at `revision`: only to
    /// the very one it was sent to, which then never took it. Any other has been
    /// changed since, by the chunk or by somebody, and rows that are not where
    /// they would be do not say by whom.
    pub fn never_arrived(&self, revision: &[u8]) -> bool {
        self.revision == revision
    }

    pub fn read(text: &str) -> Option<Mark> {
        let (place, hex) = text.split_once('-')?;
        if hex.is_empty() || hex.len() % 2 != 0 || !hex.is_ascii() {
            return None;
        }
        let bytes = (0..hex.len()).step_by(2).map(|at| u8::from_str_radix(&hex[at..at + 2], 16).ok());
        let revision = bytes.collect::<Option<Vec<u8>>>()?;
        Some(Mark { place: if place == "x" { None } else { Some(place.parse().ok()?) }, revision })
    }
}

impl std::fmt::Display for Mark {
    fn fmt(&self, out: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self.place {
            Some(place) => write!(out, "{place}-")?,
            None => write!(out, "x-")?,
        }
        self.revision.iter().try_for_each(|byte| write!(out, "{byte:02x}"))
    }
}

/// Why a chunk is not confirmed in.
#[derive(Debug, PartialEq, Eq)]
pub enum Stopped {
    /// Certainly not in. The reason starts with `unsent:` or `refused:`.
    Out(String),
    /// It was sent and nobody said how it went. It can be looked for later.
    Doubt(Mark, String),
    /// It was looked for later, in a list changed since, and is not to be told.
    Lost,
}

impl Stopped {
    pub fn unsent(reason: String) -> Self {
        Stopped::Out(format!("unsent: {reason}"))
    }

    /// As the app reads it: `WriteFailure`, and `PartialAdd` for the mark.
    pub fn error(self) -> String {
        match self {
            Stopped::Out(reason) => reason,
            Stopped::Doubt(mark, reason) => format!("doubt:{mark}:{reason}"),
            Stopped::Lost => "the playlist has changed since, and does not tell whether the songs went in".into(),
        }
    }
}

/// Whether an HTTP answer to a change is Spotify's own no, with nothing done. A
/// server error is not, and neither is a request it gave up on: the change may
/// have gone in before either.
pub fn refused(status: u16) -> bool {
    (400..500).contains(&status) && status != 408 && status != 499
}

/// The error a partly done append reports: how many tracks are confirmed in,
/// so the app can say so and carry on from there. `reason` is what is known of
/// the ones after them ([`Stopped::error`]). Read back by
/// `NativeBridge.addTracksToPlaylist`.
pub fn partial_error(added: usize, reason: &str) -> String {
    format!("added:{added}:{reason}")
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn the_rows_where_the_chunk_landed_confirm_it() {
        assert!(landed(2, &["a", "b"], Some(4), 0, &["x", "y", "a", "b"]));
        // A window further down the list, as a long playlist comes back.
        assert!(landed(201, &["a", "b"], Some(203), 200, &["z", "a", "b"]));
        // An ordinary song put twice, one after the other, in an answer to it.
        assert!(landed(1, &["a"], Some(2), 0, &["a", "a"]));
    }

    #[test]
    fn a_length_with_no_rows_to_it_confirms_nothing() {
        // One row more, and only the top of the list to see: it can be another person's.
        assert!(!landed(500, &["a"], Some(501), 0, &["x", "y"]));
        assert!(!landed(3, &["a", "b"], Some(5), 0, &[]));
        // [A, B, C], x sent, and [A, B, C, Y] back.
        assert!(!landed(3, &["x"], Some(4), 0, &["A", "B", "C", "Y"]));
        assert!(!landed(2, &["a", "b"], None, 0, &["x", "y", "a", "b"]));
    }

    #[test]
    fn a_song_that_was_there_already_does_not_confirm_another() {
        assert!(!landed(1, &["a"], Some(1), 0, &["a"]));
        // [A, B, C], x in and A taken out by somebody else: not to be told.
        assert!(!landed(3, &["x"], Some(3), 0, &["B", "C", "x"]));
        assert!(!landed(2, &["a"], Some(4), 0, &["x", "y", "a", "q"]));
    }

    #[test]
    fn songs_pushed_down_by_others_are_not_taken_for_the_ones_sent() {
        // [P, Q, A, B] and [A, B] sent, which never got there. Somebody else put
        // two songs on top: [X, Y, P, Q, A, B] has A and B just where the ones
        // sent would be. So with A and B at the end already there is no place to
        // tell them by, and a lost answer stays a doubt.
        assert!(landed(4, &["A", "B"], Some(6), 0, &["X", "Y", "P", "Q", "A", "B"]));
        assert_eq!(place(4, &["A", "B"], 0, &["P", "Q", "A", "B"]), None);
        assert_eq!(place(4, &["A", "B"], 0, &["A", "B", "P", "Q"]), Some(4));
        assert_eq!(place(1, &["A", "B"], 0, &["B"]), Some(1));
        assert_eq!(place(0, &["A"], 0, &[]), Some(0));
    }

    #[test]
    fn an_end_that_was_not_seen_is_not_another_end() {
        // The top of a list of four, as a long one comes: [A, B] may be under it.
        assert_eq!(place(4, &["A", "B"], 0, &["P", "Q"]), None);
        assert_eq!(place(4, &["A", "B"], 0, &["P", "Q", "A"]), None);
        assert_eq!(place(4, &["A", "B"], 0, &[]), None);
        assert_eq!(place(4, &["A", "B"], 2, &["R", "S"]), Some(4));
    }

    #[test]
    fn only_the_list_it_was_sent_to_says_that_a_chunk_never_arrived() {
        // The list is read at r1, which has the hundred songs, and the rows come
        // from a reading that is still at r0, which has not. It is r1 they would
        // be sent to again: the rows have no say in it.
        let mark = Mark { place: Some(500), revision: b"r0".to_vec() };
        assert!(!mark.never_arrived(b"r1"));
        assert!(mark.never_arrived(b"r0"));
        // Nor do songs found in pieces, or higher up, or not at all.
        assert!(!landed(5, &["A", "B"], Some(7), 0, &["A", "1", "B", "2", "3", "4", "5"]));
        assert!(!landed(2, &["a", "b"], Some(3), 0, &["x", "y", "b"]));
    }

    #[test]
    fn a_mark_comes_back_as_it_was_written() {
        let mark = Mark { place: Some(512), revision: vec![0, 0, 1, 0xfe] };
        assert_eq!(mark.to_string(), "512-000001fe");
        assert_eq!(Mark::read("512-000001fe"), Some(mark.clone()));
        let unplaced = Mark { place: None, ..mark.clone() };
        assert_eq!(unplaced.to_string(), "x-000001fe");
        assert_eq!(Mark::read("x-000001fe"), Some(unplaced));
        for bad in ["", "512", "512-", "y-00", "512-0", "512-zz", "512-é"] {
            assert_eq!(Mark::read(bad), None, "{bad}");
        }
        assert_eq!(Stopped::Doubt(mark, "timed out".into()).error(), "doubt:512-000001fe:timed out");
        assert_eq!(Stopped::unsent("no network".into()).error(), "unsent: no network");
    }

    #[test]
    fn only_a_no_is_a_no() {
        for no in [400, 401, 403, 404, 409, 429] {
            assert!(refused(no), "{no}");
        }
        for maybe in [200, 408, 499, 500, 502, 503, 504] {
            assert!(!refused(maybe), "{maybe}");
        }
    }

    #[test]
    fn the_partial_error_carries_the_count() {
        assert_eq!(partial_error(200, "refused"), "added:200:refused");
    }
}
