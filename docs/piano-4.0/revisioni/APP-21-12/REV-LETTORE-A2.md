# Revisione A2 · Il lettore dopo le correzioni (A-1…A-21)

Ramo `t3/fluidify-lettore-21-12` fino a `39898fe0`, engine `03473870`. Il ramo intanto è arrivato a `1587de63`, che aggiunge solo le immagini per Alessio: il codice è lo stesso.

## Giudizio: da correggere prima di unire

Quasi tutto è chiuso bene. Restano quattro difetti, tutti piccoli da correggere:

1. **Telefono girato: il tasto dei dispositivi è finito in mezzo allo schermo.** Si vede nelle immagini dell'autore.
2. **Pagine AirPods: le azioni sono scritte col colore meno leggibile**, quello pensato per barre e icone.
3. **Nel lettore le parole colorate e la barra non tengono conto dell'aura:** il nome della cassa scende a 3,4 e la barra a 2,2.
4. **Quando arriva un Canvas l'aura sparisce in un fotogramma.** Con le copertine chiare in scuro la pagina si schiarisce di colpo.

Prima di mostrarla ad Alessio va rifatta anche `pagina-bianca.png`: il grigio che mostra non è quello del resto dell'app (capitolo 4).

**Come ho lavorato.** Ho compilato le vere funzioni dei colori fuori dal progetto. Le ho provate su 40 copertine mie, a più colori, nei tre temi, guardando la pagina punto per punto. L'aura l'ho ridisegnata io seguendo `CoverAura`, in 24–30 momenti del giro. Non ho lanciato prove, Gradle o dispositivi.

*Contrasto:* 4,5 serve alle parole, 3 a icone e barre. `U/` = `app/src/main/java/dev/lelonio/square/ui/`, `P/` = `U/player/`. Conti e immagini mie: `/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-lettore-a2/`.

---

## 1. Difetti che bloccano l'unione

### N-1 · Telefono girato: il tasto dei dispositivi sta in mezzo (medio, aperto da A-2)
- **Dove:** `P/PlayerScreen.kt:2038-2067`. Immagini `orizzontale-780x360.png`, `-testo200.png`, `-coda.png` in `/home/builder/verifiche-private/fluidify-revisione-app-21-12/lettore-dopo/dopo/lettore-2112/`.
- **Passi:** gira il telefono col lettore aperto, senza Soloist.
- **Che cosa si vede:** il tasto è a 406 punti su 780, sopra la lastra dei comandi. A destra restano circa 300 punti vuoti e il titolo non è centrato. Prima era all'angolo (`dopo/adaptive-player/720x360.png`).
- **Perché:** titolo e segno di Soloist si dividono lo spazio a metà. Il segno però occupa solo ciò che gli serve, e il resto finisce in fondo alla riga. Con Soloist acceso lo spostamento è minore, ma c'è.
- **Rimedio:** titolo, capsula AirPods e segno dentro una `Row(Modifier.weight(1f))`, col tasto fuori.
- **Certezza:** certo, misurato.

### N-2 · Pagine AirPods: parole col colore delle barre (medio, aperto da A-1)
- **Dove:** `U/airpods/AirPodsSetupPages.kt:162`; il valore di serie è in `U/TabSelectionAccent.kt:223`.
- **Passi:** AirPods → «Informazioni», «Connetti», «Riprendi», permessi.
- **Che cosa si vede:** parole a 3,4–4,4 invece di 4,5. Succede in 26 copertine su 40 in chiaro, 18 in scuro, 11 in nero. Esempio: lavanda in chiaro, 3,36; col colore giusto sarebbe 4,99.
- **Perché:** `actionAccent()` ora dà il colore delle forme, se non si chiede `word = true`. Qui è rimasta la chiamata vecchia.
- **Rimedio:** `actionAccent(word = true)`. Meglio ancora togliere il valore di serie, così ogni chiamata deve scegliere.
- **Certezza:** certo. È l'unico punto che ho trovato; il contrario (icone col colore delle parole) è innocuo.

