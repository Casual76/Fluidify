# Lista di pubblicazione · Fluidify 3.0.0 (40)

Niente di questa lista parte senza il **sì scritto di Alessio** e il **VIA dell'engine**. Ogni voce si spunta con chi l'ha fatta, l'ora e la prova.

> **3.0.1 (42): PUBBLICATA il 26/12 alle 16:59**, col sì di Alessio.
>
> - [x] **APK telefono** `D:/pampa-uscita/apk/42/fluidify-3.0.1.apk`, 21 078 916 byte, SHA-256 `12252e95d927b8fbc2a03e9c22b7432d5699aee6187f258cddf1d3c77baa9f37`, da `f13cc2b6d` (il tag va lì). Copia con le mappe di R8 in `Documents\Fluidify-prove\uscita-3.0.1-42`.
> - [x] **Controlli contro il 41:** stessa firma, SDK, 25 permessi e 18 librerie native; 16 KB; nessuna voce da orologio; non `debuggable`. R8 e `lintVital` passano. In più un `classes3.dex` di 408 metodi: il 41 era a 33 metodi dal limite di un solo file.
> - [x] **Sorgenti glibc e GCC**, da caricare prima dell'APK: `Documents\Fluidify-sorgenti-soloist\3.0.1\`, 117 985 280 byte, SHA-256 `c30066d042fa169a548b8f7fc622a95a0791489f68d4327b38f60e1e2ed99372`. Verificato; dai sorgenti del 41 cambia solo l'etichetta.
> - [x] Prove automatiche su `ea4d62c7`, stesso codice: 5.732 con Soloist, 5.241 senza, 0 cadute.
> - [x] **Emulatore, 26/12 16:40–16:50, APK firmato, quattro casi su quattro** (Android 15, senza rete, dati finti; copione, foto e registri in `Documents\Fluidify-prove\prova-301-emulatore`):
>   - sana, poi la 42 sopra: file dell'accesso e 56 brani identici;
>   - telefono nuovo: la 41 cade 3 volte su 3 (`PlaybackService`, `AEADBadTagException`, «Signature/MAC verification failed»), la 42 si apre 2 volte su 2 con impostazioni, brani e cronologia;
>   - lo stesso senza la credenziale del motore: la 41 cade, la 42 mostra «Accedi con Spotify» e i dati restano nei file;
>   - 42 installata da nuova coi dati passati: si apre alla prima.
> - [x] **Sì di Alessio, 26/12 verso le 16:50:** «Sì, tutte e cinque» alla domanda dell'engine (Fluidify solo dopo la prova sull'emulatore, passata).
> - [x] **Pubblicata alle 16:59**, tag `stable-fluidify-v3.0.1` su `f13cc2b6d`; sorgenti caricati prima dell'APK. `master` avanzato senza forzare da `97c34ac7`, poi `bac23be44` col manifest. `stable` e `beta` a 3.0.1; l'orologio resta com'era (2.0.1, beta 2.1.0-beta.5).
> - [x] **Da fuori, senza accesso (16:59):** APK e sorgenti riscaricati, impronte giuste; elenco dello Store, manifest e APK letti come fa lo Store. Pagina completa: [testo](PAGINA-RELEASE-3.0.1.md).
> - **Mai provato:** telefoni e orologi veri; il rientro completato; Spotify vero; un Keystore vero che sta male; un passaggio vero fra due telefoni; un orologio 2.0.1 vero.
> - **Già nella 3.0.0, da togliere nella 3.0.2:** in `libsquarecore.so` si legge il percorso della cartella utente del PC (`--remap-path-prefix`). Nessuna chiave, password o email trovata.

