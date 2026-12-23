# Pagine del telefono: correzioni del 23 dicembre

Ramo `t3/fluidify-pagine-23-12`, da `e08af88b`, con dentro la base `43ad2985`. Parte dai rapporti [`G1.md`](../revisioni/APP-21-12/G1.md) e
[`G1G2-bis.md`](../revisioni/APP-21-12/G1G2-bis.md), con le decisioni di Alessio (titoli di sezione, «…» ovunque, brano in
corso) e quelle dell'orchestratore («Segui» di vetro, tessere della Home tutte uguali).

*Dove sono i file.* `U/` = `app/src/main/java/dev/lelonio/square/ui/`. Le prove nuove sono `Pagine2312Test` e
`PagineMisureTest`, in `app/src/test/…/ui/`. Le immagini sono in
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
| nuovo | Toccando l'ultimo filtro la fila tornava all'inizio, e il filtro scelto era tagliato | Resta dov'è e quello scelto si vede intero | `components/PageFilters.kt` | Prova `theFilterThatWasChosenIsSeenWhole` |
| nuovo | Brano in corso: sul suo fondo leggero la riga piccola scendeva a 4,2 con una copertina nera di giorno | Un po' più piena, solo in quella riga: almeno 4,5 | `components/TrackRow.kt` | Prova `itsQuietLineIsRead…` |
| nuovo | Col testo da 150% in su i nomi erano tre parole e tre puntini | Due righe | `components/TrackRow.kt` | Immagini `testo200` |

### Home

| Voce | Prima | Adesso | File | Come l'ho controllato |
|---|---|---|---|---|
| S5 | Brani 128, playlist 152 | Tutte 152, stesso angolo e stessa ombra | `home/HomeScreen.kt` (`ShelfTile`) | Prova `theTilesOfHomeAreAllOfOneSize` |
| G1-27 | Segnaposto più bassi del contenuto: la pagina scendeva di 307 | Stesse misure, anche col testo grande | `home/HomeScreen.kt` (`SkeletonSection`) | Prova `aPlaceholderIsAsTall…` |
| G1-14 | Uscite con copertina chiara: artista a 2,4, sotto un velo nero al 42% su tutte | **B leggera**: parole nere sulle copertine chiare e bianche sulle altre, a inchiostro pieno, sulla copertina sfocata. Nessun velo; appena percettibile (al massimo 14%) sulle poche a metà strada | `components/SoftCover.kt` (`CoverWords`), `home/HomeScreen.kt` (`FeedCard`) | `ReleaseCardTest`, `PagineMisureTest`; `pagine-uscite-2.png` |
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
| B-01 | Titolo nero su copertina nera: 1,1 col testo al 200%, 2,2 al 100% | Almeno 4,5. La sfumatura sale con le parole, e solo sulle copertine che la chiedono. Il velo sotto i tasti in alto resta dov'è | `library/PlaylistScreen.kt` (`heroFadeRise`) | Prove `aLongTitleIsRead…`, `andWithLetters…`, `andOverAWhite…`, `andTheSignsOfItsBar…`, `PagineMisureTest` |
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
| B-10 | «Riepilogo parziale» anche senza riepilogo, e schede tagliate di netto | Solo coi numeri; la lista gli scorre sotto e l'ultima riga ne esce. Col telefono girato sta sotto il mese | `library/stats/ListeningStatsPage.kt` | Prove `theNoticeIsOnlyThere…`, `theNoticeIsInItsPlace…` |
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
| G1-44 | La prima copertina sostituiva lo sfondo di colpo | Dissolvenza, come fra due copertine | `SquareApp.kt` | Dal codice: da guardare in movimento |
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
  14,5 senza velo. Alessio la sta guardando.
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

4. **Campo di ricerca: la crocetta.** Il tondo che svuota il campo è a 1,8 di giorno e 2,3 nel Nero. Ne servono 3. La scritta
   grigia dentro il campo, con una copertina bianca nello Scuro, è a 4,3.

## Per chi unisce

- **La base `43ad2985` è già dentro** (testi, coda di Soloist, attesa della rete). Nei tre conflitti: l'avviso in fondo
  alla Home resta `PageMessage`, con «Accedi con Spotify» al posto della chiave personale; Statistiche e la loro prova
  restano quelle di qui. Tolte in otto lingue sei frasi che nessuno mostra più: i tre saluti della Home, «Riprova» della
  vecchia Home, sottotitolo e numero in classifica delle vecchie Statistiche.
