# Note di versione · bozza del 24/12/2026

**Fluidify 3.0**, scelto da Alessio il 24/12: `versionName` `3.0.0`, `versionCode` `40` (basta che sia più alto di 31, quello delle ultime beta e delle build private). Nel codice si scrive con l'aggancio della R39.4.

Da rileggere prima dell'uscita: la parte «Se aggiorni», quando arriva il controllo dalla 2.0.1 e dalla beta; tutto il resto, dopo le prove dal vivo. Le funzioni citate sono nell'app di oggi. Niente numeri o promesse che non abbiamo misurato.

## Testo per Pampa Store e per l'app (italiano)

> Fluidify 3.0: tutta nuova, dal vetro alla musica.
>
> **Nuovo aspetto.** Il vetro è quello del Fluid Engine 4. Home, Cerca, Libreria, playlist, artisti e Impostazioni hanno le stesse righe, gli stessi titoli e gli stessi colori. Il lettore prende la luce della copertina.
>
> **Fuori casa.** Se la rete manca, Home, Libreria e playlist già viste restano al loro posto. La musica aspetta e riprende da sola, oppure continua dal brano scaricato.
>
> **AirPods.** Si collegano da sole. Batteria, modalità di ascolto, pausa quando le togli e volume che si abbassa mentre parli.
>
> **La tua musica.** Cronologia e statistiche di ascolto, Wrapped, pagina artista completa, data di uscita degli album, menu su ogni brano, album interi in coda o in una playlist, «Annulla» quando togli qualcosa.
>
> **Lossless, sperimentale.** Con Soloist, il lettore di Spotify, puoi ascoltare in lossless se il tuo piano lo comprende, e usare Jam, DJ e Smart Shuffle. È spento: si accende nelle Funzioni sperimentali.
>
> **Orologio.** Lettore, coda e download rivisti, e l'app funziona meglio anche lontano dal telefono.
>
> Serve Spotify Premium. Fluidify non è un'app di Spotify. Nasce da Square di Lelonio: grazie.

## English

> Fluidify 3.0: new all over, from the glass to the music.
>
> **A new look.** The glass is Fluid Engine 4's. Home, Search, Library, playlists, artists and Settings share the same rows, titles and colours. The player takes its light from the cover.
>
> **Away from home.** When the network goes, Home, your Library and the playlists you have already seen stay where they are. Music waits and starts again by itself, or carries on from the downloaded song.
>
> **AirPods.** They connect by themselves. Battery, listening modes, pause when you take one out, and volume that drops while you talk.
>
> **Your music.** Listening history and stats, Wrapped, full artist pages, album release dates, a menu on every song, whole albums to the queue or to a playlist, and Undo when you remove something.
>
> **Lossless, experimental.** With Soloist, Spotify's own player, you can listen in lossless if your plan includes it, and use Jam, DJ and Smart Shuffle. It is off: turn it on in Experimental features.
>
> **Watch.** Player, queue and downloads reworked, and the app does better away from the phone.
>
> Spotify Premium is required. Fluidify is not a Spotify app. It comes from Lelonio's Square: thank you.

## Se aggiorni

_Da completare con l'esito del controllo in corso (`AGGIORNAMENTO-201.md`)._

- **Dalla 2.0.1:** …
- **Dalla beta 2.1.0:** …

## Da dire in chiaro, nella pagina della release

- Soloist scarica da Spotify il suo programma e lo rinnova circa ogni 90 giorni. Fluidify controlla che arrivi dal server di Spotify, ma non ha un elenco di versioni approvate (scelta di Alessio, 5/12; rischio accettato e da scrivere).
- Solo telefoni a 64 bit per Soloist. Senza Soloist l'app funziona come prima.
- La build con Soloist contiene il lettore di codici QR di Google, per la Jam.

## Che cosa deve accompagnare la release su GitHub

1. APK del telefono e dell'orologio, stessa versione, firmati con la chiave di rilascio.
2. `fluidify-soloist-runtime-sources-glibc-2.41-12-deb13u5-gcc-14-14.2.0-19.tar` (117 MB): i sorgenti di glibc e GCC. L'app dice che si trovano nella pagina delle release (`SoloistSources.kt`).
3. SHA-256 di ogni file.
4. `manifest.json` su `master`: solo il giorno dell'uscita, col sì scritto di Alessio e il VIA dell'engine.
