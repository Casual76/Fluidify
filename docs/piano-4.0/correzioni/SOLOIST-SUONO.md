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

## Giro 2 dopo le revisioni

Ramo `t3/fluidify-soloist-giro2`, base `0c2820d6`. Ho riletto le due revisioni S25 e gli esiti del 15 dicembre. Le decisioni qui sotto sostituiscono quelle del primo giro per S2 e S3. Ho lavorato sulla VM, con il sottomodulo `engine` fermo a R38. Non ho installato APK. Il client Spotify, la rete, il servizio di riempimento e l’audio fisico dell’S25 restano da verificare sul telefono.

### Riproduzione e prove prima della correzione

**Astra 1 · Pausa durante la riconnessione.** Su `0c2820d6` l’uscita di Robolectric restava in riproduzione dopo perdita temporanea, perdita definitiva e scollegamento delle cuffie. Se la chiamata finiva prima della riconnessione arrivava una lista di comandi vuota invece di Pausa e Play. Se il canale cadeva dopo l’invio ma prima della risposta, la seconda connessione non riceveva la pausa. Prima della prima risposta al Play si poteva anche perdere il focus già ottenuto.

Ora il callback di Android blocca il PCM e libera subito la traccia audio con i campioni in attesa. Il lettore continua a svuotare il tubo alla velocità della musica. Un pacchetto in corso, un nuovo formato, Resume o Flush non possono riaprire l’uscita. Il processo conserva la richiesta di pausa anche quando Media3 disabilita i comandi. La invia sul canale autenticato, una volta per connessione fino alla conferma o a un nuovo Play. Un vecchio stato «playing» non riattiva l’uscita. Se la chiamata è già finita può seguire una sola ripresa. Perdita permanente e cuffie scollegate la annullano. Le prove in `SoloistLostListPlayerTest` usano il player e l’engine dell’app, un processo e un WebSocket finti, pacchetti PCM e l’AudioTrack di Robolectric.

**Astra 2 · Chi riparte dopo la chiamata.** La prova in `PlaybackServiceReviewTest` trovava già un `SoloistPlayer` nella sessione durante la chiamata, mentre il diritto di ripresa era rimasto a librespot. Ho scelto di rinviare il cambio. Finché librespot ha quel diritto, il servizio mantiene il player e ferma un’eventuale prova in corso. Al ritorno del focus riparte librespot. Il servizio riprova il passaggio quando il player comunica che sta suonando. La prova attraversa il vero `PlaybackService`, la sessione Media3 e i due player, con i comandi nativi simulati. Due notifiche di ritorno del focus producono un solo Play. Solo dopo la conferma del brano e dell’uscita audio passa a Soloist.

**Astra 3 · Adozione in ritardo.** Nel ramo iniziale Spirc eseguiva direttamente `handle_adopt`. Ho isolato quel passaggio senza cambiare la decisione. La prova otteneva due attivazioni, durante la prova di Soloist e dopo il cambio, invece di zero. Ora `adopt_now` conserva la generazione del passaggio da prima della lettura della coda. La verifica prima di inviare la richiesta e Spirc la ricontrolla quando esegue il comando. Il controllo e l’attivazione usano lo stesso blocco, che si libera prima di attendere la rete. Anche le opzioni appartengono alla richiesta. Una richiesta annullata non lascia la coda segnata come adottata. La prova Rust prepara la richiesta reale sul secondo brano, verifica il rifiuto anche dopo il ritorno a librespot e l’accettazione di una richiesta nuova.

**Opus 1 e Astra 7 · S2.** Prima mancavano URI e URL. Il finto Soloist rifiutava il comando con `uri=''`. Ora il Play per una lista interna usa il brano scelto come `uri` e `context://` seguito dallo stesso URI come `url`. La pagina contiene tutta la lista, con indice, posizione e ripetizione. Il riferimento al brano vale solo per quel Play.

- `PlaybackServiceReviewTest` salva 30 brani, ripristina la coda tramite il servizio, sceglie Soloist e preme Play dalla sessione. Il destinatario finto legge il JSON di Connect. Con `spotify:internal:fluidify` restituisce il rifiuto del 15/12 e `playback_error`. Richiede anche un collegamento coerente, come suggerisce `load_context_from_tracks`. Con il comando corretto restituisce lo stato del brano all’indice 20, a 12.345 ms. Per nove secondi simulati avanzano il tempo e le scritture PCM. Librespot resta fermo, senza un nuovo caricamento, Play o recupero della sessione.
- `let_go_tests` copre separatamente il confine nativo. Il dispositivo finto non conferma il caricamento. La prova aspetta la conclusione del vero controllo di 2,5 s sul player Rust. Con Soloist attivo non arrivano richieste di riproduzione, caricamenti o avvii. Dopo la restituzione a librespot, lo stesso controllo avvia il brano sintetico locale. Nessuna richiesta a Spotify.
- La risposta positiva del finto Soloist è un’ipotesi da verificare sul Galaxy. Il rifiuto del collegamento interno è documentato sul telefono. Quello di una lista senza collegamento è una precauzione della prova.

