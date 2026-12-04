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

Parte 2 (la R26, `68e36130`): **dentro**, vedi sotto «La R26».

| Voce | Esito |
|---|---|
| Sottomodulo alla R26, `engine.properties`, `engine.commit`, `engine-doctor` | **Fatta** («Tutto a posto») |
| F8.98 / FY-05: Laboratorio e Soloist nelle lingue dell'app, `FluidifyExperimentsTest` riscritto | **Fatta** |
| F8.98 / FY-06: «Segnala un problema» e il suo foglio Condividi nelle lingue dell'app | **Fatta** |
| F8.99 / FY-10, 11, 12: il Wrapped su `FluidStories`, aurora coi colori dati, `FluidManifestoText` | **Fatta** |
| F8.99 / FY-30: «Impostazioni di Soloist ›» con `onOpenSettings`, via la riga «Soloist ›» | **Fatta** |
| «Condividi questa storia» col foglio dell'engine sopra le storie | **Fatta** |

## Parte 1, voce per voce

### 1. La riga «Soloist» dove Soloist non c'è

**Prima**: nelle versioni senza Soloist e sui telefoni a 32 bit la riga c'era, spenta, con «Non incluso in
questa versione di Fluidify» o «Non disponibile su questo telefono».

**Adesso**: Impostazioni mostra la sezione solo se questa versione e questo telefono possono usare
Soloist. Il Laboratorio conosce la funzione anche dove manca un requisito e conserva la scelta salvata.
La funzione resta inattiva finché manca il requisito.

File: `FluidifyExperiments.kt`; prova nuova in `FluidifyExperimentsTest`.

### 2. Niente «Soloist senza normalizzazione»

Alessio ha detto di no. Tolti: la costante `SoloistUiOptions.SHOW_PURE_LOSSLESS` (e l'oggetto intero),
`SoloistSettings.pureLossless` con la sua chiave, la riga nascosta della pagina di Soloist, le due frasi
in 8 lingue (`soloist_pure_lossless`, `soloist_pure_lossless_note`) e la prova che diceva «pronto ma non
mostrato». Soloist segue sempre la normalizzazione dell'app. Il motore legge la regola da `SoloistSettings`
anche quando parte da «Riprova» nelle impostazioni. Il badge e la pagina continuano a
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

1. la storia si ferma subito e l'engine disegna **la storia che si sta guardando** in un'immagine verticale **9:16** (1080 × 1920, il
   formato delle storie di WhatsApp e Instagram) con `FluidShareImageRenderer`: il titolo «Il tuo Wrapped
   2026», le parole e i numeri della storia, le copertine, la canzone in fondo, e «Fluidify» sotto;
2. l'immagine va nella cartella di condivisione dell'engine e sale **il foglio Condividi dell'engine**
   sopra le storie (`FluidShareItem`, `FluidShareSheet`): «Copia», «Salva in File», le app, e «Altre app…»
   che apre il foglio di Android senza Fluidify fra le scelte. Mentre il foglio è aperto la storia
   aspetta e la musica continua. Chiudendo il foglio si torna alla storia. «Salva in File» apre il
   selettore di Android e completa la copia anche se, andando in secondo piano, le storie si chiudono.

È solo un'azione della persona: niente parte se non si sceglie un'app nel foglio. Il nome del file dice
solo l'anno e la storia («Wrapped-2026-intro-1.png»), mai l'account. Siccome l'immagine si disegna una
volta sola, senza movimento: al posto dell'aurora c'è il fondo della storia con due chiarori fermi nel suo
colore, i minuti sono il numero finale, le copertine si scaricano prima di disegnare (una che non arriva
resta fuori). Se l'immagine non si riesce a preparare compare «Non sono riuscito a preparare l'immagine
da condividere». Tre frasi nuove in 8 lingue.

**Il foglio**: nella prima versione (prima della R26) si apriva direttamente quello di Android, perché le
storie erano una finestra sopra l'app e il foglio dell'engine sarebbe finito sotto. Con la R26 le storie
stanno nell'host dei modali, che disegna le voci nell'ordine in cui si aprono: il foglio Condividi sta
sopra le storie. Le sue parole sono nelle 8 lingue dell'app (le stesse del foglio di «Segnala un
problema»).

