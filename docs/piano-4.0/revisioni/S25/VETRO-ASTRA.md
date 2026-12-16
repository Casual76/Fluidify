# Revisione GPT-6.3 Astra (xhigh, al posto di Neon) · impostazioni in vetro (16/12, 20:27)

Revisore indipendente in sola lettura, agente nuovo che non ha scritto il codice. Commit `4fc0abec`. Testo riportato dall'orchestratore.

**La richiesta principale è soddisfatta.** I due riquadri grigi delle impostazioni diventano gruppi di vetro dell’engine e la conversione raggiunge quasi tutte le sottopagine. Non ho trovato regressioni gravi nella navigazione, nella riproduzione o nel salvataggio delle preferenze.

Ho però trovato tre casi concreti sfuggiti alla conversione, un problema di contrasto e un difetto nella nuova prova automatica.

Ho esaminato i sette commit fino a `4fc0abec`, confrontandoli con R38 `2f13ea06`. I numeri di riga si riferiscono a questi commit, mentre il checkout condiviso è su un altro ramo. Revisione esclusivamente statica, con ricalcolo indipendente dei colori. Nessuna build, modifica o prova su dispositivo. I risultati della VM sono quelli dichiarati dall’autore.

## 1. Problemi verificati

### 1. Vetro su vetro negli errori dell’orologio — medio, certezza alta

`WatchSettings.kt:153–170` · `WatchInstallRows.kt:212–221`

Aprendo l’installazione dell’orologio e premendo il pulsante con indirizzo o codice non validi, possono comparire due pillole di errore contemporaneamente dentro il nuovo gruppo di vetro.

R38 appiattisce correttamente il campo, ma `FluidTextField` alle righe 1036–1043 crea comunque `FluidInputErrorPill`. Quest’ultima disegna un vero `fluidPhysicsSurfaceInked` alle righe 576–591.

**Correzione proposta.** Separare il modulo d’installazione dal gruppo di vetro quando è aperto, conservando le pillole di errore. Passare semplicemente a `Inline` farebbe perdere il comportamento accessibile verificato da `SaltoNarrowPhoneTest.kt:160–192`.

### 2. Cronologia ignora «Riduci trasparenza» — medio, certezza alta

`ListeningHistoryPage.kt:120–125`

`FluidGroupedMaterial.Tinted` è una scelta sensata per una lista lunga. Tuttavia, in R38 `FluidGroupedItems.kt:255–275,356` dipinge direttamente `contentTint().overlay`. Non consulta la preferenza di riduzione della trasparenza che invece il materiale Liquid applica.

Con l’opzione Samsung attiva la cronologia continua quindi a mostrare la copertina attraverso la tinta, anche quando gli altri pannelli diventano quasi pieni.

**Correzione proposta.** Leggere `currentFluidReduceTransparency()` nella funzione composable e scegliere `FluidGroupedMaterial.Opaque` quando è attivo. Conservare `Tinted` negli altri casi.

### 3. Il tasto Copia perde il vetro anche in Cerca — medio-basso, certezza alta

`WebApiSetup.kt:65–75` · `SearchScreen.kt:223–226`

Il commento considera Account e foglio Web API. Esiste anche un terzo chiamante, Cerca, che monta il modulo direttamente nella lista sopra la copertina.

È un percorso raggiungibile quando Spotify ritira la query di ricerca e la Web API non è configurata, come conferma `SpotifyBackend.kt:109–131`.

Qui `FluidGlass.Identity` elimina il vetro dell’unico pulsante che lo aveva. Copia e conferma continuano a funzionare.

**Correzione proposta.** Applicare lo stile `Identity` soltanto quando `LocalFluidCanvasIsGlass.current` è vero. Altrove conservare lo stile ereditato.

### 4. Il contrasto calcolato sul gruppo viene applicato anche fuori dal gruppo — medio, certezza alta sui calcoli

`ArtworkGroupColors.kt:16–31` · `SettingsScreen.kt:248` e `1216–1231`

Intestazioni e note ricevono lo stesso `onSurfaceVariant` delle righe, pur trovandosi direttamente sulla pagina.

Ho ricalcolato il contrasto a un quarto dell’altezza dello schermo, usando le tinte uniformi dell’autore e il velo effettivo dell’app.

| Scenario | Contrasto teorico della nota |
|---|---:|
| Chiaro, copertina blu notte | 4,05:1 |
| Scuro, copertina panna | 4,27:1 |
| Scuro, panna, contrasto di sistema medio | 2,82:1 |

L’ultimo caso è particolarmente interessante. Aumentando il contrasto di sistema, R38 rende più densa la pellicola del gruppo. Il nuovo algoritmo decide allora che il testo attenuato basta e lo ripristina anche sulle note esterne, dove quella pellicola manca.

