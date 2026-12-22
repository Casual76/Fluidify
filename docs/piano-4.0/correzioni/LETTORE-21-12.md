# Lettore, tema, widget e notifiche: correzioni del 21 dicembre

Ramo `t3/fluidify-lettore-21-12`, da `52f60cfa`. Parte dal rapporto [`G2.md`](../revisioni/APP-21-12/G2.md), con le
voci G1-13, G3-45, F-29, G3b-05, B-07, B-12 e B-13 degli altri rapporti e le decisioni di Alessio (cuore, brano in
riproduzione, seconda azione della notifica, tinte sopra le foto).

**Stato: finito e pubblicato sul ramo.** Tutte le voci assegnate sono corrette o hanno una spiegazione (capitolo 9). Le
prove passano. Niente è stato guardato su un telefono vero: la lista è nel capitolo 11.

*Dove sono i file.* `P/` = `app/src/main/java/dev/lelonio/square/ui/player/`; `U/` = `…/ui/`; `A/` = `…/square/`.
Le immagini sono in `/home/builder/verifiche-private/fluidify-revisione-app-21-12/lettore-dopo/`, cartelle `prima/` e
`dopo/`.

## Che cosa cambia per chi usa l'app

- **Tema scuro:** la barra di avanzamento ha di nuovo il colore della copertina (era nera); il foglio «Aggiungi a
  playlist» resta scuro anche tirato in cima; su Android 8–11 il vetro è scuro e si legge.
- **Tema nero:** i riquadri si vedono (erano neri su nero).
- **Colori della copertina:** sempre leggibili, con qualunque copertina e nei tre temi.
- **Copertine chiarissime in scuro, e nerissime in chiaro:** la pagina si scurisce o si schiarisce quanto basta per
  leggere le parole piccole, anche nel lettore, dove le luci che si muovono dietro ai tasti annullavano il velo.
- **Tasti secondari** («Riprova», «Crea la chiave»): hanno una forma, nel colore dell'app.
- **Il cuore:** un tocco mette «Mi piace», subito. Se il brano ce l'ha già, o tenendo premuto, si apre la scelta delle
  playlist. Uguale su telefono e tablet.
- **La coda:** stessa riga delle playlist (durata, «E», scaricato, onda sul brano in corso). La maniglia solleva la riga
  sopra le altre e la lista scorre da sola vicino ai bordi.
- **Mentre un brano si carica:** un anello attorno a Play, non più raggi che spuntano da dietro il simbolo.
- **Il verso cantato** compare solo sulla copertina: con la coda, i dispositivi o le playlist aperte lascia il posto.
- **Telefono in orizzontale:** copertina a sinistra, comandi a destra, Play intero. Il video entra tutto nello schermo,
  si chiude con un tasto o con Indietro.
- **Tablet:** i comandi scorrono al loro posto quando si apre la coda, invece di saltare.
- **Widget:** la barra si vede su ogni copertina, il tempo scorre da solo, dopo un riavvio resta l'ultimo brano con Play
  acceso.
- **Notifica della musica:** Casuale e Ripeti, come nel lettore.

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
colore viene scritto: pagina, riquadro, superficie, copertina sotto il velo, vetro sopra.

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
- **Il velo** (`veilFloor`, `U/theme/PictureTone.kt`) guarda la zona più chiara e quella più scura della copertina (un
  quarto di lato), misurate sulla stessa miniatura da cui si prendono i colori. Se il velo di sempre basta non cambia
  niente; se no diventa più fitto quanto serve, con la stessa dissolvenza della copertina.
- **Le luci dell'aura** (`P/CoverAura.kt`) stanno sopra il velo e hanno i colori della copertina: con una copertina
  bianca riportavano la pagina a un grigio medio. Ora passano dalla stessa regola (`quietLight`): un colore che non
  regge le parole piccole si avvicina al nero, o al bianco in chiaro, quanto basta. Un colore scuro resta com'era.
- **Tinte sopra le foto, strada (c).** La stessa misura decide fra la nostra tinta e quella dell'engine
  (`denserOverPhoto`, `U/components/GlassButton.kt`), a passi piccoli e in dissolvenza. Vale dove dietro al vetro c'è
  davvero un'immagine: il Canvas nel lettore e nel pannello del tablet. Per un Canvas in movimento l'app guarda il
  filmato nove volte nei primi otto secondi e tiene gli estremi, quindi il vetro non cambia più a ogni giro. Nelle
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
| G2-19 | Canvas: velo di colpo | Velo e immagine salgono insieme, anche per i Canvas fermi | come sopra | dal codice |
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

