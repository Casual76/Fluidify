# Stato — Fluidify 4.0 (engine 4.0 + Soloist)

Riprendibile: chi riparte legge questo file, poi [PIANO.md](PIANO.md).

## Ultimo aggiornamento

2026-12-03 18:40 — orchestratore di Fluidify (Opus 5.5 xhigh, Claude terziario).

## Dove siamo

- Ramo `t3/fluidify-4` creato da `master` `215d59aa`; primo commit `d596cba5` (scheletro di piano e stato).
- Upstream (Lelonio/Square) scaricato: 2.12.0 `62633757`.
- Engine: partiti dalla R22 `068bfe1b27a7a8539463c5f33a1063244891fe71`. **R23 `15ac8e6eeb3891f71d9a436782b1df32a145730a`** arrivata e girata ad A alle 16:42 (lotto verde: 15.135 prove, 0 cadute). Dall'engine alle 18:40: **R24** nel lotto (fine stimata verso le 22) con **F8.92 = FY-01** (rapporto: `fluid-engine` → `artifacts\liquid-glass\sessioniluidify8-92apporto.md`). L'**indaco F8.91** slitta alla **R25** (con F8.93): Alessio l'ha voluto più blu, `#504CC7` chiaro / `#8A89E2` scuro.
- Orchestratore dell'engine avvisato alle 15:36 (thread `de03f6aa-4554-40f4-8fd1-abdcf2ed6bd5`).
- Dall'engine (~15:45): la **R23** finisce le prove verso le 17 (hash in arrivo); l'**indaco F8.91** entra nella **R24**. Per l'accento dinamico: `FluidTheme` + `AccentPreset`, aspetto comune di Pampa Store (F10.8, F8.78). Girato al subagente A.

## Subagenti

| Lavoro | Modello | Partito | Stato | Dove consegna |
|---|---|---|---|---|
| A. Engine 4.0 | GPT-6.2 Sol ultra (Codex), worktree | 15:35 | al lavoro; 15:41 decisione sul colore; 16:25 chiesto di consegnare a tappe (A1+A2+A4, poi A3 su mio messaggio) | ramo `t3/fluidify-engine-4`, `docs/piano-4.0/engine/INTEGRAZIONE.md`, `RICHIESTE-FY.md` |
| B. Piano Soloist | Opus 5.5 xhigh (Claude terziario), cartella condivisa | 15:35 | **finito** 16:05, commit `353e2639` | `docs/piano-4.0/soloist/PIANO-SOLOIST.md` |
| C. Novità di Square | Sonnet 5.5 xhigh (Claude terziario), cartella condivisa | 15:41 | **finito** 16:04, commit `4d3eafb8` | `docs/piano-4.0/square/NOVITA-SQUARE.md` |
| W1a. Correzioni del core | Opus 5.5 high (Claude terziario), worktree da `c74e51a8` | 16:25 | al lavoro | ramo `t3/fluidify-correzioni-core`, `docs/piano-4.0/correzioni/W1a.md` |
| W1b. Dati di Spotify | Opus 5.5 xhigh (Claude terziario), worktree da `c74e51a8` | 16:25 | al lavoro | ramo `t3/fluidify-dati-spotify`, `docs/piano-4.0/correzioni/W1b.md` |

Task id (per `task_status` / `task_cancel`):
- A: `node:delegated-task:command%3Amcp%3A5eb44abd-3934-4b01-a4c9-34d0f7d1935c%3Adelegate-task%3A6bfeb36a-30f6-46db-a1ab-26350a015502`
- B: `node:delegated-task:command%3Amcp%3A5eb44abd-3934-4b01-a4c9-34d0f7d1935c%3Adelegate-task%3A0b8821a5-9eef-496a-a857-a2acdee04577`
- C: `node:delegated-task:command%3Amcp%3A5eb44abd-3934-4b01-a4c9-34d0f7d1935c%3Adelegate-task%3A1ec8fff4-8c1a-4bb4-851b-4834970bef3a`
- W1a: `node:delegated-task:command%3Amcp%3A95682e7c-99b5-40bc-96e4-12ea845d4347%3Adelegate-task%3A2a93dd12-7b4c-4ed6-a1e9-9fb5ad4fa9e3`
- W1b: `node:delegated-task:command%3Amcp%3A95682e7c-99b5-40bc-96e4-12ea845d4347%3Adelegate-task%3A575c0dad-8833-4b38-96bf-6506ac6f1329`

## Prossimi passi dell'orchestratore

1. ~~R23 ad A~~ fatto.
2. Quando A consegna A1+A2+A4: controllare, aggiornare l'engine; lanciare **Soloist S1→S3** (Opus xhigh, worktree da `t3/fluidify-engine-4`); rimettere A su A3.
3. Quando W1a / W1b consegnano: controllare; unirli più avanti in `t3/fluidify-4` insieme all'engine.
4. Finestre sui dispositivi: chiederle all'engine solo quando una build di prova `.e4` è pronta.

## Richieste all'engine (FY-xx)

| FY | Cosa | Stato |
|---|---|---|
| FY-01 | Funzioni sperimentali dell'utente: sezione «Funzioni sperimentali» nelle impostazioni, uguale in tutte le app; l'app dichiara le funzioni (titolo/descrizione in due lingue, avviso, default spento, requisiti come solo arm64, conferma all'accensione); spegnimento remoto per funzione senza perdere la scelta; funzioni accese nella diagnostica e nel feedback | aperta dall'engine stesso come **F8.92** (Opus high), entra nella **R24**; Alessio alle 16:36 ha detto «va bene così» (scelta per dispositivo, niente sincronizzazione con l'account). Il subagente A numera da FY-02. **Pronto, nella R24**: completa il Laboratorio dell'engine (F8.24, `FluidLab`, già collegato a «Segnala un problema»). Uso: funzione dichiarata (titolo/descrizione en+it, avviso, requisiti come arm64, conferma; spenta di serie; letta dal primo fotogramma o come `Flow<Boolean>`); sezione con `fluidExperimentsSection(lab)`; spegnimento remoto `"experiment.soloist.off": true` (o `.hidden`), la scelta dell'utente resta; funzioni accese in crash, diagnostica e «Segnala un problema». L'invio della diagnostica al server è spento (`sendExperiments`) finché Alessio non pubblica il server aggiornato |

Report dei problemi: già nell'engine (`engine-feedback`, `engine-diagnostics`), da adottare in A3.

## Finestre sui dispositivi

Nessuna chiesta ancora.

## Domande aperte per Alessio

Nessuna. Tutte le scelte su colore, Square e Soloist prese fra le 15:40 e le 16:25 (vedi PIANO.md, «Decisioni di Alessio»); via al codice a scaglioni alle 16:25.
