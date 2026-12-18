# Galaxy S25 · Confronto E4 e AirPods del 18 dicembre 2026

**Il blocco del lettore è stato riprodotto sulla base e non si è ripresentato sulla nuova E4.** Il fotogramma più lento della prima apertura del menu cuffie è sceso da 100,27 a 62,79 ms. La mediana dei picchi delle tre riaperture è passata da 62,15 a 60,39 ms. La navigazione ha avuto risultati misti. Il confronto non dimostra un risparmio di batteria né una riduzione generale del consumo di memoria.

## Come si è svolto il confronto

[Copione](PROVE-S25-AIRPODS-10.md) e [modifiche, prove automatiche e revisione](AIRPODS-PRESTAZIONI-10.md). Due versioni debug di `dev.pampa.fluidify.e4` (31) con Fluid Engine R38 e lo stesso core audio ARM64. Sempre prima `3736bd83`, poi `6ce90842`. Un solo aggiornamento in posto della copia di prova, con lo stesso certificato e i dati mantenuti. Nessun azzeramento delle statistiche di Android, nessuna cancellazione dei dati. ADB diretto autorizzato sulla sola E4, senza streaming o riprese.

Durante la prima serie con i controlli arrestati la destinazione audio era l'altoparlante, senza riproduzione. Alessio ha quindi collegato le AirPods. Nella seconda serie con i controlli arrestati l'uscita è rimasta Bluetooth. Nelle due serie a controlli attivi le cuffie erano indossate e la sessione E4 risultava verificata, attiva e in stato `SUBSCRIBED`. Gesti della testa disattivati come trovati. I test sintetici del sensore non misurano il risparmio sul telefono.

## Menu AirPods del lettore

Quattro aperture in pausa per versione. Ogni picco è la durata massima di un fotogramma nel tratto nuovo di due letture sovrapposte di `gfxinfo framestats`. Si calcola sottraendo `IntendedVsync` da `FrameCompleted` per i fotogrammi conclusi con `Flags=0`. La misura comprende il tempo di attesa del fotogramma e non equivale alla latenza dal tocco. Le finestre hanno lunghezze leggermente diverse.

| Apertura | Prima, ms | Dopo, ms | Fotogrammi validi prima e dopo |
| --- | ---: | ---: | ---: |
| Prima | 100,27 | 62,79 | 67 e 97 |
| Riapertura 1 | 55,48 | 60,39 | 86 e 73 |
| Riapertura 2 | 62,15 | 51,22 | 104 e 78 |
| Riapertura 3 | 76,64 | 68,62 | 72 e 89 |

Una sola prima apertura per versione. Una delle tre riaperture ha avuto un picco superiore sulla nuova E4. Le otto aperture hanno mostrato i controlli di ascolto. In tutte, fino al primo fotogramma del menu, `FluidifyTrace` ha registrato zero ricomposizioni della radice e della capsula, una del contenitore del player e una del menu. Il valore degli auricolari nella Home nuova è passato dal 100% al 99% e il menu ha mostrato il 99%. La custodia è rimasta indicata come non aggiornata.

## Fotogrammi lenti secondo Android

I totali provengono dalle differenze dei contatori di processo per ciascuna scena. La mediana e il 95° percentile provengono dagli istogrammi delle stesse finestre. Per il menu si sommano i conteggi delle quattro aperture. Questi contatori comprendono anche fotogrammi che escono dalla finestra circolare dei tempi individuali. Valori più bassi sono preferibili.

| Scena | Prima, lenti su totale | Dopo, lenti su totale | Mediana prima → dopo | 95° prima → dopo |
| --- | ---: | ---: | ---: | ---: |
| Menu AirPods | 64/394 (16,24%) | 56/390 (14,36%) | 15 → 15 ms | 40 → 34 ms |
| Home ↔ Libreria con controlli attivi | 92/435 (21,15%) | 97/426 (22,77%) | 14 → 17 ms | 61 → 57 ms |
| Scorrimento Home con controlli attivi | 71/477 (14,88%) | 62/504 (12,30%) | 13 → 14 ms | 53 → 44 ms |
| Apertura lettore | 18/132 (13,64%) | 23/125 (18,40%) | 11 → 11 ms | 150 → 129 ms |
| Apertura coda | 15/58 (25,86%) | 16/68 (23,53%) | 12 → 12 ms | 48 → 53 ms |
| Scorrimento coda | 29/230 (12,61%) | 20/190 (10,53%) | 15 → 12 ms | 44 → 25 ms |
| Home ↔ Libreria con controlli arrestati | 106/423 (25,06%) | 95/366 (25,96%) | 13 → 17,5 ms | 69 → 73 ms |
| Scorrimento Home con controlli arrestati | 87/499 (17,43%) | 83/400 (20,75%) | 13 → 14 ms | 57 → 61 ms |
| Breve Play e pausa | 60/583 (10,29%) | 58/534 (10,86%) | 11 → 11 ms | 38 → 46 ms |

