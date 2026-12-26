//! Telling Spotify what was listened to.
//!
//! Playback through librespot never appeared in the account's history, and the
//! reason is not a setting: Spotify builds "recently played" from *events* the
//! client posts, and librespot posts none. It publishes its Connect state, so
//! the servers know the device exists and what it is doing, but nothing in that
//! path counts as a listen — verified on the device by starting a track through
//! the Web API and watching the history stay unchanged while the audio played.
//!
//! The wire format is not documented by Spotify. It is taken from
//! librespot-java's `EventService` (Apache-2.0, by devgianlu), reimplemented
//! here rather than copied: events are Mercury POSTs to
//! `hm://event-service/v1/events`, whose body is a list of fields separated by
//! `0x09` and beginning with a numeric event id and a second constant nobody
//! has a name for.
//!
//! Three events make up one listen:
//!
//! * `557` — a new *session*, meaning a context was started.
//! * `558` — a new *playback*, meaning a track began within it.
//! * `12` — the transition off that track, carrying how far it got. This is the
//!   one Spotify counts.
//!
//! The Rust Mercury client has neither POST nor header fields, so both were
//! added to the vendored copy of librespot-core; see native/vendor/README.md.
//! An event that fails is a missing history entry, never a failed playback, so
//! nothing here is allowed to break anything.

use librespot_core::session::Session;
use std::sync::atomic::{AtomicU64, Ordering};
use std::time::{SystemTime, UNIX_EPOCH};

/// Separates fields in an event body.
const SEP: u8 = 0x09;

const EVENT_URI: &str = "hm://event-service/v1/events";

/// One event, built field by field.
struct Event {
    body: Vec<u8>,
}

impl Event {
    /// `id` and `unknown` identify the kind; see the module note.
    fn new(id: &str, unknown: &str) -> Self {
        let mut event = Event {
            body: id.as_bytes().to_vec(),
        };
        event.field(unknown);
        event
    }

    fn field(&mut self, value: &str) -> &mut Self {
        self.body.push(SEP);
        self.body.extend_from_slice(value.as_bytes());
        self
    }

    fn number(&mut self, value: impl ToString) -> &mut Self {
        self.field(&value.to_string())
    }
}

/// What ended a track, in Spotify's own vocabulary.
#[derive(Clone, Copy)]
pub enum EndReason {
    /// Played to the end.
    TrackDone,
    /// Skipped forwards.
    Forward,
    /// Skipped backwards.
    Backward,
    /// Playback stopped without another track following.
    EndPlay,
}

impl EndReason {
    fn parse(value: &str) -> Option<Self> {
        Some(match value {
            "trackdone" => EndReason::TrackDone,
            "fwdbtn" => EndReason::Forward,
            "backbtn" => EndReason::Backward,
            "endplay" => EndReason::EndPlay,
            _ => return None,
        })
    }

    fn as_str(self) -> &'static str {
        match self {
            EndReason::TrackDone => "trackdone",
            EndReason::Forward => "fwdbtn",
            EndReason::Backward => "backbtn",
            EndReason::EndPlay => "endplay",
        }
    }
}

/// Everything one finished track needs to be reported.
pub struct Listen<'a> {
    /// The track's id in hex — its gid, not the base62 in the URI.
    pub track_hex: &'a str,
    pub playback_id: &'a str,
    pub context_uri: &'a str,
    /// Where playback started within the track, in milliseconds.
    pub start_ms: u32,
    /// Where it stopped. This is what decides whether it counts as a listen.
    pub end_ms: u32,
    pub duration_ms: u32,
    pub reason_start: &'a str,
    pub reason_end: EndReason,
    /// Wall clock at the moment the track started, in milliseconds.
    pub started_at: u128,
}

/// Posts the events that make up the account's listening history.
pub struct EventService {
    session: Session,
    transitions: AtomicU64,
    #[cfg(test)]
    before_post: Option<Box<dyn Fn() + Send + Sync>>,
}

impl EventService {
    pub fn new(session: Session) -> Self {
        EventService {
            session,
            transitions: AtomicU64::new(0),
            #[cfg(test)] before_post: None,
        }
    }

    /// A context was started — a playlist, an album, a single track.
    pub fn new_session(&self, session_id: &str, context_uri: &str, context_size: usize) {
        let mut event = Event::new("557", "3");
        event
            .field(session_id)
            .field(context_uri)
            .field(context_uri)
            .number(now_ms())
            .field("")
            .number(context_size)
            // The context's own URL, which the client uses to page through it.
            .field(&format!("context://{context_uri}"));
        self.post(event);
    }

    /// A track began within that context.
    pub fn new_playback(&self, playback_id: &str, session_id: &str) {
        let mut event = Event::new("558", "1");
        event.field(playback_id).field(session_id).number(now_ms());
        self.post(event);
    }

