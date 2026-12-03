# Novità di Square che Fluidify non ha (Square 2.0.0 → 2.12.0)

Ricerca del 3 dicembre 2026. Ho letto le note di rilascio, la storia di Square (359 commit) e il codice di Fluidify. **Non ho compilato né provato niente sul telefono**: quello che va provato è segnato.

## 1. Riassunto per Alessio

- Square è andato molto avanti: DJ di Spotify, podcast, equalizzatore, transizioni "Mix", coda rifatta, tante fonti di testi, Wrapped, Soloist.
- **La cosa più urgente non è una novità.** Dal 9 marzo 2026 Spotify ha tolto vari "indirizzi" alle app personali come quella che Fluidify ti fa creare. Fluidify ne usa ancora diversi: pagina artista, "segui", "salva album", ricerca in auto rischiano di non funzionare. Da provare: apri la pagina di un artista.
- Ho trovato anche difetti sicuri, piccoli da correggere: una playlist "privata" nasce pubblica, un aggiornamento può lasciarti fuori dall'accesso, il login nel browser può bloccarsi.
- Le correzioni quasi non toccano la grafica: si possono fare subito, senza aspettare l'engine 4.0.
- Tra le novità, consiglio per prime: brani già ascoltati disponibili offline, "vai all'album/artista", più fonti di testi, ritardo dei testi per le cuffie, radio dopo un brano cercato.
- DJ, Jam e transizioni Mix conviene deciderli insieme a Soloist.
- Non serve portare: YouTube Music (Fluidify l'ha tolto), il vetro e i menu nuovi di Square (Fluidify usa Fluid Engine).
- Niente si può copiare così com'è: il codice di Fluidify è ormai molto diverso. Ogni cosa va rifatta seguendo l'idea di Square.

### Come leggere le tabelle

- **Lavoro**: P = piccolo (ore), M = medio (uno o pochi giorni di agenti), G = grande (un lavoro a sé).
- **Scontro**: quanto urta col codice di Fluidify (basso / medio / alto).
- **Grafica**: "sì" se tocca la parte che sta passando all'engine 4.0.
- **[Soloist]**: serve a Soloist o ne dipende.
- **Consiglio**: Portare / Adattata (si rifà a modo di Fluidify) / Non serve / Scegli tu.

---

## 2. Correzioni di difetti da prendere (le più utili)

"Sicura" = il difetto si vede nel codice di Fluidify. "Da provare" = il codice usa la cosa rotta, ma l'effetto va visto sul telefono. "Possibile" = non verificato fino in fondo.

### 2.1 Spotify ha tolto indirizzi che Fluidify usa ancora

Fonte: [guida di migrazione di Spotify, febbraio 2026](https://developer.spotify.com/documentation/web-api/tutorials/february-2026-migration-guide): dal 9 marzo 2026 vale anche per le app già esistenti in "modalità sviluppo".

Square ha risolto passando prima dalle stesse strade del sito di Spotify e del motore, e usando l'API vecchia solo come riserva (2.10.1–2.11.3: `314ec10a`, `f915b407`, `e7effb36`, `53e50d63`). Fluidify ha già la base per farlo (`Gateway.kt`, e le scritture di brani e mi piace in `native/src/playlists.rs` e `collection.rs`).

| # | Cosa si rompe per te | Dove in Fluidify | Square | Certezza | Lavoro · scontro |
|---|---|---|---|---|---|
| C1 | **Pagina artista** tutta in errore: la prima richiesta è "brani top", tolta senza sostituto. Anche suonare un artista. | `MainViewModel.kt:3649`, `SpotifyBackend.kt:175` | `f915b407`, `53e50d63` | Da provare | M · medio |
| C2 | **Segui artista** e **aggiungi amico** (e la spunta "segui già") | `MainViewModel.kt:1305`, `3678`, `3763` | `e7effb36` | Da provare | P · medio |
| C3 | **Salva album / playlist** nella libreria (il +) e la sua spunta | `MainViewModel.kt:2213`–`2250` | `314ec10a`, `0d52875e` | Da provare | P–M · medio |
| C4 | **Crea playlist** usa l'indirizzo vecchio | `SpotifyApi.kt:254` | `53e50d63` | Da provare | P–M · medio |
| C5 | **Ricerca di Android Auto** chiede 30 risultati, il massimo ora è 10. Anche la fila "This Is" dell'artista (20) e la ricerca di riserva (20). | `MediaBrowseTree.kt:686` e `934`, `MainViewModel.kt:3719`, `SpotifyBackend.kt:118` | `53e50d63` | Da provare | P · basso |
| C6 | Fila **nuove uscite** della home: indirizzo tolto | `MainViewModel.kt:273` | `53e50d63` | Da provare | P · basso |
| C7 | **Numero di follower** dell'artista: Spotify non lo manda più | `MainViewModel.kt:3698` | `f915b407` | Da provare | P · basso |
| C8 | Il **ponte con Aria** (leggere e riempire playlist) usa `/tracks`, ora `/items` | `FluidifyToolHost.kt:265`, `301`, `307` | `SpotifyApi.kt` di Square | Da provare | P · basso |

Nota su C2–C4: per scrivere, Fluidify prova prima con la credenziale del motore, non con la tua app. Il suo stesso codice però nota che lì Spotify risponde spesso "troppe richieste". Per questo vanno provate.

### 2.2 Difetti sicuri o probabili

| # | Il difetto | Dove in Fluidify | Square (versione · commit) | Certezza | Lavoro |
|---|---|---|---|---|---|
| C9 | **Una playlist nuova "privata" nasce pubblica**: il "no, non pubblica" non viene mai spedito e Spotify la crea pubblica. | `SpotifyApi.kt:374` | 2.4.4 · `d4feef0e` | Sicura | P |
| C10 | **Dopo un aggiornamento puoi restare senza accesso** ("sei offline" per sempre): il file del login viene svuotato prima di riscriverlo. Vale anche per l'orologio. | `librespot-core/src/cache.rs:337` | 2.6.1 · `91a446eb` | Sicura | P |
| C11 | Una risposta strana di Spotify **butta giù tutta la connessione**. | `librespot-core/src/audio_key.rs:81` | 2.2.9 · `999ba7b7` | Sicura | P |
| C12 | **Il login resta fermo sulla pagina 127.0.0.1**: si ascolta solo la prima connessione del browser, che può essere vuota. | `OAuthLoopbackReceiver.kt:74` | 2.4.1 · `1ba78d02` | Sicura | P |
| C13 | Su certi telefoni il login fallisce perché Android **congela l'app** mentre sei nel browser. | manca il servizio che tiene viva l'app | 2.4.7 · `0960eb44` | Possibile | P |
| C14 | **La libreria può chiudersi** se Spotify elenca due volte la stessa playlist, album o artista. | `LibraryScreen.kt:542`, `623` | 2.2.4 · `2993ad55` | Sicura (capita di rado) | P |
| C15 | **Scorrere i brani in pausa consuma le "chiavi"** che Spotify conta per account: poi i brani non partono. | `LibrespotPlayer.kt:1042` | 2.2.10 · `24c12e9a` | Sicura | P |
| C16 | Le chiavi già avute **non vengono ricordate**: tornare a un brano ne chiede un'altra. | `audio_key.rs` | 2.2.8 · `4f579578` | Sicura | P |
| C17 | Se la connessione cade mentre carica, **il brano suona "chiuso"**: silenzio e salto. | `librespot-playback/src/player.rs:1512` | 2.6.2 · `15f53cb6` | Sicura | P |
| C18 | Quando Spotify rifiuta i brani **l'app non te lo dice**. | motore e player | 2.2.9 · `e71a746c`, `a9d42238` | Sicura | P–M |
| C19 | **"Ripeti uno" resta acceso** quando scegli un altro brano. | nessun reset | 2.10.4 · `798eff96` | Sicura | P |
| C20 | **"Precedente" è spento sul primo brano** invece di ricominciarlo. | `PlayerState.kt:200` | 2.10.2 · `f915b407` | Sicura | P |
| C21 | La notifica dei download **conta tutto quello che hai** ("500 di 530") e non solo il lavoro in corso. | `DownloadQueue.kt:502` | 2.2.9 · `81538f0d` | Sicura | P |
| C22 | **Ascoltatori mensili mai mostrati**: Fluidify aspetta un codice dal suo file (vuoto); Square ora lo pubblica nel suo. Aggiornare anche il codice di riserva delle playlist. | `pathfinder-fluidify.json`, `PathfinderKeys.kt` | `f915b407`, `b785e156` | Sicura | P |
| C23 | Dopo una pausa, **Play può aspettare** Spotify prima di suonare (la pausa invece è immediata). Fluidify limita già l'attesa a 1,5 s. | `native/src/engine.rs:2854` | 2.2.3 · `1c2688b3` | Possibile | P |
| C24 | **Android 17**: dopo aver chiuso l'app, il sistema può chiuderla di forza. Square ha aggiornato la libreria audio (Media3 1.5.1 → 1.11.1); Fluidify è ancora alla 1.5.1. | `gradle/libs.versions.toml:5` | 2.2.11 · `0609414d` | Possibile | M |
| C25 | **Tasto delle cuffie ad app chiusa** potrebbe non far ripartire la musica. | manifest senza `MediaButtonReceiver` | 2.4.8 · `ab60ac26` | Possibile | P |
| C26 | Subito dopo "riprendi qui" la coda può essere rifiutata perché il telefono non è ancora "attivo". | `LibrespotPlayer.handleSetMediaItems` | 2.11.4 · `b4a7d7b9` [Soloist] | Possibile | P |

### 2.3 Correzioni di Square che Fluidify non deve prendere (controllate)

- Elenco dei dispositivi che si sposta sotto il dito: già fermo (`DevicePicker.kt`).
- Timer "a fine brano" con dissolvenza: già gestito.
- Download oltre il limite di tempo di Android 15: già gestito (`DownloadService.onTimeout`).
- Download lentissimi per le pause calcolate male: Fluidify usa pause fisse, il difetto non c'è.
- Testi che restano sul brano precedente: già gestito.
- Rete che cade o cambia a metà brano: Fluidify ha una sua soluzione nel motore.
- Tasti volume muti col riverbero (`6b6ef03f`): il codice c'è, ma Fluidify **non ha più il comando del riverbero**, quindi oggi non succede.
- Problemi di vetro, barra, menu e aggiornatore: Fluidify usa l'engine e il Pampa Store.

---

## 3. Novità per area

### 3.1 Riproduzione e Spotify Connect

| # | Cosa fa per te | Square | In Fluidify | Lavoro · scontro | Grafica | Consiglio |
|---|---|---|---|---|---|---|
| R1 | **DJ di Spotify**, con la voce tra i brani nella tua lingua | 2.5.0 `34f02214`; 2.11 `8e847e28` | No: scartato apposta (`SpotifyHome.kt:67`) | G · alto (parte nativa) | Sì (luci del DJ) | **Scegli tu**, insieme a Soloist **[Soloist]** |
| R2 | **Mix**: le playlist suonano con le transizioni di Spotify | 2.7.0 `1fe0d944`; 2.11 `705e9176` | No (solo dissolvenza) | G · alto | Sì | Aspettare: con Soloist le transizioni le fa Soloist **[Soloist]** |
| R3 | **Jam**: ascoltare insieme con codice QR | 2.11.0 `7ae478f6` | No | M · medio (dopo Soloist) | Sì | Solo con Soloist **[Soloist]** |
| R4 | **Smart Shuffle**: mescola e aggiunge brani consigliati, marcati | 2.4.6 `ba665759`; 2.11.3 `6de91320` | No | M · alto (coda propria) | Poco (icone) | **Adattata**: utile; da progettare con Soloist **[Soloist]** |
| R5 | **Coda rifatta**: già ascoltati, sezioni, scorri per togliere con "Annulla", selezione multipla | 2.3.1 `9f8cd475`; 2.4.7 `1669c7f7`, `695290e5` | In parte: trascinamento, tasto togli, durata totale | M · alto | Sì | **Adattata**, con i componenti dell'engine |
| R6 | Dopo un brano scelto dalla ricerca parte **la sua radio**, non gli altri risultati | 2.5.4 `6f43f147` | No (`SquareApp.kt:1478`) | P · basso | No | **Portare** |
| R7 | **Autoplay infinito** a fine coda (spento di serie) | 2.2.4 `fd06eae6` | Nessun comando nell'app (comportamento di Spotify non verificato) | M · medio | Poco | Scegli tu |
| R8 | Salta il **silenzio** in fondo ai brani nella dissolvenza | 2.2.4 `fd06eae6` | No | P–M · medio | No | Non urgente |
| R9 | Interruttore: **non fermarti quando un'altra app fa suono** (le chiamate fermano sempre) | 2.7.0 `bab1f9da` | No | P · basso | No | **Portare** |
| R10 | Interruttore: **continua a suonare se chiudi l'app** | 2.3.0 `951f8bf1` | No: Fluidify si ferma per scelta (`PlaybackService.kt:2294`) | P · basso | No | Scegli tu (spento di serie) |
| R11 | **Timer di spegnimento** impostabile da Spotify su un altro dispositivo | 2.4.2 `9fdc604f` | No | M · medio | No | Non serve per ora |
| R12 | **Tasti volume** del telefono per il dispositivo che suona altrove | 2.11.3 `6de91320` | In parte: coda, comandi e cursore ci sono; i tasti no | P–M · medio | No | **Portare** |
| R13 | Nome "**modello (Fluidify)**" in Connect, per non confonderlo con Spotify | 2.4.2 `cec76126` | No (`PlaybackService.kt:1822`) | P · basso | No | **Portare** |
| R14 | **Livello del volume uniforme** a scelta (spento, basso, normale, forte) | 2.11.3 `6de91320` | In parte: sempre acceso, senza scelta (`engine.rs:870`) | P–M · medio | Poco | Con Soloist **[Soloist]** |
| R15 | **Equalizzatore** a 10 bande, con una curva diversa per ogni cuffia o cassa | 2.6.0 `08efc670` | No (c'è solo quello dentro gli AirPods) | M–G · alto (catena audio) | Sì (pagina) | **Adattata**, da provare con gli AirPods |
| R16 | **Podcast**: episodi, segno di dove eri arrivato, segui, velocità | 2.6.0 `08efc670` | No: scartati apposta (`SpotifyHome.kt:95`) | G · alto | Sì | Scegli tu |
| R17 | Spostare la musica fra **due telefoni** con la stessa app, con coda e posizione | 2.11.4 `04615937` | No | P–M | No | Non serve |
| R18 | Riproduzione di riserva per gli **account che Spotify rifiuta** | 2.4.2 `d54007ea` | No | G | Sì | Non serve se il tuo account suona |

### 3.2 Libreria e pagine

| # | Cosa fa per te | Square | In Fluidify | Lavoro · scontro | Grafica | Consiglio |
|---|---|---|---|---|---|---|
| L1 | **Vai all'album** e **vai all'artista** dal menu del brano; il titolo nel lettore apre l'album | 2.2.10 `25b4f31b`; 2.6.1 `067fe5d5` | No: il menu ha suona, coda, playlist, copia link (`SquareApp.kt:3105`) | P · basso | Poco | **Portare** |
| L2 | **Creare e modificare playlist** con descrizione, pubblica/privata, copertina dalla galleria | 2.4.4 `d4feef0e` | In parte: solo nome e rinomina | M · medio (serve un permesso in più) | Sì (scheda) | **Adattata** (C9 va corretto comunque) |
| L3 | **Brani consigliati** sotto le tue playlist | 2.4.4 `d4feef0e`; 2.11.2 `53b10f07` | No | M · medio | Sì | Scegli tu |
| L4 | **Playlist simili** in fondo a una playlist | 2.2.5 `9d6f7d33` | No | M · medio | Sì | Scegli tu |
| L5 | Aggiungere **un album o una playlist intera** a un'altra | 2.6.0 `08efc670` | No | P · basso | Poco | **Portare** |
| L6 | **File del computer** presenti nelle playlist Spotify, suonati dal telefono | 2.4.4 `5757dd2e`, `456705ea` | No (file locali solo nel loro scaffale) | G · alto | Poco | Scegli tu (utile solo se li usi) **[Soloist: li suona librespot]** |
| L7 | Segno **"E"** sui brani espliciti | 2.2.9 `8a2cb31b` | No (il dato arriva già) | P · basso | Poco | **Portare** |
| L8 | **Data di uscita** nella pagina album e nel menu del brano | 2.10.0 `0975aabb` | No | P · basso | Poco | **Portare** |
| L9 | **Pagina artista completa**: top, singoli ed EP, ultima uscita, biografia, ascoltatori | 2.10.2 `f915b407`; 2.11.2 `658ba2b4` | In parte, e a rischio (vedi C1) | M · medio | Poco | **Portare** insieme a C1 |
| L10 | Ricerca: **altri risultati** scorrendo; scorri per **togliere una ricerca recente** | 2.2.2 `a08d90bb`; 2.2.5 `9d6f7d33` | No | P · basso | Poco | Portare |
| L11 | **Ogni playlist ricorda il suo ordinamento** | 2.4.5 `d188e86a` | In parte: un ordinamento solo, uguale per tutte | P · basso | No | Portare |
| L12 | Copertine delle playlist **nitide e intere** in testa alla pagina | 2.6.1 `5c8fe1d7` | Non verificato | P · basso | Sì | Controllare durante il passaggio all'engine |

### 3.3 Home e scoperta

| # | Cosa fa per te | Square | In Fluidify | Lavoro · scontro | Grafica | Consiglio |
|---|---|---|---|---|---|---|
| H1 | **Wrapped**: la scheda in home e le "storie" dell'anno con la musica | 2.12.0 `e5aff719` | No | G · medio (nuova libreria di animazioni, font) | Sì | Scegli tu: è di stagione e ce l'hai già nell'app Spotify |
| H2 | **Nuove uscite dei tuoi artisti**, più veloci e con l'ultima lista subito | 2.4.5 `d188e86a`; 2.4.7 `436c52a3` | In parte: la fila c'è | P · basso | Poco | Adattata, con C6 |
| H3 | La home di Spotify **resta** anche con un attimo senza rete; l'app si apre subito sull'ultima libreria letta | 2.4.8 `9de59264`; 2.4.9 `ac8dfecb` | No per la libreria: all'avvio mostra il caricamento | P–M · medio | Poco | Portare |
| H4 | Schede **Nuovo** e **Radio**, nuovi filtri della home | 2.2.0–2.2.5 | Fluidify ha la sua home con filtri | M–G | Sì | Non serve |
| H5 | **Il tuo mese in musica** | 2.4.6–2.4.7 `ba665759`, `264732e8` | **Sì**: cronologia e statistiche proprie | — | — | Non serve |
| H6 | Copertine grandi e **animate di Apple Music**, ritratti animati degli artisti, nomi disegnati | 2.2.0 `59282747`; 2.8 `ac4e3585`; 2.11 `24204159` | No (solo Canvas) | G · alto | Sì, molto | Scegli tu, **dopo** l'engine 4.0 (chiama i server di Apple) |

### 3.4 Testi, Canvas e video

| # | Cosa fa per te | Square | In Fluidify | Lavoro · scontro | Grafica | Consiglio |
|---|---|---|---|---|---|---|
| T1 | **Più fonti di testi**: LRCLIB, NetEase, KuGou, Better Lyrics, lyrics.ovh, Spicy (con chiave tua) | 2.2.4 `fd06eae6`; 2.4.9 `77893a9c` | In parte: AMLL, lossless, Spotify. `LrcLib.kt` c'è ma non è usato | P (solo LRCLIB) / M (tutte) · basso | No | **Portare** almeno LRCLIB |
| T2 | Testi **ricordati per brano** e **scelta della fonte** dalla vista testi | 2.4.9 `9b12a056`, `5c640a4e` | No | M · medio | Sì | Adattata |
| T3 | **Ritardo dei testi**, salvato per ogni cuffia Bluetooth | 2.10.0 `0975aabb` | No | P–M · medio (il comando va nella vista testi) | Poco | **Portare** |
| T4 | **Pronuncia** in lettere latine sotto i testi coreani, giapponesi, cinesi, cirillici | 2.10.2 `f915b407` | No | P · basso | Poco | Scegli tu |
| T5 | **Testi per i tuoi file**: `.lrc` accanto al brano o dentro il file, anche parola per parola | 2.10.0 `0975aabb`; 2.11.4 `b7db4f90` | No | M · medio | No | Scegli tu |
| T6 | Testi **a tutto schermo** | 2.4.10 `b4ced457` | In parte: modalità immersiva toccando | — | Sì | Non serve |
| T7 | Parole che si alzano e brillano (stile Spicy Lyrics) | 2.4.3 `db110fdb` | In parte: vista propria parola per parola | M | Sì | Non serve (viene da un progetto con licenza AGPL: meglio non copiarlo) |
| T8 | Testi nel **verso giusto** con telefono in lingua da destra a sinistra | 2.6.1 `b4d09170` | No | P | Poco | Non urgente |
| T9 | **Canvas a tutto lettore**, sfocato sotto i pulsanti | 2.12.0 `16883976`, `a973ab61` | Fluidify ha il suo modo | M · alto | Sì | Non serve |
| T10 | Dopo un **video musicale** la musica continua e la barra è giusta | 2.6.2 `b3746f31` | Fluidify ha una gestione sua dei video (non provata) | — | No | Solo una prova sul telefono |

### 3.5 Offline e download

| # | Cosa fa per te | Square | In Fluidify | Lavoro · scontro | Grafica | Consiglio |
|---|---|---|---|---|---|---|
| O1 | **I brani già ascoltati suonano anche offline**, senza scaricarli | 2.10.4 `77de9f63` | No | M · medio (parte nativa) | No | **Portare** |
| O2 | Brano aggiunto a una playlist scaricata: **si scarica subito** | 2.5.4 `189424cc` | In parte: all'avvio o aprendo la playlist | P · basso | No | Portare |
| O3 | Toccando "scarica" con i dati mobili, l'app **dice che aspetta il Wi-Fi** | 2.6.3 `ce02a1d1` | In parte: solo nella notifica | P · basso | Poco | Portare |
| O4 | Dopo un rifiuto di Spotify i download **aspettano di più** (1–3 minuti) | 2.2.9 `81538f0d` | In parte: 20 secondi fissi | P · basso | No | Portare con C15–C16 |
| O5 | Pagina **spazio occupato** con grafico, svuota cache, riscarica copertine e testi | 2.3.0 `5a91689d`, `497279b5` | In parte: spazio usato e "rimuovi tutto" | M · medio | Sì | Scegli tu |

### 3.6 Impostazioni e primo avvio

| # | Cosa fa per te | Square | In Fluidify | Lavoro · scontro | Grafica | Consiglio |
|---|---|---|---|---|---|---|
| I1 | **Salva o invia un report** dei problemi (senza dati dell'account, niente parte da solo) | 2.2.10 `b35c3cc2` | No | P · basso | Poco | **Portare**: aiuta a capire i bug delle beta |
| I2 | Cambio lingua che arriva **subito** anche ai nomi mandati da Spotify | 2.2.9 `c7deb7ed` | Non verificato | P | No | Controllare |
| I3 | Impostazioni rifatte e a gruppi | 2.3.0 `5a91689d`; 2.4.9 `cc951bb8` | Ha le sue, sull'engine | — | Sì | Non serve |
| I4 | **Guida iniziale** nuova, con i passi di Soloist | 2.11.0 `fba72a35`, `1e8b5716` | Ha la sua guida | M | Sì | Serve solo la parte Soloist **[Soloist]** |
| I5 | Chiaro, scuro, nero puro | 2.5.2, 2.10.0 | **Sì** | — | — | Non serve |
| I6 | Font del telefono, font speciali per gli artisti | 2.4.8, 2.10.2 | Font dell'engine | — | Sì | Non serve |

### 3.7 Interfaccia

| # | Cosa fa per te | Square | In Fluidify | Consiglio |
|---|---|---|---|---|
| U1 | Vetro nuovo (iOS 27), menu che "colano", colore del vetro, titoli, chip | 2.3.0, 2.8.0–2.10.x | Fluid Engine; il colore l'hai già deciso | Non serve |
| U2 | Telefono **in orizzontale** | 2.5.1 `f42a0f75` | Ha già lettore di lato e layout per tablet | Non serve |
| U3 | Scorri la copertina per cambiare brano | 2.6.2 `d785c319` | **Sì** | Non serve |
| U4 | Widget con le **playlist recenti** | 2.4.8 `c927686c` | Ha il suo widget, senza playlist | Scegli tu (basso valore) |
| U5 | Righe dei brani più fitte; copertina scurita in pausa | 2.6.3, 2.11.0 | No | Lasciare all'engine 4.0 |

### 3.8 Prestazioni e batteria

| # | Cosa fa per te | Square | In Fluidify | Lavoro · scontro | Grafica | Consiglio |
|---|---|---|---|---|---|---|
| P1 | Salti, pause e spostamenti **più reattivi**; tempo e testi fermi mentre carica | 2.11.4 `390b26a7`, `7ebf1c80`, `b5d2777b` | In parte (motore proprio) | M–G · alto | No | **Adattata**, a pezzi e con misure |
| P2 | Schermo **sempre alla frequenza massima** | 2.2.7; 2.5.4 `498a18c4` | Non lo chiede | P · basso | Sì | Scegli tu: più fluido, più batteria |
| P3 | Se Spotify blocca la tua app per ore, **smette di insistere** | 2.5.3 `8f5a2a01` | No: aspetta al massimo 90 s una volta | P · basso | No | **Portare** |
| P4 | Lettore che ridisegna solo quando serve | 2.5.2 `78382388` | Ha già fatto un lavoro suo sul vetro | — | Sì | Non serve |

### 3.9 Android Auto e sistema

| # | Cosa fa per te | Square | In Fluidify | Consiglio |
|---|---|---|---|---|
| A1 | Tasto **Radio** in auto accanto al cuore | 2.2.5 `9d6f7d33` | No (ci sono mescola, ripeti, cuore) | Scegli tu (P) |
| A2 | Ricerca in auto che funziona | 2.11.3 `53e50d63` | A rischio: vedi C5 | **Portare** |
| A3 | App tra i lettori del telefono e ripresa dai tasti | 2.4.8 `ab60ac26` | In parte: vedi C25 | Portare (P) |
| A4 | Pulsanti della notifica al posto giusto su OnePlus | 2.5.4 `3521cb2a` | No | Solo se usi un OnePlus |

### 3.10 Lingue

| # | Cosa | Square | In Fluidify | Consiglio |
|---|---|---|---|---|
| X1 | Russo, coreano, giapponese, vietnamita, cinese semplificato | 2.2.8 → 2.11.2 | No (8 lingue) | Non serve per ora (G: molte frasi sono solo di Fluidify) |
| X2 | **Francese** rivisto | 2.11.2 `bd645201` | 127 frasi sono ancora quelle vecchie | Scegli tu (P; alcune scelte di Square sono discutibili) |

### 3.11 Altro

- **Soloist** (il player ufficiale di Spotify, 2.11.0 → 2.12.0, `fa0666d7` … `6c5b0f28`): pianificato da un altro subagente.
- **Novità che servono a Soloist o ne dipendono**: R1 (DJ), R2 (Mix), R3 (Jam), R4 (Smart Shuffle), R14 (volume uniforme), L6 (file locali, suonati da librespot), I4 (guida), C26 (passaggio fra player). In Square anche: indicazione di qualità FLAC/OGG nel lettore (2.11.0; con formato dei download in 2.11.4 `009433af`) — in Fluidify oggi solo nelle Impostazioni.
- **YouTube Music** (accesso, canali, testi, video, SponsorBlock, crossfade…): **non serve**, Fluidify l'ha tolto (`b16525bc`).
- Ko-fi, Telegram, F-Droid, Orion Store, APK a 32 bit: **non serve** (cose del progetto di Square).
- Nota per l'orchestratore: il `README.md` di Fluidify parla ancora di velocità, tono, riverbero e preset, ma quei comandi sono stati tolti dall'interfaccia (`5a3c99f0`); resta il karaoke. Il motore Bungee c'è ancora.

---

## 4. Proposta di domande per Alessio

La prima opzione è la consigliata. "(più scelte)" = si possono selezionare più opzioni.

### Giro 1 — l'essenziale

**D1. Le correzioni (sezione 2): quando le facciamo?**
1. Tutte subito, in una beta, prima dell'engine 4.0 (consigliata) — C1–C22, più le "possibili" (C13, C23–C26) dove la prova le conferma.
2. Subito solo le gravi (pagina artista, segui/salva, playlist privata, login), il resto con la 4.0.
3. Tutte insieme alla grande uscita 4.0.

**D2. Ascolto: cosa vuoi? (più scelte)**
1. Brani già ascoltati disponibili offline, e radio dopo un brano cercato (consigliata) — O1, R6.
2. Coda rifatta e Smart Shuffle — R5, R4.
3. Equalizzatore diverso per ogni cuffia — R15.
4. DJ di Spotify (insieme a Soloist) — R1.

**D3. Libreria e pagine: quanto?**
1. Le piccole utili (consigliata): vai all'album/artista, data di uscita, segno "E", album intero in playlist, ricerca migliore, ordinamento per playlist — L1, L5, L7, L8, L10, L11, con la pagina artista L9.
2. Le piccole più le playlist complete (descrizione, copertina, privata, brani consigliati) — anche L2, L3.
3. Niente di nuovo qui.

**D4. Testi: cosa vuoi?**
1. Più testi trovati (LRCLIB) e ritardo per le cuffie (consigliata) — T1, T3.
2. Tutto il pacchetto: tante fonti con scelta, ritardo, pronuncia, testi dei tuoi file — T1–T5.
3. Lasciali come sono.

### Giro 2 — le scelte di gusto

**D5. Piccoli comportamenti e aiuti: quali vuoi? (più scelte)**
1. Report dei problemi da salvare o inviare (consigliata) — I1.
2. La musica non si ferma se un'altra app fa suono (interruttore) — R9.
3. La musica continua se chiudi l'app (interruttore, spento) — R10.
4. Connect migliore: tasti volume e nome "(Fluidify)" — R12, R13.

**D6. Podcast?**
1. No, Fluidify resta per la musica (consigliata).
2. Sì, dopo la 4.0 e Soloist.
3. Sì, mi servono presto.

**D7. Copertine e artisti animati di Apple Music?**
1. Se ne riparla dopo l'engine 4.0 (consigliata) — H6.
2. Sì, mettile dentro la 4.0.
3. No, mi basta il Canvas.

**D8. Wrapped dentro Fluidify?**
1. No, lo guardo nell'app di Spotify (consigliata): è un lavoro grande e di stagione — H1.
2. Sì, versione semplice (numeri e classifiche) appena possibile.
3. Sì, completo con animazioni e musica.

### Da chiedere dopo il piano di Soloist

**D9. DJ, Mix e Jam: come?**
1. Insieme a Soloist (consigliata): meno lavoro e più simile a Spotify — R1, R2, R3.
2. Il DJ e il Mix anche senza Soloist, come Square.
3. Non mi interessano.
