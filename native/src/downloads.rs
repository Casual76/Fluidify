//! Keeping tracks on the phone, and finding them again.
//!
//! A download here is the file Spotify's CDN serves, byte for byte, still
//! encrypted with its own AES key — plus a small JSON sidecar holding that key
//! and the handful of metadata fields the player would otherwise have gone to
//! the network for. Nothing is decrypted on the way in.
//!
//! That choice is what keeps the feature small. `player.rs` already knows how
//! to turn one of these files into sound: it is exactly what arrives when a
//! track is streamed, and what librespot's own cache stores. So the offline
//! path is the online path with the first three steps removed, rather than a
//! second decoder, a second normalisation rule and a second set of bugs. It
//! also means a download is no more extractable than the cache already was.
//!
//! Layout under the root the Kotlin side chooses:
//!
//! ```text
//! <root>/.nomedia
//! <root>/audio/<xx>/<rest of the track id>        the encrypted file
//! <root>/meta/<xx>/<rest of the track id>.json    the sidecar
//! ```
//!
//! Sharded on the first byte of the id for the same reason librespot's cache
//! is: several thousand files in one directory is a directory nothing
//! enumerates quickly, and a library of downloads gets there.
//!
//! The sidecar is written last and atomically, so its presence is the single
//! signal that a download is complete. A `.part` file beside the audio is a
//! download in progress or an interrupted one, and either way it is where the
//! next attempt resumes from.

use crate::engine::{self, EngineResult};
use http::{header::RANGE, Method, Request, StatusCode};
use http_body_util::BodyExt;
use librespot_core::{cdn_url::CdnUrl, session::Session, spotify_uri::SpotifyUri, FileId, SpotifyId};
use librespot_metadata::audio::{AudioFileFormat, AudioItem, UniqueFields};
use librespot_playback::config::{DownloadLookup, DownloadedTrack};
use serde_json::{json, Value};
use std::{
    collections::HashSet,
    fs,
    io::Write,
    path::{Path, PathBuf},
    sync::{Arc, Mutex},
};

/// How much is asked for in one request.
///
/// Small enough that a cancellation is acted on promptly and the progress ring
/// moves, large enough that a three-minute track is a couple of dozen requests
/// rather than hundreds.
const CHUNK: usize = 512 * 1024;

/// How many times one chunk is retried before the download gives up.
///
/// The CDN URL is re-resolved between attempts: the usual reason a chunk fails
/// on a phone is that the signed URL expired while the queue was working
/// through a long playlist, and that is fixed by asking for a new one rather
/// than by waiting.
const CHUNK_ATTEMPTS: u32 = 3;

/// A mirror that says nothing for this long, before its answer or in the
/// middle of it, is not going to. Counted from the last bytes and not over the
/// whole chunk: a watch on its phone's Bluetooth can need longer than this for
/// one, and tried again from its start that chunk would never be had.
const CHUNK_TIMEOUT: std::time::Duration = std::time::Duration::from_secs(if cfg!(test) { 2 } else { 30 });

/// The same for what is asked of Spotify itself before the file: what the
/// track is, and where its file is. The library waits for those answers for as
/// long as the line stays open. The key is left alone, for it has a limit of
/// its own in librespot-core: see `audio_key::request`.
const ANSWER_TIMEOUT: std::time::Duration = CHUNK_TIMEOUT;

/// How long a download that is waiting for the network takes to hear that it
/// is not wanted any more.
const STOP_LOOK: std::time::Duration = std::time::Duration::from_millis(200);

/// What a download says when Spotify is refusing to hand out audio keys.
///
/// Matched by the Kotlin queue, so it stays a stable string.
pub const KEY_THROTTLED: &str = "audio keys are being refused";

/// Where downloads live. Set from Kotlin before the engine starts, and again if
/// the listener moves them to a memory card.
static ROOT: Mutex<Option<PathBuf>> = Mutex::new(None);

/// Track ids whose download has been asked to stop.
///
/// Checked between chunks. A cancelled download keeps its `.part` file: the
/// listener may have cancelled a whole queue because it started on mobile data,
/// and throwing away what was already paid for would be a poor answer to that.
static CANCELLED: Mutex<Option<HashSet<String>>> = Mutex::new(None);

pub fn set_root(path: &str) -> EngineResult<()> {
    let root = PathBuf::from(path);
    fs::create_dir_all(root.join("audio")).map_err(|e| format!("download dir failed: {e}"))?;
    fs::create_dir_all(root.join("meta")).map_err(|e| format!("download dir failed: {e}"))?;

    // Only matters on a memory card, where the store sits under a path a media
    // scanner will walk. Harmless on internal storage, and cheaper than
    // deciding which of the two this is.
    let _ = fs::File::create(root.join(".nomedia"));

    *ROOT.lock().map_err(|_| "download root poisoned")? = Some(root);
    Ok(())
}

fn root() -> Option<PathBuf> {
    ROOT.lock().ok()?.clone()
}

/// `<root>/<kind>/<xx>/<rest>`, with the id split the way librespot splits it.
///
/// `None` for anything that is not a hex id. Ids arrive from sidecars written
/// by another device (see [`fetch_known`]), and one carrying `/` or `..` would
/// otherwise name a file anywhere under the app's storage.
fn shard(root: &Path, kind: &str, id: &str, suffix: &str) -> Option<PathBuf> {
    if id.len() < 3 || !id.bytes().all(|b| b.is_ascii_hexdigit()) {
        return None;
    }
    let mut path = root.join(kind).join(&id[0..2]);
    path.push(format!("{}{suffix}", &id[2..]));
    Some(path)
}

fn audio_path(root: &Path, id: &str) -> Option<PathBuf> {
    shard(root, "audio", id, "")
}

fn meta_path(root: &Path, id: &str) -> Option<PathBuf> {
    shard(root, "meta", id, ".json")
}

