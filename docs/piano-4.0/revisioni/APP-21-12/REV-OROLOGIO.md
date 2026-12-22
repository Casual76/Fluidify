# Revisione dell'orologio, fino a `d8e0edd4`

Copia: [REV-OROLOGIO.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-OROLOGIO.md)

Sola lettura, confronto con la base comune `52f60cfa`. **Non ho eseguito nessuna prova.** «Certo» vuol dire certo leggendo il codice, comprese le librerie Wear e Compose usate dal progetto.
Abbreviazioni: `W/` = `wear/src/main/java/dev/pampa/fluidify/wear/`, `T/` = `app/src/main/java/dev/lelonio/square/`, `EW/` = `engine/engine-wear/src/main/kotlin/dev/antigravity/fluidengine/wear/`.

## Giudizio: **non pronto**

Un difetto nuovo blocca: **dalla Home non si torna più al lettore col dito**. La correzione è piccola. Poi ci sono tre difetti medi: due su «Aggiungi alla coda», uno sugli aggiornamenti automatici. Tolti questi quattro, il resto è pronto con ritocchi.

## Difetti

### 1 · ALTA · Dalla Home non si torna più al lettore
`W/ui/browse/HomeScreen.kt:93-97`, con `EW/components/FluidWearRefresh.kt:132-140`. Nuovo, portato da M-1.

- **Passi:** dal lettore scorri in su e arrivi alla Home. Senza scorrere l'elenco, tira giù per tornare al lettore.
- **Che cosa si vede:** compare l'arco di aggiornamento e la pagina resta ferma. Oltre 48 dp parte anche una richiesta al telefono. Restano solo vie indirette: avviare qualcosa, oppure uscire dall'app e rientrare.
- **Perché:** la Home sta **sotto** il lettore (`W/ui/WatchRoot.kt:543-544`). Quando l'elenco è in cima, il «tira per aggiornare» si prende tutto il movimento verso il basso. La pagina che lo contiene viene interrogata prima, ma da ferma risponde «niente» (verificato nel codice compilato di Compose 1.11.4). Quindi non riceve mai il gesto.
- **Perché le prove non lo vedono:** `m_1_theHomeCanBePulledDown` controlla solo che esista l'azione di TalkBack. Non usa il dito e non mette la Home dentro le pagine. Il rapporto rimanda il dubbio all'orologio vero.
- **Rimedio:** togliere `onRefresh` dalla Home e mettere una riga «Aggiorna», oppure chiedere all'engine un aggiornamento solo con la ghiera e TalkBack. In Uscita audio e nelle sezioni della Libreria il gesto può restare.
- **Certezza:** certo dal codice. Prova da aggiungere, che oggi deve cadere:

```kotlin
@Test fun dallaHomeSiTornaAlLettoreTirandoGiu() {
    lateinit var pager: PagerState
    show {
        pager = rememberPagerState(initialPage = 1) { 2 }
        VerticalPager(state = pager, rotaryScrollableBehavior = null) { page ->
            if (page == 0) Box(Modifier.fillMaxSize())
            else HomeScreen(app, load = false, onSearch = {}, onLibrary = {}, onOpen = { _, _ -> })
        }
    }
    compose.onRoot().performTouchInput { swipeDown(startY = height * .25f, endY = height * .9f) }
    compose.waitForIdle()
    assertEquals(0, pager.currentPage)
}
```

### 2 · MEDIA · «Aggiunto alla coda» compare anche quando il brano non è entrato
`T/wear/PhoneWearBridge.kt:880-886`. Il codice del telefono c'era già, ma solo ora un tasto lo usa e promette l'esito.

L'orologio aspetta davvero la risposta. È il telefono che risponde «sì» senza controllare. Tre casi:

| Passi | Che cosa succede |
|---|---|
| Il telefono suona un **file locale**. Sull'orologio: Cerca, tieni premuto un brano Spotify | Il brano finisce in fondo alla coda del lettore dei file, che non sa suonarlo. L'app del telefono in questo caso rifiuta e lo dice (`T/playback/I06PlaybackIngress.kt:46`) |
| Il telefono comanda una **cassa o un PC** e la richiesta fallisce | L'errore finisce solo nel registro (`core/…/LibrespotPlayer.kt:730-740, 995-1002`) |
| **Soloist** perde il collegamento proprio in quel momento | L'aggiunta viene scartata in silenzio (`soloist/…/SoloistPlayer.kt:2032-2034`). Finestra stretta: il ponte controlla poco prima |

