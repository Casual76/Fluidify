# Prove dal vivo della nuova `.e4` (dopo la revisione di tutta l'app)

Raccolte il 24/12/2026 da tutti i rapporti in `correzioni/` e dalle revisioni in `revisioni/APP-21-12/`. Quello che le prove sul PC coprono già bene non è qui.

**Pacchetto di prova:** `dev.pampa.fluidify.e4`, aggiornato in posto. L'app vera di Alessio (`dev.pampa.fluidify`) non si tocca. APK, versione, SHA-256 e firma: da scrivere qui quando è pronto.

| | |
|---|---|
| APK | _da compilare_ |
| SHA-256 | _da compilare_ |
| Engine | _R39.4_ |

## Versione corta per la grande uscita (24/12, chiesta da Alessio tramite l'engine)

Alessio usa Fluidify ogni giorno. Sul suo telefono c'è però la versione del 18/12, quindi **non ha ancora visto** niente della revisione del 21–24/12. Resta solo quello che nessun computer può provare e che lui non può aver già visto.

**Alessio, circa 10 minuti, anche in momenti diversi**
1. Uscire a piedi con la musica accesa, un brano non scaricato e uno scaricato: riparte da sola? (A1, A2; è cambiato tutto il meccanismo)
2. Una chiamata con le AirPods: dopo riprende una volta sola. (A5)
3. Soloist, playlist in pausa: aggiungi un brano, Play, lascialo finire: poi deve partire la playlist. (A6)
4. Altoparlante alto, pausa, cuffie col cavo basse, Play: il volume non deve salire. (A10)
5. Uno sguardo a lettore, Home e widget. (A13, A14, A16)

**Un agente sul Galaxy S25, circa 20 minuti:** B1, B3, B5, B7, B8, B9, B10. Le pagine (B2, B6) si guardano mentre si passa.

**Un agente sul Tab S9, circa 15 minuti:** C1, C2, C3, C5.

**Un agente su un emulatore, circa 15 minuti, senza account:** installare la 2.0.1 pubblica, aprirla, cambiare tema e impostazioni, aggiornare sopra con la versione nuova firmata, riaprire. Il resto dell'aggiornamento si prova sul PC coi dati creati dal codice vecchio.

L'elenco lungo qui sotto resta per l'uso di tutti i giorni dopo l'uscita.

## Come si dividono

- **A · Alessio**, con la sua musica e i suoi giri: circa 25 minuti, anche in momenti diversi. Le voci col numero in grassetto sono le più importanti: se il tempo è poco, solo quelle.
- **B · Un agente sul Galaxy S25**, con finestra dell'engine e via di Alessio: circa 40 minuti.
- **C · Un agente sul Tab S9**, stesse regole: circa 30 minuti.

Regole di sempre per B e C: un operatore solo; niente schermata iniziale del telefono, Recenti, condivisione, tasto di accensione; niente altre app; riempimento automatico chiuso con Indietro; se compare il blocco ci si ferma; pausa, volume, tema, rotazione e rete si rimettono com'erano. La modalità aereo la mette Alessio, o l'operatore solo col suo sì. Si apre con `am start --user 0 -n dev.pampa.fluidify.e4/dev.lelonio.square.ui.MainActivity`. Tutte le immagini raccolte si riguardano per difetti visivi in tutta l'app.

## A · Le prove di Alessio

### Uscire di casa (la più importante)
1. **Uscita a piedi, musica accesa, brano non scaricato.** Riparte da sola? Quanti secondi di silenzio, più o meno?
2. **La stessa, con un brano scaricato.** Continua dallo stesso punto, senza saltare al successivo?
3. **Libreria aperta mentre esci dal Wi-Fi.** Compare «Senza rete» e poi sparisce da sola? Non si deve leggere «Spotify non risponde».
4. Modalità aereo, chiudi l'app, riaprila. Vedi ultima Home e Libreria con le copertine?

### Ascolto
5. **Chiamata vera con le AirPods.** Dopo, la musica riprende, una volta sola.
6. **Soloist, playlist in pausa: aggiungi un brano alla coda, Play, lascialo finire.** Poi deve partire la playlist, non lo stesso brano.
7. Casuale cambiato dal PC, poi apri un'altra playlist dal telefono: resta come l'hai messo?
8. Musica sul PC mentre il telefono non ha rete, poi la rete torna: il telefono non deve rubarla.
9. Sveglia o notifica con la musica accesa: torna allo stesso volume.
10. **Attenzione al volume:** altoparlante alto, pausa, collega cuffie col cavo basse, Play. Il volume non deve salire.

