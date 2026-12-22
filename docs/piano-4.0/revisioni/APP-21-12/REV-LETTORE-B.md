# REV-LETTORE-B · Cuore, coda, volume, Jam, widget, notifiche

Revisione indipendente di `t3/fluidify-lettore-21-12` fino a `09e4b6f4`, base `52f60cfa`. Solo lettura, niente Gradle, niente telefono. Ho letto il codice, fatto girare a parte la classe `QueueOrder` (compilata fuori dal progetto) e simulato le unioni in una copia temporanea.

Copia: [REV-LETTORE-B.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-LETTORE-B.md)

## Giudizio: pronto con ritocchi, da fare prima di unire

La direzione è giusta e quasi tutto funziona. Sei cose vanno corrette prima, con rimedi di poche righe:

1. **Coda:** se tieni in mano il brano successivo quando quello in corso finisce, al rilascio si saltano dei brani e la musica può finire lì (B-1).
2. **Coda:** portare un brano verso l'alto con lo scorrimento automatico si interrompe alla prima riga (B-2).
3. **Jam:** se Soloist non suona più qui, «Chiudi la Jam» non fa niente. È un difetto nuovo (B-3).
4. **Widget dopo l'unione con la riproduzione:** le istruzioni del capitolo 7 non bastano. Il tempo resta sbagliato dopo uno spostamento e continua a contare quando chiudi l'app (B-4, B-5).
5. **Widget:** «precedente» sul primo brano è ancora spento con il lettore integrato, cioè nel caso normale (B-6).
6. **Cuore:** se la connessione cade durante il tocco, si svuota senza dire niente (B-7).

*File.* `P/` = `app/src/main/java/dev/lelonio/square/ui/player/`; `A/` = `app/src/main/java/dev/lelonio/square/`.

## Difetti

### B-1 · alta · La coda perde brani se il brano in mano diventa quello in corso
- **Dove:** `P/QueueOrder.kt:69-83` e `94-101`; nessun controllo in `move` di `A/playback/DisplayedPlaybackQueue.kt`.
- **Passi:** coda «in corso, A, B, C, D». Prendi A dalla maniglia e portalo in fondo. Prima che tu lo lasci il brano finisce e parte A.
- **Che cosa si vede:** A si posa sotto gli altri mentre suona. B, C e D finiscono prima di A, quindi non suonano più, e dopo A la musica si ferma. Spostandolo di una sola riga si perde un brano.
- **Perché:** la riga in mano tiene i suoi vicini anche quando è diventata il brano in corso, e `coerceAtLeast(fixed)` la mette per forza sotto un'altra. La maniglia si spegne, il gesto finisce da solo e parte la mossa.
- **Provato con il codice vero:** `drop` chiede `(0, 1)` nel primo caso e `(0, 3)` nel secondo, con la coda che diventa «B, C, D, A».
- **Il rapporto dice il contrario** («niente finisce sopra il brano in corso»): la sua prova tiene in mano un altro brano.
- **Rimedio:** in `follow`, `shown` e `drop`, se la riga in mano è fra le prime `fixed`, lasciarla andare senza mossa. In più `move` dovrebbe rifiutare di spostare il brano in corso, come fa già `remove`.
- **Certezza:** certo.

