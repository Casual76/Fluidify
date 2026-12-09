# Fluidify e il «Salto Estetico» del Fluid Engine

- **Ramo** `t3/fluidify-salto-estetico`, dalla base `origin/t3/fluidify-r36` `9b055b7d`
- **Engine** R36 `9ef28de445ab9ddf9c867226cbbfad3e2a9e6981` (invariato: nessun file dentro `engine/`)
- **Data** 9 dicembre 2026
- **Ambiente di build** VM Cloud Linux (16 core, 62 GiB RAM), Gradle tramite `gradle-slots`
- **Scelta di Alessio** 8/12 alle 19:40: adottare tutti e quattro i gruppi di novità

## In parole semplici

L'app adotta i componenti nuovi del Salto Estetico (engine R35) in quattro punti:

1. **Ricerca e ordinamento.** Nelle raccolte la barra di ricerca è di vetro e, mentre scrivi, si apre verso il basso dicendo quante raccolte restano. In Libreria l'ordinamento è un selettore: il tasto mostra il criterio in uso e la tendina esce dallo stesso vetro.
2. **Lettore.** Copertina e Testo sono schede di vetro con la parola accanto all'icona. Radio, Coda e Aggiungi a playlist stanno in un'unica capsula di vetro.
3. **Guida Soloist.** Scaricare e collegare hanno un tasto a goccia che mostra «in corso», la spunta o «Riprova». L'errore della chiave compare in una pillola di vetro sotto il campo. Lo stesso vale per i tre campi d'installazione dell'orologio.
4. **Conferma finale.** Quando la configurazione di Soloist finisce dopo un tuo tocco, compare a tutto schermo «Soloist è pronto» con la spunta, e l'onda parte dal tasto che hai premuto. Succede una volta sola per configurazione.

Il comportamento di prima resta lo stesso: la ricerca tiene la parola cercata, l'ordinamento si salva come prima e TalkBack ha nomi per tutto. Le eccezioni volute sono scritte sotto, schermata per schermata.

## Cosa cambia per chi usa l'app

### Libreria

- **Ricerca.** La barra è `FluidExpandableSearch`. Appena scrivi, il vetro della barra si allunga verso il basso e dice quanti elementi restano («2 elementi») oppure «Nessuna raccolta trovata». Le raccolte restano sotto, nella pagina, con copertine, puntine e menu. La goccia × cancella. Svuotata la ricerca, il vetro si richiude. La riga «Nessuna raccolta trovata», che prima stava fra le copertine, ora sta dentro il vetro e c'è una volta sola.
- **Ordinamento.** Prima era un tasto con le frecce in fondo alla riga dei filtri: apriva un menu con i tre criteri e la voce «Decrescente». Ora sta sulla riga del conteggio, sotto il titolo:
  - un **selettore** (`FluidSelect`) che mostra il criterio in uso («Aperte di recente», «Nome», «Ordine di Spotify»). Toccandolo, la tendina cresce dal tasto nella stessa superficie di vetro. TalkBack lo chiama «Ordina» e dice il criterio e se è aperto o chiuso;
  - accanto, un **interruttore** per il verso, con l'icona crescente o decrescente. È acceso quando l'ordine è al contrario, e TalkBack dice «Decrescente, attivo» oppure «non attivo».
  Criterio e verso si salvano dove si salvavano prima (`LibraryViewStore`) e si ritrovano riaprendo l'app.
- **Filtri.** La riga dei filtri ora prende tutta la larghezza, perché l'ordinamento non sta più lì.

### Aggiungi a playlist (dal lettore o da un brano)

- La ricerca del foglio è la stessa barra espandibile: dentro il vetro compare quante playlist restano, oppure «Nessuna raccolta trovata». La scritta «Non ci sono playlist nell'account» resta nella pagina, perché non riguarda la ricerca.

### Playlist e album: «Cerca fra i brani»

