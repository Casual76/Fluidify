# Orologio: correzioni del 21/12/2026

Ramo `t3/fluidify-orologio-21-12`, da `52f60cfa`. Fluid Engine R39.1, non toccato.
Voci di `APP-21-12/G3.md` e `F.md`; le decisioni sono in `APP-21-12/DECISIONI.md`.

Prove: `OrologioCorrectionsTest` (**C**), una per difetto, fatte cadere sul codice vecchio;
`OrologioBehaviourTest` (**B**), per quello che prima non esisteva. Immagini a 192, 216 e 240 dp, testo 100 e 130 %,
italiano e tedesco: `verifiche-private/fluidify-revisione-app-21-12/orologio-dopo/` (le stesse sul codice vecchio in
`orologio-prima/`).

## In breve

- **Gli avvisi si vedono sempre.** Senza brano prendono il posto di «Seleziona qualcosa da ascoltare». Con un brano stanno
  sotto il titolo; se non c'è posto per tutti e due si alternano, l'avviso per primo. Le frasi lunghe scorrono fino in
  fondo. Toccando la capsula, l'avviso è intero in cima alle opzioni.
- **Spegnere «Tieni sull'orologio» chiede conferma**, ma solo se c'è già qualcosa di scaricato.
- **«Aggiungi alla coda»** è nelle opzioni del brano e tenendo premuta la riga di un brano. «Aggiunto alla coda» compare
  solo quando il lettore ha risposto di sì.
- **Il riquadro ha il colore della copertina**; indaco solo quando non suona niente.
- **Gli aggiornamenti automatici si scelgono una volta sola, sul telefono.**

## Voce per voce

