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
    let whole = seen.window.as_ref().filter(|window| window.is_whole() && seen.len.unwrap_or(window.items.len()) == window.items.len());
    if let Some(window) = whole {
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

/// Whether an HTTP answer to a change is Spotify's own no, with nothing done. A
/// server error is not, and neither is a request it gave up on: the change may
/// have gone in before either.
pub fn refused(status: u16) -> bool {
    (400..500).contains(&status) && status != 408 && status != 499
}

/// The error a partly done append reports: how many tracks are confirmed in,
/// so the app can say so and carry on from there. Read back by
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
