//! JNI entry points for the native Spotify playback core.
//!
//! The Kotlin side owns OAuth and the UI; this crate owns the librespot session,
//! the audio pipeline and the player state machine. Everything crossing the JNI
//! boundary is either a primitive or a UTF-8 string, so there is no shared
//! ownership to reason about.

mod recovery_policy;
mod catalog;
mod collection;
mod downloads;
mod playlists;
mod rootlist_rules;
mod playlist_add_rules;
mod playlist_remove_rules;
mod playlist_revision_rules;
mod release_rules;
mod inactive_rules;
mod sounding;
mod engine;
mod local_player;
#[cfg(test)]
mod manual_offline_tests;
#[cfg(test)]
mod let_go_tests;
#[cfg(test)]
mod device_tests;
#[cfg(test)]
#[path = "../vendor/librespot-connect/src/previous.rs"]
mod previous;
mod events;
mod ffi;
mod pathfinder;
mod remote;
mod sink;

use jni::sys::{jint, JNI_VERSION_1_6};
use jni::JavaVM;
use std::ffi::c_void;

/// A log line with every Spotify URI cut to its scheme. Errors of any kind end
/// up in these lines, and what was played has no place in the phone's log.
#[cfg(any(test, all(target_os = "android", feature = "device-log")))]
fn without_uris(line: &str) -> String {
    let mut parts = line.split("spotify:");
    let mut out = parts.next().unwrap_or_default().to_owned();
    for part in parts {
        out.push_str("spotify:…");
        out.push_str(part.trim_start_matches(|c: char| c.is_alphanumeric() || ":_-%.".contains(c)));
    }
    out
}

#[cfg(test)]
#[test]
fn a_log_line_never_holds_a_uri() {
    assert_eq!(without_uris("play: on spotify:track:4uLU6hMCjMI75M1A2tKUQC, then <spotify:user:a.b-c%20d:collection>"),
        "play: on spotify:…, then <spotify:…>");
    assert_eq!(without_uris("play: another device has playback, ignoring"), "play: another device has playback, ignoring");
}

/// Called by the Android runtime when `System.loadLibrary` maps this object.
///
/// cpal's AAudio host needs a `JavaVM` + application `Context` to resolve the
/// output device, and it reads both from `ndk_context`. Nothing else in the
/// crate may touch audio before this has run.
#[no_mangle]
pub extern "system" fn JNI_OnLoad(vm: JavaVM, _reserved: *mut c_void) -> jint {
    // The Android packages link the release core. Third-party log records
    // can include account names and entire Connect payloads even on errors:
    // only this crate's are kept, and only in a build that asks for them.
    #[cfg(all(target_os = "android", feature = "device-log"))]
    {
        android_logger::init_once(
            android_logger::Config::default()
                .with_max_level(log::LevelFilter::Info)
                .with_tag("squarecore")
                .format(|out, record| {
                    let line = format!("{}: {}", record.module_path().unwrap_or_default(), record.args());
                    out.write_str(&without_uris(&line))
                })
                .with_filter(
                    android_logger::FilterBuilder::new()
                        .filter_level(log::LevelFilter::Off)
                        .filter_module(env!("CARGO_CRATE_NAME"), log::LevelFilter::Info)
                        .build(),
                ),
        );
    }

    // The context object itself is attached later from Kotlin via
    // `nativeInit`, because JNI_OnLoad has no Context to hand us.
    engine::store_java_vm(vm);
    JNI_VERSION_1_6
}
