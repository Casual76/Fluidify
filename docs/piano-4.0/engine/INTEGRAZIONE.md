# Fluidify e Fluid Engine 4.0

- **Ramo** `t3/fluidify-engine-4`
- **Base** `d596cba5`, con gli stessi sorgenti e test di `master` `215d59aa`
- **Engine** R23, `15ac8e6eeb3891f71d9a436782b1df32a145730a`

A1 (aggancio dell’engine) e A4 (APK separati) sono verificati. Per A2 i tre moduli compilano e tutte le differenze osservate rispetto alla base sono state verificate con prove mirate. Il lotto completo conserva 36 fallimenti riprodotti sulla base. Le prime adozioni sono già nel ramo. Il resto di A3 riparte su indicazione dell’orchestratore, con W1a sul core e W1b sui dati Spotify in parallelo.

## Cosa cambia

- I due file di versione, il sottomodulo e Gradle identificano lo stesso commit di Fluid Engine. La 4.0 è ancora una versione di sviluppo. I moduli aggiunti portano l’Account Pampa e le dipendenze ora richieste dal ponte Aria e da Wear.
- La R23 aggiunge correzioni alle barre su tablet, ai controlli disattivati e alla lingua del ponte Aria. Fluidify usa la stessa variante di Bouncy Castle dell’Account Pampa per evitare classi e risorse doppie nell’APK. La prova dei frammenti di Aria legge il JSON tra le nuove righe di esito dell’engine e verifica ancora il limite e il recupero dei dati.
- Il telefono e l’orologio di prova usano `dev.pampa.fluidify.e4`. Le varianti sono `debug` e `dev`, con il nome «Fluidify E4 Prova» in italiano. Per il collegamento al polso si usa la stessa variante e la stessa firma su entrambi. La variante `release` conserva l’identità usata dall’app pubblicata.
- I filtri per `spotify:`, `open.spotify.com` e `link.tospotify.com` sono nel manifesto di `release`. Anche le scorciatoie sull’icona e l’installazione dal telefono all’orologio scelgono il pacchetto della coppia corretta. Sulla copia di prova si sceglie il file APK Wear `e4` con firma corrispondente. I controlli di installazione rifiutano gli APK di un altro pacchetto.
- La riga «Account Pampa» dell’engine è in Impostazioni → Account. Apre Pampa Store e tiene distinti i due accessi. Spotify continua a gestire musica, libreria e download. Il telefono usa il colore gestito dallo Store quando disponibile e parte dall’indaco quando non c’è una scelta. La copertina del brano ha la precedenza appena ne è disponibile il colore. Il widget segue lo stesso criterio e si aggiorna al cambio di colore nello Store. La riga usa le parole dell’engine. La nuova etichetta dell’APK di prova è in inglese e in italiano. Spagnolo, francese, tedesco, portoghese, turco e hindi usano il ripiego inglese per le nuove parole quando nel modulo manca la traduzione.

## Adozione della 4.0

| Area | Uso in Fluidify |
|---|---|
| Pagine, barre e menu | Pagine eseguite dal `FluidNavHost` 4.0 e menu dal relativo host, mantenendo la pila di navigazione e il lettore incorporato. La pillola usa l’accento della scheda scelta della R22 e lascia all’engine il colore di testo e icone. I menu esistenti ricevono le voci su più righe e lo scorrimento a testo grande dalla stessa R22. |
| Tema e impostazioni | `EngineSettingsStore` legge l’accento comune e `FluidTheme` lo applica dove manca l’accento della copertina. Fluidify mantiene la scelta chiaro, scuro e nero assoluto. L’accento della copertina cambia dentro lo stesso albero delle schermate, con l’animazione di Fluidify. La riga di collegamento allo Store è `PampaAccountRow`. |
| Widget | Il disegno del widget esistente usa `fluidColorScheme` anche per l’accento da Store e per la copertina. La regolazione di temi e colori si vede al prossimo disegno del widget. |
| Aggiornamenti | Il controllore e il foglio degli aggiornamenti della 4.0 continuano a usare i manifest già pubblicati. Il telefono e l’orologio verificano il pacchetto dell’APK prima di installarlo. |
| Wear | Il tema Wear 4.0 parte dall’indaco quando manca la copertina. La Tile adotta `fluidTileColors`, mantenendo comandi e avanzamento dal player. I moduli generici 4.0 per Tile, complicazioni e scambio di eventi coprono stati semplici. Fluidify continua a usare il proprio scambio per trasferire riproduzione, coda e download e per mostrare avanzamento e copertina sul quadrante. Si veda FY-03 per il colore sul polso. |
| Playback, media e audio | Il servizio Media3 di Fluidify coordina librespot, Connect, file locali, Canvas, Bungee, riproduzione dal polso e Android Auto. Il servizio generico dell’engine ha un suo ExoPlayer. Affiancarlo aggiungerebbe una seconda sessione con gli stessi comandi di sistema. La migrazione conserva il servizio di Fluidify. |