    /// A track ended. The one event Spotify turns into history.
    pub fn track_transition(&self, listen: &Listen) -> bool {
        let device_id = self.session.device_id().to_string();
        let count = self.transitions.fetch_add(1, Ordering::Relaxed);

        // Several of these are timings the official client measures and we do
        // not: how long the audio key took, how much was decrypted, how far the
        // decoder read ahead. Zero is what librespot-java sends when it has no
        // figure either, and Spotify has never rejected an event over them —
        // what it reads is the track, the context and how much was played.
        let mut event = Event::new("12", "38");
        event
            .number(count)
            .field(&device_id)
            .field(listen.playback_id)
            .field("00000000000000000000000000000000")
            // How playback began, and how it ended.
            .field("unknown")
            .field(listen.reason_start)
            .field("unknown")
            .field(listen.reason_end.as_str())
            // Bytes decoded, bytes total.
            .number(0)
            .number(0)
            // Where it stopped, twice.
            .number(listen.end_ms)
            .number(listen.end_ms)
            .number(listen.duration_ms)
            // Decrypt time, crossfade overlap, and two constants.
            .number(0)
            .number(0)
            .field("0")
            .field("0")
            // Whether it started from the beginning, and where from.
            .field(if listen.start_ms == 0 { "0" } else { "1" })
            .number(listen.start_ms)
            .field("0")
            .field("-1")
            .field("context")
            // Audio key timing.
            .number(0)
            .field("0")
            .field("0")
            .field("0")
            .field("0")
            .field("0")
            .number(listen.end_ms)
            .number(listen.end_ms)
            .field("0")
            .number(BITRATE)
            .field(listen.context_uri)
            .field(ENCODING)
            .field(listen.track_hex)
            .field("")
            .field("0")
            .number(listen.started_at)
            .field("0")
            .field("context")
            .field(REFERRER)
            .field(FEATURE_VERSION)
            .field("com.spotify")
            .field("none")
            .field("none")
            // Which device sent the last command. Ours: playback is started
            // here, not by a phone across the room.
            .field(&device_id)
            .field("na")
            .field("none");
        self.post(event)
    }

    /// Posts the event and logs what Spotify made of it.
    ///
    /// The reply matters more than it looks: a well-formed packet the server
    /// silently drops and a rejected one are indistinguishable without it, and
    /// this whole format is reverse-engineered. Upstream's Mercury client has
    /// neither POST nor header fields, so both were added to the vendored copy.
    pub fn allowed(&self) -> bool { self.session.network().check().is_ok() }

    fn post(&self, event: Event) -> bool {
        if !self.allowed() { return false; }
        #[cfg(test)] if let Some(hook) = &self.before_post { hook(); }
        let body = event.body;
        // A session a test gave a name to has nobody at the other end: written down, and taken for sent.
        #[cfg(test)] if !self.session.username().is_empty() {
            SENT.lock().unwrap().push((self.session.username(), String::from_utf8(body).unwrap()));
            return true;
        }
        let fields = vec![
            ("Accept-Language".to_string(), b"en".to_vec()),
            (
                "X-ClientTimeStamp".to_string(),
                now_ms().to_string().into_bytes(),
            ),
        ];

        let request = match self.session.mercury().post(EVENT_URI, body.clone(), fields) {
            Ok(request) => request,
            Err(e) => {
                log::warn!("event not sent: {e}");
                return false;
            }
        };

        // Waited for on the engine's runtime rather than on the caller's
        // thread: this is called from the player's event pump, and blocking
        // there would hold up every other event behind a network round trip.
        // The event's kind, never its body. The body carries the track, the
        // context and the time — the user's listening, in a log any app holding
        // READ_LOGS can read.
        let kind = kind_of(&body);
        let Ok(handle) = crate::engine::runtime_handle() else {
            return false;
        };
        handle.spawn(async move {
            match request.await {
                Ok(response) if response.status_code == 200 => {
                    log::debug!("event {kind} accepted")
                }
                Ok(response) => log::warn!("event {kind} refused: {}", response.status_code),
                Err(e) => log::warn!("event {kind} failed: {e}"),
            }
        });
        true
    }
}

/// What tests find in place of Spotify: whose session an event left with, and its body.
#[cfg(test)]
pub(crate) static SENT: std::sync::Mutex<Vec<(String, String)>> = std::sync::Mutex::new(Vec::new());

/// The event's numeric kind, which is all that may be logged; see [EventService::post].
fn kind_of(body: &[u8]) -> String {
    body.split(|byte| *byte == SEP)
        .next()
        .map(|id| String::from_utf8_lossy(id).to_string())
        .unwrap_or_default()
}

