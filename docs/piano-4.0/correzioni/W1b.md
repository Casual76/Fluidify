# W1b — I dati di Spotify: pagina artista, indirizzi tolti, testi

Lavoro del 3 dicembre 2026, ramo `t3/fluidify-dati-spotify` (partito da `c74e51a8` di `t3/fluidify-4`).
**Non ho fatto richieste vere a Spotify e non ho provato niente sul telefono**: ho letto il codice di Fluidify, quello di Square (fino alla 2.12.0) e la guida di Spotify, e ho scritto test con risposte d'esempio inventate. Quello che va provato è in fondo.

## In breve, per Alessio

- **La pagina artista torna a funzionare.** Il motivo del guasto: dal 9 marzo 2026 Spotify non dà più i «brani più ascoltati» di un artista alla tua app personale (quella in «modalità sviluppo»), e la pagina partiva proprio da lì. Ora Fluidify legge la pagina dell'artista **come la legge il sito di Spotify** (il «gateway» interno), con la sessione del motore: **non serve più la tua app Spotify** per aprire un artista. La tua app resta solo come riserva.
- **Suonare un artista** usa la stessa strada.
- **Segui artista, aggiungi amico, salva album e playlist (il +) e le loro spunte** passano prima dalle strade interne di Spotify, poi dal nuovo indirizzo della Web API (`/me/library`), e solo alla fine da quelli vecchi.
- **Crea playlist** usa il nuovo indirizzo, e una playlist «privata» **nasce davvero privata** (prima nasceva pubblica).
- **Android Auto**: la ricerca chiedeva 30 risultati (ora il massimo è 10, quindi falliva): ora usa la stessa ricerca della app.
- **Nuove uscite della home**: l'indirizzo è stato tolto; ora vengono dalla pagina «Nuove uscite» di Spotify.
- **Ascoltatori mensili**: ora arrivano (pagina artista e pannello Info del player).
- **Testi**: c'è una fonte in più, **LRCLIB**, solo dove gli altri non hanno testi (o li hanno senza tempi). Nessuna impostazione nuova.
- La pagina artista ha già pronti nei dati **ultima uscita, biografia, artisti simili, singoli ed EP completi**: la grafica nuova li mostrerà dopo l'engine 4.0.

## Le strade di Spotify, in parole semplici

- **Gateway** (`api-partner.spotify.com/pathfinder`): è come il sito di Spotify legge le sue pagine. Funziona per chiunque sia collegato, con la sessione del motore librespot, quindi **anche senza Soloist e senza la tua app**. Ogni richiesta ha un «codice» (hash) che Spotify ogni tanto cambia: Fluidify legge i codici aggiornati dal file di Square (`pathfinder.json`) una volta al giorno, e ha nell'app gli ultimi codici buoni. Se un codice scade, si passa alla riserva.
- **Motore (spclient / rootlist)**: è come l'app ufficiale cambia la lista delle tue playlist. Serve per il + delle playlist, perché il gateway le rifiuta.
- **Web API** (`api.spotify.com`): l'indirizzo «pubblico», con la tua app personale. Dal 9 marzo 2026 molte parti non ci sono più per le app in modalità sviluppo. Ora è **solo la riserva**.

## Voce per voce

