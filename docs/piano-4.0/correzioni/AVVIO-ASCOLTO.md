# Avvio dell'ascolto: il brano a schermo non parte dopo una lunga pausa

Lavoro del 14 dicembre 2026, ramo `t3/fluidify-avvio`, partito da `e2d8882d` di
`t3/fluidify-4`. Corregge il difetto spiegato in
`docs/piano-4.0/ricontrollo-14-12/AVVIO-ASCOLTO.md`.

Non ho usato il telefono. Le prove sono automatiche; quello che va provato a mano è
in fondo.

## In breve, per Alessio

**Cosa vedevi.** L'app resta qualche minuto in pausa, in sottofondo. La riapri e premi
play: il brano a schermo non parte. Premi «avanti»: non parte nemmeno il successivo.
Premi ancora «avanti»: il terzo parte. Tornando indietro, poi, partono anche i primi due.

**Perché.** Dopo un po' di pausa Spotify toglie al telefono il ruolo di «dispositivo
attivo». Il motore (librespot) allora svuota tutto: ferma il player e dimentica la coda.
L'app però non se ne accorgeva e mandava al motore play e «avanti» come se avesse ancora
la coda. Un motore vuoto li butta via senza dire niente. Solo un salto di due brani
ricaricava la coda intera, ed ecco perché partiva il terzo.

**Cosa cambia adesso.**

- **Play dopo una lunga pausa:** riparte il brano a schermo, dal punto in cui l'avevi
  fermato.
- **«Avanti» o «indietro» in pausa:** lo schermo si sposta subito. Quando premi play parte
  il brano scelto, senza saltarne nessuno. Come già per gli altri salti in pausa (C15), non
  si spendono chiavi audio finché non premi play.
- **«Avanti» mentre la musica sta ripartendo:** carica il brano successivo, non quello
  dopo ancora.
- **Se eri tornato indietro in pausa** (il secondo caso nei tuoi registri) parte il brano
  che vedi, dall'inizio. Prima il salto andava perso.
- **Se è un altro dispositivo ad aver preso la musica** (il PC, la TV), il telefono non se
  la riprende da solo. Play e «avanti» premuti sul telefono vanno a quel dispositivo, come
  prima. La musica torna sul telefono solo quando premi play sul telefono e lì non suona
  nient'altro.
- **Con Soloist acceso** vale la stessa regola: se Soloist si riavvia o perde il brano,
  il play successivo gli rimanda la lista intera, dal punto giusto.
- **Registro più chiaro:** la riga `device became inactive` ora dice anche **quale
  dispositivo** ha preso la musica (oppure `none`). Le righe `SquarePlayer: engine …`
  hanno un campo nuovo, `empty=`, che dice se l'app sa che il motore è vuoto.

## Come funziona, in parole semplici

### Il player dell'app (Kotlin)

C'è un segnale nuovo, `engineEmpty`, cioè «il motore non tiene niente».

- **Si accende** quando il motore dice `stopped`.
- **Si spegne** quando il motore dice che sta caricando, suonando o è in pausa su un
  brano.

Mentre il segnale è acceso:

| Cosa premi | Prima | Adesso |
|---|---|---|
| Play | `play` nudo al motore vuoto: silenzio | carico della coda al brano a schermo, dall'ultima posizione |
| «Avanti» o «indietro» in pausa | `next` o `previous` a una coda vuota: perso | salto tenuto fino al play (C15), poi carico del brano scelto |
| «Avanti» o «indietro» mentre vuoi musica | `next` o `previous` a vuoto | carico diretto del brano scelto |
| Salto in pausa già tenuto quando arriva lo `stopped` | buttato | il brano scelto resta a schermo e il play lo carica |

Perché non bastava guardare lo stato del player: Media3 chiama `prepare()` prima di ogni
`play()`, e `prepare()` trasforma IDLE in BUFFERING. Così il controllo «nel motore non
c'è niente» non scattava mai. Il segnale nuovo non dipende da `prepare()`.

Il segnale **non manda niente da solo**. Si usa solo quando premi qualcosa. Per questo un
dispositivo che ti ha preso la musica se la tiene.

### Il motore (Rust)

- Quando Spotify toglie il dispositivo, il motore ora **abbassa `SPIRC_KNOWS`** («il
  dispositivo Connect conosce la coda»). Così smette di mandare comandi a un dispositivo
  vuoto e li manda direttamente al player. È la rete di sicurezza sotto la correzione
  Kotlin.
