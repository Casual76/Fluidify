//! The let-go of the Connect device (`inactive_rules`) on the real engine: the
//! engine started as on the phone (`engine::start_host`, the manual offline
//! road, a synthetic encrypted tone as the only track), its real `Player`, and
//! its real event forwarder, which is what decides when `SPIRC_KNOWS` goes
//! down. The rule tests in `inactive_rules` replay events written by hand;
//! these let the player send its own, in its own order: the reload of a stream
//! that ran out (`reload_track`), a seek while a track loads, the marks of two
//! moves to Soloist close together.
//!
//! What has no Spirc offline is set by hand (`engine::host_device`): the
//! device holding the queue, its dealer connection, its replacement after a
//! reconnection. The session's own events (`SessionDisconnected`,
//! `SessionConnected`) are sent through the player exactly as Spirc sends
//! them (`handle_disconnect`, `handle_activate`).
//!
//! Plain `#[test]`s rather than `#[tokio::test]`: the engine builds its own
//! runtime, as on the phone, and one may not be started inside another.
use std::{collections::HashMap, path::PathBuf, sync::{Arc, atomic::{AtomicBool, Ordering}, mpsc}, time::{Duration, Instant}};
use librespot_core::{network::{NetworkAuthority, Snapshot}, spotify_uri::SpotifyUri, Error};
use librespot_playback::{audio_backend::{Sink, SinkResult}, convert::Converter, decoder::AudioPacket,
    player::{Player, PlayerEvent}};
use crate::engine::{self, host_device};

pub(crate) const URI: &str = "spotify:track:0000000000000000000001";
const ID: &str = "00000000000000000000000000000001";
const CONNECTION: &str = "c1";
const WAIT: Duration = Duration::from_secs(10);

/// The synthetic track on disk, declared `duration_ms` long. The tone lasts
/// 1.2 s; declared longer, its stream "runs out early" and the player puts it
/// back on from where it stopped (`reload_track`), as after a network drop.
pub(crate) struct Library(PathBuf);
impl Library {
    fn new(duration_ms: u64) -> Self {
        let root = std::env::temp_dir().join(format!("fluidify-let-go-{}", crate::events::random_id()));
        std::fs::create_dir_all(root.join("audio/00")).unwrap();
        std::fs::create_dir_all(root.join("meta/00")).unwrap();
        std::fs::write(root.join("audio/00/000000000000000000000000000001"),
            include_bytes!("../tests/fixtures/manual-offline/tone.mp3.aes")).unwrap();
        std::fs::write(root.join("meta/00/000000000000000000000000000001.json"), serde_json::json!({
            "v":1, "uri":URI, "trackId":ID, "fileId":"0000000000000000000000000000000000000000",
            "format":"MP3_160", "key":"00112233445566778899aabbccddeeff", "name":"Synthetic tone",
            "durationMs":duration_ms, "album":"Synthetic"}).to_string()).unwrap();
        crate::downloads::bind_source(crate::downloads::SourceBinding { owner:"A".into(),
            namespace:"namespace-A".into(), root:root.clone(), records:HashMap::from([(URI.into(), ID.into())]) }).unwrap();
        Self(root)
    }
}
impl Drop for Library {
    fn drop(&mut self) {
        crate::downloads::clear_source();
        let _ = std::fs::remove_dir_all(&self.0);
    }
}

/// An output that takes its time over each packet, so the tone sounds for a
/// couple of seconds, and that can be held: while held, the player's thread
/// waits inside it and reads no command, so commands sent meanwhile are read
/// together when it is let go.
#[derive(Clone)]
pub(crate) struct Output { hold: Arc<AtomicBool>, waiting: Arc<AtomicBool> }
impl Output {
    fn new() -> Self { Self { hold: Arc::new(AtomicBool::new(false)), waiting: Arc::new(AtomicBool::new(false)) } }
    /// Holds the player's thread at its next packet, and returns once it is held.
    fn hold(&self) {
        self.hold.store(true, Ordering::SeqCst);
        let deadline = Instant::now() + WAIT;
        while !self.waiting.load(Ordering::SeqCst) {
            assert!(Instant::now() < deadline, "the player wrote nothing more");
            std::thread::sleep(Duration::from_millis(1));
        }
    }
    fn release(&self) { self.hold.store(false, Ordering::SeqCst); }
}
impl Sink for Output {
    fn write(&mut self, _: AudioPacket, _: &mut Converter) -> SinkResult<()> {
        while self.hold.load(Ordering::SeqCst) {
            self.waiting.store(true, Ordering::SeqCst);
            std::thread::sleep(Duration::from_millis(1));
        }
        self.waiting.store(false, Ordering::SeqCst);
        std::thread::sleep(Duration::from_millis(40));
        Ok(())
    }
}

