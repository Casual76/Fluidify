# Revisione delle pagine, secondo giro (`87d92421` → `05382a38`)

**Giudizio: niente blocca una nuova versione di prova.** P1–P5 e A1–A11 sono chiusi, salvo una coda di A5 (D5). Cinque difetti nuovi, uno medio e quattro bassi.

- Rapporto: `/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-PAGINE-2.md`
- Rimedio per D1–D4: `/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-pagine-2/rimedio-2.diff` (3 file). Si applica a `6487eb61`; col rimedio passano 122 prove dell'autore su 122.

**D1 · media, certo · `home/HomeScreen.kt:853` e `:951`.** Home: scorrendo le uscite, il nome «Fluidify» in alto si perde sulle copertine. Contrasto 2,2 in chiaro su copertina nera, 2,3 in scuro su bianca. La fascia piena è stata tolta, ma alla Home manca la sonda con cui le barre dell'engine girano titolo e striscia (`rememberFluidScrollEdgeShade`, interna): va chiesta all'engine. Intanto una sfumatura più lunga, provata, porta il caso peggiore a 7,0; è un'ombra sulle copertine, quindi va mostrata ad Alessio. Ora e icone di stato sono a posto. Immagine: `rev-pagine-2/marchio-sulle-copertine.png`.

**D2 · bassa, certo · `components/SoftCover.kt:116`.** La copertina è misurata senza il 10% per lato, ma le parole cominciano al 5–6%. Con nomi che riempiono la riga e un bordo netto vicino al lato si scende sotto 4,5: 106 copertine dure su 1.000. Con `width / 20`, provato, 7.

**D3 · bassa, certo · `SquareApp.kt:3147`.** Cambio di lingua, grandezza del testo o tema del telefono: l'attività si ricrea e lo sfondo riparte dall'alone viola per circa 600 ms. `rememberSaveable`, provato.

**D4 · bassa, certo · `SquareApp.kt:3152`.** Lettore aperto, dopo un brano senza copertina: fondo quasi nero finché la nuova non è caricata, poi scatto. Provato: l'alone resta e la copertina ne esce in dissolvenza.

**D5 · bassa, dal codice · `RootMenus.kt:380-386`.** «Nuova playlist» col foglio chiuso nel frattempo: se l'aggiunta non riesce nessuno lo dice e la playlist resta vuota. Serve un avviso; non provato.

**Ancora aperte:** coda di A5 (D5) e barra della Home (D1). Già dichiarati dall'autore: titoli lunghi delle playlist a 3,85–4,4 e «Nuova playlist» che manca nel riquadro del lettore. D1–D4 non hanno una prova.

**Provato a rompere senza riuscirci:** uscite con copertine dure e nomi lunghissimi a 360 dp col 200%, girato e tablet (minimo 4,52); copertina mancante; costo dell'inchiostro (al massimo 0,17 ms sul PC) e memoria (circa 2 MB); lettore riaperto due volte; playlist in cinque finestre fino a 411×220 e 780×180, otto giri e pagina ricreata (`collapseRange` ha un minimo di 120 dp); tema della playlist con un altro brano in corso, su 39 copertine e tre temi; il suo costo (0–10% più di prima). Dal codice: filtro di Cerca, colori di menu e fogli.

**Non verificato:** apparecchi veri, sonda dell'engine dal vivo, «Nuova playlist» con un account vero. Su Android 9 e 11 ho visto aprirsi solo due pagine su sei; su 8 tutte.

Copia comune non toccata, copie temporanee tolte.

---

**Orchestratore (24/12):** tutto all'autore, in un giro breve solo. Per D1 prima si prova il titolo delle altre pagine nella barra, che gira da solo al chiaro e allo scuro; la sfumatura sulle copertine solo se quella strada non va, e la più leggera che si legge.
