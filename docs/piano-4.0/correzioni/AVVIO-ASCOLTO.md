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

## Correzioni dopo la revisione

Lavoro del 14 dicembre 2026, sera, sullo stesso ramo, partito da `d0d17557`. Risponde alla
revisione indipendente `docs/piano-4.0/revisioni/AVVIO-ASCOLTO/NEON.md` (ramo
`t3/fluidify-4`), che diceva **«non pronto»**. Niente telefono: solo prove automatiche.

Prima ho scritto le prove che mancavano e le ho lanciate sul codice di `d0d17557`: falliscono
tutte quelle che dovevano fallire (corsa `fy-avvio-rev-rosso` e prova Rust «rossa», sotto).
Poi ho corretto.

### In breve, per Alessio

- **Il telefono non ruba più la musica.** Se un altro dispositivo (il PC, la TV) ha preso la
  musica e il motore è vuoto, play, «avanti», «indietro» e la fine di una chiamata non la
  riportano sul telefono. Vale anche nel secondo prima che l'app mostri il PC, e
  sull'orologio, che il PC non lo mostra mai. Il tasto torna su play e lo schermo passa al PC.
  La musica torna sul telefono solo se scegli un brano sul telefono.
- **Soloist non ruba più la musica dopo una chiamata.** Se durante la chiamata il PC prende
  la musica, a fine chiamata Soloist non la riprende.
- **Passaggio a Soloist, riuscito o no:** il motore non resta più convinto di avere la coda
  quando non ce l'ha. Prima, dopo una prova di Soloist andata male, «avanti» poteva dire
  «nessun altro brano» e il play dopo una pausa restare muto.
- **Posizioni:** il brano dopo un «avanti» parte dall'inizio (prima a volte da 1 ms). A fine
  coda, play fa ripartire l'ultimo brano dall'inizio, non dall'ultimo secondo. Con Soloist la
  barra resta dove la musica si era fermata anche quando Soloist si riavvia.
- **Il primo tocco al risveglio non va più perso** se lo stop arriva un istante prima del
  play.

### Punto per punto

| # | Gravità | Punto della revisione | Esito | Cosa e perché |
|---|---|---|---|---|
| 1 | grave | I percorsi `engineEmpty` caricano la coda suonando senza guardare se un altro dispositivo è attivo | **fatto**, con una differenza | Un solo controllo, `musicElsewhere()`, prima di ogni carico verso un motore vuoto: `handleSetPlayWhenReady` (prima di chiedere il focus), `focus.onResume`, `playHeldSkip`, `settleSkip` e il nuovo stop «in ritardo» (punto 10). Se un altro dispositivo è attivo: nessun carico, `refreshRemoteState()`, tasto su play, focus restituito, salto tenuto lasciato tenuto. Differenza: **Soloist sullo stesso telefono non conta come «altro dispositivo»** (`RemoteConnect.soloistActive`), perché un play a librespot mentre Soloist ha l'account è il servizio che torna a librespot, e bloccarlo darebbe silenzio. In modalità offline manuale non c'è account da rubare, quindi il controllo risponde no. Il carico con presa di possesso resta solo in `handleSetMediaItems`. |
| 2 | grave | `SPIRC_KNOWS` resta acceso durante il passaggio a Soloist | **fatto diversamente** | `LetGo` chiude il let-go anche su `Paused` quando `KEEP_SOUNDING` è spento. Per la prova fallita, `set_keep_sounding(false)` **non** abbassa `SPIRC_KNOWS` da sé: manda un evento marcato attraverso il player (`emit_session_client_changed_event` con `client_id` `fluidify:keep-sounding-off`), e il forwarder decide quando lo riceve. Così arriva dopo gli eventi di ogni comando già mandato. Nel passaggio riuscito l'app mette in pausa librespot e subito dopo spegne `KEEP_SOUNDING`. Abbassato subito, un `PositionChanged` ancora in coda avrebbe fatto adottare un player «che suona» e ripreso l'account a Soloist. Con la prova fallita, librespot suona ancora: `SPIRC_KNOWS` scende e l'adozione di ogni secondo ridà la coda al dispositivo. L'evento marcato non arriva né all'app né a Spirc. |
| 3 | grave | Soloist non abbandona il focus quando perde il brano | **fatto** | Nuovo `SoloistFocus.abandon()`: di base chiama `release()`, che nel controller dell'app è `abandonFocus()`. Così `SoloistLink` non cambia. `SoloistPlayer` lo chiama a ogni perdita (`SoloistQueue.losses`): il «riprendi» lasciato dalla chiamata sparisce. |
| 4 | medio | Partenza a 1 ms (`C.TIME_UNSET` rimesso da `handleSeek`) | **fatto** | `handleSeek` non riscrive più la posizione dopo `requestSkipTo`. `coerceAtLeast(0)` su tutti i `pushQueue` di `settleSkip` e su quello di `handleSetPlayWhenReady`. In `settleSkip` il ramo `engineEmpty` viene prima di `offline`: un motore vuoto è quasi sempre anche «offline». |
| 5 | medio | `pending` resta acceso dopo l'abbassamento; `on_track` solo su `Loading` | **fatto diversamente** | `pending = stessa sessione && (keep_sounding \|\| playing)`, come proposto. Una disconnessione di un'altra sessione non tocca più un `pending` in corso. Il «brano caricato» si legge da `PlayRequestIdChanged`, che ogni carico manda, anche precaricato, e da `Loading`, non da `Playing`/`Paused`. Motivo: `Paused` deve **chiudere** il let-go (punto 2), non cancellarlo. E un `Playing`/`Paused` dello stesso brano non dice niente di nuovo al dispositivo. |
| 6 | medio | A fine coda il play riparte dall'ultimo secondo | **fatto**, con un altro segnale | Nuovo `trackEnded`: acceso da `end_of_track` del brano a schermo, spento da `loading`, `playing` e `paused`. Lo `stopped` che segue porta la posizione a 0. Ho preferito questo a «stop vicino alla durata»: una pausa negli ultimi secondi resta una posizione vera. Vale anche offline, dove la fine coda è `ENDED` e non uno stop. |
| 7 | medio | `SoloistPlayer`: il secondo evento di perdita azzera la barra | **fatto** | Finché la lista è tenuta (`heldAfterLoss`), ogni evento riporta la posizione a quella tenuta. |
| 8 | medio | `SoloistQueue.lost()`: `requested` e Smart Shuffle | **fatto** | `lost()` mette `requested = false` e `smartShuffle = false`. In più, le opzioni di un `PlaybackState` si leggono prima della perdita, quindi lo stesso evento non riaccende Smart Shuffle. Inoltre `shown()` mostra la lista tenuta anche se un'opzione successiva lo riaccende: si vede la lista che il play manderà. |
| 9 | minore | Salto tenuto su motore vuoto con `deferredHeldUri` sul brano vecchio | **fatto** | `deferredHeldUri = null` quando il motore è vuoto: qualunque brano parta, anche lo stesso trasferito dal PC, vince sul salto tenuto. |
| 10 | minore | Uno `stopped` arrivato un istante prima del play lascia lo stato incoerente | **fatto** (prima opzione) | Se lo stop è più vecchio del play e l'ascoltatore vuole musica: si ricarica subito la coda al brano a schermo. Non si ricarica se c'è già un carico in viaggio o il motore deve ancora arrivare. Se la musica è su un altro dispositivo: niente carico, `IDLE`, `wantPlay = false`, focus restituito. |
| 11 | minore | Test che non provano quello che dichiarano | **fatto** | Vedi «Le prove nuove». |

