# Il Wrapped dell'anno in Fluidify

Ramo `t3/fluidify-wrapped` (parte da `c8cb221d` di `t3/fluidify-4`; il 4/12 unito con `t3/fluidify-4`
`a90b18b1`, conflitti solo nelle frasi). Scelta di Alessio in `PIANO.md`: «Wrapped: sì, completo», con
animazioni e musica. Voce H1 di `square/NOVITA-SQUARE.md`.

## Cosa vede chi usa Fluidify

1. **Nella home**, accanto a «Tutto», compare il chip **«Wrapped»** con una piccola stella. Solo quando
   Spotify ha il Wrapped per quell'account e solo nella stagione (vedi sotto). Fuori stagione, o se
   Spotify non lo offre, il chip non c'è e non compare nessun errore.
2. Toccando il chip si apre **la pagina del Wrapped** (l'«hub»):
   - in alto una card con lo sfondo che si muove piano, «Il tuo Wrapped 2026», «Rivivi il tuo anno su
     Spotify.» e il tasto **«Andiamo!»**;
   - sotto, **«Solo per te»**: le playlist del Wrapped dell'account, col loro nome vero o, se non si
     conosce, «Playlist del tuo Wrapped 2026»;
   - poi le file della pagina di Spotify per l'anno («Il 2026 in musica»), se Spotify la manda.
3. **«Andiamo!»** apre **le storie** a tutto schermo, sopra la barra e il mini player:
   - le barre in alto si riempiono, una storia ogni 7 secondi (di più se in Android è impostato un
     «Tempo per agire» più lungo);
   - tocco a destra = avanti, a sinistra = indietro (rovesciato per l'arabo e l'ebraico); dito tenuto
     giù = ferma la storia;
   - tasti in alto (48 dp): **pausa/riprendi**, **musica sì/no** (solo se la storia ha musica), **chiudi**;
   - trascinando giù, o col tasto indietro del telefono, le storie si chiudono; si chiudono da sole anche
     quando l'app esce di vista (schermo spento, un'altra app);
   - ogni storia ha i suoi colori (quelli di Spotify), le parole entrano una dopo l'altra, i minuti
     contano da zero, le copertine e la canzone della storia in basso;
   - toccando la **canzone in basso** le storie si chiudono e la canzone parte nel player di Fluidify.

## Da dove vengono i dati

Tutto dalla sessione di librespot già aperta, come fa Square; **nessuna** app Spotify dello sviluppatore
né Web API. Il token della sessione va **solo** a spclient.

