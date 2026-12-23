# Impostazioni, guida, AirPods e Soloist: la grafica (23 dicembre)

Ramo `t3/fluidify-impostazioni-23-12`, partito da `e08af88b`. Corregge le voci del settimo lotto di
`revisioni/APP-21-12/` per Impostazioni, Informazioni, guida iniziale, pagine AirPods e pagine di Soloist.

Percorsi: `S/` = `app/src/main/java/dev/lelonio/square/ui/settings/`, `A/` = `…/ui/airpods/`, `O/` = `…/ui/onboarding/`,
`L/` = `…/ui/soloist/`. Le immagini stanno in
`/home/builder/verifiche-private/fluidify-revisione-app-21-12/impostazioni-dopo/` (le stesse di prima in
`impostazioni-prima/`), tutte insieme in `tutte.html`. Le principali sono in
`revisioni/APP-21-12/scelte-alessio/dopo-impostazioni.png`.

## Che cosa cambia per chi usa l'app

- Le Impostazioni sono nell'ordine scelto da Alessio, con un'icona per ogni pagina.
- Ogni gruppo ha il nome scritto a 17, sulla stessa riga del titolo della pagina e del bordo del gruppo. Vale anche per
  le pagine AirPods, che per il resto sono come prima.
- Quello che si può toccare è colorato; quello che cancella è rosso e chiede. La freccia obliqua vuol dire «esci da Fluidify».
- Le spiegazioni stanno in due posti soli: sotto il nome della riga, o sotto il gruppo.
- Sul tablet le righe si fermano a 760 dp.
- Con testo grande o col telefono girato, i modi d'ascolto delle AirPods si vedono sempre.

## I pezzi comuni

`S/SettingsPieces.kt` li tiene tutti: titolo (`SettingsTitle`), nota (`SettingsNote`), gruppo (`Section`, `SectionFrame`),
azione (`ActionRow`), domanda (`AskFirst`), freccia (`LeavesArrow`), riga che si apre (`ExpandingGroup`), interruttore che
dice perché non si può usare (`ToggleRow`). Le pagine AirPods usano gli stessi, attraverso `Pane`.

`SettingsTitle` e il `SectionTitle` delle altre pagine si vedono uguali ma **non sono intercambiabili**: il primo ha 6 dp sopra
e 8 sotto, il secondo 22 e 6 e aggiunge da solo 20 dp ai lati. Per tenerne uno servono i margini come parametro; intanto
possono convivere. **I titoli a inchiostro pieno sono una scelta di Alessio (23 dicembre):** è scritto anche nel codice.

## Le voci

Prove: `Look` = `ui/settings/SettingsLookTest.kt`, `Sol` = `ui/soloist/SoloistLookTest.kt`, `S25` = `ui/airpods/S25AirPodsTest.kt`.

### Impostazioni e Informazioni

