# Prove 4.0 con Alessio · 15 dicembre, dalle 14 circa

**Si parte solo con il via dell'engine**, un dispositivo alla volta. Prima il Tab S9 `R52X50DKRBW`, poi, appena
arrivano, il Galaxy S25 `RFCY61FZDHW` con gli AirPods. Alessio è presente: l'accesso a Spotify, la chiave di Soloist,
il tocco su Spotify del PC, TalkBack e gli aggiornamenti di Pampa Store li fa lui. Le scelte su credenziali, «+N» e
Ripeti sono già prese (risposte del 15/12 in `DOMANDE-5-12.md`): qui si guarda solo che funzionino.

## L'APK

| Cosa | Valore |
|---|---|
| File | `C:\Users\casua\Documents\Fluidify-prove\fluidify-e4-4a4003db.apk` (sola lettura) |
| SHA-256 | `bc162d5710e2d67bef5ad8c84c7c23b70504914425285b713ba8eea2fa7c847b`, 80.697.273 byte |
| Pacchetto | `dev.pampa.fluidify.e4` 2.1.0-beta.7 (31), debuggable |
| Firma | chiave di debug del PC, certificato `d7a409a3686ee645449d08741e8015af3f2fef436058167b0b86b6003e12497e` |
| Codice | `9aa29300` (Integrazione 9): engine R38, difetti del tablet, resti del piano, Soloist ARM64 |

Sul tablet c'è già la `.e4` di `5a30494f` con la stessa firma e la sessione Spotify: si aggiorna **in posto**
(`adb install -r`, mai disinstallare, mai `-d`). Sul telefono si controlla prima se la `.e4` c'è e con quale firma.

## Parte A · Tab S9 (circa 70 minuti)

