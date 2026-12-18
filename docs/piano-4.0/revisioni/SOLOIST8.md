# Revisione critica · Soloist, giro 8

Intervallo `cac76caf..363f959e`, letto il 17/12/2026. Ramo `t3/fluidify-rev-soloist8`. Nessun codice di prodotto è cambiato: ci sono solo questo rapporto e le prove.

## Giudizio

**Da non unire finché R1 è aperto.** D1 e D2 nel caso principale funzionano: la barra segue la musica e il brano toccato parte. Il nuovo Ripeti tutto sulle ricerche (D5) però lascia 78 righe nostre sul dispositivo, e nessuno le toglie quando il PC sceglie altro. È proprio la situazione del proprietario: Ripeti sempre acceso e PC come telecomando.

Le prove della revisione sono 15: 14 in `SoloistLostListPlayerTest` (nomi `revisione8_…`) e una in `SoloistPcmTest`. **Falliscono tutte e 15 su `363f959e`**: finché restano nel ramo la suite è rossa di proposito.

| # | Gravità | Rilievo | Novità del giro 8 |
|---|---|---|---|
| R1 | **bloccante** | Il PC sceglie una playlist, ma suonano i giri della nostra ricerca | sì con Ripeti; senza Ripeti c'era già |
| R2 | serio | I brani che solo il server conosce non hanno durata: barra ferma a zero e disattivata | sì |
| R3 | serio | Un brano tolto dalla playlist mentre suona Soloist torna alla riapertura | in parte |
| R4 | medio | Due Avanti veloci dopo un tocco corretto fanno passare a librespot | il caso era già possibile, l'eccezione nuova non lo copre |
| R5 | medio | Tocchi ravvicinati scambiati per «brano mancante» | sì |
| R6 | medio | Casuale: il tasto cambia e la coda no | sì dopo il passaggio da librespot |
| R7 | medio | Il PC sceglie una playlist con un brano in comune con la nostra: la coda mostrata è la nostra | non verificato sulla base |
| R8 | medio | Brano non disponibile: 8 s di silenzio anche quando Soloist ha già detto di no | limite dichiarato |
| R9 | minore | L'orologio della musica scambia una lettura in ritardo per una traccia nuova | sì |
| R10 | minore | Il casuale acceso dal PC si spegne con un Avanti o un tocco | no |
| R11 | minore | Ricerca di un brano solo con Ripeti e un brano a mano: la coda promette un brano che non arriva | limite dichiarato |
| R12 | minore | Nomi dei brani in memoria dopo l'uscita dall'account | sì |

## Rilievi

Percorsi: `P` = `soloist/src/main/java/dev/lelonio/square/playback/soloist/`. «Prova» vuol dire corsa e fallita; «ragionamento» vuol dire letto nel codice.

### R1 · Bloccante · La scelta del PC resta dietro ai giri della ricerca

- **Dove:** `P/SoloistPlayer.kt:614-617` (`plays`, `stillOurs`), `P/SoloistQueue.kt:128-133` (giri fino a 80 righe).
- **Scenario:** Ripeti tutto acceso, ricerca di 3 brani su Soloist. Dal PC si sceglie una playlist sul telefono. Il primo brano del PC parte. Dietro ci sono 78 righe `queue` nostre, che Spotify suona prima del contesto e che sopravvivono alle scelte (fatto accertato). Il secondo brano del PC non arriva: riparte la ricerca.
- **Perché:** la pulizia parte solo se il brano in testa è nella nostra lista o se avevamo dato noi un contesto. Con una ricerca `playedContext` è nullo, quindi nessuno controlla. Quando poi torna un brano nostro, `managed` è ancora vero e la lista si rifornisce a metà.
- **Prova:** `revisione8_iGiriDellaRicercaNonRestanoDavantiAllaPlaylistDelPc`: «78 righe della ricerca davanti alla playlist del PC». Stesso esito in `revisione8_laPlaylistDelPcNonDiventaLaNostraRicerca`, dove il primo brano del PC è anche nella ricerca. Senza Ripeti restano 2 righe (`revisione8_laRicercaNonRestaDavantiAllaPlaylistDelPc`).
- **Ragionamento:** che il rifornimento vada avanti senza fine. La prova arriva fino alle 78 righe in coda.
- **Correzione:** quando Soloist nomina un contesto che non è né il nostro né il brano dato come `linked`, la lista non è più nostra: `managed = false` e via le righe `fluidify-s2-`, senza toccare le altre.

### R2 · Serio · I brani aggiunti dal server non hanno durata

- **Dove:** `P/SoloistPlayer.kt:585` (`described`), `:713-722` (`adopt`), `:1115` (`appItemData`).
- **Scenario:** un Mix, 6–7 brani su 50 che solo Soloist ha. Quando ne suona uno, `player.duration` è `TIME_UNSET`. In `PlayerState.kt:315` diventa 0, e `PlaybackScrubber.kt:72` disattiva la barra. Widget e orologio ricevono 0. Per chi guarda è di nuovo D1.
- **Perché:** la durata sta solo in `MediaItemData`, ma `described` prende il `MediaItem`, che non la porta. `completeNames` poi salta gli elementi che hanno già un titolo, anche quando la durata è arrivata.
- **In più (ragionamento):** `adopt` copia contesto e ordine ma non `CONTEXT_LABEL`. Su quei brani sparisce la provenienza; se la coda si salva in quel momento, la perde tutta la coda. Mancano anche i collegamenti ad artista e album.
- **Prova:** `revisione8_ilBranoDelServerHaDurataEProvenienza`: attesi 200.000, trovato `TIME_UNSET`.
- **Correzione:** mettere `durationMs` nei metadati in `itemData`, completare anche chi non ha la durata, copiare l'etichetta.

