# 3.0.2: i nove rami in uno

**Stato: codice unito e letto, mai compilato e mai provato.** Tutto quello che c'è qui sotto viene dalla lettura e da controlli sul testo. Il ramo è `t3/fluidify-302`, sopra la punta della 3.0.1 (`ea4d62c7`). Versione e codice versione non sono cambiati.

## Le unioni, nell'ordine

| Ramo `t3/fluidify-302-…` | Punta | Unione | Conflitti |
|---|---|---|---|
| `preferiti-pulizia` | `2bd20e93` | `f9eed769` | 1, con la 3.0.1 |
| `rientro` | `d022fe96` | `ad7ad425` | 2 |
| `orologio-brani` | `02a61373` | `58ad0217` | nessuno |
| `in-attesa` | `7591b84e` | `c910f1bc` | nessuno |
| `riproduzione` | `7f11c7ec` | `850603fd` | 1 punto, in due file |
| `playlist-giuste` | `aa0b3ad1` | `80eedc3c` | 1 |
| `coda-jam` | `21ba34d1` | `46962ada` | 1 |
| `uso-quotidiano` | `6da7c81e` | `0ed0f930` | 1 |
| `fuori-schermata` | `f13fed2c`, poi `611516c0` | `3b0b5564`, poi `fd4c2d97` | nessuno |
| `voce` | `a5170f28` | questa unione | nessuno |

`voce` parte dalla punta già unita `b2b371b6` e chiude i casi del telefono trovati dalla revisione. `fuori-schermata` è andato avanti di cinque commit mentre l'unione era in corso, quindi è unito due volte. Le altre otto punte sono quelle dell'incarico, ricontrollate alla fine con `git fetch`.

## Conflitti e come sono risolti

- **`preferiti-pulizia` con la 3.0.1, `MainViewModel.toggleWatchDownload`:** restano l'avviso `watch_songs_sign_in_again` e `launchDownloadChange`, che non fa chiudere l'app a disco pieno.
- **`rientro`, stesso punto:** l'avviso ora sta dentro `offerWatchSignIn`. La funzione lo chiama quando si tiene una raccolta, poi passa da `launchDownloadChange`.
- **`rientro` con `preferiti-pulizia`, `AppNotices.sayOnReturn`:** prima `awaitReturn()`, poi il controllo `stillCurrent()`, poi l'avviso.
- **`riproduzione` con `in-attesa`, `LocalControls` e la chiamata in `WearApp`:** restano tutti e quattro i parametri `held`, `owner`, `songEnds`, `heldByACall`.
- **`playlist-giuste` con `in-attesa`, `LocalControls.addToPlaylist`:** da `in-attesa` `tenure`, `engineReady(asked)` e `change(asked)`; da `playlist-giuste` il messaggio `unsent:` e la scelta fra `PLAYLIST` e `PLAYLIST_UNCONFIRMED`.
- **`coda-jam` con `playlist-giuste`, `MainViewModel.loadContextInto`:** resta tutta la rilettura dei cuori. I brani presi dal telefono passano da `TrackList.shown`, non dal solo `copy(addedAt = null)` proposto nelle note: `shown` toglie la data e tiene anche `listedAs`, l'indirizzo che il brano ha nella lista, che serve a togliere la copia giusta.
- **`uso-quotidiano` con `riproduzione`, `ActivePlayback.playContext`:** restano `listening?.cancel()`, `router.bestNow()` e l'esito di `moveToWatch`, con `startCopy` passato a tutte e due le chiamate.

Il conflitto previsto fra `fuori-schermata` e `preferiti-pulizia` vicino a `requestOnWatch` non si è presentato: era già risolto dalle prime due unioni.

Non ho trovato due rami che vogliono cose opposte.

## Uniti da Git in silenzio, corretti a mano

- **`ActivePlayback.moveToWatch`:** il `return` dopo `phoneIsAnothers` è diventato `return false`. Non avrebbe compilato.
- **`PhoneWearBridge.kt`:** tolto l'import doppio di `kotlinx.coroutines.async`.
- **`SoloistQueueRoadTest.kt`** (`b940f26b`): `RemovedQueueItem` ha un parametro nuovo, `remote`, e questa prova usava la firma vecchia. L'errore era già dentro `coda-jam`.
- **Pausa dell'app verso una cassa** (`2b291fc0`): va dritta alla cassa e non fermava un titolo ancora in cerca. Con `voce` si conta al tocco, in `MainViewModel.setRemotePlaying`: vedi [VOCE-302.md](VOCE-302.md).

## Le due aggiunte

- **`67c3a8b4`, orologio:** un brano ritirato da Spotify che un'altra raccolta ha già sull'orologio resta anche in questa. Prova in `VecchiDownloadOrologioTest`.
- **`a16fe122`, `I08CollectionWriteLease`:** i brani aggiunti a una playlist partono con la sessione di chi li ha aggiunti (`onlyFor(access)`), o non partono. Dalla stessa strada passano anche i cuori, quindi `HeartTest` e `NewPlaylistTest` ora preparano una sessione finta del motore. Prove in `I08CollectionWriteLeaseTest` e `PlaylistsOfWhoAskedTest`.

## Chi decide dove va un Play

La regola della voce, chi riceve un Play e i suoi limiti sono in [VOCE-302.md](VOCE-302.md), e solo lì.

## Dopo le due letture

