# Revisione A · Tema, colori, aura, vetro sulle foto, lettore, Wrapped

Ramo `t3/fluidify-lettore-21-12` fino a `09e4b6f4`, contro la base `52f60cfa`; engine `03473870`. Ho letto il codice, guardato le immagini prima e dopo e rifatto i conti dei colori su 26 copertine inventate e sui 4096 colori. Niente Gradle, niente telefono, niente modifiche al progetto.

## Giudizio: pronto con ritocchi

I difetti gravi di partenza sono chiusi davvero: barra nera, foglio bianco, vetro bianco sotto Android 12, video tagliato, comandi che saltano sul tablet. Alcune promesse però sono vere solo a metà. Prima di unire correggerei i punti 1–6.

1. **«Colori sempre leggibili» vale solo per copertine di un colore solo.** Su 26 copertine la parola colorata resta sotto 4,5:1 in 11 casi in chiaro e in 9 in scuro. In chiaro quattro sono peggio di prima.
2. **Telefono in orizzontale con AirPods e Soloist insieme:** Play è di nuovo tagliato.
3. **Copertina bianca in scuro:** la pastiglia della scheda scelta è sparita, perché ha lo stesso grigio della barra.
4. **Quando un Canvas finisce, il velo sparisce di colpo:** un lampo chiaro ogni volta che si lascia un brano con Canvas.
5. **L'aura scompare del tutto** con le copertine in tinta unita chiara (in scuro) o scura (in chiaro).
6. **Il tasto secondario sulla pagina** torna senza forma con molte copertine.

*Come leggere i numeri.* Contrasto: 1 = invisibile; 4,5 serve alle parole, 3 alle icone. I conti usano il vetro «classico», come quelli dell'autore: il vetro vero del telefono non l'ha visto nessuno dei due.

*File.* `U/` = `app/src/main/java/dev/lelonio/square/ui/`; `P/` = `U/player/`. Le mie immagini e i conti sono in `/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-lettore-a/`. Quelle dell'autore sono in `/home/builder/verifiche-private/fluidify-revisione-app-21-12/lettore-dopo/dopo/lettore-2112/`.

---

## 1. Difetti

### Medi: da correggere prima di unire

**A-1 · La parola colorata non si legge su molte copertine vere.** `U/theme/ReadableColor.kt:72-82`; usata in `U/theme/Theme.kt:280-286`.
- **Passi:** copertina bianca con un logo rosso, tema scuro. Apri Cerca e guarda «Cancella», oppure i dispositivi nel lettore.
- **Che cosa si vede:** parola corallo su grigio, 3,0:1.
- **Perché:** la regola immagina che tutta la copertina sia del colore scelto, ma la pagina vera è fatta delle altre zone. In più controlla il velo solo a metà altezza, e in alto il velo è più leggero.
- **Quanto:**

| Copertina | Tema | Colore | Prima → adesso, zona peggiore |
|---|---|---|---|
| bianca, logo rosso | scuro | `#ff675e` | 1,4 → **3,0** |
| cornice bianca, foto blu | scuro | `#6d93da` | 1,3 → **2,7** |
| metà bianca, metà nera | scuro | `#8f8f8f` | 2,3 → **2,6** |
| cielo e mare | chiaro | `#4a667b` | 4,9 → **3,4**, peggiorata |
| crema, volto scuro | chiaro | `#6a624d` | 6,7 → **3,4**, peggiorata |
| foto cupa, luce in un angolo | chiaro | `#6f6145` | 5,3 → **3,4**, peggiorata |
| neon viola e verde | chiaro | `#127300` | 5,9 → **3,9**, peggiorata |

- **Anche a tinta unita la promessa non regge in alto nella pagina.** Sotto 4,5 c'è il 54% dei 4096 colori in chiaro (minimo 3,9) e il 58% in scuro (minimo 3,4). In nero è l'1%. Sulle 26 copertine, in nero, i casi sotto 4,5 sono 5.
- **Rimedio:** passare ad `accentGrounds` la misura vera (`PictureTone`, già letta insieme al colore), con tutti e tre i punti del velo e il vetro sopra ciascuno. Ho provato il conto: tutte e 26 arrivano a 4,6. Il prezzo è che i colori si allontanano di più dalla copertina: il rosso diventa rosa `#ffa99f` (domanda 1).
- **Certezza:** certo dal calcolo.

