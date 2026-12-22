# G3-bis · Le immagini che nessuno aveva visto: Impostazioni, accoglienza, Soloist, AirPods, orologio

Sola lettura, 22/12/2026. Righe di codice su `origin/t3/fluidify-4` (`2c629986`): il codice è identico a quello delle immagini (`f0cbd91d`), sono cambiati solo i documenti.
Copia: [G3-bis.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/G3-bis.md)
Immagini in `/home/builder/verifiche-private/fluidify-revisione-app-21-12/immagini/G3/`; qui scrivo solo il nome.
Percorsi: `ui/` = `app/src/main/java/dev/lelonio/square/ui/`, `wear/` = `wear/src/main/java/dev/pampa/fluidify/wear/`, `E/` = `engine/engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/fluid/`, `EW/` = `engine/engine-wear/src/main/kotlin/dev/antigravity/fluidengine/wear/`.

## In breve

1. **Nessun difetto nuovo alto; 7 medi e 14 bassi.**
2. **Orologio, il bordo tondo mangia l'inizio delle righe senza icona.** A 192 dp l'ultima voce del Timer e «Non ora» perdono la prima lettera, e non si può scorrere oltre. Il ramo `t3/fluidify-orologio-21-12` **non lo corregge, anzi lo estende** agli interruttori nuovi.
3. **Orologio, le righe del Timer distano 35 dp**, contro i 48 della nostra regola. Lo stesso per «Usa i dati mobili» e «Non ora», che dicono il contrario l'una dell'altra. G3 le dava a posto.
4. **La guida di Soloist bianca è l'unico caso vero di superficie trasparente** in questa cartella. Nel tema c'è però **un secondo ruolo trasparente, `primaryContainer`**: correggere solo `surface` non basta (G3b-05).
5. **Dopo la correzione** va guardato anche il piede di quella guida: la sfumatura usa un altro colore, e nello scuro può comparire una fascia nera.

---

## 1. Difetti nuovi

### Medi

