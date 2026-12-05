# Richieste al Fluid Engine da Fluidify

## FY-02 · Iris, il colore di serie condiviso

**Priorità media.** Usare lo stesso colore delle app Pampa quando Pampa Store non dispone di una scelta di colore. La R25 ha introdotto il marchio comune F8.91 con `#504CC7` in chiaro e `#8A89E2` in scuro. Dalla [R28](R28.md) si chiama Iris.

**Chiusa con la R25** (vedi [R25.md](R25.md)): telefono, widget e orologio partono da `FluidDefaultBrand`. Prima Fluidify usava il preset indaco della R22, con `#5856D6` in chiaro e `#7D7AFF` in scuro. Il widget legge lo stesso marchio del telefono.

La prova sul dispositivo si fa con il lettore vuoto e senza una scelta di Pampa Store, in modalità chiara e scura. I punti del codice sono il [tema di Fluidify](../../../app/src/main/java/dev/lelonio/square/ui/theme/FluidifyAccent.kt), il [tema Wear](../../../wear/src/main/java/dev/pampa/fluidify/wear/ui/theme/FluidifyWearBrand.kt) e la [palette dell’engine](../../../engine/engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/theme/FluidTheme.kt).

## FY-03 · Colore di Pampa Store sul polso

**Ritirata il 3 dicembre.** Alessio ha scelto il colore di serie al polso a lettore vuoto, oggi Iris. Quando c’è un brano, il lettore Wear usa il colore della copertina. Il colore scelto in Pampa Store riguarda il telefono e il suo widget.
