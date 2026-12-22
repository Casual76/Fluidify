# Revisione A · Due lettori insieme e rete

Ramo `t3/fluidify-riproduzione-21-12` fino a `12ec8702`, base `52f60cfa`. Ho lavorato in sola lettura, senza Gradle e senza telefono. Le righe citate sono quelle del commit `12ec8702`. Le prove proposte in fondo sono scritte e **non eseguite**. Copia: [REV-RIPRODUZIONE-A.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-RIPRODUZIONE-A.md)

## Giudizio: pronto con ritocchi

L'impianto regge. Non ho trovato un modo di sentire due musiche insieme sul telefono, e i passaggi semplici fra i due lettori tengono brano e posizione.

**I difetti da 1 a 6 vanno però corretti prima della prova sul telefono**, perché smentiscono promesse precise:
- «riprende da sola»;
- «continua la copia»;
- «In attesa della rete» nella notifica;
- «mai se la musica è passata a un PC».

Sono tutte correzioni piccole e localizzate.

## Difetti, dal più grave

### 1 · alta · Il brano finisce nel buco, il successivo è scaricato: silenzio finché torna la rete
- **Dove:** `PlaybackService.kt:1462-1487`, `SoloistPlayer.kt:1356-1375`.
- **Passi:** Soloist suona A (non scaricato), dopo viene B (scaricato). Cade la rete. A è già tutto in memoria e arriva in fondo. Soloist non riesce ad aprire B e si dichiara fermo.
- **Che cosa si sente:** silenzio e «in caricamento», con B pronto sul telefono.
- **Perché:** la copia si cerca solo per il brano sullo schermo, che è A. La fine del brano viene scambiata per «memoria finita» (`starved`) prima di arrivare al codice che passerebbe al successivo. Quando la rete torna, `resumeStarved` chiede ad A di ripartire dal suo ultimo istante, non B.
- **Quanto è probabile:** è forse il caso più frequente, perché su un buon Wi-Fi un brano intero entra in memoria presto.
- **Rimedio:** in `ranOut`, se il brano è alla fine e ce n'è un altro, spostarsi sul successivo da 0. Copia, attesa e ripresa funzionano poi da sole.
- **Certezza:** certo che l'app non guarda mai il successivo. Da provare se Soloist resta davvero fermo su A: se annuncia B da solo, il passaggio alla copia funziona.

### 2 · alta · Una sveglia o una chiamata durante l'attesa: la musica non torna più
- **Dove:** `SoloistPlayer.kt:1771-1806` (`RESUME_MS` = 60 s, `:2507`), `:1432-1451`; `PlaybackService.kt:1481`.
- **Passi:** Soloist aspetta la rete. Suona la sveglia, o arriva una chiamata. Finisce, e la rete manca ancora per più di un minuto.
- **Che cosa si vede:** la scritta d'attesa sparisce subito e il tasto torna Play. Dopo 60 s l'app rinuncia per sempre. Quando la rete torna, silenzio.
- **Perché:** la ripresa dopo un'interruzione ha una scadenza di 60 s che non sa della rete, e nel frattempo la musica non risulta «voluta». Se Soloist si dichiara `idle`, l'app rinuncia subito.
- **Rimedio:** senza rete non far correre la scadenza, e considerare voluta la musica durante quella ripresa.
- **Certezza:** certo dal codice, se Soloist senza rete risponde «in caricamento» o «fermo». Con un brano scaricato passa invece alla copia.

### 3 · alta · Wi-Fi ancora collegato ma morto: il caso vero di chi esce di casa
- **Dove:** `SoloistPlayer.kt:1367`, `NetworkWait.kt:130-137`.
- **Passi:** ti allontani da casa. Il Wi-Fi non porta più niente, ma Android lo dà per buono ancora per un po'. La memoria di Soloist finisce proprio lì.
- **a) Brano scaricato:** 10 secondi di silenzio prima della copia, invece di 1,2. La copia parte subito solo se Android ammette che la rete manca.
- **b) Soloist si dichiara in pausa:** l'app lo prende per una pausa dell'utente e la musica non torna più. Il rapporto dà questo guasto per risolto, ma lo è solo quando Android sa già che la rete non c'è.
- **Rimedio:**
  - a) con la copia sul telefono, lasciare Soloist dopo 2-3 s di silenzio, qualunque cosa dica la rete;
  - b) tenere in sospeso qualche secondo uno stop che nessuno ha chiesto, prima di crederlo una pausa.
