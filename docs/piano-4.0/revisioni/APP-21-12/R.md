# R · Riproduzione: Soloist, player integrato e passaggi fra i due

Codice letto: `t3/fluidify-4`, HEAD `f0cbd91d` (uguale a `0499f5c7`). Sola lettura: nessun Gradle, nessun telefono. I test in fondo sono **scritti ma non eseguiti**. Copia: [R.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/R.md)

## Le cose più importanti

1. **Il passaggio semplice fra i due player regge.** Stessa coda, stesso brano, stessa posizione; una chiamata o le cuffie staccate valgono per entrambi. I guai stanno ai bordi: file del telefono, video, orologio, rete che cambia.
2. **Due musiche insieme (R-1).** Con un file del telefono o un video davanti, un Play mandato dal PC fa suonare anche il player integrato, e la notifica comanda solo il file.
3. **Dall'orologio può non partire niente (R-2).** Se l'ultima cosa ascoltata era un file del telefono, una playlist scelta dall'orologio finisce al player dei file, che non sa aprirla. L'orologio riceve «fatto».
4. **Caricamento senza fine (R-3).** Col player integrato, se la rete manca abbastanza da esaurire i tentativi, il brano resta in caricamento anche quando la rete torna. Play non basta.
5. **Il widget resta fermo mentre suona Soloist (R-4).** È agganciato al solo player integrato. Era un difetto annotato, ma ora Soloist è il lettore principale.
6. **Rete che cambia con Soloist (R-5, R-6), da provare sul telefono per prima.** Soloist riceve gli indirizzi dei DNS solo all'avvio: uscendo di casa può restare con quelli del Wi-Fi. Dopo 8 secondi senza rete l'app lo abbandona anche se ha ancora musica in memoria. La prova prevista (B19) non risulta eseguita nei documenti.
7. **Scelte che si perdono senza avviso:** un brano toccato mentre Soloist si ricollega (R-7), la qualità cambiata mentre suona Soloist (R-8), «Passa al video» con Soloist davanti (R-10).

**Risposta alle tre domande**
- **Integrato da solo:** buono nell'uso normale, debole quando la rete sparisce a lungo.
- **Soloist da solo:** buono, debole sulla rete che cambia e sul canale che si rompe.
- **Il mix:** buono fra i due per i brani Spotify, debole quando c'è di mezzo un terzo player (file o video) o un comando che non passa dalla sessione.

## Chi decide

| Domanda | Chi decide | Dove |
|---|---|---|
| Chi suona una scelta nuova | `ensurePlayerFor`: file → player dei file; se Soloist può → Soloist; altrimenti integrato. Vale **solo** per le scelte passate dalla sessione | `PlaybackService.kt:1532`, chiamato da `MediaBrowseTree.kt:831` e `:893` |
| Se Soloist può suonare quel brano | `wantsSoloist`: pronto, account confermato, in linea, non è un file, e se è scaricato la scelta sui download | `SoloistLink.kt:442` |
| Spostare una coda già in corso | `updateSoloistOwned` | `PlaybackService.kt:1178` |
| Il cambio vero | `swapPlayerOwned`: l'integrato resta «parcheggiato» col motore acceso | `PlaybackService.kt:1779` |
| Quando si sente il cambio | prova silenziosa di Soloist (8 s), poi dissolvenza di 400 ms | `SoloistLink.kt:523-600` |
| Quanto si aspetta un calo di Soloist | 8 s | `SoloistConnect.kt:103-123` |
| Chi tiene l'audio di Android | un solo permesso per tutti i player dell'app | `AudioFocusController.kt:129` |

## Mappa degli eventi

«Uguale» = chi ascolta sente lo stesso risultato con i due player.

### Avvio e scelte

| Evento | Player integrato | Soloist | Chi decide | Uguale? |
|---|---|---|---|---|
| Avvio app | Coda di prima sullo schermo, in pausa, prima della rete | Parte dopo; se pronto prende la coda in pausa, senza suono | `restoreQueue` 2619; `updateSoloistOwned` 1178 | Sì |
| Play da playlist, album, artista, ricerca, brano singolo (app, auto, voce) | Lista intera dal brano scelto | Uguale; se la lista non è nel suo ordine viaggia brano per brano | `ensurePlayerFor` 1532 | Sì. No se Soloist si ricollega (R-7) |
| Le stesse scelte **dall'orologio** | Vanno al player che c'è | Idem | nessuno: `PhoneWearBridge.kt:870` | Sì fra i due; **no** con file o video davanti (R-2) |
| Radio (schermo) | Lista della stazione | Uguale | `ensurePlayerFor` | Sì |
| Radio (notifica, orologio) | Sul player che c'è | Idem | `MediaBrowseTree.kt:436` | Sì; **no** durante un video (R-2) |
| Play da un punto della coda | Salta alla riga | Salta alla riga; righe uguali distinte | il player davanti | Sì |
| File del telefono | Player dei file, integrato parcheggiato | Soloist chiuso | `ensurePlayerFor` | Sì, poi R-1 |
| Video | Passa al video e torna | **Il pulsante non fa nulla** | `videoSelection` 211 | **No** (R-10) |
| Podcast | L'app toglie le puntate dalle liste (`GatewayTracks.kt:18`) | La coda accetta anche le puntate (`SoloistQueue.kt:194`) | — | Dall'app non si scelgono; una puntata mandata dal PC non l'ho seguita fino in fondo |
| DJ | Lista di Spotify | Contesto DJ proprio | `SoloistDj` | Risultato simile, liste diverse |

