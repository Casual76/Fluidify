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

## Giro 3

15 e 16 dicembre 2026. Ramo `t3/fluidify-soloist-giro3`, base `5719e619`. Ho letto le revisioni di Opus e Astra su `origin/t3/fluidify-4` e verificato i punti sul codice. L’engine è rimasto a R38. Nessun APK della VM è stato installato. Le prove usano il ponte PCM dell’app e un AudioTrack di Robolectric. Il client Spotify sul Galaxy, il suono nelle cuffie e la tenuta della coda S2 restano da verificare sul telefono.

### Cosa succedeva prima e cosa cambia

1. **Pausa volontaria, Astra 1.** Con la caduta prima dell’invio arrivavano zero pause invece di una. Con la caduta prima della conferma ne arrivava una invece di due. Ora Pausa chiude subito l’uscita, scarta i campioni in attesa, annulla il diritto di ripresa e resta da inviare una volta per connessione fino alla conferma o al Play successivo. Si può mettere in pausa anche durante «Riconnessione». Ho cambiato la vecchia prova che richiedeva di ignorare il tasto. `SoloistLostListPlayerTest` e `SoloistReconnectPlayerTest` controllano anche lo stato mostrato e i pacchetti dopo un vecchio «playing».
2. **Trasferimento dal PC, Astra 2.** In `PlaybackServiceReviewTest`, durante la chiamata e prima di installare il player, un pacchetto da 10 ms a 48 kHz ha fatto salire le scritture da 904 a 905. Ora il ponte parte chiuso. L’account confermato da solo non apre l’uscita. Occorre il focus del player, anche per la prova durante il cambio. Al rilascio, alla pausa e alla perdita del brano l’uscita si richiude. Il test trasferisce la riproduzione dal PC durante la chiamata, manda formato, Resume e campioni e verifica che le scritture inizino solo dopo GAIN.
3. **Coda di Spirc, Astra 3.** Ho fermato la lettura della coda, chiamato Play e caricato il brano sintetico. Con il codice iniziale, dopo il passaggio a Soloist, Spirc leggeva `Adopt, Activate, Play, Activate, Load` e il dispositivo risultava attivo con un caricamento in corso. Ora attivazione, Play, Play/Pausa, salti, trasferimento richiesto qui e caricamento locale portano la generazione del passaggio. Il controllo si ripete prima di avviare il player dopo la risoluzione di un URI. Il blocco si libera prima di attendere la rete. Le richieste Connect in arrivo mantengono il proprio percorso. La prova in `let_go_tests` usa il vero ricevitore e il gestore dei comandi, senza rete. Copre anche il dispositivo già attivo, i comandi ancora in coda dopo il ritorno e il Play nuovo che deve riuscire.
4. **Chiamata durante la prova, Opus 2.** Dopo il Play della prova, con Soloist già attivo, LOSS_TRANSIENT e due GAIN producevano zero `takeOver`. Ora il servizio conserva la selezione interrotta e ricontrolla dispositivo, player, brano, indice, revisione della coda e comandi dell’utente. Se la selezione è ancora quella, librespot riprende l’account una volta. Quando il brano è fermo rimanda la coda alla posizione corrente. Un Play da solo può essere ignorato finché Spirc non ha eseguito l’attivazione. La prova passa dal servizio e dai due player.
5. **Ripresa, Astra 4–6 e Opus 3–4.** Prima bastava autenticarsi per mandare Play, anche col PC attivo, dopo un minuto o su un altro brano. Se il primo invio falliva si perdeva la ripresa. Alla prima autenticazione poteva partire anche una pausa superata. Ora un Play voluto o il ritorno del focus annullano quella pausa. La ripresa aspetta uno stato del canale corrente sullo stesso brano, controlla il dispositivo e mantiene l’uscita chiusa fino all’invio riuscito. Scade dopo 60 secondi dal ritorno del focus. Le prove coprono due cadute, cambio di brano, PC, dispositivo inattivo, scadenza, pausa prima dell’autenticazione e annullamento manuale. Nel verso opposto, con Soloist diventato indisponibile durante la chiamata, prima librespot restava fermo. Ora il servizio attende il ritorno del focus e passa la ripresa a librespot. Ho verificato anche una differenza fra elenco dei dispositivi e stato di Connect. Tolto Soloist dall’elenco, il suo vecchio ID veniva scambiato per quello di un PC. Il player conserva il proprio ID per il rientro. La prova del servizio confronta il vecchio ID e quello di un PC simulato.
6. **Posizione, Opus 5.** Nella prova il blocco avviene a 30.000 ms e Soloist dopo la riconnessione dice 40.000. Prima mancava il seek. Ora il player salva il punto ascoltato prima di svuotare la traccia e manda il seek a 30.000 prima del Play. Vale per lo stesso brano. Una scelta nuova o uno spostamento manuale invalidano il punto precedente.
7. **Confronto S2, Opus 1.** Prima il comando conteneva sempre il collegamento al brano e il file privato riportava il nome dell’account di prova. Ora le build debug e dev `.e4` offrono un interruttore. Nella release mancano il controllo e le sue risorse e resta il collegamento al brano. Le prove confrontano il JSON per 30 brani, anche senza collegamento, e verificano che i contesti Spotify veri restino invariati. Il registro completo della debug conserva il JSON del Play della lista interna e le risposte di riproduzione, coda ed errore con i soli campi utili. Tiene gli URI pubblici dei brani e degli episodi, maschera i contesti personali e filtra anche le righe del processo. Una prova usa un account fittizio, un ID di dispositivo, una raccolta personale e un errore che nomina l’account. Nel primo tentativo il filtro trattava i tre numeri di `SQPCM 1 48000 2` come un numero di telefono e copriva anche «initialization». Ora il registro riscrive soltanto i tre campi audio letti dal processo e conserva la parola tecnica. La prova controlla che un nome dopo i tre campi non passi. Il risultato della richiesta a Connect indica la consegna al servizio. Solo lo stato, la coda e l’ascolto possono confermare cosa abbia fatto Soloist.
8. **Altri riscontri.**
   - Astra 7. Prima `PipeWire write failed!!` diventava un avviso. Ho ristretto il riconoscimento a `Pipewire initialization failed!!`. La prova conserva come errori sia `write failed` sia `write failed!!`, anche se il tentativo iniziale ha più prefissi.
   - Astra 8. Ho rallentato temporaneamente il collegamento e la fine del processo finto. La vecchia attesa leggeva la porta prima che esistesse il callback e la finestra di 500 ms finiva col lettore ancora in corso. Le due letture delle porte ora usano il blocco dell’engine. Per «Dimentica» aspetto la fine del lavoro che legge il registro e scrive l’uscita, con un limite di cinque secondi. Ho tolto i rallentamenti.
   - Opus 6. La prova turca trovava «oluşturduğunuz» al posto di «oluşturduğun». Ho uniformato il «tu».
   - Opus 7. Simulando un’asserzione fallita nella vecchia prova rimaneva `spotify:track:1` al posto dell’URI vuoto. `Drop` ripristina brano, lista, contesto, riproduzione, adozione e proprietà del dispositivo anche quando la prova si interrompe. Le generazioni restano monotone.
   - **Riga troncata.** L’XML del giro 2 di `ReviewWrappedShareLifetimeTest` conteneva la seconda parte della traccia. Ripetendo con JUnit il solo metodo `pressingBackWhileTheShareSheetIsOpenClosesOnlyTheSheet` ho letto la riga intera, con il numero di coroutine 143 anziché 54965. `ShadowContentResolver.UnregisteredInputStream.read` lanciava `UnsupportedOperationException` durante `BitmapFactory.decodeStream`, chiamato da `FluidImageSample.bounds` per la miniatura in `FluidShareSheet`. Il foglio in R38 gestisce già il fallimento della miniatura con `runCatching`. La prova passava lo stesso. Ho registrato per l’URI fittizio uno stream nuovo sul PNG generato a ogni lettura, come nella prova di salvataggio.
   - **Sottotitolo richiesto dall’orchestratore.** `soloist_page_summary` mancava in tutte le otto lingue. Ho rimesso le righe di `a3d7a004`, prima della rimozione in `e4ac3f6f`. Il confronto esatto e la verifica della chiave unica negli XML passano 8 volte su 8. Il riferimento in `SettingsScreen.kt` arriverà dal ramo AirPods. Non ho modificato quella schermata, l’interfaccia AirPods o `SoloistGuideSheet.kt`.

