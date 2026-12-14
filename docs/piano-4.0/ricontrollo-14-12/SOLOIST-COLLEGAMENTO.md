# Soloist non si collega sul Galaxy S25 (14/12)

Indagine in sola lettura sul codice del ramo `t3/fluidify-4` (`a62dd912`) e sui log in `Documents/Fluidify-prove/log-14-12/`. Non ho fatto build, non ho usato dispositivi e non ho fatto commit. Dai log cito solo righe tecniche.

## 1. Riassunto

- **Il processo in abbinamento non va in crash. Esce con codice 0**, cioè «abbinamento finito». Lo si capisce da cosa fa il motore dopo l'uscita. Con codice 0 segna `paired = true` e riparte subito in modo normale (`SoloistEngine.kt:792-796`). È proprio quello che dice il registro: `process exited` e, nello stesso secondo, `process started` senza `pairing advertised`. Con un codice diverso da 0 il motore avrebbe annullato l'abbinamento e non sarebbe ripartito (`:797-799`). Probabilmente il PC ha davvero mandato le credenziali, e Soloist ha fatto quello che Spotify documenta per `--pair`: «autentica, salva le credenziali ed esce».
- **Il guasto vero viene dopo, nel modo normale. Il WebSocket privato non risponde mai.**
  - Fluidify conferma l'account solo quando il WebSocket dice `logged_in` (`SoloistEngine.kt:879`, `:1012-1018`, `:1055`).
  - `control connection opened` torna ogni 10-11 secondi, per circa 9-10 volte, e poi smette. È l'impronta di una connessione Unix accettata dal kernel e mai servita da Soloist.
  - Così l'abbinamento non risulta mai concluso. Dopo 10 minuti scatta il limite, e `forgetPairing()` ferma Soloist e **cancella le credenziali appena ricevute** (`:1112-1115`, `:1188-1200`). Al giro successivo si ricomincia da capo.
  - Per tutto il tempo suona librespot.
- **Il crash di `crashpad-handler` non c'entra con la riproduzione, ma va tolto.**
  - Soloist rilancia sé stesso (`/proc/self/exe`, cioè il nostro `libsqlaunch.so`) come gestore dei crash.
  - Il processo figlio eredita `LD_PRELOAD=libsqguard.so` e `LD_LIBRARY_PATH`. Il linker di Android carica allora la glibc (`libsqc.so`), e il resolver IFUNC di `memcpy` della glibc legge un puntatore nullo.
  - Oggi quindi crashpad non parte mai e non manda rapporti a Spotify.
- **«Su altre reti» è probabilmente una conseguenza, non la causa.**
  - Quando il processo `--pair` esce, Fluidify ritira l'annuncio NSD (`SoloistEngine.kt:780`, `:1151`). Il Soloist normale che riparte con le credenziali è visibile solo dai server di Spotify, quindi «non sulla rete locale».
  - Un server ZeroConf in ascolto solo su loopback non spiegherebbe l'uscita con codice 0. Senza la richiesta `addUser` dal PC, il processo sarebbe rimasto vivo fino ai 10 minuti.
- **R8 è poco probabile come causa.** Il download, la chiave, `engine.json` e il worker funzionano tutti con la build minificata. Soloist non ha JNI, e i messaggi del WebSocket si leggono come albero JSON, senza riflessione.
- **Il registro non mostra il testo** perché S8 ha scelto di tenere solo etichette fisse (`SoloistDiagnostics.kt:192-197`, `SoloistEngine.kt:868-871`). Anche il numero della chiamata rifiutata e il messaggio di `SQLAUNCH` si perdono. `lastError` non viene mai scritto.

Nessuna di queste parti di S8 era mai stata provata sul telefono: B33-B37 sono «mai iniziate» (`PIANO-VS-CODICE.md:240`).

## 2. Ipotesi, dalla più probabile

### H1 · Il proxy del WebSocket su socket Unix non funziona: Soloist non accetta mai su `control.sock` (molto probabile)

**Come funziona** (introdotto in S8, `830a864b`):

1. Fuori dall'abbinamento, il lanciatore crea `control.sock`, chiama `listen(…, 8)` e mette il numero in `SQ_CONTROL_FD`. Poi installa un filtro seccomp che rifiuta **ogni** `listen()` con EACCES (`launch.c:282-303`).
2. Soloist parte con `-w 127.0.0.1:39716` (`SoloistProcess.kt:182`).
3. `libsqguard.so` intercetta `bind()` sull'indirizzo «segnaposto» 127.0.0.1:39716 e lo sostituisce con il socket Unix tramite `dup3`. Intercetta anche `listen`, `getsockname` e `accept4` (`guard.c:82-132`).
4. L'app si collega a `control.sock` con OkHttp. Ignora la porta: si collega sempre al file (`SoloistSocket.kt:26-61`).

