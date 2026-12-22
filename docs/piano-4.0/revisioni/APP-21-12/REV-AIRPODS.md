# Revisione delle correzioni AirPods (fino a `4f71db6d`)

Copia completa, con i testi delle prove proposte: [REV-AIRPODS.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-AIRPODS.md)

Solo lettura: non ho eseguito build, prove dell'app o telefoni. Le 2.231 prove verdi e le 36 rosse sono numeri dell'autore, che non ho ricontrollato. Ho eseguito solo una piccola copia in Python del riconoscitore dei cenni.

Percorsi da `app/src/main/java/dev/lelonio/square/`:
- «Coordinatore» = `airpods/runtime/automation/AirPodsAutomationCoordinator.kt`
- «Nucleo» = `airpods/runtime/media/MediaRuntimeCore.kt`
- «Runtime» = `airpods/runtime/android/AirPodsAndroidRuntime.kt`
- «Ponte» = `playback/PlaybackAirPodsMediaBridge.kt`

## Giudizio: pronto con ritocchi

La pausa falsa del vecchio codice è chiusa e non ho trovato un difetto alto certo.
- **Da sistemare prima di dare la versione a chi la usa:** il volume che può restare basso (R-1, R-2, R-3).
- **Da catturare prima di fidarsi di A-1:** il messaggio 0x0E con cuffie vere (R-4).
- **Da decidere con Alessio:** R-6, R-8, R-9 e l'orologio in G-4.

## Difetti, dal più grave

**R-1 · media · certo — Blocchi il telefono mentre parli e la musica resta bassa**
- **Dove:** Nucleo:136-146 e 199-204.
- **Passi:** «Attenua» accesa, background spento, app aperta. Parli e il volume scende al 40%. Blocchi il telefono, poi smetti di parlare.
- **Effetto:** la musica resta al 40% finché non si riapre Fluidify. È il primo esempio scritto in A-3. Il caso è normale, perché accendere «Conversazione» non accende il background. Una prova aggiornata lo fissa come voluto.
- **Rimedio:** restituire il livello nel momento in cui l'app si nasconde.

**R-2 · media · certo — Se cade il canale o le cuffie si staccano mentre parli, il livello è dimenticato**
- **Dove:** Coordinatore:100-105 e 152-170; Runtime:2146-2166 e 2357-2372.
- **Passi:** volume 10, parli e scende a 4. Il canale cade con l'audio ancora vivo. La sessione nuova, 2 secondi dopo, non sa niente.
- **Effetto:** il volume resta a 4. Alla conversazione dopo scende a 2, poi torna a 4. Lo stesso esito con disconnessione, «Arresta» e processo ucciso. L'autore dichiara solo «Arresta» e disconnessione.
- **Rimedio:** salvare per coppia livello di partenza, livello scritto da noi e massimo. Alla sessione dopo restituire solo se il volume è ancora il nostro.

**R-3 · media-bassa · certo dal codice, frequenza da vedere — Un altro dispositivo audio che compare vale come «volume scelto a mano»**
- **Dove:** Ponte:162-166 e 275-278; Coordinatore:259-260.
- **Passi:** parli col volume al 40% e si collega una cassa, un dock USB o la registrazione dello schermo. La musica resta sulle AirPods.
- **Effetto:** il volume non torna più. Succedeva anche prima, per un'altra strada: A-3 non lo ha chiuso.
- **Rimedio:** nel Ponte rileggere il volume, invece di dichiararlo toccato.

**R-4 · da provare; grave se va male — 0x0E dipende da un formato mai visto dal vero**
- **Dove:** `airpods/AudioRouting.kt:38-46, 67-77`.
- **Rischio 1:** l'indirizzo è letto al contrario in 0x0E e diritto in 0x2E, come in LibrePods. Se le nostre cuffie fanno diversamente, il telefono non riconosce sé stesso. La musica si fermerebbe a cuffie addosso, e di nuovo dopo ogni Play.
- **Rischio 2:** se il primo elenco contiene solo l'altro dispositivo, l'app crede di essere quello.
- **Rimedio:** accettare come «noi» anche l'indirizzo al contrario. Dichiarare la contraddizione anche quando un elenco non ci contiene. Oggi nessuna prova copre due elenchi in contraddizione.

**R-5 · media · probabile — I due ritentativi quasi certamente non funzionano col telefono in tasca**
- **Dove:** Runtime:246-269, 1633-1635, 1868-1870, 2185.
- **Che cosa succede:** il servizio viene fermato e poi riavviato. Da app chiusa Android 12 e successivi lo rifiuta, salvo eccezioni come l'associazione Companion.
- **Effetto:** i due tentativi si consumano e la notifica è già sparita. Batteria e pausa alle orecchie mancano fino alla riapertura. «Riprova» e la riapertura funzionano ancora.
- **Rimedio:** tenere vivo il servizio durante le attese, oppure non contare gli avvii rifiutati.

