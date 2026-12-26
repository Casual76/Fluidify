//! What appending many tracks to a playlist has to respect, apart from the
//! network so it can be tested on its own:
//! `rustc --edition 2021 --test native/src/playlist_add_rules.rs`.
//!
//! L5 (a whole album or playlist into another playlist): the tracks go in
//! chunks, one change per chunk, sent once. One song alone is a chunk of one.
//! An append is not idempotent on Spotify's side (see `playlists.rs`, "Exactly
//! one attempt"), so whether a chunk went in is read from the evidence rather
//! than assumed, and a chunk whose outcome is unknown is never sent again blind.

/// How many tracks one change carries: Spotify's own clients add at most a
/// hundred at a time, and so did the Web API's endpoint.
pub const CHUNK: usize = 100;

/// What the evidence says about one chunk.
#[derive(Debug, PartialEq, Eq, Clone, Copy)]
pub enum Outcome {
    /// It is in the playlist.
    Applied,
    /// It is certainly not.
    NotApplied,
    /// Nothing that can be read says either way.
    Unknown,
}

/// A window of a playlist's rows, as the access point hands one back.
pub struct Window<'a> {
    /// The index of the first row in [items].
    pub pos: usize,
    /// Whether rows were left out after the window.
    pub truncated: bool,
    pub items: Vec<&'a str>,
}

impl Window<'_> {
    /// Whether rows `start..start + n` are all inside the window and equal
    /// `chunk`, in order. `None` when the window does not cover them.
    fn holds_at(&self, start: usize, chunk: &[&str]) -> Option<bool> {
        let end = start.checked_add(chunk.len())?;
        if start < self.pos || end > self.pos + self.items.len() {
            return None;
        }
        Some(self.items[start - self.pos..end - self.pos] == *chunk)
    }

    /// Where the last run of rows equal to `chunk` starts, in the whole list.
    fn last_of(&self, chunk: &[&str]) -> Option<usize> {
        self.items.windows(chunk.len()).rposition(|rows| rows == chunk).map(|at| self.pos + at)
    }

    /// The whole list, from its first row and with nothing left out.
    fn is_whole(&self) -> bool {
        self.pos == 0 && !self.truncated
    }
}

/// What an answer to a change, or a fresh reading, shows of the list.
pub struct Seen<'a> {
    /// It is at the very revision the change was made from.
    pub same_revision: bool,
    pub len: Option<usize>,
    pub window: Option<Window<'a>>,
}

impl<'a> Seen<'a> {
    /// Every row there is, or nothing.
    pub fn whole(&self) -> Option<&Window<'a>> {
        self.window
            .as_ref()
            .filter(|window| window.is_whole() && self.len.unwrap_or(window.items.len()) == window.items.len())
    }
}

/// Whether `chunk`, appended once to a list that had `head_len` rows, is in the
/// list as it was `seen` afterwards.
///
/// The rows speak first: the chunk where it should have landed, or further down
/// when somebody else's came before it. Then the length, but only where the rows
/// say nothing: one row more can be another person's, and a list as long as it
/// was can hold the chunk and miss as many rows above it. What was in the list
/// already is no proof of anything. Anything else is unknown, and an unknown
/// chunk is never sent again.
pub fn standing(head_len: usize, chunk: &[&str], seen: &Seen) -> Outcome {
    if chunk.is_empty() {
        return Outcome::Applied;
    }
    let landed = seen.window.as_ref().and_then(|window| window.holds_at(head_len, chunk));
    if landed == Some(true) || landed.is_none() && seen.len == Some(head_len + chunk.len()) {
        return Outcome::Applied;
    }
    if seen.same_revision {
        return Outcome::NotApplied;
    }
    if let Some(window) = seen.whole() {
        return match window.last_of(chunk) {
            Some(at) if at >= head_len => Outcome::Applied,
            // There, but higher up: from before, or slid by rows taken out above it.
            Some(_) => Outcome::Unknown,
            None => Outcome::NotApplied,
        };
    }
    if seen.len == Some(head_len) {
        let slid = match head_len.checked_sub(chunk.len()) {
            Some(tail) => seen.window.as_ref().and_then(|window| window.holds_at(tail, chunk)),
            None => Some(false), // too short to hold it at all
        };
        if slid == Some(false) {
            return Outcome::NotApplied;
        }
    }
    Outcome::Unknown
}

