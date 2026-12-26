# Orologio: correzioni del 21/12/2026

Ramo `t3/fluidify-orologio-21-12`, da `52f60cfa`. Fluid Engine R39.1, non toccato.
Voci di `APP-21-12/G3.md` e `F.md`; le decisioni sono in `APP-21-12/DECISIONI.md`.

Prove: `OrologioCorrectionsTest` (**C**), una per difetto, fatte cadere sul codice vecchio;
`OrologioBehaviourTest` (**B**), per quello che prima non esisteva. Immagini a 192, 216 e 240 dp, testo 100 e 130 %,
italiano e tedesco: `verifiche-private/fluidify-revisione-app-21-12/orologio-dopo/` (le stesse sul codice vecchio in
`orologio-prima/`). Dopo G3-bis sono rifatte tutte anche al 200 %, con la cima (nome), un passo (`-2`) e il fondo
(`-fine`) di ogni elenco.

Il lavoro è in tre giri, più un [giro breve](#giro-breve-22-dicembre) dopo l'unione della riproduzione: prima G3 e F; poi [G3-bis](#secondo-giro-g3-bis), la [revisione indipendente](#secondo-giro-revisione)
e la [batteria non aggiornata](#batteria-non-aggiornata-g-4); infine il [ricontrollo](#terzo-giro-ricontrollo). Dove un giro dopo ha
cambiato una voce di prima c'è scritto **→**, o lo dice il terzo giro.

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
| **G3b-12** | Puntini e parole spezzate a 192 dp e 130 % | 21 nomi corti nelle otto lingue («Timer», «Radio del brano», «Aggiorna da solo»…). Una prova misura ogni nome: due righe al massimo, nessuna parola più larga della colonna | `strings.xml`, `strings_orologio.xml` | `OrologioNamesTest` (8 lingue) |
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

## Terzo giro: ricontrollo

Punti di `REV-OROLOGIO-2.md`, un commit per punto.

| N. | Prima | Adesso | File | Prova |
|---|---|---|---|---|
| **1** | Svegliato per la coda, un «Mi piace» o Casuale, il motore restava acceso | Appena il lettore è pronto e non suona, parte il conto dei due minuti | `standalone/LocalControls.kt` | `LocalQueueTest` `wokenOnlyFor*` |
| **1** | Se il telefono riprendeva la musica mentre l'orologio aspettava il motore, il lettore dell'orologio tornava su | Chi aspettava si ferma: il lettore non riparte, e il brano va nella **coda del telefono**. Vale anche per una playlist ancora in lettura | `LocalControls.kt`, `playback/ActivePlayback.kt` | `aPhoneThatTakesTheMusicBack*`, `aListStillBeingRead*`, `aSongWaitingForTheWatch*` |
| **2** | Con Casuale la coda ricordata veniva rimescolata, e la playlist perdeva il suo ordine | Si salvano lista originale, ordine di gioco e posto; li rimette `applyShuffleOrder`, con la stessa `restore` del telefono | `standalone/WatchQueueMemory.kt` (nuovo), `WatchPlaybackService.kt` | `aShuffledQueue*`, `shuffleOnAList*` |
| **3** | A lettore spento la pagina Coda era vuota | Mostra la coda ricordata, senza svegliare niente | `LocalControls.kt`, `WearApp.kt` | `theQueueIsStillThere*` |
| **4** | Dopo aver tirato giù, «Non aggiornato» spingeva via il titolo | Conta dove l'elenco è rimasto, non se è stato toccato | `ui/common/RoundList.kt` | R `aListPulledDown*`, `aListLeftFurtherDown*` |
| **5** | Un comando rifiutato faceva sparire la batteria vecchia | Resta, finché non cambiano l'account o l'ora dell'orologio | `link/WatchState.kt` | `anAnswerOfThePhone*`, `aClockThatMoved*` |
| **6** | Al 200 % disco, pagina Volume e avviso tagliati | Il testo ha un limite in quei tre punti; a 216 dp anche l'ora. Il nome del dispositivo non tocca più il bordo nemmeno al 130 % | `ui/common/TextScale.kt` (nuovo), `VolumeOverlay.kt`, `VolumeScreen.kt`, `PlayerScreen.kt` | `OrologioLargeTextTest` (192, 216, 240 dp) |
| **7** | Nomi diversi per la stessa cosa | Vedi sotto | `strings*.xml` | `OrologioNamesTest` |
| **8** | «Riprova» sotto i 48 dp col testo grande; i sette giorni contavano solo l'app aperta | Righe dell'app da 48 dp; vale l'ultima volta che il telefono si è fatto sentire, musica compresa | `RoundList.kt`, `update/AutoUpdatePrefs.kt`, `WatchSelfUpdateWorker.kt` | R `askingAgainIsAThumbHigh`, B `f_38_aPhoneNotHeard*` |

**Trovato guardando le immagini nuove: gli avvisi brevi.** Già al 130 % quasi tutti perdevano la fine («Per suonare sull'orologio serve Spotify»),
al 200 % il senso. Ora l'avviso usa il testo più grande con cui si legge intero, fino alla misura normale
(`ui/common/WatchNotice.kt`, prova `aShortNoticeIsReadToItsEnd`). **Restano tagliate a ogni misura le due frasi lunghe di Spotify**
(`key_refused`, `key_refused_account`, 82-137 lettere): il riquadro dell'engine ha tre righe. O si accorciano, o se ne occupa l'engine (E-1).

**Nel punto 1 c'è una cosa in più.** Un orologio a riposo non sapeva leggere una playlist che non aveva scaricato: diceva subito che non
riusciva. Col motore che ora si spegne più spesso sarebbe capitato di più, quindi prima lo sveglia (`aListPickedAfterARest*`).

**Come funziona adesso la coda ricordata.** La tiene `Standalone`; il servizio che rinasce la rimette nel lettore prima che qualcuno si agganci, e la
passa al motore quando è acceso. Premere Play prima che il motore ci sia fa partire la musica appena arriva. Se intanto arriva la musica
del telefono, la coda ricordata si butta. Il lettore di `LocalQueueTest` è quello vero (`LibrespotPlayer` e `PlayQueue`): di finto resta solo il motore.

### Nomi

- Aggiornamenti: «Aggiorna da solo», e nelle altre lingue le parole del telefono in breve («Auto-Update», «Mise à jour auto», «Otomatik güncelle»…).
- Coda: in tedesco l'avviso manda ad «Als Nächstes», in hindi tutto dice «कतार».
- «Riprova» in tedesco: «Nochmal». Download in francese: «Téléchargés», perché sul telefono sono «Téléchargements».
- **Diciassette nomi `orologio_name_*` non ci sono più**: il testo corto sta nel nome vecchio, che così torna in uso. Tolte `unlike_confirm` e
  `wf_i15_headphones`. Dove «testi» aveva già cambiato una di quelle frasi vale la sua («Radio», «Spegni timer»).
- `repeat_all` ha nome e testo del ramo «testi». Le dieci frasi senza uso di prima sono ancora lì, come chiesto.

### Unione col ramo «testi»

Gli otto `wear/.../values*/strings.xml` vanno in conflitto, perché i due rami cambiano righe vicine. Non serve risolverli a mano: nella cartella della
revisione c'è `unione-testi-orologio.py`, che prende il file di «testi» e ci mette i 19 nomi corti.

```
python3 unione-testi-orologio.py <commit orologio> <commit testi>
git add wear/src/main/res
```

Provato in una copia: nessun altro conflitto, nessuna frase senza uso, nessuna mancante nelle otto lingue. Sono gli stessi controlli di
`WearStringsTest`, rifatti con uno script: la prova vera va lanciata dopo l'unione. Con `airpods` e `lettore` nessun conflitto; con `riproduzione` sempre quella riga.

### Limiti

- **Se Wear chiude l'app durante la pausa, la coda ricordata si perde**: sta solo in memoria. Play allora non ha niente da riprendere. Non corretto, come deciso.
- Al 200 % su 192 dp alcuni titoli di pagina francesi finiscono coi puntini («Ajouter à une playl…», «Votre bibliothè…»). Nel riquadro vuoto la frase
  «Choisissez quelque chose à écouter» è tagliata già al 130 %.

## Giro breve (22 dicembre)

Punti di `REV-OROLOGIO-3.md`, sopra `t3/fluidify-4` a `5a11850f`, col lettore comune definitivo.

| N. | Prima | Adesso | File | Prova |
|---|---|---|---|---|
| **1** | Una playlist scaricata, scelta a orologio fermo, restava in attesa per sempre | Il lettore comune ora rimanda anche la lista che il motore spento aveva rifiutato (B-9). In più il motore non si spegne più fra un servizio e il successivo. Se non parte, si legge perché, il tasto torna su Play e il Play dopo riprova | `standalone/WatchPlaybackService.kt`, `WatchEngine.kt`, `LocalControls.kt` | `aListPickedBefore*`, `aListPickedAtRest*`, `anEngineThatDoesNotStart*` |
| **2** | Dopo un riposo i brani in coda passavano nella playlist scelta dopo | Restano nella coda in cui erano | `LibrespotPlayer.restore` (un parametro, il telefono non cambia), `WatchQueueMemory.kt` | `aSongAddedBeforeARest*` |
| **3** | I due minuti potevano scadere mentre l'orologio leggeva una lista | Ogni richiesta li fa ripartire | `LocalControls.kt` | `aListAskedFor*`, `aSongAskedFor*` |
| **4** | Play premuto e brano che non arriva: il motore non si spegneva più | Dopo quindici minuti senza musica l'orologio si riposa (al più diciassette, il controllo è ogni due; dal 26/12 dopo i quindici la musica non parte più da sola, ma con l'orologio che dorme non è ancora provato). Brano e coda restano, col tasto Play | `LocalControls.kt` | `aSongThatNeverComes*` |
| **5** | Il secondo riposo senza rete perdeva i secondi | Già risolto dal lettore comune (R-3): qui c'è la prova che lo tiene fermo | nessuno | `aSongThatNeverLoaded*` |
| **6** | «Impostazioni Bluetooth» tagliato in tedesco e portoghese | **Non fatto**: la frase è in `strings.xml`, del ramo dei testi. Vedi sotto | | |
| **7** | L'ultima playlist restava anche cambiando account | Si dimentica con la credenziale | `WatchAuth.kt`, `StandalonePrefs.kt` | `anotherAccountDoesNotResume*` |

**Il servizio vero.** `WatchPlaybackServiceTest` avvia `WatchPlaybackService`, il motore dell'orologio, la sessione e il lettore. Di finto c'è solo
la libreria nativa (`NativeBridgeShadow`), che come quella vera non prende niente finché non è partita. Non è provato che il motore resti acceso fra un
servizio e l'altro: serve l'orologio.

**Punto 6, frasi proposte** per il ramo dei testi, in tre righe a 192 dp: tedesco «Bluetooth lässt sich nicht öffnen», portoghese «Não abriu os ajustes de
Bluetooth». Poi va aggiunta `headphone_picker_unavailable` all'elenco di `aShortNoticeIsReadToItsEnd`, che gira in tedesco.

### Che cosa cambia sull'orologio col lettore comune nuovo

| Cosa | Sull'orologio | Dove |
|---|---|---|
| Chi suona (C-4, C-5) | Giusto. Un PC in pausa non blocca più Play; uno che suona tiene la musica anche alla fine di un brano scaricato | |
| Volume | Come prima: l'orologio non chiama `setConnectVolume`, quindi un PC abbassa i campioni e non il volume di sistema | `NativeBridge.kt`, `setConnectVolume` |
| Brano scelto da Spotify a fine lista (C-6) | **Era sbagliato, corretto.** Il lettore lo richiedeva, ma il servizio scartava la seconda richiesta | `WatchPlaybackService.kt`, `adoptPlayingTrack` |
| Limite dell'attesa | **Mancava.** Quello di un'ora lo mette il servizio del telefono; qui valgono i quindici minuti del punto 4. Dal 26/12 lo mette anche il servizio dell'orologio | `LibrespotPlayer.kt:1606`, `waitIsOver` |
| Brani tutti non disponibili (C-3) | **Da fare.** La musica si ferma senza dire perché: `WearApp` non risponde a `onNothingPlayable`, e sull'orologio non c'è la frase | `LibrespotPlayer.kt:1737`, `WearApp.kt` |
| Attesa della rete | **Da fare.** Il tasto resta su pausa e non c'è scritto che si aspetta. Mancano le frasi | `LibrespotPlayer.kt:1595`, `waitingForSong` |
| Play con un PC che suona e il motore vuoto | **Da fare.** Il tasto torna su Play e basta; sul telefono compare l'altro dispositivo | `LibrespotPlayer.kt:1527`, `leaveTheMusicElsewhere` |
| «C'è rete?» | **Da fare, raro.** Il lettore guarda la rete principale di Android, l'orologio a volte usa un Wi-Fi chiesto apposta. Allora un brano difettoso si aspetta invece di essere saltato | `LibrespotPlayer.kt:3507`, `NetworkBroker.select` |

L'ultimo si risolve in una riga nel costruttore del lettore: `networkPresent = { app.standalone.network.route.value != Route.NONE }`. È il costruttore che sta
cambiando il ramo «coerenza», quindi non l'ho toccato.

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

- **Dalle correzioni del 26/12 per la 3.0.2**, scritte ma mai compilate né provate: «Ascolta qui» aspetta le cuffie tre secondi, poi
  dice «Collega le cuffie»; una pausa o un'altra scelta fatta intanto, anche sul telefono, annulla il tocco senza avviso.
  Una telefonata tiene pronto il lettore per un quarto d'ora al massimo.
- Chi aveva spento gli aggiornamenti automatici **solo sull'orologio** e li ha accesi sul telefono, da ora li riceve: vale la
  scelta del telefono.
- Al 200 % su 192 dp qualche parola lunga va ancora a capo a metà. Al 130 % i nomi no; può capitare nelle spiegazioni lunghe
  in tedesco. L'engine non divide in sillabe.
- In tedesco la voce «Coda» delle opzioni ora è «Als Nächstes»: «Warteschlange» non ci sta. Il titolo della pagina resta.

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
8. E-1: `FluidWearToast` taglia a 3 righe senza segno. L'app rimpicciolisce il testo, ma le frasi lunghe non ci stanno.
9. `failedItem` e `staleItem`: riga da 48 dp anche senza icona. Per ora le righe sono nell'app.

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
11. Orologio da solo, con Casuale: brano in coda, tre minuti di pausa, pagina Coda, Play. Poi un altro brano in coda senza Play: dopo due
    minuti l'orologio deve sparire dai dispositivi di Spotify.
12. AirPods collegati e fermi per più di 5 minuti: valore sbiadito, uguale al telefono.
13. Orologio da solo: tre minuti di pausa, poi una playlist scaricata. Deve partire da sola. Ripetere subito dopo il riposo.
14. Senza rete, Play su un brano non scaricato: dopo quindici-diciassette minuti l'orologio si riposa e il tasto è su Play.
15. Fine degli elenchi al polso: ultima riga intera e toccabile, anche con «Rimuovi animazioni».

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

Terzo giro (`app`, `core` e `wear-protocol` non sono cambiati):

| Corsa | Che cosa | Esito |
|---|---|---|
| `fy-or2112-rosse7` | i difetti dei punti 1-6 e 8 e degli avvisi brevi rimessi tutti insieme in una copia, sulle sei classi di prove toccate | 167 prove, **34 cadute**, almeno una per ogni difetto rimesso |
| `fy-or2112-finale4` | tutto `:wear` e `:wear-protocol` | verde: **411** e **100** prove |

Non fatte cadere apposta: il brano che passa alla coda del telefono (`aSongWaitingForTheWatch*`), la playlist scelta a orologio
fermo (`aListPickedAfterARest*`) e Play premuto prima del motore (`playPressedBefore*`).

Immagini rifatte tutte (1.902). Nuove: undici avvisi brevi (`avviso-breve-*`, 192 dp, tre lingue) e tutte le pagine in francese a
192 dp. Guardate in fogli: gli avvisi brevi al 130 e 200 %, il francese, e i tre punti del testo grande.

Giro breve:

| Corsa | Che cosa | Esito |
|---|---|---|
| `fy-or2112-rosse10` | difetti dei punti 2, 3, 4, 5 e 7 rimessi in una copia, e il servizio che non rimette la coda | 34 prove, **9 cadute**: una o due per difetto |
| `fy-or2112-rosse8` | gli stessi, più il lettore comune che non rimanda la lista rifiutata (punto 1) | 26 cadute su 34: quel difetto ferma anche l'inizio di quasi tutte le altre prove |
| `fy-or2112-rosse9` | il servizio che non dà la coda al motore e non riprova | 4 prove del servizio, tutte cadute |
| `fy-or2112-breve2` | tutto `:wear`, `:wear-protocol` e `:core` | verde: **422**, **100** e **70** prove |

Senza prova: il motore che resta acceso fra un servizio e l'altro (`WatchEngine`) e la seconda richiesta del brano scelto da
Spotify (C-6). `:app` non l'ho rifatto: di suo non è cambiato niente, e `restore` ha solo un parametro in più col valore di prima.

I punti 2, 4 e 5 della revisione usano pezzi che prima non esistevano: le loro prove non si potevano compilare sul codice
vecchio, quindi lì non c'è una corsa rossa.

La prova pronta in G3 per G3-01 era verde anche sul codice sbagliato: per TalkBack la capsula è un nodo solo, e quel nodo
si porta dietro le parole della riga scartata. Ora si conta quante volte la riga è davvero sullo schermo.

Le immagini di riferimento sono rigenerate in un commit a parte, guardate una per una (42). Oltre alle correzioni cambiano
l'ora e il viola, che ora è l'indaco del marchio: le vecchie erano precedenti.
