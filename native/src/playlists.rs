//! Changing the account's playlists, over the access point.
//!
//! The Web API cannot do this, and the reason is worth writing down because it
//! looks for all the world like a permissions bug and is not one.
//!
//! `POST https://api.spotify.com/v1/playlists/{id}/tracks` was measured against
//! this account, on a playlist it owns, with `playlist-modify-private` and
//! `playlist-modify-public` provably granted:
//!
//! * through the listener's own registered application — which is in Spotify's
//!   Development Mode, as every individual's registration is — it answers **403
//!   `{"error":{"status":403,"message":"Forbidden"}}`**, and answers it the same
//!   way to a body of `{"uris":[]}`, so it is not the payload. `PUT
//!   /v1/playlists/{id}/followers` on the same playlist with the same token
//!   succeeded, so it is not the token, the scopes or the ownership either. It
//!   is the application.
//! * through a token minted from the playing session, it answers **429 "API rate
//!   limit exceeded"**, with `Retry-After` climbing 18 → 37 → 57 seconds and
//!   still refusing after nine idle minutes. That is the shared client id's
//!   quota, which [`crate::catalog`] already documents at the top of its file:
//!   "its quota is consumed by every other user of that id and runs out no
//!   matter how careful we are".
//!
//! So both credentials fail, for two unrelated reasons, and neither is anything
//! the listener can fix. What the official client does instead is what this
//! module does: post a change to the access point, authenticated by the session
//! that is already playing the music. No registration, no quota, no scopes.
//!
//! ### The shape of a change
//!
//! ```text
//! ListChanges { base_revision, deltas: [
//!     Delta { ops: [ Op { kind: ADD, add: Add { items: [Item { uri }], add_last: true } } ] }
//! ] }
//! ```
//!
//! ### Exactly one attempt, and why that is not timidity
//!
//! The first version of this file retried on what it took to be a conflict, and
//! put three copies of one song into a real playlist. The reason is worth
//! keeping: **a successful ADD comes back with `resulting_revisions` empty**,
//! even though the request asks for them. The server answers an append by
//! returning the whole list — revision, length, attributes, contents — and
//! nothing else. Reading that emptiness as "not applied" turns every success
//! into a retry, and every retry into another copy.
//!
//! Underneath that, [`SpClient`] re-sends the identical body up to ten times on
//! its own (`RequestStrategy::TryTimes(10)`) whenever the access point answers
//! 500, 503 or 504, and it re-salts the query string each time so nothing
//! upstream can deduplicate them. Hence [`RequestOptions::once`] on
//! the write.
//!
//! What a rejected change looks like is **unknown** — there is no observation of
//! one anywhere, and the reply carries `sync_result`, `multiple_heads` and
//! `up_to_date`, which is the machinery of a server that *rebases* a stale
//! change rather than refusing it. If it rebases, the revision protects nothing
//! and a retry is simply a second write. So: one attempt, and an honest error if
//! the answer cannot be read. Anyone adding a retry here must first observe a
//! real rejection, and must rebuild the message from a fresh head rather than
//! re-sending these bytes.

use crate::engine::{with_session, EngineResult};
use http::Method;
use librespot_core::http_client::HttpClientError;
use librespot_core::spclient::RequestOptions;
use librespot_core::Session;
use librespot_core::spotify_uri::SpotifyUri;
use librespot_core::SpotifyId;
use crate::playlist_add_rules::{Mark, Stopped};
use crate::{playlist_add_rules, playlist_remove_rules};
use crate::playlist_revision_rules::Superseded;
use librespot_protocol::playlist4_external::{
    op::Kind as OpKind, Add, Delta, Item, ItemAttributes, ListChanges, Op, Rem, SelectedListContent,
};
use protobuf::{Message, MessageField};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Mutex, MutexGuard};
use std::time::{Duration, Instant};

