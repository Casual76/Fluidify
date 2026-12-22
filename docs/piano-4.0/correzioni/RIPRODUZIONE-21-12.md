# Riproduzione · correzioni del 21/12

Parte da [R.md](../revisioni/APP-21-12/R.md) e dalle [decisioni di Alessio](../revisioni/APP-21-12/DECISIONI.md). Ramo `t3/fluidify-riproduzione-21-12`. Tutto provato sulla VM: **nessun telefono, nessun APK installato**. Quello che resta da vedere sul telefono è in fondo, in ordine.

## Uscire di casa con Soloist

È il caso raccontato da Alessio. Com'è adesso, passo per passo:

| Passo | Prima | Adesso |
|---|---|---|
| La rete manca, Soloist ha ancora musica in memoria | Dopo 8 s si passava all'integrato, che il brano non l'aveva. Con il brano scaricato si cambiava **subito** | La musica va avanti finché esce suono. La rete da sola non basta più a cambiare lettore |
| La memoria finisce, il brano è scaricato | — | Dopo 1,2 s di silenzio parte la copia sul telefono, dallo stesso punto. Resta lì fino alla fine del brano, anche se la rete torna |
| La memoria finisce, il brano non è scaricato | Silenzio, e niente che riprendesse | Si aspetta, con «In attesa della rete». Nessuna scadenza |
| La rete torna | Play non bastava | Soloist ha 10 s per riprendere da solo. Se non ce la fa, lo stesso brano riparte con l'integrato dallo stesso punto, e Soloist si riavvia per il brano dopo |
| Nel frattempo hai messo in pausa, è arrivata una chiamata, hai staccato le cuffie | — | Non riparte niente. Dopo la chiamata riprende come sempre |
| La qualità per Wi-Fi e dati è diversa | Soloist teneva la vecchia finché restava davanti | Il brano in corso finisce com'è. Il successivo lo suona l'integrato mentre Soloist si riavvia con la qualità nuova, e quello dopo ancora torna a Soloist. Vale nei due versi e anche con «ripeti uno» |

**Come si riconosce che la musica è finita.** Soloist scrive il suono molte volte al secondo: se per 1,2 s non arriva niente, la memoria è vuota. Non c'è modo di saperlo prima, perché Soloist non dice quanta musica ha da parte: fra la fine e la copia si sente quindi un buco di circa un secondo e mezzo.

**Soloist che si ferma da solo.** Senza rete può dire «in pausa» o «niente». Prima l'app lo prendeva per una pausa dell'utente e la musica non tornava più. Ora, se la rete non c'è, è musica finita e la voglia di ascoltare resta. Una pausa dal PC non può arrivare senza rete.

**Un costo da sapere.** Con «Solo Wi-Fi» per gli scaricati, uscendo di casa il brano in corso finisce in streaming sui dati (al massimo un brano). Prima passava subito alla copia, a metà.

La decisione sta in una classe sola, senza Android: [NetworkWait.kt](../../../app/src/main/java/dev/lelonio/square/playback/NetworkWait.kt) (`SoloistSilence`). La sequenza intera è provata in `PlaybackServiceReviewTest`, con il servizio e il motore di Soloist veri e la rete in mano alla prova:

- `leavingHomeTheMusicInMemoryGoesOn`, e lo stesso con la copia;
- `leavingHomeTheCopyGoesOnWhereTheMusicEnds` (brano scaricato, poi rete che torna);
- `leavingHomeForAMomentSoloistGoesOnByItself` (non scaricato, pochi secondi);
- `leavingHomeForMinutesTheSongGoesOnFromItsPlace` (non scaricato, quattro minuti);
- tre pause e una chiamata durante l'attesa;
- `leavingTheWifiTheQualityChangesBetweenTwoSongs` e il verso opposto.

## Prima fase