### B-2 · alta · Trascinare verso l'alto con la lista che scorre si interrompe
- **Dove:** `P/PlayerPanel.kt:441-451`; la causa è in `FluidReorderable.kt` dell'engine (nessun uso di `requestScrollToItem`).
- **Passi:** coda lunga, scorri giù, prendi un brano e portalo verso il bordo alto.
- **Che cosa si vede:** appena passa la prima riga visibile, la riga sparisce sopra il bordo e si posa lì, col dito ancora giù. Prendendo invece la prima riga visibile e scendendo, la lista le corre dietro e il brano scappa di molti posti.
- **Perché:** la lista di Compose resta ancorata alla prima riga visibile. Quando quella viene scambiata la lista la segue, la riga in mano esce dallo schermo e l'engine la dà per persa. Ho controllato che l'ancoraggio c'è nella libreria usata (foundation 1.11.4); da quanto ricordo, anche l'esempio di riordino di Google gestisce questo caso.
- **Vicino alla cima della coda non succede**, perché lì la prima riga è il brano in corso. Le prove non fanno mai scorrere la lista.
- **Rimedio:** in `onMove`, se `from` o `to` è la prima riga visibile, chiamare `listState.requestScrollToItem` con indice e scostamento attuali. Poi richiesta all'engine.
- **Certezza:** certo dal codice, non eseguito. Prova in fondo.

### B-3 · alta · «Chiudi la Jam» muto quando Soloist non suona più qui (difetto nuovo)
- **Dove:** `P/JamSection.kt:175` e `202`.
- **Passi:** apri una Jam, poi passa a un file del telefono, al video o al lettore integrato. Dispositivi → «Chiudi la Jam».
- **Che cosa si vede:** niente. Prima si chiudeva.
- **Perché:** il tasto mette solo `ending = true`, e la domanda compare solo nello stato `HOSTING`. In quel momento lo stato è `WITHOUT_SOLOIST`, che esiste proprio per lasciare l'uscita. La domanda può poi comparire da sola quando Soloist torna.
- **Rimedio:** condizione `ending && session?.ownedByMe == true`, e azzerare `ending` quando la sessione cambia.
- **Certezza:** certo.

### B-4 · alta, solo dopo l'unione · Le istruzioni del capitolo 7 lasciano sbagliato il tempo del widget
- **Dove:** `PlaybackService.kt:102-111` nel ramo della riproduzione.
- **Perché:** là `pushWidget()` esce subito se non cambiano brano, titolo, copertina, stato, avanti e indietro. Posizione e durata non sono in quell'elenco, quindi aggiungere `onPositionDiscontinuity { pushWidget() }` non serve.
- **Che cosa si vede:**
  - ti sposti nel brano in pausa, o con un lettore che non passa da «caricamento»: il tempo resta quello di prima;
  - con Ripeti uno, o due copie di fila dello stesso brano, dal secondo giro il widget scrive «03:20 / 03:02», poi «06:10 / 03:02».
- **Rimedio:** un `pushWidget(force = true)` per gli spostamenti e per ogni `onMediaItemTransition`, e la durata nell'elenco.
- **Certezza:** certo dal codice delle due versioni.

### B-5 · alta, solo dopo l'unione · Chiudi l'app e il widget continua a contare
- **Dove:** `onTaskRemoved` in `PlaybackService.kt` (riga 3331 nel ramo della riproduzione): `detachAirPodsPlayer()` viene prima di `pauseAllPlayersAndStopSelf()`.
- **Passi:** musica che va, togli l'app dai recenti. Di serie la musica si ferma.
- **Che cosa si vede:** il widget dice «In riproduzione», col simbolo di pausa, e il tempo corre per ore: «2:14:33 / 03:02».
- **Perché:** in quel ramo `detachAirPodsPlayer` stacca anche l'ascoltatore del widget, che non sente la pausa. In questo ramo da solo non succede.
- **Vale anche per un arresto improvviso** del processo: l'orologio di sistema non ha un limite.
- **Rimedio:** staccare l'ascoltatore del widget dopo la pausa, o scrivere uno stato fermo prima di uscire. In `followSong`, alla fine del brano, scrivere l'orologio fermo.
- **Certezza:** certo per la chiusura; l'arresto improvviso è da vedere sul telefono.