| N. | Immagine | Che cosa si vede | Causa | Rimedio | Certezza |
|---|---|---|---|---|---|
| **G3b-01** | `orologio-timer__attivo-4__piccolo`, `…__piccolo-testo130`, `orologio-rete-cellulare__domanda-2__piccolo`, `…domanda-3__piccolo-testo130` | A fine elenco, su 192 dp, «Fine del brano» ha la F tagliata e «Non ora» si legge «Ion ora». Non si può scorrere di più. A 240 il testo arriva a filo del bordo. | Le righe senza icona cominciano a 10 dp dal lato. Sull'ultima riga il cerchio ne copre 12 a metà altezza e 21 alla base. Margini di serie in `EW/components/FluidWearList.kt:83-86` (5,2% ai lati, 10% in fondo); il commento a `:53-54` promette che una riga «non è mai tagliata». Righe senza icona: `wear/ui/sheets/SleepScreen.kt:41-57`, `wear/ui/more/CellularScreen.kt:33-34`. | Subito, nell'app: un'icona davanti (timer; spunta e croce). Il testo parte più in dentro e la riga si alza, quindi si chiude anche G3b-02. All'engine: più margine in fondo, o rientro per le righe senza icona. Dal 150% di testo l'engine toglie le icone e il taglio torna. | **Vero nell'app**, certo |
| **G3b-02** | `orologio-timer__attivo-3__piccolo`, `…attivo-2__grande`, `orologio-rete-cellulare__domanda-2__piccolo` | Fra «30 minuti» e «45 minuti» ci sono 35 dp, a 192 e a 240. È facile prendere la riga accanto. Le righe con icona distano 56. | `EW/components/FluidWearRows.kt:98-110`: 6 dp sopra e sotto il testo e nessuna altezza minima. `FluidWearToggleRow` invece impone 48 dp. | Icona come sopra; all'engine: 48 dp minimi quando la riga si tocca. | **Vero**, certo (misurato) |
| **G3b-03** | `orologio-dialogo__togli-preferito__piccolo`, `…__piccolo-testo130` | «Rimuovere da Brani che ti piacciono?» su 192 dp: i due tasti sono tagliati in basso; al 130% se ne vede solo la cima. | Tre righe di domanda più due di titolo: `wear/ui/player/LikeActions.kt:52-71`. | Domanda corta: «Togliere il Mi piace?». Nome del brano su una riga a 192 dp. | **Vero**, certo. Sul ramo orologio migliora, ma a 192 i tasti toccano ancora il bordo e al 130% sono a metà |
| **G3b-04** | `accoglienza__passo-2-scorso__scuro`, `accoglienza__passo-2__chiaro` e tutte le altre della guida | I pallini dei passi spenti quasi non si vedono: contrasto 1,23:1 nello scuro e 1,22:1 nel chiaro (servono 3:1). Nella guida di Soloist, stesso pezzo, sono 2,2:1. | `ui/onboarding/OnboardingScreen.kt:233` passa un colore già al 28%; l'engine lo attenua di nuovo al 35% (`E/FluidPagerDots.kt:205`). Resta il 10%. | Passare `Ink` pieno, o togliere il parametro. | **Vero**, certo (misurato) |
| **G3b-05** | `soloist-guida__inizio__chiaro` («Salva la chiave»), `airpods-dialoghi__host-content-light-2131624007` («Disconnect»), `…light-2131624174` («Start/Stop live tracking») | Nel chiaro i tasti secondari non hanno forma: sembrano testo. Il fondo del tasto è 253 contro 255 del foglio nella guida, 244 contro 241 della pagina nelle AirPods. | Lo stile secondario dell'engine usa `primaryContainer` (`E/FluidControls.kt:457`), e il tema lo mette uguale alla pellicola bianca trasparente (`ui/theme/Theme.kt:148`). Gli esempi sono tasti spenti, ma il colore è lo stesso da accesi. Tocca anche playlist, amici e scheda condivisa (area G1). | Tinta piena dell'accento, come nell'engine: 17% nel chiaro e 28% nello scuro. **Farlo insieme alla correzione di `surface`.** | **Vero**; da accesi certo dal codice, manca un'immagine |
| **G3b-06** | `accoglienza__passo-5__chiaro` (stato: senza accesso) | Si può arrivare in fondo senza aver fatto l'accesso, e la guida dice «Tutto pronto» e «Inizia ad ascoltare». | `Done()` non guarda se si è dentro (`OnboardingScreen.kt:209, 389-396`). | Senza accesso: «Manca l'accesso» e tasto «Accedi con Spotify». | **Vero**, certo |
| **G3b-07** | `collegamento-spotify__vuoto__chiaro`, `…errore__chiaro`, `…vuoto__testo200` | Modulo della chiave in Impostazioni: l'indirizzo da copiare tocca il tasto «Copia» (1,5 dp). «Apri dashboard Spotify» e «Annulla accesso» sono rientrati rispetto a tutto il resto. «Nel browser, usa l'e-mail…» è nero pieno, più forte delle altre note, mentre al passo 1 la stessa frase sta in un riquadro. | `ui/settings/WebApiSetup.kt:57-78` (nessuno spazio), `:107-114` e `:156-160` (margine interno del tasto), `:129-133` (nessun colore). | 12 dp fra indirizzo e tasto; tasti di testo allineati a sinistra; nota in grigio. | **Vero**, certo |

### Bassi

