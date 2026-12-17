# Revisione critica · morph dei tasti e AirPods giro 8

Da rivedere: `git diff dab09165..3cd2c991` (`14f5ceba` morph, `d960cf80` AirPods). Ramo della revisione: `t3/fluidify-rev-morph`,
17/12/2026. Nessuna correzione al codice: solo rilievi e prove. I percorsi senza cartella sono sotto
`app/src/main/java/dev/lelonio/square/`; le righe sono quelle di `3cd2c991`.

**Verdetto: da non unire così.** Un difetto bloccante nella notifica AirPods (la pagina che apre non ha un ritorno: la freccia lascia
lo schermo vuoto) e un difetto serio sui tablet (col pannello in movimento i tasti in alto si sfasciano). Sul telefono, a movimento pieno,
il morph di Home, Libreria e raccolte fa quello che è stato chiesto.

Come leggere la colonna «Prova»: **corsa** = una prova Robolectric che fallisce, lasciata nel ramo; **cattura** = visto coi miei occhi in
un'immagine di Robolectric (non è un dispositivo); **codice** = solo ragionamento.

I rilievi sono stati scritti prima di aprire `MORPH-TASTI.md` e «Giro 8» di `AIRPODS-RITOCCHI.md`; il confronto è in fondo.

## Rilievi

| N. | Gravità | File:riga | Difetto | Prova |
|---|---|---|---|---|
| 1 | **bloccante** | `ui/MainActivity.kt:220`, `ui/SquareApp.kt:1039-1042`, `:1632` | Aperta dalla notifica, la pagina AirPods è l'unica della pila: la sua freccia indietro lascia lo schermo vuoto | corsa + cattura |
| 2 | **serio** | `ui/components/PageBarButtons.kt:121-126`, `ui/library/LibraryScreen.kt:697-698`, `ui/home/HomeScreen.kt:821` | Tablet: col pannello «in ascolto» trascinato i tasti in alto si staccano dal loro vetro, si accavallano o spariscono | corsa + cattura |
| 3 | **serio** | `airpods/runtime/android/AirPodsComponents.kt:46` | La notifica dice «Collegate» sempre, anche quando la pagina dice altro | corsa |
| 4 | **medio** | `ui/library/PlaylistScreen.kt` (`RecordBar`, 1028) | Movimento ridotto: chiusa la raccolta, il vetro del tasto indietro resta 15 dp sotto la sua freccia | cattura |
| 5 | **medio** | `ui/library/PlaylistScreen.kt:1266`, `:1314` | Telefoni in italiano: «Scarica sull'orologio» è largo 21 dp a 411 dp e zero a 360 dp; «Scarica» 32 dp a 360 dp | corsa + cattura |
| 6 | **medio** | `ui/components/PageBarButtons.kt:121`, `ui/SquareApp.kt:1278` | Tablet: quando parte la musica la foto dell'account muore a destra e rinasce 340 dp più in là | cattura |
| 7 | **medio** | `ui/library/PlaylistScreen.kt:987-996` | Un tocco sulla barra chiusa riapre la testata, e il dito che la riprende non la ferma | corsa |
| 8 | **medio** | `ui/library/PlaylistScreen.kt:459`, `:1365`, `:1817` | Da metà chiusura a tre quarti non c'è nessun titolo, e la testata può restare ferma lì | cattura |
| 9 | minore | `ui/library/PlaylistScreen.kt:1076-1089` | Lo «stato» dello scaricamento non è più detto da TalkBack sul tasto della barra chiusa | codice |
| 10 | **medio** | `ui/library/PlaylistScreen.kt:459` | Soglia unica a 0,5: se la testata trema di 2 dp, i tasti della barra cambiano a ogni tremito | corsa |
| 11 | minore | `ui/library/PlaylistScreen.kt` (riga della copertina, 1245-1322) | «Scarica» e orologio arrivano insieme, ma l'orologio compare per lente da solo, staccato | cattura dell'autore |
| 12 | minore | `ui/library/PlaylistScreen.kt:982` | Copertina chiara e tema scuro: icone in alto a 2,7–2,9:1 | cattura dell'autore, misurata |
| 13 | minore | `ui/SquareApp.kt:3165` | Con l'accoglienza non finita la pagina si aprirebbe sotto l'accoglienza | codice, **non verificato** |
| 14 | minore | `app/src/test` | Protezioni senza prova (sotto, «Protezioni tolte») | corsa di mutazione |


