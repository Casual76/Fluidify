# Orologio e telefono di versioni diverse: 24/12/2026

Ramo `t3/fluidify-orologio-201-24-12`, da `8151b8a2`. Solo correzioni; Fluid Engine non toccato. La consegna dell'app
all'orologio non è cambiata, tranne **quando** si cerca l'aggiornamento.

## In breve

- **Orologio 3.0 con telefono ancora alla 2.0.1:** Play, Pausa, Avanti, cuore, Home, Libreria e ricerca vanno come prima.
- **Telefono 3.0 con orologio ancora alla 2.0.1:** funziona tutto quello che l'orologio vecchio sa chiedere, tranne due cose
  (sotto). L'aggiornamento dell'orologio si cerca **subito** dopo quello del telefono, non dopo sei ore.
- **La musica sull'orologio c'è alla prima apertura**, senza telefono, senza rete e senza domande. È spostata, non copiata:
  non occupa più spazio di prima.
- **Chi viene dalla beta e aveva i brani doppi** riprende lo spazio, ma solo per i brani in cui le due copie sono
  identiche, byte per byte.

## Che cosa cambia

| Punto | Prima | Adesso | File principali |
|---|---|---|---|
| Orologio nuovo, telefono 2.0.1 | Senza «sessione» l'orologio non mandava niente | Manda senza sessione, come faceva la 2.0.1, **solo** se il telefono dichiara una versione che non la conosceva (codice sotto 26: la 2.0.1 è 24, la beta.7 è 31) | `wear/link/PhoneAccountSession.kt`, `I12CommandDelivery.kt`, `PhoneLink.kt` |
| Account già detto alla versione di prima | La 2.0.1 lo dice una volta sola: l'orologio aggiornato non lo sentiva più | L'orologio appena aggiornato saluta il telefono e rilegge l'account | `PhoneLink.kt`, `WearApp.kt` |
| Telefono vecchio e musica dell'orologio | L'account senza sessione era preso per un'uscita: l'orologio si chiudeva i download | Solo un'uscita vera li chiude | `WearApp.kt`, `WatchDownloads.kt` |
| Quello che col telefono vecchio non si può fare | Silenzio o «Non sono riuscito a caricare» | «Aggiorna Fluidify sul telefono», dalla frase già tradotta | `ErrorMessages.kt`, `LibraryContent.kt` |
| Telefono nuovo, orologio 2.0.x | Solo Play, Pausa e simili | Anche Home, Libreria, ricerca, cuore, coda, playlist, dispositivi | `app/wear/WearCommandAccess.kt`, `WearRpcHandler.kt` |
| Aggiornamento dell'orologio | Fino a sei ore dopo | Subito, una volta per ogni versione nuova del telefono. Scelta della persona, batteria, musica in corso e rete come prima | `WatchUpdateCoordinator.kt`, `WatchUpdateRetryReceiver.kt` |
| Musica della 2.0.1 | Nascosta fino a «Assegna i vecchi download…», poi copiata | Spostata da sola all'account dell'orologio. La domanda resta se un altro account ha già musica lì | `wear/downloads/WatchDownloadStore.kt` |
| Qualità dei download scelta sulla 2.0.1 | Tornava a 160 | Resta quella (96, 160 o 320) finché l'account non ne sceglie una sua | `wear/downloads/WatchDownloads.kt` |
| «Prima Bluetooth» o «prima Wi-Fi» scelto sulla 2.0.1 | Tornava a «prima Bluetooth» | Resta quello scelto, come per la qualità | `wear/downloads/WatchDownloads.kt` |

## La protezione degli account

- Un telefono nuovo che non ha ancora mandato la sessione **non passa per vecchio**: l'orologio non gli manda niente.
- Se il telefono si aggiorna a orologio acceso, smette di essere «vecchio» alla prima parola: il saluto, oppure il primo
  rifiuto (la 2.0.1 non rifiuta mai per la sessione).
- Il telefono nuovo risponde senza sessione solo a un orologio che si è dichiarato vecchio, e solo per l'account che gli
  ha detto per ultimo. Le chiavi dei download non le dà mai senza sessione.

## Prove

I messaggi e i file «vecchi» li scrive il codice vero della 2.0.1 e della beta.7, copiato dai tag in
`tests/versioni-vecchie/` (entra solo nelle prove).

- `OrologioNuovoTelefonoVecchioTest`: orologio di adesso con telefono 2.0.1, beta.7 e 3.0; telefono aggiornato a orologio
  acceso; telefono che non dice il nome; 300 sequenze a caso.
- `TelefonoVecchioEDownloadTest`: un telefono 2.0.1 non chiude la musica dell'orologio.
- `OrologioVecchioTest` (telefono): orologio 2.0.1, beta.7 e 3.0; controllo immediato; scelta rispettata; 200 sequenze a caso.
- `VecchiDownloadOrologioTest`: orologio spento dopo **ogni** passo dello spostamento e della pulizia; doppioni della beta;
  copia rovinata; secondo account; 150 sequenze a caso.
- `WatchDownloadAccountBoundaryTest`: due prove riscritte. Controllano che la musica passi intera a un solo account e mai a
  un altro, non più che gli originali restino copiati.

