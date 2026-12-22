# REV-LETTORE-3 · Terza revisione del lettore, `39898fe0` → `8b333141`

## Giudizio: da correggere prima di unire

Blocca **un solo difetto, L-1**: Pausa mentre il lettore integrato aspetta la rete. Il tasto resta su Pausa e la musica non riparte più da lì. Era già nella base. Si chiude con una riga, che ho provato.

**Le 132 prove cadute hanno una causa, trovata e riprodotta.** È nelle prove: nell'app il blocco permanente non può succedere (punto 7).

Aura C e Canvas C non le ho giudicate, come da nuovo ordine. Più sotto c'è che cosa varrà anche per la versione leggera.

**Come ho lavorato:** senza Gradle e senza telefono. Ho usato le classi già compilate del ramo, con sorgenti identici a `8b333141`, e ci ho fatto girare le mie prove. Lettore e `PlaybackService` sono quelli veri, Soloist e motore sono finti.

## Blocca l'unione

### L-1 · alta · Pausa mentre l'integrato aspetta la rete: il tasto Play non funziona più
- **Dove:** `core/…/playback/LibrespotPlayer.kt:2137`. C'era già in `39898fe0` ed è anche in `t3/fluidify-4`.
- **Passi:** lettore integrato, musica che suona. La rete va via e il brano dopo, non scaricato, non si carica. Premi Pausa.
- **Che cosa si vede:**
  - Il tasto resta su Pausa in lettore, mini, widget e notifica, e ogni tocco manda un'altra Pausa.
  - Quando la rete torna non cambia niente. Se ne esce solo scegliendo un brano.
  - Se premi Pausa mentre il brano prova ancora a caricarsi, **resta attaccata anche «In attesa della rete»**.
- **Perché:** il lettore aspetta che il motore confermi la pausa. Il motore tace se il brano è in caricamento o non si è caricato (`player.rs:2585`).
- **Rimedio provato:** `if (loadFailed || loadInFlight) this@LibrespotPlayer.playWhenReady = false` prima di `invalidateState()`. Passano le 224 prove del servizio e le 115 del lettore integrato.
- **Certezza:** certo nell'app col motore finto. Che il motore vero taccia l'ho letto nel codice. Con Soloist non succede.

## Può aspettare

| N. | Gravità | Dove | Che cosa si vede | Rimedio | Certezza |
|---|---|---|---|---|---|
| **L-2** | media, solo prove | `PlaybackServiceReviewTest.kt`, `release()` | Le 132 cadute | Due righe, provate. Meglio prima della prossima corsa completa | certo |
| **L-3** | media-bassa | `PlaybackService.kt:3548` | Nato dall'unione. Chiudi l'app mentre orologio o auto tengono vivo il servizio, poi Play da lì: **il widget resta in pausa sul brano vecchio**, anche ai brani dopo | Riattaccare i tre ascoltatori dopo `stillWidget()`, provato | certo nel servizio; da vedere quanto spesso il servizio resta vivo |
| **L-4** | bassa | `MediaWidgetUpdater.kt:89` | Dopo L-1, in pausa a brano non caricato, il widget grande dice «Caricamento» | Dirlo solo se la musica è voluta | dal codice |
| **L-5** | bassa, c'era già | `NowPlayingWidget.kt`, `render` | Con aggiornamenti ravvicinati il disegno del widget ferma il filo dell'interfaccia per 25–50 ms | Disegnare fuori dal blocco | misurato qui a macchina carica, non sul telefono |

## Punto 3 · Correzioni di prima
- **Le bloccanti di A2 (N-1…N-4) e B2 (N-1):** chiuse.
- **N-12:** chiusa. Su 114 copertine nei tre temi, Impostazioni, Libreria e Cronologia hanno sempre l'inchiostro delle altre pagine.
- **Le altre:** chiuse, dal codice e da 92 prove dell'autore rilanciate, tutte verdi.
- **Da ricontrollare con la nuova aura:** N-3, N-5 e N-10 di A2.

