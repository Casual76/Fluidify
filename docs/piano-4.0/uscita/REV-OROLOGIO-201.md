# Revisione: orologio e telefono di versioni diverse

Il giudizio vale sulla testa `0d4e3f9f`. Copia completa in [REV-OROLOGIO-201.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-OROLOGIO-201.md). I rimedi sono in [rimedi.diff](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-orologio-201/rimedi.diff), le prove nella stessa cartella.

## Giudizio: pronto da unire, niente blocca l'uscita

Non ho trovato un modo realistico di perdere musica o di dare a un orologio le cose di un altro account. Prima di uscire conviene però mettere i punti 1, 2 e 3: sono poche righe.

Tutto è provato al PC, con i protocolli e i file veri delle versioni vecchie. Bluetooth, suono e installazione non li ho provati.

## Da mettere prima dell'uscita, se si può

**1 · Rientro nell'account sul telefono 2.0.1: l'orologio resta fermo e dice una cosa falsa** (media, eseguito) · `link/PhoneLink.kt:137`
- **Passi:** sul telefono 2.0.1 esci e rientra. Poi premi Play dalla tessera dell'orologio 3.0.
- **Si vede:** «Aggiorna Fluidify sul telefono» a ogni tocco, finché non apri l'app sull'orologio.
- **Stessa causa:** se si perde la risposta al primo saluto, si legge «Telefono non raggiungibile» a ogni tocco.
- **Rimedio provato:** salutare di nuovo il telefono finché manca qualcosa. Il primo tocco va a vuoto, il secondo funziona.

**2 · Telefono 3.0 addormentato, orologio 2.0.1: il primo tocco va perso** (medio-bassa, rifiuto eseguito) · `PhoneWearBridge.kt:705`, `WearRpcHandler.kt:54`
- **Passi:** con l'app del telefono chiusa dal sistema, tocca una playlist dalla tessera.
- **Si vede:** un errore generico; al secondo tocco va. Play e Pausa funzionano subito.
- **Quando:** a ogni risveglio del telefono, non solo «appena aggiornato» come dice il rapporto.
- **Rimedio:** dire l'account prima di decidere. Compila e le prove restano verdi, ma l'effetto vero si vede solo con un orologio.

**3 · Le protezioni fra account del telefono non hanno prove** (media, eseguito) · `PhoneWearBridge.kt:755`, `WearAuthGranter.kt:51`, `WearRpcHandler.kt:54`
- Il codice è giusto. Ma se il telefono rispondesse a qualunque orologio senza sessione, le 101 prove resterebbero verdi: `OrologioVecchioTest` riscrive la regola invece di usare quella vera.
- **Rimedio provato:** `TelefonoSenzaSessioneTest`, rossa con ognuna delle tre protezioni tolte. Resta scoperto il collegamento in `WearRpcHandler`.

## Può aspettare

| n. | Che cosa si vede | Dove | Rimedio |
|---|---|---|---|
| 4 | Dalla beta: chi aveva assegnato i vecchi download e poi tolto una raccolta tiene gli originali per sempre, in spazio non contato. Lo stesso per i brani riscaricati a un'altra qualità | `WatchDownloadStore.kt:184` | Provato per le raccolte tolte |
| 5 | Una raccolta tenuta di nuovo ma mai letta nasconde quella vecchia: 0 brani finché non torna il telefono. I file ci sono | `WatchDownloadFiles.kt:293` | Provato |
| 6 | Elenco della 2.0.1 rovinato: «Assegna» fallisce sempre e dice «orologio quasi pieno», che è falso | `WatchDownloadStore.kt:120` | Da scrivere |
| 7 | Un brano scaricato a metà resta indietro se l'account ha già una sua cartella | `WatchDownloadStore.kt:167` | Provato |
| 8 | Orologio 2.0.1 che scarica da un telefono 3.0: 4 tentativi a vuoto per brano, circa 17 secondi, poi il Wi-Fi | `WatchFileServer.kt:118` | Rispondere «no» subito; non provato |
| 9 | Senza rete, la notifica di aggiornamento non riuscito può tornare a ogni saluto dell'orologio vecchio | `WatchUpdateCoordinator.kt:254` | Non mostrarla per la ricerca automatica |
| 10 | Telefono 2.0.1 che non dice il nome e ha un altro account: le sue pagine si salvano come dell'account dell'orologio. Raro, e la 2.0.1 faceva già così | `PhoneAccountSession.kt:97` | Senza nome non scrivere su disco |
| 11 | Telefono 3.0 senza account: Play dice «Telefono non raggiungibile». C'era già prima di questo ramo | `I12CommandDelivery.kt:75` | Usare la frase già tradotta sull'accesso |

I punti 4, 5, 6, 7 e 9 li ho eseguiti. L'8 e l'11 li ho solo letti. Del 10 ho eseguito la regola.

