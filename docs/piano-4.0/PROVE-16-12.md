# Prova 4.0 · Galaxy S25 con Alessio e AirPods, 16 dicembre

Si parte solo con il VIA dell'engine, che dà anche l'ora di fine (circa 60 minuti). Operatore: l'orchestratore (Claude primario). APK: `C:\Users\casua\Documents\Fluidify-prove\fluidify-e4-e9604857.apk` (68.727.520 byte, SHA-256 `ca5e1d62…7a36f`, firma `d7a409a3…`), con i giri 2 di Soloist e AirPods uniti. Aggiornamento in posto: `install -r --user 0`, senza `-d` né `-g`. La `.e4` di ieri ha Soloist collegato e gli AirPods collegati nell'app.

## Passi

| Passo | Cosa si guarda |
|---|---|
| P0 | Partenza: `device_open`, schermo sbloccato, valori annotati (densità, carattere, tastiera, tema, rotazione, refresh, zen, lingua, volume), `dev.pampa.fluidify` annotata e mai toccata. Installazione in posto e hash di `base.apk`. Registro della sola `.e4` (`--uid`, `-T 1`). App aperta per nome (`am start -n dev.pampa.fluidify.e4/dev.lelonio.square.ui.MainActivity`) |
| P1 | **Soloist suona.** Play di una playlist vera (Daily Mix): si sente negli AirPods (lo dice Alessio), badge FLAC, nessun `ConductorImpl::pause` subito dopo `playing`, una sola richiesta di focus in `dumpsys audio`. Due minuti di ascolto |
| P2 | **Coda di Fluidify.** Riaprire una coda ripresa da Fluidify (Play dal mini player dopo un riavvio dell'app): nessun `rejecting play request` né `playback_error`; alla fine del brano parte il successivo; Avanti e Indietro |
| P3 | **Pausa e ripresa.** Pausa due minuti, poi Play: riparte lo stesso brano dallo stesso punto |
| P4 | **AirPods automatici.** Gli AirPods sono già collegati all'app da ieri: il menu delle cuffie compare da solo, la pillola non si sovrappone al titolo né al badge, «Rilevamento conversazione» senza frase sotto, etichette leggibili, anelli della batteria pieni. Se Alessio vuole: AirPods nella custodia e di nuovo nelle orecchie, il menu torna da solo |
| P5 | **Testi e ritocchi.** Impostazioni › App con meno testo; voce Soloist col suo sottotitolo; hindi: il titolo rimpicciolito non mostra «•••»; Daily Mix senza «Rimuovi dalla playlist»; mini player con l'artista |
| PR | Ripristino: pausa, lingua «Lingua del telefono», valori di P0 verificati, `dev.pampa.fluidify` intatta, `.e4` tenuta, `device_close(shutdown=false)`, «S25 libero» con l'ora all'engine |

## Regole (engine, 16/12)

Sempre `--user 0`. Mai `wm`, mai gli utenti 10/150, niente `dumpsys notification`. Niente foglio di condivisione né scelta in «Apri con». Niente Home del launcher e niente catture col launcher davanti. Campi senza autofill; se compare Proton Pass si chiude senza salvare. `BLUETOOTH_CONNECT` e simili solo col sì di Alessio in quel momento. Volume e cuffie li tocca Alessio. Mai il tasto di accensione.
