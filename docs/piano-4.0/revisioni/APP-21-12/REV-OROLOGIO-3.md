# Terzo controllo dell'orologio, da `6000f697` a `29847216`

Copia: [REV-OROLOGIO-3.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-OROLOGIO-3.md)

Sola lettura: niente Gradle, niente dispositivi, **nessuna prova eseguita**. «Certo» vuol dire certo leggendo il codice, compresi lettore comune e motore Rust.
`W/` = `wear/src/main/java/dev/pampa/fluidify/wear/`, `LP` = `core/src/main/java/dev/lelonio/square/playback/LibrespotPlayer.kt`.

## Giudizio: **pronto da unire**

I punti 1 e 2 sono chiusi: il motore svegliato senza Play si spegne, e la coda con Casuale torna com'era. I difetti trovati sono casi stretti, o c'erano già.

## Blocca l'unione

Niente.

## Può aspettare

### 1 · MEDIA, c'era già · Una playlist **scaricata**, scelta a orologio fermo, può restare in attesa per sempre
`W/standalone/LocalControls.kt:403-413`, `W/standalone/WatchPlaybackService.kt:132-137`, `LP:180-195, 2297-2299`

- **Passi:** orologio da solo, pausa di tre minuti, poi scegli una playlist tenuta sull'orologio.
- **Effetto:** se la lista arriva al lettore prima che il motore cominci ad accendersi, il motore la rifiuta e nessuno la rimanda. Il lettore resta in attesa, senza musica e senza avviso. Pausa e di nuovo Play la fanno partire.
- **Perché:** `handOverToEngine` rimanda solo una coda **ricordata**. Qui la coda ricordata è stata appena buttata e la lista è nuova. Finché Play è premuto, anche il riposo viene rinviato.
- **Rimedio:** quando il motore è pronto, rimandare anche una lista che aveva rifiutato.
- **Certezza:** certo che nessuno la rimanda; quanto spesso succeda è da provare al polso. È più probabile subito dopo il riposo, mentre il motore vecchio si sta ancora spegnendo.
- **Le prove non lo vedono:** in `LocalQueueTest` il motore finto accetta sempre le liste, anche da spento.

### 2 · BASSA, nuova · Dopo un riposo, i brani in coda passano nella playlist scelta dopo
`W/standalone/WatchQueueMemory.kt:65`, `LP:2231, 2021-2035`

- **Passi:** orologio da solo, aggiungi X alla coda, pausa di tre minuti, Play. Poi scegli un'altra playlist.
- **Effetto:** X diventa il secondo brano della playlist nuova. Senza il riposo in mezzo, X sparisce. Se la playlist nuova è scaricata e la scegli a orologio ancora fermo, X sparisce comunque.
- **Perché:** `restore` vede un brano aggiunto a mano e accende `keepsManualQueue`, che il codice riserva a chi usa Soloist. Il telefono salva quel segno solo in quel caso; l'orologio lo salva sempre.
- **Rimedio:** un parametro di `restore` che non accenda la regola sull'orologio. Il segno sui brani va tenuto: serve all'ordine di più brani aggiunti.
- **Certezza:** certo.

### 3 · BASSA, in parte nuova · Il conto dei due minuti non riparte quando la persona chiede qualcosa
`W/standalone/LocalControls.kt:152-155, 234, 252-260, 388-397`

- **Passi:** scegli l'orologio come uscita senza musica in corso, sfoglia, e tocca una playlist non scaricata pochi secondi prima che scadano i due minuti.
- **Effetto:** il motore si spegne mentre legge la lista. Con la coda vuota `rest()` passa da `disconnect()`, la richiesta viene scartata e **non compare nessun avviso**. Con una coda in pausa compare un errore non vero («Non riesco ad aprirla adesso» o brano non trovato).
- **Quando:** solo se la richiesta è in corso proprio allo scadere. Un secondo tocco funziona. Una richiesta che ha svegliato lei il motore ci sta: al massimo 75 secondi su 120.
- **Rimedio:** far ripartire il conto all'inizio di `playContext`, `addToQueue` ed `engineReady`, se non suona.
- **Certezza:** certo.

### 4 · BASSA, c'era già · Con Play premuto e il brano che non arriva mai, il motore non si spegne
`W/standalone/LocalControls.kt:255-256`

- **Passi:** Play su un brano non scaricato, senza rete, e lascia l'orologio lì.
- **Effetto:** ogni due minuti il riposo viene rinviato di altri due, senza limite. Motore e Wi-Fi restano impegnati.
- **Dopo l'unione con `riproduzione`** può pesare di più: secondo la revisione precedente, lì un brano che non si carica viene aspettato e ritentato.
- **Rimedio:** un limite, per esempio dieci minuti senza suono, poi riposo con la coda ricordata.
- **Certezza:** certo il rinvio senza fine; il consumo va misurato.

### 5 · BASSA, nuova · Svegliato senza rete, il secondo riposo può perdere i secondi
`LP:2773`, `W/standalone/LocalControls.kt:257`

- **Passi:** pausa a 1:02, riposo. Senza rete tocca «Mi piace» o Casuale, non premere Play, aspetta altri due minuti.
- **Effetto:** il brano, se non è scaricato, riparte da zero.
- **Perché:** il «caricamento» del motore azzera la posizione, che torna solo a brano caricato. Il riposo salva quello zero.
- **Rimedio:** se il brano non si è mai caricato, tenere la posizione ricordata prima.
- **Certezza:** alta dal codice, non provato.

### 6 · BASSA, c'era già · Un avviso breve resta tagliato in tedesco e portoghese
`headphone_picker_unavailable`, usato in `W/ui/WatchRoot.kt:162, 394`

