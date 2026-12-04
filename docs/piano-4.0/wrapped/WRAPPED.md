# Il Wrapped dell'anno in Fluidify

Ramo `t3/fluidify-wrapped` (parte da `c8cb221d` di `t3/fluidify-4`). Scelta di Alessio in `PIANO.md`:
«Wrapped: sì, completo», con animazioni e musica. Voce H1 di `square/NOVITA-SQUARE.md`.

## Cosa vede chi usa Fluidify

1. **Nella home**, accanto a «Tutto», compare il chip **«Wrapped»** con una piccola stella. Solo quando
   Spotify ha il Wrapped per quell'account e solo nella stagione (vedi sotto). Fuori stagione, o se
   Spotify non lo offre, il chip non c'è e non compare nessun errore.
2. Toccando il chip si apre **la pagina del Wrapped** (l'«hub»):
   - in alto una card con lo sfondo che si muove piano, «Il tuo Wrapped 2026», «Rivivi il tuo anno su
     Spotify.» e il tasto **«Andiamo!»**;
   - sotto, **«Solo per te»**: le playlist del Wrapped dell'account («I tuoi brani preferiti del 2026»);
   - poi le file della pagina di Spotify per l'anno («Il 2026 in musica»), se Spotify la manda.
3. **«Andiamo!»** apre **le storie** a tutto schermo, sopra la barra e il mini player:
   - le barre in alto si riempiono, una storia ogni 7 secondi (di più se in Android è impostato un
     «Tempo per agire» più lungo);
   - tocco a destra = avanti, a sinistra = indietro (rovesciato per l'arabo e l'ebraico); dito tenuto
     giù = ferma la storia;
   - tasti in alto: **pausa/riprendi**, **musica sì/no** (solo se la storia ha musica), **chiudi**;
   - trascinando giù, o col tasto indietro del telefono, le storie si chiudono;
   - ogni storia ha i suoi colori (quelli di Spotify), le parole entrano una dopo l'altra, i minuti
     contano da zero, le copertine e la canzone della storia in basso;
   - toccando la **canzone in basso** le storie si chiudono e la canzone parte nel player di Fluidify.

## Da dove vengono i dati

Tutto dalla sessione di librespot già aperta, come fa Square; **nessuna** app Spotify dello sviluppatore
né Web API.

| Cosa | Da dove | Come |
|---|---|---|
| Le storie | `POST https://spclient.wg.spotify.com/watch-feed-view/v1/feed`, risposta **binaria** (protobuf) | Il token è quello della sessione (`NativeBridge.accessToken()`), la lingua è quella dell'app. La richiesta è quella dell'app di Spotify: il feed `wrapped`, la storia `intro-1`, la pagina vuota (senza, Spotify risponde 400). |
| Le playlist del Wrapped | Dentro la stessa risposta | Gli indirizzi `spotify:playlist:…` che la risposta nomina. Il nome lo prende da quello che l'app conosce già (libreria, home, pagina dell'anno); se non lo conosce, «I tuoi brani preferiti del 2026». |
| La pagina dell'anno | Il gateway di Spotify, `browsePage` con `spotify:page:0JQ5DAqbMKFC7do0jUgBzi` | La stessa strada delle «Nuove uscite» di Fluidify. Solo playlist e album. |
| La musica delle storie | L'indirizzo `https://…` che ogni storia indica (l'anteprima di 30 secondi della canzone) | Scaricata in memoria, mai su disco. |

**Come si legge la risposta.** Lo schema del protobuf non è pubblico. Il codice di Square (ripreso quasi
uguale) riconosce i pezzi dalla forma: una riga di testo è un messaggio con il testo nel campo 1 e lo stile
nel campo 9 (colore nel 2, peso del carattere nel 5); una frase con «$1» si riempie con le righe che la
seguono; le classifiche sono «1», nome, artista; i giochi dell'app di Spotify (il quiz dell'età, le carte da
strappare, la cassa di album) e i «riprova» si saltano dove stanno. Se Spotify cambia la forma, le storie
che non si capiscono semplicemente non compaiono.

**Privacy.** La risposta resta solo in memoria, legata all'account che l'ha chiesta: all'uscita
dall'account (o con un altro account) si dimentica. Nel registro di Android finisce solo il codice HTTP
(«no Wrapped: HTTP 404»), mai il contenuto. Con la modalità offline manuale non parte nessuna richiesta
(né per le storie, né per la musica). Nessun dato va all'engine, alla diagnostica o ai report.

