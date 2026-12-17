# Revisione GPT-6.3 Astra (xhigh, al posto di Neon) · Soloist giro 6 (16/12, 20:17)

Revisore indipendente in sola lettura, agente nuovo che non ha scritto il codice. Commit `86fc48af`. Testo riportato dall'orchestratore.

**Verdetto: da non unire.** Il giro 6 corregge diversi difetti importanti del giro 5. Ho trovato però ancora percorsi che possono lasciare il player muto, perdere aggiunte manuali e riprodurre residui della selezione precedente.

**Sì a una prova circoscritta sull’S25**, soprattutto per stabilire il comportamento reale di `set_queue`. Eviterei per ora di usarlo come player quotidiano.

Ho esaminato il delta dei quattro commit da `f4a4e791` a `86fc48af`, il delta complessivo dei 28 file da `5c8310ab`, le due revisioni precedenti e i registri del telefono del 16 dicembre.

La revisione è interamente statica. Non ho modificato file, eseguito build, prove automatiche, binari o comandi sul dispositivo. I risultati della VM sono quelli dichiarati dall’autore.

I numeri di riga si riferiscono a **`86fc48af`**. I collegamenti indicano i percorsi nel progetto condiviso, attualmente su un altro ramo.

## 1. Problemi veri, dal più grave

### 1. Alta · Il primo PCM può appartenere al brano precedente

`SoloistPlayer.kt` 322–337, 393–409, 412–421, 531–535 · `SoloistAudio.kt` 93–94, 295–300 · `SoloistLink.kt` 468–485, 509–525

**Scenario:** A sta suonando regolarmente su Soloist. Si sceglie B.

1. Il worker registra il contatore delle scritture audio prima di inviare il Play di B.
2. Durante la lettura Connect e l’invio, A continua a produrre PCM.
3. Soloist dichiara B in `playing`, ma B non produce audio.
4. Alla verifica successiva il contatore risulta aumentato. `watchStart()` considera concluso l’avvio e cancella `selection`.

Se la coda è confermata, non rimane alcun controllo che recuperi B. Il pulsante può indicare Pausa mentre non si sente niente.

Il problema interessa anche il passaggio iniziale, perché il controllo della dissolvenza osserva lo stesso contatore globale.

**Sicurezza alta sul codice.** Occorre un falso avvio di B, mentre la sovrapposizione con gli ultimi campioni di A è ordinaria. Il difetto di fondo era già presente, il nuovo controllo per selezione resta incompleto.

**Correzione:** associare la conferma audio alla nuova selezione. Acquisire una nuova soglia dopo la conferma del brano e richiedere avanzamento audio successivo, possibilmente correlato anche al cambio di flusso. Provare esplicitamente PCM di A dopo l’invio di B, seguito da B dichiarato in riproduzione senza PCM.

### 2. Alta · Il Mix può ancora saltare nella vecchia ricerca

`SoloistPlayer.kt` 447–468, 541–549, 587–597, 1082–1088 · `SoloistQueuePlan.kt` 175–195, 229–233

Ho trovato tre percorsi distinti.

**Fotografia Connect indisponibile.** La ricerca lascia B e C nella coda. Parte il Mix D-E-F, ma la fotografia Connect non diventa disponibile. Trascorsi 20 secondi, `sentAt == null` e `managed == false`. Il codice azzera `plan`. A quel punto Avanti torna a usare `skip_next`, anche se nessuno ha verificato la rimozione di B e C.

**Avanzamento prima della prima lettura.** `residues` nasce vuoto e viene popolato dalla prima `inspect()`. Se il dispositivo avanza spontaneamente prima di quella lettura, manca ancora l’informazione necessaria per respingere il residuo.

**Residuo presente anche nel Mix.** Con ricerca A-B-C e Mix D-E-B-F, durante la pulizia Soloist passa da D alla vecchia B. Il filtro richiede che B sia assente da tutta la nuova lista. La accetta quindi come terzo elemento del Mix e salta E.

**Sicurezza alta.** Il primo caso richiede un problema di sincronizzazione Connect. Gli altri due richiedono un avanzamento durante la pulizia. Il difetto del giro 5 è corretto solo in parte.

