# REV-RIPRODUZIONE-4 · Quarta revisione, `7c5a0a45` → `adc626fc`

## Giudizio: da correggere

**Questi commit non portano peggioramenti gravi.** Ma L-1, che bloccava l'unione, è chiuso solo in parte. Restano due strade, **E-1** ed **E-2**, in cui il tasto si blocca su Pausa e non se ne esce. Sono nel lettore integrato e c'erano già prima, ma il rapporto dà per chiusi casi molto vicini. Si chiudono con poche righe, che ho provato.

**Come ho lavorato.** Ho compilato `adc626fc` in una cartella temporanea, senza Gradle, e ho fatto girare il servizio vero con motore e Soloist finti. Il motore Rust l'ho letto, non eseguito. Niente telefono.

Con il rimedio passano tutte le 266 prove del servizio e 54 del lettore integrato. Altre 32 del lettore e 38 delle AirPods sono passate con una versione precedente del rimedio, senza le ultime modifiche a Soloist e al servizio.

## Grave: da correggere prima di unire

### E-1 · medio-alta · Brano avviato da un PC, con la lista che arriva prima della musica
- **Dove:** `LibrespotPlayer.kt:2705-2708` (`adopt`), con la condizione di riga 1409.
- **Passi:** integrato. Da un PC avvii qui un brano che non è nella coda. La lista arriva mentre il brano sta ancora caricando. Premi Pausa. Poi la chiave del brano non arriva, oppure l'account non può suonarlo.
- **Che cosa si vede:** il tasto resta su Pausa, e ogni tocco manda un'altra Pausa, come in L-1.
- **Anche senza premere niente:** mentre il brano carica, l'app dice che suona e **il tempo corre a vuoto**. Se poi manca la rete, **i 15 minuti non finiscono mai**: dopo 20 minuti il tempo segnava 20:30, e al ritorno della rete il brano è stato richiesto da solo.
- **Perché:** `adopt` segna il lettore «pronto» e «suona» anche se il motore sta caricando. La correzione di L-1 vale solo in «carica».
- **Quanto è probabile:** serve che il motore non ridica «carico» dopo l'arrivo della lista. Con la chiave succede: prova da solo fino a circa 90 secondi, poi rinuncia. Se cade solo la rete, di solito lo ridice e il tasto si sblocca.
- **Orologio da solo:** usa lo stesso `adopt`, e lì la musica arriva spesso da un altro dispositivo. L'ho solo letto.
- **Certezza:** certa nell'app col motore finto.
- **Rimedio provato:** in `adopt` decide l'ultima parola del motore. Se non ha ancora detto che suona, lo stato resta «carica».

