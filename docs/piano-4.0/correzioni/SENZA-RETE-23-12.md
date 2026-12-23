# Home e Libreria senza rete: correzioni del 23 dicembre 2026

Ramo `t3/fluidify-senza-rete-23-12`, partito da `e08af88b`, con dentro `43ad2985` di `t3/fluidify-4`. Chiude B-02 di `G1G2-bis.md` e il lotto «Libreria senza
rete» di `PROSSIMI-LOTTI.md`. Solo telefono e tablet.

Percorsi: `ui/…`, `data/…` = `app/src/main/java/dev/lelonio/square/…`; le prove stanno nella stessa cartella sotto
`app/src/test`.

## Punto per punto

| | Prima | Adesso | File | Prova |
|---|---|---|---|---|
| **1. La rete cade con l'app aperta** | Libreria, album, artisti e Home si svuotavano e al loro posto c'era «Impossibile connettersi a Spotify.». Si perdevano filtro, ricerca e posizione. La playlist aperta si chiudeva | Restano dove sono. Dopo due secondi una riga nella pagina dice «Senza rete. Questa è l'ultima versione.» | `ui/MainViewModel.kt` (`connectionChanged`, `sameAccountAgain`, `launchRefresh`), `ui/requests/I07FeedRequests.kt` | `ui/offline/OfflinePagesTest`, `OfflineWordsUiTest` |
| **1. Un buco di pochi secondi** | A ogni ritorno si rileggeva tutto, a volte due volte | Sotto il minuto non si rilegge niente, tranne quello che il buco ha interrotto. Vale anche per le playlist scaricate, che prima si rileggevano tutte | `ui/requests/PagesFreshness.kt`, `OneAtATime.kt` | `aHoleOfAFewSecondsReadsNothingAgain` |
| **2. Riaprire l'app senza rete** | Solo i download, o l'errore | Subito l'ultima Libreria e l'ultima Home, con la stessa riga | `data/KeptPagesStore.kt`, `ui/MainViewModel.kt` (`showLastPages`, `keepPages`) | `data/KeptPagesStoreTest`, `reopenedWithoutANetwork…` |
| **2. Copertine** | Coil le aveva già su disco, ma senza rete non le usava se erano «scadute» | Le usa sempre: l'indirizzo dice quale immagine è, quindi non scade | `SquareApplication.kt` (una riga) | senza prova, vedi i limiti |
| **3. Una playlist già vista** | «Ora non disponibile», se non era scaricata | Si apre dalla copia che c'era già, anche se è vecchia di più di una settimana | `ui/MainViewModel.kt` (`openWithoutNetwork`), `ui/navigation/PlaylistContextCaches.kt` | `aPlaylistSeenBefore…`, `data/ContextCopiesTest` |
| **4. La rete torna** | Rotella a tutta pagina e ritorno in cima | Dopo un buco lungo si rilegge tutto una volta, sotto quello che si guarda | `ui/MainViewModel.kt` | `afterALongHole…`, sequenze a caso |
| **5. Prima volta** | «Impossibile connettersi a Spotify.» o una rotella senza fine | Dentro e senza niente da mostrare: «Senza rete. Home e Libreria si caricheranno quando torna.», con «Riprova». Fuori: «Per accedere serve la rete.», con «Accedi con Spotify» | `ui/home/HomeScreen.kt`, `ui/library/LibraryScreen.kt`, `data/NetworkPresence.kt` | `OfflineWordsUiTest` |
| **6. Offline scelto a mano** | «Offline — l'hai attivato tu», senza dire come toglierlo; in Home niente | La stessa frase con «Torna online», in Home, Libreria e playlist. Se non c'è niente da mostrare, «Torna online» prende il posto di «Riprova», che non poteva servire | `ui/components/OfflineNotice.kt` | `OfflineWordsUiTest`, `OfflineLibraryNoticeLayoutTest` |
| **7. Quello che non si può fare** | Nei menu le voci sparivano; «+», «Segui», «Aggiungi alla libreria» e «Scarica» rispondevano ognuno a modo suo, o mettevano in coda senza dirlo | Nei menu le voci restano al loro posto, spente. I tasti rispondono tutti «Per farlo serve la rete.» | `ui/components/CollectionContextActions.kt`, `TrackContextActions.kt`, `ui/SquareApp.kt`, `ui/MainViewModel.kt` (`withoutNetwork`) | `ui/components/CollectionContextActionsTest`; i tasti senza prova propria |

**C'era già, e non l'ho rifatto.** Nella playlist i brani non scaricati sono pallidi, il tocco dice «Questo brano non è
scaricato.» e quelli scaricati hanno il segno; anche la coda risponde (D-4). La riga in cima alla playlist c'era: le ho
aggiunto solo «Torna online». Togliere un download, e tenere da solo un brano già scaricato, funzionano senza rete. La
regola del cuore non è toccata.

## Come decide

- **La stessa persona o un'altra.** Quando la rete cade o torna, l'app rifà il permesso d'accesso, e prima lo scambiava
  per un cambio di account: era questo a svuotare tutto. Adesso guarda di chi è: se è lo stesso ingresso le pagine
  restano, per qualunque altro motivo si svuotano subito, come prima.
- **Quando rileggere.** Buco sotto i 60 secondi (`PagesFreshness.SHORT_HOLE_MS`): solo le parti interrotte. Più lungo:
  tutto, una volta, e le altre pagine aperte quando ci si torna.
- **Una lettura per volta.** Annullare una lettura non la ferma: il motore finisce lo stesso. La successiva aspetta il suo
  turno, al massimo 20 secondi. Vale per tutta l'app: anche chiudendo e riaprendo la schermata, e per chi vuole solo
  sapere se una playlist è in Libreria.