- **Certezza:** a) certo dal codice. b) certo il codice, da provare se Soloist dica «in pausa». Va misurato quanto dura quel periodo.

### 4 · media · «In attesa della rete» quasi mai arriva nella notifica
- **Dove:** `PlaybackService.kt:531`.
- **Perché:** la riga chiama `onUpdateNotification(it, false)`. In Media3 1.11.1 quel metodo, chiamato da fuori, alza solo un segno e **non ridisegna niente** (letto nella libreria compilata, `MediaSessionService.onUpdateNotificationAsync`). La scritta compare solo se nello stesso istante cambia anche lo stato del lettore. Con l'integrato lo stato è già «in caricamento», quindi no; nemmeno con Soloist, se ha già detto `buffering`.
- **Che cosa si vede:** a schermo bloccato, un brano fermo senza spiegazione.
- **Rimedio:** `triggerNotificationUpdate()`, che ridisegna e lascia il servizio in primo piano.
- **Dubbio in più, da provare:** la scritta sta in `EXTRA_SUB_TEXT`, che la scheda multimediale di Android 13 e oltre probabilmente non mostra. Se è così, va messa altrove.
- **Nota:** anche la riga 530, che c'era già, è senza effetto per lo stesso motivo.
- **Certezza:** certo per la mancata chiamata, probabile per la scheda.

### 5 · media · Video aperto e musica mandata dal PC a Soloist: lo schermo resta in modalità video
- **Dove:** `PlaybackService.kt:1325`, e anche `:1010` e `:1028`.
- **Passi:** guardi un video. Dal PC mandi la musica al telefono, sul dispositivo di Soloist (oppure tocchi «questo telefono» mentre suona il PC).
- **Che cosa si vede:** Soloist suona, ma resta il riquadro nero del video.
  - Avanti, Indietro e «Passa all'audio» nel lettore non fanno niente.
  - Lo stesso per Avanti e Indietro dall'orologio, che riceve «fatto».
  - Scegliere un altro brano non sistema (`:1778` esce prima della pulizia), e non si può nemmeno aprire un altro video. In pratica bisogna chiudere l'app.
- **Perché:** lo spegnimento della modalità video è stato aggiunto solo per l'integrato (`bringEngineForward`, `:1960`).
- **Rimedio:** spegnerla in un posto solo, dentro `swapPlayerApplied`, ogni volta che si lascia il video.
- **Certezza:** certo. Le tre righe c'erano già; R-1 e R-10 però dichiarano chiuso il caso, e ora il video si apre anche da Soloist.

### 6 · media · Il telefono che aspettava ruba la musica al PC
- **Dove:** `LibrespotPlayer.kt:1530-1548` e l'evento `session`; `engine.rs:738-761`, `:2757-2762`, `:2922-2928`; per Soloist `PlaybackService.kt:1465`.
- **Passi:** il telefono è senza rete e aspetta. Fai partire la musica dal PC. Il telefono ritrova la rete.
- **Che cosa succede:** il PC si ferma e il vecchio brano riparte sul telefono.
- **Perché:** il controllo «suona un altro?» legge l'ultima fotografia dell'account, che è di prima del buco. La nuova arriva un attimo dopo la connessione. In più, un caricamento rimasto in sospeso parte da solo appena c'è la sessione, senza alcun controllo (`prepare_adoption` controlla solo se è in pausa).
- **Rimedio:** dopo un buco, aspettare la prima risposta nuova dell'account (`STATE_ACKS` esiste già) prima di riprendere, e ricontrollare prima di adottare.
- **Certezza:** certo per l'integrato, molto probabile per Soloist.

### 7 · media · Timer e notifica insieme: il Play dopo resta a volume basso
- **Dove:** `PlaybackService.kt:402-428`, `LibrespotPlayer.kt:2039-2050`, `spirc.rs` (`set_volume_asked`).
- **Passi:** integrato, timer che sfuma. Nei 6 secondi finali arriva una notifica che abbassa la musica, oppure ne finisce una.
- **Che cosa si sente:** al Play dopo la musica è bassa, a un livello a caso, con il cursore del telefono al posto giusto.
- **Perché:** sfumatura e abbassamento scrivono lo stesso volume interno, e ognuno rimette quello che ha letto dall'altro. Il difetto c'era già, ma si curava da solo al ricollegamento seguente. **Con R-11 il motore non tocca più quel volume, quindi resta basso fino al riavvio dell'app.**
- **Rimedio:** tenere i due livelli separati e moltiplicarli, come già fatto per Soloist (`SoloistOutput.gain`). Con Soloist il difetto non c'è.
- **Certezza:** certo. Il volume mosso dalle AirPods passa da un'altra strada e non c'entra.