### Corse (coda condivisa, Java 21, senza Soloist)

| Corsa | Esito |
|---|---|
| `fy-or2412-wear1`: `:wear-protocol:test` tutto, classi mirate di `:wear` | PASS, 100 e 129 prove |
| `fy-or2412-wear-tutto`: `:wear:testDebugUnitTest` tutto | PASS, 464 prove in 56 classi, 0 rosse, 0 saltate |
| `fy-or2412-app1b`: `:app:checkReleaseManifestComponents` e le classi `wear` del telefono | PASS, 107 prove; elenco dei componenti invariato |
| `fy-or2412-rosso`: le prove nuove col comportamento di prima | **24 cadono**, come devono: almeno una per ogni punto |

La corsa rossa usa questo codice, in una copia, con le correzioni spente una per una: il codice di prima non compila con le
prove nuove. Le altre 14 restano verdi anche lì: controllano protezioni che c'erano già. Non è stata rifatta la serie completa
del telefono, né la versione con Soloist.

**Senza una prova propria:** il saluto che parte da solo appena l'app si aggiorna, sul telefono e sull'orologio.

### Aggiunta dopo `c51c09f3`: qualità e frase nelle schermate

- **La qualità si legge con certezza.** La 2.0.1 e tutte le versioni prima la scrivono allo stesso modo: un numero, sempre con lo
  stesso nome, nello stesso archivio che usa la 3.0. Vale solo se è 96, 160 o 320. Prova:
  `theQualityChosenIn201IsKeptUntilTheAccountChoosesItsOwn`. Nome e formato vengono dal codice del tag, ma qui il numero lo scrive
  la prova. Chi è passato dalla beta senza scegliere di nuovo ritrova la scelta della 2.0.1.
- **La frase è provata sullo schermo** in `OrologioTelefonoVecchioTest`: Home, Libreria, una raccolta, Aggiungi a playlist, Cerca,
  Coda e Uscita audio, con un telefono 2.0.1 senza account. Nessuna dice «Telefono non raggiungibile». Con un telefono 3.0 la
  frase non compare mai.

Corse: `fy-or2412-wear-tutto2`, `:wear:testDebugUnitTest` tutto, PASS, 467 prove in 57 classi. `fy-or2412-rosso2`: con le due
correzioni spente cadono le due prove nuove. Il codice del telefono non è cambiato.

### Aggiunta dopo `1645e8e4`: le altre scelte dell'orologio

Confrontati tutti gli archivi di preferenze e tutte le chiavi che l'orologio salva, nel codice della 2.0.1 e in quello di adesso.

| Scelta della 2.0.1 | Dopo l'aggiornamento |
|---|---|
| Qualità dei download; prima Bluetooth o Wi-Fi | Si perdevano: ora restano |
| Rete cellulare, altoparlante dell'orologio, «Proponi le cuffie», ultimo ascolto | Restano: stesso archivio, stesso nome |
| Notifiche del telefono, icona sul quadrante, barra «in riproduzione», copia di quello che suona | Restano |
| Luce della musica, canale degli aggiornamenti, permesso notifiche già chiesto, opzioni da sviluppatore | Restano |
| **Aggiornamenti automatici spenti sull'orologio** | Il valore resta scritto, ma col telefono 3.0 **decide il telefono** (scelta F-38, «si sceglie una volta sola»). Chi li aveva spenti solo sull'orologio li ritrova accesi, se sul telefono sono accesi. Non è un errore di lettura: non toccato |
| Velocità, tonalità e riverbero | Tolti apposta (F-4). La 2.0.1 dell'orologio non aveva comandi per sceglierli |
| Conteggio dei brani che non si scaricano | Riparte da zero. Non è una scelta: quei brani si riprovano |

Prova: `theWayToDownloadChosenIn201IsKeptUntilTheAccountChoosesItsOwn`.

Corse: `fy-or2412-wear-tutto3`, `:wear:testDebugUnitTest` tutto, PASS, 468 prove in 57 classi. `fy-or2412-rosso3`: con la correzione
spenta cade solo la prova nuova.

## Dopo la revisione indipendente

`REV-OROLOGIO-201.md` (verifiche private): pronto da unire, niente blocca. Questo giro chiude i suoi punti.