### B-6 · media · «Precedente» sul primo brano è ancora spento con il lettore integrato (G2-31)
- **Dove:** `A/widget/media/NowPlayingWidget.kt:174-176`; `A/playback/MediaBrowseTree.kt:351-359`; `LibrespotPlayer.kt:3130-3157`.
- **Perché:** sul primo brano si chiede il comando `SEEK_TO_DEFAULT_POSITION`. Il lettore integrato non lo dichiara (Soloist sì). Il tasto resta al 38% e la richiesta viene rifiutata.
- **Perché la prova passa:** `previousOnTheFirstSongStartsItOver` usa un `ExoPlayer`, che quel comando ce l'ha.
- **Rimedio:** usare `COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM` e `seekTo(0)`, come fa l'app, e provare con `LibrespotPlayer`.
- **Certezza:** certo.

### B-7 · media · Il cuore si svuota in silenzio se cade la connessione (G2-24)
- **Dove:** `A/ui/MainViewModel.kt:1062-1066`; `CollectionWriteLease.kt`; `AccountLocalDataCoordinator.kt:149`.
- **Passi:** tocca il cuore ed entra in ascensore, o attiva subito dopo la modalità aereo.
- **Che cosa si vede:** il cuore si riempie, dopo qualche secondo (fino a 30) si svuota, e nessun messaggio.
- **Perché:** l'avviso esce solo se la sessione è ancora in linea, cioè tace nel caso più comune. Se la sessione cade dopo che Spotify ha accettato, il cuore si svuota ma il brano è fra i «Mi piace».
- **Contro il rapporto:** il capitolo 11 chiede di verificare che in modalità aereo «si svuoti e lo dica».
- **Rimedio:** avvisare se l'account è lo stesso, anche fuori linea. Per il secondo caso, distinguere «scritto ma non confermato» e rileggere quando la rete torna.
- **Certezza:** certo il percorso; quanto spesso capita è da vedere sul telefono.

### B-8 · media · Volume: il livello di un dispositivo può andare a un altro
- **Dove:** `P/DevicePicker.kt:156`, `ordered.forEach` senza `key(device.id)`.
- **Passi:** tieni il dito sul volume del computer; intanto da un altro telefono la musica passa a una cassa. La lista mette il dispositivo attivo sempre allo stesso posto.
- **Che cosa si vede:** al rilascio il livello scelto per il computer arriva alla cassa, magari molto alto.
- **Rimedio:** `key(device.id) { DeviceRow(…) }`.
- **Certezza:** probabile. La posizione è l'unica chiave; da provare che il dito resti agganciato.

### B-9 · media · Volume: tornare subito allo zero non viene mandato
- **Dove:** `P/DevicePicker.kt:300`, `if (wanted != raw)`.
- **Passi:** volume a zero; alzi a 70, lasci, e subito riporti a zero.
- **Che cosa si vede:** il cursore risale a 70 e la musica resta forte. Il confronto è con l'ultimo valore confermato, non con quello chiesto. Lo stesso al 100%.
- **Rimedio:** `if (wanted != (asked ?: raw))`.
- **In più:** se il dispositivo rifiuta, compare l'errore ma il cursore resta 5 secondi sul valore sbagliato.
- **Certezza:** certo.

### B-10 · media · Il tempo del widget non segue gli spostamenti fatti da un altro posto (G2-6)
- **Dove:** `A/playback/PlaybackService.kt:483-489`, solo i motivi `SEEK`.
- **Passi:** ti sposti nel brano dal computer, con la musica qui o là.
- **Che cosa si vede:** tempo e barra sbagliati fino al brano dopo. Media3 chiama questi salti `INTERNAL`.
- **Forse anche con Ripeti uno** sul lettore integrato, che ricomincia un attimo prima della fine: lo dice un commento nello stesso file, sul timer.
- **Rimedio:** aggiornare a ogni discontinuità; per questi lettori Media3 le segnala solo sopra un secondo.
- **Certezza:** certo per lo spostamento, probabile per Ripeti uno.

### Difetti minori

