# Ricontrollo delle correzioni dell'avvio (Gemini 4 Neon xhigh)

14/12, dalle 18:4x. Lettura senza modifiche del ramo `origin/t3/fluidify-avvio` al commit `9d7d9208`.

**Verdetto: pronto con ritocchi.** I tre difetti gravi della prima revisione sono chiusi nella parte principale. Senza Soloist e sull'orologio il telefono non ruba più la musica al PC. `SPIRC_KNOWS` scende sia quando il passaggio a Soloist riesce sia quando la prova fallisce. `SoloistPlayer` rilascia il focus quando perde il brano. Restano 5 difetti medi e 3 minori. Sono correzioni piccole e mirate, senza cambiare disegno.

| Gravità | Dove | Difetto | Scenario | Correzione proposta |
|---|---|---|---|---|
| medio | `LibrespotPlayer.kt:99`, `:1317-1321` | `musicElsewhere()` confronta una lettura viva di Rust (`CLUSTER`) con `RemoteConnect.soloistActive`, uno stato Kotlin che si aggiorna in ritardo. `soloistPlaysHere` non ha prove | Soloist era attivo e librespot torna davanti con `engineEmpty`. Il PC prende la musica, ma finché non gira `refresh()` `soloistActive` resta vero. Un play da cuffie, Auto o notifica fa così rubare la musica al PC | Leggere il dispositivo attivo vivo nello stesso snapshot di Rust e confrontarlo con Soloist, oppure un controllo nativo unico. Aggiungere le prove «Soloist attivo» e «passaggio da Soloist al PC» |
| medio | `LibrespotPlayer.kt:1358-1369`, `:2566` | `emptiedUnderAPlay()` non esclude `standby != null` né `isRemotePlayback`. `resumeAccount()` non accende `queueLoadPending` | Sullo schermo c'è l'ultimo brano dell'account, in attesa. Un vecchio `stopped` incrocia il play: la vecchia coda locale viene caricata sopra il brano dell'account | Uscire subito quando `isRemotePlayback \|\| standby != null` |
| medio | `SoloistQueue.kt:181-193`, `SoloistPlayer.kt:255`, `:263-276` | `lost()` azzera `requested` ma lascia `status = "playing"` e `wanted`. `apply()` abbandona il focus ma lascia `playingShown = true` | Soloist manda `TrackChanged(null)` senza un `idle` prima: il tasto resta su pausa. Se poi Soloist riprende un brano, `followFocus()` non richiede il focus e Soloist suona senza focus audio: parla sopra le chiamate e ignora le cuffie staccate | In `lost()` azzerare `wanted` e portare `status` a `idle`; in `apply()` mettere `playingShown = false` quando cambia `losses` |
| medio | `inactive_rules.rs:89`, `engine.rs:1674` | `Heard::KeepSoundingOff` prende `pending` senza controllare `!keep_sounding`. `adopt_now()` viene chiamato senza controllare `!KEEP_SOUNDING` | Prova 1 di Soloist interrotta, poi subito una Prova 2. Il vecchio `KeepSoundingOff` arriva mentre `KEEP_SOUNDING` è di nuovo acceso: abbassa `SPIRC_KNOWS`, e un secondo dopo `adopt_now()` ruba l'account a Soloist | `Heard::KeepSoundingOff => !keep_sounding && take(&mut pending)` e `&& !KEEP_SOUNDING` prima di `adopt_now()` |
| medio | `inactive_rules.rs:81`, `engine.rs:1608-1628` | `LetGo` sopravvive ai reconnect senza azzerare `pending` su `SessionConnected`. Azzera `pending` su `Loading` (che arriva anche dai retry interni `reload_track`) e su un `PlayRequestIdChanged` con lo stesso id (seek in `Loading`) | (1) La sessione cade e si riconnette: `pending` vecchio, e alla prima pausa sana `SPIRC_KNOWS` scende. (2) Durante il passaggio a Soloist uno scatto di rete fa `reload_track`: `pending` si spegne e `SPIRC_KNOWS` resta acceso | Togliere `Heard::Loading`; filtrare `PlayRequestIdChanged` quando l'id è lo stesso; azzerare `pending` su `SessionConnected` della sessione corrente, oppure tenere il `connection_id` scollegato |
| minore | `InactiveDeviceResumeTest.kt:371-387` | `theEndOfACallTakesNothingFromAnotherDevice` non esegue mai `focus.onResume` | La prova passerebbe anche senza la guardia | Far arrivare la chiamata con `wantPlay` vero e `engineEmpty` vero, così `onResume` gira davvero |
| minore | `LibrespotPlayer.kt:1729`, `:1872-1877`, `:2558` | `trackEnded` non si azzera in `handleSeek`, `requestSkipTo`, `handleSetMediaItems`, `restore` e `adopt`. Manca la prova offline `STATE_ENDED` | Offline: finisce l'ultimo brano, si sposta la barra a 0:30 e si preme play. Riparte da 0:00 | Azzerare `trackEnded` in quei punti e aggiungere la prova offline |
| minore | `SoloistPlayer.kt:386-403`, `PlaybackService.kt:394` | Nei 1,5 s prima che il servizio tolga Soloist dal primo piano, `flush()` può mandare un play Connect anche se il PC ha preso la musica | Play da cuffie, Auto o notifica in quella finestra: Soloist ruba la musica al PC | Con `heldAfterLoss != null`, chiedere a un callback di `SoloistLink` se sul cluster vivo è attivo un altro dispositivo prima di `flush()` |

**Stato degli 11 punti della prima revisione:** chiusi i punti 3, 4, 6, 7, 8 e 9. Restano aperti:
- **1**: `soloistPlaysHere` legge uno stato vecchio;
- **2**: `KeepSoundingOff` arriva durante una seconda prova;
- **5**: `Loading` dai retry, seek e reconnect;
- **10**: `standby` e riproduzione remota;
- **11**: prove che non eseguono il caso.

**Prova del forwarder Rust.** Usa un `Forwarder` finto con sequenze inventate, e per questo ha lasciato passare i difetti nativi. In `squarecore` si possono scrivere test `#[tokio::test]` su un `Player` vero, come in `manual_offline_tests.rs`.

**Chi corregge:** un agente nuovo sulla VM, sullo stesso ramo. Dopo si fa un altro controllo.
