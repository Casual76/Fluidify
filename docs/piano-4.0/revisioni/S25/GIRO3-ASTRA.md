# Revisione GPT-6.3 Astra (xhigh) · Soloist e AirPods giro 3 e merge di prova (16/12, 13:1x)

Revisore indipendente in sola lettura, al posto di Neon (senza quota fino al 20/12). Commit: Soloist `c9294a39`, AirPods `af669131`, merge `40d19a14`. Testo riportato dall'orchestratore; i percorsi sono relativi alla radice del repository e le righe si riferiscono al merge `40d19a14`.

## Verdetti

- **Soloist `c9294a39`: da unire dopo i ritocchi.** Restano rischi alti nella pausa e nella ripresa.
- **AirPods `af669131`: da unire dopo i ritocchi.** Restano riconnessioni perse e problemi nei crediti dei brani.
- **Merge `40d19a14`: da unire dopo i ritocchi.** Compila sulla carta. Va bene per la prova delle 14.

## Soloist

| Punto del giro 2 | Esito | Riscontro |
|---|---|---|
| Opus 1 | in parte | Interruttore S2 e registro presenti. L'accettazione della lista completa da parte di Soloist resta da provare |
| Opus 2 | in parte | Recupero di librespot dopo la chiamata aggiunto. Resta il caso in cui Connect comunica l'attivazione in ritardo |
| Opus 3 | risolto | Play e ripresa annullano anche una pausa mai inviata |
| Opus 4 | risolto | Scadenza di 60 s dal ritorno del focus |
| Opus 5 | in parte | Posizione salvata e seek aggiunto. Il Play manuale riapre il PCM prima dell'invio del seek |
| Opus 6 | risolto | Corretto il registro linguistico turco |
| Opus 7 | risolto | Ripristino dello stato globale mediante `Drop` |
| Astra 1 | in parte | Pausa esplicita, chiusura PCM e ritentativo presenti. Resta un caso in cui il pulsante dell'app non permette di fermare la musica |
| Astra 2 | risolto | Il ponte PCM nasce chiuso e richiede il focus del player. Coperto il trasferimento dal PC durante la chiamata |
| Astra 3 | in parte | Generazione verificata per attivazione, Play, salti, caricamento e trasferimento. Restano effetti collaterali dei comandi revocati |
| Astra 4 | in parte | Verifica canale, dispositivo e brano. Sullo stesso canale può usare uno stato vecchio |
| Astra 5 | in parte | Ripresa conservata quando `send()` fallisce. Resta scoperta la caduta dopo l'accodamento del messaggio |
| Astra 6 | risolto | Il ritorno a librespot conserva la ripresa e distingue il vecchio ID di Soloist dal PC |
| Astra 7 | risolto | Il filtro PipeWire riconosce l'inizializzazione. Gli errori di scrittura restano errori |
| Astra 8 | risolto | Attese sulle porte sincronizzate e fine effettiva del lettore del registro attesa dalla prova |

### Punti precedenti rimasti aperti

| Punto | Esito | Riscontro |
|---|---|---|
| Giro 1 Opus 1, Astra 4 e 7 | in parte | Il confronto S2 è possibile nella stessa installazione. Il simulatore continua ad accettare per costruzione il collegamento al brano |
| Giro 1 Astra 8 | in parte | Controllo della struttura Android presente. Proton Pass richiede il telefono |
| S3 | motivato | Rimane `spotify:web-api` nel trasferimento delle liste interne da librespot. È dichiarato nel rapporto |
| Eccezione `DefaultDispatcher-worker` | risolto | Individuata nella miniatura simulata di Wrapped. La prova ora fornisce uno stream valido a ogni apertura |

## AirPods

