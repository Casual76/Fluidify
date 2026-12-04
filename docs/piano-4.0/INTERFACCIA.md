# Interfaccia: le risposte di Alessio del 4/12 e l'aggancio della R26

Ramo `t3/fluidify-interfaccia`, partito da `e71fadfb` (`t3/fluidify-4`). Niente pubblicazioni, niente
dispositivi, `master` non toccato. In parallelo un altro lavoro tocca riproduzione e Connect
(`t3/fluidify-riproduzione`): qui non si toccano `PlaybackService`, `LibrespotPlayer`,
`SoloistLink.TAKEOVER`, `RemoteConnect`, Media3 e l'orologio (salvo le frasi portoghesi dell'orologio).

## In breve

Parte 1 (le risposte di Alessio): tutte e sei le voci sono fatte.

| # | Voce | Esito |
|---|---|---|
| 1 | Riga «Soloist» nascosta dove Soloist non c'è | **Fatta** |
| 2 | Niente interruttore «Soloist senza normalizzazione» | **Fatta** (tolto codice, frasi e test) |
| 3 | Ricerche recenti anche per artisti, album e playlist | **Fatta** |
| 4 | Wrapped: condividere una storia come immagine verticale | **Fatta** |
| 5 | Wrapped: la canzone in fondo si aggiunge in coda | **Fatta** |
| 6 | Traduzioni vecchie: portoghese brasiliano, francese e tedesco | **Fatta** |

Parte 2 (la R26): vedi sotto, «La R26».

## Parte 1, voce per voce

### 1. La riga «Soloist» dove Soloist non c'è

**Prima**: nelle versioni senza Soloist e sui telefoni a 32 bit la riga c'era, spenta, con «Non incluso in
questa versione di Fluidify» o «Non disponibile su questo telefono».

**Adesso**: la riga non c'è. Fluidify dà al Laboratorio solo le funzioni che il telefono e la versione
possono far girare (`FluidifyExperiments.offered`). Senza funzioni l'engine non disegna nemmeno il titolo
«Funzioni sperimentali». I due requisiti non cambiano mentre l'app è aperta (la versione è quella, il
telefono è quello), quindi si leggono una volta sola. Soloist, lì, non è mai «voluto»: nessun effetto sul
resto.

File: `FluidifyExperiments.kt`; prova nuova in `FluidifyExperimentsTest`.

### 2. Niente «Soloist senza normalizzazione»

