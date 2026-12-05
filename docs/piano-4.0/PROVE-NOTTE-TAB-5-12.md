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