/// The engine as on the phone, offline, with what it tells the app recorded.
pub(crate) struct Rig {
    _library: Library,
    pub(crate) player: Arc<Player>,
    /// The player's own events, as the forwarder gets them.
    pub(crate) heard: tokio::sync::mpsc::UnboundedReceiver<PlayerEvent>,
    /// What the forwarder passed on, through the event pump.
    pub(crate) told: mpsc::Receiver<(String, String, i64)>,
    output: Output,
    pub(crate) shuffle: bool,
}

impl Rig {
    pub(crate) fn new(duration_ms: u64) -> Self {
        let library = Library::new(duration_ms);
        let authority = NetworkAuthority::new(Snapshot { revision:30, manual:true });
        authority.set_dispatch_observer(Arc::new(|_| Err(Error::unavailable("no network in this test"))));
        let output = Output::new();
        let sink = output.clone();
        let (events_tx, told) = mpsc::channel();
        engine::start_host(library.0.to_str().unwrap(), Snapshot { revision:30, manual:true }, events_tx,
            Box::new(move |_| Box::new(sink)), authority).unwrap();
        let (player, _, _) = engine::host_state().unwrap();
        let heard = player.get_player_event_channel();
        Self { _library: library, player, heard, told, output, shuffle: false }
    }

    /// The next of the player's events that `pick` takes, skipping the rest.
    pub(crate) fn next<T>(&mut self, what: &str, mut pick: impl FnMut(&PlayerEvent) -> Option<T>) -> T {
        let deadline = Instant::now() + WAIT;
        loop {
            match self.heard.try_recv() {
                Ok(event) => if let Some(found) = pick(&event) { return found },
                Err(tokio::sync::mpsc::error::TryRecvError::Empty) => {
                    assert!(Instant::now() < deadline, "the player never said {what}");
                    std::thread::sleep(Duration::from_millis(2));
                }
                Err(e) => panic!("the player's events ended before {what}: {e}"),
            }
        }
    }

    /// Returns once the forwarder has dealt with every event sent before:
    /// one more goes through the player, and comes out of the pump after them.
    pub(crate) fn settled(&mut self) {
        self.shuffle = !self.shuffle;
        self.player.emit_shuffle_changed_event(self.shuffle);
        let deadline = Instant::now() + WAIT;
        loop {
            let (kind, _, value) = self.told.recv_timeout(deadline.saturating_duration_since(Instant::now()))
                .expect("the forwarder stopped passing events on");
            if kind == "shuffle" && (value != 0) == self.shuffle { return; }
        }
    }

    /// `act` with the player's thread held at its next packet: whatever it asks of the player is read before the one after.
    pub(crate) fn before_the_next_packet(&self, act: impl FnOnce()) {
        self.output.hold();
        act();
        self.output.release();
    }

    /// The tone loaded and playing, its request id; the device holds it.
    pub(crate) fn playing(&mut self) -> u64 {
        self.player.load(SpotifyUri::from_uri(URI).unwrap(), true, 0);
        let request = self.next("which request it loads", |e| match e {
            PlayerEvent::PlayRequestIdChanged { play_request_id } => Some(*play_request_id), _ => None });
        self.next("that it plays", |e| matches!(e, PlayerEvent::Playing { .. }).then_some(()));
        self.settled();
        host_device::told(CONNECTION).unwrap();
        request
    }

    /// Spirc letting go of the account's playback, on `connection_id`.
    fn let_go(&mut self, connection_id: &str) {
        self.player.emit_session_disconnected_event(connection_id.into(), String::new());
        self.settled();
    }

    /// The player putting the stream back on, on its own; its request id.
    fn reloaded(&mut self) -> u64 {
        self.next("that it reloads", |e| match e {
            PlayerEvent::Loading { play_request_id, .. } => Some(*play_request_id), _ => None })
    }
}

