# S8 — Ricontrollo delle correzioni di sicurezza di Soloist (GPT-6.2 Sol)

- **Cosa**: le correzioni `df8ccf0b..83d39cd7` del ramo `t3/fluidify-s8-sicurezza`.
- **Chi**: GPT-6.2 Sol xhigh, un agente diverso da quello che ha corretto. È partito il 5/12 alle 10:35, perché Muse era senza quota fino al 7/12.
- **Fatto**:
  - ricalcolati gli 8 hash delle librerie nel repository;
  - confrontati i 12 file del runtime con l'APK di prova: coincidono, e contengono le funzioni nuove;
  - contati gli XML delle corse: app 2.588, `:soloist` 158, `:core` 62, orologio 202, senza errori;
  - il manifest senza Soloist coincide con la lista di riferimento.

  Nessuna build nuova, nessun dispositivo.
- **Verdetto**: **non unire così.** Anche lasciando ad Alessio il punto 1, Soloist non è ancora pronto per una beta sperimentale. Prima vanno chiusi:
  - l'avvio con il freno ancora in lettura;
  - ZeroConf che sopravvive se Fluidify muore;
  - il ritardo dell'offline manuale.

  Riconnessione del WebSocket e ripresa dalle cuffie vanno poi confermate sul telefono.

## Esito delle correzioni

| Punto | Esito | Perché |
|---|---|---|
| S8 1 · origine delle build | non corretto | Scelta di Alessio. Il digest copre i byte consegnati, l'origine resta HTTPS e CDN |
| S8 2 · account | in parte | Avvio a freddo, «Riprova» e passaggio automatico sono controllati. Il salvataggio di una chiave in coda può però agganciarsi all'account successivo |
| S8 3 · freno | in parte | Il processo si ferma per il suo digest vero. Un avvio concorrente può usare la politica vecchia mentre quella nuova è ancora in lettura |
| S8 4 · WebSocket e ZeroConf | in parte | Il socket Unix è privato e `listen()` è bloccato nel processo di riproduzione. Restano la riconnessione e la morte del processo dell'app durante l'abbinamento |
| S8 5 · offline e spegnimento | in parte | Se il rinnovo sta pubblicando una build, lo stop del processo può aspettare il disco |
| S8 6 · rinnovo | in parte | Manca il controllo finale della scadenza al via libera del lanciatore |
| S8 7 · registro e report | corretto | |
| S8 8 · Jam | corretto | |
| S8 9 · tasti multimediali | in parte | La compatibilità con cuffie, Bluetooth e controlli di sistema resta aperta, anche senza Soloist |
| S8 10 · sorgenti | in parte | L'indirizzo è ancora un segnaposto, ed è una scelta di Alessio |
| S8 11 · manifest | corretto | |
| S1–S3 1, 2, 4, 5, 6, 7, 8, 10 | corretti | |
| S1–S3 3, 9, 11 | in parte | Gli stessi buchi descritti nei difetti qui sotto |

## Difetti aperti

1. **Grave · verificato · una build revocata può partire mentre il freno è ancora in lettura.**
   - **Il difetto**: un osservatore scrive `lastBrakeRead` prima di aspettare il manifest. Un secondo osservatore vede quel segno, salta l'attesa e parte con la politica vecchia. «Riprova» chiama il motore direttamente.
   - **La correzione**: una sola lettura in corso, condivisa da tutti i percorsi di avvio; la decisione si prende solo quando c'è il risultato; se la lettura fallisce si usa la copia salvata.
   - **Dove**: `SoloistLink.kt:250`, `SoloistSetup.kt:162`.
2. **Medio · manca la garanzia nel codice · ZeroConf può sopravvivere a Fluidify.**
   - **Il difetto**: in modalità `--pair` il processo figlio può ascoltare sulla rete locale, e il limite dei 10 minuti vive in una coroutine di Fluidify. Se il processo Android muore, il limite sparisce.
   - **La correzione**: legare la vita del figlio a quella dell'app, applicare la scadenza anche fuori dalla coroutine, pulire i processi rimasti al riavvio.
   - **Dove**: `launch.c:277`, `SoloistEngine.kt:847`.
3. **Medio · verificato · l'offline può aspettare il disco prima di fermare Soloist.**
   - **Il difetto**: mentre pubblica una build, il rinnovo tiene il blocco usato da `requests.cancel()` per calcolare gli hash e sincronizzare i file.
   - **La correzione**: separare lo stop del processo dalla pubblicazione su disco, e ricontrollare il permesso prima di spostare il puntatore.
   - **Dove**: `Soloist.kt:182`, `SoloistNetwork.kt:25`, `SoloistDownload.kt:391`.
