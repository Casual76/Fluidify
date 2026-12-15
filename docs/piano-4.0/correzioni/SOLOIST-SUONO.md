# Soloist e il suono sul Galaxy S25 · 15 dicembre 2026

Ramo `t3/fluidify-soloist-suono`, base `527957f0`, codice provato `18e588e4`. Ho lavorato sulla VM con l’engine R38 invariato. Nessun APK installato. Le prove automatiche verificano le richieste ad Android e i comandi dei player. L’ascolto con gli AirPods e il comportamento di Proton Pass sul Galaxy restano da confermare. L’orchestratore ha riservato le correzioni emerse dalle revisioni a un giro separato.

## Prima della correzione

Ho scritto le prove e le ho eseguite prima di cambiare il codice che verificano.

- **S1.** Robolectric registra le richieste, ma non toglie il focus al client precedente. La prova ripete la perdita vista sul telefono a ogni cambio di ascoltatore fra tre controller reali. Con il codice di partenza le pause erano `[1, 1, 0]` invece di `[0, 0, 0]`. Fallivano anche l’ingresso di una seconda uscita durante il ducking e la sospensione di tutte le uscite durante una chiamata. In tutto 3 prove fallite su 4 in `SharedAudioFocusTest`.
- **S2.** Con 30 brani, indice 20 e posizione 12.345 ms, `SoloistQueueTest` ha trovato `"spotify:internal:fluidify"` dove il comando non doveva avere un URI di contesto. Una prova fallita su 19. Due vecchie verifiche richiedevano proprio quell’URI, che Soloist rifiuta sull’S25.
- **S2, lato Rust.** Un recupero avviato prima del cambio di player era ancora autorizzato dopo il cambio. Per il caricamento e il salto la prova ha letto `(true, true)` invece di `(false, false)`. Una prova mirata, fallita.

## Riproduzione

### S1 · Focus audio

Librespot, Soloist e l’adattatore Exo usano una sola richiesta Android, un ascoltatore e un ricevitore per lo scollegamento delle cuffie. Il primo player chiede il focus, gli altri usano il permesso già ottenuto nella stessa istanza dell’app. Una nuova istanza parte senza permessi ereditati. Solo l’ultimo che esce lo restituisce. Per Soloist gli AirPods osservano lo stesso focus e la traccia audio esistente.

Una chiamata sospende tutte le uscite attive. Alla fine riparte una sola volta il player che aveva il brano. Durante la prova iniziale di Soloist è ancora librespot, dopo il passaggio è Soloist. Una pausa volontaria, una perdita definitiva o lo scollegamento delle cuffie annullano la ripresa. Durante la chiamata solo un Play esplicito può richiedere di nuovo il focus. Il ducking abbassa anche un’uscita che entra mentre il volume è già ridotto.

Le prove coprono i tre controller, l’adattatore Exo con librespot, il ritorno al volume iniziale, il rifiuto di Android, la chiamata durante il cambio, la pausa manuale, la perdita definitiva e lo scollegamento. Per Soloist uso il player Media3 con processo e canale di controllo simulati. Due prove preesistenti ora inviano la perdita dopo aver ottenuto il focus e verificano anche le chiamate tardive.

### S2 · Coda ripresa e passaggio di mano

Nel Play di Connect la pagina contiene i brani in ordine. Per una lista interna mancano sia `context.uri` sia `context.url`. Le playlist, gli album e gli artisti riconosciuti conservano il collegamento Spotify. Restano indice, posizione, ripetizione e scelta della copia corretta di un brano duplicato. Le prove leggono il JSON effettivo, anche dopo aggiunte, rimozioni e spostamenti.

Il controllo di librespot dei 2,5 secondi resta attivo per l’ascolto normale. Quando parte la prova di Soloist e quando Soloist prende il brano, il codice Rust annulla i recuperi precedenti con lo stesso meccanismo usato per i comandi del lettore. A fine dissolvenza la pausa ferma l’audio locale senza riattivare il dispositivo Connect di librespot. Mentre Soloist ha il brano, librespot non può riprenderselo con un caricamento tardivo o dopo una riconnessione. Al ritorno a librespot il servizio toglie il blocco prima di ripristinare la coda. La prova Rust controlla anche che il caricamento successivo possa ancora recuperare.

### S3 · `spotify:web-api` e ultimo trasferimento

Ho trovato un’origine del segnaposto in `load_context_from_tracks` di `native/vendor/librespot-connect/src/spirc.rs`. Librespot lo pubblica quando riceve una lista senza contesto. Ho corretto i due percorsi di Fluidify che pubblicano la lista, al caricamento e quando Connect riprende una coda già sul player. Se manca un contesto reale usano l’URI del brano come riferimento pubblico, come già faceva `publish_context`. La lista e la sua posizione restano esplicite. Il Play diretto a Soloist scarta anche i vecchi segnaposto. Una prova Rust verifica il riferimento pubblicato con e senza playlist.

