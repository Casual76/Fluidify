# REV-COERENZA-D · interfaccia · `2ae2c653` → `a2fe16d2`

## Giudizio: da correggere prima di unire

Bloccano due difetti, tutti e due nati in questo ramo e piccoli da correggere:

1. Nella scheda di un brano condiviso, su uno schermo come quello del Galaxy S25, il tasto «Aggiungi a una playlist» sparisce o resta tagliato.
2. «Riproduci» nel nuovo menu della coda non fa partire la musica se è in pausa.

Il resto regge. I punti CA-1…CA-14 sono chiusi, tranne tre casi rimasti (CA-1, CA-4, CA-14) che possono aspettare. Dell'unione col lettore non si è perso niente.

Ho lavorato senza Gradle e senza telefono: ho eseguito le classi già compilate del ramo, con prove mie. Il rimedio di D-1, D-2 e D-3 è in [rimedio.diff](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-coerenza-d/rimedio.diff): si applica pulito e compila.

Percorsi: `ui/…` = `app/src/main/java/dev/lelonio/square/ui/…`, righe di `a2fe16d2`.

---

## Blocca l'unione

### D-1 · alta · La scheda di un brano condiviso perde un tasto
- **Dove:** `ui/components/SharedTrackCard.kt:152`, nato in `d84714a8`.
- **Passi:** apri il link di un brano, o il brano di un amico.
- **Che cosa si vede:** con un titolo lungo, solo «Riproduci». I due tasti ora stanno uno sotto l'altro, la scheda non scorre e il secondo resta fuori. Prima, a testo normale, si vedevano tutti e due.

| finestra | titolo | altezza di «Aggiungi a una playlist» (giusta: 48) |
|---|---|---|
| 360×780 (S25) | due righe | **0** |
| 360×780 (S25) | una riga | 25, tagliato |
| 384×832 | due righe | 14, tagliato |
| 412×915 | due righe | 48 |

- **C'era già, e il rimedio lo sistema:** sul tablet e col telefono in orizzontale non si vede **nessuno** dei due tasti; col testo al 200% spariscono o restano tagliati.
- **Rimedio provato:** la copertina prende al massimo il 28% dell'altezza della finestra e la scheda scorre. I due tasti restano interi nelle cinque finestre provate, con testo a 1, 1,3 e 2.
- **Certezza:** certo, misurato e visto. Sul telefono vero il posto è ancora meno, per le barre di sistema.
- **Immagini, prima, adesso e col rimedio:** [S25](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-coerenza-d/scheda-360x780-prima-adesso-rimedio.png), [tablet](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-coerenza-d/scheda-tablet-prima-adesso-rimedio.png).

### D-2 · media · «Riproduci» nel menu della coda non sempre riproduce
- **Dove:** `ui/SquareApp.kt:2336`, `ui/RootMenus.kt:53`.
- **Primo caso:** metti in pausa, apri la coda, tieni premuto un brano, «Riproduci». Il brano cambia e **resta in silenzio**. In ogni altra lista la stessa voce fa partire la musica.
- **Secondo caso:** il brano in corso finisce mentre il menu è aperto. «Riproduci» **non fa niente e non lo dice**.
- **Rimedio:** dopo la scelta della riga, far partire la musica; se la coda è andata avanti, dire «Non riuscito. Riprova.». La partenza dalla pausa è provata, l'avviso è solo compilato. Il tocco sulla riga può restare com'è: non promette «Riproduci».
- **Certezza:** certo col lettore integrato, eseguito. Con Soloist l'ho solo letto nel codice.

---

## Può aspettare

