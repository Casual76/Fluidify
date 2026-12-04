# Le novità di Square per libreria e pagine

Lavoro del 4 dicembre 2026, ramo `t3/fluidify-libreria` (partito da `c8cb221d` di `t3/fluidify-4`).
Sono le «piccole utili» scelte da Alessio (`PIANO.md`, «Decisioni di Alessio»; elenco in `NOVITA-SQUARE.md`, sezione 3.2).
Il codice di Lelonio (Square, GPLv3) è ripreso dove si poteva, con l'attribuzione nei commit e nei commenti.
**Non ho fatto richieste vere a Spotify e non ho provato niente sul telefono**: i test usano dati inventati.

## In breve, per Alessio

- Dal menu di un brano ora puoi **andare all'album** e **all'artista**; se il brano ha più artisti, c'è una riga per ognuno. Nel lettore, **toccando il titolo** si apre l'album. Nella pagina di un album, **sotto il titolo ci sono gli artisti**, e ognuno apre la sua pagina.
- Dal menu «…» di un album o di una playlist puoi **aggiungere tutti i brani a un'altra playlist** (o ai Brani che ti piacciono). Puoi chiudere il foglio: continua da solo e ti avvisa alla fine. Nel foglio c'è **Ferma**; se qualcosa va storto dice quanti brani sono entrati e c'è **Continua**.
- I brani **espliciti** hanno la piccola **«E»** prima dell'artista: nelle liste, nella ricerca e nel lettore. TalkBack legge «Esplicito».
- La pagina di un album dice il **giorno di uscita** («Album · 8 marzo 2019 · 12 brani · 45 min»); il menu di un brano lo dice sotto l'artista.
- La **pagina artista** è completa: ultima uscita in alto, brani più ascoltati, album, singoli ed EP, «appare in», playlist, **«Ai fan piacciono anche»** (artisti simili, tondi) e in fondo la **biografia** («altro» per leggerla tutta). Gli ascoltatori mensili c'erano già.
- **Ricerca**: scegliendo un tipo (Brani, Artisti, Album, Playlist) e scorrendo in fondo arrivano **altri risultati**, fino a 10 pagine. Le **ricerche recenti** si tolgono una per una **trascinandole verso destra** (verso sinistra resta «in coda») o dal menu «…», con **Annulla** per qualche secondo.
- **Ogni playlist ricorda il suo ordinamento**: ordinare una playlist per titolo non cambia più le altre. Le pagine mai ordinate partono nell'ordine di Spotify.
- La libreria **non si chiude più** se Spotify elenca due volte la stessa playlist, lo stesso album o lo stesso artista.

## Voce per voce

