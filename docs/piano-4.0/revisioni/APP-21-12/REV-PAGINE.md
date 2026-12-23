# Revisione delle pagine del telefono · `87d92421`

## Giudizio: da correggere prima di unire

Il lavoro regge: 46 voci su 55 sono chiuse, la riga comune funziona in tutte le liste e 5.000 brani scorrono come prima. Restano **quattro difetti da correggere** (P1–P4), con rimedio già scritto e provato, e **una scelta da mettere nel codice** (P5), decisa oggi dopo questo commit.

- **Rapporto completo:** [REV-PAGINE.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-PAGINE.md)
- **Rimedio:** [rimedio.diff](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-pagine/rimedio.diff), 8 file. Si applica pulito a `87d92421`. Col rimedio passano 136 prove del ramo, più le 8 della scheda del brano condiviso.

## Blocca l'unione

**P1 · Lo sfondo del lettore nasce scuro a ogni apertura** (alta, certo) · `ui/SquareApp.kt:3181`
- **Passi:** apri il lettore, chiudi, riapri.
- **Si vede:** lo sfondo parte quasi nero e prende il colore della copertina in quasi un secondo (`#0f0f18` a 32 ms, `#75610f` a 1000). Prima del ramo era subito giusto, e quel lettore Alessio l'aveva approvato.
- **Stessa causa:** dopo un brano senza copertina ricompare per un attimo quella di due brani prima.
- **Immagine:** [lettore-sfondo-che-nasce.png](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-pagine/lettore-sfondo-che-nasce.png)

**P2 · Cerca: la risposta nuova si apre a metà lista** (media, certo) · `ui/search/SearchScreen.kt:164`
- **Passi:** cerca, scorri fino agli album, aggiungi una lettera.
- **Si vede:** filtri e primi brani restano fuori dallo schermo.
- **Immagine:** [cerca-dopo-una-parola.png](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-pagine/cerca-dopo-una-parola.png)

**P3 · Artisti non tondi proprio alle densità di S25 e Tab S9** (media, certo) · `SearchScreen.kt:481`, `LibraryScreen.kt:937` e `:1027`
- **Si vede:** facce coi lati piatti. In alto è piatto il 42% del lato a 420 dpi (era 24%) e il 43% a 340 dpi (era 27%).
- **Perché non si era visto:** le immagini del ramo sono fatte ad altre densità. Cerca, che prima era giusta, è peggiorata.
- **Causa:** l'engine riduce l'angolo appena sotto la metà del lato. È anche una richiesta da fare all'engine.
- **Immagine:** [artisti-non-tondi.png](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-pagine/artisti-non-tondi.png)

**P4 · Playlist, album, artista: girando il telefono la lista salta** (media, certo) · `PlaylistScreen.kt:443-445`
- **Passi:** scorri finché la testata si chiude, gira, muovi il dito.
- **Si vede:** la lista salta di tre righe (193 dp). Raddrizzando dopo aver chiuso in orizzontale, la testata resta mezza aperta, a 277 dp invece di 80. Succede anche in finestra divisa.
- **Immagini:** [playlist-girando.png](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-pagine/playlist-girando.png), [playlist-raddrizzata.png](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-pagine/playlist-raddrizzata.png)

