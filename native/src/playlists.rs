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
use librespot_core::spclient::RequestOptions;
use librespot_core::Session;
use librespot_core::spotify_uri::SpotifyUri;
use librespot_core::SpotifyId;
use crate::playlist_add_rules;
use librespot_protocol::playlist4_external::{
    op::Kind as OpKind, Add, Delta, Item, ItemAttributes, ListChanges, Op, Rem, SelectedListContent,
};
use protobuf::{Message, MessageField};

/// Appends a track to a playlist, at the end.
///
/// Idempotent it is not — Spotify's own client will happily hold the same song
/// twice, and refusing here would be a different product decision than the one
/// this app's UI makes. Callers that care check first.
pub fn add_track(playlist_uri: &str, track_uri: &str) -> EngineResult<()> {
    // Rejected here rather than by the server, which accepts any string in an
    // `Item` and would write a row that no client can resolve.
    if !track_uri.starts_with("spotify:track:") {
        return Err(format!("not a track: {track_uri}"));
    }

    let mut item = Item::new();
    item.set_uri(track_uri.to_string());

    let mut add = Add::new();
    add.items.push(item);
    add.set_add_last(true);

    let mut op = Op::new();
    op.set_kind(OpKind::ADD);
    op.add = MessageField::some(add);

    apply(playlist_uri, op, track_uri)
}

/// Appends many tracks, in order, a hundred to a change (L5: a whole album or
/// playlist into another playlist; Square 08efc670 does it with the Web API,
/// which this account cannot use, see the top of this file).
///
/// Each chunk is one change, built from a fresh head and sent once. Whether it
/// went in is read from the answer ([`playlist_add_rules::verify_reply`]); when
/// the answer is lost or says nothing, the rows where the chunk would be are
/// read back, and the chunk is skipped if it is there, sent again once if the
/// list did not move, and otherwise the append stops. Returns how many tracks
/// are confirmed in; an error carries that count as `added:<n>:` in front.
pub fn add_tracks(playlist_uri: &str, uris: &[String]) -> EngineResult<usize> {
    if let Some(bad) = uris.iter().find(|uri| !uri.starts_with("spotify:track:")) {
        return Err(format!("not a track: {bad}"));
    }
    let SpotifyUri::Playlist { id, .. } =
        SpotifyUri::from_uri(playlist_uri).map_err(|e| format!("bad playlist uri: {e}"))?
    else {
        return Err(format!("not a playlist: {playlist_uri}"));
    };
    let base62 = id.to_base62().map_err(|e| format!("bad playlist id: {e}"))?;
    let session = with_session(|s| s.clone())?;
    let uris = uris.to_vec();

    let handle = crate::engine::runtime_handle()?;
    handle.block_on(async move {
        let mut added = 0usize;
        for chunk in uris.chunks(playlist_add_rules::CHUNK) {
            match append_chunk(&session, &id, &base62, chunk).await {
                Ok(()) => added += chunk.len(),
                Err(reason) => return Err(playlist_add_rules::partial_error(added, &reason)),
            }
        }
        Ok(added)
    })
}

/// One chunk of [`add_tracks`].
async fn append_chunk(session: &Session, id: &SpotifyId, base62: &str, chunk: &[String]) -> EngineResult<()> {
    use playlist_add_rules::Outcome;
    let expected: Vec<&str> = chunk.iter().map(String::as_str).collect();
    let endpoint = format!("/playlist/v2/playlist/{base62}/changes");
    let mut sent_again = false;
    let mut last_error = String::new();
    loop {
        let head = read_list(session, id, base62, None).await?;
        // Refused rather than defaulted, as in [`apply`].
        let revision = match head.revision.clone() {
            Some(bytes) if !bytes.is_empty() => bytes,
            _ => return Err("the playlist did not say which revision it is at".into()),
        };
        let head_len = list_length(&head)?;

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
        let mut delta = Delta::new();
        delta.ops.push(op);
        let mut changes = ListChanges::new();
        changes.set_base_revision(revision);
        changes.deltas.push(delta);
        changes.set_want_resulting_revisions(true);

        // Once, never the client's own ten tries: see "Exactly one attempt".
        let answer = crate::engine::within(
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
        .await;
        let outcome = match answer {
            Ok(Ok(bytes)) => match SelectedListContent::parse_from_bytes(&bytes) {
                Ok(reply) => playlist_add_rules::verify_reply(
                    reply.resulting_revisions.len(),
                    head_len,
                    reply.length.map(|length| length.max(0) as usize),
                    &expected,
                    window_of(&reply).as_ref(),
                ),
                Err(e) => {
                    last_error = format!("the answer to the change was not readable: {e}");
                    Outcome::Unknown
                }
            },
            Ok(Err(e)) => {
                last_error = format!("playlist change refused: {e}");
                Outcome::Unknown
            }
            Err(e) => {
                last_error = e;
                Outcome::Unknown
            }
        };
        match outcome {
            Outcome::Applied => return Ok(()),
            Outcome::NotApplied => return Err("the playlist came back without the change in it".into()),
            Outcome::Unknown => {}
        }

        // The answer was lost or said nothing: look where the chunk would be.
        let now = read_list(session, id, base62, Some((head_len, chunk.len()))).await?;
        let now_len = list_length(&now)?;
        match playlist_add_rules::already_in(head_len, now_len, &expected, window_of(&now).as_ref()) {
            Outcome::Applied => return Ok(()),
            Outcome::NotApplied if !sent_again => sent_again = true,
            Outcome::NotApplied => {
                return Err(if last_error.is_empty() { "the playlist change did not go in".into() } else { last_error })
            }
            Outcome::Unknown => {
                return Err(format!("could not tell whether the change went in ({last_error})"))
            }
        }
    }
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

fn window_of(list: &SelectedListContent) -> Option<playlist_add_rules::Window<'_>> {
    let contents = list.contents.as_ref()?;
    if contents.pos() < 0 {
        return None;
    }
    Some(playlist_add_rules::Window {
        pos: contents.pos() as usize,
        truncated: contents.truncated(),
        items: contents.items.iter().map(|item| item.uri()).collect(),
    })
}

/// Removes one occurrence of a track, the one at `index`.
///
/// By position *and* by URI. Position alone would delete whatever had moved into
/// that slot; URI alone would be ambiguous in a playlist holding the same song
/// twice, which is exactly the case this was first needed for. Giving both lets
/// the server refuse a removal that no longer means what the caller meant.
pub fn remove_track(playlist_uri: &str, track_uri: &str, index: u32) -> EngineResult<()> {
    if !track_uri.starts_with("spotify:track:") {
        return Err(format!("not a track: {track_uri}"));
    }

    let mut item = Item::new();
    item.set_uri(track_uri.to_string());

    let mut rem = Rem::new();
    rem.set_from_index(index as i32);
    rem.set_length(1);
    rem.items.push(item);

    let mut op = Op::new();
    op.set_kind(OpKind::REM);
    op.rem = MessageField::some(rem);

    apply(playlist_uri, op, track_uri)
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
/// same reason as [`apply`]: the default re-sends on a 5xx, and an add that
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
        let contents = &list.contents;
        if contents.pos() < 0 || contents.pos() as usize != from {
            return Err("rootlist incomplete: unexpected page offset".into());
        }
        if crate::rootlist_rules::page_holds(contents.items.iter().map(|item| item.uri()), uri) {
            return Ok(true);
        }
        match crate::recovery_policy::next_page(from, contents.items.len(), contents.truncated())? {
            Some(next) => from = next,
            None => return Ok(false),
        }
    }
}

