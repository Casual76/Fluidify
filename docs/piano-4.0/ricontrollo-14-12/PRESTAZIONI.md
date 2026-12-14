# Prestazioni dei menu: dove scattano, perché, cosa fare

Ricontrollo del 14 dicembre 2026 · codice `9b492041` (ramo `t3/fluidify-4`, engine R36.1 `e0466b46`) · sola lettura, nessuna build, nessun dispositivo.
Autore: Sonnet 5.5 (xhigh). Fonti: il codice dell'app e dell'engine in questa cartella, il dossier dell'engine sul Galaxy S25 (`D:\fluid-engine-archivio\movimento-s25-r371-20261212\player\RAPPORTO.md` e `GALLERIA.md`), `ESITI-TAB-AC.md`, `PROVE-NOTTE-TAB-5-12.md`.

**Come leggere questo rapporto.** Ogni causa porta un'etichetta:

- **[misurato]** c'è un numero del dossier dell'engine.
- **[codice]** lo vedo scritto nel codice. Non so ancora quanto pesa.
- **[ipotesi]** è plausibile ma non l'ho potuto controllare. Va misurato prima di toccare qualcosa.

Non ho misurato niente io. Dove scrivo «probabile» è un'opinione fondata sul codice, non un fatto.

---

## 1. Riassunto

1. **Il caso che hai segnalato è reale e misurato.** Il menu rapido delle cuffie nel lettore, sul Galaxy S25, ha il fotogramma peggiore a 86,7 ms alla prima apertura e a circa 50 ms nelle riaperture. Un fotogramma sano dura 8–17 ms.
2. **Dove va il tempo** (mediane del fotogramma peggiore, dal dossier): circa 28 ms a ricostruire la descrizione dello schermo («ricomposizione»), circa 22 ms a registrare il disegno, circa 22 ms a inviare i comandi alla GPU. La misura delle posizioni pesa poco (1,6 ms). Non vanno sommati: si sovrappongono.
3. **Una causa lato app che il banco di prova dell'engine non può vedere.** Lo stato «menu cuffie aperto» è letto dentro la funzione radice `SquareApp`, che è lunga 3.200 righe. Aprirlo la fa rieseguire quasi tutta e l'oggetto passato ai figli è nuovo a ogni giro, quindi i figli non possono saltare il lavoro. È la stessa trappola già corretta per `pillBounds` (commento a `SquareApp.kt:688`).
4. **Lo stesso schema c'è in quasi tutti i menu:** foglio brano, foglio playlist, brano condiviso, amici, «aggiungi a playlist», avvisi di rinomina ed elimina. I loro stati stanno nella radice (`SquareApp.kt:569-584`) e li legge la radice.
5. **Lato engine:** il vetro del lettore intero viene registrato solo quando il menu è già aperto (`SquareApp.kt:2732`), e la prima volta il driver grafico compila programmi (61 ms in un solo fotogramma nella galleria). Qui l'app può fare poco. Sono le richieste FY-65…FY-69 del §4.
6. **Menu ad alto rischio: tre.** Cuffie (rapido), impostazioni cuffie aperte dal lettore, «aggiungi a playlist» con molte playlist. Sette medi. Gli altri sono bassi (§2).
7. **«Velocità ed effetti» non esiste più come menu.** Resta solo codice morto (`SquareApp.kt:502-516`).
8. **Profilo di avvio:** c'è, ma copre solo il codice dell'app. Non copre l'engine (vetro, popover, fogli, menu), che è proprio ciò che si compila al primo menu. **Test di prestazione: zero.** Nessun macrobenchmark, nessun marcatore di traccia nei menu, nessun contatore di ricomposizioni.
9. **12 correzioni nell'app** (§3). Si parte dagli strumenti di misura (P0), poi dal menu cuffie senza radice (P1) e dal profilo di avvio (P2). Sono tutte piccole; la più delicata è P1.
10. **Piano di misura** (§5): Galaxy S25 con il banco dell'engine esteso alla radice, e Tab S9 con l'app vera. Circa 470 aperture, 2–3 ore di finestra, soglie di partenza proposte.

---

## 2. I menu dell'app, il rischio e le cause

Rischio = quanto è probabile che lo scatto si senta: **ALTO**, **MEDIO**, **BASSO**. «Di chi» dice dove sta la correzione: **App**, **Engine**, **Misura** (prima va misurato).

Cartelle dei file: salvo diversa indicazione, `app/src/main/java/dev/lelonio/square/ui/`. Le sigle `Eng:` indicano `engine/engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/fluid/`.

### 2.1 Nel lettore