### Durante l'ascolto

| Evento | Player integrato | Soloist | Chi decide | Uguale? |
|---|---|---|---|---|
| Brano dopo | Lo decide il motore, la schermata segue | Idem | il player davanti | Sì; con rete debole no (R-16) |
| Precedente | Da app e orologio: brano prima. Da notifica e cuffie: dopo 3 s ricomincia il brano | Uguale | `PlaybackTransport.kt`; comando generico di Media3 | Sì fra i due |
| Tanti salti in fila | Uniti, parte solo l'ultimo | Uguale, con numero di richiesta | `LibrespotPlayer` `settleSkip`; `SoloistPlayer` | Sì |
| Spostamento nel brano | Subito | Subito, con 2,5 s di tolleranza | il player davanti | Sì |
| Aggiunta in coda | Dopo il brano in corso | Uguale; passa all'altro player | `inheritManualQueue`, `saveHandover` 2751 | Sì. Con un file davanti: errore (R-24) |
| Casuale | Ordine deciso dall'app | Riceve lo stesso ordine | `stageHandover` | Sì |
| Smart Shuffle | Non c'è | C'è | Soloist | **No**: al ritorno si spegne anche il casuale (R-19) |
| Ripeti lista / uno | Sì | Sì, conservato | tutti e due | Sì |
| Dissolvenza | Secondi scelti nell'app | Non la usa; nelle playlist Mix usa la sua | impostazioni | **No**, detto nelle impostazioni |
| Senza pause | Sì | Sì, la fa Soloist | motore | Sì |
| Normalizzazione | Impostazione dell'app | Segue la stessa | già deciso | Sì |
| Equalizzatore | L'app non ne ha uno | Idem | sistema | Sì per l'app |
| Riduzione voce | Funziona | Nascosta | `PlayerScreen.kt:2700` | **No**, voluto (G-4) |
| Volume dai tasti | Volume del telefono | Volume del telefono, detto a Soloist | Android | Sì |
| Volume dal PC | Cambia un volume interno | Cambia il volume del telefono | `spirc.rs:2475`; `SoloistVolume` | **No** (R-11) |
| Timer a minuti | Sfuma in 6 s e si ferma | Si ferma di colpo | `PlaybackService.kt:289-307` | **No** (R-20) |
| Timer a fine brano | Si ferma alla fine | Uguale, tranne nelle playlist Mix | `PlaybackService.kt:543` | Probabile **no** (R-14) |
| Fine dell'ultimo brano | Autoplay o stop; con dissolvenza taglia la coda | Autoplay o stop | `spirc.rs:2265` | Quasi (R-21) |

### Interruzioni e uscite audio

| Evento | Player integrato | Soloist | Chi decide | Uguale? |
|---|---|---|---|---|
| Chiamata, sveglia | Pausa, poi riprende solo chi suonava | Uguale; anche a metà passaggio | `AudioFocusController` 200-228 | Sì |
| Altra app che prende l'audio | Pausa, non riparte da sola | Uguale | stesso | Sì |
| Navigatore | Abbassa | Abbassa | stesso | Sì |
| Cuffie staccate | Pausa, nessuna ripresa | Uguale | `AudioFocusController` 230 | Sì |
| Brano mandato dal PC, davanti c'è l'integrato o Soloist | Prende la musica e la coda | Uguale, è lo stesso telefono | `adoptRemoteQueue` 2104; `adoptExternalPlayback` | Sì |
| Brano mandato dal PC, davanti c'è **un file o un video** | **Suonano tutti e due** | Il file si ferma e passa a Soloist, senza sorveglianza (R-13) | nessuno; `PlaybackService.kt:1231` | **No** (R-1) |
| Musica mandata a un altro dispositivo | Schermata dell'altro, qui silenzio | Uguale | `RemoteConnect` | Sì |
| Jam | Legata all'account | Gestita da Soloist | `SpotifyJam` | Sì |

### Rete, guasti, impostazioni

