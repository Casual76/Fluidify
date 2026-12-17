# Il morph dei tasti

Regola di Alessio del 17/12/2026, valida per tutta l'interfaccia di Fluidify:

> quando dobbiamo decidere se e come aggiungere un determinato tasto in una pagina, o vogliamo mettere a risalto un
> tasto o simili, sfruttiamo questo sistema complesso ma già creato dell'engine al posto di fare roba semplice e brutta
> come un tasto che arriva dal niente.

Il riferimento è il suo video di un'altra app Pampa: cambiando scheda il «+» viola si stacca dai tasti vicini con un
collo di vetro, e tornando indietro ci rientra.

## Come si decide

1. **Da quale vicino nasce?** Un tasto nuovo sta entro 16 dp da un altro tasto di vetro. Se non c'è un vicino, prima si
   cambia il layout.
2. **Che cosa resta fermo?** Il tasto comune a due pagine, o a due stati, ha lo stesso `id` e lo stesso posto.
3. **Come si mette in risalto?** Si stacca dal gruppo come azione principale (vetro colorato), invece di cambiare solo
   colore.
4. **Niente dissolvenze fatte a mano** fra due gruppi di tasti, e niente tasti che compaiono con `if` fuori da un
   contenitore dell'engine.

## Con che cosa

| caso | pezzo |
|---|---|
| tasti in alto di una pagina | la barra unica dell'host: `toolbar = { … }` (`FluidScreen`, `FluidCollapsingTopBar`, `FluidPageChrome`) |
| pagina che disegna da sé il titolo (Home, raccolte) | `PageBarButtons` in `ui/components/PageBarButtons.kt` |
| tasti vicini altrove | `FluidGlassContainer` con `fluidGlassId` su ogni tasto |
| un vetro solo, senza vicini | `FluidGlassTransition.Materialize` |

Guide: `engine/docs/riferimento/componenti/piano-flottante.md` e `toolbar.md`. Gli `id` comuni stanno in `PageBarIds`.

**Mai** un contenitore attorno a una lista che scorre: ogni fotogramma di scorrimento diventerebbe un viaggio.

## Dove

Scelte di Alessio del 17/12 (domanda a scelta multipla): «Home e Libreria» e «Play nelle playlist». **Non** scelta: la
capsula del lettore che si divide aprendo coda o playlist, quindi il lettore resta com'è.

| posto | prima | adesso |
|---|---|---|
| Home e Libreria | la foto dell'account e gli amici scorrevano via con la Home; la Libreria aveva «+» e vista | la foto è un tasto di vetro fermo in alto nelle due pagine; «+» e vista escono da lei e ci rientrano; gli amici escono da lei quando qualcuno ascolta |
| Playlist, album, artista: in alto | due gruppi di tasti disegnati a mano che si scambiavano in dissolvenza sotto il dito | una barra sola: condividi e «…» diventano cerca e casuale, e Play se ne stacca colorato; tornando su ci rientra |
| Playlist, album, artista: sulla copertina | salva, scarica, orologio e segui comparivano di colpo quando arrivava la risposta | ognuno esce dal vicino (`FluidGlassContainer`) |
| Tablet, barra comune | i tasti in fondo alla barra dell'host stavano sotto il pannello del brano (dedotto dal codice, non visto sul tablet) | la barra lascia libero il posto del pannello (`panelRoom`) |

## Decisioni prese lavorando

- **Il colore di Play** è quello della copertina, con la regola della scheda scelta in basso (`TabSelectionAccent`), nella
  sua tinta chiara nei due temi: è il vetro su cui sta il segno, non inchiostro. Prima veniva dall'accento della pagina,
  quasi carta, ed era grigio su ogni raccolta.
- **«Scarica» nella barra chiusa** c'è solo mentre ha qualcosa da dire (in corso, incompleto, errore). Sul telefono c'è
  posto per il titolo o per un quarto tasto. Per avviare o togliere uno scaricamento si usa il tasto sulla copertina.
- **Il titolo piccolo** sta fermo fra i tasti della barra; prima scendeva sulla copertina mentre la pagina si riapriva.
- **Un tocco sul titolo chiuso** porta in cima, come nelle altre pagine. Prima poteva cadere sul Play grande, invisibile lì sotto.
- **Il menu «…»** esce dal suo tasto con l'azione con menu dell'engine: sono andati via `CapsuleFace`, `GlassCapsule` e il
  passaggio dei riquadri a mano.
