# Revisione GPT-6.3 Astra (xhigh, al posto di Neon) · Soloist giro 5 (16/12, 18:26)

Revisore indipendente in sola lettura, agente nuovo che non ha scritto il codice. Commit `f4a4e791`. Testo riportato dall'orchestratore; i percorsi sono in fondo.

**Verdetto: da non unire.**

Ho esaminato i cinque commit da `5c8310ab` a `f4a4e791`, tutti i 22 file modificati e i percorsi di produzione collegati. Ho confrontato il codice con GIRO4-OPUS, GIRO4-ASTRA e gli esiti dell’S25 del 16 dicembre.

Il giro 5 corregge diversi difetti reali. Restano però percorsi che possono perdere la coda manuale, riprodurre un residuo della ricerca nel Daily Mix o lasciare il telefono senza musica dopo un mancato avvio.

La revisione è interamente statica. Non ho modificato file, eseguito build, prove, binari o comandi sul dispositivo. I risultati delle corse sulla VM sono quelli dichiarati dall’autore.

Tutti i numeri di riga seguenti si riferiscono a **`f4a4e791`**. I collegamenti indicano i percorsi nel progetto condiviso, attualmente su un altro ramo.

## 1. Riscontro sui guasti del telefono

| Guasto del giro 4 | Esito del giro 5 |
|---|---|
| Seconda scelta con residui della prima | **A metà.** La sostituzione è implementata, ma dipende dalla conservazione degli UID e dalla completezza della finestra Connect. |
| Residui della ricerca nel Daily Mix | **A metà.** La pulizia può arrivare troppo tardi o essere annullata definitivamente dal primo avanzamento. |
| Ripeti contesto ereditato | **Chiuso nel percorso Connect ordinario.** Le tre opzioni sono esplicite. Resta il percorso WebSocket di ripiego. |
| `another device has playback` | **A metà.** Il recupero ordinario ora richiede l’attivazione. Restano due casi di identificazione errata del proprietario. |
| S2 OFF riparte da 2:24 | **Chiuso nel caso ordinario.** La posizione richiesta viene congelata prima del ripristino. |
| Ripristino delle 101 voci sporche | **Chiuso nel caso ordinario.** I salvataggi periodici e il rientro privilegiano la lista locale. |

## 2. Problemi veri, in ordine di gravità

### 1. Alta · Una canzone accodata a mano dal telefono viene trattata come residuo di Fluidify

**Certezza alta.**

`MainActivity.kt:642–649` · `SoloistQueue.kt:358–372` · `SoloistPlayer.kt:965–975` · `SoloistQueuePlan.kt:23–30, 53–71`

Durante A-B-C Alessio accoda X dall’app. L’elemento porta `EXTRA_PLAY_NEXT`, ma `SoloistQueue.add()` lo inserisce nella lista e `edited()` ricostruisce tutta la parte successiva tramite `replaceTail()`.

Anche X riceve quindi un UID proprietario `fluidify-s2-`. Alla scelta successiva, compresa una playlist, il filtro elimina X insieme ai residui automatici.

La prova `SoloistLostListPlayerTest.kt:718–745` aggiunge invece la copia manuale direttamente al dispositivo simulato. Salta precisamente il percorso difettoso.

**Correzione proposta.** Conservare la provenienza di ogni occorrenza. Le aggiunte manuali devono restare distinguibili dalle righe generate per S2, anche dopo spostamenti, ricaricamenti e passaggi fra player.

### 2. Alta · Una finestra piena può far perdere una canzone accodata dal PC

**Certezza alta nel modello implementato. Comportamento del dispositivo reale da verificare.**

`SoloistPlayer.kt:335–340, 1108` · `SoloistQueuePlan.kt:51–71` · `FixtureSoloist.kt:89–115`

Esempio concreto:

1. Una lista interna ha 80 brani successivi. Nella coda esiste anche X, aggiunta dal PC.
2. Fluidify invia `80 brani + X`.
3. Il simulatore pubblica solo le prime 80 voci. La verifica considera la coda confermata.
4. Prima che avanzi la riproduzione, Alessio sceglie un altro brano. Il nuovo Play conserva le voci accodate.
5. La sostituzione successiva legge soltanto le 80 righe proprietarie. X è invisibile e viene cancellata.

