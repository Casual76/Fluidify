# Soloist in Fluidify (experimental beta)

**Soloist is an experimental, optional feature.** It is off by default: if you do not switch it on,
Fluidify works as it always has. Read "The risks" below before you switch it on.

## What it is, and what you get with it

Soloist is Spotify's own "headless" player: Spotify made it for Linux, Mac and Windows computers (a
Raspberry Pi used as a speaker, for example). Android is not one of its platforms. Fluidify runs it
inside the app as the phone's player, **in place of Fluidify's player** (the one it normally uses, called
librespot). Everything around it stays Fluidify's: the look, the lyrics, the queue.

With Soloist you get, as Spotify provides them:

- **Lossless audio**: music with no loss of quality (FLAC, up to 24 bit), when your plan includes it. You
  really hear it with a cable or a USB DAC; over Bluetooth the sound is compressed again and is no longer lossless.
- **Mix**: "Mix" playlists with transitions between songs, as in the Spotify app.
- **Smart Shuffle** on playlists: Spotify adds recommended songs (they have a small star in the queue).
- **Jam**: listening together with friends; you start one from Fluidify (QR code and link) or join someone
  else's by scanning their QR.
- **DJ**: Spotify's DJ, which picks the songs and talks between them.

This is a beta: Jam, DJ and Smart Shuffle are the newest parts and may have faults.

What you do **not** get with Soloist: Fluidify's audio effects (karaoke, crossfade) are off while Soloist
plays, because Soloist plays the music untouched, with Spotify's own transitions. There is no Soloist on the
watch (Wear OS).

## What you need

- A **64-bit phone** (64-bit ARM, nearly every phone of the last years). On other phones Soloist is not offered.
- **Spotify Premium.**
- A personal **Soloist key**: you create it yourself, once, on Spotify's developer site
  (`developer.spotify.com/dashboard/soloist`) with your Premium account. Do not share it.
- **A computer or another phone with the Spotify app**, on the same Wi-Fi, to connect Soloist the first time.
- A **version of Fluidify that includes Soloist.** If, in Settings → App → Experimental features, the Soloist
  row says "Not included in this version of Fluidify", you have a version without it.