| n. | gravità | dove | passi e che cosa si vede | rimedio | certezza |
|---|---|---|---|---|---|
| **D-3** (CA-1) | media, c'era già | `ui/onboarding/OnboardingScreen.kt:112` | **La guida invita ad accedere chi è già dentro.** Con la Libreria non caricata: Impostazioni → Account → «Rivedi la configurazione guidata» → Avanti. Si legge «Accedi con Spotify», mentre l'ultima pagina dice «Tutto pronto». Toccandolo si fermano la musica e la sessione e si perdono chiave, playlist fissate e ultimi ascolti, senza domanda. Se poi annulli, «Riprova» in Home gira a vuoto; si esce da Impostazioni → «Esci» | Una riga: `loggedIn = signedIn`. **Provato.** Conviene farlo adesso | certo il tasto; il seguito letto nel codice |
| **D-4** | bassa | `ui/components/TrackRow.kt:143` | Senza rete, un brano non scaricato **nella coda**: il tocco non fa e non dice niente. Nella playlist lo stesso tocco dice «Questo brano non è scaricato.», e lo dice anche il menu della stessa riga | Lo stesso avviso della playlist | certo, eseguito |
| **D-5** (CA-2) | bassa | `ui/playlist/KeptItems.kt:65`, `PlaylistEdits.kt:204` | Togli A, poi B, poi «Annulla» su tutte e due nell'ordine in cui appaiono: da A, B, C si arriva a **B, A, C** | Ricordare il vicino, come fa la coda, e non il numero | certo, eseguito |
| **D-6** (CA-2) | bassa | `native/src/playlists.rs:351` | Spotify rimette **in cima** la playlist ripresa con «Annulla». Con «Ordine di Spotify» il posto giusto dura fino alla rilettura dopo | Scrivere il limite nel rapporto | certo per le playlist; probabile per gli album |
| **D-7** (CA-4) | bassa | `ui/components/CollectionContextActions.kt:60`, `ui/MainViewModel.kt:1203` | Pagina di un album → artista → tieni premuto lo stesso album → «Aggiungi» → indietro. **La pagina offre ancora «Aggiungi»**: quella sotto non viene aggiornata e vince sulla Libreria | Per album e artisti far vincere l'elenco, se è stato letto. Non provato | certo, eseguito coi pezzi veri |
| **D-8** | bassa | `ui/player/ConnectRefreshState.kt:42` | Dispositivi senza chiave e senza rete: «Aggiorna» non dice che non è riuscito. Resta l'elenco vecchio, o «Nessun dispositivo disponibile» | Se il motore non si può interrogare, dirlo | certo nel codice |
| **D-9** (CA-14) | bassa | `SquareApplication.kt:391, 410-414`, `backend/SpotifyBackend.kt:148`, `data/DownloadStore.kt:467` | Sotto Android 13 restano nella lingua del telefono gli avvisi di «Aggiungi tutto…» e i nomi «Brani che ti piacciono» e «Brani scaricati» | Leggerli da `words` | certo nel codice |
| **D-10** | bassa | `ui/library/PlaylistScreen.kt:708` | Pagina artista: la scheda «Ultima uscita» non ha la pressione lunga; lo stesso disco, sotto, sì | `itemActions` anche lì | certo |
| **D-11** | bassa | `ui/components/CollectionContextActions.kt:162` | Playlist propria eliminata con la pagina aperta: accanto ad «Aggiungi alla libreria» restano «Rinomina» ed «Elimina» | Offrirle solo se è in libreria | certo, eseguito |
| **D-12** | bassa | `ui/player/PlayerPanel.kt:638` | Il menu di ogni riga visibile della coda si costruisce subito, non quando si apre: il commento in `DisplayedPlaybackQueue.song` dice il contrario | Passare una funzione, come nella playlist | certo; costo non misurato |

**Frasi false:** in questo ramo `library_needs_app`, `web_api_expired_body` e `onboarding_key_intro` dicono ancora che la chiave è necessaria. Il ramo dei testi le ha già corrette: va unito insieme a questo.

---

## CA-1…CA-14

| | Esito |
|---|---|
| CA-1 | **Chiuso, tranne D-3.** «Esci» c'è senza rete, con la sessione rifiutata, mentre la Libreria si rilegge e con la domanda già aperta. Al primo accesso annullato la Home offre «Accedi» |
| CA-2 | **Chiuso.** Filtro, ricerca e posizione restano. «Annulla» veloce, lento, doppio e durante la rilettura funziona; dopo un cambio di account non scrive. Restano D-5 e D-6 |
| CA-3 | **Chiuso** |
| CA-4 | **Chiuso, tranne D-7** |
| CA-5 | **Chiuso** |
| CA-6 | **Chiuso** |
| CA-7 | **Chiuso per l'interfaccia del telefono**, resta D-8. La parte dell'orologio è dell'altro revisore |
| CA-8, 9, 10, 13 | **Chiusi**, le frasi dicono il vero |
| CA-11, CA-12 | **Chiusi** |
| CA-14 | **Chiuso a metà**: la notifica e i messaggi del modello sì, il resto è D-9 |

## Le correzioni nate dopo

| | Esito |
|---|---|
| Avviso della chiave in Libreria | Giusto: solo su Artisti e Album, e solo se l'elenco è stato chiesto e non è arrivato |
| Dispositivi senza chiave | Giusto; resta D-8 |
| «Annulla» nel foglio delle playlist | Giusto. Il doppio tocco vale una volta |
| «Bit-perfect» | Tolto senza resti nel codice; la frase inutilizzata è già segnata per il ramo dei testi |
| Menu nella coda | Convive con trascinamento, croce, maniglia e azioni di TalkBack. Con Soloist che si ricollega si apre, e croce e maniglia restano spente. Restano D-2 e D-4 |

## L'unione col lettore

Ho confrontato i file del lettore con la base: ci sono solo le aggiunte di questo ramo, in sette file. Riga comune, `actions` vuoto, `actionAccent(word = …)` senza valore di serie, cuore, titolo che scorre, sfondo e barra sono quelli della base. I fogli e il menu della coda stanno sopra il lettore.

---

## Le azioni: che cosa cambia rispetto alla tabella A

