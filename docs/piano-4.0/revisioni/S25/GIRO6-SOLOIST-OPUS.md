# Revisione Opus 5.5 (high, terziario) · Soloist giro 6 (16/12, 20:13)

Revisore indipendente in sola lettura. Commit `86fc48af`. Testo riportato dall'orchestratore, che ha ricontrollato il problema 1: nei registri del 16/12 la finestra di Soloist ha 80 righe in 47 letture e 79 in 18, e nel codice `fail("truncated")` chiama davvero `rejectQueue` e `handBack`.

Non unire ancora. Il giro 6 chiude gran parte dei punti del giro 5, ma la protezione della «finestra piena» scatta nell'uso normale. Con una playlist lunga o con Ripeti tutto, «Aggiungi alla coda» riporta la musica su librespot.

Revisione statica: nessuna build e nessuna prova eseguita. Ho ricopiato in un piccolo script le regole di `SoloistQueuePlan.inspect` e le ho provate su stati concreti. Ho poi confrontato il codice con i registri del 16/12.

Abbreviazioni: **SP** = `SoloistPlayer.kt`, **QP** = `SoloistQueuePlan.kt`, **SQ** = `SoloistQueue.kt`, **SL** = `SoloistLink.kt`, **PS** = `PlaybackService.kt`.

## Problemi veri

### 1. ALTA · Con la coda di Soloist piena, ogni modifica riporta a librespot
QP:27 e 255-256 · SP:457-461, 493, 1151-1152 · PS:1050-1052. Nuovo, uso normale.

A 80 righe la fotografia è considerata troncata. Qualsiasi sostituzione necessaria diventa `TRUNCATED`, e `fail()` fa due cose: riconsegna a librespot e spegne le liste interne finché il processo di Soloist non riparte.

Nei registri la finestra letta via WebSocket arriva a 79–80 righe anche con 50 brani, quando Ripeti è acceso. Scenari:
- **Playlist con 80 o più brani davanti, oppure Ripeti tutto:** «Aggiungi alla coda» dal telefono fa tornare a librespot a metà brano. Lo stesso accade togliendo un brano accodato.
- **Ricerca, poi playlist lunga:** le righe della ricerca restano in Soloist e la pulizia è vietata. Si torna a librespot dopo circa 1 s. Al brano successivo Soloist riprova e fallisce di nuovo, quindi il rimbalzo può ripetersi a ogni brano.
- **Lista interna lunga, poi un album qualsiasi:** 78 righe nostre più 2 dell'album bastano a riempire la finestra.

**Sicurezza:** alta sul codice. Che anche la lettura Connect arrivi a 80 è dedotto dal WebSocket.

**Correzione:**
- La finestra è ambigua solo se l'ultima riga visibile è ancora `queue`. Se dopo ci sono righe di contesto, le manuali si vedono tutte: si può sostituire, tagliando il contesto a 80.
- Per le aggiunte a un contesto vero usare `add_to_queue`, che sull'S25 ha funzionato.
- `truncated` non deve chiamare `rejectQueue`.

### 2. ALTA · Nelle playlist lunghe, togliere o spostare un brano cambia solo lo schermo
SP:515-519. Nuovo, uso normale.

`Edit` viene scartato in silenzio se la fotografia è piena, ma la lista locale è già cambiata. Togli il prossimo brano, premi Avanti, e `skip_next` lo suona lo stesso. Nel giro 5 il comando partiva.

**Sicurezza:** alta. **Correzione:** la stessa regola del punto 1. Se il comando non parte, ripristinare la lista.

### 3. ALTA se Soloist ignora `set_queue` · Il registro delle righe resta bloccato
QP:78-107 e 112-113 · SP:351-353 e 466. Nuovo.

Dopo «set_queue ignored» nessuno azzera `before`. `rejected()` è chiamato solo se l'invio fallisce o alla prima lettura di un nuovo processo. Da lì in poi:
- `observe()` risponde sempre falso;
- ogni tocco su un altro brano mentre Soloist è attivo torna a librespot, playlist comprese;
- pulizia e coda manuale non funzionano più.

Basta un solo invio perso per una modifica concorrente. Un rifiuto vero di Soloist apparirà quasi sempre come «ignorato», perché la risposta positiva indica solo che il comando è stato accettato per la consegna.

**Sicurezza:** alta. La prova `anUnsupportedReplacement…` riprova solo una lista interna, non una playlist.

**Correzione:** allo scadere dei 5 s chiudere la proposta e ricordare solo gli URI inviati, per riconoscere un esito tardivo.

