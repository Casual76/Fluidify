# Testi di Fluidify, revisione del 21/12

Ramo `t3/fluidify-testi-21-12`. Origine: `revisioni/APP-21-12/F.md` (parole, testi mai usati, orologio, F-17 e F-18) e,
da `t3/fluidify-4`, le voci sulle parole di `revisioni/APP-21-12/G3.md` (G3-02, 05, 20, 23, 29, 36, 43, 44) e
`G1.md` (G1-47). Aggiunta dell'orchestratore: G3b-21 (`G3-bis.md`).

## Che cosa è cambiato

- I testi di inglese e italiano secondo le tabelle della revisione; rifatte le traduzioni in tedesco, spagnolo,
  francese, hindi, portoghese e turco dove è cambiato il senso. Aggiunto `error_controls_reconnecting` nell'orologio.
- Una parola sola per ogni concetto. Gli stati sono «Off / No» e «On / Sì»; «Fissa» e «Togli dai fissati».
- Due frasi per il telefono che non risponde: «Telefono non raggiungibile» e «Apri Fluidify sul telefono».
- Spiegazioni e messaggi dell'orologio accorciati.
- G3b-21: «su questo dispositivo» dove la pagina esce anche sul tablet (ascolti registrati, lingua, file sul
  dispositivo, AirPods, Soloist, rapporto dei componenti, tema di sistema). «Telefono» resta dove è davvero il
  telefono: pagine dell'orologio, il messaggio che si legge sull'orologio (`connect_app_in_settings`), il permesso
  Android «Telefono».
- G3b-21: «Forkato da» è diventato «Versione di» (`Version by`, `Version von`, `Versión de`, `Version de`,
  `इस संस्करण के निर्माता`, `Versão de`, `Bu sürümü yapan`). Sotto resta «Basato su», con Square · Lelonio.
- Tolte 109 frasi del telefono (91 nel primo giro, 11 dopo la revisione, 7 dopo le unioni) e 10 dell’orologio.
- Due prove nuove: `AppStringsTest` (`:app` e `:soloist`) e `WearStringsTest`. Cadono se manca una frase in una
  lingua, se una lingua ha una frase senza l'inglese, se i segnaposto sono diversi, se un plurale non ha le forme
  «one» e «other», se c'è un `%` singolo accanto a un segnaposto, se nessuno mostra una frase o se un'eccezione
  non esiste più o è già usata.
- Codice toccato solo per i testi: la riga «Stato» della chiave usa `key_status`; «Ripeti» sull'orologio dice
  «Tutti i brani»; in Cerca il tasto dice «Aggiungi alla coda»; la riga e la pagina delle statistiche hanno lo stesso
  titolo; tolta la riga del periodo con l'ora di lettura; `StemStatusSummary` non scrive più niente quando non c'è un
  comando.
