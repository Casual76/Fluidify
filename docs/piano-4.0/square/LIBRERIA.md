# Le novità di Square per libreria e pagine

Lavoro del 4 dicembre 2026, ramo `t3/fluidify-libreria` (partito da `c8cb221d` di `t3/fluidify-4`).
Sono le «piccole utili» scelte da Alessio (`PIANO.md`, «Decisioni di Alessio»; elenco in `NOVITA-SQUARE.md`, sezione 3.2).
Il codice di Lelonio (Square, GPLv3) è ripreso dove si poteva, con l'attribuzione nei commit e nei commenti.
**Non ho fatto richieste vere a Spotify e non ho provato niente sul telefono**: i test usano dati inventati.

## In breve, per Alessio

- Dal menu di un brano ora puoi **andare all'album** e **all'artista**; se il brano ha più artisti, c'è una riga per ognuno. Nel lettore, **toccando il titolo** si apre l'album. Nella pagina di un album, **sotto il titolo ci sono gli artisti**, e ognuno apre la sua pagina.
- Dal menu «…» di un album o di una playlist puoi **aggiungere tutti i brani a un'altra playlist** (o ai Brani che ti piacciono).
- I brani **espliciti** hanno la piccola **«E»** prima dell'artista: nelle liste, nella ricerca e nel lettore. TalkBack legge «Esplicito».
- La pagina di un album dice il **giorno di uscita** («Album · 8 marzo 2019 · 12 brani · 45 min»); il menu di un brano lo dice sotto l'artista.
- La **pagina artista** è completa: ultima uscita in alto, brani più ascoltati, album, singoli ed EP, «appare in», playlist, **«Ai fan piacciono anche»** (artisti simili, tondi) e in fondo la **biografia** («altro» per leggerla tutta). Gli ascoltatori mensili c'erano già.
- **Ricerca**: scegliendo un tipo (Brani, Artisti, Album, Playlist) e scorrendo in fondo arrivano **altri risultati**. Le **ricerche recenti** si tolgono una per una **trascinandole verso destra** (verso sinistra resta «in coda»).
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
- **Titolo nel lettore**: un tocco apre l'album (il lettore si chiude prima). Per TalkBack è un pulsante «Vai all'album». Un file del telefono resta testo semplice.
- **Pagina album**: sotto il titolo i nomi degli artisti dell'album (quelli presenti in tutti i brani; se nessuno, il primo artista del primo brano), ognuno apre la sua pagina.
- Per far arrivare l'album al lettore, il brano in coda ora porta anche l'indirizzo dell'album e il segno «esplicito» (`EXTRA_ALBUM_URI`, `EXTRA_EXPLICIT` in `core`). Anche i brani letti dal gateway e dalla Web API ora portano l'album.

### L5 — Un album o una playlist intera in un'altra playlist (Square `08efc670`)

- Nel menu «…» della pagina di un album o di una playlist: **«Aggiungi l'album a una playlist»** / **«Aggiungi tutto a una playlist»**. Compare solo quando la lista è arrivata tutta (come «metti in coda»).
- Si apre lo stesso foglio di «aggiungi a una playlist», col titolo «Nome · N brani». La playlist di partenza non è fra le destinazioni.
- **Differenza da Square**: Square, per Spotify, usa la Web API (serve la tua app). Fluidify aggiunge **un brano alla volta col motore**, come fa già per il singolo brano: niente app personale. Per una playlist lunga ci vuole qualche secondo (la riga mostra la rotellina). Se Spotify rifiuta un brano a metà, quelli già aggiunti restano e il foglio dice l'errore.
- Si prendono solo i brani di Spotify (niente file del telefono né episodi), una volta sola ciascuno, nell'ordine della pagina.
- Scelta «Brani che ti piacciono»: mette il cuore a tutti.

### L7 — Il segno «E» (Square `8a2cb31b`)

- Prima dell'artista: nelle righe di playlist e album, nella ricerca (risultati e ricerche recenti) e nel lettore (telefono e tablet).
- Ripreso da Square con due ritocchi: la lettera segue la **grandezza dei caratteri** del telefono, e **TalkBack** dice «Esplicito» invece di «E». Il colore è quello della riga (si legge in chiaro, scuro e nero assoluto).

### L8 — Data di uscita (Square `0975aabb`)