### N-3 · Nel lettore i colori non contano l'aura (medio, A-1 e A-10 chiusi solo fuori dal lettore)
- **Dove:** `U/theme/ReadableColor.kt:108-125`; si vede in `P/DevicePicker.kt:209` e `P/PlaybackScrubber.kt:61`.
- **Passi:** copertina blu o viola piena in scuro o nero, pastello in chiaro. Apri i dispositivi e aspetta che le luci passino dietro al nome.
- **Perché:** la regola conosce la pagina e il vetro. L'aura sta sopra la pagina, e la sua luce è controllata solo per le parole grigie.

| | Chiaro | Scuro | Nero |
|---|---|---|---|
| Nome della cassa sotto 4,5 | 6 su 40, minimo 3,85 | 3 su 40, minimo 3,73 | 14 su 40, minimo **3,41** |
| Barra di avanzamento sotto 3 | 5, minimo 2,52 | 3, minimo 2,61 | 8, minimo **2,24** |
| La stessa barra col colore unico di prima | 0 | 0 | 0 |
| Icona accesa sul vetro classico, sotto 3 | 4, minimo 2,7 | 4, minimo 2,5 | 9, minimo 2,2 |

- **Conferma sulle immagini dell'autore:** `telefono-dispositivi-chiaro`, verde: «Cassa in cucina» 3,9. `telefono-copertina-chiaro`, verde: barra 2,8 sulla pagina e 2,3 sulla sua pista.
- **La barra è un passo indietro:** prima usava il colore delle parole, che stacca di più, e il margine bastava anche con l'aura.
- **Rimedio:** nel lettore aggiungere le luci (`auraLight`) ai fondi di `words` e `shapes`. L'ho provato: tutti i casi tornano sopra 4,5 e 3. Il prezzo è un colore un po' più lontano dalla copertina, solo lì.
- **Certezza:** certo dal calcolo e dalle immagini. Col vetro vero l'icona può andare meglio.

### N-4 · Lampo quando il Canvas arriva (medio, in parte aperto da A-5)
- **Dove:** `P/PlayerScreen.kt:606`.
- **Passi:** tema scuro, copertina bianca, crema o pastello, brano con Canvas. Guarda il bordo della copertina circa due secondi dopo l'inizio.
- **Che cosa si vede:** le ombre spariscono in un fotogramma e la pagina passa da circa `#262626` a `#4d4d4d`, quasi 4 volte più luminosa. Il filmato compare solo dopo.
- **Perché:** l'aura si toglie quando si conosce l'indirizzo del Canvas, non quando c'è l'immagine.
- **Quanto:** il salto supera il 10% ammesso dalla prova dell'autore per la fine del filmato. Con le copertine scure c'era già, al contrario: la pagina si spegneva. Con quelle chiare l'hanno portato le ombre nuove.
- **Rimedio:** tenere `CoverAura` finché il filmato non è tutto visibile, poi toglierla. Sta già sotto di lui.
- **Certezza:** certo dal codice; l'entità è dal calcolo.

---

## 2. Difetti che possono aspettare