- **Titoli di sezione:** quello buono è `SectionTitle` in `components/PageMeasures.kt`. `SettingsTitle`, nel ramo delle
  Impostazioni, è uguale: all'unione ne basta uno.
- **Con le Impostazioni:** `strings_pagine.xml` è solo di questo ramo. `player/AddToPlaylistSheet.kt` l'ho toccato io,
  perché le voci del foglio erano qui.
- **Numeri degli ascoltatori:** nella scheda «Info» del lettore (`player/ArtistInfoView.kt`) si legge ancora «1,2M». Per
  averli uguali basta che usi `library/compactCount`.
- **«Nuova playlist» nel lettore:** il riquadro «Aggiungi» dentro il lettore non ce l'ha ancora: basta passargli
  `onCreate`.

## Che cosa guardare su telefono e tablet

1. **Cerca:** scrivere una parola lunga. I risultati si attenuano e tornano pieni, senza sparire.
2. **Libreria:** passare da griglia a elenco e fra i filtri. Dissolvenza, e il filtro scelto resta in vista.
3. **Cronologia con la musica accesa:** scorrere giù e aspettare il brano dopo. La pagina non si muove.
4. **Statistiche:** cambiare mese; uscire e tornare. Aprire «Come leggere il riepilogo».
5. **Telefono girato:** una playlist, un album, un artista; il foglio «Aggiungi»; un brano da un link.
6. **Foglio «Aggiungi»:** «Nuova playlist», dare un nome, controllare che il brano ci sia. Poi con un album intero.
7. **Amici, con la tastiera aperta** e cinque o più amici.
8. **Playlist lunga, scorrendo veloce:** la maniglia a destra passa sopra i «…» e poi se ne va.
9. **Sfondo:** Play e Pausa più volte. Non salta. All'avvio la prima copertina entra piano.
10. **Tablet:** titolo di una playlist in mezzo alla sua lista, col pannello aperto e chiuso.
11. **Una copertina nera col tema chiaro e una bianca nello scuro:** il titolo della playlist si legge.
12. **Casuale sulla copertina:** acceso si accende il vetro, nel colore di Play. Dirlo anche con TalkBack.

## Le corse

Tutte dalla coda condivisa, a pezzi piccoli, senza dispositivi e senza chiavi.

| Che cosa | Codice | Esito |
|---|---|---|
| Prove nuove sul codice di partenza | `e08af88b` | 39 cadute, ognuna per il suo difetto |
| Prove dei ritocchi sul codice di prima | `8dd102e1` | 7 cadute su 7 |
| Pagine, componenti, tema, Cerca, Libreria, Home, Wrapped (sei pezzi) | `b0038a59`, base dentro | 530, 0 cadute |
| Navigazione | `b0038a59` | 93, 0 cadute |
| Lettore, Impostazioni, AirPods e Soloist che usano pezzi di qui | `b0038a59` | 128, 0 cadute |
| Testi: ogni frase in otto lingue, nessuna senza uso; accesso a Spotify | `b0038a59` | 25, 0 cadute |
| `:app:checkReleaseManifestComponents` | `b0038a59` | passa |
| Il resto di `ui`: AirPods, lettore, Impostazioni, Soloist, onboarding | `8dd102e1`, prima della base | 925, 0 cadute |

L'ultima riga non l'ho rifatta dopo l'unione: la macchina era piena, e da allora questo ramo non ha toccato quei
file; quello che è arrivato con la base è stato provato là. Le prove che toccano pezzi di qui sono nella riga dei 128.

**Immagini:** nove viste, tutte sul codice finale: Chiaro, Scuro, Nero, 360 dp, 360 dp al 130%, testo al 200%, telefono
girato, tablet chiaro e scuro. In ognuna ho misurato anche il contrasto di ogni parola e di ogni segno sullo schermo: le
liste sono in `pagine-dopo/contrasti/`. Così sono usciti i minuti delle Statistiche, la scheda condivisa, il brano in
corso e i tasti in alto. Quello che resta sotto è in «Visto e lasciato com'è».

Due cose da sapere guardandole. Nella Cronologia della vista `gemelle` la frase «Accedi per vedere la cronologia» c'è ma
non è disegnata: lo scatto cade durante l'arrivo della pagina (da sola, in `cronologia · senza-accesso`, si vede). Nel Nero
i numeri delle Statistiche misurano 4,41–4,44 perché lo sfondo finto delle immagini ha una mano di colore in più; sullo
sfondo vero la prova chiede 4,5 con sei copertine e tre temi.
