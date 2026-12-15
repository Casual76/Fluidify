# Revisione Opus 5.5 · Soloist giro 2, `t3/fluidify-soloist-giro2` `5719e619` (15/12, 21:3x)

Revisore indipendente in sola lettura. Testo riportato dall'orchestratore.

**Verdetto: da unire dopo i ritocchi.** Prima di una release S2 va provata sul S25, e il caso della chiamata durante la prova di Soloist (problema 2) va chiuso o almeno provato.

In `5719e619` il Play per una lista interna porta `context.uri` = il brano scelto e `url` = `context://<brano>`, con tutta la lista nella pagina (`SoloistMessages.kt:188-198`). Librespot non pubblica più l'URI del brano: lo stato torna a `spotify:web-api`.

## I 16 punti del giro 1

| Punto | Esito | Nota |
|---|---|---|
| Opus 1 | in parte | Usa il ripiego proposto (brano come uri e url); l'accettazione da parte di Soloist è un'ipotesi, il finto accetta per costruzione |
| Opus 2 | risolto | `published_context` tolto; `spotify:web-api` torna e S3 resta aperto |
| Opus 3 | risolto | |
| Opus 4 | risolto | Avvisi presenti nelle 8 lingue; un dettaglio in turco (problema 6) |
| Opus 5 | risolto | `XXX` nella copia, UTC solo nella segnalazione |
| Opus 6 | risolto | `containsMatchIn` |
| Opus 7 | risolto | |
| Astra 1 | risolto | PCM bloccato subito, pausa conservata fino all'autenticazione; prove con player, engine e AudioTrack veri; restano casi minori (3–5) |
| Astra 2 | in parte | Cambio rinviato se librespot aspetta la ripresa; resta la chiamata durante la prova di Soloist (problema 2) |
| Astra 3 | risolto | Generazione letta prima della coda e ricontrollata da Spirc con lo stesso blocco |
| Astra 4 | risolto | Comportamento di partenza ripristinato |
| Astra 5 | risolto | |
| Astra 6 | risolto | |
| Astra 7 | in parte | Il controllo vero dei 2,5 s in `let_go_tests` è buono; l'accettazione di Soloist è scritta nel finto |
| Astra 8 | in parte | Legge `AssistStructure`, ma passava già su `0c2820d6`; Proton Pass da vedere sul telefono |
| Astra 9 | risolto | |

## Problemi nuovi o rimasti

| N. | Gravità | File:riga | Difetto | Scenario | Correzione proposta |
|---|---|---|---|---|---|
| 1 | media (rischio) | `SoloistMessages.kt:188-198`, `PlaybackServiceReviewTest.kt:350` | Il contesto `spotify:track:X` con una pagina di 30 brani: il finto accetta solo `link == queue[index]`, la prova non può fallire | Il client ufficiale può risolvere `spotify:track:X` come contesto di un solo brano: dopo il 21 non arriva il 22 (o parte Autoplay), o la lista si perde dopo una riconnessione | Provare sul S25; registrare JSON del Play e risposta; tenere la variante del giro 1 (senza uri) dietro un interruttore di debug, per confrontarle nella stessa sessione |
| 2 | media (probabile) | `PlaybackService.kt:1084-1087`, `:1182`, `engine.rs:3138` | Una chiamata durante la prova di Soloist (8 s) annulla la prova senza restituire l'account a librespot, ma il Play della prova ha già reso attivo Soloist | Al ritorno del focus librespot manda `play`, Rust lo ignora: silenzio con l'app che mostra «in riproduzione» | Se la prova si annulla per `awaitingFocusResume` dopo il Play, `reclaimSoloistSelection` o `reclaimAfterSoloist()` alla ripresa; prova: prova di Soloist, `LOSS_TRANSIENT`, `GAIN`, `takeOver` obbligatorio |
| 3 | bassa | `SoloistEngine.kt:1215, 1293` | Una pausa da focus non ancora inviata non viene annullata da un Play (`finishFocusPause` solo se `sentOn != null`) | WebSocket non ancora autenticato, chiamata che arriva e finisce: alla prima autenticazione parte la vecchia pausa | Un Play o una ripresa voluti annullano sempre la pausa in attesa |
| 4 | bassa | `SoloistPlayer.kt:165, 417` | `resumeOnReconnect` non scade mai | Riconnessione minuti dopo la chiamata: la musica riparte da sola | Scadenza (60 s) o legame con la generazione del socket |
| 5 | bassa | `SoloistAudio.kt:266` | Col blocco attivo il PCM è scartato al ritmo della musica | Il brano riprende avanti di tutto il tempo della riconnessione | Salvare la posizione e fare un seek, o scriverlo nel rapporto |
| 6 | dettaglio | `values-tr/strings_soloist_ui.xml:6` | «oluşturduğunuz» (cortesia) in un file al «tu» | Due registri nella stessa pagina | «oluşturduğun» |
| 7 | dettaglio | `engine.rs`, `adoption_waiting_in_spirc_cannot_reactivate_the_old_queue` | Stato globale ripristinato solo in fondo alla prova | Un'asserzione fallita sporca le prove dopo | Ripristino con un `Drop` |

**Focus condiviso senza regressioni:** chiamata con una sola ripresa del player scelto, ducking anche per chi entra durante, «becoming noisy», perdita definitiva, istanza dell'app via `WeakReference`, ascoltatore vecchio ignorato, ordine dei blocchi in Rust (`TRANSPORT_INTENT` → `HANDOVER` → engine).

**S2 sul S25:** niente `rejecting play request` né `playback_error`; `get_queue` dopo il Play mostra i brani 22–30; alla fine del 21 parte il 22, «Indietro» porta al 20, con Autoplay spento la lista finisce al 30; la lista resta dopo una caduta del WebSocket e un riavvio di Soloist; sul PC «In riproduzione da» e la coda, trasferimento PC → Soloist → librespot con lista e posizione; trasferendo una lista interna da librespot a Soloist lo stato dice ancora `spotify:web-api` (S3 aperto).

**Prove:** `SharedAudioFocusTest`, `SoloistLostListPlayerTest` e `let_go_tests` mostrano difetto e correzione con componenti veri; le prove S2 di `PlaybackServiceReviewTest` e quella dell'autofill passano per costruzione. `SoloistEngineTest` ora è deterministica. Restano senza causa la riga `Exception in thread "DefaultDispatcher-worker-3 @coroutine#54965"` nelle due corse complete e la cartella temporanea di Robolectric sparita (aggirata con `JDK_JAVA_OPTIONS`).
