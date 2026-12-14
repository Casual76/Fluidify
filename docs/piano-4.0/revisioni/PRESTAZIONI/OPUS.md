# Controllo finale: prestazioni, pillola e vetro (Opus 5.5, high)

14/12/2026 sera. Ramo `t3/fluidify-prestazioni` a `83714111` (terzo giro). Sola lettura.

**Verdetto: pronto con ritocchi.**

Tutti gli 8 punti del ricontrollo sono chiusi. Il terzo giro non ha introdotto difetti gravi né medi. Restano due cose minori, nessuna delle quali blocca l'unione. Ho solo letto il codice, senza build e senza dispositivi.

### Difetti

| Gravità | Dove | Scenario | Correzione |
|---|---|---|---|
| minore | `app/src/main/java/dev/lelonio/square/ui/SessionNotice.kt:100-106` | Dopo che l'app chiude la scheda, l'engine la tiene in coda finché l'animazione di uscita non finisce (circa 300 ms, e resta in pausa con l'app in sottofondo). Se in quella finestra `expired` torna vero, `Handed.of` si aggancia alla scheda vecchia, che ha già l'esito `Dismissed`. Il ciclo chiama allora `currentDismiss()`, cioè «Più tardi», e la sessione scaduta non viene più segnalata. Con `ActionPerformed` invece il ciclo esce senza mostrare niente. Oggi ci si arriva solo con la guida aperta e chiusa in un attimo, oppure con `connecting` che va avanti e indietro: è improbabile, ma il nuovo `!guideOpen` è una strada in più. | Segnare quando la chiusura l'ha fatta l'app (un flag nel ramo `!expired`). Nel ciclo, se `next.result` era già completo al momento della consegna, oppure il flag è acceso, non chiamare `currentDismiss`: aspettare un attimo e consegnare di nuovo la scheda. |
| minore (prova) | `app/src/test/java/dev/lelonio/square/ui/SessionNoticeTest.kt:111` | `aQuickBackAndForthLeavesOneCardAndThenNone` non prova il «veloce». Ogni `runOnIdle` aspetta che il test sia fermo, con `autoAdvance` acceso, quindi l'animazione di uscita finisce prima che `expired` torni vero. Così la corsa qui sopra resta fuori dalla prova, e `cards() <= 1` è un controllo largo. | Mettere `mainClock.autoAdvance = false`, cambiare `expired` falso → vero entro 100 ms dentro l'uscita, e verificare `dismissed == 0` e una scheda a schermo. |

### Le domande che mi hai fatto

- **`closeThen` per valore e doppio tocco.** Il doppio tocco resta bloccato. Al primo tocco lo stato diventa `null`, quindi il secondo tocco trova `null != shown` e non fa niente. Un elemento diverso al posto del primo resta bloccato anch'esso. In `TrackMenuRequest` le lambda `removeOccurrence` e `removeFromHistory` si confrontano per identità. Due righe dello stesso brano in posizioni diverse sono quindi richieste diverse, e il portale aggiorna l'elemento. Non c'è il rischio di agire sulla riga sbagliata.
- **Vetro con lo Store sempre `Failed`.** Il comportamento è giusto, e coerente con il caso in cui lo Store risponde. Prima della 4.0 Fluidify non seguiva il vetro dello Store, quindi tenere la sfocatura vecchia vuol dire tenere quello che l'utente vedeva. Ho controllato nell'engine:
  - con `Failed` lo stato diventa `NoStore`, lo strato è `null` e la scrittura finisce sotto l'app;
  - `sharedLayer` si legge a freddo dagli stati del cliente, quindi dopo `refresh()` non c'è una corsa: `Read` vuol dire che lo strato non è nullo e che la scrittura diventa un'eccezione;
  - `promote` scrive dentro la modifica solo se `underStore()` vale ancora quel numero, quindi una scelta fatta a mano non viene mai sovrascritta.

  L'unico prezzo è estetico. Quando lo Store risponde più tardi, il vetro dello Store può vedersi per un istante, finché `promote` non scrive l'eccezione.
- **Sessione scaduta e consegna.** Non viene più consegnata una scheda nuova. `Handed.of` aggancia `showForResult` e `show` alla stessa richiesta: con `UNDISPATCHED` e il `queueMutex` che serve in ordine di arrivo, la seconda chiamata trova sempre la prima in `pendingRequests`. La scheda in coda compare per un istante: è il limite dell'engine che il rapporto dichiara. Resta la corsa minore della tabella.
- **`sayOnReturn` (attesa di 1,5 s).** Nessun difetto reale. Se lo scope del ViewModel venisse annullato durante l'attesa, il messaggio si perderebbe. Ma con l'app davanti l'iscrizione al relè è immediata, quindi in pratica non succede.
- **Relè legato al fuoco della finestra.** È coerente con l'host, che non conta il tempo senza fuoco. L'effetto è che i messaggi detti nei pochi millisecondi fra `RESUMED` e il fuoco (avvio, ritorno da un'altra app), o con una `Dialog` aperta, diventano un `Toast`. È accettabile.
- **`MenuFirstFrame(inPlace = true)`.** È corretto. `AirPodsPlayerSettingsOverlay` si compone subito, senza un host, quindi basta un fotogramma.
- **Prove.** Le prove di `closeThen` (in `RootRecompositionTest` e `CloseThenTest`) riaprono davvero lo stesso brano con due richieste uguali ma distinte, e erano rosse con il codice di prima. `GlassMigrationStoreTest` usa il `GlassStore` vero e il cliente dell'account vero. Un limite: `unavailable` è provato solo su un cliente senza copia locale, ma l'esito resta corretto (vedi sopra). Fa eccezione la prova della sessione nella tabella.
- **Ramo intero.** Non ho trovato altri difetti, ma questa parte l'ho letta a campione. Ho guardato `RootMenus`, `MainActivity`, `Theme`, `SettingsScreen`, `WrappedStories` e le stringhe, che sono override dell'engine (`fluid_appearance_*`) nelle 6 lingue. Non ho riletto riga per riga il diff di `SquareApp.kt` (circa 800 righe), `TabSelectionAccent` e l'host delle cuffie, già visti nei giri prima.

### Gli 8 punti del ricontrollo

1. **grave, `closeThen` per identità:** chiuso.
2. **medio, migrazione del vetro** (scelta a mano sovrascritta, Store muto per sempre, Store che risponde più tardi nella stessa sessione): chiuso.
3. **medio, sessione scaduta chiusa con `show(card)`:** chiuso. Resta l'istante della scheda in coda, che è un limite dell'engine (bozza `cancel(id)`).
4. **medio, `NoticeRelay` senza fuoco in schermo diviso:** chiuso.
5. **medio, scheda della sessione sopra la guida:** chiuso (`sessionNoticeWanted` con `showTutorial` in `SquareApp`).
6. **minore, traccia di «Aggiungi a playlist» dal lettore:** chiuso.
7. **minore, `openings` letto come mappa intera:** chiuso (uno stato per menu).
8. **minore, fotogramma in più sul pannello delle cuffie:** chiuso (`inPlace`).