### R3 · Serio · Il brano tolto dalla playlist torna

- **Dove:** `P/SoloistQueue.kt:594` e `:631`: si azzera `context` della coda, ma ogni riga tiene `CONTEXT_ORDERED = true`. `PlaybackService.saveTimeline` legge le righe.
- **Scenario:** playlist su Soloist, si toglie il terzo brano, si chiude e si riapre l'app (oppure si passa da librespot e si torna). La coda salvata dice ancora «playlist nel suo ordine», Soloist riceve il contesto, usa la propria lista e il brano tolto è di nuovo lì. Uguale per una riga spostata.
- **Dal PC (ragionamento):** stesso percorso, perché `adopt` conserva `ORDERED`. È il punto «canzoni tolte dal PC che tornano», chiuso solo finché l'app resta aperta.
- **Prova:** `revisione8_ilBranoToltoDallaPlaylistNonTornaRiaprendo`. Cade sul caso «tolto dall'app»; il caso «dal PC» è nella stessa prova ma non viene raggiunto.
- **Correzione:** quando il contesto cade, togliere `CONTEXT_ORDERED` dalle righe. In `adopt`, tenerlo solo se non manca nessun brano tolto a mano.

### R4 · Medio · Due Avanti veloci portano a librespot

- **Dove:** `P/SoloistPlayer.kt:768-777`, con `stepTo` azzerato a `:832`.
- **Scenario:** si tocca il brano 3, ci si corregge subito sull'1. Entro 30 s due Avanti veloci: 1 → 2 → 3. Il primo annuncio azzera `stepTo`, così quando arriva il 3 sembra il Play ritirato.
- **Effetto:** `leaving Soloist reason="a withdrawn Play came late"`, e si perde il lossless.
- **Prova:** `revisione8_dueAvantiVelociDopoUnToccoSbagliatoRestanoSuSoloist`.
- **Correzione:** contare gli Avanti ancora senza risposta, invece di ricordare un solo brano.

### R5 · Medio · Tocchi ravvicinati scambiati per un brano mancante

- **Dove:** `P/SoloistPlayer.kt:970-990` (`startedAnother`) e `:992`.
- **Scenario a:** si tocca A, parte, e meno di un secondo dopo si tocca B. Arriva la risposta a un `get_state` già chiesto: A, a 0,5 s. La posizione è «non oltre il tempo dal Play», quindi A passa per il primo brano della lista del server.
- **Scenario b:** Avanti e subito un tocco. L'annuncio del brano dell'Avanti arriva dopo il nuovo Play.
- **Effetto:** un secondo Play, quindi silenzio in più. Inoltre B resta in `engine.missing` fino alla chiusura dell'app: da lì suona sempre brano per brano e la cronologia non lo registra come playlist. `missing` si svuota solo all'uscita dall'account e non ha un limite, ma cresce di una voce per brano: è un ricordo sbagliato, non un problema di memoria.
- **Prova:** `revisione8_loStatoDelBranoAppenaPartitoNonFaRipartireIlSecondoTocco`, `revisione8_lAnnuncioDiUnAvantiNonVuolDireCheIlBranoToccatoManca`.
- **Correzione:** prima di decidere, chiedere lo stato e vedere lo stesso brano sbagliato due volte, già in silenzio. Scrivere in `missing` solo dopo, e cancellarlo se quel contesto poi lo suona.

### R6 · Medio · Il tasto del casuale cambia e la coda no

- **Dove:** `P/SoloistPlayer.kt:1641` (`applyShuffle`) e `PlaybackService.kt:1251-1252`.
- **Scenario a, non dichiarato:** playlist in casuale partita con librespot e passata a Soloist. Ora va brano per brano. Si spegne il casuale: il tasto si spegne, l'ordine resta mescolato. Prima del giro 8 il contesto passava comunque, e il comando aveva su che cosa agire.
- **Scenario b, limite dichiarato:** casuale acceso durante una ricerca. Il tasto si accende e l'ordine è lo stesso.
- **Prova:** `revisione8_spegnereIlCasualeDopoIlPassaggioRimetteLOrdine`, `revisione8_ilCasualeSuUnaRicercaFaQualcosa`.
- **Correzione:** per le liste dell'app mescolare qui (`shuffleRest` c'è già) e tenere l'ordine di partenza per rimetterlo. Se non si fa, il tasto non deve accendersi.

### R7 · Medio · La playlist del PC non si vede

- **Dove:** `P/SoloistPlayer.kt:660` (filtro di `report.order`) e `P/SoloistQueue.kt` (`listShown`).
- **Scenario:** suona la nostra playlist 1, 2, 3. Il PC sceglie una playlist sua che comincia dal 2. La lista si considera ancora nostra perché il brano c'è: si vede il 3, ma dopo viene il 40.
- **Prova:** `revisione8_laPlaylistDelPcSiVedeAncheSeIlBranoENellaNostra`.
- **Correzione:** la stessa di R1. Con un contesto altrui si mostra la finestra di Soloist.

