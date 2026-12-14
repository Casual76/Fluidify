# Soloist che non si collega: le correzioni (14/12)

Ramo `t3/fluidify-soloist-collega`, partito da `origin/t3/fluidify-4` a `70d0075e`. Lavoro fatto sulla VM Linux,
senza dispositivi. Parte dalla diagnosi `ricontrollo-14-12/SOLOIST-COLLEGAMENTO.md`, scritta sul PC e non ancora su
`origin`: l'ho letta per intero nell'attività del thread d'indagine.

## Cosa cambia per chi usa l'app

- **Soloist dovrebbe finalmente rispondere a Fluidify.** Ho trovato una causa precisa del canale privato muto, e la
  correzione è provata contro il kernel Linux, lo stesso del telefono (sezione H1). Va ancora confermata sul S25.
- **Un collegamento riuscito non si butta più via.** Se il PC ha collegato Soloist ma Fluidify non riesce a parlargli
  entro 10 minuti, Soloist si ferma e le credenziali **restano**. La guida e la pagina di Soloist dicono «Collegato,
  ma Fluidify non riesce a parlare con Soloist», con «Riprova». È una scelta da confermare con Alessio (più sotto).
- **La guida dice lo stato vero.** Nel passo del collegamento, «Collega» compare solo se il telefono non è collegato.
  Altrimenti la guida dice «in attesa del PC», «collegato, Fluidify sta avviando Soloist», «collegato ma Fluidify non
  riesce a parlare con Soloist» oppure «collegato, Soloist è pronto».
- **Nel passo della chiave c'è un tasto per il sito di Spotify**, ben visibile: «Crea la chiave sul sito di Spotify»,
  con la freccia dei link esterni e l'indirizzo scritto sotto.
- **Il registro della pagina di Soloist dice cosa è successo**, con le parole di Soloist ripulite: niente account,
  token, indirizzi o numeri lunghi. Mostra anche l'ultimo errore. Nelle build di prova `.e4` c'è anche il log completo
  in un file privato.
- **Crashpad non parte più**, nemmeno per sbaglio: nessun rapporto di crash verso Spotify, niente tombstone a ogni
  avvio.

## Le correzioni, punto per punto

### H1 — il canale privato (WebSocket su `control.sock`): **causa trovata**

**Cosa ho fatto per capirlo.** Ho scaricato sulla VM il binario pubblico di Soloist, lo stesso che scarica l'app da
`soloist-builds.spotifycdn.com` (v2.0.0, 33 MB). Non l'ho eseguito: ho solo letto i simboli e le stringhe.

- Il server WebSocket di Soloist è **Boost.Asio / Boost.Beast**: ci sono `Boost.Beast`, `asio::detail::socket_ops` e
  la riga `api: websocket server listening on %s:%d`.
- Soloist chiama `socket`, `bind`, `listen`, `accept`, `epoll_ctl` e `setsockopt` della glibc. Sono quindi tutte
  chiamate che `libsqguard` può intercettare.

**La causa.** Asio mette ogni socket nel suo insieme `epoll` appena lo **apre**, prima del `bind`. La guardia di S8,
al `bind` su 127.0.0.1:39716, mette il listener privato al posto del socket di Soloist con `dup3`. `dup3` chiude il
vecchio file, e il kernel lo toglie dall'insieme epoll. Il listener privato che prende il suo posto **non c'è mai
entrato**. Risultato:

- il kernel accetta le connessioni dell'app nella coda del listener (8 posti);
- Soloist aspetta un evento epoll che non arriverà mai, quindi non chiama mai `accept`;
- OkHttp aspetta la risposta all'handshake per 10 s, poi riprova: è il ritmo di 10,5 s del registro;
- dopo circa 9 tentativi la coda è piena e la connessione dell'app resta bloccata per sempre: è lo stop dei tentativi
  dopo circa 2 minuti.

È esattamente l'impronta del 14/12. Il `bind` di Soloist quasi certamente **coincideva** con quello atteso
(Asio passa 16 byte per IPv4): non era la possibilità 1 della diagnosi, ma un caso della possibilità 2.

**La prova.** Ho scritto un piccolo programma che fa quello che fanno il lanciatore e Asio. Il lanciatore apre il
listener e mette il filtro su `listen`. Asio apre il socket, lo mette in epoll, poi fa `bind`, `listen` e `accept`
guidato da epoll. Il programma gira sulla VM con la guardia precaricata.

- Con la guardia **vecchia** (`70d0075e`): `FAIL no epoll event for the waiting connection`, lo stesso sintomo del
  telefono.
- Con quella **nuova**: tutti i casi passano.

**Il limite.** La prova imita Asio: non ho eseguito Soloist, che è un binario arm64 di Spotify, mentre la VM è x86-64.
La causa è quindi molto probabile ma non ancora vista con Soloist vero. La riga
`SQGUARD control bind matched … epoll=moved` sul telefono, seguita da «control connection opened», la conferma.
`epoll=none` seguita da connessioni fallite vorrebbe dire che Soloist registra il socket in un altro modo (sezione
«Cosa guardare»). Il binario scaricato è nella cartella temporanea della VM, non nel
repository.

**Le correzioni in `libsqguard` (`soloist/runtime/c/guard.c`):**

1. **Epoll.** La guardia annota le registrazioni epoll dei socket inet nuovi (`socket` e `epoll_ctl` intercettati,
   con una tabella da 4096 numeri e un lucchetto atomico). Al `bind` sul segnaposto, dopo `dup3`, rimette il listener
   nello stesso insieme, con gli stessi eventi e gli stessi dati. Prima di farlo verifica con `EPOLL_CTL_MOD` che la
   registrazione annotata sia ancora valida.
2. **Riconoscimento tollerante del `bind`.** Accetta i casi della diagnosi: IPv4 con lunghezza 16 o maggiore
   (`sockaddr_storage`), IPv6 `::1` e `::ffff:127.0.0.1`, sempre sulla porta 39716.
3. **Il listener del lanciatore resta aperto**, con close-on-exec. Così un server WebSocket che si ferma e riparte
   nello stesso processo ritrova il canale. Per questo `close()` è intercettato, ma **solo** per le copie del listener:
   toglie la loro registrazione epoll, che altrimenti resterebbe appesa al file ancora vivo. Per ogni altro
   descrittore non c'è nessuna chiamata di sistema in più.
4. **Opzioni TCP sul socket privato.** Un `setsockopt` che il socket Unix rifiuta (per esempio `TCP_NODELAY` sulle
   connessioni) vale come fatto, invece di far cadere la connessione. `getsockopt` fa lo stesso, con il valore a zero.
   `getpeername` dice 127.0.0.1, come già faceva `accept`.
5. **Righe `SQGUARD`**, senza indirizzi tranne il segnaposto di loopback, e al massimo 5 per tipo quando si ripetono:
   - `SQGUARD control bind matched family=ipv4 len=16 epoll=moved`;
   - `SQGUARD control listening` e `SQGUARD control connection accepted`;
   - `SQGUARD bind unmatched family=… len=… port=39716 where=…`, se Soloist chiede il canale in un altro modo;
   - `SQGUARD listen refused family=… port=… where=… type=…`, per ogni ascolto che il filtro blocca. Per esempio
     ZeroConf nel modo normale, che spiega le righe di problema ogni 2 s.

**La protezione di S8 resta.** Nel modo normale il filtro del kernel continua a rifiutare **ogni** `listen` in rete:
la prova `nothing else may listen` lo verifica. Durante `--pair` non cambia niente: la guardia lì non tocca socket ed
epoll.

**Lato app (`SoloistSocket.kt`):**

- la connessione al socket Unix ha ora un tempo massimo di 5 s (`BoundedConnect`). Prima un listener vivo ma mai
  servito bloccava un thread per sempre. C'è al massimo un tentativo appeso alla volta;
- il tempo dell'handshake (10 s) è scritto in modo esplicito. OkHttp lo toglie da solo quando il WebSocket è aperto;
- «control connection opened» si scrive solo quando Soloist risponde all'handshake. Prima si scriveva a ogni
  tentativo, e il registro del 14/12 diceva «opened» per connessioni mai aperte. Ogni tentativo è ora
  «control connection attempt», e un fallimento è «control connection failed: <tipo>: <messaggio ripulito>».

### H3 — crashpad

- **Ambiente pulito (`guard.c`).** Un costruttore di `libsqguard` toglie `LD_PRELOAD`, `LD_AUDIT` e
  `LD_LIBRARY_PATH` dall'ambiente di Soloist subito dopo che il loader della glibc li ha letti: il loader tiene le
  sue copie, quindi Soloist non cambia. Un figlio di Soloist non li eredita più.
- **Crashpad bloccato apposta (`guard.c`).** `posix_spawn` e `posix_spawnp` rifiutano con `EPERM` ogni avvio con
  `--type=crashpad-handler`, e ogni nuovo avvio di `/proc/self/exe`. Scrivono `SQGUARD crashpad blocked` o
  `SQGUARD self run blocked`. Soloist importa solo `posix_spawn`, `posix_spawnp` e `fork` per far partire processi:
  nessun `exec`.
- **Rete di sicurezza (`launch.c`).** Se il lanciatore viene comunque avviato con un primo argomento `--type=…`, esce
  subito con `SQLAUNCH crashpad handler not started`, senza leggere niente.

### Registro leggibile

- **Le parole di Soloist, ripulite.** Errori (`E`), avvisi (`W`), righe del lanciatore e della guardia, e le righe
  che servono per H2 e H4 entrano nel registro con il loro testo, dopo `SoloistScrub` (`SoloistLog.kt`). Il filtro
  toglie, in quest'ordine:
  - la chiave;
  - il percorso della cartella di Soloist, che diventa `~`;
  - l'utente e la query delle URL;
  - le e-mail;
  - i nomi dell'account (quello di Fluidify e quello che dice Soloist);
  - «logged in as …» e `spotify:user:…`;
  - i campi con utente, token, password, credenziali, blob o nome del dispositivo, anche in JSON;
  - «Bearer …»;
  - MAC, IPv4 e IPv6 (tranne loopback e indirizzi vuoti, che servono a capire il canale);
  - gli id esadecimali, quelli con i trattini, quelli di Spotify e quelli base64;
  - i numeri di 7 cifre o più.

  Poi taglia a 200 caratteri. Una riga ripetuta di seguito diventa una sola, con «×N». Il registro che si copia passa
  ancora per il filtro di S8 (`SoloistShareableLog`).
- **`lastError`** ora si scrive: è l'ultimo errore ripulito. La pagina di Soloist lo mostra in «Ultimo errore», la
  guida sotto «Soloist non parte» e sotto «Collegato, ma…».
- **Righe nuove:**
  - «process started: pairing/playback»;
  - «exited: code N, pairing/playback, after S s»;
  - «sandbox refused a system call: syscall N»;
  - «account seen: same/different/unknown», senza il nome.