**Cosa dicono i dati:**

- **Il ritmo di 10-11 s.**
  - `SOCKET_OPENED` si registra all'**inizio** del tentativo, non quando l'handshake riesce (`SoloistEngine.kt:967-986`).
  - Il client OkHttp non imposta `readTimeout`, quindi vale quello predefinito: 10 s (`SoloistSocket.kt:31-44`). Il kernel accetta la connessione nella coda del listener anche se Soloist non chiama `accept()`. OkHttp manda la richiesta di upgrade, aspetta 10 s e fallisce.
  - `socketLost` → `watchPortFile` riprova dopo 500 ms (`:949-960`, `:989-998`). In tutto fanno 10,5 s per giro.
- **Lo stop dopo circa 2 minuti** (dalle 14:21:50 alle 14:23:26, circa 9-10 tentativi).
  - Il listener ha backlog 8, quindi il kernel tiene al massimo 9 connessioni in attesa. Una connessione Unix chiusa dal client resta in coda finché nessuno la accetta.
  - Al decimo tentativo `LocalSocket.connect()` si blocca per sempre: `UnixSocket.connect` ignora il timeout (`SoloistSocket.kt:68-75`). Il fallimento non arriva più e i tentativi smettono.
  - Se Soloist accettasse e poi si bloccasse nell'handshake, la coda non si riempirebbe e i tentativi continuerebbero per 10 minuti.
- Il listener è vivo: con un listener chiuso la connessione verrebbe rifiutata subito, a ritmo di 0,5 s. **Quindi c'è, ma nessuno lo usa.**

**Perché Soloist non lo usa.** Non si decide senza il suo log. Le possibilità, in ordine:

1. **La `bind()` di Soloist non corrisponde al segnaposto.** `guard.c:84-87` vuole `AF_INET`, una lunghezza esatta di 16 e 127.0.0.1:39716. Non corrisponde se Soloist:
   - usa un socket IPv6 dual-stack (`::ffff:127.0.0.1`, lunghezza 28);
   - passa `sizeof(sockaddr_storage)`;
   - risolve «127.0.0.1» in un altro modo.

   In questi casi la `bind` vera riesce, ma la `listen` vera prende EACCES dal seccomp e il server WebSocket non parte. Il log lo direbbe in una delle righe `log process reported a problem`.
2. **La sostituzione riesce, ma un passo successivo fallisce su un socket Unix.** Per esempio `setsockopt` con opzioni TCP o IP sul listener, o un controllo sul tipo di socket. Il server allora rinuncia senza chiamare `accept`.
3. **Soloist avvia il WebSocket solo dopo un passo che fallisce.** Per esempio ZeroConf o il server di `soloist ctl`. Nel modo normale anche quei `listen()` prendono EACCES. Il ritmo dei problemi, uno ogni circa 2 s e poi uno ogni 2 minuti, ricorda un ritentativo con attesa crescente.

**Che cosa comporta:**

- Senza WebSocket `socketAuthenticated` resta falso, `onAccount` non conferma (`SoloistEngine.kt:879`) e `finishPairing()` non arriva mai (`:914`).
- L'abbinamento resta aperto e, dopo 10 minuti, `stopPairing` → `forgetPairing` cancella `data/`, cioè la sessione salvata (`:1112-1115`, `:1194-1200`). È il `process stopped` delle 14:31:17.
- Prima della conferma, inoltre, l'audio e i comandi restano chiusi (S8 punto 2).

### H2 · `--pair` esce con 0 anche quando l'abbinamento non è completo (possibile, da escludere)

Il motore considera 0 come «credenziali salvate» (`SoloistEngine.kt:793-795`). Le due uscite sono arrivate dopo 32 s e dopo 15 s: tempi compatibili con un tocco sul PC, e alle 14:21:41-49 c'è un gruppo di righe di problema. Il PC che resta su «Connessione…» può anche voler dire che `addUser` è arrivato, ma che l'accesso successivo non è riuscito. **Non si chiude senza il testo del log.** Le righe da cercare sono `ZeroConf service on port`, `addUser`, `logged in as`, `CURL error` e il codice d'uscita.

Indipendentemente da H1 c'è anche un difetto di progetto: un'uscita con 0 senza conferma porta comunque alla cancellazione dopo 10 minuti.

### H3 · Il crash di crashpad (certo, ma innocuo per la riproduzione)

