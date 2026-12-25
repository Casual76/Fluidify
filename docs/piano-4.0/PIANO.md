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

### Square: correzioni e novità (3/12, 16:10 e 16:20; codici di `square/NOVITA-SQUARE.md`)

- **Correzioni**: «per il resto sistemerei insieme all'engine 4.0» → entrano nel lavoro 4.0, **riprendendo il codice di Lelonio** quando l'ha già sistemato. Alessio **non ha mai visto** il login fermo su 127.0.0.1 (C12) né «senza accesso dopo un aggiornamento» (C10): priorità bassa, si prendono solo se il codice conferma il difetto. **«Ripeti uno» che resta acceso (C19) è voluto**, come in Spotify: **non** si cambia.
- **Indirizzi tolti da Spotify (C1–C8)**: Alessio conferma che **la pagina artista non funziona più**; il resto gli sembra andare. «Quanto più riusciamo a fare una versione via Soloist, che potrebbe essere meglio» → le pagine si rifanno sulle risposte interne di Spotify (come Square, per esempio `9ba54733`), che funzionano anche col solo librespot; dove Soloist dà di più, lo si usa.
- **Ascolto**: **Smart Shuffle** e **DJ** di Spotify; il DJ «non invasivo, solo tanto per dire di averlo, quindi integrato, ma senza metterci risorse infinite». No a «già ascoltati offline + radio», coda rifatta, equalizzatore per cuffia.
- **Libreria e pagine**: «le piccole utili» (vai all'album e all'artista, data di uscita, segno «E», album intero in una playlist, ricerca migliore, ordinamento per playlist, pagina artista completa).
- **Testi**: «più testi e basta» (nuova fonte LRCLIB); niente ritardo per cuffia, pronuncia, testi dei file.
- **Piccoli aiuti**: **report dei problemi** (dall'engine 4.0 se c'è, come nelle altre app Pampa), **Connect migliore** (tasti del volume e nome «(Fluidify)»), **continua se chiudi l'app** (interruttore, spento di serie). No a «non fermarsi per altre app».
- **Podcast**: no, Fluidify resta per la musica.
- **Copertine e artisti animati (Apple Music)**: no, basta il Canvas.
- **Wrapped**: **sì, completo**, con animazioni e musica.

### Soloist (3/12, 16:15–16:20; domande di `soloist/PIANO-SOLOIST.md`, sezione 8)

- **D1 Come**: sperimentale, da attivare. «Con l'engine 4.0 dovrebbero anche arrivare le funzioni sperimentali "native"» → l'interruttore usa il meccanismo delle funzioni sperimentali dell'engine 4.0.
- **D2 Effetti**: **niente effetti con Soloist**. Con Soloist suona lossless puro: velocità, pitch, riverbero, karaoke e il nostro crossfade non si applicano (vanno spenti o nascosti nel player mentre suona Soloist, con una spiegazione). La fase S3 si semplifica: niente catena in float.
- **D3 Rinnovo**: **con conferma**, «notificata 7 giorni prima, e installazione fatta da 2 giorni prima della scadenza, così che qualora l'app venga aperta in ritardo non si blocca tutto da solo… Il rischio c'è comunque, ma non per un utente abituale». Interpretazione dell'orchestratore: a 7 giorni dalla scadenza una notifica chiede di aggiornare; se non c'è risposta, da 2 giorni prima l'aggiornamento si fa da solo. I controlli sul download (sezione 4.4 del piano di Soloist) valgono sempre.
- **D4 Qualità**: scelta **manuale o automatica**, **separata per dati mobili e Wi-Fi** come in Spotify; il lossless si può scegliere per tutto, **Bluetooth compreso**.
- **D5 Funzioni in più**: **Mix con transizioni** e **Jam** (oltre a Smart Shuffle e DJ leggero già scelti).
- **D6 Account delle prove**: **l'account principale di Alessio**, accettando il rischio.
- **D7 Dove gira**: **dentro Fluidify**, con le protezioni sul download.

### Funzioni sperimentali, orologio, prove (3/12, 16:36 e 20:00)

- **Funzioni sperimentali**: va bene la sezione comune dell'engine (F8.92), scelta per dispositivo.
- **Orologio col player vuoto**: «al polso basta l'indaco» (FY-03 ritirata). Col brano in riproduzione, la copertina.
- **Prove sui dispositivi**: una sola sessione, più avanti, quando ci sono A3 e le correzioni W1 (un solo login a Spotify sulla copia E4).

### Senza l'app Spotify di Alessio (3/12, sera, prima delle 21:26)

- Dopo W1b, due cose dipendevano ancora dall'app Spotify per sviluppatori di Alessio. Alessio: **sì a tutte e due**, come Square:
  - la **home personale** (artisti più ascoltati, brani in ripetizione) letta dal gateway;
  - **crea playlist** col motore, con la Web API come riserva.

### Soloist dopo S1–S3 (3/12, 21:5x, risposte prima delle 21:53)