**Correzione:** mantenere esplicito l’obbligo di pulizia finché esiste una coda precedente potenzialmente contaminata. Alla scadenza passare a librespot. Verificare l’occorrenza e la destinazione prevista anche quando l’URI figura nella nuova playlist.

### 3. Alta · Il recupero di un residuo può consegnare a librespot il brano giusto in pausa

`SoloistPlayer.kt` 376–385, 541–549, 600–608 · `SoloistQueue.kt` 97, 289–305 · `PlaybackService.kt` 1840–1858

Questo è un difetto nuovo e distinto dal precedente.

**Scenario:** D del Mix ha già prodotto PCM. La pulizia è ancora in corso e Soloist avvia un residuo riconosciuto della ricerca.

Il codice blocca l’audio e chiama `queue.stageNext()`. Questa funzione passa per `restage()`, che imposta lo stato a `paused`. Solo dopo viene calcolata l’intenzione da trasferire tramite `handBack()`.

Dopo il primo PCM, il vecchio `Start` non fornisce più l’intenzione. `lastTransport` è normalmente già nullo. Di conseguenza `playbackRequested` risulta falso.

Il recupero seleziona correttamente E a zero secondi, ma può lasciarlo in pausa.

La prova `SoloistLostListPlayerTest.kt` 958–973 controlla il fallimento, il brano e la posizione. Non verifica `playbackRequested` e non produce il PCM che rende visibile il problema.

**Sicurezza alta.** La coincidenza richiesta è un avanzamento durante la pulizia dopo che il Mix ha iniziato a suonare.

**Correzione:** congelare l’intenzione prima di `stageNext()` e passarla esplicitamente al recupero. Verificare anche il `Load` finale con `play=true`.

### 4. Alta · Una vera aggiunta del PC può essere scambiata per la risposta a `set_queue`

`SoloistQueuePlan.kt` 68–110, 175–204, 229–253 · `FixtureSoloist.kt` 102–145

La nuova gestione degli UID riscritti elimina la moltiplicazione sistematica del giro 5. Introduce però un’ambiguità riproducibile anche con le regole del simulatore.

**Scenario:**

1. La lista è A-B. Fluidify invia una sostituzione con la sola continuazione automatica B.
2. La sostituzione è ritardata.
3. Il PC aggiunge intenzionalmente una copia manuale di B.
4. Il dispositivo pubblica quella B e, controllando la revisione, scarta la sostituzione precedente.
5. `observe()` trova la sequenza di URI attesa e registra l’UID della B manuale come proprietario di Fluidify.

Dovrebbero esserci due B. Ne resta una, che può inoltre essere eliminata alla selezione successiva.

Qui il client ha effettivamente osservato la modifica del PC. Il limite dichiarato dall’autore sulle modifiche mai pubblicate non basta a spiegare questo caso.

**Sicurezza alta sulla sequenza.** Richiede una coincidenza abbastanza rara, ma accodare proprio il prossimo brano è un gesto legittimo. Difetto nuovo.

**Correzione:** trattare come ambigua la conferma ottenuta esclusivamente dalla corrispondenza degli URI quando un’aggiunta concorrente può produrre lo stesso risultato. Conservare la provenienza incerta e ripiegare senza cancellare quella riga.

### 5. Medio-alta · Rimozione e riordino delle manuali possono essere annullati

`SoloistPlayer.kt` 433–443, 1131–1154 · `SoloistQueue.kt` 408–470 · `SoloistQueuePlan.kt` 231–251

Due casi di uso normale.

- **Rimozione durante il caricamento.** X è già accodata sul dispositivo. Si cambia lista e, prima della conferma del nuovo Play, si elimina X. `edited()` non applica la rimozione mentre `starting != null`. Alla conferma, il nuovo piano non riceve più `removed`. La fotografia contenente X la rimette nella lista.
- **Riordino.** Con A-X-Y-B, dove X e Y sono manuali, si sposta Y davanti a X. Nella lista interna il piano parte dall’ordine remoto X-Y. La sottrazione delle copie considera le quantità, senza rispettare il nuovo ordine locale. `mergeManual()` può quindi ripristinare X-Y senza inviare alcuna modifica.

