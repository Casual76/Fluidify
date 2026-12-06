# Fluidify E4 sul Tab S9

La copia provata era `1ef4daa7`, con Fluid Engine R29 (`217c2d52`). [Giro notturno](../PROVE-NOTTE-TAB-5-12.md#esiti) · [Aggiunta T](../PROVE-NOTTE-TAB-5-12.md#esiti-dellaggiunta-t)

## L6 · Indietro nel Wrapped

Il log del tablet registra `onBackInvoked` nella finestra di Fluidify. La X chiudeva il visore. Nell'app, il Wrapped delegava Indietro al gestore predittivo di `FluidGlassModalHost` usato da `FluidStories`. La prova Compose con Wrapped dentro `FluidNavHost` ha riprodotto il mancato congedo. Sul codice originale, dopo un gesto annullato e un normale Indietro, il contatore di chiusure era ancora a zero. Il caso rosso è arrivato già alla storia in avanzamento, in verticale e in orizzontale. La pausa e il pannello laterale sono quindi superflui per riprodurre questo caso su JVM. Il log del tablet non identifica il gestore che ha ricevuto l'evento.

Il Wrapped ora registra Indietro nello strato del visore e usa la stessa chiusura della X, compresa la pulizia dell'eventuale condivisione in preparazione. Il foglio di condivisione visibile mantiene il proprio Indietro. Con il gestore dell'app, il visore si chiude alla conferma del gesto con l'animazione di uscita dell'engine. Il ripristino dell'anteprima predittiva mentre il dito si muove dipende dalla correzione nell'engine.

`WrappedBackTest` prova i due orientamenti, la rotazione a storia in pausa, un gesto annullato, il gesto confermato e il normale Indietro. Fuori dal visore lo stesso evento torna al gestore sottostante. Il foglio «Segnala un problema» rispondeva già a Indietro sul tablet. Anche i fogli della coda, delle tracce, degli amici e della condivisione usano i portali dell'engine. Il lettore ha i propri test di precedenza e l'unico `FluidStories` dell'app è il Wrapped.

**Richiesta al Fluid Engine.** Ripetere il caso in R29 dichiarando `FluidStories` dentro `FluidNavHost`, con `FluidGlassModalHost` alla radice come in Fluidify. Aprirlo e mandare un gesto Indietro annullato seguito da un Indietro confermato. La prova dell'app è `WrappedBackTest`. Verificare anche sul Tab S9 con Android 17, prima in verticale e poi ruotando mentre la storia è in pausa. Indagare la registrazione e la consegna al gestore predittivo del modale. Una volta corretto, si può togliere il gestore locale del Wrapped e controllare che anche l'anteprima segua il dito.

## Passo 2 · Impostazioni di Soloist

È il comportamento previsto da F8.99/FY-30. La riga di Soloist mostra il collegamento alle sue impostazioni solo quando Soloist è acceso e disponibile. Con l'interruttore spento, l'assenza del collegamento è l'esito corretto. [Richiesta originale](../soloist/RICHIESTE-FY.md#fy-30--una-funzione-sperimentale-con-una-pagina-sua) · [Adozione in Fluidify](../INTERFACCIA.md#f899-fy-30-impostazioni-di-soloist-)

Per il copione, al passo 2 aspettarsi la riga Soloist spenta, senza «Impostazioni di Soloist». La verifica del collegamento acceso va nel giro dedicato a Soloist. Nessuna correzione di codice o richiesta all'engine.

## Passo 5 · Tema dell'app

La pagina App passava alla sezione Aspetto le parole di serie di `FluidAppearanceStrings.of`. In R29 quel metodo sceglie italiano o inglese. Anche il portoghese può quindi ripiegare sull'inglese. Ora Fluidify passa le proprie risorse al componente condiviso. Sistema, Chiaro, Scuro e Nero assoluto, compresi i sottotitoli di Sistema e Nero assoluto, seguono la lingua della copia nelle otto lingue.

`SettingsThemeStringsTest` legge le stesse risorse con la configurazione di ciascuna lingua. La sezione Vetro usa già le risorse dell'app. Titolo e nota del Tema erano già tradotti. Aspetto è l'unico punto in Fluidify che chiama `fluidAppearanceSection`.

**Richiesta al Fluid Engine.** Offrire le parole di Aspetto tramite risorse Android, o una struttura a ID di risorsa come quella del Laboratorio. Per Fluidify servono inglese, italiano, portoghese brasiliano, francese, tedesco, spagnolo, turco e hindi. Coprire anche gli altri controlli di Aspetto nell'engine, così chi usa accento, aptica o i controlli del vetro può scegliere le stesse lingue. Conservare il parametro per passare parole personalizzate. Come prova, cambiare la lingua della sola app lasciando quella di sistema invariata e aprire la sezione.

## Passo 6 · Permessi al 200%

La tabella in Informazioni assegnava metà riga al nome del permesso e metà alla descrizione. Ora il nome usa tutta la larghezza e la descrizione va sotto, nella stessa riga dell'engine. Il testo può andare a capo dopo i trattini. `SpotifyPermissionsUiTest` misura tutti e sei i nomi a scala 2,0 su una colonna da 320 dp e controlla i punti di a capo.

I nomi dei permessi compaiono solo qui come etichette da leggere. I codici lunghi della cronologia e di Soloist sono valori tecnici di altre righe, per esempio l'ID dell'account e l'identificativo della build. Restano da osservare a testo grande nelle schermate che li mostrano.

## T1 · Ultima uscita di Kendrick Lamar

Il log del tablet registra 10 brani, una prima pagina di 10 album su 11 e di 10 singoli su 23 da `queryArtistOverview`. Questo esclude il ripiego Web API in quel giro. Il log conta gli elementi degli scaffali, senza registrare la presenza del campo `discography.latest`. Dal codice, la pagina mostrava la scheda solo se quel campo era stato letto come un'uscita valida e la ricerca fra i brani era chiusa. Non c'è un limite di età dell'uscita in Fluidify. La risposta completa di Spotify per quell'account e mercato non è disponibile nelle prove.

Se Spotify invia una propria ultima uscita, Fluidify continua a usare quella. Altrimenti sceglie la più recente tra gli album e i singoli o EP con nome e data del catalogo già caricato dal gateway. «Appare in» e raccolte restano fuori dal ripiego. La scheda rimane assente se manca anche un candidato datato. La correzione usa le richieste di rete esistenti. Il log ora indica se la risposta ha dato un'uscita utilizzabile. `ArtistOverviewTest` verifica la scelta prioritaria, il campo mancante, un singolo presente nei risultati aggiunti dopo la prima pagina e l'assenza di candidati validi. `L9ArtistPageUiTest` copre la scheda e il caso senza dati.

## T2 · Il testo resta sul brano precedente

Il secondo giro conferma che il tablet riproduceva «Moonbelt Immolator» dei Cryptic Shift, mentre a 0:57 il lettore mostrava ancora il testo di «One More Time». Il log di riproduzione conferma il brano nuovo. La fonte delle parole mostrate non è registrata. [Prova sul Tab S9](../PROVE-NOTTE-TAB-5-12.md#esiti-dellaggiunta-t-secondo-giro)

La richiesta dei testi poteva abbinare l'ID del brano nuovo ai metadati del precedente, perché Media3 li esponeva con due letture separate. L'attesa rileggeva una copia immutabile dello stato e accettava subito un titolo non vuoto se l'ID era già nuovo. I servizi che cercano per titolo, artista e durata potevano quindi consegnare il testo giusto per il brano sbagliato.

La ricerca ora prende indirizzo, titolo, artista e durata dallo stesso elemento di riproduzione. Quando cambia il brano, il testo sparisce già nella prima composizione. Compare un indicatore durante la ricerca, poi il testo trovato o «Nessun testo». Una risposta della richiesta annullata non può cambiare ciò che si vede. La correzione vale per il pannello laterale e per il lettore a schermo intero, che condividono la ricerca.

`PlayerLyricsTrackTest` usa il lettore Media3 con i metadati aggregati ancora fermi al primo brano. Controlla che la ricerca riceva i dati del nuovo brano, che il testo vecchio sparisca subito e che una risposta vuota mostri «Nessun testo». Una seconda prova fa arrivare una risposta vecchia dopo quella nuova e controlla che resti visibile il testo nuovo.

## T5 · Un solo ascolto nelle statistiche

Il riepilogo di dicembre mostrava «1 ascolti» in più righe. Le classifiche e il brano del mese usavano una frase con il nome fisso al plurale. Anche le due schede dei totali usavano etichette fisse. Ora Android sceglie la forma nelle otto lingue per il brano del mese, le classifiche, il totale degli ascolti e i minuti misurati. Il numero continua a rispettare il formato della lingua della copia. Sotto il minuto l'etichetta è al singolare. [Terzo giro sul Tab S9](../PROVE-NOTTE-TAB-5-12.md#esiti-dellaggiunta-t-terzo-giro)

Ho corretto anche gli ascoltatori mensili e i follower nelle due viste dell'artista, il numero di brani caricati nella ricerca locale e i contatori di scaricamento, compresi gli errori. Il singolare di brani e artisti nelle altre liste e dei giorni di Soloist era già gestito da Android. Il timer del telefono usa «min» e quello dell'orologio propone intervalli da cinque minuti in su. L'etichetta «elementi» della condivisione si usa solo con più file.

`CountPluralsTest` controlla 1 e 2 ascolti in tutte le lingue e i contatori affini. `ListeningStatsPageTest` apre la pagina italiana con un ascolto e un minuto e verifica scheda del brano, totali e due classifiche. I test della ricerca e dei download usano la stessa quantità della pagina.

## Corse Gradle

| Corsa | Esito |
|---|---|
| `fy-tab-ko-back-base` | FAIL nel collegamento delle risorse. L'inserimento iniziale dei testi aveva rovinato i caratteri Unicode dell'hindi. I file sono stati riscritti in UTF-8 prima della prova successiva. |
| `fy-tab-ko-back-base-utf8` | Rosso di riproduzione, con il Wrapped originale. 3 XML, 5 test, 3 fallimenti di `WrappedBackTest` per zero chiusure dopo Indietro. Tema e permessi già verdi. |
| `fy-tab-ko-mirati` | PASS. 7 XML, 31 test riusciti, zero saltati, zero fallimenti. Tre casi di Indietro, nove su coda e condivisione del Wrapped, due su tema e permessi, diciassette su dati e pagina artista. |
| `fy-tab-ko-senza-soloist` | PASS prima della correzione T2. 339 XML, 2.608 test riusciti, zero saltati, zero fallimenti. Manifest release conforme alle 58 voci attese. |
| `fy-tab-ko-mirati-finali` | PASS sul codice con tutti e sette i riscontri trattati. 10 XML, 43 test riusciti, zero saltati, zero fallimenti. In più rispetto ai primi mirati, cambio brano, risposta tardiva, lettura e traduzione dei testi. |
| `fy-tab-ko-plurali` | PASS. 4 XML, 22 test riusciti, zero saltati, zero fallimenti. Forme nelle otto lingue, pagina delle statistiche, contatori di ricerca e scaricamento. |
| `fy-tab-ko-senza-soloist-finale` | PASS sul candidato finale. 341 XML, 2.613 test riusciti, zero saltati, zero fallimenti. Le 58 voci già verificate dal task del manifest coincidono con `release.txt`. |
| `fy-tab-ko-con-soloist-finale` | PASS sullo stesso candidato con `-Pfluidify.soloist=true`. 341 XML, 2.613 test riusciti, zero saltati, zero fallimenti. Le 62 voci del manifest coincidono con `release-soloist.txt`. |
| `fy-tab-ko-apk` | PASS. `:app:assembleDebug -Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a`. Core Rust compilato per entrambe le architetture richieste. |

## APK di prova

| Dato | Valore |
|---|---|
| Codice compilato | `b8939123`, ramo `t3/fluidify-tab-ko` |
| File | `C:\Users\casua\Documents\Fluidify-prove\fluidify-e4-b8939123.apk` |
| SHA-256 | `8de0595d04f285fec9e709ab9f4e8c16dd324125ee9bc9db6a107678ff69d613` |
| Pacchetto | `dev.pampa.fluidify.e4`, 2.1.0-beta.7 (31) |
| Firma | Debug v2 verificata, stesso certificato della copia notturna |

Il filtro dell'app impacchetta il core ARM64 e il runtime Soloist per il tablet. Il core ARM a 32 bit è stato prodotto da Gradle. La copia dell'APK ha lo stesso SHA-256 dell'output di Gradle.

## Prove da rifare sul Tab S9

- Aprire Wrapped in verticale e in orizzontale, in avanzamento e in pausa. Ripetere dopo avere ruotato mentre è in pausa. Un solo Indietro confermato deve chiudere il visore e tornare alla schermata sotto. Annullare un gesto deve lasciare aperto il visore. Verificare anche la X e il foglio di condivisione aperto sopra il visore senza inviare nulla.
- In Laboratorio, con Soloist spento, verificare che la riga ci sia e il collegamento sia assente. Verificare il collegamento acceso nel giro dedicato.
- Nella pagina App, controllare Sistema, Chiaro e Scuro in tutte le otto lingue. Selezionare Scuro e controllare anche nome e sottotitolo di Nero assoluto. Ripristinare tema e lingua della copia.
- In Informazioni, a carattere 200%, leggere tutti i permessi in verticale e orizzontale e scorrere fino all'ultima riga. Verificare che le parti dei nomi restino intere. Ripristinare la scala del testo.
- Riaprire Kendrick Lamar senza ricerca fra i brani. Controllare che la scheda sia sopra «Brani principali» e apra il disco indicato. Aprire la ricerca e verificare che la scheda sparisca finché si cercano i brani. Ripetere su un artista con una nuova uscita. Per un artista senza dati verificabili, annotare quali scaffali arrivano e se contengono uscite datate.
- Riprodurre «One More Time», poi aprire il testo di «Moonbelt Immolator» con lo stesso percorso di T2. Le parole del primo brano devono sparire al cambio. Controllare il risultato del secondo brano, poi passare rapidamente fra due brani con testo e riprovare nel pannello laterale in orizzontale.
- Tornare al riepilogo di dicembre in italiano. Verificare che ogni riga con un solo ascolto dica «1 ascolto» e aprire poi il riepilogo in portoghese brasiliano. Confrontare una riga da un ascolto con una riga che ne ha più di uno. Ripristinare la lingua della copia.
