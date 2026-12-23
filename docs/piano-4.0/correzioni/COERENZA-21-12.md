# Coerenza funzionale: correzioni del 21 dicembre 2026

Ramo `t3/fluidify-coerenza-21-12`, partito da `132f555b`. Corregge le voci di `revisioni/APP-21-12/F.md` assegnate a
questo ramo, più quelle aggiunte dopo da G1 e G3 (G1-01, G1-03, G1-06, G1-11, G1-19, G1-20, G1-22, G1-25, G3-03, G3-04
lato telefono, G3-21). Solo telefono e tablet.

Percorsi: `ui/…`, `data/…`, `playback/…` = `app/src/main/java/dev/lelonio/square/…`; le prove stanno nella stessa
cartella sotto `app/src/test`.

## Le azioni: un elenco solo (F-7, F-8, F-9, F-31, G1-01, G1-03, G1-11, G1-20, miglioramenti 1 e 2)

| | Prima | Adesso |
|---|---|---|
| Brano | tre elenchi scritti a mano, con nomi e voci diverse | uno solo: `ui/components/TrackContextActions.kt` |
| Playlist, album, artista | due elenchi: pressione lunga e tre puntini della pagina | uno solo: `ui/components/CollectionContextActions.kt` |
| «…» in Cerca | un riquadro a parte che non scorreva: in orizzontale si perdevano le voci | lo stesso menu dell'engine della pressione lunga, che scorre |
| Pressione lunga | Libreria e brani | anche Home, risultati di Cerca, ricerche recenti, artisti in Libreria, dischi nella pagina artista |
| «Condividi» e «Copia link» | lo stesso nome per due cose diverse | «Condividi» apre il foglio di Android, «Copia link» copia e lo dice |
| Rinomina ed Elimina | su qualunque cosa della Libreria, e spesso non facevano niente | solo sulle playlist proprie |
| Playlist altrui | «Elimina» | «Togli dalla libreria», con «Annulla» |
| Brano già scaricato con la sua playlist | «Scarica» | «Tieni anche da solo» |

**Per il lavoro sulla grafica.** Il «…» su tutte le righe dei brani si mette con `TrackMenuButton`
(`ui/components/TrackMenuButton.kt`): prende il brano e la stessa lista della pressione lunga
(`trackActions(TrackMenuRequest(brano, …))` in `SquareApp.kt`). Accanto al menu mostra copertina, nome, artisti e data
di uscita, che prima stavano nel riquadro di Cerca. Il vecchio riquadro (`RootTrackMenu`) non c'è più.

Prove: `ui/components/CollectionContextActionsTest`, `ui/search/SearchLongPressTest`, `ui/home/HomeLongPressTest`,
`ui/library/PlaylistAnswersUiTest`.

## Le altre voci