| Voce | Prima | Adesso | File | Prova o immagine |
|---|---|---|---|---|
| Ordine, M-2 | Orologio e AirPods sparsi, niente icone | Account, Riproduzione, Soloist, AirPods, App, Orologio, Informazioni, con un'icona ciascuna | `S/SettingsScreen.kt` | `Look.thePagesAreInTheOrderAlessioChose`, `radice` |
| Titoli di sezione | Maiuscolo piccolo e grigio nelle Impostazioni, altri tre modi nelle altre pagine | 17, inchiostro pieno, a 20 dp dal bordo; letti come titoli da TalkBack | `S/SettingsPieces.kt`, `A/AirPodsControlPieces.kt` | `Look.everyGroupIsNamedAtSeventeenOnTheSameMargin`, `theAirPodsPagesNameTheirGroupsTheSameWay` |
| S-3 | Informazioni cominciava dai permessi di Spotify | Versione e aggiornamenti in cima, poi crediti e licenze, permessi in fondo | `S/SettingsScreen.kt` | `Look.aboutStartsWithTheVersionAndEndsWithThePermissions` |
| G3-06 | I due riquadri degli aggiornamenti si toccavano | 20 dp, come fra tutti gli altri gruppi | `S/SettingsScreen.kt` (`engineSection`) | `Look.theTwoGroupsAboutUpdatesHaveRoomBetweenThem` |
| G3-07 | Sul tablet le righe andavano da bordo a bordo | Si fermano a 760 dp, al centro; anche la guida | `S/SettingsScreen.kt`, `O/OnboardingScreen.kt` | `Look.onATabletTheRowsStopAtTheReadingWidth`, `tablet` |
| G3-10 | «Riprova», «Rivedi la configurazione guidata» sembravano testo da leggere | Color accento; punta solo se si apre un'altra pagina, freccia obliqua se si esce dall'app | `S/SettingsPieces.kt` (`ActionRow`) | `Look.anActionIsNotWrittenLikeAnythingElse` |
| G3-11, F-30 | «Canale degli aggiornamenti» raccoglieva sei cose | Gruppi separati: l'orologio col suo nome, Aggiornamenti, Musica sull'orologio, qualità, Installazione | `S/WatchSettings.kt` | `orologio` |
| G3-12 | Spiegazioni in quattro posti con quattro margini | Sotto il nome della riga, o sotto il gruppo | `S/SettingsPieces.kt` e tutte le pagine | immagini di tutte le pagine |
| G3-26 | Qualità dei download senza linee, dentro un altro gruppo | Un gruppo suo, uguale su telefono e orologio | `S/SettingsScreen.kt`, `S/WatchSettings.kt` | `riproduzione`, `orologio` |
| G3-27 | Mancava la linea sopra «Riprova»; «Download: 3 non riusciti» | Una riga sola: «Riprova», e sotto quanti non sono riusciti | `S/SettingsScreen.kt` | `riproduzione` |
| G3-28 | TalkBack leggeva le scelte una per una | Dice «1 di 3» | `S/SettingsPieces.kt`, `A/AirPodsControlPieces.kt` | `Look.everyChoiceIsAGroup` |
| G3-30 | «Continua a suonare» e «Modalità offline» senza spiegazione, in due riquadri soli | Una riga ciascuna, nel gruppo «Comportamento» | `S/SettingsScreen.kt` | `riproduzione` |
| G3-32, G3b-07 | L'indirizzo da copiare era in un riquadro nella guida e testo nudo nelle Impostazioni, attaccato a «Copia» | Lo stesso riquadro nei due posti; tasti allineati al resto; nota grigia | `S/WebApiSetup.kt` (`AddressToCopy`) | `account`, `guida-chiave` |
| G3b-17 | Licenze più basse e non in grassetto; «Beta» spiegata due volte; titoli ripetuti | Riga alta come le altre; doppioni tolti; un titolo solo in Diagnostica | `S/SettingsPieces.kt` (`ExpandingGroup`), `S/SettingsScreen.kt`, `S/ProblemReports.kt` | `informazioni`, `diagnostica` |

### Guida iniziale

| Voce | Prima | Adesso | File | Prova o immagine |
|---|---|---|---|---|
| G3-08 | Cambiando lingua o tema la guida spariva; dopo l'accesso poteva ripartire dal passo 1 | Resta aperta sul suo passo | `O/OnboardingScreen.kt`, `ui/SquareApp.kt` | `Look.theGuideStaysOnItsPageWhenTheActivityIsMadeAgain` |
| G3-09 | Numeri fuori centro, tagliati al 200% | Al centro, e il cerchio cresce col testo | `O/OnboardingScreen.kt` | `Look.theStepNumbersAreWholeWithLargeText` |
| G3-31 | Due tasti pieni insieme; «Impostazioni AirPods» sotto ogni passo | «Avanti» resta indietro finché c'è un'altra cosa da fare; AirPods solo alla fine | `O/OnboardingScreen.kt` | `guida` |
| G3b-04 | Pallini spenti quasi invisibili (1,2:1) | Inchiostro pieno: 2,2–2,4:1. Per arrivare a 3 serve l'engine | `O/OnboardingScreen.kt` | `guida` |
| G3b-09 | Testo tagliato di netto dove scorre | Sfuma ai due bordi | `O/OnboardingScreen.kt` | `guida` |
| G3b-10 | Lingue tagliate a 26 dp dal bordo | Arrivano al bordo dello schermo | `O/OnboardingScreen.kt` | `guida-1` |
| G3b-11 | Al 200% il tasto toccava i pallini | Da 130% pallini sopra e tasto largo | `O/OnboardingScreen.kt` | `Look.withLargeTextTheDotsLeaveTheButtonItsRoom` |
| G3b-21, B-1 | Freccia Indietro diversa dalle altre pagine | La stessa, al centro del suo cerchio e nello stesso posto, anche sul tablet | `O/OnboardingScreen.kt` | `Look.theGuidesArrowIsTheOneOfEveryPage` |
| G3-33 | Pagina di fine accesso piccola e bianca anche al buio | Leggibile, e scura quando il telefono è scuro | `auth/OAuthLoopbackReceiver.kt` | `OAuthLoopbackReceiverTest` |
| G3-34 | La notifica dell'accesso non faceva niente | **Già risolta** prima di questo ramo: apre l'app | — | — |

