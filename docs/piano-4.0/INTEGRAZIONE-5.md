# Fluidify 4.0 · Integrazione 5

- **Base** `08eca34f` su `t3/fluidify-4`. Ramo di verifica `t3/fluidify-int5`.
- **Fluid Engine** R29, `217c2d52bf227bfef9ddc676bd4ecccb7ec72d8d`. Il controllo dell’engine riconosce 15 moduli e il sottomodulo pulito.
- **Modifiche riunite** [R29](engine/R29.md), [Soloist S8](soloist/S8-SICUREZZA.md) e [accesso E4](correzioni/LOGIN-E4.md).

## Gli incroci

| Percorso | Verifica nel codice |
|---|---|
| Wrapped e riconnessione | `WrappedStories` passa sfondo e accento a `FluidStories` e usa il suo colore del testo. Le barre seguono il visore dell’engine. Il riquadro del brano chiede un’aggiunta con conferma al servizio. Durante la riconnessione Soloist espone solo comandi di lettura. Il servizio verifica il comando di modifica prima di toccare la coda. Se rifiuta, il riquadro torna disponibile senza spunta né vibrazione di conferma. |
| Lettore e miniplayer | `SoloistPlayer` aggiorna i comandi quando cambia `reconnecting`. `PlayerState` li rilegge negli eventi di Media3. Il lettore mostra «Riconnessione · comandi sospesi» al posto dell’indicatore della qualità. I pulsanti di trasporto e lo scorrimento del brano seguono la disponibilità dei comandi. |
| Accesso, uscita e cambio account | Il nuovo accesso aspetta la disconnessione del vecchio account, compresa la pulizia di Soloist. Prima di salvare il risultato ricontrolla il tentativo e la generazione delle credenziali. L’uscita annulla sia l’accesso principale sia quello Web API. Quest’ultimo verifica l’identità con `/me` prima del salvataggio e ricontrolla l’account, il client e la generazione dopo l’attesa. |
| Visibilità del browser | I due intent sotto `queries` consentono di vedere le attività HTTPS navigabili e i servizi Custom Tabs. Le query danno visibilità ai pacchetti per la scelta del browser. Il servizio del login è privato. [Visibilità dei pacchetti su Android](https://developer.android.com/training/package-visibility/use-cases#open-urls) |

## L’accesso a Spotify

- **State e PKCE.** Ogni tentativo genera un nuovo `state` casuale e un nuovo verificatore. A Spotify va la sfida `S256`. Il verificatore resta nell’app fino allo scambio del codice. Il listener ascolta solo su `127.0.0.1:5588`, verifica il percorso e lo `state`, poi il codice che effettua lo scambio verifica di nuovo lo `state`.
- **Ritorno alla copia che ha aperto il browser.** La porta può avere un solo proprietario. Il listener manda ad Auth Tab un indirizzo di chiusura derivato dal pacchetto della copia che ha aperto la scheda. L’indirizzo trasporta solo il segnale di chiusura. La app ottiene il risultato di navigazione dalla propria scheda e usa esclusivamente il listener per ricevere il codice OAuth. Con una Custom Tab il browser mostra la pagina locale che invita a tornare all’app. [Chrome, Auth Tab](https://developer.chrome.com/docs/android/custom-tabs/guide-auth-tab)
- **Durata del servizio.** `SpotifyLoginKeepAlive` tenta la promozione prima di aprire il browser. Il `finally` lo ferma dopo scambio, errore, annullamento o scadenza. La chiusura di Auth Tab interrompe subito l’attesa del tentativo che l’ha aperta. Nel ripiego, se il browser non segnala la chiusura, l’attesa del ritorno scade entro cinque minuti. L’app può annullarla prima.
- **Android 14–17.** Il manifest dichiara `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC` e il tipo `dataSync`. L’avvio avviene dal percorso esplicito di accesso e il rifiuto del sistema lascia disponibile il browser. Con target 35, Android 15 e successivi applicano il limite cumulativo di sei ore in 24 ore ai servizi `dataSync` in background. `onTimeout` rimuove la notifica e ferma il servizio. La lettura di Android 17 riguarda la copia attuale, con target 35, e browser e app nello stesso profilo. La prova reale del sistema e del browser resta nella sessione sul telefono. [Tipi di servizio](https://developer.android.com/develop/background-work/services/fgs/service-types), [Limiti di durata](https://developer.android.com/develop/background-work/services/fgs/timeout), [Android 17 e profili](https://developer.android.com/work/versions/android-17#localhost-restriction)

## Correzioni

| Difetto | Correzione | Prova al PC |
|---|---|---|
| Una nuova anteprima del Wrapped poteva prendere il focus audio mentre Soloist era in riconnessione e la pausa non era disponibile. | Il Wrapped aspetta il ritorno dei comandi prima di chiedere il focus per un’anteprima. Una richiesta in attesa viene ritirata. Un’anteprima che aveva già il focus può continuare. | `WrappedFocusPolicyTest` verifica l’attesa, il ritiro, il ritorno dei comandi e il focus già ottenuto. |
| Una risposta OAuth d’errore o un JSON incompleto poteva finire nei log attraverso il messaggio dell’eccezione. | Gli errori dello scambio riportano il codice HTTP. La lettura dei dati OAuth e di `/me` segnala il tipo di risposta malformata senza includerne il corpo. | `ManualOfflineOAuthTransportTest` usa due risposte locali sintetiche e controlla che l’eccezione e la sua catena siano prive del contenuto privato. |
| Chiudendo Auth Tab, l’attesa proseguiva fino alla scadenza. | L’esito di annullamento chiude il listener del tentativo che ha aperto la scheda, anche se l’attività è stata ricreata. Un ritorno già ricevuto può completare lo scambio. | `SpotifyLoginBrowserTest` verifica quale tentativo riceve l’annullamento. `SpotifyLoginKeepAliveTest` verifica il rilascio del servizio e della porta. `OAuthLoopbackReceiverTest` copre anche la chiusura dopo il ritorno valido. |
| Se il browser prescelto diveniva indisponibile, il ripiego poteva fermarsi al primo errore. | Il ripiego prova il browser successivo fra i candidati HTTPS quando il primo non si apre. | `SpotifyLoginBrowserTest` simula un primo browser indisponibile e verifica l’apertura del secondo. |

## Le corse

Le corse passano dalla coda condivisa con il JBR 21.0.10 di Android Studio e la cache di build disattivata. Il lotto con Soloist compila il core per `arm64-v8a` e `armeabi-v7a`. I log e i conteggi sono in `build/int5/`.

| Corsa | Esito | Verifica |
|---|---|---|
| `fy-int5-con-soloist` | **PASS**, 33 min 39 s dopo 59 min 38 s in coda | `--continue`, entrambi gli APK debug, controllo release con `release-soloist.txt` e tutte le suite richieste. |
| `fy-int5-senza-soloist` | **FAIL**, 21 min 31 s dopo 3 min 33 s in coda | Manifest release e Wear verdi. Il task Wear è stato rieseguito con `--rerun`. Un solo rosso di sincronizzazione nella suite dell’app. |
| `fy-int5-volume-isolato` | **PASS**, 1 min 1 s dopo 4 min 16 s in coda | Solo il metodo di `I5VolumeDispatchTest` che ha fallito, con `-Pfluidify.soloist=false` e `--tests`. Un XML, un test, zero fallimenti, errori o salti. |

### Conteggi dagli XML JUnit

| Modulo | Con Soloist | Senza Soloist |
|---|---:|---:|
| `:app` | 2.601 | 2.601, 1 fallito |
| `:core` | 62 | — |
| `:wear` | 203 | 203 |
| `:wear-protocol` | 97 | — |
| `:soloist` | 170 | — |
| **Totale** | **3.133** | **2.804, 1 fallito** |

La corsa con Soloist conta 423 XML e zero fallimenti, errori o salti. Quella senza Soloist conta 376 XML, un fallimento, zero errori e zero salti. Sono verdi in entrambe le corse le prove della chiusura del servizio al timeout Android, dell’annullamento di Auth Tab, dell’identità Web API, dei comandi Soloist durante la riconnessione e di coda, barre e anteprime del Wrapped.

Il fallimento è in `I5VolumeDispatchTest.functionalPermitStillRequiresFencedForegroundAndRejectsRevocation`. Dopo i 500 ms concessi dal test, il thread risultava ancora `RUNNABLE` invece che `TIMED_WAITING`. L’asserzione è nel codice di preparazione, alla riga 147, prima di revocare il permesso. La stessa classe aveva già mostrato un’intermittenza di attesa su R23. Il singolo metodo è passato al rilancio nella stessa configurazione e sullo stesso codice. [Rapporto R23](engine/INTEGRAZIONE.md#le-tre-differenze-rispetto-alla-base)

Le 62 voci con Soloist coincidono con `release-soloist.txt`. Le 58 senza Soloist coincidono con `release.txt`. Rispetto alle liste S8, la risoluzione dell’unione aggiunge in entrambe la riga `service dev.lelonio.square.auth.SpotifyLoginKeepAlive exported=false`. Entrambi i manifest risultanti dichiarano le due query del browser e il servizio privato di tipo `dataSync`.

La verifica al PC copre compilazione, test, manifest e contenuto degli APK. Il ritorno con browser e account reali, il focus audio e la resa del Wrapped restano da verificare nella [prova sul telefono](correzioni/LOGIN-E4.md#prossima-prova-sul-galaxy-a1-e-c12).

## APK per il telefono

- **Copia di prova** `C:\Users\casua\Documents\Fluidify-prove\fluidify-e4-1ef4daa7.apk`, dal codice `1ef4daa7`, copiata e resa di sola lettura.
- **SHA-256 del file** `8c55411757b1e23cde6ab28fed92976ca54b91ce09bae836e2cea8f78304aad9`.
- **Pacchetto e versione** `dev.pampa.fluidify.e4`, «Fluidify E4 Test», `2.1.0-beta.7` (31). L’APK del telefono include Soloist per ARM64. L’APK debug Wear contiene il core ARM64 e ARMv7.
- **Firma** `apksigner verify --print-certs` ha verificato il firmatario v2 `C=US, O=Android, CN=Android Debug`. SHA-256 del certificato `d7a409a3686ee645449d08741e8015af3f2fef436058167b0b86b6003e12497e`, uguale al certificato del precedente APK E4.

### Librerie Soloist

Tutte le 12 librerie in `lib/arm64-v8a/` coincidono con i riferimenti. Per le otto glibc il riferimento è [SHA256SUMS](../../soloist/runtime/glibc/SHA256SUMS). Per le quattro compilate dal NDK ho verificato sia la corrispondenza con i binari appena generati, sia quella con i binari e l’APK di S8 al commit `0da472cb`. Le sorgenti e la ricetta di compilazione del runtime sono identiche a S8. SHA-256 dell’APK di riferimento S8 `8332c046c9449e4b9e05aefd6215871b3187f8ba247dfe319269892383e5b129`.

| Libreria | SHA-256 |
|---|---|
| `libsqatomic.so` | `6465c95aef505776652e9caf582d54c67b8e6314ae5a26973bd188b8f5d56c8e` |
| `libsqaudit.so` | `971fcfe1ccc9b0eda74528b6ba97a08bdb6ab279b852f8ef9606828e816ada27` |
| `libsqc.so` | `c56d90fb403146ec0a7302572fbc8a0f187f31ea5db1245803b458f4974cab26` |
| `libsqdl.so` | `8023ba7cb6ecabb57d1910ecd24ce347cba5653d1b547d9c7950301ed59716ca` |
| `libsqgcc.so` | `9a146967dc38c3820c5dc21c3209812655f66b6551264072b187bd0e787947e0` |
| `libsqguard.so` | `b14825835fc35634b891bc174bf540ebe71a16620c58bbbf91537852f67fa490` |
| `libsqlaunch.so` | `3e2ec0807d973d38edbefbade7e9bccde662c8665f834b7578f2fa23164e75f2` |
| `libsqld.so` | `97a18c8e2e08769a40107c2457a2d608e590d1de579df89ba2e311df9bb90b1f` |
| `libsqm.so` | `a8afb2d1f4a0c5e14c0fc82f794ec839eafe29738907aa92895410f57630bbe2` |
| `libsqpthread.so` | `b4f0bcbb029e42861545757592356a490d87ef42cfa8a7f2d4295846e42698b5` |
| `libsqpulse.so` | `ea9b9d2358801e13b23f95233fc291a298a9b7a820d5aa85f67c54c62f3e5b62` |
| `libsqrt.so` | `a4b07c4b8bf45da4ec97170e6cd15097c42af1f94124a9ab251551a9a0a79556` |
