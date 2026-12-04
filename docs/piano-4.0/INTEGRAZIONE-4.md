# Integrazione 4 — riproduzione, Connect e interfaccia insieme

Verifica del 4 dicembre 2026 sul ramo `t3/fluidify-int4`, partito da `9ea83d85` dopo le unioni
di riproduzione e Connect (`d5b64ba7`) e interfaccia (`9ea83d85`). Fluid Engine R26 `68e36130`.

## In breve, per Alessio

- La prima corsa completa con Soloist ha assemblato telefono e orologio e passato 3.081 prove.
- Con le cinque correzioni del ricontrollo, gli APK e i manifest sono verdi. Sono passate 121
  prove mirate con Soloist e 2.778 nella corsa completa senza Soloist.
- La build richiede Java 21. Nel foglio per i dispositivi ogni prova ha un numero unico.

## Gli incroci controllati

Ho confrontato il risultato con entrambi i genitori del merge e seguito i comandi fino al
servizio e al lettore.

| Punto | Verifica |
|---|---|
| `MediaBrowseTree.onConnect` e `onCustomCommand` | `canControl` decide chi può comandare la sessione. `I06_ENQUEUE_CONFIRMED` è offerto e accettato soltanto per l'UID di Fluidify, anche quando il controller di un'altra app è fidato. `I06MediaBrowseIngressTest` esercita i comandi privati e l'accodamento confermato. |
| `MainActivity.kt` | Il Wrapped usa la stessa coda delle richieste di riproduzione, con il controllo dell'account e della richiesta corrente. La spunta arriva dopo `RESULT_SUCCESS` dal servizio. Accodare dalla libreria usa ancora la richiesta Media3 ordinaria. |
| `SettingsScreen.kt` | L'interruttore R10 è in Riproduzione e scrive la preferenza che legge il servizio quando si chiude l'app. Il Laboratorio della R26 è nella pagina App. I requisiti del motore e di ARM64 governano la visibilità di Soloist. La scelta salvata resta disponibile quando si torna a una build compatibile. Le verifiche JVM sono in `KeepPlayingOnCloseTest`, `FluidifyExperimentsTest` e `ReviewSoloistLabChoiceTest`. |
| `SoloistLink.kt` e `Soloist.kt` | Il passaggio di W4-P usa ancora la coda attiva e aspetta la conferma audio per cedere il lettore in ascolto. `AndroidSoloistHost` legge la normalizzazione sempre accesa anche quando «Riprova» avvia il motore prima del collegamento al servizio. Il modello commerciale usato da Connect arriva dallo stesso calcolo nella guida e all'avvio del motore. `PlaybackServiceReviewTest` e `ReviewSoloistLabChoiceTest` coprono il passaggio e la normalizzazione. |
| `MainViewModel.kt` e `SquareApp.kt` | Il trasferimento Connect passa da `withUserOutputSelection`, che dà precedenza alla nuova destinazione durante la pulizia del tentativo Soloist. Le ricerche recenti registrano le aperture con l'accesso dell'account corrente. `SquareApp` collega al Wrapped la conferma di accodamento e il salvataggio, e mostra nelle impostazioni il nome Connect di W4-P. |

## Correzioni dopo il ricontrollo di W4-U

| Punto | Correzione | Verifica |
|---|---|---|
| Accodamento sul dispositivo remoto | Un solo `add_to_queue` sul dispositivo scelto, con l'account e la destinazione ricontrollati prima dell'invio. Il servizio conferma quando Connect accetta il comando per la consegna. L'aggiornamento della coda sul telefono può arrivare più tardi. | `I06MediaBrowseIngressTest` fa rispondere il trasporto simulato senza aggiornare lo specchio e verifica l'unico invio. La prova A22 prevede il controllo sul PC. |
| Conferma dopo l'inserimento | Il servizio verifica account, selezione e sorgente prima della scrittura. Quando arriva la conferma, il servizio risponde successo anche se nel frattempo è cambiato l'account o è arrivata un'altra selezione. | `I06MediaBrowseIngressTest` cambia account dopo l'inserimento e controlla la risposta. |
| Attesa della conferma | Il servizio collega l'osservatore prima di inserire in una coda locale e aspetta fuori da `playbackRouting`. L'attività aspetta al massimo 40 secondi. Il comando remoto deve partire entro 5 secondi, a cui si aggiungono fino a 30 secondi per la chiamata Connect. | `I06MediaBrowseIngressTest` fa passare una nuova selezione durante l'attesa e verifica la scadenza lato attività. |
| Salvataggio in File | La copia riporta l'errore del provider con il messaggio già localizzato. La cancellazione della coroutine viene propagata. | `ReviewWrappedShareLifetimeTest` usa un provider che rifiuta la scrittura con `UnsupportedOperationException`. |
| Pulizia dei file condivisi | Il lavoro parte in I/O nello scope supervisionato usato all'avvio. Un errore del filesystem termina solo la pulizia. | Controllo del percorso di avvio e della gestione delle eccezioni. |

Le correzioni dell'accodamento sono in `7a175c4a`. Quelle di copia e pulizia dei file sono in `deb54c37`.

## Java 21