La debolezza dei testi esterni esisteva in parte già prima. La nuova protezione non la risolve e produce questa risposta controintuitiva al contrasto di sistema.

**Correzione proposta.** Distinguere il riferimento della pagina da quello del pannello. Verificare anche intestazioni e note senza vetro nella prova automatica.

### 5. La prova delle ricomposizioni fallisce nella variante release — basso, certezza alta per analisi statica

`SettingsGlassTest.kt:185–224` · `FluidifyTrace.kt:33–34,118–120`

In release i contatori sono disabilitati. `opened` rimane quindi zero e l’asserzione alla riga 217 fallisce. La configurazione in `app/build.gradle.kts:238–245` esclude soltanto il pacchetto `screenshots` dalle varianti diverse da debug.

Le suite verdi documentate sono entrambe debug.

**Correzione proposta.** Usare contatori locali basati su `SideEffect` nel test oppure limitarlo esplicitamente alle varianti con tracciamento attivo.

## 2. Gerarchia e leggibilità da giudicare sul telefono

### Il tema scuro perde sempre la gerarchia cromatica

Ho ricostruito la composizione dei colori di Fluidify e R38 sui sei campioni, con contrasto di sistema standard.

| Tema | Contrasto del vecchio sottotitolo sul riferimento | Risultato attuale |
|---|---:|---|
| Chiaro | circa 4,65:1 | Conserva il 66% |
| Scuro | 3,80–3,85:1 | Stesso colore del titolo |
| Nero assoluto | 6,47–6,55:1 | Conserva il 66% |

In scuro restano peso e dimensione a distinguere i testi. Anche con una copertina nerissima, il sottotitolo diventa pieno.

`GlassSettings.kt:54–81` corregge inoltre l’accento in maniera piuttosto energica.

| Copertina | Accento precedente in scuro | Nuovo accento stimato | Avvicinamento al testo |
|---|---|---|---:|
| Rosa | `#FF93C5` | `#FFC2DD` | 45% |
| Blu acceso | `#145BFF` | `#BDD4FF` | 74% |
| Verde acceso | `#00FF78` | `#00FF78` | 0% |
| Grigio | `#A0A8FF` | `#CAD0FE` | 50% |

Anche il rosso distruttivo passa indicativamente da `#FF6961` a `#FFC5BF`.

Sono stime matematiche dei colori, non misure dei pixel Samsung. Sul blu il contrasto teorico tra pomello bianco a riposo e pista attiva scende da 5,29:1 a circa 1,50:1. Il test misura la pista contro il pannello e lascia fuori questo confronto.

**Il mio giudizio.** Il riferimento prudente è ragionevole. Portare automaticamente il sottotitolo al 100% e applicare a tutti i controlli la soglia del testo piccolo è eccessivo. Proverei prima un’opacità intermedia calcolata per i sottotitoli e una correzione distinta per testo e controlli. Eviterei campionamenti continui della copertina durante lo scorrimento.

### Le 54 immagini sono utili ma insufficienti

`SettingsGlassTest.kt:69–182`

La prova **può fallire davvero**. Verifica la presenza del contenitore in vetro, i colori calcolati e alcuni pixel renderizzati.

Ha però quattro limiti importanti.

- `maxOf` conserva il tratto più contrastato dell’intera regione. Una parola parzialmente illeggibile può superare la prova.
- Le copertine sono uniformi e coincidono con l’accento. Nella realtà una copertina prevalentemente bianca può fornire un accento blu.
- `key(sample)` ricrea la scena a ogni campione. Nessun cambio di canzone a pagina aperta viene esercitato.
- Il riferimento matematico è la pellicola Classic. Il materiale Liquid dell’S25 usa una ricetta adattiva diversa. La prova non certifica quale materiale sia stato effettivamente renderizzato.

Anche la soglia `> 1` delle piste inattive e del divisore è molto debole. Una minima differenza di colore basta.

### Fluidità

`SettingsScreen.kt:294–309`

La cattura separata del fondo è corretta. Non vedo cicli di autoriflessione. R38 riutilizza le catture dei gruppi durante lo spostamento e la cronologia mantiene le proprie chiavi e la paginazione.

Resta però una differenza rispetto a `FluidScreen`. La `LazyColumn` personalizzata delle impostazioni non collega `fluidGlassQualityScrollConnection`. La qualità ereditata dalla radice segue il movimento del pannello del lettore, senza seguire la velocità della lista delle impostazioni.