| Evento | Player integrato | Soloist | Chi decide | Uguale? |
|---|---|---|---|---|
| Buco breve | Continua dalla memoria, riprova | Continua, 8 s di tolleranza | `SoloistPlaysGrace` | Sì |
| Buco lungo, brano non scaricato | Resta in caricamento | Dopo 8 s passa all'integrato, che non ha il brano | `PlaybackService.kt:1253` | Male in tutti e due (R-3, R-6) |
| Buco lungo, brano scaricato | Suona dal telefono | Passa all'integrato, stesso punto | stesso | Sì |
| Wi-Fi → dati | Si ricollega | DNS vecchi | `SoloistEngine.kt:743` | Probabile **no** (R-5) |
| Soloist muore | — | Riparte; al secondo guasto ravvicinato la coda va all'integrato | `SoloistCrashPolicy` | Sì, con un buco |
| Il canale con Soloist si rompe | — | La musica continua, comandi sospesi e riprova senza limite | `SoloistEngine.kt:1316` | — (R-7) |
| Soloist non parte | L'integrato continua | La prova muta scade | `SoloistLink.kt:564` | Sì |
| Soloist perde l'accesso | Prende la coda | Si spegne e **dimentica il collegamento** | `SoloistEngine.kt:1436` | R-17 |
| Aggiornamento o scadenza | Prende la coda se serve | Aspetta che la musica finisca; versione guasta → la precedente | `SoloistRenewal` | Sì |
| Spento dalle impostazioni a metà brano | Riparte da quel punto | Si ferma | `updateSoloistOwned` 1253 | Sì |
| Qualità cambiata a metà | Dal brano dopo, **solo se è davanti** | Quando la musica si ferma | `reconfigureEngine` 2243 | **No** (R-8) |
| Processo ucciso | Coda, posizione (±10 s) e modi tornano, in pausa | Uguale | `savePlayback` 2717 | Sì, meno qualche dato (R-22) |
| Scaricato con uno, suonato con l'altro | Suona la copia | Su Wi-Fi suona Soloist in streaming, altrimenti la copia | `canStreamDownload` | Sì, il file è uno solo |
| Ascolti contati da Spotify | Li manda lui | Li manda Soloist; l'integrato tace | `setSoloistOwns` | Mai doppi; spezzati (R-15) |

## Difetti

### Gravità alta

**R-1 · alta · `PlaybackService.kt:2105` e `:2151`, `LibrespotPlayer.kt:2803`** · Due musiche insieme.
- **Che cosa succede:** ascolti un MP3 del telefono. Dal PC scegli Fluidify come dispositivo, o premi Play su un brano con il telefono come dispositivo attivo. L'MP3 continua e sopra parte Spotify. La pausa della notifica ferma solo l'MP3.
- **Perché:** l'integrato è parcheggiato ma resta visibile su Connect (si nasconde solo con Soloist, `SoloistLink.kt:382`). Quando suona, chi dovrebbe adottare la musica esce subito con `librespot ?: return`. Il permesso audio è unico per l'app, quindi nessuno ferma l'altro.
- **Controllo contrario:** con due permessi Android fermerebbe il file. Qui è uno solo e i due vi si aggiungono.
- **Rimedio:** al «sta suonando» dell'integrato parcheggiato, passare a lui fermando file o video. In alternativa metterlo subito in pausa.
- **Sicurezza:** certo. Test T1.

**R-2 · alta · `PhoneWearBridge.kt:870` e `:884`, `MediaBrowseTree.kt:447`** · Scelta dall'orologio persa.
- **Che cosa succede:** ieri hai ascoltato un file del telefono. Oggi scegli una playlist dall'orologio: silenzio, e l'orologio dice che è andata bene. Lo stesso con «Aggiungi alla coda», e con «Radio» durante un video.
- **Perché:** il comando scrive sul player presente e non passa da `ensurePlayerFor`. Il player dei file riceve indirizzi `spotify:` che non sa aprire. Nel servizio nessuno ascolta l'errore, lo fa solo l'app aperta (`MainActivity.kt:545`). Col video resta accesa anche la modalità video.
- **Controllo contrario:** fra integrato e Soloist il guasto non c'è, perché `updateSoloistOwned` corregge dopo. Non corregge però un file o un video.
- **Rimedio:** chiamare prima `ensurePlayerFor(uri)` e rileggere il player della sessione. Rispondere «ok» solo a carico accettato.
- **Sicurezza:** certo. Test T2.

**R-3 · alta · `player.rs:1913` e `:2543`, `LibrespotPlayer.kt:2953`, `PlaybackService.kt:2281`** · Caricamento senza fine.
- **Che cosa succede:** in metropolitana parte un brano non scaricato. Torni in superficie, la rete c'è, il brano gira ancora. Pausa e Play non cambiano niente. Si sblocca saltando, spostando la barra o scegliendo di nuovo.
- **Perché:** finiti i tentativi il motore dice «non disponibile» ma resta nello stato «sto caricando». Play in quello stato mette solo un segno. Quando la sessione torna, nessuno ricarica il brano.
- **Controllo contrario:** se il dispositivo Connect è ancora vivo salta al brano dopo (R-16). Il blocco vale quando è caduto anche lui.
- **Rimedio:** al ritorno della sessione, se l'utente voleva la musica e il brano era «non disponibile», ricaricarlo dallo stesso punto. Lo stesso alla pressione di Play.
- **Sicurezza:** certo che nessuno ricarica; quanto spesso capita è da vedere sul telefono. Test T3.

**R-4 · alta · `PlaybackService.kt:464-511`** · Widget fermo con Soloist.
- **Che cosa succede:** suona Soloist, i brani cambiano, il widget mostra quello del momento del passaggio. Anche l'icona Play/Pausa resta indietro. Vale pure per file, video e dopo uscita e rientro nell'account.
- **Perché:** l'ascoltatore si aggiunge una volta sola al primo player, l'integrato. È anche l'unico punto che aggiorna il widget. Per lo stesso motivo i pulsanti casuale e ripeti di notifica e auto non seguono i cambi fatti altrove.
- **Nota:** già annotato in `S4-S5.md:103` come «fuori da Soloist». Lo riapro perché ora tocca l'uso di ogni giorno.
- **Rimedio:** spostare l'ascoltatore in `attachAirPodsPlayer()`, che gira a ogni cambio di player, e spingere subito lo stato nuovo.
- **Sicurezza:** certo. Test T4.

