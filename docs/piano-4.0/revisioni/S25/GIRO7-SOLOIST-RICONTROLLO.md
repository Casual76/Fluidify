# Ricontrollo Opus 5.5 (high, VM) · Soloist giro 7 dopo i ritocchi (17/12, 03:18)

Stesso revisore del giro 7, solo la differenza `f6e2d792...1c451a3c`. Testo riportato dall'orchestratore.

- **Prova di stasera: pronta.** Niente la rovina, se la coda di Soloist è vuota. Una lettura del registro può però ingannare.
- **Unione: da unire dopo i ritocchi.** Servono le correzioni A e B; la C conviene farla insieme. Il rilievo 3 aspetta la risposta vera.

## Da sapere prima della prova di stasera

**`queue confirmed … by=websocket` vale come «accetta» solo con `manual=0`.** Con 10 o più canzoni a mano in coda, l'app scrive «confirmed» anche se Soloist ha ignorato il comando (rilievo A). Due effetti collaterali da riconoscere:
- **Connect in ritardo:** dopo `by=websocket` possono comparire altri `set_queue sending`, uno ogni 5 s circa. Non sono un errore di Soloist.
- **Dopo un «ignored»:** non mettere a mano le stesse canzoni della ricerca, o può uscire un falso `applied late` (rilievo C).

## Esito dei miei rilievi

| Rilievo | Esito | Nota |
|---|---|---|
| 1 · stop nei primi secondi | **Chiuso** | Dopo 1,5 s di suono il tasto torna su Play; con 0,5 s si passa a librespot dopo 30 s |
| 2 · pausa dal PC | **Chiuso** | Regge anche se la pausa è un eco di Soloist: se poi riparte, riparte anche la scadenza |
| 4 · canzone a mano che torna | **Chiuso** | Provato con Mix e ricerca |
| 5 · scadenza di Avanti persa | **Chiuso** | Ma la correzione ha introdotto il rilievo B |
| 6 · Connect in ritardo | **A metà** | Il caso originale è risolto; il confronto è troppo largo (A e C) |
| 7 · causa della fotografia scartata | **Chiuso** | Cause distinte, una riga per causa |

Chiusi anche 401 e 409, gli URI nei registri nativi e Avanti subito dopo una ricerca.

**Scelta diversa dalla mia:** con uno stop vero dopo 1,5 s l'autore mostra Play, invece di passare a librespot. Rispetta la regola 1: il brano si è sentito e il tasto dice la verità.

Delle mie prove di prima cadono ancora solo quelle su punti rimandati: rilievo 3, dubbi 8 e 9, e i ritocchi su barra, brano 1 che finisce presto e scelta dal PC. La prova sui due Avanti rapidi passa con «accetta» e «rifiuta», e cade con «ignora» (rilievo E).

## Rilievi nuovi

**A. La conferma dal WebSocket può confermare una coda sbagliata.** `SoloistQueuePlan.kt:89-95` e `:315`
- **Causa:** guarda solo le prime righe, si accontenta di 10 e non controlla cosa c'è dopo.
- **Scenario 1:** 12 canzoni a mano, ricerca di 3 brani, Soloist ignora. Il registro dice `confirmed ours=2 manual=12 by=websocket`, le nostre canzoni non ci sono e il processo risulta «provato». Con 2 o 9 canzoni a mano non succede.
- **Scenario 2:** ricerca, una canzone a mano, poi un Mix, con le scritture che si perdono. La coda è data per pulita, ma i brani della ricerca restano nel Mix. Viola la regola 3. Se si perde una sola scrittura, il controllo dopo rimedia.
- **Prova:** entrambi riprodotti.
- **Probabilità:** bassa con la coda pulita. Alta se restano i residui del giro 4 e Soloist ignora.
- **Correzione:** le righe `queue` in testa alla finestra devono essere **esattamente** quelle inviate, né meno né di più.

**B. Avanti può tornare a librespot sul brano vecchio.** `SoloistPlayer.kt:814-816`
- **Scenario:** Avanti sul brano 2. Soloist dice `idle` o `paused`, poi `playing`, senza cambiare brano e senza suono. Dopo 30 s librespot riparte dal **brano 1**.
- **Causa:** la nuova sorveglianza sostituisce quella di Avanti e dimentica il brano chiesto. Viola la regola 1.
- **Prova:** riprodotto con `idle` e `paused`. Togliendo la riga nuova il caso sparisce, quindi è una regressione di questa correzione.
- **Probabilità:** bassa; la sequenza non è mai stata vista sul telefono.
- **Correzione:** non riarmare se c'è già una sorveglianza attiva della stessa generazione.

**C. `applied late` può riaccendere le liste per errore.** `SoloistEngine.kt:1329`
- **Scenario:** ricerca di 2 brani ignorata, poi l'utente mette a mano proprio il secondo brano. L'app crede che Soloist abbia applicato il comando in ritardo.
- **Effetto:** il processo resta «provato» per sempre. Ogni ricerca dopo prova Soloist per qualche secondo e poi torna a librespot.
- **Prova:** riprodotto con 2 brani; con 3 non succede.
- **Probabilità:** bassa, e solo se Soloist ignora.
- **Correzione:** dimenticare le righe attese alla scelta successiva o alla prima aggiunta a mano.