| # | Cosa | Stato | Strada di Spotify usata | Riserva |
|---|---|---|---|---|
| C1 | Pagina artista e «suona artista» | **Fatto** | Gateway `queryArtistOverview` (+ `queryArtistDiscography*` per i singoli e gli album oltre la prima pagina) | Web API (`artists/{id}`, `artists/{id}/albums` per scaffale; i brani top dal motore, perché `top-tracks` è tolto) |
| C2 | Segui artista, aggiungi amico, spunta «segui già», artisti seguiti in libreria | **Fatto** | Gateway `addToLibrary`/`removeFromLibrary`, `followUsers`, `areEntitiesInLibrary`, `libraryV3` | `PUT/DELETE /me/library`, `GET /me/library/contains`; poi i vecchi `me/following` |
| C3 | Salva album / playlist (+), la spunta, album salvati, **elimina playlist** | **Fatto** | Album: gateway. Playlist: **rootlist del motore** (codice nativo nuovo, idea di Square `314ec10a`) | `/me/library`; poi i vecchi `me/albums` e `playlists/{id}/followers` |
| C4 | Crea playlist | **Fatto** | — (Square la crea col motore; qui no, vedi sotto) | `POST /me/playlists` (sostituisce `users/{id}/playlists`, tolto) |
| C5 | Ricerca di Android Auto, fila «This Is», ricerca di riserva | **Fatto** | Android Auto usa la ricerca del gateway; «This Is» arriva con la pagina artista | Web API con al massimo 10 risultati |
| C6 | Nuove uscite della home | **Fatto (in parte)** | Gateway `browsePage` della pagina «Nuove uscite» | `browse/new-releases` (tolto per le app personali; resta per chi lo ha ancora) |
| C7 | Follower dell'artista | **Fatto** | Dalla pagina dell'artista del gateway (`stats.followers`) | Nessuna: la Web API non li manda più |
| C8 | Ponte con Aria (`/tracks` → `/items`) | **Fatto** | — | `GET/POST/DELETE /playlists/{id}/items`, campo `item`; risposta ad Aria uguale a prima |
| C9 | Playlist «privata» che nasce pubblica | **Fatto** | — | `"public": false` ora viene spedito davvero |
| C22 | Ascoltatori mensili; codice di riserva delle playlist | **Fatto** | Codici del gateway presi dal file di Square (`artistOverview` e altri); codice playlist aggiornato a quello di Square `b785e156` | — |
| L9 | Dati della pagina artista completa | **Fatto (solo dati)** | Stessa risposta di C1 | — |
| T1 | Testi da LRCLIB | **Fatto** | — (LRCLIB è un database aperto) | — |

### C1 — Pagina artista (la priorità)

