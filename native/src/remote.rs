//! The rest of the account's Spotify devices, watched and driven.
//!
//! Square is a Connect device: it publishes what it is playing and obeys what
//! the account tells it. This is the other half of the same protocol, the half
//! the official client also implements: seeing what *another* device is playing
//! and telling it what to do.
//!
//! Two channels, and they are not the same one.
//!
//! Reading is the dealer, the websocket the session already holds open. Spotify
//! pushes a `ClusterUpdate` to every device of the account whenever anything
//! changes: which device is active, what it is playing, where it is in the
//! track, how loud it is. Nothing is polled, and the last one received is kept
//! here for whoever asks.
//!
//! Writing is an HTTP request to the access point, addressed from this device to
//! that one. Spotify relays it; the target device is what actually obeys, so a
//! command that lands says nothing about whether the music changed. The next
//! cluster update is what says that.

use crate::engine;
use librespot_core::Session;
use librespot_core::spclient::RequestOptions;
use librespot_protocol::connect::{Cluster, ClusterUpdate};
use librespot_protocol::player::{PlayerState, ProvidedTrack};
use std::sync::Mutex;

/// The account's playback as Spotify last described it.
///
/// One value, replaced whole: a cluster update is a complete picture, not a
/// diff, so keeping anything from the previous one would be inventing state.
static CLUSTER: Mutex<Option<Cluster>> = Mutex::new(None);

// Only the serial editor sees pending steps. Readers always see the real cluster.
#[derive(Clone)]
struct SentQueue {
    device: String,
    context: String,
    current: String,
    revision: String,
    base: Vec<String>,
    steps: Vec<QueueStep>,
    next: Vec<ProvidedTrack>,
    accepted_at: std::time::Instant,
}
static SENT_QUEUE: Mutex<Option<SentQueue>> = Mutex::new(None);

// Positions are relative to the preceding step, including duplicates and delimiters.
#[derive(Clone, Copy)]
struct QueueStep { from: usize, to: Option<usize> }

impl QueueStep {
    fn apply<T>(&self, rows: &mut Vec<T>) {
        let row = rows.remove(self.from);
        if let Some(to) = self.to { rows.insert(to, row); }
    }
}

impl SentQueue {
    // librespot renumbers hand-queued tracks on every set_queue. Match their addresses in order,
    // then replay just the suffix against the speaker's own fresh rows, UIDs and metadata.
    fn reconcile(&mut self, cluster: &Cluster) -> bool {
        let player: &PlayerState = &cluster.player_state;
        if self.device != cluster.active_device_id || self.context != player.context_uri ||
            player.track.as_ref().map(|t| &t.uri) != Some(&self.current) {
            return false;
        }
        let matches = |rows: &[String]| rows.iter().eq(player.next_tracks.iter().map(|t| &t.uri));
        if self.revision == player.queue_revision && matches(&self.base) { return true; }
        let mut rows = self.base.clone();
        for i in 0..self.steps.len() {
            self.steps[i].apply(&mut rows);
            if matches(&rows) {
                self.steps.drain(..=i);
                self.base = rows;
                self.revision.clone_from(&player.queue_revision);
                return !self.steps.is_empty();
            }
        }
        false // The speaker or another controller changed the queue.
    }
}

/// How many times the account has said who plays, by either road, ever. What
/// it said before a time without a network is old news (B-4): whoever has to
/// know who has the music now waits for this to move ([`word_after`]).
static WORDS: std::sync::LazyLock<tokio::sync::watch::Sender<u64>> =
    std::sync::LazyLock::new(|| tokio::sync::watch::channel(0).0);

pub fn words() -> u64 {
    *WORDS.borrow()
}

/// Returns once the account has said something newer than `seen` ([`words`]).
pub async fn word_after(seen: u64) {
    let _ = WORDS.subscribe().wait_for(|words| *words > seen).await;
}

fn heard(cluster: Cluster) {
    if let Ok(mut stored) = CLUSTER.lock() {
        if let Ok(mut sent) = SENT_QUEUE.lock() {
            if sent.as_mut().is_some_and(|last| !last.reconcile(&cluster)) { *sent = None; }
        }
        *stored = Some(cluster);
    }
    WORDS.send_modify(|words| *words += 1);
}

/// Spotify's Soloist on this same phone: to the account another device, and
/// never one this one takes the music from. The app says which it is, and the
/// last one stays: the account goes on naming it for a while after it has gone.
static SIBLING: Mutex<String> = Mutex::new(String::new());

pub fn set_sibling(id: String) {
    if let Ok(mut sibling) = SIBLING.lock() {
        *sibling = id;
    }
}