/// Where the listens still to be sent wait: a directory for each account.
///
/// A listen leaves through whatever session is up, and a session is somebody's.
/// Kept in one place for everybody, what one account heard with no network, or
/// was hearing when it signed out, went to the history of the next one to sign
/// in. So the account is in the path, and nothing reads a directory but a
/// session of the account it belongs to. Signing out takes nothing away: the
/// listens go when the same account is back.
///
/// Beside the credential, and neither in the cache nor with the credential
/// itself. The cache is emptied by the listener and by Android; the
/// credential's directory is deleted whole at every sign-out, and the watch
/// reads it again whenever something in it changes.
pub mod waiting {
    use super::{now_ms, outbox};
    use sha2::{Digest, Sha256};
    use std::path::{Path, PathBuf};
    use std::time::{SystemTime, UNIX_EPOCH};

    pub fn root(credentials_dir: &str) -> PathBuf {
        Path::new(credentials_dir).with_file_name("listens")
    }

    /// `account` is the canonical username. The name the downloads give the
    /// same account (`localAccountKey` on the phone, `namespace` on the watch,
    /// whose night work looks in here), so no username is written on the disk.
    pub fn directory(root: &Path, account: &str) -> String {
        let key = Sha256::digest(format!("spotify\0{account}").as_bytes());
        let key: String = key.iter().map(|byte| format!("{byte:02x}")).collect();
        root.join(key).to_string_lossy().into_owned()
    }

    /// Throws away what versions before 3.0.2 left in the cache.
    ///
    /// There is no name on it, and nothing proves whose it is. Not the hour it
    /// carries either: with a clock that has been put right, what one account
    /// heard is later than the login of the next. Nothing writes there any
    /// more, so there is something to throw away once, after the update.
    pub fn discard_unnamed(cache_dir: &str) {
        for name in ["pending-listen", "pending-listen.tmp", "listen-outbox", "listen-outbox.pending.tmp"] {
            let _ = std::fs::remove_file(Path::new(cache_dir).join(name));
        }
    }

    /// Drops the accounts whose listens are all too old to be sent.
    pub fn sweep(root: &Path) {
        let Ok(accounts) = std::fs::read_dir(root) else { return };
        for account in accounts.flatten() {
            let newest = std::fs::read_dir(account.path()).into_iter().flatten().flatten()
                .filter_map(|file| file.metadata().and_then(|meta| meta.modified()).ok())
                .max()
                .and_then(|at: SystemTime| at.duration_since(UNIX_EPOCH).ok());
            if newest.is_some_and(|at| now_ms().saturating_sub(at.as_millis()) > outbox::MAX_AGE_MS) {
                let _ = std::fs::remove_dir_all(account.path());
            }
        }
    }
}

/// A listen interrupted by the process going away.
///
/// Written to disk while a track plays and cleared as soon as the transition is
/// sent. A phone kills a music app the moment it needs the memory, and until
/// this existed everything heard since the last pause went with it: the event
/// only ever left at a boundary, and being killed is not a boundary.
///
/// Reported on the next start, with the position it had reached and its
/// original timestamp. Late, but true — the alternative was silence.
///
/// Before it, a row each, the finished listens [`outbox`] could not take: a
/// full disk may last more than a song, and they are not written over by it.
pub mod pending {
    use super::{outbox, EndReason, Listen};
    use std::path::{Path, PathBuf};

    const FILE_NAME: &str = "pending-listen";

    /// How many finished listens wait for the queue to take them, some three
    /// hours of music: past that the oldest go.
    pub const MAX_ASIDE: usize = 50;

    pub struct Pending {
        pub track_hex: String,
        pub playback_id: String,
        pub context_uri: String,
        pub start_ms: u32,
        pub position_ms: u32,
        pub duration_ms: u32,
        pub started_at: u128,
    }

    fn path(dir: &str) -> PathBuf {
        Path::new(dir).join(FILE_NAME)
    }

    /// The listens set aside, as rows of the queue, and the one in progress;
    /// with neither there is no file. Tab-separated and hand-parsed: seven
    /// values for the one in progress, written once a second.
    pub fn write(dir: &str, aside: &[String], listen: Option<&Pending>) {
        let mut rows = aside.to_vec();
        if let Some(listen) = listen {
            rows.push(format!(
                "{}\t{}\t{}\t{}\t{}\t{}\t{}",
                listen.track_hex,
                listen.playback_id,
                listen.context_uri,
                listen.start_ms,
                listen.position_ms,
                listen.duration_ms,
                listen.started_at,
            ));
        }
        if rows.is_empty() {
            let _ = std::fs::remove_file(path(dir));
            return;
        }
        // Through a temporary file and a rename: this runs once a second, and a
        // process killed halfway through a plain write left a truncated line
        // that `to_outbox` then threw away as malformed — the very listen this
        // file exists to save.
        let target = path(dir);
        let temporary = target.with_extension("tmp");
        let _ = std::fs::create_dir_all(dir);
        if std::fs::write(&temporary, rows.join("\n")).is_ok() {
            let _ = std::fs::rename(&temporary, &target);
        }
    }