| n. | Adesso | File | Prova |
|---|---|---|---|
| 1 | Finché manca qualcosa, ogni tocco saluta di nuovo il telefono e aspetta la risposta **al massimo 3 secondi**. Se arriva, il comando parte da sé, una volta sola. Se non arriva lo dice, e **non parte più**, nemmeno se il telefono risponde dopo | `wear/link/PhoneLink.kt`, `I12CommandDelivery.kt`, `PhoneAccountSession.kt` | `signedInAgain…`, `aHelloThatGotLost…`, `aTapNobodyAnswered…`, `aTapBetween…` |
| 2 | Il telefono appena svegliato dice prima l'account all'orologio vecchio (al massimo 1,5 secondi) e poi decide | `app/wear/PhoneWearBridge.kt`, `WearRpcHandler.kt` | `theFirstTouchFindsAPhoneThatWasAsleep` |
| 3 | Le prove usano la regola vera, dal messaggio che entra a quello che esce, anche per le domande. `OrologioVecchioTest` non la riscrive più | prove; `WearLink.kt` accetta un collegamento finto | `TelefonoSenzaSessioneTest` |
| 4 | Dalla beta: l'originale di un brano che nessuna raccolta vuole più si cancella; se una raccolta lo vuole ancora, torna al suo posto. Con una raccolta mai letta non si cancella niente e si riprova dopo | `wear/downloads/WatchDownloadStore.kt` | `whatNoListOfTheAccountHas…`, `anOriginalAListStillNeeds…`, `withAListNotReadYet…`, con spegnimento a ogni passo |
| 5 | Una raccolta tenuta di nuovo e mai letta prende i brani da quella vecchia | `WatchDownloadFiles.kt` | `aListKeptAgain…` |
| 6 | Elenco vecchio illeggibile: i brani passano comunque all'account, e la pagina Download dice «Le vecchie raccolte non si leggono più, ma i brani sono ancora qui: tieni di nuovo una playlist per ritrovarli» (otto lingue). Tenendola non si riscarica niente | `WatchDownloadStore.kt`, `WatchDownloadsScreen.kt` | `listsThatCannotBeRead…`, `theDownloadsPageSays…` |
| 7 | Il mezzo brano si sposta insieme alla sua identità, mai mischiato con uno già ricominciato | `WatchDownloadStore.kt` | `halfASongGoesAlong…` |
| 8 | All'orologio vecchio che chiede un file il telefono dice «no» invece di chiudere: smette subito | `WatchFileServer.kt` | `aWatchOf201IsToldNo…` |
| 9 | La ricerca automatica senza rete non fa notifiche; quella chiesta dalla persona sì | `WatchUpdateCoordinator.kt` | `anAutomaticCheckWithNoNetwork…` |
| 10 | Se il telefono non dice il nome, le pagine restano solo in memoria | `PhoneLibrary.kt` | `pagesOfAPhoneThatDoesNotSay…` |
| 11 | Telefono senza account: «Apri Fluidify sul telefono per far accedere l'orologio» | `PhoneAccountSession.kt`, `ErrorMessages.kt` | `aPhoneWithNobodySignedIn…` |
| – | La spinta automatica aspetta una rete non a consumo: ora c'è la prova | prove | `theAutomaticUpdateWaits…` |

Presa anche `UscitaVeraTest` del revisore, più tre prove brevi per protezioni che aveva trovato scoperte sull'orologio.

| Corsa | Esito |
|---|---|
| `fy-or2412-rev3`: `:wear:testDebugUnitTest` tutto, classi `wear` del telefono, `:app:checkReleaseManifestComponents` | PASS: 487 prove in 58 classi e 113 in 21 classi, 0 rosse; elenco dei componenti invariato |
| `fy-or2412-rev4`: di nuovo il telefono, dopo aver riscritto la prova del punto 2 | PASS, 113 prove |
| `fy-or2412-rosso4`, `rosso5`, `rosso6`: rimedi spenti | cadono 22 prove: almeno una per ogni punto |

La prima prova del punto 2 non cadeva senza il rimedio: non riproduceva il risveglio. Riscritta, ora cade. Nella corsa rossa non c'era
la prova sullo schermo del punto 6; quella sui file sì, e cade.

## Limiti

- **Niente prove su dispositivi veri**: lo scambio è simulato coi protocolli veri; Bluetooth, motore audio e installazione no.
- **Il «no» ai file (punto 8)** è provato nel testo che la 2.0.1 legge, non sul canale Bluetooth.
- **Dalla beta, brani riscaricati a un'altra qualità:** l'originale resta, perché le due copie sono diverse.
- **Orologio 2.0.x con telefono 3.0:** non passano i **file dei brani via Bluetooth** e il **primo accesso** dell'orologio a
  Spotify. Portano file e credenziali senza dire di quale account: aspettano l'aggiornamento.
- **Telefono appena aggiornato che non ha ancora detto niente:** un tocco su cuore o playlist può andare a vuoto una volta;
  quello dopo va.
- **Telefono 2.0.1 senza account:** l'orologio dice «Aggiorna Fluidify sul telefono», ma serve anche accedere.
- **Orologio che non ha mai fatto l'accesso da solo:** la musica compare al primo accesso. Anche la 2.0.1, senza, non suonava.
- **Memoria dell'orologio del tutto piena:** servono pochi byte per l'elenco. Se non ci sono, la musica resta dov'era e si riprova
  alla riapertura.

## Annunciare l'orologio qualche giorno dopo?

**Non serve più, ma conviene: due o tre giorni.** In quei giorni chi aggiorna il telefono usa l'orologio 2.0.1 quasi del tutto
come prima, e la coppia meno provata dal vivo (orologio nuovo, telefono vecchio) capita a meno persone. Non sparisce: chi non
aggiorna mai il telefono la incontrerà comunque, perché la 2.0.1 aggiorna l'orologio da sola. Dopo l'annuncio, un telefono già
alla 3.0 se ne accorge entro sei ore, quando risente l'orologio.
