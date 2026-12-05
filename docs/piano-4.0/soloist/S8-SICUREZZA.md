# S8 — Revisione di sicurezza e privacy di Soloist (GPT-6.2 Sol)

- **Cosa**: tutto Soloist e i suoi agganci nell'app, al commit `8a046b68` di `t3/fluidify-4`.
- **Chi**: GPT-6.2 Sol xhigh, partito il 5/12 alle 06:39.
- **Come**: sola lettura. Sol ha verificato il codice, i sorgenti dell'engine fissato, le due liste del manifest e gli otto SHA-256 del runtime distribuito, che coincidono. Non ha fatto build, non ha usato dispositivi e non ha scaricato il binario di Spotify.
- **Verdetto**: **Soloist non va in beta così com'è.** Ci va solo dopo queste correzioni:
  - la verifica firmata delle build;
  - la revoca del processo che gira davvero;
  - l'account legato alla sessione, con la pulizia all'uscita;
  - il rispetto dell'offline manuale;
  - il confinamento dei canali di controllo;
  - le correzioni al rinnovo e al registro;
  - la pubblicazione dei sorgenti corrispondenti.

## Tabella

| Criterio | Voto | Perché |
|---|---:|---|
| Integrità del binario scaricato e del rinnovo | 2/5 | HTTPS, origine fissa, limiti di dimensione e controllo ELF ci sono. Manca una prova indipendente che la build sia autentica, e un rinnovo interrotto può perdere la build buona |
| Runtime (glibc, lanciatore, processo, cartella dell'app) | 2/5 | Le librerie hanno hash fissati. Però il processo ha la stessa identità di Fluidify, e la verifica del file avviene in un momento diverso dalla sua apertura |
| Canali locali e di rete | 2/5 | La FIFO è privata e il WebSocket ascolta solo in locale, ma il WebSocket non riconosce chi lo chiama. Dopo il ritiro dell'annuncio ZeroConf resta aperta la questione della porta |
| Chiave e account | 2/5 | La chiave è cifrata. Però un account sconosciuto può suonare, e l'uscita dall'account lascia viva la sessione di Soloist |
| Dati personali | 3/5 | I log della Jam sono puliti. Il registro di Soloist invece tiene testo libero, e il filtro lascia passare alcuni ID |
| Superficie Android | 3/5 | UID e firma sono controllati e il provider è ristretto. Il controllo del manifest guarda solo i nomi, non gli attributi di sicurezza |
| Tenuta delle 11 correzioni di S1–S3 | 3/5 | Le protezioni principali ci sono ancora. Restano scoperti account, verifica dei byte, revoca e scadenza |
| Licenze | 2/5 | Manca l'offerta dei sorgenti collegata all'APK (lavoro S8-licenze in corso) |
| Chi non usa Soloist non è esposto | 4/5 | Nelle build senza Soloist non c'è niente. In quelle con Soloist il motore resta spento finché l'utente non lo accende |

## Problemi

1. **Grave · verificato · una build ricevuta via HTTPS ottiene i permessi di Fluidify.**
   - **Il difetto**: il download controlla host, TLS, dimensione e formato ELF. L'hash invece viene solo calcolato e registrato, non confrontato con un valore atteso. Se il canale di distribuzione di Spotify, o la fiducia TLS, venisse compromesso, un eseguibile diverso verrebbe accettato. Girerebbe con l'UID dell'app: file privati, dati, rete.
   - **Proposta**: un **elenco firmato** dei digest approvati, che arriva da un canale indipendente, con revoca e protezione dal ritorno a versioni vecchie. In più, a lungo termine, un'identità Android separata per il processo.
   - **Dove**: `SoloistDownload.kt:546`, `launch.c:267`.
   - **Decisione**: tocca ad Alessio (vedi sotto).
2. **Grave · verificato · l'uscita dall'account lascia la sessione di Soloist, e un account «sconosciuto» basta per usarlo.**
   - **Il difetto**: i dati di Soloist si cancellano solo con «Dimentica l'abbinamento». Al primo abbinamento il WebSocket segnala l'accesso prima che il log dica chi è, e `UNKNOWN` è ammesso anche al passaggio automatico.
   - **Proposta**: legare la sessione all'account di Fluidify e chiedere una conferma positiva prima di audio, comandi e Jam. Stop, cancellazione e azzeramento diventano parte dell'uscita e del cambio account. Un conflitto esplicito vince sulla presenza del dispositivo nelle liste di Connect.
   - **Dove**: `PlaybackService.kt:1526`, `SoloistEngine.kt:662`, `:758`, `SoloistPolicy.kt:59`.
3. **Medio · verificato · il freno per hash può non fermare il processo che sta girando.**
   - **Il difetto**: il controllo legge l'hash della build su disco, non quella in esecuzione. Inoltre all'avvio la lista dei flag può essere vecchia o vuota.
   - **Proposta**: controllare a parte `runningSha` e la build candidata, fermare subito un processo revocato e tenere l'ultima politica valida.
   - **Dove**: `SoloistEngine.kt:172`, `:293`, `SoloistLink.kt:234`, `SoloistRenewal.kt:185`.
4. **Medio · documentato per il WebSocket, sospetto per ZeroConf · canali di controllo.**
   - **Il difetto**: un'altra app sul telefono può leggere quello che suona e la coda, e comandare la riproduzione e il volume attraverso il WebSocket in loopback. ZeroConf: se il binario tiene aperto il server anche dopo il ritiro dell'annuncio, un dispositivo sulla Wi-Fi potrebbe tentare di abbinare il proprio account.
   - **Proposta**: confinare il canale di controllo, o rinunciare al WebSocket finché non esiste un canale autenticato. Abbinamento solo in una finestra esplicita.
   - **Dove**: `SoloistProcess.kt:116`, `SoloistAudio.kt:114`, `ZeroConf.kt:53`.
5. **Medio · verificato · l'offline manuale lascia aperta la rete propria di Soloist.**
   - **Il difetto**: con l'offline acceso a mano e la Wi-Fi attiva, il processo e il rinnovo (WorkManager, client HTTP proprio) possono andare avanti.
   - **Proposta**: la stessa politica all'avvio, sul processo già acceso e sulle richieste in corso. Bloccare anche il lavoro già in coda quando l'utente spegne Soloist.
   - **Dove**: `Soloist.kt:79`, `SoloistLink.kt:324`, `SoloistRenewal.kt:184`.
6. **Medio · verificato · il rinnovo può perdere l'ultima build buona.**
   - **Il difetto**: un'interruzione fra lo spostamento dei binari e la scrittura di `builds.json` lascia la build buona senza il suo record. Due crash all'avvio della build nuova lasciano Soloist in rinuncia. La cache della verifica si fida di dimensione e data. Fra il controllo e l'apertura passa del tempo. Con l'orologio spostato indietro, la validità locale si allunga.
   - **Proposta**: file immutabili per digest, un puntatore atomico, la verifica degli stessi byte che si consegnano al lanciatore, una scadenza persistente.
   - **Dove**: `SoloistDownload.kt:359`, `:384`, `SoloistEngine.kt:462`.
7. **Medio · verificato · il registro può tenere dati che poi finiscono nel report.**
   - **Il difetto**: ID Spotify di 22 caratteri, un nome precedente, numeri lunghi raggruppati. Lo ZIP contiene il registro di Soloist con un interruttore a parte. Uno screenshot può mostrare il nome dell'account.
   - **Proposta**: registrare solo eventi e campi ammessi, azzerare il registro al cambio di account, mostrare il nome completo solo su richiesta.
   - **Dove**: `SoloistEngine.kt:624`, `SoloistScreens.kt:261`, `SoloistSettings.kt:108`.
8. **Medio · verificato · una richiesta della Jam può arrivare dopo l'uscita dall'account.**
   - **Il difetto**: l'invio parte dopo il controllo dell'account, e `leave` ed `end` aggiornano lo stato anche con una risposta che arriva tardi.
   - **Proposta**: legare invio e aggiornamenti allo stesso account, e cancellare richieste e stato all'uscita.
   - **Dove**: `SpotifyJam.kt:93`, `:163`, `JamSection.kt:108`.
9. **Medio · sospetto a runtime · da dove arrivano i tasti multimediali.**
   - **Il dubbio**: il ricevitore è esportato. Va verificato se un'app comune riesce a far riprendere la coda passando dal ricevitore o dal servizio esportato.
   - **Dove**: `ColdMediaButtonReceiver.kt:17`, `PlaybackService.kt:2182`, `MediaBrowseTree.kt:218`.
10. **Medio · verificato · manca il collegamento fra i binari e i loro sorgenti esatti.**
    - **Cosa serve**: offerta o copia dei sorgenti della glibc, di `libgcc_s` e `libatomic` e di Fluidify/Square, collegata dalla pagina di download e dalle licenze nell'app. Il binario di Spotify resta fuori dall'APK.
    - **Stato**: in lavorazione su `t3/fluidify-s8-licenze`.
11. **Minore · verificato · le liste del manifest controllano solo i nomi.**
    - **Il difetto**: un componente già elencato può diventare esportato, o perdere il suo permesso, senza che il controllo se ne accorga.
    - **Proposta**: confrontare anche `exported`, i permessi, le autorità e le concessioni URI.
    - **Dove**: `app/build.gradle.kts:445`.

## Le 11 correzioni di S1–S3

Tengono nel caso ordinario. Restano dei buchi:

| Correzione | Cosa resta |
|---|---|
| 2 | La scadenza non sopravvive a un riavvio o a «Riprova» |
| 3 | Restano scoperti l'account sconosciuto, l'uscita dall'account e la revoca selettiva |
| 4 | La cache si fida di data e dimensione |
| 8 | Un'interruzione fra file e metadati |
| 9 | Ritardo della politica e hash sbagliato durante il cambio di build |
| 10 | I callback di log e socket vanno legati alla generazione del processo |

## Rischi che restano, da spiegare agli utenti

- **Spotify può cambiare Soloist**, o una nuova versione di Android può fermarlo. In quel caso Fluidify torna a librespot.
- **Durante l'abbinamento** il telefono è visibile sulla Wi-Fi, con il nome del modello. Meglio usare una rete fidata.
- **La chiave** è cifrata sul telefono, ma all'avvio di Soloist serve in chiaro. Chi ha accesso privilegiato al telefono potrebbe vederla. Se succede, si revoca dal pannello di Spotify.
- **Un QR della Jam è un invito**: chi riceve il link o l'immagine può tentare di entrare. Il lettore di Google legge il QR senza dare a Fluidify il permesso della fotocamera.
- **Prima di condividere un report**, guardare cosa mostra lo screenshot.

## Chi corregge

- **Punti 2–9 e 11**: un agente Sol, partito il 5/12 (vedi STATO).
- **Punto 1**: aspetta la scelta di Alessio.
- **Punto 10**: il lavoro S8-licenze.