/// The base-16 track id, which is what everything here is keyed on.
///
/// Not the URI: the same track reached through a different market carries the
/// same id, and the id is also what the audio-key request is made with.
fn track_key(uri: &SpotifyUri) -> EngineResult<String> {
    let id: SpotifyId = uri.try_into().map_err(|_| "not a playable uri".to_string())?;
    id.to_base16().map_err(|e| format!("bad track id: {e}"))
}

fn hex_to_bytes(hex: &str) -> Option<Vec<u8>> {
    // Checked as bytes first: slicing `&hex[i..i + 2]` through a multi-byte
    // character panics, and this runs on librespot's player thread, outside
    // anything that catches it.
    if hex.len() % 2 != 0 || !hex.bytes().all(|b| b.is_ascii_hexdigit()) {
        return None;
    }
    (0..hex.len())
        .step_by(2)
        .map(|i| u8::from_str_radix(&hex[i..i + 2], 16).ok())
        .collect()
}

fn bytes_to_hex(bytes: &[u8]) -> String {
    bytes.iter().map(|b| format!("{b:02x}")).collect()
}

/// The name a format is stored under, and back again.
///
/// Spelled out rather than stored as the protobuf number, because the sidecar
/// outlives this build of the app: a number that shifted meaning in a later
/// version of the protocol would quietly make old downloads play as something
/// else, while a name that is no longer recognised simply fails the lookup and
/// the track streams as it always did.
fn format_name(format: AudioFileFormat) -> &'static str {
    match format {
        AudioFileFormat::OGG_VORBIS_96 => "OGG_VORBIS_96",
        AudioFileFormat::OGG_VORBIS_160 => "OGG_VORBIS_160",
        AudioFileFormat::OGG_VORBIS_320 => "OGG_VORBIS_320",
        AudioFileFormat::MP3_96 => "MP3_96",
        AudioFileFormat::MP3_160 => "MP3_160",
        AudioFileFormat::MP3_160_ENC => "MP3_160_ENC",
        AudioFileFormat::MP3_256 => "MP3_256",
        AudioFileFormat::MP3_320 => "MP3_320",
        AudioFileFormat::AAC_24 => "AAC_24",
        AudioFileFormat::AAC_48 => "AAC_48",
        AudioFileFormat::AAC_160 => "AAC_160",
        AudioFileFormat::AAC_320 => "AAC_320",
        AudioFileFormat::MP4_128 => "MP4_128",
        AudioFileFormat::FLAC_FLAC => "FLAC_FLAC",
        AudioFileFormat::FLAC_FLAC_24BIT => "FLAC_FLAC_24BIT",
        AudioFileFormat::XHE_AAC_12 => "XHE_AAC_12",
        AudioFileFormat::XHE_AAC_16 => "XHE_AAC_16",
        AudioFileFormat::XHE_AAC_24 => "XHE_AAC_24",
        AudioFileFormat::OTHER5 => "OTHER5",
    }
}

fn format_from_name(name: &str) -> Option<AudioFileFormat> {
    Some(match name {
        "OGG_VORBIS_96" => AudioFileFormat::OGG_VORBIS_96,
        "OGG_VORBIS_160" => AudioFileFormat::OGG_VORBIS_160,
        "OGG_VORBIS_320" => AudioFileFormat::OGG_VORBIS_320,
        "MP3_96" => AudioFileFormat::MP3_96,
        "MP3_160" => AudioFileFormat::MP3_160,
        "MP3_160_ENC" => AudioFileFormat::MP3_160_ENC,
        "MP3_256" => AudioFileFormat::MP3_256,
        "MP3_320" => AudioFileFormat::MP3_320,
        "AAC_24" => AudioFileFormat::AAC_24,
        "AAC_48" => AudioFileFormat::AAC_48,
        "AAC_160" => AudioFileFormat::AAC_160,
        "AAC_320" => AudioFileFormat::AAC_320,
        "MP4_128" => AudioFileFormat::MP4_128,
        "FLAC_FLAC" => AudioFileFormat::FLAC_FLAC,
        "FLAC_FLAC_24BIT" => AudioFileFormat::FLAC_FLAC_24BIT,
        "XHE_AAC_12" => AudioFileFormat::XHE_AAC_12,
        "XHE_AAC_16" => AudioFileFormat::XHE_AAC_16,
        "XHE_AAC_24" => AudioFileFormat::XHE_AAC_24,
        "OTHER5" => AudioFileFormat::OTHER5,
        _ => return None,
    })
}

/// Roughly what a format is worth, so a download can be compared with the copy
/// already on disk without the caller knowing anything about codecs.
///
/// Only the ordering matters. A track already downloaded at 320 is not fetched
/// again because some playlist asked for it at 160.
fn format_rank(format: AudioFileFormat) -> u32 {
    match format {
        AudioFileFormat::XHE_AAC_12 => 12,
        AudioFileFormat::XHE_AAC_16 => 16,
        AudioFileFormat::AAC_24 | AudioFileFormat::XHE_AAC_24 => 24,
        AudioFileFormat::AAC_48 => 48,
        AudioFileFormat::OGG_VORBIS_96 | AudioFileFormat::MP3_96 => 96,
        AudioFileFormat::MP4_128 => 128,
        AudioFileFormat::OGG_VORBIS_160
        | AudioFileFormat::MP3_160
        | AudioFileFormat::MP3_160_ENC
        | AudioFileFormat::AAC_160 => 160,
        AudioFileFormat::MP3_256 => 256,
        AudioFileFormat::OGG_VORBIS_320
        | AudioFileFormat::MP3_320
        | AudioFileFormat::AAC_320
        | AudioFileFormat::OTHER5 => 320,
        AudioFileFormat::FLAC_FLAC => 1000,
        AudioFileFormat::FLAC_FLAC_24BIT => 1100,
    }
}

