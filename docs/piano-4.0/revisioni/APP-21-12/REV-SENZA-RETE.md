# Revisione di «Home e Libreria senza rete» (`5e6c42a0`)

Copia completa: [REV-SENZA-RETE.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-SENZA-RETE.md).

## Giudizio: da correggere prima di unire

**La parte più delicata regge.** In 2.400 sequenze a caso non ho visto dati di un account finire a un altro, né sullo schermo né nel file.

**Bloccano quattro difetti di tutti i giorni**, più una promessa falsa sul file salvato. Il rimedio è scritto e provato: [rimedio.diff](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-senza-rete/rimedio.diff). Con quello passano le mie prove e quelle dell'autore che ho rifatto.

Ho lavorato senza Gradle e senza telefono: classi già compilate dall'autore, con Spotify, motore e rete finti. Percorsi: `ui/…`, `data/…` = `app/src/main/java/dev/lelonio/square/…`.

## Bloccano l'unione

| n. | dove | passi e che cosa si vede | rimedio (provato) | certezza |
|---|---|---|---|---|
| **SR-1** media | `ui/components/OfflineNotice.kt:136` | Rete via per più di 2 secondi, poi torna: entro 0,1 secondi si legge «Spotify non risponde», finché il motore si ricollega. Il rapporto promette 8 secondi. La prova cambia tutto nello stesso istante e non lo vede | La frase aspetta sempre 8 secondi | certo, eseguito |
| **SR-2** media | `ui/MainViewModel.kt:2437, 2446, 2696` | Riaprendo l'app con la rete, le copertine delle playlist senza immagine propria spariscono tutte e tornano una alla volta. Se la rete cade in quel momento si perdono anche dal file: ne restava 1 su 20 | Tenere la vecchia finché arriva la nuova | certo, eseguito |
| **SR-3** media | `data/KeptPagesStore.kt:35, 56`; `ui/MainViewModel.kt:3335, 3463` | Tocchi una tua playlist appena aperta l'app: manca la voce per togliere un brano, finché non chiudi e riapri la pagina. Nei primi secondi «Aggiungi a una playlist» offre solo «Brani che ti piacciono» | Salvare anche se è modificabile | certo, eseguito |
| **SR-4** media | `ui/MainViewModel.kt:2357, 3004, 4790`; `ui/SquareApp.kt:679, 1124` | Con la connessione lenta ma viva, «Aggiungi a una playlist», «Segui» e «Aggiungi alla libreria» sono rifiutati. Prima funzionavano | Basta che ci sia una sessione | certo |
| **SR-5** bassa | `data/KeptPagesStore.kt:20, 56` | Il file contiene il nome dell'account, nell'indirizzo di «Brani che ti piacciono». Rapporto e commento dicono di no. Anche il nome del file si può verificare, se si sospetta di chi è | Segnaposto al posto dell'indirizzo | certo, eseguito |

Il file di SR-5 resta nella cartella privata, fuori da copie di sicurezza e registri: il rischio è piccolo, ma conviene correggere prima che il formato esca.

## Possono aspettare

- **SR-6 · media:** una lettura fallita non si ripete da sola. Dopo 30 minuti con rete buona c'era ancora «Spotify non risponde» (`MainViewModel.kt:2457`). Nel rimedio, provato.
- **SR-7 · media:** le voci spente nei menu non dicono il motivo, neanche a TalkBack. L'engine ha già `disabledReason`. Nel rimedio; compilato, non guardato a schermo.
- **SR-8 · bassa:** una playlist scaricata, toccata mentre l'app la riallinea, può aspettare fino a 20 secondi, se manca una copia recente.
- **SR-9, 10, 11 · basse:** parole che si contraddicono.
  - Con una rete che Android non riesce a verificare si legge «nessuna connessione», anche se tutto funziona.
  - Con Spotify fermo, Libreria e playlist dicono cose diverse.
  - «Per farlo serve la rete.» compare anche in offline scelto a mano.
- **SR-12 · bassa:** se la lettura non arriva mai, fino a 30 secondi le righe vecchie sembrano aggiornate.
- **SR-13 · bassa:** il file si scrive solo dopo l'ultima copertina: 11 secondi con 60 playlist.
- **SR-14 · bassa:** account A, B e di nuovo A senza passare da «Esci»: il file di A non viene più scritto. Strada rara. Nel rimedio, provato.
- **SR-15 · bassa:** se è Spotify a mandare fuori, il file resta fino al prossimo avvio, ma nessuno lo vede.
- **SR-16 · bassa:** «Questa è l'ultima versione» si può leggere come «la più nuova».