### Corse sulla VM

Java 21, `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`. Ogni build è passata da `gradle-slots` con `bash gradlew.lf -Pkotlin.daemon.jvmargs=-Xmx4096m --max-workers=2 --no-daemon --no-watch-fs --no-build-cache --continue`. Le JVM delle due configurazioni hanno cartelle temporanee dedicate. La corsa senza Soloist usa una copia dei sorgenti nella cartella di build, senza un secondo checkout. Ho confrontato i file cambiati e contato i risultati XML separatamente.

| Prova | Risultato |
|---|---|
| `solo-g3-rosso` con codice Kotlin di produzione `5719e619` | 127 prove, 18 fallite. 12 in app e 6 in soloist. Incluse le due attese forzate. 9 min 8 s, coda 0 s. |
| Rust prima della correzione | 2 prove su 2 fallite con il ricevitore fermo e con l’asserzione simulata. Per osservare l’avvio ho letto lo stato di caricamento di Spirc. L’ID della richiesta arriva solo dopo l’evento del player. |
| Traccia Wrapped | La prova isolata in JUnit ha riprodotto il messaggio intero. Ho fermato la corsa diagnostica aggiuntiva `solo-g3-traccia` ancora in attesa del blocco della cache Gradle. La corsa mirata comprende tutte le prove della classe. |
| `solo-g3-mirata` | 281 su 281 in soloist e 104 su 105 in app. Il trasferimento dal PC passava da solo ma falliva dopo altri player. Una prova diretta ha trovato il focus ancora concesso dopo `release()`. Media3 richiede `COMMAND_RELEASE` anche per chiamare `handleRelease`. L’ho aggiunto in tutti gli stati, compresa la riconnessione. Ho aggiunto prove permanenti del rilascio e della pausa durante l’attesa dello stato. 6 min 2 s, coda 0 s. |
| JUnit dopo il rilascio | 42 su 42 insieme, compresa la verifica diretta del focus, con le classi del servizio, della pausa e della riconnessione. In più, 30 ripetizioni delle due attese, del registro S2 e del Play prima dell’autenticazione, 120 su 120. |
| `cargo test --lib` in `native/` | 65 su 65. Nessuna prova ignorata. 13,28 s di esecuzione. |