/// Formats in the order this download would like them.
///
/// The same shape as the table in `player.rs`, and deliberately so: a
/// downloaded track should be the track that would have been streamed, not a
/// different master. Ogg leads at every rung, because it is what carries
/// Spotify's normalisation packet.
fn preferred_formats(kbps: i32) -> [AudioFileFormat; 7] {
    match kbps {
        k if k <= 96 => [
            AudioFileFormat::OGG_VORBIS_96,
            AudioFileFormat::MP3_96,
            AudioFileFormat::OGG_VORBIS_160,
            AudioFileFormat::MP3_160,
            AudioFileFormat::MP3_256,
            AudioFileFormat::OGG_VORBIS_320,
            AudioFileFormat::MP3_320,
        ],
        k if k <= 160 => [
            AudioFileFormat::OGG_VORBIS_160,
            AudioFileFormat::MP3_160,
            AudioFileFormat::OGG_VORBIS_96,
            AudioFileFormat::MP3_96,
            AudioFileFormat::MP3_256,
            AudioFileFormat::OGG_VORBIS_320,
            AudioFileFormat::MP3_320,
        ],
        _ => [
            AudioFileFormat::OGG_VORBIS_320,
            AudioFileFormat::MP3_320,
            AudioFileFormat::MP3_256,
            AudioFileFormat::OGG_VORBIS_160,
            AudioFileFormat::MP3_160,
            AudioFileFormat::OGG_VORBIS_96,
            AudioFileFormat::MP3_96,
        ],
    }
}

// ---------------------------------------------------------------- the sidecar

fn read_sidecar(path: &Path) -> Option<Value> {
    serde_json::from_str(&fs::read_to_string(path).ok()?).ok()
}

fn matches_song(value: &Value, uri: &str, id: &str) -> bool {
    value.get("uri").and_then(Value::as_str) == Some(uri)
        && value.get("trackId").and_then(Value::as_str) == Some(id)
}

// Asking for a hidden song again must not put an incomplete or mismatched copy back in the index.
fn reusable(value: &Value, uri: &str, id: &str, audio: &Path, wanted: u32) -> bool {
    matches_song(value, uri, id)
        && value.get("format").and_then(Value::as_str).and_then(format_from_name)
            .is_some_and(|format| format_rank(format) >= wanted)
        && value.get("durationMs").and_then(Value::as_u64).is_some()
        && value.get("key").and_then(Value::as_str)
            .is_some_and(|key| key.len() == 32 && key.bytes().all(|b| b.is_ascii_hexdigit()))
        && fs::metadata(audio).is_ok_and(|file| file.is_file() && file.len() > 0
            && value.get("bytes").and_then(Value::as_u64) == Some(file.len()))
}

/// Writes the sidecar through a temporary file, so it is either the old one or
/// the new one and never half of either.
fn write_sidecar(path: &Path, value: &Value) -> Result<(), String> {
    let parent = path.parent().ok_or("sidecar has no directory")?;
    fs::create_dir_all(parent).map_err(|e| format!("sidecar dir failed: {e}"))?;
    let tmp = path.with_extension("json.tmp");
    fs::write(&tmp, value.to_string().as_bytes())
        .map_err(|e| format!("sidecar write failed: {e}"))?;
    fs::rename(&tmp, path).map_err(|e| format!("sidecar rename failed: {e}"))
}

/// What the player needs to play a downloaded track, or `None` if there is not
/// a complete download for it.
///
/// Deliberately reads from disk on every call. See `DownloadLookup` in
/// `librespot-playback`'s `config.rs` for why a cached map would be worse.
fn lookup_track_at(root: &Path, track_id: &SpotifyId, source: Option<&SourceBinding>) -> Option<DownloadedTrack> {
    let id = track_id.to_base16().ok()?;
    let meta = meta_path(&root, &id)?;
    let path = audio_path(&root, &id)?;

    let value = read_sidecar(&meta)?;
    if let Some(binding) = source {
        // Check the exact account entry on the same read that supplies playback metadata.
        let uri = value.get("uri")?.as_str()?;
        if binding.records.get(uri) != Some(&id)
            || value.get("trackId")?.as_str()? != id
            || track_key(&SpotifyUri::from_uri(uri).ok()?).ok()? != id
        {
            return None;
        }
    }
    let format = format_from_name(value.get("format")?.as_str()?)?;

    let key = value
        .get("key")
        .and_then(Value::as_str)
        .and_then(hex_to_bytes)
        .and_then(|bytes| <[u8; 16]>::try_from(bytes.as_slice()).ok());

    if !path.is_file() { return None; }
    let strings = |field: &str| -> Vec<String> {
        value
            .get(field)
            .and_then(Value::as_array)
            .map(|list| {
                list.iter()
                    .filter_map(Value::as_str)
                    .map(str::to_string)
                    .collect()
            })
            .unwrap_or_default()
    };

    Some(DownloadedTrack {
        is_current: None,
        path,
        key,
        format,
        name: value
            .get("name")
            .and_then(Value::as_str)
            .unwrap_or_default()
            .to_string(),
        duration_ms: value.get("durationMs").and_then(Value::as_u64)? as u32,
        is_explicit: value
            .get("isExplicit")
            .and_then(Value::as_bool)
            .unwrap_or(false),
        album: value
            .get("album")
            .and_then(Value::as_str)
            .unwrap_or_default()
            .to_string(),
        album_artists: strings("albumArtists"),
        number: value.get("number").and_then(Value::as_u64).unwrap_or(0) as u32,
        disc_number: value.get("discNumber").and_then(Value::as_u64).unwrap_or(0) as u32,
    })
}

/// The lookup handed to `PlayerConfig` when the engine is built.
pub fn lookup() -> DownloadLookup {
    Arc::new(move |id| lookup_track_at(&root()?, id, None))
}