impl Drop for Rig {
    fn drop(&mut self) {
        self.output.release();
        engine::set_keep_sounding(false);
        engine::set_soloist_owns(false);
        engine::shutdown();
    }
}

// A move to Soloist, with librespot still sounding for it, and the stream
// dropping meanwhile: the player puts it back on (`reload_track`), which says
// `Loading` again for the same request. That is not a load anyone told the
// device about, and the let-go still settles at the end of the move. Taken
// for a load, SPIRC_KNOWS stayed up over a device with no context: "next"
// said "no more tracks" and a play after a pause stayed silent.
#[test]
fn a_reload_of_the_same_track_during_a_move_to_soloist_keeps_the_let_go() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let mut r = Rig::new(60_000);
    let request = r.playing();
    engine::set_keep_sounding(true);
    r.let_go(CONNECTION);
    assert!(host_device::knows(), "still sounding for the move: not yet");

    assert_eq!(r.reloaded(), request, "the player put the same request back on");
    r.settled();
    assert!(host_device::knows(), "a reload during the move: not yet");

    engine::set_keep_sounding(false);
    r.settled();
    assert!(!host_device::knows(), "the end of the move settles the let-go, reload or not");
}

// A pending adoption left on a previous engine life must not survive `shutdown()`
// and drop `SPIRC_KNOWS` when the next engine moves to Soloist (`set_keep_sounding(true)`).
#[test]
fn a_pending_adoption_from_before_shutdown_does_not_drop_spirc_knows_on_the_next_move() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    {
        let mut r = Rig::new(60_000);
        let rt = engine::runtime_handle().unwrap();
        let _device = { let _enter = rt.enter(); host_device::held_queue(URI) };
        r.player.load(SpotifyUri::from_uri(URI).unwrap(), true, 0);
        r.next("that it plays", |e| matches!(e, PlayerEvent::Playing { .. }).then_some(()));
        r.settled();
        host_device::adopt().unwrap();
        // Dropped here without draining Spirc: `shutdown()` runs with `ADOPTION_PENDING == true`.
    }
    let mut r = Rig::new(60_000);
    r.playing();
    engine::set_keep_sounding(true);
    r.let_go(CONNECTION);
    assert!(host_device::knows(), "stale adoption from before shutdown must not drop SPIRC_KNOWS");
    engine::set_keep_sounding(false);
    r.settled();
    assert!(!host_device::knows());
}

// The same, with a seek while the reload waits: the player restarts that load
// at the new place, and says `PlayRequestIdChanged` again, with the same id.
#[test]
fn a_seek_while_the_track_reloads_keeps_the_let_go() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let mut r = Rig::new(60_000);
    let request = r.playing();
    engine::set_keep_sounding(true);
    r.let_go(CONNECTION);
    r.reloaded();

    r.player.seek(300);
    let again = r.next("the request of the seek", |e| match e {
        PlayerEvent::PlayRequestIdChanged { play_request_id } => Some(*play_request_id), _ => None });
    assert_eq!(again, request, "a seek while loading is the same request");
    r.settled();
    assert!(host_device::knows(), "a seek during the move: not yet");

    engine::set_keep_sounding(false);
    r.settled();
    assert!(!host_device::knows());
}

// What does end a let-go: a new load, which tells the device what it holds.
#[test]
fn a_new_load_after_the_let_go_ends_it() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let mut r = Rig::new(1_200);
    let first = r.playing();
    engine::set_keep_sounding(true);
    r.let_go(CONNECTION);

    let second = r.playing();
    assert_ne!(second, first);
    engine::set_keep_sounding(false);
    r.settled();
    assert!(host_device::knows(), "the device was told the new track");
}

// The session drops while the player sounds, and the device that replaces it
// adopts the queue. A let-go of the old device still pending went off at the
// first pause on the new one: SPIRC_KNOWS down on a device holding the queue,
// and play, next and previous straight to the player behind the account's back.
#[test]
fn a_let_go_of_a_replaced_device_does_not_settle_on_the_new_one() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let mut r = Rig::new(1_200);
    r.playing();
    r.let_go(CONNECTION);
    assert!(host_device::knows(), "sounding: settled when it stops");

    // The new device, active: Spirc's handle_activate says so through the
    // player. What holds the let-go off it is that it is another device
    // (DEVICE_GENERATION), not its activation.
    host_device::replaced("c2").unwrap();
    r.player.emit_session_connected_event("c2".into(), String::new());
    r.player.pause();
    r.next("that it paused", |e| matches!(e, PlayerEvent::Paused { .. }).then_some(()));
    r.settled();
    assert!(host_device::knows(), "the pause on the new device is not the old let-go's");
}

