# Revisione A2 · Due lettori insieme e rete, dopo le correzioni

Ho rivisto il ramo `t3/fluidify-riproduzione-21-12` a `13ac933c`, confrontandolo con `12ec8702`. Ho lavorato in sola lettura, senza Gradle e senza telefono. Le righe citate sono quelle di `13ac933c`. Le prove proposte sono scritte e **non eseguite**. Copia, con i testi delle prove in fondo: [REV-RIPRODUZIONE-A2.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-RIPRODUZIONE-A2.md)

## Giudizio: da correggere prima

La maggior parte dei 17 punti è chiusa bene. Due correzioni però hanno aperto un difetto nuovo ciascuna, e uno è facile da incontrare: **senza rete, pausa e poi Play non fanno ripartire la musica, anche se il brano è tutto in memoria.** Sono due ritocchi piccoli. Altri tre difetti medi costano una o due righe e conviene farli nello stesso giro.

Il rischio peggiore, restare muti dopo un salto, **non c'è**. L'ordine dei comandi si può leggere: il sorgente di `libsqpulse` è nel repository, in `soloist/runtime/c/pulse.c`.

## Bloccano l'unione

### A2-1 · alta · Pausa e Play senza rete: silenzio, con la musica in memoria
- **Dove:** `SoloistPlayer.kt:1881` e `:1891` (`beginResume`), `:1918` (`waitInstead`). Lo ha aperto la correzione di A-2.
- **Passi:** Soloist suona un brano non scaricato e la rete manca (metro, aereo). La musica va avanti dalla memoria. Metti in pausa e premi Play.
- **Che cosa succede:** «In attesa della rete» e silenzio, finché la rete non torna. Vale anche per le AirPods tolte e rimesse, e per una chiamata o una sveglia finita.
- **Perché:** senza rete `beginResume` passa subito all'attesa. Non manda a Soloist né la posizione né il Play, e l'uscita resta chiusa. Il collegamento con Soloist è interno al telefono e funziona anche senza rete: in `12ec8702` la musica ripartiva.
- **Rimedio:** provare sempre la ripresa. Passare all'attesa solo se alla scadenza non si sente niente e la rete manca.
- **Certezza:** certo dal codice.

### A2-2 · media-alta · Finito il brano nel buco, se Soloist riprende da solo l'app non lo segue più
- **Dove:** `SoloistPlayer.kt:1446-1468` (`goToAwaitedSong`) con `:1152`; `PlaybackService.kt:1482-1488`, `:1564`. Lo ha aperto la correzione di A-1.
- **Passi:** la musica finisce negli ultimi 5 secondi di A, senza rete. Dopo 1,2 s l'app si sposta su B e aspetta. La rete torna, e Soloist riprende **da solo** prima che l'account risponda.
- **Che cosa si vede e si sente:**
  - la musica suona, ma lo schermo resta su B a 0:00, in caricamento, con «Il brano non si carica, riprovo»;
  - non segue più nemmeno i brani dopo;
  - alla prima pausa di circa un secondo B riparte da capo, anche se la pausa l'hai messa tu dal PC.
- **Perché:** con B «in attesa di Play» l'app scarta ogni parola di Soloist. L'attesa finisce solo quando l'account risponde *dopo* l'ultima musica sentita, e finché la musica suona quel momento si sposta in avanti. Intanto l'app interroga l'account fino a una volta al secondo.
- **Rimedio:** se durante l'attesa Soloist dice che sta suonando, togliere l'attesa e seguirlo, come si fa già per una lista persa (`resend`). Le parole di stop si continuano a ignorare.
- **Certezza:** certo il codice. La frequenza dipende da Soloist: se annuncia subito B, quasi mai. Resta il caso di un buco breve negli ultimi 5 secondi.

## Da fare nello stesso giro, costano poco

### A2-3 · media · Rete «buona» che non porta niente: nessuna scritta e nessun limite di un'ora
- **Dove:** `PlaybackService.kt:1504-1510`, `:1563-1573`.
- **Passi:** un Wi-Fi che Android dà per buono ma che non arriva a Spotify (scuola, albergo). Brano non scaricato, Soloist dice «in caricamento».
- **Che cosa succede:** dopo 10 s l'app decide di lasciare Soloist, ma aspetta la risposta dell'account, che non arriva. Intanto non risulta «in attesa», quindi niente scritta e niente limite. Ore dopo, quando la rete va, la musica può ripartire da sola. Prima si passava all'integrato, che la scritta la mostrava.
- **Rimedio:** contare come attesa anche «vorrei lasciare Soloist ma l'account non ha risposto».
- **Certezza:** certo.

