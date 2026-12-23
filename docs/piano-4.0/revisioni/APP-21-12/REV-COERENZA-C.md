# REV-COERENZA-C · L'unione della coerenza, `2ae2c653` → `a2fe16d2` (parte che suona)

## Giudizio: pronto da unire

L'unione è pulita: delle quattro correzioni non è sparito né tornato indietro niente.

Ho trovato però **C-1, un difetto grave che c'è già nella base**. Unire non lo peggiora, ma va corretto prima di dare l'app a qualcuno: due righe, già provate. C-2 è nuovo e piccolo, e conviene chiuderlo insieme.

**Come ho lavorato.** In una mia cartella, senza Gradle e senza telefono: servizio, sessione e lettori veri, motore e Soloist finti. Ho usato le classi già compilate dall'autore (stesso codice). Ho compilato io le prove, i rimedi, i difetti rimessi e il modulo Soloist della base.

`A/` = `app/src/main/java/dev/lelonio/square/`, `S/` = `soloist/src/main/java/dev/lelonio/square/playback/soloist/`. Righe di `a2fe16d2`.

## Blocca l'unione

Niente.

## Può aspettare

### C-1 · alta · c'era già · Un brano messo in coda si ripete per sempre
- **Dove:** `S/SoloistQueuePlan.kt:206` e `:258`. Il file è identico nella base; quel codice è del 17/12 (`01dcc6f6`).
- **Passi:** Soloist, playlist o album in pausa, oppure appena toccato e non ancora partito. «Aggiungi alla coda», poi Play. Succede anche mentre Soloist si ricollega: Avanti, poi aggiungi.
- **Che cosa succede:** l'app dice «Aggiunto alla coda». Il brano compare due volte e, finito, **ricomincia, sempre**: 8 volte su 8. Con due brani si alternano quei due, e la playlist non va più avanti.
- **Perché:** il controllo della coda manda il brano a Soloist. Un secondo dopo lo stesso controllo rilegge con i segni vecchi e lo crede ancora da mandare. A ogni cambio di brano lo rimanda.
- **Rimedio provato:** segnare quei brani come mandati anche dentro il controllo. Il brano si sente una volta, e le 237 prove di `SoloistLostListPlayerTest` passano.
- **Certezza:** certa nell'app col Soloist finto, sia nel ramo sia col Soloist della base. Sul telefono dipende da una cosa sola: che Soloist dia un codice suo ai brani aggiunti, come scrive il codice stesso.
- La frase del rapporto «Soloist lo riceve al ritorno, una volta sola» in questi casi non è vera.

### C-2 · medio-bassa · nuovo · «Annulla» mette il brano due volte, se toglierlo non era riuscito
- **Dove:** `A/playback/QueuePutBack.kt:91`; la frase in `A/ui/SquareApp.kt:2340-2350`.
- **Passi:** playlist o album con Soloist, oppure musica su un PC. Togli un brano quando il comando non passa: Spotify non raggiungibile, o Casuale appena toccato.
- **Che cosa succede:** la riga torna da sola, ma l'avviso dice ancora «Tolto dalla coda». Premi «Annulla» e il brano c'è due volte. Con Soloist l'app non dice niente; col PC dice «di nuovo in coda, ma non dov'era».
- **Rimedio provato:** ricordare quante copie c'erano. Se sono ancora tutte lì e la riga è accanto a una delle sue vicine, non aggiungere niente. «Tolto» resta detto prima di saperlo.
- **Certezza:** certa nell'app, con Soloist e PC finti.

### Minori