**R-6 · media · certo — La ripresa può partire sopra un'altra app**
- **Dove:** Ponte:390-414.
- **Passi:** senza accesso notifiche togli le cuffie, guardi un video in un'altra app, rimetti le cuffie.
- **Effetto:** riparte Fluidify e il video si ferma. Non è nuovo, ma A-2 ora accende la ripresa a chiunque tocchi l'interruttore.
- **Rimedio:** prima di un nostro PLAY, rinunciare se un'altra musica è attiva.

**R-7 · media-bassa · certo — Audio spostato proprio fra due brani: la musica non si ferma**
- **Dove:** Coordinatore:213-214, 469-475, 543-552; Runtime:2306-2316.
- **Effetto:** se 0x11 arriva mentre un brano si carica, non parte nessuna pausa. Al brano dopo l'avviso sparisce, come se avessi premuto Play.
- **Rimedio:** ricordare la pausa e applicarla a fine caricamento.

**R-8 · media · certo, da decidere — Il cenno «Play/Pausa» sa solo mettere in pausa**
- **Dove:** Runtime:528-535.
- **Effetto:** due secondi dopo la pausa il sensore è spento e il secondo cenno non fa niente. L'autore lo scrive nel rapporto, la pagina no.
- **Rimedio consigliato:** con Play/Pausa assegnato, tenere il sensore acceso un paio di minuti dopo la pausa.

**R-9 · media · probabile — «Rilevamento auricolare» può apparire già acceso e non fare niente**
- **Dove:** `ui/airpods/AirPodsMainPage.kt:337, 350-351`.
- **Perché:** la riga mostra l'impostazione delle cuffie, che di fabbrica dovrebbe essere accesa. Le automazioni invece nascono spente.
- **Effetto:** si legge «Spegni e riaccendi per usarlo», cioè l'avviso che Alessio non voleva.
- **Rimedio:** mostrare la riga accesa solo se la pausa funziona davvero.

**R-10 · bassa · da provare — Conversazioni oltre 10 minuti**
- **Dove:** Coordinatore:449-460; Nucleo:282-303.
- **Effetto:** senza messaggi intermedi il volume risale mentre parli ancora. Con «Pausa» la musica non riparte più, nemmeno alla fine vera.
- **Chi conta i 10 minuti:** un timer che si ferma quando il telefono dorme. Al risveglio la musica può restare bassa per altri minuti.
- **Rimedio:** ricontrollare la scadenza a ogni lettura e conservare la pausa come nostra.

**R-11 · bassa · da provare — Il cenno può sparire con la testa inclinata**
- **Dove:** `PinnedHeadGestureDetector.kt:197-199`.
- **Che cosa ho visto nella copia:** un cenno di ampiezza 1.500 non è riconosciuto se il valore a riposo è 1.200 o più. Prima lo era. Se il sensore a riposo dà zero, il problema non esiste.

**R-12 · bassa · certo — Custodia: «--» nella pillola, percentuale vecchia nel pannello**
- **Dove:** `ui/airpods/AirPodsUiModel.kt:192-194`.
- **Quando:** la custodia si dichiara scollegata.
- **Rimedio:** usare la stessa lettura del pannello.
- **Orologio:** dopo 5 minuti il valore sparisce ancora. Da chiedere ad Alessio.

**Piccole cose, tutte basse**
- **Scelte dormienti:** accendere il rilevamento riattiva «Altre app», «Disconnetti» e i cenni, se erano rimasti salvati con le automazioni spente. Il rapporto dice che non succede mai.
- **Riverbero:** acceso mentre parli, tiene basso il volume finché non lo spegni.
- **Due messaggi nello stesso pacchetto:** «perso» e poi «tornato» insieme fanno perdere il ritorno (`AirPodsRepository.kt:699`).
- **Sensore:** due decisioni parallele senza ordine possono lasciarlo acceso (probabile, raro).
- **Gusto:** fuori dalla rampa il volume torna di colpo. Al cambio di lettore risale anche a conversazione aperta.

## Voce per voce

| Voce | Esito | Nota |
|---|---|---|
| A-1 | chiusa in parte | Pausa falsa chiusa. Restano R-7 e il formato (R-4) |
| A-2 / F-2 | chiusa in parte | Resta chi lo trova già acceso (R-9). Nessun permesso in più: confermato |
| A-3 | chiusa in parte | Chiamata, navigatore, impostazioni e cambio lettore chiusi. Restano R-1, R-2, R-3 |
| A-4 | chiusa | Conseguenza nuova: R-10 |
| A-5 | chiusa in parte | Bene ad app aperta e col tasto; in tasca probabilmente no (R-5) |
| A-6 | chiusa | R-11 da provare |
| A-7 | chiusa | Suono solo dopo un'azione accettata |
| A-8 | chiusa | Con la perdita di R-8 |
| A-10 | chiusa | Una risposta vecchia non copre quella nuova |
| M-8 | chiusa | Nomi Samsung da confermare |
| G-2 | chiusa | R-3 è il rovescio: scambia altro per il tasto |
| G-4 | chiusa in parte | Pillola in parte (R-12), orologio no. La notifica non mostra batteria |
| G3b-20 | chiusa | La misura dipende solo dal testo |
| A-11 (lasciata) | ragione valida in parte | Dirlo per sempre richiede un dato salvato; dirlo nel momento in cui succede no |
| A-13 (lasciata) | ragione valida | La protezione però manca senza accesso notifiche (R-6) |

