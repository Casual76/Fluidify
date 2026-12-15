# Revisione: difetti della prova sul tablet (Opus 5.5, high)

15/12/2026 notte. Ramo `t3/fluidify-difetti-tab` a `2f66cd2b`. Sola lettura.

**Verdetto: pronto con ritocchi.**

Le correzioni principali reggono. D2 nel Rust è giusto, la correzione d'avvio non è stata toccata e le animazioni ferme in pausa sono ferme davvero. Restano due difetti medi introdotti dal ramo e un conflitto sicuro all'unione con `t3/fluidify-4`.

## Difetti

| Gravità | `file:riga` | Scenario | Correzione |
|---|---|---|---|
| medio | `ui/theme/ArtworkColor.kt:30` e `:61` | `remember(artworkUrl)` riparte da `null` a ogni copertina nuova non ancora in cache. Fino alla fine della lettura, `SquareTheme(seed = null)` torna al marchio di serie (`Theme.kt:102-107`). Così a ogni cambio brano il tema, la pillola e il mini player passano per l'Iris e poi vanno al colore nuovo. Contraddice la regola di D3 («vince la copertina finché c'è un brano») e la continuità. | Tenere il colore di prima mentre si legge la copertina nuova. Mettere `null` solo se l'URL è nullo o se la lettura fallisce. Questo basta già per V7. |
| medio | `ui/SquareApp.kt:1752`, `PlayerState.kt:80` | Per V14 si passa `nowPlayingUri = playback.soundingUri`. Ma `isCurrent` (`PlaylistScreen.kt:823`) comanda tutta la riga attuale: scheda, titolo in grassetto e icona. In pausa la playlist non mostra più quale brano è quello attuale. Durante il buffering tra due brani la riga si spegne e si riaccende. La prova `pausedTrackHasNoPlaybackBadge` controlla solo la proprietà, non la riga. | Lasciare `isCurrent` su `mediaId` e passare un flag `playing` separato che nasconde solo l'icona della forma d'onda. |
| medio (unione) | `ui/player/PlayerScreen.kt:2674` | Conflitto con `t3/fluidify-4`: là `SoloistPlayerEffects.karaoke` è diventato `available` (D2 del piano). Il ramo ha spostato lo stesso blocco dentro la nuova `Column` con Traduzione. | Tenere la `Column` del ramo e usare `available(soloistFront)`. `PlayerPanel.kt:134` e `PlayerScreen.kt:918` si uniscono da soli con la versione di master. Poi far girare `SoloistEffectsUiTest` e `TabPlaybackTest`. |
| minore | `ui/search/SearchScreen.kt:~558` | Le righe con la «E» usano il `ListItem` di Material, le altre `FluidListRow`. Nella stessa lista convivono righe con altezza, caratteri, margini e risposta al tocco diversi. In più si scavalca il componente dell'engine. Anche il badge dei testi cambia posto tra i due tipi di riga. | Un solo tipo di riga. Per esempio `FluidListRow` con un sottotitolo componibile, oppure una bozza FY per un'etichetta prima del sottotitolo. |
| minore | `playback/MediaBrowseTree.kt:790` (`onSetMediaItems`) | La diagnostica di D1 copre i tocchi nell'app («UI selection», «UI transport») e la ripresa da disco. Una coda impostata da un controller esterno (Wear, l'interfaccia di sistema, Auto) appare solo come `queue set`, senza la provenienza. Vale anche per `PhoneWearBridge.kt:869`. | Scrivere nel registro `controller.packageName` in `onSetMediaItems` e una riga in `PhoneWearBridge`. Non sono dati personali. |
| minore | `ui/settings/GlassSettings.kt` (`GlassPreferenceRow`) | `origin` parte da `null` (`initialValue = null`), mentre la presenza del provider si risolve subito. Con uno Store che condivide il vetro compare per un attimo «Il vetro condiviso di Pampa Store non è disponibile». | Mostrare il messaggio solo dopo il primo valore vero del flusso di `appearanceOrigin`. |
| minore | `res/values-hi/tab.xml:5` e `:7` | `credit_writer` e `credit_lyricist` hanno la stessa parola, «गीतकार». Con `.distinct()` in `CreditsView` i due ruoli diventano uno solo. | Una parola diversa per «autore» (songwriter), da far controllare. |
| minore | `data/ListeningRepository.kt:190` | Una vecchia riga «Tyler, The Creator», con un artista «Tyler» ascoltato a parte, verrebbe divisa. Gli ascolti finirebbero a un altro artista. È raro e tocca solo le righe vecchie senza nomi strutturati. | Accettabile. Va scritto nel rapporto come limite noto. |
| minore (prove) | `TabPlaybackTest` | `underlyingListLeavesTheTreeOnlyWhileCovered` e `pausedTrackHasNoPlaybackBadge` provano la funzione di supporto, non il collegamento in `SquareApp`. Le prove di D1 non coprono `showAccountLast`/`standby` dopo il rilascio del dispositivo. | Aggiungere almeno una prova del collegamento per V15. |

