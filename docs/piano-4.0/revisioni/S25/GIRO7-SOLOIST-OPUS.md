# Revisione critica Opus 5.5 (high, VM) · Soloist giro 7, prima parte (17/12, 01:42)

Revisore nuovo, col mandato di rompere il codice e una cartella sua. Commit `f6e2d792`. Testo riportato dall'orchestratore.

- **Prova di stasera: pronta.** Servono la coda di Soloist pulita e l'attenzione a come si legge il registro.
- **Unione: da unire dopo i ritocchi.** I rilievi 1 e 2 vanno chiusi prima. Ho provato una correzione per entrambi e passa tutte le prove dell'autore.

Ho fissato i rilievi prima di aprire il rapporto dell'autore. Percorsi abbreviati: `SoloistPlayer.kt`, `SoloistQueuePlan.kt` e `SoloistEngine.kt` stanno in `soloist/…/playback/soloist/`. Il Soloist vero non l'ho mai eseguito: tutto viene dal simulatore o dalla lettura del codice.

## 1. Rilievi

### Problemi veri

**1. Soloist si ferma nei primi due secondi di suono: silenzio col tasto su Pausa, per sempre.** Viola la regola 1 ed è nuovo del giro 7.
- **Dove:** `SoloistPlayer.kt:607-611`, insieme a `:435`.
- **Scenario:** il brano suona 1,5 s, poi Soloist dice `idle`. Il messaggio viene buttato via perché la scelta non è ancora «sentita». Al secondo 2 `heard()` la dà per buona, spegne la scadenza e nessuno richiede più lo stato.
- **Prova:** due minuti di silenzio simulato con 0 ritorni a librespot. Succede con una ricerca, con una playlist e con `playback_changed idle`.
- **Perché è nuovo:** in `86fc48af` l'`idle` era ignorato solo finché non era uscito nessun campione. Questo l'ho letto nel codice, non l'ho eseguito.
- **Probabilità:** bassa. Serve uno stop in una finestra di 1-2 s: un brano ripreso quasi alla fine, o Soloist che parte e cede subito.
- **Dipende dal simulatore?** No. Serve solo un `idle` di Soloist in quel momento.
- **Correzione:** ricordare l'evento scartato e riapplicarlo quando `heard()` chiude la scelta. Dimenticarlo se arriva un nuovo stato con un brano.

**2. Pausa dal PC appena partito il brano: dopo 30 s la musica riparte da sola su librespot.** Viola la regola 5.
- **Dove:** `watchStart`, `SoloistPlayer.kt:428-446`. A differenza di `watchAudio`, non guarda la pausa.
- **Prova:** pausa prima del suono, oppure dopo 1 s di suono. In entrambi i casi arriva «no audio in 30 s» e la musica riparte da 0:00.
- **Novità:** il primo caso c'era già. Il secondo è nuovo, perché prima bastava un campione.
- **Probabilità:** bassa.
- **Correzione:** in `watchStart`, se la scelta è confermata e Soloist è in `paused`, chiudere senza tornare a librespot.

> Ho provato insieme le correzioni 1 e 2. Le mie prove su questi casi diventano verdi. Restano verdi anche tutte le prove dell'autore nelle tre classi `SoloistLostListPlayerTest`, `PlaybackServiceReviewTest` e `MediaBrowseAccountBoundaryTest`. Sono circa dieci righe.

**3. Se Soloist ignora `set_queue`, le modifiche a una playlist si vedono ma non esistono.**
- **Dove:** `SoloistPlayer.kt:594-599` e `1241-1277`. La lista torna com'era solo se l'invio fallisce.
- **Scenario:** tolgo il brano 2. Lo schermo mostra 1, 3, 4; Soloist suonerà 1, 2, 3. Succede anche quando l'app sa già che quel processo ignora il comando.
- **Prova:** riprodotto sia togliendo sia spostando una riga. Le prove dell'autore non lo vedono, perché nel simulatore la modifica riesce sempre anche in modalità «ignora».
- **Probabilità:** certa a ogni modifica, se la risposta è «ignora»; altrimenti nulla. C'era già.
- **Correzione:** non offrire la modifica se `supportsInternalLists` è falso. Negli altri casi rileggere dopo l'invio e annullare se non è cambiato niente.

