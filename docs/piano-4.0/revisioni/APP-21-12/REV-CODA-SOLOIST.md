# REV-CODA-SOLOIST · `077d089e` → `1a5dfae7`

## Giudizio: da correggere, ma niente di grave

**C-1 è chiuso.** Un brano aggiunto si sente una volta, al suo posto, e poi la lista va avanti: 2.000 sequenze con semi miei sul banco dell'autore, 0 cadute. C'è un difetto nuovo e piccolo, D-1; quasi tutti gli altri c'erano già (ho provato gli stessi casi su `077d089e`).

Ho lavorato in una mia cartella, con lettore e motore veri e un Soloist finto, senza telefono. Restano fuori le parole vere di Soloist, le prove del servizio e di `:soloist`, e Smart Shuffle (solo letto).

`P` = `SoloistPlayer.kt`, `Q` = `SoloistQueuePlan.kt`, `L` = `LibrespotPlayer.kt`.

## Da correggere adesso

**D-1 · media · nuovo · Musica passata dal PC in pausa ferma l'app che suona** (`L:2752`)
- **Passi:** hai già suonato con l'integrato e ora un'altra app manda un podcast. Dal PC passi al telefono musica in pausa, e la lista arriva prima che il brano sia caricato.
- **Che cosa si sente:** il podcast si ferma e Fluidify non suona. Succede anche se il motore rinuncia al brano prima della lista: il tasto dice Play, ma l'audio resta preso.
- **Rimedio provato:** chiedere l'audio alla fine di `adopt`, solo se il tasto dice Pausa e nessun'altra app suona.
- **Certezza:** certa nel lettore. La frequenza dipende da chi arriva prima, lista o brano.

## Può aspettare, in ordine

**D-2 · media · c'era già · Oltre la decima riga lo spostamento torna indietro** (`P:1404`, `P:2714`)
- **Passi:** playlist con Soloist, album di 14 brani in coda, trascina il dodicesimo al secondo posto. La riga torna dov'era, senza avviso.
- **Perché il banco dell'autore non lo vede:** prende per giusto l'ordine che trova sullo schermo dopo lo spostamento.
- **Rimedio provato, una riga:** chiedere la coda intera anche per le liste dell'app.
- **Certezza:** certa nel banco.

**D-3 · media · c'era già · In una playlist il brano aggiunto sparisce dallo schermo, ma si sente** (`Q:298`)
- **Quando:**
  - lo aggiungi senza rete, e al ritorno Spotify mostra la coda vecchia per 3 secondi o più;
  - Spotify è in ritardo di oltre 5 secondi (sull'S25 ne sono stati misurati 0,9);
  - metti in coda più di 80 brani.
- **Effetto:** chi non lo vede lo aggiunge di nuovo.
- **Rimedio provato:** tenerlo finché Spotify mostra la stessa fotografia di prima. I tre casi passano; con Spotify molto lento le cadute scendono da 65 a 30 su 400.
- **Certezza:** certa nel banco.

**D-4 · media · c'era già · Soloist riparte sotto la lista di un PC** (`P:508`)
- **Il limite dei 30 secondi è vero, ma incompleto.** Se prima avevi scelto una lista sul telefono, Play fa partire quella vecchia, non quella del PC.
- **Rimedio provato:** tenere le righe che Soloist aveva raccontato e ripartire da lì.
- **Certezza:** certa nel banco. Rara.

**D-5 · bassa · c'era già · Un brano tolto nell'ultimo secondo** (`P:1307`)
- **Che cosa succede in una playlist:** non «parte lo stesso», come dice il limite. C'è fino a un secondo di silenzio, poi si passa all'integrato.
- **Rimedio provato:** un Avanti in silenzio, restando su Soloist.
- **Certezza:** certa nel banco.

**D-6 · da sapere · I codici dei brani**
- **Che cosa si sa:** l'S25 ha provato che Soloist conserva i codici delle righe nostre. Per quelli che dà lui ai brani aggiunti non ho trovato prove.
- **Se riscrivesse i nostri:** il brano si moltiplica, fino a 5 volte. Il rimedio provato aiuta, ma non chiude tutto.
- **Se li desse vuoti:** togliendo un brano se ne perde un altro. Rimedio non provato.
- **Se li riusasse:** uno spostamento può finire al primo posto. Questo è nuovo, con rimedio provato.
- **Consiglio:** scrivere nel registro che tipo di codice hanno i brani aggiunti.

Tre casi minori e rari sono nel rapporto.

## Risposte brevi

- **Elenchi (`handed`, `gone`, `marks`, `listGeneration`, `askedWhole`):** niente di dannoso resta appeso. Vivono quanto il lettore, che è nuovo ogni volta che Soloist torna davanti.
- **Scritture:** in una playlist 0 per aggiungere, 1 per togliere o spostare. In una lista dell'app 1 per gesto, 2 per Ripeti. Al massimo 3 per controllo.
- **Botta e risposta con un PC:** non diventa infinito. La lista dell'app scrive 3 volte, poi passa all'integrato.
- **Banco dell'autore:** quando si passa all'integrato la sequenza conta come buona. Succede in 85 delle mie 2.000, senza contare Soloist che si chiude.
- **Altre sequenze sul codice com'è:** circa 6.100 più cattive. Le cadute rientrano quasi tutte nei difetti qui sopra o in controlli miei troppo severi; non le ho aperte tutte.
- **Con tutti i rimedi di Soloist:** 1.300 sequenze, 0 cadute, e passano le 31 prove dell'autore sulla coda.

## Che cosa ho provato a rompere senza riuscirci

- Due, tre, 14 e 70 brani in coda, da playlist, lista dell'app e lista di un PC.
- Lo stesso brano due volte, uguale a quello che suona, uguale al prossimo.
- Ripeti uno e Ripeti tutto, accesi e poi spenti.
- «Annulla» dopo 0–6 secondi, con la scrittura in ritardo: tre brani restano tre.
- Canale che cade, Soloist che riparte sotto una lista dell'app, Casuale e liste nuove in mezzo.
- Messaggi doppi e in ritardo. Fuori ordine no: su un solo canale non può succedere.
- Un PC che risponde a ogni scrittura per 60 secondi.

## Le prime cinque prove sul telefono

Con la `.e4`, registro `files/soloist/soloist.log`.

1. **C-1:** playlist in pausa, aggiungi un brano, Play, lascialo finire. Nel registro: `queue confirmed ours=0 manual=1`, poi `manual=0`.
2. **D-2:** album di 14 in coda, trascina il dodicesimo al secondo posto. Se torna indietro: `edit not sent, list restored`.
3. **D-3:** modalità aereo, aggiungi un brano, aspetta 10 secondi, riaccendi la rete e guarda la coda per 15 secondi. Se sparisce: `queue confirmed ours=0 manual=0`.
4. **D-1:** podcast in un'altra app, poi dal PC passa al telefono una playlist in pausa. Il podcast non deve fermarsi. In logcat: `adopting … tracks`.
5. **D-5:** due brani in coda, togli il primo a un secondo dalla fine di quello che suona. Se passa all'integrato: `a song of the former queue`.

## File

Il rapporto completo è [REV-CODA-SOLOIST.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-CODA-SOLOIST.md). I rimedi, uno per file, i casi da trasformare in prove e il Soloist più cattivo sono in [rev-coda-soloist](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-coda-soloist). Nel progetto non ho toccato niente.

---

**Orchestratore (23/12):** C-1 chiuso. D-1…D-6 all'autore, un giro breve.
