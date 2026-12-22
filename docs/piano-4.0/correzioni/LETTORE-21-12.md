# Lettore, tema, widget e notifiche: correzioni del 21 dicembre

Ramo `t3/fluidify-lettore-21-12`, da `52f60cfa`. Parte dal rapporto [`G2.md`](../revisioni/APP-21-12/G2.md), con le
voci G1-13, G3-45, F-29, G3b-05, B-07, B-12 e B-13 degli altri rapporti e le decisioni di Alessio (cuore, brano in
riproduzione, seconda azione della notifica, tinte sopra le foto).

**Stato: finito, rivisto due volte da due revisori e corretto ogni volta.** Le voci assegnate e quelle dei quattro
rapporti di revisione sono corrette o hanno una spiegazione (capitoli 0 e 9). La base `t3/fluidify-4`, con l'orologio e le
AirPods, è già unita qui (`1609db91`). Tutte le prove passano (capitolo 13). Niente è stato guardato su un telefono vero: la
lista è nel capitolo 11. Quattro scelte di gusto aspettano Alessio (fine del capitolo 0), e con quella sull'aura aspettano
N-5 e N-10.

*Dove sono i file.* `P/` = `app/src/main/java/dev/lelonio/square/ui/player/`; `U/` = `…/ui/`; `A/` = `…/square/`.
Le immagini sono in `/home/builder/verifiche-private/fluidify-revisione-app-21-12/lettore-dopo/`, cartelle `prima/` e
`dopo/`. Quelle del lettore (`dopo/lettore-2112/`) sono di dopo la prima revisione: non mostrano ancora il tasto dei
dispositivi all'angolo e i colori con l'aura della seconda.

## Che cosa cambia per chi usa l'app

- **Tema scuro:** la barra di avanzamento ha di nuovo il colore della copertina (era nera); il foglio «Aggiungi a
  playlist» resta scuro anche tirato in cima; su Android 8–11 il vetro è scuro e si legge.
- **Tema nero:** i riquadri si vedono (erano neri su nero).
- **Colori della copertina:** le parole sempre leggibili, con qualunque copertina, anche di più colori, e nei tre temi;
  barre e icone restano più vicine alla copertina.
- **Copertine chiarissime in scuro, e nerissime in chiaro:** la pagina si scurisce o si schiarisce quanto basta per
  leggere le parole piccole, anche nel lettore, dove le luci che si muovono dietro ai tasti annullavano il velo.
- **Tasti secondari** («Riprova», «Crea la chiave»): hanno una forma, nel colore dell'app.
- **Il cuore:** un tocco mette «Mi piace», subito. Se il brano ce l'ha già, o tenendo premuto, si apre la scelta delle
  playlist. Uguale su telefono e tablet. Se la rete cade a metà lo dice, col titolo del brano, e ricontrolla da solo.
- **La coda:** stessa riga delle playlist (durata, «E», scaricato, onda sul brano in corso). La maniglia solleva la riga
  sopra le altre e la lista scorre da sola vicino ai bordi.
- **Mentre un brano si carica:** un anello attorno a Play, non più raggi che spuntano da dietro il simbolo.
- **Il verso cantato** compare solo sulla copertina: con la coda, i dispositivi o le playlist aperte lascia il posto.
- **Telefono in orizzontale, o finestra bassa:** copertina a sinistra, comandi a destra, Play intero anche con AirPods,
  Soloist e lettere grandi. Il video entra tutto nello schermo, si chiude con un tasto o con Indietro.
- **Tablet:** i comandi scorrono al loro posto quando si apre la coda, invece di saltare.
- **Widget:** la barra si vede su ogni copertina, il tempo scorre da solo, dopo un riavvio resta l'ultimo brano con Play
  acceso.
- **Notifica della musica:** Casuale e Ripeti, come nel lettore.

---

## 0. Dopo le revisioni

I rapporti sono in `docs/piano-4.0/revisioni/APP-21-12/`: `REV-LETTORE-A.md` e `-A2.md` (tema, colori, lettore),
`REV-LETTORE-B.md` e `-B2.md` (cuore, coda, volume, widget). Un commit per punto, o per gruppo di punti vicini. «Caduta
prima» vuol dire: la stessa prova, sul codice di prima, cade per il difetto che descrive.

### Revisione B

| Voce | Che cosa cambia | Prova |
|---|---|---|
| B-1 | Se il brano che tieni in mano inizia a suonare, la riga si lascia e non parte nessuno spostamento. `move` rifiuta il brano in corso e il suo posto | `QueueOrderTest.theHeldRowThatStartsPlayingIsLetGo`, `PlaybackCoherenceTest` (cadute prima) |
| B-2 | Trascinare verso l'alto con la lista che scorre: la lista resta dov'è invece di correre dietro alla riga | `aRowGoesUpPastTheFirstOneOnScreen`, con una lista che scorre davvero (caduta prima) |
| B-3 | «Chiudi la Jam» risponde in ogni stato in cui si vede; una domanda lasciata aperta non passa alla Jam dopo | `JamSectionTest` (cadute prima) |
| B-6 | «Precedente» sul primo brano, col lettore integrato: si chiede il comando che quel lettore ha. Una regola sola per il widget e il suo comando (`A/playback/PreviousSong.kt`) | `theCardsPreviousStartsTheFirstSongOverWithTheBuiltInPlayer`, con `LibrespotPlayer` |
| B-7, B-13 | Il cuore dice sempre la verità, vedi capitolo 4 | `HeartTest`, otto casi che passano da `MainViewModel.like` |
| B-14 | Un cuore non butta più via la copia dei «Brani che ti piacciono»: il brano si aggiunge in cima | `HeartTest.theCopyOfLikedSongsGainsTheSong` |
| B-15 | Una risposta vecchia, chiesta dall'orologio o dall'auto, non svuota più un cuore appena salvato | `RootLikedAccountCacheTest.anAnswerAboutBeforeDoesNotEmptyAHeartJustTaken` |
| B-8 | Il volume è legato al dispositivo, non al posto nella lista | `aLevelIsForTheDeviceTheFingerWasOn` |
| B-9 | Si confronta con l'ultimo livello **chiesto**; se il dispositivo rifiuta il cursore torna subito | `theVolumeGoesStraightBackDownAndARefusalPutsItBack` |
| B-10 | Ogni salto di posizione aggiorna il widget, da qualunque dispositivo arrivi (`A/playback/WidgetNews.kt`) | `aPlaceChosenElsewhereReachesTheCard` |
| B-11 | «Annulla» e il nome del canale dei download nella lingua dell'app; anche il canale dell'accesso | `DownloadNotificationLanguageTest`, su Android 12 |
| B-12 | Il widget si ridisegna quando cambi lingua | dal codice |
| B-16 | Se arriva una coda tutta nuova la riga in mano si lascia | `QueueOrderTest.aRowWithNoneOfItsNeighboursLeftIsLetGo` |
| B-18 | Musica su un altro dispositivo: durata e «E» nelle righe **quando si sanno**, cioè per i brani di cui l'app ha dovuto cercare il nome. Se l'altro dispositivo manda già il nome non si fa una richiesta in più solo per la durata | `aQueueElsewhereSaysHowLongASongIsOnceItIsKnown` |
| Riga comune | Senza rete, un brano che non è sul telefono si vede sbiadito, non parte e TalkBack lo dice | `aQueueWithNoConnectionSaysWhatItCannotPlay` |

**B-17, non fatto, ed ecco perché.** Aggiornare solo la barra con `partiallyUpdateAppWidget` non funziona con questa
scheda. Da Android 12 il widget manda una versione per ogni misura; un aggiornamento parziale si somma alla lista
esterna, ma quella che il launcher disegna è una delle versioni interne, che non la riceve. L'ho controllato nel codice
di sistema di Android 16 (`RemoteViews.mergeRemoteViews`). La barra resterebbe ferma. Per risparmiare davvero bisogna
mandare una misura sola, e allora la scheda non si adatta più quando la si ridimensiona. Resta l'aggiornamento intero ogni
20 secondi, solo a schermo acceso.

**B-19.** Corretto qui sotto, in G2-49: su Android 8–11 risponde la scheda, non i tasti.