- **Log completo solo nelle build di prova (`SoloistFullLog.kt`).** Lo scrive solo una build debuggable con il
  pacchetto `.e4`, cioè la `debug`; la `dev` non è debuggable e `run-as` non la legge.
  - File: `files/soloist/soloist.log`, che oltre 1 MB passa a `soloist.log.1`.
  - Contiene tutto ciò che scrivono Soloist, il lanciatore e la guardia, con la chiave mascherata, più le righe
    `==== start …` ed `==== exit code N`.
  - Si cancella con «Dimentica», con l'uscita e con il cambio d'account.
  - In ogni altra build non si scrive mai, e il motore cancella un file rimasto al primo avvio.

### Credenziali: **la scelta da confermare con Alessio**

La scelta l'ha presa l'orchestratore mentre Alessio era fuori. **Va confermata da Alessio.**

| Caso | Prima (S8) | Ora |
|---|---|---|
| `--pair` esce con 0, ma Fluidify non parla con Soloist entro i 10 minuti dell'abbinamento | Soloist fermato, credenziali **cancellate** | Soloist fermato, credenziali **tenute**, «Collegato, ma Fluidify non riesce a parlare con Soloist» con «Riprova» |
| Abbinamento interrotto (servizio chiuso, «Smetti di aspettare») **dopo** che il PC ha collegato | credenziali cancellate | credenziali tenute; al prossimo avvio Soloist ha 10 minuti per farsi raggiungere |
| Nessuno sceglie il telefono nei 10 minuti, o `--pair` esce con un codice diverso da 0 | tutto cancellato | **uguale**: tutto cancellato |
| Uscita dall'account, account diverso in Fluidify, Soloist con un altro account (controllo S8), «Dimentica e ricollega», «Dimentica l'abbinamento» | tutto cancellato | **uguale** |
| Soloist spento dal Laboratorio, offline manuale, freno remoto durante l'abbinamento | tutto cancellato | **uguale** |

La seconda riga è un'estensione mia della stessa scelta, da confermare insieme. Senza, bastava che il servizio si
chiudesse durante i 10 minuti (`SoloistLink.release()` chiama `stopPairing()`) per cancellare un collegamento appena
riuscito.

I dettagli:

- **Lo stato nuovo** è `unreachable` in `engine.json`. Sopravvive al riavvio dell'app.
  - Finché c'è, Soloist non parte da solo: `SoloistFallback.shouldRun` dice no, e il motivo è `NO_CONTROL`.
  - Suona librespot.
  - «Riprova» (`retry()`) lo toglie. Lo tolgono anche una chiave nuova, una build nuova o Soloist riacceso nel
    Laboratorio.
- **Un riavvio non dura all'infinito.** Ogni avvio normale di una sessione non ancora confermata (dopo «Riprova», o
  con l'app riaperta) ha la sua finestra di 10 minuti (`CONTROL_TIMEOUT_MS`). Se scade, torna «non raggiungibile».
  Prima, una sessione non confermata poteva girare senza limite dopo un riavvio dell'app.
- **Margine dopo il PC.** Se il PC collega Soloist proprio alla fine dei 10 minuti, restano comunque almeno 2 minuti
  per raggiungerlo (`CONTROL_GRACE_MS`).
- **Le altre regole di S8 restano com'erano.** Niente audio, comandi o Jam prima della conferma. La sessione resta
  legata all'account di Fluidify (il digest in `engine.json`), e il controllo dell'account diverso non cambia.

### H2 e H4 — solo righe per distinguerle

Non ho cambiato nessun comportamento.

- **H2 (`--pair` esce con 0 senza un abbinamento vero).** Il registro ora dice:
  - «pairing process ended: code 0, Soloist saved its session (N files)» oppure «… but Soloist saved no session».
    È solo il numero di file in `data/`, mai i nomi;
  - «pairing process ended: code N, nothing kept», per un'uscita diversa da 0;
  - le righe di Soloist con `addUser`, `ZeroConf`, `getInfo`, `credentials` e «run with --pair first», ripulite;
  - «account seen: …» quando Soloist dice con chi è entrato.
- **H4 (mDNS, «Su altre reti»).** `NsdAnnouncer` registra la risposta di Android:
  - «announcement registered: port N, name as asked», oppure «name changed by Android» se Android ha cambiato il
    nome, per esempio aggiungendo « (2)»;
  - «announcement failed: code N», o l'eccezione di `registerService`;
  - «pairing: Soloist's sign-in server is up (port N)».

  Il nome annunciato non entra nel registro.

### La guida di Soloist

- **Passo della chiave (`SoloistKeySiteButton`).** Ho usato il tasto dell'engine `FluidButton`, che la scheda dei
  controlli indica per un'azione con superficie. È **pieno** finché è la cosa da fare (nessuna chiave, campo vuoto).
  Dopo diventa tinto, e il tasto pieno passa a «Salva la chiave»: c'è sempre un solo tasto pieno. Ha la freccia
  `ArrowUpRight`, la stessa che l'app usa per i link esterni, e sotto l'indirizzo
  `developer.spotify.com/dashboard/soloist`. Il testo nuovo è «Crea la chiave sul sito di Spotify», in 8 lingue.
- **Passo del collegamento.** C'è un nuovo stato, `SoloistPairPhase`, calcolato da `SoloistGuide.state`:

  | Fase | Titolo | Goccia | Testo |
  |---|---|---|---|
  | Non collegato | «Collega il tuo account» + le 3 righe di istruzioni | «Collega» | — |
  | In attesa del PC | uguale | «Attendo il PC» | «In attesa del PC: nell'app Spotify scegli il telefono col nome qui sopra (fino a 10 minuti)…» + «Smetti di aspettare» |
  | Collegato, senza canale | «Account collegato», senza istruzioni | «Avvio Soloist» | «Collegato al tuo account. Fluidify sta avviando Soloist…» |
  | Collegato, non raggiungibile | «Account collegato» | «Riprova» | «Collegato, ma Fluidify non riesce a parlare con Soloist.» + ultimo errore + «Dimentica e ricollega» |
  | Pronto | «Account collegato» | ✓ «Collegato» | «Collegato. Soloist è pronto.» |

  - Da collegato, «Riprova» chiama `retry()` e non un nuovo abbinamento, che cancellerebbe la sessione.
  - La frase sopra il tasto bloccato diventa «Fluidify deve ancora raggiungere Soloist per finire.».
  - La pagina di Soloist mostra il motivo `NO_CONTROL` con la stessa frase e offre «Riprova».

  Le parole nuove sono in 8 lingue (it, en, pt-BR, fr, de, es, tr, hi), nello stile di quelle che c'erano.
  `salto_soloist_connecting` («Collegamento») non serviva più ed è tolta.

## File toccati

Commit sul ramo:
- `f9534f5c`: guardia nativa, lanciatore e prova nativa;
- `8ba61c2b`: motore, registro, credenziali e prove di `:soloist`;
- `801cc6df`: guida, pagina, 8 lingue e prove dell'app;
- un commit finale con questo rapporto.

| File | Cosa |
|---|---|
| `soloist/runtime/c/guard.c` | epoll, riconoscimento tollerante, listener tenuto, opzioni, righe `SQGUARD`, ambiente pulito, crashpad bloccato |
| `soloist/runtime/c/launch.c` | esce subito se avviato come `--type=…` |
| `soloist/src/main/…/SoloistEngine.kt` | testo nel registro, `lastError`, connessione aperta solo all'handshake, finestra di controllo, credenziali tenute, file completo, righe H2 |
| `soloist/src/main/…/SoloistLog.kt` | eventi `Guard` e `Note`, `SoloistScrub` |
| `soloist/src/main/…/SoloistDiagnostics.kt` | eventi nuovi, righe con testo, «×N» |
| `soloist/src/main/…/SoloistFullLog.kt` (nuovo) | log completo nelle build di prova |
| `soloist/src/main/…/SoloistSocket.kt` | `onOpen`, `BoundedConnect`, tempi espliciti |
| `soloist/src/main/…/SoloistPolicy.kt` | `FallbackReason.NO_CONTROL`, `SoloistFacts.unreachable` |
| `soloist/src/main/…/SoloistScreens.kt` | `SoloistPairPhase`, problema `NO_CONTROL`, «Riprova» sulla pagina |
| `soloist/src/main/…/ZeroConf.kt` | rapporto di `NsdManager` (H4) |
| `soloist/src/main/…/Soloist.kt` | collega il registro completo e il rapporto NSD |
| `app/…/ui/soloist/SoloistGuideSheet.kt` | tasto del sito, passo del collegamento per fasi |
| `app/…/ui/soloist/SoloistSetup.kt` | fatti della guida (`paired`, `unreachable`) |
| `app/…/ui/settings/SoloistSettings.kt` | motivo `NO_CONTROL` |
| `app/src/main/res/values*/strings_soloist_ui.xml`, `salto_estetico.xml` (8 lingue) | parole nuove |
| prove: `soloist/src/test/c/guard_harness.c` (nuovo), `SoloistGuardNativeTest`, `SoloistScrubTest` (nuovi), `SoloistEngineTest`, `SoloistPolicyTest`, `SoloistScreensTest`, `SoloistSaltoEsteticoTest`, `SaltoNarrowPhoneTest` | vedi sotto |

Non ho toccato il sottomodulo `engine`, `SoloistQueue` né le librerie glibc fissate (`runtime/glibc/SHA256SUMS`).

## Prove

Ogni punto ha le sue prove automatiche.

