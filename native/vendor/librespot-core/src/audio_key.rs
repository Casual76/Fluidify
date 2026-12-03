use std::{
    collections::HashMap,
    io::Write,
    sync::{
        Mutex, OnceLock,
        atomic::{AtomicBool, Ordering},
    },
    time::{Duration, Instant},
};

use byteorder::{BigEndian, ByteOrder, WriteBytesExt};
use bytes::Bytes;
use thiserror::Error;
use tokio::sync::oneshot;

use crate::{Error, FileId, SpotifyId, packet::PacketType, util::SeqGenerator};

#[derive(Debug, Hash, PartialEq, Eq, Copy, Clone)]
pub struct AudioKey(pub [u8; 16]);

#[derive(Debug, Error)]
pub enum AudioKeyError {
    #[error("audio key error")]
    AesKey,
    #[error("other end of channel disconnected")]
    Channel,
    #[error("unexpected packet type {0}")]
    Packet(u8),
    #[error("sequence {0} not pending")]
    Sequence(u32),
    #[error("audio key response timeout")]
    Timeout,
}

impl From<AudioKeyError> for Error {
    fn from(err: AudioKeyError) -> Self {
        match err {
            AudioKeyError::AesKey => Error::unavailable(err),
            AudioKeyError::Channel => Error::aborted(err),
            AudioKeyError::Sequence(_) => Error::aborted(err),
            AudioKeyError::Packet(_) => Error::unimplemented(err),
            AudioKeyError::Timeout => Error::aborted(err),
        }
    }
}

// LOCAL PATCH: `cool_off_until` is when the next key may be asked for, and
// `cool_off` how long the wait becomes if that one is refused too. The macro
// takes no doc comments on its fields, hence this note; see
// [AudioKeyManager::request] for what they are for.
component! {
    AudioKeyManager : AudioKeyManagerInner {
        sequence: SeqGenerator<u32> = SeqGenerator::new(0),
        pending: HashMap<u32, oneshot::Sender<Result<AudioKey, Error>>> = HashMap::new(),
        cool_off_until: Option<Instant> = None,
        cool_off: Duration = FIRST_COOL_OFF,
        known: Vec<((SpotifyId, FileId), AudioKey)> = Vec::new(),
    }
}

/// LOCAL PATCH: how many keys are remembered for the life of the session.
///
/// A key belongs to a file of a track and does not change, so a track played
/// again asks for nothing. Worth remembering because the thing that runs into
/// Spotify's limit is a listener going back and forth over the same handful of
/// songs: without this, every pass spent another request, and the refusals
/// that followed held up the song they actually stopped on.
///
/// Sixty-four of them is a few kilobytes and further back than anybody skips.
const KEYS_REMEMBERED: usize = 64;

/// LOCAL PATCH: when playback last asked for a key.
///
/// So a refusal can be told apart: one that lands while a song is waiting to
/// start is the listener's business, one that only the download queue ran into
/// with nothing playing is not. Only playback writes here.
static PLAYBACK_AT: Mutex<Option<Instant>> = Mutex::new(None);

/// Called by the player before it asks for a key.
pub fn note_playback_request() {
    if let Ok(mut at) = PLAYBACK_AT.lock() {
        *at = Some(Instant::now());
    }
}

/// How long ago playback last asked, or `None` if it never has.
pub fn since_playback_request() -> Option<Duration> {
    PLAYBACK_AT
        .lock()
        .ok()?
        .map(|at| Instant::now().saturating_duration_since(at))
}

/// LOCAL PATCH: told when a key playback asked for is refused, and when one
/// comes back after that.
///
/// So the app can say why nothing is starting. Without it a refused song sits
/// at the start with no time on it and nothing else happens, which to the
/// listener is the app broken rather than Spotify saying no. Downloads refused
/// on their own, with playback quiet, are not reported: nobody is waiting on a
/// song then.
///
/// The hook is given a [Refusal] as a number: 0 over, 1 refused, 2 refused to
/// the account.
static ON_PLAYBACK_REFUSAL: OnceLock<fn(i64)> = OnceLock::new();
static PLAYBACK_REFUSED: AtomicBool = AtomicBool::new(false);
static ACCOUNT_REPORTED: AtomicBool = AtomicBool::new(false);
static EVER_GRANTED: AtomicBool = AtomicBool::new(false);
static FIRST_REFUSED: Mutex<Option<Instant>> = Mutex::new(None);