Due revisori hanno letto l'unione alla punta `b2b371b6`. I loro rapporti sono `unione-orologio-rust.md` e `unione-telefono.md`. Qui ci sono i casi dell'orologio, del motore e l'8 del telefono, tutti confermati rileggendo il codice. Gli altri casi del telefono li chiude `voce`, unito dopo: sono in [VOCE-302.md](VOCE-302.md).

- **Orologio 1 e 1 bis** (`e98be0da`): una lista ancora da leggere, o la musica che sta passando dal telefono, cade appena la persona decide altro. La regola è una sola, `WatchDecisions`. Contano la pausa da qualunque parte, il timer scaduto, un'altra scelta e un altro dispositivo. Contano quando il gesto arriva. Una telefonata, Play, Avanti e Indietro non contano. Le cuffie hanno una regola loro, qui sotto.
  - Se il passaggio cade per una pausa e sull'orologio non c'è ancora niente, il lettore torna a mostrare il telefono e la pausa va al telefono.
  - Se cade per un'altra scelta, suona quella. Quando ha cominciato, il telefono si ferma.
- **Orologio 2** (`7effbc77`): il rifiuto dell'account si segna prima di chiudere la vecchia sessione. L'orologio non riparte più con l'account di prima.
- **Orologio 3** (`34f885b3`): il limite di 30 secondi copre anche la lettura del corpo, ed è contato dall'ultimo pezzo arrivato. Sull'intero blocco avrebbe fermato per sempre i download su un Bluetooth lento: 512 KB in 30 secondi sono circa 140 kbit al secondo, e ogni tentativo ricomincia il blocco da capo. L'annullamento si guarda prima di ogni richiesta e interrompe anche l'attesa, entro 200 ms.
- **Orologio 4** (`6bf6e862`): di due copie uguali di fila si contano tutti e due gli ascolti.
- **Orologio 5 e 6** (`afa82016`): prima di dire che un brano non c'è si cerca il suo file. L'ultimo controllo di una pausa da chiamata cade a 15 minuti esatti.
- **Coda degli ascolti** (`f22c7f5e`): invece di riscrivere la coda a ogni invio, si segna un byte sulla riga appena partita, senza aspettare il disco. La coda si riscrive una volta prima di cominciare e una alla fine. Con un'app chiusa a metà si rimanda al massimo un ascolto, come prima.
- **Prove T1, T2 e T3** (`bafe820f`): corrette. La T3 ora prova la stessa canzone con e senza la dissolvenza tolta.
- **Telefono 8** (`4c50d965`): si segnano come assenti solo i brani che la pagina non mostra, e il dato si rinnova a ogni lettura. Una riga in più rispetto alla playlist fa sempre rileggere la pagina.

- **Corretto unendo `voce`:** dopo uno spostamento un comando dal polso aspetta la conferma solo se la musica lascia una cassa. Se lascia il telefono la Pausa vale subito: con `WatchDecisions` l'orologio la manda proprio quando lascia perdere il passaggio, e quella conferma può non arrivare mai. Prova in `WatchSelectionTest.kt:389`.

### Dopo la terza lettura

Un revisore ha letto le correzioni qui sopra. Restavano sei casi, tutti veri. Anche queste correzioni non sono mai state compilate.

- **Cuffie** (`ab96627e`): l'uscita si ricorda al tocco, in `WatchDecisions`. Se erano cuffie e quando la musica è pronta non ci sono più, la musica resta in pausa e si legge «Collega le cuffie». Vale anche se il lettore dell'orologio era spento al tocco, e per un Play a lettore spento. Serve guardarle in quel momento: Android avvisa delle cuffie tolte solo se qualcosa suona o tiene l'audio. Chi sceglie l'altoparlante, prima o durante l'attesa, sente la musica da lì. Un Play dopo l'avviso vale per l'uscita che c'è.
- **Cuffie perse durante il passaggio dal telefono** (`ab96627e`): il passaggio cade, con lo stesso avviso, e il telefono continua a suonare. Prima si fermava anche lui. Lo fermano solo una pausa voluta e il timer.
- **Pausa sul telefono durante il passaggio** (`ab96627e`): l'orologio non recupera più la musica da solo. Si guarda l'ultima parola del telefono in tre momenti: prima di chiedergli la musica, prima che l'orologio la chieda a Spotify, e prima e durante l'avvio dello stesso brano sull'orologio. Non si guarda appena arriva, perché un telefono che sta cedendo la musica può dirsi in pausa un attimo prima di dire che suona l'orologio. Un telefono solo lontano non conta come in pausa.
- **Brano portato da un'altra raccolta** (`c0aadf40`): si cerca il suo file anche quando della lista toccata non c'è nessuna riga sull'orologio.
- **Coda aperta fra due copie uguali** (`a758661a`): bastava guardare anche la riga che suona, e il lettore dell'orologio la sa (`NowPlaying.queueIndex`). Per la coda del telefono non cambia niente.
- **Download fermo prima del file** (`8834b32f`): i dati del brano e l'indirizzo del file non avevano un limite. Ora 30 secondi per ciascuna domanda, e togliere il brano o uscire interrompe l'attesa entro 200 ms.
  - La chiave un limite ce l'ha già, e resta com'era: tre tentativi da 1,5 secondi, con pause di 3 e 6. Sono circa 14 secondi. Se Spotify sta già rifiutando le chiavi le pause arrivano a 30 secondi ciascuna, e in tutto è circa un minuto e mezzo.
  - **Trovato qui:** la risposta ferma a metà, aggiunta con `34f885b3`, aveva un nome che la coda del telefono non conosce. Contava come un difetto del brano, che dopo qualche prova non si scaricava più. Ora ha quello degli altri guasti di rete.

