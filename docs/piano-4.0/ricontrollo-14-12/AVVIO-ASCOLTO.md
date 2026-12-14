# Avvio dell'ascolto: «il brano e quello dopo non partono, il terzo sì»

Ricerca in sola lettura del 14/12/2026 sul ramo `t3/fluidify-4`, con i registri veri del
telefono di Alessio (app firmata `2.1.0-beta.7`, uid 10595,
`Documents/Fluidify-prove/log-14-12/`). Dai registri cito solo righe tecniche. Gli id dei
brani sono accorciati.

## 1. Riassunto

Il difetto è **riprodotto due volte nei registri** e il codice lo spiega riga per riga.
Il quadro «1 e 2 non partono, il 3 sì, tornando indietro tutto va» viene da una
catena di tre anelli:

1. **Spotify rende inattivo il dispositivo Connect di librespot mentre l'app è in pausa.**
   Il nostro spirc allora svuota tutto: ferma il player, cancella il contesto e mette lo
   stato a `Stopped` (`spirc.rs:1416-1426`, `1729-1765`). Arriva all'app come
   `engine stopped`.
2. **L'app continua a credere che il dispositivo conosca la coda.** Nessuno abbassa
   `SPIRC_KNOWS` quando il dispositivo diventa inattivo, quindi `is_adopted()` resta vero
   (`engine.rs:267`, `2364`). Il lato Kotlin ha poi una seconda maschera:
   `handlePrepare` trasforma lo stato IDLE in BUFFERING senza caricare nulla
   (`LibrespotPlayer.kt:1494-1500`). Media3 chiama `prepare()` prima di ogni `play()` su
   un player IDLE: l'ho verificato nel bytecode di Media3 1.11.1,
   `MediaSessionImpl.handleMediaControllerPlayRequestInternal` →
   `Util.handlePlayButtonAction`. Così il controllo «nel motore non c'è niente, ripassa
   la coda» di `handleSetPlayWhenReady` (`LibrespotPlayer.kt:1569`) non scatta mai.
3. **Play e «avanti di uno» sono comandi relativi, e uno spirc vuoto li scarta in
   silenzio.**
   - Il play diventa `spirc.play()`, che su `Stopped` fa `_ => return` (`spirc.rs:2000`).
   - Il primo «avanti» diventa `spirc.next()`, che risponde «no more tracks left in
     queue» (`spirc.rs:2214`).
   - Il watchdog del salto non parte, perché il brano corrente risulta vuoto
     (`engine.rs:2783`).
   - Il secondo «avanti» è a **due** passi da dove il motore crede di essere. Per questo
     prende l'altro ramo di `settleSkip`, il carico dell'intera coda
     (`LibrespotPlayer.kt:1473`, nel registro `own=true`), e la musica parte.
   - Da lì spirc ha di nuovo la coda, quindi «indietro» funziona.

Chiudere e riaprire l'app da zero funziona perché si riparte da un motore nuovo: la coda
salvata viene caricata per intero.

**Correzione principale** (sezione 5): quando arriva `stopped`, il lato Kotlin deve
segnare che il motore non tiene nulla. Allora play e salti diventano un carico della
coda all'indice giusto. Nel nativo `SPIRC_KNOWS` va abbassato quando il dispositivo
diventa inattivo. Soloist ha la stessa forma di rischio, e la sezione 5 dà la correzione
gemella.

## 2. Ipotesi, in ordine di probabilità

### H1. Il dispositivo inattivo lascia uno stato «adottato» falso. **Confermata da registri e codice**

**Prima riproduzione (15:21–15:22), riga per riga:**