- Prove aggiornate alle parole nuove: `SoloistSaltoEsteticoTest`, `FluidifyExperimentsTest` e
  `ListeningStatsPageTest` (cercava la riga tolta: ora controlla l'ultima riga dello stesso riquadro).

## Proposte cambiate, e perché

| frase | proposta | che cosa c'è | perché |
|---|---|---|---|
| `onboarding_done_2` | testi sotto la copertina, coda accanto al titolo | testi e coda «a un tocco» | sul tablet la coda non è accanto al titolo |
| `add_failed_permission` | la chiave non può modificare le playlist | non può fare questa modifica | esce solo per i Brani che ti piacciono, che passano dalla chiave |
| `offline_banner_slow` | uso solo i download | aggiunto come uscirne: scegli una qualità fissa | F-18; il passaggio ai soli download avviene solo con la qualità automatica |
| `airpods_ui_gate` | uguale ad `airpods_reason_gate` | «L'audio funziona come sempre» | titolo e messaggio sarebbero stati identici |
| `airpods_host_storage` | …configurale di nuovo | senza la seconda frase | dopo quell'errore non si può configurare di nuovo |
| `airpods_host_rejected` | le AirPods non hanno accettato | «Non riuscito. Riprova.» | copre anche azioni che non arrivano alle cuffie |
| `airpods_ui_other_apps_consent` | mette in pausa anche le altre app | le automazioni valgono anche per le altre app | non è solo la pausa |
| `listening_stats_receipts_detail` | le ultime 3 importazioni | «…di qualsiasi mese» | stanno in una pagina di un mese solo |
| `listening_stats_receipt_partial` | importati solo alcuni ascolti | «Ascolti recenti importati» | è il caso in cui l'importazione è riuscita |
| `playlist_edit_check_before_retry` | riapri la playlist | «Guarda in Libreria prima di riprovare» | esce anche dopo creazione ed eliminazione (testo della revisione indipendente) |
| `unpin` | Non fissare più | Togli dai fissati | correzione dell'orchestratore |
| `soloist_lab_warning` | chiave personale | chiave Soloist | è un'altra chiave rispetto a quella di Impostazioni → Account |
| `airpods_ui_disconnect_unworn` | Disconnetti… | Scollega… | «Collega / Scollega» ovunque |
| `airpods_ui_saved_ready` | Attivo | Sì | stessa parola degli altri stati |
| `airpods_ui_local_note` | Salvato su questo telefono | Salvata | si riferisce alla preferenza |
| `salto_soloist_waiting_pc` | In attesa di Spotify | In attesa di un altro dispositivo | G3-23, chiede le stesse parole della guida |
| `signature_mismatch` (orologio) | Reinstalla Fluidify sull'orologio dal telefono | Disinstalla e reinstalla Fluidify | con firme diverse Android non installa sopra (testo della revisione indipendente) |

## Dopo la revisione indipendente (`REV-TESTI.md`, 22/12)

Fatte le sezioni 1 (O-1…O-6, T-1…T-6 e le tre «troppo corte»), 2, 4 e 6, e le preferenze 1, 4, 5 e 7. I testi sono
quelli del revisore.

Codice toccato:

- T-1: chi aggiunge un album o una playlist intera legge sempre «Non è stato possibile aggiungere a…»
  (`batchFailureText`, con `L5BatchFailureTextTest`).
- T-2: senza chiave l'elenco dei dispositivi non ha più l'avviso (`ConnectRefreshTest`). Dal codice non manca nessun
  dispositivo: senza chiave l'elenco è il cluster di Connect, che il motore passa intero, senza filtri. Con la chiave
  l'elenco Web è un ripiego per quando il cluster è vuoto, cioè quando il motore non è collegato.
- T-4: sotto le proposte il tasto dice «Accedi con Spotify» e porta all'accesso (`I10DiscoveryAccessUiTest`).
- T-5: tolte la frase, il ramo di `FriendsPanel` e la voce `UNSUPPORTED`.
- Sezione 2: la pillola di Soloist usa `salto_soloist_waiting_pc`.
- Preferenza 7: tolte le due `statusLabel()` in italiano di `MediaWidgetUpdater`.
- Sezione 6: delle 13 eccezioni ne restano 6. Le altre sette frasi sono tolte: il banco AirPods di debug ha le sue
  parole, e le prove che ne controllavano l'assenza cercano il testo inglese di prima.

Dove ho fatto diverso dalla revisione:

| frase | proposta | che cosa c'è | perché |
|---|---|---|---|
| `needs_your_app` | niente avviso se l'elenco non è vuoto, altrimenti il testo nuovo | avviso tolto; il testo nuovo è in `no_devices` | la riga dell'elenco vuoto esiste già, e non è un errore: niente rosso |
| `wf_i10_artist_requirement` | testo nuovo | frase nuova `wf_i10_artist_failed` per la pagina che non si apre | la vecchia è anche l'intestazione del riquadro della chiave, dove «Riprova» sarebbe falsa |
| `airpods_ui_stop`, `_resume`, `airpods_feature_stopped` | testi in EN, IT, FR o PT | scritti anche nelle altre lingue | per dire la stessa cosa in tutte |
| `airpods_c3_press_once`, `_twice` (portoghese) | non segnalate | `Pressionar uma vez`, `Pressionar duas vezes` | «Premir» è del Portogallo |
| `key_refused_account` (orologio) | «Questo account qui non funziona. Prova un altro Premium.» e sette traduzioni | la stessa cosa, con «Spotify»: «Qui Spotify rifiuta l’account. Prova un altro Premium.» | `C18WatchNoticeTest` vuole il nome di Spotify, e il francese aveva perso «Premium»; tre righe misurate con Inter 12 (hindi non misurato) |
| `offline_banner_slow` (preferenza 4) | | cambiato solo l'italiano | la frase da scorrere meglio era quella italiana |

## Lasciato com'era

- `airpods_feature_mode_off` resta «Disattivata»: è il nome della modalità.
- I nomi di Spotify, Apple e Android (per esempio «Attiva il Bluetooth», «Create app», «Client ID»).
- «Canale» sull'orologio, sotto il titolo «Aggiornamenti»: è la forma corta di «Canale degli aggiornamenti».
- Le frasi in prima persona («Non riesco ad aprirla adesso»).

## Dopo l'unione con `t3/fluidify-4` (22/12)

Unione normale di `eb19ecb2` (`9bc8119c`): nove conflitti (`workflow_i06.xml` tiene «songs» senza
`wf_i06_queue_source_mismatch`; gli otto `strings.xml` dell'orologio con `unione-testi-orologio.py`).

**La chiave personale.** Cinque frasi dicevano che senza chiave mancano album salvati e artisti seguiti: il codice li
chiede prima alla sessione normale. Ora dicono a che cosa serve davvero (ascolti recenti, foto del profilo, descrizioni
delle playlist, riserva) senza spaventare chi non ce l'ha: `onboarding_key_intro`, `wf_i10_web_api_explainer`,
`library_needs_app`, `web_api_expired_body`, `connect_app_in_settings`, e in `wf_i10_artist_requirement` è tolto
«richiede la chiave personale».

**Orologio da solo: ora lo dice** (qui c'è anche codice):

| caso | che cosa si legge | dove |
|---|---|---|
| brani non disponibili, uno dopo l'altro | la frase del telefono, come avviso | `WearApp.onNothingPlayable` |
| attesa della rete, o il brano non si carica | «In attesa della rete» / «Il brano non si carica, riprovo», nella capsula del lettore e nei controlli di sistema | `WatchWait`, `WatchPlaybackService.noteWaiting` |
| dopo quindici minuti di attesa | «La rete non è tornata» / «Il brano non si è caricato», fino al Play o a un altro brano | `LocalControls.rest` |
| Play con la musica su un altro dispositivo | «La musica suona su un altro dispositivo» | `CoreHost.onMusicKeptElsewhere` (nuovo, sul telefono non fa niente) |

Il limite dell'attesa sull'orologio era di dieci minuti: ora è di quindici, come sul telefono (vedi il controllo finale).
`headphone_picker_unavailable` è accorciata in tedesco e portoghese ed è ora nella prova degli avvisi, che gira a
192, 216 e 240 dp fino al 200%.

**Altro.** «Cancella» → «Elimina» sull'orologio (anche spagnolo e portoghese); «file del telefono» → «file del
dispositivo»; `remove_all_downloads_confirm` non nomina più i Brani che ti piacciono (lo aggiunge la coerenza, solo a
interruttore acceso); `jam_no_soloist` parla di «una Jam»; apostrofo e virgolette in quattro frasi arrivate con la base;
tolta `widget_settings`, che il lettore non usa più. Due prove dell'orologio cercavano le parole di prima
(«Cancellare», «Disattivato»): aggiornate, «No» è la parola decisa.

## Dopo l'unione con la coerenza (23/12)

Unione di `t3/fluidify-coerenza-21-12` (`a2fe16d2`, con la base `2ae2c653`), commit `bba68607`, secondo il capitolo E
di `REV-COERENZA-B.md`: aggiornamento dei dispositivi e sua prova come nella coerenza, `AddFriend` con `ERROR` e senza
`UNSUPPORTED`. Le prove dell'orologio dei due rami ci sono tutte.

**Frasi di `strings_coerenza.xml` corrette** (commit `ed73ff73`):

| che cosa | prima | ora |
|---|---|---|
| `disconnect_key_keeps` | falsa: album salvati e artisti seguiti «potrebbero non aggiornarsi più» | non si importano più gli ascolti recenti e possono mancare dettagli come le descrizioni |
| `log_out_question` | «Log out?», il tasto dice «Sign out» | «Sign out?»; in spagnolo «¿Salir de la cuenta?», come il tasto «Salir» |
| `log_out_keeps` | «le playlist fissate… si cancellano», e la chiave «esce» | si azzerano fissati e ordine; la chiave si scollega |
| francese | dava del tu | forma di cortesia, come il resto dell'app |
| `library_now_in`, `library_no_longer_in` | «libreria» | «Libreria», come «Aggiungi alla Libreria» |
| virgolette | “ ” in italiano e spagnolo | « » |
| «Brani che ti piacciono» | altri nomi in inglese, francese, spagnolo, hindi e turco | il nome usato dal resto dell'app |
| `airpods_automations_what` | ferma e fa ripartire «quando parli» | ferma **o abbassa**: parlando il volume può solo scendere |
| `queue_back_gone` | «zurückgelegt», «devuelto» | «wieder eingefügt», «vuelto a poner» |

«Rimuovi tutti i download» non si ripete più; il «Facoltativo» doppio della guida è sparito con la frase nuova della
chiave; `soloist_effects_off` era già giusta (karaoke e dissolvenza). I plurali di `queue_added_part` sono a posto.
Tolte `effect_quality*` (cinque), `soloist_badge_bit_perfect` e le eccezioni di `AppStringsTest` per
`wf_root_queue_added` e `wf_root_queue_failed`; `needs_your_app` e `widget_settings` erano già tolte.

**Orologio col lettore comune nuovo.** Il brano dell'account (`resumeCommand`) sull'orologio non compare mai: nessuno
gli passa lo stato dell'account (`showAccountLast` è solo del telefono), quindi lì non serve una frase. L'attesa usa
`waitingForSong`, che ora guarda `isLocalPlaybackRequested`, e la stessa prova di rete del lettore. Una prova nuova per
il brano scelto da Spotify fuori dalla coda.

## Controllo finale (`REV-TESTI-2.md`, 23/12)

**Le tre frasi false** (controllate nel codice: il revisore ha ragione).

- `quality_restarts` e `crossfade_restarts`: il brano in corso non viene ricaricato. Nel lettore integrato
  `set_quality` manda solo due messaggi: la qualità vale dal brano dopo, la dissolvenza dal passaggio dopo. Con Soloist
  la qualità nuova aspetta anche lei la fine del brano, e la dissolvenza è spenta. `crossfade_restarts` è tolta;
  l'altra ora è `quality_from_next_song`, «Vale dal prossimo brano.».
- `onboarding_paste_done` è tolta: al suo posto c'è «Importa gli ascolti recenti da Impostazioni → Account.».

**Stesso giro:** la tabella B-3, il README, l'avviso tedesco della coda sull'orologio («Warteschlange») e la riga
della velocità in `docs/wear-qa-checklist.md`. In hindi «साइन इन / साइन आउट» è diventato «लॉग इन / लॉग आउट»
ovunque, come i tasti: erano due parole per la stessa cosa.

**Da far leggere a un madrelingua** (riletti, scelta la forma semplice): in hindi e in turco
`quality_from_next_song`, l'ultima frase di `disconnect_key_keeps`, `airpods_head_play_pause_note` e
`onboarding_done_3`; in hindi anche `log_out_keeps` e le frasi passate a «लॉग इन»; in turco anche
`orologio_drop_text`.

**Attesa (codice).**

- «In attesa della rete» non si dice per un brano che è già sull'orologio o sul telefono. Se quel file non si apre, si
  dice «Il brano non si carica, riprovo».
- Si dice solo dopo due secondi di attesa. Sul telefono quel ritardo non c'era: aggiunto, con la sua prova. Con Soloist
  si sommano al secondo abbondante di silenzio che già serviva per accorgersene. Detta una volta, la frase resta finché
  l'attesa dura.
- La rete sull'orologio si ascolta dopo aver rimesso la coda: la spiegazione finale non sparisce più quando il servizio
  riparte senza Play.
- L'orologio aspetta quindici minuti, come il telefono.

**B-1, dopo l'unione della coerenza.** Il foglio di un artista, senza accesso, non mostra più il modulo della chiave
(senza accesso non si può collegare): dice «Accedi con Spotify per aprire questo artista.» e ha il tasto «Accedi con
Spotify». Le frasi usano la parola del tasto, quindi in qualche lingua sono diverse da quelle del rapporto del
revisore. La prova `I10DiscoveryAccessUiTest` ora controlla il tasto, e che l'artista non si apra da solo.

**Unione con `t3/fluidify-4` (`e08af88b`).** Dentro ci sono la coerenza e la frase di fine attesa del lettore.
- L'attesa del telefono passa ora da `NetworkWait.line`: i due secondi e il brano scaricato stanno prima di
  `lineOf`.
- Un'aggiunta interrotta continua a non parlare della chiave (passa dalla sessione), ora nella lingua scelta nell'app.
- Dopo `a2fe16d2` la coerenza non ha cambiato nessun file di testi: non c'era niente da rileggere nelle otto lingue.
  Nessuna frase senza uso o senza traduzione.

C-3 l'ha fatto l'autore del lettore.

## Che cosa resta

- Sull'orologio vero, in modalità aereo con una playlist scaricata, vanno guardati i salti fra brani.
- Le frasi di `StemStatusSummary` (`airpods_stem_*`) sono riscritte, ma quel pezzo di interfaccia non è montato.
- Sull'orologio vero va letta la scritta di «Pair new device» del Debug wireless (`watch_install_steps`,
  `watch_install_address`) e vanno provati i quattro casi dell'orologio da solo.
- La goccia di Soloist in tedesco e francese è lunga: da guardare sul telefono, anche a testo grande.
- Di G3b-21 qui ci sono solo le parole: la freccia «Indietro» della guida è grafica.
- Niente è stato visto su un dispositivo. Le sei lingue oltre a italiano e inglese non sono state rilette da un
  madrelingua.

## Prove

VM, Java 21, lingua italiana, coda Gradle condivisa, `--max-workers=2`. Submodule `engine` a `034738700`.

Corsa completa sul codice di `afadea4a`, dopo l'unione con `t3/fluidify-4` (`e08af88b`):

| corsa | che cosa | esito | prove |
|---|---|---|---|
| `fy-te2112-f-app` | `:app` e `checkReleaseManifestComponents` | superata | 4192 in 456 classi |
| `fy-te2112-f-altri` | `:wear` | superata | 442 in 53 classi |
| | `:soloist` | superata | 317 in 20 classi |
| | `:wear-protocol` | superata | 100 in 15 classi |
| | `:core` | superata | 70 in 18 classi |
| `fy-te2112-f-soloist-b` | `:app` con `-Pfluidify.soloist=true`, tutto tranne `ui`, e il controllo del manifest | superata | 2696 in 267 classi |
| `fy-te2112-f-soloist-a` | `:app` con Soloist, pacchetto `ui` | non eseguita: coda troppo lunga, tolta; la copre la serie completa finale | |

Nelle corse finite nessuna fallita e nessuna saltata. La prima corsa con Soloist, intera, è stata fermata dal limite di
due ore del comando dopo 97 minuti di coda: non è un fallimento delle prove, e per questo è divisa in due.

Le tabelle qui sotto confrontano il ramo con `t3/fluidify-coerenza-21-12` (`a2fe16d2`).

## Frasi nuove

| dove | chiave | EN | IT |
|---|---|---|---|
| telefono | `key_status` | Status | Stato |
| telefono | `quality_from_next_song` | Applies from the next song. | Vale dal prossimo brano. |
| telefono | `wf_i10_artist_failed` | Couldn’t open this artist. Try again. | Impossibile aprire questo artista. Riprova. |
| orologio | `rete_in_attesa` | Waiting for the network | In attesa della rete |
| orologio | `rete_brano_riprovo` | The song won’t load, trying again | Il brano non si carica, riprovo |
| orologio | `rete_non_tornata` | The network didn’t come back | La rete non è tornata |
| orologio | `rete_brano_non_caricato` | The song didn’t load | Il brano non si è caricato |
| orologio | `rete_brani_non_disponibili` | These songs aren’t available with your account | Questi brani non sono disponibili con il tuo account |
| orologio | `orologio_music_elsewhere` | Music is playing on another device | La musica suona su un altro dispositivo |

## Prima e dopo: telefono (294)

Il segno «=» vuol dire che in quella lingua non è cambiato.

| chiave | EN prima | EN dopo | IT prima | IT dopo |
|---|---|---|---|---|
| `airpods_c4_save_failed` | Could not save this setting on the phone. | Could not save this setting on this device. | Impossibile salvare questa impostazione sul telefono. | Impossibile salvare questa impostazione su questo dispositivo. |
| `airpods_c4_partial_save` | Saved on this phone. Could not send to AirPods. | Saved on this device. Could not send to AirPods. | Salvata sul telefono. Invio alle AirPods non riuscito. | Salvata su questo dispositivo. Invio alle AirPods non riuscito. |
| `airpods_tile_unavailable` | Open AirPods: session, identity or mode unavailable / pending | Open AirPods in Fluidify | Apri AirPods: sessione, identità o modalità assenti / in attesa | Apri AirPods in Fluidify |
| `airpods_audio_connect` | Connect media audio (A2DP) | Connect audio | Connetti audio multimediale (A2DP) | Collega audio |
| `airpods_audio_disconnect` | Disconnect media audio (A2DP) | Disconnect audio | Disconnetti audio multimediale (A2DP) | Scollega audio |
| `airpods_audio_explanation` | Audio requests do not confirm connection and do not control every Bluetooth profile. If Android refuses, use Open Bluetooth explicitly. Unworn automation never opens Settings. Background assistant attempts require the background automation opt-in and this device associated with Fluidify. | If your AirPods don’t connect, use Android’s Bluetooth settings. | Le richieste audio non confermano la connessione e non controllano tutti i profili Bluetooth. Se Android rifiuta, usa esplicitamente Apri Bluetooth. La disconnessione automatica non apre Impostazioni. I tentativi assistente in background richiedono il consenso automazioni in background e questa coppia associata a Fluidify. | Se le AirPods non si collegano, usa le impostazioni Bluetooth di Android. |
| `airpods_cleanup_stop` | The previous controls could not be stopped. Try again explicitly. | Not removed. Try again. | I controlli precedenti non sono stati arrestati. Riprova esplicitamente. | Rimozione non riuscita. Riprova. |
| `airpods_cleanup_platform` | Android did not complete the removal. Try again explicitly. | Not removed. Try again. | Android non ha completato la rimozione. Riprova esplicitamente. | Rimozione non riuscita. Riprova. |
| `airpods_reason_gate` | AirPods controls have not been validated for this build. | AirPods controls aren’t available in this version. | I controlli AirPods non sono ancora validati per questa versione. | I controlli delle AirPods non sono disponibili in questa versione. |
| `airpods_reason_enable` | Enable AirPods controls. | Turn on AirPods controls. | Abilita i controlli AirPods. | Accendi i controlli AirPods. |
| `airpods_reason_companion_feature` | Companion setup is unavailable on this device. | Background reconnection isn’t available on this device. | La configurazione dispositivo associato non è disponibile su questo dispositivo. | Il ricollegamento in background non è disponibile su questo dispositivo. |
| `airpods_reason_companion_query` | Unable to check companion associations. Try again later. | Couldn’t check background reconnection. Try again later. | Impossibile verificare le associazioni del dispositivo. Riprova più tardi. | Impossibile controllare il ricollegamento in background. Riprova più tardi. |
| `airpods_reason_companion_present` | This pair is already associated with Fluidify. | Background reconnection is already on for these AirPods. | Questa coppia è già associata a Fluidify. | Il ricollegamento in background è già attivo per queste AirPods. |
| `airpods_reason_head_preference` | Enable head gestures first. | Turn on head gestures first. | Abilita prima i gesti della testa. | Accendi prima i gesti della testa. |
| `airpods_reason_tracking` | Head tracking is stopped. | The motion test is stopped. | Il rilevamento della testa è fermo. | La prova movimenti è ferma. |
| `airpods_reason_automations_off` | Enable host automations first. | Turn on automations first. | Abilita prima le automazioni di Fluidify. | Accendi prima le automazioni. |
| `airpods_ui_saved_off` | Off | = | Disattivate | No |
| `airpods_ui_saved_ready` | On · prerequisites available | On | Abilitate · prerequisiti disponibili | Sì |
| `airpods_ui_saved_blocked` | On · %1$s | = | Abilitate · %1$s | Sì · %1$s |
| `airpods_ui_summary_other_apps` | Other apps · best effort | Other apps | Altre app · best effort | Altre app |
| `airpods_reason_tracking_background` | Keep Fluidify in the foreground or enable background controls first. | Keep Fluidify on screen or turn on background automations first. | Tieni Fluidify in primo piano oppure abilita prima i controlli in background. | Tieni Fluidify in primo piano o accendi prima le automazioni in background. |
| `airpods_host_absent` | The AirPods runtime has not been installed by this app. Setup is unavailable. | AirPods controls aren’t available on this device. | Il runtime AirPods non è stato installato dall’app. La configurazione non è disponibile. | I controlli delle AirPods non sono disponibili su questo dispositivo. |
| `airpods_host_storage` | AirPods configuration could not be read. No commands are authorized. | Couldn’t read your AirPods settings. | Impossibile leggere la configurazione AirPods. Nessun comando è autorizzato. | Impossibile leggere le impostazioni delle AirPods. |
| `airpods_host_requirements` | Requires a selected, verified pair, current permissions and the applicable product gates. | Choose your AirPods and allow the permissions first. | Richiede coppia selezionata e verificata, permessi attuali e gate di prodotto pertinenti. | Prima scegli le AirPods e concedi i permessi. |
| `airpods_host_candidate` | Paired device %1$d | = | Dispositivo abbinato %1$d | Dispositivo accoppiato %1$d |
| `airpods_host_stale` | Selection or authorization changed. Repeat the action from the current screen. | Something changed. Try again. | Selezione o autorizzazione cambiata. Ripeti l’azione dalla schermata attuale. | Qualcosa è cambiato. Riprova. |
| `airpods_host_rejected` | The action was not accepted. Device writes require received confirmation. | That didn’t work. Try again. | Azione non accettata. Le scritture sul dispositivo richiedono conferma ricevuta. | Non riuscito. Riprova. |
| `airpods_host_platform_failure` | The system action failed or is unavailable. Review permissions and try again explicitly. | Android didn’t complete the action. Check permissions and try again. | Azione di sistema fallita o non disponibile. Controlla i permessi e riprova esplicitamente. | Android non ha completato l’azione. Controlla i permessi e riprova. |
| `airpods_host_tile` | Open Android Quick Settings, edit tiles and add AirPods. The tile uses the same opt-in and stop controls. | Edit Quick Settings and add the AirPods tile. | Apri i controlli rapidi Android, modifica i riquadri e aggiungi AirPods. Il riquadro usa lo stesso consenso e i controlli di arresto. | Modifica le Impostazioni rapide e aggiungi il riquadro AirPods. |
| `airpods_head_play_pause_note` | After a pause, the gesture can resume for two minutes. | After a pause, you have two minutes to resume with the gesture. | Dopo una pausa, il cenno può far ripartire per due minuti. | Dopo una pausa hai due minuti per riprendere con il cenno. |
| `airpods_stem_shared` | Long press · shared device status | Long press | Pressione prolungata · stato condiviso delle cuffie | Pressione prolungata |
| `airpods_stem_unknown` | Current interception: unknown. No current device reading. | Waiting for your AirPods… | Intercettazione attuale: sconosciuta. Nessuna lettura corrente dalle cuffie. | In attesa delle AirPods… |
| `airpods_stem_intercepted` | Current reading: Fluidify intercepts long presses on both sides. | Fluidify handles the long press. | Lettura attuale: Fluidify intercetta le pressioni prolungate su entrambi i lati. | La pressione prolungata è gestita da Fluidify. |
| `airpods_stem_hardware` | Current reading: the earbuds handle long presses. | Your AirPods handle the long press. | Lettura attuale: le cuffie gestiscono le pressioni prolungate. | La pressione prolungata è gestita dalle AirPods. |
| `airpods_stem_pending` | Last request: waiting for a device reading. Changes on both sides are paused. | Saving… | Ultima richiesta: in attesa di una lettura dalle cuffie. Le modifiche su entrambi i lati sono sospese. | Salvataggio… |
| `airpods_stem_match` | Last request: a matching device reading was received. | Saved. | Ultima richiesta: ricevuta una lettura corrispondente dalle cuffie. | Salvato. |
| `airpods_stem_other` | Last request: the device reported a different setting. | Your AirPods kept a different setting. | Ultima richiesta: le cuffie hanno comunicato una configurazione diversa. | Le AirPods hanno mantenuto un’altra impostazione. |
| `airpods_stem_timeout` | Last request: no confirmation within 5 seconds. The saved choice remains local intent. | No answer from your AirPods. Try again. | Ultima richiesta: nessuna conferma entro 5 secondi. La scelta salvata resta un intento locale. | Le AirPods non hanno risposto. Riprova. |
| `airpods_stem_failed` | Last request: sending failed. The saved choice remains local intent. | No answer from your AirPods. Try again. | Ultima richiesta: invio fallito. La scelta salvata resta un intento locale. | Le AirPods non hanno risposto. Riprova. |
| `airpods_stem_closed` | Last request: connection closed before confirmation. | No answer from your AirPods. Try again. | Ultima richiesta: connessione chiusa prima della conferma. | Le AirPods non hanno risposto. Riprova. |
| `airpods_stem_need_observation` | Wait for a current device reading before changing long presses. | Waiting for your AirPods… | Attendi una lettura corrente dalle cuffie prima di modificare la pressione prolungata. | In attesa delle AirPods… |
| `airpods_feature_stop` | Stop controls and automations | = | Arresta controlli e automazioni | Ferma controlli e automazioni |
| `airpods_feature_no_candidates` | No paired AirPods found. Pair them in Android Bluetooth settings first. | = | Nessuna AirPods abbinata trovata. Abbinale prima dalle impostazioni Bluetooth Android. | Nessuna AirPods accoppiata trovata. Accoppiale prima dalle impostazioni Bluetooth di Android. |
| `airpods_feature_connecting` | Connecting… | = | Connessione… | Collegamento… |
| `airpods_feature_stopped` | Stopped | Controls stopped | Arrestato | Controlli fermi |
| `airpods_feature_connect` | Connect | = | Connetti | Collega |
| `airpods_feature_bluetooth_access_summary` | Allow Fluidify to connect to and control the selected paired AirPods. | = | Consenti a Fluidify di collegarsi e controllare le AirPods abbinate selezionate. | Consenti a Fluidify di collegarsi alle AirPods accoppiate selezionate e controllarle. |
| `airpods_feature_companion_setup` | Background reconnection | = | Riconnessione in background | Ricollegamento in background |
| `airpods_feature_companion_summary` | Associate these AirPods with Fluidify through Android to allow supported background reconnection. | = | Associa queste AirPods a Fluidify tramite Android per consentire la riconnessione in background quando supportata. | Associa queste AirPods a Fluidify tramite Android per consentire il ricollegamento in background quando supportato. |
| `airpods_feature_exclusive_summary` | Use only one app at a time to control your AirPods, such as Fluidify or LibrePods. | Control your AirPods from one app at a time. | Usa una sola app alla volta per controllare gli AirPods, per esempio Fluidify o LibrePods. | Controlla le AirPods da una sola app alla volta. |
| `airpods_feature_setting_aacp_call_management_config` | Call mute/unmute and end gesture | Call controls | Controlli delle chiamate | = |
| `airpods_feature_setting_aacp_conversation_detect_config` | Conversation awareness device switch | Conversation Awareness | Rilevamento conversazione | = |
| `airpods_feature_setting_aacp_allow_off_option` | Allow Off listening mode | = | Consenti modalità disattivata | Consenti la modalità Disattivata |
| `airpods_feature_setting_aacp_ear_detection_config` | Automatic ear detection device setting | Automatic Ear Detection | Rilevamento automatico delle orecchie | = |
| `airpods_feature_setting_aacp_automatic_connection_config` | Automatic connection device configuration | Automatic connection | Connessione automatica | Collegamento automatico |
| `airpods_feature_setting_aacp_ppe_toggle_config` | Hearing protection / workspace PPE | Hearing protection | Protezione uditiva | = |
| `airpods_feature_setting_host_head_gestures` | Head gestures and live tracking plot | Head gestures | Gesti della testa | = |
| `airpods_feature_setting_host_disconnect_unworn` | Disconnect audio when not wearing | Disconnect audio when not worn | Disconnetti audio quando non indossate | Scollega l’audio quando non le indossi |
| `airpods_feature_setting_device_disconnect` | Disconnect/reconnect manual control | Controls connection | Connessione dei controlli | Collegamento dei controlli |
| `airpods_feature_setting_extra_qs` | Android Quick Settings tile behavior | Quick Settings tile | Riquadro Impostazioni rapide Android | Riquadro nelle Impostazioni rapide |
| `airpods_state_last_sent` | Choice sent. Fluidify checks the setting again when your AirPods reconnect. | = | Scelta inviata. Fluidify ricontrolla lo stato alla prossima connessione. | Scelta inviata. Fluidify ricontrolla l’impostazione al prossimo collegamento. |
| `airpods_state_not_confirmed` | The AirPods didn’t confirm this change. Tap again to retry. | The AirPods didn’t confirm this change. Tap to try again. | Le AirPods non hanno confermato questa modifica. Tocca di nuovo per riprovare. | = |
| `airpods_disconnect` | Disconnect | = | Disconnetti | Scollega |
| `airpods_desc_allow_off` | Adds Off to the listening modes. Loud sounds are not reduced while Off is selected. | Adds the Off mode. Loud sounds aren’t reduced in it. | Aggiunge Off alle modalità di ascolto. Con Off i suoni forti non vengono ridotti. | Aggiunge la modalità Disattivata, in cui i suoni forti non vengono ridotti. |
| `airpods_reason_conversation_off` | Turn on Conversation Awareness to use this option. | = | Attiva il rilevamento conversazione per usare questa opzione. | Accendi il rilevamento conversazione per usare questa opzione. |
| `airpods_functional_test_notification` | AirPods TEST — hardware gate unverified — limited session | AirPods test in progress | TEST AirPods — gate fisico NV — finestra limitata | Prova AirPods in corso |
| `airpods_ui_unavailable` | Connect your AirPods to use this setting | = | Collega gli AirPods per usare questa impostazione | Collega le AirPods per usare questa impostazione |
| `airpods_ui_on` | On | = | Attivo | Sì |
| `airpods_ui_off` | Off | = | Disattivo | No |
| `airpods_ui_left` | Left | = | Sinistro | Sinistra |
| `airpods_ui_right` | Right | = | Destro | Destra |
| `airpods_ui_enable` | Enable controls | Turn on controls | Abilita controlli | Accendi i controlli |
| `airpods_ui_disable` | Disable controls | Turn off controls | Disabilita controlli | Spegni i controlli |
| `airpods_ui_stop` | Stop AirPods | Stop AirPods controls | Arresta AirPods | Ferma i controlli AirPods |
| `airpods_ui_resume` | Resume AirPods | Resume AirPods controls | Riattiva AirPods | Riprendi i controlli AirPods |
| `airpods_ui_automations` | Enable media automations | Media automations | Abilita automazioni multimediali | Automazioni multimediali |
| `airpods_ui_other_apps` | Other apps · best effort | Other apps | Altre app · best effort | Altre app |
| `airpods_ui_ear_pause` | Pause on removal | Pause when removed | Pausa alla rimozione | Pausa quando le togli |
| `airpods_ui_ear_resume` | Resume owned pause on insertion | Resume when put back | Riprendi pausa gestita al reinserimento | Riprendi quando le rimetti |
| `airpods_ui_head_gestures` | Enable head gestures | Head gestures | Abilita gesti testa | Gesti della testa |
| `airpods_ui_alternate_packets` | Alternate tracking packets | Alternative motion reading | Pacchetti tracking alternativi | Lettura alternativa dei movimenti |
| `airpods_ui_disconnect_unworn` | Disconnect when unworn (best effort) | Disconnect when not worn | Disconnetti quando non indossate (best effort) | Scollega quando non le indossi |
| `airpods_ui_local_note` | Local preference · no device write | Saved on this device | Preferenza locale · nessuna scrittura sul dispositivo | Salvata su questo dispositivo |
| `airpods_ui_gate` | Real controls remain unavailable until standalone physical validation. | Audio still works as usual. | I controlli reali restano indisponibili fino alla verifica fisica standalone. | L’audio funziona come sempre. |
| `airpods_ui_aacp_error` | Audio connected · controls channel error | Audio connected, controls unavailable | Audio collegato · errore canale controlli | Audio collegato, controlli non disponibili |
| `airpods_ui_tracking_start` | Start live tracking | Start motion test | Avvia tracking live | Avvia prova movimenti |
| `airpods_ui_tracking_stop` | Stop live tracking | Stop motion test | Arresta tracking live | Ferma prova movimenti |
| `airpods_ui_raw_plot` | Raw tracking samples · units and gestures unverified | Head movement | Campioni tracking grezzi · unità e gesti non verificati | Movimento della testa |
| `airpods_ui_nod` | Nod | = | Cenno verticale | Annuisci |
| `airpods_ui_shake` | Shake | = | Cenno orizzontale | Scuoti la testa |
| `airpods_ui_tile` | Add the Fluidify AirPods tile from Android Quick Settings edit. Opening/listening does not resume a stopped service. | Edit Quick Settings and add the AirPods tile. | Aggiungi la Tile AirPods Fluidify dalla modifica Impostazioni rapide Android. Apertura e ascolto non riattivano un servizio arrestato. | Modifica le Impostazioni rapide e aggiungi il riquadro AirPods. |
| `airpods_ui_export` | Export sanitized diagnostics | Export diagnostics without personal data | Esporta diagnostica sanitizzata | Esporta diagnostica senza dati personali |
| `airpods_ui_collect_stop` | Stop diagnostic collection | = | Arresta raccolta diagnostica | Ferma raccolta diagnostica |
| `airpods_ui_forget_confirm` | Forget only Fluidify setup and preferences? Android pairing and other apps are kept. | = | Dimenticare solo configurazione e preferenze Fluidify? Abbinamento Android e altre app restano invariati. | Dimenticare solo configurazione e preferenze di Fluidify? L’accoppiamento Android e le altre app restano invariati. |
| `airpods_ui_other_apps_consent` | Optional, off by default. Uses best effort for other apps: their audio output and a manual pause while already paused cannot always be identified. Other audio may share the phone volume. Fluidify playback uses separate local confirmation; background operation has its own switch. | Automations also apply to other apps, when Android allows it. | Opzionale, disattivato inizialmente. Per le altre app usa il best effort: uscita audio e pausa manuale quando già in pausa non sono sempre riconoscibili. Altro audio può condividere il volume del telefono. La riproduzione Fluidify usa conferme locali distinte; il funzionamento in background ha un interruttore separato. | Le automazioni valgono anche per le altre app, quando Android lo permette. |
| `download_removal_title` | Remove downloads? | Delete downloads? | Rimuovere i download? | Eliminare i download? |
| `download_removal_message` | Remove the downloaded copy of “%1$s” from this device? Offline listening will require downloading it again. Tracks kept by other downloaded collections remain available. | Delete the downloaded copy of “%1$s” from this device? To listen offline you’ll need to download it again. Songs in other downloaded collections stay. | Rimuovere la copia scaricata di “%1$s” da questo dispositivo? Per ascoltarla offline servirà scaricarla di nuovo. I brani conservati in altre raccolte scaricate resteranno disponibili. | Eliminare la copia scaricata di «%1$s» da questo dispositivo? Per ascoltarla offline servirà scaricarla di nuovo. I brani presenti in altre raccolte scaricate restano. |
| `listening_stats_tracks` | Top tracks | Top songs | Brani più ascoltati | = |
| `listening_stats_artist_note` | Each credited artist receives a listen. Artist totals can exceed track listens. | A song by several artists counts for each of them. | Ogni artista accreditato riceve un ascolto. La somma per artista può superare gli ascolti dei brani. | Un brano di più artisti conta per ciascuno. |
| `listening_stats_minutes_detail` | Minutes include measured local intervals, even short listens, rounded down. Spotify-only duration is unknown. Reconciled observations count once. | Counts time played in Fluidify. Spotify doesn’t report how long you listened elsewhere. | I minuti includono gli intervalli locali misurati, anche brevi, arrotondati per difetto. La durata delle sole osservazioni Spotify è sconosciuta. I record riconciliati contano una volta. | Conta il tempo ascoltato in Fluidify. Spotify non dice quanto hai ascoltato altrove. |
| `listening_stats_recording_on` | Local recording is on now | = | Registrazione locale attiva ora | Registrazione locale accesa ora |
| `listening_stats_recording_off` | Local recording is off now | = | Registrazione locale disattivata ora | Registrazione locale spenta ora |
| `listening_stats_receipts_detail` | Up to 3 latest attempts for this account, across all months. Reported timestamps are not continuous coverage. | Your last 3 imports, from any month. | Fino agli ultimi 3 tentativi di questo account, anche di altri mesi. Le date riportate non sono copertura continua. | Le tue ultime 3 importazioni, di qualsiasi mese. |
| `listening_stats_no_imports` | No recent import receipts | No imports yet | Nessuna ricevuta di importazione recente | Ancora nessuna importazione |
| `listening_stats_no_imports_detail` | No Spotify range can be established from this snapshot. | Import recent plays in Settings → Account. | Da questi dati non si può stabilire un intervallo Spotify. | Importa gli ascolti recenti da Impostazioni → Account. |
| `listening_stats_observed` | Reported timestamps: %1$s → %2$s | Plays: %1$s → %2$s | Date riportate: %1$s → %2$s | Ascolti: %1$s → %2$s |
| `listening_stats_observed_none` | No reported timestamp range | No dates available | Nessun intervallo di date riportato | Date non disponibili |
| `listening_stats_receipt_error` | Import failed or stopped after an error; saved observations may remain. Duration unknown. | Import interrupted. Try again. | Importazione fallita o interrotta da un errore; possono restare osservazioni salvate. Durata sconosciuta. | Importazione interrotta. Riprova. |
| `listening_stats_receipt_missing` | Partial import: missing or malformed pages. Duration unknown. | Only some plays were imported. | Importazione parziale: pagine mancanti o malformate. Durata sconosciuta. | Importati solo alcuni ascolti. |
| `listening_stats_receipt_truncated` | Partial import: recent-history page limit reached. Duration unknown. | Only some plays were imported. | Importazione parziale: raggiunto il limite delle pagine recenti. Durata sconosciuta. | Importati solo alcuni ascolti. |
| `listening_stats_receipt_empty` | Empty response; no proof of no listening. | Spotify had no recent plays. | Risposta vuota; non dimostra assenza di ascolti. | Spotify non aveva ascolti recenti. |
| `listening_stats_receipt_partial` | Observed recents only; the month remains incomplete. Duration unknown. | Recent plays imported. | Solo recenti osservati; il mese resta incompleto. Durata sconosciuta. | Ascolti recenti importati. |
| `listening_stats_reload` | Read local data again | Refresh | Rileggi i dati locali | Aggiorna |
| `listening_stats_settings_detail` | Recording, manual import and deletion in Settings | = | Registrazione, importazione manuale e cancellazione nelle Impostazioni | Registrazione, importazione manuale ed eliminazione nelle Impostazioni |
| `playlist_edit_create_unconfirmed` | Creation of “%1$s” not confirmed | = | Creazione di “%1$s” non confermata | Creazione di «%1$s» non confermata |
| `playlist_edit_rename_unconfirmed` | Rename of “%1$s” not confirmed | = | Rinomina di “%1$s” non confermata | Rinomina di «%1$s» non confermata |
| `playlist_edit_delete_unconfirmed` | Deletion of “%1$s” not confirmed | = | Eliminazione di “%1$s” non confermata | Eliminazione di «%1$s» non confermata |
| `playlist_edit_remove_unconfirmed` | Removal of “%1$s” not confirmed | = | Rimozione di “%1$s” non confermata | Rimozione di «%1$s» non confermata |
| `playlist_edit_check_before_retry` | The service did not confirm the change. Reload the library or reopen the playlist to check before trying again. | Spotify didn’t confirm. Look in your Library before trying again. | Il servizio non ha confermato la modifica. Aggiorna la raccolta o riapri la playlist per verificare prima di riprovare. | Spotify non ha confermato. Guarda in Libreria prima di riprovare. |
| `playlist_edit_unavailable` | Playlist editing is unavailable. Check the connection and the signed-in account before trying again. | = | Le modifiche alle playlist non sono disponibili. Controlla la connessione e l’account connesso prima di riprovare. | Le modifiche alle playlist non sono disponibili. Controlla la connessione e l’account collegato prima di riprovare. |
| `playlist_edit_selection_changed` | The playlist changed or is still loading. Reopen the track menu and select the occurrence again. | The playlist changed. Choose the song again. | La playlist è cambiata o si sta ancora caricando. Riapri il menu del brano e seleziona di nuovo l’occorrenza. | La playlist è cambiata. Scegli di nuovo il brano. |
| `playlist_search_loaded_count` | %1$d of %2$d loaded track / %1$d of %2$d loaded tracks | %1$d of %2$d loaded song / %1$d of %2$d loaded songs | %1$d di %2$d brano caricato / %1$d di %2$d brani caricati | = |
| `playlist_search_loading_scope` | More tracks are loading. Search covers the tracks loaded so far. | More songs are loading. Search covers the songs loaded so far. | Altri brani in caricamento. La ricerca copre i brani caricati finora. | = |
| `playlist_added_dates_unavailable` | The source has no added dates for these loaded tracks. Their original order is kept. | Added dates aren’t available for these songs. | La fonte non fornisce date di aggiunta per questi brani caricati. Viene mantenuto il loro ordine originale. | La data di aggiunta non è disponibile per questi brani. |
| `listening_stats_local_source` | Local listens, including matched Spotify listens | On this device, including ones also on Spotify | Ascolti locali, inclusi quelli riconciliati con Spotify | Su questo dispositivo, anche quelli presenti in Spotify |
| `listening_stats_spotify_source` | Spotify-only listens | Only from Spotify | Ascolti solo Spotify | Solo da Spotify |
| `salto_soloist_waiting_pc` | Waiting for PC | Waiting for another device | Attendo il PC | In attesa di un altro dispositivo |
| `salto_watch_pair_failed` | Pairing did not work: check that the watch still shows the pairing code, then try again | = | Associazione non riuscita: controlla che l’orologio mostri ancora il codice, poi riprova | Accoppiamento non riuscito: controlla che l’orologio mostri ancora il codice, poi riprova |
| `search_downloads_network_fallback` | Online search is unavailable due to a network error. Showing matching downloaded tracks. | Online search is unavailable due to a network error. Showing matching downloaded songs. | La ricerca online non è disponibile per un errore di rete. Sono mostrati i brani scaricati corrispondenti. | = |
| `search_downloads_empty` | No downloaded tracks match “%1$s”. Search covers titles, artists and albums of completed downloads. | No downloaded songs match “%1$s”. Search covers titles, artists and albums of completed downloads. | Nessun brano scaricato corrisponde a “%1$s”. La ricerca include titoli, artisti e album dei download completati. | Nessun brano scaricato corrisponde a «%1$s». La ricerca include titoli, artisti e album dei download completati. |
| `retry` | Retry | Try again | Riprova | = |
| `log_out` | Log out | Sign out | Esci | = |
| `off` | Off | = | Off | No |
| `log_in_with_spotify` | Log in with Spotify | Sign in with Spotify | Accedi con Spotify | = |
| `client_id` | Client ID | = | Client id | Client ID |
| `cannot_connect` | Could not reach Spotify. | = | Impossibile connettersi a Spotify. | Impossibile collegarsi a Spotify. |
| `no_results_for` | No results for “%1$s” | = | Nessun risultato per “%1$s” | Nessun risultato per «%1$s» |
| `liked_songs_failed` | Liked Songs could not be read; try again in a moment. | = | Non è stato possibile leggere i brani che ti piacciono, riprova tra poco. | Non è stato possibile leggere i Brani che ti piacciono, riprova tra poco. |
| `remove_from_playlist` | Remove from playlist | = | Rimuovi dalla playlist | Togli dalla playlist |
| `removed_from` | Removed from %1$s | = | Rimosso da %1$s | Tolto da %1$s |
| `remove_from_liked` | Remove from Liked Songs | = | Togli dai brani che ti piacciono | Togli dai Brani che ti piacciono |
| `connect_app_in_settings` | Connect your application in settings. | Spotify didn’t send the list. You can add your personal key on the phone, in Settings → Account. | Collega la tua applicazione nelle impostazioni. | Spotify non ha dato l’elenco. Si può aggiungere la chiave personale sul telefono, in Impostazioni → Account. |
| `add_failed_permission` | Your application is not allowed to change playlists. Reconnect it under Settings → Web API. | Your key isn’t allowed to make this change. Reconnect it in Settings → Account. | La tua applicazione non ha il permesso di modificare le playlist. Riconnettila in Impostazioni → Web API. | La tua chiave non può fare questa modifica. Ricollegala in Impostazioni → Account. |
| `no_devices` | No devices available | No devices yet. Open Spotify on the other device, then refresh. | Nessun dispositivo disponibile | Ancora nessun dispositivo. Apri Spotify sull’altro dispositivo e aggiorna. |
| `shuffle_play` | Shuffle | = | Riproduzione casuale | Casuale |
| `not_connected` | Not connected | = | Non connesso | Non collegato |
| `log_in_to_resume` | Log in to carry on | Sign in to carry on | Accedi per riprendere | = |
| `web_api` | Web API | Personal key | API web | Chiave personale |
| `application` | Application | App | Applicazione | App |
| `permissions_note` | An application connected before an update has to be reconnected to grant the permissions added since: the sections that use them stay empty until you do. | After an update, reconnect your key if a section stays empty. | Un’applicazione collegata prima di un aggiornamento va ricollegata per concedere i permessi aggiunti dopo: le sezioni che li usano restano vuote finché non lo fai. | Dopo un aggiornamento, ricollega la chiave se una sezione resta vuota. |
| `forked_by` | Forked by | Version by | Forkato da | Versione di |
| `enter_client_id` | Enter the client ID. | Enter the Client ID. | Inserisci il client id. | Inserisci il Client ID. |
| `add_to_library` | Add to library | Add to Library | Aggiungi alla libreria | Aggiungi alla Libreria |
| `remove_from_library` | Remove from library | Remove from Library | Togli dalla libreria | Togli dalla Libreria |
| `add_friend_failed` | That link did not lead to a profile. | That link isn’t a profile. | Quel link non porta a un profilo. | = |
| `spotify_links_note` | Links to tracks, albums, playlists and artists can open here. Android asks you to allow it once, on its own screen. | Links to songs, albums, playlists and artists can open here. Android asks you to allow it once, on its own screen. | I link a brani, album, playlist e artisti possono aprirsi qui. Android chiede il permesso una volta, dalla sua schermata. | = |
| `web_api_expired_body` | Sign in to your Spotify application again to bring search and the home page back. | Your personal key needs a new sign-in to import recent plays and show playlist descriptions. | Accedi di nuovo alla tua applicazione Spotify per riavere ricerca e home. | Per importare gli ascolti recenti e vedere le descrizioni delle playlist, accedi di nuovo con la chiave personale. |
| `web_api_regrant_why` | Fluidify now asks for more than it did when you connected this application. Signing in again takes one tap and nothing has to be registered a second time. | Fluidify needs new permissions. Sign in again to grant them. | Fluidify ora chiede più di quanto chiedeva quando hai collegato questa applicazione. Accedere di nuovo è un tocco e non devi registrare niente una seconda volta. | Fluidify ha bisogno di nuovi permessi. Accedi di nuovo per concederli. |
| `onboarding_welcome_1` | Your Spotify music, with lyrics, canvas and audio effects. | Your Spotify music, with lyrics, Canvas and karaoke. | La tua musica Spotify, con testi, canvas ed effetti audio. | La tua musica Spotify, con testi, Canvas e karaoke. |
| `onboarding_welcome_3` | Two steps and you are ready. Five minutes, once. | Sign in and you’re ready. The rest is optional. | Due passaggi e sei pronto. Ci vogliono cinque minuti, una volta sola. | Accedi e sei pronto. Il resto è facoltativo. |
| `onboarding_login_title` | 1. Log in to Spotify | 1. Sign in to Spotify | 1. Accedi a Spotify | = |
| `onboarding_login_done` | Logged in | Signed in | Accesso completato | = |
| `onboarding_key_intro` | Search and recommendations go through Spotify’s API, which has to be used with a personal key. It takes a minute, it is free, and no card is needed. | With a personal key Fluidify can also import your recent plays and show your profile photo and playlist descriptions. It’s free and takes a few minutes. | La ricerca e i consigli passano dalle API di Spotify, che vanno usate con una chiave personale. Si crea in un minuto, è gratis e non serve nessuna carta. | Con una chiave personale Fluidify può anche importare gli ascolti recenti e mostrare la foto del profilo e le descrizioni delle playlist. È gratis e richiede pochi minuti. |
| `onboarding_step_login` | Log in with the same Spotify account. | Sign in with the same Spotify account. | Accedi con lo stesso account Spotify. | = |
| `onboarding_step_create` | Top right, press «Create app». | Top right, press “Create app”. | In alto a destra premi «Create app». | = |
| `onboarding_step_redirect` | Redirect URI: paste the line below and press «Add». Check that it appears in the list under the field, or it is not saved. | Redirect URI: paste the line below and press “Add”. Check that it appears in the list under the field, or it is not saved. | Redirect URI: incolla la riga qui sotto e premi «Add». Controlla che compaia nell’elenco sotto al campo, altrimenti non viene salvata. | = |
| `onboarding_step_api` | Under «Which API/SDKs are you planning to use?» tick Web API. | Under “Which API/SDKs are you planning to use?” tick Web API. | Alla voce «Which API/SDKs are you planning to use?» spunta Web API. | = |
| `onboarding_step_terms` | Accept the terms and press «Save». | Accept the terms and press “Save”. | Accetta i termini e premi «Save». | = |
| `onboarding_step_client_id` | On the app’s page press «Settings»: the Client ID is under «Basic Information». Copy it. | On the app’s page press “Settings”: the Client ID is under “Basic Information”. Copy it. | Nella pagina dell’app premi «Settings»: sotto «Basic Information» trovi il Client ID. Copialo. | = |
| `onboarding_done_1` | Home has your playlists, and the lens searches the whole catalogue. | = | In home ci sono le tue playlist, con la lente cerchi in tutto il catalogo. | In Home ci sono le tue playlist, con la lente cerchi in tutto il catalogo. |
| `onboarding_done_2` | In the player, swipe to change song and open lyrics, queue and effects from the bar under the cover. | In the player, swipe the cover to change song. Lyrics and queue are one tap away. | Nel player scorri per cambiare brano e apri testi, coda ed effetti dalla barra sotto la copertina. | Nel lettore scorri la copertina per cambiare brano. Testi e coda sono a un tocco. |
| `onboarding_done_3` | You can see this guide again from Settings, by tapping your picture on the home page. | You can see this guide again in Settings → Account. | Puoi rivedere questa guida da Impostazioni, toccando la tua foto in home. | Puoi rivedere questa guida in Impostazioni → Account. |
| `system_language` | Phone language | Device language | Lingua del telefono | Lingua del dispositivo |
| `premium_required` | Fluidify needs Spotify Premium. A free account can sign in, but Spotify does not stream to a client like this one. | Fluidify needs Spotify Premium. | Fluidify richiede Spotify Premium. Un account free riesce ad accedere, ma Spotify non trasmette a un client come questo. | Fluidify richiede Spotify Premium. |
| `crossfade_off` | Off | = | Spenta | No |
| `crossfade_note` | One track dissolves into the next. Only where a track ends on its own, not when you skip. | One song dissolves into the next. Only where a song ends on its own, not when you skip. | Una canzone si dissolve nella successiva. Solo quando finisce da sola, non quando la salti. | Un brano si dissolve nel successivo. Solo quando finisce da solo, non quando lo salti. |
| `local_files_needs_permission` | Fluidify can see the music on this phone once you allow it. | Fluidify can see the music on this device once you allow it. | Fluidify può vedere la musica su questo telefono se glielo permetti. | Fluidify può vedere la musica su questo dispositivo se glielo permetti. |
| `pinned` | Pinned | = | Fissata | Nei fissati |
| `pin` | Pin to the top | Pin | Fissa in alto | Fissa |
| `unpin` | Unpin | = | Togli dall’alto | Togli dai fissati |
| `glass_where_player` | Glass in the player | = | Vetro nel player | Vetro nel lettore |
| `canvas_show` | Show a track’s Canvas | Show a song’s Canvas | Mostra il Canvas del brano | = |
| `canvas_note` | The short looping clip some tracks ship instead of a cover. Off saves data and battery. | The short looping clip some songs ship instead of a cover. Off saves data and battery. | Il breve video che alcuni brani portano al posto della copertina. Spento risparmia dati e batteria. | = |
| `remove_download` | Remove download | Delete download | Rimuovi download | Elimina download |
| `download_liked_songs_note` | Downloads all your liked songs and keeps them up to date. | Downloads your Liked Songs and keeps them up to date. | Scarica tutti i preferiti e li tiene aggiornati. | Scarica i Brani che ti piacciono e li tiene aggiornati. |
| `remove_all_downloads` | Remove all downloads | Delete all downloads | Rimuovi tutti i download | Elimina tutti i download |
| `remove_all_downloads_confirm` | Everything downloaded will be deleted. Your playlists are not touched. | All downloads will be deleted. Your playlists stay. | Tutto quello che hai scaricato verrà eliminato. Le tue playlist non vengono toccate. | Tutti i download verranno eliminati. Le playlist restano. |
| `download_artist_confirm` | Download %1$d track by %2$s? That is about %3$s. / Download %1$d tracks by %2$s? That is about %3$s. | Download %1$d song by %2$s? That is about %3$s. / Download %1$d songs by %2$s? That is about %3$s. | Scaricare %1$d brano di %2$s? Sono circa %3$s. / Scaricare %1$d brani di %2$s? Sono circa %3$s. / Scaricare %1$d brani di %2$s? Sono circa %3$s. | = |
| `offline_banner_slow` | Offline — the connection is worse than your downloads | Slow connection: downloads only. To stream, pick a fixed audio quality. | Offline — la connessione è peggiore dei tuoi download | Connessione lenta: solo download. Per ascoltare in streaming scegli una qualità fissa. |
| `sleep_timer_track_end` | End of track | End of song | Fine del brano | = |
| `sleep_timer_track_end_active` | Stops at the end of this track | Stops at the end of this song | Si ferma alla fine di questo brano | = |
| `widget_nothing_playing` | Nothing playing | = | Non sta suonando niente | Nessun brano |
| `library_needs_app` | Your followed artists and saved albums need your own Spotify application connected. | Spotify didn’t send the list. With a personal key you can try another way. | Gli artisti che segui e gli album salvati richiedono la tua applicazione Spotify collegata. | Spotify non ha dato l’elenco. Con una chiave personale si può riprovare. |
| `watch_downloads_none` | Nothing yet: choose "Download to watch" on a playlist | Nothing yet: choose “Keep on watch” on a playlist | Ancora niente: scegli "Scarica sull’orologio" su una playlist | Ancora niente: scegli «Tieni sull’orologio» su una playlist |
| `watch_downloads_summary` | %1$d of %2$d track · %3$s used, %4$s free / %1$d of %2$d tracks · %3$s used, %4$s free | %1$d of %2$d song · %3$s used, %4$s free / %1$d of %2$d songs · %3$s used, %4$s free | %1$d di %2$d brano · %3$s usati, %4$s liberi / %1$d di %2$d brani · %3$s usati, %4$s liberi / %1$d di %2$d brani · %3$s usati, %4$s liberi | = |
| `watch_transfer_bluetooth` | Send over Bluetooth first | Bluetooth first | Invia prima via Bluetooth | Prima il Bluetooth |
| `watch_keep` | Download to watch | Keep on watch | Scarica sull’orologio | Tieni sull’orologio |
| `watch_install_steps` | On the watch: Settings › System › About › tap the build number seven times; then Developer options › turn on ADB debugging and Wireless debugging › Pair new device. Keep the watch on the same Wi-Fi as the phone. | = | Sull’orologio: Impostazioni › Sistema › Info › tocca sette volte il numero build; poi Opzioni sviluppatore › attiva Debug ADB e Debug wireless › Associa nuovo dispositivo. Tieni orologio e telefono sullo stesso Wi-Fi. | Sull’orologio: Impostazioni › Sistema › Info › tocca sette volte il numero build; poi Opzioni sviluppatore › attiva Debug ADB e Debug wireless › Accoppia nuovo dispositivo. Tieni orologio e telefono sullo stesso Wi-Fi. |
| `watch_install_code` | Pairing code | = | Codice di associazione | Codice di accoppiamento |
| `watch_install_go` | Pair and install | = | Associa e installa | Accoppia e installa |
| `watch_install_pairing` | Pairing… | = | Associazione… | Accoppiamento… |
| `watch_install_connecting` | Connecting… | = | Connessione… | Collegamento… |
| `watch_update_connection_missing` | Watch not connected over Bluetooth. Bring it closer and retry. | Watch not connected over Bluetooth. Bring it closer and try again. | Orologio non collegato via Bluetooth. Avvicinalo e riprova. | = |
| `watch_update_offer_failed` | Could not contact Fluidify on the watch. Open it and retry. | The watch isn’t answering. Open Fluidify on it and try again. | Fluidify sul Watch non risponde. Apri la app e riprova. | L’orologio non risponde. Apri Fluidify sull’orologio e riprova. |
| `watch_update_auto_off` | Automatic updates are off on the watch: update from the watch’s More page | = | Gli aggiornamenti automatici sono disattivati sull’orologio: aggiorna dalla pagina Altro dell’orologio | Gli aggiornamenti automatici sono spenti sull’orologio: aggiorna dalla pagina Altro dell’orologio |
| `history_title` | Listening history | = | Cronologia di ascolto | Cronologia ascolti |
| `history_record` | Record listening on this phone | Record listening on this device | Registra gli ascolti su questo telefono | Registra gli ascolti su questo dispositivo |
| `history_retention` | Keep history until you delete it. Spotify imports are recent observations, not complete monthly history. Remote listening duration is unknown. | Kept on this device until you delete it. Spotify only shares recent plays. | La cronologia viene conservata finché non la elimini. Le importazioni Spotify sono osservazioni recenti, non una cronologia mensile completa. La durata degli ascolti remoti è sconosciuta. | Resta su questo dispositivo finché non la elimini. Spotify condivide solo gli ascolti recenti. |
| `history_import_observed` | Recent observations imported; monthly coverage remains incomplete. | Recent plays imported. | Osservazioni recenti importate; la copertura mensile resta incompleta. | Ascolti recenti importati. |
| `history_import_empty` | Spotify returned no recent observations. | Spotify had no recent plays. | Spotify non ha restituito osservazioni recenti. | Spotify non aveva ascolti recenti. |
| `history_import_error` | Import failed. Saved history is retained. Check the connected Web API account and permission. | Import failed. Check your connection and your personal key, then try again. | Importazione non riuscita. La cronologia salvata viene conservata. Verifica account Web API e autorizzazioni. | Importazione non riuscita. Controlla la rete e la chiave personale, poi riprova. |
| `history_import_partial` | Partial recent observations imported; coverage is limited. | Some recent plays imported. | Osservazioni recenti importate parzialmente; la copertura è limitata. | Alcuni ascolti recenti importati. |
| `history_delete_confirm` | Delete all listening records and import coverage for %1$s on this phone? This cannot be undone. Recording will continue if enabled. | Delete all plays saved for %1$s on this device? You can’t undo this. | Eliminare tutti gli ascolti e i dati di copertura delle importazioni di %1$s su questo telefono? Questa azione è irreversibile. La registrazione continuerà se abilitata. | Eliminare tutti gli ascolti di %1$s salvati su questo dispositivo? Non si può annullare. |
| `library_now_in` | %1$s is now in your library. | %1$s is now in your Library. | %1$s è ora nella tua libreria. | %1$s è ora nella tua Libreria. |
| `library_no_longer_in` | %1$s is no longer in your library. | %1$s is no longer in your Library. | %1$s non è più nella tua libreria. | %1$s non è più nella tua Libreria. |
| `link_failed` | Couldn’t open this link. | = | Non è stato possibile aprire il link. | Impossibile aprire il link. |
| `queue_back_elsewhere` | “%1$s” is back in the queue, but not where it was. | = | “%1$s” è di nuovo in coda, ma non dov’era. | «%1$s» è di nuovo in coda, ma non dov’era. |
| `log_out_question` | Log out? | Sign out? | Uscire? | = |
| `log_out_keeps` | Downloads and listening history stay. Pinned playlists, their order and Home’s recent plays are cleared. Your personal key and the watch are signed out too. | Downloads and listening history stay. Pins, playlist order and Home’s recent plays are cleared. Your personal key is disconnected and the watch signs out too. | I download e la cronologia restano. Si cancellano playlist fissate, ordine delle playlist e ultimi ascolti della Home. Escono anche la chiave personale e l’orologio. | I download e la cronologia restano. Si azzerano fissati, ordine delle playlist e ultimi ascolti della Home. Si scollega anche la chiave personale ed esce l’orologio. |
| `download_removal_watch` | Remove “%1$s” from the watch? To hear it there without the phone you’ll have to download it again. | = | Togliere “%1$s” dall’orologio? Per ascoltarla lì senza telefono servirà scaricarla di nuovo. | Togliere «%1$s» dall’orologio? Per ascoltare lì senza telefono servirà scaricare di nuovo. |
| `disconnect_key_keeps` | Saved albums, followed artists and imported plays may stop updating. Music keeps playing, and you can connect it again. | Recent plays will no longer be imported, and some details, like playlist descriptions, may disappear. Music keeps playing. You can reconnect the key anytime. | Album salvati, artisti seguiti e ascolti importati potrebbero non aggiornarsi più. La musica continua e puoi ricollegarla. | Non si importano più gli ascolti recenti e alcuni dettagli, come le descrizioni delle playlist, potrebbero sparire. La musica continua. Puoi ricollegare la chiave quando vuoi. |
| `onboarding_missing_body` | Fluidify needs it to play music. You can also sign in later, from Home. | = | Fluidify ne ha bisogno per far ascoltare la musica. Puoi accedere anche dopo, dalla Home. | Serve a Fluidify per riprodurre la musica. Puoi accedere anche dopo, dalla Home. |
| `download_clear_turns_off` | “%1$s” will be turned off too. | = | Si spegne anche “%1$s”. | Si spegne anche «%1$s». |
| `scope_library_read` | Liked songs and saved albums | Liked Songs and saved albums | Brani che ti piacciono e album salvati | = |
| `scope_library_modify` | Change liked songs and saved albums | Change Liked Songs and saved albums | Cambiare brani che ti piacciono e album salvati | = |
| `airpods_automations_what` | Lets Fluidify pause and resume music when you take your AirPods off or talk. | Lets Fluidify pause or turn down music when you take your AirPods off or talk. | Permette a Fluidify di fermare e far ripartire la musica quando togli le AirPods o parli. | Permette a Fluidify di fermare o abbassare la musica quando togli le AirPods o parli. |
| `repeat_state_off` | Off | = | Spento | No |
| `diagnostics_local_off` | Diagnostic collection is off. | = | La raccolta della diagnostica è disattivata. | La raccolta della diagnostica è spenta. |
| `diagnostics_local_empty_detail` | When collection is on, crash and performance reports appear here. | = | Quando la raccolta è attiva, qui compaiono i rapporti su arresti e rallentamenti. | Quando la raccolta è accesa, qui compaiono i rapporti su arresti e rallentamenti. |
| `component_diag_count` | %1$d report on this phone / %1$d reports on this phone | %1$d report on this device / %1$d reports on this device | %1$d rapporto sul telefono / %1$d rapporti sul telefono / %1$d rapporti sul telefono | %1$d rapporto sul dispositivo / %1$d rapporti sul dispositivo / %1$d rapporti sul dispositivo |
| `component_diag_device` | On this phone | On this device | Sul telefono | Su questo dispositivo |
| `component_diag_versions` | Your phone model and the versions of Android and Fluidify | Your device model and the versions of Android and Fluidify | Il modello del telefono e le versioni di Android e Fluidify | Il modello del dispositivo e le versioni di Android e Fluidify |
| `component_diag_clear` | Delete data | = | Cancella i dati | Elimina i dati |
| `component_diag_confirm` | Delete the reports on this phone? | Delete the reports on this device? | Cancellare i rapporti sul telefono? | Eliminare i rapporti su questo dispositivo? |
| `component_hot` | Your phone is hot | Your device is hot | Il telefono è caldo | Il dispositivo è caldo |
| `component_report_phone` | Phone | Device | Telefono | Dispositivo |
| `component_report_privacy` | The phone filtered personal data such as email addresses, phone numbers, keys and codes before creating the report. | The device filtered personal data such as email addresses, phone numbers, keys and codes before creating the report. | Il telefono ha filtrato i dati personali come indirizzi email, numeri di telefono, chiavi e codici prima di creare il rapporto. | Il dispositivo ha filtrato i dati personali come indirizzi email, numeri di telefono, chiavi e codici prima di creare il rapporto. |
| `feedback_screenshot_warning` | The screenshot may show your data: cover it with the marker before sending. | The screenshot may show your data: cover it before sharing. | Lo screenshot può mostrare dati tuoi: coprili col pennarello prima di mandarlo. | Lo screenshot può mostrare i tuoi dati: coprili prima di condividerlo. |
| `feedback_sends` | What is sent | What’s in the file | Cosa parte | Che cosa contiene il file |
| `feedback_sends_device` | The app and the phone | The app and the device | L’app e il telefono | L’app e il dispositivo |
| `feedback_app_section_detail` | The text is taken when you send, without personal data | Added when the file is made, without personal data | Il testo si prende quando mandi, senza dati personali | Aggiunto quando si crea il file, senza dati personali |
| `feedback_show_what_sends` | Show everything that is sent | Show everything in the file | Mostra tutto quello che parte | Mostra tutto il contenuto |
| `lab_unavailable` | Not available on this phone | Not available on this device | Non disponibile su questo telefono | Non disponibile su questo dispositivo |
| `soloist_lab_requirement_arm64` | Only on 64-bit ARM phones | Only on 64-bit ARM devices | Solo sui telefoni ARM a 64 bit | Solo sui dispositivi ARM a 64 bit |
| `rete_coda_file_davanti` | Not added: a file on your phone is playing, and a Spotify song can’t join its queue. Play the song to switch. | Not added: a file on your device is playing, and a Spotify song can’t join its queue. Play the song to switch. | Non aggiunto: sta suonando un file del telefono e un brano di Spotify non può entrare nella sua coda. Avvia il brano per cambiare. | Non aggiunto: sta suonando un file del dispositivo e un brano di Spotify non può entrare nella sua coda. Avvia il brano per cambiare. |
| `rete_coda_spotify_davanti` | Not added: Spotify is playing, and a file on your phone can’t join its queue. Play the file to switch. | Not added: Spotify is playing, and a file on your device can’t join its queue. Play the file to switch. | Non aggiunto: sta suonando Spotify e un file del telefono non può entrare nella sua coda. Avvia il file per cambiare. | Non aggiunto: sta suonando Spotify e un file del dispositivo non può entrare nella sua coda. Avvia il file per cambiare. |
| `jam_start_note` | Friends add songs in Spotify. Music plays on this phone. | Friends add songs in Spotify. Music plays on this device. | Gli amici aggiungono brani da Spotify. Suona questo telefono. | Gli amici aggiungono brani da Spotify. Suona questo dispositivo. |
| `jam_no_soloist` | A Jam needs Soloist running on this phone. | A Jam needs Soloist running on this device. | La Jam richiede Soloist attivo su questo telefono. | La Jam richiede Soloist attivo su questo dispositivo. |
| `soloist_lab_summary` | Play lossless audio if your Spotify plan includes it. Audio effects are off. | Lossless audio, if your Spotify plan includes it. No karaoke or crossfade. | Audio lossless se incluso nel piano Spotify. Effetti disattivati. | Audio lossless, se incluso nel tuo piano Spotify. Senza karaoke e dissolvenza. |
| `soloist_lab_warning` | You need a Spotify account and a personal key created on Spotify’s website. Spotify does not plan for Soloist, its Linux player, to run on phones. Updates may break it. It uses more data and battery. | You need a Spotify account and a Soloist key created on Spotify’s website. Spotify does not plan for Soloist, its Linux player, to run on this kind of device. Updates may break it. It uses more data and battery. | Servono un account Spotify e una chiave personale creata sul sito di Spotify. Spotify non prevede l’uso di Soloist per Linux sul telefono. Un aggiornamento può bloccarlo. Consuma più dati e batteria. | Servono un account Spotify e una chiave Soloist creata sul sito di Spotify. Spotify non prevede che Soloist per Linux funzioni su questo dispositivo. Un aggiornamento può impedirne l’uso. Consuma più dati e batteria. |
| `soloist_guide_key_kept` | Kept on this phone | Kept on this device | Resta su questo telefono | Resta su questo dispositivo |
| `soloist_guide_downloaded_days` | Downloaded and checked: build %1$s, works for %2$d more day. / Downloaded and checked: build %1$s, works for %2$d more days. | Downloaded and checked: version %1$s, works for %2$d more day. / Downloaded and checked: version %1$s, works for %2$d more days. | Scaricato e controllato: build %1$s, funziona ancora per %2$d giorno. / Scaricato e controllato: build %1$s, funziona ancora per %2$d giorni. | Scaricato e controllato: versione %1$s, funziona ancora %2$d giorno. / Scaricato e controllato: versione %1$s, funziona ancora %2$d giorni. |
| `soloist_guide_pair_wifi` | Same Wi-Fi | = | Stessa Wi-Fi | Stesso Wi-Fi |
| `soloist_guide_pair_choose` | Choose this phone | Choose this device | Scegli questo telefono | Scegli questo dispositivo |
| `soloist_guide_pairing` | Waiting for the PC. Select this phone in Spotify within 10 minutes. | Open Spotify on another device and choose this one within 10 minutes. | In attesa del PC. Hai 10 minuti per scegliere il telefono in Spotify. | Apri Spotify su un altro dispositivo e scegli questo entro 10 minuti. |
| `soloist_guide_pair_blocked` | Connect the phone from the Spotify app to finish. | Connect this device from the Spotify app to finish. | Collega il telefono dall’app Spotify per finire. | Collega questo dispositivo dall’app Spotify per finire. |
| `soloist_problem_not_starting` | Soloist did not start on this phone. Fluidify’s player plays meanwhile. | Soloist did not start on this device. Fluidify’s player plays meanwhile. | Soloist non parte su questo telefono. Intanto suona il player di Fluidify. | Soloist non parte su questo dispositivo. Intanto suona il player di Fluidify. |
| `soloist_problem_pairing_timed_out` | Nobody chose the phone in the Spotify app in time. | Nobody chose this device in the Spotify app in time. | Nessuno ha scelto il telefono nell’app Spotify in tempo. | Nessuno ha scelto questo dispositivo nell’app Spotify in tempo. |
| `soloist_retry` | Retry | Try again | Riprova | = |
| `soloist_page_summary` | Account, build, lossless and what plays now | Account, version and sound | Account, build, lossless e chi suona adesso | Account, versione e suono |
| `soloist_section_account` | Account and build | Account and version | Account e build | Account e versione |
| `soloist_build` | Build | Version | Build | Versione |
| `soloist_forget_message` | Soloist signs out on this phone. To use it again, connect it from the Spotify app. | Soloist signs out on this device. To use it again, connect it from the Spotify app. | Soloist esce dall’account su questo telefono. Per usarlo di nuovo, collegalo dall’app Spotify. | Soloist esce dall’account su questo dispositivo. Per usarlo di nuovo, collegalo dall’app Spotify. |
| `soloist_page_note` | The log omits the key, account name and full build IDs. | The log omits the key, account name and full version codes. | Il registro esclude la chiave, il nome dell’account e i codici completi delle build. | Il registro non include chiave, nome dell’account e i codici completi delle versioni. |
| `soloist_reason_unsupported` | Not available on this phone | Not available on this device | Non disponibile su questo telefono | Non disponibile su questo dispositivo |
| `soloist_reason_expired` | This Soloist build has expired; a new one is on its way | This Soloist version has expired; a new one is on its way | Questa build di Soloist è scaduta; ne arriva una nuova | Questa versione di Soloist è scaduta; ne arriva una nuova |
| `soloist_reason_local_file` | A file from the phone plays | A file from the device plays | Suona un file del telefono | Suona un file del dispositivo |
| `soloist_controls_reconnecting` | Reconnecting · controls unavailable | = | Riconnessione · comandi sospesi | Ricollegamento · comandi sospesi |
| `soloist_effects_off` | Speed, pitch, reverb, karaoke and crossfade return with Fluidify’s player. | Karaoke and crossfade are off while Soloist plays. | Velocità, tono, riverbero, karaoke e dissolvenza tornano attivi col player di Fluidify. | Con Soloist karaoke e dissolvenza sono spenti. |
| `soloist_licences_spotify` | Soloist itself is Spotify’s and is not in Fluidify: the phone downloads it from Spotify and uses it with your key. | Soloist itself is Spotify’s and is not in Fluidify: the device downloads it from Spotify and uses it with your key. | Soloist è di Spotify e non è dentro Fluidify: il telefono lo scarica da Spotify e lo usa con la tua chiave. | Soloist è di Spotify e non è dentro Fluidify: il dispositivo lo scarica da Spotify e lo usa con la tua chiave. |
| `wf_i06_queue_failed` | Couldn’t add these tracks to the queue. | Couldn’t add these songs to the queue. | Impossibile aggiungere questi brani alla coda. | = |
| `wf_i07_radio_failed` | Radio is unavailable. Try again from the player. Tap to dismiss. | = | Radio non disponibile. Riprova dal player. Tocca per chiudere. | Radio non disponibile. Riprova dal lettore. Tocca per chiudere. |
| `wf_i09_clear` | Clear search | = | Cancella ricerca | Svuota la ricerca |
| `wf_i09_close` | Close search | = | Chiudi ricerca | Chiudi la ricerca |
| `wf_i09_retry_download` | Retry missing downloads | Try missing downloads again | Riprova i download mancanti | = |
| `wf_i09_retry_pending` | %1$d failed · retry pending / %1$d failed · retry pending | %1$d failed · will try again / %1$d failed · will try again | %1$d non riuscito · riprova prevista / %1$d non riusciti · riprova prevista | = |
| `wf_i10_home_setup` | Connect Web API to see these suggestions. | Sign in to Spotify to see these suggestions. | Collega la Web API per queste proposte. | Accedi a Spotify per vedere queste proposte. |
| `wf_i10_web_api_title` | Web API | Personal key | Web API | Chiave personale |
| `wf_i10_web_api_explainer` | Optional access for artist pages and personal collections. Register an app in the Spotify dashboard and copy its Client ID here. | Optional: lets Fluidify import your recent plays and show playlist descriptions. Create an app on Spotify’s developer site and paste its Client ID here. | Accesso facoltativo per pagine artista e raccolte personali. Registra un’app nel dashboard Spotify e incolla qui il Client ID. | Facoltativo: permette di importare gli ascolti recenti e vedere le descrizioni delle playlist. Crea un’app sul sito per sviluppatori di Spotify e incolla qui il Client ID. |
| `wf_i10_open_dashboard` | Open Spotify dashboard | Open the developer site | Apri dashboard Spotify | Apri il sito per sviluppatori |
| `wf_i10_artist_requirement` | This artist page needs Web API access. Connect the same Spotify account here, then open the artist. | Sign in with Spotify to open this artist. | Questa pagina artista richiede la Web API. Collega qui lo stesso account Spotify, poi apri l’artista. | Accedi con Spotify per aprire questo artista. |
| `wf_i10_identity_mismatch` | A different Spotify account was authorized. Reconnect Web API with the account used for playback. | You authorized a different Spotify account. Reconnect your key with the account you listen with. | Hai autorizzato un altro account Spotify. Ricollega la Web API con l’account usato per ascoltare. | Hai autorizzato un altro account Spotify. Ricollega la chiave con l’account usato per ascoltare. |
| `wf_i10_identity_verify` | Reconnect Web API to verify it belongs to your playback account. | Reconnect your key to check it belongs to the account you listen with. | Ricollega la Web API per verificare che appartenga all’account con cui ascolti. | Ricollega la chiave per verificare che appartenga all’account con cui ascolti. |
| `wf_i10_identity_native` | Sign in to Spotify for playback first, then connect Web API with the same account. | Sign in to Spotify first, then connect your key with the same account. | Accedi prima a Spotify per ascoltare, poi collega la Web API con lo stesso account. | Accedi prima a Spotify, poi collega la chiave con lo stesso account. |
| `wf_i10_web_failed` | Web API could not connect. Check your account, Client ID and connection, then try again. | Couldn’t connect your key. Check the account, Client ID and connection, then try again. | Collegamento Web API non riuscito. Controlla account, Client ID e connessione, poi riprova. | Impossibile collegare la chiave. Controlla account, Client ID e connessione, poi riprova. |
| `wf_i10_web_offline` | Go online to connect Web API. | Go online to connect your key. | Torna online per collegare la Web API. | Torna online per collegare la chiave. |
| `wf_i13_retry_translation` | Retry translation | Try translation again | Riprova traduzione | = |
| `wf_i13_on` | On | = | Attiva | Sì |
| `wf_i13_off` | Off | = | Disattivata | No |
| `wf_i13_karaoke_off` | Turn karaoke off | = | Disattiva karaoke | Spegni karaoke |
| `wf_i13_screen_on_note` | While the fullscreen player is open and music is playing | = | Con il player a schermo intero aperto e la musica in riproduzione | Con il lettore a schermo intero aperto e la musica in riproduzione |
| `wf_i14_scope` | Listens kept on this phone, including Spotify imports. | Listens kept on this device, including Spotify imports. | Ascolti su questo telefono, inclusi gli importati da Spotify. | Ascolti su questo dispositivo, inclusi quelli importati da Spotify. |
| `wf_root_enqueue_album` | Add album to queue | = | Accoda album | Aggiungi l’album alla coda |
| `wf_root_queue_failed` | Could not add these songs. Try again. | Couldn’t add to the queue. Try again. | Impossibile accodare i brani. Riprova. | Impossibile aggiungere alla coda. Riprova. |

## Prima e dopo: orologio (38)

Il segno «=» vuol dire che in quella lingua non è cambiato.

| chiave | EN prima | EN dopo | IT prima | IT dopo |
|---|---|---|---|---|
| `like` | Add to Liked Songs | = | Aggiungi a Brani che ti piacciono | Aggiungi ai Brani che ti piacciono |
| `unlike` | Remove from Liked Songs | = | Rimuovi da Brani che ti piacciono | Togli dai Brani che ti piacciono |
| `phone_no_answer` | Your phone isn’t answering | Open Fluidify on your phone | Il telefono non risponde | Apri Fluidify sul telefono |
| `signature_mismatch` | Phone and watch builds don’t match | Uninstall and reinstall Fluidify | Le versioni di telefono e orologio non corrispondono | Disinstalla e reinstalla Fluidify |
| `repeat_one` | Repeat track | This song | Ripeti brano | Questo brano |
| `off` | Off | = | Disattivato | No |
| `on` | On | = | Attivo | Sì |
| `queue_empty` | Nothing queued | The queue is empty | Coda vuota | La coda è vuota |
| `couldnt_load` | Couldn’t ask the phone | Couldn’t load | Il telefono non ha risposto | Caricamento non riuscito |
| `sleep_at_track_end` | End of track | End of song | Fine del brano | = |
| `notifications_blocked` | Notifications are off for Fluidify | Notifications are off | Le notifiche di Fluidify sono disattivate | Notifiche spente |
| `phone_notifications_summary` | Show Fluidify’s phone notifications here too | Phone alerts here too | Mostra anche qui le notifiche di Fluidify del telefono | Anche qui gli avvisi del telefono |
| `mobile_data_summary` | Stream and download over the watch’s own connection | Uses your data plan | Ascolta e scarica con la connessione dell’orologio | Consuma il tuo piano dati |
| `speaker_allowed_summary` | Play here when no headphones are connected | Even without headphones | Suona qui quando non ci sono cuffie collegate | Anche senza cuffie |
| `watch_account_none` | Not yet: happens the first time it plays | Not yet: at first playback | Non ancora: avviene la prima volta che suona | Non ancora: al primo ascolto |
| `watch_downloads_empty` | Nothing yet: turn on "Keep on this watch" in a playlist | Nothing yet: turn on “Keep on this watch” in a playlist | Ancora niente: attiva "Tieni sull’orologio" in una playlist | Ancora niente: attiva «Tieni sull’orologio» in una playlist |
| `bluetooth_first_summary` | When the phone has the same file. Off: the watch’s Wi-Fi first | If the phone already has the song | Quando il telefono ha lo stesso file. Spento: prima il Wi-Fi dell’orologio | Se il telefono ha già il brano |
| `headphone_prompt_summary` | When headphones connect to the watch | When headphones connect | Quando colleghi delle cuffie all’orologio | Quando colleghi le cuffie |
| `developer_leave` | Turn off developer options | = | Disattiva opzioni sviluppatore | Spegni opzioni sviluppatore |
| `now_bar_auto` | When the watch doesn’t show the phone’s music | If phone music isn’t shown | Quando l’orologio non mostra la musica del telefono | Se la musica non compare già |
| `now_bar_always` | Always, next to the watch’s controls | Always | Sempre, accanto ai controlli dell’orologio | Sempre |
| `mirror_now_bar_summary` | Experiment: the phone keeps its notification and the watch shows its own | Test: the watch’s own notification | Esperimento: il telefono tiene la sua notifica e l’orologio mostra la propria | Prova: notifica propria dell’orologio |
| `error_unreachable` | The phone isn’t answering | Phone not reachable | Il telefono non risponde | Telefono non raggiungibile |
| `error_phone_unavailable` | Fluidify didn’t start on the phone | Open Fluidify on your phone | Fluidify non è partito sul telefono | Apri Fluidify sul telefono |
| `error_nothing_to_skip` | Nothing is playing to skip | = | Non sta suonando nulla da saltare | Nessun brano da saltare |
| `pinned` | Pinned | = | Fissata | Nei fissati |
| `add_to_playlist` | Add to playlist | Add to a playlist | Aggiungi a playlist | Aggiungi a una playlist |
| `pin_failed` | Could not change the pinned playlist | Couldn’t change your pins | Impossibile modificare la playlist fissata | Impossibile modificare i fissati |
| `update_retry_cached` | Installation failed. Tap to retry using the saved APK. | Install failed. Tap to try again | Installazione non riuscita. Tocca per riprovare con l’APK salvato. | Non installato. Tocca per riprovare |
| `audio_light_note` | Soft progress glow while the player is visible. | Soft glow on the progress bar | Avanzamento luminoso soffuso quando il lettore è visibile. | Luce soffusa sull’avanzamento |
| `update_waiting_playback` | Installs when playback stops | Installs when music stops | Si installa quando finisce la riproduzione | Si installa a musica ferma |
| `watch_downloads_legacy_note` | Older downloads have no known owner. Keep them stored, or assign them to the account signed in on this watch. | = | I vecchi download non hanno un proprietario noto. Puoi conservarli senza attribuirli o assegnarli all’account connesso su questo orologio. | I vecchi download non hanno un proprietario noto. Puoi conservarli senza attribuirli o assegnarli all’account collegato su questo orologio. |
| `watch_downloads_legacy_assign` | Assign older downloads... | Assign older downloads… | Assegna i vecchi download... | Assegna i vecchi download… |
| `orologio_drop_title` | Delete from this watch? | Delete from watch? | Cancellare dall’orologio? | Eliminare dall’orologio? |
| `orologio_drop_confirm` | Delete | = | Cancella | Elimina |
| `key_refused` | Spotify isn’t letting songs play right now. Try again in a few minutes. | Spotify is blocking songs. Try again soon. | Spotify al momento non permette di riprodurre i brani. Riprova tra qualche minuto. | Spotify blocca i brani. Riprova fra poco. |
| `key_refused_account` | Spotify doesn’t let this account play songs in apps like Fluidify. Another Premium account may work. | Spotify rejects this account here. Try another Premium. | Spotify non permette a questo account di riprodurre brani in app come Fluidify. Con un altro account Premium potrebbe funzionare. | Qui Spotify rifiuta l’account. Prova un altro Premium. |
| `wf_i15_phone_unavailable` | Phone unavailable | Phone not reachable | Telefono non disponibile | Telefono non raggiungibile |

## Testi tolti (in tutte le lingue)

**Telefono (112):** `airpods_call_permission`, `airpods_call_explanation`, `airpods_ui_host_observational`, `airpods_host_information`, `airpods_host_diagnostics`, `airpods_host_disconnect`, `airpods_host_label_only`, `airpods_stem_no_command`, `airpods_feature_complete_settings`, `airpods_feature_enable`, `airpods_feature_enable_summary`, `airpods_feature_automations_enable`, `airpods_feature_automations_summary`, `airpods_feature_resume`, `airpods_feature_setup`, `airpods_feature_select_device`, `airpods_feature_verification_needed`, `airpods_feature_applying`, `airpods_feature_not_confirmed`, `airpods_feature_retry`, `airpods_feature_manual_restart`, `airpods_feature_unknown`, `airpods_feature_historical`, `airpods_feature_charging`, `airpods_feature_preferred_mode`, `airpods_feature_disconnect_controls`, `airpods_feature_forget_summary`, `airpods_feature_permission_required`, `airpods_feature_local_controls`, `airpods_feature_remote_audio`, `airpods_feature_tracking_alternate`, `airpods_feature_tracking_compatibility`, `airpods_feature_protection_group`, `airpods_feature_advanced`, `airpods_ui_candidate`, `airpods_ui_pending`, `airpods_ui_not_confirmed`, `airpods_ui_observed`, `airpods_ui_excluded`, `airpods_ui_apply`, `airpods_ui_setup`, `airpods_ui_choose`, `airpods_ui_background_note`, `airpods_ui_quick_action`, `airpods_ui_rx_time`, `airpods_ui_historical`, `airpods_ui_hearing_excluded`, `airpods_ui_battery`, `airpods_ui_status`, `airpods_ui_eq_enabled`, `airpods_ui_battery_history`, `airpods_ui_age_unknown`, `airpods_ui_age_now`, `airpods_ui_age_minutes`, `airpods_ui_age_hours`, `airpods_ui_age_days`, `listening_stats_subtitle`, `listening_stats_under_minute`, `listening_stats_partial_detail`, `listening_stats_range`, `listening_stats_recording_detail`, `listening_stats_sources`, `listening_stats_sources_counts`, `listening_stats_loaded`, `listening_stats_page_title`, `listening_stats_period`, `artist_needs_app`, `add_friend_unsupported`, `needs_your_app`, `turn_on_search`, `web_api_explainer`, `onboarding_paste_done`, `update_needs_permission`, `update_failed`, `quality_restarts`, `playlist_name`, `effect_quality`, `effect_quality_high`, `effect_quality_high_note`, `effect_quality_light`, `effect_quality_light_note`, `glass_performance`, `glass_performance_note`, `glass_balanced`, `glass_balanced_note`, `glass_quality`, `glass_quality_note`, `glass_unsupported`, `glass_advanced`, `glass_vibrancy`, `glass_blur`, `glass_refraction_depth`, `glass_refraction_amount`, `glass_rim`, `glass_film`, `glass_dispersion`, `glass_dispersion_note`, `glass_depth`, `glass_depth_note`, `glass_where_bar`, `glass_where_mini_player`, `glass_reset`, `glass_indicator`, `widget_settings`, `crossfade_restarts`, `soloist_guide_downloading`, `soloist_activity_pairing`, `soloist_badge_bit_perfect`, `wf_i10_setup`, `wf_i14_library_detail`, `wf_root_queue_loading`, `wf_root_queue_empty`

**Orologio (10):** `browse`, `command_failed`, `playing_on`, `library_soon`, `swipe_hint_more`, `watch_face_icon`, `watch_face_icon_summary`, `glass_diagnostics_value`, `radio_on_phone`, `hide_controls`

