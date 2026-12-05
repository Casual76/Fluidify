# Accesso a Spotify su Fluidify E4

## Che cosa succedeva

Fluidify E4 apriva Spotify in una scheda del browser e aspettava il ritorno su `http://127.0.0.1:5588/login`. Quell’indirizzo indica il telefono stesso. Il browser manda una richiesta alla porta 5588 e a riceverla è il processo che l’ha aperta. Nel codice precedente la risposta mostrava solo «Puoi tornare all’app». Anche se Fluidify riceveva il codice da Spotify, quella pagina non poteva chiudere la scheda o riportare E4 davanti. [Spotify, indirizzi di ritorno](https://developer.spotify.com/documentation/web-api/concepts/redirect_uri)

Quando il browser o Spotify prende lo schermo, Android può mettere il processo di Fluidify in cache e sospenderne i thread. La scheda può quindi aspettare una risposta che il processo, in quel momento, non riesce a scrivere. Square ha descritto lo stesso guasto con `ERR_CONNECTION_TIMED_OUT` e l’ha corretto nel commit `0960eb44`, usando un servizio in primo piano durante l’accesso. Fluidify aveva già la correzione di `1ba78d02` per le connessioni aperte in anticipo dal browser, ma mancava il servizio. Il successivo `91a446eb` di Square riguarda le credenziali rimaste vuote dopo un aggiornamento. [Android, sospensione dei processi in cache](https://source.android.com/docs/core/perf/cached-apps-freezer) · [Square, 0960eb44](https://github.com/Lelonio/Square/commit/0960eb44)

Sul Galaxy sappiamo che Alessio ha avviato l’accesso e che il giro di prove si è fermato con la scheda ancora aperta. «Apri con» è stato osservato all’aggancio T3, prima dell’accesso. Se «Continua nell’app» apre Spotify ufficiale e quello lancia un normale intent web verso `127.0.0.1`, Android può riaprire un browser, eventualmente chiedendo quale usare. La richiesta raggiunge E4 solo se il suo listener risponde. Spotify documenta l’autorizzazione tramite la sua app per chi integra il suo SDK, ma quella documentazione non descrive il pulsante osservato nella pagina web. Per il caso del 5 dicembre restano da verificare l’intent effettivo, l’arrivo della richiesta e lo stato del processo. [Resoconto del Galaxy](../PROVE-5-12-S25.md) · [Spotify, autorizzazione Android](https://developer.spotify.com/documentation/android/tutorials/authorization) · [Android, scelta dell’app per un intent](https://developer.android.com/training/basics/intents/sending#disambiguation-dialog)

E4 e Fluidify vero hanno processi distinti e condividono la porta 5588. Il blocco in memoria separa gli accessi nello stesso processo. Se l’altra copia sta ascoltando, quella che arriva dopo trova la porta occupata già prima di aprire il browser. Un tentativo precedente terminato libera la porta. Nel caso del Galaxy la pagina di accesso si era aperta, quindi E4 aveva ottenuto la porta. Non serve cambiare indirizzo. Spotify permette porte dinamiche quando il loopback è registrato senza porta, condizione che non abbiamo verificato per il client usato qui. [Spotify, porte dinamiche](https://developer.spotify.com/documentation/web-api/concepts/redirect_uri#loopback-addresses-and-port-numbers)

## Correzione

- Entrambi gli accessi, quello per ascoltare e quello facoltativo per la Web API, avviano un servizio temporaneo prima di aprire il browser. Il servizio mantiene il processo attivo mentre aspetta Spotify e scambia il codice. Si ferma anche quando si annulla, scade l’attesa o si verifica un errore. Se Android rifiuta il servizio, il browser si può comunque aprire e vale il limite di attesa.
- Con un browser che supporta Auth Tab, per esempio Chrome 137 o successivo, il listener riceve prima la risposta di Spotify e controlla che appartenga al tentativo in corso. Poi fa navigare la scheda a un indirizzo di chiusura dedicato al pacchetto che l’ha aperta. La scheda restituisce il controllo alla stessa attività. L’indirizzo passato a Spotify resta `http://127.0.0.1:5588/login`. Il secondo indirizzo serve solo a chiudere la scheda e non trasporta dati dell’accesso. [Chrome, Auth Tab](https://developer.chrome.com/docs/android/custom-tabs/guide-auth-tab)
- Sugli altri browser si apre una Custom Tab nel browser scelto. Alla fine la pagina locale invita a tornare all’app. La schermata di accesso spiega prima di partire che si può accedere con e-mail nel browser. Questa è la strada da usare se il pulsante per Spotify ufficiale apre un’altra app o si ferma. La scelta del browser evita la consegna dell’URL iniziale a un’app diversa. Il browser può ancora aprire un’app quando si tocca un collegamento esplicito, a seconda di come implementa le Custom Tabs. [AndroidX, opzioni delle Custom Tabs](https://developer.android.com/reference/androidx/browser/customtabs/CustomTabsIntent.Builder)
- Un accesso già in corso nell’altra copia dà un messaggio e lascia riprovare. Una richiesta estranea non chiude la scheda e una connessione parziale ha un tempo massimo. Le frasi di accesso sono disponibili in tutte le otto lingue dell’app.

## Prossima prova sul Galaxy, A1 e C12

1. Installa l’APK E4 a fianco di Fluidify e lascia Spotify ufficiale installato. Apri **Fluidify E4 Test** e premi **Accedi con Spotify**. Tieni un solo accesso in corso. La prova d’accesso si fa sulla copia E4.
2. Se appare **Continua nell’app**, prova quel percorso. Annota se resta nel browser, se apre Spotify ufficiale o se compare **Apri con**, e in quale punto. Se finisci in Spotify senza tornare a E4, torna a E4 e verifica se risulta collegata. Se è ancora in attesa, tocca **Annulla** e riprova con **e-mail nel browser**. Alessio inserisce da sé gli eventuali dati richiesti da Spotify.
3. Lascia la pagina di Spotify aperta almeno 15 secondi prima di finire. Con Auth Tab, dopo la conferma la scheda deve chiudersi e riportarti a **Fluidify E4 Test**. Con una Custom Tab, chiudi la pagina locale quando dice che puoi tornare all’app. In entrambi i casi controlla che E4 risulti collegata. Annota a parte l’esito del percorso con il pulsante e quello con e-mail.
4. Chiudi **solo E4** dalle Recenti e riaprila. L’accesso deve restare. Ripeti C12 con un altro browser se disponibile. Su una copia di prova puoi anche annullare un tentativo e ripartire subito, verificando che il browser si riapra e che l’accesso riesca.

## Verifiche al PC

I test sul socket usano richieste locali di prova. Controllano che il ritorno di Auth Tab indichi la copia giusta senza aggiungere dati dell’accesso, che una richiesta di un altro tentativo non lo interrompa, che la porta occupata sia segnalata e torni disponibile e che le connessioni parziali scadano. Il test Android su JVM controlla l’avvio del servizio prima di aprire il browser e lo stop anche su annullamento. I test già presenti coprono il blocco della rete in modalità manuale e l’identità dell’account Web API.

| Corsa in coda, JBR 21 | Esito | XML e test |
| --- | --- | --- |
| `fy-login-e4-mirati` | FAIL in compilazione | La riconnessione Web API aveva ancora un richiamo con la vecchia firma. Corretto prima di ripetere la corsa. |
| `fy-login-e4-mirati-verifica` | PASS | 4 XML, 33 test, 0 falliti, 0 errori, 0 saltati. |
| `fy-login-e4-unit-senza-soloist` | FAIL, corsa interrotta | 159 XML parziali, 1.245 test registrati, 1 fallito, 0 errori XML, 1 saltato. Una coroutine dell’aspetto Pampa ha generato un’eccezione Robolectric prima di un test della Jam. Il processo dei test è terminato con codice 10. |
| `fy-login-e4-unit-senza-soloist-verifica` | PASS | 334 XML, 2.589 test, 0 falliti, 0 errori, 0 saltati. La suite intera è terminata, incluso `SpotifyJamTest`. |
| `fy-login-e4-unit-apk-soloist` | PASS | `:app:testDebugUnitTest` e `:app:assembleDebug` con `-Pfluidify.soloist=true`. 334 XML, 2.589 test, 0 falliti, 0 errori, 0 saltati. |

La chiusura effettiva della scheda e «Continua nell’app» sul Galaxy restano da verificare nella prossima sessione.

## APK per il Galaxy

- File `app/build/outputs/apk/debug/app-debug.apk` nel worktree `D:\t3-worktrees\Fluidify\t3-9de197cf-921f80de801e845a`, codice `7cecf8c3`.
- SHA-256 `bbdc6825099d74e2049f294416fdb637d4177c7ecd9fd3c4bd9c434a30eb4f20`.
- `dev.pampa.fluidify.e4`, «Fluidify E4 Test», `2.1.0-beta.7` (31). Sono incluse `arm64-v8a` e `x86_64`, con Soloist incluso per ARM64.
- Firma di debug valida e corrispondente a quella del precedente APK E4 sul Galaxy, con impronta del certificato `d7a409a3686ee645449d08741e8015af3f2fef436058167b0b86b6003e12497e`.
- Il manifest dell’APK contiene il servizio di accesso privato con tipo `dataSync`.
