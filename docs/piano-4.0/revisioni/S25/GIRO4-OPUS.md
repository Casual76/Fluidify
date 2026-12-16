# Revisione Opus 5.5 · Soloist e AirPods giro 4 e merge di prova (16/12, 16:1x)

Revisore indipendente in sola lettura. Commit: base `a4255852`, Soloist `b916e482`, AirPods `b6827bf3`, merge `t3/fluidify-prova-giro4` `5c8310ab`. Testo riportato dall'orchestratore.

## Verdetti

- **Soloist giro 4 (`b916e482`): da unire dopo i ritocchi.** R1, Opus N1, N3, N4 e Astra 1–6 sono chiusi nel codice e hanno prove. S2 però poggia su un'ipotesi che il finto Soloist conferma per costruzione. Due rischi concreti con il Soloist vero: i brani aggiunti restano nella coda di Soloist (problema 1), e una conferma della coda troppo rigida riporta tutto a librespot anche quando Soloist suona il brano giusto (problema 2).
- **AirPods giro 4 (`b6827bf3`): da unire.** Tutti i punti verificati nel codice, nessun difetto funzionale. Da vedere sul telefono: l'immagine e il riavvio.
- **Merge (`5c8310ab`): da unire dopo i ritocchi di Soloist.** L'unione è corretta e sulla carta compila, ma eredita i punti aperti di Soloist e non c'è ancora una corsa completa sul commit del merge.

## Punti

| Punto | Esito | Nota |
|---|---|---|
| **S2** lista interna in ordine | in parte | La variante ON manda la pagina col solo brano scelto (`SoloistMessages.kt:190-222`). Dopo il «playing» il player manda un `add_to_queue` per ogni brano successivo e conferma con `get_queue` (`SoloistPlayer.kt:246-283`). Provato solo con `FixtureSoloist`. Problemi 1–3 |
| **S2** finto Soloist | in parte | Riproduce l'`idle` con coda vuota (OFF). Il ×3 solo quando la pagina ha più di un brano (`FixtureSoloist.kt:28`), una regola inventata: con la pagina di un brano restituisce `[X]`, cioè proprio l'ipotesi da verificare. Non modella la coda utente che sopravvive a un nuovo Play, il campo `source` (sempre `"queue"`) e la latenza delle aggiunte |
| **S2** mini player dopo un rifiuto | risolto nel codice | Durante l'attesa gli eventi `idle`, vuoti o di altri brani non cancellano la voce scelta (`SoloistPlayer.kt:321-330`). Dopo 8 s `returnFromFailedPlay` torna a librespot con `restore` e blocca lo stesso comando. Con la musica su un altro dispositivo resta su Soloist (voluto) |
| **R1.1** Soloist acceso prima | in parte | Avviato appena l'account è riconciliato (`Soloist.accountReady`), con qualità lossless, rete e idoneità; una volta per istanza del servizio, spento dopo 60 s senza Play. Con altre qualità, o un Play dopo il minuto, il ritardo resta |
| **R1.2** librespot fermo o muto, con riga di registro | risolto | Con Soloist padrone dell'uscita e `KEEP_SOUNDING` spento, `playback_armed()` è falso e il sink scarta il PCM (`engine.rs:225`); pausa al decoder locale; registro `R1 Soloist owns output…` (`:153`) e `R1 Soloist fade complete…` in Kotlin |
| **R1.3** pausa al primo Play dopo un aggiornamento | in parte | Causa plausibile e riprodotta in Rust (la generazione revoca Adopt, Activate e Play); `canHandOverQueue` aspetta il Play confermato da librespot. Non riprodotto sul telefono |
| A · immagine tagliata | risolto sulla carta | Margine pari al velo meno 80 dp, misurato con Robolectric; compositore Samsung da vedere |
| A · avviso «una sola app di controllo» | risolto | La riga «Accesso Bluetooth» apre sempre l'avviso; la richiesta diretta è tolta da `platform()` e la mini-schermata rapida non la usa |
| A · pillola dopo il riavvio | motivato | Lasciata così di proposito |
| Opus N1 = Astra 4 | risolto | `keepSounding(false)` sincrono in `transportIntent` più `cancelSoloistHandover()`; in Rust `local_playback()?` prima di `leaving()` (`engine.rs:3246`, `:3261`) |
| Opus N2 | risolto | `accessNoticeDismissed` per la vita del processo (vedi problema 10) |
| Opus N3 | risolto | `blockedAt` solo con una posizione nota; decade se in pausa arriva un seek da un altro controller |
| Opus N4 = Astra 7 | risolto | Risoluzione dell'URI in una coda privata (`for_replacement`); permesso ricontrollato prima di toccare contesto e opzioni; nessun `notify()` dopo una revoca; ordine delle mutazioni uguale al vecchio |
| Opus N5 | risolto | `TextOverflow.Ellipsis` |
| Opus N6 | motivato | Schema 5; per tornare a `e9604857` si cancellano i dati |
| Opus N7 = Astra 12 | risolto | `CopyOnWriteArrayList` nelle prove |
| Astra 1 | risolto | La riconnessione non tocca più trasporto e focus (effetto collaterale: problema 9) |
| Astra 2 | risolto | `get_state` a ogni GAIN e canale nuovo, revisione maggiore del pavimento; `track_changed` azzera lo stato |
| Astra 3 | in parte | `interruptedTrialEcho` c'è; manca la prova con un trasferimento da PC (dichiarato) |
| Astra 5 | risolto | `sentAt` più conferma sul canale nuovo |
| Astra 6 | risolto, con effetto collaterale | Problema 4 |
| Astra 8 | risolto | Evento legato al canale fino alla chiusura, poi profilo ricontrollato |
| Astra 9 | risolto | L'indirizzo dell'evento A2DP vale solo come veto (`eventDevice != pair`); `PairAddress` normalizza le maiuscole |
| Astra 10 | risolto | La pagina aspetta `RESUMED` nel proprio scope e ricontrolla il permesso |
| Astra 11 | risolto | `EXTRA_ARTIST_MEDIA_ID`; il `mediaId` è l'URI sia in `toQueueItem` sia in `LibrespotPlayer` |
| Titolo hindi | aperto | Fuori da questo giro |