| N. | Immagine | Che cosa si vede | Causa | Rimedio | Certezza |
|---|---|---|---|---|---|
| **G3b-08** | `impostazioni__app__scuro`, `impostazioni__riproduzione-3__scuro` | Scuro con copertina chiara: l'interruttore acceso è rosa pallido col pomello bianco, 1,56:1. Da lontano sembra una pillola vuota. | Il pomello è sempre bianco (`E/FluidSwitch.kt:552`). L'interruttore nuovo dell'orologio ce l'ha scuro. | Richiesta all'engine: pomello scuro sulle piste chiare. | Vero, certo |
| **G3b-09** | `accoglienza__passo-3__chiaro`, `…passo-3-scorso__testo200` | Il testo che scorre è tagliato di netto, a mezza riga, sotto la barra in alto e sopra «Impostazioni AirPods». | `OnboardingScreen.kt:192-197`: scorrimento senza sfumatura. La guida di Soloist ce l'ha. | Stessa sfumatura. | Vero, certo |
| **G3b-10** | `accoglienza__passo-1__chiaro`, `…passo-1-scorso__tablet` | La fila delle lingue è tagliata a 26 dp dal bordo e l'ombra finisce in un rettangolo grigio visibile. | `OnboardingScreen.kt:406-411`: scorre dentro il margine della pagina. | Fila fino al bordo dello schermo, margine interno di 26 dp e spazio per l'ombra. | Taglio certo; rettangolo da vedere sul telefono |
| **G3b-11** | `accoglienza__passo-5-scorso__testo200` | Al 200% «Inizia ad ascoltare» sta a 4,5 dp dall'ultimo pallino. A 360 dp il testo non ci sta su una riga. | `OnboardingScreen.kt:222-244`. | Con testo grande, pallini sopra e tasto a tutta larghezza. | Vero a 412 dp; a 360 dal calcolo |
| **G3b-12** | `orologio-altro__pagina-6__piccolo-testo130`, `…pagina-3__piccolo-testo130`, `orologio-essenziali__foglio-4__piccolo-testo130`, `orologio-raccolta__playlist-3__piccolo-testo130` | 192 dp e testo al 130%: «Timer di spegnimen…», «Radio da questo bra…», «Effetti luminosi sulla mus…»; e parole spezzate senza trattino: «Avanzament / o», «sull'orologi / o». | Nomi su 2 righe e nessuna sillabazione. | Nomi corti («Timer», «Radio»). All'engine: sillabazione nelle righe. | Vero, certo. Sul ramo i puntini spariscono ma resta «Aggiorname / nti», «spegniment / o» |
| **G3b-13** | `orologio-rete-cellulare__domanda-2__grande`, `orologio-timer__attivo-2__grande`, `orologio-uscita__elenco-5__grande` | A 240 dp l'ultima voce resta sempre più piccola e grigia (141 su 255), anche a fine elenco: «Non ora» sembra spento. | L'effetto di uscita di Wear con solo il 10% di margine in fondo. | Lo stesso margine di G3b-01, nell'engine. | Vero, certo |
| **G3b-14** | `orologio-aggiungi__elenco__grande`, `orologio-sezione__playlist__piccolo` | Col telefono lontano la pagina si apre già scorsa e il titolo è fuori in alto. | Prima compaiono i dati salvati, poi la riga «Non aggiornato» si infila sopra (`wear/ui/browse/LibraryContent.kt:99-105`) e l'elenco resta fermo sulle righe di prima. | Se nessuno ha ancora scorso, tornare in cima. | Probabile; da vedere sull'orologio |
| **G3b-15** | `orologio-cerca__iniziale__piccolo`, `…__grande` | Chiudi la tastiera senza scrivere e resta una pagina nera con la sola riga «Cerca». | `wear/ui/browse/SearchScreen.kt:86-93`. | Tornare indietro, o mostrare «Tocca per scrivere o dettare». | Vero, certo |
| **G3b-16** | `orologio-riquadro__tile_240dp_full` contro `…tile_192dp_full` | Nel riquadro grande l'artista sta a 25 dp dal titolo e quasi attaccato alla copertina; nel piccolo a 14. | L'artista è nel blocco dei tasti e non sotto il titolo (`wear/system/PlayerTile.kt:160-169`). | Metterlo nello spazio del titolo. | Vero, certo; uguale sul ramo |
| **G3b-17** | `impostazioni__informazioni-2__scuro`, `…informazioni-3__chiaro`, `impostazioni__account__chiaro`, `diagnostica__pagina__chiaro` | «Licenze» è una riga più bassa (44 dp contro 54) e non in grassetto. «Beta» è spiegata due volte di fila. Account e Informazioni ripetono il titolo della pagina come primo titolo. In Diagnostica due titoli uno sull'altro: «COSA REGISTRA FLUIDIFY», «NEI RAPPORTI». | `ui/settings/SettingsScreen.kt:1205-1211`, `:361`, `:627`, `:652-664`; `E/FluidDisclosureGroup.kt:129, 290`; `ui/settings/ProblemReports.kt:139-141`. | Togliere i doppioni; all'engine: riga a 48 dp e in grassetto. | Vero, certo |
| **G3b-18** | `soloist-pagina__contenuto__chiaro` | Con 0 B occupati si legge «Verrà eliminato solo l'audio temporaneo…», ma non c'è alcun tasto per eliminare. | La nota c'è sempre, il tasto solo sopra 0 (`ui/settings/SoloistSettings.kt:224-239`). | Nota solo col tasto. | Vero, certo |
| **G3b-19** | `soloist-guida__inizio__tablet`, `…__testo200` | Tablet orizzontale: «Più tardi» è sotto il piede del foglio e si intravede appena. Sopra il piede c'è una riga grigia. | Contenuto più alto del foglio; la sfumatura va verso il colore della pagina (241) e non del foglio (255): `E/FluidWelcome.kt:595`. | Colore del foglio nella sfumatura (engine); «Più tardi» nel piede. | Vero, certo |
| **G3b-20** | `airpods__360x640-f1.0-false-false-true-playerfalse` contro `…f1.5…` | Al 100% la custodia è più larga di un auricolare e quasi lo tocca; al 150% è la metà. Con testo oltre il 130% le figure cambiano misura da sole quando le due batterie si avvicinano o si allontanano di 3 punti. | Il peso delle colonne passa da 1 a 2 secondo testo **e** batteria (`ui/airpods/AirPodsBattery.kt:295-296`). | Decidere il peso solo dalla misura del testo. | Differenza certa; salto certo dal codice, non visto |
| **G3b-21** | `accoglienza__passo-2__chiaro` contro `impostazioni__radice__chiaro`; `impostazioni__account__tablet` | Indietro è una freccia con la coda nella guida e una punta in tutte le altre pagine. Sul tablet si legge «su questo telefono». «Forkato da» non è italiano. | `OnboardingScreen.kt:165`; frasi italiane (`strings.xml:163`). | Icona dell'engine; «su questo dispositivo»; «Versione di». | Vero, certo |