- **Le parole.** «In attesa della rete» è della musica, viene solo da `NetworkWait.line` e le pagine non la dicono mai:
  la musica può suonare dal telefono mentre la pagina è vecchia. Le pagine dicono «Senza rete», e solo se la rete manca
  per Android. Se c'è e Spotify non risponde, dopo otto secondi si legge «Spotify non risponde. Questa è l'ultima versione.» con «Riprova», che adesso chiede davvero una
  sessione nuova al motore. Con la connessione lenta resta la frase di prima.

## Che cosa si salva

| | Che cosa | Dove | Quanto | Quando si cancella |
|---|---|---|---|---|
| Home e Libreria | Indirizzo, nome e indirizzo della copertina di playlist, album, artisti e scaffali; i brani delle righe di Home; se una playlist è propria, senza dire di chi è | `noBackupFilesDir/kept-pages/<impronta dell'account>.json`, fuori dalle copie di sicurezza | Circa 200 byte per riga: 500 righe, 100 KB. Oltre 4 MB non si scrive | Uscendo, accedendo di nuovo, con un altro account |
| Playlist aperte | La copia che c'era già | `cacheDir/playlist-authorities` | Le ultime 40 | Come sopra; Android può toglierle se manca spazio |
| Copertine | La copia che c'era già (Coil), nessun doppione | `cacheDir/image_cache` | 2% del disco, al massimo 250 MB | Uscendo e accedendo di nuovo; Android se manca spazio |

Nel file non ci sono token, chiavi, né il nome dell'account. Si scrive un secondo dopo l'ultimo cambiamento, accanto al
file vecchio, che viene sostituito in un colpo solo.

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

## Per l'unione con le pagine

`LibraryScreen.kt` si unisce senza conflitti, ma la riga «Senza rete» può sparire dalla Libreria: nei due punti serve
`if (networkLine != null || needsKey) item(…)`. La prova c'è già: `OfflineWordsUiTest.theLibraryToo` e
`andSoDoesTheLibrary` cercano la riga nella vera `LibraryScreen` e cadono se manca.

## Limiti

- **Copertine:** si vedono quelle già comparse sullo schermo almeno una volta. Non ne scarico altre di nascosto, per non
  consumare dati. Al posto di quelle che mancano c'è il riquadro disegnato dall'app.
- **Artisti:** la pagina di un artista non aveva una copia e non ce l'ha: senza rete dice «Ora non disponibile», se non è
  scaricato o già aperto.
- **Playlist interrotta a metà** la prima volta che si apre: si vedono i brani arrivati, senza dire che ne mancano, finché
  la rete non torna.
- **«Posizione»** vuol dire con l'app aperta. Riaprendola si parte dall'alto, come prima.
- **«Annulla»** su una playlist tolta prima di un buco di rete la rimette in cima, non al posto di prima.
- **Una risposta che non arriva per più di 20 secondi** non blocca la pagina: si richiede, e per un momento le letture
  possono essere due.
- Se Spotify cambiasse la credenziale salvata a ogni ricollegamento, le pagine sparirebbero e tornerebbero dal file in un
  attimo. Le prove fatte sul telefono per la 2.1 dicono che non succede.

## Le corse

Tutte dalla coda condivisa della VM, il 23 dicembre.

| Corsa | Esito |
|---|---|
| Rossa: le prove fisse sul codice di partenza | 6 prove, 5 cadute. La sesta (`afterALongHole…`) la prima volta è passata e, ripetuta da sola, è caduta per la rotella: su quella il rosso dipende dai tempi |
| Interfaccia (`ui.*`), prima dell'unione | 1513 prove, 7 cadute, tutte mie: la controfigura del motore si scambiava con quella di altre prove |
| Interfaccia, con `43ad2985` dentro | 1515 prove, tutte passate |
| Dati, accesso, download, orologio lato telefono, widget, più `checkReleaseManifestComponents` | 757 prove, tutte passate |
| Dopo l'ultima correzione: `ui/offline`, `ui/requests`, il cuore | 65 prove, tutte passate |
| Sequenze a caso, 1000–1399 | 400, una caduta: la 1341, sotto |
| Prove senza rete col banco ritoccato | 18 prove, tutte passate |
| Sequenze a caso, 1000–1599, codice e banco finali | 600, nessuna caduta |

**La 1341.** Era ancora l'orologio del banco: saltava prima che una domanda arrivasse al suo filo, e l'app la credeva
bloccata da 20 secondi. Ripetuta 60 volte per modo: senza aspettare le risposte cade 27 volte, aspettandole mai. È cambiata
solo la prova.

Non ho rifatto tutta la riproduzione e le AirPods: non ne ho toccato i file. Ho rifatto le prove che passano dal menu del
brano (`PlaybackCoherenceTest`) e dall'albero per l'auto.

## Che cosa provare sul telefono

1. Libreria, un filtro, una ricerca, a metà lista. Modalità aereo per 10 secondi, poi via: non si muove niente.
2. Lo stesso per 5 minuti: appare la riga, poi sparisce, e la lista è ancora lì.
3. Una playlist lunga aperta, uscendo di casa.
4. Modalità aereo, app chiusa dalle recenti e riaperta: Libreria e Home con le copertine, playlist già viste apribili,
   brani scaricati che suonano.
5. Offline dalle Impostazioni, poi «Torna online» dalla Home.
6. Uscire, poi modalità aereo e riaprire: niente dell'account di prima, e «Per accedere serve la rete.».