Il problema emerge già dalle regole di `FixtureSoloist`. La prova della lista da 120 brani non contiene aggiunte manuali.

**Correzione proposta.** Riservare spazio alle righe manuali e impedire una sostituzione distruttiva quando la fotografia potrebbe essere troncata. Aggiungere una regressione con 80 righe, una manuale e una seconda selezione immediata.

### 3. Alta · Il Daily Mix può ancora riprodurre il residuo della ricerca

**Certezza alta.**

`SoloistPlayer.kt:319–329, 348–386, 451–455` · `SoloistQueue.kt:335–336`

La pulizia avviene dopo il Play del Mix. Se la prima sostituzione è ritardata oppure respinta, la vecchia coda resta davanti ai brani del Mix.

Premendo Avanti in quel momento, il contesto reale usa `skip_next`. Soloist può quindi avviare il residuo. Al cambio di brano il codice annulla `plan` e lo ricrea soltanto se `managed` è vero. Per il Mix è falso.

Anche la prima conferma della playlist accetta qualsiasi URI in riproduzione, senza verificare che appartenga al nuovo contesto. Un vecchio riscontro può avviare la pulizia sul brano precedente, poi annullata all’arrivo del Mix.

**Correzione proposta.** Conservare l’obbligo di pulizia attraverso i cambi di brano del nuovo contesto. Finché rimangono residui riconosciuti, Avanti deve selezionare la destinazione corretta oppure usare librespot.

### 4. Alta · Una modifica della coda può cancellare l’unico recupero disponibile

**Certezza alta.**

`SoloistPlayer.kt:260–284, 288–317, 965–975` · `SoloistLink.kt:465–485, 494–527` · `I05PlaybackOwnership.kt:17–51`

Soloist ha già suonato una canzone, quindi il controllo del primo PCM è terminato. Parte una nuova selezione interna, Soloist rimane `idle` e durante l’attesa Alessio rimuove un brano futuro o cambia una modalità.

Il comando aumenta `commandRevision`. Alla scadenza degli 8 secondi `returnInternalList()` azzera `starting`, trova la revisione diversa e termina. Nessun recupero, nessun nuovo tentativo, nessuna nuova scadenza.

La prova `SoloistLostListPlayerTest.kt:661–671` verifica esattamente questo stato e lo considera positivo perché `failures == 0`. Non verifica che il brano parta o che esista ancora una possibilità di recupero.

Anche il controllo di 30 secondi appartiene al primo ingresso di Soloist. Dopo `finish()` il listener viene rimosso. Una selezione successiva che dichiara `playing` senza produrre PCM può quindi restare muta.

**Correzione proposta.** Separare la revisione della selezione dalle modifiche che ne conservano il brano. Ogni Play deve avere una conclusione verificabile, con conferma audio o recupero della selezione ancora valida.

### 5. Alta · Dopo la morte di Soloist, librespot può scambiarlo per il PC

**Certezza alta.**

`SoloistEngine.kt:924–925` · `SoloistLink.kt:323–332, 390–393` · `PlaybackService.kt:1837–1858` · `LibrespotPlayer.kt:444–460`

Durante una chiamata Soloist termina. L’engine cancella `deviceId` e il servizio rimuove il dispositivo dal selettore. Connect può ancora indicare il vecchio Soloist come proprietario.

Al ritorno del focus, `handOverFromSoloist()` riceve `device = null`. Il proprietario letto da Connect è valorizzato e viene classificato come dispositivo estraneo. Il recupero termina con `leaveTheMusicElsewhere()`.

La prova `PlaybackServiceReviewTest.kt:416–436` usa `activeDevice` per una parte del controllo. La lettura passata a librespot usa invece `connectOwner`, che rimane nullo, come si vede alle righe 70–76 e 108.

**Correzione proposta.** Conservare l’ultimo identificativo verificato per tutta la vita del player e passarlo al recupero, vincolato all’account. Le due letture della prova devono rappresentare lo stesso proprietario.

### 6. Alta · Il ritorno a librespot può inviare Play al vecchio PC

**Certezza alta sul percorso, frequenza da misurare.**

`PlaybackService.kt:678–688, 1783–1786, 1850–1858` · `LibrespotPlayer.kt:444–460, 705–714, 1752–1775, 2201–2245`