/// A phone player only reads records authorized by its current local account binding.
/// Snapshot identity is immutable; replacing it revokes readers captured by an old load.
#[derive(Clone, PartialEq, Eq, serde::Deserialize)]
pub struct SourceBinding {
    pub owner: String,
    pub namespace: String,
    pub root: PathBuf,
    pub records: std::collections::HashMap<String, String>,
}
static SOURCE: Mutex<Option<Arc<SourceBinding>>> = Mutex::new(None);
static SOURCE_OWNER: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);
pub fn begin_source_owner() { SOURCE_OWNER.fetch_add(1, std::sync::atomic::Ordering::SeqCst); }
pub fn retire_source_owner() { begin_source_owner(); clear_source(); }
pub fn bind_source(binding: SourceBinding) -> EngineResult<()> {
    if binding.owner.is_empty() || binding.namespace.is_empty() || !binding.root.is_absolute() {
        return Err("invalid local download binding".into());
    }
    let mut source = SOURCE.lock().map_err(|_| "source binding poisoned")?;
    if source.as_deref() != Some(&binding) { *source = Some(Arc::new(binding)); }
    Ok(())
}
pub fn source_identity() -> Option<(String, String, PathBuf)> {
    let binding = SOURCE.lock().ok()?.clone()?;
    Some((binding.owner.clone(), binding.namespace.clone(), binding.root.clone()))
}
pub fn clear_source() { if let Ok(mut source) = SOURCE.lock() { *source = None; } }
pub fn scoped_lookup() -> DownloadLookup {
    let owner = SOURCE_OWNER.load(std::sync::atomic::Ordering::SeqCst);
    let expected = Mutex::new(source_identity());
    Arc::new(move |track| {
        if SOURCE_OWNER.load(std::sync::atomic::Ordering::SeqCst) != owner { return None; }
        let binding = SOURCE.lock().ok()?.clone()?;
        let identity = (binding.owner.clone(), binding.namespace.clone(), binding.root.clone());
        let mut expected = expected.lock().ok()?;
        if expected.is_none() { *expected = Some(identity.clone()); }
        if expected.as_ref() != Some(&identity) { return None; }
        drop(expected);
        let id = track.to_base16().ok()?;
        if !binding.records.values().any(|record| record == &id) { return None; }
        let mut result = lookup_track_at(&binding.root, track, Some(binding.as_ref()))?;
        if result.key.is_none() { return None; }
        // An account/root/index change during file/key lookup cannot publish to the new owner.
        let current = SOURCE.lock().ok()?.clone()?;
        if SOURCE_OWNER.load(std::sync::atomic::Ordering::SeqCst) != owner || !Arc::ptr_eq(&current, &binding) { return None; }
        let admitted_source = binding.clone();
        result.is_current = Some(Arc::new(move || SOURCE_OWNER.load(std::sync::atomic::Ordering::SeqCst) == owner &&
            SOURCE.lock().ok().and_then(|source| source.clone()).is_some_and(|source| Arc::ptr_eq(&source, &admitted_source))));
        Some(result)
    })
}

// -------------------------------------------------------------- what is there

/// The sidecar for a track as JSON, or `"null"` when it is not downloaded.
pub fn stored(uri: &str) -> EngineResult<String> {
    let parsed = SpotifyUri::from_uri(uri).map_err(|e| format!("bad uri {uri}: {e}"))?;
    let id = track_key(&parsed)?;
    let Some(root) = root() else {
        return Ok("null".to_string());
    };
    let Some(meta) = meta_path(&root, &id) else {
        return Ok("null".to_string());
    };
    match read_sidecar(&meta) {
        Some(value) if matches_song(&value, uri, &id) => Ok(value.to_string()),
        _ => Ok("null".to_string()),
    }
}

/// Removes a download. Missing is not an error: the caller is asking for the
/// track to be gone, and it is.
pub fn remove_track(uri: &str) -> EngineResult<()> {
    let parsed = SpotifyUri::from_uri(uri).map_err(|e| format!("bad uri {uri}: {e}"))?;
    let id = track_key(&parsed)?;
    let Some(root) = root() else { return Ok(()) };

    // The sidecar goes first. It is what the player looks for, so removing it
    // first means a load happening at this moment falls back to streaming
    // rather than opening a file that is about to disappear underneath it.
    if let Some(meta) = meta_path(&root, &id) {
        let _ = fs::remove_file(meta);
    }
    if let Some(audio) = audio_path(&root, &id) {
        let _ = fs::remove_file(&audio);
        let _ = fs::remove_file(audio.with_extension("part"));
    }
    Ok(())
}

fn cancelled(id: &str) -> bool {
    CANCELLED
        .lock()
        .ok()
        .and_then(|guard| guard.as_ref().map(|set| set.contains(id)))
        .unwrap_or(false)
}

fn clear_cancel(id: &str) {
    if let Ok(mut guard) = CANCELLED.lock() {
        if let Some(set) = guard.as_mut() {
            set.remove(id);
        }
    }
}

/// Whether a download may go on: asked before every request it makes.
fn go_on(session: &Session, id: &str) -> Result<(), String> {
    session.network().check().map_err(|e| e.to_string())?;
    if cancelled(id) {
        clear_cancel(id);
        return Err("cancelled".to_string());
    }
    Ok(())
}

/// `work`, dropped where it is when `id` is asked to stop. A request can wait
/// on the network for a good while, and whoever wants the engine closed (a
/// sign-out) waits for the download to be out of it.
async fn unless_stopped<T>(id: &str, work: impl std::future::Future<Output = Result<T, String>>) -> Result<T, String> {
    let stopped = async {
        while !cancelled(id) {
            tokio::time::sleep(STOP_LOOK).await;
        }
    };
    tokio::select! {
        biased;
        _ = stopped => {
            clear_cancel(id);
            Err("cancelled".to_string())
        }
        done = work => done,
    }
}

/// What Spotify answers to `asked`, within [`ANSWER_TIMEOUT`]. The error begins
/// with `failure`, by which the phone's queue knows a network that fails from a
/// song that is refused (DownloadQueue.NETWORK_FAILURES).
async fn answered<T, E: std::fmt::Display>(
    failure: &str,
    asked: impl std::future::Future<Output = Result<T, E>>,
) -> Result<T, String> {
    tokio::time::timeout(ANSWER_TIMEOUT, asked)
        .await
        .map_err(|_| format!("{failure}: no answer in time"))?
        .map_err(|e| format!("{failure}: {e}"))
}