- Internet. Soloist does not play without a connection (downloaded songs and files from the phone are played
  by Fluidify's player).

## How to switch it on

1. Settings → **App** → **Experimental features** → switch **Soloist** on. Read the notice and confirm. The
   three-step guide opens by itself (you can close it with "Later" and carry on from Soloist's page).
2. **The key.** Tap "Open Spotify's developer site", sign in with your Premium account, create the key, copy
   it, paste it into Fluidify and tap "Save the key". It stays on this phone.
3. **The download.** Tap "Download" (about 13 MB, straight from Spotify).
4. **The connection.** On the computer or the other phone open Spotify, tap the devices icon and choose
   **exactly** the name the guide shows (usually "*your phone* · Soloist (Fluidify)"). Use the **same Spotify
   account** you are signed in with in Fluidify: if you connect another account, Fluidify says so, stops
   Soloist and offers "Forget and connect again".

When it is done you see "Connected. Soloist is ready." From then on Soloist plays by itself whenever it can.

**Soloist's page** (Settings, last in the list of pages) tells you what plays now and why, whether the sound
is lossless and bit-perfect, the account, the Soloist build and how many days it still works, and has
"Retry", "Update Soloist now" and "Forget the connection". In Settings → Playback you pick Soloist's quality,
one for Wi-Fi and one for mobile data: Automatic, Normal, High, Very high or Lossless (lossless uses about
600 MB an hour).

## How to switch it off

Settings → App → Experimental features → switch **Soloist** off. Fluidify's player is back at once. "Forget
the connection" (Soloist's page) signs Soloist out of your account on this phone. To remove from the phone
everything Soloist left (the program, the key, the connection, the cache) clear Fluidify's data in Android's
settings, or uninstall the app: that also clears the rest of the app's data.

## What it downloads, from where, how often

Soloist is not inside Fluidify: **the phone downloads it from Spotify**, from `soloist-builds.spotifycdn.com`
and nowhere else. Fluidify checks the file before using it (that it comes from that address, that it is not
too big, that it really is a program for 64-bit phones) and records its fingerprint (SHA-256), which you see
on Soloist's page as the "build". Spotify publishes no signatures or fingerprints to compare, so the trust is in
the address and the protected connection (HTTPS). Fluidify also keeps the previous version, to go back to if
the new one does not start.

**Every Soloist version expires after about 90 days.** Fluidify checks once a day whether Spotify has a new one.
If it has, and the one you use has 7 days or fewer left, a notification ("Soloist needs an update") asks you
to update: if you do not answer, Fluidify does it by itself 2 days before the end; if it has already expired,
at once. From Soloist's page you can do it by hand with "Update Soloist now".

With Soloist, the app brings the Linux libraries it needs (glibc and two GCC compiler libraries, from
Debian, with a few changes to two files). Licences and sources: Settings → About → "Soloist licences".

## When it does not work

Fluidify chooses who plays and **goes back to Fluidify's player** (librespot) whenever Soloist cannot:
- Soloist is off, not downloaded or not connected yet, the key is missing, or you connected another account;
- it does not start: if it stops twice in a row right after starting, Fluidify gives up, says so with the last
  error and offers "Retry";
- its version has expired (a new one is on its way);
- there is no connection: downloaded songs play;
- the song is **downloaded**, or is a **file from the phone**: Fluidify's player always plays those.

Soloist's page always says who plays and why. The switch from one to the other should leave no gaps, but it is
one of the hardest things to get right: if you hear a jump or see the wrong song, report it.

## The risks (said plainly)

- **It is an unofficial use of Spotify's player.** Soloist is Spotify's, but Android is not among the platforms
  Spotify plans for, and Fluidify runs it in a way Spotify did not design. **Spotify's terms may not allow it**:
  I could not find a rule that forbids it or one that allows it.
- **There is a risk for your Spotify account:** Spotify could limit or suspend it. We know of no case, but we
  cannot rule it out, and the rest of Fluidify is unofficial anyway. If you do not want to risk your main
  account, do not switch Soloist on.
- **The program expires** (about every 90 days) and is renewed by downloading a new one: if Spotify stops
  publishing it or changes the address, Soloist stops and Fluidify's player plays. An Android update or a new
  Soloist can break it overnight.
- **64-bit phones only.**
- **A service listens on the network.** To connect, Soloist opens a small Spotify service on your Wi-Fi.
  Fluidify announces it on the network **only while you connect** (10 minutes at most) and then withdraws the
  announcement, but Spotify's program has no command to keep that port closed while it runs: someone on the same
  network who finds it could try to connect their own account (we know this from Spotify's documentation; we
  have not yet measured it on a phone). If that happens, Fluidify usually notices and stops Soloist, but
  **on public or school Wi-Fi it is better to keep Soloist off**. Inside the phone there is also a local control
  channel with no password (Spotify does not provide one), reachable only by apps on your phone: another app
  could control the music or see what you listen to.
- **More data and more battery**, especially in lossless.
- **A phone with "USB debugging" on**, connected to a computer, can see your Soloist key while Soloist runs
  (Spotify requires it among the program's arguments). Keep it off.

## What stays on the phone, and what goes in the logs

- **On the phone, in the app's private storage** (outside backups and phone-to-phone transfer): the Soloist
  program and the previous one, the **Soloist key** (sealed in the phone's vault, never in logs or reports),
  the connection to your account (Soloist's session, and the account name that Soloist's page shows), a cache of
  the music played (up to a tenth of the free space, between 300 MB and 2 GB) and your choices.
- **In the logs:** Fluidify keeps in memory the last 400 things that happened to Soloist (starts and stops,
  errors, downloads with the first 12 characters of the fingerprint, the audio format). It is **not written to
  disk** and is gone when the app closes. It has no key, no account name and no name of your phone. Nothing sends
  it by itself: it leaves only if you tap "Copy the log" or send a report.
- Soloist, like every Spotify app, talks to Spotify: what Spotify does with that is in its own rules.

## How to report a problem

Settings → About → **Report a problem**. Write what you were doing, what you expected and what happened; you can
add a screenshot (cover your data with the marker). With Soloist on, the report also carries Soloist's log,
cleaned as above; "Show everything that is sent" shows it to you first. Fluidify prepares the file and **you
choose where to send it** (Copy, Save to Files, More apps…): send it to the project's issues at
<https://github.com/Casual76/Fluidify/issues>. From Soloist's page, "Copy the log" does the same in plain text.

Always say: the phone model, the Android version, the Fluidify version, and whether the "Why" line on
Soloist's page says something odd.