### R8 · Medio · Otto secondi di silenzio su un brano non disponibile

- **Dove:** `P/SoloistPlayer.kt:488`. `SoloistEvent.Error` non è letto dal player.
- **Scenario:** il brano toccato non si può suonare. Parte il tentativo con la playlist, poi quello da solo, e si aspettano 8 s anche se Soloist ha risposto `playback_error`. La richiesta dice «senza silenzi lunghi».
- **Prova:** `revisione8_unErroreDiRiproduzioneNonSonoOttoSecondiDiSilenzio`. Il limite è dichiarato. Non è verificato che il Soloist vero risponda con un errore in questo caso.
- **Correzione:** un errore mentre si aspetta la partenza passa subito a librespot.

### R9 · Minore · Barra avanti di tutto il buffer

- **Dove:** `P/SoloistPcm.kt:292`, chiamato da `P/SoloistAudio.kt:220`, `:226` e `:303`.
- **Scenario:** thread principale e lettore della FIFO leggono la testina e poi la passano all'orologio, fuori dal suo blocco. Se la lettura più vecchia arriva per ultima sembra una traccia nuova: la posizione salta a tutto ciò che è stato scritto e ci resta fino al prossimo `flush`.
- **Effetto:** testi e luci in anticipo del buffer, circa 0,25 s o più. Prima del giro 8 lo scambio era innocuo. La finestra è di microsecondi: raro, ma dura per il resto del brano.
- **Prova:** in `SoloistPcmTest`, attesi 30.700, trovati 31.000. La prova chiama l'orologio nell'ordine sbagliato; non riproduce la corsa fra i due thread.
- **Correzione:** far dire a `SoloistOutput` quando crea una traccia, invece di dedurlo da un numero più basso.

### R10 · Minore · Un Avanti spegne il casuale del PC

- **Dove:** `P/SoloistPlayer.kt:389`: il Play porta `requestedShuffle`, che il PC non aggiorna.
- **Scenario:** il PC accende il casuale; un Avanti nei secondi dopo, prima che la coda sia confermata, manda un Play intero con casuale spento. Dal codice vale anche toccando una riga della coda, in qualunque momento.
- **Prova:** `revisione8_unAvantiNonSpegneIlCasualeDelPc`. C'era già prima del giro 8.
- **Correzione:** usare `shuffle`, cioè l'ultima parola di Soloist, quando non c'è una richiesta più recente dell'app.

### R11 · Minore · Un brano solo, Ripeti e un brano a mano

- **Dove:** `P/SoloistQueue.kt:124-131`, `P/SoloistPlayer.kt` (`syncLoop`).
- **Scenario:** ricerca di un brano solo, si aggiunge un brano a mano e si preme subito Avanti. Dopo quello suona la scelta automatica di Spotify. È fra i limiti dichiarati.
- **Prova:** `revisione8_unBranoSoloTornaDopoQuelloAMano`.
- **Correzione:** contare come giro anche un brano solo quando in testa c'è un brano a mano.

### R12 · Minore · Nomi dei brani dopo l'uscita dall'account

- **Dove:** `P/SoloistEngine.kt:194` e `:1616-1618`: si svuotano `holdsOurs` e `missing`, non `named` (fino a 300 voci, solo in memoria).
- **Prova:** ragionamento. **Correzione:** svuotare anche `named`.

## Protezioni tolte una alla volta

23 mutazioni previste; per ciascuna sono state corse le 129 prove dell'autore in `SoloistLostListPlayerTest`. Senza mutazioni: 129 su 129. Poi il codice è tornato identico (`git diff 363f959e` vuoto su `src/main`).

**Nessuna prova se ne accorge (6):**

| Protezione tolta | Che cosa resta scoperto |
|---|---|
| Rifornimento dei giri a metà | Una lista lunga potrebbe rifornirsi solo a coda vuota, e le prove resterebbero verdi |
| Contesto altrui non adottato | È la zona di R1 e R7 |
| Brano fuori contesto (`inContext`) | Un brano a mano del PC con la lista non mostrata |
| Finestra tagliata a 80 in `poll` | Righe del PC oltre le 80 durante una scrittura |
| Fotografia più vecchia della finestra WebSocket | Connect in ritardo |
| Brano successivo quando Soloist si ferma | Coperto solo il caso in cui parte un altro brano |

**Viste dalle prove (16):** riavvio dello stesso brano, silenzio sul brano sbagliato, tre letture uguali, `writtenOver`, Play ritirato, Ripeti del dispositivo, punto chiesto sulla barra, `holdsOurs`, posizione non detta, domanda a fine brano, attesa di un secondo, trascinamento fra i due tipi di riga, brano che finisce prima della coda, Avanti non verificato, ritorno a librespot, copia successiva in testa.

**Una senza risultato pulito:** togliendo il ricordo del brano mancante la corsa non è finita. Dal codice è un ciclo di Play, perché quel ricordo è anche l'unica cosa che impedisce di rimandare la stessa playlist. Conviene una guardia separata nella richiesta.

Non ho fatto mutazioni su `SoloistPcm`, `AudioOutput`, `PlayQueue` e Cerca.

## Il rapporto dell'autore e il finto Soloist