/// Asks a download in progress to stop, whatever it is waiting for.
pub fn cancel(uri: &str) -> EngineResult<()> {
    let parsed = SpotifyUri::from_uri(uri).map_err(|e| format!("bad uri {uri}: {e}"))?;
    let id = track_key(&parsed)?;
    let mut guard = CANCELLED.lock().map_err(|_| "cancel set poisoned")?;
    guard.get_or_insert_with(HashSet::new).insert(id);
    Ok(())
}

// ------------------------------------------------------------------ the fetch

/// One ranged request against the CDN: the bytes, and the size of the whole
/// file as the response reports it.
async fn get_range(
    session: &Session,
    url: &str,
    offset: usize,
    length: usize,
) -> Result<(bytes::Bytes, usize), String> {
    let request = Request::builder()
        .method(&Method::GET)
        .uri(url)
        .header(RANGE, format!("bytes={}-{}", offset, offset + length - 1))
        .body(bytes::Bytes::new())
        .map_err(|e| format!("bad range request: {e}"))?;

    let response = tokio::time::timeout(CHUNK_TIMEOUT, session.http_client().request(request))
        .await
        .map_err(|_| "the CDN did not answer in time".to_string())?
        .map_err(|e| format!("CDN request failed: {e}"))?;

    let status = response.status();
    // Asking from the end of a file that is already whole: the CDN says the
    // range is past the end, and the size it is past is in `bytes */N`. A
    // `.part` that had every byte but had not been renamed yet (the process
    // went between the last write and the rename) failed on this for ever.
    if status == StatusCode::RANGE_NOT_SATISFIABLE {
        let total = response
            .headers()
            .get(http::header::CONTENT_RANGE)
            .and_then(|value| value.to_str().ok())
            .and_then(|range| range.rsplit('/').next())
            .and_then(|size| size.parse::<usize>().ok());
        if let Some(total) = total.filter(|total| offset >= *total) {
            return Ok((bytes::Bytes::new(), total));
        }
    }
    if status != StatusCode::PARTIAL_CONTENT {
        return Err(format!("CDN answered {status}, expected partial content"));
    }

    // `bytes 0-524287/8912345`: the part after the slash is the only place the
    // size of the whole file is stated, which is why this asks for a range even
    // for a file it intends to read in full.
    let range = response
        .headers()
        .get(http::header::CONTENT_RANGE)
        .and_then(|value| value.to_str().ok())
        .ok_or("the CDN did not say how big the file is")?;
    let total: usize = range
        .rsplit('/')
        .next()
        .and_then(|size| size.parse().ok())
        .ok_or_else(|| format!("could not read the file size out of {range:?}"))?;

    let mut body = response.into_body();
    let mut bytes = Vec::with_capacity(length.min(total));
    while let Some(frame) = tokio::time::timeout(CHUNK_TIMEOUT, body.frame())
        .await
        .map_err(|_| "CDN body failed: it stopped half way".to_string())?
    {
        let frame = frame.map_err(|e| format!("CDN body failed: {e}"))?;
        if let Some(data) = frame.data_ref() {
            bytes.extend_from_slice(data);
        }
    }

    Ok((bytes.into(), total))
}

/// The track to actually download, following Spotify's relinking if the one
/// asked for is not the one this account can play.
///
/// The same walk `player.rs` does before streaming. Without it, the tracks that
/// are silently swapped on playback would be the tracks that refuse to
/// download, which is a difference the listener would have no way to explain.
async fn resolve_item(session: &Session, uri: SpotifyUri) -> Result<AudioItem, String> {
    let item = answered("metadata failed", AudioItem::get_file(session, uri)).await?;

    if item.availability.is_err() {
        return Err("this track is not available on this account".to_string());
    }
    if !item.files.is_empty() {
        return Ok(item);
    }

    let Some(librespot_metadata::track::Tracks(alternatives)) = item.alternatives.clone() else {
        return Err("the track has no playable file".to_string());
    };

    for alternative in alternatives {
        if let Ok(other) = answered("metadata failed", AudioItem::get_file(session, alternative)).await {
            if other.availability.is_ok() && !other.files.is_empty() {
                return Ok(other);
            }
        }
    }

    Err("no alternative of this track can be played".to_string())
}

/// Downloads one track, resuming a part-finished one, and answers with the
/// sidecar it wrote.
///
/// Blocking: this is called from the Kotlin download queue's own worker thread,
/// which knows nothing about tokio. The runtime handle is taken before
/// blocking, exactly as the catalogue lookups do, so a download in progress
/// never holds up play or pause.
pub fn download_track(uri: &str, kbps: i32) -> EngineResult<String> {
    let session = engine::with_session(|session| session.clone())?;
    let uri = uri.to_string();
    let root = root().ok_or("downloads have no home yet")?;
    engine::runtime_handle()?.block_on(fetch(session, uri, kbps, root))
}

/// The same download into a root of the caller's choosing, leaving the store's
/// own alone.
///
/// For the phone fetching a track at the watch's quality to send it over: the
/// copy is the watch's, so it goes into a scratch area the phone empties after
/// sending, never into the phone's own library (where it would replace, or sit
/// beside, the listener's own download at another quality).
pub fn download_track_into(uri: &str, kbps: i32, root_path: &str) -> EngineResult<String> {
    let session = engine::with_session(|session| session.clone())?;
    let uri = uri.to_string();
    let root = PathBuf::from(root_path);
    fs::create_dir_all(root.join("audio")).map_err(|e| format!("staging dir failed: {e}"))?;
    fs::create_dir_all(root.join("meta")).map_err(|e| format!("staging dir failed: {e}"))?;
    engine::runtime_handle()?.block_on(fetch(session, uri, kbps, root))
}