### Limiti che restano

- **Passaggio già accettato dal telefono:** se la richiesta è partita e intanto si sceglie altro sull'orologio, la musica del telefono può ancora arrivare sopra la scelta. Non c'è modo di richiamarla. Lo stesso vale per la richiesta che l'orologio sta facendo a Spotify in quell'istante.
- **Chiave di un brano in attesa:** togliere il brano o uscire dall'account aspetta la sua fine, fino a un minuto e mezzo nel caso peggiore.
- **Chiamata sul telefono durante il passaggio:** per l'orologio è uguale a una pausa, e la musica non si recupera.
- **Quarto d'ora di una chiamata:** riparte da capo se durante la chiamata si cambia la ripetizione, o si tocca altro nel lettore.
- **Pausa data da un altro dispositivo** con Spotify Connect: ferma la musica, ma non fa cadere una lista ancora da leggere.
- **Orologio 4, seconda parte:** con due copie uguali di fila, la coda del telefono aperta sul polso può indicare ancora la prima. Quella dell'orologio no.
- **Orologio 7:** il lavoro notturno di un account che esce può spegnere la musica di quello che entra. È raro e c'era già nella 3.0.1.

## Controlli fatti

Ripetuti dopo queste correzioni. Dopo l'unione di `voce` sono stati rifatti solo sui file cambiati dai due rami: segni di conflitto, import doppi, parentesi, righe perse, nomi tolti. I numeri di riga della tabella in fondo sono stati riportati. Dopo la terza lettura sono stati ripetuti tutti sul codice nuovo.

- Nessun segno di conflitto rimasto, nessun import doppio o ambiguo, nessuna risorsa `R.*` che manca.
- Testi nelle 8 lingue: nessuno mancante, nessuno doppio, segnaposto uguali.
- Ogni riga aggiunta da ciascun ramo c'è ancora, tranne quelle fuse nei conflitti e quelle sostituite dalle correzioni dopo le due letture.
- 97 funzioni in `NativeBridge.kt` e 97 in Rust, con gli stessi nomi e parametri.
- `Cargo.lock` ha un solo `sha2`, 0.10.9: la riga scritta a mano è giusta.
- Chiamate alle 324 firme cambiate: 18 sospette, rilette, tutte a posto.
- Nessun nome tolto ancora usato, parentesi in pari in 228 file.

Il compilatore può comunque trovare errori di tipo che questi controlli non vedono.

## Dubbi

- **Salti dal widget verso una cassa:** potrebbero usare l'esito vero di `coda-jam`. Le note lo danno come possibile, non è fatto.
- **Difetti che nessun ramo chiude:** il 7 di `fuori-schermata` (una playlist già aperta in auto resta alla versione vecchia) e l'11 di `uso-quotidiano` (la finestra per creare o rinominare una playlist si chiude se cambia la grandezza delle lettere).
- **Difetti 4, 10 e 17 delle azioni di Spotify:** lasciati stare già dalla verifica.
- **`SpotifyBackend.createPlaylist`, `renamePlaylist`, `deletePlaylist`** prendono ancora il motore nel vecchio modo, ma nessuno li chiama più.

## Se la compilazione si ferma

1. `MainViewModel.loadContextInto` e `toggleWatchDownload`.
2. `LocalControls`, la sua chiamata in `WearApp`, `ActivePlayback`, `WatchPlaybackService.SessionPlayer`.
3. `MediaBrowseTree.lookFor` con `SpokenRequest`, poi `PhoneWearBridge.handleCommand` e `apply`.
4. `native/src/engine.rs`, `events.rs`, `downloads.rs`, `Cargo.lock`. La libreria nativa va ricompilata.
5. Fra le prove, quelle che scrivono cuori o playlist senza una sessione finta del motore.

## Difetto per difetto

«C'è» vuol dire che la riga che fa la correzione è nel risultato, con la sua prova accanto. Le prove non sono state eseguite. I numeri di riga sono quelli di questo commit.

### `preferiti-pulizia` (contiene `indice-download`)

| Difetto | Che cosa chiude | C'è | Dove | Prova |
|---|---|---|---|---|
| D01 | I preferiti scaricati non si cancellano se si perde la scelta | c'è | `DownloadSettingsStore.kt:77` | `OldDownloadsPhoneTest.kt:156` |
| D18 | «Elimina tutti» interrotto non riattiva i preferiti e non tocca un altro account | c'è | `DownloadStore.kt:1396` | `OldDownloadsPhoneTest.kt:213` |
| D10 | Copertine, testi e video inutili lasciano il telefono, quelli degli altri account restano | c'è | `DownloadStore.kt:1308` | `DownloadExtrasCleanupTest.kt:116` |
| Indice | L'indice dei download illeggibile si ricostruisce dalle schede | c'è | `DownloadStore.kt:361` | `DownloadIndexRecoveryTest.kt:118` |
| Indice | I brani senza account si contano, si dicono e si tolgono solo su conferma | c'è | `DownloadStore.kt:1297` | `OldDownloadsUiTest.kt:184` |
| Indice | L'avviso va a ciascun account interessato, una volta | c'è | `DownloadStore.kt:428` | `DownloadIndexRecoveryTest.kt:353` |
| Indice | La scheda deve essere di quel brano prima di suonarlo o mandarlo | c'è | `downloads.rs:320` | `DownloadIndexRecoveryTest.kt:212` |
| Rilettura 1 | Le copertine della cronologia, delle pagine salvate e del lettore restano | c'è | `DownloadCoverReferences.kt:23` | `DownloadExtrasCleanupTest.kt:62` |
| Rilettura 2 | Un file fuori posto non ferma la pulizia per sempre | c'è | `DownloadStore.kt:1292` | `DownloadExtrasCleanupTest.kt:192` |
| Rilettura 3 | Niente «0 B» mentre si conta | c'è | `SettingsScreen.kt:1135` | `DownloadExtrasCleanupTest.kt:229` |
| Rilettura 4 | La pulizia completa parte una volta per avvio | c'è | `DownloadStore.kt:1317` | `DownloadExtrasCleanupTest.kt:238` |
| Rilettura 5 | A disco pieno un comando sui download non chiude l'app | c'è | `DownloadChange.kt:14` | `OldDownloadsPhoneTest.kt:178` |
| Rilettura 6 | Una risposta Canvas scritta a metà non ferma la pulizia | c'è | `DownloadExtras.kt:12` | `DownloadExtrasCleanupTest.kt:203` |