| Voce | Prima | Adesso | Dove | Prova |
|---|---|---|---|---|
| **R-1** Due musiche insieme | Un Play dal PC faceva suonare l'integrato sopra il file o il video | L'integrato viene davanti, il file si ferma, notifica e cuffie comandano quello che si sente. L'ultima parola di un brano appena messo da parte non conta (1,5 s) | `PlaybackService.bringEngineForward` | `musicSentFromThePcNeverSoundsOverALocalFile`, `theEchoOfTheSongJustParked…` |
| **R-2** Scelta dall'orologio persa | Il comando andava al player che c'era | Prima si sceglie il player, poi si carica. «Fatto» solo se il player ha preso la lista. Vale per playlist, radio e «aggiungi alla coda» | `PlaybackSelection.kt`, `MediaBrowseTree.playList/enqueue`, `PhoneWearBridge` | `PlaybackSelectionTest` |
| **R-3** Caricamento senza fine | Vedi sotto | Il brano riparte dal suo punto al ritorno della sessione o della rete, a Play, e comunque ogni tanto (30 s, poi sempre più di rado fino a 5 min). Mai dopo una pausa, mai se la musica è passata a un PC | `player.rs`, `LibrespotPlayer.onLoadFailed` | `playAfterAFailedLoad…`, `aSongThatCouldNotLoad…` (2), `aSongPausedWhile…`, Rust `a_song_that_only_did_not_load…` |
| **R-5** DNS vecchi | Scritti solo all'avvio di Soloist | Riscritti a ogni cambio di rete, con file nuovo e rinomina; anche quando i DNS arrivano dopo la rete. Se Soloist resta muto con la rete presente si riavvia | `SoloistRuntime.writeResolver`, `SoloistEngine.checkQuality`, `SoloistLink.onNetwork` | `aNetworkChangeRewritesTheNameServers`, `other name servers come as another file…` |
| **R-6** Galleria | 8 s e via | Vedi la sezione sopra | `NetworkWait.kt`, `PlaybackService.watchSoloist`, `SoloistLink.refresh` | la sequenza, `SoloistSilenceTest` (9) |
| **R-7** Tocco perso | Comandi non offerti, Android li scartava in silenzio | Brano, lista, riga della coda, Play e pausa restano validi e partono quando il canale torna. File e scaricati vanno subito al loro player. Dopo 8 s senza canale il brano lo suona l'integrato. Dopo 15 s Soloist si riavvia, se non sta suonando | `SoloistPlayer` (`CHOICE_COMMANDS`, `awaitChannel`), `SoloistEngine.watchReconnect` | `aSongChosenWhileReconnecting…` (2), `aPauseWhileReconnecting…`, `aRowOfTheQueue…`, `aChannelThatStaysDown…` |
| **R-8** Qualità non applicata | La funzione usciva se l'integrato non era davanti | Basta che il motore sia acceso | `PlaybackService.reconfigureEngine` | `aQualityChosenBehindAnotherPlayer…` |
| **R-13** Da un file a Soloist | Senza sorveglianza e senza coda a mano | Stessa chiamata completa di quando si arriva dall'integrato | `PlaybackService.onSoloistInFront` | `aFilePlayedInBetween…` |
| **R-16** Coda che scorre da sola | Ogni brano non caricato era «non disponibile» per tutta la sessione, e si saltava | Si salta solo un brano rifiutato dal catalogo. Con la rete presente un brano ha due tentativi, il successivo i suoi, poi ci si ferma e si aspetta | `spirc.rs`, `not_loaded.rs`, `LibrespotPlayer.onLoadFailed` | `theQueueNeverRunsPastTwoSongs…`, Rust |
| **R-17** Collegamento dimenticato | Al primo «non sei dentro» | Prima un riavvio con la sessione tenuta. Si dimentica solo se resta fuori 60 s con la rete presente. Senza rete mai | `SoloistEngine.doubtSignOut` | `oneWordOfBeingSignedOut…`, `aSoloistThatStaysSignedOut…`, `withoutANetworkNoSignOut…` |

**Le prove cadono sul codice di partenza.** Prima di correggere ho fatto girare le prove nuove sul codice com'era (`fy-ri2112-rosso`, 378 prove): ne cadono 12, tutte nuove, e le 366 di prima passano. Coprono R-1, R-3 (2), R-5, R-6 (2), R-7, R-8, R-10, R-12, R-13 e R-17. Una seconda corsa mostra che la causa di R-6 sono proprio gli 8 secondi: dopo 6 Soloist è ancora davanti, entro 10 no. Per R-2, R-4 e R-9 la prova usa pezzi che prima non esistevano (l'ingresso unico, l'ascoltatore spostato, la fine del video), quindi sul codice vecchio non si può nemmeno compilare: il difetto lì è mostrato dal codice, come in R.md. Lo stesso vale per le altre voci basse della seconda fase.

**R-3, la causa vera è un'altra.** R.md dice che il motore finisce i tentativi e poi resta fermo. In realtà si fermava **al primo**: dopo il primo caricamento fallito preparava la riprova, ma nessuno ne leggeva la risposta finché non arrivava un altro comando. La prova Rust nuova aspettava 20 s e non arrivava niente. Ora i quattro tentativi si fanno davvero, ed è probabile che da solo questo tolga gran parte dei «gira ancora».