| Punto | Prove |
|---|---|
| **Guardia del socket (nativa)** | `SoloistGuardNativeTest`, 6 prove. Su Linux con `cc` compila `guard.c` per la macchina e lo precarica in `src/test/c/guard_harness.c`, che fa quello che fanno il lanciatore e Asio contro il kernel vero: epoll, socket Unix, seccomp. Su Windows si salta da sola, perché verifica epoll e seccomp di Linux. I casi sono: IPv4 esatto; `sockaddr_storage`; IPv6 `::ffff:127.0.0.1` e `::1`; server riavviato nello stesso processo; `bind` non riconosciuto con `listen` rifiutato; crashpad bloccato; niente variabili del loader nei figli; nessun indirizzo nelle righe `SQGUARD`. Con la guardia di `70d0075e` la prova principale fallisce con «no epoll event for the waiting connection» |
| **Credenziali** | In `SoloistEngineTest`: «connected by the PC but never reached…» (fermato, `data/` tenuta, `NO_CONTROL`, nessuna ripartenza da sola, «Riprova» con altri 10 minuti, l'uscita cancella), «reached in time…» (nessun arresto), «a pairing stopped after the PC's sign-in…», «a pairing nobody answered is still forgotten whole». In `SoloistPolicyTest`: `NO_CONTROL` e `shouldRun` |
| **Pulizia del registro** | `SoloistScrubTest`, 9 prove: account, e-mail, token, IP, MAC, id, numeri, JSON, URL, chiave, cartella; il loopback e gli orari restano; «×N»; righe `SQGUARD` e note; `BoundedConnect`; rapporto NSD senza nome; il log completo solo in debug `.e4` e la sua rotazione. In `SoloistEngineTest`: le parole ripulite e `lastError`, il fallimento del canale con il suo tipo, il file completo con la chiave mascherata e cancellato da «Dimentica», nessun file (e quello vecchio cancellato) fuori dalle build di prova |
| **Testi della guida** | In `SoloistScreensTest`: le fasi del collegamento e «Riprova» sulla pagina. In `SoloistSaltoEsteticoTest`: la goccia per fase, nessuna frase da collegati che inviti a collegarsi (8 lingue), la frase esatta in italiano, il tasto del sito con l'indirizzo. In `SaltoNarrowPhoneTest`: le gocce nuove restano intere a 360 dp e testo al 200% in tutte e 8 le lingue |

Le prove esistenti cambiate sono due. In `SoloistSaltoEsteticoTest`, la goccia in attesa ora dice «Attendo il PC» e
non più «Collegamento». In `SaltoNarrowPhoneTest` ci sono due stati in più. Nessuna prova è stata tolta o saltata.

## Corse sulla VM

Le corse sono passate da `gradle-slots`, con le opzioni delle consegne precedenti:
- Java 21 e `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`;
- `-Pkotlin.daemon.jvmargs=-Xmx4096m --max-workers=2 --no-daemon --no-watch-fs --no-build-cache --continue`;
- `bash gradlew.lf`.

Prima di ogni corsa finale ho tolto gli XML della corsa precedente. Log e XML sono sulla VM in `build/collega/`,
cartella non tracciata.

| Corsa | Esito | Durata | Attesa | Picco RAM | XML JUnit | Manifest release |
|---|---|---:|---:|---:|---|---|
| `fy-soloist-collega-con-soloist` (`-Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a :app:assembleDebug :wear:assembleDebug :app:checkReleaseManifestComponents :wear-protocol:test :soloist:testDebugUnitTest :core:testDebugUnitTest :wear:testDebugUnitTest :app:testDebugUnitTest`) | **PASS** al primo colpo | 17 min 39 s | 0 s | 12.673 MB | **440 classi, 3.257 test**, 0 falliti, 0 saltati | **PASS**, 89 voci, uguali a `release-soloist.txt` |
| `fy-soloist-collega-senza-soloist` (`:app:checkReleaseManifestComponents :app:testDebugUnitTest :wear:testDebugUnitTest`) | **PASS** al primo colpo | 13 min 16 s | 0 s | 9.360 MB | **390 classi, 2.884 test**, 0 falliti, 0 saltati | **PASS**, 85 voci, uguali a `release.txt` |

| Modulo | Con Soloist, classi / test | Senza Soloist, classi / test | Base Salto (con / senza) |
|---|---:|---:|---:|
| `:app` | 350 / 2.681 | 350 / 2.681 | 350 / 2.679 |
| `:core` | 16 / 62 | — | 16 / 62 |
| `:soloist` | 19 / 214 | — | 17 / 188 |
| `:wear` | 40 / 203 | 40 / 203 | 40 / 203 |
| `:wear-protocol` | 15 / 97 | — | 15 / 97 |
| **Totale** | **440 / 3.257** | **390 / 2.884** | 438 / 3.229 · 390 / 2.882 |

La differenza con la base è quella delle prove nuove:
- `:soloist` ha 2 classi nuove (`SoloistGuardNativeTest` e `SoloistScrubTest`) e 26 test in più;
- `:app` ha 2 test in più in `SoloistSaltoEsteticoTest`.

Nel log della corsa senza Soloist c'è una riga `Exception in thread "DefaultDispatcher-worker-1 …"` senza
seguito: è l'uscita di un thread di prova, e nessun XML ha errori.

Le due prove instabili già note (`AirPodsHostProtocolUiTest.realWriteFailure…` e
`SoloistNetworkTest.rapidOfflineOnline…`) non sono cadute e non è servito rilanciarle. Gli XML non hanno prove saltate:
`SoloistGuardNativeTest` è girata davvero sulla VM.

Durante il lavoro ci sono state anche tre corse brevi, tutte via `gradle-slots`:
- `fy-soloist-collega-compile`: compilazione, PASS;
- `fy-soloist-collega-test1`: FAIL. Erano due attese troppo corte nelle prove sui thread del log, un'espressione del
  registro troppo larga e un'asserzione sbagliata. Le ho corrette; la correzione del motore rimette la riga
  «account seen» dopo l'arresto, così i tempi della prova esistente sull'account diverso sono di nuovo quelli di prima;
- `fy-soloist-collega-test2`: PASS.

### Hash delle librerie native

Le librerie glibc non sono cambiate: tutte e otto coincidono con `soloist/runtime/glibc/SHA256SUMS`. Le quattro
compilate dall'NDK r28c sulla VM, ricavate dai sorgenti con `:soloist:compileSoloistRuntime`, sono le stesse
nell'APK debug. In tutto coincidono i 12 hash del runtime.

| File | Origine | SHA-256 | Rispetto alla R36 |
|---|---|---|---|
| `libsqguard.so` | NDK (Linux) | `7e514ac54280d7d320d95e9e8ac63b341499a720fdb6ff0d584b7e7028986539` | **cambia** (`guard.c`) |
| `libsqlaunch.so` | NDK (Linux) | `2974f75a71b52faed8c171b86d101e1110013ddb618a696775226e9b21b0d792` | **cambia** (`launch.c`) |
| `libsqaudit.so` | NDK (Linux) | `2a813436f6a92d0dadf6dd34c0aec8f2d519c040d8d969a844f989a059c55da4` | uguale |
| `libsqpulse.so` | NDK (Linux) | `7992925b2409944d29099e1694513c255798d70f70a42de4c0e68a72acabcf15` | uguale |

Una build sul PC Windows può dare hash diversi per le due librerie cambiate, solo nella sezione `.comment` (il nome
del compilatore), come annotato in `S1-S3.md`. Gli APK della VM non vanno installati: hanno il certificato della VM.

## Cosa guardare sul telefono (build di prova `.e4`)

Serve una build `debug` (`.e4`) con Soloist, firmata **sul PC**. Gli APK della VM hanno un altro certificato e non
vanno installati. La `.e4` è un'app separata: serve una chiave Soloist nuova e un abbinamento nuovo. Il nome da
scegliere su Spotify è **«Galaxy S25 · Soloist (Fluidify prova)»**.

```powershell
# sul PC, dalla cartella di Fluidify
.\gradlew.bat -Pfluidify.soloist=true :app:assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

### 1. Prima di cominciare

```powershell
adb shell pm list packages -U dev.pampa.fluidify.e4      # annota l'uid (es. 10345)
adb logcat -c
adb logcat -b main -b crash -v threadtime --uid <uid> > logcat-collega.txt   # lascialo girare
```

### 2. I passi dell'abbinamento

1. Impostazioni → Laboratorio → accendi Soloist. Si apre la guida.
2. **Chiave**: c'è il tasto pieno «Crea la chiave sul sito di Spotify», con la freccia, e sotto
   `developer.spotify.com/dashboard/soloist`. Toccalo, crea la chiave, copiala e incollala nel campo. Dopo che hai
   incollato, il tasto pieno è «Salva la chiave».
3. **Scarica** Soloist.
4. **Collega**: tocca «Collega». La goccia deve dire **«Attendo il PC»** e sotto «In attesa del PC: …».
5. Sul PC, in Spotify, apri «Connetti a un dispositivo». **Annota dove compare il telefono prima di toccarlo**: nella
   rete locale o sotto «Su altre reti» (H4). Poi scegli «Galaxy S25 · Soloist (Fluidify prova)».
6. La guida deve passare a **«Account collegato»**, con la goccia «Avvio Soloist» e la frase «Collegato al tuo
   account. Fluidify sta avviando Soloist…». In pochi secondi deve arrivare **«Collegato. Soloist è pronto.»**. Da
   qui in poi non deve mai più comparire «Collega».
7. Fai partire una canzone: la pagina di Soloist deve dire che suona Soloist, e con un account lossless il badge
   «FLAC». È la prova B4–B5.

### 3. Il registro della pagina di Soloist

Copialo con il tasto, come il 14/12. Le righe attese, in quest'ordine:

```
pairing  process started: pairing
pairing  pairing: Soloist's sign-in server is up (port N)
pairing  pairing advertised
pairing  announcement registered: port N, name as asked
process  guard: crashpad blocked
pairing  pairing process ended: code 0, Soloist saved its session (N files)
process  exited: code 0, pairing, after S s
process  process started: playback
process  guard: crashpad blocked
process  guard: control bind matched family=ipv4 len=16 epoll=moved
process  guard: control listening
socket   control: Soloist's WebSocket is listening
socket   control connection attempt
process  guard: control connection accepted
socket   control connection opened
engine   account seen: same
engine   account confirmed
pairing  pairing completed
```

Possono esserci anche righe `guard: listen refused family=2 port=… where=any type=…`. Sono i server che Soloist
prova ad aprire in rete nel modo normale (ZeroConf), e il filtro li blocca: è voluto.

**Come leggerlo se non va:**

| Si vede | Vuol dire |
|---|---|
| «but Soloist saved no session» | **H2**: `--pair` è uscito con 0 senza credenziali. Guardare le righe `pairing: … addUser …` |
| «announcement failed: code N», o il telefono solo «Su altre reti» già prima del tocco | **H4**: annuncio mDNS o multicast |
| `guard: bind unmatched family=… len=… port=39716 …` | Soloist chiede il WebSocket in un modo non previsto: i numeri dicono quale |
| nessuna riga `guard: control bind …` nel modo normale | Soloist non passa dal `bind` della glibc: serve un'altra strada |
| `control bind matched … epoll=none` o `epoll=failed`, poi solo «control connection failed: SocketTimeoutException …» | la registrazione epoll non è stata trovata: mandami `soloist.log` |
| `guard: control option level=… opt=… taken as set` (prima della revisione: `name=…`) | Soloist imposta opzioni TCP sulla connessione: sono accettate, va bene |
| dopo 10 minuti «connected, but Fluidify cannot reach Soloist: stopped, session kept» | il canale non va ancora. La guida dice «Collegato, ma Fluidify non riesce a parlare con Soloist» con «Riprova», e le credenziali restano |

### 4. Il log completo (solo `.e4`)

```powershell
adb exec-out run-as dev.pampa.fluidify.e4 cat files/soloist/soloist.log > soloist.log
adb exec-out run-as dev.pampa.fluidify.e4 cat files/soloist/soloist.log.1 > soloist.1.log   # se esiste
adb shell run-as dev.pampa.fluidify.e4 ls -l files/soloist/ files/soloist/data/
```

- Il file ha tutte le righe di Soloist, del lanciatore (`SQLAUNCH …`) e della guardia (`SQGUARD …`), tra
  `==== … start pairing (--pair) pid=…` / `==== … start playback pid=…` e `==== … exit code N`.
- Contiene il nome dell'account e gli id: **non incollarlo in chat**. Tienilo sul PC, come gli altri log del 14/12.
- La chiave è mascherata.
- Da cercare:
  - `Started ZeroConf service on port`, `Received addUser response` e `logged in as` (H2);
  - `api: websocket server listening on 127.0.0.1:39716`, seguita **senza errori** dalle righe `SQGUARD control …`;
  - eventuali `E [...]` e `W [...]` subito dopo.
- Nel modo normale `ls` deve mostrare `control.sock`.

### 5. Crashpad

```powershell
adb logcat -b crash -d | findstr /i "crashpad libsqc"
```

Non deve uscire niente: niente più `SIGSEGV` in `libsqc.so`. In `soloist.log` deve esserci `SQGUARD crashpad blocked`
a ogni avvio. Se compare `SQLAUNCH crashpad handler not started`, la guardia non ha fermato l'avvio, ma il lanciatore
sì: segnalarlo.

### 6. «Riprova» e le credenziali tenute (facoltativo)

Si può provare con l'app senza rete durante l'abbinamento, dopo il tocco sul PC, ma è lungo (10 minuti). La guida deve
dire «Collegato, ma Fluidify non riesce a parlare con Soloist». `ls files/soloist/data/` deve mostrare ancora i file.
«Riprova» deve far ripartire Soloist senza un nuovo abbinamento. «Dimentica e ricollega» cancella e ricomincia.

### 7. Release

Una build `release` non deve mai avere `files/soloist/soloist.log`: `run-as` non funziona su una release, e la regola
è provata in `SoloistScrubTest` e `SoloistEngineTest`. Sul S25 basta guardare che la pagina di Soloist mostri il
registro con le parole ripulite.

## Correzioni dopo la revisione

La revisione indipendente (Gemini 4 Neon, `revisioni/SOLOIST-COLLEGAMENTO/NEON.md` su `t3/fluidify-4`) aveva detto
**«non pronto»**: un punto grave, sette medi, cinque minori. Le correzioni sono sullo stesso ramo, sopra `824331ee`,
fatte sulla VM Linux senza dispositivi. Il sottomodulo `engine` e le librerie glibc fissate non sono cambiati.

### Punto per punto

| # | Gravità | Punto della revisione | Esito | Come, e perché se diverso |
|---|---|---|---|---|
| 1 | **grave** | `SoloistScrub` lascia passare nomi, campi ZeroConf, valori con spazi, token senza cifre, query relative, IPv6 con porta | **fatto** | Prima i test, falliti sul codice di `824331ee` (sotto), poi la correzione in `SoloistLog.kt`. Valori tra virgolette fino alla chiusura, anche con `\"`; campi riconosciuti dal **nome**: ogni nome con dentro `user`, `name`, `account`, `login`, `mail`, `owner`, `token`, `password`, `secret`, `blob`, `credential`, `key`, `auth`, `cookie`, `alias`, `phone`, `ssid`… in qualunque forma (`activeUser`, `remoteName`, `deviceName`, `displayName`, `clientKey`, `publicKey`, `accessToken`, `refreshToken`, `apiKey`, `loginId`, `canonical_username`), in JSON, tra apici, in un corpo di form; query e frammenti tolti anche dai percorsi relativi (`/zc?…`); JWT (`eyJ…`) e Base64 con `=` anche senza cifre, e le sequenze di lettere che cambiano maiuscole come un testo casuale; IPv6 fino a 8 gruppi più la porta. Due scelte mie: dopo `=` un valore senza virgolette è **una parola** (altrimenti `token=abc from 192.168.1.44 …` nascondeva tutta la riga, e un test esistente lo verifica); prima di `:` una parola semplice è un campo solo se è proprio `user`, `name`, `token`… (altrimenti `login5: error 13` di Spotify diventava `login5: [hidden]`) |
| 2 | medio | La finestra di 10 minuti riparte a ogni riavvio interno | **fatto** | `controlDeadline` in `SoloistEngine`: fissata al primo avvio del tentativo su `elapsedRealtime` (monotona), azzerata solo da `confirmAccount()`, `clearSession()` e `retry()`. Un riavvio (rete, uscita, qualità) guarda il tempo che resta; uno dopo la scadenza ferma subito. Resta in memoria: un'app riaperta ha di nuovo 10 minuti, come già scritto nel rapporto |
| 3 | medio | `guard.c`: `fork()`, `close()` nel figlio, `watch_lock`, `errno`, `kind` fuori lock | **fatto** | `owner_pid` in `guard_start()`: in un figlio non si toccano né le note né l'epoll né il lucchetto, e il `bind` del segnaposto è rifiutato (`SQGUARD bind matched in a child: refused`). `kind` letto e scritto solo con accessi atomici. `errno` salvato e rimesso in `socket`, `epoll_ctl`, `bind`, `listen`, `close`, `getsockname`, `setsockopt`, `getsockopt`, `accept4` (e `is_control`, `type_of` e le righe lo lasciano com'era). In più: in `close()` il lucchetto ha un'attesa limitata, così un gestore di segnale che chiude un descrittore mentre il suo thread tiene il lucchetto non gira per sempre |
| 4 | medio | Crashpad: niente `exec*`, ordine dei controlli, `launch.c` guarda solo `argv[1]` ed esce con 0 | **fatto** | La guardia intercetta anche `execve`, `execv`, `execvp`, `execvpe`, `fexecve`, `execl`, `execlp`, `execle`. `--type=crashpad-handler` si cerca **prima** e in tutto `argv`; l'avvio di sé vale per ogni `/proc/…/exe` e ogni percorso che finisce con `/libsqlaunch.so`. `launch.c` scorre tutto `argv` ed esce con **1**. La regola del lanciatore è in `runtime/c/launch_crashpad.h`, così la prova nativa la compila per la VM (`launch.c` ha assembly arm64) |
| 5 | medio | Il socket fallito svuota il registro; niente backoff; `abandon()` mancante se interrotto | **fatto diversamente** in un punto | Backoff 0,5 → 1 → 2 → 4 → 8 → 16 → 30 s (massimo); nessun tentativo nuovo mentre `BoundedConnect` è occupato (`SoloistConnector.busy`), e quell'attesa non conta; `abandon()` e `InterruptedIOException` se il chiamante viene interrotto. **Diverso**: il backoff torna a 0,5 s al primo messaggio di Soloist sul canale, non a `onOpen`: un canale che si apre e cade subito avrebbe di nuovo il ritmo di mezzo secondo |
| 6 | medio | La guida mostra insieme «Account collegato» e «Nessuno ha scelto il telefono» | **fatto** | `&& !facts.paired` in `SoloistGuide.state`, e `SoloistSetup` non alza `pairingTimedOut` quando il motore dice che la sessione del PC c'è (`SoloistEngine.pairingKept()`) |
| 7 | medio | `retry()` legge e riscrive `engine.json` senza sincronizzazione | **fatto** | `@Synchronized`, come gli altri che scrivono `engine.json`, e scrive solo se lo stato è dell'account di adesso |
| 8 | medio | «Dimentica e ricollega» su due coroutine | **fatto** | `SoloistSetup.forgetAndPair()`: una sola coroutine, `forgetPairing()`, poi `retry()` e `startPairing()`. Tengo il `forgetPairing()` esplicito anche se `startPairing()` lo rifà: se `startPairing()` esce prima (Soloist spento, offline), «Dimentica» deve aver dimenticato comunque |
| 9 | minore | `soloist.log` torna dopo «Dimentica» o l'uscita (`.e4`) | **fatto diversamente** | Un'«epoca» in `SoloistFullLog`: «Dimentica» e l'uscita la fanno avanzare insieme alla cancellazione; ogni avvio scrive con la sua, presa sotto il lucchetto del motore, e controllo e scrittura sono un passo solo sotto il lucchetto del file. Con `isGeneration(launch)` si sarebbe perso anche «exit code» dopo un semplice arresto, che invece al log completo serve |
| 10 | minore | `sockaddr` corto letto fuori limite; `::1` su altre porte classificato male | **fatto** | `port_of()` e `where_of()` ricevono la lunghezza (`where=short` se non basta); il loopback IPv6 è un controllo a sé, senza la porta |
| 11 | minore | IPv6 legato ma nomi IPv4; `bind()` non verifica `SOCK_STREAM` | **fatto** | La forma del `bind` (`127.0.0.1`, `::1`, `::ffff:127.0.0.1`) è annotata per descrittore e torna da `getsockname`, `getpeername` e `accept4`, anche alle connessioni accettate; un `bind` del segnaposto che non è `SOCK_STREAM` è un `bind` vero con la riga `bind unmatched … type=2`. Corrette le asserzioni del banco di prova, che confermavano il difetto |
| 12 | minore | Doppio crash dopo `paired = true` cancella tutto; «Dimentica e ricollega» manca in `NOT_STARTING`; la goccia sparisce | **fatto** | In `reevaluate()`, durante l'abbinamento, una sessione del PC non confermata va a `noControl()` (fermo, sessione tenuta, «Riprova») se Soloist è ancora voluto, permesso e non scaduto; spento dal Laboratorio, freno remoto e offline cancellano ancora tutto, come nella tabella delle credenziali. `sawWorking` anche in `CONNECTED_NO_CHANNEL`; «Dimentica e ricollega» anche con `NOT_STARTING` da collegati (funzioni pure `soloistPairSawWorking`, `soloistPairOffersForget`) |
| 13 | minore | Due test che non provavano quello che dicevano | **fatto** | Il fallimento del canale ora ha un IP vero nel messaggio (e si verifica che diventi `[ip]`); le prove native che chiedono seccomp usano `assumeTrue` e risultano **saltate**, non passate in silenzio |

