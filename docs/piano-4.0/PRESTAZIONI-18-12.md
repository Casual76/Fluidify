# Fluidify · Primo Play, coda e prestazioni del 18 dicembre 2026

Il punto di partenza è la [prova del Galaxy S25](ESITI-18-12.md). Le misure di questo giro provengono dal PC. Le prove usano dati sintetici, Compose, Robolectric e un dispositivo Soloist simulato. Non è stato eseguito il binario di Spotify. Il telefono, gli account e la copia personale di Fluidify sono rimasti intatti.

## Le due correzioni

- **Primo Play con Soloist** (`7b33d039`). Sul telefono era arrivato un 404 di Connect subito dopo la partenza del motore. Una registrazione ancora in corso è una spiegazione possibile. Solo con il 404 esplicito, nei primi 10 secondi, l'app può riprovare lo stesso Play dopo 400 ms e poi dopo altri 900 ms. Conserva brano, posizione, lista e Ripeti. Un altro brano, Pausa o una scelta sul PC interrompono il tentativo. Si ricontrollano disponibilità, account, dispositivo e connessione. Rimane il passaggio a librespot in caso di rifiuto. Un errore generico, un timeout o un numero 404 nei tempi di risposta non fanno ripetere il comando.
- **Lettore a metà durante lo scorrimento** (`c84f0b08`). Dopo il rilascio, l'inerzia della coda che arrivava in cima poteva riaprire un trascinamento senza più nessuno che lo terminasse. La prova ha riprodotto uno spostamento residuo di 125 pixel. Ora conta il movimento del dito. Si può ancora invertire il gesto e il rilascio viene gestito anche quando l'ultimo movimento deve ancora essere disegnato.

La prima corsa sui due difetti ha avuto 6 errori su 7 prove. Il caso di controllo del rifiuto 403 era già corretto. Dopo il primo intervento sono passate 10 prove su 10. Poi sono stati aggiunti controlli sui casi limite.

## Quanto lavoro si evita

| Scenario riproducibile | Esito sul PC | Prova |
| --- | --- | --- |
| Apertura di una coda stabile di 500 brani | 2.002 letture di righe prima, 500 dopo. Restano tutte le righe nello stesso ordine e 90.000 secondi di durata | `PlaybackCoherenceTest.openingAStableQueueReadsEachRowOnce` |
| Sette fonti di stato delle cuffie | Una lettura iniziale. Durante una lettura bloccata, 30 serie di 7 aggiornamenti richiedono un'unica rilettura finale. Dopo la raffica ogni fonte può ancora aggiornare la schermata | `AirPodsScreenObservationTest` |
| 40 avvisi del lettore prima che Android esegua la lettura | Una lettura. Una pausa manuale durante la raffica conserva la precedenza sull'automazione | `Corrective8MediaRuntimeTest.aBurstRereadsOnceAndManualPauseStillRevokesResume` |
| Lettore locale da solo | Zero richieste sulla destinazione audio delle altre app. Alla comparsa di un altro lettore il controllo torna attivo | `ExternalBestEffortProviderTest.noOtherSessionSkipsTopologyAndRevokesThePreviousTarget` |
| 20 cambi di volume e diagnostica | Zero ricomposizioni aggiuntive dei due osservatori Compose di titolo e batteria. Carica scaduta e revoca del permesso aggiornano ancora i dati visibili | `AirPodsCapsuleInvalidationTest` |
| Tema e animazione chiedono la stessa copertina | Una lettura della nuova immagine. Se si chiude la prima pagina mentre carica, la pagina superstite può completare il lavoro | `ArtworkColorTest` |
| Tre letture della stessa coda salvata, 2.000 brani mescolati | Riutilizzo della stessa decodifica finché presente. Cambio di indice, file malformato e cancellazione sono riconosciuti | `I05PlaybackPersistenceRegressionTest.startupSharesOnlyTheSameSavedQueueAndNeverTheCallersList` |

I conteggi riguardano operazioni specifiche. Non sono percentuali di fotogrammi guadagnati, memoria risparmiata o autonomia. La prova della batteria osserva i dati letti da Compose, senza misurare il costo grafico del disegno sul telefono.

## Avvio e passaggi rapidi

- `1fe98694` raggruppa le richieste di lettura delle AirPods. I comandi, le conferme e gli eventi di inserimento o rimozione restano separati. La Home segue lo spazio effettivo per le cuffie mentre si sposta la pagina. Le raccolte di Wrapped si preparano solo quando serve la relativa scheda, anche durante l'uscita.
- `8df1446e` evita due elaborazioni della stessa copertina. Mantiene i colori precedenti durante l'attesa, rispetta la cancellazione e consente di riprovare dopo un errore.
- `e837c3df` lascia il primo caricamento della libreria e la verifica dei download al componente che segue l'account. Il cambio di stato offline continua ad aggiornare la libreria. La schermata della Libreria ordinava due volte gli stessi dati e ora conserva il solo ordinamento usato dalle pagine in transizione. Gli osservatori di download e preferiti riutilizzano la stessa sorgente.
- La lettura della coda salvata parte in anticipo fuori dal thread grafico. La cache usa riferimenti deboli e verifica il valore effettivo a ogni lettura. Se è stata liberata, la lettura anticipata è ancora in corso o la coda cambia, può servire una nuova decodifica. La coda visualizzata raccoglie righe, durata e inizio del ciclo nello stesso passaggio. All'aggancio del lettore si ricontrollano identità, ordine e stato prima di riutilizzare i dati.