- **Normalizzazione con Soloist**: «come nell'app» (segue l'impostazione di Fluidify; se è accesa il lossless non è più perfetto al bit).
- **Qualità automatica**: sì: lossless su Wi-Fi, «molto alta» sui dati, «normale» in roaming o col risparmio dati. In più: «si tiene il sistema che in automatico abbassa la qualità se non si riesce a raggiungere quella impostata» → anche con Soloist, se la rete non regge la qualità scelta, si scende da soli.
- **Prova di Soloist sul telefono**: si aspetta la fase completa (S4), niente strumento di prova prima.

Scelte tecniche dell'orchestratore (stesso momento):
- **Freno d'emergenza**: lo spegnimento di tutto Soloist usa il flag remoto dell'engine `experiment.soloist.off` (F8.92); il blocco di singole build per SHA-256 resta in `SoloistRemotePolicy`, che può leggere un campo `soloist` del `manifest.json` di Fluidify. Il file `manifest.json` **non** si modifica ora (è il canale delle uscite): il campo si aggiunge solo quando Alessio pubblica.
- **Annuncio in rete durante il collegamento**: si ritira dopo 10 minuti se nessuno sceglie il telefono (come proposto da S1–S3).

### Risposte del 4/12 (14:30): prove, Soloist, libreria, Wrapped

- **Prove sui dispositivi**: «farei tutto in un blocco unico, ma nei giorni successivi, senza prenotare posti per ora. Se non ci sta altro da fare, chiudi pure per ora e ti faccio risapere io quando riprendere» → nessuna finestra prenotata; la sessione unica (blocchi A + B di `PROVE-SESSIONE.md`) si fa quando lo dice Alessio.
- **Soloist senza normalizzazione (lossless puro)**: no, va bene così → l'interruttore preparato e nascosto si toglie.
- **Soloist pronto mentre suona librespot**: «quando si attiva Soloist viene ricaricata la stessa coda, ma il punto non importa» → passaggio subito a Soloist con la stessa coda (brano corrente compreso), senza bisogno di conservare la posizione.
- **Riga «Soloist» dove Soloist non c'è** (versioni senza Soloist, telefoni a 32 bit): **nascosta**.
- **Avviso «Spotify rifiuta i brani» sull'orologio** quando suona da solo: **sì**.
- **Anteprima di «Segnala un problema»**: no, basta l'interruttore (niente richiesta all'engine).
- **DJ**: in home, va bene.
- **Lettore QR di Google per la Jam** (solo build con Soloist): va bene.
- **Ordinamento delle playlist mai ordinate**: nell'ordine di Spotify (com'è).
- **Ricerche recenti**: sì, anche artisti, album e playlist aperti dalla ricerca.
- **Biografia dell'artista**: in fondo (com'è).
- **Wrapped, sfondi originali di Spotify (Rive)**: no, va bene l'engine.
- **Wrapped, condividere una storia come immagine**: sì.
- **Wrapped, canzone in fondo a una storia**: si aggiunge in coda (`WRAPPED_SONG_ADDS_TO_QUEUE`).

### Via al codice (3/12, 16:25)

«Sì, a scaglioni» →

| Ondata | Quando | Lavori | Ramo |
|---|---|---|---|
| **0** | in corso | A. Engine 4.0 (A1 sottomodulo, A2 compila e test, A4 build di prova) | `t3/fluidify-engine-4` |
| **1** | subito, in parallelo ad A | **W1a** correzioni del core (C10, C11, C15, C16, C17, C18, C20, C21, C12 se il codice lo conferma) — Opus high | `t3/fluidify-correzioni-core` |
| | | **W1b** dati di Spotify (C1–C8 via le risposte interne di Spotify come Square, C9, C22, dati della pagina artista completa L9, testi LRCLIB T1) — Opus xhigh | `t3/fluidify-dati-spotify` |
| **2** | appena A2 è verde | **Soloist S1→S3** (runtime, motore, audio senza effetti) — Opus xhigh | da `t3/fluidify-engine-4` |
| **3** | dopo A3 (engine adottato) | Soloist S4–S8 (player, Connect e Wear, interfaccia, Mix/Jam/Smart Shuffle/DJ leggero, prove); interfaccia delle novità (L1, L5, L7, L8, L9, L10, L11, C14); Wrapped completo (H1); R10, R12, R13; report dei problemi (I1, dall'engine); Media3 (C24), tasto cuffie (C25), C26 | da decidere |

Ondata 1 non tocca file di Gradle né l'interfaccia Compose (salvo ritocchi minimi annotati), per non scontrarsi con A.

### Nuova icona (25/12, 19:21)

- Prima per il primo aggiornamento, poi, alle 19:21, **già nella 3.0.0** (codice 41): onde colorate «Tramonto» dal basso, un po' inclinate, e la F col Play **di vetro** («a metà»); versione notte con la parte alta nera. Originali e cose da fare in `icona-nuova/LEGGIMI.md`.

## Scelte tecniche prese dall'orchestratore

- 3/12: ramo dell'orchestratore `t3/fluidify-4`; il lavoro sull'engine in un worktree a parte, ramo `t3/fluidify-engine-4`.
- 3/12: le build di prova devono avere un `applicationId` con suffisso (default proposto `.e4`), e devono poter coesistere con l'app vera senza far comparire scelte «Apri con» per gli schemi `spotify:` e i link `open.spotify.com`.

## Domande per Alessio

Vedi [STATO.md](STATO.md), sezione «Domande aperte».