## Voci D1–D7

- **D1:** il bersaglio di Play ora è giusto: 52 dp nella fascia di 56, 48 dp nella barra compatta, e la prova sul bordo cadeva sul codice vecchio. Il salto al brano 9 non è capito fino in fondo. `queue set: 50 at 8` a 0:00 fa pensare a un tocco sulla riga 9 sotto la pillola, ma non è dimostrato. Il rapporto lo dice con onestà. La diagnostica basta, se si aggiunge il pacchetto del controller.
- **D2:** corretto. `NativeBridge.previous()` ha un solo chiamante (`settleSkip`, quando `target == from-1`): Media3 ha già scelto l'elemento, e oltre 3 s Media3 fa un salto all'inizio dello stesso brano. Indietro vicino all'inizio, Indietro dopo 3 s e `SkipPrev` da Connect (che tiene i 3 s) funzionano tutti. Nessun file di `core/` è toccato, quindi la correzione d'avvio è intatta.
- **D3:** sono d'accordo, non è un difetto. A2 di `PROVE-SESSIONE` dice che la copertina vince e che il colore scelto torna solo a lettore vuoto. Va corretta l'attesa di T3 in `PROVE-TAB`.
- **D4:** la spiegazione è giusta e chiara. Il riconoscimento è affidabile: `engine-account` dichiara le `<queries>` per `com.pampa.store` e `.debug`, e il controllo usa provider più `META_HOST`, non il numero di versione. Resta il lampo descritto sopra.
- **D5:** sono d'accordo. Trascinare in su dalla pillola è il gesto che apre il lettore. Va corretta l'attesa di T5.
- **D6:** coerente. Il tocco accende e spegne come Traduzione, il glifo si riempie e il trascinamento regola. Con Soloist il quadrante resta nascosto se nel conflitto si usa `available`. In quel caso Traduzione scende al posto del quadrante, e va bene.
- **D7:** aura, anello d'attesa, deriva dello sfondo e lettura delle immagini video si fermano davvero in pausa. Le prove con l'osservatore partono dal moto e poi controllano il riposo. Il segnaposto, il testo karaoke (`lineBump`, `sungWordLift`) e il vetro (secondo pannello solo quando c'è luce) restano attivi dove servono. L'icona della forma d'onda nella playlist è stata tolta insieme a tutta la riga attuale: è il difetto medio della tabella. Manca ancora la misura `gfxinfo` sul Tab.

**V1–V16:** il campione regge. V1 (`profileName` e sagoma), V8 (12 ruoli nelle 8 lingue, ruoli sconosciuti conservati, Info con lo stato selezionato), V9 (divide solo con una prova trovata nello stesso riepilogo, non unisce artisti diversi tranne il caso raro sopra), V13 (nota musicale al posto dell'iniziale) e V15 (`clearAndSetSemantics` solo con il lettore aperto, stati di Ripeti) sono a posto. Le eccezioni sono quattro:
- V14 toglie troppo;
- V7 introduce il passaggio per l'Iris;
- V8 in hindi ha due ruoli uniti;
- V12 ha due tipi di riga diversi nella stessa lista.

Le voci passate all'engine (FY-81…83) e i «non difetto» V4, V5 e V8 sono motivati in modo convincente.