| Passo | Min | Cosa fare e cosa ci si aspetta |
|---|---:|---|
| A0 | 6 | **Partenza.** `device_list`, `device_open`, un comando innocuo, `isKeyguardShowing` (bloccato: ci si ferma). Annota tema, testo, densità, rotazione, frequenza, volume multimediale, Non disturbare, lingua. Aggiorna la `.e4` in posto, poi verifica versione e hash di `base.apk`. Annota l'uid della `.e4` e avvia un registro filtrato per uid **senza** `logcat -c` (usa `-T` con l'ora di partenza), salvato sul PC. |
| A1 | 15 | **Soloist sul tablet.** Impostazioni → Laboratorio → Soloist. Tasto «Crea la chiave sul sito di Spotify»: **qui Alessio fa da solo** (sito, chiave, incolla, «Salva la chiave»). Durante l'inserimento niente catture, snapshot o registro dello schermo: si riprende quando Alessio dice che ha finito. Poi Scarica e «Collega»: la goccia dice «Attendo il PC». Alessio, su Spotify del PC, apre «Connetti a un dispositivo»: **annota se il tablet compare in rete locale o sotto «Su altre reti»** prima del tocco, poi lui sceglie il tablet. **Atteso:** «Account collegato» → «Collegato. Soloist è pronto.», e «Collega» non ricompare più. Copia il registro della pagina col suo tasto e confrontalo con le righe attese di `correzioni/SOLOIST-COLLEGAMENTO.md` (sezione «Il registro della pagina di Soloist»). `adb logcat -b crash -d` filtrato sul PC per `crashpad` e `libsqc`: non deve uscire niente. |
| A2 | 8 | **Suono e lossless.** Fai partire un brano: la pagina di Soloist dice che suona Soloist; con un abbonamento lossless compare il badge «FLAC». Impostazioni → Riproduzione: con Soloist attivo la dissolvenza e la qualità degli effetti lasciano posto alla spiegazione; nel gruppo Qualità la riga di Soloist/lossless sparisce a configurazione completa. Se Alessio vuole, torna a librespot e verifica che le due selezioni ricompaiano come prima, poi rimetti Soloist. |
| A3 | 10 | **D1, pausa da un altro dispositivo.** Con un brano che suona sul tablet (annota quale e a che punto), Alessio mette in pausa da Spotify sul PC. Aspetta 2 minuti. Poi Play **sul tablet**. **Atteso:** riparte lo stesso brano dallo stesso punto, non il brano 9 da 0:00. Poi Avanti: parte il successivo. Dal registro annota le righe `queue set`, `engine stopped` e il pacchetto del controller che ha mandato il Play. Ripeti una volta sola con la pausa data dalla notifica del PC, se c'è. |
| A4 | 6 | **D7, disegno a riposo.** Lettore aperto, brano in pausa. `dumpsys gfxinfo dev.pampa.fluidify.e4 reset`, poi **2 minuti senza toccare**, poi `dumpsys gfxinfo` e annota i fotogrammi disegnati (atteso: quasi zero). Stessa misura con il brano che suona, per confronto. Poi le stesse due misure in Home. |
| A5 | 10 | **TalkBack** (lo accende e lo spegne Alessio, non l'agente). Nel lettore: Ripeti letto nei tre stati (spento, tutti i brani, questo brano), Casuale, Play/Pausa. In Impostazioni: un interruttore letto col suo stato, un cursore con nome e valore, un tasto che carica (Cerca aggiornamenti) letto come occupato. Annota cosa dice TalkBack con parole sue, non solo OK o KO. |
| A6 | 6 | **Hindi.** Lingua **dell'app** in hindi (dalle impostazioni della `.e4`, non del sistema). Guarda Crediti di un brano (autore e paroliere con due parole diverse), Impostazioni, un menu «…», la pagina di Soloist: niente testi in inglese, niente testi tagliati. Rimetti l'italiano. |
| A7 | 6 | **Ripresa dei KO della notte.** Karaoke con lo stato acceso visibile. Novità nelle Impostazioni. Vetro di Pampa Store (Impostazioni › App › Aspetto): se Alessio ha aggiornato lo Store e la versione nuova condivide il vetro, la pagina dice di seguirlo e «Torna a seguire Pampa Store» funziona. Lo Store lo apre e lo aggiorna solo Alessio. Se gli amici compaiono in Home, guarda il «+N» oltre i 4 volti. |
| AR | 5 | **Ripristino.** Pausa. Lingua italiana. Rimetti e verifica i valori di A0. La `.e4` resta installata con Soloist collegato, salvo diversa scelta di Alessio. `device_close`, `device_list`, «tablet libero» con l'ora all'engine. |

## Parte B · Galaxy S25 con AirPods (circa 60 minuti)

| Passo | Min | Cosa fare e cosa ci si aspetta |
|---|---:|---|
| B0 | 6 | **Partenza** come A0. Annota anche versione e date di installazione di `dev.pampa.fluidify` (il Fluidify vero, che non si apre mai): devono essere uguali alla fine. Se la `.e4` c'è con un'altra firma, fermati e chiedi. Se manca, `adb install --user 0`; se c'è con la stessa firma, `adb install -r`. L'override di densità 420 non si tocca. |
| B1 | 4 | **Accesso.** Se la `.e4` non ha la sessione, Alessio entra in Spotify da solo, senza catture durante l'accesso. Poi chiudi la `.e4` dai Recenti e riaprila: l'accesso resta. |
| B2 | 15 | **Soloist sul telefono**, come A1 e A2. Il nome da scegliere su Spotify del PC è «Galaxy S25 · Soloist (Fluidify prova)». Annota di nuovo rete locale o «Su altre reti» prima del tocco: è il caso del 14/12. Badge «FLAC» con un brano. |
| B3 | 10 | **Menu delle cuffie** con gli AirPods collegati (li collega Alessio). `gfxinfo reset`, apri e chiudi 5 volte il menu delle cuffie nel lettore, `gfxinfo`: annota fotogrammi lenti e percentili. Poi lo stesso con il menu «…» di un brano e con il foglio Aggiungi a playlist (senza aggiungere), da confrontare con i numeri del tablet di T2 in `ESITI-TAB-4-0.md`. |
| B4 | 6 | **Pillola e vetro.** Tre copertine (chiara, scura, colorata): la scheda selezionata nella barra in basso si legge sempre. Vetro di Pampa Store come in A7, con lo Store aggiornato da Alessio. |
| B5 | 6 | **Giro libero con Alessio.** Quello che lui vuole riguardare; ogni difetto con una cattura e la sua descrizione. |
| BR | 8 | **Ripristino.** Pausa, italiano, valori di B0 rimessi e verificati, `dev.pampa.fluidify` identico. Chiedi ad Alessio se tenere la `.e4` con Soloist sul telefono o disinstallarla. `device_close`, `device_list`, «telefono libero» con l'ora all'engine. |

## Regole

- Mai il tasto di accensione, mai lo sblocco, mai il foglio di condivisione, mai una scelta in «Apri con».
- Il Fluidify vero (`dev.pampa.fluidify`), Pampa Store e le altre app di Alessio non si aprono né si toccano: se
  serve, lo fa lui.
- **Segreti:** la chiave di Soloist, l'accesso a Spotify e le password non compaiono mai in catture, snapshot,
  registri salvati, chat o file. Durante l'inserimento si guarda altrove e si riprende quando Alessio ha finito.
  `soloist.log` contiene il nome dell'account e gli id: resta sul PC, fuori da git, mai incollato.
- Snapshot prima di toccare un campo. In `adb shell` niente virgolette annidate: script solo da file. Niente
  `logcat -c`, `grep -r`, `find` o `ls -R` sul dispositivo.
- Rete, Bluetooth, tastiera, densità, frequenza e Non disturbare non si toccano (gli AirPods li collega Alessio).
  Se qualcosa cambia per errore, si rimette subito.
- Nessuna modifica all'account Spotify: niente playlist create o cancellate, niente brani salvati o tolti.
- Al primo blocco, app estranea, dubbio sul pacchetto o fine della finestra: fermati, ripristina e riferisci.
- I video si analizzano con `google/gemini-4-neon` via OpenRouter, come in `PROVE-TAB-4-0.md`, senza mai stampare la
  chiave.

## Consegna

- Catture, video e registri in `C:\Users\casua\Documents\Fluidify-prove\15-12\`, fuori da git.
- Rapporto in `docs/piano-4.0/ESITI-15-12.md`: un esito per passo (OK, KO o NV) con riscontri, tempi e numeri, e la
  sezione **«Difetti visivi in tutta l'app»** su **ogni** cattura e **ogni** video raccolti.