### `rientro`

| Difetto | Che cosa chiude | C'è | Dove | Prova |
|---|---|---|---|---|
| Rientro | Accedere di nuovo con lo stesso account non esce e non azzera niente | c'è | `TokenStore.kt:118` | `WatchSongsNoticeTest.kt:263` |
| Rientro | Un altro account è una domanda, non un'uscita | c'è | `SessionNotice.kt:28` | `WatchSongsNoticeTest.kt:204` |
| Rientro | Un token rifiutato non fa più uscire | c'è | `TokenStore.kt:222` | `TelefonoNuovoOrologio201Test.kt:576` |
| Rientro | Se `/me` non risponde, l'identità viene da una sessione isolata | c'è | `ffi.rs:126` | `ManualOfflineOAuthTransportTest.kt:81` |
| Rientro | Il consenso di Spotify si mostra a ogni rientro | c'è | `SpotifyOAuth.kt:202` | `SpotifyLoginBrowserTest.kt:30` |
| Rientro | L'orologio chiede il primo accesso quando il telefono è rientrato | c'è | `WatchEngine.kt:183` | `WatchSignInTest.kt:106` |
| Rientro | Offerta nell'avviso di «Tieni sull'orologio» e in Account | c'è | `MainViewModel.kt:4178` | `SettingsPagesUiTest.kt:196` |
| Rientro | Avviso se il rientro è superato o già in corso | c'è | `MainViewModel.kt:2349` | `WatchSongsNoticeTest.kt:166` |

### `orologio-brani`

| Difetto | Che cosa chiude | C'è | Dove | Prova |
|---|---|---|---|---|
| N1 | Tolta una playlist mentre si scarica, il brano si ferma e i successivi non partono | c'è | `WatchDownloadWorker.kt:232` | `WatchDownloadAccountBoundaryTest.kt:301` |
| D13 (orologio) | Una cancellazione fallita si ricorda e si riprova | c'è | `WatchDownloadFiles.kt:288` | `WatchDownloadAccountBoundaryTest.kt:369` |
| Rilettura 1 | Togliere una playlist libera spazio anche accanto a raccolte dubbie | c'è | `WatchDownloadFiles.kt:275` | `WatchDownloadStoreTest.kt:115` |
| Rilettura 2 | Una cancellazione fallita non rallenta i download nuovi | c'è | `WatchDownloadWorker.kt:220` | `WatchDownloadAccountBoundaryTest.kt:436` |
| Rilettura 3 | Gli orfani si cercano solo con ogni raccolta letta per intero | c'è | `WatchDownloadFiles.kt:241` | `VecchiDownloadOrologioTest.kt:298` |
| Rilettura 4 | Portoghese brasiliano per i file rimasti | c'è | `strings.xml:98` | — |
| Rilettura 5 | I doppioni della beta si tolgono come nella 3.0.1 | c'è | `WatchDownloadStore.kt:221` | `VecchiDownloadOrologioTest.kt:290` |

### `in-attesa`

| Difetto | Che cosa chiude | C'è | Dove | Prova |
|---|---|---|---|---|
| D02 | Gli ascolti di un account aspettano lui | c'è | `events.rs:306` | `engine.rs:4013` |
| D12 | Gli ascolti in sospeso non stanno più nella cache e un guasto non li perde | c'è | `events.rs:331` | `engine.rs:4154` |
| N2 | L'orologio non si sveglia di notte per un file vuoto | c'è | `NightlySyncWorker.kt:78` | `WaitingListensTest.kt:30` |
| N3 | La coda salvata se ne va con chi esce, anche a servizio spento | c'è | `MainViewModel.kt:2461` | `QueueLeftBehindTest.kt:39` |
| Timer | Il timer di spegnimento finisce con l'account | c'è | `PlaybackService.kt:3784` | `PlaybackServiceReviewTest.kt:1905` |
| Segui | «Segui», dischi salvati e libreria partono con la sessione di chi li ha chiesti | c'è | `AccountWriteApi.kt:14` | `ChangesOfWhoAskedTest.kt:138` |
| Coda | «Riprova» della coda vale per chi aveva scelto quei brani | c'è | `QueueAdditions.kt:13` | `QueueAdditionsTest.kt:56` |
| Amico | «Aggiungi amico» torna libero dopo una riconnessione | c'è | `MainViewModel.kt:1931` | `ChangesOfWhoAskedTest.kt:114` |
| Orologio | Cuori e playlist dal polso partono solo per chi li ha chiesti | c'è | `LocalControls.kt:471` | `LocalQueueTest.kt:663` |
| Orologio | Un brano in coda non passa alla coda di chi è entrato dopo | c'è | `PhoneRemote.kt:240` | `I12ActivePlaybackRegressionTest.kt:109` |
| Orologio | «Continua sull'orologio» non parte con l'account di prima | c'è | `WatchAuth.kt:147` | `WatchAuthTest.kt:99` |
| Orologio | Il cuore dell'ultimo brano non resta a chi entra dopo | c'è | `LocalControls.kt:350` | `LocalQueueTest.kt:708` |

