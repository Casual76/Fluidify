# 3.0.2: la voce, dopo la revisione del telefono

Sostituisce, per la voce, quel che dice [UNIONE-302.md](UNIONE-302.md): le righe della tabella di `fuori-schermata` che ne parlano, la tabella «Chi decide dove va un Play» e il dubbio su Avanti e Indietro verso una cassa. Chiude i casi 1-7, 9 e 10 della revisione. Scritto senza compilare e senza eseguire le prove.

## La regola

Una ricerca a voce vale finché la persona non decide altro. Decidere altro vuol dire pausa, Play, salto, spostamento nel brano, altra scelta, altra cassa, cuffie tolte, da qualunque strada, e conta quando il gesto arriva. Una telefonata non è una decisione.

- La sessione risponde subito alle parole, con la coda che c'è, e la ricerca va avanti a parte (`MediaBrowseTree.lookFor`). Prima l'auto aspettava la ricerca, e i suoi comandi restavano in fila dietro: da lì venivano il contatore e quasi tutti i casi.
- Il Play di chi ha detto le parole è per il titolo, e non tocca la musica di prima (`SpokenRequest.plays`). Se il titolo non arriva, quel Play cade con lui.
- Ogni altro gesto chiude la ricerca nel momento in cui arriva (`SpokenRequest.decided`). Quel che era stato chiesto prima delle parole e viene fatto dopo non conta (`SpokenRequest.Heard`).
- Con la musica su un altro dispositivo, o quando non si sa ancora dov'è, il titolo trovato aspetta un Play per 30 secondi. Poi si libera, e così alla chiusura del servizio.

| Strada | Dove si conta |
|---|---|
| App, notifica, auto, cuffie con i tasti | `MediaBrowseTree.onPlayerCommandRequest` |
| Widget, radio, playlist scelta | `MediaBrowseTree.widgetTransport`, `startRadioNow`, `selectionAsked` |
| App verso una cassa | `MainViewModel.setRemotePlaying`, i tre gesti in `SquareApp` |
| Orologio | `PhoneWearBridge.onCommand`, prima della fila |
| Cassa scelta | `PlaybackService.withOutputSelection` |
| Cuffie tolte, gesto delle AirPods, uscita dall'account | `PlaybackService` |

## Le altre correzioni

- **Comando in fila dopo uno spostamento:** aspetta che l'account non indichi più la cassa di prima, nel tempo che gli resta. Se non succede, l'orologio risponde che non è confermato (`PhoneWearBridge.moved`).
- **Download in auto:** l'account si controlla una volta per richiesta e non per ogni brano. Al tocco si guarda solo il file di quel brano; se manca, si ripassano tutti (`onThePhone`, `DownloadStore.hasVanished`).
- **«Annulla» nella coda:** scade quando un'altra coda prende il posto di questa, non quando si cerca un titolo (`QueueSelection.queue`).
- **Schermata ricreata:** una ricerca già superata da una pausa non riparte (`MainActivity.wordsWaiting`).

## Limiti

- Se nessuna musica suona e nessuno tiene l'audio, Android non avvisa che le cuffie sono state tolte: il titolo in cerca può partire dall'altoparlante.
- Il Play di chi non ha detto le parole è una decisione. Se un'auto manda le parole da un'app e il Play da un'altra, il titolo cade e riparte la musica di prima.
- Se dal polso si sposta la musica e prima che lo spostamento parta si dice un titolo, vince lo spostamento.
- La pausa automatica delle AirPods tolte dall'orecchio non è stata guardata: quel codice era fuori dal compito.