- **Perché si rompeva**: la pagina chiamava per prima `GET /artists/{id}/top-tracks`, **tolto** per le app in modalità sviluppo (guida di Spotify: «Removed», senza sostituto). Un errore lì faceva fallire tutta la pagina. In più: `artists/{id}/albums` non dice più a quale scaffale appartiene un disco (`album_group` tolto), quindi anche con la tua app gli scaffali sarebbero rimasti vuoti; e i follower non arrivano più.
- **Cosa fa ora**: chiede al gateway la pagina dell'artista come il sito di Spotify (`queryArtistOverview`, Square `f915b407`, `53e50d63`). Da lì arrivano: i 10 brani più ascoltati nell'ordine di Spotify (completati col motore), album, singoli ed EP, raccolte, «appare in», le playlist («This Is» per prima), artisti simili, ultima uscita, biografia, follower, ascoltatori mensili e se lo segui già. Se un artista ha più singoli o album di quelli della prima pagina, li legge tutti come il sito (Square `658ba2b4`), fino a 300 e per al massimo 6 secondi. Aspetta fino a 8 secondi che il motore sia pronto se la pagina si apre appena avviata l'app.
- **Non serve più collegare la Web API** per aprire un artista: il riquadro «Questa pagina artista richiede la Web API» compare solo se non sei collegato a Spotify per niente.
- **Riserva**: se il gateway non risponde (codice scaduto), la pagina si costruisce con la Web API, scaffale per scaffale, e i brani top dal motore.
- **Suona artista** (`SpotifyBackend.tracksOf`): gateway → motore → Web API.
- **Ritocco grafico minimo (annotato)**: nella riga sotto il nome ora compaiono gli **ascoltatori mensili** quando ci sono, altrimenti i follower, come già nel pannello Info del player. Stesso testo, stesso stile (`PlaylistScreen.kt`, `ArtistAbout`).
- I **generi** non sono nella pagina del gateway: se la tua app è collegata li chiede ancora alla Web API (lì ci sono ancora), senza aspettarli più di 3 secondi.
- File: `data/ArtistOverview.kt` (nuovo), `data/Gateway.kt`, `data/PathfinderKeys.kt`, `ui/MainViewModel.kt`, `backend/SpotifyBackend.kt`, `ui/library/PlaylistScreen.kt` (ritocco).
- Test: `ArtistOverviewTest` (risposta d'esempio inventata in `app/src/test/resources/spotify/artist-overview.json`).

### C2 / C3 — Segui, salva, spunte

- **Perché**: Spotify ha tolto `PUT/DELETE /me/following`, `GET /me/following/contains`, `PUT/DELETE /me/albums`, `GET /me/albums/contains`, `PUT/DELETE /playlists/{id}/followers`, `GET /playlists/{id}/followers/contains` (e lo stesso per i brani). Al loro posto c'è `/me/library`, che prende gli indirizzi `spotify:…`.
- Prima Fluidify provava a scrivere con la credenziale del motore e poi con la tua app sugli indirizzi vecchi: con la tua app ora rispondono «vietato», con il motore spesso «troppe richieste». Le **spunte** («segui già», «salvato») chiedevano alla Web API con indirizzi tolti: per questo il + e la spunta potevano sparire.
- **Ora**, in quest'ordine (`data/SpotifyLibraryWrites.kt`, nuovo):
  1. le strade di Spotify: gateway per album, artisti e brani; `followUsers` per gli amici; **la rootlist del motore per le playlist** (codice nativo nuovo `set_in_rootlist` in `native/src/playlists.rs`, idea di Square `314ec10a`);
  2. `/me/library` della Web API;
  3. gli indirizzi vecchi, solo se il nuovo risponde come un indirizzo tolto (400/403/404/405/410). Un «troppe richieste» (429) non viene ripetuto altrove.
- **Spunte**: gateway → `/me/library/contains` → vecchie domande → la libreria già sul telefono.
- **Liste della libreria** (artisti seguiti, album salvati): gateway `libraryV3` prima, Web API dopo. Funzionano anche senza la tua app.
- **Aggiungi amico**: non chiede più la Web API; usa `followUsers` del gateway.
- **Elimina playlist** (che su Spotify vuol dire «togli dalla libreria»): rootlist prima, poi `/me/library`, poi il vecchio indirizzo. Era anch'esso un indirizzo tolto.
- Errori: «sessione scaduta» compare solo se Spotify rifiuta davvero la credenziale (401), non più per un 403 o un 429 (Square `e7effb36`).
- Test: `SpotifyLibraryWritesTest` (l'ordine delle strade), `GatewayLibraryTest` (le risposte della libreria).

### C4 / C9 — Crea playlist

- `POST /users/{id}/playlists` è tolto; ora `POST /me/playlists` (stessa credenziale di prima: prima il motore, poi la tua app).
- **C9 (sicuro)**: `"public": false` non veniva mai scritto (un valore uguale al «di serie» non si scrive) e Spotify, senza quel campo, crea la playlist **pubblica**. Ora il campo è «vuoto = non toccare» e la creazione dice esplicitamente `false` (Square `d4feef0e`). Rinominare non cambia la visibilità.
- Vale per l'app, per il menu delle playlist e per il ponte con Aria (che già controllava che la playlist nata fosse privata: prima quel controllo falliva).
- Square crea le playlist **col motore** (servizio playlist), senza Web API. Qui non l'ho portato: richiede altro codice nativo (creazione + nome + descrizione) e oggi Fluidify mostra «crea playlist» solo con la tua app collegata. Si può fare in un secondo momento.
- Test: `WebApiMigrationTest`.

### C5 — Limiti nuovi della ricerca

- Ricerca della Web API: massimo **10** (prima 50), e di serie 5. Fluidify chiedeva 30 (Android Auto) e 20 (ricerca di riserva, «This Is»): Spotify risponde con errore.
- Android Auto ora usa la stessa ricerca della app (gateway, Web API solo dopo), 10 brani.
- La fila «This Is» arriva con la pagina artista; la ricerca per nome resta come riserva, con 10.
- Tutte le ricerche della Web API ora hanno 10 di serie.

### C6 — Nuove uscite della home

- `browse/new-releases` è tolto senza sostituto. Ora la fila legge la pagina «Nuove uscite» di Spotify dal gateway (`browsePage`, come la scheda «New» di Square) e prende i primi 12 dischi; la Web API solo se il gateway non risponde.
- **Limite**: il resto della home «personale» (artisti più ascoltati, brani in ripetizione…) in Fluidify si carica **solo se la tua app è collegata** (è costruito così da prima). Non l'ho cambiato: è una parte più grande della home e tocca la sua presentazione. Si può fare dopo (Square legge anche quelli dal gateway, `userTopContent`).
- Il codice del gateway per `browsePage` **non** è nel file di Square (Square lo tiene solo nell'app): l'ho messo nell'app e si può aggiornare dal file di Fluidify (`pathfinder-fluidify.json`, chiave `browsePage`).

### C7 — Follower

- `followers` è tolto dall'artista della Web API. Ora vengono dalla pagina del gateway, sia nella pagina artista sia nel pannello Info del player.

### C8 — Ponte con Aria e playlist

- `/playlists/{id}/tracks` → `/playlists/{id}/items` per leggere, aggiungere e togliere; nelle risposte il brano ora sta in `item` (e `track` è diventato un sì/no); per togliere si manda `items`. Corretto in `SpotifyApi.kt`, che serve sia ad Aria sia alla app (riserva delle playlist).
- **Ad Aria** il ponte risponde **con la stessa forma di prima** (`track`, `added_at`), così Aria non deve cambiare.
- Il conteggio dei brani della playlist ora si legge sia come `items.total` sia come `tracks.total`.
- Nota della guida: in modalità sviluppo `/items` risponde **solo per le playlist tue o collaborative**.

### C22 — Codici del gateway e ascoltatori mensili

- Fluidify aspettava il codice della pagina artista dal suo file (vuoto). Square ora lo pubblica nel suo file: Fluidify lo legge da lì (e il proprio file può ancora scavalcarlo). Aggiunti anche i codici di discografia, libreria, modifica libreria e amici, con gli ultimi valori buoni nell'app.
- Aggiornato il codice di riserva delle playlist a quello nuovo di Square (`b785e156`): prima nell'app c'era quello vecchio, già ritirato da Spotify (si salvava solo perché il file di Square veniva letto ogni giorno).
- File: `PathfinderKeys.kt`, `pathfinder-fluidify.json`.

### L9 — Pagina artista completa (solo dati)

- Pronti nel ViewModel (`PlaylistState`): `latestRelease` (ultima uscita con data e numero di brani), `biography` (testo pulito, senza codice HTML), `monthlyListeners`, `relatedArtists`; e già prima `albums`, `singles` (ora tutti, con «EP • anno» per gli EP), `appearsOn`, `artistPlaylists`, `followers`, `genres`, brani top.
- La pagina di oggi mostra quelli che aveva già (più gli ascoltatori mensili nella riga sotto il nome). **Ultima uscita, biografia e artisti simili** aspettano la grafica nuova dopo l'engine 4.0.
- Nei dati ci sono anche la foto larga dell'intestazione (`ArtistOverview.headerUrl`) e il tipo di ogni uscita (`ArtistRelease.type`), se serviranno.

### T1 — Testi da LRCLIB

- `LrcLib.kt` c'era ma non era usato. Ora l'ordine dei testi è: AMLL (a parola) → archivio lossless (a parola) → **Spotify** → **LRCLIB**.
- LRCLIB si chiede **solo** se Spotify non ha testi o li ha senza tempi; vince Spotify se ha testi a tempo. Se LRCLIB ha testi a tempo e Spotify solo il testo semplice, si mostrano quelli di LRCLIB.
- Ricerca migliorata come in Square (`fd06eae6`): titolo pulito («feat.», «Remaster»…), artista principale, e una ricerca di riserva che sceglie i testi con la durata più vicina (entro 4 secondi), così non si mostrano testi di un'altra versione. Le versioni «Live» restano tali.
- Niente richieste a LRCLIB quando l'app è offline. Tempi brevi (5–8 secondi). Nessuna impostazione nuova.
- Test: `LrcLibTest`.

## Altre correzioni trovate per strada

- **Cuore dei brani**: la domanda di riserva «è tra i preferiti?» usava `me/tracks/contains` (tolto): ora `me/library/contains` prima.
- **Elimina playlist** (sopra, C3).

## Cosa resta com'era (e perché)

- **Home personale e libreria dell'orologio**: ancora legate alla tua app (Web API), con indirizzi che però **esistono ancora** (`me/top`, `me/albums`, `me/following` in lettura). Non si rompono; passarle al gateway è un lavoro a parte.
- **Crea playlist col motore** (Square): non portato, vedi C4.
- Il riquadro «collega la Web API» per l'artista resta nel codice, ma compare solo senza sessione Spotify.

## Dove Soloist potrebbe dare di più

- In Square **Soloist non serve per questi dati**: anche Square li legge dal gateway con la sessione di librespot. Quindi tutto quello che c'è qui funziona già col solo librespot.
- Dove potrebbe aiutare in futuro: (1) Soloist è il client ufficiale e porta la sua versione aggiornata: se Spotify un giorno rifiutasse le richieste al gateway fatte «a nome» di librespot, la credenziale e la versione del client di Soloist sarebbero la riserva naturale; (2) quando suona Soloist, coda e contesto arrivano dal player ufficiale, utile per «suona artista» con la radio dell'artista come fa Spotify; (3) le pagine «ufficiali» (per esempio la radio o il DJ) le gestisce già lui. Sono idee da verificare quando Soloist sarà in Fluidify (ondata 2–3), non promesse.

## Codice nativo

- Nuovo: `set_in_rootlist` in `native/src/playlists.rs` (mette o toglie una playlist dalla tua libreria come fa l'app ufficiale), più il collegamento in `native/src/ffi.rs` e `core/.../NativeBridge.kt` (`setInRootlist`). Non ho toccato i file `librespot-*`.

## Build e test

Tutte le corse sono passate dalla coda condivisa del PC.

- `fy-w1b-test`: fallita prima di compilare (mancava `local.properties` col percorso dell'SDK nel worktree; copiato da quello del progetto).
- `fy-w1b-test2`: un errore di compilazione (tipo generico in `GatewayLibrary.kt`), corretto nel commit «tipo generico del lettore della libreria».
- `fy-w1b-test3`: compilazione dell'app **riuscita**; 150 test, **147 passati, 3 falliti**. I test nuovi passano tutti (31): `ArtistOverviewTest` (10), `GatewayLibraryTest` (5), `SpotifyLibraryWritesTest` (6), `WebApiMigrationTest` (5), `LrcLibTest` (5). Passano anche i test esistenti vicini: tutto `bridge.*` (ponte con Aria, 86), `RootArtistNavigationPolicyTest`, `PlaylistEntriesTest`, `RootAccountWriteApiTest`, `SearchFailureTest`.
  - I 3 falliti **non toccano il codice cambiato qui**: `I08SpotifyLibraryTest.interruptedSecondPage…` e `PlaylistWriteClientTest.receiptRevocation…` provano `I08SpotifyLibrary.kt` e `PlaylistWriteApi.kt`, che non ho modificato; `I10DiscoveryAccessUiTest` non parte perché Robolectric vuole Java 21 per l'SDK 36 e la build usa Java 17 (ambiente). Non li ho rilanciati sul commit di partenza.
- Core Rust (`:core:cargoBuild`, solo arm64): `fy-w1b-core-arm64` e `fy-w1b-core-arm64b` interrotte a metà dal riavvio del server di T3 (nessun errore del codice); `fy-w1b-core-arm64c` **riuscita** (PASS, 2 min 25 s dopo 72 min di coda). La nuova `set_in_rootlist` compila senza avvisi; gli unici due avvisi sono in codice che c'era già (`vendor/librespot-core`, `engine.rs`).
- Per compilare nel worktree ho preparato il sottomodulo `engine` al commit già fissato (`d4ac035`, solo lettura) e copiato `local.properties` (percorso dell'SDK, ignorato da git).

## Da provare sul telefono (circa 20 minuti)

Con una build di prova (non quella vera: serve l'`applicationId` di prova dell'engine 4.0).

1. **Pagina artista senza la tua app** (5 min): in Impostazioni scollega la Web API (o prova prima di collegarla). Apri 3 artisti diversi (uno grande, uno piccolo, uno con molti singoli). Devono comparire: brani top, album, singoli ed EP (anche oltre i primi 10), «appare in», playlist con «This Is» per prima, la riga con gli **ascoltatori mensili**. Premi play sulla pagina e «suona artista» da un menu.
2. **Stessa cosa con la tua app collegata** (2 min): la pagina deve essere uguale, con in più i generi nella riga.
3. **Segui / smetti di seguire** un artista (2 min): la spunta deve restare; chiudi e riapri la pagina, poi controlla nell'app ufficiale di Spotify.
4. **+ su un album e su una playlist non tua** (3 min): salva, controlla la spunta, riapri; controlla nell'app ufficiale; poi togli. **Elimina** una tua playlist di prova.
5. **Crea una playlist «privata»** (2 min) e controlla nell'app ufficiale che sia privata.
6. **Aggiungi un amico** dal link del suo profilo (1 min).
7. **Home** (1 min): la fila «Nuove uscite» deve avere dischi (con la tua app collegata).
8. **Android Auto o l'emulatore DHU** (2 min): cerca una canzone a voce o con la tastiera; devono uscire risultati.
9. **Testi** (2 min): una canzone poco nota o italiana di nicchia che prima non aveva testi; una che su Spotify ha solo il testo semplice.
10. **Aria** (opzionale, 2 min): chiedi ad Aria di leggere una tua playlist e di aggiungere un brano.

Se qualcosa non va, basta dirmi quale passo e cosa si vede; nel log di Android le righe utili hanno i tag `SquareGateway`, `SquareUi`, `SpotifyLibrary`.

## Domande per Alessio

Nessuna bloccante. Due scelte facoltative per dopo:

1. **Home personale senza la tua app**: vuoi che la home (artisti più ascoltati, brani in ripetizione, «nuovo dai tuoi artisti») funzioni anche senza la tua app Spotify, leggendola dal gateway come Square? È un lavoro a parte, medio.
2. **Crea playlist col motore** come Square, così si può creare una playlist anche senza la tua app?