### 1 · La pagina aperta dalla notifica non ha un ritorno (bloccante)

**Scenario.** Si tocca la notifica AirPods, ad app aperta o chiusa. `takeShortcut` la tratta come una scheda: `switchTab` →
`navigateToPeer`, cioè `popUpTo(graph){ inclusive = true }`. La pila diventa la sola pagina AirPods. La freccia in alto chiama
`popBackStack()`, toglie l'ultima pagina e non resta niente: sfondo vuoto, senza barra né schede. Si perde anche la pagina in cui ci si
trovava. Il meccanismo c'era già per le notifiche che aprono le Impostazioni (stesso `switchTab` e stesso `popBackStack`, righe 1609-1662):
non l'ho provato lì, ma il codice è lo stesso. Il giro 8 lo porta su una notifica sempre presente e che prima non si apriva.

**Prova.** Fallisce `AirPodsNotificationReviewTest.theBackArrowOfThePageOpenedFromTheNotificationLeadsSomewhere`, sul vero `SquareApp`
con la stessa richiesta che gli passa `MainActivity`. Immagine: [notifica.png](MORPH-AIRPODS8/notifica.png), a destra dopo la freccia.

**Correzione.** Per `Routes.AIRPODS` usare `navigate(…) { launchSingleTop = true }` sopra la pila che c'è, come già fa il riquadro rapido,
e non `switchTab`; lo stesso per le Impostazioni.

### 2 · Tablet: il pannello trascinato sfascia i tasti in alto (serio)

**Scenario.** Finestra da 900 dp in su, un brano in riproduzione, si allarga o si sposta il pannello col dito. `LocalPageEndInset` cambia a
passi di 4 dp, ogni passo è un elemento `panelRoom` di larghezza nuova, e per la barra è un altro cambio di stato: il viaggio riparte ogni
fotogramma.

- **Piano (250 dp/s):** il vetro segue, le icone no. La foto dell'account passa sopra l'icona della vista, poi sopra il «+».
- **Svelto (750 dp/s):** «+» e vista restano senza vetro, la foto sparisce e al vecchio posto resta un disco viola vuoto.
- **Movimento ridotto:** tutti e tre i tasti sono quasi invisibili per l'intero trascinamento (`AnimatedContent` riparte da zero a ogni passo).

A pannello fermo tutto torna a posto. In Home è una regressione: prima la foto stava nell'intestazione e seguiva il layout. In Libreria
il posto per il pannello prima non c'era.

**Prova.** Falliscono `MorphAirPods8ReviewTest.thePanelUnderAQuickFinger` e `thePanelUnderAFingerWithReducedMotion`: la foto non è
disegnata dentro il suo tasto a 192, 288, 384 e 480 ms. Il caso piano è solo una cattura. Immagine:
[pannello-dito.png](MORPH-AIRPODS8/pannello-dito.png). L'inset lo muove la prova, non un pannello vero.

**Correzione.** Non passare il posto del pannello come elemento della barra mentre si muove: dare alla barra la larghezza della pagina, o
tenere fermo il valore finché il pannello non si ferma.

### 3 · «Collegate» non è lo stato (serio)

**Scenario.** Il testo è scritto una volta in `promote()`, quando parte il servizio e prima che il canale si apra, e non cambia più. Con
il canale in apertura, in riconnessione o in errore la pagina dice «Collegamento…» o un errore (`connectionSummary`,
`ui/airpods/AirPodsPresentation.kt:69-80`) e la notifica dice «Collegate». Il commento nel codice dice «The state». È lo stesso tipo di
inganno del difetto D7: prima una scritta che non faceva, ora una scritta che può essere falsa.

**Prova.** Fallisce `AirPodsAutomaticReconnectTest.theNotificationSaysConnectedOnlyWhenThePageDoes`: sessione `CLOSED`, notifica «Connected».

**Correzione.** Aggiornare la notifica da `connectionSummary` quando cambia, oppure scrivere un testo che non affermi uno stato
(«Tocca per aprire i controlli»).

### 4 · Movimento ridotto: il vetro dell'indietro fuori posto (medio)

