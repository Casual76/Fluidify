# Fluidify 4.0 · Riscontro della prova sul Galaxy Tab S9

Lavoro del 14–15 dicembre 2026 su `t3/fluidify-difetti-tab`, dalla base `b903c70b`.
Ho usato [il rapporto dell'operatore, T0–TR](../ESITI-TAB-4-0.md), il codice e prove sulla VM Linux.
Le 64 catture sono sull'altro computer. Nessun dispositivo usato. Il sottomodulo Fluid Engine
resta a R38, `2f13ea06`. Le modifiche a librespot sono nel codice Rust vendorizzato da Fluidify.

**D1 resta da confermare.** Ho riprodotto la pausa esterna, la perdita del dispositivo e il Play.
Anche sulla base, il player conserva il primo brano a 16 s. Ho riprodotto e corretto un tocco sul
bordo di Play che sbagliava azione. Non ho ottenuto il passaggio al nono brano con quel tocco.
**D7 ha una prova di regressione** sul lavoro di Compose a riposo. Non c'è una seconda misura
di `gfxinfo` e non si può dedurre dai dati di T2 quanta parte del tempo sia trascorsa in pausa.

## Decisioni voce per voce

I numeri V riprendono la sezione «Difetti visivi in tutta l'app». Dove una voce unisce problemi
diversi, ogni riga ha una sola attribuzione. «Prova» distingue i test automatici dalla lettura del
codice e dalle misure ancora da fare.

| Voce | Attribuzione | Intervento o motivo | Prova |
|---|---|---|---|
| D1 · Play dopo la pausa Connect | App, parziale | Bersaglio di Play e Avanti esteso a 52 dp nella fascia di 56 dp, Play a 48 dp nella barra compatta. Registro separato per trasporto, selezione e ripresa da disco. Nessun cambio alla precedenza delle code o al recupero d'avvio. | `InactiveDeviceResumeTest` con 50 brani e con la sessione Media3 reale, `TabPlaybackTest.miniPlayKeepsTheTapAboveTheNinthRow`. Dettagli sotto. |
| D2 · Indietro in 3,85 s | App, Rust | Il comando locale sceglie sempre l'elemento precedente. La soglia dei 3 s vale ancora per il comando generico da Connect. | `previous::tests` a 0, 2.999, 3.000 e 26.000 ms. Tempo reale da rimisurare. |
| D3 · Colore in pausa | Non difetto | La copertina ha priorità finché c'è un brano. Il caso «musica ferma» del calcolo è il lettore vuoto, oppure l'assenza del colore. Con copertina neutra si usa l'accento dell'app. | `SquareApp` passa `accent.takeIf { playback.hasItem }` al tema e alla barra. [PRESTAZIONI, M3](PRESTAZIONI.md), [R28, Copertina](../engine/R28.md), [prove A2 e A28](../PROVE-SESSIONE.md), `TabSelectionAccentTest`. Attesa corretta in T3. |
| D4 · Store installato, nessuna indicazione | App | Quando manca il provider la riga spiega che serve aggiornare Pampa Store. Se il provider c'è ma il vetro condiviso manca, dice che le modifiche valgono solo qui. Il ritorno allo Store compare solo per un'eccezione a un valore condiviso. | `SharedGlassControlTest` con pacchetto assente, 1.9.1 senza provider, provider presente, valore condiviso ed eccezione. |
| D5 · Trascinamento sul mini player | Non difetto | La fascia è il punto di partenza del gesto verticale di apertura. Avanti e Play cedono il trascinamento a quel gesto. La lista è sotto una superficie separata e non riceve quel contatto. | `SquareApp`, `draggable` sul contenitore, `FloatingMiniPlayer` con `YieldsToScroll`, `PlayerMorph`. T5 ora chiede di verificare anche l’apertura del lettore. |
| D6 · Karaoke | App | Il tocco attiva la riduzione della voce al 50% la prima volta, poi riprende l'ultimo livello positivo del controllo. Un altro tocco spegne l'effetto. Il trascinamento lo regola. La chiusura a tempo riguarda la capsula. Traduzione sale insieme al cursore. | `TabPlaybackTest`, `I13PlayerAccessibilityTest`. Prima il valore restava a zero e i due bersagli si sovrapponevano. |
| D7 · Disegno continuo | App | Fermati l'anello di attesa senza richiesta di Play e il ciclo dell'aura in pausa o coperta. Niente secondo vetro del mini player senza luce. Ridotti i risvegli durante l'ascolto e sospesa la lettura delle immagini video in pausa. | `TabPlaybackTest` con orologio controllato e osservatore delle modifiche Compose, `SkeletonBreathComposeTest`. Limiti sotto. |
| V1 · Nome e avatar | App | Uso il nome del profilo verificato o la sua cache per account, anche online. Scarto il vecchio ripiego uguale all'ID. Senza nome resta solo Spotify. Senza foto mostro una sagoma proporzionata al cerchio. | `TabPlaybackTest.accountIdIsNeverAProfileName` e `missingArtworkNeverFillsTheTileWithAnOversizedInitial`. |
| V2 · Home e Cerca | App | Una fascia sfumata separa il marchio compresso dal contenuto. In Cerca gli spazi delle barre delimitano la lista anche dopo lo scorrimento. | `HomeTopBar`, `SearchScreen` e prove di navigazione e ricerca. Verifica visiva residua sul Tab. |
| V2 · Statistiche | Engine | La pagina usa titolo e barra di `FluidScreen`. La protezione del titolo compresso appartiene al componente condiviso. | Lettura di `ListeningStatsPage` e `FluidScreen`. FY-81. |
| V3 · Riga leggibile nel menu | Engine | Il menu passa per il portale e il materiale standard del pannello. | `RootTrackMenu`, `FluidGlassModalHost`, `GlassMaterial`. FY-82. |
| V4 · Larghezza del foglio | Non difetto | R38 limita la larghezza dei fogli su schermi ampi per tenere le righe leggibili. | `FluidSheetMaxWidth` in `FluidGlassModalSheet`. |
| V4 · Foglio a sinistra e testo sottostante | Engine, da confermare | Fluidify chiede i due livelli Medio e Grande senza posizionamento laterale. Il calcolo di R38 dovrebbe centrare il pannello. Il testo sottostante ricade nel problema del materiale. | `AddToPlaylistSheet`, `FluidGlassModalSheet`. FY-82 e FY-83. |
| V5 · Barra e campo Cerca | Engine per il testo leggibile | La barra riceve la pagina come fondo, secondo il contratto del vetro. Il secondo vetro della luce è ora assente a riposo. | `FluidFloatingTabBar` e `FloatingMiniPlayer`. FY-82. |
| V5 · Colore sfocato | Non difetto | La diffusione dei colori dello sfondo fa parte della resa del vetro. | `GlassDefaults.floatingTint` e fondo della pagina. |
| V6 · Parola sollevata e riga tagliata | App | In pausa resta la posizione di lettura, ma parole e righe tornano alla linea di base. La riga sulla copertina cambia in dissolvenza, senza attraversare i bordi della capsula. | `TabPlaybackTest.aWordSettlesOnPauseWithoutWaitingForTheNextWord`, `LyricsView`, `SungLine`. Resta da controllare il ritaglio visivo. |
| V7 · Luce viola | Non difetto sul video | Su Canvas e video è prevista una luce viola esplicita, indipendente dalla copertina. La cattura in bianco e nero è stata sovrascritta. | `CanvasAudioLightColor`, `lightContrast` in `PlayerScreen`. |
| V7 · Eventuale colore precedente | App, prevenzione | Colore e tavolozza sono legati all'URL attuale. Se la nuova immagine fallisce, lo sfondo lascia andare la vecchia. | Lettura di `ArtworkColor` e `AppBackdrop`. Il caso del Tab resta indeterminato. |
| V8 · Crediti | App | Tradotti dodici ruoli e sinonimi nelle otto lingue. Conservati i ruoli sconosciuti. Artista e Crediti usano le schede di vetro con l'inchiostro del testo. Il pulsante di apertura si chiama Info e annuncia la selezione. | `TabPlaybackTest.creditsTranslateKnownRolesAndPreserveUnknownOnes`, `AdaptivePlayerScreenshots.tabletLyricsAndCreditsToggleFromSameActionRail`. |
| V8 · Copertina selezionata sotto Info | Non difetto | Info è un pannello aperto dal suo pulsante sopra la vista Copertina. Le due schede scelgono solo tra Copertina e Testo. | `SaltoPlayerControlsTest` verifica esplicitamente apertura, Copertina selezionata e chiusura. |
| V9 · Artista doppio | App | Il registratore conserva i crediti Media3 separati. Divido le vecchie righe unite da virgola e spazio solo se il primo nome compare anche separatamente nel riepilogo. I nomi strutturati restano interi. | `ListeningRecorderTest`, `ListeningRepositoryTest` con la collaborazione di T5 e un gruppo con virgola nel nome. |
| V9 · Riepilogo parziale | App | Il messaggio occupa il proprio spazio sotto la lista, anche con testo grande. | `ListeningStatsPageTest` confronta il bordo inferiore della lista e quello superiore del messaggio, anche al 200%. |
| V10 · Impostazioni › App | App | Tema conserva la sua nota. Lo stesso cursore R38 ha un gruppo separato 16 dp più sotto. | `SettingsScreen.themeSection`, `GlassPreferenceRow`, `SharedGlassControlTest`. |
| V11 · Orologio | App | Il canale usa la stessa intestazione di sezione delle altre voci. Didascalie interne allineate a 16 dp, inclusi i 4 dp del componente. | Verifica del layout in `WatchSettings` e `FluidSectionFootnote`. |
| V12 · Cerca | App | La E esplicita è sulla riga dell'artista. Il bordo basso della lista si ferma prima del mini player e del campo. | `SearchHistoryUiTest.theExplicitMarkIsBesideTheArtistInsteadOfTheMenu` misura le coordinate e riprova il tocco. |
| V13 · Tessera grigia | App | Se manca una copertina e non si può comporre un mosaico, al posto dell'iniziale isolata compare una nota musicale. | `TabPlaybackTest` con titolo che inizia per I. Senza cattura non è identificabile la tessera originale. |
| V14 · Forma d'onda e maniglia | App | L'icona statica compare solo mentre suona il brano. La maniglia tiene conto del pannello laterale e degli 8 dp mancanti tra corsa di 12 dp e rientro di 4 dp. | `TabPlaybackTest.pausedTrackHasNoPlaybackBadge`, verifica geometrica di `FluidFastScroller`. |
| V15 · Lista dietro al lettore | App | Escluse dall'albero la pagina e la barra coperte, ripristinate alla chiusura. Le pagine senza lettore restano accessibili anche con una richiesta di apertura pendente. | `TabPlaybackTest.underlyingListLeavesTheTreeOnlyWhileCovered`. |
| V15 · Traduzione e Karaoke | App per la sovrapposizione | Corretta la disposizione in D6. I nomi e le azioni erano già presenti sui controlli, mentre le icone interne sono decorative. | `TabPlaybackTest.theExpandedDialLeavesTranslationReachable` e `I13PlayerAccessibilityTest`. |
| V15 · Ripeti e Precedente | Non difetto nell'albero Compose verificato | Ripeti espone i tre stati, Precedente è azionabile anche sul primo brano per ricominciare. Ho aumentato il contrasto del disco di Ripeti. Il mini player mostra Play e Avanti, con gesto orizzontale per tornare indietro. | `TabPlaybackTest.previousIsNamedAtTheStartAndRepeatReportsAllThreeStates`. L'esportazione Android 17 resta da verificare. |
| V15 · Interruttori e cursore | Non difetto nell'albero Compose verificato | La riga espone il ruolo di interruttore con il suo stato. Il cursore ha nome, intervallo e azione di regolazione. | `SharedGlassControlTest` cambia il valore del cursore e aziona un interruttore R38. Da confrontare con TalkBack sul Tab. |
| V16 · Riprova ed Esci durante la riconnessione | App | Senza libreria locale, durante la ripresa della sessione aspetto fino a 1,5 s prima di mostrare l'errore. La nuova sessione annulla il tentativo precedente. Nessuna attesa in modalità manuale o con assenza di sessione confermata. | `TabReconnectionTest` con risposta a 0,8 s, scadenza, modalità manuale e motore offline. |

## Come leggere le prove

### T1 e l'avvio

La riga `engine stopped … queue 0/50 … empty=true` distingue due code. La prima, tenuta
da Connect, è stata svuotata. La seconda, tenuta dall'app, ha ancora 50 brani e l'indice 0.
Il primo test scritto in questo ramo simula gli eventi `playing`, `position`, `paused` a
16.000 ms e `stopped`, senza un `pause()` locale. Il dispositivo perde la coda, nessun altro
dispositivo è attivo. `prepare()` e `play()` inviano un solo carico, all'indice 0 e a 16.000 ms.
È passato prima di modificare il codice dell'app.

Ho poi collegato un vero `MediaController` a una `MediaSession` di prova con lo stesso
`LibrespotPlayer`. Il richiamo per la ripresa da disco offre di proposito una coda all'indice 8
a zero. Dopo la pausa Connect e lo stop, `controller.play()` non invoca quel richiamo.
Invia il carico dell'indice 0 alla posizione corretta. Entrambe le prove usano un sostituto
per i comandi JNI. Restano le prove di [AVVIO-ASCOLTO](AVVIO-ASCOLTO.md) sul dispositivo
che subentra, i salti in pausa, la fine della coda e il passaggio a Soloist.

La stringa `queue set: 50 items at 8` ha un solo produttore in questo player,
`handleSetMediaItems`. Il percorso di ripresa a coda vuota usa `loadIntoEmptyEngine` e
`pushQueue`. Non imposta nuovamente la lista Media3. Il banco Compose mette una riga
selezionabile sotto il mini player. Prima, sul bordo superiore di Play, il tocco apriva il
lettore. Adesso centro e bordo comandano Play una volta ciascuno. Nessuno dei due esiti
dimostra come sia stata selezionata la nona riga sul Tab. Scartare ogni selezione dopo
uno stop impedirebbe anche di scegliere un altro brano apposta.

Alla prossima ripetizione, conservare le righe `SquarePlayer` tra pausa e primo carico.
`UI transport`, `UI selection` e `session requested playback resumption` distinguono
il comando di trasporto, la selezione nell'app e la ripresa da disco. Al passaggio per
`onSetMediaItems` cercare `session selection by` seguito dal pacchetto del controller.
Una scelta dall'orologio lascia anche `Wear selection` prima di impostare la coda.
I due messaggi riportano dimensione e indice richiesti, senza titoli, URI o dati dell'account.
L'indice del controller precede l'eventuale espansione di un singolo elemento di Auto.

Per D2 l'app chiama `seekToPreviousMediaItem()` quando il precedente esiste. Sul primo brano
senza precedente sceglie già `seekTo(0)`. Prima, trascorsi 3 s, Spirc tornava di nuovo all'inizio
del brano corrente, mentre il controllo di avanzamento aspettava un URI diverso. A 2,5 s scattava
il recupero della sessione. Ora il comando locale passa direttamente al ramo `prev_track`.
Il controllo di avanzamento e quello di avvio restano attivi per i veri mancati riscontri.

### T2 e disegno

T1 finisce con Avanti. Il rapporto non documenta una pausa immediatamente prima di T2.
I 15.851 fotogrammi in 315 s includono anche i gesti, i menu e potenzialmente la musica.
Non sono una misura isolata del consumo a riposo.

Ho distinto due cause riproducibili. Media3 può preparare un brano in pausa. Lo stato
`BUFFERING` senza intenzione di suonare faceva girare comunque `FluidSpinner` sul tasto Play.
Inoltre `CoverAura` manteneva la transizione infinita anche quando non leggeva più la fase.
Nel test del mini player, prima della correzione, 24 avanzamenti dell'orologio a riposo
producevano 24 notifiche di modifica dello stato Compose. Dopo la correzione il conteggio
resta fermo. Lo stesso controllo sull'aura verifica anche il passaggio alla luce reattiva.
Ogni prova verifica prima che, in moto, il contatore avanzi. È una misura del lavoro di
Compose nei componenti montati, non dei fotogrammi GPU dell'intera applicazione.

Durante l'ascolto il movimento lento dello sfondo è campionato ogni 125 ms più l'attesa
del fotogramma. La luce del mini player aspetta 42 ms tra due campioni, marca il passo
come ambientale per il vetro e non ha un secondo pannello inattivo. L'equalizzatore di V14
è `PhosphorIcons.Fill.Waveform`. Non ha un orologio. I segnaposto partecipano a un solo
ciclo che si ferma all'uscita dell'ultima sezione. Il testo sincronizzato ferma già il
proprio orologio quando `isPlaying` è falso.

Per confrontare i dati sul Tab, misurare separatamente 60 s in pausa dopo l'assestamento,
60 s durante l'ascolto e la sequenza di T2. Ripetere la pausa in Cerca con tastiera e cursore
chiusi, in playlist e sul lettore. A riposo il contatore dei fotogrammi non deve crescere
in modo continuativo.

### T3, T4 e T5

- La barra compatta di T3 lascia spazio al mini player. L'assenza dell'etichetta della
  scheda in quella forma riguarda la presentazione compatta del componente, non l'accento.
- In T4 la versione 1.9.1, codice 35, esponeva solo i due provider elencati dall'operatore.
  R38 cerca `com.pampa.store.account`, con `dev.pampa.account.HOST = 1` e firma compatibile.
  Il provider richiesto manca in quell'elenco. Il pacchetto da solo non dà accesso alla
  preferenza. Non ho dedotto una versione minima dal numero 35. L'app usa la presenza del
  pacchetto solo per spiegare l'assenza, lasciando verifica, lettura e scrittura all'engine.
- L'attività degli amici dipende dai dati disponibili. «Novità» in Orologio dipende dalle
  note della versione offerta, installata o riconosciuta. Senza contenuto le due assenze
  sono previste. Home già in cache, ricerca sempre popolata e cuffie assenti restano NV
  nella prova fisica. Il menu aperto due volte e Vai all'album erano già riusciti.
- I controlli di accessibilità verificano l'albero Compose e le azioni. L'esportazione
  attraverso Android 17 e la lettura effettiva di TalkBack non sono state provate.
  Un dump privo di `stateDescription` non dimostra l'assenza dello stato in Compose.

## Bozze FY per Fluid Engine R38

### FY-81 · Proteggere il titolo compresso di FluidScreen

**Priorità media.** In Statistiche scorrere una lista di titoli scuri con tema chiaro e
vetro di serie finché il titolo grande si comprime. A fianco del titolo centrale si distingue
il titolo del brano del mese. La pagina usa `FluidScreen` senza una barra personalizzata.
Verificare il velo nella fascia del titolo e dell'orologio a fine compressione, anche durante
il ritorno dal vetro a qualità ridotta. Atteso un solo titolo leggibile, con la dissolvenza
sotto la riga dei controlli e la protezione invariata al rilascio del dito.

### FY-82 · Testo concorrente sotto pannelli, fogli e barra di vetro

**Priorità media.** Su una lista con testo ad alto contrasto aprire il menu brano e
Aggiungi a playlist al livello Medio. Far passare la stessa riga sotto la pillola Home.
Il titolo si legge accanto alle azioni o dentro la selezione. Verificare su R38 i ruoli
Modal e Floating, a vetro di serie, con pagina ferma e dopo lo scorrimento. Confrontare
il campione della pagina con il risultato del filtro e della pellicola. Atteso il passaggio
del colore e della luce senza una seconda riga leggibile. Conservare il comportamento
della trasparenza scelta esplicitamente dall'utente.

### FY-83 · Posizione del foglio con detent su tablet

**Priorità bassa, da riprodurre.** Sul Tab S9 il foglio Aggiungi a playlist è descritto
a sinistra. `FluidGlassModalSheet` limita la larghezza a 620 dp e dispone il pannello a
`(windowWidth - width) / 2`. Verificare le coordinate della finestra, dell'host e del
pannello dopo l'apertura da un menu, nei due orientamenti e al passaggio Medio → Grande.
Attesi margini laterali uguali rispetto alla finestra dell'host. La larghezza limitata è prevista.

## Corse

Tutte le corse Gradle sono passate da `gradle-slots` su Java 21 con
`JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`, `bash gradlew.lf`,
`-Pkotlin.daemon.jvmargs=-Xmx4096m --max-workers=2 --no-daemon --no-watch-fs --no-build-cache --continue`.
Per il Rust ho eseguito `cargo test --lib` in `native/`.

| Corsa | Esito | Riscontro |
|---|---|---|
| `fy-tab-t1` | PASS, 3 min 12 s | 26 prove su codice di partenza con il test della pausa esterna aggiunto per primo. |
| `cargo test --lib` | PASS | 61 prove, comprese le due per Indietro. |
| `fy-tab-interfaccia-prima` | FAIL di sviluppo, 33 s | 4 su 6. Il primo contatore di disegno esterno non vedeva l'anello interno. Ho corretto la prova. |
| `fy-tab-interfaccia-rosso` | FAIL atteso, 29 s | 5 su 6 sulla vecchia UI. Bordo di Play, anello a riposo, Karaoke a zero, sovrapposizione con Traduzione e ruoli inglesi. La prova degli stati di Ripeti e Precedente passava già. |
| `fy-tab-controlli` | PASS, 1 min 40 s | Lettore, accessibilità del lettore, controlli e segnaposto. |
| `fy-tab-mirata` | PASS, 1 min 12 s | 81 prove in 8 classi, compreso il passaggio reale da MediaController a MediaSession. |
| `fy-tab-soloist` | FAIL, 14 min 14 s | 3.458 prove, un errore in `AdaptivePlayerScreenshots`. Il selettore di Crediti trovava sia il pulsante sia la scheda. Ho distinto i nomi e aggiunto la verifica della scheda e del contenuto nel percorso tablet. |
| `fy-tab-info` | PASS, 43 s | 18 prove con Soloist. Apertura di Info, selezione di Crediti, contenuto, chiusura e stati dei controlli. |
| `fy-tab-soloist-finale` | FAIL, 10 min 5 s | 3.458 prove. Info corretta. Un solo errore, `AirPodsHostProtocolUiTest.realWriteFailureWithdrawsIntentAndClosesControlsWithoutEcho`, riga 169, atteso 40 e letto 37. Era verde nella corsa precedente ed è già segnalata come intermittente in [AVVIO-ASCOLTO](AVVIO-ASCOLTO.md). Rilancio integrale senza cambiare il codice. |
| `fy-tab-soloist-ripetizione` | **PASS, 10 min 13 s** | APK app e Wear, verifica del manifest e 3.458 prove. App 2.820, core 63, Soloist 274, Wear 204, wear-protocol 97. Tutte verdi, nessuna saltata. |
| `fy-tab-senza-soloist` | **PASS, 10 min 26 s** | Verifica del manifest e 3.024 prove. App 2.820, Wear 204, nessuna rossa o saltata. |

Le ultime due corse sono consecutive sul codice `cec3add0`. Gradle ha riutilizzato i task
invariati, compresi i test dei moduli diversi da app nel rilancio e quelli Wear senza
Soloist. Ho contato le prove nei rispettivi XML. Entrambe le corse verdi hanno stampato
una riga isolata `Exception in thread "DefaultDispatcher-worker-…"` senza tipo o pila.
Non risulta un errore nei rapporti XML e la riga da sola non permette di attribuirla a un test.

### Task delle due configurazioni

Con Soloist, compresi gli assemblaggi e i due obiettivi Rust per Android

```text
-Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a :app:assembleDebug :wear:assembleDebug :app:checkReleaseManifestComponents :wear-protocol:test :soloist:testDebugUnitTest :core:testDebugUnitTest :wear:testDebugUnitTest :app:testDebugUnitTest
```

Senza Soloist

```text
:app:checkReleaseManifestComponents :app:testDebugUnitTest :wear:testDebugUnitTest
```

### Artefatti locali della corsa con Soloist

Il core ha prodotto `libsquarecore.so` per entrambe le ABI. Ho verificato anche le librerie
effettivamente contenute negli APK, che seguono i filtri di ciascun modulo. Nessuna installazione
o pubblicazione degli APK.

| APK debug | ABI di libsquarecore | SHA-256 |
|---|---|---|
| app | arm64-v8a | `189c5c878a75191fbeba941f08cd4919c729f2992bf554e726143eb53f6fca4a` |
| Wear | arm64-v8a, armeabi-v7a | `2b4306ef9e150cca6d05c2af84458aeaa4041077e2e9efdf7bd475775e21d7af` |

## Ritocchi dopo la revisione e Integrazione 9

Il 15 dicembre 2026 ho unito `origin/t3/fluidify-4` (`10dcd9b4`) a `2f66cd2b` nel commit
`afac165b`. La [revisione Opus](../revisioni/DIFETTI-TAB-OPUS.md) aveva previsto l'unico
conflitto, in `PlayerScreen.kt`. Ho conservato la `Column` che misura insieme Traduzione
e Karaoke e ho applicato `SoloistPlayerEffects.available(soloistFront)` al solo quadrante.
`PlayerPanel.kt`, il secondo controllo in `PlayerScreen.kt`, `SquareApp.kt` e
`SettingsScreen.kt` si sono uniti automaticamente. Restano inclusi anche la riga del lossless
e i testi dei componenti nelle otto lingue. Fluid Engine è rimasto a R38 (`2f13ea06`).

| Punto | Intervento | Verifica |
|---|---|---|
| D2 del piano e D6 del Tab | Con Soloist in primo piano il quadrante scompare e Traduzione resta azionabile. | `SoloistEffectsUiTest` e `TabPlaybackTest.theExpandedDialLeavesTranslationReachable`. |
| D3 e V7 | Il colore e la tavolozza precedenti restano fino alla nuova lettura. Si azzerano se manca l'URL o la lettura fallisce. | `ArtworkColorTest` blocca la seconda copertina fuori cache e registra ogni valore passato al tema. Verifica anche errore, ritorno alla prima copertina e URL nullo. |
| V14 | `mediaId` determina la scheda evidenziata e il grassetto. `isPlaying` governa solo la forma d'onda. | `TabPlaybackTest.pausedTrackHasNoPlaybackBadge` legge peso del titolo e presenza dell'icona nella playlist durante ascolto, pausa, buffering del secondo brano e ripresa. |
| V12 | Un solo `FluidListRow` per tutti i risultati. La «E» ha un'annotazione vocale nella lingua dell'app e precede l'artista. Il badge dei testi usa sempre `labels`. | `SearchHistoryUiTest` controlla la posizione della «E», l'annotazione, il tocco e le coordinate dei badge a parità di titolo. |
| D1 | Aggiunti il pacchetto del controller Media3 e il marcatore di selezione da Wear. | `I06MediaBrowseIngressTest` legge il registro del controller. Verifica del punto di chiamata in `PhoneWearBridge`. `InactiveDeviceResumeTest` copre anche il nono brano mostrato in standby dopo il rilascio del dispositivo. |
| D4 | Con provider presente si attende il primo valore di `appearanceOrigin` prima di segnalare l'assenza del vetro condiviso. | `SharedGlassControlTest` distingue attesa, origine risolta senza vetro, valore condiviso ed eccezione locale. |
| V8 | In hindi «गीत रचयिता» indica l'autore, «गीतकार» il paroliere. | `TabPlaybackTest.hindiKeepsSongwriterAndLyricistAsSeparateCredits` verifica entrambi i ruoli sulla stessa persona dopo la deduplicazione. Negli XML ciascuna delle otto lingue ha dodici ruoli distinti. Resta la verifica linguistica con un madrelingua. |
| V9 | Limite noto dei crediti vecchi, descritto sotto. | Lettura di `ListeningRepository.aggregate`. Nessun cambio al conteggio. |
| V15 | Prova di apertura e chiusura sul vero `SquareApp`, con un brano salvato e il controller ancora assente. | `SquareAppPlayerTest` controlla nell'albero di accessibilità sia Home sia il pulsante Cerca della barra, prima, durante e dopo l'apertura. |
| T3 e T5 | Aggiornati i [copioni](../PROVE-TAB-4-0.md). La pausa conserva il colore della copertina. Il trascinamento verso l'alto da Avanti o Play/Pausa sulla pillola apre il lettore. | Verifica delle attese rispetto al codice. Nessuna prova fisica. |

**Limite noto di V9.** Se una vecchia riga senza crediti strutturati contiene «Tyler, The Creator»
e nello stesso riepilogo compare anche un artista «Tyler», il nome può essere diviso in «Tyler»
e «The Creator». Il riepilogo può così attribuire ascolti agli artisti sbagliati. I crediti
strutturati conservano il nome intero.

**D1 resta aperto sul Tab.** Una proiezione dell'ultimo brano dell'account può cambiare ciò che
si vede mentre la coda locale resta ferma. La prova ritira la proiezione prima di premere Play.
Non dimostra l'origine del `queue set` all'indice 8 osservato sul tablet. Restano da verificare
anche il disegno a riposo con `gfxinfo` e la lettura di TalkBack su Android 17.

### Corse di Integrazione 9

VM Cloud Linux, nessun dispositivo. Per ogni corsa Gradle ho usato
`gradle-slots`, Java 21.0.13.1, `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"` e
`bash gradlew.lf -Pkotlin.daemon.jvmargs=-Xmx4096m --max-workers=2 --no-daemon --no-watch-fs --no-build-cache --continue`.
Le due configurazioni complete usano i [task indicati sopra](#task-delle-due-configurazioni),
in sequenza. Ho archiviato log e XML locali in `build/integr9/`.

| Prove mirate con Soloist | Esito | Riscontro |
|---|---|---|
| `fy-i9-ritocchi` | 92 su 94, 3 min 2 s | La prima prova di `SquareApp` richiedeva AndroidKeyStore, assente in Robolectric. Quella della copertina è scaduta in attesa dell'avvio della seconda lettura. |
| `fy-i9-due-prove` | **PASS**, 2 su 2, 41 s | Ho usato due archivi di prova vuoti per gli account e sincronizzato la lettura dopo la ricomposizione. Le prove usano il vero `MainViewModel` e immagini sintetiche tramite Coil. |
| `fy-i9-colore-prima` | **FAIL atteso**, 46 s | Dopo il timeout nella prima corsa completa ho fatto elaborare i richiami di Coil sul looper principale di Robolectric a ogni controllo, mantenendo il limite di 5 s. Con `ArtworkColor.kt` di `afac165b` la prova ha trovato `null` al posto del rosso precedente durante la seconda lettura. |
| `fy-i9-colore-dieci` | **PASS**, 10 su 10, 42 s | Dieci ripetizioni locali con URL distinti e codice corretto. La suite definitiva conserva un solo caso di regressione. |

La prima corsa completa `fy-integr9-con-soloist` su `86d0c7b2` ha assemblato entrambi
gli APK e superato la verifica del manifest. È terminata in 16 min 2 s con 3.474 prove
riuscite su 3.475. L'unico errore è stato il timeout di `ArtworkColorTest` già visto
nella corsa mirata. Il rilancio su `5cc9022e` cambia solo la sincronizzazione del test.
Ho spostato gli XML precedenti prima di ogni corsa completa per ottenere nuovi esiti
anche per i moduli invariati.

| Corsa finale su `5cc9022e` | Esito e durata | Prove | Manifest release |
|---|---|---|---|
| `fy-integr9-con-soloist-2` | **PASS**, 12 min 25 s | 3.475 in 468 classi. App 2.837, core 63, Soloist 274, Wear 204, wear-protocol 97. | 89 voci identiche a `release-soloist.txt`. |
| `fy-integr9-senza-soloist` | **PASS**, 12 min 19 s | 3.041 in 417 classi. App 2.837 e Wear 204. | 85 voci identiche a `release.txt`. |
| `cargo test --lib` in `native/` | **PASS**, 51 s con la compilazione | 61 prove, incluse le due per Indietro. Zero fallite o ignorate. | — |

Tutte le corse Gradle hanno atteso 0 s in coda. Le due corse Gradle finali hanno
rieseguito tutte le prove. Gli XML riportano zero fallimenti, errori o prove saltate.
Ho confrontato anche i nomi delle prove di app e Wear fra le due configurazioni, che coincidono.
In entrambi i log compare ancora `Exception in thread "DefaultDispatcher-worker-3 @coroutine#54965"`
senza tipo né pila. I rapporti JUnit non permettono di attribuirla a una prova.

La compilazione del core ha prodotto `libsquarecore.so` per `arm64-v8a` e `armeabi-v7a`.
Ho controllato il contenuto degli APK debug locali generati nella prima corsa con Soloist.
Nel rilancio Gradle ha riutilizzato gli stessi APK. Non sono stati installati o pubblicati.

| APK | ABI di libsquarecore | SHA-256 |
|---|---|---|
| app | arm64-v8a | `d74e88725f6f4279cc51f7691286b0e76efc5908c79ed8bbad7fe13cc40427d5` |
| Wear | arm64-v8a, armeabi-v7a | `7d17b985319eda99c48e5d6c182f6513b01f1577b50ede48a2d6610934490c99` |