| Voce | Prima | Adesso | Dove | Prova |
|---|---|---|---|---|
| F-1 | La guida presentava la chiave personale come necessaria; «Salta» chiudeva tutto | I due passi dicono «Facoltativo» e hanno «Salta questo passaggio», che porta all'ultima pagina. Indietro torna a dove si era | `ui/onboarding/OnboardingScreen.kt` | `ui/onboarding/OnboardingKeyStepTest` |
| F-3 | «Rimuovi tutti i download» lasciava acceso «Brani che ti piacciono offline»: tornavano tutti | Prima spegne l'interruttore (e ferma anche una sincronizzazione già partita), poi svuota. La conferma lo dice | `download/RemoveAllDownloads.kt` | `download/RemoveAllDownloadsTest` |
| F-4 | «Qualità degli effetti» regolava velocità e tono, che non hanno più comandi | Sezione tolta con tutto il codice di velocità, tono e riverbero, e la libreria Bungee | sotto | `playback/MediaBrowseTreeTrustTest`, `ui/settings/SettingsPagesUiTest` |
| F-5 (solo il segno) | Nel lettore era previsto «Bit-perfect», che non poteva mai comparire | Tolto. La riga nelle impostazioni resta: dice il vero e spiega perché | `ui/player/SoloistBadge.kt`, `soloist/…/SoloistScreens.kt` | `SoloistScreensTest` |
| F-6 | 6 permessi su 12 | L'elenco è quello vero della richiesta, con una frase per ognuno; una nota spiega l'accesso principale | `ui/settings/SettingsScreen.kt` | `ui/settings/SpotifyPermissionsUiTest` |
| F-10 | «Aggiungi alla coda» non diceva niente | «Aggiunto alla coda» quando il servizio conferma tutto il blocco; se non riesce lo dice, senza dare la colpa alla rete | `ui/MainActivity.kt`, `playback/I06PlaybackIngress.kt`, `playback/MediaBrowseTree.kt` | `playback/I06MediaBrowseIngressTest` |
| F-11 | Otto azioni fallivano in silenzio | Ognuna ha un avviso; il link di un brano ha anche «Riprova» | `ui/MainViewModel.kt`, `ui/SquareApp.kt`, `ui/library/PlaylistScreen.kt`, `ui/player/JamSection.kt` | `ui/library/PlaylistAnswersUiTest` (riga senza rete); le altre senza prova |
| F-12 | L'orologio non apriva gli artisti senza chiave | Li legge come il telefono | `wear/WearLibrarySource.kt` | `wear/WearLibraryArtistTest` |
| F-13 | Annullare un nuovo accesso con la chiave cancellava quello buono | Resta in uso quello di prima, se è dello stesso account e della stessa chiave, finché il nuovo non riesce | `auth/WebApiAccount.kt`, `ui/MainViewModel.kt` | `auth/I10WebApiIdentityTest` |
| F-14, G1-06, G3-03, G3-21 | «Esci» accanto a «Riprova», subito e senza chiedere | In Home e Libreria c'è «Impostazioni»; in Impostazioni «Esci» e «Scollega» chiedono e dicono che cosa si perde | `ui/home`, `ui/library`, `ui/settings` | `ui/TransientSettingsEntryTest`, `ui/settings/AskedActionsUiTest`, `SettingsPagesUiTest` |
| G3-04 | «Tieni sull'orologio» spento cancellava subito i brani | Se l'orologio ne ha già, chiede, con il dialogo dei download | `ui/MainViewModel.kt`, `ui/RootMenus.kt` | `ui/settings/AskedActionsUiTest` (la regola) |
| F-15 | Togliere dalla coda e cancellare le ricerche: per sempre | Subito, con «Annulla». Il brano torna al suo posto anche se la coda è andata avanti (limiti sotto, CB-2) | `playback/QueuePutBack.kt`, `ui/search/HistoryRemoval.kt` | `playback/QueuePutBackTest`, `playback/SoloistQueueRoadTest`, `ui/search/SearchHistoryUiTest` |
| F-15, foglio delle playlist | Togliere un brano da «Brani che ti piacciono» si poteva rimediare solo ritrovando la riga | «Rimosso da…» ha «Annulla». Rimesso, il brano è il primo della lista, come fa Spotify | `ui/player/AddToPlaylistSheet.kt` | `ui/library/I09CollectionSearchUiTest` |
| F-16 | Senza rete, «controlla il link» | Il link sbagliato e la rete assente hanno due frasi | `ui/MainViewModel.kt`, `ui/components/FriendsPanel.kt` | `ui/player/DeviceAndJamWordsTest` |
| F-19 | Due sezioni «Qualità audio» con Soloist | La seconda è «Qualità del player di Fluidify» | `ui/settings/SettingsScreen.kt` | senza prova |
| F-20 | Toccando Casuale, dalla notifica spariva Radio | Superata dal lettore: la notifica ha Casuale e Ripeti, senza Radio, e restano quelli | `playback/MediaBrowseTree.kt` | `playback/Lettore2112NotificationTest` |
| F-21 | «Scegli prima una coppia» non portava da nessuna parte | Il messaggio e la riga portano a «Collega AirPods», che è anche nella pagina principale quando le AirPods non rispondono | `ui/airpods/*` | `ui/airpods/AirPodsSetupWayTest` |
| F-22 | «CAST_VIDEO», «AVR» | Computer, Telefono, TV, Altoparlante… | `ui/player/DevicePicker.kt` | `ui/player/DeviceAndJamWordsTest` |
| F-23 | «La barra si ritira» senza effetto sugli schermi larghi | Su quelle finestre lo dice | `ui/settings/GlassSettings.kt` | `SettingsPagesUiTest` |
| F-24 | Dalle statistiche si finiva in cima alle Impostazioni | Si apre la pagina Account, con la cronologia | `ui/settings/SettingsPageRequest.kt` | `SettingsPagesUiTest` |
| F-25 | «Automazioni» diceva «Abilita prima le automazioni» | Dice a che cosa serve | `ui/airpods/AirPodsControlPieces.kt` | `AirPodsSetupWayTest` |
| F-26 | Il riquadro rapido diceva «ANC / Trasparenza» ma gira fra tutte le modalità | Dice la modalità in uso | `airpods/runtime/android/AirPodsComponents.kt` | `AirPodsSetupWayTest` (il nome) |
| F-28 | La luce non diceva quando si spegne | Lo dice nella riga | `ui/settings/SettingsScreen.kt` | `SettingsPagesUiTest` |
| F-32 | Senza Soloist la Jam spariva | Dice che richiede Soloist, solo nelle versioni che lo contengono | `ui/player/JamSection.kt` | `DeviceAndJamWordsTest` |
| F-33 | vedi sotto | | | `ui/ShortcutsTargetTest` |
| F-35, F-36 | Note mancanti o generiche | «Se cambi la durata…», «Vale per i prossimi download», anche per l'orologio | `ui/settings/*` | `SettingsPagesUiTest` |
| F-37 | «Annulla» della notifica nella lingua del telefono | In quella dell'app | `download/DownloadService.kt` | senza prova |
| G3b-06 | In fondo alla guida senza accesso: «Tutto pronto», «Inizia ad ascoltare» | «Manca l'accesso a Spotify», con «Accedi con Spotify»; «Più tardi» esce dalla guida | `ui/onboarding/OnboardingScreen.kt` | `ui/onboarding/OnboardingKeyStepTest` |
| G3b-18 | Con 0 B la nota spiegava che cosa elimina un tasto che non c'è | Nota solo col tasto; gli esiti restano | `ui/settings/SoloistSettings.kt` | `ui/settings/SoloistCacheNoteTest` |