Il trascinamento è effettivamente disponibile attraverso `DisplayedPlaybackQueue.kt` 76–85.

**Sicurezza alta.** Difetto della nuova riconciliazione del giro 6.

**Correzione:** mantenere le modifiche locali pendenti per occorrenza fino alla loro conferma, incluse rimozioni e spostamenti. Una fotografia precedente non deve annullarle.

### 6. Medio-alta · La marcatura manuale non sopravvive a tutti i riavvii

`PlaybackService.kt` 2582–2585, 2672–2677 · `LibrespotPlayer.kt` 209–214, 448–450, 2008–2019 · `MediaBrowseTree.kt` 491–504, 540–564

La nuova proprietà `manualIndices` è compatibile con i vecchi salvataggi, ma il ciclo di persistenza è incompleto.

**Scenario:** Soloist restituisce A-X-B a librespot, con X manuale. Si riavvia l’app mentre Soloist non è disponibile.

Il ripristino iniziale legge correttamente X. Il nuovo `LibrespotPlayer`, però, ha `returnedSoloistDevice == null`. Al salvataggio successivo `savePlayback()` scrive `manualIndices = emptySet()`.

Anche la ripresa tramite Media3 ricostruisce gli elementi salvati senza riportare `EXTRA_PLAY_NEXT`.

Dopo un ulteriore ripristino, X è indistinguibile da una normale voce della lista. Una nuova scelta può eliminarla oppure farla entrare nella continuazione automatica.

**Sicurezza alta.** Lacuna della nuova persistenza. Non richiede una gara fra thread.

**Correzione:** salvare sempre la provenienza disponibile in `PlayQueue.Track.queued`, indipendentemente dal player precedente. Ripristinarla anche in `savedItem()`, tenendo conto della permutazione shuffle.

### 7. Medio-alta · Un comando ritirato può ancora vincere se coincide con il prossimo brano

`SoloistPlayer.kt` 94–113, 551–559, 565–578, 1158–1165

**Scenario:** si richiede B, poi si torna rapidamente ad A nella lista A-B-C. A viene confermata e suona. Il vecchio Play di B si materializza in ritardo.

Il registro riconosce B come comando ritirato, ma il filtro la lascia passare perché coincide con `appIndex + 1`. Il player la adotta come avanzamento naturale.

C’è inoltre una seconda finestra. Per una playlist, qualunque URI della pagina è accettabile già da quando `issued` diventa vero, prima della lettura preliminare e dell’effettivo invio. Un riscontro tardivo del vecchio brano della stessa playlist può confermare prematuramente il tentativo e far saltare l’invio alla riga 356.

**Sicurezza alta sulle condizioni, frequenza da misurare.** Il giro 6 chiude diversi casi del giro 5, lasciando queste eccezioni.

**Correzione:** distinguere l’avanzamento naturale tramite cronologia, posizione e occorrenza. Separare lo stato di preparazione da quello di comando effettivamente inviato.

### 8. Media · Un problema locale della coda disabilita tutte le liste interne per il processo

`SoloistPlayer.kt` 315–319, 457–494 · `SoloistEngine.kt` 179–186 · `SoloistQueuePlan.kt` 247–259

**Scenario ordinario:** playlist lunga, fotografia con 80 voci future, aggiunta manuale dal telefono.

La sostituzione è correttamente giudicata rischiosa. `TRUNCATED` passa però dalla stessa funzione che gestisce un rifiuto del protocollo. Interrompe l’ascolto su Soloist e imposta `unsupportedGeneration`.

Da quel momento anche una semplice ricerca di tre brani viene rifiutata per tutto il processo.

Lo stesso accade per un conflitto concorrente, una lettura fallita o una fotografia temporaneamente indisponibile. Inoltre `sentAt` usa il secondo in cui è stato accodato il lavoro. Una chiamata Connect lenta può consumare quasi tutta la finestra di verifica prima della risposta.

