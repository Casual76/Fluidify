# Stato — Fluidify 4.0 (engine 4.0 + Soloist)

Riprendibile: chi riparte legge questo file, poi [PIANO.md](PIANO.md).

## Ultimo aggiornamento

2026-12-04 04:03 — orchestratore di Fluidify (Opus 5.5 xhigh, Claude terziario).

## Dove siamo

- Ramo d'integrazione `t3/fluidify-4` (da `master` `215d59aa`), su `origin`. Contiene piano, stato, piano di Soloist, elenco delle novità di Square e, dal merge **`fbf010e0`** (20:00), l'**engine 4.0 R23** con le tappe A1+A2+A4. Sottomodulo `engine` della cartella principale aggiornato alla R23.
- Upstream (Lelonio/Square) scaricato: 2.12.0 `62633757`.
- Engine:
  - **R23 `15ac8e6eeb3891f71d9a436782b1df32a145730a`** in uso (lotto verde: 15.135 prove, 0 cadute).
  - **R24 `4ee0b3dff1aeb03aaf2d3c2570bbae799570930e`** arrivata il 4/12 alle 01:39 (15.191 prove, 2 cadute della galleria non legate e verdi alla riesecuzione): F8.92 = FY-01 (Laboratorio, `fluidExperimentsSection(lab)`) e F8.90. Girata ad A3 alle 01:39.
  - **R25** (nel lotto dell'engine dal 4/12 02:09, hash atteso in mattinata): l'indaco F8.91 = FY-02 (più blu, voluto da Alessio: `#504CC7` chiaro / `#8A89E2` scuro), F8.94 = FY-04 e F8.93.
- Orchestratore dell'engine: thread `de03f6aa-4554-40f4-8fd1-abdcf2ed6bd5`.

## Subagenti

| Lavoro | Modello | Partito | Stato | Dove consegna |
|---|---|---|---|---|
| A. Engine 4.0 (A1+A2+A4) | GPT-6.2 Sol ultra (Codex), worktree | 15:35 | **finito** ~19:55, `cfb67647` su origin, unito in `fbf010e0` | ramo `t3/fluidify-engine-4`, `docs/piano-4.0/engine/INTEGRAZIONE.md`, `RICHIESTE-FY.md` |
| A3. Adozione vera della 4.0 | stesso thread di A (Sol ultra) | 20:00 | **finito** il 4/12 (`31993898`, R24): report dei problemi in Informazioni (ZIP da salvare o condividere; diagnostica spenta di serie e locale, `endpoint = null`), sezione «Funzioni sperimentali» collegata al Laboratorio F8.92 (appare quando S6 registra Soloist), C20 (`d8a57f41`), indaco al polso col player vuoto. Corse `engine-doctor`, `fy-a3-r23-cablaggio`, `fy-a3-r23-ui`, `fy-a3-c20`, `fy-a3-r24-finale` PASS. Lista unica di collaudo: `docs/piano-4.0/engine/PROVE-E4.md` (~90 min). **Unito il 4/12 alle 01:53** (merge `69677ccf`, senza conflitti); sottomodulo della cartella principale alla R24 | ramo `t3/fluidify-engine-4` |
| INT-2. Integrazione di R24 + A3 con il resto | Opus 5.5 high (Claude terziario), worktree da `69677ccf` | 4/12 01:53 | **finito e unito** alle 03:00 (merge `c8cb221d`): compila al primo colpo; telefono 2.377 test, rossi = i 36 noti + 1 test AirPods intermittente (gara di tempi nel test, codice AirPods uguale a `master`); traduzioni 4.0 aggiunte in de/es/fr/hi/pt/tr (13 frasi per lingua); privacy dello ZIP verificata (niente token, Client ID, chiave Soloist, email, cache; `endpoint = null` non manda niente; resta solo lo screenshot se allegato, con avviso e pennarello). APK `.e4` (firma di debug): `D:\t3-worktrees\Fluidify\t3-fe5599d8-262cb6de4153cac9\app\build\outputs\apk\debug\app-debug.apk` e `…\wear\build\outputs\apk\debug\wear-debug.apk` | `docs/piano-4.0/INTEGRAZIONE-2.md` |
| W3-V. Volume che resta basso con AirPods (file locale/video, DEBITO.md 4.1–4.2) | Opus 5.5 high (Claude terziario), worktree da `de96badf` | 4/12 03:57 | al lavoro (scelta tecnica dell'orchestratore: è un difetto, si corregge) | ramo `t3/fluidify-volume-airpods`, `docs/piano-4.0/correzioni/VOLUME-AIRPODS.md` |
| S6–S7. Soloist interfaccia (guida, pagina, qualità Wi-Fi/dati, badge, effetti nascosti) e funzioni (Smart Shuffle, Mix, Jam, DJ leggero) | Opus 5.5 xhigh (Claude terziario), worktree da `6fbc4cdb` | 4/12 03:24 | al lavoro | ramo `t3/fluidify-soloist-ui`, `docs/piano-4.0/soloist/S6-S7.md` (FY-30…) |
| W3-W. Wrapped completo (H1) | Opus 5.5 xhigh (Claude terziario), worktree da `c8cb221d` | 4/12 03:00 | **consegnato** (`a0a793cd` su origin): chip in home solo in stagione e solo se Spotify lo offre, pagina dell'anno, storie con pausa/salto/TalkBack/«Rimuovi animazioni», dati via librespot solo in memoria, anteprime di 30 s su un player a parte (la canzone dell'utente si ferma e riparte, coda intatta), 8 lingue, nessuna libreria nuova (niente Rive né Roboto Flex). `fy-wrapped-test1` PASS. FY-10/11/12 a bassa priorità. **Revisione** (Opus high) partita alle 04:03, anche sulla convivenza con Soloist S4–S5. Non unito | ramo `t3/fluidify-wrapped`, `docs/piano-4.0/wrapped/WRAPPED.md` (FY-10…) |
| W3-L. Libreria e pagine (L1, L5, L7, L8, L9 interfaccia, L10, L11, C14) | Opus 5.5 high (Claude terziario), worktree da `c8cb221d` | 4/12 03:00 | **consegnato** (`7a271bdd` su origin): C14, L1, L5, L7, L8, L9, L10, L11 fatte; `fy-libreria-test-l9` PASS, nessun rosso nuovo. **Revisione** (Opus high, partita alle 03:35): 5 problemi veri (L5: chiudere il foglio non ferma il lotto e un secondo tocco ne avvia un altro → brani doppi; L5: errore a metà e «riprova» rimette tutto; L5: 2 richieste per brano; L10: pagine chieste senza fine sotto un tipo; L8: data assente dalla ricerca). **Rimandato a correggere alle 03:42**, con l'aggiunta in blocchi da 100 col motore. Scelta tecnica dell'orchestratore: L5 deve aggiungere molti brani in un'operazione sola col motore (blocchi da 100), non uno alla volta e senza dipendere dall'app Spotify di Alessio. Non unito | ramo `t3/fluidify-libreria`, `docs/piano-4.0/square/LIBRERIA.md` (FY-20…) |
| W3-D. Debito tecnico (36 rossi della base, test AirPods intermittente, ~150 frasi vecchie in 6 lingue) | Sonnet 5.5 xhigh (Claude terziario), worktree da `c8cb221d` | 4/12 03:00 | **finito e unito** (`a2f580f5`, merge `de96badf` alle 03:57): i 36 rossi della base ora verdi (7 test rimasti indietro, 11 ambienti di prova sbagliati, 18 catture di schermata che non scrivevano il PNG), test AirPods stabile, 900 traduzioni (150 frasi × 6 lingue), testi rovinati corretti; solo test e risorse, nessun codice dell'app. Trovato un difetto vero: con AirPods e file locale/video il volume resta basso dopo uno spostamento nel brano → correzione partita (W3-V) | ramo `t3/fluidify-debito`, `docs/piano-4.0/DEBITO.md` |
| B. Piano Soloist | Opus 5.5 xhigh (Claude terziario), cartella condivisa | 15:35 | **finito** 16:05, `353e2639` | `docs/piano-4.0/soloist/PIANO-SOLOIST.md` |
| C. Novità di Square | Sonnet 5.5 xhigh (Claude terziario), cartella condivisa | 15:41 | **finito** 16:04, `4d3eafb8` | `docs/piano-4.0/square/NOVITA-SQUARE.md` |
| W1a. Correzioni del core | Opus 5.5 high (Claude terziario), worktree da `c74e51a8` | 16:25 | **consegnato** `a842284d` su origin: C10, C11, C16, C15, C17, C18, C21, C12 fatte; C20 bloccata (tocca l'interfaccia) → passata ad A3 alle 22:34. Test JVM 63/64 (il rosso `I04…DuringFadeUsesTheLatestPlay` c'era già su `c74e51a8`), Rust 9/9, build Android arm64 verde. **Revisione** (Opus high, partita alle 22:34): 3 problemi veri (C15: salto in pausa che sopravvive al passaggio ad altro dispositivo e scavalca la scelta fatta dal PC; C15: dopo una telefonata riparte un attimo il brano vecchio; C18: un timeout conta come rifiuto e mostra «colpa dell'account»), più dubbi su C12/C18/C21. Rimandato a correggere alle 22:46; **tutto corretto** fino a `e4e51751` (fy-w1a-rev-test 88/89 con il rosso già noto, fy-w1a-rev-build PASS; C15 ricontrollato dall'orchestratore). **Unito il 4/12 alle 00:18** (merge `a729e792`). Prove sul telefono in `docs/piano-4.0/correzioni/W1a.md` (~35 min) |
| W1b. Dati di Spotify | Opus 5.5 xhigh (Claude terziario), worktree da `c74e51a8` | 16:25 | **finito e unito** alle 22:02 (merge `bc287b5a`): C1–C9, C22, dati L9, LRCLIB; dopo la revisione corretto il difetto della rootlist (`6021cbce`, ricontrollato dall'orchestratore), i minori, home personale e crea playlist senza l'app di Alessio. Corsa `fy-w1b-final` PASS (201 test). Prove sul telefono in `docs/piano-4.0/correzioni/W1b.md` (~30 min) |
| INT-1. Build d'integrazione di `t3/fluidify-4` (R23 + W1a + W1b + S1–S3) | Opus 5.5 high (Claude terziario), worktree da `a729e792` | 4/12 00:18 | **finito**: compila tutto al primo colpo, nessun rosso nuovo (telefono 2.373 test con i soli 36 rossi già noti; core 58, orologio 201, protocollo 95, soloist 75 tutti verdi). APK `.e4` con Soloist: telefono `D:\t3-worktrees\Fluidify\t3-6e8cfa18-7a437380e6b4ddec\app\build\outputs\apk\debug\app-debug.apk`, orologio `D:\t3-worktrees\Fluidify\t3-6e8cfa18-7a437380e6b4ddec\wear\build\outputs\apk\debug\wear-debug.apk` (stesso certificato `d7a409a3…12497e`, niente filtri Spotify, 12 librerie Soloist solo con la proprietà). Unito alle 01:24 (merge `9c836f2f`) | `docs/piano-4.0/INTEGRAZIONE-1.md` |
| S4–S5. Soloist player, servizio, Connect, orologio | S4 prima parte: thread di S1–S3 (Opus 5.5 xhigh); resto: agente nuovo (Opus 5.5 xhigh) | 4/12 01:24 | **S4, S5 e Laboratorio finiti** (`40df7007` su origin; `fy-soloist-lab` e `fy-soloist-s5` PASS; 87 test in `:soloist`, 97 protocollo Wear). Soloist è `experiment.soloist` nel Laboratorio (spento, conferma, solo arm64; `.off` → freno anche col rinnovo ad app chiusa; aggiunto `engine-config` a Gradle). Ritorno a librespot dalla stessa coda/posizione; dispositivo Connect di Soloist = «questo telefono» (lezione #261); controllo account dalla lista dei dispositivi (2 min); orologio su librespot con `phoneEngine` nell'istantanea. Coda già in corso → Soloist alla coda successiva (`SoloistLink.TAKEOVER` per cambiarlo). **Revisione indipendente** (Opus xhigh, partita alle 02:31): conferma che senza Soloist non cambia niente; **9 problemi veri** (il più grave: uscita dall'account con Soloist davanti che si ferma a metà e lascia `SOLOIST_OWNS` acceso; poi coda che parte in pausa, niente focus audio, flag non azzerati a fine servizio, calo breve che sposta la coda per sempre, vecchia coda di librespot verso il PC, controllo dell'account che non scatta, `HIDE_DEVICE` solo in memoria, coda troncata a ~10 brani al ritorno). Rimandato a correggere alle 02:51; **tutto corretto** fino a `42c5644e` (`fy-soloist-rev2`, `rev2b` PASS; `:soloist` 100 test, `:core` 62; senza Soloist il servizio non cambia, ricontrollato dall'orchestratore). **Unito il 4/12 alle 03:24** (merge `6fbc4cdb`). Prove sul telefono: 18 passi, ~3 h 35 sul S25, 55 min sul Tab S9 | ramo `t3/fluidify-soloist`, `docs/piano-4.0/soloist/S4-S5.md` |
| S1–S3. Soloist runtime, motore, audio | Opus 5.5 xhigh (Claude terziario), worktree da `fbf010e0` | 20:00 | **finito** ~21:45, `f19fcef9` su origin. glibc/libgcc/libatomic ricostruite da Debian 13.8 e identiche a Square; C compilato con l'NDK; `pulse.c` senza crossfade né volume sui campioni; uscita audio propria (non `AudioOutput`, che è a 16 bit). Test 56/56. **Revisione di sicurezza** (Opus xhigh): 11 problemi veri (il più grave: il volume del telefono può saltare al massimo all'apertura di uno stream; poi rinnovo che non scatta senza la riga di scadenza, Soloist acceso con un altro account, binario alterato non riparato, concorrenza dei download…). Rimandato a correggere alle 22:08; **tutti e 11 corretti** (`4bd9f3c7..e53882a2`, 75 test, `fy-soloist-rev1` PASS; volume ricontrollato dall'orchestratore). **Unito alle 22:27** (merge `d867cc66`). Prove sul telefono dopo S4: ~2 h sul S25, 45 min sul Tab S9. Rischio residuo annotato: il server ZeroConf di Soloist resta in ascolto sulla Wi-Fi (nessuna opzione documentata per spegnerlo); limitato dal fermo con account diverso | ramo `t3/fluidify-soloist`, `docs/piano-4.0/soloist/S1-S3.md`, `soloist/RICHIESTE-FY.md` (FY-04…) |

Task id (per `task_status` / `task_cancel`):
- A (e A3, stesso thread): `node:delegated-task:command%3Amcp%3A5eb44abd-3934-4b01-a4c9-34d0f7d1935c%3Adelegate-task%3A6bfeb36a-30f6-46db-a1ab-26350a015502`; A3: `node:delegated-task:command%3Amcp%3Adba55029-b212-4b17-b617-c638bbb3ab0c%3Athread-send%3A98f2b2db-4b40-4739-bbb7-f43dc5f00cc1`
- B: `node:delegated-task:command%3Amcp%3A5eb44abd-3934-4b01-a4c9-34d0f7d1935c%3Adelegate-task%3A0b8821a5-9eef-496a-a857-a2acdee04577`
- C: `node:delegated-task:command%3Amcp%3A5eb44abd-3934-4b01-a4c9-34d0f7d1935c%3Adelegate-task%3A1ec8fff4-8c1a-4bb4-851b-4834970bef3a`
- W1a: `node:delegated-task:command%3Amcp%3A95682e7c-99b5-40bc-96e4-12ea845d4347%3Adelegate-task%3A2a93dd12-7b4c-4ed6-a1e9-9fb5ad4fa9e3`
- W1b: `node:delegated-task:command%3Amcp%3A95682e7c-99b5-40bc-96e4-12ea845d4347%3Adelegate-task%3A575c0dad-8833-4b38-96bf-6506ac6f1329`
- Revisione W1b: `node:delegated-task:command%3Amcp%3A4f86b7e9-126f-4fa0-ac7d-248b683152db%3Adelegate-task%3A41d02662-2c5e-4aef-82c6-88870b36faf3` (finita)
- W1b correzioni: `node:delegated-task:command%3Amcp%3A4f86b7e9-126f-4fa0-ac7d-248b683152db%3Athread-send%3Aa8020254-c84c-445b-81f5-84d18d836c03`
- S1–S3: `node:delegated-task:command%3Amcp%3Adba55029-b212-4b17-b617-c638bbb3ab0c%3Adelegate-task%3A9a8b0801-ffce-47b5-a265-d4c735bf77ee` (finito)
- Revisione sicurezza S1–S3: `node:delegated-task:command%3Amcp%3A81e3da39-1b43-400f-bd67-1eb94b6e9066%3Adelegate-task%3A77ed779a-0a73-4ee6-9e85-7871c7e69748`
- Revisione W1a: `node:delegated-task:command%3Amcp%3A401dfe6a-045d-48c4-800f-4ab1272f9d2d%3Adelegate-task%3Aa1700309-be14-40e6-920a-b3c2a7cab7a1`
- S1–S3 correzioni dalla revisione: `node:delegated-task:command%3Amcp%3A83eafc6c-66ba-4778-88a7-76a087d75621%3Athread-send%3A66708626-cfe3-413f-b456-3ecb305ebc33`
- INT-1: `node:delegated-task:command%3Amcp%3Aeb43358a-e5f0-41cb-b26d-466d9fda91f9%3Adelegate-task%3A8d84b8db-e270-4db3-bbec-49daf4591f9e`
- S4–S5: `node:delegated-task:command%3Amcp%3A37cac895-ddae-463c-a9c5-309929bf8dfb%3Athread-send%3Af34eb87b-73f4-4b9f-9c60-a398401f6130`
- INT-2: `node:delegated-task:command%3Amcp%3Af9f00d97-8a24-400f-bed0-f7159517f9f1%3Adelegate-task%3A2b99e04f-e5fb-4e22-b0af-a1c6b2d89b96`
- S4 fine + S5 (agente nuovo): `node:delegated-task:command%3Amcp%3Ad470d145-94de-4730-9cab-12d46f05fdb9%3Adelegate-task%3Afd10a2c1-9bbe-4bd3-a4a5-44e171b7085a`
- Revisione S4–S5 + Lab: `node:delegated-task:command%3Amcp%3Acdd1ad64-efb1-4238-984a-952ab7708bc7%3Adelegate-task%3A04a0a46f-72bb-4696-b381-f26e93bde231`
- S4–S5 correzioni dalla revisione: `node:delegated-task:command%3Amcp%3A66f6b375-e3d6-493f-b344-6d9ee41561cf%3Athread-send%3Adf049960-0745-4968-9241-550b25d0ac50`
- S6–S7: `node:delegated-task:command%3Amcp%3Aa4e16fa7-2ff5-4ff1-acdd-0d71c401e936%3Adelegate-task%3A2dfe95d5-6ee5-4780-a555-4923acc0f313`
- W3-W Wrapped: `node:delegated-task:command%3Amcp%3A2d9d5301-8e80-4ded-a42a-5836a290d29c%3Adelegate-task%3A82ef1bad-47c0-4342-931a-960d60402be3`
- W3-L Libreria: `node:delegated-task:command%3Amcp%3A2d9d5301-8e80-4ded-a42a-5836a290d29c%3Adelegate-task%3Affbfbb6f-4b4c-4083-963f-86f87818c9bd`
- Revisione W3-L: (vedi thread «Revisione libreria e pagine»)
- W3-D Debito: `node:delegated-task:command%3Amcp%3A2d9d5301-8e80-4ded-a42a-5836a290d29c%3Adelegate-task%3Adea2ceef-a437-41da-9499-49401f6cfa96`
- W3-V Volume AirPods: `node:delegated-task:command%3Amcp%3Aea073712-9fd1-4bc6-8a24-f4b73efad945%3Adelegate-task%3A855afa04-4f03-4097-9be2-12d094e4b95c`
- W1b ripreso perché aveva chiuso il turno con la build in coda: `node:delegated-task:command%3Amcp%3A81e3da39-1b43-400f-bd67-1eb94b6e9066%3Athread-send%3A46bdc66a-035d-4e5a-9ac1-bc0281d1ac9e`

## Prossimi passi dell'orchestratore

1. ~~R24 ad A3~~ fatto il 4/12 alle 01:39. Prossimo: hash della R25 (indaco + F8.94) → ad A3 e a S6.
2. W1a e INT-1 **uniti**. I 36 rossi già noti: li fa W3-D.
3. A3 e INT-2 **uniti**. Ondata 3 partita alle 03:00 con W3-W (Wrapped), W3-L (libreria e pagine), W3-D (debito). Ancora da fare dopo S4–S5: R10 (continua se chiudi l'app), R12/R13 (Connect migliore), C24 (Media3 1.11), C25 (tasto cuffie ad app chiusa), C26; poi Soloist S6–S8. Per la sessione sui dispositivi: build firmata con la chiave di rilascio dalla cartella principale (`PROVE-E4.md`).
4. S1–S5 **uniti** (S4–S5 il 4/12 alle 03:24); **S6–S7 partiti alle 03:24**. Poi S8 (revisione di sicurezza e prove). Da S4–S5 partiti il 4/12 alle 01:24 (A3 finora tocca solo interfaccia del player e Tile, non il servizio). S6 dopo A3. In S4: chiamare `stop()`/`restart()`/prima lettura della chiave fuori dal thread principale; collegare la discesa automatica della qualità e il riavvio al cambio di rete; il freno remoto. In S8: nuova revisione di sicurezza indipendente prima di qualunque uscita (S4 = il servizio che avvia davvero Soloist; la prova di Soloist sul telefono si fa dopo S4, ~1 h 45 sul S25 e 45 min sul Tab S9, con la chiave Soloist creata da Alessio).
5. **Sessione unica sui dispositivi** (decisa da Alessio alle 20:00) quando A3 e W1 sono uniti: chiedere le finestre all'engine con la durata (S25 ~35 min, Tab S9 15, orologio 20, AirPods/Auto 15). Per la prova del colore di Pampa Store, la copia E4 si firma con la chiave di rilascio (`-PsignDebugWithRelease=true`) e si compila dalla cartella principale, dove sta `keystore.properties` (scelta tecnica dell'orchestratore).

## Richieste all'engine (FY-xx)

| FY | Cosa | Stato |
|---|---|---|
| FY-01 | Funzioni sperimentali dell'utente (sezione nelle impostazioni uguale in tutte le app; funzioni dichiarate dall'app con requisiti e conferma; spegnimento remoto; funzioni accese in diagnostica e feedback) | Presa dall'engine come **F8.92**, **pronta nella R24**. Alessio (16:36): «va bene così», scelta per dispositivo. Uso: completa il Laboratorio (F8.24, `FluidLab`); sezione `fluidExperimentsSection(lab)`; spegnimento remoto `"experiment.soloist.off": true` (o `.hidden`); l'invio della diagnostica al server è spento (`sendExperiments`) finché Alessio non pubblica il server aggiornato. |
| FY-02 | Indaco di serie condiviso quando Pampa Store non ha una scelta | Coperta da **F8.91** (R25). Intanto Fluidify usa il preset indaco della R22 (`#5856D6` / `#7D7AFF`). |
| FY-03 | Colore di Pampa Store sull'orologio col player vuoto | **Ritirata** (Alessio, 20:00: «al polso basta l'indaco»). |
| FY-04 | Un testo diagnostico dell'app dentro «Segnala un problema» (es. `FluidDiagnostics.addSection("soloist") { … }`, con limite di dimensione e filtri dei dati personali) per il registro di Soloist | Bassa (serve in S6/S8). Ripiego: registro nella pagina di Soloist con «copia». Presa dall'engine come **F8.94**: **pronta** (2026-12-04 00:42), entra nella **R25**. Uso e cose da fare dal lato di Soloist (SHA a 12 caratteri, niente nome dell'account, niente numeri lunghi nudi) in `docs/piano-4.0/soloist/RICHIESTE-FY.md`, per S6. |
| FY-05 | I testi di una funzione sperimentale (e le parole della sezione, `FluidLabLabels`) in tutte le lingue dell'app, non solo en/it (per esempio `@StringRes` o `(Locale) -> String`) | Media (prima della beta di Soloist). Inoltrata all'engine il 4/12 alle 02:31; presa come **F8.98** (Sonnet xhigh, alle 02:32): risorse Android `@StringRes` con i ripieghi di Android, en/it invariati, nei report la funzione si riconosce dalla chiave. **Pronta** (03:24), arriva nella **R26**: frasi nei nostri `strings.xml` per lingua, `titleRes`/`summaryRes`/`warningRes`, `FluidLabLabelResources`; da riscrivere `FluidifyExperimentsTest`. Istruzioni girate a S6–S7. Ripiego: inglese in de/es/fr/hi/pt/tr. Testi in `FluidifyExperiments.kt`. |
| FY-06 | Il foglio «Segnala un problema» (`engine-feedback`) e i titoli di `addSection` in tutte le lingue dell'app (oggi solo it/en), con risorse Android come F8.98 | Bassa-media (prima della grande uscita). Inoltrata all'engine il 4/12 alle 03:24; **presa dentro F8.98** (stesso agente), arriva nella **R26**: `titleRes` per `addSection` e risorse per le parole del foglio, ripiego inglese. |

Report dei problemi: già nell'engine (`engine-feedback`, `engine-diagnostics`), adottati in A3.

## Finestre sui dispositivi

Nessuna chiesta. Una sola sessione più avanti (vedi «Prossimi passi», punto 5).

Dispositivi per quella sessione:
- **Galaxy S25** `RFCY61FZDHW` (Android 17; override di densità 420 di Alessio: non toccarlo).
- **Tab S9** `R52X50DKRBW` (esce con Alessio verso le 7:20, torna verso le 14).
- **Galaxy Watch7 `SM-L310`** (Wear OS, API 36): **adb via Wi-Fi col debug wireless dell'orologio**. Associazione con IP:porta + codice a 6 cifre di «Associa nuovo dispositivo» (il codice lo legge Alessio → `request_secret`), poi connessione all'IP:porta di «Debug wireless», che cambia a ogni riaccensione. Vedi `tools/install-wear.ps1`, `docs/manual-qa-watch-2026-10-03.md`. Mai usato con l'engine: l'orchestratore dell'engine ne fotografa lo stato prima. Anche sull'orologio c'è Fluidify vero (`dev.pampa.fluidify`): non si tocca; la prova usa la coppia E4.

## Domande aperte per Alessio

Scritte di notte (22:34), da fare domani dalle 14 con domande a scelta:

1. **C18 sull'orologio**: quando Spotify rifiuta i brani, il telefono ora mostra un avviso breve («Spotify al momento non permette di riprodurre i brani…»). Vuoi lo stesso avviso anche sull'orologio quando suona da solo, o basta il telefono? (Proposta: anche sull'orologio, è poco lavoro, ma servono testi e un posto dove mostrarlo.)

2. **Anteprima di «Segnala un problema»** (F8.94): oggi l'anteprima mostra il nome della sezione «Registro di Soloist» ma non il testo, che si legge solo all'invio (e si può escludere con un interruttore). Vuoi vedere tutto il testo prima di mandare? (Se sì, l'engine lo chiede anche all'apertura dell'anteprima; risposta da girare all'orchestratore dell'engine.)

3. **Sessione sui dispositivi**: una sola (~90 min di prove E4 + ~2 h di Soloist quando S4–S5 è pronto) o due separate (prima E4, poi Soloist)? Serviranno il login a Spotify sulla copia E4, la chiave Soloist creata sul sito di Spotify, e il codice a 6 cifre dell'orologio.

4. **Normalizzazione e lossless puro**: Fluidify normalizza sempre e Soloist ora fa lo stesso (come scelto). Così il lossless arriva intero ma non «bit-perfect» su un DAC USB. Vuoi un interruttore «Soloist senza normalizzazione (lossless puro)»?
5. **Passaggio a Soloist durante l'ascolto**: quando Soloist diventa pronto mentre suona già una coda su librespot, passare subito a Soloist (senza silenzio) o alla coda successiva (come adesso)?

6. **Riga «Soloist» nelle versioni senza Soloist**: si vede spenta con «Non incluso in questa versione», oppure non si mostra affatto?

7. **L11 ordinamento**: prima c'era un solo ordinamento per tutte le playlist. Le playlist mai ordinate partono nell'ordine di Spotify, oppure valgono ancora con il vecchio ordinamento unico?
8. **L10 ricerche recenti**: Square ricorda anche artisti, album e playlist aperti, non solo i brani suonati. Lo vuoi?
9. **L9 biografia dell'artista**: in fondo alla pagina (come l'app di Spotify) o in alto (come Square)?

10. **Wrapped, sfondi animati originali di Spotify** (libreria Rive in ogni APK e file scaricati da Spotify a ogni apertura)? Consiglio di no.
11. **Wrapped, condividere una storia come immagine** verticale (WhatsApp, Instagram)? L'engine lo sa già fare; Square non ce l'ha.
12. **Wrapped, la canzone in basso a una storia**: sostituisce la coda (come altrove nell'app) o si aggiunge in coda senza fermare quello che stavi ascoltando?

Scelte tecniche dell'orchestratore (non serve chiedere): il volume che resta basso con AirPods si corregge (W3-V); un giro di uniformità delle traduzioni vecchie (portoghese europeo → brasiliano, tono di alcune frasi in francese e tedesco) si fa più avanti, a bassa priorità; L5 aggiunge molti brani in un'operazione sola col motore; l'inglese per de/es/fr/hi/pt/tr nei testi del Laboratorio finché l'engine non risolve FY-05; la pagina «Soloist (prova)» nella sola copia di prova `.e4` va bene finché non arriva la guida vera (S6).

Già decise stasera: vedi PIANO.md, «Decisioni di Alessio». C20 («precedente» sul primo brano) la fa A3 insieme all'interfaccia (scelta tecnica dell'orchestratore, nessun cambio per l'utente rispetto a Square).
