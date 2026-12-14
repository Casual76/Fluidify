# Prestazioni dei menu, pillola della barra, vetro di Pampa Store

- **Ramo** `t3/fluidify-prestazioni`, partito da `origin/t3/fluidify-4` `b583859b`
- **Engine** R38 `2f13ea06` (non toccato)
- **Data** 14 dicembre 2026
- **Dove** VM Cloud Linux, Gradle tramite `gradle-slots`
- **Da leggere insieme a** `ricontrollo-14-12/PRESTAZIONI.md` (l'analisi, con le correzioni P0–P12) e `engine/R38.md`

## In parole semplici

1. **I menu non fanno più ripartire tutta l'app.** Prima, aprire un menu qualsiasi (le cuffie, il foglio di un brano, «aggiungi a playlist», un avviso) faceva rieseguire la funzione principale dell'app, `SquareApp`, che è lunga più di tremila righe. Ora ogni menu tiene il suo stato per sé e si sveglia da solo. Il caso delle cuffie era il peggiore: oltre allo stato del menu, la funzione principale leggeva anche «c'è un modale aperto?», quindi **qualsiasi** modale la faceva ripartire. Anche questo è sistemato.
2. **La scheda scelta nella barra in basso si riconosce sempre.** Era del colore della canzone, cioè dello stesso colore dello sfondo che si vede attraverso il vetro. Ora tiene la tinta della canzone ma con la luminosità giusta per il tema e con abbastanza colore da non sembrare le altre schede; con una copertina grigia, nera o bianca usa il colore dell'app.
3. **Il vetro segue Pampa Store.** Il cursore del vetro condiviso fra le app Pampa ora vale anche in Fluidify. Si trova in Impostazioni › App › Aspetto, con scritto «Da Pampa Store» o «Solo in quest'app» e la riga «Torna a seguire Pampa Store».
4. **Elementi vecchi tolti da `SquareApp.kt`:** il campo di ricerca nella barra, l'avviso di sessione scaduta, il menu del brano e quello della playlist, tre avvisi, e i sette `Toast` di sistema sono ora i componenti dell'engine.
5. **Strumenti di misura** nelle build di prova: un segno nella traccia di sistema per ogni apertura di menu, dal tocco al primo fotogramma, e una riga nel registro che dice quante volte si sono ricomposti la radice, il lettore e le cuffie.

Le misure sul telefono non le ho fatte: niente dispositivi in questo lavoro. Il piano è in fondo.

## Cosa cambia per chi usa l'app

- **Menu delle cuffie nel lettore, foglio di un brano o di una playlist, «aggiungi a playlist», amici, brano condiviso, avvisi di rinomina ed elimina, Dispositivi, Informazioni e Crediti:** si aprono facendo meno lavoro. L'aspetto non cambia. Quanto si guadagna in millisecondi va misurato sul telefono (piano in fondo).
- **Scrivere nella ricerca:** ogni lettera prima faceva ripartire tutta l'app; ora sveglia solo il campo e i risultati.
- **La prima apertura di un menu dopo un'installazione o un aggiornamento:** il profilo di avvio ora comprende anche l'interfaccia dell'engine (vetro, popover, fogli, menu) e il codice delle cuffie, quindi quel codice è già compilato quando serve.
- **Barra in basso:** la scheda scelta ha un colore suo, leggibile su ogni copertina e in tutti e due i temi.
- **Vetro:** se in Pampa Store il vetro è più trasparente, lo è anche Fluidify. Se lo si cambia in Fluidify, vale solo per Fluidify.
- **Impostazioni › App › Vetro:** spariscono «Sfocatura della barra» e «Indicatore». Restano «Vetro nel lettore» (il Canvas) e «La barra si piega», che l'engine non copre.
- **Messaggi brevi** («Album non trovato», l'errore di avvio della riproduzione, il salvataggio dell'immagine del Wrapped, gli errori delle cuffie): sono la scheda di vetro dell'app, non più la pillola grigia di Android. TalkBack li legge come gli altri messaggi.
- **Sessione Web API scaduta:** l'avviso è la scheda dell'engine in basso, vicino al pollice, con «Riconnetti» e «Più tardi». Scorrerla via vale «Più tardi».
- **Campo di ricerca nella barra:** è il campo dell'engine. La crocetta per svuotare ha il bersaglio da 48 dp (prima 22 dp).
- **Menu del brano e della playlist:** le righe sono quelle dell'engine e la riga divisoria è la sua linea sottile. Il contenuto resta intero mentre il menu si chiude.

## Prestazioni: la causa, in breve

Compose ridisegna la descrizione dello schermo («ricomposizione») a pezzi: rifà solo il pezzo che ha **letto** un valore cambiato. `SquareApp` è un pezzo solo di tremila righe. Ogni stato letto lì dentro, se cambia, lo fa ripartire tutto.

L'analisi aveva trovato due di questi stati: il menu delle cuffie aperto o chiuso (`rememberAirPodsHostBinding`) e gli stati dei fogli (`trackMenu`, `playlistMenu`, …). Rileggendo il codice ne ho trovati altri, alcuni più gravi:

| Stato letto nella radice | Cosa lo cambiava | Peso |
|---|---|---|
| `modalHost.isPresenting`, `morphMenu.isOpen` (riga 770, per il tasto Indietro del lettore) | **qualsiasi modale** dell'app che si apre o si chiude, il menu delle cuffie compreso | alto: era letto nel corpo **più esterno** della funzione, quindi ripartiva tutto, anche le cose prima dei temi |
| `modalHost.isOnScreen`, `morphMenu.isOnScreen` (riga 2732, vetro del lettore per i modali) | qualsiasi modale sopra il lettore | alto |
| il binding delle cuffie: `quick`, `origin`, `host.state` | aprire il menu, e **ogni aggiornamento** delle cuffie (batteria, modo, volume, registro) | alto, e a caso durante le animazioni |
| `trackMenu`, `playlistMenu`, `deleting`, `naming`, `sharedTrack`, `friendsOpen`, `playerAirPodsSettings` | aprire il menu o l'avviso | medio-alto |
| `addToPlaylist`, `devices`, `credits`, `creditsLoading`, `artistInfo`, `artistLoading` | aprire «aggiungi a playlist», Dispositivi, Informazioni/Crediti (due volte: rotella e risposta) | medio |
| `friends`, `addFriendState`, `inPlaylists`, `likedTracks` | aprire gli amici, aggiungere a una playlist, il cuore | medio |
| `downloadRemoval`, `artistDownload`, `legacyDownloadChoice`, `radioRequest`, `playlistEditFeedback` | gli avvisi dei download, la radio, gli esiti delle modifiche | basso-medio |
| `search` | **ogni lettera** scritta nella ricerca | medio |

La regola applicata è sempre la stessa: la radice **tiene** lo stato (come oggetto, senza leggerlo) e lo **scrive**; lo **legge** solo il pezzo piccolo che lo disegna. Per i valori che servono a un componente che non posso toccare (il lettore vuole `backEnabled: Boolean`) c'è un piccolo «cancello», `ReadGate`, che legge il valore in un pezzo suo e lo passa avanti.

## P0–P12: cosa ho fatto e cosa no

Ogni voce è valutata sulla R38. La R38 porta già la rampa del popover per il menu delle cuffie, il riscaldamento dello shader del vetro e lo scorrimento rapido (`engine/R38.md`): nessuna di queste cambia la causa lato app, quindi P0–P3 restano necessarie.

| P | Cosa | Fatto? | Perché |
|---|---|---|---|
| **P0** | Strumenti di misura | **Sì** | (a) `FluidifyTrace.menuOpening(nome)` al tocco e `MenuFirstFrame` nel menu: una sezione di traccia `fluidify.menu.open.<nome>` dal tocco al fotogramma dopo il primo disegnato. Nomi: `airpods-quick`, `airpods-settings`, `track-sheet`, `playlist-sheet`, `add-to-playlist`, `friends`, `shared-track`, `delete-playlist`, `name-playlist`. (b) Contatori di ricomposizione (`RecompositionMark`) su radice, posto del lettore, menu delle cuffie e capsula; a ogni apertura il registro (`adb logcat -s FluidifyTrace`) scrive per esempio `menu=airpods-quick root+0 player-slot+1 airpods-quick+2 airpods-capsule+0`. (c) `isProfileable = true` sulla build `dev` (AGP lo scrive nel manifest come `<profileable android:shell="true"/>`); il manifest di release non cambia. (d) Rapporti del compilatore Compose a richiesta: `-Pfluidify.composeReports=true`. (e) La prova sul PC `RootRecompositionTest`. Tutto acceso solo nelle build `debug` e `dev`. |
| **P1** | Menu cuffie fuori dalla radice | **Sì** | `AirPodsHostBinding` e `AirPodsUiBinding` sono ora **un oggetto solo per tutta la vita dell'host**: lo stato delle cuffie e il menu aperto si leggono dove si disegnano (il menu rapido, la capsula, le pagine). Più il tasto Indietro del lettore e il vetro del lettore per i modali, letti nei loro cancelli. Il punto delicato, `host.stamp`, è sotto. |
| **P2** | Profilo di avvio | **Sì** | Aggiunte due regole a `baseline-prof.txt`: `dev/antigravity/fluidengine/ui/**` (l'interfaccia dell'engine: vetro, popover, fogli, menu, pagine, tema) e `dev/lelonio/square/airpods/**`. Non tutto l'engine: l'assistente e il ponte sono grandi e non servono al primo menu. Il profilo generato da un modulo apposito resta un passo futuro. Verificato sulla VM con `:app:compileDevArtProfile` (PASS): il profilo binario della build `dev` passa da 13.165 a 14.923 byte con le due regole, quindi vengono espanse sulle classi vere. Negli APK `debug` il profilo non c'è (è così per tutte le build `debug`): si prova con la `dev`. |
| **P3** | Gli altri menu e fogli della radice | **Sì** | Nuovo file `RootMenus.kt`: `RootMenus` (gli stati come oggetti, con le funzioni che aprono e segnano la traccia), `RootTrackMenu`, `RootPlaylistMenu`, `RootPlaylistAlerts`, `RootFriends`, `RootSharedTrack`, `RootAddToPlaylist`, `RootRadioFeedback`. I dati che servono solo al lettore (dispositivi, crediti, artista, «aggiungi a playlist», cuore, playlist) si raccolgono dentro il posto del lettore; gli amici dentro la Home; la ricerca dentro la pagina e il campo. |
| P4 | «Aggiungi a playlist» pigro | No | È `player/AddToPlaylistSheet.kt`, un file del lettore, che fa l'altro agente (`t3/fluidify-componenti`) nella migrazione a `FluidGlassSheet` + `FluidListRow`. Consiglio per lui: nella migrazione usare una lista pigra con chiavi. P3 toglie già la ricomposizione della radice all'apertura. |
| **P5** | Meno aggiornamenti inutili dalle cuffie | **Sì** | `AirPodsHost.refresh` non pubblica uno stato nuovo se è cambiata solo l'ora e nessuna lettura della batteria è scaduta nel frattempo (`AirPodsUiState.sameScreenAs`). La scadenza esatta della batteria non cambia: il suo aggiornamento programmato pubblica, perché la lettura passa da fresca a scaduta. |
| P6 | Selettore e batteria senza misure doppie | No | Il guadagno atteso è di pochi millisecondi (la misura mediana è 1,6 ms), le prove di accessibilità e di impaginazione del selettore sono molte e delicate, e con la R38 il testo del pannello entra con una rampa. Da rifare solo se la misura sul telefono lo chiede. |
| P7 | Aggiornamento delle cuffie fuori dal thread principale | No | Spostarlo vuol dire rendere l'host sicuro fra più thread (`HostBluetooth`, `CandidateIds`, le variabili `failure` e `candidates`, due aggiornamenti in parallelo): è un lavoro a sé, nella zona della prova instabile `AirPodsHostProtocolUiTest`. P5 toglie già le pubblicazioni inutili; il lavoro sul thread principale resta da misurare. |
| P8 | Azioni dei menu a pressione lunga solo all'apertura | No | Le righe che le costruiscono sono in `LibraryScreen.kt` e `PlaylistScreen.kt` (libreria, dell'altro agente). Il costruttore in `SquareApp.kt` è già una funzione per riga; serve che le righe lo chiamino al tocco. |
| P9 | Brano condiviso senza `blur(60.dp)` | No | `components/SharedTrackCard.kt` è nell'elenco dell'altro agente (`CardButton`). Glielo segnalo. |
| **P10** | Immagini delle cuffie già pronte | **Sì** | Le 43 figure sono PNG. `AirPodsPicture` le prende da una piccola cache del processo (al massimo 12 MB, per risorsa e densità): il menu che si apre trova già decodificate le figure che la capsula accanto mostrava. Le due decodifiche misurate (1,4 e 1,9 ms) spariscono dal primo fotogramma. |
| P11 | I vetri delle righe della Coda | No | Era «da misurare», e il file è del lettore. Resta nel piano di misura. |
| **P12** | Codice morto di velocità ed effetti | **Sì** | Tolto `setPlaybackParameters` (con il suo scope e il suo `Job`) da `SquareApp.kt`. |

