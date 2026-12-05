# Soloist runtime: Square attribution, glibc and GCC runtime licences

Fluidify's experimental Soloist support (the `:soloist` module) is derived from **Square** by
Lelonio, Copyright (C) 2025-2026 Lelonio and contributors, licensed under
**GPL-3.0-or-later**, without warranty. The GPL text is the repository's root `LICENSE`; keep it,
and the corresponding source, when distributing this code.

Pinned upstream: <https://github.com/Lelonio/Square/tree/62633757> (2.12.0, 2 December 2026).
Soloist in Square comes from commits `fa0666d7` (16 November 2026) to `6c5b0f28` (30 November
2026); the list, commit by commit, is in `docs/piano-4.0/soloist/APPUNTI-UPSTREAM.md`.

## Files taken or adapted

| Fluidify | Square (at `62633757`) | What changed |
|---|---|---|
| `soloist/runtime/c/launch.c` | `soloist/launch/launch.c` (`1649147f`, `8e847e28`) | A fixed-address (ET_EXEC) image is placed with `MAP_FIXED_NOREPLACE`, not `MAP_FIXED`, and refused if its address is taken (Square's maps it over whatever is there). Soloist is a PIE, so the path Soloist takes is Square's. Licence header added (S8). |
| `soloist/runtime/c/audit.c` | `soloist/seccomp/audit.c` (`fa0666d7`) | Nothing but a licence header (S8). |
| `soloist/runtime/c/guard.c` | `soloist/seccomp/guard.c` (`fa0666d7`) | Nothing but a licence header (S8). |
| `soloist/runtime/c/pulse.c` | `soloist/pulse/pulse.c` (`fa0666d7` … `3e64d78e`) | No crossfade or skip dissolve (Soloist plays untouched in Fluidify); the stream volume is sent to the app (`V` packet) instead of scaling the samples; 32-bit integer streams sent as they are (encoding 3); unsupported formats dropped and said. Licence line added (S8). |
| `soloist/runtime/glibc/arm64-v8a/libsq*.so` | `app/src/soloist/jniLibs/arm64-v8a/libsq*.so` (`1649147f`) | Not copied: rebuilt from Debian's packages by `soloist/runtime/tools/rebuild_glibc.py`, byte for byte the same as Square's (SHA-256 in `soloist/runtime/glibc/SHA256SUMS`). |
| `soloist/src/main/java/.../SoloistRuntime.kt` | `SoloistRuntime.kt` | Adapted: no copy from the external files dir (Square makes anything staged there executable, release builds included); no key in clear; runtime checked whole before Soloist is offered. |
| `soloist/src/main/java/.../SoloistQuality.kt` | `SoloistRuntime.writeQuality` (`fa0666d7`, `6de91320`) | The prefs keys; Wi-Fi and mobile policy is Fluidify's. |
| `soloist/src/main/java/.../SoloistDownload.kt` | `SoloistDownload.kt` (`1e8b5716`, `82820389`) | Adapted: address, tar read and rename kept; every check of the plan's section 4.4 added. |
| `soloist/src/main/java/.../ZeroConf.kt` | `ZeroConf.kt` (`1e8b5716`) | Adapted: announced only while pairing. |
| `soloist/src/main/java/.../SoloistOutput.kt` | `HiFi.kt` (`1e8b5716`) | Adapted: the bit-perfect USB path, chosen per stream, never released for an effect. |

Ideas followed without copying code (written again for Fluidify): the engine's restart and
fallback rules (`82820389`, `6de91320`, `45a76710`), the FIFO protocol and the position on the
music (`d9e9ae8e`, `3e64d78e`, `61e5ffa0`), ZeroConf through `NsdManager` (`1e8b5716`), the
bit-perfect USB path (`HiFi.kt`, `1e8b5716`). Every file that follows Square says so in its header.

## Checked against Square

`python -I soloist/runtime/tools/compare_with_square.py --ndk-bin <NDK r28c>/toolchains/llvm/prebuilt/<host>/bin`
(3 December 2026, NDK 28.2.13676358 on Windows): the eight glibc libraries are identical to
Square's; Square's four C sources, built here, give Square's binaries exactly, apart from the
`.comment` section, which holds the compiler's name (the Linux build of the same clang adds
"+pgo, -bolt, +lto, -mlgo"); `audit.c` and `guard.c` are Square's sources and give the same
binaries; `pulse.c` and, since the review of 3 December, `launch.c` differ on purpose.

## GNU C Library (LGPL-2.1-or-later)

`libsqld.so` (`ld-linux-aarch64.so.1`), `libsqc.so` (`libc.so.6`), `libsqm.so`,
`libsqpthread.so`, `libsqdl.so` and `libsqrt.so` are the GNU C Library 2.41 as built by Debian,
package `libc6` version `2.41-12+deb13u5` for arm64 (Debian 13 "trixie"), licensed under the
**GNU Lesser General Public License, version 2.1 or later** (some parts under other free licences
listed in the package's `copyright` file). Two are modified: in `ld-linux-aarch64.so.1` and
`libc.so.6`, four `svc #0` instructions (`set_robust_list` three times, `clone3` once) return
`-ENOSYS` instead, `accept` is issued as `accept4`, and the string `/etc/resolv.conf` reads
`/proc/self/cwd/r`. Every change, with its offset and the original bytes it replaces, is in
`soloist/runtime/tools/rebuild_glibc.py`, which also rebuilds the files.

Corresponding source: Debian's source package `glibc` version `2.41-12+deb13u5` (`.dsc`,
`glibc_2.41.orig.tar.xz`, `glibc_2.41-12+deb13u5.debian.tar.xz`), plus our six changes, which are
made on the compiled files: the script that makes them is `rebuild_glibc.py`, and
`soloist/runtime/sources/PATCHES.md` says in words what each does and which glibc source file it
corresponds to. All of it is in one **source archive**, see "Source code of the runtime libraries"
below.

