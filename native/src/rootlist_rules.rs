//! What a change to the account's rootlist has to respect, apart from the
//! network so it can be tested on its own:
//! `rustc --edition 2021 --test native/src/rootlist_rules.rs`.
//!
//! The rootlist is the list of lists: a playlist kept in the library is an
//! entry in it. Adding an entry is not idempotent on Spotify's side, so a tap
//! on a plus that already showed the wrong state, or a second tap, would put
//! the same playlist in the library twice. See `playlists::set_in_rootlist`.

/// Whether the rootlist has to change at all: only when the playlist is not
/// where it is meant to be.
pub fn change_needed(keep: bool, present: bool) -> bool {
    keep != present
}

/// Whether a page of the rootlist, as its entries' URIs, holds `uri`.
pub fn page_holds<'a>(mut uris: impl Iterator<Item = &'a str>, uri: &str) -> bool {
    uris.any(|item| item == uri)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_kept_playlist_is_not_added_again() {
        assert!(!change_needed(true, true));
        assert!(change_needed(true, false));
    }

    #[test]
    fn a_playlist_already_gone_is_not_removed_again() {
        assert!(!change_needed(false, false));
        assert!(change_needed(false, true));
    }

    #[test]
    fn only_the_exact_playlist_counts() {
        let page = ["spotify:start-group:abc:Cartella", "spotify:playlist:A", "spotify:end-group:abc"];
        assert!(page_holds(page.iter().copied(), "spotify:playlist:A"));
        assert!(!page_holds(page.iter().copied(), "spotify:playlist:AB"));
        assert!(!page_holds(std::iter::empty(), "spotify:playlist:A"));
    }
}
