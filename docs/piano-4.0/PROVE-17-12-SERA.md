# Prova 4.0 · Galaxy S25 con Alessio, 17 dicembre sera (versione unica)

Scaletta scritta il 17/12 alle 06:22. Sostituisce `PROVE-16-12-GIRO6.md`, mai eseguita. **Orario (sì di Alessio alle 07:23, anche prima se i tempi lo permettono):** nel pomeriggio, da quando torna (dopo le 14:00) e riattacca l'S25, con tutto finito e ripristinato **entro le 18:30**; oppure la sera verso le 19:50, dopo il post-check di FluidWeather. Se si comincerebbe dopo le 18:00, si passa alla sera. Operatore: l'orchestratore. **I tocchi li fa Alessio**; dal PC solo installazione, registri e controlli iniziali e finali.

**Build:** `C:\Users\casua\Documents\Fluidify-prove\fluidify-e4-cac76caf.apk`, 79.699.465 byte, SHA-256 `7ea8ca3f3dd633b981a17bdf70e5dad0c8c0dba5b571b987cd802a18d2653bf0`, firma `d7a409a3…497e`, registri nativi compresi. Ramo `t3/fluidify-prova-s25-giro7`, commit `cac76caf` = Soloist giro 7 `2a4d04ce` + AirPods giro 7 `b8408faa` + vetro `d046eef4` + stato 4.0. Aggiornamento sul posto della `.e4` con `install -r --user 0`, senza `-d` né `-g`. `dev.pampa.fluidify` non si tocca.

## Regole

- Sempre `-s RFCY61FZDHW`. Mai `adb kill-server`, `connect` o `disconnect`.
- **Pre-check dell'engine PASS alle 06:23.** **Partenza:** l'S25 è collegato e Alessio scrive «pronto» → messaggio all'engine con l'ora → l'engine legge lo stato e dà il VIA → solo allora si installa.
- **Pannello Dispositivi solo per il passo 5** (vetro). Negli altri passi resta chiuso: lo streaming dello schermo può toccare l'audio. `device_close` non lo ferma del tutto: prima dei passi 1–4 e 6–8 `ps -A -o ARGS | grep -c "[g]enymobile.scrcpy"` deve dare 0; se resta, si ferma solo quel processo.
- Sul launcher di Alessio niente snapshot. Niente `wm`, utenti 10/150, `dumpsys notification`.
- Sotto il 20% di batteria si aspetta.
- Volume, cuffie, coda di Spotify e account li tocca solo Alessio.

## Prima e dopo

`s25_check.sh prima` e `s25_check.sh dopo`: versione, `firstInstallTime` e SHA-256 di `base.apk` per `.e4` e `dev.pampa.fluidify`, rotazione, testo, spegnimento schermo, batteria, numero di pacchetti dell'utente 0, keyguard. I due esiti vanno all'engine con «S25 libero».

## Passi, in ordine di importanza

| Passo | Alessio fa | Si guarda |
|---|---|---|
| 0 | Svuota la coda dall'app Spotify, controlla che Ripeti sia spento, si mette le AirPods | — |
| 1 · AirPods | Dopo l'aggiornamento **non** tocca «Riattiva»: apre Fluidify e la pagina AirPods | Batteria e rumore tornano da soli. Registro `AirPods`: `Control access restored`, `Control started` |
| 2 · Risposta di Soloist | Fa partire una canzone qualsiasi, poi cerca un artista, filtro Brani, e tocca il primo risultato. **15 s senza toccare niente**, PC compreso | `S2 set_queue sending`, `delivery=`, ultima `queue read`, riga finale. Tabella in `correzioni/SOLOIST-SUONO.md`, «Come leggere il registro». `no picture from Connect` o `not sent`: ripetere |
| 3 · Lista e Mix | Avanti, poi un altro brano della ricerca, poi un Daily Mix e subito Avanti, due volte | Brani giusti, nessun residuo della ricerca, nessun silenzio |
| 4 · Coda a mano | In una playlist da oltre 80 brani, «Aggiungi alla coda», poi Avanti | Suona la canzone aggiunta, una volta sola, senza tornare a librespot. `connect=` accanto a `ws=`: si ferma a 80? |
| 5 · Vetro | Impostazioni con una copertina colorata, in scuro e in chiaro; App; Informazioni | Vedi sotto |
| 6 · Stop | Chiude la custodia e tocca subito Stop nella notifica, poi riapre la custodia. Alla fine «Riattiva» | Le cuffie restano ferme fino a «Riattiva» |
| 7 · Verifica e Home | Diagnostica › Verifica, poi subito Home | Rumore, batteria e pillola tornano da soli |
| 8 · se resta tempo | Pausa di 40 s e Play; chiusura e riapertura dell'app, poi il Daily Mix | Ripresa dallo stesso punto, nessun residuo |

Se manca tempo: 1, 2, 3 e 5 sono quelli che servono.

### Cosa chiedere ad Alessio sul vetro

Segnare le risposte come «su engine R38»: la R39 ha ritoccato il vetro leggibile, quindi la domanda 2 si riguarda dopo l'adozione, prima di cambiare i colori da noi.

1. In chiaro i riquadri si staccano abbastanza dallo sfondo, anche in basso?
2. In scuro «Esci» è quasi bianco invece che rosso, e gli interruttori sono sbiaditi: va bene o li vuole più colorati?
3. In scuro la parte alta della pagina è più scura: toglie troppo colore della canzone?
4. L'interruttore spento, i divisori e il cursore si vedono? Se la pista dell'interruttore spento non si distingue, la cattura va all'engine.

## Dopo la prova

- **Soloist accetta:** la seconda parte toglie quello che non serve più (per esempio il registro delle impronte, se gli UID restano uguali).
- **Soloist ignora o rifiuta:** si toglie `set_queue`, le liste interne restano a librespot, e si chiudono il rilievo 3 e la canzone a mano doppia.
