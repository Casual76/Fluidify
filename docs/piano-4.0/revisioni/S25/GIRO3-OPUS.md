# Revisione Opus 5.5 · Soloist e AirPods giro 3 e merge di prova (16/12, 13:2x)

Revisore indipendente in sola lettura. Commit: Soloist `t3/fluidify-soloist-giro3` `c9294a39`, AirPods `t3/fluidify-airpods-giro3` `af669131`, merge `t3/fluidify-prova-16-12-g3` `40d19a14`. Testo riportato dall'orchestratore.

## Verdetti

- **Soloist giro 3 (`c9294a39`): da unire dopo i ritocchi.** I punti del giro 2 sono chiusi. C'è però una regressione in Rust: durante la prova di 8 s di Soloist, Avanti e Indietro su librespot vengono rifiutati (N1). Manca inoltre una corsa completa con Soloist sul commit finale.
- **AirPods giro 3 (`af669131`): da unire dopo i ritocchi.** Tutti i punti sono risolti. L'avviso però ritorna a ogni rientro nell'app (N2), e sul commit finale ci sono solo corse mirate (17/17 e 203/205).
- **Merge (`40d19a14`): da unire dopo i ritocchi.** Sulla carta compila e i due conflitti sono risolti bene, ma non è mai stato compilato né provato. Nota dell'orchestratore: è stato compilato sul PC alle 13:1x e provato sull'S25 (vedi `ESITI-16-12.md`).

## Soloist · punti aperti delle revisioni del giro 2