**A-2 · Orizzontale: Play tagliato con AirPods e Soloist.** `P/PlayerScreen.kt:812, 2031-2045`; `P/AdaptivePlayerLayout.kt:94-105`.
- **Passi:** telefono da 360 dp di lato corto girato, AirPods collegati, Soloist che suona.
- **Che cosa si vede:** Play perde circa 23 dp su 76; per vederlo intero bisogna scorrere la lastra.
- **Perché:** la lastra è alta 259 dp e Play finisce a 197 (misurato su `orizzontale-780x360`). Tolte le barre di sistema (circa 48) e la fila in alto (60) restano 252. La capsula AirPods aggiunge una riga da 48, il segno di Soloist circa 30: ne restano 174.
- **Altri casi:** con i soli AirPods, Play è intero ma la fila Coda, Testo e Info è fuori vista. Con testo da 150% e un titolo su due righe Play esce di nuovo.
- **La prova non lo vede:** usa 720×360 senza barre, senza AirPods e senza segno. Per le lettere grandi controlla solo quale disposizione viene scelta.
- **Rimedio:** in orizzontale mettere AirPods e segno sulla riga del titolo in alto, oppure dentro la lastra; titolo sempre su una riga.
- **Certezza:** certo dal calcolo; l'altezza delle barre va vista sul telefono.

**A-3 · La scheda scelta non si distingue con una copertina bianca in scuro.** Immagine `telefono-info-scuro.png`, primo riquadro; ingrandita in `schede-scuro-bianca-e-nera.png`.
- **Passi:** tema scuro, copertina bianca, lettore aperto; poi Info.
- **Che cosa si vede:** «Copertina», «Artista» e «Info» scelte non hanno più la pastiglia. Resta solo la parola un po' più chiara. Misurato: 1,54 prima, **1,03** adesso (`#636366` su `#616165`).
- **Perché:** la pagina è stata scurita, e la pista di vetro è arrivata allo stesso grigio fisso che l'engine usa per la pastiglia. Con copertina verde 1,10, rosa 1,17.
- **Rimedio:** richiesta all'engine: la pastiglia deve staccare dalla pista almeno 1,2. Nell'app, intanto, una pista un po' più scura quando il velo è stato infittito.
- **Certezza:** certo sulle immagini; col vetro vero va guardato.

**A-4 · Lampo chiaro quando il Canvas finisce (G2-19 chiuso a metà).** `P/PlayerScreen.kt:674`.
- **Passi:** brano con Canvas, premi Avanti. È più forte in pausa o con la coda aperta.
- **Che cosa si vede:** il filmato sfuma in mezzo secondo, ma il velo scuro se ne va nel primo fotogramma. Le zone in basso diventano di colpo circa 5 volte più luminose, in pausa circa 20.
- **Perché:** il velo esiste solo finché `canvas != null && canvasReady`, e al cambio brano tutti e due cadono subito. L'autore ha legato al filmato solo l'arrivo.
- **Nello stesso istante** il vetro perde la tinta scura: `LocalPictureBehind` diventa vuoto (`:797`) e `RoundGlassButton` toglie la sua senza dissolvenza (`U/components/GlassButton.kt:381`).
- **Rimedio:** mettere il velo dentro la dissolvenza, insieme al suo filmato, e tenere la misura finché il filmato non è sparito.
- **Certezza:** certo dal codice. C'era già prima, ma il rapporto lo dà per chiuso.

**A-5 · L'aura sparisce con le copertine in tinta unita.** `U/theme/PictureTone.kt` (`quietLight`), `P/CoverAura.kt:51-53`; si vede in `telefono-copertina-scuro` e `-chiaro`.
- **Che cosa si vede:** dietro al lettore un colore piatto e fermo.
- **Perché:** la luce viene portata allo stesso identico limite della pagina, quindi ha lo stesso colore. Una differenza si nota da circa 0,02 in su:

| Copertina | Tema | Prima → adesso |
|---|---|---|
| bianca, gialla, ciano, lime | scuro | 0,21–0,24 → **0,000** |
| pastello rosa, pastello menta | scuro | 0,22–0,23 → **0,004 e 0,002** |
| nera, blu notte | chiaro | 0,31 e 0,30 → **0,000 e 0,001** |
| rossa, verde bosco | chiaro | 0,21 → **0,007 e 0,011** |

