# Fluidify 4.0 · Effetti, lossless e lingua dei componenti

Verifica del 14 e 15 dicembre 2026 sulla VM Linux. Ramo `t3/fluidify-resti-piano`, base `2bff5042`, Fluid Engine R38 (`2f13ea06`).
Riferimenti al [punto D2](../PIANO.md) e alla [tabella 2.5 del ricontrollo](../ricontrollo-14-12/PIANO-VS-CODICE.md).

## 1. D2 · Effetti durante l’ascolto con Soloist

| Cosa c’era | Cosa cambia | Prove |
|---|---|---|
| Il pannello di velocità, tono e riverbero era già stato rimosso. `SquareApp` leggeva ancora il riverbero senza usarlo. Il player nascondeva il karaoke e indicava Soloist sulla copertina. | Tolta la lettura rimasta. Quadrante, indicatore sulla copertina, segno sui testi e impostazioni condividono la regola `SoloistPlayerEffects.available`. Toccando il badge si legge quali effetti restano sospesi e quando tornano. | `SoloistUiTest` verifica i due stati della regola. `SoloistEffectsUiTest` usa le preferenze dell’app e cambia il player mentre la schermata è aperta. |
| In Riproduzione rimanevano attive sia la dissolvenza di Fluidify sia la qualità degli effetti, che determina come elaborare velocità e tono. | Mentre `SoloistFront.active` è vero i due gruppi lasciano posto alla spiegazione del badge. Al ritorno a librespot ricompaiono con le selezioni precedenti anche se Soloist è ancora abilitato. | La prova sceglie 9 secondi e qualità leggera, controlla la scomparsa e il ritorno delle due selezioni e verifica i valori salvati di velocità, tono, riverbero e karaoke. |

Il percorso audio era già separato. `SoloistPlayer` non offre il comando Media3 per cambiare velocità e tono.
In `PlaybackService` il ramo Soloist usa la propria uscita. Il riverbero di ExoPlayer e la catena di
`AudioOutput` restano fuori da quel ramo. Librespot riceve la durata della dissolvenza e riprende i parametri
salvati quando viene ricostruito. Le transizioni di Spotify nei Mix restano disponibili. La migrazione una tantum
`neutraliseOnce` per il vecchio pannello resta invariata e non viene richiamata quando si cambia player.

## 2. Dalla qualità audio al lossless

| Cosa c’era | Cosa cambia | Prove |
|---|---|---|
| In Riproduzione la qualità del player integrato offriva Automatico e tre bitrate. Le scelte lossless per rete comparivano solo dopo l’attivazione di Soloist. | Nello stesso gruppo Qualità, una `FluidListRow` presenta Soloist come funzione sperimentale e ricorda che il lossless dipende dall’abbonamento. Con Soloist spento apre un `FluidGlassSheet` con il vero `FluidExperimentsGroup` del Laboratorio e la sua conferma. | `SoloistLosslessUiTest` tocca la riga in `QualitySection`, poi l’interruttore. L’avviso è visibile e la scelta resta spenta in attesa di conferma. |
| Chi chiudeva la guida prima della fine doveva ritrovarla nelle impostazioni di Soloist. | Con l’esperimento attivo e la guida incompleta si torna alla guida. La riga scompare a configurazione completa. Restano invariati `QualityStore` e i comandi separati per Wi-Fi e dati mobili. | La prova controlla la richiesta alla guida e il passaggio a configurazione finita. Simula anche runtime assente, ABI a 32 bit, sospensione e occultamento da remoto. In tutti e quattro i casi non compare il collegamento. |

La disponibilità viene dal Laboratorio. Soloist spento non richiede la lettura della cassaforte. Con Soloist
attivo si attende la prima lettura della guida, per evitare di invitare per un istante chi ha già finito.

## 3. Parole dei componenti