### 8 · media · «Ripeti uno»: non si torna mai a Soloist
- **Dove:** `PlaybackService.kt:1203-1211`.
- **Passi:** «Ripeti uno» con Soloist, esci di casa. Al giro dopo suona l'integrato, come deve. Poi resta lui per sempre, anche tornato a casa. Succede anche dopo un buco coperto dalla copia.
- **Perché:** il brano «tenuto» si riconosce solo dall'indirizzo, che con «Ripeti uno» non cambia mai. I giri si contano solo quando suona Soloist.
- **Rimedio:** contare i giri anche per l'integrato.
- **Certezza:** certo. Il rapporto dice «Vale nei due versi e anche con «ripeti uno»», e nessuna prova lo copre.

### 9 · media-bassa · Un brano ascoltato a metà può essere saltato
- **Dove:** `LibrespotPlayer.kt:1565-1581`.
- **Passi:** la rete c'è per Android ma non porta a Spotify. L'integrato prova due volte, poi passa al brano dopo.
- **Che cosa si sente:** al ritorno della rete parte il brano successivo; quello interrotto è perso. Contrasta con «mai un brano saltato».
- **Rimedio:** non saltare mai un brano che era già partito, né quando manca la sessione.
- **Certezza:** certo il codice. Servono da circa 15 secondi a qualche minuto, quindi è raro. È R-16: lo vede anche l'altro revisore.

### Gravità bassa

| N | Dove | Che cosa succede | Rimedio | Certezza |
|---|---|---|---|---|
| 10 | `SoloistPlayer.kt:2137`, `I06PlaybackIngress.kt:79` | «Aggiungi alla coda» mentre Soloist si ricollega: dopo 5 s dice che non è riuscito, poi il brano si aggiunge lo stesso. Chi riprova lo trova doppio. Se intanto Soloist riparte, si perde | Confermare subito, oppure togliere la richiesta allo scadere | certo |
| 11 | `PhoneWearBridge.kt:867-880` | Playlist scelta dall'orologio, poi un'altra dal telefono mentre la prima si legge: vince quella dell'orologio, più vecchia. La radio invece fa bene | Prendere il numero della scelta quando arriva il comando | certo, c'era già |
| 12 | `PlaybackService.kt:1532-1534` | Rete presente ma Spotify bloccato (scuola, albergo): a ogni nuovo tentativo si riaccende il blocco di 10 minuti che tiene sveglio il telefono, che così non dorme quasi mai | Un solo blocco per attesa, finché non si sente musica | certo |
| 13 | `PlaybackService.kt:1517`, `:2865` | App aperta già senza rete: la scritta d'attesa arriva dopo un paio di minuti, perché Android non avvisa di una rete che non c'è mai stata | Leggere la rete una volta all'avvio | certo |
| 14 | `SoloistPlayer.kt:2025`, `CHOICE_COMMANDS` | Durante la riconnessione si perdono ancora in silenzio: Avanti da cuffie e notifica, il tocco su una riga di una lista arrivata dal PC, il Casuale scelto dall'orologio | Aggiungere i comandi mancanti | certo |
| 15 | `PlaybackService.kt:1856-1869` | La rete cade durante un video: il video si ferma, non riprende e non torna l'audio | Tornare al brano, che sa aspettare | certo, c'era già |
| 16 | `PlaybackService.kt:1115-1118` | Play premuto nel buco: Soloist viene riavviato senza rete, e ci riprova ogni minuto finché si spegne | Riavviarlo solo con la rete | certo il primo riavvio |
| 17 | `SoloistPlayer.kt:1252` | `changedByItself` non si azzera quando scegli una lista: nei Mix il timer «a fine brano» può fermare il brano appena scelto | Azzerarlo in `clearSelection` | certo, raro |

**Da provare, non ancora un difetto.** Se Soloist, perdendo la rete, dice «non sono dentro», l'app **zittisce subito** anche la musica in memoria: `SoloistAudio.kt:277` scarta il suono quando l'accesso non è confermato. R-17 protegge il collegamento, non il suono.

**Un'imprecisione del rapporto.** I «10 s» lasciati a Soloist per riprendere sono 6 quando Soloist si è dichiarato fermo (`MANUAL_RESUME_MS`).

