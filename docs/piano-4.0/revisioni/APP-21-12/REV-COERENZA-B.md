# Revisione della coerenza funzionale, parte B (22/12/2026)

Ramo `t3/fluidify-coerenza-21-12`, da `132f555b` a `9a464b4a`. Copia: [REV-COERENZA-B.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-COERENZA-B.md)

## Giudizio: da correggere prima di unire

Due difetti bloccano:

1. **Il permesso audio tolto serviva ancora.** Senza, Soloist perde l'uscita «bit-perfect» verso i DAC USB, in silenzio. In più la versione release non si costruisce.
2. **«Annulla» nella coda rimette il brano nel posto sbagliato.** Con Soloist lo mette subito dopo quello in corso; con l'integrato sbaglia i brani messi in coda a mano. La prova nuova è verde perché non passa dalla strada dell'app.

Il resto della rimozione di velocità, tono e riverbero è pulito. L'accesso regge: non ho trovato un modo di restare con i dati di un account e il permesso di un altro.

**Che cosa ho eseguito.** Senza Gradle, in una mia cartella, ho compilato tutto il codice e le prove dell'app, da soli e uniti agli altri rami. Su `9a464b4a` ho eseguito 101 prove: 98 passano, 3 non potevano girare qui perché mancavano le risorse nuove. Niente telefono.

**Il ramo è andato avanti** fino a `b9ec9bb2`. I commit nuovi non toccano manifest, coda e classe dell'accesso: i due difetti ci sono ancora.

`A/` = `app/src/main/java/dev/lelonio/square/`, `S/` = `soloist/src/main/java/dev/lelonio/square/playback/soloist/`. Righe di `9a464b4a`.

---

## Difetti che bloccano

### CB-1 · `MODIFY_AUDIO_SETTINGS` serviva a Soloist, e la release non si costruisce · alta · certo

**Dove.** Tolto da `app/src/main/AndroidManifest.xml`. Lo usa `S/SoloistOutput.kt:268` (`setPreferredMixerAttributes`) e `:279` (`clearPreferredMixerAttributes`).

**Sul suono.** Android 14 o più, DAC USB, Soloist con un brano lossless.
- Prima Fluidify chiedeva l'uscita «bit-perfect» alla frequenza del brano.
- Adesso Android rifiuta. Il codice trasforma il rifiuto in «no» e passa dal mixer normale, che può ricampionare. Nessun messaggio.
- Le annotazioni ufficiali degli SDK 35, 36 e 37 richiedono quel permesso per tutte e due le chiamate.
- La normalizzazione sempre accesa (F-5) toglie il *segno* «Bit-perfect», non questa uscita.

**Sulla release.** `app/manifest-baseline/release.txt:85` e `release-soloist.txt:94` elencano ancora il permesso. `checkReleaseManifestComponents` ferma la build anche quando una voce manca, e da lui dipendono `assembleRelease`, `bundleRelease` e `check`. Nessuna libreria lo dichiara al posto dell'app. Il rapporto dice «release ridotta con R8 riuscita»: probabilmente è stato lanciato solo quel passo.

**Rimedio.** Rimettere la riga, col motivo vero. Gli elenchi restano come sono.
```xml
<!-- Soloist's bit-perfect output on a USB DAC: AudioManager.setPreferredMixerAttributes asks for it. -->
<uses-permission android:name="android.permission.MODIFY_AUDIO_SETTINGS" />
```
**Prova da aggiungere** (deve cadere oggi), più `:app:checkReleaseManifestComponents`:
```kotlin
@Test fun theDacPathHasThePermissionItAsksFor() {
    val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
    assertTrue(Manifest.permission.MODIFY_AUDIO_SETTINGS in info.requestedPermissions.orEmpty())
}
```

### CB-2 · «Annulla» nella coda non rimette il brano al suo posto (F-15) · alta · certo, eseguito

**Dove.** `A/playback/DisplayedPlaybackQueue.kt:132-141` (`insert`), chiamato da `A/ui/SquareApp.kt:2292-2303`.

Ho fatto passare la richiesta dalla strada vera: controller, sessione, `MediaBrowseTree`, lettore.