/// What a refusal is reported as.
///
/// Spotify refuses these keys for two reasons that look the same on the wire.
/// A burst of requests is refused for a minute or so, and waiting fixes it.
/// Some accounts, mostly newer ones, are refused every key, all the time,
/// whatever device they are on (librespot#1649), and waiting fixes nothing:
/// telling them to try again in a few minutes sends them round in circles. An
/// account that has not had a single key since the app started, over a few
/// minutes of asking, is taken to be the second.
#[repr(i64)]
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Refusal {
    Over = 0,
    Refused = 1,
    Account = 2,
}

/// How recent a playback request has to be for a refusal to be its.
///
/// Longer than one load's own retries take: three refusals with the hold
/// doubling between them, plus the player trying the load again, run past a
/// minute.
const PLAYBACK_WAITING: Duration = Duration::from_secs(90);

/// How long refusals with no key in between make it the account's.
///
/// A burst of requests is refused for about a minute; seventy seconds is past
/// that, and short enough that the refusals one press of play produces get
/// there.
const ACCOUNT_AFTER: Duration = Duration::from_secs(70);

/// Sets where refusals are reported; see [ON_PLAYBACK_REFUSAL]. Only the first
/// call counts.
pub fn on_playback_refusal(hook: fn(i64)) {
    let _ = ON_PLAYBACK_REFUSAL.set(hook);
}

/// LOCAL PATCH: a refusal Spotify sent (`AesKeyError`, or a reply of the
/// wrong size), as opposed to a timeout or a broken channel.
fn is_refusal(e: &Error) -> bool {
    matches!(e.error.downcast_ref::<AudioKeyError>(), Some(AudioKeyError::AesKey))
}

fn report_refusal(refused: bool) {
    if let Some(what) = refusal_to_report(refused) {
        if let Some(hook) = ON_PLAYBACK_REFUSAL.get() {
            hook(what as i64);
        }
    }
}

/// What, if anything, a key refused (`true`) or granted (`false`) is to be
/// reported as: once for a run of refusals, once more if the run turns out to
/// be the account's, and once when it is over.
fn refusal_to_report(refused: bool) -> Option<Refusal> {
    if !refused {
        EVER_GRANTED.store(true, Ordering::SeqCst);
        ACCOUNT_REPORTED.store(false, Ordering::SeqCst);
        if let Ok(mut first) = FIRST_REFUSED.lock() {
            *first = None;
        }
        return PLAYBACK_REFUSED
            .swap(false, Ordering::SeqCst)
            .then_some(Refusal::Over);
    }
    if !since_playback_request().is_some_and(|ago| ago < PLAYBACK_WAITING) {
        return None;
    }
    let refused_for = FIRST_REFUSED
        .lock()
        .map(|mut first| first.get_or_insert_with(Instant::now).elapsed())
        .unwrap_or_default();
    if !EVER_GRANTED.load(Ordering::SeqCst)
        && refused_for >= ACCOUNT_AFTER
        && !ACCOUNT_REPORTED.swap(true, Ordering::SeqCst)
    {
        PLAYBACK_REFUSED.store(true, Ordering::SeqCst);
        Some(Refusal::Account)
    } else if !PLAYBACK_REFUSED.swap(true, Ordering::SeqCst) {
        Some(Refusal::Refused)
    } else {
        None
    }
}

/// LOCAL PATCH: remembers a key that came back, the newest last, the oldest
/// dropped past [KEYS_REMEMBERED].
fn remember(known: &mut Vec<((SpotifyId, FileId), AudioKey)>, track: SpotifyId, file: FileId, key: AudioKey) {
    known.retain(|((id, of), _)| !(*id == track && *of == file));
    known.push(((track, file), key));
    if known.len() > KEYS_REMEMBERED {
        known.remove(0);
    }
}

/// LOCAL PATCH: how long to leave the key service alone after it refuses one.
///
/// Spotify meters these: a burst of requests — a run of skips, a preload
/// landing on top of a load, a failed load being tried again — is answered by
/// refusing everything for around a minute, and every retry inside that minute
/// makes it worse rather than better. Measured on this app: thirty-nine
/// requests in seventy seconds, four different tracks, none of them playable,
/// and everything fine on either side of the window.
///
/// So a refusal puts the whole session on hold, doubling until the cap, and one
/// key that comes back clears it.
const FIRST_COOL_OFF: Duration = Duration::from_secs(3);
const MAX_COOL_OFF: Duration = Duration::from_secs(30);