| Cosa c’era | Cosa cambia | Prove |
|---|---|---|
| In R38 le 396 risorse di `FluidLabels` seguono già il contesto dell’app. L’engine fornisce inglese e italiano, Fluidify le altre sei lingue. È il caso di Condividi per Jam e Wrapped, del salvataggio e di `FluidContentStateStrings`. | Mantenuto il collegamento F8.119 e corretto il commento della Jam. La ricerca nella cronologia parte dalle parole locali anche per le azioni secondarie. | La prova negativa in tedesco trovava già corretti QR, salvataggio e nuovo tentativo. `ComponentWordsUiTest` li controlla cambiando la lingua della sola app nella stessa composizione. |
| Altri componenti hanno liste Kotlin separate, oppure ricevevano solo alcune parole dell’app. | `AppComponentLabels` fornisce i passi della guida, gli esiti di copia e le azioni parlate, le attività di Soloist e i motivi di attesa degli aggiornamenti. L’attività riceve le parole anche alla creazione, quando viene costruito il tasto Annulla. Tradotti la riga Account Pampa, la diagnostica locale, l’anteprima e il testo del rapporto ZIP, le finestre e le righe di aggiornamento. | `ComponentWordsUiTest` legge anche etichette TalkBack, plurali, percentuali e messaggi di installazione. `ProblemReportsUiTest` apre il foglio in inglese e tedesco. |
| La voce di riconnessione del badge mancava in sei traduzioni. | Completata la voce. Le 112 chiavi dei componenti, compresi 9 plurali, sono in `strings_engine_components.xml` nelle otto lingue. La nuova riga lossless e la spiegazione D2 sono in `strings_soloist_ui.xml`. | `FluidLabelsTranslationsTest` legge gli XML di inglese, italiano, spagnolo, francese, tedesco, portoghese brasiliano, turco e hindi. Confronta chiavi, tipi, testi vuoti, duplicati, forme plurali e argomenti di formato. |

**FY-80 resta aperta.** Il ripiego è nell’app. Per gli aggiornamenti R38 dà precedenza ai messaggi
dell’installatore. La vista usa la fase tipizzata per l’avanzamento. Per gli errori l’engine dà solo il testo,
quindi la vista riconosce le frasi note di R38 e conserva gli altri dettagli tecnici del sistema. Se l’engine
cambia una di quelle frasi bisognerà rivedere la corrispondenza. Il controller e la pubblicazione restano invariati.

## Corse

Java 21, `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`. Ogni corsa è passata da `gradle-slots` con
`bash gradlew.lf -Pkotlin.daemon.jvmargs=-Xmx4096m --max-workers=2 --no-daemon --no-watch-fs --no-build-cache --continue`.

| Corsa | Esito | Riscontro |
|---|---|---|
| `fy-resti-prima` | 3 fallimenti attesi su 7 prove, 175 s | Per isolare i comportamenti precedenti ho tolto temporaneamente i due controlli di visibilità e la chiamata alla riga lossless, mantenendo i parametri per le prove. Con i testi originali, cinque etichette rimanevano in inglese con l’app in tedesco. Inoltre si vedevano ancora i 9 secondi e mancava il rinvio a Soloist. |
| `fy-resti-mirata` | PASS, 101 s | 13 prove, compresi i tre casi precedenti. |
| `fy-resti-lingue` | Errore di compilazione, 35 s | Aggiungendo la traduzione dei messaggi dell’installatore, la lista chiamava una funzione Compose fuori dalla composizione. Corretto passando le risorse della schermata. |
| `fy-resti-lingue-2` | PASS, 93 s | 14 prove mirate, comprese la lettura delle otto lingue nella stessa composizione e la traduzione degli stati di installazione. |
| `fy-resti-con` | **PASS, 14 min 25 s** | APK debug di telefono e orologio generati. 3.446 prove in 463 classi. Manifest release conforme alle 89 voci di `release-soloist.txt`. |
| `fy-resti-senza` | **PASS, 10 min 30 s** | 3.012 prove in 412 classi. Manifest release conforme alle 85 voci di `release.txt`. Il task Wear risulta `UP-TO-DATE` e riusa i 204 esiti della prima corsa. |