- Lo abbassa solo se lo scollegamento viene dalla **sessione attuale**. Uno scollegamento
  tardivo di una sessione già sostituita non conta.
- Lo abbassa **non subito** se il player sta ancora suonando, per esempio mentre la musica
  passa a Soloist sullo stesso telefono (`KEEP_SOUNDING`). Lì un `SPIRC_KNOWS` basso farebbe
  «adottare» di nuovo la musica a librespot, una volta al secondo, togliendola a Soloist.
  In quel caso si abbassa allo `stopped` che segue, quando non c'è più niente da adottare.
- La regola sta in un file a parte, `native/src/inactive_rules.rs`, con le sue prove.

### Soloist

Stessa idea in `SoloistQueue`. Se Soloist dice di non avere nessun brano (un processo
nuovo dopo un riavvio, oppure il dispositivo tolto dall'account), la lista dell'app torna
«in attesa»:

- il play successivo la manda intera, al brano a schermo e dal punto in cui si era
  fermata;
- un «avanti» o un «indietro» sposta lo schermo e parte col play, senza `skip_next` o
  `skip_prev` a un Soloist vuoto;
- se nel frattempo Soloist fa partire un brano suo (per esempio da un altro dispositivo),
  vince lui e la lista in attesa si ritira;
- un «avanti» premuto subito dopo aver mandato una lista, prima che Soloist dica cosa
  suona, rimanda la lista intera al brano scelto invece di un `skip_next` che finirebbe su
  quello che Soloist aveva prima.

## Cosa non è cambiato

- **C15** (salti in pausa senza chiavi audio): gli stessi test passano. Il salto tenuto
  si perde ancora se un altro dispositivo fa partire un brano diverso.
- **C16 e C26**: il carico rifiutato segna ancora la coda come «mai vista»
  (`engineQueueStale`); il segnale nuovo è separato.
- **Watchdog** (`watch_load`, `watch_skip`): non toccati.
- **Adozione della coda**: `adopt()` spegne il segnale, perché il motore sta suonando
  quella coda.
- **Un carico normale** preceduto da uno `stopped` non trasforma il salto dopo in un
  carico: appena il motore dice `loading`, il segnale si spegne e «avanti» torna a essere
  un `next` di Spirc.
- Non ho fatto la «rete di sicurezza» facoltativa nel `play()` nativo (sezione 5 della
  ricerca). Notifica, cuffie, orologio e Auto passano tutti dal player Kotlin, quindi la
  correzione Kotlin li copre già.

## File toccati

| File | Cosa |
|---|---|
| `core/src/main/java/dev/lelonio/square/playback/LibrespotPlayer.kt` | Segnale `engineEmpty`: acceso su `stopped`, spento su `loading`, `playing` e `paused`. Usato da play, ripresa dopo una chiamata, salti (`settleSkip`), salto tenuto (`playHeldSkip`, `requestSkipTo`). Azzerato in `adopt()` e `clearForRestart()`. Campo `empty=` nel registro. |
| `native/src/inactive_rules.rs` (nuovo) | Regola pura: quando lo scollegamento del dispositivo vuol dire «non conosce più la coda». |
| `native/src/engine.rs` | Il forwarder degli eventi usa la regola su `SessionDisconnected`, `Stopped` e `Loading`; nuova funzione `forget_spirc_queue`. |
| `native/src/lib.rs` | Registra il modulo nuovo. |
| `native/vendor/librespot-connect/src/spirc.rs` | La riga Info `device became inactive` dice il motivo, i dispositivi cambiati e il dispositivo attivo. |
| `native/vendor/README.md` | Annota la patch del registro. |
| `soloist/src/main/java/dev/lelonio/square/playback/soloist/SoloistQueue.kt` | Lista di nuovo in attesa quando Soloist non ha brani; salti senza `skip_next` e `skip_prev` quando Soloist non tiene la lista. |
| `soloist/src/main/java/dev/lelonio/square/playback/soloist/SoloistPlayer.kt` | Passa a `SoloistQueue` la posizione nota e la tiene ferma a schermo mentre la lista aspetta. |
| `app/src/test/java/dev/lelonio/square/playback/InactiveDeviceResumeTest.kt` (nuovo) | Prove del player. |
| `soloist/src/test/java/dev/lelonio/square/playback/soloist/SoloistQueueTest.kt` | Prove di Soloist. |

Il sottomodulo `engine` non è toccato.

## Le prove

### `InactiveDeviceResumeTest` (Robolectric, stesso banco di `C15PausedSkipTest`)

Ogni play è premuto **come lo preme Media3**: `prepare()` e poi `play()`. Il banco simula
il caso peggiore, quello dei registri: il motore continua a dire «adottato».

| Prova | Cosa controlla |
|---|---|
| `playAfterTheDeviceWentInactiveLoadsTheTrackOnScreenWhereItWasLeft` | Pausa sul brano 0 a 12 s, `stopped`, play: un solo carico, brano 0 a 12 s, nessun play nudo. Lo `stopped` da solo non carica niente. |
| `nextAfterTheDeviceWentInactiveIsHeldAndLoadsTheNextTrack` | «Avanti» in pausa dopo lo `stopped`: niente carico fino al play, poi brano 1. |
| `nextAfterTheDeviceWentInactiveWithTheEngineSayingSoLoadsTheNextTrack` | Lo stesso con il motore che dice «non adottato», come fa ora il nativo. |
| `twoNextsLoadTwoAheadAndNoFurther` | Due volte «avanti»: brano 2, non 3. |
| `nextWhileThePlayIsOnItsWayLoadsTheNextTrackNotTheOneAfter` | Play e subito «avanti», prima che il motore risponda: brano 0 e poi brano 1. |
| `previousAfterTheDeviceWentInactiveLoadsTheTrackBefore` | Pausa sul 2, `stopped`, «indietro», play: brano 1. |
| `aSkipHeldWhilePausedSurvivesTheStop` | Il secondo caso dei registri: motore sul 2, schermo riportato allo 0 in pausa, poi `stopped`. Il play carica lo 0 dall'inizio. |
| `aLoadAfterTheStopTurnsSkipsBackIntoSteps` | Dopo `stopped`, il motore carica e suona di nuovo: «avanti» torna a essere un `next` di Spirc, nessun carico. |
| `anotherDeviceTakingTheMusicIsLeftWithIt` | `stopped` perché il PC ha preso la musica: né lo `stopped` né un `prepare()` caricano qualcosa; play e «avanti» vanno al PC. |

**Le prove colgono davvero il difetto.** Ho rimesso per un momento il vecchio
`LibrespotPlayer.kt` e ho lanciato solo questa classe (corsa `fy-avvio-rosso`): **7 prove
su 9 falliscono**. Sei finiscono senza nessun carico (`but was: []`), cioè il silenzio dei
registri. Quella col motore «non adottato» fa un carico in pausa, alla posizione 1 ms,
invece di partire. Le due che passano anche col codice vecchio sono le guardie: un carico
normale dopo uno `stopped` e l'altro dispositivo che si tiene la musica. Poi ho rimesso la
versione corretta.

### `SoloistQueueTest` (5 prove nuove)

| Prova | Cosa controlla |
|---|---|
| `a list Soloist has lost goes again whole with the next play, from where it was` | Soloist risponde «nessun brano»: niente viene mandato, lo schermo resta sul brano; il play manda la lista intera all'indice e alla posizione giusti, non un `play` nudo. |
| `a step after Soloist lost the list is held and goes as the list at the song chosen` | Avanti di uno, di due, indietro: mai `skip_next` o `skip_prev`; il play manda la lista al brano scelto. |
| `a step on a list sent but not started yet goes as the whole list, not skip_next` | `seek(here + 1)` dà una richiesta intera a `here + 1`. |
| `Soloist starting a song of its own after the loss wins over the held list` | Un brano fatto partire da altri vince sulla lista in attesa. |
| `a state while a song loads is not a loss, and a position past the end starts over` | Uno stato «buffering» senza brano non è una perdita; una posizione oltre la fine del brano riparte da 0. |

### Rust: `native/src/inactive_rules.rs` (5 prove)

`rustc --edition 2021 --test native/src/inactive_rules.rs`, fuori dalla coda, come per
gli altri file `*_rules.rs`: **5 su 5**. Le prove: dispositivo in pausa che viene tolto,
passaggio a Soloist che suona ancora, dispositivo tolto mentre suonava, sessione vecchia
che si chiude in ritardo, carico dopo lo scollegamento.

## Le corse

Tutte dalla coda condivisa, col runner, nel worktree del ramo.

| Corsa | Cosa | Esito |
|---|---|---|
| `fy-avvio-mirata` | `SoloistQueueTest`, `InactiveDeviceResumeTest`, `C15PausedSkipTest`, `C18KeyRefusedTest`, `C26TakeOverLoadTest` | **PASS** in 9 min 12 s. Rispettivamente 14, 9, 9, 4 e 8 prove, nessun fallimento. |
| `fy-avvio-rosso` | Solo `InactiveDeviceResumeTest`, col vecchio `LibrespotPlayer.kt` | **FAIL voluto**: 7 su 9, vedi sopra. |
| `fy-avvio-soloist` | Con Soloist: `-Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a :app:assembleDebug :wear:assembleDebug :app:checkReleaseManifestComponents :wear-protocol:test :soloist:testDebugUnitTest :core:testDebugUnitTest :wear:testDebugUnitTest :app:testDebugUnitTest` | **PASS** in 28 min 44 s. Core Rust ricompilato per le due ABI e i due APK fatti. Prove: app 2688, core 62, soloist 193, wear 203, wear-protocol 97, **nessun fallimento**. |
| `fy-avvio-senza-soloist` | Senza Soloist: `:app:checkReleaseManifestComponents :app:testDebugUnitTest :wear:testDebugUnitTest` | **PASS** in 15 min 42 s. Prove: app 2688, wear 203, **nessun fallimento**. |

Le due prove instabili già note (`AirPodsHostProtocolUiTest.realWriteFailure…` e
`SoloistNetworkTest.rapidOfflineOnline…`) questa volta sono passate: non c'è stato bisogno
di rilanciarle.

Il core Rust ha un solo avviso di `squarecore`, `engine.rs:462` (un commento di
documentazione su `thread_local!`). C'era già prima: il codice nuovo non ne aggiunge.

## Cosa provare sul telefono

### Il caso di Alessio

1. Fai partire una playlist, poi metti in **pausa**.
2. Metti l'app in sottofondo (tasto home) e lascia il telefono fermo, schermo spento,
   per **circa 10 minuti**.
3. Riapri l'app e premi **play**.
   - **Atteso:** riparte il brano a schermo, dal punto in cui l'avevi fermato.
4. Premi **avanti** due volte.
   - **Atteso:** il brano successivo e poi quello dopo, senza saltarne nessuno.
5. Variante: al punto 3, prima di play, premi **avanti** una volta, poi play.
   - **Atteso:** parte il brano successivo a quello di prima, dall'inizio.

La strada dei 10 minuti è quella buona, perché riproduce il caso dei registri: nessun
altro dispositivo, solo Spotify che toglie il telefono. Una scorciatoia col PC (sceglierlo
come dispositivo e poi chiudere Spotify) dà lo stesso `device became inactive`, ma poi
entra in gioco la regola già esistente sull'«ultimo brano dell'account»: il play può far
ripartire il brano lasciato dal PC invece della tua coda. Quello non è un difetto nuovo.

### Il caso «un altro dispositivo ha preso la musica»

1. Telefono in pausa. Dal PC fai partire la musica sul PC.
2. Sul telefono **non** premere niente per un minuto.
   - **Atteso:** il PC continua a suonare, il telefono non se la riprende.
3. Premi play sul telefono mentre il PC suona.
   - **Atteso:** come prima, il comando va al PC.

### Le righe da cercare nel registro

```
findstr /C:"device became inactive" /C:"let go of playback" /C:"holds nothing" /C:"engine stopped" /C:"engine loading" /C:"asks to" /C:"invalid state: Stopped" /C:"no more tracks left" logcat-fluidify.txt
```

- `squarecore: device became inactive: cluster update … active device: <id>` (o `none`):
  dice chi ha preso la musica.
- `squarecore: the connect device let go of playback; it no longer holds the queue`.
- `SquarePlayer: engine stopped … empty=true`.
- Al play: `SquarePlayer: the engine holds nothing: loading the queue at N`, poi
  `engine loading <brano a schermo> … own=true`.
- **Non** devono più comparire, dopo lo `stopped`: `asks to play` seguito dal silenzio,
  `Player::pause called from invalid state: Stopped`, `no more tracks left in queue`.

### Con Soloist davanti

Se Soloist si riavvia mentre è in pausa (per esempio dopo un cambio di qualità), premi
play: deve ripartire il brano a schermo. Il registro di Soloist si vede da «Segnala un
problema».