/// Appends a track to a playlist, at the end.
///
/// Idempotent it is not — Spotify's own client will happily hold the same song
/// twice, and refusing here would be a different product decision than the one
/// this app's UI makes. Callers that care check first.
///
/// A chunk of one: that the song is somewhere in the list proves nothing when
/// it was there before, so it is looked for where it should have landed.
///
/// An error that starts with `unsent:` or `refused:` is a song that is not in.
/// Any other may be of one that is: the app says that it does not know, and
/// does not offer to add it again.
pub fn add_track(playlist_uri: &str, track_uri: &str) -> EngineResult<()> {
    let unsent = |e: String| format!("unsent: {e}");
    // Rejected here rather than by the server, which accepts any string in an
    // `Item` and would write a row that no client can resolve.
    if !track_uri.starts_with("spotify:track:") {
        return Err(unsent(format!("not a track: {track_uri}")));
    }
    let (id, base62) = playlist_id(playlist_uri).map_err(unsent)?;
    let session = with_session(|s| s.clone()).map_err(unsent)?;
    let handle = crate::engine::runtime_handle().map_err(unsent)?;
    let chunk = [track_uri.to_string()];
    let sent = AtomicBool::new(false);
    // One limit for all of it, as long as one call: the watch is waiting too.
    let done = handle.block_on(crate::engine::within(
        crate::engine::CALL_TIMEOUT,
        "the playlist change",
        append_chunk(&session, &id, &base62, &chunk, None, LATE_LIST, &sent),
    ));
    match done {
        Ok(done) => done.map_err(Stopped::error),
        Err(late) if sent.load(Ordering::Relaxed) => Err(late),
        Err(late) => Err(unsent(late)),
    }
}

/// The id of a playlist, and how the playlist service writes it.
fn playlist_id(playlist_uri: &str) -> EngineResult<(SpotifyId, String)> {
    let SpotifyUri::Playlist { id, .. } =
        SpotifyUri::from_uri(playlist_uri).map_err(|e| format!("bad playlist uri: {e}"))?
    else {
        return Err(format!("not a playlist: {playlist_uri}"));
    };
    let base62 = id.to_base62().map_err(|e| format!("bad playlist id: {e}"))?;
    Ok((id, base62))
}

/// Appends many tracks, in order, a hundred to a change (L5: a whole album or
/// playlist into another playlist; Square 08efc670 does it with the Web API,
/// which this account cannot use, see the top of this file).
///
/// Each chunk is one change, built from a fresh head and sent once. Whether it
/// went in is read from the rows of the answer ([`playlist_add_rules::landed`]);
/// when the answer is lost or does not show them, they are read back, and if they
/// are not there the append stops: a list that has not moved may belong to a
/// server still at work on it, and sending again would be the chunk twice.
/// Returns how many tracks are confirmed in; an error carries that count as
/// `added:<n>:` in front, and what is known of the next chunk after it.
///
/// `mark` is what such an error said of the first chunk of `uris`, when nobody
/// knows how it went; empty otherwise. That chunk is sent again only if the list
/// is still the one it was sent to, and otherwise looked for: skipped if it is in
/// its place, and the append is over if it is not.
pub fn add_tracks(playlist_uri: &str, uris: &[String], mark: &str) -> EngineResult<usize> {
    let unsent = |e: String| playlist_add_rules::partial_error(0, &Stopped::unsent(e).error());
    if let Some(bad) = uris.iter().find(|uri| !uri.starts_with("spotify:track:")) {
        return Err(unsent(format!("not a track: {bad}")));
    }
    let mut mark = match mark {
        "" => None,
        // Without it the chunk would go out as if it had never been sent.
        mark => Some(Mark::read(mark).ok_or_else(|| playlist_add_rules::partial_error(0, &Stopped::Lost.error()))?),
    };
    let (id, base62) = playlist_id(playlist_uri).map_err(unsent)?;
    let session = with_session(|s| s.clone()).map_err(unsent)?;
    let handle = crate::engine::runtime_handle().map_err(unsent)?;
    let uris = uris.to_vec();

    handle.block_on(async move {
        let mut added = 0usize;
        for chunk in uris.chunks(playlist_add_rules::CHUNK) {
            // There is a progress to look at meanwhile, so a list that is late is waited for.
            let patience = MAYBE_ADDED + LATE_LIST;
            match append_chunk(&session, &id, &base62, chunk, mark.take(), patience, &AtomicBool::new(false)).await {
                Ok(()) => added += chunk.len(),
                Err(stopped) => return Err(playlist_add_rules::partial_error(added, &stopped.error())),
            }
        }
        Ok(added)
    })
}

