# Orologio: correzioni del 21/12/2026

Ramo `t3/fluidify-orologio-21-12`, da `52f60cfa`. Fluid Engine R39.1, non toccato.
Voci di `APP-21-12/G3.md` e `F.md`; le decisioni sono in `APP-21-12/DECISIONI.md`.

Prove: `OrologioCorrectionsTest` (**C**), una per difetto, fatte cadere sul codice vecchio;
`OrologioBehaviourTest` (**B**), per quello che prima non esisteva. Immagini a 192, 216 e 240 dp, testo 100 e 130 %,
italiano e tedesco: `verifiche-private/fluidify-revisione-app-21-12/orologio-dopo/` (le stesse sul codice vecchio in
`orologio-prima/`). Dopo G3-bis sono rifatte tutte anche al 200 %, con la cima (nome), un passo (`-2`) e il fondo
(`-fine`) di ogni elenco.

Il lavoro è in due giri: prima G3 e F, poi [G3-bis](#secondo-giro-g3-bis), la [revisione indipendente](#secondo-giro-revisione)
e la [batteria non aggiornata](#batteria-non-aggiornata-g-4). Dove il secondo giro ha cambiato una voce del primo c'è scritto **→**.

## In breve

- **Gli avvisi si vedono sempre.** Senza brano prendono il posto di «Seleziona qualcosa da ascoltare». Con un brano stanno
  sotto il titolo; se non c'è posto per tutti e due si alternano, l'avviso per primo. Le frasi lunghe scorrono fino in
  fondo. Toccando la capsula, l'avviso è intero in cima alle opzioni.
- **Spegnere «Tieni sull'orologio» chiede conferma**, ma solo se c'è già qualcosa di scaricato.
- **«Aggiungi alla coda»** è nelle opzioni del brano e tenendo premuta la riga di un brano. L'avviso («In coda: Correnti») compare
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
| **F-38** | Due scelte separate | Decide il telefono, come per il canale; l'orologio la mostra («Attivo · Si sceglie sul telefono»). Con un telefono vecchio torna l'interruttore dell'orologio. **→** revisione 4 e 5 | `wear-protocol/Hello.kt`, `update/AutoUpdatePrefs.kt`, `WatchUpdater.kt`, `PhoneLink.kt`; telefono `wear/WatchUpdateCoordinator.kt`, `PhoneWearBridge.kt` | B `f_38_*`, `automaticUpdatesAreOptional*`, `changingAutomaticUpdates*` |
| **Aggiungi alla coda** | Il comando esisteva, il tasto no | Opzioni e righe dei brani (raccolta, cerca, libreria), anche come azione di TalkBack. Offline funziona per un brano già sull'orologio | `common/AddToQueue.kt`, `playback/PhoneRemote.kt`, `standalone/LocalControls.kt` | B (4), `aSongIsInTheQueueOnlyWhenThePhoneSaysSo` |
| **Ripeti** | «Attivo» | «Tutti i brani» | `more/MoreScreen.kt` | C `repeatNames*` |
| **M-1** | Un elenco vecchio restava vecchio | Si tira giù in Uscita audio e nelle sezioni della Libreria. **→** In Home no: quel gesto riporta al lettore. La Home si aggiorna da sola a ogni ritorno | `HomeScreen`, `OutputScreen`, `SectionScreen` | C `m_1_*`, `OrologioGesturesTest` |
| **M-3** | Raccolta non disponibile: solo indietro | «Riprova»; anche nelle sezioni e in «Aggiungi a playlist» | `browse/LibraryContent.kt` | C `m_3_*` · `raccolta-non-disponibile` |
| **M-4** | Nessun segno | Il brano che suona è segnato come nella coda | `browse/ContextScreen.kt` | C `m_4_*` · `raccolta` |

## Secondo giro: G3-bis

Prove: `OrologioRoundEdgeTest` (**R**), a 192 e 240 dp col testo al 100, 130 e 200 %.

| Voce | Prima | Adesso | File | Prova / immagine |
|---|---|---|---|---|
| **G3b-01** | Ultima riga tagliata dal bordo («on ora»), anche negli interruttori nuovi; interruttore sulla barretta | **Un involucro solo** per tutti gli elenchi: in fondo c'è un quinto di schermo libero, così l'ultima riga arriva dove il cerchio è largo. Interruttori 4 dp più dentro. Vale a ogni misura del testo, anche quando l'engine toglie le icone | `ui/common/RoundList.kt` | R `g3b_01_*` · `timer-fine`, `dati-mobili-fine`, `download-fine` |
| **G3b-02** | Righe del Timer a 35 dp | Mai sotto 48 dp | stesso file | R `g3b_02_*` |
| **G3b-03** | Tasti del dialogo tagliati | «Togliere il Mi piace?», nome del brano su una riga, senza icona. Tasti interi al 130 %, al 200 % si scorre | `player/LikeActions.kt` | R `g3b_03_*` · `dialogo-preferiti-lungo` |
| **G3b-12** | Puntini e parole spezzate a 192 dp e 130 % | 21 nomi corti nelle otto lingue («Timer», «Radio del brano», «Installa da solo»…). Una prova misura ogni nome: due righe al massimo, nessuna parola più larga della colonna | `strings_orologio.xml` | `OrologioNamesTest` (8 lingue) |
| **G3b-14** | L'elenco si apriva già scorso | **Riprodotto**: capitava sempre col telefono lontano. Finché nessuno scorre, torna in cima | `RoundList.kt` | R `g3b_14_*` · `sezione`, `aggiungi-a-playlist` |
| **G3b-15** | Cerca vuota dopo la tastiera | Torna indietro | `SearchScreen.kt` | R `g3b_15_*` |
| **G3b-16** | Artista lontano dal titolo | Sotto il titolo. Al 200 % su 192 dp resta il solo titolo, altrimenti i tasti si schiacciano | `PlayerTile.kt` | `riquadro` |
| Anelli batteria | Tagliati a sinistra | A posto con l'involucro | `RoundList.kt` | `batteria-fine` |

**Per togliere il rimedio** quando ci pensa l'engine: `RoundList.kt` è l'unico posto. `WatchList`, `WatchRow` e
`WatchToggle` hanno gli stessi parametri dei pezzi dell'engine; nessuna schermata aggiunge spazio per conto suo.

## Secondo giro: revisione

| N. | Che cosa cambia | File | Prova |
|---|---|---|---|
| **1** | Home senza «tira per aggiornare». Chiede di nuovo a ogni ritorno sulla pagina o nell'app, se i dati hanno più di due minuti; «Riprova» resta. In Uscita audio e nelle sezioni ho provato il dito anche di traverso verso destra: si torna indietro e non parte nessuna richiesta | `HomeScreen.kt`, `WatchRoot.kt` | `OrologioGesturesTest`: quella della Home cade sul codice di prima |
| **2** | L'orologio passa dalla strada con conferma del telefono (vedi sotto) | `PhoneWearBridge.kt`, `I11WearCommandExecution.kt` | `aSongFromTheWatchIsQueuedOnlyWhenItIsThere`, `WearQueueAnswerTest` |
| **3** | Dopo la pausa lunga torna la coda intera, con i brani aggiunti a mano, dal brano e dal secondo giusti. Aggiungere col motore spento lo sveglia prima, invece di dire «Non trovato» | `LocalControls.kt` | `LocalQueueTest` (6), con sessione e controller Media3 veri |
| **4** | La scelta (e il canale) sta anche nei dati condivisi, `WearPaths.PHONE`: arriva da sola. Se non parte resta in attesa e va col messaggio dopo. Saluto e dato portano l'ora della **scelta**: vince la più nuova, da qualunque parte arrivi. Con due telefoni vale quello sentito per ultimo | `Hello.kt`, `WatchUpdateCoordinator.kt`, `AutoUpdatePrefs.kt`, `PhoneLink.kt` | B `f_38_*`, `aChoiceNobodyCouldBeTold*` |
| **5** | Telefono non trovato, o non sentito da 7 giorni: torna l'interruttore, dalla posizione lasciata dal telefono. Da solo non cambia niente. Se il telefono torna, decide di nuovo lui | `AutoUpdatePrefs.kt`, `MoreScreen.kt` | B `f_38_withThePhoneGone*`, `*NotHeardForAWeek*` |
| **6** | «In coda: Correnti». Titoli oltre 28 caratteri accorciati | `AddToQueue.kt` | B `twoSongsInARow*` |
| **7** | Senza account: «Apri Fluidify sul telefono per far accedere l'orologio», niente arco e niente attesa infinita | `LibraryContent.kt` | `withNobodySignedIn*` · `sezione-senza-account` |
| **8** | Con un avviso il motivo prende il posto del numero, si legge intero, e la pagina scorre se serve | `VolumeScreen.kt` | `OrologioVolumeEdgeTest` in francese · `volume-versioni-diverse_*_fr_*` |

Prove aggiunte: F-27 col dito, prima volta e ritorno dalle impostazioni (`OrologioPermissionTest`); ghiera su un volume fisso
(`turningTheBezelOnAFixedVolumeIsAnswered`). Immagine della riga «Si sceglie sul telefono»: `altro-aggiornamenti-dal-telefono`.
Il commento di `fluidifyTileColors` ora dice il vero. F-30 non è di questo ramo.

### Coda: che cosa dice l'orologio

| Che cosa è successo | Che cosa si legge |
|---|---|
| Il brano è in coda, o la cassa l'ha confermato | «In coda: …» |
| Il telefono suona i suoi file | «Il telefono sta suonando i suoi file» |
| Mandato, ma nessuno ha confermato (collegamento perso, cassa lenta) | «Non so se è entrato: guarda la coda» |

Una cassa può metterci 35 secondi, il telefono ne ha 8 per rispondere all'orologio. Allo scadere la richiesta già partita va
avanti: dire «non riuscito» sarebbe falso quanto «aggiunto».

**File di altri.** La strada con conferma aperta all'orologio (`MediaBrowseTree.enqueue`) c'era già nel ramo
`t3/fluidify-riproduzione-21-12`. Per non scriverne una seconda ho preso i due commit che la fanno, così come sono: `d35b7639` (qui `5120e797`) e
`51f3cba3` (qui `66b0a038`). Toccano `MediaBrowseTree.kt`, `PlaybackSelection.kt`, `I06PlaybackIngress.kt`, una riga di
`MainActivity.kt` e `strings_rete.xml`; portano anche la scelta delle playlist dall'orologio (R-2) e l'avviso R-24. Non ho preso il pezzo che lascia passare Play e le
liste mentre Soloist si ricollega: dipende da un altro commit di quel ramo. `PlaybackService.kt` non è toccato.

**All'unione con quel ramo** c'è un conflitto solo, di una riga, in `PhoneWearBridge.kt`: tenere
`return queueFailure(refused)`, non `AckErrors.INTERNAL`.

## Batteria non aggiornata (G-4)

Dopo 5 minuti senza notizie il valore resta, sbiadito, con «20% · non aggiornata». TalkBack lo legge. Mai il fulmine. Se le
cuffie si scollegano sparisce, come prima. Immagini: `batteria-non-aggiornata`.

- Campo nuovo facoltativo `AirPodsBatteryLevel.stale`. Con un orologio vecchio non cambia niente: scarta il dato dall'età. Con
  un telefono vecchio il valore resta sbiadito finché il telefono manda il messaggio successivo, poi sparisce.
- In `app/` è cambiato solo `AirPodsBatteryProjection.kt`. La regola è la stessa di `batteryReading` nel ramo AirPods: stessa
  connessione ancora aperta, 300 secondi, niente carica.
- Prove: `I15AirPodsBatteryFreshnessTest`, `I15AirPodsBatteryProjectionTest`, `I15AirPodsBatteryCodecTest`, B `g_4_*`. Tre
  prove dicevano «dopo 5 minuti sparisce»: ora dicono il contrario, per la decisione di Alessio.

**Da riguardare dopo l'unione col ramo AirPods** (nessun conflitto):
- Il telefono accetta come connessione aperta anche gli stati `CONNECTED` e `HANDSHAKE_SENT`; l'orologio solo `SUBSCRIBED`. In
  quei momenti il telefono può mostrare un valore che l'orologio non ha.
- La custodia: sul telefono, a cuffie scollegate, resta l'ultimo valore salvato. All'orologio non arriva.
- Le parole: telefono «Non aggiornata», orologio «non aggiornata». Se una cambia, cambiare anche l'altra.

## Compatibilità

Campi e dati nuovi, tutti facoltativi: `Hello.autoUpdate`, `Hello.settingsSetAtEpochMs`, il dato `PhoneSettings`,
`AirPodsBatteryLevel.charging` e `.stale`, due motivi di rifiuto della coda. Le prove li leggono nei due versi. Un orologio
vecchio ignora il dato nuovo; con un telefono vecchio l'orologio torna alle sue scelte.

## Diverso da come diceva la revisione

- **G3-01.** Il difetto c'è, ed è come lo descrive (immagini in `orologio-prima`); la prova proposta invece non lo vedeva
  (vedi «Corse»).
- **G3-42.** G3 dice che il tasto accanto al cuore annuncia la pressione lunga. Non è così: l'etichetta stava su un
  riquadro esterno, non sul tasto che TalkBack raggiunge. La prova cadeva anche per quel tasto. Corretti tutti e due.
- **G3b-01.** Non basta il margine più largo ai lati: è l'ultima riga che deve poter salire.
- **M-1, Libreria.** La prima pagina della Libreria è un menu fisso, non c'è niente da aggiornare. Il gesto è nelle sue
  sezioni.
- **G3-18.** I calcoli erano giusti. Senza il cuore, però, Wear lasciava margini più larghi e tagliava «Successivo»: visto
  sulle immagini e corretto.

## Cose da sapere

- Chi aveva spento gli aggiornamenti automatici **solo sull'orologio** e li ha accesi sul telefono, da ora li riceve: vale la
  scelta del telefono.
- Al 200 % su 192 dp qualche parola lunga va ancora a capo a metà. Al 130 % i nomi no; può capitare nelle spiegazioni lunghe
  in tedesco. L'engine non divide in sillabe.
- I nomi corti sono stringhe nuove: quelle vecchie restano, alcune ormai senza uso (`unlike_confirm`, `sleep_timer`…).
- In tedesco la voce «Coda» delle opzioni ora è «Als Nächstes»: «Warteschlange» non ci sta. Il titolo della pagina resta.
- Sempre a 192 dp e 130 %, nel disco del volume del lettore il nome del dispositivo arriva al bordo. C'era già, non è nelle
  voci assegnate.

## Richieste all'engine (non modificato)

1. Spazio in fondo agli elenchi e righe da 48 dp (G3b-01, 02): poi `RoundList.kt` si toglie.
2. `FluidGlassDisc`: un nome per la pressione lunga (`onLongClickLabel`), da mettere sul nodo del tasto.
3. `FluidWearPill`: `enabled`. Per i tasti spenti la pillola è disegnata nell'app.
4. `FluidWearConfirmDialog`: righe massime per il testo sotto la domanda. Oggi il titolo è accorciato nell'app.
5. `FluidWearToggleRow`: l'icona occupa 24 dp, nelle righe comuni 40, e le etichette non si allineano. Per questo Casuale non
   ha icona, come gli altri interruttori.
6. Parole dei dialoghi e del «tira per aggiornare» solo in inglese e italiano. Le altre sei lingue stanno in
   `strings_orologio.xml`.
7. Divisione in sillabe nei titoli delle righe.
8. Resta E-1 (`FluidWearToast` taglia a 3 righe senza segno).

## Da guardare su un orologio vero

1. Telefono lontano, con e senza brano: l'alternanza fra titolo e avviso, e se il ritmo è comodo da leggere.
2. TalkBack sul cuore e sull'uscita audio: nome, tocco e pressione lunga.
3. Tirare giù col dito e con la ghiera in Uscita audio e Playlist. Dalla Home, tirare giù riporta al lettore.
4. Tenere premuta la riga di un brano: vibrazione, avviso, e il brano subito dopo quello in corso. Anche col telefono
   spento (deve dire che non è riuscito).
5. Spegnere «Tieni sull'orologio» con brani scaricati.
6. Il riquadro cambia colore col brano e i tasti si premono bene.
7. AirPods in custodia: il fulmine sull'orologio.
8. Telefono: spegnere «Aggiornamenti automatici» con l'orologio spento, riaccenderlo e guardare Altro senza aprire altro.
9. Una cassa che non accetta il volume: pagina Volume e ghiera nel lettore.
10. Coda con una cassa o un PC che suona, e con un file del telefono.
11. Orologio da solo: brano in coda, tre minuti di pausa, Play.
12. AirPods collegati e fermi per più di 5 minuti: valore sbiadito, uguale al telefono.
13. Fine degli elenchi al polso: ultima riga intera e toccabile, anche con «Rimuovi animazioni».

## Corse

Tutte dalla coda condivisa della VM.

| Corsa | Che cosa | Esito |
|---|---|---|
| `fy-or2112-rosse2` | le prove C sul codice vecchio | 33 prove, **31 cadute** come dovevano. Le due verdi sono l'avviso a 216 e 240 dp col testo al 100 %, che ci stava già |
| `fy-or2112-mutazioni` | sette difetti rimessi apposta in una copia (niente conferma, scelta del telefono ignorata, coda detta riuscita comunque, riquadro indaco, cuore sulle puntate, «0 di 0», «Dato ignoto») | sette prove cadute, una per difetto |
| `fy-or2112-finale` | tutto `:wear` e `:wear-protocol` | verde: **253** e **99** prove |
| `fy-or2112-app-orologio` | `dev.lelonio.square.wear.*` in `:app` | verde: **92** prove |

Secondo giro:

| Corsa | Che cosa | Esito |
|---|---|---|
| `fy-or2112-rosse4` | R sul codice del primo giro | 42 prove, **38 cadute**. Le quattro verdi: l'ultima voce di Altro al 100 e 130 %, che ha l'icona |
| `fy-or2112-rosse6` | dito e coda: gesto della Home sul codice di prima; coda ricordata come prima e motore non svegliato, rimessi apposta | cadono il gesto della Home e **4 su 6** della coda. Verdi le altre due e il ritorno a destra, che non erano rotti |
| `fy-or2112-finale2` | tutto `:wear` e `:wear-protocol` | verde: **335** e **100** prove |
| `fy-or2112-app3` | `dev.lelonio.square.wear.*`, `I06*` e `PlaybackSelectionTest` in `:app` | verde: **135** prove. La corsa prima (`app2`) ne aveva una caduta: una prova rimasta indietro nel primo dei due commit presi, sistemata col secondo |

I punti 2, 4 e 5 della revisione usano pezzi che prima non esistevano: le loro prove non si potevano compilare sul codice
vecchio, quindi lì non c'è una corsa rossa.

La prova pronta in G3 per G3-01 era verde anche sul codice sbagliato: per TalkBack la capsula è un nodo solo, e quel nodo
si porta dietro le parole della riga scartata. Ora si conta quante volte la riga è davvero sullo schermo.

Le immagini di riferimento sono rigenerate in un commit a parte, guardate una per una (42). Oltre alle correzioni cambiano
l'ora e il viola, che ora è l'indaco del marchio: le vecchie erano precedenti.
