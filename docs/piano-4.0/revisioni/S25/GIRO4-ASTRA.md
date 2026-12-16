# Revisione GPT-6.3 Astra (xhigh) · Soloist e AirPods giro 4 e merge di prova (16/12, 15:4x)

Revisore indipendente in sola lettura, al posto di Neon. Commit: base `a4255852`, Soloist `b916e482`, AirPods `b6827bf3`, merge `t3/fluidify-prova-giro4` `5c8310ab`. Testo riportato dall'orchestratore; i percorsi sono relativi alla radice del repository e le righe si riferiscono al merge.

## Verdetti

| Ramo | Commit | Verdetto |
|---|---|---|
| Soloist | `b916e482` | **da non unire** |
| AirPods | `b6827bf3` | **da unire dopo i ritocchi** |
| Merge di prova | `5c8310ab` | **da non unire** |

Il merge è giusto dal punto di vista meccanico; il problema principale resta Soloist. Ci sono percorsi in cui la lista si perde dopo una pausa, un comando nuovo può essere superato da una vecchia prova di passaggio e la ripresa può restare muta per un minuto. La build di prova resta utile per la verifica sull'S25.

**Priorità prima dell'unione:** correggere almeno i problemi 1–4 e 7, con le loro regressioni, e avere una conferma reale di S2 sul telefono. Per AirPods, sistemare i problemi 11 e 12 prima dell'integrazione definitiva.

## 1. Esiti della prova sul Galaxy

| Punto | Esito | Nota |
|---|---|---|
| S1 · focus e ascolto FLAC | risolto nel giro 3 | Confermato dalla prova del 16/12. Il giro 4 tocca di nuovo il passaggio audio: da ricontrollare |
| S2 · partenza dal brano scelto | in parte | ON manda davvero una pagina di un brano, indice zero e posizione richiesta. Che Soloist accetti il nuovo formato è NV |
| S2 · prosecuzione della lista | in parte | Aggiunte ordinate e coda confrontata. Restano i problemi 1, 4, 5 e 6 |
| S2 · finto Soloist | in parte | Riproduce i due fallimenti visti. Il successo del nuovo formato è un'ipotesi scritta nel simulatore |
| S2 · mini player vuoto | in parte | `idle` e URI vuoto gestiti nel caso ordinario; non tutte le risposte intermedie sono coperte |
| R1 · avvio anticipato | in parte | La fine della verifica dell'account sveglia il servizio. Il preriscaldamento vale solo col lossless e con altre condizioni |
| R1 · librespot che suona ancora | risolto nel codice | Il sink scarta il PCM e si chiede una pausa locale al decoder. Ascolto vero NV |
| P2/R1 · primo Play dopo l'aggiornamento | in parte | Corretta la gara fra adozione in pausa e avvio della prova. Manca un aggiornamento Android vero |
| P3 · pausa e ripresa | in parte | Il caso vecchio era passato sul telefono; le modifiche aggiungono casi da verificare |
| AirPods · avviso prima del permesso | risolto nel codice | Pagina principale e Diagnostica passano dall'avviso, anche con un vecchio consenso e il permesso mancante |
| AirPods · immagine tagliata | risolto nella geometria simulata | Margine calcolato dall'ingombro del velo; la prova controlla le due immagini e i tre anelli. Compositore Samsung NV |
| AirPods · pillola dopo il riavvio | motivato | Aspettare una sessione valida evita dati di cuffie scollegate o sostituite |
| P4 · collegamento automatico e batteria | in parte | Nessuna regressione nelle letture della batteria. Restano due casi di riconnessione (11, 12) |
| P5 · testi, artista, menu e lettore | risolto con riserve | Ritocchi del giro 3 conservati, provenienza dei crediti migliorata. Titolo hindi ancora NV |

## 2. Punti delle revisioni del giro 3

