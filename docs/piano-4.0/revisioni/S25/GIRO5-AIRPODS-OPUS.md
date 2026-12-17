# Revisione Opus 5.5 (high, terziario) · AirPods giro 5 (16/12, 20:13)

Revisore indipendente in sola lettura. Commit `ea864d48`. Testo riportato dall'orchestratore.

**In breve:** nessun difetto grave.
- **La ripartenza** è giusta per aggiornamento, arresto forzato, riavvio e permesso ridato dall'app. Resta scoperto il permesso ridato dalle Impostazioni di Android.
- **Lo Stop** premuto con questa build resta Stop. Uno Stop dato con la build del giro 4 può invece andare perso, una volta sola.
- **La gara sul socket** è vera ed è corretta.

Ho solo letto il codice: niente build né telefono. Salvo indicazione diversa, le righe sono di `AirPodsAndroidRuntime.kt`.

## Problemi veri

**1. Media, in parte nuovo: il permesso ridato dalle Impostazioni non basta, bisogna aprire Fluidify.**
- **Dove:** righe 547-551 e 701-712.
- **Scenario:** AirPods collegati, si toglie «Dispositivi nelle vicinanze» dalle Impostazioni. Android chiude il processo e di solito ricrea il servizio.
  - Il servizio trova il permesso mancante, salva `REVOKED` e spegne il ricevitore del manifest.
  - Si ridà il permesso e si riapre la custodia: Fluidify non riceve niente, quindi niente rumore, batteria o pillola finché non si apre l'app.
  - Anche a processo vivo in background non riparte: `refresh` non chiama `restoreProductAccess`.
- **La prova non lo vede:** `AirPodsAutomaticReconnectTest` (righe 433-441, 487-492, 686 e seguenti) chiama direttamente `AirPodsConnectionReceiver`, che in quello stato sul telefono è disabilitato.
- **Sicurezza:** alta sul codice, media sul riavvio del servizio da parte di Samsung.
- **Correzione:** senza permesso, lasciare il ricevitore com'è. Tenerlo acceso anche per i blocchi recuperabili (`REVOKED`, `USER_REQUESTED_EXIT`, `UNCLEAN_PROCESS`, `START_FAILED`) e spegnerlo per Stop, Disabilita e Dimentica. Nella prova, consegnare l'evento solo se il componente è abilitato.

**2. Media, c'era già: riabbinare gli AirPods da Android equivale a un Dimentica permanente.**
- **Dove:** righe 1442-1445, e `AirPodsRuntimeStore.kt:79-87`.
- **Scenario:** l'utente toglie gli AirPods dal Bluetooth di Android e li riabbina, per esempio dopo un ripristino. Fluidify salva `UNPAIRED` ed esclude quell'indirizzo.
- **Risultato:** non basta nemmeno «Riattiva», bisogna sceglierli a mano in Diagnostica.
- **Sicurezza:** alta. L'esclusione dopo il Dimentica dell'app è voluta e documentata. Applicarla anche allo scollegamento da Android va contro la regola di Alessio, se «Dimentica» vuol dire quello di Fluidify: **decide Alessio**.
- **Correzione:** se l'abbinamento sparisce da Android, togliere la scelta senza escludere l'indirizzo né salvare un arresto.

**3. Media-bassa, c'era già: uscire durante «Verifica coppia selezionata» salva uno Stop che nessuno ha premuto.**
- **Dove:** righe 525, 763 e 1744.
- **Scenario:** Diagnostica › Collega AirPods › Verifica, poi Indietro o Home entro 30 secondi. Viene salvato `USER_STOP`, che giustamente non si recupera più da solo.
- **Sicurezza:** alta.
- **Correzione:** chiudere la verifica come una normale disconnessione, oppure usare una causa distinta e recuperabile.

