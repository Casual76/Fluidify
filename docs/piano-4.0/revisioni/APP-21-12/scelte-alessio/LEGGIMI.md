# Le quattro scelte di Alessio

**Scelto il 22 dicembre.** Colore: A. Aura: C. Pagina bianca: A. Canvas quasi bianco: C. Il codice del ramo
`t3/fluidify-lettore-21-12` è così.

| Immagine | Scelta | Che cosa vuol dire | Per tornare indietro |
|---|---|---|---|
| `colore.png` | **A** | Le parole colorate si leggono sempre, e per questo a volte si allontanano dalla copertina | `CoverWordContrast` in `theme/ReadableColor.kt` |
| `aura.png` | **C** | Sfondo vivo attorno alla copertina, scuro solo dove ci sono parole. Con coda, testo, info o dispositivi aperti è scuro tutto | Annullare il commit `b2992ea3` |
| `pagina-bianca.png` | **A** | Pagina grigio scuro con una copertina bianca: con B le parole piccole scendono a 3,4 | `PageWordsContrast` in `theme/PictureTone.kt` |
| `canvas-bianco.png` | **C** | Filmato quasi bianco più scuro solo in alto e in basso | Annullare il commit `86127208` |

I file sono in `app/src/main/java/dev/lelonio/square/ui/`. I due commit si annullano da soli, in qualunque ordine.

## Com'è venuta

Immagini disegnate dal codice del ramo, non da un telefono. Copertine e titoli sono inventati.

| Immagine | Che cosa mostra |
|---|---|
| `dopo-aura.png` | Copertina gialla e bianca nei tre temi, con la coda chiusa e aperta |
| `dopo-aura-2.png` | Copertina rossa e verde acqua nei tre temi, coda e dispositivi |
| `dopo-aura-larga.png` | Telefono girato e tablet, coda chiusa e aperta |
| `dopo-canvas.png` | Canvas quasi bianco, chiuso e con la coda aperta, e un Canvas non chiaro, che non cambia |

**Che cosa è diverso dall'immagine che ha scelto Alessio.**
- La fascia in alto è un po' più scura: è la stessa pagina di Home e Cerca. Così anche il resto che sta lassù (capsula delle
  AirPods, segno di Soloist, tasto dei dispositivi acceso) si legge come prima, senza regole in più.
- La capsula del titolo è più scura, così il nome dell'artista si legge a 4,5. Nell'immagine era a 3,4.
- Anche un filmato di chiarezza media si scurisce sotto la barra, se lì i minuti non si leggono: in una delle immagini di
  riferimento erano a 2,8, adesso sono a 5. Un filmato su cui si leggono già non cambia in nessun punto.
- Il cuore acceso è un po' più chiaro sulle copertine scure o rosse: sul suo tondo era a 1,9, adesso è almeno a 3.

## Da scegliere: l'aura molto più leggera

Alessio ha visto l'aura C e la vuole «estremamente più leggera»: non si deve notare nessuna fascia. Queste immagini vengono da
un prototipo, **non dal codice del ramo**. Colonne: «Com'era», 1 quasi niente, 2 leggerissima, 3 leggera.

| Immagine | Che cosa mostra |
|---|---|
| `leggera-1-chiusa.png` | Cinque copertine in Scuro: gialla, verde acqua, bianca e due a più colori |
| `leggera-2-coda.png` | Le stesse con la coda aperta |
| `leggera-3-chiaro.png` | Gialla e tramonto in Chiaro, coda chiusa e aperta |
| `leggera-4-canvas.png` | Canvas quasi bianco, chiuso e con la coda, e un Canvas medio, che resta intatto |
| `leggera-5-tablet.png` | Gialla sul tablet |

**Com'è fatta.** Un velo solo da cima a fondo: niente a metà pagina, il massimo ai due capi, e ogni sfumatura è lunga mezza
altezza. Nome, minuti e icone sullo sfondo hanno l'inchiostro pieno, le righe piccole della coda l'86% invece del 66%. Dietro
nome e minuti c'è un'ombra del testo sfocatissima. Con la coda aperta il velo è uguale su tutta la pagina.

**I numeri sotto.** Il contrasto è quello del punto peggiore accanto alle parole; «riga» è la riga piccola della coda. «Fondo» dice
quanto cambia la luce dello sfondo rispetto a «Com'era», in punti su 100, in alto e all'altezza dei minuti. Con la gialla l'aura C di
adesso è a −26 e −11; con la coda a −19 e −22.

**Consiglio: 2 per la pagina e per la coda, 1 per il Canvas quasi bianco.** Quasi tutto il guadagno viene dalle parole, non dal velo:
coi minuti si passa da 3,0 a 4,9 già con la 1. La 3 in alto si comincia a vedere, soprattutto sul Canvas. Con la coda aperta sopra un
Canvas basta l'inchiostro: lì toglierei il velo del tutto. Resta basso il nome su una copertina gialla o bianca: 3,1 e 2,7 con la 2.

## Le immagini con cui ha scelto

`colore.png`, `aura.png`, `pagina-bianca.png` e `canvas-bianco.png` sono quelle di prima della scelta: non vengono dal codice
di adesso. Sotto ogni telefono, tranne che in `colore.png`, c'è il contrasto misurato sull'immagine, nel punto più chiaro
accanto alle parole. Serve 4,5 per le parole, 3 per le icone.

- In `aura.png` la colonna «Com'era» è l'app prima di queste correzioni: con la gialla il nome è a 2,6 e i minuti a 2,8.
- `pagina-bianca.png` è la pagina di Cerca. Vale per Home, Cerca, Libreria e le altre pagine, e anche al contrario: una
  copertina nera col tema chiaro.
