# Revisione · audio, casuale, contesti (20 dicembre 2026)

Ramo `t3/fluidify-audio-20-12`, commit `d54dedd1`, `48ac7570`, `f0f91f9e`, più `3818d384` già in `t3/fluidify-4`.
Revisore: GPT-6.3 Astra high, agente nuovo, in sola lettura e senza build. Autore delle correzioni: l'orchestratore.

**Primo verdetto: da non unire.** Tre problemi veri e quattro minori. Corretti nel secondo giro (`a408b86e`), che però ne ha lasciati due a metà: vedi «Ricontrollo».

| N. | Gravità | Che cosa non andava | Correzione | Prova che cade senza |
|---|---|---|---|---|
| F1 | Alta | Se durante la chiamata si fermava proprio il lettore che doveva riprendere, o se nessuno doveva riprendere, gli altri lettori fermi tenevano il controllo dell'audio | `MediaFocus` ricorda chi è stato fermato dall'interruzione. A fine chiamata resta solo chi riprende; se non resta nessuno, il controllo torna ad Android (`giveBack`) | `stoppingTheOneToResumeGivesTheFocusBackAfterTheCall`, `aCallThatFindsNothingToResumeGivesTheFocusBack` |
| F2 | Alta | Playlist ordinata ceduta da librespot, casuale acceso dal PC: il tasto non lo seguiva e la lista dopo partiva in ordine | La protezione dell'ordine ceduto vale finché qualcuno cambia il casuale dopo il nostro Play. Da lì comanda il dispositivo | `shuffleFromAPcAfterAnOrderedHandoverHoldsForTheNextPlaylist`, `…NextSearch` |
| F3 | Media | `spotify:unknown`, che librespot pubblica per un trasferimento senza contesto, passava il filtro | `playableContext` in `core`, usata ovunque | `aMadeUpContextIsNone` |
| F4 | Media | Telefono e orologio avevano due filtri propri, senza `spotify:internal:` | Usano `playableContext`, come `SoloistContexts.spotifyContext` | Nessuna prova propria: è la stessa funzione |
| F5 | Media | Annullare chi aspetta lo stato del profilo annullava la risposta, che è una sola per tutto il processo. L'annullamento finiva nel registro come errore | `Futures.nonCancellationPropagating`, e `CancellationException` rilanciata | `whoStopsWaitingDoesNotTakeTheAnswerFromTheOthers`. Non eseguita senza correzione: usa una firma nuova |
| F6 | Media, nell'app non dimostrato | Un lettore avviato mentre si annuncia la fine della chiamata poteva essere tolto mentre suonava | Si toglie solo chi è stato fermato dall'interruzione | `theEndOfACallCannotDropAPlayerStartedMeanwhile` |
| F7 | Bassa | Il casuale detto da solo, senza uno stato intero, cambiava il tasto ma non la richiesta successiva | Un solo blocco per le opzioni, da qualunque messaggio arrivino | `shuffleToldByItselfHoldsForTheNextPlay` |

## Ricontrollo

Revisore nuovo, stesso modello, sulla sola differenza `f0f91f9e..84eebe6e`. **Secondo verdetto: da non unire.** F1, F3, F4, F5 e F6 chiusi; F2 e F7 a metà. Sei rilievi, chiusi nel terzo giro.

| N. | Gravità | Che cosa non andava | Correzione | Prova che cade senza |
|---|---|---|---|---|
| N1 | Alta, resto di F2 | Se il primo messaggio di Soloist diceva già «casuale acceso», veniva preso come valore di partenza e ignorato per sempre | Il valore di partenza è quello imposto dal nostro Play: spento | `shuffleInTheFirstStateAfterAnOrderedHandoverIsSomebodysWish`, `shuffleToldRightAfterTheFirstStateIsSomebodysWish` |
| N2 | Alta, portata dal secondo giro | Una lista arrivata già mescolata, senza l'ordine di partenza, si rimescolava se il PC accendeva il casuale | Acceso quando qui è già acceso: non c'è niente da fare | `aListThatCameShuffledIsNotShuffledAgain` |
| N3 | Media, portata dal secondo giro | Smart Shuffle acceso dal PC cambiava il tasto e non la coda | Si decide prima di passare il messaggio alla coda: tasto e coda seguono la stessa regola | `smartShuffleFromAPcChangesTheQueueInTheSameWord` |
| N4 | Media, portata dal secondo giro | Sull'orologio due code diverse con nomi inventati diversi sembravano la stessa, e la seconda poteva essere ignorata | Il confronto usa il nome originale, la richiesta a Spotify quello filtrato, come sul telefono | Nessuna: corretta leggendo il codice |
| N5 | Media, già presente, nell'app non dimostrata | Se l'ultimo lettore usciva proprio mentre un altro subentrava, il controllo appena ottenuto veniva restituito. Un lettore ripartito da sé poteva ricevere un secondo Play | Chi subentra si registra prima che gli altri siano avvisati; chi è già ripartito non viene fatto ripartire | `theLastPlayerLeavingDuringATakeBackKeepsTheNewGrant`, `aPlayerBackByItselfIsNotResumedASecondTime` |
| N6 | Bassa, resto di F7 | Casuale cambiato prima di qualunque brano: tasto acceso, prima playlist in ordine | Tasto e richiesta cambiano sempre insieme | `shuffleToldBeforeTheFirstSongHoldsForIt` |

