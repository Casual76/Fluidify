# Fluidify 3.0.1 (42) · bozza delle note

Serie verde il 26/12 su `ea4d62c7`, con e senza Soloist. La riga sul cambio di telefono è confermata sull'emulatore con l'APK firmato (26/12, 16:50).

## Italiano

Correzioni, soprattutto per chi usa l'orologio o ha cambiato telefono.
Dopo un cambio di telefono l'app poteva chiudersi a ogni avvio: ora si apre e, se serve, ti chiede di rientrare in Spotify.
Prima di togliere un brano da una playlist, l'app controlla che sia quello giusto. Fino alla prossima versione, nelle playlist con podcast o brani non disponibili i brani si tolgono dall'app di Spotify. Dopo aver tolto un brano, resta sulla pagina finché non sparisce.
Se tieni un album sull'orologio dal polso, di solito si scarica subito. Le playlist lunghe arrivano in genere in pochi minuti, senza aspettare la notte.
L'orologio mostra l'ora giusta dello spegnimento automatico, e i download chiesti con la 2.0.1 e mai arrivati ripartono.
Su rete mobile, in roaming, col risparmio energetico o col telefono caldo, la proposta di aggiornamento dice perché conviene aspettare. In Informazioni la versione si legge col suo numero.

## English

Fixes, mostly for watch users and anyone who has changed phones.
After moving to a new phone the app could close at every launch: it now opens and, if needed, asks you to sign in to Spotify again.
Before removing a song from a playlist, the app checks that it is the right one. Until the next version, in playlists with podcasts or unavailable songs, remove songs from the Spotify app. After removing a song, stay on the page until it disappears.
An album you keep on the watch from your wrist usually downloads right away. Long playlists normally arrive within minutes instead of overnight.
The watch shows the right time for the sleep timer, and downloads you asked for in 2.0.1 that never reached it start again.
On mobile data, while roaming, with Battery Saver on or when the phone is hot, the update prompt says why it is worth waiting. About now shows the version with its number.

## Che cosa resta, da dire nella pagina della release

- **Con l'orologio 2.0.1**, le raccolte di artisti vari e qualche edizione particolare possono ancora aspettare la notte. Rimedio di prima: spegnere e riaccendere l'interruttore.
- Le playlist lunghe più veloci valgono per l'orologio 2.0.1. Con una beta 2.1 dell'orologio aspettano ancora la notte.

## Note di lavoro, non per il pubblico

- **Mai provata con un orologio 2.0.1 vero:** nessuno ne ha uno. Provata col codice vero della 2.0.1 sulla VM. Tentativo con due emulatori accoppiati, telefono e Wear, il 26/12 sul PC, in una finestra data dall'engine.
- La lettura vera dal Data Layer e il lavoro programmato dei 90 secondi non sono mai stati eseguiti su Android vero.
- **Pagina della release:** se dopo un cambio di telefono l'orologio non si collega, uscire e rientrare in Spotify. Si azzerano playlist fissate, ordine e ultimi ascolti della Home; download e cronologia restano. L'app lo suggerisce quando si preme «Tieni sull'orologio».
- L'elenco dei brani sull'orologio che non si sovrascrive più va nelle note dell'app dell'orologio, non qui.
- Le due cose che costano (playlist con elementi nascosti, restare sulla pagina) sono nel testo: si correggono nella 3.0.2.
