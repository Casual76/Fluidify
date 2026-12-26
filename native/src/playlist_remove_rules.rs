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

impl Row {
    /// The same row in two answers, one of which may leave its date out.
    fn is(&self, other: &Row) -> bool {
        self.uri == other.uri && (self.added == other.added || self.added == 0 || other.added == 0)
    }
}

/// The copy of a song the listener touched, as the page knows it.
pub struct Chosen<'a> {
    pub uri: &'a str,
    /// Which one, from zero, `of` how many.
    pub copy: usize,
    pub of: usize,
    /// When it was put in, in milliseconds; 0 when the page does not know.
    pub added: i64,
    /// Some of the page's other rows, by song and date: see [`find`].
    pub others: &'a [(String, i64)],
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

/// The row holding the copy that was touched.
///
/// The number of copies has to be the same: with one more or one less there is
/// no telling which is which. And the row has to be the one the page knew: the
/// song may have been taken out and put in again since, and that is another row.
/// Its date says so, as long as the page and the list write dates the same way,
/// which one of the page's other rows found here with its own date shows. Where
/// they do not, or there is no date, the number is all there is.
pub fn find(rows: &[Row], chosen: &Chosen) -> Result<usize, Refusal> {
    let mut copies = rows.iter().enumerate().filter(|(_, row)| row.uri == chosen.uri).map(|(index, _)| index);
    let count = copies.clone().count();
    if count == 0 {
        return Err(Refusal::Missing);
    }
    let at = copies.nth(chosen.copy).filter(|_| count == chosen.of).ok_or(Refusal::Changed)?;
    let known = chosen.added > 0 && rows[at].added > 0;
    if known && !same_moment(chosen.added, rows[at].added) {
        let comparable = |(uri, added): &(String, i64)| {
            rows.iter().any(|row| row.uri == *uri && row.added > 0 && same_moment(*added, row.added))
        };
        if chosen.others.iter().any(comparable) {
            return Err(Refusal::Changed);
        }
    }
    Ok(at)
}

/// The songs of the list, an address to a line. The app holds its page against
/// them once one is out: a page that is not this list has to be read again.
pub fn songs(rows: &[Row]) -> String {
    let songs = rows.iter().map(|row| row.uri.as_str()).filter(|uri| uri.starts_with("spotify:track:"));
    songs.collect::<Vec<_>>().join("\n")
}

/// The page's dates are written to the second, the list's to the millisecond.
fn same_moment(a: i64, b: i64) -> bool {
    (a - b).abs() <= 1_000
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
    /// A window did not say which revision it is of. It was asked to, and is not
    /// known not to, but a long playlist must not hang on that: see [`Reading::still`].
    pub unnamed: bool,
    length: Option<i32>,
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
        let mut reading = Reading { revision, rows: Vec::new(), unnamed: false, length: page.length, more: true };
        reading.take(page)?;
        Ok(reading)
    }

    /// Where the next window starts; `None` when the list is all here.
    pub fn next(&self) -> Option<usize> {
        self.more.then_some(self.rows.len())
    }

    pub fn take(&mut self, page: Page) -> Result<(), String> {
        let same_length = page.length.is_some() && page.length == self.length;
        match &page.revision {
            Some(bytes) if *bytes == self.revision => {}
            Some(_) => return Err("changed: the playlist changed while it was being read".into()),
            None if same_length => self.unnamed = true,
            None => return Err("unsent: a part of the playlist did not say which list it is of".into()),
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
            Some(length) => self.rows.len() < length.max(0) as usize,
            None => truncated,
        };
        if self.more && empty {
            return Err("unsent: the playlist stopped before its end".into());
        }
        Ok(())
    }

    /// Whether the list, asked for again once its rows were read, is still the
    /// one they were read of. A revision never comes back, so nothing changed in
    /// between, and windows that did not name theirs are of this one.
    pub fn still(&self, revision: Option<&[u8]>) -> Result<(), String> {
        if revision == Some(&self.revision[..]) { Ok(()) } else { Err("changed: the playlist changed while it was being read".into()) }
    }
}

