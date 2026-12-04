# Revisione di W4-P (riproduzione e Connect) — critico GPT-6.2 Sol

- **Cosa**: ramo `t3/fluidify-riproduzione`, `241fb7af` rispetto a `e71fadfb`.
- **Chi**: GPT-6.2 Sol xhigh, partito il 4/12 alle 15:37 e finito alle 15:51.
- **Focus**: il motore, il passaggio a Soloist, C26, R12, R10 e i thread di Media3.
- **Verdetto**: **bloccare l'unione** finché non sono corretti i problemi 1–4. Unire dopo le correzioni, con le due regressioni JVM risolte e prove mirate su servizio, passaggio audio e controlli Media3.
- **Test del critico**: ha rieseguito 16 test del ramo, tutti verdi. Le sue 3 prove indipendenti riproducono due difetti (C26, R10) e confermano che Media3 rifiuta la pausa dal thread della sfumatura. Copia della prova: [`C26IndependentReviewTest.java.txt`](C26IndependentReviewTest.java.txt), ricavata da `C26TakeOverLoadTest` via reflection.
- **Non verificabile dal PC**: Android 14–17, orologio, Auto, Bluetooth e continuità audio. Si vedono solo sui dispositivi.

## Tabella

| Criterio | Voto | Perché |
|---|---:|---|
| Correttezza delle 8 voci | 2/5 | R10 e C26 hanno difetti riprodotti. Il passaggio a Soloist può perdere l'ordine della coda o lasciare silenzio |
| Passaggio a Soloist (ordine, gare, doppio suono, cadute) | 2/5 | Il percorso normale chiede il play, ma il motore cambia prima che l'audio di Soloist si senta, e la pausa di librespot può fallire |
| Nessuna regressione senza Soloist | 3/5 | I difetti di C26 e R10 stanno sul percorso normale di librespot |
| Thread e concorrenza | 2/5 | La pausa dopo la sfumatura gira sul thread sbagliato. La decisione di passare a Soloist può essere già vecchia quando ottiene il mutex |
| Ciclo di vita del servizio | 2/5 | R10 guarda lo stato già confermato dal motore e può fermare un avvio appena chiesto |
| Migrazione Media3 1.11 | 3/5 | Firme, callback e manifest tornano con l'AAR 1.11.1. La richiesta di ripresa «solo informativa» salta il controllo dell'account |
| Orologio (C18, R13, sessioni) | 4/5 | I due avvisi e il nome sono collegati, e le sessioni stanno sul looper principale |
| I test provano davvero il comportamento | 3/5 | R12 e C26 usano il player con comandi sostituiti. Gli altri controllano il manifest, la preferenza e l'ordine delle chiamate |
| Lingue | 5/5 | Ha controllato 16 XML fra telefono e orologio: inglese di base e stesse chiavi in 8 lingue |
| Privacy e sicurezza | 3/5 | Nel log finisce il nome personale del telefono. C'è una finestra aperta durante l'uscita dall'account |
| Rispetto delle decisioni di Alessio | 3/5 | R10 è spento di serie e il volume di Soloist resta quello di Android. Il passaggio subito può cambiare l'ordine di ascolto |

## Problemi

1. **Grave · C26 · verificato con un test.**
   - **Il difetto**: la presa di Connect si attiva fra due controlli a 25 ms. Se l'utente preme play in quel momento, librespot riceve il play prima della coda nuova, e può riprendere il brano di prima se è ancora caricato in pausa. Durante la presa, poi, una proiezione remota aggiornata può riportare i comandi al dispositivo da cui si stava prendendo la musica.
   - **Correzione**: legare la presa alla generazione della coda, tenere l'ultima intenzione dell'utente (play o pausa) e applicarla con un solo caricamento.
   - **Dove**: `core/…/playback/LibrespotPlayer.kt:207`, `:1432`; `native/src/engine.rs:2918`.
