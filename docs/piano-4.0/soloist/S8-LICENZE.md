# Soloist, fase S8: licenze in regola e documento per gli utenti

Ramo `t3/fluidify-s8-licenze`, partito da `8a046b68` (stato 4.0, engine R28). Le fasi S1–S7 stanno in [S1-S3.md](S1-S3.md), [S4-S5.md](S4-S5.md) e [S6-S7.md](S6-S7.md). Le scelte che toccano a Alessio sono in [S8-DOMANDE.md](S8-DOMANDE.md).

- **5/12 2026**: agente di S8 (Sonnet 5.5). Niente è stato pubblicato: nessuna release, nessun caricamento, nessun Pampa Store, nessun contatto con `upstream`. Ho scaricato da internet solo i pacchetti sorgente e i `.deb` di Debian (vedi «Cosa ho scaricato»).
- Abbreviazioni: `R/` = `soloist/runtime/`, `U/` = `app/src/main/java/dev/lelonio/square/ui/`.

## A che punto siamo

| Parte | Stato |
|---|---|
| **Sorgenti di glibc e GCC** | **fatti**: script, hash fissi, patch spiegate, LEGGIMI, archivio da 117 MB costruito e verificato (due volte, stesso hash). **Manca**: l'indirizzo dove metterlo (decide Alessio) |
| **Testi sulla schermata delle licenze** | **fatti** in 8 lingue, in due varianti (allegato / offerta scritta). L'indirizzo è un **segnaposto**, e una build di release con Soloist **non parte finché c'è** |
| **Controllo di cos'altro chiede i sorgenti** | **fatto**: trovati 2 buchi veri (le librerie MPL del core Rust, le intestazioni dei C) e sistemati; 1 cosa da decidere (il lettore di Google) |
| **Documento per gli utenti** | **fatto** in italiano e in inglese, in `docs/soloist/` |
| **Domande per Alessio** | **fatte**: [S8-DOMANDE.md](S8-DOMANDE.md) |
| **Prova sul telefono** | non fatta (non era richiesta e niente telefoni) |

## Cosa ho trovato

Ho cercato tutto ciò che nell'APK arriva con una licenza che chiede il sorgente (o un avviso) e che nessuno aveva ancora messo in regola.