/// Who has the account's music when it is neither this device nor Soloist here,
/// and whether music is coming out of it.
pub fn another_device() -> Option<(String, bool)> {
    let own = engine::with_local_session(|session| session.device_id().to_string()).ok()?;
    let guard = CLUSTER.lock().ok()?;
    let cluster = guard.as_ref()?;
    let active = named_elsewhere(cluster, &own)?;
    if SIBLING.lock().is_ok_and(|sibling| *sibling == active) {
        return None;
    }
    Some((active, plays(cluster)))
}

/// Forgets the last cluster. Called when the engine goes away.
pub fn clear() {
    if let Ok(mut cluster) = CLUSTER.lock() {
        *cluster = None;
        if let Ok(mut sent) = SENT_QUEUE.lock() { *sent = None; }
    }
}

/// Notes that the session being watched is gone, keeping what it last said.
///
/// The last cluster stays: a session is replaced because the network went,
/// and what the account was doing a moment ago is a better picture than
/// nothing until the next session's first update arrives — which it does
/// within a second of connecting.
pub fn unwatch() {
}

/// Takes a cluster the device got back from a state update of its own.
///
/// The same picture the dealer pushes, by another road: every state update
/// this device sends is answered with one. The dealer's push can be missed —
/// the socket dies quietly, the phone was asleep — and this is what makes
/// sure the last word is never older than the last thing this device said.
pub fn set_cluster(cluster: Cluster) {
    log::debug!(
        "cluster from a state update: active {} of {} devices",
        cluster.active_device_id,
        cluster.device.len(),
    );
    heard(cluster);
}

/// Starts listening for cluster updates on `session`'s dealer.
///
/// Runs for the life of the session. The stream ends when the dealer goes, which
/// is what a lost connection does to it, and the next session starts another.
pub fn watch(session: &Session, notify: impl Fn() + Send + 'static) {
    let updates = match session
        .dealer()
        .listen_for("hm://connect-state/v1/cluster", Message_from_raw)
    {
        Ok(updates) => updates,
        Err(e) => {
            log::warn!("cannot watch the other devices: {e}");
            return;
        }
    };

    // Spawned on whatever runtime is calling, which is the engine's own: this
    // runs inside the block_on that builds a session.
    let lease = session.network().clone();
    tokio::spawn(async move {
        use futures_util::StreamExt;
        let mut updates = updates;
        while let Some(update) = tokio::select! { biased; _ = lease.revoked() => None, value = updates.next() => value } {
            if lease.check().is_err() { break; }
            let mut update: ClusterUpdate = match update {
                Ok(update) => update,
                Err(e) => {
                    log::warn!("unreadable cluster update: {e}");
                    continue;
                }
            };
            let Some(cluster) = update.cluster.take() else {
                continue;
            };
            // Debug, not info: device names are the listener's ("Anna's
            // iPhone"), and this ran on every update the account pushed.
            log::debug!(
                "cluster update: active {} of {} devices, own {} [{}]",
                cluster.active_device_id,
                cluster.device.len(),
                device_id().unwrap_or_default(),
                cluster
                    .device
                    .iter()
                    .map(|(id, device)| format!("{id}={}", device.name))
                    .collect::<Vec<_>>()
                    .join(", "),
            );
            if lease.admit(|| heard(cluster)).is_err() { break; }
            notify();
        }
        log::info!("cluster watch ended");
    });
}

/// `Message::from_raw` by another name, so the turbofish has somewhere to live.
#[allow(non_snake_case)]
fn Message_from_raw(
    message: librespot_core::dealer::protocol::Message,
) -> Result<ClusterUpdate, librespot_core::Error> {
    librespot_core::dealer::protocol::Message::from_raw(message)
}

/// Whether the account is playing on a device that is not this one.
///
/// The question every transport command has to ask before it does anything.
/// Taking over is an act, and it is one the listener has to have asked for:
/// go-librespot puts the same rule the other way round, stopping its own
/// playback the moment a cluster update names someone else, and never taking it
/// back on its own.
pub fn elsewhere_active() -> bool {
    elsewhere_device().is_some()
}

/// The device [`elsewhere_active`] is about, by its Connect id: the same
/// reading of the cluster, under the same lock, so the answer and the name
/// cannot come from two different updates.
pub fn elsewhere_device() -> Option<String> {
    let guard = CLUSTER.lock().ok()?;
    let cluster = guard.as_ref()?;
    if cluster.active_device_id.is_empty() {
        return None;
    }
    named_elsewhere(cluster, &device_id().ok()?)
}

/// Whether music is coming out of the account's active device, by the account's word.
pub fn active_plays() -> bool {
    CLUSTER.lock().is_ok_and(|guard| guard.as_ref().is_some_and(plays))
}

