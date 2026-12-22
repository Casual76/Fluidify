# REV-LETTORE-B2 · Seconda revisione della parte B, `39898fe0`

Copia con le tabelle complete e il testo delle prove: [REV-LETTORE-B2.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-LETTORE-B2.md)

Ho letto il codice, eseguito a parte `QueueOrder` e rifatto le unioni in una copia temporanea. Niente Gradle e niente telefono; nessuna unione è stata compilata.

## Giudizio: da correggere prima, ma manca poco

- **Prima di unire in `fluidify-4`:** correggere N-1, un difetto nuovo nato da B-14. Basta una riga.
- **Prima di unire con la riproduzione:** completare le istruzioni del capitolo 7 (N-2).
- Il resto può aspettare. L'unione con `fluidify-4` non ha conflitti.

## Che cosa blocca

### N-1 · media · Il brano appena messo fra i «Mi piace» sparisce dalla lista
- **Dove:** `ui/MainViewModel.kt:1158`.
- **Passi:** apri «Brani che ti piacciono», già vista altre volte. Mentre l'app la rilegge in silenzio, metti il cuore dal lettore a un brano che non è nella lista.
- **Che cosa si vede:** il brano compare in cima e dopo qualche secondo sparisce. Se riapri l'app entro sei ore, anche il cuore è vuoto, benché Spotify abbia il brano.
- **Perché:** la correzione rilegge la lista solo con `loading` o `loadingMore` veri, ma nella rilettura silenziosa sono falsi. La lettura vecchia finisce e scrive la lista di prima su schermo, memoria e telefono. Prima di B-14 veniva fermata e rifatta.
- **Rimedio:** aggiungere `|| playlistJob?.isActive == true` alla condizione.
- **Certezza:** certo dal codice, non eseguito.

### N-2 · alta, solo per l'unione con la riproduzione · Istruzioni del capitolo 7 incomplete
1. **I conflitti sono due, non uno.** C'è anche `DisplayedPlaybackQueue.kt`: in `move` servono insieme il controllo di B-1 e il loro `refusesEdits()`.
2. **Una prova smette di provare.** Se si toglie `WidgetNews` dal servizio, `aPlaceChosenElsewhereReachesTheCard` resta verde su una classe che nessuno usa. Se si toglie il file, non compila. Meglio tenerla e collegarla in `attachAirPodsPlayer`.
3. **Cambio di lettore.** Anche `attachAirPodsPlayer` deve aggiornare il widget saltando il confronto con `widgetKey`, o il tempo può restare quello di prima.
4. **B-20.** Leggere `NetworkWait.waiting` non basta: nessuno ridisegna il widget quando l'attesa comincia o finisce. Oggi le attese sono due, `NETWORK` e `SONG`.
5. **Fine del brano.** Manca il rimedio chiesto per B-5: fermare l'orologio in `followSong` (`NowPlayingWidget.kt:281`).

I punti 2, 4 e 5 del capitolo 7 (tasti, «fermo» prima di staccare, commento) sono giusti. **Certezza:** certo dal testo dei due rami.

## Che cosa può aspettare

| N. | Dove | Che cosa succede | Rimedio | Certezza |
|---|---|---|---|---|
| N-3 | `PlayerPanel.kt:531` | Nuovo da B-2. TalkBack, «Sposta su» sulla prima riga visibile: la riga esce dallo schermo e si perde il fuoco | Tenere ferma la lista solo se `reorder.isDragging` | certo dal codice, il fuoco da sentire |
| N-4 | `MainViewModel.kt:1144` | Nuovo da B-14. Cuore messo e tolto subito con rete lenta: il brano torna nella copia e al riavvio il cuore è pieno per sbaglio | Dopo `resolveTrack`, uscire se il brano non è più in `known` | certo dal codice, raro |
| N-5 | `MainViewModel.kt:1159` | Nuovo da B-14. Con i «Mi piace» scaricati e la lista aperta, il nuovo brano non si scarica finché non la riapri o riavvii l'app | `openPlaylist` se la lista è scaricata | certo dal codice |
| N-6 | `MainViewModel.kt:1105` | «Si ricontrolla quando torna la rete» si perde se l'app si chiude. Dopo 30 tentativi smette senza dirlo | Scrivere su disco i cuori in sospeso | certo dal codice |
| N-7 | `MediaBrowseTree.kt:86` | Sotto Android 13, «Casuale» e «Ripeti» in notifica e auto restano nella vecchia lingua | Ricalcolare le parole e ridisegnare i tasti | certo |
| N-8 | `SquareApplication.kt:197` | Da Android 13 il widget si ridisegna prima che il sistema cambi lingua, e in pausa può restare nella vecchia | `onConfigurationChanged` | probabile |
| N-9 | `MainViewModel.kt:1189` | Se la lista ha le date (letta con la chiave personale), il nuovo brano finisce ultimo in «Aggiunti di recente» | Mettere la data | certo, raro |

