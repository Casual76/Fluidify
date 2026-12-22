# Area F — Coerenza funzionale di Fluidify

Revisione in sola lettura del 21/12/2026 su `f0cbd91d`. Niente Gradle, niente telefono: tutto viene dalla lettura del codice.

Percorsi abbreviati:
- `ui/…`, `data/…`, `playback/…` = `app/src/main/java/dev/lelonio/square/…`
- `wear/…` = `wear/src/main/java/dev/pampa/fluidify/wear/…`
- `soloist/…` = `soloist/src/main/java/dev/lelonio/square/playback/soloist/…`

## Le cose più importanti

1. **La guida iniziale chiede una chiave personale per un motivo che non è più vero** (F-1). Dice che ricerca e consigli ne hanno bisogno. Oggi ricerca, home, pagine artista e modifica delle playlist funzionano senza. Anche l'avviso «Sessione scaduta» dice il falso.
2. **«Rilevamento automatico delle orecchie» promette la pausa ma di serie non la fa** (F-2). Serve un altro interruttore, spento, e la riga non lo dice.
3. **«Rimuovi tutti i download» non basta** se è acceso «Brani che ti piacciono offline»: vengono riscaricati al prossimo avvio (F-3).
4. **Due voci non fanno quello che dicono.** «Qualità degli effetti» regola velocità e tono, che non ci sono più (F-4). «Bit-perfect» non può mai diventare «Sì» (F-5).
5. **«Permessi richiesti» ne mostra 6 su 12** (F-6).
6. **La stessa azione cambia da un posto all'altro.** «Copia link» a volte copia e a volte condivide (F-8). «Scarica» manca nel foglio del brano (F-9). Rinomina ed Elimina compaiono sulle playlist degli altri (F-7).
7. **Molte azioni non danno risposta.** Aggiungere alla coda non dice niente, né se riesce né se fallisce (F-10). Altri otto casi falliscono in silenzio (F-11).
8. **L'orologio non apre gli artisti senza chiave, il telefono sì** (F-12).
9. **Parole**: le pagine AirPods e le statistiche parlano ancora da sviluppatori («gate», «intento locale», «osservazioni»). Sotto ci sono i testi pronti EN e IT.
10. **Pulizia**: circa 95 testi mai usati nel telefono e 11 nell'orologio. Le altre sei lingue sono a posto, salvo una chiave dell'orologio.

---

## Difetti

### Gravità alta

**F-1 · alta · certo** — `ui/onboarding/OnboardingScreen.kt:311-312, 373, 259, 394`; `ui/MainViewModel.kt:250-262, 1352-1359, 1507-1517`; `backend/SpotifyBackend.kt:89-132, 302-311`

La guida dice: «La ricerca e i consigli passano dalle API di Spotify, che vanno usate con una chiave personale». Chi installa l'app passa minuti sul sito per sviluppatori di Spotify, convinto che senza non si cerchi. Il codice dice il contrario: ricerca, home, artista e playlist passano dalla sessione dell'app. La chiave serve ancora per album salvati, artisti seguiti e importazione degli ascolti recenti. Per il resto è una riserva.

Altri testi con errori della stessa guida:
- `onboarding_paste_done`, `web_api_expired_body` («per riavere ricerca e home») e `wf_i10_web_api_explainer` («per pagine artista») ripetono l'errore.
- `onboarding_welcome_3` promette «Due passaggi», ma la guida ne conta 5.
- `onboarding_done_2` mette coda ed effetti «nella barra sotto la copertina», dove non sono.

*Rimedio*: testi nuovi (tabella Parole) e passo della chiave presentato come facoltativo.
*Ho cercato di smentirlo*: si può andare avanti senza chiave, ma il testo fa credere il contrario. «Salta» chiude tutta la guida, non solo quel passo.

**F-2 · alta · certo** — `ui/airpods/AirPodsMainToggle.kt:22-45`; `ui/airpods/AirPodsMainPage.kt:328-352`; `airpods/runtime/storage/AirPodsRuntimeData.kt:42-52`; `airpods/runtime/automation/AirPodsAutomationCoordinator.kt:346`; `airpods/runtime/media/MediaRuntimeCore.kt:112, 158-162`

La riga dice «Mette in pausa l'audio quando le togli e riprende quando le rimetti». La accendi, togli le AirPods e la musica continua. Il codice esce se «Automazioni» è spento, e di serie lo è. Con le automazioni accese ma Fluidify non in primo piano serve anche «in background», spento di serie. La riga gemella «Rilevamento conversazione» mostra il motivo e si blocca; questa no.

*Rimedio*: come per la conversazione, mostrare il motivo e portare all'interruttore. Meglio ancora, chiedere all'accensione «Attivare anche le automazioni, anche con l'app chiusa?».
*Ho cercato di smentirlo*: nessun punto dell'app accende le automazioni al posto dell'utente, e un commento dice che è voluto. È voluto il blocco, non il silenzio.

**F-3 · alta · certo** — `ui/settings/SettingsScreen.kt:1165-1192`; `data/DownloadStore.kt:748-757`; `ui/MainViewModel.kt:3494-3511, 3582-3610`

Con «Brani che ti piacciono offline» acceso, premi «Rimuovi tutti i download» e lo spazio si libera. Al prossimo avvio con la rete l'app li riscarica tutti. `clearAll` toglie i file ma lascia acceso l'interruttore, e la sincronizzazione ricrea la raccolta (`allowCreate = true`).

*Rimedio*: spegnere l'interruttore insieme alla rimozione e dirlo nella conferma. Prova da aggiungere:
```kotlin
@Test fun clearingAllDownloadsAlsoStopsLikedSongsSync() = runTest {
    settings.setDownloadLikedSongs(true)
    removeAllDownloads()                 // la stessa funzione usata dal dialogo
    assertFalse(settings.downloadLikedSongs.value)
    viewModel.resumeDownloads(); advanceUntilIdle()
    assertTrue(downloads.owners.value.isEmpty())
}
```

### Gravità media

**F-4 · media · certo** — `ui/settings/SettingsScreen.kt:491-493, 828-845`; `playback/AudioOutput.kt:145, 537-566`
«Qualità degli effetti» (Fedele / Leggera) sceglie come allungare il suono quando cambiano velocità o tono. I comandi di velocità, tono e riverbero non ci sono più; l'unico effetto rimasto, il karaoke, non cambia. Chi sceglie «Leggera» per la batteria non ottiene niente.
Stessa origine: `soloist_effects_off` promette che «Velocità, tono, riverbero… tornano attivi» (`SettingsScreen.kt:987`, `ui/player/SoloistBadge.kt:96`).
*Rimedio*: togliere la sezione e correggere il testo.

**F-5 · media · certo** — `soloist/Soloist.kt:51` (`normalize` sempre vero); `ui/settings/SoloistSettings.kt:119-126, 305-309`; `soloist/SoloistScreens.kt:213-224`
La pagina di Soloist ha la riga «Bit-perfect: No, la normalizzazione è accesa». Non può mai diventare «Sì» e non c'è niente da cambiare. Nemmeno il badge «Bit-perfect» del lettore può comparire. La normalizzazione fissa è una scelta di Alessio e non la riapro: è la riga a non servire più.
*Rimedio*: togliere riga e badge.

