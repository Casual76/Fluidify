# Revisione GPT-6.3 Astra (xhigh, al posto di Neon) · AirPods giro 5 (16/12, 20:16)

Revisore indipendente in sola lettura, agente nuovo che non ha scritto il codice. Commit `ea864d48`. Testo riportato dall'orchestratore.

**Pronto per una prova sull’S25: sì.**  
**Pronto da unire: da non unire.**

Il giro 5 corregge la causa principale dell’«Arrestato» osservato sull’S25 e una gara reale nella chiusura del socket. Restano però casi concreti in cui si perde una riconnessione, si riattiva uno Stop precedente oppure si registra uno Stop che l’utente non ha chiesto.

Ho esaminato i nove commit fra `5c8310ab` ed `ea864d48`, tutti i 18 file modificati e i percorsi di produzione collegati. Revisione esclusivamente statica, senza modifiche, build, Gradle o dispositivi. Le righe indicate sono quelle di `ea864d48`. I collegamenti locali aprono i percorsi corrispondenti nella cartella condivisa, che rimane sul ramo precedente.

## 1. Problemi verificati

### 1. Alta — La migrazione può cancellare uno Stop autentico del giro 4

`AirPodsStartGate.kt:194–210`, `AirPodsRuntimeCodec.kt:16–24`.

**Scenario.** Nel giro 4 l’utente ferma una coppia verificata. `USER_STOP` conserva `enabled=true`. Successivamente Android registra un’uscita richiesta dall’utente. Un ingresso automatico del vecchio controller, per esempio un evento Bluetooth con profilo già connesso, esegue `reconcile()` prima di respingere l’ammissione.

Ho controllato direttamente la base. Alle righe 202–209 e 394–407 del vecchio `AirPodsStartGate.kt`, la riconciliazione poteva sostituire `USER_STOP` con `USER_REQUESTED_EXIT`, anche quando la sospensione esisteva già.

Il giro 5 trova quindi una coppia abilitata con `USER_REQUESTED_EXIT` e rimuove il blocco. Le cuffie ripartono contro la volontà precedente dell’utente.

**Certezza alta. Nuova conseguenza della migrazione, su un’ambiguità preesistente.** Non sappiamo quale causa fosse effettivamente salvata sull’S25.

**Correzione.** Separare nello stato persistente la volontà dell’utente dalla causa tecnica dell’interruzione. Per i vecchi valori realmente indistinguibili serve una decisione esplicita di prodotto. Lo schema attuale non permette di garantire contemporaneamente il recupero di tutti i blocchi accidentali e la conservazione di tutti gli Stop già sovrascritti.

Uno Stop ancora salvato correttamente come `USER_STOP`, `DISABLED` o `UNPAIRED` viene invece rispettato dal nuovo recupero.

### 2. Alta — Permesso ridato dalle Impostazioni con app chiusa, ricevitore disabilitato

`AirPodsAndroidRuntime.kt:544–552, 701–710, 1582–1589`, `AirPodsBootReceiver.kt:52–59`, `AndroidManifest.xml:98–105`.

**Scenario.**

1. Coppia verificata e consenso già presente.
2. Bluetooth revocato. Fluidify viene aperta oppure riceve un ingresso mentre manca il permesso.
3. Il controller registra `REVOKED` e disabilita il ricevitore A2DP del manifest.
4. Si chiude l’app e si restituisce il permesso dalle Impostazioni.
5. Le cuffie si ricollegano con Fluidify fuori esecuzione.

Il ricevitore rimane disabilitato. Non arriva il nuovo evento necessario per eseguire `restoreProductAccess()`. Senza un altro ingresso, come l’apertura dell’app, la coppia può rimanere senza controllo.