Robolectric richiede Java 21 per i test con Android API 36. La shell di questo PC parte da
Java 17. Le corse precedenti puntavano `JAVA_HOME` al JBR di Android Studio solo per il processo
Gradle. Il commit `18f9233a` imposta `toolchainVersion=21` in `gradle/gradle-daemon-jvm.properties`
e documenta il requisito nel README. Gradle cerca un JDK 21 installato. Se il JDK è in un percorso
che Gradle non rileva, si può indicarlo con `JAVA_HOME`. Il codice Android continua a compilare
con destinazione JVM 17. [Documentazione Gradle](https://docs.gradle.org/current/userguide/gradle_daemon.html#sec:daemon_jvm_criteria)

Con la shell di serie, `gradlew.bat --version` ha mostrato `Launcher JVM: 17.0.18` e il
criterio Java 21 dal file del progetto. Per le corse, il runner ha usato il JBR `21.0.10`
di Android Studio. Anche il processo dei test JVM usava quel JBR.

Il worktree usa `local.properties` con il solo `sdk.dir`. Il sottomodulo è stato inizializzato
al commit registrato e `engine-doctor.ps1 -AppRoot .` ha dato «Tutto a posto».

## Le corse

Tutte le corse passano dalla coda condivisa `gradle-slots`. Il core Rust è stato compilato
per `arm64-v8a` e `armeabi-v7a`. Gli XML JUnit sono stati contati al termine di ogni corsa,
prima che quella successiva potesse sovrascriverli. Nel worktree i log e i riepiloghi degli XML
sono in `build/int4/`.

| Corsa | Esito | Verifica |
|---|---|---|
| `fy-int4-con-soloist` | PASS, 20 min 22 s | Corsa completa con `--continue`, `-Pfluidify.soloist=true` e `-Pfluidify.coreAbis=arm64-v8a,armeabi-v7a`. Entrambi gli APK debug, controllo del manifest con `release-soloist.txt` e tutte le suite richieste. È finita dopo l'arrivo delle cinque correzioni, con le classi di test già compilate prima delle modifiche. |
| `fy-int4-con-soloist-ricontrollo` | FAIL, 2 min 16 s | Entrambi gli APK, manifest e 62 prove core verdi. Su 59 prove mirate dell'app, 23 hanno trovato un'inizializzazione anticipata di `NativeBridge` e una è scaduta mentre aspettava il clock di Compose. |
| `fy-int4-con-soloist-finale` | PASS, 1 min 12 s | Con le cinque correzioni, entrambi gli APK, manifest e 121 prove verdi. Il core Rust era già compilato. Per le prove del telefono sono state verificate tutte e sei le classi negli XML. |
| `fy-int4-senza-soloist` | PASS, 15 min 37 s | `-Pfluidify.soloist=false`, controllo del manifest con `release.txt`, suite complete del telefono e di Wear. I test Wear sono stati eseguiti di nuovo con `--rerun` sul solo task Wear. |

Il riferimento al metodo JNI inizializzava subito `NativeBridge` anche dove il test sostituiva i
comandi nativi. Ora la chiamata avviene solo durante l'invio. La nuova prova del file verifica la
copia senza dipendere dal clock di Compose. La prova già presente verifica ancora il percorso
completo dal selettore al PNG salvato.

L'APK debug finale del telefono contiene 12 librerie di Soloist per ARM64 e il core ARM64.
L'APK debug Wear contiene il core ARM64 e ARMv7. Entrambi riportano il pacchetto
`dev.pampa.fluidify.e4` e lo stesso certificato di firma. Il controllo del manifest con Soloist
ha verificato 59 voci, quello senza Soloist 55, senza aggiunte rispetto ai rispettivi elenchi.

### Conteggio dagli XML

| Modulo | Con Soloist, corsa completa | Con Soloist, ricontrollo finale | Senza Soloist, corsa completa |
|---|---:|---:|---:|
| `:app` | 2.571 | 59 | 2.576 |
| `:core` | 62 | 62 | — |
| `:wear` | 202 | APK | 202 |
| `:wear-protocol` | 97 | — | — |
| `:soloist` | 149 | — | — |
| **Totale** | **3.081** | **121** | **2.778** |

Zero fallimenti, errori o salti nelle tre corse verdi. `PlayerSeekContinuityTest` e le prove audio
sono passate nelle corse complete. Rilanci per instabilità a tempo delle suite esistenti: zero.

## Le prove sui dispositivi

Nel [foglio delle prove](PROVE-SESSIONE.md) W4-P usa A14–A20 e B27–B30. Le sette prove A di W4-U
sono diventate A21–A27. La pagina e la dicitura sulla normalizzazione di Soloist (vecchia B27 di
W4-U) si controllano insieme nella B5. Il Laboratorio (vecchia B28 di W4-U) è B31.

Il tasto delle cuffie ad app chiusa si prova una volta in A17, a cui rimanda A20. Le ricerche
recenti si controllano in A21. A7, A22, A23 e A26 si possono fare nella stessa sessione del
Wrapped. Il passaggio da librespot e il tentativo senza audio sono nello stesso giro B27.
I rapporti di [riproduzione](correzioni/RIPRODUZIONE.md) e [interfaccia](INTERFACCIA.md) riportano i riferimenti aggiornati.

| Blocco | Galaxy S25 con accessori | Tab S9 | Totale stimato |
|---|---|---|---|
| A, Soloist spento | 6 h 25 min, più 5 min se si fa A25 | 45 min | 7 h 10 min, più A25 |
| B, Soloist acceso | 6 h 10 min | 1 h 30 min | 7 h 40 min |

Le stime sommano i tempi delle righe, arrotondati a cinque minuti. L'orologio è compreso nei
tempi del telefono. Le prove su telefono, tablet, orologio e accessori restano da eseguire.