### E-2 · media · Ultimo brano dell'account ripreso qui: cuffie tolte, un'altra app o una chiamata
- **Dove:** `LibrespotPlayer.kt:298` (`onPause` dell'audio). La correzione è solo nel tasto, a riga 2082.
- **Passi:** nessuno suona, sullo schermo c'è l'ultimo brano dell'account. Premi Play senza rete, poi togli le cuffie.
- **Che cosa si vede:** il tasto resta su Pausa, il tempo va avanti, e **ogni tocco non fa niente**. Durante una chiamata il tasto dice Pausa, ma dopo torna a funzionare.
- **Con la rete buona** dura pochi secondi: arrivata la lista, si corregge da solo.
- **Certezza:** certa nell'app.
- **Rimedio provato:** aggiornare quel brano in `setPlaybackIntent` e quando il motore dice «suona» o «in pausa».

## Può aspettare

| N. | Gravità | Dove | Che cosa succede | Rimedio | Certezza |
|---|---|---|---|---|---|
| **E-3** | media, rara | `LibrespotPlayer.kt:2201` | **Pausa disfatta.** Play sull'ultimo brano dell'account, poi Pausa. Se davanti c'è un comando al PC ancora senza risposta, il Play arriva al motore **dopo** la Pausa e la musica parte | Non mandarlo se nel frattempo c'è stata una pausa. Provato | l'ordine è provato; il resto dal codice |
| **E-4** | medio-bassa, c'era già | `LibrespotPlayer.kt:2705` | Musica passata qui **in pausa**, Play prima che arrivi la lista: **suona col tasto su Play, e il tasto non la ferma**. Se invece il PC se la riprende, tasto su Pausa e silenzio. Serve che la notizia dell'account arrivi prima di quella del motore: di solito è il contrario | Lo stesso di E-1. Provato | certa nell'app, ordine improbabile |
| **E-5** | medio-bassa, c'era già | `PlaybackService.kt:2480` | Mentre si leggono i nomi della coda di un PC, le notizie dopo aspettano. **Il PC smette e lo schermo dice ancora che suona**, fino a circa 30 secondi | Leggere quei nomi a parte. Provato | certa nel servizio |
| **E-6** | bassa, **nuovo** | `SoloistPlayer.kt:1430` | Soloist si riavvia durante una chiamata, un PC ci avvia un altro brano e lo mette in pausa. **Finita la chiamata quel brano parte.** Senza riavvio non succede | Usare `startedOver`, che cade col primo brano, al posto di `waitedBefore`. Provato | certa nell'app |
| **E-7** | bassa, **nuovo** | `PlaybackService.kt:1463` | `networkBlinked` resta acceso se la rete manca con l'integrato davanti. Più tardi, con Soloist appena arrivato davanti, una pausa dal PC a brano che carica viene presa per un buco: **la musica riparte** | Azzerarlo in `watchSoloist`. Provato | l'effetto l'ho visto mettendo il segno a mano |
| **E-8** | bassa | `PlaybackService.kt:2601` | Stesso brano da due liste: quella vecchia arriva dopo e copre la nuova | Contare anche lì le letture (`adoption`). Provato | certa, rara |
| **E-9** | bassa | `LibrespotPlayer.kt:2131` | Fine brano senza dispositivo Connect, un PC suona. Pausa nei due secondi in cui si chiede all'account, poi **Play non fa niente** | Aggiungere `trackEnded` alla condizione. Provato | certa nell'app, finestra di 2 s |
| **E-10** | bassa | `LibrespotPlayer.kt:2082` | Ultimo brano dell'account, Pausa prima che arrivi la lista: il posto torna a dove il brano era stato lasciato, e Play riparte da lì | Tenere il posto del motore. **Non provato** | certa nell'app |

## Le cinque domande

1. **Pausa con l'integrato.** Il motore si comporta come dice il rapporto: conferma la pausa solo se suona, tace se carica o se il brano è finito. Avanti e Pausa, dissolvenza e precaricamento sono giusti. Restano E-1…E-4, E-9 ed E-10. Le AirPods, vedendo «in pausa», non fanno ripartire niente: per farlo serve la conferma di una pausa loro.
2. **Soloist riavviato.** `startedOver` torna falso al primo brano detto da Soloist, a ogni scelta e quando la lista risulta persa. Può restare vero finché Soloist non rientra, ma da solo non fa partire niente. Resta E-6.
3. **Blocco dell'account.** Una lista di un account non finisce in un altro: account e lettore si ricontrollano prima di applicarla. Restano E-5, E-8 e la musica ripresa dal PC in E-4.
4. **15 minuti.** Reggono, tranne in E-1. L'ora del telefono non conta. Il controllo ogni secondo c'è solo durante l'attesa e a telefono sveglio: il consumo è trascurabile. Il conto che riparte a ogni comando è ancora in lavorazione e non l'ho giudicato.
5. **Prove.** Ho rimesso 20 difetti, uno alla volta. **Undici fanno cadere una prova**, uno di questi solo in `I04PlaybackIntentRegressionTest`. **Nove no:**
   - `startedOver` che non torna mai falso;
   - account cambiato mentre si legge il nome di quello che suona altrove;
   - lettore cambiato, e brano cambiato, durante la lista della musica passata qui (due difetti);
   - `pausedSince` non azzerato quando un PC avvia un brano. Lì è caduta solo `theReplacementPlayOfATransferIsAnOrdinarySelection`, che non c'entra: è caduta anche con un altro difetto, a macchina carica, ed è da tenere d'occhio;
   - `adoption` e il controllo del brano in `adoptPlayingTrack` (due difetti): tolti uno alla volta, l'altro copre;
   - `trackEnded` nella riga di L-1, ed `endOverdueWait` passato al lettore (due difetti): anche qui sembra coprire un altro controllo.

   Le sequenze a caso non possono vedere E-1…E-5: nessun PC avvia un brano sull'integrato, e l'ultimo brano dell'account non c'è mai.

## Che cosa ho provato a rompere senza riuscirci
1. Avanti e subito Pausa mentre suona ancora il brano di prima.
2. Pausa mentre l'app aspetta la rete, a brano non caricato: resta in pausa, e la rete non la fa ripartire.
3. Musica che arriva pochi secondi prima dei 15 minuti: non viene fermata.
4. Pausa a mano, poi Soloist che si riavvia e rientra: dopo un minuto non parte niente, e Play riparte dal punto giusto.
5. Lista tolta davvero da un PC dopo un riavvio: resta ferma.
6. Un PC che avvia e ferma un altro brano durante una chiamata, senza riavvio: resta fermo.
7. Musica passata qui e avvio dal PC con la stessa lista, se parla prima il motore: tasto giusto.
8. 1400 sequenze a caso con numeri nuovi (600 solo integrato, 400 con Soloist, 400 con un PC di mezzo): zero cadute. Altre 1200 col rimedio: zero.
9. Solo dal codice, senza trovare niente: pausa durante la dissolvenza, due brani insieme, comandi in coda nel motore, uscita dall'account e cambio di lettore durante una lettura, cambio di qualità fra due brani, telefono che dorme.

**Non verificato:** telefono, motore Rust in esecuzione, parole vere di Soloist, prove dell'orologio, modalità offline accesa durante una lettura.

## File
Copia del rapporto: [REV-RIPRODUZIONE-4.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-RIPRODUZIONE-4.md). Accanto ci sono:
- [rimedio.diff](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-riproduzione-4/rimedio.diff): E-1…E-9. Si applica pulito su `adc626fc`, ma il ramo intanto è andato avanti.
- [prove.kt.txt](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-riproduzione-4/prove.kt.txt): le mie prove, da incollare in fondo a `PlaybackServiceReviewTest`. Col rimedio ne cadono ancora due: `r4StandbyPausedKeepsItsPlace`, che è E-10, e `r4NextWithTheEngineGone`, un caso che sul telefono non credo possibile. Alcune scrivono soltanto che cosa succede, senza controllarlo.
- [difetti-rimessi.txt](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-riproduzione-4/difetti-rimessi.txt): i 20 difetti e che cosa cade. I totali comprendono anche le mie prove. Quello preso solo da `I04PlaybackIntentRegressionTest` (`enginePlays`) lì risulta a zero, perché l'elenco guarda solo le prove del servizio.

---

**Orchestratore (22/12 sera):** E-1 confermato nel codice. Tutto all'autore, più le sequenze a caso con un PC che avvia un brano sull'integrato e con l'ultimo brano dell'account.
