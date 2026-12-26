# 3.0.2: la voce, dopo la revisione del telefono

Chiude i casi 1-7, 9 e 10 della revisione del telefono. L'unione è descritta in [UNIONE-302.md](UNIONE-302.md), che per la voce rimanda qui. Scritto senza compilare e senza eseguire le prove.

## La regola

Una ricerca a voce vale finché la persona non decide altro. Decidere altro vuol dire pausa, salto, spostamento nel brano, altra scelta, altra cassa, cuffie tolte, da qualunque strada, e conta quando il gesto arriva. Una telefonata non è una decisione. Un Play lo è solo per una cassa.

- La sessione risponde subito alle parole, con la coda che c'è, e la ricerca va avanti a parte (`MediaBrowseTree.lookFor`). Prima l'auto aspettava la ricerca, e i suoi comandi restavano in fila dietro: da lì venivano il contatore e quasi tutti i casi.
- Il Play di chi ha detto le parole è per il titolo, e non tocca la musica di prima (`SpokenRequest.plays`). Se il titolo non arriva, quel Play cade con lui.
- Il Play di chiunque altro, con la musica su questo telefono, fa partire subito quella che c'è. La ricerca resta in piedi: se il titolo arriva prende il suo posto e parte, se non arriva la musica continua (`SpokenRequest.pressed`). Così funziona anche un'auto che manda le parole da un'app e il Play da un'altra.
- Con la musica su un altro dispositivo quel Play è per la cassa, e il titolo si libera.
- Ogni altro gesto chiude la ricerca nel momento in cui arriva (`SpokenRequest.decided`). Quel che era stato chiesto prima delle parole e viene fatto dopo non conta (`SpokenRequest.Heard`).
- Con la musica su un altro dispositivo, o quando non si sa ancora dov'è, il titolo trovato aspetta un Play per 30 secondi. Poi si libera, e così alla chiusura del servizio. I 30 secondi si contano anche mentre il telefono dorme (`SpokenRequest.awaitPlay`).
- Se il titolo è arrivato prima di sapere dov'è la musica, e poi si scopre che è qui, vale il Play di chiunque, prima o dopo quel momento.
- Se Android nega l'audio, il titolo resta nella coda e l'auto lo dice: «La riproduzione non riesce a partire. Riprova, o apri Fluidify sul telefono».

| Che cosa succede | Risultato |
|---|---|
| Musica su una cassa, l'auto prepara un titolo e poi manda Play | Il titolo parte sul telefono |
| Stesso caso, ma il Play viene da un'altra strada | Alla cassa, e il titolo si libera |
| Musica su questo telefono, Play da un'altra strada mentre il titolo si cerca | Parte la musica che c'è, poi il titolo |
| Pausa, da qualunque parte, mentre il titolo si cerca o aspetta | La musica si ferma e il titolo cade |
| Si sposta la musica su un altro dispositivo, con un Play in fila dietro | Alla musica spostata, non al titolo |
| Il titolo aspetta da più di 30 secondi, poi Play | Alla musica che c'è |
| Il titolo non si trova, con il Play già dato da chi l'ha chiesto | Non parte niente |

| Strada | Dove si conta |
|---|---|
| App, notifica, auto, cuffie con i tasti | `MediaBrowseTree.onPlayerCommandRequest` |
| Widget, radio, playlist scelta | `MediaBrowseTree.widgetTransport`, `startRadioNow`, `selectionAsked` |
| App verso una cassa | `MainViewModel.setRemotePlaying`, i tre gesti in `SquareApp` |
| Orologio | `PhoneWearBridge.onCommand`, prima della fila |
| Cassa scelta | `PlaybackService.withOutputSelection` |
| Cuffie tolte, gesto delle AirPods, uscita dall'account | `PlaybackService` |

## Il primo piano su Android 15 e 16

