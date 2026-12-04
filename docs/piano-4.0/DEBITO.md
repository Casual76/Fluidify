# Fluidify 4.0: il debito tecnico (prove rosse e traduzioni vecchie)

Ramo `t3/fluidify-debito`, partito da `c8cb221d` (`t3/fluidify-4`), engine R24.
Niente pubblicazioni, niente dispositivi, `master` non toccato.

## In breve

- **Le 36 prove rosse della base sono verdi.** Nessuna richiedeva di cambiare il codice
  dell'app. La prova AirPods che cadeva a caso è sistemata.
- **Traduzioni**: 150 frasi aggiunte in ognuna delle sei lingue in cui mancavano.
  Corretti sei errori evidenti in frasi già presenti.
- **Un probabile difetto vero**, piccolo ma visibile: con AirPods e un file locale o un
  video, se si sposta il punto del brano mentre il volume è abbassato per una
  conversazione, il volume **resta basso** (sezione 4). Non corretto: decide
  l'orchestratore.
- Codice dell'app non toccato. Toccate solo le prove e i testi.

## 1. Le prove rosse

Le 36 prove erano rosse anche su engine 3.0.6. Tutte ora passano. O la prova era rimasta
indietro rispetto al codice, o non poteva funzionare nel suo ambiente (Robolectric, cioè
Android finto sul PC). Un solo caso, dentro la prova AirPods del player locale, mette in
luce un comportamento probabilmente sbagliato dell'app (sezione 4).

### Libreria e download (3): prove rimaste indietro

