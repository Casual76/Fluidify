# Prove Robolectric e limite inotify

Lavoro del 14 dicembre 2026 sul ramo `t3/fluidify-inotify`, partito da `8b7e8091`
(`t3/fluidify-4`). Nessun dispositivo. Il codice dell'app non cambia: tutto sta nelle
prove di `app` e `wear`.

## Il difetto

Nelle corse complete sulla VM, decine di prove Robolectric cadevano con «User limit of
inotify instances reached» (`ShadowFileObserver`). Le classi colpite cambiavano da una
corsa all'altra e al rilancio passavano. Il limite della VM è
`fs.inotify.max_user_instances=128`, e vale per tutti i processi dell'utente insieme.

## La causa

La diagnosi del giro precedente era giusta a metà. Gli osservatori restano aperti, ma
chiuderli non sarebbe bastato.

- **Robolectric.** `ShadowFileObserver` (Robolectric 4.17, letto dal bytecode) crea un
  `java.nio` `WatchService` già nel costruttore del `FileObserver`. Su Linux ogni
  `WatchService` è un'istanza inotify. Lo shadow non chiude mai quel `WatchService`: né in
  `stopWatching()`, né in `finalize()`. Il thread di sorveglianza del JDK, poi, lo tiene
  vivo. Quindi **ogni `FileObserver` costruito in una prova tiene un'istanza inotify fino
  alla fine della JVM**, anche se poi qualcuno lo ferma.
- **L'app.** `LocalSpotifyAuthority.forContext` ne costruisce due: la cartella sopra le
  credenziali e quella delle credenziali. Ne costruisce un terzo se esiste già
  `reusable/`. Le autorità stanno in una mappa statica che ha come chiave la cartella
  dell'app. Robolectric dà a ogni prova una cartella nuova, quindi ogni prova che avvia la
  vera `SquareApplication` crea un'autorità nuova (`onCreate` → `accountLocalData`): sono
  due istanze in più. Sul Wear, `WatchDownloadAuthority.forContext` fa lo stesso con tre
  osservatori.
- **Il conto.** In un esecutore di prove Gradle le istanze crescono di 2 per ogni classe
  o metodo che avvia l'app. Se due corse vanno in parallelo, insieme a Gradle e ad altri
  worktree, il totale dell'utente arriva a 128. Da lì cade qualunque `FileObserver`, in
  qualunque classe venga dopo. Per questo l'elenco delle classi cambiava a ogni corsa.

Sul telefono non c'è nessuna perdita: l'`Application` vive quanto il processo e i
`FileObserver` sono quelli della piattaforma.

### Il sospetto su Soloist

Viene dalla stessa causa. Il servizio, quando cambia player (per esempio
`PlaybackService.kt:1660-1662`, verso Soloist), mette prima il nuovo player in
`player` e poi chiama `container.wearBridge.attach(...)`. `attach` → `startObserving` →
`app.accountLocalData` → `LocalSpotifyAuthority.forContext` → `FileObserver`. Con il
limite raggiunto il costruttore lancia l'eccezione proprio lì, a metà del passaggio:
`SoloistPlayer` è già davanti, ma il resto non avviene (`restoreTimeline`, `followReverb`,
`soloistLink.onSoloistFront`, la pulizia a tempo). `accountLocalData` è un `by lazy`, quindi
ci riprova e cade di nuovo a ogni accesso. Così
`timedOutCleanupClearsKeepSoundingAndRechecksAnExternalTransfer` può trovare `SoloistPlayer`
dove si aspetta `LibrespotPlayer`, e capita nella stessa classe delle altre cadute inotify.
Senza la perdita, quella strada non lancia più eccezioni. Non ho toccato la prova.

## La correzione

Uno shadow di prova, `QuietFileObserverShadow`, sostituisce quello di Robolectric per
tutte le prove del modulo, tramite `robolectric.properties`:

- `app/src/test/java/dev/lelonio/square/testing/QuietFileObserverShadow.kt` e
  `app/src/test/resources/robolectric.properties`;
- `wear/src/test/java/dev/pampa/fluidify/wear/testing/QuietFileObserverShadow.kt` e
  `wear/src/test/resources/robolectric.properties`.

`startWatching()` e `stopWatching()` non fanno nulla. Il costruttore vero del
`FileObserver` salva solo il percorso e la maschera. Nelle prove, quindi, un
`FileObserver` non apre niente e non manda eventi.

Perché questa strada e non le altre due:

- *Chiudere gli osservatori quando Robolectric smonta l'app* non basta: lo shadow di
  Robolectric non chiude il `WatchService` nemmeno in `stopWatching()`. L'istanza resta
  aperta comunque.