| # | Cosa | Esito | File principali | Test |
|---|---|---|---|---|
| C14 | Libreria con doppioni | **Fatta** (ripresa) | `ui/library/LibraryScreen.kt`, `I09CollectionProjection.kt` | `C14LibraryDuplicatesTest` |
| L1 | Vai all'album / all'artista; titolo del lettore → album; artisti dell'album | **Adattata** | `SquareApp.kt`, `ui/components/TrackMenuDestinations.kt`, `ui/player/PlayerScreen.kt`, `PlayerState.kt`, `ui/library/PlaylistScreen.kt`, `ReleaseDate.kt` (`albumArtists`), `core/…/QueueItems.kt`, `PlayQueue.kt`, `LibrespotPlayer.kt`, `MediaExtras.kt`, `data/GatewayTracks.kt`, `WebApiMapping.kt` | `TrackDetailsTest` |
| L5 | Album o playlist intera in un'altra playlist | **Adattata** | `MainViewModel.kt` (foglio delle playlist), `ui/library/CollectionBatchAdd.kt`, `ui/player/AddToPlaylistSheet.kt`, `SquareApp.kt` | `L5CollectionBatchAddTest` |
| L7 | Segno «E» | **Fatta** (ripresa, ritoccata) | `ui/components/ExplicitMark.kt`, `PlaylistScreen.kt`, `SearchScreen.kt`, `PlayerScreen.kt` + la coda (come L1) | `TrackDetailsTest`, `L9ArtistPageUiTest` |
| L8 | Data di uscita | **Fatta** (ripresa) | `native/src/catalog.rs`, `core/…/Catalog.kt`, `ui/library/ReleaseDate.kt`, `PlaylistScreen.kt`, `TrackSheet.kt`, `SquareApp.kt` | `TrackDetailsTest`, `L9ArtistPageUiTest` |
| L9 | Pagina artista completa (solo interfaccia) | **Adattata** (componenti dell'engine) | `ui/library/PlaylistScreen.kt` | `L9ArtistPageUiTest` |
| L10 | Altri risultati; togliere una ricerca recente | **Adattata** | `data/Gateway.kt`, `SpotifyApi.kt`, `SearchResults.kt`, `backend/MusicBackend.kt`, `SpotifyBackend.kt`, `ui/requests/SearchRequestCoordinator.kt`, `MainViewModel.kt`, `ui/search/SearchScreen.kt` | `L10SearchMoreTest` |
| L11 | Ordinamento per playlist | **Fatta** (ripresa) | `data/PreferencesStore.kt`, `MainViewModel.kt`, `SquareApp.kt` | `L11TrackOrderPerPageTest` |

### C14 — La libreria con doppioni (Square `2993ad55`, con la correzione di Hector Zambrano)

- **Perché si chiudeva**: ogni riga della libreria ha come chiave l'indirizzo della playlist; due righe con la stessa chiave fanno chiudere l'app. Spotify può elencare due volte la stessa playlist, e una lista letta a pagine può ripetere un album o un artista.
- **Ora**: la lista viene ripulita **alla fine dell'ordinamento** (la lista da cui si disegnano le righe), la fila degli artisti seguiti pure, e le chiavi delle righe hanno un prefisso (`pl_…`) così non possono scontrarsi con le righe fisse della pagina. Vince la prima copia, l'ordine non cambia.
- Square ripulisce anche nel ViewModel; qui no, perché `MainViewModel` è dei lavori Soloist: la pulizia dove si disegna basta a non chiudersi.

### L1 — Vai all'album e all'artista (Square `067fe5d5`, `25b4f31b`)

- **Menu del brano** (quello che si apre da ricerca, home, lettore) e **menu della pressione lunga** nelle pagine: «Vai all'album» e «Vai all'artista». Con più artisti, una riga per artista («Vai a Nome»). Nella pagina di un album non c'è «Vai all'album»; nella pagina di un artista non c'è quell'artista.
- Se il brano non porta l'indirizzo dell'album (per esempio una coda rimessa dopo un riavvio), l'app lo chiede al catalogo quando tocchi la riga.
- **Titolo nel lettore**: un tocco apre l'album. Per TalkBack è un pulsante «Vai all'album». Un file del telefono resta testo semplice. Se il brano non porta l'album e il catalogo non lo trova, **il lettore resta aperto** e un avviso dice «Non trovo l'album di questo brano» (lo stesso dal menu).
- **Pagina album**: sotto il titolo i nomi degli artisti dell'album (quelli presenti in tutti i brani; se nessuno, il primo artista del primo brano), ognuno apre la sua pagina. Ogni nome è un bersaglio da 48 dp e un pulsante per TalkBack; le virgole fra i nomi TalkBack non le legge.
- Per far arrivare l'album al lettore, il brano in coda ora porta anche l'indirizzo dell'album e il segno «esplicito» (`EXTRA_ALBUM_URI`, `EXTRA_EXPLICIT` in `core`). Anche i brani letti dal gateway e dalla Web API ora portano l'album.

### L5 — Un album o una playlist intera in un'altra playlist (Square `08efc670`)

- Nel menu «…» della pagina di un album o di una playlist: **«Aggiungi l'album a una playlist»** / **«Aggiungi tutto a una playlist»**. Compare solo quando la lista è arrivata tutta (come «metti in coda»).
- Si apre lo stesso foglio di «aggiungi a una playlist», col titolo «Nome · N brani», dove N conta **solo i brani che entrano davvero**: niente file del telefono, niente episodi, ogni brano una volta. L'ordine è **quello di Spotify** per quella pagina (non l'ordinamento scelto a schermo). La playlist di partenza non è fra le destinazioni.
- **Cento brani per volta, col motore** (secondo giro): una sola modifica alla playlist per ogni gruppo di 100, costruita sulla versione appena letta e mandata **una volta sola** (`add_tracks` in `native/src/playlists.rs`). Che sia entrata si legge dalla risposta: le revisioni nuove, oppure la lunghezza cresciuta esattamente di quei brani, oppure gli ultimi brani della lista uguali al gruppo. Se la risposta si perde (rete, 30 secondi), si rilegge la playlist proprio dove il gruppo dovrebbe essere: se c'è, si va avanti; se la lista non è cambiata, si rimanda **una volta** dalla versione nuova; se qualcun altro l'ha cambiata nel frattempo, ci si ferma piuttosto che rischiare una copia. Le regole stanno in `native/src/playlist_add_rules.rs`, con i loro test.
- **Brani che ti piacciono**: tutti i cuori di un gruppo in una richiesta sola (`like_many` in `native/src/collection.rs`); mettere un cuore due volte non crea doppioni.
- **Chiudere il foglio non ferma niente**: l'aggiunta vive nell'applicazione, non nella schermata (`CollectionBatchController`). Alla fine arriva un avviso «Aggiunti 120 brani a P». Riaprendo il foglio si vede a che punto è («Aggiunta a P: 40 di 120», con la barra). Finché ne gira una, **non ne parte un'altra** (un secondo tocco non manda gli stessi brani due volte), e «Aggiungi a una playlist» per un brano singolo non la disturba.
- **Ferma**: finisce il gruppo già partito, lo conta, e non manda altro. **Continua** riparte dal brano dopo l'ultimo entrato, non dall'inizio.
- **Errore a metà**: il foglio dice «Aggiunti 40 di 120 a P» e il motivo (per un rifiuto di permesso lo stesso testo del brano singolo). I segni «già in una playlist» e i cuori si aggiornano solo per i brani confermati.
- **Cambio di account**: l'aggiunta si ferma e si dimentica; il nuovo account non la vede.
- La lista passa al nativo in JSON, come la coda (`nativeLoadQueue`), invece che come `Array<String>`: è la scelta scritta in `ffi.rs` (un solo modo di passare liste). Non uso `ListChanges.nonces`.
- Square, per Spotify, usa la Web API (serve l'app personale); qui non serve.

### L7 — Il segno «E» (Square `8a2cb31b`)

- Prima dell'artista: nelle righe di playlist e album, nella ricerca (risultati e ricerche recenti) e nel lettore (telefono e tablet).
- Ripreso da Square con due ritocchi: la lettera segue la **grandezza dei caratteri** del telefono, e **TalkBack** dice «Esplicito» invece di «E». Il colore è quello della riga (si legge in chiaro, scuro e nero assoluto).

### L8 — Data di uscita (Square `0975aabb`)

- Il motore ora passa la data del disco insieme al brano (`native/src/catalog.rs`, funzione `release_date` di Square).
- **La regola del giorno 1** (secondo giro, `native/src/release_rules.rs`): librespot riempie con «1» il giorno e il mese che i dati non hanno, e il catalogo non sa dire quali «1» sono veri. Quindi: **1 gennaio → solo l'anno** («1985»); **il 1° di un altro mese → solo mese e anno** («marzo 1985»); **ogni altro giorno → la data intera**. I pochi dischi usciti davvero il 1° perdono il giorno: meglio che inventarlo agli altri. Dal gateway e dalla Web API la precisione la dicono loro (`precision` del gateway, lunghezza della data della Web API) e si rispetta.
- **Dalla ricerca** (secondo giro): i brani della ricerca arrivano dal gateway, che di solito non dà la data. Se la risposta la porta (`albumOfTrack.date`) la leggo; altrimenti, quando apri il menu di un brano senza data, l'app la chiede al catalogo e se la ricorda per le volte dopo (finché l'app è aperta). La data compare un attimo dopo il menu.
- **Pagina album**: «Album · 8 marzo 2019 · 12 brani · 45 min». **Menu del brano**: «Artista · 8 marzo 2019». Scritta nella lingua del telefono; «marzo 2019» o «2019» se Spotify non sa di più.