Una modifica in più, conseguenza del punto 1: la riga della guardia sulle opzioni TCP diventa
`SQGUARD control option level=6 opt=1 taken as set` (prima `name=1`): con il filtro nuovo un campo `name=` viene
nascosto. La tabella «Come leggerlo se non va» sopra è aggiornata.

### Le prove, e che cosa dicevano sul codice di prima

Prima i test, poi le correzioni. Per vedere che i test nuovi provano davvero quello che dicono, li ho fatti girare
anche sul codice di `824331ee`.

**Il punto grave.** I casi della revisione, e quelli simili che ho trovato, sono in `SoloistScrubTest` (8 prove
nuove). Sul `SoloistScrub` di `824331ee` falliscono **7 su 7** (l'ottava controlla che le righe utili restino
leggibili, e passa sia prima sia dopo). Per esempio:

| Caso | Sul codice di prima |
|---|---|
| virgolette con spazi | `"device_name": "[hidden] di Mario Rossi"` |
| ZeroConf e camelCase | `"activeUser":"mario.rossi","remoteName":"Salotto di Mario","displayName":"Mario Rossi"` passano |
| `canonical_username` | `canonical_username=mario.rossi` passa |
| query relativa | `POST /zc?action=addUser&userName=[hidden]&blob=[hidden]&clientKey=XyZ` |
| JWT senza cifre | `eyJhbGciOiJSUzIi.eyJzdWIiOiJtYXJpbyJ.SflKxw…` passa intero |
| IPv6 a 8 gruppi con porta | `2001:db8:85a3:0:0:8a2e:370:7334:443` passa |
| altri casi | `/v1/users/mario.rossi/playlists` passa |

