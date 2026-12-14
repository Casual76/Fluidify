# Fluidify: source code of the glibc and GCC libraries in Soloist's runtime

(Italiano: [LEGGIMI.md](LEGGIMI.md).)

Fluidify's experimental Soloist support carries, inside the APK, eight libraries that are not ours:
the GNU C Library (glibc) 2.41 and two libraries of the GNU Compiler Collection (GCC), as built by
Debian 13 "trixie" for arm64. This archive is their **corresponding source**, with what Fluidify
added, so that you can read it, rebuild the libraries and check them against the ones in the APK.

It is attached to every Fluidify release that carries the Soloist runtime (look for the file
`fluidify-soloist-runtime-sources-…tar` next to the APK). If you cannot find it, ask in an issue on
<https://github.com/Casual76/Fluidify>.

## The libraries, and where each comes from

| In the APK (`lib/arm64-v8a/`) | Debian binary package, file | Debian source package | Licence | Changed by Fluidify |
|---|---|---|---|---|
| `libsqld.so` | `libc6` 2.41-12+deb13u5, `ld-linux-aarch64.so.1` | `glibc` 2.41-12+deb13u5 | LGPL-2.1-or-later | **yes** (1 change) |
| `libsqc.so` | `libc6`, `libc.so.6` | `glibc` | LGPL-2.1-or-later | **yes** (5 changes) |
| `libsqm.so` | `libc6`, `libm.so.6` | `glibc` | LGPL-2.1-or-later | no |
| `libsqpthread.so` | `libc6`, `libpthread.so.0` | `glibc` | LGPL-2.1-or-later | no |
| `libsqdl.so` | `libc6`, `libdl.so.2` | `glibc` | LGPL-2.1-or-later | no |
| `libsqrt.so` | `libc6`, `librt.so.1` | `glibc` | LGPL-2.1-or-later | no |
| `libsqgcc.so` | `libgcc-s1` 14.2.0-19, `libgcc_s.so.1` | `gcc-14` 14.2.0-19 | GPL-3.0-or-later with the GCC Runtime Library Exception 3.1 | no |
| `libsqatomic.so` | `libatomic1` 14.2.0-19, `libatomic.so.1.2.0` | `gcc-14` 14.2.0-19 | GPL-3.0-or-later with the GCC Runtime Library Exception 3.1 | no |

The names with `sq` are Fluidify's (they come from Square, the app Fluidify's Soloist support is based
on); the files are Debian's. [PATCHES.md](PATCHES.md) says what the six changes do and which glibc source
each corresponds to.

## What is in this archive

```
README.md, LEGGIMI.md   this text, in English and in Italian
PATCHES.md              the six changes, in words
SOURCES.sha256          SHA-256 of the six Debian source files (sha256sum -c)
MANIFEST.sha256         SHA-256 of every file in this archive
ARCHIVE-INFO.txt        what this archive is for
debian-sources/         the Debian source packages, exactly as Debian publishes them:
  glibc_2.41-12+deb13u5.dsc, glibc_2.41.orig.tar.xz, glibc_2.41-12+deb13u5.debian.tar.xz
  gcc-14_14.2.0-19.dsc,      gcc-14_14.2.0.orig.tar.gz, gcc-14_14.2.0-19.debian.tar.xz
fluidify/tools/         rebuild_glibc.py (makes the eight libraries from Debian's binary packages and
                        our six changes), make_source_archive.py (made this archive)
fluidify/glibc/         SHA256SUMS of the eight libraries as they are in the APK
fluidify/c/             launch.c (with launch_crashpad.h, which it includes), pulse.c, audit.c, guard.c:
                        the C programs of the runtime (not Debian's)
fluidify/LICENSE        GPL-3.0 text;  fluidify/LICENSES/Square-Soloist.md: who wrote what
```

To unpack the Debian source packages as Debian intends: `dpkg-source -x glibc_2.41-12+deb13u5.dsc`
(and the same for `gcc-14_14.2.0-19.dsc`), with the other two files of each next to the `.dsc`.

## 1. Check this archive

```
python -I fluidify/tools/make_source_archive.py --verify-archive <this file>.tar
```

(or, inside `debian-sources/`, `sha256sum -c ../SOURCES.sha256`). The six Debian files are the ones
whose SHA-256 are written in `SOURCES.sha256` and, independently, in the two `.dsc` files and in Debian's
signed `Sources` index (the chain is in the header of `make_source_archive.py`).

## 2. Check that the libraries in your APK are the ones this source makes

Take the eight libraries out of the APK (an APK is a zip file) and compare their SHA-256 with ours:

```
python -I -m zipfile -e fluidify-<version>.apk apk-content
cd apk-content/lib/arm64-v8a
sha256sum -c <this archive>/fluidify/glibc/SHA256SUMS
```

Every line must say `OK` (the other `libsq*.so` files in that folder, `libsqlaunch`, `libsqpulse`,
`libsqaudit` and `libsqguard`, are built from `fluidify/c/` and are not in that list).

## 3. Rebuild the eight libraries and compare them with the APK's

```
python -I fluidify/tools/rebuild_glibc.py --download NEW_EMPTY_FOLDER --out REBUILT --check apk-content/lib/arm64-v8a
```

The script downloads the three Debian binary packages (`libc6`, `libgcc-s1`, `libatomic1`, each with a
SHA-256 written in the script), takes the libraries out of them, makes our six changes (looking for each
instruction by its surrounding bytes and checking the original ones first), and stops with a message
if any file differs from the one in `apk-content/lib/arm64-v8a`. It runs nothing from the packages.
Python 3.8 or later, no other software.

## 4. Optional: rebuild Debian's packages from this source

Debian publishes the binary packages and the source they were built from; the libraries above are
Debian's, not rebuilt by Fluidify. If you want to rebuild them yourself, on a Debian 13 arm64 system
(or container) install the packages listed under `Build-Depends` in the `.dsc`, unpack with
`dpkg-source -x`, and run `dpkg-buildpackage -b -uc -us`. **Fluidify has not done this.** A rebuild of
the same source need not be identical byte for byte to Debian's binary (compiler, build paths, time
stamps), and then the byte-by-byte checks above will fail on it: the offsets of our changes are those of
Debian's own build. What is certain is the source: it is the one these libraries were built from.

## Licences, and replacing the libraries

- glibc: GNU Lesser General Public License 2.1 or later (texts: `COPYING` and `COPYING.LIB` in the
  glibc source). libgcc_s and libatomic: GNU General Public License 3 or later with the GCC Runtime
  Library Exception 3.1 (`COPYING3`, `COPYING.RUNTIME` in the gcc-14 source).
- The libraries are separate files in the APK, loaded by name: you can replace any of them with one you
  built (rebuild the APK and sign it yourself). The source of Fluidify itself, GPL-3.0-or-later, is
  the commit the release's tag points to at <https://github.com/Casual76/Fluidify>; `fluidify/c/` is the
  part that is also needed to understand this runtime.
- Soloist, the program that runs on these libraries, is Spotify's, is not in this archive or in the
  APK, and is downloaded by the phone from Spotify.