### L9 — La pagina artista completa (Square `f915b407`, `658ba2b4`)

- I dati erano già pronti (lavoro W1b). Ora si vedono, con i **componenti dell'engine 4.0**:
  - **Ultima uscita**, in alto sotto gli ascoltatori mensili: una riga del gruppo dell'engine (`FluidListGroup` + `FluidListRow`) con copertina, «Ultima uscita», titolo, data e numero di brani. Tocca per aprirla. Non c'è mentre cerchi fra i brani.
  - **Brani più ascoltati, album, singoli ed EP, appare in, playlist**: come prima (i singoli ed EP ora sono tutti, dal lavoro W1b).
  - **Ai fan piacciono anche**: la fila degli artisti simili, tondi come gli artisti in tutta l'app.
  - **Informazioni**: la biografia, 4 righe e «altro» per aprirla sul posto (`FluidExpandableText` dell'engine).
- Con caratteri grandi i titoli delle file vanno su due righe. Nessuna sezione vuota compare se Spotify non ha quel dato.

### L10 — Ricerca: altri risultati e ricerche recenti (Square `a08d90bb`, `9d6f7d33`)

- **Altri risultati**: sotto un tipo (Brani, Artisti, Album, Playlist), quando arrivi a 4 righe dalla fine si chiede la pagina dopo, con la stessa strada della prima (gateway, poi Web API), e si aggiunge senza doppioni. Una rotellina in fondo mentre arriva. Su «Tutto» non serve: lì si vedono solo i primi di ogni tipo.
- **Ogni tipo finisce per conto suo** (secondo giro): un tipo è finito quando una pagina ne porta meno di una pagina intera, o niente di nuovo. Se i brani sono finiti e gli artisti no, sotto «Brani» non si chiede più niente e sotto «Artisti» sì. In tutto, al massimo **10 pagine** per ricerca.
- **Un errore non chiude la ricerca**: se una pagina non arriva (rete, modalità offline) non si riprova da solo a raffica; si riprova quando scorri di nuovo fino in fondo.
- Una pagina che arriva dopo che hai cambiato ricerca **viene buttata** (non si mescola con la nuova). Rispetta la modalità offline e il cambio di account come la prima pagina.
- **Ricerche recenti**: trascinando una riga **verso destra** la togli; **verso sinistra** resta «aggiungi in coda». È il gesto dell'engine (`fluidSwipeActions`), con le due azioni anche per TalkBack. «Togli dalle ricerche recenti» c'è anche nel menu «…» della riga. Dopo averla tolta compare per **5 secondi** «… tolto dalle ricerche recenti · **Annulla**», e Annulla la rimette **al suo posto** (la cancellazione vera avviene dopo i 5 secondi, o subito se ne togli un'altra o chiudi l'app).
- **Differenza da Square**: Square ricorda nelle ricerche recenti anche artisti, album e playlist. Fluidify ricorda ancora solo i brani suonati (vedi le domande).

### L11 — Ogni playlist ricorda il suo ordinamento (Square `d188e86a`)

- L'ordinamento (e il verso) si salva **per pagina**, con l'indirizzo della playlist, dell'album o dell'artista. Le pagine mai ordinate partono nell'ordine di Spotify.
- Tornare all'ordine di Spotify, in avanti, **cancella** il ricordo di quella pagina (non c'è niente da ricordare). Si ricordano al massimo le **ultime 200 pagine** ordinate.
- L'ordinamento unico delle versioni precedenti **non viene steso** su tutte le pagine. Le sue due vecchie chiavi vengono tolte una volta, e il valore resta da parte in una chiave sola: se Alessio sceglie di usarlo per le pagine mai ordinate, basta cambiare una funzione (`PreferencesStore.unsortedOrder`).