## Le sequenze

In tutte, il volume è quello del telefono per tutti e due i lettori.

| Sequenza | Chi suona e chi ha la coda | Che cosa si vede | Esito |
|---|---|---|---|
| Buco di 3 s, memoria piena | Soloist | In riproduzione | Bene |
| Buco di 20 s, A scaricato, memoria finita | Integrato, dalla copia, stesso punto | In riproduzione | Bene, se Android sa che manca la rete (3) |
| Buco di 120 s, A non scaricato | Soloist aspetta; al ritorno della rete ha 6-10 s, poi l'integrato | Caricamento; scritta spesso assente (4) | Bene il suono |
| A finisce nel buco, B scaricato | Nessuno | Caricamento | **Male (1)** |
| Wi-Fi senza Internet | Soloist, 10 s di silenzio, poi integrato | In riproduzione, muto | **Male (3)** |
| Dati prima della fine della memoria | Soloist fino a fine brano, poi integrato, poi Soloist | Breve vuoto fra i brani | Bene, da misurare |
| Wi-Fi che torna durante il passaggio | Il brano resta dov'è | In riproduzione | Bene |
| Ripeti uno | Integrato per sempre | In riproduzione | **Male (8)** |
| Casuale | Stesso ordine nei due versi | — | Bene |
| Attesa: pausa, cuffie staccate, altra app | Nessuno, niente ripartenze | Play | Bene |
| Attesa: chiamata o sveglia | Nessuno | Play | **Male oltre 60 s (2)** |
| Attesa: timer | Si ferma | Play | Bene |
| Attesa: app tolta dalle recenti | Si ferma, o resta se è scelto nelle impostazioni | — | Bene |
| Attesa per ore | Servizio sempre in primo piano: nessun permesso da richiedere di nuovo | Notifica presente | Bene, vedi domanda |
| File o video davanti, Play dal PC all'integrato | Integrato | Lettore normale | Bene |
| Video davanti, Play dal PC a Soloist | Soloist | Riquadro nero, tasti morti | **Male (5)** |
| Video: andata da Soloist, ritorno, fine, ultimo brano | Torna a Soloist, stesso punto | — | Bene nel codice |
| Video che non parte | Soloist continua | Nessun messaggio | Bene il suono |
| Timer durante un passaggio | Si ferma il lettore che c'è, anche senza sfumare | Play | Bene |

## Le due domande del mandato

**R-5, i DNS.** Soloist usa la glibc di Debian 2.41 inclusa nell'app. Il percorso del file è scritto lì una volta sola, e quella versione ricontrolla il file **a ogni ricerca**, non solo all'avvio. Quindi la riscrittura dovrebbe bastare. Resta da provare che Soloist cerchi i server passando di lì.

Se leggesse il file solo all'avvio, a ogni cambio di rete succederebbe questo: la musica finisce, ci sono 10 secondi di silenzio, l'integrato riprende dallo stesso punto e Soloist riparte coi DNS nuovi. Un buco di oltre 10 secondi, ma nessuna musica persa.

**R-7, togliere e spostare.** La riga sparisce o si sposta per un attimo e torna al suo posto, senza un messaggio (Media3 rimanda subito lo stato vero). **È accettabile**: dura al massimo una quindicina di secondi e non si perde niente. Meglio però spegnere quei due gesti finché c'è «comandi sospesi». Il punto 10 invece non è accettabile.

## Voci della mia parte

| Voce | Stato | Perché |
|---|---|---|
| R-1 | chiusa in parte | Mai due musiche insieme. Resta lo schermo del video con Soloist (5) |
| R-2 | chiusa | Orologio, radio e coda scelgono prima il lettore. Resta l'ordine di due scelte (11) |
| R-4 | chiusa | L'ascoltatore segue ogni lettore |
| R-5 | chiusa nel codice | Da confermare sul telefono |
| R-6 | chiusa in parte | 1, 2, 3, 4, 6 |
| R-7 | chiusa in parte | 10, 14 |
| R-8 | chiusa | La qualità nuova arriva al motore anche con un altro lettore davanti |
| R-9 | chiusa | Con l'autoplay acceso, dopo l'ultimo video c'è comunque silenzio |
| R-10 | chiusa in parte | Il passaggio c'è. L'andata non è provata da nessun test; resta il 5 |
| R-13 | chiusa | Da un file a Soloist arrivano la sorveglianza e la coda a mano |
| R-14 | chiusa nel codice | La prova controlla solo il segno, non il timer. Resta il 17 |
| R-17 | chiusa | Resta il dubbio sul suono |
| R-20 | chiusa | Con Soloist è fatta bene. Il 7 riguarda l'integrato |
| R-22 | chiusa | «E» e album tornano. Con l'integrato il nome dell'album resta vuoto, il collegamento no |
| R-24 | chiusa | Il messaggio dice che cosa sta suonando |