- **Che cosa vede la persona:** vibrazione e «Aggiunto alla coda», ma il brano non arriva.
- **Rimedio:** passare dalla strada con conferma che il telefono usa già (`T/playback/MediaBrowseTree.kt:861-940`). Rifiuta la sorgente sbagliata, aspetta la ricevuta della cassa e controlla che il brano sia davvero in coda. Quella conferma può durare più degli 8 secondi concessi ai comandi dell'orologio: va deciso che cosa dire allo scadere.
- **Certezza:** certo per file locale e cassa; Soloist certo dal codice, raro nell'uso.
- **Le prove:** `aSongIsInTheQueueOnlyWhenThePhoneSaysSo` controlla solo la metà dell'orologio.

### 3 · MEDIA · L'orologio da solo perde i brani in coda dopo due minuti di pausa
`W/standalone/LocalControls.kt:238-240, 255, 457-471`. Limite vecchio, ma prima nessun tasto permetteva di arrivarci.

- **Passi A:** l'orologio suona da solo una playlist. Aggiungi X alla coda, metti in pausa, aspetta più di due minuti, premi Play. **X non c'è più**, senza avviso.
- **Passi B:** come sopra, ma la pausa arriva **mentre suona X**, che non è nella playlist. Premi Play: **non riparte niente** e torna «Seleziona qualcosa da ascoltare». Si perdono coda e punto.
- **Perché:** dopo due minuti il lettore si spegne e ricorda solo playlist, brano e secondo. Alla ripresa rilegge la playlist, non ci trova X e rinuncia.
- **Rimedio:** ricordare anche i brani aggiunti a mano e rimetterli. Se il brano non è nella playlist, ripartire comunque da quel brano, seguito dalla playlist.
- **Certezza:** certo dal codice.
- **Collegato, probabile:** con il lettore già spento, aggiungere un brano non scaricato può rispondere «Non trovato». `addToQueue` cerca il brano prima di riaccendere il motore; «Aggiungi a playlist» invece lo aspetta.

### 4 · MEDIA · F-38: la scelta del telefono può non arrivare mai
`T/wear/WatchUpdateCoordinator.kt:188-193`, `T/wear/PhoneWearBridge.kt:164-172`, `W/link/PhoneLink.kt:255-278`.

- **Passi:** orologio spento o lontano. Sul telefono spegni «Aggiorna l'orologio da solo». L'orologio torna vicino, ma per una settimana non apri Fluidify sull'orologio né la pagina Orologio sul telefono (riquadro e notifica non bastano). Lo metti in carica con una rete.
- **Che cosa succede:** l'orologio si aggiorna da solo. È il difetto di partenza.
- **Perché:** la scelta parte una volta sola, come messaggio, e solo agli orologi vicini. Se fallisce nessuno riprova. Viene ripetuta solo quando si apre una delle due schermate dette sopra. Anche «telefono visto da poco» si aggiorna solo in quel momento.
- **Rimedio:** scrivere la scelta nei dati condivisi fra i due, che arrivano da soli quando torna il collegamento, come già fa lo stato della riproduzione.
- **Certezza:** certo dal codice. Lo stesso limite vale già per il canale.

### 5 · BASSA · Aggiornamenti: chi resta senza telefono non può più scegliere
`W/ui/more/MoreScreen.kt:457-478`, `W/update/AutoUpdatePrefs.kt:18-24`.

- **Passi:** sul telefono spegni gli aggiornamenti automatici, poi togli Fluidify dal telefono o cambia telefono.
- **Che cosa si vede:** «Disattivato · Si sceglie sul telefono» per sempre, senza interruttore. L'orologio non si aggiorna più da solo.
- **Rimedio:** ridare l'interruttore dell'orologio quando il telefono non si trova (`NOT_FOUND`) o non si sente da molto.
- **Certezza:** certo dal codice.

### 6 · BASSA · Il secondo «Aggiunto alla coda» ravvicinato non si vede
`W/ui/WatchRoot.kt:137-150`, `W/ui/common/NoticeWindow.kt`.