**Nelle prove** il foglio si apre e si chiude con Indietro, **senza scegliere nessuna app né contatto**.

File: `ui/wrapped/WrappedShare.kt` (nuovo), `ui/wrapped/WrappedStories.kt`, `res/values*/strings.xml`.

### 5. Wrapped: la canzone in fondo va in coda

`WRAPPED_SONG_ADDS_TO_QUEUE = true`. Toccando la canzone in fondo a una storia:

- la canzone si **aggiunge alla coda** (una volta sola: un secondo tocco non la aggiunge di nuovo);
- le storie **restano aperte**, la musica di prima resta in pausa al suo punto (l'anteprima continua);
- la pillola cambia quando il servizio vede l'aggiunta nella coda che sta usando. La spunta e
  «… aggiunto alla coda» arrivano insieme, anche a TalkBack. Si può riprovare dopo un rifiuto o dopo
  cinque secondi senza conferma dal player.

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
| `engine-doctor` (R26) | **Tutto a posto** | agganciato per commit a `68e3613`, nessuna modifica locale, moduli inclusi |
| `fy-interfaccia-r26a` | **PASS** al primo colpo | 265 s, senza coda. Con Soloist, arm64: l'app compila sulla R26; 27 test in 6 classi, 0 rossi: `FluidifyExperimentsTest` (9, riscritta), `ProblemReportsUiTest` (2, una nuova in tedesco), `WrappedSongQueueTest` (2, col visore nuovo nell'host dei modali), `SoloistUiTest`, `SoloistReportSectionTest`, `WrappedFocusPolicyTest` |
| `fy-interfaccia-tutto-soloist` | FAIL **solo per 1 test fuori dal lavoro, verde alla riprova** | 29 min 24 s, picco 4,5 GB. **Con** Soloist, `-Pfluidify.coreAbis=arm64-v8a,armeabi-v7a`: `:app:checkReleaseManifestComponents` **passa** (elenco `release-soloist.txt`); `:core` 62, `:wear` 202, `:wear-protocol` 97, `:soloist` 145, tutti verdi; app 2.507 test in 322 classi, 1 rosso: `PlayerSeekContinuityTest.unacknowledgedSeekExpires…`, un `waitUntil` di 5 s in tempo reale scaduto col PC carico (codice del player non toccato) |
| `fy-interfaccia-tutto-senza` | **PASS** | 24 min 9 s dopo 24 min 49 s di coda, picco 4,9 GB. **Senza** Soloist: `:app:checkReleaseManifestComponents` **passa** (elenco `release.txt`); app **2.507 test in 322 classi, 0 rossi** (compreso `PlayerSeekContinuityTest`) |
| `fy-interfaccia-seek` | **PASS** | 176 s. Con Soloist, solo `PlayerSeekContinuityTest`: 13/13 |

