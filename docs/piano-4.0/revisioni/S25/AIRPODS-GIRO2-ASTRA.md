# Revisione GPT-6.3 Astra xhigh · AirPods giro 2, `t3/fluidify-airpods-giro2` `fe279b90` (15/12, 21:5x)

Revisore indipendente in sola lettura. Giro 1 `527957f0..b547cec8`, giro 2 `b547cec8..fe279b90`. Testo riportato dall'orchestratore.

**Verdetto: da non unire.** Restano riconnessioni perse, blocchi persistenti e un caso di revoca che il test simula diversamente da Android.

## I punti del giro 1 (Opus / Astra)

| Opus | Astra | Esito | Nota |
|---|---|---|---|
| 1 | 1 | risolto | Il nome è escluso; servono AACP o una verifica; scelta solo dopo la verifica (vedi problema 6 sulla cache) |
| 2 | — | in parte | Ricevitore A2DP spento nel manifest, ma l'attivazione non segue sempre gli abbinamenti veri |
| 3 | — | risolto | `AnimatedContent` per comparsa, scomparsa e altezza (vedi problema 11) |
| 4 | 15 (O2) | no | Anche «ऐप» passa la prova; i puntini sono nella cattura originale; causa non dimostrata |
| 5 | — | risolto | Etichette sotto le icone su due righe, senza legenda (caratteri grandi da controllare) |
| 6 | — | risolto | 3.514/3.514 e 3.080/3.080; eccezioni nei log senza causa |
| 7 | 14 | in parte | Prove Compose del permesso, dei ricevitori, del servizio rifiutato e del controller ricreato; consegna reale dei broadcast e Android 14–17 da verificare |
| 8 | — | risolto | |
| 9 | 11 | risolto | |
| 10 | 8 | risolto | |
| 11 | — | risolto | `onPrimary` nero o bianco secondo la luminanza |
| 12 | — | risolto | Lo Store parte da `Unknown` |
| 13 | — | risolto | 48 dp |
| 14 | 16 | risolto | Sottotitolo Soloist tornato (conflitto con Soloist, vedi sotto) |
| 15 | — | in parte | I file in comune sono almeno due |
| — | 2 | risolto | Niente riscrittura di `STEM_CONFIG`; la prova passa dal servizio |
| — | 3 | in parte | Si può ancora bloccare la scoperta prima di aver mai verificato una coppia |
| — | 4 | in parte | Il recupero di una coppia verificata prima di un aggiornamento di sistema è incompleto |
| — | 5 | in parte | Si perde ancora se arriva col vecchio `ticket` presente o senza osservare la disconnessione |
| — | 6 | risolto | |
| — | 7 | in parte | Un terzo percorso A2DP ha lo stesso difetto |
| — | 9 | risolto | `meId` tolto; la prova verifica solo la funzione di confronto |
| — | 10 | in parte | I metadati vecchi possono tornare dal secondo aggiornamento del brano nuovo |
| — | 12 | in parte | Dopo «Annulla» il collegamento automatico non si recupera |
| — | 13 | risolto | |
| — | 15 (A6) | risolto | Lettore completo, badge veri, due larghezze |
| — | 17 | risolto | |

## Problemi nuovi o rimasti

