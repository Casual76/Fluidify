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