## Punto 4 · Widget
- **Tempo, spostamenti, fine brano, cambio di lettore:** giusti con integrato e Soloist. File, video e altro dispositivo li ho solo letti: nessun difetto.
- **Chiusura dell'app:** giusta, tranne L-3.
- **Ridisegni:** tre al minuto a schermo acceso, più due a ogni notizia. A schermo spento solo alle notizie e a fine brano.
- **Un limite che manca:** se Soloist dice che suona ma il brano non avanza, si ridisegna ogni due secondi, anche a schermo spento. L'ho visto solo nel mio banco.

## Punto 5 · Attesa della rete
- **La frase:** giusta fra le due, compare e sparisce in lettore, mini, widget e notifica. Resta attaccata solo in L-1. Al 200% si legge intera.
- **TalkBack:** è segnata per essere letta da sola. Se venga detta quando *compare* va sentito sul telefono, perché Compose avvisa per il contenitore e non per la frase.

## Punto 6 · Coda mentre Soloist si ricollega
**Regge.** Ho fatto cadere il collegamento col dito giù: in movimento, fermo, e con ritorno immediato. La riga torna al suo posto, non parte niente, e dopo si trascina di nuovo.

## Punto 7 · Le 132 prove cadute insieme

**Causa.** Il servizio ha un blocco unico per tutto il processo, `accountLifecycle` (`PlaybackService.kt:3646`), che ogni passaggio a Soloist deve prendere. Una prova l'ha lasciato chiuso.

**Quale:** `aSongOfSpotifysPausedWhileAwaitedStaysPaused`. Fa partire una lettura su un altro thread tenendo il blocco (`:2113`). A macchina carica la prova finisce prima, la risposta si perde mentre Robolectric svuota la coda, e il blocco non si apre più.

**Conferme:**
- Nel registro della corsa andata male questa prova viene due posti prima della prima caduta. Quella in mezzo non usa Soloist.
- Ho chiuso il blocco a mano da quel punto: cadono **le stesse 132 prove, nessuna in più e nessuna in meno**.
- Rallentando la lettura il guasto si ripete da solo, con la stessa prima caduta.

**Rimedio provato,** in `release()` dopo l'ultimo `main.idle()`, leggendo il blocco per riflessione:

```kotlin
val until = System.nanoTime() + 5_000_000_000L
while (accountMutex.isLocked && System.nanoTime() < until) { main.idle(); Thread.sleep(5) }
```

Conviene aggiungere un `assertFalse(accountMutex.isLocked)`: la prossima volta cade solo la prova colpevole.

**Nell'app vera?**
- **Per sempre no:** lì la coda non viene svuotata.
- **Per un po' sì:** il blocco resta chiuso mentre si legge la lista di un brano avviato da un PC. Con un Wi-Fi che non porta niente sono fino a 30 secondi a lettura, fino a tre letture. Intanto il passaggio a Soloist, a un file o a un video, e l'uscita dall'account, aspettano. È certo dal codice, non misurato, e può aspettare.

## Punto 8 · Prove e immagini
Ho rimesso 13 difetti, uno alla volta: 10 fanno cadere la prova giusta. **Tre sfuggono**, anche se il codice oggi è giusto:
- spostamento in coda quando il collegamento cade col dito giù (`PlayerPanel.kt:557`): la mia `RompiCodaTest.kt` lo vede;
- widget quando il servizio finisce da solo (`PlaybackService.kt:3555`);
- fine brano a schermo spento.

Mancano anche le prove per L-1 e L-3; le mie sono nella cartella in fondo. Le due immagini di riferimento rifatte sono giuste per l'aura e il Canvas di adesso, e andranno rifatte con la versione leggera.

## Aura e Canvas: che cosa vale anche per la versione leggera
1. **Lampo in alto con lo schermo pulito (certo, visto fotogramma per fotogramma).** Un tocco sulla copertina o sul Canvas toglie i comandi, e la fascia in alto sparisce in un solo fotogramma. Al ritorno ricompare allo stesso modo.
   - Quanto: copertina avorio in scuro da 0,29 a 0,68, Canvas bianco da 0,45 a 0,93.
   - Causa: `WordShade.kt:61`. Nessuna prova lo guarda.
   - Rimedio provato: sfumarla insieme ai comandi.