| posto | adesso | esito |
|---|---|---|
| Coda, lettore e pannello del tablet | pressione lunga: Riproduci, coda, playlist, album, artista, Scarica, Condividi, Copia link | D-2. Niente «…» e niente «Togli dalla coda» nel menu: c'è la X |
| Scheda di un link o di un amico | Riproduci, «Aggiungi a una playlist» | **D-1** |
| Brano non scaricato, senza rete | playlist e menu dicono perché; la coda tace | D-4 |
| Preferiti, scaricati, file del telefono | «Condividi» sparito anche in alto | giusto |
| Album e artisti con l'elenco non letto | né Aggiungi né Togli | giusto |
| Pagina senza rete | stesso menu della Libreria, con «Fissa» | giusto |
| Pagina artista, «Ultima uscita» | nessun menu | D-10 |
| Playlist propria appena eliminata, pagina aperta | Aggiungi, Condividi, Copia link, Rinomina, Elimina | D-11 |

Cronologia e Statistiche restano senza menu, come prima.

---

## Le prove

Ho rimesso 22 difetti, uno alla volta: **21 fanno cadere la prova giusta, uno no**. Quello che sfugge è il brano in corso della coda trattato come «non scaricato» senza rete (`current` in `queueMenuRequest`).

**Collegamenti senza prova, letti:**
- `setInLibrary` non c'è più: ora è `libraryChange`, ed è giusto. Prende l'account quando si tocca la voce e finisce il lavoro anche se la schermata si chiude.
- Il menu della coda in `SquareApp` è collegato giusto, salvo D-2. La prova dell'autore non lo vede: controlla che la riga sia quella, non che la musica parta.
- CB-5 è giusto.

**Mancano tre prove:** la scheda condivisa a 360×780, «Riproduci» dalla coda in pausa, il passo 1 della guida con la Libreria non caricata. Le mie si possono riusare.

---

## Che cosa ho provato a rompere senza riuscirci

**Eseguito:**
1. Coda: maniglia tenuta ferma e poi trascinata, con il menu presente. Sposta la riga e non apre il menu.
2. Coda con Soloist che si ricollega: croce e maniglia tenute premute non fanno niente; il menu si apre e «Riproduci» va alla riga giusta.
3. Domanda «Uscire?» al 200%, in verticale e in orizzontale: i due tasti restano interi e la frase lunga scorre.
4. Le prove dell'autore su Libreria, menu, ricerche, dispositivi, foglio, Impostazioni, guida e coda: ognuna rilanciata con un difetto rimesso, e sono cadute solo quelle legate al difetto.

**Letto nel codice:**

5. «Annulla» che sorpassa la rimozione, rimozione doppia, rifiuto di Spotify, account cambiato con la scheda a schermo, uscita e rientro.
6. Playlist appena creata: ha subito «Rinomina» ed «Elimina».
7. «Cancella» le ricerche e poi app dietro, schermata chiusa, cambio di account.
8. Telefono girato: l'app non riparte, quindi schede, filtri e domande restano. Con un cambio di tema la domanda si chiude, senza danni.
9. Indietro con un menu o un foglio aperto sopra il lettore: si chiude prima quello.
10. «Vai all'album» dalla coda: il lettore si abbassa e la pagina è davanti; sul tablet il pannello resta.
11. Chiave scollegata, sbagliata o annullata a metà: album e artisti restano.
12. Link che non si apre, «Riprova» più volte, scheda lasciata scadere.
13. «Collega AirPods»: Indietro torna alla pagina da cui si è venuti.

**Non verificato:** telefono vero, TalkBack a voce, passaggi con le animazioni ridotte, risposta vera di Spotify, consumo.

## Da guardare sul telefono
1. Apri il link di un brano col titolo lungo: si vedono tutti e due i tasti? Anche sul tablet (D-1).
2. In pausa: coda, tieni premuto un brano, «Riproduci» (D-2).
3. «Togli dalla libreria» su una playlist e **subito** «Annulla», poi aggiorna la Libreria: c'è ancora? Dipende da quanto in fretta Spotify aggiorna il suo elenco.
4. Tablet in orizzontale: pressione lunga su un brano nel pannello della coda.
5. Dispositivi in modalità aereo: «Aggiorna» (D-8).

---

Copia: [REV-COERENZA-D.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-COERENZA-D.md). In `/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-coerenza-d/`:
- [rimedio.diff](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-coerenza-d/rimedio.diff) (D-1, D-2, D-3; due dei tre file hanno gli a capo di Windows)
- [RompiCoda.kt](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-coerenza-d/RompiCoda.kt), [RompiLibreria.kt](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-coerenza-d/RompiLibreria.kt), [RompiGuida.kt](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-coerenza-d/RompiGuida.kt), [RompiScheda.kt](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-coerenza-d/RompiScheda.kt): le mie prove, che scrivono che cosa succede più che controllarlo
- [difetti-rimessi.py](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-coerenza-d/difetti-rimessi.py): i 22 difetti

Nella copia comune non è cambiato niente, a parte `git fetch`.

---

**Orchestratore (23/12, notte):** D-1, D-2 e D-3 ricontrollati nel codice. Tutto all'autore.