**Scenario.** Movimento ridotto, si apre una raccolta, si scorre fino a chiudere la testata. Il disco di vetro del tasto indietro resta
30 px (15 dp) più in basso della freccia. Non è un fotogramma: è ancora lì dopo un secondo, durante un altro scorrimento e dopo averlo
lasciato. Torna a posto al primo cambio della barra (per esempio accendendo il casuale). A movimento pieno non succede.

**Prova.** Catture di `theBackGlassUnderItsArrowWithReducedMotion`, prima immagine di [raccolta.png](MORPH-AIRPODS8/raccolta.png). Non ho
trovato la causa: il vetro è disegnato dal piano dell'engine, quindi può essere un difetto suo che questo uso fa emergere. Va visto sul
telefono.

**Correzione.** Ridurlo a un caso minimo nell'engine; se il difetto è lì, segnalarlo (l'engine qui non si tocca).

### 5 · La riga sulla copertina non sta in un telefono italiano (medio, in gran parte già presente)

| Schermo | Casuale | Salva | Scarica | Orologio |
|---|---:|---:|---:|---:|
| 411 dp | 52 dp | 52 dp | 52 dp | **21 dp** |
| 360 dp | 52 dp | 52 dp | **32 dp** | **0 dp** |
| 360 dp, testo al 200% | 52 dp | 42 dp | **0 dp** | **0 dp** |

Con l'orologio abbinato il tasto non si tocca o non c'è. La riga era così anche prima: il nuovo Play la stringe di altri 4 dp (margini
di 20 dp invece di 18). L'autore non lo vede perché le sue riprese sono in inglese, dove «Play» è più corto. Ora conta di più: la barra
chiusa non ha più «Scarica», quindi quello sulla copertina è l'unico modo di avviarlo.

**Prova.** Falliscono `theRecordOnACommonPhoneInItalian`, `theRecordOnANarrowPhone`, `…WithLargeText`, `theRecordRightToLeft`. La
situazione di prima è dedotta dal codice, non misurata.

**Correzione.** Play senza scritta quando i tasti accanto sono tre o più, oppure una riga che va a capo.

### 6 · Parte la musica sul tablet: il tasto «che arriva dal niente» (medio)

**Scenario.** Tablet senza brano, si preme Play: il posto del pannello passa da 0 a circa 340 dp in un colpo. Oltre 69 dp
(`tooFar`, `FluidToolbarModel.kt:947`) l'engine non fa viaggiare il tasto: lo spegne a destra e ne fa nascere un altro a sinistra, e per un
attimo la foto quasi non c'è da nessuna parte. È proprio ciò che la regola di Alessio vuole evitare. Vale per tutti i tasti in fondo alla barra.

**Prova.** Catture di `thePanelArrives`: [pannello-arriva.png](MORPH-AIRPODS8/pannello-arriva.png), a 160 ms. Nella prova l'inset salta; in
`SquareApp.kt:1278-1286` salta quando cambia `showPanel`.

**Correzione.** La stessa del rilievo 2: spostare la barra intera col pannello.

### 7 · La testata si riapre anche sotto il dito (medio)

**Scenario.** Raccolta chiusa, si tocca il titolo per tornare in cima e mentre la copertina si apre si rimette il dito per fermarla.
`animate` scrive `collapsed` a ogni fotogramma e non sa del dito: la prima riga scende da 632 a 996 px col dito fermo. Due tocchi lanciano
due animazioni. Prima quel tocco non portava in cima.

**Prova.** Fallisce `aFingerOnTheHeaderStopsItsOwnOpening`.

**Correzione.** Un `Animatable` (o un `MutatorMutex`) annullato da `onPreScroll` quando la sorgente è il dito.

### 8 · Mezza testata senza nome (medio)

**Scenario.** Il titolo grande è sparito a 0,5; quello piccolo comincia a 0,75. In mezzo la pagina non dice che raccolta è, e la
testata non scatta verso un estremo: lasciando il dito lì resta così. Prima i due titoli si davano il cambio a 0,5.

**Prova.** Catture `mezza-060` e `mezza-072`, seconda immagine di [raccolta.png](MORPH-AIRPODS8/raccolta.png).

**Correzione.** Far partire il titolo piccolo prima, oppure far chiudere o aprire la testata quando il dito la lascia.

### 10 · Il dito che trema alla soglia (medio)