- Sulle copertine con più colori resta, ma spesso ridotta a un terzo o meno.
- Il rapporto dice «più scura di prima»; in questi casi non c'è proprio.
- **Rimedio:** quando la luce coincide con la pagina, muoverla dalla parte che non toglie leggibilità: ombre più scure in scuro, luci più chiare in chiaro.
- **Certezza:** certo dal calcolo, confermato dalle immagini.

**A-6 · Il tasto secondario sparisce sulla pagina (G3b-05 chiuso a metà).** `U/theme/Theme.kt:342-364`.
- **Passi:** AirPods → «Disconnetti» (`U/airpods/AirPodsMainPage.kt:110`), con copertina bianca in scuro o nera in chiaro.
- **Che cosa si vede:** tasto `#4d4d4e` su pagina `#4d4d4d`, contrasto **1,00** (prima 1,17–1,25). Con copertina nera in chiaro **1,08** (prima 1,5–1,8).
- **Perché:** la tinta è confrontata con pagina, foglio e riquadro **senza** copertina sotto.
- **Quanto spesso:** sotto 1,1 in alto o a metà pagina, sui 4096 colori: chiaro 21% → 56%, scuro 0 → 39%, nero 0 → 62%.
- **Dove pesa:** pochi punti, perché quasi tutti gli altri tasti di questo tipo stanno in fogli o riquadri, dove la forma c'è.
- **Rimedio:** aggiungere ai fondi la pagina sotto il velo, oppure un filo di bordo.
- **Certezza:** certo dal calcolo.

### Medi o bassi: si possono fare subito dopo