Questo è un rischio prestazionale da misurare. Il confronto delle ricomposizioni su 24 gruppi semplici non misura catture, GPU, tempi dei fotogrammi o cambio dell’accento.

Sorveglierei soprattutto le nove lingue, le dieci licenze complessive dell’engine, Download, Orologio e il registro Soloist da quaranta righe. R38 raccomanda otto righe per pannello. Sul tablet e al 200% la dimensione effettiva conta più del numero di voci.

## 3. Eccezioni e ritocchi

- **Laboratorio e Diagnostica.** Confermo i fondi pieni residui in `SettingsScreen.kt:516 e 644` e `SquareApp.kt:1661`. R38 non espone un parametro per questi gruppi. `FluidExperimentRow` è pubblico, ma la conferma dell’esperimento è interna. La pagina diagnostica incorpora anche gestione dei rapporti e conferme. Condivido la richiesta di estendere l’engine. Eviterei sia la duplicazione nell’app sia un vetro nascosto dietro il grigio.
- **Primo avvio, fogli e messaggio radio.** Eccezioni giustificate. Il primo avvio dipinge `pageFloor`, i pannelli rapidi hanno già una propria superficie e il messaggio radio è una sovrapposizione indipendente. Non ho trovato altri gruppi grigi permanenti equivalenti a quelli della foto.
- **Vetro annidato.** Licenze e novità dell’orologio sono correttamente esterne ai gruppi. Le scelte usano righe con spunta. Le lenti dei pomelli sono parte del comportamento previsto da R38. Nella guida Soloist rimangono la pillola d’errore e il pulsante animato di download, già presenti prima di questo intervento.
- **Cronologia.** Il tema locale ha una motivazione reale per artista e data delle righe. Lo restringerei all’elenco per evitare che cambi anche ricerca e stati vuoti. Su finestre da 900 dp in su resta inoltre un rischio preesistente di sovrapposizione col lettore laterale, perché `ListeningHistoryPage.kt:80–87` non usa `LocalPageEndInset`.
- **Libreria, artista e offline.** Corretto il fondale specifico dell’artista, già miscelato al 78% con il fondo della pagina. Nessuna regressione funzionale individuata. Verificare comunque data dell’ultima uscita e avviso offline in scuro.
- **`veilStops` internal.** Modifica ragionevole per condividere i valori reali con algoritmo e prova. La lascerei.
- **Pampa Store.** Il percorso di scrittura, l’eccezione locale, il ritorno alla preferenza condivisa e il limite effettivo 0–0,5 sono conservati. Senza canvas i gruppi tornano pieni.
- **`SharedGlassWriterTest.kt:65–78`.** Il passaggio a `runTest` elimina una vera gara del test. Non vedo un errore applicativo nascosto. Rimane possibile invertire nel prodotto l’accodamento e `choseByHand()` senza che questa prova deterministica se ne accorga, perché lo scrittore attende comunque la sospensione. Aggiungerei una verifica specifica dell’ordine di pubblicazione.

## 4. Controlli sull’S25, in ordine di utilità

1. **Scuro, copertina panna con dettagli blu.** Confrontare titolo, sottotitolo, note, rosso distruttivo, pomello e pista. Provare vetro minimo e di serie, poi contrasto di sistema medio.
2. **Chiaro, copertina rosa della richiesta originale e blu notte.** Verificare quanto staccano i due gruppi principali e la leggibilità delle note in alto.
3. **Cambio canzone a impostazioni aperte.** Alternare copertine chiare e scure, anche durante lo scorrimento di App. Cercare riflessi rimasti indietro, scatti e cambi improvvisi dell’accento.
4. **Orologio.** Provocare errori simultanei nei campi senza avviare un’installazione. Controllare pillole, ritagli e testo al 200%.
5. **Riduci trasparenza.** Confrontare App, Cronologia e Libreria. Verificare anche la preferenza condivisa dello Store e il ritorno all’impostazione precedente.
6. **Pagine lunghe e fogli.** Espandere licenze e novità, aprire Soloist, controllare Copia in Account e nel foglio Web API. Ripetere in orizzontale. Sul tablet verificare separatamente il lettore laterale.

## Verdetti

**Pronto per una prova sul telefono? Sì.** La conversione principale è coerente e non ho trovato difetti gravi che impediscano il collaudo.

**Pronto da unire? Da unire dopo i ritocchi.** Correggerei gli errori annidati dell’orologio, la preferenza ignorata dalla cronologia, il caso Copia in Cerca e la prova incompatibile con release. Prima dell’unione verificherei sul Samsung la gerarchia in scuro e la leggibilità delle note esterne. Laboratorio e Diagnostica possono attendere un’estensione condivisa dell’engine.
