# Fluidify e il contratto orologio v1 di Pampa Store (15/12)

Decisione di Alessio: l'app per l'orologio si installa e si aggiorna solo da Pampa Store, che parte dalla nostra
consegna (`WatchInstaller`/`WatchAdb`, `WatchUpdateCoordinator`, `WearChannelIo`, `WatchFileServer`,
`WatchApkValidation`, `wear/update/*`). Il contratto è arrivato dall'engine il 15/12. Il piano dello Store è sulla VM in
`/home/builder/pampa-store-orologio/PIANO-OROLOGIO.md`.

## Punto 2: com'è l'APK per orologio di Fluidify

| Regola del contratto | Fluidify oggi | Quando |
|---|---|---|
| Stesso `applicationId` del telefono | Sì, `dev.pampa.fluidify` (`.e4` nelle build di prova) | Già |
| Stessa chiave di firma del telefono | Sì, la stessa configurazione `release`; in debug la chiave di debug del PC | Già |
| APK unico, senza split | Sì, nessuno split | Già |
| Librerie native anche a 64 bit | Sì, `arm64-v8a` e `armeabi-v7a` (`x86_64` solo nelle build per l'emulatore) | Già |
| Allineamento a 16 KB | Sì sull'ultimo APK provato (`zipalign -c -P 16`): da ricontrollare su una release nuova | Già, da riverificare |
| `<uses-feature android.hardware.type.watch>` | Sì | Già |
| `com.pampa.store.WEAR_APK` in `<application>` | **Aggiunto oggi**, accanto al nostro `dev.pampa.fluidify.WEAR_APK`, che la nostra consegna controlla ancora | 15/12 |
| `targetSdk` ≥ 35, `minSdk` ≥ 33 | Sì, 36 e 36 | Già |
| `versionCode` sempre crescente | Sì, è quello del telefono (letto da `app/build.gradle.kts`) | Già |
| Niente consegna o aggiornamento da sé | **No**: `wear/update/*` aggiorna l'app da sola | Alla release di passaggio |
| Niente `REQUEST_INSTALL_PACKAGES` | **No**: arriva da `engine-update` e serve all'aggiornamento da sé | Alla release di passaggio, con `tools:node="remove"` |
| Non chiedere né rinunciare alla proprietà degli aggiornamenti | Da verificare in `wear/update/*` quando si toglie | Alla release di passaggio |

## Alla release di passaggio (coordinata con lo Store, dopo la sua prova sul Galaxy Watch 7)

- Sul telefono il tasto «Installa/Aggiorna sull'orologio» apre `pampastore://watch/dev.pampa.fluidify` con
  `ACTION_VIEW` e `setPackage("com.pampa.store")` (`com.pampa.store.debug` per le prove). Se lo Store manca si apre la
  pagina di download dello Store.
- Sull'orologio si tolgono `wear/update/*` e `REQUEST_INSTALL_PACKAGES`.
- Nel `manifest.json` la sezione `app.wear` la scrive il publisher leggendo l'APK firmato. `manifest-wear.json` non serve
  più. L'APK per orologio va come asset della stessa release GitHub del telefono.
- Fino ad allora la nostra consegna resta com'è e non ci si fanno lavori nuovi.

## Risposte dello Store (15/12)

- **Store mancante:** si apre `https://github.com/Casual76/Pampa-store/releases/latest` con `ACTION_VIEW`, senza `setPackage`.
- **Build di prova:** nel link va `BuildConfig.APPLICATION_ID`; il pacchetto dello Store è `com.pampa.store` in release e
  `com.pampa.store.debug` in debug. Lo Store di prova riconduce `<pacchetto>.debug` a `<pacchetto>`. Lo Store di prova
  riconosce i suffissi `.debug`, `.dev` ed **`.e4`**: il nostro link sarà `pampastore://watch/dev.pampa.fluidify.e4` con
  `setPackage("com.pampa.store.debug")`. Lo Store release non accetta mai pacchetti con suffisso. Impronta del certificato
  delle `.e4` firmate sul PC mandata allo Store: `d7a409a3686ee645449d08741e8015af3f2fef436058167b0b86b6003e12497e`.
- **Account e Aria:** `AppPolicy.DEV_SUFFIXES` e `AiAssistPolicy.DEV_SUFFIXES` dell'engine non conoscevano `.e4`. Chiesto di
  aggiungerlo nella R39: è una probabile causa di «serve Pampa Store» sulla `.e4` (O1 di `ESITI-15-12.md`).
- **`versionCode`:** lo stesso del telefono va bene. Lo Store confronta solo fra build per orologio; ogni nuova build per
  orologio deve avere un numero più alto della precedente. Riconosce l'APK da `uses-feature` e `com.pampa.store.WEAR_APK`.
- **Decisioni di Alessio sullo Store per l'orologio:** sul polso gestione e catalogo; senza telefono, dopo 7 giorni
  l'orologio aggiorna da solo le app installate se l'opzione è attiva, è in carica e su un Wi-Fi senza costi; un invio
  interrotto riparte da zero; le app già installate passano allo Store al primo aggiornamento, con una conferma sul polso
  e i dati intatti. Il passaggio coordinato viene dopo la prova O1 dello Store sul Galaxy Watch 7.

## Contratto v1.1 (15/12, sera): controllo di Fluidify

| Regola | Esito |
|---|---|
| L'APK del telefono non porta nessun segno dell'orologio (`uses-feature` watch, `com.pampa.store.WEAR_APK`, `wearable.standalone`) | **OK**: zero segni sia nella release `Fluidify-2.1.0-beta.7-R36.1` sia nella `.e4` `4a4003db`. Telefono e orologio sono già due APK distinti (moduli `app` e `wear`) |
| APK per orologio da 1 byte a 100 MiB | **OK la release** (`wear-release.apk` 24,1 MB, minificata). **No la `.e4` di debug**: `wear-debug.apk` 143,7 MB, senza R8 e con `x86_64` per l'emulatore |
| `abis`: almeno una a 64 bit | **OK**: `arm64-v8a` e `armeabi-v7a` (più `x86_64` solo in debug e `dev`) |
| Repository `Casual76/Fluidify`, download solo HTTPS da GitHub, chiave release `825738…37e43` | Da controllare alla release di passaggio, quando il publisher scrive `app.wear` |

**Da fare prima delle prove con lo Store di prova:** una variante `.e4` per l'orologio sotto i 100 MiB, firmata con la chiave di debug del PC (`d7a409a3…`, l'unica impronta di prova mandata allo Store): R8 e riduzione delle risorse come in release, senza `x86_64`. La variante `dev` non va bene, perché prende la chiave release, che lo Store di prova non accetta con il suffisso.

**Nota dell'engine (15/12, 22:1x):** il peso della `wear-debug` (143,7 MB) viene in buona parte da `material-icons-extended`, che `engine-wear` si porta dietro come `api` tramite `engine-ui`. La correzione nell'engine è CV-13 (R40). `storeE4` con R8 resta la soluzione giusta.