Con l'app chiusa la voce fa la stessa strada di una playlist toccata in auto: la coda entra nel lettore, poi arriva il Play. In tutti e due i casi l'audio si chiede prima che il servizio sia in primo piano.

Letto nelle sorgenti di Android 16 (`HardeningEnforcer`, `AppOpsUidStateTracker`, `ActiveServices`): l'audio e il primo piano si concedono anche a un'app tenuta collegata da un'altra che è in primo piano. Android Auto, con l'auto collegata, dovrebbe esserlo sempre, e questo non dipende da quanto dura la ricerca. Nella prima versione di Android 15 la regola è più larga. Perciò la voce non ha un trattamento suo, e non c'è una notifica messa in anticipo. Mai provato su un'auto.

## Telefono e orologio

L'idea è la stessa di `WatchDecisions` sull'orologio, ma i conteggi sono due e separati: quello guarda la musica in arrivo al polso, questo un titolo chiesto a voce sul telefono. Fra i due passano solo i comandi di sempre. In tutti e due il gesto conta quando arriva, e una telefonata non è una decisione. C'è una differenza voluta: Avanti e Indietro chiudono la ricerca a voce, mentre sull'orologio non fermano la musica in arrivo, perché lì restano sulla stessa musica.

## Le altre correzioni

- **Comando dal polso dopo aver lasciato una cassa:** aspetta che l'account non la indichi più, nel tempo che gli resta. Se non succede, l'orologio risponde che non è confermato (`PhoneWearBridge.moved`). Se la musica lascia questo telefono non si aspetta: la Pausa vale subito qui, anche quando lo spostamento poi non arriva.
- **Cursore dal polso verso una cassa:** va dritto alla cassa che ha la musica, come i salti. Prima passava dal lettore, che per un momento conosce ancora quella lasciata. L'orologio ora sa se il comando è partito davvero.
- **Download in auto:** l'account si controlla una volta per richiesta e non per ogni brano. Al tocco si guarda solo il file di quel brano; se manca, si ripassano tutti (`onThePhone`, `DownloadStore.hasVanished`).
- **«Annulla» nella coda:** scade quando un'altra coda prende il posto di questa, non quando si cerca un titolo (`QueueSelection.queue`).
- **Schermata ricreata:** una ricerca già superata da una pausa non riparte (`MainActivity.wordsWaiting`).

## Limiti

- Se nessuna musica suona e nessuno tiene l'audio, Android non avvisa che le cuffie sono state tolte: il titolo in cerca può partire dall'altoparlante.
- Un gesto delle AirPods chiude sempre la ricerca, anche quando è un Play: qui non si sa quale gesto è. La musica parte comunque.
- Se dal polso si sposta la musica e prima che lo spostamento parta si dice un titolo, vince lo spostamento.
- Portata la musica al polso, l'orologio può mandare da sé una Pausa al telefono. Conta come quella della persona: un titolo chiesto in quell'istante cade.
- Se dal telefono la musica va a una cassa, una Pausa data dal polso prima che la cassa cominci ferma il telefono, non la cassa. Era già così.
- Su Android 12 Media3 può eseguire il Play della notifica un momento dopo averlo ricevuto, quando non si sa più di chi era. Se in quel momento arriva altro, può essere preso per il Play di chi ha detto il titolo.
- Il numero della coda cresce un attimo prima che la coda cambi (`resolvePlayback`). Se il cambio poi non arriva, «Annulla» scade lo stesso.
- Un assistente che dà le parole ad app chiusa e poi si scollega prima che il titolo sia pronto può lasciare Fluidify senza audio. Il titolo resta nella coda e il rifiuto si manda all'assistente, che però può non mostrarlo.
- Casuale, Ripeti e un brano scelto nella coda dal polso, subito dopo uno spostamento fra due casse, passano ancora dal lettore e possono andare a quella lasciata.
- La pausa automatica delle AirPods tolte dall'orecchio non è stata guardata: quel codice era fuori dal compito.
