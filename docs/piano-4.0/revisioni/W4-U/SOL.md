# Revisione di W4-U (interfaccia e R26) — critico GPT-6.2 Sol

- **Cosa**: ramo `t3/fluidify-interfaccia`, `38467a99` rispetto a `e71fadfb`.
- **Chi**: GPT-6.2 Sol xhigh, partito il 4/12 alle 17:59 e finito verso le 18:16.
- **Focus**: codice e comportamento.
- **Verdetto**: **bloccare l'unione** finché non ci sono le correzioni, più una verifica della condivisione fino al ritorno dal selettore di Android.
- **Prove del critico**: ha riprodotto su JVM quattro risultati sbagliati, con le prove in [`prove-sol/`](prove-sol/), copiate dal suo worktree:
  - [`ReviewWrappedShareLifetimeTest`](prove-sol/ReviewWrappedShareLifetimeTest.kt.txt): il foglio compare dopo la chiusura;
  - [`ReviewSearchHistoryCorruptionTest`](prove-sol/ReviewSearchHistoryCorruptionTest.kt.txt): due casi di dati danneggiati in cui si perdono ricerche ancora leggibili;
  - [`ReviewSoloistLabChoiceTest`](prove-sol/ReviewSoloistLabChoiceTest.kt.txt): la scelta di Soloist cancellata.
- **Controlli che tornano**: sottomodulo, `engine.properties` ed `engine.commit` sulla R26 `68e36130`; `engine-doctor` «Tutto a posto».
- **Test già esistenti**: i 5 test originali delle ricerche recenti e i 13 del seek passano. `unacknowledgedSeekExpires…` è passato in 2,983 s: la scadenza nel codice è di 3 s, e il test aspetta al massimo 5 s di tempo reale. Il rosso del rapporto è compatibile con un ritardo dello scheduler, ma il carico del PC come causa non è dimostrato.

## Tabella

| Criterio | Voto | Perché |
|---|---:|---|
| Correttezza delle voci della parte 1 | 3/5 | La condivisione può ricomparire dopo la chiusura, e la pillola «aggiunto alla coda» può confermare una coda rifiutata |
| Aggancio della R26 | 4/5 | Tutto coerente e collegato, ma il filtro del Laboratorio cancella una scelta salvata |
| Wrapped su `FluidStories` | 2/5 | Pausa e dito tenuto seguono strade distinte, ma la generazione dell'immagine sopravvive alla chiusura del visore |
| Dati salvati | 2/5 | La conversione di una lista integra funziona; con dati danneggiati si perdono brani recuperabili |
| Nessuna regressione senza Soloist | 3/5 | Cambiare variante può azzerare la scelta di Soloist |
| Uso dell'engine secondo la skill | 4/5 | I componenti sono quelli dell'engine; manca la pulizia delle uscite chiesta dalla skill |
| Lingue | 4/5 | Risorse e tipi degli argomenti a posto in 8 lingue; una frase portoghese è rimasta europea |
| Accessibilità | 3/5 | I comandi perdono contrasto sui fondi intermedi |
| I test provano il comportamento | 3/5 | Ricerche recenti, riapertura e isolamento sono provati davvero; il test del Wrapped controlla solo la coda, la presenza del tasto e il nome del file |
| Privacy e sicurezza | 3/5 | Il provider è privato e gli intent danno solo la lettura, ma i PNG personali si accumulano in cache |

## Problemi

1. **Grave · verificato con una prova: il foglio ricompare dopo la chiusura.**
   - **Cosa succede**: una copertina viene bloccata durante l'esportazione, le storie si chiudono, poi la copertina si sblocca. «Salva in File» compare sopra la home. Il lavoro appartiene al composable che resta montato, e anche `ON_STOP` passa dalla chiusura.
   - **Correzione**: legare l'esportazione a una sola apertura, annullarla alla chiusura e ricontrollare apertura e storia prima di mostrare il risultato. Sospendere il tempo della storia già al tocco.
   - **Dove**: `WrappedStories.kt:203`.