**4. Una canzone messa a mano e già partita può tornare nella scelta successiva.** Viola la regola 2.
- **Dove:** `SoloistPlayer.kt:368-377`. Prende le righe a mano dalla fotografia di Connect senza controllare che mostri il brano in corso.
- **Scenario:** parte la canzone a mano 101 e, prima che Connect si aggiorni, scelgo un Daily Mix. La lista diventa 11, **101**, 12, 13.
- **Prova:** riprodotto con un Mix e con una ricerca.
- **Probabilità:** bassa o media, dipende dal ritardo di Connect. C'era già. Confina con i «gesti rapidi» rimandati, ma qui basta una scelta normale.
- **Correzione:** se `before.currentUri` non è il brano in corso, usare le righe a mano locali oppure togliere il brano corrente da quelle lette.

**5. Avanti con un `idle` passeggero in mezzo: la scadenza di 30 s si perde.**
- **Dove:** `SoloistPlayer.kt:681`.
- **Scenario:** Avanti, `track_changed` vuoto, poi il brano 2 «playing» ma muto. Risultato: silenzio col tasto su Pausa.
- **Prova:** riprodotto, ma la sequenza dopo un Avanti è una mia ipotesi: finora è documentata solo dopo un Play.
- **Probabilità:** bassa. Prima del giro 7 questa scadenza non c'era.
- **Correzione:** riarmare la scadenza anche quando si torna a suonare dopo una perdita. Togliere solo `before != null` non basta: l'ho provato.

### Dubbi da provare sul telefono

| # | Dubbio | Dove | Probabilità |
|---|---|---|---|
| 6 | Connect mostra la modifica dopo più di 5 s. L'app scrive «ignored» e spegne le liste interne, ma Soloist aveva accettato. Riprodotto. | `SoloistQueuePlan.kt:13, 255` | Ignota |
| 7 | `no picture from Connect` copre cause diverse: fotografia assente, brano diverso, dispositivo attivo diverso. Le letture scartate non lasciano traccia. | `SoloistQueuePlan.kt:216-226` | Media, pesa sulla diagnosi |
| 8 | Soloist rinumera le nostre righe (per esempio dopo un giro sul PC). Diventano «a mano» e suonano nel Mix. Nel registro `owned=` scende a 0. | `SoloistQueueBook` | Ignota |
| 9 | Dalla playlist cerco lo stesso brano già in corso. Lo stato vecchio conferma la scelta e la coda può finire nel contesto vecchio: 1, 11, 12, poi 2, 3, 4. | `confirmStart:485` | Bassa |
| 10 | A schermo spento e senza audio il telefono può dormire, e le scadenze slittano. Non si prova sulla VM. | scadenze con `delay` | Ignota |
| 11 | Dopo una sostituzione di 80 righe in una playlist lunga, il seguito del contesto è un'ipotesi del simulatore. | — | Da vedere |

Correzioni proposte: per il 6, confrontare anche la finestra WebSocket prima di dire «ignored»; per il 7, una riga di registro con la causa. Entrambe sono di poche righe e utili anche stasera.

### Ritocchi

- **Avanti subito dopo una scelta di ricerca** riporta a librespot, con `a set_queue still unanswered` (`:369-371`). L'attesa massima è 5 s. Meglio aspettare 1-2 s. C'era già ed è probabile per chi salta in fretta.
- **401 e 409** spengono le liste per tutto il processo (`SoloistQueuePlan.kt:269`). Un token scaduto non dice nulla sul comando.
- **Seek mentre si aspetta il suono:** se poi si torna a librespot, riparte da 0:00 e non dal punto chiesto. Raro.
- **Brano 1 finito prima che la coda sia confermata:** la lista si ferma in pausa. Raro.
- **Altro brano scelto dal PC con la coda ancora da sistemare:** viene preso per un residuo. Finestra breve.
- **Registri nativi della build di prova:** `engine.rs:3233` può scrivere nel logcat l'URI del brano, che viene dall'errore a riga 2924.