| N. | Dove | Che cosa succede | Rimedio | Certezza |
|---|---|---|---|---|
| B-11 | `DownloadService.kt:208` | Sotto Android 13 «Annulla» nella notifica usa ancora la lingua del telefono (F-37). Anche i nomi dei canali | `words.getString(R.string.cancel)` | certo |
| B-12 | `SquareApplication.kt:195-200` | Sotto Android 13, cambiando lingua il widget resta nella vecchia fino al prossimo evento | Ridisegnare anche quando cambia `language.tag` | certo |
| B-13 | `lettore_like_failed` | «“Mi piace” non salvato. Riprova.» non dice quale brano. Se ne suona già un altro, chi riprova mette il cuore a quello sbagliato | Aggiungere il titolo | certo |
| B-14 | `MainViewModel.kt:1057` | Ogni cuore butta via la copia locale di tutti i «Brani che ti piacciono», che poi si riscarica intera. C'era già dal foglio, ma adesso è il gesto più comune | Aggiungere il brano alla copia | certo il codice, peso da misurare |
| B-15 | `LikedTracks.kt`, `confirmLocked` | Se l'orologio o l'auto stanno chiedendo «ti piace?» mentre tocchi, la risposta vecchia può svuotare un cuore già salvato | Nella conferma togliere anche la domanda in corso | certo, raro |
| B-16 | `QueueOrder.kt:94` | Se arriva una coda tutta nuova che contiene il brano in mano, al rilascio quel brano finisce subito dopo quello in corso | Lasciare la riga se nessun vicino è rimasto | provato, raro |
| B-17 | `NowPlayingWidget.kt:272-286` | Ogni 20 secondi si rimanda tutto il widget, copertina compresa, fino a 4 misure per widget, anche se è coperto da un'altra app | `partiallyUpdateAppWidget` con la sola barra | certo il codice, consumo da misurare |
| B-18 | `LibrespotPlayer.kt:932-957` | Musica su un altro dispositivo: nella coda mancano durata e «E» su tutte le righe | Metterle quando sono note, o dirlo nel rapporto | certo |
| B-19 | `MediaWidgetUpdater.kt:2327-2333` | Android 8–11: i tasti non rispondono al dito. La scheda sì | Accettabile; correggere il rapporto (G2-49) | certo |
| B-20 | widget, dopo l'unione | In attesa della rete il widget dice «Caricamento» e non «In attesa della rete» | Leggere `NetworkWait` | certo |

## Voci della mia parte

| Voce | Stato | Nota |
|---|---|---|
| G2-24 cuore | **chiusa in parte** | Tocco e pressione lunga come deciso; B-7, B-13 |
| G2-21 riordino | **chiusa in parte** | B-1, B-2 |
| G2-22 riga comune | **chiusa in parte** | Riga uguale a quella delle playlist. Il menu da pressione lunga è pronto ma non collegato: nella coda tenere premuto non fa niente |
| G2-33 volume | **chiusa in parte** | Il difetto di partenza non c'è più; B-8, B-9 |
| G2-39 titolo doppio | chiusa | Per i dispositivi ha ragione l'autore |
| G2-40 «E» | **chiusa in parte** | Manca nella coda di un altro dispositivo (B-18) |
| G2-45 Jam | **chiusa in parte** | Conferma e rosso ci sono; difetto nuovo B-3 |
| G2-46 coda del tablet | chiusa | |
| G2-4 widget e motori | non in questo ramo | Dopo l'unione, B-4 e B-5 |
| G2-5 barra | chiusa | Guardate alcune immagini: si vede |
| G2-6 tempo | **chiusa in parte** | B-10; dopo l'unione B-4 e B-5 |
| G2-11 dopo il riavvio | chiusa | Da vedere sul telefono |
| G2-29 anteprima | chiusa | Guardata quella di giorno |
| G2-30, F-29 ingranaggio | chiusa | |
| G2-31 tasti spenti | **chiusa in parte** | Aspetto giusto; «precedente» no con l'integrato (B-6) |
| G2-48 angoli | chiusa | |
| G2-49 risposta al dito | **chiusa in parte** | Tasti no sotto Android 12 |
| G2-50 lingua | **chiusa in parte** | B-11, B-12 |
| G2-51 icone | chiusa | Tranne l'icona AirPods, dichiarata fuori |
| G2-25, G2-26 notifica | chiusa | Vedi «Che cosa non ho potuto provare» |
| G2-27 download | chiusa | |
| G2-12 in widget e notifica | non chiusa | Dichiarata dall'autore |