| Punto | Esito | Verifica |
|---|---|---|
| Opus N1 / Astra 4 · Avanti e Indietro | **in parte** | Il comando interrompe subito la prova ancora registrata. Durante la pulizia di una prova già annullata resta il problema 2 |
| Opus N2 · avviso a ogni rientro | risolto | `accessNoticeDismissed` sta nel controller del processo. Coperti Annulla, Indietro, ricomposizione e processo nuovo |
| Opus N3 · posizione sconosciuta o cambiata | in parte | Niente più seek a zero. Il riconoscimento di uno spostamento remoto è troppo largo (problema 8) |
| Opus N4 / Astra 7 · Load revocato | in parte | Risoluzione separata e secondo controllo prima di toccare lo stato. Restano i comandi che seguono il caricamento (problema 10) |
| Opus N5 · etichette tagliate | risolto | `TextOverflow.Ellipsis` con tre righe e nome completo accessibile |
| Opus N6 · ritorno allo schema 4 | motivato | Lettore `1..5` contro `1..4` di `e9604857`: il ripiego sullo stesso profilo resta incompatibile |
| Opus N7 / Astra 12 · eccezione concorrente | risolto | `CopyOnWriteArrayList` nelle prove |
| Astra 1 · pulsante durante la riconnessione | risolto nel caso segnalato | Intenzione di Play conservata; la prova usa il vero `togglePlay()` con PCM e canale caduto |
| Astra 2 · ripresa con stato vecchio | risolto nel caso segnalato | `get_state`, revisione di ricezione e invalidazione su `track_changed` |
| Astra 3 · attivazione tardiva della prova | **in parte** | Coperta l'attivazione durante l'interruzione. Restano quelle dopo la decisione sul recupero e dopo un comando manuale (problema 3) |
| Astra 5 · caduta dopo l'accodamento | in parte | La richiesta sopravvive al cambio di socket. Resta il problema 7 sullo stesso canale |
| Astra 6 · PCM prima del seek | in parte | Con un punto salvato valido la riapertura aspetta la conferma; il punto può essere cancellato troppo presto (problema 8) |
| Astra 8 · riconnessione oltre 5 s | in parte | Tolta la scadenza arbitraria. Restano i problemi 11 e 12 |
| Astra 9 · evento di altre cuffie | risolto nel caso segnalato | Indirizzo confrontato con `automaticPair`, nel ricevitore del manifest e in quello visibile |
| Astra 10 · permesso durante l'introduzione | risolto nel codice | Attesa di `RESUMED` con ricontrollo del permesso; prova con l'host dell'introduzione e risultato a `STARTED` |
| Astra 11 · due brani dello stesso artista | risolto per le sorgenti con identificativo | `EXTRA_ARTIST_MEDIA_ID` nei due costruttori della coda; resta il limite delle sorgenti senza |

### Punti più vecchi

| Punto | Esito | Nota |
|---|---|---|
| S3 · trasferimento delle liste interne | in parte | `spotify:web-api` è ancora il ripiego in `spirc.rs:2008`; il nuovo S2 non chiude il trasferimento in generale |
| Proton Pass | motivato | Il campo esclude l'autofill; il 16/12 Proton Pass non è comparso |
| Bluetooth in background vero | in parte | Prove simulate di ricevitori e servizio; consegna a processo chiuso e schermo spento NV |
| Titolo hindi O2 | motivato | Nessun intervento; da controllare sull'S25 |
| Cambio account durante il caricamento di una playlist | in parte | Controlli conservati, nessuna prova completa nuova |
| Eccezione Wrapped e conflitti precedenti | risolto | Nessun passo indietro |

## 3. S2 nel dettaglio

**Non è ancora dimostrato che il Soloist vero suoni la lista completa.** Il percorso segue la direzione decisa dopo la prova:

1. `soloist/.../SoloistMessages.kt:190` costruisce il Play della sola selezione;
2. `soloist/.../SoloistPlayer.kt:246` aspetta URI e stato di riproduzione, poi manda un `add_to_queue` per ogni brano successivo;
3. il player rilegge la coda e confronta gli URI nell'ordine atteso, con una scadenza di 8 s se non arriva la conferma;
4. `app/.../playback/PlaybackService.kt:1032` può restituire la riproduzione a librespot.

`app/src/test/.../FixtureSoloist.kt:15` risponde così: pagina vecchia col collegamento al brano → tre copie; pagina senza collegamento → `idle` con URI e coda vuoti; pagina nuova di un brano → una copia, con ogni aggiunta accettata senza condizioni. La terza risposta è proprio quella da verificare sul telefono: il simulatore non ha limiti, ritardi, aggiunte rifiutate, risposte fuori ordine, né una coda iniziale di tre copie anche con la pagina singola.