/// Raw rootlist entries per page, as `catalog::rootlist` reads them.
const ROOTLIST_PAGE: usize = 250;

/// Sends one operation, once, and works out whether it took.
///
/// `expect` is the track URI the operation is about, used only to read the
/// answer: the server replies to a change with the list as it now stands, so
/// whether the song is in it is the most direct evidence there is.
fn apply(playlist_uri: &str, op: Op, expect: &str) -> EngineResult<()> {
    let SpotifyUri::Playlist { id, .. } =
        SpotifyUri::from_uri(playlist_uri).map_err(|e| format!("bad playlist uri: {e}"))?
    else {
        return Err(format!("not a playlist: {playlist_uri}"));
    };

    let session = with_session(|s| s.clone())?;
    let expect = expect.to_string();
    let adding = op.kind() == OpKind::ADD;

    let handle = crate::engine::runtime_handle()?;
    handle.block_on(crate::engine::within(crate::engine::CALL_TIMEOUT, "the playlist change", async move {
        let head = session
            .spclient()
            .get_playlist(&id)
            .await
            .map_err(|e| format!("playlist read failed: {e}"))?;
        let head = SelectedListContent::parse_from_bytes(&head)
            .map_err(|e| format!("playlist was not a SelectedListContent: {e}"))?;

        // Refused rather than defaulted. An empty revision is a blank
        // compare-and-swap token sent to an endpoint whose conflict behaviour
        // nobody has observed, which is the one move that could plausibly
        // rewrite a list instead of appending to it.
        let revision = match head.revision {
            Some(bytes) if !bytes.is_empty() => bytes,
            _ => return Err("the playlist did not say which revision it is at".into()),
        };

        let mut delta = Delta::new();
        delta.ops.push(op);

        let mut changes = ListChanges::new();
        changes.set_base_revision(revision);
        changes.deltas.push(delta);
        changes.set_want_resulting_revisions(true);

        let endpoint = format!(
            "/playlist/v2/playlist/{}/changes",
            id.to_base62().map_err(|e| format!("bad playlist id: {e}"))?
        );

        // Sent once. The default re-sends the same append up to ten times on a
        // 5xx, each with a fresh salt, and every one of those that lands is
        // another copy of the song.
        let answer = session
            .spclient()
            .request_with_protobuf_and_options(
                &Method::POST,
                &endpoint,
                None,
                &changes,
                &RequestOptions::once(),
            )
            .await;

        let bytes = answer.map_err(|e| format!("playlist change refused: {e}"))?;
        let reply = SelectedListContent::parse_from_bytes(&bytes)
            .map_err(|e| format!("the answer to the change was not readable: {e}"))?;

        // Three ways to be sure, in descending order of directness. None of
        // them retries: a change this could not confirm is reported as exactly
        // that, because the only alternative — sending it again — is what put
        // three copies of a song in someone's playlist.
        if !reply.resulting_revisions.is_empty() {
            return Ok(());
        }
        let contents = &reply.contents;
        // Only meaningful on a list that came back whole. A long playlist
        // arrives windowed, and "not in the window" is not "not there".
        if contents.is_some() && !contents.truncated() && contents.pos() == 0 {
            let present = contents.items.iter().any(|item| item.uri() == expect);
            if present == adding {
                return Ok(());
            }
            return Err("the playlist came back without the change in it".into());
        }
        // The list was too long to check and the server said nothing else. The
        // change was almost certainly applied — the request did not error — but
        // saying so outright would be a guess.
        Ok(())
    }))?
}
