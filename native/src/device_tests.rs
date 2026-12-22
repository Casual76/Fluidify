//! The Connect device itself (Spirc) on the real player, offline: what it does
//! with the player's events and with the account's word about the volume. Until
//! 22/12 nothing here was tested, and that is where the volume that went up by
//! itself was (review B, B-2 and B-8).
use std::time::{Duration, Instant};
use librespot_connect::OfflineCommands;
use librespot_core::spotify_uri::SpotifyUri;
use librespot_playback::player::PlayerEvent;
use crate::engine::{self, host_device};
use crate::let_go_tests::{Rig, URI};

/// The volume belongs to the app for the length of one test.
struct AppVolume;
impl Drop for AppVolume {
    fn drop(&mut self) { librespot_connect::APP_OWNS_VOLUME.store(false, std::sync::atomic::Ordering::Relaxed); }
}

fn device(rt: &tokio::runtime::Handle) -> OfflineCommands {
    let _enter = rt.enter();
    host_device::held_queue(URI)
}

/// What the app has been told of the volume, once everything sent before has arrived.
fn asked_of_the_phone(r: &mut Rig) -> Vec<i64> {
    r.shuffle = !r.shuffle;
    r.player.emit_shuffle_changed_event(r.shuffle);
    let deadline = Instant::now() + Duration::from_secs(10);
    let mut asked = Vec::new();
    loop {
        let (kind, _, value) = r.told.recv_timeout(deadline.saturating_duration_since(Instant::now())).unwrap();
        if kind == "connect_volume" { asked.push(value); }
        if kind == "shuffle" && (value != 0) == r.shuffle { return asked; }
    }
}

/// B-2: the device says its own volume when it becomes active, and the phone
/// took that for somebody asking. Only another device's word is one.
#[test]
fn becoming_active_does_not_move_the_phones_volume() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let _app = AppVolume;
    let mut r = Rig::new(60_000);
    let rt = engine::runtime_handle().unwrap();
    let mut device = device(&rt);
    engine::set_connect_volume(19_660).unwrap();
    engine::load_queue(vec![URI.into()], 0, true, 0, String::new(), false).unwrap();
    assert!(rt.block_on(device.drain()).1, "it is the active one now");
    assert_eq!(asked_of_the_phone(&mut r), [0i64; 0]);
    assert_eq!(device.shown_volume(), 19_660);
    device.volume_from_the_account(50_000);
    assert_eq!(asked_of_the_phone(&mut r), [50_000]);
    assert_eq!(device.shown_volume(), 50_000);
}

/// Nor is a phone that plays nothing turned up for later: the account goes back
/// to showing what the phone is at.
#[test]
fn a_device_that_is_not_the_active_one_keeps_its_volume() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let _app = AppVolume;
    let mut r = Rig::new(60_000);
    let rt = engine::runtime_handle().unwrap();
    let mut device = device(&rt);
    engine::set_connect_volume(19_660).unwrap();
    rt.block_on(device.drain());
    device.volume_from_the_account(65_535);
    assert_eq!(asked_of_the_phone(&mut r), [0i64; 0]);
    assert_eq!(device.shown_volume(), 19_660);
}

const OTHER: &str = "spotify:track:0000000000000000000002";

/// Loads `queue` with a second of crossfade on a song of 1.2 s, and says how
/// each of its ends was announced until it starts over or the queue moves on.
fn ends_heard(queue: &[&str], repeat_all: bool, repeat_one: bool) -> (Vec<bool>, String) {
    let mut r = Rig::new(1_200);
    let rt = engine::runtime_handle().unwrap();
    let mut device = device(&rt);
    engine::set_quality(160, 1_000).unwrap();
    engine::set_repeat(repeat_all, repeat_one).unwrap();
    engine::load_queue(queue.iter().map(|uri| uri.to_string()).collect(), 0, true, 0, String::new(), false).unwrap();
    rt.block_on(device.drain());
    let (mut ends, mut starts) = (Vec::new(), 0);
    let deadline = Instant::now() + Duration::from_secs(10);
    while starts < 2 && device.current_uri() == URI {
        assert!(Instant::now() < deadline, "neither over nor again: {ends:?}");
        for event in device.listen() {
            match event {
                PlayerEvent::EndOfTrack { early, .. } => ends.push(early),
                PlayerEvent::Playing { .. } => starts += 1,
                _ => (),
            }
        }
        std::thread::sleep(Duration::from_millis(5));
    }
    engine::set_repeat(false, false).unwrap();
    r.settled();
    (ends, device.current_uri())
}