| Lettore | Coda | Tolgo | Dopo «Annulla» |
|---|---|---|---|
| **Soloist** | 0 1 2 **3** 4 5 | 3 | 0 **3** 1 2 4 5 |
| Integrato, 10 11 12 messi in coda a mano | 0 **10** 11 12 1 2 | 10 | 0 11 12 **10** 1 2 |
| Integrato, brano della lista | 0 1 2 **3** 4 5 | 3 | giusto |

**Perché.** Il `MediaController` mostra subito il brano nel posto chiesto, prima che il lettore risponda. `insert` guarda quella copia, crede che sia a posto e non lo sposta. Poi il lettore decide da sé:
- l'integrato manda i brani messi in coda a mano in fondo al loro gruppo;
- Soloist (`S/SoloistPlayer.kt:2035`) segna ogni brano aggiunto come messo in coda a mano.

**La prova non lo vede:** `aSongQueuedByHandGoesBackToItsOwnPlace` usa il lettore direttamente. Anche il rapporto sbaglia: dichiara il limite solo per «un altro dispositivo».

**Rimedio.** Fare aggiunta e spostamento **nel servizio**, sul lettore vero, con un comando come `I06_ENQUEUE_CONFIRMED` che risponde sì o no. Lo stesso codice, provato direttamente sui due lettori, rimette tutto a posto. Resta un limite: quando Soloist suona una playlist come contesto rifiuta lo spostamento (`:2055-2060`), e lì il brano resta il prossimo. Va scritto nel rapporto.

**Prova da aggiungere:** la stessa, con un `MediaController` sopra una `MediaLibrarySession`, per integrato e Soloist. I miei file di partenza sono in [rev-coerenza-b](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-coerenza-b/UndoProbe.kt): stampano i risultati, vanno trasformati in controlli.

---

## Difetti che possono aspettare

| n. | gravità | dove | che cosa succede | rimedio | certezza |
|---|---|---|---|---|---|
| CB-3 | media | `A/playback/I06PlaybackIngress.kt:79-112` | **«Impossibile aggiungere alla coda» quando i brani ci sono.** Se Soloist mostra la *sua* lista (per esempio Smart Shuffle) con al massimo 10 brani davanti, ne racconta solo 10. Album di 14: comandi mandati tutti, risposta «no». Chi riprova lo raddoppia | Contare i brani accettati dal canale di Soloist, non quelli visibili | eseguito, risposte di Soloist simulate |
| CB-4 | media | `A/playback/MediaBrowseTree.kt:942-945`; `A/ui/MainActivity.kt:665` | **Album su un altro dispositivo aggiunto a metà, e l'app dice di riprovare.** Se il quinto brano fallisce, i primi quattro restano; riprovando si raddoppiano. Scaduta l'attesa, l'aggiunta continua lo stesso | Dire quanti sono entrati e riprendere da lì | certo dal codice |
| CB-5 | bassa | `A/ui/MainViewModel.kt:1478-1484` | **«Sessione scaduta» dopo un accesso riuscito**, se la vecchia chiave viene rifiutata mentre il browser è aperto. Prima non succedeva | `expired = false` nel ramo riuscito | certo dal codice |
| CB-6 | bassa | `A/playback/DisplayedPlaybackQueue.kt:112-127` | **Un brano due volte.** Lo togli, entro 5 secondi riapri la stessa playlist, poi «Annulla»: `0 1 2 3 3 4 5` | Non rimettere se la coda è stata scelta di nuovo; insieme a CB-2 | eseguito |
| CB-7 | bassa | `A/download/RemoveAllDownloads.kt:21-24`; `A/ui/MainViewModel.kt:1924-1933` | Spegnere l'interruttore può **far ripartire i download delle altre playlist** proprio mentre si svuota. Può restare un file che nessuno conta | Prima svuotare gli elenchi, poi fermare la coda, poi cancellare i file | probabile |
| CB-8 | bassa | `A/ui/MainActivity.kt:639-643` | Senza account pronto, o se l'app va dietro durante l'attesa, «Aggiungi alla coda» non dice niente | Un avviso anche lì | certo dal codice |
| CB-9 | bassa | `core/…/PlayQueue.kt`, `add` | Con Casuale «Annulla» è giusto, ma spegnendolo il brano è in fondo alla playlist | Dirlo nel rapporto | eseguito |
| CB-10 | bassa | `README.md:13`; `docs/pampa-store-release.md:126` | Il README promette ancora velocità, tono e riverbero; l'altra pagina parla ancora di Bungee | Togliere | certo |

---

## Le voci