### Le prove nuove

**`InactiveDeviceResumeTest`** (da 9 a 17 prove). Sei prove di prima ora girano **due volte**:
- con il motore che dice «adottato» (il caso dei registri);
- con «non adottato» (quello che dice ora il nativo dopo il let-go).

Le prove nuove:

| Prova | Cosa controlla |
|---|---|
| `aPlayWithAnotherDeviceActiveTakesNothingBeforeItIsShown` | PC attivo, **nessuna `showRemote`**: play (come Media3) non carica niente, tasto su play, stato dell'account richiesto. |
| `aHeldSkipWithAnotherDeviceActiveTakesNothing` | Lo stesso con un salto tenuto: il play non lo manda e lo schermo resta sul brano scelto. |
| `aSkipWithAnotherDeviceTakingTheMusicMeanwhileTakesNothing` | Play partito, il PC prende la musica, «avanti»: nessun secondo carico. |
| `aStopJustBeforeThePlayLoadsTheTrackOnScreen` | Stop ricevuto prima del play e gestito dopo: la coda parte al brano a schermo, a 12 s. |
| `theEndOfACallTakesNothingFromAnotherDevice` | Lo stesso stop con il PC attivo, poi una chiamata (`focus.onResume`): niente carico. |
| `playAfterTheEndOfTheQueueStartsTheLastSongOver` | Fine coda: play riparte dall'ultimo brano a 0, non a 59 s. |
| `aPauseAfterTheEndWasAnnouncedKeepsItsPlace` | Guardia: pausa dopo un `end_of_track` anticipato (dissolvenza): la posizione resta. |
| `aTransferOfTheOldSongWinsOverASkipHeldOnAnEmptyEngine` | Il PC ridà al telefono proprio il brano vecchio: lo schermo lo segue, il salto tenuto cede. |

`anotherDeviceTakingTheMusicIsLeftWithIt` ora ha una coda remota di **due** brani e verifica che
«avanti» esista davvero (`hasNextMediaItem`). Con un brano solo Media3 non chiamava nemmeno il
player.

**`SoloistLostListPlayerTest`** (nuovo, 2 prove). È il vero `SoloistPlayer`, con il banco di
`SoloistReconnectPlayerTest` (motore Soloist vero su processo e socket finti) e il controller
del focus collegato come in `SoloistLink`:
- `theSecondWordOfALossKeepsThePlaceAndPlaySendsTheListFromIt`: in pausa a 1:35, Soloist si
  riavvia (`track_changed` vuoto, poi `playback_state` idle a 0). La barra resta a 1:35, e
  `prepare(); play()` manda la lista intera al secondo brano da 95 s.
- `theEndOfACallDoesNotTakeTheMusicBackFromAPcThatTookIt`: chiamata, il PC prende la musica,
  la chiamata finisce. Nessuna lista mandata di nuovo.

**`SoloistQueueTest`** (2 prove nuove): una lista impostata dopo una perdita in riproduzione
aspetta il play; con Smart Shuffle la lista tenuta si vede ed è quella che il play manda.

**Rust, `native/src/inactive_rules.rs`** (9 prove, riscritte). Il forwarder ora non decide
niente da sé. Dà un nome a ogni evento del player (`Heard`, uno a uno con `PlayerEvent`) e
chiama `LetGo::heard`. Le prove sono la **prova del forwarder**: rigiocano gli eventi
nell'ordine in cui il player li manda, con uno `SPIRC_KNOWS` simulato:
- dispositivo in pausa tolto, abbassato una volta sola;
- tolto mentre suona;
- passaggio a Soloist riuscito (pausa, poi fine del passaggio, nei due ordini);
- passaggio fallito con librespot che suona ancora;
- brano precaricato (senza `Loading`) dopo il let-go;
- brano caricato;
- sessione vecchia che chiude in ritardo;
- nessun let-go.

La traduzione da `PlayerEvent` a `Heard` resta in `engine.rs`. Lì `cargo test` non gira per
il core Android (vedi `docs/piano-4.0/square/LIBRERIA.md`), ma `cargo ndk check` e le due ABI
della corsa con Soloist la compilano.

### Le corse