## 2. Cosa ho provato a rompere e ha retto

- **Aggiunta a mano** mentre un'altra canzone a mano viene consumata: nessun doppione.
- **«Togli» e subito Avanti**, e pausa locale durante la conferma.
- **Avanti senza alcuna risposta:** dopo 30 s librespot riparte dal brano 2.
- **Pausa dal PC** dopo che il brano è stato sentito: resta in pausa.
- **Le quattro risposte in una serata intera:** ricerca, Avanti, altro brano, Mix da 120, Avanti, canzone a mano, pausa di 40 s e ripresa. Nessun brano sbagliato e nessun ritorno inatteso. Le righe di ricerca non compaiono nel Mix.
- **Campioni del brano vecchio, stato di librespot ripetuto e residui:** ogni protezione relativa, tolta, fa cadere delle prove.
- **Chi non usa Soloist, orologio, registro della release:** letti, nessun danno trovato.
- **Altre corse:** Rust 75 su 75, contratti statici 5 su 5, le 100 prove dell'autore in `SoloistLostListPlayerTest` tutte verdi.

**Cosa sentirebbe Alessio con una ricerca:**

| Risposta | Effetto |
|---|---|
| Accetta | Tutto su Soloist, senza interruzioni |
| Accetta e riscrive gli UID | Identico; cambia solo il registro |
| Ignora | Circa 6 s su Soloist, poi librespot dallo stesso punto. Le ricerche dopo vanno su librespot, le playlist restano su Soloist con il rilievo 3 |
| Rifiuta | Librespot circa 1 s dopo l'avvio, poi come «ignora» |

## 3. Protezioni tolte

Ne ho tolte 30: 24 in Kotlin e 6 in Rust. Le Kotlin le ho misurate sulle tre classi citate sopra, non sulla suite completa.

**Viste dalle prove (18)**

| Protezione tolta | Prova che se ne accorge |
|---|---|
| Finestra di 80 tagliata solo se l'ultima riga è in coda | `anAdditionToALongOrRepeatingPlaylist…` |
| Processo già provato non si spegne | `aWriteLostToAPcEdit…` |
| Filtro degli errori 4xx | `onlyARefusalOfTheCommandItself…` |
| Doppio controllo dell'audio | `nextAndANaturalAdvance…` |
| Scadenza sull'avanzamento | `nextAndANaturalAdvance…` |
| Altro brano vale solo se Soloist è attivo o ha suonato | `seededLongListsAndFalseStarts` |
| Annullo della modifica non inviata | `anEditThatCannotBeSent…` |
| `mayHold` | `aResidueIsRefusedBeforeTheFirstRead…` |
| Attesa di 5 s | `aPlaylistNeverAdoptsAResidual…` |
| Residuo diverso dal prossimo brano | `aPlaylistNeverAdoptsAResidual…` |
| Esito «ignored» | `aWriteLostToAPcEdit…` |
| Avanti con la coda in sospeso | `idleAndImmediateNext…` |
| Ultimo comando valido nel trasferimento | `aNewCommandStopsTheTransfer…` |
| Marchio a mano nella ripresa | `resumptionKeepsTheManualMark…` |
| Marchio a mano nel salvataggio | `theManualMarkSurvives…` |
| Tre protezioni Rust sulle copie ripetute | prove A-A-B |