| # | Menu | Rischio | Cause probabili (file:riga) | Di chi |
|---|---|---|---|---|
| 1 | **Cuffie, menu rapido** (`AirPodsQuickOverlay`, aperto dalla capsula) | **ALTO** [misurato: 86,7 ms prima apertura, ~50 ms riaperture] | **a)** La radice legge lo stato del menu: `rememberAirPodsHostBinding()` è chiamata dentro `SquareApp` (`SquareApp.kt:640`), legge `quick`, `origin` e `host.state` (`airpods/host/AirPodsHostComposition.kt:64-66`) e a ogni giro crea oggetti nuovi (`:133-141`). [codice] Il banco dell'engine non include la radice (RAPPORTO.md, riga 11), quindi questo costo si somma ai suoi numeri. <br>**b)** Il vetro del lettore intero si aggancia solo con il menu già aperto (`SquareApp.kt:2732-2733`); la stessa riga legge `modalHost.isOnScreen`, che guarda ogni voce registrata (`Eng:FluidGlassModalHost.kt:164`). [misurato: variante A del dossier; la variante B, vetro sempre pronto, non basta: 70,8 ms] <br>**c)** Tutto il contenuto si compone nel primo fotogramma: scheda, batteria, selettore, bottone (`airpods/AirPodsListeningModeControls.kt:50-96`). [codice] <br>**d)** Selettore delle modalità: una `BoxWithConstraints`, che compone dentro la fase di misura (`airpods/AirPodsNoiseControl.kt:115`), testo misurato a ogni ricomposizione senza `remember` (`:121`, `:266-268`) e `onRequest` chiamato fino a 5 volte (`:153`, `:203`). [codice, piccolo] <br>**e)** Riga della batteria: `height(IntrinsicSize.Min)`, `FlowRow` e `width(IntrinsicSize.Max)` obbligano a misurare due volte (`airpods/AirPodsBattery.kt:268`, `:190`, `:195`). [codice, piccolo: nel dossier la misura è 1,6 ms] <br>**f)** Le immagini PNG si decodificano durante la composizione (`airpods/AirPodsBattery.kt:106`): due decodifiche da 1,4 e 1,9 ms in traccia. [misurato, piccolo] <br>**g)** Ogni aggiornamento delle cuffie produce uno stato sempre diverso, perché contiene l'ora (`nowMs`, `airpods/host/AirPodsHost.kt:106`), e il refresh chiama Bluetooth e Impostazioni sul thread principale (`:99-125`). Può cadere un picco a caso durante l'animazione. [codice, ipotesi sull'effetto] | a, c–g: **App**. b: **App + Engine** |
| 2 | **Capsula delle cuffie** (il bottone che apre il menu, nel lettore e in Home) | BASSO–MEDIO | Legge l'intero `binding.state` e si ricompone a ogni aggiornamento (`airpods/AirPodsDeviceHeader.kt:77-129`). Scrive uno stato a ogni spostamento (`:107`), ma lo legge solo al tocco: costo piccolo. È vetro permanente (`FluidFloatingCapsule`, Eng). In Home ne esiste una seconda copia (`home/HomeScreen.kt:887`). | App |
| 3 | **Tutte le impostazioni cuffie, aperte dal lettore** (`AirPodsPlayerSettingsOverlay`) | **ALTO** [ipotesi] | A ogni apertura crea un host di modali nuovo, un host di menu nuovo e una registrazione di vetro propria (`airpods/AirPodsPlayerSettingsOverlay.kt:30-48`), poi compone tutta la pagina in una volta: `Column` con `verticalScroll` (`airpods/AirPodsControls.kt:111`). **Non si può renderla pigra:** i test cercano i nodi con `performScrollTo` e il loro ordine (vedi la nota sul contratto dei test, in memoria di progetto). | App (struttura), Misura |
| 4 | **Coda** | MEDIO | Cambiare pannello cambia `panel`, letto nel corpo di `PlayerScreen` (`player/PlayerScreen.kt:334`, `:491`): il lettore intero si ricompone. Ogni riga ha un suo vetro (`player/PlayerPanel.kt:407`, `:652-672`) e `animateItem` (`:393`): circa 7 vetri nel primo fotogramma. **Buono:** lista pigra con chiavi stabili (`:364`) e copertine con dimensione (`decodeSize`). | Misura |
| 5 | **Testi** | BASSO–MEDIO | La lista non ha `key` (`player/LyricsView.kt:210`); va bene perché l'indice è stabile. La posizione è passata come `State` (`:78`): corretto. La traduzione arriva dopo l'apertura e cambia le righe mentre il pannello anima (`player/PlayerScreen.kt:2533-2550`). | App |
| 6 | **Dispositivi** (e Informazioni/Crediti) | BASSO–MEDIO | Aprendo, parte `openDevices()` e quindi la rete (`MainViewModel.kt:527-529`, `SquareApp.kt:2982`): la lista passa da «rotella» a «elenco» in pieno movimento. Colonna con scorrimento e `forEach` (`player/DevicePicker.kt:136-165`): pochi elementi, va bene. `JamSection()` (`:196`) legge quattro flussi e avvia un ciclo solo se Soloist o Jam sono attivi (`player/JamSection.kt:66-83`). Informazioni: chiede artista e crediti alla rete all'apertura (`player/PlayerScreen.kt:386-399`). | App |
| 7 | **Aggiungi a playlist** (foglio globale e pannello del lettore) | **ALTO** con molte playlist [codice] | `Column(verticalScroll) { shown.forEach { PlaylistRow } }` compone **tutte** le righe e tutte le copertine all'apertura (`player/AddToPlaylistSheet.kt:181-184`). Costo proporzionale al numero di playlist. Nel lettore sta dentro un secondo scorrimento (`player/PlayerScreen.kt:1091`). Lo stato è letto nella radice (`SquareApp.kt:559`, `:3384-3385`). | App |
| 8 | **Velocità ed effetti** | — | **Non esiste più come menu.** Resta `setPlaybackParameters`, mai usata (`SquareApp.kt:502-516`), e il quadrante del karaoke dentro i testi (`player/KaraokeDial.kt`). | App (pulizia) |

