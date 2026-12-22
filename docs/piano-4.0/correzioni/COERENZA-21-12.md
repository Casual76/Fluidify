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
| Playlist altrui | «Elimina» | «Rimuovi dalla libreria», con «Annulla» |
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
| F-6 | 6 permessi su 12 | L'elenco è quello vero della richiesta, con una frase per ognuno; una nota spiega l'accesso principale | `ui/settings/SettingsScreen.kt` | `ui/settings/SpotifyPermissionsUiTest` |
| F-10 | «Aggiungi alla coda» non diceva niente | «Aggiunto alla coda» quando il servizio conferma tutto il blocco; se non riesce lo dice, senza dare la colpa alla rete | `ui/MainActivity.kt`, `playback/I06PlaybackIngress.kt`, `playback/MediaBrowseTree.kt` | `playback/I06MediaBrowseIngressTest` |
| F-11 | Otto azioni fallivano in silenzio | Ognuna ha un avviso; il link di un brano ha anche «Riprova» | `ui/MainViewModel.kt`, `ui/SquareApp.kt`, `ui/library/PlaylistScreen.kt`, `ui/player/JamSection.kt` | `ui/library/PlaylistAnswersUiTest` (riga senza rete); le altre senza prova |
| F-12 | L'orologio non apriva gli artisti senza chiave | Li legge come il telefono | `wear/WearLibrarySource.kt` | `wear/WearLibraryArtistTest` |
| F-13 | Annullare un nuovo accesso con la chiave cancellava quello buono | Resta in uso quello di prima, se è dello stesso account e della stessa chiave, finché il nuovo non riesce | `auth/WebApiAccount.kt`, `ui/MainViewModel.kt` | `auth/I10WebApiIdentityTest` |
| F-14, G1-06, G3-03, G3-21 | «Esci» accanto a «Riprova», subito e senza chiedere | In Home e Libreria c'è «Impostazioni»; in Impostazioni «Esci» e «Scollega» chiedono e dicono che cosa si perde | `ui/home`, `ui/library`, `ui/settings` | `ui/TransientSettingsEntryTest`, `ui/settings/AskedActionsUiTest`, `SettingsPagesUiTest` |
| G3-04 | «Tieni sull'orologio» spento cancellava subito i brani | Se l'orologio ne ha già, chiede, con il dialogo dei download | `ui/MainViewModel.kt`, `ui/RootMenus.kt` | `ui/settings/AskedActionsUiTest` (la regola) |
| F-15 | Togliere dalla coda e cancellare le ricerche: per sempre | Subito, con «Annulla». Il brano torna al suo posto anche se la coda è andata avanti | `playback/DisplayedPlaybackQueue.kt`, `ui/search/HistoryRemoval.kt` | `playback/PlaybackCoherenceTest`, `ui/search/SearchHistoryUiTest` |
| F-16 | Senza rete, «controlla il link» | Il link sbagliato e la rete assente hanno due frasi | `ui/MainViewModel.kt`, `ui/components/FriendsPanel.kt` | `ui/player/DeviceAndJamWordsTest` |
| F-19 | Due sezioni «Qualità audio» con Soloist | La seconda è «Qualità del player di Fluidify» | `ui/settings/SettingsScreen.kt` | senza prova |
| F-20 | Toccando Casuale, dalla notifica spariva Radio | Ogni comando ridisegna i tasti giusti per chi li mostra | `playback/MediaBrowseTree.kt` | `playback/MediaBrowseTreeTrustTest` |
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
`ReverbTuning`, velocità, tono e riverbero in `AudioEffects` e `AudioOutput`, tre parametri di `LibrespotPlayer`, il
permesso `MODIFY_AUDIO_SETTINGS`, `stretch.cpp`, il compito `fetchBungee` e i sorgenti in `native-dsp`. Restano il
karaoke, la luce e il piccolo pezzo nativo delle AirPods.