### AirPods

| Voce | Prima | Adesso | File | Prova o immagine |
|---|---|---|---|---|
| G3-22 | «Elimina diagnostica» non era rossa e non chiedeva; nemmeno «Dimentica» era rosso nel dialogo | Rosse, e chiedono | `A/AirPodsSetupPages.kt`, `A/AirPodsMainPage.kt` | `Look.deletingTheDiagnosticsAsksFirst` |
| G3-35 | Istruzioni gialle, testo che sporgeva, valori più piccoli, una nota sopra invece che sotto | Istruzioni in tono neutro, stessi margini e stessa misura delle Impostazioni | `A/AirPodsControls.kt`, `A/AirPodsControlPieces.kt`, `A/AirPodsGesturePages.kt`, `A/host/AirPodsHostComposition.kt` | `airpods` |
| G3-46 | Telefono girato o testo al 200%: niente modi d'ascolto nel pannello rapido | Sempre in vista; girato, la batteria sta accanto ai modi | `A/AirPodsListeningModeControls.kt`, `A/AirPodsBattery.kt` | `Look.theQuickPaneShowsTheModesOnAPhoneOnItsSide`, `theQuickPaneShowsTheModesWithLargeText` |
| G3-48 | «Cancella / zione del / rumore» | Tutti e quattro i nomi restano (regola A5). Una riga finisce solo a uno spazio o con un trattino; dove il nome intero non ci sta si legge «Riduci rumore». TalkBack dice sempre quello intero | `A/AirPodsNoiseControl.kt` | `S25.aNameWithNoRoomIsSaidShorterAndNotCutInHalf`, `aLongNameBreaksWithAHyphen`, `aLongGermanNameBreaksWithAHyphen` |
| M-5 | Cursori senza valore | Il valore in percentuale accanto al nome | `A/AirPodsLiveSlider.kt` | `Look.aSliderSaysWhereItIs` |

### Soloist

| Voce | Prima | Adesso | File | Prova o immagine |
|---|---|---|---|---|
| G3-13 | Senza Wi-Fi «Inizia il collegamento» aspettava dieci minuti per niente | Dice che manca il Wi-Fi e apre le impostazioni di rete, anche se cade a collegamento avviato | `L/SoloistLocalNetwork.kt`, `L/SoloistGuideSheet.kt` | `Sol.onlyANetworkSharedWithOtherDevicesWillDo`, `withoutWiFiTheLastStepAsksForIt` |
| G3-24 | «Scarica» di vetro, «Inizia il collegamento» pieno; niente percentuale | Tutti e due pieni, e il primo dice «Scaricamento 40%» (di cinque in cinque) con l'anello che si riempie | `soloist/…/Soloist.kt` (`downloaded`), `L/SoloistSetup.kt`, `L/SoloistGuideSheet.kt` | `Sol.theDownloadSaysHowFarItIs` |
| G3-25 | «Lossless: No» prima di averlo letto; un riquadro vuoto | «…» finché non si sa; niente riquadro se non c'è niente da fare | `S/SoloistSettings.kt` | `Sol.untilItIsReadThePageSaysNothingOfSoloist` |
| G3b-19 | «Più tardi» sotto il bordo sul tablet e col testo grande | Nel piede del foglio, sempre in vista; col telefono girato in alto a destra, così il passo ha il suo posto | `L/SoloistGuideSheet.kt` | `Sol.laterIsInSightOnATabletOnItsSide`, `laterIsInSightWithLargeText`, `onAPhoneOnItsSideTheStepHasItsRoom` |
| M-6 | Nessun segno dopo aver copiato il registro | «Copiato» per due secondi e mezzo | `S/SoloistSettings.kt` | `soloist` |

## Che cosa resta, e perché