### 4. MEDIA · Le modifiche fatte dal PC vengono annullate
QP:235-251 · SP:592-597. Nuovo per le righe manuali, uso plausibile.

Con X e Y in coda, togli X dal PC. Il telefono vede che X manca, lo crede perso e lo rimette. Nelle liste interne vale per ogni riga tolta, perché anche le nostre sono di tipo `queue`. Viola le regole 2 e 5.

**Sicurezza:** alta. **Correzione:** rimettere una riga solo se non è mai stata vista sul dispositivo. Se c'era ed è sparita senza suonare, toglierla anche dalla lista locale.

### 5. MEDIA · Soloist ripete lo stato di librespot e il codice lo prende per una conferma
SP:569-574, 412-421, 286. Già presente, ma il simulatore non lo conosce.

Alle 15:55 Soloist dichiara `playing` con `is_active:false` mentre suona librespot. La riga «became active device» arriva solo alle 15:56:34. Alle 16:08:04 ripete la coda di librespot dopo aver perso il dispositivo.

**Scenario:** librespot suona il brano 3 di una playlist e tocchi il 10. Se l'eco del 3 arriva dopo l'invio, l'indice torna a 3 e il Play risulta confermato.
- Se il Play riesce, il titolo cambia per un attimo.
- Se fallisce, librespot riparte dal brano 3.
- Un Avanti immediato porta al 4.

**Sicurezza:** alta sul significato dei registri, media sulla frequenza.

**Correzione:** confermare solo se Connect indica Soloist come attivo, oppure dopo la prima scrittura audio con l'URI scelto. In caso di errore usare l'indice della richiesta.

### 6. MEDIA · Un brano che suona bene può essere interrotto dopo 20 s
SP:462-467 e 592-597. Nuovo, serve una rete instabile.

Nelle liste interne ogni `queue_changed` apre una nuova verifica. Se Connect resta indietro per 20 s, per esempio passando da Wi-Fi a rete mobile, scatta «snapshot unavailable»: rientro a librespot e liste interne spente.

**Sicurezza:** alta sul codice, frequenza ignota.

**Correzione:** se la coda era già confermata, una lettura mancata deve solo rimandare il controllo. Spegnere le liste interne soltanto dopo rifiuti o comandi ignorati ripetuti.

### 7. MEDIO-BASSA · Gesti rapidi e trascinamenti
Nuovo, salvo dove indicato.
- **Nuova scelta prima dell'eco di `set_queue`:** torna a librespot (SP:351-353). Capita con più Avanti ravvicinati.
- **Tre rimozioni veloci:** la seconda può andare persa e il brano ricompare, perché il piano nuovo non eredita `removed` (SP:447-451).
- **Trascinare due brani accodati in una lista interna:** non ha effetto, l'ordine torna quello del dispositivo (QP:233-253).
- **Trascinare un brano della playlist sopra uno accodato:** viene annullato.

### 8. MEDIO-BASSA · Avanti e passaggio naturale non hanno una scadenza
SP:1086-1088 · SL:470-471. Già presente.

`skip_next` non apre un tentativo. Se Soloist resta in `buffering`, rimane il silenzio col tasto su Pausa. **Correzione:** applicare lo stesso controllo audio dei 30 s.

## Cosa sente l'utente con `set_queue`

| Risposta di Soloist | Effetto su una lista interna |
|---|---|
| Accettato | Coda giusta, salvo i punti 1, 4 e 6 |
| Accettato con UID riscritti | Riconosciuto correttamente, anche dopo il riavvio, se l'ordine degli URI resta uguale |
| Ignorato | Circa 5 s di Soloist, poi librespot dallo stesso punto, poi il blocco del punto 3 |
| Rifiutato all'invio | Librespot quasi subito. Le liste interne restano su librespot, le playlist continuano su Soloist |

## Dubbi da provare sul telefono

- **Brano sostituito con un'altra edizione.** Ora anche le playlist accettano solo gli URI della lista (SP:569-570). Se Soloist ne dichiara un altro, dopo 30 s si torna a librespot mentre suona bene. Nel giro 5 le playlist lo accettavano.
- **Riproduzione automatica.** Se Spotify riempie la coda di consigli fino a 80 righe dopo il brano singolo, ogni lista interna fallisce come nel punto 1.
- **Pausa con la musica altrove.** `handBack` manda comunque una pausa a Soloist (SP:371-372). Un commento del giro precedente dice che quella pausa può riprendersi il dispositivo attivo.
- **Resti del giro 4.** Non hanno marchio e saranno trattati come canzoni accodate a mano. Sono probabilmente ancora nella coda dell'S25.

