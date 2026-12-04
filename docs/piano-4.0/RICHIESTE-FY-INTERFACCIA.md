# Richieste all'engine dal lavoro sull'interfaccia (FY-50…)

Ramo `t3/fluidify-interfaccia`, R26. Vedi [INTERFACCIA.md](INTERFACCIA.md).

| FY | Cosa | Priorità | Ripiego di oggi |
|---|---|---|---|
| FY-50 | **Il foglio Condividi dalle risorse dell'app**, come F8.98 per il Laboratorio e per «Segnala un problema»: un `FluidShareLabelResources` (un id per ogni voce di `FluidShareLabels`) e `fluidShareLabels(ids)`. Il rapporto F8.98 lo dice già fra i limiti («Il foglio Condividi non ha ancora una strada con le risorse: l'app passa le parole una per una»). | Bassa | `fluidifyShareLabels()` in `ui/settings/ProblemReports.kt`: `FluidShareLabels.of(lingua).copy(…)` con le 30 voci lette una per una da `strings_feedback.xml` (8 lingue). Funziona; costa solo che una voce nuova del foglio resti in it/en finché non la si aggiunge a mano. |