## Le prove dell'autore

- **Chiamata durante l'attesa:** `aCallWhileWaitingForTheNetworkHoldsTheMusic` non fa mai finire la chiamata. Il commento dice che la musica torna, ma nessuno lo controlla. È il difetto 2.
- **R-10:** `aSongOnSoloistCanBeWatched` controlla solo che la scelta non sia vuota. Il passaggio Soloist → video non viene mai eseguito.
- **R-2:** prova bene la funzione comune, con lettori finti. Non passa dall'orologio né da `MediaBrowseTree`: se il ponte tornasse a chiamare il lettore direttamente, resterebbe verde.
- **R-4 e R-9:** controllano davvero il difetto.
- **R-5:** la prova chiama direttamente il motore, non il cambio di rete. Non può dire se Soloist rilegge il file.
- **Notifica e «ripeti uno»:** nessuna prova.
- **Prove vecchie cambiate:** quattro. Seguono tutte una decisione nuova e non le considero indebolite.

## Che cosa ho provato a rompere senza riuscirci

- **Due musiche insieme** con Soloist che si risveglia mentre l'integrato riparte: il suono di Soloist è chiuso prima del passaggio, e poi il processo si riavvia.
- **L'eco del brano appena messo da parte** scambiata per un Play dal PC: c'è l'attesa di 1,5 s e poi un secondo controllo.
- **Posizione che corre avanti durante il silenzio:** è legata al suono uscito davvero, quindi si ferma con la musica.
- **Coda persa nel passaggio**, ora che si salva su un altro filo: chi rilegge trova subito l'ultima versione, anche non ancora scritta.
- **Ripartenze dopo una pausa** in attesa, durante la prova muta, fra i tentativi e al ritorno della sessione: nessuna.
- **Pausa, chiamata o scelta** arrivate mentre il passaggio aspettava il suo turno: ricontrollate dentro il lucchetto.
- **Lucchetti presi al contrario:** l'ordine è sempre scelta → account. Nessuno stallo trovato. I due scambi Soloist → integrato → video avvengono senza pause in mezzo.
- **Servizio che perde il primo piano** durante l'attesa: Media3 lo tiene finché Play è voluto e il lettore è «in caricamento».
- **Soloist spento per inattività** mentre aspetta: escluso dal controllo nuovo.
- **Rete che va e viene:** i 10 secondi ripartono ogni volta, come devono.
- **Due scelte ravvicinate** mentre Soloist si ricollega: vale l'ultima, e una pausa successiva vince.
- **Collegamento dimenticato** senza rete, anche per ore: no.
- **Timer con Soloist** e volume già abbassato da una notifica: i due livelli sono separati, il Play dopo è giusto.
- **File dei DNS letto a metà:** no, si sostituisce intero.
- **Consumi:** in pausa con Soloist davanti resta un controllo al secondo. È poco; fermarlo in pausa è una rifinitura.

## Una domanda per Alessio

L'attesa non ha scadenza, come deciso. Vuol dire che, dopo tre ore in aereo, togliendo la modalità aereo la musica riparte da sola, anche dall'altoparlante. Va bene così, o dopo un'ora si aspetta il Play? Consiglio un limite di un'ora.

## Prove sul telefono, in ordine

