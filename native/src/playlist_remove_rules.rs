//! Which row of a playlist a removal is about, and whether it went, apart from
//! the network so it can be tested on its own:
//! `rustc --edition 2021 --test native/src/playlist_remove_rules.rs`.
//!
//! A page does not show a playlist row by row. Podcasts, local files, songs not
//! licensed in this country and songs with no title are left out of it, and it
//! can be a copy from before somebody changed the list. So its positions are
//! not the playlist's, and a position is never asked of it: it says "the copy
//! number k of the n of this song", and the row is found in the list as it is
//! now. When that does not come out, nothing is sent.

/// One row of a playlist as Spotify keeps it.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Row {
    pub uri: String,
    /// When it was put in, in milliseconds; 0 when the answer did not say.
    pub added: i64,
}

/// Why there is no row to remove. Nothing has been sent in either case, and the
/// word the message starts with says which to the app (`WriteFailure`).
#[derive(Debug, PartialEq, Eq, Clone, Copy)]
pub enum Refusal {
    /// The song is nowhere in the list: already gone, or kept under another address.
    Missing,
    /// It is there, but not as the page showed it.
    Changed,
}

impl Refusal {
    pub fn error(self) -> String {
        match self {
            Refusal::Missing => "missing: the song is not in the playlist".into(),
            Refusal::Changed => "changed: the playlist is not what the page shows".into(),
        }
    }
}

/// The row holding the copy of `uri` the listener chose: number `copy`, from
/// zero, of as many as `added` has entries, each the moment that copy was put in
/// as the page knows it (0 when it does not).
///
/// The number of copies has to be the same: with one more or one less there is
/// no telling which is which. The dates catch what the number cannot, a copy
/// moved or swapped for another since the page was read. They only count when
/// the two sides are seen to speak of the same dates, at least one being equal,
/// so a list whose dates are missing or written otherwise goes by the number.
pub fn find(rows: &[Row], uri: &str, copy: usize, added: &[i64]) -> Result<usize, Refusal> {
    let copies: Vec<usize> =
        rows.iter().enumerate().filter(|(_, row)| row.uri == uri).map(|(index, _)| index).collect();
    if copies.is_empty() {
        return Err(Refusal::Missing);
    }
    if copies.len() != added.len() || copy >= copies.len() {
        return Err(Refusal::Changed);
    }
    let at = copies[copy];
    if copies.len() > 1 {
        let (here, there) = (added[copy], rows[at].added);
        let known = here > 0 && there > 0;
        let comparable = added.iter().any(|&page| copies.iter().any(|&index| same_moment(page, rows[index].added)));
        if known && comparable && !same_moment(here, there) {
            return Err(Refusal::Changed);
        }
    }
    Ok(at)
}

/// The page's dates are written to the second, the list's to the millisecond.
fn same_moment(a: i64, b: i64) -> bool {
    a > 0 && b > 0 && (a - b).abs() <= 1_000
}

/// One answer about a playlist: the whole of it, or a window.
pub struct Page {
    pub revision: Option<Vec<u8>>,
    pub length: Option<i32>,
    /// Where the rows start, whether some were left out after them, and the rows.
    pub contents: Option<(i32, bool, Vec<Row>)>,
}

/// A playlist read to its end, however many windows a long one comes in. All of
/// them at one revision: rows of two different lists do not make a position.
pub struct Reading {
    pub revision: Vec<u8>,
    pub rows: Vec<Row>,
    length: Option<usize>,
    more: bool,
}

impl Reading {
    /// From the first answer. Errors say `unsent:` or `changed:` themselves.
    pub fn start(page: Page) -> Result<Reading, String> {
        // Refused rather than defaulted. An empty revision is a blank
        // compare-and-swap token sent to an endpoint whose conflict behaviour
        // nobody has observed, which is the one move that could plausibly
        // rewrite a list instead of changing one row of it.
        let revision = match &page.revision {
            Some(bytes) if !bytes.is_empty() => bytes.clone(),
            _ => return Err("unsent: the playlist did not say which revision it is at".into()),
        };
        let length = page.length.map(|length| length.max(0) as usize);
        let mut reading = Reading { revision, rows: Vec::new(), length, more: true };
        reading.take(page)?;
        Ok(reading)
    }

    /// Where the next window starts; `None` when the list is all here.
    pub fn next(&self) -> Option<usize> {
        self.more.then_some(self.rows.len())
    }

    pub fn take(&mut self, page: Page) -> Result<(), String> {
        match &page.revision {
            Some(bytes) if *bytes == self.revision => {}
            Some(_) => return Err("changed: the playlist changed while it was being read".into()),
            None => return Err("unsent: a part of the playlist did not say which revision it is of".into()),
        }
        let (pos, truncated, rows) = match page.contents {
            Some(contents) => contents,
            None if self.length == Some(0) => (0, false, Vec::new()),
            None => return Err("unsent: the playlist came back without its rows".into()),
        };
        if usize::try_from(pos).ok() != Some(self.rows.len()) {
            return Err("unsent: the playlist came back from another row than the one asked for".into());
        }
        let empty = rows.is_empty();
        self.rows.extend(rows);
        // Its own count, when it gives one: a list cut short is not a list
        // where the song is missing.
        self.more = match self.length {
            Some(length) => self.rows.len() < length,
            None => truncated,
        };
        if self.more && empty {
            return Err("unsent: the playlist stopped before its end".into());
        }
        Ok(())
    }
}

