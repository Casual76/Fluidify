# Soloist: richieste all'engine (FY-04 in poi)

Richieste nate dal lavoro su Soloist (fasi S1–S3, ramo `t3/fluidify-soloist`). L'engine nel ramo è la R23 (`15ac8e6e`): non si modifica; dove manca qualcosa c'è un ripiego, scritto sotto. FY-01 (il Laboratorio, F8.92) è dell'orchestratore e arriva nella R24; FY-02 e FY-03 li usa il lavoro A.

## FY-04 — Un registro dell'app dentro «Segnala un problema»

- **Cosa**: un modo per l'app di aggiungere al report dei problemi (`FluidDiagnostics`, «Segnala un problema») un testo diagnostico suo, fornito al momento dell'invio da una funzione registrata (per esempio `FluidDiagnostics.addSection("soloist") { testo }`), con un limite di dimensione e il passaggio dai filtri dei dati personali dell'engine.
- **Perché**: Soloist ha un registro diagnostico suo (`SoloistDiagnostics`: avvii, uscite e codici, ritorni a librespot e perché, download con SHA-256, righe d'errore del suo log, chiamate di sistema rifiutate dal sandbox). Per capire un problema di Soloist su un telefono serve averlo nel report, oggi l'engine raccoglie solo crash, uscite e fotogrammi.
- **Priorità**: bassa (serve in S6/S8, quando Soloist arriva agli utenti della beta).
- **Dove si vede**: «Segnala un problema» con Soloist acceso; la pagina di Soloist (S6) mostrerà il registro anche da sola.
- **Ripiego**: il registro resta nella pagina di Soloist (S6), con un tasto per copiarlo. La chiave non c'è mai (`SoloistKeys.redact` su ogni riga).

### Risposta dell'engine (2026-12-04 00:42): F8.94, nella R25

Rapporto nel repository `fluid-engine`: `artifacts/liquid-glass/sessioni/fluidify/f8-94/rapporto.md`. Una riga all'avvio:

```kotlin
FluidDiagnostics.addSection("soloist", title = "Soloist log", titleItalian = "Registro di Soloist") {
  soloist.diagnostics.dump()
}
```

- Il testo si chiede solo all'invio; nel foglio c'è un interruttore con il nome della sezione (spento → il registro non si legge).
- Va nello ZIP e nella issue su GitHub, non nei rapporti automatici né al server.
- Limiti: 24.000 caratteri per sezione, 64.000 in tutto, 2 secondi.
- Passa dal filtro dei dati personali dell'engine. **Da fare dal lato di Soloist (S6):**
  - SHA-256 scritti coi soli primi 12 caratteri (quelli interi il filtro li nasconde);
  - togliere il nome dell'account (il filtro non riconosce nomi utente né titoli dei brani);
  - niente numeri lunghi nudi (per esempio i millisecondi), che il filtro scambia per numeri di telefono: usare durate leggibili o separatori.

## FY-05 — I testi di una funzione sperimentale nelle lingue dell'app

- **Cosa**: un modo per dare a una `FluidExperiment` (titolo, riassunto, avviso, motivo di un requisito) i testi in tutte le lingue dell'app, non solo in inglese e in italiano. Per esempio da risorse Android (`@StringRes` per titolo, riassunto e avviso) o con una funzione `(Locale) -> String`; lo stesso per le parole della sezione (`FluidLabLabels`: «Funzioni sperimentali», «Sperimentale», «Spenta per ora dallo sviluppatore», la conferma).
- **Perché**: Fluidify è in 8 lingue (inglese, italiano, tedesco, spagnolo, francese, hindi, portoghese, turco). Oggi la riga «Soloist» del Laboratorio e la sua conferma con l'avviso escono in inglese per chi usa l'app in tedesco, spagnolo, francese, hindi, portoghese o turco, mentre il resto delle impostazioni è nella sua lingua. L'avviso di Soloist è proprio il testo che va capito prima di accendere.
- **Priorità**: media (prima della beta di Soloist, S8).
- **Dove si vede**: Impostazioni → App → Funzioni sperimentali, con il telefono in una delle sei lingue.
- **Ripiego**: inglese per quelle sei lingue (oggi). I testi italiani e inglesi sono in `app/src/main/java/dev/lelonio/square/FluidifyExperiments.kt`.

## FY-30 — Una funzione sperimentale con una pagina sua

- **Cosa**: un modo per dire a una `FluidExperiment` che ha delle impostazioni sue (per esempio `settingsLabel` e `onOpenSettings`), così la riga della sezione «Funzioni sperimentali» (`fluidExperimentsSection`, F8.92) mostra, quando la funzione è accesa, un collegamento «Impostazioni di Soloist ›» sotto il riassunto, dentro la stessa riga e con lo stesso TalkBack.
- **Perché**: Soloist ha una pagina sua (account, build, giorni, registro, qualità). Oggi la riga del Laboratorio ha solo l'interruttore: per arrivare alla pagina serve una seconda riga dell'app sotto la sezione, che sembra un'altra cosa.
- **Priorità**: bassa.
- **Dove si vede**: Impostazioni → App → Funzioni sperimentali, con Soloist acceso.
- **Ripiego (S6)**: una riga «Soloist ›» dell'app subito sotto la sezione, solo con Soloist acceso, e la pagina anche nell'elenco principale delle impostazioni (`U/settings/SoloistSettings.kt`, `SoloistLabRow`).

## Da usare quando arriva (non sono richieste nuove)

- **FY-01, spegnimento remoto per funzione** (`"experiment.soloist.off": true`): è un freno d'emergenza per tutto Soloist, in più a quello di `SoloistRemotePolicy` (che sa anche bloccare singole build per SHA-256). **Collegato il 4/12** (prima di S6): spento da remoto → `SoloistRemotePolicy(suspended = true)`; vedi [S4-S5.md](S4-S5.md), «Laboratorio».
