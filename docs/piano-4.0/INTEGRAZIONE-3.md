# Integrazione 3 — tutti i lavori della 4.0 compilati insieme

Lavoro del 4 dicembre 2026, ramo `t3/fluidify-integrazione-3`, partito da `bbf256eb`
(`t3/fluidify-4` dopo l'unione di Soloist S6–S7). Engine alla R24 `4ee0b3df`, non modificato.

Dentro ci sono, per la prima volta tutti insieme: Soloist S4–S5 e il Laboratorio (`6fbc4cdb`),
il debito tecnico (`de96badf`), libreria e pagine (`42acd2ef`), il volume AirPods (`89d27a2a`),
il Wrapped (`bf3e05ff`) e Soloist S6–S7 (`bbf256eb`).

## In breve, per Alessio

- **Tutto compila insieme al primo colpo**: telefono e orologio, il core Rust (con le funzioni
  nuove della libreria e quelle di Soloist), Soloist, e le due versioni del controllo del
  manifest della `release` (con e senza Soloist).
- Dopo il debito tecnico i vecchi 36 rossi sono **spariti**. Di **quasi 3.000 prove** ne sono cadute
  **3**, tutte nella stessa prova (`ConnectRefreshTest`), per un incrocio fra la Jam di S7 e la
  prova della lista dei dispositivi. Per chi usa l'app non c'era nessun difetto. Corretto con una
  riga, e ora sono **verdi**.
- **Lingue**: tutte le frasi del telefono e dell'orologio esistono in tutte le 8 lingue. **Nessuna
  frase da aggiungere**. Il debito tecnico ha chiuso anche l'arretrato vecchio.
- **APK di prova `.e4`** pronti: telefono e orologio con lo stesso pacchetto e lo stesso
  certificato, nessun link di Spotify, e le 12 librerie di Soloist dentro.
- Una cosa **da decidere, non corretta qui** perché cambierebbe il comportamento: quando è
  Soloist a dire da solo «sto suonando», per esempio perché il PC ha premuto play, si riprende
  l'audio anche dalle storie del Wrapped o dal navigatore. librespot invece in quel caso si ferma.
  I dettagli sono sotto, in «Da guardare».
- La **lista unica di collaudo** è in [PROVE-SESSIONE.md](PROVE-SESSIONE.md), divisa in due blocchi:
  - **A, senza Soloist**: circa 4 h 35 min;
  - **B, Soloist**: circa 6 h 50 min.

## Come è stato preparato il worktree

Come in [INTEGRAZIONE-2](INTEGRAZIONE-2.md):

- `local.properties` con il solo `sdk.dir` (ignorato da git);
- sottomodulo `engine` scaricato al commit registrato `4ee0b3df` (R24), senza modifiche;
- `JAVA_HOME` sul JDK 21 di Android Studio, solo per il processo della build;
- core Rust ristretto a `arm64-v8a,armeabi-v7a`.

## Le corse

Tutte passate dalla coda condivisa del PC.

| Corsa | Esito | Cosa |
|---|---|---|
| `fy-int3-tutto` | FAIL, solo per 3 test (sotto) | 28 min 32 s, senza attesa in coda, picco di RAM 7,7 GB. Con `--continue -Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a`: `:app:assembleDebug :wear:assembleDebug :app:checkReleaseManifestComponents :wear-protocol:test :soloist:testDebugUnitTest :core:testDebugUnitTest :wear:testDebugUnitTest :app:testDebugUnitTest`. Compilati il Kotlin, il core Rust per due ABI, il C di Soloist e i due APK. Il controllo del manifest della `release` **con** Soloist è passato |
| `fy-int3-senza-soloist` | PASS | 104 s. **Senza** Soloist: `:app:checkReleaseManifestComponents` (passa: nessun componente fuori dall'elenco `release.txt`), poi l'app compilata col lettore vuoto e 23 prove (`ConnectRefreshTest` 3, `SpotifyJamTest` 6, `SoloistUiTest` 4, `FluidifyExperimentsTest` 6, `AudioFocusTakeBackTest` 4), tutte verdi dopo la correzione |
| `fy-int3-con-soloist` | PASS | 115 s. **Con** Soloist, dopo la correzione: `:app:assembleDebug` (l'APK del telefono rifatto con la correzione), `:app:checkReleaseManifestComponents` (passa sull'elenco `release-soloist.txt`) e 105 prove in 17 classi: tutte quelle di `ui.player` (dove sta la lista dei dispositivi con la Jam) più `SpotifyJamTest`, `SoloistUiTest`, `FluidifyExperimentsTest`, `AudioFocusTakeBackTest`. 0 rossi |

Il controllo `checkReleaseManifestComponents` non richiede una build `release` completa: legge solo
il manifest unito della `release`. Gira in pochi secondi, come in S6–S7 (`fy-soloist-rev-c`).

### Test, modulo per modulo (`fy-int3-tutto`)

| Modulo | Test | Rossi |
|---|---|---|
| `:app` (telefono) | 2.485 | 3, tutti di `ConnectRefreshTest` (sotto). Ora verdi |
| `:core` | 62 | 0 |
| `:wear` (orologio) | 201 | 0 |
| `:wear-protocol` | 97 | 0 |
| `:soloist` | 137 | 0 |

Rispetto all'integrazione 2 (2.377 test sul telefono, 37 rossi) il telefono ha 108 test in più.
Sono quelli della libreria, del Wrapped, del volume AirPods, del debito e di Soloist S4–S7.
I 36 rossi vecchi sono verdi, come promesso dal debito tecnico. È verde anche la prova degli
AirPods che cadeva a caso nell'integrazione 2 (`AirPodsTileObservationTest`).

## I rossi

### `ConnectRefreshTest` (3 test): incrocio fra Soloist S7 e la prova della lista dei dispositivi — corretto

- **Errore**:
  - `ClassCastException: android.app.Application cannot be cast to dev.lelonio.square.SquareApplication`;
  - punto: `JamSection.kt:73`, chiamata da `DevicePicker.kt:196` (`DeviceList`);
  - test caduti: `unavailableWebApiRetainsClusterSelection`,
    `httpFailureRetainsClusterSelectionWithoutFreshCluster`,
    `emptyListShowsTheFailureInsteadOfAnEmptySuccess`.
- **Chi si scontrava**:
  - S7, con la revisione `b39ecd86` («Jam legata all'account»), ha messo la Jam sotto la lista dei
    dispositivi, e `JamSection` prendeva **subito** l'`Application` dell'app per leggere l'account;
  - `ConnectRefreshTest`, che c'era già e che il debito ha tenuto verde, disegna la stessa lista
    con un'`Application` semplice (`@Config(application = Application::class)`), senza avviare
    tutta l'app.

  Le corse di S6–S7 provavano solo alcune classi del telefono (`SoloistUiTest`, `SpotifyJamTest`,
  …), non tutte: per questo non l'avevano visto.
- **Per chi usa l'app**: nessun difetto. Nell'app vera l'`Application` è sempre `SquareApplication`.
- **Correzione** (`46587102`, una riga in `app/.../ui/player/JamSection.kt`): l'account si legge
  in modo pigro (`by remember { lazy { … } }`), cioè solo quando la Jam lavora davvero:
  aggiornamento, avvio, ingresso, uscita. Il comportamento dell'app non cambia. Senza Soloist e
  senza Jam la sezione esce subito, come prima, senza toccare l'account.

## Gli incroci controllati

| Incrocio | Cosa ho guardato | Esito |
|---|---|---|
| `AudioFocusController` (Wrapped) con Soloist e AirPods | Il Wrapped ha cambiato `requestFocus(takeBack)`: se il focus è nostro ma sospeso (chiamata, navigatore, musica delle storie), un play chiesto dalla persona lo richiede davvero ad Android. Chi lo usa: `LibrespotPlayer` (l'eco del motore con `takeBack = false`), `AirPodsExoOutput` (file locali e video: play della persona, giusto il valore di serie) e `SoloistLink.newPlayer` (sotto) | compila e le prove passano (`AudioFocusTakeBackTest` 4/4, prove AirPods tutte verdi). **Un punto da decidere**, sotto in «Da guardare» |
| `PlaybackService` (S4–S5) e volume AirPods | Il volume AirPods (`249360ec`) è nato **dopo** S4–S5 (base `363ea171`) e cambia solo `PlaybackAirPodsMediaBridge.kt`; l'uscita di Soloist passa da `AirPodsExoOutputs.bind` come file e video, quindi prende la stessa correzione. S6–S7 non tocca il ponte AirPods | a posto |
| `native/src/ffi.rs` e `lib.rs` (L5 e S4–S5) | L5 aggiunge `nativeAddTracksToPlaylist` (`collection::like_many`, `playlists::add_tracks`); S4 aggiunge `nativeSetSoloistOwns`, `nativeSetKeepSounding`, `nativeSetConnectHidden`, `nativeIsSounding`. Funzioni diverse. Le **87** funzioni `external` di `NativeBridge.kt` hanno tutte il loro `Java_…` in `ffi.rs`, con lo stesso nome, e i tipi dei parametri di quelle nuove corrispondono (un nome sbagliato si vedrebbe solo sul telefono, non in compilazione) | a posto |
| `HomeScreen.kt` (Wrapped e DJ) | Il chip e la pagina del Wrapped stanno in alto; la riga «DJ» (S7) sta in fondo, prima degli avvisi, ed esce solo mentre suona Soloist. La riga «DJ» compare con **tutti** i filtri, anche sotto «Wrapped»: era già così in S7 (compare con ogni filtro), non è un errore | a posto |
| `SquareApp.kt` | Ci sono sia il tasto shuffle di S7 (Smart Shuffle con Soloist) sia l'`onEnqueue` del Wrapped sia le modifiche di libreria e pagine (L1, L5, L8, L10, L11) | a posto |
| `strings.xml` | Nessuna chiave doppia (aapt avrebbe fermato la build), lingue complete (sotto) | a posto |

## Da guardare (non corretto: cambierebbe il comportamento)

**Soloist che riparte da solo si riprende il focus.**

**Dove**:
- `soloist/src/main/java/dev/lelonio/square/playback/soloist/SoloistPlayer.kt:194-204`
  (`followFocus`, riga 200);
- `app/src/main/java/dev/lelonio/square/playback/SoloistLink.kt:349`
  (`override fun request(): Boolean = focus.requestFocus()`);
- `core/src/main/java/dev/lelonio/square/playback/AudioFocusController.kt:78-106`.

**Come funziona oggi.**
- Quando **Soloist dice da solo** che sta suonando, `followFocus` chiama `focus.request()`.
  Succede quando un PC preme play sul telefono, oppure quando arriva un suo stato in ritardo.
- `focus.request()` passa da `requestFocus()` con `takeBack = true`, il valore di serie.
- Dopo il Wrapped, se il focus è nostro ma **sospeso**, questo lo richiede davvero ad Android.
  È il caso delle storie del Wrapped che suonano, del navigatore che parla, di un vocale.
- Android lo concede: Soloist **toglie l'audio alle storie** (o al navigatore) e suona.
- Durante una telefonata Android dice di no, e Soloist si ferma: lì va bene.

**librespot, nello stesso caso, fa il contrario** (`LibrespotPlayer.kt:2277`):
- usa `requestFocus(takeBack = false)`;
- se il focus è sospeso si rimette in pausa;
- è proprio la regola che il Wrapped ha scritto per l'«eco» del motore.

Prima del Wrapped era anche peggio: con il focus sospeso `requestFocus()` diceva sempre di sì, e
Soloist suonava sopra la chiamata.

**Scenario**:
1. Soloist suona.
2. Si aprono le storie del Wrapped: Soloist va in pausa e la musica della storia parte.
3. Dal PC si preme play su «S25 · Soloist».
4. Soloist riparte e le storie restano mute.

Con librespot, invece, il telefono resterebbe in pausa.

**Correzione possibile**, piccola ma **cambia il comportamento**, quindi non fatta:
- dare a `SoloistFocus.request` un parametro `takeBack`;
- in `followFocus` chiamare `request(takeBack = false)` e fermarsi se il focus è sospeso, come
  librespot;
- adeguare i finti `SoloistFocus` nei test di `:soloist`.

Il comportamento di oggi va **visto sul telefono**: prova **B16** di [PROVE-SESSIONE.md](PROVE-SESSIONE.md)
(storie del Wrapped con Soloist), più un play dal PC durante le storie.

## Lingue

Controllate con uno script tutte le chiavi traducibili (`string`, `plurals`, `string-array`, senza
`translatable="false"`) di `values/` contro `-it`, `-de`, `-es`, `-fr`, `-hi`, `-pt`, `-tr`:

| Cartella | Chiavi in `values/` | Mancanti per lingua |
|---|---|---|
| `app/src/main/res` (telefono) | 1.167 | 0 in tutte e 7 |
| `wear/src/main/res` (orologio) | 196 | 0 in tutte e 7 |
| `app/src/soloistProbe/res` (pagina di prova di Soloist) | 11 | 0 |
| `soloist/src/main/res` | 4 | 0 |

**Nessuna chiave aggiunta.** Il debito tecnico (900 traduzioni) ha chiuso anche l'arretrato
più vecchio della 4.0 che l'integrazione 2 aveva lasciato (138 frasi del telefono, 12
dell'orologio). Le frasi nuove di libreria, Wrapped e Soloist S6–S7 erano già tradotte nei loro
rami.

Nello stesso controllo: in tutte le lingue i segnaposto (`%1$s`, `%d`, …) sono gli stessi
dell'inglese, e non c'è nessun apostrofo senza escape.

## Gli APK

Telefono dalla corsa `fy-int3-con-soloist` (con la correzione), orologio da `fy-int3-tutto` (la correzione non lo tocca), in `debug`, cioè la copia di prova `.e4`,
con Soloist e il core Rust `arm64-v8a` + `armeabi-v7a`. Firmati con la chiave di **debug** del PC:
la coppia firmata la fa l'orchestratore.

| APK | Percorso | Pacchetto | Note |
|---|---|---|---|
| Telefono | `D:\t3-worktrees\Fluidify\t3-1b1d5f23-6cd698f472490fce\app\build\outputs\apk\debug\app-debug.apk` | `dev.pampa.fluidify.e4`, 2.1.0-beta.7 (31), «Fluidify E4 Test» | 66 MB; core e 12 librerie di Soloist in `arm64-v8a` |
| Orologio | `D:\t3-worktrees\Fluidify\t3-1b1d5f23-6cd698f472490fce\wear\build\outputs\apk\debug\wear-debug.apk` | `dev.pampa.fluidify.e4`, 2.1.0-beta.7 (31), «Fluidify E4 Test» | 149 MB; core in `arm64-v8a` e `armeabi-v7a` |

**Controlli** (con `aapt2` e `apksigner` del Build Tools 37):
- **Stesso certificato** sui due APK: SHA-256 `d7a409a3…12497e` (debug).
- **Nessun filtro Spotify** nel manifest di nessuno dei due: niente `spotify:`, niente
  `open.spotify.com`, niente `link.tospotify.com`.
- **Le 12 librerie di Soloist** stanno in `lib/arm64-v8a/` del telefono: `libsqatomic`,
  `libsqaudit`, `libsqc`, `libsqdl`, `libsqgcc`, `libsqguard`, `libsqlaunch`, `libsqld`, `libsqm`,
  `libsqpthread`, `libsqpulse`, `libsqrt`. Accanto c'è `libsquarecore`, il core Rust.
- Il telefono ha anche `x86_64` (solo librerie di terzi, senza core): è il filtro delle ABI del
  telefono, uguale all'integrazione 2.

## Lista unica di collaudo

In [PROVE-SESSIONE.md](PROVE-SESSIONE.md): tutte le prove sui dispositivi dei singoli lavori, senza
doppioni, in due blocchi.

| Blocco | S25 | Tab S9 | Orologio |
|---|---|---|---|
| **A, senza Soloist** | circa 4 h | circa 35 min | circa 25 min, insieme al telefono |
| **B, Soloist** | circa 5 h 20 min | circa 1 h 30 min | circa 25 min, insieme al telefono |

Le liste di partenza sono:
- engine, W1a, W1b, volume AirPods, libreria e Wrapped per il blocco A;
- S4–S5, S6–S7 e il passo 14 del Wrapped per il blocco B.

Due prove toccano il **foglio di condivisione** di Android: lo ZIP di «Segnala un problema» e il
link della Jam. Sono segnate: si apre il foglio e si chiude con Indietro, senza scegliere niente.

## Commit

| Commit | Cosa |
|---|---|
| `46587102` | Jam: l'account si legge solo quando la Jam serve (S7 contro la prova di Connect) |
| (questo) | `PROVE-SESSIONE.md` e `INTEGRAZIONE-3.md` |