/// One chunk of [`add_tracks`], sent once whatever comes back, and not at all if
/// it was sent before, to the list of `mark`, and is found in. `sent` is set just
/// before it goes.
async fn append_chunk(
    session: &Session,
    id: &SpotifyId,
    base62: &str,
    chunk: &[String],
    mark: Option<Mark>,
    patience: Duration,
    sent: &AtomicBool,
) -> Result<(), Stopped> {
    let expected: Vec<&str> = chunk.iter().map(String::as_str).collect();
    let landed = |place: usize, now: &SelectedListContent| {
        let (pos, items) = uris_of(now);
        playlist_add_rules::landed(place, &expected, list_length(now).ok(), pos, &items)
    };

    let head = fresh_head(session, id, base62, patience).await.map_err(Stopped::unsent)?;
    // Refused rather than defaulted: see `playlist_remove_rules::Reading::start`.
    let revision = match head.revision.clone() {
        Some(bytes) if !bytes.is_empty() => bytes,
        _ => return Err(Stopped::unsent("the playlist did not say which revision it is at".into())),
    };
    let head_len = list_length(&head).map_err(Stopped::unsent)?;

    if let Some(mark) = mark.filter(|mark| !mark.never_arrived(&revision)) {
        let there = match mark.place {
            Some(place) => {
                let window = (place, chunk.len());
                look_again(session, id, base62, &mark.revision, window, |now| landed(place, now)).await.map_err(Stopped::unsent)?
            }
            None => false,
        };
        superseded().changed(base62, &mark.revision, None);
        return if there { Ok(()) } else { Err(Stopped::Lost) };
    }

    let mut add = Add::new();
    for uri in chunk {
        let mut item = Item::new();
        item.set_uri(uri.clone());
        add.items.push(item);
    }
    add.set_add_last(true);
    let mut op = Op::new();
    op.set_kind(OpKind::ADD);
    op.add = MessageField::some(add);

    let (pos, items) = uris_of(&head);
    let place = playlist_add_rules::place(head_len, &expected, pos, &items);
    sent.store(true, Ordering::Relaxed);
    let (place_now, reason) = match send_change(session, base62, &revision, op).await {
        Ok(reply) if !reply.resulting_revisions.is_empty() || landed(head_len, &reply) => {
            superseded().changed(base62, &revision, None);
            return Ok(());
        }
        // Taken, by an answer that does not show the rows, as of a long list: any place will do.
        Ok(_) => (Some(head_len), "the playlist came back without the change in it".to_string()),
        Err(Unanswered::Refused(reason)) => return Err(Stopped::Out(format!("refused: {reason}"))),
        Err(Unanswered::Lost(reason)) => (place, reason),
    };
    let there = match place_now {
        Some(place) => {
            let window = (place, chunk.len());
            look_again(session, id, base62, &revision, window, |now| landed(place, now)).await.unwrap_or(false)
        }
        None => false,
    };
    superseded().changed(base62, &revision, if there { None } else { Some(Instant::now() + MAYBE_ADDED) });
    if there { Ok(()) } else { Err(Stopped::Doubt(Mark { place, revision }, reason)) }
}

/// The revisions this phone has changed: see [`playlist_revision_rules`]. For
/// as long as the app runs, whatever the connection does meanwhile.
static SUPERSEDED: Mutex<Superseded> = Mutex::new(Superseded::new());

fn superseded() -> MutexGuard<'static, Superseded> {
    SUPERSEDED.lock().unwrap_or_else(|poisoned| poisoned.into_inner())
}

