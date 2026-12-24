# Home e Libreria senza rete: correzioni del 23 dicembre 2026

Ramo `t3/fluidify-senza-rete-23-12`, partito da `e08af88b`, con dentro `43ad2985` di `t3/fluidify-4`. Chiude B-02 di `G1G2-bis.md` e il lotto «Libreria senza
rete» di `PROSSIMI-LOTTI.md`. Solo telefono e tablet.

Percorsi: `ui/…`, `data/…` = `app/src/main/java/dev/lelonio/square/…`; le prove stanno nella stessa cartella sotto
`app/src/test`.

## Punto per punto

| | Prima | Adesso | File | Prova |
|---|---|---|---|---|
| **1. La rete cade con l'app aperta** | Libreria, album, artisti e Home si svuotavano e al loro posto c'era «Impossibile connettersi a Spotify.». Si perdevano filtro, ricerca e posizione. La playlist aperta si chiudeva | Restano dove sono. Dopo due secondi una riga nella pagina dice «Senza rete. Vedi l'ultima copia salvata.» | `ui/MainViewModel.kt` (`connectionChanged`, `sameAccountAgain`, `launchRefresh`), `ui/requests/I07FeedRequests.kt` | `ui/offline/OfflinePagesTest`, `OfflineWordsUiTest` |
| **1. Un buco di pochi secondi** | A ogni ritorno si rileggeva tutto, a volte due volte | Sotto il minuto non si rilegge niente, tranne quello che il buco ha interrotto. Vale anche per le playlist scaricate, che prima si rileggevano tutte | `ui/requests/PagesFreshness.kt`, `OneAtATime.kt` | `aHoleOfAFewSecondsReadsNothingAgain` |
| **2. Riaprire l'app senza rete** | Solo i download, o l'errore | Subito l'ultima Libreria e l'ultima Home, con la stessa riga | `data/KeptPagesStore.kt`, `ui/MainViewModel.kt` (`showLastPages`, `keepPages`) | `data/KeptPagesStoreTest`, `reopenedWithoutANetwork…` |
| **2. Copertine** | Coil le aveva già su disco, ma senza rete non le usava se erano «scadute» | Le usa sempre: l'indirizzo dice quale immagine è, quindi non scade | `SquareApplication.kt` (una riga) | senza prova, vedi i limiti |
| **3. Una playlist già vista** | «Ora non disponibile», se non era scaricata | Si apre dalla copia che c'era già, anche se è vecchia di più di una settimana | `ui/MainViewModel.kt` (`openWithoutNetwork`), `ui/navigation/PlaylistContextCaches.kt` | `aPlaylistSeenBefore…`, `data/ContextCopiesTest` |
| **4. La rete torna** | Rotella a tutta pagina e ritorno in cima | Dopo un buco lungo si rileggono una volta Libreria, album, artisti e scaffali, sotto quello che si guarda. Le righe di Home lette da meno di 15 minuti restano quelle | `ui/MainViewModel.kt` | `afterALongHole…`, sequenze a caso |
| **5. Prima volta** | «Impossibile connettersi a Spotify.» o una rotella senza fine | Dentro e senza niente da mostrare: «Senza rete. Home e Libreria si caricheranno quando torna.», con «Riprova». Fuori: «Per accedere serve la rete.», con «Accedi con Spotify» | `ui/home/HomeScreen.kt`, `ui/library/LibraryScreen.kt`, `data/NetworkPresence.kt` | `OfflineWordsUiTest` |
| **6. Offline scelto a mano** | «Offline — l'hai attivato tu», senza dire come toglierlo; in Home niente | La stessa frase con «Torna online», in Home, Libreria e playlist. Se non c'è niente da mostrare, «Torna online» prende il posto di «Riprova», che non poteva servire | `ui/components/OfflineNotice.kt` | `OfflineWordsUiTest`, `OfflineLibraryNoticeLayoutTest` |
| **7. Quello che non si può fare** | Nei menu le voci sparivano; «+», «Segui», «Aggiungi alla libreria» e «Scarica» rispondevano ognuno a modo suo, o mettevano in coda senza dirlo | Nei menu le voci restano al loro posto, spente. Voci e tasti dicono il motivo vero, uguale ovunque: «Per farlo serve la rete.», «Offline — l'hai attivato tu» o «Impossibile collegarsi a Spotify.». Con la rete lenta tutto passa | `ui/components/CollectionContextActions.kt`, `TrackContextActions.kt`, `ui/SquareApp.kt`, `ui/MainViewModel.kt` (`withoutNetwork`) | `CollectionContextActionsTest`, `whatCannotBeDoneSaysWhy`, `aSlowNetworkRefusesNoChange`, `SpentEntriesUiTest` |

