# Galaxy S25 · Confronto di Fluidify E4 e AirPods

Una finestra da 40 minuti con un solo operatore. Gli ultimi 8 minuti sono riservati al ripristino. Resta necessario il VIA esplicito dell'engine. Nessun tocco aggiuntivo per i difetti del vetro seguiti dall'engine.

Alessio ha scelto ADB diretto senza pannello né streaming per la sola E4. Ha autorizzato la riattivazione temporanea dei controlli AirPods con ripristino dello stato iniziale. Il telefono, le cuffie e il volume restano sotto il suo controllo. Prima dell'inizio chiedergli conferma che il telefono è libero e le cuffie sono disponibili.

## Prima di partire

La candidata è `C:\Users\casua\Documents\Fluidify-prove\fluidify-e4-6ce90842.apk`, 68.950.616 byte. SHA-256 `3190d92cc3f9ab1b59e8ec335e38e74da3fbd6036a4babb39d498a3e063c33ed`. Firma di debug verificata, stesso certificato della base `d7a409a3…497e`. I due pacchetti usano lo stesso core audio ARM64 con registro. Le librerie C++ sono state ricompilate dagli stessi sorgenti.

- Solo seriale `RFCY61FZDHW`, utente 0, pacchetto di prova `dev.pampa.fluidify.e4`. Non aprire, fermare o comandare la copia personale. Niente altre app, schermata iniziale del telefono, notifiche, Recenti, condivisione, credenziali, modifica di impostazioni o tasto di accensione. Niente letture globali di file o salvataggi di contenuti privati.
- Verificare blocco schermo, carica almeno al 20%, condizioni termiche, assenza di altri operatori e streaming. Fermarsi in caso di blocco, comparsa di altre app, batteria sotto soglia, stato inatteso, audio fuori controllo o termine anticipato imposto dall'engine. Annotare i valori iniziali e ricontrollarli alla fine, senza toccare la densità del telefono.
- Confermare versione, firma, prima installazione, accesso già presente e stato iniziale di E4, controlli delle cuffie e riproduzione in pausa. Nessuna disinstallazione, nessuna pulizia dei dati, nessun accesso manuale. Se la base non coincide, evitare l'aggiornamento e avvisare l'engine.
- Base già installata attesa `3736bd83` con SHA-256 `3311e2ad6a90493ad65a5a4e0732329085bdd0b1330cf3ceee1ffc7b993162d4`. Entrambe le versioni sono E4 debug 31, Fluid Engine R38 `2f13ea06`. L'unico aggiornamento ammesso è in posto, dopo le misure di base e la verifica della firma della nuova E4.

## Stesse scene prima e dopo

1. **Avvio**. Senza audio in corso né servizio cuffie attivo, rilevare separatamente il primo avvio e fino a due ripetizioni a processo freddo, arrestando solo E4. Cronometrare con `am start -W` e verificare l'arrivo della schermata. Tenere distinto il primo avvio dopo l'installazione. Se i controlli erano già attivi, dare priorità alla loro continuità e saltare gli arresti.
2. **Navigazione**. Con i controlli nello stato iniziale, eseguire tre cicli Home di Fluidify → Libreria → Home e due scorrimenti di andata e ritorno uguali. Ripetere a cuffie attive. Niente ricerca, cronologia o modifiche della libreria. Attendere la fine del movimento per chiudere ogni intervallo.
3. **AirPods**. Se serve, riattivare temporaneamente da E4. Confermare la sessione e l'uscita audio. Osservare una finestra di riposo a durata fissa. Aprire il lettore in pausa e il menu cuffie, chiuderlo, poi ripetere fino a tre volte. Separare prima apertura e riaperture. Controllare che la batteria sia visibile quando disponibile e che il menu risponda. Verificare lo scorrimento veloce della coda se presente, senza cambiare brano.
4. **Ascolto facoltativo**. Solo se Alessio conferma in quel momento cuffie indossate e volume adatto, con autorizzazione del turno e controllo `chi.sh` prima di ogni Play, usare la stessa traccia di E4 in entrambi i giri. Nessun cambio della coda dal PC, nessun avvio se l'uscita o il lettore attivo sono ambigui. Riportare in pausa.
5. Se E4 era inizialmente su «Arrestato», fermare i suoi controlli e verificarlo prima di installare la candidata. Ricontrollare condizioni e orario. Aggiornare solo con `install -r --user 0` e controllare versione, SHA-256, continuità di installazione e accesso. Ripetere le stesse scene. Se manca tempo ridurre le ripetizioni, preservando condizioni confrontabili e il ripristino.

## Misure e chiusura

- Per ogni scena usare differenze dei contatori `dumpsys gfxinfo dev.pampa.fluidify.e4` prima e dopo, senza azzeramento. Salvare solo i contatori. Usare `tools/measure-e4-frames.py` sul PC. Annotare numero di fotogrammi, quota lenta, mediana e 95° percentile. Per il menu integrare, quando disponibili, i tempi dei singoli fotogrammi e i soli conteggi `FluidifyTrace` di E4.
- Rilevare memoria e tempo CPU del solo processo E4 a riposo quando disponibili, su finestre uguali con e senza controlli. Tenere separati dati mancanti, animazioni, audio e costi di avvio. Niente filmati, screenshot o tracciati di sistema estesi. Non attribuire differenze di batteria o carico complessivo del telefono a una singola modifica.
- Lasciare la nuova E4 con i dati preservati. Ripristinare controlli, pausa e schermata E4 di partenza quando possibile. Verificare Bluetooth, uscita audio, blocco, impostazioni, carica, temperatura e assenza di processi di misura. Comunicare subito «S25 libero» all'engine con orario, stato di E4, prove fatte ed eventuali scostamenti. Analizzare dopo il rilascio.