Gli altri casi che ho cercato e chiuso: apici singoli, `\"` dentro il valore, valore troncato prima della chiusura,
«logged in as "Mario Rossi"», liste (`"aliases":[…]`) e oggetti annidati (`"user":{"name":…}`), corpo di un form,
e-mail codificate (`%40`), percorsi `/users/<nome>`, nomi mDNS (`Marios-MacBook-Pro.local`), `Authorization: Basic`,
`Cookie:`, numeri di telefono in un campo, `::ffff:192.168.x.x`. Restano leggibili, e lo prova un test: `"activeUser":""`
vuoto (dice se l'abbinamento è avvenuto, H2), `action=addUser`, `status`, `spotifyError`, `deviceType`, `version`, le
righe `SQGUARD`, «login5: error 13», `memcpy@GLIBC_2.14`, gli orari, il loopback.

**Gli altri punti.** Una copia del codice di `824331ee` con le prove nuove che compilano con le API di allora (tutte
tranne le 4 che usano `busy` ed `epoch()`, che prima non esistevano), corsa `:soloist:testDebugUnitTest` via
`gradle-slots`:

- `fy-soloist-rev-prima-824`: **235 test, 22 falliti**. I 7 della pulizia; 4 di `SoloistEngineTest` (finestra dei 10
  minuti: «not stopped after 630 s and 12 starts»; rinuncia dopo il PC: sessione cancellata; `retry()` non aspetta il
  lucchetto; `retry()` riscrive lo stato di un altro account); 10 di `SoloistGuardNativeTest`; quello della guida in
  `SoloistScreensTest`.
- Il test del log completo era passato anche lì: il lettore restava fermo su `PipedInputStream` e non arrivava mai alla
  riga d'uscita. Corretto il test (chiude l'uscita di Soloist dopo «Dimentica»), `fy-soloist-rev-prima-824-b`:
  `SoloistEngineTest` **45 test, 5 falliti**, compreso «the whole log came back after Forget».

Il banco nativo, lanciato anche a mano contro la guardia di `824331ee`:

| Caso | Guardia di prima | Guardia nuova |
|---|---|---|
| `v6mapped`, `v6loopback` | `FAIL getsockname not the marker as bound` (risponde IPv4) | OK |
| `fork` | `FAIL the child took the marker`; con la sola `close()` nel figlio: `FAIL no epoll event for the waiting connection` | OK, `SQGUARD bind matched in a child: refused` |
| `errno` | `FAIL setsockopt left errno (errno 95)` | OK |
| `dgram` | `FAIL datagram socket replaced` | OK, `bind unmatched … type=2` |
| `short` | **SIGSEGV** (uscita 139) leggendo oltre i 4 byte | OK, `where=short` |
| `unmatched` | `::1` su un'altra porta detto `where=other` | `where=loopback` |
| `spawns` | `/proc/self/exe --type=crashpad-handler` detto «self run»; `libsqlaunch.so` rilanciato; `exec*` non bloccati | 11 «crashpad blocked», 3 «self run blocked», `exec` ordinari permessi |

Prove nuove, in tutto: `SoloistScrubTest` 9 → 19, `SoloistEngineTest` 40 → 47, `SoloistGuardNativeTest` 6 → 13,
`SoloistScreensTest` 25 → 26 (`:soloist` +25), `SoloistSaltoEsteticoTest` 17 → 19 (`:app` +2). Nessuna prova tolta;
cambiate solo le asserzioni sbagliate del banco nativo (IPv6), quella del messaggio senza IP e la riga `opt=`.

### Corse sulla VM

Tutte via `gradle-slots`, con le opzioni di prima: Java 21,
`JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`, `-Pkotlin.daemon.jvmargs=-Xmx4096m --max-workers=2
--no-daemon --no-watch-fs --no-build-cache --continue`, `sh gradlew.lf`. Prima di ogni corsa finale ho tolto gli XML
della precedente. Log e XML sono sulla VM in `build/collega-rev/`, cartella non tracciata.

Le due corse finali, su `e2b0519a` (il codice di questa sezione):

| Corsa | Esito | Durata | Attesa | Picco RAM | XML JUnit | Manifest release |
|---|---|---:|---:|---:|---|---|
| `fy-soloist-rev-con-soloist-2` (`-Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a :app:assembleDebug :wear:assembleDebug :app:checkReleaseManifestComponents :wear-protocol:test :soloist:testDebugUnitTest :core:testDebugUnitTest :wear:testDebugUnitTest :app:testDebugUnitTest`) | **PASS** | 10 min 13 s | 0 s | 8.786 MB | **440 classi, 3.284 test**, 0 falliti, 0 saltati | **PASS**, 89 voci, uguali a `release-soloist.txt` |
| `fy-soloist-rev-senza-soloist-3` (`:app:checkReleaseManifestComponents :app:testDebugUnitTest :wear:testDebugUnitTest`) | **PASS** | 10 min 50 s | 0 s | 6.826 MB | **390 classi, 2.886 test**, 0 falliti, 0 saltati | **PASS**, 85 voci, uguali a `release.txt` |

| Modulo | Con Soloist, classi / test | Senza Soloist, classi / test | Prima della revisione (con / senza) |
|---|---:|---:|---:|
| `:app` | 350 / 2.683 | 350 / 2.683 | 350 / 2.681 |
| `:core` | 16 / 62 | — | 16 / 62 |
| `:soloist` | 19 / 239 | — | 19 / 214 |
| `:wear` | 40 / 203 | 40 / 203 | 40 / 203 |
| `:wear-protocol` | 15 / 97 | — | 15 / 97 |
| **Totale** | **440 / 3.284** | **390 / 2.886** | 440 / 3.257 · 390 / 2.884 |

La differenza è quella delle prove nuove: +25 in `:soloist`, +2 in `:app`. `SoloistGuardNativeTest` è girata davvero
(0 saltati). In entrambi i log c'è la solita riga `Exception in thread "DefaultDispatcher-worker-3 …"` senza seguito,
già annotata sopra; nessun XML ha errori.

**Prima di queste, due corse finali sono fallite per la VM, non per il codice.** Le scrivo perché vanno sapute:

- `fy-soloist-rev-con-soloist` (17 min 11 s): 3.284 test, **8 falliti in `:app`**. Sette sono
  `java.io.IOException: User limit of inotify instances reached` dentro `ShadowFileObserver` di Robolectric
  (`LocalSpotifyAuthority.watch`), l'ottavo (`PlaybackServiceReviewTest.timedOutCleanup…`) è una conseguenza nella
  stessa classe. La VM ha `fs.inotify.max_user_instances = 128` per tutto l'utente, e in quei minuti giravano altre tre
  corse di prova Fluidify. Tutto `:soloist`, `:core`, `:wear` e `:wear-protocol` era verde. Rilancio delle due classi da
  sole, `fy-soloist-rev-rilancio-2classi`: **PASS**, 18 test su 18.
- `fy-soloist-rev-senza-soloist`: interrotta da `No space left on device`, con il disco della VM al 100% (463 GB su
  465). Non era questo lavoro: il mio scratchpad pesava 0,5 GB, e l'ho tolto. Lo spazio è poi tornato.
- `fy-soloist-rev-senza-soloist-2`: **14 falliti in `:app`**, di nuovo 10 per il limite di inotify e 4 conseguenze nelle
  stesse JVM (`PlaybackServiceReviewTest`, `I10DiscoveryAccessUiTest`, `AccountAccessTransitionsTest`).

Le due corse finali sopra le ho ripetute per intero quando la VM era quasi vuota, e sono passate al primo colpo.
**Da segnalare per la VM**: con più corse Robolectric in parallelo il limite di 128 istanze inotify si raggiunge.
A riposo ne erano usate 14.

Corse brevi durante il lavoro, tutte via `gradle-slots`:
- `fy-soloist-rev-mirata-1`: `:soloist:testDebugUnitTest` più `SoloistSaltoEsteticoTest`, `SoloistReportSectionTest`
  e `SaltoNarrowPhoneTest`, **PASS** al primo colpo (239 + 25 test);
- `fy-soloist-rev-prima-824` e `fy-soloist-rev-prima-824-b`: le prove nuove sul codice di `824331ee`, **FAIL** come
  dovevano (sopra).

### Hash delle librerie native

Le otto glibc coincidono con `soloist/runtime/glibc/SHA256SUMS` (non cambiate). Le quattro compilate dall'NDK r28c
sulla VM (`:soloist:compileSoloistRuntime`) sono le stesse dentro l'APK debug della corsa con Soloist:

| File | SHA-256 | Rispetto a `824331ee` |
|---|---|---|
| `libsqguard.so` | `57314a59879f84fb6bd3eabff74246009811a06b35eb702f4f54987f5656c866` | **cambia** (`guard.c`) |
| `libsqlaunch.so` | `7ec55dbb35af7759d6b775881d26bc051990ab154c7c57b0d675ceb6c05fded0` | **cambia** (`launch.c`, `launch_crashpad.h`) |
| `libsqaudit.so` | `2a813436f6a92d0dadf6dd34c0aec8f2d519c040d8d969a844f989a059c55da4` | uguale |
| `libsqpulse.so` | `7992925b2409944d29099e1694513c255798d70f70a42de4c0e68a72acabcf15` | uguale |

Come prima, una build sul PC Windows può dare hash diversi per le due librerie cambiate (solo `.comment`), e gli APK
della VM non vanno installati.

### Sul telefono, in più

- Nella tabella «Come leggerlo se non va» la riga delle opzioni ora è `guard: control option level=… opt=…`.
- `guard: bind matched in a child: refused` vorrebbe dire che un figlio di Soloist (fatto con `fork`) ha chiesto il
  canale: non dovrebbe succedere; se compare, mandami `soloist.log`.
- `guard: bind unmatched … where=short` o `… type=2`: Soloist ha passato un indirizzo corto o un socket non stream sul
  segnaposto; i numeri dicono quale.
- Se il canale cade e non torna, i tentativi ora si diradano fino a uno ogni 30 s: il registro non si svuota più in
  pochi minuti e le righe d'avvio (`SQGUARD`, `SQLAUNCH`, ZeroConf, `pairing process ended`) restano da leggere.

## Correzioni dopo il ricontrollo

Il ricontrollo (Gemini 4 Neon, `revisioni/SOLOIST-COLLEGAMENTO/NEON-2.md` su `t3/fluidify-4`) aveva detto **«pronto
con ritocchi»**: quattro punti medi e tre minori. Le correzioni sono sullo stesso ramo, sopra `8442249a`, fatte sulla
VM Linux senza dispositivi. Il sottomodulo `engine` e le librerie glibc fissate non sono cambiati.

### Punto per punto

