# Revisione GPT-6.3 Astra xhigh · Soloist giro 2, `t3/fluidify-soloist-giro2` `5719e619` (15/12, 21:2x)

Revisore indipendente in sola lettura. Giro 1 `527957f0..0c2820d6`, giro 2 `0c2820d6..5719e619`. Testo riportato dall'orchestratore.

**Verdetto: da non unire.** Restano tre rischi alti nella gestione dell'audio e del passaggio fra player; S2 richiede ancora la prova sul Galaxy S25.

## I 16 punti del giro 1

| Punto | Esito | Nota |
|---|---|---|
| Opus 1 | in parte | Il Play ora manda l'URI del brano scelto e `context://` con lo stesso URI; manca la prova che Soloist accetti e tenga tutta la lista |
| Opus 2 | risolto | `published_context` tolto, librespot torna com'era (resta il vecchio `spotify:web-api`) |
| Opus 3 | risolto | Il filtro tiene radio, raccolte e podcast |
| Opus 4 | risolto | Avvisi rimessi in 8 lingue; la frase sulla distribuzione sta nel passo di download |
| Opus 5 | risolto | La copia del registro riporta lo scarto locale, anche col cambio d'ora |
| Opus 6 | risolto | Il filtro riconosce i tag in più (ma vedi punto 7 sotto) |
| Opus 7 | risolto | Rapporto presente |
| Astra 1 | in parte | La perdita del focus ferma il PCM e conserva la pausa; la pausa volontaria resta scoperta |
| Astra 2 | in parte | Il servizio rinvia il passaggio durante la chiamata; restano il trasferimento esterno e il passaggio inverso |
| Astra 3 | in parte | Generazione verificata in preparazione, invio e dentro Spirc; i comandi separati che seguono l'adozione restano eseguibili |
| Astra 4 | in parte | Il rischio si sposta sul Play diretto a Soloist |
| Astra 5 | risolto | Nuova richiesta e generazione all'ultimo rilascio |
| Astra 6 | risolto | `track_uri` omesso per ogni brano ripetuto |
| Astra 7 | in parte | Il controllo Rust dei 2,5 s usa il meccanismo vero; il finto Soloist Kotlin accetta per costruzione |
| Astra 8 | in parte | La prova legge la struttura Android dalla radice; Proton Pass resta da vedere sul Galaxy |
| Astra 9 | risolto | Account e chiave tornati nell'avviso in 8 lingue |

## Problemi nuovi o ancora scoperti

| N. | Gravità | File:riga | Difetto | Scenario | Correzione proposta |
|---|---|---|---|---|---|
| 1 | alta | `SoloistPlayer.kt:442, 458` | La pausa volontaria abbandona subito il focus senza bloccare il PCM né conservare la pausa per la riconnessione | Pausa premuta, WebSocket che cade prima dell'invio o della conferma: la musica può continuare | Anche per la pausa volontaria: blocco locale e pausa persistente; prova con la caduta prima dell'invio e prima della conferma |
| 2 | alta | `PlaybackService.kt:1084`, `SoloistAudio.kt:135`, `Soloist.kt:243` | Il rinvio durante la chiamata precede anche i trasferimenti esterni; il ponte PCM parte autorizzato appena l'account è confermato | Librespot sospeso per una chiamata, dal PC si trasferisce a Soloist: il processo può scrivere audio senza un controller che lo fermi | Legare l'uscita PCM al focus effettivo anche prima del player; prova del trasferimento esterno durante la chiamata |
| 3 | alta | `engine.rs:3146, 2960`, `spirc.rs:922` | La revoca protegge `Adopt`, ma `play()` può accodare `Activate` e `Play` senza generazione; anche il caricamento accoda `Activate` e `Load` separati | Spirc occupato, adozione e ripresa in coda, Soloist prende la riproduzione: l'adozione è scartata ma `Activate` riprende la sessione | Verifica della generazione anche sui comandi locali che attivano o riavviano il dispositivo; prova attraverso la coda di Spirc |
| 4 | media | `SoloistPlayer.kt:165`, `SoloistEngine.kt:1227` | La ripresa automatica parte prima delle risposte su stato e coda | Fine chiamata a canale caduto, nel frattempo il PC prende la musica: il vecchio player manda Play | Aspettare uno stato aggiornato e verificare dispositivo, brano e intenzione prima del Play |
| 5 | media | `SoloistPlayer.kt:417, 189` | La richiesta di ripresa è consumata prima che il Play sia inviato | Due cadute consecutive: alla seconda manca la ripresa | Tenere la ripresa fino all'invio confermato; prova con due cadute |
| 6 | media | `PlaybackService.kt:1106, 1726` | La protezione della ripresa durante il cambio va in una sola direzione | Soloist suona, chiamata, Soloist indisponibile, ritorno a librespot: librespot resta fermo dopo la chiamata | Tenere il diritto di ripresa anche nel ritorno a librespot |
| 7 | bassa | `SoloistLog.kt:89`, `SoloistLogTest.kt:53` | La regex nasconde qualsiasi errore PipeWire che finisce con `failed!!` | `PipeWire write failed!!` sparisce dagli errori | Limitarla all'inizializzazione; prova con le due punteggiature |
| 8 | bassa | `SoloistEngineTest.kt:92, 992, 1410` | Attese ancora sensibili ai tempi dei thread; `ports` letta senza sincronizzazione; finestra di 500 ms | Un thread lento fa scadere l'attesa | Sincronizzare e aspettare la fine vera del lettore del registro |

**S2 sul telefono resta decisiva.** In librespot la ricezione privilegia l'URI del comando (`spirc.rs:1520`) e `context.rs:399` integra solo i brani trovati nel contesto risolto: se Soloist fa lo stesso, potrebbe accettare il brano iniziale e perdere il resto della coda. Sul Galaxy: 30 brani dall'indice 20 a 12.345 ms, audio oltre 2,5 e 8 s, due minuti di ascolto e due di pausa, successivo e precedente, la seconda A in A-B-A-C, trasferimento al PC dopo uno skip e ritorno, fine lista con Autoplay acceso e spento; nessuna riattivazione di librespot, nessun rifiuto del Play, nessun trasferimento indesiderato.

**Limiti:** revisione statica dei due diff; 24 XML confrontati; le tre prove instabili sull'account e sui ritentativi risultano chiuse. Nessuna esecuzione di Gradle, Cargo o dispositivo.