| N. | Dove | Passi e che cosa si vede | Rimedio | Certezza |
|---|---|---|---|---|
| A-7 | `P/CanvasSurface.kt:158-173` | Apri il lettore **in pausa** su un Canvas che comincia scuro e poi diventa bianco: le nove letture guardano nove volte lo stesso fotogramma e finiscono. Premi Play: il vetro resta leggero per tutto il brano. | Contare solo le letture fatte mentre suona; rifarle alla ripresa | certo dal codice |
| A-8 | `U/components/GlassButton.kt:196-216, 381-387` | La tinta densa è decisa sulla pellicola del vetro classico. Nel vetro nuovo quella pellicola non viene dipinta, e il tasto cambia già lato da solo. Appena serve un po' di tinta, l'app ne passa una «fissa»: il tasto cambia materiale in un fotogramma invece che in dissolvenza. | Decidere una volta per Canvas e misurare sul vetro vero | il cambio di modo è certo; l'effetto è probabile, da vedere sul telefono |
| A-9 | `canvas-scuro.png`, primo riquadro | Canvas bianco in scuro, ancora sotto soglia **sul vetro**: schede «Testo» e «Info» 3,0; icona accesa dei dispositivi **1,8** (2,0 col Canvas rosa). Fuori dal vetro: nome in alto 1,9, minuti 1,9 (l'autore dice 2,0–2,5). | Tinta densa anche per le schede; icona accesa in inchiostro sopra un Canvas chiaro | misurato |
| A-10 | `P/PlayerScreen.kt:2023, 2622` | Anche senza Canvas l'icona dei dispositivi accesa è 2,8 (rosa) e 3,0 (bianca), in scuro. Il vetro dei tasti non è fra i fondi della regola. | Aggiungerlo ai fondi | misurato |
| A-11 | `P/DevicePicker.kt:199`; `P/PlayerScreen.kt:2665` | Copertina nera in scuro, o bianca in chiaro: il dispositivo **attivo** è più grigio degli altri e sembra spento (`telefono-dispositivi-scuro`, secondo riquadro). Lo stesso per il tasto Coda acceso: 3,0 contro 11,3 di Radio (`telefono-coda-scuro`). | `actionAccent()`, già usato per il cuore e sul tablet | misurato |
| A-12 | `P/SungLine.kt:216-218`; `P/PlayerLyrics.kt:36` | A ogni cambio brano il posto del verso si chiude e si riapre poco dopo, quando arriva il testo nuovo. La copertina si muove due volte anche fra due brani col testo sincronizzato. | Tenere il posto mentre il testo nuovo si carica (`lyricsLoading`) | certo |
| A-13 | `P/SungLine.kt:106-120, 152` | Pausa strumentale dopo un verso lungo: resta un vuoto alto come quel verso, fino a tre righe. | Nelle pause tornare a una riga, con la molla | certo |
| A-14 | `P/AdaptivePlayerLayout.kt:32-36` | Finestra divisa in orizzontale (circa 420×390), o telefono da 320 dp girato con i tre tasti (520 utili): si torna alla disposizione vecchia, col Play tagliato. | Due colonne da circa 400 dp quando l'altezza è sotto 480 | certo per la scelta; il taglio dal calcolo |
| A-15 | `P/CanvasSurface.kt:164` | `TextureView.getBitmap` lavora sul **filo dell'interfaccia** e aspetta la scheda grafica, nove volte nei primi otto secondi, la prima mentre il Canvas compare. Il commento («nothing to read back from the graphics chip») è sbagliato: è proprio una rilettura. | Meno letture, mai durante la comparsa; misurare i fotogrammi persi | certo il filo, da misurare il costo |
| A-16 | `P/NowPlayingPanel.kt:285, 984` | Pannello del tablet: la misura non conta la sfumatura scura già presente in basso, quindi il vetro si scurisce anche dove si leggeva. Va contro «solo dove si legge male». | Passare la misura sotto la sfumatura, come nel lettore | certo |
| A-17 | `U/SquareApp.kt:2737, 2768` | Con un video acceso, la copia del mini lettore che cresce usa ancora lo stato vecchio: Avanti si spegne per un istante all'apertura. | `playerState` anche lì | certo dal codice |
| A-18 | `U/theme/ArtworkGroupColors.kt:20` | Impostazioni, Libreria e Cronologia calcolano ancora il testo secondario sul velo di prima. Restano sull'inchiostro rinforzato (85%) mentre le altre pagine usano 66%. `SettingsGlassTest` prova la pagina vecchia. | Passare anche lì il velo nuovo | certo |
| A-19 | `U/SquareApp.kt:3674`; `U/airpods/AirPodsPlayerSettingsOverlay.kt:47` | Due ospiti di fogli non hanno `ModalGround`. Oggi mostrano solo avvisi, quindi non si vede niente; un foglio con sfumatura avrebbe di nuovo la fascia nera. | Avvolgere anche questi | certo, senza effetto oggi |
| A-20 | `P/PlayerScreen.kt:1449-1457` | Tablet, fra due versi: per TalkBack resta un tasto senza nome. Succedeva già. | Nome «Testo», o niente tasto quando è vuoto | certo |
| A-21 | `P/SungLine.kt:207` | Con la coda aperta il verso non si vede, ma il suo orologio gira a ogni fotogramma. Succedeva già; ora capita con più pannelli. | Passare anche `wanted` all'orologio | certo |

---

## 2. Chi legge i ruoli cambiati

Valori di adesso, senza copertina:

| Ruolo | Chiaro | Scuro | Nero |
|---|---|---|---|
| pagina | `#f1f2f6` | `#0a0a0c` | `#000000` |
| `surface` | `#f9f9fb` | `#232324` | `#1a1a1a` |
| `surfaceVariant` | `#fbfbfc` | `#313133` | `#292929` |
| riquadro | `#e3e0e8` | `#28262c` | `#111112` |
| `primaryContainer` (Iris) | `#cccceb` | `#353352` | `#282741` |

**Nell'app `surface` e `surfaceVariant` non li legge più nessuna pagina**; `surface` serve solo a `ModalGround`. Nell'engine, fra i pezzi che l'app usa davvero:

| Chi legge | Che cosa si vede adesso | Problemi |
|---|---|---|
| Barre di avanzamento (mini, «Aggiungi», orologio) | Colore della copertina nei tre temi | nessuno |
| Fogli a tutta altezza | Chiaro quasi bianco, scuro grigio, nero grigio scurissimo | nessuno; dissolvenza in fondo corretta, controllata al pixel |
| Ripiego del vetro sotto Android 12: barre, mini, tasti, fogli | Lastra quasi piena del colore di `surface`, scritte almeno 4,5:1 | È opaca, ma lo era già (bianca) |
| Ripiego delle schede e dei riquadri sotto Android 12 | Colore del riquadro | nessuno |
| «Riduci trasparenza» | Riquadri pieni; in nero 17 su 255 | In nero stacca poco (1,11), ma si vede |
| Vetro «classico» dipinto | In scuro da bianco 18% a grigio | da guardare |
| Croce della ricerca e dei campi di testo | Segno `surface` su disco grigio: 2,3 chiaro, 2,6 scuro, 2,2 nero | Meglio di prima, ancora sotto 3: richiesta all'engine |
| «Soloist è pronto», onda | Ora capisce di essere in scuro | da guardare |
| Volti degli amici in Home | Anello pieno di 1,5 dp | Su una pagina chiara in scuro è un cerchietto scuro |
| Azioni di scorrimento nelle righe | Solo il colore del segno | nessuno: la riga resta trasparente (`seeThroughSwipe`) |
| Pagine a scheda | Ombra grigia in scuro | da guardare |
| Menu a scelta, avvisi, grafici, etichette | Solo conti di contrasto, ora giusti | nessuno |
| `surfaceVariant` (codice nelle note, allegati) | Non usati dalle pagine dell'app | nessuno |
| `primaryContainer`: tasto secondario | Forma piena nei fogli e nei riquadri | sulla pagina con copertina: A-6 |
| `primaryContainer`: opzione AirPods scelta | Tinta più bordo | nessuno |

**Vetro diventato lastra:** nessun caso nuovo. Le pagine non dipingono `surface`: usano il fondo passato a mano.
**Spariti perché uguali al fondo:** la pastiglia delle schede (A-3), l'aura (A-5), il tasto secondario sulla pagina (A-6).

---

## 3. Gusto e fedeltà: le 26 copertine

Nei fogli `copertine-scuro.png` e `copertine-chiaro.png` ci sono 24 copertine: riga sopra prima, riga sotto dopo.

- **Parole piccole: promessa mantenuta.** Almeno 4,5:1 nella zona peggiore di tutte e 26, nei tre temi.
- **Quanto si scurisce.** Copertina bianca in scuro: in alto da `#8c8c8c` a `#4d4d4d`. Con copertine chiare il velo diventa uguale da cima a metà pagina e la sfumatura quasi sparisce. In nero non cambia quasi nulla.
- **Chiaro con copertina nera:** da `#9e9e9e` a `#c2c2c2`, un grigio piatto.
- **Colori accesi in scuro:** gialli, ciano, lime e verdi restano loro. I rossi diventano corallo (`#d00018` → `#ff5950`), i blu scuri azzurri (`#1838d0` → `#628eff`).
- **Colori chiari in chiaro:** i gialli diventano oliva (`#766100`), il lime verde scuro (`#4c6d00`). È il prezzo del chiaro; erano già scuri prima.
- **Attenzione alle immagini dell'autore:** tutte le sue copertine sono di un colore solo, per questo A-1 non gli è comparso.

---

## 4. Voce per voce

| Voce | Stato | Nota |
|---|---|---|
| G2-1, G2-2, G2-3 | chiuse | G2-2 ha solo immagini, nessuna prova |
| G3-45 | chiusa | |
| G3b-05 | **chiusa in parte** | A-6 |
| Guida di Soloist | chiusa | dissolvenza verificata |
| G1-13 | **chiusa in parte** | A-1 |
| G1-38, segno «scaricato» | chiusa | sulle pagine dei dischi il minimo è 4,4 |
| G2-7 | **chiusa in parte** | coda sì; dispositivi e «suona su…»: A-1, A-10, A-11 |
| G2-18 | chiusa per le parole piccole | effetti collaterali A-3, A-5 |
| FY-67 | **chiusa in parte** | A-7, A-8, A-9, A-16 |
| G2-8, G2-9 | chiuse | |
| G2-10 | **chiusa in parte** | ferma dentro il brano, non al cambio: A-12, A-13 |
| G2-12 | chiusa | resta A-17 |
| G2-13 | **chiusa in parte** | A-2, A-14 |
| G2-14, G2-15, G2-16 | chiuse | |
| G2-17 | chiusa | |
| G2-19 | **chiusa in parte** | A-4 |
| G2-20 | chiusa | dal codice |
| G2-23, G2-36, G2-37, G2-38, G2-39 | chiuse | |
| G2-28 | chiusa | |
| G2-33 | chiusa | |
| G2-35 | chiusa | |
| G2-40 (mini, pannello, altrove) | chiusa | |
| G2-41, G2-42 | chiuse | ma con copertina bianca A-3 |
| G2-43, G2-44, G2-45, G2-46, G2-47 | chiuse | |
| G2-52 (la mia parte) | chiusa | |
| B-07 | chiusa | |
| B-12 | chiusa | |
| B-13 | chiusa | |
| Info → Crediti | chiusa | con copertina bianca la pastiglia non si vede comunque |
| Wrapped | chiusa | si tiene la tinta di Spotify; bianco o nero solo quando nient'altro si legge |

---

## 5. Le prove

- **`theAccentReadsOnEverythingItIsWrittenOn` si controlla da sola:** usa la stessa lista di fondi con cui il colore è stato scelto, quindi non può vedere A-1. Inoltre prova una pellicola nera al 30% che l'engine non usa (la sua è grigia al 48%).
- **Regole provate, collegamenti no.** Se domani qualcuno togliesse il velo nuovo da `AppBackdrop`, `quietLight` dall'aura o la misura dal Canvas, nessuna prova cadrebbe.
- **`aPhoneOnItsSideKeepsPlayWhole`:** vedi A-2.
- **Prove cambiate:** corrette. Le schede al 200% ora accettano le icone col nome, e `theThreeTabsFitEveryPhone` copre di più. Nessuna protezione persa nella mia parte.
- **Buone davvero:** barra mai nera, vetro sotto Android 12, comandi del tablet, verso e vetro, anello, lente dei Crediti.
- **Le nove immagini di riferimento** sono di ottobre e novembre, prima degli aggiornamenti dell'engine dalla R28 alla R39.1 (in `phone_dark` c'è ancora la vecchia fila di schede).
  - Contro la base differiscono fra 0,2 e 13%; questo ramo le cambia al massimo dello 0,1%.
  - Vanno rifatte tutte insieme. Finché nessuno le confronta in automatico non proteggono niente.

