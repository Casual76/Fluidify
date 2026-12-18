# Galaxy S25 · Giro 8 del 18 dicembre 2026

**Il cambio di playlist dal PC e i due tocchi nel Daily Mix hanno scelto i brani giusti.** Al primo avvio della ricerca Soloist ha rifiutato il Play con un 404. Durante una risalita della coda il lettore è rimasto a metà chiusura. Sono i due problemi principali emersi sul telefono.

Il turno del [copione del 18 dicembre](PROVE-18-12.md) è stato anticipato dall'engine. Alessio ha dato il pronto, ha scelto la playlist dal PC, ha toccato la notifica AirPods e ha guardato i passaggi grafici. Operatore unico GPT-6.3 Astra. Controllo iniziale alle 14:56:25, «S25 libero» alle **15:30:43 CET**. Prove sospese al 19% e turno chiuso su indicazione dell'engine. Nessun altro accesso dopo il controllo finale.

Aggiornata solo `dev.pampa.fluidify.e4` utente 0, in posto, alle 14:56:59. Build debug `3736bd83`, versione 2.1.0-beta.7 (31), SHA-256 installato `3311e2ad6a90493ad65a5a4e0732329085bdd0b1330cf3ceee1ffc7b993162d4`. Streaming del pannello T3 chiuso e verificato a zero prima dei passi audio. Su richiesta esplicita di Alessio, comandi e lettura della copia E4 via ADB diretto. Nessuna fotografia di Home, tendina o notifiche.

## 1 · Ripeti, ricerca e scelta dal PC

**OK per il passaggio dal PC, KO per il primo Play.** Il filtro Brani della ricerca usata ha restituito 18 risultati. Il caso esatto di tre brani resta da provare.

- Prima del primo Play la pagina Dispositivi mostrava «Questo dispositivo» per E4, senza un'altra destinazione indicata come attiva. E4 era in pausa, nessuna traccia in riproduzione, AirPods su A2DP e Ripeti tutto attivato. Alle 15:02:24 Soloist ha risposto `Play refused, 404`. Il brano è partito con librespot. Le due sessioni multimediali segnalavano entrambe PLAYING. La sola traccia audio avviata era dell'UID E4. Ho avvisato Alessio prima di aver identificato l'UID, poi ho precisato che la copia personale non emetteva audio. Non è stata aperta né fermata.
- Al passaggio naturale al secondo brano, Soloist è tornato attivo nella copia di prova. Alle 15:04:22 ha confermato 78 righe di coda della ricerca con Ripeti. Il pannello Dispositivi indicava «Galaxy S25 · Soloist (Fluidify prova)» come destinazione attiva.
- Alle 15:05:44 Alessio ha scelto una playlist dal PC. Registrato `somebody else's choice plays, the list here is let go`. Alle 15:05:46 la conferma riporta zero righe della vecchia lista. Il lettore mostra FLAC. Il primo brano, «Dumb Blonde», passa da solo a «Congratulations» alle 15:08:23 e poi a «Without You» alle 15:11:06. Sono i due successivi mostrati dalla coda. Stesso contesto `playlist #47`, identificativi locali `#46 → #53 → #57`. Nessuna uscita da Soloist durante il cambio.

