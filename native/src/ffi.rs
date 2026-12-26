//! Raw JNI exports for `dev.lelonio.square.nativecore.NativeBridge`.
//!
//! Every function follows the same contract: do the work, and on failure throw
//! `java.lang.IllegalStateException` with the engine's error message. Kotlin
//! therefore never has to check return codes.

use crate::playlist_remove_rules::Chosen;
use crate::{catalog, collection, downloads, engine, playlists, sink};
use jni::objects::{JClass, JObject, JString};
use jni::sys::{jboolean, jint, jlong, jstring, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;
use librespot_core::network::{NetworkAuthority, Snapshot};
use std::collections::HashMap;
use std::sync::{LazyLock, Mutex};

const EXCEPTION: &str = "java/lang/IllegalStateException";

/// Return a `String` result to Java, or throw and return null.
///
/// Null is only ever seen by the JVM while an exception is already pending, so
/// Kotlin's non-null return types are not actually violated.
fn string_or_throw(env: &mut JNIEnv, result: engine::EngineResult<String>) -> jstring {
    match result.and_then(|value| {
        env.new_string(value)
            .map_err(|e| format!("could not allocate a Java string: {e}"))
    }) {
        Ok(s) => s.into_raw(),
        Err(message) => {
            let _ = env.throw_new(EXCEPTION, message);
            JObject::null().into_raw() as jstring
        }
    }
}

/// Convert an engine result into either a value or a pending Java exception.
///
/// The returned `T` is meaningless once an exception is pending; callers return
/// it anyway because the JVM discards the value as soon as it unwinds.
fn or_throw<T: Default>(env: &mut JNIEnv, result: engine::EngineResult<T>) -> T {
    match result {
        Ok(value) => value,
        Err(message) => {
            let _ = env.throw_new(EXCEPTION, message);
            T::default()
        }
    }
}


/// Runs `f`, turning a panic into a Java exception rather than an abort.
///
/// The Rust side owns audio decoding, the Connect state machine and a good deal
/// of reverse-engineered parsing, and a panic in any of it used to end the
/// process: the crash was a track change away and left nothing to read. A
/// panic is still a bug, but it should cost the action, not the app.
fn guard<T: Default>(
    env: &mut JNIEnv,
    what: &str,
    f: impl FnOnce() -> engine::EngineResult<T>,
) -> T {
    match std::panic::catch_unwind(std::panic::AssertUnwindSafe(f)) {
        Ok(result) => or_throw(env, result),
        Err(_) => {
            // The payload is not logged: a panic message can carry whatever was
            // being processed, and that is the user's listening.
            log::error!("panic in {what}");
            let _ = env.throw_new(EXCEPTION, format!("{what} failed"));
            T::default()
        }
    }
}

/// [guard] for the calls that answer with a string.
fn guard_string(
    env: &mut JNIEnv,
    what: &str,
    f: impl FnOnce() -> engine::EngineResult<String>,
) -> jstring {
    match std::panic::catch_unwind(std::panic::AssertUnwindSafe(f)) {
        Ok(result) => string_or_throw(env, result),
        Err(_) => {
            log::error!("panic in {what}");
            let _ = env.throw_new(EXCEPTION, format!("{what} failed"));
            JObject::null().into_raw() as jstring
        }
    }
}

fn read_string(env: &mut JNIEnv, s: &JString) -> engine::EngineResult<String> {
    env.get_string(s)
        .map(|v| v.into())
        .map_err(|e| format!("invalid string argument: {e}"))
}

// Only cancellation handles live here. Each check has its own network lifetime,
// even when the playback service is asleep. Never borrow or mutate ENGINE.
static IDENTITY_CHECKS: LazyLock<Mutex<HashMap<jlong, NetworkAuthority>>> =
    LazyLock::new(Default::default);

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeOpenIdentityCheck(
    mut env: JNIEnv, _class: JClass, revision: jlong,
) -> jlong {
    guard(&mut env, "OpenIdentityCheck", || {
        use std::sync::atomic::{AtomicI64, Ordering};
        static NEXT: AtomicI64 = AtomicI64::new(1);
        let id = NEXT.fetch_add(1, Ordering::Relaxed);
        let policy = NetworkAuthority::new(Snapshot { revision: revision as u64, manual: false });
        IDENTITY_CHECKS.lock().unwrap_or_else(|e| e.into_inner()).insert(id, policy);
        Ok(id)
    })
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeCloseIdentityCheck(
    mut env: JNIEnv, _class: JClass, id: jlong,
) {
    guard(&mut env, "CloseIdentityCheck", || {
        let policy = IDENTITY_CHECKS.lock().unwrap_or_else(|e| e.into_inner()).remove(&id);
        if let Some(policy) = policy { policy.close(); }
        Ok(())
    });
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeIdentifyGrant(
    mut env: JNIEnv, _class: JClass, id: jlong, token: JString,
) -> jstring {
    let token = read_string(&mut env, &token);
    guard_string(&mut env, "IdentifyGrant", || {
        use librespot_core::{authentication::Credentials, Session, SessionConfig};
        const FAILED: &str = "Spotify identity unavailable";
        let policy = IDENTITY_CHECKS.lock().unwrap_or_else(|e| e.into_inner())
            .get(&id).cloned().ok_or(FAILED)?;
        let lease = policy.lease().map_err(|_| FAILED)?;
        let credentials = Credentials::with_access_token(token.map_err(|_| FAILED)?);
        let rt = tokio::runtime::Builder::new_current_thread().enable_all().build().map_err(|_| FAILED)?;
        let answer = rt.block_on(async {
            // Default generates a fresh device UUID. No cache or credential writer.
            let session = Session::new_with_network(SessionConfig::default(), None, lease);
            let result = tokio::time::timeout(std::time::Duration::from_secs(12),
                session.identify_grant(credentials)).await;
            session.shutdown();
            result
        });
        rt.shutdown_background();
        answer.map_err(|_| FAILED)?.map_err(|_| FAILED)?
            .filter(|name| !name.trim().is_empty()).ok_or_else(|| FAILED.to_owned())
    })
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeInitContext(
    mut env: JNIEnv,
    _class: JClass,
    context: JObject,
) {
    guard(&mut env, "InitContext", || engine::init_android_context(&context));
}

/// Register the Kotlin `AudioOutput` the sink writes PCM to.
///
/// Must be called before playback starts; without it the sink has nowhere to
/// send audio and every write fails.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeSetAudioOutput(
    mut env: JNIEnv,
    _class: JClass,
    output: JObject,
) {
    // Read outside the guard: these borrow `env`, and the guard borrows it too.
    let output = env
        .new_global_ref(&output)
        .map_err(|e| format!("failed to pin the audio output: {e}"));
    guard(&mut env, "SetAudioOutput", || output.map(sink::set_output));
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeStart(
    mut env: JNIEnv,
    _class: JClass,
    client_id: JString,
    device_name: JString,
    device_id: JString,
    access_token: JString,
    credentials_dir: JString,
    cache_dir: JString,
    language: JString,
    bitrate_kbps: jni::sys::jint,
    crossfade_ms: jni::sys::jint,
    listener: JObject,
) {
    // Every argument is read before the guard: reading borrows `env`, and so
    // does the guard itself.
    let arguments: engine::EngineResult<(
        String,
        String,
        String,
        String,
        String,
        String,
        String,
        jni::objects::GlobalRef,
    )> = (|| {
        Ok((
            read_string(&mut env, &client_id)?,
            read_string(&mut env, &device_name)?,
            read_string(&mut env, &device_id).unwrap_or_default(),
            read_string(&mut env, &access_token)?,
            read_string(&mut env, &credentials_dir)?,
            read_string(&mut env, &cache_dir)?,
            read_string(&mut env, &language).unwrap_or_default(),
            env.new_global_ref(&listener)
                .map_err(|e| format!("failed to pin listener: {e}"))?,
        ))
    })();

    guard(&mut env, "Start", || {
        let (
            client_id,
            device_name,
            device_id,
            access_token,
            credentials_dir,
            cache_dir,
            language,
            listener,
        ) = arguments?;
        engine::start(
            &client_id,
            &device_name,
            &device_id,
            &access_token,
            &credentials_dir,
            &cache_dir,
            &language,
            bitrate_kbps,
            crossfade_ms,
            listener,
        )
    });
}

/// Explicit phone API; legacy nativeStart keeps its existing signature and semantics.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeStartLocal(
    mut env: JNIEnv, _class: JClass, client_id: JString, device_name: JString,
    device_id: JString, credentials_dir: JString, cache_dir: JString, language: JString,
    bitrate_kbps: jint, crossfade_ms: jint, source: JString, revision: jlong,
    manual: jboolean, listener: JObject,
) -> jlong {
    let args: engine::EngineResult<_> = (|| Ok((
        read_string(&mut env, &client_id)?, read_string(&mut env, &device_name)?,
        read_string(&mut env, &device_id)?, read_string(&mut env, &credentials_dir)?,
        read_string(&mut env, &cache_dir)?, read_string(&mut env, &language)?,
        read_string(&mut env, &source)?,
        env.new_global_ref(&listener).map_err(|e| e.to_string())?,
    )))();
    guard(&mut env, "StartLocal", || {
        if revision < 0 { return Err("invalid network revision".into()); }
        let (client, name, device, credentials, cache, language, source, listener) = args?;
        engine::start_local(&client, &name, &device, &credentials, &cache, &language,
            bitrate_kbps, crossfade_ms, listener, revision as u64, manual != JNI_FALSE, &source).map(|h| h as jlong)
    })
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeApplyNetworkSnapshot(
    mut env: JNIEnv, _class: JClass, handle: jlong, revision: jlong, manual: jboolean,
) -> jlong {
    guard(&mut env, "ApplyNetworkSnapshot", || {
        if handle <= 0 || revision < 0 { return Err("invalid network owner/revision".into()); }
        engine::apply_network_snapshot(handle as u64, librespot_core::network::Snapshot {
            revision: revision as u64, manual: manual != JNI_FALSE,
        }).map(|r| r as jlong)
    })
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeEnsureOnline(
    mut env: JNIEnv, _class: JClass, handle: jlong, revision: jlong, token: JString,
) {
    let token = read_string(&mut env, &token);
    guard(&mut env, "EnsureOnline", || {
        if handle <= 0 || revision < 0 { return Err("invalid network owner/revision".into()); }
        engine::ensure_online(handle as u64, revision as u64, &token?)
    });
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeBindDownloadSource(
    mut env: JNIEnv, _class: JClass, handle: jlong, source: JString,
) {
    let source = read_string(&mut env, &source);
    guard(&mut env, "BindDownloadSource", || engine::bind_download_source(handle as u64, &source?));
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeLoadQueue(
    mut env: JNIEnv,
    _class: JClass,
    uris_json: JString,
    index: jint,
    start_playing: jboolean,
    position_ms: jint,
    context_uri: JString,
    play_as_context: jboolean,
) {
    // JSON rather than a jobjectArray: the Kotlin side already serialises track
    // lists for the catalogue calls, and one decoder is easier to keep correct
    // than two ways of crossing the same boundary.
    let context = read_string(&mut env, &context_uri).unwrap_or_default();
    let raw = match read_string(&mut env, &uris_json) {
        Ok(value) => value,
        Err(message) => {
            let _ = env.throw_new(EXCEPTION, message);
            return;
        }
    };
    guard(&mut env, "LoadQueue", || {
        serde_json::from_str::<Vec<String>>(&raw)
            .map_err(|e| format!("bad queue: {e}"))
            .and_then(|uris| {
            engine::load_queue(
                uris,
                index.max(0) as u32,
                start_playing == JNI_TRUE,
                position_ms.max(0) as u32,
                context,
                play_as_context == JNI_TRUE,
            )
        })
    });
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeLoadOwnedQueue(
    mut env: JNIEnv,
    _class: JClass,
    uris_json: JString,
    index: jint,
    start_playing: jboolean,
    position_ms: jint,
    context_uri: JString,
    play_as_context: jboolean,
    restore_nonce: JString,
) {
    // JSON rather than a jobjectArray: the Kotlin side already serialises track
    // lists for the catalogue calls, and one decoder is easier to keep correct
    // than two ways of crossing the same boundary.
    let nonce = match read_string(&mut env, &restore_nonce) {
        Ok(value) if value.len() == 36 && value.chars().all(|c| c.is_ascii_hexdigit() || c == '-') => value,
        _ => { let _ = env.throw_new(EXCEPTION, "invalid restore nonce"); return; }
    };
    let context = read_string(&mut env, &context_uri).unwrap_or_default();
    let raw = match read_string(&mut env, &uris_json) {
        Ok(value) => value,
        Err(message) => {
            let _ = env.throw_new(EXCEPTION, message);
            return;
        }
    };
    guard(&mut env, "LoadQueue", || {
        serde_json::from_str::<Vec<String>>(&raw)
            .map_err(|e| format!("bad queue: {e}"))
            .and_then(|uris| {
            engine::load_queue_owned(
                uris,
                index.max(0) as u32,
                start_playing == JNI_TRUE,
                position_ms.max(0) as u32,
                context,
                play_as_context == JNI_TRUE,
                Some(nonce),
            )
        })
    });
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeNext(
    mut env: JNIEnv,
    _class: JClass,
) {
    guard(&mut env, "Next", || engine::next());
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativePrevious(
    mut env: JNIEnv,
    _class: JClass,
) {
    guard(&mut env, "Previous", || engine::previous());
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeSetSoloistOwns(
    _env: JNIEnv,
    _class: JClass,
    on: jboolean,
) {
    engine::set_soloist_owns(on == JNI_TRUE);
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeSetKeepSounding(
    _env: JNIEnv,
    _class: JClass,
    on: jboolean,
) {
    engine::set_keep_sounding(on == JNI_TRUE);
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeSetConnectHidden(
    _env: JNIEnv,
    _class: JClass,
    hidden: jboolean,
) {
    engine::set_connect_hidden(hidden == JNI_TRUE);
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeIsSounding(
    _env: JNIEnv,
    _class: JClass,
) -> jboolean {
    crate::sink::sounding() as jboolean
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeSetShuffle(
    mut env: JNIEnv,
    _class: JClass,
    shuffle: jboolean,
) {
    guard(&mut env, "SetShuffle", || engine::set_shuffle(shuffle == JNI_TRUE));
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeSetRepeat(
    mut env: JNIEnv,
    _class: JClass,
    repeat_context: jboolean,
    repeat_track: jboolean,
) {
    guard(&mut env, "SetRepeat", || engine::set_repeat(repeat_context == JNI_TRUE, repeat_track == JNI_TRUE));
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativePlay(
    mut env: JNIEnv,
    _class: JClass,
) {
    guard(&mut env, "Play", || engine::play());
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativePause(
    mut env: JNIEnv,
    _class: JClass,
) {
    guard(&mut env, "Pause", || engine::pause());
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeStop(
    mut env: JNIEnv,
    _class: JClass,
) {
    guard(&mut env, "Stop", || engine::stop());
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeSeek(
    mut env: JNIEnv,
    _class: JClass,
    position_ms: jlong,
) {
    guard(&mut env, "Seek", || engine::seek(position_ms.clamp(0, u32::MAX as jlong) as u32));
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeSetVolume(
    mut env: JNIEnv,
    _class: JClass,
    volume: jint,
) {
    guard(&mut env, "SetVolume", || engine::set_volume(volume.clamp(0, u16::MAX as jint) as u16));
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeSetConnectVolume(
    mut env: JNIEnv,
    _class: JClass,
    volume: jint,
) {
    guard(&mut env, "SetConnectVolume", || engine::set_connect_volume(volume.clamp(0, u16::MAX as jint) as u16));
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeVolume(
    mut env: JNIEnv,
    _class: JClass,
) -> jint {
    guard(&mut env, "Volume", || engine::volume().map(|v| v as jint))
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeIsConnected(
    _env: JNIEnv,
    _class: JClass,
) -> jboolean {
    if engine::is_connected() {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

// --- Catalogue lookups, all over the access point rather than the Web API ---

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeUsername(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guard_string(&mut env, "Username", || catalog::username())

}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeWebToken(
    mut env: JNIEnv,
    _class: JClass,
    scopes: JString,
) -> jstring {
    let scopes = match read_string(&mut env, &scopes) {
        Ok(value) => value,
        Err(e) => {
            let _ = env.throw_new("java/lang/IllegalStateException", e);
            return std::ptr::null_mut();
        }
    };
    guard_string(&mut env, "WebToken", || engine::web_token(&scopes))
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeAddToPlaylist(
    mut env: JNIEnv,
    _class: JClass,
    playlist_uri: JString,
    track_uri: JString,
) {
    let (playlist, track) = match (
        read_string(&mut env, &playlist_uri),
        read_string(&mut env, &track_uri),
    ) {
        (Ok(playlist), Ok(track)) => (playlist, track),
        (Err(message), _) | (_, Err(message)) => {
            let _ = env.throw_new(EXCEPTION, format!("unsent: {message}"));
            return;
        }
    };
    guard(&mut env, "AddToPlaylist", || {
        playlists::add_track(&playlist, &track)
    })
}

/// L5: many tracks at the end of a playlist, or into Liked Songs when
/// `playlist_uri` is the account's collection. The list crosses as JSON, as the
/// queue does (see `nativeLoadQueue`). Answers how many went in; an error
/// carries that count as `added:<n>:`, and `mark` is what one of those said of
/// the first of these chunks, empty when there is nothing in doubt about it.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeAddTracksToPlaylist(
    mut env: JNIEnv,
    _class: JClass,
    playlist_uri: JString,
    uris_json: JString,
    mark: JString,
) -> jint {
    let strings = read_string(&mut env, &playlist_uri)
        .and_then(|playlist| Ok((playlist, read_string(&mut env, &uris_json)?, read_string(&mut env, &mark)?)));
    let (playlist, raw, mark) = match strings {
        Ok(strings) => strings,
        Err(message) => {
            let _ = env.throw_new(EXCEPTION, format!("added:0:unsent: {message}"));
            return 0;
        }
    };
    guard(&mut env, "AddTracksToPlaylist", || {
        let uris =
            serde_json::from_str::<Vec<String>>(&raw).map_err(|e| format!("added:0:unsent: bad track list: {e}"))?;
        let added = if playlist.ends_with(":collection") {
            collection::like_many(&uris)?
        } else {
            playlists::add_tracks(&playlist, &uris, &mark)?
        };
        Ok(added.min(i32::MAX as usize) as jint)
    })
}

/// The copy to remove is said as `playlist_remove_rules::Chosen`, a JSON list of
/// its fields after the song: which copy, of how many, when it was put in, and
/// some of the page's other rows. Never as a position, which the page does not
/// know. See `playlists::remove_track`.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeRemoveCopyFromPlaylist(
    mut env: JNIEnv,
    _class: JClass,
    playlist_uri: JString,
    track_uri: JString,
    copy_json: JString,
) -> jstring {
    let strings = read_string(&mut env, &playlist_uri).and_then(|playlist| {
        Ok((playlist, read_string(&mut env, &track_uri)?, read_string(&mut env, &copy_json)?))
    });
    let (playlist, track, raw) = match strings {
        Ok(strings) => strings,
        Err(message) => {
            let _ = env.throw_new(EXCEPTION, format!("unsent: {message}"));
            return JObject::null().into_raw() as jstring;
        }
    };
    guard_string(&mut env, "RemoveFromPlaylist", || {
        let (copy, of, added, others) = serde_json::from_str::<(usize, usize, i64, Vec<(String, i64)>)>(&raw)
            .map_err(|e| format!("unsent: no copy chosen: {e}"))?;
        playlists::remove_track(&playlist, &Chosen { uri: &track, copy, of, added, others: &others })
    })
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeSetInRootlist(
    mut env: JNIEnv,
    _class: JClass,
    playlist_uri: JString,
    keep: jboolean,
) {
    let playlist = match read_string(&mut env, &playlist_uri) {
        Ok(value) => value,
        Err(message) => {
            let _ = env.throw_new(EXCEPTION, message);
            return;
        }
    };
    guard(&mut env, "SetInRootlist", || {
        playlists::set_in_rootlist(&playlist, keep == JNI_TRUE)
    })
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeCreatePlaylist(
    mut env: JNIEnv,
    _class: JClass,
    name: JString,
) -> jstring {
    let name = match read_string(&mut env, &name) {
        Ok(value) => value,
        Err(message) => {
            let _ = env.throw_new(EXCEPTION, format!("unsent: {message}"));
            return JObject::null().into_raw() as jstring;
        }
    };
    guard_string(&mut env, "CreatePlaylist", || playlists::create_playlist(&name))
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeKeepNewPlaylist(
    mut env: JNIEnv,
    _class: JClass,
    playlist_uri: JString,
    public: jboolean,
) {
    let playlist = match read_string(&mut env, &playlist_uri) {
        Ok(value) => value,
        Err(message) => {
            let _ = env.throw_new(EXCEPTION, message);
            return;
        }
    };
    guard(&mut env, "KeepNewPlaylist", || {
        playlists::keep_new_playlist(&playlist, public == JNI_TRUE)
    })
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeSetPlaylistName(
    mut env: JNIEnv,
    _class: JClass,
    playlist_uri: JString,
    name: JString,
) {
    let (playlist, name) = match (read_string(&mut env, &playlist_uri), read_string(&mut env, &name)) {
        (Ok(playlist), Ok(name)) => (playlist, name),
        (Err(message), _) | (_, Err(message)) => {
            let _ = env.throw_new(EXCEPTION, message);
            return;
        }
    };
    guard(&mut env, "SetPlaylistName", || playlists::set_playlist_name(&playlist, &name))
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeSetLiked(
    mut env: JNIEnv,
    _class: JClass,
    track_uri: JString,
    liked: jboolean,
) {
    let track = match read_string(&mut env, &track_uri) {
        Ok(value) => value,
        Err(message) => {
            let _ = env.throw_new(EXCEPTION, message);
            return;
        }
    };
    guard(&mut env, "SetLiked", || {
        if liked == JNI_TRUE {
            collection::like(&track)
        } else {
            collection::unlike(&track)
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeCollectionUri(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guard_string(&mut env, "CollectionUri", || catalog::collection_uri())

}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeRootlist(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guard_string(&mut env, "Rootlist", || catalog::rootlist())

}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeContextTracks(
    mut env: JNIEnv,
    _class: JClass,
    uri: JString,
) -> jstring {
    let uri = match read_string(&mut env, &uri) {
        Ok(value) => value,
        Err(message) => {
            let _ = env.throw_new(EXCEPTION, message);
            return JObject::null().into_raw() as jstring;
        }
    };
    guard_string(&mut env, "ContextTracks", || catalog::context_tracks(&uri))

}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeAccessToken(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guard_string(&mut env, "AccessToken", catalog::access_token)
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeTrackVideo(
    mut env: JNIEnv,
    _class: JClass,
    uri: JString,
) -> jstring {
    let uri = match read_string(&mut env, &uri) {
        Ok(value) => value,
        Err(message) => {
            let _ = env.throw_new(EXCEPTION, message);
            return JObject::null().into_raw() as jstring;
        }
    };
    guard_string(&mut env, "TrackVideo", || catalog::track_video(&uri))
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeFriendActivity(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guard_string(&mut env, "FriendActivity", catalog::friend_activity)
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativePlaylistName(
    mut env: JNIEnv,
    _class: JClass,
    uri: JString,
) -> jstring {
    let uri = match read_string(&mut env, &uri) {
        Ok(value) => value,
        Err(message) => {
            let _ = env.throw_new(EXCEPTION, message);
            return JObject::null().into_raw() as jstring;
        }
    };
    guard_string(&mut env, "PlaylistName", || catalog::playlist_name(&uri))
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativePlaylistCover(
    mut env: JNIEnv,
    _class: JClass,
    uri: JString,
) -> jstring {
    let uri = match read_string(&mut env, &uri) {
        Ok(value) => value,
        Err(message) => {
            let _ = env.throw_new(EXCEPTION, message);
            return JObject::null().into_raw() as jstring;
        }
    };
    guard_string(&mut env, "PlaylistCover", || catalog::playlist_cover(&uri))

}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeArtist(
    mut env: JNIEnv,
    _class: JClass,
    artist_uri: JString,
) -> jstring {
    let uri = match read_string(&mut env, &artist_uri) {
        Ok(value) => value,
        Err(message) => {
            let _ = env.throw_new(EXCEPTION, message);
            return JObject::null().into_raw() as jstring;
        }
    };
    guard_string(&mut env, "Artist", || catalog::artist(&uri))
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeCanvas(
    mut env: JNIEnv,
    _class: JClass,
    track_uri: JString,
) -> jstring {
    let uri = match read_string(&mut env, &track_uri) {
        Ok(value) => value,
        Err(message) => {
            let _ = env.throw_new(EXCEPTION, message);
            return JObject::null().into_raw() as jstring;
        }
    };
    guard_string(&mut env, "Canvas", || catalog::canvas(&uri))

}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeLyrics(
    mut env: JNIEnv,
    _class: JClass,
    track_uri: JString,
) -> jstring {
    let uri = match read_string(&mut env, &track_uri) {
        Ok(value) => value,
        Err(message) => {
            let _ = env.throw_new(EXCEPTION, message);
            return JObject::null().into_raw() as jstring;
        }
    };
    guard_string(&mut env, "Lyrics", || catalog::lyrics(&uri))

}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeTrackRelatives(
    mut env: JNIEnv,
    _class: JClass,
    track_uri: JString,
) -> jstring {
    let uri = match read_string(&mut env, &track_uri) {
        Ok(value) => value,
        Err(message) => {
            let _ = env.throw_new(EXCEPTION, message);
            return JObject::null().into_raw() as jstring;
        }
    };
    guard_string(&mut env, "TrackRelatives", || catalog::track_relatives(&uri))

}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeTracksMetadata(
    mut env: JNIEnv,
    _class: JClass,
    uris_json: JString,
) -> jstring {
    let json = match read_string(&mut env, &uris_json) {
        Ok(value) => value,
        Err(message) => {
            let _ = env.throw_new(EXCEPTION, message);
            return JObject::null().into_raw() as jstring;
        }
    };
    guard_string(&mut env, "TracksMetadata", || catalog::tracks_metadata(&json))

}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeStateAcks(
    _env: JNIEnv,
    _class: JClass,
) -> jlong {
    engine::state_acks() as jlong
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeIsEstablished(
    _env: JNIEnv,
    _class: JClass,
) -> jboolean {
    std::panic::catch_unwind(engine::is_established).unwrap_or(false) as jboolean
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeSpircLost(
    _env: JNIEnv,
    _class: JClass,
) -> jboolean {
    engine::spirc_lost() as jboolean
}

/// Rebuilds the player with a new bitrate and crossfade.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeSetQuality(
    mut env: JNIEnv,
    _class: JClass,
    bitrate_kbps: jint,
    crossfade_ms: jint,
) {
    guard(&mut env, "SetQuality", || {
        engine::set_quality(bitrate_kbps, crossfade_ms)
    });
}

/// What the Connect device will say it is, for the next start. The watch build
/// calls this with "smartwatch"; the phone never does and stays a smartphone.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeSetDeviceType(
    mut env: JNIEnv,
    _class: JClass,
    kind: JString,
) {
    let kind = read_string(&mut env, &kind);
    guard(&mut env, "SetDeviceType", || engine::set_device_type(&kind?));
}

/// Changes the quality asked for from the next track on, with no rebuild.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeSetBitrate(
    mut env: JNIEnv,
    _class: JClass,
    bitrate_kbps: jint,
) {
    guard(&mut env, "SetBitrate", || engine::set_bitrate(bitrate_kbps));
}

/// Changes the crossfade from the next transition on, without touching the quality.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeSetCrossfade(
    mut env: JNIEnv,
    _class: JClass,
    crossfade_ms: jint,
) {
    guard(&mut env, "SetCrossfade", || engine::set_crossfade(crossfade_ms));
}

/// Asks for a session and a Connect device, when there is none.
///
/// Returns at once; the outcome arrives as a `session` event. `force` skips
/// the backoff a failed attempt left behind.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeReconnect(
    mut env: JNIEnv,
    _class: JClass,
    force: jboolean,
) {
    guard(&mut env, "Reconnect", || engine::reconnect(force == JNI_TRUE));
}

/// Whether a handshake is in flight.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeIsConnecting(
    _env: JNIEnv,
    _class: JClass,
) -> jboolean {
    engine::is_connecting() as jboolean
}

/// Whether the Connect device knows the track the player is on.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeIsAdopted(
    _env: JNIEnv,
    _class: JClass,
) -> jboolean {
    engine::is_adopted() as jboolean
}

/// Asks the account what every device is doing, now.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeRefreshCluster(
    mut env: JNIEnv,
    _class: JClass,
) {
    guard(&mut env, "RefreshCluster", engine::refresh_cluster);
}

/// The queue around what the account's active device is playing.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeRemoteQueue(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guard_string(&mut env, "RemoteQueue", || Ok(crate::remote::queue_json()))
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeQueueForEdit(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guard_string(&mut env, "QueueForEdit", || Ok(crate::remote::queue_for_edit()))
}

/// Whether the account is playing on a device that is not this one.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativePlaybackElsewhere(
    _env: JNIEnv,
    _class: JClass,
) -> jboolean {
    engine::elsewhere_active() as jboolean
}

/// Whether music is coming out of that device; see engine::elsewhere_plays.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativePlaybackElsewherePlays(
    _env: JNIEnv,
    _class: JClass,
) -> jboolean {
    engine::elsewhere_plays() as jboolean
}

/// The listener chose something to hear on this phone; see engine::listener_chose.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeListenerChose(
    _env: JNIEnv,
    _class: JClass,
) {
    engine::listener_chose();
}

/// Soloist's Connect id on this phone; see remote::set_sibling.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeSetSiblingDevice(
    mut env: JNIEnv,
    _class: JClass,
    id: JString,
) {
    if let Ok(id) = env.get_string(&id) {
        crate::remote::set_sibling(id.into());
    }
}

/// The device the account plays on when it is not this one, or "".
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativePlaybackElsewhereDevice(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guard_string(&mut env, "PlaybackElsewhereDevice", || Ok(engine::elsewhere_device().unwrap_or_default()))
}

/// Republishes the queue as its real context, before handing playback over.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativePublishContext(
    mut env: JNIEnv,
    _class: JClass,
    position_ms: jint,
) -> jboolean {
    guard(&mut env, "PublishContext", || {
        engine::publish_context(position_ms.max(0) as u32)
    }) as jboolean
}

/// Starts playing here what another device was playing.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeResumeHere(
    mut env: JNIEnv,
    _class: JClass,
    context_uri: JString,
    track_uri: JString,
    position_ms: jint,
) {
    let context = read_string(&mut env, &context_uri).unwrap_or_default();
    let track = read_string(&mut env, &track_uri);
    guard(&mut env, "ResumeHere", || {
        engine::resume_here(&context, &track?, position_ms.max(0) as u32)
    });
}

/// Takes the account's playback for this device.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeTakeOver(
    mut env: JNIEnv,
    _class: JClass,
) {
    guard(&mut env, "TakeOver", engine::take_over);
}

/// Brings the account's playback to this device; see `engine::pull_playback`.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativePullPlayback(
    mut env: JNIEnv,
    _class: JClass,
) {
    guard(&mut env, "PullPlayback", engine::pull_playback);
}

/// Moves the account's playback to another device; see `remote::transfer_to`.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeTransferTo(
    mut env: JNIEnv,
    _class: JClass,
    device_id: JString,
) {
    let id = read_string(&mut env, &device_id);
    guard(&mut env, "TransferTo", || crate::remote::transfer_to(&id?));
}

/// The account's personalised home, as raw JSON from Spotify's gateway.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeHomeFeed(
    mut env: JNIEnv,
    _class: JClass,
    time_zone: JString,
    language: JString,
    hash: JString,
    app_version: JString,
) -> jstring {
    let zone = read_string(&mut env, &time_zone).unwrap_or_default();
    let language = read_string(&mut env, &language).unwrap_or_default();
    let hash = read_string(&mut env, &hash).unwrap_or_default();
    let app_version = read_string(&mut env, &app_version).unwrap_or_default();
    guard_string(&mut env, "HomeFeed", || {
        crate::pathfinder::home(&zone, &language, &hash, &app_version)
    })
}

/// Any of the gateway's persisted queries, by name and hash; raw JSON back.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeGatewayQuery(
    mut env: JNIEnv,
    _class: JClass,
    operation: JString,
    hash: JString,
    variables: JString,
    language: JString,
    app_version: JString,
) -> jstring {
    let operation = read_string(&mut env, &operation).unwrap_or_default();
    let hash = read_string(&mut env, &hash).unwrap_or_default();
    let variables = read_string(&mut env, &variables).unwrap_or_default();
    let language = read_string(&mut env, &language).unwrap_or_default();
    let app_version = read_string(&mut env, &app_version).unwrap_or_default();
    guard_string(&mut env, "GatewayQuery", || {
        crate::pathfinder::gateway(&operation, &hash, &variables, &language, &app_version)
    })
}

/// The account's saved tracks, as raw JSON from Spotify's gateway.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeLikedSongs(
    mut env: JNIEnv,
    _class: JClass,
    variables: JString,
    language: JString,
    hash: JString,
    app_version: JString,
) -> jstring {
    let variables = read_string(&mut env, &variables).unwrap_or_default();
    let language = read_string(&mut env, &language).unwrap_or_default();
    let hash = read_string(&mut env, &hash).unwrap_or_default();
    let app_version = read_string(&mut env, &app_version).unwrap_or_default();
    guard_string(&mut env, "LikedSongs", || {
        crate::pathfinder::liked_songs(&variables, &language, &hash, &app_version)
    })
}

/// This device's own Connect id.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeDeviceId(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guard_string(&mut env, "DeviceId", crate::remote::device_id)
}

/// A new running order for the queue already loaded; see `engine::set_queue_order`.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeSetQueueOrder(
    mut env: JNIEnv,
    _class: JClass,
    uris_json: JString,
    index: jint,
) {
    // JSON, like the load above and for the same reason.
    let raw = match read_string(&mut env, &uris_json) {
        Ok(value) => value,
        Err(message) => {
            let _ = env.throw_new(EXCEPTION, message);
            return;
        }
    };
    guard(&mut env, "SetQueueOrder", || {
        serde_json::from_str::<Vec<String>>(&raw)
            .map_err(|e| format!("bad queue: {e}"))
            .and_then(|uris| engine::set_queue_order(uris, index.max(0) as u32))
    });
}

/// What this device itself is playing, straight from its Connect state.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativePlayingHere(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guard_string(&mut env, "PlayingHere", engine::playing_here)
}

/// What the account is playing, wherever it is playing it.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeRemoteState(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guard_string(&mut env, "RemoteState", || Ok(crate::remote::state_json()))
}

/// Every Connect device the account can see, this one included.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeRemoteDevices(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guard_string(&mut env, "RemoteDevices", || {
        Ok(crate::remote::devices_json())
    })
}

/// Sends one command, as Spotify's own clients word it, to another device.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeRemoteCommand(
    mut env: JNIEnv,
    _class: JClass,
    device_id: JString,
    body: JString,
) {
    let device_id = read_string(&mut env, &device_id);
    let body = read_string(&mut env, &body);
    guard(&mut env, "RemoteCommand", || {
        crate::remote::command(&device_id?, body?)
    });
}

/// Takes a track out of another device's queue, or moves it within it.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeRemoteQueueEdit(
    mut env: JNIEnv,
    _class: JClass,
    device_id: JString,
    op: JString,
    uid: JString,
    before: JString,
) {
    let device_id = read_string(&mut env, &device_id);
    let op = read_string(&mut env, &op);
    let uid = read_string(&mut env, &uid);
    let before = read_string(&mut env, &before);
    guard(&mut env, "RemoteQueueEdit", || {
        crate::remote::edit_queue(&device_id?, &op?, &uid?, &before?)
    });
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeRemoteVolume(
    mut env: JNIEnv,
    _class: JClass,
    device_id: JString,
    volume: jint,
) {
    let device_id = read_string(&mut env, &device_id);
    guard(&mut env, "RemoteVolume", || {
        crate::remote::set_volume(&device_id?, volume.clamp(0, u16::MAX as i32) as u16)
    });
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeShutdown(
    _env: JNIEnv,
    _class: JClass,
) {
    let _ = std::panic::catch_unwind(engine::shutdown);
}

/// Whether there is no Connect device right now.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeIsOffline(
    _env: JNIEnv,
    _class: JClass,
) -> jboolean {
    engine::is_offline() as jboolean
}

// --------------------------------------------------------------- downloads

/// Where downloads are kept. Called before anything is downloaded, and again
/// if the listener moves the store to a memory card.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeSetDownloadRoot(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
) {
    let path = read_string(&mut env, &path);
    guard(&mut env, "SetDownloadRoot", || {
        downloads::set_root(&path?)
    });
}

/// Downloads one track and answers with the sidecar that was written.
///
/// Blocks for as long as the download takes, which is why the Kotlin side calls
/// it from the download queue's own worker rather than from anything the
/// listener is waiting on.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeDownloadTrack(
    mut env: JNIEnv,
    _class: JClass,
    track_uri: JString,
    bitrate_kbps: jint,
) -> jstring {
    let uri = match read_string(&mut env, &track_uri) {
        Ok(value) => value,
        Err(message) => {
            let _ = env.throw_new(EXCEPTION, message);
            return JObject::null().into_raw() as jstring;
        }
    };
    guard_string(&mut env, "DownloadTrack", || {
        downloads::download_track(&uri, bitrate_kbps)
    })
}

/// The same download into a root of the caller's choosing; see
/// `downloads::download_track_into`. Blocking, like [nativeDownloadTrack].
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeDownloadTrackInto(
    mut env: JNIEnv,
    _class: JClass,
    track_uri: JString,
    bitrate_kbps: jint,
    root: JString,
) -> jstring {
    let arguments = read_string(&mut env, &track_uri).and_then(|uri| Ok((uri, read_string(&mut env, &root)?)));
    let (uri, root) = match arguments {
        Ok(value) => value,
        Err(message) => {
            let _ = env.throw_new(EXCEPTION, message);
            return JObject::null().into_raw() as jstring;
        }
    };
    guard_string(&mut env, "DownloadTrackInto", || {
        downloads::download_track_into(&uri, bitrate_kbps, &root)
    })
}

/// A download fetched with another device's key; see
/// `downloads::download_with_sidecar`. Blocking, like [nativeDownloadTrack].
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeDownloadWithSidecar(
    mut env: JNIEnv,
    _class: JClass,
    sidecar: JString,
) -> jstring {
    let sidecar = match read_string(&mut env, &sidecar) {
        Ok(value) => value,
        Err(message) => {
            let _ = env.throw_new(EXCEPTION, message);
            return JObject::null().into_raw() as jstring;
        }
    };
    guard_string(&mut env, "DownloadWithSidecar", || {
        downloads::download_with_sidecar(&sidecar)
    })
}

/// The sidecar of a downloaded track as JSON, or `null` if it is not here.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeDownloadState(
    mut env: JNIEnv,
    _class: JClass,
    track_uri: JString,
) -> jstring {
    let uri = match read_string(&mut env, &track_uri) {
        Ok(value) => value,
        Err(message) => {
            let _ = env.throw_new(EXCEPTION, message);
            return JObject::null().into_raw() as jstring;
        }
    };
    guard_string(&mut env, "DownloadState", || downloads::stored(&uri))
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeRemoveDownload(
    mut env: JNIEnv,
    _class: JClass,
    track_uri: JString,
) {
    let uri = read_string(&mut env, &track_uri);
    guard(&mut env, "RemoveDownload", || {
        downloads::remove_track(&uri?)
    });
}

/// Asks a download in progress to stop at the end of its current chunk.
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeCancelDownload(
    mut env: JNIEnv,
    _class: JClass,
    track_uri: JString,
) {
    let uri = read_string(&mut env, &track_uri);
    guard(&mut env, "CancelDownload", || downloads::cancel(&uri?));
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativeRetireNetworkOwner(
    mut env: JNIEnv, _class: JClass, handle: jlong,
) {
    guard(&mut env, "RetireNetworkOwner", || engine::retire_network_owner(handle as u64));
}

#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativePushNetworkScope(
    mut env: JNIEnv, _class: JClass, handle: jlong, revision: jlong,
) { guard(&mut env, "PushNetworkScope", || engine::push_network_scope(handle as u64, revision as u64)); }
#[no_mangle]
pub extern "system" fn Java_dev_lelonio_square_nativecore_NativeBridge_nativePopNetworkScope(
    mut env: JNIEnv, _class: JClass,
) { guard(&mut env, "PopNetworkScope", engine::pop_network_scope); }
