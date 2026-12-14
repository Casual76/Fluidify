# Ricontrollo: elementi vecchi dopo i ritocchi (Gemini 4 Neon, xhigh)

14/12/2026 sera. Ramo `t3/fluidify-componenti` a `dc308d29`. Sola lettura.

**Verdetto: pronto da unire** (nessun difetto grave né medio; restano solo 6 difetti minori non bloccanti, oltre ai due punti lasciati aperti apposta fino all'unione con `t3/fluidify-prestazioni`).

### Verifiche principali

- **Tinte su foto (Playlist e lettore):** `GlassCapsule`, `CapsuleAction`, `CapsuleFace` (42 dp), Indietro flottante, `CircleAction` e `InfoButton` (Crediti) sono tornati identici alla base `eb6fcfd9` con `floatingTintOnPhoto()` / `controlTintOnPhoto()`.
- **Stati vuoti:** nessun `FluidEmptyState(detail = "")` rimasto in `app/src/main/`. I 3 «nessun risultato / cerca» usano `FluidEmptyState` con lente (centrati) e frase vera tradotta; gli altri 13 punti tornano ai testi centrati/sobri di prima, col colore del vetro nel lettore.
- **Pulsazione unica in Home (`SkeletonBreath`):** usa un solo ciclo `withFrameMillis` per pagina, guidato da `snapshotFlow { breath.users > 0 }.collectLatest` con conteggio in `DisposableEffect`: quando non c'è nessuna `SkeletonSection` montata il ciclo si ferma del tutto. Con animazioni ridotte (`LocalFluidMotionPolicy.current.allowDecorativeMotion == false`, impostato da `FluidTheme` in R38) mette `level = -1f` ed esce subito, disegnando `FluidSkeletonDefaults.RestAlpha` (9%).
- **`LyricsPriorityTouch` e Traduzione:** tolto il `finally`; sia `lyricsPriorityVerticalDial` sia `lyricsPriorityTap` scattano solo quando `pointer.isLift()` (`!pressed && previousPressed && !isConsumed`) è vero al passo `Initial` (nessun antenato in app consuma il sollevamento su `Initial`, e `KaraokeDial.onDown` non lascia alcuno stato bloccato su annullamento).
- **`appDisclosureLabels()`:** usato su tutti e 4 i `FluidDisclosureGroup` (`ListeningStatsPage` ×2, `SettingsScreen`, `WatchSettings`), con le 7 nuove chiavi presenti in tutte le 8 lingue (`strings_componenti.xml`).
- **Correzioni senza regressioni critiche:**
  - `WrappedStories`: `stillViewing()` è letto prima di `endShare()`, `endShare()` sblocca subito storia e richiesta, e `noticeScope.launch` (sincrono, su `rememberCoroutineScope()` della pagina, quindi non cancellato da `endShare()`) accoda la notifica su `FluidNotificationHost` (che in `SquareApp.kt:3438` sta sopra `FluidGlassModalHost`). Unico dettaglio trascurabile: senza `replaceGroup`, più fallimenti di fila mentre la coda è occupata si accodano invece di sostituirsi.
  - `seeThroughSwipe`: usato in tutti i 4 punti di `PlaylistScreen` e `SearchScreen` (entrambi dentro `FluidSwipeActionsContainer`, e `FluidListRow` usa `containerColor = Color.Transparent`), nessuna chiamata diretta a `fluidSwipeActions` rimasta.
- **Prove:** `SquareThemeBackgroundTest` ora trascina davvero `seeThroughSwipe` a dito giù e ha il controllo negativo `theEngineDefaultFillIsOpaqueMidDrag` (copre davvero il caso). `ListeningStatsPageTest` è tornato identico alla base `eb6fcfd9`. `SkeletonBreathTest` invece prova solo la formula pura `skeletonBreathAt` (vedi tabella).

---

### Tabella dei difetti

| Gravità | `file:riga` | Scenario | Correzione |
|---|---|---|---|
| minore | [FriendsPanel.kt:155-156](../../../../app/src/main/java/dev/lelonio/square/ui/components/FriendsPanel.kt#L155-L156) | Stesso difetto corretto in Onboarding e Web API, sfuggito alla prima revisione: in `AddFriendField` il tasto «Aggiungi» passa insieme `enabled = !working` e `loading = working`. Durante l'invio il tasto si vela al 40% mentre gira la rotellina. | Togliere `enabled = !working` e lasciare solo `loading = working`, che blocca già il secondo tocco. |
| minore | [HomeScreen.kt:1668-1683](../../../../app/src/main/java/dev/lelonio/square/ui/home/HomeScreen.kt#L1668-L1683) | In `FriendFaces`, `FluidAvatarItem` passa sempre `image = { Artwork(...) }` anche quando `friend.avatarUrl` è nullo o vuoto: `Artwork` dipinge il suo `GeneratedCover` opaco sopra la cella, coprendo le iniziali colorate di `FluidAvatarStack` (che il rapporto dichiara attive). Inoltre `friends.take(4)` taglia la lista prima di passarla a `FluidAvatarStack`, impedendo al riquadro `+N` di comparire con più di 4 amici. | Passare `image = friend.avatarUrl?.takeIf { it.isNotBlank() }?.let { url -> { Artwork(url = url, ...) } }` e, se si vuole il conteggio `+N`, non tagliare a 4 prima di `FluidAvatarStack`. |
| minore | [PlayerScreen.kt:2483-2515](../../../../app/src/main/java/dev/lelonio/square/ui/player/PlayerScreen.kt#L2483-L2515) | Su Ripeti (`ToggleIcon` con `stateLabel != null`), il disco acceso è disegnato in `modifier.drawBehind` passato a `FluidCapsuleAction`. Dentro l'engine `modifier` sta *prima* di `fluidPressableCore`, quindi premendo Ripeti (o col fuoco da tastiera) l'icona cresce/si inclina mentre il disco dietro resta fermo, a differenza di Casuale. Inoltre `val disc by animateFloatAsState(...)` ricompone `ToggleIcon` a ogni fotogramma del passaggio di stato. | Leggere `disc.value` solo dentro `drawBehind` (senza delegato `by`), e se si vuole che il disco si muova col tasto come su Casuale chiedere all'engine uno stato o un `role`/`stateDescription` personalizzabile su `FluidCapsuleAction(selected = true)`. |
| minore | [AddToPlaylistSheet.kt:74](../../../../app/src/main/java/dev/lelonio/square/ui/player/AddToPlaylistSheet.kt#L74), [:175](../../../../app/src/main/java/dev/lelonio/square/ui/player/AddToPlaylistSheet.kt#L175) | `AddToPlaylistSheet` ora è un `FluidGlassSheet` espandibile a `FluidSheetDetent.Large`, ma `PlaylistPicker` mantiene `.heightIn(max = 360.dp)` sulla colonna scorrevole delle playlist (necessario solo nel pannello del lettore). Tirando il foglio fino in cima con molte playlist, la lista resta ferma a 360 dp con metà foglio vuoto sotto. | Aggiungere a `PlaylistPicker` un flag (es. `constrainListHeight: Boolean = true`, passato `false` da `AddToPlaylistSheet` con `Modifier.weight(1f)` sulla lista) così a `Large` l'elenco riempie il foglio. |
| minore | [JamSection.kt:195](../../../../app/src/main/java/dev/lelonio/square/ui/player/JamSection.kt#L195) | `FluidShareSheet(..., labels = LocalFluidLabels.current.viewer.share)` ripassa quello che è già il default dell'engine, e Fluidify non fornisce un `LocalFluidLabels` nelle 8 lingue: il foglio Condividi della Jam continua a parlare solo italiano/inglese, non le 8 lingue come dice [COMPONENTI.md:25](../../../../docs/piano-4.0/correzioni/COMPONENTI.md#L25) e [:132](../../../../docs/piano-4.0/correzioni/COMPONENTI.md#L132). | Allineare la frase nel rapporto (o costruire `FluidShareLabels` dalle stringhe dell'app se servono davvero le 8 lingue). |
| minore | [SkeletonBreathTest.kt:12-38](../../../../app/src/test/java/dev/lelonio/square/ui/home/SkeletonBreathTest.kt#L12-L38) | La prova verifica solo la funzione pura `skeletonBreathAt()`, non `rememberSkeletonBreath()` né `SkeletonSection`: non prova quindi che il ciclo si fermi con `users == 0` o con `LocalFluidMotionPolicy(durationScale = 0f)` (animazioni ridotte). | Aggiungere una prova Compose su `rememberSkeletonBreath()`/`SkeletonBlock` che verifichi lo stop con `allowDecorativeMotion = false` (opacità ferma a `RestAlpha`) e quando l'ultimo scheletro esce dallo schermo. |

---

### Stato dei punti della revisione precedente

- **Avviso di sessione scaduta come `FluidNotification` da 24 ore (`SessionNotice.kt:27`)** — **non chiuso** (lasciato apposta: vince la versione di `t3/fluidify-prestazioni`).
- **Wrapped: `notifications.show(...)` prima di `endShare()` (`WrappedStories.kt:303`)** — **chiuso**.
- **Ricerca: tasto «…» con `HoldsFinger` (`SearchScreen.kt:585-591`)** — **chiuso**.
- **Tinte su foto perse in Playlist e Crediti (`PlaylistScreen.kt`, `PlayerPanel.kt`)** — **chiuso**.
- **`FluidEmptyState(detail = "")` in 18 punti** — **chiuso**.
- **`SquareThemeBackgroundTest` monta lo swipe da fermo (`SquareThemeBackgroundTest.kt:106`)** — **chiuso**.
- **Traduzione e Karaoke accesi con l'accento (`TranslationToggle.kt`, `KaraokeDial.kt`)** — **chiuso**.
- **`LyricsPriorityTouch`: `onRelease` chiamato nel `finally` su annullamento (`LyricsPriorityTouch.kt:90`)** — **chiuso**.
- **Mini player: Avanti e Play/Pausa tengono il dito (`FloatingMiniPlayer.kt:330-360`)** — **chiuso**.
- **Ripeti come interruttore a due stati (`PlayerScreen.kt:2469`)** — **chiuso** per TalkBack e 8 lingue (resta il ritocco minore sul disco che non cresce alla pressione, vedi tabella).
- **Lente del Karaoke 2 dp più in basso (`KaraokeDial.kt:150` / `PlayerScreen.kt:2686`)** — **chiuso**.
- **Playlist: `enabled = chromeExpanded` vela Indietro e capsula (`PlaylistScreen.kt:981-999`)** — **chiuso**.
- **`FluidDisclosureGroup` parla solo italiano e inglese (`ListeningStatsPage.kt:338`, `:361`)** — **chiuso**.
- **Scheletri della Home: commento «Deliberately still» e pulsazione non condivisa (`HomeScreen.kt:1378`)** — **chiuso**.
- **`FluidMetricTile` con `detail = ""` e `uppercase()` senza lingua (`ListeningStatsPage.kt:579`)** — **chiuso**.
- **`enabled = !connecting` insieme a `loading = connecting` (`OnboardingScreen.kt:294`, `WebApiSetup.kt:140`)** — **chiuso** nei due file segnalati (resta lo stesso schema in `FriendsPanel.kt:155-156`, vedi tabella).
- **`rememberWrappedFileSave()` prima del provider delle notifiche (`WrappedFileSave.kt:40`)** — **non chiuso** (lasciato apposta fino all'unione con `t3/fluidify-prestazioni`, ora segnato aperto nel rapporto).
