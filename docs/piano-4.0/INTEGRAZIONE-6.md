# Fluidify 4.0 · Integrazione 6

- **Base** `cbaf6be4` su `t3/fluidify-4`, avanzata a `f7a13a7c` per acquisire i riscontri dal tablet. Ramo di verifica `t3/fluidify-int6`.
- **Fluid Engine** R30, `7b0c4afe74006150980a6d5760b87e6f93848ead`. `engine-doctor.ps1` ha riconosciuto `4.0.0-dev`, 15 moduli e il sottomodulo pulito.
- **Modifiche riunite** [Correzioni del tablet](correzioni/TAB-KO.md) e [R30](engine/R30.md). Il candidato include la correzione V6 in `8b34fdb8`.

## Gli incroci

| Percorso | Verifica nel codice |
|---|---|
| Indietro nel Wrapped e avvisi R30 | `FluidStories` apre il visore nell’host modale. Dentro il visore `FluidBackHandler` chiama la stessa chiusura della X, compresa la pulizia di una condivisione in preparazione. Quando il foglio di condivisione è visibile, il gestore locale gli cede Indietro. `FluidNotificationHost` ha uno strato proprio alla radice e non registra un gestore Indietro. `WrappedBackTest` copre verticale, orizzontale, rotazione a storia in pausa, annullamento e conferma del gesto e ritorno al gestore sottostante. |
| Ricerche recenti e «Annulla» | Swipe e menu passano alla stessa rimozione. La voce viene nascosta usando il suo URI. Un tocco su «Annulla» rimuove il filtro e la voce torna al suo posto. Una seconda rimozione conferma la prima e sostituisce l’avviso. Svuotare le recenti annulla l’operazione in attesa e svuota l’elenco. `SearchHistoryUiTest` esercita l’azione di accessibilità, il ripristino e due rimozioni rapide. |
| Posizione dell’avviso e plurali | L’host usa gli ingombri che l’engine misura per la barra, il mini player e la tastiera. Con il lettore laterale rimane largo quanto la pagina. Il testo dell’avviso usa il titolo della voce e «Annulla» usa la stringa dell’app. I plurali dei contatori di playlist, download e statistica continuano a ricevere la quantità della voce che contano. `CountPluralsTest` controlla anche singolare e plurale degli ascolti nelle otto lingue. |
| Pannello dei testi e lettore intero | `SquareApp` cerca i testi una sola volta e passa lo stesso risultato a entrambi. `rememberPlaybackState` prende URI, titolo, artista e durata dallo stesso `MediaItem`. `rememberPlayerLyrics` azzera il risultato al cambio e controlla che la richiesta sia ancora attiva prima di applicarlo. `PanelExtension` e il lettore intero usano entrambi `LyricsStage`. |

## V6 · Il testo di un altro brano nel pannello