/// B-8: a song cannot fade into itself. On repeat it plays to its real end each
/// time: it used to start over at the early one, six seconds short.
#[test]
fn a_song_followed_by_itself_plays_to_its_end() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    for (what, queue, all, one) in [
        ("repeat one", vec![URI, OTHER], false, true),
        ("repeat all, a list of one", vec![URI], true, false),
        ("twice in the list", vec![URI, URI], false, false),
    ] {
        assert_eq!(ends_heard(&queue, all, one), (vec![true, false], URI.to_string()), "{what}");
    }
}

/// And one followed by another song still gives way early: that is the crossfade.
#[test]
fn a_song_followed_by_another_ends_early_for_the_crossfade() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    assert_eq!(ends_heard(&[URI, OTHER], false, false), (vec![true], OTHER.to_string()));
}

/// R-16: the queue goes past a song the account cannot play, and stays on one that only did not load.
#[test]
fn only_a_song_that_cannot_be_played_is_passed() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    for (unplayable, then) in [(false, URI), (true, OTHER)] {
        let mut r = Rig::new(60_000);
        let rt = engine::runtime_handle().unwrap();
        let mut device = device(&rt);
        engine::load_queue(vec![URI.into(), OTHER.into()], 0, true, 0, String::new(), false).unwrap();
        rt.block_on(device.drain());
        r.next("that it plays", |e| matches!(e, PlayerEvent::Playing { .. }).then_some(()));
        let request = device.listen().iter().find_map(PlayerEvent::get_play_request_id).unwrap();
        device.hears(PlayerEvent::Unavailable {
            play_request_id: request, track_id: SpotifyUri::from_uri(URI).unwrap(), unplayable,
        });
        assert_eq!(device.current_uri(), then, "unplayable={unplayable}");
    }
}

/// B-5: what the catalogue refuses is refused at once, whatever `Error` it comes in;
/// what only did not arrive is tried again.
#[test]
fn a_refused_song_costs_no_repeats_and_a_lost_one_does() {
    use librespot_core::{audio_key::AudioKeyError, Error};
    use librespot_metadata::MetadataError;
    use librespot_playback::load_failure::{after, all_refused, refused_by_the_catalogue, Alternative::*, LoadFailure, Next};
    // As `AudioItem::get_file` wraps them: the same kind as a server that is down.
    for refusal in [MetadataError::ExplicitContentFiltered, MetadataError::NonPlayable, MetadataError::InvalidDuration(0)] {
        assert!(refused_by_the_catalogue(&Error::unavailable(refusal)));
    }
    for lost in [Error::unavailable(MetadataError::Empty), Error::unavailable("the server is down"),
        Error::deadline_exceeded("no answer"), Error::permission_denied("403"), AudioKeyError::Timeout.into()] {
        assert!(!refused_by_the_catalogue(&lost), "{lost}");
    }
    assert!(all_refused(&[Refused, Refused]));
    assert!(!all_refused(&[Refused, NoAnswer]), "the one that did not answer may play");

    assert_eq!(after(LoadFailure::Unplayable, 0), Next::Unavailable { unplayable: true });
    // The key service has been asked three times by then, up to half a minute apart.
    assert_eq!(after(LoadFailure::NoKey, 0), Next::Unavailable { unplayable: false });
    let mut waited = Duration::ZERO;
    let mut attempt = 0;
    while let Next::Again(wait) = after(LoadFailure::Failed, attempt) { waited += wait; attempt += 1; }
    assert_eq!((attempt, waited), (3, Duration::from_millis(6_300)));
    assert_eq!(after(LoadFailure::Failed, attempt), Next::Unavailable { unplayable: false });
    assert_eq!(after(LoadFailure::NetworkDenied, 0), Next::Stop);
}