**Opus 2 e Astra 4 · Contesto pubblicato da librespot.** La prova precedente restituiva `spotify:track:now` anche senza contesto. Ho tolto `published_context` e ripristinato il comportamento precedente a `18e588e4` sia nel caricamento sia nell’adozione. Una lista senza contesto resta esplicita, una playlist mantiene il suo URI. La prova Rust controlla entrambe le forme. Non ho cambiato Autoplay. Il segnaposto `spotify:web-api` può quindi ricomparire nello stato di librespot. Viene filtrato nel Play diretto a Soloist.

**Opus 3 e Astra 6 · Contesti e copie dello stesso brano.** La radio `spotify:station:artist:x` diventava nulla. Dopo l’aggiunta di una seconda A in A, B, C, la scelta della seconda copia inviava ancora l’URI della prima. Adesso si scartano solo il vuoto, `spotify:internal:*` e `spotify:web-api`. Radio, raccolta, podcast e gli altri contesti reali rimangono. In una lista esplicita Connect riceve solo l’indice se il brano compare più volte, anche fuori dal passaggio fra player. `SoloistQueueTest` e `SoloistExtrasTest` verificano le copie, un brano unico e le modifiche della coda.

**Astra 5 · Ascoltatore del focus.** Una perdita tardiva causava due pause nei due player della sessione seguente. Ora l’ultimo rilascio ritira l’ascoltatore e prepara una nuova richiesta. Un evento della richiesta vecchia viene ignorato. `SharedAudioFocusTest` riusa lo stesso controller, aggiunge una seconda uscita e verifica sia le zero pause tardive sia le due pause corrette da una perdita attuale.

### Guida e registro

- **Astra 8.** La prova precedente guardava solo il flag. Ho esteso `SoloistSaltoEsteticoTest` con il costruttore Android di `AssistStructure.ViewNode` e la chiamata `dispatchProvideAutofillStructure` dalla radice, con e senza le viste non importanti. Dopo l’incolla, interrogando direttamente la vista interna si vede il suo identificatore. Nella struttura della finestra mancano invece gli identificatori del campo, il testo, il valore e il campo compilabile. Questa prova è passata già sulla base. Non ho cambiato `SoloistGuideSheet.kt` né l’interfaccia degli AirPods.
- **Opus 5 e 6.** La copia del registro non riportava lo scarto. A Roma le prove verificano adesso `+01:00` a dicembre e `+02:00` a luglio. La segnalazione di assistenza resta in UTC. La riga `[probe] [linux] Pipewire initialization failed!!` era ancora un errore. La ricerca nel testo la riconosce come avviso. Restano errori quelli di scrittura e di PulseAudio.
- **Opus 4 e Astra 9.** Nel controllo iniziale delle otto lingue mancavano i requisiti nell’avviso, la frase sulla distribuzione nel passo di download e l’indicazione che la dissolvenza è spenta. Ho ripristinato account Spotify e chiave personale creata sul sito, precisato che Spotify non prevede quest’uso e che Fluidify scarica Soloist da Spotify e non lo distribuisce mai. La prova legge le risorse nelle otto lingue. Il confronto degli XML conferma tre stringhe cambiate e una rimossa per lingua. `soloist_page_summary` era ancora usata nella lista delle Impostazioni con Soloist attivo. Ho tolto il sottotitolo solo da quella riga e rimosso la chiave come richiesto.
- **Opus 7.** Il rapporto mancava nel commit esaminato dai revisori. Era già presente in `0c2820d6`. Ho conservato il primo giro e aggiunto questa sezione.

### Prove intermittenti

Il lettore del registro lavora su un altro thread. Il primo segnale di account diverso precede l’arresto, che azzera lo stato prima di pubblicare il motivo definitivo. Il primo tentativo di connessione è visibile prima che sia stato programmato il ritentativo. Le prove potevano leggere lo stato in mezzo a queste operazioni o far partire troppo presto l’orologio simulato.