**C'era già, e non l'ho rifatto.** Nella playlist i brani non scaricati sono pallidi, il tocco dice «Questo brano non è
scaricato.» e quelli scaricati hanno il segno; anche la coda risponde (D-4). La riga in cima alla playlist c'era: le ho
aggiunto solo «Torna online». Togliere un download, e tenere da solo un brano già scaricato, funzionano senza rete. La
regola del cuore non è toccata.

## Come decide

- **La stessa persona o un'altra.** Quando la rete cade o torna, l'app rifà il permesso d'accesso, e prima lo scambiava
  per un cambio di account: era questo a svuotare tutto. Adesso guarda di chi è: se è lo stesso ingresso le pagine
  restano, per qualunque altro motivo si svuotano subito, come prima. Il confronto sta in un posto solo
  (`ui/requests/SameSignIn.kt`) e ha la sua prova.
- **Quando rileggere.** Buco sotto i 60 secondi (`PagesFreshness.SHORT_HOLE_MS`): solo le parti interrotte. Più lungo:
  tutto, una volta, e le altre pagine aperte quando ci si torna. Fanno eccezione le righe di Home, che valgono 15 minuti.
- **Una lettura fallita con la sessione viva** si ripete da sola dopo 30 secondi, poi sempre più di rado, fino a ogni 5 minuti.
- **Una lettura per volta.** Annullare una lettura non la ferma: il motore finisce lo stesso. La successiva aspetta il suo
  turno, al massimo 20 secondi. Vale per tutta l'app: anche chiudendo e riaprendo la schermata, e per chi vuole solo
  sapere se una playlist è in Libreria.
- **Le parole.** «In attesa della rete» è della musica, viene solo da `NetworkWait.line` e le pagine non la dicono mai:
  la musica può suonare dal telefono mentre la pagina è vecchia. Le pagine dicono «Senza rete» solo se la rete manca per
  Android e manca anche la sessione: una rete che Android non sa verificare, ma con Spotify che risponde, è una rete. Se
  la rete c'è e Spotify tace, dopo otto secondi si legge «Spotify non risponde. Vedi l'ultima copia salvata.» con «Riprova»,
  che chiede davvero una sessione nuova al motore. Quando la rete torna, «Senza rete» sparisce e in quegli otto secondi non
  si dice niente. La playlist aperta dice le stesse cose, con gli stessi tempi. Con la connessione lenta resta la frase di prima.

## Che cosa si salva

| | Che cosa | Dove | Quanto | Quando si cancella |
|---|---|---|---|---|
| Home e Libreria | Indirizzo, nome e indirizzo della copertina di playlist, album, artisti e scaffali; i brani delle righe di Home; se una playlist è propria e se si può modificare, senza dire di chi è | `noBackupFilesDir/kept-pages/<impronta dell'account>.json`, fuori dalle copie di sicurezza | Circa 200 byte per riga: 500 righe, 100 KB. Oltre 4 MB non si scrive | Uscendo, accedendo di nuovo, con un altro account |
| Playlist aperte | La copia che c'era già | `cacheDir/playlist-authorities` | Le ultime 40 | Come sopra; Android può toglierle se manca spazio |
| Copertine | La copia che c'era già (Coil), nessun doppione | `cacheDir/image_cache` | 2% del disco, al massimo 250 MB | Uscendo e accedendo di nuovo; Android se manca spazio |

Nel file non ci sono token né chiavi, e adesso nemmeno il nome dell'account: prima c'era, dentro l'indirizzo di «Brani che
ti piacciono». Ora si salva `spotify:user::collection` e il nome si rimette leggendo. Il nome del file è l'impronta semplice
dell'account: da lì il nome non si legge, ma chi già lo sospetta può verificarlo. Si scrive un secondo dopo l'ultimo
cambiamento, e comunque entro tre mentre le copertine arrivano, accanto al file vecchio, che viene sostituito in un colpo solo.

**I casi brutti, provati** (`data/KeptPagesStoreTest`, `ContextCopiesTest`): file vuoto, tagliato, di un'altra versione, di
un altro account o enorme → si butta e l'app va avanti; app chiusa a metà scrittura o scrittura che non riesce → resta il
file di prima; uscita durante la scrittura → il file non torna. Il disco pieno è imitato impedendo di creare il file
nuovo, non riempiendo davvero un disco.

