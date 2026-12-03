# Richieste al Fluid Engine da Fluidify

## FY-02 · Indaco di serie condiviso

**Priorità media.** Usare lo stesso indaco delle app Pampa quando Pampa Store non dispone di una scelta di colore. La R22 espone un indaco fra gli accenti, mentre il suo marchio di serie è verde. La sostituzione del marchio di serie è prevista in F8.91, R24.

Fluidify usa nel frattempo il preset indaco già incluso nella R22, con le varianti chiara `#5856D6` e scura `#7D7AFF`. Dopo F8.91 si potrà togliere la ricerca del preset per nome e usare il marchio di serie dell’engine. Il widget usa lo stesso ripiego del telefono.

La prova sul dispositivo si fa con il lettore vuoto e senza una scelta di Pampa Store, in modalità chiara e scura. I punti del codice sono il [tema di Fluidify, riga 9](../../../app/src/main/java/dev/lelonio/square/ui/theme/FluidifyAccent.kt#L9), il [tema Wear, riga 6](../../../wear/src/main/java/dev/pampa/fluidify/wear/ui/theme/FluidifyWearBrand.kt#L6) e la [palette dell’engine, riga 152](../../../engine/engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/theme/FluidTheme.kt#L152).

## FY-03 · Colore di Pampa Store sul polso

**Priorità bassa.** Serve un modo condiviso per leggere sull’orologio il colore di ripiego del telefono quando Pampa Store è presente solo sul telefono. La 4.0 sa leggere l’aspetto dallo Store locale e ha un canale per inviare stati e azioni al polso. Il colore di ripiego non è fra i dati già sincronizzati dall’engine.

L’orologio di prova adotta l’indaco di serie. Il player al polso continua a prendere il proprio accento dalla copertina. Un’impostazione di Pampa Store sul telefono raggiunge l’app del telefono e il suo widget. Per completare la prova delle superfici al polso serve una scelta fra un supporto comune dell’engine e un piccolo ampliamento del protocollo di Fluidify.

La prova cambia il colore nello Store del telefono con il player vuoto su entrambi i dispositivi. I riferimenti sono il [tema Wear, riga 6](../../../wear/src/main/java/dev/pampa/fluidify/wear/ui/theme/FluidifyWearBrand.kt#L6), la [palette della Tile, riga 321](../../../wear/src/main/java/dev/pampa/fluidify/wear/system/PlayerTile.kt#L321) e la [scheda del ponte Wear](../../../engine/skill/fluid-engine/references/moduli/wear-sync.md).