2. **Costo all'apertura di un pannello.** Senza Canvas i vetri non si fermano più per mezzo secondo (`PlayerScreen.kt:500`) e si ricalcolano a ogni fotogramma. Se la pagina non si scurisce più, la pausa si può rimettere.
3. **Misura del filmato in ritardo.** La prima è dopo 0,7 secondi, a filmato già tutto visibile: arriva chiaro e poi si scurisce una seconda volta. Solo dal codice.
4. **Da copertina bianca a nera con la coda aperta.** La pagina prima si schiarisce (da 0,29 a 0,37 per circa 0,3 secondi). Lieve, visto nel mio banco.

Nessun altro salto con due pannelli di fila, Canvas che arriva e se ne va, Android 11 e 12.

## Che cosa ho provato a rompere senza riuscirci
1. Pausa e Play in attesa con Soloist.
2. Rete che torna, poi musica che torna: le due frasi si danno il cambio e spariscono.
3. Widget spostato da un PC, anche in pausa, con Ripeti uno e con un lettore nuovo.
4. Fine brano a schermo spento: l'orologio si ferma.
5. App chiusa durante l'attesa: il widget perde la frase e si ferma.
6. Trascinamento interrotto dal collegamento, in tre modi.
7. Le 224 prove del servizio con un solo processore, cinque corse: sempre verdi. Il guasto vuole un ritardo in un punto preciso.
8. Un'altra causa per le 132: thread esauriti e stato di Soloist rimasto (guardati, niente); account revocato (provato, ne cadono 131).
9. Mini e lettore che parlano insieme con TalkBack: il mini nascosto tace.
10. Inchiostro delle Impostazioni diverso dalle altre pagine: mai, in 342 casi.

**Non verificato:** telefono, vetro, filmati e TalkBack veri, motore Rust in esecuzione, launcher.

## Le prime dieci cose da guardare sul telefono
1. **Integrato, modalità aereo a fine brano, poi Pausa, poi Play** (L-1).
2. La stessa cosa con Soloist.
3. Modalità aereo con un brano non scaricato: la frase compare insieme in lettore, mini, widget, notifica e schermata di blocco, e sparisce da sola.
4. La stessa con TalkBack: si sente, e una volta sola?
5. App chiusa con orologio o auto collegati, poi Play da lì: il widget (L-3).
6. Widget con Soloist: spostamento da un PC, anche in pausa; «Ripeti» per due giri.
7. Avanti e spostamenti veloci col widget in Home: scatti nell'app? (L-5)
8. Coda aperta mentre Soloist si ricollega, con una riga in mano.
9. Aprire la coda senza Canvas: fotogrammi persi.
10. Copertina chiara in scuro, due tocchi sulla copertina: niente lampo in alto.

---

Copia: [REV-LETTORE-3.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-LETTORE-3.md). Nella cartella `/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-lettore-3/` ci sono:
- [rimedio-pausa.diff](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-lettore-3/rimedio-pausa.diff) (L-1)
- [rimedio-widget.diff](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-lettore-3/rimedio-widget.diff) (L-3)
- [RompiCodaTest.kt](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-lettore-3/RompiCodaTest.kt) e [prove-pausa-e-widget.kt.txt](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-lettore-3/prove-pausa-e-widget.kt.txt)
- [schermo-pulito-salto.png](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-lettore-3/schermo-pulito-salto.png)
- i due elenchi delle 132 cadute, da confrontare

---

**Orchestratore (22/12, 16:4x):** L-1 ricontrollato nel codice: è nel lettore comune, già in `t3/fluidify-4`; va all'autore della riproduzione insieme a L-2. L-3, L-4, L-5 e le prove che mancano all'autore del lettore.