**F-6 · media · certo** — `ui/settings/SettingsScreen.kt:1327-1335`; `auth/SpotifyOAuth.kt:103-133`
La pagina «Permessi richiesti» elenca 6 permessi, l'accesso con la chiave ne chiede 12. Mancano: leggere e cambiare gli artisti seguiti, leggere e cambiare brani e album salvati, leggere le playlist private e quelle in collaborazione. L'accesso principale ne chiede altri (anche email e dati dell'account) che non sono detti da nessuna parte (`SpotifyOAuth.kt:67-92`).
*Rimedio*: costruire l'elenco da `WEB_API_SCOPES`, con una prova che fallisca se un permesso non ha testo. Aggiungere una riga sull'accesso principale.

**F-7 · media · certo** — `ui/SquareApp.kt:1583-1633` contro `:1918` e `:3672-3674`; testo `delete_playlist_message`
In Libreria la pressione lunga offre «Rinomina» ed «Elimina» su ogni playlist, anche su quelle di altri che segui. Rinominare non può riuscire. Eliminare la toglie solo dalla tua Libreria, ma l'avviso dice «sparirà da ogni dispositivo… non si può tornare indietro»: per una playlist altrui basta seguirla di nuovo. Nella pagina della playlist il controllo c'è (`mine == true`).
*Rimedio*: usare la stessa regola; per le playlist altrui un'unica voce «Togli dalla Libreria».
Collegato: il foglio `RootPlaylistMenu` (`ui/RootMenus.kt:224-258`) ha lo stesso difetto, ma non si apre più: `onPlaylistMenu` in `ui/library/LibraryScreen.kt:186` non è mai usato. È codice da togliere.

**F-8 · media · certo** — `ui/SquareApp.kt:827, 1591-1607, 1730, 1836-1846, 1944-1959`; `ui/library/PlaylistScreen.kt:1092, 1106`; contro `ui/components/TrackContextActions.kt:75`, `ui/RootMenus.kt:335`
«Copia link» su playlist, album e artista apre il foglio di condivisione di Android e non copia. Sul brano copia davvero.
*Rimedio*: chiamarlo «Condividi» dove si condivide, e offrire «Condividi» anche per il brano. Prima di Android 13 il sistema non mostra nulla quando si copia: lì serve l'avviso «Link copiato».

**F-9 · media · certo** — `ui/RootMenus.kt:309-346` contro `ui/components/TrackContextActions.kt:69-73`
Lo stesso brano ha due menu diversi. Con la pressione lunga c'è «Scarica», nel foglio no; nel foglio c'è «Riproduci».
*Rimedio*: una sola lista di azioni per entrambi, nello stesso ordine.

**F-10 · media · certo** — `ui/MainActivity.kt:626-668`
«Aggiungi alla coda» e lo scorrimento della riga non mostrano nessun avviso, né se va bene né se va male. Solo Wrapped conferma. Il testo «Aggiunto alla coda» (`wf_root_queue_added`) esiste ed è inutilizzato, come quello di errore.
*Rimedio*: usare per tutti la strada confermata di Wrapped e i due testi già pronti.

**F-11 · media · certo** — azioni che falliscono in silenzio

| azione | dove | che cosa si vede |
|---|---|---|
| Salva album o playlist | `ui/MainViewModel.kt:2563-2586` | il segno torna indietro da solo |
| Segui artista | `ui/MainViewModel.kt:4254-4280` | come sopra |
| Scarica una raccolta non ancora caricata tutta | `ui/MainViewModel.kt:3293` | niente |
| Scarica artista, se la ricerca degli album fallisce | `ui/MainViewModel.kt:3422` | niente |
| Elimina cronologia | `ui/settings/SettingsScreen.kt:1439` | niente |
| Link di un brano che non si riesce ad aprire | `ui/SquareApp.kt:1186-1188` | niente |
| Avvia o entra in una Jam senza dispositivo pronto | `ui/player/JamSection.kt:104, 110-111` | il tocco non fa nulla |
| Brano non disponibile senza rete | `ui/library/PlaylistScreen.kt:2070` | il tocco non fa nulla |

*Rimedio*: un avviso comune «Non riuscito. Controlla la rete e riprova.», o la frase del caso.

**F-12 · media · certo** — `app/src/main/java/dev/lelonio/square/wear/WearLibrarySource.kt:275-278` contro `ui/MainViewModel.kt:1346-1359`
Senza chiave personale il telefono apre la pagina artista; l'orologio risponde «Collega la tua applicazione nelle impostazioni». Il controllo dell'orologio è rimasto quello vecchio.
*Rimedio*: leggere i brani principali come fa il telefono. Per Album e Artisti in Libreria (`:210, :226`) la chiave serve ancora, ma il testo deve dire «sul telefono».

**F-13 · media · certo** — `ui/MainViewModel.kt:1397-1403, 1455-1470`; `auth/WebApiAccount.kt:71-80`
Hai la chiave collegata, tocchi «Concedi i permessi mancanti» e poi chiudi il browser: la chiave che funzionava è scollegata. Nel codice è voluto («a failed regrant must not leave an older grant presented as connected»). L'utente però non lo sa, e perde qualcosa solo per aver annullato.
*Rimedio*: tenere la vecchia autorizzazione finché la nuova non riesce; in alternativa dirlo prima.

**F-14 · media · certo** — `ui/settings/SettingsScreen.kt:684, 420`; `ui/home/HomeScreen.kt:263`; `ui/library/LibraryScreen.kt:273`; `ui/MainViewModel.kt:1998-2057`
«Esci» esce subito, senza chiedere, in tre posti; anche «Scollega» della Web API. Altre azioni meno pesanti chiedono conferma.
*Rimedio*: un avviso che dica che cosa resta (i download) e che cosa si perde.

**F-15 · media · certo** — azioni distruttive con regole diverse

| azione | conferma | annulla |
|---|---|---|
| Rimuovi download di una raccolta (`ui/RootMenus.kt:411-427`) | sì | no |
| Rimuovi download di un brano (`ui/SquareApp.kt:1096`) | no | no |
| «Tieni sull'orologio» spento: cancella i file (`wear/ui/browse/ContextScreen.kt:96-112`) | no | no |
| Togli una ricerca | no | sì |
| Cancella tutte le ricerche (`ui/search/SearchScreen.kt:511`) | no | no |
| Togli dalla coda (`ui/player/PlayerPanel.kt:576`) | no | no |
| Togli dai preferiti, orologio | sì | no |
| Togli dai preferiti, telefono | no | no |
| Dimentica AirPods | sì | no |

*Rimedio*: una regola sola. Se si può rimettere a posto: subito, con «Annulla». Se si perdono file o dati: conferma.

**F-16 · media · certo** — `ui/MainViewModel.kt:1588-1601`; testo `add_friend_failed`
Se la rete cade mentre aggiungi un amico, l'app dice «Quel link non porta a un profilo» e fa controllare un link giusto. Senza rete il tocco non fa nulla.
*Rimedio*: due errori distinti.

**F-17 · media · certo** — `ui/MainViewModel.kt:548-552`; testi `needs_your_app`, `add_failed_permission`
«Serve la tua applicazione Spotify: configurala in Cerca»: in Cerca non c'è più, sta in Impostazioni → Account. Anche «Impostazioni → Web API» non è un percorso che esiste.
*Rimedio*: i due testi nuovi nella tabella Parole.

**F-18 · media · certo** — `playback/PlaybackService.kt:2589-2611`; testo `offline_banner_slow`
Con rete lenta e qualità Automatica l'app usa solo i download e scrive «Offline — la connessione è peggiore dei tuoi download». La rete però c'è. Se il brano non è scaricato, non si capisce perché non parta né come uscirne.
*Rimedio*: testo nuovo sotto; dire che si esce scegliendo una qualità fissa.

**F-19 · media · certo** — `ui/settings/SettingsScreen.kt:444-451, 1014-1040`
Con Soloist acceso restano «Qualità audio» e «Qualità Soloist», una dopo l'altra. La prima vale solo per il player integrato e non lo dice. Chi la cambia mentre suona Soloist non sente differenza.
*Rimedio*: titolo «Qualità del player di Fluidify» quando Soloist è acceso.

**F-20 · media · probabile** — `playback/MediaBrowseTree.kt:328` contro `playback/PlaybackService.kt:494-511`
La notifica ha Casuale e Radio. Dopo aver premuto Casuale, Radio può diventare Ripeti: la riga 328 rimanda a tutti la stessa coppia di tasti, proprio quello che il commento dell'altro file dice di evitare. Da vedere sul telefono.
*Rimedio*: ridisegnare per ogni controllore, passando `radioInsteadOfRepeat`.

**F-21 · media · certo** — `ui/airpods/AirPodsSetupPages.kt:142`; `ui/airpods/AirPodsMainPage.kt:90-98`
I messaggi «Scegli prima una coppia» e «Completa la verifica» non portano alla pagina dove farlo, che si raggiunge solo da AirPods → Diagnostica. Di solito la verifica è automatica; quando non lo è, si resta fermi.
*Rimedio*: rendere il messaggio un tasto e aggiungere «Collega AirPods» nella pagina principale.

### Gravità bassa

| n. | dove | che cosa succede | rimedio | sicurezza |
|---|---|---|---|---|
| F-22 | `ui/player/DevicePicker.kt:210` | Il tipo di dispositivo è in inglese grezzo: «computer», «castvideo» | nomi tradotti, «Dispositivo» per gli ignoti | certo |
| F-23 | `ui/SquareApp.kt:2231-2235` | «La barra si richiude» non fa niente sulle finestre larghe dei tablet | nascondere la riga o dirlo | certo |
| F-24 | `ui/SquareApp.kt:1665`, `ui/library/stats/ListeningStatsPage.kt:414` | «Controlli della cronologia» apre la prima pagina delle Impostazioni | aprire Account, sulla cronologia | certo |
| F-25 | `ui/airpods/AirPodsControlPieces.kt:149-155` | «Automazioni» spento dice «Abilita prima le automazioni», cioè sé stesso | spiegare a che serve | certo |
| F-26 | `ui/airpods/AirPodsComponents.kt:211`, `AirPodsUiModel.kt:102-124` | Il riquadro rapido dice «ANC / Trasparenza» ma può passare ad Adattiva | mostrare la modalità scelta | certo |
| F-27 | `wear/standalone/HeadphonesPrompt.kt:76` | «Proponi le cuffie» resta acceso senza permesso notifiche e non propone niente | mostrare «Notifiche bloccate», come la voce del quadrante | certo |
| F-28 | `core/src/main/java/dev/lelonio/square/playback/AudioLightPreferences.kt:17-19` | Gli effetti luminosi si spengono col risparmio energetico e senza animazioni, e la riga resta accesa | dirlo nella nota | certo |
| F-29 | `widget/media/MediaWidgetUpdater.kt:431, 592, 741-756` | Nel widget grande l'ingranaggio apre soltanto l'app, come il tasto accanto | togliere il tasto | certo |
| F-30 | `ui/settings/WatchSettings.kt:198-203` | Aggiornamento automatico, download e Bluetooth stanno sotto il titolo «Canale» | un titolo per gruppo | certo |
| F-31 | `ui/SquareApp.kt:1083` | Un brano già scaricato con la sua playlist offre ancora «Scarica» | «Tieni anche da solo», o nascondere | certo |
| F-32 | `ui/player/JamSection.kt:83` | Senza Soloist la Jam sparisce, senza dire che lo richiede | mostrare `jam_no_soloist` | certo |
| F-33 | `res/xml/shortcuts.xml` | Le scorciatoie puntano sempre a `dev.pampa.fluidify`, anche nelle versioni di prova | pacchetto ricavato dalla build | certo |
| F-34 | `playback/MediaBrowseTree.kt:302-306` | Casuale ha tre stati nel lettore con Soloist, due in notifica, orologio e pagine | stesso ciclo, o Smart Shuffle solo nel lettore ma dichiarato | certo |
| F-35 | `ui/settings/SettingsScreen.kt:1019, 995` | La nota «Cambiandola…» nata per la qualità è usata per la dissolvenza | testo proprio | certo |
| F-36 | `ui/settings/SettingsScreen.kt:1081-1140` | La qualità dei download vale solo per i prossimi e non lo dice | nota sotto | certo |
| F-37 | `download/DownloadService.kt:203` | «Annulla» della notifica segue la lingua del telefono, non quella dell'app | usare il testo dell'app | certo |
| F-38 | `wear/update/WatchSelfUpdateWorker.kt:36`, `app/…/wear/WatchUpdateCoordinator.kt:184, 202` | «Aggiorna l'orologio da solo» spento sul telefono non spegne quello dell'orologio: dopo 7 giorni senza telefono l'orologio si aggiorna lo stesso | un'unica scelta per i due, come già per il canale | certo |

**Richiesta all'engine**: `ui/theme/EngineWords.kt:83-100` traduce gli errori di aggiornamento confrontando frasi italiane dell'engine. Se l'engine cambia una parola, l'utente inglese vede l'italiano. Serve un codice d'errore al posto della frase.

---

## Tabella 1 — Censimento delle impostazioni

Esito: **ok**, **promessa rotta**, **incompleta** (funziona ma manca un'informazione). «Subito» = appena la tocchi.

### Account
| voce | che cosa fa davvero | di serie | effetto | esito |
|---|---|---|---|---|
| Dispositivo Connect | cambia il nome visto da Spotify | nome del telefono | subito | ok |
| Registra la cronologia (`SettingsScreen.kt:1391`) | salva gli ascolti sul telefono, per account | accesa | subito | ok, testo da riscrivere |
| Importa da Spotify | legge gli ascolti recenti, richiede la chiave | — | subito | ok, testo da riscrivere |
| Elimina cronologia (`:1439`) | cancella, con conferma | — | subito | incompleta (F-11) |
| Web API (`:397-420`) | collega o scollega la chiave | scollegata | subito | promessa rotta (F-1, F-13, F-14) |
| Guida (`:431`) | riapre la guida | — | subito | incompleta (F-1) |
| Esci (`:684`) | esce, senza chiedere | — | subito | incompleta (F-14) |

### Riproduzione
| voce | che cosa fa davvero | di serie | effetto | esito |
|---|---|---|---|---|
| Qualità Soloist, Wi-Fi e dati (`SoloistSettings.kt:387-428`) | sceglie la qualità per rete | Automatica: Wi-Fi Lossless, dati Molto alta, roaming o risparmio Normale | brano dopo | ok; i valori di Automatica non sono tutti detti |
| Soloist per i brani scaricati (`:400-406`) | quando preferirlo al file | solo Wi-Fi | brano dopo | ok |
| Qualità audio (`SettingsScreen.kt:1014`) | solo player integrato | Automatica | subito, ricarica il brano | incompleta (F-19) |
| Qualità dei download | solo per i prossimi | Alta | prossimi download | incompleta (F-36) |
| Scarica solo su Wi-Fi (`:1118`) | blocca i download sui dati | acceso | subito | ok |
| Brani che ti piacciono offline (`:1126`) | li scarica e li aggiorna, per account | spento | subito | promessa rotta (F-3) |
| Modalità offline (`:1134`) | usa solo i download | spenta | subito | ok |
| Non scaricati / Riprova | riprova i falliti | — | subito | ok |
| Rimuovi tutti i download (`:1165`) | cancella i file, con conferma | — | subito | promessa rotta (F-3) |
| Dissolvenza (`:977-1010`) | 0/3/6/9/12 s, solo player integrato | **6 s, accesa** | ricarica il brano | ok, con Soloist lo dice |
| Timer (`:888-914`) | 5/15/30/45/60 min o fine brano | spento | subito, perso se l'app si chiude | ok |
| Canvas (`:808`) | video dietro il lettore | acceso | subito | ok |
| Continua se chiudi l'app (`:472`; `PlaybackService.kt:2990`) | non ferma la musica alla chiusura | spento | alla chiusura | ok |
| Schermo acceso (`:482`; `SquareApp.kt:2816`) | tiene acceso lo schermo nel lettore | spento | subito | ok |
| Qualità degli effetti (`:828`) | niente | Fedele | mai | **promessa rotta (F-4)** |

### App
| voce | che cosa fa davvero | di serie | effetto | esito |
|---|---|---|---|---|
| Tema (`:499`) | sistema, chiaro, scuro | sistema | subito | ok |
| Vetro condiviso (`GlassSettings.kt:318-321`) | legge le scelte da Pampa Store | dallo Store | subito | ok; dice se manca lo Store |
| Vetro nel lettore (`:128`; `SquareApp.kt:2793`) | accende il vetro dei comandi | acceso | subito | ok |
| La barra si richiude (`:134`; `SquareApp.kt:2231`) | si restringe scorrendo | accesa | subito | incompleta (F-23) |
| Soloist, funzioni sperimentali | accende Soloist | spento | dopo la guida | incompleta: «Effetti disattivati» vuol dire karaoke e dissolvenza |
| Effetti luminosi (`:537`) | luce a tempo di musica | accesi | subito | incompleta (F-28) |
| Widget (`:949`) | lo aggiunge, se la Home lo permette | — | subito | ok |
| File locali (`:551`) | mostra la musica del telefono, chiede il permesso | spento | subito | ok |
| Lingua (`:560`) | riavvia la schermata | sistema | subito | ok |
| Link Spotify (`:573`) | apre le impostazioni Android 12+ | — | subito | ok |

### Orologio, dalla pagina del telefono
| voce | che cosa fa davvero | di serie | effetto | esito |
|---|---|---|---|---|
| Stato, versione, Riprova | legge l'orologio | — | subito | ok |
| Aggiorna ora / automatico (`WatchSettings.kt:141, 162`) | manda l'aggiornamento | automatico acceso | quando non suona | incompleta (F-38) |
| Canale (`:198`) | stabile o beta, lo stesso di Informazioni | stabile | prossima ricerca | incompleta (F-30) |
| Qualità download 96/160/320 (`:423`) | per i download dell'orologio | — | prossimi | incompleta, come F-36 |
| Prima il Bluetooth (`:432`) | trasferisce dal telefono prima di usare la rete | — | prossimo download | ok |
| Installazione guidata (`:176`) | collega con codice e installa | — | subito | ok |

### Informazioni
| voce | esito |
|---|---|
| Permessi richiesti (`SettingsScreen.kt:1338`) | **promessa rotta (F-6)** |
| Autori, versione, licenze | ok |
| Segnala un problema | ok nel fatto (crea un file ZIP); i testi parlano di «invio» |
| Aggiornamenti | ok |

### Pagina di Soloist
| voce | esito |
|---|---|
| Suona con / perché, account, giorni rimasti | ok |
| Lossless | ok |
| Bit-perfect (`SoloistSettings.kt:120`) | **promessa rotta (F-5)** |
| Continua, Riprova, Aggiorna ora | ok |
| Dimentica, Svuota cache | ok, con conferma |
| Copia registro (`:274`) | incompleta: nessun avviso prima di Android 13 |

### AirPods
| voce | che cosa fa davvero | di serie | esito |
|---|---|---|---|
| Nome, modalità d'ascolto, intensità adattiva, equalizzatore | scrive sulle cuffie | dalle cuffie | ok |
| Pressione prolungata sinistra e destra | modalità da alternare, minimo due | dalle cuffie | ok, testi da rifare |
| Chiamate e microfono, volume personalizzato, sonno, ricarica ottimizzata, protezione uditiva | scrive sulle cuffie | dalle cuffie | ok |
| Rilevamento conversazione | pausa o abbassa il volume; bloccato, col motivo, senza automazioni | 40%, relativo | ok |
| **Rilevamento delle orecchie** | pausa solo con le automazioni accese | spento | **promessa rotta (F-2)** |
| Consenti Off | aggiunge la modalità «Disattivata» | dalle cuffie | incompleta: nomi diversi |
| Automazioni, altre app, in background | permettono le azioni automatiche | tutte spente | incompleta (F-25) |
| Pausa e ripresa, Disconnetti se non indossate | azioni automatiche | spente | ok con automazioni accese |
| Modalità rapida preferita | seconda modalità del riquadro rapido | — | incompleta (F-26): non dice dove vale |
| Gesti della testa | rispondi, rifiuta, comandi musica | spenti | ok |
| Pacchetti alternativi | altro modo di leggere i movimenti | accesi | testo tecnico |
| Diagnostica, Collega AirPods | verifica e registro | — | incompleta (F-21) |
| Dimentica / Disconnetti | con conferma / senza | — | ok |

### Orologio, pagina Altro (`wear/ui/more/MoreScreen.kt`)
| voce | che cosa fa davvero | di serie | esito |
|---|---|---|---|
| Uscita audio, Volume, Timer | apre la pagina | — | ok |
| Casuale, Ripeti (`:198, 207`) | il tocco gira i valori | — | incompleta: «Attivo» invece di «Tutti i brani» |
| Effetti luminosi (`:240`) | luce nel lettore | accesi | ok |
| Fluidify sul quadrante (`:251`) | Automatico, Sempre, Mai | Automatico | ok, dice se le notifiche sono bloccate |
| Download (`:281`) | elenco e spazio | — | ok |
| Altoparlante (`:296`; `OutputRouter.kt:55`) | permette l'altoparlante dell'orologio | acceso | ok |
| Proponi le cuffie (`:312`) | avviso quando si collegano | acceso | incompleta (F-27) |
| Dati mobili (`:327`) | musica e download via rete cellulare | spento, solo se c'è | ok |
| Aggiornamenti (`:423-456`) | cerca; canale scelto dal telefono; automatici | automatici accesi | incompleta (F-38) |
| Informazioni, opzioni sviluppatore | versioni; voci nascoste | nascoste | ok |

### Fuori dall'app
| posto | comandi | esito |
|---|---|---|
| Widget | play/pausa, avanti, indietro, apri; nel grande anche aggiorna e ingranaggio | F-29 |
| Notifica | play/pausa, avanti, indietro, Casuale, Radio | F-20 |
| Scorciatoie dell'icona | Riprendi, Cerca, Libreria | F-33 |
| Finestra video | play/pausa, solo audio | ok |
| Riquadro AirPods | alterna due modalità | F-26 |

---

## Tabella 2 — Azioni per tipo e per posto

✓ = c'è · — = manca · (…) = nota.

### Brano
| azione | pressione lunga | foglio | lettore | orologio (Opzioni) | orologio (riga) |
|---|---|---|---|---|---|
| Riproduci | ✓ | ✓ | ✓ | ✓ | ✓ tocco |
| Aggiungi alla coda | ✓ (anche scorrendo) | ✓ | — (mostra la coda) | — (mostra la coda) | — |
| Aggiungi a una playlist | ✓ | ✓ | ✓ cuore | ✓ | — |
| Mi piace | nel foglio playlist | nel foglio playlist | nel foglio playlist | ✓ cuore, diretto | — |
| Vai all'artista | ✓ | ✓ | toccando il nome | ✓ | — |
| Vai all'album | ✓ | ✓ | toccando il titolo | ✓ | — |
| Scarica | ✓ | **—** (F-9) | — | — | — |
| Copia link | ✓ | ✓ | — | — | — |
| Radio | — | — | ✓ | ✓ | — |
| Timer | — | — | — (solo in Impostazioni) | ✓ | — |
| Togli dalla playlist | ✓ se tua | ✓ se tua | — | — | — |

Mini lettore e pannello del tablet: play, avanti e coda come il lettore; nessun menu del brano. Notifica: Casuale e Radio. Widget: solo i comandi di riproduzione.

### Playlist, album, artista
| azione | playlist: Libreria | playlist: pagina | album: pagina | artista: pagina | Home e Cerca | orologio |
|---|---|---|---|---|---|---|
| Riproduci / Casuale | — | ✓ | ✓ | ✓ | — | ✓ |
| Metti tutto in coda | — | ✓ | ✓ | — | — | — |
| Aggiungi tutto a una playlist | — | ✓ | ✓ | — | — | — |
| Salva / Segui | — | ✓ | ✓ | ✓ | — | — |
| Scarica | — | ✓ | ✓ | ✓ | — | ✓ non per l'artista |
| Tieni sull'orologio | — | ✓ se c'è un orologio | ✓ | — | — | ✓ |
| Condividi (oggi «Copia link», F-8) | ✓ | ✓ | ✓ | ✓ | — | — |
| Fissa | ✓ | ✓ | ✓ | ✓ | — | ✓ dalla Home |
| Rinomina / Elimina | ✓ **anche altrui** (F-7) | ✓ solo tue | — | — | — | — |

In Home, nei risultati di Cerca (artisti, album, playlist) e negli album della pagina artista la pressione lunga non fa niente; in Libreria sì.

### Podcast e file del telefono
| tipo | che cosa c'è |
|---|---|
| Podcast ed episodi | nessuna azione dedicata: nel codice del telefono `spotify:show` e `spotify:episode` non sono gestiti, solo nella coda di Soloist. Un link a un podcast viene trattato come una playlist (`ui/SquareApp.kt:1190`). Esito **da vedere sul telefono** |
| File del telefono | Riproduci e coda; correttamente niente Scarica, playlist, Rinomina. Il link inutile è già noto |

---

## Parole: testi pronti

### False o vecchie
| chiave | EN | IT |
|---|---|---|
| `onboarding_key_intro` | Optional. A personal key adds your saved albums, followed artists and recent plays. It’s free and takes a few minutes. | Facoltativo. Una chiave personale aggiunge album salvati, artisti seguiti e ascolti recenti. È gratis e richiede pochi minuti. |
| `onboarding_paste_done` | Done: your albums and artists are on their way. | Fatto: album e artisti stanno arrivando. |
| `onboarding_welcome_1` | Your Spotify music, with lyrics, Canvas and karaoke. | La tua musica Spotify, con testi, Canvas e karaoke. |
| `onboarding_welcome_3` | Sign in and you’re ready. The rest is optional. | Accedi e sei pronto. Il resto è facoltativo. |
| `onboarding_done_2` | In the player, swipe the cover to change song. Lyrics are below it, the queue is next to the title. | Nel lettore scorri la copertina per cambiare brano. I testi sono sotto, la coda è accanto al titolo. |
| `wf_i10_web_api_explainer` | Optional: adds saved albums, followed artists and recent plays. Create an app on Spotify’s developer site and paste its Client ID here. | Facoltativo: aggiunge album salvati, artisti seguiti e ascolti recenti. Crea un’app sul sito per sviluppatori di Spotify e incolla qui il Client ID. |
| `web_api_expired_body` | Sign in again to see saved albums and followed artists. | Accedi di nuovo per vedere album salvati e artisti seguiti. |
| `needs_your_app` | To see every device, add your personal key in Settings → Account. | Per vedere tutti i dispositivi aggiungi la chiave personale in Impostazioni → Account. |
| `add_failed_permission` | Your key can’t change playlists. Reconnect it in Settings → Account. | La tua chiave non può modificare le playlist. Ricollegala in Impostazioni → Account. |
| `soloist_effects_off` | Karaoke and crossfade are off while Soloist plays. | Con Soloist karaoke e dissolvenza sono spenti. |
| `soloist_lab_summary` | Lossless audio, if your Spotify plan includes it. No karaoke or crossfade. | Audio lossless, se incluso nel tuo piano Spotify. Senza karaoke e dissolvenza. |
| `offline_banner_slow` | Slow connection: playing downloads only | Connessione lenta: uso solo i download |
| `add_friend_failed` (link sbagliato) | That link isn’t a profile. | Quel link non porta a un profilo. |
| nuova `add_friend_error` | Couldn’t add them. Check your connection and try again. | Non è stato possibile aggiungere l’amico. Controlla la rete e riprova. |
| `remove_all_downloads_confirm` | All downloads will be deleted and Liked Songs will stop downloading. Your playlists stay. | Tutti i download verranno eliminati e i Brani che ti piacciono non si scaricheranno più. Le playlist restano. |

### Nuove, per i difetti sopra
| uso | EN | IT |
|---|---|---|
| F-2, sotto la riga | Needs automations to be on | Richiede le automazioni accese |
| F-7, voce | Remove from Library | Togli dalla Libreria |
| F-7, avviso | You can follow it again whenever you like. | Potrai seguirla di nuovo quando vuoi. |
| F-8, voce | Share | Condividi |
| F-8, avviso | Link copied | Link copiato |
| F-11, comune | That didn’t work. Check your connection and try again. | Non riuscito. Controlla la rete e riprova. |
| F-14 | Sign out? Your downloads stay on this phone. | Uscire? I download restano su questo telefono. |
| F-19 | Fluidify player quality | Qualità del player di Fluidify |
| F-23 | Not used on wide screens. | Non vale sugli schermi larghi. |
| F-28 | Off in battery saver and when animations are off. | Spenti con il risparmio energetico e senza animazioni. |
| F-36 | Applies to new downloads. | Vale per i prossimi download. |

La frase di F-14 va confermata: dalla lettura i file restano, legati all'account.

### AirPods: dal gergo all'italiano
| chiave | EN | IT |
|---|---|---|
| `airpods_reason_gate`, `airpods_ui_gate` | AirPods controls aren’t available in this version. | I controlli delle AirPods non sono disponibili in questa versione. |
| `airpods_reason_automations_off` | Turn on automations first. | Accendi prima le automazioni. |
| `airpods_host_absent` | AirPods controls aren’t available on this phone. | I controlli delle AirPods non sono disponibili su questo telefono. |
| `airpods_host_storage` | Couldn’t read your AirPods settings. Set them up again. | Impossibile leggere le impostazioni delle AirPods. Configurale di nuovo. |
| `airpods_host_requirements` | Choose your AirPods and allow the permissions first. | Prima scegli le AirPods e concedi i permessi. |
| `airpods_host_stale` | Something changed. Try again. | Qualcosa è cambiato. Riprova. |
| `airpods_host_rejected` | Your AirPods didn’t accept the change. Try again. | Le AirPods non hanno accettato la modifica. Riprova. |
| `airpods_host_platform_failure` | Android didn’t complete the action. Check permissions and try again. | Android non ha completato l’azione. Controlla i permessi e riprova. |
| `airpods_host_tile`, `airpods_ui_tile` | Edit Quick Settings and add the AirPods tile. | Modifica le Impostazioni rapide e aggiungi il riquadro AirPods. |
| `airpods_tile_unavailable` | Open AirPods in Fluidify | Apri AirPods in Fluidify |
| `airpods_stem_unknown`, `_need_observation` | Waiting for your AirPods… | In attesa delle AirPods… |
| `airpods_stem_intercepted` | Fluidify handles the long press. | La pressione prolungata è gestita da Fluidify. |
| `airpods_stem_hardware` | Your AirPods handle the long press. | La pressione prolungata è gestita dalle AirPods. |
| `airpods_stem_pending` | Saving… | Salvataggio… |
| `airpods_stem_match` | Saved. | Salvato. |
| `airpods_stem_other` | Your AirPods kept a different setting. | Le AirPods hanno mantenuto un’altra impostazione. |
| `airpods_stem_timeout`, `_failed`, `_closed` | No answer from your AirPods. Try again. | Le AirPods non hanno risposto. Riprova. |
| `airpods_stem_no_command` | (togliere) | (togliere) |
| `airpods_ui_other_apps` | Other apps | Altre app |
| `airpods_ui_other_apps_consent` | Also pauses other apps, when Android allows it. | Mette in pausa anche le altre app, quando Android lo permette. |
| `airpods_ui_ear_pause` | Pause when removed | Pausa quando le togli |
| `airpods_ui_ear_resume` | Resume when put back | Riprendi quando le rimetti |
| `airpods_ui_disconnect_unworn` | Disconnect when not worn | Disconnetti quando non le indossi |
| `airpods_ui_local_note` | Saved on this phone | Salvato su questo telefono |
| `airpods_ui_aacp_error` | Audio connected, controls unavailable | Audio collegato, controlli non disponibili |
| `airpods_ui_saved_ready` | On | Attivo |
| `airpods_ui_alternate_packets` | Alternative motion reading | Lettura alternativa dei movimenti |
| `airpods_ui_tracking_start` / `_stop` | Start motion test / Stop motion test | Avvia prova movimenti / Ferma prova movimenti |
| `airpods_ui_raw_plot` | Head movement | Movimento della testa |
| `airpods_ui_nod` / `_shake` | Nod / Shake | Annuisci / Scuoti la testa |
| `airpods_ui_left` / `_right` | Left / Right | Sinistra / Destra |
| `airpods_ui_export` | Export diagnostics without personal data | Esporta diagnostica senza dati personali |
| `airpods_audio_explanation` | If your AirPods don’t connect, use Android’s Bluetooth settings. | Se le AirPods non si collegano, usa le impostazioni Bluetooth di Android. |
| `airpods_cleanup_stop`, `_platform` | Not removed. Try again. | Rimozione non riuscita. Riprova. |
| `airpods_functional_test_notification` | AirPods test in progress | Prova AirPods in corso |
| `airpods_ui_unavailable` | Connect your AirPods to use this setting | Collega le AirPods per usare questa impostazione |
| `airpods_feature_exclusive_summary` | Control your AirPods from one app at a time. | Controlla le AirPods da una sola app alla volta. |
| `airpods_desc_allow_off` | Adds the Off mode. Loud sounds aren’t reduced in it. | Aggiunge la modalità Disattivata, in cui i suoni forti non vengono ridotti. |
| `…conversation_detect_config` (EN) | Conversation Awareness | invariato |
| `…ear_detection_config` (EN) | Automatic Ear Detection | invariato |
| `…automatic_connection_config` (EN) | Automatic connection | invariato |
| `…ppe_toggle_config` (EN) | Hearing protection | invariato |
| `…call_management_config` (EN) | Call controls | invariato |
| `…host_head_gestures` (EN) | Head gestures | invariato |
| `…extra_qs` (EN) | Quick Settings tile | Riquadro nelle Impostazioni rapide |

### Statistiche, cronologia, playlist
| chiave | EN | IT |
|---|---|---|
| `listening_stats_minutes_detail` | Counts time played in Fluidify. Spotify doesn’t report how long you listened elsewhere. | Conta il tempo ascoltato in Fluidify. Spotify non dice quanto hai ascoltato altrove. |
| `listening_stats_artist_note` | A song by several artists counts for each of them. | Un brano di più artisti conta per ciascuno. |
| `listening_stats_range`, `_loaded` | (togliere) | (togliere) |
| `listening_stats_receipts_detail` | Your last 3 imports. | Le tue ultime 3 importazioni. |
| `listening_stats_no_imports` | No imports yet | Ancora nessuna importazione |
| `listening_stats_no_imports_detail` | Import recent plays in Settings → Account. | Importa gli ascolti recenti da Impostazioni → Account. |
| `listening_stats_receipt_error` | Import interrupted. Try again. | Importazione interrotta. Riprova. |
| `listening_stats_receipt_missing`, `_truncated`, `_partial` | Only some plays were imported. | Importati solo alcuni ascolti. |
| `listening_stats_receipt_empty`, `history_import_empty` | Spotify had no recent plays. | Spotify non aveva ascolti recenti. |
| `history_retention` | Kept on this phone until you delete it. Spotify only shares recent plays. | Resta su questo telefono finché non la elimini. Spotify condivide solo gli ascolti recenti. |
| `history_import_observed` | Recent plays imported. | Ascolti recenti importati. |
| `history_import_partial` | Some recent plays imported. | Alcuni ascolti recenti importati. |
| `history_import_error` | Import failed. Check your personal key in Account and try again. | Importazione non riuscita. Controlla la chiave personale in Account e riprova. |
| `history_delete_confirm` | Delete all plays saved for %1$s on this phone? You can’t undo this. | Eliminare tutti gli ascolti di %1$s salvati su questo telefono? Non si può annullare. |
| `playlist_edit_check_before_retry` | Spotify didn’t confirm. Reopen the playlist to check before trying again. | Spotify non ha confermato. Riapri la playlist per controllare prima di riprovare. |
| `playlist_edit_selection_changed` | The playlist changed. Choose the song again. | La playlist è cambiata. Scegli di nuovo il brano. |
| `playlist_added_dates_unavailable` | Added dates aren’t available for these songs. | La data di aggiunta non è disponibile per questi brani. |

### Altre frasi
| chiave | EN | IT |
|---|---|---|
| `web_api_regrant_why` | Fluidify needs new permissions. Sign in again to grant them. | Fluidify ha bisogno di nuovi permessi. Accedi di nuovo per concederli. |
| `permissions_note` | After an update, reconnect your key if a section stays empty. | Dopo un aggiornamento, ricollega la chiave se una sezione resta vuota. |
| `library_needs_app` | Add your personal key to see followed artists and saved albums. | Aggiungi la chiave personale per vedere artisti seguiti e album salvati. |
| `connect_app_in_settings` (si legge sull'orologio) | Add your personal key on the phone, in Settings → Account. | Aggiungi la chiave personale sul telefono, in Impostazioni → Account. |
| `premium_required` | Fluidify needs Spotify Premium. | Fluidify richiede Spotify Premium. |
| `soloist_page_summary` | Account, version and sound | Account, versione e suono |
| `soloist_guide_pairing` | Open Spotify on another device and choose this phone within 10 minutes. | Apri Spotify su un altro dispositivo e scegli questo telefono entro 10 minuti. |
| `salto_soloist_waiting_pc` | Waiting for Spotify | In attesa di Spotify |
| `feedback_sends` | What’s in the file | Che cosa contiene il file |
| `feedback_show_what_sends` | Show everything in the file | Mostra tutto il contenuto |
| `feedback_app_section_detail` | Added when the file is made, without personal data | Aggiunto quando si crea il file, senza dati personali |
| `feedback_screenshot_warning` | The screenshot may show your data: cover it before sharing. | Lo screenshot può mostrare i tuoi dati: coprili prima di condividerlo. |
| `download_liked_songs_note` | Downloads your Liked Songs and keeps them up to date. | Scarica i Brani che ti piacciono e li tiene aggiornati. |
| `watch_update_offer_failed` | The watch isn’t answering. Open Fluidify on it and try again. | L’orologio non risponde. Apri Fluidify sull’orologio e riprova. |
| orologio `phone_unreachable`, `error_unreachable`, `phone_no_answer`, `couldnt_load` | The phone isn’t answering | Il telefono non risponde |
| orologio `signature_mismatch` | Install Fluidify again on the watch from the phone. | Reinstalla Fluidify sull’orologio dal telefono. |
| orologio `watch_downloads_legacy_assign` | Assign older downloads… | Assegna i vecchi download… |

### Una parola sola per ogni cosa
| concetto | oggi | proposta EN / IT |
|---|---|---|
| Chiave di Spotify | Web API, API web, applicazione, chiave, app | personal key / chiave personale («Client ID» solo nel campo) |
| Lettore | lettore, player | player / lettore per la schermata; player solo per Soloist e integrato |
| Mescolare | Casuale, Riproduzione casuale | Shuffle / Casuale |
| Fissare | Fissa in alto e Togli dall'alto; Fissa e Togli dai fissati | Pin, Unpin / Fissa, Non fissare più |
| Playlist | Aggiungi a una playlist; Aggiungi a playlist | Add to a playlist / Aggiungi a una playlist |
| Orologio | Scarica sull'orologio; Tieni sull'orologio; Watch | Keep on watch / Tieni sull'orologio |
| Togliere | Togli, Rimuovi, Elimina, Cancella | Togli = da un elenco; Elimina = si perde |
| Spento | Off, Disattivato, Spento, Spenta | Off / No |
| Ripeti tutto | Attivo (orologio), Tutti i brani | All songs / Tutti i brani |
| Collegare | Connetti, Collega, Associa, Accoppia | Connect / Collega |
| Riprovare | Retry, Try again | Try again / Riprova |
| Cuffie | gli AirPods, le AirPods | le AirPods |
| Coda vuota | Coda vuota; La coda è vuota; Nothing queued | The queue is empty / La coda è vuota |
| Widget fermo | Nessun brano; Non sta suonando niente | Nothing playing / Nessun brano |
| Virgolette e puntini | «», “”, "", ... | IT «», EN “”; sempre … |

---

## Testi mai usati

**Telefono (circa 95).** Molti sono di funzioni tolte.
- **AirPods**:
  - `airpods_call_permission`, `airpods_call_explanation`, `airpods_host_{information, diagnostics, disconnect, label_only}`, `airpods_ui_host_observational`, `airpods_audio_moved_other_device`
  - `airpods_feature_{complete_settings, enable, enable_summary, automations_enable, automations_summary, resume, setup, select_device, verification_needed, applying, not_confirmed, retry, manual_restart, unknown, historical, charging, preferred_mode, disconnect_controls, forget_summary, bluetooth_access_summary, media_access_summary, permission_required, companion_summary, local_controls, remote_audio, tracking_alternate, tracking_compatibility, protection_group, advanced}`
  - `airpods_ui_{candidate, pending, not_confirmed, observed, excluded, apply, setup, choose, background_note, quick_action, rx_time, historical, hearing_excluded, battery, status, eq_enabled, battery_history, age_unknown, age_now, age_minutes, age_hours, age_days}`
- **Vetro**: `glass_{performance, balanced, quality, dispersion, depth}` con le loro note, `glass_{unsupported, advanced, vibrancy, blur, refraction_depth, refraction_amount, rim, film, where_bar, where_mini_player, reset, indicator}`.
- **Altro**: `listening_stats_{subtitle, under_minute, partial_detail, recording_detail, sources, sources_counts}`, `artist_needs_app`, `turn_on_search`, `web_api_explainer`, `update_needs_permission`, `update_failed`, `playlist_name`, `soloist_guide_downloading`, `wf_i14_library_detail`, `wf_root_queue_{loading, added, failed, empty}`, `app_name_engine_test`.

**Da usare, non da togliere**: `wf_root_queue_added` e `_failed` (F-10); `airpods_feature_companion_summary`, `_media_access_summary`, `_bluetooth_access_summary`, che spiegano richieste oggi senza spiegazione.

**Orologio (11)**: `browse`, `command_failed`, `library_soon` («La libreria sta arrivando», ma c'è già), `swipe_hint_more`, `watch_face_icon` e la sua descrizione, `glass_diagnostics_value`, `radio_on_phone`, `hide_controls`, `app_name_engine_test`.

**Codice rimasto senza uso**:
- `RootPlaylistMenu` (F-7).
- «Aggiungi alla coda» dell'orologio, pronto nel protocollo (`Command.AddToQueue`) ma senza nessun tasto.
- `statusLabel()` con frasi solo italiane in `widget/media/MediaWidgetUpdater.kt:2147-2164`.

## Altre lingue (de, es, fr, hi, pt, tr)
- Segnaposto: nessuna differenza.
- Chiavi mancanti: solo `error_controls_reconnecting` nell'orologio, in tutte e sei. Si vede l'inglese.
- Italiano: completo.
- 408 chiavi `fluid_*` in più: sono le parole dell'engine tradotte, va bene.
- Quando si cambiano i testi qui sopra vanno rifatte anche le sei traduzioni.

---

## Miglioramenti
1. **Un'unica lista di azioni** per tipo, usata da pressione lunga, foglio e pagina. Vantaggio: chiude F-7, F-8, F-9 e non si riaprono. Costo: medio.
2. **Pressione lunga anche in Home e Cerca.** Vantaggio: stesso gesto ovunque. Costo: piccolo, dopo il punto 1.
3. **Timer anche nel lettore del telefono**, come sull'orologio. Costo: piccolo.
4. **«Aggiungi alla coda» sull'orologio**: il comando esiste già, manca il tasto. Costo: piccolo.
5. **Una prova automatica sui testi**: nessuna chiave senza uso, ogni permesso con il suo testo. Costo: piccolo.

**Pezzi R39 non ancora adottati, dove servirebbero**:
- Interruttori e dialoghi dell'orologio: nella pagina Altro e per togliere «Tieni sull'orologio» (F-15).
- Download interrompibili: nella notifica, dove «Annulla» ferma tutta la coda.
- Maniglia della coda: nella coda del telefono e in quella dell'orologio, che oggi permette solo di toccare per suonare.

## Scelte di gusto, da chiedere ad Alessio
1. **Il cuore.** Sul telefono apre la scelta delle playlist, sull'orologio mette subito Mi piace. (a) Lasciare così; (b) telefono: tocco = Mi piace, pressione lunga = playlist, come già fa l'orologio; (c) sul telefono cambiare l'icona in «+». Consiglio la (b).
2. **«Aggiungi alla coda»** mette il brano subito dopo quello in corso, prima del resto della playlist, come Spotify. (a) Lasciare; (b) chiamarlo «Riproduci dopo»; (c) offrire tutte e due le voci. Consiglio la (a).
3. **Dissolvenza accesa di serie a 6 secondi.** (a) Lasciare; (b) spenta; (c) spenta solo dentro gli album. Consiglio la (b) o la (c): chi ascolta un album non se l'aspetta.
4. **Passo della chiave nella guida.** (a) Toglierlo e lasciarlo in Impostazioni; (b) tenerlo come facoltativo. Consiglio la (a): la guida diventa molto più corta.

---

## A posto, e che cosa ho provato a rompere
- **Continua se chiudi, Schermo acceso, Canvas, Vetro nel lettore**: seguiti in accensione e spegnimento fino a chi legge il valore. Effetto e tempi giusti.
- **Dati mobili dell'orologio**: cercavo un interruttore finto. Lo leggono sia l'ascolto sia i download.
- **Dissolvenza con Soloist**: cercavo una voce che resta attiva senza effetto. Diventa una nota.
- **Rilevamento conversazione**: con le automazioni spente si blocca e spiega perché.
- **Togli una ricerca con «Annulla»**: ho seguito un cambio di account nel mezzo; l'annullamento resta legato alla sessione giusta.
- **Collegare la chiave di un altro account**: viene rifiutata, con un messaggio chiaro.
- **Togliere un brano presente due volte nella playlist**: senza la posizione esatta l'azione non viene offerta.
- **File del telefono**: niente Rinomina, Elimina o Scarica.
- **Quadrante dell'orologio senza permesso notifiche**: lo dice.

## File letti
**Per intero** (con i commenti tolti; i commenti solo nei punti citati):
- Tutti i testi EN e IT di `app`, `wear`, `soloist`.
- Impostazioni: `SettingsScreen`, `GlassSettings`, `SoloistSettings`, `WebApiSetup`, `I10WebApiAccess`, `SoloistSwitch`, `SoloistQuality`, `WatchSettings`, `WatchInstallRows`, `EngineWords`, `FluidifyExperiments`, gli store delle preferenze, `SleepTimer`, `KeepPlayingOnClose`, `OfflineMode`, `AudioEffects`.
- Menu e schermate: `RootMenus`, `TrackContextActions`, `TrackMenuDestinations`, `LibraryScreen`, `PlaylistScreen`, `MainActivity`, `HistoryRemoval`, `DevicePicker`, `JamSection`, `SharedTrackCard`, `AddToPlaylistSheet`, `OnboardingScreen`, `NowPlayingWidget`, `WatchAwareNotificationProvider`, `shortcuts.xml`.
- AirPods: pagine principale, gesti, scelte, configurazione, controlli, presentazione, `AirPodsMainToggle`, `AirPodsHostComposition`.
- Orologio: `MoreScreen`, `EssentialsScreen`, `OutputScreen`, `SleepScreen`, `QueueScreen`, `ContextScreen`, `WatchDownloadsScreen`, `LibraryContent`, `LibraryScreen`, `HomeScreen`, `AddToPlaylistScreen`, `SearchScreen`, `CellularScreen`, `LikeActions`, `ErrorMessages`, `StandalonePrefs`, `SurfacePrefs`, `HeadphonesPrompt`, `NightlySyncWorker`.

**In parte**:
- `SquareApp`, `ProblemReports` e `DownloadService` (quasi tutti).
- `MainViewModel`, `PlaybackService`, `MediaBrowseTree`, `AudioOutput`, `SpotifyBackend`, `SpotifyOAuth`, `WebApiAccount`, `DownloadStore`, `MediaWidgetUpdater`, `WearLibrarySource`, `WatchUpdateCoordinator`.
- Lettore: `PlayerScreen`, `PlayerPanel`, `NowPlayingPanel`, `FloatingMiniPlayer`.
- `HomeScreen` e `SearchScreen` del telefono: solo testi e azioni.
- AirPods: `AirPodsHost`, `AirPodsUiModel`, `AirPodsAndroidRuntime`, `AirPodsComponents`, `MediaRuntimeCore`, `AirPodsAutomationCoordinator`.
- Guida di Soloist, DJ e attività; statistiche e cronologia; `Command`; manifest.
- Orologio: `PlayerScreen`, `WatchRoot`, `NetworkBroker`, `WatchUpdater`, `WatchSelfUpdateWorker`.
- In `docs/` solo ricerche mirate sui difetti più gravi, dopo il codice.

**Solo cercati o non letti**:
- `PanelExtension`, `LyricsView`, `KaraokeDial`, `TranslationToggle`, `FriendsPanel`, `FullScreenVideo`, `CoverGestures`, `UpdatePrompt`, schermate di Wrapped, `PhoneWearBridge`, `WearRpcHandler`.
- Orologio: tile, complicazione, `VolumeScreen`, `PlayerChrome`. I testi e le azioni di tile e complicazione non sono quindi verificati fino in fondo.
- AirPods: rumore, equalizzatore, batteria, testata.
- Il codice dell'engine, salvo i punti di contatto.

**Repository**: non ho cambiato nessun file seguito da git. A fine lavoro `git status` mostra però molte immagini modificate in `app/screenshots` e `wear/screenshots`. Non sono mie: probabilmente vengono dalla preparazione delle immagini. Da controllare prima di un commit.

---

## Verifica dell'orchestratore (21/12, 22:37)

Riletti nel codice e confermati: F-1, F-3, F-4, F-5, F-6, F-7, F-10, F-12, F-13, F-20, F-33. F-2 è la stessa voce di A-2.

| Voci | Che cosa si fa |
|---|---|
| F-1 (passo facoltativo), F-3, F-4, F-6, F-7, F-8, F-9, F-10, F-11, F-12, F-13, F-14, F-15 (telefono), F-16, F-19, F-20, F-21, F-22, F-23, F-24, F-25, F-26, F-28, F-31, F-32, F-33, F-35, F-36, F-37, miglioramenti 1 e 2 | Comportamenti: ramo `t3/fluidify-coerenza-21-12` |
| Tabelle «Parole», «Una parola sola per ogni cosa», testi mai usati, chiave mancante dell'orologio, F-17, F-18 | Testi in otto lingue: ramo `t3/fluidify-testi-21-12` |
| F-27, F-30, F-38, F-15 (orologio), «Aggiungi alla coda» sull'orologio | Con le correzioni dell'orologio, dopo G3 |
| F-29, timer nel lettore | Dopo G2 |
| F-5 | La riga dice il vero e spiega il perché: resta. Si toglie solo il segno del lettore che non può mai comparire |
| F-34 | Annotata: dipende da come la riproduzione tratta Smart Shuffle (revisione R) |
| Le frasi dell'engine tradotte per confronto | Richiesta all'engine, insieme alle altre |
| F-2, il cuore, la dissolvenza di serie, il passo della chiave | Domande per Alessio |

Regola per F-15: se si può rimettere a posto, subito e con «Annulla» (coda, ricerche, preferiti); se si perdono file di
una raccolta intera o dati, si chiede conferma. Un brano solo scaricato si toglie senza domande: si riscarica con un tocco.

«Fissare»: si usa «Fissa» e «Togli dai fissati», non «Non fissare più».
