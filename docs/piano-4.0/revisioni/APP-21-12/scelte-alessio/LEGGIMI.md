# Quattro scelte per Alessio

Immagini disegnate dal codice del ramo `t3/fluidify-lettore-21-12`, non da un telefono. Copertine, titoli e artisti sono
inventati. **Nel codice adesso c'è sempre A.** B si ottiene cambiando un numero; C è una regola nuova, ancora da scrivere.

I file sono in `app/src/main/java/dev/lelonio/square/ui/`.

| Immagine | A, adesso | B | Numero da cambiare per B |
|---|---|---|---|
| `colore.png` | Le parole colorate si leggono sempre, ma si allontanano dalla copertina: in scuro il rosso va verso il rosa | Più vicine alla copertina, un po' meno leggibili. In chiaro la differenza si vede appena | `CoverWordContrast` in `theme/ReadableColor.kt`: da `ReadableContrast` (4,6) a `ShapeContrast` (3,1) |
| `aura.png` | Copertina di un colore solo: dietro al lettore si muovono delle ombre. Tutta la pagina diventa più scura | Le luci ci sono ma non si distinguono: lo sfondo sembra fermo e resta più vicino alla copertina | `AuraSeen` in `theme/PictureTone.kt`: da 0,10 a 0 |
| `pagina-bianca.png` | Copertina bianca col tema scuro: pagina grigio scuro, parole piccole nette | Pagina più chiara, parole piccole meno nette | `PageWordsContrast` in `theme/PictureTone.kt`: da `ReadableContrast` (4,6) a 3,4 |
| `canvas-bianco.png` | Filmato quasi bianco lasciato com'è: il nome in alto e i minuti si leggono male | Filmato più scuro dappertutto | `CLIP_BRIGHT_DIM` in `player/PlayerScreen.kt`: da 0 a 0,45 |

Sotto ogni telefono di `aura.png` e `canvas-bianco.png` c'è il contrasto misurato sull'immagine, nel punto più chiaro
accanto alle parole. Serve 4,5 per nome e minuti, 3 per le icone.

## C, la via di mezzo

**`aura.png`.** Sfondo vivo come «Com'era» attorno alla copertina, con le luci che si vedono. Più scuro solo in alto, dietro
al nome, e in basso, da sopra la barra in giù. Lì le luci si spengono, e se la copertina è molto chiara si aggiunge un po'
di nero.
- Con gialla, verde acqua e bianca ho controllato sei punti del giro delle luci: nome mai sotto 4,5, minuti mai sotto 4,9,
  icone mai sotto 5,1.
- **Da sapere:** il nome dell'artista, che sta dentro il vetro, scende a 3,4 con la gialla e a 3,6 con la verde acqua. Con A
  è sopra 5, con «Com'era» era 3,1. Scegliendo C va rinforzato anche quel vetro.
- Con la copertina rossa A e B sono uguali: lì le luci si vedevano già.

**`canvas-bianco.png`.** Più scuro solo in alto e in basso; il centro del filmato resta com'è. Nome 4,5, minuti 5,0, icone
5,0. Con B i minuti restano a 4,2, sotto il limite, perché lo scuro è uguale dappertutto.

## Note

- In `aura.png` la colonna «Com'era» è l'app prima di queste correzioni: più vivace, ma con la gialla il nome è a 2,6 e i
  minuti a 2,8.
- `pagina-bianca.png` vale anche al contrario: una copertina nera col tema chiaro.
- `colore`, `aura` e `pagina-bianca` hanno prove che chiedono i valori di adesso: se si cambia, vanno aggiornate insieme.
