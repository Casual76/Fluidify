# Fluidify 4.0 · Integrazione 8

- **Base** `a1393483` su `t3/fluidify-4` (ricontrollo Neon degli elementi vecchi). Dopo la partenza `t3/fluidify-4` è
  andato avanti di un solo commit, `6e308d74`, che tocca solo `STATO.md`: non l'ho unito, e questo ramo non tocca
  `STATO.md`.
- **Ramo** `t3/fluidify-unione`, da unire in `t3/fluidify-4` a cura dell'orchestratore.
- **Unioni**:
  - `b00a3245`: `t3/fluidify-prestazioni` (`83714111`), senza conflitti;
  - `7e58ccef`: `t3/fluidify-componenti` (`dc308d29`), 4 conflitti.
- **Ritocchi** `b9285ea5`: i 2 minori del controllo finale delle prestazioni e i 6 minori del ricontrollo dei
  componenti.
- **Fluid Engine** R38, sottomodulo a `2f13ea06` (`v4.0.0-r38`), non toccato.

## Le unioni

### 1. Prestazioni (`b00a3245`)

L'unione è entrata pulita: 42 file, nessun conflitto.

### 2. Componenti (`7e58ccef`)

I 4 conflitti sono quelli della prova dell'orchestratore. Li ho risolti così:

| File | Conflitto | Risoluzione |
|---|---|---|
| `ui/SessionNotice.kt` | La scheda della sessione scaduta: da un lato quella delle prestazioni (60 s, torna dopo 2 min, segue la sessione nei due sensi con `Handed`, `sessionNoticeWanted`), dall'altro quella dei componenti (`FluidNotification` da 24 ore con ripiego `FluidInlineMessage`) | **Vince prestazioni**, file intero. Le chiamate in `SquareApp.kt` sono già quelle delle prestazioni (i componenti non toccano `SquareApp.kt`). |
| `ui/components/TrackSheet.kt` | Cancellato dalle prestazioni, rifatto dai componenti su `FluidGlassSheet` con maniglia e detent | **Vince la cancellazione.** I menu del brano e della playlist sono il popover dell'engine in `RootMenus.kt` (`FluidGlassModalPortal(item = …)`). Nessuno chiama più `TrackSheet`/`TrackSheetAction`. Ho aggiornato i commenti che lo citavano: `RootMenus.kt` (2) e `SharedTrackCard.kt`. In `SquareApp.kt` ho corretto anche un commento su `SwipeToQueue`, che i componenti hanno tolto (ora `seeThroughSwipe`). |
| `ui/wrapped/WrappedFileSave.kt` | Il messaggio del salvataggio: `AppNotices.sayOnReturn`/`AppNotices.say` delle prestazioni contro `showNotice` dei componenti | **Vince prestazioni.** Tolti `showNotice`, `notifications` (`LocalFluidNotificationHostState`), lo scope e gli import rimasti senza uso. Il file è uguale a quello delle prestazioni. |
| `ui/wrapped/WrappedStories.kt` | L'errore della condivisione: `AppNotices.say` delle prestazioni contro il blocco `if (tell)` con `noticeScope.launch { notifications.show(…) }` dei componenti | **Vince prestazioni.** Tolti il blocco `if (tell)` e le variabili `notifications` e `noticeScope`. Il file è uguale a quello delle prestazioni. |

**`say` non sospende e `endShare()` arriva subito.** `AppNotices.say` è una funzione normale, non `suspend`. Fa
`messages.tryEmit(...)` quando il relè ascolta, altrimenti mostra un `Toast`, e in tutti e due i casi ritorna
subito. Nel `catch` di `WrappedStories` l'ordine è: `stillViewing()`, poi `say`, poi `endShare()`. Quindi
`endShare()` arriva nello stesso giro e la storia non resta in pausa. La consegna al contenitore delle notifiche la
fa `NoticeRelay` in una coroutine sua (`handing.launch`), fuori dal lavoro della condivisione che `endShare()`
cancella.

**Unite da sole.**
- `SettingsScreen.kt`: ci sono tutte e due le intenzioni. Delle prestazioni, il cursore del vetro condiviso
  (`rememberSharedGlass()` solo sulla pagina App, `themeSection(…, sharedGlass)` con `glassPreference`,
  `onGlassPreferenceChange`, `shared`, `onFollowShared`). Dei componenti, `appDisclosureLabels()` sul
  `FluidDisclosureGroup`.
- `SquareApp.kt`: i componenti non lo toccano dalla loro base (`eb6fcfd9`), quindi è il file delle prestazioni più il
  commento corretto qui sopra.