| N. | Gravità | File:riga | Difetto | Scenario | Correzione proposta |
|---|---|---|---|---|---|
| 1 | alta | `AndroidPlatform.kt:114-121`, `AirPodsAndroidRuntime.kt:1290-1292` | Bluetooth spento può diventare un «Dimentica» permanente (preesistente, ma pesa con l'automatismo) | Servizio Bluetooth non disponibile: `getBondState()` dà `BOND_NONE`, il controller cancella coppia e preferenze e registra `UNPAIRED` (SDK 36.1 `BluetoothDevice.java:2319-2335`) | Con l'adattatore spento restituire `UNKNOWN`; cancellare solo dopo un disabbinamento confermato; prova spegnimento, riaccensione e apertura a Bluetooth spento |
| 2 | alta | `AirPodsAndroidRuntime.kt:514-524`, `AndroidPlatform.kt:129-138` | La revoca durante l'attesa del profilo può non essere registrata | Permesso revocato durante l'attesa A2DP: elenco vuoto, `automaticPair()` esce prima di `tryDiscovery()` dove sarebbe registrato `REVOKED` | Ricontrollare il permesso alla fine dell'attesa, anche su timeout o elenco vuoto |
| 3 | alta | `AirPodsAndroidRuntime.kt:470-475, 513, 538, 1268-1306` | Una riconnessione rapida si può ancora perdere | Il broadcast arriva prima che il vecchio servizio ritiri il `ticket`; la perdita del collegamento precedente non viene registrata | Tenere l'evento anche durante la vecchia sessione e rivalutare dopo la chiusura; prova con l'ordine inverso |
| 4 | alta | `AirPodsAndroidRuntime.kt:548-585` | La precedenza della coppia verificata vale solo all'inizio del tentativo | A verificata ma scollegata, parte la verifica di B, A torna con Dual Audio: B viene salvata comunque | Prima della scelta definitiva ripetere la selezione sui dispositivi collegati |
| 5 | alta | `AirPodsHostComposition.kt:150-154, 298-325`, `AirPodsAndroidRuntime.kt:505-509` | Dopo «Annulla» il permesso concesso dalla pagina AirPods lascia l'automatismo spento per sempre | `asked` salvato senza `noticeAccepted`, l'avviso non ricompare, la scoperta è respinta | Riproporre l'avviso quando l'utente torna ad attivare gli AirPods, poi avviare la scoperta |
| 6 | alta | `AirPodsAndroidRuntime.kt:916-928, 1567`, `AirPodsRepository.kt:176-184, 783-795` | Una coppia provvisoria lascia dati salvati anche senza verifica e dopo «Dimentica» | `INFORMATION` col nome, poi scadono i 30 s: i valori sono già salvati e `forget()` senza `selectedPair` non li cancella | Dati provvisori separati fino alla verifica; scartarli su rinuncia o fallimento |
| 7 | media | `AirPodsAndroidRuntime.kt:590-598`, `AndroidPlatform.kt:126-128` | Ricevitore acceso inutilmente o spento nel momento sbagliato | Una verifica storica di una coppia disabbinata lo tiene acceso; a Bluetooth spento l'elenco degli abbinati è vuoto | Distinguere profilo non disponibile da elenco vuoto; tenere l'ultima idoneità confermata |
| 8 | media | `AirPodsStartGate.kt:395-410`, `AirPodsHost.kt:273-278` | Una chiusura dopo il consenso può lasciare l'utente senza «Riattiva» | Permesso dato senza cuffie, chiusura `USER_REQUESTED` (anche dai Recenti): la scoperta è bloccata e «Riattiva» non c'è | Riattivazione esplicita anche senza coppia scelta |
| 9 | media | `AirPodsAndroidRuntime.kt:868-899, 1432-1433, 1553-1556` | Dopo un aggiornamento di Android il recupero può fermarsi | Coppia verificata con la build precedente che fallisce la nuova verifica | Riconferma esplicita dopo l'aggiornamento, con scadenza |
| 10 | media | `AirPodsComponents.kt:23-37, 55` | Il servizio ricreato dopo la morte del processo non riprende la connessione | `START_STICKY` col registro solo in memoria: il servizio si chiude | Al riavvio, rivalutare consenso, blocchi, permessi e collegamento |
| 11 | media | `PlayerScreen.kt:1726-1741`, `S25LayoutTest.kt:122-143` | FLAC e karaoke disegnati insieme nel cambio diretto | Karaoke a metà e Soloist che passa in primo piano: due dissolvenze nello stesso spazio | Far uscire il vecchio prima del nuovo; provare i fotogrammi intermedi |
| 12 | media | `PlayerState.kt:166-175, 227-260` | L'artista precedente può tornare e i link ai crediti restare vecchi | Il secondo aggiornamento accetta X perché `mediaId` non cambia più; `artistUri` e `artists` dai metadati aggregati | Tenere la provenienza dei crediti finché arrivano i dati del brano nuovo |
| 13 | media | `MainViewModel.kt:2962-2970`, `SquareApp.kt:3751-3762` | La rimozione ignora `can_edit_items=false` della singola playlist | Proprietario giusto ma playlist non modificabile | Portare `CatalogPlaylist.editable` nella pagina |
| 14 | media | `AndroidOrdinaryPorts.kt:46-65, 97-100` | Un terzo lettore A2DP perde il proxy senza chiuderlo (preesistente) | `onServiceDisconnected()` azzera `proxy` e `close()` non lo rilascia più | Stesso rilascio degli altri due lettori |
| 15 | bassa | `AirPodsNoiseControl.kt:125-139` | Le etichette possono scendere fino a 3 sp | Quattro caselle strette e carattere al 200% | Dimensione minima leggibile; prova per lingua |

**Prove:** nome e scritture coperti; la prova della revoca passa perché la simulazione restituisce ancora una coppia collegata, mentre Android restituisce un elenco vuoto; la prova del ricevitore chiama `onReceive()` direttamente; consumo e background su Android 14–17 non verificati; nessuna cattura dopo la correzione; il test del cambio account confronta solo stringhe.

**Conflitti:** `SettingsScreen.kt:333`, rischio alto, perché AirPods usa di nuovo `soloist_page_summary` mentre il giro 2 di Soloist l'ha tolta dalle 8 lingue (l'orchestratore ha chiesto al giro 3 di Soloist di rimetterla). `SoloistGuideSheet.kt:397-410`, rischio medio. Nessun file del focus audio in comune.
