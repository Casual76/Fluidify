# AirPods · Secondo intervento sulle prestazioni del 18 dicembre 2026

Richiesta di Alessio. Rendere più leggera la gestione delle cuffie senza peggiorare l'uso, poi riesaminare il codice e fare un confronto sul Galaxy S25 con una finestra dell'engine. Questo intervento prosegue il [primo giro sulle prestazioni](PRESTAZIONI-18-12.md).

## Cosa cambia

- **Pacchetti e gesti.** Il lettore riconosce le intestazioni direttamente sui dati ricevuti. Per una serie di messaggi non copia ogni volta tutto ciò che resta da leggere. Quando non c'è un osservatore diagnostico evita di costruire gli eventi di sola misura. La consegna ordinata dei campioni, le soglie e il riconoscimento del movimento della testa non cambiano. Il controllo eseguito prima del comando resta attivo.
- **Batteria.** Il salvataggio ricorda l'ultimo valore scritto con successo per una sola coppia di cuffie. Una lettura degli auricolari che lascia la custodia invariata non riscrive il dato. Anche a percentuale uguale una nuova lettura della custodia ha un orario nuovo e viene salvata. Dimenticare la coppia invalida il ricordo. Un errore di scrittura lascia possibile un nuovo tentativo.
- **Volume.** La schermata completa rilegge le disponibilità quando il volume diventa disponibile o scompare. I valori intermedi vanno direttamente al cursore in Automazioni, finché la pagina è visibile. La pressione dei tasti non rimanda un comando al telefono. Durante un'unica lettura delle sessioni audio esterne, il volume del telefono viene chiesto una volta sola. Il controllo della destinazione rimane attivo.
- **Schermata delle cuffie.** Le spiegazioni dei comandi non disponibili vengono caricate solo se servono e riutilizzate per la durata di quella lettura. Il calcolo della prossima scadenza della batteria non riparte a ogni cambiamento del volume. Allo scadere dei cinque minuti si aggiornano i dati e si passa alla scadenza successiva.

## Misure ripetibili sul PC

| Prova | Prima | Dopo |
| --- | ---: | ---: |
| Byte temporanei per campione singolo | 885 | 192 |
| Byte temporanei per campione con 32 messaggi nello stesso pacchetto | 1.936 | 258 |
| Salvataggi con una lettura della custodia e 40 aggiornamenti dei soli auricolari | 41 | 1 |

La prima prova misura i byte allocati dal decodificatore sul thread di test della JVM. Sono 8.192 campioni sintetici per scenario, dopo il riscaldamento. La seconda conta le chiamate al salvataggio, con un archivio simulato. Il primo tentativo di compilare il misuratore si è fermato perché le interfacce di gestione della JVM mancano dalle API Android. Il test usa ora le interfacce della JVM del PC solo quando sono disponibili.

Nel lotto `fy10-costo-prima` le due prove di costo sono fallite sul codice precedente. Dopo le modifiche `fy10-costo-dopo` ha superato 412 prove su 412. Dopo la separazione del volume, `fy10-e4-airpods` ha superato 649 prove su 649. Il secondo gruppo include il primo. Per 40 variazioni del volume disponibile la prova vede solo l'ingresso nella disponibilità. Il cursore reale in Compose passa dal 40% al 70% senza inviare comandi e scompare se il flusso non è più disponibile.

Questi numeri non misurano il consumo energetico, la RAM residente o i fotogrammi del telefono.

## Revisione indipendente

Il primo controllo ha esaminato la differenza da `22d3c24a` a `5312ffa0` e ha giudicato praticabile il confronto, con riserva su Soloist. Nessuna regressione certa individuata nelle modifiche alle AirPods. I quattro rilievi su riproduzione e avvio hanno dato luogo a cinque prove che fallivano sul codice esaminato, su 12 prove del lotto `fy10-riesame-prima`.

1. Un comando poteva partire dopo la pausa se questa arrivava durante il controllo della destinazione. Adesso si ricontrolla la selezione prima dell'ammissione e subito prima della chiamata nativa. Un comando già entrato nella chiamata nativa resta soggetto alla normale gestione della pausa.
2. Una modifica di Ripeti aggiorna la richiesta da riprovare. Se la coda o il tipo di riproduzione casuale cambiano dopo il rifiuto, la vecchia richiesta viene abbandonata. Il passaggio a librespot usa la coda corrente.
3. Il tempo di attesa senza conferma non deve risultare come riproduzione in corso. La prova verifica lo stato esposto a Media3, usato dalla cronologia, e il ritorno allo stato pronto alla conferma.
4. Quattro letture simultanee di una coda da 2.000 brani potevano avviare quattro decodifiche. Ora si condivide il lavoro sulla stessa identica versione dei dati. Dopo la lettura rimangono riferimenti deboli.