## I limiti dichiarati

- **Qualità a 160 e «prima Wi-Fi»:** chiusi dalle due aggiunte, che ho letto e sono giuste.
- **File via Bluetooth e primo accesso con l'orologio 2.0.x:** possono restare. Chi ha già fatto l'accesso scarica col Wi-Fi.
- **«Un tocco può andare a vuoto una volta»:** da correggere col rimedio 2.

## Che cosa ho provato a rompere senza riuscirci

- **Falso «telefono vecchio»:**
  - telefono 3.0 appena acceso, senza account o senza sessione;
  - telefono aggiornato a orologio acceso;
  - due telefoni;
  - dati rimasti da prima e uscita superata da una voce vecchia.
- **Account diversi:** con il telefono 2.0.1 che dice il nome, quello che si vede e quello che parte sono dello stesso account. Un orologio 2.0.x non riceve Home, Libreria o playlist finché non gli è stato detto il nuovo account, e mai le chiavi dei download.
- **Uscita vera:** uscita e cambio di account, da 3.0 e da 2.0.1, chiudono sempre download e credenziale. Che il suono si fermi non è provato.
- **Musica:**
  - 500 brani, in 30–130 ms sul PC;
  - cartelle non scrivibili in tre punti;
  - file o schede mancanti;
  - brano in arrivo proprio allora;
  - letture e una raccolta tolta durante lo spostamento, 20 volte;
  - seconda apertura.
- **Doppioni della beta:** quelli tolti erano davvero uguali, byte per byte.
- **Aggiornamento dell'orologio:** rispetta scelta e rete non a consumo, e non si ripete all'infinito. Batteria e musica in corso le decide l'orologio, come prima (letto).
- **Batteria:** in più c'è un saluto per ogni versione nuova e una piccola richiesta a ogni saluto finché l'orologio è vecchio. Chi ha i doppioni della beta li fa rileggere tutti una volta, anche fuori carica.
- **Difetti rimessi:** 29, di cui 13 visti dalle prove e 16 no. Dei 16 contano soprattutto quelli del punto 3 e la spinta automatica che smette di aspettare il Wi-Fi.
- **Prove dell'autore rifatte:** orologio 230 verdi, telefono 101 verdi, e uguali con i miei rimedi. Fuori restano le altre schermate dell'orologio, `WearStringsTest` e `WatchSelectionTest`.

**Unione:** nessun conflitto con `origin/t3/fluidify-4` né con `t3/fluidify-vecchi-download-24-12` (`8986948a`, solo in locale), e non ho trovato codice che cambia senso. Con tutti e tre insieme il codice del telefono compila, salvo 13 nomi di testi nuovi che mancavano nelle risorse vecchie che ho usato.

Attenzione alla versione: nel ramo d'unione è ancora la 31, quella della beta.7. Il saluto automatico parte una volta per numero, quindi fra due build di prova con lo stesso numero non riparte.

## Da provare con un orologio vero, dal più importante

1. 2.0.1 su tutti e due, una playlist sull'orologio, qualità 320. Aggiorna solo l'orologio e stacca il telefono: la playlist c'è, **suona**, e la qualità è 320.
2. Ricollega il telefono 2.0.1. Senza aprire l'app, dalla tessera: Play e Avanti. Poi aprila: cuore, Libreria, ricerca, coda.
3. Aggiorna il telefono mentre l'orologio suona: la musica non si ferma e i comandi continuano.
4. Al contrario: aggiorna solo il telefono, chiudi la sua app e tocca una playlist dalla tessera dell'orologio 2.0.1. Poi, col Wi-Fi, l'aggiornamento dell'orologio deve partire da solo.
5. Telefono 2.0.1: esci e rientra, poi Play dalla tessera.
6. Telefono 3.0: esci mentre l'orologio suona da solo. Il suono si ferma; con un altro account non si vede niente del primo.
7. Dalla beta.7 con i download assegnati: spazio prima e dopo, e batteria nella prima ora.
8. Spegni l'orologio durante la prima apertura.

## Note

- **Un mio errore:** verso le 15:34 UTC un mio comando ha chiuso tutti i processi `JUnitCore` di questo utente, non solo i miei. Non ho trovato segni di corse altrui. Se una prova lanciata a mano è caduta a quell'ora, va rifatta. Le corse Gradle non erano toccate.
- La copia comune non ha file né rami cambiati. Per provare l'unione ho però creato qualche oggetto git senza nome, compreso un commit di prova che non sta su nessun ramo: git li toglierà da solo.

---

**Orchestratore (24/12):** 1, 2, 3 e gli altri con rimedio provato all'autore, poi si unisce. I passi con un orologio vero vanno nelle prove di Alessio, se vuole prestarlo.