**Prove da aggiungere (non eseguite):**

```kotlin
// A-1 e A-6: copertine a due colori. Il fondo è quello vero, non quello della regola.
@Test fun theAccentAndTheTintAreSeenOnTheRealPage() {
    val covers = listOf( // seme, zona scura, zona chiara
        Triple(Color(0xFFE02028), Color(0xFFE99A9D), Color(0xFFFAFAFA)),
        Triple(Color(0xFFC0E0F8), Color(0xFF0F3550), Color(0xFFE4F2FB)),
        Triple(Color(0xFFF0E0C0), Color(0xFF14110E), Color(0xFFB5AA90)),
        Triple(Color(0xFFF8F8F8), Color.White, Color.White), Triple(Color.Black, Color.Black, Color.Black))
    for (side in sides) for ((seed, darkest, lightest) in covers) {
        val tone = PictureTone(darkest, lightest)
        val accent = readableColor(seed, accentGrounds(seed, side.dark, side.amoled, film(side.dark)))
        val tint = tintedFill(accent, side.dark, appGrounds(side.dark, side.amoled))
        for ((at, veil) in veilStops(!side.dark, side.amoled, veilFloor(!side.dark, tone))) {
            val page = veil.compositeOver(tone.worst(side.dark))
            assertTrue("${side.name} $seed a $at", Oklch.contrast(accent, page) >= 4.5f)
            assertTrue("tasto ${side.name} $seed a $at", Oklch.contrast(tint, page) >= 1.15f)
        }
    }
}
```

