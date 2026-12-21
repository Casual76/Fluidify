# Revisione area A — AirPods

Copia del rapporto: [A.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/A.md)

Codice: `origin/t3/fluidify-4`, `f0cbd91d`. Sola lettura: nessuna build, nessun test dell'app, nessun telefono.
Percorsi abbreviati: `airpods/`, `playback/`, `ui/`, `wear/` stanno in `app/src/main/java/dev/lelonio/square/`.
«Runtime» = `airpods/runtime/android/AirPodsAndroidRuntime.kt`; «Coordinatore» = `airpods/runtime/automation/AirPodsAutomationCoordinator.kt`.

## Le cose più importanti

1. **Pausa falsa (A-1, alta).** Alcuni messaggi delle cuffie sui dispositivi collegati vengono letti tutti come «le hai tolte». La musica può fermarsi con le cuffie addosso. Il 18/12, sull'S25 di Alessio, la diagnostica riportava proprio quel segnale con l'audio ancora sul telefono.
2. **«Rilevamento auricolare» non mantiene ciò che scrive (A-2, alta).** Promette pausa e ripresa. Se le automazioni sono spente, come di base, non fa niente e non lo dice.
3. **Il volume può restare basso dopo una conversazione (A-3, media)**, per esempio se blocchi il telefono mentre parli.
4. **Un errore del canale comandi non viene ritentato (A-5, media).** Non c'è un tasto Riprova.
5. **Gesti della testa (A-6, A-8 medie; A-7 bassa).** Tre sguardi in basso a minuti di distanza possono valere un «sì». Sono anche la voce più pesante per la batteria. Di base sono spenti.
6. **Batteria: la base è buona.** Con cuffie assenti non girano ricerche Bluetooth, servizi o timer. A pagina chiusa, senza gesti della testa, quasi tutto si muove solo quando arriva un evento.
7. **Comparsa:** quasi tutta l'attesa sta prima di Fluidify, nel collegamento di Android. Da noi si può togliere un'attesa a freddo e mostrare subito l'ultima batteria nota.

---

## 1. Mappa degli stati

| Stato | Che cosa fa l'app e chi decide | Quanto ci mette | Che cosa vede l'utente |
|---|---|---|---|
| Lontane o spente | Niente. Aspetta l'avviso di Android (ricevitore nel manifest, acceso solo se esiste una coppia compatibile) | — | Nessuna pillola |
| Custodia aperta, non ancora collegate | Niente: l'app non cerca segnali Bluetooth. Decide Android se collegarle | Dipende da Android | Niente |
| Collegate al telefono | Avviso audio → `discover()` → `StartGate` → servizio → canale comandi | Al più 5 s per il profilo a freddo, al più 10 s per il canale | Notifica e pillola. Coppia già nota: subito, con «--». Coppia nuova: dopo modello e prima lettura |
| Prima verifica di una coppia nuova | Serve modello riconosciuto più una lettura | Scade a 30 s | «Verifica in corso», poi pagina completa |
| Modello non riconosciuto | Coppia esclusa, sessione chiusa (Runtime:1983-1994) | Subito | Nessuna spiegazione (A-11) |
| Collegate a un altro dispositivo, non al telefono | Nessuna sessione | — | «Non collegate» |
| Un altro dispositivo prende l'audio | Trattato come cuffie tolte (A-1) | Subito | Pausa, senza spiegazione |
| Ritorno dall'altro dispositivo | Nessun codice dedicato. Riprende solo se arriva un messaggio «orecchio» | Non definito | Stato incerto (A-1) |
| Tolto un auricolare | Pausa, se le automazioni sono attive (Coordinatore:361) | Un giro del filo principale | Musica in pausa |
| Rimesso | Ripresa solo se la pausa era nostra e niente l'ha annullata | Come sopra | Musica che riparte |
| Un solo auricolare dall'inizio | Vale come indossato. Se lo togli, pausa | Subito | Batteria dell'altro «--» se non arriva |
| Scambio sinistro/destro | Nessuna azione | — | Niente |
| Orecchio «sconosciuto» | Ignorato | — | Niente |
| Entrambe nella custodia | Pausa. Quando Android stacca l'audio la sessione si chiude | Alla disconnessione | Pillola via |
| Riprese dalla custodia | Sessione nuova. **La musica non riparte da sola** | Come un collegamento | Voluto: la sessione nuova non eredita la pausa vecchia |
| Batteria finita o fuori portata | Canale chiuso, sessione finita | Alla disconnessione | Ultima lettura della custodia, segnata non aggiornata |
| Nessun dato batteria da 5 min | Il valore scade (`AirPodsRepository.kt:109-112`) | 5 min | Auricolari «--» |
| Canale comandi rotto, audio vivo | Attesa di un nuovo collegamento o di una riapertura | Senza scadenza | «Audio collegato · errore canale controlli» (A-5) |
| Bluetooth spento | Sessione chiusa, coppia conservata | Subito | Bluetooth spento |
| Bluetooth riacceso | Riparte dall'avviso di collegamento | Come un collegamento | Torna da sola |
| Permesso tolto | Tutto fermo, comandi bloccati | Alla prima verifica | Pulsante per ridare il permesso |
| Telefono riavviato o app aggiornata | Ricontrolla la coppia e aggancia solo se è collegata | Come un collegamento | Come sopra |
| App uccisa da Android | Servizio `START_STICKY` e avvisi di sistema. Una pausa «nostra» va persa | Decide Android | La musica può restare in pausa |
| «Arresta» dell'utente | Resta fermo anche dopo un riavvio | Subito | «Arrestato» e tasto Riattiva |
| Due coppie | La nuova si aggancia quando l'altra è scollegata. Due nuove insieme: scelta in Diagnostica | — | Voluto |
| Comando inviato | In attesa → inviato → confermato o non confermato. Rilettura del modo a 2,5 s | Scadenza 5 s | «In attesa di conferma», poi il valore osservato |

