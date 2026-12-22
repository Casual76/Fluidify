# Seconda revisione AirPods (fino a `3f65eee3`)

Copia completa, con i testi delle sette prove proposte: [REV-AIRPODS-2.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-AIRPODS-2.md)

**Come ho controllato.** Niente Gradle, telefoni o cuffie. In una cartella temporanea ho compilato le classi vere di coordinatore, nucleo, indirizzi e cenni.
- Le 34 prove di `AutomationContinuitySafetyTest` passano.
- Sette prove nuove, una per ciascuno di B-1, B-2, B-3, B-4, B-6, B-7 e B-10, oggi cadono tutte.
- Ho provato 58.920 sequenze a caso sul volume.
- Le 2.262 prove verdi sono un numero dell'autore, che non ho rifatto.

Percorsi da `app/src/main/java/dev/lelonio/square/`:
- «Coordinatore» = `airpods/runtime/automation/AirPodsAutomationCoordinator.kt`
- «Nucleo» = `airpods/runtime/media/MediaRuntimeCore.kt`
- «Runtime» = `airpods/runtime/android/AirPodsAndroidRuntime.kt`

## Giudizio: pronto con ritocchi

Non ho trovato nessun difetto alto certo.
- **Prima di unire:** B-1, B-2, B-3 e B-4.
- **Insieme al ramo della riproduzione:** B-6.
- **Prima prova con le cuffie:** B-5. Se succede, con Soloist la ripresa potrebbe non partire mai.

## Difetti, dal più grave

**B-1 · media, il danno più sgradevole · certo — Il volume salta in alto ore dopo, a musica accesa**
- **Dove:** `airpods/runtime/media/LoweredVolumeMemory.kt:27-37`; Nucleo:134 e 224-234; Coordinatore:367-384.
- **Passi:** volume 10, parli, scende a 4. Il canale cade e i due ritentativi falliscono. Ascolti cinque ore a 4, poi apri Fluidify.
- **Che cosa si sente:** da 4 a 10 in un colpo.
- **Con lo sfondo spento è peggio:** la scadenza di un giorno si controlla solo all'inizio della sessione. Se la sessione parte ad app nascosta, il ricordo vale senza limite. Nella prova il salto arriva dopo 40 ore.
- **Coincidenza:** se a sessione chiusa la persona muove il volume e torna per caso a 4, vale come «ancora nostro».
- **Rimedio:** ricordo valido pochi minuti (direi 15), controllato anche dentro la sessione.

**B-2 · media · certo — R-1 resta aperto se l'app si nasconde durante una chiamata**
- **Dove:** Nucleo:155-159 e 224-229.
- **Passi:** «Attenua» accesa, sfondo spento. Parli, arriva una chiamata, rispondi: la sua schermata copre Fluidify. Chiudi.
- **Che cosa si sente:** la musica riprende al 40% e ci resta. Riaprendo l'app salta su. Lo stesso con il navigatore.
- **Prova sbagliata:** `hidingDuringACallOrAnotherAttenuationWaitsForTheReturn` lo fissa come voluto.
- **Rimedio:** restituire una volta sola appena la chiamata finisce, anche ad app nascosta.

**B-3 · media · certo nel codice — Annuire fa ripartire la musica mentre parli, o la ruba al Mac**
- **Dove:** Runtime:554-582 e 411-425; Nucleo:403-414.
- **Passi:** cenni accesi con «Play/Pausa» assegnato. Parli con «Pausa» attiva, la musica si ferma e annuisci. Oppure il Mac prende l'audio per una riunione e annuisci entro due minuti.
- **Che cosa succede:** Fluidify fa Play, anche sopra un video di un'altra app. Prima il sensore si spegneva dopo due secondi.
- **Rimedio:** i due minuti restano. Il cenno non deve però far *ripartire* durante una conversazione, con l'audio altrove o se suona un'altra app.

**B-4 · grave se succede, da provare — Il telefono può ancora credere di essere il Mac**
- **Dove:** `airpods/AudioRouting.kt:73-83`.
- **Passi:** il primo elenco nomina solo il Mac, il secondo Mac e telefono. L'app impara «io sono il Mac» e il secondo elenco non la smentisce.
- **Che cosa succede:** quando suona il telefono, l'app legge «audio perso» e mette in pausa, probabilmente di nuovo a ogni Play.
- **Rimedio:** fidarsi di «chi siamo» solo dopo un 0x0E che ci nomina mentre la nostra musica va. Se dopo una pausa da 0x0E la persona preme Play e torna lo stesso indirizzo, smettere di fidarsi per quella sessione.

**B-5 · alta se succede, da provare — Con Soloist la ripresa potrebbe non partire mai**
- **Dove:** `airpods/runtime/media/AndroidMediaEnvironment.kt:142-145`; `soloist/…/SoloistOutput.kt:217`.
- **Perché:** svuotare l'uscita di Soloist finisce sempre con `play()`, anche in pausa. La nostra uscita risulta accesa e l'app la scambia per un'altra app.
- **Che cosa non so:** se Soloist mandi davvero «svuota» dopo «pausa».
- **Rimedio:** dopo «svuota» ripartire solo se non si era in pausa.

