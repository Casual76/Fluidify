# Terza lettura dei «vecchi download», `c315abe9`

## Pronto da unire: sì

Per chi arriva dalla 2.0.1 pubblica, le perdite della seconda revisione non si ripetono. Restano tre difetti stretti, che non fermano l'unione. I ritocchi sono piccoli, in [rimedi-3.diff](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-vecchi-download-3/rimedi-3.diff): meglio metterli prima dell'uscita.

## Difetti

- **A · Perde file, solo passando dalla beta.7 con due persone.** Eseguito col view model vero, c'era già. `LocalSpotifyAuthority.kt:73`
  - **Passi:** Alba ha i preferiti della 2.0.1; nella beta non risponde alla domanda ed esce. Entra Bruno, poi arriva la 3.0.
  - **Si vede:** il codice scritto è quello di Bruno, e i preferiti di Alba si cancellano senza domanda (8 su 8).
  - **Ritocco:** se prima c'era la beta, non dare per certo chi era dentro. Ho provato che così i preferiti restano, non il passaggio intero dalla beta.
  - **Costo:** chi usa la beta da solo e non ha mai risposto vede i vecchi preferiti in una raccolta a parte.
- **B · Perde file sull'orologio, raro.** Eseguito con risposte costruite. `WearLibrarySource.kt`, `isSure`
  - **Perché:** le due letture uguali non devono essere davvero di fila, perché una non intera in mezzo non azzera il ricordo.
  - **Si vede:** se poi Spotify dà una sola volta una copia vecchia, uguale all'ultima intera, il brano arrivato nel frattempo si cancella.
  - **Ritocco:** provato.
- **C · Batteria dell'orologio, raro.** Coda eseguita, tentativi letti. `WatchDownloadWorker.kt:163`
  - **Si vede:** un brano che sparisce da Spotify prima di arrivare sull'orologio resta «da scaricare», e l'orologio riprova senza fine.
  - **Ritocco:** tenere un brano senza nome solo se il file c'è. Effetto sulla coda provato.

## I tre punti nuovi

**N. 2, chi era dentro: chiuso dalla 2.0.1**
- **Prima partenza da widget, notifica, orologio o Android Auto:** va bene. Il codice si scrive all'avvio, prima di ogni schermata (letto).
- **App che muore prima di scriverlo:** alla partenza dopo si riscrive, ed è ancora giusto (letto).
- **Scrittura non riuscita:** i preferiti si perdono solo se non entrano nemmeno quei pochi byte, entra un'altra persona e si riapre l'app (eseguito, molto improbabile).
- **Dalla beta.7:** è il difetto A.

**N. 3, due letture uguali: chiuso, anche con l'orologio 2.0.1**
- **Chi apre poco l'app:** il ricordo è su disco, quindi il brano tolto esce al secondo avvio o aprendo la playlist.
- **Ricordo vecchio di settimane:** sul telefono non basta da solo, serve una lettura nuova uguale. Sull'orologio è il difetto B.
- **Due letture cattive e uguali:** il brano si cancella. L'app non tiene una copia sua che le produca; dovrebbe darle Spotify.

**N. 10, il file vecchio aspetta il nuovo: chiuso se titolo e artista sono scritti uguali**
- **Il nuovo che non arriva mai:** il vecchio resta. Vale anche a spazio pieno, che non ho provato a parte.
- **Due brani con lo stesso titolo:** se ne va solo quello tolto dalla playlist.

## Gli altri numeri

| n. | Stato |
|---|---|
| 1, 6, 7, 9, 11 | Chiusi con le mie prove |
| 4 | Chiuso sull'orologio nuovo, tranne C. Su 2.0.1 e beta.7 resta, dichiarato |
| 8 | Chiuso per una lettura sola |

**Con numeri nuovi:**
- **260 giornate** dalla schermata di accesso, coi due orologi: nessuna caduta.
- **2.800 sequenze** sui download: un brano perso, del tipo già detto. L'elenco era sbagliato alla prima lettura di una raccolta nuova, e il brano era uscito dall'altra che lo teneva. In più un file rimasto sul disco senza elenco, a memoria piena.
- **135 prove dell'autore:** passano. Su 14 difetti rimessi ne vedono 13; manca il «di fila» sul telefono, che oggi funziona.

## Limiti

- **Playlist oltre i 200 brani che cambia ogni giorno, letta una volta al giorno e mai aperta:** i brani tolti non escono. In 60 giorni finti, 250 brani su Spotify e 850 sul telefono.
- **Copia vecchia ma coerente, in una pagina sola:** passa per buona alla prima lettura.
- **Brano tenuto sotto l'indirizzo di riserva:** se quello vero arriva senza nome, o con l'artista scritto diverso, il file va via subito.

Il rapporto è in coda a [REV-VECCHI-DOWNLOAD-2.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-VECCHI-DOWNLOAD-2.md), i comandi in [LEGGIMI.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-vecchi-download-3/LEGGIMI.md). Nella copia comune ho fatto solo `git fetch`, e le copie grandi le ho tolte.

---

**Orchestratore (24/12 notte):** unito. A, B e C all'autore come ritocco a parte, prima dell'uscita.