**Cosa non ho fatto apposta**, come chiede la diagnosi: il vetro del lettore resta registrato **solo** mentre un modale è aperto (non sempre pronto), e le pagine delle impostazioni delle cuffie restano non pigre.

### Il timbro delle cuffie (`host.stamp`)

Il timbro serve a una cosa sola: se tocchi un comando delle cuffie mentre sullo schermo c'è uno stato vecchio (un'altra coppia scelta, un consenso cambiato), il comando deve fallire invece di agire. Prima il timbro veniva preso nella ricomposizione della radice, ed era giusto solo perché la radice si ricomponeva a ogni cambiamento.

Ora lo stato e il timbro viaggiano **insieme** (`HostView`): l'host li scrive uno dopo l'altro sul thread principale, senza pause in mezzo, e io li leggo insieme. Un pezzo piccolo, `CommitRenderedStamp`, si ricompone con ogni stato pubblicato e salva il timbro solo **dopo** che la composizione che mostra quello stato è stata applicata (`SideEffect`), cioè quando lo stato è davvero quello sullo schermo. I comandi usano quello. Quindi un tocco che arriva fra un aggiornamento e il fotogramma che lo mostra porta ancora il timbro di ciò che si vedeva: esattamente come prima.

### Il rapporto del compilatore Compose (P0.d)