impl AudioKeyManager {
    pub(crate) fn dispatch(&self, cmd: PacketType, mut data: Bytes) -> Result<(), Error> {
        // LOCAL PATCH: `split_to` and `read_u32` panic under four bytes; see
        // the key below.
        if data.len() < 4 {
            return Err(AudioKeyError::Packet(cmd as u8).into());
        }
        let seq = BigEndian::read_u32(data.split_to(4).as_ref());

        let sender = self
            .lock(|inner| inner.pending.remove(&seq))
            .ok_or(AudioKeyError::Sequence(seq))?;

        match cmd {
            PacketType::AesKey => {
                // LOCAL PATCH: a key of the wrong length is refused rather than
                // copied. `copy_from_slice` panics on a short packet, and the
                // panic is on the task that reads every packet of the session,
                // so one bad answer took the whole connection down with it.
                // After go-librespot 287a478, which found the same packet
                // being taken as a zero-padded, wrong key.
                let Ok(key) = <[u8; 16]>::try_from(data.as_ref()) else {
                    error!("audio key of {} bytes, expected 16", data.len());
                    let _ = sender.send(Err(AudioKeyError::AesKey.into()));
                    return Ok(());
                };
                sender
                    .send(Ok(AudioKey(key)))
                    .map_err(|_| AudioKeyError::Channel)?
            }
            PacketType::AesKeyError => {
                // LOCAL PATCH: read with get(), for the same reason as above.
                let code = |at: usize| data.get(at).copied().unwrap_or_default();
                error!("error audio key {:x} {:x}", code(0), code(1));
                sender
                    .send(Err(AudioKeyError::AesKey.into()))
                    .map_err(|_| AudioKeyError::Channel)?
            }
            _ => {
                trace!("Did not expect {cmd:?} AES key packet with data {data:#?}");
                return Err(AudioKeyError::Packet(cmd as u8).into());
            }
        }

        Ok(())
    }

    /// LOCAL PATCH: retries a refused or timed-out key before giving up.
    ///
    /// Skipping quickly fires a burst of key requests, and Spotify answers some
    /// of them with `AesKeyError`. Upstream gives up on the first refusal, and
    /// the player then goes on to decode the still-encrypted bytes: the decoder
    /// dies on the garbage, the track ends immediately, the engine advances,
    /// and the next one is refused too. From the listener's side a run of skips
    /// turns into silence with the queue still moving.
    ///
    /// The refusal is rate limiting rather than a verdict on the track, so a
    /// short wait usually clears it. Only the transient failures are retried;
    /// a broken channel or an unexpected packet is structural and repeating it
    /// would just add latency to an error that is not going to change.
    pub async fn request(&self, track: SpotifyId, file: FileId) -> Result<AudioKey, Error> {
        // LOCAL PATCH: asked for before, and the answer does not change.
        if let Some(key) = self.known(track, file) {
            return Ok(key);
        }

        const ATTEMPTS: usize = 3;

        let mut last = None;

        for attempt in 0..ATTEMPTS {
            // Whatever is left of the hold from the last refusal, whoever it
            // was that ran into it.
            if let Some(wait) = self.lock(|inner| {
                inner
                    .cool_off_until
                    .and_then(|until| until.checked_duration_since(Instant::now()))
            }) {
                debug!("waiting {wait:?} before asking for another audio key");
                self.session().network().run(async { tokio::time::sleep(wait).await; Ok(()) }).await?;
            }

            match self.request_once(track, file).await {
                Ok(key) => {
                    self.lock(|inner| {
                        // LOCAL PATCH: remembered, so the next pass over this
                        // track costs nothing; see KEYS_REMEMBERED.
                        remember(&mut inner.known, track, file, key);
                        inner.cool_off_until = None;
                        inner.cool_off = FIRST_COOL_OFF;
                    });
                    // LOCAL PATCH: the end of a run of refusals, if there was one.
                    report_refusal(false);
                    return Ok(key);
                }
                Err(e) => {
                    // Through the boxed cause, not the wrapper. This `Error` is
                    // librespot's own: a `kind` plus the error it was built
                    // from, and only the latter says which failure this was.
                    let transient = matches!(
                        e.error.downcast_ref::<AudioKeyError>(),
                        Some(AudioKeyError::AesKey) | Some(AudioKeyError::Timeout)
                    );
                    if transient {
                        // The hold belongs to the session, not to this request:
                        // the next track is about to ask for one too, and it
                        // will be refused for the same reason.
                        self.lock(|inner| {
                            let wait = inner.cool_off;
                            inner.cool_off_until = Some(Instant::now() + wait);
                            inner.cool_off = (wait * 2).min(MAX_COOL_OFF);
                            warn!("audio key refused, holding off for {wait:?}");
                        });
                        // LOCAL PATCH: told to the app; see ON_PLAYBACK_REFUSAL.
                        // Only a refusal Spotify actually sent. A timeout is
                        // as likely a network half gone as a limit, and
                        // reported as one it told the listener their account
                        // was refused, and remembered it, on a bad signal.
                        if is_refusal(&e) {
                            report_refusal(true);
                        }
                    }
                    if !transient || attempt + 1 == ATTEMPTS {
                        return Err(e);
                    }
                    debug!("audio key attempt {} failed, retrying", attempt + 1);
                    last = Some(e);
                }
            }
        }

        Err(last.unwrap_or_else(|| AudioKeyError::Timeout.into()))
    }

