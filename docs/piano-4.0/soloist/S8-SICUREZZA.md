# S8 — Revisione di sicurezza e privacy di Soloist (GPT-6.2 Sol)

- **Cosa**: tutto Soloist e i suoi agganci nell'app, al commit `8a046b68` di `t3/fluidify-4`.
- **Chi**: GPT-6.2 Sol xhigh, partito il 5/12 alle 06:39.
- **Come**: sola lettura. Sol ha verificato il codice, i sorgenti dell'engine fissato, le due liste del manifest e gli otto SHA-256 del runtime distribuito, che coincidono. Non ha fatto build, non ha usato dispositivi e non ha scaricato il binario di Spotify.
- **Verdetto sul commit esaminato**: **Soloist non va in beta così com'è.** La revisione proponeva queste correzioni:
  - la verifica firmata delle build;
  - la revoca del processo che gira davvero;
  - l'account legato alla sessione, con la pulizia all'uscita;
  - il rispetto dell'offline manuale;
  - il confinamento dei canali di controllo;
  - le correzioni al rinnovo e al registro;
  - la pubblicazione dei sorgenti corrispondenti.

## Tabella

| Criterio | Voto | Perché |
|---|---:|---|
| Integrità del binario scaricato e del rinnovo | 2/5 | HTTPS, origine fissa, limiti di dimensione e controllo ELF ci sono. Manca una prova indipendente che la build sia autentica, e un rinnovo interrotto può perdere la build buona |
| Runtime (glibc, lanciatore, processo, cartella dell'app) | 2/5 | Le librerie hanno hash fissati. Però il processo ha la stessa identità di Fluidify, e la verifica del file avviene in un momento diverso dalla sua apertura |
| Canali locali e di rete | 2/5 | La FIFO è privata e il WebSocket ascolta solo in locale, ma il WebSocket non riconosce chi lo chiama. Dopo il ritiro dell'annuncio ZeroConf resta aperta la questione della porta |
| Chiave e account | 2/5 | La chiave è cifrata. Però un account sconosciuto può suonare, e l'uscita dall'account lascia viva la sessione di Soloist |
| Dati personali | 3/5 | I log della Jam sono puliti. Il registro di Soloist invece tiene testo libero, e il filtro lascia passare alcuni ID |
| Superficie Android | 3/5 | UID e firma sono controllati e il provider è ristretto. Il controllo del manifest guarda solo i nomi, non gli attributi di sicurezza |
| Tenuta delle 11 correzioni di S1–S3 | 3/5 | Le protezioni principali ci sono ancora. Restano scoperti account, verifica dei byte, revoca e scadenza |
| Licenze | 2/5 | Manca l'offerta dei sorgenti collegata all'APK (lavoro S8-licenze in corso) |
| Chi non usa Soloist non è esposto | 4/5 | Nelle build senza Soloist non c'è niente. In quelle con Soloist il motore resta spento finché l'utente non lo accende |

## Problemi

1. **Grave · verificato · una build ricevuta via HTTPS ottiene i permessi di Fluidify.**
   - **Il difetto**: il download controlla host, TLS, dimensione e formato ELF. L'hash invece viene solo calcolato e registrato, non confrontato con un valore atteso. Se il canale di distribuzione di Spotify, o la fiducia TLS, venisse compromesso, un eseguibile diverso verrebbe accettato. Girerebbe con l'UID dell'app: file privati, dati, rete.
   - **Proposta**: un **elenco firmato** dei digest approvati, che arriva da un canale indipendente, con revoca e protezione dal ritorno a versioni vecchie. In più, a lungo termine, un'identità Android separata per il processo.
   - **Dove**: `SoloistDownload.kt:546`, `launch.c:267`.
   - **Decisione**: Alessio ha accettato il rischio. Vedi «Dopo il ricontrollo».
2. **Grave · verificato · l'uscita dall'account lascia la sessione di Soloist, e un account «sconosciuto» basta per usarlo.**
   - **Il difetto**: i dati di Soloist si cancellano solo con «Dimentica l'abbinamento». Al primo abbinamento il WebSocket segnala l'accesso prima che il log dica chi è, e `UNKNOWN` è ammesso anche al passaggio automatico.
   - **Proposta**: legare la sessione all'account di Fluidify e chiedere una conferma positiva prima di audio, comandi e Jam. Stop, cancellazione e azzeramento diventano parte dell'uscita e del cambio account. Un conflitto esplicito vince sulla presenza del dispositivo nelle liste di Connect.
   - **Dove**: `PlaybackService.kt:1526`, `SoloistEngine.kt:662`, `:758`, `SoloistPolicy.kt:59`.
3. **Medio · verificato · il freno per hash può non fermare il processo che sta girando.**
   - **Il difetto**: il controllo legge l'hash della build su disco, non quella in esecuzione. Inoltre all'avvio la lista dei flag può essere vecchia o vuota.
   - **Proposta**: controllare a parte `runningSha` e la build candidata, fermare subito un processo revocato e tenere l'ultima politica valida.
   - **Dove**: `SoloistEngine.kt:172`, `:293`, `SoloistLink.kt:234`, `SoloistRenewal.kt:185`.
4. **Medio · documentato per il WebSocket, sospetto per ZeroConf · canali di controllo.**
   - **Il difetto**: un'altra app sul telefono può leggere quello che suona e la coda, e comandare la riproduzione e il volume attraverso il WebSocket in loopback. ZeroConf: se il binario tiene aperto il server anche dopo il ritiro dell'annuncio, un dispositivo sulla Wi-Fi potrebbe tentare di abbinare il proprio account.
   - **Proposta**: confinare il canale di controllo, o rinunciare al WebSocket finché non esiste un canale autenticato. Abbinamento solo in una finestra esplicita.
   - **Dove**: `SoloistProcess.kt:116`, `SoloistAudio.kt:114`, `ZeroConf.kt:53`.
5. **Medio · verificato · l'offline manuale lascia aperta la rete propria di Soloist.**
   - **Il difetto**: con l'offline acceso a mano e la Wi-Fi attiva, il processo e il rinnovo (WorkManager, client HTTP proprio) possono andare avanti.
   - **Proposta**: la stessa politica all'avvio, sul processo già acceso e sulle richieste in corso. Bloccare anche il lavoro già in coda quando l'utente spegne Soloist.
   - **Dove**: `Soloist.kt:79`, `SoloistLink.kt:324`, `SoloistRenewal.kt:184`.
6. **Medio · verificato · il rinnovo può perdere l'ultima build buona.**
   - **Il difetto**: un'interruzione fra lo spostamento dei binari e la scrittura di `builds.json` lascia la build buona senza il suo record. Due crash all'avvio della build nuova lasciano Soloist in rinuncia. La cache della verifica si fida di dimensione e data. Fra il controllo e l'apertura passa del tempo. Con l'orologio spostato indietro, la validità locale si allunga.
   - **Proposta**: file immutabili per digest, un puntatore atomico, la verifica degli stessi byte che si consegnano al lanciatore, una scadenza persistente.
   - **Dove**: `SoloistDownload.kt:359`, `:384`, `SoloistEngine.kt:462`.
7. **Medio · verificato · il registro può tenere dati che poi finiscono nel report.**
   - **Il difetto**: ID Spotify di 22 caratteri, un nome precedente, numeri lunghi raggruppati. Lo ZIP contiene il registro di Soloist con un interruttore a parte. Uno screenshot può mostrare il nome dell'account.
   - **Proposta**: registrare solo eventi e campi ammessi, azzerare il registro al cambio di account, mostrare il nome completo solo su richiesta.
   - **Dove**: `SoloistEngine.kt:624`, `SoloistScreens.kt:261`, `SoloistSettings.kt:108`.
8. **Medio · verificato · una richiesta della Jam può arrivare dopo l'uscita dall'account.**
   - **Il difetto**: l'invio parte dopo il controllo dell'account, e `leave` ed `end` aggiornano lo stato anche con una risposta che arriva tardi.
   - **Proposta**: legare invio e aggiornamenti allo stesso account, e cancellare richieste e stato all'uscita.
   - **Dove**: `SpotifyJam.kt:93`, `:163`, `JamSection.kt:108`.
9. **Medio · sospetto a runtime · da dove arrivano i tasti multimediali.**
   - **Il dubbio**: il ricevitore è esportato. Va verificato se un'app comune riesce a far riprendere la coda passando dal ricevitore o dal servizio esportato.
   - **Dove**: `ColdMediaButtonReceiver.kt:17`, `PlaybackService.kt:2182`, `MediaBrowseTree.kt:218`.
10. **Medio · verificato · manca il collegamento fra i binari e i loro sorgenti esatti.**
    - **Cosa serve**: offerta o copia dei sorgenti della glibc, di `libgcc_s` e `libatomic` e di Fluidify/Square, collegata dalla pagina di download e dalle licenze nell'app. Il binario di Spotify resta fuori dall'APK.
    - **Stato**: in lavorazione su `t3/fluidify-s8-licenze`.
11. **Minore · verificato · le liste del manifest controllano solo i nomi.**
    - **Il difetto**: un componente già elencato può diventare esportato, o perdere il suo permesso, senza che il controllo se ne accorga.
    - **Proposta**: confrontare anche `exported`, i permessi, le autorità e le concessioni URI.
    - **Dove**: `app/build.gradle.kts:445`.

## Le 11 correzioni di S1–S3

Tengono nel caso ordinario. Restano dei buchi:

| Correzione | Cosa resta |
|---|---|
| 2 | La scadenza non sopravvive a un riavvio o a «Riprova» |
| 3 | Restano scoperti l'account sconosciuto, l'uscita dall'account e la revoca selettiva |
| 4 | La cache si fida di data e dimensione |
| 8 | Un'interruzione fra file e metadati |
| 9 | Ritardo della politica e hash sbagliato durante il cambio di build |
| 10 | I callback di log e socket vanno legati alla generazione del processo |

## Rischi che restano, da spiegare agli utenti

- **Spotify può cambiare Soloist**, o una nuova versione di Android può fermarlo. In quel caso Fluidify torna a librespot.
- **Durante l'abbinamento** il telefono è visibile sulla Wi-Fi, con il nome del modello. Meglio usare una rete fidata.
- **La chiave** è cifrata sul telefono, ma all'avvio di Soloist serve in chiaro. Chi ha accesso privilegiato al telefono potrebbe vederla. Se succede, si revoca dal pannello di Spotify.
- **Un QR della Jam è un invito**: chi riceve il link o l'immagine può tentare di entrare. Il lettore di Google legge il QR senza dare a Fluidify il permesso della fotocamera.
- **Prima di condividere un report**, guardare cosa mostra lo screenshot.

## Chi corregge

- **Punti 2–9 e 11**: un agente Sol, partito il 5/12 (vedi STATO).
- **Punto 1**: rischio accettato da Alessio.
- **Punto 10**: il lavoro S8-licenze.

## Dopo la revisione

| Punto | Intervento e verifica |
|---|---|
| 1 · Origine delle build | Alessio ha scelto di fidarsi di Spotify. Il download, l'avvio e il ritorno a una build precedente condividono il controllo dei digest in `SoloistRemotePolicy.allows(sha256)`. |
| 2 · Account | La sessione conserva il legame con l'account verificato di Fluidify. Fino alla conferma dalla sessione o dalla lista Connect dello stesso account, Fluidify scarta l'audio di Soloist e ne blocca i comandi e l'avvio o l'ingresso in una Jam. Un nome esplicitamente diverso prevale sulla lista Connect. Uscita e cambio account fermano Soloist, cancellano sessione, cache e chiave e azzerano il registro. Test in `SoloistEngineTest`, `SoloistPolicyTest` e `SpotifyJamTest`. |
| 3 · Freno | La politica valida si salva con sostituzione atomica. Una lettura dall'origine fallita o indecifrabile lascia in vigore la copia precedente. Il motore controlla il digest del processo in esecuzione e quello dei byte candidati, anche se il puntatore cambia nel frattempo. Test in `SoloistEngineTest` e `SoloistDownloadTest`. |
| 4 · Canali di controllo | Spotify documenta `--ws ADDR:PORT` via TCP senza autenticazione del client. Fluidify usa un socket Unix nella cartella privata, con controllo dell'UID. Il lanciatore apre il socket prima di applicare un filtro del kernel che blocca nuovi listener TCP durante la riproduzione. Per ZeroConf usa un processo separato con `--pair`, senza WebSocket e senza audio, solo dopo il tocco dell'utente. Spotify documenta l'uscita a fine abbinamento in questa modalità. Nella modalità ordinaria usata prima della revisione, Fluidify ritirava l'annuncio NSD. La durata del listener di quella modalità resta da osservare sul telefono. Durante la riproduzione, anche se la build prova ancora ad aprire ZeroConf, il filtro rifiuta l'ascolto. La sequenza dei processi, la finestra e il ritiro dell'annuncio sono coperti da `SoloistEngineTest`. Il funzionamento con Spotify e Android va verificato sul telefono in B33. [WebSocket](https://developer.spotify.com/documentation/soloist/reference/websocket-api), [opzioni CLI](https://developer.spotify.com/documentation/soloist/reference/command-line). |
| 5 · Offline e spegnimento | La stessa politica di rete di Fluidify ferma il processo e cancella le richieste a CDN e manifest, comprese quelle che stanno leggendo una risposta. Spegnere Soloist invalida i permessi di rete presi prima e toglie dalla coda il rinnovo periodico e quello manuale. Test in `SoloistEngineTest` e `SoloistNetworkTest`. |
| 6 · Rinnovo | La build viene conservata per digest e il puntatore viene sostituito in un solo passo. Una candidata in prova non sostituisce la riserva confermata. La pipe privata consegna al lanciatore gli stessi byte che Fluidify ha verificato, con un via libera finale. Il lanciatore sigilla il memfd prima di mapparlo. Scadenza e limite dell'orologio restano su disco. Test in `SoloistDownloadTest` e `SoloistEngineTest`. |
| 7 · Registro | Il registro accetta eventi predefiniti e, per l'audio, solo campi numerici limitati per formato, frequenza e canali. Il nome completo si mostra dopo aver scelto «Mostra il nome dell’account». All'uscita o al cambio account il registro si svuota. Test in `SoloistLogTest`, `SoloistEngineTest` e `SoloistReportSectionTest`. |
| 8 · Jam | Invio e risposta dipendono dallo stesso accesso verificato. L'uscita cancella le chiamate HTTP e invalida anche le risposte già in viaggio. Il risultato del QR vale per l'account e il dispositivo attivi all'apertura del lettore. Test in `SpotifyJamTest`. |
| 9 · Tasti multimediali | Media3 consegna al player gli eventi `MEDIA_BUTTON` ricevuti da un servizio avviato. Il servizio di Fluidify ora li accetta solo con la ricevuta del ricevitore. Il ricevitore richiede il permesso di sistema `MEDIA_CONTENT_CONTROL`. I test `C25MediaButtonReceiverTest` verificano permesso e ricevuta. La compatibilità con cuffie, Bluetooth e controllo di sistema è da provare in B37. [Media3](https://developer.android.com/reference/androidx/media3/session/MediaSessionService), [manifest Android](https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/master/core/res/AndroidManifest.xml). |
| 10 · Licenze | Intervento sul ramo dedicato. |
| 11 · Manifest | Il confronto blocca modifiche a `exported`, permessi, autorità e concessioni URI, oltre alle aggiunte e rimozioni. `checkReleaseManifestComponents` confronta una lista per ciascuna variante. |

Per i buchi di S1–S3, la correzione 2 è nel punto 6, la 3 nei punti 2 e 3, la 4 nel punto 6, la 8 nel punto 6 e la 9 nel punto 3. Per la correzione 10, i callback del log e del socket verificano la generazione del processo, e una chiusura del socket verifica anche la generazione della connessione. `SoloistEngineTest` copre l'arrivo tardivo dopo l'uscita.

La prima apertura con dati di una versione precedente richiede un nuovo abbinamento se la sessione salvata non ha un proprietario verificato. La finestra ZeroConf espone il telefono alla rete locale mentre l'abbinamento è aperto. Prima della conferma Fluidify tiene chiuso l'audio, anche se Spotify ha già concluso l'accesso. Il binario resta eseguito con l'identità di Fluidify. Una richiesta Jam già ricevuta dai server di Spotify può essere applicata anche se l'uscita annulla la risposta locale.

Nessun dispositivo è stato usato per questo intervento. Le verifiche di compatibilità con il binario reale e quelle dei tasti fisici sono nel blocco B di `PROVE-SESSIONE.md`.

### Corse della correzione

| Corsa | Esito |
|---|---|
| `fy-s8-sic-motore` | FAIL. Il runtime C ha compilato. La compilazione Kotlin ha trovato un errore di tipo nel calcolo della scadenza, corretto in `082fe2f2`. |
| `fy-s8-sic-con-soloist`, prima di integrare `df8ccf0b` | FAIL. APK debug di telefono e Wear generati, manifest passato. XML: protocollo Wear 97/97, Soloist 155/158, core 62/62, Wear 202/202, app 2.570/2.582. Il commit `96eb27d9` corregge il riavvio di abbinamento e l'osservatore dell'offline, allinea i test alla precedenza del conflitto e aggiunge una prova che la coda non passa a un account revocato. |
| `fy-s8-sic-integrata-con` | PASS, 20 min 30 s. APK debug telefono e Wear, manifest di rilascio, 3.107 test da XML: protocollo Wear 97, Soloist 158, core 62, Wear 202, app 2.588. Zero fallimenti, errori o salti. |
| `fy-s8-sic-integrata-senza` | PASS, 15 min 20 s. Manifest di rilascio, 2.790 test da XML: app 2.588, Wear 202. Zero fallimenti, errori o salti. |

Gli otto digest in `soloist/runtime/glibc/SHA256SUMS` sono stati confrontati con le librerie committate e coincidono. Entrambe le corse integrate usano JBR Android Studio 21.0.10. Lanciatore e guardia sono generati dai sorgenti con `:soloist:compileSoloistRuntime`. I quattro binari generati hanno gli stessi hash prima e dopo l'unione delle intestazioni. Nell'APK del telefono coincidono tutti e 12 gli hash del runtime Soloist. L'APK Wear include il core per arm64-v8a e armeabi-v7a.

## Dopo il ricontrollo

| Difetto | Correzione | Prova |
|---|---|---|
| 1 · Freno | Un solo aggiornamento della politica per servizio, guida, avvio automatico e rinnovo. Anche il via libera del lanciatore aspetta la lettura in corso. Se la risposta manca o è illeggibile, vale la politica salvata. | `SoloistBrakeTest`, B35 |
| 2 · ZeroConf | Durante l'abbinamento il processo nativo controlla il tubo tenuto aperto da Fluidify e una scadenza fissata dal kernel. Se si chiude il tubo o scadono i dieci minuti, il processo figlio viene chiuso. L'avvio dell'app ripulisce i processi rimasti. | `SoloistEngineTest` per il limite passato al lanciatore e `SoloistRuntimeTest` per la pulizia. Morte dell'app e timer nativo da provare in B33. |
| 3 · Offline e spegnimento | Il segnale di arresto arriva prima della cancellazione delle richieste. Dopo la preparazione su disco si verifica di nuovo il permesso prima di sostituire il puntatore. | `SoloistEngineTest` trattiene un rinnovo prima del cambio di puntatore e verifica arresto e puntatore. B34 sul telefono. |
| 4 · WebSocket | Lo stesso processo mantiene la conferma dell'account e la coda durante la riconnessione. L'uscita dall'account, una discordanza o la fine del processo fanno perdere la conferma. | `SoloistEngineTest` interrompe il canale, riconnette la stessa generazione e verifica l'uscita esplicita. B33 con il socket reale. |
| 5 · Chiave | La guida cattura l'accesso Spotify verificato al tocco. Il salvataggio lo verifica nella scrittura e la guida distingue chiave salvata, formato invalido, accesso rifiutato ed errore della cassaforte. | `SoloistEngineTest` cambia l'accesso prima del salvataggio e durante la scrittura. B36 verifica l'esito visibile e il cambio account. |
| 6 · Scadenza | Il lanciatore riceve il via libera solo se il digest è ancora valido e l'orologio rispetta l'ultima ora registrata. Un timer e la notifica Android del cambio d'ora applicano lo stesso controllo al processo acceso. | `SoloistEngineTest` sposta l'orologio prima del via libera e con il processo acceso. B35 sul telefono. |
| 7 · Tasti multimediali | Il ricevitore torna pubblico senza `MEDIA_CONTENT_CONTROL`, secondo la dichiarazione di Media3. Il servizio continua a chiedere la ricevuta e le due liste del manifest sono aggiornate. | `C25MediaButtonReceiverTest`, `checkReleaseManifestComponents` e B37. |
| 8 · Tentativo di accesso | Lo stop svuota il tentativo in attesa. Un nuovo abbinamento può programmare di nuovo il tentativo automatico. | `SoloistEngineTest` annulla un abbinamento dopo il primo errore di rete, lo riapre e osserva il secondo tentativo. |

Un'app qualsiasi può chiedere al ricevitore di far riprendere la coda dell'utente quando Fluidify ha un account valido e una coda riprendibile. È il rischio residuo accettato per i comandi da cuffie, Bluetooth e sistema.

**Punto 1 della revisione.** Alessio ha deciso «fiducia in Spotify, sempre» e ha accettato il rischio. Fluidify si fida del programma scaricato da Spotify. Se quel canale venisse compromesso, un programma falso avrebbe gli stessi permessi di Fluidify. Il digest verifica i byte consegnati al lanciatore. `SoloistRemotePolicy.allows` resta il punto unico per il controllo dei digest e applica il blocco a distanza delle versioni. La scelta esclude un elenco firmato.

Durante l'abbinamento, ZeroConf resta visibile sulla rete locale per la finestra autorizzata. Senza una prima politica salvata, un errore nella lettura usa la politica predefinita. Il collaudo con Spotify e Android è nelle prove B33–B37.

### Corse dopo il ricontrollo

| Corsa | Esito |
|---|---|
| `fy-s8-sic2-mirati` | PASS in 83 s. Lanciatore ricompilato con NDK r28c. Soloist 167 test in 16 XML, zero errori, fallimenti o salti. |
| `fy-s8-sic2-senza` | PASS in 21 min 49 s. Manifest di release passato. App 2.588 test in 333 XML, inclusi sette test del ricevitore e cinque delle licenze. Wear `UP-TO-DATE`, con 202 test in 40 XML. Zero errori, fallimenti o salti. |
| `fy-s8-sic2-con` | FAIL. APK debug di telefono e Wear, manifest di release e controllo dell'indirizzo dei sorgenti passati. Soloist 168 test, core 62, protocollo Wear 97 e Wear 202, tutti verdi. Il processo dei test app è uscito con codice 10 dopo un'eccezione di Pampa Account durante un test Jam di Robolectric. Il commit `2a6626e2` fa usare a quei test l'applicazione Android di base, come ai test di importazione Spotify. |
| `fy-s8-sic2-con-verifica` | PASS in 22 min 45 s. APK debug di telefono e Wear, manifest di release e controllo dell'indirizzo dei sorgenti passati. App 2.588 test appena eseguiti. Soloist 168, core 62, protocollo Wear 97 e Wear 202 con risultati aggiornati per gli stessi input. In totale 3.117 test nei file XML, zero errori, fallimenti o salti. |

La corsa senza Soloist ha verificato lo stesso codice dell'app prima dell'isolamento del test Jam. L'unica modifica successiva ai sorgenti Kotlin riguarda la configurazione Robolectric di quel test, verificata nella corsa con Soloist.

Il nuovo `libsqlaunch.so` ha SHA-256 `3e2ec0807d973d38edbefbade7e9bccde662c8665f834b7578f2fa23164e75f2` nella build Windows. Nell'APK debug del telefono coincidono tutti e 12 gli hash del runtime. Otto corrispondono ai valori fissati in `soloist/runtime/glibc/SHA256SUMS` e quattro ai file appena compilati dall'NDK. Rispetto all'APK di prova precedente cambia solo il lanciatore. L'APK Wear contiene il core per `arm64-v8a` e `armeabi-v7a`.

## Dopo il secondo ricontrollo

| Difetto | Correzione | Prova |
|---|---|---|
| 1 · Chiave e proprietario | La cassaforte salva la chiave e il digest del proprietario in una sola voce cifrata. Al riavvio si cancella la vecchia chiave senza proprietario o quella di un altro account. Chi aveva salvato una chiave nel vecchio formato deve reinserirla. | `SoloistEngineTest.restartKeepsOnlyAKeyAtomicallyBoundToTheVerifiedAccount` ricrea il motore con la stessa cassaforte, anche quando manca il file della sessione. `keySaveRefusesAnAccessThatChangedBeforeOrDuringTheWrite` verifica il rifiuto se cambia l'accesso. B36 verifica l'esito nella guida. |
| 2 · Scadenza dal processo | Il lettore dei messaggi invia subito il segnale di arresto al processo che ha segnalato la scadenza. La conferma dell'account e l'aggiornamento del registro proseguono sull'altro thread. | `SoloistEngineTest.processExpiryKillsBeforeAccountConfirmationCanWriteTheBuildRegistry` verifica l'arresto mentre il registro è ancora occupato e la registrazione della scadenza dopo che si libera. B35 copre il processo reale. |
| 3 · WebSocket | Durante la riconnessione la coda resta su Soloist e i comandi sospesi risultano disabilitati. Dopo la nuova conferma dal socket si chiedono lo stato e la coda. La pausa mostrata segue la risposta di Soloist. Il Wear riceve un avviso durante la riconnessione e continua a mostrare lo stato effettivo del telefono. | `SoloistEngineTest.reconnectSuspendsCommandsAndRefreshesStateAndQueueAfterFreshAuth` verifica le due richieste e il rifiuto dei comandi del vecchio socket. `SoloistReconnectPlayerTest` preme pausa durante la riconnessione e verifica i controlli e lo stato Media3. `PhoneRemoteTest.soloistPauseWaitsForThePhonePlaybackState` verifica che il Wear aspetti lo stato confermato. B33 copre il socket reale. |

Le prove sul telefono restano da eseguire nel blocco B. Questo giro modifica il codice Kotlin e le risorse dell'app. Il runtime C e i suoi digest restano quelli del giro precedente.

| Corsa | Esito |
|---|---|
| `fy-s8-sic3-mirati` | FAIL prima dei test. PowerShell ha diviso le opzioni `-Pfluidify` in più argomenti. La corsa successiva li passa interi. Nessun XML della corsa. |
| `fy-s8-sic3-mirati-verifica` | FAIL nella compilazione del test. Gradle ha compilato il motore Kotlin. Il test di scadenza usava un parametro del processo finto senza conservarlo. La correzione è nella corsa completa. Nessun XML della corsa. |
| `fy-s8-sic3-con` | PASS in 19 min 43 s prima della correzione Wear. APK debug telefono e Wear, manifest di rilascio, 3.120 test in 421 XML. Zero fallimenti, errori o salti. |
| `fy-s8-sic3-con-finale` | PASS in 23 min 8 s, con la correzione Wear. 3.121 test in 421 XML, zero fallimenti, errori o salti. La corsa era già partita nella finestra di spazio insufficiente su D. I due APK hanno superato la verifica CRC e `git fsck --no-dangling` è riuscito. L'esito resta intermedio. |
| `fy-s8-sic3-con-dopo-spazio` | FAIL in 26 min 1 s. Gradle ha rigenerato entrambi gli APK, integri al controllo CRC, e ha rieseguito il manifest. 3.121 test in 421 XML, con un fallimento in `OAuthLoopbackReceiverTest` alla riapertura di una porta locale. Le regressioni di questo giro sono tutte verdi. |
| `fy-s8-sic3-con-verifica-dopo-spazio` | PASS in 19 min 4 s. APK debug telefono e Wear, manifest di rilascio, 3.121 test in 421 XML con zero fallimenti, errori o salti. La suite app è stata rieseguita per intero ed è passato anche il test OAuth. Per gli stessi input Gradle ha riutilizzato gli APK, il controllo del manifest e i risultati delle altre suite prodotti dopo le 15:50. |
| `fy-s8-sic3-senza` | PASS in 24 min 34 s. Il manifest di rilascio e le suite app e Wear sono stati rieseguiti senza Soloist. 2.792 test in 374 XML con zero fallimenti, errori o salti. |

## Dopo il ricontrollo di Muse (7/12)

| Difetto | Correzione | Prova |
|---|---|---|
| D2 · Ritmo audio prima della conferma | In `SoloistAudio.kt`, i pacchetti `PcmPacket.Audio` scartati mentre l'account non è ancora confermato vengono ritmati alla loro durata nominale (`frames * 1000.0 / rate`, con accumulo frazionario in stato locale `UnconfirmedPacerState` per ciascuna generazione di `readLoop(feed)` e ripiego sul formato dell'output). Rate anomali fuori da `8_000..768_000` Hz (o canali fuori da `1..8`) vengono ignorati e la singola attesa per pacchetto è limitata a `2_000 ms`. L'attesa procede a passi brevi interrompibili (`10 ms`) ed è svegliata subito da `close()`, cambio generazione o conferma dell'account (`wakePacer()`). | `SoloistAudioTest` (3 test): ritmo nominale, accumulo sub-ms, isolamento fra generazioni, limiti su rate/canali/attesa massima, interruzione immediata alla conferma, su `close()`, cambio generazione e risveglio reale della `Condition`. |
| D3 · Stop offline fuori dal thread chiamante | In `SoloistNetwork.kt`, `Soloist.kt` (`SoloistNetworkController`) e `SoloistEngine.kt`, la revoca sincrona sul thread chiamante è interamente lock-free (`AtomicLong` per `generation`/`socketGeneration` in `SoloistEngine` e `SoloistNetwork.revoke()`). In `Soloist`, `networkController` e tutte le proprietà usate dall'osservatore sono inizializzate prima del blocco `init` che registra `observeNetwork()`. `SoloistNetwork` traccia la generazione di ogni `Call`, così `cancelCalls(upToGeneration)` cancella solo le chiamate in corso fino alla generazione revocata risparmiando quelle aperte dopo il ritorno online. Cancellazione HTTP (`cancelCalls()` su lock separato da `Lease.publish()`), arresto del processo (`finishNetworkStop` / `reevaluate`) e WorkManager (`SoloistRenewalWorker.cancel` / `schedule`) girano serializzati su `Dispatchers.IO` senza propagare eccezioni, ricontrollando epoca e stato offline anche subito dopo `schedule()`. In `SoloistEngine.launch`, `admit` ricontrolla `generation` e `host.networkAllowed()` anche subito dopo `approve()`, uccidendo subito `pendingProcess` se revocato nel frattempo. **Compromesso esplicito:** per non bloccare mai la UI sui lock di lancio o pubblicazione, la chiusura fisica di un processo durante `approve()` o lo scambio atomico del puntatore di un download già pronto su disco prima dell'offline avvengono fuori dal thread chiamante (e uno scambio locale su disco non genera traffico né può avviare il processo mentre è offline). | `SoloistNetworkTest` (5 nuovi test): ritorno immediato senza blocchi né eccezioni, sequenze rapide offline → online → offline, offline durante `scheduleRenewal()`, revoca immediata con lock reale di `Lease.publish()` acquisito e `cancelCallsCancelsOldGenerationAndSparesNewerOnlineCall`. `SoloistEngineTest` (2 test): revoca logica/arresto differito e test di latenza con lock reali di `Lease.publish()` e `engine.lock` acquisiti in contemporanea. |
| D4 · Potatura delle build obsolete e legacy | In `SoloistDownload.kt` (`SoloistBuildStore`) e `SoloistEngine.kt`, `readRecord()` distingue stato `Valid`, `Absent` e `Invalid` (rifiutando JSON corrotti, file non regolari, oggetti vuoti `{}` o privi di chiavi dello schema `SoloistBuilds`): né `effectiveNow(persist = true)` né `flushPendingClockFloorLocked()` sovrascrivono un `builds.json` `Invalid` o `Absent` mentre esistono binari su disco (`hasBuildFilesOnDisk()`), e `prune()` non elimina nulla se il record non è `Valid`. Il passaggio `launching → running` usa un singolo `AtomicReference<ActiveBuilds>` senza finestre scoperte. Dopo la sostituzione atomica con `fsync` del file e `fsync` best-effort della directory padre (`syncParentDir`), vengono eliminati i `build-<sha>` non referenziati da `current`, `previous`, `activeShas` o `keepSha`; le copie legacy `soloist` / `soloist.previous` sono rimosse solo con i `build-<sha>` verificati su disco e `!launchInFlight()`. `stop()` non pota se nessun processo era attivo. | `SoloistDownloadTest`: `pruneRemovesObsoleteBuildsAndMigratedLegacyCopiesWhileKeepingCurrentPreviousAndRunning` e `pruneSkipsDeletionWhenBuildsJsonIsCorruptOrMissingAndKeepsLegacyWhileLaunching` (include `effectiveNow(persist = true)` su `builds.json` corrotto, `{}` e assente). `SoloistEngineTest.concurrentRenewalCannotPrunePinnedBuildBeforeLauncherOpensIt`. |
| D5 · `policy.json` corrotto fail-closed | In `SoloistPolicyFile.read()` (`SoloistDownload.kt`), il file viene aperto direttamente (`Files.readAttributes(..., NOFOLLOW_LINKS)` + `Files.readAllBytes`): solo `NoSuchFileException` restituisce `SoloistRemotePolicy.NONE`, mentre qualsiasi altro errore I/O, tipo non regolare (directory/symlink) o JSON non conforme allo schema stretto locale (`parseLocalFileOrNull`, che rifiuta `{"version": null}`, tipi stringa su booleani, chiavi estranee e chiavi JSON duplicate anche con escape Unicode `\uXXXX` via `hasNoDuplicateJsonKeys`) fa fail-closed (`SoloistRemotePolicy(suspended = true)`) finché un refresh valido non riscrive `policy.json`. `toManifest()` / `SoloistPolicyFile.write()` normalizza `blockedSha256` in minuscolo e ne verifica il formato SHA-256 (`[0-9a-f]{64}`). Anche `parseOrNull` rifiuta `{"version": null}`. | `SoloistDownloadTest.corruptOrEmptyPolicyFileFailsClosedUntilValidPolicyIsWritten` (assente, valido, JSON corrotto, vuoto, `{"version": null}`, chiavi duplicate e con escape Unicode, schemi estranei/invalidi, normalizzazione/rifiuto digest in `write()`, directory illeggibile e recupero). |
| D8 · Pavimento dell'orologio in memoria | In `SoloistBuildStore` (`SoloistDownload.kt`) ed `SoloistEngine.kt`, `effectiveNow(persist: Boolean = false)` aggiorna subito `memClockFloor` e riscrive `builds.json` solo quando `persist == true` oppure dopo almeno un'ora (`CLOCK_FLOOR_PERSIST_MS`), oltre che nelle scritture di stato (`install`, `rollBack`, `recordExpiry`, `markExpired`, `recordChecked`), in `onClockChanged()` (sia su rollback sia su salto in avanti) e all'arresto (`stop`, anche forzato). Se `persistClockFloorIfIdle()` cade durante un `publish` in corso (`inPublish > 0`), marca `clockFloorPendingPersist` senza bloccare e il pavimento avanzato viene salvato nel `finally` di `write()` (anche se `publish` viene revocato con eccezione) e in `finishNetworkStop()`. `clockRolledBack()` e `isExpired()` leggono `now()` e confrontano col pavimento sotto lo stesso `clockLock`, eliminando falsi rollback su orologio monotono in avanti. | `SoloistDownloadTest`: `effectiveNowAvoidsFrequentDiskWritesDetectsInHourRollbackAndPersistsHourlyOrOnDemand`, `concurrentForwardClockReadsNeverReportFalseRollback` e `clockFloorPersistsAfterRevokedPublishDuringForcedStop`. `SoloistEngineTest.inMemoryClockRollbackWithinTheHourStopsRunningProcess` (inclusa verifica post-riavvio con nuova istanza di `SoloistBuildStore` e `SoloistEngine`). |
| D7 · Irrobustimento controllo manifest | `CheckManifestComponents` in `app/build.gradle.kts` verifica anche gli attributi di sicurezza di `<application>` (`allowBackup`, `allowTaskReparenting`, `dataExtractionRules`, `fullBackupContent`, `usesCleartextTraffic`, `networkSecurityConfig`, `debuggable`, `permission`), `allowTaskReparenting` sui componenti, le firme canoniche di `<intent-filter>` (`autoVerify`, `priority`, `action`, `category`, `data`, `uri-relative-filter-group` preservando l'ordine di dichiarazione) dei componenti esportati e i `<meta-data>` di `<application>` e dei componenti esportati. Entrambe le baseline (`release.txt` e `release-soloist.txt`) sono aggiornate e verificate. | `:app:checkReleaseManifestComponents` con e senza `-Pfluidify.soloist=true`. |

### Corse dopo il ricontrollo di Muse

| Corsa | Esito |
|---|---|
| `fy-s8-muse-soloist-probe` | Giro 1 · FAIL atteso sul solo `:app:checkReleaseManifestComponents` (prima dell'aggiornamento delle baseline D7), 60 s con JBR 21.0.10 e `--no-build-cache`. `:soloist:testDebugUnitTest` verde: 180 test in 17 XML, 0 fallimenti, 0 errori, 0 saltati. |
| `fy-s8-muse-con-soloist` | Giro 1 · PASS in 5 min 1 s (`-Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a`, JBR 21.0.10, `--no-build-cache`). `:app:checkReleaseManifestComponents` passato contro `release-soloist.txt` (89 righe). XML: `:soloist` 180 test in 17 XML, `:app` Soloist 9 test in 4 XML; 0 fallimenti, 0 errori, 0 saltati. |
| `fy-s8-muse-senza-soloist` | Giro 1 · PASS in 1 min 5 s (`-Pfluidify.coreAbis=arm64-v8a`, JBR 21.0.10, `--no-build-cache`). `:app:checkReleaseManifestComponents` passato contro `release.txt` (85 righe). XML: `:app` Soloist 9 test in 4 XML; 0 fallimenti, 0 errori, 0 saltati. |
| `fy-s8-muse2-con-soloist` | Giro 2 (post-revisione Sol su `73d98588`) · PASS in 1 min 34 s (`-Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a`, JBR 21.0.10, `--no-build-cache`). `:app:checkReleaseManifestComponents --rerun` passato contro `release-soloist.txt` (89 righe). XML: `:soloist` 186 test in 17 XML (+6 nuovi test giro 2, 16 nuovi test totali), `:app` Soloist 9 test in 4 XML; 0 fallimenti, 0 errori, 0 saltati. |
| `fy-s8-muse2-senza-soloist` | Giro 2 · PASS in 55 s (`-Pfluidify.coreAbis=arm64-v8a`, JBR 21.0.10, `--no-build-cache`). `:app:checkReleaseManifestComponents --rerun` passato contro `release.txt` (85 righe). XML: `:app` Soloist 9 test in 4 XML; 0 fallimenti, 0 errori, 0 saltati. |
| `fy-s8-muse3-con-soloist` | Giro 3 (post-revisione Sol su `1c013c7f`) · FAIL in compilazione `:soloist:compileDebugKotlin` (`Return type mismatch` in `hasNoDuplicateJsonKeys`), corretto prima della corsa successiva. Nessun XML della corsa. |
| `fy-s8-muse3-con-soloist-v2` | Giro 3 · PASS in 1 min 14 s (`-Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a`, JBR 21.0.10, `--no-build-cache`). `:app:checkReleaseManifestComponents --rerun` passato contro `release-soloist.txt` (89 righe). XML: `:soloist` 188 test in 17 XML (+2 nuovi test e asserzioni estese D4/D5 nel giro 3, 18 nuovi test totali), `:app` Soloist 9 test in 4 XML; 0 fallimenti, 0 errori, 0 saltati. |
| `fy-s8-muse3-senza-soloist` | Giro 3 · PASS in 1 min 27 s (`-Pfluidify.coreAbis=arm64-v8a`, JBR 21.0.10, `--no-build-cache`). `:app:checkReleaseManifestComponents --rerun` passato contro `release.txt` (85 righe). XML: `:app` Soloist 9 test in 4 XML; 0 fallimenti, 0 errori, 0 saltati. |