Librespot sta mostrando la riproduzione del PC. Alessio sceglie una canzone sul telefono e il servizio parcheggia librespot per installare Soloist.

Durante il parcheggio le proiezioni Connect vengono applicate solo a `librespot`, che è nullo. La vecchia proiezione può sopravvivere.

Al rientro `restore()` prepara la coda senza cancellare `remote` o `standby`. `handOverFromSoloist()` chiama il normale `play()`, che può inoltrare `resume` al PC oppure riavviare il vecchio brano dell’account. Il caricamento locale può così restare in pausa.

**Correzione proposta.** Ritirare la vecchia proiezione dopo aver verificato il proprietario effettivo. Impostare esplicitamente l’intenzione locale durante il recupero, senza attraversare il comando destinato ai dispositivi remoti.

### 7. Alta · Un Play diretto scaduto può tornare in primo piano

**Certezza alta sulla gara.**

`PlaybackService.kt:1025–1045, 1172–1196, 1288–1297` · `SoloistPlayer.kt:398–402, 1075–1083` · `remote.rs:501–514` · `engine.rs:684`

L’invio Connect può durare fino a 30 secondi. Il Play interno scade dopo 8 secondi.

Se Soloist era già il player della sessione, il recupero passa direttamente da `returnFromFailedPlay()`. Le registrazioni in `retiredPlays` sono effettuate esclusivamente da `abortSoloistTrial()`.

Un’attivazione consegnata dopo il ritorno a librespot può quindi essere interpretata come trasferimento esterno. Il controllo di `rejectedSoloistCommand` arriva dopo il ramo che installa Soloist.

**Correzione proposta.** Registrare anche i Play diretti ritirati. La correlazione dell’attivazione deve precedere qualsiasi adozione esterna. Provare una consegna a 9, 12 e 25 secondi con Pausa e Avanti nel frattempo.

### 8. Media · Ripeti tutto può tornare alla prima occorrenza dello stesso URI

**Certezza alta. Difetto preesistente nel trattamento della ripetizione, rilevante per il nuovo ripiego.**

`spirc.rs:1992–2011, 2152–2156` · `state/handle.rs:25–37` · `state/context.rs:68–75` · `state.rs:406–434`

Con A-A-B, seconda A selezionata e Ripeti tutto, il caricamento trova correttamente l’indice 1. Subito dopo, l’applicazione della ripetizione cerca il brano per URI tramite `position()`, trova l’indice 0 e ricostruisce la coda da lì.

Il brano successivo può essere ancora A anziché B. Il giro 5 affida proprio a librespot le liste interne con Ripeti tutto.

**Correzione proposta.** Applicare il flag conservando l’indice esatto già risolto dal caricamento. Provare le due A consecutive con Ripeti tutto anche nel ricevitore Rust.

### 9. Media · Possibile blocco del thread principale durante la pulizia

**Certezza alta sulla contesa, durata effettiva non misurata.**

`PlaybackService.kt:1181–1184, 1308` · `SoloistLink.kt:556–559` · `SoloistEngine.kt:418–452, 1349–1359` · `SoloistProcess.kt:116–126`

`pauseAbandonedTrial()` chiama `engine.send()` dal thread principale. Il metodo usa lo stesso monitor di `stop()`, che può attendere la terminazione del processo per 3 + 2 secondi, oltre alla pulizia degli eventuali processi residui.

Il nuovo controllo periodico dell’inattività aggiunge occasioni in cui le due operazioni possono sovrapporsi.

**Correzione proposta.** Inviare la pausa di pulizia sul worker, ricontrollando prima dell’invio dispositivo, generazione e proprietà del player.

### 10. Media · I registri della release contengono ancora dati personali

**Certezza alta. Prevalentemente preesistente.**

Il nuovo registro dettagliato S2 è correttamente limitato alle build di prova debuggabili. Ho trovato però emissioni di produzione ancora incompatibili con il requisito richiesto.

| File | Informazione registrata |
|---|---|
| `session.rs:287` | Nome dell’account durante l’autenticazione |
| `player.rs:1475` | Titolo del brano e formato |
| `spirc.rs:1465–1468, 1519` | Identificativi dei dispositivi e contenuto del comando Connect |
| `RemoteConnect.kt:243` | Identificativo del dispositivo |
| `LibrespotPlayer.kt:1992–1996, 2675–2681` | URI delle selezioni e degli eventi audio |
| `SoloistLink.kt:619–623` | UID Android e contatori di traffico, aggiunti nel giro 5 |