**R-5 · alta · `SoloistEngine.kt:743`, `SoloistRuntime.kt:166`** · Soloist resta con i DNS della rete vecchia.
- **Che cosa succede:** esci di casa con Soloist che suona. Il telefono passa ai dati, ma Soloist cerca i server di Spotify chiedendo al router di casa. La musica in memoria finisce e poi si ferma, anche se l'app vede la rete.
- **Perché:** il file con i DNS si scrive solo quando Soloist parte. Al cambio di rete `onNetwork` (`SoloistLink.kt:304`) controlla la qualità ma non riscrive il file. Il riavvio dopo un errore di rete si salta se l'account è già dentro (`SoloistEngine.kt:1232`).
- **Indizio nel codice:** `SoloistPolicy.kt`, sopra il riavvio per errori di rete, dice che Soloist partito senza rete «non entra più» perché non trova i server («CURL error: 6»), e per quello lo si riavvia. È lo stesso guasto, coperto solo prima dell'accesso.
- **Controllo contrario:** a musica ferma, se la qualità cambia fra Wi-Fi e dati, Soloist riparte e il file si aggiorna. Mentre suona no. DNS pubblici o connessioni ancora vive possono nascondere il guasto.
- **Rimedio:** riscrivere il file a ogni cambio di rete, con file temporaneo e rinomina. Se Soloist non lo rilegge, riavviarlo al primo «in caricamento» dopo il cambio.
- **Sicurezza:** certo che il file resta vecchio; **probabile** l'effetto, da vedere con la prova B19. Test T5.

**R-6 · alta · `PlaybackService.kt:1253-1262`, `SoloistConnect.kt:123`** · Galleria di più di 8 secondi.
- **Che cosa succede:** Soloist suona un brano non scaricato e si entra in galleria. Dopo 8 s senza rete l'app passa all'integrato, che quel brano non ce l'ha. La musica si ferma anche se Soloist ne aveva ancora in memoria, e si può finire in R-3.
- **Perché:** «senza rete» basta da solo per lasciare Soloist. Non si guarda se il suono arriva né se il brano è sul telefono.
- **Nota:** il ritorno all'integrato fuori rete è previsto (prova 8 di S4-S5), ma pensato per i brani scaricati.
- **Rimedio:** con un brano non scaricato restare su Soloist finché arriva suono, e cambiare solo se il brano corrente è scaricato.
- **Sicurezza:** certo il passaggio; quanta memoria abbia Soloist è da vedere sul telefono.

### Gravità media

**R-7 · media · `SoloistPlayer.kt:1525-1529`, `MainActivity.kt:605`, `SoloistEngine.kt:1316`** · Tocco perso durante la riconnessione.
- **Che cosa succede:** mentre il canale con Soloist si ricollega, toccare un brano non fa nulla, anche se è scaricato o è un file. C'è solo il badge «comandi sospesi».
- **Perché:** i comandi non sono disponibili, Android li scarta in silenzio e l'app non controlla. Le attese crescono fino a 30 s senza un limite totale, e nessuno riavvia Soloist.
- **Rimedio:** tenere l'ultima scelta e mandarla alla ripresa; file e scaricati passino subito al loro player; dopo circa 15 s riavviare Soloist.
- **Sicurezza:** certo; la frequenza è da vedere. Test T6.

**R-8 · media · `PlaybackService.kt:2244`** · Qualità o dissolvenza cambiate e non applicate.
- **Che cosa succede:** cambi qualità mentre suona Soloist, un file o un video. Le Impostazioni mostrano la scelta nuova, l'integrato tiene la vecchia fino al riavvio. Esempio: scegli 320, poi un brano torna all'integrato e suona ancora a 160.
- **Perché:** la funzione esce se l'integrato non è davanti, ma al motore basta essere acceso.
- **Rimedio:** togliere `librespot == null` dal controllo.
- **Sicurezza:** certo. Test T7.

**R-9 · media · `PlaybackService.kt:1622-1645` e `:1489`** · Fine del video sull'ultimo brano.
- **Che cosa succede:** il brano riparte in audio dal punto in cui eri passato al video. Con «ripeti uno» va invece al brano dopo.
- **Perché:** a fine video si chiede sempre «brano dopo»; se non c'è, il salto non fa nulla ma Play resta.
- **Rimedio:** trattare la fine del video come la fine del brano.
- **Sicurezza:** certo.

**R-10 · media · `PlaybackService.kt:211`, `:1412`; `PlayerScreen.kt:1126` e `:1100`** · «Passa al video» morto con Soloist.
- **Che cosa succede:** il pulsante si vede ma non fa niente e non dice niente.
- **Perché:** la selezione è vuota se il player non è l'integrato. S4-S5 prevede il passaggio Soloist → video.
- **Rimedio:** accettare anche Soloist, o nascondere il pulsante finché non si può.
- **Sicurezza:** certo. Test T8.