**Sicurezza alta.** Nuovo effetto collaterale del giro 6.

**Correzione:** distinguere incompatibilità del protocollo, fotografia incompleta ed errore transitorio. Limitare gli ultimi due alla selezione corrente. Calcolare la scadenza dal completamento dell’invio.

### 9. Media · Il trasferimento «Su questo telefono» conserva percorsi fuori dalle nuove protezioni

`PlaybackService.kt` 944–973 · `RemoteConnect.kt` 595–629, 656–657 · `SoloistMessages.kt` 190–200

Il servizio verifica l’intenzione prima di `transferTo()`, ma usa l’overload che crea una validità sempre vera. I tentativi successivi, compreso quello dopo 1,5 secondi, possono quindi proseguire dopo un nuovo comando.

Se il trasferimento fallisce, il servizio chiama direttamente `sender.play()`. Con una coda priva di contesto reale, `connectPlay()` riduce la pagina al singolo brano. Su questo percorso manca il `SoloistPlayer` che normalmente ricostruisce la continuazione. La conferma finale controlla il dispositivo attivo e il player installato, senza verificare il PCM del brano richiesto.

**Sicurezza alta sul percorso.** Richiede un trasferimento fallito o lento. Problema preesistente, corretto solo parzialmente.

**Correzione:** passare `valid` anche ai tentativi interni e affidare l’eventuale Play sostitutivo alla stessa macchina di avvio e recupero delle selezioni ordinarie.

### 10. Media · Ripeti tutto è corretto nel nuovo Load, ma restano due percorsi con A-A-B

`engine.rs` 2866–2870, 3540–3549 · `spirc.rs` 1052–1080, 1953–2002, 2141–2145 · `state/handle.rs` 25–37

Il nuovo caricamento applica correttamente Ripeti tutto prima del riempimento, conservando l’indice della seconda A. La prova Rust controlla proprio questo.

Rimangono due percorsi precedenti:

- Alla riadozione dopo una riconnessione, `prepare_adoption()` cerca la prima occorrenza dell’URI. `handle_adopt()` applica inoltre la ripetizione dopo il riempimento.
- Attivando Ripeti tutto durante la seconda A, `handle_set_repeat_context()` continua a cercare il brano per URI, trovando la prima A.

In entrambi i casi può seguire ancora A anziché B.

**Sicurezza alta.** Preesistente. Interessa anche chi usa esclusivamente librespot, compreso Wear.

**Correzione:** conservare l’indice effettivo anche nell’adozione e nelle modifiche delle opzioni. Estendere la prova Rust a questi due ingressi.

### 11. Media-bassa · Il registro delle impronte può ricomparire dopo «Dimentica»

`SoloistEngine.kt` 188–196, 1580–1595 · `SoloistQueuePlan.kt` 121–136, 209–213

Un worker può essere dentro una sostituzione Connect mentre viene cancellato l’abbinamento. `clearSession()` elimina i file e dimentica il riferimento al registro. Il worker precedente conserva però il proprio oggetto.

Se l’invio termina con un errore, `book.rejected()` esegue nuovamente `save()` senza controllare se quella sessione sia ancora valida. Il file può essere ricreato con le impronte precedenti.

**Sicurezza alta sulla gara, probabilità bassa.** Nuovo.

**Correzione:** invalidare il registro durante la cancellazione e verificare la generazione anche al momento della scrittura finale.

## 2. Confronto con il Soloist reale

Ho ritrovato nei registri del 16 dicembre questi riscontri, senza riportare contenuti identificativi.

| Evidenza del giro 4 | Valutazione del giro 6 |
|---|---|
| Alle 16:00:08 e 16:04:53, `idle` senza brano seguito da `track_changed`, `buffering`, `playing` | Il filtro iniziale ora copre anche il Mix. Correzione convincente. |
| Riproduzione con `is_active=false` | La nuova ripresa permette questa condizione con verifica della proprietà. |
| Finestre brevi, seguite da 79–80 elementi futuri | La prudenza sulle finestre piene è corretta. Rimane da verificare la dimensione effettiva della fotografia Connect. |
| S2 OFF, `idle` a 144.652 ms | Il recupero ordinario conserva la posizione richiesta. |
| Coda utente persistente fra selezioni e riavvio | Le vecchie righe del giro 4 restano indistinguibili dalle manuali. |

