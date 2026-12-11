# AC · Fluidify sul Tab S9 · R35, R36.1 e Salto Estetico

**Pronto, in attesa del VIA esplicito dell'engine.** Un solo operatore GPT-6.3 Astra sul Tab S9 `R52X50DKRBW`, utente 0. Durata massima **45 minuti**, inclusi 8 minuti riservati al ripristino. Rispettare il termine assegnato e comunque chiudere entro le 06:30 del 12 dicembre. Le precedenti finestre sono scadute.

## Materiale verificato sul PC

- Unico APK, compilato sul PC da `f34b430f` con engine `e0466b46` e core ARM64. Percorso `C:\Users\casua\Documents\Fluidify-prove\fluidify-e4-f34b430f.apk`.
- SHA-256 `0f9b059e301f9a0b1ae8ad0a8223467da1293d6ed8ba7061401f4b9394c07f51`.
- Solo `dev.pampa.fluidify.e4`, debug 2.1.0-beta.7 (31). Certificato SHA-256 `d7a409a3686ee645449d08741e8015af3f2fef436058167b0b86b6003e12497e`.

## Sequenza

| Passo | Minuti | Operazioni ed esito atteso |
|---|---:|---|
| AC0 | 5 | Solo dopo il VIA, verificare disponibilità e assenza di altre sessioni. Usare `device_list`, `device_open` e un primo comando innocuo di agent-device. Controllare blocco schermo e stato iniziale prima di intervenire. Rilevare impostazioni, stato E4, audio, Recenti e numero di voci al primo livello dell'archivio. Verificare identità, firma e versione della sola E4. Se l'APK è identico, non reinstallare. Se E4 è già presente e compatibile, aggiornarla in posto solo con conservazione dei dati e destinazione finale confermata dall'engine. Se assente, installazione temporanea solo se inclusa nel VIA. Verificare l'hash installato. Aprire solo E4 con agent-device e componente esplicito. |
| AC1 | 12 | **FY-59 per prima.** In Impostazioni, Home, Libreria e Cerca provare il bordo superiore e inferiore delle liste raggiungibili. Trascinare oltre il bordo, tenere fermo per almeno 1 s, riprendere il movimento, rilasciare. Il bordo deve restare fermo sotto il dito e rientrare solo al rilascio, senza scatti. Controllare anche tocco sul rimbalzo, cambio rapido delle schede e confronto con Statistiche. Valutare sui fotogrammi originali. Se il gesto continuo non è riproducibile, segnare NV. |
| AC2 | 8 | **Libreria e raccolte.** Provare griglia ed elenco, tendina di vetro e verso di ordinamento, ripristinando ogni scelta. Ricerca locale con «Tutti», risultato e nessun risultato. I due conteggi devono coincidere. Svuotare il campo e verificare la chiusura del vetro. Verificare ricerca in una playlist senza modificare i brani. |
| AC3 | 6 | **Lettore.** Sul brano già disponibile, in verticale verificare le schede Copertina e Testo e l'apertura e chiusura di Coda e Playlist. In orizzontale controllare che la barra sia invariata e che si possano chiudere tutti i pannelli. Nessun avvio di riproduzione, aggiunta, eliminazione o cambio coda. |
| AC4 | 6 | **R35 e R36.** Controllare Impostazioni → App in chiaro, leggibilità dei campi, tab e avvisi. Solo se ammesso nella finestra, ripetere una scena con testo al 200% e ripristinarlo. Per FY-57 verificare l'avviso sopra la tastiera solo con una voce di prova sacrificabile autorizzata. Non rimuovere ricerche esistenti. Per FY-58 osservare i campi disponibili senza collegare accessori. |
| ACR | 8 | Ripristinare e verificare i valori iniziali effettivi. Chiudere la propria sessione e comunicare all'engine esito, eventuali differenze e disponibilità del tablet. |

## Limiti e ripristino

- L'ultimo resoconto AB è storico. Lo stato attuale del tablet, la presenza di E4 e l'accesso a Spotify sono da verificare **dopo il VIA**. Senza sessione già attiva eseguire solo i passi accessibili. Nessun accesso, inserimento di chiavi o codici, configurazione Soloist, abbinamento o passaggio ad altre app. Lasciare intatti Fluidify personale, utente 150, telefono, orologio e altri dispositivi.
- Nessun intervento su rete, Bluetooth, tastiera, densità, frequenza, notifiche o modalità Non disturbare. Niente accensione, sblocco, Home, Condividi o scelta in Apri con. Controllare il primo piano prima delle catture e fare uno snapshot prima di toccare un campo. Chiudere solo con Indietro l'eventuale riempimento automatico. Mai toccare o riprendere notifiche, altre app o schermate di credenziali.
- Al primo KO di un passo, blocco, app estranea, dubbio sul pacchetto o limite di tempo, fermarsi, riferire e ripristinare per quanto possibile in sicurezza. Se manca un prerequisito, segnare NV. Restano NV i gesti non osservati, gli scenari a larghezza telefono non riprodotti, TalkBack se non già disponibile, la conferma Soloist reale e le prove con accessori.
- Ripristinare tema, testo, orientamento, filtri, ordinamento, lingua e audio ai valori iniziali. Verificare anche rete, tastiera, densità, frequenza e Non disturbare. Nessuna cancellazione di dati preesistenti. Se E4 era assente, rimuovere solo la copia temporanea dell'utente 0. Se era presente, preservare dati e accesso secondo l'accordo con l'engine, dichiarando l'eventuale cambio di versione. Non tentare un downgrade o una disinstallazione della copia preesistente.
- Rimuovere solo eventuali residui creati dal giro e la sola scheda E4 se aperta dal giro. Verificare audio, Recenti e archivio rispetto ad AC0. Eseguire `device_close` e controllare il rilascio con `device_list`. Comunicare «tablet libero» con ora rilevata e scostamenti. Se il ripristino è incompleto, segnalarlo subito. Esiti OK, KO e NV separati, con riscontri e difetti visivi delle schermate esaminate.

Riferimenti per i criteri di verifica nelle pagine [R35](engine/R35.md), [R36](engine/R36.md), [R36.1](engine/R36.1.md) e [Salto Estetico](SALTO-ESTETICO.md).