## GCC runtime libraries (GPL-3.0 with the GCC Runtime Library Exception 3.1)

`libsqgcc.so` (`libgcc_s.so.1`) and `libsqatomic.so` (`libatomic.so.1`) are Debian's builds of
GCC 14, packages `libgcc-s1` and `libatomic1` version `14.2.0-19` for arm64, unmodified, under the
**GPL-3.0 with the GCC Runtime Library Exception, version 3.1**. Corresponding source: Debian's
source package `gcc-14` version `14.2.0-19` (`.dsc`, `gcc-14_14.2.0.orig.tar.gz`,
`gcc-14_14.2.0-19.debian.tar.xz`), in the same source archive.

## Source code of the runtime libraries

The glibc and GCC libraries are Debian's files (two of them with the six byte changes above), and
their licences ask the source to be given to whoever gets the binaries. It is one archive,
`fluidify-soloist-runtime-sources-glibc-2.41-12-deb13u5-gcc-14-14.2.0-19.tar` (about 117 MB), made by
`soloist/runtime/tools/make_source_archive.py`:

- the six Debian source files, downloaded from snapshot.debian.org and checked against the SHA-256
  fixed in the script and in `soloist/runtime/sources/SOURCES.sha256` (and against the two `.dsc`
  files and Debian's signed `Sources` index: the chain is in the script's header);
- our part: `rebuild_glibc.py`, `PATCHES.md`, the C sources of the runtime (`soloist/runtime/c/`), the
  SHA-256 of the eight libraries as they are in the APK, the GPL text, this file;
- `LEGGIMI.md` / `README.md`, which say how to check the libraries in an APK against it and how to
  rebuild them (`soloist/runtime/sources/`).

The archive is **not in git** (it is large, and made from what is in git plus Debian's files): it is
made again with the script, byte for byte the same every time, and **attached to each release that
carries the Soloist runtime**. The source of Fluidify itself, GPL-3.0-or-later, is the commit that
release's tag points to.

### Where to get it — to be decided before the first release with Soloist

The address is not decided (`docs/piano-4.0/soloist/S8-DOMANDE.md`, question 1). The app's About page
(`SoloistSources.kt`) shows a placeholder, and a release build with Soloist does not build while it is
there. Two texts are ready; when the address is chosen, keep one and write the address in both places.

**A, attachment (recommended).** *The complete source code of the glibc and GCC libraries in
Fluidify's Soloist runtime, with Fluidify's changes and how to rebuild and check them, is attached to
every Fluidify release that includes Soloist, as one file. Get it at:*
**`[SEGNAPOSTO: INDIRIZZO DEI SORGENTI DA DECIDERE]`**

**B, written offer.** *Written offer: for at least three years after you get a version of Fluidify
that includes Soloist, we will give you, on request and for no more than the cost of copying and
sending it, the complete source code of the glibc and GCC libraries in it, with Fluidify's changes and
how to rebuild and check them. Ask at:* **`[SEGNAPOSTO: INDIRIZZO DEI SORGENTI DA DECIDERE]`**

## Other parts of the APK that ask for source or a notice

Checked on 5 December 2026 for S8 (details in `docs/piano-4.0/soloist/S8-LICENZE.md`):

- The C programs taken from Square (`launch.c`, `pulse.c`, `audit.c`, `guard.c`) are GPL-3.0-or-later and are
  in this repository; they go in the source archive too. Their source is the commit of the release.
- The Rust core `libsquarecore.so` (in every build, with or without Soloist) contains Symphonia and
  `priority-queue`, under the Mozilla Public License 2.0: see `LICENSES/Rust-Core-MPL.md`.
- Bungee (MPL-2.0) is built from the unmodified tag `v2.4.24` (`fetchBungee` in `app/build.gradle.kts`).
- ZXing (Apache-2.0, QR codes for the Jam) needs only its notice, which the engine's licence list shows.
- Google's code scanner (ML Kit, `play-services-code-scanner`), only in builds with Soloist, is Google's
  proprietary code under its own terms; it has no source to hand over. Whether it goes in a public
  release is Alessio's decision (S8-DOMANDE.md).

## Spotify Soloist

Soloist is Spotify's proprietary program and is **not** part of Fluidify: never in this
repository or in the APK. The phone downloads it from Spotify's CDN
(`soloist-builds.spotifycdn.com`) and runs it with the listener's own Soloist key, under
Spotify's terms for Soloist. Fluidify talks to it only from process to process (command-line
arguments, a FIFO, a local WebSocket). The `libpulse.so.0` above (GPL) is loaded into Soloist's
process on the listener's phone; nobody distributes the two combined.
