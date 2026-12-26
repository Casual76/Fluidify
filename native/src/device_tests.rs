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

/// The timer «at the end of the song» takes the crossfade away while a song plays: it plays to its real end.
#[test]
fn a_song_whose_crossfade_is_taken_away_plays_to_its_end() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    // The same song both times, as long as it says it is: declared longer, it came to its end by itself before the
    // crossfade was due, and the test passed with nothing taken away.
    for (taken_away, early_end) in [(false, true), (true, false)] {
        let mut r = Rig::new(1_200);
        let rt = engine::runtime_handle().unwrap();
        let mut device = device(&rt);
        engine::set_quality(160, 1_000).unwrap();
        engine::load_queue(vec![URI.into(), OTHER.into()], 0, true, 0, String::new(), false).unwrap();
        rt.block_on(device.drain());
        r.next("that it plays", |e| matches!(e, PlayerEvent::Playing { .. }).then_some(()));
        // It is due 200 ms into the song, some eight packets from here.
        if taken_away { r.before_the_next_packet(|| engine::set_crossfade(0).unwrap()); }
        let mut ends = Vec::new();
        let deadline = Instant::now() + Duration::from_secs(20);
        while device.current_uri() == URI {
            assert!(Instant::now() < deadline, "not over: {ends:?}");
            for event in device.listen() {
                if let PlayerEvent::EndOfTrack { early, .. } = event { ends.push(early); }
            }
            std::thread::sleep(Duration::from_millis(5));
        }
        r.settled();
        assert_eq!(ends, [early_end], "taken away: {taken_away}");
    }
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

/// Refuses whatever `device` is on, as the player does, until it stays put. How many times.
fn refuse_all(r: &mut Rig, device: &mut OfflineCommands, at_most: usize) -> usize {
    for refused in 0..at_most {
        r.settled();
        let Some(request) = device.listen().iter().rev().find_map(PlayerEvent::get_play_request_id) else { return refused };
        let track_id = SpotifyUri::from_uri(&device.current_uri()).unwrap();
        device.hears(PlayerEvent::Unavailable { play_request_id: request, track_id, unplayable: true });
    }
    at_most
}

/// C-3: a list nobody can play, on repeat, comes to its end. It went round at full speed.
#[test]
fn a_repeated_list_nobody_can_play_stops() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    for queue in [vec![URI], vec![URI, OTHER], vec![URI, OTHER, URI]] {
        let mut r = Rig::new(60_000);
        let rt = engine::runtime_handle().unwrap();
        let mut device = device(&rt);
        engine::set_repeat(true, false).unwrap();
        engine::load_queue(queue.iter().map(|uri| uri.to_string()).collect(), 0, true, 0, String::new(), false).unwrap();
        rt.block_on(device.drain());
        let refused = refuse_all(&mut r, &mut device, 20);
        engine::set_repeat(false, false).unwrap();
        assert!(refused <= 3, "still going round after {refused} refusals of {queue:?}");
    }
}

/// C-3: a pause stops the run at once, and play goes on past the song it stopped at.
#[test]
fn a_pause_holds_while_songs_are_refused() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let mut r = Rig::new(60_000);
    let rt = engine::runtime_handle().unwrap();
    let mut device = device(&rt);
    engine::load_queue(vec![URI.into(), OTHER.into()], 0, true, 0, String::new(), false).unwrap();
    rt.block_on(device.drain());
    r.settled();
    let request = device.listen().iter().rev().find_map(PlayerEvent::get_play_request_id).unwrap();
    device.pause_from_the_account();
    device.hears(PlayerEvent::Unavailable {
        play_request_id: request, track_id: SpotifyUri::from_uri(URI).unwrap(), unplayable: true,
    });
    assert_eq!(device.current_uri(), URI, "it went on in a pause");
    device.play_from_the_account();
    assert_eq!(device.current_uri(), OTHER);
    r.settled();
    assert!(device.listen().iter().any(|e| matches!(e, PlayerEvent::Playing { .. } | PlayerEvent::Loading { .. })));
}

/// Asks `device` for the next song as another one does, on a thread of its own: it used never to come back.
fn asked_for_the_next(mut device: OfflineCommands, picked: Option<&'static str>) -> (OfflineCommands, bool) {
    let (done, answer) = std::sync::mpsc::channel();
    std::thread::spawn(move || {
        let taken = device.next_from_the_account(picked);
        let _ = done.send((device, taken));
    });
    answer.recv_timeout(Duration::from_secs(10)).expect("still looking for it, and no other command is read")
}