- **Passi:** tieni premuti due brani diversi a meno di 2,6 secondi l'uno dall'altro.
- **Che cosa succede:** entrano tutti e due, ma il secondo dà solo la vibrazione. L'avviso uguale viene scartato e quello già aperto non dura di più.
- **Rimedio:** mettere il titolo nell'avviso («Correnti: aggiunto alla coda»), oppure prolungarlo.
- **Certezza:** certo.

### 7 · BASSA · Home senza account: l'arco di aggiornamento resta acceso
`W/ui/browse/LibraryContent.kt:52-66, 125-132`.

- **Passi:** orologio mai collegato, o telefono uscito da Spotify. Tira giù la Home.
- **Che cosa si vede:** arco pieno senza fine e, per TalkBack, «Aggiornamento in corso». Senza account lo stato «sta caricando» non finisce mai: c'era già, ma ora sembra una richiesta in corso.
- **Rimedio:** senza account dirlo, e non segnare l'aggiornamento come in corso.
- **Certezza:** certo.

### 8 · BASSA · Pagina Volume: con avvisi lunghi non c'è più posto
`W/ui/sheets/VolumeScreen.kt:72-99`.

- **Passi:** 192 dp, testo al 130 %, avviso su quattro righe (per esempio «Les versions du téléphone et de la montre ne correspondent pas»).
- **Che cosa si vede:** la pagina non scorre. Con tre righe i tasti arrivano già a circa 2 dp dal bordo (`volume-fisso_192dp_it_130`). Con quattro, dai miei conti, il cerchio ne taglia circa 6 dp.
- **Rimedio:** far scorrere la pagina, o togliere i tasti spenti quando c'è un avviso.
- **Certezza:** da provare con un'immagine.

### Prove e immagini che mancano

- **F-38 non si vede in nessuna immagine che ho aperto:** `altro-9` e `altro-10` mostrano l'interruttore del caso «telefono vecchio», non la riga nuova «Attivo · Si sceglie sul telefono».
- **F-27:** la prova guarda solo che l'interruttore sia spento. Nessuna lo tocca, passa dalle impostazioni o torna col permesso dato.
- **G3-14 nel lettore:** nessuna prova dell'avviso quando giri la ghiera su un volume fisso.
- **Coda sull'orologio da solo:** nessuna prova di `LocalControls.addToQueue`.
- **F-30** (sezione chiamata «Canale» sul telefono): `F.md` e `G3.md` la assegnano a questo ramo. Non è corretta (`T/ui/settings/WatchSettings.kt:198`) e il rapporto non lo dice. Non era nel mio elenco: va deciso chi la prende.

### Solo gusto

- Un brano senza copertina tiene nel riquadro il colore del brano prima. Il lettore fa uguale, quindi è coerente. Il commento di `fluidifyTileColors` però promette l'indaco: va corretto il commento.
- Spegnendo «Tieni sull'orologio» si sente la vibrazione di «spento» prima ancora di rispondere alla domanda.

## Voce per voce

| Voce | Stato | Nota |
|---|---|---|
| G3-01 | **chiusa** | A 192 dp e al 130 % l'avviso c'è; con un brano si alterna |
| G3-02 | **chiusa** | I tagli del bordo tondo sono quelli già noti di G3-bis |
| G3-04, F-15 (orologio) | **chiusa** | |
| G3-14 | **chiusa** | Resta il punto 8 |
| G3-15 | **chiusa** | |
| G3-16 | **chiusa** | |
| G3-17 | **chiusa** | Nessun interruttore o dialogo di Google rimasto |
| G3-18 | **chiusa** | |
| G3-19 | **chiusa** | Stesse soglie e stessi stati di carica del telefono |
| G3-37 | **chiusa** | |
| G3-38 | **chiusa** | |
| G3-39 | **chiusa** | |
| G3-40 | **chiusa** | |
| G3-41 | **chiusa** | |
| G3-42 | **chiusa** | Da ascoltare con TalkBack vero |
| F-27 | **chiusa** | Dal codice regge anche il ritorno dalle impostazioni; manca la prova |
| F-38 | **chiusa in parte** | Punti 4 e 5 |
| M-1 | **chiusa in parte** | Uscita audio e sezioni bene; in Home rompe la navigazione (punto 1) |
| M-3 | **chiusa** | |
| M-4 | **chiusa** | |
| Aggiungi alla coda | **chiusa in parte** | Punti 2, 3 e 6 |
| Colore del riquadro | **chiusa** | |
| Ripeti, «Tutti i brani» | **chiusa** | |