### A2-4 · media · Su un Wi-Fi morto, Soloist che dice «niente» invece di «in pausa» ferma ancora tutto
- **Dove:** `SoloistPlayer.kt:1384`. È A-3b, chiuso a metà.
- **Che cosa succede:** solo la parola `paused` è trattata come musica finita. Con `idle` a metà brano e la rete ancora «presente», l'app lo prende per uno stop vero e la musica non torna. Il rapporto dell'autore cita tutti e due i casi.
- **Rimedio:** trattare `idle` allo stesso modo, se il brano non è alla fine.
- **Certezza:** certo il codice. Quale parola dica Soloist lo dirà il registro.

### A2-5 · media · «Non sono dentro» detto due volte zittisce la musica in memoria
- **Dove:** `SoloistEngine.kt:1560`.
- **Perché:** il permesso di suonare vale solo se *un attimo prima* Soloist risultava dentro. Alla seconda parola uguale cade. Da lì un errore di rete può anche riavviare Soloist, e la musica in memoria si perde. La seconda parola è plausibile, perché lo stesso messaggio porta anche `is_active`.
- **Rimedio:** `!loggedIn && (was || signedOutOffline) && !host.online()`.
- **Certezza:** certo il codice. Da vedere se Soloist lo ripete.

## Possono aspettare

| N | Dove | Che cosa succede | Rimedio | Certezza |
|---|---|---|---|---|
| A2-6 | `SoloistPlayer.kt:1384` | Pausa dal PC mentre un brano si sta caricando: la musica parte lo stesso | Vedi sotto | certo |
| A2-7 | `SoloistPlayer.kt:1968`, `:1990` | La rete torna **durante** una chiamata arrivata nell'attesa: se Soloist si era dichiarato `idle`, alla fine si rinuncia. È il resto di A-2 | Trattarla come un Play a mano, dopo la risposta dell'account | certo, raro |
| A2-8 | `AccountWord.kt:40`, `LibrespotPlayer.kt:1624` | Integrato: se l'account risponde dopo 6 s (un commento del codice parla di 12), si riprova 30 s dopo. Silenzio con la rete tornata | Riprovare appena arriva l'evento `cluster` | certo |
| A2-9 | `SoloistPlayer.kt:1456` | Playlist in casuale scelta dal PC (o Smart Shuffle), brano finito nel buco: si prosegue nell'ordine della playlist e il casuale si spegne | Con il casuale acceso non passare il contesto | certo, raro |
| A2-10 | `SoloistPlayer.kt:1512` | «Finito» vuol dire a meno di 5 s dalla fine: si possono perdere fino a 5 s. Un brano più corto di 5 s, nel buco, si salta | Soglia più bassa, e mai per brani così corti | certo |
| A2-11 | `PlaybackService.kt:1573` | L'ora di attesa riparte da zero dopo ogni chiamata o sveglia | Non azzerarla per un'interruzione | certo |
| A2-12 | `NetworkWait.kt:118` | Play su un brano scaricato con Soloist lento oltre 2,5 s: può partire la copia proprio mentre Soloist riprende | Contare il silenzio da quando la ripresa è finita | certo il codice, effetto probabile |
| A2-13 | `PlaybackService.kt:1476`, `SoloistPlayer.kt:2186` | Avanti con la rete lenta: se Soloist non annuncia il nuovo brano entro 2,5 s, riparte da capo la copia di quello che volevi lasciare | Guardare il brano chiesto, non quello mostrato | certo il codice, da vedere |
| A2-14 | `SoloistPlayer.kt:1742`, `LibrespotPlayer.kt:828` | Durante l'attesa, chi legge la descrizione breve della sessione (auto, comandi di sistema) perde l'artista | Mettere l'artista anche nel sottotitolo | certo in Media3, probabile a schermo |

**A2-6, la pausa dal PC.** È un po' più probabile di come la racconta il rapporto.
- **Quando succede:** basta un caricamento di oltre 0,8 s dopo un cambio brano o uno spostamento. «Avanti» e subito «Pausa» dal PC è il caso tipico.
- **Che cosa si sente:** la musica parte da sola dopo un secondo o due. La seconda pausa funziona.
- **Da cuffie, auto, orologio, notifica e altre app** non succede mai, perché passano dall'app.
- **Un modo migliore:** se l'account risponde in meno di 2 s e la rete non è mai mancata, quello stop è di qualcuno e va creduto. Se non risponde, è il buco. Oggi una risposta rapida porta invece a riprendere.

## I punti A-1…A-17