### `riproduzione`

| Difetto | Che cosa chiude | C'è | Dove | Prova |
|---|---|---|---|---|
| 1 | Cuffie tolte: pausa anche per la prima musica mandata da un PC | c'è | `AudioFocusController.kt:106` | `I04PlaybackIntentRegressionTest.kt:396` |
| 2 | «Ascolta qui» senza cuffie non parte dall'altoparlante | c'è | `ActivePlayback.kt:197` | `WatchPlaybackServiceTest.kt:904` |
| 2 bis | L'altoparlante spento in Altro vale sempre e subito | c'è | `OutputRouter.kt:55` | `WatchPlaybackServiceTest.kt:662` |
| 3 | Un salto dal PC a un brano tolto non blocca più Connect | c'è | `tracks.rs:173` | `device_tests.rs:233` |
| 4 telefono | Timer «A fine brano» anche con la dissolvenza e senza collegamento | c'è | `PlaybackService.kt:479` | `PlaybackServiceReviewTest.kt:4158` |
| 4 telefono | La dissolvenza torna se il timer si annulla subito | c'è | `PlaybackService.kt:453` | `PlaybackServiceReviewTest.kt:4182` |
| 4 orologio | Timer «A fine brano» qualunque cosa venga dopo | c'è | `LocalControls.kt:682` | `WatchPlaybackServiceTest.kt:575` |
| 5 | Avanti fra due copie dello stesso brano: la seconda si sente | c'è | `LibrespotPlayer.kt:2031` | `I04PlaybackIntentRegressionTest.kt:61` |
| 6 telefono | Telefonata lunga: la musica riprende | c'è | `PlaybackIdleShutdown.kt:16` | `PlaybackServiceReviewTest.kt:488` |
| 6 orologio | Telefonata lunga: la musica riprende, per un quarto d'ora al massimo | c'è | `LocalControls.kt:305` | `WatchPlaybackServiceTest.kt:431` |
| 7 | Dopo un quarto d'ora di attesa la musica non riparte da sola | c'è | `WatchPlaybackService.kt:233` | `WatchPlaybackServiceTest.kt:382` |
| Rilettura | Le cuffie collegate da fermo si vedono subito | c'è | `OutputRouter.kt:78` | `WatchPlaybackServiceTest.kt:886` |
| Rilettura | Con l'altoparlante vietato non esce nemmeno l'inizio del brano | c'è | `WatchPlaybackService.kt:118` | `WearAudioOutputTest.kt:34` |

### `playlist-giuste`

| Difetto | Che cosa chiude | C'è | Dove | Prova |
|---|---|---|---|---|
| 1, A, 9 | Si toglie la copia toccata, cercata nella lista di adesso | c'è | `playlist_remove_rules.rs:28` | `PlaylistEditsTest.kt:200` |
| B | Una pagina vecchia si rilegge dopo una rimozione | c'è | `SongCopy.kt:32` | `PlaylistEditsTest.kt:256` |
| 2, 3 | Un blocco parte una volta sola e «Continua» prima lo cerca | c'è | `playlist_add_rules.rs:43` | `L5CollectionBatchAddTest.kt:158` |
| D | «Fermato» si dice solo se l'ha fermato la persona | c'è | `CollectionBatchAdd.kt:228` | `L5CollectionBatchAddTest.kt:310` |
| 8 | «Nuova playlist» mette il brano in quella appena creata | c'è | `RootMenus.kt:202` | `PlaylistEditsTest.kt:747` |
| 12 | Una risposta senza elenco non è una libreria vuota | c'è | `recovery_policy.rs:32` | `recovery_policy.rs:47` |
| 13 | «Non lo so» è diverso da «non aggiunto», anche sul polso | c'è | `WriteFailure.kt:8` | `WearQueueAnswerTest.kt:21` |
| Rilettura 1 | La stessa riga chiesta due volte parte una volta sola | c'è | `PlaylistEdits.kt:291` | `PlaylistEditsTest.kt:222` |
| Rilettura 2 | Ritoccare la stessa playlist continua la copia | c'è | `CollectionBatchAdd.kt:138` | `L5CollectionBatchAddTest.kt:234` |
| Rilettura 3 | «Continua» rimanda solo alla stessa revisione | c'è | `playlist_add_rules.rs:53` | `playlist_add_rules.rs:173` |
| Rilettura 4 | Le date dicono se la riga è un'altra | c'è | `playlist_remove_rules.rs:17` | `playlist_remove_rules.rs:251` |
| Rilettura 5 | La rimozione è confermata dalla lista, non dal numero | c'è | `playlists.rs:424` | `playlist_remove_rules.rs:346` |
| Rilettura 6 | Un dubbio si dice col nome del brano e della playlist, ovunque si sia | c'è | `PlaylistEditAlert.kt:33` | `PlaylistEditsTest.kt:378` |
| Rilettura 7 | Il numero in dubbio è di quelli confermati | c'è | `CollectionBatchAdd.kt:44` | `L5BatchFailureTextTest.kt:34` |
| Account | Creare, rinominare e togliere partono con la sessione di chi l'ha chiesto | c'è | `MainViewModel.kt:1420` | `PlaylistsOfWhoAskedTest.kt:64` |