**In tutto: zero rossi** con e senza Soloist (l'unico rosso era di tempi, verde in tutte e due le riprove).

## La R26

Commit dell'engine `68e3613013c206daa5668969d7be43b44a36d0bb` (ramo `t3/liquid-glass-engine`), sopra la
R25. `engine-doctor`: «Tutto a posto» (agganciato per commit, nessuna modifica locale, moduli inclusi).

### F8.98 (FY-05): il Laboratorio nelle lingue dell'app

- Soloist si dichiara **con le risorse**: `titleRes`, `summaryRes`, `warningRes` (le frasi `soloist_lab_*`
  che c'erano già in 8 lingue), e i motivi dei requisiti (`arm64(R.string.soloist_lab_requirement_arm64)`,
  «Non incluso…» dalle risorse). Chiave, flag remoto e scelta salvata non cambiano.
- Le parole della sezione: `FluidifyExperiments.LabWords` (`FluidLabLabelResources`), lette con
  `fluidLabLabels(…)` in `SettingsScreen` e passate a `fluidExperimentsSection(labels = …)`. Frasi in
  `strings_lab.xml`, 8 lingue: titolo e nota, «Sperimentale», «Spenta per ora dallo sviluppatore», «Non
  disponibile su questo telefono», «Al prossimo avvio», la conferma (titolo, testo, «Accendi»,
  «Annulla») e «Impostazioni di %1$s». Il turco va in maiuscolo con la «İ» (lo fa l'engine).
- `FluidifyExperimentsTest` **riscritto** (9 prove, con Robolectric): le parole lette dal `Context` in
  inglese e italiano, l'avviso nelle altre 6 lingue (non l'inglese), il «vous» francese, le parole della
  sezione in tedesco («„Soloist“ einschalten?», «Soloist-Einstellungen»), in italiano e nelle altre
  lingue (nessuna ricade sull'engine), la pagina di Soloist (`hasSettings`), e le prove di prima (scelta,
  spegnimento remoto, nascosta, requisiti, «non offerta dove non gira»).

### F8.98 (FY-06): «Segnala un problema» nelle lingue dell'app

- `ProblemReportWords` (`FluidFeedbackLabelResources`) con le voci che il foglio mostra: titolo, riga, «Cosa
  non va?», lo screenshot e la cattura, «Segna», «Togli», l'avviso, «Cosa parte» con i plurali, «Mostra
  tutto quello che parte», i ringraziamenti, «Prepara il file ZIP», l'errore. `problemReportLabels()`
  (cioè `fluidFeedbackLabels(…)`) va **sia** a `FluidFeedbackHost` **sia** a `FluidFeedbackRow`.
- `shareLabels` a `FluidFeedbackHost`: il foglio Condividi dopo «Prepara il file ZIP», parola per parola
  (`fluidifyShareLabels()`, perché il foglio Condividi non ha ancora una forma «dalle risorse»). Le stesse
  parole servono al Wrapped.
- Il registro di Soloist nel rapporto: `FluidDiagnostics.addSection("soloist", titleRes =
  R.string.feedback_section_soloist)` («Registro di Soloist», «Soloist-Protokoll», …).
- Le voci del **rapporto** (il `LEGGIMI.txt` nello ZIP, che legge lo sviluppatore) restano quelle
  dell'engine, in italiano o in inglese: è una scelta (vedi la scheda dell'engine), si possono aggiungere.
- Frasi in `strings_feedback.xml`, 8 lingue. Prova nuova in `ProblemReportsUiTest`: in tedesco la riga e il
  foglio parlano tedesco.

### F8.99 (FY-10, FY-11, FY-12): il Wrapped sul visore dell'engine

`WrappedStories` ora è `FluidStories` (resta composto, si apre con `visible`). **Tolti** i ripieghi: il
`Dialog` a tutta finestra con le sue barre di sistema, l'orologio delle storie e il «Tempo per agire»,
l'ascolto di TalkBack, le azioni e i tasti «Precedente»/«Successiva», la pausa e la chiusura scritte a
mano, il trascinamento giù, i tocchi a destra e a sinistra col rovescio, le barre di avanzamento,
`StoryGround` col tema finto, le copie di `displayLarge` a 56, 46, 38 e 72 sp. Fa tutto l'engine.

**Resta di Fluidify**, com'era dopo la revisione:
- la musica: il focus si tiene **solo mentre l'anteprima suona**; la pausa è una scelta e ferma anche la
  musica (`state.paused`), il dito tenuto no; Muto in alto (`actions`);
- la **chiusura a `ON_STOP`** (schermo spento, un'altra app): la canzone di prima è libera di ripartire;
- account e stagione (nella home, non toccati);
- la canzone in fondo (`footer`, raggiungibile da TalkBack) che va **in coda**;
- «Condividi questa storia» in alto (`actions`), col foglio dell'engine sopra le storie.

Il resto:
- **FY-11**: lo sfondo è l'aurora dell'engine coi colori della storia (`FluidStory.ground`/`accent`), che
  passa ai colori nuovi in un quarto di secondo. Fluidify sceglie l'inchiostro con il rapporto di contrasto.
- **FY-12**: i tre titoli più grandi di Spotify sono la scala «manifesto» (64, 52, 40 sp) e i minuti
  `manifestoNumeric` (72 sp, cifre tabulari), tutti con `FluidManifestoText`: col testo grande si
  rimpiccioliscono a parole intere, senza uscire dallo schermo. Le misure piccole restano copie degli stili
  normali.
- **TalkBack**: la storia si legge dalla sua descrizione intera (`WrappedFeed.spoken`), le parole disegnate
  sono mute. Le parole del visore (`FluidStoriesLabels`) sono quelle del Wrapped nelle 8 lingue, più due
  nuove: «In pausa» e «Storia %1$d di %2$d».
- Nell'immagine condivisa resta lo sfondo fermo (l'aurora non si disegna su una tela software).