**Riga comune, che cosa mancherà alle altre pagine.** Misure, carattere, sfondo, bordo e onda sono gli stessi della riga delle playlist. Mancano:
- il segno «non disponibile» detto a TalkBack: oggi è solo sbiadito, anche nelle playlist;
- il tasto «…» già pronto: ogni pagina deve disegnarselo;
- nella coda il segno `unavailable` non viene mai passato: senza rete tutti i brani sembrano suonabili.

## Unioni simulate

| Con | Conflitti | Esito |
|---|---|---|
| `riproduzione` | uno, `PlaybackService.kt`, come dice il rapporto | Le istruzioni tolgono il conflitto ma **non bastano** |
| `orologio` | nessuno | Bene |
| `airpods` | nessuno | Bene |
| `testi` | nessuno | Bene: nessuna frase tolta e ancora usata, nessun doppione |

**Istruzioni corrette per l'unione con la riproduzione:**
1. Tenere l'ascoltatore di quel ramo e togliere quello di questo.
2. In `redrawButtons`: `live.setMediaButtonPreferences(tree.layoutFor(player))`.
3. Aggiungere `onPositionDiscontinuity`, per ogni motivo, e `onMediaItemTransition`, che aggiornano saltando il confronto con `widgetKey`. Mettere la durata dentro `widgetKey`.
4. In `onTaskRemoved` e in `onDestroy` dire al widget che la musica è ferma prima di staccarlo.
5. Aggiornare il commento sopra `redrawButtons`, che parla ancora di due coppie.

**Fuori da questo ramo, ma trovati unendo tutto:**
- `testi` + `airpods` si uniscono senza conflitti, ma `testi` toglie `airpods_feature_retry` e `airpods` la usa in due pagine e in una prova: **così non può compilare**.
- `riproduzione` + `orologio`: conflitti in `MediaBrowseTree.kt` e `PhoneWearBridge.kt`.
- `testi` + `orologio`: conflitto in `MoreScreen.kt` dell'orologio.

Ho controllato frasi, colori, misure e nomi tolti. Non ho compilato nessuna unione.

## Le prove

| Prova | Cadrebbe se il difetto tornasse? |
|---|---|
| `QueueOrderTest` | Sì per i casi scritti. Manca B-1. Della vecchia `QueueDragTest` manca `aSongQueuedAheadDoesNotPullTheRowBack`: il comportamento è giusto, ma ora è scoperto |
| `PlaybackCoherenceTest` | Sì: controlla la coda finale e che non parta niente prima del rilascio |
| `SceneWidgetTest`, `WidgetUtilityContrastProbe` | Sì. Tolto solo l'ingranaggio |
| `aRowIsLiftedByItsHandle…` | Sì, ma con sei righe la lista non scorre mai (B-2) |
| `PendingLikesTest` | Solo la classe. Nessuna prova passa da `MainViewModel.like`: avviso, sessione caduta e cambio di account sono scoperti |
| `previousOnTheFirstSongStartsItOver` | **No**, per il lettore vero (B-6) |
| `theClockCountsWithTheSong` | Sì per il disegno. Nessuna prova che uno spostamento arrivi al widget |
| `theDownloadsNotificationLeadsToTheDownloads` | **In parte**: resta verde anche togliendo il tocco dalla notifica o la riga in Libreria |
| Jam | Nessuna prova sulla schermata |

