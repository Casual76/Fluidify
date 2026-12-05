# Prove sui dispositivi — la lista unica della 4.0

Scritta il 4 dicembre 2026 nella verifica d'integrazione 3 ([INTEGRAZIONE-3.md](INTEGRAZIONE-3.md)).
Raccoglie in un posto solo le prove sul telefono, sul tablet e sull'orologio di tutti i lavori della
4.0, senza doppioni. La [verifica d’integrazione 4](INTEGRAZIONE-4.md) ha unito le prove di riproduzione e interfaccia. Le liste di partenza contengono i dettagli.

| Lavoro | Lista di partenza | Tempo dichiarato |
|---|---|---|
| Engine 4.0 e A3 | [engine/PROVE-E4.md](engine/PROVE-E4.md) | 90 min |
| W1a (correzioni nel core) | [correzioni/W1a.md](correzioni/W1a.md), «Cosa provare sul telefono» | 35 min |
| W1b (le strade di Spotify) | [correzioni/W1b.md](correzioni/W1b.md), «Da provare sul telefono» | 30 min |
| Volume AirPods | [correzioni/VOLUME-AIRPODS.md](correzioni/VOLUME-AIRPODS.md), «La prova sul telefono» | 20 min |
| Libreria e pagine | [square/LIBRERIA.md](square/LIBRERIA.md), «Da provare sul telefono» | 45 min |
| Wrapped | [wrapped/WRAPPED.md](wrapped/WRAPPED.md), «Da provare sul telefono» | 45 min |
| Soloist S4–S5 | [soloist/S4-S5.md](soloist/S4-S5.md), prove 1–18 | circa 3 h 45 min |
| Soloist S6–S7 | [soloist/S6-S7.md](soloist/S6-S7.md), prove 19–29 (la 29: il focus dopo INT-3) | circa 2 h 15 min |
| Riproduzione e Connect (R10, R12, R13, C25, C26, C24, C18 sull'orologio, Soloist subito) | [correzioni/RIPRODUZIONE.md](correzioni/RIPRODUZIONE.md) | circa 2 h 05 min (A14–A20 e B27–B30) |
| Interfaccia e R26 | [INTERFACCIA.md](INTERFACCIA.md) | circa 1 h sul S25 (+5 min per A25) e 10 min sul Tab nel blocco A (A21–A27), 12 min sul S25 nel blocco B (B5 e B31) |
| Engine R27 | [engine/R27.md](engine/R27.md) | 5 min nel blocco A (A28) e 5 min nel blocco B (B32) |

Ogni prova si segna **PASS**, **FAIL** oppure **NV** (non verificabile: manca una condizione, per esempio
Spotify non rifiuta mai i brani durante la sessione). Per un FAIL basta scrivere il numero della prova,
il dispositivo e cosa si vede. Nel registro di Android le righe utili hanno i tag `SquareGateway`,
`SquareUi`, `SpotifyLibrary`.

## Una regola prima di tutto: il foglio di condivisione

Il foglio di condivisione di Android mostra i **contatti veri** di Alessio. Le prove segnate con
**⚠ foglio** si fanno così: si apre il foglio, si guarda che compaia, e si chiude con **Indietro**,
**senza scegliere niente** (né un contatto, né un'app). Questo vale anche quando il foglio si apre durante una prova in un'altra lingua.

- **A10** «Segnala un problema»: l'apertura del foglio Condividi dello ZIP (il salvataggio in File invece
  si fa per intero);
- **A23** Wrapped e **A27** Segnala un problema: apertura del foglio dopo «Altre app…» o la preparazione dello ZIP;
- **B21** Jam: «Condividi il link della Jam». Il QR sullo schermo basta all'altro telefono per entrare.

## Gli APK

Lo stesso APK del telefono serve per **tutti e due i blocchi**: è la copia di prova `.e4`
(`dev.pampa.fluidify.e4`, si installa **accanto** a Fluidify vero, non sopra) fatta con Soloist dentro.
Soloist resta spento finché non lo si accende nel Laboratorio, quindi il blocco A si fa prima di
accenderlo. La coppia firmata la prepara l'orchestratore (comando in [engine/PROVE-E4.md](engine/PROVE-E4.md),
da lanciare **con** `-Pfluidify.soloist=true`); lui fa anche l'installazione via adb.

## Quanto dura, in breve

| Blocco | Galaxy S25 | Tab S9 | Galaxy Watch7 | In tutto (a occhio) |
|---|---|---|---|---|
| **A, senza Soloist** | circa 6 h 30 min | circa 45 min | circa 40 min (insieme al telefono) | circa **7 h 15 min** (+5 min per A25) |
| **B, Soloist** | circa 6 h 15 min | circa 1 h 30 min | circa 25 min (insieme al telefono) | circa **7 h 45 min** |

I tempi dell'orologio sono **dentro** quelli del telefono (si prova con tutti e due in mano). Il Tab S9
si può fare in un momento diverso, perché le sue prove non dipendono da quelle del telefono, ma il Tab
esce con Alessio la mattina e torna verso le 14.

## Cosa serve da Alessio