- La barra è `FluidExpandableSearch` con la goccia ×. Dentro il vetro che si apre ci sono «N di M brani caricati» e, mentre arrivano altri brani, «cerco solo fra quelli già caricati».
- **Cambio voluto:** prima il conteggio stava sempre sotto il campo, anche con il campo vuoto. Ora compare quando c'è qualcosa scritto oppure mentre si caricano altri brani. Con il campo vuoto il conteggio diceva solo «M di M» e non aggiungeva nulla.

### Lettore (telefono, e tablet sotto gli 840 dp di larghezza)

- **Copertina e Testo** passano dal controllo segmentato a `FluidGlassTabs`. La pillola si sposta come una lente e la scheda è larga quanto le sue parole, non più il 46% della riga. Ogni scheda ha icona e parola; l'icona è piena sulla vista mostrata. Con il karaoke attivo, l'alone resta sull'icona di «Testo». TalkBack legge la parola una volta sola («Testo, scheda, selezionata»). Toccare la vista già mostrata non fa nulla, come prima.
- **Crediti** resta un tasto a parte, perché apre una pagina e non è una terza vista. Con i crediti aperti le schede restano su «Copertina», come prima.
- **Radio, Coda, Aggiungi a playlist** diventano un `FluidGlassButtonGroup`: una capsula di vetro sola invece di tre dischi. Coda e Playlist sono interruttori: TalkBack dice «attivo» quando il loro pannello è aperto, e un secondo tocco lo chiude come prima. L'icona della playlist resta il cuore, la spunta o il più, ed è colorata se il brano è già da qualche parte.
- **Tablet in orizzontale (≥ 840 dp, quindi il Tab S9 girato):** il lettore usa la sua barra di azioni affiancata, che **non cambia**. Il motivo è sotto, in «Scelte scartate».

### Guida Soloist (Impostazioni → Laboratorio → Soloist)