Alessio ha detto di no. Tolti: la costante `SoloistUiOptions.SHOW_PURE_LOSSLESS` (e l'oggetto intero),
`SoloistSettings.pureLossless` con la sua chiave, la riga nascosta della pagina di Soloist, le due frasi
in 8 lingue (`soloist_pure_lossless`, `soloist_pure_lossless_note`) e la prova che diceva «pronto ma non
mostrato». Soloist segue sempre la normalizzazione dell'app: `SoloistLink` la accende sempre
(`soloist.settings.normalize = true`, una riga fuori da `TAKEOVER`). Il badge e la pagina continuano a
dire onestamente «Bit-perfect: no, la normalizzazione è accesa».

File: `soloist/.../Soloist.kt`, `app/.../playback/SoloistLink.kt` (1 riga e il commento),
`ui/settings/SoloistSettings.kt`, `res/values*/strings_soloist_ui.xml`, `SoloistUiTest`.

### 3. Ricerche recenti: anche artisti, album e playlist

Come Square. Quando dalla ricerca si apre un artista, un album o una playlist, finisce nelle ricerche
recenti insieme ai brani suonati. Anche riaprirlo dalle ricerche recenti lo riporta in cima.

- **Una lista sola**, la più recente in cima, con la **chiave per URI** (lo stesso indirizzo c'è una volta
  sola; riaperto, va in cima col nome nuovo), lo stesso **tetto di 20** voci in tutto.
- **«Togli» con «Annulla»** come per i brani: trascinando verso destra (azione anche per TalkBack), con
  l'avviso «… tolto dalle ricerche recenti · Annulla» per 5 secondi, che la rimette al suo posto. Verso
  sinistra «aggiungi in coda» resta solo per i brani (una pagina non si mette in coda).
- La riga dice **il tipo** nella lingua dell'app («Artista», «Album», «Playlist»), letto dall'indirizzo:
  cambiando lingua cambia anche lui. L'artista ha la foto tonda, come nei risultati.
- Toccare un **brano** delle ricerche recenti lo suona con gli altri brani della lista come coda (gli
  artisti e gli album in mezzo non entrano in coda).
- **Per account**, come prima: un altro account non vede niente, l'uscita dall'account la svuota.
- **La lista vecchia** (solo brani) si legge una volta e si sostituisce alla prima modifica: nessuno perde
  le sue ricerche recenti con l'aggiornamento.
- Le righe di artisti, album e playlist non hanno il «…»: si tolgono col gesto (o con l'azione di TalkBack)
  o con «Cancella» per tutte.

File: `data/SearchHistoryStore.kt` (`SearchHistoryEntry`), `ui/search/SearchScreen.kt`,
`ui/search/HistoryRemoval.kt`, `ui/MainViewModel.kt` (`recordSearchOpen`), `ui/SquareApp.kt` (2 punti).
Prove: `SearchHistoryEntriesTest` (5), `SearchHistoryUiTest` (3), `SearchDownloadScopeTest` aggiornata.

### 4. Wrapped: condividere una storia come immagine

Nella barra in alto delle storie c'è un tasto nuovo, **«Condividi questa storia»** (48 dp, TalkBack lo
legge). Al tocco:

1. l'engine disegna **la storia che si sta guardando** in un'immagine verticale **9:16** (1080 × 1920, il
   formato delle storie di WhatsApp e Instagram) con `FluidShareImageRenderer`: il titolo «Il tuo Wrapped
   2026», le parole e i numeri della storia, le copertine, la canzone in fondo, e «Fluidify» sotto;
2. l'immagine va nella cartella di condivisione dell'engine e si apre **il foglio di condivisione di
   Android** (`FluidShareItem`, `FluidShareIntents.chooser`), senza Fluidify fra le scelte.

È solo un'azione della persona: niente parte se non si sceglie un'app nel foglio. Il nome del file dice
solo l'anno e la storia («Wrapped-2026-intro-1.png»), mai l'account. Siccome l'immagine si disegna una
volta sola, senza movimento: al posto dell'aurora c'è il fondo della storia con due chiarori fermi nel suo
colore, i minuti sono il numero finale, le copertine si scaricano prima di disegnare (una che non arriva
resta fuori). Se l'immagine non si riesce a preparare compare «Non sono riuscito a preparare l'immagine
da condividere». Tre frasi nuove in 8 lingue.

**Perché il foglio di Android e non quello dell'engine**: le storie oggi sono una finestra sopra l'app, e il
foglio dell'engine si disegna sotto di lei; e il foglio dell'engine ha parole solo in italiano e inglese.
Quello di Android è nella lingua del telefono. (Con la R26 vedi sotto.)

**Nelle prove** il foglio si apre e si chiude con Indietro, **senza scegliere nessuna app né contatto**.

File: `ui/wrapped/WrappedShare.kt` (nuovo), `ui/wrapped/WrappedStories.kt`, `res/values*/strings.xml`.

### 5. Wrapped: la canzone in fondo va in coda

`WRAPPED_SONG_ADDS_TO_QUEUE = true`. Toccando la canzone in fondo a una storia:

- la canzone si **aggiunge alla coda** (una volta sola: un secondo tocco non la aggiunge di nuovo);
- le storie **restano aperte**, la musica di prima resta in pausa al suo punto (l'anteprima continua);
- la pillola cambia: icona della coda prima, spunta dopo, e dice «… aggiunto alla coda» (anche a TalkBack,
  che lo annuncia).

Il comportamento rivisto resta com'era: focus solo mentre l'anteprima suona, chiusura a `ON_STOP`, account,
stagione, accessibilità.

Prova nuova: `WrappedSongQueueTest` (la canzone va in coda una volta e le storie restano aperte; il tasto
Condividi c'è; il nome del file).

### 6. Traduzioni vecchie

Il giro di uniformità di [DEBITO.md](DEBITO.md) («Incoerenze notate e lasciate come sono»), più quello che
ho trovato cercando. Solo frasi già esistenti; quelle che andavano bene restano.

- **Portoghese → brasiliano con «você»** (155 frasi): telefono (`strings.xml` 98, `listening_stats.xml` 22,
  e 4 in altri file) e orologio (31). Esempi: «Definições» → «Configurações», «ecrã» → «tela»,
  «telemóvel» → «telefone», «ficheiro» → «arquivo», «A carregar…» → «Carregando…», «A transferir» →
  «Baixando», «Eliminar» → «Excluir», «Das tuas pesquisas» → «Suas pesquisas», «Ligação» → «Conexão»,
  «controlos» → «controles», «registo» → «registro», «leitor» → «player» (come nel resto dell'app).
- **Francese → forma di cortesia («vous»)** (33 frasi): `strings.xml` (5), `account_local_data_strings.xml`
  (2) e soprattutto **Soloist e Jam** (26), che erano tutte col «tu». Comprese le frasi del Laboratorio di
  Soloist, che con la R26 si vedono davvero in francese.
- **Tedesco → «du»**: `page_account_summary` «Ihr Konto» → «Dein Konto». Le altre due «Sie/Ihre» del
  tedesco sono pronomi di terza persona e restano.

Le traduzioni non le ha rilette una persona di madrelingua.

## Le corse

| Corsa | Esito | Cosa |
|---|---|---|
| `fy-interfaccia-p1` | FAIL, **errore mio, corretto** | 170 s, senza coda. Il parametro `enabled` aggiunto ai tasti tondi del Wrapped dopo la lambda rompeva le chiamate «a lambda in coda»: corretto (`b9f5343a`) |
| `fy-interfaccia-p1b` | **PASS** | 201 s, senza coda, picco 3,5 GB. Con Soloist, core solo arm64: `:soloist` intero (145 test, 13 classi), risorse dell'orologio, e nell'app 94 test in 14 classi, 0 rossi: Laboratorio, ricerche recenti (`SearchHistoryEntriesTest`, `SearchHistoryUiTest`, `SearchDownloadScopeTest`, `L10SearchPagingUiTest`, `AccountLocalDataTest`, `I10DiscoveryAccessUiTest`), Wrapped (`WrappedSongQueueTest` e le 5 vecchie), `SoloistUiTest` |

## La R26

**Non ancora dentro**: alle 14:56 del 4/12 il ramo dell'engine (`t3/liquid-glass-engine`) è ancora alla R25
(`8bf1265d`). Pronto per l'aggancio, già nel ramo:

- le frasi del **Laboratorio** in 8 lingue (`strings_lab.xml`: titolo e nota della sezione, «Sperimentale»,
  gli stati, la conferma, «Impostazioni di %1$s» per FY-30, il motivo «solo ARM a 64 bit»); quelle di
  Soloist c'erano già (`soloist_lab_*`, ora col «vous» in francese);
- le frasi di **«Segnala un problema»** (le voci che si vedono nel foglio, con i plurali) e del **foglio
  Condividi** che si apre dopo «Manda un file», in 8 lingue (`strings_feedback.xml`).

Da fare quando arriva l'hash: sottomodulo, `engine.properties`/`engine.commit`, `engine-doctor`; F8.98 (le
funzioni con `titleRes`/`summaryRes`/`warningRes`, `FluidLabLabelResources`, `FluidifyExperimentsTest`
riscritto; `FluidFeedbackLabelResources` a `FluidFeedbackHost` e `FluidFeedbackRow`, `shareLabels`,
`addSection(…, titleRes)`); F8.99 (`FluidStories` al posto del nostro visore tenendo musica, focus,
chiusura a `ON_STOP`, la canzone in coda e il tasto Condividi in `actions`; l'aurora coi colori dati;
`FluidManifestoText`; `onOpenSettings` e via la riga «Soloist ›»); le parole di `FluidStoriesLabels` nelle
altre 6 lingue.

## Le prove sul telefono

In [PROVE-SESSIONE.md](PROVE-SESSIONE.md), «Aggiunte dell'interfaccia»: blocco A (senza Soloist) e
blocco B (Soloist).

## Richieste all'engine

Nessuna per ora (`RICHIESTE-FY-INTERFACCIA.md` non serve).

## Domande per Alessio

1. **Ricerche recenti**: le righe di artisti, album e playlist si tolgono col gesto (o con «Cancella»), ma
   non hanno il menu «…» come i brani. Va bene così, o vuoi il «…» anche lì (con «Togli dalle ricerche
   recenti» e poco altro)?
2. **Condividere una storia**: per ora si apre direttamente il foglio di Android. Con la R26 si può usare
   anche il foglio dell'engine, che in più ha «Copia» e «Salva in File» (l'immagine nella galleria). Lo
   vuoi, o basta il foglio di Android?