| Cosa | Blocco A | Blocco B |
|---|---|---|
| **Login a Spotify sulla copia `.e4`** (S25, Tab, e l'orologio che lo prende dal telefono) | sì, all'inizio | già fatto nel blocco A |
| **Codice a 6 cifre dell'orologio** («Associa nuovo dispositivo» nel debug wireless): serve all'orchestratore per installare la copia `.e4` sull'orologio, prima della sessione | sì | solo se l'orologio è stato riavviato |
| **App Spotify personale** (la Web API di W1b): per le prove «con la tua app collegata» | sì | no |
| **PC con l'app Spotify** sulla stessa Wi-Fi | sì (W1a, W1b) | sì (collegamento, trasferimenti, volume) |
| **AirPods** con «conversazione che abbassa il volume» accesa; un file locale lungo e un video sul telefono | sì (A8) | sì, AirPods Pro 3 (B14) |
| **Auto** con Android Auto (o l'emulatore DHU sul PC) | sì (A12) | no |
| **Una telefonata** (qualcuno che chiama, o un vocale in un'altra app) | sì (A5, A7) | sì (B15) |
| **Chiave Soloist**: Alessio la crea su `developer.spotify.com/dashboard/soloist` e la incolla **sul telefono**, mai in chat | no | sì |
| **Secondo account Spotify e un secondo telefono**, solo per la Jam | facoltativo (A7, prova 11 del Wrapped) | sì (B21), e facoltativo B24 |
| Cuffie col filo o Bluetooth non-AirPods, un navigatore | no | sì (B15) |
| DAC USB | no | facoltativo (B22) |
| Poter spostare la data del telefono | no | sì, verso la fine (B23, B25) |
| Secondo APK `.e4` senza Soloist, con lo stesso certificato | facoltativo (A25) | no |

---

## Blocco A — senza Soloist

Copia `.e4` con Soloist **spento**. Si fa su S25 salvo dove è scritto Tab o orologio. L'ordine consigliato
è quello delle righe: prima installazione e accesso, poi le pagine (che non cambiano niente), poi la
riproduzione, poi le cose che usano altri apparecchi, e alla fine «Segnala un problema», che serve anche
a raccontare un difetto trovato prima.

| # | Dove | Prova | Da | Tempo |
|---|---|---|---|---|
| A1 | S25, orologio, Tab | **Installazione e accesso.** La coppia `.e4` sta accanto alle copie vere. Le tre scorciatoie E4. Da un'altra app aprire un link `spotify:`, uno `open.spotify.com` e uno `link.tospotify.com`: la copia `.e4` **non** compare fra le scelte. Alessio accede a Spotify (un solo accesso in corso), poi si riavvia la copia: l'accesso resta. Login sul Tab. **C12**: esci e rientra; la pagina 127.0.0.1 si chiude da sola e torna all'app (se c'è, anche con un altro browser) | E4 riga 1, W1a 9 | 15 min (+5 Tab) |
| A2 | S25 | **Colore e temi.** Con il lettore vuoto e senza preferenze nello Store verificare Iris su telefono e widget. Da «Account Pampa» aprire lo Store. Nello Store aggiornato alla R28, aprire «Aspetto» e verificare un solo pallino Iris. Con un indaco salvato prima dell’aggiornamento il pallino Iris è selezionato. Scegliere anche un altro accento e verificare che telefono e widget lo seguano. Riprodurre due brani con copertine diverse, cambiare brano con un menu aperto e poi svuotare il lettore. Verificare che vinca la copertina e che poi torni il colore scelto. Provare chiaro, scuro e nero assoluto. | E4 riga 2 | 15 min |
| A3 | S25 | **Libreria e pagine** (LIBRERIA 1–8): libreria con doppioni (C14), «Vai all'album / all'artista» (L1), la «E» (L7), data d'uscita (L8), pagina artista (L9), album intero in una playlist con **playlist di prova vuota** (L5, con Ferma/Continua e modalità aereo), ricerca a pagine (L10, ricerche recenti in A21), ordinamento per playlist (L11). Testo grande e TalkBack dove è scritto | LIBRERIA 1–8 | 37 min |
| A4 | S25 | **Pagine senza e con la tua app** (W1b 1–10): pagina artista prima di collegare la Web API (brani top, singoli oltre i primi 10, «This Is», ascoltatori mensili, play), poi con l'app collegata (in più i generi); segui/smetti; il + e la spunta di playlist e album (doppio tocco, una volta sola in libreria); elimina una playlist di prova; crea playlist senza e con la tua app (nome giusto, privata, rinomina); aggiungi un amico dal link del suo profilo; home senza e con la tua app; testi (LRCLIB, una canzone di nicchia); Aria (facoltativo). In più dalla riga 5 di E4: **Canvas** su un brano che lo ha, e un passaggio con Connect | W1b 1–10 (meno 8), E4 riga 5 | 30 min |
| A5 | S25, orologio, PC | **Riproduzione (W1a e C20).** C15: salti in pausa 6–8 volte, play parte il brano mostrato; avanti e indietro in pausa → riparte dall'inizio; play dal PC o dall'orologio dopo due salti; musica passata al PC e tornata (continua il brano del PC); telefonata con due salti durante la chiamata. C16: alternare due brani dieci volte. C17: modalità aereo 5–10 s subito dopo «successivo». C18 (facoltativo): 30–40 salti veloci, l'avviso compare **una volta**. C21: conteggio della notifica dei download, poi togliere la playlist mentre scarica. **C20**: sul primo brano, dopo qualche secondo, «Precedente», scorrimento a destra sulla copertina e sul mini player riportano all'inizio; sul secondo tornano al primo. Un file locale con gli effetti di Fluidify; ascolto offline e ritorno online | W1a 1–8, E4 riga 6 | 40 min |
| A6 | Tab S9 | **Tablet.** Home, Libreria e Cerca con la posizione delle liste; griglia/elenco con tocco e pressione lunga, menu con testo grande, «nuova playlist»; pannello laterale del lettore, rotazione, ritorno dal bordo e da impostazioni annidate; navigazione a tre tasti e un foglio fino al bordo. Libreria: date e pagina artista in nero assoluto e in orizzontale, «Vai all'album» dal titolo nel lettore a due colonne | E4 riga 3, LIBRERIA 2 e 9 | 20 min |
| A7 | S25, orologio, Tab | **Wrapped** (WRAPPED S25 1–13, Tab 1–3): chip «Wrapped» dopo «Tutto», card e «Solo per te», storie (la canzone di prima si ferma), play da notifica, cuffie e **orologio**, **chiamata** durante le storie, altro account (facoltativo), temi e lingua. Per la canzone in coda, la condivisione e il visore seguire A22, A23 e A26 nella stessa sessione del Wrapped. Con «Rimuovi animazioni» guardare anche fuori dal Wrapped, in home, player e vetro (R7 dell'engine, difetto 2). Sul Tab: verticale, rotazione a metà storia, chiusura | WRAPPED S25 1–13, Tab 1–3 | 35 min (+10 Tab) |
| A8 | S25, AirPods | **AirPods.** Riaggancio, volume, modalità di ascolto, ripresa. Poi il volume che restava basso: file locale e video con spostamento mentre si parla, volume cambiato a mano, uscita cambiata sull'altoparlante, secondo play durante la ripresa (difficile: se non riesce è NV), e il controllo con un brano di Spotify | E4 riga 7, VOLUME-AIRPODS 1–6 | 25 min |
| A9 | orologio, S25 | **Orologio.** Iris col lettore vuoto, colore della copertina col brano; comandi dall'orologio, Tile, complicazione con copertina e progresso; passaggio al lettore autonomo; download e ascolto con le cuffie, anche dopo aver riaperto le app | E4 riga 6 | 15 min |
| A10 | S25 (o Tab) | **Segnala un problema.** Una frase innocua, cattura dall'app, anteprima, esclusione dello screenshot; ZIP anche offline; **salvataggio in File** e apertura dello ZIP salvato. **⚠ foglio**: aprire «Condividi», vedere che compare, chiudere con Indietro senza scegliere niente. Diagnostica locale accesa e spenta, pagina dei dati, si possono cancellare, nessun tasto «Invia». Funzioni sperimentali: la riga «Soloist» c'è (non accenderla ora) | E4 riga 4 | 10 min |
| A11 | S25 | **Informazioni**: lo stato del controllo aggiornamenti e il canale si leggono | E4 riga 7 | 2 min |
| A12 | auto (o DHU), S25 | **Android Auto.** Libreria, ricerca a voce o con la tastiera (escono risultati), comandi della sessione, ritorno al telefono | E4 riga 7, W1b 8 | 8 min |
| A13 | S25, orologio | **Facoltativo — C10, aggiornamento.** Solo se l'orchestratore ha un secondo APK `.e4` con la stessa firma: installarlo sopra senza disinstallare. L'accesso resta (anche sull'orologio), con coda e download | W1a 10, E4 riga 1 | 5 min |
| A14 | S25, PC | **R10, continua se chiudi l’app.** L’interruttore in Impostazioni → Riproduzione è spento di serie. Con una playlist in ascolto, togliere Fluidify dalle recenti e verificare che si fermi. Accenderlo e riprovare sia a brano partito sia subito dopo aver premuto play da un avvio a freddo, mentre il brano carica. La musica prosegue e si può mettere in pausa dalla notifica. Riprovare con un file del telefono. Con la musica in pausa o in ascolto sul PC, togliere Fluidify dalle recenti chiude il servizio del telefono e il PC continua. Rispegnere l’interruttore | RIPRODUZIONE R10 | 15 min |
| A15 | S25, PC | **R12, volume remoto.** Con la musica sul PC, i tasti del telefono regolano il PC in 16 passi. Premere più volte durante il passaggio al telefono, poi controllare che le pressioni successive regolino il volume di Android e che quello del PC si stabilizzi. Se disponibile, usare un dispositivo che non pubblica il volume e verificare che i tasti restino al telefono. Provare anche il PC in pausa che si disconnette | RIPRODUZIONE R12 | 10 min |
| A16 | S25, PC, orologio | **R13, modello in Spotify.** Dare a telefono e orologio un nome personale nelle impostazioni di Android. Con la copia `.e4`, cercare «Galaxy S25 (Fluidify prova)» nel selettore di Spotify sul PC. Verificare lo stesso nome nella riga «Dispositivo Connect» sul telefono e nella riga del telefono vista dall’orologio, sia con il telefono attivo sia con la musica sul PC. Far suonare l’orologio da solo e verificare «Galaxy Watch7 (Fluidify prova)» in Spotify | RIPRODUZIONE R13 | 5 min |
| A17 | S25, cuffie, AirPods | **C25, tasto delle cuffie ad app chiusa.** Verificare per prima cosa che il tasto arrivi al ricevitore: mettere una playlist in pausa, togliere Fluidify dalle recenti e aspettare che sparisca la notifica. Con le cuffie normali e poi con gli AirPods, premere play e controllare che riprendano coda e posizione. Ripetere su un’installazione di prova senza coda salvata e con una coda salvata ma con accesso Spotify scaduto o revocato. In entrambi i casi aspettare almeno 45 secondi e verificare che il tasto non faccia partire musica, non lasci una notifica bloccata e non faccia chiudere l’app. Ad app aperta ripetere i gesti AirPods e controllare pausa e ripresa una volta sola | RIPRODUZIONE C25 | 15 min |
| A18 | S25, PC | **C26, scelta durante «suona qui».** Lasciare un brano vecchio in pausa sul telefono e avviare musica sul PC. Dal selettore indicare il telefono, scegliere subito un brano diverso e premere play anche mentre carica. Deve partire una volta sola il brano appena scelto, senza far sentire prima quello vecchio. Al giro successivo premere pausa durante l’attesa. La coda nuova resta in pausa e i comandi non tornano al PC | RIPRODUZIONE C26 | 10 min |
| A19 | orologio | **Facoltativo — C18 sull'orologio.** Difficile da provocare (come A5): se durante la sessione l'orologio, suonando da solo, non riesce ad avviare i brani per un rifiuto di Spotify, compare l'avviso «Spotify al momento non permette…» una volta sola; con l'app dell'orologio chiusa, una notifica silenziosa. Se non succede: NV | RIPRODUZIONE C18 | 5 min |
| A20 | S25 (Android 17), orologio, auto o DHU | **C24, controlli Media3.** Per il tasto delle cuffie ad app chiusa vale A17. Con la coda in pausa, togliere Fluidify dalle recenti e aspettare 2 minuti a schermo spento. Controllare che la scheda di Android mostri la coda con l’account valido e che riprenda solo al play. Dopo l’uscita dall’account la scheda non deve recuperare la vecchia coda. Verificare play, pausa, salti, shuffle e ripeti da notifica, schermo bloccato e Android Auto, oltre a widget, file locale e video. Dall’app Fluidify sull’orologio provare play, pausa, salti, coda e volume sul telefono. Con l’orologio che suona da solo, ripetere dai controlli Wear OS e dalle cuffie abbinate direttamente al polso. Se disponibili, provare PampAI firmata con lo stesso certificato e un controller di un’altra app senza privilegi. PampAI comanda e l’altro può leggere cosa suona | RIPRODUZIONE C24 | 30 min |
| A21 | S25 | **Ricerche recenti** (da fare dopo A3). Cerca e suona due brani. Cerca un artista e aprilo; poi un album e una playlist. Svuota la casella: in cima alle ricerche recenti ci sono la playlist, l'album e l'artista (foto tonda), con sotto «Playlist», «Album», «Artista»; i brani suonati restano. Tocca l'artista: si apre e torna in cima. Trascina l'album **a destra**: sparisce, «… tolto dalle ricerche recenti · Annulla»; **Annulla** lo rimette al suo posto. Trascina un album a sinistra e verifica che la coda resti uguale. Trascina un brano a sinistra: entra in coda e resta nelle ricerche recenti. Da «…» togli un altro brano e aspetta 5 secondi: resta tolto anche riaprendo l’app. Tocca un brano: suonano solo i brani della lista, in ordine. Cambia la lingua dell'app in inglese: «Artist», «Album», «Playlist». Esci dall'account e rientra con lo stesso: le ricerche recenti ci sono ancora. Con **TalkBack**: su una riga di album c'è l'azione «Togli dalle ricerche recenti». Su un brano c'è anche l'azione per aggiungerlo in coda. Quando compare «Annulla», TalkBack la legge | INTERFACCIA | 8 min |
| A22 | S25, PC | **Wrapped, la canzone in coda.** Con una canzone in riproduzione apri le storie, vai a una storia con la canzone in fondo e toccala: la pillola mostra la spunta e «… aggiunto alla coda» (TalkBack lo annuncia), **le storie restano aperte**, la canzone di prima resta in pausa. Tocca di nuovo: non succede niente. Chiudi: la canzone di prima riparte dal suo punto e, aprendo la coda, quella del Wrapped è subito dopo. Ripeti mentre suona un **file locale**: tocca la pillola, controlla il messaggio di rifiuto e che la pillola resti azionabile, senza spunta. Torna a un brano Spotify, riapri e riprova. Ripeti con la musica su Spotify sul PC: la pillola conferma e nella coda del PC la canzone compare una sola volta | INTERFACCIA, INTEGRAZIONE-4 | 9 min |
| A23 | S25, Tab | **Wrapped, condividere e salvare una storia.** Su una storia con copertine tocca **Condividi**: l'avanzamento si ferma subito, anche mentre si prepara l'immagine, e la musica continua. Chiudi il foglio con Indietro e controlla che la storia riparta. Durante la preparazione ripeti e chiudi il Wrapped con **X**, **Indietro** e spegnendo lo schermo: al ritorno nessun foglio sopra la home. Ripeti sulla storia dei minuti e controlla il numero finale. Tocca **Salva in File**, salva in Download, torna a Fluidify e apri il PNG da Download: deve essere leggibile, verticale, **1080 × 1920**, con le parole, le copertine, l'eventuale canzone e la firma. Ripeti annullando nel selettore. **⚠ foglio**: **Altre app…** apre il foglio di Android, da chiudere senza scegliere. Prova con **TalkBack**, in orizzontale su Tab e, durante la preparazione, con un cambio che ricrea l'attività: la storia torna a scorrere se riappare senza il foglio | INTERFACCIA | 13 min (+5 Tab) |
| A24 | S25, orologio | **Lingue.** Lingua dell'app **portoghese**: Impostazioni (deve dire «Configurações», «Arquivos locais», «Excluir», «Baixando…», mai «Definições», «ficheiro», «ecrã», «telemóvel»), Statistiche d'ascolto, il widget («Tocando agora»), e sull'**orologio** in portoghese «Carregando…», «Downloads», «Tocando agora». Nell’errore di modifica delle playlist cerca «conexão» e «conta conectada». **Francese**: Impostazioni → Account (frasi col «vous»: «Votre application…», «Depuis vos recherches» nella ricerca). **Tedesco**: Impostazioni → riga Account «Dein Konto…». Rimetti l'italiano | INTERFACCIA | 8 min |
| A25 | S25 | **Facoltativo — passaggio a una build senza Soloist.** Servono i due APK di prova `.e4` installabili sugli stessi dati. Accendi Soloist nella build che lo contiene, passa a quella senza e apri Impostazioni → App: la sezione «Funzioni sperimentali» e la riga Soloist sono nascoste. Torna alla build con Soloist e controlla che la riga riappaia con la scelta accesa. Spegnilo prima di continuare il blocco A | INTERFACCIA | 5 min |
| A26 | S25, Tab | **Wrapped, il visore nuovo (R26).** Le storie salgono dal basso sopra la barra e il mini player. Tocco a destra avanti, a sinistra indietro; dito tenuto: la storia si ferma, dopo un po' le barre spariscono e tornano alzando il dito (la musica continua); trascinando giù poco torna su, oltre chiude; Indietro chiude. Fra le storie lo sfondo cambia colore piano (niente salti). Storia per storia, controlla parole, tasti, ora e maniglia mentre passano gli aloni, anche sui fondi intermedi. Controlla che le barre di Android tornino normali alla chiusura. **Testo grande al 200%**: il numero dei minuti e i titoli grandi non escono dallo schermo (si rimpiccioliscono, nessuna parola spezzata). Trascina giù per chiudere partendo dalla zona del testo, prima mentre la colonna può ancora scorrere e poi quando è in cima. Riprova partendo fuori dal testo e controlla X e Indietro. **TalkBack**: le storie non vanno avanti da sole, si sente la storia intera e «Storia 2 di 5», azioni «Storia successiva», «Storia precedente», «Metti in pausa le storie», «Chiudi il Wrapped», i due tasti in fondo; in **tedesco** «Story 2 von 5». **Rimuovi animazioni**: le storie si danno il cambio sfumando. Pausa e Muto: la canzone di prima riparte; Alla chiusura con X, trascinamento, Indietro o schermo spento, la canzone riparte dal suo punto con la stessa coda. **Tab** in orizzontale: le parole in una colonna centrale, il fondo a tutto schermo | INTERFACCIA | 15 min (+5 Tab) |
| A27 | S25 | **«Segnala un problema» nelle lingue (R26).** Lingua dell'app **tedesca**: Informazioni → «Problem melden», il foglio dice «Was stimmt nicht?», «Was gesendet wird», «Alles anzeigen, was gesendet wird»; «ZIP-Datei vorbereiten» → il foglio Condividi in tedesco («In Dateien sichern», «Weitere Apps…»). **⚠ foglio**: non scegliere niente, chiudi con Indietro. Lo stesso, più in fretta, in **portoghese** e in **turco**. Rimetti l'italiano | INTERFACCIA | 6 min |
| A28 | S25 | **Colore Pampa (R27).** A lettore vuoto, annota la scelta iniziale di Pampa Store. Seleziona il colore di serie e osservalo sul telefono e sul widget. Poi in Aspetto di Pampa Store scegli un accento dello stesso colore (`#504CC7` in chiaro, `#8A89E2` in scuro) e torna a Fluidify. L’accento deve essere lo stesso visto prima, sia in chiaro sia in scuro. Avvia un brano con una copertina di colore diverso e controlla che l’accento la segua. Ripristina la scelta dello Store che avevi all’inizio | R27 | 5 min |

Totale S25 circa **6 h 30 min**, più **5 min** se si fa A25. Sul Tab S9 circa **45 min**
(A1, A6, A7, A23, A26). Se serve dividere la sessione sul telefono, fare **A1–A5** (circa 2 h 20 min),
poi **A6–A13** (circa 1 h 40 min sul telefono), infine **A14–A28** (circa 2 h 30 min, più A25 se fattibile).
A21 si può fare subito dopo A3. Quando si apre il Wrapped in A7, si possono fare insieme A22, A23 e A26.

Il tasto delle cuffie ad app chiusa si prova in A17. Le ricerche recenti si verificano in A21, la canzone
in coda in A22 e i gesti del Wrapped in A26, anche quando si parte da A7. La riga 5 di E4 (pagina artista, Segui, creare una playlist privata) è dentro A4; la riga 6
di E4 (salti in pausa, rete che cade, rifiuti, download) è dentro A5; griglia/elenco del Tab (E4 riga 3 e
LIBRERIA 1) contati una volta; la ricerca in Android Auto (E4 riga 7 e W1b 8) una volta; l'aggiornamento
sopra la copia (E4 riga 1 e W1a 10) una volta, in A13.

---

## Blocco B — Soloist

Stessa copia `.e4` (con Soloist dentro), stesso account. Si comincia accendendo Soloist dal Laboratorio.
Serve la **chiave Soloist** che Alessio crea sul sito di Spotify e incolla sul telefono, e per la Jam un
**secondo account con un secondo telefono**. L'ordine mette prima la guida e il suono, poi i comandi, poi
gli altri apparecchi, poi le cose che rompono qualcosa apposta (guasti, data spostata, uscita
dall'account, altro account), che vanno per ultime.

Le prove 19–21 di S6–S7 (la guida) sostituiscono le prove 2–4 di S4–S5 (fatte con la pagina di prova):
qui restano solo i controlli di 2 e 4 che la guida non copre.

| # | Dove | Prova | Da | Tempo |
|---|---|---|---|---|
| B1 | S25 | Icona «Soloist (prova)»; la pagina di prova si apre. (Le 12 `libsq*.so` nell'APK le ha già controllate il PC: vedi INTEGRAZIONE-3) | S4–S5 1 | 3 min |
| B2 | S25 | **Accendere Soloist**: Impostazioni → App → Funzioni sperimentali → riga «Soloist» con «Sperimentale» e l'avviso, conferma; la guida si apre da sola; testo grande (200 %) e TalkBack leggono i passi; «Più tardi» chiude. La pagina di prova mostra lo stesso interruttore, e spegnerlo lì lo spegne nelle impostazioni (poi riaccendere) | S6–S7 19, S4–S5 2 | 13 min |
| B3 | S25 | **Guida, chiave e download.** Apri il sito, incolla, salva: il gestore di password **non** propone niente; la chiave sparisce dal campo e non compare da nessuna parte; pillola «Scarico Soloist», poi «Scaricato e controllato: build … giorni» (SHA a 12 caratteri); TalkBack legge la pillola | S6–S7 20, S4–S5 3 | 10 min |
| B4 | S25, PC | **Guida, collegamento.** Il nome nella guida è identico a quello nell'app Spotify del PC; durante il collegamento il PC mostra **un solo** telefono, «Galaxy S25 · Soloist (Fluidify prova)»; pillola «In attesa di Spotify», «Collegato», account giusto; entro 2–3 minuti nel registro «account same». (Il caso «altro account» si fa alla fine, B24) | S6–S7 21, S4–S5 4 | 15 min |
| B5 | S25 | **Pagina di Soloist e suono.** Account, build a 12 caratteri, giorni, «Suona con: Soloist», nessun interruttore «Soloist senza normalizzazione» e «Bit-perfect: No, la normalizzazione del volume è accesa». Se il motore è fermo, avvialo da **Riprova** e controlla la stessa dicitura quando parte. Con una playlist da Fluidify ascolta il suono e verifica formato float e reticolo «16-bit» o «24-bit». Il passaggio da librespot si ascolta in B27. «Copia il registro» incollato in una nota: nessun nome dell'account. Una playlist «Mix» di Spotify: «FLAC 24/44,1 · Mix» mentre mixa | S4–S5 5, S6–S7 22, INTERFACCIA | 27 min |
| B6 | S25 | **Comandi.** Pausa, play, seek, avanti e indietro (anche 5 di fila), shuffle, ripeti: risposta rapida, nessun brano sbagliato, notifica e schermata di blocco giuste, gli effetti non cambiano niente. Badge del player, karaoke assente, luci che seguono la musica; con librespot torna tutto. **Focus**: con le storie del Wrapped aperte, play dal PC su «Galaxy S25 · Soloist (Fluidify prova)» → Soloist **non** copre le storie (riparte quando si chiudono); play dall'app → sì | S4–S5 6, S6–S7 23 e 29 | 30 min |
| B7 | S25, PC | **Volume** dal PC e coi tasti del telefono: il suono non si «schiaccia», il PC vede il volume, nessun salto all'avvio | S4–S5 7 | 10 min |
| B8 | S25, orologio, PC | **Smart Shuffle** su una playlist: spento → shuffle → Smart Shuffle → spento; badge «· Smart Shuffle»; stelline in coda; sul PC risulta acceso. Shuffle dall'orologio o dalla notifica: si accende e spegne alla lettera. Modalità aereo con lo Smart Shuffle: librespot riparte dalla playlist | S6–S7 24 | 15 min |
| B9 | S25, orologio, PC | **Coda.** «Aggiungi in coda» da app e orologio, togliere e spostare un brano: il brano aggiunto suona dopo, la coda sul PC cambia uguale | S4–S5 16 | 10 min |
| B10 | S25 | **Brano scaricato e rete.** Coda con un brano scaricato (va su librespot, poi si torna a Soloist); modalità aereo a metà brano: librespot riparte dallo stesso brano e dalla stessa posizione; con la rete la coda dopo torna a Soloist | S4–S5 8 | 20 min |
| B11 | S25, PC | **Trasferimenti col PC**: dal PC si sceglie «S25 · Soloist» (il telefono lo mostra con Soloist); dal selettore si sceglie il PC; di nuovo «questo telefono» (anche dall'uscita audio di Android): stesso brano, quasi stessa posizione | S4–S5 9 | 20 min |
| B12 | PC | Lista dei dispositivi e cronologia dopo 3 brani: il telefono **una volta**, ogni brano una volta | S4–S5 12 | 10 min |
| B13 | orologio, S25 | **Orologio con Soloist**: play, pausa, salti e volume; la lista dei dispositivi dell'orologio non mostra Soloist a parte; musica sull'orologio da solo, poi «passa al telefono»: suona Soloist dal punto giusto | S4–S5 10 | 20 min |
| B14 | S25, AirPods Pro 3 | Togliere un auricolare, gesti: pausa e ripresa giuste | S4–S5 11 | 10 min |
| B15 | S25 | **Interruzioni**: telefonata (o video) mentre suona Soloist, pausa e ripresa; navigatore che abbassa il volume; staccare cuffie col filo o Bluetooth non-AirPods: pausa, niente musica dall'altoparlante | S4–S5 17 | 10 min |
| B16 | S25 | **Wrapped con Soloist**: storie (la canzone si ferma), «Pausa» e «musica no» (riparte), chiusura (stessa coda e punto) | WRAPPED 14 | 5 min |
| B17 | S25 | **DJ**: la riga «DJ» c'è in home solo con Soloist; il DJ parte e parla fra i brani | S6–S7 26 | 5 min |
| B18 | S25 | **Licenze**: Informazioni → «Licenze di Soloist» con Square, glibc (con i sorgenti), GCC; ZXing nei crediti dell'engine | S6–S7 28 | 3 min |
| B19 | S25 | Passare dal Wi-Fi ai dati a metà brano: nessun passaggio a librespot | S4–S5 18 (prima parte) | 5 min |
| B20 | S25 | **DAC USB**, se c'è: bit-perfect **no** con la normalizzazione accesa (atteso), tasti del volume | S4–S5 14 | 10 min |
| B21 | S25, secondo telefono | **Jam.** «Avvia una Jam», il **QR** sullo schermo, l'altro telefono entra inquadrandolo, si vede chi c'è, «Chiudi la Jam». **⚠ foglio**: «Condividi il link della Jam» si apre e si chiude con Indietro senza scegliere niente. Al contrario: «Entra in una Jam» col lettore di Google (nessun permesso della fotocamera; la prima volta Google Play può scaricarlo), «Esci dalla Jam»; un QR qualsiasi: «Questo codice non è una Jam». Durante una Jam ospitata chiudere Soloist a forza: niente QR, solo «Chiudi la Jam». Il controllo del registro (nessun token né id della sessione) lo fa l'orchestratore via adb | S6–S7 25 | 30 min |
| B22 | S25 | Chiudere Fluidify dal multitasking con Soloist davanti: Soloist si ferma, il PC vede il telefono una volta | S4–S5 18 (seconda parte) | 5 min |
| B23 | S25 | **Guasti**: chiudere Soloist a forza due volte (riavvio, poi riserva valida oppure librespot). La scadenza si verifica in B35 | S4–S5 13 | 15 min |
| B24 | S25 | **Rinnovo**: con una build a 6 giorni dalla scadenza e una candidata più recente, la notifica «Soloist va aggiornato» apre la pagina e «Aggiorna» funziona | S6–S7 27 | 10 min |
| B25 | S25 | Uscire dall'account con Soloist davanti: Soloist si ferma, spariscono la coda e il registro del vecchio account e la pagina chiede di configurare di nuovo Soloist al prossimo accesso | S4–S5 18 (terza parte) | 5 min |
| B26 | S25, PC | **Facoltativo — altro account.** Collegare Soloist a un altro account Spotify: Soloist non suona e non accetta comandi durante la verifica. Al conflitto si ferma e suona librespot (registro «account mismatch»); nella guida il messaggio e «Dimentica e ricollega» | S4–S5 15, S6–S7 21 | 10 min |
| B27 | S25, PC | **Soloist subentra.** Con Soloist configurato ma spento, far suonare una playlist in shuffle su librespot. Prendere nota del brano e dei tre successivi. Accendere Soloist e controllare badge, stessa coda e prossimi tre brani nello stesso ordine. Annotare silenzio e doppio suono sentiti nel passaggio. Ripetere con la coda in pausa. Il badge passa a Soloist senza audio e il primo play suona con Soloist. Durante un altro passaggio premere pausa, scegliere una coda diversa o trasferire al PC. Vale l’ultima scelta. Ripetere con brano scaricato, file del telefono, senza rete e con musica sul PC. Se Soloist accetta un brano ma non produce audio, osservare subito il selettore Spotify sul PC e la destinazione mostrata sul telefono. Entro 8 secondi più la pulizia (al massimo 2,5 secondi), librespot deve restare o tornare in ascolto senza passare la coda allo specchio di Soloist. Annotare se il dispositivo attivo cambia sul PC e dove torna. Se il caso non si presenta, segnare NV | RIPRODUZIONE «Soloist subito» | 20 min |
| B28 | S25, PC | **R12 con Soloist.** Verificare «Galaxy S25 · Soloist (Fluidify prova)» nel selettore del PC. Su Soloist, i tasti regolano il volume di Android. Con la musica passata al PC, i tasti regolano il PC appena torna lo specchio. Premere rapidamente mentre si riporta la musica sul telefono e controllare che gli ultimi comandi abbiano effetto solo sul telefono | RIPRODUZIONE R12 e R13 | 5 min |
| B29 | S25 | **R10 con Soloist.** Con l’interruttore acceso, togliere Fluidify dalle recenti durante il primo caricamento e a musica avviata. La musica prosegue e si ferma dalla notifica. Ripetere con coda in pausa e con il PC in ascolto. Il servizio del telefono si chiude mentre il PC continua a suonare. Rispegnere l’interruttore | RIPRODUZIONE R10 | 5 min |
| B30 | S25 | **C26 dopo Soloist.** Lasciare un brano in pausa su librespot, avviare Soloist e scegliere un brano scaricato. Premere play mentre si torna a librespot. Deve suonare il brano scaricato senza riprendere la coda vecchia o mandare il play a Soloist. Ripetere premendo pausa durante il caricamento | RIPRODUZIONE C26 | 5 min |
| B31 | S25 | **Laboratorio (R26).** Con Soloist acceso, la sua riga nelle Funzioni sperimentali mostra sotto la descrizione «**Impostazioni di Soloist ›**»: il tocco (anche un po' sopra o sotto la scritta) apre la pagina di Soloist e **non** spegne Soloist; sotto la sezione **non** c'è più la riga «Soloist ›» di prima. Con **TalkBack** la riga è un interruttore con l'azione «Impostazioni di Soloist». Lingua dell'app **francese**: titolo «Fonctions expérimentales», la riga di Soloist dà del «vous» («si votre abonnement l'inclut»), il collegamento «Réglages de Soloist»; spegni e riaccendi: la conferma «Activer « Soloist » ?» e l'avviso in francese. In **tedesco** «Soloist-Einstellungen». «Segnala un problema» → «Mostra tutto quello che parte»: la sezione si chiama «Registro di Soloist» (in tedesco «Soloist-Protokoll»). Rimetti l'italiano | INTERFACCIA | 10 min |
| B32 | S25 | **Primo tocco fuori dalla card di Soloist (R27).** Durante il download o l’abbinamento, apri la card dalla pillola in alto. Tocca una riga di navigazione fuori dalla card. La card si chiude, l’attività continua e resti nella stessa pagina. Tocca di nuovo la stessa riga e verifica che la pagina si apra. Se l’attività è troppo breve per aprire la card, segna NV | R27 | 5 min |
| B33 | S25, Wear, PC, seconda app di collaudo | **Canali locali.** Verificare la chiusura di ZeroConf dopo annullamento, abbinamento completato, morte del processo dell'app e scadenza dei dieci minuti con il timer nativo. Riaprire e verificare che non restino processi di abbinamento. Durante la riproduzione controllare i listener TCP e l'accesso negato al socket Unix dalla seconda app. Interrompere solo il WebSocket mentre suona un brano. Toccare pausa e provare a spostarsi nel brano. I comandi risultano sospesi, il player mostra ancora che il brano suona e la coda resta su Soloist. Provare pausa anche dal Wear e verificare che mostri l'avviso e la riproduzione in corso. Alla riapertura confrontare stato e coda, poi riprovare play, pausa e seek senza riavviare il processo. | S8 4 | 25 min |
| B34 | S25, Wi-Fi attivo | **Offline manuale e spegnimento.** Provare durante la riproduzione, durante lo scaricamento e mentre il rinnovo prepara il file su disco. Controllare che Soloist si fermi subito, che il puntatore conservi la build precedente se il permesso è revocato prima della pubblicazione e che i brani scaricati restino disponibili. Ripetere disattivando Soloist dal Lab mentre è in corso «Aggiorna ora». | S8 5 | 15 min |
| B35 | S25 | **Revoca e scadenza.** Usare una politica lenta che revochi la build e provare «Riprova» e avvio automatico mentre il rinnovo la legge. Verificare che il processo revocato resti fermo anche con la politica illeggibile dopo una revoca valida. Far scadere la build fra preparazione e via libera, poi ripetere con processo attivo. Verificare che una scadenza segnalata dal processo lo fermi anche con un rinnovo in corso. Riportare indietro l'orologio con il processo attivo e verificare arresto e rifiuto del riavvio. | S8 3 e 6 | 25 min |
| B36 | S25, secondo telefono | **Cambio di account, chiave, Jam e registro.** Toccare «Salva» nella guida, cambiare account prima della scrittura e verificare il rifiuto visibile. Riaprire Fluidify e verificare che il nuovo account non abbia la chiave. Ripetere con lo stesso account e verificare che la chiave salvata resti disponibile dopo il riavvio, anche prima dell'abbinamento. Aprire il lettore QR, cambiare account e completare la scansione. Nessun ingresso nella Jam con il nuovo account. Uscire mentre un'azione Jam è in corso e verificare lo svuotamento del registro e il nome completo visibile solo dopo il tocco. | S8 2, 7 e 8 | 20 min |
| B37 | S25, cuffie e Bluetooth | **Ripresa a freddo.** Con una coda salvata e Fluidify chiusa, riprendere da cuffie, Bluetooth e controlli di Android. Provare anche a sessione aperta, in entrambe le build. Verificare che il servizio rifiuti la consegna diretta priva di ricevuta. Registrare se una seconda app riesce a far riprendere la coda passando dal ricevitore pubblico. | S8 9 | 15 min |

Totale S25 circa **7 h 40 min** (circa 7 h 30 min senza B26, 7 h senza Jam né B26). Conviene
fare **B1–B12** (circa 3 h 05 min, inclusa B32 durante il download o l’abbinamento), poi **B13–B20 e B27–B31** (circa 1 h 55 min), infine **B21–B26**
(circa 1 h 15 min, con il secondo telefono). Le prove S8 B33–B37 aggiungono circa 1 h 40 min. Fare B35 per ultima sulla copia di collaudo, perché riportare indietro l’orologio blocca le build finché l’ora non raggiunge l’ultimo valore registrato. B27 e B31 si fanno prima di B23,
con Soloist ancora configurato.

**Tab S9 (circa 1 h 30 min**: le prove ripetute vanno più in fretta che sul telefono), con la stessa chiave e lo stesso collegamento (la chiave si incolla anche
lì): B1, B2 (guida a tutta larghezza), B5 (pagina in chiaro, scuro e nero assoluto, anche in
orizzontale), B6, B8, B9, B10, B18, B23.

**Orologio (circa 25 min, dentro i tempi del telefono)**: B8 (shuffle), B9 (aggiungi in coda), B13.

La pagina e la normalizzazione di Soloist si controllano insieme in B5. Il passaggio da librespot e
il tentativo fallito si verificano in B27. Le prove 2–4 di S4–S5 (accensione, chiave, collegamento dalla pagina di prova) sono dentro
B2–B4 con la guida; la prova 18 di S4–S5 è divisa in tre (B19, B22, B25) per mettere l'uscita
dall'account verso la fine; il caso «altro account» della prova 21 di S6–S7 è dentro B26.