fn plays(cluster: &Cluster) -> bool {
    cluster.player_state.is_playing && !cluster.player_state.is_paused
}

/// The cluster's active device, unless it is none or `own`.
fn named_elsewhere(cluster: &Cluster, own: &str) -> Option<String> {
    let active = cluster.active_device_id.as_str();
    (!active.is_empty() && active != own).then(|| active.to_string())
}

/// This device's own Connect id, so the caller can tell "here" from "there".
pub fn device_id() -> engine::EngineResult<String> {
    engine::with_session(|session| session.device_id().to_string())
}

/// What is playing on the account right now, as JSON, or `{}` if nothing is.
///
/// Includes this device: the caller decides what to do with that, because
/// "playing here" and "playing there" are the same protocol and only the id
/// tells them apart.
pub fn state_json() -> String {
    let Ok(guard) = CLUSTER.lock() else {
        return "{}".into();
    };
    let Some(cluster) = guard.as_ref() else {
        return "{}".into();
    };

    let player: &PlayerState = &cluster.player_state;
    let track = player.track.as_ref();
    let device = cluster.device.get(&cluster.active_device_id);

    // Position has to be worked out, not read: Spotify sends where the track was
    // at a given timestamp, and the device has been playing ever since. Without
    // the arithmetic the bar would sit still until the next update arrived.
    let elapsed = if player.is_playing && !player.is_paused {
        (now_ms() as i64 - player.timestamp).max(0)
    } else {
        0
    };
    let position = (player.position_as_of_timestamp + elapsed).max(0);

    let escape = |value: &str| serde_json::to_string(value).unwrap_or_else(|_| "\"\"".into());
    let metadata = |key: &str| {
        track
            .map(|track| track.metadata.get(key).cloned().unwrap_or_default())
            .unwrap_or_default()
    };

    format!(
        concat!(
            "{{\"activeDevice\":{},\"deviceName\":{},\"uri\":{},\"title\":{},",
            "\"artist\":{},\"album\":{},\"coverUri\":{},\"contextUri\":{},\"positionMs\":{},",
            "\"durationMs\":{},\"playing\":{},\"shuffle\":{},\"repeatContext\":{},",
            "\"repeatTrack\":{}}}"
        ),
        escape(&cluster.active_device_id),
        escape(device.map(|device| device.name.as_str()).unwrap_or("")),
        escape(track.map(|track| track.uri.as_str()).unwrap_or("")),
        escape(&metadata("title")),
        escape(&metadata("artist_name")),
        escape(&metadata("album_title")),
        escape(&metadata("image_url")),
        escape(&player.context_uri),
        position,
        player.duration,
        player.is_playing && !player.is_paused,
        player.options.shuffling_context,
        player.options.repeating_context,
        player.options.repeating_track,
    )
}

/// What is coming and what was played on the account's active device, as JSON.
///
/// `{"index": n, "tracks": [{"uri", "uid", "title", "artist", "album",
/// "coverUri", "current"}]}` — the previous tracks, the current one and the
/// next ones, in playing order, with `index` pointing at the current one. The
/// account publishes a window of the queue with the state, some dozens of
/// tracks each way, and that window is the only copy of the queue a client
/// that is not the one playing can get: a context can be one Spotify makes
/// rather than stores, and the order can be a shuffle nobody else can
/// reproduce.
///
/// Metadata is whatever the playing device put beside each uri, which is not
/// always anything; the caller fills the rest in from the catalogue.
pub fn queue_json() -> String {
    let Ok(guard) = CLUSTER.lock() else {
        return "{\"index\":0,\"tracks\":[]}".into();
    };
    let Some(cluster) = guard.as_ref() else {
        return "{\"index\":0,\"tracks\":[]}".into();
    };
    let player: &PlayerState = &cluster.player_state;

    let escape = |value: &str| serde_json::to_string(value).unwrap_or_else(|_| "\"\"".into());
    let one = |track: &librespot_protocol::player::ProvidedTrack, current: bool| {
        let metadata = |key: &str| track.metadata.get(key).cloned().unwrap_or_default();
        format!(
            concat!(
                "{{\"uri\":{},\"uid\":{},\"title\":{},\"artist\":{},\"album\":{},",
                "\"coverUri\":{},\"current\":{}}}"
            ),
            escape(&track.uri),
            escape(&track.uid),
            escape(&metadata("title")),
            escape(&metadata("artist_name")),
            escape(&metadata("album_title")),
            escape(&metadata("image_url")),
            current,
        )
    };

    // Only songs. The window also carries the odd advert and the delimiters
    // the official client uses to mark where the queue ends and the context
    // resumes, and none of those is anything a listener can tap.
    let is_song = |track: &librespot_protocol::player::ProvidedTrack| {
        track.uri.starts_with("spotify:track:")
    };
    let mut tracks: Vec<String> = player
        .prev_tracks
        .iter()
        .filter(|track| is_song(track))
        .map(|track| one(track, false))
        .collect();
    let index = tracks.len();
    let mut has_current = false;
    if let Some(track) = player.track.as_ref() {
        if is_song(track) {
            tracks.push(one(track, true));
            has_current = true;
        }
    }
    tracks.extend(
        player
            .next_tracks
            .iter()
            .filter(|track| is_song(track))
            .map(|track| one(track, false)),
    );
    if !has_current {
        return "{\"index\":0,\"tracks\":[]}".into();
    }
    format!("{{\"index\":{index},\"tracks\":[{}]}}", tracks.join(","))
}