/// How long a list stays under suspicion after a removal nobody answered for:
/// read as it was, it may be from before, and its positions then are wrong.
const MAYBE_REMOVED: Duration = Duration::from_secs(120);
/// The same after an append, where there is no position to get wrong: only as
/// long as the server may still be at work on it.
const MAYBE_ADDED: Duration = Duration::from_secs(30);

/// How long to wait for Spotify to give the playlist as it is, and the first of
/// the waits between two askings, each twice the one before.
const LATE_LIST: Duration = Duration::from_secs(6);
const ASK_AGAIN: Duration = Duration::from_millis(800);
/// How long the reading of a whole playlist may take, however many windows it is.
const WHOLE_LIST: Duration = Duration::from_secs(60);

/// The playlist as it is now. For a moment after a change it can still come as
/// it was before, with nothing to tell by but its revision: it is asked for
/// again then, and not used at all if it stays that way.
async fn fresh_head(
    session: &Session,
    id: &SpotifyId,
    base62: &str,
    patience: Duration,
) -> EngineResult<SelectedListContent> {
    let give_up = Instant::now() + patience;
    let mut wait = ASK_AGAIN;
    loop {
        let head = read_list(session, id, base62, None).await?;
        let old = head.revision.as_deref().is_some_and(|revision| superseded().is_old(base62, revision, Instant::now()));
        if !old {
            return Ok(head);
        }
        if Instant::now() >= give_up {
            return Err("Spotify still gives the playlist as it was before the last change".into());
        }
        tokio::time::sleep(wait).await;
        wait *= 2;
    }
}

/// Whether the rows of `window`, read after a change from `revision` that was not
/// proved, are the `proof`. Read more than once only while the list may be that of
/// before, with the server late to give the new one; an error when it stays so, or
/// cannot be read: nothing was seen then, one way or the other.
async fn look_again(
    session: &Session,
    id: &SpotifyId,
    base62: &str,
    revision: &[u8],
    window: (usize, usize),
    proof: impl Fn(&SelectedListContent) -> bool,
) -> EngineResult<bool> {
    for wait in [Duration::ZERO, ASK_AGAIN, ASK_AGAIN * 3] {
        tokio::time::sleep(wait).await;
        let now = read_list(session, id, base62, Some(window)).await?;
        if proof(&now) {
            return Ok(true);
        }
        if now.revision.as_deref().is_some_and(|other| other != revision) {
            return Ok(false);
        }
    }
    Err("Spotify still gives the playlist as it was before the change".into())
}

/// A change with no list to show for it.
enum Unanswered {
    /// Spotify said no, and did nothing.
    Refused(String),
    /// Anything else, a server error too: it may have been done.
    Lost(String),
}

/// Posts one operation on the list as it was at `revision`, and reads the
/// answer: the list as it now stands.
///
/// Sent once, never the client's own ten tries: see "Exactly one attempt". The
/// default re-sends the same append on a 5xx, each time with a fresh salt, and
/// every one of those that lands is another copy of the song.
async fn send_change(
    session: &Session,
    base62: &str,
    revision: &[u8],
    op: Op,
) -> Result<SelectedListContent, Unanswered> {
    let mut delta = Delta::new();
    delta.ops.push(op);
    let mut changes = ListChanges::new();
    changes.set_base_revision(revision.to_vec());
    changes.deltas.push(delta);
    changes.set_want_resulting_revisions(true);

    let endpoint = format!("/playlist/v2/playlist/{base62}/changes");
    let bytes = crate::engine::within(
        crate::engine::CALL_TIMEOUT,
        "the playlist change",
        session.spclient().request_with_protobuf_and_options(
            &Method::POST,
            &endpoint,
            None,
            &changes,
            &RequestOptions::once(),
        ),
    )
    .await
    .map_err(Unanswered::Lost)?
    .map_err(|e| {
        let refused = matches!(e.error.downcast_ref::<HttpClientError>(),
            Some(HttpClientError::StatusCode(code)) if playlist_add_rules::refused(code.as_u16()));
        let reason = format!("playlist change not accepted: {e}");
        if refused { Unanswered::Refused(reason) } else { Unanswered::Lost(reason) }
    })?;
    SelectedListContent::parse_from_bytes(&bytes)
        .map_err(|e| Unanswered::Lost(format!("the answer to the change was not readable: {e}")))
}

