# Revisione Opus 5.5 (high, terziario) · impostazioni in vetro (16/12, 20:27)

Revisore indipendente in sola lettura. Commit `4fc0abec`. Testo riportato dall'orchestratore.

**Non ci sono problemi gravi:** niente crash, dati a rischio o vetro su vetro nei percorsi controllati. La richiesta è soddisfatta quasi ovunque. Restano da correggere la gerarchia nel tema Scuro e due gruppi ancora grigi.

Ho solo letto il codice. I numeri sono ricalcolati dalle formule di app ed engine, con copertine uniformi e senza saturazione del vetro. Per il sottotitolo sulla copertina panna col vetro al minimo ottengo 3,66 a 1, l'autore ha misurato 3,67.

## Problemi veri

**1. Nel tema Scuro titolo e sottotitolo hanno sempre lo stesso colore (medio, sicuro)**
- **Dove:** `ui/theme/ArtworkGroupColors.kt:30`, usato da impostazioni, avvisi della Libreria e cronologia.
- **Scenario:** il riferimento è una copertina bianca, quindi il cambio scatta anche con un disco blu notte, dove il sottotitolo di prima arrivava a circa 7 a 1. Delle 9 copertine provate serviva con panna e verde acceso, e al filo con rosa.
- **Effetto:** in righe come «Versione / 4.0», nei titoli di sezione, nelle note e nel registro resta solo la dimensione a distinguere i livelli. In Chiaro e Nero assoluto non succede.
- **Correzione:** usare `colors.onSurface.copy(alpha = 0.85f)` al posto del colore pieno. È la regola dell'engine per questo caso (`FluidSecondaryInkOnBusy`, `FluidGlassAdaptive.kt:419`). Nel caso peggiore resta a 4,51 a 1.
- **Costo:** titoli di sezione e note stanno sulla pagina e, su una copertina bianca, scendono da 3,15 a 2,73 a 1. Prima di questo lavoro erano a 2,25.

**2. In Scuro accento e rosso si scoloriscono anche quando non serve (medio, sicuro sui numeri)**
- **Dove:** `ui/settings/GlassSettings.kt:55-82`.

| Colore in Scuro | Prima | Adesso | Basterebbe, sulla copertina vera |
| --- | --- | --- | --- |
| Accento, copertina blu | `#145BFF` | `#C4D4FB` | `#6593FD` |
| Accento, copertina rossa | `#D21C2B` | `#F0CBD0` | `#E1737D` |
| Rosso di «Esci» | `#FF6961` | `#FAC9C7` (sempre) | dipende dalla copertina |

- **Effetto:** «Esci» è quasi bianco, con 1,39 a 1 rispetto al titolo, e non si legge più come azione distruttiva. In Nero il rosso non cambia quasi. In Chiaro i colori si scuriscono ma restano riconoscibili.
- **Giudizio:** un ritocco serve, perché il rosso originale sulle copertine chiare scende a 2,6–3,3 a 1. Il caso peggiore però è troppo severo.
- **Correzione:** calcolare il riferimento dalla luminosità media della copertina, già rimpicciolita per lo sfondo, e animarlo col cambio di canzone. Se è troppo per questo giro, farlo almeno per il rosso.

**3. Laboratorio e Diagnostica restano grigi in mezzo al vetro (medio, sicuro)**
- **Dove:** `SettingsScreen.kt:516` e `:643`; pagina dei dati in `SquareApp.kt:1661`.
- **Giudizio:** è proprio il difetto segnalato da Alessio, e l'eccezione non è giustificata: con la R38 si può già fare senza riscrivere le righe.
- **Correzione:** un gruppo senza vetro si riempie con `surfaceContainerLow` (`FluidComponents.kt:1397`). Basta avvolgerlo in un `MaterialTheme` dove quel colore è `GlassDefaults.contentTint().overlay`, la stessa tinta della cronologia.
- **Come:** per il Laboratorio usare in un `item` `FluidSectionHeader`, `FluidExperimentsGroup` e `FluidSectionFootnote`, tutti pubblici. È tinta, non vetro vero. Il parametro `glass` nell'engine resta la soluzione definitiva.

**4. Nella Ricerca il tasto Copia perde il vetro (basso, sicuro)**
- **Dove:** `ui/settings/WebApiSetup.kt:65-68`, chiamato da `SearchScreen.kt:225`.
- **Scenario:** quando manca la Web API, `WebApiSetup` sta direttamente sulla pagina. Il commento dice che il vetro esterno c'è già, ma lì non c'è: «Copia» diventa testo senza sfondo.
- **Correzione:** applicare lo stile piatto solo se `LocalFluidCanvasIsGlass.current` è vero.