2. **Medio · verificato con due prove: una voce rotta fa perdere anche quelle buone.**
   - **Primo caso**: la lista vecchia ha un brano valido e una voce rotta.
   - **Secondo caso**: il formato nuovo è illeggibile e quello vecchio integro.
   - **In tutti e due**, alla prima aggiunta resta solo il nuovo album: una lettura fallita diventa una lista vuota, e la scrittura dopo cancella la chiave vecchia.
   - **Correzione**: recuperare le voci leggibili, distinguere `[]` da un errore e cancellare il formato vecchio solo dopo una conversione verificata.
   - **Dove**: `SearchHistoryStore.kt:94`.
3. **Medio · verificato con una prova: la variante senza Soloist cancella la scelta del Laboratorio.**
   - **Cosa succede**: `FluidLab` cancella le scelte delle chiavi che non sono nella lista.
   - **Correzione**: Soloist resta registrato con la sua scelta; il filtro vale solo per la visibilità della riga.
   - **Dove**: `FluidifyExperiments.kt:81`, `FluidLab.kt:457`.
4. **Medio · verificato nel codice: «Aggiunto alla coda» può essere falso.**
   - **Cosa succede**: mentre suona un file del telefono, la coda rifiuta un brano Spotify, ma il Wrapped mostra già la spunta e non lascia riprovare.
   - **Correzione**: confermare solo dopo che il brano è entrato davvero, e riattivare il tasto se è stato rifiutato.
   - **Dove**: `WrappedStories.kt:248`, `I06PlaybackIngress.kt:32`.
5. **Medio · verificato nel codice: i PNG personali restano in cache anche dopo un annullamento.**
   - **Cosa succede**: l'immagine contiene titolo, contenuti, copertine, brano e firma. Ogni esportazione crea un file in `cacheDir/fluid-share`, e la pulizia dell'engine non viene mai chiamata.
   - **Correzione**: cancellare le esportazioni annullate e dare una scadenza alle altre, lasciando alle app di destinazione il tempo di leggerle.
   - **Dove**: `WrappedShare.kt:81`; la skill ne parla in `condivisione.md:174`.
6. **Medio · verificato con un calcolo: il contrasto non basta sui fondi intermedi.**
   - **Cosa succede**: la R26 usa il bianco fino a una luminanza di 0,5. Su `#888888` il bianco dà 3,54:1, il nero 5,92:1.
   - **Correzione**: passare a `FluidStory` un `ink` calcolato sul contrasto, come faceva il visore di prima, e usare lo stesso criterio per le barre di sistema.
   - **Dove**: `WrappedStories.kt:243`, `FluidStories.kt:916`.
7. **Minore: una frase portoghese è rimasta europea.**
   - **Dove**: `values-pt/playlist_edit_strings.xml:8`.
   - **Correzione**: «ligação» diventa «conexão», «conta com sessão iniciada» diventa «conta conectada».

## Sospetti

- **Medio: «Salva in File» può perdere il risultato del selettore.**
  - **Il dubbio**: l'engine registra il callback dentro il foglio. Se il selettore manda Fluidify a `ON_STOP` e il foglio esce dalla composizione prima del risultato, il salvataggio salta.
  - **Correzione**: far vivere il salvataggio in un host che sopravvive alla chiusura delle storie.
  - **Dove**: `WrappedStories.kt:190`, `FluidShareSheet.kt:771`.
- **Minore: la normalizzazione può partire con il valore vecchio.**
  - **Il dubbio**: «Riprova» nelle impostazioni può avviare il motore direttamente, e il motore legge ancora la preferenza `normalize`.
  - **Correzione**: applicare la regola nel punto comune in cui Soloist si prepara.
  - **Dove**: `SoloistLink.kt:142`, `SoloistSetup.kt:162`.

## Cosa regge, dal codice

- La pausa esplicita sospende l'anteprima e rende il focus; il dito tenuto ferma solo il tempo della storia.
- `ON_STOP` chiude il visore e rilascia la sessione audio.
- L'uscita dall'account svuota il Wrapped.
- Il manifest gestisce la rotazione normale senza ricreare l'attività.
- Restano da vedere sul telefono: una chiamata, lo schermo spento, la rotazione e TalkBack.