`lib.rs:45–59` abilita il livello `Info` anche nel codice Android nativo. L’UID Android è distinto dall’identificativo Spotify, ma resta superfluo nel registro pubblico.

**Correzione proposta.** Rimuovere i dati personali dalle emissioni di produzione, compresi i messaggi delle librerie Rust. Limitare le misure diagnostiche R1 alla variante di prova.

## 3. Dubbi da provare sull’S25

| Ipotesi del giro 5 | Cosa accade se è falsa |
|---|---|
| Soloist accetta `set_queue` con questa struttura | Per 20 secondi si tenta la riparazione. Poi può rimanere una coda vuota o sporca mentre il primo brano continua. |
| Soloist conserva gli UID inviati | Le righe riscritte vengono scambiate per aggiunte manuali. Ogni nuovo tentativo può aggiungere un’altra copia dell’intera parte successiva. |
| Una revisione superata viene respinta | Una sostituzione tardiva può annullare una modifica appena effettuata dal PC. |
| Connect pubblica tutte le righe necessarie | Una fotografia troncata può cancellare aggiunte manuali o impedire la conferma. |
| `provider`, `is_queued` e cronologia corrispondono alle convenzioni simulate | Copie residue conservate erroneamente, oppure indice sbagliato fra URI consecutivi uguali. |
| Soloist applica realmente le opzioni del Play | La ripetizione ereditata può continuare. Il percorso WebSocket di ripiego alle righe 410–416 di `SoloistPlayer.kt` non invia quelle opzioni. |
| Le vecchie aggiunte del giro 4 sono scomparse | All’aggiornamento possono ancora comparire nel Mix perché prive del nuovo prefisso. È corretto evitare di cancellarle indiscriminatamente. |

**Il dubbio sugli UID è particolarmente concreto.** Il ricevitore librespot incluso nel progetto, in `state/tracks.rs:235–248`, rigenera espressamente gli UID delle righe accodate. Inoltre `state/handle.rs:19–22` applica `set_queue` senza confrontare la revisione ricevuta.

Questo dimostra che le due proprietà non sono garantite da ogni implementazione Connect. Il comportamento del Soloist ufficiale rimane da misurare.

Il nuovo percorso di sostituzione verifica il dispositivo nella fotografia e prima dell’invio. Non ho trovato un invio intenzionale della sostituzione S2 direttamente al PC. Rimangono i rischi di modifica concorrente e di recupero della riproduzione descritti sopra.

## 4. Rust, compatibilità e prove

### Rust

La correzione di Astra 10 è valida per il difetto originario.

- `engine.rs:2700–2710, 2763–2765` incorpora le opzioni nel caricamento.
- `spirc.rs:1010–1018, 1889–1897, 1999–2013` ricontrolla il permesso dopo la risoluzione e applica le opzioni prima della notifica.
- `ffi.rs:941–947` usa `guard_string`. Non ho trovato nuovi `unwrap()` raggiungibili dal percorso JNI di produzione.
- Gli `unwrap()` aggiunti al ricevitore di prova sono confinati alla funzionalità `queue-tests`.

La nuova lettura `remote.rs:300–318` mantiene il mutex globale del cluster durante la serializzazione completa delle righe, inclusi i metadati. Conviene copiare i dati necessari e serializzarli dopo aver liberato il mutex, poiché anche i controlli sincroni di proprietà possono averne bisogno. Non ho individuato perdite permanenti di memoria.

### Senza Soloist

Il caricamento Rust cambia anche per chi usa esclusivamente librespot, quindi anche per Wear. La modifica è giustificata dalla necessità di impedire che le opzioni di un caricamento revocato finiscano sulla coda precedente.

Il servizio valuta ora la domanda di streaming anche con Soloist disattivato. `SoloistLink.kt:260–269` esegue un controllo supplementare sui download, mentre il controllo di attivazione continua a impedire l’avvio nella variante senza runtime. Sui telefoni non arm64 rimane il controllo di supporto in `SoloistEngine.kt:616`.