- «Ciò che il PC toglie resta tolto»: vero finché l'app resta aperta (R3).
- «Librespot ora lo dice: una riga spostata o tolta sì»: vero in `PlayQueue`, non quando la riga si toglie mentre suona Soloist (R3).
- «Barra ferma dopo circa un secondo»: sul telefono erano 8 s.
- I limiti dichiarati non parlano di R1, né del casuale spento dopo il passaggio da librespot.

`FixtureSoloist` segue i fatti accertati su `set_queue`, 80 righe, `position_sync` e coda che sopravvive. È però troppo gentile in cinque punti, e lì si nascondono i difetti:

1. Se non gli si dà una lista del server, prende per buona la nostra. Per questo R3 all'inizio passava.
2. Risponde al Play nello stesso istante: nessun evento vecchio può arrivare dopo (R5).
3. Nessuna prova fa scegliere una playlist al PC (R1, R7).
4. Dà i nomi di tutte le 80 righe. Sul telefono le finestre viste erano di 10: oltre la decima i brani nuovi potrebbero restare senza titolo.
5. Le sequenze casuali saltano apposta il casuale nelle ricerche.

## Cercato senza trovare difetti

Letto nel codice e nelle prove dell'autore, senza prove nuove mie.

- **Posizione:** buffering lungo, pausa e ripresa, cambio di uscita durante una scrittura, musica scartata senza focus, brano ripetuto, parola vecchia di due minuti.
- **Brano toccato:** il brano sbagliato non si sente; un Play rifiutato dalla rete passa subito a librespot.
- **Giri di Ripeti:** la coda non supera 78 righe nostre; duplicati e liste oltre 80 seguono la stessa strada. Ripeti spento a metà riscrive la coda.
- **`contextIsOrdered` in librespot:** aggiunte, rimozioni, spostamenti, ripristino e adozione lo aggiornano. Librespot non lo usa per altro: carica sempre con `asContext = false`.
- **D8:** la traccia non riparte in pausa. La lettura di `playing` fuori dal blocco è coperta dalla dissolvenza di `stop`, che mette in pausa dopo.
- **`SquareApplication`:** solo `onTerminate` annulla `appScope`, e Android non lo chiama sui telefoni. Stesso dispatcher di prima.
- **Registri:** conteggi, tipi e tempi; nessun titolo, identificativo, account o token nelle righe nuove.
- **Pressione lunga in Cerca:** le azioni sono le stesse della playlist, compresi gli aggiornamenti dei download.

## Non verificato

- **Tutto ciò che dipende dal Soloist vero:** quando arriva `playback_error`; se dopo un salto continua per un attimo la musica vecchia (la barra la conterebbe); se `get_queue` dà più di 10 nomi.
- **Brani sostituiti da Spotify nel Paese:** se Soloist annuncia un identificativo diverso da quello chiesto, il brano non è mai confermato e dopo 8 s si passa a librespot.
- **Playlist in casuale con Ripeti:** se Soloist rimescola a ogni giro, `adopt` mostrerebbe fino a 80 righe con doppioni e cambierebbe a ogni brano.
- **Coda che cambia sotto il dito:** rimozione e trascinamento usano gli indici. Se `adopt` arriva durante il gesto potrebbe essere toccata un'altra riga.
- Doze, consumo e AirPods.
- **Suite intere e variante senza Soloist:** non corse, come da mandato.

## Corse

| Corsa | Esito |
|---|---|
| `fluidify-rev-soloist8-1` | Non partita: `gradlew` ha righe CRLF. Le altre usano `bash gradlew.lf` |
| `…-comp` | `SoloistPcmTest`: 11 passate, 1 fallita (R9). Le prove dell'app compilano |
| `…-2` | Base e mutazioni 1–9; interrotta per tempo sulla mutazione 10 |
| `…-3` | Prima versione delle prove: 10 fallite su 12. Le due passate erano scritte male (R3, R4) e sono state corrette |
| `…-4` | Prove finali: **14 fallite su 14**. Mutazioni 11–23 |

Nelle corse `-2`, `-3` e `-4` il codice aveva gli interruttori delle mutazioni, spenti durante le prove della revisione. Dopo averli tolti non ho ripetuto la corsa. Da allora nelle prove è cambiato solo un commento.

## Ricontrollo

Ricontrollo di `git diff 9aac3396 a773a8e6` (da `a9de7dd4` a `a773a8e6`, 20 file, +1.773 −194), con lo stesso mandato. Ho portato il ramo a `9351f2aa` con un avanzamento veloce e ho lavorato da lì. Il codice di prodotto non è cambiato. In questo ricontrollo ho aggiunto solo prove: tre in `SoloistLostListPlayerTest` e una in `QueueDragTest`, tutte con il prefisso `ricontrollo8_`.

### Giudizio

**Si unisce** per la prova sul telefono. I dodici rilievi sono chiusi, R5 e R8 con un limite dichiarato. Le correzioni portano tre difetti nuovi, nessuno grave: li elenco sotto, il più serio è N1. I tre limiti aperti dichiarati dall'autore sono accettabili per la prova, se la scaletta li controlla (vedi sotto).

### Le prove della revisione

Le mie 15 prove sono identiche a `9aac3396`: le 14 `revisione8_*` e l'aiuto `pcChoosesDuringASearch`, confrontati testo per testo, più quella di `SoloistPcmTest`. In `SoloistPcmTest` è cambiata solo la prova dell'autore `another track of Android's…`, che ora annuncia la traccia con `onTrackMade()` come vuole R9. Corsa `rev-soloist8-ric-1`: **15 passate su 15**, mentre su `363f959e` fallivano tutte.