/// Downloads the file another device already downloaded, with that device's key.
///
/// The watch's way of fetching a track the phone has at the same quality: the
/// phone's sidecar says which CDN file and which AES key, so the watch fetches
/// the very same bytes over its own Wi-Fi without asking Spotify for a key.
/// Audio-key requests are what Spotify throttles ("audio keys are being
/// refused"), and a watch filling up a playlist would otherwise be asking for
/// one per track. The sidecar is stored as it came, with this device's time.
pub fn download_with_sidecar(sidecar_json: &str) -> EngineResult<String> {
    let sidecar: Value =
        serde_json::from_str(sidecar_json).map_err(|e| format!("unreadable sidecar: {e}"))?;
    let session = engine::with_session(|session| session.clone())?;
    let root = root().ok_or("downloads have no home yet")?;
    engine::runtime_handle()?.block_on(fetch_known(session, sidecar, root))
}

async fn fetch_known(session: Session, mut sidecar: Value, root: PathBuf) -> Result<String, String> {
    let field = |name: &str| -> Result<String, String> {
        sidecar
            .get(name)
            .and_then(Value::as_str)
            .map(str::to_string)
            .ok_or_else(|| format!("the sidecar has no {name}"))
    };
    let uri_text = field("uri")?;
    let id = field("trackId")?;
    let format = format_from_name(&field("format")?).ok_or("unknown format in the sidecar")?;
    let file_bytes = hex_to_bytes(&field("fileId")?).ok_or("bad file id in the sidecar")?;
    if field("key").ok().and_then(|key| hex_to_bytes(&key)).map(|key| key.len()) != Some(16) {
        return Err("the sidecar carries no usable key".to_string());
    }
    let file_id = FileId::from_raw(&file_bytes);

    let audio = audio_path(&root, &id).ok_or("bad download path")?;
    let meta = meta_path(&root, &id).ok_or("bad download path")?;
    session.network().check().map_err(|e| e.to_string())?;
    clear_cancel(&id);

    // Already here at least as good: nothing to do, as with an ordinary download.
    if let Some(existing) = read_sidecar(&meta) {
        if reusable(&existing, &uri_text, &id, &audio, format_rank(format)) {
            return Ok(existing.to_string());
        }
    }

    let part = audio.with_extension("part");
    let done = fetch_file(&session, file_id, &id, &uri_text, &part).await?;
    session.network().check().map_err(|e| e.to_string())?;
    fs::rename(&part, &audio).map_err(|e| format!("could not store the download: {e}"))?;

    if let Some(object) = sidecar.as_object_mut() {
        object.insert("bytes".to_string(), json!(done));
        object.insert("downloadedAt".to_string(), json!(now_ms()));
    }
    session.network().check().map_err(|e| e.to_string())?;
    write_sidecar(&meta, &sidecar)?;
    log::debug!("downloaded with a supplied sidecar");
    engine::emit_online(session.network(), "download_done", &uri_text, done as i64);
    Ok(sidecar.to_string())
}

async fn fetch(session: Session, uri_text: String, kbps: i32, root: PathBuf) -> Result<String, String> {
    let uri = SpotifyUri::from_uri(&uri_text).map_err(|e| format!("bad uri {uri_text}: {e}"))?;
    let id = track_key(&uri)?;
    let audio = audio_path(&root, &id).ok_or("bad download path")?;
    let meta = meta_path(&root, &id).ok_or("bad download path")?;

    session.network().check().map_err(|e| e.to_string())?;
    clear_cancel(&id);

    let wanted = format_rank(preferred_formats(kbps)[0]);

    // Already here, and no worse than what was asked for. Answering with the
    // sidecar rather than an error is what makes the whole feature idempotent:
    // the queue can re-add a playlist, or two playlists can share a track, and
    // neither costs anything.
    if let Some(existing) = read_sidecar(&meta) {
        if reusable(&existing, &uri_text, &id, &audio, wanted) {
            return Ok(existing.to_string());
        }
    }

    let item = unless_stopped(&id, resolve_item(&session, uri.clone())).await?;
    let (format, file_id) = preferred_formats(kbps)
        .iter()
        .find_map(|format| item.files.get(format).map(|file| (*format, *file)))
        .ok_or("this track exists in no format the app can play")?;

    let track_id: SpotifyId = (&uri)
        .try_into()
        .map_err(|_| "not a playable uri".to_string())?;
    // Spotify hands out one AES key per file, and it refuses them when it
    // decides a session is asking too fast. That is a fact about the pace of
    // the queue, not about this track — librespot has already waited and tried
    // again by the time the error arrives here — so it is reported as its own
    // thing and the queue answers by slowing down rather than by giving up on
    // the song. See DownloadQueue, which treats this as a reason to wait.
    let audio_key = match session.audio_key().request(track_id, file_id).await {
        Ok(key) => key,
        Err(e) => {
            let refused = matches!(
                e.error
                    .downcast_ref::<librespot_core::audio_key::AudioKeyError>(),
                Some(librespot_core::audio_key::AudioKeyError::AesKey)
                    | Some(librespot_core::audio_key::AudioKeyError::Timeout)
            );
            return Err(if refused {
                format!("{KEY_THROTTLED}: {e}")
            } else {
                format!("no key for this track: {e}")
            });
        }
    };

    let part = audio.with_extension("part");
    let done = fetch_file(&session, file_id, &id, &uri_text, &part).await?;

    session.network().check().map_err(|e| e.to_string())?;
    fs::rename(&part, &audio).map_err(|e| format!("could not store the download: {e}"))?;

    // The same bytes may well be sitting in the 512 MB playback cache from the
    // last time this track was heard. Keeping both is paying twice for one
    // song, and the download is the copy that is meant to survive.
    if let Some(cache) = session.cache() {
        let _ = cache.remove_file(file_id);
    }

    let (album, album_artists, artists, number, disc_number) = match item.unique_fields {
        UniqueFields::Track {
            album,
            album_artists,
            artists,
            number,
            disc_number,
            ..
        } => {
            let artists = artists
                .0
                .into_iter()
                .map(|artist| {
                    json!({
                        "name": artist.name,
                        "uri": artist.id.to_uri().unwrap_or_default(),
                    })
                })
                .collect::<Vec<_>>();
            (album, album_artists, artists, number, disc_number)
        }
        _ => (String::new(), Vec::new(), Vec::new(), 0, 0),
    };

    // The biggest cover, kept as a URL. Offline the app reads the copy it
    // saved beside the track; this is what tells it which one that was, and
    // what it falls back to the moment there is a connection again.
    let cover = item
        .covers
        .iter()
        .max_by_key(|cover| cover.width.max(cover.height))
        .map(|cover| cover.url.clone())
        .unwrap_or_default();

    let sidecar = json!({
        "v": 1,
        "uri": uri_text,
        "trackId": id,
        "fileId": file_id.to_base16().unwrap_or_default(),
        "format": format_name(format),
        "bytes": done,
        "key": bytes_to_hex(&audio_key.0),
        "name": item.name,
        "durationMs": item.duration_ms,
        "isExplicit": item.is_explicit,
        "artists": artists,
        "album": album,
        "albumArtists": album_artists,
        "number": number,
        "discNumber": disc_number,
        "coverUrl": cover,
        "downloadedAt": now_ms(),
    });

    session.network().check().map_err(|e| e.to_string())?;
    write_sidecar(&meta, &sidecar)?;

    log::info!("download completed");
    engine::emit_online(session.network(), "download_done", &uri_text, done as i64);

    Ok(sidecar.to_string())
}

