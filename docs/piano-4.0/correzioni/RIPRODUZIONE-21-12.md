# Riproduzione · correzioni del 21/12

Parte da [R.md](../revisioni/APP-21-12/R.md) e dalle [decisioni di Alessio](../revisioni/APP-21-12/DECISIONI.md). Ramo `t3/fluidify-riproduzione-21-12`. Tutto provato sulla VM: **nessun telefono, nessun APK installato**. Quello che resta da vedere sul telefono è in fondo, in ordine.

Il 22/12 due revisioni indipendenti hanno trovato 32 punti (A-1…A-17 su Soloist, notifica, video e comandi; B-1…B-15 su motore, volume, download e ascolti). Sono corretti tutti, uno o pochi per commit: sono nella sezione [Dopo le due revisioni](#dopo-le-due-revisioni-2212). Le tabelle qui sotto dicono già com'è adesso.

## Uscire di casa con Soloist

È il caso raccontato da Alessio. Com'è adesso, passo per passo:

| Passo | Prima | Adesso |
|---|---|---|
| La rete manca, Soloist ha ancora musica in memoria | Dopo 8 s si passava all'integrato, che il brano non l'aveva. Con il brano scaricato si cambiava **subito** | La musica va avanti finché esce suono. La rete da sola non basta più a cambiare lettore |
| La memoria finisce, il brano è scaricato | — | Dopo 1,2 s di silenzio parte la copia sul telefono, dallo stesso punto. Se Android crede ancora al Wi-Fi, dopo 2,5 s. Resta lì fino alla fine del brano, anche se la rete torna |
| La memoria finisce, il brano non è scaricato | Silenzio, e niente che riprendesse | Si aspetta, con «In attesa della rete», **al massimo un'ora**. Poi resta il brano con Play da premere |
| **Il brano finisce** mentre la rete manca | Silenzio, con il successivo magari già sul telefono | Si passa al successivo da 0: la sua copia se c'è, altrimenti si aspetta lui |
| La rete torna | Play non bastava | L'app chiede all'account chi ha la musica: se intanto suona un PC, resta al PC. Altrimenti Soloist ha 10 s per riprendere da solo, **6 se si era dichiarato fermo**. Se non ce la fa, lo stesso brano riparte con l'integrato dallo stesso punto, e Soloist si riavvia per il brano dopo |
| Nel frattempo hai messo in pausa o hai staccato le cuffie | — | Non riparte niente |
| Nel frattempo è arrivata una chiamata o una sveglia | — | Finita quella si torna ad aspettare la rete, quanto serve |
| La qualità per Wi-Fi e dati è diversa | Soloist teneva la vecchia finché restava davanti | Il brano in corso finisce com'è. Il successivo lo suona l'integrato mentre Soloist si riavvia con la qualità nuova, e quello dopo ancora torna a Soloist. Vale nei due versi e anche con «ripeti uno» |

**Come si riconosce che la musica è finita.** Soloist scrive il suono molte volte al secondo: se per 1,2 s non arriva niente, la memoria è vuota. Non c'è modo di saperlo prima, perché Soloist non dice quanta musica ha da parte: fra la fine e la copia si sente quindi un buco di circa un secondo e mezzo.

**Soloist che si ferma da solo.** Può dire «in pausa» o «niente». Prima l'app lo prendeva per una pausa dell'utente e la musica non tornava più. Ora uno stop che nessuno ha chiesto da qui, e che arriva dopo almeno 0,8 s senza suono, è musica finita: la voglia di ascoltare resta, e decide la risposta dell'account. Una pausa dal PC ferma musica che sta suonando, e resta una pausa. Il solo caso ambiguo è una pausa dal PC premuta proprio durante un silenzio.

**Soloist che dice «non sono dentro» perché manca la rete.** Prima l'app zittiva subito anche la musica ancora in memoria. Ora la lascia finire: è lo stesso avvio di Soloist, già riconosciuto come l'account dell'app, e senza rete nessun altro può entrarci. Il permesso finisce appena torna la rete, se cambia l'account dell'app o con la modalità offline scelta a mano. Se invece Android dice che la rete c'è, si zittisce come prima: lì un altro account potrebbe entrare.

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
| **R-3** Caricamento senza fine | Vedi sotto | Il brano riparte dal suo punto al ritorno della sessione o della rete, a Play, e comunque ogni tanto (30 s, poi sempre più di rado fino a 5 min, per un'ora al massimo). Mai dopo una pausa, mai se la musica è passata a un PC: prima lo si chiede all'account | `player.rs`, `LibrespotPlayer.onLoadFailed` | `playAfterAFailedLoad…`, `aSongThatCouldNotLoad…` (2), `aSongPausedWhile…`, Rust `a_song_that_only_did_not_load…` |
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

**Il limite di un'ora** sta in un punto solo, `NetworkWait.LIMIT_MS`, e vale anche se il telefono ha dormito nel frattempo (`afterAnHour…` per i due lettori, `aPhoneThatSlept…`).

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

### Una voce in più, dalla revisione delle AirPods

| Prima | Adesso | Dove | Prova |
|---|---|---|---|
| Svuotare l'uscita di Soloist mentre era in pausa la faceva ripartire a vuoto. Per il telefono «suonava qualcuno», e la ripresa automatica delle AirPods lo prendeva per un'altra app | Chi era in pausa ci resta, chi suonava riparte. La musica del punto nuovo si prepara in silenzio e parte con l'ordine di Soloist, o da sola se continua ad arrivare | `SoloistOutput.flush` | `SoloistOutputTest` (4) |

### Unione con l'orologio (22/12)

`t3/fluidify-4` è dentro questo ramo, con le correzioni dell'orologio. Dei due commit che l'orologio aveva preso da qui vale la versione di adesso. Le risposte che l'orologio mostra per la coda ([OROLOGIO-21-12.md](OROLOGIO-21-12.md)) restano vere mentre Soloist si ricollega:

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
| Volume dal PC | Muove il volume del telefono, e solo quando qualcuno lo gira in quel momento: mai per uno stato riletto | Uguale | Sì, dal 22/12 sera (C-1): prima con Soloist lo alzava anche lo stato riletto a ogni Play |
| Cuffie attaccate, uscita cambiata | Il volume vero va detto all'account, subito e dopo 1,5 s. Per 5 s un altro dispositivo lo alza di due passi al massimo | Uguale, lo si dice a Soloist | Sì, dal 22/12 sera (C-1, C-8): prima a Soloist non lo diceva nessuno |
| Notifica o voce del navigatore, durante la sfumatura del timer | Due livelli separati | Due livelli separati | Sì |
| Smart Shuffle | Non c'è. Ereditando la coda resta il casuale | C'è | Quasi |
| Timer a minuti | Sfuma in 6 s | Uguale, tranne in «bit-perfect» | Sì |
| Timer a fine brano | Alla fine | Uguale, anche nei Mix | Da vedere sul telefono |
| Fine dell'ultimo brano | Si sente intero anche con la dissolvenza | Uguale | Sì |
| Buco breve | Continua dalla memoria | Uguale, senza limite di tempo | Sì |
| Buco lungo, non scaricato | Aspetta fino a un'ora e riprende da solo, stesso punto | Uguale. Se non ce la fa in 10 s dal ritorno della rete (6 se si era dichiarato fermo), passa all'integrato | Sì |
| Buco lungo, scaricato | Suona la copia | Finita la memoria, la copia dallo stesso punto | Sì |
| Il brano finisce durante il buco | Tocca al successivo | Uguale | Sì |
| Chiamata o sveglia durante l'attesa | Si torna ad aspettare | Uguale | Sì |
| Rete tornata, ma la musica è passata a un PC | Resta al PC | Resta al PC | Sì |
| Ripeti uno, con il brano lasciato all'integrato per la rete | — | Al giro dopo torna Soloist | — |
| Wi-Fi ↔ dati | Si ricollega, la qualità cambia dal brano dopo | DNS nuovi subito, la qualità cambia fra due brani | Sì |
| Il canale con Soloist si rompe | — | Le scelte aspettano, anche Avanti dalle cuffie, Casuale e Ripeti. Aggiungere vale subito. Togliere e spostare sono spenti. Dopo 15 s Soloist si riavvia, se non suona | — |
| Soloist dice di essere fuori | — | Riavvio, solo con la rete. Senza rete la musica in memoria va avanti. Collegamento dimenticato solo dopo 60 s con la rete | — |
| Qualità cambiata dalle impostazioni | Dal brano dopo, chiunque sia davanti | Fra due brani | Sì |
| Ascolti in cronologia, cambiando lettore a metà | Uno | Uno | A Spotify due parziali |

## Da provare sul telefono, in ordine

Con una build di prova, e dopo ogni punto da 1 a 4 il registro di Soloist (righe `gap:`).

1. **Volume, per primo e con cautela (B-2).** App aperta con l'altoparlante alto, poi cuffie con il volume basso, poi Play: il volume delle cuffie non deve cambiare. Ripeti cambiando rete a metà brano. Poi il volume dal PC: deve muoversi il cursore del telefono.
2. **Uscita vera**, a piedi, Wi-Fi e dati accesi, Soloist lossless: una volta con un brano scaricato, una no. Segna i secondi di silenzio (A-3). Con la copia ne aspetto 2,5 circa.
3. **Brano che finisce nel buco (A-1).** Modalità aereo a 30 s dalla fine. Con il successivo scaricato deve partire lui; senza, deve aspettare e ripartire da quello, non da capo.
4. **Attesa semplice, e il registro.** Soloist, brano non scaricato appena cominciato, modalità aereo: la musica va avanti dalla memoria (segna quanto). Poi silenzio. Il registro deve dire se Soloist si dichiara `buffering`, `paused`, `idle` o `not signed in`. Con `not signed in` la musica in memoria deve continuare: se si zittisce, Android credeva ancora alla rete.
5. **Schermata di blocco (A-4).** Durante l'attesa: «In attesa della rete · titolo». Poi senza scritta, quando la musica torna.
6. **Attesa e sveglia (A-2).** Modalità aereo, attesa, sveglia, spegnila, aspetta due minuti, rete: deve riprendere. Ripeti con una chiamata. Con una pausa al posto della sveglia, deve restare in silenzio.
7. **PC durante l'attesa (B-4, A-6).** Telefono in attesa senza rete, musica dal PC, poi rete al telefono: il PC non deve fermarsi. Una volta con Soloist, una con l'integrato.
8. **Integrato (B-1).** Soloist spento, due brani non scaricati, modalità aereo negli ultimi 20 secondi del primo, via dopo 3 minuti. Il secondo deve partire da solo.
9. **DNS (R-5).** Da Wi-Fi a dati senza vuoto, ascolta fino al terzo brano. Nella diagnostica di Soloist non deve comparire «CURL error: 6». Conta il silenzio fra un brano e l'altro: il secondo lo suona l'integrato, il terzo Soloist a qualità dati. Poi il contrario.
10. **Ripeti uno** uscendo e rientrando (A-8): al giro dopo il rientro deve tornare Soloist.
11. **Video (R-10, A-5, A-15).** Passa al video a metà brano, torna: stesso punto, ancora Soloist. Poi video aperto e Play dal PC sul dispositivo di Soloist: niente riquadro nero. Poi modalità aereo durante un video: deve tornare il brano.
12. **Attesa lunga a schermo spento.** 30 minuti, poi rete: quanto ci mette, e quanta batteria. Poi più di un'ora: non deve ripartire niente, e Play deve funzionare.
13. **Timer e notifica (A-7).** Timer da 1 minuto con l'integrato, una notifica negli ultimi secondi, poi Play: volume normale. «A fine brano» in una playlist Mix con Soloist (R-14). «Fra 5 minuti» con Soloist: deve sfumare (R-20).
14. **MP3, PC e orologio (R-1, R-2).** File del telefono, poi Play dal PC: si sente solo Spotify, e la pausa della notifica lo ferma. Playlist dall'orologio con il file in pausa. «Aggiungi alla coda» dall'orologio con il file davanti: deve dire che non è riuscito.
15. **Widget con Soloist (R-4):** titolo, copertina e Play/Pausa a ogni cambio.
16. **Ultimi secondi.** Dissolvenza accesa: ultimo brano fino in fondo (R-21), barra trascinata all'ultimo secondo dell'ultimo brano (B-7), Ripeti uno per tre giri (B-8).

## Che cosa resta

- **Il buco di 1,5–2,5 s** fra la fine della memoria di Soloist e la copia. Per toglierlo servirebbe sapere quanta musica Soloist ha da parte, e non lo dice.
- **Una pausa dal PC premuta durante un silenzio** di più di 0,8 s può essere presa per musica finita. Decide poi la risposta dell'account.
- **«Non sono dentro» detto quando Android crede ancora al Wi-Fi:** la musica in memoria si zittisce, perché con una rete presente un altro account potrebbe entrare. Il punto 4 dice se succede.
- **Togliere e spostare spenti anche alla vista** (R-7), e la riga d'attesa nel lettore e nel widget: li fa l'altro ramo, con `SoloistFront.refusesEdits()`, `NetworkWait.waiting` e `NetworkWait.missing`.
- **A Spotify un brano diviso fra due lettori resta due ascolti parziali** (R-15): ogni player manda i suoi.
- **T2, T4, T7, W1, W2** restano annotati, come chiesto. Non toccati: `airpods/`, `ui/player`, il widget, F-4, F-20, l'engine, i testi esistenti.
- Nessuna firma usata da `airpods/` è cambiata. `airPodsForeignDuckActive` ora legge `EngineLevel.duck`, con lo stesso significato. `LibrespotPlayer` ha parametri in più in coda, tutti con un valore di serie.

## Corse

Dalla coda condivisa della VM, Java 21. Nessuna prova saltata.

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
