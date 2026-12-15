# Revisione Opus 5.5 · AirPods giro 2, `t3/fluidify-airpods-giro2` `fe279b90` (15/12, 21:5x)

Revisore indipendente in sola lettura. Testo riportato dall'orchestratore.

**Verdetto: da unire dopo i ritocchi.** Il collegamento automatico regge: il nome Bluetooth non conta più, prima della verifica non si scrive nulla e nessuna impostazione delle cuffie cambia senza una scelta. Prima di unire vanno chiusi N1 e N2 (due vicoli ciechi che tolgono il collegamento automatico) e N5 (il conflitto con Soloist che all'unione non compila).

## Punti del giro 1

| Punti | Esito | Nota |
|---|---|---|
| Opus 1 · Astra 1 | risolto | `ConnectedAudio` senza nome; solo coppia verificata o unica con AACP; scelta, verifica e abilitazione salvate insieme dopo la verifica; `writable()` blocca prima |
| Astra 2 | risolto | Nessuna riscrittura all'avvio; `S25DiscoveryTest` controlla tutte le scritture |
| Astra 3 | in parte | B1 risolto (`firstDiscoveryConsent`); uno Stop, un arresto o una revoca dopo il consenso e prima della prima verifica lascia un blocco senza «Riattiva» (N2) |
| Astra 4 | risolto | Una riprova per ogni vera riapertura, anche per la prima sonda |
| Astra 5 | risolto | `pendingDiscovery` riparte in `cleanupSettled` |
| Astra 6 | risolto | `foregroundDenied` chiude solo il tentativo |
| Astra 7 | risolto | Proxy chiusi in entrambi i lettori |
| Opus 2 | risolto | Ricevitore spento nel manifest, acceso solo quando serve; per chi ha gli AirPods ogni A2DP avvia ancora l'app da chiusa |
| Opus 7 · Astra 14 | in parte | Ricevitori veri, controller ricreato, `S25AccessTest`; mancano la prova fisica in background e Annulla/Indietro sull'avviso |
| Opus 8 | risolto | |
| Astra 12 | risolto | Avviso prima del primo tentativo (vedi N1) |
| Opus 9 · Astra 11 | risolto | |
| Opus 10 · Astra 8 | risolto | |
| Opus 5 | risolto | Etichette sotto le icone su due righe (carattere vedi N4) |
| Opus 3 | risolto per FLAC e karaoke | Pillola AirPods e riga sorgente non animate (N3) |
| Opus 13 | risolto | |
| Opus 4 · Astra 15 | A6 risolto, O2 motivato | O2 «da verificare sul telefono», con FY pronta |
| Opus 6 | risolto | Due corse verdi su `a7567208`; un'eccezione non spiegata (N7) |
| Opus 11 | risolto | `settingsInk`, contrasto minimo 4,58:1 |
| Opus 12 · Astra 17 | risolto | |
| Astra 9 | risolto | `playlistOwnedBy` con l'account della richiesta |
| Astra 10 | risolto | |
| Astra 13 | risolto | `download_liked_songs_note` in 8 lingue |
| Opus 14 · Astra 16 | risolto qui, in conflitto | Vedi N5 |
| Opus 15 | in parte | `SoloistGuideSheet.kt` si unisce da solo, `SettingsScreen.kt` no (N5) |

## Problemi nuovi

| N. | Gravità | File:riga | Difetto | Scenario | Correzione proposta |
|---|---|---|---|---|---|
| 1 | media | `AirPodsHostComposition.kt:309-317, 151`, `AirPodsAndroidRuntime.kt:507-509` | Annulla, Indietro o un tocco fuori dall'avviso scrivono `dismissed` per sempre; il consenso vuole `noticeAccepted`, scritto solo da «Continua»; il tasto del permesso nella pagina AirPods scrive solo `asked` | Indietro sull'avviso, poi permesso da Impostazioni › AirPods: con gli AirPods non succede più nulla | L'avviso torna alla riapertura; nella pagina AirPods una riga che lo mostra e scrive `noticeAccepted`; prova Compose per Annulla e Indietro |
| 2 | media | `AirPodsHost.kt:179, 274`, `AirPodsMainPage.kt:65`, `AirPodsAndroidRuntime.kt:505, 917` | «Riattiva» vuole una coppia scelta; un blocco senza coppia scelta non ha uscita | Stop dalla notifica durante la prima sonda, o arresto/revoca dopo il consenso e prima della verifica, o Dimentica e poi AirPods nuovi | «Riattiva» anche senza coppia scelta, escluso l'indirizzo dimenticato; prova Stop durante la sonda e ripresa |
| 3 | media | `PlayerScreen.kt:1777, 1846` | Pillola AirPods e riga sorgente di 48 dp entrano ed escono di colpo; la copertina si ricalcola | AirPods indossati col lettore aperto: la copertina scatta di 48 dp, a ogni scollegamento e riverifica | `AnimatedVisibility` per la riga, `AnimatedContent` fra titolo e pillola; prova dei tempi anche per `playerVisible` |
| 4 | bassa | `AirPodsNoiseControl.kt:133` | Le etichette possono scendere a 3 sp; la prova italiana passa per costruzione, il tedesco è scritto nel codice | Hindi o tedesco con carattere 1,5–2,0 su 296 dp | Minimo all'80% di `labelSmall`, sotto ammettere una terza riga |
| 5 | alta per l'unione | `SettingsScreen.kt:333`, enum `SettingsPage` | Conflitto in due direzioni con Soloist: qui si usa `soloist_page_summary` e si tolgono i `page_*_summary`; là si cancella `soloist_page_summary` e l'enum usa ancora i `page_*_summary` | Qualunque scelta meccanica non compila | Unire Soloist prima, scegliere un solo assetto per sottotitolo ed enum, riguardare «Inizia il collegamento» |
| 6 | media | `AirPodsAndroidRuntime.kt:1524, 1553-1556`, `AirPodsDiscovery.kt:17` | Un dispositivo con AACP ma modello non riconosciuto non viene mai verificato ma è sondato a ogni collegamento e apertura; il ricevitore resta acceso | Beats con chip Apple o un modello mancante in `AirPodsModels`: notifica per 30 s a ogni collegamento | Chiudere la sonda all'identità non riconosciuta e ricordare l'indirizzo fino a un gesto dell'utente |
| 7 | bassa | `AirPodsAndroidRuntime.kt:70` | «Exception in thread DefaultDispatcher-worker» in ogni corsa; `processScope` senza gestore: sul telefono chiuderebbe l'app | Prove verdi con un'eccezione non spiegata | Trovare la fonte; gestore che registra l'errore |
| 8 | bassa (c'era già) | `AirPodsComponents.kt:37` | Il servizio si ferma senza `startForeground` se l'autorizzazione è sparita: crash «did not then call startForeground» | AirPods scollegati subito dopo l'avvio | `startForeground` sempre prima di `stopSelf` |
| 9 | bassa | `AirPodsAndroidRuntime.kt:595-597` | `get/setComponentEnabledSetting` sotto il lock del gate, preso anche dal thread principale | Scatti se il PackageManager è lento | Decidere fuori dal lock, applicare da un solo punto |

**Prove:** rosso sulla base e verde sul ramo credibile per nome, scritture, uscite B1, riapertura, proxy, 48 dp, fulmine e mini player. Passano per costruzione la prova del titolo hindi e quella delle etichette (N4). Mancano Annulla/Indietro sull'avviso, «Riattiva» senza coppia scelta e il background sul telefono.
