//! What comes out of this phone, from the player's own events (B-4, 22/12).
//!
//! `LOCAL_PLAYING` settles who has the music when the account's word is old
//! (`engine::elsewhere_device`): a phone that sounds has it. It went up with
//! `Playing` and down with `Paused` and `Stopped` only, and a song that ends
//! with nothing to follow, or whose next one does not load, says neither: the
//! phone was taken to be playing for as long as it stayed silent, and took the
//! music from a PC at the first occasion.

/// The player events that change the answer, by librespot's names.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Said {
    Playing,
    Paused,
    Stopped,
    Ended { early: bool },
    Loading,
    Unavailable,
}

#[derive(Debug, Default, Clone, Copy, PartialEq, Eq)]
pub struct Sounding {
    /// Music comes out, or is about to again after a stumble (`reload_track`).
    pub now: bool,
    /// Silent, and loading a song that is to be heard: what a device told of
    /// the queue meanwhile has to know, or the song after it loads paused.
    pub on_its_way: bool,
    ended: bool,
}

impl Sounding {
    pub fn heard(&mut self, said: Said) {
        match said {
            Said::Playing => *self = Sounding { now: true, ..Sounding::default() },
            Said::Paused | Said::Stopped | Said::Unavailable => *self = Sounding::default(),
            // An early end is said while the song goes on.
            Said::Ended { early } => {
                self.ended |= self.now;
                self.now &= early;
            }
            Said::Loading => {
                self.on_its_way |= self.now || self.ended;
                self.ended = false;
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::{Said::*, Sounding};

    fn after(said: &[super::Said]) -> (bool, bool) {
        let mut sounding = Sounding::default();
        said.iter().for_each(|one| sounding.heard(*one));
        (sounding.now, sounding.on_its_way)
    }

    #[test]
    fn a_song_that_ends_with_nothing_after_it_leaves_silence() {
        assert_eq!(after(&[Playing, Ended { early: true }]), (true, false));
        assert_eq!(after(&[Playing, Ended { early: true }, Ended { early: false }]), (false, false));
    }

    #[test]
    fn the_next_song_that_does_not_load_leaves_silence() {
        assert_eq!(after(&[Playing, Ended { early: false }, Loading]), (false, true));
        assert_eq!(after(&[Playing, Ended { early: false }, Loading, Unavailable]), (false, false));
        assert_eq!(after(&[Playing, Ended { early: true }, Loading, Unavailable]), (false, false));
    }

    #[test]
    fn a_stream_put_back_on_is_still_music() {
        assert_eq!(after(&[Playing, Loading]), (true, true));
        assert_eq!(after(&[Playing, Loading, Loading, Playing]), (true, false));
    }

    #[test]
    fn a_song_loaded_paused_is_not_on_its_way() {
        assert_eq!(after(&[Loading, Paused, Loading]), (false, false));
    }
}
