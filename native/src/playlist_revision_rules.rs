//! Which readings of a playlist are of a list that is no more, apart from the
//! network so it can be tested on its own:
//! `rustc --edition 2021 --test native/src/playlist_revision_rules.rs`.
//!
//! Just after a change Spotify can go on giving the list as it was before. Its
//! rows and its revision agree with each other, so nothing in it says that it is
//! old, and a position found in it is the place of another song by now. But the
//! list a change of this phone was made from is known here, and it never comes
//! back: a song taken out and put in again makes a new revision too.

use std::time::Instant;

/// How many are remembered: the oldest go first.
const KEPT: usize = 64;

/// The revisions this phone has changed, by playlist.
pub struct Superseded(Vec<Entry>);

struct Entry {
    list: String,
    revision: Vec<u8>,
    /// Until when it is taken for old; `None` for good.
    until: Option<Instant>,
}

impl Superseded {
    pub const fn new() -> Self {
        Self(Vec::new())
    }

    /// `revision` of `list` was changed. With no proof that the change went in
    /// the list may still be that one, so it only counts as old `until` then.
    pub fn changed(&mut self, list: &str, revision: &[u8], until: Option<Instant>) {
        self.0.retain(|entry| entry.list != list || entry.revision != revision);
        if self.0.len() >= KEPT {
            self.0.remove(0);
        }
        self.0.push(Entry { list: list.to_string(), revision: revision.to_vec(), until });
    }

    /// Whether a list read at `revision` is from before a change.
    pub fn is_old(&self, list: &str, revision: &[u8], now: Instant) -> bool {
        self.0
            .iter()
            .any(|entry| entry.list == list && entry.revision == revision && entry.until.map_or(true, |until| now < until))
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::time::Duration;

    #[test]
    fn the_list_from_before_a_change_is_old_for_good() {
        let (mut seen, now) = (Superseded::new(), Instant::now());
        assert!(!seen.is_old("P", b"r1", now));
        seen.changed("P", b"r1", None);
        assert!(seen.is_old("P", b"r1", now + Duration::from_secs(3_600)));
        // The one after it is not, nor another playlist's.
        assert!(!seen.is_old("P", b"r2", now));
        assert!(!seen.is_old("Q", b"r1", now));
    }

    #[test]
    fn every_change_is_remembered_and_not_only_the_last() {
        let (mut seen, now) = (Superseded::new(), Instant::now());
        seen.changed("P", b"r1", None);
        seen.changed("P", b"r2", None);
        assert!(seen.is_old("P", b"r1", now) && seen.is_old("P", b"r2", now));
        for other in 0..KEPT as u8 - 1 {
            seen.changed("Q", &[other], None);
        }
        assert!(!seen.is_old("P", b"r1", now) && seen.is_old("P", b"r2", now));
    }

    #[test]
    fn a_change_nobody_answered_for_makes_it_old_for_a_while() {
        let (mut seen, now) = (Superseded::new(), Instant::now());
        let until = now + Duration::from_secs(120);
        seen.changed("P", b"r1", Some(until));
        assert!(seen.is_old("P", b"r1", now + Duration::from_secs(119)));
        // Still that one after so long: the change never got there.
        assert!(!seen.is_old("P", b"r1", until));
        // Unless the proof came later.
        seen.changed("P", b"r1", None);
        assert!(seen.is_old("P", b"r1", until));
    }
}
