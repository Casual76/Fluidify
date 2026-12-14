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
| `guard: control option level=… name=… taken as set` | Soloist imposta opzioni TCP sulla connessione: sono accettate, va bene |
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