| Punto | Stato | Nota |
|---|---|---|
| A-1 | chiuso in parte | Copia, attesa, Ripeti uno e Ripeti tutto vanno. Restano A2-2, A2-9, A2-10 |
| A-2 | chiuso in parte | L'attesa sopravvive a più interruzioni di fila. Ha aperto A2-1 e resta A2-7 |
| A-3a | chiuso | Copia in 2,5 s. Restano A2-12 e A2-13 |
| A-3b | chiuso in parte | Solo `paused` (A2-4) |
| A-4 | chiuso | Si ridisegna davvero. Titolo e artista veri non cambiano. Resta A2-14 |
| A-5 | chiuso | Un posto solo, per ogni lettore che prende il posto del video |
| A-6 | chiuso | Senza risposta non riparte niente. Il prezzo è A2-3 |
| A-7 | chiuso | I due livelli non si disturbano |
| A-8 | chiuso | I giri si contano anche per l'integrato |
| A-9 | chiuso | Un brano cominciato non si salta più |
| A-10 | chiuso | Subito in lista, una volta sola |
| A-11 | chiuso | Vince l'ultima scelta |
| A-12 | chiuso | Un blocco per attesa. Il limite manca in A2-3 e riparte in A2-11 |
| A-13 | chiuso | La rete si legge all'avvio |
| A-14 | chiuso | I comandi si tengono e partono al ritorno del canale |
| A-15 | chiuso | Torna al brano, stesso punto. Se era in pausa resta in pausa |
| A-16 | chiuso | Il riavvio aspetta la rete |
| A-17 | chiuso | Una scelta azzera il segno |
| R-7, togliere e spostare | chiuso | I gesti non partono più |
| Registro del buco | buono | Solo stati e tempi, solo nelle build di prova |
| «Non sono dentro» | chiuso in parte | A2-5 |
| `SoloistOutput.flush()` | chiuso | Nessuna sequenza muta trovata |

## Le risposte alle domande

- **`flush()` e il muto.**
  - Quando è fermo, Soloist non manda musica (`pulse.c:644`). Ogni ripartenza manda «riprendi» *prima* della musica (`:795`, `:715`).
  - Se quel «riprendi» si perde perché l'uscita era chiusa, `startHeld` fa partire la traccia appena la musica supera il suo spazio, circa un quarto di secondo.
  - Riparte da sola anche quando un flusso vecchio, chiudendosi, ferma la traccia del nuovo.
- **Salto doppio.** No: dopo il primo spostamento la condizione è falsa. Il problema è l'opposto, A2-2.
- **Quando scatta la copia.** Silenzio inciso, pausa fra due movimenti, volume a zero e dispositivo bit-perfect non la fanno scattare, perché Soloist manda comunque campioni. Un cambio d'uscita Bluetooth più lungo di 2,5 s può farlo, solo per brani scaricati e dallo stesso punto.
- **Quante volte si cambia lettore.** Al massimo un'andata e un ritorno per brano, quindi 15–20 l'ora nel caso peggiore. Con la rete «presente», ogni volta Soloist si riavvia. Accettabile.
- **Account che non risponde mai, con la rete buona.** Sì, la musica resta ferma. Con Soloist l'app richiede almeno ogni 7 s; con l'integrato dopo 30 s, poi sempre più di rado fino a 5 minuti. Pausa e poi Play a mano sblocca.
- **Allo scadere dell'ora.** Resta il brano con Play, senza spiegazione. Il blocco che tiene sveglio il telefono è già finito da 50 minuti. L'ora cambiata non conta. Un telefono che ha dormito controlla il limite prima di riprendere.
- **I due livelli di volume.** Le scritture sono in ordine. Chi lascia l'audio a volume abbassato lo ritrova intero al Play dopo.
- **Lucchetti e lavori.** Non ho trovato stalli. Le domande in corso finiscono da sole entro 7 s, o con il servizio.

## Le sequenze, rifatte

| Sequenza | Esito |
|---|---|
| Buco di 3 s, 20 s, 120 s | Bene |
| A finisce nel buco, B scaricato | Bene |
| A finisce nel buco, B no | Bene se Soloist aspetta l'app; **male se riprende da solo (A2-2)** |
| Buco con musica in memoria: pausa e Play, chiamata, AirPods | **Male (A2-1)** |
| Wi-Fi morto, brano scaricato | Bene, circa 2,5 s |
| Wi-Fi morto, brano non scaricato | Bene quando Android se ne accorge, altrimenti **A2-3** |
| Attesa: pausa, cuffie staccate, altra app che prende l'audio per sempre | Bene, non riparte niente |
| Attesa: più interruzioni di fila, poi la rete | Bene |
| Attesa: la rete torna durante la chiamata | Bene se Soloist dice `paused`; **A2-7** se dice `idle` |
| Attesa, e la musica passa al PC | Bene, resta al PC |
| Attesa oltre un'ora, anche dormendo | Bene |
| Ripeti uno, dal Wi-Fi ai dati e ritorno | Bene |
| Video: PC verso Soloist, PC verso l'integrato, rete persa, fine | Bene nel codice |
| Timer e notifica insieme, poi Play | Bene |

## Le prove dell'autore