Nei registri esaminati ho trovato il vecchio `add_to_queue`. Non costituiscono una prova dell’accettazione di `set_queue`.

### Cosa vedrà e sentirà l’utente

| Risposta del Soloist reale | Comportamento previsto dal codice |
|---|---|
| Accetta e conserva gli UID | Primo brano su Soloist, una sostituzione, continuazione confermata. È il caso migliore. |
| Accetta e riscrive gli UID | La sequenza degli URI può confermare la coda e far apprendere le impronte. Rimane l’ambiguità del problema 4. |
| Accetta il comando ma lo ignora | Il brano può iniziare regolarmente. Dopo circa cinque secondi senza conferma, rientro a librespot e disabilitazione delle liste interne per il processo. Possibile interruzione percepibile. |
| Rifiuta | Rientro a librespot appena il worker riceve l’errore. Stessa disabilitazione. |
| Fotografia indisponibile | Lista interna restituita dopo 20 secondi. Su un contesto reale può invece cessare la protezione dai residui. |

Il codice nativo `remote.rs` 490–521 conferma che il successo HTTP indica accettazione per la consegna. L’applicazione effettiva viene verificata separatamente.

## 3. Dubbi da provare sul telefono

### Proprietà Connect durante `KEEP_SOUNDING`

`engine.rs` 1685–1695, 3099–3115 · `spirc.rs` 1453–1464 · `PlaybackService.kt` 1046–1052 · `LibrespotPlayer.kt` 223–243

Quando il decoder locale sta ancora suonando, `elsewhere_device()` restituisce immediatamente nessun dispositivo esterno. Durante il passaggio, `KEEP_SOUNDING` può mantenere quel decoder in funzione anche se Connect ha già cambiato proprietario.

Se il PC prende la musica proprio durante il passaggio e Soloist fallisce, le verifiche di proprietà potrebbero leggere ancora il telefono come proprietario e autorizzare il recupero locale.

Non ho trovato un invio diretto di `set_queue` al PC. Il rischio residuo è riprendersi indebitamente la riproduzione tramite un’attivazione locale. La durata della finestra va misurata.

### Riutilizzo degli UID dopo un riavvio

Il ricevitore librespot incluso nel progetto azzera il contatore della coda in `state.rs` 218–220 e assegna nuovi UID numerici sia alle sostituzioni sia alle aggiunte manuali in `tracks.rs` 235–248, 414–416.

Se Soloist fa altrettanto, una nuova aggiunta manuale dello stesso brano può riutilizzare una coppia UID-URI precedente. L’impronta persistente la classificherebbe come automatica. Il simulatore usa invece un contatore crescente per tutta la vita dell’oggetto.

### Stop ed eventi tardivi

`SoloistPlayer.kt` 675–690, 1176–1186 · `SoloistLink.kt` 559–576

Uno Stop diretto blocca il PCM e abbandona il focus. La pausa di pulizia esce subito se Soloist è ancora in primo piano. Un successivo stato `playing` può riaprire l’uscita attraverso `followFocus()`.

È un comportamento preesistente. Proverei Stop da un controller Media3 mantenendo il servizio vivo, seguito da un aggiornamento dello stato e da una riconnessione.

### Ripresa di una coda trasferita senza risposta

`SoloistPlayer.kt` 856–863, 910–925

Ricevendo un `idle`, il nuovo codice ricostruisce la finestra trasferita e la posizione. Se invece non arriva alcuno stato, dopo sei secondi il recupero richiede `queue.handover()`, che può essere nullo per una coda proveniente dal PC. In quel caso il tentativo termina con una pausa locale.

Proverei entrambe le condizioni separatamente.

## 4. Thread, durata e dati salvati