### `coda-jam` (contiene `cuori-casse`)

| Difetto | Che cosa chiude | C'è | Dove | Prova |
|---|---|---|---|---|
| 18, C | Un cuore tolto non si riaccende, e uno tolto altrove si spegne | c'è | `LikedTracks.kt:80` | `RootLikedAccountCacheTest.kt:64` |
| 16 | L'orologio non conferma una pausa mai arrivata alla cassa | c'è | `PlaybackTransport.kt:69` | `WatchSelectionTest.kt:135` |
| 11 | Un trasferimento non riuscito si dice | c'è | `MainViewModel.kt:560` | `ConnectCommandTest.kt:97` |
| 6 | Più modifiche rapide della coda di una cassa non si annullano | c'è | `remote.rs:493` | `remote.rs:800` |
| 7 | «Tolto dalla coda» e «Annulla» dicono il vero | c'è | `QueuePutBack.kt:66` | `QueuePutBackTest.kt:149` |
| 14 | La Jam non ripete POST e DELETE | c'è | `SpotifyMediaClient.kt:14` | `PlaylistWriteClientTest.kt:64` |
| 15 | La Jam non perde «Esci» e «Termina» | c'è | `SpotifyJam.kt:120` | `SpotifyJamTest.kt:144` |
| Rilettura 1 | Un brano tolto altrove sparisce alla prima apertura, senza saltare in cima | c'è | `MainViewModel.kt:4757` | `HeartTest.kt:207` |
| Rilettura 2 | Le rimozioni in attesa si riapplicano alla coda intermedia | c'è | `remote.rs:62` | `remote.rs:800` |
| Rilettura 3 | «Annulla» con una playlist corta in ripetizione | c'è | `QueuePutBack.kt:60` | `QueuePutBackTest.kt:151` |
| Rilettura 4 | Tutti i comandi di riproduzione verso la cassa in una fila sola | c'è | `PlaybackTransport.kt:19` | `WatchSelectionTest.kt:210` |
| Rilettura 5 | La Jam sopravvive a una caduta della rete | c'è | `SpotifyJam.kt:92` | `SpotifyJamTest.kt:104` |
| Lievi | Un invio bloccato non tiene la fila oltre il tempo dell'orologio | c'è | `remote.rs:633` | `remote.rs:762` |
| Lievi | Una rimozione rifiutata si riconosce e si può richiedere | c'è | `RemoteConnect.kt:547` | `remote.rs:780` |

### `uso-quotidiano`

| Difetto | Che cosa chiude | C'è | Dove | Prova |
|---|---|---|---|---|
| 1 | Sul polso parte il brano scelto, mai un altro al suo posto | c'è | `LocalControls.kt:536` | `LocalQueueTest.kt:435` |
| 1 bis | Di due copie suona quella toccata; di due scelte vale l'ultima; Pausa annulla | c'è | `LocalControls.kt:511` | `LocalQueueTest.kt:507` |
| 1 bis | «Non è ancora sull'orologio», non per i brani a cui ha rinunciato | c'è | `LocalControls.kt:78` | `LocalQueueTest.kt:439` |
| 2 | L'importazione degli ascolti continua uscendo da Account | c'è | `HistoryImportRun.kt:14` | `HistoryImportRunTest.kt:77` |
| 3 | Un link o una notifica già aperti non si riaprono da soli | c'è | `MainActivity.kt:479` | `OldRequestsTest.kt:51` |
| 4 | Ripeti sta tutto nel riquadro | c'è | `AdaptivePlayerLayout.kt:51` | `Lettore2112PlayerTest.kt:312` |
| 5 | Libreria ritrova filtro e parole, solo per chi li ha messi | c'è | `LibraryScreen.kt:139` | `LibraryComeBackTest.kt:154` |
| 6 | I testi si cercano di nuovo quando torna la rete | c'è | `PlayerLyrics.kt:28` | `PlayerLyricsTrackTest.kt:93` |
| 7 | Le raccolte sul polso continuano dopo il centesimo brano | c'è | `ContextScreen.kt:242` | `OrologioLongListTest.kt:77` |
| 8 | Con una ricerca senza risultati Pausa resta attiva | c'è | `PlaylistScreen.kt:545` | `PlaylistSearchUiTest.kt:110` |
| 9 | La risposta alla ricerca di prima non finisce sotto le parole nuove | c'è | `SearchScreen.kt:72` | `OrologioSearchTwiceTest.kt:103` |
| 10 | Cerca dice se la pagina dopo non arriva, con Riprova | c'è | `SearchScreen.kt:450` | `L10SearchPagingUiTest.kt:81` |
| 12 | La coda aperta sul polso segue il brano | c'è | `QueueScreen.kt:33` | `OrologioQueueFollowsTest.kt:158` |
| 13 | La X della ricerca ha il suo nome per TalkBack | c'è | `PlaylistScreen.kt:1146` | `PlaylistSearchUiTest.kt:98` |

### `fuori-schermata`