Le prove nuove cadrebbero quasi tutte se il difetto tornasse. Nessuna vecchia è indebolita: quelle cambiate seguono decisioni nuove. Mancano:

- **Pausa e Play con musica ancora in memoria** (A2-1). Le prove sulla chiamata partono sempre a memoria finita.
- **Soloist che riprende da solo dopo la fine del brano** (A2-2).
- **Casuale e coda arrivata dal PC per A-1.** Il rapporto li dichiara e il commento della prova cita il casuale, ma nessuna prova li esegue.
- **A-3b con `idle`** e **la seconda parola «non sono dentro»**.
- **Il collegamento di `EngineLevel`.** La prova usa la classe da sola: se timer e notifica smettessero di usarla, resterebbe verde.

Ho scritto cinque prove per A2-1…A2-5. Sono in fondo al file salvato, con che cosa deve dimostrare ognuna.

## Che cosa ho provato a rompere senza riuscirci

- **Due musiche insieme:** l'uscita di Soloist è chiusa prima che parta la copia.
- **Muto** dopo un salto, uno spostamento in pausa, un flusso nuovo o un processo riavviato.
- **Scritta d'attesa rimasta attaccata al titolo** passando il brano a Soloist, al video o alla coda salvata: sta solo nei dati mostrati.
- **Volume basso** dopo timer, notifica o passaggio di lettore: torna sempre intero.
- **Limite di un'ora che ferma musica che suona:** l'attesa si chiude appena si sente qualcosa, con tutti e due i lettori.
- **Pausa disfatta** durante l'attesa, dopo una chiamata o al ritorno della rete.
- **Ripresa dopo che un'altra app ha preso l'audio per sempre.**
- **Video che si spegne e perde il punto:** spegnere la modalità non annulla la richiesta in corso.
- **Riavvii di Soloist doppi** per la stessa rete, o senza rete.
- **Orologio senza risposta** quando la sua scelta è superata: riceve l'errore.
- **Brano aggiunto due volte** durante la riconnessione, anche cambiando lista.
- **Blocco che tiene sveglio il telefono dimenticato acceso:** ha sempre una scadenza.

## Prove sul telefono, in ordine

1. **Dopo la correzione di A2-1:** modalità aereo a brano appena cominciato, pausa, Play. Poi AirPods tolte e rimesse, poi una sveglia. La musica deve ripartire subito.
2. **Registro di un buco a metà brano:** che cosa dice Soloist, quante volte e con quale `quiet_ms`. Decide A2-4 e A2-5. Se dice `paused` con meno di 800, anche A-3b non basta.
3. **Brano che finisce nel buco:** modalità aereo a 30 s dalla fine, brano dopo non scaricato. Guardare quando Soloist annuncia il successivo. Tolta la modalità aereo, schermo e musica devono andare insieme (A2-2).
4. **Uscita vera a piedi**, una volta con il brano scaricato, una no. Segnare i secondi di silenzio.
5. **Wi-Fi senza Internet** (router scollegato dalla linea), brano non scaricato: deve comparire la scritta (A2-3).
6. **PC durante l'attesa**, poi rete al telefono. Una volta con Soloist, una con l'integrato.
7. **Avanti e subito Pausa dal PC** con Soloist lossless (A2-6).
8. **Schermata di blocco, auto e orologio** durante l'attesa: titolo e artista (A2-14).
9. **Salti e spostamenti ripetuti con Soloist, anche in pausa:** mai muto.
10. **Attesa oltre un'ora a schermo spento.** Poi video, timer con notifica e Ripeti uno, come nel rapporto dell'autore.

## Che cosa ho letto

- **Per intero:** `SoloistPlayer`, `SoloistQueue`, `SoloistOutput`, `SoloistAudio`, `SoloistPcm`, `SoloistMessages`, `SoloistLink`, `NetworkWait`, `PlaybackSelection`, `I06PlaybackIngress`, `AccountWord`, `EngineLevel`, `AudioFocusController`, `pulse.c`, e le differenze di codice e di prove della mia parte.
- **In parte:** `PlaybackService`, `SoloistEngine`, `LibrespotPlayer`, `MediaBrowseTree`, `PhoneWearBridge`, `RemoteConnect`, `engine.rs`, `spirc.rs`, e Media3 1.11.1 compilato (solo i titoli della sessione).
- **Non letti:** gli altri file di `soloist` (fra cui `SoloistDownload`, `SoloistRenewal`, `SoloistScreens`, `SoloistProcess`), non toccati da queste correzioni; il widget; le AirPods. Volume, download e motore Rust sono dell'altro revisore.

---

**Verifica dell'orchestratore (22/12, 05:0x):** A2-1, A2-2 e A2-4 ricontrollati nel codice. Tutto rimandato all'autore.
