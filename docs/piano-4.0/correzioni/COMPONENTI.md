# Migrazione dei componenti al Fluid Engine R38

Questo rapporto racconta cosa è stato aggiornato su Fluidify (ramo `t3/fluidify-componenti`, basato sull'engine R38 `2f13ea06`) per sostituire i vecchi elementi fatti a mano e i residui di Material 3 con i componenti del Fluid Engine, seguendo la lista del controllo in [`docs/piano-4.0/ricontrollo-14-12/COMPONENTI.md`](../ricontrollo-14-12/COMPONENTI.md) e la regola di Alessio (all'engine solo ciò che serve a tutte le app Pampa; ciò che è specifico di Fluidify costruito in app usando i mattoni dell'engine).

---

## 1. Cosa cambia a vista per chi usa l'app, area per area

### Componenti comuni, avvisi e schermate di supporto
- **Avviso di sessione scaduta**: al posto della vecchia striscia di vetro disegnata a mano, compare ora come una vera notifica Fluid in alto, con i due tasti «Riconnetti» e «Più tardi» integrati e chiusura pulita.
- **Salvataggio immagini Wrapped**: i vecchi fumetti grigi di sistema (`Toast`) vengono sostituiti dalle notifiche Fluid (con ripiego automatico se il contenitore delle notifiche non è attivo; resta solo da spostare il punto di collegamento in `SquareApp.kt` quando verrà unito il ramo prestazioni).
- **Dialoghi di conferma e avviso**: gli avvisi sulle modifiche playlist, sullo svuotamento dei download, sulla cancellazione della cronologia e sulla spiegazione del badge Soloist ora si chiudono con l'animazione fluida del vetro invece di sparire di colpo.
- **Foglio azioni brano/playlist (`TrackSheet`)**: è diventato un vero foglio di vetro Fluid con maniglia superiore, trascinamento col dito per chiuderlo e righe uniformi con risposta elastica al tocco.
- **Pannello Amici e scheda brano condiviso**: il campo per aggiungere un amico è ora un campo di testo Fluid con pulsante tinto e rotellina integrata; le righe amici e i pulsanti «Riproduci» e «Salva» della scheda di condivisione usano gli stessi controlli Fluid del resto dell'app.
- **Marchio «E» (contenuto esplicito)**: gli angoli del quadratino ora sono continui (`ContinuousCornerShape`), in linea con il resto del linguaggio visivo.
- **Disco del logo e dischi in transizione del lettore**: hanno lo stesso vetro e lo stesso bordo brillante dei tasti tondi veri, ma restano inerti e a piena luminosità senza sbiadire.

### Lettore e mini player
- **Mini player e pulsanti Casuale / Ripeti**: via i vecchi cerchi con l'onda grigia di Material 3; i tasti rispondono al dito con il rimbalzo elastico Fluid, mantenendo la rotellina di caricamento intorno a Play/Pausa.
- **Pulsante Crediti, pannelli Coda / Crediti / Info artista**: il tasto «Crediti» è un vero tasto di vetro Fluid da 48 dp, mentre gli stati vuoti e di caricamento usano i blocchi standard Fluid.
- **Foglio «Aggiungi a playlist»**: aperto dal lettore o dal menu di un brano, ha ora la maniglia del foglio Fluid, le altezze di aggancio (medio/grande), la chiusura col dito e righe Fluid con risposta tattile; errori e conferme usano i messaggi in linea Fluid.
- **Pannello Dispositivi («Riproduci su») e sezione Jam**: il tasto Aggiorna è un tasto di vetro Fluid, le righe dei dispositivi, «Continua sull'orologio» e le azioni Jam sono righe Fluid senza doppio vetro (così lo scorrimento resta leggero), e il foglio «Condividi» della Jam ora parla tutte e 8 le lingue dell'app.
- **Traduzione e cursore Karaoke sopra i testi**: ricostruiti in Fluidify sopra la superficie di vetro reale dell'engine e con le molle Fluid, così rispondono al dito con il bagliore liquido senza più scalare il vetro in modo scorretto e senza farsi rubare il tocco dallo scorrimento dei testi o dalla chiusura del lettore.

### Playlist, Album e Pagine Artista
- **Barra superiore chiusa allo scorrimento**: i 5 vecchi pulsanti Material 3 (Indietro, Cerca, Casuale, Scarica, Play) sono ora azioni Fluid coerenti e continue con il resto delle barre.
- **Capsula in alto a destra (Condividi + «…»)** e **tasto Indietro flottante**: la capsula è un gruppo di vetro unico dell'engine (`FluidGlassButtonGroup`) con separatore interno nativo e passaggio fluido verso il menu; il tasto Indietro sale da 42 dp a 48 dp, più comodo da toccare senza errori.
- **Pulsanti dell'intestazione**: Casuale, Salva in libreria e Tieni sull'orologio sono tasti tondi di vetro Fluid senza bordi disegnati a mano; **Play/Pausa** e **Segui / Seguito** sono ora pillole `FluidButton` (vetro tinto in evidenza su Android 13+ con contrasto garantito) che si compattano automaticamente quando ci sono più pulsanti affiancati.
- **Trascinamento per mettere in coda (`Swipe`)**: via il gesto artigianale; ora le righe usano il trascinamento nativo dell'engine con capsula a comparsa, sfondo trasparente sulla copertina sfocata e azioni TalkBack automatiche.
- **Stati vuoti, errori e permesso file locali**: usano `FluidLoadingBlock` e `FluidEmptyState` con pulsante integrato per concedere il permesso.

### Libreria, Cronologia e Statistiche
- **Libreria**: il selettore crescente/decrescente accanto a Ordina e i pulsanti Accedi / Riprova / Esci / Impostazioni abbandonano il vecchio `GlassButton`; gli avvisi «Sei offline» e «Collega la tua app Spotify» diventano `FluidInlineMessage`; la vista a lista delle raccolte usa `FluidListRow` col menu contestuale nativo.
- **Cronologia ascolti**: invece di tante schede staccate una per riga, le voci formano finalmente un'unica lista raggruppata continua (`fluidGroupedItems`), più pulita da leggere e più leggera da scorrere.
- **Statistiche di ascolto**: i riquadri Ascolti e Minuti usano le tessere metriche di vetro Fluid (`FluidMetricTile`); le sezioni apribili «Come viene calcolato» e «Importazioni recenti» usano `FluidDisclosureGroup`, dove il vetro del contenuto si stacca elasticamente dal titolo quando lo apri.

### Home, Ricerca e Soloist
- **Home**: i pulsanti degli stati disconnesso/errore usano `FluidGlassButton` e `FluidButton(Plain)`; i segnaposto durante il caricamento diventano `FluidSkeleton` (che rispetta «Riduci animazioni»); il gruppo di volti degli amici nell'intestazione diventa `FluidAvatarStack` con bersaglio comodo da 48 dp e iniziali di ripiego se manca la foto.
- **Ricerca**: anche i brani nei risultati (non più solo le ricerche recenti) usano il trascinamento nativo dell'engine per accodare, e il vecchio file `SwipeToQueue.kt` è stato eliminato del tutto. Titoli sezione, stati vuoti, pulsante «Cancella» e righe risultato (con badge «Testo» e tasto «…» portato a 48 dp) usano tutti i componenti Fluid.
- **Riga DJ di Spotify (Soloist in Home)**: ora è racchiusa in una card di vetro Fluid coerente con Cronologia e Statistiche.

### Impostazioni, Orologio (sul telefono) e Onboarding
- **Collegamento Web API e Guida iniziale (Onboarding)**: eliminati gli ultimi `OutlinedTextField` e `TextButton` di Material 3 e i vecchi `GlassButton`. Ora usano `FluidTextField`, `FluidCopyButton` (con spunta di conferma alla copia dell'indirizzo di reindirizzamento), `FluidButton` con rotellina di caricamento integrata, `FluidChip` per le 8 lingue, `FluidInlineMessage` per le note importanti, `FluidListRow` per la scheda Dashboard e `FluidBackHandler` per il tasto Indietro.
- **Impostazioni**: il profilo Spotify, i crediti (autore e Square) e tutte le righe etichetta/valore (`InfoRow`) usano `FluidListRow` e `FluidRowValue`; se il valore è lungo o il testo del telefono è ingrandito (dal 130% in su, incluso il 200%), il valore scende automaticamente sotto l'etichetta così nulla si taglia. Le Licenze dell'app diventano un `FluidDisclosureGroup` richiudibile e tutte le note esplicative passano a `FluidSectionFootnote`.
- **Impostazioni → Orologio**: «Novità della versione» diventa un `FluidDisclosureGroup`, la riga di ricerca orologio usa `FluidListRow` con `FluidSpinner` e tutte le note passano a `FluidSectionFootnote`.

### Orologio (Wear OS)
- **Schermata Volume**: l'arco a 270° non è più disegnato a mano su `Canvas`, ma usa `FluidEdgeLevelArc` di `engine-wear`, con il bordo luminoso sul perimetro reale del quadrante identico a `VolumeOverlay`.
- **Schermata Aggiungi a playlist**: lo spinner di caricamento sulla riga selezionata usa `FluidSpinner` al posto del `CircularProgressIndicator` di Wear Material 3.

---

## 2. Tabella completa dei 49 elementi (+ pulizie)

Legenda stato:
- **Fatto** = migrato al componente dell'engine su questo ramo;
- **Fatto in Fluidify** = costruito in app usando direttamente i mattoni dell'engine (regola di Alessio);
- **Rimandato** = lasciato volutamente per un requisito dell'engine (`FY-67…71`), per un altro ramo parallelo (`SquareApp.kt` / `SoloistSettings.kt`) o per modulo non incluso (`engine-widget`);
- **Lasciato voluto** = comportamento scelto intenzionalmente da Alessio o dalle decisioni di `SALTO-ESTETICO.md` (da non rifare).

### Lettore (10 elementi)

| # | Elemento e file | Esito | Dettaglio / Motivo |
|---|---|---|---|
| 1 | `FloatingMiniPlayer.kt` — 2 `IconButton` M3 (Avanti, Play/Pausa) | **Fatto** | Passati a `FluidCapsuleAction`, mantenendo lo spinner di buffering e il bersaglio tattile. |
| 2 | `PlayerScreen.kt` — `ToggleIcon` Casuale/Ripeti (`IconButton` M3) | **Fatto** | Passato a `FluidCapsuleAction(selected = active, size = 48.dp)`. |
| 3 | `PlayerPanel.kt` — `InfoButton` Crediti (vecchio `GlassButton`) | **Fatto** | Passato a `FluidGlassIconButton(size = 48.dp, selected = selected)`. |
| 4 | `PlayerScreen.kt` — `KaraokeBadge` sopra copertina/video | **Rimandato (FY-67)** | Usa la tinta su foto `controlTintOnPhoto()`; aspetta le tinte su foto nell'engine (FY-67). |
| 5 | `AddToPlaylistSheet.kt` — portale generico e `PlaylistRow` a mano | **Fatto** | Migrato a `FluidGlassSheet` (detent e maniglia), `FluidListRow`, `FluidInlineMessage`, `FluidEmptyState`. |
| 6 | `DevicePicker.kt` — Aggiorna, `DeviceRow`, «Continua sull'orologio», stati | **Fatto** | `FluidGlassIconButton` 44 dp, `FluidListRow` senza doppio vetro, `FluidLoadingBlock`, `FluidInlineMessage`, `FluidEmptyState`. |
| 7 | `PlayerPanel.kt` (`EmptyPanel`), `CreditsView.kt`, `ArtistInfoView.kt` | **Fatto** | Migrati a `FluidEmptyState` e `FluidLoadingBlock`. |
| 8 | `TranslationToggle.kt` — tasto Traduzione sopra i testi | **Fatto in Fluidify** | Ex FY-58: costruito con `LyricsPriorityTouch.kt` + `Modifier.glassControlSurface(interactive = true)` + `FluidMotion.snappy()` + `LocalFluidHaptics` + bersaglio 48 dp. |
| 9 | `PlayerPanel.kt` — `QueueList` / `QueueHandle` (riordino con maniglia) | **Rimandato (FY-69)** | Aspetta la maniglia dedicata su `fluidReorderable` nell'engine (FY-69). |
| 10 | `KaraokeDial.kt` — cursore verticale Karaoke sopra i testi | **Fatto in Fluidify** | Ex FY-55: ricostruito su `Modifier.glassControlSurface(interactive = true)` + `LyricsPriorityTouch.kt` + `FluidMotion.snappy()` + `LocalFluidHaptics`, mantenendo tutta la semantica slider/tastiera. |

### Libreria, Playlist, Cronologia e Statistiche (12 elementi)

| # | Elemento e file | Esito | Dettaglio / Motivo |
|---|---|---|---|
| 11 | `PlaylistScreen.kt` — 5 `IconButton` M3 nella barra chiusa | **Fatto** | Migrati a `FluidCapsuleAction` con `LocalFluidIconSize`, mantenendo `if (!barActive)` e `stateDescription`. |
| 12 | `PlaylistScreen.kt` — `GlassCapsule`, `CapsuleAction`, `CapsuleFace` | **Fatto** | Migrati a `FluidGlassButtonGroup(Compact)` + `FluidGlassButtonGroupItem` + `FluidGlassButtonGroupSeparator`; `CapsuleFace()` aggiornata a 48 dp per il morph in `SquareApp.kt`. |
| 13 | `PlaylistScreen.kt` — Indietro flottante (42 dp) e `CircleAction` | **Fatto** | Migrati a `FluidGlassIconButton` (48 dp per Indietro, 52 dp per `CircleAction`); rimosso `.border` manuale. |
| 14 | `PlaylistScreen.kt` — pillola Play/Pausa e `FollowPill` | **Fatto** | Migrati a `FluidButton` (`Filled` per Play e Segui, `Tinted` per Seguito; `Medium` quando `tight = extras >= 2`). |
| 15 | `PlaylistScreen.kt` — `StatusBox` (caricamento, permesso, errore, vuoto) | **Fatto** | Migrato a `FluidLoadingBlock` e `FluidEmptyState` (con azione integrata per il permesso file locali). |
| 16 | `PlaylistScreen.kt` + `SwipeToQueue.kt` — trascinamento a sinistra | **Fatto** | Migrato a `FluidSwipeActionsContainer` + `Modifier.fluidSwipeActions(..., fill = Color.Transparent)`; `SwipeToQueue.kt` eliminato. |
| 17 | `PlaylistScreen.kt` — `DownloadAction` (download interrompibile) | **Rimandato (FY-68)** | Aspetta lo stato `Working` interrompibile di `FluidActionButton` nell'engine (FY-68). |
| 18 | `LibraryScreen.kt` — `LibraryDirectionSwitch` e `GlassAction` | **Fatto** | Migrati a `FluidGlassIconButton(48.dp, selected)` (con `Role.Switch`/`ToggleableState`) e `FluidGlassButton`. |
| 19 | `LibraryScreen.kt` — `Notice` (offline / collega app Spotify) | **Fatto** | Migrato a `FluidInlineMessage` con `action` e `onClick`. |
| 20 | `LibraryScreen.kt` — stati disconnesso/errore e `ListRow` | **Fatto** | Migrati a `FluidEmptyState`, `FluidButton(Plain)` e `FluidListRow(contextActions = ...)`. |
| 21 | `ListeningHistoryPage.kt` — un `FluidListGroup` per riga | **Fatto** | Migrato a `LazyListScope.fluidGroupedItems`. |
| 22 | `ListeningStatsPage.kt` — `PartialNotice`, `DetailToggle`, `Metric` | **Fatto (con nota su `PartialNotice`)** | `DetailToggle` → `FluidDisclosureGroup`; `Metric` → `FluidMetricTile(glass = true)`; `PartialNotice` resta sul mattone `Modifier.glassSurface(..., GlassRole.Floating)` perché `FluidFloatingCapsule` e `FluidCard`/`Surface` intercettano i tocchi destinati alle righe che scorrono sotto (vedi sezione 3). |

### Home, Ricerca e Componenti comuni (11 elementi)

| # | Elemento e file | Esito | Dettaglio / Motivo |
|---|---|---|---|
| 23 | `SquareApp.kt` — `BarSearchField` (`BasicTextField`) | **Rimandato (altro ramo)** | `SquareApp.kt` è in carico all'agente parallelo sul ramo `t3/fluidify-prestazioni`. |
| 24 | `SessionNotice.kt` — `SessionExpiredNotice` su `GlassSurface` | **Fatto** | Migrato a `LocalFluidNotificationHostState.current` (`FluidNotification` in alto con `inlineActions`) con ripiego `FluidInlineMessage(glass = true)`; nessun chiamante usa più `GlassSurface(...)` (`GlassSurface.kt` resta intatto per FY-67). |
| 25 | 7 `Toast` di sistema (`WrappedFileSave`, `WrappedStories`, `SquareApp`, `MainActivity`) | **Fatto (3/7 qui; 4 altrove)** | I 3 Toast di Wrapped passano a `FluidNotification.result(...)` con fallback; i 3 in `SquareApp.kt` spettano al ramo prestazioni (con spostamento di `rememberWrappedFileSave()` sotto il provider), e `MainActivity.kt:101` è fuori dall'host Compose. |
| 26 | `TrackSheet.kt` — foglio azioni brano/playlist | **Fatto** | Migrato internamente a `FluidGlassSheet` + `FluidHairline` + `FluidListRow`, preservando la firma per `SquareApp.kt`. |
| 27 | `FriendsPanel.kt` — `AddFriendField`, stato vuoto, `FriendRow` | **Fatto** | Migrati a `FluidTextField(glass = false)` + `FluidButton(Tinted, loading)`, `FluidInlineMessage`, `FluidListRow`. |
| 28 | `SharedTrackCard.kt` — `CardButton` | **Fatto** | Migrato a `FluidButton(Filled / Tinted)`. |
| 29 | `ExplicitMark.kt` — `RoundedCornerShape(3.dp)` | **Fatto** | Sostituito con `ContinuousCornerShape(3.dp)`. |
| 30 | `HomeScreen.kt` — `GlassAction`, stati disconnesso/errore, `SkeletonSection`, `FriendFaces` | **Fatto** | Migrati a `FluidGlassButton`, `FluidEmptyState` + `FluidButton(Plain)`, `FluidSkeleton`, `FluidAvatarStack`. |
| 31 | `SearchScreen.kt` — `SwipeToQueue`, `StatusBox`, titoli, `ResultRow` + badge + «…» | **Fatto** | Migrati a `Modifier.fluidSwipeActions(..., fill = Color.Transparent)`, `FluidLoadingBlock`/`FluidEmptyState`, `FluidSectionHeader` + `FluidButton(Plain)`, `FluidListRow` + `FluidStatusBadge` + `FluidCapsuleAction` (48 dp). |
| 32 | `GlassButton.kt` + `Wordmark.kt` — vecchio `GlassButton`, disco inerte e tinte su foto | **Fatto in parte + FY-67** | Costruito `InertGlassDisc` in Fluidify (chiude ex FY-52 su `RoundGlassButton(isInteractive = false)` e `AppPlate`); rimosso `GlassButton` da ogni altro chiamante tranne `DownloadAction` (FY-68); le tinte su foto aspettano FY-67. |
| 33 | `FluidAlert` condizionali (`PlaylistEditAlert`, `SettingsScreen` ×2, `SoloistBadge`; più `SquareApp` ×3 e `SoloistSettings` ×1) | **Fatto sui file di questo ramo** | I 4 dialoghi nei file di nostra competenza sono passati a `FluidAlert(item = ...)`; i 3 in `SquareApp.kt` spettano al ramo prestazioni e quello in `SoloistSettings.kt` è su altro ramo aperto. |

### Impostazioni e Onboarding (9 elementi)

| # | Elemento e file | Esito | Dettaglio / Motivo |
|---|---|---|---|
| 34 | `WebApiSetup.kt` — `OutlinedTextField`, 2 `TextButton` M3, `GlassButton` | **Fatto** | Migrati a `FluidTextField(glass = false)`, `FluidCopyButton(expireAfter = null)`, `FluidButton(Plain)` e `FluidButton(Filled, loading)`. |
| 35 | `OnboardingScreen.kt` — `BackHandler`, 2 `TextButton` M3, 3 `GlassButton` | **Fatto** | Migrati a `FluidBackHandler`, `FluidButton(Plain)`, `FluidCopyButton(expireAfter = null)`, `FluidGlassIconButton(48.dp)`, `FluidButton(Filled, loading)`. |
| 36 | `OnboardingScreen.kt` — scheda Dashboard, `LanguageChips`, `Note` | **Fatto** | Migrati a `FluidListGroup` + `FluidListRow`, `FluidChip`, `FluidInlineMessage`. |
| 37 | `SettingsScreen.kt` — `Licences` | **Fatto** | Migrato a `FluidDisclosureGroup` con riepilogo del numero di licenze e righe `InfoRow`. |
| 38 | `SettingsScreen.kt` — `InfoRow` | **Fatto** | Migrato a `FluidListRow` + `FluidRowValue` (con passaggio automatico a `subtitle` per valori lunghi o scala testo ≥ 130%). |
| 39 | `SettingsScreen.kt` — riga profilo Spotify e `CreditRow` | **Fatto** | Migrati a `FluidListRow(leadingTile = false, disclosure = false)` con freccia `ArrowUpRight` nello slot `badge`. |
| 40 | `WatchSettings.kt` — `WhatsNewRow` e `ProgressRow` | **Fatto** | Migrati a `FluidDisclosureGroup` e `FluidListRow` con `FluidSpinner` in `leading`. |
| 41 | `SettingsScreen.kt` + `WatchSettings.kt` — note esplicative (`Text` nudi) | **Fatto sui file di questo ramo** | Tutte le note di `SettingsScreen.kt` (11 punti, incluso il conto alla rovescia di `SleepTimerSection`) e `WatchSettings.kt` (3 punti) passate a `FluidSectionFootnote`; `SoloistSettings.kt` non toccato perché su altro ramo. |
| 42 | `SettingsScreen.kt` — `WidgetSection` | **Rimandato (`engine-widget`)** | Il modulo `engine-widget` non è incluso in `engine.properties`: richiede scelta di Alessio prima di aggiungerlo (la nota esplicativa è comunque passata a `FluidSectionFootnote`). |

### Soloist (3 elementi)

| # | Elemento e file | Esito | Dettaglio / Motivo |
|---|---|---|---|
| 43 | `SoloistDj.kt` — `SoloistDjRow` | **Fatto** | Migrato a `FluidListGroup(glass = true)` + `FluidListRow`, mantenendo il controllo `SoloistFront.active` e il colore d'errore sul sottotitolo. |
| 44 | `SoloistBadge.kt` — `SoloistPlayerBadge` | **Rimandato (FY-67) + Avviso fatto** | La pillola usa `playerControlGlass` sopra foto/video e aspetta FY-67; il dialogo al tocco è stato migrato a `FluidAlert(item = ...)`. |
| 45 | `JamSection.kt` — titolo, `JamRow`, `FluidShareSheet` | **Fatto** | Migrati a `FluidSectionHeader`, `FluidListRow` (senza doppio vetro dentro `DevicePicker`) e `FluidShareSheet(..., labels = LocalFluidLabels.current.viewer.share)` per le 8 lingue. |

### Orologio (Wear OS) (4 elementi)

| # | Elemento e file | Esito | Dettaglio / Motivo |
|---|---|---|---|
| 46 | `VolumeScreen.kt` — arco volume disegnato su `Canvas` | **Fatto** | Sostituito con `FluidEdgeLevelArc(level = level, startAngle = 135f, sweepAngle = 270f)`. |
| 47 | `MoreScreen.kt`, `WatchDownloadsScreen.kt`, `ContextScreen.kt` — 10 `SwitchButton` Wear M3 | **Rimandato (FY-70)** | Aspettano `FluidWearToggleRow` in `engine-wear` (FY-70). |
| 48 | `LikeActions.kt` — `UnlikeDialog` (`AlertDialog` Wear M3) | **Rimandato (FY-71)** | Aspetta il dialogo di conferma Fluid in `engine-wear` (FY-71). |
| 49 | `AddToPlaylistScreen.kt` — `CircularProgressIndicator` + `SuccessConfirmationDialog` | **Fatto spinner / Rimandato conferma (FY-71)** | `CircularProgressIndicator` sostituito con `FluidSpinner(size = WearDimens.PillIcon)`; `SuccessConfirmationDialog` aspetta FY-71. |

### Pulizia import Material 3 inutilizzati

| File | Esito | Dettaglio |
|---|---|---|
| `FullScreenVideo.kt` | **Fatto** | Rimossi gli import inutilizzati `Slider` e `SliderDefaults`. |
| `PlayerPanel.kt` | **Fatto** | Rimossi gli import inutilizzati `AlertDialog`, `OutlinedTextField` e `TextButton`. |
| `PlaylistScreen.kt` | **Fatto** | Rimossi gli import inutilizzati `OutlinedTextField` e `IconButton`. |

### Casi voluti (lasciati intatti)

| Elemento | Esito | Motivo della scelta |
|---|---|---|
| Interfaccia AirPods (`ui/airpods/`, capsula) | **Lasciato voluto** | Scelta esplicita di Alessio (stile LibrePods) e fuori dal perimetro di questo ramo. |
| Barra azioni lettore su tablet ≥ 840 dp (`PlayerScreen.kt`) | **Lasciato voluto** | Da `SALTO-ESTETICO.md`: tutti i pannelli possono restare chiusi, a differenza di `FluidGlassTabs`. |
| Tre dischi separati Precedente / Play / Successivo (`PlayerScreen.kt`) | **Lasciato voluto** | Da `SALTO-ESTETICO.md`: il tasto Play è volutamente più grande e staccato. |
| Tasti «Salva la chiave» e «Dimentica e ricollega» (`SoloistGuideSheet.kt`) | **Lasciato voluto** | Da `SALTO-ESTETICO.md` (e file su altro ramo aperto). |
| Riga rossa per errori lunghi (`FieldErrorStyle.kt`, `WatchInstallRows.kt`) | **Lasciato voluto** | La pillola d'errore taglia a 2 righe; aspetta SE-5. |
| Onda Soloist senza inclinazione pagina (`SoloistReady.kt`) | **Lasciato voluto** | Inclinare scalerebbe nodi di vetro; aspetta SE-1. |
| Conteggio Libreria visibile durante la ricerca (`LibraryScreen.kt`) | **Lasciato voluto** | Nasconderlo farebbe saltare la riga del selettore Ordina al primo carattere. |
| `RoundedCornerShape` durante il morph tablet (`NowPlayingPanel.kt`) | **Lasciato voluto** | Usato solo nei fotogrammi di movimento per non ricalcolare `ContinuousCornerShape` a ogni fotogramma. |
| `GlassProgressBar` nel pannello laterale tablet (`GlassProgressBar.kt`) | **Lasciato voluto** | Serve solo alla trasformazione da linea sottile a barra del lettore. |
| `PlayerTile` sull'orologio e `HomeTopBar` (`HomeScreen.kt`) | **Lasciato voluto** | Layout dedicati (copertina + 3 tasti su Wear; logo + capsula AirPods in Home). |

---

## 3. Cosa è stato costruito in Fluidify con i mattoni dell'engine

Seguendo la regola di Alessio (non appesantire l'engine con controlli utili solo a Fluidify), quattro esigenze specifiche sono state realizzate in app appoggiandosi direttamente alle primitive dell'engine R38:

1. **Disco di vetro inerte (`InertGlassDisc` in `GlassButton.kt`, usato da `RoundGlassButton(isInteractive = false)` e `AppPlate` in `Wordmark.kt` — ex FY-52)**
   - Usa direttamente `Modifier.glassControlSurface(interactive = false, shape = CircleShape, ...)` con le stesse ottiche dei tasti di vetro dell'engine, ma senza click né attenuazione da disabilitato: così la piastra dietro il logo in Home e i dischi durante il morph del lettore hanno lo stesso vetro brillante dei tasti veri.
2. **Presa prioritaria del tocco sopra i testi (`LyricsPriorityTouch.kt` + `TranslationToggle.kt` — ex FY-58)**
   - Un modificatore compatto dedicato ai controlli fluttuanti sopra i testi sincronizzati che intercetta il tocco su `PointerEventPass.Initial` (impedendo a scorrimento testi e chiusura lettore di rubarlo), lasciando poi scorrere l'evento sul `PointerEventPass.Final` così la superficie `Modifier.glassControlSurface(interactive = true)` dell'engine riceve il bagliore e il rimbalzo elastico nativo senza mai scalare il vetro con `graphicsLayer`. Mantiene bersaglio da 48 dp, `FluidMotion.snappy()` (che rispetta «Riduci animazioni»), `LocalFluidHaptics` e semantica `Role.Switch`.
3. **Cursore verticale Karaoke (`KaraokeDial.kt` — ex FY-55)**
   - Ricostruito in Fluidify sugli stessi mattoni (`Modifier.glassControlSurface(interactive = true)` + `LyricsPriorityTouch.kt` + molle `FluidMotion.snappy()` + `LocalFluidHaptics`), conservando l'apertura a capsula verticale, la chiusura automatica dopo inattività e tutta la semantica slider/tastiera/TalkBack già coperta da `I13PlayerAccessibilityTest`.
4. **Avviso fluttuante trasparente ai tocchi (`PartialNotice` in `ListeningStatsPage.kt`)**
   - Provando sia `FluidFloatingCapsule` sia `FluidCard`/`FluidInlineMessage`, entrambi intercettano i tocchi sul proprio riquadro (`detectTapGestures {}` / Material 3 `Surface`), bloccando il click sulle righe della lista che scorrono sotto l'avviso (fatto emerso subito in `ListeningStatsPageTest`). `PartialNotice` resta quindi costruito direttamente su `Modifier.glassSurface(..., GlassDefaults.floatingTint(), NoticeShape, GlassRole.Floating)` dell'engine: ha il vetro fluttuante live sopra le righe ma lascia passare ogni tocco.

---

## 4. Prove cambiate

Solo **2 file di prova** sono stati aggiornati, entrambi per rispecchiare un comportamento nuovo e intenzionale dei componenti dell'engine:

1. **`app/src/test/java/dev/lelonio/square/ui/library/stats/ListeningStatsPageTest.kt`**
   - *Cosa è cambiato*: tre verifiche sulle etichette dei riquadri Ascolti/Minuti (`"Minutes on this device"`, `"Ascolto"`, `"Minuto su questo dispositivo"`) usano `ignoreCase = true`.
   - *Perché è giusto*: `FluidMetricTile` dell'engine trasforma intenzionalmente l'etichetta in maiuscolo (`label.uppercase()`) come didascalia metrica. La prova continua a verificare che singolare e plurale restino esatti (`ASCOLTO` vs `ASCOLTI`, `MINUTO SU QUESTO DISPOSITIVO` vs `MINUTI…`), solo senza fallire sulle maiuscole.
2. **`app/src/test/java/dev/lelonio/square/ui/theme/SquareThemeBackgroundTest.kt`**
   - *Cosa è cambiato*: `swipeToQueueRowDoesNotPaintTheOpaqueBackground` ora monta `Modifier.fluidSwipeActions(..., fill = Color.Transparent)` invece del vecchio `SwipeToQueue` (che è stato eliminato).
   - *Perché è giusto*: mantiene attiva la stessa verifica sui pixel (nessuna fascia opaca sopra la copertina sfocata) sul nuovo componente nativo dell'engine usato da `PlaylistScreen` e `SearchScreen`.

---

## 5. Esiti delle corse sulla VM

Tutte le corse sono state lanciate tramite `gradle-slots` con Java 21, `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`, `-Pkotlin.daemon.jvmargs=-Xmx4096m`, `--max-workers=2`, `--no-daemon --no-watch-fs --no-build-cache --continue` e `bash gradlew.lf`.

### Corse mirate per area

| Corsa | Area verificata | Esito | Durata | Picco RAM |
|---|---|---|---:|---:|
| `fy-comp-step1-2` | Componenti comuni, `PlaylistEditAlert`, Wrapped | **PASS** | 110 s | 5.199 MB |
| `fy-comp-step2` | Lettore, mini player, `KaraokeDial`, `TranslationToggle`, Dispositivi | **PASS** | 52 s | 4.014 MB |
| `fy-comp-step3` | `PlaylistScreen` (download, ricerca, artista, modifica, navigazione) | **PASS** | 77 s | 2.795 MB |
| `fy-comp-step4` / `4-2` / `4-3` | Libreria, Cronologia, Statistiche (scoperto e risolto il blocco tocchi su `PartialNotice`) | **PASS** (`4-3`) | 51 s | 2.342 MB |
| `fy-comp-step5` | Home, Ricerca, Soloist DJ/Jam/Badge, `SquareThemeBackgroundTest` | **PASS** | 86 s | 2.666 MB |
| `fy-comp-step6-2` | Impostazioni, Orologio-Impostazioni, Web API, Onboarding | **PASS** | 126 s | 2.648 MB |
| `fy-comp-step7` | Wear OS (`:wear:testDebugUnitTest`, inclusi `SheetScreenshots`) | **PASS** | 87 s | 2.653 MB |

### Corse complete finali

1. **Corsa completa CON Soloist (`fy-comp-con-soloist-2`) — PASS (exit 0)**
   - **Comando**: `-Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a :app:assembleDebug :wear:assembleDebug :app:checkReleaseManifestComponents :wear-protocol:test :soloist:testDebugUnitTest :core:testDebugUnitTest :wear:testDebugUnitTest :app:testDebugUnitTest`
   - **Metriche**: durata **1.052 s** (17 min 31 s), attesa in coda **0 s**, picco RAM **16.338 MB**.
   - **Artefatti e controllo manifest D7**:
     - `:app:assembleDebug` → OK (`app-debug.apk`, 66 MB; non installato, certificato VM);
     - `:wear:assembleDebug` → OK (`wear-debug.apk`, 146 MB; non installato, certificato VM);
     - `:app:checkReleaseManifestComponents` (D7) → **PASS** (`app/build/manifest-components/release.txt` verificato).
   - **Conteggi da XML JUnit**:

     | Modulo | Classi | Prove | Fallite | Errori | Saltate | Esito |
     |---|---:|---:|---:|---:|---:|---|
     | `:wear-protocol:test` | 15 | 97 | 0 | 0 | 0 | **PASS** |
     | `:soloist:testDebugUnitTest` | 17 | 188 | 0 | 0 | 0 | **PASS** |
     | `:core:testDebugUnitTest` | 16 | 62 | 0 | 0 | 0 | **PASS** |
     | `:wear:testDebugUnitTest` | 40 | 203 | 0 | 0 | 0 | **PASS** |
     | `:app:testDebugUnitTest` | 351 | 2.681 | 0 | 0 | 0 | **PASS** |
     | **Totale** | **439** | **3.231** | **0** | **0** | **0** | **PASS** |

   - *(Nota d'ambiente: un primo tentativo `fy-comp-con-soloist` alle 17:26 si era interrotto per disco pieno della VM — `No space left on device` sulla cache locale `.gradle/9.3.0/fileHashes/resourceHashesCache.bin`, causando il fallimento di `:wear:testDebugUnitTest` e di altri task. Dopo la liberazione del disco e la pulizia della sola cartella rigenerabile `.gradle/` di questo worktree, `fy-comp-con-soloist-2` è passata tutta al primo colpo, comprese le due prove note instabili.)*

2. **Corsa completa SENZA Soloist (`fy-comp-senza-soloist` + `fy-comp-senza-soloist-rilancio`) — VERDE dopo rilancio ambientale**
   - **Corsa principale (`fy-comp-senza-soloist`)**: `:app:checkReleaseManifestComponents :app:testDebugUnitTest :wear:testDebugUnitTest`
     - **Metriche**: durata **700 s** (11 min 39 s), attesa in coda **0 s**, picco RAM **8.048 MB**, exit 1.
     - `:app:checkReleaseManifestComponents` (D7) → **PASS**.
     - `:wear:testDebugUnitTest` → **40 classi, 203 prove, 0 fallite, 0 errori, 0 saltate — PASS**.
     - `:app:testDebugUnitTest` → **351 classi, 2.681 prove**: **2.656 passate** e **25 fallite**, **tutte e 25** per lo stesso errore di sistema della VM (`ShadowFileObserver.java:50` → `LinuxWatchService.java:62`: *User limit of inotify instances reached*), su 6 classi Robolectric:
       - `C14LibraryDuplicatesTest` (3/3),
       - `I09CollectionSearchUiTest` (7/7),
       - `I09DownloadStatusUiTest` (4/4),
       - `L9ArtistPageUiTest` (4/4),
       - `SaltoLibrarySearchSortTest` (6/6),
       - `L10SearchPagingUiTest` (1/1).
     - **0 fallimenti** di logica, layout o accessibilità.
   - **Rilancio mirato delle 6 classi colpite da `inotify` (`fy-comp-senza-soloist-rilancio`) — PASS (exit 0)**:
     - **Metriche**: durata **38 s**, attesa in coda **0 s**, picco RAM **2.064 MB**.
     - **Conteggi da XML JUnit**: **6 classi, 25 prove, 0 fallite, 0 errori, 0 saltate** (`C14LibraryDuplicatesTest` 3, `I09CollectionSearchUiTest` 7, `I09DownloadStatusUiTest` 4, `L9ArtistPageUiTest` 4, `SaltoLibrarySearchSortTest` 6, `L10SearchPagingUiTest` 1).
   - **Totale coperto senza Soloist**: **391 classi, 2.884 prove, 0 fallimenti di codice** (e le stesse 6 classi erano già passate anche nella corsa completa con Soloist).

### Commit sul ramo `t3/fluidify-componenti`

| Hash | Area |
|---|---|
| `cd5ff171` | Componenti comuni: avvisi, notifiche, fogli e disco di vetro inerte |
| `26318167` | Lettore e mini player: tasti Fluid, fogli, dispositivi, `KaraokeDial` e `TranslationToggle` |
| `ff83b1d9` | Playlist: tasti Fluid, capsula, Play/Segui, stati vuoti e swipe nativo |
| `ef8dcc30` | Libreria, Cronologia e Statistiche: tasti Fluid, `FluidInlineMessage`, `fluidGroupedItems`, `FluidDisclosureGroup` e `FluidMetricTile` |
| `35e04d0f` | Home, Ricerca e Soloist: tasti Fluid, scheletri, avatar, swipe nativo, righe DJ/Jam e avviso badge |
| `d0e3d390` | Impostazioni, Orologio e Onboarding: `FluidTextField`, `FluidCopyButton`, `FluidChip`, `FluidRowValue`, `FluidDisclosureGroup` e `FluidSectionFootnote` |
| `e7a47653` | Orologio (Wear OS): `FluidEdgeLevelArc` sul volume e `FluidSpinner` in Aggiungi a playlist |

---

## 6. Cosa guardare sul telefono e sul tablet

Una volta installato un APK firmato dal PC (non quelli della VM), ecco le schermate e i controlli pratici da verificare dal vivo:

### Tema chiaro, tema scuro e testo al 200%
1. **Impostazioni (Account, Riproduzione, App, Orologio, Informazioni)**
   - Controllare `InfoRow` con testi lunghi (es. qualità automatica, spazio download, stato orologio) sia a testo normale sia col carattere di sistema al **200%**: a testo normale etichetta e valore devono stare sulla stessa riga; al 200% o con valori lunghi il valore deve andare pulitamente a capo sotto l'etichetta, senza tagli o sovrapposizioni.
   - Aprire e chiudere **Licenze** (in Informazioni) e **Novità** (in Orologio): il pannello del contenuto deve aprirsi e richiudersi col movimento fluido del vetro di `FluidDisclosureGroup`.
   - Controllare **Timer di spegnimento**: quando è attivo, la nota sotto il gruppo deve aggiornare il conto alla rovescia ogni secondo.
2. **Onboarding e collegamento Web API**
   - Scorrere i 5 passi: controllare i chip delle 8 lingue su telefono stretto al 200% di testo, il campo Client ID (`FluidTextField`), il pulsante **Copia** dell'indirizzo di reindirizzamento (deve mostrare la spunta di conferma), il pulsante **Accedi con Spotify** mentre attende il browser (rotellina dentro il tasto) e il tasto **Indietro** di sistema (`FluidBackHandler`).
3. **Playlist, Album e Pagina Artista**
   - Scorrere una playlist lunga fino a chiudere l'intestazione: verificare che i 5 tasti della barra chiusa rispondano bene e che a intestazione aperta i tasti invisibili della barra chiusa non blocchino mai il tocco sul tasto Scarica o Salva in libreria.
   - Aprire il menu **«…»** dalla capsula in alto a destra e poi chiuderlo: la transizione di ritorno sulla capsula (`FluidGlassButtonGroup` ↔ `CapsuleFace`) deve essere continua, senza salti di altezza.
   - Su una pagina artista (dove accanto a Play ci sono sia Casuale sia Segui/Seguito), controllare su telefono stretto che i pulsanti non si schiaccino né vadano fuori schermo; verificare il contrasto di Play e del tasto Indietro (ora 48 dp) su una copertina molto chiara e su una molto scura.
   - Trascinare a sinistra una riga brano per aggiungerla in coda: lo sfondo della riga deve restare trasparente sopra la copertina sfocata (niente rettangolo grigio/nero pieno).
4. **Lettore, Mini Player, Testi e Dispositivi**
   - Nel **mini player** toccare Avanti e Play/Pausa: il tocco non deve aprire il lettore a schermo intero e la rotellina di buffering deve restare centrata attorno a Play/Pausa.
   - Nel **lettore → Testi**: toccare **Traduzione** e trascinare verticalmente il **cursore Karaoke** su un brano con testi sincronizzati: lo scorrimento dei testi sotto e il gesto di chiusura del lettore non devono mai rubare il dito, e il vetro deve illuminarsi al contatto senza sgranare.
   - Aprire **Aggiungi a playlist** dal lettore e dal menu di un brano: trascinare verso il basso la maniglia per chiudere il foglio.
   - Aprire **Dispositivi («Riproduci su»)** e (con Soloist attivo) la sezione **Jam**: verificare che non ci sia doppio vetro sulle righe, che lo slider volume resti subito sotto il solo dispositivo attivo, e che il foglio **Condividi** della Jam mostri le etichette nella lingua scelta nell'app.
5. **Home, Libreria, Cronologia e Statistiche**
   - In **Home**: controllare gli scheletri di caricamento (anche con «Riduci animazioni» acceso nelle impostazioni Android), il mosaico volti **Amici** nell'intestazione (tocco facile e pannello Amici con nuovo campo di testo) e, con Soloist attivo, la card di vetro del **DJ di Spotify**.
   - In **Libreria**: provare gli avvisi offline / Web API (`FluidInlineMessage`), il tasto ordinamento crescente/decrescente, e la vista a lista (pressione lunga su una playlist per aprire il menu contestuale).
   - In **Cronologia ascolti**: scorrere l'elenco per apprezzare la lista raggruppata continua unica al posto delle card staccate.
   - In **Statistiche di ascolto**: verificare le tessere Ascolti/Minuti, l'apertura di «Come viene calcolato» e «Importazioni recenti», e toccare una riga che si trova vicino all'avviso fluttuante in basso (l'avviso non deve bloccare il tocco).
6. **Sul tablet (orizzontale e verticale)**
   - Verificare che la larghezza di lettura di Playlist, Ricerca, Cronologia e Statistiche resti ben centrata accanto al pannello laterale del lettore, che la barra orizzontale del lettore (≥ 840 dp) sia rimasta intatta come da scelta di Alessio, e che i fogli (`TrackSheet`, `AddToPlaylistSheet`) si aprano centrati e leggibili.
7. **Sull'orologio (Wear OS)**
   - Aprire la schermata **Volume** e girare la ghiera / premere i due tasti: l'arco sul bordo con alone deve corrispondere esattamente a `VolumeOverlay`.
   - Aggiungere un brano a una playlist sull'orologio: verificare il nuovo `FluidSpinner` sulla riga mentre salva.