**5. Il riferimento dei colori usa la pellicola del vetro vecchio (basso, sicuro)**
- **Dove:** `ArtworkGroupColors.kt:20`.
- **Scenario:** da Android 13 il vetro nuovo non dipinge `contentTint().overlay`. I due risultati sono vicini, ma in Scuro, col vetro al minimo e una copertina bianca, l'accento scende a circa 3,96 a 1 invece di 4,5.
- **Correzione:** rivederlo insieme al punto 2, tenendo conto del cursore.

## Da giudicare a occhio sul telefono

- **Bordo dei gruppi in Chiaro.** È il rischio principale. Tra vetro e pagina calcolo 1,09 a 1 in alto e 1,01 in basso col rosa, e circa 1,03 col panna. A novembre il grigio era tornato proprio perché il gruppo era «quasi bianco su bianco». Resta il filo del bordo, che non è nel calcolo. Nessuna prova misura questo stacco.
- **Pannelli di tono diverso scorrendo.** L'engine cattura il fondo una volta e lo tiene mentre si scorre. Il velo in Scuro passa dal 45% al 78%, quindi un gruppo entrato dal basso può restare più scuro di uno in alto. Non sono sicuro che si veda.
- **Cursore del vetro nella pagina App.** A ogni valore l'engine ricostruisce la superficie di ogni gruppo visibile, non più solo delle barre.
- **Avviso offline nelle raccolte.** `OfflineNotice` entra in dissolvenza e ora è di vetro. In `FluidGroupedItems` l'engine evita questa combinazione perché può lampeggiare.
- **Registro di Soloist.** Fino a 40 righe di registro in un solo pannello, che può diventare molto alto. Controllare che non diventi pieno o nero.

## Ritocchi

- **`SettingsGlassTest` può fallire davvero**, e l'ha già fatto. Le immagini sembrano usare il vetro nuovo. Mancano però:
  - il rosso e il testo delle azioni, controllati solo per calcolo e con la pellicola vecchia;
  - la differenza tra titolo e sottotitolo;
  - il bordo del gruppo, i testi sulla pagina, le copertine non uniformi e il cambio di canzone.
- **Controlli deboli.** «Maggiore di 1» per divisore e piste (righe 180-182) passa con qualunque differenza. Il confronto delle ricomposizioni non misura catture né lavoro grafico.
- **`SharedGlassWriterTest:67-74`** non nasconde un difetto di oggi, ma ora passerebbe anche se `choseByHand()` finisse dopo l'accodamento della scrittura. Meglio uno scope con `UnconfinedTestDispatcher` e il controllo diretto di `["chosen", "write"]`.
- **AirPods e Statistiche** tengono il sottotitolo al 66%. In Scuro la differenza con le impostazioni si noterà. Col punto 1 si riduce, poi conviene una regola unica.

## Controllato e a posto

- **Vetro su vetro:** licenze e novità dell'orologio stanno fuori dai gruppi, il campo Web API è piatto, gli avvisi e il foglio del Laboratorio hanno il loro vetro.
- **Eccezioni:** primo avvio, fogli, pannello rapido AirPods e avviso radio sono giustificati.
- **Ripieghi:** senza sfondo o sotto Android 12 torna il pieno. Con «Riduci trasparenza» il vetro diventa quasi pieno. Le preferenze di Pampa Store non cambiano.
- **Modifiche collaterali:** `veilStops` `internal` e il tema attorno alla cronologia servono e sono innocui. Tablet e orizzontale non hanno modifiche di layout.
- **Cambio di canzone:** il riferimento non dipende dalla copertina, quindi i testi non scattano. Le ricomposizioni non dovrebbero aumentare.

## Controlli sull'S25, in ordine di utilità

1. **Chiaro, copertine rosa, panna e bianca:** i gruppi si staccano dalla pagina, anche in basso?
2. **Scuro, copertina blu o rossa:** gerarchia in Account e Informazioni, colore di «Esci» e degli interruttori.
3. **Pagina App in Scuro, copertina chiara:** scorrere piano fino in fondo e tornare su, poi velocemente. Guardare toni diversi e scatti.
4. **Cursore del vetro:** trascinarlo da un estremo all'altro, poi cambiare canzone a pagina aperta.
5. **App e Informazioni:** aspetto di Laboratorio e Diagnostica accanto agli altri gruppi.
6. **Vetro al minimo, copertina bianca, Scuro:** azioni, sottotitoli e titoli di sezione.
7. **Casi particolari:** avviso offline che entra ed esce, registro di Soloist, Copia in Account e in Ricerca, licenze aperte e chiuse, «Riduci trasparenza».

## Verdetti

- **Pronto per una prova sul telefono? Sì.** Conviene correggere prima i punti 1, 3 e 4, che sono piccoli. Altrimenti Alessio rivedrebbe due riquadri grigi e una gerarchia piatta già spiegati qui.
- **Pronto da unire? Da unire dopo i ritocchi.** Servono i punti 1, 3 e 4, una decisione sul punto 2 almeno per il rosso, e il sì di Alessio sul bordo dei gruppi in Chiaro. La struttura è giusta e non va rifatta.
