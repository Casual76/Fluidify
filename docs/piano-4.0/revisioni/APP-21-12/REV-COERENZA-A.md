# Revisione della coerenza funzionale, parte A (22/12/2026)

Ramo `origin/t3/fluidify-coerenza-21-12`, da `132f555b` a `9a464b4a`. Copia: [REV-COERENZA-A.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-COERENZA-A.md)

## Giudizio: da correggere prima di unire

Due difetti bloccano, tutti e due piccoli da correggere:

1. **Quando la Libreria non si carica, «Esci» non esiste più in nessun posto dell'app.** È stato tolto da Home e Libreria perché «c'è nelle Impostazioni», ma lì la riga compare solo se la Libreria è caricata.
2. **«Togli dalla libreria» e «Aggiungi alla libreria» da Home e Libreria fanno sparire tutta la pagina.** Compare una rotella, poi si torna in cima, senza filtro e senza ricerca. E un «Annulla» veloce può sembrare non aver funzionato.

Il resto regge:
- le voci dei menu fanno quasi sempre quello che dicono;
- Rinomina ed Elimina sono solo sulle playlist proprie;
- le domande di conferma funzionano.

Altri dodici difetti possono aspettare. L'unione con il ramo dei testi ha 4 conflitti, due prove che cadranno e tre frasi che si contraddicono.

Percorsi: `ui/…` = `app/src/main/java/dev/lelonio/square/ui/…`, righe di `9a464b4a`. **Certo** = si vede dal codice. Niente è stato provato su un telefono.

---

## Difetti che bloccano

### CA-1 · «Esci» irraggiungibile quando la Libreria non si carica (F-14, G1-06) · alta · certo

`ui/settings/SettingsScreen.kt:178, 683`; `ui/home/HomeScreen.kt:258-276`; `ui/library/LibraryScreen.kt:262-279`

**Passi.** Sei dentro, non hai download, e la Libreria non arriva (Spotify rifiuta la sessione, o la rete non va). Home mostra l'errore con «Riprova» e «Impostazioni». Apri Impostazioni → Account.

**Che cosa si vede.** «Non collegato, Accedi per riprendere», e nessun tasto «Esci». La riga è dentro `if (ready != null && …)`, e `ready` c'è solo con la Libreria caricata. Prima «Esci» era proprio nella pagina d'errore, ed era l'unica uscita in quello stato. Resta un giro nascosto: Account → rivedi la guida → Avanti → «Accedi con Spotify».

**Stessa causa, altri due casi:**
- Annulli l'accesso nel browser: Home dice «Accesso annullato» senza «Accedi con Spotify», che compare solo dopo «Riprova». La guida nuova promette «Puoi accedere anche dopo, dalla Home».
- La domanda «Uscire?» è aperta e la sessione cambia sotto: la riga sparisce, e la domanda con lei.

**Rimedio.** Mostrare la riga quando si è dentro (`viewModel.signedIn`, già aggiunto da questo ramo). Nella pagina d'errore, se non si è dentro, mettere «Accedi con Spotify».

**Le prove nuove non lo vedono.** `TransientSettingsEntryTest` controlla che «Esci» *non* ci sia in Home. `SettingsPagesUiTest` apre le Impostazioni solo con la Libreria pronta. Da aggiungere (`show` deve accettare lo stato):

```kotlin
/** Deve cadere oggi: con la Libreria non caricata «Esci» è solo qui. */
@Test fun theWayOutIsThereWhenTheLibraryDidNotLoad() {
    show(SettingsPage.Account, state = MainViewModel.UiState.Failed("No network"), signedIn = true)
    reach(word(R.string.log_out))
    compose.onNodeWithText(word(R.string.log_out)).performClick()
    compose.onNodeWithText(word(R.string.log_out_keeps)).assertIsDisplayed()
}
```

### CA-2 · Togliere o aggiungere alla libreria svuota la pagina che si guarda (F-7) · media · certo

`ui/MainViewModel.kt:2436-2454` (`setInLibrary` chiama `refresh()`), `:2101-2104`, `:2138`; `ui/library/LibraryScreen.kt:252-260, 291-292, 380-381`; `ui/home/HomeScreen.kt:248-256, 283, 345`

**Passi.** Libreria, filtro «Album», scorri in basso, tieni premuto un album → «Togli dalla libreria». Uguale in Home.

**Che cosa si vede.** Una rotella a tutta pagina. Al ritorno sei in cima, il filtro è «Tutto» e la ricerca è vuota. Con «Annulla» succede di nuovo.