/// One coherent read for a Soloist queue replacement. Keep every provider,
/// delimiter, UID and metadata field that an ordinary queue edit preserves.
/// This private payload is never logged.
pub fn queue_for_edit() -> String {
    let Ok(guard) = CLUSTER.lock() else { return "{}".into(); };
    let snapshot = guard.as_ref().map(|cluster| Cluster {
        active_device_id: cluster.active_device_id.clone(),
        player_state: cluster.player_state.clone(),
        ..Default::default()
    });
    drop(guard);
    snapshot.as_ref().map(edit_snapshot).unwrap_or_else(|| "{}".into())
}

fn edit_snapshot(cluster: &Cluster) -> String {
    let player: &PlayerState = &cluster.player_state;
    let Some(current) = player.track.as_ref() else { return "{}".into(); };
    format!(
        concat!(
            "{{\"device\":{},\"current\":{},\"queue_revision\":{},",
            "\"prev_tracks\":[{}],\"next_tracks\":[{}]}}"
        ),
        json_string(&cluster.active_device_id),
        provided_track_json(current),
        json_string(&player.queue_revision),
        player.prev_tracks.iter().map(provided_track_json).collect::<Vec<_>>().join(","),
        player.next_tracks.iter().map(provided_track_json).collect::<Vec<_>>().join(","),
    )
}

/// Rewrites the active device's queue, with one track taken out or moved.
///
/// The only way the protocol offers. There is no "remove from the queue" and no
/// "move within the queue": what Spotify's own clients send when a row is
/// swiped away or dragged is `set_queue`, which hands the device the whole of
/// what comes before and after the current track and lets it replace both.
///
/// So the lists go back out as they came in. Every track here is one the device
/// itself published, forwarded field for field — the uid it gave it, the
/// provider that says whether it was queued by hand or came from the context,
/// and the metadata every other client draws its row from. Rebuilt from what
/// this app happens to know instead, a reorder would strip the names off the
/// queue on the machine that is playing it, and mark a hand-queued song as
/// though it had always been in the playlist.
///
/// [`uid`] names the track to act on, because that is what a uid is for: a song
/// can be in a queue more than once and a uri cannot tell the copies apart.
/// `before` is the uid it should end up in front of, empty meaning the end of
/// the queue; it is ignored when `op` is `remove`.
///
/// Only the tracks *after* the current one can be touched, which is also all
/// the panel offers: the previous ones are history, and the current one is not
/// in the queue, it is the thing the queue is behind.
pub fn edit_queue(device_id: &str, op: &str, uid: &str, before: &str) -> engine::EngineResult<()> {
    if uid.is_empty() {
        return Err("no track to move".into());
    }

    let generation = engine::live_generation();
    let (mut edit, prev, revision) = {
        let Ok(guard) = CLUSTER.lock() else {
            return Err("no cluster".into());
        };
        let Some(cluster) = guard.as_ref() else {
            return Err("nothing is playing".into());
        };
        let player: &PlayerState = &cluster.player_state;
        let sent = SENT_QUEUE.lock().map_err(|_| "no queue receipt")?;
        let edit = plan_edit(cluster, sent.as_ref(), device_id, op, uid, before)?;
        (edit, player.prev_tracks.clone(), player.queue_revision.clone())
    };

    let body = format!(
        concat!(
            "{{\"command\":{{\"endpoint\":\"set_queue\",\"next_tracks\":[{}],",
            "\"prev_tracks\":[{}],\"queue_revision\":{},\"logging_params\":{{}}}}}}"
        ),
        edit.next.iter().map(provided_track_json).collect::<Vec<_>>().join(","),
        prev.iter().map(provided_track_json).collect::<Vec<_>>().join(","),
        json_string(&revision),
    );
    command(device_id, body)?;
    edit.accepted_at = std::time::Instant::now();
    if let Ok(mut sent) = SENT_QUEUE.lock() {
        if engine::live_generation() == generation {
            *sent = Some(edit);
        }
    }
    Ok(())
}