/// A row picked on a PC and taken off this queue a moment before: refused, the song goes on, and the next command is heard.
#[test]
fn a_song_picked_elsewhere_and_gone_from_the_queue_is_refused() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    const GONE: &str = "spotify:track:0000000000000000000003";
    const LAST: &str = "spotify:track:0000000000000000000004";
    for repeat_all in [false, true] {
        let mut r = Rig::new(60_000);
        let rt = engine::runtime_handle().unwrap();
        let mut device = device(&rt);
        engine::set_repeat(repeat_all, false).unwrap();
        engine::load_queue(vec![URI.into(), OTHER.into(), LAST.into()], 0, true, 0, String::new(), false).unwrap();
        rt.block_on(device.drain());
        let (device, taken) = asked_for_the_next(device, Some(GONE));
        assert!(!taken);
        assert_eq!((device.current_uri().as_str(), device.next_uri()), (URI, Some(OTHER)), "the queue has moved");
        // One that is there is gone to, past the others.
        let (device, taken) = asked_for_the_next(device, Some(LAST));
        assert!(taken);
        assert_eq!(device.current_uri(), LAST);
        // Already passed: there only if the list starts over.
        let (mut device, taken) = asked_for_the_next(device, Some(OTHER));
        assert_eq!(taken, repeat_all);
        assert_eq!(device.current_uri(), if repeat_all { OTHER } else { LAST });
        // With no song named, the end of the list stops playback and rewinds the
        // context to its first track (Spirc `handle_stop` -> `reset_playback_to_position(None)`).
        r.settled();
        device.listen();
        let (mut device, taken) = asked_for_the_next(device, None);
        assert!(taken);
        r.settled();
        let stopped = device.listen().iter().any(|e| matches!(e, PlayerEvent::Stopped { .. }));
        if repeat_all {
            assert_eq!(device.current_uri(), LAST);
            assert!(!stopped, "repeat_all should advance to LAST without stopping");
        } else {
            assert_eq!((device.current_uri().as_str(), device.next_uri()), (URI, Some(OTHER)));
            assert!(stopped, "the end of the list should stop the player");
        }
        engine::set_repeat(false, false).unwrap();
        r.settled();
    }
}

/// Taken off the queue on this phone, while the list the device was given goes on holding it. On repeat that list was
/// believed: with nothing after the song that plays, the search came to nothing and stopped it.
#[test]
fn a_song_taken_off_the_queue_here_is_refused_and_the_music_goes_on() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    const GONE: &str = "spotify:track:0000000000000000000003";
    for (left, next) in [(vec![URI], None), (vec![URI, OTHER], Some(OTHER))] {
        let uris = |rows: &[&str]| rows.iter().map(|uri| uri.to_string()).collect::<Vec<_>>();
        let mut r = Rig::new(60_000);
        let rt = engine::runtime_handle().unwrap();
        let mut device = device(&rt);
        engine::set_repeat(true, false).unwrap();
        engine::load_queue(uris(&[&left[..], &[GONE]].concat()), 0, true, 0, String::new(), false).unwrap();
        rt.block_on(device.drain());
        r.next("that it plays", |e| matches!(e, PlayerEvent::Playing { .. }).then_some(()));
        engine::set_queue_order(uris(&left), 0).unwrap();
        rt.block_on(device.drain());
        assert_eq!(device.next_uri(), next, "the row is still there");
        device.listen();
        let (mut device, taken) = asked_for_the_next(device, Some(GONE));
        assert!(!taken);
        assert_eq!((device.current_uri().as_str(), device.next_uri()), (URI, next), "the queue has moved");
        r.settled();
        assert!(!device.listen().iter().any(|e| matches!(e, PlayerEvent::Stopped { .. })), "the music is stopped");
        engine::set_repeat(false, false).unwrap();
        r.settled();
    }
}