## Confini con gli altri lavori

- `MainViewModel.kt` (Soloist): toccato **al minimo e lontano da `publishContext`**: il foglio delle playlist e il collegamento al lotto (L5), `loadMoreSearch` e due campi della ricerca (L10), l'ordinamento per pagina (L11). Nessuna modifica alla coda o alla riproduzione. La logica nuova sta in classi a parte (`CollectionBatchController`, `SearchRequestCoordinator`, `HistoryRemoval`), perché `MainViewModel` non si costruisce nei test (nessun test lo fa).
- `SquareApplication.kt`: il lotto di L5 vive qui, così sopravvive alla schermata.
- `PlaybackService.kt`, `MainActivity.kt`, `SoloistPlayer`, `SoloistLink`, `RemoteConnect`, `DisplayedPlaybackQueue`, `native/src/engine.rs`: **non toccati**. Conseguenza: la coda rimessa dopo un riavvio non porta album ed «E» finché non si fa partire una lista nuova; il titolo del lettore apre comunque l'album, chiedendolo al catalogo.
- `core/…/LibrespotPlayer.kt` e `PlayQueue.kt`: aggiunti due campi che la coda porta con sé (album ed esplicito), nient'altro.
- `native/src/catalog.rs`: aggiunta solo la data di uscita (L8). Nuovi nel nativo: `add_tracks` in `playlists.rs`, `like_many` in `collection.rs`, il collegamento in `ffi.rs`, le regole in `playlist_add_rules.rs` e `release_rules.rs` (L5, L8). `engine.rs` non è toccato.
- Home e Wrapped: non toccati. Traduzioni vecchie: non toccate, solo frasi nuove.
- **Engine**: non modificato, e **nessuna richiesta FY**: tutto quello che serviva c'era (`FluidListGroup`, `FluidListRow`, `FluidExpandableText`, `fluidSwipeActions`, il menu contestuale e il foglio dell'engine).