**È un passo indietro.** Prima «Elimina» su una playlist altrui toglieva solo quella riga.

**«Annulla» veloce (probabile, con rete lenta).** Se la Libreria si sta ancora rileggendo, `refresh()` riusa quella lettura. La playlist è di nuovo tua su Spotify, ma la lista mostrata è quella vecchia. `PlaylistEdits` ha la protezione apposta; questa strada non la usa.

**Rimedio.** Cambiare solo la riga, passando dalla protezione di `PlaylistEdits`, e rileggere senza passare da `Loading`.

**Prova da aggiungere**, che deve cadere oggi. Due playlist e una rootlist finta lenta:
1. dopo `setInLibrary(uri, false)` lo stato non diventa mai `Loading`;
2. dopo `setInLibrary(uri, true)` durante la rilettura, alla fine la playlist c'è.

---

## Difetti che possono aspettare

| n. | gravità | dove | che cosa succede | rimedio | certezza |
|---|---|---|---|---|---|
| CA-3 | media | `ui/MainViewModel.kt:2416-2417, 1411-1417, 1517` | **Voce sbagliata su album e artisti.** Se l'elenco non è arrivato, un album già salvato offre «Aggiungi alla libreria» e un artista seguito «Segui». Caso sicuro: «Scollega» la chiave. Album e artisti **spariscono subito** dalla Libreria, mentre la domanda dice «potrebbero non aggiornarsi più» | Tenere nullo l'elenco finché non è letto; rileggerlo dopo «Scollega» | certo |
| CA-4 | media | `ui/SquareApp.kt:1105` | **La stessa playlist ha due menu.** Senza rete, in Libreria c'è «Fissa in alto» e nella pagina no (prima c'era). Aperta da un link prima della Libreria, senza chiave: nella pagina mancano Rinomina ed Elimina, o «Togli dalla libreria» | `page.saved ?: known.saved`, `page.mine ?: known.mine` | certo |
| CA-5 | media | `ui/library/PlaylistScreen.kt:1108, 2207` | **«Condividi» in alto su «Brani che ti piacciono» manda un link sbagliato**: `open.spotify.com/user/collection`. Su «Brani scaricati»: `…/tracks/tracks`. Ho eseguito la funzione vera. Era noto solo per i file del telefono | Togliere il tasto sulle raccolte dell'app, come fa il «…» | certo |
| CA-6 | media | `ui/search/HistoryRemoval.kt:63`; `ui/SquareApp.kt:1560` | **«Cancella» le ricerche può non cancellare.** Ora si scrive dopo 5 secondi, e il conto si ferma se l'app non è davanti. Tocchi «Cancella», blocchi il telefono, Android chiude l'app: le ricerche tornano | Scrivere anche quando l'app va dietro | certo che resta in sospeso; probabile il ritorno |
| CA-7 | media | testi `onboarding_key_intro`, `library_needs_app`, `disconnect_key_keeps`, `web_api_expired_body` | **La guida dà ancora un motivo non vero per la chiave** | vedi «Incoerenze rimaste» | certo nel codice |
| CA-8 | bassa | testo `log_out_keeps` | Non dice che escono anche la chiave personale e l'orologio, e che si perde l'ordine delle playlist. «Ascolti recenti» si confonde con la cronologia, che invece resta | «I download e la cronologia restano. Si cancellano playlist fissate e ultimi ascolti della Home; escono anche la chiave personale e l'orologio.» | certo |
| CA-9 | bassa | testo `track_not_on_phone` | Con rete lenta dice «Torna online per ascoltarlo», ma sei online | Una frase per la rete lenta, o solo «Non è scaricato.» | certo |
| CA-10 | bassa | testo `link_failed`; `ui/SquareApp.kt:1214` | «Controlla la rete» anche se il brano non esiste più, se non hai fatto l'accesso o se la modalità offline l'hai accesa tu | «Non è stato possibile aprire il link.» | certo |
| CA-11 | bassa | `ui/player/DevicePicker.kt:317` | `STB`, il decoder della TV, diventa «Altoparlante» | Metterlo con TV | certo |
| CA-12 | bassa | `ui/airpods/AirPodsMainPage.kt:71-79` | L'avviso «controlli non validati per questa versione» porta a «Collega AirPods», dove non c'è niente da fare | Rendere toccabile solo l'avviso su coppia o verifica | certo |
| CA-13 | bassa | testo `permissions_main_sign_in` | Tace tre permessi: leggere che cosa ascolti, seguire persone e artisti, modificare i dati dell'account | Aggiungerli, o scrivere «tra cui» | certo |
| CA-14 | bassa | `download/DownloadService.kt:203`; `data/LanguageStore.kt:68` | F-37 non cambia niente su Android 12 e precedenti: tutta la notifica resta nella lingua del telefono | Leggere i testi con `language.wrap(...)` | certo |