**File del telefono senza account (G3b-06).** Oggi non si ascoltano: senza accesso Home e Libreria mostrano solo la
pagina di accesso, e la riproduzione chiede un account (`MainActivity.playbackOwner`, `AccountLocalDataCoordinator.capture`).
La guida quindi non lo promette. Si esce lo stesso, e l'accesso si ritrova nella Home.

## F-4 nel dettaglio

Prima di togliere ho cercato chi poteva ancora attivare i tre effetti:

- **stato salvato**: `neutraliseOnce()` lo azzerava una volta sola; un cambio fatto dopo restava salvato e veniva
  riapplicato a ogni avvio;
- **orologio**: non li tocca;
- **un comando**: sì. Il lettore offriva ancora «cambia velocità» ai controllori esterni di fiducia. La musica poteva
  restare rallentata, senza niente nell'app per rimediare.

Adesso quel comando non è offerto a nessuno, e i lettori per file del telefono e video rispondono sempre con la
velocità normale. Tolti: la sezione, `EffectQualityStore`, `Stretcher`, `BungeeAudioProcessor`, `PlayerReverb`,
`ReverbTuning`, velocità, tono e riverbero in `AudioEffects` e `AudioOutput`, tre parametri di `LibrespotPlayer`,
`stretch.cpp`, il compito `fetchBungee` e i sorgenti in `native-dsp`. Restano il
karaoke, la luce e il piccolo pezzo nativo delle AirPods. Il permesso `MODIFY_AUDIO_SETTINGS` resta: serve a Soloist
(CB-1).

Quattro controlli in `PlaybackCoherenceTest` e `I04PlaybackIntentRegressionTest` guardavano un avviso che serviva solo al
riverbero: tolti con lui. La prova del tasto Pausa della playlist controlla ora che il tocco arrivi al motore.

## Scelte fatte

- **«Annulla» invece della domanda** quando si può rimettere a posto (coda, ricerche, libreria, seguiti). La domanda
  resta quando si perdono file o dati.
