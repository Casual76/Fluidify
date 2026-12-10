# Fluidify e il «Salto Estetico» del Fluid Engine

- **Ramo** `t3/fluidify-salto-estetico`, dalla base `origin/t3/fluidify-r36` `9b055b7d`
- **Engine** R36.1 `e0466b466e21a56c6e294784b353d27005920a12` (agganciata sullo stesso ramo, vedi `engine/R36.1.md`); nessun file dentro `engine/`
- **Data** 9 dicembre 2026, con le correzioni della revisione indipendente del 10 dicembre
- **Ambiente di build** VM Cloud Linux (16 core, 62 GiB RAM), Gradle tramite `gradle-slots`
- **Scelta di Alessio** 8/12 alle 19:40: adottare tutti e quattro i gruppi di novità

## In parole semplici

L'app adotta i componenti nuovi del Salto Estetico (engine R35) in quattro punti:

1. **Ricerca e ordinamento.** Nelle raccolte la barra di ricerca è di vetro e, mentre scrivi, si apre verso il basso dicendo quante raccolte restano. In Libreria l'ordinamento è un selettore: il tasto mostra il criterio in uso e la tendina esce dallo stesso vetro.
2. **Lettore.** Copertina e Testo sono schede di vetro con la parola accanto all'icona. Radio, Coda e Aggiungi a playlist stanno in un'unica capsula di vetro.
3. **Guida Soloist.** Scaricare e collegare hanno un tasto a goccia che mostra «in corso», la spunta o «Riprova». Le parole sono corte, così stanno su un telefono anche col testo al 200%. Nei campi dell'orologio, il codice sbagliato compare in una pillola di vetro sotto il campo. I messaggi lunghi restano la riga rossa di prima, che va a capo e non si taglia mai.
4. **Conferma finale.** Quando la configurazione di Soloist finisce dopo un tuo tocco, compare a tutto schermo «Soloist è pronto» con la spunta, e l'onda parte dal tasto che hai premuto. Succede una volta sola per configurazione.

Il comportamento di prima resta lo stesso: la ricerca tiene la parola cercata, l'ordinamento si salva come prima e TalkBack ha nomi per tutto. Le eccezioni volute sono scritte sotto, schermata per schermata.

La revisione indipendente (Opus high) ha detto «non pronto, ma ci manca poco». Tutte le sue correzioni sono fatte, punto per punto nella sezione «Revisione indipendente».

## Cosa cambia per chi usa l'app

### Libreria

- **Ricerca.** La barra è `FluidExpandableSearch`. Appena scrivi, il vetro della barra si allunga verso il basso e dice quanti elementi restano («2 elementi») oppure «Nessuna raccolta trovata». Le raccolte restano sotto, nella pagina, con copertine, puntine e menu. La goccia × cancella. Svuotata la ricerca, il vetro si richiude. La riga «Nessuna raccolta trovata», che prima stava fra le copertine, ora sta dentro il vetro e c'è una volta sola.
- **Il numero sotto il titolo.** Mentre cerchi è lo stesso numero che dice il vetro della ricerca: con «Tutti» conta anche gli artisti trovati. Prima, con «Tutti» e una ricerca, i due numeri uno sopra l'altro erano diversi. Senza ricerca non cambia nulla.
- **Ordinamento.** Prima era un tasto con le frecce in fondo alla riga dei filtri: apriva un menu con i tre criteri e la voce «Decrescente». Ora sta sulla riga del conteggio, sotto il titolo:
  - un **selettore** (`FluidSelect`) che mostra il criterio in uso («Aperte di recente», «Nome», «Ordine di Spotify»). Toccandolo, la tendina cresce dal tasto nella stessa superficie di vetro. TalkBack lo chiama «Ordina» e dice il criterio e se è aperto o chiuso;
  - accanto, un **interruttore** per il verso, con l'icona crescente o decrescente. È acceso quando l'ordine è al contrario, e TalkBack dice «Decrescente, attivo» oppure «non attivo».
  Criterio e verso si salvano dove si salvavano prima (`LibraryViewStore`) e si ritrovano riaprendo l'app.
- **Filtri.** La riga dei filtri ora prende tutta la larghezza, perché l'ordinamento non sta più lì.

### Aggiungi a playlist (dal lettore o da un brano)

- La ricerca del foglio è la stessa barra espandibile: dentro il vetro compare quante playlist restano, oppure «Nessuna raccolta trovata».
- Con un account senza playlist, «Non ci sono playlist nell'account» compare finché non scrivi niente. Quando scrivi, resta solo la risposta della ricerca: le due frasi non stanno più una sopra l'altra.

### Playlist e album: «Cerca fra i brani»

- La barra è `FluidExpandableSearch` con la goccia ×. Dentro il vetro che si apre ci sono «N di M brani caricati» e, mentre arrivano altri brani, «cerco solo fra quelli già caricati».
- **Cambio voluto:** prima il conteggio stava sempre sotto il campo, anche con il campo vuoto. Ora compare quando c'è qualcosa scritto oppure mentre si caricano altri brani. Con il campo vuoto il conteggio diceva solo «M di M» e non aggiungeva nulla.

### Lettore (telefono, e tablet sotto gli 840 dp di larghezza)