Prove del terzo giro: sette cadute senza le correzioni. Con le correzioni, verdi 537 prove mirate dell'app, 66 del core, 302 di Soloist (15 saltate, riservate a Linux) e 204 dell'orologio (1 saltata).

**Non dimostrabile dal codice:** un messaggio sul casuale arrivato in ritardo, dopo un Play nuovo, non dice a quale scelta si riferisce. Va visto su un telefono.

## Terzo controllo

Altro revisore nuovo, sulla differenza `84eebe6e..20e905e1`. N2, N3 e N6 chiusi nel caso segnalato; N1, N4 e N5 a metà. Sette rilievi: quattro corretti, tre annotati.

| N. | Gravità data | Che cosa non andava | Esito |
|---|---|---|---|
| T1 | Alta | Casuale detto mentre il brano carica, e non più ripetuto: tasto acceso, playlist dopo in ordine | **Corretto.** `shuffleToldWhileTheSongLoadsHoldsForTheNextPlaylist` |
| T2 | Alta | Su una ricerca, il casuale acceso dal PC prima del primo messaggio di Soloist si ignora | **Annotato.** Il rimedio proposto tratta il primo valore come una scelta. Se Soloist ripetesse un valore vecchio, la ricerca si rimescolerebbe da sola davanti all'utente: peggio che dover premere di nuovo dal PC. Si decide dopo aver visto i messaggi veri su un telefono |
| T3 | Alta, portata dal giro prima | Uno stato vuoto dopo una riconnessione spegneva il casuale scelto | **Corretto.** Uno stato senza brano non è una scelta; un cambio detto da solo sì. `shuffleSurvivesAnEmptyStateAfterAReconnect` |
| T4 | Media, già presente | Orologio: trasferimento di una coda nuova sullo stesso brano già in lista, la coda mostrata resta la vecchia | **Annotato.** Non nasce in questo ramo: `onUnknownTrack` scatta solo per un brano sconosciuto, e vale per il lettore comune. Lavoro a parte |
| T5 | Media, portata dal giro prima, nell'app non dimostrata | Chi subentra, se rilasciato durante gli avvisi, teneva il controllo dell'audio | **Corretto.** `aNewcomerReleasedDuringItsTakeBackDoesNotKeepTheGrant` |
| T6 | Media, portata dal giro prima, nell'app non dimostrata | Un'eco rifiutata consumava la ripresa automatica | **Corretto.** `aRefusedEchoDoesNotUseUpTheResume` |
| T7 | Media, già presente | Smart Shuffle acceso dal telefono e spento dal PC torna alla playlist dopo | **Annotato.** `SoloistShuffle.wanted` segue solo il telefono. Aggiornarlo a ogni stato lo spegnerebbe anche nel breve tempo fra il nostro Play e il comando di Smart Shuffle |

Prove del quarto giro: quattro cadute senza le correzioni. Con le correzioni, verdi 544 prove mirate dell'app, 66 del core, 302 di Soloist (15 saltate) e 204 dell'orologio (1 saltata).

**Da guardare sul telefono per T2:** nel registro di Soloist, il valore di `shuffle` nel primo stato dopo il Play di una ricerca, partendo da un dispositivo col casuale acceso.

## Controllo finale

Altro revisore nuovo, sulle circa 50 righe di `20e905e1..94d82534`. **Verdetto: da non unire.** Quattro regressioni, tutte nate dal giro prima e tutte corrette.

| N. | Gravità | Che cosa non andava | Prova |
|---|---|---|---|
| U1 | Alta | Casuale acceso e rispento mentre il brano carica: tasto spento, playlist dopo mescolata | `shuffleToldTwiceWhileTheSongLoadsIsTheLastOne` |
| U2 | Alta | Uno stato vuoto col casuale acceso, dopo una playlist ceduta in ordine: tasto spento, playlist dopo mescolata | `shuffleInAnEmptyStateAfterAnOrderedHandoverIsNobodysWish` |
| U3 | Media, nell'app non dimostrata | Un Play dell'utente mentre si annuncia la fine della chiamata riceveva anche la ripresa automatica | `aPlayWhileTheEndOfTheCallIsToldIsNotFollowedByAResume` |
| U4 | Media | Smart Shuffle restava acceso nel lettore dopo che la coda era persa | `smartShuffleEndsWithTheListAndTheShuffleStays` |

**La causa comune.** Tasto (`shuffle`) e richiesta del Play successivo (`requestedShuffle`) erano due valori tenuti uguali a mano in sei punti: ogni correzione ne scopriva un altro. Ora la richiesta **si ricava dal tasto**, tranne finché vale l'ordine ceduto da librespot. Non possono più divergere.

