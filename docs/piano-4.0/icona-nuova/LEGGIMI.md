# La nuova icona di Fluidify

Scelta da Alessio il 25/12/2026, chiusa alle 19:21. **Non va nella 3.0.0: va nel primo aggiornamento dopo l'uscita.**

## Che cosa ha scelto

- Via l'onda quadra: è ancora il disegno di Square («l'icona square che non mi piace nemmeno»).
- Primo giro (`proposte-icona.png`), segno bianco su Iris: «Ma io farei qualcosa di più colorato e con l'effetto onde da in basso leggermente inclinate».
- Secondo giro (`proposte-onde.png`): disegno 2, «Onde e F, che deve pero essere fatta in vetro, tipo l'orologio apple della lock screen, ma per la F»; colori «Tramonto e modalità notte con la parte alta nera».
- Terzo giro (`proposte-vetro.png`): vetro 2, «a metà».

## Gli originali

- `icona-giorno.png` e `icona-notte.png`: 1080 px, il quadro intero da 108 dp (si vede il centro 72 x 72). La F sta nel cerchio sicuro: raggio 31,3 su 33.
- `segno-f.svg`: la F piena, per icone a tema, notifiche e segno dentro l'app.
- Per rifarli: `sfondi.py` (sfondi in SVG, da rendere a 2160 px con Edge), poi `vetro.py 2 giorno` e `vetro.py 2 notte`. Servono shapely, numpy, scipy e pillow.

## Da fare nell'app (niente di questo è fatto)

1. Icona del telefono e dell'orologio, di giorno e di notte. Da provare se il lanciatore Samsung cambia da solo col tema scuro; se no, la versione notte si sceglie come in Pampa Mail.
2. Le famiglie di Pampa Store (di serie, chiara, scura, tinta), con gli alias nel manifest come Pampa Mail. Chiara e tinta sono da disegnare e da far vedere ad Alessio.
3. `ic_launcher_monochrome`, `ic_notification` e `ic_app_mark` con la F, su telefono e orologio.
4. `AppIcon` in `Wordmark.kt` usa `ic_launcher_foreground`: controllare Home e introduzione.
5. Icona nella pagina di Pampa Store, nel README e nei materiali dell'uscita successiva.
6. Mai tre strisce curve da sole come segno: ricorderebbero il marchio di Spotify.
