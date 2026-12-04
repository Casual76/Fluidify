# Revisione di W4-P (riproduzione e Connect) — critico Muse

- **Cosa**: ramo `t3/fluidify-riproduzione`, `241fb7af` rispetto a `e71fadfb`.
- **Chi**: Muse Wonder Full 1.0 xhigh, partito il 4/12 alle 15:37.
- **Focus**: Media3 1.11 nel suo insieme, C25, l'orologio, R13, le lingue e i test.
- **Letto**: il diff completo, `RIPRODUZIONE.md`, i commit di Square `951f8bf1 6de91320 cec76126 ab60ac26 b4a7d7b9 0609414d` e le note di Media3 dalla 1.6 alla 1.11.1.
- **Test del critico**:
  - `:app:testDebugUnitTest -Pfluidify.soloist=true` su 6 classi: 27 test, 0 rossi (XML contati);
  - `SoloistTakeoverTest`: 5 test, 0 rossi.
- **Verdetto**: **si può unire dopo le correzioni**. Prima vanno corretti:
  - i tre punti del passaggio a Soloist;
  - R10 con la musica che suona altrove;
  - il controllo dell'account nella ripresa «solo informativa».

  Per Muse vanno fatte anche le prove A17 (estesa a «nessuna coda» e «login scaduto») e A20 sull'orologio.

## Tabella

| Criterio | Voto | Perché |
|---|---:|---|
| Correttezza delle 8 voci | 4/5 | Voci fedeli a Square, con difetti di contorno |
| Passaggio a Soloist | 3/5 | L'ordine è giusto, ma la decisione si prende una volta sola e c'è la caduta a 8 s |
| Nessuna regressione senza Soloist | 4/5 | Con R10 spento è identico a prima; C24 e C25 toccano comunque tutti |
| Thread e concorrenza | 3/5 | Il controllo ogni 25 ms non blocca; restano gare fra il controllo e il play nel passaggio |
| Ciclo di vita del servizio | 3/5 | L'avvio a freddo di C25 senza coda o senza login non è provato |
| Migrazione Media3 1.11 | 3/5 | Compila, con 3 adattamenti; restano API deprecate e un comportamento di serie aggirato |
| Orologio | 3/5 | C18 e R13 a posto; le sessioni con Media3 1.11 sono da provare (A20) |
| I test provano il comportamento | 3/5 | C26 e R12 provano davvero; C25, C18 e il passaggio a Soloist controllano solo la forma |
| Lingue | 5/5 | 8 lingue in 2 moduli, chiavi controllate una a una |
| Privacy e sicurezza | 3/5 | Il nome personale del telefono va a Spotify; la ripresa informativa non controlla l'account |
| Rispetto delle decisioni di Alessio | 4/5 | Tutte rispettate; buffer e servizio in primo piano di Media3 cambiano per tutti |

## Problemi

Nessun problema grave dimostrato, cioè nessun crash o perdita certa.

1. **Medio · Soloist subentra · verificato.**
   - **Il difetto**: la decisione si prende una volta sola, e può saltare. A `PlaybackService.kt:376` il passaggio scatta solo se in quell'istante `player.isPlaying` è vero e nessun cambio di player è in corso. Se librespot sta caricando il brano dopo, se c'è un cambio in corso o se Connect dice «altrove» un attimo in ritardo, il passaggio salta e non viene più riprovato: per quella coda resta librespot.
   - **Correzione**: usare la stessa idea di «sta suonando» di R10 (`playWhenReady` più READY o BUFFERING), e rivalutare a ogni cambio di stato finché la coda non è passata.
2. **Medio · Soloist subentra · verificato.**
   - **Il difetto**: se Soloist non suona entro 8 secondi, la musica tace. A `SoloistLink.kt:388` l'attesa scade dopo 8 s e librespot viene sfumato e messo in pausa comunque. Con il passaggio subito, una coda che suonava bene finisce nel silenzio se Soloist rifiuta quel brano.
   - **Correzione**: allo scadere, se Soloist non ha mai suonato, niente sfumatura e ritorno a librespot.
3. **Medio · Soloist subentra · verificato.**
   - **Il difetto**: una pausa premuta durante il passaggio viene scavalcata. Fra il controllo a `PlaybackService.kt:376` e il `play()` senza condizioni della riga 395 c'è il cambio di player, che fa attese. Una pausa premuta in quel momento va al player vecchio, e `takeOverPlayingQueue` dà il play lo stesso. Vale anche per un trasferimento al PC nel frattempo.
   - **Correzione**: ricontrollare intenzione e stato subito prima del `play()` finale.
4. **Medio · R10 · verificato.**
   - **Il difetto**: con l'interruttore acceso e la musica sul PC, il servizio non si chiude più. `PlaybackService.kt:2536` legge lo stato del player di sessione, e quando librespot specchia un altro dispositivo lo stato dice «suona» anche se suona laggiù. Togliere l'app dalle recenti lascia il servizio in primo piano finché il PC suona.
   - **Correzione**: escludere dalla regola lo specchio (`isMirroring`, già nel diff).