- **Cosa dice il tombstone** (4 volte: 15:21:17, 15:21:49, 15:36:00, 15:36:15; una per ogni avvio):
  - `Cmdline: …/lib/arm64/libsqlaunch.so --type=crashpad-handler --database=/data/user/0/dev.pampa.fluidify/files/soloist/data/crashpad`;
  - `ppid: 1` (crashpad avvia il gestore con un doppio fork);
  - `fault addr 0x80`, `#00 pc 9c16c libsqc.so (BuildId dfbd3ffa…)`, `#01 linker64 plain_relocate_impl`, `#03 find_libraries`, `#04 __linker_init_post_relocation`.
- **Cosa c'è all'offset.** Ho controllato `soloist/runtime/glibc/arm64-v8a/libsqc.so` (stesso BuildId) con `llvm-readelf`. L'offset `0x9c160` (180 byte) è il simbolo `memcpy@@GLIBC_2.17` di tipo **IFUNC**, e la libreria ha 2 rilocazioni `R_AARCH64_IRELATIVE`. Il linker di Android chiama il resolver di `memcpy` della glibc, che legge le informazioni sulla CPU da `_rtld_global_ro` del loader della glibc. Qui quel loader non c'è, quindi legge un nullo più 0x80.
- **Come la glibc arriva nel linker di Android.**
  1. Il lanciatore rimette `LD_PRELOAD` e `LD_AUDIT` con il loro nome vero e imposta `LD_LIBRARY_PATH` (`launch.c:410-425`).
  2. Il processo Soloist li conserva nel suo ambiente.
  3. Crashpad rilancia `/proc/self/exe`, cioè `libsqlaunch.so`, un eseguibile bionic.
  4. Il linker di Android precarica `libsqguard.so`, che richiede `libc.so.6` (`llvm-readelf -d`: `NEEDED libc.so.6`).
  5. Lo trova in `home/lib` grazie a `LD_LIBRARY_PATH`: è il link a `libsqc.so`.
- **Effetti.** Per la riproduzione nessuno: il processo normale è rimasto vivo per 10 minuti con lo stesso crash. Restano però 4 tombstone per avvio e una riga `failed to connect to tombstoned: Permission denied`. Anche senza il crash il gestore non partirebbe: il lanciatore rifiuterebbe l'avvio per la mancanza di `SQ_BUILD_SIZE`. **Oggi quindi nessun rapporto parte verso Spotify.** Con una correzione sbagliata dell'ambiente potrebbe partire, perciò conviene bloccarlo apposta.

### H4 · mDNS o interfaccia sbagliata («Su altre reti») (poco probabile come causa prima)

- **Chi annuncia.** Annuncia l'app con `NsdManager`, non Soloist (`ZeroConf.kt:27-58`):
  - tipo `_spotify-connect._tcp`;
  - porta letta dalla riga `ZeroConf service on port N path P` (`SoloistLog.kt:60`, `SoloistEngine.kt:850-852`, `:1143-1149`);
  - TXT `CPath`, `VERSION=1.0`, `Stack=SP`;
  - nome `SoloistConnectName.of(...)`, cioè «Galaxy S25 · Soloist (Fluidify)» (`SoloistPolicy.kt:202-203`).

  Il nome diverso da «Galaxy S25 (Fluidify)» di librespot è voluto, per evitare il caso #261 di Square. B4 lo prevede.
- **L'indirizzo** lo sceglie Android (tutti gli indirizzi del telefono).
- **Su quale indirizzo ascolta il server HTTP di Soloist** non si vede: in `--pair` non c'è seccomp e `guard.c` lascia passare `bind` e `listen`. Se ascoltasse solo su 127.0.0.1, il PC non potrebbe mai mandare `addUser` e Soloist non uscirebbe con 0 (vedi H2).
- **Perché «Su altre reti».** Il ritiro dell'annuncio quando il processo `--pair` esce spiega bene la sezione: dopo, il dispositivo è noto solo ai server di Spotify. Due cose non si vedono:
  - le richiamate di registrazione NSD sono vuote, quindi un `onRegistrationFailed` passa inosservato (`ZeroConf.kt:43-50`);
  - non si sa se, **prima** del tocco, il PC mostrasse il telefono in una sezione locale.

  Se non lo mostrava, c'è anche un problema di multicast tra Wi-Fi e cavo, e va escluso con la prova al punto 4.

### H5 · R8 (improbabile)