> **25/12, 20:11: esce il codice 41.** Quello che qui sotto dice «codice 40» o `4e864d88…` è superato.
>
> - [x] **APK telefono** `D:/pampa-uscita/apk/41/fluidify-3.0.0.apk`, 21 052 738 byte, SHA-256 `8eba71e3cbf6576065e87f3c1196e1f3ba73b23688713bb1a72ea6b0e1a821f3`, da `fe6cb238`: firma, 3.0.0 (41), minSdk 26, 16 KB, nessuna voce da orologio, permessi come il 40, 18 librerie identiche al 40.
> - [x] **Codice:** prima di R8 cambiano solo i 5 file corretti e il codice versione. Prove sul 41: 473 più 163, zero cadute.
> - [x] **Emulatore:** dalla 2.0.1 e dal 40, da app nuova, icona, notifica del brano, 8 avvii su 8 con la scheda video.
> - [x] **Alessio sul suo S25, col 41 (codice riletto alle 20:55): «Tutto bene»**, cinque passi. Fatto dopo l'uscita: il «Tutto bene» di prima riguardava il 40.
> - [x] **Sorgenti glibc e GCC:** gli stessi, `53cec8db…`. **Icona del catalogo:** `store/icon.png`, già in `manifest.json` con `?v=`.
> - [ ] **Orologio:** l'APK `ddd227da…` è superato, si ricompila prima della sua uscita.
> - **Mai provato dal vivo sul 41:** orologio 2.0.1 vero, chiamata con le AirPods, da Wi-Fi a rete mobile, Soloist, accesso da zero.

## Prima del giorno

- [x] Aggancio della **R39.4**, `versionName` `3.0.0` e `versionCode` `40`, senza il lettore QR di Google, DataStore 1.1.7: uniti il 25/12 (`7ba749fa`).
- [x] Serie completa verde il 25/12 su `a9716a99`: 598 classi e 5.635 prove con Soloist, 544 e 5.144 senza, zero cadute. QR, DataStore e `lint.xml` provati a parte. Le 50 classi che toccano qualcosa di globale, in un processo solo e in due ordini: 872 su 872 due volte. [Rapporto](../engine/R39.4.md).
- [x] **APK firmati il 25/12 alle 13:13 da `db22230c`**, 3.0.0 (40), in `Documents\Fluidify-prove\uscita-3.0.0` (con le mappe di R8) e in `D:\pampa-uscita\apk`. Telefono 20 731 946 byte, SHA-256 `4e864d88b806bc7e914cdfa224fa4e5c522ab1f2cd65983512080c623e1f0301`; orologio 25 553 831 byte, `ddd227da610b9d6e687860b2eb183bbb3865e7100bd1375d8858c2ce3f527ff7`.
- [x] **Confronto con una seconda build, sulla VM, dallo stesso commit:** codice e risorse identici su telefono e orologio; cambiano solo le librerie native compilate dalle due macchine, un a capo di Windows in una licenza, firma e revisione.
- [x] **Brani scaricati dalla 2.0.1**, codice: visibili dal primo avvio, anche senza rete, senza domande e senza doppioni. Unito il 24/12 dopo tre revisioni.
- [ ] **Brani scaricati dalla 2.0.1**, dal vivo: i sei passi di [REV-VECCHI-DOWNLOAD.md](REV-VECCHI-DOWNLOAD.md) su un dispositivo che non sia il telefono di tutti i giorni; si devono **sentire**.
- [x] **Nessun brano scaricato cancellato da una lettura a metà**, telefono e orologio, anche con un orologio ancora alla 2.0.1. Unito il 24/12.
- [x] I tre ritocchi della terza lettura, uniti il 24/12 ([REV-VECCHI-DOWNLOAD-3.md](REV-VECCHI-DOWNLOAD-3.md), A, B e C).
- [x] **Orologio dalla 2.0.1**, codice: corretto, rivisto e unito il 24/12.
- [ ] **Orologio, prova A** di [COPIONE-OROLOGIO.md](COPIONE-OROLOGIO.md): telefono 3.0 con orologio ancora alla 2.0.1. **Prima dell'uscita del telefono**, insieme alle prove sull'S25.
- [ ] **Orologio, prova B**: la musica scaricata resta e suona. Prima di annunciare l'orologio, che esce dopo il telefono. La prova C resta non provata dal vivo.
- [x] Gli altri difetti di [AGGIORNAMENTO-201.md](AGGIORNAMENTO-201.md): chiave personale e ricerche recenti. Uniti il 24/12; la chiave è da provare con Spotify vero.
- [x] **Emulatore, 25/12, APK firmato:** 2.0.1 pubblica parte; 3.0.0 sopra, otto casi su otto senza un `NO`, anche con 1.000 brani e l'app chiusa a forza; 21 prime aperture valide su 21, zero crash. Registri letti dall'orchestratore, compreso il blocco del giro 17: era l'emulatore. Dati in `D:\fluidweather-qa\finestra-firmati`.
- [ ] Emulatore con l'account di Alessio: [copione](COPIONE-ACCOUNT-EMULATORE.md).
- [ ] Prove dal vivo: Alessio, Galaxy S25, Tab S9, sulla build che esce.
- [x] **Aria non si nomina** in note, README, pagina dello Store e trailer di Fluidify: nella PampAI 2.0.0 le azioni sulle playlist non possono funzionare (regole di PampAI sulla privacy) e la lettura non è mai stata provata dal vivo (PampAI, 25/12). Il 25/12 non era nominata da nessuna parte nelle note e nel README: ricontrollare sui testi finali. La prova insieme sull'S25 va a dopo l'uscita.
- [x] **Archivio dei sorgenti di glibc e GCC rifatto** il 25/12 con l'etichetta `stable-fluidify-v3.0.0`, controllato con `--verify-archive`: `Documents\Fluidify-sorgenti-soloist\3.0.0\`, 117 985 280 byte, SHA-256 `53cec8db326c8bec3ada5dca28b2ca62a205da46290993b0729b00187c2be175`. È **questo** da caricare, non quello di prova nella cartella sopra. Da rifare se cambia `LICENSES/Square-Soloist.md`.
- [ ] Parte «Se aggiorni» delle note, scritta dopo le prove.
- [ ] README: versione, Soloist, screenshot. `master` si aggiorna col sì di Alessio.

