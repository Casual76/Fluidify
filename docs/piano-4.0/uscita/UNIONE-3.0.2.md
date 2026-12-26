# Fluidify 3.0.2 · Come si uniscono i nove rami

Note lasciate da chi ha scritto e riletto (26 dicembre 2026). La base è la punta della 3.0.1. Tutti i rami sono su `origin`, scritti e letti, **mai compilati**.

| Ramo `t3/fluidify-302-…` | Punta | Stato |
|---|---|---|
| `orologio-brani` | `02a61373` | chiuso |
| `in-attesa` | `7591b84e` | chiuso |
| `rientro` | `d022fe96` | chiuso |
| `preferiti-pulizia` (contiene `indice-download`) | `2bd20e93` | chiuso |
| `riproduzione` | `7f11c7ec` | chiuso |
| `playlist-giuste` | `aa0b3ad1` | chiuso |
| `coda-jam` (contiene `cuori-casse`) | `21ba34d1` | chiuso |
| `uso-quotidiano` | `6da7c81e` | chiuso |
| `fuori-schermata` | `611516c0e` | chiuso |

## Conflitti e punti da tenere insieme

- **`in-attesa` con `playlist-giuste`, `LocalControls.addToPlaylist`:** da `in-attesa` `val asked = tenure`, `engineReady(asked)` e `change(asked) { … }`; da `playlist-giuste` il messaggio `"unsent: the engine did not start"` e la scelta fra `PLAYLIST` e `PLAYLIST_UNCONFIRMED`.
- **`in-attesa` con `riproduzione`, costruttore di `LocalControls` e chiamata in `WearApp`:** tenere tutti e quattro i parametri, `held`, `owner`, `songEnds`, `heldByACall`.
- **`in-attesa` con `riproduzione`, `moveToWatch`:** Git unisce senza dire niente ma **non compila**: la funzione restituisce un `Boolean`, il `return` dopo `phoneIsAnothers` diventa `return false`.
- **`preferiti-pulizia` con `rientro`, `AppNotices.sayOnReturn`:** tenere sia `awaitReturn()` sia `stillCurrent`.
- **`playlist-giuste`:** toglie il freno della 3.0.1 (rilettura dal gateway, `inFull`, memoria degli elenchi vecchi, testo sugli elementi nascosti). Creare, rinominare e togliere playlist usano `onlyFor(access)` di `in-attesa`.
- **`uso-quotidiano` con `fuori-schermata`, `MainActivity`:** nella richiesta a voce tenere `awaitOnline` dentro `submit(..., onFinished = { played(request, it) })`, con `playWaiting = request` subito prima.
- **`uso-quotidiano` con `riproduzione`, `ActivePlayback.playContext` (conflitto):** tenere da `riproduzione` `listening?.cancel()` e `if (moveToWatch(standalone().router.bestNow(), handoff = false))`, passando `startCopy` a tutte e due le chiamate. Con la sola versione di `uso-quotidiano` tornano due difetti: musica dall'altoparlante e cuffie non viste. In `LocalControls` tenere `picks` (anche in `setPlaying(false)`) e `givenUp` accanto a `songEnds` e `heldByACall`, con `tenure` volatile e le protezioni dell'account.
- **`coda-jam` con `playlist-giuste`, `MainViewModel.loadContextInto`:** tenere tutto il blocco di `coda-jam` e aggiungere `?.copy(addedAt = null)` dopo `trackOf(row.uri)`. In `PhoneWearBridge.kt` resta un `import kotlinx.coroutines.async` doppio: toglierne uno.
- **`coda-jam` con `riproduzione` e `fuori-schermata`:** `LibrespotPlayer`, `MediaBrowseTree`; i salti dal widget verso le casse possono usare l'esito vero di `coda-jam`.

- **`fuori-schermata` con `preferiti-pulizia`, `MainViewModel` vicino a `requestOnWatch`:** tenere sia l'avviso `watch_songs_sign_in_again` sia `launchDownloadChange`.

## Da aggiungere all'unione

- `WatchDownloadFiles.kt:128`: `val here = list.tracks.filter(::hasImpl)`, con la prova (brano ritirato da Spotify che un'altra raccolta contiene).

- `I08CollectionWriteLease.kt`: aggiungere brani a una playlist controlla ancora l'account nel vecchio modo, prima di prendere il motore. Stessa strada di `onlyFor(access)`, con la prova.

## Dopo l'unione

1. Una lettura dell'unione, soprattutto `MainViewModel`, `LocalControls`, `WearApp`, `MediaBrowseTree`, `engine.rs`. **Da guardare apposta:** `06afb2d72` e `7c23620e3` di `fuori-schermata` (Play e Pausa durante una ricerca vocale, titolo preparato con la musica su una cassa), letti solo dall'orchestratore, insieme alla fila dei comandi di `coda-jam` e a `LibrespotPlayer` di `riproduzione`.
2. La libreria nativa va ricompilata: cambiano Rust e librespot in casa in `playlist-giuste`, `riproduzione`, `coda-jam`, `rientro`, `in-attesa`, `preferiti-pulizia`. `sha2` è una dipendenza nuova con una riga a mano nel `Cargo.lock`.
3. Una sola serie sulla VM, dopo l'uscita della 3.0.1. Poi le [prove sui dispositivi](PROVE-3.0.2.md).