**Scenario.** Ci si ferma col dito a metà chiusura. Ogni volta che la testata passa per 0,5, anche di 2 dp, la barra cambia tutta la sua
serie di tasti e il morph riparte. La soglia c'era già, ma prima era una dissolvenza legata al dito, trasparente proprio a 0,5; adesso è un
viaggio di vetro di circa mezzo secondo. L'engine per il suo titolo usa due soglie (0,5 e 0,4).

**Prova.** Fallisce `aTremblingFingerAtTheThresholdDoesNotFlipTheBar`: dieci passi di 2 dp, dieci cambi.

**Correzione.** Due soglie, per esempio chiude a 0,5 e riapre a 0,4.

### Minori

- **9 · TalkBack sullo scaricamento.** Il tasto di prima aveva `stateDescription = downloadStatus`; quello della barra no. La scritta resta
  nel titolo accanto, e nella lista. Correzione: rimettere lo stato nell'etichetta del tasto.
- **11 · L'orologio da solo.** Quando la risposta porta insieme «Scarica» e orologio, il secondo è a più di 16 dp da un vetro che c'era già:
  compare per lente, staccato, per circa 120 ms vuoto (`copertina-scarica-0120…0300`). Non è di colpo, ma non esce dal vicino.
  Correzione: far arrivare i due uno dopo l'altro.
- **12 · Copertina chiara, tema scuro.** Icone bianche su vetro beige: 2,7:1 l'indietro, 2,9:1 condividi; il minimo per un'icona è 3:1. Misura
  sui pixel di una ripresa, quindi indicativa. Le altre 14 misure (aperta e chiusa, due copertine, due temi) stanno fra 4,6 e 16,3. Correzione: un velo un poco più scuro in alto.
- **13 · Accoglienza.** Dal codice la pagina si apre sotto l'accoglienza, che copre tutto. La mia prova non è riuscita a mostrare
  l'accoglienza, quindi l'ho tolta: resta un sospetto.

## Protezioni tolte

Una corsa con cinque protezioni tolte insieme (`fluidify-rev-morph-mut`, 96 prove), poi codice rimesso com'era.

