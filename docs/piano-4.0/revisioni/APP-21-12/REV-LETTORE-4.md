# REV-LETTORE-4 · `8b333141` → `baae58be`

## Giudizio: pronto da unire

Niente blocca l'unione. Ho trovato due difetti piccoli, ciascuno con un rimedio di una riga già provato, e due prove che mancano.

Ho lavorato senza Gradle e senza telefono, sulle classi già compilate del ramo e con prove mie, fotogramma per fotogramma. Il punto 4 (barra e cassa) l'ho saltato, come da aggiornamento.

## Può aspettare

**T-1 · bassa · Un titolo in arabo o ebraico scorre al contrario**
- **Dove:** `ui/player/SlidingText.kt:148`.
- **Passi:** app in italiano, titolo lungo in arabo o ebraico, aspetta due secondi.
- **Che cosa si vede:** il titolo salta alla sua fine e scorre verso l'inizio, con le parole in ordine inverso. Lo stesso codice muove il nome dell'artista.
- **Rimedio provato:** misurare la riga con `style.copy(textDirection = TextDirection.Content)`. I titoli misti restano com'erano e le 10 prove del titolo passano.
- **Certezza:** certo, visto nelle immagini.

**T-2 · bassa · Col video acceso le luci della copertina girano ancora dietro**
- **Dove:** `ui/player/PlayerScreen.kt:586`, nato in `763b4b2b`.
- **Passi:** musica che suona, poi «Passa al video».
- **Che cosa si vede:** lo sfondo attorno al video cambia da solo, fino a 0,11 di chiarezza in sei secondi. Sul telefono si noterà meno, perché sopra c'è la luce presa dal video. Resta il costo di ridisegnare pagina e vetri.
- **Rimedio provato:** `suppress = { audioLit || videoOn }`. Le luci si spengono in dissolvenza e poi lo sfondo è fermo.
- **Certezza:** certo che girano; quanto si noti va visto sul telefono.

**Due prove che mancano.** Il codice oggi è giusto, ma se il difetto tornasse nessuna prova cadrebbe:
- **Telefono girato:** il titolo non deve ripartire. La mia `GiraTest.kt` lo controlla, e oggi passa.
- **Canvas bianco:** il velo deve andarsene insieme ai comandi. La prova che c'è guarda solo la pagina senza Canvas.

## 1 · Sfondo leggero
- **Lampi, salti e fasce:** nessuno nelle transizioni provate. Il passo più grande in un fotogramma è 0,07, in mezzo a una dissolvenza fra bianco e nero. Il lampo in alto della terza revisione non c'è più.
- **Cambio di tema:** la pagina passa in un fotogramma, perché il tema cambia tutto insieme.
- **Vetri fermi:** non mostrano uno sfondo vecchio. Seguono la pagina anche in pausa e se il brano cambia mentre si apre la coda.
- **Costo, letto dal codice e non misurato:** a lettore chiuso è minore di prima. Con un pannello aperto è maggiore, perché le luci continuano a girare; era così anche prima della versione C.
- **Resti:** nessuna traccia di `WordShade` né codice morto.

## 2 · Titolo che scorre
Giusto in tutti i casi provati, tranne T-1. Da fermo non costa niente: in 600 fotogrammi, zero ricomposizioni e zero lavoro in attesa.

## 3 · Widget
- **L-3, L-4 e L-5:** chiusi.
- **Limite ai ridisegni:** non lascia indietro il widget. In 12.000 giri a caso, dopo il controllo non è mai rimasto oltre 1,5 secondi dal posto vero.
- **Disegno fuori dal blocco:** l'ordine regge. In 40 raffiche con disegni lenti, l'ultima scheda era sempre l'ultima notizia.

## 5 · Le prove nuove cadrebbero?
Ho rimesso 18 difetti, uno alla volta: 16 fanno cadere la prova giusta, 2 sfuggono (le due prove qui sopra).

| Gruppo | Rimessi | Visti |
|---|---|---|
| Sfondo e Canvas | 8 | 7 |
| Titolo | 4 | 3 |
| Widget | 6 | 6 |

## Che cosa ho provato a rompere senza riuscirci
1. Coda aperta e chiusa con copertina gialla, bianca e nera, in pausa e con la musica.
2. Coda e poi dispositivi, a quattro distanze diverse.
3. Cambio di copertina con la coda aperta, e nell'istante in cui si apre.
4. Tocco sulla copertina, andata e ritorno, anche sul Canvas bianco.
5. Canvas che arriva, finisce, si alterna con un altro, è mandato via a metà, arriva mentre si apre la coda.
6. Coda su Android 11 e 12.
7. Titolo appena più largo dello spazio, al 200%, lunghissimo, con emoji composte, misto italiano ed ebraico.
8. Cinque «Avanti» in mezzo secondo, ritorno al brano di prima, stesso titolo su due brani, artista che cambia a metà, caricamento a metà.
9. Telefono girato a scorrimento finito (non riparte) e a metà (ricomincia una volta).
10. Dito sull'artista in trenta momenti dello scorrimento: si apre sempre un artista che è lì.
11. Widget: raffiche di notizie, brano fermo, spostamenti piccoli e grandi.

Ho rilanciato anche 50 prove dell'autore, tutte verdi. Coprono pausa a metà, lettore riaperto, animazioni ridotte, TalkBack (testo unico e intero), telefono girato e tablet.

**Non verificato:** telefono, filmati e video veri, costo reale per fotogramma, Android 8–10, TalkBack a voce, schermo spento a metà scorrimento, transizioni in finestra divisa.

## Da guardare sul telefono
1. Coda aperta per qualche minuto con una copertina colorata: fotogrammi persi e batteria.
2. «Passa al video»: lo sfondo attorno è fermo?
3. Titolo lungo al 200% o sul tablet: da due righe diventa una e sotto resta uno spazio vuoto mentre scorre. Va bene?
4. Schermo spento e riacceso mentre il titolo scorre.

---

Copia: [REV-LETTORE-4.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-LETTORE-4.md). In `/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-lettore-4/`:
- [rimedio-titolo.diff](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-lettore-4/rimedio-titolo.diff) (T-1)
- [rimedio-video.diff](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-lettore-4/rimedio-video.diff) (T-2; `PlayerScreen.kt` ha gli a capo di Windows, conviene rifare la riga a mano)
- [titolo-ebraico-arabo-prima-e-dopo.png](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-lettore-4/titolo-ebraico-arabo-prima-e-dopo.png) (colonne 1 e 3 com'è adesso, 2 e 4 col rimedio)
- [GiraTest.kt](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-lettore-4/gira/GiraTest.kt) e le altre mie prove

---

**Orchestratore (22/12 sera):** unito. T-1, T-2 e le due prove che mancano all'autore, dopo l'unione.