**Miglioramento 1 (un solo ingresso).** Fatto: app, auto e voce passano da `onSetMediaItems`; orologio, radio e widget da `playSelection`; Connect da `bringEngineForward`. Tutti decidono il player con `ensurePlayerFor` prima di caricare.

**Miglioramento 2 (guardiano).** Fatto solo per Soloist e solo in forma semplice: 10 s di silenzio con la rete presente, mentre la musica è voluta, e il brano passa all'integrato. Non può far ripartire niente dopo una pausa, una chiamata o le cuffie staccate: con la musica non voluta azzera tutto (`nothingIsDoneForMusicNobodyWants`). Per l'integrato bastano le riprove di R-3.

**«In attesa della rete».** Il dato è `NetworkWait.waiting`, la stringa `rete_in_attesa` (otto lingue). L'ho messa nella notifica e nell'avviso «offline» delle liste. **Il lettore e il widget li fa l'altro ramo**: basta leggere quel valore. Durante l'attesa il player dice «in caricamento» con Play attivo, quindi il servizio resta in piedi, e il telefono sta sveglio per i primi 10 minuti.

## Seconda fase

| Voce | Prima | Adesso | Dove | Prova |
|---|---|---|---|---|
| **R-4** Widget fermo | Seguiva solo l'integrato | Segue chi è davanti, anche i pulsanti casuale e ripeti di notifica e auto. Lo stato nuovo arriva subito a ogni cambio | `PlaybackService.outsideListener` | `theWidgetFollowsSoloist` |
| **R-9** Fine del video | Ultimo brano: ripartiva in audio da metà. Ripeti uno: andava al dopo | Come la fine del brano: ripeti uno lo rifà, dopo l'ultimo silenzio | `afterVideo`, `Request.Ended` | `theEndOfAVideoIsTheEndOfItsSong`, `theLastVideoOfAListEndsInSilence` |
| **R-10** Video con Soloist | Pulsante morto | La coda di Soloist passa in silenzio all'integrato, parte il video, e uscendo si torna **direttamente** a Soloist, stesso brano e stesso punto | `PlaybackService.videoSelection`, `leaveVideoOwned` | `aSongOnSoloistCanBeWatched`, `leavingTheVideoGoesBackToSoloist…`, `leavingAPausedVideoStaysPaused` |
| **R-11** Volume dal PC | Abbassava i campioni; a ogni collegamento tornava al 100% | Muove il volume del telefono, con le regole già usate per Soloist (salita di due passi al massimo a inizio brano). Il PC vede il volume vero. L'orologio resta com'era | `ConnectPhoneVolume.kt`, `spirc.rs`, `engine.rs` | `ConnectPhoneVolumeTest` (4) |
| **R-12** Download dati per falliti | 5 errori di rete e il brano restava «non riuscito» | Gli errori di rete si ritentano sempre più di rado ma senza limite. «Non disponibile», «nessun file», 404 e 410 contano come prima | `DownloadQueue.isNetwork`, `DownloadStore.onFailed` | `aBadNetworkIsNotTheSongsFault` |
| **R-14** Timer a fine brano nei Mix | Il cambio valeva solo negli ultimi 2,5 s | Se Soloist sta mixando e nessuno ha chiesto il cambio, vale negli ultimi 30 s | `SoloistPlayer.changedByItself`, timer del servizio | `onlyASongThatComesByItself…`; il resto sul telefono |
| **R-15** Ascolto spezzato | Due ascolti brevi | Uno solo, se il brano continua dallo stesso punto. **A Spotify restano due parziali**: ogni player manda i suoi e non si possono unire | `ListeningRecorder` | `aSongThatChangesPlayerHalfway…`, `theSameSongChosenAgain…` |
| **R-18** File rotto | Fermava la coda, senza spiegazione ad app chiusa | Passa al file dopo e lo dice. Dopo 10 di fila si ferma | `SkipBrokenFiles.kt` | `SkipBrokenFilesTest` (5) |
| **R-19** Da Smart Shuffle all'integrato | Il casuale si spegneva | Resta acceso, nell'ordine ascoltato. L'ordine originale della playlist lo sa solo Soloist: spegnendo il casuale resta quest'ordine | `saveHandover` | `smartShuffleHandsOverAShuffledList` |
| **R-20** Timer a minuti con Soloist | Stop di colpo | Sfuma in 6 s, sull'uscita del telefono. Con un DAC USB «bit-perfect» Android ignora quel volume e lo stop resta di colpo | `SoloistPlayer.outputGain`, `fadeSoloistOutAndPause` | `theSleepTimerFadesSoloist` |
| **R-21** Ultimo brano tagliato | Con la dissolvenza si perdevano gli ultimi secondi | Se dopo non c'è niente si sente fino in fondo | `player.rs`, `spirc.rs`, `LibrespotPlayer` | Rust `the_last_song_with_a_crossfade…`, `theLastSongIsOverOnlyWhenItIsOver` |
| **R-22** Dati persi | Dopo un riavvio o il ritorno da Soloist mancavano «E», album e «Vai all'album» | Salvati e rimessi | `PlaybackService` (`withRecordOf`, `restoreTimeline`) | `theRecordAndTheRatingAreSavedWithTheSong` |
| **R-23** Il motore non parte | Play in caricamento per sempre | Messaggio, il pulsante torna Play, e il comando dopo ci riprova | `engineDidNotStart`, `giveUpWaitingForEngine` | `aPlayWithNoEngineIsGivenUp` |
| **R-24** Coda di sorgente diversa | «Non aggiunto: avvia un brano di questa sorgente…» | Dice che cosa sta suonando e che cosa fare | `i06SourceMismatchText`, usato da app e servizio | `localAdditionToSpotifyFailsTheWholeBlock…` |
| **R-25** Coda salvata sul filo principale | Testo intero a ogni evento e ogni 10 s | Il testo si prepara su un filo suo. Ogni 10 s si salva solo la posizione, in un file a parte | `PlaybackStore` | `PlaybackStorePlaceTest` (5) |
| **R-26** Ascoltatore del riverbero | Uno in più a ogni rientro | Uno solo, in `onCreate` | `PlaybackService` | — (una riga spostata) |