**4. Bassa, una volta sola: uno Stop dato con la build del giro 4 può essere annullato dall'aggiornamento.**
- **Causa:** il vecchio `reconcile` sostituiva `USER_STOP` con `USER_REQUESTED_EXIT`.
- **Scenario:** Stop, poi un'uscita che Android attribuisce all'utente, poi un evento Bluetooth ad AirPods collegati. Il giro 5 vede solo la causa nuova e riparte (`AirPodsStartGate.kt:201-204`).
- **Chi resta protetto:** Disabilita, perché `enabled` resta falso, e il Dimentica dell'app, che esclude l'indirizzo.
- **Sicurezza:** alta sul percorso, bassa probabilità.
- **Correzione:** i dati vecchi non permettono di distinguere con certezza. Accetterei il caso e lo scriverei nel rapporto, che oggi dice «nessun ripristino automatico per Stop».

**5. Bassa, c'era già: la pagina può tenere un valore vecchio, ed è ciò che `126afed7` copre.** Vedi «Prove intermittenti».
- **Dove:** `AirPodsHost.kt:145-147, 346, 360`. `refresh()` scarta il risultato se la memoria cambia durante la lettura e non riprova. Due `refresh()` sovrapposti possono anche pubblicare in ordine inverso.
- **Scenario:** Stop dalla notifica con la pagina aperta. L'ultima scrittura arriva alla distruzione del servizio e dopo non c'è altro evento: la pagina può restare su «collegato».
- **Sicurezza:** alta sul meccanismo, media sulla frequenza.
- **Correzione:** un `Mutex` attorno a `refresh()` e una nuova lettura se la revisione è cambiata.

**6. Bassa, c'era già: Astra 12 ha un gemello.**
- **Dove:** `configure()`, riga 1111, chiama ancora `invalidatePresence()` senza distinzioni.
- **Scenario:** il nuovo collegamento arriva prima della fine del vecchio socket. Se in quel momento si cambia un'opzione AirPods, la riconnessione in attesa va persa.
- **Sicurezza:** alta, finestra stretta.
- **Correzione:** conservare l'evento come fa `permissionsChanged()`.

## Dubbi da provare sul telefono

- **Processo ucciso con l'app in background.** Se Android rifiuta `startForeground` al servizio ricreato, si resta senza canale fino a un nuovo collegamento o all'apertura dell'app.
- **Chiusura lenta e custodia riaperta subito.** L'avvio rimandato può arrivare dopo la finestra in cui Android permette l'avvio dallo sfondo. Anche qui si resta in attesa.
- **Passaggio al Mac e ritorno.** Se il canale AACP cade ma l'audio A2DP resta collegato, non c'è un nuovo tentativo automatico. È una scelta di progetto: evita i tentativi infiniti, ma può richiedere di aprire l'app.
- **Chiusura oltre 2 secondi** (riga 1826). Salva `START_FAILED`, recuperabile solo in un processo nuovo. Con un player vivo per giorni, «Arrestato» può durare a lungo.
- **Lettore che non esce mai dopo `close()`.** Il canale resta occupato fino alla morte del processo. Improbabile, ma non c'è una via d'uscita né una riga di registro.

## Ritocchi

- **Avviso:** con Bluetooth spento la decisione risulta già presa per tutto il processo (`AirPodsHostComposition.kt:309-316`). Segnarla solo quando la risposta è certa.
- **Diagnostica di debug:** `platformAuthorization` registra l'uscita come già vista prima del controllo `diagnostic`, che quindi non la rileva più (`AirPodsStartGate.kt:121`).
- **`PlayerState.kt`:** non ho trovato nomi o link sbagliati. Senza identificativo, due brani dello stesso artista perdono il link, ma la coda ha la precedenza e librespot manda l'identificativo.

## Controllato senza problemi

- **Doppi canali e tentativi infiniti:** nessun percorso trovato. Ogni tentativo nasce da un evento reale.
- **Due paia abbinate:** ha la precedenza la coppia già scelta; tra due nuove l'app non indovina.
- **Avvio dopo aggiornamento e riavvio:** ammesso con il tipo `connectedDevice`, anche su Android 15-16.
- **Avviso:** si propone da solo solo con una coppia compatibile. La riga «Accesso Bluetooth» lo apre sempre e la lettura degli abbinamenti è fuori dal thread principale.
- **Registri:** solo codici fissi, nessun nome, indirizzo o pacchetto.

