//! Whether the Connect device still knows the player's queue after it lets go
//! of the account's playback, apart from the engine so it can be tested on its
//! own: `rustc --edition 2021 --test native/src/inactive_rules.rs`.
//!
//! Spotify takes the device off an account left paused for a while: another
//! device, or none, becomes the active one. Spirc then forgets its context and
//! stops the player (`spirc.rs`, `handle_cluster_update` and
//! `handle_disconnect`), and says so to the player as a `SessionDisconnected`
//! followed by a `Stopped`. Nothing lowered `SPIRC_KNOWS` on that road, so the
//! engine went on sending play, next and previous to a device that drops them.
//!
//! The event forwarder (`engine::spawn_event_forwarder`) hands every player
//! event that matters here to [`LetGo::heard`], named as librespot names it
//! ([`Heard`]), and lowers `SPIRC_KNOWS` when that says so. The forwarder's
//! part is the one-to-one naming; what it decides is all here, and the tests
//! below play the events in the order the player sends them.
//!
//! When the flag goes down:
//!
//! * at once, for a paused player whose own session let go;
//! * not for a disconnect from a session that is no longer the engine's: a
//!   replaced device ending late says nothing about the one now in place;
//! * later, for a player still sounding, or meant to (`KEEP_SOUNDING`, the
//!   account moving to Soloist on this same phone): with the flag down the
//!   forwarder adopts what plays, once a second, and that activation would
//!   take the account back from the player it is moving to. Then it goes down
//!   at the first of: the `Stopped` that follows; a `Paused` once the move is
//!   over; the end of the move itself ([`Heard::KeepSoundingOff`]), whether
//!   Soloist was heard (librespot was paused just before) or not (librespot
//!   still plays, and the adoption that follows takes the account back, which
//!   is what the app's reclaim wants then);
//! * never, once a track has been loaded since: whoever loaded it told the
//!   device. Every load sends `PlayRequestIdChanged`, a preloaded track too,
//!   which skips `Loading`.

/// The player events the let-go reads, by librespot's names, and the one the
/// engine adds. The forwarder maps `PlayerEvent` onto these one to one.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Heard<'a> {
    /// `SessionDisconnected` for `connection_id`; `current` is the engine's
    /// session now.
    SessionDisconnected { connection_id: &'a str, current: &'a str },
    /// Sent by every load, before anything else about it.
    PlayRequestIdChanged,
    /// A load that was not preloaded.
    Loading,
    /// Started or resumed.
    Playing,
    Paused,
    Stopped,
    /// Not librespot's: `KEEP_SOUNDING` was cleared. Sent through the player
    /// (`engine::set_keep_sounding`), so it arrives after the events of any
    /// command sent before it, a pause above all.
    KeepSoundingOff,
}

/// What the event forwarder remembers between a let-go and the moment it is
/// settled.
#[derive(Debug, Default, Clone, Copy, PartialEq, Eq)]
pub struct LetGo {
    /// The engine's own device let go while the player sounded, or was meant
    /// to, and nothing has been loaded since.
    pending: bool,
}