| # | Gravità | Punto del ricontrollo | Esito | Come |
|---|---|---|---|---|
| 1 | medio | `SoloistScrub` fa ancora passare dati: cookie dopo `;`, valori con spazi dopo `=`, campi minuscoli o di due parole, chiavi con spazio o `_`, JSON con escape, annidato o con liste, IPv6 con un IPv4 dentro; il nome del telefono non arriva allo scrub | **fatto, per esclusione** | Ho scelto l'approccio per esclusione (sotto). Il primo passo di prima resta, perché dice che cosa ha tolto (`[ip]`, `[account]`, `[id]`…), e chiude anche tutti i casi del ricontrollo: header `Cookie`/`Set-Cookie` nascosto fino a fine riga; dopo `=` la prima parola come prima e le altre al passo per esclusione; campi minuscoli che finiscono come un campo (`devicename`, `accesstoken`), `sessionid` e simili, nomi di due parole (`user id`, `display name`), chiavi tra virgolette con spazi o `_`; chiavi e valori con `\"`; sotto una chiave sensibile un oggetto o una lista spariscono interi, anche troncati o con `]` tra virgolette; IPv6 con IPv4 dentro (`64:ff9b::192.0.2.33`) nascosto intero; numeri di telefono a gruppi (`333 123 4567`). Il nome che l'utente ha dato al telefono (`phoneName()`, nuovo nell'host) e il modello vanno allo scrub interi, come `[device name]`. **In più**: il nome di un file prima di `:` non è più un campo, e `credentials.json: No such file or directory` resta leggibile (prima diventava `credentials.json: [hidden]`) |
| 2 | medio | `controlDeadline` sopravvive a uno `stop()` esterno e non si guarda durante l'attesa di `restartJob` | **fatto** | `stop()` chiesto da fuori la azzera; i riavvii del motore (`restart()`) no. Si controlla all'inizio di `launch()`, prima di tutto il resto, e durante l'attesa di un riavvio: l'attesa si sveglia alla scadenza, se viene prima, e chiama `noControl()` senza avviare niente. Anche l'attesa del nuovo accesso dopo `CURL error: 6` la guarda |
| 3 | medio | `guard.c`: `dlsym(RTLD_NEXT)` negli `exec*` e `dprintf` in `say()` dopo un `fork()` con più thread; puntatori `real` statici senza sincronizzazione | **fatto** | Tutte le 22 funzioni della libreria C si cercano una volta sola in `guard_start()` (il costruttore, a thread singolo), in puntatori letti e scritti in modo atomico; dopo l'avvio la guardia non chiama più `dlsym`, nemmeno in `is_control()` e `type_of()`. Una funzione chiesta prima dell'avvio (dal costruttore di un'altra libreria) si cerca allora, sullo stesso thread. Le righe si scrivono con `write(2)` e un piccolo formattatore (`%d`, `%u`, `%s`), senza stdio. La parte SIGSYS di Square usa lo stesso meccanismo: l'intestazione del file lo dice |
| 4 | medio | `launch_crashpad.h` manca dall'archivio dei sorgenti (S8.10) | **fatto** | In `REPO_FILES` di `make_source_archive.py`, e nell'elenco nuovo `REQUIRED` che `--verify-archive` controlla (ora con tutti i file C del runtime). README e LEGGIMI dell'archivio lo citano. Una prova nuova, `SoloistSourceArchiveTest`, controlla che ogni file C del runtime e ogni `#include` locale finiscano nell'archivio |
| 5 | minore | `reevaluate()` sceglie `noControl()` anche con il freno remoto sulla build | **fatto** | `&& !facts.suspended`: con il freno, durante l'abbinamento, si dimentica tutto anche a Soloist fermo, come nella tabella di S8 |
| 6 | minore | `guard.c`: lucchetto senza TTAS né `yield`, contatori non atomici, niente `execveat` né il nome nudo `libsqlaunch.so` | **fatto** | Il lucchetto legge finché lo vede libero e solo allora prova a prenderlo; tra due letture `yield` (ARM) o `pause` (x86), e ogni 64 giri `sched_yield()`. L'attesa limitata di `close()` è ora di 16.384 giri. I contatori delle righe sono atomici e non superano più il limite. `execveat` è intercettata; `libsqlaunch.so` senza `/` (cercato nel `PATH`) è un «self run» come il percorso intero |
| 7 | minore | Prove che coprono meno di quanto dicono | **fatto** | Cookie: si controllano entrambi (e la vecchia asserzione ora vuole `Cookie: [hidden]`). Backoff: prova nuova sull'azzeramento al primo messaggio. Scadenza: prove nuove su `stop()` esterno e sull'attesa del riavvio. `errno`: sentinella 4321 prima di ogni chiamata, e più chiamate controllate (`socket`, `epoll_ctl`, `bind`, `accept`, `getpeername`, il `close` di un socket qualunque). `fork()`: un caso nuovo con tre thread dentro la guardia |

### La pulizia per esclusione

È la terza volta che si mette mano all'elenco di ciò che va nascosto, e due volte ne mancavano dei pezzi. Ora il testo
che esce dal telefono passa alla fine per un filtro che **tiene solo ciò che conosce** (`SoloistScrub.known()`), e il
resto diventa `[hidden]`. Vale per tutto ciò che viene da Soloist: il registro della pagina, la sua copia,
«Segnala un problema» e l'ultimo errore.

- **Il primo passo** è quello descritto in «Registro leggibile», più sopra, con i casi del ricontrollo in più: dice
  che cosa ha tolto. Ma non è più lui a garantire che non esca niente.
- **Dove.** È l'ultimo passo di `SoloistScrub.clean()`, quindi di ogni riga che il motore tiene e di `lastError`. In
  più, `SoloistDiagnostics.add()` ci rimette ogni dettaglio, chiunque lo scriva. Il passo è idempotente: rifatto
  sul suo risultato non cambia niente, e una prova lo controlla.
- **Che cosa resta.**
  - Le parole di `SoloistWords.kt`, in qualunque maiuscola: le parole dei messaggi, non di ciò di cui parlano. Ci
    sono l'inglese che tiene insieme una frase, i verbi e i nomi dei programmi, gli errori di curl, di OpenSSL e
    della libreria C (con i nomi `ECONNREFUSED`…), Java, Android e OkHttp, Spotify Connect e Soloist, il lanciatore
    e la guardia, le unità. Nessun nome proprio, luogo o titolo messo apposta; ma con queste parole si possono
    comporre nomi e titoli («Living Room», «Shape of You», «Let It Be»), e per questo il primo passo nasconde il
    testo tra virgolette (vedi «Ritocchi finali», in fondo).
  - Le stesse parole con le desinenze inglesi (`-s`, `-ed`, `-ing`, `-er`, `-ly`), due attaccate (`devicename`),
    in camelCase (`addUser`, `AudioTrackCallback`), o seguite da un numero corto (`login5`, `ipv4`, `arm64`). Le
    lettere singole.
  - Alcune forme sicure:
    - i segni del primo passo (`[account]`, `[ip]`, `[id]`, `[device name]`…) e la chiave mascherata;
    - il loopback (`127.0.0.1:39716`, `::1`, `::ffff:127.0.0.1`, `0.0.0.0`);
    - gli host di Spotify (`ap-gew4.spotify.com`, `apresolve.spotify.com:443`);
    - date, orari, versioni (`2.10.0`), costanti `0x…` fino a 8 cifre esadecimali;
    - i simboli con la versione glibc (`memcpy@GLIBC_2.14`);
    - i nomi delle librerie (`libsqc.so`, `ld-linux-aarch64.so.1`);
    - le classi di eccezione (`SocketTimeoutException`);
    - i numeri fino a sei cifre, anche con la loro unità (`10000ms`, `44100`, `-32`).
  - La punteggiatura e gli spazi.
- **Che cosa sparisce.** Ogni parola che non è nell'elenco, con ciò che le è attaccato (`mario.rossi`,
  `Mario's`, `db8:85a3`) diventa `[hidden]`, e più `[hidden]` vicini diventano uno solo. Un numero di sette cifre o
  più diventa `[n]`. Vale per qualunque lingua e alfabeto: `Телефон`, `電話` e `Salotto di Marta` spariscono allo
  stesso modo.

**Righe tipiche che restano leggibili, uguali** (sono in `SoloistScrubTest`, che le confronta carattere per
carattere):

```
api: websocket server listening on 127.0.0.1:39716
Started ZeroConf service on port 43567 path /zc
Unable to initialize ZeroConf service
Received addUser response: {"status":101,"spotifyError":0,"statusString":"OK"}
getInfo response: {"status":101,"version":"2.10.0","deviceType":"SMARTPHONE","activeUser":""}
No credentials found, run with --pair first
CURL error: 6 (Could not resolve host: apresolve.spotify.com)
Failed to connect to ap-gew4.spotify.com port 4070 after 10003 ms: Connection refused
Timeout was reached
SSL connect error
login5: error 13 at 14:21:40
session: auth failed: invalid credentials (code 3)
symbol lookup error: memcpy@GLIBC_2.14 not found
dlopen failed: library "libsqc.so" not found
cannot open ~/data/credentials.json: No such file or directory
SocketTimeoutException: failed to connect to /127.0.0.1 (port 39716) from /127.0.0.1 (port 45678) after 10000ms
ErrnoException: connect failed: ECONNREFUSED (Connection refused)
ProtocolException: Expected HTTP 101 response but was '404 Not Found'
pa_context_connect() failed: Connection refused
AudioTrack write failed: -32 (EPIPE)
audio sink underrun, 512 frames dropped
client expires in 42 days
codec: flac, average bitrate: 1411
track unavailable, skipping to next
control bind matched family=ipv4 len=16 epoll=moved
listen refused family=2 port=0 where=any type=1
control option level=6 opt=1 taken as set
retry at 14:21:17.123 in 2 s
ws: listening on [::1]:39716
bound ::ffff:127.0.0.1:39716
Soloist's sign-in server is up (port 43567)
_spotify-connect._tcp.local. registered
mapping refused, trying the loader on the memfd
```

Restano uguali anche **tutte** le righe `SQGUARD` e `SQLAUNCH` dei sorgenti C: una prova le legge da `guard.c` e
`launch.c` e le controlla una per una. Restano uguali le etichette fisse del registro e i dettagli che scrive il
motore (`exited: code 0, playback, after 12 s`, `pairing process ended: code 0, Soloist saved its session (3 files)`…).

**Come esce una riga con dati** (anche queste righe sono in `SoloistScrubTest`, uguali):

| Entra | Esce |
|---|---|
| `Unable to bind for alice_99 at 192.168.1.20` | `Unable to bind for [account] at [ip]` |
| `getInfo response: {…"deviceID":"0123…","remoteName":"Galaxy S25 · Soloist (Fluidify)",…,"publicKey":"QUJD…","activeUser":""}` | `… "deviceID":"[hidden]","remoteName":"[hidden]",…,"publicKey":"[hidden]","activeUser":""}` |
| `Track spotify:track:4uLU6hMCjMI75M1A2tKUQC is not available in your country` | uguale, con `spotify:track:[id]` |
| `Received addUser request from Pixel 7 di Marta` | `Received addUser request from [hidden] 7 [hidden]` |
| `E [player] cannot play Bohemian Rhapsody by Queen on Salotto di Marta: rate 44100 Hz` | `E [player] cannot play [hidden] by [hidden] on [hidden]: rate 44100 Hz` |
| `std::runtime_error: failed to open /data/user/0/dev.pampa.fluidify/files/soloist/cache/index.db` | `std::runtime_error: failed to open ~/cache/index.db` |

**Il limite, da sapere.** Un nome fatto solo di parole dell'elenco resta se **non** è tra virgolette: *live* e
*room* sono parole dei messaggi. Dai ritocchi finali «Device 'Living Room' became unavailable» esce come
«Device '[hidden]' became unavailable», perché Soloist mette tra virgolette i nomi dei dispositivi e dei brani; il
nome del telefono, quello dell'account e quello che dice Soloist vanno comunque via interi nel primo passo. Al
contrario, una parola utile che manca nell'elenco costa un `[hidden]` nella riga, non una fuga: se una riga del
telefono ne ha troppi, basta aggiungere la parola a `SoloistWords.kt`.

### Le prove, e che cosa dicevano sul codice di prima

Prima le prove, poi le correzioni. Le prove nuove usano solo le API che c'erano già (tranne due, aggiunte dopo:
`phoneName()` e il parametro `devices`), così sono girate sul codice di `8442249a` prima di ogni correzione.

