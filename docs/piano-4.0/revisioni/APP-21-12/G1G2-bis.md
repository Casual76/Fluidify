# G1G2-bis · Le immagini che nessuno aveva guardato (telefono)

Copia: [G1G2-bis.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/G1G2-bis.md)

Codice letto a `f0cbd91d` (l'app su `origin/t3/fluidify-4` è identica), engine R39.1. Sola lettura, niente Gradle, niente telefono. I percorsi partono da `app/src/main/java/dev/lelonio/square/ui/`, le immagini da `immagini/`.

## In breve

1. **Un difetto serio nuovo (B-01):** nelle raccolte il titolo diventa illeggibile quando va su due righe o il testo è grande. Succede con copertina scura nel tema chiaro e con copertina chiara nel tema scuro.
2. **La Libreria vuota senza rete non è una schermata prevista dal codice:** quasi certamente è colpa della prova. C'è però un problema vero vicino (B-02): senza download, quando cade la rete la libreria già caricata sparisce e resta una frase d'errore.
3. **Altri 12 difetti**, medi e bassi. Diversi si vedono solo col testo al 200%.
4. **Da guardare 20 secondi sul telefono:** in Libreria, scelto un filtro, la fila dei filtri sparisce in tutte le 30 immagini. Credo sia la prova, ma se fosse vero sarebbe grave.

## 1. Difetti nuovi

| N. | Gravità | Immagine | Che cosa si vede | Causa | Rimedio | Certezza |
|---|---|---|---|---|---|---|
| B-01 | alta | `G1/playlist-titolo-lungo__aperta__testo200`, `…__chiaro`, `G1/album__aperta__testo200` | Titolo nero su copertina scura. Al 200% la prima riga ha contrasto 1,9:1, la seconda 3,2:1 (ne servono 3). | `library/PlaylistScreen.kt:409`: il colore del titolo si sceglie sul colore della pagina, come se lì la copertina fosse già sfumata. Con due righe il titolo sale dove la sfumatura (`:1518-1541`) copre meno di metà. | Far partire la sfumatura dall'altezza vera del titolo. La testata passa all'engine nella R40: aggiungerlo a ST-07. | vero nell'app, misurato e calcolato |
| B-02 | media | nessuna, dal codice | Senza download, cade la rete ad app aperta: Home e Libreria già caricate diventano «Impossibile connettersi a Spotify.» con «Riprova» ed «Esci». | `MainViewModel.kt:1874-1888` ricarica; `:2099-2115` non trova download e mette l'errore al posto della libreria in memoria. | Tenere la libreria in memoria con l'avviso «senza rete». Meglio ancora: salvare nomi e copertine per il prossimo avvio. | vero nell'app, dal codice |
| B-03 | media | `G1/playlist-stato__vuota`, `__errore`, `__caricamento`, `__permesso-file` | «Riproduci» pieno e acceso su una raccolta senza brani: si tocca e non succede niente. Anche «Casuale» è acceso. | `library/PlaylistScreen.kt:526`: senza righe il tocco non fa nulla, e il tasto non viene spento (`:1330-1372`). | Spegnere i due tasti finché non c'è un brano. | vero nell'app |
| B-04 | media | `G1/amici__pannello__testo200`, `amici__pannello-vuoto__testo200` | Il campo dove si scrive l'amico è largo circa 37 dp: si vedono due puntini. Già al 100% si legge «Link del prof…». | `components/FriendsPanel.kt:125-160`: campo e «Aggiungi un amico» sulla stessa riga, il tasto prende tutto. | Tasto sotto il campo, o solo «+». Da fare con G1-12. | vero nell'app |
| B-05 | media | `G1/libreria__elenco__testo200`, `G1/libreria-statistiche__library-grid-320-font200-after` | L'ordinamento si legge «Aperte di rec…»; su 320 dp resta «A …». | `library/LibraryScreen.kt:749-775`: conteggio, selettore e interruttore sempre su una riga. | Col testo grande, conteggio su una riga sua. | vero nell'app |
| B-06 | media | `G1/playlist-stato__scaricamento-parziale` (tutte) | «Completa raccolta» e «Riprova i download mancanti»: due tasti pieni attaccati fra loro e al testo rosso. La frase finisce con «lettura. · 3 non riusciti». | `library/PlaylistScreen.kt:785-805`: colonna senza spazi, due tasti principali. | 8–10 dp di spazio, un solo tasto pieno, frase su due righe. Il viola viene dalla prova. | vero nell'app |
| B-07 | media | `G2/dispositivi__elenco__testo200`, `dispositivi__passaggio__testo200`, `lettore-pannello__coda__testo200`, `lettore-pannello__crediti__testo200` | Telefono al 200%, pannello aperto: il verso cantato occupa fino a circa 135 dp. Restano un dispositivo e mezzo o tre brani scarsi. Le prime lettere del verso toccano la curva del vetro. | `player/PlayerScreen.kt:1183`: il verso si nasconde solo coi testi aperti. Capsula tonda con tre righe: `player/SungLine.kt:147,187`. | Nascondere il verso con qualunque pannello aperto. È G2-15 anche sul telefono; la curva è G2-17, da estendere al verso. | vero nell'app |
| B-08 | bassa | `G1/home__alto__tablet`, `home__scorsa__tablet` | Un titolo di sezione lungo finisce sotto il pannello del brano. | `home/HomeScreen.kt:1632-1638`: il titolo non toglie lo spazio del pannello, le file sotto sì. | Aggiungere `LocalPageEndInset` al margine destro. | vero nell'app; serve un titolo di circa 60 lettere |
| B-09 | bassa | `G1/statistiche__fondo__chiaro`, `statistiche__page-artists` | Le linee fra le righe partono 40 dp più a destra del testo, in brani e artisti. | `library/stats/ListeningStatsPage.kt:609` aggiunge 40 dp a mano, ma dalla 4.0 l'engine rientra già da solo (`FluidComponents.kt:1609-1627`). | Togliere i 40 dp. | vero nell'app |
| B-10 | bassa | `G1/statistiche__errore`, `__senza-accesso`, `__caricamento`, `__piene__testo200` | «Riepilogo parziale» compare anche senza nessun riepilogo. Coi dati, le schede sono tagliate di netto sopra la pillola. | `library/stats/ListeningStatsPage.kt:423`: sempre presente e fuori dallo scorrimento. | Mostrarla solo coi dati e sfumare il bordo sopra. | vero nell'app |
| B-11 | bassa | `G1/cronologia__senza-accesso` | «Accedi per vedere la cronologia», ma nessun tasto. Statistiche, gemella, ha «Impostazioni». | `library/history/ListeningHistoryPage.kt:106-108` | Lo stesso tasto di Statistiche. | vero nell'app |
| B-12 | bassa | `G2/lettore__caricamento`, `G2/mini-lettore__forme` | In caricamento i raggi della rotella spuntano da dietro il simbolo di pausa: sembra un disegno rotto. | `player/PlayerScreen.kt:2238,2357-2359`, `player/FloatingMiniPlayer.kt:353`: il commento promette un anello, la rotella dell'engine è a raggi. | Un anello vero attorno al tasto. | vero nell'app; l'effetto in movimento va visto |
| B-13 | bassa | `G2/dispositivi__errore__chiaro`, `…__testo200` | Quando arriva un verso più lungo, l'ultima riga esce per un attimo dal vetro. | `player/SungLine.kt:100-125`: il testo compare subito, il vetro cresce dopo, senza ritaglio. | Far entrare il testo a vetro cresciuto. | da controllare su un telefono |
| B-14 | bassa | `G1/foglio-aggiungi__elenco`, `G1/cerca__da-collegare`, `G1/wrapped__storia-1__testo200` | Tre dettagli: «Cerca raccolta» in un foglio di sole playlist; «Apri dashboard Spotify» rientrato di 18 dp; al 200% la testata del Wrapped perde l'anno («Il tuo Wrapped …»). | `player/AddToPlaylistSheet.kt:134`; `settings/WebApiSetup.kt:107-114`; `wrapped/WrappedStories.kt:356` (testata dell'engine) | «Cerca playlist»; allineare; titolo su due righe (richiesta all'engine). | vero nell'app |

**Conti di B-01** (contrasto del titolo, sotto 3 non basta):

| | Una riga | Due righe e descrizione | Testo al 200%, due righe |
|---|---|---|---|
| Tema chiaro, copertina nera | 5,5 | 2,3 e 3,4 | 1,0 e 1,5 |
| Tema scuro, copertina bianca | 4,7 | 2,1 e 3,0 | 1,1 e 1,6 |

**Difetti già noti che ora hanno un'immagine:**
- G1-02: in `brano-condiviso__scheda__testo200` i tasti sono schiacciati e «Riproduci» non si legge.
- Anche G1-10, 16, 24, 26, 28, 33, 37 e G2-17, 42.

## 2. La Libreria senza rete

**La pagina col solo titolo non corrisponde a nessuno stato del codice.**
- Con lo stato usato dalla prova (3 playlist, senza rete), `library/LibraryScreen.kt:486-630` disegna sempre conteggio, ricerca, filtri, avviso, Cronologia, Statistiche e playlist.
- Un'altra prova del progetto disegna la stessa pagina senza rete e il contenuto si vede (`G1/libreria-senza-rete__…`, 6 immagini).
- Causa probabile: lo strato in cui la pagina viene registrata per il vetro è uscito vuoto nella prova. Non l'ho dimostrato, perché non ho eseguito prove.

| Caso | Che cosa vede la persona | Codice |
|---|---|---|
| **Playlist già viste, nessun download** | **Non le vede.** All'avvio: rotella con «Impostazioni», poi «Impossibile connettersi a Spotify.», «Riprova», «Esci». Con l'app aperta succede lo stesso appena si accorge che il collegamento è caduto. Se ha acceso «Mostra i file locali», vede solo «File locali», con l'avviso «Stai visualizzando i contenuti scaricati». | `MainViewModel.kt:2099-2118`, `:2199-2222`; `PlaybackService.kt:2311-2313` |
| **Solo download** | La Libreria normale, con le sole raccolte scaricate e i brani scaricati singolarmente. Sopra: «Stai visualizzando i contenuti scaricati. Riprova». «Riprova» manca se la persona ha scelto da sé di stare senza rete. Le playlist non scaricate non compaiono. | `MainViewModel.kt:2199-2222`; `LibraryScreen.kt:1015-1048` |
| **Primo avvio, mai entrati** | La guida iniziale. Dopo quella, in Libreria: «Fluidify», «Client non ufficiale per account Premium», «Accedi con Spotify», «Impostazioni». **Niente dice che manca la rete.** | `LibraryScreen.kt:227-256` |

Il primo caso è B-02. Per il terzo basterebbe una riga: «Serve la rete per accedere».

## 3. Immagini aperte

| Gruppo | Aperte | Non aperte |
|---|---:|---|
| Schermate fatte apposta, G1 (tutte quelle dopo le 21:45) | 402 su 402 | – |
| Le stesse, G2 | 115 su 115 | – |
| Prove precedenti di Libreria e Statistiche | 30 su 30 | – |
| Prove precedenti di G2 | 8 su 25, comprese le 5 che G2 non aveva aperto | 17, già viste da G2 |
| `G1/morph` (fotogrammi) | 106 su 312 | 206 intermedi: ho preso primo, metà e ultimo di ogni sequenza |
| **Totale** | **661 su 884** | **223** |

Le ho viste in fogli: telefono a 412 punti di larghezza (1 punto = 1 dp), tablet a 780, inglese a 300, fotogrammi a 200. Sui fotogrammi si giudica la posizione, non i testi piccoli.

Delle schermate nuove non esistono immagini a 360 dp, in orizzontale sul telefono, in tema nero, del widget e del video.

## 4. Controllato e a posto

- **Home:** tessere, titoli e filtri reggono al 200% e in inglese. Accesso, errore e caricamento ci stanno al 200%.
- **Cerca:** tutti gli stati senza tagli, anche al 200%. L'elenco che si ferma sopra il mini lettore è voluto (`search/SearchScreen.kt:184`).
- **Cronologia e Statistiche:** al 200% le righe vanno a capo bene; sul tablet la colonna ha una larghezza giusta.
- **Raccolte:** righe, segni, brano in corso e brani non disponibili si distinguono in chiaro e scuro. La fila dei tasti ci sta al 200%.
- **Menu a pressione lunga e avvisi:** al 200% i menu lunghi continuano oltre il bordo e i tasti degli avvisi restano visibili.
- **Lettore:** pausa, senza copertina, titolo lungo e testi a posto al 100%, su telefono e tablet. Il microfono anche senza testo è voluto: il karaoke funziona lo stesso.
- **Wrapped:** la scheda in Home e le tre storie disegnate (apertura, numero, classifica) sono pulite in chiaro, scuro, tablet e 200%, salvo la testata (B-14). **Non è il Wrapped intero:** delle altre storie non ci sono immagini.
- **Jam e riga del DJ:** niente di nuovo.

## A parte

**Non so spiegarlo, da guardare su un telefono:**

1. **Libreria, filtro scelto:** la fila dei filtri sparisce e resta un buco (`libreria__*-filtro-*`). I filtri esistono, perché la prova li tocca e funzionano. È lo stesso segno della Libreria vuota. Il 5/12 sul Tab il filtro andava bene, ma con un engine precedente.
2. **Lettore, Info → Crediti:** sul telefono in chiaro e scuro resta accesa «Artista» coi crediti sotto. In inglese, sul tablet e al 200% è giusta (`player/PlayerScreen.kt:2745-2753`).
3. **Home e Libreria appena scorse:** il titolo in alto sta sulle copertine senza fondo; più in basso, in Home, compare una fascia piena. Il vetro della prova non è quello vero.
4. **Barra piegata al 200%:** il cerchio a sinistra resta 46 dp, quello di Cerca diventa 70.

**Colpa della prova, da non segnalare:**
- riga sollevata vuota nei menu a pressione lunga (probabile, stesso segno dei filtri);
- rettangolo tenue sotto il titolo delle raccolte: è disegnato nella copertina finta;
- «Scarica» acceso nelle raccolte vuote: l'app lì non lo mostra;
- segno «scaricato» mancante su «Sale»;
- Cronologia senza campo di ricerca;
- Home senza rete senza avviso.

---

## Verifica dell'orchestratore e a chi va (22/12, 00:3x)

Ricontrollati nel codice e **confermati**: B-01 (il colore del titolo si sceglie su `pageColor`, la sfumatura ci arriva solo in fondo), B-02 (`OfflineMode.reason` fa rifare la libreria; senza download diventa `UiState.Failed`), B-03, B-07, B-08, B-09. Gli altri vengono dal rapporto.

| Punti | Chi li corregge |
|---|---|
| B-07, B-12, B-13, scheda «Crediti» | ramo `t3/fluidify-lettore-21-12` |
| B-02 e riga «serve la rete» al primo accesso | lotto a parte «Libreria senza rete», dopo «coerenza» |
| B-01, 03, 04, 05, 06, 08, 09, 10, 11, 14 | settimo lotto, pagine del telefono ([lista](PROSSIMI-LOTTI.md)) |
| Fila dei filtri che sparisce, titoli senza fondo, misure della barra piegata | da guardare sul Tab S9 con la nuova `.e4` |