Non ho trovato una regressione generalizzata di avvio per queste varianti. Resta il problema delle occorrenze duplicate con Ripeti tutto.

### Qualità delle prove

`FixtureSoloist` è molto migliorato rispetto al giro 4. Riproduce la persistenza della coda utente, le copie di contesto, la vecchia posizione in `idle`, il ritardo e il rifiuto di alcuni comandi.

Restano quattro limiti importanti.

1. `FixtureSoloist.kt:93–115` conserva sempre gli UID, accetta sostituzioni di dimensione arbitraria e applica in modo ideale la revisione. Ignora la cronologia inviata e perde i metadati nella conversione.
2. `FixtureSoloist.kt:41–73, 161–163` applica immediatamente le opzioni simulate e restituisce `playing` per qualsiasi brano risolto, anche con `initially_paused`.
3. `SoloistLostListPlayerTest.kt:793–824` verifica il Mix con sostituzione immediata. L’avanzamento avviene dopo che la coda simulata è già corretta.
4. Le prove sul recupero dopo la chiamata e sulla revisione superata presentano i problemi descritti nei punti 4 e 5.

La riscrittura della vecchia prova intermittente in `PlaybackServiceReviewTest.kt:891–932` mi sembra invece corretta. Separa i due ordini di completamento del worker e conserva la verifica di un solo recupero.

## 5. Stato delle revisioni del giro 4

| Punto | Stato | Riscontro |
|---|---|---|
| Opus 1 · Residui nella coda | **A metà** | Sostituzione presente, perdita delle manuali e pulizia interrompibile |
| Opus 2 · Conferma troppo rigida | **Chiuso** | Il mancato riscontro della coda non interrompe da solo il brano corretto |
| Opus 3 · Scadenza su playlist e pausa | **A metà** | Rimossa la scadenza impropria, conferma delle playlist troppo permissiva |
| Opus 4 · Ripresa manuale | **Chiuso** | Nuovo Play sul dispositivo inattivo, tolleranza e scadenza manuale di 6 secondi |
| Opus 5 · Indice invalido | **Chiuso** | `getOrNull` |
| Opus 6 · Ripeti tutto | **A metà** | Ripiego implementato, occorrenze duplicate ancora problematiche |
| Opus 7 · Consumo preriscaldamento | **A metà** | Strumentazione presente, misure reali mancanti |
| Opus 8 · Ordine dei flag all’uscita | **Chiuso** | Proprietà revocata prima di `KEEP_SOUNDING` |
| Opus 9 · Focus senza PCM | **A metà** | Corretto il Play ordinario. Durante una ripresa ancora silenziosa `playingShown` può essere falso e impedire lo stesso rilascio |
| Astra 1 · Pausa prima della conferma | **Chiuso** | Lista, indice e posizione rimessi in attesa |
| Astra 2 · Salto durante la pulizia | **Chiuso** | `cleaningSource` e rilascio sincrono |
| Astra 3 · Attivazioni tardive | **A metà** | Protette le prove ritirate, scoperti i Play diretti scaduti |
| Astra 4 · Revisione e modifica della coda | **A metà** | La vecchia scadenza viene annullata, può mancare quella sostitutiva |
| Astra 5 · Variante e conferma parziale | **Chiuso** | Variante nella richiesta, verifica sulla fotografia Connect |
| Astra 6 · Smart Shuffle e A-A-B | **A metà** | Selezione protetta, duplicati dipendenti dalla sequenza delle finestre e dalla cronologia |
| Astra 7 · Worker di ripresa | **Chiuso** | Invio pendente e riuscito separati, ripristino in `finally` |
| Astra 8 · Latenza della pausa | **Chiuso** | Tolleranza di 1.500 ms |
| Astra 9 · Inattività | **Chiuso nel codice** | Rivalutazione periodica e domanda azzerabile |
| Astra 10 · Opzioni del Load revocato | **Chiuso** | Opzioni sotto lo stesso permesso del caricamento |

I punti AirPods e i crediti del lettore restano fuori dal perimetro di questa revisione.

## 6. Controlli sull’S25, in ordine di utilità