- **Monitor del motore.** La correzione di Astra 9 è valida. La pausa di pulizia passa su IO e ricontrolla processo, dispositivo, player e proprietà. Anche il mutex del cluster viene liberato prima della serializzazione in `remote.rs` 300–310.
- **Durata.** La scadenza del Play parte quando il worker riceve il comando. Un comando Connect precedente può occupare il worker fino a 30 secondi. Una playlist lenta può quindi attendere sensibilmente più di 30 secondi dal gesto.
- **Coroutine.** Non ho trovato una perdita permanente dimostrata nel percorso ordinario. La sorveglianza iniziale azzera però continuamente il proprio tempo mentre `awaitingPlayback` è vero. Dipende quindi dalla conclusione del tentativo individuale. Verificherei la perdita e il ripristino rapido del socket prima dell’invio.
- **Focus e flag.** Il rilascio del focus sulla ripresa ancora muta e l’ordine di spegnimento dei flag sono migliorati. Rimangono da misurare la dissolvenza interrotta e il passaggio con PC concorrente.
- **Impronte.** Non vedo crescita illimitata dentro il singolo registro. `owned` viene sostituito, le proposte sono limitate dalla finestra e il file viene riscritto. Non esiste una scadenza autonoma dei file per i vecchi dispositivi. La pulizia complessiva avviene dimenticando l’abbinamento o cambiando account, con la gara del problema 11.
- **Aggiornamento dal giro 4.** `PlaybackStore.kt` 33–34, 63–81 legge i vecchi salvataggi grazie al valore predefinito vuoto. La compatibilità del formato è corretta. Una vecchia coda già contaminata resta contaminata e non è possibile dedurne automaticamente la provenienza.

## 5. Rust, variante senza Soloist e Wear

La modifica principale al caricamento Rust è corretta. Le opzioni viaggiano nella richiesta locale e vengono applicate sotto il permesso del caricamento. La ricerca dell’indice e il riempimento avvengono nell’ordine giusto. La seconda ricostruzione fallibile della coda per Ripeti tutto è stata eliminata.

Anche il percorso di logging è migliorato. `lib.rs` 43–49 abilita il logger Android solo con `debug_assertions`. `core/build.gradle.kts` 125–126 compila il core con `--release`, quindi nei pacchetti Android ordinari il logger nativo risulta disattivato anche per l’APK debug. I campioni R1 Kotlin restano protetti da `BuildConfig.DEBUG`.

Questo riduce anche la diagnostica nativa durante le prove. Conviene tenerne conto quando si interpreta il logcat.

Non ho individuato una regressione generale della variante senza Soloist o dei telefoni non arm64. Il controllo di supporto rimane in `SoloistRuntime.kt` 65–68 e `SoloistEngine.kt` 633. Wear condivide il nuovo comportamento Rust e il limite delle occorrenze duplicate descritto al punto 10.

## 6. Qualità delle prove

Le prove sono migliorate sensibilmente. In particolare considero utili la simulazione dell’`idle` iniziale, le riscritture degli UID, il rifiuto e l’applicazione ritardata delle sostituzioni e la verifica Rust sulla seconda A.

Le 16 sequenze casuali di `SoloistLostListPlayerTest.kt` 671–807 hanno un modello separato dell’ordine atteso, ma presentano limiti importanti.

1. Generano brani nuovi con identificativi progressivi. Non esplorano le collisioni fra manuali e automatiche dello stesso URI.
2. Dopo ogni gesto inseriscono una scrittura PCM riuscita. Non esplorano il falso avvio con gli ultimi campioni della selezione precedente.
3. Scaricano le modifiche ritardate prima del gesto casuale seguente. La maggior parte delle gare fra due gesti consecutivi resta fuori.
4. Non generano spostamenti delle righe, rimozioni di manuali durante un nuovo Play, né passaggi prolungati senza fotografia.
5. L’Indietro casuale è consentito soltanto quando il brano corrente appartiene alla lista ordinaria. Non copre Indietro mentre sta ancora suonando una manuale consumata.
6. Il controllo delle destinazioni riguarda le sostituzioni della coda. Non dimostra la destinazione di tutti i comandi, dei trasferimenti o delle attivazioni native.

