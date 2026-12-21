// SPDX-License-Identifier: MIT
// Fluidify local extension to librespot: what the queue does about a song that
// did not start. Host tests: rustc --edition 2021 --test src/not_loaded.rs

/// Past a song the catalogue says this account cannot play. Not past one that
/// did not load: the network, an answer that never came or a refused key say
/// nothing of the song, and the next one would fail the same way (R-16).
pub(crate) fn goes_past(unplayable: bool) -> bool {
    unplayable
}

#[cfg(test)]
mod tests {
    use super::goes_past;

    #[test]
    fn a_song_that_did_not_load_keeps_its_place() {
        assert!(!goes_past(false));
    }

    #[test]
    fn a_song_the_account_cannot_play_is_passed() {
        assert!(goes_past(true));
    }
}