## La stagione

Spotify apre il Wrapped a inizio dicembre (29 novembre 2023, 4 dicembre 2024, 3 dicembre 2025) e lo
lascia durante gennaio. Fluidify:

- **chiede** solo **dal 15 novembre al 31 dicembre** (il Wrapped dell'anno) e **in gennaio** (quello
  dell'anno prima); dal 1° febbraio al 14 novembre non chiede niente e il chip non c'è;
- se Spotify risponde che non c'è (o non lo dà più), il chip non c'è;
- chiede **una volta per avvio** dell'app; se la rete manca, riprova alla visita successiva della home;
- la data è quella dell'engine (`rememberCurrentDate`): una home lasciata aperta la notte del 31 gennaio
  perde il chip da sola a mezzanotte.

La regola è in `data/wrapped/WrappedSeason.kt` ed è provata in `WrappedSeasonTest`.

## La musica senza rompere la coda

Ho scelto **le anteprime con il focus audio temporaneo**, come Square:

- ogni storia indica l'anteprima della sua canzone; Fluidify la suona con un piccolo player a parte
  (`ui/wrapped/WrappedAudio.kt`), a metà volume, in loop, con una dissolvenza al cambio di storia;
- quando parte, chiede ad Android il **focus audio temporaneo**: il player di Fluidify (librespot)
  si mette in pausa **al suo secondo**, come per una telefonata, e **non tocca la coda**;
- quando le storie si chiudono, il focus torna indietro e la canzone di prima **riparte da dov'era**;
- con «musica no» le anteprime si fermano (la canzone di prima resta in pausa finché le storie sono
  aperte); con «pausa» si fermano storia e musica; tenendo il dito giù si ferma solo la storia;
- una telefonata ferma anche le anteprime e le fa ripartire dopo;
- se la storia non ha musica, Fluidify non chiede il focus: niente si ferma per niente;
- **la canzone in basso** è l'unico punto che usa la coda: è un tocco esplicito («Ascolta …»), come
  toccare una canzone in qualunque altra pagina. Le storie si chiudono e il focus torna con un attimo
  di ritardo (0,8 s), così la canzone nuova parte al posto di quella vecchia senza che questa riparta un
  istante.

Niente di questo tocca `PlaybackService`, `LibrespotPlayer` o la coda: usa il comportamento che il
player ha già (`AudioFocusController` in `core`).

## Animazioni e grafica: l'engine al posto delle librerie di Square

| In Square | In Fluidify | Perché |
|---|---|---|
| Sfondi animati originali di Spotify (file Rive scaricati da `campaigns-service.spotifycdn.com`) con la libreria **Rive** | Lo **sfondo vivo dell'engine** (`FluidLiveBackgroundCanvas`, l'aurora) con i colori della storia | Niente libreria nativa nuova, niente file di animazione scaricati ed eseguiti, niente indirizzi del 2026 scritti a mano. L'aurora si ferma da sola con «Rimuovi animazioni», risparmio energetico, batteria scarica e app in sottofondo. |
| Font **Roboto Flex** (1,7 MB) per larghezza e peso dei titoli | Il carattere dell'engine (Inter) alle misure di Spotify | Il carattere c'è già; si perde solo la versione «larga» dei titoli. |
| Movimento scritto a mano | `FluidMotion` (molle e dissolvenze dell'engine), aptica dell'engine (apertura, chiusura, tocchi) | Il vocabolario unico dell'app. |
| Chip con la luce del Mix | `FluidChip` dell'engine con una stellina dell'accento | Le regole dell'engine. |
| Banner Rive nella card | Card con l'aurora nei colori di Fluidify, titolo e `FluidButton` | Il colore segue la regola di Fluidify fuori dalle storie. |

**Colori.** Fuori dalle storie (chip, card, file) tutto segue la regola di Fluidify: l'accento della
copertina in riproduzione, oppure dell'account Pampa, oppure l'indaco. **Dentro le storie** ci sono i
colori di Spotify, uno per storia (il fondo e le parole); se una parola non si legge sul suo fondo
(contrasto sotto 4,5:1) diventa bianca o nera. Le storie hanno sempre i loro colori anche col tema chiaro
o nero assoluto, come nell'app di Spotify.

**Librerie nuove: nessuna.** Il perché, con le licenze di quelle scartate, è in
`LICENSES/Square-Wrapped.md`.

## Accessibilità

- **Pausa** con un tasto sempre in vista, e **musica sì/no**.
- **TalkBack**: le storie non vanno avanti da sole; ogni storia si legge intera (descrizione di Spotify,
  poi tutte le righe, i minuti come numero, la canzone); al cambio di storia TalkBack la annuncia; ci sono
  le azioni «Storia successiva», «Storia precedente», «Metti in pausa le storie», «Chiudi il Wrapped» e,
  in fondo, due tasti avanti/indietro (le zone a destra e a sinistra non si trovano col dito che esplora).
- **Tempo per agire** di Android (Accessibilità): se è più lungo di 7 secondi, le storie durano quello.
- **Rimuovi animazioni** di Android: niente entrata delle parole, niente conteggio dei minuti (si vede il
  numero), niente salita della finestra, sfondo fermo. Le barre di avanzamento restano: dicono il tempo.
- Testi grandi: la storia scorre se non ci sta.

## Cosa è preso da Square

Commit `e5aff719` e `9ba54733` di Lelonio (GPL-3.0-or-later), elenco file per file in
`LICENSES/Square-Wrapped.md`. In breve: la richiesta e la lettura della risposta (quasi uguali), la
pagina dell'anno, i gesti delle storie, la misura dei caratteri, la durata delle storie e il volume
della musica. Scritto per Fluidify: la regola di stagione, la cache per account, la musica attraverso la
politica di rete e il passaggio del focus, l'accessibilità, la grafica con l'engine.

## File

Nuovi:
- `app/src/main/java/dev/lelonio/square/data/wrapped/WrappedFeed.kt` — richiesta e lettura (puro Kotlin);
- `.../data/wrapped/WrappedSeason.kt` — la stagione;
- `.../data/wrapped/WrappedHub.kt` — la pagina dell'anno e le playlist dell'account;
- `.../data/wrapped/SpotifyWrapped.kt` — la richiesta di rete e lo stato;
- `.../ui/wrapped/WrappedStories.kt` — le storie;
- `.../ui/wrapped/WrappedAudio.kt` — la musica;
- `.../ui/wrapped/WrappedHome.kt` — il chip, la card e lo stato per la home;
- test: `app/src/test/java/dev/lelonio/square/data/wrapped/WrappedFeedTest.kt`, `WrappedSeasonTest.kt`,
  `WrappedHubTest.kt` (risposte inventate, nessun dato personale);
- `LICENSES/Square-Wrapped.md`, `docs/piano-4.0/wrapped/RICHIESTE-FY.md`.

Toccati:
- `ui/home/HomeScreen.kt` — il chip, la pagina del Wrapped, l'apertura delle storie, l'oblio all'uscita
  dall'account (è la home: nessuno dei lavori in parallelo la tocca);
- `res/values*/strings.xml` — 14 frasi in inglese, italiano, tedesco, spagnolo, francese, hindi,
  portoghese e turco (più `wrapped_chip`, «Wrapped», non tradotto: è il nome di Spotify).

**Non toccati** (lavori in parallelo): `PlaybackService`, `SoloistPlayer`, `SoloistLink`, `RemoteConnect`,
`MainActivity`, `MainViewModel`, `DisplayedPlaybackQueue`, `native/`, le pagine della libreria, playlist,
album, artista e ricerca, l'engine. La navigazione non cambia: le storie sono una finestra sopra l'app,
aperta dalla home.

## Richieste all'engine

FY-10 (visore di storie), FY-11 (sfondo vivo con colori dati), FY-12 (testo più grande di `displayLarge`):
tutte bassa priorità, con ripiego già fatto. Dettagli in `RICHIESTE-FY.md`.

## Corse

| Corsa | Esito | Note |
|---|---|---|
| `fy-wrapped-test1` | **PASS** | 4 min dopo 10,5 min di coda, picco 4,1 GB. `:app:testDebugUnitTest --tests "dev.lelonio.square.data.wrapped.*"`, core solo arm64: l'app compila, 21 test nuovi verdi (`WrappedFeedTest` 12, `WrappedHubTest` 4, `WrappedSeasonTest` 5). |
| `fy-wrapped-apk` | FAIL **solo per un rosso già noto** | 6 min 52 s dopo 21,6 min di coda, picco 5,6 GB. `--continue`, `:app:assembleDebug` arm64 e i test vicini alla home: APK di prova costruito (`app/build/outputs/apk/debug/app-debug.apk` nel worktree, `dev.pampa.fluidify.e4`, senza Soloist); 50 test, 49 verdi (Wrapped 21, `I10HomePresentationTest` 4, `AirPodsHomeEntryTest` 11, `TransientPhaseSemanticsTest` 4, `TransientSettingsEntryTest` 4, `I10DiscoveryAccessUiTest` 5 su 6). Il rosso è `I10DiscoveryAccessUiTest.forYouContainsTheSameGatewayMixAndItsRealDestinationWithoutWebApi`, uno dei 36 già noti (`INTEGRAZIONE-1.md`): `Artwork.kt:158` vuole una `SquareApplication`, stesso errore di prima. |

Anche `engine-doctor` (`engine/tools/engine-doctor.ps1 -AppRoot .`): tutto a posto, engine senza modifiche.

## Da provare sul telefono

Serve un account Spotify che **ha** il Wrapped 2026 (quello di Alessio va bene) e la copia di prova `.e4`
(mai sopra Fluidify vero). Il Wrapped c'è dal 3–4 dicembre: si può provare adesso.

**Galaxy S25 (~25 min)**

1. Apri Fluidify con musica in riproduzione (una playlist lunga, a metà di una canzone). Nella home deve
   comparire il chip «Wrapped» con la stella, subito dopo «Tutto» (può servire qualche secondo
   all'avvio). (2 min)
2. Tocca il chip: card con lo sfondo che si muove, «Il tuo Wrapped 2026», «Andiamo!»; sotto «Solo per te»
   con la playlist dei brani preferiti, e la pagina «Il 2026 in musica» se Spotify la manda. Apri la
   playlist: devono esserci i brani. (3 min)
3. «Andiamo!»: le storie salgono dal basso, la canzone di prima **si ferma** e parte la musica della
   storia. Guarda 3–4 storie da sole: le barre si riempiono, le parole entrano, i minuti contano. (3 min)
4. Tocca a destra e a sinistra, tieni il dito giù (la storia si ferma, la musica no), «pausa» (si ferma
   tutto), «musica no». (3 min)
5. Chiudi (X): la canzone di prima **riparte dal punto in cui era**, con la **stessa coda** (apri la coda
   e controlla). Riapri le storie e chiudile trascinando giù, poi col tasto indietro. (3 min)
6. In una storia con la canzone in basso, toccala: le storie si chiudono e parte **quella** canzone, senza
   che la vecchia riparta per un attimo. (2 min)
7. Ricevi una chiamata (o una sveglia) durante le storie: la musica si ferma e riparte dopo. (2 min)
8. Tema chiaro, scuro e nero assoluto: chip, card e storie leggibili. (3 min)
9. Accessibilità: «Rimuovi animazioni» acceso (niente movimento, storie leggibili); TalkBack acceso
   (le storie non vanno avanti da sole, si leggono intere, azioni e tasti avanti/indietro). (4 min)

**Galaxy Tab S9 (~10 min)**

1. In verticale e in orizzontale: chip, card larga quanto la pagina, file. (3 min)
2. Storie in orizzontale: le parole stanno in una colonna centrale, lo sfondo copre tutto, il pannello
   del brano in riproduzione è coperto dalle storie. Ruota il tablet a metà di una storia: resta sulla
   stessa storia. (4 min)
3. Chiudi: la musica di prima riparte. (3 min)

**Fuori stagione** non si prova sul telefono (bisognerebbe cambiare la data): lo coprono i test.

## Domande per Alessio

1. **Sfondi originali di Spotify.** Le storie usano lo sfondo che si muove dell'engine nei colori di
   ogni storia. Vuoi anche le animazioni originali di Spotify (servirebbe la libreria Rive, MIT, nativa,
   in ogni APK, e i file scaricati da Spotify a ogni apertura)? Consiglio: no.
2. **Condividere una storia** (un'immagine 9:16 per WhatsApp o Instagram, l'engine la sa fare): la
   vuoi? Non c'è in Square.
3. **La canzone in basso**: toccandola parte la canzone e sostituisce la coda, come altrove nell'app.
   Preferisci che la **aggiunga in coda** senza fermare quello che stavi ascoltando?

## Cosa resta

- Le prove sul telefono (sopra).
- Con Soloist (S4–S5, non ancora unito): verificare che anche il player di Soloist si metta in pausa e
  riparta col focus audio temporaneo, come librespot. Se no, è una correzione nel ramo di Soloist.