| Corsa | Cosa | Esito |
|---|---|---|
| Rust «rosso» | Le 9 prove nuove contro la logica del forwarder di `d0d17557` (che guardava solo `SessionDisconnected`, `Loading` e `Stopped`), riscritta in termini di `heard` in una copia fuori dal ramo | **FAIL voluto**: 6 su 9. Sono le prove sul passaggio a Soloist (riuscito, fallito, pausa dopo), il doppio abbassamento, il brano precaricato e la sessione vecchia. |
| Rust | `rustc --edition 2021 --test native/src/inactive_rules.rs`, fuori dalla coda | **PASS**, 9 su 9 |
| `cargo ndk -t arm64-v8a -P 26 check --release --offline` | Compilazione di `engine.rs` con il forwarder nuovo, fuori da Gradle | **PASS**. `squarecore` ha un solo avviso, quello già noto sul commento di `thread_local!` (ora `engine.rs:485`). |
| `fy-avvio-rev-rosso` | Le tre classi di prova nuove o cambiate, sul codice di `d0d17557` | **FAIL voluto** in 3 min 33 s: `InactiveDeviceResumeTest` 8 su 17, `SoloistLostListPlayerTest` 2 su 2, `SoloistQueueTest` 2 su 16. Falliscono le 12 prove che coprono i difetti; passano le guardie. |
| `fy-avvio-rev-mirata` | 24 classi del lettore e di Soloist in `:app` (C15, C18, C26, I04, I05, I06, AirPods, offline manuale, servizio…) più tutto `:soloist` | **PASS** in 59 s: 41 classi, 392 prove, nessun fallimento |
| `fy-avvio-rev-con-soloist` | Con Soloist: `-Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a :app:assembleDebug :wear:assembleDebug :app:checkReleaseManifestComponents :wear-protocol:test :soloist:testDebugUnitTest :core:testDebugUnitTest :wear:testDebugUnitTest :app:testDebugUnitTest` | **PASS** in 19 min 8 s, picco 11.349 MB. Core Rust ricompilato per le due ABI (solo l'avviso già noto), due APK fatti, manifest D7 a posto. Prove: app 2.698 (352 classi), core 62, soloist 195, wear 203, wear-protocol 97: **3.255, nessun fallimento né salto**. Rispetto a `fy-avvio-soloist`: +10 in app e +2 in soloist, cioè le prove nuove. |
| `fy-avvio-rev-senza-soloist` | Senza Soloist: `:app:checkReleaseManifestComponents :app:testDebugUnitTest :wear:testDebugUnitTest` | **FAIL d'ambiente** in 7 min 17 s: il disco della VM era pieno (`No space left on device`, 938 MB liberi su 465 GB) e Gradle non riusciva a scrivere i risultati. Il manifest D7 era già passato. Ho liberato solo spazio mio e rigenerabile: la cartella del controllo cargo nello scratchpad e `native/target` di questo worktree, 1,7 GB. |
| `fy-avvio-rev-senza-soloist-2` | La stessa | **FAIL d'ambiente** in 10 min 50 s: app 2.698 prove, 7 rosse; wear 203, tutte verdi. Le 7 sono tutte in `SaltoLibrarySearchSortTest` (6) e `L10SearchPagingUiTest` (1), con la stessa causa: `User limit of inotify instances reached or too many open files`. È il limite di 128 istanze `inotify` della VM, condiviso da tutte le build, che `ShadowFileObserver` di Robolectric non ottiene. Sono prove di interfaccia che non toccano il lettore e nella corsa con Soloist, con lo stesso codice, erano passate. |
| `fy-avvio-rev-senza-rilancio` | Le due classi colpite, senza Soloist | **PASS** in 29 s: 7 su 7 |

Senza Soloist il risultato è quindi questo:
- **app**: 2.698 prove, 352 classi. 2.691 sono passate nella corsa completa, le altre 7 nel
  rilancio.
- **wear**: 203 prove, tutte verdi.
- **manifest D7**: passato.

Nessun fallimento viene dal codice di questo ramo.

### File toccati in questo giro

| File | Cosa |
|---|---|
| `core/.../playback/LibrespotPlayer.kt` | `musicElsewhere()` e `leaveTheMusicElsewhere()` davanti a ogni carico verso un motore vuoto; `emptiedUnderAPlay()` per lo stop più vecchio del play; `trackEnded`; `loadIntoEmptyEngine()`; posizioni mai sotto 0 e niente `C.TIME_UNSET` dopo `requestSkipTo`; `deferredHeldUri` nullo su motore vuoto; nuovo parametro `soloistPlaysHere` (con valore predefinito, nessun chiamante cambia). |
| `native/src/inactive_rules.rs` | `Heard` e `LetGo::heard`: le regole del punto 2 e del punto 5, con la prova del forwarder. |
| `native/src/engine.rs` | Il forwarder dà un nome agli eventi e chiama `LetGo::heard`; `set_keep_sounding(false)` manda l'evento marcato attraverso il player. |
| `soloist/.../SoloistQueue.kt` | `lost()`: `requested`, Smart Shuffle, `losses`; opzioni lette prima della perdita; `shown()` con la lista tenuta. |
| `soloist/.../SoloistPlayer.kt` | `SoloistFocus.abandon()`; focus restituito e posizione tenuta a ogni evento di perdita. |
| `app/src/test/.../InactiveDeviceResumeTest.kt`, `SoloistLostListPlayerTest.kt` (nuovo), `soloist/src/test/.../SoloistQueueTest.kt` | Le prove sopra. |

Il sottomodulo `engine`, `SoloistLink.kt`, `PlaybackService.kt` e `native/vendor/` non sono
toccati.

La parte «Il motore (Rust)» più sopra va letta così, dopo questo giro: con `KEEP_SOUNDING`
acceso `SPIRC_KNOWS` non scende subito. Scende al primo di questi eventi:
- lo `Stopped`;
- un `Paused` a passaggio finito;
- la fine del passaggio stesso.

Non scende più due volte per lo stesso let-go, e un brano caricato dopo, anche precaricato, lo
annulla.

### Cosa provare sul telefono, in più

1. **Il PC prende la musica, il telefono non la ruba.** Telefono in pausa. Dal PC fai partire
   la musica sul PC. Subito, prima che l'app mostri il PC, premi play dalle cuffie o dalla
   notifica.
   - **Atteso:** il PC continua, il telefono resta muto e poco dopo mostra il PC.
2. **Chiamata con Soloist.** Con Soloist che suona, ricevi una chiamata breve. Durante la
   chiamata fai partire la musica dal PC. Chiudi la chiamata.
   - **Atteso:** il PC continua, Soloist non riparte.
3. **Fine coda.** Ascolta l'ultimo brano di una playlist fino in fondo, senza ripetizione,
   poi premi play.
   - **Atteso:** l'ultimo brano riparte dall'inizio e suona tutto.
4. **Passaggio a Soloist che non riesce.** Se capita che Soloist non parta e la musica resti
   su librespot, premi «avanti» e poi pausa e play.
   - **Atteso:** il brano successivo parte, e il play dopo la pausa suona.
   - Nel registro: `the connect device let go of playback` subito dopo la fine del passaggio.

Righe nuove da cercare: `the engine holds nothing and another device has the music: leaving
it there` (un comando lasciato al PC) e `the engine holds nothing: loading the queue at N`.

## Correzioni dopo il ricontrollo

Lavoro del 14 dicembre 2026, sera, sulla VM, ramo `t3/fluidify-avvio-3` partito da `9d7d9208`
e pubblicato anche come `t3/fluidify-avvio`. Risponde al ricontrollo
`docs/piano-4.0/revisioni/AVVIO-ASCOLTO/NEON-2.md` (ramo `t3/fluidify-4`), che diceva **«pronto
con ritocchi»**: 5 difetti medi e 3 minori. Niente telefono, solo prove automatiche.

Come nei giri prima, ho scritto le prove nuove e le ho lanciate sul codice di `9d7d9208` prima di
correggere (corse «rosse» più sotto).

### In breve, per Alessio

- **Soloist e il PC.** Per capire se la musica è su un altro dispositivo, il telefono ora guarda
  *chi* ha la musica in quell'istante, e lo confronta con Soloist. Prima guardava quello che lo
  schermo aveva disegnato l'ultima volta, che arriva con un attimo di ritardo. In quell'attimo un
  play dalle cuffie poteva rubare la musica al PC che l'aveva appena presa a Soloist, oppure lasciare
  muto il telefono quando a suonare era Soloist.
- **Ultimo brano dell'account.** Se sullo schermo c'è il brano lasciato da un altro dispositivo e
  premi play, il telefono non ci carica più sopra la sua vecchia coda.
- **Soloist che perde il brano.** Il tasto torna su play anche quando Soloist dice solo «nessun
  brano». Se poi Soloist riparte da solo, chiede di nuovo il focus audio: si ferma per le chiamate e
  quando stacchi le cuffie.
- **Soloist e il PC, nel secondo e mezzo del cambio.** Un play in quella finestra non rimanda la
  lista a Soloist se il PC ha preso la musica.
- **Passaggi a Soloist ravvicinati, riconnessioni, rete che salta.** Il motore non si confonde più su
  chi tiene la coda. Questo lo provano adesso test sul motore vero, non su una copia finta.
- **Offline, fine coda.** Se a coda finita sposti la barra e premi play, riparte dal punto scelto,
  non da 0:00.

### Punto per punto

| # | Gravità | Punto del ricontrollo | Esito | Cosa e perché |
|---|---|---|---|---|
| 1 | medio | `musicElsewhere()` legge lo stato differito `RemoteConnect.soloistActive` | **fatto** | Il motore dice anche **quale** dispositivo ha la musica: `engine::elsewhere_device()`, dalla stessa lettura del cluster e sotto lo stesso lucchetto di `elsewhere_active()`, che ora ne è solo il `.is_some()`. Arriva in Kotlin come `NativeBridge.playbackElsewhereDevice`. `musicElsewhere()` lo confronta con l'id di Soloist (`RemoteConnect.soloistDevice`, un'identità e non uno stato disegnato) con la funzione pura `RemoteConnect.isAnotherDevice`. La cucitura `soloistPlaysHere` non c'è più. Ho preferito restituire l'id invece di passare a Rust l'id di Soloist: il confronto è uguale, ma così si prova in Kotlin senza motore. |
| 2 | medio | `emptiedUnderAPlay()` con `standby` o riproduzione remota | **fatto** | Esce subito con `isRemotePlayback \|\| standby != null`. In quei casi il play non era per questa coda: è il brano dell'account preso qui (`resumeAccount`) o un comando all'altro dispositivo. |
| 3 | medio | `lost()` lascia `status` e `wanted`; `apply()` lascia `playingShown` | **fatto** | `lost()` azzera `wanted` e porta `status` a `idle`. `apply()`, a ogni perdita, oltre ad abbandonare il focus mette `playingShown = false`. Così il brano che Soloist fa ripartire dopo passa da `followFocus()` e chiede il focus (`echoPlays`). |
| 4 | medio | `KeepSoundingOff` durante una seconda prova; `adopt_now()` con `KEEP_SOUNDING` | **fatto** | `Heard::KeepSoundingOff` vale solo con `KEEP_SOUNDING` spento. L'adozione del forwarder passa da `inactive_rules::adopts(connected, knows, keep_sounding)`. Inoltre `adopt_now()` stessa rifiuta con `KEEP_SOUNDING` acceso: la chiamano anche `install_device` (dopo una riconnessione) e `play()`, e durante un passaggio a Soloist nessuno dei tre deve attivare il dispositivo di librespot. |
| 5 | medio | `LetGo`: `Loading` dai retry, stesso id, reconnect | **fatto**, con tutte e due le strade | `Heard::Loading` tolto: lo manda anche `reload_track`. `PlayRequestIdChanged` porta l'id, e `LetGo` ricorda l'ultimo: lo stesso id (seek durante il caricamento) non annulla niente. Il `pending` ora è la generazione del dispositivo (`DEVICE_GENERATION`) che ha lasciato: si chiude solo se il dispositivo è ancora quello. In più, `SessionConnected` della sessione corrente (Spirc `handle_activate`) annulla il `pending`. La generazione copre anche la pausa che arriva prima dell'attivazione del dispositivo nuovo. |
| 6 | minore | Prove: `focus.onResume` mai eseguito; `trackEnded`; offline `STATE_ENDED` | **fatto** | Nuova coppia di prove dove `onResume` gira davvero: play in viaggio verso un motore vuoto, chiamata, fine chiamata. Senza altri dispositivi la fine della chiamata carica la coda; col PC no. `trackEnded = false` in `handleSeek`, `requestSkipTo`, `handleSetMediaItems`, `restore` e `adopt`. Due prove offline su `STATE_ENDED`. |
| 7 | minore | Soloist: `flush()` nei 1,5 s prima che il servizio tolga Soloist | **fatto** | `SoloistPlayer` riceve `musicElsewhere`. `SoloistLink` gli passa `RemoteConnect::anotherDeviceNow`, cioè la stessa lettura viva del punto 1. Con una lista tenuta dopo una perdita (`heldAfterLoss`) e un altro dispositivo attivo, il play non manda niente e non prende il focus. Il controllo viene prima del focus. |
| 8 | — | Prove native vere | **fatto** | `native/src/let_go_tests.rs`: 6 prove sul motore vero (`engine::start_host`, la stessa strada di `manual_offline_tests.rs`), col suo `Player` e il suo forwarder. Vedi sotto. |