## Problemi

| N. | Gravità | File:riga (ramo Soloist) | Difetto | Scenario concreto | Correzione proposta |
|---|---|---|---|---|---|
| 1 | **alta** | `SoloistPlayer.kt:246-283`; `FixtureSoloist.kt:22-31` | I brani aggiunti con `add_to_queue` vanno nella coda utente di Soloist, che molto probabilmente un nuovo Play di Spotify non svuota. Nessuno li toglie; il finto Soloist azzera la coda a ogni Play | (a) Brano 21 di 30, poi Indietro: nuovo Play del 20, coda `[22..30, 21..30]`, «queue mismatch», dopo 8 s tutto torna a librespot. (b) Un altro brano della stessa ricerca: idem. (c) Dopo la ricerca si apre il Daily Mix: dopo il primo brano Soloist suona i brani rimasti della ricerca, che `SoloistQueue` non trova nella lista | A ogni nuovo Play togliere le voci aggiunte da Fluidify (uid presi da `get_queue`, `remove` di `set_queue` che `sender.edit` sa già fare). Meglio un solo `set_queue` Connect coi brani successivi. Il finto Soloist deve conservare la coda utente fra due Play; prove per Indietro, secondo Play e playlist dopo una ricerca |
| 2 | **alta** | `SoloistPlayer.kt:226-243`, `:276-283` | La conferma vuole i brani della lista in testa alla coda e dopo solo voci `autoplay`, entro 8 s dall'intento. Un «queue mismatch» restituisce tutto a librespot anche se Soloist suona il brano giusto | Soloist tiene ancora le copie del brano (il ×3, `source: "context"`) dopo la coda; oppure 49 aggiunte, il Play Connect e il buffering superano gli 8 s. Risultato: qualche secondo di FLAC, poi librespot (OGG) | Timer da `issued`; scadenza propria per la coda, proporzionale alla lista; accettare voci non nostre dopo la coda; su un mismatch col brano giusto in riproduzione registrare e riparare, senza restituire |
| 3 | media | `SoloistPlayer.kt:321-330`, `:230-241` | Filtro e controllo di 8 s valgono per **ogni** Play, anche album, playlist vere e Play in pausa: per 8 s si scarta ogni stato di un brano diverso, poi «no start» porta a librespot | Brano non disponibile con Soloist che passa al successivo; rete lenta con «buffering» oltre 8 s; seek in pausa o ripristino (`initially_paused`) a cui Soloist risponde `idle` | Per i contesti veri accettare qualunque brano del contesto e lo stato «buffering»; limitare il controllo alle liste interne o allungarlo; per i Play in pausa non restituire |
| 4 | media | `SoloistPlayer.kt:566-590`, `:620-646`, `:707` | Il Play manuale con un punto salvato passa per le condizioni della ripresa automatica (Soloist attivo, stesso brano, nessun altro dispositivo); se una manca, `abandonResume()` e il Play non fa nulla. Seek e Play una sola volta per canale; fuori da ±1,5 s il PCM resta chiuso fino a 60 s col tasto su Pausa | Pausa lunga, poi Soloist non più attivo o riavviato (`idle`): il primo Play viene ignorato. Seek non applicato: fino a 60 s di silenzio con il lettore «in riproduzione» | Per il Play manuale, se le condizioni mancano, mandare il Play diretto; dopo 2–3 s di «playing» fuori tolleranza aprire comunque il PCM o ripetere il seek una volta |
| 5 | bassa | `SoloistPlayer.kt:138` | `request.uris[request.index]` senza controllo (mentre `connectPlay` limita l'indice) | Indice fuori intervallo: eccezione sul main thread dentro `send()` | `getOrNull`, niente controllo quando manca |
| 6 | bassa | `SoloistPlayer.kt:139-140` (con `orderedRepeat`) | Con Ripeti tutto su una lista interna il contesto è un solo brano | Finita la coda, Soloist ripete quel brano (o passa all'Autoplay) invece di ricominciare la lista | Con Ripeti tutto rimandare il Play dall'inizio a fine coda, o lasciare quel caso a librespot |
| 7 | bassa (da misurare) | `SoloistLink.kt:258-275`, `:563-586` | Riscaldamento solo con lossless, una volta per istanza del servizio, spento dopo 60 s | Ogni nuova creazione del servizio senza Play costa un avvio completo di Soloist più 60 s acceso; un Play dopo il minuto rivede il ritardo di R1 | Misurare batteria e dati sull'S25, poi decidere la durata; eventualmente riaccendere all'apertura del lettore |
| 8 | bassa | `engine.rs:149-154`; `SoloistLink.kt:510-514` | `set_keep_sounding(false)` mette in pausa il decoder di librespot ogni volta che Soloist possiede l'uscita, anche da `onSoloistLeft()`, che spegne `KEEP_SOUNDING` prima di `SOLOIST_OWNS`: proprio quando librespot sta per riprendere | Oggi la pausa entra in coda prima del carico del ripristino, quindi è innocua; ma l'evento Paused passa da Spirc e può produrre un `notify()` | In `onSoloistLeft` spegnere prima `soloistOwns`, o saltare la pausa all'uscita |
| 9 | bassa | `SoloistPlayer.kt:178-186` | Trasporto richiesto e focus restano anche se alla caduta del canale nulla era ancora udibile | Soloist si riavvia (~17 s) subito dopo un Play non ancora partito: silenzio, tasto su Pausa, un podcast di un'altra app resta fermo | Se Soloist non ha scritto PCM dall'ultimo Play, tornare al vecchio `followFocus()` |
| 10 | bassa (prodotto) | `AirPodsHostComposition.kt:316-322` | L'avviso automatico torna a ogni avvio a freddo per chiunque non l'abbia accettato; basta `FEATURE_BLUETOOTH`, quindi vale anche per chi non ha AirPods | In release, chi non ha AirPods e preme Annulla lo rivede a ogni avvio | Mostrarlo solo con un dispositivo audio Apple abbinato, oppure ricordare su disco il secondo Annulla |

## Merge

`LibrespotPlayer.kt` è l'unione esatta dei due lati: hunk disgiunti (391-421 da Soloist, 2956 da AirPods), `engineQueueStale` già nella base. Ogni altro file è identico al proprio lato; in più c'è solo `STATO.md`. Risorse cambiate solo in `soloistProbe`, niente doppioni. Nessuna dichiarazione in conflitto (`togglePlay`, `FixtureSoloist` una volta sola; `EXTRA_ARTIST_MEDIA_ID` in `:core`). Nessuna firma cambiata è usata dall'altro lato (`discover(eventDevice=…)` solo AirPods, `handle_load -> Result<bool>` solo Rust). Gli extra nuovi dei crediti non rompono `SoloistPlayer`, perché lì il `mediaId` è l'URI.

## Cosa guardare nella prossima prova sull'S25

1. **S2 base:** ricerca con 30 brani, brano 21. Nel registro `S2 Play ON index=20 size=30`, il tempo fra il Play e `S2 queue confirmed`, e i valori di `source` in `get_queue` dopo i nove brani (c'è ancora una copia del brano con `context`?).
2. **Lista lunga:** brano 1 di 50 (49 aggiunte). Se compare `S2 queue mismatch` o `S2 Soloist did not confirm…` mentre Soloist suonava il brano giusto, è il problema 2.
3. **Coda che resta (problema 1):** dopo la prova 1, nell'ordine Indietro, un altro brano della stessa ricerca, poi il Daily Mix. Sul PC, in «In coda», controllare se i brani aggiunti prima sono ancora lì, e cosa suona dopo il primo brano del Daily Mix.
4. **Ripeti tutto e brani particolari:** Ripeti tutto su una lista interna (cosa suona dopo l'ultimo); seek a lista in pausa e 10 s di attesa (non deve passare a librespot).
5. **R1 all'apertura:** con lossless, orari di `R1 Soloist start, warmup=true` e `R1 Soloist ready=true`; un Play entro 60 s va dritto a Soloist; senza Play `R1 Soloist idle after warmup, stopping` dopo un minuto, senza riavvii periodici; batteria per uid di un'apertura senza Play; con una qualità diversa da lossless non parte nulla.
6. **R1 al passaggio:** `R1 Soloist owns output: librespot PCM muted, local pause queued=true`, nessuna eco in cuffia, nessuna pausa che compare sul PC.
7. **Pausa e Play manuali (problema 4):** dopo 30 s e dopo 10 minuti di pausa il primo Play suona, alla posizione giusta, senza silenzio col tasto su Pausa.
8. **Avanti e Indietro** nei primi secondi della prova di Soloist (Opus N1).
9. **AirPods:** immagine intera anche col carattere al 130%; avviso prima della finestra di Android, dall'introduzione e da Diagnostica; dopo Annulla non torna al rientro, solo al riavvio a freddo; riconnessione lenta e un altoparlante B collegato.
10. **Crediti:** due brani consecutivi dello stesso artista nel mini player, con librespot e con Soloist.