La prima corsa completa `solo-g3-con`, su `c4dc38ec`, ha superato 3.513 prove in 470 classi. 2.868 in app, 204 in wear, 97 in wear-protocol, 281 in soloist e 63 in core. APK e controllo del manifest riusciti. 19 min 9 s, coda 12 s. Non è ricomparso il messaggio di Wrapped. Ho trovato una traccia diversa nell’XML di `PlaybackServiceReviewTest`. Alla fine della prova, il metodo `release` rimetteva i comandi nativi veri prima che terminasse il lavoro di chiusura del tentativo di Soloist. `keepSounding(false)` cercava quindi `NativeBridge` su Robolectric e provocava `NoClassDefFoundError`. Ora la prova svuota gli eventi del thread principale, verifica la fine del lavoro e solo allora ripristina i comandi reali.

Le corse `solo-g3-con2`, `solo-g3-con3` e `solo-g3-senza` usano `3ee95046`, compresa la modifica Rust `24fde09e`. I task con Soloist sono `-Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a :app:assembleDebug :wear:assembleDebug :app:checkReleaseManifestComponents :wear-protocol:test :soloist:testDebugUnitTest :core:testDebugUnitTest :wear:testDebugUnitTest :app:testDebugUnitTest`. Senza Soloist sono `:app:checkReleaseManifestComponents :app:testDebugUnitTest :wear:testDebugUnitTest`.

