# Seconda revisione Riproduzione, parte B (`13ac933c`)

## Giudizio: da correggere prima di unire

Bloccano l'unione **C-1, C-2 e C-3**: sono tre correzioni piccole. 11 punti su 15 sono chiusi.

Ho solo letto il codice: niente Gradle, niente Rust compilato, niente telefono. I testi delle prove da aggiungere, non eseguite, sono nella [copia del rapporto](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-RIPRODUZIONE-B2.md).

## Bloccano l'unione

**C-1 · alta · Con Soloist il volume delle cuffie salta ancora in alto** · `SoloistAudio.kt:500` e `:536`
- **Passi:** Soloist davanti, altoparlante a 13 su 15. Pausa, infili cuffie col filo o USB-C che stanno a 4, Play.
- **Che cosa si sente:** le cuffie vanno a 13.
- **Causa:** è lo stesso difetto di B-2, corretto solo per l'integrato.
  - Il ponte di Soloist non ascolta i cambi di uscita, quindi Soloist resta all'87%.
  - A ogni Play dopo una pausa e a ogni cambio di brano l'app gli chiede lo stato. Il volume nella risposta viene preso per una richiesta di un altro dispositivo.
  - Il limite di due passi non protegge: la risposta al Play arriva prima che il suono riparta.
- **Il rapporto dell'autore:** alle righe 166-167 segna «Uguale» anche per Soloist, e non è così. Il difetto c'era già prima.
- **Rimedio:** ignorare il volume dentro `playback_state`, e ridire a Soloist il volume quando cambia l'uscita.
- **Certezza:** certo dal codice, se il Soloist vero mette `volume` nello stato, come dice la sua documentazione. Col Bluetooth dipende da Android.

**C-2 · medio-alta · I download a riposo non ripartono con l'app dietro, e sparisce «Riprova»** · `DownloadQueue.kt:156-163`, `DownloadService.kt:247`
- **Passi:** playlist da scaricare con una rete cattiva, finché la coda riposa. Poi musica accesa, schermo spento, cambio di rete.
- **Che cosa si vede:** la playlist resta «in corso» senza che nessuno lavori, senza notifica e senza «Riprova». Dura finché l'app non riparte da zero o non si scarica altro.
- **Causa:** l'app prima cancella i fallimenti, poi avvia il servizio. Da Android 12 quell'avvio da dietro è vietato, e l'errore viene ingoiato.
- **Rimedio:** cancellare i fallimenti solo quando la coda parte davvero, e riprovare quando l'app torna davanti.
- **Certezza:** certo dal codice e dalle regole di Android. La prova dell'autore non lo vede, perché il suo riavvio riesce sempre.

**C-3 · media · Lista tutta non disponibile con Ripeti tutto: giro senza fine** · `spirc.rs:1354`, `state/tracks.rs:292` e `:399`
- **Passi:** integrato, Ripeti tutto acceso. Tocchi un brano singolo non disponibile, o una playlist tutta esplicita con il filtro acceso.
- **Che cosa si vede:** il cerchio gira per sempre e la pausa non lo ferma. Partono fino a 10 richieste al secondo verso Spotify.
- **Causa:** i brani rifiutati non vengono segnati nella lista di partenza, quindi la coda si riempie di nuovo con gli stessi. Prima ogni brano costava circa 6 secondi; con B-5 il giro è diventato veloce.
- **Rimedio:** segnarli anche nella lista di partenza.
- **Certezza:** certo dal codice, raro.

## Possono aspettare

| Id | Gravità | Che cosa succede | Dove | Rimedio | Certezza |
|---|---|---|---|---|---|
| **C-4** | media | **B-4 è solo rimandato.** Il telefono suona da un file senza sessione e un PC comincia. Tornata la rete, a fine brano il telefono carica il successivo e il PC si ferma | `LibrespotPlayer.kt:2820`, `load_queue_owned` | Se l'avanzamento è automatico e un altro suona, lasciargli la musica | certo |
| **C-5** | media | **Chi vuole la musica qui non la ottiene.** PC in pausa ma ancora «attivo», brano toccato sul telefono, rete dopo più di un minuto: il brano viene fermato. Nemmeno Play lo riprende | `engine.rs:788`, `loadAgain` | Cedere solo a chi sta suonando | certo; dipende da quanto Spotify tiene attivo il PC |
| **C-6** | media | **B-1 resta aperto con l'autoplay.** Il brano scelto da Spotify dopo l'ultimo non è nella coda dell'app. Se non si carica, cerchio senza fine | `LibrespotPlayer.kt:3036` e `:3284` | Trattarlo come un caricamento fallito | certo, raro |
| **C-7** | bassa | Un brano tolto dal catalogo sembra preso per un errore di rete: riprove inutili, e nei download un quarto d'ora a ogni cambio di rete | `spclient.rs:643-656` | Leggere il 404 nella risposta | probabile |
| **C-8** | bassa | Un comando del PC in viaggio mentre infili le cuffie vale per le cuffie | `outputChanged` | Limite di due passi anche al cambio di uscita | rarissimo |
| **C-9** | bassa | Con un'uscita fissa (HDMI) su un telefono normale il PC non cambia niente | `ConnectPhoneVolume.kt:45` | Lasciare lì il volume interno | probabile |
| **C-10** | minima | La conferma dell'account è contata un istante prima che il quadro sia salvato | `engine.rs:1621` | Scambiare due righe | certo, quasi impossibile |

