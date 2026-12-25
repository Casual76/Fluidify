# La nuova icona di Fluidify

Scelta da Alessio il 25/12/2026, chiusa alle 19:21. **Va già nella 3.0.0** (codice 41): prima doveva aspettare il primo aggiornamento, poi Alessio, alle 19:21: «se li hai gia pronti puoi fare anche gia l'app 3.0.0 cosi, anche se nel video ha la vecchia icona, non importa».

## Che cosa ha scelto

- Via l'onda quadra: è ancora il disegno di Square («l'icona square che non mi piace nemmeno»).
- Primo giro (`proposte-icona.png`), segno bianco su Iris: «Ma io farei qualcosa di più colorato e con l'effetto onde da in basso leggermente inclinate».
- Secondo giro (`proposte-onde.png`): disegno 2, «Onde e F, che deve pero essere fatta in vetro, tipo l'orologio apple della lock screen, ma per la F»; colori «Tramonto e modalità notte con la parte alta nera».
- Terzo giro (`proposte-vetro.png`): vetro 2, «a metà».

## Gli originali

- `icona-giorno.png` e `icona-notte.png`: 1080 px, il quadro intero da 108 dp (si vede il centro 72 x 72). La F sta nel cerchio sicuro: raggio 31,3 su 33.
- `segno-f.svg`: la F piena, per icone a tema, notifiche e segno dentro l'app.
- Per rifarli: `sfondi.py` (sfondi in SVG, da rendere a 2160 px con Edge), poi `vetro.py 2 giorno` e `vetro.py 2 notte`. Servono shapely, numpy, scipy e pillow.

## Nell'app (3.0.0, codice 41)

- Stessi nomi di risorsa di prima, solo disegni nuovi: `ic_launcher`, `ic_launcher_round`, `ic_launcher_foreground`, `ic_launcher_monochrome`, `ic_notification`, `ic_app_mark`, il colore `ic_launcher_background`. Gli originali a 2160 px e lo script stanno in `app/icon-src` e `tools/icon.py`.
- Il disegno intero è nel primo piano, onde comprese: su due strati un lanciatore che li muove staccherebbe la F dalle onde che le si piegano dentro.
- Versione notte solo sul telefono (`mipmap-night-*`). Se il lanciatore la cambia da solo col tema è **da provare**. L'orologio resta di giorno: sul suo sfondo nero la parte alta sparirebbe.
- `store/icon.png` (512, quadrata) e `iconUrl` nel `manifest.json`.

## Da fare dopo l'uscita

1. Le famiglie di Pampa Store (chiara, scura, tinta) con gli alias nel manifest, come Pampa Mail. Chiara e tinta sono da disegnare e da far vedere ad Alessio. Attenzione: cambiare l'attività di avvio può far sparire l'icona dalla schermata Home di chi aggiorna.
2. README e materiali con l'icona nuova. Il video resta con la vecchia: lo sa Alessio e gli va bene.
3. Mai tre strisce curve da sole come segno: ricorderebbero il marchio di Spotify.