`fy-soloist-ric-prima`, `:soloist:testDebugUnitTest` con le quattro classi toccate: **99 test, 29 falliti**, tutti
per il motivo giusto (XML in `build/collega-ric/prima-xml/`).

- `SoloistScrubTest`, 8 falliti. Tra questi:
  - `GET /v1/me Cookie: [hidden]; sp_dc=AQBxyzSecret`;
  - `device_name=[hidden] di Mario`;
  - `devicename: Kitchen Speaker`, lasciato intero;
  - `body {\"username\":\"marta\",…}`, lasciato intero;
  - `peer 64:ff9b::[ip] lost`;
  - `cannot play Bohemian Rhapsody by Queen on Salotto di Marta`, lasciato intero;
  - un dettaglio messo nel registro senza filtro.

  E una riga che doveva restare leggibile non lo era: `credentials.json: No such file or directory` usciva come
  `credentials.json: [hidden]`.
- `SoloistEngineTest`, 4 falliti:
  - `lastError` = `Unable to register Telefono di Marta · Soloist (Fluidify)`;
  - dopo uno `stop()` esterno e 11 minuti, la ripartenza veniva fermata subito;
  - durante l'attesa del riavvio, alla scadenza non succedeva niente, e dopo partiva un processo solo per essere
    fermato;
  - il freno sulla build dava `noControl()`, con la sessione tenuta.
- `SoloistGuardNativeTest`, 14 falliti. In ogni caso: `FAIL the guard asked the loader N times after it started`,
  con N da 6 a 103.294 nel caso con i thread. In `spawns`: `FAIL the launcher by its bare name spawned`.
- `SoloistSourceArchiveTest`, 3 falliti: manca `launch_crashpad.h`.

Tre prove nuove passano anche sul codice di prima, ed è giusto così:
- le righe della guardia e del lanciatore, e le parole fisse del registro, restano leggibili: anche prima le
  lasciava stare;
- il backoff torna a 0,5 s al primo messaggio: la funzione c'era già, mancava la prova.

Per queste due prove, e per `errno`, ho fatto una **mutazione**:

| Mutazione | Prova | Esito |
|---|---|---|
| tolto `socketRetryMs = SOCKET_RETRY_FIRST_MS` al primo messaggio | «the waits between tries go back to the first…» | **FAIL**, attese `[500, 1000, 2000, 4000, 8000]` (`fy-soloist-ric-mutazione-backoff`) |
| in `setsockopt` della guardia, `ERRNO = 0` al posto di `ERRNO = saved` | caso nativo `errno` | **FAIL** `setsockopt left errno (errno 0)`. Con `errno` che partiva da 0, come prima, sarebbe passata |

**Il `fork()` con più thread, e il suo limite.** Sulla VM (glibc 2.39), nel figlio di un `fork()` la glibc rimette a
zero il lucchetto del loader. Un `dlsym` nel figlio quindi non si blocca, e lo stallo del ricontrollo **non si
riproduce** qui: l'ho provato con un programma a parte, con un thread fermo dentro `dlopen` durante il `fork()`. Per
questo il banco nativo non aspetta lo stallo: conta le chiamate.
- Il banco ha un suo `dlsym`, esportato con `-rdynamic`, a cui si legano le chiamate della guardia. Conta in memoria
  condivisa con i figli ogni chiamata fatta dopo l'avvio.
- Con la guardia vecchia ogni caso ne contava. Con la nuova, zero.
- Il caso nuovo `forkthreads` fa 64 `fork()` mentre tre thread sono dentro la guardia: `socket`, `epoll_ctl` e
  `close` di continuo, che prendono il lucchetto, e `getsockname` sul server. Ogni figlio apre un socket, chiude le
  sue copie, chiede il segnaposto (rifiutato) e fa `execv`.
- Nessun figlio deve restare appeso (5 s ciascuno), e il server del padre deve servire ancora una connessione.

Prove nuove o cambiate, in tutto:

| Classe | Prima | Dopo | Che cosa |
|---|---:|---:|---|
| `SoloistScrubTest` | 19 | 31 | i casi del ricontrollo, l'esclusione, righe leggibili, righe con dati, righe C, dettagli del registro, nomi del telefono |
| `SoloistEngineTest` | 47 | 53 | nome del telefono (2), `stop()` esterno, attesa del riavvio, backoff, freno |
| `SoloistGuardNativeTest` | 13 | 15 | `forkthreads`, nessun `dlsym` dopo l'avvio. Cambiati: `errno` con sentinella, `spawns` da 11 a 12 «crashpad blocked» e da 3 a 6 «self run blocked» |
| `SoloistSourceArchiveTest` | — | 3 | nuova |

Nessuna prova tolta. Una sola asserzione cambiata: quella vecchia del cookie, che ora vuole `Cookie: [hidden]`.

### Corse sulla VM

Tutte via `gradle-slots`, con le opzioni di prima:
- Java 21 e `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`;
- `-Pkotlin.daemon.jvmargs=-Xmx4096m --max-workers=2 --no-daemon --no-watch-fs --no-build-cache --continue`;
- `bash gradlew.lf`.

Prima di ogni corsa finale ho tolto gli XML della precedente. Log e XML sono sulla VM in `build/collega-ric/`,
cartella non tracciata. Le due corse finali sono su `de320f53`, il codice di questa sezione.

| Corsa | Esito | Durata | Attesa | Picco RAM | XML JUnit | Manifest release |
|---|---|---:|---:|---:|---|---|
| `fy-soloist-ric-con-soloist-2` (`-Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a :app:assembleDebug :wear:assembleDebug :app:checkReleaseManifestComponents :wear-protocol:test :soloist:testDebugUnitTest :core:testDebugUnitTest :wear:testDebugUnitTest :app:testDebugUnitTest`) | FAIL **solo per la VM**: 20 cadute per il limite `inotify` | 15 min 4 s | 0 s | 9.682 MB | **441 classi, 3.307 test**, 20 falliti (tutti `inotify`), 0 saltati | **PASS**, 89 voci, uguali a `release-soloist.txt` |
| `fy-soloist-ric-rilancio-5classi` (le 5 classi cadute, da sole, con Soloist) | **PASS** | 29 s | 0 s | 2.061 MB | 22 test su 22 | — |
| `fy-soloist-ric-senza-soloist` (`:app:checkReleaseManifestComponents :app:testDebugUnitTest :wear:testDebugUnitTest`) | FAIL **solo per la VM**: 25 cadute per il limite `inotify` | 10 min 59 s | 0 s | 7.658 MB | **390 classi, 2.886 test**, 25 falliti (tutti `inotify`), 0 saltati | **PASS**, 85 voci, uguali a `release.txt` |
| `fy-soloist-ric-rilancio-6classi` (le 6 classi cadute, da sole, senza Soloist) | **PASS** | 53 s | 0 s | 2.105 MB | 25 test su 25 | — |

**Le cadute per `inotify`, da annotare.** Tutte dicono `java.io.IOException: User limit of inotify instances
reached or too many open files`, dentro Robolectric. Nessuna è di Soloist:
- con Soloist: `I09CollectionSearchUiTest` (5), `SaltoLibrarySearchSortTest` (6), `I09DownloadStatusUiTest` (4),
  `L9ArtistPageUiTest` (4), `L10SearchPagingUiTest` (1);
- senza Soloist: le stesse classi, più `C14LibraryDuplicatesTest` (3), con 7 cadute in `I09CollectionSearchUiTest`.

In quei minuti giravano sulla VM altre tre corse Robolectric di Fluidify (`fy-prest2-con-soloist`,
`fy-avvio4-con-soloist`, `fy-prest2-senza-soloist`). Il limite è sempre `fs.inotify.max_user_instances = 128`; al
rilancio ne erano in uso 80 e 91. Rilanciate da sole, tutte e undici le classi passano.

In entrambi i log c'è la solita riga `Exception in thread "DefaultDispatcher-worker-3 …"` senza seguito, già
annotata nelle corse precedenti; nessun XML ha errori.

| Modulo | Con Soloist, classi / test | Senza Soloist, classi / test | Prima del ricontrollo (con / senza) |
|---|---:|---:|---:|
| `:app` | 350 / 2.683 | 350 / 2.683 | 350 / 2.683 |
| `:core` | 16 / 62 | — | 16 / 62 |
| `:soloist` | 20 / 262 | — | 19 / 239 |
| `:wear` | 40 / 203 | 40 / 203 | 40 / 203 |
| `:wear-protocol` | 15 / 97 | — | 15 / 97 |
| **Totale** | **441 / 3.307** | **390 / 2.886** | 440 / 3.284 · 390 / 2.886 |

La differenza è tutta in `:soloist`: la classe nuova `SoloistSourceArchiveTest` e 23 test in più.
`SoloistGuardNativeTest` è girata davvero sulla VM, con 0 saltati.

Corse brevi durante il lavoro, tutte via `gradle-slots`:
- `fy-soloist-ric-prima`: le prove nuove sul codice di `8442249a`. **FAIL**, 29 su 99, come dovevano (sopra).
- `fy-soloist-ric-mirata-1`: `:soloist:testDebugUnitTest` sul codice nuovo. FAIL, 10: mancavano parole
  nell'elenco (`control`, `api`, `ws`, `post`, `restart`, `aliases`…) e la regola delle due parole attaccate.
- `fy-soloist-ric-mirata-2`: FAIL, 1 (`sessionid`).
- `fy-soloist-ric-mirata-3`: **PASS**, 261 test.
- `fy-soloist-ric-scratch`: una prova temporanea che scriveva su file come escono righe realistiche; poi tolta.
- `fy-soloist-ric-mutazione-backoff`: la mutazione del backoff. FAIL, come doveva.
- `fy-soloist-ric-mirata-4`: `SoloistScrubTest` con la prova delle righe con dati. **PASS**, 31 test.
- `fy-soloist-ric-con-soloist`: fermata da me dopo 77 s, per aggiungere quella prova prima delle corse finali.

### Hash delle librerie native