### Le prove native vere (punto 8)

Si potevano fare, e la nota del giro prima («`cargo test` non gira per il core Android») non era
giusta: sull'host della VM `cargo test --lib` compila e fa girare tutto `squarecore`, comprese le
prove di `manual_offline_tests.rs` che accendono il motore intero. Prima di questo giro erano 46 su
46.

`native/src/let_go_tests.rs` usa la stessa strada: `engine::start_host` in modalità offline
manuale, un tono sintetico cifrato come unico brano, il `Player` vero e il forwarder vero, che è
quello che decide quando scende `SPIRC_KNOWS`. Senza rete non c'è uno Spirc. Per questo
`engine::host_device` (solo `#[cfg(test)]`) imposta a mano quello che lascerebbe Spirc: il
dispositivo che tiene la coda, la sua connessione e il suo cambio dopo una riconnessione. Gli eventi
di sessione passano dal player come li manda Spirc (`emit_session_disconnected_event`,
`emit_session_connected_event`). Una barriera (`ShuffleChanged` attraverso il player, poi fuori
dalla pompa) dice quando il forwarder ha letto tutto. Sono `#[test]` normali e non
`#[tokio::test]`, perché il motore crea il suo runtime, come sul telefono, e uno non si avvia dentro
un altro.

| Prova | Cosa fa il player vero |
|---|---|
| `a_reload_of_the_same_track_during_a_move_to_soloist_keeps_the_let_go` | Il brano è dichiarato di 60 s ma ne dura 1,2: il flusso «finisce presto» e il player lo rimette su da solo (`reload_track`, `Loading` con lo stesso id). La fine del passaggio abbassa comunque `SPIRC_KNOWS`. |
| `a_seek_while_the_track_reloads_keeps_the_let_go` | Seek mentre il brano si ricarica: il player manda `PlayRequestIdChanged` **con lo stesso id** (la prova lo verifica). Il let-go resta. |
| `a_new_load_after_the_let_go_ends_it` | Guardia: un carico vero (id nuovo) chiude il let-go. |
| `a_let_go_of_a_replaced_device_does_not_settle_on_the_new_one` | Let-go mentre suona, riconnessione con dispositivo nuovo che si attiva (`SessionConnected`), pausa: `SPIRC_KNOWS` resta su. |
| `a_let_go_of_a_replaced_device_does_not_settle_before_the_new_one_is_active` | Lo stesso, con la pausa prima dell'attivazione. |
| `the_end_of_one_move_read_during_the_next_settles_nothing` | Due prove di Soloist ravvicinate. L'uscita audio tiene fermo il thread del player, così la fine della prima e l'inizio della seconda gli arrivano insieme. `SPIRC_KNOWS` resta su, `adopt_now()` rifiuta, e la fine della seconda chiude. |