**B-4, B-5 e B-20** nascono dall'unione col ramo della riproduzione: istruzioni corrette nel capitolo 7, da fare dopo.

### Revisione A

| Voce | Che cosa cambia | Prova |
|---|---|---|
| A-1 | La regola dei colori guarda la copertina **vera**: la zona più chiara e la più scura, sfumate come le sfuma la pagina, sotto tutti e tre i punti del velo e col vetro sopra. Due colori: parole a 4,5, barre, icone e riempimenti a 3 | `AccentOnRealCoversTest`, 25 copertine a più colori, fondi calcolati a parte (caduta prima) |
| A-2, A-14 | Finestre basse: AirPods, provenienza e segno di Soloist sulla riga in alto; titolo su una riga; dischi più piccoli con lettere grandi. Due colonne da 360 dp di larghezza (N-6) | `aLowWindowKeepsPlayWholeWhateverElseThereIs`: nove finestre, lettere al 100, 150 e 200% |
| A-3 | La scheda scelta stacca dalla pista anche con una copertina bianca: un'ombra dietro alle sole schede (`TabsGround`) | `theChosenTabStandsOutOverEveryCover` |
| A-4 | Il velo è steso **sul** filmato, non sullo schermo: se ne va con lui. Anche il vetro cambia in dissolvenza | `aPlayingClipTakesItsVeilWithIt`, `aPausedClipTakesItsVeilWithIt`, fotogramma per fotogramma |
| Nuovo, trovato provando A-4 | All'inizio della dissolvenza il filmato mancava per un fotogramma, e così scorrendo per cambiare brano. Vedi sotto | le stesse due prove e `aSwipeNeverLosesTheClip` (cadute prima) |
| A-5 | L'aura si vede sempre un poco: dove la luce ha il colore della pagina diventa un'ombra, o una luce in chiaro | `theAuraIsSeenOnEveryPageAndNeverInTheWayOfTheWords` |
| A-6 | Il tasto secondario ha una forma anche sulla pagina con la copertina sotto | `theSecondaryButtonHasAShapeOnTheRealPage` |
| A-7, A-15 | Il filmato si guarda tre volte e non nove, dopo 0,7, 2,4 e 7,2 secondi: mai mentre compare, e di nuovo quando riparte | `ClipLooksTest` |
| A-8 | Tasti tondi: il vetro nuovo misura da solo quello che ha dietro, l'app non gli impone più una tinta fissa. Quella densa vale per il vetro classico. Le capsule di titolo e verso, sopra un'immagine, tengono la loro pellicola: vedi N-8 | dal codice, da guardare sul telefono |
| A-9 | Sopra un Canvas bianco si leggono anche le altre schede e l'icona accesa | `theTabsAreReadOverAWhiteClip`, `aWhiteClipMakesTheGlassOnItDenser` |
| A-10, A-11 | Il vetro dei tasti è fra i fondi della regola; dispositivo attivo e tasto Coda acceso mai grigi | `AccentOnRealCoversTest.aGreyCoverLightsWhatIsOnInAColour` |
| A-12 | Fra due brani col testo sincronizzato il posto del verso resta | `thePlaceOfTheVerseIsKeptBetweenTwoSongs` |
| A-13 | Un assolo dopo un verso di tre righe lascia una riga, non un vuoto di tre | `aSoloLeavesOneRowAndNotThree` |
| A-16 | Pannello del tablet: la misura conta l'ombra che c'è già in basso | dal codice |
| A-17 | La copia del mini e del pannello che cresce legge lo stato giusto col video | dal codice |
| A-18 | Impostazioni, Libreria e Cronologia calcolano sulla pagina vera | `SettingsGlassTest`, portata sulla pagina nuova |
| A-19 | Altri due ospiti di fogli col fondo giusto | dal codice |
| A-20 | Tablet, fra due versi: nessun tasto senza nome | `betweenTwoVersesThereIsNothingToPress` |
| A-21 | Con un pannello aperto l'orologio del verso è fermo | dal codice |

**In una finestra larga meno di 560 dp**, accanto ai comandi la coda sarebbe larga cento punti: lì il pannello prende
tutta la larghezza e il tasto in alto a sinistra diventa «indietro», che riporta ai comandi.

**Il fotogramma senza filmato.** Nelle prove, quando un livello dentro la sorgente del vetro comincia a sfumare, per un
fotogramma è vuoto. Basta un quadrato bianco con un tasto di vetro sopra; senza il vetro non succede. Non so se si vede
anche su un telefono. Dove non costa niente l'ho tolto: filmato, aura e scorrimento sfumano nel disegno e non in un
livello nuovo (`P/PictureFade.kt`). Resta un caso, **quando si apre un pannello sopra un Canvas**, perché la sfocatura
ha bisogno di un livello suo. Il rimedio c'è, una riga in `playerStageSource`, ma tiene una texture grande come lo
schermo per tutto il filmato: lo metterei solo se sul telefono il lampo si vede. Richiesta 12 all'engine, voce 18 da
guardare.

**I collegamenti.** Li ho tolti davvero, uno per uno, in una copia del progetto: cade la prova giusta ogni volta.

| Tolto | Cade |
|---|---|
| il velo più fitto dalla pagina (`AppBackdrop`) | `thePageOfALoudCoverIsUnderTheThickerVeil` (parole a 2,3) |
| la regola dall'aura (`CoverAura`) | `theAuraIsSeenOnEveryPageAndNeverInTheWayOfTheWords` (parole a 1,3) |
| la misura dal Canvas (`LocalPictureBehind`) | `theTabsAreReadOverAWhiteClip` (parole a 2,8) |

`aWhiteClipMakesTheGlassOnItDenser` invece resta verde: il vetro nuovo misura da solo quello che ha dietro (A-8). Tutte
le prove del Canvas usano un'immagine ferma: la misura di un filmato **vero** la può dire solo un telefono.

### Revisione B, seconda parte

Rapporto `REV-LETTORE-B2.md`, sul commit `39898fe0`. I punti sono numerati come lì.

| Voce | Che cosa cambia | Prova |
|---|---|---|
| N-1 | Un cuore messo mentre «Brani che ti piacciono» si rilegge in silenzio resta: la lista si rilegge da capo | `HeartTest.aHeartDuringASilentRereadingStaysInTheList` |
| N-2 | Istruzioni di unione complete | capitolo 7 |
| N-3 | TalkBack, «Sposta su»: la lista segue la riga. Resta ferma solo sotto un dito | `aRowMovedUpWithTalkBackStaysOnScreen`, tre volte di fila |
| N-4 | Cuore messo e tolto subito: il brano non torna nella copia | `aHeartTakenOffAtOnceDoesNotComeBackInTheCopy` |
| N-5 | Con la lista scaricata e aperta, il brano nuovo si scarica subito | `aHeartWithTheListOnThePhoneSendsForTheSong` |
| N-6 | I cuori senza risposta sono scritti sul telefono, uno per account (`A/data/UnconfirmedLikes.kt`). Si ricontrollano alla prossima apertura, o quando torna la rete dopo aver smesso. Uscendo dall'account si cancellano | `aHeartNobodyAnsweredForIsLookedAtAgainTheNextTimeTheAppIsOpened`, `andSaysSoIfItWasNotTaken`, `whatIsWaitingForAnAnswer…` |
| N-7 | «Casuale» e «Ripeti: …» cambiano lingua anche a servizio acceso | `theButtonsOfTheMusicAreToo` per i nomi; il ridisegno dal codice |
| N-8 | Widget e notifica si ridisegnano quando le parole cambiano davvero (`LanguageStore.spoken`), anche dalle impostazioni di sistema; e all'avvio, se la lingua è cambiata con l'app chiusa | `whatIsDrawnOutsideTheAppWaitsForTheWords`; il widget dal codice |
| N-9 | Il brano aggiunto ha la data, se gli altri ce l'hanno | `aHeartInADatedListHasItsDate` |
| Riga comune | Senza voci di menu la riga consegna `null` a `trailing`: un «…» che non fa niente non si può disegnare | `aRowWithNoActionsHasNoMenuToOpen` |