- **Artisti senza «Fissa»**: in Libreria stanno in uno scaffale loro, in ordine di nome.
- **Niente voci a caso**: se l'app non sa ancora se una playlist è tua o salvata, la voce che dipende da quello non c'è.
- **Scarica artista**: se anche un solo album non si legge, non propone più un download incompleto e lo dice.
- **Coda di un altro dispositivo**: i brani partono uno alla volta, in ordine. «Annulla» lì rimette il brano fra quelli
  messi in coda a mano, non al posto esatto, e l'app lo dice: è quello che Spotify permette.
- **Jam**: la frase compare solo nelle versioni che contengono Soloist.

## Dopo la prima revisione (22 dicembre)

| Voce | Adesso | Dove | Prova |
|---|---|---|---|
| CA-1 | «Esci» c'è sempre quando si è dentro, anche con la Libreria non caricata. Se non si è dentro, la pagina d'errore offre «Accedi con Spotify» | `ui/settings/SettingsScreen.kt`, `ui/home`, `ui/library` | `ui/settings/SettingsPagesUiTest`, `ui/TransientSettingsEntryTest` |
| CA-2 | Togliere e aggiungere alla libreria muove solo la riga. «Annulla» la rimette dov'era, anche durante una rilettura lenta, e solo sullo stesso account | `ui/playlist/LibraryKeeping.kt`, `KeptItems.kt`, `PlaylistEdits.kt` | `ui/playlist/LibraryKeepingTest`, `ui/LibraryChangeTest` |
| CA-3, CA-4 | Un elenco non ancora letto non fa dire «Aggiungi». Scollegare la chiave non svuota album e artisti. La pagina e la Libreria hanno lo stesso menu | `ui/components/CollectionContextActions.kt`, `ui/MainViewModel.kt` | `ui/components/CollectionContextActionsTest` |
| CA-5 | Niente «Condividi» sulle raccolte dell'app | `ui/library/PlaylistScreen.kt` | `ui/library/PlaylistAnswersUiTest` |
| CA-6 | «Cancella» le ricerche si scrive quando l'app va dietro | `ui/search/HistoryRemoval.kt` | `ui/search/SearchHistoryUiTest` |
| CA-7 | L'avviso della Libreria chiede la chiave solo se l'elenco non è arrivato. I dispositivi si aggiornano dal motore. L'orologio elenca album e artisti senza chiave | `ui/library/LibraryScreen.kt`, `ui/player/ConnectRefreshState.kt`, `wear/WearLibrarySource.kt` | `ui/library/I09CollectionSearchUiTest`, `ui/player/ConnectRefreshTest`, `wear/WearLibraryArtistTest` |
| CA-8, 9, 10, 13 | Frasi: che cosa si perde uscendo, brano non scaricato, link che non si apre, permessi dell'accesso | `strings_coerenza.xml` | |
| CA-11, CA-12 | Il decoder è una TV. L'avviso AirPods sulla versione non si tocca più | `ui/player/DevicePicker.kt`, `ui/airpods/AirPodsMainPage.kt` | `ui/player/DeviceAndJamWordsTest`, `ui/airpods/AirPodsSetupWayTest` |
| CA-14 | Sotto Android 13 la notifica dei download e i messaggi seguono la lingua dell'app | `SquareApplication.kt`, `download/DownloadService.kt` | `download/DownloadWordsTest` |

## Dopo la seconda revisione (22 dicembre)