| N. | Gravità | Dove | Che cosa succede | Rimedio | Certezza |
|---|---|---|---|---|---|
| **C-3** | bassa | `S/SoloistPlayer.kt:878` | Playlist con Soloist: aggiungi un brano, lo togli entro un secondo o due, «Annulla». La pulizia arrivata dopo toglie quello rimesso: **non si sente mai**, e lo schermo può ancora mostrarlo | Rimettendo un brano, cancellare la pulizia rimasta in sospeso. Non provato | vista in 2 sequenze a caso, con Spotify lento |
| **C-4** | bassa | `A/wear/WearLibrarySource.kt:273` | Orologio, senza chiave: se una delle 4 pagine di album o artisti non arriva, l'elenco sul polso viene **sostituito** da «collega la tua app nelle impostazioni» | Tenere le pagine lette, o dare errore: così l'elenco resta. Non provato | dal codice |
| **C-5** | bassa | `A/playback/DisplayedPlaybackQueue.kt:125`, `A/ui/RootMenus.kt:57` | Il brano cambia mentre il menu di una riga della coda è aperto: «Riproduci» **non fa niente e non lo dice** | Cercare la riga nella coda di adesso, o dire «Non riuscito. Riprova.» | probabile, dal codice |

Restano casi rari che ci sono anche col Soloist della base: Avanti o Casuale mentre Soloist si ricollega, o un brano che finisce proprio mentre se ne aggiunge un altro. Lì può comparire un doppione, o lo schermo può mostrare un brano diverso da quello che suona.

## Le otto domande

**1. L'unione.** Ho letto ogni riga diversa dalla base.

| File | Che cosa cambia |
|---|---|
| `LibrespotPlayer` | una riga in più, 67 in meno: solo velocità, tono e riverbero |
| `PlaybackService` | 4 in più, 83 in meno: solo gli stessi effetti e la loro qualità |
| `SoloistPlayer` | solo il conteggio dei brani presi |
| `MediaBrowseTree`, `I06PlaybackIngress`, `DisplayedPlaybackQueue` | aggiunta confermata, «Annulla», menu, velocità non offerta. Casuale e Ripeti restano |
| `WatchPlaybackService` | costruttore nuovo e rete dell'orologio |
| `SoloistFront`, `SoloistLink`, motore e audio di Soloist, `DownloadService`, widget | identici alla base |

**2. F-4.** Pulito, nessun resto nel codice. L'abbassamento passa da `EngineLevel` come nella base. Karaoke e luce sono nello stesso ordine per Spotify, file e video. Il permesso per i DAC c'è, nel manifest e nei due elenchi della release.

**3. Coda.**
- Con il lettore integrato non ho trovato errori. Con Soloist valgono C-1, C-2 e C-3.
- «Aggiunti 4 su 14» e «Riprova» dal quinto sono giusti. Un brano dato per perso non entra più tardi.
- «Riproduci» va alla riga giusta. Con l'integrato l'ho eseguito, anche con Casuale; per copie, PC e Soloist è la stessa strada del tocco sulla riga (letta).

**4. Accesso e download.** Reggono, F-13, CB-5 e CB-7 compresi.

**5. Orologio.** 200 righe sono 4 richieste. Il telefono risponde entro 10 secondi e l'orologio ne aspetta 12; se il tempo finisce resta l'elenco di prima. `networkPresent` è giusto: la rete è osservata finché il motore è acceso. Resta C-4.

**6. `pcAndLibrespot(60009)`.** L'unione **non** lo rende più probabile: in quel lettore ha solo tolto gli effetti. Cade anche nel ramo. Altre 500 sequenze dello stesso tipo, con numeri miei: nessuna caduta.

**7. Sequenze a caso, numeri nuovi.**

| Sequenze | Quante | Cadute |
|---|---|---|
| quelle dell'autore (Soloist 400, un PC 250, integrato 400, integrato con un PC 500) | 1550 | 0 |
| coda con l'integrato: aggiunte, rimozioni, «Annulla», spostamenti, Casuale, Avanti, «Riproduci» | 541 | 0 |
| coda con Soloist, più canale che cade e liste nuove | 565 | 33 |
| le ultime 201 di queste, prima e dopo i due rimedi | 201 | 5, poi 1 |

Le 33 non le ho aperte tutte. Quelle lette sono C-1, C-2, C-3, i casi rari qui sopra, o un mio controllo troppo severo. Col Soloist della base, su 182 sequenze senza «Annulla»: 28 cadute, più della metà doppioni.