L'analisi lasciava un dubbio (§6): «se il compilatore avesse reso `rememberAirPodsHostBinding` riavviabile, l'effetto sarebbe più piccolo». Il rapporto generato con `-Pfluidify.composeReports=true` lo scioglie: le funzioni che restituiscono un valore, come `rememberLocalAudioPermission` e `rememberBackdropDrift` nello stesso file, compaiono **senza** `restartable`. Non possono ripartire da sole, quindi ogni stato letto dentro di loro ricade su chi le chiama: per `rememberAirPodsHostBinding`, su `SquareApp`. `SquareApp` stessa è `restartable skippable`, ed è proprio per questo che ogni lettura nel suo corpo la fa ripartire tutta.

## La pillola della barra in basso

**Perché non si capiva quale scheda era scelta.** La barra segna la scheda scelta con l'accento del tema. In Fluidify l'accento è il colore della copertina che suona. Ma la barra è vetro sopra lo sfondo dell'app, e lo sfondo **è** quella copertina sfocata: il colore della scheda scelta è lo stesso colore che si vede attraverso il vetro. L'engine porta l'accento verso il nero o il bianco finché fa 3:1 (l'icona) e 4,6:1 (la scritta) sulla sua bolla grigia di riferimento. Con una copertina grigia, nera o bianca quel conto restituisce un grigio uguale alle altre schede; con una blu notte, sul tema scuro, un bianco appena azzurro.