- *Non crearli nelle prove dal codice dell'app* (per esempio con
  `Build.FINGERPRINT == "robolectric"`) vorrebbe dire toccare la produzione. Lo shadow
  ottiene lo stesso effetto senza cambiare una riga dell'app: sul telefono nulla è
  diverso.

Nessuna prova dipendeva dagli eventi dei `FileObserver`. Robolectric li consegna da un
thread suo, in un momento qualunque. Le prove sulle credenziali chiamano direttamente la
reazione (`EngineCredentials.clear`, `invalidate`, il cambio di `kept` nel fixture).
Se in futuro una prova vorrà l'evento, chiamerà `credentialsChanged()` o `capture()`.

## La prova

Le due prove contano le istanze inotify vere del processo, cioè i descrittori
`anon_inode:inotify` in `/proc/self/fd`. Dove `/proc` non c'è, sono saltate.

- `app/src/test/java/dev/lelonio/square/testing/InotifyInstancesTest.kt`: 12 avvii veri
  di `SquareApplication` nella stessa JVM, uno per esecuzione parametrica. Dal secondo
  avvio in poi il numero deve restare uguale al primo.
- `wear/src/test/java/dev/pampa/fluidify/wear/testing/InotifyInstancesTest.kt`: 10
  `WatchDownloadAuthority.forContext` con cartelle diverse e `reusable/` presente. Il
  numero non deve cambiare.

**Sul codice di oggi (`8b7e8091`) sono rosse:**

- app: 11 casi su 12 cadono, «expected:<2> but was:<4>» … «expected:<2> but was:<24>».
  Sono due istanze in più per ogni avvio.
- wear: «inotify instances after 10 authorities expected:<0> but was:<30>».

**Con lo shadow sono verdi.** Restano verdi anche le prove vicine: `LocalSpotifyAuthorityTest`
(12), `TokenStoreTest` (19), `PlaybackServiceReviewTest` (17),
`WatchDownloadAccountBoundaryTest` (10) e `WatchDownloadStoreTest` (10).

## Le corse

Tutte con `gradle-slots`, Java 21, `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`,
`-Pkotlin.daemon.jvmargs=-Xmx4096m --max-workers=2 --no-daemon --no-watch-fs --no-build-cache --continue`,
`bash gradlew.lf`. Durante le corse un campionatore leggeva ogni 3 secondi le istanze
inotify di tutti i processi dell'utente (`/proc/*/fd`), comprese le altre build
dell'host, e ne teneva il picco. Il limite è 128.

Corse finali, una dopo l'altra, sul commit `3a6f1c40`:

| Corsa | Esito | Prove | Picco inotify dell'utente |
|---|---|---|---|
| Con Soloist: `-Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a :app:assembleDebug :wear:assembleDebug :app:checkReleaseManifestComponents :wear-protocol:test :soloist:testDebugUnitTest :core:testDebugUnitTest :wear:testDebugUnitTest :app:testDebugUnitTest` | BUILD SUCCESSFUL, 14 min 49 s | app 2801, wear 204, soloist 274, core 63, wear-protocol 97: 0 cadute | 14 |
| Senza Soloist: `:app:checkReleaseManifestComponents :app:testDebugUnitTest :wear:testDebugUnitTest` | BUILD SUCCESSFUL, 10 min 36 s | app 2801, wear 204: 0 cadute | 21 |

Verifica in parallelo, il caso che prima faceva cadere le prove. Due corse insieme in due
cartelle diverse: questo worktree e una copia temporanea dello stesso commit, poi tolta.

| Corsa | Esito | Prove | Picco inotify dell'utente |
|---|---|---|---|
| Copia: con Soloist, `:soloist:testDebugUnitTest :core:testDebugUnitTest :wear:testDebugUnitTest :app:testDebugUnitTest` | BUILD SUCCESSFUL, 13 min 24 s | app 2801, wear 204, soloist 274, core 63: 0 cadute | 22, con le due corse insieme |
| Worktree: senza Soloist, `:app:testDebugUnitTest --rerun :wear:testDebugUnitTest --rerun` | BUILD SUCCESSFUL, 10 min 36 s | app 2801, wear 204: 0 cadute | (stesso campionamento) |

Le due `:app:testDebugUnitTest` sono andate insieme per circa otto minuti, dalle 22:48
alle 22:56. In nessun risultato XML compare «inotify instances reached».

Prima della correzione bastavano gli avvii di `SquareApplication` di una sola
`:app:testDebugUnitTest` per far crescere di 2 il conto a ogni avvio, finché la JVM
restava viva. Ora, durante le corse complete, il conto dell'utente resta fra 12 e 22, ed
è fatto quasi tutto dagli altri processi dell'host.