**Le prove cambiate dall'autore** non nascondono un difetto, con due avvertenze.

- **`asSent = true` su 16 prove più quella di `PlaybackServiceReviewTest`.** Senza, la playlist di Spotify ha un brano in più in fondo, `lost9999`, e quelle prove confrontano la lista esatta. Nessuna di loro riguarda il brano mancante, quindi la scelta è legittima. Però fra queste c'è anche `seededSelectionsAndInterruptions`: delle sequenze casuali, solo `seededGesturesOnADeviceWithAListOfItsOwn` vede la lista di Spotify.
- **L'attesa nelle sequenze casuali passa da 1,5 s a 3,5 s + 4 × ritardo**, fino a 5,1 s con risposte da 400 ms. È coerente con la regola dei 3 s di R5, ma da ora le sequenze non vedono più un silenzio dopo un tocco più corto di quella soglia. Se la regola dei 3 s cambia, l'attesa va riportata giù.

### I dodici rilievi

| # | Stato | Prova e nota |
|---|---|---|
| R1 | Chiuso | Tre prove `revisione8_` verdi. Vale se `playback_state` porta il contesto. Senza, si riconosce solo un brano non nostro. Il caso è coperto dalla prova dell'autore `aPlaylistChosenOnThePcIsSeenWithoutItsNameToo` |
| R2 | Chiuso | `revisione8_ilBranoDelServerHaDurataEProvenienza` verde. I brani non trovati dal catalogo non si chiedono più fino al Play successivo (`asked`), anche se la risposta era vuota perché si era offline. Il commento a `SoloistPlayer.kt:245` dice il contrario |
| R3 | Chiuso | `revisione8_ilBranoToltoDallaPlaylistNonTornaRiaprendo` verde, sia da qui sia dal PC |
| R4 | Chiuso | `revisione8_dueAvantiVelociDopoUnToccoSbagliatoRestanoSuSoloist` verde |
| R5 | Chiuso a metà | Le due prove sono verdi. Resta il caso ambiguo: il brano sbagliato è proprio quello che suonava, ed è ripartito da 0. Allora si tace per 3 s (`OLD_MS`) prima del secondo Play. Il caso tipico è una playlist ascoltata dal primo brano, poi un tocco su un brano che a Spotify manca. Il tasto si sente subito, la musica dopo circa 3 s più un Play |
| R6 | Chiuso | Due prove verdi. Casuale e Precedente come in librespot: il brano corrente va in testa e la storia passa nel resto mescolato. Il salvataggio passa dall'ordine di partenza. Ma vedi N3 |
| R7 | Chiuso | `revisione8_laPlaylistDelPcSiVedeAncheSeIlBranoENellaNostra` verde |
| R8 | Chiuso a metà | La prova è verde. Il passaggio immediato vale solo se il Soloist vero manda `playback_error`. Altrimenti restano gli 8 s, come dichiarato |
| R9 | Chiuso | La prova è verde. `onTrackMade` arriva da `SoloistOutput` quando crea la traccia, e la lettura della testina è sotto lo stesso lock (`heard()`). Non ho verificato sul telefono che ogni traccia nuova passi da lì: per esempio una ricreazione fuori da `write` |
| R10 | Chiuso | `revisione8_unAvantiNonSpegneIlCasualeDelPc` verde |
| R11 | Chiuso | `revisione8_unBranoSoloTornaDopoQuelloAMano` verde |
| R12 | Chiuso | `named` e `knownAs` si svuotano in `eraseSession`. Ho letto la prova dell'autore, non l'ho corsa |

### Difetti nuovi

| # | Gravità | In breve | Prova |
|---|---|---|---|
| N1 | Medio | Toccare una scelta di Spotify nella coda del PC manda un Play sbagliato | `ricontrollo8_unaSceltaDiSpotifyNellaCodaDelPcParteSubito`: **fallisce** |
| N2 | Minore | Il casuale non si spegne se la lista è arrivata mescolata senza ordine di partenza | `ricontrollo8_ilCasualeSiSpegneAncheSenzaOrdineDiPartenza`: **fallisce** |
| N3 | Minore | Durante un trascinamento, la stessa coda rifatta fa muovere la riga due volte | `QueueDragTest.ricontrollo8_laStessaCodaRifattaNonRaddoppiaLaMossa`: **fallisce** |

#### N1 · Medio · Una scelta di Spotify toccata nella coda del PC