fn plan_edit(cluster: &Cluster, sent: Option<&SentQueue>, device_id: &str, op: &str, uid: &str, before: &str)
    -> engine::EngineResult<SentQueue>
{
    if device_id.is_empty() || cluster.active_device_id != device_id || cluster.player_state.track.is_none() {
        return Err("queue device changed".into());
    }
    let player: &PlayerState = &cluster.player_state;
    let mut prior = sent.cloned();
    let mut edit = if prior.as_mut().is_some_and(|last| last.reconcile(cluster)) {
        prior.unwrap()
    } else {
        SentQueue {
            device: device_id.into(),
            context: player.context_uri.clone(),
            current: player.track.as_ref().ok_or("no current song")?.uri.clone(),
            revision: player.queue_revision.clone(),
            base: player.next_tracks.iter().map(|t| t.uri.clone()).collect(),
            steps: Vec::new(), next: Vec::new(), accepted_at: std::time::Instant::now(),
        }
    };
    let mut next = player.next_tracks.clone();
    for step in &edit.steps { step.apply(&mut next); }
    // The tap may still carry a UID from just before the speaker renumbered this same sequence.
    let position = |id: &str| next.iter().position(|t| t.uid == id)
        .or_else(|| edit.next.iter().position(|t| t.uid == id));
    let Some(at) = position(uid) else {
        // The access point accepted a removal, but the speaker still shows this very row.
        // Only a new swipe on it can abandon the pending edits; a slow reply alone cannot.
        if op == "remove" && !edit.steps.is_empty()
            && edit.accepted_at.elapsed() > std::time::Duration::from_millis(2500)
            && player.next_tracks.iter().any(|track| track.uid == uid)
        {
            return plan_edit(cluster, None, device_id, op, uid, before);
        }
        // Not a failure worth shouting about: the device has moved on and the
        // row the finger was on is already behind it.
        return Err("that track is no longer in the queue".into());
    };

    let to = if op == "remove" { None } else if before.is_empty() { Some(next.len() - 1) } else {
        let neighbour = position(before).filter(|&i| i != at).ok_or("queue neighbour changed")?;
        Some(if neighbour > at { neighbour - 1 } else { neighbour })
    };
    let step = QueueStep { from: at, to };
    step.apply(&mut next);
    edit.steps.push(step);
    edit.next = next;
    Ok(edit)
}

/// One track as the command carries it: protobuf written out as JSON.
///
/// By hand rather than through the protobuf-to-JSON mapping, because the six
/// fields that matter are all this message has that a queue row uses, and the
/// empty ones are left out the way the mapping leaves them out. `restrictions`
/// and the two lists of reasons are the device's own reading of what may be
/// done with a track, and sending them back would be this app telling it
/// something it knows better.
fn provided_track_json(track: &librespot_protocol::player::ProvidedTrack) -> String {
    let mut fields = vec![
        format!("\"uri\":{}", json_string(&track.uri)),
        format!("\"uid\":{}", json_string(&track.uid)),
    ];
    if !track.provider.is_empty() {
        fields.push(format!("\"provider\":{}", json_string(&track.provider)));
    }
    if !track.album_uri.is_empty() {
        fields.push(format!("\"album_uri\":{}", json_string(&track.album_uri)));
    }
    if !track.artist_uri.is_empty() {
        fields.push(format!("\"artist_uri\":{}", json_string(&track.artist_uri)));
    }
    if !track.metadata.is_empty() {
        // Sorted, so the same queue always produces the same bytes: a map has
        // no order, and a body that changes shape between two identical edits
        // is a thing nobody can compare in a log.
        let mut keys: Vec<&String> = track.metadata.keys().collect();
        keys.sort();
        let pairs: Vec<String> = keys
            .iter()
            .map(|key| {
                format!(
                    "{}:{}",
                    json_string(key),
                    json_string(&track.metadata[key.as_str()]),
                )
            })
            .collect();
        fields.push(format!("\"metadata\":{{{}}}", pairs.join(",")));
    }
    format!("{{{}}}", fields.join(","))
}

/// A JSON string literal, quotes and escapes included.
fn json_string(value: &str) -> String {
    serde_json::to_string(value).unwrap_or_else(|_| "\"\"".into())
}