- Il cuore si riempie sotto il dito (`P/PendingLikes.kt`). Se Spotify rifiuta si svuota e compare «“Mi piace” non salvato.
  Riprova.». Finché non c'è la risposta l'auto e l'orologio non vedono niente.
- Il segno di spunta non c'è più: un brano che sta solo in una playlist ha il cuore vuoto **nel colore**, e TalkBack dice
  «Già in una playlist». Un tocco su una spunta che mette un cuore non si sarebbe capito.
- Un file del telefono non può avere «Mi piace»: lì il cuore apre le playlist, come prima.
- TalkBack dice il nome («Mi piace» o «Brani che ti piacciono») e che cosa fanno tocco e pressione lunga.
- Prove: `PendingLikesTest`; in `Lettore2112PlayerTest` i quattro casi, su telefono e tablet.

## 5. La coda

- **G2-21.** Riordino e maniglia dell'engine R39 (`fluidReorderable`, `fluidReorderHandle`). Il lettore riceve **un solo
  spostamento**, quando la riga si posa: prima ne partiva uno per ogni riga passata, anche verso un altro dispositivo.
  Se intanto un brano finisce o viene tolto dal PC, la riga in mano tiene i suoi vicini (`P/QueueOrder.kt`). Due copie
  dello stesso brano si possono scambiare. Niente
  finisce sopra il brano in corso. Prove: `QueueOrderTest` (i casi della vecchia `QueueDragTest`),
  `aRowIsLiftedByItsHandleAndTheQueueHearsOfOneMove`, `PlaybackCoherenceTest`.
- **G2-22.** La riga è `U/components/TrackRow.kt`, copiata da quella delle playlist: stesse misure, grassetto, sfondo
  leggero e onda sul brano in corso.

**Per chi porta la riga nelle altre pagine.** `TrackRow` ha due posti pronti:
- `actions`: le voci del menu di pressione lunga. `QueueList` le riceve con `actions = { brano -> … }`;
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
| G2-49 | Nessuna risposta al dito | La scheda e i tasti rispondono | `theCardAnswersAPress` |
| G2-50 | Lingua del telefono sotto Android 13 | Lingua scelta nell'app, anche nelle notifiche dei download e dell'accesso | dal codice |
| G2-51 | Tre famiglie di icone, viola estraneo | Phosphor nel widget e nelle scorciatoie, viola Iris `#504CC7` | immagini `widget-v2` |

- Il tempo si legge ora «01:01 / 03:02»: è il formato dell'orologio di sistema.
- «Aggiorna» e «Apri» restano: «Apri» ripete il tocco sulla scheda, ma è l'unico tasto che lo dice.
- In `PlaybackService` ho aggiunto solo l'avviso quando la posizione salta. Che il widget segua il motore giusto (G2-4) è
  nel ramo `t3/fluidify-riproduzione-21-12`.

## 7. Notifiche

- **Seconda azione: Ripeti** (decisione di Alessio del 21/12, che sostituisce i rimedi di G2-25 e G2-26). La notifica ha
  Casuale e Ripeti, la stessa coppia dell'auto. `radioInsteadOfRepeat` non serviva più ed è tolto.
  - Ripeti ha tre icone e tre nomi: «Ripeti: Spento», «Ripeti: Tutti i brani», «Ripeti: Questo brano».
  - `CMD_RADIO` resta un comando della sessione. L'orologio non lo usa: chiama `startRadio` direttamente.
  - Prove: `Lettore2112NotificationTest`.
  - **Unire con `t3/fluidify-riproduzione-21-12`: un conflitto, in `PlaybackService.kt`.** Quel ramo ha spostato
    l'ascoltatore del widget e dei tasti in cima al file, legato al motore che suona (ed è giusto): si tiene il suo e si
    toglie il mio. Restano due ritocchi: `redrawButtons` diventa
    `live.setMediaButtonPreferences(tree.layoutFor(player))`, senza il ciclo sui controller, perché
    `radioInsteadOfRepeat` non esiste più; e nel suo ascoltatore va `onPositionDiscontinuity` con `pushWidget()` per i
    due motivi `SEEK`, se no il tempo del widget resta indietro dopo uno spostamento.
  - `t3/fluidify-coerenza-21-12` tocca gli stessi due punti (F-20): vale la coppia unica di questo ramo.
  - I rami di AirPods, orologio e testi si uniscono senza conflitti.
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

**Da decidere, Alessio.** Canvas quasi bianco in scuro: le parole **fuori** dal vetro (nome della playlist in alto,
minuti) restano fra 2,0 e 2,5:1. Il vetro ora si scurisce; il filmato no, perché il suo velo è leggero apposta. Si può
usare la stessa misura (`clipTone`) anche per il velo, ma quel Canvas si vedrebbe più scuro.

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

