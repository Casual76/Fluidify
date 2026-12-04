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
| **R13** | In Spotify il telefono si chiama «Galaxy S25 (Fluidify)». La copia di prova dice «Galaxy S25 (Fluidify prova)» | **fatta**, anche per l’orologio |
| **C25** | Il tasto delle cuffie fa ripartire la musica anche ad app chiusa | **fatta** |
| **C26** | Dopo «suona qui» la canzone scelta parte davvero | **fatta**, adattata |
| **Soloist subito** | Quando Soloist è pronto, prende la coda del telefono anche in pausa | **fatta**, con conferma dell’audio prima della sfumatura |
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
  - **accesa**: se il telefono suona o ha già accettato il play durante un caricamento,
    il servizio resta e la musica va avanti. Vale per librespot, i file del telefono, i video e Soloist. Dalla
    notifica si ferma. In pausa o con il telefono che mostra un altro dispositivo,
    togliere l’app chiude il servizio.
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

### R13 — Il nome commerciale del modello in Connect — fatta

- Il telefono di Alessio compare come «Galaxy S25 (Fluidify)» con librespot e
  «Galaxy S25 · Soloist (Fluidify)» con Soloist. La copia `.e4` usa «(Fluidify prova)»
  in entrambi i nomi.
- La riga «Dispositivo Connect» nelle impostazioni e la riga del telefono vista
  dall’orologio mostrano «Galaxy S25 (Fluidify)» con il suffisso della copia in uso.
  Quando l’orologio suona da solo, compare come «Galaxy Watch7 (Fluidify)» o
  «Galaxy Watch7 (Fluidify prova)».