    /// Moves what the last run left here into the outbox, to go with the next
    /// session of the account it belongs to, and answers what the outbox could
    /// not take. That stays here too: with no room for it now, it is offered
    /// again (see [`outbox::take`]).
    pub fn to_outbox(dir: &str) -> Vec<String> {
        let Ok(raw) = std::fs::read(path(dir)) else {
            return Vec::new();
        };
        let mut aside: Vec<String> = String::from_utf8_lossy(&raw).lines().filter_map(finished).collect();
        outbox::take(dir, &mut aside);
        write(dir, &aside, None);
        aside
    }

    /// A row of this file as one of the queue's: already one if it was set
    /// aside, otherwise the listen the app was closed on, up to where it was.
    fn finished(row: &str) -> Option<String> {
        let parts: Vec<&str> = row.split('\t').collect();
        if parts.len() == 9 {
            return Some(row.to_string());
        }
        let number = |index: usize| parts[index].parse::<u32>().unwrap_or(0);
        if parts.len() != 7 || number(4) <= number(3) {
            return None;
        }
        Some(outbox::row(&Listen {
            track_hex: parts[0],
            playback_id: parts[1],
            context_uri: parts[2],
            start_ms: number(3),
            end_ms: number(4),
            duration_ms: number(5),
            reason_start: "playbtn",
            reason_end: EndReason::EndPlay,
            started_at: parts[6].parse().unwrap_or(0),
        }))
    }
}

/// Listens heard with no connection, kept until there is one.
///
/// A watch playing its downloads on a run has no session to report through,
/// and a listen that cannot be sent at the moment it ends used to be a listen
/// that never happened. Here it waits instead: one line per finished track, in
/// its account's directory (see [`waiting`]), sent the next time a session of
/// that account comes up.
///
/// Bounded both ways. At most [MAX_ENTRIES] are kept (the oldest go first), and
/// anything older than [MAX_AGE_MS] is dropped when the queue is sent rather
/// than reported: Spotify files a listen by the time it carries, and a month-old
/// one is closer to noise than to history.
pub mod outbox {
    use super::{now_ms, EndReason, EventService, Listen};
    use std::io::{Seek, SeekFrom, Write};
    use std::path::{Path, PathBuf};

    const FILE_NAME: &str = "listen-outbox";
    pub const MAX_ENTRIES: usize = 500;
    pub const MAX_AGE_MS: u128 = 30 * 24 * 60 * 60 * 1000;

    /// Takes the place of the first character of a row that has been sent: no
    /// track's id begins with it. See [`flush`].
    pub const SENT_MARK: char = '-';

    fn path(dir: &str) -> PathBuf {
        Path::new(dir).join(FILE_NAME)
    }

    /// What is waiting. No file is an empty queue; one that cannot be read is
    /// an error, and not the same thing.
    fn read(file: &Path) -> std::io::Result<String> {
        match std::fs::read(file) {
            Ok(bytes) => Ok(String::from_utf8_lossy(&bytes).into_owned()),
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => Ok(String::new()),
            Err(e) => Err(e),
        }
    }

    /// Whole or not at all: a process killed halfway leaves the file of before.
    fn replace(file: &Path, lines: &[&str]) -> bool {
        let temporary = file.with_extension("pending.tmp");
        let written = std::fs::File::create(&temporary).and_then(|mut out| {
            out.write_all((lines.join("\n") + "\n").as_bytes())?;
            out.sync_data()
        });
        written.is_ok() && std::fs::rename(&temporary, file).is_ok()
    }

    /// [`replace`], where nothing left is no file.
    fn keep(file: &Path, lines: &[&str]) -> bool {
        if lines.is_empty() { std::fs::remove_file(file).is_ok() } else { replace(file, lines) }
    }

    /// Moves `rows` in here and leaves in it the ones there is no room for.
    pub fn take(dir: &str, rows: &mut Vec<String>) {
        rows.retain(|row| !holds(dir, row) && !add(dir, row));
    }

    /// Whether the listen of `row` is here already: the app was closed after
    /// writing it here, and before taking it off where it was.
    fn holds(dir: &str, row: &str) -> bool {
        // Which playback it was, and when it began.
        let which = |row: &str| {
            let parts: Vec<&str> = row.split('\t').collect();
            (parts.len() == 9).then(|| (parts[1].to_string(), parts[8].to_string()))
        };
        let this = which(row);
        this.is_some() && read(&path(dir)).is_ok_and(|rows| rows.lines().any(|other| which(other) == this))
    }

    /// Adds one listen; false when it could not be written.
    pub fn append(dir: &str, listen: &Listen) -> bool {
        add(dir, &row(listen))
    }

    /// One listen as it is kept: tab-separated, like the one in progress.
    pub fn row(listen: &Listen) -> String {
        format!(
            "{}\t{}\t{}\t{}\t{}\t{}\t{}\t{}\t{}",
            listen.track_hex,
            listen.playback_id,
            listen.context_uri,
            listen.start_ms,
            listen.end_ms,
            listen.duration_ms,
            listen.reason_start,
            listen.reason_end.as_str(),
            listen.started_at,
        )
    }

