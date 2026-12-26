# Fluidify 3.0.1 (42) · bozza delle note

Da rileggere quando la serie è verde: ogni riga deve essere ancora vera.

## Italiano

Correzioni, soprattutto per chi usa l'orologio.
Se tieni un album sull'orologio dal polso, di solito si scarica subito. Le playlist lunghe arrivano in genere in pochi minuti, senza aspettare la notte.
L'orologio mostra l'ora giusta dello spegnimento automatico, e i download chiesti con la 2.0.1 e mai arrivati ripartono.
Su rete mobile, in roaming, col risparmio energetico o col telefono caldo, la proposta di aggiornamento dice perché conviene aspettare. In Informazioni la versione si legge col suo numero.

## English

Fixes, mostly for watch users.
An album you keep on the watch from your wrist usually downloads right away. Long playlists normally arrive within minutes instead of overnight.
The watch shows the right time for the sleep timer, and downloads you asked for in 2.0.1 that never reached it start again.
On mobile data, while roaming, with Battery Saver on or when the phone is hot, the update prompt says why it is worth waiting. About now shows the version with its number.

## Che cosa resta, da dire nella pagina della release

- **Con l'orologio 2.0.1**, le raccolte di artisti vari e qualche edizione particolare possono ancora aspettare la notte. Rimedio di prima: spegnere e riaccendere l'interruttore.
- Le playlist lunghe più veloci valgono per l'orologio 2.0.1. Con una beta 2.1 dell'orologio aspettano ancora la notte.

## Note di lavoro, non per il pubblico

- **Mai provata con un orologio 2.0.1 vero:** nessuno ne ha uno. Provata col codice vero della 2.0.1 sulla VM. Tentativo con due emulatori accoppiati, telefono e Wear, il 26/12 sul PC, in una finestra data dall'engine.
- La lettura vera dal Data Layer e il lavoro programmato dei 90 secondi non sono mai stati eseguiti su Android vero.
- **Da aggiungere al testo quando le correzioni di `t3/fluidify-301-token-orologio` sono unite e provate:**
  - dopo un cambio di telefono l'app poteva chiudersi a ogni avvio. Scrivere quello che si è visto nelle prove: resta collegata da sola, o chiede di rientrare;
  - pagina della release: se dopo un cambio di telefono l'orologio non si collega, uscire e rientrare in Spotify. Si azzerano playlist fissate, ordine e ultimi ascolti della Home; download e cronologia restano. L'app lo suggerisce quando si preme «Tieni sull'orologio».
- L'elenco dei brani sull'orologio che non si sovrascrive più va nelle note dell'app dell'orologio, non qui.
- **Le due cose che costano, da mettere nelle novità in parole semplici (engine, 26/12):**
  - «Fino alla prossima versione, nelle playlist con podcast o brani non disponibili i brani si tolgono dall'app di Spotify.» Perché: prima poteva sparire il brano sbagliato;
  - «Dopo aver tolto un brano, resta sulla pagina finché non sparisce.» Si corregge nella 3.0.2.
- Anche nel testo pubblico: togliere un brano da una playlist adesso controlla prima che sia quello giusto.