- Il motore ora passa la data del disco insieme al brano (`native/src/catalog.rs`, funzione `release_date` di Square). Un «1 gennaio» vuol dire «solo l'anno» (librespot riempie così le date incomplete).
- **Pagina album**: «Album · 8 marzo 2019 · 12 brani · 45 min». **Menu del brano**: «Artista · 8 marzo 2019». Scritta nella lingua del telefono; «marzo 2019» o «2019» se Spotify non sa di più.

### L9 — La pagina artista completa (Square `f915b407`, `658ba2b4`)

- I dati erano già pronti (lavoro W1b). Ora si vedono, con i **componenti dell'engine 4.0**:
  - **Ultima uscita**, in alto sotto gli ascoltatori mensili: una riga del gruppo dell'engine (`FluidListGroup` + `FluidListRow`) con copertina, «Ultima uscita», titolo, data e numero di brani. Tocca per aprirla. Non c'è mentre cerchi fra i brani.
  - **Brani più ascoltati, album, singoli ed EP, appare in, playlist**: come prima (i singoli ed EP ora sono tutti, dal lavoro W1b).
  - **Ai fan piacciono anche**: la fila degli artisti simili, tondi come gli artisti in tutta l'app.
  - **Informazioni**: la biografia, 4 righe e «altro» per aprirla sul posto (`FluidExpandableText` dell'engine).
- Con caratteri grandi i titoli delle file vanno su due righe. Nessuna sezione vuota compare se Spotify non ha quel dato.

### L10 — Ricerca: altri risultati e ricerche recenti (Square `a08d90bb`, `9d6f7d33`)

- **Altri risultati**: sotto un tipo (Brani, Artisti, Album, Playlist), quando arrivi a 4 righe dalla fine si chiede la pagina dopo, con la stessa strada della prima (gateway, poi Web API), e si aggiunge senza doppioni. Una rotellina in fondo mentre arriva. Si ferma quando una pagina non porta niente di nuovo, o se non arriva (rete). Su «Tutto» non serve: lì si vedono solo i primi di ogni tipo.
- Una pagina che arriva dopo che hai cambiato ricerca **viene buttata** (non si mescola con la nuova). Rispetta la modalità offline e il cambio di account come la prima pagina.
- **Ricerche recenti**: trascinando una riga **verso destra** la togli (quella sola); **verso sinistra** resta «aggiungi in coda». È il gesto dell'engine (`fluidSwipeActions`): le due azioni sono anche fra le azioni di TalkBack della riga.
- **Differenza da Square**: Square ricorda nelle ricerche recenti anche artisti, album e playlist. Fluidify ricorda ancora solo i brani suonati (quella parte non era fra le voci scelte).

### L11 — Ogni playlist ricorda il suo ordinamento (Square `d188e86a`)

- L'ordinamento (e il verso) si salva **per pagina**, con l'indirizzo della playlist, dell'album o dell'artista. Le pagine mai ordinate partono nell'ordine di Spotify.
- L'ordinamento unico delle versioni precedenti **non viene riportato** su tutte le pagine (vedi le domande).

## Confini con gli altri lavori

- `MainViewModel.kt` (Soloist): toccato **al minimo e lontano da `publishContext`**: stato e funzioni del foglio delle playlist (L5), `loadMoreSearch` e due campi della ricerca (L10), l'ordinamento per pagina (L11). Nessuna modifica alla coda o alla riproduzione.
- `PlaybackService.kt`, `MainActivity.kt`, `SoloistPlayer`, `SoloistLink`, `RemoteConnect`, `DisplayedPlaybackQueue`, `native/src/engine.rs`: **non toccati**. Conseguenza: la coda rimessa dopo un riavvio non porta album ed «E» finché non si fa partire una lista nuova; il titolo del lettore apre comunque l'album, chiedendolo al catalogo.
- `core/…/LibrespotPlayer.kt` e `PlayQueue.kt`: aggiunti due campi che la coda porta con sé (album ed esplicito), nient'altro.
- `native/src/catalog.rs`: aggiunta solo la data di uscita (L8).
- Home e Wrapped: non toccati. Traduzioni vecchie: non toccate, solo frasi nuove.
- **Engine**: non modificato, e **nessuna richiesta FY**: tutto quello che serviva c'era (`FluidListGroup`, `FluidListRow`, `FluidExpandableText`, `fluidSwipeActions`, il menu contestuale e il foglio dell'engine).