### F8.99 (FY-30): «Impostazioni di Soloist ›»

`FluidExperiment(hasSettings = true)` e `fluidExperimentsSection(…, onOpenSettings = …)`: con Soloist
acceso la sua riga mostra «Impostazioni di Soloist ›» (bersaglio da 48 dp, azione per TalkBack) e il tocco
apre la pagina di Soloist senza spegnerlo. **Tolta** la riga «Soloist ›» che l'app metteva sotto la
sezione (`SoloistLabRow`). La pagina «Soloist» resta anche fra le pagine delle impostazioni.

## Dopo la revisione

| Rilievo | Esito e prova |
|---|---|
| Sol 1, Muse 2 — condivisione dopo la chiusura | **Corretto.** Il tempo si ferma al tocco, il lavoro appartiene alla storia aperta e si annulla quando si chiude il visore. La prova del critico ora controlla che la copertina venga annullata e che sopra la home non compaia il foglio. C'è anche una prova su `ON_STOP`. |
| Muse 3 — ricreazione durante la condivisione | **Corretto.** Dopo la ricreazione la storia riparte se era in pausa per la condivisione. La pausa scelta dalla persona resta. `ReviewWrappedShareLifetimeTest` ripristina lo stato mentre la copertina è in attesa. |
| Sol, sospetto sul selettore — «Salva in File» dopo lo stop | **Corretto.** Il selettore e la copia sono gestiti dalla radice dell'attività, anche dopo la chiusura del visore. `ReviewWrappedShareLifetimeTest` apre il selettore, manda l'attività a `ON_STOP` e confronta i byte salvati con il PNG da 1080 × 1920. |
| Sol 2 — ricerche danneggiate | **Corretto.** La lettura recupera le voci una alla volta, riconosce una lista volutamente vuota e usa la vecchia se la nuova è illeggibile. La chiave vecchia si toglie dopo la scrittura e la rilettura della nuova. `ReviewSearchHistoryCorruptionTest` riprende entrambi i casi del critico e verifica anche lista vuota e voce nuova corrotta. |
| Sol 3, Muse 1 — scelta di Soloist | **Corretto.** L'esperimento rimane registrato e le impostazioni nascondono la sua sezione quando manca un requisito. `ReviewSoloistLabChoiceTest` parte da una scelta già accesa e passa per una variante senza il motore e per una simulazione a 32 bit. |
| Sol 4 — conferma della coda | **Corretto.** Il tasto attende che il servizio veda una nuova occorrenza del brano nella coda di destinazione. Al rifiuto torna attivo. `I06MediaBrowseIngressTest` prova il rifiuto sulla coda locale e l'inserimento Spotify. `WrappedSongQueueTest` prova attesa, rifiuto, riprova e conferma della pillola. |
| Sol 5, Muse 4 — immagini e ZIP in cache | **Corretto.** All'avvio la pulizia dell'engine toglie i file di oltre un giorno. Le immagini annullate prima della consegna vengono rimosse e quelle passate a un'altra app hanno il tempo di essere lette. La prova di chiusura verifica che un'esportazione annullata durante il caricamento non produca un URI. |
| Sol 6, Muse 7 — contrasto | **Corretto per il colore di fondo.** L'inchiostro di `FluidStory` e le barre di Android seguono lo stesso rapporto di contrasto. `WrappedSongQueueTest` copre tutti i grigi, incluso `#888888`. L'aurora in movimento e il ripristino delle barre vanno visti storia per storia nella A26. La soglia interna della R26 è un punto per l'engine. |
| Muse 5 — ordine del tasto tondo | **Corretto.** `fluidPressable` precede il ritaglio. La pressione visiva è da osservare nella A26. |
| Sol 7, Muse 6 — portoghese brasiliano | **Corretto.** La frase sulle playlist usa «conexão» e «conta conectada». La A24 include la frase completa. |
| Sol, sospetto su «Riprova» — normalizzazione Soloist | **Confermato e corretto.** Il punto comune legge sempre la normalizzazione attiva, anche con una vecchia preferenza spenta. `ReviewSoloistLabChoiceTest` interroga l'host Android prima di creare il collegamento al player. |
| Muse 8 — il testo grande può prendere il gesto verso il basso | **Da verificare su telefono.** La A26 ora chiede di provare dalla zona di testo e da fuori, con il testo al 200%. |
| Muse 9 — prove mancanti | **Corretto.** Le tre prove della revisione sono nella suite JVM. Le verifiche coprono anche la ripresa della storia, il ritorno dal selettore, la lista vuota, la scelta a 32 bit e la pillola dopo un rifiuto. |