| Voce | Adesso | Dove | Prova |
|---|---|---|---|
| CB-1 | Torna `MODIFY_AUDIO_SETTINGS`: senza, Soloist perde l'uscita «bit-perfect» verso i DAC USB e la release non si costruisce | `AndroidManifest.xml` | `ManifestPermissionsTest`, `checkReleaseManifestComponents` |
| CB-2 | «Annulla» nella coda è un comando del servizio: aggiunge e sposta sul lettore vero, e risponde se il brano è al suo posto, altrove, non adesso (con «Riprova») o se la coda è un'altra | `playback/QueuePutBack.kt`, `playback/MediaBrowseTree.kt` | `playback/QueuePutBackTest`, `playback/SoloistQueueRoadTest` |
| CB-3 | Con la lista di Soloist contano i brani presi dal suo canale, non le dieci righe che racconta | `SoloistPlayer.enqueue` | `playback/SoloistQueueRoadTest` |
| CB-4 | «Aggiunti 4 brani su 14», con «Riprova» che riprende dal quinto. L'aggiunta si ferma prima che scada l'attesa | `playback/I06PlaybackIngress.kt`, `ui/MainActivity.kt` | `playback/I06MediaBrowseIngressTest`, `ui/AppNoticesTest` |
| CB-5 | Un accesso riuscito spegne «Sessione scaduta» | `ui/MainViewModel.kt` | senza prova |
| CB-6 | Aperta di nuovo la stessa playlist, «Annulla» non rimette il brano una seconda volta | `playback/QueuePutBack.kt` | `playback/QueuePutBackTest` |
| CB-7 | «Rimuovi tutti i download»: prima si svuotano gli elenchi, poi si spegne l'interruttore, poi si ferma la coda e si cancellano i file | `download/RemoveAllDownloads.kt` | `download/RemoveAllDownloadsTest` |
| CB-8 | «Aggiungi alla coda» risponde anche se l'app va dietro o l'account non è pronto | `playback/I06PlaybackIntents.kt`, `ui/MainActivity.kt` | `playback/I06PlaybackIntentsTest`, `I06MediaBrowseIngressTest` |
| CB-10 | README e pagina della release non parlano più di velocità, tono, riverbero e Bungee | | |
| Soloist che si ricollega | Togliere un brano dice «Non riuscito. Riprova.» | `playback/DisplayedPlaybackQueue.kt` | `playback/PlaybackCoherenceTest` |

## Dopo la revisione dell'unione, interfaccia (23 dicembre)

| Voce | Adesso | Dove | Prova |
|---|---|---|---|
| D-1 | La scheda di un brano condiviso mostra sempre interi i due tasti. Rimpicciolisce la copertina (non sotto i 96 dp), poi scorrono copertina e testi | `ui/components/SharedTrackCard.kt` | `ui/components/SharedTrackCardTest` |
| D-2 | «Riproduci» nel menu della coda fa partire la musica anche dalla pausa. Se il brano non c'è più: «Non riuscito. Riprova.» | `playback/DisplayedPlaybackQueue.kt`, `ui/RootMenus.kt` | `playback/PlaybackCoherenceTest`, `playback/SoloistQueueRoadTest` |
| D-3 | La guida non invita ad accedere chi è già dentro | `ui/onboarding/OnboardingScreen.kt` | `ui/onboarding/OnboardingKeyStepTest` |
| D-4 | Senza rete, toccare nella coda un brano non scaricato dice perché | `ui/components/TrackRow.kt` | `ui/player/Lettore2112PlayerTest` |
| D-5 | Più voci tolte dalla Libreria tornano ognuna al suo posto, in qualunque ordine si annulli | `ui/playlist/RowOrder.kt` | `ui/playlist/LibraryKeepingTest` |
| D-7 | Una pagina coperta sa che cosa si è aggiunto o tolto da quella sopra | `ui/navigation/PlaylistEntries.kt`, `ui/playlist/LibraryKeeping.kt` | `ui/playlist/LibraryKeepingTest` |
| D-8 | «Aggiorna» nei dispositivi dice quando non è riuscito | `ui/player/ConnectRefreshState.kt` | `ui/player/ConnectRefreshTest` |
| D-9 | Sotto Android 13 seguono la lingua dell'app anche «Aggiungi tutto…», «Brani che ti piacciono» e «Brani scaricati» | `SquareApplication.kt`, `backend/SpotifyBackend.kt`, `data/DownloadStore.kt` | `download/DownloadWordsTest` |
| D-10 | «Ultima uscita» ha la pressione lunga degli altri dischi | `ui/library/PlaylistScreen.kt` | `ui/library/PlaylistAnswersUiTest` |
| D-11 | Una playlist appena eliminata non offre più «Rinomina» ed «Elimina» | `ui/components/CollectionContextActions.kt` | `ui/components/CollectionContextActionsTest` |
| D-12 | Il menu di una riga della coda si costruisce quando si apre | `ui/components/TrackRow.kt`, `ui/player/PlayerPanel.kt` | `playback/PlaybackCoherenceTest` |