/// What an answer, or a fresh reading, shows of a list after a removal.
pub struct Seen<'a> {
    pub length: Option<usize>,
    /// The index of the first of [items].
    pub pos: usize,
    /// Whether rows were left out after them.
    pub truncated: bool,
    pub items: Vec<&'a str>,
}

/// Whether what is `seen` shows that the row `at` went from the list `before`.
///
/// A list that came back whole says it by itself: one copy fewer of the song,
/// whatever else others changed meanwhile. That a copy is left proves nothing
/// against it, or taking one of two out would never be believed. Of a long list
/// only a window is seen: it has to be one row shorter, with every row in the
/// window where it should be now. Anything else is not a proof.
pub fn removed(before: &[Row], at: usize, seen: &Seen) -> bool {
    let (Some(row), Some(shorter)) = (before.get(at), before.len().checked_sub(1)) else {
        return false;
    };
    let whole = seen.pos == 0
        && !seen.truncated
        && seen.length.unwrap_or(seen.items.len()) == seen.items.len()
        && (!seen.items.is_empty() || shorter == 0);
    if whole {
        let left = seen.items.iter().filter(|uri| **uri == row.uri).count();
        return left + 1 == before.iter().filter(|other| other.uri == row.uri).count();
    }
    let now = |index: usize| before.get(if index < at { index } else { index + 1 }).map(|row| row.uri.as_str());
    seen.length == Some(shorter)
        && seen.items.iter().enumerate().all(|(index, uri)| now(seen.pos + index) == Some(*uri))
}

#[cfg(test)]
mod tests {
    use super::*;

    const DAY: i64 = 86_400_000;

