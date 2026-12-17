# Ricontrollo Opus 5.5 (high, VM) · AirPods giro 7 (17/12, 03:48)

Stesso revisore del giro 6, solo la differenza `212335db...80230797`. Testo riportato dall'orchestratore.

**In breve.** Si può provare sul telefono stasera. È da unire dopo i ritocchi: cinque dei sette rilievi sono chiusi del tutto, ma le correzioni hanno introdotto due regressioni. La più concreta è che un vecchio **Disabilita** può riaccendersi da solo dopo l'aggiornamento.

La cartella è pulita su `80230797` e non ho pubblicato niente. «Runtime» è `airpods/runtime/android/AirPodsAndroidRuntime.kt`, «Gate» è `airpods/runtime/lifecycle/AirPodsStartGate.kt`.

## 1. I sette rilievi

Ho rifatto 28 prove del giro scorso, 22 sul runtime e 6 sui crediti. Ne passano 25.

| # | Rilievo | Esito |
|---|---|---|
| 1 | Stop dalla notifica durante la chiusura | **Chiuso** |
| 2 | Stop, Disabilita e Dimentica dalla pagina | **Chiuso**, con un caso limite (rilievo E) |
| 3 | Verifica e poi Home, o canale caduto | **Chiuso** |
| 4 | Toccare la propria riga | **Chiuso**, resta un caso vicino (rilievo D) |
| 5 | Seconda coppia | **Chiuso** |
| 6 | Apertura durante una chiusura lunga | **A metà** (rilievo B) |
| 7 | Crediti | **Chiuso** |

Le tre prove che ancora falliscono:
- **Apertura durante la chiusura:** è il rilievo B.
- **Stop della beta 7 coperto da «permesso revocato»:** limite dichiarato dall'autore.
- **Piastrella:** la mia vecchia prova non usa il nuovo parametro, quindi non vale più. Quella dell'autore, sulla piastrella vera, passa.

## 2. Rilievi nuovi

**A. Un vecchio «Disabilita» si riaccende da solo. Regressione.** Gate `198-200`, Runtime `660`
- **Scenario:** nella beta 7 hai scelto Disabilita. Poi un'uscita attribuita all'utente o una revoca del permesso ha coperto il motivo. Nei dati resta `enabled=false`, ma il giro 7 lo legge come «spenta per una vecchia selezione» e la riaccende.
- **Prova:** con dati della beta 7, `admitted=true, enabled=true`. La stessa prova su `212335db` dà `admitted=false`.
- **Probabilità:** bassa in generale, alta per chi aveva scelto Disabilita e poi ha avuto una di quelle uscite.
- **Rapporto dell'autore:** dice che i casi non si distinguono. Per Disabilita non è vero: coppia verificata, selezionata e con `enabled=false` è il suo segno.
- **Correzione:** leggendo dati precedenti allo schema 6, trasformare quel caso in `userStop=DISABLED`.

**B. L'apertura dell'app si perde ancora nell'uso reale.** Runtime `656`
- **Scenario:** aprendo l'app partono due richieste: `appOpened()` da `MainActivity` e subito dopo `discover()` da `AirPodsAccess`. Se il canale si sta ancora chiudendo, la seconda sostituisce la prima e poi viene scartata come doppione.
- **Prova:** con `appOpened()` da solo riparte; aggiungendo `discover()` dopo, `admitted=false starts=1`. Nell'ordine inverso riparte. La prova dell'autore chiama solo `appOpened()`.
- **Probabilità:** bassa, perché serve una chiusura ancora in corso. Si recupera con un altro collegamento o un'altra apertura.
- **Correzione:** una richiesta senza apertura non deve sostituirne una che ce l'ha.

**C. Ciclo senza fine se la pulizia fallisce sempre. Regressione.** Runtime `690-700` e `1596-1609`
- **Scenario:** la chiusura della parte multimediale lancia sempre un errore e c'è un collegamento in attesa. Ogni fallimento fa ripartire la pulizia.
- **Prova:** 928 tentativi in 2 secondi, poi 1.625. Su `212335db` erano 2 in tutto. Lo Stop dell'utente interrompe il ciclo.
- **Probabilità:** molto bassa, perché quasi tutti gli errori reali sono già assorbiti. Se capita, però, tiene occupato il thread principale.
- **Correzione:** un solo nuovo tentativo per ogni collegamento in attesa.

**D. Scegliere una coppia mai verificata mentre quella verificata è collegata ferma tutto.** `AirPodsDiscovery.kt:16-17`, Runtime `643`
- **Scenario:** A è verificata e attiva, B è collegata ma mai verificata. Tocchi B: A si ferma e B non parte, nemmeno con nuovi collegamenti o riaprendo l'app. Serve Verifica, oppure che una delle due si scolleghi.
- **Prova:** coppia attesa B, ottenuta `null`. Succede anche su `212335db`.
- **Probabilità:** bassa.
- **Correzione:** la riga scelta, se compatibile, deve vincere anche sulle coppie verificate.

