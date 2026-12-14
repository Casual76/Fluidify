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