    /// LOCAL PATCH: the key this session already has for that file, if any.
    fn known(&self, track: SpotifyId, file: FileId) -> Option<AudioKey> {
        self.lock(|inner| {
            inner
                .known
                .iter()
                .find(|((id, of), _)| *id == track && *of == file)
                .map(|(_, key)| *key)
        })
    }

    async fn request_once(&self, track: SpotifyId, file: FileId) -> Result<AudioKey, Error> {
        let (tx, rx) = oneshot::channel();

        let seq = self.lock(move |inner| {
            let seq = inner.sequence.get();
            inner.pending.insert(seq, tx);
            seq
        });

        self.send_key_request(seq, track, file)?;
        const KEY_RESPONSE_TIMEOUT: Duration = Duration::from_millis(1500);
        match tokio::time::timeout(KEY_RESPONSE_TIMEOUT, rx).await {
            Err(_) => {
                error!("Audio key response timeout");
                // Upstream leaves the entry behind, so a burst of timeouts
                // grows the map for the life of the session.
                self.lock(|inner| inner.pending.remove(&seq));
                Err(AudioKeyError::Timeout.into())
            }
            Ok(k) => k?,
        }
    }

    fn send_key_request(&self, seq: u32, track: SpotifyId, file: FileId) -> Result<(), Error> {
        let mut data: Vec<u8> = Vec::new();
        data.write_all(&file.0)?;
        data.write_all(&track.to_raw())?;
        data.write_u32::<BigEndian>(seq)?;
        data.write_u16::<BigEndian>(0x0000)?;

        self.session().send_packet(PacketType::RequestKey, data)
    }
}

// LOCAL PATCH: tests for the patches above, on a manager with no session.
#[cfg(test)]
mod tests {
    use super::*;
    use crate::session::SessionWeak;

    fn manager() -> AudioKeyManager {
        AudioKeyManager::new(SessionWeak::detached())
    }

    fn waiting(keys: &AudioKeyManager, seq: u32) -> oneshot::Receiver<Result<AudioKey, Error>> {
        let (tx, rx) = oneshot::channel();
        keys.lock(|inner| inner.pending.insert(seq, tx));
        rx
    }

    fn packet(seq: u32, rest: &[u8]) -> Bytes {
        let mut data = seq.to_be_bytes().to_vec();
        data.extend_from_slice(rest);
        Bytes::from(data)
    }

    // C11: a reply too short to carry even its sequence number is refused.
    #[test]
    fn a_reply_without_a_sequence_is_refused_not_a_panic() {
        let keys = manager();
        assert!(keys.dispatch(PacketType::AesKey, Bytes::from_static(&[0, 1])).is_err());
        assert!(keys.dispatch(PacketType::AesKeyError, Bytes::new()).is_err());
    }

    // C11: a key of the wrong length is a refused key, not a copied one.
    #[test]
    fn a_short_key_is_a_refusal() {
        let keys = manager();
        let mut rx = waiting(&keys, 7);
        assert!(keys.dispatch(PacketType::AesKey, packet(7, &[1, 2, 3])).is_ok());
        let answer = rx.try_recv().expect("answered");
        assert!(matches!(
            answer.unwrap_err().error.downcast_ref::<AudioKeyError>(),
            Some(AudioKeyError::AesKey)
        ));
    }