**R-11 · media · `spirc.rs:2475`, `engine.rs:1033` e `:2081`** · Volume dal PC diverso fra i due.
- **Che cosa succede:** abbassi il volume del telefono dal PC. Con l'integrato la musica cala ma il cursore del telefono no, e a ogni ricollegamento torna al 100% di colpo. Con Soloist si muove il volume vero.
- **Rimedio:** inoltrare il volume dell'integrato al volume del telefono, col limite di salita già usato per Soloist.
- **Sicurezza:** certo.

**R-12 · media · `DownloadQueue.kt:404`, `DownloadStore.kt:893`** · Download dati per falliti su rete ballerina.
- **Che cosa succede:** scarichi una playlist, alcuni brani finiscono «non riusciti» e restano così finché non premi «Riprova».
- **Perché:** gli errori di rete («CDN request failed», «metadata failed», «the CDN did not answer in time») contano come colpa del brano, e dopo 5 tentativi viene lasciato.
- **Rimedio:** trattarli come attesa di rete, dando al brano solo i rifiuti definitivi.
- **Sicurezza:** certo. Test T9.

**R-13 · media · `PlaybackService.kt:1886`** · Da un file del telefono a Soloist manca la rete di sicurezza.
- **Che cosa succede:** se Soloist non dà suono, nessuno torna all'integrato dopo 30 s. Dall'integrato a Soloist invece succede. Non si eredita neppure la coda aggiunta a mano.
- **Rimedio:** usare la stessa chiamata completa di `onSoloistFront`.
- **Sicurezza:** certo il codice, probabile l'effetto.

**R-14 · media · `PlaybackService.kt:551` e `:3124`** · Timer «a fine brano» in una playlist Mix con Soloist.
- **Che cosa succede:** la musica può continuare.
- **Perché:** il cambio vale come fine solo negli ultimi 2,5 s; una transizione più lunga sembra un salto.
- **Rimedio:** farsi dire da Soloist se il cambio è naturale.
- **Sicurezza:** probabile, da vedere.

**R-15 · media · `ListeningRecorder.kt:73`** · Ascolto spezzato.
- **Che cosa succede:** un brano cominciato con un player e finito con l'altro diventa due ascolti brevi nella cronologia, e nessuno dei due può arrivare alla soglia. Le statistiche perdono l'ascolto. Anche a Spotify ne arrivano due parziali.
- **Rimedio:** durante un passaggio con lo stesso brano, continuare lo stesso ascolto.
- **Sicurezza:** certo per la cronologia dell'app.

**R-16 · media · `spirc.rs:1328`** · Coda che scorre da sola con rete molto debole.
- **Che cosa succede:** se la sessione è viva, l'integrato prova un brano per circa 6 s, lo segna non disponibile e salta.
- **Rimedio:** se fallisce anche il secondo brano di fila, fermarsi e aspettare la rete.
- **Sicurezza:** probabile.

**R-17 · media · `SoloistEngine.kt:1445` e `:1672`** · Collegamento dimenticato al primo segnale.
- **Che cosa succede:** un solo «non sei dentro» detto da Soloist cancella subito il collegamento e i suoi dati: va rifatto dal PC. Se Soloist lo dicesse per un calo passeggero, si perderebbe senza motivo.
- **Rimedio:** prima un riavvio, poi dimenticare se lo ripete.
- **Sicurezza:** certo il codice; non so se Soloist lo dica mai a torto.

**R-18 · media · nessun `onPlayerError` nel servizio (solo `MainActivity.kt:545`)** · Un file rotto ferma tutto.
- **Che cosa succede:** un file del telefono cancellato o illeggibile ferma tutta la coda dei file. Ad app chiusa non c'è spiegazione.
- **Rimedio:** passare al file dopo, con un limite di errori di fila.
- **Sicurezza:** certo.

### Gravità bassa

| Id | Dove | Che cosa succede | Rimedio | Sicurezza |
|---|---|---|---|---|
| R-19 | `PlaybackService.kt:2768` | Da Smart Shuffle all'integrato il casuale si spegne senza dirlo | Conservare il modo «casuale» | certo |
| R-20 | `PlaybackService.kt:289-300` | Timer a minuti: con Soloist stop di colpo, con l'integrato sfuma | Sfumare sull'uscita di Soloist | certo |
| R-21 | `player.rs:2175-2183`, `spirc.rs:2265`, `:1795` | Con dissolvenza, l'ultimo brano senza autoplay perde gli ultimi secondi | Senza un brano dopo, lasciarlo finire | certo |
| R-22 | `PlaybackService.kt:2751`, `:2790`, `:2940-2958` | Dopo un riavvio o il ritorno da Soloist sparisce il segno «E»; «Vai all'album» chiede la rete; i file perdono l'album | Portare `albumUri`, `explicit`, `album` | certo |
| R-23 | `PlaybackService.kt:2488` | Se il motore non si avvia, Play resta in caricamento senza messaggio | Dire l'errore e fermarsi | certo, raro |
| R-24 | `MediaBrowseTree` `addToQueue` | «Aggiungi in coda» di un brano Spotify mentre suona un file: errore generico | Spiegarlo o chiedere di cambiare | certo |
| R-25 | `PlaybackService.kt:2717` e `:2693` | La coda intera si salva sul filo principale a ogni evento e ogni 10 s: possibili scatti con migliaia di brani | Preparare il testo fuori dal filo principale; fra un cambio e l'altro salvare solo la posizione | certo il lavoro, da misurare |
| R-26 | `PlaybackService.kt:1682` | A ogni rientro nell'account si aggiunge un ascoltatore del riverbero mai tolto | Spostarlo in `onCreate` | certo |