---

## Le azioni, posto per posto

Nomi come si leggono oggi. Il ramo dei testi ne cambia alcuni: «Elimina download», «Togli dalla playlist», «Fissa».

### Brano

Lista unica, in quest'ordine:
1. Riproduci
2. Aggiungi alla coda
3. Aggiungi a una playlist
4. Vai all'album
5. Vai all'artista (uno per nome)
6. Scarica / Tieni anche da solo / Rimuovi download
7. Condividi
8. Copia link
9. Togli dalle ricerche recenti
10. Rimuovi dalla playlist

| posto | pressione lunga | «…» | che cosa manca, e se è giusto |
|---|---|---|---|
| Home | sì | no | lista intera |
| Cerca, risultati | sì | sì, stessa lista | lista intera |
| Ricerche recenti | sì | sì, stessa lista | in più «Togli dalle ricerche recenti» |
| Playlist propria | sì | no | in più «Rimuovi dalla playlist», a lista caricata |
| Playlist altrui, di Spotify, collaborativa | sì | no | niente «Rimuovi»; in una collaborativa non si dice perché |
| «Brani che ti piacciono» | sì | no | niente «Rimuovi»: si toglie dal cuore |
| Album | sì | no | niente «Vai all'album», giusto |
| Artista | sì | no | niente «Vai all'artista» per quello della pagina, giusto |
| Brani scaricati | sì | no | lista intera |
| File del telefono | sì | no | solo Riproduci e coda, giusto |
| Coda | **no** | **no** | tocco, X con «Annulla», trascinamento |
| Cronologia | **no** | **no** | solo il tocco, che suona |
| Statistiche | **no** | **no** | righe solo da leggere |
| Lettore e video | **no** | **no** | comandi propri |
| Scheda di un link o di un amico | — | — | «Riproduci» e «Salva», che apre la scelta delle playlist |

Il «…» su tutte le righe è già deciso per il lavoro sulla grafica: non lo conto come difetto.

| caso | che cosa succede |
|---|---|
| Brano non scaricato, senza rete | Il tocco dice perché. «Riproduci» nel menu resta acceso e ci prova: due risposte diverse |
| Senza rete: «Aggiungi a una playlist», «Vai a…», «Scarica» | Restano accese; il motivo si legge dopo |
| Senza chiave, senza Premium, musica su un altro dispositivo | Stessa lista |
| Episodi | Non arrivano: il catalogo restituisce solo brani |
| Già scaricato con la sua playlist | «Tieni anche da solo»: fa quello che dice |

### Playlist, album, artista

| posto | che cosa si legge | esito |
|---|---|---|
| Playlist propria | Condividi, Copia link, Fissa, Rinomina, Elimina | giusto |
| Playlist altrui, collaborativa o di Spotify, in libreria | Togli dalla libreria, Condividi, Copia link, Fissa | CA-2 |
| Playlist non in libreria | Aggiungi alla libreria, Condividi, Copia link | CA-2 |
| Album | Togli o Aggiungi, Condividi, Copia link, Fissa se salvato | CA-2, CA-3 |
| Artista | Segui o Non seguire più, Condividi, Copia link | CA-3; niente Fissa, scelta dichiarata |
| Preferiti, scaricati, file del telefono | solo Fissa | giusto; ma CA-5 in alto nella pagina |
| Pagina, tasto «…» | come sopra, più coda e «Aggiungi tutto…» a lista completa | CA-4 |
| Playlist vuota | niente coda né «Aggiungi tutto» | giusto, senza dirlo |
| Ricerche recenti | come sopra, più «Togli dalle ricerche recenti» | giusto |
| Senza rete | spariscono Togli, Aggiungi, Rinomina, Elimina | giusto, senza dirlo |

---

## Le voci della mia parte