| Corsa | Esito |
|---|---|
| `solo-g3-con2` con Soloist | APK e manifest riusciti, 645 prove superate negli altri quattro moduli. La compilazione delle prove dell’app si è fermata con `OutOfMemoryError: GC overhead limit exceeded`. Ho ripetuto tutti i task con una cartella separata per il processo Kotlin, mantenendo i 4 GB richiesti. |
| `solo-g3-senza` senza Soloist | **3.073 su 3.073** in 419 classi. 2.869 in app e 204 in wear. Nessun errore o salto. Controllo del manifest release superato. 27 min 37 s, coda 20 min 35 s. |
| `solo-g3-con3` e `solo-g3-senza2` | La compilazione con Soloist è riuscita. Prima del riavvio della VM ho visto un fallimento in `I14RecentProjectionTest` alla riga 78. La corsa si è interrotta prima del riepilogo. Il ticket senza Soloist è scaduto in coda. |

Al ritorno sull’account A la prova dei recenti controllava che la lista fosse stata svuotata. Nel frattempo il lettore in background poteva già avere ripubblicato l’archivio di A. Ho tenuto il blocco di `ListeningRepository` fra il cambio di account e il controllo della lista vuota. Poi la prova lascia pubblicare l’archivio e verifica gli stessi brani e conteggi di prima. Nessuna modifica alla gestione della cronologia nell’app. Oltre alle due corse complete ho ripetuto il singolo metodo 20 volte in JUnit, con 20 successi.

### Corse finali del 16 dicembre

Codice `53505487`. Ho confrontato i 41 file modificati fra le due cartelle di build. Il secondo controllo in `native/` con `cargo test --lib` è passato con 65 prove su 65 in 12,79 s. Con `aapt2` ho verificato il pacchetto debug `dev.pampa.fluidify.e4`, l’unica attività nel launcher, il testo italiano dell’interruttore e le otto traduzioni di `soloist_page_summary`. Il core è stato compilato per `arm64-v8a` e `armeabi-v7a`.

Durante `solo-g3-con4` ho trovato una `ConcurrentModificationException` in `AirPodsRepositoryTest.retiredEarGenerationCannotAddEvidenceToTheNextOwner`. La traccia riporta `ArrayList.Itr.next`. La lista degli eventi è sincronizzata, ma alla riga 90 la prova la percorre con `any` e alla 92 con `single` mentre l’osservatore può aggiungere righe. Nel ramo AirPods conviene leggere una copia presa sotto il blocco della lista. Ho lasciato intatti i file AirPods e mantenuto la prova nella suite.

| Corsa | Risultato dagli XML |
|---|---|
| `solo-g3-senza3` senza Soloist | **3.073 su 3.073** in 419 classi. 2.869 nell’app e 204 in wear. Nessun errore o salto. Controllo del manifest release aggiornato. 19 min 8 s, coda 1 min 9 s. |
| `solo-g3-con4` con Soloist | 3.513 su 3.514 in 470 classi. Solo la prova AirPods indicata sopra è fallita. Nessun salto. 21 min 23 s, coda 0 s. |
| `solo-g3-con5` con Soloist, stesso codice | **3.514 su 3.514** in 470 classi. 2.869 nell’app, 204 in wear, 97 in wear-protocol, 281 in soloist e 63 in core. Nessun errore o salto. 14 min 19 s, coda 18 min 42 s. |