| N. | Dove | Passi e che cosa si vede | Rimedio | Certezza |
|---|---|---|---|---|
| N-5 | `U/theme/PictureTone.kt:121-129` | **Con le copertine chiare il tema Scuro è più scuro del Nero.** Nelle immagini `telefono-copertina-scuro` e `-nero`: luminosità 0,020 contro 0,039 (bianca), 0,014 contro 0,029 (rosa), 0,017 contro 0,032 (verde). In scuro l'aura diventa ombra, in nero resta luce. | Dipende dalla scelta 2 di Alessio. Se resta A, ombre più leggere | misurato |
| N-6 | `P/AdaptivePlayerLayout.kt:37` | **Schermo diviso su un S25: Play non è intero.** Girato, ogni metà è circa 385 dp, sotto i 400 richiesti: torna la disposizione verticale e Play è tutto fuori vista. In verticale (circa 360×354) se ne vede metà. Bisogna scorrere. | Soglia a 360 dp; per la finestra stretta e bassa, copertina via prima di Play | dal calcolo |
| N-7 | `U/SquareApp.kt:986` | **Nessuna prova protegge il collegamento più importante.** La misura della copertina arriva a tutta l'app da questa riga sola. Toglierla riapre A-1, A-3, A-5, A-6 e A-18 senza far cadere niente: le prove se la danno da sole. | Una prova che passa dalla radice | certo |
| N-8 | `P/GlassSurface.kt:123`, `U/components/GlassButton.kt:212` | **A-8 vale solo per i tasti tondi.** Col vetro nuovo le capsule di titolo e verso passano da «misura da sola» a «tinta fissa» nel primo fotogramma, e tornano indietro nell'ultimo. Circa 12 livelli su 255 in scuro. | Dire `Neutral` anche in `towards` finché non è tutta scura | certo il cambio, da vedere l'effetto |
| N-9 | `P/PlayerScreen.kt:734` | Avanti nel mezzo secondo in cui il Canvas sta comparendo: il filmato salta da quasi invisibile a pieno, con il velo ancora a metà. | Tenere l'opacità raggiunta invece di tornare a 1 | certo dal codice, raro. C'era già |
| N-10 | `P/CoverAura.kt:121` | Android 8–11: la sfocatura lì non esiste. Le ombre nuove diventano bande scure col bordo netto (circa 25 livelli in 6 dp) e tondi scuri. Con le copertine chiare prima non si vedevano. | Sotto Android 12 solo le tre luci larghe | certo dal codice, da vedere |
| N-11 | `P/NowPlayingPanel.kt:642` | Pannello laterale del tablet: a fine Canvas il filmato è sostituito dalla copertina in un fotogramma. A-4 è corretto solo nel lettore. | Stesso trattamento | certo. C'era già |
| N-12 | `U/theme/ArtworkGroupColors.kt:42,48` | A-18: il calcolo ora è giusto, ma la soglia nuova (5,75) in chiaro non si raggiunge quasi mai. Impostazioni, Libreria e Cronologia restano sul testo più forte in 40 copertine su 40 in chiaro e 28 in scuro. La differenza con le altre pagine è ancora lì. | Decidere se è voluta e scriverlo | certo |
| N-13 | `P/CanvasSurface.kt:227` | Tre letture in 4,1 secondi: se un Canvas di 8 secondi diventa bianco alla fine, il vetro classico resta leggero. | Terza lettura più tardi | certo, raro |
| N-14 | `P/PlayerScreen.kt:538, 547, 751` | Il filmato che esce avvisa ancora «sono pronto», e l'avviso vale per il brano dopo. Se non ha Canvas, la luce a ritmo può restare in basso per tutto il brano. | Controllare che l'avviso sia del filmato attuale | probabile. C'era già |
| N-15 | `P/PlayerScreen.kt:1475` | Telefono da 320 dp girato, coi gesti e testo al 200%: Play perde 8 dp. | Titolo un corpo più piccolo lì | dal calcolo |

Due precisazioni sul rapporto dell'autore:
- «Tasti più vicini alla copertina» vale per barre e icone. I tasti pieni dell'engine usano ancora il colore delle parole.
- Il caso del fotogramma vuoto non riguarda solo i Canvas (capitolo 3).

---

## 3. Che cosa hanno aperto le correzioni: le risposte

**I due colori vicini.** Non stonano: stessa tinta, distanza media 0,05–0,07 e massima 0,13. Si toccano nella riga della cassa (nome e volume) e nel mini lettore. Con copertine grigie, bianche o nere la barra e il volume restano grigi accanto a nome e cuore viola (`telefono-dispositivi-scuro`, primi due riquadri).