Le otto glibc coincidono con `soloist/runtime/glibc/SHA256SUMS` (non cambiate). Le quattro compilate dall'NDK
r28c sulla VM (`:soloist:compileSoloistRuntime`) sono le stesse dentro l'APK debug della corsa con Soloist. In
tutto coincidono i 12 hash del runtime.

| File | SHA-256 | Rispetto a `8442249a` |
|---|---|---|
| `libsqguard.so` | `12995b63e10cc77813279a5b68b62927e497fd53c4a5f3da81b7f6fa4d094bec` | **cambia** (`guard.c`) |
| `libsqlaunch.so` | `7ec55dbb35af7759d6b775881d26bc051990ab154c7c57b0d675ceb6c05fded0` | uguale |
| `libsqaudit.so` | `2a813436f6a92d0dadf6dd34c0aec8f2d519c040d8d969a844f989a059c55da4` | uguale |
| `libsqpulse.so` | `7992925b2409944d29099e1694513c255798d70f70a42de4c0e68a72acabcf15` | uguale |

`libsqguard.so` ora chiede alla libreria C: `write` e `sched_yield` in più; `dprintf` non più. Come prima, una
build sul PC Windows può dare un hash diverso per la libreria cambiata, solo nella sezione `.comment`. Gli APK
della VM non vanno installati.

### File toccati

Commit sul ramo, sopra `8442249a`:
- `1b98c03b`: guardia nativa, banco nativo, archivio dei sorgenti;
- `4d2f24d1`: pulizia per esclusione, motore, prove di `:soloist`;
- `de320f53`: la prova delle righe con dati;
- un commit finale con questa sezione.

| File | Cosa |
|---|---|
| `soloist/runtime/c/guard.c` | funzioni trovate all'avvio, `write(2)` e formattatore, TTAS con `yield`, contatori atomici, `execveat`, nome nudo del lanciatore |
| `soloist/runtime/tools/make_source_archive.py`, `runtime/sources/README.md`, `LEGGIMI.md` | `launch_crashpad.h` nell'archivio e tra i file richiesti |
| `soloist/src/main/…/SoloistLog.kt` | `SoloistScrub`: casi del ricontrollo, `devices`, passo per esclusione `known()`, taglio tra due parole |
| `soloist/src/main/…/SoloistWords.kt` (nuovo) | il vocabolario dell'esclusione |
| `soloist/src/main/…/SoloistDiagnostics.kt` | ogni dettaglio passa per `known()` |
| `soloist/src/main/…/SoloistEngine.kt` | `phoneName()` nell'host, nomi allo scrub, `controlDeadline` e `stop()` esterno, attesa del riavvio, `controlExpired()`, `!facts.suspended` |
| `soloist/src/main/…/Soloist.kt` | `phoneName()` dell'host Android (il nome scelto, se non è il modello) |
| prove: `SoloistScrubTest`, `SoloistEngineTest`, `SoloistGuardNativeTest`, `src/test/c/guard_harness.c`, `SoloistSourceArchiveTest` (nuova) | vedi sopra |

Non ho toccato il sottomodulo `engine`, le librerie glibc fissate, la guida nell'app né file fuori da Soloist.

### Sul telefono, in più

- Nel registro copiato una parola che il filtro non conosce è `[hidden]`. Se una riga utile ne ha troppi, mandami
  la riga e la stessa riga di `soloist.log` (build `.e4`): si aggiunge la parola a `SoloistWords.kt`.
- Le righe `guard: …` sono quelle di prima, carattere per carattere. Le scrive un'altra funzione (`write(2)`), e una
  prova lo controlla.

## Ritocchi finali

Il controllo finale ha detto **«pronto da unire»**, con tre punti minori. Li ho chiusi sul ramo
`t3/fluidify-soloist-ritocchi`, partito da `t3/fluidify-4` a `8183d762`, che contiene già l'unione con la R38 e
con la correzione d'avvio. Lavoro sulla VM, senza dispositivi. Prima le prove, poi le correzioni.

| # | Punto | Esito | Come |
|---|---|---|---|
| 1 | Le parole dell'elenco compongono nomi e titoli («Shape of You», «Let It Be», «Max Walker's speaker»), e `known()` li lasciava passare | **fatto** | Nel primo passo di `SoloistScrub.clean()`, subito dopo i campi, il testo tra virgolette diventa `[hidden]`: `'…'`, `"…"`, `«…»`, `“…”`, `‘…’` e `\"…\"` nel JSON con escape. Resta solo ciò che non è un nome: una chiave JSON (dopo `{` o `,`, prima di `:`), il vuoto, un segno del primo passo, `null`/`true`/`false`, un pezzo solo di forma sicura (versione, libreria, host di Spotify, numero, percorso o URL già ripulito), un valore d'enumerazione fatto di parole note (`OK`, `SMARTPHONE`), uno stato HTTP (`'404 Not Found'`). Un apostrofo non apre e non chiude: `Soloist's` e `Walker's` restano parole |
| 2 | Numeri: telefono in due gruppi, `0x` lunghi, parola nota + numero lungo | **fatto** | `phoneGroups` accetta due gruppi, se insieme fanno almeno 8 cifre e sono separati da spazio o `-` (`0571 123456`, `3331 234567`, `0571-123456`); da tre gruppi in su vale ancora la soglia di 7 cifre. Due gruppi separati da `.` restano, perché sono un decimale (`1234.5678`). La forma `0x…` tiene al massimo 8 cifre esadecimali: una più lunga diventa `[hidden]`. In `known()`, un numero di 4 cifre o più attaccato con `_`, `-` o `.` a una parola diventa `[n]`: `user_482913` esce come `user_[n]`. Senza separatore (`user482913`) era già `[hidden]`: `knows()` ammette dopo una parola solo un numero fino a 3 cifre |
| 3 | `controlExpired()` non era controllata dentro `admit` | **fatto** | In `admit`, sotto `lock`, prima di `approve()`: se i dieci minuti sono finiti mentre la build veniva inviata, `SoloistControlExpired`. Il ramo d'errore di `launcher.start` chiama `noControl()` sotto il lucchetto del motore, come il controllo all'inizio di `launch()`: il processo non parte, la sessione resta, la pagina offre «Riprova». Non c'è il falso «start failed» nel registro: `noControl()` fa avanzare la generazione |

`controlExpired()` dentro `admit` legge `controlDeadline` (volatile), l'orologio, lo stato e `engine.json`. Non prende il
lucchetto del motore, quindi l'ordine dei lucchetti non cambia: `admit` tiene `lock`, e `noControl()` gira dopo,
fuori da `admit`.

**Il limite che resta.** Un nome **senza** virgolette fatto solo di parole dell'elenco passa ancora («Device Living
Room became unavailable»). Le righe di Soloist viste finora mettono sempre tra virgolette i nomi dei dispositivi e
dei brani. Un valore JSON di una parola sola, fatto di una parola nota scritta tutta in maiuscolo, resta (`"OK"`,
`"SMARTPHONE"`).

### Le prove, e che cosa dicevano sul codice di prima

| Classe | Prova | Che cosa |
|---|---|---|
| `SoloistScrubTest` | `what Soloist puts in quotes, a device's or a song's name, is hidden even when made of known words` | i tre casi del controllo, `«…»`, `“…”`, valori JSON (anche con escape e con apici), idempotenza; restano uguali `Soloist's …`, `'404 Not Found'`, `"libsqc.so"`, i JSON di `getInfo` e `addUser`, `'apresolve.spotify.com'` |
| `SoloistScrubTest` | `a phone number in two groups goes, and a long hex constant or number glued to a known word` | `0571 123456`, `3331 234567`, `0571-123456`, `+39 0571 123456`, `1234 5678`; restano due gruppi corti, porte, decimali, orari, versioni; `0x7f3a12bc` resta, `0x7f3a12bc4` e `0x00007f3a12bc4567` no; `user_482913`, `user-482913`, `user482913`; `x86_64`, `login5`, `slot_12` restano; percorsi e URL tra virgolette |
| `SoloistScrubTest` | `a line with data keeps its words and loses the data` | **asserzione cambiata**: `Device 'Living Room' became unavailable` ora esce `Device '[hidden]' became unavailable` |
| `SoloistEngineTest` | `ten minutes that end while a start waits for its approval stop it there, and nothing is started` | sessione non confermata, primo avvio, uscita da sola senza `stop()`; al secondo `start()` i dieci minuti finiscono durante l'invio della build. Deve risultare `NO_CONTROL`, sessione tenuta, `specs` fermo a 1, niente «start failed», e un altro `start()` non riparte |

`fy-soloist-rit-prima`, `:soloist:testDebugUnitTest` con `SoloistScrubTest` e `SoloistEngineTest` sul codice di
`8183d762`: **87 test, 4 falliti**, tutti per il motivo giusto (XML in `build/soloist-rit/prima-xml/`):
- `'Living Room'` lasciato intero (due prove);
- `call 0571 123456 now` lasciato intero;
- `a process approved after its ten minutes expected:<1> but was:<2>`.

Una prova JUnit si ferma alla prima asserzione. Per vedere anche gli altri casi li ho messi in una classe temporanea,
un caso per prova (`fy-soloist-rit-prima-casi`, sempre sul registro di `8183d762`), e poi l'ho tolta. Sono caduti
**11 casi su 12**: `Shape of You`, `Let It Be`, il titolo JSON, i tre telefoni, i due `0x`, `user_482913`,
`user-482913`. È passato solo `user482913`, che era già nascosto.

Corse brevi durante il lavoro, tutte via `gradle-slots`:
- `fy-soloist-rit-mirata-1`, `:soloist:testDebugUnitTest`: FAIL, 2 su 274. Un URL tra virgolette veniva nascosto,
  e un percorso o un URL di un pezzo solo ora resta, perché lo legge `known()`. Nella mia prova c'era `arm64-v8a`,
  che anche prima usciva `arm64-[hidden]` (`v8a` non è nell'elenco): l'ho tolto dalla prova.
- `fy-soloist-rit-mirata-2`: **PASS**, 274 test.

| Classe | Prima | Dopo |
|---|---:|---:|
| `SoloistScrubTest` | 31 | 33 |
| `SoloistEngineTest` | 53 | 54 |

Nessuna prova tolta. Una sola asserzione cambiata, quella di «Living Room».

### File toccati

| File | Cosa |
|---|---|
| `soloist/src/main/…/SoloistLog.kt` | `hideQuoted()` nel primo passo, `phoneGroups` a due gruppi, `0x` fino a 8 cifre, numero attaccato a una parola nota in `known()` |
| `soloist/src/main/…/SoloistWords.kt` | solo il commento: le parole possono comporre nomi, e le virgolette |
| `soloist/src/main/…/SoloistEngine.kt` | `controlExpired()` in `admit`, `SoloistControlExpired`, `noControl()` nel ramo d'errore |
| `soloist/src/test/…/SoloistScrubTest.kt`, `SoloistEngineTest.kt` | vedi sopra |

Le corse complete su questo ramo, che contiene anche l'unione, sono in [Integrazione 7](../INTEGRAZIONE-7.md).