Nel lotto `fy10-riesame-dopo` sono passate 328 prove dell'app, comprese le cinque precedenti. Il ricontrollo ha segnalato tre casi ulteriori e il limite delle sole conferme di Spotify. Per le verifiche di questi casi sono stati usati il player e il motore reali con processo, connessione e ingresso audio simulati.

- Un'eco dello stesso brano arrivata troppo presto poteva far saltare il Play appena chiesto a un'altra posizione. Una perdita di connessione durante il controllo poteva trattenere una richiesta mai partita. Nei due casi la prova vedeva zero comandi al posto di uno. La richiesta è ora segnata come inviata solo all'ultimo controllo, subito prima della scrittura. Il rifiuto esplicito mantiene il proprio limite di tentativi anche se la connessione cambia.
- Togliendo dalla coda il brano in attesa, il successore ereditava i 123 ms della prova. Ora il successore parte dall'inizio.
- Il primo tentativo di misurare la cronologia non produceva campioni perché nella simulazione mancava il diritto di usare l'uscita audio. Corretta la configurazione della prova, il registratore reale su database in memoria contava 7 secondi anziché 3. La nuova verifica usa 4 secondi di sola conferma e 3 secondi dopo la prima scrittura PCM. La cronologia richiede ora la prima scrittura locale di Soloist per cominciare a contare. Non è una misura del volume udito né del tempo di trasferimento Bluetooth.

Il lotto `fy10-confini-dopo` ha superato 413 prove su 413, comprese le quattro di questo ricontrollo. La cronologia ha misurato i 3.000 ms attesi. Il controllo indipendente sulla differenza da `8fecb8ea` a `337c9ca6` ha ritenuto risolti i quattro casi segnalati e adatto il percorso normale al confronto. Ha inoltre indicato un caso combinato da provare, la rimozione della selezione mentre la connessione cade prima dell'invio.

Anche la combinazione è stata riprodotta. La prova `firstPlay404ReconnectBeforeAdmissionCannotReplayARemovedSelection` falliva perché il Play richiedeva ancora la seconda riga eliminata. In `6ce90842` la selezione eliminata viene scartata anche durante l'ammissione e la ripresa dopo una riconnessione ricontrolla le modifiche della coda. La prova verifica che nessun Play obsoleto raggiunga il trasporto, che il passaggio a librespot avvenga una volta sola e che la terza riga prenda il posto della seconda con posizione zero. Questo ultimo ritocco è stato controllato con la prova automatica dopo il ricontrollo del critico.

## Candidata di prova

Il lotto `fy10-s25-finale` su `6ce90842` ha generato la E4 con Soloist. Superati tutti i 540 test selezionati dell'app, compresi 200 in `SoloistLostListPlayerTest`. Nel modulo Soloist 274 superati e 15 di `SoloistGuardNativeTest` saltati perché richiedono Linux e un compilatore C. Cinque contratti Python su cinque superati. Totale 819 superati, 15 saltati e nessun fallimento. I lotti precedenti si sovrappongono a queste prove e non si sommano. Nel lotto finale la misura sul pacchetto singolo è stata 180 byte e su quello da 32 è rimasta 258 per campione. Queste piccole variazioni fra processi della JVM sono attese.

L'APK di prova pesa 68.950.616 byte. Stessi parametri e riuso del core ARM64 con registro del [giro precedente](PRESTAZIONI-18-12.md). Le 25 librerie native coincidono con l'APK di `e837c3df`. Firma verificata sul PC e corrispondente a E4 del giro 8. Il [copione](PROVE-S25-AIRPODS-10.md) riporta percorso, SHA-256 e condizioni. Nessuna modifica dell'engine, della libreria nativa di elaborazione audio o delle impostazioni di distribuzione.

## Come confrontare sul telefono

Il [copione S25](PROVE-S25-AIRPODS-10.md) richiede due serie confrontabili sulla sola E4, prima sull'installazione esistente e poi sulla candidata. `tools/measure-e4-frames.py` elabora sul PC i contatori salvati, senza interrogare il telefono. Sui dati della prova precedente ha restituito le misure già registrate di 75 fotogrammi lenti su 429 e 121 su 656 e ha respinto sette casi non validi. Questi sono controlli sullo strumento. Non sono nuovi risultati del telefono.