Ho ripetuto i tre casi originali 50 volte in JUnit. Un fallimento su 150, sull’account. Forzando la lettura intermedia ho ottenuto `NOT_SIGNED_IN` invece di `OTHER_ACCOUNT`. Con il primo collegamento finto rallentato di 100 ms e la vecchia attesa, il primo intervallo misurato era 1.000 ms invece di 500 in entrambe le prove. Ora la lettura avviene fra due eventi completi, con lo stesso blocco usato dall’engine. Il limite di attesa usa il tempo monotono. La verifica degli intervalli è più stretta e controlla i millisecondi esatti. Le tre prove corrette hanno superato 20 ripetizioni ordinarie su 20 e altre 5 su 5 con il rallentamento, in totale 75 esecuzioni. Le attese artificiali servivano solo a riprodurre il problema e sono state tolte.

### Corse sulla VM

Java 21, `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`. Ogni corsa Gradle è passata da `gradle-slots` con `bash gradlew.lf -Pkotlin.daemon.jvmargs=-Xmx4096m --max-workers=2 --no-daemon --no-watch-fs --no-build-cache --continue`. Le due corse complete usano i task indicati nel primo giro. Per evitare che una configurazione sovrascriva i risultati dell’altra, la corsa senza Soloist usa una copia dei sorgenti nella cartella di build, senza un secondo checkout. Ho confrontato i file modificati e contato gli XML di ciascuna corsa.

| Corsa | Risultato |
|---|---|
| `solo-g2-rosso` con codice di produzione `0c2820d6` | 172 prove, 17 fallite. 10 nell’app e 7 in Soloist. Due fallimenti erano nelle prove temporanee che forzavano i tempi. Ho verificato i casi separatamente in JUnit come descritto sopra. |
| `solo-g2-mirata` | 132 su 132 in Soloist e 78 su 82 nell’app. In quattro prove la ricerca del metodo PCM trovava anche un metodo generato da Kotlin. Ho specificato il parametro `PcmPacket`. |
| `solo-g2-pcm` | 31 su 31 in `PlaybackServiceReviewTest` e `SoloistLostListPlayerTest`, comprese le quattro prove precedenti. |
| `cargo test --lib` in `native` | 64 su 64, nessuna ignorata. |
| `solo-g2-con`, prima corsa completa | APK, manifest e gli altri quattro moduli riusciti. Nell’app, al terzo avvio di `InotifyInstancesTest`, Robolectric non trovava più la directory temporanea `dev.pampa.fluidify.e4-dataDir`. Processo uscito con codice 10 dopo 1.629 prove dell’app. Ho ripetuto i task con una directory temporanea dedicata alla JVM, senza escludere prove o modificare quel test. |
| `solo-g2-senza`, senza Soloist | **3.060 su 3.060** in 418 classi, 2.856 in app e 204 in Wear. Manifest release superato. Nessun errore o salto. 19 min 45 s, coda 41 min 37 s. |
| `solo-g2-con2`, con Soloist | **3.499 su 3.499** in 469 classi. 2.856 in app, 204 in Wear, 97 in wear-protocol, 279 in soloist e 63 in core. Nessun errore o salto. 16 min 6 s, coda 25 min 6 s. |

Codice verificato `e4ac3f6f`. Nella ripetizione con Soloist ho impostato anche `java.io.tmpdir` su una cartella dedicata tramite `JDK_JAVA_OPTIONS`. Gradle ha rieseguito tutta la suite dell’app. I due APK debug, il controllo dei componenti del manifest release e le altre quattro suite, riusciti nella prima corsa completa, erano aggiornati (`UP-TO-DATE`). Il core è stato compilato per `arm64-v8a` e `armeabi-v7a`. I dodici avvii di `InotifyInstancesTest` sono passati in entrambe le configurazioni. Non ho individuato chi abbia rimosso la cartella temporanea nel primo tentativo.

In entrambe le corse verdi ricompare la riga troncata del primo giro, `Exception in thread "DefaultDispatcher-worker-… @coroutine#54965"`. Non riporta una causa e non compare negli XML. Non l’ho attribuita a una prova specifica.

### File toccati nel giro 2

| Modulo | File |
|---|---|
| `app` | `PlaybackService.kt`, `SoloistLink.kt`, `SettingsScreen.kt`, `strings_soloist_ui.xml` in en, it, de, es, fr, hi, pt e tr |
| `app`, prove | `PlaybackServiceReviewTest.kt`, `SharedAudioFocusTest.kt`, `SoloistLostListPlayerTest.kt`, `SoloistTestFeed.kt`, `SoloistSaltoEsteticoTest.kt` |
| `core` | `AudioFocusController.kt`, `LibrespotPlayer.kt` |
| `native` | `src/engine.rs`, `src/let_go_tests.rs`, `vendor/README.md`, `vendor/librespot-connect/src/model.rs` e `spirc.rs` |
| `soloist` | `SoloistAudio.kt`, `SoloistEngine.kt`, `SoloistExtras.kt`, `SoloistLog.kt`, `SoloistMessages.kt`, `SoloistOutput.kt`, `SoloistPlayer.kt`, `SoloistScreens.kt` |
| `soloist`, prove | `SoloistEngineTest.kt`, `SoloistExtrasTest.kt`, `SoloistLogTest.kt`, `SoloistQueueTest.kt`, `SoloistScreensTest.kt` |
| Documentazione | Questo rapporto, `docs/piano-4.0/correzioni/SOLOIST-SUONO.md` |