### Da dove viene la musica

| Fonte | Pausa e ripresa | Volume in conversazione | Limiti |
|---|---|---|---|
| Player integrato | Sì | Sì | Non con riverbero o dissolvenza attivi (A-9) |
| Soloist, file locali, video | Sì, tutti con l'uscita Exo | Sì | Cambiare player a metà fa perdere pausa e volume (A-3) |
| Riproduzione su altro dispositivo (Connect) | No | No | Corretto |
| Altre app | Solo con accesso notifiche e interruttore dedicato | Sì, alla meglio | A-13 |
| Chiamata | Bloccate | Bloccato e non ripristinato (A-3) | I gesti rispondono solo se il tracciamento è già attivo (A-8) |

---

## 2. Difetti

| N. | Gravità | Dove | Che cosa succede | Perché | Rimedio | Sicurezza |
|---|---|---|---|---|---|---|
| **A-1** | **alta** | `airpods/runtime/media/AndroidAirPodsMediaRuntime.kt:78`; `airpods/AacpCodec.kt:62,234`; Coordinatore:354-366 | Con cuffie addosso e automazioni attive la musica si ferma. Peggio: se poi togli **un** auricolare può **ripartire**, perché per l'app passi da «nessuno» a «uno» | I messaggi 0x0E (chi suona), 0x11 (risposta) e 0x2E (elenco dispositivi) diventano tutti `EarState.NONE`. Il commento in `AacpCodec.kt:34-38` avverte di distinguerli, ma nessuno lo fa. 0x2E è solo un elenco e 0x0E può nominare noi | Ignorare 0x2E. Per 0x0E agire solo se nomina un altro dispositivo, confrontando nel lettore senza conservare l'indirizzo. Usare una pausa separata che non tocchi lo stato dell'orecchio. Mostrare «Audio spostato su un altro dispositivo»: il testo esiste e non è usato | Percorso **certo**; frequenza **da vedere** |
| **A-2** | **alta** | `ui/airpods/AirPodsMainToggle.kt:22-45`; `AirPodsMainPage.kt:328-341`; `airpods/runtime/storage/AirPodsRuntimeData.kt:42-46` | Accendi «Rilevamento auricolare», leggi «Mette in pausa l'audio quando le togli…», togli le cuffie e la musica continua. Con le automazioni accese ma senza «in background» vale lo stesso a telefono in tasca | L'interruttore accende solo `earPause/earResume`. Automazioni e background sono spenti di base. L'avviso «Abilita prima le automazioni» c'è solo per la conversazione | Dare lo stesso avviso, con un tasto che accende ciò che manca (gusto G-1) | **certo** |
| **A-3** | media | Coordinatore:173-181, 224, 291-294, 325-332; `playback/PlaybackService.kt:155-169` | Stai parlando, il volume è sceso al 40%. Blocchi il telefono (background spento), arriva una chiamata, parla il navigatore, cambi un'impostazione o passi da Spotify a un file: il volume **resta** al 40% | L'abbassamento viene dimenticato senza rimettere il livello. Alcuni test lo fissano come voluto, quindi è una scelta da rivedere, non una svista | Ricordare livello di partenza e ultimo livello scritto da noi. Alla prima occasione sicura rimettere il primo solo se il volume è ancora il nostro | **certo**; per il navigatore dipende da come attenua |
| **A-4** | media | Coordinatore:387-414, 436-437; `airpods/runtime/media/MediaRuntimeCore.kt:226-232` | Parli e togli le cuffie. Se non arriva «fine conversazione», al reinserimento la musica non riparte, il volume resta basso e la conversazione dopo viene ignorata | La conversazione finisce solo con quel messaggio o spegnendo la funzione. Non c'è scadenza. Può anche tenere vivo il motore audio oltre i 5 minuti | Cuffie tolte = conversazione finita, più una scadenza prudente | Codice **certo**; messaggio mancante **da vedere** |
| **A-5** | media | Runtime:34-36, 2261-2290; `airpods/AirPodsRepository.kt:293-315` | Il canale comandi fallisce una volta mentre la musica va. Resta «errore canale controlli», senza batteria né modi, finché non riapri l'app o ricolleghi | Un tentativo per collegamento: scelta documentata per la batteria. Però manca un tasto Riprova, e «Collega» è attivo solo ad audio scollegato | Tasto Riprova e due soli ritentativi, per esempio a 2 e 10 s | **certo** |
| **A-6** | media | `airpods/runtime/android/PinnedHeadGestureDetector.kt:98-159, 182-256` | Con i gesti accesi, tre sguardi in basso a minuti di distanza valgono «sì»: bip o brano saltato | I movimenti non scadono mai e il riconoscitore resta sempre in ascolto. L'ho ricopiato in una piccola simulazione con valori inventati: con pause di 20, 300 e 45 s scatta al terzo sguardo | Scartare i movimenti più vecchi di circa 2 s e pretendere l'alternanza su/giù | **probabile**: la scala reale del sensore non è verificata |
| **A-7** | bassa | Runtime:329, 336-343, 407, 458-464 | Annuisci e senti un bip anche se al gesto non è assegnato niente (valore di base) | Il suono parte prima di sapere se c'è un'azione. Inoltre può contare come secondo suono attivo e far scartare il gesto | Suonare solo dopo un'azione accettata | Bip **certo**; gesto scartato **da vedere** |
| **A-8** | media | Runtime:273-292, 465-470 | Con i gesti accesi il sensore trasmette per tutta la sessione, anche con musica ferma, cuffie tolte e nessuna azione. Con background spento, invece, una chiamata a schermo spento può non attivarlo | `armTracking` non guarda azioni, orecchio o musica, e non viene richiamato quando il telefono squilla | Accenderlo solo se serve: chiamata in arrivo, oppure cuffie indossate, musica attiva e azione assegnata | **certo**; squillo **probabile** |
| **A-9** | bassa | `playback/PlaybackService.kt:165-166`; `PlaybackAirPodsMediaBridge.kt:330-334`; Coordinatore:483 | Con il riverbero acceso «abbassa il volume quando parlo» non funziona mai, e la pagina non lo dice | Il riverbero è trattato come un'attenuazione di altri | Escluderlo dal controllo, o dirlo nella riga | **certo** |
| **A-10** | media | Runtime:1932-1937, 418-429; `airpods/runtime/android/platform/AudioOperations.kt:132-134`; `ui/airpods/AirPodsSetupPages.kt:105-121` | Rimetti un auricolare e nella pagina compare «Richiesta audio non disponibile. Controlla le impostazioni Bluetooth», anche se la musica va | A ogni reinserimento con «riprendi» l'app chiede di collegare l'audio, anche se è già collegato. Android di norma lo nega alle app comuni e il rifiuto finisce in pagina | Non chiedere se è già collegato. Non mostrare gli esiti delle richieste automatiche | Percorso **certo**; rifiuto **probabile** |
| **A-11** | media | Runtime:1983-1994 | Colleghi un modello non in elenco (Max, Beats, uno futuro) e non succede niente | La coppia viene esclusa senza un messaggio. Si riprova solo da Diagnostica › Collega AirPods | Dire «Modello non ancora supportato» e offrire Riprova | **certo** |
| **A-12** | bassa | `ui/airpods/AirPodsPresentation.kt:180`; Runtime:1939-1966 | «Disconnetti quando non indossate (best effort)» è offerto, ma quasi certamente non fa niente | Richiede un accesso riservato al sistema. Il testo che lo spiega (`airpods_host_disconnect`) esiste e non è usato | Toglierlo, o spiegarlo (gusto G-3) | Mostrato **certo**; rifiuto **probabile** |
| **A-13** | bassa | `airpods/runtime/media/MediaCandidateSelection.kt:15-20` | Con l'accesso notifiche concesso, un'altra app con una sessione in stato ambiguo può impedire la ripresa della nostra musica | Con più sessioni, una sola non «in pausa» rende ambigua la scelta. In parte è voluto e coperto da test | Se la pausa era nostra e nessun altro suona, tenere il nostro player | **probabile** |
| **A-14** | bassa | Runtime:1425-1484 | Scegli un'azione dell'app per la pressione lunga e poi arresti i controlli: la pressione può non fare più niente. Lo stesso se manca la lettura dei modi del ciclo | La maschera resta scritta nelle cuffie, ma l'app non risponde più | Ripristinarla all'arresto, se c'è collegamento. In mancanza di lettura usare i modi noti del modello | Codice **certo**; effetto **da vedere** |
| **A-15** | bassa | `ui/airpods/AirPodsControlPieces.kt:149-150`; pagina gesti della testa | L'interruttore Automazioni, spento, dice «Abilita prima le automazioni». I gesti si scelgono anche se spenti, senza avviso | Testo comune a tutte le righe | Sottotitolo proprio, e avviso nella pagina gesti | **certo** |