/// The playlist, whole (`window` None) or the rows `from..from + length`.
async fn read_list(
    session: &Session,
    id: &SpotifyId,
    base62: &str,
    window: Option<(usize, usize)>,
) -> EngineResult<SelectedListContent> {
    let bytes = match window {
        None => crate::engine::within(crate::engine::CALL_TIMEOUT, "the playlist read", session.spclient().get_playlist(id))
            .await?
            .map_err(|e| format!("playlist read failed: {e}"))?,
        Some((from, length)) => {
            let endpoint = format!("/playlist/v2/playlist/{base62}?decorate=revision,length&from={from}&length={length}");
            crate::engine::within(
                crate::engine::CALL_TIMEOUT,
                "the playlist read",
                session.spclient().request(&Method::GET, &endpoint, None, None),
            )
            .await?
            .map_err(|e| format!("playlist read failed: {e}"))?
        }
    };
    SelectedListContent::parse_from_bytes(&bytes).map_err(|e| format!("playlist was not a SelectedListContent: {e}"))
}

/// How many rows the list has: its own count, or the rows of a whole list.
fn list_length(list: &SelectedListContent) -> EngineResult<usize> {
    if let Some(length) = list.length {
        return Ok(length.max(0) as usize);
    }
    match list.contents.as_ref() {
        Some(contents) if contents.pos() == 0 && !contents.truncated() => Ok(contents.items.len()),
        _ => Err("the playlist did not say how long it is".into()),
    }
}

/// The rows `list` shows, by address, and where they start; none when it shows none.
fn uris_of(list: &SelectedListContent) -> (usize, Vec<&str>) {
    list.contents.as_ref().map_or((0, Vec::new()), |contents| {
        (contents.pos().max(0) as usize, contents.items.iter().map(|item| item.uri()).collect())
    })
}

/// Removes the `chosen` copy of a track, as the page knows it, and answers the
/// songs of the list it was found in ([`playlist_remove_rules::songs`]).
///
/// Never by the page's position. The page leaves rows out and can be older than
/// the list, so its positions belong to another list: this one used to send
/// them with the revision just read, as if they were of it, and the song in
/// that row went instead ([`playlist_remove_rules`]). The list is read whole,
/// the copy is found in it, and position, song and revision are all of that
/// reading. When the copy is not found nothing is sent, and the error starts
/// with `missing:` or `changed:`; with `unsent:` when the list could not be read,
/// or not as it is now ([`fresh_head`]). `refused:` is Spotify's own no. Any other
/// error may be of a removal that went.
pub fn remove_track(playlist_uri: &str, chosen: &playlist_remove_rules::Chosen) -> EngineResult<String> {
    let unsent = |e: String| format!("unsent: {e}");
    if !chosen.uri.starts_with("spotify:track:") {
        return Err(unsent(format!("not a track: {}", chosen.uri)));
    }
    let (id, base62) = playlist_id(playlist_uri).map_err(unsent)?;
    let session = with_session(|s| s.clone()).map_err(unsent)?;
    let handle = crate::engine::runtime_handle().map_err(unsent)?;
    handle.block_on(remove_copy(&session, &id, &base62, chosen))
}