## Prove automatiche e pacchetto E4

- Il lotto finale `fy9-e4-finale` su `e837c3df` ha completato la compilazione di E4 con Soloist e i test mirati. App 666 riusciti su 666 in 57 classi. Modulo Soloist 274 riusciti e 15 saltati su 289. Le 15 prove di `SoloistGuardNativeTest` richiedono Linux e un compilatore C. I relativi sorgenti sono invariati. Altri 5 controlli Python su 5 passati in `test_soloist_contracts.py`. Totale del giro finale 945 riusciti, 15 saltati, nessun errore. I lotti intermedi da 398 e 304 hanno prove in comune con quello finale e non si sommano.
- Si tratta di test mirati. Restano da fare la revisione indipendente di questo giro, la prova fisica e il controllo della versione di distribuzione. Non sono state eseguite la suite completa dell'app, la pubblicazione, l'installazione o prove di rete.
- I parametri per una rigenerazione ordinaria tramite coda Gradle sono `:app:assembleDebug -Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a -Pfluidify.nativeLog=true`. In questo giro, verificata l'identità di `core` e `native` rispetto a `3736bd83`, una configurazione Gradle temporanea ha riutilizzato i due risultati ARM64 di Cargo di quel checkout. Il core con registro nell'APK coincide byte per byte con quello provato sul telefono. Le librerie di supporto di Soloist coincidono.
- Il confronto dei sorgenti C e C++ e delle intestazioni ha trovato uguali 1.569 file di Bungee e 3 file del ponte dell'app, a parità di fine riga. Sono state ricompilate le due librerie C++ per entrambe le architetture. Nel confronto delle sezioni ELF di `libairpods_socket.so` cambia solo l'identificativo di compilazione. In `libspotstretch.so` cambiano anche i percorsi assoluti, gli indirizzi e byte di codice. Il confronto non dimostra l'identità binaria di quella libreria.
- Il registro nativo di E4 serve al confronto con il giro 8. La versione per il pubblico rimane esclusa.
- Il lotto `fy9-e4-compatta` ha rigenerato il pacchetto evitando gli spazi vuoti lasciati dagli aggiornamenti incrementali. La dimensione è passata da 76.804.286 byte a 68.942.736 byte per lo stesso codice. Il contenuto di ogni singola voce è stato confrontato con SHA-256, 534 su 534 identiche. Il vantaggio riguarda il file di prova, senza modifiche alla configurazione di distribuzione.

La copia verificata è `C:\Users\casua\Documents\Fluidify-prove\fluidify-e4-e837c3df.apk`. Il pacchetto è `dev.pampa.fluidify.e4` versione 2.1.0-beta.7 (31), debug. Firma verificata con `apksigner` e stesso certificato di E4 del giro 8. SHA-256 dell'APK `afb006ccbb924e5a82198762ff03983eff4e81555bb94d9e72e073f866bd30a3`.

## Verifica su S25 ancora da fare

Solo in una nuova finestra assegnata dall'engine, con file e firma ricontrollati. La prova precedente è chiusa. Nessuna cancellazione dei dati per simulare una prima installazione.

1. Confrontare la stessa copia E4 in condizioni simili di temperatura, carica, rete, durata della coda e versione di Android. Misurare separatamente partenza a processo fermo, riapertura e primo ingresso nel player. Per un primo avvio senza dati serve un ambiente di prova separato.
2. Con e senza AirPods, ripetere Home, Libreria, ricerca e ritorno rapido da una playlist. Separare la prima apertura del menu cuffie dalle successive. Senza registrazione, confrontare fotogrammi lenti e 95° percentile con lo stesso copione e più ripetizioni. Segnare le eventuali differenze di carico.
3. Controllare che la batteria si aggiorni, che il volume manuale sia rispettato e che il telefono non riparta dopo una pausa manuale. Ripetere lo scorrimento veloce della coda fino in cima e l'inversione con il dito appoggiato.
4. Con il consenso di Alessio alla riproduzione e verificata la destinazione audio, riprovare la ricerca con Ripeti sul primo Play di Soloist. Controllare che non riparta due volte, anche con una scelta successiva dal PC. Se Connect non risponde più con 404, quel ramo resta verificato solo nella simulazione.