- **A-2:** `PlayerScreen` in 780×312 (barre già tolte), con AirPods, origine non vuota e segno di Soloist, a 100, 150 e 200% con un titolo di 60 lettere. Il fondo di Play non deve superare 312.
- **A-3:** lettore scuro con copertina bianca: la pastiglia scelta deve staccare dalla pista almeno 1,15.
- **A-4:** Canvas fermo bianco pronto, poi `canvas = null`: fra due fotogrammi la luminosità di un punto in basso non deve cambiare più del 10%.
- **A-7:** Canvas in pausa per dieci secondi, poi `isPlaying = true`: `onTone` deve arrivare di nuovo.

---

## 6. I rimedi attorno ai difetti dell'engine

| Rimedio | Quando l'engine corregge | Si toglie? |
|---|---|---|
| `LensAwake` | Innocuo: una misura in più | Sì, due usi e un file |
| `TabsAtRest` | Innocuo, ma copia a mano misure e trasparenze dell'engine: se quelle cambiano, le due file non combaciano più | Sì, col suo `AnimatedContent` |
| `ModalGround` | Innocuo | Sì, un punto solo |

`LensAwake` rifà il vetro delle schede due fotogrammi dopo ogni comparsa, cioè anche ogni volta che si chiude la coda: da guardare se si vede un tremolio.

---

## 7. Che cosa ho provato a rompere senza riuscirci