2. **Grave · Soloist · verificato nel codice e nel controllo del thread.**
   - **Il difetto**: con un `AudioTrack` aperto, `fadeOutThen` chiama il callback sul thread della sfumatura. Media3 rifiuta `parked.playWhenReady = false` da quel thread, e l'eccezione viene ingoiata: librespot può continuare a suonare dietro un'uscita a volume zero. Inoltre la sfumatura parte dopo 8 secondi anche se Soloist è ancora muto.
   - **Correzione**: fare la pausa sul looper del player e controllare che il passaggio sia ancora quello in corso. Se Soloist non conferma l'audio, tenere o rimettere librespot.
   - **Dove**: `app/…/playback/SoloistLink.kt:381`, `AudioOutput.kt:408`.
3. **Grave · Soloist · gara verificata nel codice.**
   - **Il difetto**: `movesNow` decide prima di prendere il mutex dell'account. Se intanto l'utente mette in pausa o sceglie un'altra cosa, il passaggio va avanti lo stesso e dà il play al player che trova davanti. Il ritorno a librespot si basa sul `playWhenReady` di Soloist, che non dice se l'audio è partito davvero.
   - **Correzione**: ricontrollare player, coda e ultimo comando dentro il mutex, e usare lo stesso identificativo del passaggio sia per la conferma sia per il ritorno.
   - **Dove**: `app/…/playback/PlaybackService.kt:376`, `:1407`, `:1506`.
4. **Medio · R10 · verificato con un test.**
   - **Il difetto**: durante il primo caricamento il play è già accettato, ma librespot mostra ancora `BUFFERING` con `playWhenReady=false`. Se in quel momento togli l'app dalle recenti, il servizio si ferma anche con l'interruttore acceso.
   - **Correzione**: usare l'intenzione di suonare ancora valida, e controllare che il servizio resti in primo piano durante l'attesa.
   - **Dove**: `PlaybackService.kt:2536`, `LibrespotPlayer.kt:1457`.
5. **Medio · Soloist · verificato nel codice.**
   - **Il difetto**: con lo shuffle acceso, il brano corrente viene riposizionato, ma Soloist riceve la lista nell'ordine originale più un comando di shuffle a parte. L'ordine mescolato salvato vale solo per ExoPlayer.
   - **Correzione**: passare a Soloist l'ordine vero della coda, con indice e contesto coerenti, e controllare anche i brani dopo.
   - **Dove**: `PlaybackService.kt:2410`, `:2464`.
6. **Medio · R12 · verificato nel codice.**
   - **Il difetto**: le pressioni del volume in coda tengono l'ID del dispositivo remoto anche dopo il ritorno al telefono. Se un invio è lento, le altre possono arrivare tardi alla cassa di prima. Inoltre, se l'account elenca il dispositivo senza il volume, il campo mancante vale zero.
   - **Correzione**: ricontrollare la destinazione prima di ogni invio, unire le variazioni in attesa e distinguere «volume non disponibile» da zero.
   - **Dove**: `LibrespotPlayer.kt:574`, `:729`; `core/…/data/RemoteConnect.kt:374`.
7. **Medio · C24 · controllo mancante verificato; la scheda di sistema è da vedere sul dispositivo.**
   - **Il difetto**: la richiesta «solo informativa» di Media3 legge la coda salvata senza passare da `accountFuture`. Durante l'uscita dall'account l'accesso è già revocato, ma la coda si cancella più tardi: in quella finestra il sistema può ancora ricevere i dati del brano di prima.
   - **Correzione**: lo stesso controllo dell'account anche nel ramo informativo, sempre senza toccare la riproduzione.
   - **Dove**: `app/…/playback/MediaBrowseTree.kt:480`, `PlaybackService.kt:1381`.
8. **Minore · R13 · verificato nel codice.**
   - **Il difetto**: il log nativo (INFO) ora può contenere il nome personale del telefono impostato in Android, perché registra lo stesso nome pubblicato in Connect.
   - **Correzione**: in Connect resta il nome scelto, nel log va un'etichetta neutra.
   - **Dove**: `PlaybackService.kt:2014`, `native/src/engine.rs:1757`.