4. **Medio · verificato, la riconnessione vera è da provare · una caduta del WebSocket può mandare la coda a librespot.**
   - **Il difetto**: la chiusura cancella la conferma dell'account e il nome. Il servizio può cambiare player prima della tolleranza.
   - **La correzione**: tenere la prova dell'identità dentro la stessa generazione del processo, e invalidarla solo con l'uscita dall'account o una discordanza. Durante la riconnessione la coda resta ferma.
   - **Dove**: `SoloistEngine.kt:752`, `SoloistLink.kt:278`.
5. **Medio · verificato · una chiave in coda prende l'account che c'è al momento del salvataggio.**
   - **La correzione**: catturare l'accesso verificato al tocco, ricontrollarlo nella scrittura e restituire alla guida un esito esplicito.
   - **Dove**: `SoloistSetup.kt:101`, `SoloistEngine.kt:327`.
6. **Medio · verificato · la scadenza può cadere fra il controllo e il via libera.**
   - **La correzione**: controllare scadenza e arretramento dell'orologio anche al via libera, e applicarli al processo già acceso.
   - **Dove**: `SoloistEngine.kt:421`, `SoloistLink.kt:318`.
7. **Medio · sospetto, anche senza Soloist · la ripresa dalle cuffie può perdere una strada.**
   - **Il difetto**: S8 ha rimesso `MEDIA_CONTENT_CONTROL` sul ricevitore, che il ricontrollo di W4-P aveva tolto per seguire la dichiarazione di Media3. Il servizio rifiuta ogni `MEDIA_BUTTON` diretto senza ricevuta.
   - **Dove**: `AndroidManifest.xml:236`, `PlaybackService.kt:2183`.
   - **Scelta dell'orchestratore**: vince la compatibilità. Il ricevitore torna senza permesso, come lo dichiara Media3, e la ricevuta nel servizio resta. Rischio residuo: un'app qualsiasi può far riprendere la coda dell'utente. È un fastidio, non una fuga di dati. Da provare in B37.
8. **Minore · verificato · un abbinamento annullato può far perdere il prossimo tentativo automatico.**
   - **Il difetto**: lo stop non azzera `SignInRetry.pending`.
   - **Dove**: `SoloistEngine.kt:266`, `SoloistPolicy.kt:138`.

**Chi corregge**: un nuovo agente Sol, nel worktree e sul ramo delle correzioni.

---

# Secondo ricontrollo (giro 2, `83d39cd7..c215bb3a`) — GPT-6.2 Sol, 5/12 fino alle 14:43

| Punto | Esito |
|---|---|
| 1 · freno | **corretto**: servizio, «Riprova», avvio automatico e rinnovo condividono la lettura; il via libera attende e ricontrolla il digest |
| 2 · ZeroConf | **corretto nel codice** (supervisore nativo sul tubo di Fluidify, limite di 10 minuti nel kernel, pulizia al riavvio); resta B33 |
| 3 · offline, spegnimento, scadenza | **in parte**: una scadenza segnalata dal processo può aspettare il rinnovo su disco |
| 4 · WebSocket | **in parte**: identità e coda restano su Soloist, ma play, pausa e seek durante l'interruzione si perdono in silenzio |
| 5 · chiave della guida | **in parte**: un'interruzione fra le due scritture può lasciare una chiave senza proprietario |
| 6 · scadenza al via libera | **corretto** |
| 7 · tasti multimediali | **corretto** (senza `MEDIA_CONTENT_CONTROL`, ricevuta nel servizio; da provare in B37) |
| 8 · abbinamento annullato | **corretto** |
| Scelte di Alessio (fiducia in Spotify, sorgenti, link su `master`) | **attuate** |

Hash: gli 8 fissati e le 12 librerie dell'APK coincidono, compreso il nuovo `libsqlaunch.so`. Test: 3.117 in 420 XML, zero errori. Jam: l'isolamento cambia solo l'`Application` di Robolectric; gli 8 test ci sono e passano.

**Difetti da chiudere prima di unire**:
1. **Medio · nuovo** · la prima chiave viene scritta nella cassaforte prima del proprietario: un'interruzione con revoca dell'accesso può lasciare una chiave usabile dall'account dopo (`SoloistEngine.kt:353`, `Soloist.kt:348`). Chiave e proprietario in un'unica operazione; rifiutare chiavi senza proprietario verificato.
2. **Medio · residuo** · la conferma dell'account che aspetta il blocco del registro (tenuto dal rinnovo) trattiene anche la lettura dei messaggi del processo: una scadenza già segnalata arriva tardi all'arresto (`SoloistEngine.kt:649`, `:816`). Separare il segnale di arresto dalle scritture del registro.
3. **Medio · nuovo** · durante la riconnessione il player accetta i comandi ma l'invio fallisce in silenzio: una pausa sembra accettata e la musica continua (`SoloistEngine.kt:949`, `SoloistPlayer.kt:157`). Esporre la riconnessione al player, sospendere i comandi non disponibili, rileggere stato e coda alla riapertura.

**Chi corregge**: giro 3 con Sol, stesso worktree; poi controllo dell'orchestratore sui tre punti e unione.