## Miglioramenti

1. **Un solo ingresso per tutte le scelte.** App, orologio, radio e Connect chiamano la stessa funzione, che sceglie il player e poi carica. Chiude R-1, R-2 e R-13 alla radice. Costo: medio.
2. **Un guardiano «dovrebbe suonare ma tace».** Se Play è voluto e per 15 s non esce suono, l'app ricarica o cambia player e lo dice. Copre R-3, R-5, R-13 e i casi non previsti. Costo: medio; serve attenzione a chiamate e reti lente.
3. **Una prova automatica della mappa.** Stessa sequenza di eventi sui due player finti, confrontando brano, posizione, modi e chi suona. Costo: medio, ma `PlaybackServiceReviewTest` ha già i pezzi.

## Scelte di gusto (per Alessio)

- **G-1 · Lossless fuori casa.** Oggi, uscendo dal Wi-Fi, Soloist resta in lossless fino alla prima pausa: con una coda lunga può pesare circa 600 MB l'ora. a) Lasciare così. b) Riavviare Soloist fra due brani, con un secondo di silenzio. c) Lasciare così ma avvisare.
- **G-2 · Rete assente e brano non scaricato.** a) Aspettare in silenzio e riprendere da soli. b) Saltare al prossimo brano scaricato. c) Fermarsi con «Manca la rete».
- **G-3 · Video con Soloist.** a) Passaggio completo come con l'integrato. b) Pulsante nascosto. c) Pulsante con spiegazione.
- **G-4 · Riduzione voce.** Con Soloist sparisce, poi torna attiva su un brano scaricato. a) Lasciare così. b) Spegnerla passando a Soloist. c) Tenerla visibile, con l'offerta di usare l'integrato.

## A posto: che cosa ho provato a rompere

Prove fatte seguendo il codice, non su un telefono.

- **Chiamata** durante l'ascolto, la prova muta e la pulizia della prova: riprende uno solo. Cuffie staccate a metà passaggio: si fermano tutti e due, senza riprese.
- **Pausa voluta** seguita da eventi in ritardo del motore, di Android o di una prova abbandonata: nessuna ripartenza trovata.
- **Salti rapidi**, Play e pausa in fila, salto da fermi: vale l'ultimo comando. Fine brano annunciata due volte: conta una volta.
- **Prova muta di Soloist** con brano sbagliato, suono del brano precedente, risposta tardiva, cambio coda nel mezzo: scartata.
- **Passaggio** in pausa, con casuale, ripeti, righe doppie, coda a mano: ordine e punto conservati nei due sensi.
- **Soloist** che esce due volte in 30 s, build guasta, scaduta, di un altro account, spento da lontano: si torna all'integrato.
- **Play tardivo** mentre la musica è su un altro dispositivo: rifiutato. Telefono mostrato due volte nell'elenco: no.
- **Ascolti a Spotify** doppi durante il passaggio, fuori rete, dopo un'uscita improvvisa: tenuti e mandati una volta.
- **Download** interrotto, ripreso, annullato, cambio di account a metà, file finito senza scheda: coerente. Un solo file, usato dai due player.
- **Widget, orologio, Jam** con comando arrivato dopo un cambio di account: rifiutato.
- **Trasferimento telefono ↔ orologio** con risposta persa o tardiva: aspetta la conferma, niente doppio suono.
- **Qualità mostrata con Soloist**: «FLAC» solo se provato dal registro o dai campioni. Per l'integrato vedi R-8.

## File letti