**Prove da aggiungere**

```kotlin
// B-1, in QueueOrderTest. Oggi cade: shown dà [b, a, c] e drop dà (0, 1).
@Test fun theHeldRowThatStartsPlayingIsLetGo() {
    val order = order()
    order.move(rows("now", "a", "b", "c"), 1, 2)
    val after = rows("a", "b", "c")          // «now» finisce, parte a
    order.follow(after)
    assertEquals(after, order.shown(after))
    assertNull("chi suona non si sposta", order.drop(after))
}

// B-2, in Lettore2112PlayerTest. Finché il dito è giù non deve partire nessuna mossa.
@Test fun aRowGoesUpPastTheFirstOneOnScreen() {
    val moves = mutableListOf<Pair<Int, Int>>()
    val list = LazyListState(firstVisibleItemIndex = 10)
    compose.setContent { Host(400, 800, motion = 0f) {
        QueueList(queue(40), {}, {}, onMove = { a, b -> moves += a to b }, listState = list)
    } }
    val grips = compose.onAllNodes(hasContentDescription(context.getString(R.string.reorder)), useUnmergedTree = true)
    val from = grips[3].box().center
    compose.onRoot().performTouchInput { down(from); repeat(20) { moveBy(Offset(0f, -from.y / 20), delayMillis = 32) } }
    compose.mainClock.advanceTimeBy(1_500)
    compose.runOnIdle { assertTrue("persa col dito giù: $moves", moves.isEmpty()) }
    compose.onRoot().performTouchInput { up() }
    compose.waitForIdle()
    compose.runOnIdle { assertEquals(1, moves.size); assertTrue("$moves", moves[0].second < 10) }
}
```

- **B-4, dopo l'unione**, accanto a `theWidgetFollowsSoloist`: in pausa, `sessionPlayer.seekTo(90_000)`; `positionMs` di `last` deve valere 90 000. Poi Ripeti uno e fine del brano: deve tornare vicino a zero.
- **B-5, dopo l'unione:** musica che va, `service.onTaskRemoved(null)`; `last.isPlaying` deve essere falso.
- **B-6:** la prova che c'è, con `LibrespotPlayer` al posto di `ExoPlayer`.

## Che cosa ho provato a rompere senza riuscirci

Le prime due voci le ho eseguite sul codice vero; le altre vengono dalla lettura del codice o dalle immagini.