Quattro controlli in `PlaybackCoherenceTest` e `I04PlaybackIntentRegressionTest` guardavano un avviso che serviva solo al
riverbero: tolti con lui. Le stesse prove controllano ancora che la musica si fermi e riparta.

## Scelte fatte

- **«Annulla» invece della domanda** quando si può rimettere a posto (coda, ricerche, libreria, seguiti). La domanda
  resta quando si perdono file o dati.
- **Artisti senza «Fissa»**: in Libreria stanno in uno scaffale loro, in ordine di nome.
- **Niente voci a caso**: se l'app non sa ancora se una playlist è tua o salvata, la voce che dipende da quello non c'è.
- **Scarica artista**: se anche un solo album non si legge, non propone più un download incompleto e lo dice.
- **Coda di un altro dispositivo**: i brani partono uno alla volta, in ordine. «Annulla» lì rimette il brano come
  prossimo, non al posto esatto: è quello che Spotify permette.
- **Jam**: la frase compare solo nelle versioni che contengono Soloist.

## Lasciato ad altri

- **Orologio**: `WatchPlaybackService` costruisce ancora `LibrespotPlayer` con tre funzioni vuote, per velocità e
  riverbero. Il modulo `wear` non era da toccare, quindi `LibrespotPlayer` accetta anche quella forma: si toglie alla
  prossima modifica dell'orologio.
- **F-5** (segno «Bit-perfect» del lettore) e **F-15 nel foglio delle playlist** («Annulla» quando si toglie un preferito):
  sono in `ui/player`, dove lavora il ramo `t3/fluidify-lettore-21-12`. Lì resta anche `PlayerState.pitch`, che non
  serve più a niente.
- **Testi esistenti da correggere** (ramo dei testi): `soloist_effects_off` parla ancora di velocità, tono e riverbero.
  Senza più uso: le stringhe `effect_quality*`.
- **«Condividi» nella barra di «File del telefono»**: è nella testata di `PlaylistScreen.kt`, che verrà rifatta.

## Da guardare sul telefono

1. «…» e pressione lunga su un brano in Cerca, anche col telefono in orizzontale: stesse voci, tutte raggiungibili, e la
   scheda del brano accanto al menu.
2. Pressione lunga su ogni tipo di tessera della Home: la tessera si solleva intera, senza tagliare gli angoli.
3. Playlist altrui: «Rimuovi dalla libreria», poi «Annulla».
4. Aggiungere alla coda un brano, un album intero, e un album con la musica su un altro dispositivo.
5. Togliere un brano dalla coda, lasciar finire quello in corso, poi «Annulla».
6. Musica Spotify, file del telefono e video: suono normale dopo la rimozione di F-4, con pausa, salto e karaoke.
7. Notifica: toccare Casuale, il tasto Radio resta.
8. Scollegare e ricollegare la chiave, annullando a metà.
9. Riquadro rapido AirPods: il nome della modalità cambia dopo il tocco.
10. Guida iniziale senza accesso, in chiaro e in scuro.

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

**La corsa rossa.** Quasi tutte le prove nuove usano funzioni che prima non c'erano, quindi non si potevano eseguire sul
codice di partenza. Ho rimesso il comportamento di prima sotto le funzioni nuove, una modifica per voce, e ho controllato
che cadessero. Non sono state viste cadere per conto loro: le note di F-23, F-28, F-35 e F-36 (nella corsa rossa la pagina
non si apriva proprio, per F-24), il menu in orizzontale di G1-01, il nome del riquadro di F-26, le frasi degli errori di
F-10 e la prova di F-33.

**F-33.** La correzione era già nel ramo di partenza (`3386126f`). Controllato nel manifest unito e nelle risorse finali:
debug e dev sono `dev.pampa.fluidify.e4` e le tre scorciatoie puntano lì; release è `dev.pampa.fluidify` e punta a sé
stessa. Ho aggiunto solo la prova. Se sul telefono una versione di prova apre ancora il Fluidify vero, è un APK più
vecchio di quel commit.