**Per intero** (i commenti lunghi scorsi)
- **`core/playback`:** LibrespotPlayer, PlayQueue, AudioFocusController, NativeQueueOccurrence, QueueItems, LibrespotConnect, BandwidthWatch, PlaybackOccurrence, AudioEffects, KeyRefusalNotes.
- **`core/data` e `core/download`:** RemoteConnect, SpotifyNetworkPolicy, ConnectCommandLease, DownloadEvents.
- **`app/playback`:** PlaybackService, SoloistLink, SoloistFront, AudioOutput, ListeningRecorder, LocalPlayerFactory, OfflineMode, SleepTimer, KeepPlayingOnClose, PlaybackIdleShutdown, PlaybackConnectionGate, I05PlaybackOwnership, I06PlaybackIntents, I06PlaybackIngress, I06LeasedController, PlaybackTransport, PlaybackQueueTiming, DisplayedPlaybackQueue, NativeDownloadSourceOwner, ColdMediaButtonReceiver, BrowseOccurrence, PlayerReverb, SpotifyMediaDataSource, MediaBrowseTree, AirPodsExoOutput, AudioLightProcessor, BungeeAudioProcessor, Stretcher, PlaybackAirPodsMediaBridge, WatchAwareNotificationProvider.
- **`soloist`:** Soloist, SoloistPlayer, SoloistEngine, SoloistQueue, SoloistQueuePlan, SoloistPolicy, SoloistSwitch, SoloistConnect, SoloistQuality, SoloistBrake, SoloistMessages, SoloistExtras, SoloistNetwork, SoloistPlaybackCache, SoloistSocket, SoloistProcess, SoloistAudio, SoloistOutput, SoloistDownload, SoloistPcm, SoloistRenewal, SoloistRuntime, SoloistScreens, SoloistKey, ZeroConf.
- **Download, file, video, Jam, DJ:** DownloadPump, AccountNativeTransfer, DownloadQueue, DownloadService, SpotifyVideoMode, SpotifyVideo, LocalLibrary, SpotifyJam, SoloistDj, QualityStore, PlaybackStore.
- **Comandi da fuori:** NowPlayingWidget, PhoneWearBridge, WearRpcHandler, ConnectVolume, WatchFileServer.
- **Orologio:** ActivePlayback, PhonePlaybackPriority, PhoneRemote, LocalControls, WatchPlaybackService, WatchEngine, WearAudioOutput, OutputRouter, MirrorNowPlaying.
- **Rust:** `engine.rs` (senza i suoi test), `downloads.rs`, `events.rs`, `remote.rs`, `sink.rs`, `inactive_rules.rs`, `recovery_policy.rs`.

**In parte**
- DownloadStore (fino a circa riga 830), ListeningHistory (solo il campionatore), MediaWidgetUpdater, ConnectRouteProvider, WatchTransferService, NetworkBroker.
- `release_rules.rs`, `spirc.rs` (230-2624), `player.rs` (tutto il ciclo di riproduzione).
- MainViewModel (520-835, 1629-1705, 2385-2440, 3225-3630), MainActivity (215-262, 440-690), SquareApp, PlayerScreen e SettingsScreen (solo le parti di riproduzione).

**Non letti**
- SoloistWords, SoloistLog, SoloistFullLog, SoloistDiagnostics; CentreExtractor, ReverbTuning.
- NativeBridge (solo i nomi usati), NativeAudioSink, DownloadExtras.
- `ffi.rs`, `catalog.rs`, `collection.rs`, `playlists.rs`, `pathfinder.rs`.
- WatchAuth, download dell'orologio, I12CommandDelivery; JamSection; il resto di MainViewModel; i sorgenti C del runtime di Soloist.

**Un difetto che stia solo lì non l'avrei visto**: penso soprattutto alla lettura del registro di Soloist (`SoloistLog`) e a `ffi.rs`.

**Documenti, dopo il codice:** S4-S5, S6-S7, DOWNLOAD-LOSSLESS, AUDIO-20-12, SOLOIST8 (quasi tutto), DEBITO, soloist.it, PIANO-SOLOIST (340-520).

**Copia comune:** alle 21:28 di stasera sono comparse immagini modificate in `app/screenshots` e `wear/screenshots`. Ci sono anche tre file di prova nuovi, `Revisione2112*.kt`, in `app/src/test`. Non sono miei. I file Kotlin e Rust già seguiti da git sono invariati.

## Testi dei test

Non eseguiti né compilati. T1, T3, T4, T7 e T8 vanno in `PlaybackServiceReviewTest`, che ha già `service`, `local`, `link`, `choose()`, `startTrial()`, `confirmTrack()`, `writeAudio()`.

