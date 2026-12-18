# Brani scaricati e Soloist

## Implementazione del 18 dicembre 2026

Codice `3d4a8291` su Fluid Engine R38. In **Impostazioni → Riproduzione**, con Soloist abilitato, **Preferisci Soloist anche per i brani scaricati** offre tre scelte. Alessio ha scelto **Solo su Wi-Fi** come valore iniziale anche per chi aggiorna. La scelta resta memorizzata. I download non sono modificati.

Su Wi-Fi con Internet verificato, senza tariffa a consumo e fuori roaming, il brano scaricato può passare a Soloist. «Sempre quando online» permette anche i dati mobili. «Mai» dà precedenza alla copia sul telefono. Le tre opzioni riguardano solo i brani scaricati. La qualità audio rimane quella impostata per la rete. Il formato effettivo si legge nel lettore.

Se la prima indicazione della rete arriva in ritardo, Fluidify può iniziare dalla copia sul telefono. Quando passa dalla copia già in ascolto a Soloist aspetta la conferma del brano e dell’audio. Se la rete smette di essere consentita, il servizio torna alla copia locale. Il ritorno del Wi-Fi durante lo stesso ascolto non forza un secondo passaggio. Una nuova selezione o una modifica esplicita della preferenza permette di riprovare.

La pagina **Soloist** mostra **Cache di Soloist** e lo spazio occupato. Si può svuotarla con conferma a processo fermo. Se è occupata, la schermata suggerisce di riprovare a motore fermo o passare in modalità offline. La cache temporanea non offre un secondo archivio per l’ascolto offline.

Le prove dell’implementazione sono in `PlaybackServiceReviewTest`, `SoloistLosslessUiTest`, `SoloistPolicyTest`, `SoloistEngineTest` e `SoloistScreensTest`. Nel test a freddo il primo passaggio non scattava quando la rete inizialmente non era nota. La prova è passata dopo aver separato la prima osservazione da un effettivo rientro del Wi-Fi. Il test della finestra di conferma della cache usa una cartella nativa vuota nell’ambiente Robolectric. Restano da verificare su un telefono la continuità del suono e il traffico effettivo, incluso l’eventuale precaricamento di Spotify.

## Ricerca precedente

Ricerca del 18 dicembre 2026 sulla versione `7ed15757`. Le prove sul PC usano dati sintetici. Il laboratorio descritto sotto caratterizza il comportamento precedente. Per ripeterlo usare solo la base della ricerca con i file di prova aggiunti nel commit `8690050a`.

## Proposta per Alessio

Conservare il download di Fluidify come copia offline. Quando la rete lo permette, chiedere a Soloist di suonare lo stesso brano alla qualità scelta per quella rete. In questo modo è possibile ascoltare in FLAC anche se il brano è già sul telefono. I download esistenti restano utilizzabili e non occorre aggiornarli.

In Riproduzione, accanto alla qualità di Soloist, aggiungerei **«Usa Soloist anche per i brani scaricati»**. Per la prova di Alessio sceglierei **Solo su Wi-Fi**.

| Scelta | Brano scaricato | Quando si usa la copia sul telefono |
| --- | --- | --- |
| Solo su Wi-Fi | Soloist su Wi-Fi con accesso a Internet confermato, fuori roaming e senza tariffa a consumo | Dati mobili, hotspot a consumo, rete incerta o assente |
| Sempre quando online | Soloist anche con dati mobili, alla qualità scelta per quella rete | Offline o Soloist inutilizzabile |
| Mai | Lettore di Fluidify | Sempre |

Per tutte le scelte valgono la modalità offline manuale, l'assenza di sessione, la rete troppo lenta, i controlli dell'account e l'eventuale disattivazione di Soloist. I file locali restano locali. I brani senza download seguono la scelta normale. Se la copia offline manca o è illeggibile e la rete è vietata, avvisare e non avviare traffico per recuperarla.

La qualità resta indipendente. Oggi «Automatica» punta al lossless sulle reti senza tariffa a consumo, a Molto alta sui dati e a Normale in roaming o con risparmio dati. Una scelta manuale prevale. Nessuna promessa di FLAC per un brano prima della conferma del formato effettivo. Gli effetti del lettore integrato restano disponibili solo sul percorso che li supporta.

## Che cosa consentono i due lettori

