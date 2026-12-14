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
//! Two exceptions keep the flag up:
//!
//! * a disconnect from a session that is no longer the engine's: a replaced
//!   device ending late says nothing about the one now in place;
//! * a player still sounding, or meant to (`KEEP_SOUNDING`, the account
//!   moving to Soloist on this same phone): with the flag down the forwarder
//!   adopts what plays, once a second, and that activation would take the
//!   account back from the player it is moving to. The `Stopped` that follows,
//!   if one does, lowers it then, when there is nothing left to adopt.

/// What the event forwarder remembers between a let-go and the stop after it.
#[derive(Debug, Default, Clone, Copy, PartialEq, Eq)]
pub struct LetGo {
    /// The engine's own device let go, and nothing has been loaded since.
    pending: bool,
}

impl LetGo {
    /// A `SessionDisconnected` for `event_connection`, with `current_connection`
    /// the engine's session now. True when the device no longer holds the queue.
    pub fn on_disconnect(
        &mut self,
        event_connection: &str,
        current_connection: &str,
        keep_sounding: bool,
        playing: bool,
    ) -> bool {
        self.pending = !event_connection.is_empty() && event_connection == current_connection;
        self.pending && !keep_sounding && !playing
    }

    /// The player stopped. True when that ends a let-go: nothing left to adopt.
    pub fn on_stopped(&mut self) -> bool {
        std::mem::take(&mut self.pending)
    }

    /// The player loads or plays a track: whoever asked for it told the device.
    pub fn on_track(&mut self) {
        self.pending = false;
    }
}

#[cfg(test)]
mod tests {
    use super::LetGo;

    #[test]
    fn a_paused_device_that_lets_go_forgets_the_queue() {
        let mut seen = LetGo::default();
        assert!(seen.on_disconnect("c1", "c1", false, false));
        // The stop that follows says the same again.
        assert!(seen.on_stopped());
    }

    #[test]
    fn a_player_moving_to_soloist_keeps_it_until_it_stops() {
        let mut seen = LetGo::default();
        assert!(!seen.on_disconnect("c1", "c1", true, true));
        assert!(seen.on_stopped());
    }

    #[test]
    fn a_device_let_go_while_playing_forgets_it_when_the_player_stops() {
        let mut seen = LetGo::default();
        assert!(!seen.on_disconnect("c1", "c1", false, true));
        assert!(seen.on_stopped());
        // Once.
        assert!(!seen.on_stopped());
    }

    #[test]
    fn a_replaced_session_ending_late_changes_nothing() {
        let mut seen = LetGo::default();
        assert!(!seen.on_disconnect("old", "new", false, false));
        assert!(!seen.on_stopped());
        assert!(!seen.on_disconnect("", "", false, false));
        assert!(!seen.on_stopped());
    }

    #[test]
    fn a_track_loaded_after_the_let_go_ends_it() {
        let mut seen = LetGo::default();
        assert!(!seen.on_disconnect("c1", "c1", true, true));
        seen.on_track();
        // A stop for some other reason, later: the load has told the device.
        assert!(!seen.on_stopped());
    }
}