**Di chi è il difetto.** Di come Fluidify usa la barra. L'engine fa la cosa giusta per l'accento per cui è pensato, il colore proprio di un'app (Iris, un preset, quello di Pampa Store), che è sempre un colore vero. Fluidify gli passava un colore che l'engine non può sapere essere lo sfondo. Ho corretto nell'app con il parametro che l'engine già offre, `FluidFloatingTabBar(accentColor = …)`, e ho scritto una bozza di richiesta solo per la parte generale (sotto).

**La correzione** (`TabSelectionAccent.kt`). La scheda scelta prende la **tinta** della copertina, così la barra segue ancora la musica, ma non la sua luminosità né la sua poca saturazione:

- **luminosità** fissata per tema: chiara sul tema scuro (OKLab L = 0,76), scura sul tema chiaro (L = 0,47). Con questi valori il colore fa già più di 4,6:1 sulla bolla dell'engine, quindi l'engine non deve spingerlo verso il bianco o il nero, e non lo sbiadisce;
- **colore** almeno 0,13 di saturazione (croma OKLCH), tagliato a quello che lo schermo sa mostrare: la scheda scelta è un colore, le altre sono inchiostro;
- una copertina **senza colore** (nera, bianca, grigia, una foto seppia) passa all'accento dell'app: quello di Pampa Store, o Iris, con le stesse due regole;
- resta l'icona piena della scheda scelta: forma e colore dicono la stessa cosa.

**I numeri** (prova `TabSelectionAccentTest`, 12 copertine × 2 temi): contrasto sulla bolla dell'engine fra 5,1:1 e 6,8:1 (la copertina blu notte, data così com'era, faceva meno di 1,5:1 prima della spinta dell'engine); distanza dalle altre schede almeno 0,23 in OKLab (0,02 è il minimo che si vede); la tinta delle copertine colorate resta la loro.

| Copertina | Tema scuro | Tema chiaro |
|---|---|---|
| nera, bianca, grigia, seppia | `#9FA9FF` (Iris chiaro) | `#493FC8` (Iris) |
| blu notte | azzurro `#8BAFFF` | blu `#3656A3` |
| rosso acceso | salmone `#FF8A80` | rosso `#AD0015` |
| giallo | giallo `#D1AE00` | oliva `#6C5900` |
| ciano | ciano `#00C4EF` | petrolio `#00657D` |

(I colori della tabella sono indicativi, calcolati con le stesse formule; quelli esatti li dice la prova.)

## Il vetro di Pampa Store

**Perché non arrivava.** L'engine mette sopra le impostazioni di ogni app quelle comuni di Pampa Store (`EngineSettingsStore.settings`): tema, accento, vetro, grandezza del testo, contrasto, movimento. Fluidify leggeva quel flusso, ma ne teneva solo l'accento (`accentSettings()` in `FluidifyAccent.kt`): il vetro restava fuori, e al suo posto c'erano i numeri propri dell'app (`GlassEffectConfig`, `GlassStore`).

**Cosa ho cambiato.**

- `SquareApplication` ha **un** `EngineSettingsStore` per tutto il processo e ne espone l'accento (come prima) e il vetro (`glassPreference`).
- `SquareTheme` passa il vetro a `FluidTheme`: ogni vetro dell'app lo segue, la barra, il lettore, i menu.
- La barra in basso usa il vetro dell'engine così com'è (`FluidFloatingTabBarGlass()`), senza la sfocatura e il lavaggio propri dell'app.
- Impostazioni › App: nella sezione **Aspetto** c'è il cursore del vetro dell'engine («Aspetto del vetro», da «Trasparente» a «Di serie»), con sopra «Da Pampa Store» o «Solo in quest'app», e in fondo «Torna a seguire Pampa Store» quando c'è un'eccezione. Spostarlo cambia solo Fluidify (`updateFromApp`), come nelle altre app Pampa. La sezione dice da dove viene **solo** il vetro: il chiaro e scuro di Fluidify restano una scelta dell'app e non seguono lo Store, quindi sotto il tema non deve comparire «Da Pampa Store».
- La sezione **Vetro** tiene solo quello che l'engine non copre: «Vetro nel lettore» (il Canvas) e «La barra si piega».
- `GlassEffectConfig` è tolto; `GlassStore` tiene il Canvas, la barra che si piega e la migrazione.
- Le parole nuove del cursore e di Pampa Store (otto) le ho tradotte nelle sei lingue che l'engine non ha (tedesco, spagnolo, francese, hindi, portoghese, turco); italiano e inglese le dà l'engine.

Grandezza del testo, contrasto alto e «riduci movimento» di Pampa Store **non** li ho collegati: il compito era il vetro, e il testo più grande cambia l'impaginazione di tutta l'app. Basta togliere tre righe da `accentSettings()` quando Alessio lo decide.