    fn add(dir: &str, line: &str) -> bool {
        let _ = std::fs::create_dir_all(dir);
        let file = path(dir);
        // With a queue that cannot be read the listen is only added to it:
        // nothing of what is there is written again.
        let existing = read(&file).ok();
        let count = existing.as_ref().map_or(0, |rows| rows.lines().count());
        if let Some(rows) = existing.as_ref().filter(|_| count >= MAX_ENTRIES) {
            // Keep the newest: drop from the front, then add.
            let kept: Vec<&str> = rows.lines().skip(count + 1 - MAX_ENTRIES).chain([line]).collect();
            return replace(&file, &kept);
        }
        // On a line of its own, whatever a full disk or a closed app left of the last one.
        let whole = existing.is_some_and(|rows| rows.is_empty() || rows.ends_with('\n'));
        let row = format!("{}{line}\n", if whole { "" } else { "\n" });
        let written = std::fs::OpenOptions::new().create(true).append(true).open(&file).and_then(|mut out| {
            out.write_all(row.as_bytes())?;
            out.sync_data()
        });
        if written.is_ok() {
            log::info!("listen kept for later ({} waiting)", count + 1);
        }
        written.is_ok()
    }

    /// Sends everything waiting through [events], oldest first, and empties the queue.
    ///
    /// `dir` must be the one of the account the session of [events] is logged in as.
    pub fn flush(dir: &str, events: &EventService) {
        let file = path(dir);
        // Not to be read now: it waits for the next session, as it is.
        let Ok(raw) = read(&file) else {
            return;
        };
        if raw.is_empty() {
            return;
        }
        // Without those that left the last time, if the app was closed half way.
        let rows: Vec<&str> = raw.lines().filter(|row| !row.starts_with(SENT_MARK)).collect();
        // Nothing leaves that could not be taken off afterwards: on a disk that
        // takes no writing it would leave again at every session.
        if !keep(&file, &rows) || rows.is_empty() {
            return;
        }
        let Ok(mut queue) = std::fs::OpenOptions::new().write(true).open(&file) else {
            return;
        };
        let now = now_ms();
        let mut sent = 0;
        // What stays. Each one that leaves is marked where it is, before the
        // next: an app closed half way sends again that one at the most. One
        // byte, and not waited for down to the disk, which the system does by
        // itself for an app that is gone: this runs where the player's events
        // are told, and a full queue written whole at every row, five hundred
        // times, would hold them all back.
        let mut retained: Vec<&str> = Vec::new();
        let mut next = 0;
        for line in rows {
            let at = next;
            next += line.len() as u64 + 1;
            let parts: Vec<&str> = line.split('\t').collect();
            // A row cut short, or one the disk has spoiled.
            if parts.len() != 9 || line.contains(char::REPLACEMENT_CHARACTER) {
                continue;
            }
            let number = |index: usize| parts[index].parse::<u32>().unwrap_or(0);
            let started_at: u128 = parts[8].parse().unwrap_or(0);
            if started_at == 0 || now.saturating_sub(started_at) > MAX_AGE_MS {
                continue;
            }
            let Some(reason_end) = EndReason::parse(parts[7]) else {
                continue;
            };
            let admitted = events.track_transition(&Listen {
                track_hex: parts[0],
                playback_id: parts[1],
                context_uri: parts[2],
                start_ms: number(3),
                end_ms: number(4),
                duration_ms: number(5),
                reason_start: parts[6],
                reason_end,
                started_at,
            });
            if !admitted {
                retained.push(line);
                continue;
            }
            sent += 1;
            let mark = [SENT_MARK as u8];
            if queue.seek(SeekFrom::Start(at)).and_then(|_| queue.write_all(&mark)).is_err() {
                return;
            }
        }
        drop(queue);
        // Keep unadmitted rows atomically. Admitted posts have uncertain server delivery;
        // this is deliberately not an exactly-once delivery claim.
        keep(&file, &retained);
        if sent > 0 {
            log::info!("reported {sent} listens heard offline");
        }
    }
}

pub fn now_ms() -> u128 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis())
        .unwrap_or(0)
}

/// A 32-character hex id, which is the shape Spotify uses for both of these.
pub fn random_id() -> String {
    let mut id = String::with_capacity(32);
    for _ in 0..4 {
        // Exactly eight characters per part: Spotify's ids are 32 long, and a
        // u64 printed as hex ran to sixteen when the value was large enough,
        // which made every id a different length.
        let part = (SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.subsec_nanos() as u64)
            .unwrap_or(0)
            ^ rand_seed()) as u32;
        id.push_str(&format!("{part:08x}"));
    }
    id
}