| ora | riga | cosa succede nel codice |
|---|---|---|
| 15:21:41.632 | `spirc: device became inactive` | `handle_cluster_update`: l'account dice che il dispositivo attivo è un altro o nessuno (`spirc.rs:1416`). |
| 15:21:41.764 | `couldn't load context info … context is not available` | `handle_disconnect` ha svuotato `context_resolver` e messo `play_status = Stopped` (`spirc.rs:1730-1732`). |
| 15:21:41.846 | `SquarePlayer: engine stopped …09RrI1uA… (queue 11/50, engine 11, … own=false)` | `KEEP_SOUNDING` è falso, quindi parte `handle_stop` → `player.stop()` (`spirc.rs:1423-1425`). In Kotlin: `playbackState = IDLE` (`LibrespotPlayer.kt:2549-2557`). `SPIRC_KNOWS` resta **vero**. |
| 15:22:30.052 | `engine: this device asks to play` | Media3: `prepare()` (IDLE→BUFFERING, `:1494`) e poi `play()` → `:1569` falso → `engine("play")` (`:1573`) → `transport` → `is_adopted()` vero → `spirc.activate` (accettato in silenzio) → `spirc.play()` → `handle_play` su `Stopped` → **niente** (`spirc.rs:2000`). |
| 15:22:39.280 | `Player::pause called from invalid state: Stopped` | Prova che il player è vuoto. |
| 15:22:40.884 | `asks to next` → `advancing … (playing=false, status=Stopped)` → `no more tracks left in queue` | `settleSkip`: `offline` è falso perché lo stato adottato è falso, e la distanza è 12 = 11+1, quindi `NativeBridge.next()` (`:1457-1460`). `watch_skip` esce subito: `before` è vuoto perché `Stopped` ha cancellato `CURRENT_URI` (`engine.rs:1535-1540`, `2783`). **Il brano 12 si perde.** |
| 15:22:41.323 | `engine cluster … (queue 13/50, engine 11, skipPending=true)` | Secondo «avanti»: 13 non è più 11±1, quindi si va nel ramo `else -> pushQueue` (`:1473`). |
| 15:22:41.695 | `engine loading …6S3Y6VBU… (queue 13/50, engine 11, … own=true)` → `loaded in 658 ms (… key 42 ms …)` → `engine playing` | Il carico dell'intera coda funziona anche con lo spirc «vuoto». **Il 13 suona.** |

`own=true` non è un ripiego pensato per questo caso. È solo il ramo «salto lungo» di
`settleSkip`: per questo l'indice risulta avanzato di due.

**Seconda riproduzione (15:31–15:32):** l'app resta in pausa in sottofondo dalle 15:22:48.

- **15:31:17.** Di nuovo `device became inactive` → `engine stopped …6S3Y6VBU… (queue 11/50,
  engine 13, skipPending=true)`. Il motore era sul 13, mentre lo schermo era tornato sull'11
  con un salto in pausa (C15). `stopped` butta via il salto tenuto (`dropDeferredSkip`,
  `:2551`).
- **15:32:10.** `asks to play`, poi nessun carico.
- **15:32:15.** `invalid state: Stopped`.

È lo stesso meccanismo. Qui `playHeldSkip` non può salvare la situazione, perché il salto
tenuto è già stato buttato.

**Perché spiega tutto il quadro:**
- 1 non parte: play nudo.
- 2 non parte: next relativo.
- 3 parte: salto lungo, quindi carico della coda.
- Indietro funziona: spirc ora ha il contesto.
- «Ogni tanto»: serve una pausa abbastanza lunga perché Spotify tolga il dispositivo
  attivo (8 min 29 s nel secondo caso).
- «Riaprendo da zero va»: motore nuovo e coda ricaricata.
- Watchdog fermi: `watch_load` sorveglia solo i carichi e `watch_skip` esce col brano
  vuoto.

### H2. Che cosa rende inattivo il dispositivo. **Probabile, da verificare: è l'innesco, non il difetto**

Il difetto H1 scatta per qualunque causa di inattività. Le cause plausibili sono due:

- **a. Spotify toglie l'attività a un dispositivo in pausa da tempo.** È il secondo caso:
  nessun avvio di Soloist intorno alle 15:31.
- **b. L'avvio di Soloist prende il dispositivo Connect.**
  - Nel primo caso il processo di Soloist parte alle 15:21:17 e alle 15:21:49: sono le
    due righe `libsqlaunch.so --type=crashpad-handler`. L'inattività arriva alle 15:21:41,
    in mezzo.
  - Con la coda in pausa, «Soloist subito» la prende subito in pausa
    (`PlaybackService.kt:1103-1125`, `RIPRODUZIONE.md` § «Soloist che subentra subito»).
  - Se Soloist si attiva sull'account, librespot riceve `became inactive`. Poi, se il
    tentativo cade, per esempio perché il processo riparte, librespot torna davanti ma
    vuoto.
  - Questo collegherebbe anche il sintomo della guida, «collega il telefono» con il
    telefono già collegato: il dispositivo Soloist compare e sparisce dall'account.

Il SIGSEGV di `crashpad-handler` avviene nel linker, durante la rilocazione di
`libsqc.so`, nel processo che raccoglie i crash. È un processo figlio e non il player.
Da solo, con ogni probabilità, toglie solo i rapporti di crash di Soloist. Va però
guardato a parte: due avvii in 32 secondi indicano un **riavvio** di Soloist, e un
riavvio perde la sua coda (`SoloistLink.kt:171`).