**L'aura.** Le parole piccole restano leggibili: almeno 4,6 in tutti i 120 casi. In scuro si vedono tre tondi scuri: a me sembrano macchie, e con «Rimuovi animazioni» o in pausa restano fermi (`aura-tema-scuro.png` nella mia cartella). Il costo per fotogramma non cambia: i colori si calcolano solo quando cambia la copertina.

**La fine del Canvas.** Chiusa nel lettore, anche in pausa e col pannello aperto. In dieci salti in cinque secondi il lampo può capitare solo al primo: il Canvas successivo arriva almeno 1,5 secondi dopo che la musica si sente. Per lo stesso motivo la misura di un filmato non passa a quello dopo. Restano N-4 all'arrivo e N-9.

**Il fotogramma vuoto.** Dal codice non si può decidere se succede sul telefono.
- *A favore:* per quanto ne so è Android, non la prova, a dare una texture a un livello quando comincia a sfumare.
- *Contro:* lo stesso caso c'è già nell'app. Il titolo grande di playlist e album (`U/library/PlaylistScreen.kt:1237`) comincia a sfumare appena si scorre, dentro la pagina che mini lettore e barra rifrangono. Se il difetto fosse vero, sparirebbe per un istante a ogni scorrimento, e nei documenti letti nessuno lo segnala.
- *Dove può ancora succedere:* ogni volta che si apre un pannello, **anche senza Canvas**, perché la sfocatura prende tutto il fondo del lettore. Senza Canvas mancherebbe l'aura per un fotogramma.
- *Prova rapida:* registrare a rallentatore l'inizio dello scorrimento in una playlist, poi l'apertura della coda.

**Orizzontale.** Play è intero in tutte le finestre dichiarate dall'autore, dal conto delle altezze. Fuori restano N-6 e N-15.

**La misura del filmato.** Tre letture invece di nove, sempre sul filo dell'interfaccia. Si rifà solo alla ripresa o riaprendo il lettore. Il costo vero va misurato sul telefono.

**Il posto del verso.** In dieci cambi fra brani col testo sincronizzato la copertina non si muove. Si sposta di circa 27 dp solo quando si passa a un brano senza testo, o viceversa. Nelle pause oltre 1,4 secondi dopo un verso lungo si sposta di 12 o 24 dp: è quello che chiedeva A-13.

**Animazioni ridotte, TalkBack, trasparenza ridotta.** Dal codice non ho trovato altro.

### Le prove dei collegamenti
- **Le tre dichiarate cadono davvero**, dal codice: guardano i pixel dello schermo. Non le ho rilanciate.
- **Che cosa non coprono:**
  - la riga di N-7;
  - la misura dei **filmati veri**: tutte le prove del Canvas usano un'immagine ferma, e il rapporto non lo dice;
  - l'aura attorno al Canvas: in quelle prove la copertina non c'è, quindi N-4 non può comparire.

### Le immagini di riferimento
Le ho guardate prima e dopo: **giuste**. I cambi sono quelli dichiarati e niente è tagliato. Non proteggono le correzioni di colore, perché non passano la misura della copertina.

### Prove da aggiungere (non eseguite)

```kotlin
// N-1: nella riga in alto il tasto dei dispositivi è l'ultimo, con e senza Soloist.
@Test fun inALowWindowTheDevicesEndTheRow() {
    var window by mutableStateOf(780 to 312)
    compose.setContent { val (w, h) = window; key(window) { Host(w, h, motion = 0f) { Screen() } } }
    for (next in listOf(780 to 312, 640 to 312, 420 to 366)) {
        compose.runOnIdle { window = next }; compose.waitForIdle()
        val host = compose.onNodeWithTag("host").box()
        assertTrue("$next", host.right - named(R.string.devices).box().right <= 40f)
    }
}

// N-3: da aggiungere dentro theAuraIsSeenOnEveryPage…, su `grounds`, per ogni copertina di InventedCovers.
// word e shape si leggono dal tema nella stessa composizione (primary e accentShape).
assertTrue("$name: parola", grounds.minOf { Oklch.contrast(word, it) } >= 4.4f)
assertTrue("$name: barra", grounds.minOf { Oklch.contrast(shape, it) } >= 2.95f)

// N-4: lettore scuro con copertina bianca (artworkUrl e LocalPageTone veri) e un Canvas che non carica mai.
@Test fun aClipOnItsWayDoesNotTakeTheAuraAway() {
    /* preparazione come aClipTakesItsVeilWithIt, con clip = null; pass(2_500) */
    val before = level(shot("arrivo-prima").at(6, 300))
    compose.runOnIdle { clip = CanvasClip("file:///manca.png", false) }
    compose.mainClock.advanceTimeByFrame(); compose.waitForIdle()
    assertEquals(before, level(shot("arrivo-dopo").at(6, 300)), 0.03f)
}
```

