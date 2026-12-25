# Soloist in Fluidify (experimental)

Spotify's Soloist (the official headless Linux arm64 player, from
`soloist-builds.spotifycdn.com`) run inside the app as the phone's player, in
place of librespot, with librespot kept as the fallback and for downloads,
offline and local files. Taken from Square (Lelonio, GPL-3.0-or-later) and
redone on Fluidify's code; attribution and licences in
[`LICENSES/Square-Soloist.md`](../LICENSES/Square-Soloist.md), the plan in
[`docs/piano-4.0/soloist/`](../docs/piano-4.0/soloist/).

Nothing here reimplements Spotify's DRM: the official binary runs as it is,
under its own glibc; these pieces only adapt the process to Android.

## Building

The Kotlin code is always built. The native runtime is packaged only with
`-Pfluidify.soloist=true`, arm64 only:

- `runtime/glibc/arm64-v8a/`: the eight glibc libraries, committed, checked
  against `runtime/glibc/SHA256SUMS` by `:soloist:verifySoloistGlibc` before
  every packaging. Rebuilt from Debian's packages (pinned SHA-256, patches
  that check the bytes they replace) by `runtime/tools/rebuild_glibc.py`:

      python -I soloist/runtime/tools/rebuild_glibc.py --download <new dir> --out <dir> \
          --check soloist/runtime/glibc/arm64-v8a

- `runtime/c/`: the launcher, `libpulse.so.0` and the seccomp helpers, built
  by `:soloist:compileSoloistRuntime` with the project's NDK (r28c) clang into
  `build/generated/soloist/jniLibs`.
- `runtime/tools/compare_with_square.py`: everything, file by file, against
  Square's (`upstream/master`).

The app extracts native libraries at install (`useLegacyPackaging`) and keeps
`libsq*.so` unstripped when the property is set (`app/build.gradle.kts`).

Joining a Jam by its QR takes Google's code scanner (proprietary, ML Kit): it is
off, button included, unless `-Pfluidify.jamScanner=true` goes with the property
above. The rest of the Jam does not need it.

## Runtime layout

    libsqlaunch.so    c/launch.c, an Android executable (bionic)
    libsqld.so        glibc 2.41's ld-linux-aarch64.so.1, patched
    libsqc.so         libc.so.6, patched
    libsqm, libsqpthread, libsqdl, libsqrt, libsqgcc, libsqatomic   (Debian's, as they are)
    libsqpulse.so     c/pulse.c (libpulse.so.0)
    libsqaudit.so     c/audit.c (LD_AUDIT: SIGSYS -> -ENOSYS, logged as SQSECCOMP)
    libsqguard.so     c/guard.c (LD_PRELOAD: keeps that handler; the private control
                      socket in place of the WebSocket, its epoll entry moved with
                      it; no loader variables for children; never Crashpad)

`SoloistRuntime` keeps in `filesDir/soloist`: `soloist` (Spotify's binary),
`lib/` (links under glibc's names), `ca.pem` (Android's system roots), `r`
(resolv.conf from the active network), `data/`, `cache/`. It runs

    libsqlaunch.so soloist libsqld.so --library-path lib @BIN <soloist args>

with `GLIBC_TUNABLES=glibc.pthread.rseq=0`, `SQ_LD_AUDIT`, `SQ_LD_PRELOAD`,
`SSL_CERT_FILE`, `HOME`, `TMPDIR` and `SQUARE_PCM_FIFO`, in Soloist's home
(the patched libc reads `/proc/self/cwd/r`). Nothing is ever run from the
external files dir.

## glibc patches

Android's app seccomp filter kills the process (SIGSYS) on `set_robust_list`
(99), `rseq` (293), `clone3` (435) and `accept` (202):

- `svc #0` -> `movn x0, #37` (returns -ENOSYS, glibc falls back): ld.so at
  0x106f4 (`set_robust_list`), libc at 0x85f4c and 0xbfbc8 (`set_robust_list`)
  and 0xee2f0 (`clone3`);
- `accept` made `accept4`: libc 0xf0368, `mov x6, #0xca` -> `#0xf2`;
- libc 0x166a80: `/etc/resolv.conf` -> `/proc/self/cwd/r`;
- rseq off through the tunable.

## Audio

`pulse.c` is a libpulse with only what Soloist calls. Each stream's PCM goes
to the app over a FIFO, in packets (`SQPC`, a type, three bytes of padding, a
little-endian length, the payload):

    H  format: u32 rate, u32 channels, u32 encoding (1 s16, 2 float, 3 s32)
    A  interleaved PCM in that encoding, as Soloist wrote it
    P  pause    R  resume    F  flush
    L  u32 ms of music given by Soloist and not yet heard, five times a second
    V  u32 the stream volume (0..65536), never applied to the samples

Unlike Square, nothing is mixed or faded here and no effect touches Soloist's
audio (Alessio's choice, D2): the PCM reaches Android as it is, bit-perfect
on a USB DAC from Android 14. A remote volume change moves Android's volume.
Spotify's own crossfade, when the account has it, is made by Soloist.