**La migrazione** (`GlassMigration`, una volta sola all'avvio, fuori dal thread principale):

| Cosa aveva l'utente | Cosa succede |
|---|---|
| non aveva mai toccato la sfocatura della barra | niente: Fluidify segue Pampa Store, o il vetro di serie senza lo Store |
| l'aveva **abbassata** (meno di 2 dp, vetro più trasparente) | diventa l'eccezione di Fluidify sul cursore dell'engine, in proporzione: 0 dp → «Trasparente», 1 dp → a metà. Così il vetro non diventa smerigliato da un giorno all'altro. In Impostazioni si vede «Solo in quest'app» e «Torna a seguire Pampa Store» |
| l'aveva **alzata** (2 dp o più, profilo «qualità» compreso) | segue Pampa Store: il cursore dell'engine non ha niente di più smerigliato del suo valore di serie. La differenza era solo la barra, 4 dp contro 2,5 |
| il lavaggio sotto la scheda scelta («Indicatore») | non si porta: la scheda scelta ora si legge da sola, e su Android 13 e successivi il vetro nuovo dell'engine quel lavaggio non lo disegnava comunque |
| «Vetro nel lettore», «La barra si piega» | restano com'erano, stessi valori |

I vecchi numeri **non si cancellano**: restano nel file `square_glass`, che ora ha in più solo il segno «migrazione fatta». Se un giorno servisse tornare indietro, sono lì.

## Gli elementi vecchi di `SquareApp.kt`

| Elemento (`COMPONENTI.md`) | Ora | Note |
|---|---|---|
| `BarSearchField` (campo a mano, crocetta da 22 dp) | `FluidSearchField` nello spazio della barra | Il nome della funzione resta (lo usa una prova). Fuoco al primo fotogramma, invio = cerca, distanza dalle notifiche: li fa il campo dell'engine |
| 7 `Toast` di sistema | la notifica dell'engine | Tre in `SquareApp.kt` («Album non trovato»), uno in `MainActivity` (errore d'avvio della riproduzione), tre nel Wrapped (salvataggio e condivisione). Quelli che nascono fuori dall'albero passano da `AppNotices` → `NoticeRelay`; senza l'app sullo schermo resta il `Toast` |
| `SessionExpiredNotice` (vetro fatto a mano) | `FluidNotification` con «Riconnetti» e «Più tardi» in linea | Dura un minuto; scorrerla via vale «Più tardi»; lasciarla scadere lascia la sessione segnata come scaduta. `player/GlassSurface.kt` ora non lo usa più nessuno: è un file del lettore, lo lascio all'altro agente |
| `TrackSheet` del brano e della playlist (+ `lastMenu`, `lastPlaylistMenu` a mano) | `FluidGlassModalPortal(item = …)` + `FluidListRow` + `FluidHairline` | Stessa presentazione di prima (il popover dell'host). Il portale tiene il dato durante l'uscita da sé. `components/TrackSheet.kt` è tolto |
| `FluidAlert` dentro `?.let` (elimina playlist, rimuovi download, scarica artista) | `FluidAlert(item = …)` | Ora si vede anche l'uscita. Il prompt di rinomina non ha la forma `item` nell'engine: resta dentro il suo `?.let` |
| Cuffie: `AirPodsHostComposition` e la capsula | vedi P1, P5, P10 | Anche i quattro `Toast` dell'host delle cuffie sono ora notifiche. L'interfaccia delle cuffie resta quella di LibrePods (decisione del 10/11) |

`ExplicitMark`, `FriendsPanel`, `SharedTrackCard`, `AddToPlaylistSheet`, Home e Ricerca non li ho toccati: sono dell'altro agente.

## Note per l'unione con `t3/fluidify-componenti`

- **File in comune possibili.** `SquareApp.kt` (molto cambiato: i menu in fondo, i cancelli del lettore, le letture spostate), `settings/SettingsScreen.kt` (solo `themeSection` e una riga sopra), `settings/GlassSettings.kt`, `theme/Theme.kt` (una riga in `SquareTheme`), `MainActivity.kt` e i due file del Wrapped (solo i `Toast`), le sei `values-*/strings.xml` (otto righe dopo `fluid_appearance_pure_black_detail`).
- **Cose lasciate all'altro agente.** `player/GlassSurface.kt` non lo usa più nessuno (era solo dell'avviso di sessione). `components/SharedTrackCard.kt` cita ancora `TrackSheet` in un commento. Per P4: migrando `AddToPlaylistSheet` usare una lista pigra con chiavi. Per P8: le righe di `LibraryScreen` e `PlaylistScreen` dovrebbero chiamare `playlistActions`/`trackActionsAt` al tocco, non a ogni riga. Per P9: in `SharedTrackCard` togliere `blur(60.dp)` sopra il solo gradiente e dare `decodeSize` alla copertina.
- **`AirPodsUiBinding` non è più una `data class`.** Chi la costruiva con uno stato (`AirPodsUiBinding(state, {}, {})`) continua a farlo: c'è un costruttore apposta. Non ha più `copy()`, `equals` per contenuto né `component1()`; nel codice nessuno li usava.

## Bozze di richieste all'engine