**D. Con Connect fermo a lungo, l'app riscrive la coda di continuo.** `SoloistPlayer.kt:719` e `:401`
- **Scenario:** dopo la conferma dal WebSocket, ogni `queue_changed` fa ripartire il controllo sulla fotografia vecchia. Ho contato 9 scritture in 40 s.
- **Conseguenze riprodotte:**
  - una canzone aggiunta dal PC può sparire, se il dispositivo non controlla la revisione;
  - un Mix scelto subito dopo può suonare un brano della ricerca.
- **Probabilità:** molto bassa, serve Connect fermo ben oltre i 5 s.
- **Correzione:** non riscrivere finché la fotografia non è cambiata rispetto a quella dell'ultimo invio. Alla riga 401, considerare in sospeso anche `book.mayHold()`.

**E. C'era già, solo con «ignora»:** toccando direttamente una canzone a mano più avanti in coda, il ritorno a librespot la mette due volte. Va con il rilievo 3. È nel codice che questa differenza non tocca; non l'ho rieseguito su `f6e2d792`.

> Ho provato una correzione per A e B, più la riga 401 di D. Restano verdi tutte le prove dell'autore in `SoloistLostListPlayerTest`, `PlaybackServiceReviewTest` e `MediaBrowseAccountBoundaryTest`. Spariscono A, B e le due conseguenze di D. Restano C e le riscritture ripetute.

## Cosa ho provato a rompere e ha retto

- **Stop in sospeso, con 0,5, 1, 1,5 e 2,5 s di suono:** Avanti, altra scelta, pausa, pausa e Play, chiamata, processo chiuso, nuovo `playing`, brano successivo, riconnessione, due stop di fila. Nessun silenzio col tasto sbagliato.
- **Stop falso e buco di rete insieme:** la musica si interrompe un momento, poi riparte da sola al primo `playing`.
- **Attesa per Avanti:** due Avanti, Avanti e Indietro, Avanti e Mix, pausa, pausa e Play, chiamata, riconnessione, spostamento della barra, stop. Vince sempre l'ultimo comando e niente resta bloccato.
- **Canzone aggiunta dal PC durante l'attesa:** resta, una volta sola e al posto giusto.
- **Fotografia in ritardo con canzoni del PC:** nessuna persa.
- **Serata intera con le quattro risposte:** nessun brano sbagliato.
- **Rust e contratti statici:** 76 su 76 e 5 su 5.

## Il registro

Con la coda pulita e il protocollo previsto, le quattro risposte si distinguono. Restano tre letture sbagliate possibili:
- **«Ignora» letto come «accetta»:** rilievi A e C.
- **«Riscrive» letto come «accetta»:** con `by=websocket` gli UID non si vedono. Il rapporto lo dice.
- **`applied late` non è una prova assoluta.** Il rapporto dice che esce solo con le nostre canzoni, ma bastano canzoni a mano uguali.

Il rapporto non cita le scritture ripetute del rilievo D. Per il resto corrisponde al codice. Non ho ripetuto le corse complete.

## Protezioni tolte (23)

**Viste dalle prove (19)**
- **Stop e pausa:** stop riapplicato, attesa che il suono si fermi, stop annullato da un brano, richiesta di stato, pausa dal PC.
- **Scelta e Avanti:** righe già suonate, attesa di 2 s, scadenza alla ripresa.
- **WebSocket:** confronto delle righe, minimo di righe, richiesta della finestra.
- **Liste interne:** riaccensione tardiva, righe richieste per riaccendere, precedenza del processo provato, 401 e 409.
- **Registro:** causa della fotografia scartata.
- **Le tre che avevo chiesto:** rilettura prima di scrivere, `start.replaced`, `audibleSince` (tolta in due modi, viste entrambe).

**Non viste (4)**
- Finestra arrivata prima dell'invio.
- Tipo `queue` delle righe nella finestra.
- Processo segnato come «provato» durante l'attesa di Avanti.
- Interruzione dell'attesa a ogni giro: quasi ridondante, c'è un secondo controllo prima dell'invio.

Le prime due riguardano proprio la conferma del rilievo A: conviene coprirle insieme alla correzione.

## Verdetti

**Pronto per la prova di stasera? Sì.** Coda di Soloist vuota, e `by=websocket` creduto solo con `manual=0`. Se l'autore può ricompilare prima, la correzione A è di poche righe e toglie il dubbio.

**Pronto da unire? Da unire dopo i ritocchi.**
- **Prima dell'unione:** A e B, con le loro prove. B è una regressione di queste correzioni.
- **Insieme, se possibile:** C e la riga 401 di D.
- **Se stasera esce «ignora»:** diventano obbligatori il rilievo 3, C ed E.

La cartella è pulita, sul ramo di partenza a `f6e2d792`. Nessun commit, nessun push, binario di Soloist mai eseguito. Le mie prove e le correzioni di prova sono in [rev-prove-2.patch](/tmp/claude-1001/-home-builder--t3-worktrees-Fluidify-t3-fluidify-rev-soloist-7f6d2e642d5a7905/2ae20c8d-6179-4746-8de4-7bab980b12ea/scratchpad/rev-prove-2.patch), in una cartella temporanea. Il file contiene anche gli interruttori delle protezioni tolte: serve per leggerlo, non va applicato.