## Le sequenze a caso

`ui/offline/OfflinePagesSequenceTest`: 40 numeri fissi, 30 passi ciascuno, con il vero `MainViewModel`, la vera autorità
dell'account e i file veri; Spotify e la rete sono finti. I passi: rete che cade e torna, avviso del motore in ritardo,
risposta persa, connessione lenta, offline a mano, app chiusa e riaperta, uscita, altro account, playlist aperta, scaricata,
rinominata, tolta, playlist che cambiano su Spotify.

A ogni disegno si controlla: niente di un altro account, sullo schermo e (all'uscita) su disco; mai una rotella, un errore
o il vuoto al posto di righe già mostrate; mai la stessa cosa letta due volte insieme. Alla fine tutto è come su Spotify e
niente è rimasto in caricamento. Altri numeri: `OFFLINE_SEEDS=1000..1400`.

**Che cosa ha trovato.** Il primo banco passava tutto, e non bastava: rimettendo apposta dei difetti, sei su quindici
non li vedeva. L'ho reso più severo, e su 240 numeri nuovi ne sono cadute 36. Quelle che ho letto (il resoconto ne mostrava le prime)
cadevano per la stessa cosa letta due volte insieme: l'elenco delle playlist chiesto da due punti, e le letture della schermata chiusa ancora in corso mentre partivano
quelle della nuova. Corretto. Ne restavano 17: 15 sono sparite correggendo il banco (l'orologio saltava mentre una risposta era per
strada); le altre 2 erano lo stesso account uscito e rientrato subito, corretto anche quello.

**Difetti rimessi, in una copia a parte** (40 sequenze ciascuno, più le prove fisse):

| Difetto | Chi lo vede |
|---|---|
| Pagine svuotate a ogni nuovo accesso | 33 su 40 |
| Nessun turno fra le letture | 10 su 40 |
| Uscendo il file resta | 10 su 40 |
| Si apre il file di chiunque | 11 su 40, `KeptPagesStoreTest` |
| Rotella a ogni lettura | 39 su 40, `afterALongHole…` |
| Niente letto dal telefono | 38 su 40 |
| Non si rilegge dopo un buco lungo | 40 su 40, `afterALongHole…` |
| Pagina aperta che non si assesta | 6 su 40 |
| Pagina che riparte da vuota | 1 su 40 |
| Pagina riaperta da capo senza rete | 1 su 40 |
| Home che si svuota se la rete cade mentre legge | da 1 a 5 su 40, secondo i tempi |
| Ogni buco trattato come lungo | `aHoleOfAFewSeconds…` |
| Pagina che resta segnata come vecchia | `aHoleOfAFewSeconds…` |
| Righe di Home di un altro account | nessuna: è una protezione in più, il caso non l'ho riprodotto |

## Dopo la revisione

La revisione (`REV-SENZA-RETE.md`) ha trovato quattro difetti di tutti i giorni e una promessa falsa sul file. Del suo rimedio
ho tenuto le idee e riscritto il codice dove serviva di più.

| | Che cosa cambia | Prova |
|---|---|---|
| SR-1 | Tornata la rete, «Senza rete» sparisce e per otto secondi non si dice niente. Nel rimedio restava la riga vecchia | `homeDoesNotBlameSpotify…`, `norDoesTheLibrary` |
| SR-2 | La copertina di prima resta finché arriva la nuova. Quelle interrotte dalla rete si richiedono al ritorno | `theCoversOfBefore…`, sequenze |
| SR-3 | Nel file c'è se la playlist si può modificare | `anOwnPlaylistOpenedAtOnce…` |
| SR-4 | La rete lenta non rifiuta niente. Valeva anche per rinominare e per togliere un brano, che nel rimedio restavano fermi | `aSlowNetworkRefusesNoChange` |
| SR-5 | Il nome dell'account non è più nel file, in nessuna riga | `KeptPagesStoreTest`, sequenze |
| SR-6 | La lettura fallita si ripete, sempre più di rado: a cadenza fissa consumava batteria con l'app dietro | `aReadingThatFailed…` |
| SR-7 | La voce spenta dice il motivo quando la si tocca, in un fumetto solo, e a TalkBack | `SpentEntriesUiTest`, al 100% e al 200% |
| SR-8 | La playlist scaricata si apre subito dalla copia sul telefono | `aDownloadedPlaylistOpensAtOnce` |
| SR-9 | Vedi «Le parole». La frase «Offline — nessuna connessione» sparisce dalle pagine | `aNetworkAndroidDoesNotVerify…` |
| SR-10, SR-11 | Libreria e playlist dicono la stessa cosa; ogni motivo ha la sua frase | `anOpenPlaylistSaysTheSame`, `whatCannotBeDoneSaysWhy` |
| SR-12 | Le righe restano «vecchie» finché arriva la risposta: se non arriva, dopo otto secondi si legge | `rowsAreOldUntil…` |
| SR-13 | Il file si scrive appena c'è l'elenco, e di nuovo mentre arrivano le copertine | `theListIsWritten…` |
| SR-14 | A, B e di nuovo A senza uscire: il file di A si riscrive | `theFirstAccountAgain…`, sequenze |
| SR-15 | Se è Spotify a mandare fuori, si cancellano subito file, elenchi e copertine | `putOutBySpotify…` (le copertine sono lette, non provate) |
| SR-16 | «Senza rete. Vedi l'ultima copia salvata.», in otto lingue | |
| Playlist interrotta | «Elenco incompleto», in cima e dove l'elenco finisce. Non si mette in coda né si scarica come se fosse intera, e si completa da sola | `aPlaylistCutHalfWay…`, `aPlaylistThatStopsComing…` |

**Le nove letture doppie erano del banco.** Contava le letture sotto l'account della sessione del motore, che è una sola:
la domanda fatta da A un attimo prima del cambio finiva nel conto di B, insieme a quella vera di B. Adesso ogni domanda
porta scritto chi l'ha fatta. Su 600 sequenze nuove le letture doppie dello
stesso account sono zero; le domande uguali di due account nello stesso istante sono dieci, e il conto di prima le avrebbe
segnate come difetti. Il caso è anche fissato in `twoAccountsAtOnce…`. Non ho ripetuto i nove numeri del revisore.

**I difetti che sfuggivano**, rimessi uno per volta in una copia a parte insieme a quelli della revisione:

| Difetto rimesso | Chi lo vede |
|---|---|
| «È la stessa persona?» indebolito (prima in due punti, ora in uno) | `SameSignInTest`, 2 prove |
| Pazienza senza fine nei turni | `ReadTurnsTest.thePatienceEnds` |
| «Spotify non risponde» subito | `OfflineWordsUiTest`, 3 prove |
| I tasti non dicono il motivo | `whatCannotBeDoneSaysWhy` |
| Restano i file degli altri account | `whatAnotherAccountLeftIsThrownAway` |
| Gli altri tredici, uno per ogni correzione della tabella sopra | tutti visti, ognuno dalla sua prova |

Uno era sfuggito al primo giro (il file di A non riscritto): la prova lasciava a B il tempo di scrivere il suo. Corretta la
prova, lo vede.

## L'unione con le pagine

Fatta: `t3/fluidify-4` a `be96948d` è dentro.

- **I conflitti, quattro.** `SquareApp.kt`, `HomeScreen.kt`, `LibraryScreen.kt` come scritto in `PAGINE-23-12.md`; il quarto è
  in `PlaylistScreen.kt`, due gruppi di parametri vicini, tenuti tutti. La pagina non letta è `PageFailure`, con «Torna
  online» come rimedio.
- **La trappola** in `LibraryScreen.kt`: `val noticed = networkLine != null || needsKey`. `OfflineWordsUiTest` cerca la riga
  nella vera Libreria e cade se manca.
- **«Nuova playlist» nel foglio** guarda `withoutNetwork()` prima di chiedere il nome (senza prova propria).
- **Nella playlist non letta** «Riprova» non c'è se l'offline è scelto a mano: non servirebbe, e in cima c'è «Torna online».
- **Una prova delle pagine ritoccata**, `aNewPlaylistTakesTheSong…`: apre il foglio senza nessuno dentro, e adesso il
  foglio lo dice. Guarda ancora che la seconda canzone non venga toccata.

## Limiti

- **Copertine:** si vedono quelle già comparse sullo schermo almeno una volta. Non ne scarico altre di nascosto, per non
  consumare dati. Al posto di quelle che mancano c'è il riquadro disegnato dall'app.
- **Artisti:** la pagina di un artista non aveva una copia e non ce l'ha: senza rete dice «Ora non disponibile», se non è
  scaricato o già aperto.
- **«Posizione»** vuol dire con l'app aperta. Riaprendola si parte dall'alto, come prima.
- **«Annulla»** su una playlist tolta prima di un buco di rete la rimette in cima, non al posto di prima.
- **Una risposta che non arriva per più di 20 secondi** non blocca la pagina: si richiede, e per un momento le letture
  possono essere due.
- Se Spotify cambiasse la credenziale salvata a ogni ricollegamento, le pagine sparirebbero e tornerebbero dal file in un
  attimo. Le prove fatte sul telefono per la 2.1 dicono che non succede.

## Le corse

Tutte dalla coda condivisa della VM, il 23 e 24 dicembre.

| Corsa | Esito |
|---|---|
| Rossa: le prove fisse sul codice di partenza | 6 prove, 5 cadute. La sesta (`afterALongHole…`) la prima volta è passata e, ripetuta da sola, è caduta per la rotella: su quella il rosso dipende dai tempi |
| Interfaccia (`ui.*`), prima dell'unione | 1513 prove, 7 cadute, tutte mie: la controfigura del motore si scambiava con quella di altre prove |
| Interfaccia, con `43ad2985` dentro | 1515 prove, tutte passate |
| Dati, accesso, download, orologio lato telefono, widget, più `checkReleaseManifestComponents` | 757 prove, tutte passate |
| Dopo l'ultima correzione: `ui/offline`, `ui/requests`, il cuore | 65 prove, tutte passate |
| Sequenze a caso, 1000–1399 | 400, una caduta: la 1341, sotto |
| Prove senza rete col banco ritoccato | 18 prove, tutte passate |
| Sequenze a caso, 1000–1599, prima della revisione | 600, nessuna caduta |
| Dopo la revisione: `ui/offline`, `ui/requests`, file, menu | 110 prove, una caduta: una prova mia che scorreva un menu tutto a schermo. Corretta e ripetuta |
| Sequenze a caso con i passi del revisore, 1–40 e 3000–3599 | 640, nessuna caduta |
| Interfaccia (`ui.*`) dopo l'unione | 1696 prove, una caduta: quella delle pagine detta sopra, corretta e ripetuta con tutta la sua classe |
| Dati, accesso, download, orologio lato telefono, widget, più `checkReleaseManifestComponents`, dopo l'unione | La prima volta il processo delle prove si è chiuso a metà, senza prove cadute: vedi sotto. Poi cinque volte di fila 763 prove, tutte passate |

**La 1341.** Era ancora l'orologio del banco: saltava prima che una domanda arrivasse al suo filo, e l'app la credeva
bloccata da 20 secondi. Ripetuta 60 volte per modo: senza aspettare le risposte cade 27 volte, aspettandole mai. È cambiata
solo la prova.

**L'interruzione, non spiegata.** Una volta su sei il processo del gruppo dei dati è uscito col codice 10, mentre girava
`SceneWidgetTest`. Quel codice è di `FluidCrashHandler`, che `SquareApplication` installa dal 3 dicembre: chiude il processo
per qualunque errore non preso, anche in un filo lasciato indietro da una prova finita. Quale errore fosse si è perso con la
corsa; nelle quattro ripetizioni che l'avrebbero stampato non è tornato. Non so se c'entri questo ramo.

Non ho rifatto tutta la riproduzione e le AirPods: non ne ho toccato i file. Ho rifatto le prove che passano dal menu del
brano (`PlaybackCoherenceTest`) e dall'albero per l'auto.

## Che cosa provare sul telefono

0. Con la rete debole: «Aggiungi a una playlist» e «Segui» funzionano. Senza rete, tenere premuto un brano e toccare una
   voce spenta: dice perché, anche con TalkBack.
1. Libreria, un filtro, una ricerca, a metà lista. Modalità aereo per 10 secondi, poi via: non si muove niente.
2. Lo stesso per 5 minuti: appare la riga, poi sparisce senza passare da «Spotify non risponde», e la lista è ancora lì.
3. Una playlist lunga aperta uscendo di casa mentre si carica: «Elenco incompleto», e si completa tornando.
4. Modalità aereo, app chiusa dalle recenti e riaperta: Libreria e Home con le copertine, playlist già viste apribili,
   brani scaricati che suonano.
5. Offline dalle Impostazioni, poi «Torna online» dalla Home.
6. Uscire, poi modalità aereo e riaprire: niente dell'account di prima, e «Per accedere serve la rete.».
