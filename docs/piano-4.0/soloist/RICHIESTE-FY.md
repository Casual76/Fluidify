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

## Da usare quando arriva (non sono richieste nuove)

- **FY-01, spegnimento remoto per funzione** (`"experiment.soloist.off": true`): è un freno d'emergenza per tutto Soloist, in più a quello di `SoloistRemotePolicy` (che sa anche bloccare singole build per SHA-256). In S6 l'engine li legge entrambi: spento da remoto → `SoloistRemotePolicy(suspended = true)`.