## I punti

| Esito | Voci |
|---|---|
| **Chiusi** | B-1, B-3, B-6, B-7 (resta N-6), B-8, B-9, B-10, B-13, B-15, B-16, B-18 (come dichiarato), B-19, riga comune |
| **B-2** | Chiuso col dito, resta N-3 per TalkBack |
| **Chiusi in parte** | B-11 (N-7), B-12 (N-8), B-14 (N-1, N-4, N-5, N-9) |
| **B-17, non fatto** | La spiegazione regge, per quello che so del codice di Android. Il widget si ridisegna tre volte al minuto a schermo acceso, mai in pausa |
| **B-4, B-5, B-20** | Rimandati: istruzioni da completare (N-2) |

**Riga comune:** il contratto è chiaro e basta alle altre pagine. Con `actions` vuoto, però, il «…» non fa niente e non lo dice: chi lo disegna deve controllarlo prima.

## Unioni

| Con | Conflitti di questo ramo |
|---|---|
| `fluidify-4` (`c9bde950`, orologio compreso) | nessuno |
| riproduzione (`13ac933c`) | due: `PlaybackService.kt` e `DisplayedPlaybackQueue.kt` |
| airpods (`56112010`) | nessuno |
| testi (`a24975a9`) | nessuno |

Nessuna frase o funzione tolta qui è ancora usata altrove. L'unico pezzo che si unisce senza conflitto ma non compila è `radioInsteadOfRepeat`, già previsto dal capitolo 7.

**Problemi degli altri rami:**
- `testi` + `airpods` ancora non può compilare: manca `airpods_feature_retry`.
- `fluidify-4` + riproduzione ha conflitti in `MediaBrowseTree.kt`, `PhoneWearBridge.kt` e negli otto `strings_rete.xml`.
- `fluidify-4` + testi ha conflitti negli otto `strings.xml` dell'orologio.

## Le prove

- `HeartTest` passa davvero da `MainViewModel.like` e cadrebbe se il difetto tornasse. Manca il caso N-1.
- Quelle di coda, volume, Jam, «precedente» e B-15 cadrebbero.
- Quella di B-10 vale **in parte**: collega da sé `WidgetNews`, non passa dal servizio.
- B-12 e il canale dell'accesso non hanno prova.
- Nel file c'è il testo delle prove per N-1 e N-3, e che cosa controllare dopo l'unione per N-2.

## Che cosa ho provato a rompere senza riuscirci

Le prime due voci le ho eseguite, le altre vengono dalla lettura.

- **Coda, 400 000 sequenze a caso** con brani che finiscono, aggiunte e copie: mai righe perse o doppie, mai niente sopra il brano in corso, schermo e lettore sempre uguali.
- **Due cambi di brano col dito giù:** la riga tiene i vicini, o si lascia se tocca a lei suonare.
- **Rilascio** nell'istante del cambio di brano, o fuori dalla lista.
- **`requestScrollToItem`:** non ferma lo scorrimento automatico e non azzera le animazioni. Le altezze delle righe quasi non cambiano, anche col testo grande.
- **`move` che rifiuta il brano in corso:** lo chiama solo la coda sullo schermo.
- **Tablet:** la lista non torna in cima mentre tieni una riga.
- **Cuore** su un altro brano o un altro account, tocco durante la rilettura, doppioni, ordine e conteggio.
- **Volume:** risposta vecchia in ritardo, rifiuto superato da una richiesta nuova, dispositivo che sparisce col dito giù.
- **Jam:** padrone e ospite, con e senza Soloist, e fine con la domanda aperta.
- **«Precedente»:** integrato, Soloist, file, altro dispositivo, e ultimo brano dell'account senza nessuno che suona.
- **Durate che arrivano dopo** nella coda di un altro dispositivo: nessun salto, il trascinamento continua.
- **Coda senza rete:** brano in corso, scaricati e file del telefono restano toccabili.

**Non ho potuto provare:** TalkBack vero, il momento in cui Android 13 e successivi cambiano lingua all'app, e la compilazione delle unioni.

---

**Orchestratore (22/12, 05:1x):** N-1 ricontrollato nel codice. Tutto rimandato all'autore; N-2 vale per l'unione con la riproduzione.