Ho tolto le correzioni una per una, in una copia del progetto: le prove di questa tabella cadono tutte, ciascuna per il
suo difetto. Quella di N-3 all'inizio restava verde, perché la coda rispondeva subito: ora la risposta arriva in ritardo,
come da un altro dispositivo, e la prova cade.

### Revisione A, seconda parte

Rapporto `REV-LETTORE-A2.md`, sullo stesso commit.

| Voce | Che cosa cambia | Prova |
|---|---|---|
| N-1 | Telefono girato: il tasto dei dispositivi è all'angolo e il titolo al centro, con e senza Soloist. In una finestra sotto i 640 dp, con Soloist acceso, il titolo si sposta quanto serve al segno | `inALowWindowTheDevicesEndTheRowAndTheNameIsInTheMiddle` |
| N-2 | Pagine AirPods: le azioni hanno il colore delle parole. `actionAccent` non ha più un valore di serie: chi chiede il colore dice sempre se è per una parola | `S25AirPodsTest.aSetupActionIsWrittenInTheWordsAccent` |
| N-3 | Nel lettore le luci dell'aura sono fra i fondi della regola: nome della cassa almeno a 4,5, barra e icone a 3. Il colore si allontana un po' di più dalla copertina, solo lì | `theAuraIsSeenOnEveryPageAndNeverInTheWayOfTheWords`, `theNameOfTheDeviceIsReadOverTheLightsToo` |
| N-4 | Quando arriva un Canvas l'aura resta finché il filmato non la copre tutta | `aClipOnItsWayDoesNotTakeTheAuraAway` |
| N-6 | Schermo diviso: due colonne da 360 dp, anche in una finestra più alta che larga, fino a 440 dp di altezza. Se non c'è posto se ne va la copertina, mai Play | `aLowWindowKeepsPlayWhole…`, con le finestre 384×312 e 360×354 |
| N-7 | La misura della copertina che arriva a tutta l'app ora ha una prova che passa dalla radice | `RootPageToneTest` |
| N-8 | La capsula del titolo parte già con la sua pellicola: niente scatto nel primo e nell'ultimo fotogramma | `theCapsuleIsOneGlassAllTheWay` |
| N-9 | Un Canvas mandato via mentre compare parte da dove era arrivato | `aClipSentAwayHalfWayDoesNotComeUpFirst` |
| N-11 | Pannello laterale del tablet: il Canvas se ne va in dissolvenza | `aClipLeavesTheSidePanelLittleByLittle` |
| N-12 | Impostazioni, Libreria e Cronologia: inchiostro al 66% come nelle altre pagine, più forte solo se non arriva a 4,5 | `theQuietInkIsTheOneOfTheOtherPages` |
| N-13 | La terza misura del filmato è dopo 7,2 secondi, non più 4,1 | `ClipLooksTest` |
| N-14 | Il filmato che esce non avvisa più per il brano dopo | dal codice |
| N-15 | 320 dp girato, lettere al 200%: titolo un corpo più piccolo, Play intero | dentro `aLowWindowKeepsPlayWhole…` |
| N-5, N-10 | **Aspettano la scelta di Alessio sull'aura** | |

Anche qui ho tolto le correzioni in una copia: cadono dodici prove, ciascuna per il suo difetto. N-15 l'ho tolta insieme
a N-6, che guarda le stesse finestre, quindi da sola non è dimostrata.

**N-8, perché non come proposto.** Lasciare la capsula senza pellicola sopra un Canvas bianco porta il nome a 2,6. La
pellicola quindi resta, ma c'è già dal primo fotogramma, uguale a quella che il vetro nuovo mette da solo.

**N-12, un limite da sapere.** Nel conto il 66% è sempre sopra 4,5: almeno 5,0 sui fondi delle tre pagine. Nelle immagini,
in chiaro e in nero, anche. In **scuro**, con le copertine più chiare, la riga più piccola sul vetro misura fra 4,3 e
4,6, perché le lettere sottili vengono disegnate più chiare di quanto sono. La prova lì chiede 4,3. È lo stesso
inchiostro di Home e Cerca: per averne di più bisogna cambiarlo in tutta l'app.

### Quattro scelte per Alessio

Immagini in [`scelte-alessio/`](../revisioni/APP-21-12/scelte-alessio/LEGGIMI.md). Nel codice c'è sempre A; per passare a
B si cambia un punto solo. Per l'aura e per il Canvas bianco c'è anche **C**, lo scuro solo dietro alle parole: è una
regola nuova, da scrivere se Alessio la sceglie.

| Immagine | A, adesso | B | Dove si cambia |
|---|---|---|---|
| `colore.png` | La parola colorata si legge sempre, ma si allontana dalla copertina (il rosso diventa rosa) | Più fedele, meno leggibile | `CoverWordContrast` in `U/theme/ReadableColor.kt`: `ShapeContrast` |
| `aura.png` | Copertina di un colore solo: ombre che si muovono dietro al lettore. Scuriscono un po' tutta la pagina (nel primo riquadro, com'era) | Ferma: le luci ci sono ma non si distinguono, e la pagina resta più vicina alla copertina | `AuraSeen` in `U/theme/PictureTone.kt`: 0 |
| `pagina-bianca.png` | Copertina bianca in scuro: pagina grigio scuro | Più chiara, parole piccole meno nette | `PageWordsContrast` in `U/theme/PictureTone.kt`: 3,4 |
| `canvas-bianco.png` | Filmato quasi bianco com'è | Più scuro dappertutto: il nome in alto a 5,4, i minuti a 4,2 | `CLIP_BRIGHT_DIM` in `P/PlayerScreen.kt`: 0,45 |

---

## 1. Il tema

| Voce | Prima | Adesso | File | Prova |
|---|---|---|---|---|
| G2-1 | Barra nera in scuro e in nero: 1,3:1 sulla capsula | Colore della copertina, almeno 3:1 | `U/theme/Theme.kt` | `Lettore2112ThemeTest.thePlayedPartOfABarIsNeverBlackOnTheDarkSides` (caduta prima: nera, 1,32:1) |
| G2-2 | Foglio bianco a tutta altezza in scuro | Resta scuro | come sopra | immagini `foglio-scuro-*` |
| G2-3 | Android 8–11 scuro: vetro bianco, scritte bianche, 1,04:1 | Almeno 4,5:1 su barra, capsula, tasto e foglio | come sopra | `theSolidGlassBelowAndroid12HoldsTheInk`, `sdk = 30` (caduta prima) |
| G3-45 | Tema nero: riquadri a 1 su 255 | 17 su 255; negli altri due temi cambia di 4 livelli al massimo | `groupFill` in `Theme.kt` | `theGroupsCanBeSeenOnTrueBlack` (caduta prima) |
| G3b-05 | Tasto secondario trasparente: 1,06:1 sulla pagina e 1,05:1 sul foglio | `primaryContainer` è una tinta piena dell'accento (17% in chiaro, 28% in scuro, di più se serve per staccare di 1,2:1); la parola almeno 4,5:1 | `tintedFill` in `Theme.kt` | `theSecondaryButtonHasAShape` (caduta prima), `ReadableColorTest.theSecondaryButtonsTintIsSeenAndRead` sui 4096 colori |

**La causa e il rimedio.** `surface` era bianco al 10% (55% in chiaro). Adesso è lo stesso bianco **già steso sulla
pagina**: un colore pieno. Lo stesso per `surfaceVariant`, che l'engine legge per il fondo del codice nelle note di
versione e aveva lo stesso difetto.

**Chi legge `surface`.** Nell'app un solo punto, `GlassFilm` in `PlayerScreen.kt`, che nessuno disegna: ora prende la
pellicola per nome. Nell'engine li ho letti tutti:

| Dove | Che cosa cambia |
|---|---|
| `FluidFillContrast`, `FluidBadge`, `GlassMaterial` (ripieghi), `FluidSheet`, `FluidGlassModalSheet` | Sono i difetti G2-1, 2, 3: corretti |
| La croce che svuota la ricerca; la conferma «Soloist è pronto»; il fondo dei campi di testo | Erano sbagliati nello stesso modo (richiesta 2 di G2.md): corretti anche loro, da guardare sul telefono |
| Stacco fra i volti degli amici in Home | Da trasparente a pieno, 1,5 dp |
| Vetro «classico» delle schede (Android 12 e trasparenza ridotta) | In scuro da bianco 18% a grigio scuro |
| Ombra delle pagine a scheda | In scuro da nera a grigia |
| `FluidToneColors` | Niente: scartava già i colori trasparenti |