- **Chiavi doppie nella coda** (fanno chiudere l'app): 300 000 sequenze a caso, con copie, spostamenti, brani tolti e aggiunti. Zero chiavi doppie o perse.
- **Due mosse prima della risposta:** schermo e lettore finiscono uguali.
- **Copie dello stesso brano:** ogni copia si sposta e non resta in attesa.
- **Lettore che non risponde** (Soloist che si ricollega, altro dispositivo): dopo 2,5 secondi la coda torna quella vera.
- **Rotazione durante il trascinamento:** la riga si posa dov'è, una mossa sola.
- **TalkBack nella coda:** sulla riga «sposta su» e «giù» solo dove si può andare; posizione e «in riproduzione» letti.
- **Ricomposizione a ogni secondo:** la lista non legge la posizione. Si ridisegna quando cambia la coda e mentre un download avanza, solo le righe visibili.
- **Cuore, due tocchi rapidi:** una scrittura sola. Il secondo tocco apre le playlist, come deciso.
- **Cuore e cambio brano:** la scrittura resta del brano toccato.
- **Cuore con modalità offline scelta a mano o sessione scaduta:** rifiuto subito, con avviso.
- **Cuore con file del telefono o puntata:** apre le playlist, nessuna scrittura.
- **Cambio di account durante la richiesta:** la conferma vecchia non entra nel nuovo account.
- **Orologio e auto:** vedono solo i «Mi piace» confermati. Mini, coda e widget non mostrano il cuore.
- **Widget, uscita dall'account:** l'accesso viene bloccato prima di svuotare la coda, quindi l'ultimo brano non resta.
- **Widget, coda salvata rovinata:** scheda vuota, nessun errore.
- **Widget, Play col processo morto:** passa dal tocco su un widget, che Android ammette; se fallisce lo dice.
- **Widget, barra ogni 20 secondi:** non sveglia il telefono, si ferma in pausa e a schermo spento.
- **Widget, attesa della rete e pausa:** l'orologio si ferma. Velocità diversa: l'app non la offre più.
- **Widget, puntate oltre un'ora:** formato giusto, scena ridisegnata una volta sola al passaggio.
- **Widget da destra a sinistra, senza copertina e con lettere grandi:** guardata l'immagine 344×360, a posto.
- **Android 8–11:** non ho trovato comandi del widget che quelle versioni non conoscono; la barra ha un fondo suo.
- **Notifica dei download toccata due volte, app chiusa, guida non finita, lettore aperto sopra:** la richiesta aspetta, poi apre i Download.
- **Auto e altri controllori:** avevano già Casuale e Ripeti. `CMD_RADIO` risponde ancora.

**Che cosa non ho potuto provare:** Casuale e Ripeti durante un video (il comando va al video, non alla coda dietro); il vero aspetto della notifica; il widget disegnato su Android 8 e 11 (le prove del widget che ho visto sono su Android 15).

## Da guardare sul telefono

1. Coda lunga: portare un brano dal fondo alla cima senza alzare il dito; poi prendere la prima riga visibile e scendere (B-2).
2. Tenere in mano il brano successivo mentre quello in corso finisce (B-1).
3. Jam aperta, poi un file del telefono, poi «Chiudi la Jam» (B-3).
4. Cuore, e subito modalità aereo: si svuota e lo dice? (B-7)
5. Widget: musica che va, togliere l'app dai recenti, guardare dopo un minuto (B-5).
6. Widget: Ripeti uno per due giri; spostarsi nel brano in pausa; spostarsi dal computer (B-4, B-10).
7. Widget sul primo brano con il lettore integrato: «precedente» (B-6).
8. Riavviare il telefono e aspettare un minuto senza aprire l'app: l'ultimo brano c'è? Il disegno parte in sottofondo e il sistema potrebbe fermarlo.
9. Volume di una cassa da zero a 70 e subito a zero (B-9).
10. Notifica: Casuale e Ripeti con Soloist, con un file e con un video.

## File letti

- **Per intero:** `QueueOrder`, `PendingLikes`, `TrackRow`, `PlayerPanel`, `DevicePicker`, `NowPlayingWidget`, `MediaPlaybackSnapshot`, `DisplayedPlaybackQueue`, `DownloadsPageRequest`, `LikedTracks`, `CollectionWriteLease`, `AccountLocalDataCoordinator`, `LanguageStore`, `PlaybackStore`, `FluidReorderable` dell'engine, le prove nuove di coda, cuore e notifiche.
- **In parte:** `MediaWidgetUpdater`, `JamSection`, `PlaybackService`, `MediaBrowseTree`, `MainViewModel`, `SquareApp`, `MainActivity`, `PlayerScreen`, `PanelExtension`, `PlaylistScreen` (la riga), `LibraryScreen`, `LibrespotPlayer`, `SoloistPlayer`, `PhoneWearBridge`, `DownloadService`, `Lettore2112WidgetTest`, `Lettore2112PlayerTest`; dei rami da unire, le differenze nei file in comune.
- **Non letti:** i moduli widget e notifiche dell'engine, `SoloistQueue`, l'interno di `FluidSlider`.

---

**Verifica dell'orchestratore (22/12, 02:1x):** B-1…B-7 e B-9 ricontrollati nel codice e confermati. Rimandati all'autore; B-4, B-5 e B-20 si fanno dopo l'unione con la riproduzione.