In più, in `remote.rs`, `the_device_elsewhere_is_named` prova il nome del dispositivo letto dal
cluster. Sul motore di prova non si può: `device_id()` passa dal permesso di rete, negato offline.
`inactive_rules.rs` passa da 9 a 13 prove: stesso id, fine di un passaggio letta durante il
successivo, dispositivo sostituito, `adopts`.

**Rosso sul codice di `9d7d9208`:** 5 su 6 prove di `let_go_tests` falliscono, ognuna
sull'asserzione centrale del suo caso. Passa solo la guardia del carico nuovo. Ripetute 5 volte
dopo la correzione: sempre verdi, circa 7 s a corsa.

### Le prove Kotlin nuove

**`InactiveDeviceResumeTest`** (da 17 a 25 prove). Il banco ha due cuciture nuove, come in
produzione: il dispositivo che il motore nomina (`elsewhereDevice`) e l'id di Soloist
(`soloistDevice`).

| Prova | Punto | Cosa controlla |
|---|---|---|
| `aPlayWithSoloistOnTheAccountLoadsTheQueue` | 1 | La lettura viva dice Soloist, lo schermo è in ritardo: il play carica la coda (librespot torna al posto di Soloist). Prima: silenzio. |
| `aPlayRightAfterThePcTookTheMusicFromSoloistTakesNothing` | 1 | La lettura viva dice PC, lo schermo dice ancora Soloist: niente carico, tasto su play, stato dell'account richiesto. Prima: il PC perdeva la musica. |
| `aStopJustBeforeAPlayOfTheAccountsLastTrackLoadsNothing` | 2 | Brano dell'account a schermo, stop vecchio gestito dopo il play: la vecchia coda non viene caricata sopra. |
| `aStopJustBeforeAPlayWithAnotherDeviceShownLoadsNothing` | 2 | Lo stesso con il PC mostrato quando arriva lo stop. |
| `theEndOfACallOnAnEmptyEngineTakesNothingFromAnotherDevice` | 6 | Play in viaggio verso un motore vuoto, chiamata, il PC prende la musica, fine chiamata: `focus.onResume` gira e non carica niente che suoni. |
| `theEndOfACallOnAnEmptyEngineLoadsTheQueue` | 6 | Guardia: la stessa chiamata senza PC carica la coda suonando. Dimostra che `onResume` gira davvero. |
| `aSeekAfterTheEndOfTheQueueOfflinePlaysFromThere` | 6 | Offline, fine coda (`STATE_ENDED`), barra a 0:30, play: parte da 0:30. Prima: da 0:00. |
| `playAfterTheEndOfTheQueueOfflineStartsTheLastSongOver` | 6 | Guardia: senza seek l'ultimo brano riparte da 0. |

