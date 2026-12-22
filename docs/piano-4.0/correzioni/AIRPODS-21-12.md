# Correzioni AirPods del 21 dicembre

Ramo `t3/fluidify-airpods-21-12`, da `48bffa51`. Difetti in [A.md](../revisioni/APP-21-12/A.md); A-2, G-2 e G-4 seguono le decisioni di
Alessio in `DECISIONI.md`. Un commit per voce. Nessuna prova con cuffie vere: per ogni voce c'è scritto che cosa guardare.

Abbreviazioni: «Coordinatore» = `airpods/runtime/automation/AirPodsAutomationCoordinator.kt`, «Nucleo» =
`airpods/runtime/media/MediaRuntimeCore.kt`, «Runtime» = `airpods/runtime/android/AirPodsAndroidRuntime.kt`.

## Che cosa cambia

### A-1 — Pausa falsa «audio spostato»
- **Per chi le usa.** La musica non si ferma più perché un altro dispositivo è soltanto collegato. Se l'audio va davvero altrove
  si ferma una volta, la pagina e la notifica dicono «Audio spostato su un altro dispositivo», e nessun movimento
  dell'orecchio la fa ripartire. Riparte quando premi Play; da lì le orecchie funzionano come prima.
- **Come decide.** 0x2E è solo un elenco: nessuna azione. 0x11 conta solo se il testo dice che la proprietà è persa (e non è
  seguito da un «no» esplicito). 0x0E conta solo se nomina un dispositivo diverso dal telefono, e il telefono è conosciuto solo
  grazie a un elenco con un unico dispositivo collegato. Se due elenchi si contraddicono, per quella sessione non si decide più.
- **Riservatezza.** Gli indirizzi vivono in memoria per la sessione; stampati per errore danno `<private>`.
- **Diagnostica.** `AUDIO_MOVED_OTHER_DEVICE` compare solo con una prova e si cancella quando l'audio torna.
- **File.** `airpods/AudioRouting.kt` (nuovo), `AacpCodec.kt`, `AirPodsRepository.kt`, Coordinatore, Nucleo, Runtime, `AirPodsComponents.kt`, `AirPodsMainPage.kt`.
- **Prove.** `AudioRoutingRepositoryTest`, `AudioMovedPauseTest`, `AirPodsRevisionPageTest`, `ProtocolDecodingTest`.
- **Con le cuffie vere.** Il formato viene da LibrePods, non da una cattura nostra. Con telefono e Mac o iPad: far rubare l'audio
  e vedere quale messaggio arriva. Se il telefono non riceve mai un elenco con lui solo, 0x0E non fermerà mai la musica: è voluto.

### A-3 — Volume che restava basso
- **Per chi le usa.** Dopo una chiamata, il navigatore, il blocco del telefono, un cambio di player o di impostazioni, il volume
  abbassato da noi torna al livello di partenza. Solo se è ancora esattamente quello scritto da noi, se la musica va alle cuffie
  e, col telefono in tasca, se il funzionamento in background è acceso. Se stai ancora parlando con lo stesso player, torna a fine conversazione.