## Le prove

- **Le quattro cambiate per A-3:** due sono giuste. `visibilityWithoutBackgroundConsent…` fissa ancora R-1. `cleanupAndRevocation…` fissa ancora R-2 per lo stop.
- **Conversazioni lunghe:** in `ConversationRecoveryMediaRuntimeTest` le attese scendono da 600 a 500 secondi per restare sotto la scadenza. Oggi nessuna prova copre chi parla oltre 10 minuti.
- **Tolti entrambi gli auricolari mentre parlo:** due prove ora ne tolgono uno solo. Quel caso, col ponte vero verso il lettore, non è più provato.
- **Le altre aggiornate** seguono decisioni prese e non perdono protezioni.
- **Mancano prove** per:
  - il ritorno dell'audio dopo un Play;
  - due elenchi in contraddizione;
  - un avvio rifiutato da Android;
  - un dispositivo audio che compare.
- **Nella copia** ci sono i testi per R-1, R-2 e R-7 (oggi devono fallire) e la descrizione di quella per R-3.

## Che cosa ho provato a rompere e ha retto

Seguito nel codice, passo per passo:
- **A-1:** 0x2E in ogni posizione, 0x0E prima di sapere chi siamo, 0x11 ripetuto o con «no» esplicito, auricolare tolto prima e dopo lo spostamento. Nessun movimento dell'orecchio fa ripartire la musica.
- **Volume:** doppio inizio, fine durante la chiamata, navigatore, cambio brano, impostazioni cambiate, pausa dell'utente. Torna una volta sola, mai sopra una chiamata o un livello diverso dal nostro.
- **Volume a mano:** tasto, app, stelo e orologio sono tutti riconosciuti.
- **Normalizzazione, sonno, dissolvenza:** non toccano il volume del telefono.
- **Ripresa:** mai dopo una pausa della persona, mai in chiamata, mai a orecchie vuote.
- **Canale:** Stop, permesso tolto, Bluetooth spento e riacceso, altra coppia, tasto durante l'attesa. Nessun doppio avvio, nessun canale lasciato aperto.
- **Soloist e file locali:** pausa, ripresa e volume vanno al lettore davanti; i comandi vecchi in coda sono annullati.
- **Esiti:** una richiesta a mano e un inserimento insieme non si confondono.
- **Cenni e chiamate:** con lo squillo a schermo spento il sensore si accende, poi si spegne.
- **Prestazioni:** nessun timer a riposo, un solo risveglio lontano in conversazione, ascoltatori chiusi con la sessione.
- **Riservatezza:** gli indirizzi non escono in stampa, diagnostica o disco.

## Prove con le AirPods vere, in ordine

1. **Solo telefono, 10 minuti di musica** con pause e Play: non deve mai fermarsi da sola (R-4).
2. **Mac o iPad che ruba l'audio:** una pausa e l'avviso. Poi Play: l'audio torna davvero nelle cuffie?
3. **Mac collegato ma fermo:** togliere e rimettere le cuffie, la musica deve ripartire.
4. **Volume 10, parlare, bloccare il telefono** con background spento (R-1), poi acceso.
5. **Parlare 20 volte senza toccare niente:** il volume deve tornare sempre al punto di partenza. Se le cuffie rimandano in ritardo un livello della discesa, l'app lo scambia per il tasto.
6. **Parlare e alzare il volume** con tasto, stelo e orologio; poi una chiamata mentre si parla.
7. **Telefono in tasca, allontanarsi** finché cade il canale, poi tornare (R-5). Rifarlo mentre si parla (R-2).
8. **Togliere le cuffie, guardare un video in un'altra app, rimetterle** (R-6).
9. **Parlare per 12 minuti** con «Attenua», poi con «Pausa» (R-10).
10. **Cenni:** 10 sì e 10 no a testa dritta, 10 guardando in basso, 15 minuti di cammino, poi squillo a schermo spento.

**Non letti:** le lingue oltre a italiano e inglese, le immagini, il codice interno di Soloist (cercati solo i comandi di volume). L'elenco completo dei file letti è nella copia.

---

**Verifica dell'orchestratore (22/12, 01:1x):** R-1, R-2, R-3, R-4 e R-9 ricontrollati nel codice e confermati. Tutto rimandato all'autore. Scelte chiuse seguendo decisioni già prese da Alessio: R-6 niente ripresa se suona un'altra app; R-8 sensore acceso due minuti dopo la pausa; R-9 riga accesa solo se la pausa funziona davvero; batteria vecchia sbiadita anche sull'orologio (ramo orologio).
