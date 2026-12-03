# Fluidify con Soloist: il piano

Piano scritto il 3/12/2026 dal subagente del piano di Soloist (Opus 5.5) per l'orchestratore di Fluidify.
Solo piano: nessun codice dell'app, nessuna build, nessun binario scaricato o eseguito.
Gli appunti commit per commit sono in [APPUNTI-UPSTREAM.md](APPUNTI-UPSTREAM.md).

## Riassunto per Alessio

1. **Soloist** è il player ufficiale di Spotify «senza schermo» per Linux, Mac e Windows. Non esiste per Android: Square lo fa girare dentro l'app con un trucco (gli porta dietro la libreria di base dei programmi Linux, la glibc di Debian, ritoccata per Android). Funziona, ma Spotify non lo prevede.
2. **Cosa si guadagna**: audio **lossless** (FLAC fino a 24 bit), il riproduttore «vero» di Spotify (meno blocchi di quelli che colpiscono librespot), le Jam, il DJ con la voce, i mix con le transizioni, lo shuffle intelligente, gli ascolti che contano su Spotify come da un'app ufficiale.
3. **Gli effetti restano**: in Square l'audio di Soloist passa dalla stessa uscita dell'app, quindi velocità, pitch, riverbero, karaoke e crossfade funzionano. In Fluidify si può fare lo stesso, e meglio (senza ridurre l'audio a 16 bit quando un effetto è acceso).
4. **librespot non sparisce**: serve per i download, l'offline, i file locali, i comandi Connect e come riserva automatica quando Soloist non va.
5. **Cosa serve a te**: Spotify Premium, una **chiave Soloist** personale (la crei tu sul sito sviluppatori di Spotify, una volta) e un **collegamento** una tantum dall'app Spotify di un altro dispositivo sulla stessa Wi-Fi.
6. **I rischi principali**: (a) l'account: Soloist è ufficiale, ma usarlo su Android così non è previsto e il resto dell'app resta non ufficiale come oggi; (b) il binario scade ogni 90 giorni e va riscaricato da Spotify, **senza firme né hash pubblicati**; (c) gira solo sui telefoni a 64 bit (S25 e Tab S9 sì; l'orologio no); (d) una nuova versione di Android o di Soloist può romperlo da un giorno all'altro, e allora si torna a librespot da soli; (e) in Square c'è un problema aperto (#261: dopo il collegamento l'app non comanda la musica) di cui abbiamo trovato le cause probabili e che evitiamo dall'inizio.
7. **Il lavoro**: non si copia Square, si **rifà** sul codice di Fluidify, che è diventato molto diverso (Wear, AirPods, proprietà della riproduzione). Si prendono da Square le parti in C e le idee, con l'attribuzione GPL. Stima: 8 fasi, circa 18–24 sessioni d'agente e 6–8 ore tue di prove in 4–5 incontri.
8. **Consiglio**: sì, ma come funzione **sperimentale da attivare** nelle impostazioni, provata prima su una build di prova separata, con il rinnovo automatico del binario protetto da controlli e da un «freno d'emergenza» remoto.
9. **Le scelte che spettano a te** sono 7 domande a scelta multipla in fondo (sezione 8).

---

## 0. Le parole del piano

| Parola | Cosa vuol dire qui |
|---|---|
| **Soloist** | Il player ufficiale di Spotify senza interfaccia ([documentazione](https://developer.spotify.com/documentation/soloist)). Un programma per Linux (e Mac, Windows) che Spotify pubblica sul suo CDN. |
| **librespot** | Il player open source che Fluidify usa oggi, dentro il core Rust (`native/`). Non ufficiale. |
| **Motore** | Chi suona la musica: librespot o Soloist. L'interfaccia, i testi, la coda restano quelli di Fluidify. |
| **Chiave Soloist** | Un codice personale che Spotify dà a chi ha Premium, dalla pagina `developer.spotify.com/dashboard/soloist`. Soloist non parte senza. |
| **Connect** | Il sistema di Spotify per vedere e comandare i dispositivi dell'account (telefono, PC, casse). |
| **glibc** | La libreria di base dei programmi Linux. Android non ce l'ha: Square ne porta una copia (quella di Debian 13) ritoccata. |
| **Catena DSP** | Gli effetti audio di Fluidify: velocità e pitch (Bungee), riverbero, karaoke, crossfade, luci che seguono la musica. |
| **Lossless / FLAC** | Audio senza perdita: Spotify lo dà in FLAC fino a 24 bit e 44,1 kHz ai Premium dei paesi dove è attivo. |
| **Bit-perfect** | I campioni arrivano al DAC esattamente come sono stati decodificati, senza mixer, ricampionamento o volume di Android. Possibile solo con un DAC USB e Android 14 o più. |
| **Passaggio (handover)** | Quando una coda passa da un motore all'altro (per esempio da Soloist a librespot per un brano scaricato) senza buchi. |

---

## 1. Come Square ottiene, aggiorna e fa girare Soloist

Fonte principale: i 30 commit di Square da `fa0666d7` (16/11) a `6c5b0f28` (30/11), tutti in 2.11.0–2.11.4; in 2.12.0 (`62633757`) Soloist non cambia (nessun commit tocca i suoi file dopo `6c5b0f28`). Il ramo `upstream/soloist-android` è già dentro `upstream/master` (non ha commit in più). Il documento tecnico di Square è `soloist/README.md` (a `upstream/master`). Elenco completo in [APPUNTI-UPSTREAM.md](APPUNTI-UPSTREAM.md).

### 1.1 Che cos'è Soloist, per Spotify

- È «a headless Spotify client» per **Linux, Mac con Apple Silicon e Windows x86_64**; usi tipici: un Raspberry Pi come cassa, un amplificatore, un DAC ([panoramica](https://developer.spotify.com/documentation/soloist)). **Android non è fra le piattaforme.**
- Archivi ufficiali: `https://soloist-builds.spotifycdn.com/soloist_release_arm64.tar.gz` (e arm32, x86_64, Mac, Windows) ([Downloads and updates](https://developer.spotify.com/documentation/soloist/reference/downloads-and-updates)).
- **Scadenza**: «Spotify Soloist builds expire 90 days after their build date»; una build scaduta esce con **codice 10** (stessa pagina).
- **Ridistribuzione**: «Do not redistribute Spotify Soloist archives or binaries directly» (stessa pagina). Square infatti non lo mette nell'APK: lo scarica il telefono da Spotify.
- **Nessun hash, nessuna firma, nessun elenco delle versioni** pubblicati da Spotify (non trovati nelle pagine ufficiali).
- **Chiave**: la crea solo un account Premium; «The key is for the person who generated it. Do not share it» ([Authentication](https://developer.spotify.com/documentation/soloist/concepts/authentication)). Si passa a ogni avvio con `-k`.
- **Login**: «It logs in through Spotify Connect»: nessun browser né password; la prima volta lo si sceglie da un'app Spotify, poi la sessione resta salvata (stessa pagina).
- **Comandi locali**: un WebSocket, spento di serie, acceso con `--ws`; comandi `play`, `pause`, `skip_next`, `seek`, `set_volume`, `get_queue`… La documentazione dice esplicitamente: **nessuna autenticazione** dei client locali ([WebSocket API](https://developer.spotify.com/documentation/soloist/reference/websocket-api)).
- **Termini**: «By using Spotify Soloist, you accept the Spotify Terms and Conditions of Use» (panoramica). Nelle pagine lette non c'è una regola specifica su Android, su programmi che lo «avvolgono» o sull'uso commerciale (vedi rischi, sezione 4).

### 1.2 Da dove arriva il binario, come si aggiorna

File: `app/src/main/java/dev/lelonio/square/playback/soloist/SoloistDownload.kt` (da `1e8b5716`).

- Scarica `soloist_release_arm64.tar.gz` dall'indirizzo fisso del CDN di Spotify con OkHttp (HTTPS, certificati di sistema).
- Dall'archivio prende **solo** il file `soloist` alla radice (un lettore tar scritto a mano, che ignora tutto il resto: niente percorsi pericolosi).
- Lo scrive in `soloist.download`, poi lo **rinomina sopra** il vecchio: un Soloist in esecuzione tiene il suo file, il prossimo avvio prende il nuovo.
- **Aggiornamento**: a ogni avvio di Soloist, e al massimo **una volta al giorno**, chiede di nuovo l'archivio con `If-Modified-Since`; se Spotify risponde 304 non scarica niente.
- **Scadenza**: Square legge dal log di Soloist la riga `client expires in N days` e la mostra nelle impostazioni («funziona per altri N giorni»). Se Soloist si ferma e la build è scaduta, rinuncia a Soloist e forza subito un nuovo download (`SoloistEngine.giveUp`).
- **Verifica: nessuna**, oltre all'HTTPS. Niente hash, niente controllo che sia davvero un ELF arm64, niente limite di dimensione, niente copia di riserva della build precedente.
- Una cosa in più, pericolosa: `SoloistRuntime.install` copia sopra la build qualsiasi file messo nella cartella esterna dell'app (`Android/data/<app>/files/soloist/`) e lo rende eseguibile, **anche nelle build di rilascio**. Serve a Lelonio per provare build a mano; vedi rischio R4.

### 1.3 Dove lo mette e come lo fa partire

File: `SoloistRuntime.kt`, `soloist/launch/launch.c`, `soloist/README.md`; commit `fa0666d7`, `1649147f`, `8e847e28`.

Il problema: Soloist è un programma Linux «glibc», Android usa un'altra libreria di base (bionic) e, per le app con `targetSdk` 29 o più, **vieta di eseguire file scaricati nella cartella dati**. Square lo risolve così:

1. **Il runtime viaggia nell'APK come «librerie native»** (`app/src/soloist/jniLibs/arm64-v8a/libsq*.so`, 12 file, circa 3 MB): la glibc 2.41 di Debian 13 (`ld-linux`, `libc`, `libm`, `libpthread`, `libdl`, `librt`, più `libgcc_s` e `libatomic`), un finto `libpulse`, due aiutanti per il seccomp e il lanciatore. Con `jniLibs.useLegacyPackaging = true` l'installatore le estrae nella cartella delle librerie native, l'unico posto da cui un'app può eseguire codice (`app/build.gradle.kts` di Square, righe 189–203).
2. **Il binario di Spotify gira da un memfd**: il lanciatore (`libsqlaunch.so`, da `launch.c`) copia Soloist in un file in memoria, ne mappa i segmenti come farebbe il kernel, prepara lo stack e salta nel loader della glibc. Da Android 17 non si può più aprire un memfd per percorso (`/proc/self/fd/N`), quindi dal `8e847e28` il lanciatore mappa direttamente il descrittore che ha già.
3. **La glibc è ritoccata a byte** perché il filtro seccomp delle app Android uccide il processo su quattro chiamate di sistema (`set_robust_list`, `rseq`, `clone3`, `accept`): le istruzioni `svc #0` diventano «rispondi ENOSYS» a offset precisi, `accept` diventa `accept4`, il percorso `/etc/resolv.conf` diventa `/proc/self/cwd/r` (`soloist/README.md`, «glibc patches»). `libsqaudit.so` (via `LD_AUDIT`) cattura ogni altra chiamata rifiutata e risponde ENOSYS; `libsqguard.so` (via `LD_PRELOAD`) impedisce che quel paracadute venga tolto.
4. **Il resto dell'ambiente**: i certificati di Android copiati in un unico `ca.pem`, i DNS della rete attiva scritti nel file `r`, `GLIBC_TUNABLES=glibc.pthread.rseq=0`, `HOME` e `TMPDIR` nell'app.
5. **Gli argomenti** (`SoloistEngine.launch`): `-n <nome Connect> -D data -C cache -z <MB di cache> -i 100 -w 127.0.0.1:0 -v -k <chiave>`. La cache è un decimo dello spazio libero, fra 300 MB e 2 GB (`3e64d78e`: un brano lossless pesa 25–35 MB).
6. **Solo arm64**: Spotify pubblica anche un Soloist arm32, ma Square porta il runtime solo per arm64; sugli altri telefoni Soloist non viene offerto (`ae351ca4`, `SoloistRuntime.isSupported`).
7. **targetSdk 35**: per far funzionare il primo prototipo Lelonio era sceso a 28; con il memfd è tornato a 35 (`1649147f`). Fluidify è già a 35.

### 1.4 Il login di Soloist

File: `SoloistEngine.kt`, `ZeroConf.kt`, `ui/settings/SoloistSetup.kt`, `ui/onboarding/SoloistGuide.kt`; commit `1e8b5716`, `8e847e28`, `73158056`, `45a76710`.

La guida di Square ha tre passi:

1. **Chiave**: si apre `https://developer.spotify.com/dashboard/soloist`, si crea la chiave con l'account Premium, la si incolla. Square la salva **in chiaro** in `filesDir/soloist/key`.
2. **Download** (circa 13 MB, testo della guida).
3. **Collegamento**: Soloist apre un piccolo server di «abbinamento» Connect (ZeroConf). Nel sandbox di Android non trova l'indirizzo per annunciarsi sulla rete, quindi l'app lo annuncia per lui con `NsdManager` (`ZeroConf.kt`). Dall'app Spotify di un telefono o PC sulla **stessa Wi-Fi** si sceglie «<telefono> (Square)»: Soloist riceve le credenziali e da allora si riconnette da solo. Square considera Soloist collegato appena il WebSocket dice `auth_state logged_in` (`73158056`) e ricorda l'account.

Dettagli che contano:

- Se Soloist parte senza rete (telefono in sospensione, appena installato) non riprova più da solo: Square lo riavvia dopo 10 s, poi ogni minuto (`45a76710`).
- Square **annuncia Soloist sulla rete locale a ogni avvio**, non solo durante il primo collegamento. Chiunque sulla stessa Wi-Fi vede il telefono come cassa Spotify (vedi rischio R6).
- Dal `6de91320` il dispositivo di librespot e quello di Soloist hanno **lo stesso nome** («<telefono> (Square)»): è la causa più probabile della issue #261 (sezione 4.2).
- Square **non controlla** che Soloist sia collegato allo **stesso account** dell'app.

### 1.5 Come Square comanda Soloist

File: `SoloistEngine.kt`, `SoloistPlayer.kt` (un `SimpleBasePlayer` di Media3).

Due strade:

- **WebSocket locale** (`127.0.0.1`, porta scelta a caso): tutto quello che Soloist dice di sé (brano, posizione, pausa, coda) e i comandi veloci (pausa, play, seek, salti, shuffle, repeat, aggiungi in coda).
- **Connect, attraverso la sessione di librespot**: per far partire una coda. Il WebSocket accetta un solo brano; una coda (una lista, un punto, un tempo) si manda come comando Connect `play` con le pagine del contesto, dal core Rust (`NativeBridge.remoteCommand`) al dispositivo di Soloist, **passando dai server di Spotify**. Anche riordinare e togliere brani dalla coda usa Connect (`set_queue`, `6fb47fa4`), così come il DJ (`playDj`, sessione `lexicon`) e le Jam (`spclient` verso `social-connect`, `2fa39b1d`, `7ae478f6`).

Conseguenze: librespot deve restare acceso e collegato anche quando suona Soloist; far partire musica richiede rete; subito dopo un avvio Spotify può rifiutare i comandi per circa 30 s finché non «conosce» il nuovo dispositivo (Square riprova, poi riavvia Soloist: `REGISTER_GRACE_MS`, `6de91320`).

Square legge anche **righe del log interno** di Soloist per sapere cose che il WebSocket non dice: `logged in as`, `client expires in N days`, `codec:`, `FileStreamer file average bitrate`, `getAudioTransition: crossfade`, `calculateAutoTransition … YES` (mix), `GainCalculator … is_speech` (voce del DJ), `device_id=`. Sono righe di debug, non un'interfaccia: possono cambiare a ogni build (rischio R9).

### 1.6 L'audio: da Soloist all'uscita dell'app

File: `soloist/pulse/pulse.c`, `SoloistAudio.kt`, `AudioOutput.kt`, `HiFi.kt`; commit `fa0666d7`, `1e8b5716`, `d9e9ae8e`, `3e64d78e`, `8e847e28`, `61e5ffa0`.

Questa è la risposta alla domanda sugli effetti: **sì, in Square l'audio di Soloist passa dalla catena dell'app.**

1. Soloist su Linux suona con PulseAudio. Square gli dà un **finto `libpulse.so.0`** (`pulse.c`, circa 1.100 righe di C) che invece di suonare scrive il PCM in una **FIFO** nella cache dell'app, a pacchetti: `H` formato, `A` audio (16 bit o **float 32 bit**, quello che Soloist decodifica dal FLAC), `P`/`R` pausa e ripresa, `F` svuota, `N` «il brano nuovo si sente adesso», `L` quanti millisecondi sono in anticipo.
2. `SoloistAudio` legge la FIFO e scrive in un `AudioOutput` dell'app: **karaoke, velocità e pitch (Bungee), equalizzatore, riverbero** valgono anche per Soloist. Il ritmo lo dà l'`AudioTrack`: se l'uscita è piena, la lettura si ferma e Soloist aspetta.
3. **Crossfade**: lo fa `pulse.c`, che tiene da parte la coda del brano vecchio e la dissolve sotto il nuovo; durata letta ogni secondo da un file, così cambiarla non riavvia Soloist (`d9e9ae8e`). Se l'account ha il crossfade di Spotify acceso, lo fa Soloist e Square non ne aggiunge un secondo.
4. **Lossless**: con **tutti gli effetti neutri** il float va all'`AudioTrack` così com'è; con un DAC USB e Android 14+ `HiFi.kt` apre il DAC in modalità **bit-perfect** (`AudioMixerAttributes`). Con **un effetto acceso** il float viene ridotto a 16 bit e passa dalla catena di sempre (`AudioOutput.writeFloat`).
5. **La posizione** (e quindi i testi) non si calcola con l'orologio ma con la musica davvero uscita, perché con la velocità cambiata l'orologio di Soloist e la musica si separano (`d9e9ae8e`, `3c905ec8`, `61e5ffa0`).
6. **La voce del DJ** va su un percorso a parte, senza velocità, pitch e riverbero (`8e847e28`).

### 1.7 Il ritorno automatico a librespot

File: `SoloistEngine.kt` (`isEnabled`, `giveUp`, `retry`), `PlaybackService.kt` di Square; commit `82820389`, `d04a8883`, `f54c4b8a`.

Soloist suona solo se: è stato scelto **e** c'è la chiave **e** c'è il binario **e** è stato collegato un account **e** non è stato «abbandonato». Scatta librespot:

| Quando | Cosa fa Square |
|---|---|
| Soloist scelto ma non ancora collegato | suona librespot; Soloist aspetta il collegamento in sottofondo |
| Soloist si ferma **due volte entro 30 s** dall'avvio, o la build è **scaduta** | «abbandona» Soloist (messaggio con l'ultima riga d'errore), forza un nuovo download; riprova quando cambia qualcosa (chiave, build nuova, scelta rifatta, nuovo avvio dell'app) |
| Si ferma una volta sola | lo riavvia dopo 2 s |
| Rifiuta ogni `play` (dispositivo non più noto a Spotify) | lo riavvia (non è un ritorno a librespot) |
| **Offline** (niente rete o modalità offline) | passa la coda a librespot, che suona i download; torna a Soloist con la rete |
| Brano **scaricato** | quel brano va a librespot, il successivo non scaricato torna a Soloist (`d04a8883`) |
| **File locale** di una playlist | librespot (`f54c4b8a`) |
| Telefono a 32 bit | Soloist non viene offerto |

### 1.8 Il passaggio di una canzone fra i due motori

File: `PlaybackService.kt` e `LibrespotPlayer.kt` di Square; commit `d04a8883`, `0fe510c7`, `6d5e27cb`, `d9e9ae8e`, `b4a7d7b9`, `498ad164`.

- Square guarda **in anticipo** il brano successivo: se va suonato dall'altro motore, passa la coda poco prima della fine (crossfade più circa un secondo per Soloist).
- Quando si passa da librespot a Soloist, **librespot continua a suonare finché Soloist non si sente**, poi sfuma sul crossfade (`d9e9ae8e`, `498ad164`): per questo il core Rust ha imparato a «non fermarsi e non andare avanti» durante il passaggio (`nativeSetKeepSounding`, patch a `librespot-connect/spirc.rs`).
- L'autoplay resta fermo mentre la coda cambia motore (`0fe510c7`); prima di caricare una coda su librespot si aspetta che il dispositivo sia attivo (`b4a7d7b9`).
- Con Soloist scelto, il dispositivo Connect di librespot viene **nascosto** dalle liste dell'account (`HIDE_DEVICE`, `d9e9ae8e`): il telefono appare una volta sola.

### 1.9 Cosa resta aperto in Square

Una sola issue su Soloist, la **#261** (aperta, senza risposta): l'app non comanda più la musica dopo il collegamento. Dettagli e cause probabili nella sezione 4.2.

---

## 2. Cosa cambia in Fluidify, voce per voce

Punto di partenza verificato: Fluidify ha già la stessa idea di uscita audio di Square 2.0 (`app/.../playback/AudioOutput.kt`, scritto dal core Rust, con Bungee, riverbero, karaoke, luci), quindi l'approccio di Square **si adatta bene**. Ma il servizio di riproduzione è molto diverso: `PlayerKind` ha solo `SPOTIFY`, `LOCAL`, `VIDEO` (`PlaybackService.kt:880`), il cambio di player passa dai «lease» di proprietà (`I05PlaybackOwnership.kt`, `swapPlayerOwned`), il player di sessione è avvolto dal ponte AirPods (`attachAirPodsPlayer`, riga 140), `LibrespotPlayer` vive in `core/` perché lo usa anche l'orologio. Il codice di Square non si applica: si riscrive seguendo le sue idee.

| Voce | Con Soloist | Cosa si fa in Fluidify |
|---|---|---|
| **Connect** | Il telefono diventa il dispositivo Connect **di Soloist** (un dispositivo ufficiale). Quello di librespot va nascosto. Partire con una coda = comando Connect via librespot. | Portare la patch `HIDE_DEVICE` nel nostro `librespot-connect` vendorizzato; nome unico per Soloist («<telefono> · Soloist (Fluidify)») e controllo che l'account di Soloist sia quello dell'app (lezione della #261); dire a `RemoteConnect`/`ConnectRouteProvider` qual è il dispositivo «di questo telefono»; il volume remoto (un PC che abbassa il telefono) va mappato sul volume di Android, non sul guadagno di Soloist (che rovina il bit-perfect: `pulse.c` lo applica ai campioni, riga 691). |
| **Jam** | Solo con Soloist: lui ospita la Jam; Square la crea e la fa unire via `social-connect` (`7ae478f6`, `data/Jam.kt`, `ui/player/JamSection.kt`). | Fase S7. QR con `engine-qr` dell'engine 4.0, condivisione col modulo dell'engine, scansione col lettore di codici di Google (niente permesso fotocamera, come Square). |
| **Offline e download** | Soloist non sa suonare i nostri download né lavorare offline. | Come Square: brano scaricato → librespot, il resto → Soloist; offline → tutta la coda a librespot. I download continuano **solo** con librespot. La cache di Soloist (fino a 2 GB) non è un «offline». |
| **Effetti e DSP** | L'audio di Soloist **passa dalla nostra catena** se lo facciamo come Square. | Fase S3: Soloist scrive nella nostra `AudioOutput`; velocità/pitch (Bungee), riverbero, karaoke, luci, crossfade (in `pulse.c`) funzionano. In più di Square: catena **in float** quando un effetto è acceso (oggi Fluidify è solo 16 bit: `AudioOutput.kt:726/749`), con dither se si scende a 16 bit. Vedi 5.2. |
| **Testi** | La posizione viene da Soloist corretta con la musica uscita. | Il nostro `LyricsView` legge la posizione del player: basta che `SoloistPlayer` dia la posizione «sulla musica» come Square. Prova con velocità 0,8 e 1,25. |
| **Canvas** | Nessun cambio: Canvas si chiede per URI del brano, che Soloist dice. | Nessun lavoro, solo una prova. |
| **Wear: telefono comandato dall'orologio** | Funziona attraverso la sessione del telefono. | Il «passa al telefono» dell'orologio (`wear/.../ActivePlayback.kt:241`, `moveToPhone(deviceId)`) deve usare l'id Connect **di Soloist**; l'istantanea per l'orologio deve dire quale motore suona. |
| **Wear: orologio indipendente** | **No Soloist sull'orologio**: è glibc arm64, pesa, consuma, e gli orologi Galaxy usano spesso app a 32 bit (Fluidify per Wear spedisce `arm64-v8a` e `armeabi-v7a`, `wear/build.gradle.kts:60`). | L'orologio resta su librespot. Passaggio telefono↔orologio = trasferimento Connect fra Soloist e il librespot dell'orologio: da provare (Square ha visto perdite di posizione fra due Soloist, `04615937`). |
| **Widget** | Legge la sessione. | Nessun lavoro se il player di sessione resta stabile durante i cambi di motore. |
| **AirPods** | I gesti e la pausa togliendo un auricolare passano dalla sessione: ok. Il ponte AirPods però legge il percorso audio dall'`AudioOutput` di librespot (`PlaybackService.kt:149`). | Dare al ponte l'uscita che suona davvero (quella di Soloist); adattare la logica «foreign duck» legata a `LibrespotPlayer`. Il lossless con le AirPods non serve: il Bluetooth ricodifica in AAC. |
| **Android Auto** | Passa dalla stessa sessione e dall'albero `MediaBrowseTree`. | Nessun lavoro, una prova (con il DHU o in auto). |
| **Notifiche e controlli media** | Pausa e salti via WebSocket: istantanei. | Nessun lavoro oltre al player. |
| **Batteria e dati** | Due sessioni Spotify (Soloist e librespot) e un processo in più. Il FLAC è 3–4 volte l'OGG 320: circa 25–35 MB a brano. | Misurare (sezione 6). Politica di qualità (domanda D4). Usare `EngineConditions` di `engine-net` (risparmio dati, risparmio energetico, calore) per scegliere la qualità. |
| **Statistiche d'ascolto** | Soloist è un client ufficiale: i suoi ascolti contano su Spotify (cronologia, Wrapped) da soli. | `ListeningRecorder` (cronologia locale) oggi segue solo `LibrespotPlayer` (`ListeningRecorder.kt`, `isRemote`, `occurrenceSource`): aggiungere `SoloistPlayer`. Controllare che `native/src/events.rs` non segnali a Spotify anche i brani di Soloist (doppio conteggio), né il pezzo che librespot suona durante un passaggio. |
| **Ritorno a librespot** | Automatico come in Square. | Stesse regole della tabella 1.7, più: il motivo spiegato nelle impostazioni, un «Riprova Soloist», un registro diagnostico. |

---

## 3. Cosa si prende da upstream e cosa si rifà

### 3.1 La regola

- **Si prende quasi com'è** (con attribuzione e licenza): le parti in C (`launch.c`, `pulse.c`, `audit.c`, `guard.c`), l'elenco delle patch della glibc, i messaggi di comando Connect, la logica di posizione «sulla musica», le regole del ritorno a librespot.
- **Si rifà sul codice di Fluidify**: l'integrazione nel `PlaybackService`, il player Media3, l'uscita audio in float, il download, l'interfaccia (con i componenti dell'engine 4.0).
- **Si rifà meglio di Square** dove Square è debole: runtime ricostruibile e verificabile (non binari opachi), download verificato, chiave cifrata, annuncio in rete solo per il collegamento, niente cartella esterna eseguibile, conversione float esatta per il bit-perfect.
- **Non si prende**: il WebSDK player (`websdk/`), YouTube Music, la nuova onboarding di Square (`fba72a35`), il gateway (`53e50d63`, utile ma separato), Wrapped (2.12.0).

### 3.2 I commit di Soloist (30) in breve

| Commit | Data | Cosa | Decisione |
|---|---|---|---|
| `fa0666d7` | 16/11 | Primo Soloist: runtime, `pulse.c`, seccomp, player, coda via Connect | **Rifare** (base di tutto) |
| `1e8b5716` | 17/11 | Guida in 3 passi, download dal CDN, `ZeroConf`, `HiFi` e float | **Rifare** + hardening |
| `1649147f` | 17/11 | Runtime come `libsq*.so`, lanciatore memfd, targetSdk 35 | **Prendere** (`launch.c`) |
| `ae351ca4` | 17/11 | Soloist solo dove c'è il runtime arm64 | **Rifare** |
| `82820389` | 17/11 | Ritorno a librespot se non sta su | **Rifare** |
| `59d72d90` | 17/11 | Licenze del runtime, sorgenti glibc | **Prendere** e completare |
| `6fb47fa4` | 17/11 | Riordino coda con `set_queue` | Rifare |
| `d04a8883` | 17/11 | Download su librespot, il resto su Soloist; badge qualità | **Rifare** |
| `6d5e27cb` | 17/11 | Coda tenuta durante il passaggio; riavvio se rifiuta tutto | Rifare |
| `0fe510c7` | 17/11 | Tutta la lista a librespot; autoplay fermo nel cambio | Rifare |
| `d9e9ae8e` | 19/11 | Passaggi senza buchi, testi sulla musica, un solo dispositivo Connect, crash di `pulse.c` | **Rifare** (centrale) |
| `705e9176` | 19/11 | Mix (automix) su Soloist, aurora del Mix | Rifare in S7 (senza l'aurora, o con l'engine) |
| `8e847e28` | 20/11 | **Android 17**, DJ su Soloist, voce del DJ | **Prendere** (`launch.c`); DJ in S7 |
| `73158056` | 20/11 | Collegato quando lo dice il WebSocket | Rifare |
| `3e64d78e` | 20/11 | Avvio rapido dei brani, cache più grande | Rifare (`pulse.c` preso) |
| `299220bd` | 20/11 | Riavvio del motore lasciato acceso | Verificare se serve (Fluidify ha il suo ciclo di vita) |
| `2fa39b1d` | 20/11 | Salti fatti altrove seguiti subito; `spclient` | Rifare |
| `7ae478f6` | 20/11 | **Jam** nel menu Connect | Rifare in S7 |
| `3c905ec8` | 20/11 | Testi giusti con l'automix | Rifare |
| `fba72a35` | 20/11 | Nuova onboarding di Square | **Non prendere** |
| `38b6122c` | 20/11 | Crash all'avvio del player | Lezione da ricordare |
| `c6f28aea` | 26/11 | DJ che non ricomincia | S7 |
| `6de91320` | 28/11 | «Soloist e Connect affidabili» (riavvii, rete, normalizzazione, smart shuffle, volume remoto) | **Rifare** (centrale) |
| `61e5ffa0` | 28/11 | Buffering non contato, skip e pausa più rapidi (contributore esterno, PR #262) | **Rifare** |
| `b4a7d7b9` | 30/11 | Aspettare il dispositivo attivo prima di caricare | Rifare |
| `45a76710` | 30/11 | Secondo tentativo di login senza rete | Rifare |
| `04615937` | 30/11 | Lista mandata direttamente a un altro telefono | Valutare |
| `f54c4b8a` | 30/11 | File locali su librespot | Rifare |
| `498ad164` | 30/11 | Dissolvenza da librespot a Soloist (`spirc.rs`) | **Rifare** (patch Rust) |
| `6c5b0f28` | 30/11 | README | Solo lettura |

### 3.3 I prerequisiti di Square 2.0→2.10 da cui Soloist dipende

Verificati confrontando le funzioni JNI di `native/src/ffi.rs` fra `upstream/master` e Fluidify e cercando quando sono nate (`git log -S`).

| Cosa | Commit di Square | In Fluidify? | Serve a Soloist? |
|---|---|---|---|
| Comandi Connect a un dispositivo (`remoteCommand`, `remoteState`, `contextTracks`) | prima del fork | **Sì** | Sì |
| Dissolvenza a ogni cambio («skip fade», `nativeSetSkipFade`) | `38e8142a` (20/9) | No | Sì, per i passaggi e i salti dissolti |
| Timer «a fine brano» (`nativeSetHoldEnd`) | `f285c71d` (17/9) | No | Per il timer con Soloist |
| Musica che continua se cade la rete (`nativeIsSounding`) | `77de9f63` (16/11) | No | Sì, per i passaggi |
| `nativeSetKeepSounding` + patch `spirc.rs` | `498ad164` | No | Sì |
| Nascondere il dispositivo Connect (`nativeSetConnectHidden`, `HIDE_DEVICE`) | `d9e9ae8e` | No | Sì |
| Richieste `spclient` generiche (`nativeSpclient`) | `2fa39b1d` | No | Jam, sonde |
| Codec e kbps di librespot (`nativePlayingCodec/Kbps`) | `009433af` | No | Badge qualità |
| Normalizzazione regolabile (`nativeSetNormalisation`) | `6de91320` | Fluidify ha la sua normalizzazione | Sì (anche per Soloist) |
| `StreamQuality`, `HiFi`, `AudioOutput.writeFloat`, `writeVoice`, `setFloatGainDb`, `bufferedMediaLatencyMs` | `fa0666d7`, `1e8b5716`, `8e847e28` | No | Sì |
| Equalizzatore con curva per uscita | `08efc670` (20/10) | No (solo l'EQ delle AirPods) | No (facoltativo) |
| DJ su librespot (`nativeDj*`) | `34f02214` (13/10) | No (Fluidify filtra il DJ) | No: con Soloist il DJ lo fa Soloist |
| Mix su librespot (`nativeSetMixPlan`, `nativeTracksMixAnalysis`) | `1fe0d944` (29/10) | No | No: con Soloist il mix lo fa Soloist |
| `ConnectName` («telefono (Square)») | `6de91320` | No | Sì (nome del dispositivo) |
| WebSDK player per account a cui Spotify rifiuta le chiavi audio | `d54007ea` (4/10) | No | No |

In breve: oltre a Soloist servono **4 pezzi del core Rust** (skip fade, keep sounding, hide device, spclient) e **4 pezzi Kotlin** (qualità, HiFi/float, voce, nome Connect). DJ, Mix ed equalizzatore di Square **non** servono: con Soloist li fa Soloist.

### 3.4 Dove mettere il codice in Fluidify

- Un modulo nuovo **`:soloist`** (libreria Android, solo telefono, solo arm64) con: il runtime (C e glibc), il gestore del processo, il download, il WebSocket, il ponte audio, il player. L'orologio non lo vede mai.
- Una proprietà Gradle `-Pfluidify.soloist=true|false` per costruire con o senza Soloist (senza: nessuna libreria `libsq*`, nessuna voce nelle impostazioni).
- `useLegacyPackaging = true` per le librerie native (serve al loader della glibc); l'app installata cresce di qualche MB.
- Nel `PlaybackService`: un `PlayerKind.SOLOIST` nuovo, dentro il meccanismo di proprietà che Fluidify ha già (`swapPlayerOwned`), non accanto.

### 3.5 Il runtime ricostruibile (meglio di Square)

Square tiene nel repository 12 binari già pronti (`app/src/soloist/jniLibs/arm64-v8a/`), di cui sei sono glibc ritoccata a mano. Fidarsi di binari opachi presi da un altro progetto non è «fatto per bene». Proposta:

1. Un compito Gradle (come quello che già scarica Bungee) scarica i pacchetti **`.deb` di Debian** (`libc6_2.41-12+deb13u5_arm64.deb`, `libgcc-s1`, `libatomic1`) da `snapshot.debian.org`, con **SHA-256 fissati** nel repository.
2. Estrae le librerie, applica le patch **cercando le istruzioni per contenuto** (non solo per offset) e **verifica i byte originali** prima di cambiarli: se Debian cambia, la build si ferma invece di produrre una libc rotta.
3. Compila `launch.c`, `pulse.c`, `audit.c`, `guard.c` con il clang dell'NDK che Fluidify già usa (28.2.13676358).
4. **Prova di coerenza**: i file prodotti devono essere identici byte per byte a quelli di Square (`git show upstream/master:app/src/soloist/jniLibs/...`). Se lo sono, abbiamo anche verificato che l'elenco delle patch di Square è completo.
5. Aggiornare la glibc quando Debian pubblica correzioni di sicurezza (la glibc di Soloist risolve DNS e parla in rete): un controllo mensile.

### 3.6 Licenze e attribuzioni (GPL)

- Square è **GPL-3.0-or-later**; Fluidify è GPL-3.0 (alcuni file `GPL-3.0-only`): il codice preso resta sotto GPL, i file nuovi portano l'intestazione SPDX come oggi.
- Nuovo file **`LICENSES/Square-Soloist.md`**, sul modello di `LICENSES/LibrePods-AirPods.md`: commit di Square fissato (`62633757`), file presi o adattati, cosa è cambiato.
- **glibc** (LGPL-2.1-or-later) e **libgcc_s/libatomic** (GPL-3.0 con eccezione GCC Runtime): se Fluidify distribuisce queste librerie (modificate), deve dare i **sorgenti corrispondenti**. Square rimanda a Debian; per stare tranquilli, allegare a ogni release di Fluidify su GitHub il pacchetto sorgente Debian e lo script delle patch, e scriverlo nella schermata delle licenze (`fluidLicensesSection` in `SettingsScreen.kt`).
- **Soloist** resta di Spotify: mai nel repository né nell'APK; scaricato sul telefono da Spotify; usato con la chiave dell'utente. Fluidify parla con Soloist solo da processo a processo (argomenti, FIFO, WebSocket): per la GPL sono programmi separati.
- Il finto `libpulse` (GPL, da Square) viene caricato **dentro** Soloist (proprietario). Nessuno distribuisce la combinazione: la fa il telefono dell'utente, cosa che la GPL permette. Rischio basso, da scrivere chiaro nel file delle licenze (rischio R7).
- Crediti nel README di Fluidify: Square (Lelonio) per l'integrazione di Soloist; Debian per la glibc; spotatui per il livello di qualità «5 = FLAC» che Square cita.

---

## 4. Rischi

### 4.1 Tabella

Probabilità e impatto: **B** bassa/basso, **M** media/medio, **A** alta/alto.

| # | Rischio | Prob. | Impatto | Cosa facciamo |
|---|---|---|---|---|
| R1 | **Account di Alessio**: Spotify sospende o limita l'account | B–M | A | Vedi 4.3. Funzione sperimentale e spenta di serie; prove sull'account che sceglie Alessio (domanda D6); niente uso «di massa»; si spegne con un tocco. |
| R2 | **Il binario scade** (90 giorni) e non arriva il nuovo | M | M | Controllo quotidiano, avviso a 14 giorni, uscita 10 riconosciuta, ritorno automatico a librespot. |
| R3 | **Download compromesso** (CDN, rete, server che cambia) | B | A | Vedi 4.4. HTTPS con i soli certificati di sistema, controlli sul file, hash registrato, build precedente di riserva, freno d'emergenza remoto, lista di hash approvati se Alessio la sceglie (D3). |
| R4 | **Cartella esterna eseguibile** (codice di Square) | M su Android 8–10, B dopo | A | Non portarla nel rilascio: solo nella build di prova. |
| R5 | **WebSocket senza autenticazione** su `127.0.0.1`: un'altra app del telefono può comandare la musica o leggere cosa ascolti | B | B–M | Porta casuale; nessun comando sensibile passa di lì; scritto nella pagina di Soloist. Non si può fare di meglio senza Spotify. |
| R6 | **Annuncio sulla Wi-Fi**: a scuola o in un bar chiunque vede il telefono come cassa e può sceglierlo | M | M | Annunciare **solo durante il collegamento** (passo 3 della guida), poi ritirare l'annuncio. |
| R7 | **Licenze**: binario proprietario + app GPL; glibc LGPL modificata | B | M | Programmi separati; sorgenti glibc allegati alle release; `LICENSES/Square-Soloist.md`. |
| R8 | **Solo arm64** | certo | B | S25 e Tab S9 sono arm64; Fluidify rilascia già solo arm64 (`app/build.gradle.kts`, `shippedAbis`). Niente Soloist sull'orologio. |
| R9 | **Soloist cambia** (log diversi, nuove chiamate di sistema, glibc più nuova richiesta) | M | M | Usare il WebSocket dove basta; lettura del log tollerante e con test; `audit.c` registra le chiamate rifiutate; ritorno a librespot. |
| R10 | **Android cambia** (memfd non eseguibile, nuovo filtro seccomp, «phantom process killer») | M (in 1–2 anni) | A per Soloist, B per l'app | Prova a ogni versione beta di Android sul S25; ritorno automatico a librespot; niente promesse. |
| R11 | **#261**: dopo il collegamento l'app non comanda la musica (aperta in Square, senza risposta) | M | A (Soloist inutilizzabile per chi ci cade) | Vedi 4.2: nome unico, librespot nascosto durante il collegamento, controllo dello stesso account, messaggi chiari. Prova dedicata (sezione 6, passo 2). |
| R12 | **Due motori, più complessità**: bug di passaggio, coda doppia, stati incoerenti | A | M | Fasi piccole, prove di passaggio dedicate, registro diagnostico. |
| R13 | **Dati e batteria** (FLAC 3–4 volte più pesante) | A | B–M | Politica di qualità (D4), misure (sezione 6). |
| R14 | **Chiave Soloist** rubata dal telefono | B | B | Cifrata con il Keystore (cassaforte `engine-vault`), mai nei log; Android nasconde i processi delle altre app, quindi l'argomento `-k` non è leggibile da altre app. |
| R15 | **Conflitto con il lavoro dell'engine 4.0** (stessi file Gradle e servizio) | M | M | Soloist parte dal ramo dell'engine 4.0 dopo A2 (sezione 7). |

### 4.2 Issue #261 e gli altri problemi aperti di Square

Lette il 3/12 con `gh` in sola lettura (issue, PR, release e le 92 discussioni). Su Soloist c'è **una sola issue**.

- **#261 «Soloist It's not synchronizing»** ([link](https://github.com/Lelonio/Square/issues/261)): aperta il 28/11 su Square 2.11.3, Redmi Note 12 Pro 5G, Android 13; etichetta `bug`; **nessuna risposta di Lelonio** al 3/12. Un secondo utente (2/12) ha lo stesso problema e ha rinunciato, tornando a librespot. Il sintomo: dopo la guida, scelto il telefono dall'app Spotify, la musica suona «in sottofondo», ma Square **non la comanda e mostra un altro brano**.
- **Cause probabili** (deduzioni mie, non confermate da Lelonio):
  1. **Due dispositivi con lo stesso nome**: dal `6de91320` sia librespot sia Soloist si chiamano «<telefono> (Square)»; dall'app Spotify si può scegliere quello sbagliato. La **PR #277** ([link](https://github.com/Lelonio/Square/pull/277), aperta il 3/12 da un contributore, non ancora unita) dà a Soloist il nome «<telefono> · Soloist (Square)», lo mostra esatto nella guida e aggiunge «Square could not start Soloist. Try starting it again».
  2. **Account diversi**: se Soloist viene collegato con un account Spotify diverso da quello dell'app, i comandi Connect che partono da librespot (account A) non raggiungono Soloist (account B), e l'app mostra lo stato di A. Square non controlla che i due account coincidano.
  3. **Collegamento perso senza rete**: corretto in 2.11.4 (`45a76710`).
- **Cosa impariamo per Fluidify**: durante il collegamento il dispositivo di librespot è **nascosto** e Soloist ha un **nome unico** («<telefono> · Soloist (Fluidify)»), scritto identico nella guida; il passo 3 è «fatto» solo quando il WebSocket dice `logged_in` **e** l'account di Soloist è lo stesso di Fluidify, altrimenti un messaggio chiaro («hai collegato un altro account»); se Soloist non parte, la guida lo dice e offre «Riprova».
- **#273** ([link](https://github.com/Lelonio/Square/issues/273)): errore al cambio di brano, 2.11.4, stesso telefono; non si capisce se c'entra Soloist. Aperta.
- **#251** ([link](https://github.com/Lelonio/Square/issues/251)): i download non partono, «audio key refused» e HTTP 429 `QUOTA_EXCEEDED`, Galaxy Z Flip 6 con Android 17. Non è Soloist, ma conta: **i download restano su librespot**, e Soloist non li salva dai blocchi delle chiavi audio.
- **PR #262** ([link](https://github.com/Lelonio/Square/pull/262), unita, in 2.11.4): reattività e testi a tempo nei cambi di brano (`61e5ffa0`, `7ebf1c80`, `390b26a7`, `b5d2777b`). Da includere nel nostro lavoro.
- **Discussione #65** ([link](https://github.com/Lelonio/Square/discussions/65), 13/10): prima di farlo, Lelonio scriveva che il filtro seccomp di Android «applies to every app and isn't something an app should work around», e consigliava Soloist su un Raspberry Pi. Cinque settimane dopo ha pubblicato proprio l'aggiramento. Non è un divieto, ma dice quanto questo metodo vada «contro il verso» di Android.
- **Non trovato**: segnalazioni di account sospesi, di batteria, di qualità FLAC, di crash SIGSYS, di Jam rotte. Il gruppo Telegram di Square non è stato letto.
- Le release di Square: tre APK per versione (`arm64-v8a`, `armeabi-v7a` «No Soloist», `universal`); nessuna variante separata per Soloist ([2.11.0](https://github.com/Lelonio/Square/releases/tag/v2.11.0)). Le note dicono «Soloist is **experimental**» e «Each Soloist build expires after about 90 days; Square downloads the new one by itself».

### 4.3 Termini di Spotify e rischio per l'account

Cosa sappiamo (fonti nella sezione 1.1):

- Soloist è **ufficiale** e la chiave è **personale**: usarlo con la propria chiave e il proprio account è proprio quello per cui Spotify lo ha fatto.
- Ma **Android non è una piattaforma di Soloist**, e farlo girare con una glibc ritoccata dentro un'altra app non è previsto da nessuna parte. Le pagine lette non lo vietano esplicitamente, ma nemmeno lo permettono.
- Il resto di Fluidify resta **non ufficiale** come oggi: librespot continua a fare login, catalogo, comandi Connect, download (che decifrano l'audio: è la parte più delicata già oggi). I comandi Connect che Square manda a Soloist si presentano con `feature_identifier: "square"` (`SoloistEngine.playBody`): in Fluidify mettere un identificativo neutro o quello che usano le app di Spotify è una scelta da fare consapevolmente (vedi sotto).
- **Un vantaggio**: con Soloist lo streaming non usa più le «chiavi audio» chieste da librespot, che è proprio il punto dove Spotify sta stringendo (Square ha addirittura un player WebSDK per gli account a cui Spotify rifiuta le chiavi, `d54007ea`). Quindi Soloist può **ridurre** l'esposizione per l'ascolto in streaming; non la riduce per i download.
- Rischio stimato: **basso–medio**, impatto **alto** (l'account Premium di Alessio). Nessuna notizia pubblica di account sospesi per questo uso è emersa nelle fonti lette (vedi 4.2).

Cosa facciamo: Soloist spento di serie; un testo chiaro nella guida («Soloist è di Spotify, Fluidify lo fa girare in un modo che Spotify non prevede»); identificativo dei comandi Connect deciso da noi e documentato (proposta: `fluidify`, onesto; imitare le app ufficiali sarebbe peggio se notato); prove sull'account che sceglie Alessio (D6).

### 4.4 Sicurezza del download dei binari

Il binario di Soloist gira **con l'identità di Fluidify**: se fosse maligno potrebbe leggere tutto quello che Fluidify ha (il login Spotify di librespot, il Client ID, la cronologia, i dati AirPods, i download) e usare la rete. Non può toccare le altre app né il sistema.

Origine e fiducia oggi: un solo indirizzo fisso del CDN di Spotify, HTTPS. Spotify **non pubblica hash né firme**. Fluidify non ha una configurazione di rete che accetti certificati aggiunti dall'utente (nessun `networkSecurityConfig` nel manifest), quindi un proxy «fai da te» non basta per sostituire il file.

Cosa facciamo, in ogni caso:

1. Solo `https://soloist-builds.spotifycdn.com/`; nessun redirect verso altri domini; certificati di sistema.
2. Limiti di dimensione (archivio e binario); dal tar solo il file regolare `soloist` alla radice (come Square).
3. Controlli sul file: ELF 64 bit, `e_machine` AArch64, interprete `/lib/ld-linux-aarch64.so.1`.
4. **SHA-256** calcolato e registrato con data, `Last-Modified`, dimensione; mostrato nella pagina di Soloist.
5. **Build precedente tenuta** per tornare indietro se la nuova non parte.
6. **Freno d'emergenza**: il `manifest.json` di Fluidify su GitHub, che l'app già legge per gli aggiornamenti (`docs/pampa-store-release.md`), può portare un elenco di hash bloccati o «Soloist sospeso». È la stessa fiducia che già diamo agli aggiornamenti dell'APK.
7. Mai eseguire niente dalla cartella esterna nelle build di rilascio (R4).
8. Se l'indirizzo cambia o risponde 404: si tiene la build attuale fino alla scadenza, poi librespot; un indirizzo nuovo arriva solo con un aggiornamento dell'app (non da configurazione remota: sarebbe un'altra porta d'ingresso).

In più, a scelta di Alessio (domanda D3): accettare **solo hash approvati** pubblicati nel `manifest.json` di Fluidify (più sicuro, ma se nessuno aggiorna l'elenco entro 90 giorni Soloist si ferma), oppure chiedere conferma a ogni nuova build.

Più avanti, se servisse ancora più isolamento: far girare Soloist in una **piccola app compagna** separata (altra identità Android, solo permesso Internet), così un binario maligno non vedrebbe i dati di Fluidify. Costa una seconda app da installare e 3–4 sessioni in più: non la propongo ora, la lascio come possibilità.

### 4.5 Android 17 e targetSdk

- Il S25 di Alessio è già su **Android 17 / API 37** (`docs/airpods-full-integration-status.md`, riga 509): il percorso memfd di `8e847e28` è indispensabile e va provato lì per primo.
- `targetSdk` resta **35** (come Square e come Fluidify oggi). Ogni salita futura di `targetSdk` va provata con Soloist prima di essere fatta.
- Il «phantom process killer» di Android 12+ può uccidere i processi figli delle app; finché c'è il servizio di riproduzione in primo piano non dovrebbe succedere, ma va misurato (sessione lunga in tasca, schermo spento).

---

## 5. Come sfruttarlo davvero

### 5.1 Lossless

- Spotify dà FLAC fino a **24 bit / 44,1 kHz** ai Premium dei paesi dove il lossless è attivo. Soloist lo sceglie da un file di preferenze interno: livello **5 = lossless** (`SoloistRuntime.writeQuality`, chiave `audio.play_bitrate_enumeration`, scoperta da spotatui). Non è documentato da Spotify: va verificato a ogni build (R9).
- **Con le AirPods il lossless non si sente**: il Bluetooth ricodifica (AAC per le AirPods; anche LDAC è con perdita). Serve davvero con un **DAC USB** o le cuffie con cavo. Consiglio: lossless sul Wi-Fi o con un'uscita cablata, alta qualità altrimenti (D4).

### 5.2 La catena audio, fatta meglio di Square

1. **Effetti tutti spenti** → percorso «pulito»: float a 32 bit all'`AudioTrack`; con un DAC USB e Android 14+ apertura **bit-perfect**.
2. **Un effetto acceso** → Square scende a 16 bit **troncando** (`AudioOutput.writeFloat`, `* 32767f` e `toInt()`), senza dither. In Fluidify: catena **in float dall'inizio alla fine** (Bungee lavora già in float internamente; il riverbero è un effetto di Android sulla sessione e accetta tracce float), e se proprio si deve scendere a 16 bit, con **dither**.
3. **Conversione esatta**: Square converte il float in interi moltiplicando per `2^n − 1` (`8388607f`, `2147483647.0`, `32767f`) e tronca: per i campioni positivi l'ultimo bit esce di uno più basso. Inudibile, ma **non è bit-perfect**. In Fluidify si scala per `2^23`, `2^31`, `2^15` (potenze di due) e si arrotonda: un FLAC a 24 bit esce identico.
4. Il bit-perfect vale solo con **normalizzazione spenta** (Square applica un guadagno al float: `setFloatGainDb`; e Soloist ha la sua normalizzazione, `audio.normalize_v2`) e con il **volume di Soloist al 100%** (`pulse.c` applica il volume Connect ai campioni). La pagina di Soloist deve dire chiaramente «bit-perfect: sì/no, perché».

### 5.3 Come si dimostra che arriva davvero lossless

Prove in ordine, dalla più facile:

1. **Soloist dice cosa apre**: righe `codec: flac` e bitrate medio (tipicamente centinaia di kbps fino a oltre 1.000 per un 24 bit) nel registro; il badge mostra «FLAC 24/44,1».
2. **Il formato in arrivo**: il pacchetto `H` di `pulse.c` dice 44.100 Hz, 2 canali, float.
3. **La prova del reticolo** (la più convincente, senza strumenti): un FLAC decodificato dà campioni che stanno **esattamente** su una griglia (multipli di `1/2^23` per un master a 24 bit, `1/2^15` per uno a 16 bit); un audio con perdita (OGG) decodificato no. Un contatore nella build di prova misura la percentuale di campioni sulla griglia prima della catena e la mostra nella pagina diagnostica. Il 100% sul reticolo a 16 o 24 bit dimostra che il flusso è PCM senza perdita.
4. **Dopo la catena**: con gli effetti spenti, lo stesso contatore sull'ultimo buffer scritto nell'`AudioTrack` deve dare lo stesso risultato (nessuna modifica); `dumpsys media.audio_flinger` mostra il formato della traccia e, con un DAC USB, la modalità bit-perfect.
5. **Al DAC**: se Alessio ha un DAC USB con indicatore di frequenza/bit, lo si guarda; con il Bluetooth si dimostra solo il codec usato (`dumpsys bluetooth_manager`), non il lossless, perché non esiste.

### 5.4 Le funzioni nuove: quali hanno senso per Fluidify

| Funzione | Con Soloist | Ha senso? | Perché |
|---|---|---|---|
| **Lossless** | sì | **Sì** | È il motivo principale. |
| **Jam** | Soloist ospita e si unisce | **Sì** (S7) | Funzione sociale vera, che librespot non sa fare; QR e condivisione ci sono nell'engine 4.0. |
| **Mix / automix** | Soloist mixa le playlist «Mix» come l'app Spotify | **Sì**, costa poco | Basta suonare la playlist come contesto di Spotify e leggere quando Soloist mixa. |
| **Shuffle intelligente** | `context_enhancement: RECOMMENDATION` | **Sì**, costa poco | Square lo ha in `6de91320`. |
| **DJ con la voce** | Soloist lo fa tutto da solo | **Forse** (S7, dopo) | Oggi Fluidify il DJ non lo mostra; con librespot non funzionerebbe, quindi va mostrato solo quando suona Soloist. |
| **Ascolti contati da Spotify** | automatico | **Sì** | Nessun lavoro, attenzione al doppio conteggio. |
| **Normalizzazione di Spotify** | sì | Sì | Coerente fra i due motori. |
| **Soloist sull'orologio** | — | **No** | 32 bit, memoria, batteria. |
| **Download con Soloist** | — | **No** | La cache di Soloist non è un offline; restano su librespot. |
| **Video musicali** | — | **No** | Fuori da Soloist (Fluidify li ha con il suo `PlayerKind.VIDEO`). |
| **File locali con Soloist** | — | **No** | Soloist non li legge. |

---

## 6. Come lo si prova sui dispositivi

### 6.1 La build di prova

- **`applicationId` diverso** dall'app vera `dev.pampa.fluidify`, che non si tocca: lo stesso suffisso della build di prova dell'engine 4.0 (lavoro A4 dell'orchestratore, proposta `.e4`), con `-Pfluidify.soloist=true`.
- **Nome Connect diverso** («S25 (Fluidify prova)»), così sull'account si distinguono l'app vera e quella di prova.
- **Niente schemi `spotify:` né link `open.spotify.com`** nella build di prova (regola dell'orchestratore).
- Il login a Spotify di Fluidify usa un indirizzo di ritorno locale (`http://127.0.0.1:<porta>/login`, `OAuthLoopbackReceiver.kt`): non dipende dal nome del pacchetto, quindi funziona anche nella build di prova.
- **L'orologio**: con un `applicationId` diverso l'app dell'orologio vera non parla con la build di prova. Le prove Wear si fanno con una build di prova dell'orologio con lo stesso suffisso, o si rimandano all'unione.
- Il login di Fluidify, la creazione della chiave Soloist e il collegamento li fa **Alessio**.

### 6.2 I passi

| # | Prova | Cosa si misura |
|---|---|---|
| 1 | Installazione e avvio; guida in 3 passi; download | Tempo del download, SHA-256 registrato, giorni alla scadenza mostrati |
| 2 | Collegamento dall'app Spotify del PC sulla stessa Wi-Fi; poi apposta il caso della #261: scegliere il dispositivo sbagliato, e collegare un altro account | Tempo al «collegato»; nell'elenco c'è un solo dispositivo del telefono; messaggi giusti nei due casi sbagliati; annuncio ritirato dopo |
| 3 | Prima riproduzione (playlist, album, brano singolo) | Tempo al primo suono, «FLAC 24/44,1» nel badge, prova del reticolo |
| 4 | Pausa, play, seek, salti (anche rapidi, 5 di fila) | Latenza (obiettivo < 300 ms per pausa/play), nessun brano sbagliato |
| 5 | Effetti: velocità 0,8 e 1,25, pitch, riverbero, karaoke, crossfade 6 s | Si sentono; testi a tempo (scarto < 200 ms dopo 3 minuti); percorso lossless che si spegne e si riaccende |
| 6 | Coda mista: brano scaricato in mezzo | Passaggio Soloist→librespot→Soloist senza buchi né doppioni |
| 7 | Rete: modalità aereo durante l'ascolto, poi di nuovo online | Passaggio a librespot sui download, ritorno a Soloist |
| 8 | Connect: dal PC prendere la musica del telefono e ridargliela; volume dal PC | Posizione e coda conservate; volume |
| 9 | AirPods Pro 3: togliere un auricolare, gesti, cambio d'uscita | Pausa e ripresa; il ponte AirPods vede l'uscita giusta |
| 10 | Notifica, schermata di blocco, widget, Android Auto (DHU) | Comandi e copertina giusti |
| 11 | Ritorno a librespot: chiudere a forza il processo Soloist due volte | Messaggio chiaro, librespot suona, «Riprova» funziona |
| 12 | Scadenza simulata (la build di prova finge «0 giorni») | Nuovo download forzato, ritorno a librespot nel frattempo |
| 13 | Un'ora di ascolto a schermo spento, Wi-Fi, poi un'ora con i dati | mAh/ora (`batterystats`), MB/ora, temperatura, nessuna uccisione del processo |
| 14 | Jam (in S7) con un secondo account | Creazione, QR, ingresso, uscita |

### 6.3 Quanto dura

- **Galaxy S25** (Android 17, il dispositivo principale): 3–4 ore in **due incontri** (passi 1–8 il primo, 9–13 il secondo), più una mezz'ora per le Jam in S7.
- **Galaxy Tab S9**: 1,5–2 ore in **un incontro** (passi 1, 3–7, 10, 11, 13): serve a vedere un secondo Android e un secondo schermo.
- **Ripetizione breve** (30 minuti) a ogni nuova build di Soloist nei primi mesi, e a ogni aggiornamento di Android.

---

## 7. Le fasi del lavoro

Stime in **sessioni d'agente** (una sessione ≈ un lavoro lungo e completo di un subagente, con test e revisione). Le fasi S1–S3 non toccano l'interfaccia e possono partire presto; S4 in poi dipendono dall'engine 4.0.

| Fase | Consegna | Sessioni | Dipende dall'engine 4.0? | Chi |
|---|---|---|---|---|
| **S0** Decisioni | Risposte di Alessio alle domande della sezione 8; il piano aggiornato | — | No | Orchestratore + Alessio |
| **S1** Runtime | Modulo `:soloist`; glibc ricostruita da Debian con hash e patch verificate; C compilato dall'NDK; prova «identico a Square»; proprietà `fluidify.soloist`; `LICENSES/Square-Soloist.md` | 2–3 | Tocca `settings.gradle.kts` e `app/build.gradle.kts` come A1/A4: **dopo A2** (engine che compila) | Opus xhigh |
| **S2** Motore | Processo (avvio, arresto, processi rimasti, riavvii), download protetto (4.4), chiave nella cassaforte, WebSocket, lettura del log tollerante, scadenza, ritorno a librespot, annuncio solo nel collegamento, registro diagnostico; test JVM con un Soloist finto | 3 | `engine-vault`, `engine-net` del 4.0: **dopo A2** | Opus xhigh |
| **S3** Audio | Ponte FIFO→`AudioOutput`, catena float, conversione esatta, bit-perfect USB, crossfade e dissolvenze di `pulse.c`, voce, posizione sulla musica, contatore del reticolo | 3 | No (audio puro) | Opus xhigh |
| **S4** Player e servizio | `SoloistPlayer`, `PlayerKind.SOLOIST` nei lease di Fluidify, passaggi per download/file locali/offline, coda ripristinata, ponte AirPods, `ListeningRecorder`, widget, Auto, notifica; patch Rust (skip fade, keep sounding) | 4–5 | Sì: dopo A3 (adozione dell'engine nel servizio) | Opus xhigh |
| **S5** Connect e Wear | `HIDE_DEVICE`, dispositivo del telefono = Soloist, volume remoto, trasferimenti fra telefono, PC e orologio, istantanea Wear | 2 | `engine-wear` 4.0 | Opus high |
| **S6** Interfaccia | Guida in 3 passi con i componenti dell'engine 4.0 (prima volta, impostazioni, pillola d'attività), pagina «Soloist» (account, build, giorni rimasti, SHA-256, bit-perfect, ultimo errore, Riprova), badge e menu qualità, licenze, testi in 8 lingue | 2 | Sì: dopo A3 | Sonnet xhigh (o Opus high) |
| **S7** Funzioni in più | Mix/automix, shuffle intelligente, Jam (QR, link, scansione); DJ se Alessio lo vuole | 2–3 (+1 DJ) | `engine-qr`, condivisione | Opus high (Jam), Sonnet xhigh (resto) |
| **S8** Prove e rilascio | Le prove della sezione 6, correzioni, revisione di sicurezza indipendente (S1–S2), documento per gli utenti, rilascio come beta sperimentale | 2 + incontri con Alessio | Build di prova A4 | Opus high + revisore di un altro modello |

Totale: **circa 18–24 sessioni d'agente**, 4–5 incontri con Alessio (6–8 ore). In calendario, con l'engine 4.0 in parallelo, **3–5 settimane**.

Dove i due lavori si toccano:

- **File di build** (`settings.gradle.kts`, `app/build.gradle.kts`): Soloist parte dal ramo `t3/fluidify-engine-4` dopo A2, non da `master`.
- **`PlaybackService` e l'interfaccia del player**: S4 e S6 dopo A3.
- **Moduli dell'engine 4.0 che servono a Soloist**: `engine-vault` (chiave), `engine-net` (`EngineConditions` per la qualità), `engine-qr` (Jam), `engine-diagnostics` (registro e licenze), le schede «prima volta» e «impostazioni».
- **Moduli che non c'entrano**: `engine-playback` è un servizio ExoPlayer per memo e lezioni, `engine-audio` registra dal microfono, `engine-media` è il selettore di foto. Non servono a Soloist e non vanno usati per la riproduzione di Spotify.
- **Build di prova**: la stessa identità `.e4` di A4.

---

## 8. Domande per Alessio

Ogni domanda ha 2–4 risposte; la prima è quella che consiglio, con il perché.

**D1. Soloist in Fluidify?**
1. **Sì, come funzione sperimentale da attivare nelle impostazioni** (consigliata): chi lo vuole lo accende e segue la guida; tutti gli altri non vedono cambiamenti; si può spegnere subito.
2. Sì, acceso di serie su tutti i telefoni a 64 bit: più persone lo usano, ma la guida (chiave, collegamento) diventa obbligatoria all'inizio e i problemi arrivano a tutti.
3. Solo nella build di prova per ora, nessun rilascio finché non l'hai usato qualche settimana.
4. No.

**D2. Gli effetti con Soloist?**
1. **Gli effetti funzionano anche con Soloist; quando sono tutti spenti l'audio va lossless «pulito»** (consigliata): nessuno perde niente, e il lossless vero c'è quando serve.
2. Con Soloist niente effetti, solo lossless puro: più semplice, ma velocità, riverbero e karaoke spariscono quando suona Soloist.
3. Effetti sì, con un avviso nel player quando un effetto acceso toglie il bit-perfect.

**D3. Il rinnovo del binario di Soloist (ogni 90 giorni)?**
1. **Automatico dal CDN di Spotify, con i controlli e il freno d'emergenza** (consigliata): non devi fare niente, e se qualcosa va storto si blocca da GitHub.
2. Automatico solo per le build approvate (un elenco di hash pubblicato da Fluidify su GitHub): più sicuro, ma qualcuno deve aggiornare l'elenco almeno ogni 90 giorni o Soloist si ferma.
3. Con conferma: una notifica chiede il permesso prima di installare una build nuova.
4. Solo a mano, dalla pagina di Soloist.

**D4. La qualità e i dati?**
1. **Lossless su Wi-Fi o con uscita cablata/USB, «molto alta» sui dati mobili e con le cuffie Bluetooth** (consigliata): il lossless dove si sente, senza consumare 600 MB l'ora sui dati.
2. Sempre lossless.
3. Scelta solo a mano, come oggi per librespot.

**D5. Cosa prendere da Square oltre a Soloist?** (più risposte)
1. **Mix con automix e shuffle intelligente** (consigliata): costano poco e con Soloist vengono «gratis».
2. **Jam** (consigliata): la funzione nuova più bella, ma è la più lunga delle tre.
3. DJ con la voce (solo con Soloist): Fluidify oggi non ha il DJ; da fare dopo.
4. Nient'altro per ora.

**D6. Su quale account si prova?**
1. **Sul tuo account principale, sapendo il rischio** (consigliata se non hai un secondo account Premium): è quello che userai davvero, e Soloist con la tua chiave è l'uso previsto da Spotify.
2. Su un secondo account Premium (per esempio un posto del piano Family): nessun rischio per il tuo, ma serve chi lo presta.

**D7. Dove far girare Soloist?**
1. **Dentro Fluidify, con le protezioni della sezione 4.4** (consigliata): come Square, un'app sola.
2. In una piccola app compagna separata: un binario maligno non vedrebbe i dati di Fluidify, ma ci sono due app da installare e aggiornare, e 3–4 sessioni di lavoro in più.

---

## 9. Dove le fonti non bastano

- **Termini**: nessuna fonte ufficiale dice se far girare Soloist su Android, dentro un'altra app, viola i termini; nessun dato sul rischio di sospensione. Dei [Developer Terms](https://developer.spotify.com/terms) solo una parte è stata letta parola per parola; le Condizioni d'uso di Spotify per gli utenti e la Developer Policy non sono state lette.
- **Chiave**: non sappiamo quanto dura, se Spotify ne limita il numero, né se la pagina `developer.spotify.com/dashboard/soloist` è aperta a tutti i Premium in Italia: lo vedrà Alessio creandola.
- **Lossless in Italia**: non verificato che il lossless sia attivo per l'account di Alessio; lo dirà la prima prova (badge e registro).
- **Interfacce non documentate**: il livello di qualità «5 = lossless» e le righe del log sono comportamento osservato (da Square e spotatui), non interfacce di Spotify.
- **#261**: le cause sono deduzioni (nomi uguali, account diversi); Lelonio non ha risposto e la PR #277 non è unita.
- **Batteria e dati**: nessuna fonte misura Soloist su un telefono; lo misureremo (sezione 6).
- **Android**: il comportamento del «phantom process killer» e di eventuali restrizioni future sui memfd eseguibili non è documentato per questo uso.
- **Telegram di Square**: non letto; lì potrebbero esserci altre segnalazioni.
- **Stime di lavoro**: mie, basate sulla dimensione del codice di Square (circa 6.800 righe nuove nei soli file di Soloist, più circa 2.000 cambiate nel servizio, nel view model e nel core) e sulla complessità del servizio di Fluidify.