- **Cosa funziona già, minificato.**
  - Il download e il controllo della build («build installed»).
  - La chiave: nel registro non c'è `missing key`.
  - `engine.json` con il proprietario giusto: altrimenti `launch()` si sarebbe fermato a `SoloistEngine.kt:531` e nessun processo sarebbe partito.
  - `SoloistRenewalWorker` (logcat: `Worker result SUCCESS`).
- **Cosa non dipende da nomi o riflessione.**
  - `:soloist` non ha metodi `external` né `loadLibrary`, e nessun nome di classe passa al nativo.
  - `SoloistMessages` legge `JsonObject` a mano.
  - Le classi `@Serializable` sono coperte da `soloist/consumer-rules.pro` e dalle regole di kotlinx.
- **Resta una sola prova da fare.** La build `release` (`app/build.gradle.kts:136-139`) è l'unica minificata; `debug` `.e4` (`:122-125`) e `dev` non lo sono. Se l'`.e4` di prova fa lo stesso identico percorso, R8 è escluso.

## 3. Correzioni proposte

In ordine di urgenza. Le prime due sono il minimo per poter leggere la causa di H1 e H2.

1. **Mostrare il testo del log, ripulito.**
   - Dove si perde: `SoloistEngine.kt:868-871` (`Seccomp`, `LaunchError`, `Problem` diventano solo etichette) e `SoloistDiagnostics.kt:182`.
   - Proposta: aggiungere a `SoloistDiagnostics` un `problem(error: Boolean, text: String)` che salva `SoloistLog.message(line)` passato da un filtro di pulizia.
   - Il filtro di pulizia sostituisce:
     - la chiave (`SoloistKeys.redact`);
     - il nome utente dell'app e quello letto dal log;
     - e-mail;
     - sequenze esadecimali o base64 lunghe 16 caratteri o più (device id, token, blob);
     - indirizzi IP e MAC;
     - la query delle URL;
     - il percorso di `home`, che diventa `~`.

     Poi taglia a 200 caratteri e unisce i duplicati consecutivi («×N»).
   - Mostrare anche il numero di `SQSECCOMP syscall=N` e il testo dopo `SQLAUNCH`, che non contengono dati personali.
   - Mettere in `lastError` l'ultimo errore ripulito: oggi non si scrive mai (`SoloistEngine.kt:114`, `SoloistScreens.kt:188`).
   - Test: in `SoloistLogTest` righe vere con e-mail, username e device id che devono uscire mascherate.
2. **Solo nelle build debuggable**: copiare l'intero stdout di Soloist in un file privato, `files/soloist/soloist.log`, con rotazione da 1 MB e cancellazione a ogni `forgetPairing`, leggibile con `run-as`. Si fa nel thread `soloist-log-reader` (`SoloistEngine.kt:727-741`).
3. **Il socket di controllo (H1)**, dopo aver letto il log:
   - se la `bind` non corrisponde, allargare il riconoscimento in `guard.c:84-87`: accettare `AF_INET6` con `::ffff:127.0.0.1` o `::1` sulla porta 39716 e lunghezze maggiori di 16;
   - se fallisce un `setsockopt`, intercettarlo in `guard.c` e restituire 0 per le opzioni TCP e IP sul socket di controllo;
   - in ogni caso, scrivere su stderr una riga `SQGUARD bind matched/unmatched family=… len=…`, così il log lo dice da sé.
   - Lato app:
     - impostare `readTimeout(0)` e un timeout esplicito per l'handshake;
     - rispettare il timeout in `UnixSocket.connect` (connessione non bloccante, oppure un thread con attesa massima);
     - registrare `SOCKET_OPENED` in `onOpen` e `SOCKET_ERROR` con la classe dell'eccezione in `onFailure`.
   - Senza queste modifiche un listener mai servito blocca un thread di OkHttp per sempre.
4. **L'abbinamento non deve cancellare un accesso buono per un difetto locale.** Se `--pair` esce con 0 e il processo normale non conferma entro i 10 minuti, oggi `forgetPairing()` cancella tutto. Meglio fermare Soloist, tenere `data/` finché la causa non è chiara e mostrare «Collegato, ma Fluidify non riesce a parlare con Soloist». Va deciso con Alessio, perché tocca la regola di S8 sulla sessione senza proprietario confermato.
5. **Crashpad (H3).**
   - (a) In `libsqguard.so`, un costruttore che, dopo che il loader della glibc li ha letti, toglie dall'ambiente `LD_PRELOAD`, `LD_AUDIT` e `LD_LIBRARY_PATH`. Questo vale per ogni figlio di Soloist, non solo per crashpad.
   - (b) Intercettare `execve` ed `execv` (e `posix_spawn` se serve) e rifiutare con `EACCES` gli argomenti che contengono `--type=crashpad-handler`, scrivendo `SQGUARD crashpad blocked`.
   - (c) Come rete di sicurezza, nel lanciatore: se `argv[1]` comincia con `--type=`, uscire con 0 senza leggere stdin. Ma con l'ambiente sporco il crash avviene prima di `main`, quindi la (a) resta necessaria.
   - Va anche verificato nella pagina «Command line» di Spotify se esiste un'opzione per disattivare i rapporti dei crash: non l'ho potuto controllare offline.