## Dopo la revisione dell'unione, suono (23 dicembre)

| Voce | Adesso | Dove | Prova |
|---|---|---|---|
| C-2 | Se togliere il brano non era riuscito e la riga è tornata da sola, «Annulla» non ne aggiunge un secondo | `playback/QueuePutBack.kt` | `playback/QueuePutBackTest`, `playback/SoloistQueueRoadTest` |
| C-3 | Un brano appena aggiunto, tolto e subito rimesso c'è una volta sola, anche per Soloist, e si sente | `soloist/…/SoloistPlayer.kt` | `playback/SoloistQueueRoadTest` |
| C-4 | Orologio: se si perde una pagina di album o artisti resta l'elenco che c'è sul polso | `data/Gateway.kt`, `wear/WearLibrarySource.kt` | `data/GatewayLibraryTest`, `wear/WearLibraryArtistTest` |
| C-5 | «Riproduci» nel menu della coda cerca il brano dov'è adesso. Se non c'è più, o non si sa quale delle due copie, lo dice | `playback/DisplayedPlaybackQueue.kt` | `playback/PlaybackCoherenceTest` |
| Prove che mancavano | Account e altro dispositivo in «Annulla», file e video a velocità normale, accesso abbandonato che risponde tardi, 200 righe dell'orologio, 5 secondi per aggiungere a una playlist di Soloist | | `QueuePutBackTest`, `I06MediaBrowseIngressTest`, `AirPodsFocusAndPinnedSinkTest`, `I10WebApiIdentityTest`, `WearLibraryArtistTest`, `SoloistQueueRoadTest` |

- **C-1** (un brano in coda che si ripete per sempre con Soloist) è della base: lo corregge l'autore della riproduzione in
  `SoloistQueuePlan.kt`. Senza quella correzione, C-3 è chiuso solo quando Spotify mostra il brano con qualche ritardo.
  Con il rimedio di C-1, in una copia, ha retto in tutti i 24 casi provati.
- **Resta:** «Tolto dalla coda» viene detto prima di sapere se Soloist o l'altro dispositivo l'hanno tolto davvero.

**Limite di «Annulla» nella Libreria (D-6).** Spotify rimette in cima la playlist ripresa. Il posto di prima dura fino alla
rilettura successiva, con l'ordine «Ordine di Spotify».

**Limiti di «Annulla» nella coda.**

- **Soloist che suona una playlist o un album come tale**: tiene il suo ordine e rifiuta lo spostamento. Il brano torna
  fra quelli messi in coda a mano, e l'app dice «è di nuovo in coda, ma non dov'era».
- **Casuale acceso** (CB-9): il brano torna al suo posto, ma spegnendo Casuale si trova in fondo alla playlist.

## L'unione col ramo principale (22 dicembre)

Portato dentro `t3/fluidify-4` con orologio, AirPods, riproduzione e lettore: conflitti in dodici file. Poi la base
definitiva (`76386b12`), con gli ultimi giri di lettore e riproduzione: due conflitti, `PlaybackService` e
`LibrespotPlayer`.

- **Vale la base** per la musica su un altro dispositivo, il widget, la pausa detta dal lettore quando il motore tace e la
  ripartenza di Soloist.
- **Vale questo ramo** per la rimozione di velocità, tono, riverbero e qualità, «Annulla» nella coda e il conteggio vero
  di «Aggiungi alla coda».
- **Aggiungere alla coda mentre Soloist si ricollega.** Con la lista dell'app il brano c'è subito e l'app dice
  «Aggiunto»; Soloist lo riceve al ritorno, una volta sola. Con la lista di Soloist si aspetta il ritorno per 4,5 secondi:
  dopo, l'app dice che non è riuscito, e il brano non parte più tardi per conto suo.
- **Orologio.** Tolto il costruttore provvisorio di `LibrespotPlayer`. La presenza della rete è quella dell'orologio
  (`app.standalone.network.route`): su un Wi-Fi chiesto apposta, un brano non caricato si richiede subito, e se
  proprio non arriva si passa al successivo. Prova: `aSongThatWillNotLoadIsLeftForTheNextOverAWifiOfTheWatchsOwn`.
