# Fluidify verso la grande uscita: engine 4.0 e Soloist

Piano dell'orchestratore di Fluidify. Lo stato riprendibile è in [STATO.md](STATO.md).

## Obiettivo (Alessio, 3/12)

1. **Engine 4.0**: Fluidify passa dall'engine 3.0.6 al ramo 4.0 (`t3/liquid-glass-engine` di `Casual76/fluid-engine`), come Pampa Mail, Pampa Archive e Fluid Keyboard.
2. **Soloist**: Fluidify può suonare col player ufficiale di Spotify (Soloist) invece di librespot, come Square 2.11+, «fatto per bene e sfruttandolo davvero». Prima il piano, il codice solo dopo il sì di Alessio.

## Punto di partenza (verificato il 3/12 alle 15:31)

- `master` = `215d59aa` (2.1.0-beta.7 nel `versionName`), engine **3.0.6** come sottomodulo a `d4ac035`.
- Fork di Square: divergenza a `9e9064a3` (Square 2.0.0, 26/8). Upstream oggi è a **2.12.0** (`62633757`, 2/12): **359 commit** da allora.
- Soloist in upstream: dal `fa0666d7` (16/11, «Play through Spotify's Soloist on Android, with librespot kept as the fallback») al `6c5b0f28` (30/11), uscito in 2.11.0.
- Engine 4.0: ultima versione nel ramo **R22 `068bfe1b`**. La R23 arriva dal lotto delle prove.

## Rami

| Ramo | Dove | Cosa |
|---|---|---|
| `t3/fluidify-4` | cartella del progetto | piano, stato, piano di Soloist; poi l'unione dei lavori |
| `t3/fluidify-engine-4` | worktree del subagente engine | integrazione dell'engine 4.0 |
| `master` | — | si tocca solo col sì di Alessio |

## Lavori

### A. Integrazione dell'engine 4.0 (subagente GPT-6.2 Sol ultra, Codex)

- A1. Sottomodulo `engine` al commit del ramo 4.0 (R22, poi R23), `engine.properties` / `engine.commit`, `settings.gradle.kts`, `engine-doctor` verde.
- A2. Compilazione di `:app`, `:wear`, `:core` sulle API 4.0; test unitari.
- A3. Adozione vera delle parti nuove che servono a Fluidify (schede e ricette della skill `fluid-engine`), senza perdere niente di quello che c'è.
- A4. Un `applicationId` di prova separato (oggi `debug` e `dev` installano **sopra** `dev.pampa.fluidify`: vietato).
- A5. Richieste all'engine **FY-01, FY-02…** quando manca qualcosa o c'è un difetto.
- A6. Prove sui dispositivi solo con le finestre date dall'orchestratore dell'engine.

### B. Piano di Soloist (subagente Opus 5.5 xhigh, Claude terziario)

Consegna: `docs/piano-4.0/soloist/PIANO-SOLOIST.md`, con fonti (commit, file, release, issue di Square).
Il piano risponde a: come Square ottiene, aggiorna e fa girare Soloist; cosa cambia in Fluidify (Connect, offline, effetti e DSP, testi, Canvas, Wear, widget, batteria, fallback); cosa si prende da upstream e cosa si rifà; rischi; come sfruttarlo davvero; come provarlo.
Poi le scelte ad Alessio, a domande; il codice dopo il suo sì.

### C. Novità di Square oltre a Soloist (subagente Sonnet 5.5 xhigh, Claude terziario)

Alessio ha scelto (3/12, 15:40) «Lista completa, scelgo io». Consegna: `docs/piano-4.0/square/NOVITA-SQUARE.md`, con le novità di Square 2.0.0 → 2.12.0 che Fluidify non ha, per area, con lavoro stimato e consiglio, più le correzioni di difetti da prendere. Poi le porto ad Alessio a domande, a blocchi.

## Decisioni di Alessio

- **3/12 15:40 — Colore.** «Seguiamo le regole delle app Pampa: lo store e l'account Pampa gestiscono i colori, senza account il default resta l'indaco. In ogni caso si continua a seguire la regola di Fluidify del colore che segue la canzone in riproduzione, come è già oggi, quindi il colore di default resta solo nel raro caso in cui il player sia vuoto.» → L'Ametista fisso esce come colore di serie; vale il meccanismo dell'engine 4.0 (account Pampa / Store, indaco senza account); il colore della copertina in riproduzione ha la precedenza, come oggi.
- **3/12 15:40 — Novità di Square.** «Lista completa, scelgo io» → lavoro C.

## Scelte tecniche prese dall'orchestratore

- 3/12: ramo dell'orchestratore `t3/fluidify-4`; il lavoro sull'engine in un worktree a parte, ramo `t3/fluidify-engine-4`.
- 3/12: le build di prova devono avere un `applicationId` con suffisso (default proposto `.e4`), e devono poter coesistere con l'app vera senza far comparire scelte «Apri con» per gli schemi `spotify:` e i link `open.spotify.com`.

## Domande per Alessio

Vedi [STATO.md](STATO.md), sezione «Domande aperte».