| Punto del giro 2 | Esito | Riscontro |
|---|---|---|
| Opus N1 | in parte | Annulla e Indietro non bloccano più il consenso. Resta il ritorno dal permesso durante l'introduzione |
| Opus N2 | risolto | «Riattiva» disponibile anche senza coppia scelta. L'indirizzo dimenticato resta escluso dalla scoperta automatica |
| Opus N3 | risolto | Dissolvenza fra titolo e pillola, altezza animata della sorgente e movimento della copertina |
| Opus N4 | risolto | Minimo dell'80% di `labelSmall`, massimo tre righe, prove tedesche e hindi al 150% e 200% |
| Opus N5 | risolto | Il merge conserva il sottotitolo Soloist e l'enum senza `summary` |
| Opus N6 | risolto | Modello sconosciuto escluso alla ricezione dell'identità. Una scelta manuale può riammetterlo |
| Opus N7 | risolto | Individuata la causa dell'eccezione Wrapped e aggiunto il gestore degli errori del controller |
| Opus N8 | risolto | Il servizio tenta subito `startForeground`, anche se l'autorizzazione è nel frattempo decaduta |
| Opus N9 | risolto | Operazioni sul PackageManager separate dal blocco che autorizza l'avvio |
| Astra 1 | risolto | Bluetooth spento produce uno stato sconosciuto. La cancellazione richiede una seconda verifica degli abbinamenti |
| Astra 2 | risolto | Permesso ricontrollato dopo l'attesa, anche con elenco vuoto o scadenza |
| Astra 3 | in parte | Gestiti entrambi gli ordini degli eventi. La riconnessione conservata scade dopo cinque secondi |
| Astra 4 | risolto | La precedenza della coppia verificata viene ricontrollata prima di salvare quella nuova |
| Astra 5 | in parte | Avviso recuperabile dalla pagina AirPods. Resta il caso dell'introduzione |
| Astra 6 | risolto | La memoria provvisoria è separata dalla cache persistente e scartata alla chiusura senza verifica |
| Astra 7 | risolto | Il ricevitore considera abbinamenti reali, esclusioni e indisponibilità temporanea del Bluetooth |
| Astra 8 | risolto | Riattivazione esplicita dopo Stop, revoca o arresto, anche senza coppia salvata |
| Astra 9 | risolto | Dopo un aggiornamento Android servono identità e dati nuovi. Finestra di verifica di 30 s |
| Astra 10 | risolto | Il servizio ricreato con intento nullo rivaluta consenso, permessi e collegamento |
| Astra 11 | risolto | FLAC e karaoke mostrati in successione. Un solo badge composto alla volta |
| Astra 12 | in parte | Bloccati i crediti vecchi negli aggiornamenti successivi. Il confronto per nome elimina anche crediti nuovi validi |
| Astra 13 | risolto | `editable` controllato nel menu e prima della rimozione |
| Astra 14 | risolto | Anche il terzo lettore chiude il proxy A2DP e respinge i ritorni tardivi |
| Astra 15 | risolto | Rimosso il minimo di 3 sp e il caso speciale scritto direttamente per il tedesco |

### Punti precedenti rimasti aperti

| Punto | Esito | Riscontro |
|---|---|---|
| Giro 1 Opus 2 | in parte | Ricevitore vincolato agli abbinamenti idonei. Un evento di un altro dispositivo può ancora provocare un tentativo |
| Giro 1 Opus 7 e Astra 14 | in parte | Aggiunte prove dell'avviso e del servizio ricreato. Consegna reale degli eventi in background da verificare |
| Giro 1 Opus 4 e Astra 15, O2 | motivato | Titolo hindi ancora da verificare sul Samsung. La prova simulata non dimostra la causa dei puntini |
| Giro 1 Opus 15 | risolto | Verificati entrambi i file condivisi delle impostazioni e della guida Soloist |
| Giro 1 Astra 9 | in parte | Proprietario confrontato con l'account della richiesta. Manca una prova completa del cambio account durante il caricamento |

## Problemi nuovi o rimasti

Rilievi statici, senza esecuzione sul dispositivo.