**B-6 · media · certo nel nucleo, lo rende serio l'unione — Dopo l'attesa della rete la musica parte lo stesso**
- **Dove:** Coordinatore:508-509, 581-591 e 717; nell'altro ramo l'attesa della rete.
- **Perché:** R-7 ricorda la perdita per 15 secondi, ma l'attesa della rete può durare un'ora.
- **Passi:** durante l'attesa togli le cuffie, inizi a parlare o il Mac prende l'audio. La rete torna.
- **Che cosa si sente:** il brano parte a orecchie vuote, mentre parli, o riprendendosi l'audio.
- **Rimedio:** a fine caricamento, se c'è un motivo di pausa ancora valido, mettere in pausa.

**B-7 · media-bassa · certo se si perde la fine — La musica riparte ore dopo una conversazione**
- **Dove:** Coordinatore:488-493 e 600-617.
- **Passi:** «Pausa» accesa, parli, il messaggio di fine si perde. Cinque ore dopo dici due parole.
- **Che cosa si sente:** appena smetti, parte la musica. Intanto la pausa «nostra» tiene acceso il lettore.
- **Rimedio:** la pausa resta nostra al massimo un'ora.

**B-8 · media · conti certi, scala da provare — Camminare vale «sì» anche a testa inclinata**
- **Dove:** `airpods/runtime/android/PinnedHeadGestureDetector.kt:93-105`.
- **Conti:** un minuto di cammino a testa inclinata; un cenno voluto è ampio 1.500.

| Oscillazione del passo | Prima | Adesso |
|---|---|---|
| fino a 400 | 0 | 0 |
| 500 | 0 | da 1 a 8 «sì» |
| 600 | 0 | circa 30 |
| 700 e oltre | 0 | più di 50 |

- A testa dritta succedeva già. L'effetto sono brani saltati, o Play e Pausa a ripetizione.
- Dopo aver inclinato la testa servono 1,5 secondi fermi, altrimenti il cenno si perde.
- **Rimedio:** qualche secondo di attesa dopo un cenno accettato, e un attimo di testa ferma prima (idea non provata).

**B-9 · media-bassa · da provare — Il primo tocco su «Rilevamento auricolare» può dare un avviso falso**
- **Dove:** `ui/airpods/AirPodsMainToggle.kt:45-51`; `airpods/AirPodsRepository.kt:604-617`.
- **Perché:** il tocco manda «acceso» a cuffie che lo sono già. Se non rispondono, dopo 5 secondi appare «Le AirPods non hanno confermato… Tocca di nuovo per riprovare».
- **Che cosa succede:** tutto funziona, ma chi tocca di nuovo **lo spegne**.
- **Rimedio:** se il valore letto è già quello, salvare solo sul telefono.

**B-10 · bassa · certo — La pausa ricordata può colpire un brano scelto a mano**
- **Dove:** Coordinatore:120-124, 226-227 e 321-324.
- **Passi:** audio perso durante un caricamento; entro 15 secondi scegli un altro brano. Parte e si ferma subito.
- **Rimedio:** un comando della persona cancella il ricordo.

**B-11 · bassa · certo nel codice, raro — «Riprova» rifiutato lascia la notifica**
- **Dove:** Runtime:304-305.
- **Che cosa si vede:** la notifica di errore resta finché le cuffie si staccano o si tocca «Arresta».
- **Rimedio:** se la risposta è un rifiuto, chiudere il servizio in attesa.

**Piccole, tutte basse**
- **Ripresa persa per poco:** un video muto o un vocale che finisce la annullano per sempre. Tastiera, notifiche e navigatore no.
- **Dentro e fuori mentre parli, a sfondo spento:** anche una finestra di permesso o il riquadro video fanno risalire il volume.
- **Dopo R-7, se manca una lettura pulita entro 15 secondi:** togliere e rimettere le cuffie non fa ripartire fino al brano dopo.
- **Sfondo spento e pausa attiva:** la riga è spenta, ma ad app aperta la pausa funziona. Per toglierla servono due tocchi, e lo sfondo resta acceso.

## I punti della prima revisione

| Punto | Esito | Nota |
|---|---|---|
| R-1 | **chiuso in parte** | Con chiamata o navigatore no (B-2) |
| R-2 | **chiuso in parte** | Torna anche quando non deve (B-1) |
| R-3 | chiuso | Il volume si rilegge |
| R-4 | **chiuso in parte** | Primo elenco col solo Mac (B-4) |
| R-5 | chiuso | Resta B-11; Android vero da provare |
| R-6 | chiuso | Con il dubbio di B-5 |
| R-7 | chiuso | Con B-10; non regge l'unione (B-6) |
| R-8 | chiuso | Come deciso, ma apre B-3 |
| R-9 | chiuso | Possibile avviso falso (B-9) |
| R-10 | chiuso | Senza limite di tempo (B-7) |
| R-11 | **chiuso in parte** | Camminando peggiora (B-8) |
| R-12 | chiuso | Stessa lettura in pillola e pannello |
| Scelte dormienti, due messaggi in un pacchetto, sensore, A-11 | chiusi | — |
| Riverbero, ritorno di colpo | lasciati | Come deciso |