1. **glibc e GCC, senza il sorgente.** `libsqld`, `libsqc`, `libsqm`, `libsqpthread`, `libsqdl`, `libsqrt` sono la glibc di Debian (LGPL-2.1 o successiva; due con sei modifiche nostre), `libsqgcc` e `libsqatomic` sono le librerie del runtime di GCC (GPLv3 con l'eccezione per il runtime di GCC). Chi riceve l'APK ha diritto al sorgente corrispondente, e prima di S8 la schermata diceva solo «Debian, con modifiche» senza dire dove prenderlo. È il buco principale.
2. **Le librerie MPL del core Rust, mai elencate.** `libsquarecore.so` (in **ogni** build, anche senza Soloist) contiene **Symphonia 0.5.5** (8 pacchetti) e **priority-queue 2.7.0**, tutti sotto la **Mozilla Public License 2.0** (priority-queue ha una licenza doppia, `LGPL-3.0-or-later OR MPL-2.0`, e la prendiamo come MPL-2.0). Nessuna delle due era nella schermata delle licenze né in `LICENSES/`. L'MPL-2.0 vuole che chi riceve il codice compilato sappia che il sorgente c'è e dove. Sono prese **senza modifiche** da crates.io, alle versioni fissate in `native/Cargo.lock`.
3. **I quattro C di Square senza intestazione.** `launch.c`, `pulse.c`, `audit.c`, `guard.c` (Square, GPL-3.0-or-later) non dicevano di chi erano né con che licenza. Ho aggiunto l'intestazione SPDX e la provenienza (solo commenti): ho ricompilato i quattro con il clang dell'NDK 28.2 e i flag di Gradle prima e dopo, e i `.so` sono **identici byte per byte**.
4. **Il link alle licenze punta a una versione vecchia.** Nell'app, la riga «Licenze di Square» (`SOLOIST_LICENCE_URL` in `U/settings/SoloistSettings.kt`) apre `LICENSES/Square-Soloist.md` al commit `c893eb39`, che ha ancora il vecchio testo (senza i sorgenti). Da spostare su `master` dopo l'unione (vedi «Cosa manca»).
5. **Già a posto.** **Bungee** (MPL-2.0) è già nell'elenco ed è costruita dal tag `v2.4.24` senza modifiche. **ZXing** (Apache-2.0, per il QR del Jam) vuole solo l'avviso, che la pagina Informazioni già mostra (`FluidQrLicenses`, nell'elenco dell'engine). **librespot** è MIT e quello modificato sta in `native/vendor/`.
6. **Il lettore di codici di Google** (`play-services-code-scanner`, ML Kit), solo nelle build con Soloist, è proprietario di Google: **non ha sorgente da dare** e porta con sé l'avvio di ML Kit e la sua telemetria (già scritto nella revisione di S7). **Non ho deciso niente**: ho annotato la cosa in `LICENSES/Square-Soloist.md` e ne ho fatto una domanda (S8-DOMANDE.md, domanda 2).
7. **Soloist** non è da mettere in regola con i sorgenti: non è nell'APK né in git, lo scarica il telefono da Spotify con la chiave dell'utente (già scritto in `LICENSES/Square-Soloist.md`).

## Cosa ho preparato

### 1. I sorgenti di glibc e GCC

- **`R/tools/make_source_archive.py`**: scarica i sei file di Debian da `snapshot.debian.org` (un'istantanea fissa, `20261122T000000Z`) e li controlla contro **SHA-256 fissati nello script** (e contro i due `.dsc` e contro l'indice `Sources` firmato da Debian: la catena di fiducia è spiegata nell'intestazione dello script). Poi fa l'archivio. Modi: `--download DIR`, `--sources DIR`, `--archive FILE`, `--verify-archive FILE`, `--print-sha256sums`, `--repo`, `--label`.
- **`R/sources/SOURCES.sha256`**: i sei hash in formato `sha256sum -c`.

  | File | Byte |
  |---|---|
  | `glibc_2.41-12+deb13u5.dsc` | 7 576 |
  | `glibc_2.41.orig.tar.xz` | 20 323 540 |
  | `glibc_2.41-12+deb13u5.debian.tar.xz` | 522 972 |
  | `gcc-14_14.2.0-19.dsc` | 47 347 |
  | `gcc-14_14.2.0.orig.tar.gz` | 94 299 633 |
  | `gcc-14_14.2.0-19.debian.tar.xz` | 2 577 016 |

- **`R/sources/PATCHES.md`** (inglese): le sei modifiche della glibc, una per una, con la posizione, i byte prima e dopo e la funzione corrispondente nel sorgente: 4 chiamate di sistema (`set_robust_list` ×3 e `clone3`) rese `-ENOSYS`, `accept` → `accept4`, e `/etc/resolv.conf` → `/proc/self/cwd/r`. (`rseq` non è una modifica ai byte: lo spegne `GLIBC_TUNABLES`, e il documento lo dice.)
- **`R/sources/LEGGIMI.md`** (italiano) e **`README.md`** (inglese): quali pacchetti Debian sono le otto librerie, cosa c'è nell'archivio, **come controllare le librerie dell'APK** (`--verify-archive`, poi `python -I -m zipfile -e apk …` e `sha256sum -c fluidify/glibc/SHA256SUMS`) e **come rifarle** (`rebuild_glibc.py --download NUOVA --out OUT --check LIBRERIEAPK`). Dice anche che ricompilare dal sorgente con `dpkg-buildpackage` **non l'abbiamo provato** e potrebbe non dare gli stessi byte.
- **`R/c/*.c`**: le intestazioni (sopra).

### 2. Dove sta l'archivio, e come è fatto

**File costruito:** `C:\Users\casua\Documents\Fluidify-sorgenti-soloist\fluidify-soloist-runtime-sources-glibc-2.41-12-deb13u5-gcc-14-14.2.0-19.tar`

- 117 954 560 byte, **SHA-256 `0cf23293fed3f9c75e43b8cf3b5a2e1651c2ab51d8375c597915c3c23365438c`**.
- **Fuori da git**, sul PC di Alessio, in `Documents`. Non è stato caricato da nessuna parte.
- È un `.tar` semplice e **deterministico** (date fissate al 22/11/2026, utente e gruppo 0, testi con fine riga LF): rifatto due volte dà lo stesso hash. `--verify-archive` lo accetta («21 file, i sei file Debian sono quelli fissati»), e l'ho provato contro due archivi manomessi, che rifiuta.
- Dentro, nella cartella `fluidify-soloist-runtime-sources/`: `ARCHIVE-INFO.txt`, `MANIFEST.sha256`, `LEGGIMI.md`, `README.md`, `PATCHES.md`, `SOURCES.sha256`, i sei file in `debian-sources/`, e in `fluidify/` lo script di rifacimento (`tools/rebuild_glibc.py`), questo stesso script, gli hash delle librerie dell'APK (`glibc/SHA256SUMS`), i quattro C, la `LICENSE` GPL e `LICENSES/Square-Soloist.md`.
- **Questo è un archivio di prova** (`ARCHIVE-INFO.txt` dice «prova di S8, non per una release»). Per la release va **rifatto** (vedi «Cosa manca»): dentro c'è `LICENSES/Square-Soloist.md`, che cambierà quando l'indirizzo sarà deciso, quindi l'hash sarà un altro.

Comando (da una copia di Fluidify, con i sei file già scaricati in `DIR`, oppure con `--download DIR` prima):

```
python -I soloist/runtime/tools/make_source_archive.py --sources DIR --archive FILE.tar --label <tag-della-release>
python -I soloist/runtime/tools/make_source_archive.py --verify-archive FILE.tar
```

### 3. Le due varianti di testo

Tutte e due sono già nell'app (`soloist_licences_sources_attachment` e `soloist_licences_sources_offer`, in tutte e 8 le lingue) e in `LICENSES/Square-Soloist.md`. **Si usa una sola**, scelta con una riga in `U/settings/SoloistSources.kt` (`val variant`); il segnaposto `%1$s` è sostituito dall'indirizzo (`SoloistSources.ADDRESS`).

**Variante A, allegato (consigliata)**
- **IT**: «Il codice sorgente completo delle librerie glibc e GCC di questa app, con le modifiche di Fluidify e come rifarle e controllarle, è allegato a ogni release di Fluidify che include Soloist, in un solo file. Lo trovi qui: *indirizzo*»
- **EN**: “The complete source code of the glibc and GCC libraries in this app, with Fluidify’s changes and how to rebuild and check them, comes attached to every Fluidify release that includes Soloist, as one file. Get it here: *address*”

**Variante B, offerta scritta**
- **IT**: «Offerta scritta: per almeno tre anni da quando ricevi questa versione, ti daremo, su richiesta e per un costo non superiore a quello di copiarlo e spedirlo, il codice sorgente completo delle librerie glibc e GCC di questa app, con le modifiche di Fluidify e come rifarle e controllarle. Chiedilo qui: *indirizzo*»
- **EN**: “Written offer: for at least three years after you get this version, we will give you, on request and for no more than the cost of copying and sending it, the complete source code of the glibc and GCC libraries in this app, with Fluidify’s changes and how to rebuild and check them. Ask here: *address*”

Per la variante A l'indirizzo è un **link** (la riga diventa toccabile); per la B è un **contatto** (un indirizzo e-mail o una pagina di richieste: non diventa un link, vedi `SoloistSources.link`). **Perché la A**: la GPLv3 (§6(d)) e la LGPL-2.1 (§6(d)) ammettono di dare il sorgente «nello stesso posto» del binario, cioè la release di GitHub dove si scarica l'APK; l'offerta scritta (GPLv3 §6(b), LGPL §6(c)) va mantenuta per 3 anni a nome di una persona che deve rispondere, ed è meno comoda per un'app scaricata dalla rete. La B resta pronta se l'allegato non si può fare.

### 4. La schermata delle licenze e `LICENSES/`

- **Impostazioni → Informazioni → «Licenze di Soloist»** (`U/settings/SoloistSettings.kt`): i titoli delle due righe dicono la licenza giusta (glibc «LGPL-2.1-or-later», GCC «GPL-3.0 + GCC RLE 3.1»), i testi dicono che pacchetto Debian è e **tutte e due aprono il pacchetto sorgente di Debian** (prima quella di GCC non apriva niente); **nuova riga «Codice sorgente di queste librerie»** con il testo della variante scelta. Con il segnaposto la riga non è un link.
- **`SettingsScreen.kt`**: «Symphonia, priority-queue — MPL-2.0» nell'elenco delle licenze di Informazioni.
- **`LICENSES/Square-Soloist.md`**: righe dei C con l'intestazione; glibc (LGPL-2.1+) e GCC (GPLv3 + eccezione del runtime) con il sorgente corrispondente; sezione «Source code of the runtime libraries» con **le due varianti** e il segnaposto; sezione «Other parts of the APK that ask for source or a notice».
- **`LICENSES/Rust-Core-MPL.md`** (nuovo): le 9 librerie MPL, da dove vengono e dove stanno i sorgenti.
- **Il freno di sicurezza**: il compito Gradle `:app:checkSoloistSourcesAddress` fa fallire `assembleRelease` e `bundleRelease` **con `-Pfluidify.soloist=true`** finché `SoloistSources.ADDRESS` comincia con `[SEGNAPOSTO`. Non tocca le build di prova, i test né le build senza Soloist. **Quando si decide l'indirizzo, si scrive in `SoloistSources.ADDRESS` e il freno si toglie da solo.**
- **`SoloistSourcesTest`** (test sulla JVM): ogni testo c'è in tutte e 8 le lingue, ha un solo `%1$s` e nient'altro che sembri un segnaposto, le due varianti sono diverse, l'offerta dice «tre anni» in ogni lingua, e `isPlaceholder` è d'accordo con il controllo di Gradle.

### 5. I documenti per gli utenti

`docs/soloist/soloist.it.md` e `docs/soloist/soloist.en.md`, uguali nei contenuti. Pensati per la pagina della beta o le note di rilascio, scritti per chi non è tecnico, con le parole dell'app. Dicono: che cos'è Soloist e cosa dà in più (lossless, Mix, Smart Shuffle, Jam, DJ); cosa serve (telefono a 64 bit, Premium, un computer o un altro dispositivo per il primo collegamento, la chiave); come si accende e si spegne; cosa scarica, da dove e ogni quanto si rinnova; cosa succede quando non va (si torna al player di Fluidify); **i rischi** (uso non ufficiale, i termini di Spotify potrebbero non permetterlo, rischio per l'account, il programma scade, solo 64 bit, un servizio in ascolto sulla Wi-Fi, il canale locale senza password, la chiave visibile con il debug USB); cosa resta sul telefono e cosa finisce nei log; come segnalare un problema.

Ogni affermazione viene dal codice o dai documenti di S1–S7. Dove non l'ho misurato sul telefono lo dice (per esempio la porta aperta sulla Wi-Fi: «lo sappiamo dalla documentazione di Spotify»).

## Cosa ho scaricato

Tutto da Debian, nient'altro: `snapshot.debian.org` (i sei file sorgente), e, tramite lo script `rebuild_glibc.py` già esistente, i `.deb` da `deb.debian.org` e le chiavi dell'archivio da `ftp-master.debian.org` per controllare la catena di fiducia. Niente da GitHub, da `upstream` o da altri repository (le dipendenze Rust le ho lette dal `Cargo.lock` e dalla copia di `cargo` già presente sul PC, senza scaricare niente).

## Cosa manca per essere davvero in regola

Elenco da seguire **prima della prima release con Soloist**:

1. **Decidere l'indirizzo e la variante** (S8-DOMANDE.md, domanda 1). Poi: scrivere l'indirizzo in `SoloistSources.ADDRESS`; se è la variante B, mettere `variant = OFFER`; togliere il segnaposto anche da `LICENSES/Square-Soloist.md`.
2. **Rifare l'archivio con l'etichetta della release** e allegarlo **alla stessa release** dell'APK, accanto al file `.apk`: `make_source_archive.py --sources DIR --archive FILE --label <tag>`, poi `--verify-archive`, poi scrivere l'hash nelle note della release. Se la release cambia i C o i testi, si rifà.
3. **Controllare le librerie nell'APK vero.** Finora ho controllato gli hash delle `libsq*.so` nell'AAR (S1); un APK completo non è ancora stato costruito. Alla prima build di release: aprire l'APK con `python -I -m zipfile -e` e lanciare `sha256sum -c fluidify/glibc/SHA256SUMS`.
4. **Spostare il link delle licenze su `master`** (`SOLOIST_LICENCE_URL`, ora fermo a `c893eb39`) dopo l'unione di questo ramo, o meglio su un tag.
5. **Controllare che i repository siano pubblici**: `Casual76/Fluidify` e il sottomodulo `Casual76/fluid-engine`. Il «sorgente corrispondente» della GPLv3 per l'APK è il repository **al tag della release, con il sottomodulo dell'engine**: se il sottomodulo non è pubblico, chi riceve l'APK non può ricostruirlo. Non l'ho potuto controllare senza uscire dalla rete di Debian.
6. **Controllare che i «Problemi» (Issues) di GitHub siano accesi** su `Casual76/Fluidify`: il documento per gli utenti manda lì le segnalazioni.
7. **I sorgenti delle librerie MPL** sono indicati solo con crates.io e `native/Cargo.lock`, non allegati (S8-DOMANDE.md, domanda 3). Basta per l'MPL-2.0, che non vuole una copia ma che si dica dove sta.
8. **Il lettore di codici di Google**: decidere se resta nelle build pubbliche (S8-DOMANDE.md, domanda 2).
9. **Ripassare il documento per gli utenti** con le prove sul telefono (Wi-Fi in ascolto, Jam, DJ, Smart Shuffle): oggi dice «non l'abbiamo misurato» dove è vero.
10. **Un avvocato, se vuoi esserne sicuro.** Ho seguito le licenze alla lettera, ma non sono un parere legale. In particolare l'uso di Soloist su Android rispetto ai termini di Spotify resta una questione aperta, scritta chiaramente nel documento per gli utenti.

## Dove sono le cose

| Cosa | Dove |
|---|---|
| Script dell'archivio | `soloist/runtime/tools/make_source_archive.py` |
| Hash dei sorgenti | `soloist/runtime/sources/SOURCES.sha256` |
| LEGGIMI, README, PATCHES | `soloist/runtime/sources/` |
| Archivio costruito (fuori da git) | `C:\Users\casua\Documents\Fluidify-sorgenti-soloist\` |
| Indirizzo e variante nell'app | `app/src/main/java/dev/lelonio/square/ui/settings/SoloistSources.kt` |
| Righe della schermata | `app/src/main/java/dev/lelonio/square/ui/settings/SoloistSettings.kt` |
| Testi (8 lingue) | `app/src/main/res/values*/strings_soloist_ui.xml` (`soloist_licences_*`) |
| Freno di release | `app/build.gradle.kts` (`checkSoloistSourcesAddress`) |
| Licenze | `LICENSES/Square-Soloist.md`, `LICENSES/Rust-Core-MPL.md` |
| Documento per gli utenti | `docs/soloist/soloist.it.md`, `docs/soloist/soloist.en.md` |
| Domande | `docs/piano-4.0/soloist/S8-DOMANDE.md` |

## Corse

Tutte le build passano dalla coda condivisa (`fy-s8-licenze-<cosa>`), con Java 21 (il JBR di Android Studio, `JAVA_HOME` impostato; la prima corsa, `a`, non l'aveva e si è fermata in 4 secondi con «Unable to download toolchain» prima di compilare niente), `-Pfluidify.soloist=true` e `--no-build-cache`. Con `--tests` un filtro sbagliato passa in silenzio, quindi ho contato i file dei risultati.

| Corsa | Esito | Cosa dice |
|---|---|---|
| `fy-s8-licenze-a` | FAIL in 4 s (1356 s in coda) | `JAVA_HOME` era un JDK 17 e la build voleva il 21. Non è un errore del codice. |
| `fy-s8-licenze-b` | tutti i test **PASS**; il compito `checkSoloistSourcesAddress` **FAIL, come voluto** | 314 compiti eseguiti, l'app compila con le nuove righe, i testi in 8 lingue e il compito di Gradle. **Due file di risultati** in `app/build/test-results/testDebugUnitTest/`: `SoloistSourcesTest` **5 prove, 0 errori**, `SoloistUiTest` **3 prove, 0 errori**. Il compito ha detto: «SoloistSources.ADDRESS is still the placeholder: a release with Soloist cannot say where the source of its glibc and GCC libraries is. Decide it (docs/piano-4.0/soloist/S8-DOMANDE.md, question 1) and write it there.» L'ho lanciato con `--continue` insieme ai test: la corsa risulta FAIL per quel compito soltanto, che è il suo scopo finché l'indirizzo è un segnaposto. |
| `fy-s8-licenze-c` | **PASS** in 92 s | Prova a secco (`--dry-run`) di `:app:assembleRelease :app:bundleRelease` con Soloist: il grafo dei compiti mette `:app:checkSoloistSourcesAddress` prima di tutte e due, quindi il freno è davvero agganciato alla release. |

Prove fatte fuori da Gradle:

- i quattro C con l'intestazione, ricompilati con il clang dell'NDK 28.2 e i flag di Gradle: **identici byte per byte** a prima;
- l'archivio dei sorgenti: costruito due volte, **stesso SHA-256**; `--verify-archive` lo accetta; rifiuta due archivi manomessi;
- XML delle 8 lingue valido, 111 stringhe in ognuna.

**Non provato:** il caso in cui l'indirizzo è vero (il compito deve passare; il test controlla che il segnaposto e il compito leggano la stessa riga), una build senza `-Pfluidify.soloist=true` (le sorgenti Kotlin cambiate sono le stesse; il compito del freno esiste sempre ma si aggancia a `assembleRelease` e `bundleRelease` solo con Soloist), e tutto ciò che ha bisogno di un telefono.