6. **NSD visibile.**
   - Registrare `onServiceRegistered` (con il nome finale, perché Android può aggiungere « (2)») e `onRegistrationFailed(code)` come eventi PAIRING (`ZeroConf.kt:43-50`).
   - Registrare anche l'eccezione di `registerService` invece di ingoiarla (`:49`).
7. **R8.** Nessuna correzione finché la prova al punto 4 non dice il contrario. Per sicurezza si può aggiungere a `soloist/consumer-rules.pro` un `-keep` di `SoloistEngine$EngineState` e dei record di `SoloistDownload` e `SoloistRenewal`: costa poco.

## 4. Cosa serve per confermare sul telefono

**Basta una build di prova `.e4` debuggable**: `debug`, con `-Pfluidify.soloist=true`. Ha un `applicationId` suo, quindi servono una chiave Soloist e un abbinamento nuovi. Con `run-as dev.pampa.fluidify.e4` si leggono i file privati e `/proc/<pid>/fd` dei processi di Soloist, che hanno lo stesso uid. `/proc/net/*` resta invece vietato anche con `run-as`. Con la `.e4` si fa anche la prova di R8: se il comportamento è identico, R8 è escluso.

Con la build attuale, senza correzioni, alcune cose si vedono già:

1. `adb logcat -b crash -b main -v threadtime --uid <uid della .e4>` durante tutta la guida (come il file del 14/12).
2. **Durante il modo normale** (dopo `process exited` e `process started`):
   - `adb shell run-as dev.pampa.fluidify.e4 ls -l files/soloist/ files/soloist/data/`: c'è `control.sock`? C'è `ws.port`, e con che porta?
   - `adb shell run-as dev.pampa.fluidify.e4 sh -c 'for p in $(pidof libsqlaunch.so); do echo $p; ls -l /proc/$p/fd; done'`: il socket `control.sock` è tra i descrittori di Soloist? Quanti `socket:[…]` ci sono?
   - `adb shell run-as dev.pampa.fluidify.e4 cat /proc/<pid>/environ | tr '\0' '\n' | grep -E '^(LD_|SQ_)'`: conferma l'ambiente che eredita crashpad.
   - `adb shell run-as dev.pampa.fluidify.e4 cat /proc/<pid>/status | grep -i seccomp`: `Seccomp: 2` e `Seccomp_filters` nel modo normale.
3. **Durante l'abbinamento**, da un PC con Bonjour, `dns-sd -B _spotify-connect._tcp` e poi `dns-sd -L "<nome>" _spotify-connect._tcp`. Oppure, con un browser mDNS su un altro telefono, si vede se l'annuncio arriva e con quale porta. Poi, dal PC, `curl "http://<ip del telefono>:<porta><CPath>?action=getInfo"`: se risponde, il server ZeroConf ascolta sulla Wi-Fi.
4. **Annotare cosa mostra il PC prima del tocco**: una sezione locale o solo «Su altre reti».

Dopo le correzioni 1 e 2 (meglio insieme, nella stessa `.e4`):

5. `adb shell run-as dev.pampa.fluidify.e4 cat files/soloist/soloist.log`. Le righe da cercare:
   - `ZeroConf service on port` e `addUser` (o simili) prima dell'uscita, e il codice d'uscita del processo `--pair` (da aggiungere al registro: `exited (code N)`);
   - nel modo normale, `websocket server listening on …` e le righe `SQGUARD bind …`, `E [...]`, `W [...]` subito dopo;
   - `logged in as …`, che il registro mostra mascherato;
   - `SQSECCOMP syscall=N`: sono le chiamate rifiutate dal sandbox di Android. Il nostro filtro su `listen` risponde con EACCES senza segnale, quindi **non** compare qui. Si vede solo come errore di Soloist o nella riga `SQGUARD`.
6. Il registro della pagina Soloist ora con i testi ripuliti, da copiare come il 14/12.

Se il log conferma la possibilità 1 di H1, la prova sul telefono della correzione 3 è breve: abbinamento, `control connection opened` una volta sola, `pairing completed`, `account confirmed`, e musica su Soloist (B4-B5).