/// [`standing`], asked again some time after nobody answered for `chunk`: when
/// the listener has it carry on, and it is sent again unless it is there.
///
/// Others have had the time to change the list, so less counts as a proof. In:
/// only when the rows themselves show it. Not in: when the list is still at the
/// revision it was sent to, or when it changed and not even a part of the chunk
/// is where it would be. Between the two there is no telling, and it is not sent.
pub fn later(head_len: usize, chunk: &[&str], seen: &Seen) -> Outcome {
    let window = seen.window.as_ref();
    match standing(head_len, chunk, seen) {
        Outcome::Applied if chunk.is_empty() => Outcome::Applied,
        Outcome::Applied => match window.and_then(|window| window.last_of(chunk)) {
            Some(at) if at >= head_len => Outcome::Applied,
            _ => Outcome::Unknown,
        },
        Outcome::NotApplied if !seen.same_revision => {
            let from = head_len.saturating_sub(chunk.len());
            let some_of_it = window.is_some_and(|window| {
                window.items.iter().enumerate().any(|(index, row)| window.pos + index >= from && chunk.contains(row))
            });
            if some_of_it { Outcome::Unknown } else { Outcome::NotApplied }
        }
        outcome => outcome,
    }
}

/// The list a chunk nobody answered for was sent to. The app keeps it as it is
/// written, and hands it back when the listener has the append carry on.
#[derive(Debug, PartialEq, Eq, Clone)]
pub struct Mark {
    pub head_len: usize,
    pub revision: Vec<u8>,
}

impl Mark {
    pub fn read(text: &str) -> Option<Mark> {
        let (head_len, hex) = text.split_once('-')?;
        if hex.is_empty() || hex.len() % 2 != 0 || !hex.is_ascii() {
            return None;
        }
        let bytes = (0..hex.len()).step_by(2).map(|at| u8::from_str_radix(&hex[at..at + 2], 16).ok());
        let revision = bytes.collect::<Option<Vec<u8>>>()?;
        Some(Mark { head_len: head_len.parse().ok()?, revision })
    }
}