| Voce | Esito |
|---|---|
| F-3 Rimuovi tutti i download | **Fatta.** Resta CB-7 |
| F-4 Velocità, tono, riverbero, Bungee | **Da correggere** (CB-1). Il resto è a posto, salvo CB-10 |
| F-10 Aggiungi alla coda | **Fatta** per integrato, file, video e Soloist con la lista dell'app. Restano CB-3, CB-4, CB-8 |
| F-12 Artisti dall'orologio | **Fatta** |
| F-13 Nuovo accesso annullato | **Fatta.** Resta CB-5 |
| F-15 Annulla nella coda | **Da correggere** (CB-2), poi CB-6 |
| F-20 Notifica | **Fatta qui**, ma superata: vince il lettore, Casuale e Ripeti |
| F-33 Scorciatoie | **Fatta** |

## Le prove

**Cadrebbero se il difetto tornasse:** F-3, F-10 (blocco intero e altro dispositivo), F-12, F-13, F-20, F-33.

**Non provano quello che dicono:** F-15 sul brano messo in coda a mano (CB-2). Per F-10 nessuna prova passa da `MainActivity`, dove si decide se dire «Aggiunto».

**I quattro controlli cambiati per F-4:**
- `PlaybackCoherenceTest.primaryControlPausesAndResumesWithoutReplacingTheQueue` **ha perso il suo controllo.** Dopo il tocco è la prova stessa a dire al lettore «in pausa». Ho verificato che senza nessun tocco il risultato è identico: un tasto Pausa rotto passerebbe. *Rimedio:* registrare `pauseCommand` e `playCommand` e controllare che siano stati chiamati.
- `I04PlaybackIntentRegressionTest` va bene.

---

## Unione: istruzioni passo per passo

Unioni provate con i rami di adesso: `fluidify-4` `360d1725`, riproduzione `089eb0da`, lettore `2fdd881e`, testi `a24975a9`. Partendo da `b9ec9bb2` e seguendo questi passi, l'app e tutte le sue prove **si compilano**. Da `9a464b4a` i conflitti sono gli stessi, meno quelli con \*. Se riproduzione o lettore cambiano ancora, C e D vanno riguardati.

**Prima correggere CB-1 e CB-2 nel ramo.** Il manifest non dà conflitto: Git toglierebbe il permesso in silenzio.

### A. Con `t3/fluidify-4` (3 conflitti)
1. `MediaBrowseTree.kt`: `addToQueue(access, session::getPlayer, requested, revision, confirm = true)`.
2. `MainActivity.kt`: `i06FailureMessage(failure, controller?.currentMediaItem?.mediaId)`.
3. `I06MediaBrowseIngressTest.kt`: tutte le prove dei due rami.

**Senza conflitto ma rotto:**
- `i06FailureMessage` usa `wf_i06_queue_source_mismatch`, **frase tolta di là**. Aggiungere `currentUri: String? = null` e rispondere `i06SourceMismatchText(currentUri)`. La prova aspetta `rete_coda_spotify_davanti`.
- `wear/…/LocalQueueTest.kt:60` usa i tre parametri tolti insieme ad altri: nessun costruttore lo accetta, e **le prove dell'orologio non si compilano** (letto, non compilato). Togliere il costruttore provvisorio di `LibrespotPlayer` e le tre funzioni vuote in `WatchPlaybackService.kt:78-82` e nella prova.

### B. Con la riproduzione (4 conflitti)
1. `DisplayedPlaybackQueue.remove`: il corpo di qua, più il controllo di là.
   ```kotlin
   if (!isCurrent() || entries.none { it.index == index && !it.isCurrent } || videoOwner == null && refusesEdits()) return null
   ```
2. `PlaybackService.kt`:
   - ascoltatore di Casuale, Ripeti e widget: **vale la riproduzione**, buttare il nostro in `onCreate`;
   - velocità, riverbero e qualità degli effetti, compreso `setReverbAmount`: **tutto via**;
   - lettore dei file: tenere `SkipBrokenFiles`, togliere `playbackParameters`.
3. `LibrespotPlayer.kt`:
   - `applyDuck`: solo `level.duck = if (ducked) DUCK_FACTOR else 1f`. Il nostro vecchio modo farebbe risalire il volume;
   - fine coda senza rete: vale la riproduzione;
   - evento «playing»: tenere `onEnginePlaying?.invoke(uri)`, via `onPlaybackActive(true)`.