5. **Medio · C24 · verificato.**
   - **Il difetto**: la ripresa «solo informativa» salta il controllo dell'account. `MediaBrowseTree.kt:480` (`isForPlayback = false`) risponde con titoli e artisti della coda salvata senza `accounts.capture()`. Un'app collegata come controller può leggere l'ultima coda anche dopo l'uscita dall'account.
   - **Correzione**: passare da `capture()` e fallire se manca, senza `resolvePlayback`.
6. **Medio · C24 · verificato. Decisione da prendere.**
   - **Il punto**: chi può comandare il telefono. `MediaBrowseTree.kt:214` sostituisce l'`onConnect` di serie e dà a **ogni** controller anche shuffle, ripeti e radio (la radio sostituisce la coda). Solo i cuori, i widget e lo Smart Shuffle sono legati all'uid. Con la 1.11 di serie, i controller fidati (sistema, Auto, Bluetooth, app con accesso alle notifiche) comandano e gli altri leggono soltanto.
   - **Cosa chiede Muse**: decidere a occhi aperti, non per inerzia.
7. **Medio · C25 · sospetto.**
   - **Il difetto possibile**: l'avvio a freddo senza coda salvata o con il login scaduto. Il ricevitore avvia sempre il servizio in primo piano. Se poi non c'è niente da riprendere, Android potrebbe chiudere l'app con `ForegroundServiceDidNotStartInTimeException`, lo stesso tipo di difetto che C24 doveva chiudere. Media3 1.10–1.11 lo attenua e Square ha la stessa forma, ma nessuno l'ha provato.
   - **Da provare**: app chiusa senza coda; app chiusa con la sessione di Spotify scaduta.
   - **Correzione possibile**: un ricevitore derivato con `shouldStartForegroundService` che controlla se c'è una coda salvata.
8. **Medio · orologio · sospetto.**
   - **Il difetto possibile**: `WatchPlaybackService.kt:112` e `MirrorNowPlaying.kt` usano l'`onConnect` di serie della 1.11. Se i controlli di sistema di Wear OS o il Bluetooth non fossero «fidati», play, pausa e salti dall'orologio smetterebbero di funzionare quando l'orologio suona da solo. La prova A20 va fatta.
   - **Nota**: C25 non c'è sull'orologio, come prima.
9. **Minore · R12 · sospetto.**
   - **Il difetto possibile**: il player annuncia il volume remoto ma non `COMMAND_GET_DEVICE_INFO`, che alcuni controller richiedono.
   - **Correzione**: aggiungerlo, non costa niente.
   - **Nota**: R12 vale anche sul player dell'orologio (il codice di `:core` è comune) quando l'orologio specchia un altro dispositivo. Da guardare in A20.
10. **Minore · Media3 · verificato dai warning.**
    - **Il punto**: restano API deprecate: `setAudioTrackProvider` (deprecata del tutto nella 1.11, `LocalPlayerFactory.kt:88`, ci poggia il sink degli AirPods), `COMMAND_SET/ADJUST_DEVICE_VOLUME` senza flag, il costruttore di `AcceptedResultBuilder` e alcuni membri di `AudioProcessor`.
    - **Valutazione**: oggi niente è rotto, ma è debito.
11. **Minore · R13 · verificato.**
    - **Il difetto**: `PhoneWearBridge.kt:638` manda all'orologio il solo nome del telefono, mentre `WearRpcHandler.kt:227` usa «(Fluidify)». Il nome di Connect è `Settings.Global.DEVICE_NAME`, cioè il nome personale, ed è visibile a tutti i client dell'account Spotify: è la domanda 2 di `RIPRODUZIONE.md`, da decidere prima dell'unione. In più, il taglio a 64 caratteri di `ConnectName.kt` può spezzare un'emoji al limite.
12. **Minore · test · verificato.**
    - **Provano il comportamento**: `C26TakeOverLoadTest` e `R12RemoteVolumeKeysTest`.
    - **Controllano solo la forma**: `C25MediaButtonReceiverTest` (guarda il manifest), `C18WatchNoticeTest` (frasi), `SoloistTakeoverTest` (decisione pura e ordine delle chiamate; il collegamento nel servizio, dove stanno i problemi 1–3, non è coperto) e `KeepPlayingOnCloseTest` (`onTaskRemoved` mai chiamato).

## Cose fatte bene, secondo Muse

- **C26** è meglio dell'originale di Square: controllo ogni 25 ms sul looper invece di `Thread.sleep`, più la coda «mai vista».
- **R12** esclude Soloist e lo standby.
- **C18 sull'orologio** è collegato al canale degli errori.
- **L'interruttore R10** è un `FluidToggleRow`, spento di serie e ricordato.
- **Le lingue** sono complete e coerenti.
- **`BluetoothValidationActivity`** ha l'accettazione corretta: è esportata ma protetta da `BLUETOOTH_PRIVILEGED`.
