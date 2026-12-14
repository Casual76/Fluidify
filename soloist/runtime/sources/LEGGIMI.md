# Fluidify: i sorgenti delle librerie glibc e GCC del runtime di Soloist

(English: [README.md](README.md).)

Il supporto sperimentale a Soloist di Fluidify porta dentro l'APK otto librerie che non sono nostre:
la libreria C di GNU (glibc) 2.41 e due librerie del compilatore GNU (GCC), così come le compila
Debian 13 «trixie» per arm64. Questo archivio contiene i loro **sorgenti corrispondenti**, più quello
che ha aggiunto Fluidify, perché tu possa leggerli, rifare le librerie e controllarle contro quelle
dell'APK.

Viene allegato a ogni release di Fluidify che contiene il runtime di Soloist (cerca il file
`fluidify-soloist-runtime-sources-…tar` vicino all'APK). Se non lo trovi, chiedilo con una segnalazione
su <https://github.com/Casual76/Fluidify>.

## Le librerie e da dove vengono

| Nell'APK (`lib/arm64-v8a/`) | Pacchetto binario Debian, file | Pacchetto sorgente Debian | Licenza | Cambiata da Fluidify |
|---|---|---|---|---|
| `libsqld.so` | `libc6` 2.41-12+deb13u5, `ld-linux-aarch64.so.1` | `glibc` 2.41-12+deb13u5 | LGPL-2.1 o successiva | **sì** (1 modifica) |
| `libsqc.so` | `libc6`, `libc.so.6` | `glibc` | LGPL-2.1 o successiva | **sì** (5 modifiche) |
| `libsqm.so` | `libc6`, `libm.so.6` | `glibc` | LGPL-2.1 o successiva | no |
| `libsqpthread.so` | `libc6`, `libpthread.so.0` | `glibc` | LGPL-2.1 o successiva | no |
| `libsqdl.so` | `libc6`, `libdl.so.2` | `glibc` | LGPL-2.1 o successiva | no |
| `libsqrt.so` | `libc6`, `librt.so.1` | `glibc` | LGPL-2.1 o successiva | no |
| `libsqgcc.so` | `libgcc-s1` 14.2.0-19, `libgcc_s.so.1` | `gcc-14` 14.2.0-19 | GPL-3.0 o successiva, con l'eccezione del runtime GCC 3.1 | no |
| `libsqatomic.so` | `libatomic1` 14.2.0-19, `libatomic.so.1.2.0` | `gcc-14` 14.2.0-19 | GPL-3.0 o successiva, con l'eccezione del runtime GCC 3.1 | no |

I nomi con `sq` sono nostri (vengono da Square, l'app su cui si basa il supporto a Soloist di Fluidify);
i file sono quelli di Debian. [PATCHES.md](PATCHES.md) spiega (in inglese) cosa fanno le sei modifiche e a
quale punto dei sorgenti di glibc corrispondono.

In parole semplici: **sei file su otto sono identici a quelli di Debian**. Gli altri due (il caricatore
`libsqld.so` e la libreria C `libsqc.so`) hanno qualche istruzione cambiata, perché la gabbia di sicurezza
di Android uccide l'app quando glibc fa quattro chiamate di sistema che Android non ammette: le sei
modifiche fanno rispondere «non disponibile» a quelle chiamate (glibc sa farne a meno) e puntano la
configurazione dei DNS a un file che l'app può scrivere.

## Cosa c'è nell'archivio

```
LEGGIMI.md, README.md   questo testo, in italiano e in inglese
PATCHES.md              le sei modifiche, a parole
SOURCES.sha256          gli SHA-256 dei sei file sorgente di Debian (sha256sum -c)
MANIFEST.sha256         gli SHA-256 di ogni file dell'archivio
ARCHIVE-INFO.txt        a cosa serve l'archivio
debian-sources/         i pacchetti sorgente di Debian, come li pubblica Debian:
  glibc_2.41-12+deb13u5.dsc, glibc_2.41.orig.tar.xz, glibc_2.41-12+deb13u5.debian.tar.xz
  gcc-14_14.2.0-19.dsc,      gcc-14_14.2.0.orig.tar.gz, gcc-14_14.2.0-19.debian.tar.xz
fluidify/tools/         rebuild_glibc.py (fa le otto librerie dai pacchetti binari di Debian e dalle nostre
                        sei modifiche), make_source_archive.py (ha fatto questo archivio)
fluidify/glibc/         SHA256SUMS delle otto librerie come stanno nell'APK
fluidify/c/             launch.c (con launch_crashpad.h, che include), pulse.c, audit.c, guard.c:
                        i programmi in C del runtime (non di Debian)
fluidify/LICENSE        il testo della GPL-3.0;  fluidify/LICENSES/Square-Soloist.md: chi ha scritto cosa
```

Per aprire i pacchetti sorgente di Debian come li vuole Debian: `dpkg-source -x glibc_2.41-12+deb13u5.dsc`
(e lo stesso per `gcc-14_14.2.0-19.dsc`), con gli altri due file di ciascuno accanto al `.dsc`.

## 1. Controllare questo archivio

```
python -I fluidify/tools/make_source_archive.py --verify-archive <questo file>.tar
```

(oppure, dentro `debian-sources/`, `sha256sum -c ../SOURCES.sha256`). I sei file di Debian sono quelli i cui
SHA-256 stanno in `SOURCES.sha256` e, in modo indipendente, nei due file `.dsc` e nell'indice `Sources` firmato
da Debian (la catena è nell'intestazione di `make_source_archive.py`).

## 2. Controllare che le librerie del tuo APK siano quelle di questi sorgenti

Estrai le otto librerie dall'APK (un APK è un file zip) e confronta gli SHA-256 con i nostri:

```
python -I -m zipfile -e fluidify-<versione>.apk contenuto-apk
cd contenuto-apk/lib/arm64-v8a
sha256sum -c <questo archivio>/fluidify/glibc/SHA256SUMS
```

Ogni riga deve dire `OK` (gli altri file `libsq*.so` di quella cartella, cioè `libsqlaunch`, `libsqpulse`,
`libsqaudit` e `libsqguard`, si compilano da `fluidify/c/` e non sono in quell'elenco).

## 3. Rifare le otto librerie e confrontarle con quelle dell'APK

```
python -I fluidify/tools/rebuild_glibc.py --download CARTELLA_NUOVA_E_VUOTA --out RIFATTE --check contenuto-apk/lib/arm64-v8a
```

Lo script scarica i tre pacchetti binari di Debian (`libc6`, `libgcc-s1`, `libatomic1`, ognuno con il suo
SHA-256 scritto nello script), ne estrae le librerie, fa le nostre sei modifiche (cerca ogni istruzione dai
byte che ha intorno e controlla prima i byte originali) e si ferma con un messaggio se un file è diverso da
quello in `contenuto-apk/lib/arm64-v8a`. Non esegue niente di ciò che c'è nei pacchetti. Serve Python 3.8 o
successivo, nient'altro.

## 4. Facoltativo: rifare i pacchetti di Debian da questi sorgenti

Debian pubblica i pacchetti binari e i sorgenti da cui sono fatti; le librerie qui sopra sono quelle di
Debian, non le ricompila Fluidify. Se vuoi ricompilarle tu, su un sistema (o un container) Debian 13 arm64
installa i pacchetti elencati in `Build-Depends` nel `.dsc`, apri il pacchetto con `dpkg-source -x` e lancia
`dpkg-buildpackage -b -uc -us`. **Fluidify non l'ha fatto.** Una ricompilazione degli stessi sorgenti può non
essere identica byte per byte al binario di Debian (compilatore, percorsi, date), e allora i controlli byte
per byte qui sopra falliranno: gli indirizzi delle nostre modifiche sono quelli della compilazione di Debian.
Quello che è certo sono i sorgenti: sono quelli da cui sono fatte queste librerie.

## Licenze, e sostituire le librerie

- glibc: GNU Lesser General Public License 2.1 o successiva (i testi: `COPYING` e `COPYING.LIB` nei sorgenti
  di glibc). libgcc_s e libatomic: GNU General Public License 3 o successiva con la GCC Runtime Library
  Exception 3.1 (`COPYING3`, `COPYING.RUNTIME` nei sorgenti di gcc-14).
- Le librerie sono file separati nell'APK, caricati per nome: puoi sostituirne una con una che hai compilato
  (rifai l'APK e firmalo tu). I sorgenti di Fluidify stesso, GPL-3.0 o successiva, sono il commit a cui punta
  il tag della release su <https://github.com/Casual76/Fluidify>; `fluidify/c/` è la parte che serve anche per
  capire questo runtime.
- Soloist, il programma che gira su queste librerie, è di Spotify, non è in questo archivio né nell'APK, e lo
  scarica il telefono da Spotify.