`SoloistLostListPlayerTest.kt:322` fa avanzare il simulatore con `advance()`: dimostra gli indici nel modello, non il passaggio naturale del client vero. La prova del rifiuto (`PlaybackServiceReviewTest.kt:507`) verifica identificativo, numero di elementi e intenzione di suonare, non titolo, copertina, mini player o suono del decoder di riserva.

## 4. R1 nel dettaglio

Il nuovo avvio passa da `MainActivity.onStart()` alla creazione del servizio, poi a `app/.../playback/SoloistLink.kt:144`.

| Condizione | Comportamento |
|---|---|
| Account pronto, funzione attiva, rete valida, qualità lossless e abbinamento valido | Un tentativo anticipato per istanza del servizio |
| Verifica dei dati salvati in corso | La fine della verifica sveglia il servizio |
| Qualità diversa da lossless | Di solito aspetta la richiesta di riproduzione |
| Nessuna richiesta e Soloist inattivo | Dopo 60 s prova a spegnerlo |
| Riproduzione richiesta | Preriscaldamento concluso; il flag resta attivo per tutta la vita del servizio |

Con la qualità automatica, una rete non a consumo porta di solito al lossless, la rete mobile a Very High. **Batteria:** chi apre l'app senza ascoltare paga fino a circa un minuto di processo Linux, rete, WebSocket e audio; non ci sono misure in mAh, e la scadenza non è un limite assoluto (problema 9).

**Passaggio audio:** la correzione è concreta. `native/src/engine.rs:145` chiede la pausa al player locale quando finisce `KEEP_SOUNDING` e Soloist possiede l'uscita; `engine.rs:224` blocca altre scritture PCM tramite `native/src/sink.rs:144`. `local pause queued=true` conferma la richiesta; la pausa effettiva è un evento separato.

## 5. Problemi trovati

