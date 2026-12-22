# Correzioni AirPods del 21 dicembre

Ramo `t3/fluidify-airpods-21-12`, da `48bffa51`. Difetti in [A.md](../revisioni/APP-21-12/A.md); A-2, G-2 e G-4 seguono le decisioni di
Alessio in `DECISIONI.md`. Un commit per voce. Nessuna prova con cuffie vere: per ogni voce c'è scritto che cosa guardare.

Il 22/12 una revisione indipendente (REV-AIRPODS) ha chiesto dei ritocchi: sono in fondo, in «Dopo la revisione». Dove cambiano una
voce qui sotto, il testo è già quello nuovo. Un secondo giro (REV-AIRPODS-2) è in «Secondo giro»,
il controllo finale (REV-AIRPODS-3) in «Controllo finale».

Abbreviazioni: «Coordinatore» = `airpods/runtime/automation/AirPodsAutomationCoordinator.kt`, «Nucleo» =
`airpods/runtime/media/MediaRuntimeCore.kt`, «Runtime» = `airpods/runtime/android/AirPodsAndroidRuntime.kt`.

## Che cosa cambia

### A-1 — Pausa falsa «audio spostato»
- **Per chi le usa.** La musica non si ferma più perché un altro dispositivo è soltanto collegato. Se l'audio va davvero altrove
  si ferma una volta, la pagina e la notifica dicono «Audio spostato su un altro dispositivo», e nessun movimento
  dell'orecchio la fa ripartire. Riparte quando premi Play; da lì le orecchie funzionano come prima. Vale anche se l'audio si perde
  fra due brani (R-7).
- **Come decide.** 0x2E è solo un elenco: nessuna azione. 0x11 conta solo se il testo dice che la proprietà è persa (e non è
  seguito da un «no» esplicito). 0x0E conta solo se nomina un dispositivo diverso dal telefono, e per sapere chi è il telefono servono
  due cose: un elenco con un unico dispositivo collegato, poi un 0x0E che lo nomini mentre la nostra musica va (B-4). L'indirizzo vale
  nei due versi, e la fonte deve essere un altro dispositivo dell'elenco. Ogni certezza cade per quella sessione se un elenco non ci
  contiene (R-4), se un altro dispositivo viene nominato mentre suoniamo prima di ogni conferma (C-2), o se dopo la pausa la persona
  preme Play e torna lo stesso indirizzo (B-4).
- **Riservatezza.** Gli indirizzi vivono in memoria per la sessione; stampati per errore danno `<private>`.
- **Diagnostica.** `AUDIO_MOVED_OTHER_DEVICE` compare solo con una prova e si cancella quando l'audio torna.
- **File.** `airpods/AudioRouting.kt` (nuovo), `AacpCodec.kt`, `AirPodsRepository.kt`, Coordinatore, Nucleo, Runtime, `AirPodsComponents.kt`, `AirPodsMainPage.kt`.
- **Prove.** `AudioRoutingRepositoryTest`, `AudioMovedPauseTest`, `AirPodsRevisionPageTest`, `ProtocolDecodingTest`.
- **Con le cuffie vere.** Il formato viene da LibrePods, non da una cattura nostra. Con telefono e Mac o iPad: far rubare l'audio
  e vedere quale messaggio arriva. Se il telefono non riceve mai un elenco con lui solo, 0x0E non fermerà mai la musica: è voluto.

### A-3 — Volume che restava basso
- **Per chi le usa.** Dopo una chiamata, il navigatore, il blocco del telefono, un cambio di player o di impostazioni, il volume
  abbassato da noi torna al livello di partenza. Solo se è ancora esattamente quello scritto da noi, se la musica va alle cuffie.
  Torna anche ad app nascosta e sfondo spento, una volta sola (R-1, B-2). Se qualcosa suona risale a passi, mai di colpo (B-1).
  Se stai ancora parlando con lo stesso player, torna a fine conversazione.