- **G3b-04, i pallini a 3:1.** Il 35% dei pallini spenti è fisso nell'engine.

## Fuori dai confini, dichiarato

- `ui/SquareApp.kt`: una riga, `showTutorial` in `rememberSaveable`. Senza, G3-08 non si può correggere.
- `auth/OAuthLoopbackReceiver.kt`: solo l'aspetto della pagina (G3-33).

## Da sapere

- Nella guida di Soloist, tirare giù il foglio o premere Indietro al primo passo vale come «Più tardi». Con qualcosa di
  scritto e non salvato nel campo della chiave il foglio resta fermo: si esce solo con «Più tardi».
- Nelle pagine AirPods la nota «Usa una sola app alla volta» resta **prima** della scelta della coppia: è una regola già
  provata da `AirPodsOnboardingModalTest`.
- In `AirPodsGlassScreenshots`, `S25AirPodsTest` e le altre prove AirPods nessuna regola vecchia è stata tolta. In
  `S25AirPodsTest` il nome tedesco al 200% ora può essere anche quello breve: prima la prova passava con «Geräusc / hunterdr /
  ückung».

## Richieste al Fluid Engine

1. `FluidPagerDots`: pallini spenti più forti del 35% fisso, o un parametro (servono 3:1).
2. `FluidDisclosureGroup`: riga alta come le altre (oggi 44 dp) e nome in grassetto. Nell'app c'è `ExpandingGroup` al suo posto.
3. `FluidToggleRow` spenta: sfuma anche il motivo per cui è spenta. Dovrebbe restare leggibile.
4. `FluidWelcomeSheet`: un posto per il secondo tasto («Più tardi») nel piede. Nell'app il foglio è composto a mano.
5. `fluidUpdateSection` e `fluidLicensesSection`: titolo e spazi scelti da chi le usa; presumono 14 dp fra le voci della lista.
6. Licenze e «Cerca aggiornamenti»: hanno la punta di «apre una pagina» anche quando portano fuori dall'app.
7. `FluidDiagnosticsDataPage`: due titoli uno sull'altro, in maiuscoletto, riquadri senza bordo e nota rientrata di 4 dp. Da
   spingere: vale anche per il gruppo della diagnostica in Informazioni.