- **Dove:** `SoloistPlayer.kt` `windowItems` (circa riga 1851) e `takeWindow` (1838).
- **Scenario:** il PC sceglie una playlist senza Ripeti. Dopo i suoi brani, Soloist mostra le scelte di Spotify (`autoplay`). Qui si tocca una di quelle righe. `windowItems` dà a tutte le righe che non sono «a mano» il contesto della playlist del PC con `CONTEXT_ORDERED`, scelte di Spotify comprese. Così `contextOf` restituisce la playlist e il Play parte con quel contesto, ma la playlist non ha il brano toccato.
- **Cosa succede:** Soloist riparte dal primo brano della playlist. L'app se ne accorge, aggiunge la coppia a `engine.missing` e manda un secondo Play riga per riga.
- **Prova:** escono due Play, `[spotify:playlist:pc, null]`. Il brano toccato arriva entro 1,5 s, perché in questo caso Soloist annuncia il brano sostituito.
- **Altri effetti:** la lista che nasce dal tocco contiene le scelte di Spotify come brani della playlist del PC, in ordine. È lo stesso difetto che `handover()` corregge (uno degli otto trovati dall'autore), ma qui per la strada di `takeWindow`.
- **Smart Shuffle:** `takeWindow` vale anche lì, perché la condizione è `!queue.shownInApp` e non `queue.theirs`. Le raccomandazioni diventerebbero brani «in ordine» della playlist. Non l'ho provato: la fixture non sa fare Smart Shuffle.
- **Correzione:** in `windowItems`, contesto e `ORDERED` solo alle righe con fonte `context`. Le altre senza contesto, come le righe «a mano».

#### N2 · Minore · Il casuale non si spegne

- **Dove:** `SoloistPlayer.kt` `shuffleHere` (circa riga 2075) e `SoloistQueue.shuffle(false)`.
- **Scenario:** una lista dell'app arriva qui già mescolata ma senza ordine di partenza, cioè `stageHandover(…, shuffled = true, original = null)`. Si preme il tasto del casuale per spegnerlo. `shuffle(false)` restituisce null e il tasto resta acceso: il casuale non si spegne più.
- **Prova:** `il tasto del casuale resta acceso`.
- **Quanto è probabile:** il caso è raro. Librespot mescola sempre con `PlayQueue`, quindi `shuffleOrder` c'è. Ma è il comportamento scritto nel commento, e chi ascolta resta con un tasto morto.
- **Correzione:** senza ordine da rimettere, spegnere il casuale e lasciare l'ordine com'è.

#### N3 · Minore · Una mossa doppia nel trascinamento

- **Dove:** `PlayerPanel.kt` `QueueDrag.follow`/`by` e `keys = remember(queue)`.
- **Scenario:** dopo una mossa, `QueueDrag` aspetta un'altra lista (`rows === moved`). Ma arriva una lista diversa con le stesse chiavi, prima di quella spostata. Basta un titolo o una copertina completati: è proprio quello che R2 ora fa in modo asincrono, e `QueueEntry` porta titolo e copertina. Allora `follow` cancella `moved` e il primo evento del dito chiede di nuovo la stessa mossa, con lo stesso `at` e tutto lo spostamento. La riga si muove di una posizione in più.
- **Prova:** si chiede `(1, 2)` una seconda volta.
- **Correzione:** confrontare le chiavi per contenuto (`rows == moved`), oppure aggiornare `at` e `offset` già quando la mossa parte, come faceva il codice di prima.

### Cercato senza trovare

- **«Scelta altrui» presa per errore:** un Avanti subito dopo il tocco (300 ms e 1,5 s), con un Soloist che chiama il contesto a modo suo (`spotify:internal:…`) e risposte puntuali o in ritardo di 400 ms, su playlist e su ricerca. Il primo stato dopo la partenza arriva sempre sul brano toccato e fissa `saidContext`. La lista resta nostra in tutti gli 8 casi: `ricontrollo8_unAvantiSubitoDopoIlToccoNonLasciaLaNostraLista` verde. Il rischio resta in teoria, se il primo `playback_state` dopo la partenza arrivasse già sul secondo brano. Allora `isTheirs` darebbe «altrui» a una lista nostra, perché il brano è nella lista e non è una scelta di Spotify.
- **I casi normali di R1:** autoplay dopo la fine (le stazioni hanno lo stesso identificativo finale), brani a mano dal PC (il contesto resta il nostro), `linked`, notizie in ritardo (`formerContext`). Coperti dalle prove dell'autore, e nel codice non ho trovato strade diverse.
- **La guardia contro il giro di Play:** `rowByRow` si consuma nello stesso `send` che manda il secondo Play. Non ho trovato un percorso in cui resti accesa e tolga il contesto al tocco successivo.
- **Il trascinamento per chiave**, a parte N3: una riga tolta dal PC ferma il gesto, una canzone finita o aggiunta davanti non sposta un'altra riga. Due copie dello stesso brano passate l'una sull'altra si scambiano le chiavi (`#0`/`#1`), come diceva già il commento: limite noto.
- **Il salvataggio in casuale:** `saveTimeline` scrive i brani nell'ordine di partenza, la permutazione e l'indice nell'ordine di ascolto, come con librespot. È coerente.

### I limiti dichiarati

- **Il PC che sceglie la stessa playlist che suona qui:** accettabile. Suona la stessa musica, cambia solo chi riempie la coda.
- **Fino a 3 s di silenzio nel caso ambiguo:** accettabile per la prova, ma va misurato. La scaletta lo nomina per il brano non disponibile, non per questo caso. Aggiungere: playlist dal primo brano, poi un tocco su un brano tolto dalla playlist su Spotify. Annotare il silenzio e se compare `another song than the one asked started`.
- **L'indice fra pannello e servizio durante il trascinamento:** accettabile, è una finestra di millisecondi. N3 è più probabile e sta dalla parte del pannello.

### Il finto Soloist più severo

Credibile, e severo dove serve: nomi solo per 10 righe, il PC che sceglie senza toccare casuale e Ripeti, risposte in ritardo ma in ordine. Due punti restano gentili.

- **La lista di Spotify ha sempre un brano in più, alla fine.** Non manca mai un brano in mezzo e non cambia mai l'ordine. I casi difficili (brano mancante, Mix rifatto) restano affidati a `catalog`, scritto a mano prova per prova.
- **`playback_state` arriva solo quando lo si chiede.** Tutta la logica di «altrui» dipende da quando arriva il primo stato. Un Soloist che lo manda da sé, o in ritardo rispetto a `track_changed`, non è simulato. È il punto da guardare nel registro del telefono: vedi Cercato senza trovare, primo punto.

### Non verificato

- **Gli otto difetti trovati dall'autore:** ho letto le correzioni, ma non ho tolto le protezioni una alla volta per vedere cadere le prove.
- **Le sei protezioni non viste nel giro di prima:** stesso discorso, la tabella è dell'autore.
- **Smart Shuffle con `takeWindow`:** vedi N1.
- **R9 sul telefono:** vedi la tabella dei rilievi.
- **Il PC che spegne Ripeti dopo la pulizia:** mentre `loopsAfter` aspetta, `repeated("off")` viene ignorato e poi `loopAgain` riaccende Ripeti. Una scelta esplicita del PC, fatta in quei pochi secondi, va persa. L'ho solo letto.

### Corse del ricontrollo

| Corsa | Esito |
|---|---|
| `rev-soloist8-ric-1` | 15 prove della revisione: **15 passate**. Ricontrollo: 4 prove, **3 fallite come previsto** (N1, N2, N3), 1 passata. `QueueDragTest` dell'autore: 4 passate. `SoloistPcmTest`: 12 su 12 |
| `rev-soloist8-ric-2` | `SoloistLostListPlayerTest` intera più `PlaybackServiceReviewTest`, sequenze casuali comprese: **239 passate su 241**. Le 2 cadute sono N1 e N2. Tutte le prove dell'autore sono verdi su `9351f2aa` più le mie prove |

Nessuna corsa ha eseguito il binario di Soloist. `native/`, `engine/`, le impostazioni e AirPods non sono stati toccati, e il codice di prodotto non è cambiato: `git diff 9351f2aa -- '*/src/main'` è vuoto.

## Ricontrollo N1–N3

Ho controllato `git diff 8548dad5 2a56b12b` e portato il ramo a `2a56b12b` con un avanzamento veloce. Ho aggiunto due prove, nella sezione `RICONTROLLO N1–N3` di `SoloistLostListPlayerTest`.

**N2 e N3 sono chiusi. N1 è chiuso a metà.** Nessuno dei casi rimasti blocca la prova sul telefono.

| # | Stato | Prova |
|---|---|---|
| N1 | Chiuso a metà | `ricontrollo8_unaSceltaDiSpotifyNellaCodaDelPcParteSubito` ora passa. Falliscono due casi vicini, sotto |
| N2 | Chiuso | `ricontrollo8_ilCasualeSiSpegneAncheSenzaOrdineDiPartenza` passa: il tasto si spegne e l'ordine resta com'è |
| N3 | Chiuso | `ricontrollo8_laStessaCodaRifattaNonRaddoppiaLaMossa` passa |

**La mia prova cambiata, `revisione8_spegnereIlCasualeDopoIlPassaggioRimetteLOrdine`.** Il cambio è legittimo. La prova vuole che, spento il casuale, torni l'ordine di partenza, e quell'ordine non si può ricostruire se nessuno lo passa. `PlaybackService` lo passa sempre con `queue.shuffleOrder`, perché librespot mescola solo con `PlayQueue`. Senza quell'ordine la prova passava solo grazie a N2. Ho riletto anche la condizione della prova: cade solo se il tasto è spento e l'ordine è ancora mescolato. Con l'ordine passato, quindi, controlla davvero il ritorno.

**N1: cosa resta aperto.** `windowItems` riconosce le scelte di Spotify solo dalla fonte della riga, e la fonte c'è solo per le righe ancora da suonare. Le righe già suonate e quella che suona hanno fonte nulla in `SoloistQueue.window()`, salvo i brani a mano. Così ricevono il contesto e l'ordine della playlist.

- **N1b, medio-minore.** La playlist del PC è finita e ha suonato qualche scelta di Spotify. Si torna indietro di due o più righe nella coda e se ne tocca una: escono di nuovo due Play, `[spotify:playlist:pc, null]`, e la coppia finisce in `missing`. La prova `ricontrollo8_unaSceltaDiSpotifyGiaSuonataParteSubito` **fallisce**. Le stesse righe vanno anche nella coda salvata (`handover()`) come brani della playlist del PC, in ordine.
- **N1c, minore.** Smart Shuffle che segna la raccomandazione solo con `metadata.provider`, come prevede `SoloistContexts.recommended`. Il nuovo filtro guarda solo `source`, quindi la raccomandazione prende il contesto e il Play esce con `spotify:playlist:mix` per un brano che la playlist non ha. Poi arriva il secondo Play, riga per riga. La prova `ricontrollo8_unaRaccomandazioneSegnataDalProviderNonHaIlContesto` **fallisce** con `[spotify:playlist:mix, null]`.
- **Correzione in una riga:** in `windowItems` decidere con quello che la coda già ricorda, cioè `queue.chosenBySpotify(uri)` per le scelte di Spotify e `queue.isRecommended(uri)` per Smart Shuffle, invece della fonte della riga. Il ricordo vale anche per le righe già suonate e per il brano che suona.

**Gli altri casi che mi hai chiesto di cercare:**
- **Fonte sconosciuta:** riceve il contesto. È giusto per `context` e sbagliato nei due casi sopra.
- **La riga che sta suonando:** toccarla non passa da `takeWindow`, perché `target == here`.
- **Brani a mano in mezzo:** non danno il contesto e non entrano nel suo calcolo (`PLAY_NEXT`). Se si tocca un brano a mano, la lista va riga per riga, senza contesto. È accettabile.
- **N3, una nota:** con il confronto per contenuto, una mossa rifiutata e una coda riemessa uguale lasciano il dito fermo fino al rilascio. Lo stesso succede se si trascina un brano oltre una sua copia, perché le chiavi restano le stesse. Il gesto si blocca, ma nessuna riga va al posto sbagliato. È un limite minore, l'ho solo letto.

Corsa `rev-soloist8-ric-3` (su `2a56b12b` più le due prove nuove), con le prove `revisione8_*`, `ricontrollo8_*` e `QueueDragTest`: 24 prove, 22 passate. Le 2 cadute sono N1b e N1c.

## Corse finali

Le corse sono su `origin/t3/fluidify-4` a `7d35b386`, da un worktree pulito di quel commit: sottomodulo `engine` a `2f13ea06`, più `local.properties` e `gradlew.lf` fuori dal controllo di versione. Gradle è passato da `gradle-slots` con `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`, `-Pkotlin.daemon.jvmargs=-Xmx4096m`, `--max-workers=2` e `--continue`. I task sono `:app:testDebugUnitTest :soloist:testDebugUnitTest :core:testDebugUnitTest :wear:testDebugUnitTest :wear-protocol:test`.

| Corsa | Prove | app · soloist · core · wear · wear-protocol | Durata |
|---|---|---|---|
| `rev-soloist8-fin-con`, `-Pfluidify.soloist=true` | **3.984 su 3.986**, nessuna saltata | 3.332 · 289 · 64 · 204 · 97 | 28 min 28 s (prove: 24 min 21 s) |
| `rev-soloist8-fin-senza2`, `-Pfluidify.soloist=false` | **3.984 su 3.986**, nessuna saltata | 3.332 · 289 · 64 · 204 · 97 | 20 min 2 s (prove: 20 min 8 s, sommate per classe) |
| `cargo test --lib` in `native/` | **76 su 76** | — | 18,55 s di prove, 4 min 3 s compilazione compresa |
| `python3 tests/test_soloist_contracts.py` | **5 su 5** | — | 0,01 s |

**Le cadute.** In tutte e due le corse cadono 2 prove, e sono sempre le stesse:
- `ProblemReportsUiTest.problemReportOpensFromItsRowAndOffersLocalZipPreparation`, perché il nodo `fluid-feedback:file` non è abilitato;
- `ArtworkColorTest.uncachedTrackKeepsThePreviousSeedAndPaletteUntilItsCoverArrives`, che scade dopo 5000 ms.

Ripetute da sole passano tutte e due, con e senza Soloist (`rev-soloist8-fin-instabili-true` e `-false`, 1 min 51 s e 1 min 6 s). Non ci sono altre cadute. Le prove del morph e di AirPods 8 sono verdi in tutte e due le corse.

**Note sulle corse:**
- Con e senza Soloist il numero di prove è lo stesso. Il parametro cambia solo cosa entra nell'APK (runtime e `play-services-code-scanner`), non le prove.
- La differenza con la corsa dell'autore, 3.982, sono le 4 prove del mio ricontrollo, entrate con `8548dad5`.
- La prima corsa senza Soloist è stata interrotta da un riavvio della VM. L'ho ripetuta da capo, dopo aver cancellato i risultati vecchi.
- Il binario di Soloist non è stato eseguito: le corse fanno solo prove JVM, Robolectric e Rust.

## Ultimo sguardo: N1b e N1c (`87c023e7`)

**La correzione regge.** Ho letto solo `git diff 2a56b12b 87c023e7`, senza nuove corse. `windowItems` ora decide dal brano (`chosenBySpotify`, `isRecommended`), quindi vale anche per le righe già suonate e per i segni messi solo in `provider`. Tre casi la aggirano, tutti minori, e nessuno fa partire un brano sbagliato:
- **Un brano scelto da Spotify che è anche nella playlist del PC.** La riga della playlist perde il contesto. Toccata, va riga per riga sul brano giusto, e la coda salvata non ha più il contesto.
- **Gli insiemi svuotati da `setItems`.** Succede anche in `takeWindow`, e un player nuovo parte con gli insiemi vuoti. In quei casi le scelte di Spotify già suonate, se il dispositivo le tiene ancora nella storia, tornano ad avere il contesto. È il vecchio N1b, ma solo in un caso teorico.
- **`handover()` filtra ancora per `source == "autoplay"`.** Una scelta di Spotify già suonata resta così nella coda salvata, ma ora senza contesto, e quindi `contextOf` toglie il contesto a tutta la lista: librespot e la riapertura vanno riga per riga, sui brani giusti. Correzione in una riga: filtrare anche lì con `queue.chosenBySpotify(uri)`.
