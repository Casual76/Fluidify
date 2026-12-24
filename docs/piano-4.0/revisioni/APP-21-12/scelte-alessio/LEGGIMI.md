# Le scelte di Alessio

**Scelto il 22 dicembre.** Il codice del ramo `t3/fluidify-lettore-21-12` è così.

| Che cosa | Scelta | Immagine | Per cambiarla |
|---|---|---|---|
| Colore delle parole | **A**: si leggono sempre, e per questo a volte si allontanano dalla copertina | `colore.png` | `CoverWordContrast` in `theme/ReadableColor.kt` |
| Sfondo del lettore | **1**, quasi niente | `leggera-1-chiusa.png` | `VeilEnds` in `player/CoverAura.kt` |
| Con coda, testo, info o dispositivi aperti | **2**, leggerissima, uguale su tutta la pagina | `leggera-2-coda.png` | `VeilOpen`, stesso file |
| Canvas quasi bianco | **1**, quasi niente; coi pannelli aperti nessun velo; gli altri filmati non si toccano | `leggera-4-canvas.png` | `ClipVeilEnds`, stesso file |
| Riquadro con titolo, artista e cuore | **A metà strada** fra com'era e il vetro scuro; artista più pieno | – | `HalfWay` in `player/GlassSurface.kt` |
| Pagina con copertina bianca, nello scuro | **A**: grigio scuro. Con B le parole piccole scendono a 3,4 | `pagina-bianca.png` | `PageWordsContrast` in `theme/PictureTone.kt` |
| Titolo lungo | **Scorre piano una volta** e si ferma | – | `player/SlidingText.kt` |

I file sono in `app/src/main/java/dev/lelonio/square/ui/`. **Per lo sfondo la regola del 4,5 non vale, ed è voluto:** la
pagina più scura sotto le parole Alessio l'ha vista e rimandata indietro. Non «correggerla».

## Le pagine, 23 dicembre

Il codice del ramo `t3/fluidify-pagine-23-12` è così. Il perché è in
[`PAGINE-23-12.md`](../../../correzioni/PAGINE-23-12.md).

| Che cosa | Scelta | Immagine | Per cambiarla |
|---|---|---|---|
| Uscite della Home | **B leggera**: parole nere sulle copertine chiare, bianche sulle altre, sulla copertina sfocata e senza velo. Sulle poche dove nessuna delle due si legge, i colori vanno un po' verso la tinta media della copertina. Seguiva il gusto già detto da Alessio e gli è stata mostrata: se vuole altro, si cambia | `pagine-uscite-2.png` | `CoverWords` in `components/SoftCover.kt` |
| Filtri di Home, Cerca e Libreria | **A**: si scorrono di lato, com'erano. Non serviva chiederlo | `pagine-filtri.png` | `components/PageFilters.kt` |

**`dopo-pagine.png`: le otto pagine come sono adesso,** dopo la revisione. Home, Cerca, Libreria, playlist, album, artista,
Cronologia e Statistiche, Scuro sopra e Chiaro sotto. Disegnate dal codice del ramo; copertine, nomi e facce sono
inventati. Da guardare insieme: i titoli, i margini e le righe dei brani sono gli stessi, e la barra in alto è una sola.

**`dopo-marchio-home.png`: il nome «Fluidify» in alto, prima e dopo,** mentre le uscite ci passano sotto. Prima si perdeva sulla
copertina nera di giorno e su quella bianca di notte. Ora cambia colore da solo, come i titoli delle altre pagine, senza
ombre in più. Il disco del logo sta accanto al nome in cima alla pagina, e scorre via con lei.

## Com'è venuta

Immagini disegnate dal codice del ramo, non da un telefono. Copertine e titoli sono inventati.

| Immagine | Che cosa mostra |
|---|---|
| `dopo-aura.png` | Copertina gialla e bianca nei tre temi, con la coda chiusa e aperta |
| `dopo-aura-2.png` | Copertina rossa e verde acqua nei tre temi, coda e dispositivi |
| `dopo-aura-larga.png` | Telefono girato e tablet, coda chiusa e aperta |
| `dopo-canvas.png` | Canvas quasi bianco, chiuso e con la coda aperta, e un Canvas non chiaro, che non cambia |
| `dopo-momenti.png` | Le luci fanno un giro in un minuto: quattro momenti di cinque copertine, le più difficili |
| `dopo-titolo.png` | Il titolo lungo: fermo, mentre scorre, mentre torna, di nuovo fermo |
| `dopo-titolo-due-righe.png` | Lo stesso con le lettere al 200%: la prima riga resta ferma, scorre solo la seconda. Fatta dopo il sì di Alessio, nell'ultimo giro |

**Alessio le ha guardate il 22 dicembre: va bene così.** Da sapere:
- **Il nome su una copertina bianca, in Scuro** (prima riga di `dopo-momenti.png`). Nei quattro momenti è fra 2,2 e 3,7,
  come nell'immagine scelta. Per qualche secondo, mentre una luce gli passa dietro, con una copertina tutta bianca
  scende a 1,7.
- **La barra resta sempre colorata, per sua scelta,** anche con una copertina tutta di un colore chiaro (quarta riga).
  Lì la parte già suonata si distingue poco dallo sfondo (1,2); il pallino bianco si vede sempre. Non farla a inchiostro
  pieno.
- **Il nome della cassa che suona** (`dopo-aura-2.png`, dispositivi) è a inchiostro pieno, non più del colore della
  copertina: con la gialla sarebbe sceso a 2,1.
- **Copertina nera nel tema chiaro** (terza riga). Le luci nere coprivano del tutto i minuti per qualche secondo: ora in
  Chiaro non sono più scure di un grigio.

I contrasti misurati sono in [`LETTORE-21-12.md`](../../../correzioni/LETTORE-21-12.md), capitolo 0.

## Le immagini con cui ha scelto

`leggera-*.png` vengono da un prototipo. Colonne: «Com'era», 1 quasi niente, 2 leggerissima, 3 leggera. Il contrasto
sotto è quello del punto peggiore accanto alle parole in quel momento; «riga» è la riga piccola della coda. «Fondo» dice
quanto cambia la luce dello sfondo rispetto a «Com'era», in punti su 100.

| Immagine | Che cosa mostra |
|---|---|
| `leggera-1-chiusa.png` | Cinque copertine in Scuro: gialla, verde acqua, bianca e due a più colori |
| `leggera-2-coda.png` | Le stesse con la coda aperta |
| `leggera-3-chiaro.png` | Gialla e tramonto in Chiaro, coda chiusa e aperta |
| `leggera-4-canvas.png` | Canvas quasi bianco, chiuso e con la coda, e un Canvas medio, che resta intatto |
| `leggera-5-tablet.png` | Gialla sul tablet |

`colore.png`, `aura.png`, `pagina-bianca.png` e `canvas-bianco.png` sono del primo giro: non vengono dal codice di
adesso. In `aura.png` e `canvas-bianco.png` Alessio aveva scelto C, scuro solo dove ci sono parole; vista dal vero dava
fastidio, e non c'è più. `pagina-bianca.png` è la pagina di Cerca. Vale per Home, Cerca, Libreria e le altre pagine, e
anche al contrario: una copertina nera col tema chiaro.
