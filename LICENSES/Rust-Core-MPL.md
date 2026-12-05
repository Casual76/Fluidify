# Rust core: components under the Mozilla Public License 2.0

Fluidify's Rust core (`native/`, built into `libsquarecore.so`, in every build of the app, with or
without Soloist) links these crates, taken **unmodified** from crates.io at the versions pinned in
`native/Cargo.lock`:

| Crate | Version | Licence | Where it comes in | Source |
|---|---|---|---|---|
| `symphonia`, `symphonia-core`, `symphonia-metadata`, `symphonia-utils-xiph`, `symphonia-bundle-flac`, `symphonia-bundle-mp3`, `symphonia-codec-vorbis`, `symphonia-format-ogg` | 0.5.5 | MPL-2.0 | audio decoders of `librespot-playback` | <https://github.com/pdeljanov/Symphonia> (crates.io: `symphonia` 0.5.5 and the seven others) |
| `priority-queue` | 2.7.0 | `LGPL-3.0-or-later OR MPL-2.0`, **taken under MPL-2.0** | a dependency of the Rust core | <https://github.com/garro95/priority-queue> (crates.io: `priority-queue` 2.7.0) |

The MPL-2.0 is a file-level licence: it asks that whoever receives the compiled code is told that the
source of these files is available and where; it does not touch the rest of the app, which is
GPL-3.0-or-later. The source of these crates is exactly what crates.io serves for the name and
version above (`native/Cargo.lock` has their checksums). Fluidify edits none of them: the one
crates that are modified are the librespot ones vendored under `native/vendor/`, which are MIT (see
`native/vendor/README.md`).

The Mozilla Public License 2.0 text: <https://www.mozilla.org/MPL/2.0/>.

The app lists them in Settings, About, Licences ("Symphonia, priority-queue — MPL-2.0").
Bungee (the time-stretch library) is MPL-2.0 too and is built from its unmodified tag `v2.4.24`
(`fetchBungee` in `app/build.gradle.kts`).
