# Prova 4.0 · Galaxy S25 con Alessio, 16 dicembre, seconda della sera (giro 6)

Scaletta scritta il 16/12 alle 20:27. Via dell'engine a build e telefono, fine al massimo alle 22:30. Operatore: l'orchestratore. **I tocchi li fa Alessio**; dal PC solo installazione, registri e controlli iniziali e finali.

Build: ramo `t3/fluidify-prova-s25-giro6`, commit `3781e1c8` (Soloist giro 6 `86fc48af`, AirPods giro 5 `ea864d48`, vetro `b1b872d1`, stato 4.0). Aggiornamento sul posto della `.e4` con `install -r --user 0`, senza `-d` né `-g`. `dev.pampa.fluidify` non si tocca.

## Regole di stasera

- Sempre `-s RFCY61FZDHW`. Mai `adb kill-server`, `connect` o `disconnect`.
- Niente `device_open` né pannello Dispositivi: fino alle 21:30 c'è una misura di fluidità sul Tab S9.
- Sul launcher di Alessio niente snapshot. Niente `wm`, utenti 10/150, `dumpsys notification`.
- Sotto il 20% di batteria si aspetta.
- Volume, cuffie, coda di Spotify e account li tocca solo Alessio.

## Prima e dopo

Per `.e4` e `dev.pampa.fluidify`: versione, `firstInstallTime`, SHA-256 di `base.apk`. Poi rotazione, dimensione del testo, spegnimento schermo (300 s), batteria, numero di pacchetti dell'utente 0 (673 alle 19:45), keyguard.

## Passi

| Passo | Alessio fa | Si guarda nel registro |
|---|---|---|
| 0 | Svuota la coda dall'app Spotify (le canzoni del giro 4 non sono riconoscibili) e si mette le AirPods | — |
| 1 · AirPods | Dopo l'aggiornamento **non** tocca «Riattiva»: apre Fluidify e la pagina AirPods | `Control access restored`, `Control started`; batteria e rumore da soli |
| 2 · Contratto di `set_queue` | Cerca una lista corta di brani, tocca il primo, lascia suonare 30 s | `S2 set_queue` una volta sola, poi `queue confirmed`, `confirmed rewritten`, `rejected` o `ignored`; `received` non cresce |
| 3 · Seconda scelta e Mix | Avanti, poi un altro brano della stessa lista, poi un Daily Mix e subito Avanti | Brano giusto, nessun residuo della ricerca |
| 4 · Coda a mano | In una playlist lunga, «Aggiungi alla coda», poi Avanti | `S2 truncated` e ritorno a librespot: atteso dalla revisione Opus (problema 1) |
| 5 · Vetro | Impostazioni con una copertina colorata, in chiaro e in scuro; pagina App; Account | A occhio: stacco dei gruppi in chiaro, colore di «Esci» e accento in scuro, interruttore spento, divisori, cursore. In scuro, la parte alta della pagina: il velo che la scurisce toglie troppo colore? |
| 6 · S2 spento, se resta tempo | Spegne «S2 · Collega il brano scelto», sceglie un brano di una ricerca, riaccende | Ritorno a librespot da 0:00, con suono |

Il passo 2 è quello che decide il giro 7 di Soloist. Se manca tempo si saltano il 4 e il 6, già spiegati dalle revisioni.