## Commit

Uno per voce, sul ramo `t3/fluidify-libreria`, nell'ordine: C14 `1f0edef4`, L1 `a182a559`, L7 `265899b4`, L8 `d7a645bb`, L9 `dc2f4b6e`, L5 `b8dda8e6`, L10 `9cf4c5dd`, L11 `a1bc1129`, più questo documento.
Secondo giro (revisione), uno per punto: L5 nativo `21331105`, L5 lotto `11d3db90`, L10 `06782878`, L8 `fc2112b4`, L11 `e6082579`, L1 e L9 `edb97e59`, più l'aggiornamento di questo documento. `release_rules.rs` (L8) è entrato col commit nativo di L5, perché `lib.rs` dichiara i due moduli nuovi nella stessa riga.
Le voci si toccano negli stessi file (menu, intestazione dell'album, coda), quindi qualche pezzo sta nel commit della voce vicina e il messaggio lo dice: i campi della coda per la «E» sono in L1, gli artisti dell'album (L1) sono nei commit L8 e L9 insieme alla data e alla pagina artista. **Compila l'ultimo commit**; quelli in mezzo non sono stati compilati uno per uno.

## Build e test

Tutte le corse sono passate dalla coda condivisa del PC, con Java 21 di Android Studio e il core Rust solo ARM64.

| Corsa | Esito | Cosa |
|---|---|---|
| `fy-libreria-compila1` | FAIL (errore mio) | Dopo 9 min 38 s di coda e 2 min 26 s di corsa. Un'annotazione `@Composable` staccata dalla sua funzione in `PlayerScreen.kt` quando ho inserito `albumOpener`. Corretto. Nessun altro errore nell'app. |
| `fy-libreria-test1` | FAIL atteso, poi chiarito | 1 min 39 s di coda, 4 min 49 s di corsa. **Core Rust compilato** (nessun avviso in `catalog.rs`; l'unico avviso di `squarecore` è in `engine.rs`, già c'era). **Core 58/58.** App: 83 test in 19 classi, 77 passati. I 2 rossi di `I09CollectionSearchUiTest` (filtro Download) sono **già rossi sulla base** (`INTEGRAZIONE-1.md`: «un testo che non compare»), non toccano il codice cambiato. I 4 rossi di `L9ArtistPageUiTest` erano del test: girava con un'`Application` semplice e `Artwork.kt:158` vuole una `SquareApplication` (stesso motivo noto in `INTEGRAZIONE-1.md`). |
| `fy-libreria-test-l9` | **PASS** | `L9ArtistPageUiTest` con `SquareApplication`: 4/4, 88 s, senza coda. |
| `fy-libreria-r2-test` (secondo giro) | FAIL (errore mio) | 46 s di coda, 3 min 31 s di corsa. **Core Rust compilato** con `add_tracks`, `like_many` e le regole: nessun avviso nuovo (resta solo quello già noto in `engine.rs`). Nell'app un tipo sbagliato: `CollectionWriteLease.dispatch` restituisce `Unit`, non il numero di brani. Corretto. |
| `fy-libreria-r2-test2` (secondo giro) | **PASS** | 1 min 13 s di coda, 3 min 1 s di corsa. **App: 102 test in 20 classi, 0 rossi. Core 58/58.** |
| `rustc --test` (fuori dalla coda) | **PASS** | `native/src/playlist_add_rules.rs` 8/8 (verifica di un pezzo, salto di un pezzo già entrato, stop se la lista è cambiata da altri), `native/src/release_rules.rs` 4/4 (regola del giorno 1). Il test del corpo di `like_many` in `collection.rs` compila solo con `cargo test`, che per il core Android non gira: è scritto ma non eseguito. |

Test nuovi, tutti verdi (secondo giro): `C14LibraryDuplicatesTest` 3, `TrackDetailsTest` 7, `L9ArtistPageUiTest` 4, `L5CollectionBatchAddTest` 7, `L10SearchMoreTest` 7, `L10SearchPagingUiTest` 1, `L11TrackOrderPerPageTest` 5.
Test vicini, verdi: `SearchRequestCoordinatorTest` 5, `I07SearchRecoveryTest` 2, `RootSearchPublicationTest` 2, `PlaylistSearchUiTest` 8, `PlaylistNavigationUiTest` 8, `RootCollectionPickerRecoveryTest` 4, `I08CollectionWriteLeaseTest` 2, `I13PlayerAccessibilityTest` 4, `I13PlayerScreenOnTest` 3, `PlaylistEditUiTest` 3, `SearchFailureTest` 3, `WebApiMigrationTest` 5, `ArtistOverviewTest` 11.
I test «nel ViewModel» chiesti dalla revisione (L5: chiusura a metà, secondo lotto, errore a metà, Continua, cambio account; L10: un tipo finito mentre gli altri continuano) provano le classi che il ViewModel usa (`CollectionBatchController`, `SearchRequestCoordinator`, `SearchScreen`): `MainViewModel` vuole l'applicazione intera e nessun test del progetto lo costruisce.
Non ho costruito l'APK: serve per le prove sul telefono (comando nella lista E4, `PROVE-E4.md`).

## Da provare sul telefono (circa 45 minuti)

Con la copia di prova E4, su **S25** e poi le prove segnate «Tab» sul **Tab S9** (anche in orizzontale). Una passata in chiaro, una in scuro e una in nero assoluto basta farla sulle pagine album e artista.

1. **Libreria con doppioni (C14)** (2 min): apri la Libreria in griglia e in elenco, scorri fino in fondo, cambia filtro (Playlist, Album, Artisti, Download). Non deve chiudersi. Se nell'app ufficiale hai la stessa playlist due volte, qui deve comparire una volta.
2. **Vai all'album / all'artista (L1)** (5 min):
   - in Ricerca tocca «…» su un brano: «Vai all'album» apre l'album, «Vai all'artista» l'artista; con un brano a due artisti ci sono due righe «Vai a …»;
   - in una playlist, pressione lunga su un brano: le stesse voci; nella pagina di un album non c'è «Vai all'album»;
   - nel lettore aperto tocca il **titolo**: il lettore si chiude e si apre l'album. Rifallo dopo aver chiuso e riaperto l'app (la coda rimessa: l'album si apre dopo un attimo, e il lettore si chiude solo quando l'ha trovato). In modalità offline lo stesso tocco su un brano senza album lascia il lettore aperto e dice «Non trovo l'album di questo brano». **Tab**: stesso tocco nel lettore a due colonne;
   - nella pagina di un album tocca il **nome dell'artista** sotto il titolo (con più artisti, ognuno il suo); con **TalkBack** ogni nome è un pulsante e le virgole non si sentono.
3. **«E» (L7)** (2 min): cerca un brano esplicito (per esempio rap): la «E» c'è nella ricerca, nella playlist e nel lettore, accanto all'artista. Con **caratteri grandi** (Impostazioni di Android → Dimensione carattere al massimo) la «E» cresce con il testo. Con **TalkBack** sulla riga si sente «Esplicito».
4. **Data di uscita (L8)** (3 min): apri tre album (uno nuovo, uno degli anni '80, uno vecchissimo): sotto il titolo «Album · giorno mese anno · N brani», oppure «marzo 1985» o «1985» se il disco è uscito il 1° del mese o se si sa solo l'anno. Poi in **Ricerca** cerca un brano e apri il suo menu «…»: sotto l'artista la data compare **un attimo dopo** il menu (la chiede al catalogo); riaprendo lo stesso menu c'è subito.
5. **Pagina artista (L9)** (6 min): apri 3 artisti (grande, piccolo, uno con molti singoli). In alto **Ultima uscita** (tocca: apre il disco), poi brani, album, singoli ed EP, appare in, playlist, **Ai fan piacciono anche** (tondi, tocca: apre l'artista), in fondo **Informazioni** con «altro». Prova la ricerca fra i brani dell'artista: l'ultima uscita sparisce finché cerchi. **Tab** in orizzontale: le file scorrono di lato e la biografia si legge. Con TalkBack la riga dell'ultima uscita si legge tutta insieme.
6. **Album intero in una playlist (L5)** (10 min), con una **playlist di prova vuota** P:
   - da un album, «…» → «Aggiungi l'album a una playlist» → P: «Aggiunta a P: … di N» con la barra, poi «Aggiunti N brani a P». Controlla P qui e nell'app ufficiale: ogni brano **una volta**, nell'ordine dell'album;
   - da una playlist lunga (200+ brani) → P, e **chiudi subito il foglio**: dopo un po' arriva l'avviso «Aggiunti … brani a P». Cronometra. Riapri il foglio mentre lavora: vedi l'avanzamento e non puoi toccare un'altra playlist; ritocca «Aggiungi tutto»: nessun secondo lotto;
   - di nuovo una playlist lunga → P, e premi **Ferma** dopo la prima barra: si ferma dopo il gruppo in corso, dice quanti sono entrati; **Continua** riparte da lì. Alla fine in P nessun brano doppio fra le due tornate;
   - in **modalità aereo** a metà di un lotto lungo: dice «Aggiunti X di N a P» e il motivo; riaccendi la rete, **Continua**, e controlla che non ci siano doppioni;
   - «Brani che ti piacciono» con un album piccolo; il titolo del foglio conta solo i brani di Spotify (una playlist con file del telefono ne mostra meno). La playlist di partenza non compare fra le destinazioni.
7. **Ricerca (L10)** (6 min): cerca una parola comune («love»), tocca il filtro **Brani** e scorri giù: arrivano altri brani, con la rotellina in fondo, senza doppioni, al massimo 10 pagine; lo stesso con Artisti e Album. Cerca un nome raro: sotto «Brani» finisce presto e non chiede più (nessuna rotellina che torna), sotto «Artisti» può continuare. Cambia ricerca mentre carica: niente risultati vecchi mescolati. In **modalità offline** scorrendo in fondo non arriva niente e non c'è una rotellina continua; tornato online, scorri su e di nuovo in fondo: riprende. Nelle **ricerche recenti** (casella vuota) trascina una riga **a destra**: sparisce e compare «… tolto dalle ricerche recenti · Annulla»; tocca **Annulla** entro 5 secondi: torna **al suo posto**. Togline un'altra dal menu «…» → «Togli dalle ricerche recenti» e aspetta 5 secondi: resta tolta anche chiudendo e riaprendo l'app. Una riga **a sinistra**: va in coda e resta. Con **TalkBack** le due azioni sono nel menu delle azioni della riga e l'avviso con Annulla viene letto.
8. **Ordinamento per playlist (L11)** (3 min): ordina la playlist A per titolo e la B per data; esci, riapri A e B: ognuna ha il suo. Una playlist mai ordinata è nell'ordine di Spotify. Rimetti A nell'ordine di Spotify (crescente): resta così anche dopo la chiusura dell'app. Chiudi l'app del tutto e ricontrolla B.
9. **Tema e Tab** (5 min): ripeti 4 e 5 in nero assoluto e su Tab S9 in orizzontale; il colore della pagina segue la copertina, la «E» e i link degli artisti restano leggibili.

Se qualcosa non va, basta dire il passo e cosa si vede.

## Domande per Alessio

1. **Ordinamento (L11)**: ora ogni playlist parte nell'ordine di Spotify, finché non la ordini tu. Prima c'era un ordinamento solo per tutte: se l'avevi scelto (per esempio «per titolo»), dopo l'aggiornamento le playlist torneranno nell'ordine di Spotify. Va bene così, o preferisci che l'ordinamento di prima valga per le playlist che non hai ancora ordinato?
2. **Album intero in una playlist (L5)**: risolta nel secondo giro dall'orchestratore: ora si aggiungono 100 brani per volta col motore, senza la tua app. Resta da vedere alla prova 6 quanto ci mette una playlist lunga.
3. **Ricerche recenti (L10)**: Square ricorda fra le ricerche recenti anche gli artisti, gli album e le playlist che hai aperto, non solo i brani suonati. Non era nella lista scelta: lo vuoi?
4. **Biografia (L9)**: l'ho messa in fondo alla pagina artista, come l'app di Spotify; Square la mette in alto, prima dei brani. Va bene in fondo?

## Secondo giro: la revisione punto per punto

Un revisore indipendente ha trovato 5 problemi veri e alcuni ritocchi (4 dicembre). Tutti **corretti**; niente rimandato.

| Punto | Cosa diceva | Esito | Dove |
|---|---|---|---|
| 1 | L5: chiudere il foglio non fermava il lotto, e un secondo tocco ne avviava un altro | **Corretto**: un lotto solo, nell'applicazione; chiudere = continua in sottofondo con avviso finale; «Ferma» nel foglio; riaprendo si vede l'avanzamento | `CollectionBatchAdd.kt`, `SquareApplication.kt`, `MainViewModel.kt`, `AddToPlaylistSheet.kt` |
| 2 | L5: un errore a metà non diceva quanti brani erano entrati, «riprova» li rimetteva tutti | **Corretto**: «Aggiunti 40 di 120 a P» + motivo; «Continua» dal primo non entrato; un passo incerto si verifica rileggendo la playlist prima di rimandarlo; segni e cuori solo per i confermati; 403 col testo del brano singolo | come sopra + `native/src/playlists.rs` |
| 3 | L5: molti brani in un'operazione | **Corretto**: `add_tracks` a pezzi da 100 con verifica, `like_many`, FFI con conteggio, test delle regole. Unica differenza: la lista passa in JSON, non `Array<String>` (convenzione scritta in `ffi.rs`) | `playlists.rs`, `collection.rs`, `ffi.rs`, `playlist_add_rules.rs`, `NativeBridge.kt` |
| 4 | L10: sotto un tipo la ricerca continuava a chiedere pagine | **Corretto**: finito per tipo, `loadMore(kind)`, effetto sulle righe del tipo visibile, tetto di 10 pagine; errore o offline non chiudono | `SearchRequestCoordinator.kt`, `SearchScreen.kt`, `MainViewModel.kt` |
| 5 | L8: dalla ricerca la data non compariva quasi mai | **Corretto**: letta da `albumOfTrack.date` se c'è; altrimenti chiesta al catalogo all'apertura del menu, con cache | `GatewayTracks.kt`, `SquareApp.kt` |
| Dubbio L8 | Giorno «1» riempito da librespot | **Corretto**: 1 gennaio → anno; 1° del mese → mese e anno; scritto in `release_rules.rs` | `native/src/release_rules.rs` |
| Dubbio L5 | «N brani» contava anche file locali ed episodi; ordine | **Corretto**: conta solo i brani che entrano; il documento dice «ordine di Spotify» | `SquareApp.kt`, questo documento |
| Dubbio L10 | Annulla e «Togli» nel menu | **Corretto**: 5 secondi di Annulla (rimette al suo posto) e voce nel menu «…» | `HistoryRemoval.kt`, `SearchScreen.kt`, `SquareApp.kt` |
| Ritocco L11 | Chiavi inutili, nessun tetto, chiavi orfane | **Corretto**: (Spotify, crescente) toglie le chiavi; ultime 200 pagine; vecchie chiavi tolte una volta (valore da parte); scelta per le pagine mai ordinate in una funzione | `PreferencesStore.kt` |
| Ritocco L1 | Lettore chiuso anche senza album; bersagli; virgole | **Corretto**: lettore chiuso solo se l'album c'è, altrimenti avviso; 48 dp; virgole mute per TalkBack | `PlayerScreen.kt`, `SquareApp.kt`, `PlaylistScreen.kt` |
| Ritocco L9 | `clip(CircleShape)` prima di `softShadow` | **Corretto**: tolto | `PlaylistScreen.kt` |
| Test | L5 e L10 «nel ViewModel» | **Fatto** sulle classi che il ViewModel usa (vedi «Build e test») | `L5CollectionBatchAddTest`, `L10SearchMoreTest`, `L10SearchPagingUiTest` |