### Bozza FY per Fluid Engine

**Titolo** — Escludere un singolo campo segreto dal riempimento automatico Android.

**Problema** — In Fluidify la chiave personale di Soloist viene incollata in un `FluidTextField(secret = true)`. Sul Galaxy S25 Proton Pass ha proposto di salvarla come password. La maschera nasconde i caratteri sullo schermo. La vista Compose può ancora offrire al servizio di riempimento il campo virtuale e il suo identificatore. L’app isola questo solo campo in una vista Android dedicata.

**Richiesta** — Aggiungere a `FluidTextField` una scelta esplicita per escludere un campo dal riempimento e dal salvataggio automatici, anche quando il servizio chiede le viste non importanti. Conservare il comportamento attuale come predefinito per i normali moduli di accesso. Evitare di annullare la sessione dei campi vicini. Mantenere maschera, selezione, incolla, tastiera, TalkBack e messaggio di errore. Documentare come usarla per una chiave personale.

**Verifica** — Nella stessa schermata mettere un campo compilabile e una chiave fittizia esclusa. Leggere la struttura di autofill della finestra prima e dopo l’incolla, anche con `AUTOFILL_FLAG_INCLUDE_NOT_IMPORTANT_VIEWS`. Il campo normale resta compilabile. Per la chiave non devono arrivare un `AutofillId` utilizzabile, il valore o il testo. Provare conferma, uscita e rotazione con un servizio attivo. Il servizio non deve proporre di riempire o salvare la chiave.

### Cosa guardare sul Galaxy S25

1. Usare una build firmata localmente e conservare l’abbinamento. Con le cuffie collegate riprendere dal mini player una coda salvata di 30 brani, indice 20 (ventunesimo brano), a circa 12 s. Annotare brano, posizione e uscita audio. Verificare suono e avanzamento dopo 2,5 s, dopo 8 s e per almeno due minuti. Fermare per altri due minuti. Cercare nello stesso intervallo `restored 30 tracks`, il Play di Connect, `playing` e `SQPCM`. Non devono comparire il rifiuto del Play con `failed to parse playlist link` o `playback_error`, il recupero `did not start the track`, un secondo avvio di librespot o un ritorno al primo brano. Annotare a parte eventuali `spotify:web-api` e `LoadLastTransferBlob` con ora e dispositivo attivo.
2. Controllare ordine, avanti e indietro, playlist e radio. Aggiungere una seconda copia di A in A, B, C e scegliere la seconda A. Il brano successivo deve essere C. Saltare da A a B in una coda interna, trasferire al PC e tornare. Controllare B e la posizione. Lasciare finire la lista con Autoplay spento, poi acceso, confrontando il comportamento di librespot con quello consueto.
3. Durante la riproduzione interrompere il solo canale di controllo mantenendo il flusso audio. Mentre è visibile «Riconnessione» provare separatamente una chiamata, una perdita definitiva del focus e lo scollegamento delle cuffie. Il suono si deve fermare subito, senza passare all’altoparlante. Dopo l’autenticazione verificare la pausa. Solo la chiamata può far ripartire il brano, una volta, anche se finisce prima della riconnessione. Ripetere con una pausa manuale o lo scollegamento durante la chiamata. Deve restare fermo.
4. Avviare librespot, iniziare una chiamata e rendere pronto Soloist durante la chiamata. Alla fine verificare una sola ripresa sul brano corretto, poi il passaggio a Soloist quando si sente l’audio. In `dumpsys audio` cercare una sola richiesta musicale. Dopo la dissolvenza librespot deve restare fermo, anche dopo una riconnessione. Verificare anche la restituzione a librespot.
5. Con Proton Pass attivo controllare l’incolla, il salvataggio e l’uscita dalla guida. Non deve apparire una proposta di riempimento o salvataggio. Evitare catture della chiave. Controllare gli avvisi di attivazione e download, la nota sulla dissolvenza, la riga nelle Impostazioni e l’ora in «Copia il registro». In Italia a dicembre lo scarto è `+01:00`. Il tentativo iniziale di PipeWire deve restare un avviso.