| N. | Gravità | File:riga | Difetto | Scenario concreto | Correzione proposta |
|---|---|---|---|---|---|
| 1 | **alta** | `soloist/.../SoloistPlayer.kt:172`, `soloist/.../SoloistQueue.kt:260`, `app/.../ui/SquareApp.kt:3574` | Alla riconnessione si cancella l'anteprima del Play, ma si mantiene il permesso di suonare. Il pulsante legge `queue.playWhenReady`, che può essere falso | Connect ha avviato il brano, il WebSocket cade prima del primo «playing». La musica può continuare, mentre il tasto mostra Play e il tocco viene ignorato | Conservare lo stato di riproduzione richiesto finché arriva uno stato aggiornato. Provare il pulsante reale prima del primo «playing» |
| 2 | **alta** | `soloist/.../SoloistPlayer.kt:483`, `soloist/.../SoloistEngine.kt:1271` | La ripresa legge l'ultimo `playback_state` del canale senza chiederne uno nuovo. `track_changed` non aggiorna quella copia | Stato completo sul brano A, passaggio al B comunicato con `track_changed`, chiamata e ritorno del focus. Il confronto con A annulla la ripresa di B | Chiedere `get_state` al ritorno del focus e attendere una risposta successiva alla richiesta |
| 3 | **alta** | `app/.../playback/PlaybackService.kt:1017`, `:1114`, `:1222` | L'attivazione tardiva della propria prova può essere scambiata per un trasferimento esterno e cancellare il recupero di librespot | Chiamata dopo l'invio del Play ma prima che Connect comunichi Soloist attivo. La prova viene annullata e Soloist messo in pausa. Arriva l'attivazione tardiva. Al ritorno del focus si può installare Soloist ancora fermo | Conservare l'identità della prova interrotta fino alla decisione sul recupero. Aggiungere la prova con attivazione successiva all'interruzione |
| 4 | **alta** | `native/src/engine.rs:3233`, `:2978`; `app/.../playback/PlaybackService.kt:1215` | `next` e `previous` chiudono l'uscita prima della verifica della generazione. Durante la chiusura della prova `KEEP_SOUNDING` può ancora rifiutare il comando | Si salta un brano mentre il Play della prova è ancora impegnato. Il salto fallisce, il recupero automatico non parte e l'uscita può restare muta fino alla scadenza di 15 s | Verificare l'autorizzazione prima di `leaving()` e conservare il nuovo comando dell'utente fino alla fine della chiusura (stesso punto di Opus N1) |
| 5 | media | `soloist/.../SoloistPlayer.kt:503`, `soloist/.../SoloistSocket.kt:125` | La ripresa viene consumata quando OkHttp accetta il messaggio nella propria coda. Manca la conferma di Soloist | Il socket cade subito dopo `send()` riuscito, prima della consegna. Alla connessione successiva la ripresa è già cancellata | Conservare la richiesta fino alla risposta o a uno stato coerente. Ricontrollare il canale prima di riaprire il PCM |
| 6 | media | `soloist/.../SoloistPlayer.kt:560` | Il Play manuale riapre l'audio prima di accodare il ritorno alla posizione salvata | Soloist è avanzato mentre il PCM veniva scartato. Al Play si può sentire un frammento avanti e poi il salto indietro | Riaprire l'uscita dopo il seek e lo svuotamento dei campioni precedenti |
| 7 | media | `native/vendor/librespot-connect/src/spirc.rs:1878`, `:2006`, `:1013` | Il secondo controllo della generazione arriva dopo che la risoluzione dell'URI ha modificato il contesto. Anche il caricamento revocato può arrivare a `notify()` | Soloist prende la riproduzione durante la risoluzione di una playlist. Il vecchio comando non avvia il player, ma può ancora pubblicare uno stato superato | Controllare la generazione prima di applicare il risultato e distinguere il caricamento annullato da quello riuscito (stesso punto di Opus N4) |
| 8 | media | `app/.../airpods/runtime/android/AirPodsAndroidRuntime.kt:1880` | La riconnessione anticipata viene dimenticata dopo 5 s | Android segnala già il nuovo collegamento, ma il vecchio socket termina dopo 6 s. Senza un altro evento i controlli restano scollegati | Al termine del vecchio collegamento rivalutare il profilo reale anche dopo la scadenza, con un solo tentativo |
| 9 | media | `app/.../airpods/runtime/android/AirPodsBootReceiver.kt:22`, `AirPodsAndroidRuntime.kt:591` | Il segnale di nuovo collegamento non è associato alla coppia che lo ha generato | La verifica degli AirPods A fallisce. Si collega l'altoparlante B mentre A resta collegata. L'evento di B può autorizzare una nuova sonda di A | Confrontare l'indirizzo dell'evento con la coppia individuata tramite il profilo, senza usarlo per scegliere la coppia |
| 10 | media | `app/.../ui/airpods/host/AirPodsHostComposition.kt:313`, `app/.../ui/SquareApp.kt:584` | Durante l'introduzione manca il recupero se il permesso torna prima dello stato `RESUMED` | Si apre AirPods dall'introduzione e si concede il permesso. Se la risposta arriva con l'attività ancora sospesa, la scoperta viene saltata | Conservare il consenso appena ricevuto e avviare la scoperta al successivo `RESUMED`, anche nella pagina manuale |
| 11 | media | `app/.../ui/player/PlayerState.kt:195` | I crediti aggregati vengono scartati per tutta la durata del brano se il nome coincide con quello precedente | Due canzoni consecutive dello stesso artista, seconda voce della coda senza artista. Anche quando arrivano nome e collegamento corretti, la riga può restare vuota | Verificare la provenienza dei metadati con l'identità del brano. Aggiungere due brani consecutivi dello stesso artista |
| 12 | bassa | `app/src/test/.../airpods/AirPodsRepositoryTest.kt:90` | Iterazione senza blocco su una lista sincronizzata (preesistente) | L'osservatore aggiunge un evento durante `any` o `single` e la suite può fallire con `ConcurrentModificationException` | Leggere una copia ottenuta sotto il blocco della lista |