/// Every device the account can see, as a JSON array.
pub fn devices_json() -> String {
    let Ok(guard) = CLUSTER.lock() else {
        return "[]".into();
    };
    let Some(cluster) = guard.as_ref() else {
        return "[]".into();
    };

    let escape = |value: &str| serde_json::to_string(value).unwrap_or_else(|_| "\"\"".into());
    let mut devices: Vec<String> = cluster
        .device
        .iter()
        .map(|(id, device)| {
            // The proto3 scalar defaults to zero even when the device supplied no
            // volume. An advertised volume control distinguishes a muted device.
            let capability = device.capabilities.as_ref();
            let volume = if capability.is_some_and(|caps| caps.disable_volume)
                || (device.volume == 0 && !capability.is_some_and(|caps| caps.volume_steps > 0))
            {
                "null".to_owned()
            } else {
                device.volume.to_string()
            };
            format!(
                "{{\"id\":{},\"name\":{},\"type\":{},\"volume\":{},\"active\":{}}}",
                escape(id),
                escape(&device.name),
                escape(&format!("{:?}", device.device_type.enum_value_or_default())),
                volume,
                *id == cluster.active_device_id,
            )
        })
        .collect();
    // A stable order, since a map has none and a list that reshuffles itself
    // every update is unusable.
    devices.sort();
    format!("[{}]", devices.join(","))
}

// Finish speaker transport I/O before the phone's 7 s wait and the watch's 8 s reply budget.
// The phone's own Soloist needs the full window: a timed-out play hands playback back to librespot.
fn command_timeout(device_id: &str, sibling: &str, body: &str) -> std::time::Duration {
    if device_id == sibling { return engine::CALL_TIMEOUT; }
    let json = serde_json::from_str::<serde_json::Value>(body).ok();
    match json.as_ref().and_then(|v| v["command"]["endpoint"].as_str()) {
        Some("resume" | "pause" | "skip_next" | "skip_prev" | "play" | "seek_to" |
             "set_shuffling_context" | "set_options") => std::time::Duration::from_secs(6),
        _ => engine::CALL_TIMEOUT,
    }
}

/// Sends one command to another device.
///
/// `body` is the JSON Spotify's own clients send, so the caller names the
/// endpoint and this only addresses the envelope. Blocking, and answered by the
/// access point rather than by the device: a request that succeeds means the
/// command was accepted for delivery.
pub fn command(device_id: &str, body: String) -> engine::EngineResult<()> {
    if device_id.is_empty() {
        return Err("no device to command".into());
    }

    let handle = engine::runtime_handle()?;
    let session = engine::with_session(|session| session.clone())?;
    let from = session.device_id().to_string();
    let endpoint = format!("/connect-state/v1/player/command/from/{from}/to/{device_id}");
    let sibling = SIBLING.lock().map(|id| id.clone()).unwrap_or_default();
    let timeout = command_timeout(device_id, &sibling, &body);

    // Once: a skip or an add to the queue that is sent again after a 5xx the
    // server had in fact acted on is a second skip, a second copy in the queue.
    handle
        .block_on(engine::within(timeout, "the command", async move {
            session
                .spclient()
                .request_with_options(
                    &http::Method::POST,
                    &endpoint,
                    None,
                    Some(body.as_bytes()),
                    &RequestOptions::once(),
                )
                .await
        }))?
        .map(|_| ())
        .map_err(|e| format!("command failed: {e}"))
}

/// The device the account says is playing, when the cluster has been heard.
fn active_device_id() -> Option<String> {
    let guard = CLUSTER.lock().ok()?;
    let cluster = guard.as_ref()?;
    Some(cluster.active_device_id.clone()).filter(|id| !id.is_empty())
}

/// Moves the account's playback to `device_id`, queue and position with it.
///
/// Spotify's own transfer, the call its apps make, not a "transfer" player command sent to the
/// target: that command carries no state, a librespot device refuses it outright ("transfer
/// endpoint didn't contain any data", which the access point turns into a 400), and other
/// devices become active with nothing to play. Addressed from whichever device is playing; with
/// none known, from the target itself, which Spotify reads as "from the active device".
///
/// When the music is coming out of this device, the transfer is from this device, whatever the
/// cached cluster says: the cluster's `active_device_id` lags behind every handover (see
/// [`engine::elsewhere_active`]), and a transfer "from" a device that is not playing is the
/// 400 the access point answered while the phone was plainly playing.
pub fn transfer_to(device_id: &str) -> engine::EngineResult<()> {
    if device_id.is_empty() {
        return Err("no device to transfer to".into());
    }
    let handle = engine::runtime_handle()?;
    let session = engine::with_session(|session| session.clone())?;
    let own = session.device_id().to_string();
    let from = if engine::active_here() && own != device_id {
        own
    } else {
        active_device_id().unwrap_or_else(|| device_id.to_string())
    };
    let to = device_id.to_string();
    handle
        .block_on(engine::within(engine::CALL_TIMEOUT, "the transfer", async move {
            session.spclient().transfer(&from, &to, None).await
        }))?
        .map(|_| ())
        .map_err(|e| format!("transfer failed: {e}"))
}