## Controlli sugli APK finali

- [ ] Firma di rilascio, la stessa della 2.0.1 e della beta.7 (telefono e orologio).
- [ ] `aapt2`: pacchetto `dev.pampa.fluidify`, `versionName` **esattamente `3.0.0`** (con «3.0» le versioni vecchie rifiutano l'APK), codice 40, minSdk 26 e 36, non `debuggable`.
- [ ] Telefono: **nessuna** dichiarazione `android.hardware.type.watch`, `com.pampa.store.WEAR_APK`, `com.google.android.wearable.standalone`, nemmeno a `false` (lo Store le rifiuta). Il 24/12 negli APK del 18 e del 21/12 non c'erano.
- [ ] `libsquarecore.so` e le 12 `libsq*.so` di Soloist; pagine da 16 KB; R8, `lintVital`, permessi confrontati con la beta.7.
- [ ] Nessun dato privato nello ZIP: percorsi, account, Client ID, chiavi.
- [ ] SHA-256 e dimensione di ogni file, scritti qui.

## Il giorno, in quest'ordine

1. [ ] **Sorgenti di glibc e GCC**: `fluidify-soloist-runtime-sources-glibc-2.41-12-deb13u5-gcc-14-14.2.0-19.tar` (117 MB) caricati nella release **prima** dell'APK. SHA-256 riletto dopo il caricamento.
2. [ ] Codice dell'uscita su `master` e tag `stable-fluidify-v3.0.0`, engine raggiungibile al commit scritto in `engine.commit`.
3. [ ] APK dell'orologio e del telefono nella release, SHA-256 riletti dopo il caricamento.
4. [ ] Note di versione in italiano e inglese.
5. [ ] `manifest.json`: `stable` 3.0.0 con SHA-256 e dimensione; **anche `beta` va portata a 3.0.0**, se no chi segue il canale Beta non riceve niente (il publisher lo fa da solo: controllare). Niente `app.wear` nel catalogo dello Store il primo giorno; la consegna verso l'orologio resta quella di adesso.
   - [ ] Nello stesso commit, **accenti veri nelle note vecchie** (le legge lo Store nuovo): `python -I docs/piano-4.0/uscita/strumenti/accenti.py manifest.json`, poi con `--scrivi`. Provato il 25/12 su una copia del manifest pubblico: 88 accenti in 12 campi, letti tutti, nient'altro cambia. **Prima del giorno non si tocca**: quel file è il canale degli aggiornamenti.
6. [ ] Da un telefono con la 2.0.1 e da uno con la beta.7: l'aggiornamento viene offerto, scaricato, accettato, e l'app si apre.
7. [ ] **`manifest-wear.json` dopo il telefono, non insieme** (quanto dopo: secondo il rapporto dell'orologio). I telefoni con la 2.0.1 mandano da soli la versione nuova all'orologio appena la vedono annunciata.

## Se qualcosa va male

- `manifest.json` torna alla voce di prima: nessun altro riceve l'aggiornamento. Chi l'ha già installato non può tornare indietro senza disinstallare, quindi si corregge in avanti con una 3.0.1.
- Soloist si spegne a distanza (`experiment.soloist.off`, o il blocco di una singola versione), e l'app torna al lettore di sempre.