`LoadLastTransferBlob` viene dal processo Spotify. Non ho trovato un Play periodico in Fluidify. Il controllo ogni 30 secondi aggiorna disponibilità, account e dispositivi. Al ritorno del canale si chiedono stato e coda. Una riga di registro sul recupero del trasferimento non invia un comando di pausa. Sull’S25 il processo arrivava comunque al FLAC. Non posso stabilire dalla VM il significato interno del codice 2 né se il tentativo ogni minuto leggesse uno stato vecchio o quello di un altro dispositivo. Non ho nascosto il messaggio.

## Pagina, guida e icona

- **S4.** Il tentativo iniziale di usare PipeWire che termina con `failed!!` resta nel registro come avviso. Non sostituisce più l’ultimo errore. Soloist prosegue con PulseAudio e `SQPCM`. La prova distingue il tentativo dagli errori di scrittura e di PulseAudio.
- **S5.** Pagina e copia del registro usano il fuso del telefono. Con `Europe/Rome`, le 13:54 UTC diventano 14:54 a dicembre e 15:54 a luglio. La sezione del rapporto di assistenza resta in UTC.
- **S6.** La vista interna di Compose dichiara sempre ad Android di partecipare al riempimento automatico. Adesso solo il campo della chiave ha un contenitore Android escluso, che non trasmette la struttura del campo. Al salvataggio e all’uscita dal passo si annulla la sessione di riempimento. Il campo segreto dell’engine rimane lo stesso. La prova controlla il contenitore e incolla un testo fittizio.
- **S7.** Lo stato pronto mostra «Collegato. Soloist è pronto.» anche quando rimane la goccia di conferma. La prova verifica il testo scelto per ogni fase e le risorse nelle otto lingue.
- **S8.** Ho tolto il filtro MAIN/LAUNCHER dalla pagina di prova. Rimane richiamabile per nome nei tipi debug e dev. Ho letto il manifest dell’APK debug con `apkanalyzer`. Solo `MainActivity` ha il filtro del launcher. Ho controllato anche i manifest release con e senza Soloist. In entrambi la pagina di prova è assente e solo `MainActivity` compare nel launcher.
- **Testi.** Ho accorciato la scheda, la guida, le note su qualità ed effetti, i messaggi di Jam e DJ e il rinnovo in italiano, inglese, tedesco, spagnolo, francese, hindi, portoghese e turco. La scheda italiana passa da 487 a 186 caratteri fra descrizione e avviso. Restano l’uso del player Linux sul telefono che Spotify non prevede, il rischio con gli aggiornamenti, dati, batteria e limiti audio. Ho confrontato chiavi, plurali e parametri dei 24 XML con la base. Nessuna differenza in questi elementi. Le licenze restano invariate.

## Prove sulla VM

Java 21, `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`. Ogni corsa Gradle è passata da `gradle-slots` con `bash gradlew.lf -Pkotlin.daemon.jvmargs=-Xmx4096m --max-workers=2 --no-daemon --no-watch-fs --no-build-cache --continue`.

### Corse durante il lavoro

| Corsa | Esito |
|---|---|
| `fluidify-suono-prima` sul codice di partenza | 23 prove, 4 fallite come descritto sopra. 11 min 15 s di Gradle, 131 s di coda |
| `cargo test --lib soloist_handover_revokes` prima della modifica Rust | 1 prova, fallita |
| `cargo test --lib` in `native` dopo la correzione | 63 superate, 0 fallite, 0 ignorate |
| `fluidify-suono-verifica` mirata | 277 prove di Soloist superate e 132 su 133 dell’app. 6 min 5 s di Gradle, 83 s di coda. Focus e incolla superati. Una prova segnalava che avevo tolto l’avviso «sperimentale» dalla riga Lossless. L’ho ripristinato nelle otto lingue mantenendo la prova |
| `fluidify-suono-con2` completa | APK e manifest riusciti, 5 prove fallite su 3.486, nessuna saltata. 23 min 27 s. Una chiedeva le parole dell’avviso per Soloist. Le altre quattro trovavano vuota la lista delle richieste nel nuovo AudioManager, perché il gestore aveva conservato un permesso dell’app precedente. Ho mantenuto espliciti il nome e il rischio nelle traduzioni, legato il gestore all’istanza dell’app e aggiunto una prova per due istanze distinte |
| `fluidify-suono-focus` mirata dopo questi due interventi | 111 prove in 21 classi, tutte superate, comprese le 5 di `SharedAudioFocusTest` e le 9 di `FluidifyExperimentsTest`. 3 min 46 s, 112 s di coda |