- **Passo 1, chiave.** Se la chiave non va, il motivo preciso («chiave non valida», «rifiutata dall'account», «non salvata») compare in una **pillola di vetro rossa** sotto il campo (`FluidTextFieldErrorStyle.Pill`, cioè `FluidInputErrorPill`). TalkBack lo dice come errore del campo, in modo cortese. Resta finché non salvi un'altra chiave, come la riga rossa di prima.
- **Passo 2, download.** Un solo **tasto a goccia** (`FluidDropletActionButton`) segue tutto il download:
  - a riposo dice «Scarica», con la goccia staccata;
  - mentre scarica la goccia si fonde nella capsula con l'anello, dice «Scaricamento» ed è spento (TalkBack dice «disattivato»);
  - a fine download mostra la spunta e dice «Scaricato»;
  - dopo un errore dice «Riprova» e la goccia si stacca di nuovo.
  La riga dei giorni di validità resta sotto. Se il download era già fatto quando arrivi al passo, resta la sola riga di testo, come prima.
- **Passo 3, collegamento.** Stesso tasto a goccia: «Inizia il collegamento», poi «Collegamento» mentre Soloist aspetta l'app di Spotify, poi la spunta «Collegato». Dopo «non parte» o dopo il tempo scaduto diventa «Riprova». Durante l'attesa restano sotto la frase che spiega cosa fare e «Annulla». «Dimentica e ricollega» (Soloist collegato a un altro account) resta un tasto normale, perché è un'altra azione e non un nuovo tentativo.
- I tre «Riprova» della guida di prima (download, «non parte», tempo scaduto) sono tutti dentro questi due tasti.

### Conferma «Soloist è pronto»

- Compare a tutto schermo (`FluidFullScreenConfirmation`, preset Successo) quando la configurazione diventa completa **dopo un tuo tocco** in uno dei passi della guida. La medaglia di vetro disegna la spunta, poi arrivano il titolo «Soloist è pronto» e la frase «Ora Fluidify suona con Soloist, il player di Spotify».
- **Onda.** Nelle build con Soloist l'onda `FluidSweep` parte dal tasto a goccia che hai premuto per ultimo, di solito «Inizia il collegamento», e attraversa la pagina. Le build senza Soloist non hanno l'host dell'onda: la loro struttura non cambia.
- **Una volta sola per configurazione.** L'app ricorda in `fluidify_soloist_ready` se la configurazione corrente è già stata festeggiata. Se dimentichi il collegamento, togli la chiave o riscarichi Soloist e poi rifai l'ultimo passo, conta come una configurazione nuova. Una configurazione trovata già completa all'apertura della guida, per esempio fatta prima di questa versione, viene segnata senza festeggiarla, così la conferma non arriva mai in ritardo e fuori contesto.
- **Chiusura.** Si chiude toccando dove vuoi, con Indietro, oppure da sola dopo circa 2 secondi. Se in Android è impostato «Tempo per agire», l'attesa si allunga.
- **Rimuovi animazioni:** niente onda e niente sfocatura, solo una dissolvenza breve con la spunta già disegnata.
- **TalkBack:** titolo e frase vengono letti una volta, insieme. La conferma non sparisce da sola e mostra un tasto «Fatto» raggiungibile.

### Impostazioni → Orologio → Installa (solo build non release)

- Gli errori dei tre campi compaiono nella pillola di vetro sotto il campo, al posto della riga rossa:
  - **indirizzo di accoppiamento** senza porta: «Orologio non trovato…», come prima;
  - **codice** che non ha sei cifre, oppure che l'orologio ha rifiutato durante l'installazione: «Codice non accettato…». Prima il rifiuto dell'orologio compariva solo nella riga di stato in fondo;
  - **secondo indirizzo** (Debug wireless) quando il telefono non ne ha mai sentito la porta dopo l'accoppiamento: «Orologio non trovato…». Prima questo errore compariva solo nella riga di stato. Il suggerimento grigio del campo torna appena l'errore sparisce.
- Scrivendo nel campo la pillola sparisce. La riga di stato in fondo continua a raccontare tutto il tentativo. Gli errori che riguardano tutto il tentativo, cioè rete, tempo scaduto, connessione rifiutata, download e installazione, restano solo lì.

## File toccati

| File | Cosa |
|---|---|
| `app/src/main/java/dev/lelonio/square/ui/library/I09CollectionSearch.kt` | Ricerca delle raccolte come `FluidExpandableSearch` con la riga di riepilogo (`I09SearchSummary`, regione «polite») |
| `app/src/main/java/dev/lelonio/square/ui/library/LibraryScreen.kt` | Intestazione: conteggio + `FluidSelect` + interruttore del verso; `FluidSelectHost` attorno alla pagina; tolta la riga «nessun risultato» fra le copertine |
| `app/src/main/java/dev/lelonio/square/ui/library/PlaylistScreen.kt` | «Cerca fra i brani» come `FluidExpandableSearch` con conteggio e avviso di caricamento dentro il vetro |
| `app/src/main/java/dev/lelonio/square/ui/player/AddToPlaylistSheet.kt` | Il foglio passa conteggio e parole alla ricerca espandibile |
| `app/src/main/java/dev/lelonio/square/ui/player/PlayerPanel.kt` | `FluidGlassTabs` al posto di `FluidSegmentedControl`; icona tinta dal colore delle schede, senza nome doppio |
| `app/src/main/java/dev/lelonio/square/ui/player/PlayerScreen.kt` | `TrackActionsGroup` con `FluidGlassButtonGroup` (radio, coda, playlist) |
| `app/src/main/java/dev/lelonio/square/ui/soloist/SoloistGuideSheet.kt` | Campo chiave con pillola; tasti a goccia di download e collegamento; collegamento con la conferma finale |
| `app/src/main/java/dev/lelonio/square/ui/soloist/SoloistReady.kt` (nuovo) | Regola «una volta per configurazione» (`SoloistReadyGate`), stato della conferma, `SoloistReadyConfirmation`, `SoloistSweepRoot` |
| `app/src/main/java/dev/lelonio/square/ui/settings/WatchInstallRows.kt` | Pillola d'errore sui tre campi, errore dell'installazione sul campo a cui si riferisce (`watchInstallFieldErrors`) |
| `app/src/main/java/dev/lelonio/square/ui/SquareApp.kt` | `SoloistSweepRoot` attorno alla radice (solo build con Soloist) e `SoloistReadyConfirmation` sopra l'host dei modali |
| `app/src/main/res/values{,-it,-de,-es,-fr,-hi,-pt,-tr}/salto_estetico.xml` (nuovi) | Le 7 frasi nuove, in 8 lingue |
| `app/src/test/…` | 4 file di prove nuovi e un adattamento, vedi «Prove» |

## Scelte fatte

- **I risultati restano nella pagina; dentro il vetro va il riepilogo.** `FluidExpandableSearch` apre un corpo di vetro sotto la barra. Metterci dentro le raccolte avrebbe mostrato ogni raccolta due volte, nel vetro e nella pagina, oppure avrebbe tolto alla pagina copertine, puntine, menu a pressione lunga, trascinamenti e download. Dentro il vetro va quindi la risposta della ricerca, cioè quanti risultati ci sono o nessuno, mentre i risultati stessi restano dove si usano. Le prove esistenti della ricerca (`I09CollectionSearchUiTest`, `PlaylistSearchUiTest`) passano senza modifiche.
- **Il verso dell'ordinamento è un interruttore a parte.** Un `FluidSelect` tiene una scelta sola. Il vecchio menu aveva due sezioni, il criterio e il verso, quindi ora ci sono due controlli affiancati.
- **`FluidSelectHost` attorno alla Libreria.** Senza host il selettore apre la tendina in una finestra pop-up separata, dove il vetro non può essere lo stesso del tasto. Con l'host la tendina cresce nella stessa finestra e nella stessa superficie.
- **Nelle schede l'icona prende il colore dalle schede.** `FluidGlassTabs` disegna ogni scheda più volte: a riposo, attraverso la lente e nell'accento. Un'icona col suo colore fisso sarebbe rimasta grigia nella lente mentre la parola cambiava colore. Il nome per TalkBack è la parola; l'icona non ne ha uno, così il nome non viene letto due volte.
- **Il gruppo di tasti è solo radio, coda e playlist.** Sono comandi sullo stesso brano. Il trasporto ha il tasto play volutamente più grande e staccato. I due tasti della barra in alto portano a posti diversi (l'app Spotify e i dispositivi).
- **Le gocce sono tasti di stato.** Durante il lavoro e dopo la spunta non accettano tocchi e TalkBack li dice disattivati: non sono tasti morti, perché dicono lo stato. Gli stati vengono dai fatti che la guida aveva già (`soloistDownloadAction`, `soloistPairAction`, funzioni pure).
- **La conferma risponde a un tocco.** È mostrata solo se la configurazione si completa mentre la guida è aperta e dopo che hai premuto un suo tasto. Tornare dall'app di Spotify con la guida ancora aperta conta: è il caso normale del collegamento.
- **L'onda è solo nelle build con Soloist e senza inclinazione della pagina.** `FluidSweepHost` avvolge la radice dell'app, perché il foglio della guida viene disegnato dall'host dei modali alla radice: è il primo punto comune al tasto e alla pagina. A riposo costa un layer che non fa nulla. L'inclinazione (`enablePageLean`) è spenta perché scala tutta la pagina al 97,6%, e la pagina di Fluidify è fatta di vetro. La regola dell'engine dice di non scalare mai un nodo di vetro da un antenato (vedi la richiesta SE-1).
- **Orologio: errore dell'installazione sul campo giusto.** Il codice rifiutato e la porta di Debug wireless mai sentita riguardano un campo preciso, quindi vanno sotto quel campo. Gli altri errori riguardano tutto il tentativo e restano nella riga di stato.

## Scelte scartate

- **Barra di azioni del lettore su tablet (≥ 840 dp).** Lì Coda, Testo e Crediti sono interruttori che si possono spegnere tutti: nessun pannello aperto è uno stato valido. Le schede di vetro hanno sempre una scheda scelta e ignorano il tocco su quella già scelta, quindi avrebbero tolto la possibilità di chiudere il pannello dalla barra. Radio, Playlist e Video sono distribuiti lungo tutta la larghezza insieme agli altri: chiuderne due in una capsula avrebbe spezzato la barra. La barra resta com'era. Se Alessio vuole il gruppo anche lì, serve un disegno nuovo della barra; lo segno nei punti aperti.
- **Gruppo di vetro per i comandi di riproduzione.** Precedente, play e successivo hanno pesi diversi di proposito. Una capsula unica li avrebbe resi uguali.
- **Goccia anche per «Salva la chiave» e «Dimentica e ricollega».** Per sicurezza il campo della chiave si svuota appena premi «Salva»: un «Riprova» sul tasto non avrebbe nessuna chiave da riprovare, e bisogna incollarla di nuovo. L'esito lo dicono già la pillola o la riga «chiave salvata». «Dimentica e ricollega» è un’azione diversa da un nuovo tentativo.
- **`FluidActionButton` con `droplet`.** Il preset di `FluidActionButton` porta parole generiche («Scarica», «Riprova»…), mentre qui servono le parole della guida per ogni stato. `FluidDropletActionButton` con le etichette esplicite fa la stessa goccia con le parole giuste.
- **Inclinazione della pagina durante l'onda.** Spenta, vedi sopra e SE-1.

## Prove aggiunte

| File | Cosa prova |
|---|---|
| `app/src/test/java/dev/lelonio/square/ui/library/SaltoLibrarySearchSortTest.kt` (4 test) | La ricerca si apre con il conteggio dentro il vetro, le raccolte restano nella pagina, «nessun risultato» c'è una volta sola ed è «polite», svuotando si richiude; anche in griglia; il selettore si chiama «Ordina», dice il criterio, salva la scelta e la ritrova; il verso è un interruttore salvato e ritrovato |
| `app/src/test/java/dev/lelonio/square/ui/player/SaltoPlayerControlsTest.kt` (5 test) | Schede «Copertina/Testo»: ruolo scheda, nome letto una volta, cambio, tocco sulla scheda già scelta senza effetto, crediti a parte, testo al 200%; gruppo: radio come comando, coda e playlist come interruttori che si aprono e chiudono, nomi giusti per cuore, spunta e più, radio assente |
| `app/src/test/java/dev/lelonio/square/ui/soloist/SoloistSaltoEsteticoTest.kt` (11 test) | Stati delle gocce dai fatti della guida; goccia di download e di collegamento: nome detto in ogni stato, tocco accettato solo a riposo e dopo l'errore; pillola d'errore della chiave (errore del campo, regione «polite», sostituita e tolta); regola «una volta per configurazione» (anche fra processi, e di nuovo per una configurazione nuova); conferma: spunta, parole, annuncio unico, chiusura col tocco, chiusura da sola senza TalkBack, tasto «Fatto» e nessuna chiusura da sola con TalkBack, «Rimuovi animazioni» |
| `app/src/test/java/dev/lelonio/square/ui/settings/WatchInstallFieldErrorsTest.kt` (5 test) | Quale errore va sotto quale campo, e quando sparisce |

In tutto **25 test nuovi in 4 classi**, tutti in `:app`. Girano uguali con e senza Soloist: la regola della conferma e i tasti a goccia si provano da soli, senza il runtime.

**Prova esistente adattata:** `AdaptivePlayerScreenshots.openPanel` cercava «Testo» per descrizione del contenuto. Sotto gli 840 dp la scheda ora si chiama con la sua parola, cioè come testo con ruolo di scheda, e non più con una descrizione dell'icona. L'aiuto ora accetta l'una o l'altra. Le asserzioni del tablet (barra di azioni) non cambiano.

## Esiti delle corse sulla VM

Tutte le corse passano da `gradle-slots`, con le stesse opzioni della R36: Java 21, `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`, `-Pkotlin.daemon.jvmargs=-Xmx4096m`, `--max-workers=2`, `--no-daemon --no-watch-fs --no-build-cache --continue`, e il wrapper LF (`sh gradlew.lf`). Prima di ogni corsa completa ho tolto gli XML e il rapporto D7 della corsa precedente, così i numeri vengono solo da quella corsa. Log, XML, rapporti D7 e APK sono archiviati sulla VM in `build/salto-verifica/` (non tracciata).

### Le due corse complete

| Corsa | Esito | Durata | Attesa in coda | Picco RAM | XML JUnit | Manifest D7 |
|---|---|---:|---:|---:|---|---|
| `fy-salto-con-soloist` | **PASS** | **18 min 17 s** | 17 min 17 s | 14.988 MB | **436 classi, 3.216 test** | **PASS**, 89 voci, identico a `release-soloist.txt` |
| `fy-salto-senza-soloist` | **PASS** | **18 min 3 s** | 9 min 58 s | 9.042 MB | **388 classi, 2.869 test** | **PASS**, 85 voci, identico a `release.txt` |

Con Soloist la corsa è `:app:testDebugUnitTest :core:testDebugUnitTest :soloist:testDebugUnitTest :wear:testDebugUnitTest :wear-protocol:test :app:checkReleaseManifestComponents :app:assembleDebug :wear:assembleDebug -Pfluidify.soloist=true`. Senza Soloist è `:app:testDebugUnitTest :wear:testDebugUnitTest --rerun :app:checkReleaseManifestComponents`, come nella R36. La corsa con Soloist ha ricompilato anche il core Rust (`:core:cargoBuild`), perché questa cartella di lavoro non aveva ancora output di Cargo.

Tutti gli XML riportano `failures=0`, `errors=0` e `skipped=0`.

| Modulo | Con Soloist, classi / test | Senza Soloist, classi / test | Base R36 (con / senza) |
|---|---:|---:|---:|
| `:app` | 348 / 2.666 | 348 / 2.666 | 344 / 2.641 |
| `:core` | 16 / 62 | — | 16 / 62 |
| `:soloist` | 17 / 188 | — | 17 / 188 |
| `:wear` | 40 / 203 | 40 / 203 | 40 / 203 |
| `:wear-protocol` | 15 / 97 | — | 15 / 97 |
| **Totale** | **436 / 3.216** | **388 / 2.869** | 432 / 3.191 · 384 / 2.844 |

La differenza con la base è esattamente quella delle prove nuove: 4 classi e 25 test in `:app`. Nessuna prova esistente è stata tolta o saltata.

**APK debug con Soloist** (compilati sulla VM, quindi firmati con il certificato debug della VM: per il Tab S9 vanno ricompilati sul PC locale, vedi R36):

| APK | Dimensione | SHA-256 |
|---|---:|---|
| `app-debug.apk` | 72.453.797 byte | `9012d728221b06002c6165a3a42f096b1c2c61af9c7f2877a779b0d4cc114082` |
| `wear-debug.apk` | 162.565.517 byte | `c40b42d12f84b605be8bfcbc819516ba3810152963bbbf238d1f0d9b8d1a4b22` |

L'APK dell'orologio ha la stessa dimensione della R36: questo lavoro non tocca `:wear`.

### Corse mirate prima delle complete

| Corsa | Esito | Cosa ho imparato e corretto |
|---|---|---|
| `fy-salto-compile-1` | FAIL subito (0 s) | Il runner lancia `./gradlew`, che ha fine riga CRLF. Da lì in poi tutte le corse usano `sh gradlew.lf`, come nella R36. |
| `fy-salto-mirati-1` | Interrotta (SIGTERM dopo 69 s) | Fermata dallo stop dell'account Claude secondario. Nessun processo Java è rimasto vivo. |
| `fy-salto-mirati-2` | FAIL in compilazione delle prove | Il codice dell'app compilava già. Un nome di prova conteneva «:», che la JVM non accetta: l'ho cambiato in «-». |
| `fy-salto-mirati-3` | 77 test, 3 rossi | Le tre prove sulla chiusura della conferma non trovavano il nodo dell'engine. Il tag di prova che avevo messo sulla conferma, sullo stesso nodo, copriva quello dell'engine (`fluid_confirmation_overlay`). Ho tolto il tag dell'app: la conferma non ne ha bisogno. |

## Richieste per l'engine

Nessuna è bloccante: l'app funziona con la R36 così com'è. Sono proposte da girare all'engine.

| Sigla | Cosa | Perché | Priorità | Dove si vede |
|---|---|---|---|---|
| **SE-1** | `FluidSweepHost`: l'inclinazione della pagina (`enablePageLean`, accesa di serie) scala tutta la pagina fino al 97,6%. Serve un'inclinazione che non scali gli antenati del vetro, per esempio solo traslazione o crescita nella geometria, oppure un default spento quando sotto c'è vetro, scritto nella scheda. | Contraddice la regola dell'engine «mai scalare un nodo di vetro da un antenato» (`regole.md`): il vetro rifrange contenuto che non è più lì. Fluidify l'ha spenta (`SoloistSweepRoot`) e perde una parte della coreografia. | Media | Conferma «Soloist è pronto», build con Soloist |
| **SE-2** | `FluidDropletActionButton`: l'etichetta è su una riga sola (`maxLines = 1`, puntini). Servono due righe oppure un rimpicciolimento automatico con il testo grande. | Al 200% le etichette lunghe di alcune lingue rischiano i puntini, per esempio «Inizia il collegamento», «Verbindung starten» e «फिर से कोशिश करें». Il `FluidButton` a tutta larghezza di prima andava a capo. TalkBack legge comunque il nome intero. | Media, **da confermare sul Tab S9** | Guida Soloist, passi 2 e 3, testo al 200% |
| **SE-3** | `FluidFullScreenConfirmation`: lo strato a tutto schermo è un `clickable` senza nome né `onClickLabel`. Serve un'etichetta di chiusura, per esempio «Chiudi», oppure togliere quel nodo dalla semantica quando c'è il tasto d'azione. | Con TalkBack l'esplorazione al tocco può fermarsi su un nodo cliccabile senza nome. | Bassa | Conferma «Soloist è pronto» con TalkBack |
| **SE-4** | `FluidSelect`: dire nella scheda che senza `FluidSelectHost` la tendina va in una `Popup` separata e non condivide il vetro col tasto. | Senza host il selettore funziona, ma non è «tasto e tendina nella stessa superficie», che è il motivo per sceglierlo. Fluidify ha aggiunto l'host alla Libreria. | Bassa (documentazione) | Libreria, tendina dell'ordinamento |

## Lista di controlli per il Tab S9

Build debug **con Soloist** compilata sul PC locale: il certificato della VM è diverso, vedi R36. Per ogni punto: tema chiaro e scuro (Impostazioni → Aspetto), e testo al 200% (Impostazioni Android → Display → Dimensione carattere al massimo).

**Libreria** (tablet in orizzontale, poi in verticale)

1. Sotto il titolo c'è la riga con il conteggio, il selettore «Ordina» e l'interruttore del verso. Al 200% niente di sovrapposto, e il criterio si legge o al massimo finisce coi puntini dentro il selettore.
2. Tocca il selettore: la tendina cresce dal tasto nello stesso vetro, senza un rettangolo separato o uno sfarfallio. Scegli «Ordine di Spotify»: l'ordine cambia e il tasto mostra il nuovo criterio. Chiudi e riapri l'app: il criterio è rimasto.
3. Tocca l'interruttore del verso: si accende e l'ordine si capovolge. Riaprendo l'app resta acceso.
4. Scrivi «a» nella ricerca: il vetro della barra si allunga verso il basso con «N elementi»; le copertine restano sotto, si aprono e la pressione lunga mostra il menu. Scrivi una parola senza risultati: «Nessuna raccolta trovata» compare una volta sola, dentro il vetro. Tocca la goccia ×: il vetro si richiude e tornano tutte le raccolte.
5. I filtri: la riga scorre di lato e «Scaricati» si raggiunge.

**Playlist o album lungo**

6. Tocca la lente «Cerca fra i brani»: il campo prende il fuoco. Scrivi qualcosa: dentro il vetro «N di M brani caricati», e i brani sotto si suonano e si trascinano come prima. Su una playlist che sta ancora caricando compare anche «cerco solo fra quelli già caricati».

**Aggiungi a playlist** (dal lettore)

7. Cerca una playlist: il conteggio sta dentro il vetro e il tocco sulla riga aggiunge il brano come prima.

**Lettore**

8. **Tablet in orizzontale:** la barra di azioni (Coda, Testo, Crediti, Radio, Playlist) è **uguale a prima**. Va controllato che non sia cambiato nulla.
9. **Tablet in verticale** (o telefono): sotto il titolo c'è una sola capsula di vetro con Radio, Coda e Playlist. Tocca Coda: si accende e si apre la coda; un secondo tocco la chiude. Lo stesso per Playlist.
10. Sotto la barra di avanzamento ci sono le schede «Copertina / Testo» con icona e parola. Tocca «Testo»: la pillola scivola come una lente e si apre il testo. Con il karaoke attivo l'icona di «Testo» ha l'alone. Al 200% le parole delle schede sono intere o con i puntini, mai sovrapposte. «Crediti» resta un tasto tondo a destra.

**Guida Soloist** (Impostazioni → Laboratorio → Soloist, oppure «Continua la configurazione» nella pagina Soloist)

11. Passo 1: incolla una chiave sbagliata e salva. Sotto il campo compare la pillola di vetro rossa con il motivo. Con TalkBack viene letta una volta.
12. Passo 2: tocca «Scarica». La goccia si fonde nel tasto con l'anello e dice «Scaricamento», poi compare la spunta «Scaricato». Al 200% controlla che l'etichetta non sia tagliata (**SE-2**).
13. Passo 3: tocca «Inizia il collegamento». Il tasto dice «Collegamento»; sotto c'è la frase d'attesa con «Annulla». Scegli il dispositivo nell'app di Spotify e torna: spunta «Collegato».
14. Subito dopo compare a tutto schermo **«Soloist è pronto»**. L'onda parte dal tasto del passo 3, il vetro della medaglia disegna la spunta e poi arrivano le parole. Si chiude da sola dopo circa 2 secondi, oppure con un tocco o con Indietro.
15. Riapri la guida, oppure aspetta qualche secondo con la guida aperta: la conferma **non** ricompare.
16. Con **Rimuovi animazioni** (Impostazioni Android → Accessibilità) rifai dal punto 13 dopo «Dimentica il collegamento» nella pagina Soloist: niente onda, solo una dissolvenza breve.
17. Con **TalkBack**: la conferma legge titolo e frase una volta, non sparisce da sola e ha il tasto «Fatto» che la chiude.

**Orologio** (solo build debug: Impostazioni → Orologio → «Installa sull'orologio»)

18. Premi «Associa e installa» con i campi vuoti: le pillole rosse compaiono sotto indirizzo e codice. Scrivendo nel campo, la sua pillola sparisce. Al 200% le pillole vanno a capo senza coprire il campo dopo.

## Punti aperti

- **Barra di azioni del lettore su tablet in orizzontale.** È rimasta com'era (vedi «Scelte scartate»). Se Alessio vuole il gruppo di vetro anche lì, serve un disegno nuovo della barra.
- **Etichette delle gocce al 200%** (SE-2): da guardare sul Tab S9, al punto 12 della lista.
- **Onda senza inclinazione della pagina** (SE-1): resta così finché l'engine non dà un'inclinazione sicura per il vetro.
- La R36.1 con la correzione del bordo elastico la aggancia l'orchestratore. Questo ramo resta sulla R36.