- **N-2:** la scritta di `SetupButton` deve avere lo stesso colore di `actionAccent(word = true)`.
- **N-6:** aggiungere 384×312 e 360×354 alle finestre di `aLowWindowKeepsPlayWhole…`.
- **N-7:** dalla radice `SquareApp`, con una copertina bianca a logo rosso, «Cancella» in Cerca deve stare almeno a 4,5.

---

## 4. Le immagini per Alessio

Due sono state rifatte mentre lavoravo (04:16), con una terza strada «C». Ho giudicato quelle nuove. Misura giusta (360×780) e copertine credibili in tutte.

| Immagine | Onesta? | Che cosa dire ad Alessio |
|---|---|---|
| `colore.png` | **Sì** | In chiaro A e B sono quasi uguali. Se sceglie B, nel lettore, con alcune copertine, le parole sopra l'aura possono scendere fra 2 e 3: va corretto prima N-3 |
| `aura.png` | **Sì.** Ho rimisurato nomi e minuti: tornano | A è circa 4 volte più scura di B con gialla e verde acqua. Con A il tema Scuro diventa più scuro del Nero (N-5). C va bene solo con la copertina in vista: con coda, testo o dispositivi aperti le parole starebbero sulla parte viva, a circa 2 con gialla e verde acqua |
| `pagina-bianca.png` | **No, da rifare** | Ci sono dentro anche le ombre della scelta 2. Il grigio di A è in media 4–5 volte più scuro del `#4d4d4d` che si vede in Home, Cerca e Libreria. Anche B è 3 volte più scuro del vero. Mostrare Home o Cerca, e chiedere questa **dopo** la scelta 2 |
| `canvas-bianco.png` | **Sì.** I numeri tornano | Con A anche la barra si confonde col filmato (1,03): si distingue solo per la tinta. Con B 2,8, con C 3,1 |

---

## 5. Punto per punto

| Punto | Stato | Nota |
|---|---|---|
| A-1 | **in parte** | Pagina e vetro: 120 casi su 120 a posto, minimo 4,52. Restano N-2 e N-3 |
| A-2 | chiuso | ma ha aperto N-1 |
| A-3 | chiuso | la pastiglia stacca almeno 1,29 su tutte le immagini |
| A-4 | chiuso nel lettore | restano N-9 e il tablet, N-11 |
| A-5 | chiuso | l'aura si vede sempre; ha aperto N-4, N-5 e N-10 |
| A-6 | chiuso | almeno 1,20 sulla pagina e 1,17 nei riquadri |
| A-7 | chiuso | resta il caso raro N-13 |
| A-8 | **in parte** | tasti sì, capsule no: N-8 |
| A-9 | chiuso | schede 6,5; icona accesa 3,6 e 3,2 |
| A-10 | **in parte** | senza l'aura: N-3 |
| A-11 | chiuso | nome, icona e tasto Coda; il volume resta grigio |
| A-12 | chiuso | |
| A-13 | chiuso | |
| A-14 | **in parte** | da 400 dp in su; l'S25 diviso no: N-6 |
| A-15 | chiuso | costo da misurare |
| A-16 | chiuso | dal codice |
| A-17 | chiuso | dal codice |
| A-18 | **in parte** | calcolo giusto, effetto uguale a prima: N-12 |
| A-19 | chiuso | dal codice |
| A-20 | chiuso | |
| A-21 | chiuso nel lettore | nel pannello laterale aperto a tutta larghezza l'orologio gira ancora |

