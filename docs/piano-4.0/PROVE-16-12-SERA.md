# Prova 4.0 · Galaxy S25 con Alessio e AirPods, 16 dicembre sera (giro 4)

Si parte solo con il VIA dell'engine: l'orario lo decide Alessio. Dalle 18:00 alle 22:10 l'S25 serve alle prove dell'orologio. Durata circa 40 minuti. Operatore: l'orchestratore (Claude primario).

APK: `C:\Users\casua\Documents\Fluidify-prove\fluidify-e4-5c8310ab.apk` (79.707.289 byte, SHA-256 `95b864fa…986de`, firma `d7a409a3…`), dal merge `5c8310ab` di `t3/fluidify-prova-giro4` (giri 4 di Soloist e AirPods). Aggiornamento sul posto della `.e4` `40d19a14` già installata, con `install -r --user 0`, senza `-d` né `-g`. Login e abbinamento di Soloist dovrebbero restare.

## Passi

| Passo | Cosa si guarda |
|---|---|
| Q0 | Partenza come il 16/12: `device_open`, keyguard, valori annotati (densità con `settings get secure display_density_forced`, **mai `wm`**), `dev.pampa.fluidify` annotata e mai toccata. Aggiornamento e hash di `base.apk`. Registro della sola `.e4` (`--uid`, `-T 1`). App aperta per nome |
| Q1 · avvio di Soloist (R1) | Dopo l'aggiornamento, app riaperta con lossless attivo: nel registro `R1 Soloist start, warmup=true` e `R1 Soloist ready=true` **prima** del primo Play. Play dal mini player: suona Soloist (FLAC), senza passare 17 s su librespot. Se parte librespot: `R1 Soloist owns output: librespot PCM muted` e `local pause queued=true` al passaggio, e Alessio non sente eco. Poi più di un minuto senza Play: `R1 Soloist idle after warmup`, nessun riavvio periodico |
| Q2 · liste interne (S2) | Interruttore «S2 · Collega il brano scelto» acceso. Lista dei risultati di ricerca (o un'altra lista interna) con almeno 22 brani: brano 21. In `soloist.log` (con `run-as`): `S2 Play ON index=20 size=…`, il brano scelto che suona, le aggiunte in coda e `S2 queue confirmed`. Passaggio naturale al 22 (lo sente Alessio, oppure Avanti). Indietro. Poi interruttore spento sulla stessa lista: se Soloist va `idle`, titolo e copertina restano e riprende librespot (`S2 no start` o `S2 queue mismatch`). Interruttore di nuovo acceso. Daily Mix: pagina completa nel Play |
| Q3 · salti durante il passaggio | Durante la prova di 8 s di Soloist, Avanti e poi Indietro: il salto avviene e la musica non resta muta |
| Q4 · AirPods | Pagina AirPods: auricolari e custodia interi (cima e coperchio), anelli al loro posto. Riga «Accesso Bluetooth»: compare l'avviso «una sola app di controllo»; Continua avvia la scoperta. Annulla, uscire e rientrare nell'app: l'avviso **non** torna da solo. Se Alessio vuole, e solo col suo sì: revoca di `BLUETOOTH_CONNECT` della sola `.e4` per vedere l'ordine avviso → Continua → finestra di Android → Consenti → collegamento automatico |
| QR | Ripristino: pausa, valori di Q0 verificati, `dev.pampa.fluidify` intatta, `.e4` tenuta o tolta come dice Alessio, registro fermato, `device_close(shutdown=false)`, «S25 libero» con l'ora all'engine |

Le chiamate, il trasferimento al PC e la caduta del canale (punto 5 del rapporto Soloist) si fanno solo se resta tempo e se Alessio vuole.

**Aggiunte dalla revisione Astra del giro 4** (`revisioni/S25/GIRO4-ASTRA.md`, §8), da fare se il tempo basta:
- in Q2, lista di almeno 30 brani: partenza anche dal primo (29 aggiunte), e una lista con due copie consecutive dello stesso brano;
- in Q2, Pausa **subito** dopo la scelta del brano, poi Play: la lista deve restare intera (problema 1);
- in Q3, Avanti anche subito dopo la fine degli 8 s (problema 2);
- in Q1, app aperta almeno 90 s senza Play.

Aspettare sempre più di 8 s prima di giudicare una coda.

**Aggiunte dalla revisione Opus del giro 4** (`revisioni/S25/GIRO4-OPUS.md`), le più utili per il giro 5:
- in Q2, `get_queue` dopo le aggiunte: valori di `source`. Resta una copia del brano con `context`?
- in Q2, **coda che resta** (problema 1): dopo il brano 21, nell'ordine Indietro, un altro brano della stessa ricerca, poi il Daily Mix. Sul PC, in «In coda», i brani aggiunti prima ci sono ancora? Cosa suona dopo il primo brano del Daily Mix?
- in Q2, una lista lunga dal brano 1 (fino a 49 aggiunte): `S2 queue mismatch` o `S2 Soloist did not confirm…` con Soloist che suona il brano giusto vuol dire problema 2;
- Ripeti tutto su una lista interna: cosa suona dopo l'ultimo brano;
- **Pausa e Play manuali** (problema 4): pausa di almeno 30 s, poi il primo Play deve suonare alla posizione giusta.

## Regole (engine, 16/12)

Sempre `--user 0`. Mai `wm`, nemmeno per leggere: la densità si prende da `settings`, `getprop ro.sf.lcd_density` o `dumpsys display`. Mai gli utenti 10/150, niente `dumpsys notification`. Niente foglio di condivisione né scelta in «Apri con». Niente Home del launcher e niente catture col launcher davanti. Campi senza autofill; se compare Proton Pass si chiude senza salvare. `BLUETOOTH_CONNECT` e simili solo col sì di Alessio in quel momento. Volume e cuffie li tocca Alessio. Mai il tasto di accensione. I registri grezzi e le catture con dati personali restano in `Documents\Fluidify-prove\16-12-sera\`, fuori da git.