La prova di persistenza `PlaybackServiceReviewTest.kt` 982–1001 controlla la presenza del brano nel salvataggio e la marcatura in memoria. Manca una seconda istanza del servizio che rilegga e salvi nuovamente gli indici.

I cinque controlli di `test_soloist_contracts.py` sono utili contro regressioni testuali note. Non misurano il blocco del thread principale, la reale durata dei lock o il contenuto del logcat release.

### Ritocchi

- Spostare fuori dal thread principale le scritture diagnostiche sincrone `queueResult()` nelle build di prova.
- Distinguere nei registri il tempo trascorso in attesa del worker dal tempo di consegna e conferma.
- Rendere esplicita la differenza fra sostituzione rifiutata, esito di trasporto incerto e fotografia incompleta.
- Aggiungere alle prove di recupero un’asserzione sull’intenzione finale e sul primo audio di librespot, oltre a indice e posizione.

## 7. Stato delle revisioni del giro 5

| Punto | Esito | Riscontro |
|---|---|---|
| Opus 1 · Idle e residui nel Mix | **A metà** | Idle corretto, pulizia ancora aggirabile |
| Opus 2 · Aggiunta su album | **A metà** | FIFO ordinaria corretta, modifiche concorrenti incomplete |
| Opus 3 · UID riscritti | **A metà** | Eliminata la moltiplicazione sistematica, conferme ambigue |
| Opus 4 · Manuali PC e finestra | **A metà** | Priorità e limite corretti, resta la collisione fra occorrenze |
| Opus 5 · Playlist senza avvio | **A metà** | Scadenza presente, PCM precedente accettabile |
| Opus 6 · Morte di Soloist | **Chiuso** | Identità locale conservata nel rientro verificato |
| Opus 7 · Esclusione dopo salto | **Chiuso** | Rifiuto legato alla selezione, resta il diverso interruttore globale sulla coda |
| Opus 8 · Modifica annulla scadenza | **Chiuso** | Generazione separata dalle modifiche future |
| Astra 1 · Provenienza manuali | **A metà** | Rimozione, riordino e persistenza incompleti |
| Astra 2 · Fotografia troncata | **Chiuso** | Impedita la sostituzione distruttiva nel caso segnalato |
| Astra 3 · Residui con Avanti | **A metà** | Protezione presente durante il piano, insufficiente alla scadenza |
| Astra 4 · Conclusione di ogni Play | **A metà** | Scadenze migliorate, conferma audio non correlata |
| Astra 5 · Vecchio Soloist scambiato per PC | **Chiuso** | Corretto il caso originario, rimane da provare la concorrenza reale |
| Astra 6 · Play alla proiezione parcheggiata | **Chiuso** | Ritiro della proiezione e intenzione locale esplicita |
| Astra 7 · Play diretto tardivo | **A metà** | Registro con scadenza, eccezione sul prossimo URI |
| Astra 8 · Ripeti tutto con A-A-B | **A metà** | Load corretto, adozione e cambio modalità ancora per URI |
| Astra 9 · Monitor sul thread principale | **Chiuso** | Pulizia trasferita su IO |
| Astra 10 · Registri release | **Chiuso nel codice** | Emissioni segnalate corrette, logcat release da verificare |

## 8. Controlli sull’S25, in ordine di utilità

