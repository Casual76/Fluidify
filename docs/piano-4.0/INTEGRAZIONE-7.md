# Fluidify 4.0 · Integrazione 7

- **Base** `8183d762` su `t3/fluidify-4`. Contiene tre unioni: l'aggancio del Fluid Engine R38 (`c023f105`), la
  correzione d'avvio (`01cf423e`) e la correzione di Soloist (`792fb8d1`).
- **Ramo di verifica** `t3/fluidify-soloist-ritocchi`. Sopra la base c'è un solo commit di codice, `36dd1805`, con
  gli ultimi tre ritocchi di Soloist ([Ritocchi finali](correzioni/SOLOIST-COLLEGAMENTO.md#ritocchi-finali)).
- **Fluid Engine** R38, sottomodulo a `2f13ea06` (`v4.0.0-r38`), non toccato.
- **Non ancora uniti** `t3/fluidify-prestazioni` e `t3/fluidify-componenti`. Non ho toccato i loro file.

## I conflitti risolti a mano

L'orchestratore ha risolto a mano i conflitti fra Soloist e la R38 in quattro file. Le corse li esercitano tutti, e
nessuna prova cade:

| File | Che cosa c'era in conflitto | Chi lo prova |
|---|---|---|
| `app/…/ui/soloist/SoloistGuideSheet.kt` | La guida di Soloist: le fasi nuove del collegamento (`SoloistPairPhase`, «Riprova») da un lato, le modifiche della R38 alla stessa schermata dall'altro | `SoloistSaltoEsteticoTest` (19 test), `SaltoNarrowPhoneTest`, e la compilazione dell'APK |
| `app/src/main/res/values-hi/salto_estetico.xml` | Da Soloist le etichette nuove `salto_soloist_waiting_pc` e `salto_soloist_starting` al posto di `salto_soloist_connecting`; dalla R38 le traduzioni hindi riviste. Le parole brevi della goccia (`salto_soloist_download`, `_connect`, `_retry`) non ci sono più, come nel lato R38 | la fusione delle risorse di `:app:assembleDebug`, `SaltoNarrowPhoneTest` in hindi |
| `app/src/test/…/ui/SaltoNarrowPhoneTest.kt` | La prova del telefono stretto con le due fasi nuove (`CONNECTED_NO_CHANNEL`, `CONNECTED_UNREACHABLE`) e l'etichetta letta da `soloistPairAction()`/`soloistPairPendingLabel()` | sé stessa: 3 test, verdi in entrambe le corse |
| `app/src/test/…/ui/soloist/SoloistSaltoEsteticoTest.kt` | Le prove della guida su entrambi i lati | sé stessa: 19 test, verdi in entrambe le corse |

**Nessuna correzione dell'unione è servita.** Nessuna prova è caduta per un errore dell'unione, e non ho cambiato
nessuno dei quattro file.

## Le corse

Tutte via `gradle-slots`, come nelle consegne precedenti:
- Java 21 (`/usr/lib/jvm/java-21-openjdk-amd64`) e `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`;
- `-Pkotlin.daemon.jvmargs=-Xmx4096m --max-workers=2 --no-daemon --no-watch-fs --no-build-cache --continue`;
- il wrapper LF, `sh gradlew.lf`, passato al runner dopo `--`.

Le due corse sono su `36dd1805`. Le ho lanciate una dopo l'altra, non insieme, per non arrivare al limite
`inotify`. Prima di ognuna ho tolto gli XML e i rapporti di prova dei moduli. Log, XML e rapporto del manifest sono
sulla VM in `build/soloist-rit/`, cartella non tracciata.

| Corsa | Esito | Durata | Attesa | Picco RAM | XML JUnit | Manifest release |
|---|---|---:|---:|---:|---|---|
| `fy-integr7-con-soloist` (`-Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a :app:assembleDebug :wear:assembleDebug :app:checkReleaseManifestComponents :wear-protocol:test :soloist:testDebugUnitTest :core:testDebugUnitTest :wear:testDebugUnitTest :app:testDebugUnitTest`) | **PASS** | 15 min 12 s | 0 s | 15.153 MB | **444 classi, 3.351 test**, 0 falliti, 0 errori, 0 saltati | **PASS**, uguale alle 89 voci di `release-soloist.txt` |
| `fy-integr7-senza-soloist` (`:app:checkReleaseManifestComponents :app:testDebugUnitTest :wear:testDebugUnitTest`) | **PASS** | 13 min 10 s | 0 s | 13.534 MB | **393 classi, 2.917 test**, 0 falliti, 0 errori, 0 saltati | **PASS**, 85 voci, uguali a `release.txt` |

`checkReleaseManifestComponents` confronta l'insieme esatto delle voci con la base e fallisce a ogni voce in più o
in meno, quindi il PASS vale «uguale». Per la corsa senza Soloist ho confrontato anche il rapporto con la base.

**Nessuna caduta per `inotify`**: niente da rilanciare. In entrambi i log c'è la solita riga
`Exception in thread "DefaultDispatcher-worker-2 …"` senza seguito, già annotata nelle corse precedenti. Nessun XML
ha errori.

| Modulo | Con Soloist, classi / test | Senza Soloist, classi / test | Corse di Soloist, prima dell'unione (con / senza) |
|---|---:|---:|---:|
| `:app` | 353 / 2.714 | 353 / 2.714 | 350 / 2.683 · 350 / 2.683 |
| `:core` | 16 / 63 | — | 16 / 62 |
| `:soloist` | 20 / 274 | — | 20 / 262 |
| `:wear` | 40 / 203 | 40 / 203 | 40 / 203 |
| `:wear-protocol` | 15 / 97 | — | 15 / 97 |
| **Totale** | **444 / 3.351** | **393 / 2.917** | 441 / 3.307 · 390 / 2.886 |

Le prove in più vengono dai rami uniti dopo quelle corse (R38, correzione d'avvio, terzo giro di Soloist) e dai tre
test dei ritocchi finali, tutti in `:soloist` (274 su `36dd1805`, cioè 271 più i 3 nuovi).

### `cargo test --lib` in `native/`

**PASS**: 59 test passati, 0 falliti, 0 ignorati (`cargo test --lib --offline`, 43 s).

### Corse brevi durante i ritocchi

Sono descritte in [Ritocchi finali](correzioni/SOLOIST-COLLEGAMENTO.md#ritocchi-finali):
- `fy-soloist-rit-prima`: FAIL, 4 su 87, come doveva;
- `fy-soloist-rit-prima-casi`: FAIL, 11 su 12, come doveva;
- `fy-soloist-rit-mirata-1`: FAIL, 2;
- `fy-soloist-rit-mirata-2`: **PASS**, 274.

## APK debug e librerie native

Gli APK della corsa con Soloist sono sulla VM e non vanno installati:
- `app/build/outputs/apk/debug/app-debug.apk`, 68.558.600 byte, SHA-256
  `9df5440e669864974b0d07be8e173809ea62d0f80e622ec27fe4e7246afe9800`;
- `wear/build/outputs/apk/debug/wear-debug.apk`, 152.766.972 byte.

Le 12 librerie di Soloist in `lib/arm64-v8a/` dell'APK del telefono coincidono con quelle del rapporto di Soloist.
Le otto glibc coincidono con `soloist/runtime/glibc/SHA256SUMS`. Le quattro compilate dall'NDK sono uguali a quelle
della consegna di Soloist (`libsqguard.so` `12995b63…`, `libsqlaunch.so` `7ec55dbb…`, `libsqaudit.so`
`2a813436…`, `libsqpulse.so` `7992925b…`): i ritocchi non toccano il codice C.

## Che cosa resta

- Unire `t3/fluidify-prestazioni` e `t3/fluidify-componenti`, poi rifare le due corse.
- Questo ramo va unito in `t3/fluidify-4` dall'orchestratore.
