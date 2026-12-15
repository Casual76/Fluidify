# Prova 4.0 · Fluidify sul Tab S9 senza Alessio

**Si parte solo con il via esplicito dell'engine.** Un solo operatore, Claude Opus 5.5, sul Tab S9 `R52X50DKRBW`, utente 0. Tempo massimo: quello dato dall'engine (circa 75 minuti), compresi 10 minuti per il ripristino. Il tablet va via la mattina del 15 dicembre.

Alessio non c'è: niente accessi, chiavi, codici, Soloist o abbinamenti. Il telefono S25 è escluso.

## Materiale verificato sul PC

- Un solo APK, compilato sul PC da `5a30494f` (codice di `69f194d0`, engine R38 `2f13ea06`): `C:\Users\casua\Documents\Fluidify-prove\fluidify-e4-5a30494f.apk`.
- SHA-256 `20cd0123f36523c1ec3f5f5669bd260d659635088869194d4a95cedf11887950`.
- Solo `dev.pampa.fluidify.e4`, debug 2.1.0-beta.7 (31), `application-debuggable`. Certificato SHA-256 `d7a409a3686ee645449d08741e8015af3f2fef436058167b0b86b6003e12497e`.
- Contiene tutto il lavoro 4.0 unito: R38, correzione d'avvio, Soloist, prestazioni dei menu, pillola, vetro di Pampa Store, elementi vecchi sui componenti dell'engine.

## Sequenza