| Prova | Perché era rossa | Cosa ho fatto |
|---|---|---|
| `I08SpotifyLibraryTest.interruptedSecondPage…` | Simulava la lettura principale con un elenco vuoto. Un elenco vuoto è una libreria vuota e completa (lo dice un'altra prova), quindi le pagine di riserva non venivano mai lette. | La lettura principale ora fallisce davvero. |
| `DownloadOwnerRefreshTest` | Da `5417e31a` un aggiornamento della raccolta non cancella più l'elenco dei download falliti: lo fa solo «Riprova». | La prova verifica che l'errore resti dopo l'aggiornamento e sparisca con «Riprova». |
| `PlaylistWriteClientTest.receiptRevocation…` | Il client controlla il permesso tre volte (prima di connettersi, all'invio, alla risposta); la prova ne contava due. | Revoca al terzo controllo. Aggiunta una prova per il secondo: se il permesso cade mentre si connette, niente parte. |

### Player (5)

| Prova | Perché era rossa | Cosa ho fatto |
|---|---|---|
| `I04…pauseThenAConfirmedNewPlayDuringFade…` | La pausa annulla un caricamento non ancora confermato, quindi il nuovo play rimanda la coda con una seconda dissolvenza. La prova ne chiudeva una sola. | Chiude entrambe e verifica che parta un solo caricamento, quello nuovo. |
| `I05PlaybackPersistence…` (3 casi) | Per creare il collegamento a Spotify l'app guarda se si è fatto l'accesso, e per farlo apre il portachiavi di Android, che sul PC non esiste. | La prova usa un archivio vuoto in memoria normale: nessun accesso, niente da rinnovare. |
| `ExoResumeAuthorityRuntimeTest.manualIntent…` | Da `5417e31a` un comando manuale annulla la nostra ripresa, ma di per sé non il volume abbassato per la conversazione, che alla fine va rialzato. La prova, scritta e mai eseguita prima, pretendeva che non venisse mai rialzato. | Aggiornata: rialzato dopo un secondo play a ripresa confermata e dopo uno spostamento che non cambia traccia audio; non rialzato negli altri casi, compresi i due della sezione 4. (La regola di base è la stessa di `I02TransportVolumeCoordinatorTest`.) |

### Schermate Spotify (7): ambiente di prova

| Prova | Perché era rossa | Cosa ho fatto |
|---|---|---|
| `I09DownloadStatusUiTest` (4) | Una playlist senza copertina chiede il mosaico alla vera `SquareApplication`; la prova usava un'applicazione generica. | Usa `SquareApplication`. |
| `I10DiscoveryAccessUiTest.forYou…` (1) | Stessa causa. | Stessa cura, solo su quel caso. |
| `I09CollectionSearchUiTest` (2) | Il filtro «Download» è il quinto e su 400 dp resta fuori dallo schermo: il tocco non arrivava. | La prova scorre la riga prima di toccare. |

### Catture di schermata (18): il PNG non veniva scritto

`captureRoboImage` **non fa niente** se a Roborazzi non è stato chiesto di registrare
(`-Proborazzi.test.record=true`). Le prove che poi rileggevano il proprio PNG non trovavano
nessun file: non era un problema di percorso, di JDK o di risorse.

Nuovo aiuto `app/src/test/.../PixelCapture.kt`: `captureForPixels` scrive sempre, ma solo
sotto `build/` (rifiuta altri percorsi). **Nessuna immagine di riferimento è stata
rigenerata.**

| Prove | Cosa ho fatto |
|---|---|
| `FluidifyPageLayeringTest` (15) | Le catture (già sotto `build/`) usano `captureForPixels`. |
| `ListeningStatsScreenshots` (1) | La cattura scura, quella riletta, usa `captureForPixels`. |
| `AudioLightScreenshots` (2) | Confrontavano luce accesa e spenta rileggendo l'immagine di riferimento salvata nel repository, cioè un disegno vecchio. Ora disegnano entrambe al momento, sotto `build/`. |

### Account e orologio (3): prove rimaste indietro

| Prova | Perché era rossa | Cosa ho fatto |
|---|---|---|
| `AccountAccessTransitionsTest` (2) | Da `5417e31a`, ricontrollare lo stesso account non passa più per «disconnesso»: c'è un solo cambio, da locale a collegato. | Aggiornato l'ordine degli eventi atteso. |
| `I11WearRequestSessionTest.localLike…` (1) | La scrittura gira su un filo vero ma la scadenza era in tempo finto, che correva avanti e scadeva subito. | La prova usa il tempo vero. |

### Le corse

Tutte il 4 dicembre 2026, dalla coda condivisa, con `-Pfluidify.coreAbis=arm64-v8a`.

| Corsa | Esito | Cosa |
|---|---|---|
| `fy-debito-rossi` | PASS (420 s, dopo 778 s di coda) | 147 prove in 14 classi, 0 rosse: 35 delle 36 più le vicine. La quindicesima classe (`ExoResumeAuthorityRuntimeTest`) non è partita: nel filtro avevo scritto il pacchetto della cartella, che non è quello del file. |
| `fy-debito-tutto` | FAIL (979 s) | Tutte le prove di telefono e orologio, con le traduzioni già dentro: **telefono 2.378, 1 rossa** (`ExoResume…`); **orologio 201, 0 rosse**. |
| `fy-debito-exo` | FAIL voluto (62 s) | Solo `ExoResume…` con stampe di controllo temporanee, tre giri di tutti i 14 casi: stesso risultato ogni volta. |
| `fy-debito-exo2` | PASS (36 s) | `ExoResume…` aggiornata: 6 prove, 0 rosse. |

Dopo `fy-debito-exo2` non ho rifatto la corsa completa: l'unica cosa cambiata rispetto a
`fy-debito-tutto` è quel file di prova.

Non ho eseguito le prove di `:core`, `:wear-protocol` e `:soloist` (non toccati) né provato
niente su telefoni o orologi veri.

## 2. La prova AirPods che cadeva a caso

`AirPodsTileObservationTest.listeningSurvivesSilenceAsNotConfirmedWithoutLosingTheTile`
faceva scorrere 5 secondi di tempo finto senza aspettare che il comando fosse partito
(`DesiredStatus.SENT`). La scrittura avviene su un filo vero: con il PC carico arrivava
dopo, e la scadenza di 5 secondi veniva armata oltre il tempo già passato. Ora la prova
aspetta `SENT`, come la prova accanto. Il codice AirPods non è stato toccato.

## 3. Traduzioni

Prima di questo lavoro mancavano **138 frasi del telefono e 12 dell'orologio** in tedesco,
spagnolo, francese, hindi, portoghese e turco (l'italiano era già completo). Ora in nessuna
delle sette lingue manca una chiave: **150 frasi per lingua, 900 in tutto**, in 78 file
nuovi (13 per lingua, con lo stesso nome del file inglese).

| File inglese di origine | Frasi per lingua | Lingue |
|---|---|---|
| `app/.../airpods_strings.xml` | 22 | de, es, fr, hi, pt, tr |
| `app/.../product_ui_polish.xml` | 7 | de, es, fr, hi, pt, tr |
| `app/.../workflow_i03.xml` | 12 | de, es, fr, hi, pt, tr |
| `app/.../workflow_i06.xml` | 5 | de, es, fr, hi, pt, tr |
| `app/.../workflow_i07.xml` | 6 | de, es, fr, hi, pt, tr |
| `app/.../workflow_i08.xml` | 2 | de, es, fr, hi, pt, tr |
| `app/.../workflow_i09.xml` | 12 | de, es, fr, hi, pt, tr |
| `app/.../workflow_i10.xml` | 25 | de, es, fr, hi, pt, tr |
| `app/.../workflow_i11.xml` | 1 | de, es, fr, hi, pt, tr |
| `app/.../workflow_i13.xml` | 16 | de, es, fr, hi, pt, tr |
| `app/.../workflow_i14.xml` | 18 | de, es, fr, hi, pt, tr |
| `app/.../workflow_root.xml` | 12 | de, es, fr, hi, pt, tr |
| `wear/.../workflow_i15.xml` | 12 | de, es, fr, hi, pt, tr |
| **Totale** | **150** | |

`strings_soloist.xml` e `strings_diagnostics.xml` non sono stati toccati.

Tono: «tu» in tedesco, spagnolo e turco; forma di cortesia in francese e hindi; «você» in
portoghese brasiliano. Per i termini di AirPods e Spotify ho seguito le parole già usate
nelle altre schermate dell'app. Le traduzioni non sono state rilette da persone di
madrelingua e non sono state viste a schermo.

Controlli fatti: nessuna chiave mancante, stessi segnaposto (`%1$s`, `%1$d`, `%%`)
dell'inglese in tutte le lingue, nessun apostrofo senza protezione.

### Frasi già esistenti corrette (errori evidenti)

| Chiave | Lingua | Prima | Dopo |
|---|---|---|---|
| `wf_i06_connection_failed` | en | `Couldn?t connect…` | `Couldn’t connect…` |
| `wf_i06_queue_failed` | en | `Couldn?t add…` | `Couldn’t add…` |
| `wf_i08_download_reading` | en | `Reading the full collection?` | `Reading the full collection…` |
| `wf_i08_download_reading` | it | `Lettura della raccolta completa?` | `Lettura della raccolta completa…` |
| `wf_i10_login_timeout` | it | `L?accesso ? scaduto.` | `L’accesso è scaduto.` |
| `wf_i13_off` | it | `Disattiva` (sembra un comando) | `Disattivata` (è lo stato) |

Le prime cinque sono caratteri rovinati entrati con `5417e31a`: l'utente vedeva davvero
il punto di domanda.

### Incoerenze notate e lasciate come sono

Non sono errori evidenti, quindi le frasi restano invariate. Si possono uniformare in un
giro a parte.

- **Portoghese**: alcune decine di frasi sono in portoghese europeo («Definições», «ecrã»,
  «a carregar», «escutas guardadas»), soprattutto in `listening_stats.xml` e `strings.xml`.
  Le frasi nuove sono in portoghese brasiliano.
- **Francese**: poche frasi danno del «tu» (per esempio `add_failed_permission`,
  `widget_nothing_playing_hint`, `legacy_downloads_failed`).
- **Tedesco**: `page_account_summary` dà del «Lei» («Ihr Konto»).

## 4. Difetti veri trovati

### 4.1 Spostarsi nel brano lascia il volume basso (AirPods, file locali e video)

> **Corretto il 4/12** sul ramo `t3/fluidify-volume-airpods` (`249360ec`, prove `e5950dfd`), unito in `t3/fluidify-4` con il merge `89d27a2a`. Vedi [correzioni/VOLUME-AIRPODS.md](correzioni/VOLUME-AIRPODS.md). Da provare sul telefono.

- **Cosa vede chi ascolta**: parli, Fluidify abbassa il volume; mentre è basso sposti il
  punto del brano; quando smetti di parlare il volume **non torna su**. Bisogna rialzarlo a
  mano.
- **Dove**: `playback/PlaybackAirPodsMediaBridge.kt`. La «prova» che l'audio va agli
  AirPods contiene il numero della traccia audio (`AirPodsRouteEvidence.read`, righe
  80-97) e, quando cambia, il volume abbassato non è più considerato nostro (`read`, riga
  295). Il player di Android per file locali e video (Exo) butta via la traccia audio a
  ogni spostamento e ne crea una nuova (`playback/AirPodsExoOutput.kt`, `reset` e
  `trackCreated`, righe 72-81).
- **Misurato**: nella prova, dopo lo spostamento il numero passa da 2 a 3 e poi 4, il
  volume resta a 4 invece di tornare a 10. Uguale in tre giri.
- **Contrasto**: da `5417e31a` un comando manuale non dovrebbe togliere il volume.
- **Limiti di quello che so**: visto solo con l'audio simulato sul PC, non su un telefono.
  La prova provoca lo spostamento mentre Fluidify aveva messo in pausa e ripreso; dalla
  lettura del codice vale anche con il solo abbassamento, ma non l'ho misurato. Lo
  streaming Spotify usa un'altra uscita (`AudioOutput.kt`, `discardBuffered`), che svuota la
  traccia audio senza rifarla, quindi il suo numero non cambia: se lì il volume torni su
  dopo uno spostamento non l'ho verificato.
- **Perché non l'ho corretto**: la regola «rotta cambiata, non scrivo più niente» è una
  protezione voluta degli AirPods. Distinguere la traccia rifatta dal player stesso da un
  vero cambio di uscita non è una modifica piccola e sicura.

### 4.2 Secondo play premuto troppo presto (caso raro)

> **Corretto il 4/12** sul ramo `t3/fluidify-volume-airpods` (`249360ec`, prove `e5950dfd`), unito in `t3/fluidify-4` con il merge `89d27a2a`. Vedi [correzioni/VOLUME-AIRPODS.md](correzioni/VOLUME-AIRPODS.md). Da provare sul telefono.

Se si preme play mentre la ripresa automatica di Fluidify è partita ma l'audio non è ancora
ripartito davvero (una frazione di secondo), alla fine della conversazione il volume resta
basso. Stesso file: riga 293 (senza più una ripresa nostra in attesa, il player risulta «in
riproduzione» con la traccia ferma) e righe 86-87 (la prova della rotta viene annullata).
Poco probabile nell'uso reale.

### 4.3 Caratteri rovinati nei testi

Corretti (tabella nella sezione 3): sullo schermo compariva «Couldn?t» o «L?accesso ?
scaduto».

## 5. API deprecate dopo Media3 1.11

- `LocalPlayerFactory.kt` usa ancora `setAudioTrackProvider`. Il ponte AirPods e il lettore di file
  e video dipendono da come questo fornitore crea e ritrova l’AudioTrack. Il cambio al nuovo
  percorso di output va provato con AirPods, ripresa, salti e uscita audio prima di sostituirlo.
- Alcuni processori audio implementano ancora i metodi deprecati di `AudioProcessor`. La migrazione
  richiede prove su salti, fine coda, alleggerimento della voce, riverbero e cambio di formato.
- La sessione usa già il costruttore di `AcceptedResultBuilder` con il controller, le preferenze
  dei pulsanti multimediali, la callback di ripresa con `isForPlayback` e i comandi di volume con flag.