La prova `AirPodsAutomaticReconnectTest.kt:433–441` invoca direttamente `f.system()` dopo il ripristino. Così aggira proprio la decisione di Android sulla consegna al componente disabilitato. Il valore `DEFAULT` ripristina lo stato del manifest, che qui è disabilitato, come documentato da [PackageManager](https://developer.android.com/reference/android/content/pm/PackageManager#COMPONENT_ENABLED_STATE_DEFAULT).

**Certezza alta. Preesistente, recupero del giro 5 incompleto.**

**Correzione.** Conservare l’iscrizione precedentemente valida durante una revoca temporanea, subordinando ogni operazione al permesso effettivo. Continuare a disabilitarla per Stop, Disabilita e Dimentica. Provare la consegna attraverso il sistema dei componenti, evitando la chiamata diretta al ricevitore nella regressione.

Se il permesso viene restituito senza alcun evento successivo e con processo assente, Android non garantisce un risveglio immediato. Va garantito il recupero al primo ingresso legittimo disponibile.

### 3. Alta — Rimane una finestra fra avvio del servizio e aggancio del proprietario

`AirPodsComponents.kt:42–49, 70–99`, `AirPodsAndroidRuntime.kt:1591–1600, 1785–1808, 1835–1844`, `AirPodsFunctionalTestOwner.kt:51–71`.

**Scenario.** `onStartCommand()` acquisisce il proprietario e l’azione Stop della sessione A. L’aggancio effettivo del servizio al controller viene rinviato a un lavoratore IO. Prima che questo parta, il collegamento cade e torna.

Il controller vede ancora `service == null`, quindi può liberare la prenotazione senza aspettare `onDestroy()`. Può ammettere B mentre la precedente istanza del servizio conserva l’azione Stop di A.

Il lavoratore vecchio può agganciarsi alla nuova prenotazione, oppure accodare un `stopSelf()` che termina anche il nuovo avvio. Inoltre, l’azione Stop della notifica può risultare obsoleta e la conferma di distruzione non corrispondere alla nuova prenotazione.

**Certezza alta sulla finestra di concorrenza, frequenza sul telefono sconosciuta. Preesistente.**

**Correzione.** Registrare l’istanza del servizio e la generazione della prenotazione prima di accodare `attach()`. Vincolare aggancio, notifica e distruzione alla stessa generazione. Usare anche `stopSelfResult(startId)` per impedire a una chiusura vecchia di terminare un avvio successivo, secondo il [contratto Android del servizio](https://developer.android.com/reference/android/app/Service#stopSelfResult(int)).

### 4. Medio-alta — Dopo dieci secondi si può perdere la richiesta trattenuta correttamente dal nuovo codice

`AirPodsStartGate.kt:350–376`, `AirPodsAndroidRuntime.kt:1397–1406, 1537–1542, 1840–1844`.

**Scenario.** È già in attesa la coppia preferita. La lettura termina oltre dieci secondi dopo l’inizio della chiusura, ma il vecchio servizio non ha ancora ricevuto `onDestroy()`.

Il nuovo controllo aspetta correttamente il rilascio del trasporto. Subito dopo, però, `settleCleanup()` può considerare conclusa per scadenza anche la distruzione ancora mancante. `cleanupSettled()` estrae e cancella la richiesta. Il nuovo proprietario tenta di partire, mentre il registro conserva quello precedente fino alla distruzione. `claim()` fallisce e l’evento viene perso.

**Certezza alta sull’ordine descritto. Interazione fra il nuovo rilascio differito e una scadenza preesistente.**

**Correzione.** Impedire che la scadenza generica dichiari libera una prenotazione per la quale manca ancora la distruzione del servizio. Conservare la richiesta fino alla conferma effettiva. Aggiungere una regressione con lettura ritardata oltre dieci secondi e distruzione successiva.

### 5. Media — Diagnostica può scrivere uno Stop senza che l’utente abbia premuto Stop

`AirPodsAndroidRuntime.kt:525–526, 758–763, 1736–1744`, `AirPodsStartGate.kt:265–275, 304, 310–322`.

**Scenario.** L’utente avvia la verifica manuale in Diagnostica e lascia la pagina oppure manda l’app in background. La chiusura della verifica chiama `stopControls()` con il valore predefinito `USER_STOP`. Anche la scadenza della verifica può scrivere la stessa causa.

Il giro 5 conserverà indefinitamente quel blocco, interpretandolo come volontario.

C’è un secondo problema sul percorso riuscito. Dopo trenta secondi la verifica chiude il canale e tenta di promuovere la sessione mediante `refresh(RECEIVER)`. Sul medesimo collegamento A2DP, l’ordinale è già stato consumato dalla verifica e il nuovo tentativo può essere respinto come duplicato.

**Certezza alta. Preesistente.** Riguarda la verifica manuale, distinta dalla normale scoperta automatica.

**Correzione.** Separare l’annullamento tecnico della verifica dallo Stop persistente. Per la verifica riuscita, prevedere una sola promozione autorizzata della stessa connessione, oppure promuovere direttamente la sessione esistente.

### 6. Media — La deduplicazione lascia un secondo tentativo sulla stessa connessione

`AirPodsAndroidRuntime.kt:502–513, 564–566, 611–641`, `AndroidPlatform.kt:236–251`.

**Scenario.** L’app è visibile. Il lavoratore del ricevitore dinamico elabora `CONNECTING` quando il profilo Android è già passato a `CONNECTED`. Può avviare la scoperta senza `eventDevice`, quindi senza impostare `admittedFromA2dp`. Arriva poi il `CONNECTED` del manifest relativo alla stessa transizione. Il controller lo conserva come nuova riconnessione e, se il primo tentativo fallisce, può aprirne un secondo.

Anche un avvio contemporaneo da apertura dell’app o concessione del permesso può produrre lo stesso ordine.

**Certezza alta sulla sequenza ammessa dal codice. Difetto preesistente corretto solo in parte.**

**Correzione.** Legare la deduplicazione alla transizione osservata e all’ammissione già avvenuta, indipendentemente da quale ingresso abbia vinto la corsa. Aggiungere una prova con `CONNECTING` elaborato in ritardo, profilo già connesso e successivo `CONNECTED`.

Non ho trovato un ciclo autonomo infinito né una prova di due socket fisicamente attivi insieme. Il rischio dimostrabile riguarda tentativi consecutivi superflui.

### 7. Media — Due coppie collegate, la seconda può restare senza controllo

`AirPodsDiscovery.kt:9–19`, `AirPodsAndroidRuntime.kt:509–513, 582–587, 1450–1464`, `AirPodsBootReceiver.kt:32–42`.

**Scenario.** A è la coppia preferita attiva. B, anch’essa verificata, si collega mentre A è ancora collegata. L’evento di B viene scartato perché la selezione continua correttamente a preferire A.

A passa quindi al Mac e B resta l’unica coppia collegata. A schermo spento il ricevitore del manifest si limita a riarmare lo stato di A. Il ricevitore dinamico chiude il vecchio proprietario, ma la scoperta generale è condizionata alla visibilità. B non produce un altro `CONNECTED`.

**Certezza alta. Preesistente.**

**Correzione.** Alla perdita confermata della coppia attiva, rivalutare una volta il profilo completo. Se rimane una sola coppia verificata ed eleggibile, conservarne la richiesta fino alla chiusura del precedente servizio, rispettando le condizioni Android per l’avvio in background.

### 8. Media — L’host può ripubblicare uno stato superato dopo una scrittura fallita

`AirPodsHost.kt:145–175, 346–360, 473–474`, `AirPodsHostComposition.kt:190–199`, `AirPodsPropertyState.kt:69–78`.

**Scenario.** Il volume ricevuto è 40. L’utente imposta 37. Un aggiornamento dell’host acquisisce 37 mentre la scrittura è in corso e si sospende sulla lettura delle associazioni. La scrittura fallisce, un altro aggiornamento acquisisce 40 e pubblica il risultato. Il primo aggiornamento può terminare dopo e ripubblicare 37.

Il controllo finale verifica la revisione dello stato persistente, ma il cambio di stato del repository e del servizio non comporta necessariamente una modifica immediata di quella revisione.

Il repository esclude già `FAILED` da `propertyEffective()`. Quindi la sola distanza temporale fra `SEND_FAILED` e `CLOSED` non basta a spiegare un valore effettivo di 37 letto da uno stato aggiornato.

**Certezza alta sulla possibilità di pubblicazione fuori ordine. Media sulla sua responsabilità nel fallimento storico. Preesistente.**

**Correzione.** Serializzare gli aggiornamenti dell’host oppure scartare quelli superati da un aggiornamento più recente. Provare la sequenza con una barriera sulla lettura delle associazioni e controllare tutte le pubblicazioni successive al fallimento.

### 9. Media — Rimane lavoro Bluetooth sul thread principale

`SquareApp.kt:583–584`, `AirPodsHostComposition.kt:190–199, 295–301`, `AirPodsHost.kt:42–74, 145–159, 179–183`.

La nuova ricerca degli abbinamenti compatibili usa correttamente `Dispatchers.IO`. Tuttavia `host.refresh()` viene richiamato dalle coroutine Compose e, tornato dalla lettura dello stato persistente, esegue `bluetooth.prepare()`, `adapter.isEnabled` e la consultazione dei dispositivi connessi sul contesto del chiamante.

Il binding viene inoltre creato prima della condizione che mostra l’avviso automatico. Con permesso Android già disponibile, può interrogare il profilo prima dell’accettazione dell’avviso.

**Certezza alta. Preesistente.** Non ho riscontrato un nuovo avvio automatico del canale senza consenso iniziale.

**Correzione.** Leggere lo stato Bluetooth in IO e passare all’interfaccia un’istantanea già calcolata. Prima del consenso limitare le interrogazioni a quelle indispensabili per decidere se proporre l’avviso.

### 10. Bassa — I crediti con un collaboratore in comune perdono collegamenti validi

`PlayerState.kt:189–227`.

**Scenario.** Il primo brano è di A e X. Il secondo è di B e X. La nuova voce in coda contiene inizialmente solo il titolo e arrivano crediti completi senza identificativo del brano. Basta che il collegamento di X fosse presente nei crediti precedenti perché `oldLinks` risulti vero. Il codice cancella anche il collegamento nuovo e corretto di B.

Rimane inoltre possibile mostrare temporaneamente il vecchio nome se arriva soltanto il titolo nuovo insieme ai vecchi crediti. Una voce in coda con il solo nome può prevalere su metadati completi correttamente associati al brano.

**Certezza alta.** La perdita per sovrapposizione parziale dei collaboratori è nuova. Le altre due limitazioni esistevano già.

**Correzione.** Validare separatamente i singoli collegamenti e completare i crediti parziali della coda quando i metadati hanno l’identificativo corrente. Aggiungere il caso A+X → B+X.

## 2. Dubbi da provare sul telefono

| Caso | Valutazione |
|---|---|
| Aggiornamento sul posto | Il percorso di recupero è presente. Da verificare la consegna reale di `MY_PACKAGE_REPLACED` e il ritorno della pillola senza aprire l’app. |
| Arresto forzato | Android mantiene il pacchetto fermo fino a un’interazione dell’utente. Alla prima apertura ordinaria il nuovo codice dovrebbe recuperare il consenso esistente. |
| Riavvio e processo ucciso | Sono presenti ricevitore di avvio e ripristino `START_STICKY`. Rimane da provare il ritorno con profilo Bluetooth inizialmente indisponibile. |
| Bluetooth spento e riacceso | Il codice distingue l’abbinamento sconosciuto dalla rimozione confermata. Serve verificare la sequenza effettiva degli eventi Samsung e il ritorno del profilo. |
| Passaggio al Mac e ritorno rapido | Da verificare la consegna di `CONNECTING` e `DISCONNECTED` quando le letture del profilo risultano sempre connesse. |
| Scrittura fallita | La possibilità di una pubblicazione obsoleta esiste nel codice. La sua durata visibile richiede osservazione reale o una prova Compose deterministica. |

### Regole Android 12–16

Il progetto usa `targetSdk 35`. Nel `manifest:16–29, 92–115` sono presenti i permessi e il tipo `connectedDevice` richiesti. Il servizio usa lo stesso tipo nella promozione.

- `BOOT_COMPLETED` e `MY_PACKAGE_REPLACED` rientrano nelle [eccezioni Android per l’avvio in background](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start). `connectedDevice` resta ammesso fra i tipi avviabili al boot su Android 15. Il permesso Bluetooth concesso soddisfa il [prerequisito del tipo](https://developer.android.com/develop/background-work/services/fgs/service-types#connected-device).
- A2DP è fra le [eccezioni ai limiti sui broadcast impliciti](https://developer.android.com/develop/background-work/background-tasks/broadcasts/broadcast-exceptions). L’implementazione [AOSP di A2DP](https://android.googlesource.com/platform/packages/modules/Bluetooth/%2B/c55eb6ca1009267198d679835ecbcbdcc4d11621/android/app/src/com/android/bluetooth/a2dp/A2dpStateMachine.java#749) usa un’autorizzazione temporanea per il servizio. Una riconnessione trattenuta a lungo potrebbe superarne la durata.
- Android distingue il ripristino di un [servizio sticky](https://developer.android.com/reference/android/app/Service#START_STICKY) dal nuovo avvio in background.
- Dopo [Arresto forzato](https://developer.android.com/about/versions/15/behavior-changes-all#package-stopped-state), la verifica corretta è il recupero alla prima interazione consentita dal sistema.

Non ho trovato un errore nelle dichiarazioni del manifest relativo ai tipi di servizio. Resta NV la concessione effettiva sul firmware Samsung.

## 3. Prove intermittenti e ritocchi

**Risposta secca: sì, `0d972305` corregge una gara vera. No, non dimostra che tutte le prove intermittenti avessero quella causa.**

Il vecchio codice trattava come fallimento la lettura ancora in uscita dopo `close()`. Il nuovo `AirPodsTransportOwnership.kt:28–34, 64–91` notifica il rilascio dopo l’ultima operazione. La registrazione tramite `CompletableFuture` copre anche il completamento avvenuto fra controllo e registrazione.

Le nuove prove con barriera sono pertinenti. Restano questi limiti.

| Prova | Giudizio |
|---|---|
| `S25DiscoveryTest`, righe 185–214 | Buona riproduzione del problema. Controlla la riammissione della coppia preferita, senza verificare il completamento del secondo collegamento. Il contatore `readsReturned` viene incrementato prima dell’effettiva uscita dall’operazione protetta. |
| `fb2b4515` | Attesa Compose ragionevole. Conserva il limite di tempo e consente al thread dell’interfaccia di completare la decisione. |
| `126afed7` | Rafforza il controllo dello stato finale, ma elimina l’osservazione della fase intermedia. Manca una prova sul ritiro immediato del valore fallito. |
| `S25PlayerTest.kt:74–92` | **Caso precedente indebolito.** Ora aggiunge l’identificativo del secondo brano. Non verifica più la conservazione del collegamento condiviso per la sorgente priva di identificativo. |
| `AirPodsAutomaticReconnectTest` | Le simulazioni degli eventi sono utili, ma il metodo `system()` consegna direttamente al ricevitore e può superare uno stato del componente che impedirebbe la consegna reale. |

Le corse finali riportate dall’autore sono **3.630/3.630 con Soloist e 3.187/3.187 senza Soloist**. Sono evidenze documentali del rapporto, senza riesecuzione personale.

### Registri

Nei nuovi messaggi del controller ho trovato soltanto cause e ingressi enumerati. Anche `AirPodsDiagnostics.kt:7–36` conserva eventi tipizzati. Nessuna esposizione di nomi, indirizzi o contenuti dei pacchetti individuata nel delta.

Come ritocco, estenderei la prova dei registri con un elenco chiuso dei formati consentiti. Attualmente verifica soprattutto l’assenza dell’indirizzo simulato.

## 4. Stato dei rilievi precedenti

| Rilievo | Stato | Motivo |
|---|---|---|
| Opus 10 · avviso indiscriminato | **Chiuso** | Richiede abbinamento compatibile e leggibile. |
| Astra 11 · doppia consegna | **A metà** | Coperto il doppio `CONNECTED`, resta la scoperta anticipata da un altro ingresso. |
| Astra 12 · permesso notifiche | **Chiuso** | L’evento valido viene conservato anche durante la chiusura del servizio. |
| Astra 13 · artisti omonimi | **A metà** | Il vecchio collegamento viene escluso nel caso segnalato. Restano i crediti parziali e i collaboratori condivisi. |
| S25 · immagini e anelli | **Chiuso** | Conferma fisica del giro 4, geometria invariata. |
| S25 · avviso, Annulla e ordine del permesso | **Chiuso** | Conferma precedente e percorso manuale ancora disponibile. |
| S25 · Arrestato dopo aggiornamento | **A metà** | Recupero implementato, migrazione ambigua e prova fisica mancante. |
| S25 · Arrestato dopo Consenti | **A metà** | Percorso interno corretto sulla carta, ripristino esterno incompleto. |
| Riconnessione intermittente | **A metà** | Gara del lettore corretta, restano le finestre del servizio. |

## 5. Prossima prova sull’S25, in ordine di utilità

1. **Aggiornamento dalla build del giro 4 già bloccata.** Conservare i dati, lasciare le cuffie collegate, aggiornare sul posto e controllare prima dell’apertura dell’app, poi dopo l’apertura. Verificare rumore, batteria e pillola.
2. **Stop autentico.** Fermare volontariamente i controlli, chiudere l’app, aggiornare, riavviare e togliere/ridare il permesso. Verificare che restino fermi. Ripetere con Disabilita e Dimentica.
3. **Permesso Bluetooth.** Provare separatamente Continua → Consenti e ripristino dalle Impostazioni con processo assente, seguito da una nuova connessione delle cuffie.
4. **Riconnessioni rapide a schermo spento.** Ripetere apertura e chiusura della custodia, includendo il passaggio al Mac e il ritorno. Controllare anche che lo Stop della notifica continui a funzionare.
5. **Arresto forzato, normale morte del processo e riavvio del telefono.** Tenere distinti i tre casi e verificare la prima occasione legittima di ripartenza.
6. **Deux coppie verificate.** Collegare B mentre A è attiva, poi trasferire A a un altro dispositivo e lasciare B collegata.
7. **Diagnostica.** Avviare la verifica, uscire dalla pagina, quindi ripeterla aspettando la fine dei trenta secondi.

## Verdetti conclusivi

**Pronto per una prova sul telefono — sì.** Il recupero ordinario del consenso e il rilascio differito del trasporto meritano una verifica fisica immediata. La prova può chiarire anche la causa storica del blocco dell’S25.

**Pronto da unire — da non unire.** Prima dell’integrazione definitiva risolverei almeno la migrazione dello Stop ambiguo, la perdita del ricevitore dopo revoca e le finestre di proprietà del servizio. Sono direttamente collegate alla regola di Alessio e possono produrre entrambi gli esiti indesiderati, cuffie ferme senza richiesta oppure controlli riattivati contro una scelta precedente.