    // C11: an error with no code in it is still read as an error.
    #[test]
    fn an_error_without_its_code_is_a_refusal() {
        let keys = manager();
        let mut rx = waiting(&keys, 8);
        assert!(keys.dispatch(PacketType::AesKeyError, packet(8, &[])).is_ok());
        assert!(rx.try_recv().expect("answered").is_err());
    }

    fn track(n: u8) -> SpotifyId {
        SpotifyId::from_raw(&[n; 16]).unwrap()
    }

    fn file(n: u8) -> FileId {
        FileId([n; 20])
    }

    // C16: a key already had is answered without asking Spotify again. The
    // manager has no session, so reaching the network would panic.
    #[tokio::test]
    async fn a_key_already_had_is_not_asked_for_again() {
        let keys = manager();
        keys.lock(|inner| remember(&mut inner.known, track(1), file(1), AudioKey([3; 16])));
        assert_eq!(keys.request(track(1), file(1)).await.unwrap(), AudioKey([3; 16]));
        assert_eq!(keys.known(track(1), file(2)), None);
        assert_eq!(keys.known(track(2), file(1)), None);
    }

    // C16: only the newest KEYS_REMEMBERED are kept, and one heard again moves
    // to the front of the line rather than being kept twice.
    #[test]
    fn the_oldest_keys_are_forgotten_first() {
        let mut known = Vec::new();
        for n in 0..=KEYS_REMEMBERED as u8 {
            remember(&mut known, track(n), file(n), AudioKey([n; 16]));
        }
        assert_eq!(known.len(), KEYS_REMEMBERED);
        assert!(!known.iter().any(|((id, _), _)| *id == track(0)));

        remember(&mut known, track(1), file(1), AudioKey([1; 16]));
        assert_eq!(known.len(), KEYS_REMEMBERED);
        assert_eq!(known.last().unwrap().0, (track(1), file(1)));
        assert_eq!(known.iter().filter(|((id, _), _)| *id == track(1)).count(), 1);
    }

    // C18: what a refusal is reported as. One test, since the state is the
    // process's: once per run, only while playback waits, the account's after
    // ACCOUNT_AFTER with no key ever granted, and over when a key comes back.
    #[test]
    fn refusals_are_reported_once_per_run_and_only_to_a_waiting_listener() {
        // Nothing playing: a download's refusal says nothing.
        if let Ok(mut at) = PLAYBACK_AT.lock() {
            *at = None;
        }
        assert_eq!(refusal_to_report(true), None);

        note_playback_request();
        assert_eq!(refusal_to_report(true), Some(Refusal::Refused));
        assert_eq!(refusal_to_report(true), None);

        // Refused long enough, and never a key: the account's, said once more.
        if let Ok(mut first) = FIRST_REFUSED.lock() {
            *first = Instant::now().checked_sub(ACCOUNT_AFTER + Duration::from_secs(1));
        }
        assert_eq!(refusal_to_report(true), Some(Refusal::Account));
        assert_eq!(refusal_to_report(true), None);

        // A key: the run is over, and an account that got one is not refused.
        assert_eq!(refusal_to_report(false), Some(Refusal::Over));
        assert_eq!(refusal_to_report(false), None);
        assert_eq!(refusal_to_report(true), Some(Refusal::Refused));
        if let Ok(mut first) = FIRST_REFUSED.lock() {
            *first = Instant::now().checked_sub(ACCOUNT_AFTER + Duration::from_secs(1));
        }
        assert_eq!(refusal_to_report(true), None);
        assert_eq!(refusal_to_report(false), Some(Refusal::Over));
    }

    // C18: only a refusal Spotify sent is told to the app; a timeout (a weak
    // signal as often as a limit) keeps its retries and says nothing.
    #[test]
    fn only_a_refusal_spotify_sent_counts_as_one() {
        assert!(is_refusal(&AudioKeyError::AesKey.into()));
        assert!(!is_refusal(&AudioKeyError::Timeout.into()));
        assert!(!is_refusal(&AudioKeyError::Channel.into()));
    }

    #[test]
    fn a_whole_key_is_handed_over() {
        let keys = manager();
        let mut rx = waiting(&keys, 9);
        assert!(keys.dispatch(PacketType::AesKey, packet(9, &[5; 16])).is_ok());
        assert_eq!(rx.try_recv().expect("answered").unwrap(), AudioKey([5; 16]));
    }
}