### Corse finali

Il riavvio della VM ha fatto scadere il primo ticket `fluidify-suono-con` mentre era in coda. Ho rilanciato lo stesso comando. Per i conteggi ho usato i risultati XML delle singole corse.

- Con Soloist, `-Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a :app:assembleDebug :wear:assembleDebug :app:checkReleaseManifestComponents :wear-protocol:test :soloist:testDebugUnitTest :core:testDebugUnitTest :wear:testDebugUnitTest :app:testDebugUnitTest`.
- Senza Soloist, `:app:checkReleaseManifestComponents :app:testDebugUnitTest :wear:testDebugUnitTest`.

| Corsa | Gradle | Coda | Risultato |
|---|---|---|---|
| `fluidify-suono-con3` con Soloist | 20 min 19 s | 66 min 8 s | **PASS**, 3.487 prove in 469 classi. 0 fallite, 0 errori, 0 saltate. APK debug di app e Wear generati. Controllo release già valido (`UP-TO-DATE`). Picco di RAM 8.925 MB |
| `fluidify-suono-senza` senza Soloist | 18 min 51 s | 41 min 7 s | **PASS**, 3.050 prove in 418 classi. 0 fallite, 0 errori, 0 saltate. Controllo release superato. Picco di RAM 9.752 MB |

Con Soloist, 2.846 prove di `app`, 204 di `wear`, 97 di `wear-protocol`, 277 di `soloist` e 63 di `core`. Senza Soloist, 2.846 prove di `app` e 204 di `wear`. Le cinque prove di focus condiviso passano in entrambe le configurazioni.

In entrambe le corse Gradle ha stampato una riga troncata `Exception in thread "DefaultDispatcher-worker-3 @coroutine#54965"` senza causa o traccia. Non ci sono errori negli XML né un nome di prova associato a quella riga.

## File modificati

| Dove | File |
|---|---|
| `core` | `AudioFocusController.kt` |
| `app`, riproduzione | `SoloistLink.kt`, `AirPodsExoOutput.kt` |
| `app`, guida e build | `SoloistGuideSheet.kt`, `src/soloistProbe/AndroidManifest.xml`, commento in `build.gradle.kts` |
| `soloist` | `SoloistMessages.kt`, `SoloistPlayer.kt`, `SoloistLog.kt`, `SoloistScreens.kt` |
| `native` | `src/engine.rs`, comprese le prove |
| Risorse nelle otto lingue | `strings_soloist_ui.xml` e `strings_soloist_s7.xml` in `app`, `strings_soloist.xml` in `soloist` |
| Prove di `app` | `SharedAudioFocusTest.kt`, `I04AudioFocusControllerRegressionTest.kt`, `I04PlaybackIntentRegressionTest.kt`, `AirPodsFocusAndPinnedSinkTest.kt`, `SoloistLostListPlayerTest.kt`, `SoloistSaltoEsteticoTest.kt` |
| Prove di `soloist` | `SoloistQueueTest.kt`, `SoloistExtrasTest.kt`, `SoloistLogTest.kt`, `SoloistScreensTest.kt` |

## Prossima prova sul telefono

1. Aprire la debug dal launcher. Deve esserci una sola icona di Fluidify per quella build. Tenere l’abbinamento esistente per la prova audio.
2. Con AirPods collegati, riprendere dal mini player una coda salvata, poi avviare una playlist Spotify. Verificare suono udibile e tempo che avanza oltre 2,5 e 8 secondi. Controllare brano, posizione, successivo e ordine. In `dumpsys audio` cercare una sola richiesta per la musica e nessuna perdita generata dal cambio di player.
3. Passare da librespot a Soloist durante un brano e tornare a librespot. Ripetere con Soloist spento, un download e un file locale. Ascoltare se si sovrappongono due brani o se il precedente torna dopo la dissolvenza. Controllare che un trasferimento al PC rimanga sul PC.
4. Provare una chiamata durante il cambio e una a regime. Alla fine la musica deve riprendere una volta sola. Ripetere con pausa manuale o cuffie scollegate durante la chiamata. Deve restare ferma. Verificare l’abbassamento e il ritorno del volume con un avviso di navigazione.
5. Lasciare il telefono in ascolto e poi in pausa per almeno due minuti ciascuno. Annotare se ricompare `spotify:web-api`, con l’ora, il dispositivo attivo e l’eventuale interruzione reale. Controllare che l’ora del registro coincida con quella del telefono e che PipeWire non appaia come ultimo errore.
6. Alla prossima configurazione controllare con Proton Pass attivo che l’incolla funzioni, senza proposta di riempimento o salvataggio. Verificare la frase sotto la goccia al termine dell’abbinamento. Non includere la chiave nelle catture.