// A move to Soloist with the let-go pending, and the listener choosing "this
// phone" meanwhile: `engine::take_over` activates the same device, and Spirc
// says so (`handle_activate`) with its context still empty. That activation
// cancelled the let-go, and SPIRC_KNOWS stayed up over a device with no queue:
// after the move, play and next went to a device that drops them.
#[test]
fn taking_the_music_back_on_this_phone_during_a_move_keeps_the_let_go() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let mut r = Rig::new(60_000);
    r.playing();
    engine::set_keep_sounding(true);
    r.let_go(CONNECTION);

    // What take_over brings about, on the same device and connection.
    r.player.emit_session_connected_event(CONNECTION.into(), String::new());
    r.settled();
    assert!(host_device::knows(), "still sounding for the move: not yet");

    // The move over: the app pauses librespot, then clears the mark.
    r.player.pause();
    r.next("that it paused", |e| matches!(e, PlayerEvent::Paused { .. }).then_some(()));
    engine::set_keep_sounding(false);
    r.settled();
    assert!(!host_device::knows(), "an activation alone gave the device no queue");
}

// The same with the pause before the new device has said it is active.
#[test]
fn a_let_go_of_a_replaced_device_does_not_settle_before_the_new_one_is_active() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let mut r = Rig::new(1_200);
    r.playing();
    r.let_go(CONNECTION);

    host_device::replaced("c2").unwrap();
    r.player.pause();
    r.next("that it paused", |e| matches!(e, PlayerEvent::Paused { .. }).then_some(()));
    r.settled();
    assert!(host_device::knows());
}

// Two moves to Soloist close together: the first ends (Soloist not heard) and
// the second begins before the forwarder has read the end of the first. That
// end, read with the second move on, lowered SPIRC_KNOWS in the middle of it,
// and the adoption once a second then took the account back from Soloist.
#[test]
fn the_end_of_one_move_read_during_the_next_settles_nothing() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let mut r = Rig::new(1_200);
    r.playing();
    engine::set_keep_sounding(true);
    r.let_go(CONNECTION);

    // The player's thread held, so both reach it before it reads either.
    r.output.hold();
    engine::set_keep_sounding(false);
    engine::set_keep_sounding(true);
    r.output.release();
    r.settled();
    assert!(host_device::knows(), "the end of the first move, read during the second");
    let adopted = host_device::adopt();
    assert!(matches!(&adopted, Err(e) if e.contains("Soloist")), "no adoption while the account moves: {adopted:?}");

    engine::set_keep_sounding(false);
    r.settled();
    assert!(!host_device::knows(), "the end of the second move settles it");
}


#[test]
fn the_real_load_watchdog_stays_silent_under_soloist_and_recovers_after_handback() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let mut r = Rig::new(1_200);
    let handle = engine::runtime_handle().unwrap();
    let pending = host_device::unacknowledged_load(URI);
    engine::set_keep_sounding(true);
    engine::set_soloist_owns(true);
    engine::set_keep_sounding(false);
    // Wait for the actual 2.5 s task, without guessing how fast the host runs.
    handle.block_on(pending).unwrap();
    r.settled();
    while let Ok(event) = r.heard.try_recv() {
        assert!(!matches!(event, PlayerEvent::PlayRequestIdChanged { .. } |
            PlayerEvent::Loading { .. } | PlayerEvent::Playing { .. }), "second player: {event:?}");
    }
    engine::set_soloist_owns(false);
    // Positive control: same lease, same missing acknowledgement, real local player.
    handle.block_on(host_device::unacknowledged_load(URI)).unwrap();
    r.next("the fallback starts the local track", |e| matches!(e, PlayerEvent::Playing { .. }).then_some(()));
}