**Difetto osservato nella coda.** Dopo due scorrimenti verso il fondo, trascinamento verso il basso da (510, 505) a (510, 1165) in 150 ms. Il lettore si ferma traslucido sopra Cerca. Resta così almeno dalle 15:06:41 alle 15:06:58, con tempo e testo che continuano ad avanzare. Il primo Indietro chiude solo Coda, lasciando la copertina a metà. Il secondo chiude il lettore. Alla riapertura dal mini player il lettore torna intero. Prove locali 13–19, in particolare `16-coda-bloccata.png`. Da verificare se il trascinamento residuo dopo un lancio arriva a [PlayerCollapseDrag.kt](../../app/src/main/java/dev/lelonio/square/ui/player/PlayerCollapseDrag.kt#L69) senza un successivo rilascio. Causa non ancora dimostrata.

## 2 e 8 · Posizione, testo e pausa

**OK per le operazioni eseguite.** Con Testo aperto la barra del primo brano arriva a 2:32 di 2:39 e riparte a 0:04 sul successivo. Su «Congratulations» pausa alle 15:08:53, posizione di E4 29.644 ms. Alle 15:09:56 la posizione è ancora 29.644 ms e le tracce E4 avviate sono zero. Ripresa confermata a 29.648 ms. Toccando la barra, Soloist conferma la nuova posizione a 103.798 ms. Testo e barra avanzano fino a 2:23 di 2:28 prima del cambio naturale. Il brano osservato con pausa e salto dura 2:28. La chiusura e riapertura del processo a fine brano non è stata provata.

Dopo la pausa delle 15:14:59 e l'uscita del processo Soloist per inattività alle 15:25:13, non risultano tracce E4 avviate al controllo delle 15:27:27. Il problema della traccia rimasta attiva del giro 7 non si è riprodotto.

## 3 · Daily Mix 1

**OK per selezione e successione.** Due tocchi distinti su «maybe tomorrow», indice 24 su 50. Entrambe le volte parte `#101` in `playlist #127`, un solo Play per tocco. Dalla richiesta registrata da E4 allo stato playing passano rispettivamente **677 e 397 ms**. Questi tempi misurano il software. Il silenzio effettivo alle cuffie non è stato misurato con un microfono.

Due volte compare `the device's list differs rows=55/80 unknown=6`. La pagina iniziale proponeva «In My Bed» e poi «Stay Beautiful». La coda effettiva mostrava «In My Bed» e poi «Devil Doesn’t Bargain». Due Avanti hanno fatto partire proprio questi ultimi due brani, `#102` e `#106`. Le immagini 32–40 documentano l'ordine.

## 5 · AirPods

**Tre aperture riuscite.** Inizialmente E4 mostrava «Arrestato». Alessio ha autorizzato la riattivazione temporanea, con ripristino dello stop. La pagina è passata a «Collegate» e la diagnostica riportava `SUBSCRIBED` e `active=true`. Riportava anche `failure=AUDIO_MOVED_OTHER_DEVICE` con A2DP ancora presente. Da chiarire se fosse rimasto l'ultimo errore. La prima riga di Diagnostica parte a y=425 px e quella di Collega AirPods a y=393 px. Entrambe risultano leggibili sotto il bordo della testata, prima stimato a y≈385 px. Catture 41–44.

La lettura automatica della posizione della notifica non ha raggiunto lo stato di quiete. Nessun tocco a coordinate ipotizzate. Alessio ha toccato il corpo della notifica e ha confermato la dicitura «Collegate».

| Prima del tocco | Esito |
|---|---|
| Impostazioni E4 | Si apre AirPods. Indietro riporta alle Impostazioni. |
| Lettore aperto sulla Home | Si apre AirPods. Indietro riporta alla Home sottostante. Il lettore resta chiuso, come stabilisce [SquareApp.kt](../../app/src/main/java/dev/lelonio/square/ui/SquareApp.kt#L1051). La previsione letterale di ritrovare il lettore aperto non è soddisfatta. |
| E4 in sottofondo con servizio attivo | La notifica riporta in primo piano la pagina AirPods. Il caso di processo terminato resta NV. |

Alle 15:23:56–15:24:04 arrestati i soli controlli E4. «Arrestato» riletto alle 15:24:11, servizio assente anche al controllo finale.

## 6 · Passaggi grafici

Alessio giudica Home, Libreria e la playlist «All New Pop» **fluidi e leggibili**. Due scorrimenti di andata e ritorno in Home, poi due passaggi di chiusura e risalita della copertina. Il Play si separa dalla barra e si colora. Il video riguarda la playlist. Non ci sono immagini della Home. È rimasta NV la nascita del tasto dell'orologio, assente in questa scena.

| Finestra di misura | Fotogrammi | Lenti secondo Android | Quota | Mediana | 95° percentile |
|---|---:|---:|---:|---:|---:|
| Home, senza registrazione | 429 | 75 | 17,5% | 15 ms | 46 ms |
| Playlist durante la registrazione | 656 | 121 | 18,4% | 10,5 ms | 38 ms |

Differenze fra contatori e istogrammi di `gfxinfo` dello stesso processo. Sono misure della build debug con condizioni diverse. Il filmato H.264 contiene 554 fotogrammi. L'indice 372 mostra un cambio di tinta di un solo fotogramma sul Play. Nel campione x=913–924, y=165–179, la mediana RGB passa da (152,121,89) a (217,166,115) e poi a (152,121,87). La tinta più chiara si stabilizza dal fotogramma 379. È un riscontro sul filmato, senza attribuzione della causa né conferma di uno scatto percepito.

## Registro Soloist e limiti

Gli orari del registro sono in UTC, qui riportati in ora locale aggiungendo un'ora. Il registro filtrato contiene `context_changed` alle 14:57:58,824 e `position_sync` alle 14:57:58,828. Alle 15:05:44,391 il `playback_state` riporta `playing`, `is_active=true`, `uri=#46`, `context=playlist #47`. Con il Mix, il conteggio WebSocket passa da 10 a 80 righe alle 15:13:26, e a 79 e 78 dopo i due Avanti. Scorrendo in profondità si vedono titoli. Il registro espone identificativi anonimizzati, quindi non consente di attribuire i nomi oltre la decima riga a una risposta diretta di `get_queue`. Nessun `playback_error` osservato nella porzione letta.

| Uscita da Soloist | Motivo registrato |
|---|---|
| 14:58:57,724 | Soloist cannot play now, durante la preparazione in pausa |
| 15:02:24,093 | Play refused, 404, primo tocco nella ricerca |
| 15:25:13,340 | Soloist cannot play now, dopo uscita con codice 0 durante la pausa prolungata |

**NV per questa sessione.** Giro intero di tre brani a schermo spento, caso ambiguo dei 3 s, pressione lunga in Cerca, casuale sulla ricerca e persistenza della rimozione da una playlist. Nessun brano rimosso. Account Pampa rinviato da Alessio, senza tentativi di creazione o accesso.

## Ripristino

| Voce | Prima e dopo |
|---|---|
| E4 | Aggiornata in posto da `7ea8ca3f` a `3311e2ad`. Prima installazione del 16 dicembre invariata. Nessuna disinstallazione. |
| Fluidify personale | SHA-256 `b3fa280f…726e6`, data di prima installazione e ultimo aggiornamento invariati. Nessun avvio, chiusura o comando diretto. |
| Audio | In pausa prima e dopo. Ripeti ripristinato spento e nessuna traccia avviata al termine. La prova ha cambiato brano e coda, e può comparire nella cronologia di ascolto. Bluetooth acceso in entrambi i controlli. Uscita iniziale altoparlante, finale A2DP con le AirPods indossate da Alessio. Nessun intervento sul volume o sulle impostazioni di sistema. |
| Telefono | Densità 420, testo 1, tema chiaro, FluidKeyboard, rotazione automatica 1 e utente 0, timeout 300.000 ms e 673 pacchetti invariati. Sbloccato, nessuno streaming né registratore attivo. USB in carica, batteria 32% → 19%, temperatura 34,4 → 30,3 °C. |

Prove locali fuori da Git in `C:\Users\casua\Documents\Fluidify-prove\18-12-giro8`, inclusi `prima.txt`, `dopo.txt`, `eventi-filtrati.txt`, catture della sola E4, `gfx-*.txt`, `46-morph-play.h264` e `46-morph-barra.png`. Nessuna modifica al codice o nuova build in questo turno.