4. `PlaybackServiceReviewTest.kt`: i nostri parametri, col loro `loadQueueCommand`.

**Senza conflitto ma rotto:** due `onPlaybackActive(false)` in `LibrespotPlayer.kt` e due vecchie costruzioni in `PlaybackServiceReviewTest.kt`. Da togliere.

### C. Soloist che si ricollega, con F-10 e F-15
`refusesEdits()` rifiuta solo **togliere e spostare**. Aggiungere resta permesso: la riproduzione tiene il brano da parte e lo consegna dopo.
1. **Togliere:** `remove` risponde `null` e non compare «Annulla». Dire però «Non riuscito. Riprova»: adesso il gesto finisce nel silenzio.
2. **Annullare mentre è scollegato:** il brano si aggiunge ma lo spostamento si perde. Il comando nuovo di CB-2 deve controllare `refusesEdits()` e fare aggiunta e spostamento insieme al ritorno, oppure rispondere «non riuscito» lasciando un «Riprova».
3. **Aggiungere:** con la lista dell'app «Aggiunto» arriva subito ed è vero. Con la lista di Soloist si aspettano 5 secondi.
4. **I due tempi sono legati:** 5 secondi in `i06ObserveQueueAddition`, 4,5 in `SoloistPlayer.EDIT_WAIT_MS`. Se CB-3 allunga il primo, cambiare anche il secondo, o il brano dato per perso entra lo stesso.
5. **Orologio:** `PhoneWearBridge.queueFailure` resta com'è. `addToQueue` deve continuare a lanciare `I06QueueSourceMismatch`, perché l'orologio la riconosce dal tipo.

### D. Con il lettore (6 conflitti)
1. `MediaBrowseTree.onConnect`: il nostro divieto di cambiare velocità, più `setMediaButtonPreferences(layoutFor(session.player))`.
2. **Notifica, Casuale e Ripeti:** `redrawButtons` diventa `session.setMediaButtonPreferences(layoutFor(session.player))`, e `PlaybackService.redrawButtons` la chiama. **Niente ciclo sui controller:** lasciandolo cadono due prove di `Lettore2112NotificationTest` (provato).
3. `PlaybackService.onCreate`: via ascoltatore e `WidgetNews`, ma **tenere** la riga che ascolta `language.spoken`.
4. **Trappola del widget:** con la sola versione della riproduzione tutto si compila, ma il widget non sa più degli spostamenti nel brano, e la sua prova resta verde. Seguire il capitolo 7 di `LETTORE-21-12.md`.
5. `DisplayedPlaybackQueue.move`: tutti e tre i controlli, brano in corso di partenza e di arrivo più `refusesEdits()`.
6. `DownloadService.kt`: vale il lettore.
7. `AirPodsSetupPages.kt`: `actionAccent(word = true)` del lettore **e** la nostra riga `toSetup`.
8. `PlaybackCoherenceTest.kt`: tutte le prove; attenzione alla graffa che manca fra le due.

**Senza conflitto ma rotto:**
- `S25AirPodsTest.kt:230`: `SetupButton(…) {}` non si compila più. Scrivere `dispatch = {}`.
- `MediaBrowseTreeTrustTest.theNotificationKeepsItsRadioWhenShuffleIsPressed` aspetta Radio, contro la scelta di Alessio. Toglierla: c'è già quella del lettore.

### E. Con i testi
1. `AddFriend`: `IDLE, WORKING, DONE, FAILED, ERROR`, senza `UNSUPPORTED`. Uguale in `FriendsPanel.kt`.
2. `SettingsScreen.kt`: la nostra condizione `connected && !connecting`, con la loro parola `key_status`.
3. `workflow_i06.xml`: «songs», **senza** `wf_i06_queue_source_mismatch`.
4. `I10DiscoveryAccessUiTest.kt`: `onLogIn = { logIns++ }`, senza `onLogOut`.
5. \* `ConnectRefreshState.kt`, la sua prova e `refreshDevices`: vale la coerenza.
6. \* `strings_soloist_s7.xml`: «A Jam needs Soloist running on this device.»
7. Otto lingue dell'orologio: `unione-testi-orologio.py 360d1725 a24975a9`.

