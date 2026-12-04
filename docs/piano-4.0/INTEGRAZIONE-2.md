# Integrazione 2 — A3 compilato insieme agli altri lavori

Lavoro del 4 dicembre 2026, ramo `t3/fluidify-integrazione-2`, partito da `69677ccf`
(`t3/fluidify-4` dopo l'unione di A3). Engine alla R24 `4ee0b3df`, non modificato.

## In breve, per Alessio

- A3 (engine R24, «Segnala un problema», diagnostica locale, «Funzioni sperimentali»,
  C20, colore dell'orologio) **compila al primo colpo** insieme a W1a, W1b e Soloist
  S1–S3: telefono, orologio, core Rust e Soloist.
- Sul telefono sono rossi **i soliti 36** più **uno nuovo**, una prova degli AirPods
  che ogni tanto cade da sola per una gara di tempi nel test. Non c'entra con A3 né con
  gli altri lavori: il codice AirPods è uguale a `master`. Riprovata da sola
  passa.
- **Nessuna correzione al codice** è servita.
- Aggiunte le **traduzioni** che mancavano per le frasi nuove della 4.0 in tedesco,
  spagnolo, francese, hindi, portoghese e turco.
- **Privacy del report ZIP: a posto.** Nello ZIP non finiscono token, Client ID, chiave
  di Soloist, email o file della cache; con `endpoint = null` non parte niente in rete.
  Resta un solo rischio voluto: lo screenshot, se la persona lo allega, mostra quello
  che c'è sullo schermo (il foglio lo dice).
- Gli APK di prova `.e4` di telefono e orologio sono pronti, con la stessa firma;
  quello del telefono contiene Soloist.

## Come è stato preparato il worktree

Come in [INTEGRAZIONE-1](INTEGRAZIONE-1.md):

- `local.properties` con il solo `sdk.dir` (ignorato da git).
- Sottomodulo `engine` scaricato al commit registrato `4ee0b3df` (R24), senza modifiche.
- `JAVA_HOME` sul JDK 21 di Android Studio (`C:/Program Files/Android/Android Studio/jbr`),
  solo per il processo della build: serve ai test Robolectric su Android 36.
- Core Rust ristretto a `arm64-v8a,armeabi-v7a`.

## Le corse

| Corsa | Esito | Cosa |
|---|---|---|
| `fy-int2-tutto` | FAIL solo per i rossi del telefono (36 già noti + 1 intermittente) | 27 min 38 s di esecuzione dopo 196 s di coda, picco di RAM 6,8 GB. Con `--continue -Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a`: `:app:assembleDebug :wear:assembleDebug :wear-protocol:test :soloist:testDebugUnitTest :core:testDebugUnitTest :wear:testDebugUnitTest :app:testDebugUnitTest`. Tutto compilato: Kotlin, core Rust per due ABI, C di Soloist, due APK. Comprende già le traduzioni nuove. |
| `fy-int2-airpods` | PASS | 65 s dopo 94 s di coda. Solo `AirPodsTileObservationTest`, per capire il rosso nuovo: 7 su 7 verdi, compreso quello caduto nella corsa grande. |

### Test, modulo per modulo (`fy-int2-tutto`)

| Modulo | Test | Rossi |
|---|---|---|
| `:app` (telefono) | 2.377 | 37: i 36 già rossi sulla base e 1 intermittente (sotto) |
| `:core` | 58 | 0 |
| `:wear` (orologio) | 201 | 0 |
| `:wear-protocol` | 95 | 0 |
| `:soloist` | 75 | 0 |

Rispetto all'integrazione 1 (2.373 test sul telefono) i 4 test in più sono quelli di A3:
`ProblemReportsUiTest` (1) e `PlayerPreviousTest` (3, C20), e passano. Passano anche le
prove di W1a e W1b (`C15PausedSkipTest`, `C18KeyRefusedTest`, `WatchAuthTest`
sull'orologio, …) e le «tre differenze» dell'engine (`I5VolumeDispatchTest`,
`ListeningStatsPageTest`, `AirPodsC4MainPageTest`).

## I rossi

### C'erano già (36)

Sono gli stessi 36 della tabella «Prove già rosse sulla base 3.0.6» in
[`engine/INTEGRAZIONE.md`](engine/INTEGRAZIONE.md) e di [INTEGRAZIONE-1](INTEGRAZIONE-1.md),
con lo stesso errore nello stesso punto: libreria e download (3), player (5), schermate
Spotify (7), catture di schermata (18), account e orologio (3).

### Nuovo (1): `AirPodsTileObservationTest.listeningSurvivesSilenceAsNotConfirmedWithoutLosingTheTile`

- **Errore**: `expected:<NOT_CONFIRMED> but was:<null>` alla riga 95.
- **Non è un problema d'integrazione.** Nessun lavoro 4.0 tocca gli AirPods:
  `git diff 215d59aa HEAD` su `app/src/main/java/dev/lelonio/square/airpods` e sui loro
  test è vuoto. Il test era verde nell'integrazione 1 e nella corsa R24 di A3.
- **Causa**: una gara di tempi nel test. `AirPodsRepository` scrive il comando su
  `Dispatchers.IO`, cioè su un filo vero, e arma la scadenza di 5 s solo quando il
  comando risulta inviato (`SENT`, riga 516). Il test fa scorrere subito 5 s di tempo
  finto (`timers.advanceTimeBy(5_000)`, riga 93) **senza aspettare `SENT`**, a differenza
  della prova accanto (riga 83). Se il PC è carico e la scrittura arriva dopo, la
  scadenza viene armata oltre il tempo già fatto scorrere e non scatta mai.
- **Cosa fare** (non fatto qui, è fuori dai confini di questa verifica): nel test,
  aspettare `DesiredStatus.SENT` prima di `advanceTimeBy`, come fa
  `listeningSurvivesPendingAndMatchingRxWithoutReopen`.

## Controlli statici sugli incroci

- File toccati sia da A3 sia dagli altri lavori: `app/build.gradle.kts`,
  `settings.gradle.kts`, `SquareApplication.kt`, `values/strings.xml`,
  `values-it/strings.xml`. Nell'unione non si è perso niente: `:soloist` e i moduli
  `engine-feedback` ed `engine-diagnostics` sono tutti inclusi, le varianti `.e4` ci
  sono, la diagnostica e il Laboratorio di A3 stanno accanto a `onPlaybackRefused` di
  W1a, le frasi `playback_refused*` di W1a accanto a `library_layout_*` di A3.
- C20 (`PlayerState.kt`, `PlayerScreen.kt`, `FloatingMiniPlayer.kt`) non incrocia W1a,
  che lavora in `PlaybackService` e nel core: le prove di entrambi passano.

## Traduzioni aggiunte

Le frasi nuove della 4.0 esistevano solo in inglese e italiano. Aggiunte in `values-de`,
`-es`, `-fr`, `-hi`, `-pt`, `-tr`, con il tono già usato in ogni lingua (il «tu» in tedesco,
spagnolo e turco; la forma di cortesia in francese e hindi; «você» in portoghese
brasiliano):

| File | Frasi | Da chi |
|---|---|---|
| `app/.../strings_diagnostics.xml` (nuovo per lingua) | 9: sottotitolo e tasto dello ZIP, «scegli dove salvarlo», le sei frasi della diagnostica locale | A3 |
| `app/.../strings.xml` | 2: `library_layout_grid`, `library_layout_list` (Griglia, Elenco) | A3 |
| `app/.../strings_engine_test.xml`, `wear/.../strings_engine_test.xml` (nuovi) | 1 + 1: il nome della copia di prova (`Fluidify E4 Test`, `Prueba`, `Essai`, `टेस्ट`, `Teste`, `Deneme`) | engine (A1) |

In tutto 13 frasi per lingua, 78 righe. Le frasi di W1a (`playback_refused*`) e di
Soloist (`strings_soloist.xml`) erano già tradotte. Gli APK le contengono: l'etichetta
dell'app è giusta in tutte le otto lingue.

Resta un arretrato **più vecchio della 4.0**, già su `master`: 138 frasi del telefono
(AirPods, `product_ui_polish.xml`, `workflow_i03`…`i14`, `workflow_root.xml`) e 12
dell'orologio (`workflow_i15.xml`) esistono solo in inglese e italiano. Non è stato
toccato qui.

## Privacy del report ZIP

Letto `ProblemReports.kt`, il cablaggio in `SquareApplication.kt`, `SquareApp.kt`,
`SettingsScreen.kt`, e il codice dell'engine (`engine-feedback`:
`FluidFeedback.kt`, `FluidFeedbackFile.kt`, `FeedbackDiagnostics.kt`;
`engine-diagnostics`: `FluidDiagnostics.kt`), con le schede `feedback.md` e
`diagnostics.md`.

**Cosa passa l'app all'engine**: solo il nome dell'app
(`FluidFeedbackConfig(appName)`, senza `github`), il Laboratorio (oggi vuoto) e le
etichette. La diagnostica è `FluidDiagnosticsConfig(appName, endpoint = null)`, spenta
di serie (`setConsent(false)` alla prima installazione).

**Cosa c'è nello ZIP** (`FluidFeedbackFile.entries`): `LEGGIMI.txt`, `segnalazione.json`,
lo screenshot (solo se la persona lo allega) e `registro.txt` (solo se il registro ha
righe).

| Dato | Nello ZIP? | Perché |
|---|---|---|
| Token e `credentials.json` di Spotify | No | L'engine non legge file dell'app; il registro `FluidLog` in Fluidify è vuoto (nessuno ci scrive: né l'app né l'engine), e comunque esce filtrato da `FluidPrivacyScrubber` |
| Client ID dell'app Spotify della persona | No | Come sopra; non è fra i dati raccolti |
| Chiave di Soloist | No | Come sopra |
| Email o nome dell'account | No | Non sono fra i dati raccolti. La frase scritta dalla persona e il nome per i ringraziamenti passano dal filtro, che toglie le email |
| File della cache | No | Lo ZIP si scrive in `cache/fluid-share/`, l'unica cartella esposta dal `FileProvider` (`dev.pampa.fluidify.e4.fluid.share`, non esportato), e contiene solo le quattro voci sopra |
| Arresti | Solo ora, tipo dell'eccezione e prima riga del codice dell'app | Mai il messaggio dell'eccezione |
| Telefono e app | Versione, pacchetto, modello, Android, lingua, schermo, aspetto | Si può spegnere con «L'app e il telefono» |

**Issue su GitHub**: non c'è. Senza `github` nella configurazione il foglio non la
offre (lo verifica anche `ProblemReportsUiTest`), e senza quella strada non si apre il
browser né si copia lo screenshot in Download.

**Rete con `endpoint = null`**: l'unica connessione di `engine-diagnostics` è
`transport.post` in `FluidDiagnostics.send`, e prima c'è il controllo
`consent != Granted || config.endpoint == null → NotAllowed` (righe 236 e 244); anche il
tasto «Invia» della pagina dei dati compare solo con un indirizzo (`FluidDiagnosticsUi.kt`,
riga 412). Con la raccolta accesa i rapporti restano in `noBackupFilesDir/fluid-diagnostics/`.

**Il solo rischio rimasto, voluto**: lo screenshot non si può filtrare. Se la persona
cattura le Impostazioni, si vedono il nome dell'account Spotify e le prime 8 cifre del
Client ID (`SettingsScreen.kt:345`); se cattura la configurazione della Web API, il
Client ID intero (`WebApiSetup.kt:100`). Il foglio dell'engine avvisa che lo screenshot
può mostrare dati personali e offre il pennarello per coprirli; lo screenshot entra solo
se la persona lo allega, e si vede nell'anteprima di quello che parte. Nessuna
correzione fatta.

## Gli APK

| | Percorso | Dimensione | SHA-256 del file |
|---|---|---|---|
| Telefono | `D:\t3-worktrees\Fluidify\t3-fe5599d8-262cb6de4153cac9\app\build\outputs\apk\debug\app-debug.apk` | 63,9 MB | `41eba176…f62c87` |
| Orologio | `D:\t3-worktrees\Fluidify\t3-fe5599d8-262cb6de4153cac9\wear\build\outputs\apk\debug\wear-debug.apk` | 148,7 MB | `dd154939…8f3e` |

Verifiche con `aapt2` e `apksigner` della build-tools 37.0.0:

- **Pacchetto**: entrambi `dev.pampa.fluidify.e4`, versione `2.1.0-beta.7` (31), nome
  «Fluidify E4 Test» («Fluidify E4 Prova» in italiano, tradotto nelle altre lingue).
- **Firma**: stesso certificato su entrambi, SHA-256
  `d7a409a3686ee645449d08741e8015af3f2fef436058167b0b86b6003e12497e` (la firma di
  debug del PC). Non è la firma di rilascio: quella la fa l'orchestratore.
- **Manifest**: nessun filtro per `spotify:`, `open.spotify.com` o `link.tospotify.com`
  su telefono e orologio (gli unici schemi sono `wear` e `content`). Il provider dello
  ZIP ha l'autorità propria `dev.pampa.fluidify.e4.fluid.share`.
- **Soloist dentro** (`-Pfluidify.soloist=true`): in `lib/arm64-v8a/` del telefono le 12
  librerie `libsqatomic`, `libsqaudit`, `libsqc`, `libsqdl`, `libsqgcc`, `libsqguard`,
  `libsqlaunch`, `libsqld`, `libsqm`, `libsqpthread`, `libsqpulse`, `libsqrt`, più il
  core `libsquarecore.so`.
- **Core nativo**: telefono `arm64-v8a`; orologio `arm64-v8a` e `armeabi-v7a`. Questi APK
  vanno sui dispositivi, non su un emulatore.

## Commit

- `5fe1312f` Traduce le frasi nuove della 4.0 in tedesco, spagnolo, francese, hindi,
  portoghese e turco.
- Questo resoconto.

## Cosa resta

- Le prove sui dispositivi con la lista unica [PROVE-E4](engine/PROVE-E4.md), con la
  build firmata che fa l'orchestratore.
- Il test AirPods intermittente: aspettare `SENT` prima di far scorrere il tempo.
- I 36 rossi della base 3.0.6, da sistemare a parte.
- L'arretrato di traduzioni più vecchio della 4.0 (150 frasi per lingua fra telefono e
  orologio).
