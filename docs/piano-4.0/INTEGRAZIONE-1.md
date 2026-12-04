# Integrazione 1 — il ramo `t3/fluidify-4` compilato tutto insieme

Lavoro del 4 dicembre 2026, ramo `t3/fluidify-integrazione`, partito da `a729e792`
(`t3/fluidify-4` dopo l'unione di W1a). Engine alla R23 `15ac8e6e`, non modificato.

## In breve, per Alessio

- I quattro lavori (engine 4.0, dati di Spotify W1b, Soloist S1–S3, correzioni del
  core W1a) **compilano insieme al primo colpo**: telefono, orologio, core Rust e
  Soloist.
- **Nessun test nuovo è rosso.** I 36 rossi del telefono sono gli stessi 36 che
  erano già rossi sulla 3.0.6, con lo stesso errore nello stesso punto. Le «tre
  differenze» segnalate dall'engine ora passano.
- **Non è servita nessuna correzione**: nessun commit di codice, solo questo
  resoconto.
- Gli APK di prova `.e4` di telefono e orologio sono pronti, con la stessa firma;
  quello del telefono contiene Soloist.

## Come è stato preparato il worktree

- `local.properties` con il solo `sdk.dir` (ignorato da git).
- Sottomodulo `engine` scaricato al commit registrato `15ac8e6e` (R23), senza modifiche.
- `JAVA_HOME` sul JDK 21 di Android Studio (`C:/Program Files/Android/Android Studio/jbr`,
  OpenJDK 21.0.10), solo per il processo della build, come in
  `docs/listening-history-S1-R1.md`: serve ai test Robolectric su Android 36.
- Core Rust ristretto a `arm64-v8a,armeabi-v7a`: arm64 per il telefono, arm64 e
  armv7 per l'orologio (`wear/build.gradle.kts`).

## Le corse

| Corsa | Esito | Cosa |
|---|---|---|
| `fy-int1-tutto` | FAIL solo per i 36 rossi già noti del telefono | 28 min di esecuzione dopo 29 min di coda. Con `--continue -Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a`: `:app:assembleDebug :wear:assembleDebug :wear-protocol:test :soloist:testDebugUnitTest :core:testDebugUnitTest :wear:testDebugUnitTest :app:testDebugUnitTest`. Tutto compilato: Kotlin, core Rust per due ABI, C di Soloist, due APK. |
| `fy-int1-senza-soloist` | PASS | 45 s, senza coda. `:app:mergeDebugNativeLibs` **senza** la proprietà di Soloist: unisce solo le librerie native del telefono, senza rifare l'APK né ricompilare il Rust (`:core:cargoBuild` già aggiornato). |

### Test, modulo per modulo (`fy-int1-tutto`)

| Modulo | Test | Rossi |
|---|---|---|
| `:app` (telefono) | 2.373 | 36, tutti già rossi sulla base |
| `:core` | 58 | 0 |
| `:wear` (orologio) | 201 | 0 |
| `:wear-protocol` | 95 | 0 |
| `:soloist` | 75 | 0 |

Rispetto alla corsa R23 dell'engine (`fy-r23-apk-test`: telefono 2.295, orologio
199) i test in più sono quelli nuovi di W1b e W1a, e passano tutti, compresi
`WatchAuthTest` sull'orologio e `C15PausedSkipTest`, `C18KeyRefusedTest`,
`C21DownloadCountTest`, `OAuthLoopbackReceiverTest`, `ArtistOverviewTest`,
`SpotifyLibraryWritesTest`, `SpotifyPlaylistCreationTest` sul telefono.

## I rossi

### C'erano già (36)

Sono esattamente i 36 della tabella «Prove già rosse sulla base 3.0.6» in
[`engine/INTEGRAZIONE.md`](engine/INTEGRAZIONE.md), con lo stesso tipo di errore:

| Area | Prove | Errore |
|---|---|---|
| Libreria Spotify e download (3) | `I08SpotifyLibraryTest.interruptedSecondPage…`, `DownloadOwnerRefreshTest.membershipRefresh…`, `PlaylistWriteClientTest.receiptRevocation…` | asserzioni del test (anche W1b li dà già rossi) |
| Player (5) | `ExoResumeAuthorityRuntimeTest.manualIntentAtSameState…`, `I04PlaybackIntentRegressionTest.pauseThenAConfirmedNewPlayDuringFadeUsesTheLatestPlay` (già rosso secondo W1a), tre casi di `I05PlaybackPersistenceRegressionTest` | `I04`: lista vuota alla riga 238; `I05`: «AndroidKeyStore not found» in `TokenStore` sotto Robolectric |
| Schermate Spotify (7) | `I10DiscoveryAccessUiTest.forYouContains…`, due di `I09CollectionSearchUiTest`, quattro di `I09DownloadStatusUiTest` | `Artwork.kt:158` vuole una `SquareApplication` e il test ne ha una semplice; nei due `I09CollectionSearch` un testo che non compare |
| Catture di schermata (18) | due di `AudioLightScreenshots`, uno di `ListeningStatsScreenshots`, 15 di `FluidifyPageLayeringTest` | il PNG atteso non viene letto (bitmap nulla) |
| Account e orologio (3) | due di `AccountAccessTransitionsTest`, `I11WearRequestSessionTest.localLikeWaits…` | ordine degli eventi atteso dal test |