Per ogni condizione tre andate e ritorni fra Home e Libreria e due scorrimenti di andata e ritorno in Home. Il telefono era più caldo nella seconda metà. Il livello termico Android è rimasto a zero ai controlli. Una lettura SKIN è rimasta fissa a 37,7 °C, mentre l'altra variava. La prova non separa il costo del vetro da quello dell'app e non riguarda le versioni successive dell'engine. Le differenze sfavorevoli nei cambi di scheda e nell'apertura del lettore meritano una misura dedicata prima di dichiarare migliorata tutta l'app.

**Difetto della coda.** Con gli stessi due scorrimenti, sulla base il bordo superiore dell'area AirPods è rimasto a 241 px anziché 119 px anche alla seconda lettura e dopo la chiusura del pannello. Sono serviti due Indietro per tornare alla Home. Sulla nuova E4 è rimasto a 119 px durante entrambe le letture successive al gesto e dopo la chiusura del pannello. Nessun brano spostato o rimosso.

## Avvio e riposo

| Avvio misurato da Android | Prima | Dopo |
| --- | ---: | ---: |
| Primo della serie | 1.908 ms, COLD | 1.706 ms, WARM dopo aggiornamento |
| Ripetizione a processo freddo 1 | 1.460 ms | 1.514 ms |
| Ripetizione a processo freddo 2 | 1.443 ms | 1.411 ms |

La prima riga confronta due tipi di avvio diversi e va esclusa dal confronto. Le due ripetizioni confrontabili danno 1.451,5 ms e 1.462,5 ms in media. Nessun vantaggio dimostrato. Non è stato simulato un primo avvio senza dati.

| Riposo in Home | Tempo campionato | CPU del processo in tick | Memoria PSS iniziale → finale |
| --- | ---: | ---: | ---: |
| Prima, arrestati | 20,50 s | 16 | 489,4 → 475,8 MiB |
| Prima, attivi | 20,48 s | 16 | 548,0 → 532,2 MiB |
| Dopo, arrestati | 20,47 s | 19 | 494,7 → 470,4 MiB |
| Dopo, attivi | 20,44 s | 19 | 568,2 → 532,5 MiB |

La CPU è la differenza dei contatori utente e sistema del processo. In ciascuna versione le due finestre hanno lo stesso incremento, a controlli arrestati e attivi. Una sola finestra per condizione non permette stime di autonomia. La PSS dipende anche dalle pagine condivise, dalle schermate aperte e dalla memoria spostata da Android.

## Audio e ripristino

- Prima di ogni Play, autorizzazione di Alessio e controllo dell'uscita A2DP e di chi suona. Unica traccia attiva attribuita a E4 in tutti e tre gli ascolti. Primo ascolto sulla base confermato regolare. Il secondo, sulla candidata, era incerto per Alessio. A sua richiesta, con un nuovo VIA e senza reinstallare, un'ulteriore prova sulla candidata ha dato ascolto regolare confermato. Nessun cambio di volume o brano richiesto. L'ascolto ha fatto avanzare la posizione di circa dieci secondi complessivi. Non è stato provocato un errore 404 reale di Spotify.
- S25 libero alle 19:05:52 dopo il confronto. Batteria dal 34% al 30% con USB, temperatura della batteria da 24,7 a 30,6 °C. All'uscita dalla ripetizione alle 19:09:57, batteria al 28%, 31,4 °C. Questi valori includono schermo, installazione, USB e prove.
- Libreria, pausa, controlli E4 arrestati, stato `CLOSED` e servizio cuffie assente, come all'inizio. Bluetooth rimasto acceso. Le AirPods restano l'uscita scelta da Alessio. Densità 420, testo 1, tastiera, rotazione, tema, timeout e numero di pacchetti invariati fra i due controlli del confronto. Nessuna interazione con la copia personale. L'engine ha confermato l'impronta della nuova E4 nel controllo successivo.

## Materiale riproducibile

Sul PC, cartella `C:\Users\casua\Documents\Fluidify-prove\18-12-airpods10\sintesi`. I file `MENU.md` e `GFX.csv` raccolgono solo le misure. Nella cartella superiore i file con prefisso `a-` riguardano la base e quelli con `b-` la candidata. Lo script `tools/measure-e4-frames.py` accetta coppie di file di contatori e, con `--peak`, due file di tempi individuali. Senza nuove letture sul telefono è possibile ricalcolare tutti i picchi.
