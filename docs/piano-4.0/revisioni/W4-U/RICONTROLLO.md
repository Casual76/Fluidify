# Ricontrollo delle correzioni di W4-U — critico Muse

- **Cosa**: le correzioni `38467a99..0bb53175` del ramo `t3/fluidify-interfaccia`, già unite in `t3/fluidify-4` con il merge `9ea83d85`.
- **Chi**: Muse Wonder Full 1.0 xhigh, partito il 4/12 alle 20:13.
- **Come**: ha letto il diff, le due revisioni e i sorgenti dell'app e dell'engine R26. Non ha rieseguito Gradle.
- **Verdetto**: **si tiene così** nel ramo d'integrazione, perché non c'è niente di bloccante. Dopo vanno corretti i punti 1–2. Aurora, barre e gesto con il testo grande si chiudono sul telefono nella prova del visore delle storie (A19 prima della rinumerazione).

## Esito punto per punto

| Punto | Esito | Perché |
|---|---|---|
| SOL 1 + MUSE 2 | corretto | La storia si mette in pausa al tocco. Il lavoro è legato all'apertura e alla storia, e si annulla alla chiusura e a `ON_STOP` |
| MUSE 3 | corretto | Il foglio non viene ripristinato, ma la pausa della condivisione è salvata e la storia riparte da sola |
| SOL, sospetto sul selettore | corretto | Launcher, URI in attesa e copia stanno alla radice dell'attività, fuori dal foglio |
| SOL 2 | corretto | Recupero riga per riga, `[]` distinto da un errore, chiave vecchia tolta solo dopo una rilettura uguale |
| SOL 3 + MUSE 1 | corretto | Soloist resta sempre registrato. La sezione si nasconde quando Soloist non è offerto, e la scelta resta in attesa |
| SOL 4 | corretto | La spunta compare solo quando c'è una nuova occorrenza in coda, e dopo un rifiuto si può riprovare. Il comando è riservato allo stesso UID |
| SOL 5 + MUSE 4 | corretto | Le condivisioni annullate vengono cancellate e quelle consegnate conservate. All'avvio parte la pulizia dopo 24 ore, fuori dal thread principale |
| SOL 6 | in parte | L'inchiostro ha un contrasto vero sul fondo piatto. Aurora e ripristino delle barre restano da guardare in A19 |
| SOL 7 + MUSE 6 | corretto | Ora c'è «conexão» e «conta conectada» |
| SOL, sospetto su «Riprova» | corretto | `SoloistSettings.normalize` vale sempre `true` |
| MUSE 5 | corretto | `fluidPressable` viene prima di `clip` |
| MUSE 7, sospetto | in parte | `readableOn` guarda il fondo e il riquadro, non l'alone dell'aurora in movimento |
| MUSE 8, sospetto | non corretto | C'è solo l'istruzione di prova in A19 |
| MUSE 9 | corretto | Ci sono le prove per i punti 1–3, più i casi lista vuota, 32 bit, rifiuto e ripresa |

## Difetti nuovi

1. **Medio, sospetto: conferma «no» sbagliata quando la musica suona su un altro dispositivo.**
   - **Dove**: `I06PlaybackIngress.kt:46`, `LibrespotPlayer.kt:692` e `:1575`.
   - **Scenario**: la conferma aspetta che il brano compaia nella timeline specchio entro 5 s. Se l'account non ripubblica la coda in tempo, la pillola dice «no» e il tasto si riattiva. Riprovando, il brano può finire due volte nella coda remota.
   - **Correzione**: per una destinazione remota, confermare in base all'esito del comando di Connect o allo stato remoto della coda.
2. **Minore, verificato: fallimento dichiarato dopo l'inserimento.**
   - **Dove**: `MediaBrowseTree.kt:848` e `:738`.
   - **Scenario**: il brano viene inserito e solo dopo la richiesta viene rivalidata. Se nel frattempo cambia la selezione, la risposta è «fallito» con il brano già in coda. Riprovando, può finire due volte.
   - **Correzione**: fare tutte le validazioni prima di inserire.
3. **Minore, verificato: attesa della conferma sotto il lucchetto della coda.**
   - **Dove**: `MediaBrowseTree.kt:816`, `I06PlaybackIngress.kt:62` e `MainActivity.kt:645`.
   - **Scenario**: l'attesa può durare fino a 5 s tenendo `playbackRouting`, e l'attesa lato attività non ha un tetto.
   - **Correzione**: osservare fuori dal lucchetto e mettere un tetto anche all'attesa dell'attività.
4. **Minore, sospetto: due scrittori sulle barre di sistema.**
   - **Dove**: `WrappedStories.kt:392` e `FluidStories.kt:871`.
   - **Scenario**: le barre le imposta sia l'app sia l'engine, che usa ancora la soglia 0,5. Alla chiusura il tono può restare sbagliato.
   - **Correzione**: le barre nell'engine devono seguire l'inchiostro a contrasto. Aggiunto alla FY-51. Intanto in A19 si controlla il ritorno in tema chiaro e scuro.
5. **Minore, verificato: la copia in File cattura solo `IOException` e `SecurityException`.**
   - **Dove**: `WrappedFileSave.kt:71`.
   - **Scenario**: un'altra eccezione esce dal `viewModelScope` e può far chiudere l'app.
   - **Correzione**: catturare `Exception` tranne `CancellationException`, come fa l'engine.
6. **Minore, sospetto: la pulizia all'avvio gira in uno scope senza supervisore.**
   - **Dove**: `SquareApplication.kt:84`.
   - **Scenario**: un errore del filesystem all'avvio non viene raccolto da nessuno.
   - **Correzione**: usare lo scope supervisionato dell'app e lasciar cadere l'errore della pulizia.

**Chi corregge**: i punti 1, 2, 3, 5 e 6 sono passati alla verifica d'integrazione 4 (Sol, ramo `t3/fluidify-int4`). Il punto 4 è passato all'engine come aggiunta alla FY-51.