#[test]
fn local_play_and_load_waiting_in_spirc_cannot_restart_after_handover() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let mut r = Rig::new(60_000);
    r.playing();
    let rt = engine::runtime_handle().unwrap();
    let mut commands = { let _enter = rt.enter(); host_device::held_queue(URI) };
    engine::play().unwrap();
    engine::load_queue(vec![URI.into()], 0, true, 250, String::new(), false).unwrap();
    engine::set_keep_sounding(true);
    engine::set_soloist_owns(true);
    engine::set_keep_sounding(false);
    let (queued, active, loaded) = rt.block_on(commands.drain());
    assert_eq!(&queued[..5], ["Adopt", "Activate", "Play", "Activate", "Load"]);
    assert_eq!((active, loaded), (false, false), "{queued:?}");
    engine::set_soloist_owns(false);
    engine::load_queue(vec![URI.into()], 0, true, 500, String::new(), false).unwrap();
    let (_, active, loaded) = rt.block_on(commands.drain());
    assert!(active && loaded);

    // An already active receiver would accept Play and Load even if Activate
    // alone was guarded. Drain only after a complete round trip to Soloist.
    engine::pause().unwrap();
    let (_, active, playing) = rt.block_on(commands.drain());
    assert!(active && !playing);
    engine::play().unwrap();
    engine::load_queue(vec![URI.into()], 0, true, 750, String::new(), false).unwrap();
    engine::set_soloist_owns(true);
    engine::set_soloist_owns(false);
    let (queued, active, playing) = rt.block_on(commands.drain());
    assert_eq!(&queued[..4], ["Activate", "Play", "Activate", "Load"]);
    assert!(active && !playing, "{queued:?}");
    engine::play().unwrap();
    assert!(rt.block_on(commands.drain()).2);
}

#[test]
fn refused_skips_leave_the_sink_open_and_new_skips_reach_the_device() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let mut r = Rig::new(60_000);
    r.playing();
    let rt = engine::runtime_handle().unwrap();
    let mut commands = { let _enter = rt.enter(); host_device::held_queue(URI) };
    host_device::told(CONNECTION).unwrap();
    engine::set_keep_sounding(true);
    for skip in [engine::next, engine::previous] {
        assert!(skip().is_err());
        assert!(engine::playback_armed(), "a rejected skip cannot mute the old track");
    }
    engine::set_keep_sounding(false);
    engine::next().unwrap();
    engine::previous().unwrap();
    assert_eq!(rt.block_on(commands.drain()).0, ["Activate", "Next", "Activate", "Prev"]);
}

#[test]
fn after_the_fade_librespot_pauses_and_late_pcm_cannot_reopen_the_sink() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let mut r = Rig::new(60_000);
    r.playing();
    engine::set_keep_sounding(true);
    engine::set_soloist_owns(true);
    assert!(engine::playback_armed());
    engine::set_keep_sounding(false);
    assert!(!engine::playback_armed());
    r.next("local pause", |e| matches!(e, PlayerEvent::Paused { .. }).then_some(()));
    engine::set_soloist_owns(false);
    assert!(engine::playback_armed());
}

#[test]
fn load_revoked_during_resolution_preserves_context_options_and_last_notification() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let _r = Rig::new(60_000);
    let rt = engine::runtime_handle().unwrap();
    let mut commands = { let _enter = rt.enter(); host_device::held_queue(URI) };
    rt.block_on(commands.check_revoked_load());
}

#[test]
fn revoked_load_cannot_publish_its_options_on_the_previous_queue() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let mut r = Rig::new(60_000);
    r.playing();
    let rt = engine::runtime_handle().unwrap();
    let mut commands = { let _enter = rt.enter(); host_device::held_queue(URI) };
    // These are stored on the account before the receiver knows a queue.
    engine::set_shuffle(true).unwrap();
    engine::set_repeat(true, true).unwrap();
    let load = || engine::load_queue(vec![URI.into()], 0, true, 250, String::new(), false).unwrap();
    load();
    // Admit Activate alone. Revoke before the rest of the real batch runs.
    rt.block_on(commands.activate_only());
    engine::set_keep_sounding(true);
    let queued = rt.block_on(commands.drain()).0;
    let revoked = commands.playback_options();
    engine::set_keep_sounding(false);
    load();
    rt.block_on(commands.drain());
    let accepted = commands.playback_options();
    engine::set_repeat(false, false).unwrap();
    engine::set_shuffle(false).unwrap();
    assert_eq!(revoked, (false, false, false), "{queued:?}");
    assert_eq!(accepted, (true, true, true));
}

