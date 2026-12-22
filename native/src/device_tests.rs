//! The Connect device itself (Spirc) on the real player, offline: what it does
//! with the player's events and with the account's word about the volume. Until
//! 22/12 nothing here was tested, and that is where the volume that went up by
//! itself was (review B, B-2 and B-8).
use std::time::{Duration, Instant};
use librespot_connect::OfflineCommands;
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
