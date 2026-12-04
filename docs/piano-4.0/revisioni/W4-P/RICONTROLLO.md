# Ricontrollo delle correzioni di W4-P — critico Muse

- **Cosa**: le correzioni `241fb7af..ca526a7c` del ramo `t3/fluidify-riproduzione`.
- **Chi**: Muse Wonder Full 1.0 xhigh, partito il 4/12 alle 18:12 e finito verso le 18:18.
- **Fatto**:
  - letto il diff completo, le due revisioni e le risposte in «Dopo la revisione» di `RIPRODUZIONE.md`;
  - rieseguite le 4 classi di test nuove (corsa `fy-ricontrollo-rip-servizio2`, JBR 21): 28 test, 0 rossi.
- **Verdetto**: **si può unire**. Prima conviene fare due correzioni piccole e sicure: la guardia sullo specchio alla pausa della sfumatura e la scadenza sulle attese di pulizia. I due sospetti su Connect vanno in cima alle prove B27, A17 e A20.

## Esito punto per punto

| Punto | Esito | Perché |
|---|---|---|
| SOL 1 · C26 | corretto | Generazione più `queueLoadPending`. Play e pausa vengono letti all'invio, e la proiezione vecchia è bloccata |
| SOL 2 · sfumatura | corretto | La pausa torna sul looper del player. Senza audio confermato non parte nessuna sfumatura |
| SOL 3 · decisione vecchia | corretto | Selezione e conferma stanno sotto `runCurrent`, con un nuovo controllo delle revisioni di coda e comandi |
| SOL 4 · R10 al primo caricamento | corretto | `wantPlay` conta anche in BUFFERING. La notifica è forzata se il servizio non è in primo piano |
| SOL 5 · shuffle con Soloist | corretto | La lista arriva già nell'ordine d'ascolto, con `shuffling_context=false` e la ripetizione conservata |
| SOL 6 · R12, ritardi e zero | in parte | Le pressioni si fondono e la destinazione viene ricontrollata. Lo zero «assente» resta una stima basata sulle capacità del dispositivo |
| SOL 7 · lettura dopo l'uscita dall'account | corretto | Il ramo informativo sta dentro `accountFuture`, e il player resta intatto |
| SOL 8 · nome nei log | corretto | In Connect va il modello, e il messaggio nativo è neutro |
| MUSE 1 · decisione presa una volta | corretto | Viene rivalutata a ogni evento di player, rete e Connect. Una coda in pausa passa subito, restando in pausa |
| MUSE 2 · scadenza di 8 s | corretto | Durante il tentativo davanti c'è librespot. Se Soloist era già davanti, alla scadenza si torna a librespot |
| MUSE 3 · pausa scavalcata | corretto | Ogni comando di riproduzione ritira il tentativo, e una conferma arrivata tardi viene scartata |
| MUSE 4 · R10 con lo specchio | corretto | `isLocalPlaybackRequested` esclude lo specchio |
| MUSE 5 · ripresa informativa | corretto | Usa lo stesso controllo dell'account della ripresa vera |
| MUSE 6 · chi comanda | corretto | Comandano i controller fidati di Media3, lo stesso UID e lo stesso certificato. Android Auto è verificato, gli altri sono in sola lettura |
| MUSE 7 · avvio a freddo | corretto | Ricevitore condizionato, primo piano immediato e guardia a 15 s. Resta la prova A17 |
| MUSE 8 · fiducia dell'orologio | in parte | Il codice non è cambiato, per scelta. Tutto è rinviato alla prova A20 |
| MUSE 9 · `GET_DEVICE_INFO` | corretto | Il comando non esiste in Media3 1.11.1. Il `DeviceInfo` remoto viene pubblicato |
| MUSE 10 · API deprecate | in parte | Quattro sono aggiornate. AudioTrack e i processori audio sono rinviati e scritti in `DEBITO.md` |
| MUSE 11 · R13 ed emoji | corretto | Il modello è usato ovunque, e il taglio rispetta i grafemi (`\X`) |
| MUSE 12 · test di forma | corretto | Ora sono prove vere del servizio. C18 resta una prova delle frasi, ed è dichiarato |

## Difetti nuovi portati dalle correzioni

1. **Medio, sospetto** (`PlaybackService.kt:1121`).
   - **Il difetto**: il tentativo attiva il dispositivo Connect di Soloist mentre librespot suona. Se il cluster rimanda a librespot la proiezione di Soloist, librespot diventa «specchio» e il tentativo si ritira da solo. Gli altri client vedono il dispositivo attivo saltare avanti e indietro.
   - **Correzione**: ignorare le proiezioni di Soloist per tutta la durata del tentativo.
   - **Prova**: verificarlo in B27.
2. **Medio, sospetto** (`PlaybackService.kt:1162` e `:1052`).
   - **Il difetto**: la pulizia aspetta il worker di Soloist senza limite, e il worker può restare bloccato nella rete nativa. Dietro questa attesa restano la scelta del dispositivo e lo spegnimento di `keepSounding`.
   - **Correzione**: attese di 2–3 s, e `keepSounding(false)` anche allo scadere.
3. **Minore, verificato** (`SoloistLink.kt:403`).
   - **Il difetto**: la guardia «non mettere in pausa se sta specchiando» è caduta al momento della pausa.
   - **Correzione**: ricontrollare `!isMirroring` subito prima di `parked.pause()`.
4. **Minore, verificato** (`PlaybackService.kt:1090`).
   - **Il difetto**: un tentativo fallito viene dimenticato a ogni selezione nulla momentanea, quindi riparte un tentativo a ogni seek.
   - **Correzione**: dimenticarlo solo quando cambia la coda o arriva un comando.
5. **Minore, sospetto** (`PlaybackService.kt:2177` e il manifest).
   - **Il difetto**: la guardia dell'avvio a freddo conta i comandi, e una ripresa normale ne fa due. Il ricevitore chiede inoltre `MEDIA_CONTENT_CONTROL` a chi gli manda il tasto: se il tasto non arriva dal sistema, C25 smette di funzionare senza che nessuno se ne accorga.
   - **Correzione**: legare la guardia a «nessun play confermato entro 15 s».
   - **Prova**: verificarlo in A17.
6. **Minore, verificato** (`PlaybackService.kt:1013`).
   - **Il difetto**: un trasferimento esterno verso Soloist che arriva durante una pulizia va perso.
   - **Correzione**: ricontrollare anche `soloistActive` a fine pulizia.
7. **Minore, verificato** (`LibrespotPlayer.kt:792`).
   - **Il difetto**: in R12 due invii già partiti possono arrivare in ordine inverso, e per circa 2 s resta il volume precedente.
   - **Valutazione**: accettabile.
8. **Minore, sospetto** (`PlaybackService.kt:1108`).
   - **Il difetto**: se lo scambio di una coda in pausa fallisce dopo aver installato il candidato, il `catch` rilascia il player che è già davanti.

**Chi corregge**: i punti 1–6 e 8, e il permesso del ricevitore, sono stati passati alle 18:19 all'agente Sol del nome commerciale, nello stesso worktree. Il punto 7 si accetta e viene scritto in `RIPRODUZIONE.md`.