- **Fine della sessione.** «Arresta», cuffie staccate o canale caduto: il livello torna alla sessione dopo, entro 15 minuti (R-2, B-1).
- **File.** Coordinatore, Nucleo, `AndroidMediaEnvironment.kt`. **Prove.** `AutomationContinuitySafetyTest`, `CorrectiveMediaRuntimeTest`, `LocalResumeAuthorityRuntimeTest`.
- **Prove cambiate.** Oltre alle due indicate, altre due fissavano che il livello non tornasse (spegnendo le automazioni; dopo un permesso,
  un player o un'attenuazione che cambia e torna).
- **Con le cuffie vere.** Parlare, ricevere una chiamata, chiudere: il volume deve risalire. Lo stesso con un avviso del navigatore.

### A-4 — Conversazione che non finiva mai
- **Per chi le usa.** Togliere le cuffie chiude la conversazione, senza mai suonare a orecchie vuote: rimettendole la musica
  riprende e il volume torna. Se il messaggio di fine si perde, dopo 10 minuti senza notizie torna il volume. Da sola la musica non riparte, ma la pausa
  resta nostra per un'ora: la fine vera, o le cuffie tolte e rimesse, la fanno ripartire (R-10, B-7).
- **File.** Coordinatore, `AutomationModel.kt`, Nucleo. **Prove.** `AutomationContinuitySafetyTest`.
- **Prove cambiate.** Alcune tenevano viva una conversazione a cuffie tolte: ora ne tolgono una sola, o si aspettano la fine.
- **Con le cuffie vere.** Vedere se durante una conversazione lunga arrivano messaggi intermedi: ogni messaggio allunga i 10 minuti.

### A-5 — Canale dei comandi fallito
- **Per chi le usa.** Se il canale cade mentre la musica va, l'app riprova da sola dopo 2 e 10 secondi, due volte sole per
  collegamento. Poi aspetta come prima, ma dove compare l'errore c'è «Riprova».
- **In tasca.** Durante le due attese il servizio resta vivo e la notifica dice l'errore, quindi Android non deve autorizzarne uno nuovo (R-5). Aprire l'app riprova subito con lo stesso servizio; staccare le cuffie o toccare «Arresta» lo chiude.
- **Limite.** I due tentativi valgono per tutto il collegamento: se il canale cade di nuovo ore dopo, non ne partono altri.
- **File.** Runtime, `AirPodsStartGate.kt`, `AirPodsHost.kt`, `AirPodsMainPage.kt`, `AirPodsSetupPages.kt`. Testo già esistente.
- **Prove.** `AirPodsControlRetryTest`, `AirPodsRevisionPageTest`.
- **Con le cuffie vere.** Allontanarsi finché il canale cade con l'audio ancora vivo, poi tornare. Provare anche a schermo spento.

### A-6 — Sguardi letti come «sì»
- **Per chi le usa.** Tre sguardi in basso lontani fra loro non fanno più niente. Contano solo gli ultimi due secondi e il verso deve alternarsi, attorno a dove la testa sta ferma (R-11).
  Camminare non vale più «sì» (B-8).
- **File.** `PinnedHeadGestureDetector.kt`. **Prove.** `PinnedHeadGestureTimingTest`: sì e no da 400 a 1.100 ms, sguardi isolati e ravvicinati, mezzo cenno.
- **Con le cuffie vere.** La scala del sensore non è verificata, né se a riposo dà zero: provare sì e no lenti e veloci, a testa dritta e inclinata.

### A-7 — Suono di conferma
- **Per chi le usa.** Il suono arriva solo se la chiamata o il player hanno accettato l'azione.
- **File.** Runtime. **Prove.** `AirPodsHeadSensorNeedTest`.

### A-8 — Sensore della testa sempre acceso
- **Per chi le usa.** Meno batteria coi gesti accesi: il sensore trasmette per una chiamata in arrivo, oppure con cuffie indossate,
  musica attiva e un'azione assegnata. Si spegne due secondi dopo la musica.
- **Play/Pausa.** Con questa azione il sensore resta acceso due minuti dopo una pausa, così il cenno fa anche ripartire; la pagina lo dice (R-8).
  Mentre si parla, con l'audio altrove o se suona un'altra app, non fa ripartire (B-3).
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
  «Altre app», «Disconnetti» e i cenni non si accendono mai da soli, nemmeno se erano rimasti salvati con le automazioni spente.
- **Quando è accesa.** La riga è accesa solo se togliere le cuffie mette davvero in pausa, anche col telefono in tasca. Le cuffie hanno
  il loro rilevamento acceso di fabbrica: da solo non basta più a farla apparire accesa (R-9). Un tocco fa tutto, senza avvisi.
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
- **Custodia.** Pillola e pannello usano la stessa lettura (R-12).
- **Per l'orologio.** Il segno «vecchia» è `AirPodsState.staleBattery(componente, adesso)` in `airpods/AirPodsRepository.kt`: dà l'ultima
  percentuale quando non è più attuale, altrimenti niente. `liveBattery` resta quella attuale. L'orologio qui non è toccato.

### G3b-20 — Figure che cambiavano misura
- **Per chi le usa.** Con testo grande le figure non si allargano più da sole quando le due batterie si avvicinano o si allontanano:
  contava la carica, ora conta solo il testo. Fra auricolari e custodia restano 16 punti; prima si toccavano. Le figure sono un po' più piccole.
- **File.** `AirPodsBattery.kt`. **Prove.** `AirPodsRevisionPageTest` a testo 100, 150 e 200%; in `S25AirPodsTest` gli anelli sono 16 pixel più in alto.

## Dopo la revisione del 22 dicembre

Le sigle sono quelle di `REV-AIRPODS.md`.

| Voce | Che cosa cambia per chi usa le cuffie | Dove | Con le cuffie vere |
|---|---|---|---|
| R-1 | Bloccando il telefono mentre si parla, senza background, il volume torna subito | Coordinatore, Nucleo | Parlare, bloccare, sentire il volume risalire |
| R-2 | Il volume abbassato si recupera anche se la sessione muore. Solo se è ancora quello scritto da noi, mai in chiamata | `LoweredVolumeMemory.kt` | Allontanarsi mentre si parla, poi tornare |
| R-3 | Collegare una cassa o un dock non vale più come volume toccato | `PlaybackAirPodsMediaBridge.kt` | Collegarne uno mentre si parla |
| R-4 | Nel dubbio su chi suona, niente pausa. «Perso» e «tornato» nello stesso pacchetto si valutano in ordine | `AudioRouting.kt`, `AirPodsRepository.kt` | Dieci minuti di musica: non deve mai fermarsi da sola |
| R-5 | I due ritentativi funzionano anche in tasca | Runtime, `AirPodsComponents.kt` | Schermo spento, allontanarsi e tornare |
| R-6 | Rimettendo le cuffie, Fluidify non riparte sopra un'altra app. Non serve l'accesso alle notifiche | `AndroidMediaEnvironment.kt`, Nucleo | Togliere, avviare un video altrove, rimettere |
| R-7 | L'audio perso durante un caricamento ferma la musica appena il brano parte | Coordinatore, Nucleo, Runtime | Farlo rubare al cambio di brano |
| R-8 | «Play/Pausa» coi cenni funziona nei due versi per due minuti | Runtime, `AirPodsGesturePages.kt` | Sì, aspettare un minuto, sì |
| R-9 | «Rilevamento auricolare» è acceso solo se la pausa funziona | `AirPodsMainToggle.kt` | Aprire la pagina con cuffie mai configurate |
| R-10 | Dopo 10 minuti di conversazione la fine vera fa ancora ripartire | Coordinatore | Parlare 12 minuti |
| R-11 | I cenni valgono anche a testa inclinata | `PinnedHeadGestureDetector.kt` | Cenni guardando in basso il telefono |
| R-12 | Pillola e pannello dicono lo stesso della custodia | `AirPodsUiModel.kt` | Chiudere la custodia con le cuffie addosso |
| A-11 | Un modello sconosciuto lo si dice una volta, quando succede | Runtime, `AirPodsHostComposition.kt` | Collegare un modello fuori elenco |

- **Quanto dura il ricordo (R-2).** Quindici minuti, vedi B-1.
- **Il valore a riposo del sensore (R-11).** Non lo sappiamo: LibrePods non lo dice. Ho rifatto la copia del revisore: a testa inclinata il cenno si
  perdeva davvero. Ora si impara dove la testa sta ferma; se il sensore a riposo dà già zero non cambia niente. Una camminata regolare può ancora valere un «sì».
- **Da provare (R-6).** Che Android smetta subito di contare la nostra musica dopo la nostra pausa: altrimenti la ripresa rinuncerebbe a torto.
- **Sensore.** Le decisioni si prendono una alla volta: una vecchia non può più lasciarlo acceso.
- **Prove rimesse.** I due auricolari tolti insieme mentre si parla, col ponte vero, e una conversazione oltre i 10 minuti.

## Secondo giro

Le sigle sono quelle di `REV-AIRPODS-2.md`. Le sue sette prove passano parola per parola.

| Voce | Che cosa cambia per chi usa le cuffie | Dove | Con le cuffie vere |
|---|---|---|---|
| B-1 | Il volume non salta più in alto ore dopo. Il ricordo vale 15 minuti e la risalita è a passi | `LoweredVolumeMemory.kt`, Coordinatore, Nucleo | Parlare, allontanarsi, tornare entro e dopo 15 minuti |
| B-2 | Finita la chiamata o il navigatore, il volume torna anche se l'app è coperta | Coordinatore, Nucleo | Sfondo spento: parlare, rispondere, chiudere |
| B-3 | Annuire non fa partire la musica mentre si parla, con l'audio altrove o sopra un'altra app | Nucleo | Il Mac prende l'audio, poi annuire |
| B-4 | La nostra musica non viene più scambiata per quella del Mac | `AudioRouting.kt`, `AirPodsRepository.kt` | Mac collegato per primo, poi dieci minuti di musica |
| B-5 | La ripresa non si ferma più per la nostra stessa uscita rimasta accesa. `SoloistOutput` è dell'altro agente | `AndroidMediaEnvironment.kt`, `PlaybackAirPodsMediaBridge.kt` | Soloist: togliere e rimettere dieci volte |
| B-6 | Dopo una lunga attesa il brano che arriva si ferma, se nel frattempo hai tolto le cuffie, stai parlando o l'audio è altrove | Coordinatore | Senza rete, togliere le cuffie, ridare la rete |
| B-7 | Una pausa nostra riparte da sola al massimo entro un'ora, qualunque cosa l'abbia fatta | Coordinatore | Togliere le cuffie e rimetterle dopo un'ora: resta ferma |
| B-8 | Camminare non fa più partire una fila di «sì» | `PinnedHeadGestureDetector.kt`, Runtime | 15 minuti di cammino, poi 10 sì e 10 no |
| B-9 | Accendere il rilevamento su cuffie nuove non dà più un avviso falso | `AirPodsMainToggle.kt`, `AirPodsHost.kt` | Prima volta da zero |
| B-10 | Il brano scelto a mano dopo la perdita suona | Coordinatore, `PlaybackAirPodsMediaBridge.kt` | Farsi rubare l'audio al cambio di brano, scegliere un'altra canzone |
| B-11 | «Riprova» rifiutato toglie la notifica di errore | Runtime | Staccare le cuffie e toccare «Riprova» |

- **Come vale il ricordo del volume (B-1).** I 15 minuti partono da quando la conversazione lo lascia, e si controllano prima di ogni scrittura. Sparisce
  appena il volume delle cuffie si muove, anche a sessione chiusa. Per saperlo bisogna aver guardato sempre: per questo ora sta in memoria e non su
  disco. **Se Android uccide il processo a volume abbassato, il volume resta basso**: nel dubbio non si alza niente.
- **Per l'unione (B-6).** Vale per qualunque attesa in cui il lettore non sta né suonando né in pausa, anche se cambia lettore. I comandi della persona si
  riconoscono da `sessionPlayer`: se l'attesa della rete riparte chiamando il lettore direttamente, come ora, non passa per un comando.
- **Provato a caso.** 60.000 sequenze sul volume (parole, chiamate, navigatore, blocchi, altre uscite, arresti, tasti, ore di attesa): mai sopra il
  livello scelto, mai dopo una mano sul volume, mai oltre i 15 minuti, mai più di tre gradini in un colpo con la musica accesa.

Un minuto di cammino, media dei «sì» su 40 prove per riga con passi da 450 a 800 ms, regolari e no. Conti sulla classe vera; la scala del sensore resta
da provare. A testa dritta e inclinata viene lo stesso numero.

| Oscillazione del passo | Prima | Solo l'attesa di 3 secondi | Attesa e testa ferma prima |
|---|---|---|---|
| fino a 400 | 0 | 0 | 0 |
| 500 | 4 | 3 | 0,2 |
| 600 | 27 | 12 | 0,7 |
| 700 | 48 | 16 | 1 |
| 1.200 | 58 | 17 | 1,2 |

I cenni voluti da fermi restano: 100% da 1.000 in su, prima e dopo; a 800 dal 95 al 91%. Camminando con oscillazione 500, un «sì» da 1.500 passa dal 100 al
96%, da 1.000 dal 93 al 78% (C-3 compreso). Per questo ho tenuto tutti e due i rimedi. Il «sì» rimasto è quello di quando ci si mette a camminare.

## Controllo finale

Le sigle sono quelle di `REV-AIRPODS-3.md`. Un commit per punto.

| Voce | Che cosa cambia per chi usa le cuffie | Dove | Con le cuffie vere |
|---|---|---|---|
| C-1 | Dopo un'attesa la pausa vale anche se l'uscita audio parte in ritardo. Si riprova per 5 secondi, finché la musica è sulle cuffie e la pausa è accettata | Coordinatore | Soloist: senza rete, togliere le cuffie, ridare la rete |
| C-2 | La pausa falsa non torna a ogni giro col Mac | `AudioRouting.kt` | Mac collegato per primo, poi passarsi l'audio più volte |
| C-3 | Fermarsi dopo aver camminato non vale «sì» | `PinnedHeadGestureDetector.kt` | Camminare e fermarsi dieci volte |
| C-4 | Ricominciare a parlare mentre il volume risale lo abbassa di nuovo | Nucleo | Parlare, chiudere una chiamata, riparlare subito |
| C-5 | Dopo un Play a mano, un auricolare tolto e rimesso fa ripartire anche se la fine della conversazione si era persa | Coordinatore | Attiva «Pausa»; parlare, premere Play, togliere e rimettere un auricolare |

- **Prezzo di C-2.** Se il Mac ruba l'audio prima che le cuffie abbiano mai nominato il telefono, per quella sessione 0x0E non ferma più niente. 0x11 sì.
- **Unione.** Il ramo contiene `fluidify-4`, orologio compreso. «Riprova» usa il testo comune `retry`, perché il ramo dei testi toglie il doppione.

### Limiti che restano
- **Un auricolare tolto durante l'attesa (C-6).** Il brano che arriva si ferma anche dopo 50 minuti, con l'altro ancora nell'orecchio: come a musica accesa.
- **Audio altrove durante l'attesa (C-6).** Resta valido anche se il Mac ha smesso, perché nessun messaggio lo dice. Il brano si ferma una volta, poi basta Play.
- **Play della persona non riconosciuto.** Dal PC, con «Suona qui» dall'elenco dei dispositivi, o scegliendo un brano dalla coda durante un video. Se un
  motivo di pausa era arrivato durante quel caricamento, il brano si ferma una volta.
- **Ripresa persa per poco.** Un video muto che scorre o un vocale che finisce, mentre rimetti le cuffie, annullano quella ripresa.
- **Dentro e fuori mentre parli.** Con lo sfondo spento, anche una finestra di permesso o il riquadro video nascondono l'app: il volume risale e resta
  alto finché le cuffie non segnalano di nuovo la voce.
- **Sfondo spento e pausa attiva.** La riga è spenta, ma ad app aperta la pausa funziona. Per toglierla servono due tocchi, e lo sfondo resta acceso.
- **Chiamata lunga.** Oltre i 15 minuti il volume non torna da solo.
- **Cenni a testa inclinata camminando.** Se la testa si inclina mentre si cammina, un «sì» piccolo non è riconosciuto. Era già così.
- **Altre app che caricano.** Non dicono i comandi della persona: per loro l'attesa resta di 15 secondi.
- **Il motivo rimasto appeso** segnalato dalla revisione non c'è più: appena la musica parte si rilegge dopo un attimo.

## Lasciate
- **A-13 (altra app in stato ambiguo).** `unknownOrDuplicatePausedTargetIsAmbiguousAndCannotRecoverOwnership` lo fissa come voluto: un'app in
  stato sconosciuto può stare per suonare, e far ripartire la nostra musica sopra la sua sarebbe peggio. R-6 segue lo stesso principio.
- **A-11, dirlo per sempre.** L'elenco delle coppie escluse contiene anche quelle dimenticate a mano: servirebbe un dato nuovo su disco.
- **Riverbero acceso mentre si parla** e **volume che torna di colpo** fuori dalla rampa: lasciati, come deciso.

## Corse

| Corsa | Che cosa | Esito |
|---|---|---|
| `fy-ap2112-t_finale` | **Dopo il controllo finale**, con `fluidify-4` unito: le stesse prove di `:app` (`3bb0fa0e`) | **2.298 prove, 0 cadute, 0 saltate** |
| Copia senza Gradle | Prove di C-1…C-5 coi rimedi spenti | 5 cadute su 318, una per voce |
| `fy-ap2112-s_finale` | **Dopo il secondo giro**: le stesse prove di `:app` sul codice finale (`2c2a24d2`) | **2.289 prove, 0 cadute, 0 saltate** |
| `fy-ap2112-s_rosse` | Prove su Android coi rimedi del secondo giro spenti (B-5, B-8, B-9, B-10, B-11) | 5 cadute su 57, una per voce |
| Copia senza Gradle | Prove di volume, conversazione, indirizzi e cenni coi rimedi del secondo giro spenti | 20 cadute su 313, ognuna per il difetto che descrive |
| `fy-ap2112-r_finale2` | **Dopo la revisione**: le stesse prove di `:app` sul codice finale (`dd8ea2e7`) | **2.262 prove, 0 cadute, 0 saltate** |
| `fy-ap2112-r_rosse`, `-r_rossa10` | Prove dei ritocchi col rimedio spento | 23 cadute su 126, più quella della scadenza col telefono addormentato (R-10), corretta perché prima non poteva cadere |
| `fy-ap2112-r_finale` | Primo giro completo, fermato da me | Tre prove davano per scontato che il servizio si chiudesse a ogni caduta del canale: con R-5 non è più così, e le ho adeguate. Le altre cadute erano a catena |
| `fy-ap2112-r_servizio2`, `-r_servizio3` | Apertura dell'app, «Arresta» dalla notifica e cuffie staccate durante l'attesa | La prima ha trovato un difetto di R-5: staccate le cuffie, la notifica restava fino a 10 secondi. Corretto, poi 119 prove, 0 cadute |
| `fy-ap2112-finale` | Prima della revisione, codice `18279edc` | **2.231 prove, 0 cadute, 0 saltate** |
| `fy-ap2112-rosse` | Prove nuove o aggiornate sul codice di `48bffa51` | 36 cadute su 92, ognuna per il difetto che descrive |
| `fy-ap2112-g3brossa`, `-g3brossa2` | G3b-20 senza rimedio, poi con la sola distanza | Cade per le figure attaccate, poi per la misura che cambia |

`:wear` e `:wear-protocol` non sono toccati, quindi non corsi. L'engine è fermo a `034738700`.
