# Pagine del telefono: correzioni del 23 dicembre

Ramo `t3/fluidify-pagine-23-12`, da `e08af88b`, con dentro la base `b76a6b2f` (senza rete compresa). Tre giri: il
primo, quello dopo la revisione ([`REV-PAGINE.md`](../revisioni/APP-21-12/REV-PAGINE.md)) e uno breve dopo la seconda
([`REV-PAGINE-2.md`](../revisioni/APP-21-12/REV-PAGINE-2.md)), che è il capitolo qui sotto. Parte dai rapporti [`G1.md`](../revisioni/APP-21-12/G1.md) e
[`G1G2-bis.md`](../revisioni/APP-21-12/G1G2-bis.md), con le decisioni di Alessio (titoli di sezione, «…» ovunque, brano in
corso) e quelle dell'orchestratore («Segui» di vetro, tessere della Home tutte uguali).

*Dove sono i file.* In `app/src/main/java/dev/lelonio/square/ui/`. Le prove nuove sono `Pagine2312Test`,
`PagineInsiemeTest`, `PagineMisureTest` e `home/ReleaseCardTest`, in `app/src/test/…/ui/`. Le immagini sono in
`/home/builder/verifiche-private/fluidify-revisione-app-21-12/pagine-dopo/`: cartelle `prima/` e `dopo/`, e una pagina sola
con tutte le schermate affiancate, **`TUTTE.html`** (in ogni coppia, a sinistra com'era). `TUTTE*.png` sono i fogli con
quelle di adesso.

## Che cosa cambia per chi usa l'app

- **Una riga sola per i brani**, dappertutto: copertina, nome, artista e durata, «E», scaricato, il «…» in fondo. Il brano
  in corso è in grassetto, su un fondo leggero, con l'onda. Cronologia e Statistiche ora hanno il menu, e i brani del mese
  si toccano per ascoltarli.
- **Un margine solo.** Titoli, copertine, filtri e campi cominciano tutti a 20 dal bordo. Prima erano sei misure, da 16 a 40.
- **Un solo modo di dire «qui non c'è niente»** o «non ha funzionato»: un simbolo, una frase, un tasto.
- **Home:** tessere tutte uguali; i segnaposto sono alti come quello che arriva, e la pagina non scende più da sola.
- **Cerca:** i risultati restano mentre si scrive, un po' attenuati, invece di sparire a ogni lettera.
- **Libreria:** sotto ogni nome c'è che cos'è (Playlist, Album, Artista); un filtro vuoto spiega come riempirlo; gli
  artisti sono tondi anche lì; il filtro scelto resta in vista.
- **Playlist, album, artista:** col telefono girato Play e i primi brani si vedono; il titolo si legge anche su una
  copertina nera col tema chiaro; Play è spento finché non c'è niente da suonare.
- **Cronologia e Statistiche** non si svuotano più al brano dopo, tornando nell'app o cambiando mese. Anche le Statistiche
  tengono la barra in basso e il mini lettore.
- **Foglio «Aggiungi a una playlist»:** in cima c'è «Nuova playlist»; l'esito sta in fondo e le righe non si spostano
  sotto il dito.
- **Amici:** il campo per aggiungere un amico è largo quanto il riquadro e resta sopra la tastiera.
- **Telefono girato:** il foglio «Aggiungi» si apre intero, il brano condiviso dice come si chiama, «Aggiungi un amico»
  non è più tagliato.

## Il giro breve, 24 dicembre

| Voce | Prima | Adesso | File | Prova |
|---|---|---|---|---|
| D1 | «Fluidify» nella barra della Home a 2,1–2,3 su copertina nera di giorno e bianca di notte | È il titolo dell'engine, come in Libreria e in Cronologia: gira da solo al chiaro e allo scuro. Il disco del logo resta nella pagina e scorre via. Nessuna ombra in più, anzi una in meno | `home/HomeScreen.kt` | `HomeBarTest` |
| D2 | Uscite: la copertina si misurava senza il 10% per lato, le parole cominciano al 5 | `width / 20` | `components/SoftCover.kt` | `aCoverIsMeasuredAsFarAsItsWordsGo` |
| D3 | Cambiando lingua, testo o tema del telefono, lo sfondo ripartiva dal viola | Resta quello che c'era | `SquareApp.kt` (`AppBackdrop`) | `thePagesBackdropIsKept…` |
| D4 | Lettore aperto, un brano senza copertina e poi uno con: un vuoto scuro e uno scatto | L'alone resta e la copertina ne esce. L'apertura è immediata come prima | stesso | `inTheOpenPlayerACoverComesOut…`, `thePlayersBackdropIsThereAtOnce` |
| D5 | «Nuova playlist»: se il brano non ci andava a foglio chiuso, nessuno lo diceva; se il foglio era di un altro brano, spariva la sua conferma | Il foglio aperto non si tocca. Un avviso dice «La prima: non aggiunto a Nuova», il perché se manca la rete, e «Riprova». Vale per ogni aggiunta col foglio chiuso nel mezzo, e per un album che si ferma a metà | `MainViewModel.kt` (`addBehindTheSheet`), `RootMenus.kt` | `NewPlaylistTest`, sei prove |
| Ritocco 1 | Impostazioni: 26 sopra i titoli | 20 sopra e 8 sotto, come dappertutto | `settings/SettingsPieces.kt` | `aSectionHasTheSameAir…` |
| Ritocco 2 | Scheda «Info» del lettore: «1,2M» | «1,2 Mln», come nella pagina artista | `player/ArtistInfoView.kt` | `listenersAreCountedInThePlayer…` |
| Ritocco 3 | Nel riquadro «Aggiungi» del lettore mancava «Nuova playlist» | C'è, con le regole di A5 e di D5, e guarda la rete prima di chiedere il nome | `player/PlayerScreen.kt`, `SquareApp.kt` | `aPlaylistIsMadeFromThePlayerToo` |
| Ritocco 4 | `HeartTest.theCopyOfLikedSongs…` cadeva ogni tanto | Era un difetto vero, già corretto: vedi sotto | `data/ContextCacheStore.kt` | `aCopyReadWhileItIsWritten…` |

**D1, il passaggio.** Il nome scivola da accanto al disco al centro della barra rimpicciolendo, in un pezzo solo, come fanno
gli altri titoli. Il disco esce con la pagina. Il nome è grande come «Libreria» (34 invece di 30) e, come prima, non cresce
col testo del telefono. Immagine: `scelte-alessio/dopo-marchio-home.png`.

**D1, i numeri.** Su copertina nera e bianca il nome è fra 16 e 19, nei due temi. Sulle 39 copertine del revisore, ferme in due
punti, sta sotto 3 solo su quattro divise a metà fra chiaro e scuro (nero e bianco, blu e giallo, ciano e nero, scacchi: 2,3–3,0): lì
l'engine tiene il lato del tema, in tutte le pagine. È un titolo da 21 in grassetto, il suo minimo è 3.

**La sonda nelle prove.** Finora nel banco la sonda dell'engine non leggeva, quindi nessuna immagine mostrava le barre che
girano. `HomeBarTest` la fa leggere: chi vuole provare un'altra barra può copiare `settle()` da lì.

**`HeartTest`.** Non era lentezza: col motore che risponde dopo cinque secondi passa lo stesso. La causa era nella copia
di una playlist sul telefono. Veniva riscritta al suo posto, e chi la leggeva in quell'istante ne trovava mezza e la buttava: la copia dei «Brani che ti piacciono» spariva, e all'apertura dopo si rileggeva da
capo. «Senza rete» l'ha già corretto scrivendo accanto e sostituendo in un colpo solo. Ripetuta col processore pieno: con la
scrittura di prima cade 6 volte su 150, sempre con la copia sparita; con quella di adesso mai, su 230. Ho aggiunto la prova che
mancava.

**Resta da sapere, sul tablet.** Con il pannello del lettore aperto, il nome nella barra della Home è al centro della finestra e
non della pagina, come già in Libreria. Prima era al centro della pagina. È fra le richieste all'engine.

**Corse:** `ui` delle classi toccate, di quelle che disegnano la Home, del lettore, delle Impostazioni e senza rete: 872
prove, 0 cadute, 1 saltata (chiede il motore di Soloist). `checkReleaseManifestComponents` passa. Rimessi i difetti in una copia: cadono le
prove di ognuno, quella della barra a 2,1 e 2,3, gli stessi numeri del revisore.

## Il giro dopo la revisione

### I difetti che bloccavano

| Voce | Prima | Adesso | File | Prova |
|---|---|---|---|---|
| P1 | Lo sfondo del lettore nasceva scuro a ogni apertura e prendeva colore dopo | C'è dal primo fotogramma, come prima di questo ramo. La dissolvenza resta per le pagine e fra una copertina e l'altra | `SquareApp.kt` (`AppBackdrop`) | `thePlayersBackdropIsThereAtOnce`, `thePagesBackdropGrows` |
| P1 | Gialla, poi un brano senza copertina, poi blu: tornava la gialla | Riparte dalla luce dell'app | stesso | `aSongWithNoCoverIsNotFollowed…` |
| P2 | Cerca si apriva a metà lista | La risposta nuova si legge dalla cima; tornando sulla pagina la lista è dov'era | `search/SearchScreen.kt` | `anotherAnswerIsReadFromItsTop`, `anAnswerIsWhereItWasLeft` |
| P3 | Artisti non tondi a 420 e 340 dpi (S25 e Tab S9) | Un cerchio vero, `Round`, in Cerca, Libreria, Home, pagina artista, foto dell'account e immagini del Wrapped. La causa è nell'engine: vedi le richieste | `components/Artwork.kt` | `anArtistIsRoundOnAnS25`, `…OnATabS9` |
| P4 | Playlist chiusa e telefono girato: la lista saltava al primo tocco | La testata resta chiusa in proporzione | `library/PlaylistScreen.kt` | `aClosedRecordStaysWhereItIs…` |
| P5 | Uscite: con la sola sfocatura 11 copertine su 39 sotto il minimo | Tutte e 39 sopra 4,5. Il velo si ferma al 14%; dove non basta i colori della copertina vanno verso la sua tinta media, e la scheda resta chiara o scura com'era | `components/SoftCover.kt` (`CoverWords.calm`) | `theCoversOfTheReviewAreAllRead`, `aCoverOfTwoSides…` |

**Un difetto in più, trovato dalla corsa completa.** Nelle uscite le parole potevano diventare scure un fotogramma prima che
la copertina chiara ci fosse sotto, se in quel momento qualcos'altro faceva ridisegnare lo schermo. È caduta una volta sola
`aCoverThatComesLate…`. Ora le parole seguono la copertina disegnata nella scheda e non l'ultima arrivata, e la prova
ridisegna apposta in quel momento: col codice di prima cade tre volte su tre.

**P5 in numeri.** Delle 39 copertine 23 non hanno bisogno di niente, 3 del solo velo leggero, 13 anche della tinta media:
sono scacchi, metà nere e metà bianche, un faro nel buio, macchie di colori a caso. Delle sette copertine verosimili ne
hanno bisogno due, il tramonto (40%) e la terracotta (6%).

### Le voci dello stesso giro

| Voce | Adesso | Prova |
|---|---|---|
| A1 | Home e Libreria non caricate: la stessa pagina d'errore delle altre (`PageFailure`), con «Impostazioni» sotto | `aPageThatCouldNotBeReadIsTheSame…` |
| A2 | «Riepilogo parziale» sta sempre sotto il mese e scorre con la pagina: non copre più niente | `ListeningStatsPageTest` |
| A3 | Brano condiviso in finestra divisa: i due tasti uno sopra l'altro, il nome si legge | `aSharedSongIsReadInHalfAScreen` |
| A4 | Cronologia: tornando da un album la lista è dov'era | `theHistoryIsWhereItWasLeft` |
| A5 | «Nuova playlist» è spenta mentre si copia un album. Il brano è quello di quando la si tocca: ci va anche se intanto il foglio è chiuso o aperto per un altro | `aNewPlaylistIsNotAskedFor…`, `aNewPlaylistTakesTheSong…` |
| A6 | «Brano del mese» ha il «…», l'onda e «In riproduzione», e senza rete dice perché non parte | `theSongOfTheMonthSaysWhatARowSays` |
| A7 | In Cerca il filtro resta finché arriva la risposta; quello scelto nell'attesa vale per lei. In Cronologia le righe si attenuano come in Cerca, ma non quando entra un brano nuovo | `aFilterStaysUntilTheNextAnswer…` |
| A8 | Segni «scaricato» e «non riuscito» sopra 3 anche sul brano in corso. Righe piccole delle pagine di playlist, album e artista misurate sul colore di quella pagina, non su quella del brano che suona. Il titolo lungo: vedi sotto | `theSignsOfARowAreSeenOnEveryCover` |
| A9 | Quando è stato ascoltato un brano si legge intero: due righe se serve | `whenASongWasHeardIsReadWhole` |
| A10 | «Altro per Notturno sul lago», in otto lingue | `everySongOfAPlaylistHasItsDots` |
| A11 | Android 8: 932.110 resta 932.110 | `PagineMisureTest` su Android 8.0, 8.1 e 16 |

### Le pagine una accanto all'altra

| Che cosa | Adesso, dappertutto | Prova |
|---|---|---|
| Colonna sul tablet | 760, coi margini fuori (`Modifier.pageColumn`) | `onATabletEveryPageOfRows…` |
| Tessere | 152, angolo 20, nome semigrassetto da 17. Home e pagina artista usano lo stesso pezzo, `ShelfTile` in `components/Shelf.kt` | `aRecordIsTheSameTile…` |
| Aria dei titoli di sezione | 20 sopra e 8 sotto, anche con un tasto accanto. Anche in Home, dove erano 30 e 14 e i titoli restano da 28 | `aSectionHasTheSameAir…` |
| Titoli dei fogli | 17 | `everySheetIsNamedAlike` |
| Margini | 20: avviso senza rete, nota della Cronologia, chiave personale in Cerca | `theNoteOfTheHistoryIsAtTheMargin` |
| Etichetta della scheda condivisa | «Brano condiviso», non in maiuscolo | `aSharedSongIsSaidAsTheRest` |
| Libreria | Griglia ed elenco cominciano alla stessa altezza | `theLibraryStartsAtTheSamePlace…` |
| Barra in alto | Una sola: quella sfocata dell'engine. Vedi sotto | `theBarOfHomeIsNoLid`, `theTopOfHomeIsThePagesOwn` |

**La barra in alto.** L'unica diversa era la Home: sopra la sfocatura aveva una fascia piena, nera di notte e bianca di
giorno, e una sfumatura scura in cima anche da ferma. Non ci sono più: ora la Home usa la stessa sfocatura dell'engine, con
le stesse misure. **La Libreria era già a posto:** nelle immagini del primo giro la barra mancava per un difetto della prova,
che fotografava il fondale di un passo prima. Con uno scatto a vuoto in più si vede, uguale a Cronologia e Statistiche.
Sotto Android 13 tutte e tre hanno la fascia di vetro di prima, senza quella piena. *Dal 24 dicembre la Home usa la barra
intera dell'engine, titolo compreso: vedi D1.*

**Le prove che non vedevano i difetti.** Degli undici che la revisione aveva rimesso senza far cadere niente, adesso ne cade
una per ciascuno: «…» e menu in Cronologia e Statistiche, artisti tondi in Cerca e in Libreria, il filtro intero, la spunta
giusta fra due playlist con lo stesso nome, il primo sfondo che cresce, il titolo accanto al pannello, «Riprova» nelle
pagine non lette, Cerca senza rete, «Segui» di vetro e il tasto della cronologia di chi non è entrato.

**Il titolo lungo di una playlist.** Avevo scritto «almeno 4,5»: vale per una copertina di un colore solo. Su una
copertina a macchie, a fuoco, il revisore ha misurato 3,85–4,4. È un titolo da 28 in grassetto, per cui il minimo è 3:
resta così, perché per arrivare a 4,5 la sfumatura salirebbe su quasi tutte le copertine.

## Voce per voce

«Prova» è una prova automatica vista cadere sul codice di partenza per quel difetto; «immagine» vuol dire guardato nelle
schermate, prima e dopo.

### Tutte le pagine

| Voce | Prima | Adesso | File | Come l'ho controllato |
|---|---|---|---|---|
| G1-16 | In Libreria ricerca e filtri rientrati a 40 | Al margine del titolo, 20; filtri fino al bordo | `library/LibraryScreen.kt`, `components/PageFilters.kt` | Prova `andInTheLibrary` |
| G1-17 | Titoli di sezione in quattro misure, in Cerca e Statistiche maiuscoli | 28 in Home, 17 altrove, letti da TalkBack come titoli | `components/PageMeasures.kt` (`SectionTitle`) | Prova `aSectionIsNamedInOneSizeOutsideHome` |
| G1-18, M1, S2, S3 | Il brano disegnato in quattro modi, «…» solo in Cerca | `SongRow` in tutte le liste; `CollectionRow` per artisti, album e playlist | `components/TrackRow.kt`, `components/SongsNow.kt` | Prove `aSectionAndItsRows…`, `andSoTheyDoInAPlaylist`, `everySongOfAPlaylistHasItsDots`, `theSongThatIsPlaying…` |
| G1-34 | Cinque forme per «vuoto» ed «errore», «Riprova» in quattro stili | `PageMessage`, uno solo | `components/PageMessage.kt` | Immagini |
| G1-46 | Angolo delle copertine 10 o 8 | 8 in ogni elenco | `components/TrackRow.kt` | Immagini |
| M4 | Tre file di filtri fatte a mano | Una sola, `PageFilters`. È una scelta: vedi sotto | `components/PageFilters.kt` | Immagini |
| nuovo | Toccando l'ultimo filtro la fila tornava all'inizio, e il filtro scelto era tagliato | Resta dov'è e quello scelto si vede intero | `components/PageFilters.kt` | Prova `theFilterThatWasChosenComesOutWhole`, riscritta: la prima scorreva la fila da sola |
| nuovo | Brano in corso: sul suo fondo leggero la riga piccola scendeva a 4,2 con una copertina nera di giorno | Un po' più piena, solo in quella riga: almeno 4,5 | `components/TrackRow.kt` | Prova `itsQuietLineIsRead…` |
| nuovo | Col testo da 150% in su i nomi erano tre parole e tre puntini | Due righe | `components/TrackRow.kt` | Immagini `testo200` |

### Home

| Voce | Prima | Adesso | File | Come l'ho controllato |
|---|---|---|---|---|
| S5 | Brani 128, playlist 152 | Tutte 152, stesso angolo e stessa ombra | `home/HomeScreen.kt` (`ShelfTile`) | Prova `theTilesOfHomeAreAllOfOneSize` |
| G1-27 | Segnaposto più bassi del contenuto: la pagina scendeva di 307 | Stesse misure, anche col testo grande | `home/HomeScreen.kt` (`SkeletonSection`) | Prova `aPlaceholderIsAsTall…` |
| G1-14 | Uscite con copertina chiara: artista a 2,4, sotto un velo nero al 42% su tutte | **B leggera**: parole nere sulle copertine chiare e bianche sulle altre, a inchiostro pieno, sulla copertina sfocata. Nessun velo; al massimo il 14% sulle poche a metà strada, e poi i colori verso la loro tinta media | `components/SoftCover.kt` (`CoverWords`), `home/HomeScreen.kt` (`FeedCard`) | `ReleaseCardTest`, `PagineMisureTest`; `pagine-uscite-2.png` |
| nuovo | Dietro le uscite la copertina non era sfocata: era letta a 24 dp e ingrandita 15 volte, e si riconoscevano il disegno e le scritte. Su ogni Android | Sfocata davvero, con la stessa sfocatura dello sfondo delle pagine: una volta per copertina, mentre si carica | `components/SoftCover.kt`, `components/BlurTransformation.kt` | `ReleaseCardTest` su Android 8, 11 e 16 |
| G1-43 | «Le tue playlist» senza playlist; «Riascolta» fra le uscite; pagina d'accesso che non scorre | Non ci sono più; l'accesso scorre, anche in Libreria | `home/HomeScreen.kt`, `library/LibraryScreen.kt` | Prova `homeNamesOnlyWhatItHas`; immagini |
| B-08 | Un titolo lungo finiva sotto il pannello del tablet | Si ferma prima | `home/HomeScreen.kt` (`Heading`) | Prova `aLongHeadingStays…` |
| G1-36 | Stellina del Wrapped invisibile nel filtro scelto | Nell'inchiostro del filtro | `wrapped/WrappedHome.kt` | Immagini `wrapped` |

### Cerca

| Voce | Prima | Adesso | File | Come l'ho controllato |
|---|---|---|---|---|
| G1-09 | A ogni lettera i risultati sparivano | Restano, attenuati, finché arrivano i nuovi. Mai quelli di un altro account | `requests/SearchRequestCoordinator.kt`, `search/SearchScreen.kt` | Prova `whatWasFoundStays…`; per la Cronologia `anotherWordKeepsTheRows…` |

### Libreria

| Voce | Prima | Adesso | File | Come l'ho controllato |
|---|---|---|---|---|
| G1-24 | «0 album» e pagina bianca | Una frase per filtro, e come si riempie | `library/LibraryScreen.kt`, `strings_pagine.xml` | Prova `aFilterWithNothing…` |
| G1-26 | Artisti quadrati | Tondi | `library/LibraryScreen.kt` | Prova `anArtistIsRound…` |
| G1-29 | Griglia ed elenco si scambiavano di colpo | Dissolvenza, come fra i filtri | `library/LibraryScreen.kt` | Dal codice: da guardare in movimento |
| G1-30 | Fila degli artisti tagliata al margine, senza ombra | Arriva al bordo, l'ombra c'è | `library/LibraryScreen.kt` | Prova `theArtistsOfTheLibrary…` |
| B-05 | Col testo grande l'ordine era «Aperte di rec…» | Il conteggio va su una riga sua, l'ordine si legge intero | `library/LibraryScreen.kt` | Prova `theOrderIsReadWhole…` |
| M5 | Non si capiva se una riga era un album o una playlist | Il tipo sotto il nome | `library/LibraryScreen.kt` | Prova `aRowOfTheLibrary…` |
| G1-15 | «Brani scaricati» e «File sul telefono»: segno a 2,3 di giorno | Sempre sopra 3 | `components/Artwork.kt` | Prova `theSignOnTheAppsOwnTiles…` |
| G1-31 | Mosaico con caselle vuote senza rete | Usa le copertine sul telefono | `components/Artwork.kt` | Dal codice: stessa funzione delle copertine singole |
| nuovo | Cronologia e Statistiche, una sotto l'altra: segno grigio e segno colorato, distanze diverse fra griglia ed elenco | Uguali | `library/history/ListeningHistoryPage.kt`, `library/LibraryScreen.kt` | Immagini |

### Playlist, album, artista

| Voce | Prima | Adesso | File | Come l'ho controllato |
|---|---|---|---|---|
| G1-10 (ponte) | Telefono girato: Play sotto il bordo. Tablet: titolo fuori asse rispetto alla lista | La testata si abbassa con la finestra e finisce sopra il mini lettore; titolo e tasti in mezzo alla lista | `library/PlaylistScreen.kt` (`heroHeight`) | Prova `playIsOnTheScreen…`; immagini `girato` e `tablet` |
| nuovo | Telefono girato e tablet: una riga netta dove finiva la testata | Non si vede più | `library/PlaylistScreen.kt` | Immagini |
| B-01 | Titolo nero su copertina nera: 1,1 col testo al 200%, 2,2 al 100% | Almeno 4,5 su una copertina di un colore solo. La sfumatura sale con le parole, e solo sulle copertine che la chiedono. Il velo sotto i tasti in alto resta dov'è | `library/PlaylistScreen.kt` (`heroFadeRise`) | Prove `aLongTitleIsRead…`, `andWithLetters…`, `andOverAWhite…`, `andTheSignsOfItsBar…`, `PagineMisureTest` |
| B-03 | «Riproduci» acceso su una raccolta vuota | Play e Casuale spenti finché non c'è un brano, sulla copertina e nella barra | `library/PlaylistScreen.kt` | Prova `playIsOffUntil…` |
| G1-04 | Casuale acceso e «Scaricato» sulla copertina: un'icona grigia, più spenta di quando è spenta. TalkBack diceva lo stesso nei due casi | Acceso è il vetro, nel colore della copertina come Play e come nella barra chiusa; l'icona resta piena. TalkBack dice se è attivo. Non era fra le voci assegnate: nessuno l'aveva presa | `library/PlaylistScreen.kt` (`CircleAction`, `DownloadAction`) | Prove `theShuffleThatIsOn…`, `andByDay`; immagine `raccolta-stato · suona` |
| nuovo | Telefono girato: i brani sono una striscia sotto il lettore, e il dito sulla copertina non faceva niente | La pagina scorre anche col dito sulla copertina | `library/PlaylistScreen.kt` | Prova `thePageGoesUnderAFinger…` |
| B-06 | Due tasti pieni attaccati, frase con «lettura. · 3 non riusciti» | Due righe, spazi, un solo tasto pieno | `library/PlaylistScreen.kt` | Immagine `raccolta-stato · parziale` |
| S4 | «Segui» e Play entrambi pieni | «Segui» di vetro | `library/PlaylistScreen.kt` (`FollowPill`) | Immagine `artista` |
| G1-37 | Riga sotto il titolo a sinistra quando va a capo | Centrata | `library/PlaylistScreen.kt` | Prova `whatARecordIs…` |
| G1-38 | Segno «scaricato» a 2,4 | Sopra 3 in Chiaro, Scuro e Nero. L'aveva già risolto G1-13; ora c'è la prova | – | `PagineMisureTest` |
| G1-40 | «69,0M ascoltatori» in ogni lingua | «69 Mln», come lo scrive ogni lingua. Sotto il milione l'italiano non accorcia: «932.110» | `library/PlaylistScreen.kt` | Prova `aLongNumber…`, `PagineMisureTest` |
| G1-05 (il tasto) | Una playlist che non si legge era solo una frase | «Riprova» | `library/PlaylistScreen.kt`, `SquareApp.kt` | Dal codice |

### Cronologia e Statistiche

| Voce | Prima | Adesso | File | Come l'ho controllato |
|---|---|---|---|---|
| G1-07 | Al brano dopo la pagina si svuotava e tornava in alto | Le righe restano, il brano nuovo entra sopra. Un altro account o un archivio cancellato spariscono subito, come prima | `library/history/ListeningHistoryViewModel.kt` | Prova `aNewListenKeeps…` |
| G1-21 | Tornando nell'app o cambiando mese: vuoto, rotella, di nuovo tutto | Al ritorno i numeri restano; un mese sfuma nell'altro | `library/stats/ListeningStatsViewModel.kt`, `ListeningStatsPage.kt` | Prova `returningFromSettings…` |
| G1-29 | «Dettagli» compariva di colpo, accanto a due sezioni che si aprivano | Una sezione sola che si apre, con dentro tutto | `library/stats/ListeningStatsPage.kt` | `ListeningStatsPageTest` |
| G1-39 | Statistiche senza barra né mini lettore, Cronologia sì | Tutte e due | `SquareApp.kt` | Prova `theStatisticsKeepTheBar…` |
| B-09 | Linee fra le righe spostate di 40 | Niente linee: righe come nelle altre liste | `library/stats/ListeningStatsPage.kt` | Immagini |
| B-10 | «Riepilogo parziale» anche senza riepilogo, e schede tagliate di netto | Solo coi numeri, sotto il mese, e scorre con la pagina (A2) | `library/stats/ListeningStatsPage.kt` | Prove `theNoticeIsOnlyThere…`, `theNoticeIsInItsPlace…` |
| nuovo | I minuti ascoltati, nel secondo colore della copertina: con una blu nel Nero erano a 2,2 | Almeno 4,5, sotto qualunque copertina | `library/stats/ListeningStatsPage.kt` (`StatsTotals`) | Prova `bothTotalsAreRead…` |
| B-11 | «Accedi per vedere la cronologia» senza tasto | «Impostazioni», come la gemella | `library/history/ListeningHistoryPage.kt` | Immagine `cronologia · senza-accesso` |

### Fogli, riquadri, sfondo e barra

| Voce | Prima | Adesso | File | Come l'ho controllato |
|---|---|---|---|---|
| G1-08 | «Aggiunto a…» spingeva giù le righe di 76 | Sta in fondo: niente si muove | `player/AddToPlaylistSheet.kt` | Prova `nothingMoves…` |
| M2 | Senza playlist il foglio era un vicolo cieco | «Nuova playlist» in cima: si dà il nome e il brano ci va dentro | `player/AddToPlaylistSheet.kt`, `RootMenus.kt` | Immagini; il giro completo va provato con un account vero |
| G1-42 | Spunta su due playlist con lo stesso nome; 300 righe disegnate insieme | Solo su quella toccata; se ne disegnano poche | `player/AddToPlaylistSheet.kt` | Prova `theSheetDrawsOnly…` |
| B-14 | «Cerca raccolta» in un foglio di sole playlist | «Cerca playlist» | `player/AddToPlaylistSheet.kt`, `strings_pagine.xml` | Immagini |
| G1-33 | Titolo a 22 e righe a 16 | Un margine solo | `player/AddToPlaylistSheet.kt`, `components/FriendsPanel.kt` | Immagini |
| G1-12 | Con la tastiera il campo degli amici spariva | Il campo si misura per primo, scorre l'elenco | `components/FriendsPanel.kt` | Prova `theFieldForAFriendStays…` |
| B-04 | Il campo largo 34 col testo grande | Largo quanto il riquadro, il tasto sotto | `components/FriendsPanel.kt` | Prova `…IsAsWideAsThePanel` |
| G1-41 | Aggiunto un amico, il nome restava scritto | Il campo si svuota | `components/FriendsPanel.kt` | Prova `theFieldIsEmpty…` |
| G1-02 | Brano condiviso col telefono girato: copertina e tasti, il titolo solo scorrendo | Copertina e parole una accanto all'altra, i due tasti affiancati. In verticale e sul tablet era già a posto (D-1) | `components/SharedTrackCard.kt` | Prova `aSharedSongSaysItsName…` |
| G1-35 | Album a 2,9 e etichetta a 3,9; sotto una copertina nera, di giorno, l'etichetta era a 2,2 | Almeno 4,5. L'inchiostro del tema; la luce della copertina sulla scheda cala, e solo con le copertine che coprirebbero le parole | `components/SharedTrackCard.kt` (`sharedLight`) | Prove `aSharedSongIsReadUnder…`, `andUnderAWhiteOne…` |
| G1-23 | Lo sfondo saltava a ogni Play e Pausa | Si ferma dov'è e riparte da lì | `SquareApp.kt` (`driftPhase`) | `PagineMisureTest` |
| G1-28 | «Home» e «Libreria» più grandi di quanto l'engine preveda | Le scritte dell'engine | `SquareApp.kt` | Immagini `testo200` |
| G1-44 | La prima copertina sostituiva lo sfondo di colpo | Dissolvenza, come fra due copertine. Non nel lettore (P1) | `SquareApp.kt` | Prova `thePagesBackdropGrows` |
| G1-45 | Tablet da destra a sinistra: barra dal lato sbagliato | Segue il verso della lingua. Oggi nessuna delle otto lo usa | `SquareApp.kt` | Dal codice |
| G1-49 | Pezzi mai usati e commenti rimasti soli | Tolti | vari | Compilazione |

## Voci già risolte da altri, o non mie

| Voce | Perché |
|---|---|
| G1-32 | Risolta nel lettore con la scelta di Alessio sul vetro sopra le foto (FY-67) |
| G1-47 | «Aggiungi alla coda» e i nomi: ramo dei testi `t3/fluidify-testi-21-12`. Qui Cerca usa già la stessa parola delle raccolte |
| G1-48, e «Apri dashboard Spotify» di B-14 | Stanno in `settings/WebApiSetup.kt`: ramo delle Impostazioni |
| G1-05, le frasi degli errori | Vengono da `MainViewModel`: ramo «senza rete» |
| B-02 | Ramo «senza rete» |

## Visto e lasciato com'è

- **Artista sul tablet:** gli scaffali (Album, Singoli…) finiscono di netto al margine della colonna, invece di correre
  fino al pannello. La lista della pagina è larga quanto la colonna e taglia quello che esce. Si sistema con la testata
  nuova (R40), che rifà la pagina; farlo ora vuol dire riscrivere la lista due volte. Sul telefono arrivano al bordo.
- **La crocetta per svuotare la ricerca** (Cerca e Cronologia): il suo tondo è a 1,8 in Chiaro e a 2,3 nel Nero, sotto il
  3 dei segni. Lo disegna il campo dell'engine: è fra le richieste.
- **L'artista nel mini lettore:** nello Scuro e nel Nero, sopra le righe di una playlist, è fra 3,4 e 3,7; sopra una
  copertina rossa 3,1. Il titolo si legge bene. È `player/FloatingMiniPlayer.kt`, del ramo del lettore: basterebbe
  l'inchiostro secondario un po' più pieno.
- **Titolo nella barra chiusa a 360 dp:** «Musica del …». Ci sono tre tasti accanto: anche questo è della R40.

## Scelte

Le immagini sono in [`scelte-alessio/`](../revisioni/APP-21-12/scelte-alessio/).

- **Uscite della Home, `pagine-uscite-2.png`: B leggera.** Tre colonne: com'era, A leggera (parole bianche, velo al minimo),
  B leggera. A sulle copertine chiare non regge: col velo già al 24% la riga piccola resta fra 2,2 e 3,3. B sta fra 5,3 e
  14,5 senza velo. Gli è stata mostrata, e può cambiarla.
- **Filtri, `pagine-filtri.png`: A,** si scorrono di lato come prima.

**Come decide le parole.** Si guarda solo la parte di copertina che sta sotto di loro, dove la scheda la mostra davvero (su
un tablet è un'altra che sul telefono), e vince l'inchiostro che si legge meglio nel suo punto peggiore; a pari merito il
bianco. Dipende dalla copertina e dal posto delle parole, quindi un ridisegno non lo cambia. Copertina e colore arrivano
insieme, nello stesso fotogramma: finché la copertina non c'è, o se non arriva, le parole sono bianche sul fondo scuro.

**Lo stesso difetto altrove: cercato in tutta l'app, non c'è.** Ogni altro sfondo fatto con una copertina:

| Dove | Com'è fatto |
|---|---|
| Sfondo delle pagine e del lettore (`SquareApp.kt`) | Sfocato davvero, a 128 punti: è la sfocatura presa per le uscite |
| Testata di playlist, album e artista | La copertina intera, a fuoco, sotto la sfumatura |
| Canvas fermi nel lettore e nel pannello | L'immagine intera |
| Widget | Copertina a 512 punti, con una sfocatura sua |
| Orologio | A fuoco di proposito, a 480 punti: la sfoca il vetro |
| Immagini del Wrapped da condividere | A 512 punti, disegnate più piccole |
| Scheda del brano condiviso | Solo i colori della copertina, in sfumatura: anche sotto Android 12, dove il telefono non sfoca |
| Tessere, righe, amici, account | A fuoco, lette alla misura a cui si disegnano; al peggio, in Libreria su certe finestre, ingrandite di un quinto |

## Richieste all'engine

1. **Testata delle playlist (R40, ST-07).** Quella dell'app è un ponte. Da portare nell'engine: l'altezza che segue la
   finestra (col telefono girato la testata finisce sopra la barra), la sfumatura che parte da dove cominciano le parole
   (B-01), e niente riga netta dove finisce.
2. **Wrapped, testata su due righe (B-14).** Al 200% perde l'anno: «Il tuo Wrapped …». La disegna il visore di storie.
3. **`FluidSectionHeader` scrive sempre maiuscolo.** Per questo c'è `SectionTitle` nell'app: con una versione a 17 e non
   maiuscola si potrebbe togliere.

4. **Un angolo appena sotto la metà del lato** (P3). Chi chiede un cerchio scrivendo metà del lato in dp ottiene, a certe
   densità, un raggio più corto di mezzo pixel: 46 dp a 420 dpi sono 121 punti, e 23 dp ne sono 60,4 invece di 60,5.
   `ContinuousCornerShape` allora non lo tratta più da capsula e lo stringe (`roundedEquivalent`, per 0,82): il cerchio
   diventa un quadrato morbido. Succede a 340, 360, 420 e 440 dpi. Basta contare come metà un raggio che ne dista meno di
   un punto. Nell'app il rimedio è `Round`; chiunque altro scriva `size / 2` ci casca.
5. **Il titolo al centro della pagina, col pannello aperto.** Una pagina che lascia posto in fondo alla barra (il pannello del
   lettore sul tablet) ha il titolo al centro della finestra e non di quello che resta. Succede in Libreria e in Home.
   *Il posto per un marchio nella barra e la sonda pubblica (`rememberFluidScrollEdgeShade`) a Fluidify non servono più.*
6. **Filtro scelto (`FluidChip`), di notte:** la scritta è a 4,2–4,4 con certe copertine. Ne servono 4,5.
7. **Campo di ricerca: la crocetta.** Il tondo che svuota il campo è a 1,8 di giorno e 2,3 nel Nero. Ne servono 3. La scritta
   grigia dentro il campo, con una copertina bianca nello Scuro, è a 4,3.

## Per chi unisce

- **La base `b76a6b2f` è già dentro**, senza conflitti, con «senza rete». Tolte in otto lingue le sei frasi rimaste senza uso
  dalle Impostazioni; due prove degli AirPods che ne usavano una ora usano «Annulla» di tutta l'app.
- **File di altri toccati nel giro breve,** su richiesta: `MainViewModel.kt` (solo l'aggiunta a una playlist),
  `settings/SettingsPieces.kt`, `player/ArtistInfoView.kt`, `player/PlayerScreen.kt`.
- **La base del primo giro, `43ad2985`** (testi, coda di Soloist, attesa della rete). Nei tre conflitti: l'avviso in fondo
  alla Home resta `PageMessage`, con «Accedi con Spotify» al posto della chiave personale; Statistiche e la loro prova
  restano quelle di qui. Tolte in otto lingue sei frasi che nessuno mostra più: i tre saluti della Home, «Riprova» della
  vecchia Home, sottotitolo e numero in classifica delle vecchie Statistiche.
- **Con le Impostazioni:** `strings_pagine.xml` è solo di questo ramo. `player/AddToPlaylistSheet.kt` l'ho toccato io,
  perché le voci del foglio erano qui.

## Che cosa guardare su telefono e tablet

1. **Cerca:** scrivere una parola lunga. I risultati si attenuano e tornano pieni, senza sparire.
2. **Libreria:** passare da griglia a elenco e fra i filtri. Dissolvenza, e il filtro scelto resta in vista.
3. **Cronologia con la musica accesa:** scorrere giù e aspettare il brano dopo. La pagina non si muove.
4. **Statistiche:** cambiare mese; uscire e tornare. Aprire «Come leggere il riepilogo».
5. **Telefono girato:** una playlist, un album, un artista; il foglio «Aggiungi»; un brano da un link.
6. **Foglio «Aggiungi»:** «Nuova playlist», dare un nome, controllare che il brano ci sia. Poi con un album intero, e dal
   lettore.
7. **Amici, con la tastiera aperta** e cinque o più amici.
8. **Playlist lunga, scorrendo veloce:** la maniglia a destra passa sopra i «…» e poi se ne va.
9. **Sfondo:** Play e Pausa più volte. Non salta. All'avvio la prima copertina entra piano.
10. **Tablet:** titolo di una playlist in mezzo alla sua lista, col pannello aperto e chiuso.
11. **Una copertina nera col tema chiaro e una bianca nello scuro:** il titolo della playlist si legge.
12. **Home scorsa sulle uscite,** nei due temi: «Fluidify» in alto cambia colore con la copertina, e il disco esce con la pagina.
13. **Tema del telefono da chiaro a scuro con l'app aperta:** lo sfondo resta del colore della copertina.
14. **Casuale sulla copertina:** acceso si accende il vetro, nel colore di Play. Dirlo anche con TalkBack.

## Le corse

Tutte dalla coda condivisa, a pezzi piccoli, senza dispositivi e senza chiavi. Dopo la corsa completa
è entrata solo la correzione di un fotogramma nelle uscite (`0f4679c3`): ho rifatto gli undici gruppi che disegnano la Home.

| Che cosa | Esito |
|---|---|
| **Tutta `ui`, in ventuno gruppi,** compreso il pezzo che mancava: AirPods, lettore, Impostazioni, Soloist, onboarding | 1.851 prove: passano tutte, 1 saltata. Una è caduta una volta: vedi sotto |
| `:app:checkReleaseManifestComponents` | passa |
| Difetti della revisione rimessi uno per uno (P1–P5, A1–A11, le differenze fra le pagine, gli undici sfuggiti) | Cade la prova di ognuno, e per il suo motivo |
| `ReleaseCardTest` sulla scheda di prima (`48b45be8`) | 15 cadute su 18. In 12 la copertina non viene mai sfocata; in 3, su una copertina bianca, le parole restano bianche. Le altre 3 valgono anche per quella: senza copertina le parole sono chiare |

La saltata è di `SettingsLookTest` e chiede il motore di Soloist, che qui non è nel pacchetto. Nel conto ci sono anche testi
in otto lingue, accesso a Spotify e le poche prove fuori da `ui` che usano pezzi di qui; qualche classe è in due gruppi.

**Una prova instabile, non di questo ramo:** `HeartTest.theCopyOfLikedSongsGainsTheSong` è caduta una volta su tre. Aspetta
al massimo 8 secondi che il cuore entri nella copia dei Brani che ti piacciono. Sembrava lentezza, ma era un difetto vero dei
dati, trovato nel giro breve: vedi sopra, «`HeartTest`».

Rimettendo i difetti ho trovato tre prove mie che restavano verdi: il telefono girato (la lista non si era chiusa davvero),
la data intera (al 130% ci stava lo stesso) e l'ombra in cima alla Home (di notte non si distingue). Rifatte.

**Immagini:** `scelte-alessio/dopo-pagine.png` è una pagina sola con le otto pagine. Le singole, a grandezza vera, sono in
`pagine-dopo/dopo-revisione/`. Le nove viste del primo giro (Nero, 360 dp, testo al 200%, telefono girato, tablet…) sono in
`pagine-dopo/dopo/` e **non le ho rifatte**: lì margini, tessere e barra della Home sono ancora quelli di prima della
revisione.

**Contrasti:** rimisurati sulle 39 copertine della revisione, in tre temi, su Cerca, uscite e playlist
(`pagine-dopo/contrasti/rilievo-39-copertine.txt`). Sotto il minimo restano il filtro scelto di notte (4,2, dell'engine) e il
titolo lungo di una playlist su copertine a macchie (3,9: è grande, il suo minimo è 3). Nelle uscite il punto più basso è 4,3
sotto il titolo, dove cade l'ombra della copertina: anche lì il minimo è 3. La riga
dell'artista è sempre sopra 4,5: i 4,3 segnati su due copertine sono il bordo di una lettera, ricontrollati. I tasti in alto a 1,6 di quella lista non
contano: quella prova li disegna senza la barra vera, e nell'app intera sono fra 3,5 e 12.