Nel giro V, il cambio singolo da «One More Time» a «Moonbelt Immolator» è riuscito. Dopo quattro comandi di cambio brano, nel pannello in orizzontale si vedeva il testo di «The Brainwasher» mentre il lettore e la sessione riportavano «Aerodynamic». Il ritaglio mostra l’errore a 0:50. [Riscontro sul Tab S9 e log](PROVE-NOTTE-TAB-5-12.md#esiti-dellaggiunta-v)

Ho ripetuto la ricerca pubblica di «Aerodynamic», Daft Punk, con i 212 secondi del log. L’indice ha restituito al primo posto «Aerodynamic Beats / Gabrielle, Forget About the World (Live)», della stessa durata. Il suo documento `GBDUW0700009` contiene la frase del ritaglio. Il filtro del candidato precedente cercava titolo e artista sotto altri nomi, perciò trattava `track_name` e `artist_name` come mancanti e lasciava scegliere il medley in base alla durata. [Risposta dell’indice](https://lyrics-api.binimum.org/?track=Aerodynamic&artist=Daft%20Punk&duration=212) · [Documento restituito](https://lrc.red/s/GBDUW0700009.ttml)

Il filtro legge quei campi, confronta il titolo intero dopo la normalizzazione e controlla l’artista e la durata disponibile. Scarta medley e remix di un brano diverso e conserva i normali ripieghi quando l’indice non trova una corrispondenza. `LosslessTest` usa i nomi e le durate restituiti nel caso V6, con indirizzi di prova. Verifica anche che una rimasterizzazione dello stesso brano passi il filtro. `PlayerLyricsTrackTest` esegue quattro cambi, compreso un ritorno allo stesso URI, e consegna le risposte vecchie prima e dopo quella corrente. Controlla il pannello laterale e la vista dei testi usata nel lettore intero.

Il log del tablet non registrava la fonte dei testi. La riproduzione al PC individua un percorso che produce le stesse parole sul brano sbagliato. La ripetizione del giro sul tablet con il nuovo APK resta da fare.

## Le corse

Ho usato la coda condivisa, il JBR 21.0.10 di Android Studio e `--no-build-cache`. Il primo avvio con Soloist è terminato con `FAIL` prima di eseguire i task. PowerShell aveva diviso le opzioni `-P` e Gradle ha cercato il task `.compiler.execution.strategy=in-process`. Ho rilanciato con ogni opzione passata come argomento unico e verificato gli argomenti ricevuti da Node. Il log del primo avvio è in `build/int6/con-soloist.log`.

| Corsa | Esito | Verifica |
|---|---|---|
| `fy-int6-con-soloist` | **FAIL**, 41 min 28 s dopo 12 min 55 s in coda | Entrambi gli APK debug generati. Manifest release conforme alle 62 voci di `release-soloist.txt`. Un solo timeout in `:app:testDebugUnitTest`. Gli altri quattro moduli e i test di V6 sono passati. |
| `fy-int6-seek-con-soloist-isolato` | **PASS**, 1 min 33 s dopo 3 s in coda | Stesso codice e stesse opzioni Soloist e ABI. Il filtro `--tests` ha prodotto un XML con un test passato, zero fallimenti, errori o salti. |
| `fy-int6-senza-soloist` | **FAIL**, 21 min 39 s dopo 45 s in coda | Manifest release conforme alle 58 voci di `release.txt`. Wear rieseguito con `--rerun` e verde. Stesso timeout in `:app:testDebugUnitTest`. Test V6 passati. |
| `fy-int6-seek-senza-soloist-isolato` | **PASS**, 1 min 22 s, partenza immediata | Stesso codice e stessa configurazione senza Soloist. Il filtro `--tests` ha prodotto un XML con un test passato, zero fallimenti, errori o salti. |

I log, gli XML e la verifica dell’APK sono in `build/int6/` nel worktree.

### Conteggi dagli XML JUnit

| Modulo | Con Soloist, XML / test | Senza Soloist, XML / test |
|---|---:|---:|
| `:app` | 342 / 2.617, 1 fallito | 342 / 2.617, 1 fallito |
| `:core` | 16 / 62 | — |
| `:wear` | 40 / 203 | 40 / 203 |
| `:wear-protocol` | 15 / 97 | — |
| `:soloist` | 16 / 170 | — |
| **Totale** | **429 / 3.149, 1 fallito** | **382 / 2.820, 1 fallito** |

Nessun errore o test saltato negli XML delle due corse. Entrambe riportano il timeout di cinque secondi in `PlayerSeekContinuityTest.unacknowledgedSeekExpiresInsteadOfRetainingAnInventedPosition`, alla riga 261. Lo stesso timeout era già comparso con la R30. Il singolo test è passato in entrambi i rilanci. [Rapporto R30](engine/R30.md#le-corse)

## APK per il tablet e il telefono

- **Copia di prova** `C:\Users\casua\Documents\Fluidify-prove\fluidify-e4-8b34fdb8.apk`. Verificata dopo la copia e resa di sola lettura.
- **Sorgente** `8b34fdb80dbdc573599983323d58a227b01cfe35`, dalla corsa con Soloist.
- **SHA-256 del file** `41508833c83078e9a58d3067c65500391f7e78c17b16afe2320d81f9de060633` (65.831.824 byte).
- **Pacchetto e versione** `dev.pampa.fluidify.e4`, `2.1.0-beta.7` (31). Il core del telefono è ARM64. L’APK Wear della stessa corsa contiene il core ARM64 e ARMv7.
- **Firma** `apksigner verify --print-certs` verifica un solo firmatario v2 `C=US, O=Android, CN=Android Debug`. SHA-256 del certificato `d7a409a3686ee645449d08741e8015af3f2fef436058167b0b86b6003e12497e`, identico a quelli di `fluidify-e4-1ef4daa7.apk` e `fluidify-e4-b8939123.apk`. Anche il pacchetto e il codice versione coincidono.

### Librerie Soloist

Tutte le 12 librerie in `lib/arm64-v8a/` coincidono con quelle dei due APK di riferimento. Le otto di glibc coincidono con [SHA256SUMS](../../soloist/runtime/glibc/SHA256SUMS). Le altre quattro coincidono anche con i binari appena compilati dal NDK.

| Libreria | SHA-256 |
|---|---|
| `libsqatomic.so` | `6465c95aef505776652e9caf582d54c67b8e6314ae5a26973bd188b8f5d56c8e` |
| `libsqaudit.so` | `971fcfe1ccc9b0eda74528b6ba97a08bdb6ab279b852f8ef9606828e816ada27` |
| `libsqc.so` | `c56d90fb403146ec0a7302572fbc8a0f187f31ea5db1245803b458f4974cab26` |
| `libsqdl.so` | `8023ba7cb6ecabb57d1910ecd24ce347cba5653d1b547d9c7950301ed59716ca` |
| `libsqgcc.so` | `9a146967dc38c3820c5dc21c3209812655f66b6551264072b187bd0e787947e0` |
| `libsqguard.so` | `b14825835fc35634b891bc174bf540ebe71a16620c58bbbf91537852f67fa490` |
| `libsqlaunch.so` | `3e2ec0807d973d38edbefbade7e9bccde662c8665f834b7578f2fa23164e75f2` |
| `libsqld.so` | `97a18c8e2e08769a40107c2457a2d608e590d1de579df89ba2e311df9bb90b1f` |
| `libsqm.so` | `a8afb2d1f4a0c5e14c0fc82f794ec839eafe29738907aa92895410f57630bbe2` |
| `libsqpthread.so` | `b4f0bcbb029e42861545757592356a490d87ef42cfa8a7f2d4295846e42698b5` |
| `libsqpulse.so` | `ea9b9d2358801e13b23f95233fc291a298a9b7a820d5aa85f67c54c62f3e5b62` |
| `libsqrt.so` | `a4b07c4b8bf45da4ec97170e6cd15097c42af1f94124a9ab251551a9a0a79556` |