/// [`remove_track`], once everything it needs is there.
async fn remove_copy(
    session: &Session,
    id: &SpotifyId,
    base62: &str,
    chosen: &playlist_remove_rules::Chosen<'_>,
) -> EngineResult<String> {
    let list = crate::engine::within(WHOLE_LIST, "the playlist read", read_rows(session, id, base62))
        .await
        .map_err(|e| format!("unsent: {e}"))??;
    let at = playlist_remove_rules::find(&list.rows, chosen).map_err(|refusal| refusal.error())?;
    let index = i32::try_from(at).map_err(|_| "unsent: the playlist is too long".to_string())?;

    let mut item = Item::new();
    item.set_uri(chosen.uri.to_string());
    let mut rem = Rem::new();
    rem.set_from_index(index);
    rem.set_length(1);
    // The song beside its position: the server can still refuse a row that is not it.
    rem.items.push(item);
    let mut op = Op::new();
    op.set_kind(OpKind::REM);
    op.rem = MessageField::some(rem);

    let went = |now: &SelectedListContent| {
        let (pos, _, rows) = rows_of(now).unwrap_or_default();
        playlist_remove_rules::removed(&list.rows, at, list_length(now).ok(), pos.max(0) as usize, &rows)
    };
    let reason = match send_change(session, base62, &list.revision, op).await {
        Ok(reply) if !reply.resulting_revisions.is_empty() || went(&reply) => {
            superseded().changed(base62, &list.revision, None);
            return Ok(playlist_remove_rules::songs(&list.rows));
        }
        Ok(_) => "the playlist came back without the change in it".to_string(),
        Err(Unanswered::Refused(reason)) => return Err(format!("refused: {reason}")),
        Err(Unanswered::Lost(reason)) => reason,
    };
    // Lost, or not a proof: the row and its neighbours are looked at.
    let gone = look_again(session, id, base62, &list.revision, (at.saturating_sub(1), 3), went).await.unwrap_or(false);
    superseded().changed(base62, &list.revision, if gone { None } else { Some(Instant::now() + MAYBE_REMOVED) });
    if gone { Ok(playlist_remove_rules::songs(&list.rows)) } else { Err(reason) }
}

/// The playlist row by row to its end, whatever windows a long one comes in.
async fn read_rows(session: &Session, id: &SpotifyId, base62: &str) -> EngineResult<playlist_remove_rules::Reading> {
    let unsent = |e: String| format!("unsent: {e}");
    let head = fresh_head(session, id, base62, LATE_LIST).await.map_err(unsent)?;
    let mut reading = playlist_remove_rules::Reading::start(page_of(head))?;
    while let Some(from) = reading.next() {
        let window = read_list(session, id, base62, Some((from, ROWS_PAGE))).await.map_err(unsent)?;
        reading.take(page_of(window))?;
    }
    if reading.unnamed {
        let now = read_list(session, id, base62, None).await.map_err(unsent)?;
        reading.still(now.revision.as_deref())?;
    }
    Ok(reading)
}

/// Rows asked for at a time of a playlist that did not come whole, as many as
/// the rootlist gives (`ROOTLIST_PAGE`): the same service answers both.
const ROWS_PAGE: usize = 250;

fn page_of(list: SelectedListContent) -> playlist_remove_rules::Page {
    playlist_remove_rules::Page { contents: rows_of(&list), length: list.length, revision: list.revision }
}

/// Where the rows of `list` start, whether some were left out after them, and the rows.
fn rows_of(list: &SelectedListContent) -> Option<(i32, bool, Vec<playlist_remove_rules::Row>)> {
    let contents = list.contents.as_ref()?;
    let rows = contents.items.iter().map(|item| playlist_remove_rules::Row {
        uri: item.uri().to_string(),
        added: item.attributes.as_ref().map_or(0, |attributes| attributes.timestamp()),
    });
    Some((contents.pos(), contents.truncated(), rows.collect()))
}

/// Puts a playlist in the account's library, or takes it out.
///
/// The way Spotify's own clients do it: a change to the rootlist, the list of
/// lists. Neither other road works for everyone. The gateway's `addToLibrary`
/// takes records, artists and songs but refuses a playlist (the web player
/// never sends it one), and since March 2026 the Web API's
/// `PUT/DELETE /playlists/{id}/followers` is gone for the applications
/// listeners register. Square `314ec10a`.
///
/// Added at the top, as a client adds one, and removed by URI rather than by
/// position, so neither needs the list's current revision. Sent once, for the
/// same reason as [`send_change`]: the default re-sends on a 5xx, and an add that
/// lands twice is the playlist twice in the library.
///
/// Read first, and nothing is sent when the playlist is already where it is
/// meant to be: adding is not idempotent on Spotify's side, and a plus that
/// showed the wrong state put a second copy in the library on every tap. A
/// rootlist that cannot be read is an error rather than a blind write.
pub fn set_in_rootlist(playlist_uri: &str, keep: bool) -> EngineResult<()> {
    change_rootlist(playlist_uri, keep, None)
}