In entrambe le configurazioni Gradle ha eseguito tutta la suite dell’app e riusato i risultati aggiornati degli altri moduli. Gli APK debug e il controllo del manifest release erano aggiornati. Non ho escluso prove. La prova AirPods è passata nella ripetizione e nella corsa senza Soloist. Resta il rischio di intermittenza descritto sopra. Nei due registri finali e negli XML dell’app non ho ritrovato né la riga troncata di Wrapped né l’errore di chiusura di `PlaybackServiceReviewTest`.

### File del giro 3

| Modulo | File |
|---|---|
| app | `PlaybackService.kt`, `SoloistLink.kt`, `SoloistSettings.kt`, `strings_soloist_ui.xml` in en, it, de, es, fr, hi, pt e tr |
| app, varianti | `SoloistQueueProbe.kt` in `src/soloistProbe` e in `src/release`, `strings_queue.xml` in `src/soloistProbe/res/values` e `values-it` |
| app, prove | `PlaybackServiceReviewTest.kt`, `SoloistLostListPlayerTest.kt`, `SoloistReconnectPlayerTest.kt`, `SoloistQueueProbeTest.kt`, `SoloistSaltoEsteticoTest.kt`, `ReviewWrappedShareLifetimeTest.kt`, `I14RecentProjectionTest.kt` |
| core | `LibrespotPlayer.kt`, `RemoteConnect.kt` |
| soloist | `SoloistPlayer.kt`, `SoloistAudio.kt`, `SoloistEngine.kt`, `SoloistMessages.kt`, `SoloistLog.kt`, `SoloistFullLog.kt`, `SoloistWords.kt` |
| soloist, prove | `SoloistAudioTest.kt`, `SoloistEngineTest.kt`, `SoloistQueueTest.kt`, `SoloistLogTest.kt` |
| native | `Cargo.toml`, `src/engine.rs`, `src/let_go_tests.rs`, `vendor/README.md`, `vendor/librespot-connect/Cargo.toml`, `vendor/librespot-connect/src/spirc.rs` |
| Documentazione | `docs/piano-4.0/correzioni/SOLOIST-SUONO.md` |

### FY per Fluid Engine · testo completo

**Titolo** — Coprire in prova la lettura delle miniature di condivisione quando lo stream non è disponibile.

**Contesto** — In Fluidify la prova di condivisione di Wrapped registra un URI di prova per un PNG. Senza stream, Robolectric lancia `UnsupportedOperationException` da `ShadowContentResolver.UnregisteredInputStream.read`. La decodifica passa da `BitmapFactory.decodeStream`, `FluidImageSample.bounds` e `FluidImageSample.atLeast`, chiamati da `fluidLoadThumbnail` in `FluidShareSheet`. In R38, `ShareThumbnail` usa già `runCatching` e un’immagine di riserva. La decodifica nativa in Robolectric può comunque stampare una traccia su due registri separati. Fluidify ha corretto la prova fornendo i byte del PNG a ogni apertura. La prova usa Robolectric. Resta da verificare il caso di un fornitore reale.

**Richiesta** — Aggiungere alla suite di `engine-ui` una prova di regressione per l’anteprima di riserva quando il fornitore non apre l’immagine o la lettura fallisce. Negli esempi di prova documentare che a ogni apertura serve un nuovo stream, perché la miniatura richiede due letture. Chiudere ogni stream, rispettare la cancellazione della coroutine e mantenere il limite di memoria del campionamento. Non scrivere l’URI o il contenuto del file nei registri.

**Prova di accettazione** — Con un fornitore finto provare un piccolo PNG valido, un’apertura che fallisce e una lettura che fallisce dopo l’apertura. Verificare entrambe le letture, dimensioni e decodifica. Il PNG valido produce una miniatura. Negli altri casi le azioni restano disponibili, Indietro chiude solo il foglio, nessuna eccezione rimane senza gestione. Chiudere anche durante la lettura e verificare che la miniatura non ricompaia dopo la chiusura.

### Galaxy S25 · prova del 16 dicembre alle 14