### AirPods
11. **Mettile con l'app chiusa.** Si collegano da sole, senza toccare niente?
12. Togline una: pausa. Rimettila: riprende. Parla: il volume scende e poi torna; se lo alzi tu mentre parli, resta il tuo.

### Aspetto
13. **Apri e chiudi il lettore tre volte.** Lo sfondo ha subito il colore della copertina? Il velo si nota o no?
14. **Home, nuove uscite.** Copertina dietro morbida, parole leggibili. Scorrendo, il nome «Fluidify» in alto si legge? I titoli grandi vanno bene così vicini alle copertine?
15. Gira il telefono in una playlist lunga: la lista resta dov'era?
16. Widget in schermata iniziale: titolo, copertina e barra seguono la musica, anche dopo aver chiuso l'app.

## B · Galaxy S25, con un agente

**Prima:** blocco schermo, carica oltre 20%, temperatura, versione installata, accesso presente, pausa. Registri letti solo del pacchetto `.e4`.

1. **Avvio:** primo avvio dopo l'aggiornamento e due a freddo (`am start -W`); poi Home, Libreria, Cerca, con i contatori dei fotogrammi prima e dopo (`tools/measure-e4-frames.py`).
2. **Pagine:** le otto di `dopo-pagine.png`, Scuro e Chiaro, confrontate con le immagini. Artisti tondi in Cerca e Libreria. Barra in alto uguale dappertutto, nessuna fascia.
3. **Cerca:** scorri fino agli album, aggiungi una lettera: si riparte dall'alto; il filtro resta.
4. **Cronologia → «…» → album → Indietro:** stesso punto. Statistiche: cambio di mese, «Riepilogo parziale» non copre niente.
5. **Foglio «Aggiungi»:** «Nuova playlist» con un brano, dal menu e dal lettore. Nome di prova evidente, poi si elimina. Controllare che il brano ci sia.
6. **Impostazioni:** ordine, icone, guida riaperta, pagina Soloist, pagine AirPods col titolo che sale nella barra. Testo al 200% e telefono girato su guida di Soloist e pannello AirPods, poi si rimette com'era.
7. **Lettore:** girato, con e senza Soloist; coda aperta e chiusa dieci volte; trascinare un brano dal fondo alla cima; titolo lungo che scorre una volta; Canvas chiaro; «Passa al video» con Soloist e ritorno.
8. **Notifica e widget:** Casuale e Ripeti, con Soloist, con un file del telefono e con un video.
9. **Con la modalità aereo data da Alessio:** 20 secondi e un minuto e mezzo in Libreria; voce spenta in un menu, che dice perché; brano aggiunto alla coda senza rete; playlist rinominata un attimo prima, col nome di Spotify al ritorno.
10. **Registro di Soloist:** righe `gap:` e `queue confirmed` dopo 9; valore di `shuffle` nel primo stato dopo Play da una ricerca (T2).
11. **Dieci minuti di ascolto a schermo spento:** memoria e tempo di processore del solo processo `.e4`.

## C · Tab S9, con un agente

1. Barra laterale: aprirla, chiuderla, riaprirla in Home, Libreria e Impostazioni. **Il titolo grande c'è sempre**, della sua misura (E-155, motivo della R39.3).
2. Colonna uguale in playlist, Cronologia e Impostazioni; pagine AirPods e guida senza spostamenti; fila delle lingue intera.
3. Pannello del lettore aperto: menu dei brani in fondo alla coda, fila dei filtri, titoli leggibili sul tema Nero.
4. Pressione lunga in Home e nella coda col pannello aperto.
5. Finestra divisa e finestra ridimensionata a circa 420 dp: lettore, playlist, scheda di un brano aperto da un link.
6. Scheda ferma dopo uno scorrimento pesante: il vetro c'è (PS-04).
7. Riquadro delle notifiche e widget: sfondi chiari e scuri.

## Dopo, non per questa versione

- **Orologio:** album e artisti senza chiave con il telefono lontano, «In attesa della rete», aggiornamento scelto dal telefono. Serve l'orologio di Alessio.
- **DAC USB** a 44,1 kHz con Soloist.
- **TalkBack** (Alessio, 15/12: secondario per la prima uscita).
- **Secondo account:** esce uno, entra l'altro, modalità aereo: non si vede niente del primo. Serve un altro account Spotify.

## Esiti

_Da compilare: voce, che cosa si è visto, immagine o registro._