| voce | esito |
|---|---|
| F-7, G1-03 | Fatta. Apre CA-2 e CA-4 |
| F-8, G1-11 | Fatta nei menu; in alto nella pagina resta CA-5 |
| F-9, G1-20, F-31 | Fatte |
| G1-01 | Fatta: il menu scorre, con prova in orizzontale |
| G1-22 | Fatta, anche per TalkBack; frase da correggere (CA-9) |
| G1-25 | Fatta, con «Riprova»; causa a volte sbagliata (CA-10) |
| F-1 | Fatta a metà: il salto funziona, ma in questo ramo sotto «funzionano anche senza» resta la vecchia frase che dice il contrario. Va unito insieme ai testi. Vedi CA-7 |
| G3b-06 | Fatta; dopo un accesso annullato Home non mostra «Accedi» (CA-1) |
| F-6 | Fatta: 12 permessi su 12. CA-13 sulla nota |
| F-19 | Fatta, senza prova |
| F-23, F-24, F-28, F-35, F-36, G3b-18 | Fatte |
| F-37 | Senza effetto dove serviva (CA-14) |
| F-14, G3-03 | **Da correggere**: CA-1. Testo incompleto (CA-8) |
| G1-06 | Fatta nella pagina, ma apre CA-1 |
| G3-21 | Fatta; la frase non dice che cosa si vede (CA-3) |
| G3-04 (telefono) | Fatta: chiede solo se l'orologio ha già brani |
| F-15 (ricerche) | Fatta; CA-6 |
| F-11 | Fatta: tutte e otto le azioni rispondono. Solo la riga senza rete ha una prova |
| F-16 | Fatta. Dubbio da vedere: per un nome utente che non esiste Spotify può rispondere 403, e si leggerebbe «Controlla la rete» |
| F-22 | Fatta, salvo CA-11 |
| F-32 | Fatta. In inglese «This Jam needs Soloist» stona quando non c'è una Jam: meglio «A Jam needs…» |
| F-21 | Fatta per coppia e verifica; di troppo sul blocco di versione (CA-12) |
| F-25, F-26 | Fatte |

---

## Le parole, e l'unione con il ramo dei testi

Ho simulato l'unione con `origin/t3/fluidify-testi-21-12` (`a24975a9`).

**Conflitti (4 file):** `MainViewModel.kt`, `FriendsPanel.kt`, `SettingsScreen.kt`, `I10DiscoveryAccessUiTest.kt`. Nei primi due va tenuto `ERROR` e tolto `UNSUPPORTED`: la sua frase non c'è più e l'app non compilerebbe.

**Due prove dei testi cadranno (`AppStringsTest`):**
- cinque frasi `effect_quality*` senza più uso, da togliere in otto lingue;
- due eccezioni da togliere: `wf_root_queue_added` e `wf_root_queue_failed`, che ora si usano.

| dove | che cosa si leggerebbe | proposta |
|---|---|---|
| Rimuovi tutti i download | I testi dicono sempre «…e i Brani che ti piacciono non si scaricheranno più»; questo ramo aggiunge «Si spegne anche…». Con l'interruttore acceso è detto due volte; con l'interruttore spento non c'entra | Tenere solo l'aggiunta, che esce quando serve |
| Guida, passo della chiave | «Facoltativo. Ricerca, Home…», il tasto, poi «Facoltativo. Una chiave…» | Togliere il secondo «Facoltativo.» |
| Uscita, in inglese | Domanda «Log out?», tasto «Sign out» | «Sign out?» |

**Piccole differenze:**
- «su questo telefono» contro «su questo dispositivo»;
- «Libreria» maiuscola nelle voci e minuscola negli avvisi;
- virgolette “ ” e « » in due frasi gemelle.

---

## Incoerenze rimaste, non viste né da F né dall'autore

**CA-7 · A che cosa serve la chiave.** `F.md` dice che senza chiave mancano album salvati e artisti seguiti, e i testi nuovi lo ripetono. Il codice li chiede prima alla sessione normale (`ui/MainViewModel.kt:4481, 4580`). `docs/piano-4.0/correzioni/W1b.md` scrive: «Funzionano anche senza la tua app». La revisione dei testi aveva segnato quelle frasi come vere.

Sul telefono la chiave serve per importare gli ascolti recenti, per le descrizioni delle playlist e come riserva. Sull'orologio serve per Album e Artisti.

*Passi:* senza chiave, Libreria → Album. Mi aspetto gli album elencati sotto l'avviso «Aggiungi la chiave personale per vedere… album salvati». **Da vedere sul telefono prima di cambiare i testi.**

**CA-5** è della stessa famiglia. E **«Salva»**, nella scheda di un brano condiviso, altrove si chiama «Aggiungi a una playlist».

---

## Le prove

**Cadrebbero se il difetto tornasse:** liste di azioni, passo della chiave, 12 permessi, note delle Impostazioni, domanda prima di uscire, nomi dei dispositivi, pagine AirPods.