/// Whether a list of `length` rows, seen from `pos` on as `rows`, is the list
/// `before` without its row `at`: that length, every row where it should be now,
/// and the place the row was in among them.
///
/// Anything else proves nothing. One copy fewer can be another one, taken out by
/// somebody else while this change was lost; and so can one row fewer.
pub fn removed(before: &[Row], at: usize, length: Option<usize>, pos: usize, rows: &[Row]) -> bool {
    let Some(left) = before.len().checked_sub(1) else {
        return false;
    };
    let now = |index: usize| before.get(if index < at { index } else { index + 1 });
    let around = pos <= at.saturating_sub(1) && pos + rows.len() >= left.min(at + 1);
    length == Some(left) && around && rows.iter().enumerate().all(|(index, row)| now(pos + index).is_some_and(|due| due.is(row)))
}

#[cfg(test)]
mod tests {
    use super::*;

    const DAY: i64 = 86_400_000;

    fn row(uri: &str, added: i64) -> Row {
        Row { uri: uri.into(), added }
    }
    /// Each put in a day after the one above it.
    fn rows(uris: &[&str]) -> Vec<Row> {
        uris.iter().zip(1..).map(|(uri, day)| row(uri, day * DAY)).collect()
    }
    fn page(revision: Option<&[u8]>, length: i32, pos: i32, uris: &[&str]) -> Page {
        Page {
            revision: revision.map(<[u8]>::to_vec),
            length: Some(length),
            contents: Some((pos, pos + (uris.len() as i32) < length, rows(uris))),
        }
    }
    /// A copy the page has no date for.
    fn copy(uri: &str, copy: usize, of: usize) -> Chosen<'_> {
        Chosen { uri, copy, of, added: 0, others: &[] }
    }

    #[test]
    fn a_row_the_page_hides_does_not_move_the_choice() {
        // The page shows [A, B]: an episode, a local file and a song not to be
        // had here are above them. Its position 0 is the episode's.
        let list = rows(&["episode", "local", "grey", "A", "B"]);
        assert_eq!(find(&list, &copy("A", 0, 1)), Ok(3));
        assert_eq!(find(&list, &copy("B", 0, 1)), Ok(4));
    }

    #[test]
    fn of_two_copies_the_one_that_was_touched() {
        let list = rows(&["episode", "local", "A", "B", "A"]);
        assert_eq!(find(&list, &copy("A", 0, 2)), Ok(2));
        assert_eq!(find(&list, &copy("A", 1, 2)), Ok(4));
    }

    #[test]
    fn an_old_copy_of_the_page_still_finds_a_song_that_never_moved_from_the_list() {
        // Read as [A, B]; two songs were put on top from the web since. The page
        // has no milliseconds.
        let list = [row("X", 8 * DAY), row("Y", 9 * DAY), row("A", DAY + 417), row("B", 2 * DAY + 996)];
        let others = [("B".to_string(), 2 * DAY)];
        assert_eq!(find(&list, &Chosen { added: DAY, others: &others, ..copy("A", 0, 1) }), Ok(2));
    }

    #[test]
    fn an_old_copy_of_the_page_with_another_number_of_copies_removes_nothing() {
        // Read as [A, B, A]: one of the two went, or a third came.
        assert_eq!(find(&rows(&["B", "A"]), &copy("A", 1, 2)), Err(Refusal::Changed));
        assert_eq!(find(&rows(&["B", "A"]), &copy("A", 0, 2)), Err(Refusal::Changed));
        assert_eq!(find(&rows(&["A", "B", "A", "A"]), &copy("A", 1, 2)), Err(Refusal::Changed));
        assert_eq!(find(&rows(&["A"]), &copy("A", 1, 1)), Err(Refusal::Changed));
    }

    #[test]
    fn a_song_taken_out_and_put_in_again_is_another_row() {
        // The page has [A of yesterday, B]. Somebody took A out, and put it back
        // today: one copy of one, and not the one that was touched.
        let others = [("gone".to_string(), DAY), ("B".to_string(), 2 * DAY)];
        let touched = Chosen { added: DAY, others: &others, ..copy("A", 0, 1) };
        assert_eq!(find(&[row("B", 2 * DAY), row("A", 9 * DAY)], &touched), Err(Refusal::Changed));
        // So is one of two, moved under the other or put in again.
        let other = [("A".to_string(), 2 * DAY), ("B".to_string(), 3 * DAY)];
        let first = Chosen { added: DAY, others: &other, ..copy("A", 0, 2) };
        assert_eq!(find(&[row("A", 2 * DAY), row("B", 3 * DAY), row("A", DAY)], &first), Err(Refusal::Changed));
        assert_eq!(find(&[row("A", 8 * DAY), row("B", 3 * DAY), row("A", 9 * DAY)], &first), Err(Refusal::Changed));
    }

    #[test]
    fn dates_written_another_way_do_not_stop_every_removal() {
        // None of the page's other rows is found with its own date: it is the
        // two sides that write them differently, and not this row that changed.
        let others = [("B".to_string(), 2 * DAY)];
        let touched = Chosen { added: DAY, others: &others, ..copy("A", 0, 1) };
        assert_eq!(find(&[row("A", DAY / 2), row("B", DAY / 2 + DAY)], &touched), Ok(0));
        // Nor does a date that one side leaves out.
        assert_eq!(find(&[row("A", 0), row("B", 2 * DAY)], &touched), Ok(0));
        assert_eq!(find(&rows(&["A", "B"]), &copy("A", 0, 1)), Ok(0));
    }

    #[test]
    fn a_song_that_is_not_there_is_never_taken_by_position() {
        assert_eq!(find(&rows(&["B", "C"]), &copy("A", 0, 1)), Err(Refusal::Missing));
        assert!(Refusal::Missing.error().starts_with("missing:"));
        assert!(Refusal::Changed.error().starts_with("changed:"));
    }

    #[test]
    fn the_songs_of_the_list_are_said_in_order_and_nothing_else_is() {
        let list = rows(&["spotify:track:a", "spotify:episode:e", "spotify:local:f", "spotify:track:b", "spotify:track:a"]);
        assert_eq!(songs(&list), "spotify:track:a\nspotify:track:b\nspotify:track:a");
    }

    #[test]
    fn a_long_list_is_put_together_from_its_windows() {
        let mut reading = Reading::start(page(Some(b"r1"), 5, 0, &["episode", "A"])).unwrap();
        assert_eq!(reading.next(), Some(2));
        reading.take(page(Some(b"r1"), 5, 2, &["B", "C"])).unwrap();
        assert_eq!(reading.next(), Some(4));
        reading.take(page(Some(b"r1"), 5, 4, &["A"])).unwrap();
        assert_eq!(reading.next(), None);
        assert!(!reading.unnamed);
        // The second copy is in the last window, and its position is the whole list's.
        assert_eq!(find(&reading.rows, &copy("A", 1, 2)), Ok(4));
    }

    #[test]
    fn windows_that_do_not_name_their_revision_need_the_list_to_have_stood_still() {
        let mut reading = Reading::start(page(Some(b"r1"), 3, 0, &["A"])).unwrap();
        reading.take(page(None, 3, 1, &["B", "C"])).unwrap();
        assert!(reading.unnamed);
        assert!(reading.still(Some(b"r1")).is_ok());
        assert!(reading.still(Some(b"r2")).unwrap_err().starts_with("changed:"));
        assert!(reading.still(None).is_err());
        // One of a list of another length is of another list, and one that does
        // not even say that could be of any.
        let mut reading = Reading::start(page(Some(b"r1"), 3, 0, &["A"])).unwrap();
        assert!(reading.take(page(None, 4, 1, &["B", "C"])).is_err());
        assert!(reading.take(Page { length: None, ..page(None, 3, 1, &["B", "C"]) }).is_err());
    }

    #[test]
    fn a_list_that_changes_between_two_windows_is_not_a_list() {
        let mut reading = Reading::start(page(Some(b"r1"), 4, 0, &["A", "B"])).unwrap();
        assert!(reading.take(page(Some(b"r2"), 4, 2, &["C", "D"])).unwrap_err().starts_with("changed:"));
    }

    #[test]
    fn a_list_that_is_not_all_there_is_not_searched() {
        let mut reading = Reading::start(page(Some(b"r1"), 4, 0, &["A", "B"])).unwrap();
        // Another window than the one asked for, or none at all.
        assert!(reading.take(page(Some(b"r1"), 4, 0, &["A", "B"])).unwrap_err().starts_with("unsent:"));
        assert!(reading.take(page(Some(b"r1"), 4, 2, &[])).unwrap_err().starts_with("unsent:"));
        let empty = |revision: Option<&[u8]>, length| Page { contents: None, length, ..page(revision, 0, 0, &[]) };
        assert!(Reading::start(empty(None, Some(1))).is_err());
        assert!(Reading::start(empty(Some(b"r1"), Some(8))).is_err());
        assert!(Reading::start(empty(Some(b"r1"), Some(0))).unwrap().rows.is_empty());
    }

    #[test]
    fn taking_one_of_two_copies_out_is_believed() {
        let before = rows(&["A", "B", "A"]);
        assert!(removed(&before, 2, Some(2), 0, &before[..2]));
        assert!(removed(&before, 0, Some(2), 0, &before[1..]));
        // An answer with no dates in it, and a list with nothing left.
        assert!(removed(&before, 2, Some(2), 0, &[row("A", 0), row("B", 0)]));
        assert!(removed(&rows(&["A"]), 0, Some(0), 0, &[]));
    }

    #[test]
    fn a_copy_somebody_else_took_out_is_not_the_one_that_was_touched() {
        // The first A was asked for and never got there; the other one went.
        let before = rows(&["A", "B", "A"]);
        assert!(!removed(&before, 0, Some(2), 0, &before[..2]));
        // The same with nothing between the two: only the date tells them apart.
        let before = rows(&["A", "A"]);
        assert!(removed(&before, 0, Some(1), 0, &before[1..]));
        assert!(!removed(&before, 0, Some(1), 0, &before[..1]));
    }

    #[test]
    fn a_list_that_did_not_change_or_says_nothing_confirms_nothing() {
        let before = rows(&["A", "B", "A"]);
        assert!(!removed(&before, 2, Some(3), 0, &before));
        assert!(!removed(&before, 2, None, 0, &[]));
        assert!(!removed(&before, 2, Some(2), 0, &[]));
    }

    #[test]
    fn a_window_has_to_show_the_place_the_row_was_in() {
        let before = rows(&["A", "B", "C", "D", "E"]);
        let seen = |indexes: &[usize]| indexes.iter().map(|&index| before[index].clone()).collect::<Vec<_>>();
        // C went: D is where it was.
        assert!(removed(&before, 2, Some(4), 1, &seen(&[1, 3, 4])));
        // One less, but another one: C is still there.
        assert!(!removed(&before, 2, Some(4), 1, &seen(&[2, 3, 4])));
        // The last one went: what was above it is the end now.
        assert!(removed(&before, 4, Some(4), 3, &seen(&[3])));
        assert!(!removed(&before, 4, Some(4), 3, &seen(&[4])));
        // The top of the list is the same whichever of the others went.
        assert!(!removed(&before, 4, Some(4), 0, &seen(&[0, 1])));
        assert!(!removed(&before, 3, Some(4), 0, &seen(&[0, 1])));
    }
}