- Un elenco nell’app riconosce le varianti di paese dei Samsung Galaxy recenti.
  Per esempio, `SM-S931B`, `SM-S931U` e `SM-S931N` danno tutti «Galaxy S25».
  Il nome già leggibile di un Pixel e i codici sconosciuti si usano come li dà Android.
  Connect usa il modello di fabbrica ed esclude il nome personale impostato in Android.
  [Catalogo dei modelli Google Play](https://storage.googleapis.com/play_public/supported_devices.html)
- `ConnectNameTest`, `WatchNameTest` e `SoloistPolicyTest` verificano i codici del Galaxy S25,
  del Tab S9 (`SM-X710` Wi-Fi e `SM-X716B` 5G) e del Watch7 (`SM-L300`, `SM-L310`
  e le varianti LTE), i suffissi, il codice sconosciuto e il limite di 64 caratteri.

### C25 — tasto delle cuffie ad app chiusa — fatta

- **Da**: Square `ab60ac26`.
- **Il difetto c'era?** Sì, nel manifest: il tasto multimediale era dichiarato solo sul
  servizio, e Android non avvia più un servizio dallo sfondo. Ad app chiusa il tasto delle
  cuffie o dell'auto non faceva niente. La categoria `APP_MUSIC` e la ripresa
  (`onPlaybackResumption` in `MediaBrowseTree`) c'erano già.
- Il ricevitore di Fluidify estende quello di Media3. Avvia il servizio in primo piano se
  c’è una coda salvata e l’account locale può accedervi. Il servizio riprende dal punto
  salvato e soddisfa subito la richiesta di primo piano di Android anche se il primo accesso
  a Spotify poi fallisce.
- **AirPods**: ad app aperta i tasti vanno alla sessione come prima, e il ponte AirPods coi
  suoi gesti non cambia. Ad app chiusa un tocco sullo stelo arriva ad Android come tasto
  play, e ora fa ripartire la musica.
- **Controllo del manifest**: il ricevitore è aggiunto ai due elenchi
  (`app/manifest-baseline/release.txt` e `release-soloist.txt`).
- **File**: `app/src/main/AndroidManifest.xml`, i due elenchi.
- **Test**: `C25MediaButtonReceiverTest` verifica il manifest e l’avvio condizionato.
  `PlaybackServiceReviewTest` verifica la revoca dell’accesso fra ricezione e avvio.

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

### Soloist che subentra subito

Quando Soloist è pronto, il servizio rilegge la coda locale e l’ultima intenzione mentre
ha il blocco del cambio di motore. Librespot continua a rispondere durante il tentativo.
Soloist prende la coda quando conferma lo stesso brano e l’uscita audio. Se entro 8 secondi
non arriva l’audio, il tentativo termina e librespot rimane davanti. Se la coda è in
pausa, Soloist la prende subito in pausa e al primo play riceve una sola richiesta con
la stessa lista. La lista è già nell’ordine di ascolto. Il comando a Spotify evita un
secondo shuffle e conserva la ripetizione.

Restano su librespot una coda di un altro dispositivo, l’ultimo brano dell’account mostrato
da Connect, un brano scaricato e il caso senza rete. I file e i video del telefono mantengono
il proprio lettore.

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
  - la sessione del telefono ammette ai comandi i controller fidati di Media3, Android Auto
    verificato tramite Android e le app firmate con lo stesso certificato. Fluidify sul polso
    passa per il suo ponte con il telefono. Gli altri controller leggono cosa suona;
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

La corsa `fy-rip-rev-con-soloist-finale` ha rigenerato entrambi gli APK con la chiave di
**debug** del PC. Il core Rust è stato compilato per `arm64-v8a` e `armeabi-v7a`. L’APK
del telefono include il core e le librerie Soloist per arm64. Quello dell’orologio
include il core per entrambe le ABI.

| APK | Percorso | Pacchetto |
|---|---|---|
| Telefono | `D:\t3-worktrees\Fluidify\t3-2aa84946-42307e8ba6677185\app\build\outputs\apk\debug\app-debug.apk` (70.252.657 byte) | `dev.pampa.fluidify.e4`, 2.1.0-beta.7 (31), «Fluidify E4 Test»; 12 librerie di Soloist più il core |
| Orologio | `D:\t3-worktrees\Fluidify\t3-2aa84946-42307e8ba6677185\wear\build\outputs\apk\debug\wear-debug.apk` (158.821.649 byte) | `dev.pampa.fluidify.e4`, stesso certificato |

Controllati con `aapt2` e `apksigner` dopo la ricompilazione. Hanno lo stesso pacchetto
`dev.pampa.fluidify.e4`, la stessa versione e lo stesso certificato di debug.

## Richieste all'engine

Nessuna: niente FY nuove.

## Prove sul telefono

Aggiunte a [PROVE-SESSIONE.md](../PROVE-SESSIONE.md): **A14–A20** nel blocco A (senza
Soloist, circa 1 h 30 min) e **B27–B30** nel blocco B (Soloist, circa 35 min). L’interfaccia prosegue da
A21 e B31. La prova del tasto delle cuffie ad app chiusa si fa in A17, anche per il controllo Media3
di A20. Il passaggio da librespot e il tentativo Soloist senza audio sono nello stesso giro B27.

In A16, con la copia `.e4`, cercare «Galaxy S25 (Fluidify prova)» in Spotify, nelle
impostazioni di Fluidify e nell’elenco del polso. Facendo suonare l’orologio da solo,
cercare «Galaxy Watch7 (Fluidify prova)». In B28, cercare «Galaxy S25 · Soloist
(Fluidify prova)» in Spotify.

## Dopo la revisione

La ripresa in pausa e il nome basato sul modello seguono le scelte di Alessio. A14–A20 e
B27–B30 sono aggiornate nel [foglio delle prove](../PROVE-SESSIONE.md). Per le callback e il
primo piano è stato verificato il [sorgente di Media3 1.11.1](https://github.com/androidx/media/tree/1.11.1/libraries/session/src/main/java/androidx/media3/session).

### Revisione Sol

| Punto | Esito e prova |
|---|---|
| 1 · C26, coda vecchia e comandi al PC | Il caricamento ha una generazione e una richiesta pendente. Il play e la pausa vengono letti quando parte il caricamento e lo specchio precedente non può riprendere i comandi durante la presa. `C26TakeOverLoadTest` riproduce anche il play fra l’attivazione e il controllo seguente |
| 2 · Soloist, thread della sfumatura e silenzio | La fine della sfumatura torna sul looper di librespot e controlla chi possiede il player. Il tentativo con una coda che suona aspetta un riscontro dal brano e dall’uscita audio entro 8 secondi. `C26TakeOverLoadTest` verifica il vincolo del looper e `PlaybackServiceReviewTest` esercita conferma e scadenza nel servizio |
| 3 · Soloist, selezione superata | La decisione e la conferma passano dallo stesso blocco dei cambi di motore. Librespot resta al comando durante il tentativo. Pausa, cambio coda e trasferimenti ritirano il tentativo precedente. `PlaybackServiceReviewTest` esercita la pausa seguita da una conferma tardiva. Il trasferimento va ripetuto in B27 |
| 4 · R10, primo caricamento | Il player comunica a Media3 il play già accettato durante il caricamento. `PlaybackServiceReviewTest` chiama `onTaskRemoved` durante il primo caricamento e controlla che il servizio non si fermi |
| 5 · Soloist, ordine dello shuffle | Soloist riceve l’ordine già scelto da librespot, con il brano corrente, il contesto e la ripetizione. `SoloistTakeoverTest` verifica il comando Connect e `PlaybackServiceReviewTest` verifica la lista inviata dal servizio |
| 6 · R12, ritardi e volume assente | Le pressioni in attesa si fondono e ogni invio ricontrolla la destinazione. Il core esporta un valore assente quando il dispositivo non dichiara un volume utilizzabile. `R12RemoteVolumeKeysTest` trattiene un invio e cambia dispositivo prima di liberarlo |
| 7 · C24, lettura dopo logout | La richiesta informativa verifica l’account anche dopo aver letto la coda e lascia il player intatto. `MediaBrowseAccountBoundaryTest` controlla sia la risposta valida sia la revoca durante la richiesta |
| 8 · R13, nome personale nei log | Connect usa sempre il modello e l’avvio nativo registra un messaggio neutro. `ConnectNameTest` e `WatchNameTest` coprono il risultato. Il messaggio nativo è verificato nel sorgente |

### Revisione Muse

| Punto | Esito e prova |
|---|---|
| 1 · Soloist, decisione presa una volta | Il servizio rivaluta alla prontezza di Soloist, ai cambi della coda e del player e agli aggiornamenti di Connect e rete. `PlaybackServiceReviewTest` fa diventare Soloist pronto durante il caricamento e verifica il trasferimento della coda in pausa al termine |
| 2 · Soloist, scadenza | Il servizio conserva il player e l’audio di librespot fino alla conferma. La prova del servizio porta avanti l’orologio di 8 secondi senza audio Soloist |
| 3 · Soloist, pausa o trasferimento | Pausa e trasporto ritirano il tentativo. La scelta del dispositivo aspetta la chiusura del tentativo prima di inoltrare il trasferimento. La prova del servizio copre la pausa e B27 copre la scelta del dispositivo |
| 4 · R10, specchio | `onTaskRemoved` chiude il servizio con la musica su un altro dispositivo. La prova del servizio parte da un vero player in specchio. A14 controlla anche che il PC resti in ascolto |
| 5 · C24, ripresa informativa | Il controllo dell’account è lo stesso della ripresa effettiva. `MediaBrowseAccountBoundaryTest` verifica che la revoca chiuda anche una lettura già in attesa |
| 6 · C24, accesso ai comandi | Media3 decide i controller fidati. Il telefono verifica identità e firma degli altri controller ammessi. `MediaBrowseTreeTrustTest` verifica lettura, comandi, certificato, UID e Android Auto |
| 7 · C25, avvio senza coda o account | Il ricevitore blocca l’avvio a freddo senza coda o account locale. Il servizio prende il primo piano prima di aspettare Spotify, anche se la revoca arriva nel frattempo. `C25MediaButtonReceiverTest` esercita il ricevitore e `PlaybackServiceReviewTest` esercita la revoca fra ricevitore e avvio. Il comportamento di Android resta da verificare in A17 |
| 8 · Orologio e fiducia | L’app sul polso usa il canale Wear Data Layer. Il telefono riceve i comandi in `PhoneWearBridge` e il controller che apre il servizio ha lo stesso UID di Fluidify. L’app autonoma sul polso usa il proprio controller Media3. A20 verifica entrambe le modalità e i controlli Bluetooth e Wear OS |
| 9 · R12, comando mancante | Media3 1.11.1 non definisce `COMMAND_GET_DEVICE_INFO`. Il player pubblica `DeviceInfo` con `COMMAND_GET_DEVICE_VOLUME` e i comandi di variazione con flag. `R12RemoteVolumeKeysTest` legge il tipo remoto e il volume effettivo |
| 10 · Media3, API deprecate | Aggiornati il costruttore della connessione, i pulsanti della sessione, la callback di ripresa e i comandi volume. Il fornitore di AudioTrack e i processori audio restano in [DEBITO.md](../DEBITO.md) |
| 11 · R13, coerenza e caratteri | La riga telefono del polso e il nome di librespot usano lo stesso modello con lo stesso suffisso. Soloist conserva la propria etichetta. `ConnectNameTest` prova il limite con un’emoji composta e `WatchNameTest` imposta un nome personale diverso dal modello |
| 12 · Test di comportamento | Le prove di C26 e R10 partono dal caso del revisore. Le prove del servizio, del ricevitore, del cambio di motore e del volume chiamano il codice di produzione. `C18WatchNoticeTest` resta una prova delle frasi. A19 copre la notifica sul polso |

La prova del revisore sulla base `241fb7af` è partita nella corsa `fy-rip-rev-rosso`.
Due test su sette sono falliti come atteso, C26 e R10. Il test del looper ha confermato
che Media3 respinge il comando dal thread della sfumatura.

Il volume di Connect arriva in un campo numerico del protocollo in cui zero può anche
essere il valore predefinito. Il core usa l’indicazione sulle capacità del dispositivo
per distinguere il volume a zero da un dispositivo che non offre il controllo.


### Corse dopo la revisione

| Corsa | Esito |
|---|---|
| `fy-rip-rev-rosso` | FAIL atteso sulla base. Due regressioni riprodotte su sette prove, prima della correzione |
| `fy-rip-rev-mirati-a` | FAIL in compilazione. Media3 1.11.1 non contiene `COMMAND_GET_DEVICE_INFO` |
| `fy-rip-rev-mirati-b` | FAIL in compilazione del controllo della firma. Corretto l’accesso al contesto |
| `fy-rip-rev-mirati-c` | FAIL nelle prove di autorizzazione e del servizio. Corretto il controllo pacchetto–UID e precisate le condizioni della prova a freddo |
| `fy-rip-rev-mirati-d` | FAIL nella configurazione delle prove Soloist e Wear. Alla prova del servizio mancava il percorso della libreria nativa simulata e il test SDK 36 richiedeva Java 21 |
| `fy-rip-rev-mirati-e` | FAIL nella prova del servizio. La creazione del ponte dell’orologio anticipava il caricamento JNI sul PC e la pulizia del test lasciava una sessione Media3 aperta. Il ponte ora richiama JNI al momento di cancellare un trasferimento e la prova rilascia prima la sessione |
| `fy-rip-rev-servizio` | PASS con Java 21. XML verificati, 23 test senza errori o salti, di cui 8 nel servizio, 10 sui controller, 4 sulla coda Soloist e 1 sul nome dell’orologio |
| `fy-rip-rev-con-soloist` | FAIL. Generati entrambi gli APK, compilato il core Rust su arm64-v8a e armeabi-v7a e passato il manifest. Due fallimenti su 2.535 test del telefono in `I04PlaybackIntentRegressionTest`. Il ramo ora conserva lo stato audio confermato prima della pausa e il caricamento richiesto da un nuovo play. Verdi core 62, Soloist 149, Wear 202 e wear-protocol 97 |
| `fy-rip-rev-sfumature` | PASS. XML verificati, 41 test senza errori o salti. Verdi i 25 casi di play e pausa di I04, gli 8 di C26 e gli 8 del servizio |
| `fy-rip-rev-con-soloist-finale` | PASS in 22 min con Java 21. Entrambi gli APK e il manifest verificati. XML dei cinque moduli, 3.045 test senza errori o salti. Telefono 2.535, core 62, Soloist 149, Wear 202 e wear-protocol 97. Gli esiti Soloist e wear-protocol erano aggiornati per Gradle. Il core Rust era già compilato per le due ABI nella corsa precedente |
| `fy-rip-rev-senza-soloist` | PASS in 2 min 8 s. Manifest della release senza Soloist verificato. XML contati per tutti i filtri. Telefono 98 in 11 classi, Soloist 35 in 4 classi e Wear 3 in 2 classi. Zero errori o salti. I 62 test del core erano aggiornati per Gradle |
| `fy-nome-connect-rosso` | FAIL atteso sul codice di partenza. 5 fallimenti su 20 test tra telefono, Wear e Soloist |
| `fy-nome-connect-mirati` | PASS con Java 21 (necessario al test Wear su SDK 36). XML verificati, 20 test senza errori o salti. Telefono 7, Wear 1, Soloist 12 |

Sono da eseguire sui dispositivi le prove A14–A20 e B27–B30. In particolare, il PC non riproduce la dinamica della sfumatura e il comportamento di Android 17 all’avvio a freddo, né i comandi da Android Auto e Wear OS.

### Ricontrollo

| Punto del ricontrollo | Correzione e prova |
|---|---|
| Pausa a fine sfumatura | Sul thread del player, subito prima della pausa, ricontrolliamo se librespot sta riproducendo in locale. La prova del servizio lo fa diventare specchio prima che scatti la pausa |
| Pulizia del tentativo | La pulizia e chi aspetta per cambiare dispositivo hanno al massimo 2,5 secondi. Alla scadenza si toglie sempre `keepSounding` per il tentativo scaduto. Se il comando già inviato resta bloccato, il worker cancellato scarta i comandi successivi e la pulizia evita di inviare una pausa che potrebbe arrivare fuori tempo. La prova trattiene il worker fino a dopo la scadenza |
| Tentativo già fallito | Un intervallo di buffering conserva il tentativo fallito. Un cambio di coda o un comando permette un nuovo tentativo. La prova del servizio ripete la conferma sulla stessa coda e poi invia un comando esplicito |
| Trasferimento durante la pulizia | Un trasferimento verso Soloist arrivato durante la pulizia resta in attesa. Quando la pulizia finisce, il servizio ricontrolla quale dispositivo è attivo. La prova manda l’evento con il worker ancora fermo |
| Coda in pausa | Se lo scambio fallisce, libera il candidato solo finché il servizio non lo ha installato. La prova forza un errore dopo l’installazione e fa partire la coda con Soloist |
| Proiezioni di Soloist | Durante il tentativo si ignora soltanto il dispositivo Soloist di quel telefono, identificato dal suo ID Connect. Il servizio continua a rispettare le proiezioni degli altri dispositivi. La prova fa arrivare prima Soloist e poi un PC. B27 verifica il passaggio reale e annota cosa mostra l’app Spotify sul PC |
| C25, avvio a freddo | La conferma di riproduzione locale disarma la scadenza. Senza conferma, il servizio chiude l’avvio dopo 15 secondi anche se ha ricevuto più comandi. Le prove del servizio verificano entrambi i casi |
| C25, consegna del tasto | Il ricevitore segue la dichiarazione di Media3 senza richiedere `MEDIA_CONTENT_CONTROL`. Restano il filtro del tasto, la coda salvata e la verifica dell’account. `C25MediaButtonReceiverTest` controlla manifest e avvio. A17 e A20 controllano il tasto con cuffie vere. [Guida Media3 alla ripresa](https://developer.android.com/media/media3/session/background-playback#playback-resumption) |
| R12, invii già partiti | Si accetta che due invii già in volo possano arrivare in ordine inverso e che il volume precedente possa comparire per circa due secondi |

Le verifiche con Spotify sul PC, le cuffie e l’orologio restano in A17, A20 e B27.

#### Corse del ricontrollo

| Corsa | Esito |
|---|---|
| `fy-nome-connect-ricontrollo-mirati` | PASS con Java 21. XML verificati, 24 test senza errori o salti |
| `fy-nome-connect-con-soloist` | PASS in 19 min 6 s con Java 21. APK debug del telefono e di Wear, manifest di rilascio, 3.055 test senza errori o salti. Questa corsa precede l’ultima prova sulla priorità del trasferimento durante la pulizia |
| `fy-nome-connect-senza-soloist` | FAIL per un’aspettativa del nuovo test. La pulizia disattiva `keepSounding` e il nuovo trasferimento lo riattiva per la propria sfumatura. La prova finale controlla la sequenza dei due eventi |
| `fy-nome-connect-senza-soloist-finale` | PASS in 70 s con Java 21. Manifest di rilascio verificato. XML dei test mirati, 69 telefono, 16 Soloist e 1 Wear. I 62 test del core erano aggiornati per Gradle. Zero errori o salti su 148 |
| `fy-nome-connect-con-soloist-finale` | PASS in 15 min 55 s con Java 21, dopo 11 min 6 s di coda. APK debug del telefono e di Wear e manifest di rilascio verificati. XML dei cinque moduli, 3.056 test senza errori o salti. Telefono 2.546, Soloist 149, Wear 202, core 62 e protocollo Wear 97. Core, protocollo Wear e compilazione Rust per due ABI erano aggiornati per Gradle |