/// Sets another device's volume, which is a different endpoint from the rest.
pub fn set_volume(device_id: &str, volume: u16) -> engine::EngineResult<()> {
    if device_id.is_empty() {
        return Err("no device to command".into());
    }

    let handle = engine::runtime_handle()?;
    let session = engine::with_session(|session| session.clone())?;
    let from = session.device_id().to_string();
    let endpoint = format!("/connect-state/v1/connect/volume/from/{from}/to/{device_id}");
    let body = format!("{{\"volume\":{volume}}}");

    handle
        .block_on(engine::within(engine::CALL_TIMEOUT, "the volume", async move {
            session
                .spclient()
                .request(&http::Method::PUT, &endpoint, None, Some(body.as_bytes()))
                .await
        }))?
        .map(|_| ())
        .map_err(|e| format!("volume failed: {e}"))
}

fn now_ms() -> u128 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|since| since.as_millis())
        .unwrap_or(0)
}

#[cfg(test)]
mod tests {
    use super::named_elsewhere;
    use librespot_protocol::connect::Cluster;

    fn active(id: &str) -> Cluster {
        let mut cluster = Cluster::new();
        cluster.active_device_id = id.into();
        cluster
    }

    #[test]
    fn speaker_controls_finish_before_the_watch_deadline() {
        for endpoint in ["pause", "resume", "skip_next", "skip_prev", "play", "seek_to", "set_options", "set_shuffling_context"] {
            let body = serde_json::json!({"command":{"endpoint":endpoint}}).to_string();
            assert_eq!(super::command_timeout("speaker", "soloist", &body).as_secs(), 6);
        }
        for endpoint in ["add_to_queue", "set_queue", "transfer"] {
            let body = serde_json::json!({"command":{"endpoint":endpoint}}).to_string();
            assert_eq!(super::command_timeout("speaker", "soloist", &body), super::engine::CALL_TIMEOUT);
        }
    }

    #[test]
    fn soloist_keeps_the_full_play_timeout() {
        let body = r#"{"command":{"endpoint":"play"}}"#;
        assert_eq!(super::command_timeout("soloist", "soloist", body), super::engine::CALL_TIMEOUT);
    }

    #[test]
    fn a_new_swipe_can_retry_a_removal_the_speaker_never_applied() {
        use super::{plan_edit, PlayerState, ProvidedTrack};
        let row = |id: &str| ProvidedTrack { uri: format!("spotify:track:{id}"), uid: id.into(), ..Default::default() };
        let mut cluster = active("speaker");
        cluster.player_state = protobuf::MessageField::some(PlayerState {
            track: protobuf::MessageField::some(row("now")),
            next_tracks: vec![row("a"), row("b")],
            ..Default::default()
        });
        let mut first = plan_edit(&cluster, None, "speaker", "remove", "a", "").unwrap();
        assert!(plan_edit(&cluster, Some(&first), "speaker", "remove", "a", "").is_err());
        first.accepted_at -= std::time::Duration::from_secs(3);
        let retry = plan_edit(&cluster, Some(&first), "speaker", "remove", "a", "").unwrap();
        assert_eq!(retry.next, vec![row("b")]);
        let different = plan_edit(&cluster, Some(&first), "speaker", "remove", "b", "").unwrap();
        assert!(different.next.is_empty());
        assert!(plan_edit(&cluster, Some(&first), "speaker", "remove", "gone", "").is_err());
    }

    #[test]
    fn third_removal_survives_an_intermediate_ack_with_new_queue_uids() {
        use super::{plan_edit, PlayerState, ProvidedTrack};
        let row = |id: &str, uid: &str| ProvidedTrack {
            uri: format!("spotify:track:{id}"), uid: uid.into(), provider: "queue".into(), ..Default::default()
        };
        let mut cluster = active("speaker");
        cluster.player_state = protobuf::MessageField::some(PlayerState {
            track: protobuf::MessageField::some(row("now", "now")),
            next_tracks: vec![row("a", "q1"), row("b", "q2"), row("c", "q3"), row("d", "q4")],
            ..Default::default()
        });
        let one = plan_edit(&cluster, None, "speaker", "remove", "q1", "").unwrap();
        let two = plan_edit(&cluster, Some(&one), "speaker", "remove", "q2", "").unwrap();
        let player = cluster.player_state.as_mut().unwrap();
        player.queue_revision = "after A".into();
        player.next_tracks = vec![row("b", "q5"), row("c", "q6"), row("d", "q7")];
        let three = plan_edit(&cluster, Some(&two), "speaker", "remove", "q6", "").unwrap();
        assert_eq!(three.next, vec![row("d", "q7")]);
        let old_tap = plan_edit(&cluster, Some(&two), "speaker", "remove", "q3", "").unwrap();
        assert_eq!(old_tap.next, three.next);
        cluster.player_state.as_mut().unwrap().next_tracks[2] = row("new", "q8");
        let external = plan_edit(&cluster, Some(&two), "speaker", "remove", "q6", "").unwrap();
        assert_eq!(external.next, vec![row("b", "q5"), row("new", "q8")]);
    }