- Compila: `fy-integr8-compila-unione-2` (`:app:compileDebugUnitTestKotlin`) **PASS** in 387 s, e poi le corse
  complete qui sotto.

**Elemento 25 dei componenti: chiuso.** Era aperto perché `rememberWrappedFileSave()` è chiamato in `SquareApp.kt`
prima del provider di `LocalFluidNotificationHostState`, e così il salvataggio cadeva sempre nel `Toast`. Con
`AppNotices` delle prestazioni il salvataggio non legge più il provider. Il messaggio va al relè, e `NoticeRelay`
sta dentro il provider (`SquareApp.kt`, accanto a `LocalFluidNotificationHostState provides notifications`).
Quindi la posizione di `rememberWrappedFileSave()` non conta più. Dei 7 `Toast`, i 3 di Wrapped e quello di
`MainActivity` passano da `AppNotices`, i 3 di `SquareApp.kt` usano l'host direttamente. Il `Toast` resta solo
come ripiego quando l'app non è davanti o non ha il fuoco. Il rapporto dei componenti è aggiornato
([sezione 2, elemento 25; sezione 8](correzioni/COMPONENTI.md#8-dopo-lunione-con-le-prestazioni-integrazione-8)).

## I ritocchi (`b9285ea5`)

| Da | Punto | Che cosa ho fatto | File | Prova |
|---|---|---|---|---|
| Prestazioni, minore | La corsa di `SessionNotice.kt:100-106`: una scheda chiusa dall'app e ripresa durante la sua uscita (circa 300 ms) dava `Dismissed` e faceva chiamare «Più tardi». Con un'azione già scelta, il ciclo usciva senza scheda. | Segno `closedByApp` su ogni consegna. Il ramo `!expired` lo accende quando chiude la scheda. Una consegna che ha già l'esito al momento della consegna, o che segue una consegna chiusa dall'app e non ancora conclusa, è la scheda vecchia: il suo esito non è la risposta di chi ascolta. Il ciclo aspetta 250 ms (`SessionNoticeRetakeMillis`) e consegna di nuovo. Un rifiuto resta com'era. | `ui/SessionNotice.kt` | `SessionNoticeTest`, 2 prove sotto |
| Prestazioni, minore (prova) | «Avanti e indietro veloce» non provava il «veloce» | A orologio fermo, un fotogramma alla volta con `waitForIdle` dopo ognuno: con il solo `advanceTimeBy` l'effetto per `false` non partiva, e una prima versione passava anche sul codice di prima. La sessione scade di nuovo 48 ms dopo, con la scheda ancora in uscita. La prova vuole `dismissed == 0`, una scheda a schermo, e niente quando la sessione torna valida. In più c'è `aReconnectionThatFailsAtOnceBringsTheCardBack`, lo stesso caso dopo «Riconnetti». | `test/…/SessionNoticeTest.kt` | **Rosse tutte e due sul codice di prima** (`fy-integr8-sessione-prima-2`, 2 su 6), verdi dopo |
| Componenti, minore | `FriendsPanel`: `enabled = !working` insieme a `loading = working` | Solo `loading`, che blocca già il secondo tocco: il tasto non si vela più sotto la rotellina | `ui/components/FriendsPanel.kt` | corse complete |
| Componenti, minore | Volti degli amici: `Artwork` sopra le iniziali, e `take(4)` | `Artwork` solo con un `avatarUrl` non vuoto, altrimenti l'iniziale dell'engine sul colore dell'amico. La lista va intera a `FluidAvatarStack`, quindi oltre 4 amici l'ultima cella dice «+N». Il commento di `FriendFaces` diceva che il conteggio era lasciato fuori apposta: l'ho riscritto. | `ui/home/HomeScreen.kt` | corse complete |
| Componenti, minore | Disco di Ripeti letto in composizione | `disc.value` si legge solo nel `drawBehind`, senza `by`, e il passaggio di stato non ricompone più il tasto. **Il disco non segue la pressione**: in `FluidCapsuleAction` `modifier` sta prima di `fluidPressableCore`, e l'engine non dà lo stato della pressione. Per farlo serve una bozza per l'engine. | `ui/player/PlayerScreen.kt` | corse complete |
| Componenti, minore | `AddToPlaylistSheet`: la lista resta a 360 dp nel foglio grande | `PlaylistPicker(fillHeight = true, modifier = Modifier.weight(1f))` dal foglio: la lista prende l'altezza che resta nella colonna del foglio. Nel pannello del lettore resta a 360 dp. | `ui/player/AddToPlaylistSheet.kt` | `I09CollectionSearchUiTest`, `SaltoLibrarySearchSortTest` (pannello) |
| Componenti, minore | Foglio Condividi della Jam «nelle 8 lingue» | **Ho corretto la frase, senza tradurre.** Non costa poco: `FluidShareLabels` ha 31 parole, che servono anche al foglio e al salvataggio di Wrapped, e andrebbero in 6 lingue in più con un `LocalFluidLabels` per tutta l'app. Ho tolto il `labels =` che ripeteva il valore di serie e ho corretto il commento. | `ui/player/JamSection.kt`, `correzioni/COMPONENTI.md` (sezione 1, elemento 45, sezione 8) | — |
| Componenti, minore | La prova del respiro guardava solo la formula | `SkeletonBreathComposeTest` (4 prove) monta `rememberSkeletonBreath()` con delle `SkeletonSection`. Il respiro gira con un segnaposto a schermo. Con le animazioni ridotte sta fermo a `RestAlpha`, anche se le si riduce mentre gira. Si ferma quando esce l'ultimo segnaposto e riparte quando ne torna uno. Per la prova tre dichiarazioni sono `internal`, e l'opacità è in `skeletonAlphaAt()`. | `ui/home/HomeScreen.kt`, `test/…/SkeletonBreathComposeTest.kt` | 4 su 4 |

Corsa mirata `fy-integr8-ritocchi-mirata`: **PASS**, 11 classi, 74 prove, 0 cadute, 73 s. Classi: `SessionNoticeTest`,
`SkeletonBreathComposeTest`, `SkeletonBreathTest`, `I09CollectionSearchUiTest`, `SaltoLibrarySearchSortTest`,
`ReviewWrappedShareLifetimeTest`, `RootRecompositionTest`, `CloseThenTest`, `WrappedBackTest`, `WrappedSongQueueTest`,
`SearchHistoryUiTest`.

## Le corse

Tutte via `gradle-slots`, come nei giri precedenti:
- Java 21 (`/usr/lib/jvm/java-21-openjdk-amd64`) e `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`;
- `-Pkotlin.daemon.jvmargs=-Xmx4096m --max-workers=2 --no-daemon --no-watch-fs --no-build-cache --continue`;
- `bash gradlew.lf`, passato al runner dopo `--`.

Le due corse complete sono su `b9285ea5`. Le ho lanciate una dopo l'altra, non insieme, e prima di ognuna ho tolto
gli XML e i rapporti di prova dei moduli. Log, XML e rapporti del manifest sono sulla VM in `build/integr8/`,
cartella non tracciata. Attesa in coda sempre 0 s. `gradle-slots` non era in pausa.

| Corsa | Esito | Durata | Picco RAM | XML JUnit | Manifest release |
|---|---|---:|---:|---|---|
| `fy-integr8-con-soloist` (`-Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a :app:assembleDebug :wear:assembleDebug :app:checkReleaseManifestComponents :wear-protocol:test :soloist:testDebugUnitTest :core:testDebugUnitTest :wear:testDebugUnitTest :app:testDebugUnitTest`) | **PASS** | 16 min 36 s | 13.656 MB | **458 classi, 3.426 test**, 0 falliti, 0 errori, 0 saltati | **PASS**, uguale alle 89 voci di `release-soloist.txt` |
| `fy-integr8-senza-soloist` (`:app:checkReleaseManifestComponents :app:testDebugUnitTest :wear:testDebugUnitTest`) | **PASS** | 11 min 4 s | 9.129 MB | **407 classi, 2.992 test**, 0 falliti, 0 errori, 0 saltati | **PASS**, uguale alle 85 voci di `release.txt` |

Per tutte e due ho confrontato anche il rapporto `app/build/manifest-components/release.txt` con la base, voce per
voce: è uguale.

**Nessuna caduta per `inotify`**, quindi nessun rilancio. In tutti e due i log c'è la solita riga
`Exception in thread "DefaultDispatcher-worker-… @coroutine#54852"` senza seguito, già annotata nelle corse
precedenti. Nessun XML ha errori.

**Le instabili note sono passate tutte, in tutte e due le corse:**
- `PlaybackServiceReviewTest.timedOutCleanupClearsKeepSoundingAndRechecksAnExternalTransfer`;
- `AirPodsHostProtocolUiTest.realWriteFailureWithdrawsIntentAndClosesControlsWithoutEcho`;
- `SoloistNetworkTest.rapidOfflineOnlineOfflineTogglesRespectCurrentPolicyBeforeScheduling`, solo nella corsa con
  Soloist.

| Modulo | Con Soloist, classi / test | Senza Soloist, classi / test | Prestazioni, terzo giro (con Soloist) | Integrazione 7 (con Soloist) |
|---|---:|---:|---:|---:|
| `:app` | 367 / 2.789 | 367 / 2.789 | 365 / 2.780 | 353 / 2.714 |
| `:core` | 16 / 63 | — | 16 / 63 | 16 / 63 |
| `:soloist` | 20 / 274 | — | 20 / 271 | 20 / 274 |
| `:wear` | 40 / 203 | 40 / 203 | 40 / 203 | 40 / 203 |
| `:wear-protocol` | 15 / 97 | — | 15 / 97 | 15 / 97 |
| **Totale** | **458 / 3.426** | **407 / 2.992** | 456 / 3.414 | 444 / 3.351 |

Rispetto al terzo giro delle prestazioni, in `:app` ci sono 2 classi e 9 prove in più:
- dai componenti, `SkeletonBreathTest` (3 prove) e una prova netta in più in `SquareThemeBackgroundTest`;
- dai ritocchi, `SkeletonBreathComposeTest` (4) e `SessionNoticeTest` (da 5 a 6).

In `:soloist` le 3 prove in più sono i ritocchi di Soloist già in `t3/fluidify-4` (Integrazione 7). Nessuna prova
tolta o saltata.

### `cargo test --lib` in `native/`

**PASS**: 59 test passati, 0 falliti, 0 ignorati (`cargo test --lib --offline`, 56 s con la compilazione).

### Corse brevi

| Corsa | Che cosa | Esito | Durata | Picco RAM |
|---|---|---|---:|---:|
| `fy-integr8-compila-unione` | `:app:compileDebugUnitTestKotlin` | **FAIL in 0 s, non di codice**: ho passato `gradlew.lf` senza `bash` davanti, e il runner ha lanciato `sh ./gradlew` con i CRLF. Rilanciata. | 0 s | — |
| `fy-integr8-compila-unione-2` | la stessa, dopo le unioni | **PASS**. Nell'albero c'erano già in parte i ritocchi, scritti mentre compilava. Le unioni da sole sono provate dalle corse complete. | 387 s | 7.520 MB |
| `fy-integr8-sessione-prima` | `SessionNoticeTest`, `SessionNotice.kt` uguale a `83714111`, prima versione delle prove nuove | FAIL, 1 su 6: cade solo la prova di «Riconnetti». Quella dell'avanti e indietro passava anche sul codice di prima: con `advanceTimeBy` l'effetto per `false` non partiva. Corretta la prova. | 111 s | 4.138 MB |
| `fy-integr8-sessione-prima-2` | la stessa, prove corrette | **FAIL, 2 su 6, come doveva**: ««Later» called for a card the app took away expected:<0> but was:<1>» e «a session expired again and no card for it expected:<1> but was:<0>» | 35 s | 2.421 MB |
| `fy-integr8-ritocchi-mirata` | 11 classi toccate (sopra) | **PASS**: 74 prove | 73 s | 3.881 MB |

## APK debug

Gli APK della corsa con Soloist sono sulla VM e non vanno installati. Hanno la firma di debug della VM.
- `app/build/outputs/apk/debug/app-debug.apk`: 68.583.352 byte, SHA-256
  `05d213d801bdfbe5b6697298edfcec79a751e642c746a5a6b0aa9dddf4072375`;
- `wear/build/outputs/apk/debug/wear-debug.apk`: 152.766.972 byte, SHA-256
  `ed4dd400656382aad56f67ea641bdc01d64baa10a8aaebf90f3eb9ad143d9ceb`.

## Che cosa resta

- Unire `t3/fluidify-unione` in `t3/fluidify-4` (orchestratore).
- Bozze per l'engine, solo annotate e non inviate:
  - lo stato della pressione per `FluidCapsuleAction`, o un `role`/`stateDescription` personalizzabili con
    `selected = true`, così il disco di Ripeti cresce con l'icona;
  - le parole dei componenti nelle lingue dell'app (bozza 5 dei componenti), che renderebbe il foglio Condividi
    della Jam e quello di Wrapped nelle 8 lingue;
  - `FluidNotificationHostState.cancel(id)` (bozza delle prestazioni), che toglierebbe anche l'attesa di 250 ms
    della scheda ripresa.
- **Da guardare sul telefono:**
  - la sessione Web API scaduta, «Riconnetti» con la rete spenta: la scheda deve tornare;
  - la guida aperta e chiusa subito con la sessione scaduta: «Più tardi» non deve partire;
  - i volti degli amici in Home, con e senza foto, e con più di 4 amici («+N»);
  - «Aggiungi a playlist» dal menu di un brano, tirato fino in cima con molte playlist.