## 11. Da guardare sul telefono e sul tablet

**Telefono**
1. Mini lettore in scuro con copertine diverse: barra colorata, dentro la curva.
2. «Aggiungi a playlist» dal menu di un brano, tirato in cima, in scuro.
3. Copertina bianca o crema in scuro: Home, Cerca e Libreria più scure, senza sembrare spente.
4. Un Canvas chiarissimo e uno scuro: il vetro del titolo e dei tasti; il passaggio al cambio brano non deve lampeggiare.
5. Il cuore: tocco, tocco di nuovo, tenere premuto; poi in modalità aereo (deve svuotarsi e dirlo).
6. La coda: spostare una riga vicino ai bordi, mentre il brano finisce, e con la musica su un altro dispositivo.
7. Telefono in orizzontale: lettore, coda, testi; video con uscita e Indietro; il foro della fotocamera.
8. Il verso cantato: la copertina deve stare ferma alle pause del testo.
9. Testo di sistema al 150% e 200%: capsula del titolo e schede.
10. Widget: barra e tempo dopo un minuto, dopo uno spostamento, dopo un riavvio; angoli accanto ad altri widget;
    selettore di giorno e di notte; tocco sulla scheda.
11. Notifica: Casuale e Ripeti, anche con Soloist, un file del telefono e il video (dopo l'unione col ramo della
    riproduzione).
12. «Soloist è pronto», la croce della ricerca, «Riprova» e la guida di Soloist (al 200%): cambiano per il tema.
13. La luce a ritmo con una copertina bianca: non passa dalla regola dei colori, perché c'è solo a tratti e attorno
    alla copertina.
14. L'aura dietro al lettore senza Canvas: con copertine chiare è più scura di prima. È il prezzo delle parole
    leggibili; se sembra spenta si può accettare un contrasto più basso.
15. Info → Crediti e ritorno: la lente deve scivolare, non saltare.
16. Un brano che si carica (rete lenta): l'anello attorno a Play, nel lettore e nel mini.
17. AirPods: l'opzione scelta ha ora un fondo colorato.

**Tablet**
1. Aprire e chiudere la coda: i comandi scorrono, il pannello sfuma al suo posto.
2. Video con la coda aperta: il video resta a sinistra.
3. Coda del pannello laterale lasciata a metà: resta dov'è fino al brano dopo.
4. TalkBack: cuore, righe della coda, maniglia.

## 12. Prove del progetto cambiate

| Prova | Perché |
|---|---|
| `QueueDragTest` → `QueueOrderTest` | Il trascinamento fatto a mano non c'è più; gli stessi casi, sulle nuove regole |
| `PlaybackCoherenceTest.consecutiveDragCrossings…` | Il lettore riceve lo spostamento quando la riga si posa, non a ogni riga passata |
| `SaltoPlayerControlsTest`, `SaltoNarrowPhoneTest` (schede) | Dove le tre parole non stanno, le schede sono icone col nome per TalkBack: non più una striscia tagliata |
| `SceneWidgetTest`, `WidgetUtilityContrastProbe` | L'ingranaggio non c'è più: due tasti, non tre |

Immagini di riferimento: aggiornate `audio_light_phone_disabled` (l'aura) e `audio_light_canvas_ready` (il vetro). Le
altre nove di `app/screenshots` differiscono già da `52f60cfa`, prima di questo ramo: le ho lasciate, vanno rifatte da
chi decide lo stato di riferimento.

Le prove che ho usato solo per fare le immagini sono in
`/home/builder/verifiche-private/fluidify-revisione-app-21-12/prove-temporanee/lettore-dopo/`.

## 13. Corse

Dalla coda condivisa della VM, il 22 dicembre, sul codice del ramo.

| Gruppo | Prove | Esito |
|---|---|---|
| Lettore e tema (`ui.player`, `ui.theme`) | 214 | passano |
| Widget, riproduzione e notifiche, download, accesso (`widget`, `playback`, `download`, `auth`), più `SaltoNarrowPhoneTest` | 747 | passano |
| Navigazione, Home, Cerca, radice dell'app, immagini di riferimento | 215 | 214 passano; una, `SaltoNarrowPhoneTest`, chiedeva le schede di prima: aggiornata e passata nel gruppo sopra |
| Libreria, impostazioni, Wrapped, Soloist, playlist, AirPods | 850 | passano |

**Rosse prima.** Le prove nuove sono state fatte girare anche sul codice di `52f60cfa`: cadono sette su sette quelle del
tema e sette su sette quelle di verso, anello, video e crediti, ciascuna per il difetto che descrive.

**Che cosa non ho provato da solo.** I commit intermedi del ramo non sono stati compilati uno per uno: le corse sono
sull'ultimo.