## Ritocchi

- **Registri nativi.** Il core Rust è sempre compilato con `--release`, quindi ora mancano anche nelle build di prova. Inoltre `load failed` mostra solo il nome della classe: il messaggio «another device has playback», decisivo il 16/12, non si vedrebbe più. Serve un'opzione per le build di prova.
- **Prove da completare.** Le 16 sequenze sono utili e il modello è in parte indipendente, ma usano liste di 6 brani. Mancano Ripeti, modifiche dal PC, Connect in ritardo e stato ripetuto di librespot.
- **Prove troppo permissive.** `noDestructiveReplacementOfAPossiblyTruncatedSnapshot` non controlla che si torni a librespot. `aPcAdditionObservedDuringAnUncheckedWriteCannotBeLost` accetta entrambi gli esiti. I cinque controlli Python cercano testo nel sorgente, non dimostrano il comportamento.

## Altri controlli

- **Rust:** Ripeti tutto applicato prima del riempimento è corretto, anche su A-A-B e per l'orologio. Nessun problema serio.
- **Senza Soloist:** cambiano solo il caricamento e i registri. È giusto, con la perdita diagnostica detta sopra.
- **Dati salvati:** le impronte sono limitate alla finestra corrente e si cancellano dimenticando l'abbinamento. Gli indici manuali hanno un valore predefinito, quindi i dati del giro 4 si leggono.
- **Thread e interruttori:** la pausa di pulizia è fuori dal thread principale. Non ho trovato `KEEP_SOUNDING` o focus lasciati accesi.

## Punti del giro 5

| Punto | Stato |
|---|---|
| Opus 1, Astra 3 · residui nel Mix | **a metà**: chiuso per le playlist corte, punto 1 per le altre |
| Opus 2, Astra 1 · canzoni accodate dal telefono | **a metà**: punti 1 e 2 |
| Opus 3 · UID riscritti | chiuso nel codice |
| Opus 4, Astra 2 · coda manuale e finestra piena | **a metà**: ordine chiuso, protezione troppo larga |
| Opus 5 e 8, Astra 4 · scadenza di ogni Play | chiuso per i Play, aperto per Avanti (punto 8) |
| Opus 6, Astra 5 · Soloist scambiato per il PC | chiuso |
| Opus 7 · salto durante il passaggio | chiuso |
| Astra 6 · Play al vecchio PC | chiuso |
| Astra 7 · Play scaduto che torna | chiuso |
| Astra 8 · A-A-B con Ripeti tutto | chiuso |
| Astra 9 · blocco del thread principale | chiuso |
| Astra 10 · dati nei registri | chiuso per i dati segnalati |
| Dubbio · ripresa con `is_active:false` | chiuso nel codice |
| Dubbio · URI diverso | **aperto**, ora anche per le playlist |

## Controlli sull'S25, in ordine di utilità

1. **Svuotare la coda dal PC.** Poi ricerca con tre brani: cercare `S2 queue confirmed`, `rewritten` o `ignored`.
2. **Playlist con oltre 100 brani, «Aggiungi alla coda».** Se compare `S2 truncated`, il punto 1 è confermato. Ripetere con Ripeti tutto su una playlist corta.
3. **Ricerca, poi playlist lunga,** ascoltando due cambi di brano.
4. **Ricerca, Daily Mix, Avanti immediato,** anche dopo la riapertura.
5. **Playlist lunga:** togliere il prossimo brano, poi Avanti.
6. **Coda dal PC:** aggiungere due brani, toglierne uno, vedere se ritorna.
7. **Playlist su librespot:** toccare un altro brano della stessa playlist e guardare il titolo.
8. **S2 spento:** ripartenza da 0:00 con suono.
9. **Chiamata, spegnimento di Soloist, cambio di rete** durante una lista interna.

## Verdetti

- **Pronto per una prova sul telefono? Sì, solo per una prova mirata.** Solo l'S25 può dire come risponde Soloist a `set_queue`, e il ritorno a librespot limita i danni. Se c'è tempo, conviene correggere prima i punti 1, 2 e 3: sono piccoli e altrimenti falsano i controlli 2, 3 e 5. Non è ancora una build da uso quotidiano.
- **Pronto da unire? Da non unire.** I punti 1 e 2 toccano gesti comuni, il punto 3 peggiora proprio il caso in cui `set_queue` non funziona. Servono le correzioni 1–4 con le relative prove e una conferma reale di `set_queue`. I punti 5 e 6 sono consigliati nello stesso giro; 7 e 8 possono seguire.