## Mappa degli eventi, dopo le correzioni

Solo le righe di [R.md](../revisioni/APP-21-12/R.md#mappa-degli-eventi) che cambiano. Le altre restano valide.

| Evento | Player integrato | Soloist | Uguale? |
|---|---|---|---|
| Play da playlist, album, ricerca, brano | Lista intera dal brano scelto | Uguale, anche mentre Soloist si ricollega: la scelta aspetta fino a 8 s, poi all'integrato | Sì |
| Le stesse scelte dall'orologio, e la radio | Prima il player giusto, poi la lista | Uguale | Sì, anche con un file o un video davanti |
| Video | Passa al video e torna | Uguale, e torna direttamente a Soloist | Sì |
| Fine di un video | Come la fine del brano | Uguale | Sì |
| File del telefono illeggibile | Si salta al file dopo | — | — |
| Brano mandato dal PC con un file o un video davanti | L'integrato viene davanti, il resto si ferma | Soloist viene davanti, con sorveglianza e coda a mano | Sì |
| Volume dal PC | Muove il volume del telefono | Uguale | Sì |
| Smart Shuffle | Non c'è. Ereditando la coda resta il casuale | C'è | Quasi |
| Timer a minuti | Sfuma in 6 s | Uguale, tranne in «bit-perfect» | Sì |
| Timer a fine brano | Alla fine | Uguale, anche nei Mix | Da vedere sul telefono |
| Fine dell'ultimo brano | Si sente intero anche con la dissolvenza | Uguale | Sì |
| Buco breve | Continua dalla memoria | Uguale, senza limite di tempo | Sì |
| Buco lungo, non scaricato | Aspetta e riprende da solo, stesso punto | Uguale. Se non ce la fa in 10 s dal ritorno della rete, passa all'integrato | Sì |
| Buco lungo, scaricato | Suona la copia | Finita la memoria, la copia dallo stesso punto | Sì |
| Wi-Fi ↔ dati | Si ricollega, la qualità cambia dal brano dopo | DNS nuovi subito, la qualità cambia fra due brani | Sì |
| Il canale con Soloist si rompe | — | Le scelte aspettano. Dopo 15 s Soloist si riavvia, se non suona | — |
| Soloist dice di essere fuori | — | Riavvio. Collegamento dimenticato solo dopo 60 s con la rete | — |
| Qualità cambiata dalle impostazioni | Dal brano dopo, chiunque sia davanti | Fra due brani | Sì |
| Ascolti in cronologia, cambiando lettore a metà | Uno | Uno | A Spotify due parziali |

## Da provare sul telefono, in ordine

1. **Uscire di casa.** Soloist in lossless su Wi-Fi, un brano **non** scaricato appena cominciato. Spegni il Wi-Fi e lascia i dati spenti: la musica deve andare avanti. Quando finisce deve comparire «In attesa della rete» nella notifica. Accendi i dati: deve riprendere entro 10-15 s, dallo stesso punto. Segna quanti secondi di musica aveva in memoria.
2. **La stessa cosa con un brano scaricato.** A memoria finita deve passare alla copia, con un buco di circa un secondo e mezzo.
3. **DNS (R-5).** Come al punto 1, ma con i dati già accesi, così si passa da Wi-Fi a dati senza vuoto. Ascolta 5 minuti: deve arrivare in fondo al brano, e il brano dopo deve partire. Nella diagnostica di Soloist non deve comparire «CURL error: 6». È la prova che dice se Soloist rilegge davvero il file.
4. **Qualità fra due brani.** Dal punto 3: il secondo brano parte con l'integrato, il terzo con Soloist a qualità dati. Poi riaccendi il Wi-Fi e ripeti al contrario. Conta il silenzio fra un brano e l'altro.
5. **Pausa durante l'attesa.** Come al punto 1, ma premi pausa mentre aspetta. Riaccendi la rete, aspetta due minuti: silenzio. Ripeti con una chiamata al posto della pausa: deve riprendere dopo la chiamata.
6. **Schermo spento per più di 10 minuti senza rete**, con la musica in attesa, poi rete di nuovo. Dopo i 10 minuti il telefono può dormire: guarda quanto ci mette a riprendere.
7. **Integrato senza Soloist (R-3).** Soloist spento, brano non scaricato, modalità aereo per 2 minuti, poi via. Deve ripartire da solo.
8. **MP3 e PC (R-1).** Fai suonare un file del telefono, poi Play dal PC verso Fluidify: si deve sentire solo Spotify, e la pausa della notifica deve fermarlo.
9. **MP3 e orologio (R-2).** File in pausa, poi una playlist dall'orologio. Poi «Aggiungi alla coda» dall'orologio con il file davanti: l'orologio deve dire che non è riuscito.
10. **Video con Soloist (R-10).** Passa al video a metà brano, torna all'audio: stesso brano, stesso punto, ancora Soloist. Poi lascia finire il video.
11. **Volume dal PC con l'integrato (R-11).** Deve muoversi il cursore del telefono, e dopo un ricollegamento non deve saltare al 100%.
12. **Timer.** «A fine brano» in una playlist Mix con Soloist (R-14). «Fra 5 minuti» con Soloist: deve sfumare (R-20).
13. **Widget con Soloist (R-4):** titolo, copertina e Play/Pausa a ogni cambio.
14. **Dissolvenza sull'ultimo brano (R-21),** autoplay spento: deve sentirsi fino in fondo.

## Che cosa resta

- **Il buco di circa 1,5 s** fra la fine della memoria di Soloist e la copia. Per toglierlo servirebbe sapere quanta musica Soloist ha da parte, e non lo dice.
- **Togliere o spostare un brano della coda** mentre il canale con Soloist è giù non ha effetto: la riga torna al suo posto. Scegliere e aggiungere invece funzionano.
- **Riga «In attesa della rete» nel lettore e nel widget**: li fa l'altro ramo, con `NetworkWait.waiting`.
- **T2, T4, T7, W1, W2** restano annotati, come chiesto. Non toccati: `airpods/`, `ui/player`, il widget, F-4, F-20, l'engine, i testi esistenti.
- Nessuna firma usata da `airpods/` è cambiata. `LibrespotPlayer` ha un parametro in più in coda, con valore di serie.

## Corse

Dalla coda condivisa della VM, Java 21. Nessuna prova saltata.

| Corsa | Che cosa | Esito |
|---|---|---|
| `fy-ri2112-rosso` | Prove nuove sul codice **di partenza** | 378 prove, 12 cadute, tutte nuove e attese |
| `fy-ri2112-rosso2` | R-6 sul codice di partenza, con i secondi contati | 2 su 2 cadono |
| `fy-ri2112-servizio3`, `verde1` | Prima fase | 413 prove, tutte passate |
| `fy-ri2112-finale-app` | `:app`: riproduzione, dati, download, orologio, widget, motori | 1069 prove, 1 caduta: aspettava il messaggio vecchio di R-24 |
| `fy-ri2112-finale-moduli` | `:core` 66, `:soloist` 309, `:wear` 204 | 1 caduta in `:soloist`: una parola della diagnostica che il filtro nasconde |
| `fy-ri2112-finale-dopo` | Dopo le due correzioni: `:soloist` 309, riproduzione e servizio di `:app` 666 | 975 prove, tutte passate |
| `cargo test --lib` | Motore nativo | 78 prove, tutte passate |
| `cargo ndk check` arm64 | Il motore compila per Android | Sì |

Le due correzioni dopo la corsa grande toccano solo un messaggio e una riga di diagnostica: dati, download, orologio e widget non sono stati rifatti dopo.
