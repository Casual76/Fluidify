# Fluidify, prove notturne sul Tab S9 — notte fra il 5 e il 6 dicembre

Le prove si fanno con la **copia di prova** di Fluidify, senza Alessio e **senza accesso a Spotify**. Si prova solo quello che la copia mostra prima dell'accesso:
- primo avvio;
- Impostazioni, Laboratorio, Informazioni e licenze;
- «Segnala un problema»;
- le 8 lingue;
- il testo grande;
- «Rimuovi animazioni»;
- verticale e orizzontale.

Tutto il resto dei blocchi A e B ha bisogno dell'accesso, del telefono o dell'orologio, e resta per un'altra finestra.

- **Finestra**: dal via dell'engine fino alle **7:00**, con il ripristino concluso **entro le 7:20**. Le prove durano circa **2 ore e 15 minuti**, ripristino compreso, quindi si finisce molto prima.
- **Chi**: **un solo agente GPT-6.2 Sol** sul tablet.

## L'APK

| Cosa | Valore |
|---|---|
| File | `C:\Users\casua\Documents\Fluidify-prove\fluidify-e4-1ef4daa7.apk` (verifica d'integrazione 5, ramo `t3/fluidify-int5`, `1ef4daa7`; unito in `t3/fluidify-4`) |
| SHA-256 | `8c55411757b1e23cde6ab28fed92976ca54b91ce09bae836e2cea8f78304aad9` |
| Pacchetto | `dev.pampa.fluidify.e4`, 2.1.0-beta.7 (31), «Fluidify E4 Test» |
| Firma | chiave di **debug** del PC |
| Contenuto | engine R29, ondata 4, sicurezza di Soloist S8, accesso corretto. Soloist incluso ma **non si accende** (serve la chiave di Alessio) |

## Regole del tablet

- **Utenti.** `--user 0` in ogni comando `pm`, `am`, `cmd`, `install` e `uninstall`. L'utente 150 non si tocca mai.
- **Schermata di blocco.** Prima di cominciare si controlla `isKeyguardShowing`. Se compare la schermata di blocco ci si ferma: niente sblocco, solo il ripristino via adb, e lo si scrive.
- **Avvio.** `device_open`, poi un comando innocuo prima di installare. Alla fine `device_close` e «tablet libero» con l'ora.
- **Mai:**
  - il foglio di condivisione di Android;
  - una scelta in «Apri con»;
  - il tasto di accensione.
- **Nessun tocco su Home, cassetto o launcher.** La copia si apre solo con `am start --user 0 -n dev.pampa.fluidify.e4/<attività principale>`. Se il comando di aggancio di agent-device mostra «Apri con», come è successo sul S25: Indietro, nessuna scelta, si annota e si riapre con il componente esplicito.
- **App di Alessio.** Non si aprono e non si toccano, Fluidify vero (`dev.pampa.fluidify`) compreso. Se se ne apre una: Indietro, fermarsi, scriverlo.
- **Da lasciare come sono:**
  - la seconda pagina vuota della Home;
  - la pagina delle Impostazioni «Stile della barra delle attività» nelle Recenti.

  Nelle Recenti si tocca solo la scheda «Fluidify E4 Test», con uno snapshot prima.
- **Comandi adb:**
  - niente `grep -r`, `find` o `ls -R` sul tablet;
  - gli script con virgolette si scrivono in un file e si lanciano da lì;
  - per contare `/sdcard` basta `ls /sdcard` su un solo livello.
- **Campi di testo.** Si toccano solo i campi della copia di prova, con uno snapshot prima di ogni tocco. Se compare un riquadro di password o di riempimento automatico, lo si chiude con Indietro.
- **Niente accesso a Spotify.** Il pulsante «Accedi» non si tocca: aprirebbe il browser.
- **«Salva in File», «Altre app…» e la preparazione dello ZIP non si premono.** Portano al selettore dei file di Alessio o al foglio di condivisione.
- **Se una prova si blocca, non si improvvisa.** Si annota, KO con la riga di `logcat` o NV con il perché, e si passa alla prova dopo.
  - Se la copia va in crash: una sola riapertura con `am start`. Al secondo crash si salta tutta la parte che la usa.
  - Se il tablet si comporta in modo strano (si blocca, si apre altro): ripristino.

## Il copione

| # | Tempo | Passi | Cosa si guarda |
|---|---|---|---|
| 0 | 10 min | `device_list`, poi `device_open` sul Tab S9 (`R52X50DKRBW`). Un comando innocuo (`getprop ro.product.model`) e `isKeyguardShowing`. **Annotare**: densità e override, `font_scale`, `window_animation_scale`, `transition_animation_scale`, `animator_duration_scale`, `user_rotation`, `accelerometer_rotation`, `ui_night_mode`, tastiera predefinita, lingua del sistema, `stay_on_while_plugged_in`, `peak_refresh_rate` e `min_refresh_rate`, numero di voci in `/sdcard`, versione e date di `dev.pampa.fluidify` se c'è. Verificare che `dev.pampa.fluidify.e4` **non** ci sia. Controllare lo SHA-256 dell'APK e installare con `adb install --user 0` | Fluidify vero intatto, la copia installata accanto |
| 1 | 10 min | **Primo avvio**, prima in verticale poi in orizzontale (rotazione da adb, `settings put system user_rotation`, con l'automatica annotata). Si guardano le pagine dell'introduzione senza toccare «Accedi» | Niente tagliato o sovrapposto, Iris, niente crash (buffer crash di `logcat`) |
| 2 | 15 min | **Impostazioni senza accesso**, in verticale e in orizzontale. Riproduzione: «Continua a suonare se chiudi l'app» **spento di serie** (prima parte di A14). Laboratorio: la riga Soloist c'è, con «Impostazioni di Soloist ›»; **non** si accende. Aspetto: solo da guardare, niente cambi. Una card o un popover dell'engine, se si apre: il primo tocco fuori lo chiude e basta (F8.101) | Testi, bersagli, niente sovrapposizioni |
| 3 | 10 min | **Informazioni e licenze** (A11). Licenze: la riga «Codice sorgente di queste librerie» con il testo dell'allegato alle release, le librerie MPL (Symphonia, priority-queue) e il link alle licenze di Square. **I link non si aprono** | Testi presenti e leggibili |
| 4 | 10 min | **«Segnala un problema»** (A10 ridotta). Scrivere una frase innocua, «prova notturna del tablet», nel campo della copia, con uno snapshot prima. Poi anteprima, «Mostra tutto quello che si invia», esclusione dello screenshot. **Non** premere «Prepara il file ZIP». Chiudere con Indietro | Il foglio regge in verticale e in orizzontale |
| 5 | 30 min | **Le 8 lingue**, dalla lingua **della copia** (non quella del sistema): portoghese, francese, tedesco, spagnolo, turco, hindi, inglese, italiano. Per ognuna: introduzione, Impostazioni, Laboratorio, Informazioni, «Segnala un problema» (A24, A27). Alla fine **italiano** | Portoghese brasiliano («Configurações», mai «Definições» o «ecrã»), francese con «vous», niente frasi in un'altra lingua, niente testo tagliato |
| 6 | 15 min | **Testo grande**: `settings put system font_scale 2.0`. Introduzione, Impostazioni, Laboratorio, Informazioni, «Segnala un problema», in verticale e in orizzontale. Poi `font_scale` al **valore annotato** | Niente parole spezzate o fuori schermo, si scorre |
| 7 | 10 min | **«Rimuovi animazioni»**: le tre scale di animazione a 0 da adb. Introduzione e Impostazioni: il vetro e l'aurora restano fermi, senza movimento decorativo (prova del 4/12 sul tema dell'engine). Poi le tre scale ai **valori annotati** | Nessun movimento decorativo |
| 8 | 10 min | **Tema dell'app**, solo se si cambia dalle Impostazioni della copia senza accesso: chiaro, scuro, nero assoluto. Alla fine il valore di serie | Contrasto, barre di sistema leggibili |
| R | 15 min | **Ripristino.** Lingua della copia in italiano e tema di serie. `adb uninstall --user 0 dev.pampa.fluidify.e4`. Rimettere **identici** ai valori annotati `font_scale`, le tre scale di animazione, la rotazione, il tema del sistema (se toccato), la lingua, `stay_on` e i refresh; `settings delete` solo per quelli che erano null e sono stati scritti. Verificare `/sdcard` e Fluidify vero (versione e date). `device_close`. «Tablet libero alle HH:MM» all'orchestratore dell'engine e a quello di Fluidify | Tablet come all'inizio |

Il ripristino comincia **comunque alle 6:45** se le prove non sono finite.

## Cosa si consegna

In questo file, sotto, una sezione **«Esiti»** con una riga per passo:
- **OK**;
- **KO**: cosa si è visto, lo screenshot in `docs/piano-4.0/prove-notte-tab/` (senza dati personali né notifiche di altre app) e la riga di `logcat` del pacchetto `dev.pampa.fluidify.e4`;
- **NV**, con il perché.

Più gli orari e il ripristino voce per voce. Poi commit e push sul ramo `t3/fluidify-4`, dopo `git pull --ff-only`.

---

## Aggiunta delle 22:4x: Alessio fa l'accesso adesso, una volta sola, poi va a dormire

Alessio ha offerto di fare l'accesso a Spotify sul tablet **adesso, una volta sola**. Quindi si comincia subito e il copione si allarga alle prove che vogliono l'accesso ma non Alessio.

| # | Tempo | Passi | Cosa si guarda |
|---|---|---|---|
| L1 | subito dopo il passo 0 | Volume dei media annotato e portato a **0** per tutta la notte (`cmd media_session volume --stream 3 --get` e `--set 0`). Aprire la copia con `am start`, toccare «Accedi con Spotify». Appena la pagina di Spotify è aperta, avvisare l'orchestratore di Fluidify con `t3_thread_send` al thread `mcp:a84fe69e-f1a4-4f4d-8a8a-7465b7e70e36`: «Tocca ad Alessio: accesso aperto sul tablet». **Non toccare niente e non fotografare.** Controllare ogni 30 secondi, con uno snapshot dell'albero, fino a **15 minuti** | **La prova della correzione LOGIN-E4**: con «Continua nell'app» o con e-mail e password, l'accesso torna nella copia `.e4`. Annotare quale strada ha usato Alessio, se si vede, e se è comparso «Apri con» |
| L2 | 3 min | Chiudere la copia dalle Recenti, solo la sua scheda, e riaprirla con `am start` | L'accesso resta |
| L3 | 25 min | **A6, tablet**, in verticale e in orizzontale: Home, Libreria e Cerca con la posizione delle liste; griglia ed elenco con tocco e pressione lunga, menu con testo grande; pannello laterale del lettore, rotazione, ritorno dal bordo e da impostazioni annidate; un foglio fino al bordo; Libreria con date e pagina. **Niente «nuova playlist»** e niente cambi alla navigazione del sistema | Layout, posizione delle liste |
| L4 | 8 min | **A21, ricerche recenti**, senza cambio di lingua e senza uscire dall'account | Come in A21 |
| L5 | 10 min | **A14, R10** con il volume a 0: interruttore spento di serie, poi acceso, rimozione dalle Recenti (solo la scheda E4), pausa dalla notifica, avvio a freddo. Alla fine **rispegnerlo** | La riproduzione continua o si ferma come scritto (dallo stato della sessione, `dumpsys media_session`) |
| L6 | 15 min | **A26 e A22 sul tablet**, solo se il Wrapped c'è: visore verticale e orizzontale, rotazione a metà storia, chiusura con X, trascinamento e Indietro, testo al 200%; la canzone di una storia in coda (senza file locale e senza PC). **Niente «Condividi»** | Come in A26 e A22 |

**Le regole in più:**
- **Lo Spotify di Alessio non deve cambiare.** Niente salvato, seguito, creato o modificato nella libreria. Se un gesto salva qualcosa, «Annulla» subito, e lo si scrive.
- **Il volume dei media resta a 0** fino al ripristino, poi torna al valore annotato.
- **Se dopo 15 minuti l'accesso non c'è**, i passi L1–L6 sono NV e si fanno i passi 1–8 senza accesso.

**Ordine della notte:** 0, L1, L2, L3, L4, L5, L6, poi i passi 1–8 del copione (con l'accesso fatto valgono lo stesso), poi il ripristino. Con la disinstallazione si cancella anche la sessione di Spotify della copia.

---

## Aggiunta T: altre prove sul tablet con l'accesso già fatto (dopo la notte del 5/12, fino a mercoledì 9/12 alle 7:20)

Alessio ha lasciato il tablet collegato fino a mercoledì mattina, con l'accesso fatto sulla copia `.e4`. Le prove di questa aggiunta sono tutte **senza Alessio** e **senza cambi nella sua libreria di Spotify**. Le fa un agente GPT-6.2 Sol, solo dopo il via dell'engine, e solo dopo che il giro notturno ha chiuso con «tablet libero».

> **Approvata dall'engine** il 5/12 alle 23:1x, **tranne T4**. La modalità aereo, il Wi-Fi e la rete del tablet di Alessio non si toccano: T4 è NV. A ogni fine giro il **volume dei media torna al valore annotato**, e a ogni inizio giro si rimette a 0.

**Stato di partenza.** La copia `.e4` è installata e ha l'accesso: il giro notturno **non** la disinstalla. Il volume dei media è al valore normale di Alessio: in T0 si annota e si mette a 0. Tutto il resto è come nel riferimento dell'engine delle 22:43, o come nel suo ultimo controllo se è più recente.

| # | Tempo | Passi | Cosa si guarda |
|---|---|---|---|
| T0 | 5 min | `device_open`, poi un comando innocuo e `isKeyguardShowing`. Annotare gli stessi valori del passo 0, compreso il volume dei media. Controllare che la copia abbia ancora l'accesso | Accesso presente. Se non c'è: tutto NV, ripristino |
| T1 | 25 min | **A3, solo lettura** (LIBRERIA 1–8 senza la L5): libreria con doppioni (C14), «Vai all'album / all'artista» (L1), la «E» (L7), data d'uscita (L8), pagina artista (L9), ricerca a pagine (L10), ordinamento nelle playlist (L11, **solo** se è una vista locale dell'app: se cambia l'ordine su Spotify, NV). Poi le stesse pagine con `font_scale` 2.0 e ritorno al valore annotato. **Niente L5** (album in una playlist), niente TalkBack | Come in A3 e in `square/LIBRERIA.md` |
| T2 | 20 min | **A4, solo lettura e senza la tua app**: pagina artista (brani top, singoli oltre i primi 10, «This Is», ascoltatori mensili, play), home senza la tua app, testi (LRCLIB, anche una canzone di nicchia), **Canvas** su un brano che lo ha. **Niente** segui/smetti, «+», spunte, crea/rinomina/elimina playlist, amici, Aria, né passaggi con Connect verso altri dispositivi | Come in A4 e in `correzioni/W1b.md` |
| T3 | 25 min | **A5, la parte che si fa sul tablet**, con il volume a 0. C15: 6–8 salti in pausa, poi play fa partire il brano mostrato; avanti e indietro in pausa ripartono dall'inizio. C16: alternare due brani dieci volte. C20: sul primo brano, dopo qualche secondo, «Precedente», poi trascinare a destra sulla copertina e sul mini player per tornare all'inizio; sul secondo, si torna al primo. **Niente C18**, perché i salti molto veloci possono far scattare i limiti di Spotify sull'account di Alessio. Niente C21, file locali, PC né telefonata | Come in A5 e in `correzioni/W1a.md` |
| T4 | — | **NV per decisione dell'engine**: la rete del tablet di Alessio non si tocca. Era la C17 con la modalità aereo: annotare lo stato, poi `cmd connectivity airplane-mode enable` per 5–10 s subito dopo «successivo», poi `disable`, e verificare che la rete torni | Il brano dopo parte quando torna la rete, niente blocchi |
| T5 | 5 min | **Statistiche d'ascolto**, in italiano e in portoghese (lingua della copia), poi di nuovo italiano | Testi, numeri, niente frasi in un'altra lingua |
| TR | 10 min | **Ripristino del giro.** Musica ferma, lingua della copia in italiano, `font_scale` come annotato, **volume dei media al valore annotato in T0**. **La copia resta installata**, con l'accesso. `device_close` e «tablet libero» con l'ora | Tablet come in T0 |

Circa **1 ora e 30 minuti**.

**Le regole sono quelle del copione e di L1–L6**:
- `--user 0`, l'utente 150 non si tocca;
- stop alla schermata di blocco;
- niente foglio di condivisione, «Apri con» o tasto di accensione;
- niente Home né app di Alessio;
- Recenti solo con la scheda E4, dopo uno snapshot;
- niente `grep -r`, `find` o `ls -R`;
- campi solo della copia, con uno snapshot prima;
- **libreria di Spotify di Alessio intatta**: se un gesto salva qualcosa, «Annulla» subito, e lo si scrive.

**Il ripristino finale**, mercoledì entro le 7:20 o prima se Alessio o l'engine lo chiedono:
- `adb uninstall --user 0 dev.pampa.fluidify.e4`, che cancella anche la sessione di Spotify della copia;
- il volume dei media torna al valore annotato al passo L1;
- tutto il resto come nel riferimento delle 22:43;
- infine «tablet libero».


---

## Esiti

Galaxy Tab S9 fisico (SM-X710, Android 17), utente 0. Orari locali (CET). APK E4 2.1.0-beta.7 (31), SHA-256 verificato: 8c55411757b1e23cde6ab28fed92976ca54b91ce09bae836e2cea8f78304aad9.

| Passo | Ora | Esito | Riscontro |
|---|---|---|---|
| 0 | 5/12, 22:46–22:49 | **OK** | Collegamento Device e comando innocuo riusciti. Schermo sbloccato, E4 assente all'inizio. Installazione E4 per l'utente 0 riuscita. L'originale era 2.1.0-beta.7 (31). |
| L1 | 5/12, 22:49–22:51 | **OK** | Volume da 1/15 (scala fine 10) a 0. Pagina accounts.spotify.com aperta nella scheda della copia, orchestratore avvisato. Alle 22:51:10 l'albero era di nuovo di dev.pampa.fluidify.e4, con Home e Libreria e senza il pulsante di accesso. Alessio ha confermato l'accesso. Il percorso scelto non era visibile e «Apri con» non è comparso negli alberi osservati. Durante il passaggio ho usato solo l'albero. |
| L2 | 5/12, 22:51–22:53 | **OK** | Nelle Recenti la copia era «Fluidify E4 Prova». Ho identificato la scheda dall'albero, rimosso solo quella e verificato che fosse sparita. Dopo l'avvio esplicito, sessione ancora attiva, Home, Libreria e chip Wrapped visibili. |
| L3 | 5/12, 22:53–23:07 | **NV** | Home, Libreria e Cerca visitate. In entrambe le orientazioni, cambio griglia/elenco con tocco e menu con pressione lunga. Il menu mostrava entrambe le voci anche con carattere a 2.0. Lettore aperto in verticale, mantenuto alla rotazione, con due colonne visibili in orizzontale. Il titolo apre la pagina di dettaglio e il gesto dal bordo torna a Cerca con la stessa query. Il gesto dal bordo torna alla pagina principale anche da Riproduzione. Le sole etichette visibili non bastano a confermare gli offset delle liste. Date e foglio a bordo non verificati. |
| L4 | 5/12, 23:07–23:18 | **NV** | Due brani di prova riprodotti (sessione E4 PLAYING). Aprendo artista, album e playlist, le tre voci sono apparse nelle ricerche recenti con le etichette; l'artista è risalito al primo posto dopo il tocco. Trascinando l'album a destra, la riga è sparita. Annulla non è stato acquisito in tempo. Dopo il gesto a sinistra il brano è rimasto nelle ricerche, ma l'ordine della coda non è stato verificato. Il comando «Togli dalle ricerche recenti» nel menu ha rimosso la riga anche dopo 5 secondi. Persistenza dopo riapertura, doppia prova album/brano in coda e ordine della riproduzione restano da verificare. |
| L5 | 5/12, 23:18–23:32 | **NV** | Prova a regime riuscita. R10 spento di serie. Su una playlist pubblica, stato PLAYING prima della rimozione dalle Recenti e sessione E4 assente dopo. Con R10 acceso, stato ancora PLAYING e posizione da 36.378 a 94.006 ms dopo la rimozione. Il comando «Metti in pausa» nella notifica E4 ha dato PAUSED (145.738 ms). Il runner ha segnalato l'uscita in primo piano verso il launcher dopo il tocco, ma il servizio E4 ha confermato la pausa. Rimesso R10 su spento. La rimozione durante il primo caricamento da avvio a freddo resta NV. |
| L6 | 5/12, 23:32–23:43 | **KO** | Wrapped disponibile. Il visore si è aperto in verticale, è rimasto aperto alla rotazione e in orizzontale ha mostrato una colonna centrale con fondo a tutto schermo. La pillola ha confermato l'accodamento, è rimasta nel visore con la spunta e risultava disabilitata. **Indietro non ha chiuso il visore** nella storia orizzontale in pausa: dopo il gesto dal bordo e dopo il secondo comando Indietro, il visore era ancora aperto. La X ha chiuso. A carattere 200% si è aperto il visore e il trascinamento dal margine esterno della storia lo ha chiuso. Dimensioni del numero dei minuti e ordine finale della coda NV. L'audio risultava già PLAYING prima della X nella storia messa in pausa durante la prova, quindi non ho isolato il comportamento audio all'accodamento con le storie in avanzamento. [Ritaglio senza notifiche e dati di ascolto](prove-notte-tab/L6-wrapped-dopo-indietro.png). |
| 1 | 5/12, 23:43–23:45 | **NV** | Prima pagina di benvenuto al primo avvio, prima dell'accesso. Dalle Impostazioni ho poi riaperto la guida e percorso le cinque pagine in ciascuna orientazione. Il benvenuto era leggibile in entrambe, con il marchio viola. Dopo l'accesso, l'accento dei controlli seguiva l'ultima copertina. Buffer crash senza righe del processo E4. La palette Iris al primo avvio, prima della copertina, resta NV. |
| 2 | 5/12, 23:45–23:47 | **KO** | Impostazioni percorse in entrambe le orientazioni. R10 spento di serie, tema Sistema. Soloist visibile e spento, ma la voce «Impostazioni di Soloist» indicata dal copione non compare con il selettore spento. Anche il sorgente dell'engine condiziona quel collegamento allo stato acceso. [Ritaglio della sezione sperimentale](prove-notte-tab/2-soloist-spento.png). Nessuna riga specifica nel logcat filtrato sul pacchetto E4 per Lab/Soloist. Nessun popover pertinente si è aperto in questo passo, quindi F8.101 resta NV. |
| 3 | 5/12, 23:47–23:48 | **OK** | Testo dell'allegato ai sorgenti visibile, con la riga Square e il riferimento alla licenza, e «Symphonia, priority-queue — MPL-2.0» nell'elenco. Controllo aggiornamenti «Mai controllato», canale «Stabile». Ho lasciato chiusi tutti i link. |
| 4 | 5/12, 23:48–23:52 | **OK** | Bozza con «prova notturna del tablet», cattura della pagina Informazioni, spunta «Lo screenshot» tolta e anteprima aperta con «Mostra tutto quello che parte». In orizzontale il foglio conservava frase e scelta. Tolta la cattura dalla bozza, cancellata la frase e chiuso con Indietro. |
| 5 | 5/12, 23:53–6/12, 00:19 | **KO** | Visitati Introduzione, Impostazioni, Laboratorio, Informazioni e Segnala un problema in portoghese brasiliano, francese, tedesco, spagnolo, turco, hindi, inglese e italiano, nell'ordine. Le frasi controllate di guida e segnalazione corrispondono alla lingua, incluso «vous» in francese. Nel tema dell'app restano le opzioni inglesi in francese, tedesco, spagnolo, turco e hindi. [Esempio in francese](prove-notte-tab/5-francese-tema-inglese.png). Italiano ripristinato nella copia e `system_locales` ancora `it-IT,en-US`. |
| 6 | 6/12, 00:19–00:21 | **KO** | Con `font_scale=2.0` visitate e osservate tutte e cinque le schermate richieste in verticale e in orizzontale. In verticale, in Informazioni, le sigle dei permessi `user-read-recently-played`, `user-read-playback-state` e `user-modify-playback-state` si spezzano dentro l'ultima parola. In orizzontale le sigle entrano per intero. I controlli delle altre schermate campionate sono rimasti raggiungibili. [Ritaglio a 200% in verticale](prove-notte-tab/6-testo-200-permessi.png). Scala ripristinata a 1.0. |
| 7 | 6/12, 00:21–00:22 | **OK** | Tre scale confermate a zero. Due catture distanziate di almeno tre secondi, sia per Impostazioni sia per la guida, sono risultate identiche nell'area della copia analizzata (0 pixel variati su 589.840, escluse le barre di sistema). Anche il campione delle Impostazioni a scale normali era fermo. Scale riportate a 1/1/1. |
| 8 | 6/12, 00:22–00:23 | **OK** | Chiaro, Scuro e Nero assoluto provati dalla pagina App della copia. Testi e icone delle barre leggibili nei tre campioni stabili. Nero assoluto spento e tema «Sistema» selezionato al termine. |
| R | 6/12, 00:23–00:24 | **OK** | Ripristino verificato voce per voce. La copia `.e4` è rimasta installata con l'accesso, per le prove dei prossimi giorni. La sola scheda E4 è stata rimossa dalle Recenti e Device è stato chiuso. **Tablet libero alle 00:24**. Avvisati entrambi gli orchestratori. |

### Riscontri dal logcat di E4

- L5. `12-05 23:28:23.786 28295 28295 I PlaybackService: task removed while playing: kept alive by the setting`.
- L6. `12-05 23:40:43.861 28295 28295 D WindowOnBackDispatcher: onBackInvoked, callback=androidx.navigationevent.OnBackInvokedInput$createOnBackAnimationCallback$1@fa74c29`. Il log registra il gesto. Il ritaglio mostra il visore ancora aperto dopo Indietro.
- Passo 2. Il logcat filtrato sull'UID di E4 non conteneva una riga specifica su Soloist nella finestra osservata. L'esito riguarda la corrispondenza con il copione a interruttore spento.
- Passo 5. `12-06 00:01:14.464 28295 28295 I VRI[MainActivity]@d8f64d2: performConfigurationChange setNightDimText nightDimLevel=0`. Il log registra il cambio di configurazione. Il ritaglio documenta le voci del tema rimaste in inglese.
- Passo 6. `12-06 00:19:54.238 28295 28295 I VRI[MainActivity]@8f46e91: performConfigurationChange setNightDimText nightDimLevel=0`. Il log registra il cambio di configurazione. Il difetto è visibile nel ritaglio della pagina Informazioni.

### Ripristino del 6 dicembre

| Voce | Verifica finale |
|---|---|
| Copia E4 | Lasciata installata per l'utente 0. Accesso confermato dalla Home della copia e dal chip Wrapped. Lingua dell'app `it`, tema Sistema, Nero assoluto spento, R10 spento. Musica in pausa prima della chiusura. Sessione multimediale E4 assente dopo la rimozione della scheda. |
| Volume multimediale | Inizio 1/15, valore fine Samsung 10. Durante le prove 0. Nel controllo dopo il ripristino 1/15 e valore fine 10. Su questo tablet `cmd media_session volume` rifiuta `--user`. Il controllo della sessione corrente ha confermato l'utente 0 prima di regolare il volume. |
| Schermo | Sbloccato, 1600 × 2560, densità 340, senza override. Rotazione utente 0, rotazione automatica 1. |
| Testo e animazioni | `font_scale` 1.0, `window_animation_scale` 1, `transition_animation_scale` 1, `animator_duration_scale` 1. |
| Tema, lingua e tastiera del sistema | Tema chiaro (`ui_night_mode=1`), `system_locales=it-IT,en-US`, `persist.sys.locale=it-IT`, PixelBoard. |
| Alimentazione, frequenza e termico | `stay_on_while_plugged_in=2`, `peak_refresh_rate=null`, `min_refresh_rate=null`, stato termico 0. |
| Archivio | 87 voci in `/sdcard` all'inizio e alla fine. Assente `agent-device-recording-active.json`. |
| Fluidify originale | Sempre presente per l'utente 0. Versione 2.1.0-beta.7, codice 31, prima installazione 8/9/2026 09:28:57, ultimo aggiornamento 3/12/2026 07:24:55. Valori iniziali e finali identici. |
| Recenti e Device | Rimossa solo «Fluidify E4 Prova». Device chiuso alle 00:24 con tablet acceso e sbloccato. |

Durante il giro ho usato soltanto la copia E4 per le prove in app. La libreria Spotify non è stata modificata. Nessun invio, nessuna preparazione ZIP e nessun uso del foglio di condivisione.

## Esiti dell'aggiunta T

6 dicembre, orari CET. Galaxy Tab S9 fisico (SM-X710), utente 0, copia E4 2.1.0-beta.7 (31). Riferimento del ripristino verificato dall'engine alle 00:24.

| Passo | Ora | Esito | Riscontro |
|---|---|---|---|
| T0 | 00:25–00:29 | **OK** | Device agganciato al Tab S9. `isKeyguardShowing=false`, utente corrente 0. Annotato il volume multimediale a 1/15, valore fine 10, e confermato a 0 dopo la regolazione. Avvio della `MainActivity` di E4 con componente esplicito. Home e Libreria visibili con la sessione Spotify già attiva. |
| T1 | 00:29–00:34 | **KO** | Cambiati i filtri Playlist, Album, Artisti e Download. Provato il cambio griglia/elenco con scorrimento e ritorno alla disposizione iniziale. Il controllo dei doppioni resta NV in assenza di un doppione di riferimento verificabile. Dalla ricerca di «HUMBLE.» erano visibili il badge «E», le due voci «Vai all'album» e «Vai all'artista» e la data «14 aprile 2017» nel menu. «Vai all'album» ha aperto *DAMN.* e il nome di Kendrick Lamar ha aperto la pagina artista. **L9 si ferma qui.** A caricamento concluso, dopo il conteggio degli ascoltatori mensili iniziava direttamente «Brani principali», senza «Ultima uscita». [Ritaglio della sola pagina pubblica](prove-notte-tab/T1-L9-ultima-uscita-assente.png). Restano NV le altre varianti di L1, L7–L9, la ricerca paginata L10, l'ordinamento L11 e il passaggio a testo 200%. |
| T2 | — | **NV** | Giro fermato al KO di T1. |
| T3 | — | **NV** | Giro fermato al KO di T1. |
| T4 | — | **NV** | Esclusa dall'engine. Nessun intervento sulla rete del tablet. |
| T5 | — | **NV** | Giro fermato al KO di T1. |
| TR | 00:34–00:35 | **OK** | Ripristino avviato subito dopo il KO. **Tablet libero alle 00:35**. Avvisati entrambi gli orchestratori. |

### Riscontro dal logcat di E4

`12-06 00:33:07.058 15301 15301 I SquareUi: artist 2YZyLoL8N0Wb9xBt1NhZWg from the gateway: 10 songs, 10/11 albums, 10/23 singles`

Il log conferma che il gateway ha restituito brani, album e singoli per l'artista. La scheda mancante è documentata dal ritaglio. La riga di log non stabilisce se la risposta del gateway includesse il campo «Ultima uscita».

### Ripristino dell'aggiunta T

| Voce | Verifica finale |
|---|---|
| Audio | E4 era in pausa prima della chiusura. Sessione E4 assente dopo la rimozione della scheda. Volume multimediale verificato a 1/15, valore fine dell'altoparlante 10, come in T0. `cmd media_session volume` è stato usato col solo utente corrente 0, verificato prima delle regolazioni, perché il comando non accetta `--user`. |
| Copia E4 | Presente per l'utente 0, versione e date di installazione e aggiornamento identiche a T0. Lingua dell'app `it`. L'accesso è stato verificato in T0 e conservato. |
| Schermo e rotazione | `isKeyguardShowing=false`. Dimensioni fisiche 1600 × 2560, densità 340, senza override. Rotazione utente 0, automatica 1. |
| Testo e animazioni | `font_scale=1.0`. Scale finestra, transizione e durata animatore a 1/1/1. |
| Tema, lingua e tastiera del sistema | Tema chiaro (`ui_night_mode=1`), `system_locales=it-IT,en-US`, `persist.sys.locale=it-IT`, PixelBoard. |
| Alimentazione, frequenza e termico | `stay_on_while_plugged_in=2`, `peak_refresh_rate=null`, `min_refresh_rate=null`, stato termico 0. |
| Archivio | 87 voci in `/sdcard` in T0 e TR. Manifesto `agent-device-recording-active.json` assente in entrambi i controlli. |
| Fluidify originale | Sempre presente per l'utente 0. Versione 2.1.0-beta.7, codice 31, prima installazione 8/9/2026 09:28:57, ultimo aggiornamento 3/12/2026 07:24:55. Valori identici in T0 e TR. |
| Recenti e Device | Rimossa solo la scheda «Fluidify E4 Prova», identificata nello snapshot. Nessun task E4 dopo la rimozione. Le schede delle Impostazioni erano ancora presenti. Device chiuso senza spegnere il tablet e comando legato alla sessione rimosso. |

La prova ha consultato la libreria e aperto contenuti pubblici nella copia E4. Nessuna modifica alla libreria Spotify. La ricerca di prova può comparire nello storico locale della copia.

## Esiti dell'aggiunta T, secondo giro

6 dicembre, orari CET. Galaxy Tab S9 fisico (SM-X710, Android 17), utente 0, Fluidify E4 2.1.0-beta.7 (31). Riferimento del ripristino dell'engine delle 00:36.

| Passo | Ora | Esito | Riscontro |
|---|---|---|---|
| T0 | 00:37–00:38 | **OK** | Device agganciato al Tab S9. `getprop ro.product.model` ha restituito SM-X710, `isKeyguardShowing=false`, utente corrente 0. Annotati i valori nella tabella di TR. Volume multimediale dell'altoparlante da 1/15 (valore fine 10) a 0, confermato. Avvio della MainActivity di E4 con componente esplicito, poi aggancio dello stesso componente. La Home della copia mostrava i mix, Wrapped e Libreria con l'accesso già attivo. |
| T1, L9 | — | **NV** | Il KO sulla scheda «Ultima uscita» è nel primo giro. La ripresa parte da L10. |
| T1, L10 | 00:38–00:40 | **OK** | Con «love», scorrendo nei filtri Brani, Artisti e Album sono comparse decine di risultati, oltre i 10 della prima pagina. Dopo il cambio di query, i risultati visibili sono cambiati con la richiesta. Restano NV il limite di 10 pagine, i doppioni per identità del contenuto e la fine indipendente dei tipi su una ricerca corta. Le prove dello storico appartengono ad A21. |
| T1, L11 | 00:41–00:43 | **OK** | «Ordina» salva la scelta nelle preferenze locali per l'indirizzo della pagina. Su *This Is Daft Punk*, «Titolo» ha riordinato le righe. *This Is Lazza* partiva dall'ordine della playlist e ha conservato «Aggiunti di recente» dopo la rimozione della sola scheda E4 dalle Recenti e l'avvio esplicito. Tornando a *This Is Daft Punk*, il titolo era ancora selezionato prima di rimettere l'ordine iniziale, confermato dopo la riapertura. Ripristinato l'ordine iniziale anche su *This Is Lazza*. La cronologia effettiva delle singole aggiunte resta NV. |
| T1, testo 200% | 00:43–00:46 | **OK** | Con `font_scale=2.0` in verticale, verificati la playlist e il suo menu Ordina, il filtro Playlist in Libreria, il badge «E» nella ricerca e il menu di «HUMBLE.» con «14 aprile 2017» e le due azioni di navigazione. Aperto *DAMN.* con «Vai all'album». La ricerca Brani ha caricato altri risultati durante lo scorrimento. Il controllo C14 con un doppione di riferimento resta NV. `font_scale=1.0` ripristinato e riletto prima di T2. |
| T2 | 00:46–00:51 | **KO** | In Account, «Collega» indicava l'app Web API personale scollegata. Per Daft Punk erano visibili ascoltatori mensili, brani principali, singoli ed EP oltre il decimo e *This Is Daft Punk* come prima playlist. «Riproduci» sulla pagina ha avviato «One More Time», confermato dalla sessione E4. In Home, con i filtri «Per te», «Artisti» e «Novità», trovate anche le sezioni personali richieste. **Testi.** Dopo avere messo in pausa «One More Time», ho avviato «Moonbelt Immolator» dei Cryptic Shift dalla ricerca, aperto il mini player e toccato «Testo». A 0:57 il lettore mostrava ancora il testo di «One More Time» mentre riproduceva «Moonbelt Immolator». [Ritaglio del lettore E4](prove-notte-tab/T2-testo-del-brano-precedente.png). La fonte del testo resta NV. Anche Canvas e gli altri campioni del copione restano NV dopo lo stop. |
| T3 | — | **NV** | Stop al KO di T2. C15, C16 e C20 da provare. |
| T4 | — | **NV** | Esclusa dall'engine. Nessun intervento sulla rete del tablet. |
| T5 | — | **NV** | Stop al KO di T2. Statistiche in italiano e portoghese da provare. |
| TR | 00:52–00:53 | **OK** | Ripristino avviato subito dopo il ritaglio del KO. **Tablet libero alle 00:53**. Avvisati entrambi gli orchestratori. |

### Riscontro dal logcat di E4

`12-06 00:50:53.129 19729 22938 I squarecore: librespot_playback::player: <Moonbelt Immolator> (1556957 ms) loaded in 988 ms (metadata 67 ms, stream 213 ms, key 42 ms, decode 664 ms)`

Il log registra il caricamento di «Moonbelt Immolator». Il controllo della sessione E4 ha poi dato `PLAYING(3)` con metadati «Moonbelt Immolator, Cryptic Shift» alla posizione di 39.430 ms. Il ritaglio a 0:57 mostra il testo del brano precedente. La provenienza del testo va verificata a parte.

### Ripristino del secondo giro

| Voce | Verifica finale |
|---|---|
| Audio | Messo in pausa dal lettore E4 e verificato `PAUSED(2)`. Dopo la rimozione della scheda, il sistema riportava zero sessioni multimediali. Volume tornato a 1/15, valore fine 10 sull'altoparlante. Il controllo dell'utente corrente ha dato 0 prima di entrambe le regolazioni, perché `cmd media_session volume` non accetta `--user`. |
| Copia E4 | Presente per l'utente 0, 2.1.0-beta.7 (31), data di installazione e aggiornamento 5/12/2026 22:49:14. Accesso confermato anche all'avvio dopo L11. Lingua dell'app `it` verificata in TR. |
| Schermo e rotazione | `isKeyguardShowing=false` in T0 e dopo la chiusura di Device. Dimensioni 1600 × 2560, densità 340, senza override. Rotazione utente 0 e automatica 1. |
| Testo e animazioni | `font_scale=1.0`. Scale finestra, transizione e durata animatore a 1/1/1. |
| Tema, lingua e tastiera del sistema | Tema chiaro (`ui_night_mode=1`), `system_locales=it-IT,en-US`, `persist.sys.locale=it-IT`, PixelBoard. |
| Alimentazione, frequenza e termico | `stay_on_while_plugged_in=2`, `peak_refresh_rate=null`, `min_refresh_rate=null`, stato termico 0. |
| Archivio | 87 voci in `/sdcard` in T0 e dopo Device Close. Manifesto di registrazione assente ai due controlli. |
| Fluidify originale | Presente per l'utente 0. Versione 2.1.0-beta.7, codice 31, prima installazione 8/9/2026 09:28:57 e ultimo aggiornamento 3/12/2026 07:24:55, identici in T0 e TR. |
| Recenti e Device | Nelle Recenti rimossa solo la scheda «Fluidify E4 Prova» dopo lo snapshot. Verificata l'assenza del task E4 e la presenza delle Impostazioni. Device chiuso a tablet acceso e sbloccato, con il comando di sessione rimosso. |

La libreria Spotify è rimasta intatta. Le aperture e i due avvii di brani pubblici possono comparire nello storico di E4.

## Esiti dell'aggiunta T, terzo giro

6 dicembre, orari CET. Galaxy Tab S9 fisico (SM-X710, Android 17), utente 0, Fluidify E4 2.1.0-beta.7 (31). Riferimento del ripristino dell'engine delle 00:57.

| Passo | Ora | Esito | Riscontro |
|---|---|---|---|
| T0 | 00:59–01:00 | **OK** | Device agganciato al Tab S9. `getprop ro.product.model` ha restituito SM-X710. `isKeyguardShowing=false`, utente corrente 0. Annotati i valori della tabella di TR. Volume multimediale dell'altoparlante da 1/15 (valore fine 10) a 0, verificato con rilettura. Avvio della MainActivity di E4 con componente esplicito. Home, Libreria e Wrapped visibili con l'accesso Spotify già attivo. |
| T1 | — | **NV** | I riscontri di T1 restano quelli dei giri precedenti. |
| T2, Canvas | 01:01–01:03 | **OK** | In riproduzione su «Espresso» di Sabrina Carpenter, il Canvas occupava lo sfondo del lettore. A 0:10 e 0:17 ho visto due fotogrammi diversi dietro i controlli, restando nella vista Copertina. «Blinding Lights» è servito per cercare un campione e mostrava la copertina statica. |
| T2, altri controlli | — | **NV** | I riscontri di questi controlli, incluso il KO dei testi, restano quelli del secondo giro. |
| T3, C15 | 01:03–01:05 | **OK** | Su *Discovery* di Daft Punk, sei «Successivo» in pausa da «One More Time» a «Superheroes». A ogni salto, titolo del lettore e metadati E4 concordi, sessione `PAUSED` a 0 ms. Play ha avviato «Superheroes» e la posizione è avanzata. Messo in pausa lo stesso brano a 11.733 ms, «Successivo» ha mostrato «High Life» a 0 ms, «Precedente» è tornato a «Superheroes» a 0 ms. Play ha ripreso «Superheroes» dall'inizio. |
| T3, C16 | 01:05 | **OK** | Dieci cambi consecutivi alternando «Superheroes» e «High Life» durante la riproduzione. A ogni cambio lettore e sessione E4 concordi, con stato `PLAYING`. Il controllo comprensivo di snapshot e lettura della sessione ha impiegato da 1,50 a 2,31 s per cambio. Le righe di caricamento campionate mostravano 48–61 ms e `key 0 ms` dalla cache. |
| T3, C20 | 01:05–01:11 | **OK** | Sul primo brano, «One More Time», il tasto «Precedente» ha portato la posizione osservata da 9.297 a 0 ms. Il gesto a destra sul mini player ha riportato lo stesso brano all'inizio e il gesto sulla copertina ha portato la posizione da 72.444 a 0 ms. Sul secondo brano, «Aerodynamic», ciascuno dei due gesti e il tasto «Precedente» hanno riportato al primo. Il controllo a un secondo dal tasto sul secondo brano mostrava già «One More Time» nei metadati, la lettura dopo ha confermato `PLAYING`. Per rendere visibile la copertina di *Discovery* ho spento il Canvas nelle Impostazioni di E4 e l'ho riacceso subito dopo C20, con verifica dell'interruttore. |
| T3, altri controlli | — | **NV** | C18 esclusa dal copione. C21 e le varianti con sorgenti o dispositivi esterni sono fuori da questo giro. |
| T4 | — | **NV** | Esclusa dall'engine. Nessun intervento sulla rete del tablet. |
| T5, italiano | 01:11 | **KO** | Da Libreria si apre «Il tuo mese in musica». Il riepilogo di dicembre si carica in italiano, con navigazione per mese e contatori. Più righe mostrano **«1 ascolti»** al singolare. [Ritaglio della sola etichetta](prove-notte-tab/T5-singolare-ascolti.png). Giro fermato al riscontro. |
| T5, portoghese | — | **NV** | Stop al KO in italiano. La lingua di E4 era ancora `it` e la lingua portoghese resta da verificare. |
| TR | 01:12 | **OK** | Ripristino avviato dopo il ritaglio del KO. **Tablet libero alle 01:12**. Avvisati entrambi gli orchestratori. |

### Riscontri dal logcat di E4

- T2: `12-06 01:02:48.757 25066 26076 I MediaCodec: [c2.qti.avc.decoder] setting surface generation to 25667585`. I fotogrammi del lettore confermano la riproduzione del Canvas.
- C16: `12-06 01:05:38.547 25066 26981 I squarecore: librespot_playback::player: <Superheroes> (237800 ms) loaded in 61 ms (metadata 59 ms, stream 0 ms, key 0 ms, decode 1 ms, from the cache)`.
- T5: `12-06 01:11:25.878 25066 25066 I VRI[MainActivity]@ea0f7e1: ViewPostIme pointer 1`. Il log registra il tocco che apre le statistiche. Per il contatore il riscontro è il ritaglio e l'albero E4. Il sorgente italiano usa `%1$s ascolti` e la schermata usa lo stesso formato anche per il valore 1.

### Ripristino del terzo giro

| Voce | Verifica finale |
|---|---|
| Audio | Riproduzione messa in pausa in E4 e verificata `PAUSED(2)`. Dopo la rimozione della scheda, zero sessioni multimediali. Volume tornato a 1/15 e valore fine 10 sull'altoparlante. `cmd media_session volume` lavora sull'utente corrente, verificato a 0 prima di entrambe le regolazioni. |
| Copia E4 | Presente per l'utente 0, 2.1.0-beta.7 (31), installata e aggiornata il 5/12/2026 alle 22:49:14. Accesso verificato in T0 e conservato. Lingua dell'app `it` riletta in TR. Canvas riattivato e verificato dopo C20. |
| Schermo e rotazione | `isKeyguardShowing=false` in T0 e dopo Device Close. Dimensioni 1600 × 2560, densità 340, senza override. Rotazione utente 0 e automatica 1. |
| Testo e animazioni | `font_scale=1.0`. Scale finestra, transizione e durata animatore a 1/1/1. |
| Tema, lingua e tastiera del sistema | Tema chiaro (`ui_night_mode=1`), `system_locales=it-IT,en-US`, `persist.sys.locale=it-IT`, PixelBoard. |
| Alimentazione, frequenza e termico | `stay_on_while_plugged_in=2`, `peak_refresh_rate=null`, `min_refresh_rate=null`, stato termico 0. |
| Archivio | 87 voci in `/sdcard` in T0 e dopo Device Close. Manifesto `agent-device-recording-active.json` assente in entrambi i controlli. |
| Fluidify originale | Presente per l'utente 0, 2.1.0-beta.7 (31), prima installazione 8/9/2026 09:28:57 e ultimo aggiornamento 3/12/2026 07:24:55. Valori identici in T0 e TR. |
| Recenti e Device | Rimossa solo la scheda «Fluidify E4 Prova» dopo lo snapshot. Verificata l'assenza del task E4 e la presenza delle Impostazioni nelle Recenti. Device chiuso a tablet acceso e sbloccato. `device_list` non riportava dispositivi aperti per il thread e il comando legato alla sessione era stato rimosso. |

La libreria Spotify è rimasta intatta. I brani pubblici riprodotti possono comparire nello storico.

---

## Aggiunta V: verifica delle correzioni sul tablet (APK `b8939123`, fino a mercoledì 9/12 alle 7:20)

Le correzioni dei 7 KO della notte sono in `correzioni/TAB-KO.md` (merge `6c6370c3` in `t3/fluidify-4`). Questo giro le verifica sul Tab S9 e completa le prove rimaste NV. Lo fa un agente GPT-6.2 Sol, **dopo il via dell'engine**, con le stesse regole del copione e di L1–L6. Non serve Alessio. La libreria di Spotify resta intatta. **Niente Condividi**: il foglio di condivisione non si apre, neanche quello dell'engine sopra il visore.

| Cosa | Valore |
|---|---|
| APK | `C:\Users\casua\Documents\Fluidify-prove\fluidify-e4-b8939123.apk` (ramo `t3/fluidify-tab-ko`, `b8939123`) |
| SHA-256 | `8de0595d04f285fec9e709ab9f4e8c16dd324125ee9bc9db6a107678ff69d613` |
| Pacchetto | `dev.pampa.fluidify.e4` 2.1.0-beta.7 (31). Chiave di debug, **la stessa della copia già installata**: si aggiorna sopra e l'accesso resta |

| # | Tempo | Passi | Cosa si guarda |
|---|---|---|---|
| V0 | 8 min | `device_open`, un comando innocuo e `isKeyguardShowing`. Annotare i valori del passo 0 e il volume dei media, poi portare il volume a 0. Verificare lo SHA-256. Controllare che il certificato della copia installata sia quello dell'APK (`dumpsys package` e `apksigner`), poi `adb install -r --user 0 <apk>`. Aprire la copia con `am start` | Aggiornamento riuscito, accesso ancora presente. Se l'accesso si è perso: V1–V8 NV e ripristino |
| V1 | 10 min | **Indietro nel Wrapped** (L6). Storie in verticale e in orizzontale, in avanzamento e in pausa. Poi ruotare mentre la storia è in pausa. Un solo Indietro confermato chiude il visore e riporta alla schermata di sotto. La X chiude. **Niente «Condividi»** | Indietro chiude sempre |
| V2 | 3 min | **Laboratorio** con Soloist spento | La riga di Soloist c'è, senza «Impostazioni di Soloist» (è il comportamento previsto) |
| V3 | 12 min | **Tema nelle 8 lingue**, cambiando la lingua della copia. Pagina App: Sistema, Chiaro, Scuro. Con Scuro, guardare anche il nome e il sottotitolo di Nero assoluto. Alla fine tema di serie e lingua italiana | Tutte le parole del tema sono nella lingua scelta |
| V4 | 6 min | **Permessi al 200%** in Informazioni, in verticale e in orizzontale, scorrendo fino all'ultima riga. Poi `font_scale` al valore annotato | Le parti dei nomi restano intere, a capo solo dopo i trattini |
| V5 | 8 min | **Ultima uscita** (L9). Kendrick Lamar senza cercare fra i brani: la scheda sta sopra «Brani principali» e apre il disco indicato. Aprendo la ricerca fra i brani la scheda sparisce. Ripetere con un artista che ha un'uscita recente | La scheda compare. Per un artista senza dati, annotare quali scaffali arrivano |
| V6 | 10 min | **Testi al cambio di brano** (T2). «One More Time», poi «Moonbelt Immolator» con lo stesso percorso di T2. Poi passare in fretta fra due brani con testo, anche nel pannello laterale in orizzontale | Il testo vecchio sparisce subito, poi compare quello giusto o «Nessun testo» |
| V7 | 5 min | **Statistiche** (T5) in italiano e in **portoghese**, poi di nuovo italiano | «1 ascolto» al singolare. In portoghese niente frasi europee né in un'altra lingua |
| V8 | 15 min | **Le parti rimaste NV**, se c'è tempo:<br>• L4: le ricerche recenti restano dopo aver riaperto la copia; la doppia prova album/brano in coda e l'ordine;<br>• L5: rimozione dalle Recenti durante il primo caricamento da un avvio a freddo, con R10 acceso e poi rispento;<br>• L3: date in Libreria e un foglio fino al bordo;<br>• L6/A26: la grandezza del numero dei minuti con il testo al 200% | Come in A21, A14, A6 e A26 |
| VR | 10 min | **Ripristino del giro.** Musica ferma, lingua italiana, tema di serie, R10 spento, `font_scale` e volume dei media ai valori annotati in V0. **La copia resta installata** con l'accesso. Si chiude solo la sua scheda nelle Recenti, poi `device_close` e «tablet libero» | Tablet come il riferimento dell'engine |

Circa **1 ora e 30 minuti**. Al primo passo fallito il giro si ferma: si scrive il KO e si fa il ripristino.

---

## Esiti dell'aggiunta V

6 dicembre 2026, orari CET. Galaxy Tab S9 fisico (SM-X710, Android 17), utente 0. APK `b8939123`, Fluidify E4 2.1.0-beta.7 (31). Riferimento del ripristino dell'engine delle 01:13.

| Passo | Ora | Esito | Riscontro |
|---|---|---|---|
| V0 | 02:50–02:52 | **OK** | Device agganciato al Tab S9. Modello SM-X710, utente corrente 0, `isKeyguardShowing=false`. Lingua E4 `it`, volume media 1/15, poi 0. SHA-256 dell'APK conforme a quello del copione. `apksigner verify --print-certs` ha restituito lo stesso certificato SHA-256 per l'APK nuovo e la copia installata (`d7a409a3686ee645449d08741e8015af3f2fef436058167b0b86b6003e12497e`). `adb install -r --user 0` riuscito. Avvio della MainActivity esplicita, Home e Libreria aperte con la sessione Spotify conservata. |
| V1 | 02:52–02:55 | **OK** | Un solo comando Indietro di Android ha chiuso il Wrapped in verticale e in orizzontale, in avanzamento e in pausa. Anche dopo la rotazione da orizzontale a verticale a storia ferma, la pausa è rimasta e un solo Indietro ha riportato alla pagina Wrapped con «Andiamo!». La X ha chiuso il visore. La risposta del visore durante un gesto annullato resta NV. |
| V2 | 02:55–02:56 | **OK** | In App → Funzioni sperimentali, Soloist è visibile e spento. La scheda finisce dopo il testo informativo, senza il collegamento «Impostazioni di Soloist». |
| V3 | 02:56–02:59 | **OK** | Letti a schermo le quattro voci del tema e i sottotitoli di Sistema e Nero assoluto in portoghese brasiliano, francese, tedesco, spagnolo, turco, hindi, inglese e italiano, con Scuro selezionato. In francese «Système», «Clair», «Sombre» e «Noir absolu» erano tutte in francese. Dopo ogni cambio `system_locales=it-IT,en-US`. La copia è tornata a `it` e «Sistema» risultava selezionato. |
| V4 | 02:59–03:01 | **OK** | Con `font_scale=2.0`, letti tutti e sei i nomi e le descrizioni dei permessi in Informazioni, in verticale e in orizzontale fino a `playlist-modify-public`. I nomi occupano una riga intera in entrambe le orientazioni, inclusi i tre che si spezzavano dentro l'ultima parola. `font_scale=1.0` ripristinato. |
| V5 | 03:01–03:08 | **OK** | Su Kendrick Lamar, «Ultima uscita» era sopra «Brani principali» e apriva «Super Bowl LIX Halftime Show (Live)», datato 9 febbraio 2025. Nella stessa posizione su Don Toliver apriva «NITROUS», datato 4 dicembre 2026. In entrambe le pagine la scheda è sparita con il campo «Cerca fra i brani» aperto. Il log indica `featured release=false` per Kendrick Lamar e `featured release=true` per Don Toliver. [Uscita di NITROUS del 4 dicembre, Official Charts](https://www.officialcharts.com/chart-news/new-music-friday-slayyyter-sienna-spiro-don-toliver-self-esteem-freya-skye-and-more/) |
| V6 | 03:08–03:17 | **KO** | In verticale, il percorso di T2 «One More Time» → «Moonbelt Immolator» ha mostrato le parole di «Moonbelt Immolator». In *Discovery*, passando da «Digital Love» a «Harder, Better, Faster, Stronger», il lettore mostrava le parole del secondo brano. In orizzontale ho tenuto aperto il pannello Testo e, partendo da «Harder, Better, Faster, Stronger», ho premuto Precedente, Precedente, Successivo, Precedente con intervalli impostati a 650 ms. Il secondo Precedente ha portato la prova anche su «Aerodynamic». Alla fine, il lettore e la sessione indicavano **«Aerodynamic»**, ma il pannello mostrava le parole di **«The Brainwasher»** anche a 0:50. La sorgente del testo e il primo fotogramma dopo il cambio restano NV. [Ritaglio del pannello E4](prove-notte-tab/V6-aerodynamic-testo-brainwasher.png) · [Testo di The Brainwasher, Daft Punk](https://www.daftpunk.com/humanafterall/) |
| V7 | — | **NV** | Giro fermato al KO di V6. |
| V8 | — | **NV** | Giro fermato al KO di V6. |
| VR | 03:17–03:26 | **OK** | Ripristino avviato dopo il ritaglio. **Tablet libero alle 03:26**. Avvisati entrambi gli orchestratori. |

### Riscontri dal logcat di E4

- V5, Kendrick Lamar. `12-06 03:03:04.027 10912 10912 I SquareUi: artist 2YZyLoL8N0Wb9xBt1NhZWg from the gateway: 10 songs, 10/11 albums, 10/23 singles, featured release=false`.
- V5, Don Toliver. `12-06 03:07:08.856 10912 10912 I SquareUi: artist 4Gso3d4CscCijv0lmajZWs from the gateway: 10 songs, 10/10 albums, 10/79 singles, featured release=true`.
- V6. `12-06 03:16:28.491 10912 18227 I squarecore: librespot_playback::player: <Aerodynamic> (212546 ms) loaded in 96 ms (metadata 44 ms, stream 3 ms, key 40 ms, decode 8 ms, from the cache)`. Alle 03:17 la sessione E4 riportava `PLAYING(3)`, `Aerodynamic, Daft Punk`, posizione 33.396 ms. Il ritaglio mostra il brano e il testo di un altro pezzo a 0:50.

### Ripristino dell'aggiunta V

| Voce | Verifica finale |
|---|---|
| Audio | Pausa nella copia confermata da `PAUSED(2)`. Dopo la rimozione della scheda E4, zero sessioni multimediali. Volume media ripristinato a 1/15 (valore fine 10 sull'altoparlante), con utente corrente 0. |
| Copia E4 | Presente per l'utente 0, 2.1.0-beta.7 (31), prima installazione 5/12 alle 22:49:14, ultimo aggiornamento 6/12 alle 02:51:46. Lo SHA-256 del `base.apk` installato coincide con quello del candidato. Accesso verificato dopo l'aggiornamento. Lingua `it` come in V0, tema Sistema, R10 spento. |
| Schermo e rotazione | `isKeyguardShowing=false` anche dopo Device Close. Dimensioni 1600 × 2560, densità 340, senza override. Rotazione utente 0 e automatica 1. |
| Testo e animazioni | `font_scale=1.0`. Scale finestra, transizione e durata animatore a 1/1/1. |
| Tema, lingua e tastiera del sistema | Tema chiaro (`ui_night_mode=1`), `system_locales=it-IT,en-US`, `persist.sys.locale=it-IT`, PixelBoard. |
| Alimentazione, frequenza e termico | `stay_on_while_plugged_in=2`, `peak_refresh_rate=null`, `min_refresh_rate=null`, stato termico 0. |
| Archivio | 87 voci in `/sdcard` in V0 e dopo Device Close. Nessun manifesto di registrazione o file di rivendicazione visibile. |
| Recenti e Device | Due tentativi con gesto di sistema hanno mostrato la Home. Nessun tocco sulla Home. Ho usato `app-switcher` e, dopo lo snapshot, rimosso la sola scheda «Fluidify E4 Prova». La scheda Impostazioni era visibile dopo la rimozione. Device chiuso a tablet acceso e sbloccato. `device_list` non riportava dispositivi aperti per questo thread e il comando di sessione era stato rimosso. |

La libreria Spotify è rimasta intatta. Le ricerche e le riproduzioni della prova possono comparire nello storico.

---

## Aggiunta W: testi, statistiche, parti rimaste e R30 (APK `8b34fdb8`)

Questa aggiunta prova la verifica d'integrazione 6: le correzioni del tablet, la R30 e la correzione di V6, in `INTEGRAZIONE-6.md`, merge `d8f3ba4f`. La fa un agente GPT-6.2 Sol, **dopo il via dell'engine**, con le regole del copione, di L1–L6 e dell'aggiunta V. Alessio non serve. La libreria di Spotify resta intatta. Niente Condividi.

| Cosa | Valore |
|---|---|
| APK | `C:\Users\casua\Documents\Fluidify-prove\fluidify-e4-8b34fdb8.apk` |
| SHA-256 | `41508833c83078e9a58d3067c65500391f7e78c17b16afe2320d81f9de060633` |
| Pacchetto | `dev.pampa.fluidify.e4` 2.1.0-beta.7 (31), chiave di debug, **lo stesso certificato** della copia installata. Si aggiorna con `install -r --user 0`, senza disinstallare |

**Regole nuove dell'engine (6/12, 03:3x):**
- **Niente gesti dai bordi dello schermo**: sono quelli di sistema, che portano a Home e Recenti.
- **Indietro solo con il comando**: `adb shell input keyevent KEYCODE_BACK`, oppure il comando Indietro di agent-device.
- **Le Recenti si aprono solo con il comando dedicato.**
- **Se compare la Home**: ci si ferma, si torna alla copia con `am start --user 0 -n` e lo si annota.

**Lingua:** si cambia solo quella della copia, con `cmd locale set-app-locales dev.pampa.fluidify.e4 --user 0 --locales <xx>`. Mai quella del tablet. Alla fine torna com'era in W0.

| # | Tempo | Passi | Cosa si guarda |
|---|---|---|---|
| W0 | 8 min | `device_open`, un comando innocuo, `isKeyguardShowing`. Annotare i valori, la lingua della copia (`cmd locale get-app-locales`) e il volume, che va a 0. Controllare SHA-256 e certificato, poi `install -r --user 0`, poi `am start` | Aggiornamento riuscito, accesso ancora presente |
| W1 | 10 min | **V6 di nuovo.** «One More Time», poi «Moonbelt Immolator». Poi 4–5 cambi rapidi fra brani con testo, nel pannello laterale in orizzontale e nel lettore a schermo intero in verticale. Ripetere il caso di «Aerodynamic» e «The Brainwasher», se sono raggiungibili con lo stesso percorso | Il testo è sempre quello del brano che suona, oppure «Nessun testo» |
| W2 | 5 min | **V7, statistiche**: italiano, poi portoghese nella lingua della copia, poi di nuovo la lingua annotata | «1 ascolto» al singolare. In portoghese niente frasi europee e niente frasi in un'altra lingua |
| W3 | 8 min | **R30: «Annulla» in basso.** Togliere una ricerca recente dal menu «…» della riga: l'avviso con «Annulla» sta in basso, sopra il mini player o la pillola, e con la tastiera aperta sta sopra la tastiera. «Annulla» rimette la voce al suo posto. Un avviso solo informativo, se capita, sta in alto. In verticale e in orizzontale | Posizione degli avvisi, niente sovrapposizioni |
| W4 | 15 min | **V8, le parti rimaste NV**: <br>• L4: le ricerche recenti restano dopo aver riaperto la copia; la doppia prova album/brano in coda e l'ordine;<br>• L5: rimozione dalle Recenti **solo con il comando** durante il primo caricamento da avvio a freddo, con R10 acceso, poi rispento;<br>• L3: date in Libreria e un foglio fino al bordo;<br>• A26: grandezza del numero dei minuti a testo 200%, poi testo come prima | Come in A21, A14, A6 e A26 |
| WR | 10 min | **Ripristino.** Musica ferma. Lingua della copia com'era in W0, tema di serie, R10 spento, `font_scale` e volume ai valori annotati. La copia **resta installata** con l'accesso. Si toglie solo la scheda E4 dalle Recenti (aperte con il comando), poi `device_close` e «tablet libero» | Tablet come nel riferimento dell'engine |

Circa **1 ora e 10 minuti**. X6 si fa per ultimo, prima di XR. Al primo passo fallito ci si ferma, si annota il KO e si ripristina.

---

## Esiti dell'aggiunta W

6 dicembre 2026, orari CET. Galaxy Tab S9 fisico (SM-X710, Android 17), utente 0. APK `8b34fdb8`, Fluidify E4 2.1.0-beta.7 (31). Riferimento dell'engine delle 03:27.

| Passo | Ora | Esito | Riscontro |
|---|---|---|---|
| W0 | 05:31–05:34 | **OK** | Device agganciato al Tab S9. Modello SM-X710, utente corrente 0, `isKeyguardShowing=false`. Lingua E4 `it` e volume media 1/15 (valore fine 10), portato a 0 e riletto. SHA-256 dell'APK conforme al copione. Il `dumpsys package` della sola E4 ha identificato il `base.apk` installato. `apksigner` ha restituito per entrambi lo stesso certificato SHA-256 `d7a409a3686ee645449d08741e8015af3f2fef436058167b0b86b6003e12497e`. `install -r --user 0` riuscito. Avvio della MainActivity esplicita, senza «Apri con». Home, Libreria e Wrapped presenti dopo l'aggiornamento. |
| W1 | 05:34–05:40 | **OK** | Da Daft Punk ho riprodotto «One More Time», poi ho messo in pausa e avviato «Moonbelt Immolator» dalla ricerca. Entrambi hanno mostrato i loro testi. In verticale, cinque tocchi rapidi tra «Harder, Better, Faster, Stronger» e «Digital Love» in 3,8 s, con i testi corretti nei campioni a caricamento concluso. In orizzontale, quattro tocchi tra gli stessi due brani in 2,2 s. Sul percorso esatto di V6 in *Discovery* (Precedente, Precedente, Successivo, Precedente dal pannello Testo), il lettore è arrivato su «Aerodynamic». Il pannello mostrava «Nessun testo per questo brano» a 0:09 e a 0:49, senza ricomparsa del testo di «The Brainwasher». I tempi includono gli snapshot intermedi. Il controllo del singolo fotogramma durante le transizioni resta NV. |
| W2 | 05:40–05:42 | **KO** | Da Libreria → Statistiche di ascolto, dicembre mostrava «1 ascolto» in italiano. In `pt-BR` erano corretti «Seu mês em música», «Escutas salvas», «1 escuta» e i plurali campionati. Nell'albero Android il pulsante accessibile dell'intestazione resta **«Back to top»**, mentre «Mês anterior», «Mês seguinte» e «Voltar» sono in portoghese. Il nome inglese è esposto nell'albero della copia come etichetta del pulsante. Il ritaglio mostra l'area dell'intestazione. [Ritaglio della schermata E4](prove-notte-tab/W2-statistiche-pt-br-intestazione.png). |
| W3 | — | **NV** | Giro fermato al KO di W2. Posizione dell'avviso R30 e ripristino con «Annulla» da verificare. |
| W4 | — | **NV** | Giro fermato al KO di W2. Restano da verificare ricerche recenti e coda, R10 durante il caricamento a freddo, date e foglio in Libreria, minuti del Wrapped al 200%. |
| WR | 05:42–05:44 | **OK** | Ripristino completato e verificato dopo `device_close`. **Tablet libero alle 05:44**. Avvisati entrambi gli orchestratori. |

### Riscontri di E4

- W1. `12-06 05:39:08.518  5444  8308 I squarecore: librespot_playback::player: <Aerodynamic> (212546 ms) loaded in 47 ms (metadata 45 ms, stream 0 ms, key 0 ms, decode 1 ms, from the cache)`. Il log identifica il brano caricato. Il pannello è stato verificato a schermo.
- W2. `12-06 05:41:15.793  5444  5444 I VRI[MainActivity]@5b3c4e1: performConfigurationChange setNightDimText nightDimLevel=0`. Il log registra il cambio di configurazione. Il riscontro del KO è il nodo osservato nell'albero: `bundleId=dev.pampa.fluidify.e4`, `kind=button`, `visibleToUser=true`, `hittable=true`, `label="Back to top"`, `text=""`, rettangolo `x=0, y=64, 1600×100`. Il sorgente di `FluidScreen` assegna a quel comando `LocalFluidLabels.current.scrollToTop` come descrizione accessibile.

### Ripristino dell'aggiunta W

| Voce | Verifica finale |
|---|---|
| Audio | Riproduzione messa in pausa in E4. Zero sessioni multimediali dopo la rimozione della scheda e dopo la chiusura di Device. Volume media ripristinato a 1/15, valore fine 10. Il comando `cmd media_session volume` usa l'utente corrente, verificato a 0 prima delle regolazioni. |
| Copia E4 | Presente per l'utente 0, 2.1.0-beta.7 (31), prima installazione il 5/12 alle 22:49:14, ultimo aggiornamento il 6/12 alle 05:33:37. Lo SHA-256 del `base.apk` installato coincide con il candidato. Accesso verificato dopo l'aggiornamento. Lingua `it` come in W0, tema Sistema selezionato, R10 spento. |
| Schermo e rotazione | `isKeyguardShowing=false` all'inizio e dopo la chiusura di Device. Dimensioni 1600 × 2560, densità 340, senza override. Rotazione utente 0 e automatica 1. |
| Testo e animazioni | `font_scale=1.0`. Scale finestra, transizione e durata animatore a 1/1/1. |
| Tema, lingua e tastiera del sistema | Tema chiaro (`ui_night_mode=1`), `system_locales=it-IT,en-US`, `persist.sys.locale=it-IT`, PixelBoard. |
| Alimentazione, frequenza e termico | `stay_on_while_plugged_in=2`, `peak_refresh_rate=null`, `min_refresh_rate=null`, stato termico 0. |
| Archivio | 87 voci visibili in `/sdcard` in W0 e dopo Device Close. Nessun manifesto di registrazione o file di rivendicazione rilevato al primo livello. |
| Recenti e Device | Recenti aperte con `app-switcher`. Dopo lo snapshot ho rimosso la sola scheda «Fluidify E4 Prova» con un gesto interno alla scheda. E4 assente, Impostazioni ancora presenti. Device chiuso a tablet acceso e sbloccato, `device_list` senza dispositivi aperti per questo thread. |

Per le verifiche di sistema ho usato `dumpsys` anche fuori dal pacchetto E4, leggendo i soli campi del blocco schermo e dello stato termico. La libreria Spotify è rimasta intatta. I brani di prova possono comparire nello storico.

---

## Esiti dell'aggiunta W, secondo giro

6 dicembre 2026, orari CET. Galaxy Tab S9 fisico (SM-X710, Android 17), utente 0. Fluidify E4 2.1.0-beta.7 (31), APK `8b34fdb8` già installato. W1 e W2 non sono stati ripetuti.

| Passo | Ora | Esito | Riscontro |
|---|---|---|---|
| W0 | 05:47–05:49 | **OK** | Device agganciato al Tab S9. `isKeyguardShowing=false`. Lo SHA-256 del `base.apk` installato era `41508833c83078e9a58d3067c65500391f7e78c17b16afe2320d81f9de060633`, come nel copione. La copia era in italiano (`it`). Ho portato il volume media da 1/15 a 0 e l'ho riletto. La MainActivity esplicita ha aperto Home, con i mix e la scheda Libreria disponibili nella sessione Spotify già attiva. |
| W3 | 05:49–05:57 | **KO** | Da «Altro» su «Moonbelt Immolator», il comando «Togli dalle ricerche recenti» ha mostrato «Annulla» in basso e il tocco ha rimesso la voce nella stessa posizione. In verticale l'avviso lasciava visibili il mini player, il campo e, quando aperta, la tastiera. In orizzontale a tastiera chiusa lasciava libera la barra di ricerca e restava nella colonna di sinistra. **In orizzontale, riaprendo la tastiera con l'avviso già visibile, l'avviso ha coperto il campo di ricerca.** «Annulla» era sopra la tastiera e ha funzionato. Il campo è ricomparso con la tastiera ancora aperta. Avviso solo informativo NV, nessuno osservato prima del KO. |
| W4 | — | **NV** | Giro fermato al KO di W3. Restano da verificare la persistenza delle ricerche e l'ordine della coda, R10 durante il caricamento a freddo, date e foglio in Libreria e il numero dei minuti del Wrapped al 200%. |
| WR | 05:58–06:02 | **OK** | Musica ferma, valori di W0 verificati e rimossa dalle Recenti solo la scheda E4. Device chiuso. **Tablet libero alle 06:02**. |

### Riscontro di W3

- Riproduzione del KO alle 05:57. In orizzontale, aprire «Altro» sulla riga di un brano recente, scegliere «Togli dalle ricerche recenti» e toccare il campo di ricerca mentre «Annulla» è visibile. Il campo sparisce sotto l'avviso quando sale PixelBoard. Toccando «Annulla», la voce torna al suo posto e il campo ricompare. I due ritagli mostrano la stessa zona con la tastiera aperta. [Avviso sopra la tastiera](prove-notte-tab/W3-orizzontale-tastiera-avviso.png) · [Campo visibile dopo Annulla](prove-notte-tab/W3-orizzontale-tastiera-dopo-annulla.png).
- Nel primo tentativo in verticale con tastiera, il runner ha trovato due comandi chiamati «Annulla» e l'avviso è scaduto. Ho rimesso «Moonbelt Immolator» fra i recenti dalla ricerca e l'ho messo in pausa. La voce è passata in cima. Ho ripetuto il controllo usando il comando dell'avviso e la voce è tornata al suo posto. La libreria Spotify è rimasta intatta.

### Ripristino del secondo giro

| Voce | Verifica finale |
|---|---|
| Audio | `PAUSED(2)` per E4 prima della rimozione dalle Recenti. Zero sessioni multimediali dopo la rimozione e dopo `device_close`. Volume media di nuovo a 1/15, valore fine 10 sull'altoparlante. |
| Copia E4 | Presente per l'utente 0, con accesso osservato durante il giro e SHA-256 del `base.apk` identico a W0. Ultimo aggiornamento ancora alle 05:33:37. Lingua E4 `it`, tema «Sistema», «Continua a suonare se chiudi l'app» spento. |
| Schermo e rotazione | In verticale, 1600 × 2560, densità 340 senza override. Rotazione utente 0 e automatica 1 come in W0. `isKeyguardShowing=false` dopo la chiusura di Device. |
| Testo, tema e tastiera | `font_scale=1.0`, tema chiaro (`ui_night_mode=1`), `system_locales=it-IT,en-US`, PixelBoard. Le scale delle animazioni erano 1/1/1 a W0 e non sono state modificate. |
| Frequenza e archivio | `peak_refresh_rate=null` e `min_refresh_rate=null`, modalità attiva 1 a 120 Hz come in W0. Stato termico 0 al ripristino. 87 voci al primo livello di `/sdcard` prima e dopo. |
| Recenti e Device | Recenti aperte con `app-switcher`. Dopo lo snapshot ho rimosso la scheda «Fluidify E4 Prova» con un gesto interno alla scheda. E4 assente, Impostazioni ancora presenti. Dopo `device_close` il tablet era acceso sulle Recenti e la sessione non risultava più aperta. |

---

## Esiti di W4 (terzo giro W)

6 dicembre 2026, orari CET. Galaxy Tab S9 fisico (SM-X710, Android 17), utente 0. Fluidify E4 2.1.0-beta.7 (31), APK `8b34fdb8` già installato. Il giro ha coperto W0, W4 e WR.

| Passo | Ora | Esito | Riscontro |
|---|---|---|---|
| W0 | 06:09–06:11 | **OK** | Agganciato `R52X50DKRBW`. `getprop` ha restituito SM-X710 e `isKeyguardShowing=false`. Il `base.apk` installato aveva SHA-256 `41508833c83078e9a58d3067c65500391f7e78c17b16afe2320d81f9de060633`. Nessuna installazione. Lingua E4 `it`, volume da 1/15 a 0 e riletto. La MainActivity esplicita ha aperto Home con i mix dell'account e Libreria. |
| W4 · L4 | 06:11–06:16 | **OK** | Prima e dopo la chiusura della sola scheda E4, le ricerche recenti avevano lo stesso ordine, a partire da «Moonbelt Immolator», «Discovery», «Daft Punk» e «One More Time». Il trascinamento a sinistra di «Discovery» ha lasciato la coda uguale. Lo stesso gesto su «One More Time» ha aggiunto il brano in testa alla coda e lo ha lasciato tra i recenti. Ho tolto quell'aggiunta manuale e avviato «Moonbelt Immolator» dai recenti. In coda seguivano, nell'ordine, «One More Time», «Espresso», «Blinding Lights», «Get Lucky» e «Around the World». |
| W4 · L5 | 06:16–06:26 | **NV** | R10 era spento. L'ho acceso, ho avviato E4 a freddo e ho usato `app-switcher` e lo snapshot per togliere la sola scheda E4. «petty» ha continuato a suonare (`PLAYING(3)`), ma era già caricato al momento della rimozione. Nel tentativo più rapido con «Lost In Texas» il primo snapshot delle Recenti non dava una posizione sicura per la scheda. Nel tentativo con Play e rimozione a mezzo secondo di distanza, il brano era già stato precaricato. Il caso con rimozione durante il caricamento resta NV. Ho usato il tasto multimediale dopo aver verificato che la sessione destinataria fosse E4 e ho riletto `PAUSED(2)`. R10 spento e riletto a fine passo. |
| W4 · L3 | 06:26–06:37 | **OK** | Da Libreria → Album, data sotto il titolo per «Man’s Best Friend» (29 agosto 2025), «petal» (31 luglio 2026) e «Singular Act I» (9 novembre 2018). La data di «Singular Act I» restava leggibile in orizzontale. In orizzontale il foglio «Segnala un problema» arrivava al bordo inferiore dietro la barretta di navigazione, con il pulsante in fondo interamente visibile. Il comando Indietro ha chiuso il foglio. |
| W4 · A26 | 06:37–06:41 | **OK** | `font_scale=2.0` verificato. Nella storia 4 del Wrapped, tutte le cifre e il separatore erano visibili su una riga, con «minuti ascoltati» intero. Ho visto la stessa storia in pausa prima in orizzontale e poi in verticale, senza tagli del numero o delle parole. Riportato e riletto `font_scale=1.0`. |
| WR | 06:41–06:43 | **OK** | Ripristino verificato. Rimossa solo la scheda E4, volume e rotazione come in W0. `device_close` completato. **Tablet libero alle 06:43**. |

### Riscontri di E4

- Alle 06:19:17.957 `squarecore` ha registrato «petty» `loaded in 367 ms`. Alle 06:19:51.613 `PlaybackService` ha registrato `task removed while playing: kept alive by the setting`. Dopo la rimozione la sessione era `PLAYING(3)`.
- «Lost In Texas» è stato caricato in 369 ms alle 06:22:26.865 nel tentativo con il primo snapshot delle Recenti. All'avvio successivo il log lo dava già caricato dalla cache alle 06:23:50.822, prima del comando Play. La seconda rimozione con musica attiva risulta alle 06:24:32.364. La pausa successiva è stata confermata da `PAUSED(2)`.

### Ripristino del terzo giro

| Voce | Verifica finale |
|---|---|
| Audio | E4 in `PAUSED(2)` prima della rimozione. Zero sessioni multimediali dopo la rimozione e dopo `device_close`. Volume media 1/15, valore fine 10 sull'altoparlante, come in W0. |
| Copia E4 | Presente per l'utente 0, stesso SHA-256 di W0, ultimo aggiornamento alle 05:33:37. Accesso Spotify verificato durante il giro, lingua `it`, tema «Sistema» selezionato e R10 spento. |
| Schermo e rotazione | In verticale, 1600 × 2560, densità 340 senza override. Rotazione utente 0 e automatica 1. Dopo `device_close` schermo acceso e `isKeyguardShowing=false`. |
| Testo, tema e tastiera | `font_scale=1.0`, tema chiaro (`ui_night_mode=1`), `system_locales=it-IT,en-US`, PixelBoard. Scale delle animazioni 1/1/1. |
| Frequenza e archivio | Modalità attiva 1 a 120 Hz, `peak_refresh_rate=null`, `min_refresh_rate=null`, `stay_on_while_plugged_in=2`, stato termico 0. 87 voci al primo livello di `/sdcard` in W0 e in WR. |
| Recenti e Device | Recenti aperte con `app-switcher`. Dopo lo snapshot ho rimosso la sola scheda E4 con un gesto interno alla scheda. E4 assente e Impostazioni ancora presenti. Dopo `device_close`, `device_list` aveva `open=[]` e il comando di sessione era stato rimosso. |

La libreria Spotify è rimasta intatta. I brani riprodotti possono comparire nello storico.

---

## Aggiunta X: verifica della R32 (APK `af63be66`, merge `290deef4`)

Pronta il 6/12 alle 21:26 con l'aggancio della R32 (`610f78c5`, rapporto [R32.md](engine/R32.md), merge `290deef4` su `t3/fluidify-4`). Questo giro verifica che i ripieghi tolti all'aggancio non abbiano riaperto i KO, e prova le novità della R32 (F8.109, F8.116, F8.117, F8.119, F8.120) più X6 (modalità aereo approvata da Alessio). Lo fa un agente **GPT-6.2 Sol xhigh**, **dopo il via esplicito dell'engine**, con le regole del copione, di L1–L6, dell'aggiunta V e dell'aggiunta W (niente gesti dai bordi, Indietro e Recenti solo da comando, lingua della sola copia, stop e `am start` se compare la Home). Alessio non serve. La libreria di Spotify resta intatta. Niente Condividi. **Niente TalkBack acceso sul tablet**: le etichette di accessibilità si leggono dall'albero di agent-device, come in W2.

**Regole di Alessio (6/12, ~12:00 e aggiornamento 16:16, via l'engine), per questo giro e per tutti i prossimi:**
- **Chi fa il giro:** un agente che lavora solo sul dispositivo e non modifica codice è **GPT-6.2 Sol xhigh** (`codex`, `gpt-6.2-sol`, `reasoningEffort: xhigh`).
- **Analisi dei video (aggiornamento 6/12 16:16 — SOLO per i video):** **non lanciare un sottoagente Antigravity/Gemini dentro Sol**. Per analizzare i video registrati, chiamare direttamente **`google/gemini-4-neon`** via API OpenRouter usando `%LOCALAPPDATA%\AgentSecrets\Invoke-WithAgentSecret.ps1` con `-Name OPENROUTER_API_KEY` (**mai** stampare, loggare o salvare la chiave) e lo script verificato:
  ```powershell
  & "$env:LOCALAPPDATA\AgentSecrets\Invoke-WithAgentSecret.ps1" -Name OPENROUTER_API_KEY -Command {
      python "C:\Users\casua\.t3\worktrees\fluid-engine\t3-8663befb\artifacts\liquid-glass\tools\analyze_video_neon.py" `
          --video "percorso\video.mp4" `
          --effort high `
          --prompt "Descrivi cosa succede ed elenca tutti i difetti visivi/UI reali con i secondi esatti."
  }
  ```
  Opzioni utili: `--effort high|xhigh`, `--prompt-file <file.txt>`, `--out <esito.md>`. Se un video supera ~15–20 MB, tagliare la clip o ridurla prima del base64.
- **Notifiche di altre app e `OctarineActivity` (promemoria engine 6/12 17:58):** se comparisse una notifica di un'altra app o la schermata `OctarineActivity` di Google Play Services, **mai toccarla né fotografarla**: tornare subito sulla sola copia `dev.pampa.fluidify.e4` col comando di apertura o avviare il ripristino, e annotarlo.
- **Review visiva di tutta l'app:** l'agente analizza **tutte le immagini e i video raccolti** nel giro, in cerca di incoerenze o difetti visivi **in tutta l'app**, non solo in quello che prova (allineamenti, tagli, contrasto, testi sovrapposti o troncati, colori o vetri fuori posto, salti nelle animazioni). Negli esiti va la sezione **«Difetti visivi in tutta l'app»**: per ogni difetto, dove si vede, il ritaglio o il secondo del video, e quanto è grave. Questi difetti non fermano il giro: il giro si ferma solo al primo KO di un passo.

| Cosa | Valore |
|---|---|
| APK | `C:\Users\casua\Documents\Fluidify-prove\fluidify-e4-af63be66.apk` (sola lettura, 66.597.987 byte, da `af63be66`) |
| SHA-256 | `a119f624d69587fa2b67d91e26b43ee1018165288572696dbd4f4d2faddb0986` |
| Pacchetto | `dev.pampa.fluidify.e4`, `2.1.0-beta.7` (31), chiave di debug, **lo stesso certificato** SHA-256 `d7a409a3686ee645449d08741e8015af3f2fef436058167b0b86b6003e12497e` della copia installata. Si aggiorna con `install -r --user 0`, senza disinstallare |

| # | Tempo | Passi | Cosa si guarda |
|---|---|---|---|
| X0 | 8 min | Come W0, **con** l'aggiornamento: `device_open`, comando innocuo, `isKeyguardShowing`, valori annotati, volume a 0, SHA-256 e certificato, `install -r --user 0`, `am start` | Aggiornamento riuscito, accesso ancora presente |
| X1 | 10 min | **W2 di nuovo, senza ripiego** (F8.119). Statistiche in `pt-BR`, poi `de` e `hi` nella lingua della copia: l'azione accessibile del titolo e due o tre altre etichette dell'engine (Indietro, Chiudi, «Altro», contatori). Poi di nuovo la lingua annotata | «Voltar ao topo» in pt-BR, niente inglese nelle etichette dell'engine; in italiano le parole di prima |
| X2 | 8 min | **Indietro nel Wrapped senza ripiego** (F8.116, come V1): storie in verticale e in orizzontale, in avanzamento e in pausa, rotazione in pausa. Un Indietro confermato chiude il visore. La X chiude | Il visore si chiude al primo Indietro, nelle due aperture di fila |
| X3 | 10 min | **Aspetto nelle 8 lingue senza ripiego** (F8.117, come V3): Sistema, Chiaro, Scuro, Nero assoluto con i sottotitoli. Alla fine tema di serie e lingua annotata | Tutte le parole del tema nella lingua della copia, nessuna in inglese fuori dall'inglese |
| X4 | 5 min | **Riga che si accende** (F8.109): dito fermo su una riga di una lista per circa mezzo secondo, poi sollevato senza muovere; poi un trascinamento veloce che parte da una riga | La riga si accende solo col dito fermo (dopo circa 150 ms); nel trascinamento non lampeggia |
| X5 | 8 min | **W3 di nuovo (F8.120, nella R32).** Togliere una ricerca recente in orizzontale e poi toccare il campo in basso, con l'avviso visibile; poi togliere una ricerca con la tastiera già aperta; ripetere in verticale | L'avviso non copre il campo di ricerca; con poco spazio è su una riga; «Annulla» rimette la voce |
| X6 | 8 min | **T4/C17, modalità aereo: Alessio ha detto sì (6/12, via l'engine alle 11:5x).** Prima annotare `settings get global airplane_mode_on` (deve essere 0), il Wi-Fi acceso e la rete collegata. Con un brano in riproduzione nella copia, toccare «successivo» e subito dopo `cmd connectivity airplane-mode enable`; **al più 10 secondi**, poi `cmd connectivity airplane-mode disable`. Controllare che `airplane_mode_on` torni a 0 e che il Wi-Fi si ricolleghi **entro un minuto**. **Se non si ricollega: stop, nessun altro tentativo, scriverlo subito all'engine.** Un solo tentativo. **Mai Bluetooth, mai le impostazioni della rete**, niente altri comandi di rete | Il brano dopo parte quando torna la rete, senza blocchi né errori fissi; rete del tablet come prima |
| XR | 10 min | **Ripristino**, come WR, più `airplane_mode_on=0` e Wi-Fi collegato riletti. La copia **resta installata** con l'accesso fino a mercoledì 9/12 | Tablet come nel riferimento dell'engine |

Circa **1 ora e 15 minuti** (inclusa l'analisi video e la review visiva finale). X6 si fa per ultimo, prima di XR. Al primo passo fallito ci si ferma, si annota il KO e si ripristina. I KO già noti e non toccati dalla R32 (L5 non coglibile a mano) non si riprovano.

---

## Esiti dell'aggiunta X

6 dicembre 2026, orari CET. Galaxy Tab S9 fisico (SM-X710, Android 17), utente 0. Fluidify E4 2.1.0-beta.7 (31), APK `af63be66`. Il giro si è fermato al secondo caso orizzontale di X5.

| Passo | Ora | Esito | Riscontro |
|---|---|---|---|
| X0 | 21:30–21:32 | **OK** | `isKeyguardShowing=false`, lingua E4 `it`, volume media da 1/15 (valore fine 10) a 0 e riletto. APK da 66.597.987 byte con SHA-256 `a119f624d69587fa2b67d91e26b43ee1018165288572696dbd4f4d2faddb0986`. Il certificato del candidato e della copia preesistente era `d7a409a3686ee645449d08741e8015af3f2fef436058167b0b86b6003e12497e`. `install -r --user 0` riuscito. L'hash del nuovo `base.apk` coincide con quello del candidato. La MainActivity esplicita, aperta con `agent-device`, mostrava i mix dell'account Spotify e la Libreria. |
| X1 | 21:33–21:34 | **OK** | Nelle Statistiche di ascolto l'albero E4 riportava «Voltar ao topo», «Voltar» e «Mês anterior» in `pt-BR`, «Nach oben springen», «Zurück» e «Vorheriger Monat» in `de`, «ऊपर वापस जाएँ», «वापस» e «पिछला महीना» in `hi`. I contatori a uno e a due erano localizzati. Tornata la lingua `it`, ho riletto «Torna all'inizio», «Indietro» e «1 ascolto». |
| X2 | 21:34–21:38 | **OK** | Un solo `back --system` ha riportato ad «Andiamo!» in quattro aperture consecutive, in verticale e in orizzontale, in avanzamento e in pausa. In un'altra apertura la storia 3 è rimasta in pausa ruotando da orizzontale a verticale, poi si è chiusa al primo Indietro. In un'ulteriore apertura ha chiuso anche la X. La rotazione è stata verificata sul display 0 e poi riportata a 0/1. |
| X3 | 21:38–21:41 | **OK** | Con Scuro selezionato, l'albero E4 mostrava Sistema, Chiaro, Scuro, Nero assoluto e i sottotitoli di Sistema e Nero assoluto in `pt-BR`, `fr`, `de`, `es`, `tr`, `hi`, `en`, `it`. `system_locales=it-IT,en-US` confermato durante i cambi. Alla fine ho verificato `it` e «Sistema» selezionato. |
| X4 | 21:41–21:44 | **OK** | Nelle impostazioni App, la riga «Chiaro» si è scurita durante la pressione ferma di 500 ms e prima del cambio di spunta. L'effetto è nell'ordine di un decimo di secondo dal contatto, stimato dal video. «Scuro» ha iniziato a scorrere in un trascinamento verso l'alto di 100 ms senza un lampo osservabile. Tema «Sistema» ripristinato. [Video ritagliato](prove-notte-tab/X4-pressione-e-trascinamento.mp4). |
| X5 | 21:44–21:53 | **KO** | In orizzontale, con l'avviso già aperto, la salita di PixelBoard ha portato il campo sopra la tastiera e l'avviso si è assestato su una riga sopra il campo. «Annulla» ha rimesso «Moonbelt Immolator» in cima con la tastiera ancora aperta. Nel secondo caso, aprire «Altro» a tastiera visibile l'ha fatta chiudere. Anche lo swipe verso destra, che rimuove direttamente la voce, ha chiuso la tastiera prima dell'avviso. Durante l'ingresso dell'avviso a tastiera chiusa, il bordo inferiore si è sovrapposto brevemente al campo. La ripetizione in verticale è NV. [Avviso compatto](prove-notte-tab/X5-orizzontale-avviso-compatto.png) · [Dopo Annulla](prove-notte-tab/X5-orizzontale-dopo-annulla.png) · [Video del secondo caso](prove-notte-tab/X5-orizzontale-tastiera-chiusa.mp4). |
| X6 | — | **NV** | Giro fermato a X5. La modalità aereo è rimasta a 0. |
| XR | 21:53–21:57 | **OK** | Ripristino verificato, rimossa la sola scheda E4. Device chiuso a schermo acceso e sbloccato. Dopo aver rimosso il manifesto residuo della registrazione ho riletto 87 voci visibili e `open=[]`. **Tablet libero alle 21:57:12**, avviso inviato all'orchestratore del Fluid Engine alle 21:57. |

### Riscontri di E4

- X0. All'aggancio era in primo piano `OctarineActivity`. Ho usato il comando di apertura di E4 senza interagire con quella schermata. L'apertura per pacchetto ha portato ad «Apri con», perché E4 espone due attività di avvio. Il primo tentativo con la sola classe ha dato `COMMAND_FAILED`; il formato `pacchetto/classe` in `--activity` ha aperto E4. Il riquadro è rimasto senza selezione.
- X3. Tema con le quattro voci nell'ordine in cui appaiono. `pt-BR`: Sistema, Claro, Escuro, Preto puro. `fr`: Système, Clair, Sombre, Noir absolu. `de`: System, Hell, Dunkel, Reines Schwarz. `es`: Sistema, Claro, Oscuro, Negro puro. `tr`: Sistem, Açık, Koyu, Saf siyah. `hi`: सिस्टम, हल्का, गहरा, शुद्ध काला. `en`: System, Light, Dark, Pure black. `it`: Sistema, Chiaro, Scuro, Nero assoluto. Ho controllato i due sottotitoli nelle descrizioni dei nodi visibili di E4.
- X4. La tinta di «Chiaro» compare a 1,787 s nel video e la spunta cambia a circa 2,20 s. Durante il trascinamento, da 3,594 a 3,652 s, lo sfondo di «Scuro» conserva la stessa luminosità mentre la riga si sposta verso la barra superiore. Il video non marca l'istante di contatto, quindi il ritardo assoluto resta una stima.
- X5. Nel primo tentativo l'avviso è scaduto durante la lettura dell'albero. Ho riportato «Moonbelt Immolator» in cima cercando e aprendo il brano, poi ho verificato «Annulla» con una sequenza più rapida. Nel secondo caso orizzontale ho letto `mInputShown=true` prima del gesto e `false` dopo. Il campo è passato dalla fascia alta (`y=566–668`) al fondo (`y=1450–1552`). Il tocco predisposto per «Annulla» nella posizione compatta ha avviato «One More Time» dopo lo spostamento. Durante XR ho rimesso in pausa e ripristinato e riletto l'ordine «Moonbelt Immolator», «Discovery», «Daft Punk», «One More Time».
- Ho inviato a `google/gemini-4-neon` via OpenRouter soltanto i ritagli video di E4. Il modello ha campionato circa un fotogramma al secondo. Ho verificato la pressione, lo scorrimento e gli artefatti brevi sui fotogrammi originali. Nel primo caso X5 il ritaglio esclude la tastiera e parte del movimento in basso. I fotogrammi allegati a 3,05 s e 3,75 s mostrano il campo intero sopra la tastiera, con e dopo l'avviso.

### Difetti visivi in tutta l'app

| Schermata | Gravità | Riscontro |
|---|---|---|
| Home verticale | Bassa | Nella schermata delle 21:32 il mini player copre parte della seconda riga del titolo «Sabrina Carpenter Mix» e delle lettere di «Stazioni consigliate» nel tratto centrale della pagina. |
| Impostazioni → App | Bassa | Intorno a 4,12 s, mentre la pagina scorre, il titolo della sezione sottostante rimane visibile come una scia scura dietro la barra superiore vicino a Indietro. Il titolo «App» rimane leggibile. [Video](prove-notte-tab/X4-pressione-e-trascinamento.mp4). |
| Cerca in orizzontale | Bassa | All'inizio dello swipe, intorno a 0,80 s, il testo del comando rosso è «Togli dal…» anche mentre il riquadro si allarga. Durante l'ingresso dell'avviso, intorno a 1,45 s, il suo bordo inferiore passa sopra una parte del campo e dell'icona Home. A fine animazione il campo è di nuovo intero. [Video](prove-notte-tab/X5-orizzontale-tastiera-chiusa.mp4). |
| Cerca in orizzontale, avviso scaduto | Bassa | Nel primo tentativo, a 12,364 s del video originale, la voce rimossa ricompare in cima e sparisce entro il fotogramma a 12,389 s. [Due fotogrammi E4](prove-notte-tab/X5-orizzontale-scadenza-fotogrammi.png). |

Ho rivisto anche la schermata Statistiche in portoghese brasiliano, la prima storia del Wrapped in orizzontale e le impostazioni del tema scuro. In quelle schermate non ho rilevato altri tagli o sovrapposizioni.

### Ripristino dell'aggiunta X

| Voce | Verifica finale |
|---|---|
| Audio | E4 in `PAUSED(2)` prima della rimozione. Dopo la chiusura, zero sessioni multimediali. Volume media ripristinato a 1/15, valore fine 10 sull'altoparlante, come in X0. |
| Copia E4 | Presente per l'utente 0, stesso hash del candidato R32 e accesso Spotify mantenuto. Lingua E4 `it`, tema «Sistema» selezionato, «Continua a suonare se chiudi l'app» (R10) spento. |
| Schermo e sistema | 1600 × 2560, densità 340, nessun override osservato. Rotazione utente 0 e automatica 1. `font_scale=1.0`, `night no`, `ui_night_mode=1`, `system_locales=it-IT,en-US`, PixelBoard. Scale delle animazioni 1/1/1, `stay_on_while_plugged_in=2`, `peak_refresh_rate=null`, `min_refresh_rate=null`. Schermo acceso e `isKeyguardShowing=false` dopo il rilascio. |
| Rete e Non disturbare | `airplane_mode_on=0`, Wi-Fi acceso e collegato, `zen_mode=1`, come in X0. |
| Archivio | Recorder fermo. Dopo `device_close` era rimasto il manifesto della registrazione, con il nostro ID di sessione e l'export completato. Ho rimosso quel solo file. `/sdcard` è tornata a 87 voci visibili e 88 includendo quella nascosta, come in X0. |
| Recenti e Device | Aperte le Recenti con `app-switcher`. L'albero ha identificato la scheda «Fluidify E4 Prova». Dopo il gesto interno alla scheda, E4 era assente e le Recenti rimanevano aperte. `device_list` ha confermato `open=[]`. |

La libreria Spotify è rimasta intatta. I brani riprodotti durante la prova e il ripristino possono comparire nello storico.

---

## Aggiunta Y: chiusura X5 verticale, assenza lampo e X6 modalità aereo (APK `b73bc949`, merge `62dc0b54`)

Pronta il 6/12 alle 22:15 dopo gli esiti di Aggiunta X (`0deb049e`) e le due piccole correzioni lato Fluidify (`t3/fluidify-x5-fix`, merge `62dc0b54`, revisione Opus 5.5 high PRONTO PER L'UNIONE): eliminazione del lampo di ~25 ms alla scadenza dell'avviso «Annulla» (`HistoryRemoval.kt`) ed etichette brevi sullo swipe («Elimina» e «Coda», `SearchScreen.kt`).

Nota sul secondo caso di X5: in Fluidify toccare la pagina dei risultati chiude volontariamente la tastiera (`SquareApp.kt:1392-1398`), quindi il caso «rimuovere una ricerca tenendo aperta la tastiera» non si applica; resta valida la sequenza reale «rimuovi → avviso visibile → tocca il campo per far salire la tastiera» (già OK in orizzontale in X5, qui verificata in verticale).

Lo fa un agente **GPT-6.2 Sol xhigh** solo-dispositivo, **dopo il via esplicito dell'engine**, con tutte le regole di Aggiunta X (niente gesti dai bordi, Indietro/Recenti solo da comando, `open` con `--activity dev.pampa.fluidify.e4/dev.lelonio.square.MainActivity` per evitare «Apri con», niente TalkBack, niente Condividi, `zen_mode=1` intatto, mai toccare/fotografare notifiche di altre app o `OctarineActivity`, libreria Spotify intatta, analisi video **solo** via OpenRouter `google/gemini-4-neon` con `Invoke-WithAgentSecret.ps1 -Name OPENROUTER_API_KEY` + `analyze_video_neon.py`, sezione «Difetti visivi in tutta l'app» negli esiti).

| Cosa | Valore |
|---|---|
| APK | `C:\Users\casua\Documents\Fluidify-prove\fluidify-e4-b73bc949.apk` (sola lettura, 66.597.987 byte, da `b73bc949`) |
| SHA-256 | `90173bb13b24fe9496fb10316af2b6a0875e613e09bad828bbe79e4b57493026` |
| Pacchetto | `dev.pampa.fluidify.e4`, `2.1.0-beta.7` (31), chiave di debug, **lo stesso certificato** SHA-256 `d7a409a3686ee645449d08741e8015af3f2fef436058167b0b86b6003e12497e` della copia installata. Si aggiorna con `install -r --user 0`, senza disinstallare |

| # | Tempo | Passi | Cosa si guarda |
|---|---|---|---|
| Y0 | 6 min | `device_open`, primo comando innocuo `agent-device`, `isKeyguardShowing=false`, annota stato (`it`, volume media, rotazione `0/1`, `font_scale=1.0`, `airplane_mode_on=0`, Wi-Fi, `zen_mode=1`, `/sdcard` 87 voci), volume media a 0, verifica SHA-256 APK e certificato uguale, `install -r --user 0`, apertura con `agent-device open --activity dev.pampa.fluidify.e4/dev.lelonio.square.MainActivity` | Aggiornamento riuscito, accesso Spotify conservato, nessun «Apri con» |
| Y1 | 12 min | **X5 verticale + etichetta swipe + zero lampo alla scadenza.** In verticale, nella schermata Cerca (ricerche recenti): (a) registra un breve video dello swipe verso destra su una voce recente e verifica che l'etichetta rossa dica «Elimina» intera (senza «…»); con l'avviso «Annulla» visibile tocca il campo di ricerca in basso per far salire la tastiera: verifica che l'avviso resti sopra il campo senza coprirlo e che «Annulla» rimetta la voce al suo posto; (b) rimuovi di nuovo una voce (poi rimettila se serve per mantenere l'ordine) lasciando scadere i 5 s dell'avviso mentre registri il video: controlla i fotogrammi alla scadenza per confermare che la riga rimossa **non** ricompaia per ~25 ms | Etichetta «Elimina» intera; avviso sopra il campo in verticale + «Annulla» funziona; zero lampo alla scadenza |
| Y2 | 8 min | **X6 / T4 / C17, modalità aereo (approvata da Alessio).** Prima annota `settings get global airplane_mode_on` (deve essere `0`), Wi-Fi acceso e rete collegata. Con un brano in riproduzione nella copia `.e4`, tocca «successivo» e subito dopo `adb -s R52X50DKRBW shell cmd connectivity airplane-mode enable`; **al più 10 secondi** (5–10 s), poi `cmd connectivity airplane-mode disable`. Controlla che `airplane_mode_on` torni a `0` e che il Wi-Fi si ricolleghi **entro un minuto**. **Se non si ricollega entro un minuto: stop immediato, nessun altro tentativo, scriverlo subito all'engine.** Un solo tentativo. **Mai Bluetooth, mai impostazioni di rete** | Il brano successivo parte quando torna la rete, senza blocchi né errori fissi; rete del tablet come prima |
| YR | 8 min | **Ripristino completo**, come XR: musica in pausa (`PAUSED`), lingua `it`, tema «Sistema», R10 spento, volume media al valore di Y0, `airplane_mode_on=0`, Wi-Fi collegato, `zen_mode=1` intatto, rimuovere eventuale manifesto di registrazione residuo così `/sdcard` torna a 87 voci visibili, rimuovere solo la scheda E4 dalle Recenti (`app-switcher`), `device_close` (schermo acceso e sbloccato), `device_list` `open=[]`, avviso «tablet libero» all'engine. La copia `.e4` **resta installata** con l'accesso fino a mercoledì 9/12 | Tablet identico al riferimento dell'engine |

Circa **35–45 minuti** (inclusa analisi video OpenRouter `google/gemini-4-neon` e review visiva di tutta l'app). Y2 (modalità aereo) si fa per ultimo, prima di YR. Al primo passo fallito ci si ferma, si annota il KO e si ripristina.

## Esiti dell'aggiunta Y

Prova del 6 dicembre 2026 sul Galaxy Tab S9 fisico (SM-X710, Android 17, utente 0). Orari locali.

| Passo | Ora | Esito | Riscontro |
|---|---|---|---|
| Y0 | 22:18–22:20 | **OK** | Tablet sbloccato. APK `b73bc949` da 66.597.987 byte, SHA-256 `90173bb13b24fe9496fb10316af2b6a0875e613e09bad828bbe79e4b57493026`. Certificato uguale a quello di E4 già installata (`d7a409a3686ee645449d08741e8015af3f2fef436058167b0b86b6003e12497e`). Volume media 1/15, valore fine 10, portato a 0 e riletto. `install -r --user 0` riuscito alle 22:18:55. Home con contenuti Spotify dopo l'apertura esplicita, senza «Apri con». |
| Y1 | 22:20–22:23 | **OK** | In verticale, «Elimina» è intero sotto il comando rosso. Dopo la rimozione, l'avviso resta sopra il campo con PixelBoard aperta. «Annulla» rimette «Moonbelt Immolator» in prima posizione, con la tastiera ancora aperta. Nel secondo passaggio, «Discovery» resta in prima posizione durante la scadenza, senza ricomparsa della riga rimossa nei fotogrammi acquisiti. [Swipe e Annulla](prove-notte-tab/Y1-verticale-elimina-annulla.mp4) · [Scadenza](prove-notte-tab/Y1-verticale-scadenza.mp4) · [Fotogrammi](prove-notte-tab/Y1-scadenza-fotogrammi.png). |
| Y2 | 22:24–22:25 | **OK** riconnessione e continuità · **NV** avvio differito | «Successivo» durante `PLAYING(3)`, poi un solo ciclo aereo di circa 7,3 s. `airplane_mode_on` era 0 prima del ciclo ed è tornato a 0 dopo `disable`. Wi-Fi ricollegato allo stesso SSID in 3,24 s dal comando `disable`. «Immolation» ha iniziato a suonare prima della perdita della connessione Spotify e avanzava ancora dopo il rientro, da `0:42` a `0:47` nel player, con `PLAYING(3)` ed `error=null` nella sessione E4. Il caso di un brano che attende la rete prima di avviarsi rimane NV. |
| YR | 22:26–22:27:39 | **OK** | Ripristino completato. Rimossa solo la scheda «Fluidify E4 Prova». Tablet libero alle **22:27:39**, coordinamento Fluid Engine avvisato. |

### Riscontri di E4

- Il nome dell'attività nel copione omette `.ui`. Con `agent-device` ho aperto `dev.pampa.fluidify.e4/dev.lelonio.square.ui.MainActivity`, confermata dal manifest installato. Versione `2.1.0-beta.7` (31), account conservato.
- A tastiera aperta, l'etichetta «Annulla» era a y=1364–1413 px e il campo di ricerca a y=1611–1713 px. Dopo il tocco, l'albero mostrava di nuovo «Moonbelt Immolator» in prima posizione e PixelBoard ancora visibile. La stessa voce è stata rimessa al suo posto prima della prova di rete, aprendola dalla ricerca per avviare il brano.
- Ho verificato tutti i 33 fotogrammi consecutivi dal n. 220 al n. 252 della registrazione della scadenza (7,440–7,796 s). Durante la chiusura dell'avviso, da 7,504 a 7,671 s, l'intervallo massimo tra due fotogrammi è stato di 17,55 ms. La prima riga è sempre «Discovery».
- Il log della sola E4 registra il passaggio a «Immolation» alle 22:25:01.579, la perdita della connessione Spotify alle 22:25:02.215, il ritorno della rete visto dall'app alle 22:25:12.033 e `engine connected` alle 22:25:15.717. Il monitor parallelo di stato non è partito perché la shell locale non dispone di `Start-ThreadJob`. Il giro usa le letture prima e dopo, i tempi dei comandi e il log di E4 come riscontro del distacco.

### Difetti visivi in tutta l'app

- **FY-55, riprodotto in verticale.** A tastiera chiusa l'avviso in ingresso scorre brevemente sopra la parte alta del mini player (2,371–2,438 s nella clip della scadenza). Durante l'uscita lo incrocia di nuovo mentre sfuma (circa 7,58–7,65 s). A riposo l'avviso, il player e il campo sono separati. [Clip della scadenza](prove-notte-tab/Y1-verticale-scadenza.mp4).
- **Ricerche recenti con tastiera aperta.** Nello spazio tra mini player e campo rimane visibile una parte del titolo della riga sottostante («Around the World», circa 3,29–3,81 s nella clip montata). Il campo e le icone restano leggibili. [Clip con PixelBoard aperta](prove-notte-tab/Y1-verticale-elimina-annulla.mp4).
- Entrambe le clip E4 sono state analizzate con `google/gemini-4-neon` via OpenRouter. Ho verificato le segnalazioni nei fotogrammi originali. Nei fotogrammi a riposo la copertina e il tasto Home restano visibili, l'avviso è separato dal mini player e «Elimina» resta entro la sua riga. Il messaggio a riposo è leggibile, con contrasto campionato di circa 5,5:1.
- Ho esaminato la lista, lo swipe, l'avviso, il mini player, il campo e il player aperto. L'avanzamento nel player non ha mostrato altri difetti visivi nelle schermate osservate. Le altre schermate restano fuori dalla copertura visiva di Y.

### Ripristino dell'aggiunta Y

| Voce | Verifica finale |
|---|---|
| Copia e audio | E4 lasciata installata per l'utente 0 con l'accesso Spotify, lingua `it`, tema «Sistema» e R10 spento. «Immolation» in `PAUSED(2)` prima della rimozione dalle Recenti, poi nessuna sessione E4. Volume media ripristinato a 1/15, valore fine 10. |
| Schermo e rete | Schermo acceso e `isKeyguardShowing=false`, verticale 1600 × 2560 a 340 dpi, rotazione 0/1, `font_scale=1.0`, PixelBoard e `ui_night_mode=1`. `stay_on_while_plugged_in=2`, frequenze minima e massima a `null`. `airplane_mode_on=0`, Wi-Fi collegato allo stesso SSID con stato `COMPLETED`, `zen_mode=1` intatto. |
| Recenti e archivio | Rimossa solo la scheda E4. Dopo `device_close`, `device_list` mostrava `open=[]`. Recorder fermo. Rimosso soltanto il manifesto di registrazione della sessione corrente. `/sdcard` di nuovo a 87 voci visibili. |

La libreria Spotify è rimasta intatta. I brani riprodotti durante la prova possono comparire nello storico di ascolto.

---

## Aggiunta Z: verifica visiva della R33 (F8.127, F8.131, F8.129 e swipe «Togli», APK `4accadc2`, merge `2adde523`)

Pronta il 7/12 alle 05:32 con l'aggancio della **R33** (`13eab5e8`, rapporto [R33.md](engine/R33.md), merge `2adde523` su `t3/fluidify-4`, revisionata da Opus 5.5 high e Gemini 4 Neon xhigh: entrambe PRONTO PER L'UNIONE). Verifica sul Tab S9 le novità visive della R33 — in particolare **F8.127** (scia scura / striscia verticale dietro la barra superiore durante lo scorrimento vista in X4), **F8.131** (avviso con vetro opaco durante entrata/uscita, testo primario senza titolo e larghezza massima 560 dp centrata sul tablet), **F8.129** (pressione 80 ms sulle righe senza lampo allo scorrimento) e la nuova etichetta breve **«Togli»** (`R.string.remove`) sullo swipe delle ricerche recenti.

Lo fa un agente **GPT-6.2 Sol xhigh** solo-dispositivo, **dopo il via esplicito dell'engine**, con tutte le regole di Aggiunta X e Y (niente gesti dai bordi, Indietro/Recenti solo da comando, `open` con `--activity dev.pampa.fluidify.e4/dev.lelonio.square.ui.MainActivity` per evitare «Apri con», niente TalkBack, niente Condividi, `zen_mode=1` intatto, mai toccare/fotografare notifiche di altre app o `OctarineActivity`, libreria Spotify intatta, analisi video **solo** via OpenRouter `google/gemini-4-neon` con `Invoke-WithAgentSecret.ps1 -Name OPENROUTER_API_KEY` + `analyze_video_neon.py`, sezione «Difetti visivi in tutta l'app» negli esiti).

| Cosa | Valore |
|---|---|
| APK | `C:\Users\casua\Documents\Fluidify-prove\fluidify-e4-4accadc2.apk` (sola lettura, 66.317.880 byte, da `4accadc2`) |
| SHA-256 | `b079047692b2fc211ef5a6766ca121a35a6ecb64d51dc29125fa7f96e39b0132` |
| Pacchetto | `dev.pampa.fluidify.e4`, `2.1.0-beta.7` (31), chiave di debug, **lo stesso certificato** SHA-256 `d7a409a3686ee645449d08741e8015af3f2fef436058167b0b86b6003e12497e` della copia installata. Si aggiorna con `install -r --user 0`, senza disinstallare |

| # | Tempo | Passi | Cosa si guarda |
|---|---|---|---|
| Z0 | 6 min | `device_open`, primo comando innocuo `agent-device`, `isKeyguardShowing=false`, annota stato (`it`, volume media, rotazione `0/1`, `font_scale=1.0`, `airplane_mode_on=0`, Wi-Fi, `zen_mode=1`, `/sdcard` 87 voci), volume media a 0, verifica SHA-256 APK e certificato uguale, `install -r --user 0`, apertura con `agent-device open --activity dev.pampa.fluidify.e4/dev.lelonio.square.ui.MainActivity` | Aggiornamento riuscito, accesso Spotify conservato, nessun «Apri con» |
| Z1 | 10 min | **F8.127 (sfocatura barra superiore durante lo scorrimento) + F8.129 (pressione 80 ms).** In «Impostazioni → App» (in verticale, stesso percorso di X4): registra un breve video di scorrimenti rapidi su e giù e poi una pressione ferma (~500 ms) su una voce del tema seguita da un trascinamento rapido; rimetti «Sistema» se cambiato | Nessuna scia scura o striscia verticale dietro la barra superiore vicino a Indietro durante lo scorrimento; pressione ferma si illumina senza lampo nello scroll |
| Z2 | 10 min | **F8.131 (avviso opaco, max 560 dp centrato su tablet) + etichetta swipe «Togli».** In Cerca (orizzontale e poi verticale): registra un breve video dello swipe verso destra su una ricerca recente verificando l'etichetta rossa **«Togli»** intera; osserva l'avviso «Annulla» in orizzontale sul tablet (centrato nella colonna, largo al massimo 560 dp, testo leggibile, vetro pieno durante entrata/uscita), tocca il campo per far salire la tastiera e verifica che l'avviso non copra il campo e che «Annulla» rimetta la voce al suo posto | Etichetta «Togli» intera; avviso centrato <= 560 dp con vetro opaco e testo leggibile; «Annulla» ripristina la voce |
| ZR | 8 min | **Ripristino completo**, come YR: musica in pausa (`PAUSED`), lingua `it`, tema «Sistema», R10 spento, volume media al valore di Z0, rotazione `0/1`, `airplane_mode_on=0`, Wi-Fi collegato, `zen_mode=1` intatto, rimuovere eventuale manifesto di registrazione residuo così `/sdcard` torna a 87 voci visibili, rimuovere solo la scheda E4 dalle Recenti (`app-switcher`), `device_close` (schermo acceso e sbloccato), `device_list` `open=[]`, avviso «tablet libero» all'engine. La copia `.e4` **resta installata** con l'accesso fino a mercoledì 9/12 | Tablet identico al riferimento dell'engine |

Circa **35 minuti** (inclusa analisi video OpenRouter `google/gemini-4-neon` e review visiva di tutta l'app). Al primo passo fallito ci si ferma, si annota il KO e si ripristina. Nota: FY-55 (breve incrocio dell'avviso in ingresso/uscita) è prevista per la R34 (F8.144), non nella R33, quindi segnalarla solo come già nota se si rivede, non come KO di Z2.

## Esiti dell'aggiunta Z

7/12/2026, Galaxy Tab S9 fisico (SM-X710, Android 17, utente 0). APK E4 R33 `4accadc2`, versione `2.1.0-beta.7` (31). Orari locali CET.

| Passo | Ora | Esito | Riscontro |
|---|---|---|---|
| Z0 | 05:34–05:36 | **OK** | Tablet acceso e sbloccato. E4 in italiano, PixelBoard, verticale 1600 × 2560 a 340 dpi, rotazione 0/1, `font_scale=1.0`, modalità aereo 0, Wi-Fi collegato, `zen_mode=1`, 87 voci visibili in `/sdcard`. Volume media 1/15, portato a 0 e riletto. APK di 66.317.880 byte con SHA-256 `b079047692b2fc211ef5a6766ca121a35a6ecb64d51dc29125fa7f96e39b0132`. `apksigner` ha letto in entrambi gli APK lo stesso certificato SHA-256 `d7a409a3686ee645449d08741e8015af3f2fef436058167b0b86b6003e12497e`. `install -r --user 0` riuscito. Alla prima apertura il runner ha dichiarato successo con Recenti ancora in primo piano. Con il pacchetto come argomento e l'activity completa `dev.pampa.fluidify.e4/dev.lelonio.square.ui.MainActivity` il focus è passato a E4 e la Home ha mostrato i contenuti Spotify dell'account già connesso. Nessun «Apri con». |
| Z1 | 05:36–05:38 | **KO** | **F8.127** riprodotta in verticale su Impostazioni → App. Durante gli scorrimenti rapidi si rivede la scia di testo scuro accanto a Indietro, mentre «App» resta leggibile. **F8.129** osservata nella sua parte comportamentale. «Chiaro» si evidenzia col dito fermo prima della spunta e «Scuro» scorre senza un lampo osservabile. Il valore esatto di 80 ms resta NV. Tema «Sistema» ripristinato. [Scorrimento](prove-notte-tab/Z1-barra-superiore.mp4) · [Fotogrammi](prove-notte-tab/Z1-barra-superiore-fotogrammi.png) · [Pressione e trascinamento](prove-notte-tab/Z1-pressione-e-trascinamento.mp4). |
| Z2 | — | **NV** | Il KO di Z1 ha fatto scattare il ripristino. F8.131, limite di 560 dp, «Togli», «Annulla» con PixelBoard e FY-55 non osservati durante Z. |
| ZR | 05:38:29–05:39:55 | **OK** | Ripristino verificato, rimossa la sola scheda «Fluidify E4 Prova» e chiusa la sessione del pannello Device. **Tablet libero alle 05:39:55**. Notifica «Tab S9 libero alle 05:39 (Aggiunta Z Fluidify R33)» inviata all'orchestratore. |

### Riscontri di E4

- **F8.127.** Nei fotogrammi originali intorno a 1,10–1,16 s una scia orizzontale scura di testo passa dietro Indietro, sopra «VETRO». Intorno a 2,55 s il titolo «Effetti luminosi sulla musica» resta molto visibile sotto il vetro vicino a Indietro. A circa 3,01 s la macchia sopra «Soloist» ricompare nella stessa zona documentata in X4 a 4,12 s. Gli elementi della barra rimangono nitidi. Il KO riguarda il testo scuro visibile durante il transito sotto la barra. Una scia che persista dopo il transito e una striscia verticale autonoma restano NV. [Fotogrammi R33](prove-notte-tab/Z1-barra-superiore-fotogrammi.png) · [Clip X4](prove-notte-tab/X4-pressione-e-trascinamento.mp4).
  - **Analisi causa radice (orchestratore, 7/12 05:51, segnalata all'engine come FY-56):** l'ispezione dei fotogrammi a risoluzione piena di Z1 (`2,55 s` e `3,01 s`) e del codice conferma che **F8.127 (doppia passata senza strisce verticali) funziona**. La fascia scura e il testo scuro che non svanisce in tema chiaro nascono invece dal fatto che Fluidify imposta `MaterialTheme.colorScheme.background = Color.Transparent` (`0x00000000`, RGB nero `(0, 0, 0)`, alpha `0`) in `Theme.kt:147`, e `FluidScrollEdgeStrip` (`FluidScrollEdge.kt:277`) lo passa come `veilColor` allo shader `GlassEdgeBlurSource` (`GlassScrollEdgeShader.kt:265`), che mescola `c.rgb` verso `veilColor.rgb` ignorando l'alfa: il bordo in alto vela quindi verso il **nero puro** invece che verso il fondo chiaro (a `2,55 s`: pagina chiara `y=320` RGB `(223, 220, 228)`, barra `y=80` `(172, 173, 178)`, bordo alto `y=10` `(143, 142, 147)` ≈ `223 × 0,64`). Segnalato a `[Fluid engine v4]` per coordinare la correzione (engine + eventuale lato Fluidify).
- **F8.129.** La pressione ferma comandata su «Chiaro» era di 500 ms. Nel sorgente video il primo fotogramma con la riga scurita è a 1,245 s. Segue il cambio della spunta al rilascio, intorno a 1,74 s. Nel trascinamento verticale da «Scuro», comandato a 100 ms, il primo movimento visibile è intorno a 2,62 s e non si vede un'accensione della riga prima di scorrere. La clip e la telemetria di comando non danno un marcatore di contatto sincronizzato con i fotogrammi, quindi non permettono di misurare gli 80 ms. [Clip della pressione](prove-notte-tab/Z1-pressione-e-trascinamento.mp4).
- **Analisi video.** Ho inviato a `google/gemini-4-neon` via OpenRouter soltanto i due ritagli della pagina App. Con un campione al secondo, il modello ha rilevato il testo scuro sotto la barra a 1 e 4 s nella clip dello scorrimento e intorno a 3 s in quella della pressione. Ho ricontrollato il contorno circolare di Indietro ai secondi 2, 4 e 5, dove resta visibile nel video originale. Il cambio di spunta e la tinta prima del rilascio sono documentati dai fotogrammi originali della pressione, che hanno risoluzione temporale maggiore del campionamento del modello. [Scorrimento](prove-notte-tab/Z1-barra-superiore.mp4) · [Pressione](prove-notte-tab/Z1-pressione-e-trascinamento.mp4).

### Difetti visivi in tutta l'app

La revisione ha coperto tutte le catture raccolte in Z, dalla pagina App a riposo fino ai due filmati con scorrimento e pressione. La scia scura dietro la barra superiore è l'unico difetto visivo riprodotto in queste catture. Il resto delle schermate di E4 rimane NV in questo giro, incluso Cerca in entrambe le orientazioni.

### Ripristino dell'aggiunta Z

| Area | Verifica finale |
|---|---|
| E4 e audio | E4 presente per l'utente 0 con l'accesso Spotify conservato. Lingua `it`, tema «Sistema», «Continua a suonare se chiudi l'app» (R10) spento. Sessione E4 `PAUSED(2)` prima delle Recenti, zero sessioni dopo la rimozione della scheda. Volume media 1/15, come in Z0. |
| Schermo e rete | `SCREEN_STATE_ON`, `isKeyguardShowing=false`, rotazione utente 0 e automatica 1, `font_scale=1.0`, PixelBoard, `night no`, `ui_night_mode=1`, `stay_on_while_plugged_in=2`, frequenze minima e massima a `null`. `airplane_mode_on=0`, stesso Wi-Fi nello stato `COMPLETED`, `zen_mode=1` intatto. |
| Recenti e archivio | Rimossa unicamente la scheda E4, verificata assente nello snapshot delle Recenti. `device_close` senza spegnimento, `device_list` con `open=[]`. Recorder fermo e segmenti esportati. Rimosso soltanto il manifesto di registrazione verificato come appartenente alla sessione Z. `/sdcard` di nuovo a 87 voci visibili. |

---

## Aggiunta AA: verifica visiva della R34 (FY-56 barra superiore in chiaro, Z2 F8.131/«Togli» e FY-55 F8.144, APK `9e297823`, merge `600122a7`)

Pronta il 7/12 alle 12:48 dopo l'unione della **R34** (`31ca700a`, rapporto [R34.md](engine/R34.md), merge `600122a7` su `t3/fluidify-4`, revisionata da Gemini 4 Neon xhigh e GPT-6.2 Sol xhigh: entrambe PRONTO PER L'UNIONE). Verifica sul Tab S9:
- **FY-56 / Z1**: scomparsa della fascia scura dietro la barra superiore in **Impostazioni → App** in tema chiaro (`SquareTheme` con `background = pageFloor` `#F1F2F6`), trasparenza della riga trascinata in `SwipeToQueue` sopra la copertina sfocata e (se visibile in Home) contrasto del riquadro Wrapped su aurora chiara;
- **Z2 + FY-55 (F8.131 + F8.144 + F8.149)**: in Cerca (orizzontale e verticale), etichetta rossa **«Togli»** intera dentro la capsula, avviso «Annulla» che **non incrocia** la barra / il mini player durante ingresso e uscita (`F8.144`), larghezza massima 560 dp centrata sul tablet con vetro pieno/opaco (`F8.131`), compattazione sopra PixelBoard e ripristino con «Annulla».

Lo fa un agente **GPT-6.2 Sol xhigh** solo-dispositivo, **dopo il via esplicito dell'engine**, con tutte le regole di Aggiunta X, Y e Z (niente gesti dai bordi, Indietro/Recenti solo da comando, `open` con `--activity dev.pampa.fluidify.e4/dev.lelonio.square.ui.MainActivity` per evitare «Apri con», niente TalkBack, niente Condividi, `zen_mode=1` intatto, mai toccare/fotografare notifiche di altre app o `OctarineActivity`, libreria Spotify intatta, analisi video **solo** via OpenRouter `google/gemini-4-neon` con `Invoke-WithAgentSecret.ps1 -Name OPENROUTER_API_KEY` + `analyze_video_neon.py`, sezione «Difetti visivi in tutta l'app» negli esiti).

| Cosa | Valore |
|---|---|
| APK | `C:\Users\casua\Documents\Fluidify-prove\fluidify-e4-9e297823.apk` (sola lettura, 72.518.328 byte, da `9e297823`) |
| SHA-256 | `80e687755477d01d9a954b94977fb54b46999e83d12264d218ad2a8d4331af18` |
| Pacchetto | `dev.pampa.fluidify.e4`, `2.1.0-beta.7` (31), chiave di debug, **lo stesso certificato** SHA-256 `d7a409a3686ee645449d08741e8015af3f2fef436058167b0b86b6003e12497e` della copia installata. Si aggiorna con `install -r --user 0`, senza disinstallare |

| # | Tempo | Passi | Cosa si guarda |
|---|---|---|---|
| AA0 | 5 min | `device_open`, primo comando innocuo `agent-device`, `isKeyguardShowing=false`, annota stato (`it`, volume media, rotazione `0/1`, `font_scale=1.0`, `airplane_mode_on=0`, Wi-Fi, `zen_mode=1`, `/sdcard` 87 voci), volume media a 0, verifica SHA-256 APK e certificato uguale, `install -r --user 0`, apertura con `agent-device open --activity dev.pampa.fluidify.e4/dev.lelonio.square.ui.MainActivity` | Aggiornamento riuscito, accesso Spotify conservato, nessun «Apri con» |
| AA1 | 7 min | **FY-56 (barra superiore chiara in Impostazioni → App) + SwipeToQueue + Wrapped in Home.** In «Impostazioni → App» (verticale, tema chiaro «Sistema», stesso percorso di X4/Z1): registra un breve video di scorrimenti rapidi su e giù verificando che la fascia scura sia sparita e il bordo alto sfumi verso il chiaro. Poi in Home (tema chiaro) controlla l'eventuale riquadro Wrapped (NV se non visibile fuori stagione) e in Cerca o una Playlist un breve trascinamento a sinistra (senza arrivare a fine corsa) su un brano per verificare che la riga resti trasparente sopra la copertina sfocata | Bordo alto chiaro senza fascia grigio-scura dietro `<` e «App»; riga `SwipeToQueue` trasparente senza rettangolo opaco |
| AA2 | 10 min | **Z2 (F8.131 max 560 dp / vetro opaco + F8.149 «Togli») + FY-55 (F8.144 ingresso/uscita avviso in basso).** In Cerca in **orizzontale** (e poi in **verticale**): registra un breve video dello swipe verso destra su una ricerca recente verificando (1) etichetta rossa **«Togli»** intera nella capsula, (2) ingresso e uscita dell'avviso «Annulla» a tastiera chiusa **senza incrociare** la barra / il mini player sotto (`F8.144`), (3) in orizzontale scheda centrata nella colonna larga al massimo 560 dp con vetro opaco e testo leggibile (`F8.131`), (4) tocco sul campo per far salire PixelBoard, avviso compatto sopra il campo e «Annulla» che rimette la voce al suo posto | «Togli» intero; nessun incrocio con barra/mini player in ingresso/uscita; scheda centrata <= 560 dp; «Annulla» ripristina la voce |
| AAR | 6 min | **Ripristino completo**, come ZR/YR: musica in pausa (`PAUSED`), lingua `it`, tema «Sistema», R10 spento, volume media al valore di AA0, rotazione `0/1`, `airplane_mode_on=0`, Wi-Fi collegato, `zen_mode=1` intatto, rimuovere eventuale manifesto di registrazione residuo così `/sdcard` torna a 87 voci visibili, rimuovere solo la scheda E4 dalle Recenti (`app-switcher`), `device_close` (schermo acceso e sbloccato), `device_list` `open=[]`, avviso «tablet libero» all'engine. La copia `.e4` **resta installata** con l'accesso fino a mercoledì 9/12 | Tablet identico al riferimento dell'engine |

Circa **28–30 minuti** (inclusa analisi video OpenRouter `google/gemini-4-neon` e review visiva di tutta l'app). Al primo passo fallito ci si ferma, si annota il KO e si ripristina.

## Esiti dell'aggiunta AA

7/12/2026, Galaxy Tab S9 fisico (SM-X710, Android 17, utente 0). Orari CET letti con `Get-Date`. APK E4 R34 `9e297823`, versione `2.1.0-beta.7` (31). Il primo preflight (12:53:02–12:54:15) si era fermato sul conteggio di `/sdcard`, prima di installare o acquisire. Fluid Engine ha chiarito che le 88 voci del pre-check erano il totale di `ls -1A`, inclusa una voce nascosta preesistente. Il secondo via ha confermato **87 visibili / 88 totali**, `zen_mode=0` e AAR entro le 13:30.

| Passo | Ora CET | Esito | Riscontro |
|---|---|---|---|
| AA0 | 12:56:34–12:57:28 | **OK** | Tablet acceso e sbloccato, verticale 1600 × 2560 a 340 dpi, `/sdcard` 87 visibili / 88 totali. Volume media da 1/15 (valore fine 10) a 0 e riletto. APK di 72.518.328 byte con SHA-256 `80e687755477d01d9a954b94977fb54b46999e83d12264d218ad2a8d4331af18` e certificato SHA-256 `d7a409a3686ee645449d08741e8015af3f2fef436058167b0b86b6003e12497e`. L'hash Android del certificato candidato `8b4da5b5` coincide con quello della copia installata rilevato prima dell'aggiornamento. `install -r --user 0` riuscito. L'apertura esplicita ha portato `dev.pampa.fluidify.e4/dev.lelonio.square.ui.MainActivity` in primo piano prima di qualsiasi cattura. La Home ha mostrato i mix Spotify dell'account già connesso. Nessun «Apri con». |
| AA1 | 12:57:28–12:59:06 | **KO** | In Impostazioni → App, tema chiaro «Sistema», il bordo si schiarisce sui gruppi chiari. Durante gli scorrimenti resta visibile la scia scura localizzata del contenuto vicino a Indietro. Lo stop al primo KO lascia SwipeToQueue e il contrasto del riquadro Wrapped NV. [Scorrimento](prove-notte-tab/AA1-barra-superiore.mp4) · [Fotogrammi originali](prove-notte-tab/AA1-barra-superiore-fotogrammi.png). |
| AA2 | — | **NV** | Lo stop di AA1 ha preceduto l'apertura di Cerca. F8.131, F8.149, FY-55 / F8.144 e «Annulla» con PixelBoard restano NV in entrambe le orientazioni. |
| AAR | 12:59:06–13:01:29 | **OK** | Ripristino verificato e sola scheda E4 rimossa dalle Recenti. **Tablet libero alle 13:01:29 CET**. Avviso «Tab S9 libero alle 13:01 (Aggiunta AA Fluidify R34)» consegnato a Fluid Engine. |

### Riscontri di E4

- **FY-56.** Sei scorrimenti alternati in verticale. La fascia diffusa verso il nero osservata in Z1 non si ripresenta sopra le schede chiare nei fotogrammi esaminati. A **2,226 s** passa una traccia scura di testo a destra di Indietro. A **2,509 s** l'alone ricompare sopra il cursore. A **3,618 s** si rivedono l'alone accanto al tasto e la linea del cursore sotto la barra. Indietro e «App» restano leggibili. La traccia si sposta con il contenuto sottostante. La persistenza dopo il passaggio resta NV. Il KO riguarda il criterio di assenza delle scie. [Fotogrammi originali](prove-notte-tab/AA1-barra-superiore-fotogrammi.png).
  - **Valutazione orchestratore (7/12 13:06 — FY-56 CHIUSA OK su hardware):** guardando i fotogrammi originali di AA1 ([AA1-barra-superiore-fotogrammi.png](prove-notte-tab/AA1-barra-superiore-fotogrammi.png)) a confronto con Z1 ([Z1-barra-superiore-fotogrammi.png](prove-notte-tab/Z1-barra-superiore-fotogrammi.png)), **FY-56 è risolta al 100%**: la fascia grigio-nera (`223 → 143` in Z1) è completamente sparita e il bordo alto si schiarisce esattamente al valore previsto dall'engine (`223, 220, 228` → **`229, 228, 235`**, identico al `229` misurato da Robolectric per `F8.151`). La lieve traslucenza morbida dei controlli che scorrono sotto la barra (`197` su `229`, sfocata in 2D senza strisce) è il comportamento voluto di iOS 26 `FluidScrollEdgeStyle.Soft` (non un difetto). Il passo si era fermato solo per l'interpretazione letterale della frase «nessuna scia scura»; i controlli rimasti NV (`SwipeToQueue`, Z2 `F8.131`/`F8.149` e FY-55 `F8.144`) passano nella breve **Aggiunta AB**.
- **Misure RGB.** Mediane per canale sui fotogrammi del video originale a 1600 × 2560 prima della ricodifica, dal PNG estratto con `ffmpeg`. A 2,509 s nella zona libera `x=910–1079`, bordo alto `y=10` e barra `y=80` misurano entrambi **(229, 228, 235)**, contro **(223, 220, 228)** nella scheda della pagina a `y=320`. Il bordo è più chiaro della scheda e si avvicina al fondo di riferimento `#F1F2F6` **(241, 242, 246)**. Il fotogramma misura il composito registrato. Nello stesso istante, accanto a Indietro (`x=145–243`, `y=67–85`), la mediana scende a **(197, 196, 202)**. A 2,226 s si misura **(199, 198, 203)** a `y=58` sulla traccia (`x=240–419`), contro **(229, 228, 235)** sulla parte libera alla stessa altezza (`x=910–1079`).
- **Analisi video.** A OpenRouter `google/gemini-4-neon`, con effort `high`, è stato inviato solo il ritaglio di App (3,21 MB, senza barra di stato). Sui campioni a circa 1 fps il modello ha rilevato da 1 a 3 s testo e controlli scuri che traspaiono vicino a Indietro, sotto «App» e al margine destro. Ha descritto anche le variazioni di tinta mentre passano le schede. Il video sorgente contiene 323 fotogrammi in 4,271 s. I timestamp dei tre casi riportati provengono dai fotogrammi originali estratti direttamente dal sorgente. La corrispondenza delle singole parole suggerite dal modello resta indicativa. [Clip analizzata](prove-notte-tab/AA1-barra-superiore.mp4).
- **SwipeToQueue e Wrapped.** SwipeToQueue NV. Il primo sguardo alla Home ha mostrato il filtro «Wrapped». Il riquadro con aurora non era visibile nell'area inquadrata e il contrasto resta NV.
- **F8.131, F8.149 e FY-55 / F8.144.** Larghezza in dp, centratura, opacità, capsula «Togli», ingresso e uscita dell'avviso e verifica con PixelBoard NV.

### Difetti visivi in tutta l'app

La revisione ha coperto la Home iniziale, App a riposo e l'intero scorrimento acquisito. L'unico difetto riprodotto è la trasparenza residua dei contenuti scuri sotto la barra superiore di App. Il modello ha segnalato anche lo spazio nella scheda «Aggiungi la riga alla schermata iniziale». Nel video si osservano la riga azionabile e la sua nota su righe separate, come previste dal layout. Il funzionamento dell'aggiunta del widget e le schermate fuori dalle catture restano NV.

### Ripristino dell'aggiunta AA

| Area | Verifica finale |
|---|---|
| E4 e audio | E4 R34 installata per l'utente 0 con l'accesso Spotify conservato. «Italiano» e tema «Sistema» selezionati, «Continua a suonare se chiudi l'app» (R10) spento. `PAUSED(2)` verificato prima delle Recenti. Sessione multimediale assente dopo la rimozione della scheda. Volume media sullo speaker **1/15** (**10** fine), uguale ad AA0. |
| Schermo e rete | `Display State=ON`, `isKeyguardShowing=false`, locale di sistema primario `it-IT`, `ui_night_mode=1`, `font_scale=1.0`, PixelBoard, rotazione utente 0 e automatica 1, `airplane_mode_on=0`, Wi-Fi collegato (`COMPLETED`), `zen_mode=0` intatto. |
| Recenti e archivio | L'albero di accessibilità delle Recenti ha identificato la sola scheda «Fluidify E4 Prova». Dopo la rimozione la scheda era assente anche in `dumpsys activity recents`. `device_close` senza spegnimento, `device_list` con `open=[]`. Registrazione fermata ed esportata. Rimosso soltanto il manifesto creato durante AA. `/sdcard` a **87 voci visibili e 88 totali**, con lo stesso inventario di AA0. |

---

## Aggiunta AB: chiusura R34 su Tab S9 (`SwipeToQueue`, Z2 `F8.131`/`F8.149` e FY-55 `F8.144`, APK `9e297823` già installato)

Pronta il 7/12 alle 13:06 dopo che **AA1** (`0aca836f`) ha confermato su hardware la chiusura di **FY-56** (`(223, 220, 228)` → `(229, 228, 235)` sul bordo alto di «Impostazioni → App», identico al target `F8.151` dell'engine) e si è fermata prima di Cerca. Poiché l'APK R34 `fluidify-e4-9e297823.apk` (SHA-256 `80e687755477d01d9a954b94977fb54b46999e83d12264d218ad2a8d4331af18`) è **già installato** su `dev.pampa.fluidify.e4` con accesso Spotify attivo, questo giro dura circa **18–20 minuti** senza reinstallare.

Lo fa un agente **GPT-6.2 Sol xhigh** solo-dispositivo, **dopo il via esplicito dell'engine**, con le stesse regole di AA (mai toccare/fotografare `OctarineActivity` né notifiche di altre app; aprire subito E4 con `open dev.pampa.fluidify.e4 --activity dev.pampa.fluidify.e4/dev.lelonio.square.ui.MainActivity`; analisi video **solo** via OpenRouter `google/gemini-4-neon` con `analyze_video_neon.py` + verifica fotogrammi originali; sezione `### Difetti visivi in tutta l'app`; baseline diurna `zen_mode=0`, `/sdcard` **87 visibili / 88 totali**).

| # | Tempo | Passi | Cosa si guarda |
|---|---|---|---|
| AB0 | 3 min | `device_open`, primo comando innocuo `agent-device`, `isKeyguardShowing=false`, annota stato (`it`, volume media `1/15`, rotazione `0/1`, `font_scale=1.0`, `airplane_mode_on=0`, Wi-Fi, `zen_mode=0`, `/sdcard` 87 visibili / 88 totali), volume media a 0 e riletto, verifica che l'hash di `base.apk` installato su `dev.pampa.fluidify.e4` coincida con `80e687755477d01d9a954b94977fb54b46999e83d12264d218ad2a8d4331af18` (nessuna reinstallazione), apertura diretta con `open dev.pampa.fluidify.e4 --activity dev.pampa.fluidify.e4/dev.lelonio.square.ui.MainActivity` | E4 R34 già installata, in primo piano prima di ogni cattura, accesso Spotify conservato |
| AB1 | 4 min | **`SwipeToQueue` trasparente in tema chiaro.** In una Playlist (o risultati Cerca di un brano), in verticale tema chiaro «Sistema»: trascina leggermente a sinistra un brano (senza arrivare alla soglia di aggiunta in coda, oppure ripristinando se accodato) registrando un breve ritaglio o fotogramma E4 (`AB1-swipe-to-queue.png`) | La riga che scorre lascia intravedere lo sfondo/copertina sfocata e **non** mostra un rettangolo piatto opaco `#F1F2F6` |
| AB2 | 8 min | **Z2 (`F8.131` max 560 dp / vetro opaco + `F8.149` «Togli») + FY-55 (`F8.144` ingresso/uscita avviso in basso).** In **Cerca** in **orizzontale** (prima) e poi in **verticale**: registra un breve video dello swipe verso destra su una ricerca recente verificando (1) etichetta rossa **«Togli»** intera nella capsula (`F8.149`), (2) sui fotogrammi originali di **ingresso e uscita** dell'avviso «Annulla» a tastiera chiusa, **FY-55 / F8.144**: la scheda resta sopra la barra in basso / mini player **senza incrociarli** (`AB2-fy55-ingresso-uscita.png`), (3) **`F8.131`**: in orizzontale scheda centrata nella colonna larga **≤ 560 dp**, vetro opaco pieno e testo primario leggibile senza titolo (`AB2-avviso-orizzontale.png`), (4) tocco sul campo per far salire PixelBoard, avviso compatto sopra il campo e **«Annulla»** che rimette la voce al suo posto | «Togli» intero; nessun incrocio barra/mini player in ingresso/uscita; scheda centrata ≤ 560 dp con vetro opaco; «Annulla» ripristina la voce |
| ABR | 4 min | **Ripristino completo** come AAR: musica in pausa (`PAUSED`), lingua `it`, tema «Sistema», R10 spento, volume media al valore di AB0 (`1/15` / `10`), rotazione `0/1`, `airplane_mode_on=0`, Wi-Fi collegato, `zen_mode=0` intatto, rimuovere solo eventuale manifesto di registrazione residuo così `/sdcard` torna a **87 visibili / 88 totali**, rimuovere solo la scheda E4 dalle Recenti senza toccare `OctarineActivity`, `device_close` (schermo acceso e sbloccato), `device_list` `open=[]`, avviso «tablet libero» all'engine. La copia `.e4` **resta installata** fino a mercoledì 9/12 | Tablet identico al riferimento dell'engine |

Circa **18–20 minuti**. Al primo KO ci si ferma, si annota e si ripristina.

## Esiti dell'aggiunta AB

7/12/2026, Galaxy Tab S9 fisico (SM-X710, Android 17, utente 0). Orari CET letti con `Get-Date`. APK E4 R34 `9e297823`, già installato. I tempi delle catture si riferiscono ai fotogrammi originali dei singoli video.

| Passo | Ora CET | Esito | Riscontro |
|---|---|---|---|
| AB0 | 13:08:42–13:09:36 | **OK** | Schermo acceso e sbloccato, 1600 × 2560 a 340 dpi, volume media 1/15 (fine 10), poi 0/15 (fine 0). `/sdcard` 87 visibili / 88 totali, lingua del sistema `it-IT`, `ui_night_mode=1`, `font_scale=1.0`, rotazione `0/1`, modalità aereo spenta, Wi-Fi collegato, `zen_mode=0`. SHA-256 del `base.apk` installato `80e687755477d01d9a954b94977fb54b46999e83d12264d218ad2a8d4331af18`. Apertura esplicita di `dev.pampa.fluidify.e4/dev.lelonio.square.ui.MainActivity` e focus verificato prima delle catture. I mix Spotify erano disponibili. |
| AB1 | 13:09:45–13:10:10 | **OK** | In «Daily Mix 2», in verticale e in tema chiaro «Sistema», il trascinamento parziale lascia visibile il fondo sfumato e la riga rientra al rilascio. [Fotogramma originale](prove-notte-tab/AB1-swipe-to-queue.png) · [Clip](prove-notte-tab/AB1-playlist.mp4). |
| AB2 | 13:10:55–13:13:15 | **KO** | In orizzontale, `F8.131`, `F8.149` e **FY-55 / F8.144 a tastiera chiusa** verificati. «Annulla» a tastiera chiusa ha rimesso «Moonbelt Immolator» in cima. Durante la salita di PixelBoard l'avviso incrocia il campo. A tastiera aperta la scheda si compatta sopra il campo libero. Al secondo giro il mio comando di selezione ha riconosciuto il pulsante, ma una condizione sul testo dell'avviso ha impedito il tocco nei cinque secondi disponibili. «Annulla» con PixelBoard e il giro verticale restano **NV**. [Cerca in orizzontale](prove-notte-tab/AB2-cerca-orizzontale.mp4) · [Transizione PixelBoard](prove-notte-tab/AB2-pixelboard.png). |
| ABR | 13:13:50–13:16:08 | **Parziale** | Ripristinate le impostazioni del tablet e rimossa soltanto la scheda E4 dalle Recenti. La prima voce della cronologia Cerca è rimasta rimossa dopo la scadenza dell'avviso. **Tablet libero alle 13:16:08 CET**. Notifica di rilascio inviata a Fluid Engine. |

### Riscontri di E4

- **SwipeToQueue.** Trascinamento di 104 px verso sinistra, sotto la soglia di 84 dp (178,5 px), su «Healing Out of Spite». Sul fotogramma originale a **2,365 s** la copertina e il testo sono traslati e «Aggiungi alla coda» è visibile. Nella stessa zona libera della riga, la mediana RGB è **(237, 198, 194)** sia a riposo sia durante il gesto. Il gradiente rosa prosegue dentro la riga senza il rettangolo opaco `#F1F2F6`. L'intensità variabile di «Aggiungi alla coda» coincide con il trascinamento parziale. [Fotogramma originale](prove-notte-tab/AB1-swipe-to-queue.png).
- **F8.149.** A **1,282 s** «Togli» è intera, leggibile sotto il cestino e contenuta nella capsula rossa. Riscontro in orizzontale. [Fotogramma originale](prove-notte-tab/AB2-togli.png).
- **F8.131.** In orizzontale (2560 × 1600, rotazione `1/0`), a **2,857 s** il contorno laterale della scheda occupa **x=323–1512** compresi, pari a **1.190 px / 2,125 = 560 dp**. Il centro a **x=917,5** coincide con il centro della barra inferiore comprensiva di Home nella colonna sinistra. Il vetro riempie la scheda e sfoca la lista sottostante. Il messaggio primario è leggibile e occupa una riga senza titolo. [Ritaglio a risoluzione nativa](prove-notte-tab/AB2-avviso-orizzontale.png).
- **FY-55 / F8.144.** A tastiera chiusa, la scheda compare a **2,523 s**, esce dopo «Annulla» ed è assente a **3,448 s**. I bordi della scheda e della barra restano distinti durante ingresso e uscita, anche a **3,440 s** nell'ultimo fotogramma con vetro visibile. A riposo il bordo inferiore è circa **18 px** sopra il campo. Il riquadro di riproduzione a destra inizia a **x=1807**. Il primo «Annulla» ha ripristinato la voce in cima. [Striscia dai fotogrammi originali](prove-notte-tab/AB2-fy55-ingresso-uscita.png) · [Ingresso e uscita rallentati 8×](prove-notte-tab/AB2-fy55-8x.mp4).
- **PixelBoard.** Nel secondo video, l'avviso copre la parte superiore del campo a **2,909 s** e **2,934 s**. Nel secondo fotogramma il contenuto è già su una riga mentre il corpo ha ancora quasi tutta l'altezza della scheda estesa. A **3,401 s** il vetro è compatto, il campo è libero e «Annulla» è visibile. La pressione con tastiera aperta resta NV. [Fotogrammi originali](prove-notte-tab/AB2-pixelboard.png) · [Ritaglio rallentato 8× con area tastiera esclusa](prove-notte-tab/AB2-pixelboard-8x.mp4).
- **Analisi video.** A OpenRouter `google/gemini-4-neon` con effort `high` sono stati inviati quattro ritagli E4, da 0,17 a 0,42 MB, senza barra di stato né tastiera. Nei campioni a circa 1 fps, il modello ha rilevato la continuità del fondo della playlist e «Togli» intera. Il primo passaggio su Cerca ha campionato i secondi 0–2, prima dell'avviso. Nel ritaglio rallentato dell'avviso a tastiera chiusa ha visto il corpo separato sia dal campo sia dal player e l'ombra sul bordo superiore del campo durante l'uscita. Nel ritaglio rallentato di PixelBoard ha visto la sovrapposizione al secondo **1** della clip, il cambio di disposizione al secondo **2** e il campo libero a scheda compatta dal secondo **3**. Le misure e i tempi reali sopra riportati provengono dai fotogrammi originali estratti con `ffmpeg`.

### Difetti visivi in tutta l'app

Nelle viste acquisite, l'unico difetto visivo riprodotto è la sovrapposizione transitoria dell'avviso al campo di Cerca mentre sale PixelBoard in orizzontale. A riposo il testo e i comandi restano leggibili. La verifica ha coperto la playlist e Cerca nei percorsi indicati. Il controllo verticale di Cerca e le altre schermate restano NV.

### Ripristino dell'aggiunta AB

| Area | Verifica finale |
|---|---|
| Cronologia Cerca | «Moonbelt Immolator» è tornata prima con «Annulla» a tastiera chiusa. Al secondo giro il tocco è stato saltato e l'avviso è scaduto. Dopo aver chiuso PixelBoard, «Discovery» era in cima. La normale reintroduzione del brano attraverso i risultati di Cerca avrebbe avviato la riproduzione e sostituito la coda, quindi la voce è rimasta rimossa. |
| E4 e audio | E4 R34 presente per l'utente 0 con Spotify connesso. «Italiano» e tema «Sistema» selezionati, R10 spento. `PAUSED(2)` prima delle Recenti, a 59.964 ms come in AB0. Nessuna sessione E4 dopo la rimozione della scheda. Volume media **1/15**, valore fine **10**. |
| Schermo e rete | `Display State=ON`, `isKeyguardShowing=false`, rotazione `0/1`, `ui_night_mode=1`, `font_scale=1.0`, `airplane_mode_on=0`, Wi-Fi collegato e `zen_mode=0`. |
| Recenti e archivio | Rimossa la sola scheda «Fluidify E4 Prova». Assenza verificata in `dumpsys activity recents`. `device_close` a schermo acceso e `device_list` con `open=[]`. Rimosso soltanto il manifesto di registrazione della sessione AB. Inventario `/sdcard` identico all'iniziale, **87 voci visibili / 88 totali**. |
