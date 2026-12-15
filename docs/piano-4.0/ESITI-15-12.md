# Esiti 4.0 · Galaxy S25 con Alessio e AirPods, 15 dicembre 14:44–15:22

Operatore: l'orchestratore (Claude Opus 5.5, account primario), con Alessio presente. Finestra dell'engine dalle 14:44 alle
15:50, finita alle 15:22 con il telefono libero. APK `fluidify-e4-4a4003db.apk` (`bc162d57…a7c847b`, firma `d7a409a3…`),
installato nuovo con `install --user 0`, uid 10665. Catture, registri e misure in
`C:\Users\casua\Documents\Fluidify-prove\15-12\` (fuori da git; `soloist-s25.log` contiene il nome dell'account).

## Esiti per passo

| Passo | Esito | Riscontro |
|---|---|---|
| B0 | OK | Sbloccato, valori annotati in `baseline-s25.txt`. Hash di `base.apk` installato uguale all'APK. Release `dev.pampa.fluidify` mai toccata: versionCode 31 e `lastUpdateTime=2026-12-12 10:12:03` uguali alla fine |
| B1 | OK | Alessio ha fatto da solo introduzione e accesso. Dopo `force-stop` e riapertura l'accesso resta |
| B2 · abbinamento | **OK** | Riga Lossless in Riproduzione → foglio con l'esperimento → conferma → guida. Chiave inserita da Alessio. Su Spotify del PC il telefono compariva **nella rete normale**, non «Su altre reti». «Attendo il PC» → «Account collegato». In `soloist.log`: `guard: crashpad blocked`, `control bind matched family=ipv4 len=16 epoll=moved`, `control listening`, WebSocket su 39716, `control connection accepted`. **H1 corretta sul telefono.** Nessun crash di crashpad |
| B2 · lossless | **OK** | In Riproduzione due gruppi «Qualità di Soloist» (Wi-Fi e dati mobili), «Automatica vuol dire Lossless». Pagina Soloist: «Suona con: Soloist», «Lossless: Sì». Nel lettore il badge «FLAC». Il registro di Soloist apre il sink con `codec: flac`, 1400 kbit/s, 44,1 kHz |
| B2 · suono | **KO** | Nessun suono, tre prove su tre (Play dal mini player due volte, Play di una playlist vera). Cause qui sotto (S1, S2) |
| B3 · menu cuffie | OK con difetti | Compare solo dopo il permesso «Dispositivi nelle vicinanze» e il collegamento manuale (A1). Misura: 976 fotogrammi, **22,13% lenti**, percentili 11 / 26 / 30 / 48 ms, Vsync mancati 86 |
| B3 · menu «…» | OK | Pressione lunga su un brano del Daily Mix 3, cinque volte: 1251 fotogrammi, **8,23% lenti**, percentili 9 / 21 / 29 / 46 ms |
| D7 (da A4) | **OK** | Lettore aperto, brano in pausa, 60 s senza tocchi: **0 fotogrammi**. Il disegno a riposo è corretto |
| B4 · pillola | NV | Senza musica che suona (S1) non si confrontano le copertine. Sul tablet T3 era già OK |
| B4 · vetro | KO (Store) | «Aspetto del vetro: Di serie», nessun riferimento allo Store. Pampa Store sul S25 è `com.pampa.store` 1.9.1 (vc 35), come sul tablet. E la riga «Account Pampa» dice «serve Pampa Store» anche se lo Store c'è (O1) |
| A6 · hindi | OK con difetti | Testi in hindi ovunque, a parte la biografia dell'artista che arriva da Spotify in inglese. Due difetti (O2, O3). Crediti del brano provato senza autori: V8 NV |
| A5 · TalkBack | — | **Decisione di Alessio: l'accessibilità per la prima release è secondaria**, TalkBack non si prova adesso |
| BR | OK | Lingua dell'app di nuovo «Lingua del telefono». Valori finali uguali all'inizio (`finale-s25.txt`): densità 420, carattere 1.0, IME Fluid Keyboard, tema scuro, rotazione automatica, refresh `null`, zen 0, `it-IT,en-US`, volume 7. Tutte e due le app in pausa. **La `.e4` resta installata** (scelta di Alessio) con Soloist collegato e gli AirPods collegati nell'app |

## Soloist non suona: le cause

**S1 · Fluidify si toglie il focus audio da solo (grave).** Ci sono tre `AudioFocusController` separati: in
`LibrespotPlayer` (core), in `SoloistLink` e in `AirPodsExoOutput`. Ognuno ha la sua `AudioFocusRequest`, con il suo
ascoltatore. Quando Soloist parte, chiedono il focus uno dopo l'altro: Android tratta ogni richiesta come un'app diversa
e manda la perdita del focus alla precedente (`dumpsys audio`, in `focus-s25.txt`):

```
14:59:31.524 requestAudioFocus  …@746cb82
14:59:31.537 requestAudioFocus  …@6482451   → focus owner @746cb82 handleLoss
14:59:31.539 requestAudioFocus  …@5d7c3cf   → focus owner @6482451 handleLoss
14:59:31.551 / .556 / .573 abandonAudioFocus (tutti e tre)
```

Nello stesso istante Soloist registra `playing` e poi `ConductorImpl::pause` tre o quattro volte in 20 ms, e il brano
resta fermo a 0:00. Serve un solo proprietario del focus per processo (o un'intesa fra i tre), in modo che una
richiesta interna non valga come perdita. Va controllato anche il caso librespot con gli AirPods collegati.

**S2 · Soloist rifiuta la coda di Fluidify.** Con una coda ripresa da Fluidify (`PlaybackService: restored 30 tracks`),
il comando di play porta il contesto `spotify:internal:fluidify`. Soloist risponde
`PlaylistPlayClientImpl: rejecting play request, failed to parse playlist link uri='spotify:internal:fluidify'` e
`Command yielded context player error: playback_error`. Poi il controllo dei 2,5 s di librespot carica il brano lui e
riceve subito `this device asks to pause`. Per una coda interna va mandata la lista dei brani senza quel contesto.

**S3 · Rumore ogni minuto:** `rejecting play request … uri='spotify:web-api'` e `LoadLastTransferBlob failed with result 2`.
Probabilmente innocuo, da guardare insieme a S2.

## Altri difetti di Soloist

- **S4** La pagina di Soloist mostra «Ultimo errore: Pipewire [hidden] failed!!». È atteso: Soloist passa da solo a
  PulseAudio, cioè al nostro `SQPCM`. Non va mostrato come errore.
- **S5** Le ore del registro sulla pagina sono in UTC (13:54 quando il telefono diceva 14:54). Vanno nell'ora locale.
- **S6** Dopo «Salva la chiave» è comparso «Salva password su Proton Pass»: il campo della chiave offre il salvataggio
  al gestore delle password. La guida dice «non esce mai dal telefono». Il campo va escluso dal riempimento automatico.
- **S7** La pagina «Account collegato» è vuota sotto la goccia «Collegato ✓»: manca la frase «Collegato. Soloist è
  pronto.».
- **S8** Nella `.e4` c'è una seconda attività LAUNCHER (`dev.lelonio.square.soloistprobe.SoloistProbeActivity`): due
  icone, e chi apre il pacchetto senza componente trova la scelta delle app. Da verificare che non sia anche in release.

## AirPods

- **A1 · Il collegamento deve essere automatico (Alessio).** Oggi sulla `.e4` nuova il menu delle cuffie non c'era. Per
  averlo è servito: «Collega AirPods» → permesso «Accesso Bluetooth» → scelta in un elenco di **tutti** i dispositivi
  abbinati (casse JBL, orologio, PC, auto, tablet) → «Verifica coppia selezionata» → «Abilita controlli». Alessio: «dovrebbe
  essere una cosa totalmente automatica, anche in background… il tasto Collega AirPods teoricamente manco dovrebbe essere
  visualizzabile». Anche sul Fluidify vero stamattina si è collegato da solo e prima no: va e non va.
- **A2** Nella pagina «Collega AirPods» tutte le azioni sembrano spente (grigie) e non c'è uno stato che dica se sono
  collegate.
- **A3 · Testo di troppo (Alessio).** Nel menu delle cuffie «Rilevamento conversazione» deve avere solo il titolo: via
  la frase sotto. L'interruttore sembra attivo anche se è bloccato da «Abilita prima le automazioni di Fluidify».
- **A4** Nel menu delle cuffie gli anelli della batteria sono vuoti con 97% e 95%, e sugli auricolari c'è il fulmine di
  ricarica.
- **A5** «Cancellazio… del rumore» è tagliato.
- **A6 · Compenetrazione (vista da Alessio).** Con gli AirPods, nella barra in alto del lettore la pillola della
  batteria spinge giù «Playlist · Daily Mix 3», che finisce sopra il badge FLAC (`alessio-compenetrazione-airpods-titolo.png`,
  `b3-12-lettore-dopo-menu.png`).
- **A7** Il menu delle cuffie è il più pesante: 22% di fotogrammi lenti contro l'8% del menu «…».

## Altro

- **O1** «Account Pampa: per usare l'Account Pampa serve Pampa Store» con lo Store installato (1.9.1), e il vetro che non
  segue lo Store: sulla `.e4` lo Store non risulta. Da capire se è lo Store 1.9.1 o la visibilità del pacchetto.
- **O2** In hindi l'intestazione rimpicciolita mostra «•••» al posto del nome della pagina (`b5-02-hindi-app-su.png`).
- **O3** Nella scheda Info del lettore resta evidenziato «Copertina» (`b5-05-hindi-info.png`).
- **O4** Nel menu «…» di un brano del Daily Mix compare «Rimuovi dalla playlist», ma il Daily Mix non è di Alessio.
- **O5** Dopo il primo Play il mini player mostrava «Brown Eyes» senza l'artista (`b2-10-play.png`).
- **O6 · Troppo testo.** Il principio di Alessio vale anche altrove: in Impostazioni › App ci sono frasi lunghe sotto il
  tema, «Aspetto del vetro», «La barra si richiude», e la descrizione di Soloist è di undici righe (in hindi diciannove).

## Difetti visivi in tutta l'app

Ho guardato tutte le catture di questa sessione. Oltre a quelli già scritti sopra (S7, A2–A6, O2–O5):

- Foglio «Funzioni sperimentali» aperto dalla riga Lossless: sotto il bordo del foglio si leggono, sfocate, le righe
  della pagina di dietro (`b2-02-lossless-foglio.png`). È il caso della richiesta FY-82 sul testo che si legge attraverso
  il vetro.
- Nel lettore il cuore «Brani che ti piacciono» spento è un cuore pieno grigio: si confonde con quello acceso
  (`b3-01-lettore.png`).
- Il tasto «Inizia il collegamento» della guida è un tasto secondario di vetro, mentre il passo prima usava il tasto pieno
  (`b2-05-collega.png`). Il piccolo tasto con l'icona dei dispositivi accanto non dice cosa fa.
- «Soloist settings ›» nella scheda dell'esperimento sembra spento (grigio) anche se si può toccare
  (`b5-02-hindi-app-su.png`).
- Nel menu delle cuffie la nota «Abilita prima le automazioni di Fluidify.» sta fuori dalla scheda dell'interruttore,
  attaccata al tasto sotto (`b3-11-menu-cuffie.png`).