**Copertine:** una cambiata ha di solito un indirizzo nuovo, quindi si aggiorna. A 250 MB escono le meno usate.

## Limiti dichiarati

- **Da chiudere presto:** la playlist interrotta a metà, che sembra completa. Basta «Elenco incompleto».
- **Da correggere nel rapporto:** le due promesse di SR-1 e SR-5, e «si rilegge tutto». Le righe di Home lette da meno di 15 minuti non si rileggono.
- **Gli altri possono restare.**

## Come unire

1. Prima `rimedio.diff`: si applica pulito anche sopra l'unione.
2. **`t3/fluidify-4` (`1df66b0b`):** nessun conflitto.
3. **Pagine pubblicate (`48b45be8`):** un conflitto, in `SquareApp.kt`. Tenere `onLeaveOffline = leaveOffline`, e delle pagine `trackDownload`, `releaseDate` e `onRetry`.
4. **Pagine locali non pubblicate (`630cdfc5`):** stesso conflitto, più `HomeScreen.kt` e `LibraryScreen.kt`. Tenere `PageFailure(…)` e passargli «Torna online» quando `state.leaveOffline`; la riga esatta è nella copia.
5. **La trappola in `LibraryScreen.kt` c'è ancora:** `networkLine != null || needsKey` alle righe 577 e 650 con `48b45be8`, oppure in `val noticed`, riga 524, con `630cdfc5`.

L'unione con `630cdfc5`, senza il rimedio, compila e passa 39 prove su 39. Quella con `48b45be8` l'ho solo simulata.

## Le prove nuove cadrebbero?

Su 12 difetti rimessi ne vedono 5, uno è dubbio e 6 sfuggono:
- «Spotify non risponde» detto subito;
- tasti che non dicono che serve la rete;
- attesa senza limite in `OneAtATime`;
- file degli altri account non cancellati;
- il confronto «è la stessa persona?», in due punti. Oggi indebolirlo non fa danni, ma merita una prova sua.

## Che cosa ho provato a rompere senza riuscirci

- **Sequenze dell'autore, 1.200 numeri miei:** nessuna caduta.
- **Sequenze mie, 1.200:** cambio account senza uscire, due in fila, disco pieno, app chiusa mentre scrive, risposte lente. Nessun dato dell'altro account. Ne cadono 31:
  - 22 sono SR-14;
  - 9 sono letture doppie, che credo dovute al mio banco, ma non l'ho dimostrato.
- **«Esci» e rientro subito, scrittura che finisce dopo l'uscita:** il file vecchio non torna.
- **Disco pieno vero, file rovinato, tagliato, enorme o di versione futura:** l'app va avanti.
- **2.000 righe:** 312 KB, lette fuori dal filo principale; su quello meno di 7 ms (tempi della VM).
- **Buchi di 1 e 59 secondi:** zero richieste. Di 61 secondi e di mezz'ora: una per cosa, con un solo doppione a 61 secondi.
- **Rotella, vuoto o errore al posto delle righe:** mai.

**Non provato:** telefono vero, TalkBack, telefono che dorme, VPN, portale d'albergo e passaggio Wi-Fi–dati (solo letti). Barra, widget, orologio e coda non sono toccati dal ramo. Chi aggiorna deve aprire l'app una volta con la rete.

## Che cosa provare sul telefono

1. Libreria aperta, modalità aereo per 20 secondi, poi via: niente «Spotify non risponde».
2. Riaprire con la rete, guardando le playlist senza immagine propria.
3. Aprire e spegnere subito il Wi-Fi, poi riaprire in modalità aereo: copertine ancora lì.
4. Appena aperta l'app, toccare una propria playlist e cercare la voce per togliere un brano.
5. Rete debole con qualità automatica: «Aggiungi a una playlist» e «Segui».
6. TalkBack senza rete, nel menu di un brano: le voci spente dicono perché.
7. Uscire, entrare con un altro account, modalità aereo, riaprire: niente del primo.

Ho tolto le mie copie temporanee. Le prime simulazioni di unione hanno lasciato qualche oggetto git scollegato nell'archivio comune: nessun file, ramo o commit è cambiato.

---

**Orchestratore (23/12):** SR-1, SR-3, SR-4 e SR-5 riletti nel codice, veri. Tutto all'autore: i cinque che bloccano, SR-6…SR-16, «Elenco incompleto» e le prove che mancano. L'unione dopo le pagine.