    #[test]
    fn rapid_edits_compose_until_the_speaker_changes_its_queue() {
        use super::{plan_edit, PlayerState, ProvidedTrack};
        let row = |uid: &str| ProvidedTrack { uid: uid.into(), uri: "spotify:track:same".into(), ..Default::default() };
        let mut cluster = active("speaker");
        cluster.player_state = protobuf::MessageField::some(PlayerState {
            track: protobuf::MessageField::some(row("now")),
            next_tracks: vec![row("a"), row("b"), row("c")],
            ..Default::default()
        });
        let first = plan_edit(&cluster, None, "speaker", "remove", "a", "").unwrap();
        let second = plan_edit(&cluster, Some(&first), "speaker", "remove", "b", "").unwrap();
        assert_eq!(second.next, vec![row("c")]);
        assert!(plan_edit(&cluster, Some(&first), "speaker", "move", "c", "a").is_err());
        assert!(plan_edit(&cluster, None, "other", "remove", "b", "").is_err());

        // A different edit from elsewhere wins, even with no revision from the speaker.
        cluster.player_state.as_mut().unwrap().next_tracks.push(row("d"));
        let changed = plan_edit(&cluster, Some(&first), "speaker", "remove", "b", "").unwrap();
        assert_eq!(changed.next, vec![row("a"), row("c"), row("d")]);
        cluster.player_state.as_mut().unwrap().queue_revision = "new".into();
        let newer = plan_edit(&cluster, Some(&changed), "speaker", "remove", "a", "").unwrap();
        assert_eq!(newer.next, vec![row("b"), row("c"), row("d")]);
    }

    #[test]
    fn edit_snapshot_keeps_original_queue_occurrences_and_revision() {
        use librespot_protocol::player::{PlayerState, ProvidedTrack};
        let mut cluster = active("soloist");
        let row = |uid: &str, provider: &str| ProvidedTrack {
            uri: "spotify:track:same".into(), uid: uid.into(), provider: provider.into(),
            metadata: [("title".to_owned(), "track".to_owned())].into(),
            ..Default::default()
        };
        let empty: serde_json::Value = serde_json::from_str(&super::edit_snapshot(&cluster)).unwrap();
        assert_eq!(empty, serde_json::json!({}));
        cluster.player_state = protobuf::MessageField::some(PlayerState {
            queue_revision: "revision".into(),
            track: protobuf::MessageField::some(row("now", "context")),
            prev_tracks: vec![row("history", "context")],
            next_tracks: vec![row("fluidify-s2-one", "queue"), row("manual", "queue")],
            ..Default::default()
        });
        let snapshot: serde_json::Value = serde_json::from_str(&super::edit_snapshot(&cluster)).unwrap();
        assert_eq!(snapshot["device"], "soloist");
        assert_eq!(snapshot["current"]["uid"], "now");
        assert_eq!(snapshot["queue_revision"], "revision");
        assert_eq!(snapshot["prev_tracks"][0]["uid"], "history");
        assert_eq!(snapshot["next_tracks"][0]["uid"], "fluidify-s2-one");
        assert_eq!(snapshot["next_tracks"][1]["uid"], "manual");
        assert_eq!(snapshot["next_tracks"][1]["provider"], "queue");
        assert_eq!(snapshot["next_tracks"][1]["metadata"]["title"], "track");
    }

    // Soloist on this phone is another device to librespot's session: it is
    // named, and the app tells it from a PC by its id (RemoteConnect).
    #[test]
    fn the_device_elsewhere_is_named() {
        assert_eq!(named_elsewhere(&active("soloist"), "phone").as_deref(), Some("soloist"));
        assert_eq!(named_elsewhere(&active("pc"), "phone").as_deref(), Some("pc"));
        assert_eq!(named_elsewhere(&active("phone"), "phone"), None);
        assert_eq!(named_elsewhere(&active(""), "phone"), None);
    }
}