| Punto | Esito | Nota |
|---|---|---|
| Opus 1 · Astra 7 (contesto `spotify:track:X`, il finto Soloist accetta tutto) | motivato | C'è l'interruttore S2 nelle `.e4` e il registro di Play e risposte. La prova vera resta sull'S25 |
| Opus 2 (chiamata durante la prova) | risolto | `interruptSoloistTrial` conserva la selezione. Al GAIN `reclaimAfterSoloist` fa takeOver e ricarica la coda alla posizione |
| Opus 3 (pausa in attesa non annullata) | risolto | `cancelPendingPause()` su Play voluto, ritorno del focus e `send(play)` |
| Opus 4 (ripresa senza scadenza) | risolto | 60 s, poi pausa locale |
| Opus 5 (posizione dopo il blocco) | risolto | Seek a `blockedAt` prima del Play (vedi N3) |
| Opus 6 · Opus 7 (turco, `Drop`) | risolto | |
| Astra 1 (pausa volontaria) | risolto | Blocca il PCM, la pausa resta da inviare fino alla conferma, Pausa funziona anche in riconnessione |
| Astra 2 (trasferimento esterno durante la chiamata) | risolto | `focusBlocked` parte a `true`: l'uscita si apre solo con `allowPlayback` di un player che ha il focus |
| Astra 3 (comandi locali senza generazione) | risolto, con effetti collaterali | `LocalPlayback` su Activate, Play, PlayPause, Prev, Next, Transfer e Load, più ricontrollo dopo l'URI. Vedi N1 e N4 |
| Astra 4 (ripresa prima dello stato) | risolto | Servono stato del canale corrente, stesso brano, `active == true` e nessun altro dispositivo |
| Astra 5 (ripresa consumata prima dell'invio) | risolto | `queuedOn` per canale, azzerata solo dopo un invio riuscito |
| Astra 6 (verso inverso) | risolto | Il servizio aspetta il GAIN, `resumeOnHandback` passa la ripresa a librespot |
| Astra 7 · Astra 8 (regex PipeWire, attese nei test) | risolto | Il punto 8 l'ho controllato solo leggendo il codice |
| Astra 4 del giro 1 (contesto della lista interna) | in parte | L'interruttore permette il confronto. S3 resta aperto |
| Astra 8 del giro 1 (Proton Pass) | motivato | Da provare sul telefono |

## AirPods · punti aperti delle revisioni del giro 2

| Punto | Esito | Nota |
|---|---|---|
| Opus N1 · Astra 5 (Annulla blocca per sempre) | risolto | Non si scrive più `dismissed`, e la riga «Accesso Bluetooth» riapre l'avviso. Vedi N2 |
| Opus N2 · Astra 8 (Riattiva senza coppia) | risolto | `enableOrResume` senza `selectedPair` riprende la scoperta senza abilitare i comandi |
| Opus N3 · Astra 11 (barra, FLAC e karaoke) | risolto | Dissolvenza fra titolo e pillola, la riga sorgente si apre in altezza, il badge cambia a opacità zero |
| Opus N4 · Astra 15 (etichette fino a 3 sp) | risolto | Minimo 80% e terza riga (vedi N5) |
| Opus N5 (conflitto) | risolto nel merge | |
| Opus N6 (AACP non riconosciuto) | risolto | Escluso tramite `excludedFromDiscovery`, memoria in schema 5 |
| Opus N7 (eccezione) | risolto | Causa nel test di Wrapped, più un gestore su `processScope` |
| Opus N8 (`startForeground`) | risolto | `promote()` prima di ogni uscita |
| Opus N9 (lock) | risolto | `receiverLock` separato dal gate |
| Astra 1 (Bluetooth spento = Dimentica) | risolto | Ad adattatore spento lo stato è `UNKNOWN`. `NONE` solo con l'elenco degli abbinati confermato. Verificato su SDK 36.1 che `getMaxConnectedAudioDevices` dà −1 se il servizio manca |
| Astra 2 (revoca durante l'attesa) | risolto | |
| Astra 3 (riconnessione rapida) | risolto | L'evento resta valido 5 s, lo stato si rilegge alla chiusura, gestito anche l'ordine inverso |
| Astra 4 (precedenza A/B) | risolto | `recordVerification` rifà `automaticPair` |
| Astra 6 (dati provvisori) | risolto | Repository `provisional`, salvataggio solo dopo `confirmPair`. Dimentica senza coppia esclude la sonda |
| Astra 7 (ricevitore) | risolto | Stato reale degli abbinamenti; se è incerto resta l'ultima idoneità |
| Astra 9 (dopo un aggiornamento di Android) | risolto | Riverifica in 30 s. I comandi richiedono l'impronta corrente |
| Astra 10 (servizio ricreato) | risolto | Percorso `restore` con `sticky` |
| Astra 12 (artista) | risolto | |
| Astra 13 (`can_edit_items`) | risolto | La rootlist porta `can_edit_items`. Col ripiego Web API il permesso si deduce ancora dal proprietario |
| Astra 14 (terzo proxy) | risolto | |
| Opus 7 · Astra 14 del giro 1 (background reale) | motivato | Da provare sull'S25 |
| Opus 4 · Astra 15 del giro 1 (titolo hindi O2) | motivato | Rimandato all'engine con una FY |

## Aree richieste

| Area | Esito |
|---|---|
| Pausa volontaria e PCM | Funziona; un residuo in N3 |
| Trasferimento esterno durante una chiamata | Funziona: il PCM resta chiuso fino al GAIN e librespot cede con `resumeElsewhere` |
| Generazione sui comandi locali in Rust | Funziona per i comandi in coda; problemi nuovi N1 e N4 |
| Ripresa automatica | Funziona |
| Interruttore S2 | Solo nelle `.e4`: debug e dev hanno il suffisso `.e4`, la release ha la costante e nessuna risorsa, e `connectPlay` ignora l'interruttore fuori dalle `.e4` |
| Bluetooth spento · riconnessioni · dati provvisori | Funzionano |
| Avviso e «Riattiva» | Nessun vicolo cieco; problema nuovo N2 |
| Animazioni della barra | Funzionano: mai due badge insieme. `AirPodsUiBinding` non cambia identità, quindi la dissolvenza non riparte a ogni aggiornamento |
| Etichette | Funzionano; un residuo in N5 |

## Problemi nuovi

| N. | Gravità | File:riga | Difetto | Scenario | Correzione proposta |
|---|---|---|---|---|---|
| 1 | media | `native/src/engine.rs:3233-3238`, `:2978`, `:91`; `PlaybackService.kt:1214-1226` | Durante la prova di Soloist è acceso `KEEP_SOUNDING`. `next()` e `previous()` chiudono l'uscita con `leaving()`, poi `transport` li rifiuta in `local_playback()`. Anche `load_queue_owned` viene rifiutato. `KEEP_SOUNDING` si spegne solo nel `finally` della pulizia, che può durare fino a 2,5 s. Prima del giro 3 questi comandi passavano | Lista su librespot, parte la prova. Mentre il Play Connect della prova è ancora in invio, l'utente preme Avanti: la prova si annulla, il salto va perso e l'uscita resta chiusa fino a 15 s | Spegnere `KEEP_SOUNDING` subito in `abortSoloistTrial` quando l'annullamento viene da `transportIntent`. In Rust chiedere `local_playback()` prima di `leaving()`. Aggiungere una prova con Avanti durante la prova |
| 2 | media (release) | `AirPodsHostComposition.kt:321-331`, `SquareApp.kt:584` | Dopo Annulla l'avviso torna a ogni `RESUMED`, non solo alla riapertura. Vale per tutti gli utenti che hanno finito l'introduzione, anche senza AirPods | Chi non ha AirPods preme Annulla: l'avviso ricompare a ogni sblocco o ritorno da un'altra app, senza fine | Ricordare il rifiuto per tutta la vita del processo; riproporlo solo all'avvio a freddo o dalla riga «Accesso Bluetooth» |
| 3 | bassa | `SoloistPlayer.kt:438`, `:560` | La pausa salva `blockedAt` con `position ?: 0L`, e ogni Play dopo una pausa fa un seek a quel punto | (a) Pausa subito dopo un trasferimento dal PC, prima del primo stato con posizione: il Play riparte da 0:00. (b) Il PC sposta la posizione mentre il telefono è in pausa: il Play torna al punto vecchio | Non salvare il punto senza una posizione nota; azzerarlo quando, a musica ferma, arriva uno stato con una posizione diversa |
| 4 | bassa | `spirc.rs:1876-1884` (con `:1007`, `:1965-1972`) | Un Load locale rifiutato dopo la risoluzione dell'URI ha già eseguito `reset_context` e `reset_options`, e `handle_command` chiama comunque `notify()` | Il passaggio a Soloist cade durante la risoluzione di una playlist vera: viene pubblicato un contesto nuovo con shuffle e ripeti azzerati | Ricontrollare il permesso prima di `reset_context`, oppure non notificare dopo un rifiuto |
| 5 | bassa | `AirPodsNoiseControl.kt:145` | Oltre 3 righe si torna al testo originale all'80%, senza sillabazione; con `maxLines = 3` il testo viene tagliato senza puntini | Tedesco o hindi al 200% in caselle strette | `TextOverflow.Ellipsis`, oppure scendere sotto l'80% solo in quel caso |
| 6 | bassa (prova) | `AirPodsRuntimeCodec.kt` (schema 5) | Una build del giro 2 rifiuta lo schema 5 (`require(version in 1..4)`) | Ripiego installando `e9604857` sopra la nuova `.e4`: tutte le letture della memoria AirPods falliscono e gli AirPods restano fermi | Per tornare indietro, disinstallare l'app o cancellarne i dati |
| 7 | bassa (test) | `AirPodsRepositoryTest.kt:78-92` | `ConcurrentModificationException` segnalata dal giro 3 di Soloist; il ramo AirPods non l'ha corretta | La corsa completa del merge può risultare rossa per caso | Leggere una copia della lista presa sotto il suo blocco |

## Il merge

- **Compila sulla carta.** Ogni `R.*` usato è definito (gli unici tre non trovati sono `android.R`). Non ci sono chiavi doppie nelle 8 lingue, né fra `main` e `debug`, `dev`, `soloistProbe`. `soloist_page_summary` c'è una volta per lingua. I cinque `page_*_summary` sono tolti e nessuno li usa più. `SoloistQueueProbe` esiste sia in `src/release` sia in `src/soloistProbe`. Nessuna nuova dichiarazione doppia a livello di package. In `SoloistGuideSheet.kt` l'autofill di Soloist e lo stile della goccia di AirPods convivono, e `settingsInk` e `actionAccent` esistono.
- **I conflitti sono risolti bene.**
  - `SettingsScreen.kt` lato AirPods: l'enum non ha `summary` e solo Soloist ha il sottotitolo. Il `summary: Int? = null` del lato Soloist non serve più.
  - `ReviewWrappedShareLifetimeTest.kt` lato AirPods: è la stessa correzione di Soloist, più la verifica che la miniatura apra lo stream. L'import di `AtomicBoolean` c'è.
- **Mancano** le corse complete del merge, con e senza Soloist.

## Rischi indicati per la prova delle 14

- **Blocco totale:** l'unico rischio concreto era che la `.e4` del merge non fosse ancora compilata; ripiego `e9604857`.
- **Crash all'avvio:** nessun percorso nuovo trovato. Controllati la lettura dello schema AirPods dalla versione 4 alla 5, il gestore di `processScope`, il servizio ricreato (le eccezioni sono catturate) e l'uscita di Soloist chiusa all'avvio.
- **Soloist che non parte:** rischio basso. L'uscita PCM ora si apre solo col focus, e tutti i percorsi chiamano `allowPlayback`: prova di 8 s, Play manuale, eco dal PC, trasferimento, ritorno del focus. Da tenere d'occhio: `release()` del player ora funziona davvero (prima Media3 lo ignorava) e chiude l'uscita condivisa. Il servizio rilascia sempre il vecchio Soloist prima di crearne uno nuovo.
- **Accortezze:** non premere Avanti o Indietro nei primi secondi della prova di Soloist (N1). Dopo Annulla, l'avviso AirPods torna a ogni rientro nell'app (N2). Per tornare alla `e9604857`, prima disinstallare l'app o cancellarne i dati (N6).