- **Effetto:** a 192 dp servono quattro righe già alla misura normale. Mancano «geöffnet werden» e «Bluetooth».
- **Rimedio:** accorciare le due frasi e metterle nella prova.
- **Certezza:** alta, calcolata coi caratteri delle immagini; non c'è un'immagine di questo avviso. Il rapporto dice che restano tagliate solo le due frasi di Spotify: è questa la terza.

### 7 · BASSA, c'era già · L'ultima playlist resta anche cambiando account
`W/standalone/StandalonePrefs.kt:37-44`, `W/WearApp.kt:64-80`

- **Effetto:** `last_context` e il suo nome non vengono cancellati. Col nuovo account, «Ascolta» dell'avviso delle cuffie prova ad aprire la playlist dell'account di prima.
- **Rimedio:** cancellarli in `accountGone`.
- **Certezza:** certo.

## Le tre domande

**1. Motore senza Play: chiuso.**
- Coda, «Mi piace», aggiungi a playlist, Casuale, Ripeti, spostamento, playlist non scaricata: tutte le strade passano da `connect()`, che fa partire il conto. Se il telefono riprende la musica, si spegne subito.
- Il conto è uno solo: ogni avvio cancella il precedente, e Play e il rilascio lo annullano.

**Quanto si aspetta con una playlist non scaricata:** fino a 15 secondi per il motore, poi fino a 30 per l'elenco e 30 per i titoli. Di solito molto meno, ma non l'ho misurato. Intanto si vede il lettore col brano di prima, e «Avvio sull'orologio…» solo finché il motore parte. Se non riesce: «Non riesco ad aprirla adesso», anche quando la causa è il motore. I 15 secondi sono stretti, perché il solo Wi-Fi può prenderne 12; il tentativo dopo trova il motore già acceso.

**2. Coda con Casuale: chiuso.** Lista originale, ordine, posto, secondi e Ripeti tornano giusti. **Il servizio non scrive e non legge la coda su disco**: sta solo in memoria, e si butta al cambio di account.

**3. Avvisi brevi: chiuso, salvo il punto 6.**
- In italiano, tedesco e francese, a 192 dp, 130 e 200 %, quelli nelle immagini si leggono interi, tranne le due frasi di Spotify già dichiarate.
- Per le altre cinque lingue non ci sono immagini. Ho calcolato i 25 avvisi: ci stanno tutti in tre righe, tranne quello del punto 6. La prova gira solo in tedesco.

## Punti 3–8 della revisione

| Punto | Stato |
|---|---|
| 3 · pagina Coda a lettore spento | **chiuso** |
| 4 · «Non aggiornato» dopo la tirata | **chiuso** |
| 5 · batteria dopo un comando rifiutato | **chiuso**; un altro account la toglie ancora |
| 6 · disco, pagina Volume, avviso al 200 % | **chiuso**, visto nelle immagini |
| 7 · nomi | **chiuso** |
| 8 · «Riprova» e sette giorni | **chiuso** |

## Le prove cadrebbero se il difetto tornasse?

- **Sì** per il ritorno al riposo, l'ordine con Casuale, il secondo riposo, il telefono che riprende la musica, la batteria, la tirata e i 48 dp.
- **No per il collegamento nel servizio vero.** Nessuna prova passa da `WatchPlaybackService`: togliendo `serviceUp` o `handOverToEngine` resterebbero tutte verdi, e dopo un riposo la coda sarebbe persa o Play resterebbe in attesa. Serve una prova sul servizio.
- **Non coperti:** «Mi piace» e aggiungi a playlist che tornano a dormire (stessa strada della coda), e i punti 1, 2, 3 e 5 qui sopra.

## Che cosa ho provato a rompere senza riuscirci

**Motore**
- Brano lento o attesa della rete con Play premuto: non si spegne a metà.
- Lettore riagganciato dopo il rilascio: no, una costruzione vecchia viene buttata. Chi aspettava si ferma se il telefono riprende la musica.
- Brano in attesa mentre il telefono riprende: va alla coda del telefono, una volta sola.
- Servizio vecchio che si chiude mentre il nuovo parte: il motore non si spegne sotto il nuovo.
- Coda rimessa in pausa mentre un PC suona: il motore la rifiuta e non gli toglie la musica.

**Coda ricordata**
- Casuale acceso e spento; spento dopo il ritorno; lista già mescolata dal telefono: ordine giusto.
- Ripeti uno e tutto: tornano, e arrivano anche al motore nuovo.
- Brano in corso aggiunto a mano, più brani aggiunti, stesso brano due volte: posto e ordine giusti.
- Coda lunghissima: tenuta per intero; alla pagina Coda va solo la finestra intorno al brano.
- Playlist cambiata su Spotify nel frattempo: resta quella che suonava, come senza riposo.
- Account cambiato, uscita, musica scelta sul telefono: la coda ricordata si butta.
- Due richieste mentre il servizio rinasce: un solo aggancio, tutte e due eseguite.
- Play, Successivo, spostamento o Casuale prima che il motore sia pronto: valgono quando arriva.

**Avvisi**
- Testo grande non lineare di Android e carattere diverso sull'orologio: la misura è presa sul momento, con lo stesso stile.

---

**Orchestratore (22/12, 03:2x):** unito in `t3/fluidify-4` con `61a8b0b5`; il codice dell'unione è identico a quello provato (`29847216`). I punti 1–7 e la prova sul servizio vero vanno in un giro breve dopo l'unione della riproduzione, che tocca `LibrespotPlayer` ([lista](PROSSIMI-LOTTI.md)).