### 2.2 Menu a pressione lunga e fogli dei brani

| # | Menu | Rischio | Cause probabili | Di chi |
|---|---|---|---|---|
| 9 | **Brano in playlist, album, artista** (menu contestuale dell'engine) | MEDIO | Per **ogni riga** si costruisce subito la lista delle azioni (`library/PlaylistScreen.kt:799`) anche se nessuno premerà. L'engine dà a ogni riga una voce nell'host, un livello grafico dedicato (`GraphicsLayer`), un'evidenziazione e un gestore del dito (`Eng:FluidContextMenu.kt:225-300`). Registrarsi costa due scansioni dell'elenco (`Eng:FluidGlassModalHost.kt:186-208`). Si sente più nello scorrimento che nell'apertura. | App + Engine, Misura |
| 10 | **Album e playlist in Libreria** (tessera e riga) | MEDIO | Come il 9. Le azioni sono costruite a ogni riga (`library/LibraryScreen.kt:545`, `:622`; il costruttore è in `SquareApp.kt:1552`). Menu in `library/LibraryScreen.kt:896-970`. | App + Engine |
| 11 | **Foglio brano** (`TrackSheet`) | MEDIO | `trackMenu` è letto nella radice (`SquareApp.kt:3246`): ogni apertura ricompone la radice. La data di uscita si chiede alla rete **dopo** l'apertura (`SquareApp.kt:3238-3243`), quindi il sottotitolo cambia mentre il foglio entra. Per il resto è leggero: copertina da 58 dp con dimensione (`components/TrackSheet.kt:72-78`). | App |
| 12 | **Foglio playlist e avvisi** (rinomina, elimina, rimozione download, scarica artista) | BASSO–MEDIO | Stessa radice: `playlistMenu` (`SquareApp.kt:3059`), `deleting`, `naming`, `downloadRemoval`, `artistDownload` (`:3114-3202`). Ogni avviso nasce e muore dentro un `x?.let { … }` letto nella radice. | App |
| 13 | **Brano condiviso** (`SharedTrackCard`) | MEDIO (GPU) | `blur(60.dp)` su un'area grande, che contiene solo un gradiente verticale (`components/SharedTrackCard.kt:95`): una sfocatura inutile, perché un gradiente liscio resta liscio. Copertina a tutta larghezza senza `decodeSize` (`:119`) e ombra da 24 dp (`:126`). I colori arrivano dopo l'apertura e **aggiungono** la sfocatura in pieno movimento (`:91-93`). Menu raro. | App |
| 14 | **Amici** | BASSO | Lista pigra con chiavi (`components/FriendsPanel.kt:112-121`). Stato letto nella radice (`SquareApp.kt:3340`). | App |

### 2.3 Libreria, Impostazioni, Soloist, Wrapped

| # | Menu | Rischio | Cause probabili | Di chi |
|---|---|---|---|---|
| 15 | **Ordinamento della Libreria** (`FluidSelect`) | BASSO | Componente dell'engine (`library/LibraryScreen.kt:808`), con host a parte (`:390`). Niente di notevole nell'app. | Engine, Misura |
| 16 | **Conferme di download** (rimuovi tutto, scelta dei download vecchi) | BASSO | `FluidAlert` (`downloads/LegacyDownloadsChoice.kt:21`, `settings/SettingsScreen.kt:1135`, `:1419`). Nella pagina delle Impostazioni lo stato ricompone solo la pagina. | App |
| 17 | **Pagine delle Impostazioni** | BASSO | È una `LazyColumn` (`settings/SettingsScreen.kt:259`): niente lavoro all'apertura. | — |
| 18 | **Foglio accesso Web API** | BASSO | `FluidSheetScaffold` semplice (`settings/I10WebApiAccess.kt:29-50`). | — |
| 19 | **Avvisi di Soloist** (impostazioni, badge) | BASSO | `settings/SoloistSettings.kt:170`, `player/SoloistBadge.kt:100`. | — |
| 20 | **Guida Soloist** (`FluidWelcomeSheet`, tre passi) | BASSO–MEDIO | L'apertura mostra uno stato vuoto e poi lo riempie da un thread secondario (`soloist/SoloistGuideSheet.kt:76-86`), con una rilettura ogni secondo. Le pagine sono memorizzate (`:121`). Buono: le preferenze di «Pronto» si leggono fuori dal thread principale (`soloist/SoloistReady.kt:92`). | App |
| 21 | **Wrapped (storie)** | MEDIO–BASSO | Schermo intero dell'engine (`wrapped/WrappedStories.kt:141-351`). All'apertura crea il lettore audio (`WrappedAudio`; scarica e prepara fuori dal thread principale, `wrapped/WrappedAudio.kt:213-235`). L'indice della storia è letto nel corpo (`:155`), quindi cambiare storia ricompone tutto. La condivisione, che disegna fuori schermo, parte solo al tocco. | Misura |
| 22 | **Aggiornamento disponibile** (`UpdatePrompt`) | BASSO | Dichiarato nella radice (`SquareApp.kt:3109`). Raro. | — |

### 2.4 La causa che attraversa tutti: i menu dichiarati nella radice

Nella funzione `SquareApp` (righe 324–3497) stanno, tra gli altri, `trackMenu`, `playlistMenu`, `sharedTrack`, `friendsOpen`, `deleting`, `naming` (`SquareApp.kt:569-584`) e l'accesso agli stati di «aggiungi a playlist» (`:559`). Sono letti dentro la grande funzione, non dentro il menu. Per come funziona Compose, cambiare uno di questi valori fa rieseguire il blocco che lo legge: parliamo di migliaia di righe, di cui il compilatore salta solo quelle con ingressi identici. Gli autori lo sanno: `pillBounds` è già stato staccato per questo motivo (`SquareApp.kt:688`).

Per il menu cuffie è peggio, per due motivi:

- `rememberAirPodsHostBinding` restituisce un valore e per questo, secondo la regola del compilatore, non può riavviarsi da sola: la lettura ricade su `SquareApp` (`AirPodsHostComposition.kt:44`, `:64-66`).
- Ricrea `AirPodsHostBinding` e `AirPodsUiBinding` a ogni giro (`:133-141`). Un oggetto nuovo non è mai uguale al vecchio, quindi ciò che lo riceve (`HomeScreen`, `PlayerScreen`, la capsula, `AirPodsHostQuick`) o lo cattura in una lambda non può essere saltato.

Il guadagno vero di questa correzione è nell'app completa e **non si vede nel banco dell'engine** (non ha la radice). Per questo il piano di misura (§5) lo misura sul Tab S9 e con un contatore di ricomposizioni.

### 2.5 Profilo di avvio e prove di prestazione: cosa c'è

| Cosa | Stato | Dove |
|---|---|---|
| Profilo di avvio (`baseline-prof.txt`) | **Esiste, 20 righe, 3 regole a caratteri jolly:** tutto `dev/lelonio/square/ui/**`, `playback/**`, `data/**`. Scritto a mano («coarse on purpose»), dell'agosto 2026. | `app/src/main/baseline-prof.txt` |
| …copre l'engine? | **No.** Né il vetro, né il popover, né i fogli, né i menu. Nel sottomodulo `engine/` non c'è nessun `baseline-prof.txt`. | |
| …copre il codice cuffie non-UI? | **No.** `dev/lelonio/square/airpods/**` (runtime, protocollo) non è nelle regole. | |
| Strumento che lo installa | C'è: `androidx.profileinstaller` | `gradle/libs.versions.toml:15`, `app/build.gradle.kts:266` |
| Modulo Macrobenchmark / generatore di profilo | **Non c'è.** | `settings.gradle.kts` |
| `profileable` nel manifest | **Non c'è** (serve ai macrobenchmark). | `app/src/main/AndroidManifest.xml` |
| JankStats, `Trace` nell'app, contatori di ricomposizione | **Non ci sono.** L'engine ha pochi marcatori (`Eng:FluidGlassContainer.kt:807-815`), nessuno per apertura e chiusura dei modali. | |
| Test di prestazione | **Zero.** Circa 370 file di test, tutti funzionali (Robolectric/Compose sul PC). I test cuffie (`AirPodsCorrectiveQuickTest`, `AirPodsUiPolishTest`…) controllano testi e tag, non tempi né ricomposizioni. Nell'engine c'è un solo benchmark, della ricerca (`FluidSearch200kBenchmark.kt`). | `app/src/test`, `app/src/testDebug` |
| Come si è misurato finora | A mano, con `adb` e `gfxinfo`, e nel dossier dell'engine (`PlayerProbe.kt`, `analisi.py`, `gruppi.py`, `runner*.ps1`: stanno in `D:\fluid-engine-archivio\…`, non nel repository). | |

Una conseguenza concreta del profilo: dopo una nuova installazione laterale il codice dell'engine gira «interpretato» finché il sistema non lo compila (anche ore dopo). Parte del divario fra prima apertura (86,7 ms) e riapertura (~50 ms) può essere questo, parte è il compilatore dei programmi grafici (§4, FY-67). Il dossier non separa le due cose.

---

## 3. Correzioni da fare nell'app

Ordinate per **guadagno atteso** (alto → basso) a parità di **rischio** (basso → alto). «Guadagno» è una stima mia; ognuna va confermata con il piano del §5.

| Pri. | Correzione | Guadagno atteso | Rischio | Sforzo |
|---|---|---|---|---|
| **P0** | **Strumenti, prima di ogni altra cosa.** (a) Marcatori `Trace` all'inizio del tocco e al primo fotogramma disegnato di ogni menu, con nome stabile (`fluidify.menu.open.<nome>`). (b) Contatori di ricomposizione, solo in build `dev`, su radice, `PlayerScreen`, `AirPodsHostQuick`, capsula. (c) `<profileable android:shell="true"/>` solo nel manifest di `dev`. (d) Rapporti del compilatore Compose (stabilità, funzioni non saltabili) una volta sola. (e) Un test sul PC, deterministico, che dice: «aprire il menu cuffie non ricompone la radice». | Nessuno da solo, ma senza questo non si dimostra niente. Il dossier lo dice: «l'istante del contatto del dito non viene registrato». | Nullo | S |
| **P1** | **Menu cuffie fuori dalla radice.** `rememberAirPodsHostBinding` restituisce un oggetto stabile con `State` dentro (`quick`, `origin`, `state` letti solo in `AirPodsHostQuick` e nella capsula, non nella radice). `dispatch` e le lambda si memorizzano. **Punto delicato:** `captured = host.stamp` (`AirPodsHostComposition.kt:132`) oggi si aggiorna solo perché la radice si ricompone a ogni cambiamento; staccando la radice il comando deve leggere il timbro **al momento del tocco**, o essere ricreato nello scope stretto. L'aspetto del menu non cambia. | **Alto nell'app vera** (probabile). Nel banco dell'engine: nessuno. | Medio-basso. Test coinvolti: `AirPodsHostNavigationTest`, `AirPodsI4AvailabilityTest`, `AirPodsI5StemHostTest`, `AirPodsCorrectiveQuickTest`. | M |
| **P2** | **Profilo di avvio completo.** Aggiungere `dev/antigravity/fluidengine/**` (almeno vetro, popover, fogli, menu, pannelli) e `dev/lelonio/square/airpods/**` alle regole. Più avanti sostituire le regole a mano con un profilo generato da un modulo Baseline Profile. | Medio sulla **prima** apertura dopo installazione/aggiornamento. Nullo sulle riaperture. | Molto basso | S |
| **P3** | **Stesso trattamento per gli altri modali della radice**, uno alla volta: foglio brano (`SquareApp.kt:3230-3330`), foglio playlist (`:3055-3105`), brano condiviso, amici, «aggiungi a playlist», avvisi. Ognuno diventa una funzione a sé che riceve uno `State` (o lo possiede) e legge il valore **dentro**. Prima il foglio brano, che è il più usato. | Medio-alto su ogni apertura (probabile) | Medio: il file ha 4.000 righe e molte variabili catturate (`scope`, `expand`, `openPlaylist`, `playSelection`) | M, a tappe |
| **P4** | **«Aggiungi a playlist» pigro.** Sostituire `Column + forEach` con una `LazyColumn` a chiavi (`player/AddToPlaylistSheet.kt:181-184`). Nel pannello del lettore va tolto il secondo scorrimento (`player/PlayerScreen.kt:1091`): una lista pigra dentro uno scorrimento senza limite di altezza dà errore. | **Alto** con 100+ playlist, nullo con poche | Medio: test `wf_i09_picker_search`, `I09CollectionSearchUiTest`, `L5CollectionBatchAddTest` | M |
| **P5** | **Meno aggiornamenti inutili dalle cuffie.** `nowMs` entra nello stato a ogni refresh e lo rende sempre diverso (`AirPodsHost.kt:106`). Fare in modo che si emetta un nuovo stato solo se cambia qualcosa che si vede (percentuali, flag, testi). La freschezza della batteria ha già una scadenza esatta (`AirPodsHostComposition.kt:121-127`): non va cambiata. | Medio: toglie i picchi a caso durante l'animazione | Medio: la freschezza (`liveBattery(component, nowMs)`) dipende da quell'ora | S–M |
| **P6** | **Selettore e riga batteria senza misure doppie.** Memorizzare le righe di etichetta (`remember` con larghezza e `fontScale`), calcolare `onRequest` una volta per modo, sostituire `BoxWithConstraints` con una misura diretta; per la batteria, riga con pesi e testo fisso, e `FlowRow` solo con font oltre 130%. **Tag e testi restano identici.** | Basso-medio (fino a pochi ms, la misura mediana è 1,6 ms) | Basso-medio: `AirPodsSelectorAccessibilityTest`, `AirPodsNoiseLabelTest`, `AirPodsFinalProductLayoutTest` | S–M |
| **P7** | **Refresh delle cuffie fuori dal thread principale.** Spostare dopo `snapshot()` tutto ciò che è Bluetooth e Impostazioni (`AirPodsHost.kt:99-125`) dentro `withContext(IO)`. `HostBluetooth` oggi usa variabili non protette (`requested`, `profile`, `:36-38`): vanno confinate a un solo thread o rese `@Volatile`. | Basso-medio (ipotesi: un po' di jank a caso) | Medio-basso | S |
| **P8** | **Azioni dei menu a pressione lunga create solo all'apertura.** `contextActions` oggi è una lista già pronta per ogni riga (`library/PlaylistScreen.kt:799`, `library/LibraryScreen.kt:545`, `:622`). Passare una lambda `() -> List<…>`, che l'engine già accetta (`Eng:FluidContextMenu.kt:225`). | Basso-medio (meno lavoro nello scorrimento) | Basso | S–M, 3 file |
| **P9** | **Brano condiviso:** togliere `blur(60.dp)` e dare `decodeSize` alla copertina (`components/SharedTrackCard.kt:95`, `:119`). Confrontare uno screenshot prima e dopo. | Basso (menu raro, ma sfocatura GPU grande) | Basso | S |
| **P10** | **Immagini delle cuffie già pronte.** Tenere i bitmap in una piccola cache a livello di host: oggi ogni composizione ridecodifica (`airpods/AirPodsBattery.kt:106`). | Basso (≤ 3 ms, misurati) | Basso | S |
| **P11** | **Coda:** misurare prima i 7 vetri per riga (`player/PlayerPanel.kt:407`). Se pesano, ridurre a una sola superficie per le righe che non si muovono. | Da misurare | Medio (aspetto) | — |
| **P12** | **Pulizia:** eliminare il codice morto di velocità/effetti (`SquareApp.kt:502-516`). | Trascurabile | Basso | S |

**Ordine di lavoro consigliato:** P0 → misura di base → P1 → misura → P2 → misura → P3 (foglio brano) → P4 → il resto. Una correzione alla volta, ognuna con la sua misura, come ha fatto l'engine con A, B e D.

**Cosa non conviene fare:**

- **Tenere sempre pronto il vetro del lettore** (variante B) come correzione dell'app: nel dossier non migliora la prima apertura (70,8 contro 86,7 ms) e il costo a riposo, con la musica in riproduzione, non è misurato.
- **Preparare il contenuto in anticipo** (variante D): sposta il costo in un altro fotogramma e non è generale.
- **Trasformare in liste pigre le pagine delle impostazioni cuffie**: romperebbe i test (§2.1, riga 3).

---

## 4. Richieste all'engine

Sono bozze. I numeri FY li assegna chi tiene il registro (l'ultimo in `STATO.md` è FY-64).

| Bozza | Priorità | Richiesta | Perché, con i dati |
|---|---|---|---|
| **FY-65** | Alta | **Vetro del lettore: una sola cattura, congelata per tutta la corsa del modale.** Oppure a risoluzione ridotta. Oggi la sorgente (`Eng:GlassMaterial.kt:292-332`) viene registrata di nuovo a ogni fotogramma e composta fuori schermo (`CompositingStrategy.Offscreen`). `frozen` esiste, ma non copre il primo scatto: alla prima cattura non c'è niente da tenere. | Dossier S25: disegno 22,5 ms e comandi 21,6 ms alla mediana del fotogramma peggiore (prima apertura). La variante «sempre pronto» non basta (70,8 ms). Galleria: prima salita di un foglio 59,3 ms, di cui 51,2 fra comandi e swap, poi 17,2 e 16,3. Da verificare con l'engine se è la cattura o altro. |
| **FY-66** | Alta, **già in corso** | Rampa geometrica e inchiostro separati (RAPPORTO.md, «Intervento da provare»). Nessuna nuova richiesta. | L'app deve solo riprovare a consegna: interruzione, chiusura, riapertura, movimento ridotto, prima posa. |
| **FY-67** | Media | **Riscaldamento dei programmi grafici** (`FluidGlass.warmUp()` o equivalente) da chiamare a riposo dopo l'avvio. L'app lo chiama quando ha finito di disegnare il primo schermo. | Galleria: in un fotogramma il driver Vulkan spende 61,36 ms in `CreateGraphicsPipeline` (`pop-trace-focus.txt`). Prima prova del menu dal tasto: 197,1 ms. Da chiarire se la cache sopravvive agli aggiornamenti dell'app. |
| **FY-68** | Media | **Menu contestuali nelle liste a basso costo:** registrare l'ancora alla prima pressione (come già fa `Expand` con `FluidMenuReadiness`), non a ogni riga che entra; e un `isOnScreen` osservabile come `State<Boolean>` che non iscrive chi lo legge a ogni voce (`Eng:FluidGlassModalHost.kt:164`). | Codice: una voce, un `GraphicsLayer` e due scansioni per ogni riga (`FluidContextMenu.kt:225-300`, `FluidGlassModalHost.kt:186-208`). **Prima misurare** con 100 righe: il costo vero è ignoto. |
| **FY-69** | Media | **Marcatori di traccia sui modali:** `Trace` asincrono `fluid.modal.open`, `.firstFrame`, `.close` con il nome dichiarato dall'app, e nomi di composable in Perfetto (`runtime-tracing`) nelle build di prova. | Il dossier non può dire quando il dito ha toccato (RAPPORTO.md, riga 29). Serve per dividere ricomposizione e disegno dell'app da quelli dell'engine. |
| (FY-70) | Bassa | Profilo di avvio per `engine-ui` incluso nella libreria, così lo ereditano tutte le app. La correzione P2 lo fa già per Fluidify. | Nessun `baseline-prof.txt` in `engine/`. |

---

## 5. Piano di misura sul dispositivo

Da eseguire solo con una finestra concessa dall'engine. Obiettivo: dire per ogni menu «scatta o no» con un numero, e per ogni correzione «quanto guadagna» con un numero.

### 5.1 Dove e con cosa

- **Galaxy S25 (SM-S931B)** con il banco di prova dell'engine (`PlayerProbe.kt`), **esteso alla radice**: con la radice finta il guadagno di P1 e P3 resta invisibile. L'S25 non ha un account Spotify.
- **Tab S9 (`R52X50DKRBW`)** con l'app vera, account vero, musica vera: per tutti i menu. Si confronta solo con se stesso (schermo e GPU diversi).
- **Build:** sempre `dev`, mai `debug` (`debug` è fino a 3 volte più lenta). Controllare `BUILD SUCCESSFUL` e l'esito completo di `adb install` (rischio di installare l'APK vecchio). Un APK per «prima» e uno per «dopo», con suffisso diverso, così si alterna senza reinstallare.
- **Condizioni fisse:** stato termico 0, animazioni di sistema a 1, nessun blocco della frequenza, luminosità fissa, batteria sopra il 40%, tocco dato dagli strumenti T3 (non da `adb input`).

### 5.2 Quali menu e quante aperture

«Avvio» = processo nuovo (arresto forzato, 5 s di assestamento). Per avvio: 1 apertura **fredda**, poi N **calde** a 3 s una dall'altra.

| Gruppo | Menu | Avvii × (1 fredda + N calde) | Aperture per menu |
|---|---|---|---|
| **A** (6 scenari) | Cuffie rapido da lettore · Cuffie rapido da Home · Foglio brano (da Cerca) · Pressione lunga su playlist in Libreria (griglia) · idem (lista) · «Aggiungi a playlist» con **≥ 150 playlist** | 5 × (1 + 8) | 45 |
| **B** (7 scenari) | Impostazioni cuffie dal lettore · Coda (≥ 100 brani) · Dispositivi (≥ 5) · Testi (con e senza traduzione) · Pressione lunga su un brano in playlist da 200 brani, anche in scorrimento · Wrapped · Guida Soloist | 3 × (1 + 5) | 18 |
| **C** (6 scenari) | Brano condiviso · Amici · Avvisi (rinomina, elimina) · Foglio Web API · Ordinamento Libreria · Informazioni/Crediti | 3 × (1 + 3) | 12 |

In tutto circa 470 aperture, 2–3 ore, divisibili in due sessioni. Il gruppo A basta per decidere P1–P4.

### 5.3 Varianti obbligatorie nel gruppo A

- **Musica ferma e musica in riproduzione** (il dossier misura solo un brano finto in pausa). Con e senza Canvas.
- **Lettore aperto** (`pillHidden`) e **lettore chiuso** (Home e Libreria).
- **Cuffie vere collegate** in almeno una sessione (serve il permesso dell'utente), contro la simulazione.
- **Carattere al 200%** solo per il menu cuffie, che ha casi particolari (`airpods/AirPodsNoiseControl.kt:123`, `airpods/AirPodsBattery.kt:252`).

### 5.4 Quali tracce

1. **Serie pulita (la misura vera).** `dumpsys gfxinfo <pacchetto> framestats`, azzerato prima di ogni gesto, finestra da −12 a +700 ms attorno al marcatore di inizio (stesso metodo del dossier). Per fotogramma: totale, animazione, layout, disegno, sincronizzazione, comandi, scambio, GPU. Prima non si accende nessun profiler.
2. **Serie con traccia.** Perfetto, 3 aperture per scenario del gruppo A, con `gfx view input sched freq binder_driver am wm res` e i marcatori di P0. **Buffer da 64 MiB** (nel dossier quelli da 24 MiB hanno perso tratti dell'apertura).
3. **Conteggio delle ricomposizioni** (P0): per ogni apertura, quante volte si ricompongono radice, `PlayerScreen`, `AirPodsHostQuick` e capsula.
4. **Video** di 1 apertura per scenario, a 120 fps, per controllare l'ingresso (il dossier segnala un ingresso troppo brusco).
5. **Costo a riposo,** solo per le varianti che tengono il vetro sempre pronto: 60 s di riproduzione con e senza, percentili dei fotogrammi, tempo del thread di disegno, temperatura. È il dato che manca per la variante B.

### 5.5 Come confrontare

- **Ordine alternato** (A1, B1, B2, A2, A3, B3), come nel dossier. Ogni gruppo con avvii di processo diversi.
- **Linea di base prima:** tutti i 6 scenari del gruppo A sull'APK **senza** modifiche, stesso giorno. Il valore del dossier (86,7 / 49,9 ms) va riconfermato, non dato per buono.
- **Una correzione alla volta**, ciascuna con la sua misura.
- **Riportare sempre** minimo, mediana, massimo e il numero di avvii. Con 5 avvii i numeri sono descrittivi, non statistici: scriverlo.

### 5.6 Soglie di partenza

Sono mie proposte, da correggere dopo la prima misura.

| Cosa | Soglia |
|---|---|
| Prima apertura, picco mediano | ≤ 33 ms (2 fotogrammi a 60 Hz); nessun picco sopra 50 ms |
| Riaperture, picco mediano | ≤ 25 ms; 90° percentile dei fotogrammi nella finestra ≤ 17 ms |
| Fotogrammi saltati nei 700 ms (intervallo > 25 ms) | ≤ 1 |
| Una correzione «vale» se | la mediana dei picchi scende di almeno il 30% **e** gli intervalli (min–max) dei due gruppi non si sovrappongono |
| Una correzione è «non peggio» a riposo se | i fotogrammi in ritardo in 60 s non salgono di più di 1 punto percentuale |
| Ricomposizioni all'apertura del menu cuffie | **0 per la radice** (anche come test sul PC); ≤ 2 per `PlayerScreen` |
| Riferimenti del dossier (S25, banco, brano finto) | A: 86,7 ms prima, 49,9 ms riaperture. B: 70,8 / 51,0. D: 75,5 / 60,0 |

### 5.7 Cosa serve prima, senza dispositivi

P0 (marcatori, contatori, `profileable`, rapporti del compilatore, test PC sulla radice), e un modulo `:benchmark` con Macrobenchmark e `FrameTimingMetric`, da usare sul Tab S9 (ha l'account). Tutto si può preparare sul PC. Il lavoro di P1 e P2 si può fare subito, perché non dipende dall'engine.

---

## 6. Limiti di questa lettura

- Non ho eseguito niente: né build, né test, né dispositivi. Le stime di «guadagno» sono opinioni.
- Il dossier non separa «codice freddo» da «programmi grafici da compilare» da «costo vero». Non lo faccio nemmeno io.
- **Una contraddizione apparente nel dossier:** la mediana di layout dei fotogrammi peggiori è 1,6 ms (FrameMetrics), ma nella traccia di un solo fotogramma la misura e il posizionamento di Compose sono 16,7 ms (RAPPORTO.md, riga 37). Sono fotogrammi diversi. Per questo non prometto che P6 recuperi più di pochi ms.
- Le cause 1.a e 2.4 le ho verificate leggendo il codice, ma non il bytecode: se il compilatore Compose avesse reso `rememberAirPodsHostBinding` riavviabile, l'effetto sarebbe più piccolo. I rapporti del compilatore (P0.d) lo diranno.
- Non ho letto `COMPONENTI.md` e `PIANO-VS-CODICE.md` (lavoro parallelo di altri agenti in questa cartella).

---

## Parole usate

- **Fotogramma:** una singola immagine dello schermo. A 60 Hz ne servono una ogni 16,7 ms; a 120 Hz una ogni 8,3 ms. Se uno ci mette di più, si vede uno scatto.
- **Ricomposizione:** Compose ricostruisce la descrizione di ciò che deve stare sullo schermo. Costa tempo del thread principale. L'obiettivo è rifarla solo per ciò che è cambiato.
- **Radice:** la funzione `SquareApp`, che contiene quasi tutto l'aspetto dell'app. Se si ricompone lei, si rischia di rifare tutto.
- **Thread principale:** il percorso unico che disegna lo schermo e risponde al dito. Se è occupato, lo schermo si ferma.
- **Cattura del vetro:** per fare l'effetto vetro l'engine fotografa ciò che sta sotto e lo sfoca. Fotografare il lettore intero a ogni fotogramma è costoso.
- **Profilo di avvio:** un elenco di funzioni che il sistema compila prima che servano, così la prima volta non sono lente.
- **Lista pigra:** una lista che prepara solo le righe che si vedono.
- **Macrobenchmark:** un test, fuori dall'app, che la apre su un dispositivo vero e misura i fotogrammi.