**Chi legge `primaryContainer`.** Nell'app: l'opzione scelta in `airpods/AirPodsPresentation.kt` (ora ha la tinta, da
guardare) e i tasti della colonna del tablet, che volevano vetro leggero e adesso lo dicono (`glassFilm(0.10f)`).
Nell'engine: `FluidButton` secondario (il difetto) e `FluidToneColors`, che prima scartava il colore trasparente e ora lo
usa; `FluidHero`, `FluidTokenField`, `FluidSidebar` e `FluidCoachMark` non sono usati dall'app. Il widget ha il suo schema.

**I ruoli che restano trasparenti sono tre**, e una prova (`threeRolesAreSeeThroughAndNoMore`) cade se ne arriva un
quarto. Prima erano sette.

| Ruolo | Perché resta |
|---|---|
| `onSurfaceVariant` | È inchiostro al 66%, scritto anche sul vetro e sulle copertine: un grigio pieno sarebbe giusto su un fondo solo |
| `outlineVariant` | Un filo sottile steso sopra quello che c'è, mai un fondo |
| `surfaceTint` | Lo spegne l'engine: vuoto vuol dire «nessuna pellicola di Material» |

**La guida di Soloist.** Con il foglio di nuovo pieno, al 200% sopra il piede usciva una fascia nera: la dissolvenza
dell'engine va verso `background` e il foglio è dipinto con `surface`. Dentro i fogli `background` vale adesso quanto il
foglio (`ModalGround`, attorno all'ospite dei fogli in `U/SquareApp.kt`). Immagini `guida/`: chiaro, scuro e nero al 100 e
al 200%, più le due `senza-rimedio` in scuro.

## 2. I colori della copertina

Una regola sola, `U/theme/ReadableColor.kt`: si tiene la **tinta** della copertina e si sposta la **luminosità** (nello
spazio OKLab, lo stesso di `TabSelectionAccent`) solo quanto serve per arrivare a 4,6:1 su **tutti** i fondi dove quel
colore viene scritto: pagina, riquadro, superficie, le zone vere della copertina sotto il velo (in alto, a metà e in
basso), vetro sopra. Barre, icone e riempimenti si fermano a 3,1:1 (`accentShape`, `AccentShapes`): restano più fedeli.
Un'icona accanto a una parola colorata prende il colore della parola.

| Voce | Prima | Adesso | Prova |
|---|---|---|---|
| G1-13 | Un passo fisso, senza guardare il risultato: sotto 4,5:1 il 57% dei 4096 colori in chiaro e il 51% in scuro; peggiore 1,98:1 | Tutti i 4096 colori almeno a 4,5:1, nei tre temi | `ReadableColorTest.theAccentReadsOnEverythingItIsWrittenOn` |
| G2-7 | Brano in corso, «suona su…», dispositivo attivo: da 2,3:1 | Stessa regola; nella coda il titolo in corso è inchiostro grassetto, non più accento | come sopra, immagini `mini-*`, `telefono-coda-*` |
| G2-18 | Copertina bianca in scuro: titolo 3,2:1, parole piccole 2,2:1 | Almeno 4,5:1 | `ReadableColorTest.theVeilHoldsTheQuietWordsOverAnyCover` |
| G2-18, nel lettore | Peggio di quanto dice G2: misurate sulle immagini, 1,5:1 le parole piccole e 1,9:1 il titolo (copertina bianca in scuro); 1,4 e 1,6 (nera in chiaro) | 4,5:1 e oltre 8:1 | `ReadableColorTest.theAurasLightsLeaveTheQuietWordsReadable`; `telefono-copertina-*` |
| FY-67 | Vetro sopra le foto sempre leggero | Più scuro solo se la foto dietro è chiara e il contrasto non basta | `ReadableColorTest.theGlassGetsDenserOverALightPictureOnly` |

- La usano il tema (`ArtworkAccentTheme`), le pagine che si dipingono da sole (`SelfPaintedPage`, quindi anche il segno
  «scaricato» di G1-38) e il Wrapped, che aveva una `readableOn` sua: ora è questa. **Il Wrapped cambia** in un caso
  solo: un colore di Spotify che non si legge diventa la sua tinta più chiara o più scura, non più nero o bianco.
- **Il velo** (`veilFloor`, `U/theme/PictureTone.kt`) guarda la zona più chiara e quella più scura della copertina,
  sfumata come la sfuma la pagina, sulla stessa miniatura da cui si prendono i colori. Se il velo di sempre basta non cambia
  niente; se no diventa più fitto quanto serve, con la stessa dissolvenza della copertina.
- **Le luci dell'aura** (`P/CoverAura.kt`) stanno sopra il velo e hanno i colori della copertina: con una copertina
  bianca riportavano la pagina a un grigio medio. Ora passano dalla stessa regola (`quietLight`): un colore che non
  regge le parole piccole si avvicina al nero, o al bianco in chiaro, quanto basta. Un colore scuro resta com'era. E se a
  quel punto è lo stesso colore della pagina, si va dall'altra parte: un'ombra in scuro, una luce in chiaro
  (`auraLight`).
- **Tinte sopra le foto, strada (c).** La stessa misura decide fra la nostra tinta e quella dell'engine
  (`denserOverPhoto`, `U/components/GlassButton.kt`), a passi piccoli e in dissolvenza. Vale dove dietro al vetro c'è
  davvero un'immagine: il Canvas nel lettore e nel pannello del tablet. Per un Canvas in movimento l'app guarda il
  filmato tre volte, mentre si muove, e tiene gli estremi, quindi il vetro non cambia più a ogni giro. Nelle
  pagine degli album i tasti in alto li decide già la barra dell'engine e quelli sotto stanno sul colore della pagina,
  non sulla foto: lì non cambia niente.

## 3. Il lettore

| Voce | Prima | Adesso | File | Prova o immagine |
|---|---|---|---|---|
| G2-8 | Video orizzontale in chiaro: tasti scuri su nero | Tema scuro sempre, lì | `U/SquareApp.kt` | `film-844x390-chiaro` |
| G2-8, seconda parte | Anche col tema scuro i tasti prendevano il colore della pagina, che lì non si vede: dischi chiari con segni bianchi | Il vetro ha dietro il nero del video | `P/FullScreenVideo.kt` | `theFilmsButtonsAreDarkWithALightPhone` (caduta prima: 138 su 255) |
| G2-9 | Video tagliato sopra e sotto | Intero, con bande nere | `P/FullScreenVideo.kt` | `aFilmIsWholeOnALongPhone` |
| G2-10 | Il verso faceva saltare la copertina di 40–56 dp | Posto riservato per tutto il brano col testo sincronizzato; si apre e si chiude con una molla | `P/SungLine.kt` | `theSungLineComesAndGoesInARoomOfItsOwn`, `lyricsArrivingMakeRoomALittleAtATime` |
| G2-12 | Col video, Avanti e Indietro spenti fuori dal lettore | Una coppia sola di funzioni per mini, pannello, lettore e video | `U/SquareApp.kt` | dal codice |
| G2-13 | Telefono in orizzontale: Play a metà | Due colonne; coda e testi prendono il posto della copertina | `P/AdaptivePlayerLayout.kt` | `aPhoneOnItsSideKeepsPlayWhole` |
| G2-14 | Tablet: comandi che saltano, pannello che si chiude sopra la copertina | Molla unica; il pannello sfuma nella sua colonna | come sopra | `openingTheQueueOnATabletMovesTheControlsAndDoesNotThrowThem`, `aClosingPanelFadesInItsOwnColumn` |
| B-07 | Telefono: il verso resta con la coda, i dispositivi e le playlist aperte | Via con qualunque pannello, vedi sotto | `P/PlayerScreen.kt` | `anOpenPanelHasThePhoneWithoutTheVerse` (caduta prima) |
| B-07, forma | Con due o tre righe le prime lettere toccano la curva | Capsula con una riga, angoli da 38 da due in su | `P/SungLine.kt` | `theVerseBeginsOnTheGlassWithLargeLetters` (caduta prima: sotto la prima lettera non c'era vetro) |
| B-12 | I raggi della rotella dietro il segno di pausa | Un anello con un arco, dentro il bordo del tasto; fermo con «Rimuovi animazioni» | `U/components/BufferingRing.kt`, usato da lettore, pannello, video e mini | `theWaitIsARingRoundPlayAndNotUnderIt` (caduta prima: oltre 500 punti cambiati dietro il segno, ora 0), `andItTurnsForEverybodyElse` |
| B-13 | Verso più lungo: l'ultima riga tagliata dal bordo mentre il vetro cresce | Il testo compare man mano che il vetro gli fa posto | `P/SungLine.kt` | `aLongerVerseWaitsForTheGlass`, fotogramma per fotogramma (caduta prima al quarto) |
| G2-15 | Tablet piccolo: icone tagliate con la coda aperta | Intere: il verso si toglie quando c'è un pannello | `P/PlayerScreen.kt` | `theRailIsWholeOnASmallTabletWithTheQueueOpen` |
| G2-16 | Copertina che sporge dietro il video | Via quando il video è pronto; col Canvas resta, come deciso | come sopra | `aVideoSendsTheCoverAwayOnATablet` |
| G2-17 | Testo grande: il titolo esce dal vetro | Da 150% la capsula è una lastra con angoli da 38 | come sopra | `telefono-*-testo150`, `-testo200` |
| G2-19 | Canvas: velo di colpo | Velo e immagine salgono e se ne vanno insieme, anche per i Canvas fermi | come sopra | `aPlayingClipTakesItsVeilWithIt`, `aPausedClip…` |
| G2-20 | Indietro durante l'apertura: scatto | Parte da dove si trova la finestra | `P/NowPlayingSheet.kt` | dal codice |
| G2-23 | Antenna sia per Radio sia per «suona altrove» | Antenna solo Radio; dispositivi ovunque, con colore anche nel pannello del tablet | `P/FloatingMiniPlayer.kt`, `P/NowPlayingPanel.kt` | `mini-*` |
| G2-28 | Video senza uscita, comandi che spariscono con TalkBack | Tasto per uscire, Indietro, comandi fissi con TalkBack, area con nome, velo più fitto sotto le scritte | `P/FullScreenVideo.kt` | `aFilmCanBeLeft`, `theControlsStayWhileTalkBackReadsThem` |
| G2-33 | Il volume tornava indietro, una richiesta a ogni movimento | Una richiesta al rilascio; il cursore resta dov'è fino alla risposta | `P/DevicePicker.kt` | `theVolumeIsAskedOnceAndStaysWhereItWasLeft` |
| G2-35 | Barra del mini fuori dalla curva | Margine 28 | `P/FloatingMiniPlayer.kt` | `mini-*` |
| G2-36 | «In riproduzione» spostato di 48 dp | Spazio solo se il tasto c'è | `P/NowPlayingPanel.kt` | dal codice |
| G2-37 | Il titolo che esce col nuovo artista | Titolo, artisti e «E» viaggiano insieme | `P/PlayerScreen.kt` | `aTitleOnItsWayOutKeepsItsOwnArtist` |
| G2-38 | AirPods al posto del nome del pannello | AirPods solo sulla copertina | come sopra | `anOpenPanelKeepsItsNameWithTheEarbudsOn` |
| G2-39 | Titolo doppio in «Aggiungi a playlist» | Tolto nel lettore, resta nel foglio | `P/AddToPlaylistSheet.kt` | `telefono-*` |
| G2-40 | «E» mancante in coda, mini, pannello e ascoltando altrove | Ovunque | vari | `thePillSaysExplicitAsTheListsDo`, `theQueuesRowSaysWhatThePlaylistsDoes` |
| G2-41 | «Copertina» accesa con la coda aperta (e toccarla non faceva niente) | Nessuna scheda accesa; «Copertina» riporta alla copertina | `P/PlayerPanel.kt` | `noTabIsLitOverAQueueAndTheCoverComesBackWithOnePress` |
| G2-42 | «Info» tagliata al 200%, e su un telefono da 360 dp anche al 100% | Si misurano le parole: misura grande, poi quella di serie, poi solo icone | come sopra | `theThreeTabsFitEveryPhone` (320, 360, 412 dp; 100–200%) |
| Info → Crediti | La lente resta su «Artista» coi crediti aperti | Segue la scelta, vedi sotto | `U/components/LensAwake.kt` | `theLensOfTheInfoTabsEndsOverTheCreditsByDay`, `…ByNight` (cadute prima) |
| G2-43 | Margini diversi nella colonna del tablet | Titolo, barra e icone esterne sulla stessa linea; coda larga come la lastra | `P/PlayerScreen.kt` | `tablet-*` |
| G2-44 | L'artista senza azione per TalkBack sul telefono | Come sul tablet | come sopra | `theArtistsLineSaysWhereItLeadsOnAPhoneToo` |
| G2-45 | «Chiudi la Jam» senza conferma | Rosso e con conferma; «Esci» resta diretto | `P/JamSection.kt` | dal codice |
| G2-46 | La coda del tablet tornava in cima da sola | Solo al cambio brano | `P/PanelExtension.kt` | `theTabletsQueueGoesHomeWithTheSongAndNotWithTheClock` |
| G2-47 | Un fascio dell'aura saltava ogni minuto | Giri interi | `P/CoverAura.kt` | `theBeamsOfTheAuraComeBackToWhereTheyStarted` |
| G2-52 | Sette rifiniture | Numeri con la virgola, posizione remota mai oltre la fine, mini piegato a 12 sp, stato del brano in coda per TalkBack, «Segui il brano» su vetro, traduzione che si apre, ritaglio della fotocamera rispettato | vari | `followersAreCountedInTheReadersLanguage`, `aSongPlayingElsewhereNeverGoesPastItsEnd` |

**B-07, perché con qualunque pannello.** Sopra il testo ripete la riga già accesa. Sopra una lista è una lastra in più
fra la lista e i comandi, e toglie una riga alla coda che hai appena aperto. «Solo se non c'è posto» vorrebbe dire vederlo
su un telefono e non su un altro, o perderlo ingrandendo le lettere: nessuno capirebbe la regola. È anche quello che fa
il tablet (G2-15).

**B-13, che cosa succedeva davvero.** Le lettere non uscivano dal vetro: il vetro le taglia. Si vedeva una riga mozzata
per circa un quinto di secondo.

**Info → Crediti non era un fotogramma.** L'ho rifatto nelle stesse condizioni (412 dp, densità 2, italiano): la lente
resta su «Artista» anche dopo secondi. È un difetto dell'engine: la lente legge la posizione iniziale da un campo che
Compose non osserva, e se ne accorge solo quando cambia di **larghezza**. «Artista» e «Crediti», a quella densità, sono
larghe uguali al pixel; in inglese, al 200% e sul tablet no. Con un pixel di differenza la lente parte in ritardo e
salta. Rimedio nell'app: `LensAwake`, attorno ai due soli usi delle schede di vetro. Richiesta 6.

## 4. Il cuore (G2-24)

| Gesto | Brano senza «Mi piace» | Brano che ce l'ha |
|---|---|---|
| Tocco | Lo mette, subito | Apre le playlist |
| Tenere premuto | Apre le playlist | Apre le playlist |

- Il cuore si riempie sotto il dito (`P/PendingLikes.kt`). Finché non c'è la risposta l'auto e l'orologio non vedono
  niente. Poi dice sempre la verità:
  - Spotify l'ha preso: resta pieno, anche se la rete cade un attimo dopo;
  - non l'ha preso, o non c'era rete: si svuota e compare «Notturno sul lago: «Mi piace» non salvato. Riprova.»;
  - la rete è caduta mentre partiva, e nessuno sa com'è finita: si svuota, l'app dice che ricontrolla quando torna la
    rete, e lo fa, anche se intanto l'hai chiusa (alla prossima apertura). Se era passato il cuore si riempie da solo; se
    no lo dice allora;
  - intanto è cambiato l'account: silenzio, il brano era dell'altro.
- Il segno di spunta non c'è più: un brano che sta solo in una playlist ha il cuore vuoto **nel colore**, e TalkBack dice
  «Già in una playlist». Un tocco su una spunta che mette un cuore non si sarebbe capito.
- Un file del telefono non può avere «Mi piace»: lì il cuore apre le playlist, come prima.
- TalkBack dice il nome («Mi piace» o «Brani che ti piacciono») e che cosa fanno tocco e pressione lunga.
- Prove: `HeartTest`, che passa da `MainViewModel.like`; `PendingLikesTest`; in `Lettore2112PlayerTest` i quattro casi, su
  telefono e tablet.

## 5. La coda

- **G2-21.** Riordino e maniglia dell'engine R39 (`fluidReorderable`, `fluidReorderHandle`). Il lettore riceve **un solo
  spostamento**, quando la riga si posa: prima ne partiva uno per ogni riga passata, anche verso un altro dispositivo.
  Se intanto un brano finisce o viene tolto dal PC, la riga in mano tiene i suoi vicini (`P/QueueOrder.kt`); se è lei a
  iniziare a suonare si lascia e basta. Due copie dello stesso brano si possono scambiare. Niente finisce sopra il brano
  in corso, e il brano in corso non si sposta. Prove: `QueueOrderTest` (i casi della vecchia `QueueDragTest`, più i nuovi),
  `aRowIsLiftedByItsHandleAndTheQueueHearsOfOneMove`, `PlaybackCoherenceTest`.
- **G2-22.** La riga è `U/components/TrackRow.kt`, copiata da quella delle playlist: stesse misure, grassetto, sfondo
  leggero e onda sul brano in corso.

**Per chi porta la riga nelle altre pagine.** `TrackRow` ha tre posti pronti:
- `actions`: le voci del menu di pressione lunga. `QueueList` le riceve con `actions = { brano -> … }`. **Nella coda
  non è ancora collegato**: tenere premuto non fa niente, lo collega un altro lotto;
- `unavailable`: senza rete e non sul telefono. La riga si sbiadisce, non parte e TalkBack lo dice;
- `trailing`: la fine della riga, che riceve `openMenu`: è il gesto del «…».

`PlaylistScreen.kt` ha ancora la sua `TrackRow` privata e il suo `DownloadMark`: vanno tolti quando la pagina passa a
quella comune.

## 6. Il widget

| Voce | Prima | Adesso | Prova |
|---|---|---|---|
| G2-5 | Parte ascoltata invisibile (1,00–1,17:1) | Inchiostro del titolo, almeno 3:1; il resto è lo stesso inchiostro a un terzo | `thePlayedPartOfTheBarIsSeenOnAnyCover` |
| G2-6 | Barra e tempo fermi | Tempo con l'orologio di sistema; barra ogni 20 secondi a schermo acceso e dopo ogni spostamento | `theClockCountsWithTheSong` |
| G2-11 | Vuoto dopo il riavvio, Play spento | Ultimo brano della coda salvata, Play acceso; sparisce uscendo dall'account | `theLastSongIsKeptWithItsPlay` |
| G2-29 | Anteprima crema con titolo quasi bianco | Anteprima vera, chiara e scura | `thePreviewIsReadByDay`, `…ByNight` |
| G2-30, F-29 | Ingranaggio che apre l'app | Tolto | `theLargeCardHasNoGear` |
| G2-31 | Tasti spenti uguali a quelli accesi | Al 38%; «precedente» sempre acceso, sul primo brano lo fa ripartire | `aButtonThatDoesNothingLooksIt`, `previousOnTheFirstSongStartsItOver` |
| G2-48 | Angoli da 15 a 56 dp | Quelli di sistema (da Android 12), 24 prima | `theCornerIsTheSystems` |
| G2-49 | Nessuna risposta al dito | La scheda risponde ovunque; i tasti da Android 12. Su Android 8–11 il colore del tasto prende il posto del fondo che risponderebbe: accettato | `theCardAnswersAPress` |
| G2-50 | Lingua del telefono sotto Android 13 | Lingua scelta nell'app, anche nelle notifiche dei download e dell'accesso; il widget cambia subito | `DownloadNotificationLanguageTest` |
| G2-51 | Tre famiglie di icone, viola estraneo | Phosphor nel widget e nelle scorciatoie, viola Iris `#504CC7` | immagini `widget-v2` |

- Il tempo si legge ora «01:01 / 03:02»: è il formato dell'orologio di sistema.
- «Aggiorna» e «Apri» restano: «Apri» ripete il tocco sulla scheda, ma è l'unico tasto che lo dice.
- In `PlaybackService` il widget ha il suo ascoltatore, `WidgetNews`: si aggiorna a ogni salto di posizione, non solo
  agli spostamenti fatti qui. Che il widget segua il motore giusto (G2-4) è
  nel ramo `t3/fluidify-riproduzione-21-12`.

## 7. Notifiche

- **Seconda azione: Ripeti** (decisione di Alessio del 21/12, che sostituisce i rimedi di G2-25 e G2-26). La notifica ha
  Casuale e Ripeti, la stessa coppia dell'auto. `radioInsteadOfRepeat` non serviva più ed è tolto.
  - Ripeti ha tre icone e tre nomi: «Ripeti: Spento», «Ripeti: Tutti i brani», «Ripeti: Questo brano».
  - `CMD_RADIO` resta un comando della sessione. L'orologio non lo usa: chiama `startRadio` direttamente.
  - Prove: `Lettore2112NotificationTest`.
  - **Unire con `t3/fluidify-riproduzione-21-12` (visto a `13ac933c`).** I conflitti che riguardano questo ramo sono
    **due**, `PlaybackService.kt` e `DisplayedPlaybackQueue.kt`. Istruzioni dei due revisori B:
    1. **`DisplayedPlaybackQueue.move`: servono i due controlli insieme**, quello di qua (B-1) e quello di là (Soloist
       scollegato):
       ```kotlin
       if (!isCurrent() || entries.none { it.index == from && !it.isCurrent } ||
           entries.none { it.index == to && !it.isCurrent } || videoOwner == null && refusesEdits()) return
       ```
    2. **`WidgetNews` resta**, e si collega in `attachAirPodsPlayer`, a ogni lettore che si attacca: è la classe che
       `aPlaceChosenElsewhereReachesTheCard` prova. Toglierla solo dal servizio lascerebbe verde una prova che non
       controlla più niente. Si toglie il `player.addListener(WidgetNews…)` di `onCreate`.
    3. **Aggiornamento forzato:** posizione cambiata per **ogni** motivo, brano cambiato e **lettore cambiato** saltano il
       confronto con `widgetKey`, perché la posizione non è in quell'elenco. La durata entra in `widgetKey`.
    4. In `redrawButtons`: `live.setMediaButtonPreferences(tree.layoutFor(player))`, senza il ciclo sui controller:
       `radioInsteadOfRepeat` non esiste più. Lo stesso nella riga che ascolta `language.spoken` (N-7). Aggiornare il
       commento, che parla ancora di due coppie.
    5. In `onTaskRemoved` e in `onDestroy` dire al widget che la musica è ferma **prima** di staccare l'ascoltatore.
    6. **B-20:** leggere `NetworkWait.waiting` non basta, perché quando l'attesa comincia o finisce nessuno ridisegna il
       widget. Si aggiorna dove il servizio ascolta già `NetworkWait.missing` per la notifica (riga 1631 di là), e lo
       stato entra in `widgetKey`. Le attese sono due: `NETWORK` («In attesa della rete») e `SONG` («Il brano non si
       carica, riprovo»).
    7. **B-5, fine del brano:** in `followSong` (`NowPlayingWidget.kt`) fermare anche l'orologio, non solo il ciclo: oggi
       continua, «03:05 / 03:02». E l'ultima attesa dev'essere lunga quanto manca alla fine, non 20 secondi fissi.

    Da provare allora: accanto a `theWidgetFollowsSoloist`, in pausa `seekTo(90_000)` sul lettore della sessione, e il
    widget dice 90 000; `NetworkWait.set(NETWORK)`, e il widget cambia senza altri avvisi; «Ripeti: Questo brano» per due
    giri; togliere l'app dai recenti con la musica che va.

    Negli altri file (`MediaBrowseTree.kt`, `PhoneWearBridge.kt`, gli otto `strings_rete.xml`) i conflitti sono fra
    `t3/fluidify-4` e la riproduzione, non con questo ramo.
  - **Unire con `t3/fluidify-coerenza-21-12` (visto a `9a464b4a`).** Con questo ramo i conflitti nuovi sono quattro:
    - `PlaybackService.kt`: vale la coppia unica di qua (F-20), e resta `WidgetNews`. Il blocco `pushWidget` di là è
      quello vecchio;
    - `AirPodsSetupPages.kt`: servono tutte e due le righe, `actionAccent(word = true)` di qua e `toSetup` di là. Un
      `actionAccent()` senza argomento non compila più;
    - `DownloadService.kt`: `words.getString`, di qua (lingua scelta nell'app);
    - `PlaybackCoherenceTest.kt`: si tengono le prove di tutti e due.

    `MediaBrowseTree.kt`, `MainActivity.kt` e `I06MediaBrowseIngressTest.kt` danno conflitto già con la base.
  - Con `t3/fluidify-testi-21-12` ci sono solo le stringhe dell'orologio, fra la base e quel ramo.
- **G2-27.** Toccare la notifica dei download apre la Libreria sui Download (`U/downloads/DownloadsPageRequest.kt`);
  quella dell'accesso riporta all'app.

## 8. Fuori dal mio lotto, toccati per forza

| File | Perché |
|---|---|
| `U/wrapped/WrappedStories.kt`, `WrappedShare.kt` | Usano la regola unica dei colori |
| `U/SquareApp.kt` | Velo della pagina, `ModalGround` attorno ai fogli (FY-67 e G3b-05 toccano ogni pagina) |
| `U/library/LibraryScreen.kt` | Nove righe: apre i Download quando lo chiede la notifica |
| `A/playback/MediaBrowseTree.kt` | Tasti della notifica; «precedente» del widget sul primo brano |
| `A/playback/PlaybackService.kt` | Avviso di posizione cambiata; una sola coppia di tasti |

## 9. Voci non corrette, e perché

| Voce | Perché |
|---|---|
| G2-39 per i dispositivi | Il rapporto sbaglia: `DeviceList` non ha un titolo, un commento lì spiega perché (`P/DevicePicker.kt`) |
| G2-20, seconda parte | Coda, testi e pannelli interni non hanno l'anteprima del gesto Indietro: è una funzione nuova, non un difetto |
| G2-30, tasto «Apri» | Lasciato, vedi sopra |
| G2-51, icona della notifica AirPods | È in `airpods/`, fuori dal lotto |
| G2-12 in widget e notifica | Il limite col video è in `PlaybackService`, ramo della riproduzione |
| B-17, solo la barra del widget | Non funziona con le schede a più misure: capitolo 0 |
| B-4, B-5, B-20 | Dopo l'unione col ramo della riproduzione: capitolo 7 |
| N-5, scuro più scuro del nero con le copertine chiare | Dipende dalla scelta sull'aura |
| N-10, bande nette sotto Android 12 | Come sopra: con B o C quelle ombre non si vedono; con A vanno tolte lì |
| Orologio del verso nel pannello laterale aperto a tutta larghezza | Gira ancora mentre un pannello lo copre (nota ad A-21). Non si vede: costa solo lavoro |
| Cuori messi **da un altro telefono**, con «Scarica tutti i Mi piace» | Arrivano, come prima, quando l'app si apre. Quelli messi qui si scaricano subito (N-5 di B) |

**Da decidere, Alessio:** le quattro scelte alla fine del capitolo 0.

## 10. Richieste all'engine

1. **`FluidGlassTabs`: «nessuna scelta».** Se la voce passata non è fra le opzioni accende la prima, e un tocco su
   quella non fa niente. Rimedio nell'app: `TabsAtRest` in `P/PlayerPanel.kt`, da togliere quando l'engine lo sa fare.
2. **`FluidReorderState`: un `onDragEnd` con partenza e arrivo.** Oggi arriva solo la posizione passo per passo, e ogni
   app che deve mandare un comando solo si ricostruisce lo spostamento (`P/QueueOrder.kt`).
3. **`fluidReorderable`: le azioni di TalkBack ai due capi della lista** ci sono anche dove non si può andare.
4. **Una `surface` trasparente letta come colore pieno** (richiesta 1 di G2.md): corretta nell'app, ma un'altra app
   ricadrebbe nello stesso difetto. Lo stesso per `legibleFill`, che quando non trova un colore restituisce il nero.
5. **`FluidMarkdown` legge `surfaceVariant` allo stesso modo.**
6. **`FluidGlassTabs`: la lente non segue la scelta fra due schede larghe uguali.** `initialized`
   (`FluidGlassTabs.kt:877`) è un campo semplice e decide se `centerX` legge l'animazione: dev'essere uno stato. Rimedio
   nell'app: `LensAwake`.
7. **`FluidWelcomeContent.scrollFade` sfuma verso `background`** anche dentro un foglio, che è dipinto con `surface`.
   Rimedio nell'app: `ModalGround`.
8. **Un indicatore ad anello.** `FluidSpinner` ha i raggi che partono da metà: attorno a un simbolo spuntano da dietro.
9. **`fluidReorderable`: tenere ferma la lista quando cambia posto la prima riga che si vede** (`requestScrollToItem`,
   come nell'esempio di Google). Senza, trascinando verso l'alto la riga esce dallo schermo e l'engine la dà per persa.
   Vale per ogni app. Rimedio nell'app: un `SideEffect` in `QueueList`.
10. **`FluidGlassTabs`: la faccia della scheda scelta deve staccare dalla pista almeno di 1,2:1.** In scuro è un grigio
    fisso (`#636366`), e la pista ci arriva da sola con una copertina chiara. Rimedio nell'app: `TabsGround`.
11. **La croce della ricerca e dei campi di testo** resta sotto 3:1 (2,3 in chiaro, 2,6 in scuro, 2,2 in nero).
12. **`glassBackdropSource`: un livello che nasce dentro la sorgente è vuoto per un fotogramma**, se un vetro la sta
    leggendo (alfa che scende da 1, sfocatura che si accende). Con lo stesso contenuto disegnato due volte senza l'engine
    non succede. Visto nelle prove, con il disegno sia «software» sia «hardware» di Robolectric; da controllare su un
    telefono. Rimedio nell'app: `P/PictureFade.kt`. Non riguarda solo il Canvas: succederebbe anche all'aura quando si
    apre un pannello, e al titolo grande di `PlaylistScreen` appena si scorre. Se lì sul telefono non si vede, la richiesta
    cade.

## 11. Da guardare sul telefono e sul tablet

**Telefono**
1. Mini lettore in scuro con copertine diverse: barra colorata, dentro la curva.
2. «Aggiungi a playlist» dal menu di un brano, tirato in cima, in scuro.
3. Copertina bianca o crema in scuro: Home, Cerca e Libreria più scure, senza sembrare spente.
4. Un Canvas chiarissimo e uno scuro: il vetro del titolo e dei tasti; il passaggio al cambio brano non deve lampeggiare.
5. Il cuore: tocco, tocco di nuovo, tenere premuto; poi in modalità aereo (deve svuotarsi e dirlo); poi un tocco e
   subito modalità aereo, e dopo un minuto di nuovo in linea: il cuore deve tornare giusto da solo. Lo stesso chiudendo
   l'app prima di tornare in linea. Un cuore messo mentre «Brani che ti piacciono» si aggiorna.
6. La coda: portare un brano dal fondo alla cima senza alzare il dito; tenere in mano il brano successivo mentre quello in
   corso finisce; con la musica su un altro dispositivo. Con TalkBack, «Sposta su» più volte: la riga resta sullo schermo.
7. Telefono in orizzontale: lettore, coda, testi, con AirPods collegati e Soloist che suona, anche al 150%; video con
   uscita e Indietro; il foro della fotocamera. Il tasto dei dispositivi deve stare all'angolo. Schermo diviso, in
   verticale e girato: Play intero; aprire la coda e tornare ai comandi col tasto in alto.
8. Il verso cantato: la copertina deve stare ferma alle pause del testo.
9. Testo di sistema al 150% e 200%: capsula del titolo e schede.
10. Widget: barra e tempo dopo un minuto, dopo uno spostamento, dopo un riavvio; angoli accanto ad altri widget;
    selettore di giorno e di notte; tocco sulla scheda.
11. Notifica: Casuale e Ripeti, anche con Soloist, un file del telefono e il video (dopo l'unione col ramo della
    riproduzione).
12. «Soloist è pronto», la croce della ricerca, «Riprova» e la guida di Soloist (al 200%): cambiano per il tema.
13. La luce a ritmo con una copertina bianca: non passa dalla regola dei colori, perché c'è solo a tratti e attorno
    alla copertina.
14. L'aura dietro al lettore senza Canvas, con copertine di un colore solo: si devono vedere ombre lente (in scuro) o luci
    (in chiaro).
15. Info → Crediti e ritorno: la lente deve scivolare, non saltare.
16. Un brano che si carica (rete lenta): l'anello attorno a Play, nel lettore e nel mini.
17. AirPods: l'opzione scelta ha ora un fondo colorato.
18. Avanti da un brano col Canvas, anche in pausa e con la coda aperta: nessun lampo. Poi **aprire la coda sopra un
    Canvas** e scorrere col dito per cambiare brano: il filmato non deve sparire nemmeno un istante.
19. Un Canvas chiaro col vetro nuovo: i tasti devono cambiare in dissolvenza; aprire il lettore in pausa e premere Play.
20. Volume di una cassa da zero a metà e subito a zero; Jam aperta, poi un file del telefono, poi «Chiudi la Jam».
21. Copertina bianca o pastello in scuro, brano col Canvas: la pagina non deve schiarirsi prima che il filmato la copra. La
    capsula del titolo non deve scattare quando il Canvas arriva e quando finisce.
22. Copertina blu o viola in nero: nome della cassa e barra si leggono per un minuto intero.
23. La stessa copertina bianca in scuro e in nero: quale sembra più scuro? (N-5)
24. AirPods → Informazioni e Connetti con una copertina pastello, in chiaro.
25. Cambiare lingua con la musica in pausa, dall'app e dalle impostazioni del telefono: notifica e widget cambiano subito.
26. A rallentatore: iniziare a scorrere una playlist (il titolo manca per un istante?), poi aprire la coda con e senza
    Canvas (manca il fondo?). È la richiesta 12 all'engine.
27. Se c'è un Android 8–11: l'aura con una copertina chiara (N-10).
28. Fotogrammi persi 0,7, 2,4 e 7,2 secondi dopo l'inizio di un Canvas.

**Tablet**
1. Aprire e chiudere la coda: i comandi scorrono, il pannello sfuma al suo posto.
2. Video con la coda aperta: il video resta a sinistra.
3. Coda del pannello laterale lasciata a metà: resta dov'è fino al brano dopo.
4. TalkBack: cuore, righe della coda, maniglia.
5. Fine del Canvas nel pannello laterale: deve sfumare.
6. Finestra ridimensionata attorno a 360 dp di larghezza.

## 12. Prove del progetto cambiate

| Prova | Perché |
|---|---|
| `QueueDragTest` → `QueueOrderTest` | Il trascinamento fatto a mano non c'è più; gli stessi casi, sulle nuove regole |
| `PlaybackCoherenceTest.consecutiveDragCrossings…` | Il lettore riceve lo spostamento quando la riga si posa, non a ogni riga passata |
| `SaltoPlayerControlsTest`, `SaltoNarrowPhoneTest` (schede) | Dove le tre parole non stanno, le schede sono icone col nome per TalkBack: non più una striscia tagliata |
| `SceneWidgetTest`, `WidgetUtilityContrastProbe` | L'ingranaggio non c'è più: due tasti, non tre |
| `SettingsGlassTest` | Provava la pagina di prima; ora quella vera, col velo della copertina. In scuro chiede 4,3 e non 4,5: vedi N-12 |
| `ReadableColorTest` | Il colore della copertina ora è due: parole a 4,5, forme a 3 |
| `TabPlaybackTest` | L'aura chiede anche la misura della copertina |

Immagini di riferimento, in due commit a parte (`dc50f53d` e «Immagini di riferimento del lettore rifatte»). Le nove vecchie di `app/screenshots` le ho guardate una per una, prima e
dopo. Le differenze sono tutte volute, e molte vengono da prima di questo ramo: schede con le parole, cuore al posto del
«+», vetro nuovo, barra del mini colorata e non più nera. In `audio_light_mini_disabled` non c'è più la lastra attorno al
mini: senza luce la disegna la barra dell'app, che in quell'immagine non c'è (`cec3add0`). `audio_light_phone_disabled`
era già stata rifatta nel primo dei due.

`scelte-alessio/pagina-bianca.png` è rifatta sulla pagina di Cerca (`f800c89e`): prima mostrava il lettore, dove c'erano
anche le ombre della scelta sull'aura.

Le prove che ho usato solo per fare le immagini sono in
`/home/builder/verifiche-private/fluidify-revisione-app-21-12/prove-temporanee/`: `lettore-dopo/` per il lettore,
`scelte-alessio/` per le quattro scelte (`scelte.sh` prepara i numeri da cambiare in una copia del progetto).

## 13. Corse

Dalla coda condivisa della VM, il 22 dicembre, su `1609db91`: con le quattro revisioni e la base.

| Gruppo | Prove | Esito |
|---|---|---|
| Lettore, tema, cuore | 266 | passano |
| Riproduzione e notifiche | 624 | passano |
| Widget, download, accesso | 134 | passano |
| Navigazione, Home, Cerca, richieste, immagini di riferimento | 180 | passano |
| Radice dell'app, dati, orologio, aggiornamenti | 523 | passano |
| Libreria e playlist | 190 | passano |
| Impostazioni e Wrapped | 61 | passano |
| Soloist e pagine AirPods | 616 | passano |
| AirPods, esperimenti, profilo | 1054 | passano |
| Attrezzi delle prove | 24 | passano |
| `core` | 66 | passano |
| `wear-protocol` | 100 | passano |
| `wear` | 411 | passano |

Sono tutte le prove del progetto: 4249, nessuna caduta. Le immagini di riferimento, rifatte nella stessa corsa, escono
uguali a quelle nel ramo (`audio_light_phone_disabled` cambia al massimo di 5 livelli su 255: l'ho lasciata com'era).

**Rosse prima, seconda parte.** Vedi il capitolo 0: 21 prove, cadute togliendo la correzione in una copia.

**Rosse prima, prima revisione.** Le prove nuove sono girate anche sul codice di `1048c3ec`, cioè prima delle correzioni della
revisione A e del resto della B: ne cadono 30, ciascuna per il difetto che descrive. Quelle di B-1, B-2 e B-3 erano già
cadute sul codice di prima, a parte. Sei prove nuove passavano anche prima, perché guardano cose che andavano già bene e
devono restare così: `aHeartTheAccountTookStaysWithoutAWord`, `aHeartPressedWithNoConnectionSaysSo`,
`aHeartOfAnotherAccountIsNobodysBusiness`, `thePageOfALoudCoverIsUnderTheThickerVeil`,
`aWhiteClipMakesTheGlassOnItDenser` e `aGreyCoverLightsWhatIsOnInAColour`. Quest'ultima vuol dire che **A-11 non ha una
prova che cade**: la regola il colore lo dava già, erano il dispositivo attivo e il tasto Coda a non chiederglielo. L'ho
controllato sulle immagini (`telefono-coda-scuro`, `telefono-dispositivi-scuro`).

**Rosse prima, prima parte.** Sul codice di `52f60cfa` cadono sette su sette quelle del tema e sette su sette quelle di
verso, anello, video e crediti.

**Che cosa non ho provato da solo.** I commit intermedi del ramo non sono stati compilati uno per uno: le corse sono
sull'ultimo.