Il codice AirPods e quello Rust non richiedono modifiche per questa integrazione. Le attività di ascolto, sincronizzazione e controllo del volume vanno confermate sul dispositivo.

## Accesso Spotify nella prova

Spotify torna a un indirizzo locale del telefono, `http://127.0.0.1:5588/login`. L’app che ha iniziato l’accesso tiene aperta la porta per il tempo necessario. I filtri Spotify sono indipendenti da questo passaggio. Le due app possono quindi restare installate e l’accesso nella copia E4 si fa mentre l’app vera è già collegata. Avviare due accessi contemporaneamente causerebbe una contesa sulla stessa porta. L’accesso effettivo, anche quello con l’app Spotify personale per le funzioni Web API, lo fa Alessio. Se occorre la configurazione personale, la copia E4 la riceve dal suo schermo di configurazione. [Regole di Spotify per gli indirizzi di ritorno](https://developer.spotify.com/documentation/web-api/concepts/redirect_uri)

Per vedere il colore di Pampa Store su una copia E4, serve uno Store compatibile con la stessa firma. Il client dell’engine controlla la firma del provider. Gli APK con la firma di debug permettono di provare il ripiego indaco. Il collegamento allo Store con la firma di pubblicazione è da confermare sui dispositivi.

## Interruttore sperimentale di Soloist

La R22 ha già il **Laboratorio** locale (F8.24). Un’app dichiara un `FluidExperiment` con chiave stabile, titolo e descrizione. Si crea un solo `FluidLab.create(context, esperimenti)` nell’applicazione. `FluidLabRow` apre `FluidLabPage` dalle impostazioni e l’engine salva la scelta sul telefono. Il codice legge `lab.isEnabled(esperimento)`. Per una scelta fissata per l’intero processo, `FluidExperimentApplies.NextLaunch` la applica all’avvio successivo e la pagina lo dice. Il Laboratorio funziona senza rete. [Scheda Laboratorio](../../../engine/skill/fluid-engine/references/componenti/impostazioni.md#il-laboratorio-fluidlab-fluidlabpage-fluidlabrow-f824)

La futura sezione **Funzioni sperimentali** con spegnimento remoto è assegnata a F8.92 (FY-01) per la R24. Soloist sarà dichiarato dall’app, con chiave stabile, parole in inglese e italiano e interruttore spento di serie. Per S1 si può tenere la scelta dietro un unico punto nel codice del motore, a cui collegare la nuova API quando arriva. La R22 offre già `EngineFlag` ed `EngineRemoteConfig` per il controllo remoto da manifesto. [Scheda configurazione remota](../../../engine/skill/fluid-engine/references/moduli/config.md)

## Report dei problemi per A3

`engine-feedback` offre «Segnala un problema» dalle informazioni dell’app o dal Laboratorio. Si collega alla radice con `rememberFluidFeedbackState` e `FluidFeedbackHost`, poi si aggiunge `FluidFeedbackRow` nelle impostazioni. La persona scrive cosa è successo, può allegare uno screenshot e vede cosa entra nello ZIP prima di condividerlo. `FluidFeedbackFile.writeToFile` genera lo ZIP. Per un tasto «Salva» si può copiare quel file nella destinazione scelta dalla persona attraverso il selettore di Android, oltre all’opzione di invio con il foglio Condividi. [Scheda feedback](../../../engine/skill/fluid-engine/references/moduli/feedback.md)

`engine-diagnostics` è facoltativo e aggiunge gli ultimi arresti e gli eventi del registro filtrati. Con `endpoint = null` mantiene i dati sul telefono. `engine-ink` aggiunge la possibilità di segnare o coprire lo screenshot. A3 può partire dallo ZIP salvabile e condivisibile e decidere quali di questi allegati servono a Fluidify. [Scheda diagnostica](../../../engine/skill/fluid-engine/references/moduli/diagnostics.md)

## Verifiche sul PC

| Corsa | Esito | Verifica |
|---|---|---|
| `engine-doctor.ps1 -AppRoot .` | PASS | Versioni, moduli e cartella engine pulita sia su R22, sia dopo il passaggio a R23. |
| Lettura dei sorgenti XML e Gradle | PASS | Filtri limitati al manifesto di release, tre scorciatoie E4, etichette inglese e italiano, moduli coerenti. |
| `fy-r22-compila` | PASS | Kotlin di app, Wear e core. La corsa è durata 5 min 36 s dopo 21 min 24 s in coda. Verificati tutti e sei i manifest generati. Gli APK di prova hanno l’identità E4 e i filtri Spotify sono solo nel telefono release. |
| `fy-r22-apk-test` | FAIL parziale, corsa interrotta al passaggio alla R23 | Prodotto l’APK Wear `dev` e l’archivio di core. Sul telefono si sovrapponevano due varianti di Bouncy Castle. Java 17 ha fermato l’avvio delle prove Robolectric su Android 36. La coda ha confermato il rilascio del posto dopo 42 minuti. |
| `fy-r23-apk-test` | FAIL per i test del telefono | APK `debug` E4 e archivio di core prodotti. I sei manifest sono verificati. Wear 199/199, core 58/58, protocollo 95/95. Sul telefono 2.256 prove passate e 39 rosse, comprese 18 prove con catture di schermata. Le quattro prove dei frammenti di Aria passano. Il lotto usa Java 21 di Android Studio e limita Rust ad ARM64 e ARMv7. |
| `fy-base-306-confronto` | FAIL atteso | Ripetute sulla base 3.0.6, con Java 21, le 39 prove rosse del telefono. 36 cadono con lo stesso tipo di errore e nello stesso punto del codice. Tre passano. |
| `fy-r23-tre-prove` | FAIL | La prova di invio volume `I5VolumeDispatchTest` passa nella riesecuzione. Si ripetono gli altri due errori, entrambi dovuti al modo in cui i test leggono i controlli 4.0. |
| `fy-r23-semantica` | Scaduta in coda | La richiesta è scaduta prima dell’avvio di Gradle. |
| `fy-r23-semantica-ripresa` | Abbandonata dal runner | Il coordinatore ha perso il processo prima dei risultati di test. Controllato che il worktree non avesse processi Java residui. |
| `fy-r23-semantica-finale` | PASS dal runner, esito di test da verificare | Gradle ha riusato il risultato precedente. I tre XML risultano illeggibili, perciò questa corsa non viene contata come esecuzione dei test. |
| `fy-r23-semantica-eseguita` | PASS | Eseguite e confermate dai risultati XML tutte e tre le prove. Tempo di esecuzione 2 min 36 s con Java 21. |
| Verifica dei due APK R23 | PASS | Identità E4 su entrambi, stesso certificato di firma verificato con `apksigner`, filtri Spotify assenti. Verificate le tre scorciatoie E4 e la presenza delle librerie native previste per i dispositivi ARM. |

Gli APK locali sono [telefono](../../../app/build/outputs/apk/debug/app-debug.apk) e [orologio](../../../wear/build/outputs/apk/debug/wear-debug.apk). L’APK del telefono include il core nativo ARM64. Quello Wear include il core ARM64 e ARMv7. Il controllo della firma conferma il requisito per il collegamento al polso. Il collegamento effettivo si verifica sui dispositivi.

Le corse passano dalla coda Gradle condivisa. Il confronto usa `d596cba5` in modalità staccata nel worktree, con gli stessi sorgenti e test di `master`. A fine confronto il worktree è tornato sul ramo R23.

### Prove già rosse sulla base 3.0.6

| Area | Prove |
|---|---|
| Libreria Spotify e download (3) | `I08SpotifyLibraryTest`, `DownloadOwnerRefreshTest`, `PlaylistWriteClientTest`. |
| Player (5) | `ExoResumeAuthorityRuntimeTest`, `I04PlaybackIntentRegressionTest` e tre casi di `I05PlaybackPersistenceRegressionTest`. |
| Schermate Spotify (7) | Un caso di `I10DiscoveryAccessUiTest`, due di `I09CollectionSearchUiTest` e quattro di `I09DownloadStatusUiTest`. |
| Catture di schermata (18) | Due casi di `AudioLightScreenshots`, uno di `ListeningStatsScreenshots` e tutti i 15 di `FluidifyPageLayeringTest`. Nelle due corse il file PNG atteso dalle prove non viene letto. |
| Sessioni account e Wear (3) | Due casi di `AccountAccessTransitionsTest` e uno di `I11WearRequestSessionTest`. |

### Le tre differenze rispetto alla base

- `I5VolumeDispatchTest` ha fallito nella suite completa e ha passato la prova isolata sulla R23. La prova attende che un secondo filo riesca ad accodare il comando entro 500 ms. L’esito è intermittente nelle corse osservate.
- `ListeningStatsPageTest` cerca il pulsante mese sul nodo marcato. Nella 4.0 quel nodo contiene direttamente l’azione e lo stato di accessibilità, che il test verifica ancora con il pulsante successivo disattivato.
- `AirPodsC4MainPageTest` verifica il valore trascinato dal comando inviato al rilascio, dopo aver iniettato un nuovo valore in ingresso. Nella 4.0 il valore leggibile da TalkBack si aggiorna quando il gesto si assesta. Il test continua a verificare anche il valore accessibile dopo il rilascio.

La corsa finale ha confermato tutti e tre i casi. Il risultato del lotto completo riporta i conteggi della prima esecuzione. Le due correzioni successive riguardano il codice dei test.

## Richieste e parti ancora da chiudere

- [FY-02 e FY-03](RICHIESTE-FY.md) descrivono l’indaco di serie in arrivo nella R24 e l’accento di ripiego sul polso.
- Alla R24 verificare F8.91 per l’indaco di serie e F8.92 per il Laboratorio di Soloist con spegnimento remoto.
- Lo stato sui dispositivi si chiude con le finestre organizzate dall’orchestratore.

## Prove sui dispositivi da organizzare

| Dove | Passi | Durata |
|---|---|---|
| Galaxy S25 Ultra | Affiancare l’APK E4 a Fluidify. Aprire un URI Spotify e ciascuno dei due domini da un’altra app e controllare che E4 sia assente dalle opzioni. Provare le tre scorciatoie dall’icona E4. Alessio accede a Spotify nella copia di prova con l’altra app già collegata. Provare ricerca, coda, trasferimento Connect, testi, Canvas e un file locale con gli effetti usati da Fluidify. | 20 min |
| Galaxy S25 Ultra, widget e offline | Con lettore vuoto vedere l’indaco, poi scegliere un accento nello Store e controllare app e widget. Avviare due brani con copertine diverse, cambiare brano con menu aperto e verificare che menu e posizione restino sul posto. Scaricare un brano di prova, mettere offline, ascoltarlo e poi tornare online. | 15 min |
| Tab S9 | Provare Home, Libreria, Cerca, impostazioni annidate, back da bordo e di sistema con menu aperto. Controllare il pannello laterale del player, rotazione e modalità chiara, scura e nero assoluto, poi le voci dei menu e le barre con caratteri grandi. | 15 min |
| Orologio e telefono | Affiancare i due APK E4 con la stessa firma. Controllare libreria, comandi play e salto, Tile, complicazione con copertina e progresso, passaggio al player autonomo, download e ascolto con cuffie. Provare il collegamento dopo la riapertura di entrambe le app. | 20 min |
| AirPods e Android Auto | Verificare su AirPods l’attivazione già prevista nelle impostazioni, volume, modalità di ascolto e riaggancio. Verificare su Android Auto libreria, comandi della sessione e ritorno al telefono. | 15 min |

## Scelte per Alessio

- Per la prova con Pampa Store, indicare all’orchestratore quale coppia di app e Store con la stessa firma può usare. Alessio gestisce i due accessi dai dispositivi.
- Confermare se l’accento comune di Pampa Store deve comparire anche al polso quando il lettore è vuoto. La copia attuale usa l’indaco in quel caso e la copertina quando disponibile.