- **Limite.** «Arresta» e la disconnessione non toccano il volume, come prima.
- **File.** Coordinatore, Nucleo, `AndroidMediaEnvironment.kt`. **Prove.** `AutomationContinuitySafetyTest`, `CorrectiveMediaRuntimeTest`, `LocalResumeAuthorityRuntimeTest`.
- **Prove cambiate.** Oltre alle due indicate, altre due fissavano che il livello non tornasse (spegnendo le automazioni; dopo un permesso,
  un player o un'attenuazione che cambia e torna).
- **Con le cuffie vere.** Parlare, ricevere una chiamata, chiudere: il volume deve risalire. Lo stesso con un avviso del navigatore.

### A-4 — Conversazione che non finiva mai
- **Per chi le usa.** Togliere le cuffie chiude la conversazione, senza mai suonare a orecchie vuote: rimettendole la musica
  riprende e il volume torna. Se il messaggio di fine si perde, dopo 10 minuti senza notizie torna il volume; la musica riparte solo a mano.
- **File.** Coordinatore, `AutomationModel.kt`, Nucleo. **Prove.** `AutomationContinuitySafetyTest`.
- **Prove cambiate.** Alcune tenevano viva una conversazione a cuffie tolte: ora ne tolgono una sola, o si aspettano la fine.
- **Con le cuffie vere.** Vedere se durante una conversazione lunga arrivano messaggi intermedi: ogni messaggio allunga i 10 minuti.

### A-5 — Canale dei comandi fallito
- **Per chi le usa.** Se il canale cade mentre la musica va, l'app riprova da sola dopo 2 e 10 secondi, due volte sole per
  collegamento. Poi aspetta come prima, ma dove compare l'errore c'è «Riprova».
- **Limite.** Con l'app chiusa Android può rifiutare la ripartenza del servizio: resta il tasto. I due tentativi valgono per tutto il
  collegamento: se il canale cade di nuovo ore dopo, non ne partono altri.
- **File.** Runtime, `AirPodsStartGate.kt`, `AirPodsHost.kt`, `AirPodsMainPage.kt`, `AirPodsSetupPages.kt`. Testo già esistente.
- **Prove.** `AirPodsControlRetryTest`, `AirPodsRevisionPageTest`.
- **Con le cuffie vere.** Allontanarsi finché il canale cade con l'audio ancora vivo, poi tornare. Provare anche a schermo spento.

### A-6 — Sguardi letti come «sì»
- **Per chi le usa.** Tre sguardi in basso lontani fra loro non fanno più niente. Contano solo gli ultimi due secondi e il verso deve alternarsi.
- **File.** `PinnedHeadGestureDetector.kt`. **Prove.** `PinnedHeadGestureTimingTest`: sì e no da 400 a 1.100 ms, sguardi isolati e ravvicinati, mezzo cenno.
- **Con le cuffie vere.** La scala del sensore non è verificata: provare sì e no lenti e veloci.

### A-7 — Suono di conferma
- **Per chi le usa.** Il suono arriva solo se la chiamata o il player hanno accettato l'azione.
- **File.** Runtime. **Prove.** `AirPodsHeadSensorNeedTest`.

### A-8 — Sensore della testa sempre acceso
- **Per chi le usa.** Meno batteria coi gesti accesi: il sensore trasmette per una chiamata in arrivo, oppure con cuffie indossate,
  musica attiva e un'azione assegnata. Si spegne due secondi dopo la musica.
- **Da sapere.** A musica ferma un cenno non può più farla ripartire: segue da «musica attiva», come chiesto.
- **Sulla revisione.** L'avviso dello squillo richiamava già l'accensione anche a schermo spento: quella parte del difetto non c'era.
  Una prova ora la fissa.
- **File.** Runtime, `AirPodsMediaPort.kt`. **Prove.** `AirPodsHeadSensorNeedTest`.
- **Con le cuffie vere.** Schermo spento e background spento: far squillare il telefono e rispondere con un cenno. Misurare il consumo.

### A-10 — Esiti automatici in pagina
- **Per chi le usa.** Rimettendo un auricolare non compare più «Richiesta audio non disponibile». Se l'audio è già collegato non si chiede niente.
- **File.** Runtime. **Prove.** `AirPodsAutomaticAudioRequestTest`.

### M-8 — Osservatori delle impostazioni
- **Per chi le usa.** Cambiare luminosità o suoneria non fa più rileggere l'audio. Senza indirizzo si comportano come prima.
- **File.** `AndroidMediaEnvironment.kt`, `playback/PlaybackAirPodsMediaBridge.kt`. **Prove.** `VolumeSettingsObserverTest`, `PlaybackAirPodsMediaBridgeTest`.
- **Con le cuffie vere.** Sull'S25 controllare che il volume coi tasti sia ancora visto subito: alcuni produttori usano nomi propri.

### A-2 — «Rilevamento auricolare» fa quello che dice
- **Per chi le usa.** Accendendolo si accendono anche automazioni e background. Spegnendolo si spengono solo pausa e ripresa.
  «Altre app» e «Disconnetti» non si accendono mai da soli. Chi l'aveva già acceso resta com'è, e la riga dice che cosa fa davvero.
- **Permessi.** Nessuno in più: quello Bluetooth c'è già quando l'interruttore è attivo, e pausa e ripresa in background non ne chiedono altri.
- **File.** `AirPodsMainToggle.kt`, `AirPodsMainPage.kt`, `airpods_ritocchi_strings.xml` in otto lingue. **Prove.** `AirPodsC4CoordinationTest`, `AirPodsRevisionPageTest`.
- **Con le cuffie vere.** Da zero: accendere, mettere il telefono in tasca, togliere e rimettere un auricolare.

### G-2 — Volume a mano durante una conversazione
- **Per chi le usa.** Se cambi il volume mentre parli, resta il tuo fino alla fine e anche dopo. Alla conversazione seguente tutto torna normale.
- **File.** Coordinatore, Nucleo. **Prove.** `AutomationContinuitySafetyTest`, `AirPodsAutomationCoordinatorTest`.
- **Con le cuffie vere.** Provare coi tasti del telefono, con lo stelo e dal PC.

### G-4 — Batteria senza notizie da cinque minuti
- **Per chi le usa.** Resta l'ultima percentuale, sbiadita, con «Non aggiornata» (testo già esistente), letta anche da TalkBack. Mai il segno di ricarica.
- **Da sapere.** Nella pillola non c'è posto per la scritta: il valore è sbiadito, TalkBack lo dice, e la scritta è nel pannello che si apre.
- **File.** `AirPodsRepository.kt`, `AirPodsUiModel.kt`, `AirPodsBattery.kt`, `AirPodsDeviceHeader.kt`, `AirPodsHeaderPresentation.kt`. **Prove.** `AirPodsRevisionPageTest`.
- L'orologio non cambia: ha regole sue.

### G3b-20 — Figure che cambiavano misura
- **Per chi le usa.** Con testo grande le figure non si allargano più da sole quando le due batterie si avvicinano o si allontanano:
  contava la carica, ora conta solo il testo. Fra auricolari e custodia restano 16 punti; prima si toccavano. Le figure sono un po' più piccole.
- **File.** `AirPodsBattery.kt`. **Prove.** `AirPodsRevisionPageTest` a testo 100, 150 e 200%; in `S25AirPodsTest` gli anelli sono 16 pixel più in alto.

## Lasciate
- **A-11 (modello non riconosciuto).** L'elenco delle coppie escluse contiene anche quelle dimenticate a mano. Per dire «modello non
  ancora supportato» senza sbagliare servono un dato nuovo salvato su disco e un passo in pagina: non è un ritocco.
- **A-13 (altra app in stato ambiguo).** `unknownOrDuplicatePausedTargetIsAmbiguousAndCannotRecoverOwnership` lo fissa come voluto: un'app in
  stato sconosciuto può stare per suonare, e far ripartire la nostra musica sopra la sua sarebbe peggio.

## Corse

| Corsa | Che cosa | Esito |
|---|---|---|
| `fy-ap2112-finale` | Prove di `:app` su AirPods, riproduzione e pagine AirPods, codice finale (`18279edc`) | **2.231 prove, 0 cadute, 0 saltate** |
| `fy-ap2112-rosse` | Prove nuove o aggiornate sul codice di `48bffa51` | 36 cadute su 92, ognuna per il difetto che descrive |
| `fy-ap2112-g3brossa`, `-g3brossa2` | G3b-20 senza rimedio, poi con la sola distanza | Cade per le figure attaccate, poi per la misura che cambia |

`:wear` e `:wear-protocol` non sono toccati, quindi non corsi. L'engine è fermo a `034738700`.