### Note su A-1
- **A favore:** `docs/piano-4.0/ESITI-18-12.md`, sezione 5, riporta `failure=AUDIO_MOVED_OTHER_DEVICE` con audio Bluetooth ancora presente. Quel codice nasce **solo** da questi tre messaggi (Runtime:1954-1956).
- **Contro:** quel valore non viene cancellato subito, quindi poteva essere vecchio. Il documento stesso lo lascia da chiarire.
- La scelta «pausa + avviso» è nel piano (FIX-23, O2). L'avviso non è mai stato mostrato e la prova con un secondo dispositivo Apple non risulta fatta.

### Differenze con i documenti
- FIX-23 chiede pausa **e avviso**: c'è solo la pausa.
- `AIRPODS-PRESTAZIONI-10.md` regge: i soli aggiornamenti degli auricolari non riscrivono su disco. Una nuova lettura della **custodia** sì, anche a percentuale uguale, perché cambia l'ora (`AirPodsRepository.kt:182, 807-811`).
- `VOLUME-AIRPODS.md` corregge due casi precisi. Non copre quelli di A-3.

---

## 3. Prestazioni e batteria

### Che cosa gira

| Situazione | Attività | Frequenza stimata dal codice |
|---|---|---|
| Cuffie assenti | Solo ricevitori di sistema | **0** ricerche Bluetooth, **0** servizi, **0** timer |
| Presenti, pagina chiusa, gesti spenti | Servizio con notifica e lettura bloccante del canale | A evento: batteria, orecchio, conferme |
| Primi 6 s di collegamento | 10 pacchetti: 3 subito, 4 ogni 200 ms, 3 dopo altri 5,2 s | Una volta per sessione |
| Conversazione o pausa in corso | Controllo dello stato audio sul filo principale | Ogni 50 ms, finché dura la rampa o l'attesa |
| Gesti della testa accesi | Sensore continuo e controllo del contesto | Sensore: non fissato dal codice. Contesto: 10 volte al secondo |
| Schermo spento | Come «pagina chiusa». L'interfaccia non ascolta più | — |
| Pagina aperta | Ricalcolo completo a ogni cambio, fuori dal filo principale. Pubblica solo se cambia la schermata | A evento |
| Blocchi di accensione | Nessuno nell'area AirPods | 0 |