### H3. Soloist davanti: stessa forma di rischio. **Possibile, non provata dai registri**

Nella finestra del difetto, in questo registro, suonava **librespot** (`SquarePlayer`,
`squarecore`) anche con Soloist acceso. È probabile che il «succede anche con Soloist»
di Alessio fosse questo stesso caso: Soloist acceso, ma non davanti.

Il codice di Soloist ha comunque la stessa struttura:
- Play senza lista in attesa: manda `play` nudo (`SoloistQueue.kt:187-192`).
- Salto di uno: manda `skip_next` o `skip_prev` (`SoloistQueue.kt:228-229`).
- Solo un salto più lungo manda la lista intera (`SoloistQueue.kt:230-233`).

Se il processo Soloist riparte in pausa (riavvio per qualità o build, crash) o se
Spotify lo rende inattivo, `SoloistQueue` conserva `list`, `listIndex` e `current`.
Play e skip vanno allora a un Soloist che non ha la coda.

C'è una differenza: `seek` non sposta `listIndex` nei rami ±1. Quindi premere «avanti»
più volte resta `skip_next`. Il «terzo parte» si avrebbe solo con un salto lungo, per
esempio toccando un brano della coda. Il quadro esatto è quindi meno naturale con
Soloist davanti. Per confermarlo serve il registro di Soloist, che non sta in logcat:
si vede da «Segnala un problema».

### H4. Chiavi audio rifiutate. **Esclusa**

Nessuna riga `audio key refused`, `holding off` o `error audio key`. Il brano che parte
prende la chiave in 42 ms. Un rifiuto, poi, darebbe un carico fallito o un
`unavailable`, non un silenzio senza carichi.

### H5. Precaricamento, «non suonabile», `unavailable`. **Esclusa**

Per l'11 e il 12 non c'è nessun `engine loading` e nessun `unavailable`: il motore non ci
ha mai provato. La regola su `unavailable` (`:2649-2652`) non entra in gioco.

## 3. Commit passati sullo stesso terreno

Nessuno di questi tocca il caso «dispositivo inattivo»: per questo Alessio credeva di
averlo già sistemato.

| commit | cosa ha sistemato | perché non basta qui |
|---|---|---|
| `2bf55957` (5/9), `fe9fa24e` (5/10) | Player che sopravvive alla sessione, adozione, watchdog `watch_load` e `watch_skip` | Sorvegliano un dispositivo **morto** (task finito, `device_lost`), non uno **vivo ma inattivo**. `watch_skip` esce col brano vuoto. |
| `ec6d56bc` C26 (4/12) | «Un caricamento rifiutato segna la coda come mai vista, così il play dopo la ripassa al motore invece di suonare il brano di prima» (`LibrespotPlayer.kt:182-186`) | Stessa idea e stesso flag (`engineQueueStale`), ma solo per un carico **rifiutato**. Lo `stopped` del dispositivo reso inattivo non segna niente. |
| `d2322083` (5/8), `wantPlay` e I04 | «Il brano toccato restava selezionato e muto» (commento a `:1195-1207`) | Riguarda l'ordine fra il carico e il play al tocco, non un motore svuotato. |
| `24c12e9a` e `02fe35ae` C15, `11332a51` | Salti in pausa senza chiavi, salto tenuto fino al play | Nel secondo caso il salto tenuto c'era, ma `stopped` lo butta. Il play diventa nudo. |
| `f8f1396b` C17, `cee39fc1` C16, `5567e9bb` C18 | Chiavi perse con la sessione, chiavi ricordate, rifiuti veri | Fuori causa (H4). |
| `a5ef251c`, `38fb39ad` | Coda che si muoveva da sola, salti rapidi (`settleSkip`) | Hanno creato la regola «un passo = next o previous, di più = carico»: è l'anello 3. |
| `b313ae2b` S8 | Soloist conserva la coda quando il **socket** si ricollega | Non quando il **processo** riparte (H3). |

## 4. Cosa cercare nei registri

### Filtri da usare subito

```
adb logcat --uid=10595 -v threadtime -s SquarePlayer:V squarecore:V PlaybackService:V RemoteConnect:V libc:V DEBUG:V MediaController:V
```

Per passare il file già salvato:

```
findstr /C:"device became inactive" /C:"asks to" /C:"engine stopped" /C:"engine loading" /C:"invalid state: Stopped" /C:"no more tracks left" /C:"going straight to the player" /C:"did not move off" /C:"did not start the track" /C:"adopting" /C:"will be ignored while Not Active" /C:"connect device stopped" /C:"libsqlaunch" logcat-fluidify.txt
```