impl std::fmt::Display for Mark {
    fn fmt(&self, out: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        write!(out, "{}-", self.head_len)?;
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
    /// It was looked for later, in a list changed too much to tell.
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
            Stopped::Lost => "the playlist has changed too much to tell whether the songs went in".into(),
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

    /// The list as an answer shows it: `items` from `pos`, of `len` rows.
    fn seen<'a>(len: Option<usize>, pos: usize, truncated: bool, items: &[&'a str]) -> Seen<'a> {
        Seen { same_revision: false, len, window: Some(Window { pos, truncated, items: items.to_vec() }) }
    }

    #[test]
    fn the_new_length_confirms_a_chunk_the_rows_say_nothing_of() {
        assert_eq!(standing(3, &["a", "b"], &Seen { same_revision: false, len: Some(5), window: None }), Outcome::Applied);
        assert_eq!(standing(500, &["a"], &seen(Some(501), 0, true, &["x", "y"])), Outcome::Applied);
    }

    #[test]
    fn the_rows_where_the_chunk_landed_confirm_it() {
        assert_eq!(standing(2, &["a", "b"], &seen(None, 0, false, &["x", "y", "a", "b"])), Outcome::Applied);
        // A window further down the list, as a long playlist comes back.
        assert_eq!(standing(201, &["a", "b"], &seen(None, 200, true, &["z", "a", "b"])), Outcome::Applied);
        // Somebody else's song came just before.
        assert_eq!(standing(2, &["a"], &seen(Some(4), 0, false, &["x", "y", "q", "a"])), Outcome::Applied);
    }

    #[test]
    fn a_whole_list_without_the_chunk_was_not_changed() {
        assert_eq!(standing(2, &["a"], &seen(Some(2), 0, false, &["x", "y"])), Outcome::NotApplied);
        assert_eq!(standing(2, &["a"], &seen(None, 0, false, &["x", "y"])), Outcome::NotApplied);
    }

    #[test]
    fn a_song_that_was_there_already_does_not_confirm_another() {
        // [a], a added, and [a] back: it used to be taken for added.
        let unchanged = Seen { same_revision: true, ..seen(Some(1), 0, false, &["a"]) };
        assert_eq!(standing(1, &["a"], &unchanged), Outcome::NotApplied);
        assert_eq!(standing(1, &["a"], &seen(Some(1), 0, false, &["a"])), Outcome::Unknown);
        assert_eq!(standing(1, &["a"], &seen(Some(2), 0, false, &["a", "a"])), Outcome::Applied);
    }

    #[test]
    fn an_answer_that_says_nothing_confirms_nothing() {
        assert_eq!(standing(500, &["a"], &seen(Some(523), 0, true, &["x", "y"])), Outcome::Unknown);
        assert_eq!(standing(500, &["a"], &Seen { same_revision: false, len: None, window: None }), Outcome::Unknown);
    }

    #[test]
    fn one_row_more_that_is_another_is_not_the_chunk() {
        // [A, B, C], x sent, and [A, B, C, Y] back.
        assert_eq!(standing(3, &["x"], &seen(Some(4), 0, false, &["A", "B", "C", "Y"])), Outcome::NotApplied);
        assert_eq!(standing(300, &["x"], &seen(Some(301), 299, false, &["C", "Y"])), Outcome::Unknown);
    }

    #[test]
    fn a_list_as_long_as_it_was_can_still_hold_the_chunk() {
        // [A, B, C], x sent and in, A taken out by somebody else: [B, C, x].
        assert_eq!(standing(3, &["x"], &seen(Some(3), 0, false, &["B", "C", "x"])), Outcome::Unknown);
        assert_eq!(standing(300, &["x"], &seen(Some(300), 299, false, &["x"])), Outcome::Unknown);
        assert_eq!(standing(300, &["x"], &Seen { same_revision: false, len: Some(300), window: None }), Outcome::Unknown);
        // And one whose end is another did not take it.
        assert_eq!(standing(300, &["x"], &seen(Some(300), 299, false, &["C"])), Outcome::NotApplied);
    }

    #[test]
    fn a_list_changed_by_someone_else_is_unknown() {
        // Two rows more, but not ours: sending again could double ours.
        assert_eq!(standing(3, &["a", "b"], &seen(Some(5), 3, false, &["q", "r"])), Outcome::Unknown);
        assert_eq!(standing(3, &["a", "b"], &Seen { same_revision: false, len: Some(4), window: None }), Outcome::Unknown);
    }

    #[test]
    fn a_chunk_that_went_in_unheard_is_found_later() {
        // The answer was lost, and "Continue" pressed when the network is back.
        assert_eq!(later(2, &["a", "b"], &seen(Some(4), 0, false, &["x", "y", "a", "b"])), Outcome::Applied);
        assert_eq!(later(200, &["a", "b"], &seen(Some(203), 198, false, &["x", "y", "a", "b", "z"])), Outcome::Applied);
        // Only its length is seen: two more rows can be anybody's by now.
        assert_eq!(later(200, &["a", "b"], &Seen { same_revision: false, len: Some(202), window: None }), Outcome::Unknown);
    }

    #[test]
    fn a_chunk_that_never_got_there_can_be_sent_later() {
        let unchanged = Seen { same_revision: true, ..seen(Some(2), 0, false, &["x", "y"]) };
        assert_eq!(later(2, &["a", "b"], &unchanged), Outcome::NotApplied);
        // The list was given another name, or lost another song, meanwhile.
        assert_eq!(later(2, &["a", "b"], &seen(Some(2), 0, false, &["x", "y"])), Outcome::NotApplied);
        assert_eq!(later(2, &["a", "b"], &seen(Some(1), 0, false, &["y"])), Outcome::NotApplied);
        assert_eq!(later(300, &["a"], &seen(Some(300), 299, false, &["y"])), Outcome::NotApplied);
    }

    #[test]
    fn a_chunk_found_in_pieces_is_not_sent_again() {
        // In, and one of its songs taken out since; or slid up by a row taken out above it.
        assert_eq!(later(2, &["a", "b"], &seen(Some(3), 0, false, &["x", "y", "b"])), Outcome::Unknown);
        assert_eq!(later(2, &["a", "b"], &seen(Some(3), 0, false, &["y", "a", "b"])), Outcome::Unknown);
        assert_eq!(later(300, &["a", "b"], &seen(Some(300), 298, false, &["y", "b"])), Outcome::Unknown);
    }

    #[test]
    fn a_mark_comes_back_as_it_was_written() {
        let mark = Mark { head_len: 512, revision: vec![0, 0, 1, 0xfe] };
        assert_eq!(mark.to_string(), "512-000001fe");
        assert_eq!(Mark::read("512-000001fe"), Some(mark.clone()));
        for bad in ["", "512", "512-", "x-00", "512-0", "512-zz", "512-é"] {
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