## Punti del giro 4 e dell'S25

| Punto | Stato |
|---|---|
| Astra 11, doppio avvio | Chiuso |
| Astra 12, riconnessione persa dopo un permesso | Chiuso per i permessi; resta `configure()` (problema 6) |
| Astra 13, omonimi | Chiuso |
| Opus 10, avviso ripetuto | Chiuso |
| S25, «Arrestato» dopo l'aggiornamento | Chiuso nel codice, blocco già salvato compreso |
| S25, «Arrestato» dopo Consenti | Chiuso dall'app; a metà dalle Impostazioni (problema 1) |
| `S25DiscoveryTest` | Chiuso |

## Prove intermittenti: risposta secca

**Sì, per `S25DiscoveryTest` la causa è quella, ed è corretta del tutto per quanto riguarda il lettore.**
- **Prima:** se il lettore non era ancora uscito dopo `close()`, il controllo falliva e salvava `START_FAILED`. Succedeva nell'app, non solo nella prova, e può spiegare qualche «Arrestato» reale.
- **Ora:** entrambi gli ordini, lettore prima o servizio prima, portano a un solo riavvio. Non ho trovato altre finestre fra vecchio canale, nuovo canale e distruzione del servizio.
- **Non spiega tutto:** vetro, catture Espresso e ripresa locale sono cadute per altri motivi.

**Le due attese cambiate:**
- **`fb2b4515`** è corretta e non nasconde niente.
- **`126afed7`** copre il problema 5. La spiegazione scritta nel rapporto e in R36.1 non regge: `SEND_FAILED` e lo stato `FAILED` escono insieme (`AirPodsRepository.kt:554`), quindi una lettura riuscita dopo quell'esito darebbe già 40. Il 37 viene quasi certamente da un `refresh()` scartato o arrivato in ritardo.

**Prove allentate:** nessuna, a parte quelle del problema 1, che saltano lo stato del ricevitore.

## Controlli sull'S25, in ordine di utilità

1. Aggiornare sul posto **senza premere prima Riattiva**, con gli AirPods collegati: controlli e pillola devono tornare da soli. Cercare `Control access restored` e `Control started` nel registro `AirPods`.
2. Stop, poi aggiornamento, arresto forzato, riavvio e permesso tolto e ridato: deve restare «Arrestato».
3. Togliere e ridare il permesso dalle Impostazioni, senza aprire Fluidify, e riaprire la custodia (problema 1).
4. Permesso ridato da «Accesso Bluetooth» › Continua › Consenti.
5. Arresto forzato e apertura; poi riavvio e sblocco, senza aprire l'app.
6. Custodia chiusa e riaperta in fretta più volte, con Fluidify in background.
7. Processo ucciso in background con gli AirPods collegati.
8. Passaggio al Mac e ritorno; Bluetooth spento e riacceso.
9. Stop dalla notifica con la pagina AirPods aperta: la pagina deve aggiornarsi.

## Verdetti

- **Pronto per una prova sul telefono? Sì.** Nessun rischio per i dati, e i casi falliti il 16/12 sono coperti nel codice.
- **Pronto da unire? Da unire dopo i ritocchi.** Prima dell'unione va chiuso il problema 1 con la sua prova, perché tocca la regola di Alessio: è una correzione piccola in `updateConnectionReceiver`. Il 2 aspetta la sua decisione. Gli altri possono andare nel giro successivo.

**Nota sulla revisione:** per errore ho lanciato una ricerca di testo (`propertyObserved`) su tutta la cartella, poi l'ho fermata. Può aver scorso anche `keystore.properties`, ma nell'output che ho visto non compare niente di quel file. Nessun file è stato modificato.