#[test]
fn first_play_on_a_paused_adoption_needs_the_source_until_playing() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let mut r = Rig::new(60_000);
    r.playing();
    r.player.pause();
    r.next("paused before restart", |e| matches!(e, PlayerEvent::Paused { .. }).then_some(()));
    r.settled();
    let rt = engine::runtime_handle().unwrap();
    let mut commands = { let _enter = rt.enter(); host_device::held_queue(URI) };
    // Reproduce the race: the session still reports READY on this paused
    // item when Soloist restarts. A trial now revokes the very first Play.
    engine::play().unwrap();
    engine::set_keep_sounding(true);
    let (queued, active, _) = rt.block_on(commands.drain());
    assert_eq!(&queued[..3], ["Adopt", "Activate", "Play"]);
    assert!(!active);
    engine::set_keep_sounding(false);
    r.settled();
    while let Ok(event) = r.heard.try_recv() {
        assert!(!matches!(event, PlayerEvent::Playing { .. }));
    }
    // With the trial deferred, the same receiver actually starts the tone.
    engine::play().unwrap();
    let (queued, active, _) = rt.block_on(commands.drain());
    assert_eq!(&queued[..3], ["Adopt", "Activate", "Play"]);
    assert!(active);
    r.next("first play", |e| matches!(e, PlayerEvent::Playing { .. }).then_some(()));
}

#[test]
fn repeat_all_load_of_second_a_continues_with_b() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let mut r = Rig::new(60_000);
    r.playing();
    let rt = engine::runtime_handle().unwrap();
    let mut commands = { let _enter = rt.enter(); host_device::held_queue(URI) };
    let b = "spotify:track:0000000000000000000002";
    engine::set_repeat(true, false).unwrap();
    engine::load_queue(vec![URI.into(), URI.into(), b.into()], 1, true, 0, String::new(), false).unwrap();
    rt.block_on(commands.drain());
    engine::set_repeat(false, false).unwrap();
    assert!(commands.playback_options().1);
    assert_eq!(commands.next_uri(), Some(b));
}

/// Astra 10: the second A again, this time with Repeat all turned on while it
/// plays. The refill looked the song up by URI and went back to the first A.
#[test]
fn repeat_all_enabled_during_second_a_continues_with_b() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let mut r = Rig::new(60_000);
    r.playing();
    let rt = engine::runtime_handle().unwrap();
    let mut commands = { let _enter = rt.enter(); host_device::held_queue(URI) };
    let b = "spotify:track:0000000000000000000002";
    engine::load_queue(vec![URI.into(), URI.into(), b.into()], 1, true, 0, String::new(), false).unwrap();
    rt.block_on(commands.drain());
    engine::set_repeat(true, false).unwrap();
    rt.block_on(commands.drain());
    engine::set_repeat(false, false).unwrap();
    assert!(commands.playback_options().1);
    assert_eq!(commands.next_uri(), Some(b));
}

/// Astra 10: the same queue taken up by a new device after a reconnection,
/// whether the second A was asked for or reached by skipping.
#[test]
fn adoption_of_second_a_continues_with_b() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let b = "spotify:track:0000000000000000000002";
    for (skipped, repeat) in [(false, false), (false, true), (true, false), (true, true)] {
        let mut r = Rig::new(60_000);
        r.playing();
        let rt = engine::runtime_handle().unwrap();
        let mut commands = { let _enter = rt.enter(); host_device::held_queue(URI) };
        engine::set_repeat(repeat, false).unwrap();
        let start = if skipped { 0 } else { 1 };
        engine::load_queue(vec![URI.into(), URI.into(), b.into()], start, true, 0, String::new(), false).unwrap();
        rt.block_on(commands.drain());
        r.next("the load", |e| matches!(e, PlayerEvent::Playing { .. }).then_some(()));
        if skipped {
            engine::next().unwrap();
            rt.block_on(commands.drain());
            r.next("the second copy", |e| matches!(e, PlayerEvent::Playing { .. }).then_some(()));
        }
        r.settled();
        assert_eq!(commands.next_uri(), Some(b), "before, skipped={skipped} repeat={repeat}");
        // The device died, the music did not.
        let mut commands = { let _enter = rt.enter(); host_device::held_device() };
        host_device::adopt().unwrap();
        rt.block_on(commands.drain());
        engine::set_repeat(false, false).unwrap();
        assert_eq!(commands.next_uri(), Some(b), "adopted, skipped={skipped} repeat={repeat}");
    }
}