---

## 6. Che cosa ho provato a rompere senza riuscirci

1. **Parole colorate e barre su pagina e vetro:** 40 copertine nei tre temi, punto per punto con la sfumatura vera del velo. Nessuna sotto soglia.
2. **La misura della copertina:** cercavo righe sottili, bolli piccoli e luci in un angolo che sfuggissero. Nessuno sfugge.
3. **Tasto secondario:** temevo che, spinto lontano dalla pagina, sparisse nei riquadri o sembrasse il tasto principale. Resta distinto da tutti e due.
4. **Parole piccole sopra l'aura:** 120 casi in 24 momenti del giro, mai sotto 4,6.
5. **Fine del Canvas in pausa e subito Play:** filmato che schiarisce e sfuma insieme, nessun lampo.
6. **Fine del Canvas col pannello aperto:** il velo resta attaccato al filmato.
7. **Velo doppio o rimasto:** quando il filmato è tutto presente si disegna direttamente, e i conti coincidono.
8. **Chiudere il lettore col Canvas in tema chiaro:** temevo scritte bianche su pagina chiara, ma la pagina resta scura.
9. **Dieci salti veloci:** nessun secondo Canvas arriva in tempo per accavallarsi.
10. **Posto del verso:** ho cercato un istante senza testo e senza attesa che lo chiudesse fra due brani. Non c'è: il cambio avviene nella stessa composizione.
11. **Ombra dietro alle schede:** non resta dopo il Canvas, e in chiaro è spenta.
12. **Finestra stretta con la coda aperta:** i comandi nascosti non si toccano e non si leggono.
13. **Titolo di 60 lettere e testo al 200% a 360 dp:** restano 32 dp sotto Play con le barre di sistema.
14. **Android 8–11, dissolvenze disegnate:** funzionano anche lì (dal codice).

**Non verificato:** vetro vero, Canvas veri, costo reale, le prove (non rilanciate), tablet in finestra oltre al calcolo.

---

## 7. Da guardare sui dispositivi

**Telefono**
1. Girato, con e senza Soloist: il tasto dei dispositivi è all'angolo?
2. Schermo diviso, in verticale e girato: Play si vede intero?
3. Copertina bianca o pastello in scuro, brano con Canvas: guarda la pagina nei primi tre secondi.
4. A rallentatore: iniziare a scorrere una playlist (il titolo manca per un istante?), poi aprire la coda con e senza Canvas (manca il fondo?).
5. Copertina blu o viola in nero: nome della cassa e barra per un minuto.
6. La stessa copertina bianca in Scuro e in Nero: quale sembra più scuro?
7. Capsula del titolo quando arriva e quando finisce un Canvas: scatto?
8. AirPods → Informazioni e Connetti con copertina pastello, in chiaro.
9. Fotogrammi persi 0,7, 2,4 e 4,1 secondi dopo l'inizio di un Canvas.
10. Se c'è un Android 8–11: l'aura con una copertina chiara.

**Tablet**
1. Fine del Canvas nel pannello laterale.
2. Finestra ridimensionata attorno a 400 dp di larghezza.
3. Dieci brani misti, con e senza testo: quanto si muove la copertina.

---

Copia del rapporto: `/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-LETTORE-A2.md`

---

**Orchestratore (22/12, 05:2x):** N-1, N-2 e N-4 ricontrollati nel codice. N-1…N-4 e quasi tutti gli altri all'autore; N-5 e N-10 dopo la scelta di Alessio sull'aura; `pagina-bianca.png` da rifare con Home o Cerca.