I controlli ogni 50 ms durano poco, quindi non pesano a riposo. Le misure sull'S25 (`ESITI-S25-AIRPODS-10.md`) non mostrano differenze di CPU a riposo tra controlli attivi e fermi, ma i gesti della testa erano **spenti**. Quella misura non copre la voce più pesante.

### Le quattro voci più pesanti
1. **Gesti della testa** (A-8): radio, sensore e 10 controlli al secondo. Ogni controllo legge lo stato delle chiamate e lo stato audio, quest'ultimo sul filo principale (Runtime:264-265).
2. **Osservatori delle impostazioni di sistema troppo larghi** (`AndroidMediaEnvironment.kt:281`, `PlaybackAirPodsMediaBridge.kt:301`): ascoltano tutto `Settings.System`. Anche la luminosità può causare una lettura completa sul filo principale.
3. **Pagina AirPods aperta**: `AirPodsHost.refreshOnce` (`ui/airpods/host/AirPodsHost.kt:169-404`) rilegge permessi, dispositivi e associazioni a ogni cambio. Ogni nuova riga di diagnostica fa ridisegnare la pagina.
4. **Letture della custodia**: un salvataggio sincrono, fuori dal filo principale, a ogni lettura.

### Dall'apertura della custodia alla pillola

| Passo | Tempo | Accorciabile? |
|---|---|---|
| Custodia aperta → audio collegato | Non misurato. Decide Android | No |
| Avviso di Android → `discover()` | Breve, più l'eventuale avvio dell'app | Poco |
| Profilo audio pronto | Zero se già pronto, **al più 5 s** a freddo (Runtime:602-609) | **Sì**: prepararlo già su «in collegamento» |
| Servizio e notifica | Breve. Android può rifiutarlo | No |
| Canale comandi | **Al più 10 s** | Non il tempo, ma sì un ritentativo |
| Saluto e iscrizione | 3 pacchetti di fila | No |
| Prima batteria | Quando le cuffie rispondono | Sì, per l'occhio: mostrare subito l'ultimo valore, segnato «non aggiornato» |

