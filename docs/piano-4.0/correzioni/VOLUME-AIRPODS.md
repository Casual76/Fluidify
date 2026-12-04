# Il volume che resta basso con gli AirPods

Ramo `t3/fluidify-volume-airpods`, partito da `de96badf`. Corregge i due difetti trovati
dal lavoro sul debito tecnico (`DEBITO.md`, sezioni 4.1 e 4.2). Tocca un solo file di
codice, `app/src/main/java/dev/lelonio/square/playback/PlaybackAirPodsMediaBridge.kt`, più
le prove.

## In breve

| # | Cosa vedevi | Esito |
|---|---|---|
| 4.1 | Con un file locale o un video: parli, il volume si abbassa, sposti il punto del brano, smetti di parlare e il volume **resta basso** | **Corretto** |
| 4.2 | Premi play una seconda volta nell'attimo in cui Fluidify sta già riprendendo da solo: alla fine della conversazione il volume resta basso | **Corretto** (caso raro) |

Con lo streaming di Spotify (librespot) non cambia niente: la regola nuova vale solo per il
player di file locali e video (Exo) e per Soloist, che usano la stessa uscita.

## Come funziona, in parole semplici

Quando parli, Fluidify abbassa il volume del telefono e si ricorda che quel volume basso è
«suo». A fine conversazione lo rialza, ma solo se è sicuro di due cose:

1. che nel frattempo **tu non abbia cambiato il volume a mano** (se lo hai fatto, rispetta
   il tuo);
2. che la musica stia ancora uscendo **dagli stessi AirPods** (se ora esce dall'altoparlante
   o da altre cuffie, non tocca niente: il volume di un'altra uscita non è affar suo).

Per il punto 2 Fluidify tiene una «prova» che l'audio va agli AirPods. Il difetto era nella
prova.

### 4.1 — Spostarsi nel brano

- **Perché succedeva.** La prova conteneva il numero della «traccia audio» del player (il
  canale che Android usa per mandare il suono alle cuffie). Il player di file e video, a
  ogni spostamento nel brano, butta via la traccia audio e ne crea una nuova: il numero
  cambia (nella prova da 2 a 3 e poi a 4). Fluidify scambiava questo per «la musica è
  andata su un'altra uscita» e smetteva di considerare suo il volume basso.
- **La correzione.** Per il player di file e video, la prova ora segue **il dispositivo**
  (gli AirPods, riconosciuti dal loro numero di dispositivo e dal loro indirizzo) e non il
  numero della traccia. Una traccia nuova dello stesso player sugli stessi AirPods continua
  la prova; una traccia nuova che va altrove la interrompe, come prima.
- **Cosa resta uguale.** Spostarsi nel brano toglie comunque a Fluidify il diritto di
  mettere in pausa o riprendere da solo (era già così: è un tuo comando). Toglie solo
  quello, non il volume.

### 4.2 — Secondo play troppo presto

- **Perché succedeva.** Quando Fluidify riprende la musica, per una frazione di secondo il
  player dice «sto suonando» ma la traccia audio non è ancora ripartita. Fluidify lo sa e
  tiene buona la prova per quel momento, al massimo 2 secondi. Se però in quell'attimo premi
  play tu, il tuo comando cancellava anche questa attesa: la prova cadeva e con lei il
  volume.
- **La correzione.** Il tuo comando toglie a Fluidify la ripresa (giusto: hai deciso tu), ma
  la prova resta buona fino alla stessa scadenza di 2 secondi. Se entro quel tempo l'audio
  riparte sugli stessi AirPods, a fine conversazione il volume torna su. Se non riparte,
  allo scadere Fluidify ricontrolla e lascia perdere, come prima.

## Le righe cambiate

Tutte in `PlaybackAirPodsMediaBridge.kt`.

| Dove | Cosa | Perché |
|---|---|---|
| `AirPodsRouteEvidence` (la prova) | Nuova opzione `sameDeviceAcrossTracks`, spenta di base | Accesa, la prova sopravvive a una traccia nuova se questa non dice ancora dove va o va allo stesso dispositivo. Spenta (librespot), tutto come prima. |
| `AirPodsRouteEvidence.sameRenderer` | Confronta il dispositivo, e il numero della traccia solo con l'opzione spenta | È il cuore della correzione 4.1. |
| `AirPodsRouteEvidence.read` | Il nome della rotta usa il numero della **prima** traccia che ha provato quel dispositivo | Così il nome non cambia quando la traccia è rifatta, e il coordinatore vede la stessa uscita. Con l'opzione spenta il numero è sempre quello attuale: nome identico a prima. |
| `PlaybackAirPodsProvider.exoRoute` | Vero solo per il player di file e video (e Soloist) | Decide dove vale la regola nuova. librespot ha la sua uscita (`AudioOutput`) e resta com'era. |
| `lastRouteGeneration` e la riga dopo `lastRouteId` | Se cambia la traccia ma non la rotta, toglie pausa e ripresa, non il volume | Per pausa e ripresa resta tutto come prima (prima le toglieva il cambio di rotta). |
| `routeHoldDeadline`, `routeHoldTimeout`, `routeHeld()` | La «tenuta» della correzione 4.2 | Tiene buona la prova fino alla scadenza della nostra ripresa; allo scadere fa ricontrollare. |
| `manualTransport()` | Se c'era una nostra ripresa in attesa, apre la tenuta | Il comando arriva qui sia dalla notifica e dall'orologio sia dal player stesso. |
| `rendererPlaying` in `read` | Considera anche la tenuta | Stessa regola che già valeva durante la nostra ripresa. |

Il coordinatore delle automazioni (`AirPodsAutomationCoordinator`) e il resto del sistema
AirPods non sono stati toccati.

## Le prove

In `ExoResumeAuthorityRuntimeTest` (player vero, uscita audio simulata sul PC):

- **`manualIntent…` aggiornata.** Prima diceva «non rialzato» per il secondo play troppo
  presto e per lo spostamento a musica ripartita; ora per entrambi si aspetta il volume di
  nuovo a 10. Cambio di account, di uscita, permesso tolto e volume del player toccato
  restano «non rialzato».
- **Nuova: spostarsi con il solo abbassamento** (senza pausa), sia per i file locali sia per
  il video: la traccia audio viene davvero rifatta, la rotta resta la stessa, il volume torna
  a 10.
- **Nuova, non deve rialzare: volume cambiato a mano.** Mentre è basso lo porti a 7, poi ti
  sposti nel brano: a fine conversazione resta 7.
- **Nuova, non deve rialzare: uscita cambiata davvero.** Dopo lo spostamento la traccia
  nuova va all'altoparlante, oppure agli stessi AirPods ricollegati (nuovo numero di
  dispositivo), oppure all'altoparlante e poi di nuovo agli AirPods: il volume resta a 4 e
  Fluidify non scrive niente.
