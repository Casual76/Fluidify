# Soloist: richieste all'engine (FY-04 in poi)

Richieste nate dal lavoro su Soloist (fasi S1–S3, ramo `t3/fluidify-soloist`). L'engine nel ramo è la R23 (`15ac8e6e`): non si modifica; dove manca qualcosa c'è un ripiego, scritto sotto. FY-01 (il Laboratorio, F8.92) è dell'orchestratore e arriva nella R24; FY-02 e FY-03 li usa il lavoro A.

## FY-04 — Un registro dell'app dentro «Segnala un problema»

- **Cosa**: un modo per l'app di aggiungere al report dei problemi (`FluidDiagnostics`, «Segnala un problema») un testo diagnostico suo, fornito al momento dell'invio da una funzione registrata (per esempio `FluidDiagnostics.addSection("soloist") { testo }`), con un limite di dimensione e il passaggio dai filtri dei dati personali dell'engine.
- **Perché**: Soloist ha un registro diagnostico suo (`SoloistDiagnostics`: avvii, uscite e codici, ritorni a librespot e perché, download con SHA-256, righe d'errore del suo log, chiamate di sistema rifiutate dal sandbox). Per capire un problema di Soloist su un telefono serve averlo nel report, oggi l'engine raccoglie solo crash, uscite e fotogrammi.
- **Priorità**: bassa (serve in S6/S8, quando Soloist arriva agli utenti della beta).
- **Dove si vede**: «Segnala un problema» con Soloist acceso; la pagina di Soloist (S6) mostrerà il registro anche da sola.
- **Ripiego**: il registro resta nella pagina di Soloist (S6), con un tasto per copiarlo. La chiave non c'è mai (`SoloistKeys.redact` su ogni riga).

## Da usare quando arriva (non sono richieste nuove)

- **FY-01, spegnimento remoto per funzione** (`"experiment.soloist.off": true`): è un freno d'emergenza per tutto Soloist, in più a quello di `SoloistRemotePolicy` (che sa anche bloccare singole build per SHA-256). In S6 l'engine li legge entrambi: spento da remoto → `SoloistRemotePolicy(suspended = true)`.
