# W1a — Le correzioni di Square nel core

Ramo `t3/fluidify-correzioni-core`, partito da `c74e51a8`. Ogni correzione è un
commit a parte, col codice (C10…) e il commit di Square da cui viene: il codice
è di Lelonio (Square, GPLv3), adattato dove Fluidify è diverso.

## In breve

| # | Cosa | Esito | Commit |
|---|---|---|---|
| C10 | Login «offline per sempre» dopo un aggiornamento | **Fatta** (il codice conferma il difetto, anche sull'orologio) | `720cda50` |
| C11 | Una risposta strana di Spotify fa cadere la connessione | **Fatta** | `9b36f459` |
| C16 | Le chiavi audio già avute non vengono ricordate | **Fatta** | `cee39fc1` |
| C15 | Scorrere i brani in pausa consuma chiavi audio | **Fatta** (adattata al player di Fluidify) | `02fe35ae` |
| C17 | Se la connessione cade mentre carica, il brano suona «chiuso» | **Fatta** | `f8f1396b` |
| C18 | Quando Spotify rifiuta i brani l'app non lo dice | **Fatta** (avviso semplice, niente schermate nuove) | `bef0e2cf` |
| C21 | La notifica dei download conta tutto | **Fatta** (solo il conteggio) | `1a27131b` |
| C12 | Login fermo sulla pagina 127.0.0.1 | **Fatta** (il codice conferma il difetto) | `abc56063` |
| C20 | «Precedente» spento sul primo brano | **Bloccata**: serve toccare l'interfaccia | — |

«Ripeti uno» (C19) non è stato toccato, come deciso.

## Le correzioni, una per una

### C10 — Dopo un aggiornamento si resta «offline» per sempre — fatta

- **Il difetto c'era?** Sì. librespot scriveva il file del login
  (`credentials.json`) svuotandolo prima di riscriverlo. Se il telefono chiude
  l'app proprio in quell'istante (l'installazione di un aggiornamento lo fa),
  resta un file vuoto. Telefono e orologio guardavano solo «il file c'è?», non
  «il file è buono?»: quindi niente schermata di login e solo «sei offline».
  Alessio non l'ha mai visto, ma il codice lo permetteva davvero.
- **Cosa cambia:** il file nuovo si scrive accanto e poi prende il posto del
  vecchio in un colpo solo; un file vuoto o rotto non conta più come accesso.
- **File:** `native/vendor/librespot-core/src/cache.rs`,
  `app/…/auth/EngineCredentials.kt`, `wear/…/standalone/WatchAuth.kt`
  (l'orologio è un'aggiunta di Fluidify: Square non ha l'orologio),
  `native/vendor/README.md`.
- **Test:** Rust `saving_credentials_replaces_the_file_and_leaves_nothing_beside_it`;
  JVM `EngineCredentialsTest` (telefono), `WatchAuthTest.anEmptyCredentialFileIsNoCredential`
  (orologio).

### C11 — Una risposta strana fa cadere tutta la connessione — fatta

- **Il difetto c'era?** Sì: la chiave audio e il codice d'errore si leggevano
  senza controllare quanto era lunga la risposta. Con una risposta corta il
  programma andava in crash proprio nella parte che legge tutto quello che
  arriva da Spotify, e la connessione cadeva.
- **Cosa cambia:** una risposta della misura sbagliata vale come «chiave
  rifiutata» e passa per i tentativi che Fluidify già fa.
- **File:** `native/vendor/librespot-core/src/audio_key.rs` (più un piccolo
  aiuto solo per i test in `session.rs`), `native/vendor/README.md`.
- **Test:** Rust, 4 test sulle risposte corte, senza codice d'errore e intere.

### C16 — Le chiavi audio già avute non vengono ricordate — fatta

- **Il difetto c'era?** Sì: ogni volta che si tornava a un brano già sentito,
  Fluidify chiedeva a Spotify un'altra chiave. Spotify ne concede poche in poco
  tempo, poi rifiuta e fa aspettare.
- **Cosa cambia:** le ultime 64 chiavi restano in memoria finché l'app è aperta
  (mai salvate sul telefono). Un brano già sentito non costa più niente.
- **File:** `native/vendor/librespot-core/src/audio_key.rs`, `native/vendor/README.md`.
- **Test:** Rust `a_key_already_had_is_not_asked_for_again`,
  `the_oldest_keys_are_forgotten_first`.

### C15 — Scorrere i brani in pausa consuma le chiavi — fatta

- **Il difetto c'era?** Sì: in pausa, ogni «successivo» caricava comunque il
  brano, e ogni caricamento è una chiave. Scorrere dieci brani in pausa ne
  spendeva dieci, e poi il brano scelto poteva non partire.
- **Cosa cambia:** in pausa lo schermo cambia brano subito, ma il motore viene
  avvisato **una volta sola**, quando premi play. Se torni al brano che il
  motore aveva già, basta il play, senza caricare niente. Se un altro
  dispositivo (o le cuffie) fa ripartire la musica, parte il brano che vedi.
- **Adattamenti a Fluidify:** il player di Fluidify è diverso da quello di
  Square (salti raggruppati, coda mandata al motore, Connect): mentre un salto
  aspetta non si manda al motore l'ordine della coda (lo si manda tutto al
  play), e le notizie del vecchio brano non spostano la barra.
- **File:** `core/…/playback/LibrespotPlayer.kt`.
- **Test:** JVM `C15PausedSkipTest` (tre salti in pausa = nessun caricamento,
  poi uno solo al play; ritorno al brano di prima = solo play; salto mentre
  suona = subito come prima).

### C17 — Connessione caduta durante il caricamento — fatta

- **Il difetto c'era?** Sì: se la connessione cadeva mentre si aspettava la
  chiave, Fluidify suonava il file ancora cifrato («chiuso»): rumore che il
  lettore non capisce, silenzio e salto al brano dopo.
- **Cosa cambia:** anche una chiave persa per la connessione caduta ferma il
  caricamento, che viene ritentato come gli altri casi.
- **File:** `native/vendor/librespot-playback/src/player.rs`, `native/vendor/README.md`.
- **Test:** nessun test automatico (servirebbe una sessione Spotify vera); va
  provato sul telefono (vedi sotto).

### C18 — Quando Spotify rifiuta i brani l'app non lo dice — fatta

- **Il difetto c'era?** Sì: il brano restava fermo all'inizio e basta.
- **Cosa cambia:** il motore avvisa l'app quando Spotify rifiuta le chiavi
  mentre stai aspettando un brano (i rifiuti dei soli download non contano).
  L'app mostra **un avviso breve** (lo stesso tipo di messaggio degli altri
  errori di riproduzione), una volta per ogni serie di rifiuti:
  - «Spotify al momento non permette di riprodurre i brani. Riprova tra qualche
    minuto. Se continua, esci e accedi di nuovo.»
  - Se da quando l'app è aperta **nessuna** chiave è mai arrivata e i rifiuti
    durano da 70 secondi: «Spotify non permette a questo account di riprodurre
    brani in app come Fluidify. Non dipende dall'app: con un altro account
    Premium potrebbe funzionare.» Questo resta ricordato anche chiudendo l'app,
    finché un brano non suona.
- **Niente schermate nuove.** Le frasi sono in inglese, italiano, tedesco,
  spagnolo, francese, hindi, portoghese e turco (riprese dalle traduzioni di
  Square, con «Fluidify» al posto di «Square»).
- **L'orologio** per ora non mostra niente (il meccanismo c'è, ma servirebbero
  testi e un posto dove mostrarli sull'orologio).
- **File:** `native/vendor/librespot-core/src/audio_key.rs`,
  `native/vendor/librespot-playback/src/player.rs`, `native/src/engine.rs`,
  `core/…/playback/LibrespotPlayer.kt`, `core/…/playback/CoreHost.kt`,
  `app/…/SquareApplication.kt`, `app/src/main/res/values*/strings.xml`,
  `native/vendor/README.md`.
- **Test:** Rust `refusals_are_reported_once_per_run_and_only_to_a_waiting_listener`;
  JVM `C18KeyRefusedTest`.

### C21 — La notifica dei download conta tutto — fatta

- **Il difetto c'era?** Sì: il numero era «tutti i brani di tutte le playlist
  offline». Con 500 brani già scaricati e una playlist nuova da 30 si vedeva
  «500 di 530».
- **Cosa cambia:** conta solo quello che questo giro di download deve
  scaricare («0 di 30»); se aggiungi altro mentre scarica, si somma allo stesso
  conteggio.
- **Non incluso:** lo stesso commit di Square cambia anche il ritmo dei download
  dopo un rifiuto (voce O4 dell'elenco): non era in questo lavoro.
- **File:** `app/…/download/DownloadQueue.kt`.
- **Test:** JVM `C21DownloadCountTest`.

### C12 — Login fermo sulla pagina 127.0.0.1 — fatta

- **Il difetto c'era?** Sì, nel codice: dopo il login di Spotify il browser
  torna all'app passando da una piccola pagina su 127.0.0.1. Fluidify prendeva
  la **prima** connessione del browser come quella giusta e la aspettava fino a
  5 minuti. Molti browser aprono prima una connessione «di riserva» vuota: la
  pagina restava ferma. Se quella connessione si chiudeva vuota, il login
  falliva. Alessio non l'ha mai visto (probabilmente col suo browser non
  capita), ma il codice lo permetteva.
- **Cosa cambia:** ogni connessione ha 5 secondi per parlare; quello che non è
  il ritorno dal login (per esempio l'iconcina del sito) riceve una risposta e
  viene chiuso; solo il ritorno vero chiude l'attesa.
- **File:** `app/…/auth/OAuthLoopbackReceiver.kt`.
- **Test:** JVM `OAuthLoopbackReceiverTest` (3 test nuovi: connessione vuota
  prima, connessione chiusa vuota, `/favicon.ico`; i 4 vecchi restano).

### C20 — «Precedente» spento sul primo brano — bloccata

- **Il difetto c'è:** sul primo brano della coda il tasto «precedente» è grigio,
  invece di riportare il brano all'inizio.
- **Perché è bloccata:** in Fluidify il tasto si accende o spegne nella
  schermata del player (`PlayerScreen.kt`), e il comando del tasto è in
  `SquareApp.kt` (chiede «vai al brano prima», che sul primo brano non fa
  niente). Sono file dell'interfaccia Compose, che in questo lavoro non si
  toccano perché l'interfaccia passa all'engine 4.0 in un altro ramo. Cambiare
  solo `PlayerState.kt` accenderebbe il tasto **senza che faccia niente**, e
  cambierebbe anche i gesti sulla copertina e sul mini player (scorrere verso
  destra sul primo brano), senza poterlo provare.
- **Cosa serve (2 righe, da fare nel ramo dell'interfaccia):**
  - `PlayerScreen.kt`, tasto «precedente»: `enabled = state.hasPrevious || state.hasItem`
    (come Square `f915b407`).
  - `SquareApp.kt`, `onPrevious` del player: se `player.hasPreviousMediaItem()`
    allora `seekToPreviousMediaItem()`, altrimenti `seekTo(0)` (è già quello
    che fa `PlaybackTransport.skip` per l'orologio).

## Build e test

- **Rust** (`librespot-core`, toolchain MSVC, solo i moduli toccati):
  9 test su 9 verdi (`cache::`, `audio_key::`). Il crate `native/` intero
  compila sul PC (`cargo check`), `engine.rs` compreso.
- **JVM** (corsa `fy-w1a-test`, su JDK 21): 64 test, 63 verdi.
  - Nuovi, tutti verdi: `EngineCredentialsTest` 4/4, `OAuthLoopbackReceiverTest`
    7/7 (3 nuovi per C12), `C15PausedSkipTest` 3/3, `C18KeyRefusedTest` 2/2,
    `C21DownloadCountTest` 1/1, `WatchAuthTest` 6/6 (orologio).
  - Già esistenti, verdi: `LocalSpotifyAuthorityTest` 12/12,
    `ManualOfflineDownloadQueueTest` 4/4, `I04PlaybackIntentRegressionTest` 24/25.
  - **Uno rosso, ma c'era già prima:**
    `I04PlaybackIntentRegressionTest.pauseThenAConfirmedNewPlayDuringFadeUsesTheLatestPlay`
    (pausa e play premuti mentre il player cambia brano). Sembrava toccato da
    C15, quindi l'ho rifatto girare col player com'era prima di questo lavoro
    (commit `c74e51a8`, corsa `fy-w1a-base-i04`): fallisce uguale. Non è
    causato da queste correzioni e qui non l'ho sistemato.
- **Android** (corsa `fy-w1a-build`, solo `arm64-v8a`): **verde**.
  `:app:assembleDebug` e `:wear:assembleDebug` compilano, core Rust compreso
  (`cargoBuild`); escono `app-debug.apk` e `wear-debug.apk`. Nessuna
  installazione e nessuna pubblicazione. Non è una build di prova con
  suffisso `.e4`: per provare sul telefono senza toccare l'app vera serve
  quella.
- **Per far girare le build in questo worktree** sono serviti: il sottomodulo
  `engine` scaricato al commit già registrato (`d4ac0351`, nessuna modifica),
  un `local.properties` con il solo `sdk.dir` (ignorato da git) e `JAVA_HOME`
  sul JDK 21 di Android Studio per i test che usano Android 36 (come in
  `docs/listening-history-S1-R1.md`).

## Cosa provare sul telefono

Con una build di prova di questo ramo (circa 25 minuti in tutto):

1. **C15 — salti in pausa (3 min).** Fai partire una playlist, metti in pausa,
   premi «successivo» 6–8 volte di fila. Lo schermo deve seguire subito. Premi
   play: deve partire il brano mostrato, senza attese lunghe. Poi in pausa vai
   avanti di uno e torna indietro di uno, e premi play: deve ripartire il brano
   di prima dal punto dov'era.
2. **C15 con un altro dispositivo (2 min).** In pausa, salta due brani sul
   telefono, poi premi play dal PC o dall'orologio: deve suonare il brano
   mostrato sul telefono.
3. **C16 — chiavi ricordate (2 min).** Alterna due brani (avanti, indietro,
   avanti…) una decina di volte: devono partire subito ogni volta.
4. **C17 — connessione che cade (3 min).** Premi «successivo» e subito dopo
   attiva la modalità aereo per 5–10 secondi, poi toglila. Il brano non deve
   essere saltato in silenzio: deve ripartire o dire che non riesce.
5. **C18 — avviso dei rifiuti (facoltativo, 5 min).** Difficile da provocare:
   salta molto in fretta 30–40 volte di fila mentre suona. Se Spotify comincia a
   rifiutare, deve comparire **una volta** l'avviso «Spotify al momento non
   permette di riprodurre i brani…», non uno per brano.
6. **C21 — conteggio download (5 min).** Con brani già scaricati, scegli di
   scaricare una playlist nuova: la notifica deve contare solo i brani della
   nuova playlist («0 di N»), non tutti quelli sul telefono.
7. **C12 — login (5 min).** Esci dall'account e rientra: dopo il login di
   Spotify la pagina 127.0.0.1 deve chiudersi da sola e tornare all'app. Se
   puoi, prova anche con un altro browser (Firefox, Samsung Internet).
8. **C10 — aggiornamento (2 min).** Installa la build sopra quella che c'è
   (senza disinstallare): l'app deve restare connessa, e anche l'orologio.

## Note per l'orchestratore

- Toccati fuori dal core, per C18: `app/…/SquareApplication.kt` (un metodo
  nuovo) e gli `strings.xml` dell'app (due frasi per lingua, accanto a
  `premium_required`). Possibili piccoli conflitti col ramo dell'engine 4.0 se
  cambia gli stessi punti.
- `native/vendor/README.md`: patch 6–9 di `librespot-core` e una riga nella
  patch «a refused key ends the load» di `librespot-playback`.
- I test Rust dei crate vendorizzati si lanciano dalla cartella del crate, con
  `cargo +stable-x86_64-pc-windows-msvc test --locked --no-default-features --features rustls-tls-webpki-roots`
  (dal workspace `native/` non si può: non sono membri; il toolchain GNU di
  serie non ha `dlltool`).

## Domande per Alessio

1. **C20:** va bene farla insieme all'interfaccia dell'engine 4.0 (sono due righe
   nella schermata del player), invece che adesso?
2. **C18 sull'orologio:** vuoi che anche l'orologio dica «Spotify non permette di
   riprodurre i brani» quando succede mentre suona da solo, o basta il telefono?