Le due corse finali sono state eseguite una dopo l’altra, senza attesa in coda, tra il 14 e il 15 dicembre UTC.
I tempi sono quelli di `gradle-slots`. Entrambe hanno restituito exit 0. JUnit non ha riportato fallimenti,
errori o prove saltate. **Nessuna caduta per inotify**. In entrambi i log compare una riga isolata
`Exception in thread "DefaultDispatcher-worker-… @coroutine#54852"` senza traccia successiva, già segnalata
in [Integrazione 8](../INTEGRAZIONE-8.md). Il log non ne chiarisce la causa.

### Configurazioni finali in ordine di esecuzione

| Variante | Parametri e task |
|---|---|
| Con Soloist | `-Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a :app:assembleDebug :wear:assembleDebug :app:checkReleaseManifestComponents :wear-protocol:test :soloist:testDebugUnitTest :core:testDebugUnitTest :wear:testDebugUnitTest :app:testDebugUnitTest` |
| Senza Soloist | `:app:checkReleaseManifestComponents :app:testDebugUnitTest :wear:testDebugUnitTest` |

I conteggi vengono dagli XML JUnit dei soli moduli richiesti per ciascuna corsa. Per il manifest ho confrontato
le righe prodotte da Gradle e quelle della base di ciascuna variante, esclusi i commenti.

| Modulo | Con Soloist | Senza Soloist |
|---|---:|---:|
| app | 2.808 | 2.808 |
| wear | 204 | 204 |
| core | 63 | — |
| soloist | 274 | — |
| wear-protocol | 97 | — |
| **Totale** | **3.446** | **3.012** |

Nel debug del telefono con Soloist, `aapt2 dump resources` trova tutte le 118 voci controllate nelle otto
configurazioni di lingua. Sono le 112 chiavi dei componenti, i tre testi Soloist (effetti, lossless e
riconnessione) e tre esempi di F8.119 (QR, salvataggio, nuovo tentativo).

Nessun dispositivo usato. Le prove verificano la logica e l’interfaccia in Robolectric. Restano da provare
su hardware il passaggio audio reale fra i player, il lossless sull’account e la lettura di TalkBack.

## Ritocchi dopo la revisione (orchestratore, 15/12 notte)

Revisione Neon xhigh: «pronto con ritocchi» (`docs/piano-4.0/revisioni/RESTI-PIANO-NEON.md` su `t3/fluidify-4`). Ritocchi fatti a mano dall'orchestratore:

| Gravità | Punto | Correzione | Prova |
|---|---|---|---|
| medio | `withAppWords` lasciava in italiano il controllo fallito (`CheckFailed`) e gli errori di `EngineHttp` nel download | `CheckFailed` con un messaggio diventa `component_update_check_detail` (senza messaggio resta senza). «Richiesta non riuscita…», «Risposta troppo grande.», «File incompleto: …» e «Impossibile finalizzare il file scaricato.» diventano `component_update_download_error`. I dettagli di Android restano | `EngineWordsTest` (5 prove, in tedesco) |
| minore | Italiano «e 2 altra attività» | `many` e `other` al plurale: «e %1$d altre attività» | `EngineWordsTest.italianSaysOtherActivitiesInThePlural` |
| minore | Titolo del foglio del Laboratorio in maiuscolo con `Locale.ROOT` (turco senza İ) | `uppercase` con la lingua del lettore, come `Section()` | — |
| minore | La nota sugli effetti spenti sembrava la didascalia di «Download» | Nota sotto la sua intestazione «Dissolvenza», al posto della sezione | — |

Corsa mirata sul PC (`fy-resti2-mirati`): PASS, 14 prove in 5 classi (`EngineWordsTest` 5, `ComponentWordsUiTest` 2, `FluidLabelsTranslationsTest` 3, `SoloistEffectsUiTest` 1, `SoloistLosslessUiTest` 3).
