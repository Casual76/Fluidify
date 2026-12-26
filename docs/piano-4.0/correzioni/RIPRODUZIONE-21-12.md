# Riproduzione · correzioni del 21/12

Parte da [R.md](../revisioni/APP-21-12/R.md) e dalle [decisioni di Alessio](../revisioni/APP-21-12/DECISIONI.md). Ramo `t3/fluidify-riproduzione-21-12`. Tutto provato sulla VM: **nessun telefono, nessun APK installato**. Quello che resta da vedere sul telefono è in fondo, in ordine.

Il 22/12 due revisioni indipendenti hanno trovato 32 punti (A-1…A-17 su Soloist, notifica, video e comandi; B-1…B-15 su motore, volume, download e ascolti). Sono corretti tutti, uno o pochi per commit: sono nella sezione [Dopo le due revisioni](#dopo-le-due-revisioni-2212). Gli stessi revisori hanno poi ricontrollato tutto e trovato altri 24 punti (C-1…C-10 e A2-1…A2-14): sono in [Dopo il ricontrollo](#dopo-il-ricontrollo-2212), corretti tutti meno uno, C-9, che resta fra i limiti. Il controllo finale ne ha trovati altri nove (D-1…D-9), di cui sette da correggere: sono in [Dopo il controllo finale](#dopo-il-controllo-finale-2212), con le sequenze a caso. La quarta revisione, E-1…E-10, è in [Dopo la quarta revisione](#dopo-la-quarta-revisione-2212): corretti tutti. Dopo l'unione, la [sequenza 60009](#dopo-lunione-la-sequenza-60009-2312) e la [coda con Soloist](#la-coda-con-soloist-2312), con C-1; e i [sei punti del suo controllo](#il-controllo-della-coda-2312), D-1…D-6. Le tabelle qui sotto dicono già com'è adesso.

## Uscire di casa con Soloist

È il caso raccontato da Alessio. Com'è adesso, passo per passo:

| Passo | Prima | Adesso |
|---|---|---|
| La rete manca, Soloist ha ancora musica in memoria | Dopo 8 s si passava all'integrato, che il brano non l'aveva. Con il brano scaricato si cambiava **subito** | La musica va avanti finché esce suono. La rete da sola non basta più a cambiare lettore |
| La memoria finisce, il brano è scaricato | — | Dopo 1,2 s di silenzio parte la copia sul telefono, dallo stesso punto. Se Android crede ancora al Wi-Fi, dopo 2,5 s. Resta lì fino alla fine del brano, anche se la rete torna |
| La memoria finisce, il brano non è scaricato | Silenzio, e niente che riprendesse | Si aspetta, con «In attesa della rete», **al massimo 15 minuti**. Poi resta il brano con Play da premere |
| **Il brano finisce** mentre la rete manca | Silenzio, con il successivo magari già sul telefono | Si passa al successivo da 0: la sua copia se c'è, altrimenti si aspetta lui |
| La rete torna | Play non bastava | L'app chiede all'account chi ha la musica: se intanto suona un PC, resta al PC. Altrimenti Soloist ha 10 s per riprendere da solo, **6 se si era dichiarato fermo**. Se non ce la fa, lo stesso brano riparte con l'integrato dallo stesso punto, e Soloist si riavvia per il brano dopo |
| Pausa e Play, una chiamata breve o le AirPods tolte e rimesse, **con musica ancora in memoria** | La musica ripartiva | Riparte subito dallo stesso punto, senza rete. Se in memoria non c'era niente, dopo 2 s si torna ad aspettare |
| Nel frattempo hai messo in pausa o hai staccato le cuffie | — | Non riparte niente |
| Nel frattempo è arrivata una chiamata o una sveglia | — | Finita quella si torna ad aspettare la rete. I 15 minuti non ricominciano, e il tempo della chiamata conta. Ricominciano a ogni comando tuo |
| Sono passati 15 minuti | — | Resta il brano con Play, e la scritta «La rete non è tornata» finché non lo premi o cambi brano |
| La qualità per Wi-Fi e dati è diversa | Soloist teneva la vecchia finché restava davanti | Il brano in corso finisce com'è. Il successivo lo suona l'integrato mentre Soloist si riavvia con la qualità nuova, e quello dopo ancora torna a Soloist. Vale nei due versi e anche con «ripeti uno» |

**Come si riconosce che la musica è finita.** Soloist scrive il suono molte volte al secondo: se per 1,2 s non arriva niente, la memoria è vuota. Non c'è modo di saperlo prima, perché Soloist non dice quanta musica ha da parte: fra la fine e la copia si sente quindi un buco di circa un secondo e mezzo.

**Soloist che si ferma da solo.** Può dire «in pausa» o «niente». Prima l'app lo prendeva per una pausa dell'utente e la musica non tornava più. Ora uno stop che nessuno ha chiesto da qui, e che arriva dopo almeno 0,8 s senza suono, è musica finita: la voglia di ascoltare resta, e decide la risposta dell'account. Una pausa dal PC ferma musica che sta suonando, e resta una pausa. Il caso ambiguo è una pausa dal PC premuta mentre un brano si carica («Avanti» e subito «Pausa»). Lì decide l'account: se risponde entro 2 s il collegamento funziona e quello stop è di qualcuno, quindi ci si crede. È invece il buco se l'account tarda, se la rete è mancata **o è cambiata** da quando è cominciato il brano, o se il silenzio durava già da 5 s. Così uscendo di casa la musica riparte anche quando Android passa dal Wi-Fi ai dati senza mai dire che la rete manca. Il prezzo: in quei casi una pausa dal PC va ripetuta.

**Soloist che dice «non sono dentro» perché manca la rete.** Prima l'app zittiva subito anche la musica ancora in memoria. Ora la lascia finire: è lo stesso avvio di Soloist, già riconosciuto come l'account dell'app, e senza rete nessun altro può entrarci. Vale anche se lo ripete. Finché quella musica si sente l'app segue Soloist come sempre: pausa, Play e il brano che cambia. Quando la rete torna, Soloist ha una quindicina di secondi per rientrare da solo, e intanto quella musica continua. Il permesso finisce lì, o subito se cambia l'account dell'app o con la modalità offline scelta a mano. Se invece Android dice che la rete c'è, si zittisce come prima: lì un altro account potrebbe entrare.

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
| **R-3** Caricamento senza fine | Vedi sotto | Il brano riparte dal suo punto al ritorno della sessione o della rete, a Play, e comunque ogni tanto (30 s, poi sempre più di rado fino a 5 min, per 15 minuti al massimo). Mai dopo una pausa, mai se la musica è passata a un PC: prima lo si chiede all'account | `player.rs`, `LibrespotPlayer.onLoadFailed` | `playAfterAFailedLoad…`, `aSongThatCouldNotLoad…` (2), `aSongPausedWhile…`, Rust `a_song_that_only_did_not_load…` |
| **R-5** DNS vecchi | Scritti solo all'avvio di Soloist | Riscritti a ogni cambio di rete, con file nuovo e rinomina; anche quando i DNS arrivano dopo la rete. Se Soloist resta muto con la rete presente si riavvia | `SoloistRuntime.writeResolver`, `SoloistEngine.checkQuality`, `SoloistLink.onNetwork` | `aNetworkChangeRewritesTheNameServers`, `other name servers come as another file…` |
| **R-6** Galleria | 8 s e via | Vedi la sezione sopra | `NetworkWait.kt`, `PlaybackService.watchSoloist`, `SoloistLink.refresh` | la sequenza, `SoloistSilenceTest` (9) |
| **R-7** Tocco perso | Comandi non offerti, Android li scartava in silenzio | Brano, lista, riga della coda, Play e pausa restano validi e partono quando il canale torna. File e scaricati vanno subito al loro player. Dopo 8 s senza canale il brano lo suona l'integrato. Dopo 15 s Soloist si riavvia, se non sta suonando | `SoloistPlayer` (`CHOICE_COMMANDS`, `awaitChannel`), `SoloistEngine.watchReconnect` | `aSongChosenWhileReconnecting…` (2), `aPauseWhileReconnecting…`, `aRowOfTheQueue…`, `aChannelThatStaysDown…` |
| **R-8** Qualità non applicata | La funzione usciva se l'integrato non era davanti | Basta che il motore sia acceso | `PlaybackService.reconfigureEngine` | `aQualityChosenBehindAnotherPlayer…` |
| **R-13** Da un file a Soloist | Senza sorveglianza e senza coda a mano | Stessa chiamata completa di quando si arriva dall'integrato | `PlaybackService.onSoloistInFront` | `aFilePlayedInBetween…` |
| **R-16** Coda che scorre da sola | Ogni brano non caricato era «non disponibile» per tutta la sessione, e si saltava | Si salta solo un brano rifiutato dal catalogo, e subito. Con la rete presente un brano non ancora cominciato ha due tentativi, il successivo i suoi, poi ci si ferma e si aspetta | `spirc.rs`, `load_failure.rs`, `LibrespotPlayer.onLoadFailed` | `theQueueNeverRunsPastTwoSongs…`, Rust |
| **R-17** Collegamento dimenticato | Al primo «non sei dentro» | Prima un riavvio con la sessione tenuta. Si dimentica solo se resta fuori 60 s con la rete presente. Senza rete mai | `SoloistEngine.doubtSignOut` | `oneWordOfBeingSignedOut…`, `aSoloistThatStaysSignedOut…`, `withoutANetworkNoSignOut…` |

**Le prove cadono sul codice di partenza.** Prima di correggere ho fatto girare le prove nuove sul codice com'era (`fy-ri2112-rosso`, 378 prove): ne cadono 12, tutte nuove, e le 366 di prima passano. Coprono R-1, R-3 (2), R-5, R-6 (2), R-7, R-8, R-10, R-12, R-13 e R-17. Una seconda corsa mostra che la causa di R-6 sono proprio gli 8 secondi: dopo 6 Soloist è ancora davanti, entro 10 no. Per R-2, R-4 e R-9 la prova usa pezzi che prima non esistevano (l'ingresso unico, l'ascoltatore spostato, la fine del video), quindi sul codice vecchio non si può nemmeno compilare: il difetto lì è mostrato dal codice, come in R.md. Lo stesso vale per le altre voci basse della seconda fase.

**R-3, la causa vera è un'altra.** R.md dice che il motore finisce i tentativi e poi resta fermo. In realtà si fermava **al primo**: dopo il primo caricamento fallito preparava la riprova, ma nessuno ne leggeva la risposta finché non arrivava un altro comando. La prova Rust nuova aspettava 20 s e non arrivava niente. Ora i quattro tentativi si fanno davvero, ed è probabile che da solo questo tolga gran parte dei «gira ancora».

**Miglioramento 1 (un solo ingresso).** Fatto: app, auto e voce passano da `onSetMediaItems`; orologio, radio e widget da `playSelection`; Connect da `bringEngineForward`. Tutti decidono il player con `ensurePlayerFor` prima di caricare.

**Miglioramento 2 (guardiano).** Fatto solo per Soloist e solo in forma semplice: 10 s di silenzio con la rete presente, mentre la musica è voluta, e il brano passa all'integrato. Non può far ripartire niente dopo una pausa, una chiamata o le cuffie staccate: con la musica non voluta azzera tutto (`nothingIsDoneForMusicNobodyWants`). Per l'integrato bastano le riprove di R-3.

**«In attesa della rete».** Il dato è `NetworkWait.waiting`, la stringa `rete_in_attesa` (otto lingue). È vero solo quando per Android la rete manca. `NetworkWait.missing` dice di più: `NETWORK`, oppure `SONG` quando la rete c'è ma il brano non si carica (`rete_brano_riprovo`, «Il brano non si carica, riprovo»). Le due scritte vanno nella notifica, sulla schermata di blocco e nell'avviso «offline» delle liste. **Il lettore e il widget li fa l'altro ramo**: `waiting` è rimasto com'era, `missing` è a disposizione. Durante l'attesa il player dice «in caricamento» con Play attivo, quindi il servizio resta in piedi, e il telefono sta sveglio per i primi 10 minuti, una volta sola per attesa.

## Seconda fase

| Voce | Prima | Adesso | Dove | Prova |
|---|---|---|---|---|
| **R-4** Widget fermo | Seguiva solo l'integrato | Segue chi è davanti, anche i pulsanti casuale e ripeti di notifica e auto. Lo stato nuovo arriva subito a ogni cambio | `PlaybackService.outsideListener` | `theWidgetFollowsSoloist` |
| **R-9** Fine del video | Ultimo brano: ripartiva in audio da metà. Ripeti uno: andava al dopo | Come la fine del brano: ripeti uno lo rifà, dopo l'ultimo silenzio | `afterVideo`, `Request.Ended` | `theEndOfAVideoIsTheEndOfItsSong`, `theLastVideoOfAListEndsInSilence` |
| **R-10** Video con Soloist | Pulsante morto | La coda di Soloist passa in silenzio all'integrato, parte il video, e uscendo si torna **direttamente** a Soloist, stesso brano e stesso punto | `PlaybackService.videoSelection`, `leaveVideoOwned` | `aSongOnSoloistCanBeWatched`, `leavingTheVideoGoesBackToSoloist…`, `leavingAPausedVideoStaysPaused` |
| **R-11** Volume dal PC | Abbassava i campioni; a ogni collegamento tornava al 100% | Muove il volume del telefono, con le regole già usate per Soloist (salita di due passi al massimo a inizio brano). Il PC vede il volume vero. L'orologio resta com'era | `ConnectPhoneVolume.kt`, `spirc.rs`, `engine.rs` | `ConnectPhoneVolumeTest` (4) |
| **R-12** Download dati per falliti | 5 errori di rete e il brano restava «non riuscito» | Gli errori di rete si ritentano sempre più di rado, fino a 5 minuti. Dopo dieci a vuoto di fila la coda riposa e la notifica sparisce: riprende quando la rete cambia o con «Riprova». «Non disponibile», «nessun file», brano filtrato, 401, 403, 404, 410 e 451 contano come prima | `DownloadQueue.isNetwork`, `DownloadStore.onFailed` | `aBadNetworkIsNotTheSongsFault` |
| **R-14** Timer a fine brano nei Mix | Il cambio valeva solo negli ultimi 2,5 s | Se Soloist sta mixando e nessuno ha chiesto il cambio, vale negli ultimi 30 s | `SoloistPlayer.changedByItself`, timer del servizio | `onlyASongThatComesByItself…`; il resto sul telefono |
| **R-15** Ascolto spezzato | Due ascolti brevi | Uno solo, se il brano continua dallo stesso punto. **A Spotify restano due parziali**: ogni player manda i suoi e non si possono unire | `ListeningRecorder` | `aSongThatChangesPlayerHalfway…`, `theSameSongChosenAgain…` |
| **R-18** File rotto | Fermava la coda, senza spiegazione ad app chiusa | Passa al file dopo e lo dice. Dopo 10 di fila si ferma | `SkipBrokenFiles.kt` | `SkipBrokenFilesTest` (5) |
| **R-19** Da Smart Shuffle all'integrato | Il casuale si spegneva | Resta acceso, nell'ordine ascoltato. L'ordine originale della playlist lo sa solo Soloist: spegnendo il casuale resta quest'ordine | `saveHandover` | `smartShuffleHandsOverAShuffledList` |
| **R-20** Timer a minuti con Soloist | Stop di colpo | Sfuma in 6 s, sull'uscita del telefono. Con un DAC USB «bit-perfect» Android ignora quel volume e lo stop resta di colpo | `SoloistPlayer.outputGain`, `fadeSoloistOutAndPause` | `theSleepTimerFadesSoloist` |
| **R-21** Ultimo brano tagliato | Con la dissolvenza si perdevano gli ultimi secondi | Se dopo non c'è niente, o c'è di nuovo lo stesso brano, si sente fino in fondo | `player.rs`, `spirc.rs`, `LibrespotPlayer` | Rust `the_last_song_with_a_crossfade…`, `theLastSongIsOverOnlyWhenItIsOver` |
| **R-22** Dati persi | Dopo un riavvio o il ritorno da Soloist mancavano «E», album e «Vai all'album» | Salvati e rimessi | `PlaybackService` (`withRecordOf`, `restoreTimeline`) | `theRecordAndTheRatingAreSavedWithTheSong` |
| **R-23** Il motore non parte | Play in caricamento per sempre | Messaggio, il pulsante torna Play, e il comando dopo ci riprova. Anche al primo uso, senza una coda salvata | `engineDidNotStart`, `giveUpWaitingForEngine` | `aPlayWithNoEngineIsGivenUp` |
| **R-24** Coda di sorgente diversa | «Non aggiunto: avvia un brano di questa sorgente…» | Dice che cosa sta suonando e che cosa fare | `i06SourceMismatchText`, usato da app e servizio | `localAdditionToSpotifyFailsTheWholeBlock…` |
| **R-25** Coda salvata sul filo principale | Testo intero a ogni evento e ogni 10 s | Il testo si prepara su un filo suo. Ogni 10 s si salva solo la posizione, in un file a parte | `PlaybackStore` | `PlaybackStorePlaceTest` (5) |
| **R-26** Ascoltatore del riverbero | Uno in più a ogni rientro | Uno solo, in `onCreate` | `PlaybackService` | — (una riga spostata) |

## Dopo le due revisioni (22/12)

### Soloist, notifica, video e comandi (A)

| N | Prima | Adesso | Dove | Prova |
|---|---|---|---|---|
| **A-1** Il brano finisce nel buco | L'app guardava solo il brano appena finito, e lo faceva ripartire dal suo ultimo istante | Ci si sposta sul successivo da 0: copia, attesa e ripresa valgono per lui. Anche con Casuale, Ripeti tutto, Ripeti uno e una coda arrivata dal PC | `SoloistPlayer.goToAwaitedSong` | `aSongThatEndsInTheGap…` (3), `theLastSong…` (2) |
| **A-2** Sveglia o chiamata nell'attesa | Dopo 60 s si rinunciava per sempre | Una ripresa senza rete è la stessa attesa di prima, senza scadenza propria | `SoloistPlayer.waitInstead` | `aCallThatEndsInTheGap…`, `anAlarmThatEndsInTheGap…`, `aPauseAfterACall…` |
| **A-3** Wi-Fi morto | 10 s di silenzio prima della copia; un «in pausa» di Soloist fermava tutto | Con la copia 2,5 s. Uno stop non chiesto, dopo 0,8 s di silenzio, non è una pausa | `SoloistSilence`, `SoloistPlayer.ranOut` | `onADeadWifi…`, `aStopOfItsOwn…`, `aPauseFromAnotherDevice…` |
| **A-4** Scritta assente dalla notifica | Il metodo chiamato non ridisegnava, e il posto scelto non si vede su Android 13 e oltre | La notifica si ridisegna davvero. La scritta sta nel titolo «da mostrare», che la schermata di blocco usa. Titolo e artista veri non cambiano | `triggerNotificationUpdate`, `statusLine` nei due lettori | `theNotificationIsDrawnAgain…`, `theSessionSaysWhatIsMissing…` |
| **A-5** Video aperto, musica dal PC a Soloist | Riquadro nero e tasti morti | La modalità video si spegne in un posto solo, quando un altro lettore prende il suo | `PlaybackService.swapPlayerApplied` | `musicSentToSoloistOverAVideo…`, `fromSoloistToTheVideoAndBack` |
| **A-6** Il telefono ruba la musica al PC | Decideva con una risposta di prima del buco | Vedi B-4: una regola sola per i due lettori | `AccountWord` | `aSoloistThatWaited…LeavesTheMusicToAPc` |
| **A-7** Timer e notifica insieme | Il Play dopo restava a volume basso | Due livelli separati che si moltiplicano | `EngineLevel` | `EngineLevelTest` (4) |
| **A-8** Ripeti uno | Mai più a Soloist | Si contano i giri anche per l'integrato | `LibrespotPlayer.turn` | `aSongOnRepeatGoesBackToSoloist…` |
| **A-9** Brano a metà saltato | Dopo due tentativi si passava oltre | Un brano già cominciato non si lascia mai, e nessuno finché manca la sessione | `LibrespotPlayer.onLoadFailed` | `aSongAlreadyBegun…`, `withoutASessionNoSong…` |
| **A-10** Aggiungere mentre Soloist si ricollega | «Non riuscito», e poi compariva lo stesso, magari due volte | In una lista dell'app il brano c'è subito, una volta sola, e segue la lista ovunque vada. In una lista di Soloist la richiesta scade prima che l'app la dica fallita | `SoloistPlayer.handleAddMediaItems` | `aSongAddedWhileReconnecting…` (2), `aSongAddedToAPlaylist…` |
| **A-11** Orologio contro telefono | Vinceva la playlist dell'orologio, più vecchia | Il numero della scelta si prende quando arriva il comando. Vince l'ultima | `MediaBrowseTree.selectionAsked`, `PhoneWearBridge` | `WatchSelectionTest` (3), dal ponte vero al player |
| **A-12** Telefono sempre sveglio | Il blocco di 10 minuti a ogni tentativo | Uno solo per attesa | `PlaybackService.beginWait` | `thePhoneIsNotKeptAwake…` |
| **A-13** App aperta senza rete | Scritta dopo due minuti | La rete si legge all'avvio | `PlaybackService.watchForNetwork` | `anAppOpenedWithNoNetwork…` |
| **A-14** Comandi persi nel ricollegamento | Avanti dalle cuffie, righe di una lista del PC, Casuale e Ripeti | Tenuti e fatti al ritorno; Casuale e Ripeti si vedono subito | `SoloistPlayer` (`CHOICE_COMMANDS`) | `nextFromTheHeadset…`, `aRowOfThePcsList…`, `shuffleAndRepeat…` |
| **A-15** Rete persa durante un video | Video fermo e basta | Si torna al brano, che sa aspettare | `PlaybackService` | `aVideoThatCannotGoOn…` |
| **A-16** Soloist riavviato senza rete | Un tentativo al minuto, a vuoto | Il riavvio aspetta la rete | `SoloistEngine.restartSilent` | `aSoloistGoneSilentStartsOver…` |
| **A-17** Timer «a fine brano» e lista nuova | Poteva fermare il brano appena scelto | Una scelta azzera il segno | `SoloistPlayer.clearSelection` | `onlyASongThatComesByItself…` |

**Il limite di 15 minuti** (scelta di Alessio; prima era un'ora) sta in un punto solo, `NetworkWait.LIMIT_MS`, e vale anche se il telefono ha dormito nel frattempo (`afterAQuarterOfAnHour…` per i due lettori, `aPhoneThatSlept…`). Vedi [Quindici minuti di attesa](#quindici-minuti-di-attesa-2212).

**Togliere e spostare (R-7)** ora non si possono mentre Soloist si ricollega: il comando non parte, così la riga non salta avanti e indietro (`aQueueThatRefusesEdits…`). Media3 ha un comando solo per aggiungere, togliere e spostare: spegnerlo avrebbe spento anche aggiungere. Per questo il blocco sta nella coda dell'app (`DisplayedPlaybackQueue`), e il gesto si può ancora cominciare: disegnarlo spento tocca a `ui/player`, dell'altro ramo, con `SoloistFront.refusesEdits()`.

### Motore, volume, download e ascolti (B)

| N | Prima | Adesso | Dove | Prova |
|---|---|---|---|---|
| **B-1** Il brano che arriva da solo e non si carica | Cerchio senza fine, sul brano di prima | La riga segue quello che il motore carica, e partono le riprove di sempre. Un brano preso in anticipo continua a non cambiare niente | `LibrespotPlayer` (`engineLoads`) | `theNextSongThatDoesNotLoad…` accanto a `aSongFetchedAhead…`, `aSongSkippedToFromAPc…` |
| **B-2** Volume che sale da solo | Attivandosi, il telefono obbediva al suo stesso volume | Lo muove solo una richiesta vera di un altro dispositivo. L'account si riallinea quando cambia l'uscita o quando il limite taglia | `spirc.rs`, `engine.rs`, `ConnectPhoneVolume` | Rust sullo Spirc vero (3), `headphonesPluggedIn…` |
| **B-3** Download ogni 16 s per sempre | — | Attesa vera fino a 5 minuti, poi la coda riposa. I rifiuti veri si contano | `DownloadStore`, `DownloadQueue` | `ManualOfflineDownloadQueueTest` (5) |
| **B-4** Musica tolta al PC | — | Niente riparte da solo finché l'account non dice **di nuovo** chi ha la musica. Senza risposta si aspetta | `AccountWord`, `remote.rs`, `sounding.rs` | `aSongThatWaited…LeavesTheMusicToAPc`, Rust (`device_tests`) |
| **B-5** Rifiuti presi per rete | Coda ferma, o mezzo minuto di silenzio | Un rifiuto si salta subito; la chiave negata non si moltiplica per quattro | `load_failure.rs` | Rust |
| **B-6** Volume di «questo telefono» | Abbassava i campioni, e nessuno li rialzava | Muove il cursore vero | `MainViewModel` | `thisPhoneInTheList…` |
| **B-7** Barra vicino alla fine | Brano «in riproduzione» senza suono | La fine vera si annuncia sempre | `player.rs` | Rust, `twoEndsOfOneSong…` |
| **B-8** Ripeti uno con la dissolvenza | 6 secondi persi a ogni giro | Si sente fino in fondo | `state/tracks.rs`, `spirc.rs` | Rust, `aSongOnRepeatPlaysToItsEnd` |
| **B-9** Motore che non parte, primo uso | Nessun messaggio, cerchio senza fine | Si rinuncia con il messaggio; se il motore arriva dopo, il brano toccato parte senza un altro Play | `giveUpWaitingForEngine`, `handOverToEngine` | `aSongChosenWithNoEngine…`, `aSongChosenBeforeTheEngine…`, `aSongPausedBefore…` |
| **B-10** Scritta falsa | «In attesa della rete» a rete presente | Due scritte diverse | `NetworkWait.missing` | `aSongThatDoesNotLoadWithANetwork…` |
| **B-11** Due ascolti per un brano | La riprova era un ascolto nuovo | Lo stesso, se è la riprova dallo stesso punto | `PlaybackOccurrence.goesOnWithNextLoad` | `aSongAskedForAgainIsTheSameListen` |
| **B-12** Volumi in disordine | Fili diversi | Un filo solo, vale l'ultimo | `ConnectPhoneVolume` | `theLastWord…` |
| **B-13** Uscita a volume fisso | Il PC non cambiava niente | Resta il volume del motore | `ConnectPhoneVolume` | `aFixedVolume…` |
| **B-14** Secondo ascolto di pochi secondi | Pausa e ripresa in coda all'ultimo brano | L'ascolto resta aperto fino alla fine vera | `engine.rs` (`History`) | Rust |
| **B-15** Posizione del PC salvata qui | Ogni 10 s, e a ogni evento | Con il PC sullo schermo non si salva | `PlaybackService.showsAnotherDevice` | `thePlaceOfAPcsSong…` |

## Dopo il ricontrollo (22/12)

### Volume, download e motore (C)

| N | Prima | Adesso | Dove | Prova |
|---|---|---|---|---|
| **C-1** Con Soloist il volume saliva da solo | L'app prendeva il volume dentro lo stato di Soloist, riletto a ogni Play, per la richiesta di un altro dispositivo | Il volume del telefono si muove solo per un `volume_changed` arrivato in quel momento. Quando cambia l'uscita il volume vero si dice a Soloist, subito e dopo 1,5 s, come con l'integrato. I 5 s del limite si contano con un orologio che non si sposta con l'ora | `SoloistVolumeBridge`, `AudioOutputs` | `SoloistVolumeBridgeTest` (l'uscita cambia, con il ponte vero), `SoloistPcmTest` (2) |
| **C-2** Download a riposo con l'app dietro | I fallimenti si cancellavano e poi Android rifiutava l'avvio: niente «Riprova» e niente lavoro | Si cancellano solo quando la coda parte davvero. Un avvio rifiutato si rifà quando l'app torna davanti | `DownloadQueue`, `MainActivity.onStart` | `ManualOfflineDownloadQueueTest` (3 nuove, con l'avvio che può fallire) |
| **C-3** Lista tutta non disponibile con Ripeti tutto | Girava senza fine, dieci richieste al secondo, e la pausa non la fermava | I brani rifiutati si segnano anche nella lista di partenza: finita quella ci si ferma e un avviso lo dice. In pausa non si va avanti; il Play dopo passa oltre | `state/tracks.rs`, `spirc.rs`, `LibrespotPlayer.passUnplayable`, `rete_brani_non_disponibili` | Rust `a_repeated_list…`, `a_pause_holds…`; `aListNobodyCanPlay…`, `aListTheDevice…`, `aPauseAmongRefused…` |
| **C-4** A fine brano il telefono toglieva la musica al PC | Il blocco valeva solo per il brano in attesa | Anche l'avanzamento da solo chiede all'account. Se un altro sta suonando la musica resta lì, e il brano dopo aspetta Play | `LibrespotPlayer.advanceOffline` | `theNextSongIsNotPutOver…`, `theNextSongGoesOn…` |
| **C-5** Play qui non bastava, con un PC in pausa | Si cedeva a chi era «attivo» | Si cede solo a chi **sta suonando**. Vale per i due lettori | `remote.rs`, `engine.rs`, `SoloistLink.anotherDevicePlays` | Rust, `aPausedPcDoesNotKeepTheMusic` |
| **C-6** Il brano scelto da Spotify a fine lista | Cerchio senza fine, nessuna riprova | Si richiede come gli altri | `LibrespotPlayer.awaitedOutside` | `aSongOfSpotifysThat…`, `aSongOfSpotifysPaused…` |
| **C-7** Brano tolto dal catalogo | Preso per un errore di rete | Un 404 è un rifiuto: si salta subito, e nei download conta come tale | `spclient.rs`, `load_failure.rs` | Rust |
| **C-8** Comando del PC mentre infili le cuffie | Valeva per intero | Due passi al massimo per 5 s | `SoloistVolume.onOutput` | `SoloistPcmTest` |
| **C-9** Uscita fissa (HDMI) su un telefono normale | — | **Non corretto**, vedi [Che cosa resta](#che-cosa-resta) | — | — |
| **C-10** Conferma contata prima del quadro | — | Righe scambiate | `engine.rs` | — (due righe) |

Tre prove più severe, chieste dal revisore: B-4 oltre la fine del brano (C-4), B-5 con una lista intera (C-3), B-6 passando dal cursore dell'elenco (`DeviceVolumeSliderTest`: dal dito al volume di Android).

Le prove del motore Rust a volte cadevano senza motivo: una lasciava un segno su quella dopo. Corretto (`host_device::held_device`).

### Rete e Soloist (A2)

| N | Prima | Adesso | Dove | Prova |
|---|---|---|---|---|
| **A2-1** Pausa e Play senza rete | Silenzio, anche con il brano in memoria | A Soloist si chiede sempre. Si passa all'attesa solo se dopo 2 s non suona, o se ha lasciato andare il brano | `SoloistPlayer.beginResume` | `pauseAndPlayInTheGap…`, `playPressedTwice…`, `aShortCall…`, `theMusicInMemoryIsTakenUp…`, `playInTheGapWithNothing…` |
| **A2-2** Soloist riprende da solo a fine brano | Musica che suona, schermo fermo sul successivo | L'app toglie l'attesa e lo segue. Se nel frattempo la rete chiede un'altra qualità, un brano che cambia passa all'integrato, come sempre. Le parole di stop si ignorano ancora. Una pausa premuta in quell'attesa arriva anche a Soloist | `SoloistPlayer.goesOnByItself` | `aSoloistThatGoesOn…`, `aSoloistThatGoesBack…`, `aPauseWhileTheNextSong…` |
| **A2-3** Rete presente che non porta niente | Nessuna scritta e nessun limite | È un'attesa come le altre: «Il brano non si carica, riprovo», e lo stesso limite | `PlaybackService.leavingUnanswered` | `aNetworkThatBringsNothingIsSaid…` |
| **A2-4** Soloist dice «niente» invece di «in pausa» | Preso per uno stop vero | Trattato allo stesso modo, a metà brano e alla fine | `SoloistPlayer.ranOut` | `anIdleOfItsOwn…`, `anIdleAtTheEnd…` |
| **A2-5** «Non sono dentro» due volte | La musica in memoria si zittiva | La seconda parola non cambia niente. Pausa e Play arrivano a Soloist, e le sue parole arrivano all'app | `SoloistEngine.onAuth`, `send` | `beingOutSaidTwice…`, `theMusicInMemoryTakes…` |
| **A2-6** Pausa dal PC durante un caricamento | La musica partiva lo stesso | Decide l'account, entro 2 s (vedi sopra). Un Play premuto qui nel frattempo vince | `SoloistPlayer.stopInDoubt`, `PlaybackService.settleStop` | `aPauseFromAPcWhile…`, `aPlayPressedHere…`, `aStopTheAccountIsSlow…`, `aStopAfterTheNetwork…` |
| **A2-7** La rete torna durante la chiamata | Si rinunciava, se Soloist aveva lasciato il brano | Dopo la chiamata si torna ad aspettare, si chiede all'account e il brano riparte dal suo punto | `SoloistPlayer.resumeAfterFocusLoss` | `aNetworkBackDuringTheCall…` |
| **A2-8** Account lento, con l'integrato | Altri 30 s di silenzio | La risposta in ritardo vale: si carica appena arriva | `LibrespotPlayer` (`wordAwaited`) | `anAnswerThatComesLate…` (2) |
| **A2-9** Lista del PC in casuale | Dal successivo si andava nell'ordine della playlist | Gli stessi brani nello stesso ordine, e il casuale resta acceso | `SoloistPlayer.goToAwaitedSong` | `aShuffledListFromAPc…`, `aListFromAPc…` |
| **A2-10** «Finito» a 5 s dalla fine | Si perdevano quei secondi | Nel buco vale solo a 2 s, e meno per i brani cortissimi | `SoloistPlayer.heardOut` | `aSongSecondsFromItsEnd…` |
| **A2-11** Il tempo dell'attesa ripartiva dopo ogni chiamata | — | Una chiamata ferma la musica, non il tempo dell'attesa | `PlaybackService.noteWaiting` | `aCallDoesNotBeginTheWaitAnew` |
| **A2-12** Copia che parte mentre Soloist riprende | Il silenzio si contava dal Play | Si conta da quando la ripresa è finita | `SoloistSilence` | `theTimeASongTakes…` |
| **A2-13** Avanti con la rete lenta | Ripartiva la copia del brano lasciato | Si guarda il brano chiesto. Se la musica va avanti più di 3 s dopo il tocco, Soloist non l'ha preso e non conta più | `SoloistPlayer.stepAwaited` | `aStepSoloistDoesNot…`, `aStepLongForgotten…` |
| **A2-14** Artista perso durante l'attesa | — | È anche nel sottotitolo | `withStatus` nei due lettori | dentro le prove di A2-1 e A2-3 |
| **Fine dell'attesa** | Play senza spiegazione | «La rete non è tornata», o «Il brano non si è caricato», dove prima c'era la scritta dell'attesa | `PlaybackService.waitWords`, due stringhe nuove in otto lingue | `afterAQuarterOfAnHourSoloist…`, `aNetworkThatBringsNothingIsSaid…` |

**`pulse.c` è nel repository** (`soloist/runtime/c/pulse.c`): avevo scritto al coordinatore che i sorgenti di `libsqpulse` non c'erano, ed era sbagliato. Il revisore ha letto lì l'ordine dei comandi: dopo un salto non resta mai muto.

### Le sequenze, rifatte a mano sul codice

Quelle del revisore, più quattro chieste dopo. «Coperta» vuol dire che una prova fa proprio quella sequenza.

| Sequenza | Che cosa succede | Coperta da |
|---|---|---|
| Buco di pochi secondi o di minuti | Continua dalla memoria, poi aspetta, poi riprende dallo stesso punto | `leavingHomeTheMusicInMemory…`, `leavingHomeForAMoment…`, `leavingHomeForMinutes…` |
| **Pausa e Play con musica in memoria** (e AirPods tolte e rimesse: stessa strada) | Soloist torna al punto e suona, senza passare dall'account | `pauseAndPlayInTheGap…` |
| La stessa, con Soloist che dice «non sono dentro» | Uguale | `theMusicInMemoryIsTakenUp…` |
| **Chiamata breve con musica in memoria** | Uguale | `aShortCallInTheGap…` |
| **Play premuto due volte** | La seconda richiesta prende il posto della prima. Se non c'è niente in memoria si resta in attesa | `playPressedTwice…`, `playInTheGapWithNothing…` |
| **Avanti senza rete, brano scaricato** | Parte subito la sua copia | `nextInTheGapPlaysTheCopy` |
| **Avanti senza rete, brano non scaricato** | Se il passo è di Soloist, si aspetta quel brano. Se serviva un comando all'account, quello è rifiutato e il brano lo aspetta l'integrato | `nextInTheGapWaits…`; la seconda metà è letta nel codice, i pezzi sono provati da soli |
| A finisce nel buco, B scaricato | Suona la copia di B da 0 | `aSongThatEndsInTheGapGoesOn…`, `…InSilence…` |
| A finisce nel buco, B no | Aspetta B, e lo fa partire | `aSongThatEndsInTheGapWaits…` |
| La stessa, e Soloist riprende da solo | L'app lo segue | `aSoloistThatGoesOn…`, `…GoesBack…` |
| Wi-Fi morto, brano scaricato | Copia dopo 2,5 s | `onADeadWifi…` |
| Wi-Fi morto, brano non scaricato | Aspetta, con la scritta e lo stesso limite | `aNetworkThatBringsNothingIsSaid…`, `aStopOfItsOwn…`, `anIdleOfItsOwn…` |
| Attesa: pausa, cuffie staccate, un'altra app che prende l'audio per sempre | Non riparte niente | `aPauseWhileSoloistBuffers…`, `aPauseAfterSoloist…` (2), `theHeadsetPulledOut…`, `anotherAppsMusic…` |
| Attesa: più interruzioni di fila, poi la rete | Riprende | `oneInterruptionAfterAnother…` |
| Attesa: la rete torna durante la chiamata | Riprende dopo la chiamata | `aNetworkBackDuringTheCall…` |
| Attesa, e la musica passa al PC | Resta al PC | `aSoloistThatWaited…`, `aSongThatWaited…` |
| Attesa oltre 15 minuti, anche dormendo | Resta Play, con la frase | `afterAQuarterOfAnHour…`, `aPhoneThatSlept…`, `aPhoneWoken…` |
| Ripeti uno, Wi-Fi verso dati e ritorno | Al giro dopo torna Soloist | `aSongOnRepeatGoesBack…` |
| Video: PC verso Soloist, rete persa, fine | Si torna al brano, una modalità sola accesa | `musicSentToSoloistOverAVideo…`, `aVideoThatCannotGoOn…`, `theEndOfAVideo…` |
| Timer e notifica insieme, poi Play | Volume intero | `EngineLevelTest` (la classe da sola: che timer e notifica la usino è letto nel codice) |

### Per le AirPods

Nel codice delle AirPods, ora unito, un comando della persona si riconosce perché passa da `sessionPlayer` (`PlaybackAirPodsProvider.personCommand`). **Confermato, punto per punto: niente di ciò che riparte da solo ci passa.** Il servizio chiama sempre il lettore vero.

| Che cosa riparte da solo | Che cosa chiama |
|---|---|
| Soloist, al ritorno della rete | `SoloistPlayer.resumeStarved()` |
| Soloist, dopo una chiamata | `SoloistPlayer.resumeAfterFocusLoss()`, dal controllo dell'audio |
| Il brano passa da Soloist all'integrato, o alla copia | `swapPlayerOwned`, che carica il lettore nuovo prima di darlo alla sessione |
| L'integrato, quando torna la rete o risponde l'account | `LibrespotPlayer.retryFailedLoad` e `loadAgain`, tutto dentro al lettore |
| Il brano dopo un video che non può andare avanti | `leaveVideoOwned`: `player.play()` o `playWhenReady` sul lettore vero |
| La pausa a fine attesa e quella dei timer | `pauseApplicationPlayer()`, che è già segnata come dell'app |

Nessuna firma usata da `airpods/` è cambiata in questo giro.

## Dopo il controllo finale (22/12)

| N | Prima | Adesso | Dove | Prova |
|---|---|---|---|---|
| **D-1** Dal Wi-Fi morto ai dati | La musica si fermava con il tasto Play, per sempre: l'app credeva a una pausa dal PC | Riparte. Vedi sopra, «Soloist che si ferma da solo» | `PlaybackService.settleStop`, `SoloistPlayer.ranOut` | `aStopRightAfterTheMove…`, `anIdleRightAfterTheMove…`, `aStopAfterALongSilence…` |
| **D-2** Chiamata con musica in memoria, rete che torna, Soloist lascia il brano | Dopo la chiamata, silenzio | Il brano riparte dal suo punto | `SoloistPlayer.tryResume` | `aCallOverMusicInMemory…` |
| **D-3** La rete torna e Soloist è ancora «fuori» | La musica in memoria si zittiva, e dopo 5 s Soloist si riavviava perdendola | Continua per 15–20 s. Soloist di solito rientra prima. Se no, si zittisce e si riavvia come prima | `SoloistEngine.doubtSignOut`, `SoloistLink.refresh` | `theNetworkDoesNotCut…`, `theMusicInMemoryIsHeard…`, `withoutANetworkNoSignOut…` |
| **D-4** Tasti del volume mentre Soloist è «fuori» | A Soloist non lo si diceva mai. Più tardi un PC che **abbassava** faceva **salire** il telefono | Glielo si dice appena rientra. Anche per l'integrato i 5 s del limite non dipendono più dall'ora | `SoloistVolumeBridge.perform`, `ConnectPhoneVolume` | `keysPressedWhileSoloistIsOut…` (l'orologio dell'integrato: una riga, senza prova) |
| **D-5** Play e subito Avanti senza rete | Il brano dopo restava in pausa | Parte, o si aspetta lui. Vale anche per Avanti subito dopo una chiamata | `SoloistPlayer.handleSeek` | `nextRightAfterACall…` (2), `nextRightAfterPlayInTheGap…` (2) |
| **D-6** PC in pausa ma «attivo», con Soloist | Il primo Play qui non faceva niente, e alla fine di un buco il telefono restava fermo | La musica arriva qui. Un PC che suona se la tiene | `SoloistLink.newPlayer`, `LibrespotPlayer.handOverFromSoloist` | `aPausedPc…` (2), `aPlayingPcEndsTheWait` |
| **D-7** | — | **Non corretto**, vedi [Che cosa resta](#che-cosa-resta) | — | — |
| **D-8** Avanti due volte in una lista del PC, rete lenta | Partiva la copia del primo brano saltato | Del secondo | `SoloistPlayer.handleSeek` | `twoStepsInAPcsList…` |
| **D-9** | — | **Non corretto**, vedi [Che cosa resta](#che-cosa-resta) | — | — |

### Sequenze a caso

Il banco del revisore è ora nel progetto, in fondo a `PlaybackServiceReviewTest`. Il servizio è quello vero. Il Soloist è finto ma si comporta come uno vero: suona dalla memoria, la finisce, dice una delle parole possibili, riprende da solo oppure no, entra ed esce dall'account. Rete, chiamate, Play, Pausa, Avanti, account lento, tasti e volume dal PC arrivano in ordine sparso, poi 40 secondi di calma. A ogni passo si controlla che non ci sia mai:

- silenzio, con la musica voluta e una rete che la porta;
- due musiche insieme;
- un brano sullo schermo e un altro nelle orecchie;
- il volume che sale senza che nessuno lo alzi;
- musica dopo una pausa, o tolta a un PC che la sta suonando.

| Sequenze | Codice di prima (`089eb0da`) | Codice di adesso |
|---|---|---|
| Rete, chiamate, comandi, account e volume: 1–1200 | **51 cadute**: 50 silenzi con la musica voluta, 1 volume che sale da solo | **0** |
| Le stesse, altri numeri: 10001–11500 e 20001–22000 (3500) | non provate | **0** |
| Con un PC di mezzo: 1001–1600 (600) | 0 | **0** |

Quelle con il PC passavano già prima: servono a non peggiorare, non provano D-6, che ha le sue prove.

Nel progetto ne restano 28 fisse: 45 secondi in tutto. Sette di quelle cadevano prima (D-1, D-2 e D-4). Per provarne altre: `-Dsequence=<numero>` con `anotherSequence` e `anotherPcSequence`. Se una cade, il messaggio racconta che cosa è successo, passo per passo.

**Ne hanno trovate altre due, tutte e due vere e corrette:**

1. **Avanti subito dopo una chiamata** (sequenza 11313). Finita la chiamata, se Soloist tarda a riprendere e si preme Avanti, il brano nuovo restava in pausa. È lo stesso difetto di D-5, dall'altra parte.
2. **L'eco del volume dopo un cambio di uscita** (sequenze 41, 211 e 918, solo a volte). Volume mosso e cuffie infilate nello stesso istante: la conferma del volume di prima sembrava una richiesta, e poteva alzare le cuffie di due passi. Prova: `what was told for the output before…` in `SoloistPcmTest`.

**Che cosa il banco non vede:** un Avanti che Soloist non prende (D-7) e i guasti dell'integrato, che qui obbedisce sempre. Mentre un Avanti chiesto all'account resta appeso su una rete morta, il brano di prima continua a sentirsi: è così anche prima di questo ramo, e il banco non lo conta.

## Quindici minuti di attesa (22/12)

Alessio ha scelto 15 minuti al posto di un'ora. Il numero sta in un punto solo e vale per tutti e due i lettori, anche quando si vorrebbe lasciare Soloist ma l'account non risponde. L'ora delle pause delle AirPods e i dieci minuti dell'orologio sono altre cose, e restano.

| Altro tempo | Regge? | Prova |
|---|---|---|
| **Il telefono dorme.** Resta sveglio 10 minuti, l'attesa ne dura 15 | Soloist sì. **L'integrato no**, vedi sotto | `aPhoneThatSlept…` (2), `aPhoneWokenByTheNetwork…` (2), `aPhoneWokenByTheSession…`, `aSongThatComesAfterTheEnd…` |
| **Chiamata o sveglia in mezzo** (A2-11) | Sì. Se finisce dopo i 15 minuti non riparte niente, anche se la rete è tornata durante la chiamata | `aCallDoesNotBeginTheWaitAnew`, `aCallThatOutlastsTheWait…` (2), `norWithTheNetworkBack…` |
| **Riprove dell'integrato** (30 s, poi fino a 5 minuti) | Sì. L'ultima viene prima del limite, e una risposta dell'account arrivata dopo non carica niente | `noTryComesAfterTheEnd…`, `anAnswerThatComesAfterTheEnd…` |
| **Rete presente che non porta niente** | Sì, stesso limite | `aNetworkThatBringsNothingIsSaidAndHasItsEnd` |

**Che cosa non reggeva.** Con l'integrato, il timer della fine sta fermo mentre il telefono dorme. Il difetto c'era già con un'ora; con un'attesa di 15 minuti e il sonno possibile dopo 10 diventava normale. Tre effetti, tutti corretti:

1. Accendendo lo schermo si leggeva ancora «In attesa della rete», anche per minuti. Ora, a telefono sveglio, si guarda l'ora ogni secondo.
2. Se a svegliarlo era il ritorno della sessione, la musica non ripartiva ma la frase finale non compariva.
3. Se il brano chiesto prima arrivava dopo il limite, **partiva da solo**, anche ore dopo. Ora si ferma.

Il blocco che tiene sveglio il telefono resta di 10 minuti: fra 10 e 15 può svegliarlo il ritorno della rete, ma se succede e quanto ci mette lo dice solo il telefono (punto 16).

**Il conto riparte a ogni comando della persona** (scelta di Alessio, 22/12): Play, Avanti, Indietro, un brano scelto, dall'app, dalle cuffie, dalla notifica, dall'orologio o dall'auto. Chi tocca il telefono al quattordicesimo minuto ha di nuovo 15 minuti, e il telefono resta sveglio per altri 10. **Non riparte** per i nostri tentativi, per una chiamata o per la rete che va e viene.

Tutti quei comandi passano dalla sessione, dove quello che riparte da solo non passa mai: il conto si rinnova lì (`PlaybackService.waitAnew`). Ci passano anche spostarsi nel brano, la coda, Casuale e Ripeti, quindi contano anche loro. Il cenno con la testa delle AirPods va dritto al lettore, e lo dice a parte. Prove: `nextBegins…`, `previousBegins…`, `aSongChosenBegins…`, `playBegins…`, `nextBeginsTheWaitOfSoloist…`, `aNetworkThatComesAndGoes…`, e per la chiamata `aCallDoesNotBeginTheWaitAnew`.

**Per le AirPods:** `PlaybackAirPodsProvider` ha un parametro in più in coda, `onGesture`, che di serie non fa niente. La loro logica non cambia.

**Una conseguenza da sapere:**

- **Se il limite scade durante una chiamata e intanto la rete è tornata**, la frase è «Il brano non si è caricato».

## Dopo la terza revisione del lettore (22/12)

Da [REV-LETTORE-3](../revisioni/APP-21-12/REV-LETTORE-3.md), tre punti per la riproduzione.

### L-1 · Pausa mentre l'integrato non ha il brano

**Prima:** senza rete, col brano dopo non caricato, il tasto restava su Pausa per sempre. Ogni tocco era un'altra Pausa, e la musica non ripartiva più da lì nemmeno con la rete. **Adesso** il tasto passa a Play subito, la scritta dell'attesa sparisce, e il tocco dopo richiede il brano.

**Perché.** L'app aspettava che il motore confermasse la pausa. Il motore la conferma solo per la musica che ha: di un brano che sta caricando, che non ha potuto caricare o che è finito non dice niente (`player.rs`, `handle_pause`). Ora, in quegli stati, è il lettore a dirlo (`LibrespotPlayer.setPlaybackIntent`). Se invece il motore suona ancora il brano di prima, si aspetta lui, come sempre.

| Quando il motore tace | Prima | Prova |
|---|---|---|
| Brano non caricato | Tasto bloccato | `aPauseWhileTheSongCannotLoad…` |
| Brano che sta ancora provando, e poi non si carica o è rifiutato | Tasto bloccato, e «In attesa della rete» anche in pausa | `aPauseWhileTheSongIsLoading…`, `aSongThatFailsAfterThePause…`, `aSongRefusedAfterThePause…` |
| Pausa nell'attimo fra due brani | Tasto bloccato | `aPauseBetweenTwoSongs…` |
| Brano scelto da Spotify a fine lista | Tasto bloccato | `aPauseWhileSpotifysSongIsAwaited…` |
| Lista nuova in arrivo | Tasto bloccato se poi non si caricava | `aPauseWhileTheQueueIsOnItsWay…` |
| Brano avviato da un PC, Pausa mentre se ne legge la lista | Arrivata la lista, il tasto tornava su Pausa a musica ferma | `aPauseWhileTheListOfAPcsSongIsRead…` |
| **Cuffie tolte**, o un'altra app che prende l'audio | Tasto bloccato: passano da un'altra strada, che il revisore non aveva guardato | `headphonesTakenOff…`, `anotherAppsMusic…` |
| Chiamata durante il caricamento | Il tasto restava su Pausa durante la chiamata | `aCallWhileTheSongIsLoading…` |
| Ultimo brano dell'account ripreso qui senza rete | Tasto bloccato, e il tempo che andava avanti | `aPauseWhileTheAccountsSongIsTakenHere…` |
| Motore vuoto | Andava già bene | `aPauseAfterAPlayOnAnEmptyEngine…` |
| **Orologio** | Stesso lettore, stesso difetto, stessa correzione | `aPauseWhileTheNextSongDoesNotLoad…` in `WatchPlaybackServiceTest` |

**Strada delle AirPods.** Una loro pausa passa solo a musica pronta, e lì il motore risponde: non è cambiata. Cambia una cosa che vedono: durante una pausa o una chiamata a brano non caricato, il lettore ora si dice «in pausa» invece di «non si sa», come già con Soloist.

Resta **L-4**, del ramo dei widget: a brano in pausa e non caricato il widget grande dice «Caricamento».

### L-2 · Le 132 prove cadute insieme

Una prova finiva mentre il servizio aveva in mano il blocco dell'account, che è di tutto il processo. Ora `release()` aspetta che sia libero. Se resta chiuso cade la prova colpevole, non le altre: l'ho verificato con una prova che lo tiene apposta.

### Il blocco dell'account durante le letture di rete

**Prima:** per mostrare la lista di un brano avviato da un PC il servizio leggeva da Spotify tenendo chiuso `accountLifecycle`. Con un Wi-Fi che non porta niente erano fino a 30 secondi per lettura, anche tre di fila: intanto aspettavano Soloist, un file, un video e l'uscita dall'account. **Adesso** il blocco si prende per cominciare e per applicare, mai mentre si legge. Prima di applicare si ricontrolla che account, lettore e brano siano gli stessi, e che non sia cominciata una lettura più nuova.

Vale per i tre punti che leggevano così: lista di un brano avviato da un PC, lista della musica passata a questo telefono, nomi di quello che suona altrove. Due effetti in più: una lista lenta non fa più aspettare quella del brano dopo, e quella letta per un account da cui si è usciti non compare più.

Prove: `aListThatDoesNotCome…`, `aSlowListDoesNotCover…`, `aListReadForAnAccountThatIsGone…`, `aListOfMusicHandedOver…`, `aNameThatDoesNotCome…`, `theListOfAPcsSong…`.

**Resta:** il primo collegamento dopo l'accesso chiede ancora il permesso a Spotify col blocco chiuso (`connectEngineOwned`). Succede solo senza credenziali salvate, e lì non c'è ancora niente da far aspettare.

### Le sequenze a caso, più severe

Il motore finto dell'integrato ora si comporta come quello vero: ridice «carico» a ogni tentativo, poi «non disponibile», e tace quando tace il vero. Ci sono sequenze nuove tutte sull'integrato, con brani di 15 secondi: rete, chiamate, Avanti, cuffie tolte e soprattutto Pausa e Play **dal tasto**, toccato solo quando non dice quello che si vuole. Anche il Soloist finto è più vero: riavviato, non ha più il brano e rientra da solo.

Controlli in più: una pausa si vede sul tasto entro tre secondi e senza la scritta dell'attesa; il tasto non dice «suona» se non suona niente, né il contrario.

| Sequenze | Codice consegnato (`7c5a0a45`) | Codice di adesso |
|---|---|---|
| Con Soloist: 1–1200 | **573 cadute**: 487 silenzi, 15 volte il tasto bloccato, 71 interrotte perché a Soloist arrivava un brano di un'altra lista | **0** |
| Le stesse, 40001–41500 | non provate | **0** |
| Le stesse, 30001–31500, sul codice di un commit prima | non provate | **2** su 1500, spiegate qui sotto |
| Con un PC di mezzo: 1–600 | 0 | **0** |
| Solo integrato: 1–1000, e fino a 3000 sul codice di adesso | **229 cadute** su 1000: 199 volte il tasto bloccato, 30 silenzi | **0** su 3000 |

I numeri del codice consegnato sono così alti perché il banco è più severo di quello di ieri: allora il Soloist riavviato teneva il suo brano e l'integrato obbediva sempre.

**Hanno trovato altri due difetti, veri e corretti**, tutti e due con Soloist:

1. **Soloist si riavvia mentre la musica è ferma.** Succede se cade, o se su un Wi-Fi ormai lontano dice «non sono dentro». Il Soloist nuovo è vuoto, e l'app lo prendeva per una lista tolta da un PC: **dopo una chiamata la musica non tornava, e un Play premuto prima che fosse rientrato si perdeva**. Ora la musica voluta resta voluta: si chiede all'account, e se nessuno ce l'ha riparte dal suo punto (`SoloistPlayer.startedOver`). Prove: `theMusicComesBackAfterACall…`, `aPlayOnASoloistThatStartedOver…`, `norWithACallRightAfterIt`, e al contrario `norDoesItTakeItFromAPc`, `norAfterAPauseDuringTheCall`.
2. **Rete mancata per meno di un secondo**, fra due sguardi del servizio: se subito dopo Soloist si dichiarava in pausa, l'app ci credeva. Ora conta anche quel buco (`networkBlinked`). Prova: `aNetworkAwayForAMoment…`.

**Che cosa può ancora cadere, raro e lasciato com'è:**

- **Una parola di pausa che non si distingue** (sequenza 30935). Stessa rete, silenzio di meno di 5 secondi, account che risponde subito, e Soloist che si dice in pausa: per l'app è un PC. È il limite già scritto in [Che cosa resta](#che-cosa-resta).
- **Volume che risale di due passi** (30577, 30899, 50513: mai due volte, 0 su 15 ripetendole). È il banco: il suo orologio corre cento volte più del vero, ma l'eco del volume la ascolta un thread vero, e a macchina carica arriva dopo gli 1,5 s in cui l'app la riconosce. Sul telefono ci vorrebbe un Soloist in ritardo di altrettanto. Ora il banco le lascia il tempo.

Nel progetto restano 40 sequenze fisse, circa un minuto.

## Dopo la quarta revisione (22/12)

La revisione ha trovato L-1 chiuso solo in parte, e la causa: nelle sequenze a caso nessun PC avviava un brano sull'integrato, e l'ultimo brano dell'account non c'era mai. Corretti E-1…E-10. Aggiungendo quei due casi al banco sono usciti altri difetti, uno grave: **l'app si chiudeva**.

### I dieci punti

| N. | Prima | Adesso | Dove | Prova |
|---|---|---|---|---|
| **E-1** | Un PC avvia qui un brano, la lista arriva mentre carica: l'app diceva «suona», il tempo correva, i 15 minuti non finivano, e una Pausa bloccava il tasto | Decide l'ultima parola del motore: finché non dice che suona, lo stato è «carica» | `LibrespotPlayer.adopt` | `aPauseOfAPcsSongThatIsLoading…`, `aPcsSongThatDoesNotLoad…`; **orologio**: `aSongSentHereThatIsStillLoading…` |
| **E-2** | Ultimo brano dell'account ripreso qui: cuffie tolte, altra app o chiamata bloccavano il tasto, e ogni tocco non faceva niente | È musica di questo telefono, col suo tasto (vedi sotto) | `LibrespotPlayer` | 10 prove, `…TheAccountsSong…` |
| **E-3** | Play su quel brano e subito Pausa: il Play poteva arrivare dopo la Pausa | Parte solo se è ancora voluto | `resuming` | `aPauseIsNotUndoneByThePlayBeforeIt` |
| **E-4** | Musica passata qui in pausa e fatta partire prima della lista: suonava col tasto su Play. Ripresa dal PC: il contrario | Come E-1. Anche un Play a cui il motore non ha ancora risposto resta | `adopt` | `musicHandedOver…` (3) |
| **E-5** | Mentre si leggevano i nomi dei brani di un PC, le notizie dopo aspettavano fino a 30 secondi: il PC smetteva e lo schermo diceva che suonava | Ogni notizia va per conto suo. Vale per la coda e anche per il titolo del brano. Una vecchia non copre una nuova | `PlaybackService.followElsewhere` | `aPcThatStopsWhileNamesAreRead…` |
| **E-6** | Soloist ripartito durante una chiamata: finita la chiamata suonava il brano che un PC aveva avviato e messo in pausa | Resta fermo | `SoloistPlayer` | `norWhatAPcPlaysAndPauses…` |
| **E-7** | Una rete mancata prima che arrivasse Soloist faceva disfare, più tardi, una pausa dal PC | Il segno si azzera quando Soloist passa davanti | `watchSoloist` | `aNetworkAwayBeforeSoloistCame…` |
| **E-8** | Stesso brano da due liste: la vecchia, più lenta, copriva la nuova | No. Se la nuova non si riesce a leggere, vale la vecchia | `adoptions`, `adopted` | `theOlderOfTwoLists…` (2) |
| **E-9** | Pausa nei due secondi in cui, a fine brano, si chiede all'account: Play non faceva niente | Il brano riparte da capo | `handleSetPlayWhenReady` | `aPauseAtTheEndOfASong…` |
| **E-10** | Pausa prima che arrivi la lista: il brano tornava al punto lasciato dal PC, o a zero | Vale il posto detto dal motore. Spostandosi nel brano si sposta la musica, non solo la barra | `enginePlace` | `theAccountsSongPausedHere…`, `aPcsSongPausedBefore…`, `…CanBeMovedIn` |

Per E-2, E-5 ed E-8 il rimedio è più largo di quello del revisore; per gli altri è il suo, o quasi. E-10 il revisore non lo aveva provato.

**Che cosa cambia con E-2.** Quel brano veniva trattato come musica di un altro dispositivo, e perdeva tutto quello che ha un brano di qui. Oltre al tasto:

- **senza rete** ora si legge «In attesa della rete», si richiede da solo quando torna, e dopo 15 minuti smette. Il motore, se non riesce a leggere la lista di quel brano, non dice niente: dopo 15 secondi senza una parola conta come non caricato;
- **dopo una chiamata** torna lui. Prima poteva partire la coda di questo telefono, che è un'altra musica;
- **avviato da un PC mentre suona un file**, prima suonavano tutti e due;
- **chiesto dal Play delle cuffie che sveglia l'app**, prima poteva essere fermato dopo poco;
- se **un PC se lo prende** mentre arriva, qui non lo si aspetta più.

E un brano fuori coda che non carica non fa più partire il brano dopo della coda di questo telefono.

### Trovati dalle sequenze

| Che cosa succedeva | Adesso | Prova |
|---|---|---|
| **L'app si chiudeva.** Si aspetta un brano avviato da un PC, con la scritta sullo schermo, e la sua lista arriva più lunga della coda di prima. **C'è anche nel codice già unito** (`9688548c`) | La coda nuova vale da subito | `aLongerListThatComesDuringTheWait…` |
| Un PC avvia di nuovo lo stesso brano della stessa lista, dopo che qui si era scelto altro: suonava, e lo schermo restava sul brano di prima. **Anche sull'orologio** | Si vede di nuovo | `aSongAPcStartsHereAgain…` (2), `aSongSentHereAgain…` |
| Ultimo brano dell'account, presente anche nella coda di qui: mentre caricava tornava sullo schermo il brano vecchio, e il posto si perdeva | Resta lui, dal suo punto | `theAccountsSongThatIsInThisQueueToo…` |
| Musica passata qui in pausa, con la lista arrivata subito dopo un Play che il motore non poteva prendere: silenzio per sempre | Si richiede | `aPlayOfTheAccountsSongIsNotLost…` |
| Avanti prima che la lista del PC sia letta: lo schermo mostrava un altro brano fino al successivo | Dopo 8 secondi vale quello che suona | `nextInAListNotReadYet…` |
| Avanti o Indietro col brano davanti non caricato e la sessione appena persa: il motore lo lascia cadere, e poi nemmeno Pausa e Play facevano ripartire | Si richiede da solo. In pausa aspetta Play | `aStepTheEngineDoesNotTake…` |

### Le prove che non vedevano il difetto

Delle nove segnalate:

- **Account e liste:** ora cadono togliendo la difesa. Nome di ciò che suona altrove (`aNameReadForAnAccountThatIsGone…`), lettore cambiato e brano cambiato durante la lista (`aListOfMusicHandedOverIsNot…`, 2).
- **`startedOver` che non torna falso:** `aListTakenAwayLongAfterASoloistStartedOver…`.
- **`pausedSince`:** `aPauseBeforeAPcStartsASong…`.
- **Le altre quattro** sono difese doppie, dove tolta una copre l'altra. Le ho lasciate.

Le ho verificate rimettendo il difetto, una alla volta.

**`theReplacementPlayOfATransferIsAnOrdinarySelection`.** Trovato perché cadeva: la prova prima, finendo, ferma Soloist da un altro filo, e il motore di Soloist è uno solo per processo. A macchina carica il fermo arrivava tardi e cancellava il telefono che questa prova aveva appena annunciato. L'ho rifatto apposta con un fermo in ritardo di 0,3 s, e cade ogni volta. Adesso ogni prova aspetta che il suo fermo sia finito. Era un difetto della prova, non dell'app.

**Un errore che avrebbe chiuso l'app** nelle prove veniva solo scritto, e la prova andava avanti. Ora le prove del servizio cadono.

### Le sequenze, con un PC di mezzo

Il PC avvia i suoi brani sull'integrato, gli passa la musica, suonando o in pausa, se la prende e la lascia: da lì l'ultimo brano dell'account, che un Play porta qui. Le liste arrivano prima della musica, dopo, o mai. Il motore ridice «carico» a ogni tentativo o lo dice una volta sola, e tace quando tace il vero. In mezzo: Pausa, Play, Avanti, chiamate, cuffie, rete e account che non risponde.

Si controlla che il tasto dica quello che si sente o si aspetta, che un tocco faccia qualcosa entro un secondo, che il tempo non corra senza musica, che il brano sullo schermo sia quello nelle orecchie, che un PC che ha smesso non resti sullo schermo, e che l'app non si chiuda.

| Sequenze | Esito |
|---|---|
| 1–300, codice di prima di questo giro | **82 cadute** |
| 1–1200, durante le correzioni | 2, corrette |
| 2001–4400, durante le correzioni | 10: 5 erano errori del banco, 5 veri (3 volte l'app che si chiudeva, 2 il passo lasciato cadere), corretti |
| Le sequenze di prima, numeri nuovi, durante le correzioni: 800 solo integrato, 400 con Soloist, 300 con Soloist e un PC | **0** |
| **10001–12400, codice finale** | **0 su 2400** |
| Le sequenze di prima, numeri nuovi, codice finale: 600 solo integrato, 300 con Soloist, 200 con Soloist e un PC | **0** |

Nel progetto ne restano 14 fisse, altri 40 secondi circa.

### Dopo l'unione: la sequenza 60009 (23/12)

L'ha trovata l'autore della coerenza, con numeri nuovi: un PC avvia qui un brano che non si carica, e dopo una Pausa **Play non fa niente**. Cadeva per due strade, secondo chi arrivava prima. Le 3.000 sequenze rifatte dopo hanno trovato il terzo punto.

| Che cosa succedeva | Adesso | Prova |
|---|---|---|
| Il motore rinuncia al brano, si preme Avanti, poi arriva la sua lista. L'Avanti faceva dimenticare la rinuncia, e Play era un semplice «suona», che lì il motore lascia cadere | Il lettore ricorda su quale brano il motore si è fermato, e Play lo richiede (`gaveUpOn`) | `aSongGivenUpOnIsAskedForByPlay…`, `pcAndLibrespot60009` |
| La lista arriva mentre il motore sta ancora provando. In pausa il brano contava come pronto, e il tasto restava su Play | Resta «carica» finché il motore non dice altro | `aPcsSongPausedWhileItLoads…` |
| **Cuffie tolte mentre si aspetta quel brano:** non le sentiva nessuno, e al ritorno della rete la musica sarebbe partita dall'altoparlante (61026) | È una pausa. L'audio si prende quando si comincia ad aspettare, non solo quando suona | `headphonesTakenOffWhileAPcsSong…` |

Le tre correzioni sono in `LibrespotPlayer`, quindi valgono anche sull'orologio. Tutte e tre le prove le ho viste cadere prima.

| Sequenze con un PC, numeri mai usati | Esito |
|---|---|
| 60.001–63.000, sul codice con le prime due correzioni | 1 caduta: la 61026, cioè la terza riga qui sopra |
| 63.001–66.000, con tutte e tre | 3.000, 0 cadute |
| 110.001–113.000, sul codice unito alla coerenza | 3.000, 0 cadute. Più 700 con Soloist di mezzo (400 e 300), 0 cadute |

### La coda con Soloist (23/12)

**C-1, dal revisore della coerenza:** con una playlist in pausa, appena toccata o con Soloist che si ricollega, un brano aggiunto compariva due volte e, finito, **ricominciava per sempre**. Soloist lo riceveva, ma il controllo della coda continuava a crederlo da mandare, perché Soloist gli dà un nome suo. Ora il controllo ricorda che cosa ha già dato. Sei prove su sette cadevano prima.

Poi ho messo la coda nelle sequenze a caso: aggiunte, rimozioni, «Annulla», spostamenti, Avanti, brani che finiscono, Casuale, pause, canale che cade, riavvii, liste nuove dall'app e da un PC. Alla fine si ascolta tutto fino in fondo. Si controlla che ogni brano aggiunto si senta **una volta, al suo posto**, che poi la lista vada avanti, che schermo e suono dicano lo stesso brano e che non ci siano doppioni.

Con il solo C-1 corretto ne cadevano 49 su 600. Qui i difetti trovati e corretti, ognuno con la sua prova:

| Che cosa succedeva | Adesso | Prova |
|---|---|---|
| Aggiungi un brano e metti subito in pausa: non arrivava mai a Soloist | Una pausa non annulla più quello che è stato chiesto alla lista | `aSongAddedJustBeforeAPauseIsHeard` |
| **Soloist si riavvia:** i brani in coda sparivano, presi per già sentiti | Il nuovo Soloist li riceve | `songsAddedAreStillThereWhenSoloistStartsOver…`, `aSongAddedAsSoloistEnds…` |
| Il brano finisce prima che Soloist riceva quelli aggiunti: persi | Restano, e vengono dopo quello che è partito | `songsAddedAreHeardWhenTheFirstSongEnds…` |
| Aggiunti uno alla volta mentre si ricollega: ordine scambiato, o uno perso | Vanno tutti insieme, nel loro ordine | `songsAddedOneByOneAroundAReconnection…` |
| Tolto subito dopo averlo aggiunto: si sentiva lo stesso | Il controllo aspetta che compaia, e lo toglie | `aSongTakenOutJustAfterItWasAdded…` |
| Avanti su un brano in coda mentre si ricollega, su una lista di un PC, o su una lista non ancora partita: si sentiva due volte | Una | `aSongQueuedOnAPcsList…`, `aSongQueuedAndSteppedOver…` |
| Lista di un PC: oltre dieci brani non si vedevano | Si vedono tutti | `everySongAddedToAPcsListIsShown`, `everySongAddedIsShownWhenAPcTakesOver` |
| Lista di un PC: l'ordine nuovo del Casuale non arrivava, se si metteva in pausa subito dopo | Arriva | `theNewOrderOfAPcsList…` |
| Lista di un PC in casuale, presa dal telefono: i brani già sentiti c'erano due volte | Una | `aPcsShuffledListTakenOver…` |
| Un PC cambia lista un attimo dopo uno spostamento fatto qui: il nostro ordine copriva il suo | Vale il suo | `theOrderOfAPcsListIsNotUndone` |
| Un brano messo davanti a quello appena iniziato, o spostato subito dopo Casuale: finiva in fondo | Viene dopo, o resta fra quelli in coda | `aSongMovedInFrontOf…`, `aSongMovedJustAfterAShuffle…` |
| Un brano tolto qui un attimo prima che un PC prendesse il posto: tornava, se poi si premeva Avanti con il canale caduto | Non torna | `aSongTakenOutJustBeforeAPc…` |
| Casuale subito dopo Avanti: i brani prima di quello scelto contavano come sentiti, e la lista poteva finire lì | Quello scelto resta il prossimo, gli altri ci sono tutti | `aShuffleJustAfterANextLosesNoSong` |

**Dove:** `SoloistPlayer`, `SoloistQueue`, `SoloistQueuePlan`. Il punto comune è un elenco solo dei brani dati a Soloist (`handed`), che resta quando un controllo della coda ne sostituisce un altro. Prima lo sapeva solo il controllo che li aveva mandati.

**«Aggiunto, tolto, rimesso» (C-3)** era già corretto nella coerenza con un suo conto (`unseen`). Unendo, i due conti erano lo stesso: ne resta uno. `aSongAddedTakenOutAndPutBackInAHurryIsStillHeard` passa anche senza ritardi (`0L`). Un brano tolto e rimesso dopo un riavvio di Soloist si perdeva ancora: corretto (`aSongTakenOutAndPutBackAfter…`).

| Sequenze sulla coda di Soloist, numeri mai usati | Esito |
|---|---|
| 60.001–66.000, sul codice unito alla coerenza | 6.000, 1 caduta: viene dal primo dei limiti qui sotto, e la prova ora ne tiene conto |
| 80.001–84.000 e 90.001–95.000, con «Annulla» | 9.000, 4 cadute: tre controlli miei troppo severi e un difetto vero, corretto (tolto e rimesso dopo un riavvio di Soloist: non si sentiva) |
| 100.001–106.000, con «Annulla» | 6.000, 1 caduta: un difetto vero, corretto (`aSongTakenOutJustBeforeAPc…`) |
| **120.001–125.000, con «Annulla», sul codice finale** | **5.000, 0 cadute** |

Nel progetto ne restano 83 fisse: 40 con «Annulla», e 43 che cadevano prima. Dal controllo sono 110, con un Soloist più cattivo ([sotto](#il-controllo-della-coda-2312)).

**Limiti, tutti rari:**

- Un brano tolto nell'ultimo secondo: uno *aggiunto* si salta in silenzio (D-5), uno *della playlist* può partire lo stesso, perché Spotify riceve la rimozione in ritardo.
- Un brano *della playlist* (non aggiunto) tolto mentre la playlist sta partendo ritorna, sullo schermo e nel suono. E se lo rimetti con «Annulla», un Casuale può riportare anche l'originale: due volte. È la playlist di Spotify, che rifà il suo ordine.
- Un brano aggiunto alla lista di un PC non si vede in una lista scelta dopo dal telefono, finché quella non parte. C'è, e si sente.
- Un brano aggiunto un secondo prima che un PC cambi lista può non entrare.

**Che cosa il banco sa e non segnala**, perché l'app non può saperlo:

- **Un PC avvia un brano qui e la rete manca prima che si senta:** il motore non dice se dovrà suonare. Finché non arriva la lista il tasto dice Play, e poi Pausa.
- **Musica passata qui in pausa, con la rete che cade in quell'attimo:** se la lista è già arrivata l'app la crede voluta, la aspetta e **al ritorno della rete la fa partire**. C'era già. Per saperlo serve [una parola in più dal motore](#la-parola-che-manca-dal-motore).
- **Una lista che non si riesce a leggere:** la musica suona e il tasto è giusto, ma sullo schermo resta il brano di prima, fino al successivo.

### Il controllo della coda (23/12)

Un revisore ha rifatto 2.000 sequenze con numeri suoi: C-1 è chiuso, nessuna caduta. Poi, con un Soloist finto più cattivo, ha trovato un difetto nuovo (D-1) e cinque che c'erano già. Un commit per punto, ogni prova vista cadere prima.

| Voce | Prima | Adesso | Dove | Prova |
|---|---|---|---|---|
| **D-1** Un'altra app zittita | Passavi qui dal PC musica **in pausa** e il podcast che suonava in un'altra app si fermava | L'audio si chiede solo se il tasto dice Pausa, e mai mentre suona un'altra app | `LibrespotPlayer.adopt`, `AudioFocusController.anotherAppSounds` | `musicAPcSendsHerePaused…`, `aPcsSongGivenUpOnWithTheButtonOnPlay…` |
| **D-2** Oltre la decima riga | Lo spostamento tornava indietro senza dire niente: Soloist racconta dieci righe per volta | L'app gli chiede anche le altre. Vale in una playlist e in una lista dell'app | `SoloistPlayer`, `SoloistQueuePlan.poll` | `aSongPastTheTenthRow…`, `aSongOfAPlaylistPastTheTenthRow…` |
| **D-3** Il brano aggiunto spariva dallo schermo, ma si sentiva | Dopo 5 s non visto contava come perso: senza rete, con Spotify lento, o con più di 80 brani in coda | Resta finché Spotify mostra la fotografia di prima, ne mostra 80 piene, o Soloist dice che c'è | `SoloistQueuePlan.stands` | `aSongAddedWithNoNetwork…`, `songsAddedWithAVerySlowConnect…`, `aHundredAndTwentySongs…` |
| **D-4** Soloist si chiude sotto la lista di un PC | Play aspettava 30 s, o faceva partire la vecchia lista del telefono | Play riprende **quella del PC**, dallo stesso brano e dallo stesso punto | `SoloistPlayer.holdTheirs` | `aPcsListGoesOnAfterSoloistHasStartedOver` |
| **D-5** Brano aggiunto e tolto nell'ultimo secondo | Un secondo di silenzio, poi si passava all'integrato | Un Avanti in silenzio, e si resta su Soloist | `SoloistPlayer.stepsOver` | `aSongTakenOutAsItsTurnComes…` |
| **D-6** I codici dei brani aggiunti | Non si sapeva se Soloist li riusa o li riscrive. Se lo fa: brani dati più volte, o spostati al primo posto | Il registro dice **di che tipo** sono, mai quali. E in tutti e due i casi ogni brano si sente una volta | `SoloistQueueTrace`, `SoloistQueuePlan` | `theLogTellsWhoNamed…`, `aSongMovedInFrontOfOneWithAnOldName…`, `songsWhoseNamesAreNotKept…`, `aSongWithTheNameOfOneTakenOut…`, `aSongPutBackWithTheNameItHad…` |

**La riga del registro**, quando c'è un brano aggiunto:

```
queue read connect=11 ws=11 last=context owned=0 added=4 names=qN:4 ws_names=qN:4 old_names=0
```

`added` è quanti sono, `names` il tipo di codice che ne dà Spotify, `ws_names` quello che ne dice Soloist: `qN` (suo, tipo q4), `ours` (nostro), `numeric`, `empty` (vuoto), `other`. `old_names` conta i codici già usati da un brano sentito: più di zero vuol dire che li riusa.

**Trovati dal banco nuovo**, sei difetti rari (`58786a03`, `3898929a`, `2195acb9`, `3737c0ba`). Il terzo e il quinto venivano dalla mia prima versione di D-4; gli altri c'erano già, provato sul codice consegnato prima:

| Che cosa succedeva | Adesso | Prova |
|---|---|---|
| Pausa, Play e **subito Avanti**: della lista restava solo il brano scelto | Resta la lista intera | `theNextSongOfAPcsListAsked…` |
| La lista rimandata con Play dopo una caduta del canale: i brani in coda c'erano due volte | Una | `aPcsListPlayedAgain…` |
| Soloist si chiude dopo uno spostamento: sullo schermo restava l'ordine vecchio fino al cambio dopo, e chi toglieva un brano ne toglieva un altro | Lo schermo cambia subito | `aPcsListHeldAsSoloistStartsOver…` |
| Togli il Casuale e trascini un brano in quei due secondi, con Spotify lento: l'ordine nuovo non arrivava sullo schermo fino al brano dopo | Arriva | `theOrderAfterAShuffleIsShown…` |
| Un brano in coda alla lista di un PC comincia, e Soloist si chiude in quell'attimo: al Play dopo si sentiva due volte | Una | `aSongOfAPcsListThatBegins…` |
| Soloist muto, e intanto suona un PC: sul telefono, in pausa, restava «Il brano non si carica, riprovo» sopra il brano del PC | La scritta sparisce | `pcSequence219009` |

**Il banco.** Il Soloist finto ora sa essere cattivo come quello del revisore: Spotify e le scritture in ritardo, parole dette due volte o tardi, codici riusati o riscritti. Dopo uno spostamento l'ordine giusto lo decide la prova, non più lo schermo. Una sequenza che finisce sull'integrato non dice niente di quello che sarebbe venuto dopo: si conta a parte, col motivo, e un gruppo fisso cade se sono troppe.

| Sequenze, numeri mai usati | Cadute | Finite sull'integrato |
|---|---|---|
| 210.001–212.000, Soloist cattivo, prima di queste correzioni | 4 su 2.000: la prima e la terza riga qui sopra | 366 |
| 212.001–213.000, Soloist normale, lo stesso codice | 0 su 1.000 | 149 |
| 213.001–214.400, Soloist cattivo, con le prime tre righe corrette | 1 su 1.400: la 214385, cioè la quarta riga | 287 |
| 214.401–215.400, Soloist normale, lo stesso codice | 0 su 1.000 | 123 |
| 216.001–218.000, Soloist cattivo, con le prime quattro | 2 su 2.000, tutte e due la quinta riga | 341 |
| 218.001–219.000, Soloist normale, lo stesso codice | 0 su 1.000 | 149 |
| **219.301–221.300, Soloist cattivo, sul codice finale** | **0 su 2.000** | 347 |
| **221.301–222.300, Soloist normale, sul codice finale** | **0 su 1.000** | 166 |

**Perché finiscono sull'integrato.** Quasi due terzi sono Soloist che si chiude mentre suona una lista dell'app: è voluto. Gli altri sono quasi tutti brani che finiscono entro un paio di secondi da un cambio della coda, prima che Spotify l'abbia ricevuto (`a song of the former queue`). Nella vita capita poco: le sequenze fanno finire i brani apposta in quel momento.

**E quelle del servizio** (rete, chiamate, PC e Soloist insieme), perché la base ha cambiato quando si dice «In attesa della rete»:

| Sequenze del servizio, numeri mai usati | Cadute |
|---|---|
| 215.401–215.800, tre gruppi (Soloist; Soloist e un PC; integrato e un PC) | 0 su 1.200 |
| 219.001–219.300, i primi due gruppi | 1 su 600: la sesta riga qui sopra |
| **222.301–222.900, tre gruppi, sul codice finale** | **0 su 1.800** |

Fisse nel progetto ora ce ne sono **110** della coda, un paio di minuti: le 83 di prima e 27 col Soloist cattivo, comprese le sette che cadevano.

**Restano, dal suo elenco:**

- **Un codice vuoto** non è trattato: se il registro dice `empty`, va corretto. Se Soloist li dà, brani diversi aggiunti insieme possono confondersi.
- **Con un'altra app che suona**, la musica passata dal PC che non si carica non prende l'audio: cuffie tolte in quel momento non la mettono in pausa. È il prezzo di D-1. *Dal 26/12 le cuffie si ascoltano anche senza l'audio (`AudioFocusController.hearHeadphonesWithoutFocus`). Resta che una chiamata o un'altra app, senza l'audio, non la mettono in pausa.*
- **Lista dell'app con più di 78 brani in coda:** la musica passa all'integrato, e l'app non lo dice. Scelta di prima.
- I suoi tre minori: «Annulla» su un brano che sta anche più avanti nella playlist, quattro copie uguali e due Avanti in un secondo, PC e telefono che cambiano la coda insieme. Nel primo può restare una copia in più; negli altri il suono è giusto e lo schermo si corregge al brano dopo.

### La parola che manca dal motore

Per un lotto futuro: **non fatto**, solo preparato. Righe del commit `98706c23`.

**La parola:** quando il motore dice «carico», deve dire anche **se poi suonerà o resterà in pausa**. Lo sa già: quando arriva musica in pausa lo legge in `native/vendor/librespot-connect/src/spirc.rs:1770` e lo passa al lettore in `:2469`. Si perde perché l'evento non lo porta.

| Dove | Oggi | Che cosa serve |
|---|---|---|
| `native/vendor/librespot-playback/src/player.rs:238` | `PlayerEvent::Loading` ha richiesta, brano e posto | Un campo in più, `start_playback: bool` |
| Lo stesso file, `:1920`, `:3075`, `:3421` | I tre punti che mandano l'evento: nuova prova, brano nuovo, ricarica | Passare il valore, che lì c'è già: `start_playback`, `play`, `start_playback` |
| `native/src/engine.rs:2137` | `("loading", brano, 0)`: il numero è sempre 0 e nessuno lo legge | `1` se resterà in pausa, `0` se suonerà. L'evento verso l'app non cambia forma, come già per `unavailable` ed `end_of_track` |
| `core/.../nativecore/NativeBridge.kt:355` | Lì accanto ci sono `SONG_UNPLAYABLE` ed `END_EARLY` | Una costante, per esempio `LOADS_PAUSED = 1L` |
| `core/.../playback/LibrespotPlayer.kt:3292` | Un brano mai visto conta sempre come «da suonare» | Se dice «in pausa», `pausedSince = true`. `adopt` (`:2802`) lo rispetta già. L'orologio usa lo stesso lettore |

Gli altri punti in Rust che leggono `Loading` ignorano i campi in più e non vanno toccati.

**Chiude anche** il primo dei tre limiti qui sopra: se dice «suonerà», il tasto può mostrare Pausa da subito.

**Nello stesso lotto, se si vuole:** una Pausa o un Play dati *mentre* carica cambiano solo quel segno, senza dirlo (`player.rs:2609` e `:2579`). Ridire «carico» col valore nuovo farebbe vedere subito anche una pausa premuta sul PC durante il caricamento. Da controllare prima che un «carico» in più non riapra l'audio (`engine.rs:1848`).

**Come provarlo:** in `PcSequence` togliere gli 8 passi con la rete ferma dopo una musica passata in pausa (`PlaybackServiceReviewTest.kt:6188`). Così la sequenza 261 cade già oggi, l'unica delle prime 600; con la correzione non deve più.

## Altre voci

### Una voce in più, dalla revisione delle AirPods

| Prima | Adesso | Dove | Prova |
|---|---|---|---|
| Svuotare l'uscita di Soloist mentre era in pausa la faceva ripartire a vuoto. Per il telefono «suonava qualcuno», e la ripresa automatica delle AirPods lo prendeva per un'altra app | Chi era in pausa ci resta, chi suonava riparte. La musica del punto nuovo si prepara in silenzio e parte con l'ordine di Soloist, o da sola se continua ad arrivare | `SoloistOutput.flush` | `SoloistOutputTest` (4) |

### Unione con l'orologio e con le AirPods (22/12)

`t3/fluidify-4` è dentro questo ramo, con le correzioni dell'orologio e, in una seconda unione senza conflitti, quelle delle AirPods. Dei due commit che l'orologio aveva preso da qui vale la versione di adesso. Le risposte che l'orologio mostra per la coda ([OROLOGIO-21-12.md](OROLOGIO-21-12.md)) restano vere mentre Soloist si ricollega:

| «Aggiungi alla coda» dall'orologio | Che cosa succede | Che cosa si legge |
|---|---|---|
| Soloist si sta già ricollegando | Non si manda niente | «Soloist si sta ricollegando» |
| Il canale cade subito dopo, con una lista dell'app | Il brano è in coda subito | «In coda: …» |
| Il canale cade subito dopo, con una lista di Soloist | Entra se il canale torna entro 4,5 s. Dopo, non entra più | «Non so se è entrato: guarda la coda», e quello che si vede lì non cambia dopo |

Prova: `aSongAddedToThePcsListGoesInSoonOrNotAtAll`. Play, playlist, Casuale e Ripeti dall'orologio ora si accettano anche in quel momento, e partono quando il canale torna.

`not_loaded.rs` è tolto: le sue due prove passavano comunque. Al loro posto ci sono prove sullo Spirc vero (`native/src/device_tests.rs`).

### Il registro di un buco

Nel registro privato delle build di prova (`soloist.log`) c'è ora una riga per ogni parola di Soloist, da quando cade la rete o si ferma il suono fino a quando si risente. Solo stati e tempi: mai brani, nomi o account (`aGapIsWrittenDownWithoutNames`).

```
S2 gap: Soloist says buffering, network=no signed_in=yes quiet_ms=2500
S2 gap: Soloist says not signed in, network=no signed_in=no quiet_ms=2500
```

`quiet_ms` è da quanto non esce suono. Dice quale dei casi di A-1, A-2 e A-3 succede davvero.

## Mappa degli eventi, dopo le correzioni

Solo le righe di [R.md](../revisioni/APP-21-12/R.md#mappa-degli-eventi) che cambiano. Le altre restano valide.

| Evento | Player integrato | Soloist | Uguale? |
|---|---|---|---|
| Play da playlist, album, ricerca, brano | Lista intera dal brano scelto | Uguale, anche mentre Soloist si ricollega: la scelta aspetta fino a 8 s, poi all'integrato | Sì |
| Le stesse scelte dall'orologio, e la radio | Prima il player giusto, poi la lista | Uguale | Sì, anche con un file o un video davanti |
| Video | Passa al video e torna | Uguale, e torna direttamente a Soloist | Sì |
| Video che non può andare avanti | Torna al brano, dallo stesso punto | Uguale | Sì |
| Musica mandata qui dal PC con un video davanti | La modalità video si spegne | Uguale | Sì |
| Fine di un video | Come la fine del brano | Uguale | Sì |
| File del telefono illeggibile | Si salta al file dopo | — | — |
| Brano mandato dal PC con un file o un video davanti | L'integrato viene davanti, il resto si ferma | Soloist viene davanti, con sorveglianza e coda a mano | Sì |
| Lista tutta non disponibile, con Ripeti tutto | Un giro, poi ci si ferma e un avviso lo dice. La pausa funziona sempre | Lo decide Soloist | — |
| Fine del brano mentre un PC suona, dopo un buco | La musica resta al PC, il brano dopo aspetta Play | Resta al PC | Sì |
| Play qui, con un PC in pausa ma ancora «attivo» | La musica arriva qui | Uguale | Sì |
| Brano avviato qui da un PC, che non carica | «Carica», con la scritta dell'attesa, il tempo fermo e la fine dei 15 minuti. Pausa è Pausa. Prima il tempo correva e il tasto si bloccava (E-1) | Non cambia | — |
| Ultimo brano dell'account, ripreso qui | Come un brano della coda: tasto, attesa, chiamata, cuffie, posto | Lo prende l'integrato | — |
| Musica passata qui in pausa, Play prima della lista | Suona, col tasto giusto (E-4) | Non cambia | — |
| Un PC smette mentre se ne leggono i nomi | Lo schermo lo dice subito (E-5) | Non cambia | — |
| Pausa dal PC mentre un brano si carica | Pausa | Pausa, se l'account risponde entro 2 s e la rete è la stessa da inizio brano. Se no, va ripetuta | Quasi |
| Dal Wi-Fi morto ai dati, senza un «nessuna rete» in mezzo | Riprende da solo | Riprende da solo | Sì |
| Avanti subito dopo Play, o subito dopo una chiamata | Il brano nuovo suona | Uguale | Sì |
| Volume dal PC | Muove il volume del telefono, e solo quando qualcuno lo gira in quel momento: mai per uno stato riletto | Uguale | Sì, dal 22/12 sera (C-1): prima con Soloist lo alzava anche lo stato riletto a ogni Play |
| Cuffie attaccate, uscita cambiata | Il volume vero va detto all'account, subito e dopo 1,5 s. Per 5 s un altro dispositivo lo alza di due passi al massimo | Uguale, lo si dice a Soloist | Sì, dal 22/12 sera (C-1, C-8): prima a Soloist non lo diceva nessuno |
| Notifica o voce del navigatore, durante la sfumatura del timer | Due livelli separati | Due livelli separati | Sì |
| Smart Shuffle | Non c'è. Ereditando la coda resta il casuale | C'è | Quasi |
| Timer a minuti | Sfuma in 6 s | Uguale, tranne in «bit-perfect» | Sì |
| Timer a fine brano | Alla fine. Dal 26/12 anche con la dissolvenza, che col timer acceso si spegne e poi torna | Uguale, anche nei Mix | Da vedere sul telefono |
| Fine dell'ultimo brano | Si sente intero anche con la dissolvenza | Uguale | Sì |
| Buco breve | Continua dalla memoria | Uguale, senza limite di tempo | Sì |
| Pausa e Play, o una chiamata breve, durante il buco con musica in memoria | Riprende dalla memoria | Uguale | Sì |
| Buco lungo, non scaricato | Aspetta fino a 15 minuti e riprende da solo, stesso punto | Uguale. Se non ce la fa in 10 s dal ritorno della rete (6 se si era dichiarato fermo), passa all'integrato | Sì |
| Buco lungo, scaricato | Suona la copia | Finita la memoria, la copia dallo stesso punto | Sì |
| Il brano finisce durante il buco | Tocca al successivo | Uguale | Sì |
| Chiamata o sveglia durante l'attesa | Si torna ad aspettare, e i 15 minuti non ricominciano | Uguale | Sì |
| 15 minuti di attesa | Resta Play, con «La rete non è tornata» | Uguale | Sì |
| Download fermi per la rete, app dietro | Ripartono con la rete, o quando l'app torna davanti | — | — |
| Rete tornata, ma la musica è passata a un PC | Resta al PC | Resta al PC | Sì |
| Ripeti uno, con il brano lasciato all'integrato per la rete | — | Al giro dopo torna Soloist | — |
| Wi-Fi ↔ dati | Si ricollega, la qualità cambia dal brano dopo | DNS nuovi subito, la qualità cambia fra due brani | Sì |
| Il canale con Soloist si rompe | — | Le scelte aspettano, anche Avanti dalle cuffie, Casuale e Ripeti. Aggiungere vale subito. Togliere e spostare sono spenti. Dopo 15 s Soloist si riavvia, se non suona | — |
| Brani messi in coda a mano | Vengono dopo quello che suona, una volta | Lo stesso, anche con la lista in pausa, Soloist che si ricollega o si riavvia, Spotify in ritardo o senza rete (D-3) | Sì |
| Brano spostato nella coda | Resta dove lo metti | Uguale, anche oltre la decima riga (D-2) | Sì |
| Brano aggiunto, tolto un attimo prima del suo turno | Non si sente | Si salta in silenzio, e si resta su Soloist (D-5) | Sì |
| Il lettore si chiude da solo sotto la lista di un PC | — | Play riprende quella lista, dallo stesso punto (D-4) | — |
| Musica passata qui dal PC in pausa, mentre suona un'altra app | L'altra app continua (D-1) | Non chiede l'audio finché è in pausa | Sì |
| Soloist dice di essere fuori | — | Riavvio, solo con la rete. Senza rete la musica in memoria va avanti. Collegamento dimenticato solo dopo 60 s con la rete | — |
| Qualità cambiata dalle impostazioni | Dal brano dopo, chiunque sia davanti | Fra due brani | Sì |
| Ascolti in cronologia, cambiando lettore a metà | Uno | Uno | A Spotify due parziali |

## Da provare sul telefono, in ordine

Con una build di prova, e dopo ogni punto da 2 a 7 il registro di Soloist (righe `gap:`).

0. **La coda con Soloist, un minuto (C-1).** Una playlist in pausa, aggiungi un brano, Play. Lascialo finire: deve partire la playlist, non lo stesso brano. Poi aggiungine due mentre suona, e cambia la qualità nelle impostazioni, che riavvia Soloist fra un brano e l'altro: devono sentirsi tutti e due, una volta. Infine una lista mandata dal PC: aggiungi un album lungo, si deve vedere tutto. Poi queste quattro, brevi:
   - **D-2.** Playlist, metti in coda un album di 14 brani, trascina il dodicesimo al secondo posto: deve restarci. Se torna indietro il registro dice `edit not sent, list restored`.
   - **D-3.** Playlist, modalità aereo, aggiungi un brano, aspetta 10 secondi, rete: la riga non deve sparire nei 15 secondi dopo.
   - **D-1.** Suona un brano con l'integrato e mettilo in pausa. Avvia un podcast in un'altra app. Dal PC passa al telefono una playlist **in pausa**: il podcast non deve fermarsi.
   - **D-5.** Playlist, metti in coda due brani, togli il primo a un secondo dalla fine di quello che suona: deve partire il secondo, sempre con Soloist.
   - **D-6.** Non c'è niente da fare: alla fine guarda nel registro (`files/soloist/soloist.log`) le righe `queue read … added=`. Servono `names`, `ws_names` e `old_names`.
1. **Volume, per primo e con cautela (B-2, C-1).** App aperta con l'altoparlante alto, poi cuffie con il volume basso, poi Play: il volume delle cuffie non deve cambiare. Una volta con l'integrato, una con Soloist, meglio con cuffie USB-C; con Soloist anche senza pausa, aspettando il cambio di brano. Ripeti cambiando rete a metà brano. Poi il volume dal PC: deve muoversi il cursore del telefono.
2. **Pausa e Play senza rete (A2-1).** Soloist, brano non scaricato appena cominciato, modalità aereo, pausa, Play: deve ripartire subito. Poi AirPods tolte e rimesse, poi una sveglia. Se non riparte serve il registro: con `signed_in=no` l'app manda ancora i comandi, ma non so se Soloist li accetta.
3. **Uscita vera, la prova più importante (D-1)**, a piedi, Wi-Fi e dati accesi, Soloist lossless: una volta con un brano scaricato, una no. Segna i secondi di silenzio (A-3). Con la copia ne aspetto 2,5 circa.
4. **Brano che finisce nel buco (A-1, A2-2).** Modalità aereo a 30 s dalla fine. Con il successivo scaricato deve partire lui; senza, deve aspettare e ripartire da quello, non da capo. Tolta la modalità aereo, schermo e musica devono andare insieme.
5. **Attesa semplice, e il registro.** Soloist, brano non scaricato appena cominciato, modalità aereo: la musica va avanti dalla memoria (segna quanto). Poi silenzio. Il registro deve dire se Soloist si dichiara `buffering`, `paused`, `idle` o `not signed in`. Con `not signed in` la musica in memoria deve continuare: se si zittisce, Android credeva ancora alla rete.
6. **Wi-Fi senza Internet (A2-3).** Router scollegato dalla linea, brano non scaricato: dopo una decina di secondi «Il brano non si carica, riprovo».
7. **Avanti e subito Pausa dal PC (A2-6)**, con Soloist lossless: deve restare in pausa. E **Avanti dal telefono con la rete lenta (A2-13)**, brani scaricati: deve partire quello chiesto, mai quello lasciato.
8. **Schermata di blocco, auto e orologio (A-4, A2-14).** Durante l'attesa: «In attesa della rete · titolo», con l'artista sotto. Poi senza scritta, quando la musica torna.
9. **Attesa e sveglia (A-2, A2-7).** Modalità aereo, attesa, sveglia, spegnila, aspetta due minuti, rete: deve riprendere. Ripeti con una chiamata, e con la rete che torna durante la chiamata. Con una pausa al posto della sveglia, deve restare in silenzio. **E uscendo di casa al telefono:** Soloist che suona, chiamata, esci dal Wi-Fi durante la chiamata, chiudi: la musica deve tornare.
10. **PC durante l'attesa (B-4, A-6, C-4).** Telefono in attesa senza rete, musica dal PC, poi rete al telefono: il PC non deve fermarsi, nemmeno alla fine del brano. Una volta con Soloist, una con l'integrato. Poi con il PC in pausa: Play sul telefono deve dare la musica al telefono (C-5).
11. **Integrato (B-1).** Soloist spento, due brani non scaricati, modalità aereo negli ultimi 20 secondi del primo, via dopo 3 minuti. Il secondo deve partire da solo. **Poi L-1:** stessa cosa, ma quando il secondo non parte premi Pausa: il tasto deve passare a Play e la scritta sparire. Rete, poi Play: deve suonare. Ripeti togliendo le cuffie al posto della Pausa, e una volta dall'orologio. **E col PC (E-1, E-2):** dal PC avvia sul telefono un brano di una playlist mai aperta qui, e subito modalità aereo: il tempo deve stare fermo e Pausa deve passare a Play. Poi musica sul PC, chiudi Spotify sul PC, modalità aereo, Play sul telefono: deve dire «In attesa della rete», e tolta la modalità aereo ripartire da solo dal punto giusto. Ripeti togliendo le cuffie durante l'attesa.
12. **Download fermi (C-2).** Playlist da scaricare con una rete cattiva finché la notifica sparisce, poi musica accesa, schermo spento e cambio di rete. Riaprendo l'app i download devono ripartire, o deve esserci «Riprova».
13. **DNS (R-5).** Da Wi-Fi a dati senza vuoto, ascolta fino al terzo brano. Nella diagnostica di Soloist non deve comparire «CURL error: 6». Conta il silenzio fra un brano e l'altro: il secondo lo suona l'integrato, il terzo Soloist a qualità dati. Poi il contrario.
14. **Ripeti uno** uscendo e rientrando (A-8): al giro dopo il rientro deve tornare Soloist.
15. **Video (R-10, A-5, A-15).** Passa al video a metà brano, torna: stesso punto, ancora Soloist. Poi video aperto e Play dal PC sul dispositivo di Soloist: niente riquadro nero. Poi modalità aereo durante un video: deve tornare il brano.
16. **Attesa lunga a schermo spento.** 12 minuti, poi rete: deve riprendere (dopo 10 il telefono può dormire: quanto ci mette, e quanta batteria). Poi mezz'ora senza rete, con lo schermo spento: accendendolo si deve leggere entro un secondo o due «La rete non è tornata», con la rete non deve ripartire niente, e Play deve funzionare. Una volta con Soloist, una con l'integrato.
17. **Timer e notifica (A-7).** Timer da 1 minuto con l'integrato, una notifica negli ultimi secondi, poi Play: volume normale. «A fine brano» in una playlist Mix con Soloist (R-14). «Fra 5 minuti» con Soloist: deve sfumare (R-20).
18. **MP3, PC e orologio (R-1, R-2).** File del telefono, poi Play dal PC: si sente solo Spotify, e la pausa della notifica lo ferma. Playlist dall'orologio con il file in pausa. «Aggiungi alla coda» dall'orologio con il file davanti: deve dire che non è riuscito.
19. **Widget con Soloist (R-4):** titolo, copertina e Play/Pausa a ogni cambio.
20. **Ultimi secondi.** Dissolvenza accesa: ultimo brano fino in fondo (R-21), barra trascinata all'ultimo secondo dell'ultimo brano (B-7), Ripeti uno per tre giri (B-8).

## Che cosa resta

- **Dalle correzioni del 26/12 per la 3.0.2**, scritte ma mai compilate né provate:
  - Se Android nega l'audio alla musica mandata dal PC (app in secondo piano), la musica suona e si ferma solo togliendo le cuffie: non per una chiamata né per un'altra app.
  - Dopo una telefonata oltre i 10 minuti la ripresa non è sicura: Media3 toglie il servizio dal primo piano e Android può fermare l'app.
  - Un salto chiesto dal PC vale solo per i brani che l'account mostra, 80 al massimo. Per gli altri è rifiutato e la musica continua.
  - Con Ripeti tutto, un brano tolto dalla coda può tornare fra quelli che il PC può scegliere: la lista da cui il motore Rust riempie la coda non si riallinea dopo una modifica (`tracks.rs`, `fill_up_next_tracks`; `engine.rs`, `slide_queue_window`, che fino a 91 brani non fa niente). C'era già prima.
  - Timer a fine brano senza rete: è l'app a passare al brano dopo, e il timer se ne accorge entro 200 ms. Se il brano finisce prima della sfumatura si può sentire un attimo di quello dopo.
- **Musica passata qui in pausa proprio mentre cade la rete** può partire da sola quando la rete torna: è l'unica strada rimasta contro la regola «una pausa voluta non riparte». Rara. Il rimedio è pronto da fare: [La parola che manca dal motore](#la-parola-che-manca-dal-motore).
- **Il buco di 1,5–2,5 s** fra la fine della memoria di Soloist e la copia. Per toglierlo servirebbe sapere quanta musica Soloist ha da parte, e non lo dice.
- **Una pausa dal PC premuta durante un silenzio** va ripetuta se l'account tarda più di 2 s, se la rete è cambiata da quando è cominciato il brano o se il silenzio dura da più di 5 s. È una scelta: sbagliare così costa un tocco, sbagliare al contrario costava la musica (D-1).
- **D-7, un Avanti che Soloist non prende.** Senza rete, se dopo un silenzio Soloist riprende il brano di prima, lo schermo resta sul successivo. Improbabile, e mai visto.
- **D-9, il PC e l'integrato con un account lento.** A fine brano l'app sa che un PC suona, ma se l'account non risponde entro 6 s va avanti lo stesso e può togliergli la musica.
- **Chi ha la musica, se non si riesce a leggerlo, vale «nessuno».** È protetta la domanda «sta suonando?» (`d32cb7b1`), non «chi è?». In pratica quella lettura non fallisce quasi mai.
- **«Non sono dentro» detto quando Android crede ancora al Wi-Fi:** la musica in memoria si zittisce, perché con una rete presente un altro account potrebbe entrare. Il punto 5 dice se succede.
- **C-9, volume dal PC con un'uscita fissa collegata a un telefono normale (HDMI):** il PC non cambia niente. Android dice a un'app solo se è fisso il volume di tutto l'apparecchio, non quello di un'uscita. Accorgersi che il cursore «non si è mosso» non basta: succede anche al massimo, a zero e con Non disturbare, e lì il motore abbasserebbe la musica senza che nessuno la rialzi, che era il difetto B-6.
- **Quattro cose che solo il telefono può dire:** quale parola usa Soloist quando finisce la musica (A2-4), se ripete «non sono dentro» (A2-5), quanto ci mette a riprendere (A2-12) e ad annunciare un Avanti (A2-13). Il codice ora regge tutti i casi; il registro dice quali esistono.
- **Togliere e spostare spenti anche alla vista** (R-7), e la riga d'attesa nel lettore e nel widget: li fa l'altro ramo, con `SoloistFront.refusesEdits()`, `NetworkWait.waiting` e `NetworkWait.missing`.
- **A Spotify un brano diviso fra due lettori resta due ascolti parziali** (R-15): ogni player manda i suoi.
- **T2, T4, T7, W1, W2** restano annotati, come chiesto. Non toccati: `airpods/`, `ui/player`, il widget, F-4, F-20, l'engine, i testi esistenti. Una stringa vecchia è tolta, `wf_i06_queue_source_mismatch`: dopo l'unione con l'orologio non la usava più nessuno.
- Nessuna firma usata da `airpods/` è cambiata. `airPodsForeignDuckActive` ora legge `EngineLevel.duck`, con lo stesso significato. `LibrespotPlayer` e `SoloistLink` hanno parametri in più in coda, tutti con un valore di serie.

## Corse

Dalla coda condivisa della VM, Java 21. Nessuna prova saltata.

### Dopo il controllo della coda (23/12)

| Corsa | Che cosa | Esito |
|---|---|---|
| `fy-ri2112-finale17` | **Sul codice finale**, la prima a compilare l'unione con i testi: `:app` riproduzione, widget, ponte dell'orologio e AirPods con la riproduzione, tutto `:soloist`, `:wear` riproduzione | **1554 prove, tutte passate** |

Le attese dei testi (`noteWaiting`, `quietLeft`, `waitSay`, `isOnThePhone`, `sayKeptElsewhere`) vanno d'accordo con la coda di Soloist. In `leaveSilentSoloist` c'è una riga in più: dice che l'attesa è finita quando la musica è di un PC.

### Dopo l'unione, e la coda con Soloist (23/12)

| Corsa | Che cosa | Esito |
|---|---|---|
| `fy-ri2112-lettore13` | `:app` riproduzione e `:wear`, con le tre correzioni della 60009 | 983 prove, tutte passate |
| `fy-ri2112-finale14` | Le stesse più widget e `:soloist`, prima della coerenza e delle ultime correzioni della coda | 1373 prove, tutte passate |
| `fy-ri2112-unione15` | Subito dopo l'unione: coda di Soloist, «Annulla», coerenza della riproduzione | 308 prove, tutte passate |
| `fy-ri2112-finale16` | Consegna della coda: `:app` riproduzione, widget, ponte dell'orologio e AirPods con la riproduzione, tutto `:soloist`, `:wear` riproduzione | **1519 prove, tutte passate** |

**Viste cadere sul codice di prima** quasi tutte le prove di `SoloistQueueSequencesTest`. Passavano già `songsAddedWhileItReconnects…` e `aSongTakenOutAndAddedAgain…`: la seconda l'aveva corretta la coerenza (C-3), e prima di quella cadeva.

### Dopo la quarta revisione (23/12)

| Corsa | Che cosa | Esito |
|---|---|---|
| `fy-ri2112-lettore10` | `:app` (riproduzione, AirPods con la riproduzione, widget), `:core`, `:soloist`, `:wear`, sul codice finale | **2062 prove, 3 cadute**, tutte in `SoloistGuardNativeTest` e non per il codice, vedi sotto |

**Le tre cadute.** Quelle prove aprono davvero la porta UDP 39716, e sulla VM in quel momento la teneva un emulatore Android di qualcun altro (`errno 98`, indirizzo occupato). Non l'ho fermato. **Corretta la prova** (`98706c23`): se la porta è occupata ne prende una libera. Con l'emulatore acceso, fuori da Gradle, da 3 cadute su 15 a 0. In `:soloist` questo giro cambia solo una riga di `SoloistPlayer.kt`, che con quella porta non c'entra.

Dopo la corsa è cambiata solo una riga di prova (`aListOfMusicHandedOver…` cadeva a caso, 10 volte su 60; ora 0 su 150).

**Viste cadere sul codice di prima** quasi tutte le prove nuove, orologio compreso. Passavano già quelle che dicono che cosa non deve cambiare: `aSongThatIsLoadedAgain…`, `theOlderOfTwoLists…WhenTheNewerCannotBeRead`, e quelle delle difese, viste cadere rimettendo il difetto. Ogni prova nuova è girata almeno 48 volte a macchina carica.

### Quindici minuti di attesa (22/12)

**Il conto che riparte a ogni comando è venuto dopo queste corse** e in Gradle non è ancora stato provato: la corsa si fa dopo la revisione. Fuori da Gradle: servizio 272 prove, ponte delle AirPods e ripresa 37, sequenze a caso 1500 con Soloist e 1000 con il solo integrato, 0 cadute. Cinque delle sei prove nuove le ho viste cadere prima; `aNetworkThatComesAndGoes…` dice che cosa non deve cambiare.

| Corsa | Che cosa | Esito |
|---|---|---|
| `fy-ri2112-quindici` | Solo i 15 minuti: servizio, silenzio di Soloist, lettori, volume | 510 prove, tutte passate |
| `fy-ri2112-lettore7` | Tutti i punti: `:app` 1163 (riproduzione, AirPods con la riproduzione, widget), `:core` 70, `:soloist` 318, `:wear` 423 | 1974 prove, 1 caduta: `pauseDuringFadeWins…`. Aveva ragione la prova: se il brano di prima suona ancora, la pausa la conferma il motore. Corretto il codice |
| `fy-ri2112-lettore8` | Le stesse, sul codice finale | 1974 prove, tutte passate |

**Viste cadere sul codice di prima**, fuori da Gradle: le tre del sonno del telefono (con il solo numero cambiato), dodici di L-1, tre del blocco dell'account, le tre di Soloist che si riavvia, quella della rete mancata per un attimo. **Passavano già:** le altre dodici dell'attesa, `aPauseAfterAPlayOnAnEmptyEngine…`, `norDoesItTakeItFromAPc`, `norAfterAPauseDuringTheCall`, `theListOfAPcsSong…`. **Non viste cadere:** quella dell'orologio, che non ho potuto provare fuori da Gradle; `aListOfMusicHandedOver…` e `aNameThatDoesNotCome…`, che chiamano funzioni nate con la correzione.

Ogni prova nuova è girata almeno 40 volte a macchina carica. Tre cadevano a caso, due mie e una di prima, e le ho corrette. Il motore Rust non è cambiato e non l'ho rifatto.

### Dopo il controllo finale (22/12)

| Corsa | Che cosa | Esito |
|---|---|---|
| `fy-ri2112-finale6` | Tutto, una volta sola, sul codice finale con la base dentro: `:app` 2273 (riproduzione, dati, download, motori, orologio, widget, AirPods), `:core` 70, `:soloist` 318, `:wear` 411 | 3072 prove, **1 caduta**: `aWordMeantForTheLoudspeaker…`, vedi sotto |
| `fy-ri2112-volume6` | Dopo la correzione di quella prova (il codice dell'app non cambia): le due classi che usano lo stesso motore di prova | 224 prove, tutte passate |

**Quella caduta era un difetto della prova, non dell'app.** Il finto PC parlava appena acceso il ponte del volume, e con la macchina carica nessuno lo stava ancora ascoltando. Cadeva una volta su cinque o sei anche sul codice già consegnato (188 su 900 contro 164 su 900). Quando cadeva, gli ascoltatori erano sempre zero; aspettando che il ponte ascolti, mai (600 giri). Nell'app il ponte parte prima di Soloist, quindi secondi prima di ogni sua parola. Ora la prova aspetta: le cinque di quella classe, 400 volte l'una sotto carico, non cadono più.

Le prove nuove le ho viste cadere **fuori da Gradle**, sulle classi compilate del codice di prima: D-1 (3), D-2, D-3 (3), D-4, D-5 (3), D-6 (2), D-8 e l'eco del volume. **Passano anche lì** `nextRightAfterACallLeavesAPcItsMusic` e `aPlayingPcEndsTheWait`: dicono che cosa non deve cambiare. **Senza prova:** la riga dell'orologio in `ConnectPhoneVolume`. Anche le sequenze a caso, tranne le 28 fisse, sono girate fuori da Gradle.

Il motore Rust in questo giro non è cambiato e non l'ho rifatto.

### Dopo il ricontrollo (22/12)

| Corsa | Che cosa | Esito |
|---|---|---|
| `fy-ri2112-unione1` | Dopo l'unione con l'orologio, prima di tutto il resto: `:wear` intero e le prove mirate di `:app` | 926 prove, tutte passate |
| `fy-ri2112-rosso6` | Le prove di oggi sul codice pubblicato prima (`13ac933c`), con le sole maniglie che servono a compilarle | 522 prove, 36 cadute, tutte per il difetto che dicono |
| `fy-ri2112-rosso7` | Il codice di oggi con il solo difetto C-1 rimesso | Cadono le due prove che lo riguardano: il telefono sale da 4 a 6 da solo |
| `fy-ri2112-finale4` | Tutto, con dentro la base e le AirPods | 3029 prove, 6 cadute: con una lettura non riuscita il telefono si prendeva la musica di un altro. Corretto nel codice, non nelle prove |
| `fy-ri2112-finale5` | Tutto di nuovo, sul codice finale: `:app` 2231 (riproduzione, dati, download, motori, orologio, widget, AirPods), `:core` 70, `:soloist` 317, `:wear` 411 | 3029 prove, tutte passate |
| `cargo test --lib` | Motore nativo, tre volte di fila | 95 prove, tutte passate |
| `cargo ndk check` arm64 | Il motore compila per Android | Sì |

Nel motore Rust ho visto cadere sul codice di prima C-3 (2) e C-5. **Non viste cadere:** C-7, perché chiama un errore che prima non esisteva; C-10, due righe scambiate senza una prova; il cursore di B-6, che prova una strada già giusta. `playPressedTwice…` passa anche sul codice di prima: lì il secondo Play rimediava al primo.

Le pagine `ui/` non sono nella corsa, tranne quelle nominate: questo giro non le tocca. I commit di questo giro sono uno per punto, ma compilati e provati solo tutti insieme.

### Dopo le due revisioni (22/12)

| Corsa | Che cosa | Esito |
|---|---|---|
| `fy-ri2112-rosso3` | Le prove di oggi sul codice consegnato il 21/12 (`12ec8702`): servizio, lista di Soloist, orologio, uscita di Soloist | 383 prove, 47 cadute, vedi sotto |
| `fy-ri2112-rosso4` | A-12 sullo stesso codice, con la prova resa più precisa | 1 su 1 cade: «awake again at try 1» |
| `fy-ri2112-finale2` | Tutto: `:app` 1133 (riproduzione, dati, download, motori, orologio, widget), `:core` 70, `:soloist` 313, `:wear` 204 | 1720 prove, 1 caduta: una prova nuova del video voleva il punto esatto e il suo orologio era avanti di 20 ms |
| `fy-ri2112-finale3` | Dopo la correzione di quella prova (il codice dell'app non cambia): servizio, uscita di Soloist, orologio | 149 prove, tutte passate |
| `cargo test --lib` | Motore nativo | 93 prove, tutte passate |
| `cargo ndk check` arm64 | Il motore compila per Android, comprese le funzioni JNI nuove | Sì |

**Le prove nuove cadono sul codice di prima**, con le sole maniglie che servono a compilarle. Delle 47 cadute, 42 mostrano il difetto. Le altre cinque no: tre chiamano funzioni che prima non c'erano (il passaggio da Soloist al video, il video che non può andare avanti, la notifica ridisegnata: lì il difetto è mostrato dal codice, come nelle revisioni); una è una prova di prima che ora cerca la scritta nuova; una è A-12, caduta allora per un altro motivo e rifatta in `rosso4`.

Per il motore Rust ho visto cadere sul codice di prima B-2 (2), B-7, B-8 e B-14. **Non provate sul codice di prima**, perché usano pezzi che lì non esistono: download (B-3), volume dal lato dell'app (B-6, B-12, B-13), livelli del timer (A-7), riavvio in sospeso (A-16), registro del buco, musica in memoria e il blocco di togliere e spostare (R-7).

### Prima consegna (21/12)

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