| Passo | Minuti | Cosa fare e cosa ci si aspetta |
|---|---:|---|
| T0 | 6 | **Partenza.** `device_list`, `device_open`, un primo comando innocuo, `isKeyguardShowing`: se c'è il blocco ci si ferma, senza sbloccare. Annota tema, dimensione del testo, densità, rotazione, frequenza, volume multimediale, Non disturbare, Wi-Fi, Bluetooth, Recenti. Verifica che la `.e4` installata sia presente e con la stessa firma. Aggiornala **in posto** con l'APK sopra, conservando i dati (`adb install -r`, mai disinstallare, mai `-d`). Poi verifica la versione e l'hash di `base.apk` installato. Apri solo la `.e4`, con il componente esplicito. Se la sessione Spotify non c'è più, segna NV tutto ciò che la richiede e fai solo il giro visivo. |
| T1 | 18 | **Difetto d'avvio** (il più importante). Volume multimediale al minimo non zero, annotando il valore di prima. Avvia un brano da una playlist, fallo suonare 20 s, poi metti in pausa. Metti l'app in sottofondo con **un solo** Home, senza toccare niente sulla schermata Home. Aspetta **12 minuti**. Riapri la `.e4` dai Recenti o col componente esplicito, poi Play. **Atteso:** suona entro pochi secondi lo stesso brano. Poi Avanti: **atteso** che parta il brano successivo, non quello dopo ancora. Poi Indietro e ancora Avanti. Annota i tempi. Leggi il registro della sola `.e4`, filtrato per il suo pid, senza `logcat -c`: cerca messaggi su dispositivo inattivo, riattivazione, play/next persi. Se Play non suona, ritenta una volta e annota. |
| T2 | 12 | **Fluidità dei menu.** `dumpsys gfxinfo dev.pampa.fluidify.e4 reset`, poi apri e chiudi 5 volte il menu «…» di un brano in Cerca e in una playlist, poi il foglio Aggiungi a playlist (senza aggiungere), poi `dumpsys gfxinfo` e annota fotogrammi lenti e percentili. **Difetto corretto da riprovare:** riapri due volte di fila il menu **dello stesso brano** e usa una voce innocua (Vai all'album o Vai all'artista): deve funzionare anche alla seconda apertura. Il menu delle cuffie nel lettore compare solo con AirPods collegate: senza, NV. |
| T3 | 8 | **Pillola della barra in basso.** Con tre brani dalle copertine diverse (una chiara, una scura, una molto colorata), guarda la scheda selezionata nella barra in basso: si deve capire bene quale è selezionata. Poi metti in pausa. La pillola conserva il colore della copertina. Con una copertina neutra usa l'accento dell'app. Passa a un brano con copertina a colori mai caricata e verifica che la pillola passi dal colore precedente al nuovo senza un lampo di Iris. Fai una cattura per ogni caso. |
| T4 | 6 | **Vetro di Pampa Store.** Solo osservare Impostazioni › App › Aspetto. Se Pampa Store è installato, Fluidify dice di seguire il vetro dello Store. Sposta il cursore di Fluidify (diventa «Solo in quest'app»), poi premi «Torna a seguire Pampa Store» e verifica che torni com'era. Non aprire mai Pampa Store e non toccare le sue impostazioni. Se lo Store non c'è, annota cosa mostra la pagina. |
| T5 | 15 | **Giro visivo degli elementi migrati.** Ognuno con cattura o breve video. Non salvare titoli privati nel rapporto: descrivi l'elemento. **Home:** segnaposto che pulsano tutti insieme al caricamento; volti degli amici (iniziali per chi non ha la foto, «+N» oltre 4). **Cerca:** scorri la lista col pollice sul bordo destro, dove ci sono i «…»: deve scorrere. Una ricerca senza risultati («azxqvzxqv»): stato vuoto centrato con icona. **Playlist:** tasto Indietro, capsula Condividi/«…» e tasti tondi dell'intestazione su una copertina chiara e su una scura, leggibili; chiusura dell'intestazione senza velature strane. **Lettore:** Ripeti tre volte (spento, tutti i brani, questo brano) con il cerchio acceso; Casuale; Traduzione e Karaoke (stato col glifo pieno, non col colore); Crediti. **Mini player:** trascina verso l'alto dalla pillola, prima da Avanti e poi da Play/Pausa. In entrambi i casi si apre il lettore, la lista sotto resta ferma e il comando del tasto non parte. **Libreria › Statistiche:** tessere Ascolti e Minuti, gruppi Mostra/Nascondi dettagli. **Impostazioni:** Licenze e Novità che si aprono e chiudono. |
| TR | 10 | **Ripristino.** Rimetti tutti i valori annotati in T0 (volume compreso) e verificali. Metti in pausa la `.e4` prima di chiudere. Togli solo la scheda della `.e4` dai Recenti, se l'hai aperta tu. `device_close`, controlla con `device_list` che il tablet sia libero, e scrivi all'orchestratore «tablet libero» con l'ora (`date`). |

## Regole

- Mai il tasto di accensione, mai lo sblocco, mai il foglio di condivisione, mai una scelta in «Apri con». Home solo la volta di T1.
- Non aprire né toccare il Fluidify vero (`dev.pampa.fluidify`), Pampa Store o altre app. Niente notifiche, niente schermate di credenziali. Se compare il riempimento automatico, chiudilo solo con Indietro.
- Snapshot prima di toccare un campo. In `adb shell` niente virgolette annidate: script solo da file. Niente `logcat -c`, `grep -r`, `find` o `ls -R` sul dispositivo.
- Rete, Bluetooth, tastiera, densità, frequenza e Non disturbare: non si toccano. Se un passo li cambia per errore, rimettili subito.
- Nessuna modifica all'account Spotify: niente playlist create, cancellate o modificate, niente brani salvati o tolti. Mettere in coda va bene, ma va annotato.
- Al primo blocco, app estranea, dubbio sul pacchetto o fine del tempo: fermati, ripristina quello che puoi in sicurezza e riferisci.
- I video si analizzano con `google/gemini-4-neon` tramite OpenRouter, mai con un sottoagente Gemini. Lo script è `python "C:\Users\casua\.t3\worktrees\fluid-engine\t3-8663befb\artifacts\liquid-glass\tools\analyze_video_neon.py" --video "<percorso>" --effort high --prompt "..."`, lanciato tramite `%LOCALAPPDATA%\AgentSecrets\Invoke-WithAgentSecret.ps1 -Name OPENROUTER_API_KEY`. La chiave non si stampa, non si registra e non si salva. I video oltre 15–20 MB vanno prima tagliati o rimpiccioliti.

## Consegna

- Catture e video in `C:\Users\casua\Documents\Fluidify-prove\tab-4-0\`, fuori da git.
- Rapporto in `docs/piano-4.0/ESITI-TAB-4-0.md`: un esito per passo (OK, KO o NV), con riscontri, tempi e numeri.
- Nel rapporto, la sezione **«Difetti visivi in tutta l'app»**: guarda **ogni** cattura e **ogni** video raccolti, non solo ciò che stavi provando.
- Il rapporto non si committa: lo fa l'orchestratore.