```kotlin
private fun fileInFront(): androidx.media3.exoplayer.ExoPlayer {
    val kind = PlaybackService::class.java.declaredClasses.first { it.simpleName == "PlayerKind" }
        .enumConstants!!.first { it.toString() == "LOCAL" }
    val raw = androidx.media3.exoplayer.ExoPlayer.Builder(context).build()
    val file = object : androidx.media3.exoplayer.ExoPlayer by raw { override fun prepare() = Unit }
    file.setMediaItem(MediaItem.Builder().setMediaId("local:track:7").setUri("local:track:7").build())
    ReflectionHelpers.setField(service, "parkedSpotify", local)
    ReflectionHelpers.setField(service, "librespot", null)
    ReflectionHelpers.setField(service, "player", file)
    ReflectionHelpers.setField(service, "playerKind", kind)
    return file
}

// T1 · R-1. Serve che bindAccountCallbacks(local, …) sia chiamato, come in buildSpotifyPlayer.
@Test fun musicSentFromThePcNeverSoundsOverALocalFile() {
    choose()
    val file = fileInFront()
    file.playWhenReady = true
    local.onEvent("playing", tracks[1].uri, 0L)
    main.idle()
    assertFalse("two players at once", file.playWhenReady && local.isLocalPlaybackRequested)
}

// T3 · R-3.
@Test fun playAfterAFailedLoadAsksForTheSongAgain() {
    choose(); local.play(); main.idle()
    val uri = local.currentMediaItem!!.mediaId
    local.onEvent("loading", uri, 0L)
    local.onEvent("unavailable", uri, 0L)
    main.idle()
    val before = loads
    local.pause(); local.play(); main.idle()
    assertEquals("a bare play leaves the engine loading for ever", before + 1, loads)
}

// T4 · R-4. Prima va estratto da onCreate il listener, per esempio in followFrontPlayer(),
// chiamato da attachAirPodsPlayer().
@Test fun theWidgetFollowsSoloist() {
    val request = startTrial()
    confirmTrack(request.uris[request.index]); writeAudio()
    assertTrue(front is SoloistPlayer)
    confirmTrack(request.uris[request.index + 1])
    val bridge = dev.lelonio.square.widget.media.NowPlayingWidgetBridge
    val drawn = ReflectionHelpers.getField<Any>(bridge, "last")
    assertEquals(front.currentMediaItem!!.mediaId, ReflectionHelpers.getField<String>(drawn, "mediaId"))
}

// T7 · R-8. Oggi la riga di registro non esce, perché la funzione torna subito.
@Test fun aQualityChosenBehindAnotherPlayerReachesTheEngine() {
    fileInFront()
    ReflectionHelpers.setField(service, "engineStarted", true)
    ReflectionHelpers.callInstanceMethod<Unit>(service, "reconfigureEngine",
        ReflectionHelpers.ClassParameter.from(String::class.java, "quality"))
    assertTrue(org.robolectric.shadows.ShadowLog.getLogsForTag("PlaybackService")
        .any { it.msg.startsWith("quality: quality changed") })
}

// T8 · R-10. Se si sceglie di nascondere il pulsante, il test va invece sulla sua visibilità.
@Test fun aSongOnSoloistCanBeWatched() {
    val request = startTrial()
    confirmTrack(request.uris[request.index]); writeAudio()
    assertTrue(front is SoloistPlayer)
    assertNotNull(ReflectionHelpers.callInstanceMethod<Any?>(service, "videoSelection"))
}
```

```kotlin
// T2 · R-2, traccia. Il ponte oggi non si prova da solo: estrarre
// suspend fun playContext(ensure: suspend (String?) -> Unit, live: () -> Player, items, start)
@Test fun aWatchSelectionChoosesThePlayerFirst() = runTest {
    val file = recordingPlayer(); val spotify = recordingPlayer()
    var front = file
    playContext(ensure = { front = spotify }, live = { front }, items = spotifyItems, start = 0)
    assertEquals(0, file.setMediaItemsCalls)
    assertEquals(1, spotify.setMediaItemsCalls)
}

// T5 · R-5, in SoloistEngineTest: l'host di prova conta le chiamate a writeResolver().
@Test fun aNetworkChangeRewritesTheNameServers() {
    val s = setup(listOf(running to 0), holding = true)
    try {
        s.engine.start()
        waitFor("running") { s.engine.status.value.running }
        val before = s.host.resolverWrites
        s.engine.checkQuality() // quello che SoloistLink.onNetwork chiama oggi
        assertEquals(before + 1, s.host.resolverWrites)
    } finally { s.engine.stop() }
}

// T6 · R-7, in SoloistLostListPlayerTest.
@Test fun aSongChosenWhileReconnectingPlaysOnceBack() {
    Rig(withFocus = false).use { r ->
        r.pausedOnTheSecond()
        r.disconnect()
        val before = r.plays.size
        r.player.setMediaItems(listOf(MediaItem.Builder().setMediaId("spotify:track:chosen").build()))
        r.player.prepare(); r.player.play()
        r.reconnect(); r.settle()
        assertEquals(before + 1, r.plays.size)
        assertEquals(listOf("spotify:track:chosen"), r.plays.last().uris)
    }
}

// T9 · R-12, traccia in ManualOfflineDownloadQueueTest: il trasferimento fallisce sempre così.
@Test fun aBadNetworkIsNotTheSongsFault() = runTest {
    // DownloadQueue(…, { _, _ -> error("CDN request failed: connection reset") }, …)
    repeat(6) { queue.wake(); advanceTimeBy(10 * 60_000); runCurrent() }
    assertEquals("still waiting, not given up", listOf(track.uri), store.pending())
}
```

**Prove sul telefono, in ordine di utilità**
1. Soloist in Wi-Fi, spegnere il Wi-Fi a metà brano e ascoltare 5 minuti (R-5).
2. Soloist, modalità aereo per 30 s su un brano non scaricato, poi rete di nuovo (R-6, R-3).
3. MP3 del telefono che suona, poi Play dal PC verso Fluidify (R-1).
4. MP3 ascoltato e messo in pausa, poi una playlist dall'orologio (R-2).
5. Playlist Mix con il timer «a fine brano» (R-14).

---

## Verifica dell'orchestratore (21/12, sera)

Riletti nel codice e confermati: R-1, R-2, R-4, R-5 (il file dei DNS si scrive in un punto solo, all'avvio), R-6, R-8,
R-10. Alessio racconta proprio quello che descrivono R-5 e R-6: uscendo di casa la rete manca per poco, la musica si
interrompe e riparte non lossless, senza passare alla copia scaricata. Vedi [DECISIONI](DECISIONI.md).

Si corregge tutto sul ramo `t3/fluidify-riproduzione-21-12`. G-4 (riduzione voce con Soloist) resta com'è.