| Cosa | Da dove | Come |
|---|---|---|
| Le storie | `POST https://spclient.wg.spotify.com/watch-feed-view/v1/feed`, risposta **binaria** (protobuf) | Il token è quello della sessione (`NativeBridge.accessToken()`), la lingua è quella dell'app. La richiesta è quella dell'app di Spotify: il feed `wrapped`, la storia `intro-1`, la pagina vuota (senza, Spotify risponde 400). |
| L'anno | Dentro la stessa risposta | «wrapped-2026» negli indirizzi delle immagini e delle animazioni, «Wrapped 2026» nelle parole: vince l'anno nominato più spesso. Se la risposta è dell'anno prima, **non** si mostra. Se non nomina un anno, si accetta solo da dicembre (a fine novembre potrebbe essere ancora quello vecchio). |
| Le playlist del Wrapped | Dentro la stessa risposta | Gli indirizzi `spotify:playlist:…` che la risposta nomina. Il nome: quello della risposta (campo 1 accanto all'indirizzo, come per le canzoni), poi quello che l'app conosce già (libreria, home, pagina dell'anno), poi uno neutro («Playlist del tuo Wrapped 2026», «Wrapped 2026 · playlist 2»). Mai un nome indovinato. |
| La pagina dell'anno | Il gateway di Spotify, `browsePage` con `spotify:page:0JQ5DAqbMKFC7do0jUgBzi` | La stessa strada delle «Nuove uscite» di Fluidify. Solo playlist e album. |
| La musica delle storie | L'indirizzo `https://…` che ogni storia indica (l'anteprima di 30 secondi della canzone) | Scaricata in memoria, mai su disco, con un solo client di rete e una volta sola (anche se la storia dopo la sta già scaricando). |

**Come si legge la risposta.** Lo schema del protobuf non è pubblico. Il codice di Square (ripreso quasi
uguale) riconosce i pezzi dalla forma: una riga di testo è un messaggio con il testo nel campo 1 e lo stile
nel campo 9 (colore nel 2, peso del carattere nel 5); una frase con «$1» si riempie con le righe che la
seguono («$1» non tocca «$10»); le classifiche sono «1», nome, artista; i giochi dell'app di Spotify (il
quiz dell'età, le carte da strappare, la cassa di album) e i «riprova» si saltano dove stanno. Se Spotify
cambia la forma, le storie che non si capiscono semplicemente non compaiono. La lettura ha limiti
(profondità 32, risposta fino a 4 MB) e gira fuori dal thread principale; byte troncati, casuali o annidati
migliaia di volte non la fanno cadere (provato).

**Privacy.** La risposta resta solo in memoria, legata all'account che l'ha chiesta:
- all'uscita dall'account (`MainViewModel.logOut()`, insieme agli altri svuotamenti per account) si
  dimentica, anche una risposta ancora in viaggio;
- con un altro account si ricomincia da capo, e la home mostra le storie solo se l'account della sessione
  è lo stesso che le ha chieste.

Nel registro di Android finisce solo il codice HTTP («no Wrapped: HTTP 404»), mai il contenuto. Con la
modalità offline manuale non parte nessuna richiesta (né per le storie, né per la musica). Nessun dato va
all'engine, alla diagnostica o ai report.

## La stagione e i nuovi tentativi

Spotify apre il Wrapped a inizio dicembre (29 novembre 2023, 4 dicembre 2024, 3 dicembre 2025) e lo
lascia durante gennaio. Fluidify:

- **chiede** solo **dal 15 novembre al 31 dicembre** (il Wrapped dell'anno) e **in gennaio** (quello
  dell'anno prima); dal 1° febbraio al 14 novembre non chiede niente e il chip non c'è;
- se Spotify risponde «niente» (prima del lancio, account senza Wrapped, feed chiuso) il chip non c'è, e
  Fluidify **richiede** il giorno dopo o dopo 6 ore, anche con l'app sempre aperta: il giorno del lancio il
  chip compare da solo;
- se la rete o il server falliscono, riprova dopo 1, 5, 15 e poi ogni 60 minuti;
- se cambia la lingua dell'app, rilegge le storie nella lingua nuova;
- la data è quella dell'engine (`rememberCurrentDate`): una home lasciata aperta la notte del 31 gennaio
  perde il chip da sola a mezzanotte.

Le regole sono in `data/wrapped/WrappedSeason.kt` e `data/wrapped/WrappedLoader.kt`, provate in
`WrappedSeasonTest` e `WrappedLoaderTest`.

## La musica senza rompere la coda

Le **anteprime con il focus audio temporaneo**, come Square, ma col focus tenuto **solo mentre la musica
suona davvero**:

- ogni storia indica l'anteprima della sua canzone; Fluidify la suona con un piccolo player a parte
  (`ui/wrapped/WrappedAudio.kt`), a metà volume, in loop, con una dissolvenza al cambio di storia;
- quando l'anteprima è pronta, chiede ad Android il **focus audio temporaneo**: il player di Fluidify
  (librespot o Soloist, stesso `AudioFocusController`) si mette in pausa **al suo secondo**, come per una
  telefonata, e **non tocca la coda**;
- appena le storie sono **in silenzio** il focus torna indietro e la canzone di prima **riparte da
  dov'era**: con «pausa», con «musica no», in una storia senza musica, mentre l'anteprima della storia
  successiva non è ancora arrivata, con un errore dell'anteprima, e quando le storie si chiudono (anche da
  sole, uscendo dall'app). Resta solo durante la dissolvenza di un terzo di secondo;
- tenendo il dito giù si ferma solo la storia, la musica continua;
- una telefonata ferma le anteprime e le fa ripartire dopo; un'anteprima pronta durante una chiamata
  aspetta la fine della chiamata (focus «ritardato» di Android);
- se l'utente preme play (notifica, cuffie, orologio) mentre le storie suonano, il player di Fluidify si
  **riprende il focus** e suona: le anteprime si fermano per il resto dell'apertura;
- **la canzone in basso** è l'unico punto che usa la coda: è un tocco esplicito («Ascolta …»), come
  toccare una canzone in qualunque altra pagina. Le storie si chiudono, la musica si ferma subito e il
  focus resta finché il player di Fluidify non se lo riprende per la canzone nuova (al più 4 secondi, se
  la canzone va su un altro dispositivo o non parte): così la canzone di prima non riparte per un attimo.
  Se Alessio preferisce «aggiungi in coda», si cambia una riga (`WRAPPED_SONG_ADDS_TO_QUEUE` in
  `WrappedStories.kt`): la canzone va in coda e le storie continuano.
- **Connect**: se la musica di Fluidify suona su un altro dispositivo (il PC, un altoparlante), le
  anteprime suonano sul telefono e il dispositivo remoto continua; è voluto.

**Il ritocco nel player** (`core/.../AudioFocusController.kt`, `requestFocus()`, una quindicina di
righe, e una riga in `core/.../LibrespotPlayer.kt`): se il focus è del player ma «sospeso» (lo tiene per un
po' un altro suono: una chiamata, le storie), **un play chiesto dall'utente** lo richiede davvero ad
Android invece di credere di averlo già. Prima il play passava, il player restava sospeso e il motore
veniva rimesso in pausa subito: un play dalla notifica, dalle cuffie o dall'orologio non faceva niente.
Se Android dice di sì, il biglietto di ripresa si cancella (una pausa dell'utente subito dopo non viene
annullata quando il focus torna); durante una chiamata Android dice di no, come prima. **Non** vale per il
«sto suonando» del motore di librespot (`requestFocus(takeBack = false)`): un'eco in ritardo di un play
vecchio non deve riprendersi il focus da una chiamata (lo controlla
`I04PlaybackIntentRegressionTest.latePlayingWhileFocusIsLost…`, che la prima versione del ritocco aveva
fatto diventare rosso). Vale per i play di librespot, delle AirPods e di Soloist (che chiede il focus
quando parte: prima, con le storie o una chiamata, suonava lo stesso sopra; ora durante una chiamata si
ferma e con le storie si riprende il focus). Provato in `AudioFocusTakeBackTest`, con le prove vecchie del
focus (I04, C15, AirPods, RootFocusedExoPause) e quelle di Soloist.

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

- **Pausa** con un tasto sempre in vista, e **musica sì/no**; tasti da 48 dp.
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
della musica. Scritto per Fluidify: la stagione e i nuovi tentativi, la cache per account, l'anno dalla
risposta, la musica attraverso la politica di rete e il focus solo mentre suona, l'accessibilità, la
grafica con l'engine.

## Revisione indipendente (4/12): punto per punto

| # | Problema | Esito | Dove |
|---|---|---|---|
| 1 | Le storie tenevano il focus anche in silenzio (pausa, muto, sottofondo, storia senza musica, errore): un play dalla notifica, dalle cuffie o dall'orologio non ripartiva | **Corretto** da due lati. Il focus si tiene solo mentre l'anteprima suona (regola pura `WrappedFocusPolicy`, 8 prove), si chiede quando è pronta, si restituisce con pausa, muto, storia senza musica, attesa dell'anteprima, errore e chiusura; durante una chiamata è «ritardato». Le storie **si chiudono** a `ON_STOP` (schermo spento, altra app). E `AudioFocusController.requestFocus()` richiede il focus quando è sospeso e il play è dell'utente (vedi sopra), così un play esplicito vince anche mentre l'anteprima suona | `WrappedAudio.kt`, `WrappedFocusPolicy.kt`, `WrappedStories.kt`, `core/.../AudioFocusController.kt`, `core/.../LibrespotPlayer.kt` (1 riga) |
| 2 | Il Wrapped restava in memoria dopo l'uscita dall'account | **Corretto**: `SpotifyWrapped.forget()` in `MainViewModel.logOut()` accanto agli altri svuotamenti (tolto dalla UI); l'account sta dentro `Ready` e la home mostra le storie solo se coincide con quello della sessione (`NativeBridge.username()`); una risposta in viaggio durante l'uscita si scarta | `MainViewModel.kt` (2 righe), `WrappedLoader.kt`, `WrappedHome.kt` |
| 3 | «Nessun Wrapped» restava ricordato per tutta la vita del processo | **Corretto**: `Absent` ha giorno e ora, si richiede il giorno dopo o dopo 6 ore (la pagina riprova da sola mentre è aperta, `today` è nelle chiavi); `Failed` con attese crescenti 1-5-15-60 min. L'anno viene dalla risposta: le storie dell'anno prima non escono col titolo di quest'anno | `WrappedLoader.kt`, `WrappedFeed.year`, `WrappedHome.kt` |
| 4 | Il parsing girava sul thread principale | **Corretto**: storie, anno e playlist si leggono in `Dispatchers.Default` | `WrappedLoader.kt` |
| D1 | Passaggio di 800 ms fissi dopo il tocco sulla canzone; `requestFocus()` che non azzera `pausedByFocusLoss` | **Corretto**: il focus resta finché il player di Fluidify non se lo riprende (al più 4 s); `requestFocus()` azzera il biglietto quando richiede davvero il focus | `WrappedAudio.handOver`, `AudioFocusController.kt` |
| D2 | Nomi delle playlist indovinati | **Corretto**: nome della risposta, poi quello conosciuto, poi uno neutro | `WrappedFeed.playlists`, `WrappedHub.ownPlaylists` |
| D3 | Connect: anteprima sul telefono, il remoto continua | **Scritto** qui (voluto) | — |
| D4 | La canzone che sostituisce la coda | **Lasciato** com'è, domanda per Alessio; il cambio è una riga (`WRAPPED_SONG_ADDS_TO_QUEUE`, già collegato a «aggiungi in coda» con la frase nelle 8 lingue) | `WrappedStories.kt`, `HomeScreen.kt`, `SquareApp.kt` (1 riga: `onEnqueue`) |
| R1 | `RoundButton` a 48 dp | **Corretto** | `WrappedStories.kt` |
| R2 | Un OkHttpClient condiviso | **Corretto**: `SpotifyWrapped.http` per feed e musica | `SpotifyWrapped.kt`, `WrappedAudio.kt` |
| R3 | `prefetch` con doppi scaricamenti; `kept` dopo `stopNow()` | **Corretto**: scaricamenti in corso condivisi; quelli che arrivano dopo `stopNow()` si scartano | `WrappedAudio.kt` |
| R4 | Focus negato in `onPrepared` (durante una chiamata) | **Corretto**: focus ritardato, l'anteprima parte a fine chiamata; se Android dice no, si richiede al prossimo cambio | `WrappedAudio.kt` |
| R5 | `$1` che toccava `$10` | **Corretto** (ogni segnaposto per numero intero) | `WrappedFeed.kt` |
| R6 | Rileggere le storie al cambio di lingua | **Corretto** (la lingua è in `Ready` e nelle chiavi) | `WrappedLoader.kt`, `WrappedHome.kt` |
| R7 | `filterName="WRAPPED"` che si riselezionava da solo | **Corretto**: quando il Wrapped sparisce il filtro torna su «Tutto» | `HomeScreen.kt` |
| R8 | Conflitti con `t3/fluidify-4` | **Risolto**: unito `a90b18b1` (merge `7c8435dc`), conflitti solo negli 8 `strings.xml`, tenute tutte e due le aggiunte; compilato con Soloist | — |
| R9 | Test mancanti | **Aggiunti**: `WrappedLoaderTest` (11: account, `forget` anche in viaggio, `Absent`/`Failed` con nuovo tentativo, offline, anno, lingua), `WrappedFocusPolicyTest` (8), `AudioFocusTakeBackTest` (4), e nel parser byte troncati, 2.000 risposte casuali, 5.000 livelli di annidamento, `$10`, anno, nomi delle playlist | `app/src/test/...` |

## File

Nuovi:
- `app/src/main/java/dev/lelonio/square/data/wrapped/WrappedFeed.kt` — richiesta e lettura (puro Kotlin);
- `.../data/wrapped/WrappedSeason.kt` — la stagione;
- `.../data/wrapped/WrappedLoader.kt` — quando chiedere, per chi, cosa tenere (puro, provato);
- `.../data/wrapped/WrappedHub.kt` — la pagina dell'anno e le playlist dell'account;
- `.../data/wrapped/SpotifyWrapped.kt` — la rete e la sessione dietro al caricatore;
- `.../ui/wrapped/WrappedStories.kt` — le storie;
- `.../ui/wrapped/WrappedAudio.kt`, `WrappedFocusPolicy.kt` — la musica e la regola del focus;
- `.../ui/wrapped/WrappedHome.kt` — il chip, la card e lo stato per la home;
- test: `app/src/test/java/dev/lelonio/square/data/wrapped/` (`WrappedFeedTest`, `WrappedSeasonTest`,
  `WrappedHubTest`, `WrappedLoaderTest`, `WrappedProto`), `.../ui/wrapped/WrappedFocusPolicyTest.kt`,
  `.../playback/AudioFocusTakeBackTest.kt` (risposte inventate, nessun dato personale);
- `LICENSES/Square-Wrapped.md`, `docs/piano-4.0/wrapped/RICHIESTE-FY.md`.

Toccati:
- `ui/home/HomeScreen.kt` — il chip, la pagina del Wrapped, l'apertura delle storie, `onEnqueue`;
- `res/values*/strings.xml` — 15 frasi in inglese, italiano, tedesco, spagnolo, francese, hindi,
  portoghese e turco (più `wrapped_chip`, «Wrapped», non tradotto: è il nome di Spotify);
- **minimi, fuori dal Wrapped** (chiesti dalla revisione): `ui/MainViewModel.kt` (`logOut()`: 2 righe),
  `ui/SquareApp.kt` (1 riga: `onEnqueue` alla home), `core/.../playback/AudioFocusController.kt`
  (`requestFocus()`), `core/.../playback/LibrespotPlayer.kt` (1 riga: `takeBack = false` sull'evento
  «playing» del motore).

Non toccati: `PlaybackService`, `SoloistPlayer`, `SoloistLink`, `RemoteConnect`, `MainActivity`,
`DisplayedPlaybackQueue`, `native/`, le pagine della libreria, l'engine. La navigazione non
cambia: le storie sono una finestra sopra l'app, aperta dalla home.

## Richieste all'engine

FY-10 (visore di storie), FY-11 (sfondo vivo con colori dati), FY-12 (testo più grande di `displayLarge`):
tutte bassa priorità, con ripiego già fatto. Dettagli in `RICHIESTE-FY.md`.

## Corse

| Corsa | Esito | Note |
|---|---|---|
| `fy-wrapped-test1` | **PASS** | 4 min dopo 10,5 min di coda, picco 4,1 GB. `:app:testDebugUnitTest --tests "dev.lelonio.square.data.wrapped.*"`, core solo arm64: l'app compila, 21 test nuovi verdi. |
| `fy-wrapped-apk` | FAIL **solo per un rosso già noto** | 6 min 52 s dopo 21,6 min di coda. `:app:assembleDebug` arm64 e i test vicini alla home: 50 test, 49 verdi. Il rosso è `I10DiscoveryAccessUiTest.forYouContains…`, uno dei 36 già noti (`Artwork.kt:158` vuole una `SquareApplication`). |
| `fy-wrapped-rev1` | FAIL, **rosso mio, corretto** | 4 min 32 s, senza coda. Dopo la revisione e l'unione: `--continue -Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a`, `:app:assembleDebug`, tutti i test di `:core`, e nell'app i test del Wrapped, del focus e della home. Tutto compilato con Soloist, APK costruito; `:core` 62/62; app 114/115. Il rosso: `I04PlaybackIntentRegressionTest.latePlayingWhileFocusIsLostCannotReauthorizeTheFadeLoad`, causato dalla prima versione del ritocco in `requestFocus()` (valeva anche per l'eco del motore). Corretto con `takeBack = false` sull'evento «playing». |
| `fy-wrapped-rev2` | **PASS** | 94 s, senza coda, picco 2,7 GB. Come `rev1`, più `:soloist:testDebugUnitTest` e `AirPodsFocusAndPinnedSinkTest` (il filtro di `rev1` aveva il pacchetto sbagliato). APK con Soloist (`-Pfluidify.soloist=true`, arm64) costruito; `:core` 62/62, `:soloist` 100/100, app 120/120: Wrapped 45 (`WrappedFeedTest` 17, `WrappedLoaderTest` 11, `WrappedSeasonTest` 5, `WrappedHubTest` 4, `WrappedFocusPolicyTest` 8), focus 72 (`AudioFocusTakeBackTest` 4, `I04AudioFocusControllerRegressionTest` 7, `I04PlaybackIntentRegressionTest` 25, `C15PausedSkipTest` 9, `RootFocusedExoPauseTest` 2, `AirPodsFocusAndPinnedSinkTest` 5, … ), home 23. |

Anche `engine-doctor` (`engine/tools/engine-doctor.ps1 -AppRoot .`): tutto a posto, engine senza modifiche.

## Da provare sul telefono

Serve un account Spotify che **ha** il Wrapped 2026 (quello di Alessio va bene) e la copia di prova `.e4`
(mai sopra Fluidify vero). Il Wrapped c'è dal 3–4 dicembre: si può provare adesso.

**Galaxy S25 (~35 min)**

1. Apri Fluidify con musica in riproduzione (una playlist lunga, a metà di una canzone). Nella home deve
   comparire il chip «Wrapped» con la stella, subito dopo «Tutto» (può servire qualche secondo
   all'avvio). (2 min)
2. Tocca il chip: card con lo sfondo che si muove, «Il tuo Wrapped 2026», «Andiamo!»; sotto «Solo per te»
   con le playlist del Wrapped (annota i nomi: veri o «Playlist del tuo Wrapped 2026»), e la pagina
   «Il 2026 in musica» se Spotify la manda. Apri una playlist: devono esserci i brani. (3 min)
3. «Andiamo!»: le storie salgono dal basso, la canzone di prima **si ferma** quando parte la musica della
   storia. Guarda 3–4 storie da sole: le barre si riempiono, le parole entrano, i minuti contano. (3 min)
4. Tocca a destra e a sinistra, tieni il dito giù (la storia si ferma, la musica no). (2 min)
5. **«Pausa»**: si ferma tutto e **la canzone di prima riparte**; «riprendi»: si ferma di nuovo e torna
   l'anteprima. Lo stesso con **«musica no» / «musica sì»**. Arriva a una storia **senza musica**: la
   canzone di prima riparte. (4 min)
6. Con le storie che suonano, premi **play dalla notifica**, poi da **cuffie** e dall'**orologio**: la
   canzone di Fluidify riparte subito e le anteprime tacciono. (4 min)
7. Chiudi (X): la canzone di prima **riparte dal punto in cui era**, con la **stessa coda** (apri la coda
   e controlla). Riapri le storie e chiudile trascinando giù, poi col tasto indietro. (3 min)
8. Con le storie aperte **spegni lo schermo** o vai su un'altra app: le storie si chiudono e la canzone
   di prima riparte. (2 min)
9. In una storia con la canzone in basso, toccala: le storie si chiudono e parte **quella** canzone, senza
   che la vecchia riparta per un attimo. Poi metti in pausa subito: deve restare in pausa. (2 min)
10. Ricevi una chiamata (o una sveglia) durante le storie: la musica si ferma e riparte dopo. (2 min)
11. Esci dall'account dalle Impostazioni ed entra con un **altro account** (se c'è): il chip e le storie
    del primo non devono comparire. (3 min)
12. Tema chiaro, scuro e nero assoluto: chip, card e storie leggibili. Cambia lingua dell'app: le storie
    si rileggono nella lingua nuova. (3 min)
13. Accessibilità: «Rimuovi animazioni» acceso (niente movimento, storie leggibili); TalkBack acceso
    (le storie non vanno avanti da sole, si leggono intere, azioni e tasti avanti/indietro). (4 min)
14. Con **Soloist** acceso (Laboratorio): ripeti i passi 3, 5 e 7. (3 min, se Soloist è disponibile)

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
   Preferisci che la **aggiunga in coda** senza fermare quello che stavi ascoltando? (È già pronto: si
   cambia una riga.)

## Cosa resta

- Le prove sul telefono (sopra).
