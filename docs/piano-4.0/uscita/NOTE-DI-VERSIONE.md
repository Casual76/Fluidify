# Note di versione · bozza del 24/12/2026

**Fluidify 3.0**, scelto da Alessio il 24/12: `versionName` `3.0.0`, `versionCode` `40` (basta che sia più alto di 31, quello delle ultime beta e delle build private). Nel codice si scrive con l'aggancio della R39.4.

Da rileggere prima dell'uscita, dopo le prove dal vivo. Le funzioni citate sono nell'app di oggi. Niente numeri o promesse che non abbiamo misurato.

## Testo per Pampa Store e per l'app (italiano)

> Fluidify 3.0: tutta nuova, dal vetro alla musica.
>
> **Nuovo aspetto.** Il vetro è quello del Fluid Engine 4. Home, Cerca, Libreria, playlist, artisti e Impostazioni hanno le stesse righe, gli stessi titoli e gli stessi colori. Il lettore è ridisegnato.
>
> **Fuori casa.** Se la rete manca, Home, Libreria e playlist già viste restano al loro posto. La musica aspetta e riprende da sola, oppure continua dal brano scaricato. E una rete che cade a metà non fa più sparire i brani scaricati.
>
> **AirPods.** Si collegano da sole. Batteria, modalità di ascolto, pausa quando le togli e volume che si abbassa mentre parli.
>
> **La tua musica.** Cronologia e statistiche di ascolto, Wrapped, pagina artista completa, data di uscita degli album, menu su ogni brano, album interi in coda o in una playlist, «Annulla» quando togli qualcosa.
>
> **Lossless, sperimentale.** Con Soloist, il lettore di Spotify, puoi ascoltare in lossless se il tuo piano lo comprende, e usare Jam, DJ e Smart Shuffle. È spento: si accende nelle Funzioni sperimentali.
>
> **Orologio.** L'app per l'orologio si aggiorna più avanti, e intanto continua a comandare il telefono.
>
> Serve Spotify Premium. Fluidify non è un'app di Spotify. Nasce da Square di Lelonio: grazie.

## English

> Fluidify 3.0: new all over, from the glass to the music.
>
> **A new look.** The glass is Fluid Engine 4's. Home, Search, Library, playlists, artists and Settings share the same rows, titles and colours. The player is redrawn.
>
> **Away from home.** When the network goes, Home, your Library and the playlists you have already seen stay where they are. Music waits and starts again by itself, or carries on from the downloaded song. And a network that drops half way no longer takes downloaded songs away.
>
> **AirPods.** They connect by themselves. Battery, listening modes, pause when you take one out, and volume that drops while you talk.
>
> **Your music.** Listening history and stats, Wrapped, full artist pages, album release dates, a menu on every song, whole albums to the queue or to a playlist, and Undo when you remove something.
>
> **Lossless, experimental.** With Soloist, Spotify's own player, you can listen in lossless if your plan includes it, and use Jam, DJ and Smart Shuffle. It is off: turn it on in Experimental features.
>
> **Watch.** The watch app is updated later, and goes on controlling the phone meanwhile.
>
> Spotify Premium is required. Fluidify is not a Spotify app. It comes from Lelonio's Square: thank you.

## Se aggiorni

Valgono solo quando i rimedi di [AGGIORNAMENTO-201.md](AGGIORNAMENTO-201.md) sono dentro e provati su un dispositivo.

> **Se hai la 2.0.1.** Aggiorna dall'app o da Pampa Store. Resti dentro con il tuo account e ritrovi la musica scaricata, anche senza rete, insieme alla coda, al punto del brano, alle playlist fissate e alle tue impostazioni. La guida iniziale non ricompare. Cambiano poche cose: gli ascolti recenti ripartono da zero, l'ordine dei brani ora si sceglie playlist per playlist, e del vetro resta solo quanto lo volevi trasparente. Se usi le AirPods, le colleghi quando vuoi da Impostazioni; se non le hai, non vedi niente di nuovo. L'app per l'orologio si aggiorna più avanti, e intanto continua a comandare il telefono; i suoi aggiornamenti automatici ora si scelgono dal telefono, in Impostazioni.

> **Se hai la beta.** La 3.0 ti arriva come una beta qualunque, anche se segui il canale Beta. Resti dentro e ritrovi musica, cronologia, ricerche, coda e AirPods. Se la beta ti aveva creato due copie della stessa playlist scaricata, tornano una sola. Se non avevi mai risposto alla domanda sui vecchi download, i Brani che ti piacciono scaricati con la 2.0.1 li trovi in una raccolta a parte. L'ordine dei brani va scelto di nuovo, playlist per playlist. Se hai le AirPods, all'apertura può comparire un avviso: «Controlla le AirPods da una sola app alla volta». Tocca Continua.

**Da dire anche:** per tornare alla 2.0.1 bisogna disinstallare, e si perdono i brani scaricati e le impostazioni.

## Per l'orologio, il giorno in cui esce

> Lettore, coda e download rivisti, e l'app funziona meglio anche lontano dal telefono. La musica che avevi scaricato sull'orologio resta al suo posto.

> Player, queue and downloads reworked, and the app does better away from the phone. The music you had downloaded on the watch stays where it is.

## Da dire in chiaro, nella pagina della release

- **Problema noto (3.0.1):** con l'app dell'orologio 2.0.1, se attivi «Tieni sull'orologio» per un album o una playlist lunga direttamente dal polso, la musica può arrivare solo di notte, in carica. Per averla subito spegni e riaccendi l'interruttore. *With the 2.0.1 watch app, turning on "Keep on this watch" for an album or a long playlist from the watch itself may only download it overnight, on the charger. To get it right away, turn the switch off and on again.*
- Soloist scarica da Spotify il suo programma e lo rinnova circa ogni 90 giorni. Fluidify controlla che arrivi dal server di Spotify, ma non ha un elenco di versioni approvate (scelta di Alessio, 5/12; rischio accettato e da scrivere).
- Solo telefoni a 64 bit per Soloist. Senza Soloist l'app funziona come prima.

## Che cosa deve accompagnare la release su GitHub

1. APK del telefono e dell'orologio, stessa versione, firmati con la chiave di rilascio.
2. `fluidify-soloist-runtime-sources-glibc-2.41-12-deb13u5-gcc-14-14.2.0-19.tar` (117 MB): i sorgenti di glibc e GCC. L'app dice che si trovano nella pagina delle release (`SoloistSources.kt`).
3. SHA-256 di ogni file.
4. `manifest.json` su `master`: solo il giorno dell'uscita, col sì scritto di Alessio e il VIA dell'engine.