**8. Le prove.** Ho rimesso 26 difetti, uno alla volta: **17 fanno cadere una prova, 9 no.** Due di questi nove si coprono a vicenda. Mancano prove per:
- «Annulla» quando Soloist non prende il brano, e «Annulla» su un altro dispositivo;
- il controllo dell'account di «Annulla» nel servizio;
- file e video che rispondono sempre a velocità normale;
- il limite di 5 secondi quando si aggiunge a una playlist di Soloist;
- la risposta tardiva di un accesso abbandonato;
- il limite di 200 righe dell'orologio.

## Che cosa ho provato a rompere senza riuscirci

**Eseguito**
- Tutte le 332 prove del servizio, più quelle di coda, ingresso, accesso, download, permesso audio, notifica e orologio lato telefono.
- Aggiungere, togliere e annullare mentre il processo di Soloist riparte: la lista a schermo resta giusta, senza doppioni. Nella mia prova però non si vedeva la musica ripartire dopo.
- Un brano aggiunto alla playlist già partita mentre Soloist si ricollega: entra una volta.
- «Annulla» di brani della lista e messi a mano, subito o più tardi, con Casuale acceso, dopo Avanti, dopo uno spostamento.
- Playlist riaperta prima di «Annulla»: rifiutato e detto.
- Album di 14 brani con Soloist che ne prende 4, o col PC che ne prende 4.

**Solo letto**
- Due album in fila, app che va dietro durante l'aggiunta, un altro brano scelto nel frattempo.
- Aggiunta al PC che sfora il tempo: si ferma prima della risposta.
- Accesso annullato, due tentativi, vecchia chiave rifiutata durante l'attesa.
- App chiusa a metà di «Rimuovi tutti i download».

**Non verificato:** telefono, motore Rust in esecuzione, parole vere di Soloist, prove `:wear` e `:soloist`, build della release.

## Che cosa provare sul telefono

1. **C-1, per primo.** Soloist, una playlist in pausa, aggiungi un brano, Play. Lascialo finire: deve partire la playlist, non lo stesso brano.
2. **C-2.** Playlist con Soloist, modalità aereo con la musica in memoria: togli un brano, guarda se la riga torna, poi «Annulla».
3. Album di 14 brani in coda, con Soloist e con la musica sul PC: conta i brani.
4. Togli il quarto brano, «Annulla»: con una ricerca torna quarto; con una playlist di Soloist torna tra i prossimi, e l'app lo dice.
5. DAC USB, Soloist, brano a 44,1 kHz: il DAC deve segnare 44,1.
6. Orologio senza chiave, app del telefono chiusa: apri album e artisti.

## File

Copia del rapporto: [REV-COERENZA-C.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-COERENZA-C.md). Accanto, in `rev-coerenza-c/`:
- [rimedio.diff](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-coerenza-c/rimedio.diff): C-1 e C-2, si applica pulito su `a2fe16d2`.
- [SoloistQueueFix.kt.txt](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-coerenza-c/SoloistQueueFix.kt.txt): i casi precisi, da trasformare in prove (`oneSongHeld`, `earlyHeld`, `downNext`, `refusedRemoval`).
- [SoloistQueueFuzz.kt.txt](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-coerenza-c/SoloistQueueFuzz.kt.txt) e [LibrespotQueueFuzz.kt.txt](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-coerenza-c/LibrespotQueueFuzz.kt.txt): le sequenze a caso sulla coda.
- [difetti-rimessi.txt](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-coerenza-c/difetti-rimessi.txt): i 26 difetti. Dove i numeri partono da 8, otto cadute erano della mia cartella, a cui mancava una libreria.

---

**Orchestratore (23/12, notte):** pronto da unire. C-1 all'autore della riproduzione, con le sequenze a caso sulla coda di Soloist; C-2…C-5 e le prove che mancano all'autore della coerenza.