**`AppStringsTest` cadrà in due punti** (provato):
- togliere dalle eccezioni `wf_root_queue_added`, `wf_root_queue_failed`, `airpods_audio_moved_other_device`, che ora si usano;
- cancellare nelle otto lingue le cinque `effect_quality*` e `widget_settings`.

**Conferma di «Rimuovi tutti i download»:** le due frasi si ripetono, e quella dei testi parla dei «Brani che ti piacciono» anche a interruttore spento. Tenere «Tutti i download verranno eliminati. Le playlist restano.» e aggiungere la nostra solo a interruttore acceso.

**Alla fine** questo non deve trovare codice, poi serie completa, prove dell'orologio e `:app:checkReleaseManifestComponents`:
```
git grep -nE 'onPlaybackActive|onDuckReverb|onSpeedAndPitch|setReverbAmount|effectQuality|radioInsteadOfRepeat|wf_i06_queue_source_mismatch'
```

---

## Che cosa ho provato a rompere senza riuscirci

Quasi tutto seguendo il codice. Eseguiti:
- album di 300 brani, coda sostituita o di un altro account;
- le prove dell'accesso, la sincronizzazione dei download già partita, l'artista senza chiave;
- la costruzione del pezzo nativo.

**Suono**
- Brani Spotify con l'integrato, file e video: a velocità normale il percorso dei campioni è identico. Stesso formato, ordine di karaoke e luce, memoria dell'uscita e dissolvenze.
- Soloist e orologio non passavano da quel codice; per Soloist vale CB-1.
- Un effetto salvato non si legge più da nessuna parte. Il karaoke salvato resta.
- Il comando di velocità non è offerto a nessuno; file e video rispondono «normale». La posizione resta giusta.
- La luce a ritmo dà lo stesso ritardo.
- Il pezzo delle AirPods si costruisce per ARM64, x86-64 e ARMv7, con allineamento da 16 KB sulle prime due.
- Licenze, regole R8, script e `.gitmodules` sono puliti. Non c'è CI nel progetto.

**Coda**
- Doppio tocco: due aggiunte in fila, in ordine.
- Un brano scelto durante l'aggiunta la ferma e parte subito.
- Servizio che si riavvia: «non riuscito». Senza rete con l'integrato: «Aggiunto», ed è vero.
- «Annulla» con un'altra coda, un altro account, video entrato o uscito: rifiutato e detto. Il brano in corso non si muove mai.

**Accesso**
- Annullo, errore, browser chiuso: resta la chiave di prima.
- Account diverso: rifiutato, resta il vecchio con i suoi dati.
- Chiave diversa: la vecchia si toglie prima di aprire il browser, quindi non convivono mai.
- Due tentativi, risposta tardiva del primo, uscita dall'account durante l'attesa: non si scrive niente.
- App chiusa fra le due scritture: o la vecchia intera, o nessuna.
- Vecchia chiave rifiutata durante l'attesa: la nuova si salva lo stesso.

**Download:** app chiusa dopo lo spegnimento, altro account sullo stesso telefono, pagina chiusa subito dopo il tocco.

**Notifica, orologio, scorciatoie:** Casuale e Ripeti da app, notifica e auto; artista con altro account e senza rete; le tre scorciatoie nelle versioni di prova e nella release.

## Che cosa ascoltare sul telefono

1. **DAC USB, Soloist, brano lossless a 44,1 kHz**, dopo CB-1: il DAC deve segnare 44,1, non 48.
2. **Soloist: togliere il quarto brano, «Annulla».** Deve tornare quarto. Poi con Smart Shuffle.
3. **Tre brani messi in coda a mano, togliere il primo, «Annulla».** Deve tornare primo.
4. **Album intero in coda** con Soloist, con Smart Shuffle, e con la musica sul PC: contare i brani di là.
5. **Integrato, file del telefono e video:** pausa, salto, dissolvenza, karaoke a metà, luce a ritmo.
6. **Una notifica che abbassa la musica:** deve tornare allo stesso volume.
7. **«Concedi i permessi mancanti», poi chiudere il browser:** la chiave resta. Poi fino in fondo: nessun avviso di sessione scaduta.
8. **Notifica dopo l'unione:** Casuale e Ripeti, anche dopo averli toccati e dopo aver cambiato lingua.

---

**Orchestratore (22/12, 08:3x):** CB-1 e CB-2 ricontrollati nel codice. Tutto all'autore; le istruzioni per l'unione valgono per il passo finale.