| Protezione tolta | Se ne accorge |
|---|---|
| Tasti della copertina non posati a barra chiusa | sì: `theClosedTitleIsNotPlay`, `playLeavesTheBar…`, `theDownloadTakesRoom…` |
| Posto del pannello | sì: `noButtonStaysUnderTheNowPlayingPanel` |
| `topInset` delle sottopagine | sì: `everyInnerPageStartsBelowTheBarOnS25` |
| Testo e tocco della notifica | sì: `theNotificationTextIsNotItsStopButton…`; cade sul testo, quindi il controllo sul tocco (c'è, righe dopo) non è stato messo alla prova da solo |
| `ACTION_OPEN_PAGE` → pagina AirPods in `MainActivity` | **no, nessuna prova** |

**14.** Mancano anche: il pannello in movimento (la prova guarda solo il pannello fermo, e la raccolta solo aperta), il ritorno dalla pagina
aperta dalla notifica, la riga della copertina in italiano.

## Dove i rapporti dell'autore non corrispondono

| Rapporto | Codice |
|---|---|
| «ognuno esce dal vicino» (copertina) | non l'orologio, quando arriva con «Scarica» (rilievo 11) |
| «la barra lascia libero il posto del pannello» | vero da fermo; in movimento si sfascia (2, 6), e il rapporto non ne parla |
| «Il titolo piccolo sta fermo fra i tasti» | vero, ma non dice che fra 0,5 e 0,75 non c'è nessun titolo (8) |
| «Contrasto del segno sul Play: fra 4,5 e 7,3» | compatibile con le mie misure; non misura le icone in alto, dove c'è il caso sotto 3:1 (12) |
| AirPods D7: «Il testo dice «Collegate»» | vero, ma nel codice il commento lo chiama stato, e `ESITI-17-12.md` chiedeva lo stato (3) |
| AirPods D7: «letto da `MainActivity` come per la notifica di Soloist» | vero, e ne eredita la pila di una pagina sola (1); nessuna prova copre quel passaggio |

Perdite **dichiarate** e corrette: «Scarica» assente dalla barra chiusa quando non ha niente da dire, colore nuovo di Play, lettore non
toccato. **Non dichiarate**: lo stato dello scaricamento per TalkBack (9), il buco fra i due titoli (8).

## Cercato senza trovare difetti

- Home ↔ Libreria a movimento pieno: la foto resta ferma, «+» e vista ne escono e ci rientrano; gli amici pure (riprese guardate).
- Play che esce dalla barra chiudendo la raccolta e ci rientra riaprendola; a destra verso sinistra l'ordine si specchia.
- Tetto di tre gruppi della barra: nessun tasto finisce nei tre puntini, nemmeno col pannello e lo scaricamento in corso (codice).
- Tasti invisibili: a barra chiusa quelli della copertina non si toccano né si leggono; il posto del pannello non è un bersaglio.
- Menu «…»: voci calcolate all'apertura; lista vuota, non si apre (codice).
- Casuale acceso: si distingue (disco grigio dietro l'icona).
- Notifica: `singleTask`, intent non modificabile, azione consumata una volta sola (codice).
- Sottopagine AirPods: partono tutte sotto la testata, con le misure dell'S25.
- Prove vicine alla prima corsa (`PlaylistNavigationUiTest`, `SquareAppPlayerTest`, `RootRecompositionTest`, `L9ArtistPageUiTest`,
  `PlaylistSearchUiTest`): 32 su 32.

## Non verificato

- **Dispositivi:** niente telefono, tablet o versioni vecchie di Android. Tutte le prove sono in Robolectric con API 36; Android 12 e
  precedenti non sono stati provati.
- **Prestazioni:** la Home ha ora vetri sempre accesi in alto e una registrazione in più (`HomeScreen.kt:881`) che, a differenza di quella
  della pagina, non si ferma durante lo scorrimento. Il costo non l'ho misurato.
- **Notifica** con schermo bloccato, ad app uccisa e a lettore aperto: solo codice. Ad app chiusa il percorso è lo stesso del rilievo 1.
- **Cambio di pagina durante il gesto indietro** e a metà di un viaggio della barra.
- **Scorrere indietro nello stesso gesto:** in Robolectric un passo del dito su due verso il basso non muove la testata. Non so se è
  l'attrezzo o il codice, che qui non è cambiato. Da guardare sul telefono: giù e su senza staccare il dito.

## Corse

Tutte con `gradle-slots`, dal worktree, con `bash gradlew.lf` (copia locale non tracciata: `gradlew` ha i fine riga CRLF).

| Corsa | Che cosa | Esito |
|---|---|---|
| `fluidify-rev-morph-1` | — | non partita: CRLF in `gradlew`, nessuna prova eseguita |
| `fluidify-rev-morph-2` | prove dell'autore, vicine e prima stesura delle mie | 138, 5 fallite, tutte mie |
| `-3`, `-4` | le mie, corrette man mano | servite a scartare quelle che non misuravano niente |
| `fluidify-rev-morph-mut` | cinque protezioni tolte | 96, 6 fallite, tutte dell'autore |
| `fluidify-rev-morph-fin` | codice rimesso, prove dell'autore e mie | 112, 10 fallite, tutte mie |
| `fluidify-rev-morph-fin2` | stesura finale di `MorphAirPods8ReviewTest` e `AirPodsNotificationReviewTest` | 15, 9 fallite |

## Prove lasciate nel ramo che falliscono apposta

Dieci. Sono rosse finché il rilievo non è chiuso, quindi il ramo **non va unito così com'è**.

| Prova | Rilievo |
|---|---|
| `AirPodsNotificationReviewTest.theBackArrowOfThePageOpenedFromTheNotificationLeadsSomewhere` | 1 |
| `MorphAirPods8ReviewTest.thePanelUnderAQuickFinger`, `thePanelUnderAFingerWithReducedMotion` | 2 |
| `AirPodsAutomaticReconnectTest.theNotificationSaysConnectedOnlyWhenThePageDoes` | 3 |
| `MorphAirPods8ReviewTest.theRecordOnACommonPhoneInItalian`, `theRecordOnANarrowPhone`, `theRecordOnANarrowPhoneWithLargeText`, `theRecordRightToLeft` | 5 |
| `MorphAirPods8ReviewTest.aFingerOnTheHeaderStopsItsOwnOpening` | 7 |
| `MorphAirPods8ReviewTest.aTremblingFingerAtTheThresholdDoesNotFlipTheBar` | 10 |

Le altre di `MorphAirPods8ReviewTest` scrivono solo immagini in `app/build/morph-revisione/` con `-Proborazzi.test.record=true`.
