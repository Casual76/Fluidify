# Revisione critica Opus 5.5 (high, VM) · AirPods giro 6 (16/12, 23:21)

Revisore nuovo, col mandato di rompere il codice e una cartella sua. Commit `212335db`. Testo riportato dall'orchestratore.

**In breve.** Si può provare sul telefono. È da unire dopo i ritocchi: il blocco principale è che uno Stop toccato mentre il canale si chiude può andare perso, e i controlli ripartono.

Le mie prove nuove sono 33: 27 sul runtime e 6 sui crediti. Falliscono in 18: 15 sul runtime e 3 sui crediti. Ho usato solo classi mirate e non ho rifatto la suite completa. Ho cancellato i miei file: la cartella è identica a `212335db` e non ho pubblicato niente.

I percorsi abbreviati partono da `app/src/main/java/dev/lelonio/square/`. «Runtime» è `airpods/runtime/android/AirPodsAndroidRuntime.kt`.

## 1. Rilievi

### Problemi reali

**1. Lo Stop dalla notifica si perde mentre il vecchio canale si chiude.** `AirPodsComponents.kt:69-83`, Runtime `1650-1657` e `1912-1950`
- **Scenario:** il canale cade. `stopOwner` azzera `serviceBinding` (1919), poi aspetta la chiusura del socket (1932). Solo alla fine toglie la notifica (1950). Se in quel momento tocchi Stop, `bindService` restituisce null e il tocco viene ignorato.
- **Prova:** `expected:<USER_STOP> but was:<null>`, con `starts=2` e `admitted=true`. I controlli ripartono, sia se il nuovo collegamento era già annunciato sia se arriva dopo.
- **Controprova:** senza chiusura in corso, lo stesso tocco funziona. Funziona anche se arriva un attimo prima della chiusura.
- **Probabilità:** bassa con chiusure rapide, concreta con quelle lente che questo giro doveva coprire. Il difetto c'era già prima.
- **Correzione:** se l'azione è lo Stop della notifica che questo servizio sta mostrando, accettarla anche a sessione in ritiro. Va registrata subito, bloccando la ripartenza in attesa, e poi salvata con `gate.stop()`.

**2. Stop, Disabilita e Dimentica dalla pagina si perdono nello stesso momento.** `ui/airpods/host/AirPodsHost.kt:390-399`, `AirPodsHostPolicy.kt:16-18`
- **Scenario:** il tocco aspetta la fine della chiusura. Intanto cambia la generazione del canale, quindi viene scartato come «superato».
- **Prova:** con Stop, `expected:<USER_STOP> but was:<null>`, `starts=2`. Senza chiusura lenta lo Stop resta. Disabilita e Dimentica passano dallo stesso controllo, ma non le ho provate.
- **Aggravante:** il messaggio si vede solo in Diagnostica.
- **Probabilità:** come il punto 1.
- **Correzione:** per queste tre azioni confrontare solo la coppia, non la generazione del canale. Eseguirle prima di `refresh()`.

**3. Verifica dalla Diagnostica, poi tasto Home: la sessione non torna da sola.** Runtime `528-536`, `804-814`, `1429-1437`
- **Scenario:** coppia già verificata e in uso, senza associazione Companion. Avvii la verifica e premi Home. La ripartenza viene rifiutata perché l'app non è più visibile, e nessuno la ritenta.
- **Prova:** `expected:<PRODUCT> but was:<null>`. Uscendo solo dalla pagina, la sessione torna.
- **Recupero:** basta un nuovo evento Bluetooth o riaprire l'app (provato). Non viene scritto nessuno Stop.
- **Variante:** se il canale cade durante la verifica, la sessione non torna nemmeno con l'app aperta (`2100-2115` gestisce solo la sessione normale).
- **Probabilità:** media per chi usa la verifica, bassa nell'uso quotidiano.
- **Correzione:** a fine verifica tentare comunque l'avvio appena usciti, lasciando decidere ad Android. Trattare allo stesso modo la caduta del canale.

