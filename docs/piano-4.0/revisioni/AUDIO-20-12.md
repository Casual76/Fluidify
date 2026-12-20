# Revisione · audio, casuale, contesti (20 dicembre 2026)

Ramo `t3/fluidify-audio-20-12`, commit `d54dedd1`, `48ac7570`, `f0f91f9e`, più `3818d384` già in `t3/fluidify-4`.
Revisore: GPT-6.3 Astra high, agente nuovo, in sola lettura e senza build. Autore delle correzioni: l'orchestratore.

**Primo verdetto: da non unire.** Tre problemi veri e quattro minori. Tutti chiusi nel secondo giro, con le prove proposte dal revisore.

| N. | Gravità | Che cosa non andava | Correzione | Prova che cade senza |
|---|---|---|---|---|
| F1 | Alta | Se durante la chiamata si fermava proprio il lettore che doveva riprendere, o se nessuno doveva riprendere, gli altri lettori fermi tenevano il controllo dell'audio | `MediaFocus` ricorda chi è stato fermato dall'interruzione. A fine chiamata resta solo chi riprende; se non resta nessuno, il controllo torna ad Android (`giveBack`) | `stoppingTheOneToResumeGivesTheFocusBackAfterTheCall`, `aCallThatFindsNothingToResumeGivesTheFocusBack` |
| F2 | Alta | Playlist ordinata ceduta da librespot, casuale acceso dal PC: il tasto non lo seguiva e la lista dopo partiva in ordine | La protezione dell'ordine ceduto vale finché qualcuno cambia il casuale dopo il nostro Play. Da lì comanda il dispositivo | `shuffleFromAPcAfterAnOrderedHandoverHoldsForTheNextPlaylist`, `…NextSearch` |
| F3 | Media | `spotify:unknown`, che librespot pubblica per un trasferimento senza contesto, passava il filtro | `playableContext` in `core`, usata ovunque | `aMadeUpContextIsNone` |
| F4 | Media | Telefono e orologio avevano due filtri propri, senza `spotify:internal:` | Usano `playableContext`, come `SoloistContexts.spotifyContext` | Nessuna prova propria: è la stessa funzione |
| F5 | Media | Annullare chi aspetta lo stato del profilo annullava la risposta, che è una sola per tutto il processo. L'annullamento finiva nel registro come errore | `Futures.nonCancellationPropagating`, e `CancellationException` rilanciata | `whoStopsWaitingDoesNotTakeTheAnswerFromTheOthers`. Non eseguita senza correzione: usa una firma nuova |
| F6 | Media, nell'app non dimostrato | Un lettore avviato mentre si annuncia la fine della chiamata poteva essere tolto mentre suonava | Si toglie solo chi è stato fermato dall'interruzione | `theEndOfACallCannotDropAPlayerStartedMeanwhile` |
| F7 | Bassa | Il casuale detto da solo, senza uno stato intero, cambiava il tasto ma non la richiesta successiva | Un solo blocco per le opzioni, da qualunque messaggio arrivino | `shuffleToldByItselfHoldsForTheNextPlay` |

## Sulle prove di prima

- `shuffleTurnedOffAfterAHandoverStaysOff` passa anche senza la correzione: è una guardia generale, non la dimostra.
- `ProfileReportTest` usava la risposta condivisa del processo e poteva disturbare altre prove. Ora ha una risposta sua, che chiude sempre alla fine.

## Non trovato dal revisore, leggendo il codice

Due o tre lettori sulla stessa richiesta; doppia perdita e doppio ritorno; richiesta rifiutata durante la chiamata; volume abbassato e ripristinato; cuffie scollegate in chiamata; callback di una richiesta già ritirata; passaggio già mescolato; scelta diretta di una playlist o di una ricerca dopo il passaggio; indirizzi veri di playlist, album, stazioni e raccolte.

## Resta da vedere su un telefono

Una chiamata vera durante la dissolvenza, le AirPods, e l'ordine reale dei messaggi di Spotify quando il casuale cambia dal PC.