| Difetto | Che cosa chiude | C'è | Dove | Prova |
|---|---|---|---|---|
| 1 | Pausa del widget mette in pausa e basta | c'è | `NowPlayingWidget.kt:106` | `I06MediaBrowseIngressTest.kt:813` |
| 2 | «Metti questo brano» cerca le parole | c'è | `MediaBrowseTree.kt:1019` | `SpokenRequestTest.kt:136` |
| 3 | Auto appena accesa: Playlist e il primo titolo aspettano Spotify | c'è | `OnlineWait.kt:16` | `AutoShelvesTest.kt:107` |
| 4 | Sotto Download ci sono solo i brani che sono sul telefono | c'è | `MediaBrowseTree.kt:779` | `AutoShelvesTest.kt:156` |
| 5 | Avanti e Precedente del widget chiedono alla cassa | c'è | `PreviousSong.kt:52` | `PlaybackCoherenceTest.kt:523` |
| 6 | Tornati su Stabile, una beta non arriva più al polso | c'è | `WatchUpdateCoordinator.kt:366` | `WatchUpdateCoordinatorTest.kt:152` |
| 8 | Aria: un'aggiunta rifiutata resta rifiutata | c'è | `BridgeState.kt:105` | `ManualOfflineBridgeHostTest.kt:175` |
| 9 | Un link a un brano scaricato si apre senza rete | c'è | `MainViewModel.kt:3506` | `OldDownloadsPhoneTest.kt:320` |
| 10 | «Salta questa versione» chiude l'avviso | c'è | `UpdatePrompt.kt:87` | `DeviceConditionsTest.kt:109` |
| 11 | «In attesa dell'orologio» se ne va quando ha risposto | c'è | `WatchUpdateNotifications.kt:148` | `WatchUpdateCoordinatorTest.kt:83` |
| 12 | TalkBack legge brano, artista e attesa | c'è | `MediaWidgetUpdater.kt:110` | `Lettore2112WidgetTest.kt:386` |
| 13 | Avvisi dell'orologio nella lingua dell'app prima di Android 13 | c'è | `WatchUpdateNotifications.kt:54` | `DownloadNotificationLanguageTest.kt:47` |
| Rilettura | Ogni elenco dell'auto risponde entro otto secondi | c'è | `SharedReadings.kt:16` | `SharedReadingsTest.kt:23` |
| Rilettura | Quel che si decide dopo vince sulla ricerca a voce | c'è | `SpokenRequest.kt:51` | `SpokenRequestTest.kt:505` |
| Rilettura | Una ricerca fallita non è «Nessun risultato» | c'è | `MediaBrowseTree.kt:1338` | `SpokenRequestTest.kt:146` |
| Rilettura | «Aggiungi alla playlist» spento quando Spotify non si raggiunge | c'è | `MainViewModel.kt:2621` | `SharedTrackCardTest.kt:120` |
| Commit 06afb2d7 | Una pausa durante la ricerca a voce ferma anche il Play arrivato con le parole | rifatto in `voce` | `SpokenRequest.kt:90` | `SpokenRequestTest.kt:444` |
| Commit 7c23620e | Preparare un titolo lascia la musica sulla cassa: passa al telefono solo al Play | rifatto in `voce` | `MediaBrowseTree.kt:1050` | `SpokenOnASpeakerTest.kt:139` |
| Commit 10ce8d4e | La ricerca in auto ha una sola attesa di circa otto secondi | c'è | `SharedReadings.kt:45` | `SharedReadingsTest.kt:57` |
| Commit 53b1ea47 | Un brano di Download che c'è ancora si apre anche se la raccolta è cambiata | c'è | `BrowseOccurrence.kt:19` | `I06MediaBrowseIngressTest.kt:391` |
| Commit 611516c0 | Fermata la beta, se ne va anche il suo avviso e lo stato è giusto | c'è | `WatchUpdateNotifications.kt:148` | `WatchUpdateCoordinatorTest.kt:208` |

### Aggiunte dell'unione

| Difetto | Che cosa chiude | C'è | Dove | Prova |
|---|---|---|---|---|
| Aggiunta 1 | Un brano ritirato da Spotify che un'altra raccolta ha resta anche in questa | c'è | `WatchDownloadFiles.kt:131` | `VecchiDownloadOrologioTest.kt:129` |
| Aggiunta 2 | I brani aggiunti a una playlist partono con la sessione di chi li ha aggiunti | c'è | `I08CollectionWriteLease.kt:22` | `I08CollectionWriteLeaseTest.kt:69` |
| Aggiunta 2 | Senza una sessione da tenere non parte niente | c'è | `I08CollectionWriteLease.kt:22` | `I08CollectionWriteLeaseTest.kt:88` |
| Corretto qui | Play e Pausa mandati a una cassa valgono contro un titolo ancora in cerca | rifatto in `voce` | `MainViewModel.kt:811` | `ConnectCommandTest.kt:128` |

### Dopo le due letture dell'unione