**La prova di fondo** è `theNextPlaylistAlwaysStartsAsTheButtonSays`: 300 sequenze casuali, con seme fisso, di messaggi del dispositivo, tocchi sul tasto, playlist, ricerche e passaggi da librespot. Alla fine la playlist scelta deve partire come dice il tasto. Sul codice di prima cadeva al seme 34.

**Cambia una cosa a vista:** mentre carica una playlist chiesta da noi, il tasto non segue più ciò che dice il dispositivo, che può essere ancora il valore vecchio. Lo segue da quando il brano suona.

Verdi 550 prove mirate dell'app, 66 del core, 302 di Soloist (15 saltate) e 204 dell'orologio (1 saltata).

## Quinto controllo

Revisore nuovo, sulla sola differenza `94d82534..d92674df`. **Verdetto: da non unire.** U1, U2 e U3 chiusi, U4 a metà. Tre rilievi, tutti confermati nel codice e corretti.

| N. | Gravità | Che cosa non andava | Nato con | Prova |
|---|---|---|---|---|
| V1 | Alta | Casuale acceso dal PC mentre carica un altro brano: se non veniva ridetto, andava perso | giro 5 | `shuffleToldWhileAnotherSongOfTheHandoverLoadsHolds`, `shuffleToldWhileAPlaylistLoadsHolds` |
| V2 | Media | Smart Shuffle restava acceso se la coda era persa con un messaggio senza opzioni, e uno stato vuoto poteva accenderlo | prima, e in parte giro 5 | `smartShuffleEndsWithTheListHoweverItIsLost` |
| V3 | Media, sul telefono non dimostrata | Uno stato senza brano e senza `status` spegneva il casuale | giro 5 | `shuffleSurvivesAnEmptyStateWithNoStatus` |

**La causa di V1.** Mentre un brano carica, il dispositivo può dire ancora il casuale di prima del nostro Play. Il giro 5 ignorava perciò ogni parola detta nel caricamento, anche le scelte vere. Ora `DeviceShuffle` ricorda che cosa abbiamo chiesto e che cosa il dispositivo ha detto: scarta solo il valore vecchio, e solo finché non ha confermato il nostro.

**Corretto insieme:** anche un cambio detto da solo (`options_changed`) durante il caricamento andava perso, da prima di questo ramo.

**La prova di fondo, rifatta.** Il revisore ha notato che quella del giro 5 passava anche se tasto e richiesta erano sbagliati allo stesso modo. `theButtonSaysWhatWasChosenLast` usa un dispositivo simulato con un casuale suo, che i nostri comandi cambiano solo quando arrivano. In 300 sequenze con seme fisso (passaggi da librespot, playlist, salti di brano, tasto, PC, pause, riconnessioni, processi nuovi) il tasto deve dire **dopo ogni passo** l'ultima scelta fatta, e così il Play successivo. Sul codice di prima cadeva al seme 2.

**Resta ambiguo, e non si può decidere dal codice:** un PC che cambia il casuale prima che il dispositivo abbia confermato il nostro Play. Conta la prima parola detta a brano avviato.

## Sesto controllo

Revisore nuovo, su `d92674df..129e3eb3` e sull'insieme da `94d82534`. **Verdetto: da unire.** V1, V2 e V3 chiusi, nessuna regressione nuova alta o media.

Prove larghe verdi: 577 dell'app, 302 di Soloist (15 saltate). Core (66) e orologio (204, 1 saltata) invariati dal giro 5 e già verdi.

**Annotati, già presenti prima del ramo e mai visti su un telefono:**

| N. | Che cosa | Quando deciderlo |
|---|---|---|
| W1 | Brano in caricamento con casuale acceso, poi uno stato senza brano né `status` col casuale spento: il tasto si spegne | Se il registro del telefono mostra quel messaggio |
| W2 | Smart Shuffle acceso dal PC mentre la playlist carica, detto una volta sola e da solo: parte il casuale normale, non Smart Shuffle | Con T7, insieme |

**Limite della prova di fondo:** prima di ogni cambio dal PC durante il caricamento, il dispositivo simulato conferma sempre il nostro Play. Il caso senza conferma è quello ambiguo detto sopra.

## Sulle prove di prima

- `shuffleTurnedOffAfterAHandoverStaysOff` passa anche senza la correzione: è una guardia generale, non la dimostra.
- `ProfileReportTest` usava la risposta condivisa del processo e poteva disturbare altre prove. Ora ha una risposta sua, che chiude sempre alla fine.

## Non trovato dal revisore, leggendo il codice

Due o tre lettori sulla stessa richiesta; doppia perdita e doppio ritorno; richiesta rifiutata durante la chiamata; volume abbassato e ripristinato; cuffie scollegate in chiamata; callback di una richiesta già ritirata; passaggio già mescolato; scelta diretta di una playlist o di una ricerca dopo il passaggio; indirizzi veri di playlist, album, stazioni e raccolte.

## Resta da vedere su un telefono

Una chiamata vera durante la dissolvenza, le AirPods, e l'ordine reale dei messaggi di Spotify quando il casuale cambia dal PC.