**4. Toccare la propria riga nell'elenco può spegnere l'automatismo.** `airpods/runtime/android/AirPodsDiscovery.kt:12`, Runtime `760-795`
- **Scenario A:** rifai l'abbinamento, poi scegli le cuffie in Diagnostica → Configurazione prima che si colleghino. La coppia resta con `enabled=false` e non parte né al collegamento né riaprendo l'app. Serve Verifica o Abilita, cioè un gesto.
- **Scenario B:** lo stesso al primo uso, con le cuffie ancora scollegate.
- **Prova:** `admitted=false enabled=false reason=null`. Senza toccare la riga, la coppia riparte.
- **Caso vicino:** se scegli un'altra coppia già verificata e collegata, non parte subito ma si recupera riaprendo l'app.
- **Probabilità:** medio-bassa, ma contraddice la tua regola.
- **Correzione:** scegliere una coppia già verificata riporta `enabled=true` e tenta l'avvio. Una coppia non verificata resta candidata alla prima verifica automatica.

**5. Passaggio alla seconda coppia incompleto.** Runtime `599-600`, `1117-1134`, `1698-1699`
- **Coppia mai verificata:** se la seconda coppia è di AirPods ma non è mai stata verificata, quando la prima esce non viene presa in carico.
- **Coppia rimossa da Android:** se rimuovi la prima e la perdita dell'abbinamento arriva prima dello scollegamento audio, la seconda non parte, anche se verificata. Nell'ordine inverso parte.
- **Prova:** in entrambi i casi la coppia attesa è `null`. Nel secondo riaprire l'app recupera.
- **Probabilità:** bassa.
- **Correzione:** dopo la rimozione rieseguire la ricerca sulle coppie collegate. Ammettere l'unica coppia compatibile anche se non verificata.

**6. Un'apertura dell'app durante una chiusura lunga viene persa.** Runtime `1056-1106`
- **Prova:** `admitted=false starts=1`, anche dopo la fine della chiusura. Serve un'altra apertura o un nuovo collegamento.
- **Probabilità:** bassa.
- **Correzione:** conservare l'apertura in attesa, come già si fa per gli eventi di sistema.

**7. Crediti: link perso con un artista in comune.** `ui/player/PlayerState.kt:213-221`

| Passaggio | Link di X |
|---|---|
| «A, X» → «X» | perso |
| «A, X» → «X, A» | perso |
| «A, X» → «X», con solo il nome in coda | perso |
| «X» → «B, X» | giusto |
| «X, A» → «X, B» | giusto |

- **Prova:** `expected:<artist:X> but was:<null>`. Non compare mai un link sbagliato.
- **Probabilità:** bassa, perché succede solo con sorgenti senza identificativo del brano.
- **Correzione:** con titolo nuovo e lista coerente, accettare anche il link principale se coincide con il primo artista della lista.

### Dubbi da provare sul telefono

- **Avvio dopo una chiusura di oltre 10 secondi in background:** Android potrebbe rifiutarlo perché il permesso temporaneo è scaduto. Dopo un rifiuto simulato, riaprire l'app recupera.
- **Ordine reale degli eventi quando rimuovi l'abbinamento:** decide quanto spesso capita il secondo caso del punto 5.
- **Una lettura del socket che non torna mai** blocca le ripartenze fino alla morte del processo. L'autore lo dichiara.

### Ritocchi

- **Dati della beta 7** (`AirPodsRuntimeCodec.kt:66-70`):
  - La beta 7 scriveva «permesso revocato» sopra uno Stop. Dopo l'aggiornamento quello Stop viene annullato (provato: `admitted=true`).
  - Al contrario, gli Stop scritti da una verifica interrotta o da un abbinamento rimosso restano come volontari.
  - Dai dati salvati i casi non si distinguono: va scritto nelle note.
- **Letture Bluetooth sul thread principale:** la piastrella rapida ne fa 2 (provato). Dal codice restano anche nei comandi della pagina, nel volume, negli eventi multimediali e nell'associazione Companion. Non ho misurato rallentamenti.
- **Chiusura che lancia un errore con un nuovo collegamento già annunciato:** quel collegamento si perde fino all'evento successivo (provato, improbabile). Conviene conservarlo.
- **Stop non salvato su disco:** un'interruzione tecnica successiva lo rende recuperabile (`AirPodsStartGate.kt:334`). L'ho provato solo con un archivio finto, e con quello reale non mi risulta raggiungibile. Basta non rimettere `recoverableStop` a vero se c'è uno Stop in memoria.

## 2. Che cosa ho provato a rompere

