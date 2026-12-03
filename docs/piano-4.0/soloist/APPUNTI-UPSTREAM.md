# Appunti: Soloist in Square, commit per commit

Appunti tecnici per chi farà il lavoro (fasi S1–S8 di [PIANO-SOLOIST.md](PIANO-SOLOIST.md)). Letti il 3/12/2026 con `git show` / `git log` in sola lettura sul remoto `upstream` (Lelonio/Square), a `upstream/master` = `62633757` (2.12.0). Percorsi abbreviati: `java/` = `app/src/main/java/dev/lelonio/square/`.

## 1. I 30 commit di Soloist

Trovati con `git log -i --grep=soloist 9e9064a3..upstream/master` più `61e5ffa0` (contributore esterno, PR #262). Nessun commit tocca i file di Soloist dopo `6c5b0f28`. Il ramo `upstream/soloist-android` è antenato di `upstream/master` (nessun commit proprio).

| Commit | Data | File, righe (+/−) | File toccati (stringhe tradotte escluse) |
|---|---|---|---|
| `fa0666d7` | 16/11 | 32, +3230/−28 | `app/build.gradle.kts`, `dev/AndroidManifest.xml`, `dev/.../SoloistProbe.kt`, `data/RemoteConnect.kt`, `data/SpotifyApi.kt`, `playback/PlaybackService.kt`, `playback/ReverbTuning.kt`, `playback/StreamQuality.kt`, `playback/soloist/{SoloistAudio,SoloistEngine,SoloistPlayer,SoloistRuntime}.kt`, `ui/MainViewModel.kt`, `ui/components/GlassPullDownButton.kt`, `ui/player/{FloatingMiniPlayer,PlayerScreen}.kt`, `soloist/README.md`, `soloist/pulse/pulse.c`, `soloist/seccomp/{audit,guard}.c` |
| `1e8b5716` | 17/11 | 36, +1400/−28 | runtime in `assets/soloist/lib/` (poi spostato), `playback/AudioOutput.kt`, **`playback/HiFi.kt`**, `PlaybackService.kt`, `soloist/{SoloistAudio,SoloistDownload,SoloistEngine,SoloistRuntime,ZeroConf}.kt`, `ui/onboarding/OnboardingScreen.kt`, `ui/settings/{SettingsScreen,SoloistSetup}.kt`, `pulse.c` |
| `1649147f` | 17/11 | 17, +183/−53 | `app/build.gradle.kts` (jniLibs, `useLegacyPackaging`, targetSdk 35), `SoloistEngine.kt`, `SoloistRuntime.kt`, `app/src/soloist/jniLibs/arm64-v8a/libsq*.so` (12), `soloist/README.md`, **`soloist/launch/launch.c`** |
| `ae351ca4` | 17/11 | 3, +12/−4 | `SoloistRuntime.kt` (`isSupported`), onboarding, impostazioni |
| `82820389` | 17/11 | 18, +109/−5 | ritorno a librespot: `SoloistEngine.kt` (`giveUp`, `retry`, `failed`), `SoloistDownload.kt`, `SoloistRuntime.kt`, impostazioni |
| `59d72d90` | 17/11 | 2, +19 | licenze del runtime in `soloist/README.md` e nelle impostazioni |
| `6fb47fa4` | 17/11 | 4, +105/−3 | `set_queue`: `SoloistEngine.kt`, `SoloistPlayer.kt`, `native/src/remote.rs` |
| `d04a8883` | 17/11 | 6, +214/−32 | download su librespot, resto su Soloist: `PlaybackService.kt`, `StreamQuality.kt`, `PlayerScreen.kt`, `NativeBridge.kt`, `native/src/ffi.rs`, `librespot-playback/src/player.rs` |
| `6d5e27cb` | 17/11 | 2, +12/−2 | coda tenuta nel passaggio; riavvio se rifiuta ogni play |
| `0fe510c7` | 17/11 | 2, +41/−3 | tutta la lista a librespot; autoplay fermo |
| `d9e9ae8e` | 19/11 | 15, +900/−70 | **centrale**: `PreferencesStore.kt`, `NativeBridge.kt`, `AudioOutput.kt`, `LibrespotPlayer.kt`, `PlaybackService.kt`, `SoloistAudio/Engine/Player.kt`, `MainViewModel.kt`, `libsqpulse.so`, `native/src/ffi.rs`, **`librespot-connect/src/{lib,state}.rs`** (`HIDE_DEVICE`), `soloist/README.md`, `pulse.c` |
| `705e9176` | 19/11 | 9, +364/−34 | Mix: `AudioLevel.kt`, `AudioOutput.kt`, `Mixes.kt`, `SoloistEngine/Player.kt`, `PlaylistScreen.kt`, `MixAurora.kt`, `PlayerScreen.kt` |
| `8e847e28` | 20/11 | 26, +848/−237 | **Android 17** (`launch.c`, `libsqlaunch.so`), DJ, voce, guida in 3 passi (`SoloistGuide.kt`, `SetupPieces.kt`), un solo ABI locale |
| `73158056` | 20/11 | 1, +23/−2 | collegato quando lo dice il WebSocket (`signedIn`) |
| `3e64d78e` | 20/11 | 5, +93/−2 | `pulse.c` offre 1,5 s e cresce; posizione dal timestamp di Soloist; cache 300 MB–2 GB |
| `299220bd` | 20/11 | 1, +17/−2 | `PlaybackService.kt`: riavvio del motore lasciato acceso |
| `2fa39b1d` | 20/11 | 6, +70/−3 | salti fatti altrove; `nativeSpclient` (`ffi.rs`, `remote.rs`) |
| `7ae478f6` | 20/11 | 24, +864/−6 | **Jam**: `data/Jam.kt` (198 righe), `ui/player/JamSection.kt` (317), `AndroidManifest.xml`, `MainActivity.kt`, `DevicePicker.kt`, `SpotifyLink.kt` |
| `3c905ec8` | 20/11 | 4, +28/−45 | testi giusti con l'automix |
| `fba72a35` | 20/11 | 7, +435/−404 | nuova onboarding di Square (non si prende) |
| `38b6122c` | 20/11 | 1, +14/−2 | crash: `follow()` chiamato nel costruttore prima che la mappa fosse pronta |
| `c6f28aea` | 26/11 | 1, +11/−3 | DJ che non ricomincia |
| `6de91320` | 28/11 | 22, +1865/−230 | **centrale**: `PreferencesStore.kt`, `RemoteConnect.kt`, `NativeBridge.kt`, `AudioFocusController.kt`, `AudioOutput.kt`, `ConnectName.kt`, `LibrespotPlayer.kt`, `Mixes.kt`, `PlaybackService.kt`, `Soloist*`, `ZeroConf.kt`, `MainActivity.kt`, `MainViewModel.kt` (615 righe cambiate), `SettingsScreen.kt`, `native/src/{engine,ffi,remote}.rs` |
| `61e5ffa0` | 28/11 | 3, +729/−68 | buffering non contato, skip e pausa veloci (`SoloistAudio/Engine/Player.kt`) |
| `b4a7d7b9` | 30/11 | 1, +13/−1 | `LibrespotPlayer.kt`: aspettare il dispositivo attivo |
| `45a76710` | 30/11 | 1, +18/−5 | secondo login senza rete |
| `04615937` | 30/11 | 1, +30 | `MainViewModel.kt`: lista mandata a un altro telefono |
| `f54c4b8a` | 30/11 | 2, +22/−5 | file locali su librespot; `symphonia_decoder.rs` |
| `498ad164` | 30/11 | 7, +77/−5 | dissolvenza librespot→Soloist: `NativeBridge.kt`, `LibrespotPlayer.kt`, `PlaybackService.kt`, `native/src/{engine,ffi}.rs`, **`librespot-connect/src/{lib,spirc}.rs`** |
| `6c5b0f28` | 30/11 | 1, +44/−9 | README |

Commit vicini, non marcati «soloist» ma utili: `7ebf1c80`, `390b26a7`, `b5d2777b` (PR #262: orologio fermo nei caricamenti, comandi Spirc non bloccanti, salvataggi della coda asincroni), `009433af` (formato e bitrate reali sul tasto qualità), `53e50d63` (gateway di Spotify prima della Web API).

## 2. I file di Soloist a `62633757`

| File | Righe |
|---|---|
| `java/playback/soloist/SoloistPlayer.kt` | 1913 |
| `java/playback/soloist/SoloistEngine.kt` | 1493 |
| `soloist/pulse/pulse.c` | 1083 |
| `java/playback/soloist/SoloistAudio.kt` | 454 |
| `soloist/launch/launch.c` | 308 |
| `app/src/dev/java/.../dev/SoloistProbe.kt` | 299 |
| `java/playback/soloist/SoloistRuntime.kt` | 185 |
| `java/playback/soloist/SoloistDownload.kt` | 163 |
| `java/ui/settings/SoloistSetup.kt` | 125 |
| `java/ui/onboarding/SoloistGuide.kt` | 89 |
| `java/playback/soloist/ZeroConf.kt` | 57 |
| `soloist/seccomp/audit.c`, `guard.c` | 44, 45 |
| `java/data/Jam.kt`, `java/ui/player/JamSection.kt` | circa 200, 320 |
| `java/playback/HiFi.kt` | circa 100 |

Binari nel repository di Square (`app/src/soloist/jniLibs/arm64-v8a/`, blob a `62633757`): `libsqc.so` 1.716.616 byte, `libsqm.so` 591.960, `libsqld.so` 201.344, `libsqgcc.so` 133.768, `libsqatomic.so` 67.800, `libsqrt.so` 67.664, `libsqdl.so` 67.592, `libsqpthread.so` 67.592, `libsqpulse.so` 25.096, `libsqlaunch.so` 13.688, `libsqguard.so` 4.592, `libsqaudit.so` 3.472. Totale circa 2,96 MB.

## 3. Dettagli che servono a chi lo rifà

### Avvio (`SoloistEngine.launch`)

```
libsqlaunch.so <filesDir>/soloist/soloist libsqld.so --library-path <home>/lib @BIN \
  -n <nome Connect> -D <home>/data -C <home>/cache -z <MB> -i 100 -w 127.0.0.1:0 -v -k <chiave>
```

Ambiente: `GLIBC_TUNABLES=glibc.pthread.rseq=0`, `SQ_LD_AUDIT=libsqaudit.so`, `SQ_LD_PRELOAD=libsqguard.so`, `SSL_CERT_FILE`, `HOME`, `TMPDIR`, `SQUARE_PCM_FIFO`, `SQUARE_XFADE_MS`, `SQUARE_XFADE_MAX_MS`, `SQUARE_XFADE_FLAG`, `SQUARE_XFADE_CONF`. Directory di lavoro: `home` (per `/proc/self/cwd/r`). In Fluidify: nomi `FLUIDIFY_*` o lasciare quelli di Square? Più semplice tenere i nomi di Square in `pulse.c` (meno differenze da seguire) e documentarlo.

### Righe del log lette da Square (fragili)

`ZeroConf service on port (\d+) path (\S+)`, `client expires in (-?\d+) days`, `logged in as (\S+)`, `device_id=([0-9a-f-]{8,})`, `websocket server listening on 127\.0\.0\.1:(\d+)`, `\bcodec: (\w+)`, `FileStreamer file average bitrate: (\d+)`, `CURL error: 6|7`, `GainCalculator … is_speech: true|false`, `calculateAutoTransition … YES`, `getAudioTransition: crossfade|gapless`. Alternative più stabili: i file `ws.addr`/`ws.port` che Soloist scrive nella cartella dati (documentazione ufficiale), l'evento `auth_state` del WebSocket, il codice d'uscita 10 per la scadenza, `--version` per la data della build.

### Preferenze interne di Soloist (`SoloistRuntime.writeQuality`)

In `data/settings/Users/*/prefs`: `audio.play_bitrate_enumeration`, `audio.play_bitrate_non_metered_enumeration` (5 lossless, 4 molto alta, 3 alta, 2 normale), `audio.play_bitrate_non_metered_migrated=true`, `audio.normalize_v2`. Lette solo all'avvio: cambiare qualità o normalizzazione riavvia Soloist.

### Protocollo della FIFO (`pulse.c` ↔ `SoloistAudio`)

Pacchetto: `SQPC`, un byte di tipo, tre di riempimento, lunghezza u32 little-endian, dati. Tipi: `H` (u32 frequenza, u32 canali, u32 codifica: 1 = s16, 2 = float), `A` (PCM), `P` pausa, `R` ripresa, `F` svuota, `N` brano nuovo udito dopo una dissolvenza, `L` (u32 ms in anticipo, 5 volte al secondo). File di configurazione `SQUARE_XFADE_CONF`: `<ms tenuti in anticipo> <ms di dissolvenza>`, riletto ogni secondo; `SQUARE_XFADE_FLAG`: presente al momento di un salto chiesto dall'app.

### Comandi Connect (`SoloistEngine.playBody`)

`{"command":{"endpoint":"play","context":{"uri":…,"url":"context://…","metadata":{},"pages":[{"tracks":[{"uri":…}]}]},"play_origin":{"feature_identifier":"square","feature_version":"1"},"options":{"skip_to":{"track_index":i,"track_uri":…},"seek_to":ms,"initially_paused":bool,"player_options_override":{…}}}}` mandato con `NativeBridge.remoteCommand(deviceId, json)`. Lista propria dell'app: contesto `spotify:internal:square`. DJ: `url` = `hm://lexicon-session-provider/context-resolve/v2/session?contextUri=…`, `feature_identifier` `dj`. Coda: `endpoint` `set_queue` con `next_tracks`, `prev_tracks`, `queue_revision`. Per Fluidify: scegliere il `feature_identifier` (proposta: `fluidify`) e il nome del contesto proprio (`spotify:internal:fluidify`).

### Tempi e soglie

`RESTART_PATIENCE_MS` 30 s, `REGISTER_GRACE_MS` 30 s (Spotify impiega fino a mezzo minuto a conoscere un dispositivo appena collegato), 8 tentativi di `play` con attesa crescente fino a 3 s, 3 risposte 404/410 → riavvio; due uscite entro 30 s → si rinuncia; controllo della build ogni 24 h; riprova del login dopo 10 s e poi ogni minuto; pausa: traccia trattenuta, svuotata dopo 350 ms; cache = 1/10 dello spazio libero fra 300 MB e 2 GB.

### Cose di Square da non copiare

1. `SoloistRuntime.install` copia ed eseguibilizza tutto quello che sta in `getExternalFilesDir(null)/soloist/`, anche nelle build di rilascio: solo nella build di prova.
2. Chiave in chiaro in `filesDir/soloist/key`: cifrarla (cassaforte dell'engine) e passarla solo al processo.
3. `ZeroConf.announce` a ogni avvio: solo durante il collegamento.
4. Stesso nome Connect per librespot e Soloist (`ConnectName`, `6de91320`): nome unico per Soloist (vedi PR #277 di Square, aperta).
5. Nessun controllo che l'account di Soloist sia quello dell'app.
6. Download senza controlli sul file, senza hash registrato, senza build di riserva.
7. Conversioni float→intero con `2^n − 1` e troncamento (`AudioOutput.writeFloat`, `SoloistAudio.toShorts`, `pulse.c` `to_s16`): usare potenze di due e arrotondamento (e dither quando si scende a 16 bit).
8. Runtime come binari già pronti nel repository: ricostruirlo da Debian con hash fissati e verificare che venga identico.
9. `38b6122c`: non far partire la raccolta dello stato nel costruttore del player.

### Strumento di prova

`app/src/dev/.../SoloistProbe.kt`: un `BroadcastReceiver` esportato ma protetto da `android.permission.DUMP` (solo la shell di adb), che fa `run`, `stop`, `reset`, invia comandi e richieste `spclient`. Utile da portare **solo nella build di prova** per le sessioni sui dispositivi (scadenza simulata, uccisione del processo, contatore del reticolo).

## 4. Prerequisiti nel core Rust (confronto JNI)

Funzioni `NativeBridge_native*` presenti in `upstream/master:native/src/ffi.rs` e assenti in Fluidify, con il commit che le ha introdotte (`git log -S`):

| Funzione | Commit | Serve a Soloist |
|---|---|---|
| `nativeSetConnectHidden` | `d9e9ae8e` | Sì |
| `nativeSpclient` | `2fa39b1d` | Jam |
| `nativeSetKeepSounding` | `498ad164` | Sì |
| `nativeIsSounding` | `77de9f63` | Sì |
| `nativeSetSkipFade` | `38e8142a` | Sì |
| `nativeSetHoldEnd` | `f285c71d` | Timer |
| `nativePlayingCodec`, `nativePlayingKbps` | `009433af` | Badge |
| `nativeSetNormalisation` | `6de91320` | Sì |
| `nativeSetNetworkGone` | `5760c94e` | Facoltativo |
| `nativeDj*` | `34f02214` | No |
| `nativeSetMixPlan`, `nativeTracksMixAnalysis` | `1fe0d944` | No |
| `nativeCreatePlaylist`, `nativePlaylist*`, `nativeSetPlaylist*`, `nativeSetInRootlist`, `nativeSetLanguage`, `nativeSetLocalFiles`, `nativeSetOfflineOnly`, `nativeSetSleepTimer`, `nativeSetTrimSilence`, `nativeTracksAudioAttributes` | vari | No |

Già in Fluidify: `remoteCommand`, `remoteState`, `contextTracks` (e molte funzioni proprie: `nativeTransferTo`, `nativePullPlayback`, `nativeRemoteQueue*`, `nativeLoadOwnedQueue`, `nativeSetDeviceType`…).
