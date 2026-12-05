# Fluidify e Fluid Engine 4.0

- **Ramo** `t3/fluidify-engine-4`
- **Base** `d596cba5`, con gli stessi sorgenti e test di `master` `215d59aa`
- **Engine** R24, `4ee0b3dff1aeb03aaf2d3c2570bbae799570930e`

A1, A2, A3 e A4 sono verificati sul PC. Su R23 il confronto A2 ha riprodotto sulla base 3.0.6 36 dei 39 fallimenti del lotto completo e ha verificato a parte le altre tre prove. Su R24 il lotto A3 ha ricompilato i moduli dell’app e ha verificato le parti cambiate con prove mirate.

Il ramo A3 parte dal checkpoint verificato `cfb67647`. L’unione di W1a, W1b e Soloist S1–S3 rimane sul ramo dell’orchestratore `t3/fluidify-4`. Qui le verifiche riguardano il delta A3 e C20.

## Cosa cambia

- I due file di versione, il sottomodulo e Gradle identificano lo stesso commit di Fluid Engine. La 4.0 è ancora una versione di sviluppo. I moduli aggiunti portano l’Account Pampa e le dipendenze ora richieste dal ponte Aria e da Wear.
- La R23 aggiunge correzioni alle barre su tablet, ai controlli disattivati e alla lingua del ponte Aria. Fluidify usa la stessa variante di Bouncy Castle dell’Account Pampa per evitare classi e risorse doppie nell’APK. La prova dei frammenti di Aria legge il JSON tra le nuove righe di esito dell’engine e verifica ancora il limite e il recupero dei dati.
- Il telefono e l’orologio di prova usano `dev.pampa.fluidify.e4`. Le varianti sono `debug` e `dev`, con il nome «Fluidify E4 Prova» in italiano. Per il collegamento al polso si usa la stessa variante e la stessa firma su entrambi. La variante `release` conserva l’identità usata dall’app pubblicata.
- I filtri per `spotify:`, `open.spotify.com` e `link.tospotify.com` sono nel manifesto di `release`. Anche le scorciatoie sull’icona e l’installazione dal telefono all’orologio scelgono il pacchetto della coppia corretta. Sulla copia di prova si sceglie il file APK Wear `e4` con firma corrispondente. I controlli di installazione rifiutano gli APK di un altro pacchetto.
- La riga «Account Pampa» dell’engine è nella pagina principale delle impostazioni. Apre Pampa Store accanto alla voce Account di Spotify. Il telefono usa il colore gestito dallo Store quando disponibile e parte da Iris quando manca una scelta. La copertina del brano ha la precedenza appena ne è disponibile il colore. Il widget segue lo stesso criterio e si aggiorna al cambio di colore nello Store. La R28 dell’engine riconduce a Iris anche il vecchio Indaco. Le nuove parole dell’app sono in inglese e italiano, con ripiego inglese per le altre lingue.

## Adozione della 4.0

| Area | Uso in Fluidify |
|---|---|
| Pagine, barre e menu | Il `FluidNavHost` ospita anche la pagina dei rapporti locali, con la sua barra dell’engine. La Libreria dichiara Nuova playlist e Cambio vista nella barra 4.0. Il tocco cambia vista e la pressione lunga offre Griglia ed Elenco nel menu. La pillola lascia all’engine il colore della scheda scelta. L’app disattiva il velo di sistema sotto la navigazione a tre tasti per il vetro a filo schermo. |
| Tema e impostazioni | La sezione Aspetto dell’engine offre Sistema, Chiaro, Scuro e Nero assoluto sotto Scuro. Le scelte usano le preferenze di Fluidify. `FluidTheme` segue la scala di animazione di sistema e l’accento comune letto da `EngineSettingsStore`. La copertina ha la precedenza. |
| Widget | Il disegno del widget esistente usa `fluidColorScheme` anche per l’accento da Store e per la copertina. La regolazione di temi e colori si vede al prossimo disegno del widget. |
| Aggiornamenti | Il controllore, la sezione Informazioni e il foglio degli aggiornamenti della 4.0 usano i manifest pubblicati. La scelta «Più tardi» sopravvive alla ricreazione della finestra. Il telefono e l’orologio verificano il pacchetto dell’APK prima di installarlo. |
| Wear | Il tema Wear parte da Iris a lettore vuoto e il lettore prende l’accento dalla copertina quando disponibile. La Tile usa `fluidTileColors` e si aggiorna attraverso `FluidWearSurfaces.refresh`. Comandi, avanzamento, coda e download vengono dal protocollo di Fluidify. |
| Playback, media e audio | Il servizio Media3 di Fluidify coordina librespot, Connect, file locali, Canvas, Bungee, riproduzione dal polso e Android Auto. Il servizio generico dell’engine ha un suo ExoPlayer. Affiancarlo aggiungerebbe una seconda sessione con gli stessi comandi di sistema. La migrazione conserva il servizio di Fluidify. |

Il codice AirPods e quello Rust non richiedono modifiche per questa integrazione. Le attività di ascolto, sincronizzazione e controllo del volume vanno confermate sul dispositivo.

C20 riprende da Square `f915b407` il comportamento di «Precedente» sul primo brano. Il tasto e lo scorrimento all’indietro su copertina e mini player usano la stessa disponibilità e lo stesso comando locale. Con un brano precedente il comando salta a quello, sul primo riporta la posizione a zero. Il collaudo dei gesti sui dispositivi è nella lista E4.

## Accesso Spotify nella prova