I tempi reali tra un passo e l'altro non risultano misurati. Prima di toccare il codice conviene registrarne dieci aperture.

---

## 4. Miglioramenti (dieci, in ordine)

| N. | Che cosa | Vantaggio | Costo | Rischio | Prova con le cuffie |
|---|---|---|---|---|---|
| M-1 | Distinguere i tre messaggi di A-1 | Niente pause false | Medio | Medio: formato da confermare | Catturare i messaggi con telefono solo, poi con Mac o iPad che ruba l'audio |
| M-2 | Avviso e tasto su Rilevamento auricolare | La funzione fa ciò che dice | Basso | Basso | Accendere da zero, togliere un auricolare, anche a schermo spento |
| M-3 | Rimettere il volume in modo sicuro | Niente volume basso | Medio | Medio: mai coprire una scelta manuale | Parlare e bloccare lo schermo; poi chiamata; poi volume a mano |
| M-4 | Fine conversazione alle cuffie tolte, più scadenza | Nessuno stato bloccato | Basso | Basso | Parlare, togliere, aspettare, rimettere |
| M-5 | Riprova e due ritentativi | Meno riaperture | Basso | Basso: solo due | Collegare dieci volte vicino ad altri dispositivi |
| M-6 | Sensore testa solo quando serve | Batteria del telefono e delle cuffie | Medio | Medio: partenza del gesto più lenta | Un'ora di musica prima e dopo; risposta a una chiamata |
| M-7 | Scadenza dei movimenti e alternanza | Niente «sì» casuali | Basso | Medio: gesti lenti non presi | 20 sì, 20 no e 15 minuti di cammino |
| M-8 | Osservare solo i cambi di volume | Meno lavoro sul filo principale | Basso | Basso: alcuni telefoni usano nomi diversi | Tasti volume su S25, con luminosità automatica |
| M-9 | Profilo pronto prima e ultima batteria subito | Pillola utile prima | Medio | Basso | Dieci aperture a freddo con tempi |
| M-10 | Messaggi chiari: modello non supportato, niente avvisi da richieste automatiche | Meno confusione | Basso | Basso | Reinserimento con musica attiva |