1. **Uscita vera**, a piedi, Wi-Fi e dati accesi, Soloist lossless: una volta con un brano scaricato, una no. Segnare i secondi di silenzio e che cosa dice Soloist nel registro (3).
2. **Brano che finisce nel buco:** modalità aereo a 30 s dalla fine, brano dopo scaricato (1). Ripetere con quello dopo non scaricato: deve ripartire da lì, non da capo.
3. **Attesa e sveglia:** modalità aereo, attesa, sveglia, spegnerla, aspettare due minuti, rete (2).
4. **Registro di Soloist nel buco:** dice `buffering`, `paused`, `idle`, passa al brano dopo, o «non sono dentro»? Decide 1, 2, 3b e il dubbio sul suono.
5. **Notifica a schermo bloccato** durante l'attesa (4).
6. **DNS:** da Wi-Fi a dati senza vuoto, ascoltare fino al terzo brano (R-5). Misurare il silenzio fra un brano e l'altro.
7. **PC durante l'attesa:** far suonare il PC, poi ridare rete al telefono (6).
8. **Video e PC**, scegliendo il dispositivo di Soloist (5). Poi video a metà brano, ritorno, fine.
9. **Ripeti uno** uscendo e rientrando (8).
10. **Timer da 1 minuto** con l'integrato e una notifica negli ultimi secondi, poi Play (7).
11. **Attesa di 30 minuti a schermo spento**, poi rete: quanto ci mette, e quanta batteria.

## Testi delle prove da aggiungere

Per `PlaybackServiceReviewTest`, che ha già `leavingHome`, `networkIs`, `saysPlaying`, `pass`.

```kotlin
/** Difetto 2: deve dimostrare che l'attesa sopravvive a una chiamata finita nel buco. */
@Test fun aCallThatEndsInTheGapDoesNotEndTheWait() = leavingHome {
    networkIs(nothing)
    saysPlaying(1, 70_000, "buffering"); pass(3, sounding = false); assertWaiting()
    val listener = focusListener
    listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT); main.idle()
    saysPlaying(1, 70_000, "paused")
    listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN); main.idle()
    saysPlaying(1, 70_000, "buffering")
    pass(90, sounding = false)
    assertTrue(NetworkWait.waiting.value)
    networkIs(mobile); pass(20, sounding = false)
    assertTrue(front.playWhenReady || local.isLocalPlaybackRequested)
}

/** Difetto 1: finito il brano, la copia del successivo, dall'inizio. */
@Test fun aSongThatEndsInTheGapGoesOnWithTheNextOnesCopy() = leavingHome(setOf(2)) {
    networkIs(nothing); pass(5, sounding = true)
    saysPlaying(1, 199_900); saysPlaying(1, 200_000, "idle")
    pass(5, sounding = false)
    assertSame(handoverDiagnostics(), local, front)
    assertEquals("load 2 true 0", handback.last())
}

/** Difetto 3b: uno stop non chiesto, con Android che crede ancora alla rete, non è una pausa. */
@Test fun aStopOfItsOwnOnADeadWifiIsNoPause() = leavingHome {
    pass(5, sounding = true)
    saysPlaying(1, 70_000, "buffering"); pass(2, sounding = false)
    saysPlaying(1, 70_000, "paused"); pass(3, sounding = false)
    networkIs(nothing); pass(5, sounding = false)
    networkIs(mobile); pass(20, sounding = false)
    assertTrue(front.playWhenReady || local.isLocalPlaybackRequested)
}
```

- **Difetto 5:** video davanti con `SpotifyVideoMode.setEnabled(true)`, `soloistActive` a vero, `main.idle()`: `front` è Soloist **e** `SpotifyVideoMode.enabled.value` è falso.
- **Difetto 8:** dopo `leavingTheWifi…`, `repeatMode = REPEAT_MODE_ONE`, `local` che ricomincia lo stesso brano da 0: deve partire una richiesta a Soloist.
- **Difetto 4:** contare le chiamate a `createNotification` mentre cambia solo `NetworkWait`: devono aumentare.

## Che cosa ho letto

- **Per intero:** le differenze di `app`, `core` e `soloist` della mia parte.
- **Il codice attorno**, nelle parti che servivano: `PlaybackService`, `SoloistPlayer`, `SoloistQueue`, `SoloistLink`, `SoloistEngine`, `SoloistAudio`, `MediaBrowseTree`, `PhoneWearBridge`, `LibrespotPlayer`, `AudioFocusController`.
- **In parte:** `engine.rs`, `spirc.rs`, `player.rs`, `remote.rs`, e Media3 1.11.1 compilato (sessione e notifiche).
- **Non letti:** `SoloistLog` per intero, il motore C di Soloist (solo la ricerca dei punti utili), il widget, le AirPods. Non ho letto il rapporto dell'altro revisore.

---

**Verifica dell'orchestratore (22/12, 01:3x):** difetti 1, 2, 4, 5 e 8 ricontrollati nel codice e confermati. Tutti i punti, da 1 a 17, rimandati all'autore. Attesa della rete: limite di un'ora scelto dall'orchestratore seguendo il consiglio del revisore, da dire ad Alessio.