- **Menu nella coda (F-9).** La pressione lunga su un brano della coda apre lo stesso menu di ogni lista, nel lettore e nel
  pannello del tablet. «Riproduci» va a quella riga, senza sostituire la coda. «Vai all'album» e «Vai all'artista»
  chiudono prima il lettore. La riga non ha «…»: in fondo ci sono già la X e la maniglia.

## Lasciato ad altri

- **Testi esistenti da correggere** (ramo dei testi): `soloist_effects_off` parla ancora di velocità, tono e riverbero.
  Senza più uso: `effect_quality*`, `needs_your_app`, `soloist_badge_bit_perfect`.
- **«Condividi» nella barra di «File del telefono»**: è nella testata di `PlaylistScreen.kt`, che verrà rifatta.

## Da guardare sul telefono

1. «…» e pressione lunga su un brano in Cerca, anche col telefono in orizzontale: stesse voci, tutte raggiungibili, e la
   scheda del brano accanto al menu.
2. Pressione lunga su ogni tipo di tessera della Home: la tessera si solleva intera, senza tagliare gli angoli.
3. Playlist altrui: «Togli dalla libreria», poi «Annulla».
4. Aggiungere alla coda un brano, un album intero, e un album con la musica su un altro dispositivo.
5. Togliere un brano dalla coda, lasciar finire quello in corso, poi «Annulla».
6. Musica Spotify, file del telefono e video: suono normale dopo la rimozione di F-4, con pausa, salto e karaoke.
7. Notifica: dopo l'unione col lettore, Casuale e Ripeti (scelta di Alessio), anche dopo averli toccati.
   Con un DAC USB e Soloist, un brano a 44,1 kHz: il DAC deve segnare 44,1.
8. Scollegare e ricollegare la chiave, annullando a metà.
9. Coda, nel lettore e nel pannello del tablet: pressione lunga su un brano, «Vai all'album», «Aggiungi a una playlist»
   (il foglio deve stare sopra il lettore) e «Riproduci».
10. Foglio delle playlist: togliere un brano dai preferiti, poi «Annulla».
    Scheda di un brano condiviso, con un titolo lungo e anche sul tablet: si vedono tutti e due i tasti. In pausa: coda,
    pressione lunga, «Riproduci».
11. Riquadro rapido AirPods: il nome della modalità cambia dopo il tocco.
12. Guida iniziale senza accesso, in chiaro e in scuro.

## Le corse

Tutte dalla coda condivisa della VM, il 21 e 22 dicembre.

| Corsa | Esito |
|---|---|
| Interfaccia (`ui.*`) | 1285 prove, 6 cadute, tutte in `SettingsPagesUiTest`: la prova guardava la pagina coperta |
| Riproduzione e AirPods, più `SettingsPagesUiTest` corretta | 1567 prove, tutte passate |
| Dati, accesso, download, orologio lato telefono, widget e resto | 626 prove, tutte passate |
| **Totale senza doppioni** | **3472 prove, nessuna caduta aperta** |
| Pezzo nativo delle AirPods, compilazione dell'orologio, release ridotta con R8 | riuscita |
| Riproduzione, AirPods, dati e Impostazioni, ripetute dopo l'ultima modifica al lettore | 1859 prove, tutte passate |
| Rossa, in una copia a parte | 185 prove, 41 cadute, come doveva |
| Dopo la prima revisione: classi nuove o toccate | 96 prove, 2 cadute per errore della prova; corrette, 9 passate su 9 |
| Dopo la seconda revisione: classi nuove o toccate, `:wear`, `checkReleaseManifestComponents` | 320 prove, 1 caduta per errore della prova; corretta, 35 passate su 35 nelle due classi cambiate |
| Dopo l'unione (`e98a5677`): tutto `:app` in tre gruppi, `:core`, `:soloist`, `:wear`, `:wear-protocol` | 4994 prove, tutte passate |
| Lo stesso codice con Soloist nella versione: `:soloist` e le prove di Soloist in `:app` | 688 prove, tutte passate |
| Con la base definitiva: riproduzione e AirPods | 1996 prove, tutte passate |
| Con la base definitiva: `ui/player`, orologio lato telefono, `:core`, `:soloist`, `:wear` | 1161 prove, tutte passate |
| Con la base definitiva e Soloist nella versione | 691 prove, tutte passate |
| Sequenze a caso, numeri mai usati | 1400: 500 con Soloist, 200 con un PC, 400 sul solo integrato, 300 sull'integrato con un PC. **Una caduta**, che c'è anche nella base |
| Rossa delle due revisioni e dell'unione, in una copia a parte | 48 prove cadute, come dovevano |
| Dopo le revisioni dell'unione (D-*, C-*): tutto `:app` in tre gruppi | 4175 prove, tutte passate |
| Lo stesso codice: `:soloist` | 317 prove, tutte passate |
| Dopo l'ultima unione (`aeeab408`): riproduzione, `ui/player`, widget | 1264 prove, tutte passate |
| Rossa di D-* e C-*, in una copia a parte | 27 prove cadute, come dovevano |