---

## 5. Scelte di gusto per Alessio

- **G-1 · Rilevamento auricolare con automazioni spente.** (a) Avviso con tasto «Attiva» — *consigliata*; (b) accende tutto da solo; (c) solo avviso.
- **G-2 · Volume alzato a mano mentre parli.** Oggi si riabbassa piano e a fine conversazione torna al livello scelto da te. (a) Il tasto vince fino a fine conversazione — *consigliata*; (b) resta così; (c) il tasto sposta anche il livello basso.
- **G-3 · «Disconnetti quando non indossate».** (a) Toglierlo — *consigliata*, se la prova conferma il rifiuto; (b) lasciarlo con la spiegazione; (c) metterlo in Diagnostica.
- **G-4 · Batteria dopo 5 minuti senza dati.** (a) Ultimo valore sbiadito con «non aggiornato» — *consigliata*; (b) «--» come oggi; (c) sbiadito fino a 30 minuti, poi «--».

---

## 6. Test proposti (non eseguiti)

Da aggiungere in `AutomationContinuitySafetyTest`, che ha già `Rig` ed `enabled`. Oggi mi aspetto che falliscano.

```kotlin
// A-1. Oggi un messaggio 0x0E/0x11/0x2E equivale a ear(NONE): togliere poi un auricolare fa ripartire.
// Con la correzione, sostituire ear(NONE) con l'ingresso nuovo per «audio spostato».
@Test fun movedAudioThenOneBudRemovedNeverResumes() {
    val r = Rig(false)
    r.core.ear(EarState.BOTH); r.core.ear(EarState.NONE); r.queue.drain()
    r.core.ear(EarState.LEFT); r.queue.drain()
    assertFalse(r.actions().contains(MediaAction.PLAY))
}

// A-4. Conversazione senza messaggio di fine.
@Test fun removingBudsEndsAConversationThatNeverReportedItsEnd() {
    val r = Rig(false, enabled.copy(conversationPause = true))
    r.core.ear(EarState.BOTH)
    r.core.conversation(true); r.queue.drain()
    r.core.ear(EarState.NONE); r.queue.drain()
    r.core.ear(EarState.BOTH); r.queue.drain()
    assertEquals(listOf(MediaAction.PAUSE, MediaAction.PLAY), r.actions())
}
```

Il primo test, lasciato con `ear(NONE)`, contraddice il caso legittimo «tolte tutte, rimessa una»: serve a mostrare il difetto. Va tenuto **solo** con l'ingresso nuovo.

```kotlin
// A-6. Tre sguardi isolati non sono un «sì».
@Test fun isolatedGlancesMinutesApartAreNotANod() {
    var now = 1_000L
    val d = PinnedHeadGestureDetector { now }
    fun feed(value: Int, count: Int) = repeat(count) {
        d.processHeadOrientation(0, value); now += 100
        assertNull(d.detect())
    }
    repeat(3) { feed(0, 600); feed(-1_800, 10); feed(0, 10) }
}

// A-2. Rilevamento auricolare con automazioni spente (la firma di `state` segue AirPodsC4MainPageTest).
// Atteso: la riga "airpods-switch-EAR_DETECTION_CONFIG" mostra airpods_reason_automations_off.
```

Per A-3 vanno **cambiati**, se approvate, `visibilityWithoutBackgroundConsentNeverRestoresOwnedDuck` e `cleanupAndRevocationAfterOwnedDuckNeverRollBackOrPlay`, che oggi fissano il comportamento contrario.