- **Le tinte su foto** (FY-67) non servono più per i tasti in alto: la barra sceglie il lato leggendo la copertina.

## Prove

`PageBarMorphTest` (navigazione): posti, identità, pannello del tablet, tocco sul titolo, menu. Scrive anche le riprese in
`app/build/morph-tasti/` con `-Proborazzi.test.record=true`: si guardano, non si confrontano. Contrasto del segno sul Play
della barra, misurato sulle riprese: fra 4,5 e 7,3 (copertina chiara e scura, giorno e notte).

## Dopo la revisione

Rapporto: [MORPH-AIRPODS8.md](revisioni/MORPH-AIRPODS8.md), 14 rilievi. Le dieci prove che fallivano apposta sono rimaste e ora sono verdi.

| N. | Che cosa è cambiato |
|---|---|
| 1 | La pagina aperta da una notifica (AirPods e Impostazioni) va **sopra** quella che c'è, quindi la sua freccia riporta indietro. Se il lettore è aperto si chiude. |
| 2 | Il posto del pannello sul tablet arriva alla barra solo quando il pannello ha finito di muoversi, anche piano (`LocalPagePanelMoving`). Intanto il pannello copre i tasti. |
| 3 | La notifica AirPods segue lo stato della sessione: «Connessione…», «Collegate», «Audio collegato · errore canale controlli». |
| 5, 11 | La riga della copertina misura le parole: se non ci stanno, Play resta col solo segno in un tondo più grande; con testo molto grande va a capo. Conta la parola più lunga fra Riproduci e Pausa, e fra Segui e Segui già, così un tocco non cambia la forma (R1, R2). Due tasti che arrivano insieme escono uno dopo l'altro: il secondo parte quando il primo è fermo. |
| 7 | Un dito sulla pagina ferma la testata che si riapre da sola. |
| 8 | Il titolo piccolo comincia dove finisce quello grande, a metà corsa. |
| 9 | A che punto è lo scaricamento lo dice il titolo chiuso, accanto al tasto. Nel nome del tasto ridisegnava la barra a ogni brano (R3). |
| 10 | Due soglie: la barra chiude a 0,5 e riapre a 0,42, e il titolo piccolo segue la seconda. |
| 12 | Di notte il velo in alto sulla copertina è più scuro (0,55 invece di 0,35). |
| 13 | Se l'accoglienza non è finita la richiesta aspetta, anche se l'attività si ricrea; la guida riaperta e il pannello AirPods del lettore si chiudono. **Senza prova**: in Robolectric l'accoglienza non compare. |
| 14 | L'azione della notifica e la pagina che apre hanno una prova. |

**Dipendono dall'engine** (il primo resta aperto, il secondo è aggirato):

- **FY-87 · Posto libero alla fine della barra dell'host.** Un pannello dell'app sopra la pagina (il brano sul tablet) copre la fine della
  barra. Serve un margine finale per `FluidPageHost`/`FluidNavHost`, letto in layout, che restringa la barra senza restringere le
  pagine, così i tasti seguono il pannello «nello stesso fotogramma» come quando il contenitore cambia misura. Oggi il posto è un
  elemento invisibile fissato in fondo: oltre 69 dp l'engine spegne i tasti e li fa rinascere (rilievo 6).
- **FY-88 · Movimento ridotto: un vetro disegnato fuori posto.** Cambiando i tasti della barra mentre la pagina scorre, il vetro
  dell'indietro resta disegnato 15 dp sotto la sua freccia fino al cambio successivo (rilievo 4).
  `FluidGlassContainerDiagnostics.lastRest` lo dà al posto giusto (0…46 dp), quindi la geometria è buona e sbaglia il disegno. Non succede
  a movimento pieno, né cambiando i tasti a pagina ferma o con uno scorrimento di 40 ms. Visto solo in Robolectric. **Aggirato**: col
  movimento ridotto la barra cambia quando la pagina si ferma. Per rivederlo, in `PlaylistScreen` usare `chromeExpanded` al posto di
  `barOpen` e lanciare `MorphAirPods8ReviewTest.theBackGlassUnderItsArrowWithReducedMotion`.

Da guardare sul telefono: la fluidità mentre si scorre (la Home registra anche la fascia in alto), le copertine vere, il passaggio Home →
Libreria al tocco, giù e su senza staccare il dito. Sul tablet: il pannello che si allarga e la musica che parte.
