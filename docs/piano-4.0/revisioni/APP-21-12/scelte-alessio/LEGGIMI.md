# Quattro scelte per Alessio

Immagini disegnate dal codice del ramo `t3/fluidify-lettore-21-12`, non da un telefono. Copertine, titoli e artisti sono
inventati. **Nel codice adesso c'è sempre A.** Per avere B si cambia un numero solo.

I file sono in `app/src/main/java/dev/lelonio/square/ui/`.

| Immagine | A, adesso | B | Numero da cambiare per B |
|---|---|---|---|
| `colore.png` | Le parole colorate si leggono sempre, ma si allontanano dalla copertina: in scuro il rosso va verso il rosa | Più vicine alla copertina, un po' meno leggibili. In chiaro la differenza si vede appena | `CoverWordContrast` in `theme/ReadableColor.kt`: da `ReadableContrast` (4,6) a `ShapeContrast` (3,1) |
| `aura.png` | Copertina di un colore solo: dietro al lettore si muovono delle ombre. Tutta la pagina diventa più scura | Le luci ci sono ma non si distinguono: lo sfondo sembra fermo e resta più vicino alla copertina | `AuraSeen` in `theme/PictureTone.kt`: da 0,10 a 0 |
| `pagina-bianca.png` | Copertina bianca col tema scuro: pagina grigio scuro, parole piccole nette | Pagina più chiara, parole piccole meno nette | `PageWordsContrast` in `theme/PictureTone.kt`: da `ReadableContrast` (4,6) a 3,4 |
| `canvas-bianco.png` | Filmato quasi bianco lasciato com'è: il nome in alto e i minuti si leggono male | Filmato più scuro: si leggono. Gli altri filmati non cambiano | `CLIP_BRIGHT_DIM` in `player/PlayerScreen.kt`: da 0 a 0,45 |

- In `aura.png` il primo riquadro, «Com'era», è l'app prima di queste correzioni: più vivace, ma le parole piccole
  sulla pagina non si leggevano bene.
- `pagina-bianca.png` vale anche al contrario: una copertina nera col tema chiaro.
- Le prime tre hanno prove che chiedono i valori di adesso: scegliendo B vanno aggiornate insieme al numero.