1. **Verificare subito il contratto di `set_queue`.** Tre brani, una sola sostituzione, lettura Connect successiva. Controllare UID effettivi, provenienza, posizione delle righe e assenza di duplicazione dopo 20 secondi.
2. **Ripetere la sequenza reale del 16 dicembre.** Ripeti contesto inizialmente acceso, ricerca da otto brani, 5 → Avanti → 2 → Daily Mix → Avanti immediato. Riavviare e verificare la lista salvata.
3. **Coda manuale.** Accodare X dal telefono e Y dal PC, includendo un URI già presente. Cambiare selezione e playlist. Ripetere con almeno 81 brani e verificare che ciascuna aggiunta sopravviva una sola volta.
4. **Ritardi e modifiche concorrenti.** Avanti, Indietro, rimozione e cambio della ripetizione prima della conferma. Attendere oltre 8, 20 e 30 secondi. Controllare insieme suono, pulsante e proprietario Connect.
5. **S2 OFF.** Partire da una posizione precedente superiore a due minuti. Provare il rifiuto ordinario, poi il rifiuto dopo una modifica della lista. Verificare che il primo PCM di librespot corrisponda alla posizione richiesta.
6. **PC e chiamata.** Partire con il PC mostrato sul telefono, passare a Soloist e forzare il rientro. Ripetere con uscita di Soloist durante la chiamata e con il PC che prende realmente la riproduzione.
7. **Passaggio audio e scadenze.** Pausa e salti durante gli 8 secondi e nei 2,5 successivi. Caduta del canale prima e dopo il primo PCM. Chiusura dell’app durante la dissolvenza. Verificare focus, assenza di doppio suono e rilascio dei flag.
8. **Duplicati e consumo.** Seconda A di A-A-B con Ripeti tutto, avanzamento naturale oltre la finestra, apertura senza Play, download locale, dati e batteria.

## 7. Verdetto finale

**Da non unire.**

La correzione del vecchio `idle` a 144.652 ms, il trattamento delle opzioni Connect e la protezione del caricamento Rust sono progressi concreti.

Prima dell’integrazione considero indispensabili la protezione delle aggiunte manuali, la pulizia del Mix anche durante un avanzamento, il recupero sempre disponibile dopo una modifica della lista e la corretta identificazione del dispositivo al rientro.

Serve inoltre una conferma reale sull’S25 della conservazione degli UID. Se Soloist li rigenera, l’attuale strategia di ritentativo può moltiplicare proprio le voci che dovrebbe eliminare.

## Percorsi

- `app/src/main/java/dev/lelonio/square/ui/MainActivity.kt:642`
- `soloist/src/main/java/dev/lelonio/square/playback/soloist/SoloistQueue.kt`
- `soloist/src/main/java/dev/lelonio/square/playback/soloist/SoloistPlayer.kt`
- `soloist/src/main/java/dev/lelonio/square/playback/soloist/SoloistQueuePlan.kt`
- `app/src/test/java/dev/lelonio/square/playback/SoloistLostListPlayerTest.kt`
- `app/src/test/java/dev/lelonio/square/playback/FixtureSoloist.kt`
- `app/src/main/java/dev/lelonio/square/playback/SoloistLink.kt`
- `app/src/main/java/dev/lelonio/square/playback/I05PlaybackOwnership.kt`
- `soloist/src/main/java/dev/lelonio/square/playback/soloist/SoloistEngine.kt`
- `app/src/main/java/dev/lelonio/square/playback/PlaybackService.kt`
- `core/src/main/java/dev/lelonio/square/playback/LibrespotPlayer.kt`
- `app/src/test/java/dev/lelonio/square/playback/PlaybackServiceReviewTest.kt`
- `native/src/remote.rs`
- `native/src/engine.rs`
- `native/vendor/librespot-connect/src/spirc.rs`
- `native/vendor/librespot-connect/src/state/handle.rs`
- `native/vendor/librespot-connect/src/state/context.rs`
- `native/vendor/librespot-connect/src/state.rs`
- `native/vendor/librespot-connect/src/state/tracks.rs`
- `soloist/src/main/java/dev/lelonio/square/playback/soloist/SoloistProcess.kt`
- `native/vendor/librespot-core/src/session.rs:287`
- `native/vendor/librespot-playback/src/player.rs:1475`
- `core/src/main/java/dev/lelonio/square/data/RemoteConnect.kt:243`
- `native/src/lib.rs:45`
- `native/src/ffi.rs:941`