- **Nuova, non deve rialzare: secondo play e audio fermo oltre la scadenza.** La prova regge
  finché la ripresa può ancora partire, poi cade e il volume resta a 4.

In `PlaybackAirPodsMediaBridgeTest` due prove della sola «prova di rotta»: con l'opzione
accesa la prova attraversa una traccia nuova sullo stesso dispositivo, con l'opzione spenta
(librespot) no, esattamente come prima; e non attraversa mai un altro dispositivo, un audio
fermo mentre il player dice «sto suonando», o cuffie scollegate.

### La corsa

Il 4 dicembre 2026, dalla coda condivisa, con `-Pfluidify.coreAbis=arm64-v8a`.

| Corsa | Esito | Cosa |
|---|---|---|
| `fy-volume-airpods` | PASS (383 s, 0 s di coda) | Tutte le prove AirPods del telefono (`dev.lelonio.square.airpods.*`, comprese `I02TransportVolumeCoordinatorTest` e le prove di librespot `LocalResumeAuthorityRuntimeTest`) più le sei classi AirPods del player: **883 prove in 100 classi, 0 rosse**. `ExoResumeAuthorityRuntimeTest` ora ha 10 prove, `PlaybackAirPodsMediaBridgeTest` 22. |

Non ho rifatto la corsa di tutte le prove dell'app né provato niente su un telefono.

## La prova sul telefono

Serve: il telefono con Fluidify di questo ramo, gli AirPods, la conversazione che abbassa il
volume accesa (Impostazioni AirPods), un file locale lungo, un video. Circa **20 minuti**.

Prima di ogni prova metti il volume a un livello facile da riconoscere, per esempio a metà.

1. **File locale, spostamento (4.1)** — 3 minuti.
   Fai partire il file con gli AirPods in testa. Parla: il volume scende. Mentre parli,
   sposta il punto del brano (barra o +10 secondi). Smetti di parlare e aspetta qualche
   secondo. **Atteso:** il volume torna dov'era. Ripeti due volte.
2. **Video, spostamento (4.1)** — 3 minuti. Come il punto 1, con un video.
3. **Volume cambiato a mano** — 3 minuti. Come il punto 1, ma mentre il volume è basso
   cambialo con i tasti del telefono, poi spostati nel brano. **Atteso:** a fine
   conversazione resta dove l'hai messo tu.
4. **Uscita cambiata** — 4 minuti. Come il punto 1, ma mentre parli e il volume è basso
   apri la scelta dell'uscita audio (nel pannello del volume o nella notifica) e scegli
   l'altoparlante del telefono, tenendo gli AirPods in testa; poi spostati nel brano e
   smetti di parlare. **Atteso:** Fluidify non cambia il volume dell'altoparlante. Alla fine
   rimetti l'uscita sugli AirPods.
5. **Secondo play (4.2)** — 3 minuti. Con la pausa automatica (togli un auricolare, la musica
   si ferma), rimettilo e, appena senti che la musica sta per ripartire, premi play sulla
   notifica. Poi parla e smetti. **Atteso:** il volume torna su. È difficile prenderlo
   nell'attimo giusto: se non ci riesci non è un problema, la prova al PC lo copre.
6. **Controllo librespot** — 4 minuti. Ripeti i punti 1 e 3 con un brano di Spotify in
   streaming. **Atteso:** tutto come nella versione di prima. Se nella versione di prima il
   volume tornava su dopo uno spostamento, torna su anche ora; se restava basso, resta basso
   (vedi la domanda qui sotto).

Se qualcosa non va come atteso, segna il numero del punto e cosa hai visto.

## Domande per Alessio

1. **Spotify in streaming (librespot).** Con librespot lo spostamento nel brano non rifà la
   traccia audio, quindi il difetto 4.1 non dovrebbe esserci. Il caso 4.2 (secondo play
   nell'attimo della ripresa) invece potrebbe esistere anche lì: non l'ho cambiato perché mi
   è stato chiesto di lasciare librespot com'è. Se nel punto 6 vedi il volume restare basso,
   vuoi che lo estenda anche a librespot?
2. **Soloist.** Usa la stessa uscita del player di file e video, quindi riceve la stessa
   correzione. Mi sembra giusto; se preferisci tenerlo fuori basta una riga.