## Che cosa ho provato a rompere senza riuscirci

**Versioni diverse**
- Orologio nuovo con telefono vecchio: il campo manca, torna l'interruttore dell'orologio e conta la sua scelta.
- Telefono nuovo con orologio vecchio: il campo in più viene ignorato. La batteria fuori carica viaggia identica a prima.
- «Acceso» viaggia davvero, non si confonde con «non detto».
- Telefono reinstallato: torna acceso e lo dice al primo saluto. Orologio reinstallato: usa la sua scelta fino al primo saluto.
- Interruttore del telefono toccato più volte in fretta: ogni messaggio legge il valore del momento.

**Permesso notifiche**
- Negato una volta: si richiede. Negato per sempre: si aprono le impostazioni. Ridato da lì: al ritorno la pagina si aggiorna.
- Mancano sia Bluetooth sia notifiche: vengono chiesti uno dopo l'altro.
- Limite accettabile: se si chiude la prima domanda senza rispondere, dopo si va direttamente alle impostazioni.

**Coda**
- Stesso brano toccato più volte prima della risposta: parte una richiesta sola.
- Pagina chiusa prima della risposta: l'esito si sente lo stesso.
- Brano che cambia mentre si aspetta: si aggiunge quello toccato.
- Telefono che si allontana: al massimo dopo 12 secondi dice che non risponde, e non rispedisce da solo.
- Puntate e file locali come brano da aggiungere: il tasto non c'è.
- Posizione: sul lettore integrato e sull'orologio va subito dopo quello in corso, anche con Casuale.

**Cancellare i download**
- Doppio tocco su «Cancella»: la seconda volta non fa niente.
- Raccolta tolta dal telefono, o scaricamento che avanza, a dialogo aperto: il numero si aggiorna, e confermare o annullare resta innocuo.
- Conteggio all'avvio: si calcola subito, quindi la domanda non viene saltata.
- Brani anche in un'altra raccolta tenuta: i file restano.
- Cambio di account a metà: ogni operazione ricontrolla l'account.

**Avvisi del lettore**
- L'alternanza si ferma a schermo spento, in modo ambiente e con la pagina nascosta.
- La capsula tiene la misura della riga più grande, quindi i tasti non saltano.
- Avviso più lungo (francese, 62 caratteri): dai conti fa in tempo ad arrivare in fondo.
- Avviso vecchio: sparisce appena il telefono si fa sentire.
- Ghiera girata a lungo su un volume fisso: al massimo un avviso ogni 2,6 secondi.
- Non risolto: durante l'alternanza TalkBack potrebbe leggere solo la riga visibile in quel momento. Va ascoltato sull'orologio.

**Riquadro**
- Copertina in ritardo: resta l'ultimo colore, poi il riquadro si ridisegna. La copertina di un altro brano non compare mai.
- Processo morto: indaco finché non legge la copertina.
- Lettura di immagini e colore fuori dal filo principale, tenuta per l'ultimo brano.
- Tasti e bordi a 192 e 240 dp: niente di sovrapposto.

**Vita delle schermate**
- Chiavi degli elenchi: con lo stesso brano due volte non si scontrano.
- Il segno sul brano che suona legge solo il brano, non ogni aggiornamento al secondo.
- Uscita audio tirata due volte: la richiesta vecchia si annulla e non lascia l'arco acceso.

**Testi**
- Otto lingue complete, segnaposto uguali, plurali presenti (compreso «many» dove serve), nessun nome doppio. Il solo testo non tradotto è «--», voluto.

**Prove vecchie**
- Nessuna tolta né indebolita. Quella sul cambio di account durante la coda è stata riscritta perché ora la chiamata aspetta: controlla ancora la cosa giusta. Quella della batteria nelle opzioni è più severa di prima.

**Immagini**
- Ho guardato 74 immagini di `orologio-dopo` (quasi tutte a 192 dp, in gran parte col testo al 130 %, in italiano e alcune in tedesco) e 6 di `orologio-prima`. Non le ho aperte tutte.

---

**Verifica dell'orchestratore (22/12, 00:4x):** punti 1, 2, 3 e 4 ricontrollati nel codice e confermati. Tutti gli otto punti rimandati all'autore sul ramo `t3/fluidify-orologio-21-12`; poi un ricontrollo. F-30 va al settimo lotto.