## Merge

I due conflitti sono risolti correttamente.

| Controllo | Esito |
|---|---|
| `SettingsScreen.kt:333` | Identico ad AirPods. Sottotitolo solo per Soloist ed enum senza `summary` |
| `ReviewWrappedShareLifetimeTest.kt:225` | Identico ad AirPods. Fornisce uno stream nuovo e verifica che la miniatura venga aperta |
| `SoloistGuideSheet.kt:422` | Conservati «Inizia il collegamento», stati del pulsante e stile AirPods |
| Risorse | 15.024 definizioni XML controllate. Nessun doppione nello stesso insieme di sorgenti. `soloist_page_summary` una volta in ciascuna delle otto lingue |
| Risorse eliminate | Nessun riferimento residuo alle 18 stringhe eliminate. `audio_light_note` di Wear ha una definizione propria |
| Interruttore S2 | Debug e dev `.e4` includono il controllo. Release usa la costante `true` e una riga vuota, senza le risorse dell'interruttore. Registro completo solo nella debug `.e4` |
| Definizioni Kotlin e Java | Nessuna duplicazione nelle combinazioni debug, dev e release, con e senza scanner Soloist |

## Rischi indicati per la prova delle 14

Nessun errore statico che impedisca in generale l'avvio dell'app o di Soloist. Build consigliata: debug `.e4` con Soloist e firma abituale (la dev consente il confronto S2 ma non ha il registro completo).

Ordine consigliato: avvio, account, Soloist e playlist Spotify normale; lista interna di 30 brani dal 21 al 22 con le due posizioni di S2; caduta del WebSocket subito dopo Play; chiamata dopo un cambio di brano e durante gli 8 s di passaggio, con un salto durante il passaggio; Bluetooth spento e riacceso, riconnessione rapida, Stop durante la prima verifica e «Riattiva».

Il rischio maggiore è scambiare un problema di ripresa o di coda per un mancato avvio di Soloist: la playlist Spotify normale serve a distinguere i casi.