## Commit

Uno per voce, sul ramo `t3/fluidify-libreria`, nell'ordine: C14 `1f0edef4`, L1 `a182a559`, L7 `265899b4`, L8 `d7a645bb`, L9 `dc2f4b6e`, L5 `b8dda8e6`, L10 `9cf4c5dd`, L11 `a1bc1129`, più questo documento.
Le voci si toccano negli stessi file (menu, intestazione dell'album, coda), quindi qualche pezzo sta nel commit della voce vicina e il messaggio lo dice: i campi della coda per la «E» sono in L1, gli artisti dell'album (L1) sono nei commit L8 e L9 insieme alla data e alla pagina artista. **Compila l'ultimo commit**; quelli in mezzo non sono stati compilati uno per uno.

## Build e test

Tutte le corse sono passate dalla coda condivisa del PC, con Java 21 di Android Studio e il core Rust solo ARM64.

| Corsa | Esito | Cosa |
|---|---|---|
| `fy-libreria-compila1` | FAIL (errore mio) | Dopo 9 min 38 s di coda e 2 min 26 s di corsa. Un'annotazione `@Composable` staccata dalla sua funzione in `PlayerScreen.kt` quando ho inserito `albumOpener`. Corretto. Nessun altro errore nell'app. |
| `fy-libreria-test1` | FAIL atteso, poi chiarito | 1 min 39 s di coda, 4 min 49 s di corsa. **Core Rust compilato** (nessun avviso in `catalog.rs`; l'unico avviso di `squarecore` è in `engine.rs`, già c'era). **Core 58/58.** App: 83 test in 19 classi, 77 passati. I 2 rossi di `I09CollectionSearchUiTest` (filtro Download) sono **già rossi sulla base** (`INTEGRAZIONE-1.md`: «un testo che non compare»), non toccano il codice cambiato. I 4 rossi di `L9ArtistPageUiTest` erano del test: girava con un'`Application` semplice e `Artwork.kt:158` vuole una `SquareApplication` (stesso motivo noto in `INTEGRAZIONE-1.md`). |
| `fy-libreria-test-l9` | **PASS** | `L9ArtistPageUiTest` con `SquareApplication`: 4/4, 88 s, senza coda. |

Test nuovi, tutti verdi: `C14LibraryDuplicatesTest` 3, `TrackDetailsTest` 7, `L9ArtistPageUiTest` 4, `L5CollectionBatchAddTest` 3, `L10SearchMoreTest` 4, `L11TrackOrderPerPageTest` 3.
Test vicini, verdi: `SearchRequestCoordinatorTest` 5, `I07SearchRecoveryTest` 2, `RootSearchPublicationTest` 2, `PlaylistSearchUiTest` 8, `RootCollectionPickerRecoveryTest` 4, `I08CollectionWriteLeaseTest` 2, `I13PlayerAccessibilityTest` 4, `I13PlayerScreenOnTest` 3, `PlaylistEditUiTest` 3, `SearchFailureTest` 3, `WebApiMigrationTest` 5, `ArtistOverviewTest` 11.
Non ho costruito l'APK: serve per le prove sul telefono (comando nella lista E4, `PROVE-E4.md`).

## Da provare sul telefono (circa 35 minuti)

Con la copia di prova E4, su **S25** e poi le prove segnate «Tab» sul **Tab S9** (anche in orizzontale). Una passata in chiaro, una in scuro e una in nero assoluto basta farla sulle pagine album e artista.

1. **Libreria con doppioni (C14)** (2 min): apri la Libreria in griglia e in elenco, scorri fino in fondo, cambia filtro (Playlist, Album, Artisti, Download). Non deve chiudersi. Se nell'app ufficiale hai la stessa playlist due volte, qui deve comparire una volta.
2. **Vai all'album / all'artista (L1)** (5 min):
   - in Ricerca tocca «…» su un brano: «Vai all'album» apre l'album, «Vai all'artista» l'artista; con un brano a due artisti ci sono due righe «Vai a …»;
   - in una playlist, pressione lunga su un brano: le stesse voci; nella pagina di un album non c'è «Vai all'album»;
   - nel lettore aperto tocca il **titolo**: il lettore si chiude e si apre l'album. Rifallo dopo aver chiuso e riaperto l'app (la coda rimessa: l'album deve aprirsi lo stesso, magari dopo un attimo). **Tab**: stesso tocco nel lettore a due colonne;
   - nella pagina di un album tocca il **nome dell'artista** sotto il titolo.
3. **«E» (L7)** (2 min): cerca un brano esplicito (per esempio rap): la «E» c'è nella ricerca, nella playlist e nel lettore, accanto all'artista. Con **caratteri grandi** (Impostazioni di Android → Dimensione carattere al massimo) la «E» cresce con il testo. Con **TalkBack** sulla riga si sente «Esplicito».
4. **Data di uscita (L8)** (2 min): apri tre album (uno nuovo, uno degli anni '80, uno vecchissimo): sotto il titolo «Album · giorno mese anno · N brani». Nel menu «…» di un brano dalla ricerca, sotto l'artista c'è la data.
5. **Pagina artista (L9)** (6 min): apri 3 artisti (grande, piccolo, uno con molti singoli). In alto **Ultima uscita** (tocca: apre il disco), poi brani, album, singoli ed EP, appare in, playlist, **Ai fan piacciono anche** (tondi, tocca: apre l'artista), in fondo **Informazioni** con «altro». Prova la ricerca fra i brani dell'artista: l'ultima uscita sparisce finché cerchi. **Tab** in orizzontale: le file scorrono di lato e la biografia si legge. Con TalkBack la riga dell'ultima uscita si legge tutta insieme.
6. **Album intero in una playlist (L5)** (5 min): da un album, «…» → «Aggiungi l'album a una playlist» → scegli una tua playlist di prova: la rotellina gira, poi «Aggiunto a …»; apri la playlist e controlla i brani (anche nell'app ufficiale). Rifallo da una playlist lunga (100+ brani) e cronometra. Prova «Brani che ti piacciono» con un album piccolo. La playlist di partenza non deve comparire fra le destinazioni.
7. **Ricerca (L10)** (5 min): cerca una parola comune («love»), tocca il filtro **Brani** e scorri giù: arrivano altri brani, con la rotellina in fondo, senza doppioni; lo stesso con Artisti e Album. Cambia ricerca mentre carica: niente risultati vecchi mescolati. In **modalità offline** non deve chiedere niente. Nelle **ricerche recenti** (casella vuota) trascina una riga **a destra**: sparisce; un'altra **a sinistra**: va in coda e resta. Con **TalkBack** le due azioni sono nel menu delle azioni della riga.
8. **Ordinamento per playlist (L11)** (3 min): ordina la playlist A per titolo e la B per data; esci, riapri A e B: ognuna ha il suo. Una playlist mai ordinata è nell'ordine di Spotify. Chiudi l'app del tutto e ricontrolla.
9. **Tema e Tab** (5 min): ripeti 4 e 5 in nero assoluto e su Tab S9 in orizzontale; il colore della pagina segue la copertina, la «E» e i link degli artisti restano leggibili.

Se qualcosa non va, basta dire il passo e cosa si vede.

## Domande per Alessio

1. **Ordinamento (L11)**: ora ogni playlist parte nell'ordine di Spotify, finché non la ordini tu. Prima c'era un ordinamento solo per tutte: se l'avevi scelto (per esempio «per titolo»), dopo l'aggiornamento le playlist torneranno nell'ordine di Spotify. Va bene così, o preferisci che l'ordinamento di prima valga per le playlist che non hai ancora ordinato?
2. **Album intero in una playlist (L5)**: Fluidify aggiunge un brano alla volta col motore, così funziona senza la tua app Spotify, ma una playlist di centinaia di brani può richiedere un po' (lo vedrai alla prova 6). Se è troppo lento, quando la tua app è collegata posso usare la sua strada, che ne aggiunge 100 alla volta. Vuoi?
3. **Ricerche recenti (L10)**: Square ricorda fra le ricerche recenti anche gli artisti, gli album e le playlist che hai aperto, non solo i brani suonati. Non era nella lista scelta: lo vuoi?
4. **Biografia (L9)**: l'ho messa in fondo alla pagina artista, come l'app di Spotify; Square la mette in alto, prima dei brani. Va bene in fondo?
