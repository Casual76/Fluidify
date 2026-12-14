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
//!   is what the app's reclaim wants then). An end of a move read while
//!   another has begun (two tries close together) is not the end of it;
//! * never, once a track has been loaded since: whoever loaded it told the
//!   device. Every load sends `PlayRequestIdChanged` with a new id, a
//!   preloaded track too, which skips `Loading`. Not `Loading` itself, which
//!   the player also sends when it puts the same request back on after a
//!   stream failed (`reload_track`), and not the same id again, which is a
//!   seek while a track loads: nobody told the device anything then;
//! * never on another device than the one that let go: a reconnection puts
//!   a new one in place ([`Now::device`], `DEVICE_GENERATION`), which adopts
//!   the queue. The same device becoming active again (`SessionConnected`,
//!   Spirc's `handle_activate`) is not enough: `engine::take_over` activates
//!   it and nothing more, and Spirc's context stays empty. An activation that
//!   does bring the queue back comes with a load, a new `PlayRequestIdChanged`,
//!   or through the engine's own adoption (`adopt_now`).

/// The player events the let-go reads, by librespot's names, and the one the
/// engine adds. The forwarder maps `PlayerEvent` onto these one to one.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Heard<'a> {
    /// `SessionDisconnected` for `connection_id`; `current` is the engine's
    /// session now.
    SessionDisconnected { connection_id: &'a str, current: &'a str },
    /// `SessionConnected`: Spirc says its device is active again. Heard and
    /// let pass: an activation alone gives the device no queue.
    SessionConnected { connection_id: &'a str, current: &'a str },
    /// Sent by every load, before anything else about it, and again with the
    /// same id by a seek while that load is still loading.
    PlayRequestIdChanged { play_request_id: u64 },
    /// Started or resumed.
    Playing,
    Paused,
    Stopped,
    /// Not librespot's: `KEEP_SOUNDING` was cleared. Sent through the player
    /// (`engine::set_keep_sounding`), so it arrives after the events of any
    /// command sent before it, a pause above all.
    KeepSoundingOff,
}

/// What the forwarder reads as it hears an event.
#[derive(Debug, Default, Clone, Copy, PartialEq, Eq)]
pub struct Now {
    /// `KEEP_SOUNDING`: the account is moving to Soloist.
    pub keep_sounding: bool,
    /// `LOCAL_PLAYING`.
    pub playing: bool,
    /// Which Connect device is the engine's (`DEVICE_GENERATION`).
    pub device: u64,
}

/// What the event forwarder remembers between a let-go and the moment it is
/// settled.
#[derive(Debug, Default, Clone, Copy, PartialEq, Eq)]
pub struct LetGo {
    /// The device that let go while the player sounded, or was meant to, and
    /// nothing has been loaded since.
    pending: Option<u64>,
    /// The request the player is on, so a seek while it loads, which says the
    /// same one again, is not taken for a new load.
    request: Option<u64>,
}

impl LetGo {
    /// One event, with things as they are [`Now`]. True when the device no
    /// longer holds the queue: `SPIRC_KNOWS` goes down. True once per let-go.
    pub fn heard(&mut self, event: Heard<'_>, now: Now) -> bool {
        match event {
            Heard::SessionDisconnected { connection_id, current } => {
                // Someone else's session: whatever is pending stays so.
                if !same_session(connection_id, current) {
                    return false;
                }
                // Lowered now, or later: not both.
                if now.keep_sounding || now.playing {
                    self.pending = Some(now.device);
                    false
                } else {
                    self.pending = None;
                    true
                }
            }
            // Not the end of a let-go: `take_over` activates the device and
            // leaves Spirc with no context. Whatever does give it one back is
            // a load, heard below, or the adoption.
            Heard::SessionConnected { .. } => false,
            Heard::PlayRequestIdChanged { play_request_id } => {
                if self.request != Some(play_request_id) {
                    self.pending = None;
                }
                self.request = Some(play_request_id);
                false
            }
            Heard::Playing => false,
            // Paused while the move is still on is the app fading librespot
            // out; the end of the move settles it.
            Heard::Paused => !now.keep_sounding && self.settle(now),
            Heard::Stopped => self.settle(now),
            // A move begun again since: the end of this one is not its end.
            Heard::KeepSoundingOff => !now.keep_sounding && self.settle(now),
        }
    }

    fn settle(&mut self, now: Now) -> bool {
        self.pending.take() == Some(now.device)
    }
}

fn same_session(connection_id: &str, current: &str) -> bool {
    !connection_id.is_empty() && connection_id == current
}

/// Whether the forwarder tells the device what the player is on: there is a
/// device, it has not been told, and the account is not moving to Soloist,
/// whose device the activation would take it back from.
pub fn adopts(connected: bool, knows: bool, keep_sounding: bool) -> bool {
    connected && !knows && !keep_sounding
}

#[cfg(test)]
mod tests {
    use super::{adopts, Heard, LetGo, Now};

    /// The forwarder as far as `SPIRC_KNOWS` goes: up when the device holds
    /// the queue, and what the rules make of each event. The same events from
    /// the real player and the real forwarder: `let_go_tests`.
    struct Forwarder {
        knows: bool,
        let_go: LetGo,
        now: Now,
        request: u64,
    }

    impl Forwarder {
        fn new() -> Self {
            Forwarder { knows: true, let_go: LetGo::default(), now: Now { device: 1, ..Now::default() }, request: 0 }
        }

        fn hear(&mut self, event: Heard<'_>) {
            // LOCAL_PLAYING is set from these before the rules read it.
            match event {
                Heard::Playing => self.now.playing = true,
                Heard::Paused | Heard::Stopped => self.now.playing = false,
                _ => {}
            }
            if self.let_go.heard(event, self.now) {
                self.knows = false;
            }
        }