La vecchia `theEndOfACallTakesNothingFromAnotherDevice` resta: copre lo stop arrivato prima del
play.

**`SoloistLostListPlayerTest`** (da 2 a 4 prove, `SoloistPlayer` vero con il controller del focus
dell'app):
- `aLossWithNoIdleShowsPlayAndTheNextSongAsksForTheFocus` (punto 3): `track_changed` vuoto senza
  idle, il tasto torna su play e il focus viene restituito. Se poi Soloist fa ripartire un brano,
  il focus viene chiesto di nuovo.
- `aPlayAfterALossWithAnotherDeviceActiveSendsNothing` (punto 7): lista tenuta dopo la perdita, PC
  attivo. Il play non manda niente e non prende il focus. Senza PC la lista parte.

**`SoloistQueueTest`** (2 prove nuove, punto 3): perdita senza idle dopo uno stato «playing», e
subito dopo un play non ancora confermato. In entrambi i casi il tasto torna su play.

**`SoloistDeviceTest`** (`:core`, 1 prova nuova, punto 1): `RemoteConnect.isAnotherDevice`.

### Le corse

Le corse Gradle passano tutte da `gradle-slots`: Java 21,
`JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`, `-Pkotlin.daemon.jvmargs=-Xmx4096m`,
`--max-workers=2`, `--no-daemon --no-watch-fs --no-build-cache --continue`, `bash gradlew.lf`. Prima
delle due corse complete ho tolto i risultati XML della corsa precedente. Log e XML sono sulla VM in
`build/avvio3/`, cartella non tracciata.

| Corsa | Cosa | Esito |
|---|---|---|
| Rust «rosso» | `cargo test --lib let_go_tests` sul forwarder di `9d7d9208` (solo gli agganci di prova aggiunti) | **FAIL voluto**: 5 su 6. Passa solo la guardia del carico nuovo. |
| `fy-avvio3-rosso` | `InactiveDeviceResumeTest`, `SoloistLostListPlayerTest`, `SoloistQueueTest` sulla logica di `9d7d9208`, con le sole cuciture nuove aggiunte e ancora inutilizzate. In più, solo per questa corsa, la guardia di `focus.onResume` tolta apposta | **FAIL voluto** in 2 min 29 s: 10 prove rosse su 47. In `:app` 8 su 29: i casi dei punti 1, 2, 3, 6 e 7. In `:soloist` 2 su 18: il punto 3. Ognuna cade sull'asserzione del suo difetto (per esempio `Load(2, true, 0)` invece di 30 s, oppure «no list sent over the PC» con la lista mandata). Senza la guardia, la nuova `theEndOfACallOnAnEmptyEngineTakesNothingFromAnotherDevice` cade. La vecchia `theEndOfACallTakesNothingFromAnotherDevice` passa lo stesso, come diceva il ricontrollo. |
| Rust | `cargo test --lib` sull'host, fuori dalla coda | **PASS**: 57 su 57 (erano 46: +6 `let_go_tests`, +4 `inactive_rules`, +1 `remote`). `let_go_tests` e `manual_offline_tests` ripetute 5 volte: sempre 14 su 14. `rustc --test native/src/inactive_rules.rs`: 13 su 13. |
| `cargo ndk -t arm64-v8a -P 26 check --release --offline` | Compilazione Android del nativo, fuori da Gradle | **PASS**. `squarecore` ha solo l'avviso già noto (`engine.rs:485`, un commento su `thread_local!`). |
| `fy-avvio3-mirata` | Tutto `dev.lelonio.square.playback.*` di `:app`, tutto `:soloist`, `SoloistDeviceTest` | **PASS** in 84 s: `:app` 44 classi e 308 prove, `:soloist` 17 e 197, `:core` 1 e 5. Nessun fallimento. |
| `fy-avvio3-con-soloist` | Con Soloist: `-Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a :app:assembleDebug :wear:assembleDebug :app:checkReleaseManifestComponents :wear-protocol:test :soloist:testDebugUnitTest :core:testDebugUnitTest :wear:testDebugUnitTest :app:testDebugUnitTest` | **FAIL d'ambiente** in 16 min 18 s, picco 10.695 MB. Core Rust ricompilato per le due ABI (solo l'avviso già noto), due APK fatti, manifest D7 a posto. Prove: app 2.708 (352 classi), core 63, soloist 197, wear 203, wear-protocol 97, cioè **3.268**. 7 rosse, tutte in `SaltoLibrarySearchSortTest` (6) e `L10SearchPagingUiTest` (1), tutte con `User limit of inotify instances reached or too many open files`. È il limite `inotify` della VM, lo stesso del giro prima. Sono prove d'interfaccia che non toccano il lettore. Rispetto a `fy-avvio-rev-con-soloist` (3.255) ci sono +13 prove, cioè le nuove: +10 in app, +1 in core, +2 in soloist. |
| `fy-avvio3-con-soloist-rilancio` | Le due classi colpite, con Soloist | **PASS** in 35 s: 7 su 7 |
| `fy-avvio3-senza-soloist` | Senza Soloist: `:app:checkReleaseManifestComponents :app:testDebugUnitTest :wear:testDebugUnitTest` | **PASS** in 11 min 30 s, picco 7.902 MB. Prove: app 2.708 (352 classi), wear 203 (40 classi), **nessun fallimento né salto**. Manifest D7 passato. Questa volta il limite `inotify` non è scattato. |