`checkReleaseManifestComponents` è passato in tutte le corse dopo l'unione, tranne in quella rossa (dove è caduto, come
doveva) e nelle sequenze a caso, dove non c'era. `:wear-protocol` non è stato rifatto con la base definitiva: non è cambiato.

**La sequenza che cade.** `pcAndLibrespot(60009)`: «a touch of the button did nothing». Un PC ha avviato qui un brano che non
si è caricato. Dopo una pausa si preme Play, e subito dopo la rete non porta più niente: il tasto resta su Play. **Non viene
dall'unione**: sul codice della base (`76386b12`) cade allo stesso modo, cinque volte su cinque. È della riproduzione, e qui
non l'ho toccata.

**La corsa rossa.** Quasi tutte le prove nuove usano funzioni che prima non c'erano, quindi non si potevano eseguire sul
codice di partenza. Ho rimesso il comportamento di prima sotto le funzioni nuove, una modifica per voce, e ho controllato
che cadessero. Non sono state viste cadere per conto loro: le note di F-23, F-28, F-35 e F-36 (nella corsa rossa la pagina
non si apriva proprio, per F-24), il menu in orizzontale di G1-01, il nome del riquadro di F-26, le frasi degli errori di
F-10 e la prova di F-33.

**La seconda corsa rossa.** Stesso metodo, per le due revisioni e per i commit dopo l'unione. La prima volta è stata fermata
dal limite di tempo: una mia prova, senza risposta, aspettava per sempre. Ora in quel caso cade. Ha anche mostrato che la prova
di `networkPresent` mancava dal file: l'ho scritta, e senza `networkPresent` cade.

- **Passa anche senza la correzione** `aSongOfTheListGoesBackToItsPlace`: con il lettore integrato il brano va già al posto
  giusto. La correzione la provano quella col brano messo in coda a mano e quella con Soloist.
- **Non viste cadere** le prove che controllano soltanto che un caso già giusto resti giusto: per esempio il messaggio di
  un'aggiunta riuscita, o nessun «Esci» per chi non è dentro.
- **D-* e C-*:** 24 difetti rimessi insieme, poi due di C-5 uno alla volta perché un altro li copriva: ognuno fa cadere la
  sua prova. `:core`, `:wear` e `:wear-protocol` non sono cambiati dopo la corsa precedente.
- **Senza prova propria:** CB-5, gli avvisi in `MainActivity` (CB-4, CB-8), il collegamento di CA-2 in `MainViewModel` e
  quello del menu della coda in `SquareApp`. Del menu sono provate la riga, la richiesta e che la musica parta. In D-9 non è
  provato il nome «Brani che ti piacciono».

**F-33.** La correzione era già nel ramo di partenza (`3386126f`). Controllato nel manifest unito e nelle risorse finali:
debug e dev sono `dev.pampa.fluidify.e4` e le tre scorciatoie puntano lì; release è `dev.pampa.fluidify` e punta a sé
stessa. Ho aggiunto solo la prova. Se sul telefono una versione di prova apre ancora il Fluidify vero, è un APK più
vecchio di quel commit.
