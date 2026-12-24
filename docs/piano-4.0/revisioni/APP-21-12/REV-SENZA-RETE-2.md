# Seconda revisione di «Home e Libreria senza rete»

Copia completa: [REV-SENZA-RETE-2.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-SENZA-RETE-2.md). Righe di `bb66e1b8`; percorsi da `app/src/main/java/dev/lelonio/square/`.

## Giudizio: niente blocca una nuova versione di prova

I sedici punti dell'altra volta sono chiusi e l'unione è giusta. In 1.200 sequenze nuove, più cattive, nessuna caduta.

Ho trovato però **tre difetti medi, da correggere prima della 4.0 definitiva**. Per i primi due c'è [rimedio-2.diff](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-senza-rete-2/rimedio-2.diff), provato: si applica a `t3/fluidify-4` di adesso (`b76a6b2f`).

## Difetti medi

### S2-1 · Una modifica fatta mentre cade la rete lascia l'app sbagliata · certo, eseguito

`ui/playlist/PlaylistEdits.kt:328-339`; `ui/MainViewModel.kt:3071-3080, 4874-4887`

Succede se la rete torna entro un minuto, perché sotto quel tempo l'app non rilegge niente. L'altra volta mi era sfuggito.

| Passi | Che cosa si vede |
|---|---|
| Rinomini o elimini una playlist; la richiesta arriva a Spotify, ma la rete cade prima della risposta | Resta il nome vecchio, o la playlist eliminata. Nessun avviso, e dopo un'ora è ancora così |
| Tocchi «Aggiungi alla libreria», o il contrario, nella pagina; la rete cade prima dell'invio | Il tasto resta sul valore nuovo, ma su Spotify non è cambiato niente. Nessun avviso. «Segui» ha lo stesso codice (letto) |
| «Togli dalla libreria» dal menu; arriva, ma senza risposta | Dice «Non riuscito», però è riuscito. La riga resta |

**Rimedio provato:** se c'era una modifica in viaggio, la Libreria si rilegge anche dopo un buco breve, e il tasto torna indietro con l'avviso. Nessuna modifica parte due volte.

### S2-2 · Un indice dei download rovinato chiude l'app a ogni avvio · certo, eseguito; raro

`ui/MainViewModel.kt:2537, 2639`

- **Passi:** l'indice è illeggibile o di una versione futura; apri l'app. Si chiude, e riaprendola si chiude di nuovo.
- **Senza rete c'era già.** Con la rete l'ha aggiunto questo lavoro (letto nel codice di prima).
- **Rimedio provato:** l'app si apre senza i download.

### S2-3 · Il widget può chiudere l'app: probabile causa del codice 10

`widget/media/NowPlayingWidget.kt:127, 280-296, 324`

- **Che cosa ho visto:** nessuno prende gli errori della coroutine che disegna il widget. Ripetendo `ApplicationEndsTest` e `Lettore2112WidgetTest` in quattro processi, in uno sono usciti tre errori non presi, tutti da lì.
- **Perché torna col vostro caso:** `ApplicationEndsTest` installa davvero `FluidCrashHandler`. Da quel momento ogni errore non preso esce col codice 10. Quella corsa precisa non l'ho riprodotta.
- **Sul telefono:** quell'errore è solo delle prove. Però anche lì `updateAppWidget` può lanciare, per esempio con un'immagine troppo grande, e l'app si chiuderebbe (probabile).
- **Non viene da questo ramo.** Rimedio non provato: prendere l'errore attorno ai tre disegni e saltare quel giro.

## Possono aspettare (tutti bassi)

- **S2-4 · Rete persa, ma il motore crede viva la sessione** (`MainViewModel.kt:232`): nessuna riga e menu accesi, nel banco ancora dopo 80 secondi. Il motore se ne accorge in circa 20–80 secondi, se Android non chiude prima le connessioni (letto). Rimedio: distinguere «nessuna rete» da «rete non verificata».
- **S2-5 · `askAgain` continua con l'app dietro e lo schermo spento** (`:2493`), finché il processo vive. Rimedio: fermarlo quando l'app non si vede.
- **S2-6 · Il conto delle attese non riparte al ritorno della rete** (`:2458`): dopo un'ora di silenzio, la Libreria si è aggiornata quasi 5 minuti dopo che Spotify era guarito.
- **S2-7 · Playlist a metà senza rete** (`:3374`): uscendo e rientrando nella pagina, i brani arrivati spariscono.

**Richieste in un'ora di Spotify muto:**

| Che cosa tace | Elenco della Libreria | Playlist aperta a metà |
|---|---|---|
| Solo l'elenco | 14 | – |
| Elenco e playlist aperta | 25 | 26 |
| Solo la playlist aperta | 14 | 28 |

Chiusa la pagina, zero. Non si sommano a «Riprova» né al ritorno della rete (letto).

## Che cosa ho provato a rompere senza riuscirci

1. **Sequenze, 1.200 numeri miei.** Passi nuovi: modifica con la rete che cade, pagina che ammutolisce a metà, Spotify muto dieci minuti, cambio di account durante la scrittura. Nessun errore non preso, niente dell'altro account.
2. **`askAgain`:** zero richieste ad app chiusa, dopo l'uscita e col secondo account.
3. **`keepPages`:** 40 uscite e cambi di account proprio mentre scrive. Nessun file del primo rimasto.
4. **File della prima versione:** si apre bene; alla prima scrittura il nome dell'account sparisce.
5. **«Elenco incompleto»:**
   - si completa da solo e la riga se ne va;
   - se intanto la playlist cambia su Spotify, alla fine è uguale, senza doppioni;
   - «Scarica» dice che l'elenco non è finito;
   - la coda di chi preme «Riproduci» resta dei brani arrivati (letto);
   - ricerca, ordinamento e casuale a metà non li ho provati.
6. **Unione** (letta): «Torna online», `val noticed`, «Nuova playlist» e `PlaylistScreen` sono a posto.
7. **Altri errori non presi:** 2.639 prove fuori da `ui` in un solo processo, più quattro giri del gruppo dei dati. Nessuno.

**Il rimedio** passa le mie prove dei difetti, 128 prove dell'autore e 400 sequenze. Una prima versione svuotava album e artisti 2 volte su 160, con un accesso nuovo durante una rinomina. Corretta, zero su 300.

Le scelte dell'autore diverse dalle mie, lette alla fine, sono migliori delle mie.

**Non provato:** telefono, TalkBack, batteria.

## Da aggiungere alla prova sul telefono

1. Rinominare una playlist e mettere subito la modalità aereo; toglierla dopo pochi secondi. Il nome dev'essere quello di Spotify.
2. Uscire dal Wi-Fi con la Libreria aperta: dopo quanto compare «Senza rete»?

Copie temporanee tolte; il progetto non è stato toccato.

---

**Orchestratore (24/12):** niente blocca. S2-1…S2-7 tutti all'autore in un giro breve, S2-3 (widget) compreso: un errore nel disegno del widget non deve chiudere l'app.