1. **Contratto di `set_queue`.** Partire da una coda di prova pulita e tre brani. Controllare un solo invio, conferma, eventuale riscrittura UID, ordine visibile dal PC e avanzamento naturale. Lasciare suonare oltre 30 secondi.
2. **Ricerca → Mix.** Ripetere 5 di 8 → Avanti → 2 → Mix → Avanti immediato. Ripetere aspettando oltre 20 secondi e includendo nel Mix un vecchio residuo in posizione diversa dalla seconda.
3. **Manuali.** Aggiungere X dal telefono, Y dall’orologio e Z dal PC. Riordinarle, eliminarne una durante il caricamento e cambiare lista. Ripetere con una copia manuale dello stesso URI della continuazione automatica.
4. **Rientro udibile.** Forzare S2 OFF e un fallimento della coda. Controllare posizione zero, posizione diversa da zero, audio effettivo, pulsante e secondo brano.
5. **Cambio durante l’ascolto.** Da A già udibile scegliere una playlist lenta, quindi Pausa, Play e salti rapidi. Cercare una conferma audio attribuita al brano sbagliato.
6. **PC concorrente.** Far prendere la musica al PC mentre librespot mantiene il suono durante il tentativo, durante la pulizia e durante il recupero. Verificare che resti sul PC.
7. **Persistenza.** Salvare una manuale, riavviare con Soloist indisponibile, salvare nuovamente, riavviare e scegliere un’altra lista. Ripetere dalla ripresa Media3.
8. **Finestra piena.** Playlist con oltre 80 voci future, aggiunta manuale e seconda ricerca breve nello stesso processo. Verificare se Soloist rimane escluso.
9. **Chiamata e Stop.** Ripresa con `is_active=false`, morte del processo, trasferimento dal PC, Stop e riconnessione.
10. **Rust e consumo.** Seconda A di A-A-B con Ripeti tutto già acceso, poi attivato durante l’ascolto e dopo riconnessione. Controllare infine traffico di preriscaldamento e logcat release.

## 9. Verdetti

**Pronto per una prova sul telefono? Sì, circoscritta.** Il primo controllo sul contratto di `set_queue` ha valore anche prima delle ulteriori correzioni. Userei una coda sacrificabile e controllerei contemporaneamente il PC. La prova può orientare direttamente il prossimo intervento.

**Pronto da unire? Da non unire.** Considero indispensabili la correlazione del PCM con la selezione, il mantenimento della pulizia del Mix fino a un esito sicuro, il recupero con intenzione di riproduzione preservata e la protezione delle vere aggiunte manuali.

Il giro 6 rappresenta un progresso concreto. I problemi residui riguardano ancora le regole centrali della riproduzione e della coda.

## Percorsi

- `soloist/src/main/java/dev/lelonio/square/playback/soloist/SoloistPlayer.kt`
- `soloist/src/main/java/dev/lelonio/square/playback/soloist/SoloistQueue.kt`
- `soloist/src/main/java/dev/lelonio/square/playback/soloist/SoloistQueuePlan.kt`
- `soloist/src/main/java/dev/lelonio/square/playback/soloist/SoloistAudio.kt`
- `soloist/src/main/java/dev/lelonio/square/playback/soloist/SoloistEngine.kt`
- `app/src/main/java/dev/lelonio/square/playback/SoloistLink.kt`
- `app/src/main/java/dev/lelonio/square/playback/PlaybackService.kt`
- `core/src/main/java/dev/lelonio/square/playback/LibrespotPlayer.kt`
- `core/src/main/java/dev/lelonio/square/data/RemoteConnect.kt`
- `soloist/src/main/java/dev/lelonio/square/playback/soloist/SoloistMessages.kt`
- `app/src/main/java/dev/lelonio/square/data/PlaybackStore.kt`
- `app/src/main/java/dev/lelonio/square/playback/MediaBrowseTree.kt`
- `app/src/main/java/dev/lelonio/square/playback/DisplayedPlaybackQueue.kt`
- `app/src/test/java/dev/lelonio/square/playback/SoloistLostListPlayerTest.kt`
- `app/src/test/java/dev/lelonio/square/playback/FixtureSoloist.kt`
- `app/src/test/java/dev/lelonio/square/playback/PlaybackServiceReviewTest.kt`
- `tests/test_soloist_contracts.py`
- `native/src/engine.rs`
- `native/vendor/librespot-connect/src/spirc.rs`
- `native/vendor/librespot-connect/src/state/handle.rs`
- `native/vendor/librespot-connect/src/state.rs`
- `native/vendor/librespot-connect/src/state/tracks.rs`
- `native/src/remote.rs`
- `native/src/lib.rs`
- `core/build.gradle.kts`
- `soloist/src/main/java/dev/lelonio/square/playback/soloist/SoloistRuntime.kt`