Con Soloist il risultato è quindi questo:
- **app**: 2.708 prove, 352 classi. 2.701 sono passate nella corsa completa, le altre 7 nel rilancio.
- **core**: 63 prove.
- **soloist**: 197 prove.
- **wear**: 203 prove.
- **wear-protocol**: 97 prove.

Senza Soloist è tutto verde nella corsa completa. Nessun fallimento viene dal codice di questo ramo.

### File toccati in questo giro

| File | Cosa |
|---|---|
| `native/src/inactive_rules.rs` | `Heard` senza `Loading`, con `SessionConnected` e l'id di `PlayRequestIdChanged`. `Now` (passaggio a Soloist, suono, generazione del dispositivo). `LetGo` ricorda il dispositivo che ha lasciato e l'ultimo id. `KeepSoundingOff` vale solo a passaggio finito. `adopts()`. Le prove passano da 9 a 13. |
| `native/src/engine.rs` | Il forwarder nomina gli eventi nuovi e passa `Now`. L'adozione del forwarder passa da `adopts()`, e `adopt_now()` rifiuta durante un passaggio a Soloist. Nuovo `elsewhere_device()`, che serve anche `elsewhere_active()`. Agganci di prova `host_device` (solo `#[cfg(test)]`). |
| `native/src/remote.rs` | `elsewhere_device()` e `named_elsewhere()`, dalla stessa lettura del cluster di `elsewhere_active()`. Una prova. |
| `native/src/ffi.rs`, `core/.../nativecore/NativeBridge.kt` | `nativePlaybackElsewhereDevice` / `playbackElsewhereDevice`. |
| `native/src/let_go_tests.rs` (nuovo), `native/src/lib.rs`, `native/src/manual_offline_tests.rs` | Le prove sul motore vero. Il modulo è registrato solo per i test. Il lucchetto `SOURCE_TEST` è condiviso: `pub(crate)`, nessun'altra modifica. |
| `core/.../data/RemoteConnect.kt` | `isAnotherDevice()` (pura) e `anotherDeviceNow()`. |
| `core/.../playback/LibrespotPlayer.kt` | `musicElsewhere()` sulla lettura viva. Cuciture `elsewhereDevice` e `soloistDevice` al posto di `soloistPlaysHere`. `emptiedUnderAPlay()` esce con `standby` o remoto. `trackEnded` azzerato nei cinque punti. |
| `soloist/.../SoloistQueue.kt` | `lost()` azzera `wanted` e porta `status` a `idle`. |
| `soloist/.../SoloistPlayer.kt` | `playingShown = false` a ogni perdita. Nuovo `musicElsewhere`, chiesto prima di rimandare una lista persa. |
| `app/.../playback/SoloistLink.kt` | Una riga: passa `RemoteConnect::anotherDeviceNow` al `SoloistPlayer`. |
| Prove Kotlin | `InactiveDeviceResumeTest`, `SoloistLostListPlayerTest`, `SoloistQueueTest`, `SoloistDeviceTest`. |

Non sono toccati il sottomodulo `engine`, `PlaybackService.kt` e `native/vendor/`.

La parte «Il motore (Rust)» più sopra, dopo questo giro, va letta così. Con `KEEP_SOUNDING` acceso,
`SPIRC_KNOWS` scende al primo di questi eventi:
- lo `Stopped`;
- un `Paused` a passaggio finito;
- la fine del passaggio, se nel frattempo non ne è cominciato un altro.

E solo se il dispositivo è ancora quello che ha lasciato e nessuno ha caricato un brano nuovo. Una
ricarica dello stesso brano o un seek mentre carica non contano.

### Cosa provare sul telefono, in più

1. **Soloist, poi il PC.** Con Soloist che suona, fai partire la musica dal PC. Subito dopo, entro
   un secondo, premi play dalle cuffie o dalla notifica.
   - **Atteso:** il PC continua, il telefono resta muto.
2. **Soloist che si riavvia mentre suona.** Per esempio cambia la qualità mentre suona.
   - **Atteso:** il tasto torna su play.
   - Se poi Soloist riparte (anche comandato dal PC), una chiamata lo mette in pausa e staccare le
     cuffie lo ferma.
3. **Offline, fine coda.** In modalità offline ascolta l'ultimo brano fino in fondo, sposta la
   barra a metà e premi play.
   - **Atteso:** parte da metà.
4. **Brano lasciato da un altro dispositivo.** Chiudi Spotify sul PC mentre è in pausa. Apri l'app
   e premi play sul brano del PC che vedi a schermo.
   - **Atteso:** parte quel brano, non la vecchia coda del telefono.

## Ritocchi finali

Lavoro del 14 dicembre 2026, notte, sulla VM, ramo `t3/fluidify-avvio-4` partito da `71a19d64` e
pubblicato anche come `t3/fluidify-avvio`. Il controllo finale diceva **«pronto con ritocchi»**: gli
8 punti del giro prima chiusi, tre minori ancora aperti. Niente telefono, solo prove automatiche.

### In breve, per Alessio

- **Soloist, poi «questo telefono».** Se durante una prova di Soloist scegli «questo telefono» nel
  selettore dei dispositivi, il motore non crede più che il dispositivo di librespot abbia la coda.
  Prima ci credeva, e play e salti finivano a un dispositivo che li butta: lo stesso difetto di
  partenza, per un'altra strada.
- Il resto sono prove più strette, nessun altro cambio di comportamento.

### Punto per punto