1. **Preparare il confronto.** Usare una debug `.e4` firmata localmente, conservare l’abbinamento e collegare le cuffie. Nella pagina Soloist delle Impostazioni, subito prima del registro, cercare **S2 · Collega il brano scelto**. Acceso è il giro 2, con `context.uri` del brano e `context.url` uguale a `context://` seguito dallo stesso URI. Spento è il giro 1, senza entrambi. Il cambio vale per il prossimo Play di una lista interna. Una pausa seguita da Play sullo stesso brano può mandare il solo comando WebSocket. Ricaricare la stessa lista per ottenere un nuovo Play di Connect. Il processo riparte con l’interruttore acceso. Annotare la variante prima di ogni tentativo.
2. **Leggere il riscontro.** Nella debug usare `adb shell run-as dev.pampa.fluidify.e4 cat files/soloist/soloist.log`. Dopo la rotazione guardare anche `soloist.log.1`. Cercare `S2 Play` e le successive righe `S2 Soloist`. La copia dalla pagina è il registro breve. La dev ha l’interruttore, il file completo è solo nella debug. Non allegare il registro grezzo o catture della chiave. Tenere solo le righe utili dopo averle controllate.
3. **Per ciascuna variante** riprendere dal mini player 30 brani salvati all’indice 20, brano 21, a 12.345 ms. Controllare lista completa, indice e posizione nel JSON. Ascoltare oltre 2,5 e 8 secondi, per due minuti e poi lasciare in pausa altri due. Cercare `playing`, `SQPCM` e la risposta a `get_queue` con i brani 22–30. Niente `failed to parse playlist link`, `rejecting play request`, `playback_error`, `did not start the track` o secondo avvio di librespot. Verificare il passaggio naturale 21 → 22, Indietro dal 21 al 20, la fine al 30 con Autoplay spento e il seguito con Autoplay acceso. Ripetere dopo caduta del WebSocket e riavvio di Soloist. Controllare la seconda A in A, B, A, C seguita da C e una playlist Spotify vera.
4. **Connect.** Dopo un salto guardare sul PC «In riproduzione da», brano, posizione e coda. Trasferire al PC, poi PC → Soloist → librespot. Verificare che l’uscita scelta rimanga tale e che non ci siano sovrapposizioni. Nel passaggio di una lista interna da librespot a Soloist annotare eventuali `spotify:web-api` e `LoadLastTransferBlob`, ora, dispositivo attivo e interruzione reale. S3 resta aperto.
5. **Interruzioni.** Durante una chiamata trasferire dal PC a Soloist prima che il player sia installato. Nessun suono fino al ritorno del focus. Ripetere la chiamata durante gli otto secondi di prova di Soloist e poi con Soloist in primo piano che diventa indisponibile. Verificare la ripresa una volta sola sul brano giusto. Controllare una sola richiesta musicale in `dumpsys audio`. Durante la riconnessione provare separatamente Pausa prima dell’invio e prima della conferma, scollegamento cuffie e perdita definitiva del focus. Il suono si ferma subito e resta fermo. Nessun passaggio all’altoparlante.
6. **Ripresa.** Chiudere la chiamata a canale caduto. Provare due cadute di seguito e una riconnessione dopo più di un minuto. Solo nel primo caso, se dispositivo e brano sono rimasti gli stessi, attendersi un seek al punto ascoltato e un solo Play riuscito. Ripetere col PC che prende la musica e con una pausa manuale durante la chiamata. Il telefono deve tacere. Provare il volume con la navigazione.
7. **Altri controlli.** Verificare l’icona singola, l’ora locale nel registro breve, l’avviso PipeWire e gli errori di scrittura. Al prossimo abbinamento provare incolla, salvataggio e uscita con Proton Pass attivo, senza proposta per la chiave. Controllare la frase dopo la conferma e, dopo l’unione col ramo AirPods, il sottotitolo della voce Soloist.