---

## 7. Che cosa ho provato a rompere e ha retto

Letto nel codice, non eseguito:
- risposta vecchia dopo un ricollegamento: scartata dal numero di sessione;
- tre comandi rapidi A→B→C: parte solo l'ultimo in coda, e l'eco tardiva non passa per conferma;
- conferma mai arrivata: scade a 5 s e torna il valore osservato;
- pacchetti corti o sconosciuti: non diventano letture, e il lettore si riallinea;
- arresto durante collegamento, chiusura o errore: vince l'arresto, anche dopo un riavvio;
- Bluetooth spento e permesso tolto: la coppia non si perde;
- seconda coppia che arriva mentre la prima è viva: non la sostituisce;
- tocco su una schermata vecchia: rifiutato con avviso;
- collegamenti all'infinito: nessuno trovato (il problema è l'opposto, A-5);
- nomi, indirizzi e contenuti privati: non finiscono nella diagnostica;
- batteria sull'orologio: legata ad account e sessione, scade, e non chiede dati al telefono.

**Richieste all'engine:** nessuna.

---

## 8. Copertura

**Letti per intero**
- Tutti i 76 file Kotlin di `airpods/` e `ui/airpods/`, comprese le sottocartelle.
- `app/src/main/cpp/airpods_socket.cpp`.
- `playback/`: `AirPodsExoOutput`, `PlaybackAirPodsMediaBridge`, `PlaybackIdleShutdown`.
- `wear/`: `AirPodsBatteryObserver`, `AirPodsBatteryProjection`.
- Modulo orologio: `AirPodsBatteryReceipt`, `AirPodsBatteryModel`, `AirPodsBatteryScreen`; protocollo: `AirPodsBattery`.
- Documenti: `AIRPODS-PRESTAZIONI-10`, `PROVE-S25-AIRPODS-10`, `ESITI-S25-AIRPODS-10`, `VOLUME-AIRPODS`, `GIRO7-AIRPODS-OPUS`.

**Letti in parte** (solo i punti AirPods)
- `PlaybackService`, `SoloistLink`, `LocalPlayerFactory`, `AudioOutput`, `MainActivity`, `SquareApplication`, `SquareApp`, `HomeScreen`, `PlayerScreen`, `PhoneWearBridge`, `AndroidManifest.xml`, testi italiani.
- `LibrespotPlayer` e `AudioFocusController`: solo le righe trovate con la ricerca. L'attenuazione del player integrato va quindi considerata meno verificata.
- Documenti: `AIRPODS-RITOCCHI` (quasi tutto), `ESITI-18-12` (sezione AirPods), `airpods-librepods-parity-plan` (alcune righe).
- Test: solo alcuni metodi e i nomi dei file.

**Non letti**
- `native-dsp` e gli altri documenti AirPods.
- Widget: la ricerca non ha trovato riferimenti alle cuffie; non li ho aperti.
- Le immagini di questa revisione: non le ho guardate, quindi **non do un giudizio sull'aspetto** delle pagine.

---

## Verifica dell'orchestratore (21/12, 22:35)

Riletti nel codice A-1, A-2, A-3, A-4, A-5, A-7, A-8, A-10, A-11: il percorso c'è e fa quello che dice il rapporto.

Il codice non può leggere l'indirizzo Bluetooth del telefono (Android lo nasconde alle app). Quindi per A-1 non basta
«confrontare il nome nel messaggio 0x0E con il nostro»: prima bisogna sapere qual è il nostro.

| Voci | Che cosa si fa |
|---|---|
| A-1, A-3, A-4, A-5, A-6, A-7, A-8, A-10, M-8 | Si correggono subito, ramo `t3/fluidify-airpods-21-12` |
| A-11, A-13 | Nello stesso ramo, se il rimedio resta piccolo |
| A-2, A-9, A-12, A-15 (parole e righe delle pagine) | Dopo G3 e F, insieme agli altri testi |
| A-14, M-9 | Annotati: servono le cuffie vere e i tempi misurati |
| G-1, G-2, G-3, G-4 | Domande per Alessio |