- **Copertina e Testo** passano dal controllo segmentato a `FluidGlassTabs`, nella misura grande (`Large`): la pista è alta 48 dp, come il tasto tondo dei crediti accanto, e ogni scheda è un bersaglio comodo. La pillola si sposta come una lente e la scheda è larga quanto le sue parole, non più il 46% della riga. Ogni scheda ha icona e parola; l'icona è piena sulla vista mostrata. Col testo al 200% le schede scorrono di lato invece di tagliare le parole. Con il karaoke attivo, l'alone resta sull'icona di «Testo». TalkBack legge la parola una volta sola («Testo, scheda, selezionata»). Toccare la vista già mostrata non fa nulla, come prima.
- **Crediti** resta un tasto a parte, perché apre una pagina e non è una terza vista. Con i crediti aperti le schede restano su «Copertina», come prima.
- **Radio, Coda, Aggiungi a playlist** diventano un `FluidGlassButtonGroup`: una capsula di vetro sola invece di tre dischi. Coda e Playlist sono interruttori: TalkBack dice «attivo» quando il loro pannello è aperto, e un secondo tocco lo chiude come prima. L'icona della playlist resta il cuore, la spunta o il più, ed è colorata se il brano è già da qualche parte.
- **Tablet in orizzontale (≥ 840 dp, quindi il Tab S9 girato):** il lettore usa la sua barra di azioni affiancata, che **non cambia**. Il motivo è sotto, in «Scelte scartate».

### Guida Soloist (Impostazioni → Laboratorio → Soloist)