## I quindici punti

| Punto | Esito |
|---|---|
| B-1 | Chiuso per i brani della coda; resta l'autoplay (C-6) |
| B-2 | Chiuso per l'integrato; **aperto con Soloist** (C-1) |
| B-3 | L'attesa cresce e la coda si ferma; **non riparte con l'app dietro** (C-2) |
| B-4 | Chiuso per il brano che aspettava; rimandato per il telefono che suona (C-4) |
| B-5 | Chiuso; restano la lista intera (C-3) e il brano tolto dal catalogo (C-7) |
| B-6, B-7, B-8, B-9, B-10, B-11, B-12 | Chiusi |
| B-13 | Chiuso per gli apparecchi a volume fisso; vedi C-9 |
| B-14, B-15 | Chiusi |

## Dove finisce ogni errore del motore

| Errore | Riprove del motore | Poi |
|---|---|---|
| Rete, risposta mancante, server giù | 3, in circa 6 s | L'app prova due volte per brano, ne salta uno solo, poi aspetta |
| Chiave negata, anche senza Premium | Nessuna in più | Come sopra: **il giro si ferma** |
| Filtro espliciti, durata nulla, paese, nessun file | Nessuna | Si salta subito; a fine lista ci si ferma, tranne con Ripeti tutto (C-3) |
| Offline scelto a mano | Nessuna | Stop |
| Sessione caduta mentre si chiede la chiave | Come la rete | Aspetta |

Un brano già cominciato non viene mai saltato per la rete o per la chiave.

## Le prove

- **Le 5 cadute su 47 non sono un problema.** Nessuna riguarda i punti B, una è stata rifatta, e il rapporto lo dichiara.
- **Cadrebbero se il difetto tornasse:** quelle di B-1, B-2 (integrato), B-7, B-8, B-11, B-12, B-14, B-15, e l'attesa crescente di B-3.
- **Non proteggono abbastanza:**
  - B-3: il riavvio finto riesce sempre.
  - B-4: la prova si ferma prima della fine del brano.
  - B-5: un brano solo, mai una lista intera.
  - B-6: prova la funzione, non il cursore che la chiama.
  - Nessuna prova cambia uscita con Soloist.

## Che cosa ho provato a rompere senza riuscirci

- **Volume, integrato:** primo Play, ricollegamento, tasti in fretta, uscita staccata, Non disturbare, telefono non attivo, app riavviata. Si muove solo per un comando di un altro dispositivo, e dal PC funziona ancora.
- **Livello interno:** notifica e timer insieme, motore riavviato a metà. Torna sempre al valore di partenza.
- **Brano successivo:** precaricamento fallito, dissolvenza, Avanti nello stesso istante, coda cambiata, due brani di fila non caricati.
- **Fine del brano:** barra alla fine, ritorno indietro, pausa negli ultimi secondi, brano più corto della dissolvenza, Ripeti uno cambiato a metà, due copie di fila.
- **Attesa:** un caricamento vecchio che ferma la musica nuova. Chi sceglie copre 60 secondi, l'attesa ne dura al massimo 35.
- **Ascolti:** più riprove, pausa e Play, brano scelto da capo, cambio di lettore, Ripeti uno. Nessuno perso o doppio.
- **Download:** indice della versione precedente, processo riavviato, rete che va e viene, «Riprova», «Annulla», cambio account. Nessun file completo senza esserlo.
- **Primo uso:** brano toccato prima del motore, motore che non parte.
- **Rust:** nessun `unwrap` o `panic` raggiungibile nel codice nuovo, nessun blocco incrociato, firme JNI allineate.
- **`native/vendor/README.md`:** dice il vero su tutto ciò che va in produzione. Mancano solo i metodi di prova nuovi.
- **Orologio:** volume come prima. Il limite di un'ora non c'è, ma dopo 2 minuti senza musica il servizio chiede di fermarsi.
- **Paese dell'account in ritardo dopo un ricollegamento** (farebbe saltare i brani): di norma arriva in tempo, ma il codice non lo garantisce.

## Da provare per primo sul telefono

1. **C-1, con cautela:** Soloist, altoparlante alto, pausa, cuffie USB-C basse, Play. Il cursore non deve muoversi.
2. **C-2:** download fermi, musica accesa, schermo spento, cambio di rete.

---

**Verifica dell'orchestratore (22/12, 04:5x):** C-1, C-2 e C-3 ricontrollati nel codice e confermati. Tutto rimandato all'autore.