| # | Punto | Esito | Cosa e perché |
|---|---|---|---|
| 1 | `inactive_rules.rs`: `SessionConnected` azzera il let-go | **fatto** | Il ramo è tolto: `Heard::SessionConnected` si sente e non cambia niente. `take_over()` (`engine.rs`) manda solo `activate()`, e Spirc resta con il contesto vuoto. La riconnessione resta coperta da `DEVICE_GENERATION`. Un'attivazione che porta davvero la coda arriva con un `PlayRequestIdChanged` nuovo, oppure da `adopt_now`. Commento del modulo e di `Heard` aggiornati. Nella regola, il secondo blocco di `a_let_go_of_a_device_since_replaced_is_not_settled_on_the_new_one` ora dice il contrario: stesso dispositivo attivo di nuovo, niente caricato, il let-go si chiude allo `Stopped`. Il primo blocco sente anche l'attivazione del dispositivo nuovo. Nella prova nativa `a_let_go_of_a_replaced_device_does_not_settle_on_the_new_one` cambia solo il commento: a tenere su `SPIRC_KNOWS` è la generazione, non l'attivazione. Prove nuove, una per parte: `taking_the_music_back_on_this_phone_during_a_move_keeps_the_let_go`. Suona, parte il passaggio a Soloist, il dispositivo lascia, arriva il `SessionConnected` dello stesso dispositivo (quello che fa `take_over`), poi pausa e fine del passaggio. A fine prova `SPIRC_KNOWS` è giù. |
| 2 | `let_go_tests.rs`: manca il controllo intermedio | **fatto** | Dopo il `r.settled()` che segue la ricarica e quello che segue il seek, e prima di `set_keep_sounding(false)`, c'è `assert!(host_device::knows())`. Così le due prove dicono anche che la ricarica e il seek non fanno scendere la bandiera troppo presto. |
| 3 | `InactiveDeviceResumeTest`: lo stato in ritardo mai acceso | **fatto** | Nuovo `screenSaysSoloist()`, che scrive `RemoteConnect._soloistActive` per riflessione come fa già `PlaybackServiceReviewTest`. `@After` lo rimette a falso. `aPlayRightAfterThePcTookTheMusicFromSoloistTakesNothing` lo accende prima del let-go: lo schermo dice ancora Soloist, la lettura viva dice il PC. |

### Le corse «rosse»

| Corsa | Su cosa | Esito |
|---|---|---|
| Rust, sull'host | Le prove nuove e adattate, con il vecchio ramo `SessionConnected` rimesso per l'occasione | **FAIL voluto**: 3 su 21 (`inactive_rules` e `let_go_tests`). Cadono il secondo blocco adattato e le due `taking_the_music_back_on_this_phone_during_a_move_keeps_the_let_go`, sull'asserzione di `SPIRC_KNOWS`. |
| `fy-avvio4-rosso` | `InactiveDeviceResumeTest` con `musicElsewhere()` riportata alla logica di `9d7d9208` (`soloistActive` letto per primo, poi `elsewhereCommand`) | **FAIL voluto** in 2 min 58 s: 2 su 25. `aPlayRightAfterThePcTookTheMusicFromSoloistTakesNothing` cade con `[Load(index=0, playing=true, position=12000)]`, cioè la musica rubata al PC. Senza lo stato in ritardo passava. L'altra è `aPlayWithSoloistOnTheAccountLoadsTheQueue`, già rossa sul codice vecchio nel giro prima. |

### Le corse

| Corsa | Cosa | Esito |
|---|---|---|
| Rust | `cargo test --lib` sull'host, fuori dalla coda | **PASS**: 59 su 59 (erano 57: +1 `inactive_rules`, +1 `let_go_tests`). `let_go_tests` e `manual_offline_tests` ripetute 3 volte: sempre 14 su 14. `rustc --test native/src/inactive_rules.rs`: 14 su 14. |
| `fy-avvio4-con-soloist` | Con Soloist: `-Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a :app:assembleDebug :wear:assembleDebug :app:checkReleaseManifestComponents :wear-protocol:test :soloist:testDebugUnitTest :core:testDebugUnitTest :wear:testDebugUnitTest :app:testDebugUnitTest` | **FAIL d'ambiente** in 14 min 18 s, picco 10.059 MB. Core Rust ricompilato per le due ABI (solo l'avviso già noto di `squarecore`), due APK fatti, manifest D7 a posto. Prove: app 2.708 (352 classi), core 63, soloist 197, wear 203, wear-protocol 97, cioè **3.268**. 25 rosse, tutte con `User limit of inotify instances reached or too many open files`, in 6 classi d'interfaccia che non toccano il lettore: `I09CollectionSearchUiTest` (7), `SaltoLibrarySearchSortTest` (6), `I09DownloadStatusUiTest` (4), `L9ArtistPageUiTest` (4), `C14LibraryDuplicatesTest` (3), `L10SearchPagingUiTest` (1). |
| `fy-avvio4-con-soloist-rilancio` | Le 6 classi colpite, con Soloist | **PASS** in 97 s: 25 su 25. |
| `fy-avvio4-senza-soloist` | Senza Soloist: `:app:checkReleaseManifestComponents :app:testDebugUnitTest :wear:testDebugUnitTest` | **FAIL d'ambiente** in 11 min 5 s, picco 7.889 MB. Manifest D7 passato. Prove: app 2.708 (352 classi), wear 203 (40 classi). Le stesse 25 rosse, nelle stesse 6 classi, tutte per il limite `inotify`. |
| `fy-avvio4-senza-soloist-rilancio` | Le 6 classi colpite, senza Soloist | **PASS** in 142 s: 25 su 25. |

Il numero di prove Kotlin non cambia: la prova del punto 3 era già contata, ora è più stretta. Con
le corse complete e i rilanci, tutto è verde con e senza Soloist. Nessun fallimento viene dal codice
di questo ramo.

### File toccati in questo giro

| File | Cosa |
|---|---|
| `native/src/inactive_rules.rs` | Tolto il ramo che azzerava il let-go su `SessionConnected`. Commenti del modulo e di `Heard` aggiornati. Prova adattata e prova nuova: le prove passano da 13 a 14. |
| `native/src/let_go_tests.rs` | Due controlli intermedi. Commento della prova sulla riconnessione. Prova nuova sul motore vero: da 6 a 7. |
| `app/.../playback/InactiveDeviceResumeTest.kt` | `screenSaysSoloist()`, azzerato in `@After`. Lo stato in ritardo acceso nella prova del PC. |

Non sono toccati il sottomodulo `engine`, `engine.rs` né il codice Kotlin di produzione.