**Non viste (12)**
- Brano precedente escluso dalla conferma (`start.replaced`).
- Scadenza su Avanti: la copre solo quella sull'avanzamento.
- `audibleSince` legato alla conferma, nel player.
- `audibleSince` nella prova di 8 s del servizio.
- Uscita con `set_queue` senza risposta.
- Rilettura prima di scrivere.
- `keepsManualQueue` alla ripresa di Media3.
- Distinzione `heard` nel residuo: quasi ridondante.
- `musicElsewhere` in `poll`: ridondante col controllo del dispositivo.
- In Rust: ripetizione in `handle_adopt`, riga di coda usata come indice, `QUEUE_AT` nell'ordine della coda.

Le più utili da coprire sono la rilettura prima di scrivere, `start.replaced` e `audibleSince`.

## 4. Cosa non torna col rapporto

- **«Le cinque regole restano valide»:** la 1 cade con il rilievo 1, la 2 con il 4, la 5 con il 2.
- **«La pausa la ferma»:** vale per Avanti, per il passaggio naturale e per la ripresa, non per il primo Play (rilievo 2).
- **Opus 2 «chiuso»:** è chiuso solo se l'invio fallisce. Se il comando è accettato e ignorato resta aperto (rilievo 3), e il rapporto non lo dice.
- **Astra 1:** la correzione è giusta, ma ha allargato il filtro sugli `idle`. Il rapporto non segnala l'effetto.
- **`theSongPlayingBefore…`** è indicata come prova dell'esclusione del brano precedente, ma passa anche senza quella riga.
- **`no picture from Connect`:** per il rapporto significa che Soloist non è il dispositivo attivo. È una delle cause, non l'unica (dubbio 7).
- **«Conflitto» ferma solo la selezione:** vero per quello letto nella coda, non per un HTTP 409.
- **Tornano col codice:** l'esito tardivo oltre i 5 s, il limite di Opus 7, la coda da svuotare prima, i conteggi Rust. Non ho ripetuto le corse complete.

## 5. Verdetti

**Pronto per la prova di stasera sul telefono? Sì.** I difetti 1, 2, 4 e 5 chiedono tempi o gesti che la prova prevista non contiene. Il registro distingue le quattro risposte, con queste cautele:
1. Svuotare prima la coda di Soloist dal PC.
2. Scegliere una ricerca partendo da un brano diverso, e non toccare nulla per almeno 10 s, PC compreso.
3. Se esce `set_queue ignored`, guardare `ws=` e gli eventuali `queue_changed` nei 10-15 s dopo: potrebbe essere un «accetta» arrivato tardi.
4. Se esce `no picture from Connect`, la prova non dice nulla su `set_queue` e va ripetuta.
5. Non giudicare «togli» e «sposta» dallo schermo, ma da ciò che suona.

Se c'è tempo per una modifica prima di compilare, metterei la correzione 1 e 2 e la riga di registro del dubbio 7.

**Pronto da unire? Da unire dopo i ritocchi.**
- **Prima dell'unione:** rilievi 1 e 2, con le loro prove. Il primo è una regressione di questo giro sulla regola più importante.
- **Se stasera la risposta è «ignora»:** diventa obbligatorio anche il 3.
- **Nella seconda parte:** 4 e 5, se i tempi visti sul telefono non li rendono più probabili.

La struttura regge. Il segno unico `unsettled` e le scadenze hanno retto quasi tutto ciò che ho provato.

**Ripristino.** La cartella è pulita su `f6e2d792` e sul ramo di partenza: prove, interruttori, ramo locale e cartelle di compilazione sono stati tolti. Nessun commit, nessun push. Una copia delle mie prove, con le correzioni 1 e 2, è fuori dal progetto in una cartella temporanea: [rev-prove.patch](/tmp/claude-1001/-home-builder--t3-worktrees-Fluidify-t3-fluidify-rev-soloist-7f6d2e642d5a7905/2ae20c8d-6179-4746-8de4-7bab980b12ea/scratchpad/rev-prove.patch). Serve per leggerle: contiene anche gli interruttori delle protezioni tolte, quindi non va applicata così com'è.