Spotify torna a un indirizzo locale del telefono, `http://127.0.0.1:5588/login`. L’app che ha iniziato l’accesso tiene aperta la porta per il tempo necessario. I filtri Spotify sono indipendenti da questo passaggio. Le due app possono quindi restare installate e l’accesso nella copia E4 si fa mentre l’app vera è già collegata. Avviare due accessi contemporaneamente causerebbe una contesa sulla stessa porta. L’accesso effettivo, anche quello con l’app Spotify personale per le funzioni Web API, lo fa Alessio. Se occorre la configurazione personale, la copia E4 la riceve dal suo schermo di configurazione. [Regole di Spotify per gli indirizzi di ritorno](https://developer.spotify.com/documentation/web-api/concepts/redirect_uri)

Per vedere il colore di Pampa Store su una copia E4, serve uno Store compatibile con la stessa firma. Per l’unica sessione di collaudo la coppia E4 sarà firmata con `-PsignDebugWithRelease=true` dalla cartella principale. Il comando è nella [lista di collaudo E4](PROVE-E4.md).

## Interruttore sperimentale di Soloist

La R22 ha già il **Laboratorio** locale (F8.24). Un’app dichiara un `FluidExperiment` con chiave stabile, titolo e descrizione. Si crea un solo `FluidLab.create(context, esperimenti)` nell’applicazione. `FluidLabRow` apre `FluidLabPage` dalle impostazioni e l’engine salva la scelta sul telefono. Il codice legge `lab.isEnabled(esperimento)`. Per una scelta fissata per l’intero processo, `FluidExperimentApplies.NextLaunch` la applica all’avvio successivo e la pagina lo dice. Il Laboratorio funziona senza rete. [Scheda Laboratorio](../../../engine/skill/fluid-engine/references/componenti/impostazioni.md#il-laboratorio-fluidlab-fluidlabpage-fluidlabrow-f824)

La sezione **Funzioni sperimentali** di F8.92 (FY-01) è collegata al Laboratorio dell’app in Impostazioni → App, dopo tema e vetro. Il registro delle funzioni è in `SquareApplication.experimentLab`. La sezione appare quando il registro contiene almeno una funzione visibile. Il lavoro Soloist S6 dichiarerà la prima funzione, spenta di serie, con `FluidExperimentRequirement.Arm64` e `confirmBeforeEnabling = true`. La chiave Kotlin è `soloist`. Il Laboratorio ne ricava `experiment.soloist.off` e `experiment.soloist.hidden` per il manifesto remoto. La dichiarazione avrà parole in inglese e italiano. [Scheda del Laboratorio](../../../engine/skill/fluid-engine/references/componenti/impostazioni.md)

L’orchestratore ha confermato il commit R24 il 4 dicembre dopo 15.191 prove dell’engine. Le due cadute della galleria sono passate alla riesecuzione. Le verifiche eseguite su Fluidify sono riportate sotto.

## Report dei problemi per A3

`engine-feedback` offre «Segnala un problema» in Impostazioni → Informazioni. `FluidFeedbackHost` sta sopra le pagine, così la capsula di cattura resta disponibile mentre si raggiunge la schermata con il problema. Si può scrivere cosa è successo, allegare uno screenshot e scegliere cosa mettere nello ZIP. Il foglio Condividi dell’engine offre «Salva in File» e le app di condivisione installate. [Scheda feedback](../../../engine/skill/fluid-engine/references/moduli/feedback.md)

`engine-diagnostics` parte con la raccolta spenta. La persona può attivarla da Informazioni, aprire la pagina dell’engine per leggere i rapporti e cancellarli. `endpoint = null` tiene la raccolta sul telefono. La diagnostica legge dallo stesso Laboratorio quali funzioni sperimentali sono accese. Gli ultimi arresti e le funzioni sperimentali possono entrare nel report ZIP se la persona li include durante la preparazione. [Scheda diagnostica](../../../engine/skill/fluid-engine/references/moduli/diagnostics.md)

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
| `fy-a3-r23-cablaggio` | PASS | Compilate app e Wear con feedback e diagnostica. Verificato il manifesto debug. Test dei moduli engine con Java 21, feedback 14/14 e diagnostica 44/44. |
| `fy-a3-r23-ui` | PASS | Quattro prove dell’app. La riga apre il report, il testo abilita «Prepara il file ZIP» e l’opzione GitHub è assente. Passano anche ricerca di Libreria in griglia ed elenco e comandi del mese. |
| `fy-a3-c20` | PASS | Tre prove del comando del player. Primo brano riavviato, brano successivo riportato al precedente, coda vuota senza richiesta di salto. |
| `fy-a3-r23-apk` | Terminato | Gradle ha restituito il posto quando è arrivato il commit confermato della R24, prima dell’assemblaggio. |
| `engine-doctor.ps1 -AppRoot .` su R24 | PASS | Versioni, moduli allineati e sottomodulo pulito al commit `4ee0b3d`. |
| `fy-a3-r24-finale` | PASS | APK debug E4 per telefono e orologio, archivio core e sei manifest. Eseguite 7 prove dell’app, 199 Wear, 14 feedback e 48 diagnostica. Riutilizzati e verificati gli XML di core 58/58 e protocollo 95/95. Java 21, 5 min 9 s. |
| Verifica dei due APK R24 | PASS | Stessa identità E4 e stesso certificato verificato con `apksigner`. Filtri Spotify riservati al manifesto di release del telefono. Provider ZIP con autorità propria di E4. |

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

- [FY-02](RICHIESTE-FY.md) è chiusa con la [R25](R25.md), che ha portato anche F8.94. FY-03 è ritirata. Sul polso il lettore vuoto usa Iris dalla [R28](R28.md).
- La verifica sui dispositivi si fa in un’unica sessione dopo l’unione di A3 e W1. La [lista di collaudo E4](PROVE-E4.md) contiene i passi, i tempi e il comando di compilazione con la firma di rilascio.
