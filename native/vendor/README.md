# Vendored dependencies

## librespot-core

Copy of [`librespot-core` 0.8.0](https://github.com/librespot-org/librespot)
(MIT, licence retained), wired in through `[patch.crates-io]` in
`native/Cargo.toml` so that `librespot-playback` and `librespot-metadata`
resolve to this copy as well.

### The patches

#### 1. `src/mercury` — POST with header fields

Spotify builds the account's listening history from events posted to
`hm://event-service/v1/events`, and that request is a POST carrying
`Accept-Language` and `X-ClientTimeStamp` as Mercury header fields. Upstream's
Mercury client has neither: no POST method, and `MercuryRequest` has nowhere to
put a header field. Both were added — a `MercuryMethod::Post`, a `user_fields`
list on the request, and a `post()` on the manager.

The alternative was building the packet by hand and calling `send_packet`
directly, which works but throws the reply away: the sequence number would not
be in Mercury's pending table, so there is no way to see whether Spotify
accepted the event. On a format this app reverse-engineered, that answer is
worth the patch.

#### 2. `src/config.rs` — the advertised OS

One line:

```rust
-pub const OS: &str = std::env::consts::OS;
+pub const OS: &str = "linux";
```

#### Why

`OS` decides three things at once: the default client id, the `platform` field
librespot sends to Spotify, and the HTTP user agent. On Android the real value
makes librespot present itself as the Spotify Android app, while this client
authenticates with the desktop "keymaster" client id — the one whose OAuth flow
accepts a loopback redirect, and therefore the only one usable here.

Spotify checks that the client id and the advertised platform agree. They do not,
so the access point handshake succeeds and then every client-token and login5
request is refused with a generic `BAD_REQUEST`:

```
rootlist failed: Invalid state { Login request was denied: BAD_REQUEST }
```

The comment above `OS` upstream warns about exactly this: mocking a platform
requires the rest of the identity to match it. Pinning `"linux"` presents a
consistent desktop identity, which is what the desktop client id expects.

The same fix exists in the librespot fork behind
[Outify](https://github.com/iTomKo/Outify) — commit *"Fixed login5 errors by
mocking linux"* — which is how it was found.

#### 3. `src/spclient.rs` and `src/config.rs` — the language to answer in

Spotify localises the artwork of its generated playlists: the cover of "Your
All-Time Top Songs" is served from a URL ending in the language, and the
Italian one is a different picture from the English one. librespot sends no
`Accept-Language` at all, so everything came back English regardless of what
the app was set to.

A `language` field was added to `SessionConfig` (default `"en"`, so behaviour
for anyone not setting it is unchanged), and the spclient request builder now
sends it as `Accept-Language`. The app fills it from the device locale.

Not everything follows it: the charts, daylist, blend and seed-mix covers are
picked by the server from the account's own language and stay English.

#### 4. `src/session.rs` — a non-premium account is not a reason to exit

Upstream refuses to run on a free account, and does it by calling
`std::process::exit(1)` from inside `check_catalogue`, with a TODO of its own
saying it should log out instead:

```rust
-                // TODO: logout instead of exiting
-                exit(1);
```

That ends a command-line daemon tidily. Inside an Android app it takes the whole
process down: the service dies mid-login, Android restarts it, the same account
authenticates again, and the loop repeats with a growing backoff and no message
anywhere. From the outside the app simply vanishes.

The check now only logs, and `engine::start` reads the `type` attribute itself
and returns `premium account required`, which the service turns into a message
and a return to the login screen. The refusal is unchanged; what changed is that
it is an error the caller can handle rather than a process exit.

#### 5. `src/spclient.rs` — sending once, and pausing between retries

`RequestOptions::once()` caps one request at a single attempt. The client's
strategy (`TryTimes(10)` by default) is shared by every request in the session,
so the only way to send a non-idempotent request once used to be flipping it
for everybody and back — a window in which concurrent requests lost their
retries, never restored if the call was cancelled. Skips, adds to the queue and
playlist changes now go once: a second attempt after a 5xx the server had in
fact acted on is a second skip or a second copy of the song.

Retries that remain (a 5xx or a timeout) now wait 200 ms per attempt so far
before going again, instead of re-sending at once into a server that has just
said it is struggling.

#### 6. `src/cache.rs` — credentials are replaced, never emptied

From Square (`91a446eb`). Upstream writes the credentials file with
`File::create`, which empties it before the new contents are written. A process
killed between the two, which installing an update does, leaves an empty file,
and with it a device (phone or watch) that cannot log in and says only that it
is offline. The new contents are written to a file beside it and renamed over
it, so the old one stays whole until the new one is. The app and the watch also
stop taking an empty or unreadable file for a credential.

#### 7. `src/audio_key.rs` — a reply of the wrong size is refused

From Square (`999ba7b7`). Upstream copies the key with `copy_from_slice` and
reads the error code by index, both of which panic on a short packet, and the
panic is on the task that reads every packet of the session: one malformed
answer took the whole connection down. A reply too short for its sequence
number is now an unexpected packet, and a key of the wrong length is answered
as a refused key. (The retry and the session-wide hold after a refusal in the
same file are Fluidify's own, older patches; see `request`.)

#### 8. `src/audio_key.rs` — keys are remembered for the session

From Square (`4f579578`). Every file needs a decryption key, and the account is
allowed only so many requests in a stretch. The keys already answered for are
now kept in the component, the last sixty-four of them, so a track heard
earlier in the session costs no request at all: going back and forth between
two songs asks once for each. The memory is per session and never written to
disk. It holds keys, so it goes when the session does.

#### 9. `src/audio_key.rs` — a refusal is reported

From Square (`a9d42238`, `e71a746c`, `15f53cb6`). A refusal is reported through
`on_playback_refusal`, so the app can say why a song is not starting instead of
leaving it at the start with no time on it. Only refusals that land within
ninety seconds of the player asking for a key (`note_playback_request`, called
from `librespot-playback`'s loader for the track to play now, not for a
preload) are reported, once for a run of them, and only refusals Spotify sent:
a timeout is retried and held off like a refusal but not reported, since on a
weak signal it said the account was refused. The next key that comes back is
reported as the end of the run. Downloads refused
while nothing is playing say nothing. When no key at all has come back since
the app started and the refusals have gone on for seventy seconds, the refusal
is reported as the account's instead: Spotify refuses every key to some
accounts (librespot#1649), and for those waiting a few minutes is the wrong
advice. `native/src/engine.rs` hands the report to the app as a `key_refused`
event (0 over, 1 refused, 2 the account's).

#### 10. `src/spclient.rs` — a song that is not there is an answer

Fluidify (C-7, 22/12). `get_metadata` threw the status of the item away, so a
song taken out of the catalogue came back as an entry that was expected and
missing, which is what a bad network gives, and was asked for again and again.
A 404 in the item's own header is now `SpClientError::NotFound`, and
`librespot-playback/src/load_failure.rs` counts it among the refusals. What
Spotify really answers for such a song has not been seen live.

### Maintenance

Re-apply this patch when bumping `librespot-core`. If the whole file is replaced,
the marker to look for is `LOCAL PATCH` in `src/config.rs`.

## librespot-playback

Copy of [`librespot-playback` 0.8.0](https://github.com/librespot-org/librespot)
(MIT, licence retained), wired in the same way.

### The patch: crossfade

Upstream plays one track at a time, start to finish, and the next one begins
where the last one stopped. Overlapping them cannot be done from outside the
crate: the player owns the decoder and the sink, and nothing it exposes lets a
caller reach the samples of two tracks at once.

`PlayerConfig` gains `crossfade_duration_ms`, zero by default, which leaves
upstream behaviour exactly as it was.

When it is set, the player announces `EndOfTrack` a fade's length before the
track really ends. Whoever owns the queue answers with a load, as it always
does, and that load is what starts the fade: instead of dropping the decoder of
the track being replaced, `start_playback` hands it to `fade_out`, where it is
read for the length of the fade and then dropped. Nothing in the player decides
what plays next, so the Connect device stays the only thing that does.

The mix is equal power, `cos` out and `sin` in, one gain per frame. Two straight
ramps summed dip in the middle, where both tracks are at half; squared cosine
and sine sum to one, so the loudness holds across the overlap. Both sides carry
their own normalisation factor, since normalisation exists to make two masters
sound alike and a fade is the one moment both are heard. The result is clamped
to `32767/32768`, because full scale is asymmetric and a mix that reaches 1.0
wraps to the bottom and is heard as a click.

A track shorter than the fade simply drains early: the incoming track goes on
rising, over silence rather than over music.

### The patch: a slow connection is not a missing track

Upstream gives a load one attempt. If it fails, the player sends `Unavailable`,
and Connect answers that by skipping to the next track and dropping the failed
one out of the queue. That is right for a track the account cannot play, and
wrong for every other reason a load fails: on a weak signal each track failed in
turn, so the queue ran itself out in seconds without a note being heard, and the
songs it gave up on were gone from the queue for the rest of the session.

The loading state now retries the same track, three times, waiting 0.9s, 1.8s
and 3.6s, and sends a fresh `Loading` each time so the app can go on saying it
is working. `Unavailable` is only sent once all of them have failed, which
leaves its meaning intact for the case it was written for.

The counter and the position it retries from live on `PlayerInternal` and are
reset by `handle_command_load`, so every new load starts with a full set of
attempts.

### The patch: a failed head start is not a missing track

The player fetches the next track while the current one plays, and upstream
answers a failed fetch by telling Spirc the track is unavailable, which takes it
out of the queue. On a weak link that head start is the first thing to fail, and
it fails while the connection is busy carrying the song being listened to: songs
were vanishing from the queue before anything had tried to play them.

A failed preload now just forgets the head start. The track is loaded normally
when its turn comes, with the retries that path has.

### The patch: the quality can change without a new player

The bitrate is read in one place, while a track is being loaded, to put the
formats it exists in into order of preference. Upstream keeps it in the
player's immutable config all the same, so following a connection as it changes
meant building a new session, which costs a second of silence and a Connect
device that has to be handed the queue again.

`PlayerCommand::SetBitrate` and `Player::set_bitrate` change it in place, and
drop whatever was preloaded, since that was fetched at the old quality. What is
playing keeps the file it started with; the next track gets the new one.

### The patch: a refused key ends the load

Spotify hands out a decryption key per file, and it refuses them when it is
throttling a session — which says nothing about the track being asked for.
Upstream then loads the file anyway, without a key, on the grounds that a file
which turns out to be unencrypted still plays and an encrypted one will simply
fail to parse.

What that failure looks like from the outside is the whole queue flicking past
in silence: the decoder dies on the first frame, the track "ends" in half a
second, the engine moves to the next one, and that one is refused too. Nothing
in the log says the word key.

A refusal or a timeout now ends the load, which puts it on the retry path with
the rest, and says so if it still cannot be played. So does a key lost because
the session dropped mid-request ("channel closed"): the file is no less
encrypted for it (from Square, `15f53cb6`). Any other key failure keeps
upstream's behaviour, since a genuinely unencrypted file has to go on playing.
See also the retry in `librespot-core`'s `audio_key.rs`, which is what tries a
refused key again before it gets this far.

### The patch: the crossfade can change without a new player

The same shape as the bitrate above. The length of the dissolve is read at the
two moments it matters — when a track's end is announced early, and when the
outgoing decoder is mixed under the incoming one — and both read the live
configuration, so there was never a reason for it to be fixed. With it the
last setting that needed a new session is gone: `PlayerCommand::SetCrossfade`
and `Player::set_crossfade` change it in place. The track playing keeps the
fade it has already begun, if any; the next transition uses the new one.

### The patch: a streamed load waits for the session

The player now outlives the session it streams through (see the engine), so a
track can be asked for while the access point is still being reached. A load
that went to the network in that window failed at once, was retried a few
times over the next seconds, and was then declared unavailable — for a song
that would have played perfectly a moment later.

`PlayerConfig` gains `session_ready`, a closure the owner of the player fills
in: the loader awaits it before anything touches the network, and takes the
session it answers with, which is the connected one by then. A downloaded
track never reaches it, because it is found on disk before the network is
thought about. `None`, the default, is upstream behaviour.

### The patch: a sink that cannot stop is closed, not fatal

`ensure_sink_stopped` called `exit(1)` when the sink refused to stop. On
Android the only way there is an output already detached — the engine shutting
down while the player thread is still stopping — and the exit took the whole
app process with it, which on the watch outlives the engine. It now logs and
counts the sink as closed.

### The patch: a retried load waits before asking

The backoff between load attempts was a `sleep` in front of a future whose
request had already been sent, so it only delayed reading the answer.
`load_track_after` sleeps on the loader thread before anything is asked, and
does not ask at all if nobody is waiting for the answer any more.

### Maintenance

The markers are `LOCAL PATCH` in `src/player.rs` and `src/config.rs`.

## librespot-connect

Copy of [`librespot-connect` 0.8.0](https://github.com/librespot-org/librespot)
(MIT, licence retained), wired in the same way.

### The patch: is this device the one playing?

`ConnectState` knows, and nothing outside the event loop could ask. `Spirc` now
carries an `AtomicBool` that the loop republishes every turn, and a
`Spirc::is_active()` that reads it.

The alternative was reading the cluster, which is a different question wearing
the same clothes. When another client hands playback to this device, Spotify
sends the transfer and this device starts playing immediately, but the account
goes on naming the previous device as active for as long as that device takes to
let go. A web player holds on for tens of seconds. Every guard in the engine that
asked the cluster therefore got "somebody else is playing" while this phone was
the one making the sound, and refused to do its job.

go-librespot keeps the same answer as a single boolean it owns and gates
everything on it; this is that boolean, borrowed back out of librespot.

### The patch: what is this device playing?

The same shape one step further in. `Spirc` also carries a `PlayingHere` behind
a mutex — context uri, track uri, and the previous, current and coming tracks in
playing order — republished by the loop alongside the flag above.

Another client can point this device anywhere: a track from a playlist the app
never opened, with no transfer to announce it. Nothing arrives from outside
either, because the account does not send a device the cluster update that
describes that device, so the owner of the handle was left showing whatever it
believed before.

The track list is there for the contexts Spotify makes rather than stores. A
daily mix, a radio, "Pop Mix" resolve to nothing for a client that is not
Spotify's own, and the only copy of that queue in existence here is the one the
account handed the device to play.

### The patch: a weak signal must not hold the buttons

The task's `select!` is the only thing reading the command channel, and one of
its branches tells the account what this device is doing, which is an HTTP
request. Awaiting it inline suspends the whole loop, so a pause sent from the
app sat unread until the request came back: on a weak signal, seconds of music
under a finger that had already asked for silence.

The state update is now bounded by `STATE_UPDATE_TIMEOUT`, one and a half
seconds, after which the loop goes back to reading commands and leaves the
update flagged so the next turn tries again. The account can be told late. The
listener cannot.

### The patch: a new running order, without a reload

`Spirc::set_queue_tracks(prev, next)` replaces what comes before and after the
current track and publishes the queue revision, leaving playback alone.

The app draws its own shuffle: the order on screen is the order the device is
given. Turning shuffle on or off therefore changes the list under a song that is
still playing, and upstream has only one way to say so — load the queue again,
which restarts the decoder. The listener heard a gap in the middle of the track
for a change that was only ever about the tracks after it.

`state::metadata` and its `Metadata` trait are `pub(crate)` for this, so a track
built in `spirc.rs` can be stamped with the context it belongs to.

### The patch: shuffle is the account's, the order is the app's

`SpircTask::handle_shuffle` now only writes the `shuffling_context` flag into the
published state. Upstream also reshuffles the context behind it, and that half is
gone: `ConnectState::handle_shuffle` is deleted from `state/handle.rs` rather
than left unused, so the file does not offer two ways to shuffle.

Shuffle arrives as two things at once — a flag the account keeps for every
client, and a permutation of the tracks — and only the first of them belongs to
this device. The app draws its own order, because it has to: it holds tracks the
account never sent it, a queued song among them, and it hands the result over
with `set_queue_tracks`. A device that shuffled as well produced two orders for
one queue, the screen followed one and the decoder the other, and a skip landed
on a song nobody could see. The engine used to answer that by forcing the flag
off before every load, which kept the orders in step at the cost of an account
that never knew this device was shuffling — and of a shuffle set on a laptop
never reaching the phone.

With the permutation dropped there is nothing left to disagree about. Turned on
here, the flag goes to the account and shows up on every other client; turned on
there, it arrives as `SetShufflingContext` and reaches the app as a shuffle event
to obey by reordering its own queue.

### The patch: the options a transfer brings with it

`handle_transfer` emits `ShuffleChanged` and `RepeatChanged` once
`handle_initial_transfer` has put the account's options into the state.

`handle_activate`, which runs a few lines earlier, already emits both — with the
values this device happened to be left with when it last played. On a handover
that is precisely the stale answer, and it was the only one the owner of the
handle ever heard: playback arrived from a laptop that was repeating a track and
the phone went on showing repeat off.

### The patch: waking up is not news about shuffle and repeat

`handle_activate` no longer emits `ShuffleChanged` and `RepeatChanged`.

What it emitted was the state this device happened to be left with, which on a
fresh session is the protocol's default of everything off. Activating is the
first thing a load does, so the app was told "shuffle off" a moment before it
handed over a queue it had shuffled itself, and the button turned itself off on
launch. Both are still announced everywhere they actually change — the three
handlers, and the transfer above, which is the one moment a device really does
learn them from somewhere else.

### The patch: the crossfade actually overlaps

The crossfade above only ever overlapped anything when the next track happened
to be sitting in `PlayerPreload::Ready`. `begin_fade_out` ran from
`start_playback`, which is a whole load later than the load command: on every
other path `handle_command_load` had by then put the player in
`PlayerState::Loading`, and replacing the state is what drops the decoder the
fade was going to read. So the song being left stopped dead a crossfade short of
its own end — the tail thrown away, not faded — the next one arrived after the
load's silence at full level, and `early_end` had been consumed on the way past,
so nothing downstream could tell. A fade-out that is a cut and a fade-in that is
not a fade: which is what a listener means by "it does not dissolve".

The outgoing decoder is now taken in `handle_command_load`, while the track it
belongs to is still the one playing, and only when the incoming track is a
different one — a track cannot overlap itself, and repeat-one has one decoder
between both ends.

That leaves the wait. The mix is driven by the incoming track's packets and
there are none until it opens, so `pump_fade_out` plays the outgoing track on
its own meanwhile, straight to the sink at the gain the curve is currently
holding. The curve does not advance while it does, so the incoming track still
enters from silence and still gets the whole overlap; what the wait costs comes
off the far end, where the outgoing track drains early because it only ever had
a crossfade's worth of music left.

Both halves also carry the gain reduction the dynamic limiter was applying when
they parted. Without it the outgoing track loses several decibels of ducking at
the exact instant the fade starts, so it jumps up before it begins coming down.

### The patch: the device adopts what the player is already playing

`Spirc::adopt(AdoptRequest)` describes a track the player is on — the queue,
the track's place in it, the player's own id for the load, the position, and
whether it is making sound — and the device takes it as its own without
loading it again.

The owner of the player drives the player directly whenever there is no
device to go through: while the first handshake is being made, after a session
died under a song, with no network at all. When a device is up again the song
is in progress, and loading it through the device would start it over. After
an adoption the events the player goes on sending match the play request the
device now expects, so the end of the track, the preload of the next one and
every command arrive as if the device had loaded the song itself. Activates
the device, like a load does.

Each queued adoption carries the handover generation recorded before taking
the snapshot. Spirc checks the generation and ownership again when consuming
the command. Activation and restoration of the options run under that same
guard. A switch to Soloist revokes older requests even after switching back.
The guard is released before the network update.

The local Activate, Play, PlayPause, Next, Prev, Transfer and Load commands
also carry the generation. The receiver checks each command separately.
A local load resolves the URI with a separate resolver, then checks again
before changing the active context, queue or options. A cancelled load
skips both playback and the state notification.
Incoming Connect commands keep their own path. The queue-tests feature lets
the host test hold the real receiver while Soloist takes over.

### The patch: every state update is bounded, and its answer kept

The loop's `notify` was bounded once, at one call site, and unbounded at the
rest: a disconnect, a transfer, the first update after connecting. Each is an
HTTP request awaited inside the only loop that reads the command channel, and
on a weak signal each held the buttons for as long as the request took. The
timeout now lives inside `notify` itself, with a backoff that grows after each
timeout so a link that has just failed is not asked again at once; letting go
of playback is bounded the same way, and the first update after connecting has
a longer bound of its own, past which the loop ends and the owner builds
another session.

The answer to a state update is the account's picture of every device — the
same `Cluster` the dealer pushes when another device changes something — and
upstream read it once, on connecting, and threw the rest away. It now goes to
a listener the owner sets with `Spirc::set_cluster_listener`, on every update,
which is what keeps the picture right when a push was missed. And
`Spirc::refresh_cluster` asks for one outright, with the reason the official
client gives when its device picker opens.

### The patch: is the loop listening yet?

`Spirc::is_established` mirrors `connect_established`. The loop does not read
its command channel until the account has acknowledged the device, which is a
round trip over the dealer after the handshake; a command sent before that
waits in the channel, and the owner could not tell waiting from lost. It asks
this first and goes around the device while the answer is no.

### The patch: a running order is held to Spotify's limits

`set_queue_tracks` published every track it was given, where librespot keeps
ten before and eighty after everywhere else; a 271-track queue went out whole
in every state update. It now keeps those limits whatever it is handed, and the
engine hands it a window around the current track that it moves as each track
starts (`engine::slide_queue_window`), so the device never runs out of the
listener's order and refills from the context's.

### The patch: who took the device, said at Info

`handle_cluster_update` logged the device the account made active only at
debug level, and the app logs at Info, so a phone that went inactive while
paused left no trace of who took it. The "device became inactive" line now
carries the update's reason, the devices that changed and the active device
("none" when the account has none). Only on that change: the debug line for
every update is left as it was. What the engine does with the let-go is in
`native/src/inactive_rules.rs`.


### Fluidify S2-R2 owned restore command correlation (2026-11-07)

Local MIT-licensed extension to vendored librespot-playback/connect 0.8.0 from
librespot-org/librespot. Player.load remains untagged and returns Unit. Optional
load_with_restore_nonce carries the nonce inside its PlayerCommand::Load; the player
emits OwnedLoadBound with the request ID allocated while handling that exact command,
immediately before PlayRequestIdChanged. owned_load.rs is the shared production binding
constructor with isolated host tests. Connect LoadRequestOptions carries the optional
nonce to that command only; remote play/advance/seek paths use None. No URI, position,
time window, next-request guess or mutable global pending tag is used. Native forwarding
and Kotlin's account-fenced saved-restore ticket consume the explicit acknowledgement.
Upstream license files and Spotify reporting/event observation remain unchanged.

### Fluidify · Previous item (Tab S9)

Local `SpircCommand::Prev` means the previous queue item. Media3 already chose
the item and handles a restart of the first song as a seek. Applying the
three-second restart rule a second time left the same URI playing and tripped
`watch_skip`. Incoming Connect `SkipPrev` keeps the original three-second rule.
See `librespot-connect/src/previous.rs` and its host tests.

### Fluidify · A song that did not load (R-3 and R-16, 21/12)

Two changes for a network that goes away.

The retry of a failed load was never looked at: the player put a new loader in
place and went to sleep with nobody to wake it, so a song that failed once
loaded for ever, until the next command. `player.rs` goes around once more.

`PlayerEvent::Unavailable` now says whether the catalogue refused the song
(`unplayable`) or it only did not load. Spirc goes past the first, as upstream,
and stays on the second: without a network every song fails, and going past each
of them emptied the queue in silence and marked it all unavailable for the rest
of the session. The app asks for the same song again when it may work
(`LibrespotPlayer.onLoadFailed`). Tested on the real Spirc in
`native/src/device_tests.rs`.

What a failure says of the song, and what the player does about it, is in
`librespot-playback/src/load_failure.rs` (22/12): a song refused by the
catalogue, filtered as explicit, with no length or with no copy that can be
played is `Unplayable` and is not tried again; a key that was refused or did not
come has had its repeats in `audio_key.rs` and is not multiplied here; the rest
is tried four times.

A refused song is marked in the list the queue is filled from as well
(`ConnectState::mark_unavailable`, C-3, 22/12): on repeat it came back from there
at every round, and a list nobody can play went round for ever at full speed.
Nor does Spirc go past a refused song in a pause (`refused_while_paused`): the
next play does. The pause did not stop that run either.

A `skip_next` that names a track is answered only if it is one of the rows the
account is shown (`ConnectState::comes_to`, 26/12). A row picked on a PC and
taken off here a moment before was looked for past the end of the queue, in a
loop with no way out: that device read no other command, and kept a core busy.
It is refused now, before anything moves, and the song that plays goes on. The
context the rows are filled from is not asked: it still holds a song the app has
taken off, and on repeat it never gives back the first song of a shuffled list.

The tests drive the real Spirc offline through `OfflineCommands` in `spirc.rs`
(feature `queue-tests`): `drain` runs what the app has sent, `listen` and `hears`
pass it the player's events, `volume_from_the_account`, `pause_from_the_account`,
`play_from_the_account` and `next_from_the_account` stand for another device, `current_uri`, `next_uri`,
`playback_options` and `shown_volume` read what the account would be told;
`shuffled_as_by_a_transfer` leaves the list as another device hands it over.

### Fluidify · The last song, and the volume another device asks for (R-21 and R-11, 21/12)

`PlayerEvent::EndOfTrack` says whether it is `early`, a crossfade's length
before the end. With no track to follow, Spirc leaves an early one unanswered:
it used to stop the player there and cut the last seconds of the last song. The
player says it again, not early, when the track has really run out: always,
however soon that is, since a seek into the last second brings the two within a
moment of each other (22/12). Whoever listens tells a second end from the end of
another track by the track and the play request, not by the time. The same
when the track is followed by itself (repeat one, a list of one on repeat): one
decoder cannot fade into itself, and every round lost its last seconds
(`ConnectState::another_track_follows`, 22/12).

`APP_OWNS_VOLUME`, set by the phone's app, keeps the samples at full scale: what
another device asks for is told to the app, which moves the phone's own volume
as it does for Soloist, and the app tells Spirc what the phone is at. Without
it, as on the watch, nothing changes.

`PlayerEvent::VolumeChanged` says whether another device asked for it (`remote`,
22/12). Spirc also sends it when this device becomes active, with its own
volume, and the app took that for a request: a phone whose account still said
87% turned the headphones up to it at the first play. The app's word is taken
while the device is not the active one too, where every other command is dropped.