    fn rows(uris: &[&str]) -> Vec<Row> {
        uris.iter().enumerate().map(|(day, uri)| Row { uri: uri.to_string(), added: (day as i64 + 1) * DAY }).collect()
    }
    fn page(revision: &[u8], length: i32, pos: i32, uris: &[&str]) -> Page {
        Page {
            revision: Some(revision.to_vec()),
            length: Some(length),
            contents: Some((pos, pos + (uris.len() as i32) < length, rows(uris))),
        }
    }
    fn seen<'a>(length: Option<usize>, pos: usize, truncated: bool, items: &[&'a str]) -> Seen<'a> {
        Seen { length, pos, truncated, items: items.to_vec() }
    }

    #[test]
    fn a_row_the_page_hides_does_not_move_the_choice() {
        // The page shows [A, B]: an episode, a local file and a song not to be
        // had here are above them. Its position 0 is the episode's.
        let list = rows(&["episode", "local", "grey", "A", "B"]);
        assert_eq!(find(&list, "A", 0, &[0]), Ok(3));
        assert_eq!(find(&list, "B", 0, &[0]), Ok(4));
    }

    #[test]
    fn of_two_copies_the_one_that_was_touched() {
        let list = rows(&["episode", "local", "A", "B", "A"]);
        assert_eq!(find(&list, "A", 0, &[0, 0]), Ok(2));
        assert_eq!(find(&list, "A", 1, &[0, 0]), Ok(4));
        // The page's dates have no milliseconds.
        let list = vec![Row { uri: "A".into(), added: DAY + 417 }, Row { uri: "A".into(), added: 2 * DAY + 996 }];
        assert_eq!(find(&list, "A", 1, &[DAY, 2 * DAY]), Ok(1));
    }

    #[test]
    fn an_old_copy_of_the_page_still_finds_a_song_that_is_there_once() {
        // Read as [A, B]; two songs were put on top from the web since.
        assert_eq!(find(&rows(&["X", "Y", "A", "B"]), "A", 0, &[DAY]), Ok(2));
    }

    #[test]
    fn an_old_copy_of_the_page_with_another_number_of_copies_removes_nothing() {
        // Read as [A, B, A]: one of the two went, or a third came.
        assert_eq!(find(&rows(&["B", "A"]), "A", 1, &[0, 0]), Err(Refusal::Changed));
        assert_eq!(find(&rows(&["A", "B", "A", "A"]), "A", 1, &[0, 0]), Err(Refusal::Changed));
        assert_eq!(find(&rows(&["A"]), "A", 1, &[0]), Err(Refusal::Changed));
    }

    #[test]
    fn a_copy_moved_or_swapped_since_the_page_was_read_removes_nothing() {
        let copy = |added| Row { uri: "A".into(), added };
        // The first copy was moved under the second one.
        assert_eq!(find(&[copy(2 * DAY), copy(DAY)], "A", 0, &[DAY, 2 * DAY]), Err(Refusal::Changed));
        // The second one was taken out, and the song put in again.
        assert_eq!(find(&[copy(DAY), copy(9 * DAY)], "A", 1, &[DAY, 2 * DAY]), Err(Refusal::Changed));
        // The other copy is still the one it was.
        assert_eq!(find(&[copy(DAY), copy(9 * DAY)], "A", 0, &[DAY, 2 * DAY]), Ok(0));
    }

    #[test]
    fn dates_that_cannot_be_compared_do_not_stop_a_removal() {
        let copy = |added| Row { uri: "A".into(), added };
        assert_eq!(find(&[copy(0), copy(0)], "A", 1, &[DAY, 2 * DAY]), Ok(1));
        assert_eq!(find(&[copy(DAY), copy(0)], "A", 1, &[DAY, 2 * DAY]), Ok(1));
        assert_eq!(find(&[copy(3 * DAY), copy(4 * DAY)], "A", 1, &[DAY, 2 * DAY]), Ok(1));
    }

    #[test]
    fn a_song_that_is_not_there_is_never_taken_by_position() {
        assert_eq!(find(&rows(&["B", "C"]), "A", 0, &[DAY]), Err(Refusal::Missing));
        assert!(Refusal::Missing.error().starts_with("missing:"));
        assert!(Refusal::Changed.error().starts_with("changed:"));
    }

    #[test]
    fn a_long_list_is_put_together_from_its_windows() {
        let mut reading = Reading::start(page(b"r1", 5, 0, &["episode", "A"])).unwrap();
        assert_eq!(reading.next(), Some(2));
        reading.take(page(b"r1", 5, 2, &["B", "C"])).unwrap();
        assert_eq!(reading.next(), Some(4));
        reading.take(page(b"r1", 5, 4, &["A"])).unwrap();
        assert_eq!(reading.next(), None);
        // The second copy is in the last window, and its position is the whole list's.
        assert_eq!(find(&reading.rows, "A", 1, &[0, 0]), Ok(4));
    }

    #[test]
    fn a_list_that_changes_between_two_windows_is_not_a_list() {
        let mut reading = Reading::start(page(b"r1", 4, 0, &["A", "B"])).unwrap();
        assert!(reading.take(page(b"r2", 4, 2, &["C", "D"])).unwrap_err().starts_with("changed:"));
    }

    #[test]
    fn a_list_that_is_not_all_there_is_not_searched() {
        let mut reading = Reading::start(page(b"r1", 4, 0, &["A", "B"])).unwrap();
        // Another window than the one asked for, none at all, or one that says nothing of itself.
        assert!(reading.take(page(b"r1", 4, 0, &["A", "B"])).unwrap_err().starts_with("unsent:"));
        assert!(reading.take(page(b"r1", 4, 2, &[])).unwrap_err().starts_with("unsent:"));
        assert!(reading.take(Page { revision: None, length: None, contents: None }).unwrap_err().starts_with("unsent:"));
        assert!(Reading::start(Page { revision: None, length: Some(1), contents: None }).is_err());
        assert!(Reading::start(Page { revision: Some(b"r1".to_vec()), length: Some(8), contents: None }).is_err());
        assert!(Reading::start(Page { revision: Some(b"r1".to_vec()), length: Some(0), contents: None }).unwrap().rows.is_empty());
    }

    #[test]
    fn taking_one_of_two_copies_out_is_believed() {
        assert!(removed(&rows(&["A", "A"]), 0, &seen(None, 0, false, &["A"])));
        assert!(removed(&rows(&["A", "B", "A"]), 2, &seen(Some(2), 0, false, &["A", "B"])));
        // Somebody else put a song in at the same moment.
        assert!(removed(&rows(&["A", "B", "A"]), 2, &seen(Some(3), 0, false, &["A", "B", "Z"])));
        assert!(removed(&rows(&["A"]), 0, &seen(Some(0), 0, false, &[])));
    }

    #[test]
    fn a_list_that_did_not_change_or_says_nothing_confirms_nothing() {
        let before = rows(&["A", "B", "A"]);
        assert!(!removed(&before, 2, &seen(Some(3), 0, false, &["A", "B", "A"])));
        // An answer with nothing in it, with and without the rows' own frame.
        assert!(!removed(&before, 2, &seen(None, 0, true, &[])));
        assert!(!removed(&before, 2, &seen(None, 0, false, &[])));
    }

    #[test]
    fn of_a_long_list_the_length_and_the_rows_around_have_to_agree() {
        let before = rows(&["A", "B", "C", "D", "E"]);
        // C went: D is where it was.
        assert!(removed(&before, 2, &seen(Some(4), 1, true, &["B", "D", "E"])));
        // One less, but another one: C is still there.
        assert!(!removed(&before, 2, &seen(Some(4), 1, true, &["C", "D", "E"])));
        assert!(!removed(&before, 2, &seen(Some(5), 1, true, &["B", "C", "D"])));
        // The answer to the change shows the top of the list only.
        assert!(removed(&before, 4, &seen(Some(4), 0, true, &["A", "B"])));
    }
}