fn rand_seed() -> u64 {
    use std::collections::hash_map::RandomState;
    use std::hash::{BuildHasher, Hasher};
    RandomState::new().build_hasher().finish()
}

/// 160 kbps, the ordinary quality this client asks for.
const BITRATE: u32 = 160_000;
const ENCODING: &str = "vorbis";

/// Where the play came from, in the client's own vocabulary.
const REFERRER: &str = "unknown";
const FEATURE_VERSION: &str = "harmony:4.21.0";

#[cfg(test)]
mod tests {
    use super::{now_ms, outbox, pending, waiting, EndReason, Listen};
    use std::time::SystemTime;

    fn listen(started_at: u128) -> Listen<'static> {
        Listen {
            track_hex: "00ff",
            playback_id: "p",
            context_uri: "spotify:playlist:x",
            start_ms: 0,
            end_ms: 120_000,
            duration_ms: 200_000,
            reason_start: "playbtn",
            reason_end: EndReason::TrackDone,
            started_at,
        }
    }

    fn scratch(name: &str) -> String {
        let dir = std::env::temp_dir().join(format!("fluidify-outbox-{name}-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&dir).unwrap();
        dir.to_string_lossy().to_string()
    }

    fn lines(dir: &str) -> Vec<String> {
        std::fs::read_to_string(std::path::Path::new(dir).join("listen-outbox"))
            .unwrap_or_default()
            .lines()
            .map(str::to_string)
            .collect()
    }

    #[test]
    fn appends_one_line_per_listen_with_every_field() {
        let dir = scratch("append");
        outbox::append(&dir, &listen(1));
        outbox::append(&dir, &listen(2));
        let lines = lines(&dir);
        assert_eq!(lines.len(), 2);
        assert_eq!(lines[1].split('\t').count(), 9);
        assert!(lines[1].ends_with("\ttrackdone\t2"));
    }

    #[test]
    fn keeps_only_the_newest_when_full() {
        let dir = scratch("bound");
        for i in 0..(outbox::MAX_ENTRIES as u128 + 7) {
            outbox::append(&dir, &listen(i + 1));
        }
        let lines = lines(&dir);
        assert_eq!(lines.len(), outbox::MAX_ENTRIES);
        assert!(lines[0].ends_with("\t8"), "oldest kept is {}", lines[0]);
        assert!(lines.last().unwrap().ends_with(&format!("\t{}", outbox::MAX_ENTRIES + 7)));
    }

    fn interrupted(playback_id: &str, started_at: u128) -> pending::Pending {
        pending::Pending {
            track_hex: "00ff".into(), playback_id: playback_id.into(), context_uri: "spotify:playlist:x".into(),
            start_ms: 0, position_ms: 40_000, duration_ms: 200_000, started_at,
        }
    }

    fn rows(dir: &str) -> Vec<u128> {
        lines(dir).iter().map(|line| line.rsplit('\t').next().unwrap().parse().unwrap()).collect()
    }

    /// What was left with no name goes to nobody, whatever hour it carries.
    #[test]
    fn listens_with_no_name_are_thrown_away_and_the_others_are_not_touched() {
        let root = scratch("unnamed");
        let cache = format!("{root}/cache");
        let own = waiting::directory(std::path::Path::new(&root), "whoever is in");
        outbox::append(&own, &listen(1));
        // Heard with the clock an hour ahead, by who was in before it was put right.
        let ahead = now_ms() + 60 * 60 * 1000;
        outbox::append(&cache, &listen(ahead));
        pending::write(&cache, &[], Some(&interrupted("q", ahead)));
        std::fs::write(format!("{cache}/something-else"), "x").unwrap();
        waiting::discard_unnamed(&cache);
        let left: Vec<_> = std::fs::read_dir(&cache).unwrap().map(|file| file.unwrap().file_name()).collect();
        assert_eq!(left, ["something-else"]);
        assert_eq!(rows(&own), [1]);
    }

    #[test]
    fn every_account_has_a_directory_beside_the_credential_that_does_not_say_its_name() {
        let root = waiting::root("/data/files/librespot");
        assert_eq!(root, std::path::Path::new("/data/files/listens"));
        let alice = waiting::directory(&root, "alice");
        // The watch works the same name out in NightlySyncWorker: WaitingListensTest has it too.
        assert!(alice.ends_with(ALICE), "{alice}");
        assert_ne!(alice, waiting::directory(&root, "bob"));
    }

    const ALICE: &str = "52c7feed328ff537ed759c7819b35600e2bb95c1c041387b5aad1c223716c87c";

    #[test]
    fn an_account_that_never_came_back_is_forgotten_with_its_last_listen() {
        let root = scratch("sweep");
        let root = std::path::Path::new(&root);
        let (gone, recent) = (waiting::directory(root, "gone"), waiting::directory(root, "recent"));
        outbox::append(&gone, &listen(1));
        outbox::append(&recent, &listen(1));
        let old = SystemTime::now() - std::time::Duration::from_millis(outbox::MAX_AGE_MS as u64 + 60_000);
        std::fs::File::options().write(true).open(format!("{gone}/listen-outbox")).unwrap().set_modified(old).unwrap();
        waiting::sweep(root);
        assert!(!std::path::Path::new(&gone).exists());
        assert_eq!(rows(&recent), [1]);
    }

    /// The app closed between the queue and the file the listen came from.
    #[test]
    fn a_listen_already_in_the_queue_is_not_put_there_twice() {
        let dir = scratch("twice");
        pending::write(&dir, &[], Some(&interrupted("q", 5)));
        pending::to_outbox(&dir);
        assert!(!std::path::Path::new(&dir).join("pending-listen").exists());
        pending::write(&dir, &[], Some(&interrupted("q", 5)));
        pending::to_outbox(&dir);
        assert!(!std::path::Path::new(&dir).join("pending-listen").exists());
        assert_eq!(rows(&dir), [5]);
    }

    /// A disk that takes nothing: here the queue is something that can be neither read nor written.
    #[test]
    fn an_interrupted_listen_stays_until_the_queue_has_it() {
        let dir = scratch("nowhere");
        let queue = std::path::Path::new(&dir).join("listen-outbox");
        std::fs::create_dir(&queue).unwrap();
        pending::write(&dir, &[], Some(&interrupted("q", 5)));
        pending::to_outbox(&dir);
        assert!(!outbox::append(&dir, &listen(6)));
        assert!(std::path::Path::new(&dir).join("pending-listen").is_file(), "the only copy there is");
        std::fs::remove_dir(&queue).unwrap();
        pending::to_outbox(&dir);
        assert_eq!(rows(&dir), [5]);
        assert!(!std::path::Path::new(&dir).join("pending-listen").exists());
    }

    /// A row the disk had no room for the end of, and one it has spoiled, do not take the next with them.
    #[test]
    fn a_listen_after_a_row_cut_short_is_whole() {
        let dir = scratch("cut");
        outbox::append(&dir, &listen(1));
        let queue = std::path::Path::new(&dir).join("listen-outbox");
        let mut bytes = std::fs::read(&queue).unwrap();
        bytes.extend_from_slice(b"00ff\tp\tspotify:\xff\xfe");
        std::fs::write(&queue, bytes).unwrap();
        assert!(outbox::append(&dir, &listen(2)));
        let kept = String::from_utf8_lossy(&std::fs::read(&queue).unwrap()).into_owned();
        assert_eq!(kept.lines().filter(|line| line.split('\t').count() == 9).count(), 2);
    }

    #[test]
    fn end_reasons_round_trip() {
        for reason in [EndReason::TrackDone, EndReason::Forward, EndReason::Backward, EndReason::EndPlay] {
            assert_eq!(EndReason::parse(reason.as_str()).map(|r| r.as_str()), Some(reason.as_str()));
        }
    }
}


#[cfg(test)]
mod manual_offline_reporting_tests {
    use super::*;
    use librespot_core::{network::{NetworkAuthority, Snapshot}, SessionConfig};
    use std::sync::{Arc, atomic::{AtomicUsize, Ordering}};

    #[tokio::test]
    async fn revocation_between_outbox_selection_and_mercury_enqueue_retains_every_unadmitted_listen() {
        let directory = std::env::temp_dir().join(format!("offline-reporting-{}",random_id()));
        std::fs::create_dir_all(&directory).unwrap(); let dir=directory.to_str().unwrap();
        let authority=NetworkAuthority::new(Snapshot { revision:0,manual:false });
        let admissions=Arc::new(AtomicUsize::new(0)); let recorded=admissions.clone();
        authority.set_dispatch_observer(Arc::new(move |_| { recorded.fetch_add(1,Ordering::SeqCst); Ok(()) }));
        let session=Session::new_with_network(SessionConfig::default(),None,authority.lease().unwrap());
        let mut events=EventService::new(session);
        let revoke=authority.clone();
        events.before_post=Some(Box::new(move || {
            revoke.apply(Snapshot { revision:1,manual:true }).unwrap();
            revoke.apply(Snapshot { revision:2,manual:false }).unwrap();
        }));
        let listen=Listen { track_hex:"00000000000000000000000000000001",playback_id:"synthetic",
            context_uri:"spotify:playlist:synthetic",start_ms:0,end_ms:40_000,duration_ms:80_000,
            reason_start:"playbtn",reason_end:EndReason::TrackDone,started_at:now_ms() };
        outbox::append(dir,&listen); outbox::append(dir,&listen);
        let before=std::fs::read(directory.join("listen-outbox")).unwrap();
        outbox::flush(dir,&events);
        assert_eq!(std::fs::read(directory.join("listen-outbox")).unwrap(),before);
        assert_eq!(admissions.load(Ordering::SeqCst),0);
        pending::write(dir,&[],Some(&pending::Pending { track_hex:listen.track_hex.into(),playback_id:"interrupted".into(),
            context_uri:listen.context_uri.into(),start_ms:0,position_ms:40_000,duration_ms:80_000,started_at:listen.started_at }));
        pending::to_outbox(dir); outbox::flush(dir,&events);
        assert_eq!(std::fs::read_to_string(directory.join("listen-outbox")).unwrap().lines().count(),3);
        assert_eq!(admissions.load(Ordering::SeqCst),0);
        std::fs::remove_dir_all(directory).unwrap();
    }

    /// `account`'s queue with `count` listens in it, and a session of theirs to send them with.
    fn waiting_for(account: &str, count: u128, started_at: u128) -> (std::path::PathBuf, EventService) {
        // Alone in a directory of the test's: `sweep` looks at everything beside it.
        let directory = std::env::temp_dir().join(format!("fluidify-listens-{}", random_id())).join(account);
        let session = Session::new_with_network(SessionConfig::default(), None,
            NetworkAuthority::new(Snapshot { revision: 0, manual: false }).lease().unwrap());
        session.set_username(account);
        for i in 0..count {
            assert!(outbox::append(directory.to_str().unwrap(), &Listen {
                track_hex: "00ff", playback_id: &format!("p{i}"), context_uri: "spotify:playlist:x", start_ms: 0,
                end_ms: 40_000, duration_ms: 80_000, reason_start: "playbtn", reason_end: EndReason::TrackDone,
                started_at: started_at + i,
            }));
        }
        (directory, EventService::new(session))
    }
    fn sent_by(account: &str) -> usize {
        SENT.lock().unwrap().iter().filter(|(whose, _)| whose == account).count()
    }

    /// The app may be closed at any of them.
    #[tokio::test]
    async fn the_queue_on_the_disk_follows_what_is_sent() {
        let (directory, mut events) = waiting_for("follows", 12, now_ms());
        let queue = directory.join("listen-outbox");
        let left = Arc::new(std::sync::Mutex::new(Vec::new()));
        let half_way = Arc::new(std::sync::Mutex::new(Vec::new()));
        let (seen, looked, copy) = (left.clone(), queue.clone(), half_way.clone());
        events.before_post = Some(Box::new(move || {
            let now = std::fs::read_to_string(&looked).unwrap();
            let waiting = now.lines().filter(|row| !row.starts_with(outbox::SENT_MARK)).count();
            if waiting == 8 { *copy.lock().unwrap() = now.into_bytes(); }
            seen.lock().unwrap().push(waiting);
        }));
        outbox::flush(directory.to_str().unwrap(), &events);
        let expected: Vec<usize> = (1..=12).rev().collect();
        assert_eq!(*left.lock().unwrap(), expected, "each of them is off the disk before the next leaves");
        assert!(!queue.exists());
        assert_eq!(sent_by("follows"), 12);
        // Closed there: the eight that were left go at the next session, and none of the others again.
        std::fs::write(&queue, half_way.lock().unwrap().as_slice()).unwrap();
        outbox::flush(directory.to_str().unwrap(), &events);
        assert_eq!(sent_by("follows"), 12 + 8);
        assert!(!queue.exists());
        let _ = std::fs::remove_dir_all(directory.parent().unwrap());
    }

    #[tokio::test]
    async fn nothing_is_sent_that_could_not_be_taken_off_the_queue() {
        let (directory, events) = waiting_for("unwritable", 3, now_ms());
        let queue = directory.join("listen-outbox");
        let before = std::fs::read(&queue).unwrap();
        // Where the new queue is written before it takes the place of the old one.
        let taken = directory.join("listen-outbox.pending.tmp");
        std::fs::create_dir(&taken).unwrap();
        outbox::flush(directory.to_str().unwrap(), &events);
        outbox::flush(directory.to_str().unwrap(), &events);
        assert_eq!(sent_by("unwritable"), 0);
        assert_eq!(std::fs::read(&queue).unwrap(), before);
        std::fs::remove_dir(&taken).unwrap();
        outbox::flush(directory.to_str().unwrap(), &events);
        outbox::flush(directory.to_str().unwrap(), &events);
        assert_eq!(sent_by("unwritable"), 3);
        let _ = std::fs::remove_dir_all(directory.parent().unwrap());
    }

    /// Heard with the clock ahead, and the clock put right since: later than now, and still its account's to send.
    #[tokio::test]
    async fn a_clock_put_back_loses_no_listen_of_the_account() {
        let (directory, events) = waiting_for("clock", 2, now_ms() + 3 * 60 * 60 * 1000);
        waiting::sweep(directory.parent().unwrap());
        outbox::flush(directory.to_str().unwrap(), &events);
        assert_eq!(sent_by("clock"), 2);
        let _ = std::fs::remove_dir_all(directory.parent().unwrap());
    }
}