/// Puts a playlist just made into the account's library, public or not: the
/// second step of [`create_playlist`], as Spotify's own clients make one. The
/// same read-first rule as [`set_in_rootlist`], so a retry never adds it twice.
pub fn keep_new_playlist(playlist_uri: &str, public: bool) -> EngineResult<()> {
    change_rootlist(playlist_uri, true, Some(public))
}

fn change_rootlist(playlist_uri: &str, keep: bool, public: Option<bool>) -> EngineResult<()> {
    if !playlist_uri.starts_with("spotify:playlist:") {
        return Err(format!("not a playlist: {playlist_uri}"));
    }
    let session = with_session(|s| s.clone())?;

    let mut item = Item::new();
    item.set_uri(playlist_uri.to_string());
    let mut op = Op::new();
    if keep {
        let now = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|since| since.as_millis() as i64)
            .unwrap_or_default();
        let mut attributes = ItemAttributes::new();
        attributes.set_timestamp(now);
        if let Some(public) = public {
            attributes.set_public(public);
        }
        item.attributes = MessageField::some(attributes);
        let mut add = Add::new();
        add.set_add_first(true);
        add.items.push(item);
        op.set_kind(OpKind::ADD);
        op.add = MessageField::some(add);
    } else {
        let mut rem = Rem::new();
        rem.set_items_as_key(true);
        rem.items.push(item);
        op.set_kind(OpKind::REM);
        op.rem = MessageField::some(rem);
    }
    let mut delta = Delta::new();
    delta.ops.push(op);
    let mut changes = ListChanges::new();
    changes.deltas.push(delta);

    let handle = crate::engine::runtime_handle()?;
    let wanted = playlist_uri.to_string();
    handle.block_on(crate::engine::within(crate::engine::CALL_TIMEOUT, "the library change", async move {
        let user = session.username();
        if user.is_empty() {
            return Err("no account to change the library of".into());
        }
        let present = rootlist_holds(&session, &wanted).await?;
        if !crate::rootlist_rules::change_needed(keep, present) {
            log::info!("rootlist: playlist already {}", if keep { "there" } else { "gone" });
            return Ok(());
        }
        let endpoint = format!("/playlist/v2/user/{user}/rootlist/changes");
        session
            .spclient()
            .request_with_protobuf_and_options(
                &Method::POST,
                &endpoint,
                None,
                &changes,
                &RequestOptions::once(),
            )
            .await
            .map_err(|e| format!("rootlist change refused: {e}"))?;
        log::info!("rootlist: playlist {}", if keep { "added" } else { "removed" });
        Ok(())
    }))?
}

/// Makes a new playlist with the playlist service, as Spotify's own clients
/// do, and answers its URI. Only the playlist itself: it is put into the
/// library by [`keep_new_playlist`] and named by [`set_playlist_name`], each
/// of which can be retried on the URI without making another one.
///
/// Sent once: a re-send after a 5xx that had in fact gone through would be a
/// second playlist. An error that happens before the request leaves starts
/// with `unsent:`, and only that one lets the caller try another road; any
/// other error may mean the playlist exists.
pub fn create_playlist(name: &str) -> EngineResult<String> {
    use librespot_protocol::playlist4_external::{CreateListReply, ListAttributes, ListUpdateRequest};

    let name = name.trim().to_string();
    if name.is_empty() {
        return Err("unsent: a playlist needs a name".into());
    }
    let session = with_session(|s| s.clone()).map_err(|e| format!("unsent: {e}"))?;
    let handle = crate::engine::runtime_handle().map_err(|e| format!("unsent: {e}"))?;

    let mut attributes = ListAttributes::new();
    attributes.set_name(name);
    let mut request = ListUpdateRequest::new();
    request.attributes = MessageField::some(attributes);

    handle.block_on(crate::engine::within(crate::engine::CALL_TIMEOUT, "the new playlist", async move {
        let reply = session
            .spclient()
            .request_with_protobuf_and_options(
                &Method::POST,
                "/playlist/v2/playlist",
                None,
                &request,
                &RequestOptions::once(),
            )
            .await
            .map_err(|e| format!("playlist not created: {e}"))?;
        let created = CreateListReply::parse_from_bytes(&reply)
            .map_err(|e| format!("the new playlist's answer was unreadable: {e}"))?;
        let uri = created.uri().to_string();
        if !uri.starts_with("spotify:playlist:") {
            return Err(format!("the playlist service answered {uri}"));
        }
        log::info!("playlist created");
        Ok(uri)
    }))?
}