Solo cose generali, utili anche alle altre app Pampa (regola di Alessio del 14/12). Senza numero: lo assegna l'orchestratore. Nessuna è bloccante, Fluidify è già corretta con i mattoni di oggi. Le richieste di prestazioni dell'analisi (vetro del lettore congelato, riscaldamento, menu contestuali nelle liste, marcatori sui modali, profilo di avvio in `engine-ui`) sono già partite come FY-65…FY-74 e non le ripeto.

| Bozza | Cosa | Perché | Priorità |
|---|---|---|---|
| **Parole del vetro e di Pampa Store in tutte le lingue** | Le otto parole di `fluid_appearance` per il cursore del vetro e per Pampa Store («Aspetto del vetro», «Trasparente», «Di serie», «Da Pampa Store», «Solo in quest'app», «Torna a seguire Pampa Store», …) anche in tedesco, spagnolo, francese, hindi, portoghese e turco | Oggi l'engine le ha solo in italiano e inglese: ogni app Pampa con quelle lingue deve tradurle da sé, e quella che non lo fa mostra l'inglese in mezzo alla sua lingua. Fluidify le ha tradotte nella sua cartella; l'engine può prenderle da lì | Media |
| **«Da Pampa Store» solo per le voci che l'app segue** | In `fluidAppearanceSection`, un parametro per dire quali voci l'app prende dallo Store (per esempio `sharedItems = setOf(Glass)`), oppure una riga del cursore del vetro da sola con la sua provenienza | Un'app che tiene il suo chiaro e scuro ma segue il vetro condiviso deve filtrare a mano `EngineAppearanceOrigin`, altrimenti la sezione scrive «Da Pampa Store» sotto un tema che non viene dallo Store. Fluidify lo fa in `rememberSharedGlass` | Bassa |
| **La scheda scelta distinguibile anche con un accento quasi grigio** | Nella pillola della barra (`puckRestInk`, `puckRestLabelInk`), oltre al contrasto con la bolla, una distanza minima dall'inchiostro delle altre schede: se l'accento è quasi grigio, un po' di colore in più o l'accento di marca | Succede anche fuori da Fluidify: con «Colori di sistema» (`AccentMode.DYNAMIC`) e uno sfondo del telefono in bianco e nero, la tavolozza di Android è quasi grigia, e la scheda scelta diventa un grigio come le altre. Fluidify lo risolve da sé con `accentColor` | Bassa |
| **Notifica che resta finché non si risponde** | Un valore di `FluidNotification.durationMillis` (o una costante) che vuol dire «senza scadenza», per un avviso con due azioni in linea che chiede una decisione | L'avviso di sessione scaduta prima restava finché non si sceglieva; con la notifica dell'engine ho dovuto dargli un minuto. Serve a ogni app che chiede di riaccedere | Bassa |

## Le prove

Nuove, tutte sul PC (Robolectric e JVM), senza dispositivi:

| Prova | Cosa dice |
|---|---|
| `RootRecompositionTest` (6) | Un corpo che fa da radice, costruito come `SquareApp` (gli stati dei menu tenuti lì, il vero `rememberAirPodsHostBinding`, il «c'è un modale?» dietro un `ReadGate`) e i menu veri (`RootTrackMenu`, `RootPlaylistMenu`, `AirPodsHostQuick`). Aprire e chiudere il menu del brano, quello della playlist e il menu rapido delle cuffie lascia la radice a **una** composizione; il cancello del tasto Indietro si sveglia da solo; il binding delle cuffie è sempre lo stesso oggetto; la traccia dell'apertura si chiude al primo fotogramma. Una prova di controllo usa il vecchio schema (la radice legge il menu) e il contatore vede la seconda ricomposizione: lo strumento funziona |
| `TabSelectionAccentTest` (7) | 12 copertine × 2 temi: contrasto ≥ 4,6:1 sulla bolla dell'engine, croma ≥ 0,08, distanza ≥ 0,2 dalle altre schede, la tinta resta quella della copertina, le copertine grigie passano all'accento dell'app |
| `GlassMigrationTest` (4) | La regola della migrazione, valore per valore |
| `AirPodsSameScreenTest` (3) | Quando un aggiornamento delle cuffie non pubblica niente, e quando sì (la batteria che scade, qualsiasi altra cosa cambiata) |

Il limite, detto chiaro: nessuna prova dell'app compone tutta `SquareApp` (serve il view model vero, il servizio di riproduzione e l'account). La prova usa i pezzi veri dentro una radice costruita come quella. Sulla radice vera la misura la dà il registro delle build di prova (piano qui sotto).

## Le corse sulla VM

Tutte da `gradle-slots`, con Java 21, `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`, `-Pkotlin.daemon.jvmargs=-Xmx4096m`, `--max-workers=2 --no-daemon --no-watch-fs --no-build-cache --continue` e il wrapper LF (`bash gradlew.lf`). Prima di ogni corsa completa ho tolto gli XML JUnit e il rapporto D7 della corsa precedente; gli XML sono archiviati in `build/prest-logs/` (non tracciata).

| Corsa | Esito | Durata | Cosa ho imparato |
|---|---|---:|---|
| `fy-prest-compile-1` | FAIL | 2 min | Un solo errore: `pinnedPlaylists` è una lista, non un insieme. Corretto |
| `fy-prest-mirati-1` | 555 prove, 1 rossa | 8 min 38 s | Tutte le prove nuove verdi. Rossa `SearchHistoryUiTest.undoClearsTheFocusedBarSearchFieldWithTheKeyboardOpen`: il campo dell'engine segnala alle notifiche solo la sua casella di testo, più bassa della capsula. Ho rimesso il segnale «campo con il fuoco» su tutta la capsula, com'era prima |
| `fy-prest-mirati-2` | **PASS**, 26 prove | 1 min 11 s | `SearchHistoryUiTest` 20/20 e `RootRecompositionTest` 6/6; con `-Pfluidify.composeReports=true` (sopra, P0.d) |
| `fy-prest-con-soloist` | 3.251 prove, 29 rosse | 17 min 4 s | 28 rosse con «User limit of inotify instances reached»: la VM aveva cinque build di altri progetti insieme e l'utente ha esaurito le 128 istanze inotify. Sono prove di libreria, ricerca, artista e orologio che non toccano niente di questo lavoro. La 29ª è la nota instabile `SoloistNetworkTest.rapidOfflineOnline…` |
| `fy-prest-con-soloist-rilancio` | **PASS**, 49 prove | 1 min 55 s | Le 9 classi rosse da sole: `L10SearchPagingUiTest`, `SaltoLibrarySearchSortTest`, `I09DownloadStatusUiTest`, `I09CollectionSearchUiTest`, `C14LibraryDuplicatesTest`, `L9ArtistPageUiTest` (app), `SheetScreenshots`, `WatchAuthTest` (orologio), `SoloistNetworkTest` (Soloist): tutte verdi |
| `fy-prest-senza-soloist` | Interrotta | 3 min 33 s | **Disco della VM pieno** (465 GB su 465, «No space left on device»): non per questo lavoro, la sua cartella occupa circa 1 GB. Un esecutore delle prove è caduto (`hs_err_pid…log`, tolto). Nessun file di altri toccato; mezz'ora dopo il disco era tornato all'80% |
| `fy-prest-profilo-dev`, `fy-prest-profilo-base` | **PASS** | 4 min + 9 s | Il profilo di avvio della build `dev`, con e senza le regole di P2 |
| `fy-prest-senza-soloist-2` | 2.904 prove, 25 rosse | 10 min 32 s | Le stesse 25 rosse inotify del giro con Soloist (le sei classi di app: sotto la spiegazione). `:wear` 203/203. Manifest D7 **PASS**, 85 voci, identico a `release.txt` |
| `fy-prest-senza-soloist-rilancio` | **PASS**, 25 prove | 36 s | Le sei classi da sole: tutte verdi |

Con Soloist, per modulo (corsa completa; le rosse sono quelle rilanciate qui sopra):

| Modulo | Classi / prove | Base R38 (`engine/R38.md`) |
|---:|---:|---:|
| `:app` | 355 / 2.701 | 351 / 2.681 |
| `:core` | 16 / 62 | 16 / 62 |
| `:soloist` | 17 / 188 | 17 / 188 |
| `:wear` | 40 / 203 | 40 / 203 |
| `:wear-protocol` | 15 / 97 | 15 / 97 |
| **Totale** | **443 / 3.251** | 439 / 3.231 |

In `:app` la differenza è esattamente quella attesa: 4 classi nuove con 20 prove (`RootRecompositionTest` 6, `TabSelectionAccentTest` 7, `GlassMigrationTest` 4, `AirPodsSameScreenTest` 3). Nessuna prova tolta o saltata. Manifest D7: **PASS**, 89 voci, identico a `release-soloist.txt`; `<profileable>` va solo nella build `dev`.

**Le rosse «inotify»: una perdita vecchia nelle prove, non questo lavoro.** La pila di ogni errore parte da `SquareApplication.onCreate` → `downloadSettings` → `accountLocalData` → `LocalSpotifyAuthority.forContext` → `watch`, codice che questo ramo non tocca (la riga 90 di `onCreate` viene prima della migrazione del vetro). `forContext` tiene in una mappa statica un'istanza per ogni cartella, e sotto Robolectric ogni prova ha una cartella nuova: ogni prova con la vera `SquareApplication` lascia aperti due `FileObserver`, cioè due istanze inotify, fino alla fine della JVM delle prove. La VM ne concede 128 per utente, in comune con le altre build che girano insieme; quando finiscono, cadono le ultime classi che creano l'applicazione, sempre le stesse. Da sole passano tutte. Le prove nuove di questo ramo non usano `SquareApplication`. Rimedio possibile (non mio: `auth/` è fuori dal perimetro): in `LocalSpotifyAuthority` fermare i `FileObserver` quando l'istanza non serve più, oppure, solo per le prove, un `@Config(shadows)` che non avvii `onCreate`; sulla VM si può anche alzare `fs.inotify.max_user_instances`, se Alessio vuole.

Senza Soloist, per modulo: `:app` 355 classi / 2.701 prove, `:wear` 40 / 203; totale **395 / 2.904** (base R38: 391 / 2.884, la differenza è la stessa del giro con Soloist).

**APK debug con Soloist** (nella cartella di build della VM, non copiati né installati):

| APK | Byte | SHA-256 |
|---|---:|---|
| `app-debug.apk` | 68.514.204 | `9c3399542e8534e2675f065fa5c3a37541b5561675082ec273a5de72081b7b00` |
| `wear-debug.apk` | 152.750.588 | `4ad08987a6d178762659763611034b3bab83a994fd4e68052baa7fb0f4fec36c` |

`aapt2`: `dev.pampa.fluidify.e4`, 2.1.0-beta.7 (31). Firma di debug **della VM** (`f95bf6c3…`): non si installa sopra la copia E4 del telefono, serve una build sul PC.

## Piano di misura sul telefono

Serve una build **`dev`** (release senza R8, ora con `profileable`), compilata sul PC con il certificato locale, per aggiornare in posto la copia E4. Mai `debug` per le misure di velocità: è fino a tre volte più lenta. Le prove si fanno sul Galaxy S25 o sul Tab S9, nella finestra che concede l'engine.

**Prima di cominciare**

1. Batteria sopra il 40%, luminosità fissa, animazioni di sistema a 1×, telefono fresco (non dopo una ricarica rapida).
2. Non forzare la compilazione dell'app (`adb shell pm compile …`): la prima apertura dopo l'installazione va vista così com'è, col solo profilo di avvio (P2).
3. Due APK: «prima» (`t3/fluidify-4`, senza queste modifiche) e «dopo» (questo ramo), con lo stesso certificato. Si alternano (prima, dopo, dopo, prima, …).
4. In un terminale: `adb logcat -s FluidifyTrace` (solo nell'APK «dopo»: scrive una riga per ogni apertura).

**Quali menu, quante volte**

| Menu | Come aprirlo | Aperture per APK | Con |
|---|---|---|---|
| **Cuffie, menu rapido dal lettore** | lettore aperto, tocco sulla capsula delle cuffie | 1 fredda + 10 calde | musica in riproduzione, poi in pausa; con le cuffie vere se possibile, se no con la simulazione |
| Cuffie, menu rapido dalla Home | tocco sulla capsula in Home | 1 + 5 | |
| Tutte le impostazioni cuffie dal lettore | dal menu rapido, «Tutte le impostazioni» | 1 + 5 | |
| Foglio di un brano | Cerca → «…» su un risultato | 1 + 10 | |
| Foglio di una playlist | Libreria → pressione lunga su una playlist | 1 + 5 | griglia e lista |
| «Aggiungi a playlist» | dal foglio del brano, e dal «+» del lettore | 1 + 5 ciascuno | con molte playlist (≥ 150) se l'account le ha |
| Dispositivi | lettore → Dispositivi | 1 + 5 | |
| Informazioni / Crediti | lettore → Informazioni | 1 + 5 | |
| Amici | Home → volti degli amici | 1 + 3 | |
| Rinomina ed elimina | Libreria → pressione lunga → Rinomina / Elimina | 1 + 3 | |

«Fredda» = app chiusa dal sistema (arresto forzato, 5 secondi di attesa, riapertura). «Calde» = una ogni 3 secondi, chiudendo il menu fra una e l'altra. In tutto circa 90 aperture per APK, una quarantina di minuti per tutte e due.

**Cosa guardare**

1. **Il registro** (solo «dopo»): ogni apertura scrive `menu=<nome> root+<n> player-slot+<n> airpods-quick+<n> airpods-capsule+<n>`. Il risultato atteso è **`root+0` sempre**. `player-slot` può essere 1 o 2 con il lettore aperto (il tasto Indietro del lettore cambia); `airpods-quick` 1–3 per il menu delle cuffie. Un `root+` diverso da zero è un difetto da segnalare con il nome del menu.
2. **I fotogrammi.** Per ogni apertura, `adb shell dumpsys gfxinfo dev.pampa.fluidify.e4 reset` prima del tocco e `adb shell dumpsys gfxinfo dev.pampa.fluidify.e4 framestats` subito dopo: il fotogramma peggiore e quanti superano 16,7 ms (a 60 Hz) o 8,3 ms (a 120 Hz). Riferimento dell'analisi per il menu delle cuffie sul S25: 86,7 ms alla prima apertura, circa 50 ms alle successive.
3. **Una traccia Perfetto** per 3 aperture del menu delle cuffie e 3 del foglio del brano, con le categorie `gfx view input sched freq am wm` e buffer da 64 MiB: la sezione `fluidify.menu.open.<nome>` va dal tocco al primo fotogramma, e dentro si vede quanto è ricomposizione dell'app e quanto disegno dell'engine.
4. **A occhio:** la scheda scelta nella barra in basso con tre copertine diverse (una scura, una chiara, una molto colorata) nei due temi; il vetro dopo aver mosso il cursore in Pampa Store (Fluidify deve seguirlo) e dopo averlo mosso in Fluidify («Solo in quest'app», poi «Torna a seguire Pampa Store»).

**Soglie di partenza** (dall'analisi, da correggere dopo la prima misura): picco mediano della prima apertura ≤ 33 ms, delle successive ≤ 25 ms; una correzione «vale» se la mediana dei picchi scende di almeno il 30% e gli intervalli prima/dopo non si sovrappongono.
