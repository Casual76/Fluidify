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

## Giro 4

Ramo `t3/fluidify-soloist-giro4` dalla base comune `a4255852`. Ho usato gli esiti S2 e R1 del 16 dicembre e le due revisioni del giro 3. Prove sulla VM, senza installare nulla sul Galaxy. Le osservazioni sul telefono sono quelle del 16 dicembre. Le risposte al nuovo Play e l’ascolto fisico restano da verificare.

### S2 · Risultati di ricerca e altre liste interne

Con l’interruttore acceso il Play di Connect per una lista interna ha un solo brano nella pagina. URI e URL fanno riferimento a quel brano, l’indice nella pagina è zero e `seek_to` conserva la posizione. Fluidify mantiene la lista intera, compresi i brani precedenti e l’indice della copia scelta. Per tornare indietro oltre l’inizio della coda di Soloist manda un nuovo Play. Album, playlist, radio e altri contesti Spotify conservano la pagina completa e l’indice originale. L’interruttore della `.e4` resta acceso per impostazione iniziale. Spento invia la vecchia pagina intera senza URI né URL.

Il [protocollo WebSocket di Soloist](https://developer.spotify.com/personal/documentation/soloist/reference/websocket-api) accetta in `add_to_queue` un solo URI di brano. Dopo che Soloist dice di riprodurre la scelta, il player invia i brani successivi sullo stesso canale in ordine, una volta sola. Interroga la coda con `get_queue`, limite zero, perché gli aggiornamenti spontanei arrivano a dieci voci. Confronta gli URI in sequenza e ammette eventuali voci Autoplay dopo la lista. Ripete la lettura, senza aggiungere di nuovo i brani. Gli episodi non sono argomenti validi di `add_to_queue`. Una lista interna con episodi fra le voci da aggiungere torna per intero a librespot.

Un evento vuoto, compreso `item.uri=""`, lascia visibili brano e metadati in attesa di conferma. Se entro otto secondi mancano il brano o la coda attesa, il servizio può restituire la selezione a librespot. Controlla che il player e il comando siano ancora quelli, evita di ripetere subito lo stesso tentativo e rispetta una riproduzione passata a un altro dispositivo. Durante la prova del cambio è già librespot a tenere la sessione.

- `FixtureSoloist` legge soltanto il JSON e i comandi sul canale. Con i vecchi formati riproduce il brano ×3 e lo stato `idle` con coda vuota. Mantiene il rifiuto del collegamento interno del 15 dicembre. L’ipotesi da verificare sul telefono è che la pagina di un solo brano seguita dai comandi locali produca la coda richiesta.
- `SoloistLostListPlayerTest` usa il vero player, il motore e il canale simulato. Con 30 brani parte sia dal primo sia dal ventunesimo, seconda copia dello stesso brano, a 12.345 ms. Verifica le aggiunte, la lettura della coda, l’indice e ogni passaggio fino al trentesimo. Due risposte uguali non raddoppiano le aggiunte.
- `PlaybackServiceReviewTest` copre il ritorno a librespot dopo la risposta vuota e la playlist di 50 brani con posizione, ordine e nove secondi di PCM. `SoloistQueueTest` verifica i due JSON, le copie, i contesti reali e Indietro. `SoloistQueueProbeTest` aziona l’interruttore della debug. `SoloistEngineTest` controlla il contenuto del registro con dati fittizi.

### R1 · Avvio, primo Play e passaggio di mano

L’avvio del servizio già ascoltava l’account. Poteva però tentare di partire mentre Soloist stava ancora verificando i dati salvati. In quella finestra il motore non aveva un proprietario disponibile. Il completamento della verifica ora sveglia direttamente il servizio, come il ritorno della rete. Il periodo del controllo ordinario è 30 s, compatibile con l’attesa osservata. Mancano dati per attribuirle una causa unica.

- **Avvio anticipato.** Con funzione abilitata, account verificato, rete ammessa e qualità effettiva lossless il servizio può avviare Soloist una volta prima del Play. Dopo 60 s senza richieste, musica, abbinamento in corso o dispositivo Soloist attivo, lo spegne. Il controllo periodico non lo rilancia a ogni scadenza. Un Play autorizza di nuovo l’avvio anche con altre qualità. `SoloistEngineTest` controlla qualità, rete, account e abbinamento. `PlaybackServiceReviewTest` verifica con il tempo simulato il primo avvio, la scadenza e il Play prima o dopo la scadenza.
- **Primo Play dopo l’aggiornamento.** Ho riprodotto una sequenza sufficiente a lasciare il brano in pausa. In `let_go_tests` il player Rust ha un brano sintetico in pausa. Spirc ha in coda Adopt, Activate e Play. Se parte la prova di Soloist, la generazione cambia e i tre comandi decadono. Il player resta fermo. Rinviando la prova, lo stesso ricevitore avvia il brano. In Android una coda pronta ma ancora in pausa con Play richiesto aspetta la conferma di librespot prima del cambio. La prova del servizio preme il comando del mini player, fa tornare disponibile Soloist in quella finestra e controlla che il passaggio avvenga dopo l’evento di riproduzione. Non ho riprodotto un aggiornamento Android sulla VM.
- **Fine della dissolvenza.** `sounding` ricorda se il brano è già partito, anche in pausa. Non misura il PCM che esce. Quando Soloist possiede l’uscita e finisce `KEEP_SOUNDING`, il sink nativo scarta il PCM di librespot e il motore chiede Pausa al solo decoder locale, anche se la sessione sta già mostrando un altro dispositivo. La prova Rust controlla l’uscita durante la dissolvenza, la chiusura, l’evento di pausa del player e la riapertura alla restituzione. La prova Android controlla che la pausa segua il primo audio e che non venga inoltrata al PC.

### Revisioni e prove

| Punto | Correzione e riscontro |
|---|---|
| Opus N1 e Astra 4 | Il comando dell’utente toglie subito `KEEP_SOUNDING` senza aspettare la chiusura del Play in rete. Il salto ricarica la selezione esatta perché Spirc può avere già ceduto la coda. In Rust Avanti e Indietro controllano il permesso prima di `leaving()`. Due prove del servizio bloccano l’invio e verificano l’indice e il Play del caricamento. La prova Rust verifica sia il rifiuto a uscita aperta sia la consegna dei due nuovi salti. |
| Opus N3 | Il player salva il punto solo con una posizione nota e lo invalida quando, in pausa, arriva uno spostamento. `SoloistLostListPlayerTest` controlla l’assenza di seek sia senza posizione sia dopo il salto da 30 a 77 s da un altro controller. |
| Opus N4 e Astra 7 | Spirc risolve l’URI con una coda di risoluzione separata. Dopo l’attesa riprende il permesso prima di toccare il contesto, le pagine e le opzioni. Una revoca esce senza `notify()`. La prova cambia il permesso al secondo controllo e verifica URI originale, shuffle, ripetizione e orario dell’ultima notifica. |
| Astra 1 | La riconnessione conserva il Play richiesto. La prova preme `togglePlay` prima del primo riscontro con PCM in corso e canale caduto. Il suono si ferma subito e il nuovo canale riceve una pausa. |
| Astra 2 | Al ritorno del focus e su ogni nuovo canale il player chiede `get_state`. Il motore registra il contatore di ricezione sotto il blocco del canale. Serve una risposta successiva. La prova passa da A a B con il solo `track_changed` e verifica che la ripresa aspetti lo stato di B. |
| Astra 3 | Il servizio ricorda la prova interrotta e il dispositivo fino alla decisione sulla ripresa. La prova fa arrivare l’attivazione prima e dopo l’interruzione e invia due GAIN. Librespot recupera una sola volta. Rimane la prova distinta con un trasferimento da PC. |
| Astra 5 | La ripresa resta in attesa dopo l’accodamento nel WebSocket. Un secondo canale può confermare la riproduzione o riprovare se è ancora in pausa. Le prove simulano cadute prima e dopo la consegna, senza un secondo seek se il brano è già ripartito. Restano scadenza, pausa volontaria e controlli di brano e dispositivo. |
| Astra 6 | La pausa libera la traccia con i campioni in attesa. Il Play manuale con un punto salvato mantiene chiuso il PCM fino alla conferma di riproduzione nella posizione attesa. La prova invia campioni anche prima del seek, dopo `command_result` e con posizione ancora a 44 s. L’uscita riprende solo al riscontro vicino a 30 s. |

Le prove native per N1, N4 e fine della dissolvenza fallivano tutte e tre prima delle modifiche. Il salto chiudeva l’uscita, il contesto diventava vuoto e il PCM di librespot restava abilitato.

### Prossima prova sull’S25

1. Conservare l’abbinamento e aggiornare la debug sul posto. Con lossless attivo e rete disponibile riaprire l’app. Nel registro Android confrontare gli orari di `R1 Soloist start, warmup=true`, `R1 Soloist ready=true` e del primo Play. Ripetere senza ascoltare per oltre un minuto e cercare `R1 Soloist idle after warmup`. Nessun nuovo avvio periodico prima del Play.
2. Riprendere dal mini player sia subito sia dopo il riavvio di Soloist. Se parte librespot, controllare che il primo Play arrivi al decoder e che, dopo il passaggio, compaia `R1 Soloist owns output: librespot PCM muted` con `local pause queued=true`. Verificare anche la pausa locale e l’ascolto in cuffia.
3. Nella pagina Soloist lasciare acceso **S2 · Collega il brano scelto**. Scegliere il brano 21 di 30 dai risultati di ricerca. Nella debug leggere in privato `files/soloist/soloist.log` e, se ruotato, `soloist.log.1`. Cercare `S2 Play ON index=20 size=30`, poi il brano scelto in riproduzione, nove aggiunte e `S2 queue confirmed`. Confrontare gli URI in `upcoming` dal 22 al 30 e ascoltare il passaggio naturale. Provare Indietro e una seconda copia dello stesso brano.
4. Spegnere l’interruttore e ricaricare la stessa lista. Se ricompare `idle`, verificare che rimangano titolo e copertina e che librespot riprenda la selezione. Distinguere `S2 no start` da `S2 queue mismatch`. Riaccendere l’interruttore. Riprovare il Daily Mix e verificare la pagina completa del Play di tipo `context`. Non condividere registri grezzi né catture di dati personali.
5. Durante la prova di Soloist premere Avanti e Indietro, poi ripetere con una chiamata. A regime simulare la perdita del canale, usare Pausa prima del primo riscontro, provare una chiamata dopo il cambio di brano e un trasferimento al PC. Controllare che la ripresa sia unica, nella posizione giusta, e che il telefono taccia quando suona il PC.

### Confini e verifiche sulla VM

In `SquareApp.kt` è cambiata soltanto la riga 3569. Ho reso `internal` la funzione `Player.togglePlay()` per usare nella prova lo stesso pulsante del mini player. Il corpo è identico. Nessuna modifica a `PlayerState.kt`, AirPods, `engine/`, manifest di distribuzione, Pathfinder o icona.

Codice nativo `e18a5b66`, integrazione Android e prove `fe4a9e3d`. Java 21, `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`. Ogni corsa Gradle è passata da `gradle-slots` con `bash gradlew.lf -Pkotlin.daemon.jvmargs=-Xmx4096m --max-workers=2 --no-daemon --no-watch-fs --no-build-cache --continue`, con cartelle temporanee distinte per le JVM. Ho usato per la variante senza Soloist una copia dei sorgenti nella cartella di build e confrontato i 24 file di codice, risorse e prove con quelli del ramo.

La corsa mirata `solo-g4-mirata` ha superato 397 prove su 398. Le 283 del modulo Soloist e tutte le 29 di `PlaybackServiceReviewTest` sono passate. Nell’app è fallita `newSocketConfirmsDeliveredPlayWithoutAnotherSeek`. L’ho aggiunta durante la compilazione. Con `javap` ho verificato che il modulo già compilato non aveva ancora il campo che registra l’invio precedente. Il controllo finale comprende il caso di conferma sul nuovo canale e quello di ripetizione del Play perso.

### Corse complete del giro 4

| Corsa | Risultato | Durata | Attesa in coda |
|---|---|---|---|
| `solo-g4-con` con Soloist | **3.603 su 3.603**, 475 classi | 33 min 28 s | 8 min 22 s |
| `solo-g4-senza` senza Soloist | **3.160 su 3.160**, 424 classi | 34 min 9 s | 4 min 9 s |
| `cargo test --lib` in `native/` | **69 su 69** | 13,76 s di esecuzione | — |

Ho contato gli XML delle due corse separatamente. In entrambe sono passate le 2.956 prove dell’app e le 204 di Wear, compresa la verifica del Play già consegnato sul canale precedente nell’app. Con Soloist si aggiungono 97 di wear-protocol, 283 di soloist e 63 di core. Zero fallimenti, errori o prove saltate. Nessuna prova Rust ignorata. Nessuna traccia di `Exception in thread` o `NoClassDefFoundError` nei due registri finali o negli XML dell’app.

- Con Soloist ho eseguito `-Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a :app:assembleDebug :wear:assembleDebug :app:checkReleaseManifestComponents :wear-protocol:test :soloist:testDebugUnitTest :core:testDebugUnitTest :wear:testDebugUnitTest :app:testDebugUnitTest`. Entrambi gli APK debug generati. Con `aapt2` ho verificato il pacchetto `dev.pampa.fluidify.e4` e l’unico avvio dal launcher in `MainActivity`. Ho controllato la presenza del runtime Soloist arm64 nell’APK del telefono e di `libsquarecore.so` arm64 e armv7 nell’APK Wear.
- Senza Soloist ho eseguito `:app:checkReleaseManifestComponents :app:testDebugUnitTest :wear:testDebugUnitTest`. Controllo dei componenti del manifest release superato in entrambe le configurazioni.

## Giro 5

Ramo `t3/fluidify-soloist-giro5` dal merge di prova `5c8310ab`. Ho letto le revisioni GIRO4-OPUS e GIRO4-ASTRA e il piano PROVE-16-12-SERA da `origin/t3/fluidify-4` a `b995243d`, perché sono successivi alla base del ramo. Ho usato gli esiti dell’S25 del 16 dicembre e il rapporto del giro 4. Il riscontro sul giro 4 viene dal Galaxy. Le prove sul codice del giro 5 sono state eseguite sulla VM.

### Prova dell’S25 del 16 dicembre, 16:55–17:09

Il riscontro è dell’orchestratore sulla debug del **giro 4** (`5c8310ab`). Serve a distinguere ciò che si è visto sul Galaxy dalle correzioni del giro 5 provate sulla VM.

- **ON.** Il brano 5 di 8 parte. Soloist mostra subito tre copie dello stesso brano. Dopo le tre aggiunte mostra 6, 7, 8, poi di nuovo copie del 5 fino al limite della finestra. Il Play non specificava le opzioni e Soloist aveva conservato Ripeti contesto. Avanti porta correttamente al 6. Scegliendo il 2, le aggiunte vecchie restano davanti alle sei nuove. La lettura completa arriva a 80 voci. Il ritorno a librespot fallisce con `another device has playback` e un altro Play ripete il ciclo. Anche nel Daily Mix, dopo il primo brano, si sente un residuo della ricerca. Al riavvio vengono ripristinate 101 voci.
- **OFF.** Scelta numero 4 di 17, risposta `idle` ancora attiva a 144.652 ms, ripresa in librespot a 144.647 ms anziché da zero. Il titolo resta.
- **R1 e pausa.** Dopo l’aggiornamento il riscaldamento parte a +2 s e Soloist è pronto circa mezzo secondo dopo. Il primo Play va direttamente a Soloist. Dopo un riavvio senza ascolto lo spegnimento scatta a 60 s. Al Play successivo è pronto in circa 0,4 s e suona in circa 1,5 s. Pausa di 37 s da 35.271 ms e ripresa a 35.296 ms. Avanti e Indietro durante gli 8 s del passaggio non sono stati provati.

**Correzioni dopo il riscontro, `0cf8a526`.** Tutti i Play specificano le tre opzioni. Sul contesto di un solo brano non si abilitano né Ripeti contesto né il secondo riordino casuale. Il ripristino dopo un mancato avvio usa la posizione della richiesta. Il servizio prepara la lista locale, identifica il dispositivo attivo e, se è Soloist sullo stesso telefono, chiede a librespot di attivarsi prima del caricamento. Riusa il controllo di Connect ogni 25 ms per al massimo 1,5 s. Il primo caricamento porta già l’intenzione di riprodurre. Se nel frattempo subentra un PC, viene annullato. I salvataggi periodici e il rientro usano la lista originale anche quando il lettore mostra la finestra remota. Se una lista locale manca, si conserva solo la voce corrente.

Con la simulazione aggiornata, prima di queste correzioni sono fallite **5 prove su 104**. Mancavano le opzioni esplicite e la richiesta di attivazione nei due casi di ritorno. Il salvataggio conservava 144.652 ms durante il caricamento e copiava la finestra da 101 voci. Dopo le correzioni sono passate **113 prove mirate su 113**, comprese le prove esistenti di presa della riproduzione C26 e la sequenza da 8 brani seguita dal Mix di 50. Il simulatore riproduce sia la prima finestra con tre copie sia la conferma apparente con sole aggiunte e il successivo riempimento fino a 10 voci, oppure 80 nella lettura completa.

### S2 · Una sostituzione della coda

**La selezione e la coda hanno due conferme separate.** In ON il Play di una lista interna collega ancora il solo brano scelto. Quando Soloist ne conferma la riproduzione, Fluidify legge da Connect, nella stessa fotografia, dispositivo, brano corrente, revisione, cronologia e voci successive. Con un solo `set_queue` invia i brani che seguono, ciascuno con un UID distinto anche per URI uguali. Conserva cronologia, metadati e voci inserite a mano. Rimuove gli UID delle proprie aggiunte precedenti e, nel contesto di un solo brano, le copie del brano risolte dal contesto. Un Play di una playlist o della variante OFF elimina gli eventuali residui marcati e lascia alla pagina completa i suoi brani.

Il [protocollo WebSocket di Soloist](https://developer.spotify.com/personal/documentation/soloist/reference/websocket-api) usa `queue_changed` sia per le risposte sia per gli aggiornamenti spontanei, limitati a dieci voci. Una finestra con gli URI giusti può appartenere a un Play precedente. Per la conferma Fluidify rilegge la coda Connect e confronta gli UID del tentativo e gli URI nell’ordine previsto. `get_queue` serve alla finestra del lettore e alla diagnosi. Nella debug il registro S2 indica anche le provenienze ammesse, senza copiare messaggi grezzi, metadati privati o identificativi del dispositivo.

| Revisione | Correzione e prova |
|---|---|
| Opus 1 | `previousSecondSelectionAndPlaylistReplaceOnlyOurQueueRows` incrocia coda utente mantenuta o svuotata con una o tre copie nel contesto. Esegue Indietro, una seconda scelta e una playlist. `queueReplacementWaitsForTheRightDeviceAndKeepsAManualDuplicate` conserva la copia manuale e aspetta il dispositivo giusto. |
| Opus 2 | Una mancata conferma della coda non interrompe il brano corretto. Per 20 s il player rilegge la revisione e ritenta la sostituzione con gli stessi UID a intervalli crescenti. Registra `queue unconfirmed` se la conferma manca ancora. `contextCopiesOrLateQueueNeverInterruptTheCorrectTrack` e `delayedAndRejectedEditsUseTheSameOccurrencesDespiteOutOfOrderReplies` coprono copie residue, 49 voci, rifiuto, consegna tardiva e risposte invertite. |
| Opus 3 | Gli 8 s per il mancato avvio decorrono dall’invio e valgono solo per una lista interna richiesta in riproduzione. Restano distinti gli 8 s della prova con librespot udibile e il controllo del primo PCM, che concede 30 s a una nuova selezione. Prove con worker trattenuto, playlist che salta al brano disponibile e rimane in buffering oltre 8 s, salto in pausa seguito da `idle`. |
| Opus 5 e 6 | `invalidStartIndexCannotCrashTheCommandWorkerOrMainThread` inietta un comando con indice non valido. Per Ripeti tutto sulle liste interne ho scelto librespot. Il servizio evita il passaggio se il modo è già attivo. Se lo si attiva in ascolto, `enablingRepeatAllDuringAnInternalListReturnsTheOrderAndModeToLibrespot` controlla ordine, posizione nella lista, modalità e intenzione di suonare. |
| Astra 1 | Pausa e perdita del focus prima della conferma rimettono in attesa lista, indice, posizione e opzioni. `pauseBeforeConnectDispatchRestoresTheWholeSelection` e `focusLossBeforeFirstEchoRestoresTheWholeSelection` verificano anche un vecchio brano, una risposta vuota e la ripresa oltre la scadenza precedente. |
| Astra 4 | Il tentativo conserva la revisione del comando originale. Un salto sostituisce il tentativo e una modifica ricostruisce le voci successive dalla lista aggiornata. Prove con rimozione prima e dopo l’avvio e Avanti a 7,5 s. |
| Astra 5 | La variante viaggia nella richiesta. `theFullUnlinkedPageMustNotBeAppendedAgain` cambia l’interruttore prima dell’esecuzione del worker. `anUnsolicitedShortWindowCannotFinishQueueVerification` invia una finestra compatibile senza conferma Connect. |
| Astra 6 | La selezione locale resta visibile anche con un vecchio Smart Shuffle. Le prove controllano titolo, copertina, indice, posizione e ritorno a librespot. Per A-A-B il player osserva insieme cronologia e avanzamento della coda. La prova ripete gli eventi e verifica che l’indice avanzi una volta. |

`FixtureSoloist` mantiene separati brano, cronologia e voci successive. Il numero di copie di contesto è configurabile indipendentemente dal numero di brani nella pagina. Il simulatore può conservare la coda utente, accettare OFF, ritardare o rifiutare aggiunte e sostituzioni, respingere revisioni vecchie e consegnare fotografie fuori ordine. Per le liste lunghe Fluidify usa la stessa finestra di 80 voci del dispositivo locale Connect e la rinnova a metà. Resta da controllare sull’S25 che il client conservi gli UID inviati, accetti la sostituzione e pubblichi abbastanza voci. Una coda che resta senza conferma può ancora non proseguire da sola.

### Passaggio, pausa e ripresa

| Revisione | Correzione e prova |
|---|---|
| Astra 2 | Il servizio conserva la sorgente anche mentre aspetta che finisca l’invio annullato. `skipDuringCleanupAfterTimeoutReleasesTheNativeGateSynchronously` preme Avanti appena dopo gli 8 s, verifica subito `KEEP_SOUNDING=false` e il caricamento del nuovo indice in riproduzione. |
| Astra 3 | Le prove ritirate conservano dispositivo e selezione oltre la pulizia e il ritorno del focus. Se si attiva la vecchia prova, il servizio rispetta la pausa oppure recupera la selezione corrente. Prove con Pausa, Avanti, attivazione dopo GAIN e trasferimento dal PC di un brano diverso. Se Connect non ha ancora pubblicato il brano, sullo stesso dispositivo prevale la protezione del comando locale. Un trasferimento volontario dello stesso brano può essere indistinguibile da una risposta tardiva. |
| Astra 7 e Opus 4 | La richiesta in corso e il Play consegnato al canale hanno stati separati. Anche un’uscita anticipata dal worker riabilita la lettura. `granularChangeBetweenResumeCheckAndSendRearmsTheSameChannel` invalida la fotografia fra controllo e invio. Un Play manuale con Soloist inattivo o riavviato invia di nuovo la selezione. Se il brano giusto continua a suonare fuori tolleranza, dopo 2,5 s si apre il PCM alla posizione effettiva. Se manca qualunque conferma, il tentativo manuale termina dopo 6 s. Restano i controlli di account, dispositivo e focus per la ripresa automatica. |
| Astra 8 | La differenza fra 30.000 e 30.350 ms conserva il punto locale con tolleranza di 1.500 ms. Lo spostamento a 77 s lo annulla. Le prove controllano anche i campioni prima della conferma del seek. |
| Opus 8 e 9 | All’uscita e al ripristino iniziale si toglie la proprietà di Soloist prima di spegnere `KEEP_SOUNDING`. Se il canale cade senza scritture PCM dopo il Play, il focus torna disponibile. La sola coda alla riconnessione non lo riprende. Con PCM già udibile rimane disponibile Pausa. |

### R1 e Rust

- **Astra 9 e Opus 7.** La richiesta segue lo streaming effettivo. Una pausa la azzera e il Play di un download non la crea. Dopo 60 s di inattività, abbinamento o dispositivo Connect ancora attivo rinviano il controllo di 10 s alla volta. Un breve Play seguito da Pausa fa ripartire il conteggio. Le prove di `PlaybackServiceReviewTest` usano l’orologio simulato. Nel registro Android cercare `R1 Soloist` e confrontare `warmup` o `demand`, `ready`, `play`, `first PCM`, `idle`, `stopped` e `release`. Ogni campione riporta il tempo monotono in ms e i contatori cumulativi `rxBytes` e `txBytes` dell’UID Android. Il traffico comprende tutta l’app. Per stimare il costo confrontare due aperture senza Play sulla stessa rete, con e senza riscaldamento, e rilevare a parte la batteria per UID.
- **Astra 10.** Il caricamento locale porta con sé Shuffle, RepeatTrack e Repeat. Spirc li applica sotto lo stesso permesso dopo la risoluzione e prima dell’unica notifica. Prima della modifica `revoked_load_cannot_publish_its_options_on_the_previous_queue` riceveva ancora `Load, Shuffle, RepeatTrack, Repeat` e tutti e tre i valori passavano da falso a vero. Ora la revoca li lascia invariati e il caricamento autorizzato li applica. La seconda prova revoca durante la risoluzione e controlla anche contesto e orario dell’ultima notifica.

### Prove sulla VM e confini

Modifiche Rust al caricamento in `4c36a76c`, integrazione e prove in `beb1acf9`. Nessuna riga toccata in `SquareApp.kt`. Invariati AirPods, `PlayerState.kt`, `engine/`, manifest di distribuzione, Pathfinder e icona.

Per la controprova ho congelato i sorgenti di `5c8310ab` e aggiunto il simulatore e le regressioni prima delle correzioni. `solo-g5-red2` ha riprodotto **29 fallimenti su 84 prove** nelle tre classi `SoloistLostListPlayerTest`, `PlaybackServiceReviewTest` e `SoloistReconnectPlayerTest`. Lo stesso insieme di 29 fallimenti è emerso eseguendo JUnit con le classi del merge già compilate e le due prove aggiuntive dei flag di processo. Dopo le correzioni ho esteso le prove con i casi di controllo, adattando il simulatore e le verifiche di invio al nuovo comando. Il primo ticket di confronto era scaduto in coda, prima di avviare Gradle.

Java 21, `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`. Ogni corsa Gradle è passata da `gradle-slots` con `bash gradlew.lf -Pkotlin.daemon.jvmargs=-Xmx4096m --max-workers=2 --no-daemon --no-watch-fs --no-build-cache --continue`. La variante senza Soloist ha una cartella di build separata. Ho confrontato i 21 file di codice e prove con quelli del ramo tramite SHA-256.

### Recupero intermittente alla riga 648 del giro 4

L’orchestratore ha segnalato un recupero mancante sul ramo AirPods. Ho ripetuto `failedTrialReclaimsAnActivationSeenBeforeTheCleanup` sulle classi di `5c8310ab`. **Tre fallimenti in 240 esecuzioni** con zero recuperi osservati invece di uno. La prova avanzava in un solo passo l’orologio di Robolectric di 8.000 + 2.500 + 100 ms. La conclusione del worker di rete, su `Dispatchers.IO`, segue il tempo reale.

Per distinguere una perdita della richiesta da un’asserzione anticipata ho trattenuto l’invio fino a 1 ms simulato dopo la scadenza della prova e osservato la pulizia. In **5 casi su 200** il contatore era ancora a zero a 10.700 ms, con pulizia attiva, `KEEP_SOUNDING` acceso, selezione da recuperare presente e Play ancora richiesto. Lasciando finire il worker e svuotando il looper principale **allo stesso istante simulato**, tutti e cinque sono passati a una sola ripresa, pulizia conclusa e vincolo spento. Per questa segnalazione la gara è nella prova. Il comando di recupero non era andato perso.

In `4480f823` ho separato i due ordini. La prima prova attende che il worker abbia notificato la conclusione prima di svuotare il looper. La seconda lo tiene fermo per tutti i 2,5 s della pulizia. Entrambe verificano che il recupero avvenga una volta sola anche dopo lo sblocco e la scadenza. **300 su 300 per ciascuna** con JUnit e Robolectric. Non ho allungato la scadenza del servizio.

### Corse complete del giro 5

La prima coppia di corse su `beb1acf9` ha superato **3.209 su 3.209** senza Soloist e **3.651 su 3.652** con Soloist. L’unico fallimento, `AirPodsHostProtocolUiTest.eqSlidersSendWholeEffectivePayloadAndDifferentDecodedEqWinsWithoutEcho` alla riga 131, era un timeout in attesa dell’invio dell’equalizzatore nello stato `SUBSCRIBED`. Non ho modificato i file AirPods. Ho ripetuto entrambe le corse complete dopo la modifica alla prova del recupero in `4480f823`.

In `4480f823` sono passate **3.210 su 3.210** senza Soloist e **3.652 su 3.653** con Soloist. L’equalizzatore è passato. La prova AirPods `S25DiscoveryTest.verifiedPairReturningDuringProbeRetainsPriority` alla riga 171 ha superato il tempo di attesa della riammissione del dispositivo preferito nello stato `CLOSED`. La prova del recupero di Soloist e il nuovo caso di scadenza sono passati in entrambe le configurazioni. Le due corse erano già partite quando sono arrivati gli esiti dell’S25. Ho quindi ripetuto i comandi completi con le nuove correzioni.

- Con Soloist ho eseguito `-Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a :app:assembleDebug :wear:assembleDebug :app:checkReleaseManifestComponents :wear-protocol:test :soloist:testDebugUnitTest :core:testDebugUnitTest :wear:testDebugUnitTest :app:testDebugUnitTest`.
- Senza Soloist ho eseguito `:app:checkReleaseManifestComponents :app:testDebugUnitTest :wear:testDebugUnitTest`.
- Ho verificato il pacchetto `dev.pampa.fluidify.e4` dei due APK debug e la presenza del runtime Soloist arm64 e del simbolo JNI `nativeQueueForEdit` nell’APK del telefono. L’APK Wear contiene `libsquarecore.so` arm64 e armv7.

**Risultati finali sul codice `0cf8a526`**, dopo i riscontri dell’S25. Durate e attese Gradle provengono dalle righe finali di `gradle-slots`. Per Rust è indicato il tempo di esecuzione dei test.

| Corsa | Superate | Classi | Durata | Attesa |
|---|---|---|---|---|
| `solo-g5-s25-con` con Soloist | **3.660 su 3.660** | 475 | 24 min 38 s | 16 min 43 s |
| `solo-g5-s25-senza` senza Soloist | **3.217 su 3.217** | 424 | 29 min 47 s | 3 min 15 s |
| `cargo test --lib` in `native/` | **71 su 71** | — | 14,94 s | — |

Ho contato gli XML delle due configurazioni separatamente. In entrambe sono passate 3.013 prove dell’app e 204 di Wear, comprese le due prove AirPods intermittenti e quelle della riga 648. Con Soloist si aggiungono 97 di wear-protocol, 283 di soloist e 63 di core. Zero fallimenti, errori o prove saltate. Nessuna prova Rust ignorata. Controllo dei componenti del manifest release superato in entrambe le configurazioni. Nessuna occorrenza di `Exception in thread` o `NoClassDefFoundError` nei registri Gradle finali o negli XML dell’app.

### Verifiche ancora necessarie sull’S25

1. **Ripetere la sequenza di 8 brani su una build del giro 5.** Partire con Ripeti contesto lasciato da una playlist. Provare 5, Avanti, 2, Daily Mix e riavvio. Controllare le tre opzioni del Play, la coda effettiva, il brano successivo del Mix e il conteggio ripristinato. Le aggiunte della vecchia build non hanno gli UID del giro 5. Se sopravvivono all’aggiornamento non sono distinguibili da quelle manuali, che ho scelto di preservare.
2. **Giro 5, S2 ON.** Con almeno 30 brani partire dal primo e dal 21°, provare due A consecutive, poi Indietro, un’altra scelta e il Daily Mix. Cercare `S2 set_queue`, `S2 queue confirmed` o `S2 queue unconfirmed`. Verificare anche sul PC che rimanga una voce accodata a mano. Ascoltare l’avanzamento naturale e la fine della lista, con e senza Ripeti tutto. Ripetere da 50 brani e durante Pausa, Avanti e rimozione prima della conferma.
3. **Giro 5, OFF e contesti reali.** Se OFF resta `idle`, verificare titolo, copertina, posizione e suono di librespot. Se parte, controllare che non raddoppi i brani. Rimettere ON. Con una playlist controllare il primo PCM, un eventuale buffering lungo e un salto in pausa.
4. **R1, focus e passaggio.** Ricontrollare sul giro 5 i tempi di apertura, disponibilità e primo Play già misurati sul giro 4. Ripetere senza ascolto per almeno 90 s, poi con un download. Misurare dati e batteria. Provare Pausa e salti durante il passaggio e subito dopo gli 8 s, ripresa dopo una pausa lunga, chiamata, perdita del canale prima e dopo il primo PCM e trasferimento al PC. Verificare in cuffia l’assenza di eco o silenzio prolungato e nel registro la pausa locale di librespot.

Nessun registro grezzo del telefono è necessario nel repository.

## Giro 6

Ramo `t3/fluidify-soloist-giro6` da `f4a4e791`. Ho letto le due revisioni S25 del giro 5 e gli esiti del Galaxy da `origin/t3/fluidify-4` a `da38103f`, oltre alla sezione precedente su questo ramo. I riscontri del telefono riguardano il giro 4. Le nuove prove sono state eseguite sulla VM con un processo simulato. Il contratto del Soloist reale è ancora da misurare.

### Cinque regole e ciclo della selezione

1. **Ogni Play ha una fine.** Occorrono il brano e una nuova scrittura audio. In mancanza di conferma rientrano in librespot lista, indice, intenzione e punto richiesto. Una pausa o un trasferimento effettivo fermano il recupero.
2. **La coda manuale segue il brano corrente.** Le occorrenze aggiunte da telefono, orologio e PC precedono la continuazione della lista. Due aggiunte volontarie dello stesso URI restano due. Il consumo di una voce la toglie dalle aggiunte in attesa.
3. **La continuazione automatica appartiene solo alla scelta che l’ha creata.** La nuova scelta la sostituisce o la pulisce. Finché manca la conferma, Avanti usa la destinazione assoluta della lista o passa a librespot.
4. **I comandi di Soloist e del rientro restano sul telefono.** Il player ricorda il dispositivo verificato anche quando sparisce dal selettore. Il rientro ricontrolla il proprietario di Connect prima di attivare e prima di caricare. Un PC che ha preso la musica la mantiene.
5. **Vince l’ultima intenzione.** Il cambio di brano o di selezione, Pausa, Stop e il rilascio revocano il tentativo precedente. Un’aggiunta o rimozione futura conserva la scadenza del brano. Le attivazioni di Play ritirati sono riconoscibili per dispositivo e URI per 30 secondi, entro la sessione dell’account.

**Ciclo.** Media3 consegna la lista a `SoloistQueue`. In pausa resta preparata. Il Play o il salto assoluto crea in `SoloistPlayer` un tentativo con una generazione propria. Il worker seriale fa partire la scadenza all’invio. Prima della conferma gli stati vuoti non cancellano la scelta. Una playlist può passare a un altro brano disponibile della pagina. Il brano in riproduzione apre la verifica separata della coda. La prima scrittura PCM chiude il controllo dell’avvio. Una lista interna senza brano ha 8 s, una playlist o un brano dichiarato in riproduzione senza audio hanno 30 s. La prova in cui librespot sta ancora suonando conserva il suo limite di 8 s. Una ripresa manuale senza risposta ha 6 s. Quando c’è una pausa la selezione resta disponibile. Quando fallisce l’avvio, il servizio ricontrolla player, generazione, account e focus prima di consegnare a librespot la lista aggiornata. Una nuova scelta sostituisce l’intero tentativo.

### Coda e limiti del protocollo

- Il player prende una fotografia Connect anche prima del Play, perché il dispositivo può tenere o svuotare la coda manuale. Le righe manuali mantengono `EXTRA_PLAY_NEXT` nella timeline e gli indici nel salvataggio. Non entrano una seconda volta nella pagina del contesto.
- La sostituzione usa una fotografia coerente di dispositivo, brano, cronologia, revisione e voci successive. Prima della scrittura il worker ricontrolla la fotografia. La finestra automatica arriva a 78 voci, meno le manuali e le altre righe da conservare. A 80 la lettura potrebbe essere troncata e una sostituzione distruttiva è vietata. Il riempimento avviene a metà finestra.
- Un solo invio per modifica. Le letture successive cercano la sequenza degli URI inviata, nell’ordine, distinguendo il prefisso manuale. Per riconoscere gli UID riscritti anche dopo il riavvio restano nel privato di Soloist impronte SHA-256 di UID e URI, separate per account e dispositivo. Si cancella il registro delle occorrenze dimenticando l’abbinamento. Il registro di prova distingue `S2 set_queue`, `S2 queue confirmed`, `S2 queue confirmed rewritten`, `S2 set_queue rejected`, `S2 set_queue ignored`, `S2 truncated` e `S2 snapshot unavailable`.
- Dopo un rifiuto o 5 s senza riscontro dell’invio, la lista passa a librespot. Una fotografia indisponibile per una lista interna ha un limite di 20 s. Anche una sostituzione non sicura porta al ripiego. Il processo che non riesce a gestire la coda non riceve altri Play di liste interne. Un nuovo processo può riprovare. Se manca Connect, il ripiego su un singolo URI via WebSocket perderebbe opzioni e lista. Si usa il rientro locale.
- **Limite misurabile.** Senza verifica atomica della revisione da parte del ricevitore, nessun client può recuperare una riga che un PC inserisce e che il ricevitore sovrascrive fra due letture senza mai pubblicarla. La prova di concorrenza copre la riga osservata durante l’invio, sia con sia senza controllo della revisione. Analogamente non si può copiare in librespot un’eventuale coda oltre la parte visibile. Non si sovrascrive la fotografia piena. Le aggiunte senza marchio del giro 4 restano indistinguibili da quelle manuali, quindi vengono conservate. Un trasferimento volontario dello stesso URI sullo stesso dispositivo durante i 30 s di protezione può coincidere con l’eco di un comando ritirato.

### Revisioni e controprove

Le prove del player sono in `SoloistLostListPlayerTest`, quelle di servizio in `PlaybackServiceReviewTest`. Il simulatore produce `idle` senza brano, `track_changed`, `buffering`, poi `playing` oppure `paused`, con `is_active=false` come valore predefinito. Distingue cronologia, brano attuale, finestra WebSocket e lettura Connect limitata a 80. Riscrittura degli UID, conservazione della coda, gestione della revisione, ritardo ed esito del comando sono indipendenti.

| Punto | Correzione | Prova |
|---|---|---|
| Opus 1, Astra 3 | L’idle iniziale del Mix conserva il tentativo. Avanti non usa la vecchia testa. Un residuo riconosciuto all’avanzamento fa recuperare l’indice corretto. | `idleAndImmediateNextCannotPlayTheOldSearchInTheMix`, `aPlaylistNeverAdoptsAResidualSearchTrackDuringCleanup` |
| Opus 2, Astra 1 | La provenienza segue la singola occorrenza anche per album, nuova scelta, modifica prima dell’eco e rientro. | `manualRowsSurviveSearchAndMixAndAreConsumedExactlyOnce`, `aPhoneAdditionBeforeTheFirstEchoSurvivesAChangeOfList`, `aPhoneAdditionRemainsManualInTheFallbackAndOnDisk` |
| Opus 3, Astra §3 | Riconoscimento della sequenza inviata e degli UID ricevuti. Nessun reinvio alla cieca. | `rewrittenOccurrencesAreLearnedEvenBeforeTheNextPlay`, `restartedAppRecognizesTheReturnedUidsAndPreservesTheManualCopy` |
| Opus 4, Astra 2 | Manuali prima della lista, spazio riservato e nessuna sostituzione su una finestra piena. | `previousSecondSelectionAndPlaylistReplaceOnlyOurQueueRows`, `longTailLeavesRoomForThePcAndTheNextSelectionKeepsIt`, `noDestructiveReplacementOfAPossiblyTruncatedSnapshot` |
| Opus 5 e 8, Astra 4 | Il tentativo sopravvive alle modifiche e richiede audio anche dopo un ascolto riuscito. | `aQueueEditKeepsTheOriginalPlayDeadline`, `everyPlaylistHasItsOwnDeadlineEvenAfterAudioAndAnEdit`, `anEmptyEchoAfterPlayingWithoutAudioDoesNotCancelRecovery` |
| Opus 6, Astra 5 | Identità locale conservata dopo la morte del processo. Nella prova della chiamata entrambe le letture indicano lo stesso proprietario. | `deadSoloistIsStillThisPhoneWhileConnectCatchesUp`, `unavailableSoloistReturnsTheResumeToLibrespotOnlyAfterGain`, `unavailableSoloistCannotTakeTheResumeFromAPc` |
| Astra 6 | Si ritira la proiezione parcheggiata e si imposta direttamente l’intenzione locale per Load. | `returningFromSoloistCannotResumeAParkedPcProjection`, `aDeadRendererProjectionCannotBecomeARemoteTargetAfterLocalLoad` |
| Astra 7, ritocco Opus | Correlazione prima dell’adozione, anche per Play diretti e sullo stesso player. Scadenza degli elementi ritirati. | `directPlayAtNineSecondsCannotCancelPause`, `directPlayAtTwelveSecondsCannotUndoNext`, `directPlayAtTwentyFiveSecondsCannotUndoNext`, `lateDirectEchoCannotReplaceANewerConfirmedPlay`, `theSameSongCanBeTransferredWhenTheRetiredPlayHasExpired` |
| Opus 7 | La pulizia non esclude l’intera playlist. Il rifiuto è legato alla selezione. | `skipDuringTrialDoesNotBlacklistTheFollowingTrack`, `skipDuringCleanupAfterTimeoutReleasesTheNativeGateSynchronously` |
| Astra 8 | Spirc applica Ripeti tutto prima del riempimento all’indice già risolto. Su A-A-B, dalla seconda A segue B. | `repeat_all_load_of_second_a_continues_with_b` nel ricevitore Rust |
| Astra 9 | Pausa di pulizia su IO con controllo di processo, player, dispositivo e proprietà sotto il monitor. | `test_cleanup_does_not_enter_the_engine_monitor_on_main`, controllo statico |
| Astra 10 | Nessun logger Android nel core Rust compilato in release. Rimossi i dati segnalati dai messaggi Kotlin e nativi. Campioni R1 solo con DEBUG. | `test_native_logging_is_opt_in_for_debug_only`, `test_playback_logs_omit_ids_and_release_traffic`, `warmupLogIncludesElapsedTimeAndTrafficCounters` |
| Opus 9 del giro precedente, Astra §5 | Rilascio del focus anche se la ripresa era ancora muta. | `aSilentResumeReleasesFocusOnDisconnect`, `playbackEchoWithoutPcmAfterResumeAlsoHasADeadline` |
| Ritocco Opus, Astra §4 | Eliminato il secondo riempimento fallibile di Ripeti prima di notify. Il lock del cluster termina prima della serializzazione. | `test_load_cannot_exit_before_notify_for_a_repeat_refill`, `test_cluster_lock_is_dropped_before_formatting_queue_rows`, controlli statici |
| Dubbi sul contratto | Rifiuto, mancata applicazione e aggiunta del PC durante una scrittura senza garanzia sulla revisione. | `anUnsupportedReplacementReturnsTheWholeListAndIsNotTriedAgain`, `anIgnoredCommandDoesNotDisableTheNextProcess`, `aPcAdditionObservedDuringAnUncheckedWriteCannotBeLost` |
| Dubbi su ripresa, WebSocket e trasferimento | Conferma locale fresca anche con active falso. Conservazione di posizione e finestra ricevuta. Nessun Play WebSocket privo di opzioni al posto del Play Connect. | `anInactiveLocalRendererCanResumeAfterACall`, `reconnectNeverResumesAnotherSongOrDevice`, `aTransferredQueueRestartsAtItsPlaceWhenTheRendererIsEmpty`, `failedConnectCannotPlayABareUriWithInheritedOptions` |

### Sequenze casuali riproducibili

`seededSelectionsAndInterruptions` esegue 16 sequenze da `0x525600`, con un modello separato delle aggiunte manuali e del resto della selezione. Mescola liste e playlist, salti in entrambe le direzioni, pause, perdita e ritorno del focus, aggiunte da telefono e PC, rimozioni, consegne ritardate e finestre vecchie. Controlla ogni prefisso, incluse le scritture PCM, la destinazione delle sostituzioni, la coda del dispositivo, la selezione da riconsegnare e infine lo spegnimento del processo. Stampa seme e sequenza al primo errore. Due casi ridotti sono rimasti come prove fisse.

- `5395968`, playlist, aggiunta, due avanzamenti e Indietro. Una voce già consumata tornava in coda. `previousAfterAManualTrackDoesNotEnqueueItAgain` controlla che resti la playlist.
- `5395969`, lista interna, aggiunte da PC e telefono, Indietro. Sul dispositivo le due aggiunte erano al posto giusto, nella consegna locale erano dopo il vecchio brano. `previousCarriesBothPendingAdditionsInTheHandback` confronta entrambi gli ordini.

### Prove sulla VM

Il codice verificato è `ec25be38`. La parte Rust è in `bb1e62cb`, player, servizio e prove in `38f14148`, la distinzione fra perdita dopo PCM e falso avvio e gli ulteriori ritardi casuali in `ec25be38`.

- Con le classi di `f4a4e791` e il simulatore aggiornato, la prima controprova JUnit ha dato **21 fallimenti su 121**. Aggiungendo regressioni e sequenze casuali ne ho riprodotti **36 su 134**. Nei confronti ho collegato la revisione del comando del giro 5. Nel giro 6 il player non la legge più. La prova passa anche attraverso il comando Media3 del servizio. Prima della modifica Rust la prova della seconda A riceveva ancora A. Dopo riceve B.
- Le cinque verifiche statiche di `python tests/test_soloist_contracts.py` rilevavano prima quattro violazioni e il rilascio del mutex mancante. Ora passano tutte. Questi controlli sul sorgente non misurano il tempo di attesa del monitor né acquisiscono il logcat di una release.
- Il primo ticket Gradle sulla base è scaduto in attesa. Ho quindi usato JUnit sulle classi già compilate del giro 5. Una corsa mirata sul nuovo codice si è fermata prima dell’esecuzione dei test perché il mio script temporaneo per leggere il classpath usava `Task.project` durante l’esecuzione. Rimosso lo script, `solo-g6-mirate` ha superato **159 prove su 159** in quattro classi, 137 dell’app e 22 del modulo Soloist. Anche JUnit diretto ha superato i due gruppi.
- Gradle solo con il runner di `gradle-slots`, Java 21, `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"` e `bash gradlew.lf -Pkotlin.daemon.jvmargs=-Xmx4096m --max-workers=2 --no-daemon --no-watch-fs --no-build-cache --continue`. Le due corse complete usano cartelle separate. Prima della partenza ho confrontato i 4.195 file tracciati del progetto con SHA-256, più il sottomodulo engine alla revisione della base. I risultati si contano dagli XML di ogni variante, separatamente.
- Con Soloist ho richiesto `-Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a :app:assembleDebug :wear:assembleDebug :app:checkReleaseManifestComponents :wear-protocol:test :soloist:testDebugUnitTest :core:testDebugUnitTest :wear:testDebugUnitTest :app:testDebugUnitTest`.
- Senza Soloist ho richiesto `:app:checkReleaseManifestComponents :app:testDebugUnitTest :wear:testDebugUnitTest`.

| Corsa su `ec25be38` | Superate | Classi | Durata | Attesa in coda |
|---|---|---|---|---|
| `solo-g6-con` | **3.694 su 3.694** | 475 | 28 min 37 s | 33 min 27 s |
| `solo-g6-senza` | **3.251 su 3.251** | 424 | 19 min 34 s | 40 min 7 s |
| `cargo test --lib` in `native/` | **72 su 72** | — | 15,75 s | — |

Durate Gradle e attese dalle righe finali del runner. Per Rust è il tempo di esecuzione dei test. Zero errori, fallimenti o prove saltate nelle tre corse. In entrambe le configurazioni sono passate 3.047 prove dell’app e 204 di Wear. Con Soloist si aggiungono 97 di wear-protocol, 283 di soloist e 63 di core. I componenti del manifest release hanno superato il controllo in entrambe le varianti. Nessuna occorrenza di `Exception in thread` o `NoClassDefFoundError` nei due registri finali Gradle e negli XML dell’app.

Entrambi gli APK debug sono stati assemblati. Ho verificato il runtime Soloist arm64 e il simbolo JNI `nativeQueueForEdit` nell’APK del telefono e `libsquarecore.so` arm64 e armv7 nell’APK Wear. Ho ricontrollato le impronte dei sorgenti alla fine delle due corse. Il commit successivo riguarda solo questo rapporto.

### Verifiche sull’S25, in ordine di utilità

1. **Tre brani, partenza dal primo, S2 ON.** Controllare prima dal PC che non ci siano vecchie voci del giro 4. Nel registro privato della debug cercare un solo `S2 set_queue` con due voci attese e il riscontro. `queue confirmed rewritten` segnala UID cambiati. Con `rejected` o `ignored` verificare il suono e l’intero ordine su librespot, quindi fare una seconda ricerca nello stesso processo. Non deve ripartire il tentativo sulle liste interne. Verificare anche la fine naturale.
2. **Ricerca → Daily Mix.** Con Ripeti contesto inizialmente acceso, scegliere 5 di 8, Avanti, 2, Mix e subito Avanti. Ripetere dopo la riapertura. Controllare brano effettivo, PC, lista salvata e assenza di copie. Ripetere con una coda manuale e verificare la priorità.
3. **Provenienza e finestra.** Da album e ricerca accodare da telefono, orologio e PC, anche due copie volontarie dello stesso URI. Indietro, nuova scelta, rimozione e Avanti. Ripetere oltre 80 brani e inserire una voce dal PC durante la sostituzione. Annotare se Connect la pubblica e se Soloist confronta la revisione. Tre brani senza modifica concorrente non dimostrano quest’ultima proprietà.
4. **Suono e punto richiesto.** Dopo un primo ascolto provare S2 OFF, una playlist lenta e una rimozione durante il caricamento. Verificare la ripresa al punto richiesto, anche a zero. Provare A-A-B dalla seconda A con Ripeti tutto.
5. **Proprietà e focus.** Durante ascolto e chiamata interrompere Soloist, provare la ripresa con active falso, poi ripetere lasciando la musica al PC. Provare anche un trasferimento dal PC al telefono, Pausa e Play. Controllare posizione, coda e assenza di comandi al PC. Provare Pausa e salti durante il passaggio, compreso il brano successivo naturale.
6. **Registro e consumo.** Nella release controllare l’assenza di nomi, titoli, URI, identificativi e contatori R1. Nella debug ripetere la misura del preriscaldamento e del traffico. Nessun registro grezzo va nel repository.

Invariati `SquareApp.kt`, AirPods, impostazioni, `PlayerState.kt`, engine, manifest di distribuzione, Pathfinder e icona. Non ho eseguito il binario Soloist sulla VM.

## Giro 7, prima parte

Ramo `t3/fluidify-soloist-giro7` da `86fc48af`. Il codice è in quattro commit: `010cb775` (Rust), `d82f43ff` (registri nativi), `ef82f595` (player, coda e registro di prova), `41df9f11` (marcatura e trasferimento). Chiude solo i punti che servono qualunque sia la risposta del Soloist vero a `set_queue`. **Quella risposta non è ancora nota:** tutto ciò che segue è provato sulla VM con un processo simulato. La revisione critica (`docs/piano-4.0/revisioni/S25/GIRO7-SOLOIST-OPUS.md` su `t3/fluidify-4`) ha trovato tre delle cinque regole del giro 6 scoperte in casi rari: la 1, la 2 e la 5. I commit `202bd1cf` e `de68d08e` li chiudono, e `92ba3331` corregge ciò che ha trovato il ricontrollo: vedi «Dopo la revisione». Resta aperto il rilievo 3.

### Cosa è stato chiuso

Ogni prova della colonna a destra è stata vista fallire sul codice di prima, salvo dove è scritto «controllo» (protegge un comportamento già giusto, oppure non è entrata nel confronto). Sono in `SoloistLostListPlayerTest` quando non c'è altra indicazione.

| Tema | Correzione | Prova |
|---|---|---|
| Opus 1, Astra 8 · coda di 80 righe | Una finestra di 80 righe nasconde qualcosa solo se l'ultima è ancora una canzone accodata. In una playlist o in un album senza righe nostre le aggiunte partono con `add_to_queue`, che sull'S25 ha funzionato, e non serve alcuna sostituzione. | `anAdditionToALongOrRepeatingPlaylistStaysOnSoloist`, `aLongPlaylistAfterASearchIsCleanedWithoutLeavingSoloist`, `noDestructiveReplacementOfAPossiblyTruncatedSnapshot` |
| Opus 2 · modifica non inviata | Se il comando non parte, la lista sullo schermo torna com'era. **Chiuso a metà:** se parte e Soloist lo ignora, la modifica si vede ma non esiste (rilievo 3 della revisione, seconda parte). | `anEditThatCannotBeSentIsNotShown` |
| Opus 3 · registro bloccato | Una sostituzione senza risposta blocca la coda per 5 s, poi serve soltanto a riconoscere un esito tardivo. Non sopravvive al processo. | `anIgnoredReplacementLeavesThePlaylistsOnSoloist` |
| Opus 6, Astra 8 · errori passeggeri | Fotografia mancante, conflitto, lettura fallita, rete o dispositivo non raggiungibile fermano solo la selezione in corso. Se la coda era già verificata, il controllo viene rimandato e la musica continua. Le liste interne si spengono per il processo solo con un rifiuto del comando (4xx, esclusi 401, 404, 408, 409 e 429) o con un comando ignorato, e mai se quel processo ne ha già applicato uno. I 5 s partono dalla fine dell'invio. | `aMissingSnapshotOnlyFailsThisSelection`, `aConfirmedQueueSurvivesALongSilenceOfConnect`, `aWriteLostToAPcEditDoesNotDisableTheProcess`, `theReplyTimeStartsWhenTheWriteEnds`; `onlyARefusalOfTheCommandItselfDisablesTheProcess` (controllo) |
| Astra 1 · campioni del brano vecchio | La soglia audio si prende quando il brano nuovo è confermato e la scrittura deve crescere in due controlli di fila, a un secondo l'uno dall'altro. Anche la dissolvenza da librespot usa questa conferma. La correzione allungava a 2 s il tempo in cui uno stop di Soloist viene ignorato: era il rilievo 1 della revisione. | `theLastSamplesOfTheOldSongCannotConfirmTheNewOne` |
| Opus 5, Astra 7 seconda parte · stato di librespot ripetuto | Prima dell'invio del Play niente può confermarlo. Dopo, un altro brano della playlist vale solo se Soloist è attivo o ha scritto audio, e mai se è il brano che suonava prima. Il ritorno usa l'occorrenza scelta. | `librespotsStateRepeatedBySoloistCannotConfirmTheSelection`, `theSongPlayingBeforeCannotConfirmAnotherOneOfTheSamePlaylist`. Questa non copriva l'esclusione del brano di prima: lo fa `aLateWordOnTheSongBeforeCannotTakeOverAChoiceInTheSameList` |
| Astra 2 · residui nel Mix | Finché la coda del dispositivo può essere diversa dalla lista, l'unico avanzamento valido è il brano successivo. Vale anche senza fotografia e prima della prima lettura. | `aDirtyQueueThatCannotBeReadSendsThePlaylistBack`, `aResidueIsRefusedBeforeTheFirstReadAndWhenTheMixHoldsItToo`; `aCleanPlaylistDoesNotNeedConnectsPicture` (controllo) |
| Astra 3 · brano giusto in pausa | L'intenzione si legge prima di spostare la lista. Se il brano scelto non si era ancora sentito, torna quello e non il successivo. | `aPlaylistNeverAdoptsAResidualSearchTrackDuringCleanup` |
| Opus 8 · Avanti e passaggio naturale | Stessa scadenza di 30 s del Play. La pausa la ferma; per il primo Play vale solo dopo la revisione. | `nextAndANaturalAdvanceWithoutSoundHaveADeadline`; `aSoundingAdvanceOrARemotePauseHasNoDeadline` (controllo) |
| Astra 6 · canzoni messe a mano | La marcatura resta in librespot, nel salvataggio e nella ripresa di Media3, seguendo l'ordine casuale. | `theManualMarkSurvivesEveryRestartAndASelectionMadeMeanwhile` (`PlaybackServiceReviewTest`), `resumptionKeepsTheManualMarkOnTheShuffledOccurrence` (`MediaBrowseAccountBoundaryTest`); `aQueueWithoutSoloistIsSavedAsBefore` (controllo) |
| Astra 9 · «Su questo telefono» | Ogni tentativo ricontrolla che il comando sia ancora l'ultimo. Se il trasferimento non riesce, la lista passa da `SoloistPlayer` come una scelta normale, con le stesse scadenze. | `aNewCommandStopsTheTransferBetweenItsAttempts`, `theReplacementPlayOfATransferIsAnOrdinarySelection` (`PlaybackServiceReviewTest`) |
| Astra 10 · Ripeti tutto con A-A-B | La riadozione e l'attivazione durante l'ascolto seguono la riga in riproduzione e non la prima copia. Vale anche per l'orologio e per chi non usa Soloist. | `adoption_of_second_a_continues_with_b`, `repeat_all_enabled_during_second_a_continues_with_b`, `published_row_tells_repeated_songs_apart` (controllo), tutte in Rust |
| La prova di domani | Vedi «Come leggere il registro». Nessun titolo, URI, UID o identificativo: i brani sono `#1`, `#2`, nell'ordine in cui il registro li incontra. | `theLogTellsTheFourAnswersApart`, `debugPlayAndReplyContainOnlyPlaybackData` (controllo, `SoloistEngineTest`) |
| Registri nativi | `-Pfluidify.nativeLog=true` aggiunge alla sola variante debug una seconda libreria con le righe di questo crate. La release usa sempre quella muta. In debug `load failed` riporta anche il motivo, con gli URI sostituiti. | `test_native_logging_is_opt_in_for_debug_only` (controllo statico) e verifica delle due librerie compilate |

Sequenze casuali: `seededLongListsAndFalseStarts`, 24 semi da `0x525700`, copre playlist di 120 brani e Ripeti tutto, falso avvio con gli ultimi campioni del brano vecchio, due gesti senza aspettare la conferma, fotografia assente per 26 s e stato di librespot ripetuto. Controlla numero di ritorni, brano, ordine sullo schermo e ordine sul dispositivo dopo ogni passo. Restano le 16 di `seededSelectionsAndInterruptions`.

`aPcAdditionObservedDuringAnUncheckedWriteCannotBeLost` e `noDestructiveReplacementOfAPossiblyTruncatedSnapshot` ora pretendono un solo esito, con il ritorno a librespot e la lista intera. La prima passa anche sul codice di prima: era permissiva la prova, non sbagliato il comportamento.

### Dopo la revisione

Ogni prova della tabella fallisce sul codice di `f6e2d792`, salvo le quattro della riga «Protezioni senza prove».

| Punto | Correzione | Prova |
|---|---|---|
| Rilievo 1 · stop nei primi 2 s di suono | Lo stop non si butta più: resta in sospeso. Se la musica si ferma lì, vale, e il tasto torna su Play. Se la musica continua, era rumore e l'app richiede lo stato. Con meno di un secondo di suono, che può essere ancora del brano vecchio, dopo 30 s si passa a librespot. | `aStopInTheFirstMomentsOfSoundIsNeverSilenceShownAsMusic` (ricerca e playlist, tre forme di stop), `musicThatGoesOnBeliesAStopOfTheStart` |
| Rilievo 2 · pausa dal PC appena partito il brano | La pausa chiude l'attesa del suono. Se il PC fa ripartire il brano e non si sente niente, la scadenza di 30 s ricomincia. | `aPauseFromAPcWhileTheFirstSoundIsAwaitedStaysAPause` |
| Rilievo 4 · canzone a mano già partita che torna | Se la fotografia di Connect è in ritardo, le righe fino al brano davvero in corso contano come già suonate. Le canzoni a mano successive restano. | `aManualSongAlreadyStartedDoesNotComeBackFromAnOldPicture` |
| Rilievo 5 · scadenza di Avanti persa | Un brano che riprende per parola di Soloist dopo uno stato vuoto ha la stessa scadenza degli altri. | `anEmptyWordAfterNextDoesNotLoseItsDeadline` |
| Dubbio 7 · fotografia scartata | Una riga con la causa, solo quando cambia. La causa è anche nel motivo del ritorno. | `theLogSaysWhyAPictureIsOfNoUse` |
| Dubbio 6 · «accetta» oltre i 5 s | Prima di dire `ignored` l'app guarda la finestra del WebSocket arrivata dopo l'invio: se le righe ci sono, la coda è confermata. Se compaiono ancora più tardi, le liste interne si riaccendono. | `rowsSeenOnlyOnTheSocketAreAnAcceptedReplacement`, `aReplacementAppliedAfterItsTimeGivesTheListsBack` |
| 401 e 409 | Fermano solo la selezione in corso. | `onlyARefusalOfTheCommandItselfDisablesTheProcess` |
| URI nei registri nativi | Tolto dall'errore, e ogni riga nativa della build di prova perde gli URI di Spotify prima di arrivare al logcat. | `a_log_line_never_holds_a_uri` (Rust) e verifica statica |
| Avanti subito dopo una ricerca | Attende la risposta fino a 2 s, controllando ogni 250 ms. Se arriva, il brano scelto parte su Soloist; altrimenti va a librespot. Una scelta più nuova interrompe l'attesa. Nel frattempo si sente ancora il brano di prima. | `nextRightAfterASearchWaitsForItsQueueToShow`, `aNewerChoiceEndsTheWaitOfTheOneBefore` |
| Protezioni senza prove | Rilettura prima di scrivere, `start.replaced`, `audibleSince` nel player e nella prova di 8 s del servizio. Nessun cambiamento al codice. | `anAdditionBetweenTheReadAndTheWriteIsNotOverwritten`, `aLateWordOnTheSongBeforeCannotTakeOverAChoiceInTheSameList`, `onlySoundWrittenAfterTheConfirmationIsTheNewSong`, `soundOfAnEarlierSongCannotEndTheTrial` (`PlaybackServiceReviewTest`) |

Tolte una alla volta, le quattro protezioni fanno cadere ciascuna la propria prova e nessun'altra delle 174 di `SoloistLostListPlayerTest` e `PlaybackServiceReviewTest`.

`seededLongListsAndFalseStarts` ha quattro gesti in più: stop nei primi secondi, pausa dal PC prima del suono, fotografia in ritardo e risposta che arriva durante l'attesa.

**Dopo il ricontrollo.** Un secondo passaggio del revisore ha trovato troppo largo il confronto col WebSocket e tre effetti delle correzioni qui sopra.

| Punto | Correzione | Prova |
|---|---|---|
| A · conferma dal WebSocket troppo larga | Le righe `queue` in testa alla finestra devono essere esattamente quelle inviate, né meno né di più. Una finestra piena, 10 o 80 righe, che finisce proprio con l'ultima inviata non conferma: ce ne possono essere altre. | `anIgnoredSearchBehindManualSongsIsNotConfirmedByThem`, `aLostCleanupIsNotConfirmedByTheRowsItKept`; `aLostRemovalPutsTheSongBackOnTheScreen` (controllo) |
| B · Avanti riportava al brano 1 | Una parola di Soloist sul brano vecchio non sostituisce più la scadenza di Avanti, che conosce il brano chiesto. | `aWordOnTheOldSongDoesNotStealTheDeadlineOfNext` |
| C · `applied late` per errore | Le righe attese si dimenticano alla scelta successiva o alla prima aggiunta a mano dal telefono. | `aSongQueuedByHandIsNotALateAnswer` |
| D · Connect fermo a lungo | Nessuna nuova scrittura finché Connect mostra la stessa fotografia dell'ultimo invio. Prima erano 9 in 40 s, ora una. Scegliendo un'altra lista, i brani che possono essere ancora sul dispositivo contano come residui anche se la fotografia non li mostra. | `nothingIsWrittenAgainWhileConnectStandsStill`, `aMixAfterASocketConfirmationKnowsWhatMayBeWaiting` |
| Protezioni senza prove | Finestra arrivata prima dell'invio, e tipo `queue` delle righe. | `onlyQueuedRowsAfterTheWriteConfirmIt`; `a socket window confirms a write only when its queued rows are exactly those sent` (`SoloistQueueTest`) |

**Non chiusi:**

- **Rilievo 3** (modifiche che si vedono ma non esistono se Soloist ignora il comando): dipende dalla risposta di stasera. Se è «ignora», va chiuso prima dell'unione.
- **Canzone a mano doppia**, insieme al rilievo 3: toccandone una più avanti in coda, se Soloist ignora il comando il ritorno a librespot la mette due volte.
- **Canzone messa a mano dal PC** subito dopo una ricerca ignorata, prima di ogni altra scelta: se è proprio l'unica riga che mancava, `applied late` esce ancora per errore. L'app non può distinguerla da una risposta tardiva.
- **Dubbi 8, 9, 10 e 11:** da guardare sul telefono.
- **Altri ritocchi**, per la seconda parte: il punto chiesto con la barra mentre si aspetta il suono, il brano 1 che finisce prima della conferma della coda, un altro brano scelto dal PC con la coda ancora da sistemare.
- **Protezioni senza prova propria:** `keepsManualQueue` alla ripresa di Media3, la distinzione `heard` nel residuo, `musicElsewhere` in `poll` e tre casi in Rust. Per «Uscita con `set_queue` senza risposta» ora c'è la prova di Avanti.

### Cosa è stato tolto

- **L'elenco dei residui, la fotografia «troncata» e lo spegnimento per motivo.** Li sostituisce un segno solo, `unsettled`: la coda del dispositivo può essere diversa dalla lista. Finisce con una conferma o con il ritorno a librespot.
- **Il rifiuto preventivo del Play con 80 righe** e la sostituzione della coda per le semplici aggiunte a una playlist.
- **Il conteggio dei secondi dell'invio nel player.** La scadenza è solo nel registro delle occorrenze.
- **`watchSocketOutput`.** Avanti, passaggio naturale e ripresa usano un solo controllo, `watchAudio`.
- **Il Play sostitutivo del trasferimento** inviato fuori dal player.

### Lasciato alla seconda parte

Opus 4 e 7, Astra 4, 5, 7 (prima parte) e 11. Due sono toccati di riflesso:

- **Opus 4, Astra 5:** in una playlist senza righe nostre non si riscrive più la coda, quindi una canzone tolta dal PC non viene rimessa. Nelle liste interne e durante una pulizia il problema resta.
- **Opus 7:** scegliere un altro brano mentre un `set_queue` è senza risposta riporta a librespot solo se la risposta non arriva entro altri 2 s.

Due comportamenti da conoscere:

- In una playlist non si può togliere o spostare un brano oltre la finestra pubblicata da Soloist: la riga torna al suo posto.
- Ripeti tutto su una lista interna resta a librespot, come nel giro 6.

### La build di domani

```
bash gradlew.lf -Pfluidify.soloist=true -Pfluidify.nativeLog=true -Pfluidify.coreAbis=arm64-v8a :app:assembleDebug
```

Senza `-Pfluidify.nativeLog=true` i registri nativi non ci sono. Il registro privato di Soloist c'è in ogni build `.e4` di debug:

```
adb shell run-as dev.pampa.fluidify.e4 cat files/soloist/soloist.log | grep " S2 "
adb logcat -s squarecore SquarePlayer RemoteConnect
```

Prima della prova svuotare dal PC la coda di Soloist: le righe del giro 4 non hanno marchio e conterebbero come `manual`. Poi una ricerca, il primo di 3 brani diversi, Ripeti spento, 10 secondi di ascolto senza toccare altro.

### Come leggere il registro

Le righe che decidono, in ordine:

1. `S2 set_queue sending ours=2 manual=0 rows=N`: il comando parte, con 2 canzoni nostre. Se manca, leggere il motivo in `S2 leaving Soloist` o in `S2 queue check postponed`.
2. `S2 set_queue delivery=… ms=…`: cosa ha risposto la consegna e dopo quanto. `accepted` dice solo che Spotify ha preso in carico il comando.
3. `S2 queue read … after_ms=…`: ciò che Connect mostra dopo l'invio. Si scrive solo quando cambia.
4. `S2 queue picture discarded cause="…"`: la fotografia di Connect c'era o mancava, ma non serviva. Nel primo secondo dopo una scelta è normale, di solito con `another song in front`. Conta se è l'ultima.

| Risposta | `delivery=` | Ultima `S2 queue read` | Riga finale |
|---|---|---|---|
| **Accetta** | `accepted` | `ours=2/2 uid=same:2 … revision=changed` | `S2 queue confirmed ours=2 manual=0` |
| **Accetta e riscrive gli UID** | `accepted` | `ours=2/2 uid=qN:2`, oppure `numeric`, `empty`, `other` | `S2 queue confirmed rewritten ours=2 manual=0` |
| **Accetta, ma Connect tarda** | `accepted` | `ours=0/2 … revision=same` | dopo 5 s `S2 queue confirmed ours=2 manual=0 by=websocket`. La musica resta su Soloist |
| **Ignora** | `accepted` | `ours=0/2 uid=none … revision=same` | dopo 5 s `S2 leaving Soloist reason="set_queue ignored" to=librespot`, e mai `set_queue applied late` |
| **Rifiuta** | `refused … reason=400` (o un altro 4xx) | quella prima dell'invio | subito `S2 leaving Soloist reason="set_queue refused" to=librespot` |

Campi della lettura: `connect` sono le righe viste da Connect, `ws` quelle dell'ultima finestra del WebSocket, `last` il tipo dell'ultima riga, `owned` quante il registro riconosce come nostre, `ours` quante delle canzoni inviate si ritrovano. `provider` e `is_queued` sono i valori ricevuti per quelle righe, con il conteggio.

- **Si ferma a 80?** Dopo aver letto l'esito, aprire una playlist da oltre 80 brani. `connect=80` accanto a `ws=80` conferma il limite. Un numero più alto lo smentisce.
- **Esito tardivo.** Se dopo `set_queue ignored` compare `S2 set_queue applied late, internal lists back on`, Soloist ha accettato oltre i 5 s: la risposta è «accetta», non «ignora». Attendere 15 s prima di concludere, senza mettere canzoni in coda né scegliere altro: da quel momento l'app smette di aspettare quella risposta. La riga esce solo se le canzoni in coda sono esattamente le nostre, segnate `queue`; se un `queue_changed` le mostra insieme ad altre o con un altro `sources`, conservare il registro.
- **`by=websocket`.** Soloist ha accettato, ma Connect non lo mostrava ancora. In coda c'erano esattamente le righe inviate, quindi la risposta è certa. Al contrario, `set_queue ignored` con in coda dal PC altre canzoni, oppure 10 o 80 righe esatte, può ancora essere un «accetta»: guardare i `queue_changed`. Con la coda svuotata prima e 3 brani non succede. Gli UID non si sanno: cercarli in una lettura successiva, per esempio aprendo un'altra ricerca.
- **`S2 queue confirmed before the next choice`.** Esce saltando in fretta: la risposta al comando di prima è arrivata durante l'attesa. Vale come «accetta».
- **Revisione cambiata ma `ours=0/2`.** Soloist ha toccato la coda senza tenere le nostre righe. Conservare il registro, è un caso non previsto.
- **`ours=2/2` con `provider=context:2` o `autoplay:2`.** Le canzoni ci sono ma non come coda dell'utente: la conferma può mancare e il registro finire con `ignored`.
- **`reason="set_queue not sent"`.** Il comando non è arrivato o non valeva più (rete, 401, 404, 409, 5xx): il numero è nella riga `delivery=refused`. La prova non dice niente su Soloist e va ripetuta.
- **Nessuna `S2 queue read`**, e dopo 20 s `no picture from Connect in 20 s, <causa>`. La prova non dice niente su `set_queue` e va ripetuta. La causa dice cosa guardare:

| Causa | Significato |
|---|---|
| `no picture` | l'app non ha ricevuto niente da Connect |
| `no song on any device` | Connect risponde, ma nessun dispositivo ha un brano |
| `no active device` | c'è un brano, ma nessun dispositivo è attivo |
| `another device is active` | attivo è un altro: il PC, oppure librespot sul telefono |
| `another song in front`, `no song in front` | Soloist è attivo, ma Connect mostra un altro brano o nessuno |
| `a later copy in front` | è già in corso una riga nostra uguale al brano scelto |
| `unreadable picture` | la risposta non ha i campi attesi: conservare il registro |
| `still the picture before the last set_queue` | Connect è fermo a prima dell'ultimo invio e l'app non riscrive. Da sola non decide |

Con Connect fermo possono ripetersi `S2 queue check postponed`, uno ogni 20 s circa, ma non `set_queue sending`: più invii con la stessa fotografia sarebbero un difetto.

- **`reason="set_queue unanswered in 20 s, <causa>"`.** Il comando è partito e accettato, poi le fotografie di Connect non servivano più. Con la causa si capisce perché; la prova va ripetuta.
- **`reason="a set_queue still unanswered"`.** Esce saltando in fretta: nei 2 s di attesa la risposta al comando di prima non è arrivata. Da sola non dice se Soloist lo ignora.

Ogni ritorno a librespot ha una riga sola, `S2 leaving Soloist reason="…" to=…`. Con `to=nobody, another device has the music` la musica resta all'altro dispositivo.

### Prove sulla VM

**Consegna di `f6e2d792`:**

- **Prima della correzione.** Le prove nuove sul codice di `010cb775`, che contiene solo la parte Rust: **22 fallimenti su 161** nelle tre classi `SoloistLostListPlayerTest`, `PlaybackServiceReviewTest` e `MediaBrowseAccountBoundaryTest`. In Rust cadevano le due prove nuove su A-A-B. Con le correzioni passano tutte.
- **Prima coppia di corse complete**, su `41df9f11`: una caduta ciascuna, `SoloistQueueProbeTest.switchChangesOnlyTheNextInternalPlay`. Non era l'app: le due prove nuove del trasferimento lasciavano partire in sottofondo la ricerca di un Soloist vero, e l'errore finiva nella prova successiva.
- **`callAfterTrialPlayMustReclaimTheAccountOnGain`** è caduta una volta in una corsa mirata. Ripetuta da sola passa 200 volte su 200 sia su `010cb775` sia sul codice nuovo. Con la pulizia tenuta aperta fino al ritorno del focus (`aGainDuringTheCleanupStillReclaimsTheAccount`) il recupero avviene 200 volte su 200. È la gara della prova descritta nel giro 5: guardava il risultato prima che finisse il lavoro di rete. Ora lo aspetta.
- Le due correzioni alle prove sono in `7dd5e79b`, che non tocca il codice dell'app.

Corse complete su `7dd5e79b`, ciascuna in una copia separata dei file tracciati:

| Corsa | Superate | Classi | Durata | Attesa in coda |
|---|---|---|---|---|
| `solo-g7-con` | **3.719 su 3.719** | 475 | 24 min 3 s | 6 min 37 s |
| `solo-g7-senza` | **3.276 su 3.276** | 424 | 20 min 6 s | 6 min 30 s |
| `cargo test --lib` in `native/` | **75 su 75** | — | 17,98 s | — |

Nessun errore e nessuna prova saltata. Con Soloist: 3.072 dell'app, 283 di soloist, 204 di Wear, 97 di wear-protocol, 63 di core. `S25DiscoveryTest` non è caduto. Passano anche le cinque verifiche statiche di `python3 tests/test_soloist_contracts.py`.

**Dopo la revisione** (`de68d08e`):

- **Prima della correzione.** Le prove nuove sul codice di `f6e2d792`: **12 fallimenti su 177** nelle stesse tre classi. Con le correzioni passano tutte.

| Corsa | Superate | Classi | Durata | Attesa in coda |
|---|---|---|---|---|
| `solo-g7r-con` | **3.733 su 3.733** | 475 | 19 min 42 s | 1 min 7 s |
| `solo-g7r-senza` | **3.290 su 3.290** | 424 | 15 min 54 s | 6 min 16 s |
| `cargo test --lib` in `native/` | **76 su 76** | — | 17,66 s | — |

Nessun errore e nessuna prova saltata. Con Soloist: 3.086 dell'app, 283 di soloist, 204 di Wear, 97 di wear-protocol, 63 di core. Le cinque verifiche statiche passano. `solo-g7r-nativelog` ha rifatto la build di prova.

**Dopo il ricontrollo** (`92ba3331`, il codice finale):

- **Prima della correzione.** Le prove nuove sul codice di `1c451a3c`: **6 fallimenti su 121** in `SoloistLostListPlayerTest`.
- **Protezioni tolte una alla volta:** otto, e ciascuna fa cadere soltanto la prova che la riguarda.

| Corsa | Superate | Classi | Durata | Attesa in coda |
|---|---|---|---|---|
| `solo-g7s-con` | **3.741 su 3.742** | 475 | 26 min 37 s | 2 min 24 s |
| `solo-g7s-senza` | **3.298 su 3.298** | 424 | 21 min 27 s | 6 min 36 s |
| `cargo test --lib` in `native/` | **76 su 76** | — | 18,78 s | — |

L'unica caduta è `S25DiscoveryTest.missingEvidenceAfterUpdateExpiresWithoutForgetting`, riga 138: il difetto noto delle AirPods, corretto su un altro ramo. Nella corsa senza Soloist la stessa prova passa. La corsa non è stata ripetuta. Con Soloist: 3.094 prove dell'app, 284 di soloist, 204 di Wear, 97 di wear-protocol, 63 di core. Le cinque verifiche statiche passano.

**Registri nativi** (consegna di `f6e2d792`). `solo-g7-nativelog` ha compilato insieme la debug con `-Pfluidify.nativeLog=true` e le librerie della release. Nell'APK debug `libsquarecore.so` scrive nel logcat. La libreria della release non contiene la funzione di Android che lo fa, e nemmeno quella delle due corse complete.

Il binario di Soloist non è stato eseguito sulla VM. `SquareApp.kt`, AirPods, impostazioni, Libreria, `PlayerState.kt`, `engine/`, manifest di distribuzione, Pathfinder e icona sono invariati.

## Giro 8

Nasce dalla prova sul Galaxy S25 del 17 dicembre (`ESITI-17-12.md`). Parte da `cac76caf`. Le tabelle del giro 7 su `set_queue` («accetta», «ignora», «rifiuta») valgono solo per le build di allora: ora si sa che il comando è accettato e che gli UID restano uguali.

### Cosa è stato chiuso

Le prove sono in `SoloistLostListPlayerTest` quando non c'è altra indicazione. Ognuna fallisce prima della correzione, salvo quelle segnate «controllo».

| Punto | Correzione | Prova |
|---|---|---|
| **1 · D1**, barra ferma dopo circa un secondo | La posizione segue la musica scritta, non gli eventi `position_sync`, che il Soloist vero non manda. Tiene con pausa, salto, cambio di brano, `flush`, cambio di uscita e ripeti del brano singolo. Testi, sessione, orologio, widget, posizione salvata e passaggio a librespot leggono tutti la stessa posizione del player. | `theBarGoesOnForTheWholeSongOnTheWordOfItsStart`, `theNextSongsBarStartsFromZeroAndAsksForItsPlace`, `aRepeatedSongStartsItsBarOverWithNobodySayingSo`, e `SoloistPcmTest` |
| **2 · D2**, il brano toccato parte sempre | Se parte un brano diverso, non si sente: l'app rimanda la lista brano per brano. Lo ricorda finché resta aperta: la volta dopo quel brano parte subito così. | `theSongTouchedStartsThoughTheirMixLacksIt`, `theWrongSongIsNotHeard`, `theSongTouchedStartsThoughTheirFirstWasAlreadyPlaying` |
| **2 · D2**, la coda mostrata è quella che suona | Se la lista del dispositivo è diversa, quella sullo schermo prende il suo ordine dopo tre letture uguali. Se coincide non cambia niente e il contesto resta la playlist. | `theQueueShownIsTheOneThatPlays`, `nextBeforeTheListsAreComparedGoesToTheSongOnScreen`, `shuffleShowsTheOrderItPlays`; `aPlaylistAsTheirsKeepsItsContextAndItsRows` (controllo) |
| **2**, passaggio da librespot | Soloist riceve la playlist solo se la lista è nel suo ordine. Librespot ora lo dice: i brani in coda a mano non contano, una riga spostata o tolta sì. Una playlist ordinata per titolo, o in casuale, va brano per brano. | `aPlaylistInAnotherOrderReachesSoloistSongBySong`, `restoredQueueReachesSoloistAndOnlyItPlaysPastTheNativeDeadline` (`PlaybackServiceReviewTest`), `theListIsItsContextUntilOneOfItsRowsMoves` (`PlayQueueTest`) |
| **3 · D5**, Ripeti tutto su una ricerca | Resta su Soloist. L'app accoda i giri e li rifornisce a metà: si ricomincia dal primo brano, senza copie né residui, anche a schermo spento. Il Ripeti del dispositivo si usa solo se la lista ha un brano. | `repeatAllOnASearchStartsOverFromTheFirstSong`, `repeatAllCanBeTurnedOnAndOffWhileASearchPlays`, `repeatAllOnASingleSongIsTheDevicesOwn`, `enablingRepeatAllDuringAnInternalListStaysOnSoloist` (`PlaybackServiceReviewTest`) |
| **5 · Opus 4**, canzoni tolte dal PC | Ciò che il PC toglie resta tolto, anche nelle ricerche. | `whatThePcTakesOutStaysOut` |
| **5 · Opus 7, Astra 5**, rimozioni e trascinamenti | Valgono anche ravvicinati o mentre la lista successiva parte. | `quickRemovalsAreAllKept`, `aRemovalWhileTheNextListLoadsIsKept`, `draggedSongsStayWhereTheyAreLeft` |
| **5 · Astra 7**, prima parte | Un Play ritirato non passa più per il brano successivo. | `aWithdrawnPlayIsNotTheNextSong`; `afterAWithdrawnPlayTheNextSongStillComes` (controllo) |
| **5 · Altri ritocchi** | Il punto chiesto sulla barra prima del suono arriva anche a librespot. Se il primo brano finisce prima che la coda sia pronta, parte il secondo. | `aPlaceAskedForBeforeTheSoundIsTheOneLibrespotStartsFrom`, `aSongThatEndsBeforeItsQueueIsThereIsFollowedByTheNext` |
| **6 · Cerca** | La pressione lunga su un brano apre lo stesso menu delle playlist. Vale anche per i brani recenti. | `SearchLongPressTest` |
| **6 · Registro** | Una riga quando la lista del server è diversa, una quando parte un altro brano, e una volta sola il nome degli eventi mai visti finora. Nessun titolo né identificativo. | `theLogTellsWhatBecameOfTheQueue`, `SoloistEngineTest` |
| **6 · Traccia audio in pausa** | Tornando da Soloist, la dissolvenza in entrata riavviava la traccia di librespot anche in pausa. Ora riparte solo se si suona. Quella di Soloist viene già rilasciata in pausa. | `AudioOutputPausedTest` |
| **Debito · `SoloistNetworkTest.rapid…`** | Era la prova: il lavoratore di quella precedente cambiava ancora la rete. In ripetizione stretta 994 cadute su 1.500 prima, 0 su 1.500 dopo. | la stessa prova |
| **Debito · `SquareApplication.onCreate`** | A fine prova le coroutine dell'applicazione vengono fermate e attese. Su un telefono non cambia niente: Android non chiama mai `onTerminate`. | `ApplicationEndsTest` |

Non hanno più senso dopo il punto 4: **Astra 4 e 11**, perché il registro delle impronte non esiste più, e **l'attesa di 2 s di Opus 7**, perché la scelta successiva non aspetta più la risposta.

Le prove nuove di `SoloistLostListPlayerTest`, eseguite sul codice con il solo punto 1, cadono in **25 su 129**.

### Il finto Soloist e le sequenze casuali

`FixtureSoloist` si comporta come quello vero: nessun `position_sync`, `set_queue` accettato con gli stessi UID, contesto risolto da una lista sua, primo brano se quello chiesto le manca, Connect fermo a 80 righe, copie con Ripeti su un brano solo.

`seededGesturesOnADeviceWithAListOfItsOwn` fa 210 giri, e una volta ne ha passati 400. Mescola Mix con lista diversa, Ripeti tutto oltre la fine, coda a mano, Avanti prima della conferma, rimozioni, trascinamenti e chiusura dell'app. Ha trovato sei difetti, corretti in `84c2461a`:

- il brano sbagliato riconosciuto un secondo dopo, se era quello che già suonava;
- un'aggiunta dal PC in fondo alla coda persa con Connect in ritardo;
- la coda mostrata ferma dopo aver tolto Ripeti da una playlist;
- giri di troppo con Ripeti e un brano che manca dalla lista del server;
- brani a mano mostrati in fondo quando la lista ricomincia;
- due brani scelti in fretta contati come rete lenta, con qualità più bassa e riavvio di Soloist alla prima pausa (`choosingSongsDoesNotLowerTheQuality`). Visto nel codice, non confermato sul telefono.

### D2 · perché le due versioni differiscono

**Dal codice**, non verificato dalla VM, che non accede a Spotify:

- Fluidify legge il Mix dal servizio del web player, con quella identità e la lingua del telefono. Se non riesce usa la Web API, senza lingua. Può mostrare una copia locale fino a 7 giorni.
- Soloist riceve solo l'indirizzo del Mix e lo risolve per conto suo, con un altro client e un'altra richiesta.
- I Mix si compongono a ogni richiesta, e nessuna delle due porta una versione comune.

La causa quindi non si toglie alla radice, perché l'app non può scegliere la versione che Soloist riceve. Le due regole si applicano sul dispositivo. La lingua nella Web API non è stata aggiunta: non c'è prova che conti, e cambierebbe le liste anche a chi non usa Soloist.

La trappola di `set_queue` è evitata: quando la lista va brano per brano, il contesto è il solo brano toccato, non la playlist. Dopo i nostri brani non si risente la playlist.

### Cosa è stato tolto e cosa resta

Via il registro delle impronte, il riconoscimento degli UID riscritti, le attese e lo spegnimento per `set_queue` ignorato, la conferma dal WebSocket e il rifiuto di Ripeti tutto. `SoloistQueuePlan.kt` passa da 466 a 321 righe.

**Nel complesso il codice non è più piccolo:** in `soloist/src/main` sono 626 righe in meno e 970 in più. Le aggiunte sono la posizione (D1), il confronto delle liste (D2) e i giri di Ripeti (D5).

Protezioni rimaste, ciascuna per un caso vero:

- **Prefisso degli UID:** distingue le nostre righe da quelle messe dal PC. La coda di Spotify sopravvive alle scelte e ai riavvii.
- **`unsettled` e `holdsOurs`:** sul dispositivo possono esserci ancora righe nostre di una ricerca di prima, che suonerebbero davanti al Mix.
- **`writtenOver`:** non si scrive sopra una fotografia di Connect già superata dal nostro ultimo invio. Connect arriva fino a 0,9 s dopo.
- **Un secondo di attesa dopo una parola del dispositivo**, per lo stesso ritardo.
- **20 s senza una fotografia utile, o tre scritture:** solo quella scelta torna a librespot. Copre rete assente e PC che modifica insieme a noi.
- **Finestra tagliata:** con 80 righe che finiscono con un brano a mano non nostro, può essercene altri dopo. Non si sostituisce niente.
- **Copia successiva in testa:** con A-A-B, una riga nostra uguale al brano scelto non vale come conferma.

### Dopo la revisione

La revisione (`docs/piano-4.0/revisioni/SOLOIST8.md`, `9aac3396`) ha trovato dodici rilievi, R1 bloccante. Il suo ramo è entrato con un avanzamento veloce. Le sue 15 prove, 14 in `SoloistLostListPlayerTest` e una in `SoloistPcmTest`, falliscono su `363f959e` e ora passano. Sono identiche a `9aac3396`: nessuna è stata cambiata.

| Rilievo | Correzione | Prova |
|---|---|---|
| **R1 · bloccante**, la scelta del PC resta dietro ai giri della ricerca | La lista è nostra finché Soloist suona il contesto che gli abbiamo dato, o un brano nostro. Se Soloist nomina un altro contesto, o suona un brano che non è nostro né scelto da Spotify dopo la fine, la lista è lasciata. Si tolgono solo le righe `fluidify-s2-`, il rifornimento si ferma e si mostra la coda di Soloist. Con Ripeti acceso il Ripeti del dispositivo torna dopo la pulizia, così la playlist del PC gira. Non contano come «altrui»: fine della lista con le scelte di Spotify, brani messi a mano, un contesto dato come `linked`, notizie in ritardo di una scelta nostra precedente. In dubbio l'app chiede lo stato e intanto tace (1 s). | `revisione8_iGiriDellaRicercaNonRestanoDavantiAllaPlaylistDelPc`, `revisione8_laRicercaNonRestaDavantiAllaPlaylistDelPc`, `revisione8_laPlaylistDelPcNonDiventaLaNostraRicerca`; `aPlaylistChosenOnThePcPlaysAloneAndGoesRound`, `aChoiceOnThePcBeforeTheQueueIsSettledStaysOnSoloist`, `aPlaylistChosenOnThePcIsSeenWithoutItsNameToo`, `thePcsQueueByHandSurvivesOurCleanup`; controlli: `ourOwnListIsNotTakenForSomebodyElses` (quattro modi di nominare il contesto, ricerca e playlist, con e senza Ripeti), `lateNewsOfTheListBeforeIsNotSomebodyElsesChoice` |
| **R7**, la playlist del PC con un brano in comune non si vede | Stessa correzione: con un contesto altrui si mostra la finestra di Soloist, anche se il brano è nella lista. Toccando una sua riga, quella coda diventa la lista. Salvata, perde le scelte di Spotify dopo la fine. Un brano messo a mano resta «a mano», non «della playlist del PC». | `revisione8_laPlaylistDelPcSiVedeAncheSeIlBranoENellaNostra`; `aRowOfThePcsQueueStartsThatQueue`, `aSongByHandAmongThePcsIsNotOfItsPlaylist`, `aSongByHandGoneAmongThePcsDoesNotComeBack` |
| **R2**, i brani che solo il server conosce non hanno durata | Durata nei metadati. I brani senza nome o senza durata si completano dal catalogo, una richiesta per gruppo, con un ricordo di 500 brani. Hanno anche collegamenti ad artista e album e provenienza (`CONTEXT_LABEL`). | `revisione8_ilBranoDelServerHaDurataEProvenienza`; `theirSongsHaveTheirLinksToo`, `SoloistLogTest` |
| **R3**, il brano tolto torna alla riapertura | Quando il contesto cade, le righe escono senza `CONTEXT_ORDERED`: la riapertura e librespot suonano la lista, non la playlist. Lo stesso per l'ordine del dispositivo adottato se manca un brano tolto, da qui o dal PC. Un altro ordine della stessa playlist (casuale) non è una modifica. | `revisione8_ilBranoToltoDallaPlaylistNonTornaRiaprendo`; `aSongTakenOutHereStaysOut`, `aSongTakenOutOnThePcStaysOut`; controllo: `anotherOrderOfThePlaylistIsNoEdit` |
| **R4**, due Avanti veloci portano a librespot | Si contano gli Avanti senza risposta (10 s al massimo), non un brano solo. | `revisione8_dueAvantiVelociDopoUnToccoSbagliatoRestanoSuSoloist`; `quickStepsThroughAWithdrawnSongStayOnSoloist` |
| **R5**, tocchi ravvicinati presi per «brano mancante» | Al primo segno di un altro brano si tace e si chiede lo stato, subito, a 1 s e a 3 s. È certo se nulla suonava prima, se lo stato nomina il contesto appena dato, se Soloist annuncia il brano sostituito, o se l'altro brano è ancora lì dopo 1 s (3 s se è quello che suonava, e solo se è ripartito dall'inizio). `missing` si scrive solo dopo, e si cancella se poi quel contesto suona il brano. **Guardia separata** contro il giro di Play: il secondo Play va senza contesto e vale una volta sola. Una lista che va riga per riga si salva senza «contesto in ordine». | `revisione8_loStatoDelBranoAppenaPartitoNonFaRipartireIlSecondoTocco`, `revisione8_lAnnuncioDiUnAvantiNonVuolDireCheIlBranoToccatoManca`; `aDeviceThatNeverStartsTheSongAskedIsNotAskedForever`, `theSongTouchedStartsSoonAlsoWhileAnotherListPlays`, `nextAtOnceToASongTheirListLacks`, `aListGoneRowByRowIsSavedWithoutItsContext`; controllo: `aSlowPlayIsNotAskedTwice` |
| **R6**, il tasto del casuale cambia e la coda no | Sulle liste dell'app (ricerche, liste riga per riga, passaggi da librespot) il casuale mescola qui il resto della lista, e spento rimette l'ordine di partenza. Una lista toccata col casuale acceso parte mescolata. L'ordine di partenza va anche nella coda salvata e a librespot. Il casuale di una playlist resta del dispositivo. | `revisione8_ilCasualeSuUnaRicercaFaQualcosa`, `revisione8_spegnereIlCasualeDopoIlPassaggioRimetteLOrdine`; `shuffleOnASearchShufflesItAndTurningItOffPutsItBack`, `aListTouchedWithShuffleOnIsShuffled`, `aShuffledHandoverKnowsTheOrderItHad` |
| **R8**, 8 s di silenzio su un brano non disponibile | `playback_error`, «failed to parse playlist link» e «rejecting play request» mentre si aspetta la partenza: subito a librespot. Se c'è un Play ritirato in giro, l'errore potrebbe essere suo: si aspettano 2 s, e si passa solo se non arriva musica. | `revisione8_unErroreDiRiproduzioneNonSonoOttoSecondiDiSilenzio`; `theRefusalOfAWithdrawnPlayDoesNotStopTheNewOne`; controllo: `anErrorOfAnotherKindDoesNotLeaveSoloist` |
| **R9**, l'orologio prende una lettura tarda per una traccia nuova | `SoloistOutput` dice quando crea una traccia (`MusicClock.onTrackMade`). Un numero più basso non vuol più dire niente. | `revisione8 una lettura della testina arrivata tardi non e' un'altra traccia`; `a track made again by a write counts from zero and the place goes on` (`SoloistAudioTest`) |
| **R10**, un Avanti spegne il casuale del PC | Il Play porta casuale e Ripeti come li ha detti Soloist per ultimo, se l'app non ha chiesto altro dopo. | `revisione8_unAvantiNonSpegneIlCasualeDelPc`; `aNextDoesNotUndoThePcsRepeat` |
| **R11**, un brano solo con Ripeti e un brano a mano | Il giro conta anche il brano solo quando in testa c'è un brano a mano. | `revisione8_unBranoSoloTornaDopoQuelloAMano` |
| **R12**, nomi dei brani dopo l'uscita dall'account | `named` si svuota con l'account. | `theNamesOfTheSongsGoWithTheAccount` (`SoloistEngineTest`) |
| **Non verificato**, coda che cambia sotto il dito | Il trascinamento tiene la riga presa per chiave, non per indice: se la coda cambia durante il gesto (un brano che finisce, una riga tolta dal PC, un brano aggiunto davanti) si sposta la stessa riga. Una sola mossa alla volta. | `QueueDragTest` (4 prove) |

**Il finto Soloist.** `FixtureSoloist` è meno gentile nei cinque punti del revisore:

1. Un Play dell'app su una playlist o un album senza lista del server riceve la nostra lista più un brano suo, in fondo. I Play del PC restano come inviati. Le prove di prima che confrontano la lista esatta, 16 di `SoloistLostListPlayerTest` e il dispositivo di `PlaybackServiceReviewTest`, usano `asSent = true`: il loro scopo non è il brano mancante. Le prove della revisione non sono toccate.
2. Le risposte possono arrivare in ritardo (`replyMs`), sempre nell'ordine.
3. Il PC può scegliere una playlist (`pcPlays`), senza cambiare casuale e Ripeti.
4. `get_queue` dà i nomi solo alle prime 10 righe, prima e dopo.
5. `seededGesturesOnADeviceWithAListOfItsOwn` usa il casuale anche nelle ricerche, fa scegliere playlist al PC e ha risposte in ritardo di 0, 150 o 400 ms.

Con queste aggiunte le sequenze casuali hanno trovato otto difetti, tutti corretti con una prova propria:

- un Avanti subito dopo un tocco, con il brano che manca alla lista del server, preso per l'eco del Play ritirato;
- il casuale sulla lista del PC, senza che l'app chiedesse la coda nuova;
- le scelte di Spotify salvate come brani della playlist del PC;
- un brano a mano salvato come brano della playlist del PC, che alla riapertura faceva partire il primo della playlist;
- un brano a mano tolto o ascoltato mentre suonava la lista del PC, rimesso in coda dalla lista toccata dopo;
- una lista riga per riga salvata col suo contesto, che alla riapertura rifaceva il giro del brano sbagliato;
- dopo un casuale del PC su una playlist, la finestra di Soloist ferma a prima: un brano a mano trascinato tornava indietro;
- una playlist del PC più lunga di 10 righe, mostrata tagliata dopo un brano messo in coda da qui.

**Una prova cambiata, e perché.** In `seededGesturesOnADeviceWithAListOfItsOwn` l'attesa dopo un tocco passa da 1,5 s a 3,5 s più quattro volte il ritardo delle risposte. Se il brano sbagliato è quello che già suonava ed era appena partito, una ripartenza non si distingue da un Play lento: per R5 si aspettano 3 s, in silenzio. La prova voleva 1,5 s, meno della regola. Fuori dalle sequenze casuali è cambiata solo `another track of Android's, or music thrown away, does not move the place back` in `SoloistPcmTest`: con R9 la traccia nuova va annunciata da chi la crea, e la prova ora lo fa.

**Le sei protezioni che nessuna prova vedeva.** Ognuna ha la sua prova. Tolta una alla volta, la sua prova cade:

| Protezione tolta | Prova | Esito senza la protezione |
|---|---|---|
| Rifornimento dei giri a metà, scrivendo a ogni brano | `protectionRepeatingListsAreFilledAgainAtHalf` | 121 scritture |
| Rifornimento dei giri a metà, solo a coda vuota | stessa | la coda arriva vicino alla fine |
| Contesto altrui non adottato | `protectionTheirContextIsNotTakenIntoOurs` | cade |
| Brano fuori contesto (`inContext`) | `protectionASongQueuedOnThePcDoesNotRewriteOurList` | la lista prende 70 righe |
| Finestra tagliata a 80 in `poll` | `protectionNoWriteOverAQueueLongerThanConnectShows` | scrittura su 79 righe |
| Fotografia più vecchia della finestra WebSocket | `protectionAPictureOlderThanTheWindowIsNotTheQueue` | 80 righe perse |
| Brano successivo quando Soloist si ferma | `protectionTheNextSongWhenSoloistStops` | cade |

### Scelte e limiti

- Con Ripeti tutto su una ricerca, il PC mostra Ripeti spento: i giri li fa l'app. Se lo accende il PC, l'app lo segue. Se il PC sceglie un'altra playlist, il Ripeti del dispositivo torna acceso dopo la pulizia, e la playlist del PC gira da sé.
- Una playlist in casuale, ordinata o modificata a mano, che passa da librespot a Soloist va brano per brano: l'ordine è quello mostrato, ma la cronologia di Spotify non la registra come playlist.
- Un brano toccato e non disponibile passa per la lista brano per brano. Se Soloist risponde con un errore di riproduzione si va subito a librespot, altrimenti dopo 8 s. Non è verificato quando il Soloist vero manda `playback_error`.
- Se alla lista del server manca il brano toccato e suonava proprio il suo primo brano, appena partito, una ripartenza non si distingue da un Play lento: fino a 3 s di silenzio, poi parte il brano toccato.
- In una playlist, un brano trascinato tra «in coda» e «dalla playlist» torna al suo posto. Una modifica che si perde torna com'era dopo 20 s.
- Se il PC svuota tutta la coda di una ricerca, i brani tornano. Togliere singole righe invece vale.
- Oltre le 80 righe, il resto in casuale si conosce solo quando entra nella finestra.
- Una modifica mentre la coda del dispositivo è più lunga delle 80 righe che Connect mostra non si scrive: quella scelta passa a librespot, e la coda del dispositivo resta com'è.
- Se il PC sceglie la stessa playlist che suona qui, la lista resta nostra: non si distingue. Il contesto in `playback_state` segue il formato documentato, ma sul telefono non è mai stato visto. Senza, la scelta del PC si riconosce solo da un brano che non è nostro.
- Il casuale di una lista dell'app la mescola qui. Il casuale di una playlist resta del dispositivo, e dopo il passaggio da librespot la playlist va brano per brano.
- Il trascinamento tiene la riga per chiave nel pannello. Fra il pannello e il servizio, nello stesso processo, il comando porta ancora l'indice: resta una finestra di pochi millisecondi.
- I nomi dei brani oltre la decima riga vengono dal catalogo, con una richiesta. Non è verificato se `get_queue` sul telefono ne dia di più.
- Artisti e album in Cerca non hanno un menu con la pressione lunga. Togliere un brano dai recenti resta nei tre punti e nello scorrimento.

### Prossima prova sul telefono

| Cosa fare | Cosa deve succedere | Riga del registro |
|---|---|---|
| **Ricerca di 3 brani con Ripeti tutto, poi dal PC una playlist sul telefono** | Suona la playlist del PC, nel suo ordine e fino in fondo, e poi ricomincia. Nessun brano della ricerca torna. L'app mostra la coda di Soloist | `somebody else's choice plays, the list here is let go`; nella riga `playback_state` del registro completo `context` passa da `track #n` a `playlist #m` |
| La stessa cosa senza Ripeti, e con una playlist nostra al posto della ricerca | Come sopra; senza Ripeti alla fine arrivano le scelte di Spotify | come sopra |
| Un brano, 3 minuti con pausa, salto e testi | La barra segue la musica fino in fondo | nessuna |
| Un Mix: toccare un brano qualsiasi | Parte quello, e la coda è quella che poi suona | `the device's list differs rows=x/y unknown=n`, oppure `another song than the one asked started, the list goes row by row` |
| Lo stesso brano un'altra volta | Parte subito, senza il silenzio iniziale | non deve ripetersi `another song than the one asked started` |
| Una playlist normale | Come prima, e la cronologia di Spotify mostra la playlist | nessuna delle due righe sopra |
| Ricerca di 3 brani con Ripeti tutto, telefono in tasca per due giri | Ricomincia dal primo, senza copie | `queue confirmed ours=… manual=…`, mai `leaving Soloist` |
| Saltare a pochi secondi dalla fine del primo brano, appena partito | Parte il secondo | `the song ended before its queue was there, playing the next one` |
| Trascinare e togliere due brani in fretta, poi toglierne uno dal PC | Restano come lasciati | `queue confirmed` |
| Scegliere due brani di fila mentre suona | La qualità non cambia | `playback_changed` con `buffering` subito dopo la scelta confermerebbe il difetto corretto |
| Mettere in pausa e attendere un minuto | `dumpsys audio` non ha tracce avviate di Fluidify | nessuna |
| Cerca: pressione lunga su un brano | Si apre il menu, il brano non parte | nessuna |
| Casuale acceso e spento su una ricerca | L'ordine cambia, e spento torna quello di prima | nessuna |
| Togliere un brano da una playlist, chiudere e riaprire l'app | Il brano resta tolto | nessuna |
| Toccare un brano non disponibile nel Paese | Parte subito con librespot, o al massimo dopo 8 s | `leaving Soloist reason="Soloist cannot play it"`: annotare dopo quanto |

Ogni `leaving Soloist reason="…"` è un ritorno a librespot e va conservato. Da segnalare anche un tipo di evento nuovo, come `position_sync` o `context_changed`: finora il Soloist vero non ne ha mandati. Da guardare anche se `get_queue` dà i nomi oltre la decima riga.

### Prove sulla VM

**Dopo la revisione**, corse complete sull'unione con `origin/t3/fluidify-4` (`a01b5467`: morph dei tasti e AirPods giro 8). L'unione non ha avuto conflitti.

| Corsa | Superate | Classi | Durata | Attesa in coda |
|---|---|---|---|---|
| `sg8-con` | **3.974 su 3.982** | 485 | 21 min 10 s | 2 min 39 s |
| `sg8-senza` | **3.524 su 3.532** | 434 | 19 min 40 s | 0 |
| `cargo test --lib` in `native/` | **76 su 76** | — | 18,29 s | — |
| `python3 tests/test_soloist_contracts.py` | **5 su 5** | — | — | — |

APK, manifest e moduli `core`, `soloist`, Wear e wear-protocol sono verdi: 64, 289, 204 e 97 prove. Le 8 cadute sono le stesse nelle due corse, e nessuna è di Soloist:

- **6 del morph:** `MorphAirPods8ReviewTest.thePanelUnderAFinger`, `thePanelUnderAQuickFinger` e `thePanelUnderAFingerWithReducedMotion`, e `MorphAirPods8RecheckTest.aPanelMovedSlowly`, `aPanelMovedInSteps` e `aPanelMovedSlowlyWithReducedMotion`. Rileggono l'immagine appena scattata, ma Roborazzi la scrive solo con `-Proborazzi.test.record=true`: in una cartella `build` pulita il file resta vuoto e la lettura dà `null`. Sul risultato unito passano tutte e 35 le prove delle due classi con quel parametro, e poi anche senza, finché le immagini restano su disco.
- **`ProblemReportsUiTest.problemReportOpensFromItsRowAndOffersLocalZipPreparation`** e **`ArtworkColorTest.uncachedTrackKeepsThePreviousSeedAndPaletteUntilItsCoverArrives`**, sotto il carico della corsa intera. Da sole passano. Su `origin/t3/fluidify-4` senza questo ramo cadono uguali (`sg8-base`, senza Soloist: 2 cadute, proprio queste).

Nessuna prova saltata.

Prima della revisione, su `12b10329`: con Soloist 3.870 su 3.870, senza 3.423 su 3.423, Rust 76 su 76, contratti 5 su 5. I punti 2, 3, 4 e gran parte del 5 sono in un commit solo, `01dcc6f6`: riscrivono lo stesso codice e non si potevano separare.

Corse mirate dopo la revisione: `SoloistLostListPlayerTest` con `PlaybackServiceReviewTest`, 236 prove, verdi tre volte di fila, ciascuna con i 210 giri delle sequenze casuali. Ogni correzione trovata dalle sequenze ha una prova propria: senza la correzione fallisce, con la correzione passa.

Il binario di Soloist non è stato eseguito sulla VM. AirPods, impostazioni, Libreria, `engine/`, `native/`, manifest di distribuzione, Pathfinder e icona sono invariati dal mio lavoro. Prima della revisione, in `SquareApp.kt` sono cambiate solo le righe del menu dei brani, spostate in `TrackContextActions.kt`, e in `core` `PlayQueue.kt` e `LibrespotPlayer.kt`, solo per dire se la coda è ancora la playlist nel suo ordine. Dopo la revisione, fuori da `soloist/`, cambiano solo `PlaybackService.kt` (l'ordine di partenza nella coda salvata), `SoloistLink.kt` (i brani chiesti al catalogo) e `PlayerPanel.kt` (il trascinamento).

#### Dopo il ricontrollo (N1–N3)

Corretti dall'orchestratore il 18/12, con le prove `ricontrollo8_` del revisore (`SOLOIST8.md`, «Ricontrollo»).

| # | Correzione |
|---|---|
| N1 | Nella finestra di Soloist presa come lista, le scelte di Spotify (`autoplay`, Smart Shuffle) non portano il contesto. Il contesto si dà solo se si tocca una riga della playlist, ed è letto dalle sole righe della playlist. |
| N2 | Senza un ordine di partenza da rimettere, il casuale si spegne lo stesso e l'ordine resta com'è. |
| N1b, N1c | La scelta di Spotify si riconosce da quello che Soloist ha detto del brano (`chosenBySpotify`, `isRecommended`), non dalla fonte della riga: una riga già suonata non ne ha più, e Smart Shuffle può segnare una raccomandazione solo nei metadati. |
| Ultimo sguardo, punto 1 | Anche quello che torna a librespot (`handover()`) lascia fuori le scelte di Spotify già suonate, riconosciute dal brano. Prima restavano nella coda salvata, senza contesto, e toglievano il contesto a tutta la lista. Prova `ultimoSguardo8_`: senza la correzione cade, con la correzione passa. |
| N3 | Il trascinamento confronta le righe per contenuto: la stessa coda rifatta (un nome o una copertina completati) non fa ripetere la mossa. |

La prova `revisione8_spegnereIlCasualeDopoIlPassaggioRimetteLOrdine` ora passa a `stageHandover` l'ordine di partenza, come fa `PlaybackService` con `queue.shuffleOrder`. Senza quell'ordine passava solo perché il tasto restava acceso, che è proprio N2.

Restano due casi minori dell'ultimo sguardo (`SOLOIST8.md`), in cui non parte mai un brano sbagliato: un brano scelto da Spotify che è anche nella playlist del PC perde il contesto su quella riga (toccato, va riga per riga sul brano giusto), e dopo `setItems` o con un player nuovo le scelte di Spotify già suonate, se Soloist le tiene ancora nella storia, riprendono il contesto (caso solo teorico). Si chiudono riconoscendo la riga e non il brano, cosa che oggi Soloist non dice per le righe già suonate.

Il revisore ha riletto `679d4d32`: regge. Due note, da non correggere ora. Se sta suonando una scelta di Spotify, resta nella lista salvata senza contesto, e la lista riparte riga per riga: è giusto, il contesto ripartirebbe da un brano che non ha. Con Smart Shuffle su una playlist del PC le raccomandazioni non vengono scartate (`isRecommended` non è nel filtro di `handover()`): restano nella coda salvata senza contesto e la lista va riga per riga, sui brani giusti. È voluto: con Smart Shuffle si tiene quello che si sentiva.

**Da aggiungere alla scaletta del telefono:** ascoltare una playlist dal primo brano, poi toccare un brano tolto dalla playlist su Spotify. Annotare quanto dura il silenzio e se compare `another song than the one asked started`.