| N. | Gravità | File:riga | Difetto | Scenario concreto | Correzione proposta |
|---|---|---|---|---|---|
| 1 | **alta** | `soloist/.../SoloistPlayer.kt:534`, `soloist/.../SoloistQueue.kt:267` | La pausa cancella `starting` prima della conferma, e `flush()` ha già consumato `pending` | Scelgo il 21° brano e premo subito Pausa. Il Play Connect può essere scartato dal worker o arrivare a Soloist senza le nove aggiunte. Alla ripresa parte un Play semplice, senza ricostruire la lista | Conservare selezione e stato delle aggiunte attraverso pausa e perdita del focus; rimettere la lista in attesa se il Play non era confermato |
| 2 | **alta** | `app/.../playback/PlaybackService.kt:181`, righe 1257–1276 | `KEEP_SOUNDING` si spegne subito solo se `soloistTrial` esiste ancora; la pulizia lo azzera prima di aspettare il worker | La prova scade con l'invio bloccato; nei 2,5 s dopo premo Avanti. Il comando trova ancora il vincolo nativo e può essere rifiutato (la prova alle righe 621–623 conferma questa finestra) | Conservare la sorgente anche durante la pulizia e liberare subito il comando locale valido; provare il salto dopo la scadenza degli 8 s |
| 3 | **alta** | `PlaybackService.kt:1023`, righe 1083–1089, 1158–1169, 1269 | La protezione dalle attivazioni tardive vale solo per la prova interrotta dal focus e finisce alla decisione sul recupero | Premo Avanti o Pausa mentre il Play Connect è bloccato; poi arriva l'attivazione della vecchia prova. Può essere presa per un trasferimento esterno e reinstallare Soloist col vecchio brano | Ricordare le prove ritirate anche per i comandi manuali; correlare attivazione, brano e comando corrente prima di adottare un trasferimento |
| 4 | **alta** | `SoloistPlayer.kt:226`, righe 717–771; `PlaybackService.kt:1034` | La scadenza controlla la revisione presa al fallimento, ma la coda attesa è quella del Play iniziale | Mentre si conferma la coda A-B-C passo a B o tolgo C; la coda giusta non coincide più con quella iniziale. Dopo 8 s il servizio può tornare inutilmente a librespot | Legare il controllo alla revisione originale; aggiornare o ritirare l'attesa quando selezione o coda cambiano |
| 5 | media | `SoloistPlayer.kt:137`, righe 246–284 | La coda da aggiungere dipende dal tipo di contesto, non da ON/OFF; qualsiasi `QueueChanged` compatibile chiude l'attesa | Una versione di Soloist accetta la pagina OFF completa e Fluidify aggiunge di nuovo tutti i brani. Una risposta vecchia o limitata a dieci voci può dare una conferma prematura | Portare nel comando la variante davvero inviata; distinguere la verifica completa dagli aggiornamenti spontanei |
| 6 | media | `SoloistQueue.kt:115`, righe 142–145, 207, 309–313 | La lista locale non resta sempre quella mostrata durante un Play in attesa; copie consecutive dello stesso URI sono indistinguibili | Un `options_changed` tardivo riattiva lo Smart Shuffle mentre la risposta è vuota e `shown()` mostra una finestra vuota. Con A-A-B il secondo A non fa avanzare l'indice | Tenere visibile la selezione locale fino alla decisione sul Play; distinguere le copie con l'identità dell'occorrenza o il progresso della coda |
| 7 | **alta** | `SoloistPlayer.kt:646`, righe 572–585 | `dispatched` diventa vero e `after` nullo prima che il worker esegua; alcune uscite anticipate non li ripristinano | Un `track_changed` invalida la fotografia fra controllo e invio; `current()` fallisce; le letture successive sullo stesso canale non rimettono `after`. La ripresa può restare muta fino alla scadenza di 60 s | Separare richiesta in corso e invio riuscito; in ogni uscita anticipata ricominciare la verifica o annullare la ripresa |
| 8 | media | `SoloistPlayer.kt:396`, righe 705–713 | Qualsiasi differenza di posizione durante la pausa cancella `blockedAt` | Pausa a 30.000 ms, riscontro di Soloist a 30.350 ms per la latenza: viene preso per un seek remoto e al Play il PCM si riapre direttamente | Distinguere il primo riscontro della pausa da uno spostamento successivo; tolleranza adatta alla latenza del ponte |
| 9 | media | `app/.../playback/SoloistLink.kt:264`, righe 563–586 | Il controllo di inattività si fa una sola volta e `requested` non si azzera mai | Al 60° secondo Soloist è ancora attivo in Connect o in abbinamento, poi diventa inattivo e non viene più rivalutato. Anche un Play su un download rende permanente la richiesta | Rivalutare l'inattività quando cessano le condizioni temporanee; distinguere l'ascolto con Soloist da quello locale |
| 10 | media | `native/src/engine.rs:2758`, righe 3532–3542; `native/vendor/librespot-connect/src/spirc.rs:1004` | Il Load revocato è protetto, ma `Shuffle`, `Repeat` e `RepeatTrack` che lo seguono non portano la stessa generazione | Una coda con shuffle o ripeti attivi viene revocata durante la risoluzione: Spirc scarta il Load ma può applicare e notificare le opzioni sulla vecchia coda | Applicare le opzioni insieme al Load autorizzato o estendere la generazione ai comandi conseguenti; provare l'intera sequenza |
| 11 | media | `app/.../airpods/runtime/android/AirPodsAndroidRuntime.kt:586`, righe 606, 1291, 1897–1914 | Una notifica può restare memorizzata per tutta la vita del canale senza dimostrare una connessione successiva alla sua apertura | Il ricevitore dinamico avvia la prima sonda; il manifest elabora poco dopo la stessa transizione e la conserva come riconnessione. Se la verifica fallisce dopo 30 s può partire un secondo tentativo sulla stessa connessione | Deduplicare i due ingressi per transizione reale; tenere il diritto alla riconnessione solo per un evento successivo al collegamento già ammesso |
| 12 | media | `AirPodsAndroidRuntime.kt:193`, righe 1538–1544 | `permissionsChanged()` cancella comunque la riconnessione in attesa tramite `invalidatePresence()` | Arriva la nuova connessione prima della chiusura del vecchio socket; intanto finisce una richiesta del permesso per le notifiche. Il Bluetooth resta autorizzato, ma l'evento si perde | Conservare l'evento se proprietario, consenso e permesso Bluetooth sono ancora validi |
| 13 | bassa | `app/.../ui/player/PlayerState.kt:208` | Per i metadati senza identificativo, il titolo nuovo può rendere validi anche collegamenti vecchi ancora presenti | Media3 aggiorna prima il titolo e poi gli artisti: con due artisti omonimi il profilo sbagliato può aprirsi per un attimo | Validare separatamente nome e collegamenti; aspettare la provenienza certa del collegamento |