### Corse dopo la revisione

| Corsa | Esito | Verifica |
|---|---|---|
| `fy-ui-rev-mirati` | FAIL | PowerShell aveva separato l'argomento che abilita Soloist. Gradle si è fermato prima dei test. |
| `fy-ui-rev-mirati2` | FAIL | 55 test in 8 XML, 4 rossi. La prima prova di arresto richiedeva l'annullamento immediato. Le altre prove hanno richiesto una directory nativa fittizia, un nuovo flusso di lettura per ogni apertura del PNG e una ricreazione completa dell'attività. |
| `fy-ui-rev-ciclo` | FAIL | 7 test in 2 XML, 1 rosso nella simulazione di ripristino con l'orologio di Compose fermo. |
| `fy-ui-rev-ricreazione` | PASS | 7 test in 2 XML, zero rossi. La prova usa `ActivityScenario.recreate()`. |
| `fy-ui-rev-con-soloist` | FAIL | APK debug e manifesto verdi. Soloist 145 verdi, Wear già aggiornato. App 2.519 test in 325 XML, tre rossi: due attese per il campione delle luci audio e un’attesa per il PNG della prova del selettore. |
| `fy-ui-rev-con-soloist-r2` | **PASS** | APK debug e manifesto verdi. App 2.519 test in 325 XML, Soloist 145 in 13 XML, Wear 202 in 39 XML. Zero fallimenti, errori o prove saltate. Wear rieseguito e Soloist già verificato nella corsa precedente. |
| `fy-ui-rev-senza-soloist` | FAIL | Manifesto verde. App 2.519 test, un rosso. `FluidOutputTooLargeException` nella prova del selettore: il registro della memoria della suite JVM ha rifiutato il PNG. La prova ora imposta il limite del telefono simulato. |
| `fy-ui-rev-senza-soloist-r2` | **PASS** | Manifesto verde. App 2.519 test in 325 XML, zero fallimenti, errori o prove saltate. |
| `fy-ui-rev-con-soloist-final` | **PASS** | Ultima versione della prova del PNG. APK debug già aggiornato, manifesto verde. Rieseguiti app 2.519 test in 325 XML, Soloist 145 in 13 XML e Wear 202 in 39 XML. Zero fallimenti, errori o prove saltate. |

## Le prove sul telefono

Nel [foglio delle prove](PROVE-SESSIONE.md), **A21–A27** coprono ricerche recenti, Wrapped,
lingue e il passaggio facoltativo alla build senza Soloist. Nel blocco B, la pagina e il controllo
della normalizzazione sono insieme in **B5**. Il Laboratorio è in **B31**.

## Richieste all'engine

Una, bassa: **FY-50**, il foglio Condividi dalle risorse dell'app (oggi le sue 30 parole si passano una per una). In [RICHIESTE-FY-INTERFACCIA.md](RICHIESTE-FY-INTERFACCIA.md).

## Domande per Alessio

1. **Ricerche recenti**: le righe di artisti, album e playlist si tolgono col gesto (o con «Cancella»), ma
   non hanno il menu «…» come i brani. Va bene così, o vuoi il «…» anche lì (con «Togli dalle ricerche
   recenti» e poco altro)?