| Voce | Prima | Adesso | File | Prova / immagine |
|---|---|---|---|---|
| **G3-01** | L'avviso era misurato e poi scartato: mai a 192 dp, mai al 130 % | Come sopra. La capsula tiene la misura del testo più grande, così i tasti non si spostano. A schermo spento o pagina nascosta il testo si ferma | `player/PlayerScreen.kt`, `player/PlayerNotice.kt`, `sheets/EssentialsScreen.kt` | C `g3_01_*` (11: sei misure, tre senza brano, alternanza, opzioni), `noticeIsShownOnTheSmallestWatch` · `lettore-avviso*`, `lettore-senza-brano-*`, `opzioni` |
| **G3-02** | Quasi tutte le spiegazioni tagliate | In Altro, Opzioni, Libreria, Download, Timer e Batteria nessun testo fisso è tagliato. Il motivo della pausa dei download ha una riga sua, in cima | `more/MoreScreen.kt`, `browse/WatchDownloadsScreen.kt`, `theme/WearDimens.kt` | C `g3_02_*` (5): scorrono tutta la lista e cercano i puntini · `altro*`, `download*` |
| **G3-04, F-15** | L'interruttore cancellava subito | Domanda in rosso col numero dei brani; «Annulla» non tocca niente. Se non c'è niente di scaricato si spegne e basta | `browse/ContextScreen.kt` | B `g3_04_*` · `dialogo-cancella` |
| **G3-14** | Tasti e ghiera muti, a volte «0» | Tasti spenti e il motivo scritto («Questo dispositivo non fa regolare il volume», «Telefono non raggiungibile»). Nel lettore la ghiera lo dice con un avviso breve | `sheets/VolumeScreen.kt`, `playback/VolumeControl.kt`, `WatchRoot.kt` | C `g3_14_*` · `volume-fisso`, `volume-telefono-lontano` |
| **G3-15** | «Cuffie» per prima, senza icona, per tutti | «Batteria AirPods», con icona, in fondo, solo con una lettura valida del telefono | `sheets/EssentialsScreen.kt` | C `g3_15_*`, `I15AirPodsBatteryUiTest` |
| **G3-16** | Casuale era una riga con «Attivo» | Interruttore | `more/MoreScreen.kt` | C `g3_16_*` · `altro-3` |
| **G3-17** | Interruttori e dialoghi di Google | Quelli dell'engine, dappertutto | `MoreScreen`, `ContextScreen`, `WatchDownloadsScreen`, `LikeActions`, `AddToPlaylistScreen` | C `g3_17_*` · `dialogo-preferiti` |
| **G3-18** | Tasti del riquadro da 44 e 47 dp | Mai sotto 48 (copertina 52,5 a 192 dp) | `system/PlayerTile.kt` | C `g3_18_*` · `riquadro` |
| **G3-19** | Solo testo, «Dato ignoto» | Anello del telefono: rosso fino al 25 %, fulmine in carica, «--» se manca. TalkBack legge ancora «Dato ignoto» | `player/AirPodsBatteryScreen.kt`; telefono `wear/AirPodsBatteryProjection.kt` | B `g3_19_*` · `batteria` |
| **G3-37** | Nome sui tasti, «62» | 6 dp di spazio, «62%» | `sheets/VolumeScreen.kt` | C `g3_37_*` · `volume` |
| **G3-38** | Titolo acceso dietro il disco del volume | Si attenua coi tasti | `player/PlayerScreen.kt` | C `g3_38_*` · `lettore-volume` |
| **G3-39** | Cuore anche per puntate e file locali | Non c'è, e l'anello si chiude al suo posto | `system/PlayerTile.kt` | `episodeHasNoHeart` · `riquadro-puntata` |
| **G3-40** | Due icone, icone generiche, «0 di 0» | `DownloadSimple` ovunque, copertina o icona del tipo, «In preparazione» | `LibraryScreen`, `WatchDownloadsScreen`, `ContextScreen` | B `g3_40_*` · `download`, `libreria` |
| **G3-41** | Timer senza ora, titolo senza righe, due stili, segno della playlist per gli artisti, Riproduci su un elenco vuoto | Ora nel sottotitolo, «Nessun altro dispositivo», un solo stile, icona del tipo, tasti spenti | `MoreScreen`, `SleepScreen`, `OutputScreen`, `SearchScreen`, `ContextScreen` | C `g3_41_*` · `uscita-audio`, `raccolta-vuota` |
| **G3-42** | TalkBack non diceva la pressione lunga del cuore | La dice (vedi «Diverso da come diceva la revisione») | `player/PlayerScreen.kt` | C `g3_42_*` |
| **Riquadro** | Anello e cuore indaco sopra ogni copertina | Colore della copertina, scelto come nel lettore. Fra un brano e l'altro resta l'ultimo finché arriva la copertina nuova. Rifatta anche l'anteprima del selettore | `system/PlayerTile.kt`, `PlayerTileService.kt`, `CoverImages.kt` | B `theTileWears*` · `riquadro` |
| **F-27** | «Proponi le cuffie» acceso senza permesso notifiche | È spento e dice «Le notifiche di Fluidify sono disattivate»; accenderlo chiede il permesso, o apre le impostazioni se era stato negato per sempre | `more/MoreScreen.kt` | C `f_27_*` |
| **F-38** | Due scelte separate | Decide il telefono, come per il canale; l'orologio la mostra («Attivo · Si sceglie sul telefono»). Con un telefono vecchio torna l'interruttore dell'orologio | `wear-protocol/Hello.kt`, `update/AutoUpdatePrefs.kt`, `WatchUpdater.kt`, `PhoneLink.kt`; telefono `wear/WatchUpdateCoordinator.kt`, `PhoneWearBridge.kt` | B `f_38_*`, `automaticUpdatesAreOptional*`, `changingAutomaticUpdates*` |
| **Aggiungi alla coda** | Il comando esisteva, il tasto no | Opzioni e righe dei brani (raccolta, cerca, libreria), anche come azione di TalkBack. Offline funziona per un brano già sull'orologio | `common/AddToQueue.kt`, `playback/PhoneRemote.kt`, `standalone/LocalControls.kt` | B (4), `aSongIsInTheQueueOnlyWhenThePhoneSaysSo` |
| **Ripeti** | «Attivo» | «Tutti i brani» | `more/MoreScreen.kt` | C `repeatNames*` |
| **M-1** | Un elenco vecchio restava vecchio | Si tira giù in Home, Uscita audio e nelle sezioni della Libreria | `HomeScreen`, `OutputScreen`, `SectionScreen` | C `m_1_*`, B `m_1_*` |
| **M-3** | Raccolta non disponibile: solo indietro | «Riprova»; anche nelle sezioni e in «Aggiungi a playlist» | `browse/LibraryContent.kt` | C `m_3_*` · `raccolta-non-disponibile` |
| **M-4** | Nessun segno | Il brano che suona è segnato come nella coda | `browse/ContextScreen.kt` | C `m_4_*` · `raccolta` |

## Compatibilità

Due campi nuovi, tutti e due facoltativi: `Hello.autoUpdate` e `AirPodsBatteryLevel.charging`. Le prove li leggono nei
due versi: orologio nuovo con telefono vecchio e il contrario. Fuori carica il messaggio della batteria è identico a prima.
Nel telefono è cambiato solo `app/.../wear/`: in `PhoneWearBridge.kt` due righe, fuori dai comandi di riproduzione.