- **Passo 1, chiave.** Se la chiave non va, il motivo preciso («chiave non valida», «rifiutata dall'account», «non salvata») compare sotto il campo come **riga rossa**, come prima del Salto. Sono frasi con un'istruzione, troppo lunghe per le due righe della pillola col testo al 200% su un telefono: la pillola le avrebbe tagliate coi puntini. La riga rossa va a capo e non si taglia. Resta finché non salvi un'altra chiave. Quando l'engine avrà una pillola che cresce col testo (**SE-5**), potranno tornare in pillola.
- **Passo 2, download.** Un solo **tasto a goccia** (`FluidDropletActionButton`) segue tutto il download, con parole corte:
  - a riposo dice «Scarica», con la goccia staccata;
  - mentre scarica la goccia si fonde nella capsula con l'anello, dice «Scaricamento» ed è spento (TalkBack dice «disattivato»);
  - a fine download mostra la spunta e dice «Scaricato»;
  - dopo un errore dice «Riprova» e la goccia si stacca di nuovo.
  La riga dei giorni di validità resta sotto. Se il download era già fatto quando arrivi al passo, resta la sola riga di testo, come prima.
- **Passo 3, collegamento.** Stesso tasto a goccia: «Collega», poi «Collegamento» mentre Soloist aspetta l'app di Spotify, poi la spunta «Collegato». Dopo «non parte» o dopo il tempo scaduto diventa «Riprova». Il titolo del passo («Collega il tuo account») e le tre righe sotto dicono il resto. Durante l'attesa restano sotto la frase che spiega cosa fare e «Smetti di aspettare». «Dimentica e ricollega» (Soloist collegato a un altro account) resta un tasto normale, perché è un'altra azione e non un nuovo tentativo.
- **Parole corte in 8 lingue.** L'etichetta della goccia sta su una riga sola, e una parola troppo lunga finisce coi puntini. Per questo le gocce hanno parole loro, provate al 200% su un telefono da 360 dp: per esempio «Laden», «Verbinden» e «Wiederholen» in tedesco, «पुनः प्रयास» in hindi e «Repetir» in portoghese.
- I tre «Riprova» della guida di prima (download, «non parte», tempo scaduto) sono tutti dentro questi due tasti.

### Conferma «Soloist è pronto»

- Compare a tutto schermo (`FluidFullScreenConfirmation`, preset Successo) quando la configurazione diventa completa **dopo un tuo tocco** in uno dei passi della guida. La medaglia di vetro disegna la spunta, poi arrivano il titolo «Soloist è pronto» e la frase «Ora Fluidify suona con Soloist, il player di Spotify».
- **Onda.** Nelle build con Soloist l'onda `FluidSweep` parte dall'ultimo tasto della guida che hai premuto: la goccia di «Collega» o di «Scarica», «Salva la chiave» oppure «Dimentica e ricollega». Le build senza Soloist non hanno l'host dell'onda: la loro struttura non cambia.
- **Una vibrazione sola.** La conferma non vibra: ha già vibrato la goccia, mostrando la spunta.
- **Una volta sola per configurazione.** L'app ricorda in `fluidify_soloist_ready` se la configurazione corrente è già stata festeggiata. Se dimentichi il collegamento, togli la chiave o riscarichi Soloist e poi rifai l'ultimo passo, conta come una configurazione nuova. Una configurazione trovata già completa all'apertura della guida, per esempio fatta prima di questa versione, viene segnata senza festeggiarla, così la conferma non arriva mai in ritardo e fuori contesto. Lo stesso vale se chiudi la guida con «Più tardi» e il collegamento finisce dall'app di Spotify mentre la guida è chiusa.
- **Chiusura.** Si chiude toccando dove vuoi, con Indietro, oppure da sola dopo circa 2 secondi. Se in Android è impostato «Tempo per agire», l'attesa si allunga.
- **Rimuovi animazioni:** niente onda e niente sfocatura, solo una dissolvenza breve con la spunta già disegnata.
- **TalkBack:** titolo e frase vengono letti una volta, insieme. La conferma non sparisce da sola e si chiude col tasto «Fatto». Lo strato a tutto schermo, con TalkBack, non è un tasto: l'esplorazione al tocco non si ferma su un elemento senza nome.

### Impostazioni → Orologio → Installa (solo build non release)

- **Codice.** Un codice che non ha sei cifre, oppure che l'orologio ha rifiutato, compare nella **pillola di vetro** sotto il campo con una frase corta: «Codice non valido: ricontrollalo». La riga di stato in fondo continua a dire la frase lunga «Codice non accettato: controllalo e riprova».
- **I due indirizzi.** «Orologio non trovato: scrivi l'indirizzo mostrato nella schermata Debug wireless» è troppo lungo per la pillola: compare sotto il campo come **riga rossa**, intera.
  - sotto l'**indirizzo di accoppiamento**, quando manca la porta, come prima;
  - sotto il **secondo indirizzo** (Debug wireless), quando il telefono non ne ha mai sentito la porta dopo l'accoppiamento. Prima questo errore compariva solo nella riga di stato. Il suggerimento grigio del campo torna appena l'errore sparisce.
- **Accoppiamento non riuscito per un altro motivo.** Prima ogni errore di accoppiamento che non fosse di rete o di tempo veniva detto «codice sbagliato», e il campo del codice diventava rosso anche con un codice giusto. Ora il codice è sbagliato solo quando la libreria ADB fallisce lo scambio dopo la stretta di mano. Gli altri casi, per esempio una porta che non è quella di accoppiamento, dicono nella riga di stato «Associazione non riuscita: controlla che l'orologio mostri ancora il codice, poi riprova», e nessun campo diventa rosso.
- Scrivendo nel campo il suo errore sparisce. La riga di stato in fondo continua a raccontare tutto il tentativo. Gli errori che riguardano tutto il tentativo, cioè rete, tempo scaduto, connessione rifiutata, accoppiamento non riuscito, download e installazione, restano solo lì.

## Revisione indipendente: punto per punto

| # | Punto della revisione | Esito | Cosa è cambiato |
|---|---|---|---|
| 1 | Le pillole d'errore tagliano i messaggi lunghi (`maxLines = 2`) | **Corretto** | La pillola resta solo per i messaggi che stanno in due righe al 200% su 360 dp in tutte le 8 lingue (`PillSafeFieldErrors`, `fieldErrorStyle`). Oggi è uno solo: il codice dell'orologio, accorciato in «Codice non valido: ricontrollalo». Le tre frasi della chiave e «Orologio non trovato…» tornano riga rossa (`Inline`), che va a capo. Prova `SaltoNarrowPhoneTest`. Richiesta **SE-5** all'engine. |
| 2 | Le gocce al 200% su telefono | **Corretto** | Parole corte in 8 lingue per riposo e errore (`salto_soloist_download`, `_connect`, `_retry`); in hindi accorciate anche «in corso» e «fatto». Prova `SaltoNarrowPhoneTest`: per ogni lingua e ogni stato la goccia resta più stretta della guida (328 dp), e quindi la parola è intera. La lista per il Tab S9 chiede la prova a larghezza telefono. |
| 3 | Libreria: due numeri diversi con «Tutti» e una ricerca | **Corretto** | Lo stesso numero (`libraryHeaderCount`): mentre si cerca, sotto il titolo c'è il numero del vetro. Non ho nascosto il conteggio, perché la riga si sarebbe spostata al primo carattere. |
| 4 | TalkBack e lo strato della conferma | **Corretto** | `dismissOnTap = !screenReader`: con TalkBack si chiude solo con «Fatto». |
| 5 | Errore attribuito al campo sbagliato | **Corretto** | `Reason.UNKNOWN` e `watchPairingFailure`: «codice sbagliato» solo per i segnali della libreria dopo la stretta di mano («Could not exchange peer info.», «Exchanging message wasn't successful.», l'orologio che chiude a metà). Mandare a `UNKNOWN` tutto il resto, come chiesto alla lettera, avrebbe tolto l'errore sotto il campo anche ai codici davvero sbagliati, perché libadb 3.0.0 non ha un'eccezione sua per il codice sbagliato. |
| 6 | Onda anche da «Salva la chiave» e «Dimentica e ricollega» | **Corretto** | `fluidSweepOrigin` sui due tasti (`SWEEP_KEY`, `SWEEP_FORGET`). |
| 7 | Doppia vibrazione | **Corretto** | `haptic = false` sulla conferma: vibra solo la goccia. |
| 8 | Schede `Large` nel lettore | **Corretto** | `FluidGlassTabsSize.Large`. Le parole delle schede sono corte in tutte le lingue (la più lunga è «Şarkı sözleri»); al 200% su 360 dp la fila scorre e nessuna parola è tagliata (prova `SaltoNarrowPhoneTest`). Che al 100% stiano senza scorrere va guardato sul telefono o in schermo diviso (punto 10 della lista). |
| 9 | «Aggiungi a playlist»: due frasi insieme | **Corretto** | «Non ci sono playlist nell'account» solo a campo vuoto. |
| 10 | `onGuideRead` legge le preferenze sul thread principale | **Corretto** | Lettura e scrittura su `Dispatchers.IO`. Facendolo ho trovato e corretto un difetto di ordine: una lettura vecchia («non ancora completa») poteva arrivare dopo una nuova e far ricomparire la conferma. Ora le letture passano da un lucchetto equo preso nell'ordine in cui la guida le fa, e una lettura vecchia ancora in attesa viene scartata. |
| 11 | Prove mancanti | **Corretto** | Il tocco che segna la conferma, il reset alla chiusura, «Più tardi» seguito dal completamento senza conferma, `SoloistSweepRoot` con e senza Soloist, schede al 200% senza parole tagliate. Vedi «Prove aggiunte». |

Nessun punto è rimandato.

## File toccati

| File | Cosa |
|---|---|
| `app/src/main/java/dev/lelonio/square/ui/library/I09CollectionSearch.kt` | Ricerca delle raccolte come `FluidExpandableSearch` con la riga di riepilogo (`I09SearchSummary`, regione «polite») |
| `app/src/main/java/dev/lelonio/square/ui/library/LibraryScreen.kt` | Intestazione: conteggio + `FluidSelect` + interruttore del verso; `FluidSelectHost` attorno alla pagina; tolta la riga «nessun risultato» fra le copertine; stesso numero del vetro mentre si cerca (`libraryHeaderCount`) |
| `app/src/main/java/dev/lelonio/square/ui/library/PlaylistScreen.kt` | «Cerca fra i brani» come `FluidExpandableSearch` con conteggio e avviso di caricamento dentro il vetro |
| `app/src/main/java/dev/lelonio/square/ui/player/AddToPlaylistSheet.kt` | Il foglio passa conteggio e parole alla ricerca espandibile; «nessuna playlist» solo a campo vuoto |
| `app/src/main/java/dev/lelonio/square/ui/player/PlayerPanel.kt` | `FluidGlassTabs` (`Large`) al posto di `FluidSegmentedControl`; icona tinta dal colore delle schede, senza nome doppio |
| `app/src/main/java/dev/lelonio/square/ui/player/PlayerScreen.kt` | `TrackActionsGroup` con `FluidGlassButtonGroup` (radio, coda, playlist) |
| `app/src/main/java/dev/lelonio/square/ui/soloist/SoloistGuideSheet.kt` | Campo chiave con la regola della pillola; gocce di download e collegamento con parole corte; `rememberSoloistReadyTracker`; onda anche da «Salva la chiave» e «Dimentica e ricollega» |
| `app/src/main/java/dev/lelonio/square/ui/soloist/SoloistReady.kt` (nuovo) | Regola «una volta per configurazione» (`SoloistReadyGate`), letture in ordine fuori dal thread principale, `SoloistReadyConfirmation` (senza vibrazione, senza tocco sullo strato con TalkBack), `SoloistSweepRoot` |
| `app/src/main/java/dev/lelonio/square/ui/components/FieldErrorStyle.kt` (nuovo) | Quali messaggi possono stare nella pillola (`PillSafeFieldErrors`, `fieldErrorStyle`) |
| `app/src/main/java/dev/lelonio/square/ui/settings/WatchInstallRows.kt` | I tre campi come `WatchInstallField`; errore dell'installazione sul campo a cui si riferisce (`watchInstallFieldErrors`); riga di stato per l'accoppiamento non riuscito |
| `app/src/main/java/dev/lelonio/square/wear/install/WatchInstaller.kt` | `Reason.UNKNOWN` e `watchPairingFailure` |
| `app/src/main/java/dev/lelonio/square/ui/SquareApp.kt` | `SoloistSweepRoot` attorno alla radice (solo build con Soloist) e `SoloistReadyConfirmation` sopra l'host dei modali |
| `app/src/main/res/values{,-it,-de,-es,-fr,-hi,-pt,-tr}/salto_estetico.xml` (nuovi) | Le 12 frasi nuove, in 8 lingue |
| `app/src/test/…` | 6 file di prove nuovi e un adattamento, vedi «Prove» |

## Scelte fatte

- **I risultati restano nella pagina; dentro il vetro va il riepilogo.** `FluidExpandableSearch` apre un corpo di vetro sotto la barra. Metterci dentro le raccolte avrebbe mostrato ogni raccolta due volte, nel vetro e nella pagina, oppure avrebbe tolto alla pagina copertine, puntine, menu a pressione lunga, trascinamenti e download. Dentro il vetro va quindi la risposta della ricerca, cioè quanti risultati ci sono o nessuno, mentre i risultati stessi restano dove si usano. Le prove esistenti della ricerca (`I09CollectionSearchUiTest`, `PlaylistSearchUiTest`) passano senza modifiche.
- **Il verso dell'ordinamento è un interruttore a parte.** Un `FluidSelect` tiene una scelta sola. Il vecchio menu aveva due sezioni, il criterio e il verso, quindi ora ci sono due controlli affiancati.
- **`FluidSelectHost` attorno alla Libreria.** Senza host il selettore apre la tendina in una finestra pop-up separata, dove il vetro non può essere lo stesso del tasto. Con l'host la tendina cresce nella stessa finestra e nella stessa superficie.
- **Nelle schede l'icona prende il colore dalle schede.** `FluidGlassTabs` disegna ogni scheda più volte: a riposo, attraverso la lente e nell'accento. Un'icona col suo colore fisso sarebbe rimasta grigia nella lente mentre la parola cambiava colore. Il nome per TalkBack è la parola; l'icona non ne ha uno, così il nome non viene letto due volte.
- **Il gruppo di tasti è solo radio, coda e playlist.** Sono comandi sullo stesso brano. Il trasporto ha il tasto play volutamente più grande e staccato. I due tasti della barra in alto portano a posti diversi (l'app Spotify e i dispositivi).
- **Le gocce sono tasti di stato.** Durante il lavoro e dopo la spunta non accettano tocchi e TalkBack li dice disattivati: non sono tasti morti, perché dicono lo stato. Gli stati vengono dai fatti che la guida aveva già (`soloistDownloadAction`, `soloistPairAction`, funzioni pure).
- **La pillola solo dove ci sta tutta.** La pillola dell'engine ha due righe e poi i puntini. La regola è una lista dei messaggi provati (`PillSafeFieldErrors`), non una misura fatta dall'app al volo: misurare il testo come lo misura l'engine vorrebbe dire copiare i suoi stili e margini interni, che possono cambiare. La prova a 360 dp controlla ogni messaggio della lista in 8 lingue.
- **La conferma risponde a un tocco.** È mostrata solo se la configurazione si completa mentre la guida è aperta e dopo che hai premuto un suo tasto. Tornare dall'app di Spotify con la guida ancora aperta conta: è il caso normale del collegamento.
- **L'onda è solo nelle build con Soloist e senza inclinazione della pagina.** `FluidSweepHost` avvolge la radice dell'app, perché il foglio della guida viene disegnato dall'host dei modali alla radice: è il primo punto comune al tasto e alla pagina. A riposo costa un layer che non fa nulla. L'inclinazione (`enablePageLean`) è spenta perché scala tutta la pagina al 97,6%, e la pagina di Fluidify è fatta di vetro. La regola dell'engine dice di non scalare mai un nodo di vetro da un antenato (vedi la richiesta SE-1).
- **Orologio: errore dell'installazione sul campo giusto.** Il codice rifiutato e la porta di Debug wireless mai sentita riguardano un campo preciso, quindi vanno sotto quel campo. Gli altri errori riguardano tutto il tentativo e restano nella riga di stato.

## Scelte scartate

- **Barra di azioni del lettore su tablet (≥ 840 dp).** Lì Coda, Testo e Crediti sono interruttori che si possono spegnere tutti: nessun pannello aperto è uno stato valido. Le schede di vetro hanno sempre una scheda scelta e ignorano il tocco su quella già scelta, quindi avrebbero tolto la possibilità di chiudere il pannello dalla barra. Radio, Playlist e Video sono distribuiti lungo tutta la larghezza insieme agli altri: chiuderne due in una capsula avrebbe spezzato la barra. La barra resta com'era. Se Alessio vuole il gruppo anche lì, serve un disegno nuovo della barra; lo segno nei punti aperti.
- **Gruppo di vetro per i comandi di riproduzione.** Precedente, play e successivo hanno pesi diversi di proposito. Una capsula unica li avrebbe resi uguali.
- **Goccia anche per «Salva la chiave» e «Dimentica e ricollega».** Per sicurezza il campo della chiave si svuota appena premi «Salva»: un «Riprova» sul tasto non avrebbe nessuna chiave da riprovare, e bisogna incollarla di nuovo. L'esito lo dicono già il messaggio sotto il campo o la riga «chiave salvata». «Dimentica e ricollega» è un'azione diversa da un nuovo tentativo. I due tasti ora però sono origine dell'onda.
- **`FluidActionButton` con `droplet`.** Il preset di `FluidActionButton` porta parole generiche («Scarica», «Riprova»…), mentre qui servono le parole della guida per ogni stato. `FluidDropletActionButton` con le etichette esplicite fa la stessa goccia con le parole giuste.
- **Nascondere il conteggio della Libreria mentre si cerca.** Era l'altra strada proposta dalla revisione. Avrebbe fatto saltare la riga di selettore e interruttore al primo carattere scritto. Lo stesso numero tiene ferma la riga.
- **La pillola per le frasi lunghe con un testo più piccolo.** La misura del testo è dell'engine: l'app non la può cambiare senza aggirarlo.
- **Inclinazione della pagina durante l'onda.** Spenta, vedi sopra e SE-1.

## Prove aggiunte

| File | Cosa prova |
|---|---|
| `app/src/test/java/dev/lelonio/square/ui/library/SaltoLibrarySearchSortTest.kt` (6 test) | La ricerca si apre con il conteggio dentro il vetro, le raccolte restano nella pagina, «nessun risultato» c'è una volta sola ed è «polite», svuotando si richiude; anche in griglia; il selettore si chiama «Ordina», dice il criterio, salva la scelta e la ritrova; il verso è un interruttore salvato e ritrovato; mentre si cerca il numero sotto il titolo è quello del vetro; un account senza playlist lo dice una volta sola e la ricerca dice solo la sua risposta |
| `app/src/test/java/dev/lelonio/square/ui/player/SaltoPlayerControlsTest.kt` (5 test) | Schede «Copertina/Testo»: ruolo scheda, nome letto una volta, cambio, tocco sulla scheda già scelta senza effetto, crediti a parte, testo al 200%; gruppo: radio come comando, coda e playlist come interruttori che si aprono e chiudono, nomi giusti per cuore, spunta e più, radio assente |
| `app/src/test/java/dev/lelonio/square/ui/soloist/SoloistSaltoEsteticoTest.kt` (15 test) | Stati delle gocce dai fatti della guida; goccia di download e di collegamento: parola corta detta in ogni stato, tocco accettato solo a riposo e dopo l'errore; errore della chiave intero sotto il campo, sostituito e tolto; regola «una volta per configurazione» (anche fra processi, e di nuovo per una configurazione nuova); conferma: spunta, parole, annuncio unico, chiusura col tocco, chiusura da sola senza TalkBack, con TalkBack solo «Fatto» e lo strato senza tocco, «Rimuovi animazioni»; il tocco di un passo seguito dal completamento mostra la conferma; chiudere la guida dimentica il tocco; «Più tardi» seguito dal completamento non mostra nulla; l'host dell'onda c'è solo con Soloist |
| `app/src/test/java/dev/lelonio/square/ui/SaltoNarrowPhoneTest.kt` (3 test, nuova) | Telefono da 360 dp, testo al 200%, misura vera del testo (`GraphicsMode.NATIVE`), 8 lingue: i messaggi dei campi (pillola e riga rossa) sono interi; le gocce di download e collegamento, in ogni stato, restano più strette della guida; le parole delle schede del lettore sono intere |
| `app/src/test/java/dev/lelonio/square/ui/settings/WatchInstallFieldErrorsTest.kt` (6 test) | Quale errore va sotto quale campo e quando sparisce; l'accoppiamento non riuscito resta nella riga di stato; solo il messaggio corto del codice va in pillola |
| `app/src/test/java/dev/lelonio/square/wear/install/WatchPairingFailureTest.kt` (3 test, nuova) | Gli errori di libadb dopo la stretta di mano sono un codice sbagliato; rete e tempo restano tali; tutto il resto è `UNKNOWN` |

In tutto **38 test nuovi in 6 classi**, tutti in `:app`: 25 del primo giro e 13 della revisione. Girano uguali con e senza Soloist: la regola della conferma, i tasti a goccia e l'host dell'onda si provano da soli, senza il runtime.

**Prova esistente adattata:** `AdaptivePlayerScreenshots.openPanel` cercava «Testo» per descrizione del contenuto. Sotto gli 840 dp la scheda ora si chiama con la sua parola, cioè come testo con ruolo di scheda, e non più con una descrizione dell'icona. L'aiuto ora accetta l'una o l'altra. Le asserzioni del tablet (barra di azioni) non cambiano.

**Due cose imparate scrivendo le prove della revisione.**

- Per la scrittura devanagari Compose segnala «testo che esce» (`hasVisualOverflow`) anche quando la riga è intera e sta nel riquadro, perché impagina il paragrafo più largo del riquadro finale. La prova a 360 dp quindi controlla le cose che si vedono: puntini, righe oltre il limite, lettere mancanti, righe che escono dal riquadro.
- Su Robolectric, con il looper principale in pausa, `waitUntil` di Compose fa avanzare l'orologio ma non fa ricomporre. Le prove della conferma aspettano con un giro che lascia lavorare il looper.

## Esiti delle corse sulla VM

Tutte le corse passano da `gradle-slots`, con le stesse opzioni della R36: Java 21, `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`, `-Pkotlin.daemon.jvmargs=-Xmx4096m`, `--max-workers=2`, `--no-daemon --no-watch-fs --no-build-cache --continue`, e il wrapper LF (`sh gradlew.lf`). Prima di ogni corsa completa ho tolto gli XML e il rapporto D7 della corsa precedente, così i numeri vengono solo da quella corsa. Log, XML, rapporti D7 e APK sono archiviati sulla VM in `build/salto-verifica/` (primo giro) e `build/salto-rev-verifica/` (revisione), cartelle non tracciate.

Con Soloist la corsa è `:app:testDebugUnitTest :core:testDebugUnitTest :soloist:testDebugUnitTest :wear:testDebugUnitTest :wear-protocol:test :app:checkReleaseManifestComponents :app:assembleDebug :wear:assembleDebug -Pfluidify.soloist=true`. Senza Soloist è `:app:testDebugUnitTest :wear:testDebugUnitTest --rerun :app:checkReleaseManifestComponents`, come nella R36.

### Dopo la revisione (codice finale, engine R36.1)

| Corsa | Esito | Durata | Attesa in coda | Picco RAM | XML JUnit | Manifest D7 |
|---|---|---:|---:|---:|---|---|
| `fy-salto-rev-con-soloist` | FAIL: 1 test rosso in `:soloist`, vedi sotto | 12 min 17 s | 0 s | 7.803 MB | 438 classi, 3.229 test, 1 fallito | **PASS**, 89 voci, identico |
| `fy-salto-rev-senza-soloist` | **PASS** | **11 min 40 s** | 0 s | 8.734 MB | **390 classi, 2.882 test** | **PASS**, 85 voci, identico a `release.txt` |
| `fy-salto-rev-con-soloist-2` | **PASS** | **12 min 7 s** | 0 s | 9.057 MB | **438 classi, 3.229 test** | **PASS**, 89 voci, identico a `release-soloist.txt` |

| Modulo | Con Soloist, classi / test | Senza Soloist, classi / test | Base R36 (con / senza) |
|---|---:|---:|---:|
| `:app` | 350 / 2.679 | 350 / 2.679 | 344 / 2.641 |
| `:core` | 16 / 62 | — | 16 / 62 |
| `:soloist` | 17 / 188 | — | 17 / 188 |
| `:wear` | 40 / 203 | 40 / 203 | 40 / 203 |
| `:wear-protocol` | 15 / 97 | — | 15 / 97 |
| **Totale** | **438 / 3.229** | **390 / 2.882** | 432 / 3.191 · 384 / 2.844 |

La differenza con la base è esattamente quella delle prove nuove: 6 classi e 38 test in `:app`. Nessuna prova esistente è stata tolta o saltata.

**Il test rosso della prima corsa con Soloist** è `SoloistNetworkTest.rapidOfflineOnlineOfflineTogglesRespectCurrentPolicyBeforeScheduling`, nel modulo `:soloist` (si aspettava 0 rinnovi programmati e ne ha trovato 1, riga 168). Questo lavoro non tocca `:soloist`: `git diff 9f37a624..HEAD -- soloist/` è vuoto. La prova accende e spegne la rete con thread veri, latch e un `Thread.sleep(50)`, quindi dipende dai tempi. Era passata nelle quattro corse con Soloist precedenti (Salto e R36.1) ed è passata nella ripetizione. La segnalo nei punti aperti.

Nelle due corse verdi (`fy-salto-rev-senza-soloist` e `fy-salto-rev-con-soloist-2`) tutti gli XML riportano `failures=0`, `errors=0` e `skipped=0`. Gli APK debug compilati sulla VM non servono per il Tab S9: hanno il certificato della VM e, per il pacchettizzatore incrementale delle build debug, contengono spazio vuoto (vedi `engine/R36.1.md`). Vanno ricompilati sul PC locale.

### Primo giro, prima della revisione (engine R36)

| Corsa | Esito | Durata | Attesa in coda | XML JUnit | Manifest D7 |
|---|---|---:|---:|---|---|
| `fy-salto-con-soloist` | **PASS** | 18 min 17 s | 17 min 17 s | 436 classi, 3.216 test | **PASS**, 89 voci |
| `fy-salto-senza-soloist` | **PASS** | 18 min 3 s | 9 min 58 s | 388 classi, 2.869 test | **PASS**, 85 voci |

La prima corsa con Soloist aveva ricompilato anche il core Rust (`:core:cargoBuild`), perché questa cartella di lavoro non aveva ancora output di Cargo.

### Corse mirate

| Corsa | Esito | Cosa ho imparato e corretto |
|---|---|---|
| `fy-salto-compile-1` | FAIL subito (0 s) | Il runner lancia `./gradlew`, che ha fine riga CRLF. Da lì in poi tutte le corse usano `sh gradlew.lf`, come nella R36. |
| `fy-salto-mirati-1` | Interrotta (SIGTERM dopo 69 s) | Fermata dallo stop dell'account Claude secondario. Nessun processo Java è rimasto vivo. |
| `fy-salto-mirati-2` | FAIL in compilazione delle prove | Il codice dell'app compilava già. Un nome di prova conteneva «:», che la JVM non accetta: l'ho cambiato in «-». |
| `fy-salto-mirati-3` | 77 test, 3 rossi | Le tre prove sulla chiusura della conferma non trovavano il nodo dell'engine. Il tag di prova che avevo messo sulla conferma, sullo stesso nodo, copriva quello dell'engine (`fluid_confirmation_overlay`). Ho tolto il tag dell'app: la conferma non ne ha bisogno. |
| `fy-salto-rev-mirati-1…6` | Da 4 rossi a tutto verde | Un import mancante nella prova; per l'hindi il segnale «testo che esce» di Compose falso, sostituito da un controllo preciso; le copie delle parole nella lente delle schede, ritagliate apposta; `waitUntil` che su Robolectric non fa ricomporre; e il difetto vero dell'ordine delle letture della guida, corretto nell'app. L'ultima: 13 classi, tutte verdi. |


## Richieste per l'engine

Nessuna è bloccante: l'app funziona con la R36.1 così com'è. Sono proposte da girare all'engine.

| Sigla | Cosa | Perché | Priorità | Dove si vede |
|---|---|---|---|---|
| **SE-1** | `FluidSweepHost`: l'inclinazione della pagina (`enablePageLean`, accesa di serie) scala tutta la pagina fino al 97,6%. Serve un'inclinazione che non scali gli antenati del vetro, per esempio solo traslazione o crescita nella geometria, oppure un default spento quando sotto c'è vetro, scritto nella scheda. | Contraddice la regola dell'engine «mai scalare un nodo di vetro da un antenato» (`regole.md`): il vetro rifrange contenuto che non è più lì. Fluidify l'ha spenta (`SoloistSweepRoot`) e perde una parte della coreografia. | Media | Conferma «Soloist è pronto», build con Soloist |
| **SE-2** | `FluidDropletActionButton`: l'etichetta è su una riga sola (`maxLines = 1`, puntini), misurata senza limite e poi tagliata alla larghezza del genitore. Servono due righe oppure un rimpicciolimento automatico con il testo grande. | Fluidify ha aggirato il problema con parole corte in 8 lingue, provate al 200% su 360 dp. Ogni app che usa la goccia con frasi vere ha lo stesso rischio. | Media | Guida Soloist, passi 2 e 3 |
| **SE-3** | `FluidFullScreenConfirmation`: lo strato a tutto schermo è un `clickable` senza nome né `onClickLabel`. Serve un'etichetta di chiusura, per esempio «Chiudi», oppure togliere quel nodo dalla semantica quando c'è il tasto d'azione. | Con TalkBack l'esplorazione al tocco può fermarsi su un nodo cliccabile senza nome. Fluidify lo evita con `dismissOnTap = false` quando TalkBack è acceso. | Bassa | Conferma «Soloist è pronto» con TalkBack |
| **SE-4** | `FluidSelect`: dire nella scheda che senza `FluidSelectHost` la tendina va in una `Popup` separata e non condivide il vetro col tasto. | Senza host il selettore funziona, ma non è «tasto e tendina nella stessa superficie», che è il motivo per sceglierlo. Fluidify ha aggiunto l'host alla Libreria. | Bassa (documentazione) | Libreria, tendina dell'ordinamento |
| **SE-5** | `FluidInputErrorPill`: la pillola tiene due righe e poi taglia coi puntini (`maxLines = 2`). Serve una pillola che cresca col testo, oppure un numero di righe scelto da chi la usa. | Al 200% su un telefono quasi ogni messaggio vero supera due righe: le frasi della chiave di Soloist e «Orologio non trovato…» in Fluidify. La riga rossa che sostituisce andava a capo. Fluidify usa la pillola solo per un messaggio corto e tiene la riga rossa per gli altri. | Media | Guida Soloist (chiave), Orologio → Installa |

## Lista di controlli per il Tab S9

Build debug **con Soloist** compilata sul PC locale: il certificato della VM è diverso, vedi R36. Per ogni punto: tema chiaro e scuro (Impostazioni → Aspetto), e testo al 200% (Impostazioni Android → Display → Dimensione carattere al massimo).

**Larghezza telefono.** I punti segnati con **[telefono]** vanno fatti **a larghezza di telefono**, non sul tablet intero: Fluidify in schermo diviso a metà (o meno) sul Tab S9, oppure su un telefono. Sul tablet intero c'è troppo spazio perché si veda un taglio.

**Libreria** (tablet in orizzontale, poi in verticale)

1. Sotto il titolo c'è la riga con il conteggio, il selettore «Ordina» e l'interruttore del verso. Al 200% niente di sovrapposto, e il criterio si legge o al massimo finisce coi puntini dentro il selettore.
2. Tocca il selettore: la tendina cresce dal tasto nello stesso vetro, senza un rettangolo separato o uno sfarfallio. Scegli «Ordine di Spotify»: l'ordine cambia e il tasto mostra il nuovo criterio. Chiudi e riapri l'app: il criterio è rimasto.
3. Tocca l'interruttore del verso: si accende e l'ordine si capovolge. Riaprendo l'app resta acceso.
4. Con «Tutti», scrivi il nome di un artista che segui e di una playlist: il numero sotto il titolo e quello nel vetro della ricerca sono **uguali**. Le copertine restano sotto, si aprono e la pressione lunga mostra il menu. Scrivi una parola senza risultati: «Nessuna raccolta trovata» compare una volta sola, dentro il vetro. Tocca la goccia ×: il vetro si richiude, tornano tutte le raccolte e il numero sotto il titolo torna quello di prima.
5. I filtri: la riga scorre di lato e «Scaricati» si raggiunge.

**Playlist o album lungo**

6. Tocca la lente «Cerca fra i brani»: il campo prende il fuoco. Scrivi qualcosa: dentro il vetro «N di M brani caricati», e i brani sotto si suonano e si trascinano come prima. Su una playlist che sta ancora caricando compare anche «cerco solo fra quelli già caricati».

**Aggiungi a playlist** (dal lettore)

7. Cerca una playlist: il conteggio sta dentro il vetro e il tocco sulla riga aggiunge il brano come prima.

**Lettore**

8. **Tablet in orizzontale:** la barra di azioni (Coda, Testo, Crediti, Radio, Playlist) è **uguale a prima**. Va controllato che non sia cambiato nulla.
9. **Tablet in verticale** (o telefono): sotto il titolo c'è una sola capsula di vetro con Radio, Coda e Playlist. Tocca Coda: si accende e si apre la coda; un secondo tocco la chiude. Lo stesso per Playlist.
10. Sotto la barra di avanzamento ci sono le schede «Copertina / Testo» con icona e parola, alte quanto il tasto tondo «Crediti» accanto. **[telefono]** Al 100% stanno nella riga senza scorrere. Tocca «Testo»: la pillola scivola come una lente e si apre il testo. Con il karaoke attivo l'icona di «Testo» ha l'alone. **[telefono]** Al 200% le parole delle schede sono intere: se non c'è spazio, la fila scorre di lato.

**Guida Soloist** (Impostazioni → Laboratorio → Soloist, oppure «Continua la configurazione» nella pagina Soloist)

11. Passo 1: incolla una chiave sbagliata e salva. Sotto il campo compare la **riga rossa** con il motivo, intera. **[telefono]** Al 200% va a capo senza puntini.
12. Passo 2: tocca «Scarica». La goccia si fonde nel tasto con l'anello e dice «Scaricamento», poi compare la spunta «Scaricato», con **una sola vibrazione**. **[telefono]** Al 200% la goccia sta dentro il foglio e le parole sono intere in tutti gli stati. Se puoi, prova anche con la lingua del telefono in tedesco o in hindi.
13. Passo 3: tocca «Collega». Il tasto dice «Collegamento»; sotto c'è la frase d'attesa con «Smetti di aspettare». Scegli il dispositivo nell'app di Spotify e torna: spunta «Collegato». **[telefono]** Al 200% come al punto 12.
14. Subito dopo compare a tutto schermo **«Soloist è pronto»**. L'onda parte dal tasto del passo 3, il vetro della medaglia disegna la spunta e poi arrivano le parole. Il telefono **non vibra di nuovo**. Si chiude da sola dopo circa 2 secondi, oppure con un tocco o con Indietro.
15. Riapri la guida, oppure aspetta qualche secondo con la guida aperta: la conferma **non** ricompare.
16. «Più tardi» al passo 3, poi collega dall'app di Spotify con la guida chiusa: riaprendo la guida, la conferma **non** compare.
17. Con **Rimuovi animazioni** (Impostazioni Android → Accessibilità) rifai dal punto 13 dopo «Dimentica il collegamento» nella pagina Soloist: niente onda, solo una dissolvenza breve.
18. Con **TalkBack**: la conferma legge titolo e frase una volta e non sparisce da sola. Esplorando col dito, lo schermo non annuncia un tasto senza nome; «Fatto» la chiude.

**Orologio** (solo build debug: Impostazioni → Orologio → «Installa sull'orologio»)

19. Premi «Associa e installa» con i campi vuoti: sotto l'indirizzo la riga rossa «Orologio non trovato…», intera; sotto il codice la **pillola** «Codice non valido: ricontrollalo». **[telefono]** Al 200% la pillola sta in due righe senza puntini, e la riga rossa va a capo. Scrivendo nel campo, il suo errore sparisce.
20. Se hai un orologio: scrivi un codice sbagliato e premi «Associa e installa». Sotto il codice compare la pillola, e la riga di stato dice «Codice non accettato…». Se invece l'accoppiamento non riesce per un altro motivo (per esempio la porta sbagliata), nessun campo diventa rosso e la riga di stato dice «Associazione non riuscita…».

## Punti aperti

- **Barra di azioni del lettore su tablet in orizzontale.** È rimasta com'era (vedi «Scelte scartate»). Se Alessio vuole il gruppo di vetro anche lì, serve un disegno nuovo della barra.
- **Pillola per i messaggi lunghi** (SE-5): finché l'engine non la fa crescere col testo, la chiave di Soloist e gli indirizzi dell'orologio usano la riga rossa.
- **Onda senza inclinazione della pagina** (SE-1): resta così finché l'engine non dà un'inclinazione sicura per il vetro.
- **Due prove instabili, non legate al Salto:** `AirPodsHostProtocolUiTest.realWriteFailureWithdrawsIntentAndClosesControlsWithoutEcho` (vista nella R36.1, vedi `engine/R36.1.md`) e `SoloistNetworkTest.rapidOfflineOnlineOfflineTogglesRespectCurrentPolicyBeforeScheduling` (vista qui, sopra). Dipendono dai tempi dei thread; vanno sistemate in un passo a parte.