impl LetGo {
    /// One event, with `keep_sounding` and `playing` (`LOCAL_PLAYING`) as they
    /// are now. True when the device no longer holds the queue: `SPIRC_KNOWS`
    /// goes down. True once per let-go.
    pub fn heard(&mut self, event: Heard<'_>, keep_sounding: bool, playing: bool) -> bool {
        match event {
            Heard::SessionDisconnected { connection_id, current } => {
                // Someone else's session: whatever is pending stays so.
                if connection_id.is_empty() || connection_id != current {
                    return false;
                }
                // Lowered now, or later: not both.
                self.pending = keep_sounding || playing;
                !self.pending
            }
            Heard::PlayRequestIdChanged | Heard::Loading => {
                self.pending = false;
                false
            }
            Heard::Playing => false,
            // Paused while the move is still on is the app fading librespot
            // out; the end of the move settles it.
            Heard::Paused => !keep_sounding && std::mem::take(&mut self.pending),
            Heard::Stopped | Heard::KeepSoundingOff => std::mem::take(&mut self.pending),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::{Heard, LetGo};

    /// The forwarder as far as `SPIRC_KNOWS` goes: up when the device holds
    /// the queue, and what the rules make of each event.
    struct Forwarder {
        knows: bool,
        let_go: LetGo,
        keep_sounding: bool,
        playing: bool,
    }

    impl Forwarder {
        fn new() -> Self {
            Forwarder { knows: true, let_go: LetGo::default(), keep_sounding: false, playing: false }
        }

        fn hear(&mut self, event: Heard<'_>) {
            // LOCAL_PLAYING is set from these before the rules read it.
            match event {
                Heard::Playing => self.playing = true,
                Heard::Paused | Heard::Stopped => self.playing = false,
                _ => {}
            }
            if self.let_go.heard(event, self.keep_sounding, self.playing) {
                self.knows = false;
            }
        }

        fn disconnected(&mut self) {
            self.hear(Heard::SessionDisconnected { connection_id: "c1", current: "c1" });
        }

        /// A track loaded by whoever, which tells the device again.
        fn loaded(&mut self, preloaded: bool) {
            self.hear(Heard::PlayRequestIdChanged);
            if !preloaded {
                self.hear(Heard::Loading);
            }
            self.knows = true;
            self.hear(Heard::Playing);
        }
    }

    // The case in the phone's log: paused, the device taken off the account.
    #[test]
    fn a_paused_device_that_lets_go_forgets_the_queue_at_once_and_once() {
        let mut f = Forwarder::new();
        f.hear(Heard::Playing);
        f.hear(Heard::Paused);
        f.disconnected();
        assert!(!f.knows);

        // Play pressed before the stop that follows arrived: the device is
        // told the queue again, and the old stop must not undo that.
        f.knows = true;
        f.hear(Heard::Stopped);
        assert!(f.knows, "the stop of the same let-go lowered it twice");
    }

    #[test]
    fn a_device_let_go_while_playing_forgets_the_queue_when_the_player_stops() {
        let mut f = Forwarder::new();
        f.hear(Heard::Playing);
        f.disconnected();
        assert!(f.knows);
        f.hear(Heard::Stopped);
        assert!(!f.knows);
    }

    // Soloist heard: librespot is faded out and paused, then KEEP_SOUNDING is
    // cleared. Left up, the flag sent the next play, after a return to
    // librespot, to a device with no context: silence.
    #[test]
    fn a_move_to_soloist_that_worked_forgets_the_queue_when_it_is_over() {
        let mut f = Forwarder::new();
        f.hear(Heard::Playing);
        f.keep_sounding = true;
        f.disconnected();
        assert!(f.knows, "still sounding for the move: no adoption over Soloist");

        // The pause the app sends before clearing the flag.
        f.hear(Heard::Paused);
        assert!(f.knows);
        f.keep_sounding = false;
        f.hear(Heard::KeepSoundingOff);
        assert!(!f.knows);
    }

    // The same, with the pause handled after the flag was already cleared.
    #[test]
    fn a_pause_after_the_move_is_over_forgets_the_queue_once() {
        let mut f = Forwarder::new();
        f.hear(Heard::Playing);
        f.keep_sounding = true;
        f.disconnected();
        f.keep_sounding = false;
        f.hear(Heard::Paused);
        assert!(!f.knows);
        f.knows = true;
        f.hear(Heard::KeepSoundingOff);
        assert!(f.knows, "once per let-go");
    }

    // Soloist not heard in time: KEEP_SOUNDING is cleared while librespot
    // plays. The flag goes down, and the adoption once a second gives the
    // device back its track; left up, "next" said "no more tracks" and a play
    // after a pause stayed silent.
    #[test]
    fn a_move_to_soloist_that_failed_forgets_the_queue_while_still_playing() {
        let mut f = Forwarder::new();
        f.hear(Heard::Playing);
        f.keep_sounding = true;
        f.disconnected();
        assert!(f.knows);
        f.keep_sounding = false;
        f.hear(Heard::KeepSoundingOff);
        assert!(!f.knows);
    }

    // A preloaded track starts without `Loading`: the load still told the
    // device, and the stop at the end of the queue, much later, is not the
    // let-go's.
    #[test]
    fn a_preloaded_track_after_the_let_go_ends_it() {
        let mut f = Forwarder::new();
        f.hear(Heard::Playing);
        f.keep_sounding = true;
        f.disconnected();
        f.loaded(true);
        f.keep_sounding = false;
        f.hear(Heard::KeepSoundingOff);
        f.hear(Heard::Stopped);
        assert!(f.knows);
    }

    #[test]
    fn a_track_loaded_after_the_let_go_ends_it() {
        let mut f = Forwarder::new();
        f.hear(Heard::Playing);
        f.disconnected();
        f.loaded(false);
        f.hear(Heard::Stopped);
        assert!(f.knows);
    }

    #[test]
    fn a_replaced_session_ending_late_changes_nothing() {
        let mut f = Forwarder::new();
        f.hear(Heard::SessionDisconnected { connection_id: "old", current: "new" });
        f.hear(Heard::Stopped);
        assert!(f.knows);
        f.hear(Heard::SessionDisconnected { connection_id: "", current: "" });
        assert!(f.knows);

        // Nor does it cancel a let-go of the current session still pending.
        f.hear(Heard::Playing);
        f.keep_sounding = true;
        f.disconnected();
        f.hear(Heard::SessionDisconnected { connection_id: "old", current: "c1" });
        f.keep_sounding = false;
        f.hear(Heard::KeepSoundingOff);
        assert!(!f.knows);
    }

    // The end of a move with no let-go in it, and a pause with none: nothing.
    #[test]
    fn without_a_let_go_nothing_goes_down() {
        let mut f = Forwarder::new();
        f.hear(Heard::Playing);
        f.hear(Heard::KeepSoundingOff);
        f.hear(Heard::Paused);
        f.hear(Heard::Stopped);
        assert!(f.knows);
    }
}