1. **`LensAwake` con lettere grandi su Android 14 e successivi:** temevo un salto di misura. La densità semplice usa la stessa scala non lineare (verificato nella libreria compilata).
2. **Video a tutto schermo che riprende il posto da solo:** saltando il brano si torna all'audio, quindi l'uscita resta valida.
3. **Immagine nell'immagine dopo l'uscita dal video:** ha la precedenza (dal codice).
4. **Velo contato due volte:** no; pagina, lettore e aura leggono una misura sola.
5. **Copertina che non arriva:** misura vuota, velo di serie, nessun resto della precedente.
6. **Lettura della copertina:** fuori dal filo dell'interfaccia, sulla miniatura già decodificata, una volta per copertina.
7. **Accento nero su pagina con scritte bianche:** la regola ci arriva davvero su copertine di media luminosità, ma in quel punto (barra aperta dei dischi) nessun tasto usa l'accento. Fragile, non rotto.
8. **Rotazione con un pannello aperto:** pannello e scorrimento sono conservati e il contenuto non viene ricreato (dal codice).
9. **Righe che scorrono, pagine, riquadri:** nessuna fascia opaca nuova.
10. **Anello:** ridisegna solo sé stesso, sta fermo con «Rimuovi animazioni», non entra nel segno.
11. **«Rimuovi animazioni»** su verso, pannelli del tablet, schede e video: tutto arriva subito (dal codice).
12. **Verso più lungo:** le lettere aspettano il vetro. Testo non sincronizzato: nessun posto riservato.
13. **Schede su 320, 360 e 412 dp, da 100 a 200%:** intere.
14. **Dissolvenza della guida di Soloist:** nessuna fascia nera in chiaro, scuro e nero.
15. **TalkBack sul video:** uscita con nome, comandi fissi, immagine con nome.

**Non verificato:** vetro vero, copertine e Canvas veri, velocità reale, pieghevole, chiamata e schermo spento durante il video (codice non toccato dal ramo).

---

## 8. Da guardare sui dispositivi

**Telefono (S25)**
1. Girato, con AirPods e Soloist: Play intero? Poi al 150% con un titolo lungo.
2. Copertina bianca in scuro: schede del lettore, Info → Artista e Crediti, aura.
3. Copertina bianca con logo colorato: «Cancella» in Cerca, nome della cassa attiva.
4. Avanti da un brano con Canvas, anche in pausa e con la coda aperta: lampo?
5. Canvas chiaro: i tasti cambiano vetro con uno scatto? Aprirlo anche in pausa e poi premere Play.
6. Dieci salti in cinque secondi fra copertine chiare e scure.
7. Aprire e chiudere la coda più volte: le schede tremolano?
8. AirPods → «Disconnetti» con copertina molto chiara (scuro) e molto scura (chiaro).
9. Pausa strumentale dopo un verso di tre righe.

**Tablet (Tab S9)**
1. Canvas chiaro nel pannello laterale: i tasti sono più scuri del necessario?
2. Finestra divisa in orizzontale e finestra ridimensionata a circa 420 dp.
3. TalkBack fra due versi: il tasto senza nome.
4. Dieci cambi brano col lettore aperto: quanto si muove la copertina.

---

## 9. Domande per Alessio (gusto)

1. **Colore delle parole.** Sempre leggibile anche se il rosso diventa rosa (`#ffa99f`), oppure più fedele e un po' meno leggibile? Consiglio: leggibile per le parole, più fedele per barre e icone.
2. **Aura con copertine in tinta unita.** Ombre che si muovono, come proposto in A-5, oppure ferma va bene?
3. **Pagina con copertina bianca in scuro.** Va bene il grigio `#4d4d4d`, o la preferisci più chiara con parole piccole un po' meno nette?
4. **Posto del verso.** Va bene lo spazio vuoto durante l'introduzione e le pause, o vuoi la copertina più grande finché non si canta?
5. **Canvas quasi bianco.** Scurire un po' anche il filmato, così si leggono il nome in alto e i minuti? Consiglio: sì, solo in quel caso.

---

Copia del rapporto: `/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-LETTORE-A.md`

---

**Verifica dell'orchestratore (22/12, 02:2x):** A-1, A-4, A-5 e A-6 ricontrollati nel codice e confermati. Tutto rimandato all'autore. Le domande di gusto si fanno ad Alessio di giorno, con immagini a confronto preparate dall'autore (`scelte-alessio/`).