### Già noti: le immagini li confermano o li allargano

- **G3-01:** a 192 dp al 100% ora c'è la prova. Si legge solo «Seleziona» con sotto due puntini, resti della seconda riga (`orologio-lettore__dal-telefono-non-raggiungibile__piccolo`).
- **G3-46:** vale anche per 840×600 (nomi dei modi tagliati al 100%, modi nascosti al 150 e 200%) e per 360×640 al 150% (nomi tagliati a metà).
- **G3-02, 06, 07, 09, 11, 26, 27, 31, 37 e 48:** confermati. In Informazioni il riquadro della diagnostica è senza bordo di vetro: è FY-86, già chiesto.

### Per chi segue il ramo dell'orologio

Ho guardato 34 immagini di `orologio-dopo`. Tre cose nuove, viste solo lì:

- **Gli interruttori nuovi non hanno icona, quindi il bordo li taglia come le righe di G3b-01.** In `download-3_192dp_it_130` si legge «rima il Bluetooth … ull'orologio», in `download-3_240dp_it_100` «i-Fi dell'orologio». È l'ultima voce: non si può scorrere oltre.
- In `download-3_192dp_it_100` l'interruttore tocca la barretta di scorrimento.
- Gli anelli della batteria sono tagliati a sinistra (`batteria-2_192dp_it_100`).

---

## 2. Superficie trasparente: che cosa ricontrollare

**Vero nell'app, una sola schermata su quattro immagini**

| Immagine | Che cosa si vede |
|---|---|
| `soloist-guida__inizio__scuro` | Foglio e piede bianchi (255), titolo e testi quasi bianchi (247): illeggibili. Campo scuro come una toppa nera. |
| `soloist-guida__inizio__chiaro`, `…__testo200`, `…__tablet` | Stesso calcolo, ma nel chiaro non disturba: il foglio è bianco puro invece del colore della pagina. Cambierà un poco. |

Causa: `E/FluidGlassModalSheet.kt:834` legge `surface` (bianco al 10%, `Theme.kt:171, 282`) come colore pieno quando il foglio è a tutta altezza.

**Dopo la correzione, rifare:** le quattro immagini sopra e **la guida nello scuro al 200%**, che oggi manca. La sfumatura in fondo va verso il nero della pagina (10,10,12): se il foglio diventa grigio, sopra il piede può uscire una fascia nera. Poi i passi 2 e 3, e un tasto secondario acceso (G3b-05).

**Colpa della prova, ma stesso colore:** 63 immagini AirPods scure, `airpods__<misura>-f<testo>-true-…`. La prova dipinge due fasce di sfondo con `primaryContainer` e `surface`, sopra una finestra bianca.
- 30 pagine (`…-true-{false,true}-false-playerfalse`) e 3 lettori (`360x640-f2.0`, `840x600-f1.5`, `1280x800-f1.0`, `playertrue`): fasce bianche.
- 30 pannelli rapidi (`…-true-{false,true}-true-playerfalse`): fasce grigio chiaro.
- Dopo la correzione la seconda fascia cambia da sola. La prima resta bianca finché `primaryContainer` è trasparente.

**Neri fuori posto, altra causa (G3-45):** `impostazioni-vetro__Data-Black`, `History-Black` e `Settings-Black` nelle versioni `canvas-false-reduced-false` e `canvas-true-reduced-true` (6), più le AirPods `…-true-true-…` in cui si vede un riquadro pieno.

**Orologio:** nessun caso. Tutti i fondi sono neri come devono.

---

## 3. Quante immagini ho aperto

**604 su 604 di `G3`**, cioè le 404 arrivate dopo il rapporto e le 200 vecchie, comprese quelle che G3 non aveva aperto. In fogli di miniature:
- telefono a circa 1,1 pixel per dp, tablet a 0,75, orologio quasi a misura piena: i testi si leggono;
- **95 AirPods per misura di schermo più piccole**: giudicate per disposizione e tagli, non parola per parola.