**E. Ritocchi**
- **Avviso fuorviante:** se lo Stop è salvato ma la chiusura lancia un errore, compare «azione non riuscita». Lo Stop è attivo (provato). `AirPodsHost.kt:402`.
- **Dimentica subito dopo il passaggio di coppia:** se la pagina mostra ancora A ma è già subentrata B, A non viene dimenticata e compare l'avviso. Non toccare B è giusto, ma a rigore la scelta non vale. Meglio dimenticare comunque A. Rarissimo.
- **Una prova dell'autore può bloccarsi per sempre:** `choosingAPairAtFirstUseLeavesItACandidateForTheFirstAutomaticCheck` ha tenuto ferma una mia corsa per 38 minuti. `selectPair` ora avvia una ricerca che la prova non aspetta. L'app non è coinvolta, perché usa un altro dispatcher. Serve attendere la ricerca o un tempo massimo.

## 3. Che cosa ho provato a rompere

**Ha retto, con prove:**
- **Riattiva e poi Stop:** 150 gare su 150 finiscono in Stop.
- **Doppio Stop dalla notifica, poi Riattiva:** parte una sola sessione.
- **Riattiva da una schermata vecchia dopo lo Stop:** resta Stop, con un solo avviso.
- **Pagina che si chiude nello stesso tocco:** valgono tutte e tre le scelte.
- **Dimentica salvato a metà e processo morto:** non riparte. La coppia però resta selezionata e va dimenticata di nuovo.
- **Righe toccate dopo Stop, Disabilita o Dimentica:** non riaccendono niente.
- **Più aperture ed eventi durante la stessa chiusura:** un solo avvio, e nessuno se c'è uno Stop.
- **Avvio sempre rifiutato da Android:** due tentativi al massimo.
- **Altoparlante qualsiasi che si scollega:** nessun tentativo ripetuto.
- **Cuffie che non sono AirPods:** mai prese in automatico.
- **Piastrella:** una risposta vecchia non copre quella nuova.

**Ha retto solo alla lettura:**
- Lo Stop è generale, quindi non può fermare «la coppia sbagliata».
- I tocchi rapidi sulla piastrella restano in ordine.
- Le cuffie Beats con lo stesso servizio possono essere provate in automatico, come prima.

**Prove adattate:**
- **`AirPodsStopMainGateRegressionTest`:** forte come prima, e in più verifica che lo Stop sia già salvato.
- **`AirPodsCleanupRecoveryTest`:** un po' più debole, perché accetta uno Stop qualsiasi. Meglio pretendere il valore esatto.
- **`FinishWorkers`:** più severo di prima, ma non aspetta i lavori di Stop, Disabilita e Dimentica (`userChoices`).
- **`AirPodsAutomaticReconnectTest`:** nessun controllo indebolito.

## 4. Protezioni tolte

Ne ho tolte 26, una alla volta, su 290 prove dell'autore. Con tutte attive passano tutte. Per evitare il blocco descritto sopra ho aggiunto una breve pausa in tre punti delle sue prove.

**Le sei scoperte del giro scorso ora sono tutte difese.** Delle nuove, queste nove fanno cadere almeno una prova:
- azione di Stop mai mostrata da questo processo
- nuova registrazione dello Stop al suo turno
- Stop non salvato su disco
- ritorno della sessione se la verifica non parte
- Dimentica solo sulla coppia a schermo
- apertura tenuta in attesa
- seconda coppia in verifica quando si toglie la prima
- ripresa dopo una chiusura che lancia un errore
- crediti: elenco vecchio su un nome nuovo

**Undici non le nota nessuna prova:**

| Protezione | Peso |
|---|---|
| La notifica non trasforma Disabilita in Stop | Alto |
| Scelta salvata al tocco, prima del turno dei comandi | Alto |
| Scelta che sopravvive alla pagina chiusa | Alto |
| Riattiva e Verifica valide solo per la schermata vista | Alto |
| Parte solo la riga toccata | Medio |
| Riga scelta preferita fra più coppie mai verificate | Medio |
| Ripresa dopo una pulizia fallita in ritardo (è il punto del ciclo C) | Medio |
| Scegliere una riga non riabilita dopo uno Stop | Basso, c'è un secondo blocco |
| Lettura vecchia della piastrella annullata | Basso |
| Crediti: il nome deve coincidere con la coda | Basso |
| Nessun avviso di errore se il canale si sta solo chiudendo | Basso |

Una prova estranea, `S25AccessTest.accessAlreadyGranted…`, è caduta in 2 corse su 27 senza legame con le protezioni tolte: sembra intermittente.

## 5. Verdetti

**Pronto per la prova sul telefono di stasera? Sì.** Stop, Verifica e Home, righe e seconda coppia reggono. Se in una versione vecchia era stato scelto Disabilita, dopo l'aggiornamento i controlli possono riaccendersi: è il rilievo A. Conviene anche aprire l'app subito dopo aver chiuso e riaperto la custodia, per il rilievo B.

**Pronto da unire? «Da unire dopo i ritocchi».**
- **Prima di unire:** A, perché annulla una scelta dell'utente; B, perché il rilievo 6 risulta chiuso ma non lo è; C, perché è una regressione e si corregge in poco. Aggiungerei le prove per le quattro protezioni di peso alto e sistemerei la prova che può bloccarsi.
- **Possono seguire:** D, i primi due ritocchi di E e le altre protezioni scoperte.