## Diverso da come diceva la revisione

- **G3-01.** Il difetto c'è, ed è come lo descrive (immagini in `orologio-prima`); la prova proposta invece non lo vedeva
  (vedi «Corse»).
- **G3-42.** G3 dice che il tasto accanto al cuore annuncia la pressione lunga. Non è così: l'etichetta stava su un
  riquadro esterno, non sul tasto che TalkBack raggiunge. La prova cadeva anche per quel tasto. Corretti tutti e due.
- **M-1, Libreria.** La prima pagina della Libreria è un menu fisso, non c'è niente da aggiornare. Il gesto è nelle sue
  sezioni.
- **G3-18.** I calcoli erano giusti. Senza il cuore, però, Wear lasciava margini più larghi e tagliava «Successivo»: visto
  sulle immagini e corretto.

## Cose da sapere

- Chi aveva spento gli aggiornamenti automatici **solo sull'orologio** e li ha accesi sul telefono, da ora li riceve: vale la
  scelta del telefono.
- Con testo al 130 % su 192 dp qualche parola lunga va a capo a metà («Aggiorname/nti», «Warteschlan/ge»). Prima finiva coi
  puntini. L'engine non divide in sillabe.
- Sempre a 192 dp e 130 %, nel disco del volume del lettore il nome del dispositivo arriva al bordo. C'era già, non è nelle
  voci assegnate.

## Richieste all'engine (non modificato)

1. `FluidGlassDisc`: un nome per la pressione lunga (`onLongClickLabel`), da mettere sul nodo del tasto.
2. `FluidWearPill`: `enabled`. Per i tasti spenti la pillola è disegnata nell'app.
3. `FluidWearToggleRow`: l'icona occupa 24 dp, nelle righe comuni 40. Le due etichette non sono allineate (`altro-3`, Casuale
   e Ripeti).
4. Parole dei dialoghi e del «tira per aggiornare» solo in inglese e italiano. Le altre sei lingue stanno in
   `strings_orologio.xml`.
5. Divisione in sillabe nei titoli delle righe.
6. Resta E-1 (`FluidWearToast` taglia a 3 righe senza segno).

## Da guardare su un orologio vero

1. Telefono lontano, con e senza brano: l'alternanza fra titolo e avviso, e se il ritmo è comodo da leggere.
2. TalkBack sul cuore e sull'uscita audio: nome, tocco e pressione lunga.
3. Tirare giù col dito e con la ghiera in Home, Uscita audio e Playlist; in Home non deve disturbare lo scorrimento fra le
   pagine.
4. Tenere premuta la riga di un brano: vibrazione, avviso, e il brano subito dopo quello in corso. Anche col telefono
   spento (deve dire che non è riuscito).
5. Spegnere «Tieni sull'orologio» con brani scaricati.
6. Il riquadro cambia colore col brano e i tasti si premono bene.
7. AirPods in custodia: il fulmine sull'orologio.
8. Telefono: spegnere «Aggiornamenti automatici» e guardare Altro sull'orologio.
9. Una cassa che non accetta il volume: pagina Volume e ghiera nel lettore.

## Corse

Tutte dalla coda condivisa della VM.

| Corsa | Che cosa | Esito |
|---|---|---|
| `fy-or2112-rosse2` | le prove C sul codice vecchio | 33 prove, **31 cadute** come dovevano. Le due verdi sono l'avviso a 216 e 240 dp col testo al 100 %, che ci stava già |
| `fy-or2112-mutazioni` | sette difetti rimessi apposta in una copia (niente conferma, scelta del telefono ignorata, coda detta riuscita comunque, riquadro indaco, cuore sulle puntate, «0 di 0», «Dato ignoto») | sette prove cadute, una per difetto |
| `fy-or2112-finale` | tutto `:wear` e `:wear-protocol` | verde: **253** e **99** prove |
| `fy-or2112-app-orologio` | `dev.lelonio.square.wear.*` in `:app` | verde: **92** prove |

La prova pronta in G3 per G3-01 era verde anche sul codice sbagliato: per TalkBack la capsula è un nodo solo, e quel nodo
si porta dietro le parole della riga scartata. Ora si conta quante volte la riga è davvero sullo schermo.

Le immagini di riferimento sono rigenerate in un commit a parte, guardate una per una (42). Oltre alle correzioni cambiano
l'ora e il viola, che ora è l'indaco del marchio: le vecchie erano precedenti.