Più 34 di `orologio-dopo`. Non ho aperto `G1`, `G2`, `orologio-prima`.

**Non esistono immagini di:** complicazioni; orologio collegato nella pagina Orologio; AirPods › Controlli; guida Soloist passi 2 e 3; le pagine nuove a 360 dp col testo al 200% (sono a 412); pagine nuove nel tema nero. Su queste non do giudizi.

---

## 4. Controllato e a posto

- **Impostazioni** (106 immagini): titoli, valori e interruttori leggibili al 200% a 412 dp; i valori scendono sotto il nome; niente fuori schermo; nessun riquadro bianco nello scuro. Inglese senza tagli.
- **Accoglienza:** attesa ed errore si capiscono; il tasto che lavora resta pieno; «Annulla accesso» c'è.
- **Pagina Soloist e pagina Orologio senza orologio:** nessun taglio, nemmeno al 200%.
- **AirPods:** ho cercato icone nere su fondo scuro. Nelle prove ci sono, ma l'app dà il colore giusto (`ui/SquareApp.kt:1014`), e si vede in `airpods__s25-pictures`.
- **Orologio, lettore:** tasti staccati fra loro e dal titolo a 192 e 240, anche al 130%. Modo ambiente pulito a 192, 216 e 240 e a pochi colori.
- **Orologio, elenchi con icona o copertina:** a 192 e 240 prima e ultima voce si raggiungono e si leggono; al 130% l'ultima perde solo il filo destro dei nomi lunghi. Coda vuota, errore e «Riprova» chiari.
- **Nomi e icone telefono ↔ orologio:** niente oltre a quelli già in G3-40 e G3-43.

### Colpa della prova, da non correggere

- **Impostazioni, fascia netta sotto la barra** con righe mancanti o titolo doppio (`…-2__*`, `…-3__*`): la sfocatura è indietro di un fotogramma. Nella foto successiva dello stesso punto sparisce.
- **Orologio, elenchi senza ora:** le prove disegnano la pagina da sola; nell'app l'ora la mette la cornice (`wear/ui/WatchRoot.kt:246`).
- **Home chiusa col nome «Fluidify» fuori centro** o sopra il profilo (`home-con-airpods__home-collapsed-720x360…`, `…840x600…`, `…1280x800…`): il centro è calcolato sulla finestra della prova, larga 1400 dp.
- **«S2 · Collega il brano scelto»** nella pagina Soloist: solo versioni di prova.
- **Macchia grigia sopra Indietro** in `airpods-dialoghi__…light…`: è la scritta «Player» messa dalla prova.

### Da guardare su un dispositivo, non lo do come difetto

- Impostazioni al 200%, pagina scorsa: il titolo piccolo passa sopra righe grandi appena sfocate (`impostazioni__app-3__testo200`). Dipende dalla sfocatura vera.
- Orologio con «Rimuovi animazioni»: dal codice le righe non si stringono più ai bordi (`FluidWearList.kt`, `Transformed`), quindi il taglio di G3b-01 dovrebbe arrivare a circa 18 dp anche a 240.

---

## Verifica dell'orchestratore e a chi va (22/12, 00:3x)

Ricontrollati nel codice e **confermati**: G3b-01/02 (nessuna altezza minima in `FluidWearRows.kt`, righe senza icona in `SleepScreen.kt` e `CellularScreen.kt`), G3b-04 (0,28 × attenuazione dell'engine), G3b-05 (`primaryContainer = film`, usato da `FluidButtonStyle.Tinted`), G3b-06, G3b-08, G3b-18, G3b-19 (colore della sfumatura). Gli altri vengono dal rapporto, non ricontrollati da me.

| Punti | Chi li corregge |
|---|---|
| G3b-01, 02, 03, 12, 14, 15, 16, anelli della batteria | ramo `t3/fluidify-orologio-21-12` |
| G3b-05 e guida di Soloist nello scuro | ramo `t3/fluidify-lettore-21-12` |
| G3b-06, G3b-18 | ramo `t3/fluidify-coerenza-21-12` |
| G3b-20 | ramo `t3/fluidify-airpods-21-12` |
| G3b-21, testi | ramo `t3/fluidify-testi-21-12` |
| G3b-04, 07, 09, 10, 11, 17 (parte dell'app), 19 («Più tardi»), 21 (freccia) | settimo lotto, pagine del telefono |
| Margine in fondo e 48 dp nelle righe dell'orologio, sillabazione, pomello scuro su pista chiara, colore della sfumatura in `FluidWelcome`, riga «Licenze» a 48 dp | richiesta all'engine |