Nessuno di questi file di test o di codice provato è stato toccato da W1b, W1a o
Soloist in un modo legato all'errore (W1b tocca `PlaylistScreen.kt`, ma l'errore
è in `Artwork.kt`, uguale alla base).

### Le tre differenze dell'engine

`I5VolumeDispatchTest`, `ListeningStatsPageTest` e `AirPodsC4MainPageTest` **passano**.

### Nuovi

**Nessuno.**

## Controlli statici sugli incroci

- File toccati da più di un lavoro: solo `app/build.gradle.kts` e
  `settings.gradle.kts` (engine e Soloist) e `SquareApplication.kt` (engine e W1a).
  Nelle unioni non c'è niente di perso: il modulo `:soloist` è incluso, le varianti
  `.e4` ci sono, `onPlaybackRefused` di W1a è al suo posto e ha un'implementazione
  vuota di serie in `CoreHost`, quindi le altre implementazioni (orologio, test)
  non vanno toccate.
- W1b (`native/src/playlists.rs`, `ffi.rs`) e W1a (`native/src/engine.rs`,
  `vendor/librespot-*`) si incontrano nel core Rust: compila per arm64 e armv7.
  Gli avvisi del compilatore Rust (`session.rs:42`, `engine.rs:429`,
  `connection/mod.rs`, `authentication.rs`) c'erano già prima di W1a.
- Gli avvisi Kotlin (`w:`) sono quelli di sempre (soprattutto AirPods), nessuno
  nei file dei quattro lavori legato al loro incontro.

## Gli APK

| | Percorso | SHA-256 del file |
|---|---|---|
| Telefono | `D:\t3-worktrees\Fluidify\t3-6e8cfa18-7a437380e6b4ddec\app\build\outputs\apk\debug\app-debug.apk` (63,6 MB) | `e6cf0f00…7aa514` |
| Orologio | `D:\t3-worktrees\Fluidify\t3-6e8cfa18-7a437380e6b4ddec\wear\build\outputs\apk\debug\wear-debug.apk` (148,6 MB) | `6b4f9b8f…454ee6` |

Verifiche (con `aapt2` e `apksigner` della build-tools 36.1.0):

- **Pacchetto**: entrambi `dev.pampa.fluidify.e4`, versione `2.1.0-beta.7` (31).
- **Firma**: stesso certificato su entrambi, SHA-256
  `d7a409a3686ee645449d08741e8015af3f2fef436058167b0b86b6003e12497e` (la firma di
  debug del PC).
- **Manifest del telefono**: nessun filtro per `spotify:`, `open.spotify.com` o
  `link.tospotify.com` (gli unici schemi sono `wear` e `content`).
- **Soloist dentro** (`-Pfluidify.soloist=true`): in `lib/arm64-v8a/` ci sono le 12
  librerie `libsqatomic`, `libsqaudit`, `libsqc`, `libsqdl`, `libsqgcc`,
  `libsqguard`, `libsqlaunch`, `libsqld`, `libsqm`, `libsqpthread`, `libsqpulse`,
  `libsqrt`, più il core `libsquarecore.so`.
- **Core nativo**: telefono `arm64-v8a`; orologio `arm64-v8a` e `armeabi-v7a`. La
  cartella `x86_64` (emulatori) ha solo librerie di terzi, perché il core Rust è
  stato ristretto: questi APK **non** vanno su un emulatore, vanno sui dispositivi.
- **Soloist fuori senza la proprietà**: nel `build.gradle.kts` di `:soloist` le
  cartelle `runtime/glibc` e `generated/soloist/jniLibs` diventano sorgenti di
  librerie native, e la compilazione del C si aggancia a `preBuild`, **solo** con
  `fluidify.soloist=true`; non esiste `soloist/src/main/jniLibs`. Lo conferma la
  corsa `fy-int1-senza-soloist`: fra le librerie native unite per il telefono
  (`app/build/intermediates/merged_native_libs/debug`) non c'è nessuna delle 12
  `libsq*` di Soloist; c'è solo il core `libsquarecore.so`. L'APK della tabella
  sopra non è stato rifatto (stesso SHA-256) e contiene Soloist.

## Cosa resta

- Le prove sui dispositivi, con questi due APK: quelle elencate in
  `engine/INTEGRAZIONE.md`, `correzioni/W1b.md`, `correzioni/W1a.md` e
  `soloist/S1-S3.md` (per Soloist serve prima lo strumento di prova o S4: oggi
  nessuno lo avvia).
- I 36 rossi della base restano da sistemare a parte: non sono dovuti a questi
  lavori.
