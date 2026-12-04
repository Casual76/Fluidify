# Riproduzione e Connect: le ultime voci della 4.0

Ramo `t3/fluidify-riproduzione`, partito da `e71fadfb` (`t3/fluidify-4`, engine R25
`8bf1265d`). Lavoro del 4 dicembre 2026. Abbreviazioni: `P/` =
`app/src/main/java/dev/lelonio/square/playback/`, `C/` =
`core/src/main/java/dev/lelonio/square/playback/`, `K/` =
`soloist/src/main/java/dev/lelonio/square/playback/soloist/`, `W/` =
`wear/src/main/java/dev/pampa/fluidify/wear/`.

## In breve, per Alessio

| Voce | Cosa vedi | Esito |
|---|---|---|
| **R10** | Interruttore «Continua a suonare se chiudi l'app», **spento di serie** | **fatta** |
| **R12** | Con la musica su un altro dispositivo, i tasti del volume del telefono muovono quel dispositivo | **fatta** |
| **R13** | In Spotify il telefono si chiama «<telefono> (Fluidify)»; la copia di prova «(Fluidify prova)» | **fatta**, anche per l'orologio |
| **C25** | Il tasto delle cuffie fa ripartire la musica anche ad app chiusa | **fatta** |
| **C26** | Dopo «suona qui» la canzone scelta parte davvero | **fatta**, adattata |
| **Soloist subito** | Se Soloist diventa pronto mentre suona una coda, la stessa coda passa subito a Soloist | **fatta**, con un difetto trovato e corretto |
| **C18 orologio** | L'orologio dice «Spotify non permette i brani», come il telefono | **fatta** |
| **C24** | Media3 1.11.1 (Android 17 che chiudeva l'app) | **fatta**: 3 ritocchi al codice, nessun rosso |

Chi non usa Soloist vede solo R10 (spento), R12, R13, C25, C26 e C24. Niente pubblicato,
`master` non toccato.

## Le voci

### R10 — continua a suonare se chiudi l'app — fatta

- **Da**: Square `951f8bf1` (Lelonio).
- **Cosa cambia**: Impostazioni → Riproduzione, nuova riga «Continua a suonare se chiudi
  l'app», **spenta di serie**, con la spiegazione «Togliendo Fluidify dalle app recenti la
  musica va avanti. Dalla notifica si ferma come sempre.»
  - **spenta**: come prima, togliere Fluidify dalle recenti ferma la musica;
  - **accesa**: se qualcosa suona (o sta per partire dopo un salto), il servizio resta e la
    musica va avanti. Vale per librespot, i file del telefono, i video e Soloist. Dalla
    notifica si ferma. In pausa, togliere l'app la chiude come prima.
- **File**: `app/…/data/PreferencesStore.kt` (`keepPlayingOnClose`), `P/KeepPlayingOnClose.kt`
  (la regola), `P/PlaybackService.kt` (`onTaskRemoved`), `app/…/ui/settings/SettingsScreen.kt`
  (la riga), `app/src/main/res/values*/strings_riproduzione.xml` (8 lingue).
- **Test**: `KeepPlayingOnCloseTest` (4: spento di serie e ricordato, spento ferma, acceso
  continua anche durante un caricamento, in pausa ferma).
- **Con Soloist**: acceso l'interruttore, Soloist continua ad app chiusa; spento, si ferma
  come prima (prova B22).

### R12 — tasti del volume per il dispositivo che suona altrove — fatta

- **Da**: Square `6de91320`, la parte sul volume.
- **Cosa cambia**: quando la musica suona su un altro dispositivo (il PC, una cassa), il
  player di librespot dice ad Android che la riproduzione è **remota**. I tasti del volume
  e il pannello del volume del telefono muovono il volume di quel dispositivo, a 16 passi
  come l'app Spotify. Il valore appare subito e dopo 2 secondi si torna a quello che dice
  l'account.
- **Restano al volume di Android**:
  - la musica su questo telefono;
  - l'ultimo brano dell'account quando nessuno suona;
  - un dispositivo che non pubblica il volume;
  - **il dispositivo di Soloist**, che è questo telefono. Vale la regola già scelta: il
    volume di Soloist è quello di Android, mai i campioni (S3–S5).
- **Con Soloist davanti** non cambia niente: se la musica passa a un altro dispositivo, dopo
  1,5 s il servizio rimette davanti librespot (S5), che ora prende i tasti per quel
  dispositivo.
- **File**: `C/LibrespotPlayer.kt` (`remoteState`, `handleSet/Increase/DecreaseDeviceVolume`),
  `C/LibrespotConnect.kt` (passi e attese).
- **Test**: `R12RemoteVolumeKeysTest` (6: tasti al PC, ritorno al valore dell'account,
  Soloist resta di Android, dispositivo senza volume, telefono e ultimo brano, passi ↔ valore).

### R13 — «<telefono> (Fluidify)» in Connect — fatta

- **Da**: Square `cec76126` e `6de91320`.
- **Cosa cambia**: il dispositivo di librespot non si chiama più col solo modello
  («SM-S931B», che può essere anche il nome dell'app Spotify sullo stesso telefono). Ora è
  «Galaxy S25 (Fluidify)»: il nome del telefono, lo stesso che usa Soloist
  («Galaxy S25 · Soloist (Fluidify)»). Così si vedono due player dello stesso telefono,
  distinguibili.
- **Copia di prova `.e4`**: «Galaxy S25 (Fluidify prova)» e «… · Soloist (Fluidify prova)»,
  come già faceva Soloist: sull'account si distingue dall'app vera.
- **Anche**:
  - l'orologio quando suona da solo: «Galaxy Watch7 (Fluidify)» / «(Fluidify prova)»;
  - la riga «Dispositivo Connect» delle impostazioni;
  - la riga del telefono nell'elenco dei dispositivi dell'orologio.
- **Nota**: il «nome del telefono» è quello delle impostazioni di Android (Info sul
  telefono), se non c'è il modello. È lo stesso che Spotify vede già da Soloist.
- **File**: `P/ConnectName.kt`, `P/PlaybackService.kt`, `app/…/ui/SquareApp.kt` (una riga),
  `app/…/wear/WearRpcHandler.kt` (una riga), `W/standalone/WatchName.kt`, `WatchEngine.kt`,
  `LocalControls.kt`.
- **Test**: `ConnectNameTest` (4), `WatchNameTest` (+1).

### C25 — tasto delle cuffie ad app chiusa — fatta

- **Da**: Square `ab60ac26`.
- **Il difetto c'era?** Sì, nel manifest: il tasto multimediale era dichiarato solo sul
  servizio, e Android non avvia più un servizio dallo sfondo. Ad app chiusa il tasto delle
  cuffie o dell'auto non faceva niente. La categoria `APP_MUSIC` e la ripresa
  (`onPlaybackResumption` in `MediaBrowseTree`) c'erano già.
- **Cosa cambia**: c'è il ricevitore di Media3 (`androidx.media3.session.MediaButtonReceiver`),
  che avvia il servizio in primo piano col tasto. Il servizio riprende la coda salvata dal
  punto in cui era.
- **AirPods**: ad app aperta i tasti vanno alla sessione come prima, e il ponte AirPods coi
  suoi gesti non cambia. Ad app chiusa un tocco sullo stelo arriva ad Android come tasto
  play, e ora fa ripartire la musica.
- **Controllo del manifest**: il ricevitore è aggiunto ai due elenchi
  (`app/manifest-baseline/release.txt` e `release-soloist.txt`).
- **File**: `app/src/main/AndroidManifest.xml`, i due elenchi.
- **Test**: `C25MediaButtonReceiverTest` (2: il tasto arriva al ricevitore di Media3, che
  ha un solo servizio da avviare).

### C26 — coda rifiutata subito dopo «suona qui» — fatta, adattata

- **Da**: Square `b4a7d7b9`.
- **Il difetto c'era?** Sì, in un'altra forma. Prendere la musica da un altro dispositivo
  è un'«attivazione», che il motore gestisce nel suo ciclo. Una coda caricata in pausa un
  attimo prima viene rifiutata («another device has playback», `engine::load_queue`). Poi
  il play arrivava al motore da solo, sul brano di prima: la canzone scelta non partiva.
  Succede dopo «suona qui» e dopo un brano di Soloist.
- **Cosa cambia**:
  1. dopo la presa, il caricamento aspetta che il telefono sia attivo, fino a 1,5 s, come
     Square. Square dorme sul thread del motore; in Fluidify il caricamento è sul thread
     principale, quindi la domanda si ripete ogni 25 ms senza bloccare niente. Un play
     premuto nel frattempo parte con la coda;
  2. **in più**: un caricamento rifiutato segna la coda come «mai vista», così il play dopo
     la ripassa al motore invece di suonare il brano di prima.
- **File**: `C/LibrespotPlayer.kt` (`afterTakeOver`, `handleSetMediaItems`, `pushQueue`).
- **Test**: `C26TakeOverLoadTest` (4: aspetta l'attivazione, il play intanto parte con la
  coda, mai attivo → rifiutata e poi ripassata al play, senza presa nessuna attesa).

### Soloist che subentra subito — fatta

- **Decisione di Alessio** (4/12): «quando si attiva Soloist viene ricaricata la stessa
  coda, ma il punto non importa». `SoloistLink.TAKEOVER = AT_ONCE`.
- **Cosa succede**: se Soloist diventa pronto mentre una coda **suona** su librespot, la
  stessa coda (brano corrente compreso) passa subito a Soloist, dal punto salvato. librespot
  continua finché Soloist non si sente, poi sfuma in 400 ms (S4).
- **Difetto trovato e corretto**: il codice del passaggio subito, mai provato, non
  funzionava. La coda arrivava a Soloist in pausa e nessuno dava il play: librespot suonava
  ancora 8 secondi e poi sfumava nel silenzio. Ora `takeOverPlayingQueue` salva la coda,
  mette davanti Soloist e dà il play, in quest'ordine.
- **Restano su librespot** (`TakeoverState`, `SoloistTakeover.movesNow`):
  - una coda **in pausa**: aspetta la coda dopo, come prima (vedi domande);
  - librespot che mostra un altro dispositivo o l'ultimo brano dell'account;
  - l'account che suona su un altro dispositivo (spostarla lo toglierebbe da lì);
  - un brano scaricato, un file del telefono, niente rete (le regole di S4);
  - un file del telefono o un video davanti.
- **Buchi e doppio suono**: quando Soloist chiede l'audio, Android toglie l'audio a librespot,
  che si mette in pausa. Il silenzio è il tempo che Soloist impiega a partire (di solito 1–2
  secondi), come per una coda nuova avviata con Soloist pronto. Doppio suono: solo la
  sfumatura di 400 ms, se librespot suona ancora. Da misurare sul telefono (B27).
- **File**: `K/SoloistConnect.kt` (`TakeoverState`, `movesNow`, `takeOverPlayingQueue`),
  `P/SoloistLink.kt`, `P/PlaybackService.kt`, `C/LibrespotPlayer.kt` (`isMirroring`).
- **Test**: `SoloistTakeoverTest` (5: passa subito; i 6 casi in cui resta; ordine salva →
  davanti → play; niente play se Soloist non è davanti; a Soloist va un solo «play» con la
  stessa coda, lo stesso brano e lo stesso punto).

### C18 sull'orologio — fatta

- **Decisione di Alessio** (4/12): sì.
- **Cosa cambia**: quando l'orologio suona da solo e Spotify rifiuta le chiavi, l'orologio
  mostra un avviso breve, **una volta per serie** (la regola è già nel player, W1a). Se
  l'app dell'orologio non è davanti, l'avviso diventa la notifica silenziosa degli errori,
  che sparisce da sola dopo 2 minuti.
- **Le frasi**: le stesse del telefono, più corte:
  - «Spotify al momento non permette di riprodurre i brani. Riprova tra qualche minuto.»;
  - «Spotify non permette a questo account di riprodurre brani in app come Fluidify. Con
    un altro account Premium potrebbe funzionare.»
  
  In 8 lingue.
- **File**: `W/WearApp.kt` (`onPlaybackRefused`), `W/standalone/LocalControls.kt`,
  `W/playback/ActivePlayback.kt` (codici), `W/ui/common/ErrorMessages.kt`,
  `wear/src/main/res/values*/strings_riproduzione.xml`.
- **Test**: `C18WatchNoticeTest` (2: codici e frasi, e le frasi in tutte le 8 lingue).

### C24 — Media3 da 1.5.1 a 1.11.1

- **Da**: Square `0609414d`. Il motivo (Square #28): su Android 17, dopo aver tolto l'app
  dalle recenti, il sistema riavviava il servizio per la scheda di ripresa dei controlli
  multimediali, in pausa e senza niente da mostrare, e dopo 40 secondi chiudeva l'app con
  `ForegroundServiceDidNotStartInTimeException`. Media3 1.10 riconosce quell'avvio, e 1.9
  dice alla sessione quando una richiesta di ripresa chiede solo cosa c'è da riprendere.
  Il S25 di Alessio è su Android 17.
- **Le note di Media3 lette** (1.6 → 1.11.1), con quello che tocca Fluidify:
  - 1.6: in `onTaskRemoved` va usato `pauseAllPlayersAndStopSelf()` — Fluidify lo usa già;
  - 1.9: `minSdk` 23 (Fluidify 26); `onPlaybackResumption` con `isForPlayback`; ExoPlayer
    tiene un wake lock da sé (il permesso c'è);
  - 1.10: `MediaNotification.Provider` ha un metodo nuovo obbligatorio
    (`getNotificationChannelInfo`); i servizi di sessione diventano `LifecycleService`;
  - 1.11: il fornitore dell'`AudioTrack` riceve anche un `Context`; `onConnect` di serie
    dà ai controller «non fidati» solo la lettura; i metodi della sessione vanno sul thread
    dell'app; nuovo buffer PCM fisso di 500 ms; nessuna API usata da Fluidify tolta.
- **Cosa è cambiato nel codice**:
  - `gradle/libs.versions.toml`: `media3 = "1.11.1"` (tutti i moduli: common, session,
    exoplayer, dash, ui);
  - `P/LocalPlayerFactory.kt`: il fornitore dell'`AudioTrack` (file del telefono, video,
    AirPods) passa il nuovo `Context`;
  - `P/WatchAwareNotificationProvider.kt`: `getNotificationChannelInfo()` dal fornitore di
    Media3, come il resto;
  - `P/MediaBrowseTree.kt`: `onPlaybackResumption(…, isForPlayback)`. Quando il sistema
    chiede solo cosa c'è da riprendere, risponde con la coda salvata senza cambiare player
    né annullare una scelta in corso; per suonare, la strada di prima.
- **Cosa non è cambiato, guardato**:
  - `LibrespotPlayer`, `SoloistPlayer`, il lettore-specchio dell'orologio (tutti
    `SimpleBasePlayer`) e i `ForwardingPlayer` (AirPods, I05) compilano senza ritocchi.
    `mute()`/`unmute()` nuovi li dà `SimpleBasePlayer`;
  - la sessione del telefono ha il suo `onConnect`, che dà i comandi a tutti come prima
    (Android Auto, orologio, Bluetooth);
  - le sessioni dell'orologio (`WatchPlaybackService`, `MirrorNowPlaying`) usano
    l'`onConnect` di serie di Media3 1.11. Bluetooth, i controlli di sistema e l'app stessa
    sono «fidati» e restano liberi. Un'app estranea che volesse comandare l'orologio ora
    può solo leggere: più sicuro. Va guardato sull'orologio (A20).
- **Test**: 4 test usavano la firma vecchia di `createTestOnlyControllerInfo` (un argomento in
  più in 1.11); la prova che fissa la versione di Media3 per il sink degli AirPods passa a
  «1.11.1». Poi tutti i test dei 5 moduli verdi (`fy-rip-tutto`).
- **Manifest**: Media3 1.11 aggiunge `BluetoothValidationActivity` (esportata solo per il
  Bluetooth di sistema, `BLUETOOTH_PRIVILEGED`, senza schermata): serve al Bluetooth di Android
  16 e 17 per elencare i player. Accettata nei due elenchi della `release`, con la spiegazione.
- **Non fermato a una versione intermedia**: l'aggiornamento è andato liscio, non è servito.

## Le corse

| Corsa | Esito | Cosa |
|---|---|---|
| `fy-rip-r10-r13` | FAIL in 232 s | `:core` tutto e `WatchNameTest` verdi; i test dell'app non compilavano (costanti nel `companion` privato di `LibrespotPlayer`; la C26 a metà mentre compilava). Corretto in `c71875a0` |
| `fy-rip-fino-6` | PASS in 124 s | `:soloist` `SoloistTakeoverTest` 5, `SoloistConnectTest` 10, `SoloistQueueTest` 9; app `KeepPlayingOnCloseTest` 4, `R12RemoteVolumeKeysTest` 6, `ConnectNameTest` 4, `C26TakeOverLoadTest` 4, `C25MediaButtonReceiverTest` 2, `C15PausedSkipTest` 9, `I04PlaybackIntentRegressionTest` 25, `OwnedNativeRestoreIntegrationTest` 8: tutti verdi |
| `fy-rip-media3-compila` | FAIL in 105 s | prima prova con Media3 1.11.1 e Soloist: `:core`, `:soloist` e l'orologio compilano (anche i test); nell'app 2 errori (`LocalPlayerFactory`, `WatchAwareNotificationProvider`); `C18WatchNoticeTest` a sdk 35, sotto il minimo dell'orologio (36) |
| `fy-rip-media3-b` | FAIL in 168 s | l'app compila; 4 test usavano la firma vecchia di `createTestOnlyControllerInfo` |
| `fy-rip-media3-c` | FAIL in 180 s | `C18WatchNoticeTest` 2 verdi; nell'app 239 test di `playback.*`, 1 rosso: la prova che fissa la versione di Media3 per il sink degli AirPods («1.5.1»), aggiornata a 1.11.1 |
| `fy-rip-tutto` | FAIL solo per il controllo del manifest | 26 min 27 s, picco di RAM 7,3 GB. Con `--continue -Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a`: `:app:assembleDebug :wear:assembleDebug :app:checkReleaseManifestComponents :wear-protocol:test :soloist:testDebugUnitTest :core:testDebugUnitTest :wear:testDebugUnitTest :app:testDebugUnitTest`. **Test: 0 rossi** — telefono 2.514, `:core` 62, `:soloist` 150, orologio 205, protocollo dell'orologio 97. Core Rust per due ABI, C di Soloist, i due APK. Il controllo del manifest della `release` si è fermato su un'attività nuova di Media3 1.11 (`BluetoothValidationActivity`), guardata e accettata negli elenchi (`db76075b`) |
| `fy-rip-manifest-con` | PASS in 21 s | **con** Soloist: `:app:checkReleaseManifestComponents` sull'elenco `release-soloist.txt` aggiornato |
| `fy-rip-senza-soloist` | PASS in 62 s | **senza** Soloist: `:app:checkReleaseManifestComponents` sull'elenco `release.txt`; l'app ricompilata col lettore vuoto (main e test); 33 test in 7 classi (`C25MediaButtonReceiverTest`, `ConnectNameTest`, `KeepPlayingOnCloseTest`, `R12RemoteVolumeKeysTest`, `C26TakeOverLoadTest`, `FluidifyExperimentsTest`, `MediaBrowseTreeTrustTest`), 0 rossi. Due filtri non hanno trovato la classe (pacchetto diverso: `SoloistUiTest`, `AirPodsFocusAndPinnedSinkTest`), che però erano verdi nella corsa completa |

**Riassunto delle corse**: nella corsa completa con Soloist tutti i test dei 5 moduli sono verdi
(3.028 in tutto); il controllo del manifest della `release` è verde con e senza Soloist.

## Gli APK

Dalla corsa `fy-rip-tutto`, con Soloist e il core Rust `arm64-v8a` + `armeabi-v7a`, firmati con la
chiave di **debug** del PC (come nelle integrazioni):

| APK | Percorso | Pacchetto |
|---|---|---|
| Telefono | `D:\t3-worktrees\Fluidify\t3-2aa84946-42307e8ba6677185\app\build\outputs\apk\debug\app-debug.apk` (65 MB) | `dev.pampa.fluidify.e4`, 2.1.0-beta.7 (31), «Fluidify E4 Test»; 12 librerie di Soloist più il core |
| Orologio | `D:\t3-worktrees\Fluidify\t3-2aa84946-42307e8ba6677185\wear\build\outputs\apk\debug\wear-debug.apk` (149 MB) | `dev.pampa.fluidify.e4`, stesso certificato |

Controlli (`aapt2`, `apksigner` del Build Tools 37): stesso certificato sui due APK (SHA-256
`d7a409a3…12497e`); nessun filtro per i link di Spotify; nel manifest il ricevitore dei tasti
(C25) e l'attività Bluetooth di Media3.

## Richieste all'engine

Nessuna: niente FY nuove.

## Prove sul telefono

Aggiunte a [PROVE-SESSIONE.md](../PROVE-SESSIONE.md): **A14–A20** nel blocco A (senza
Soloist, circa 1 h 15 min) e **B27–B30** nel blocco B (Soloist, circa 30 min).

## Domande per Alessio

1. **Coda in pausa quando Soloist diventa pronto** (per esempio all'apertura dell'app, con
   la coda di ieri in pausa): ora resta su librespot finché non avvii una coda nuova, e il
   play la fa suonare con librespot. Va bene, o vuoi che passi a Soloist anche lei? Allora
   al primo play suonerebbe Soloist.
2. **Nome in Connect**: ora è il nome del telefono che hai scelto in Android (per esempio
   «Galaxy S25 di Alessio (Fluidify)»), lo stesso che Spotify vede già da Soloist. Va bene,
   o preferisci il modello («Galaxy S25 (Fluidify)») anche se hai dato un nome al telefono?
