# Il piano contro il codice: cosa è stato fatto davvero

Ricontrollo del 14 dicembre 2026, ramo `t3/fluidify-4`, ultima modifica al codice `f34b430f` (i commit dopo sono solo documenti).
Fatto in **sola lettura**: ho letto il codice e i documenti, ho aperto l'APK firmato già pronto, non ho lanciato build, test o dispositivi.
I numeri dei test (3.229 con Soloist, 2.882 senza) vengono da `STATO.md`: non li ho rifatti.

## 1. Riassunto (10 righe)

1. **Quasi tutto il piano è nel codice.** Engine 4.0, correzioni di Square, pagina artista, libreria, Wrapped, Connect, Soloist con guida, qualità, Mix, Smart Shuffle, Jam e DJ ci sono, con test automatici verdi.
2. **Il lossless c'è, ma solo dentro Soloist.** Con il player normale (librespot) Spotify dà solo Ogg Vorbis fino a 320 kbps: il lossless non esiste lì, e il codice lo dice (`QualityStore.kt:14-19`). Non manca un pezzo: è un'altra strada.
3. **L'APK firmato che hai installato contiene Soloist.** L'ho aperto: ha le 12 librerie `libsq*.so` e le stringhe della qualità lossless. Quindi sul tuo S25 (64 bit) la riga «Soloist» dovrebbe esserci in Impostazioni → App → Funzioni sperimentali.
4. **Per avere il lossless devi fare tu 5 cose:** accendere Soloist, creare la chiave Soloist sul sito di Spotify, scaricare Soloist (13 MB), collegarlo dall'app Spotify di un altro dispositivo, poi (di serie va già «Automatico» = lossless sul Wi-Fi).
5. **Soloist non è mai stato provato su un telefono vero.** Nessun test sui dispositivi lo ha mai acceso (S25 il 5/12 e Tab S9 dal 5 all'11/12 hanno provato solo la parte senza Soloist). Tutto il resto di Soloist è provato solo dai test automatici.
6. **Quindi non posso dirti che il lossless funzioni.** Posso dirti che è scritto, collegato e verificato col computer. Se il tuo abbonamento lo include, e se Soloist parte su Android 17, lo scopri solo alla prima prova.
7. **I difetti di sicurezza di Soloist dei giri 2 e 3 sono chiusi nel codice** (letti uno per uno); restano da provare sul telefono (B33–B37).
8. **Prove sul dispositivo:** del grosso elenco (blocchi A e B di `PROVE-SESSIONE.md`) è stata fatta una parte della A sul Tab S9. Mai provati: orologio, PC/Connect, AirPods, Android Auto, Jam, DJ, DAC USB, tutta la B.
9. **Non fatto per scelta o non ancora:** pubblicazione e `master` (aspettano il tuo sì), campo `soloist` nel `manifest.json` (freno d'emergenza remoto), C23 (mai deciso).
10. **Cosa fare per usarlo davvero:** la sessione di prova di Soloist sul S25 (circa 1 h 30 per accenderlo, collegarlo e ascoltare in lossless). Dettagli nella sezione 3 e in fondo.

---

## 2. La tabella delle promesse

**Come leggere gli stati**
- **PROVATO** = fatto e provato sul dispositivo (dove e quando).
- **TEST** = fatto, provato solo con i test automatici.
- **PARZIALE** = fatto in parte (cosa manca).
- **NON FATTO**.
- **SCELTO DI NO** = deciso di non farlo (decisione e data).

Il «documento» è dove sta l'esito. Le cartelle sono in `docs/piano-4.0/`. «Tab» è il Galaxy Tab S9, «S25» il Galaxy S25.

### 2.1 I tre lavori del piano e l'obiettivo

| # | Promessa | Stato | Nel codice | Esito / prova |
|---|---|---|---|---|
| 1 | **A1** Engine 4.0 (sottomodulo, `engine-doctor` verde) | **PROVATO** (il motore gira sui dispositivi) | `engine.commit:1` (`e0466b46…`, R36.1), `engine.properties:2` | `engine/INTEGRAZIONE.md`, `engine/R36.1.md`. Girato sul Tab dal 5/12 e sul S25 il 5/12 |
| 2 | **A2** `:app`, `:wear`, `:core` compilano sulla 4.0 | **TEST** | — | `STATO.md` (11/12: 3.229 + 2.882 test verdi, D7 invariato) |
| 3 | **A3** Adozione vera delle parti nuove (Laboratorio, report problemi, colore, indaco al polso) | **PROVATO** sul Tab (parti viste sullo schermo); orologio **mai provato** | `FluidifyExperiments.kt:41`, `SettingsScreen.kt:485`, `ProblemReports.kt`, `FluidifyAccent.kt:9-10`, `FluidifyWearBrand.kt` | `engine/PROVE-E4.md`; Tab 5/12 notte (passi 2, 4, 5, 7, 8 OK/KO poi corretti) |
| 4 | **A4** Copia di prova con altro `applicationId` (`.e4`) che non tocca l'app vera | **PROVATO** (S25 5/12 16:12; Tab) | `app/build.gradle.kts:123` e `:169` | `PROVE-5-12-S25.md` passi 0–1 OK: nessuna scelta «Apri con» per i link Spotify; app vera intatta |
| 5 | **A5** Richieste all'engine FY-01…FY-64 | **PROVATO/TEST** (FY-01…59 chiuse); **PARZIALE** FY-60…64 | tabella in `STATO.md`, sezione «Richieste all'engine» | FY-55/56 verificate sul Tab (AA1, AB2); FY-57/58/59 a posto al codice e verificate in parte nel collaudo AC dell'11/12 (`ESITI-TAB-AC.md`); **FY-60…64 aspettano l'engine R38** |
| 6 | **A6** Prove sui dispositivi (in una sessione unica) | **PARZIALE** | `PROVE-SESSIONE.md` | Fatta solo una parte della A (sezione 4). Tab: 5/12 notte, T, V, W, X, Y, Z (6–7/12), AA, AB (7/12), AC (11/12). S25: solo 5/12 16:12–16:58 |
| 7 | **B** Piano di Soloist consegnato | **fatto** | `soloist/PIANO-SOLOIST.md` | 3/12 16:05 |
| 8 | **C** Elenco novità di Square consegnato | **fatto** | `square/NOVITA-SQUARE.md` | 3/12 16:04 |

### 2.2 Le scelte di Alessio sul piano generale (`PIANO.md` righe 46–111)

| # | Scelta | Stato | Nel codice | Esito / prova |
|---|---|---|---|---|
| 9 | **Colore** (3/12): indaco senza account, regola Pampa; copertina in riproduzione vince | **PROVATO** parte; **PARZIALE** il resto | `FluidifyAccent.kt:9-10`: «copertina, poi Store, poi Iris» | S25 5/12 passo 2: accento Iris OK. Tab 5/12 passo 1: l'accento segue la copertina. **NV**: «Iris a lettore vuoto con lo Store» (A2, A28) e il colore dello Store |
| 10 | **Orologio col player vuoto**: indaco (FY-03 ritirata) | **TEST** | `wear/.../FluidifyWearBrand.kt:7`, `MainActivity.kt:62` | Orologio mai provato nella 4.0 |
| 11 | **Funzioni sperimentali** (F8.92): sezione dell'engine, per dispositivo | **PROVATO** | `SettingsScreen.kt:485`, `FluidifyExperiments.kt:41-80` | Tab 6/12 V2 OK (riga Soloist visibile e spenta) |
| 12 | **Una sola sessione di prove, quando lo dice Alessio** | **PARZIALE** | — | Non c'è stata una sessione unica: ci sono stati giri brevi sul Tab. Il S25 è stato usato una volta sola |
| 13 | **Senza la tua app Spotify**: home personale | **PROVATO** (Tab 6/12, T2: «sezioni personali richieste» presenti) | `HomeScreen.kt:189`, `data/SpotifyHome.kt` | `correzioni/W1b.md`, `PROVE-NOTTE-TAB-5-12.md` T2 |
| 14 | **Crea playlist col motore** (Web API come riserva) | **TEST** | `MainViewModel.kt:1102` (`NativeBridge.createPlaylist`), `SpotifyApi.kt:275` | `correzioni/W1b.md`. Non provata: le prove non scrivono nella tua libreria |
| 15 | **Prova di Soloist solo a fase completa**, niente strumento prima | rispettato | — | `PIANO.md` 3/12 |

### 2.3 Correzioni di Square (C1–C26)

| Codice | Cosa | Stato | Nel codice | Esito / prova |
|---|---|---|---|---|
| C1, C22, L9 | **Pagina artista** che non funzionava più | **PROVATO** (Tab 6/12 T2 e 6/12 03:01 V5) | `MainViewModel.kt:3975-4001`, `data/Gateway.kt:69`, `PathfinderKeys.kt:62` | Daft Punk: ascoltatori, brani, singoli oltre i 10, «This Is» OK. «Ultima uscita» prima assente (KO T1), poi corretta e OK (V5) |
| C2, C3 | Segui artista/amico, salva album/playlist, spunte | **TEST** | `data/Gateway.kt:122,140`, `SpotifyLibraryWrites.kt:15`, `MainViewModel.kt:1594` | `correzioni/W1b.md`. Non provate: scrivono nella tua libreria |
| C4, C9 | Crea playlist, «privata» che nasceva pubblica | **TEST** | `SpotifyApi.kt:275`, `:424`, `:609` | Come sopra |
| C5, C6, C7, C8 | Ricerca Android Auto (max 10), nuove uscite, follower, ponte Aria | **TEST** | `correzioni/W1b.md` righe 32–35 | Android Auto mai provato (A12) |
| C10 | Senza accesso dopo un aggiornamento | **TEST** (il codice confermava il difetto, quindi fatto) | `native/vendor/librespot-core/src/cache.rs:339` | `correzioni/W1a.md`. L'aggiornamento in posto sul Tab ha tenuto l'accesso (V0, 6/12: indizio, non prova diretta) |
| C11 | Risposta strana butta giù la connessione | **TEST** | `audio_key.rs:47,61` | `W1a.md` |
| C12 | Login fermo su 127.0.0.1 | **TEST** (il codice confermava il difetto) | `auth/OAuthLoopbackReceiver.kt` | `W1a.md`. Alessio non l'aveva mai visto |
| C13 | Android congela l'app durante il login | **PROVATO** (il login sul Tab ha funzionato dopo la correzione, 5/12 L1) | `auth/SpotifyLoginKeepAlive.kt:20` | `correzioni/LOGIN-E4.md`; S25 5/12 passo 3 KO, poi Tab OK |
| C14 | Libreria che si chiude con doppioni | **TEST** | `ui/library/LibraryScreen.kt` | `square/LIBRERIA.md`. Tab T1: doppione di riferimento NV |
| C15 | Salti in pausa che consumano chiavi | **PROVATO** (Tab 6/12 01:03 T3) | `core/.../LibrespotPlayer.kt:250` | 6 salti in pausa OK |
| C16 | Chiavi già avute non ricordate | **PROVATO** (Tab 6/12 01:05) | `audio_key.rs:61` | 10 cambi di fila OK, «key 0 ms dalla cache» |
| C17 | Connessione che cade durante il caricamento | **TEST** | `native/vendor/librespot-playback/src/player.rs:45,56` | `W1a.md`. Prova di rete (Y2, 7/12, aereo ~7,3 s): riconnessione OK, ma brano **non in cache** NV |
| C18 | «Spotify rifiuta i brani» non detto | **TEST** | `core/.../KeyRefusalNotes.kt:6`, `CoreHost.kt:20` | Sul telefono NV: Spotify non rifiuta mai. Sull'orologio (promessa del 4/12) fatto in `correzioni/RIPRODUZIONE.md` |
| C19 | «Ripeti uno» che resta acceso | **SCELTO DI NO** (3/12 16:10: «è voluto, come in Spotify») | non toccato | `W1a.md` riga 24 |
| C20 | «Precedente» sul primo brano | **PROVATO** (Tab 6/12 01:05 T3) | `ui/player/PlayerState.kt:85` | OK |
| C21 | Conteggio notifica download | **TEST** | commit `1a27131b` | `W1a.md` |
| C23 | «Play» che aspetta Spotify dopo una pausa | **NON FATTO** | — | Mai citato in nessun lavoro; Fluidify limita già l'attesa a 1,5 s (`NOVITA-SQUARE.md` riga 67). Nessuna decisione esplicita di Alessio |
| C24 | Media3 1.11.1 (Android 17) | **TEST** | `gradle/libs.versions.toml:5` | `RIPRODUZIONE.md`. Prova A20 sul S25 mai fatta |
| C25 | Tasto delle cuffie ad app chiusa | **TEST** | `AndroidManifest.xml:248` (`ColdMediaButtonReceiver`) | Prova A17 / B37 mai fatta |
| C26 | Coda rifiutata dopo «suona qui» | **TEST** | `core/.../LibrespotPlayer.kt:94` | Prova A18 mai fatta (serve il PC) |

### 2.4 Ascolto, libreria, testi, aiuti, podcast, Wrapped

| # | Scelta | Stato | Nel codice | Esito / prova |
|---|---|---|---|---|
| 16 | **Smart Shuffle** (solo Soloist) | **TEST** | `soloist/.../SoloistExtras.kt:23` (comando), `SquareApp.kt:2464`, `MediaBrowseTree.kt:1029` | `soloist/S6-S7.md`. Mai provato (B8) |
| 17 | **DJ** leggero, in home, solo con Soloist | **TEST** | `ui/home/HomeScreen.kt:747`, `ui/soloist/SoloistDj.kt:67` | Mai provato (B17) |
| 18 | **Mix con transizioni** (D5) | **TEST** | `SoloistExtras.kt:4`, badge in `SoloistBadge.kt:96` | Mai provato (B5 ultima riga) |
| 19 | **Jam** con QR (D5), lettore di Google | **TEST** | `data/SpotifyJam.kt`, `ui/player/JamSection.kt`, `app/src/soloistScanner/` | Mai provata (B21, serve un secondo account e telefono) |
| 20 | **No** a «già ascoltati offline + radio», coda rifatta, equalizzatore per cuffia | **SCELTO DI NO** (3/12 16:20) | — | `PIANO.md` riga 55 |
| 21 | **L1** Vai all'album/artista | **PROVATO** (Tab 6/12 00:29 T1) | `ui/components/TrackMenuDestinations.kt`, `PlayerScreen.kt:1950` | OK («Vai all'album» apre DAMN.; l'artista apre la pagina) |
| 22 | **L5** Album intero in una playlist | **TEST** | `ui/library/CollectionBatchAdd.kt` (175 righe) | Non provata: scrive nella libreria |
| 23 | **L7** Segno «E» | **PROVATO** (Tab T1, S «HUMBLE.») | `ui/components/ExplicitMark.kt`, `SearchScreen.kt:279` | OK |
| 24 | **L8** Data di uscita | **PROVATO** (Tab T1: «14 aprile 2017» nel menu) | `ui/library/ReleaseDate.kt:17` | OK |
| 25 | **L10** Ricerca a pagine, ricerche recenti anche artisti/album/playlist | **PROVATO** (Tab 6/12 00:38; recenti 7/12 W4 L4 OK) | `MainViewModel.kt:1255` | Limite di 10 pagine e doppioni NV |
| 26 | **L11** Ordinamento per playlist | **PROVATO** (Tab 6/12 00:41) | `data/PreferencesStore.kt` | OK |
| 27 | **Testi: LRCLIB** (T1) e «più testi e basta» | **PARZIALE** | `backend/SpotifyBackend.kt:292`, `backend/lyrics/LrcLib.kt` | I testi mostrano il brano giusto (W1 OK, 6/12). Non è provato che sia stata LRCLIB a rispondere |
| 28 | **Report dei problemi** (I1, dall'engine) | **PROVATO** parte | `ui/settings/ProblemReports.kt`, `SettingsScreen.kt` | S25 5/12 passo 7 e Tab 5/12 passo 4 OK (foglio e anteprima). Preparazione ZIP e condivisione NV (regola: mai il foglio di condivisione) |
| 29 | **Connect migliore**: tasti volume (R12) e nome «(Fluidify)» (R13) | **TEST** | `RemoteConnect.kt:554`, `PlaybackService.kt:2277`, `ConnectName.kt:7` | Serve il PC: mai provato (A15, A16) |
| 30 | **Continua se chiudi l'app** (R10), spento di serie | **PROVATO** in parte (Tab 5/12 23:18 L5: la musica continua con l'interruttore, si ferma dalla notifica) | `PreferencesStore.kt:213`, `playback/KeepPlayingOnClose.kt` | NV: chiusura durante il primo caricamento a freddo |
| 31 | **No** a «non fermarti per altre app» | **SCELTO DI NO** (3/12) | — | `PIANO.md` riga 58 |
| 32 | **No** ai podcast; **no** a copertine animate Apple Music | **SCELTO DI NO** (3/12) | — | `PIANO.md` righe 59–60 |
| 33 | **Wrapped completo**: chip, storie, musica, 8 lingue, Indietro | **PROVATO** (Tab 6/12 V1; 7/12 X2) | `ui/wrapped/WrappedStories.kt`, `WrappedAudio.kt`, `data/wrapped/WrappedFeed.kt` | Visore, Indietro, pausa, accodamento OK. NV: anteprime musicali e Wrapped con Soloist |
| 34 | **Wrapped: condividere come immagine** (4/12) | **TEST** | `ui/wrapped/WrappedShare.kt` | Foglio di condivisione mai aperto nelle prove (regola) |
| 35 | **Wrapped: canzone in coda** (`WRAPPED_SONG_ADDS_TO_QUEUE`) | **PROVATO** (Tab 5/12 L6, pillola con spunta) | `WrappedStories.kt:135,147` | Ordine finale della coda NV |
| 36 | **Wrapped: niente sfondi Rive**, bastano quelli dell'engine | rispettato | `data/wrapped/WrappedFeed.kt:13` | `PIANO.md` 4/12 |
| 37 | **Ricerche recenti**, **ordine playlist**, **biografia in fondo**, **DJ in home**, **riga Soloist nascosta se non c'è** | **PROVATO/TEST** | — | Riga Soloist nascosta: verificata in codice (`FluidifyExperiments.kt:89`). Il passaggio fra build con e senza Soloist (A25) **non provato** |

### 2.5 Le scelte su Soloist (D1–D7 e il resto)

| # | Scelta | Stato | Nel codice | Esito / prova |
|---|---|---|---|---|
| 38 | **D1** Soloist sperimentale, da attivare nel Laboratorio | **PROVATO** il Laboratorio spento (Tab V2); **TEST** l'accensione | `FluidifyExperiments.kt:41-55`: conferma, solo arm64, runtime presente | Mai acceso su un dispositivo |
| 39 | **D2** Niente effetti con Soloist | **PARZIALE** | Quadrante karaoke nascosto: `PlayerScreen.kt:916,2621`, `PlayerPanel.kt:136`; badge che spiega: `SoloistBadge.kt:100-105`; nota sul crossfade: `SettingsScreen.kt:411` | Il commento in `SoloistLink.kt:88` dice che i controlli «sono nascosti o spenti»: ho trovato la regola solo per il karaoke. Per velocità, tono, riverbero e crossfade **non ho trovato** nel codice una regola che li nasconda: da verificare sul telefono, ma l'audio di Soloist non passa dalla catena degli effetti |
| 40 | **D3** Rinnovo con conferma: avviso a 7 giorni, installazione da sola a 2 giorni | **TEST** | `SoloistPolicy.kt:234-265` (`ASK_DAYS=7`, `AUTO_DAYS=2`) | Prova B24 mai fatta |
| 41 | **D4** Qualità manuale o automatica, separata Wi-Fi/dati, lossless anche Bluetooth | **TEST** | `SoloistQuality.kt:60-82`, `SoloistSettings.kt:238-297` | Vedi sezione 3. Mai provata |
| 42 | **Qualità che scende da sola se la rete non regge** | **TEST** | `SoloistPolicy.kt:285` (`SoloistQualityWatch`) | Mai provata (la modifica aspetta un momento di silenzio) |
| 43 | **D5** Mix, Smart Shuffle, Jam, DJ | vedi righe 16–19 | | |
| 44 | **D6** Prove sull'account principale | non applicabile finora | — | Nessuna prova con Soloist è stata fatta |
| 45 | **D7** Soloist dentro Fluidify con le protezioni sul download | **TEST** | `soloist/.../SoloistDownload.kt`, `SoloistBrake.kt`; `app/build.gradle.kts:215-221,246-253` | Sicurezza: sezione 3.6 |
| 46 | **Normalizzazione «come nell'app»** | **TEST** | `SoloistQuality.kt:93-123` (`NORMALIZE`) | Se è accesa, niente «bit-perfect» (badge onesto: `SoloistScreens.kt:224-233`) |
| 47 | **Soloist subentra subito con la stessa coda** (4/12) | **TEST** | `playback/SoloistLink.kt` (`TAKEOVER = AT_ONCE`) | Prova B27 mai fatta |
| 48 | **Freno d'emergenza** `experiment.soloist.off` | **PARZIALE** | `SoloistSwitch.kt:20,53`, `SoloistDownload.kt:295`; `manifest.json` **senza** campo `soloist` | Il codice lo legge; il file pubblico non lo contiene ancora (scelta del 3/12: si aggiunge alla pubblicazione) |
| 49 | **Annuncio in rete ritirato dopo 10 minuti** | **TEST** | `SoloistEngine.kt:1207` (`PAIRING_TIMEOUT_MS` = 10 minuti), `:566` | Prova B33 mai fatta |
| 50 | **Soloist sull'orologio: No**; download/file locali con Soloist: No | rispettato | `FluidifyExperiments.kt:41` (solo telefono) | `PIANO-SOLOIST.md` 5.4 |

### 2.6 Cose che il piano lascia aperte

| # | Cosa | Stato |
|---|---|---|
| 51 | Pubblicare su `master` e sullo Store | **NON FATTO** (serve il tuo sì: `PIANO.md` riga 224) |
| 52 | R38 dell'engine con FY-60…FY-64 | **NON FATTO** (lato engine) |
| 53 | AC-V1 e AC-V2: due difetti visivi in Impostazioni (titolo sovrapposto; margine perso al 200%) | **APERTI** (`ESITI-TAB-AC.md`) |

---

## 3. Il lossless, in dettaglio

### 3.1 Perché senza Soloist non c'è

- Il motore di serie (librespot, nel core Rust) riceve da Spotify solo **Ogg Vorbis a 96, 160 e 320 kbps**. Il codice lo scrive nero su bianco: «Nothing higher exists for this client, so there is no "lossless" here to choose» (`app/.../data/QualityStore.kt:14-19`). La pagina Riproduzione → Qualità di serie offre solo Automatico, Alta, Media, Bassa (`SettingsScreen.kt:973`).
- Spotify il FLAC lo manda **solo al suo player ufficiale**. Per questo Fluidify usa Soloist: il player ufficiale senza schermo, fatto girare dentro l'app (come Square 2.11).
- Quindi il lossless non «manca»: è dietro Soloist, che è una funzione **sperimentale** spenta di serie.

### 3.2 Da dove passa, file per file

| Pezzo | Dove | Cosa fa |
|---|---|---|
| **Interruttore** (Laboratorio) | `FluidifyExperiments.kt:41-55`, `SettingsScreen.kt:485` | Riga «Soloist» in Impostazioni → App → Funzioni sperimentali, con conferma. Compare solo se il telefono è a 64 bit e la build contiene Soloist (`:80-89`) |
| **Guida in 3 passi** | `ui/soloist/SoloistGuideSheet.kt`, `SoloistSetup.kt:102` (chiave), `:129` (download), `:146` (abbinamento) | Chiave → scarico di Soloist → collegamento dall'app Spotify di un altro dispositivo |
| **Chiave Soloist** | `soloist/.../SoloistKey.kt:51` (`SoloistOwnedKey`: chiave + proprietario in un solo record), `SoloistEngine.kt:424-439` | Si incolla sul telefono; va nella cassaforte; è legata all'account |
| **Qualità** | `soloist/.../SoloistQuality.kt:13-30` (Normale=2, Alta=3, Molto alta=4, **Lossless=5**), `:60-82` (regola Wi-Fi/dati) | Per ogni rete: Automatico oppure una qualità fissa |
| **Dove si sceglie** | `SoloistSettings.kt:259-297` (`SoloistQualitySection`), `SettingsScreen.kt:397` | Pagina Riproduzione, **solo con Soloist acceso**: due gruppi, Wi-Fi e dati |
| **Come arriva a Soloist** | `SoloistQuality.kt:93-123` (`SoloistPrefs`), `SoloistEngine.kt:556` | Scrive `audio.play_bitrate_enumeration=5` (e la normalizzazione) nelle preferenze di Soloist **prima di farlo partire** |
| **Cambio di qualità** | `SoloistEngine.kt:502-510` (`checkQuality`) | Soloist legge la qualità solo all'avvio: il cambio aspetta un momento senza musica e riavvia Soloist |
| **Come lo mostra** | `ui/player/SoloistBadge.kt:59-103`, `SoloistScreens.kt:211-243` | Capsula sopra la copertina: «FLAC 24/44,1» (o «Lossless», o «Bit-perfect» se anche normalizzazione spenta e DAC USB) |
| **Come lo dimostra** | `soloist/.../SoloistPcm.kt:182` (`PcmLattice`), `SoloistAudio.kt:88,265` | «Prova del reticolo»: controlla che i campioni stiano su una griglia a 16 o 24 bit, cosa che un audio con perdita non fa |
| **Uscita audio** | `SoloistOutput.kt` | Float 32 bit fino all'`AudioTrack`; con un DAC USB e Android 14+ apre in modo **bit-perfect** |
| **Pagina di Soloist** | `SoloistSettings.kt:73-107` | Righe «Lossless: sì/no» e «Bit-perfect: sì/no, perché» |
| **Guida per gli utenti** | `docs/soloist/soloist.it.md` righe 15–17, 55–58 | Dice che il lossless si sente con cavo o DAC USB, non col Bluetooth, e che consuma circa 600 MB l'ora |

### 3.3 Cosa deve fare un utente per averlo (passo per passo)

1. Avere **Spotify Premium** (se il tuo piano include il lossless nel tuo Paese: non verificato per l'Italia, `PIANO-SOLOIST.md` sezione 9).
2. Telefono a **64 bit** (S25 e Tab S9: sì).
3. Impostazioni → **App** → **Funzioni sperimentali** → riga **Soloist** → accendi e conferma. La guida si apre da sola.
4. **Passo 1, chiave:** sul sito `developer.spotify.com/dashboard/soloist`, accedi col tuo account Premium, crea la chiave, copiala e incollala **sul telefono** (mai in chat).
5. **Passo 2, download:** tocca «Scarica» (circa 13 MB, da Spotify). Fluidify controlla il file; ogni 90 giorni si rinnova.
6. **Passo 3, collegamento:** apri Spotify su un **computer o un altro telefono, sulla stessa Wi-Fi**, tocca l'icona dei dispositivi e scegli **esattamente** il nome mostrato (per esempio «Galaxy S25 · Soloist (Fluidify)»). Con lo **stesso account** di Fluidify. La finestra resta aperta fino a 10 minuti.
7. Impostazioni → **Riproduzione**: compare «Qualità di Soloist» con Wi-Fi e dati. Di serie è **Automatico**: lossless sul Wi-Fi, «Molto alta» sui dati (Normale in roaming o con il risparmio dati). Per averlo anche sui dati mobili va scelto «Lossless» a mano nel gruppo «Dati mobili».
8. Suona un brano: sopra la copertina deve comparire **«FLAC 24/44,1»** (o «FLAC 16/44,1»). Se compare solo «Soloist», il flusso non è lossless (per esempio perché il brano non lo ha, o il piano non lo include).
9. Per sentirlo davvero serve **cavo o DAC USB**. Con AirPods o altre cuffie Bluetooth il suono viene ricompresso: il badge dirà lossless, l'orecchio no.

Cose che **non** vanno col lossless: brani scaricati, file locali e video (suonano sul motore normale), e quando Soloist passa a librespot per riserva (rete assente, scadenza, errore).

### 3.4 È nella build firmata che hai installato?

**Sì, nel contenuto; non l'ho potuto controllare sul tuo telefono.**

- File: `C:\Users\casua\Documents\Fluidify-prove\Fluidify-2.1.0-beta.7-R36.1-f34b430f-release.apk` (20 MB, 12/12 08:10, SHA-256 `b3fa280f…06726e6`).
- Pacchetto `dev.pampa.fluidify`, versione 2.1.0-beta.7 (31), firmato «CN=Pampa, O=PampaStore» (impronta `82573850…37e43`): è l'app vera, sopra a quella che avevi.
- Dentro ha le **12 librerie `libsq*.so`** del runtime di Soloist (8 delle quali ho confrontato con gli hash del repo: coincidono; le 4 in C compilate sono controllate dai documenti `INTEGRAZIONE-3.md`/`5`), `extractNativeLibs=true` e nel codice le stringhe `audio.play_bitrate_enumeration`, `experiment.soloist`, `soloist.smart_shuffle` e l'indirizzo `developer.spotify.com/dashboard/soloist`.
- Dopo `f34b430f` il codice non è cambiato: sono solo documenti. Quello che ho letto è quello che c'è nell'APK.
- L'indirizzo dei sorgenti per le licenze (`SoloistSources.kt`) è già quello giusto (`github.com/Casual76/Fluidify/releases`), quindi non blocca la release con Soloist.
- **Attenzione:** le prove sui dispositivi sono state fatte con la copia `.e4` (debug, non ridotta da R8). Questa build **release** con R8 e Soloist **non è mai stata avviata su un dispositivo**. Se Soloist va in crash solo qui, sarebbe un difetto delle regole di R8: improbabile, ma non escluso.

### 3.5 È mai stato provato su un telefono vero?

**No.** Controllato in tutti i registri delle prove:

- S25 (5/12): «Soloist mai attivato» (`PROVE-5-12-S25.md` righe 79 e 104). Il giro si è fermato prima, il login di allora non funzionava.
- Tab S9 (dal 5/12 al 11/12): Soloist solo visibile e spento (V2). Il copione dice «Soloist incluso ma non si accende (serve la chiave di Alessio)» (`PROVE-NOTTE-TAB-5-12.md` riga 25) e l'ultimo giro (AC, 11/12) esclude «chiavi, abbinamento, configurazione Soloist» (`PROVE-TAB-AC.md` riga 24).
- Nessuno ha mai creato la chiave Soloist né collegato Soloist a un account.
- Quel che c'è: **3.229 test automatici verdi con Soloist** (con un Soloist finto), 12 hash del runtime verificati, manifest invariato.

### 3.6 I difetti di sicurezza di Soloist (`soloist/S8-RICONTROLLO.md`, giri 2 e 3)

Letti nel codice uno per uno. Tutti **chiusi nel codice**, provati con i test automatici, **da provare sul telefono** (B33–B37).

| Difetto aperto dopo il giro 2 / 3 | Dove è chiuso | Prova |
|---|---|---|
| Una build revocata partiva col freno ancora in lettura | `SoloistEngine.kt:514` (`refreshBrake`), `admitWithBrake` | `SoloistDownloadTest`, `SoloistEngineTest` |
| ZeroConf che sopravvive se l'app muore | supervisore nativo + limite di 10 minuti nel kernel, `SoloistEngine.kt:566,1207` | **B33 da fare** |
| Chiave scritta prima del proprietario | `SoloistKey.kt:51-63` (un solo record), `SoloistEngine.kt:424-439` | `SoloistEngineTest` |
| Arresto alla scadenza che aspetta il registro | `SoloistEngine.kt:668-710` (`watchExpiry` e `onClockChanged` fermano il processo prima del registro) | `SoloistEngineTest.processExpiryKillsBefore…` (riga 283) |
| Comandi persi in silenzio durante la riconnessione | `SoloistEngine.kt:995,1078`, `SoloistPlayer.kt:278` (`READ_COMMANDS`) | `SoloistEngineTest.reconnectSuspendsCommands…` (riga 325) |
| Scadenza al via libera, offline manuale, abbinamento annullato, tasti multimediali | chiusi nel giro 2 | B34, B35, B37 |

Aperti **per scelta tua** (5/12 11:11): fiducia in Spotify per l'origine del file (niente elenco firmato di build); rischio che un'app qualsiasi riprenda la coda dai tasti multimediali (B37).

### 3.7 Cosa manca perché tu lo possa usare davvero

In ordine:

1. **Una prova su un telefono vero, con la build che hai installato.** Senza questa non si sa se parte, se l'account ha il lossless, se Soloist ruota bene su Android 17. Le prove sono B2 (accendere), B3 (chiave e download), B4 (collegamento), B5 (suono e reticolo), B6 (comandi): circa 1 h 30. Servono: il tuo S25, il PC con Spotify sulla stessa Wi-Fi, la chiave Soloist.
2. **Un modo di scoprirlo.** Oggi in Riproduzione → Qualità (la pagina che apri per prima) non c'è nessuna parola su «lossless» né su Soloist; la scelta lossless compare solo dopo aver acceso Soloist (`SettingsScreen.kt:397`). È una scelta di piano (Soloist è sperimentale), ma da lì non lo trovi. Una riga di rinvio sarebbe poca cosa.
3. **Sapere se il tuo piano lo ha.** Il piano lo dice: «non verificato che il lossless sia attivo per l'account di Alessio; lo dirà la prima prova» (`PIANO-SOLOIST.md` sezione 9). Se non lo ha, Soloist suona alla qualità più alta disponibile e il badge non dice «FLAC».
4. **La qualità sui dati mobili.** Di serie, l'automatico sui dati dà «Molto alta»; il lossless sui dati va scelto a mano.
5. **Cavo o DAC USB** per sentirlo.
6. **I controlli di sicurezza sul telefono** (B33–B37) prima di dire «beta» a qualcun altro.

---

## 4. Le prove sul dispositivo che restano

Dall'elenco unico `PROVE-SESSIONE.md` (circa 7 h 15 il blocco A + 7 h 45 il blocco B + S8):

**Fatte, in tutto o in parte (Tab S9 e un pezzo di S25):** A1 (installazione `.e4`), A2 (Iris, solo la prima schermata), A3 (libreria e pagine, Tab), A4 (pagina artista e home, Tab), A5 (C15, C16, C20), A10 (parte), A11, A14 (parte), A21, A22 (visore), A24 (otto lingue sul Tab), A26 (Wrapped), A27 (tedesco).

**Mai fatte:**
- **Tutto il blocco B (Soloist):** B1–B37.
- **PC/Connect:** A15 (volume remoto), A16 (nome «(Fluidify)»), A18 (C26), B11, B12.
- **Orologio (Watch7):** A9, A19, B13. L'orologio non è mai stato collegato nelle prove della 4.0.
- **AirPods:** A8 (volume basso con file locale e video), B14.
- **Android Auto / DHU:** A12.
- **Tasto delle cuffie ad app chiusa:** A17, A20, B37.
- **Jam con secondo telefono:** B21.
- **Pubblicazione:** A13 e A25 (passaggio fra build con e senza Soloist).
- **Prove di sicurezza B33–B37:** mai iniziate.
- **Condivisione di una storia del Wrapped e ZIP dei problemi:** il foglio di Android non si tocca nelle prove (regola).
- **Altri non verificabili:** C18 (serve che Spotify rifiuti i brani), C14 con un doppione vero, chiusura dell'app durante il primo caricamento a freddo (R10), tenuta del bordo durante la pausa (FY-59, Home/Libreria/Cerca), TalkBack, lettore in orizzontale.

---

## 5. Cosa manca, in ordine di importanza per te

1. **Provare Soloist e il lossless sul tuo S25** con la build firmata che hai installato (sezione 3.7, punto 1). È l'unico pezzo che ti interessa e non è mai stato provato.
2. **Verificare se il tuo piano Spotify ha il lossless**: lo dirà la prima prova (badge «FLAC 24/44,1» o solo «Soloist»).
3. **Provare la build release con R8 e Soloist** su un dispositivo: finora Soloist è stato visto solo nei test e sulla copia debug.
4. **Una riga che porti al lossless dalla pagina Qualità** (oggi il lossless non è nominato lì).
5. **Le prove di sicurezza B33–B37** (circa 1 h 40), prima di qualunque «beta».
6. **Le prove con gli altri apparecchi**: PC (volume, nome, trasferimenti, C26), orologio, AirPods, Android Auto, Jam.
7. **Il campo `soloist` in `manifest.json`** (freno d'emergenza remoto): da aggiungere alla pubblicazione.
8. **I difetti visivi AC-V1 e AC-V2** in Impostazioni e le richieste all'engine FY-60…64 (R38).
9. **Chiarire D2** (velocità, tono, riverbero e crossfade nascosti con Soloist: oggi solo il karaoke lo è).
10. **C23** («Play» che aspetta): mai deciso. Nessuna conseguenza visibile oggi.
11. **Pubblicazione su `master` e sullo Store**: solo con il tuo sì.