**Ha retto con prove:**
- Permesso ridato dalle Impostazioni ad app chiusa, e aggiornamento che riabilita il ricevitore.
- Abbinamento rifatto senza toccare la riga.
- Stop e Disabilita conservati dopo nuovo abbinamento e verifica.
- Opzione cambiata durante la riconnessione.
- Stop accettato subito prima della chiusura.
- Un solo tentativo per collegamento, con ricevitori doppi, apertura anticipata e caduta rapida.
- Chiusura oltre 10 secondi senza due canali aperti insieme.
- Dodici cicli rapidi della custodia: una sola sessione alla fine, e cinque eventi ripetuti non ne avviano altre.
- Uscita dalla pagina durante la verifica.
- Passaggio alla seconda coppia verificata nell'ordine normale.
- Dati futuri, troncati o con byte in più: mai sovrascritti.
- Crediti: nessun link vecchio finisce su un nome nuovo.

**Ha retto solo alla lettura:**
- Migrazione dagli schemi 1–5 e ritorno a una versione vecchia.
- Servizio riavviato da Android.
- Nessun ciclo infinito di tentativi.
- Nessun nome, indirizzo o pacchetto nei log.
- Nessuna modifica a `engine/`, manifest o Soloist.

**Non ha retto:** i punti della sezione 1.

## 3. Protezioni tolte

Ho tolto 18 protezioni una alla volta, facendo girare 244 prove dell'autore. Con tutte attive passano tutte.

| Protezione tolta | Prove fallite |
|---|---:|
| Un'interruzione tecnica non cancella lo Stop | 1 |
| Il ripristino dell'accesso rispetta lo Stop | 1 |
| Cambiare opzione conserva il collegamento | 1 |
| **Blocco delle ripartenze mentre si elabora lo Stop della notifica** | **0** |
| Un avvio vecchio non chiude quello nuovo | 1 |
| Ricevitore attivo dopo la revoca del permesso | 6 |
| **Passaggio solo se la prima coppia è davvero scollegata** | **0** |
| Ricontrollo della pagina prima di pubblicare | 1 |
| Un tentativo per collegamento | 6 |
| Chiusura in corso non considerata finita | 4 |
| La verifica non consuma il collegamento | 2 |
| **Stop arrivato mentre Verifica o Riattiva attendono** | **0** |
| **Attesa della chiusura conservata cambiando opzione** | **0** |
| **Stop della notifica valido a sessione già chiusa** | **0** |
| Vecchi codici tecnici letti come interruzione | 1 |
| La fine della verifica non scrive uno Stop | 3 |
| Abbinamento perso in Android diverso da Dimentica | 5 |
| **Ricontrollo dell'abbinamento durante la ricerca** | **0** |

Sei protezioni non hanno una prova che le difenda, e tre riguardano lo Stop. Una mia prova copre lo scenario della prima e della quinta in grassetto, ma non l'ho rieseguita togliendole.

## 4. Rapporto dell'autore e codice

- **«Tutti i rilievi richiesti hanno una correzione»:** non è così per i punti 1–6.
- **«Uscita e scadenza concludono la verifica»:** vero, ma con Home la sessione può non tornare. Home è solo nell'elenco delle prove sul telefono.
- **«L'host legge profilo e associazioni su IO»:** vale per l'aggiornamento della pagina, non per piastrella, comandi ed eventi multimediali.
- **«Cambiare opzioni conserva la riconnessione già osservata»:** il caso con chiusura in corso è nel codice, ma nessuna prova lo difende.
- **Seconda coppia:** il rapporto la limita a quella già verificata, meno di quanto avevi chiesto.
- **Crediti condivisi:** dichiara solo il limite degli omonimi, non i tre casi del punto 7.
- **Dati vecchi:** non dichiara gli Stop della beta 7 coperti da «permesso revocato», né quelli scritti da una verifica interrotta.
- **Corse complete:** riporta 3.659/3.659 e 3.216/3.216. Non le ho ripetute.

## 5. Verdetti

**Pronto per una prova sul telefono? Sì.** I percorsi principali reggono e non ho trovato perdite di dati, doppi canali o cicli. Durante la prova insisterei su Stop toccato mentre le cuffie si scollegano, Verifica seguita da Home e rimozione dell'abbinamento.

**Pronto da unire? «Da unire dopo i ritocchi».**
- **Prima di unire:** i punti 1 e 2, perché uno Stop scelto da te deve restare Stop. Poi i punti 3 e 4, che lasciano i controlli fermi contro la tua regola. Aggiungerei anche le prove per le tre protezioni scoperte sullo Stop.
- **Possono seguire:** i punti 5, 6, 7 e i ritocchi.
- **Perché non «da non unire»:** i punti 1, 2 e 4 c'erano già prima di questo giro. Nel punto 3 prima andava peggio: Home scriveva un vero Stop.
