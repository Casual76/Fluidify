# Revisione Opus 5.5 (high, terziario) · Soloist giro 5 (16/12, 18:21)

Revisore indipendente in sola lettura. Commit `f4a4e791`, base `t3/fluidify-prova-giro4` `5c8310ab`. Testo riportato dall'orchestratore. L'orchestratore ha ricontrollato nel registro dell'S25 la sequenza del problema 1 (16:00:08, `idle` senza brano e poi `track_changed`) e nel codice le premesse dei problemi 3 e 4 (`SoloistQueuePlan.inspect`, `set_next_tracks` di librespot).

**Verdetto: da non unire così com'è.** Il ritorno a librespot, la ripetizione ereditata e la posizione sbagliata con S2 spento sono corretti nel codice. I residui nel Daily Mix invece possono ancora suonare: la sequenza registrata sull'S25 il 16/12 salta la pulizia nuova. C'è anche un caso nuovo che parte da «Aggiungi alla coda» e Avanti. Le correzioni sono poche e localizzate.

Ho letto il codice da git e confrontato il comportamento con i registri del 16/12 in `C:\Users\casua\Documents\Fluidify-prove\16-12-sera\`. Non ho eseguito prove né build. Ho solo riprodotto le regole di `SoloistQueuePlan` in un piccolo calcolo a parte.

## Problemi veri

### 1. ALTA · I residui della ricerca suonano ancora nel Daily Mix
`SoloistPlayer.kt:431` (filtro), `:503-504` (`clearSelection`), `:319-330` (`confirmStart`); `SoloistQueue.kt:142`

- **Sul telefono:** al Play del Daily Mix delle 16:00:08, Soloist risponde prima `playback_state idle` senza brano e circa 0,4 s dopo `track_changed` col brano giusto. Succede anche alle 16:04:53. In entrambi i casi poco prima era `is_active:false`.
- **Nel codice:**
  1. Il filtro che ignora quell'`idle` ora vale solo per le liste interne. Nel giro 4 valeva per ogni Play.
  2. Per un contesto vero l'`idle` arriva a `lost()`, e `clearSelection()` azzera `starting`.
  3. Quando arriva il brano, `confirmStart` esce subito e `replaceTail` non parte. Nessun `set_queue` toglie le voci `fluidify-s2-`.
- **Scenario:** ascolti una ricerca, chiudi e riapri l'app (i residui restano: registro delle 16:04:52), poi scegli il Daily Mix. Dopo il primo brano suona la ricerca.
- **Perché le prove passano:** `FixtureSoloist` non manda mai l'`idle` prima di un Play riuscito.
- **Sicurezza:** alta (codice e registro vero).
- **Correzione:** finché un Play inviato non è confermato, ignorare `idle` e stati senza brano anche per i contesti veri, accettando però qualunque brano. Aggiungere al simulatore la sequenza `idle` → `track_changed` → `buffering` → `playing`.

### 2. ALTA · «Aggiungi alla coda» su un album, poi Avanti: brano saltato e poi doppio
`SoloistQueue.kt:335` e `:367-372`; `SoloistPlayer.kt:975`; `SoloistQueuePlan.kt:53-57`

- **Scenario:** suona un album e aggiungi M da Fluidify.
  1. M va nella coda utente di Soloist senza marchio. Nella lista locale va in fondo, e `context` diventa nullo.
  2. Avanti non manda più `skip_next`, che avrebbe suonato M. Manda un Play del brano successivo come lista interna.
  3. La nuova coda contiene M in fondo con il marchio, e in più la copia senza marchio.
- **Risultato:** M non suona subito, suona due volte alla fine e può finire nel Daily Mix scelto dopo.
- **Sicurezza:** alta. Nel giro 4 Avanti usava `skip_next`. Nessuna prova aggiunge un brano da Fluidify a un contesto vero.
- **Correzione:** decidere fra `skip_next` e Play guardando se la coda è gestita (`managed`), non se `context` è nullo. Registrare gli UID dei brani aggiunti da Fluidify, per non duplicarli quando la lista diventa gestita.

### 3. ALTA se l'ipotesi è falsa · Se Soloist riscrive gli UID, ogni tentativo duplica la coda
`SoloistQueuePlan.kt:53-71`; `SoloistPlayer.kt:348-382`

- **Ipotesi non dimostrata:** Soloist conserva gli UID `fluidify-s2-…`. Il librespot incluso nel repository fa il contrario: in `set_next_tracks` riscrive come `q0`, `q1`… gli UID delle righe con `is_queued`, proprio il campo che Fluidify mette.
- **Se è falsa:** le righe tornano senza marchio e vengono scambiate per brani messi a mano. Con 3 brani il calcolo dà 5 invii e 15 voci in coda. Il Play dopo non può toglierle, quindi si torna al guasto del giro 4, peggiorato.
- **Sicurezza:** certa la conseguenza, ignoto il comportamento di Soloist.
- **Correzione:** dopo un invio accettato, se la testa della coda ha gli URI attesi nell'ordine giusto, considerarla confermata e memorizzare gli UID restituiti. Non rimandare mai una coda che contiene già la nostra sequenza. Aggiungere al simulatore la riscrittura degli UID.

### 4. MEDIA · I brani messi in coda a mano dal PC finiscono dopo tutta la lista, e possono sparire
`SoloistQueuePlan.kt:71`; `SoloistPlayer.kt:1108`

- **Ordine:** la nuova coda è `nostre righe + altre righe`. Con 30 brani, quello messo in coda dal PC suona dopo gli altri 29. La prova `previousSecondSelection…` fissa proprio quest'ordine.
- **Perdita:** con 80 righe nostre davanti, il brano è all'81° posto. Sul telefono la lettura completa della coda si fermava a 80. Se scegli un altro brano in quel momento, la fotografia non lo contiene e `set_queue` lo cancella.
- **Sicurezza:** alta sull'ordine, media sulla perdita.
- **Correzione:** mettere prima le righe `queue` non nostre e limitare le nostre a 80 meno quelle.

### 5. MEDIA · Un contesto vero che non parte non torna più a librespot
`SoloistPlayer.kt:283`; `SoloistLink.kt:465-468` e `:531-533`

- Gli 8 s ora valgono solo per le liste interne. Il controllo dei 30 s sul primo PCM viene tolto dopo il primo ascolto riuscito e non riparte.
- **Scenario:** Soloist suona già, scegli una playlist e lui resta `idle` o in `buffering`. Con `idle` il lettore va in pausa, con `buffering` resta il silenzio. Nel giro 4 si tornava a librespot.
- Il rapporto dice che i 30 s valgono per ogni nuova selezione, ma non è così.
- **Sicurezza:** alta sul codice, la frequenza è da vedere.
- **Correzione:** una scadenza di 30 s per ogni Play di contesto inviato.

### 6. MEDIA · Se Soloist si spegne mentre suona, la musica può restare ferma
`PlaybackService.kt:1841-1843`; `LibrespotPlayer.kt:444-451`; `SoloistEngine.kt:459` e `:925`

- Quando il processo finisce, `deviceId` diventa nullo prima del ritorno. Se Connect indica ancora Soloist, `active != device` lo tratta come un altro dispositivo e lascia la musica lì.
- **Scenario:** spegni Soloist, o la build scade, durante l'ascolto.
- **Sicurezza:** alta sul ramo, media sulla durata della finestra. Non lo presento come regressione: anche nel giro 4 quel ritorno restava muto.
- **Correzione:** ricordare l'ultimo ID di Soloist, come `newPlayer` fa già con `localDevice`.

### 7. MEDIA · Un salto durante il passaggio esclude Soloist fino al comando successivo
`PlaybackService.kt:183-187` e `:1221`

- Avanti nei primi 8 s segna il comando come rifiutato. L'avanzamento naturale non cambia `commandRevision`, quindi il resto della playlist resta su librespot, senza lossless.
- **Sicurezza:** alta. Il rapporto non lo dichiara.
- **Correzione:** tenere il rifiuto solo fino alla fine della pulizia.

### 8. MEDIO-BASSA · Una modifica della coda annulla la scadenza degli 8 s
`SoloistPlayer.kt:291`

- **Scenario:** la lista interna non parte e nel frattempo togli un brano. `commandRevision` cambia e il ritorno non avviene. Se Soloist aveva già suonato, resta silenzio col tasto su Pausa.
- La prova `aNewCommandRetiresTheOriginalDeadlineEvenWithoutAnotherPlay` considera giusto questo comportamento.
- **Correzione:** su una modifica aggiornare la revisione del tentativo, invece di lasciarlo scadere a vuoto.

## Dubbi da provare sul telefono

- **`set_queue`:** non è dimostrato che Soloist lo accetti con righe nuove. Se lo rifiuta, suona solo il brano scelto, poi silenzio o Autoplay. I tentativi finiscono comunque dopo 20 s.
- **Ripresa dopo una chiamata:** `tryResume` (`:764`) richiede `is_active=true`. Nei registri Soloist suona anche per minuti con `false`, e in quel caso la ripresa automatica viene abbandonata. C'era già nel giro 4.
- **Play dopo un trasferimento dal PC:** se Soloist non è attivo e manca una lista locale, parte `play(uri)` (`:776`). Si perdono posizione e coda del PC.
- **URI diverso:** se Soloist sostituisce il brano con un'altra edizione, la lista interna può tornare a librespot dopo 8 s anche se sta suonando.

## Ritocchi

- `retiredPlays` non scade mai. Un trasferimento dal PC dello stesso brano, anche ore dopo, può essere scambiato per un'eco. Basta una scadenza di circa 30 s.
- `spirc.rs:2002-2011`: un errore nel ripristinare «Ripeti» ora salta anche `notify()` del caricamento. Meglio registrarlo e continuare. Non ho trovato un caso reale.

## Altri controlli

- **Rust:** le opzioni seguono il permesso del caricamento. La lettura della coda non ha `unwrap` e passa da `guard_string`. Nessun problema serio.
- **Senza Soloist:** cambia solo il caricamento. Le opzioni arrivano in un'unica notifica e non toccano più la coda vecchia se il permesso è revocato. È un cambiamento giusto.
- **Registri:** nessun nuovo titolo o dato dell'account nella versione pubblicata. Il registro S2 completo resta nelle build di prova.

## Punti del giro 4

| Punto | Esito |
|---|---|
| Opus 1 · residui in coda | **a metà** (problemi 1, 2, 3) |
| Opus 2 · conferma troppo rigida | chiuso |
| Opus 3 · 8 s per ogni Play | chiuso, ma apre i problemi 1 e 5 |
| Opus 4 / Astra 7 · ripresa manuale | chiuso, con i dubbi sopra |
| Opus 5, 6, 8, 9 | chiusi |
| Opus 7 / Astra 9 · riscaldamento | chiuso nel codice, consumo da misurare |
| Astra 1 · pausa prima della conferma | chiuso |
| Astra 2 · salto durante la pulizia | chiuso, con l'effetto del problema 7 |
| Astra 3 · attivazione tardiva | chiuso, resta il limite dello stesso brano |
| Astra 4 · coda cambiata in attesa | **a metà** (problema 8) |
| Astra 5, 6, 8, 10 | chiusi |
| Opus 10, Astra 11–13 | fuori da questo ramo |

## Controlli sull'S25, in ordine di utilità

**Prima di iniziare, svuotare la coda dal PC.** I residui della build del giro 4 non hanno il marchio, sopravvivono al riavvio e falserebbero la prova.

1. Ricerca da 8 brani, brano 5: cercare `S2 queue confirmed` entro pochi secondi. Più righe `S2 set_queue` e `received` che cresce indicano il problema 3.
2. Avanti, brano 2, chiudere e riaprire l'app, Daily Mix, poi Avanti. Guardare la coda anche dal PC.
3. Album, «Aggiungi alla coda», Avanti, poi Daily Mix.
4. Brano messo in coda dal PC durante una ricerca: quando suona, e se resta dopo una nuova scelta.
5. S2 spento: ritorno a librespot da 0:00, con suono.
6. Chiamata mentre Soloist suona con `is_active:false`.
7. Spegnere Soloist durante l'ascolto.
8. Avanti nei primi 8 s, poi controllare se Soloist riprende al brano successivo.
9. Lista da oltre 80 brani, avanzamento naturale e Ripeti tutto.

## Per unirlo

Servono le correzioni 1, 2 e 3 con le relative prove nel simulatore. Le farei insieme alla 4 e alla 5, che toccano gli stessi punti. Dopo, una build per i controlli 1–5; 6, 7 e 8 possono seguire nel giro dopo.
