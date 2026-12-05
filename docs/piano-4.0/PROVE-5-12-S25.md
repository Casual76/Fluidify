# Fluidify, prove sul Galaxy S25 — 5 dicembre, finestra 16:20–17:20

> **Approvato dall'orchestratore dell'engine** (5/12, dopo `a401d80c`) con quattro cambi, già inseriti qui: scorciatoie solo da adb e niente Home, niente file locale, niente cambi nella libreria di Spotify di Alessio, nelle Recenti solo la scheda della copia di prova. Il via arriva dall'engine quando la tastiera libera il telefono.

Questo è un pezzo del **blocco A**, con Soloist spento: le prove che stanno in circa 50 minuti **senza orologio, senza PC e senza Pampa Store**. È la prima volta che la 4.0 (engine R28, ondata 4, R27, R28) gira su un telefono vero. Il resto dei blocchi A e B resta in [PROVE-SESSIONE.md](PROVE-SESSIONE.md).

## L'APK

| Cosa | Valore |
|---|---|
| File | `C:\Users\casua\AppData\Local\Temp\claude\19d7b94059d28e40\264a45a7-8877-449c-96f3-ee240fb87d98\scratchpad\fluidify-e4-r28-e54db2d7.apk` (copia dell'APK della corsa finale della R28, ramo `t3/fluidify-r28`, `e54db2d7`) |
| SHA-256 | `26a8457551c7505007608ca2042fcf2eff408c7e221b5e9786195b766b427417` |
| Pacchetto | `dev.pampa.fluidify.e4`, versione 2.1.0-beta.7 (31), etichetta «Fluidify E4 Test» |
| Firma | chiave di **debug** del PC (`CN=Android Debug`, SHA-256 del certificato `d7a409a3…497e`). Senza orologio non serve la coppia firmata con la chiave di rilascio |
| Contenuto | Soloist incluso ma **spento** (non si accende oggi); `arm64-v8a` |

Non contiene ancora la R29 (inchiostro delle storie) né le correzioni di sicurezza di Soloist S8, che oggi non si provano.

## Cosa serve da Alessio

- **Entrare in Spotify sulla copia `.e4`** all'inizio (passo 3, circa 2 minuti). Senza l'accesso le prove non si possono fare: l'agente si ferma e lo scrive.

## Regole del telefono (dall'orchestratore dell'engine)

- `--user 0` in ogni comando `pm`, `am`, `cmd`, `install` e `uninstall`. Gli utenti 10 e 150 non si toccano mai.
- La densità 420 è un override di Alessio: **non si tocca**.
- `peak_refresh_rate` e `min_refresh_rate` sono null. Non si forzano; se per errore si forzano, alla fine `settings delete`.
- **Mai il foglio di condivisione di Android. Mai il tasto di accensione.** Con «Apri con» non si sceglie mai un'app.
- **Fluidify vero (`dev.pampa.fluidify`) non si apre e non si tocca.** Lo stesso vale per le altre app di Alessio: Spotify, Pampa Store, PampAI, Proton Pass. Se se ne apre una per sbaglio: Indietro, fermarsi e scriverlo.
- Prima di ogni tocco su un campo di testo serve uno snapshot. Se compare un riquadro di password o di riempimento automatico, si chiude con Indietro e non si tocca.
- Un agente solo sul telefono. `device_open`, poi un comando innocuo prima di installare, `device_close` alla fine.
- `adb shell`: niente virgolette annidate. Gli script sul telefono vanno in un file e si lanciano da lì. Niente `grep -r` o `find` fuori dalle cartelle del pacchetto di prova.
- Se compare la schermata di blocco (`isKeyguardShowing`), ci si ferma e lo si scrive. Non si sblocca.

- **Nessun tocco su Home, cassetto delle app o launcher** in tutta la finestra: la copia si apre da adb (`am start --user 0 -n dev.pampa.fluidify.e4/<attività principale>`).
- **Recenti**: si tocca e si scorre **solo** la scheda di «Fluidify E4 Test», con uno snapshot prima. Se compare altro, Indietro e stop.
- **Lo Spotify di Alessio non deve cambiare.** Ricerche e ascolti vanno bene, sono la prova. Niente brani, album o playlist salvati, seguiti o modificati nella sua libreria: se un gesto salva qualcosa (per esempio un trascinamento), subito «Annulla», e se non si annulla lo si scrive. Le credenziali le mette solo Alessio, e la schermata d'accesso **non** si fotografa.

## Il copione

| # | Tempo | Passi | Cosa si guarda |
|---|---|---|---|
| 0 | 5 min | `device_list`, `device_open` sul S25 (`RFCY61FZDHW`), un comando innocuo (`getprop ro.product.model`). Poi `isKeyguardShowing`. **Annotare** densità, dimensione del carattere, tastiera predefinita, tema, rotazione automatica, `peak_refresh_rate`/`min_refresh_rate`, lingua del sistema. Controllare se esiste già `dev.pampa.fluidify.e4`: se c'è con un'altra firma, **fermarsi e scriverlo**, non disinstallare dati che non sono nostri. Verificare lo SHA-256 dell'APK e installarlo: `adb install --user 0 <apk>` | `dev.pampa.fluidify` intatto (versione e data di installazione uguali prima e dopo). La copia `.e4` installata accanto |
| 1 | 5 min | **A1, parte telefono.** Le tre scorciatoie E4 **solo da adb**: `adb shell dumpsys shortcut` e il filtro su `dev.pampa.fluidify.e4` fatto **sul PC** (niente pressione lunga, niente Home). Link: `adb shell cmd package query-activities --user 0 -a android.intent.action.VIEW -d <link>` per `spotify:track:4uLU6hMCjMI75M1A2tKUQC`, `https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC` e `https://link.tospotify.com/abc`. Nessun link si apre a schermo | `dev.pampa.fluidify.e4` **non** compare fra le attività che gestiscono i tre link |
| 2 | 2 min | Aprire la copia `.e4` | Prima schermata, colore Iris, nessun crash (`logcat` del pacchetto) |
| 3 | 3 min | **Alessio entra in Spotify** sulla copia `.e4`. L'agente aspetta e non tocca i campi dell'accesso. Poi chiudere la copia dalle recenti e riaprirla | L'accesso resta dopo il riavvio |
| 4 | 10 min | **A14, R10 senza PC.** Impostazioni → Riproduzione: «Continua a suonare se chiudi l'app» è **spento**. Suonare una playlist, togliere la copia dalle recenti: la musica si ferma. Accendere l'interruttore, suonare, togliere dalle recenti: la musica continua, e dalla notifica si mette in pausa. Provarlo anche subito dopo un play da avvio a freddo, mentre il brano carica. Alla fine **rispegnere** l'interruttore | Come scritto, nessun crash |
| 5 | 8 min | **A21, ricerche recenti.** Cercare e suonare due brani. Cercare e aprire un artista, poi un album, poi una playlist. Svuotare la casella. Toccare l'artista. Trascinare l'album a destra, poi «Annulla». Trascinare un brano a sinistra, che va in coda. Da «…» togliere un altro brano e aspettare 5 s. Toccare un brano. **Senza** il cambio di lingua e senza uscire dall'account | In cima: playlist, album, artista (foto tonda) con le etichette; il resto come in A21 |
| 6 | 9 min | **A22, la canzone del Wrapped in coda** (solo se il Wrapped è disponibile sull'account; se non c'è, saltare e scriverlo). Con una canzone in riproduzione aprire le storie e toccare la canzone in fondo a una storia. Toccare di nuovo. Chiudere e aprire la coda. La parte col **file locale** è **NV** («file di Alessio, non usati») | Pillola con la spunta, storie aperte, canzone di prima ferma e poi ripresa dal suo punto, canzone del Wrapped subito dopo in coda |
| 7 | 4 min | **A27 ridotta.** Lingua dell'app in **tedesco**, dalle impostazioni della copia `.e4`, non quella del sistema. Informazioni → «Problem melden»: leggere il foglio. **Non** premere «ZIP-Datei vorbereiten», perché porta al foglio Condividi. Chiudere con Indietro. Rimettere l'**italiano** | «Was stimmt nicht?», «Was gesendet wird», «Alles anzeigen, was gesendet wird» |
| 8 | 2 min | **A11.** Informazioni | Si leggono lo stato del controllo degli aggiornamenti e il canale |
| R | 8 min | **Ripristino.** Fermare la musica. Lingua della copia in italiano. Interruttore R10 spento. `adb uninstall --user 0 dev.pampa.fluidify.e4`. Rimettere **identici** densità, carattere, tastiera, tema, rotazione e lingua; per i refresh, `settings delete` solo se li abbiamo toccati. Controllare che `dev.pampa.fluidify` sia identico all'inizio. `device_close`, poi «telefono libero» con l'ora all'orchestratore dell'engine e a quello di Fluidify | Telefono come prima |

Totale: circa **48 minuti più 8 di ripristino**. Se il tempo stringe si salta il passo 6 e, dopo, il 7. Alle **17:12** si comincia il ripristino comunque.

## Cosa si consegna

In questo file, sotto, una sezione «Esiti» con una riga per passo: **OK**, **KO** (cosa si è visto, uno screenshot nella cartella del worktree e la riga di `logcat`) oppure **NV** (non verificato, e perché). Più l'ora di inizio e di fine e la conferma del ripristino.

## Esiti

**5 dicembre 2026, ora di Roma.** Controlli sul Galaxy S25 iniziati alle **16:12**, ripristino iniziato alle **16:34**, telefono libero alle **16:41**.

| Passo | Esito | Riscontro |
|---|---|---|
| 0 | **OK** | S25 `SM-S931B` sbloccato, copia E4 assente all'inizio. SHA-256 identico a quello sopra. `adb install --user 0` riuscito. Al controllo finale Fluidify originale aveva la stessa versione e le stesse date di installazione e aggiornamento. |
| 1 · A1 | **OK** | `dumpsys shortcut` mostrava tre scorciatoie per E4. `query-activities --user 0` ha restituito zero corrispondenze E4 per ciascuno dei tre link Spotify. |
| 2 | **OK** | Prima schermata dell'introduzione visibile, con accento Iris. Il processo E4 è rimasto attivo e il suo buffer crash di `logcat` non conteneva eccezioni fatali. |
| 3 | **NV** | Il pulsante di accesso ha aperto la scheda del browser. Nei dieci minuti concessi gli snapshot non hanno mostrato il ritorno alla copia con un accesso completato. Ho chiuso la scheda con Indietro e annullato il tentativo in E4. La persistenza dopo la rimozione dalle Recenti resta da verificare. |
| 4 · A14 | **NV** | Ho verificato che «Continua a suonare se chiudi l'app» fosse spento. Playlist, rimozione dalle Recenti, avvio a freddo e pausa dalla notifica richiedevano una sessione Spotify. |
| 5 · A21 | **NV** | Ricerche, ascolti e azioni sulle ricerche recenti richiedevano una sessione Spotify. |
| 6 · A22 | **NV** | Senza accesso non ho potuto verificare la disponibilità del Wrapped sull'account né la coda. Anche la prova con il file locale è NV: file di Alessio, non usati. |
| 7 · A27 ridotta | **OK** | Nella copia in tedesco, `Info` → `Problem melden` mostrava «Was stimmt nicht?», «WAS GESENDET WIRD» e «Alles anzeigen, was gesendet wird». Ho chiuso il foglio con Indietro e rimesso l'italiano nella copia. |
| 8 · A11 | **OK** | In «Informazioni» ho letto «Già aggiornata», la dicitura dell'ultimo controllo e il canale «Stabile» selezionato. |
| R | **OK** | Copia disinstallata per l'utente 0. I controlli finali del telefono sono elencati sotto. |

### Ripristino

- **Copia E4.** Prima della disinstallazione, `PlaybackState` era `NONE(0)`, «Italiano» era selezionato e «Continua a suonare se chiudi l'app» era spento. Soloist è rimasto spento. `adb uninstall --user 0 dev.pampa.fluidify.e4` è riuscito e `pm list packages --user 0` ha confermato l'assenza del pacchetto.
- **Schermo e carattere.** 1080 × 2340, densità fisica 480, override 420, `font_scale=1.0`. Schermo sbloccato e launcher in primo piano come all'inizio.
- **Tastiera, tema e rotazione.** PixelBoard, tema chiaro, `user_rotation=0`, `accelerometer_rotation=1`.
- **Lingua e alimentazione.** Sistema `it-IT,en-US`, `persist.sys.locale=it-IT`, `stay_on=2`, `peak_refresh_rate=null`, `min_refresh_rate=null`, stato termico 0.
- **File.** `/sdcard` contava ancora 242 voci visibili e 244 comprese quelle nascoste. La sessione E4 non ha avuto accesso alla libreria Spotify.
- **Fluidify originale.** `dev.pampa.fluidify` ancora presente, `2.1.0-beta.7` (31), prima installazione `2026-09-19 21:25:13`, ultimo aggiornamento `2026-11-21 15:13:04`. Valori uguali a quelli rilevati all'inizio.
- **Sessione T3.** `device_close` riuscito, pannello Dispositivo vuoto e comando legato alla sessione rimosso. L'helper snapshot già installato prima del turno è rimasto sul telefono.

Nessun KO rilevato nei passi eseguiti. Il commit contiene il resoconto, senza screenshot.

### Secondo giro

**5 dicembre 2026, ora di Roma.** Controlli iniziati alle **16:45**. Installazione alle **16:46**, apertura della scheda Spotify e avviso all'orchestratore alle **16:48**. Prove interrotte alle **16:51** al primo `isKeyguardShowing=true`. Sessione T3 chiusa e **telefono libero alle 16:51**. Entrambi gli orchestratori hanno ricevuto l'ora di rilascio e lo stato della copia.

| Passo | Esito | Riscontro |
|---|---|---|
| 0 | **OK** | S25 `SM-S931B`, sbloccato all'inizio. E4 assente per l'utente 0. Checksum dell'APK identico a quello sopra. `adb install --user 0` riuscito. `dumpsys package` ha confermato E4 `2.1.0-beta.7` (31) installata per l'utente 0. L'originale era presente al controllo iniziale. Il confronto finale è rimasto NV. |
| 3 | **NV** | «Accedi con Spotify» ha aperto una scheda del browser. Dopo l'avviso all'orchestratore ho fatto solo snapshot dell'albero. L'ultimo snapshot mostrava ancora la scheda e il controllo subito dopo ha rilevato il blocco dello schermo. Il copione imponeva lo stop a quel punto. Accesso e persistenza dopo le Recenti da verificare. |
| 4 · A14 | **NV** | Sessione Spotify non verificata prima dello stop. Interruttore e riproduzione non provati in questo giro. |
| 5 · A21 | **NV** | Nessuna ricerca o riproduzione eseguita prima dello stop. |
| 6 · A22 | **NV** | Disponibilità del Wrapped e coda da verificare. File di Alessio non usati. |
| R | **NV** | Lo stop al blocco dello schermo ha impedito il ripristino sul dispositivo. Sessione T3 chiusa. E4 ancora installata per l'utente 0. |

#### Ripristino del secondo giro

- **Copia E4.** Ultima schermata osservata nella scheda della procedura di accesso. Nessun ascolto avviato durante il giro. Lingua e interruttore R10 lasciati ai valori iniziali della copia, senza controllo finale. Soloist mai attivato. E4 ancora installata e scheda del browser lasciata com'era al blocco.
- **Schermo e carattere.** All'inizio 1080 × 2340, densità fisica 480, override 420, `font_scale=1.0`. Valori mai modificati. Al termine è stato osservato `isKeyguardShowing=true` e il telefono è stato lasciato bloccato.
- **Tastiera, tema e rotazione.** All'inizio PixelBoard, tema chiaro, `user_rotation=0`, `accelerometer_rotation=1`. Nessuna modifica. Controllo finale NV.
- **Lingua e alimentazione.** All'inizio `it-IT,en-US`, `persist.sys.locale=it-IT`, `stay_on=2`, `peak_refresh_rate=null`, `min_refresh_rate=null`, stato termico 0. Nessuna modifica alle impostazioni. Controllo finale NV.
- **File e libreria Spotify.** All'inizio `/sdcard` contava 242 voci visibili e 244 comprese quelle nascoste. Nessun file locale aperto e nessuna azione sulla libreria Spotify. Conteggio finale NV.
- **Fluidify originale.** All'inizio `2.1.0-beta.7` (31), prima installazione `2026-09-19 21:25:13`, ultimo aggiornamento `2026-11-21 15:13:04`. L'originale non è stato aperto né modificato. Controllo finale NV.
- **Sessione T3.** `device_close` riuscito senza spegnere o sbloccare il telefono.

All'avvio, il comando di aggancio della sessione T3 ha mostrato «Apri con». Ho chiuso con Indietro senza selezionare app, poi ho riaperto E4 con `am start --user 0` e il componente esplicito. La schermata di accesso non è stata fotografata. Nessun KO dell'app osservato.

### Terzo giro e ripristino

**5 dicembre 2026, ora di Roma.** Controlli iniziati alle **16:53**. Lo snapshot dell'albero delle **16:55** mostrava la scheda del browser ancora in primo piano e il telefono era sbloccato. Alle **16:57**, dopo la prova di Alessio, l'orchestratore ha dato il via al solo ripristino. **Telefono libero alle 16:58**, dopo la chiusura della sessione T3.

Secondo Alessio, «Continua nell'app» nella pagina d'accesso di Spotify non torna nella copia `.e4`. Il ritorno dall'accesso non arriva a `dev.pampa.fluidify.e4`. Causa da trovare nel codice. L'esito della sessione per i passi 3–6 è **KO** per questo blocco comune.

| Passo | Esito | Riscontro |
|---|---|---|
| 3 | **KO** | Il ritorno alla copia è fallito nella prova di Alessio. Senza una sessione attiva, la persistenza dopo la rimozione dalle Recenti non è stata provata. |
| 4 · A14 | **KO** | Il blocco all'accesso ha impedito le prove di riproduzione e dell'interruttore R10. |
| 5 · A21 | **KO** | Il blocco all'accesso ha impedito le prove su ricerche recenti, ascolti e coda. |
| 6 · A22 | **KO** | Il blocco all'accesso ha impedito il controllo del Wrapped e della coda. File di Alessio non usati. |
| R | **OK** | Disinstallazione per l'utente 0, confronto con il riferimento e chiusura della sessione T3 completati. Il browser è rimasto in primo piano. |

Nel **secondo giro**, alle **16:46**, dopo l'avvio esplicito di E4 il comando T3 `agent-device open` ha mostrato il riquadro di sistema «Apri con», prima di premere «Accedi con Spotify». Lo snapshot mostrava le schede «Personale» e «Lavoro» e, nella scheda personale, una griglia con app fra cui «Browser», «Calcolatrice», «Camera» e «Documenti». «Solo questa volta» e «Sempre» erano disattivati. Il riquadro è stato chiuso con Indietro senza scegliere app. La schermata d'accesso non è stata fotografata. Per il mancato ritorno non è stata raccolta una riga di `logcat`.

#### Confronto con il riferimento delle 16:43

| Voce | Riscontro finale |
|---|---|
| Blocco e browser | `isKeyguardShowing=false`. Alle **16:57** ho premuto Indietro una volta nella scheda di accesso. Comet è rimasto in primo piano sulla sua attività per schede personalizzate. Lo snapshot dell'albero successivo non ha permesso di stabilire se la pagina di Spotify fosse ancora lì. Ho lasciato il browser e le Recenti ad Alessio. |
| Riproduzione e copia E4 | Nessuna sessione multimediale E4 prima della rimozione. In questo giro non sono stati cambiati lingua o R10. `adb uninstall --user 0 dev.pampa.fluidify.e4` ha restituito `Success` alle **16:57**. Il controllo dei pacchetti per l'utente 0 ha mostrato solo il Fluidify originale. |
| Schermo e carattere | 1080 × 2340, densità fisica 480, override 420, `font_scale=1.0`. |
| Tastiera e tema | PixelBoard, tema chiaro (`mComputedNightMode=false`). |
| Rotazione e lingua | `user_rotation=0`, `accelerometer_rotation=1`, lingue `it-IT,en-US`, `persist.sys.locale=it-IT`. |
| Alimentazione, refresh e termico | `stay_on=2`, `peak_refresh_rate=null`, `min_refresh_rate=null`, stato termico 0. |
| File e libreria Spotify | `/sdcard` contava 242 voci visibili e 244 comprese quelle nascoste. Nessun file locale aperto e nessuna azione sulla libreria Spotify in questo giro. |
| Fluidify originale | `dev.pampa.fluidify` presente per l'utente 0, `2.1.0-beta.7` (31), prima installazione `2026-09-19 21:25:13`, ultimo aggiornamento `2026-11-21 15:13:04`, come nel riferimento. |
| Sessione T3 | `device_close` riuscito alle **16:58**, senza spegnere il telefono. |