8. `FluidGlassSheet`: `held` pubblico (c'è già, interno) per tenere fermo il foglio.

## Il secondo giro, dopo la revisione

Revisione: `REV-IMPOSTAZIONI.md`. Dentro c'è già `t3/fluidify-4`.

| Punto | Adesso | Prova |
|---|---|---|
| B-1 freccia della guida | Al centro (`ArrowBackIosNew`), 46 dp, al bordo della finestra come nelle altre pagine | `Look.theGuidesArrowIsTheOneOfEveryPage` |
| B-2 larghezza | 760 dp per Impostazioni, AirPods e guida: un pezzo solo, `settingsColumn` | `Look.theAirPodsPagesAndTheGuideAreInTheSameColumn` |
| B-3 «Più tardi», telefono girato | Ha un fondo suo: quello che scorre ci passa sotto | `Sol.whatScrollsGoesUnderLater` |
| B-4 lingue sul tablet | Tutte intere; il margine si misura dalla finestra | `Look.onATabletEveryLanguageIsWhole` |
| M-1 nomi dei modi | Vanno a capo solo a uno spazio o con un trattino, in otto lingue e a 130, 150 e 200% | `S25.aLong…NameBreaksWithAHyphen` (8) |
| M-2 pannello girato, testo grande | Pannello più largo; da 130% niente figure, restano le percentuali; nomi su due righe al massimo | `Look.onItsSideWithLargeTextNothingIsCut`, `onItsSideInGermanNothingIsCut` |
| M-3 rosso delle AirPods | Gli stessi colori delle Impostazioni (`settingsColors`) | `Look.forgettingTheAirPodsIsARedRow` |
| M-4 chiave scritta | Il foglio non segue il dito finché c'è qualcosa di non salvato | `Sol.aKeyBeingWrittenHoldsTheSheet` |
| M-5 | Il sito di Spotify è una riga sola, con un nome solo, nei due posti; «Apri impostazioni Bluetooth» colorata con la freccia obliqua; la nota di un menu spento resta leggibile; niente più tasto rientrato al 200%; Wi-Fi che cade dopo | `Sol.withoutWiFiTheLastStepAsksForIt` per l'ultima |
| Titolo delle pagine AirPods | Grande a sinistra, sale nella barra scorrendo, come nelle Impostazioni. La struttura è la stessa | `S25.everyInnerPageStartsBelowTheBarOnS25` |
| Menu AirPods | Valore a destra; sotto il nome col testo grande | immagini |
| Titoli dentro i riquadri | Uno stile solo (`PaneTitle`) | immagini |
| «Dimentica» e «Scollega» | Righe; la prima rossa, e chiede | `Look.forgettingTheAirPodsIsARedRow` |
| Qualità dei download | «Alta, Media, Bassa» anche per l'orologio (320, 160, 96) | immagini |
| «Copia» nella guida | Senza capsula bianca, come nelle Impostazioni | immagini |
| Licenze di Soloist al 200% | Il testo è intero, non finisce più con «…» | immagini |
| Guida riaperta dalle Impostazioni | Provata sull'app intera | `TutorialKeptTest` |
| Ordine con Soloist | Terzo, fra Riproduzione e AirPods | `Look.soloistsPageIsThirdWhereThereIsOne` |

**Restano fra le richieste all'engine:** Dati di diagnostica (7), che è la pagina che sembra più di un'altra mano, e un modo
pubblico di tenere fermo un foglio (8): oggi l'app lo fa prendendo per sé il gesto.

**Testi rimasti senza uso:** `onboarding_open_dashboard` e `kbps_value`. Non li ho tolti.

## Che cosa guardare

**Sul telefono**
1. Guida di Soloist: scrivi qualcosa nel campo della chiave e tira giù il foglio. Deve restare fermo.
2. Guida di Soloist, secondo passo: la percentuale mentre scarica.
3. Guida di Soloist, terzo passo: spegni il Wi-Fi prima di iniziare, poi un'altra volta dopo.
4. Pagine AirPods: il titolo grande che sale nella barra scorrendo.
5. Pannello rapido AirPods girato, col testo normale e grande.
6. Impostazioni › Rivedi la configurazione guidata: al primo passo cambia lingua. La guida deve restare aperta.

**Sul tablet**
1. Impostazioni › AirPods in orizzontale: la colonna non si sposta.
2. Guida, primo passo: tutte le lingue in fila, intere.

**Non visto in nessuna immagine:** l'avviso del Wi-Fi che manca, al terzo passo di Soloist (nelle prove la rete c'è sempre: è
provata solo la regola che la riconosce), e «Riprova» sotto i download non riusciti.

## Le corse

Java 21, coda condivisa, a pezzi. «Con» e «senza» vuol dire con e senza Soloist nella versione.

| Prove | Con | Senza |
|---|---|---|
| Impostazioni, guida, Soloist, accesso, `TutorialKeptTest` | 141, tutte passate | 141: 140 passate, 1 saltata |
| `ui/airpods/host`, `S25AirPodsTest` e le pagine che usano le AirPods | 213, tutte passate | 213, tutte passate |
| Pagine AirPods (`ui/airpods/AirPods*`) | 336, tutte passate | 336, tutte passate |
| `AirPodsGlassScreenshots` | 111, tutte passate | 111, tutte passate |
| **In tutto** | **801** | **801** |
| `checkReleaseManifestComponents`, `SoloistDownloadTest` | – | passati |

Quella saltata è l'ordine con Soloist: senza Soloist nella versione la pagina non c'è. Non è la suite di tutta l'app: sono le
prove di queste pagine e di quelle che le usano, dopo l'unione con `t3/fluidify-4` (`15ae404f`).

**Corse rosse.** Primo giro: le 15 prove di `SettingsLookTest` cadono sul codice di partenza `e08af88b`; quelle di Soloist, S25 e
della pagina di accesso cadono rimettendo il comportamento vecchio. Secondo giro: con i difetti rimessi tutti insieme cadono 19
prove, ognuna per il suo: freccia, colonna, lingue, ordine con Soloist, `showTutorial`, avviso del Wi-Fi, percentuale, chiave
scritta, «Più tardi», rosso, nomi in otto lingue, pannello girato.

La prova che ha disegnato le immagini non è nel ramo: sta in
`/home/builder/verifiche-private/fluidify-revisione-app-21-12/prove-temporanee/Impostazioni2312Shots.kt`.