**P5 · Le uscite in Home non sono quelle scelte** · `HomeScreen.kt:1268`
- `DECISIONI.md` (`b417cc48`) dice «B leggera», senza velo. Il ramo ha ancora il velo, più scuro di prima sulle copertine chiare: 59% sulla bianca contro 42%.
- **Attenzione nel farla** (è un calcolo mio su 39 copertine, non l'app):
  - Il colore delle parole va scelto dal punto sotto le parole, non dalla media della copertina.
  - La sola sfocatura a 40 dp lascia 11 copertine su 39 sotto il minimo. A 80 dp, coi colori portati al 70% verso la tinta media, ne restano 2.
  - Prima di Android 12 la sfocatura di sistema non c'è: lì va fatta riducendo molto la copertina.

## Può aspettare

| | Che cosa si vede | Rimedio |
|---|---|---|
| A1 media | Home e Libreria non caricate hanno ancora l'errore vecchio ([immagine](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-pagine/errori-quattro-pagine.png)) | `PageMessage`, dopo «senza rete»; non provato |
| A2 media | «Riepilogo parziale» copre titoli e numeri ([immagine](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-pagine/riepilogo-parziale-copre.png)) | Metterlo sempre sotto il mese; non provato |
| A3 bassa | Brano condiviso in finestra divisa: al 200% sparisce il nome ([immagine](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-pagine/scheda-finestra-divisa.png)) | Provato, nel diff |
| A4 bassa | Cronologia: tornando da un album si riparte dall'alto | Provato, nel diff |
| A5 bassa | «Nuova playlist» durante la copia di un album ne crea una vuota, senza dirlo | Tasto spento durante la copia; non provato |
| A6 bassa | «Brano del mese» senza «…» e senza segno di brano in corso | Riga comune |
| A7 bassa | In Cerca il filtro torna su «Tutto» a ogni lettera | Cambiarlo all'arrivo della risposta |
| A8 bassa | Contrasti poco sotto il minimo: segno «scaricato» in Cerca 2,75 (serve 3), scritta «Scaricato» 4,2 (serve 4,5) | Tabella nel rapporto |
| A9–A11 bassa | Terza riga della Cronologia tagliata al 130%; TalkBack dice solo «Altro»; numeri arrotondati male su Android 8.0 | Nel rapporto |

## Le voci

- **Chiuse:** tutte le altre assegnate. G1-29 solo dal codice; M2, G1-38 e G1-40 con piccole eccezioni (A5, A8, A11).
- **Non chiuse, o con un difetto nuovo:** G1-26 (P3), G1-44 (P1), G1-09 (P2), G1-10 (P4), G1-14 (da rifare con P5).
- **A metà:** G1-34 (A1), G1-02 (A3), B-10 (A2), G1-18 (A6).

## Differenze rimaste fra le pagine

- **Colonna sul tablet:** 720 in playlist, Cerca e artista; 760 in Cronologia, Statistiche e Impostazioni.
- **Tessere:** artista 132 con angolo 14, Home 152 con angolo 20.
- **Titoli di sezione:** aria 22 sopra e 6 sotto, nelle Impostazioni 20 e 8.
- **Titoli dei fogli:** 20 in «Aggiungi a una playlist», 17 in «Amici».
- **Margini:** 18 nell'avviso «senza rete» e 24 nella nota della Cronologia; la regola è 20.
- **Barra in alto:** fascia piena in Home, sfocata altrove, quasi assente in Libreria. C'era già prima, ma è quella che si nota di più.
- **Volute:** titoli 28 in Home e 17 altrove; barra chiusa delle playlist e scaffali sul tablet (R40).

## Come unire

1. Applica il rimedio e P5.
2. **Con `t3/fluidify-4`** (`b417cc48`): nessun conflitto.
3. **Con «senza rete»** (`1f2d25d8`): un conflitto, in `SquareApp.kt`, nella chiamata a `PlaylistScreen`. Tieni `onLeaveOffline = leaveOffline`, `trackDownload = trackDownload`, `releaseDate = trackReleaseDate` e `onRetry`.
4. **Trappola:** `LibraryScreen.kt` si unisce senza conflitto, ma la Libreria smette di dire «Senza rete». Nei due punti (righe 577 e 650 del file unito) serve `if (networkLine != null || needsKey) item(`. Provato: 23 prove su 23.
5. Togli nelle 8 lingue sei frasi non più usate, rimaste dalle Impostazioni, altrimenti cade `AppStringsTest`. L'elenco è nel rapporto.

Ho unito i tre rami in una copia, con una versione di «senza rete» più avanti di quella pubblicata (`9f1c56b5`), e l'app compila. Su 143 prove ne cade una, per i tempi del banco di quel ramo; l'autore la sta già correggendo.

## Prove e immagini delle scelte

- **Prove:** ho rimesso 27 difetti veri, 16 visti e 11 no. Il buco più grande: togliendo «…» e menu da Cronologia e Statistiche non cade niente. Nemmeno P1–P4 avevano una prova.
- **`pagine-filtri.png`:** onesta.
- **`pagine-uscite.png`:** non realistica.
- **`pagine-uscite-2.png`:** onesta, ma «il velo non serve mai» vale solo per le otto copertine mostrate.

## Ho provato a rompere, senza riuscirci

- 5.000 brani (12,2–12,5 ms a fotogramma, prima 12,1–12,2); lo stesso brano tre volte; playlist doppie nel foglio.
- Un ascolto nuovo mentre si scorre la Cronologia.
- «…» che ruba il tocco, pressione lunga, menu giusti per lista, brano non disponibile.
- TalkBack: una riga, una voce.
- 39 copertine nei tre temi, titoli su bianco e nero.
- Android 8, 9 e 11; animazioni ridotte; tasti e fogli col telefono girato.
- Cambio di account in Cerca e Cronologia; frasi nelle 8 lingue dopo l'unione.
- Circa 140 immagini del ramo aperte.

**Non verificato:** apparecchi veri, voce di TalkBack, movimento e sfocatura dal vero, tastiera vera, «Nuova playlist» con un account vero.

## Da guardare dal vero

- **Telefono:** lettore aperto tre volte; artisti tondi; Cerca scorsa e poi una parola in più; playlist scorsa e girata; uscite con copertine chiare e a più colori; Statistiche; Cronologia → «…» → album → indietro; «Nuova playlist»; finestra divisa con un link.
- **Tablet:** filtro «Artisti»; larghezza di playlist e Cronologia; fascia in alto della Home di notte; filtri col pannello aperto.

Il progetto non è stato toccato e le mie copie temporanee sono cancellate.

---

**Orchestratore (23/12):** tutto all'autore, P1 per primo. La trappola dell'unione in `LibraryScreen` passata all'autore di «senza rete».