**Limiti:**
- Le prove dei menu passano azioni finte: scambiare Condividi e Copia link in `SquareApp` non farebbe cadere niente.
- La lista è provata con «non si sa», ma la funzione vera non lo dice mai per album e artisti (CA-3).

**Senza prova, e la meritano, in ordine:**
1. `setInLibrary` e `changeLibrary`: riuscita, rifiuto, «Annulla», senza rete, pagina che non si svuota.
2. «Esci» con la Libreria non caricata.
3. `collectionStanding`: elenco non letto → niente voce.
4. «Condividi» assente sulle raccolte dell'app: montare `PlaylistScreen` con `spotify:user:x:collection`.
5. «Cancella» le ricerche e l'app va dietro: devono risultare scritte.
6. Il link che non si apre e il suo «Riprova».

---

## Che cosa ho provato a rompere senza riuscirci

- **«Annulla» due volte**: vale solo la prima.
- **«Annulla» tardi**: scaduta la scheda non si può più premere.
- **Due rimozioni di fila dalla libreria**: due schede, ognuna annulla la sua. Nelle ricerche la seconda conferma la prima, come previsto.
- **«Annulla» senza rete**: lo dice, e niente resta a metà.
- **«Cancella» le ricerche e poi cambio account**: l'altro account non viene toccato.
- **«Annulla» della libreria dopo un cambio di account**: scriverebbe sull'account nuovo, ma bisognerebbe uscire e rientrare con la scheda ancora a schermo. Conviene comunque fissare l'account.
- **Doppio tocco su «Esci», «Scollega», «Elimina»**: agiscono una volta.
- **Conferma dei download o dell'orologio con cambio di account sotto**: si chiude, e una conferma vecchia non passa.
- **Rinomina ed Elimina su album, artisti, preferiti, scaricati**: mai offerte.
- **Playlist senza proprietario noto**: né Elimina né Togli, giusto.
- **Playlist propria eliminata con la pagina aperta**: il menu offre di rimetterla.
- **Brano presente due volte**: usa la posizione esatta, o non offre la voce.
- **Rotazione durante la guida**: il passo resta. Un cambio di tema la fa ripartire dal primo passo, ma era già così.
- **Salto della chiave, Indietro, salto di nuovo**: sempre al passo giusto; un accesso in attesa si annulla.
- **Guida riaperta con la chiave collegata**: «Salta questo passaggio» non compare.
- **Nuovo accesso con la chiave annullato**: quella buona resta.
- **Menu lungo in orizzontale**: scorre.
- **Soglia della nota «schermi larghi»**: identica a quella che ferma la barra.
- **Ritorno da «Collega AirPods»**: alla pagina da cui si è venuti.
- **Frasi nuove**: tutte e 50 in otto lingue, con gli stessi segnaposto.

---

## Da guardare sul telefono

1. Modalità aereo, nessun download, app riaperta: c'è un modo per uscire? (CA-1)
2. Libreria, filtro Album, in fondo: togli un album e poi «Annulla» (CA-2).
3. Senza chiave: Libreria → Album e Artisti. Sono pieni? (CA-7)
4. «Scollega» la chiave e torna in Libreria (CA-3).
5. «Brani che ti piacciono» → Condividi, e apri il link (CA-5).
6. «Cancella» le ricerche, blocca subito, chiudi l'app e riaprila (CA-6).
7. «Copia link» sul Galaxy: il sistema dice che ha copiato?
8. Testo al 200%: «…» di un brano con tre artisti, e la domanda «Uscire?».
9. TalkBack: tieni premuta una tessera della Home, il menu viene letto?
10. Tablet in orizzontale: pressione lunga in Home con il pannello del lettore aperto.

## Come ho lavorato

- **Letti per intero:** le liste di azioni, le ricerche recenti, la guida, la Jam e le prove nuove della mia parte.
- **Letti in parte:** `MainViewModel`, `SquareApp`, `SettingsScreen`, Home, Libreria, pagina della playlist, pagine AirPods, e nell'engine notifiche e menu.
- **Eseguite fuori dal progetto:** le funzioni vere dei link, dei tipi di raccolta e dei nomi dei dispositivi.
- **Non eseguite:** le prove scritte qui sopra, perché niente Gradle.
- **Altre sei lingue:** lette a campione.

Nella copia comune nessun file, ramo o commit è cambiato. Oltre a `git fetch`, la simulazione dell'unione ha lasciato in `.git` qualche oggetto senza riferimenti, che Git pulisce da solo.

---

**Orchestratore (22/12, 07:3x):** CA-1 e CA-2 ricontrollati nel codice. All'autore insieme alla parte B.