        fn disconnected(&mut self) {
            self.hear(Heard::SessionDisconnected { connection_id: "c1", current: "c1" });
        }

        fn keep_sounding(&mut self, on: bool) {
            self.now.keep_sounding = on;
        }

        /// A track loaded by whoever, which tells the device again.
        fn loaded(&mut self) {
            self.request += 1;
            self.hear(Heard::PlayRequestIdChanged { play_request_id: self.request });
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
        f.keep_sounding(true);
        f.disconnected();
        assert!(f.knows, "still sounding for the move: no adoption over Soloist");

        // The pause the app sends before clearing the flag.
        f.hear(Heard::Paused);
        assert!(f.knows);
        f.keep_sounding(false);
        f.hear(Heard::KeepSoundingOff);
        assert!(!f.knows);
    }

    // The same, with the pause handled after the flag was already cleared.
    #[test]
    fn a_pause_after_the_move_is_over_forgets_the_queue_once() {
        let mut f = Forwarder::new();
        f.hear(Heard::Playing);
        f.keep_sounding(true);
        f.disconnected();
        f.keep_sounding(false);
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
        f.keep_sounding(true);
        f.disconnected();
        assert!(f.knows);
        f.keep_sounding(false);
        f.hear(Heard::KeepSoundingOff);
        assert!(!f.knows);
    }

    // The end of a first try read once a second one has begun is not the end
    // of the second: settled by the second's own end.
    #[test]
    fn the_end_of_a_move_read_during_the_next_one_settles_nothing() {
        let mut f = Forwarder::new();
        f.hear(Heard::Playing);
        f.keep_sounding(true);
        f.disconnected();
        // Cleared and set again before the forwarder reads the first mark.
        f.hear(Heard::KeepSoundingOff);
        assert!(f.knows);
        assert!(!adopts(true, f.knows, f.now.keep_sounding));
        f.keep_sounding(false);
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
        f.keep_sounding(true);
        f.disconnected();
        f.loaded();
        f.keep_sounding(false);
        f.hear(Heard::KeepSoundingOff);
        f.hear(Heard::Stopped);
        assert!(f.knows);
    }

    #[test]
    fn a_track_loaded_after_the_let_go_ends_it() {
        let mut f = Forwarder::new();
        f.hear(Heard::Playing);
        f.disconnected();
        f.loaded();
        f.hear(Heard::Stopped);
        assert!(f.knows);
    }

    // A seek while the track loads says the same request again: nothing was
    // loaded, and the let-go stands.
    #[test]
    fn the_same_request_again_is_not_a_load() {
        let mut f = Forwarder::new();
        f.loaded();
        f.keep_sounding(true);
        f.disconnected();
        f.hear(Heard::PlayRequestIdChanged { play_request_id: f.request });
        f.keep_sounding(false);
        f.hear(Heard::KeepSoundingOff);
        assert!(!f.knows);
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
        f.keep_sounding(true);
        f.disconnected();
        f.hear(Heard::SessionDisconnected { connection_id: "old", current: "c1" });
        f.keep_sounding(false);
        f.hear(Heard::KeepSoundingOff);
        assert!(!f.knows);
    }

    // A reconnection: a new device, which adopts the queue. The old let-go is
    // not settled on it, whether or not it has said it is active yet.
    #[test]
    fn a_let_go_of_a_device_since_replaced_is_not_settled_on_the_new_one() {
        let mut f = Forwarder::new();
        f.hear(Heard::Playing);
        f.disconnected();
        f.now.device += 1;
        f.hear(Heard::SessionConnected { connection_id: "c2", current: "c2" });
        f.hear(Heard::Paused);
        assert!(f.knows);

        // The same device active again, and nothing loaded: Spirc's context is
        // still empty, and the let-go stands.
        let mut f = Forwarder::new();
        f.hear(Heard::Playing);
        f.disconnected();
        f.hear(Heard::SessionConnected { connection_id: "c1", current: "c1" });
        f.hear(Heard::Stopped);
        assert!(!f.knows, "an activation alone gives the device no queue");

        // Another session's word does not end it either.
        let mut f = Forwarder::new();
        f.hear(Heard::Playing);
        f.disconnected();
        f.hear(Heard::SessionConnected { connection_id: "old", current: "c1" });
        f.hear(Heard::Stopped);
        assert!(!f.knows);
    }

    // A move to Soloist with the let-go pending, and the listener choosing
    // "this phone" in the device picker meanwhile: `take_over` activates the
    // device and Spirc says so, with its context still empty. Taken for the end
    // of the let-go, SPIRC_KNOWS stayed up over a device with no queue: the
    // song on screen did not start after the move, nor did the next.
    #[test]
    fn taking_the_music_back_on_this_phone_during_a_move_keeps_the_let_go() {
        let mut f = Forwarder::new();
        f.hear(Heard::Playing);
        f.keep_sounding(true);
        f.disconnected();
        f.hear(Heard::SessionConnected { connection_id: "c1", current: "c1" });
        assert!(f.knows, "still sounding for the move");
        f.hear(Heard::Paused);
        f.keep_sounding(false);
        f.hear(Heard::KeepSoundingOff);
        assert!(!f.knows, "the end of the move settles the let-go");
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

    #[test]
    fn nothing_is_adopted_while_the_account_moves_to_soloist() {
        assert!(adopts(true, false, false));
        assert!(!adopts(true, false, true));
        assert!(!adopts(false, false, false));
        assert!(!adopts(true, true, false));
    }
}