### Righe per ipotesi

| ipotesi | conferma | smentisce |
|---|---|---|
| **H1** | `device became inactive` → `engine stopped … own=false`. Poi `asks to play` **senza** un `engine loading` entro 1 s, poi `Player::pause called from invalid state: Stopped`, oppure `asks to next` → `no more tracks left in queue`. Nessuna riga `going straight to the player`: è la prova che `is_adopted()` era vero. | Dopo `stopped`, il primo play produce `engine loading … own=true` all'indice dello schermo. |
| **H1 dopo la correzione** | Dopo `stopped`, il play dà `engine loading <brano dello schermo> (queue N, engine N, … own=true)`. «Avanti» dà `loading` di N+1, mai `asks to next` su uno spirc vuoto. | Ricompare `asks to play` seguito dal silenzio. |
| **H2a** | `device became inactive` dopo minuti di `engine paused`, senza avvii di Soloist vicini. | — |
| **H2b** | `libsqlaunch.so` o righe `PlaybackService` sul tentativo Soloist (`could not install the Soloist queue`) nei 30 s prima di `device became inactive`. Nel registro di Soloist: accesso o attivazione del suo dispositivo. | Inattività senza nessun Soloist in giro. |
| **H3** | Nessuna riga `SquarePlayer` o `squarecore` durante il silenzio, cioè Soloist davanti. Nel registro di Soloist: riavvio del processo, poi `play` o `skip_next` senza brano. | Righe `SquarePlayer` durante il silenzio: il motore era librespot. |
| **H4** | `audio key refused`, `holding off`, `error audio key` | Assenti. |

### Livelli di log

- Il core Rust ha il livello **fisso a Info** nel codice (`native/src/lib.rs:41`, `:49`).
  Con `setprop log.tag` non si alza, perché il filtro è dentro il processo. La riga utile
  che oggi manca è il `debug!` di `spirc.rs:1411`: «cluster update: … active device: …»,
  che dice **chi** ha preso il dispositivo (H2). Serve una build nuova. Per le prove basta
  alzare a Debug solo il modulo `librespot_connect::spirc`.
- Senza ricompilare restano tre strade:
  1. `adb shell dumpsys media_session` durante il silenzio: uno stato BUFFERING fermo
     conferma l'anello 2.
  2. L'elenco dei dispositivi su un altro client Spotify, nel momento in cui il telefono
     risulta inattivo: chi è attivo?
  3. Il registro di Soloist, da «Segnala un problema».
- Le righe `SquarePlayer: engine cluster`, che arrivano già ogni 15 s circa, bastano per
  vedere `queue`, `engine`, `skipPending` e `own` prima e dopo.

## 5. Correzione probabile

### Dove l'app deve accorgersene

1. **Kotlin, il punto decisivo.** Nel ramo `"stopped"` di `publishEventState`
   (`LibrespotPlayer.kt:2549`) va segnato che il motore non tiene nulla. Un flag nuovo,
   per esempio `engineEmpty = true`, si azzera su `"loading"` e `"playing"` di un brano
   della coda (`:2460-2491`).
   - Non basta guardare `playbackState`, perché `handlePrepare` lo riscrive. Si può anche
     riusare `engineQueueStale`, che C26 usa già con lo stesso significato. Però uno
     `stopped` che arriva in mezzo a un carico lo lascerebbe acceso, e il salto dopo
     diventerebbe un carico invece di un `next`. Un flag separato è più pulito.
2. **Nativo, a complemento.** Nel forwarder (`engine.rs` vicino a `:1535`) va gestito
   `PlayerEvent::SessionDisconnected`, che `handle_disconnect` emette
   (`spirc.rs:1753`), con `SPIRC_KNOWS.store(false)`.
   - Così `is_adopted()` dice il vero. Kotlin vede `offline` e in `settleSkip` ripassa la
     coda (`:1444`). Il nativo smette di mandare comandi a uno spirc vuoto (`transport`,
     `engine.rs:2740`).
   - Da solo **non** basta per il play, perché il player è fermo. Per questo serve anche
     il punto 1.

### Come riprendere al brano giusto, senza saltare indici

Con il flag acceso:

- **Play.** `handleSetPlayWhenReady` tratta il flag come `engineQueueStale` (`:1569`) e
  fa `pushQueue(positionMs)`.
  - L'indice è `queue.currentIndex`, cioè il brano a schermo. Nel primo caso è l'11,
    nel secondo l'11 dopo il salto all'indietro.
  - La posizione è l'ultima nota, quindi riprende da dove era in pausa. Lo `stopped`
    non riscrive `positionMs`, e per un salto tenuto vale già 0.
- **Avanti o indietro.** In `settleSkip` i rami ±1 (`:1457`, `:1465`) richiedono
  `!engineEmpty`. Altrimenti si va in `pushQueue` all'indice di destinazione: avanti
  dall'11 carica il 12, non il 13.
- **Rete di sicurezza nel nativo** (facoltativa, protegge notifica, cuffie, orologio e
  Auto anche senza Kotlin):
  - In `play()` (`engine.rs:2916`): se il player non ha brano (`current_uri()` vuoto) e
    `QUEUE` contiene l'ultimo brano noto, si fa `local_load` di quel brano all'ultima
    posizione invece di un play nudo.
  - In `next()` e `previous()` con `before` vuoto: `local_load` di indice ±1 calcolato
    sull'ultimo brano noto, invece di lasciare `watch_skip` fermo.
- **Alternativa più invasiva, da non fare per prima.** Toccare la patch di
  `handle_cluster_update` (`spirc.rs:1416-1426`) perché in pausa non svuoti contesto e
  player. Cambia il comportamento verso l'account: un dispositivo inattivo che conserva
  la coda. Va pesata con chi cura `native/vendor`.

### Soloist (H3), la correzione gemella

- In `SoloistQueue.onEvent`: quando Soloist dice di non avere brano
  (`TrackChanged(item = null)`, `PlaybackState` senza `item`, oppure un processo nuovo
  dopo `restart`) e l'app ha ancora `list`, si rimette la lista in attesa
  (`pending = ultima posizione`). Il play dopo manda allora una richiesta intera
  (`flush`, `:205-214`) all'indice `listIndex`.
- In `seek` (`:216`): i rami `skip_next` e `skip_prev` solo se Soloist tiene davvero la
  nostra lista (`current?.uri == uriOf(list[listIndex])`). Altrimenti una richiesta intera
  all'indice di destinazione.
- Il punto per accorgersene c'è già: `SoloistEngine.refreshAfterReconnect`
  (`SoloistEngine.kt:1000`) e il percorso `restart`.

### Prove automatiche

1. **Kotlin, Robolectric**: `app/src/test/.../playback/InactiveDeviceResumeTest.kt`,
   con lo stesso `Rig` di `C15PausedSkipTest`. La chiamata va fatta **come Media3**:
   `player.prepare(); player.play()`. I test di oggi chiamano solo `play()`, per questo
   non l'hanno mai visto.
   - Caso 1: `pausedOnFirst()`, `emit("stopped", 0)`, `prepare()`, `play()`.
     - Atteso: `loads == [Load(0, true, 12_000)]` e `playCommands == 0`.
     - Oggi: nessun carico e `playCommands == 1`.
   - Caso 2: come il caso 1, con `adopted = true`, poi `seekToNextMediaItem()`.
     - Atteso: `Load(1, true, 0)`. Oggi: nessun carico, perché `NativeBridge.next` va
       nel vuoto.
   - Caso 3 (seconda riproduzione): pausa sul 2, salto in pausa allo 0, `stopped` del 2,
     `prepare()` e `play()`. Atteso: `Load(0, true, 0)`.
   - Caso 4, la guardia: uno `stopped` seguito da `loading` e `playing` dello stesso
     brano (un carico normale) **non** deve trasformare il `next` successivo in un
     carico.
2. **Soloist**: in `SoloistQueueTest`, una lista impostata e suonata, poi un evento
   «nessun brano» come dopo un riavvio. Atteso: `setPlayWhenReady(true)` restituisce un
   `SoloistCommand.Play` con la lista all'indice giusto, non `Socket(play)`. `seek(here + 1)`
   restituisce un `Play` a `here + 1`, non `skip_next`.
3. **Nativo, se si fa il punto 2**: una prova del forwarder che, dato
   `SessionDisconnected`, porti `is_adopted()` a falso. Va fatta con le prove esistenti
   di `native/tests` o con una funzione pura estratta.
4. **Sul telefono**: in pausa per 10 minuti con lo schermo spento, poi play e due volte
   «avanti». Oppure, più in fretta, si attiva e poi si lascia un altro dispositivo
   dall'app Spotify del computer. Righe attese: quelle della colonna «H1 dopo la
   correzione».
