//! What appending many tracks to a playlist has to respect, apart from the
//! network so it can be tested on its own:
//! `rustc --edition 2021 --test native/src/playlist_add_rules.rs`.
//!
//! L5 (a whole album or playlist into another playlist): the tracks go in
//! chunks, one change per chunk, sent once. An append is not idempotent on
//! Spotify's side (see `playlists.rs`, "Exactly one attempt"), so whether a
//! chunk went in is read from the evidence rather than assumed, and a chunk
//! whose outcome is unknown is never sent again blind.

/// How many tracks one change carries: Spotify's own clients add at most a
/// hundred at a time, and so did the Web API's endpoint.
pub const CHUNK: usize = 100;

/// What the evidence says about one chunk.
#[derive(Debug, PartialEq, Eq, Clone, Copy)]
pub enum Outcome {
    /// It is in the playlist.
    Applied,
    /// It is certainly not: the list is as it was before.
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

    /// The whole list, from its first row and with nothing left out.
    fn is_whole(&self) -> bool {
        self.pos == 0 && !self.truncated
    }
}

/// Reads the answer to the change that appended `chunk` to a list that had
/// `head_len` rows.
///
/// In descending order of directness: resulting revisions (a successful ADD
/// usually comes back without them, see `playlists.rs`); the new length being
/// exactly the old one plus the chunk; the rows where the chunk should have
/// landed being the chunk. A whole list whose tail is not the chunk and whose
/// length did not move is "not applied"; anything else is unknown.
pub fn verify_reply(
    resulting_revisions: usize,
    head_len: usize,
    reply_len: Option<usize>,
    chunk: &[&str],
    window: Option<&Window>,
) -> Outcome {
    if chunk.is_empty() {
        return Outcome::Applied;
    }
    if resulting_revisions > 0 {
        return Outcome::Applied;
    }
    if reply_len == Some(head_len + chunk.len()) {
        return Outcome::Applied;
    }
    if let Some(window) = window {
        match window.holds_at(head_len, chunk) {
            Some(true) => return Outcome::Applied,
            Some(false) if window.is_whole() => return Outcome::NotApplied,
            _ => {}
        }
        if window.is_whole() && window.items.len() == head_len {
            return Outcome::NotApplied;
        }
    }
    if reply_len == Some(head_len) {
        return Outcome::NotApplied;
    }
    Outcome::Unknown
}

/// Before a chunk whose answer was lost is sent again: is it already there?
///
/// `head_len` is the length the chunk was appended to; `now_len` and `window`
/// are read afresh. Already there: skip it. The list is exactly as long as it
/// was: it did not go in, and may be sent again from the fresh head. Anything
/// else (somebody else changed the list in between, or the rows cannot be
/// seen) is unknown, and the caller stops rather than risk a second copy.
pub fn already_in(head_len: usize, now_len: usize, chunk: &[&str], window: Option<&Window>) -> Outcome {
    if let Some(window) = window {
        if window.holds_at(head_len, chunk) == Some(true) && now_len >= head_len + chunk.len() {
            return Outcome::Applied;
        }
    }
    if now_len == head_len {
        return Outcome::NotApplied;
    }
    Outcome::Unknown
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

    fn window<'a>(pos: usize, truncated: bool, items: &[&'a str]) -> Window<'a> {
        Window { pos, truncated, items: items.to_vec() }
    }

    #[test]
    fn revisions_or_the_new_length_confirm_a_chunk() {
        assert_eq!(verify_reply(1, 3, None, &["a"], None), Outcome::Applied);
        assert_eq!(verify_reply(0, 3, Some(5), &["a", "b"], None), Outcome::Applied);
    }

    #[test]
    fn the_rows_where_the_chunk_landed_confirm_it() {
        let w = window(0, false, &["x", "y", "a", "b"]);
        assert_eq!(verify_reply(0, 2, None, &["a", "b"], Some(&w)), Outcome::Applied);
        // A window further down the list, as a long playlist comes back.
        let w = window(200, true, &["z", "a", "b"]);
        assert_eq!(verify_reply(0, 201, None, &["a", "b"], Some(&w)), Outcome::Applied);
    }

    #[test]
    fn a_whole_list_without_the_chunk_was_not_changed() {
        let w = window(0, false, &["x", "y"]);
        assert_eq!(verify_reply(0, 2, Some(2), &["a"], Some(&w)), Outcome::NotApplied);
        assert_eq!(verify_reply(0, 2, None, &["a"], Some(&w)), Outcome::NotApplied);
    }

    #[test]
    fn a_window_that_cannot_see_the_tail_says_nothing() {
        let w = window(0, true, &["x", "y"]);
        assert_eq!(verify_reply(0, 500, Some(523), &["a"], Some(&w)), Outcome::Unknown);
        assert_eq!(verify_reply(0, 500, None, &["a"], None), Outcome::Unknown);
    }

    #[test]
    fn a_lost_answer_for_a_chunk_already_in_is_skipped() {
        let w = window(3, false, &["a", "b"]);
        assert_eq!(already_in(3, 5, &["a", "b"], Some(&w)), Outcome::Applied);
    }

    #[test]
    fn a_lost_answer_on_an_unchanged_list_may_be_sent_again() {
        let w = window(0, false, &["x", "y", "z"]);
        assert_eq!(already_in(3, 3, &["a"], Some(&w)), Outcome::NotApplied);
        assert_eq!(already_in(3, 3, &["a"], None), Outcome::NotApplied);
    }

    #[test]
    fn a_list_changed_by_someone_else_stops_the_append() {
        // Two rows more, but not ours: sending again could double ours.
        let w = window(3, false, &["q", "r"]);
        assert_eq!(already_in(3, 5, &["a", "b"], Some(&w)), Outcome::Unknown);
        assert_eq!(already_in(3, 4, &["a", "b"], None), Outcome::Unknown);
    }

    #[test]
    fn the_partial_error_carries_the_count() {
        assert_eq!(partial_error(200, "refused"), "added:200:refused");
    }
}