## Le prove

- **Le tre vecchie sul servizio** proteggevano una cosa vera: riaprire l'app mentre il vecchio servizio non è ancora chiuso. Ora passano solo da «Android ha rifiutato». Manca il caso del canale caduto dopo l'ultimo tentativo.
- **Due prove fissano un difetto:** `hidingDuringACall…` (B-2) e, in parte, `aRememberedLevelWaits…` (B-1).
- **Mancano:** la musica su un'altra uscita, il cammino, il cenno in conversazione, il primo elenco sbagliato.

## L'unione

Stato di adesso: `fluidify-4` `0415bf56`, riproduzione `12ec8702`, orologio `6000f697`. L'unione **non è stata compilata**.

| Unione | Esito |
|---|---|
| AirPods con ciascuno dei tre rami | nessun conflitto; con riproduzione e orologio nessun file in comune |
| Riproduzione + orologio | un conflitto in `wear/PhoneWearBridge.kt` (~895), estraneo alle AirPods: tenere `queueFailure(refused)` |

- **Pausa e ripresa:** cambia senso con l'attesa della rete (B-6).
- **Volume:** la riproduzione aggiunge un secondo pezzo che muove il volume del telefono. Non ho trovato giri infiniti. Mentre parli il cursore sul PC scende e risale; mosso dal PC vale come scelta a mano.
- **Batteria sull'orologio:** coerente, stessi 5 minuti.
- **Nomi e parametri:** nessun uso rotto trovato cercando nel testo.

## Che cosa ho provato a rompere e ha retto

Volume, conversazione e cenni sono eseguiti sul codice vero; il resto è seguito leggendo.
- **Volume:** solo 8 sequenze su 58.920 hanno superato il livello scelto, tutte per la coincidenza di B-1.
- **Ricordo:** app aggiornata o reinstallata, orologio indietro o avanti, massimo diverso, numeri rovinati, due paia, «Dimentica», processo ucciso a metà.
- **Altra uscita e rotazione:** nessuna scrittura fuori dalle cuffie; ruotare non nasconde l'app.
- **Servizio in attesa:** Stop, Bluetooth spento, permesso tolto, cuffie dimenticate o staccate, app aperta, servizio distrutto. Salvo B-11 si chiude al più in dieci secondi a telefono sveglio. Non conosco limiti di durata per questo tipo di servizio su Android 14 e 15.
- **Ripresa:** la nostra musica in pausa col lettore integrato non conta; l'animazione della copertina non apre audio; Connect altrove non c'entra.
- **Indirizzi:** byte nei due versi; dispositivi speculari o smentita senza fine portano solo a non fermare.
- **Conversazione:** oltre 10 minuti, telefono addormentato, cuffie tolte e rimesse, fine in ritardo.
- **Cenni:** sguardi in basso da 0,5 a 4 secondi, a testa dritta e inclinata. Guardare a destra e sinistra regge con soste da 0,8 secondi; più veloce vale «no», come prima.
- **Riga accesa:** tutte le combinazioni di automazioni, sfondo e pausa.

## Prove con le AirPods vere, in ordine

1. **Soloist, poi lettore integrato:** togliere e rimettere un auricolare dieci volte. Deve sempre ripartire (B-5).
2. **Mac già collegato, poi il telefono:** dieci minuti con pause e Play. Non deve fermarsi da sola (B-4). Registrare 0x0E, 0x11 e 0x2E.
3. **Mac che ruba l'audio:** una pausa sola e l'avviso. Poi annuire (B-3), poi Play.
4. **Volume 10, parlare venti volte:** deve tornare sempre a 10. Rifarlo bloccando il telefono.
5. **Parlare, ricevere una chiamata, chiudere** a sfondo spento (B-2).
6. **Telefono in tasca, allontanarsi mentre si parla, tornare:** canale, notifica e volume (R-5, B-1).
7. **Prima volta da zero:** toccare «Rilevamento auricolare» e aspettare dieci secondi. Nessun avviso (B-9).
8. **Cenni:** 15 minuti di cammino guardando il telefono, poi 10 sì e 10 no a testa dritta e bassa (B-8).
9. **Togliere, guardare un video altrove, rimettere:** Fluidify resta ferma.
10. **Parlare 12 minuti** con «Attenua», poi con «Pausa» (B-7).

**Letti solo in parte:** `AirPodsAndroidRuntime`, `AirPodsStartGate`, `AirPodsRepository`, le pagine e Soloist. **Non letti:** le lingue oltre a italiano e inglese. Elenco completo nella copia.

---

**Verifica dell'orchestratore (22/12, 03:1x):** B-1, B-4 e B-5 ricontrollati nel codice e confermati. B-5 passato al ramo della riproduzione, il resto all'autore. Scelte: ricordo del volume 15 minuti e risalita a passi; pausa nostra al massimo un'ora; il cenno non fa ripartire in conversazione, con l'audio altrove o sopra un'altra app.