| Difetto | Che cosa chiude | C'è | Dove | Prova |
|---|---|---|---|---|
| Orologio 1 | Una lista ancora da leggere cade con qualunque pausa: controlli di sistema, tasto delle cuffie, timer | c'è | `WatchDecisions.kt:13` | `WatchPlaybackServiceTest.kt:452` |
| Orologio 1 | Una telefonata non fa cadere niente | c'è | `WatchPlaybackService.kt:77` | `WatchPlaybackServiceTest.kt:483` |
| Orologio 1 bis | Il passaggio della musica dal telefono cade con un'altra scelta | c'è | `ActivePlayback.kt:136` | `WatchPlaybackServiceTest.kt:796` |
| Orologio 1 bis | Con una pausa cade, e si ferma il telefono | c'è | `ActivePlayback.kt:139` | `WatchPlaybackServiceTest.kt:812` |
| Orologio 2 | Il rifiuto dell'account si ricorda anche se con lui finisce la vecchia sessione | c'è | `I12CommandDelivery.kt:116` | `OrologioNuovoTelefonoVecchioTest.kt:183` |
| Orologio 3 | Un download fermo a metà di un blocco si lascia dopo 30 secondi di silenzio | c'è | `downloads.rs:605` | `downloads.rs:1044` |
| Orologio 3 | Un download fermato smette subito, anche in attesa della rete | c'è | `downloads.rs:507` | `downloads.rs:1074` |
| Orologio 4 | Di due copie di fila ognuna è un ascolto | c'è | `engine.rs:2434` | `engine.rs:4255` |
| Orologio 5 | Un brano portato da un'altra raccolta suona anche senza rete | c'è | `LocalControls.kt:540` | `LocalQueueTest.kt:443` |
| Orologio 6 | Passato un quarto d'ora di chiamata la musica non torna da sola | c'è | `LocalControls.kt:305` | `WatchPlaybackServiceTest.kt:554` |
| Ascolti | La coda degli ascolti si segna un byte per riga, senza aspettare il disco | c'è | `events.rs:483` | `events.rs:916` |
| Telefono 8 | Una riga presa dal telefono non è fra quelle che mancano | c'è | `TrackList.kt:34` | `TrackListTest.kt:62` |
| Telefono 8 | Una riga in più sulla pagina la fa rileggere | c'è | `PlaylistEdits.kt:324` | `PlaylistEditsTest.kt:309` |

### Dopo la terza lettura

| Difetto | Che cosa chiude | C'è | Dove | Prova |
|---|---|---|---|---|
| Terza 1 | Una pausa sul telefono durante il passaggio ferma il recupero | c'è | `ActivePlayback.kt:173` | `WatchPlaybackServiceTest.kt:847` |
| Terza 2 | La musica chiesta con le cuffie non parte dall'altoparlante, neanche a lettore spento | c'è | `WatchDecisions.kt:49` | `WatchPlaybackServiceTest.kt:512` |
| Terza 3 | Le cuffie perse durante il passaggio non fermano il telefono | c'è | `ActivePlayback.kt:153` | `WatchPlaybackServiceTest.kt:823` |
| Terza 4 | Un brano di un'altra raccolta suona anche se della sua lista non c'è niente | c'è | `LocalControls.kt:528` | `LocalQueueTest.kt:457` |
| Terza 5 | I dati del brano e l'indirizzo del file si aspettano per 30 secondi | c'è | `downloads.rs:526` | `downloads.rs:1065` |
| Terza 6 | La coda aperta segue la seconda di due copie uguali | c'è | `QueueScreen.kt:58` | `OrologioQueueFollowsTest.kt:107` |

### `voce`

| Difetto | Che cosa chiude | C'è | Dove | Prova |
|---|---|---|---|---|
| Telefono 1 | Le cuffie tolte chiudono la ricerca | c'è | `PlaybackService.kt:143` | `PlaybackServiceReviewTest.kt:5249` |
| Telefono 2 | Un gesto al polso conta quando arriva, non dopo la fila | c'è | `PhoneWearBridge.kt:771` | `WatchSelectionTest.kt:434` |
| Telefono 3 | Preparare un titolo non toglie la musica alla cassa, nemmeno ad app appena aperta | c'è | `MediaBrowseTree.kt:1050` | `SpokenOnASpeakerTest.kt:177` |
| Telefono 4 | Se il titolo non arriva, la vecchia musica non riparte | c'è | `MediaBrowseTree.kt:1031` | `SpokenRequestTest.kt:158` |
| Telefono 5 | Salti, cursore, altra scelta e schermata ricreata | c'è | `SpokenRequest.kt:90` | `OldRequestsTest.kt:119` |
| Telefono 6 | Dopo aver lasciato una cassa un comando non va più a lei | c'è | `PhoneWearBridge.kt:746` | `WatchSelectionTest.kt:312` |
| Telefono 7 | «Annulla» resta valido se la coda non cambia | c'è | `QueuePutBack.kt:39` | `QueuePutBackTest.kt:121` |
| Telefono 9 | Download in auto controlla l'account una volta per richiesta | c'è | `MediaBrowseTree.kt:779` | `AutoShelvesTest.kt:203` |
| Telefono 10 | Il titolo che aspetta si libera alla scadenza e alla chiusura | c'è | `MediaBrowseTree.kt:1050` | `SpokenRequestTest.kt:353` |
| Ritocco | Il Play di un altro non fa cadere la ricerca | c'è | `SpokenRequest.kt:100` | `SpokenRequestTest.kt:269` |
| Ultima lettura 1 | Un titolo trovato prima di sapere dov'è la musica parte col Play di chiunque | c'è | `SpokenRequest.kt:62` | `SpokenRequestTest.kt:381` |
| Ultima lettura 2 | I 30 secondi passano anche mentre il telefono dorme | c'è | `SpokenRequest.kt:51` | `SpokenRequestTest.kt:367` |
| Ultima lettura 3 | Se Android nega l'audio a un titolo, l'auto lo dice | c'è | `MediaBrowseTree.kt:1067` | `SpokenRequestTest.kt:413` |
| Ultima lettura 4 | Il cursore dal polso va alla cassa che ha la musica | c'è | `PhoneWearBridge.kt:927` | `WatchSelectionTest.kt:312` |