/// The first song of a shuffled list, on repeat, is passed over at every refill: with 81 songs the rows shown never
/// hold it again, and picked from a list shown before it was looked for round after round.
#[test]
fn a_song_the_repeated_queue_never_comes_back_to_is_refused() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let mut r = Rig::new(60_000);
    let rt = engine::runtime_handle().unwrap();
    let mut device = device(&rt);
    engine::set_repeat(true, false).unwrap();
    let others = (101..=180).map(|n| format!("spotify:track:{n:022}"));
    engine::load_queue(std::iter::once(URI.to_string()).chain(others).collect(), 0, true, 0, String::new(), false).unwrap();
    rt.block_on(device.drain());
    device.shuffled_as_by_a_transfer();
    let (device, taken) = asked_for_the_next(device, None);
    assert!(taken);
    let shown = |device: &OfflineCommands| (device.current_uri(), device.next_uri().map(str::to_owned));
    let before = shown(&device);
    assert_ne!(before.0, URI);
    let (device, taken) = asked_for_the_next(device, Some(URI));
    assert!(!taken);
    assert_eq!(shown(&device), before, "the queue has moved");
    engine::set_repeat(false, false).unwrap();
    r.settled();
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
    // C-7: a song taken out of the catalogue.
    assert!(refused_by_the_catalogue(&librespot_core::spclient::SpClientError::NotFound.into()));
    for lost in [Error::unavailable(MetadataError::Empty), librespot_core::spclient::SpClientError::ExpectedEntry("data").into(), Error::unavailable("the server is down"),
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

/// The account's word: `device` is the active one, and plays or not.
fn the_account_says(device: &str, playing: bool) {
    use librespot_protocol::{connect::Cluster, player::PlayerState};
    crate::remote::set_cluster(Cluster {
        active_device_id: device.into(),
        player_state: Some(PlayerState { is_playing: playing, ..Default::default() }).into(),
        ..Default::default()
    });
}

/// Undoes what a test said of the account.
struct NoAccount;
impl Drop for NoAccount {
    fn drop(&mut self) {
        crate::remote::clear();
        crate::remote::set_sibling(String::new());
        host_device::nothing_chosen();
    }
}

/// B-4, A-6: a song that had been waiting for the session does not start over
/// the music another device began meanwhile. What the account said before the
/// gap does not count, and what it says now is waited for.
#[test]
fn a_song_that_waited_for_the_network_leaves_the_music_to_a_pc() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let _account = NoAccount;
    let mut r = Rig::new(60_000);
    let rt = engine::runtime_handle().unwrap();
    let _device = device(&rt);
    let after = |device: &'static str, playing: bool| {
        the_account_says("", false); // before the gap nobody had it
        rt.block_on(host_device::load_that_waited(async move {
            tokio::time::sleep(Duration::from_millis(200)).await;
            the_account_says(device, playing);
        }))
    };
    host_device::nothing_chosen();
    assert!(after("", false), "nobody has the music: the song goes on");
    r.playing();
    assert!(!after("pc", true), "the PC was stopped");
    r.next("that it let go", |e| matches!(e, PlayerEvent::Stopped { .. }).then_some(()));
    // Soloist on this same phone is no other device.
    crate::remote::set_sibling("soloist".into());
    assert!(after("soloist", true));
    // Nor is one that the account still names, paused there a while ago (C-5).
    crate::remote::set_sibling(String::new());
    assert!(after("pc", false), "nobody is listening to the PC");
    // Nor is the PC in the way of a song chosen here a moment ago.
    engine::listener_chose();
    assert!(after("pc", true), "a tap on this phone is a choice");
}

/// B-4: a phone playing by itself (a file, no network) tells the account when
/// the session is back, but not over a PC that began to play meanwhile.
#[test]
fn the_song_this_phone_is_on_is_not_put_over_a_pcs() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let _account = NoAccount;
    let mut r = Rig::new(60_000);
    let rt = engine::runtime_handle().unwrap();
    let _device = device(&rt);
    r.player.load(SpotifyUri::from_uri(URI).unwrap(), true, 0);
    r.next("that it plays", |e| matches!(e, PlayerEvent::Playing { .. }).then_some(()));
    r.settled();
    host_device::nothing_chosen();
    the_account_says("pc", true);
    assert!(host_device::adopt().is_err());
    the_account_says("pc", false);
    assert!(host_device::adopt().is_ok(), "nobody is playing there");
    the_account_says("pc", true);
    engine::listener_chose();
    assert!(host_device::adopt().is_ok(), "chosen here after");
}

/// B-4: a phone whose song has run out is silent, and says so.
#[test]
fn a_phone_at_the_end_of_its_song_is_not_playing() {
    let _serial = crate::manual_offline_tests::SOURCE_TEST.lock().unwrap_or_else(|e| e.into_inner());
    let mut r = Rig::new(1_200);
    r.player.load(SpotifyUri::from_uri(URI).unwrap(), true, 0);
    r.next("that it plays", |e| matches!(e, PlayerEvent::Playing { .. }).then_some(()));
    r.settled();
    assert!(engine::active_here());
    r.next("that it is over", |e| matches!(e, PlayerEvent::EndOfTrack { early: false, .. }).then_some(()));
    r.settled();
    assert!(!engine::active_here());
}
