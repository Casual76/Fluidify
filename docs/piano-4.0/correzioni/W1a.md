# W1a — Le correzioni di Square nel core

Ramo `t3/fluidify-correzioni-core`, partito da `c74e51a8`. Ogni correzione è un
commit a parte, col codice (C10…) e il commit di Square da cui viene: il codice
è di Lelonio (Square, GPLv3), adattato dove Fluidify è diverso. Dopo la
revisione indipendente (3/12 sera) ci sono altri commit «revisione» che
correggono quello che il revisore ha trovato; sono descritti qui sotto, nella
correzione a cui appartengono.

## In breve

| # | Cosa | Esito | Commit |
|---|---|---|---|
| C10 | Login «offline per sempre» dopo un aggiornamento | **Fatta** (il codice conferma il difetto, anche sull'orologio) | `720cda50` + revisione |
| C11 | Una risposta strana di Spotify fa cadere la connessione | **Fatta** | `9b36f459` |
| C16 | Le chiavi audio già avute non vengono ricordate | **Fatta** | `cee39fc1` |
| C15 | Scorrere i brani in pausa consuma chiavi audio | **Fatta** (adattata al player di Fluidify) | `02fe35ae`, `a8f1a902` + revisione |
| C17 | Se la connessione cade mentre carica, il brano suona «chiuso» | **Fatta** | `f8f1396b` |
| C18 | Quando Spotify rifiuta i brani l'app non lo dice | **Fatta** (avviso semplice, niente schermate nuove) | `bef0e2cf` + revisione |
| C21 | La notifica dei download conta tutto | **Fatta** (solo il conteggio) | `1a27131b` + revisione |
| C12 | Login fermo sulla pagina 127.0.0.1 | **Fatta** (il codice conferma il difetto) | `abc56063` + revisione |
| C20 | «Precedente» spento sul primo brano | **Non qui**: la fa l'agente dell'interfaccia (A3) | — |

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
  vecchio in un colpo solo. Conta come accesso solo un file completo: tipo di
  credenziale giusto, nome dell'account e chiave non vuota. Un file vuoto,
  tagliato o `{}` non conta. È lo stesso controllo che già facevano la parte
  degli account (`LocalSpotifyAuthority.readKeptIdentity`) e, sull'orologio,
  quella dei download (`WatchDownloadAuthority`): ora «connesso» e «download
  permessi» dicono la stessa cosa.
- **File:** `native/vendor/librespot-core/src/cache.rs`,
  `app/…/auth/EngineCredentials.kt`, `wear/…/standalone/WatchAuth.kt`,
  `wear/…/downloads/WatchDownloadAuthority.kt` (l'orologio è un'aggiunta di
  Fluidify: Square non ha l'orologio), `native/vendor/README.md`.
- **Test:** Rust `saving_credentials_replaces_the_file_and_leaves_nothing_beside_it`;
  JVM `EngineCredentialsTest` (vuoto, tagliato, `{}`, senza chiave, completo),
  `WatchAuthTest` (file vuoto e `{}` sull'orologio).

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
- **Cosa cambia:** le ultime 64 chiavi restano in memoria **per la durata della
  connessione a Spotify** (mai salvate sul telefono). Quando la connessione si
  rifà (cambio di rete, ritorno dalla modalità aereo…) il motore apre una
  sessione nuova e la memoria riparte vuota. Finché la connessione regge, un
  brano già sentito non costa più niente.
- **File:** `native/vendor/librespot-core/src/audio_key.rs`, `native/vendor/README.md`.
- **Test:** Rust `a_key_already_had_is_not_asked_for_again`,
  `the_oldest_keys_are_forgotten_first`.

### C15 — Scorrere i brani in pausa consuma le chiavi — fatta

- **Il difetto c'era?** Sì: in pausa, ogni «successivo» caricava comunque il
  brano, e ogni caricamento è una chiave. Scorrere dieci brani in pausa ne
  spendeva dieci, e poi il brano scelto poteva non partire.
- **Cosa cambia:** in pausa lo schermo cambia brano subito, ma il motore viene
  avvisato **una volta sola**, quando premi play. Se torni al brano che il
  motore aveva già, basta il play, senza caricare niente (il brano riparte dal
  punto scelto: con «precedente», dall'inizio).
- **Quando il salto in attesa parte, e quando si butta via** (dopo la
  revisione):
  - parte quando premi play, quando finisce una telefonata (o un'altra app che
    aveva preso l'audio lo restituisce), e quando un altro dispositivo o le
    cuffie fanno ripartire **lo stesso brano** su cui il motore era in pausa;
  - si butta via, e lo schermo torna a seguire quello che suona davvero, quando
    un altro dispositivo prende la musica (Connect), quando si riprende il
    brano dell'account, quando il motore si ferma del tutto, e quando parte un
    **altro** brano scelto altrove. Prima, in questi casi il vecchio salto
    poteva partire dopo e riportare il motore su un brano lasciato.
- **Perché al play si ricarica tutta la coda:** il motore è fermo su un brano
  che può essere lontano diversi posti, e mentre il salto aspetta la coda può
  essere cambiata (l'ordine non viene mandato al motore finché il salto
  aspetta). Un solo caricamento della coda com'è adesso è l'unico comando che
  arriva sul brano giusto qualunque cosa sia successa nel frattempo; costa una
  chiave, la stessa del brano che si vuole sentire. Se invece si è tornati al
  brano che il motore ha già, non si carica niente.
- **Adattamenti a Fluidify:** il player di Fluidify è diverso da quello di
  Square (salti raggruppati, coda mandata al motore, Connect): le notizie del
  vecchio brano non spostano la barra mentre il salto aspetta.
- **File:** `core/…/playback/LibrespotPlayer.kt`.
- **Test:** JVM `C15PausedSkipTest`, 9 casi: salti in pausa senza
  caricamenti e uno solo al play (anche con la coda presa da Connect); ritorno
  al brano di prima = solo play; salto mentre suona = subito; play da un altro
  dispositivo sullo stesso brano; un altro brano fatto partire altrove; musica
  passata a un altro dispositivo e tornata; motore fermato; fine di una
  telefonata.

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
- **Cosa cambia:** quando Spotify rifiuta la chiave del brano che stai
  aspettando, l'app mostra **un avviso breve** (lo stesso tipo di messaggio
  degli altri errori di riproduzione), una volta per ogni serie di rifiuti:
  - «Spotify al momento non permette di riprodurre i brani. Riprova tra qualche
    minuto. Se continua, esci e accedi di nuovo.»
  - Se da quando l'app è aperta **nessuna** chiave è mai arrivata e i rifiuti
    durano da 70 secondi: «Spotify non permette a questo account di riprodurre
    brani in app come Fluidify. Non dipende dall'app: con un altro account
    Premium potrebbe funzionare.» Questo resta ricordato anche chiudendo l'app,
    finché un brano non suona, e si cancella quando esci dall'account.
- **Quando l'avviso non compare** (dopo la revisione):
  - se la rete non risponde: conta solo un rifiuto vero di Spotify. Una chiave
    che non arriva in tempo continua a essere ritentata, ma non dice «colpa
    dell'account»;
  - per il precaricamento del brano dopo e per i download: conta solo il
    caricamento del brano da suonare adesso;
  - se la musica sta già suonando, o se non stai aspettando nessun brano.
- **Niente schermate nuove.** Le frasi sono in inglese, italiano, tedesco,
  spagnolo, francese, hindi, portoghese e turco (riprese dalle traduzioni di
  Square, con «Fluidify» al posto di «Square»).
- **L'orologio** per ora non mostra niente (il meccanismo c'è, ma servirebbero
  testi e un posto dove mostrarli sull'orologio). Quando esci dall'account
  sull'orologio, anche lì il ricordo del rifiuto si cancella.
- **File:** `native/vendor/librespot-core/src/audio_key.rs`,
  `native/vendor/librespot-playback/src/player.rs`, `native/src/engine.rs`,
  `core/…/playback/LibrespotPlayer.kt`, `core/…/playback/KeyRefusalNotes.kt`,
  `core/…/playback/CoreHost.kt`, `app/…/SquareApplication.kt`,
  `app/…/auth/EngineCredentials.kt`, `wear/…/standalone/WatchAuth.kt`,
  `app/src/main/res/values*/strings.xml`, `native/vendor/README.md`.
- **Test:** Rust `refusals_are_reported_once_per_run_and_only_to_a_waiting_listener`,
  `only_a_refusal_spotify_sent_counts_as_one`; JVM `C18KeyRefusedTest`.

### C21 — La notifica dei download conta tutto — fatta

- **Il difetto c'era?** Sì: il numero era «tutti i brani di tutte le playlist
  offline». Con 500 brani già scaricati e una playlist nuova da 30 si vedeva
  «500 di 530».
- **Cosa cambia:** conta solo quello che questo giro di download deve
  scaricare («0 di 30»). Se aggiungi altro mentre scarica, si somma allo stesso
  conteggio; se togli una playlist o un brano mentre scarica, esce anche dal
  conteggio.
- **Non incluso:** lo stesso commit di Square cambia anche il ritmo dei download
  dopo un rifiuto (voce O4 dell'elenco): non era in questo lavoro.
- **File:** `app/…/download/DownloadQueue.kt`.
- **Test:** JVM `C21DownloadCountTest` (brano già sul telefono non contato;
  brano tolto durante il giro).

### C12 — Login fermo sulla pagina 127.0.0.1 — fatta

- **Il difetto c'era?** Sì, nel codice: dopo il login di Spotify il browser
  torna all'app passando da una piccola pagina su 127.0.0.1. Fluidify prendeva
  la **prima** connessione del browser come quella giusta e la aspettava fino a
  5 minuti. Molti browser aprono prima una connessione «di riserva» vuota: la
  pagina restava ferma. Se quella connessione si chiudeva vuota, il login
  falliva. Alessio non l'ha mai visto (probabilmente col suo browser non
  capita), ma il codice lo permetteva.
- **Cosa cambia:**
  - ogni connessione ha 5 secondi per parlare; quello che non è il ritorno dal
    login (per esempio l'iconcina del sito) riceve una risposta e viene chiuso;
  - l'attesa intera ha **una scadenza sola** (5 minuti), che non riparte a ogni
    connessione;
  - un ritorno con un codice di controllo (`state`) diverso da quello del
    login in corso riceve un «non trovato» e l'attesa continua: un'altra app
    del telefono non può far fallire il login;
  - la prima riga della richiesta si legge al massimo per 8 KB.
- **File:** `app/…/auth/OAuthLoopbackReceiver.kt`, `app/…/auth/SpotifyOAuth.kt`
  (passa il codice di controllo al ricevitore).
- **Test:** JVM `OAuthLoopbackReceiverTest` (6 test nuovi: connessione vuota
  prima, connessione chiusa vuota, `/favicon.ico`, codice di controllo
  sbagliato o mancante, tante connessioni che non allungano la scadenza, riga
  troppo lunga; i 4 vecchi restano).

### C20 — «Precedente» spento sul primo brano — non qui

La fa l'agente dell'interfaccia (A3), perché tocca la schermata del player.

## Build e test

- **Rust** (`librespot-core`, toolchain MSVC, solo i moduli toccati): vedi la
  fine del documento.
- **JVM** e **Android**: vedi la fine del documento.
- **Il test rosso che c'era già prima:**
  `I04PlaybackIntentRegressionTest.pauseThenAConfirmedNewPlayDuringFadeUsesTheLatestPlay`
  (pausa e play premuti mentre il player cambia brano). L'ho rifatto girare col
  player com'era prima di questo lavoro (commit `c74e51a8`, corsa
  `fy-w1a-base-i04`): fallisce uguale. Non è causato da queste correzioni e qui
  non l'ho sistemato.
- **Per far girare le build in questo worktree** sono serviti: il sottomodulo
  `engine` scaricato al commit già registrato (`d4ac0351`, nessuna modifica),
  un `local.properties` con il solo `sdk.dir` (ignorato da git) e `JAVA_HOME`
  sul JDK 21 di Android Studio per i test che usano Android 36 (come in
  `docs/listening-history-S1-R1.md`).

## Cosa provare sul telefono

Con una build di prova di questo ramo (circa 35 minuti in tutto):

1. **C15 — salti in pausa (3 min).** Fai partire una playlist, metti in pausa,
   premi «successivo» 6–8 volte di fila. Lo schermo deve seguire subito. Premi
   play: deve partire il brano mostrato, senza attese lunghe. Poi, in pausa a
   metà di un brano, premi «successivo» una volta e poi «precedente», e premi
   play: deve ripartire il brano di prima, **dall'inizio**.
2. **C15 con un altro dispositivo (3 min).** In pausa, salta due brani sul
   telefono, poi premi play dal PC o dall'orologio: deve suonare il brano
   mostrato sul telefono.
3. **C15, musica passata al PC e tornata (4 min).** In pausa sul brano 3,
   scorri fino al 7. Continua l'ascolto sul PC, lascia andare qualche brano,
   poi riporta la musica sul telefono: deve continuare il brano che suonava sul
   PC, **non** tornare al 7.
4. **C15, telefonata (3 min).** Mentre suona, fatti chiamare (o avvia un
   vocale in un'altra app). Durante la chiamata, con la musica in pausa, premi
   «successivo» due volte. A fine chiamata deve ripartire il brano mostrato,
   senza sentire nemmeno un attimo quello vecchio.
5. **C16 — chiavi ricordate (2 min).** Alterna due brani (avanti, indietro,
   avanti…) una decina di volte: devono partire subito ogni volta.
6. **C17 — connessione che cade (3 min).** Premi «successivo» e subito dopo
   attiva la modalità aereo per 5–10 secondi, poi toglila. Il brano non deve
   essere saltato in silenzio: deve ripartire o dire che non riesce.
7. **C18 — avviso dei rifiuti (facoltativo, 5 min).** Difficile da provocare:
   salta molto in fretta 30–40 volte di fila mentre suona. Se Spotify comincia a
   rifiutare, deve comparire **una volta** l'avviso «Spotify al momento non
   permette di riprodurre i brani…», non uno per brano. Con la rete debole (o
   la modalità aereo durante un caricamento) l'avviso **non** deve comparire.
8. **C21 — conteggio download (5 min).** Con brani già scaricati, scegli di
   scaricare una playlist nuova: la notifica deve contare solo i brani della
   nuova playlist («0 di N»). Mentre scarica, togli quella playlist dai
   download: il conteggio deve scendere o la notifica sparire.
9. **C12 — login (5 min).** Esci dall'account e rientra: dopo il login di
   Spotify la pagina 127.0.0.1 deve chiudersi da sola e tornare all'app. Se
   puoi, prova anche con un altro browser (Firefox, Samsung Internet).
10. **C10 — aggiornamento (2 min).** Installa la build sopra quella che c'è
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

1. **C18 sull'orologio:** vuoi che anche l'orologio dica «Spotify non permette di
   riprodurre i brani» quando succede mentre suona da solo, o basta il telefono?

## Esito di test e build

Dopo le correzioni della revisione (3/12 sera):

- **Rust** (`librespot-core`, solo i moduli toccati): 10 test su 10 verdi
  (`cache::`, `audio_key::`). Il crate `native/` intero compila sul PC
  (`cargo check`), `engine.rs` e `player.rs` compresi.
- **JVM** (corsa `fy-w1a-rev-test`, su JDK 21): 89 test, 88 verdi.
  - Telefono: `EngineCredentialsTest` 6/6, `OAuthLoopbackReceiverTest` 10/10,
    `LocalSpotifyAuthorityTest` 12/12, `C15PausedSkipTest` 9/9,
    `C18KeyRefusedTest` 4/4, `C21DownloadCountTest` 2/2,
    `ManualOfflineDownloadQueueTest` 4/4, `I04PlaybackIntentRegressionTest` 24/25.
  - Orologio: `WatchAuthTest` 7/7, `WatchDownloadAccountBoundaryTest` 10/10.
  - L'unico rosso è il test di `I04` che falliva già prima di questo lavoro
    (vedi «Build e test»).
- **Android** (corsa `fy-w1a-rev-build`, solo `arm64-v8a`): **verde**.
  `:app:assembleDebug` e `:wear:assembleDebug` compilano; il core Rust è stato
  ricompilato davvero (`librespot-core`, `librespot-playback` e la libreria
  nativa), ed escono `app-debug.apk` e `wear-debug.apk`. Nessuna installazione
  e nessuna pubblicazione. Non è una build di prova con suffisso `.e4`: per
  provare sul telefono senza toccare l'app vera serve quella.