- **Spotify ufficiale.** [Spotify spiega come aggiornare i download a Lossless](https://support.spotify.com/it/article/lossless-audio-quality/). La funzione riguarda i download gestiti dalla sua app.
- **Soloist.** La [documentazione sui comandi](https://developer.spotify.com/personal/documentation/soloist/reference/websocket-api) e quella di [soloist ctl](https://developer.spotify.com/personal/documentation/soloist/reference/soloist-ctl) permettono di gestire la riproduzione e la coda. Non documentano come scaricare un brano offline, mantenerlo in cache, verificarne la presenza o richiederlo soltanto dalla cache. La [documentazione sulla memoria](https://developer.spotify.com/personal/documentation/soloist/reference/command-line) consente di scegliere cartella e limite per la cache temporanea.
- **Librespot.** Per la serie 0.8 usata dal progetto, i manutentori [escludono il supporto a Spotify Lossless](https://github.com/librespot-org/librespot/issues/1583) e [lo confermano per la versione 0.8](https://github.com/librespot-org/librespot/discussions/1685). Il [codice Rust](../../../native/src/downloads.rs) sa riconoscere i nomi dei formati FLAC. La funzione `preferred_formats` richiede Ogg o MP3. Le [scelte di download](../../../app/src/main/java/dev/lelonio/square/data/DownloadSettingsStore.kt) sono 96, 160 e 320 kbps. Ricodificare una di queste copie in FLAC occuperebbe più spazio senza recuperare le informazioni perse.

## Memoria e consumo dati

Fluidify già passa a Soloist una [quota calcolata all'avvio](../../../soloist/src/main/java/dev/lelonio/square/playback/soloist/SoloistPolicy.kt) del 10% dello spazio libero, tra 300 e 2.048 MiB. Soloist può usare meno spazio o liberarlo. Fluidify non lo riserva in anticipo. La cartella privata `files/soloist/cache` sopravvive a un normale arresto del motore. [Dimenticare il collegamento](../../../soloist/src/main/java/dev/lelonio/square/playback/soloist/SoloistEngine.kt) elimina anche questa cache. Il programma scaricato per eseguire Soloist, la cache di ascolto e le copie offline sono tre cose diverse.

Terrei il limite attuale. Lascerei che Soloist riusi quello che conserva durante gli ascolti normali, senza far partire canzoni in sottofondo per riempire la cache. Una cache vuota con Wi-Fi consentito può comportare nuovo traffico. Con rete vietata si va direttamente sul download. L'app non può decidere in base alla presenza di un brano nella cache.

Mostrerei separatamente **Download** e **Cache di Soloist**. La voce per liberare spazio dovrebbe agire sulla sola cache, con il processo fermo, lasciando intatti abbinamento e download. Leggere la dimensione solo entrando nella schermata Memoria, fuori dal thread dell'interfaccia. Aumenterei il limite solo dopo aver misurato un vantaggio negli ascolti ripetuti.

## Che cosa ho provato

Il [servizio di Fluidify](../../../app/src/main/java/dev/lelonio/square/playback/PlaybackService.kt) e i suoi lettori girano su Robolectric. I brani, l’account, lo stato della rete, il canale di controllo e la conferma dei pacchetti audio sono simulati. Il test propone una scelta al servizio senza alterare l’archivio dei download. Non ha avviato il binario di Soloist né riprodotto musica. Nessuna misura dei byte, della continuità all'orecchio o della durata della cache.

| Prova | Risultato |
| --- | --- |
| 01, selezione di un download nella versione attuale | La copia locale ha la precedenza anche se Soloist è pronto. |
| 02, brano in streaming e poi Avanti verso un download | Il controllo sul brano vorrebbe la copia locale, ma la sessione resta su Soloist. |
| 03 e 04, prima parte la copia locale | Il lettore locale rimane attivo fino alla conferma del brano e di nuovi pacchetti audio. Se la prova di Soloist resta muta per otto secondi, il lettore locale continua. |
| 05, passaggio a rete a consumo | Cambiare solo la preferenza del brano lascia Soloist attivo. Forzare la perdita della disponibilità globale del motore fa rientrare il lettore locale, ma sarebbe sbagliato disabilitare Soloist per le canzoni senza download. |
| 06, regola proposta | Dodici combinazioni fra scelte, Wi-Fi, rete a consumo, dati, roaming, assenza di Internet e modalità offline. Verificate scelta iniziale e richiesta di avvio del motore. |
| 07, scelta dopo Avanti | Il ritorno funziona ma una richiesta Play verso Soloist è già partita. Il primo esperimento che ne esigeva zero è fallito. La prova conservata riproduce e conta quella richiesta prima del rientro. |
| 08, 09 e 10, rientro esplicito sul brano corrente | Rete a consumo durante l'ascolto, cambio di rete in pausa e passaggio simulato al brano seguente. Conservati tutti e tre i brani in ordine, indice, intenzione di ascolto e posizione entro 500 ms, senza spegnere la disponibilità globale di Soloist. |
| 11, scelta prima di Avanti | Sulla stessa lista semplice, una sola richiesta di caricamento al lettore locale per il terzo brano a zero. Nessun Play al mittente Soloist osservato nella finestra di prova. |

Il cambio tardivo della prova 07 rimane un controesempio. La prova 11 rispetta il criterio originale scegliendo la destinazione prima del comando. La simulazione non garantisce che una coda gestita dal server non abbia già precaricato parte della canzone successiva.

### Come ripetere sul PC

L'[inizializzazione di prova](prova-cache/prova.init.gradle) genera una seconda classe di test dalla configurazione di [PlaybackServiceReviewTest](../../../app/src/test/java/dev/lelonio/square/playback/PlaybackServiceReviewTest.kt) con [undici casi aggiuntivi](prova-cache/prove.kt.inc). Si attiva solo con `-I`. I casi che descrivono il difetto sono riferiti alla base indicata in testa. Quando si implementa la preferenza, occorre trasformarli in verifiche del risultato desiderato.

Argomenti aggiuntivi del lotto Gradle tramite la coda condivisa del PC, con i parametri usuali del progetto e senza cache di build.

```text
-Pfluidify.soloist=true -I docs/piano-4.0/soloist/prova-cache/prova.init.gradle :soloist:testDebugUnitTest --tests "*SoloistPolicyTest" --tests "*SoloistQualityTest" :app:testDebugUnitTest --tests "*DownloadRouteProbeTest.probe*" --tests "*PlaybackServiceReviewTest" --tests "*SoloistReconnectPlayerTest"
```

Ultimo lotto `fy-cache-ricerca-18` completato con 93 prove superate e nessuna esclusa. Le 11 prove di ricerca comprendono sia i limiti riscontrati nella versione attuale sia la simulazione della proposta. Le altre 82 riguardano il servizio, la riconnessione, le regole del lettore e la qualità. Le prove 07 e 11 distinguono la richiesta inviata con la vecchia sequenza dal risultato ottenuto anticipando la scelta.

## Come implementerei la preferenza

1. **Una sola decisione per brano.** Separare la presenza del file dal lettore scelto. Riutilizzare la decisione in [SoloistLink](../../../app/src/main/java/dev/lelonio/square/playback/SoloistLink.kt), per l'avvio, il cambio di brano, il ritorno dal PC e la pagina «Suona con». Oggi [la pagina](../../../app/src/main/java/dev/lelonio/square/ui/soloist/SoloistSetup.kt) legge la disponibilità del motore senza sapere se il brano in corso è un download. Mostrare il motivo concreto, per esempio «Suona un brano scaricato». Niente letture del disco a ogni fotogramma.
2. **Evitare il silenzio.** Usare subito una copia valida se Soloist sta partendo o si è bloccato. Tenere il passaggio già esistente che attende brano e audio confermati prima di fermare la copia locale. Se un tentativo fallisce, evitare di ripeterlo in ciclo sulla stessa selezione.
3. **Controllare l'uscita dalla rete consentita.** Verificare trasporto Wi-Fi, connettività convalidata, rete senza tariffazione e assenza di roaming. [Android distingue tipo di rete e costi](https://developer.android.com/develop/connectivity/network-ops/reading-network-state). Considerare anche le reti che cambiano costo senza disconnettersi. Annullare la prova in corso e rientrare sul download, rispettando la pausa. Al ritorno del Wi-Fi durante lo stesso brano, aspettare il successivo per evitare passaggi ripetuti. Nessuna garanzia di traffico nullo durante un cambio di rete.
4. **Coda mista.** Per Avanti, Indietro e selezione diretta decidere prima di chiedere il brano. Per un passaggio deciso da Spotify verificare la destinazione appena nota. Conservare ripetizione, ordine casuale, voci manuali e duplicati. Se un altro dispositivo ha preso la riproduzione, non richiamarla sul telefono.
5. **Verifica su dispositivo prima di proporre la funzione.** Con una copia di prova, misurare il traffico totale dell'app durante due ascolti dello stesso brano e un controllo a riposo, a parità di qualità effettiva, rete e durata. Annotare dimensione della cache, tempo al primo suono e interruzioni. Ripetere dopo un normale riavvio e senza rete usando la copia offline. Provare anche un cambio di rete durante Avanti, un comando dalle cuffie, la pausa durante il passaggio e una playlist gestita dal PC. Queste verifiche sono ancora da fare.