/// Renames a playlist through the playlist service, as Spotify's own clients
/// do; the description is left as it is. Setting a name is the same change
/// however often it is sent, so the default retries are kept.
pub fn set_playlist_name(playlist_uri: &str, name: &str) -> EngineResult<()> {
    use librespot_protocol::playlist4_external::{ListAttributes, ListAttributesPartialState, UpdateListAttributes};

    let SpotifyUri::Playlist { id, .. } =
        SpotifyUri::from_uri(playlist_uri).map_err(|e| format!("bad playlist uri: {e}"))?
    else {
        return Err(format!("not a playlist: {playlist_uri}"));
    };
    let base62 = id.to_base62().map_err(|e| format!("bad playlist id: {e}"))?;
    let name = name.trim().to_string();
    if name.is_empty() {
        return Err("a playlist needs a name".into());
    }
    let session = with_session(|s| s.clone())?;

    let mut values = ListAttributes::new();
    values.set_name(name);
    let mut state = ListAttributesPartialState::new();
    state.values = MessageField::some(values);
    let mut update = UpdateListAttributes::new();
    update.new_attributes = MessageField::some(state);
    let mut op = Op::new();
    op.set_kind(OpKind::UPDATE_LIST_ATTRIBUTES);
    op.update_list_attributes = MessageField::some(update);
    let mut delta = Delta::new();
    delta.ops.push(op);
    let mut changes = ListChanges::new();
    changes.deltas.push(delta);

    let handle = crate::engine::runtime_handle()?;
    handle.block_on(crate::engine::within(crate::engine::CALL_TIMEOUT, "the playlist's name", async move {
        session
            .spclient()
            .request_with_protobuf(&Method::POST, &format!("/playlist/v2/playlist/{base62}/changes"), None, &changes)
            .await
            .map_err(|e| format!("playlist name refused: {e}"))?;
        Ok(())
    }))?
}

/// Whether the account's rootlist holds `uri`, read a page at a time to its end.
async fn rootlist_holds(session: &Session, uri: &str) -> EngineResult<bool> {
    let mut from = 0usize;
    loop {
        let bytes = session
            .spclient()
            .get_rootlist(from, Some(ROOTLIST_PAGE))
            .await
            .map_err(|e| format!("rootlist read failed: {e}"))?;
        let list = SelectedListContent::parse_from_bytes(&bytes)
            .map_err(|e| format!("rootlist was not a SelectedListContent: {e}"))?;
        let contents = list.contents.as_ref();
        if contents.is_some_and(|contents| crate::rootlist_rules::page_holds(contents.items.iter().map(|item| item.uri()), uri)) {
            return Ok(true);
        }
        // "Not there" only of a list that was seen to its end.
        let page = contents.map(|contents| (contents.pos(), contents.items.len(), contents.truncated()));
        match crate::recovery_policy::after_page(from, list.length, page)? {
            Some(next) => from = next,
            None => return Ok(false),
        }
    }
}

/// Raw rootlist entries per page, as `catalog::rootlist` reads them.
const ROOTLIST_PAGE: usize = 250;