## 6. AirPods e immagine

La modifica grafica è ragionevole: `AirPodsDeviceHeader.kt:180` ricava il margine dalle misure pubbliche dell'engine, `AirPodsBattery.kt:150` riduce lo spazio dell'immagine mantenendo le proporzioni, il menu rapido resta col margine di prima. `S25AirPodsTest.kt:105` verifica la geometria a 1080 × 2340 e 420 dpi, con gli anelli fermi, ma ricava il limite superiore dalla stessa formula della modifica: la resa vera del velo va vista sul Samsung. Per il consenso, `AirPodsHostComposition.kt:242` manda le due righe all'avviso e la richiesta di Android sta solo in Continua.

## 7. Merge e compilazione sulla carta

| Controllo | Esito |
|---|---|
| File comuni | Solo `LibrespotPlayer.kt` |
| Modifiche Soloist | Conservate per intero (righe 393–420) |
| Modifiche AirPods | Conservato l'identificativo dei crediti (righe 2969–2971) |
| Altri file | Ogni file toccato da un solo ramo coincide con quello del ramo; in più c'è solo il documento di stato |
| Risorse | 14.999 definizioni XML controllate, nessun doppione; tutti i 69 riferimenti a stringhe nei Kotlin modificati hanno una definizione |
| Varianti | Interruttore S2 in debug/dev, costante in release; `soloist_page_summary` nelle 8 lingue |
| Firme Kotlin e Rust | Nessun chiamante residuo di firme tolte; i due chiamanti Rust di `handle_load` vanno bene col nuovo risultato booleano |
| Compilazione vera | NV (fuori dal compito) |

I conteggi delle prove sono quelli dichiarati dagli implementatori: il codice delle prove è stato letto, non eseguito.

## 8. Prossima prova sull'S25 (in ordine di priorità)

1. **S2 ON:** lista da almeno 30 brani, partenza dal primo e dal 21°: 29 e 9 aggiunte, coda completa, avanzamento naturale, niente copie in più. Ripetere con due URI uguali consecutivi.
2. **S2 durante i comandi:** Pausa subito dopo la scelta, ripresa, Avanti prima della conferma della coda, rimozione di un elemento, Indietro oltre il punto iniziale. Aspettare sempre più di 8 s.
3. **S2 OFF:** titolo, copertina, brano, posizione e ascolto vero dopo il ritorno a librespot. Ripetere partendo da una playlist con Smart Shuffle.
4. **R1:** aggiornamento sul posto e poi riavvio normale. Misurare apertura, avvio di Soloist, disponibilità e primo PCM. Ripetere lasciando l'app aperta almeno 90 s senza Play, anche con la rete mobile.
5. **Passaggio audio:** `R1 Soloist owns output`, `local pause queued=true` e poi l'evento di pausa locale. Il vecchio decoder non deve tornare udibile; un trasferimento volontario al PC deve restare al PC.
6. **Interruzioni:** Avanti, Indietro e Pausa durante gli 8 s e subito dopo la scadenza; con chiamata, attivazione tardiva e doppio ritorno del focus.
7. **Ripresa:** caduta del WebSocket prima e dopo l'invio del Play; confrontare una differenza di poche centinaia di ms con uno spostamento voluto dal PC.
8. **AirPods:** profilo nuovo, introduzione, avviso, Continua, permesso, collegamento automatico; Annulla e rientro più volte; immagini intere, anelli, riconnessione rapida a schermo spento e un altro dispositivo audio collegato insieme.
9. **Ritocchi residui:** due brani dello stesso artista, titolo hindi, cambio account durante il caricamento di una playlist, campo dell'abbinamento con Proton Pass.