/// Fetches the CDN file into `part`, resuming from whatever is already there,
/// and answers with the number of bytes in the whole file.
///
/// The one copy of the chunk loop: an ordinary download, the watch's download
/// with a key it was given and the phone's staging for the watch all end up
/// here. Cancellation, retries with fresh URLs and the progress events are the
/// same for all three.
///
/// Stopped, it leaves in the `.part` whole pieces only: nothing is waited for
/// between the last byte of one and its being written.
async fn fetch_file(
    session: &Session,
    file_id: FileId,
    id: &str,
    uri_text: &str,
    part: &Path,
) -> Result<usize, String> {
    unless_stopped(id, fetch_chunks(session, file_id, id, uri_text, part)).await
}

async fn fetch_chunks(
    session: &Session,
    file_id: FileId,
    id: &str,
    uri_text: &str,
    part: &Path,
) -> Result<usize, String> {
    if let Some(parent) = part.parent() {
        fs::create_dir_all(parent).map_err(|e| format!("download dir failed: {e}"))?;
    }
    // Whose bytes the `.part` holds. The same track at another quality is
    // another file with the same name here, and resuming one from the other
    // spliced the head of one encoding onto the tail of the other — a file
    // that decodes into noise halfway through. The watch keeps the same
    // marker beside its own `.part` for the same reason. A `.part` with no
    // marker cannot be vouched for and starts again.
    let identity = part_identity(part);
    // The same spelling as the sidecar's `fileId`, which is what the watch keeps.
    let wanted = file_id
        .to_base16()
        .map_err(|e| format!("bad file id: {e}"))?;
    if fs::read_to_string(&identity).ok().as_deref() != Some(wanted.as_str()) {
        let _ = fs::remove_file(part);
        fs::write(&identity, &wanted).map_err(|e| format!("could not mark the download: {e}"))?;
    }
    let mut done = fs::metadata(&part).map(|meta| meta.len()).unwrap_or(0) as usize;
    let mut file = fs::OpenOptions::new()
        .create(true)
        .append(true)
        .open(&part)
        .map_err(|e| format!("could not open the download: {e}"))?;

    let mut cdn = answered("could not find the file", CdnUrl::new(file_id).resolve_audio(session)).await?;

    let mut total = 0usize;
    loop {
        go_on(session, id)?;
        if total > 0 && done >= total {
            break;
        }

        let mut attempt = 0;
        let chunk = loop {
            // Spotify hands out several mirrors for a file. Every one of them
            // is tried before concluding the problem is the URLs rather than
            // the mirror, which is what librespot's own opener does.
            let urls: Vec<String> = cdn
                .try_get_urls()
                .map_err(|e| format!("no CDN url: {e}"))?
                .into_iter()
                .map(str::to_string)
                .collect();

            let mut last = "the CDN offered no url".to_string();
            let mut got = None;
            for url in &urls {
                go_on(session, id)?;
                match get_range(session, url, done, CHUNK).await {
                    Ok(chunk) => {
                        got = Some(chunk);
                        break;
                    }
                    Err(e) => last = e,
                }
            }
            if let Some(chunk) = got {
                break chunk;
            }

            attempt += 1;
            if attempt >= CHUNK_ATTEMPTS {
                return Err(last);
            }
            go_on(session, id)?;
            log::warn!("download interrupted, retrying");
            // A fresh set of URLs, not a fresh wait: a signed URL that expired
            // while the queue worked through a long playlist is the common
            // failure here, and sleeping does not fix it.
            cdn = answered("could not find the file again", CdnUrl::new(file_id).resolve_audio(session)).await?;
        };

        let (bytes, size) = chunk;
        total = size;
        if bytes.is_empty() {
            break;
        }
        file.write_all(&bytes)
            .map_err(|e| format!("could not write the download: {e}"))?;
        done += bytes.len();

        // Per mille rather than bytes: the one number the event carries has to
        // be enough to draw a ring, and the size is not known on the Kotlin
        // side until the sidecar lands.
        let permille = if total > 0 {
            (done as u64 * 1000 / total as u64) as i64
        } else {
            0
        };
        engine::emit_online(session.network(), "download_progress", uri_text, permille.min(1000));
    }

    file.flush()
        .map_err(|e| format!("could not finish the download: {e}"))?;
    drop(file);

    if done < total {
        return Err(format!("the download stopped short: {done} of {total} bytes"));
    }
    if done > total {
        // More than the file has: not a download that can be finished, so it
        // is thrown away rather than tried again from the same wrong place.
        let _ = fs::remove_file(part);
        let _ = fs::remove_file(part_identity(part));
        return Err(format!("the download ran long: {done} of {total} bytes"));
    }
    let _ = fs::remove_file(part_identity(part));
    Ok(done)
}

/// The marker beside a `.part` naming the file it is a piece of; see [`fetch_file`].
fn part_identity(part: &Path) -> PathBuf {
    let mut name = part.as_os_str().to_owned();
    name.push(".id");
    PathBuf::from(name)
}

fn now_ms() -> u64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|since| since.as_millis() as u64)
        .unwrap_or(0)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_new_request_cannot_reuse_a_different_or_incomplete_song() {
        let audio = Path::new(env!("CARGO_MANIFEST_DIR")).join("tests/fixtures/manual-offline/tone.mp3.aes");
        let uri = "spotify:track:0000000000000000000001";
        let id = "00000000000000000000000000000001";
        let mut card = json!({"uri":uri, "trackId":id, "format":"MP3_160", "durationMs":1200,
            "key":"00112233445566778899aabbccddeeff", "bytes":fs::metadata(&audio).unwrap().len()});
        // A 160 kbps copy saves the transfer at the same or a lower quality, not for an upgrade.
        assert!(reusable(&card, uri, id, &audio, format_rank(preferred_formats(96)[0])));
        assert!(reusable(&card, uri, id, &audio, format_rank(preferred_formats(160)[0])));
        assert!(!reusable(&card, uri, id, &audio, format_rank(preferred_formats(320)[0])));
        assert!(!reusable(&card, uri, "other", &audio, 0));
        assert!(!reusable(&card, "other", id, &audio, 0));
        card["bytes"] = json!(1);
        assert!(!reusable(&card, uri, id, &audio, 0));
    }

    /// A mirror that answers, sends half of it and then goes quiet, with the
    /// line still open: the download held the engine for as long as that lasted.
    #[tokio::test]
    async fn a_body_that_stops_half_way_is_given_up() {
        use librespot_core::{network::{NetworkAuthority, Snapshot}, SessionConfig};
        use std::io::{Read, Write};
        let server = std::net::TcpListener::bind("127.0.0.1:0").unwrap();
        let url = format!("http://{}/song", server.local_addr().unwrap());
        let (open, over) = std::sync::mpsc::channel::<()>();
        std::thread::spawn(move || {
            let (mut line, _) = server.accept().unwrap();
            let _ = line.read(&mut [0; 4096]);
            line.write_all(b"HTTP/1.1 206 Partial Content\r\nContent-Range: bytes 0-99/1000\r\nContent-Length: 100\r\n\r\nhalf").unwrap();
            let _ = over.recv();
        });
        let session = Session::new_with_network(SessionConfig::default(), None,
            NetworkAuthority::new(Snapshot { revision: 0, manual: false }).lease().unwrap());
        let asked = tokio::time::timeout(std::time::Duration::from_secs(20), get_range(&session, &url, 0, 100)).await;
        assert_eq!(asked.expect("still waiting for the rest").unwrap_err(), "CDN body failed: it stopped half way");
        drop(open);
    }

    /// Before the file, too: what the track is, and where its file is.
    #[tokio::test]
    async fn an_answer_that_never_comes_is_given_up() {
        let never = std::future::pending::<Result<(), String>>();
        let end = tokio::time::timeout(std::time::Duration::from_secs(20), answered("metadata failed", never)).await;
        assert_eq!(end.expect("still waiting"), Err("metadata failed: no answer in time".to_string()));
        let refused = std::future::ready(Err::<(), _>("refused"));
        assert_eq!(answered("metadata failed", refused).await, Err("metadata failed: refused".to_string()));
    }

    #[tokio::test]
    async fn a_download_waiting_for_the_network_stops_when_it_is_asked_to() {
        let uri = "spotify:track:0000000000000000000009";
        let id = track_key(&SpotifyUri::from_uri(uri).unwrap()).unwrap();
        clear_cancel(&id);
        let asker = std::thread::spawn(move || {
            std::thread::sleep(std::time::Duration::from_millis(100));
            cancel(uri).unwrap();
        });
        let never = std::future::pending::<Result<(), String>>();
        let end = tokio::time::timeout(std::time::Duration::from_secs(20), unless_stopped(&id, never)).await;
        assert_eq!(end.expect("it goes on waiting"), Err("cancelled".to_string()));
        asker.join().unwrap();
        assert!(!cancelled(&id), "the next try of the same song is not stopped by this");
        assert_eq!(unless_stopped(&id, async { Ok(7) }).await, Ok(7));
    }

    #[test]
    fn hex_to_bytes_refuses_what_is_not_hex_instead_of_panicking() {
        assert_eq!(hex_to_bytes("00ff10"), Some(vec![0x00, 0xff, 0x10]));
        assert_eq!(hex_to_bytes("abc"), None);
        assert_eq!(hex_to_bytes("zz"), None);
        // Multi-byte characters used to panic when sliced in the middle.
        assert_eq!(hex_to_bytes("é1"), None);
        assert_eq!(hex_to_bytes("ü"), None);
    }

    #[test]
    fn shard_only_accepts_hex_ids() {
        let root = Path::new("root");
        assert_eq!(
            audio_path(root, "0123456789abcdef"),
            Some(root.join("audio").join("01").join("23456789abcdef"))
        );
        assert_eq!(audio_path(root, "../../etc"), None);
        assert_eq!(audio_path(root, "ab/cd"), None);
        assert_eq!(audio_path(root, "ab"), None);
        assert_eq!(meta_path(root, "abc..def"), None);
    }

    #[test]
    fn part_identity_sits_beside_the_part() {
        let part = Path::new("root").join("audio").join("01").join("23.part");
        assert_eq!(part_identity(&part), Path::new("root").join("audio").join("01").join("23.part.id"));
    }
}
