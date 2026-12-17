# AirPods e ritocchi dopo la prova del 15 dicembre

Base `527957f0`, Fluid Engine R38. Riscontri di partenza in [ESITI-15-12](../ESITI-15-12.md). Le prove qui sotto sono sulla VM con Java 21. Nessun APK installato. Le catture dell'S25 sono sul PC dell'operatore.

## Collegamento e comandi AirPods

### A1 · Perché a volte partiva e a volte no

L'apertura dell'app cercava una coppia già selezionata, abilitata e verificata. Con un'installazione nuova mancavano tutte e tre le cose. Anche dopo aver concesso il permesso si aggiornava solo l'elenco dei dispositivi abbinati. In più, un controllo prima del primo permesso poteva registrarlo come revocato.

A processo vivo arrivava l'evento Bluetooth. A processo spento il ricevitore creato in memoria non c'era più. In background il vecchio percorso richiedeva anche l'opzione delle automazioni in background e un'associazione Companion valida. Al riavvio il ricevitore usciva subito senza coppia salvata e non teneva vivo il processo mentre aspettava Android. Un ulteriore controllo all'apertura rifiutava la verifica fatta prima di un aggiornamento di sistema. Sono condizioni diverse che spiegano l'intermittenza. Non abbiamo il registro Bluetooth dei singoli tentativi del mattino.

**Ora** Fluidify chiede una volta l'accesso ai dispositivi nelle vicinanze, nell'app visibile dopo l'introduzione, da Android 12. Dopo un rifiuto si può tornare in Impostazioni › AirPods. Nessuna scansione, nessuna richiesta di avviare musica, leggere notifiche o gestire chiamate.

- A telefono già collegato, all'arrivo della connessione audio Bluetooth (A2DP), dopo un riavvio o un aggiornamento, Fluidify interroga Android. Aspetta il profilo al massimo cinque secondi. Il ricevitore Bluetooth richiede al mittente il permesso di sistema `BLUETOOTH_PRIVILEGED`. Fluidify non richiede quel privilegio per sé.
- Considera solo i dispositivi audio collegati e abbinati. Riconosce una coppia già verificata, il servizio di controllo AACP o il nome AirPods. Preferisce la coppia scelta se è connessa. Nel dubbio fra due nuove coppie lascia la scelta in Diagnostica.
- Il nome da solo non dà accesso ai comandi. Sulla stessa connessione devono arrivare la sottoscrizione, un modello riconosciuto e un dato indipendente, per esempio la batteria. Fino ad allora i comandi restano nascosti. Se la verifica iniziale non arriva, la sessione si chiude dopo 30 secondi. Stop, disabilitazione, revoca e Dimentica restano validi. Per le installazioni precedenti è riconosciuto un solo caso di falsa revoca, il primissimo controllo senza coppia, sessioni né cronologia. Nessuna automazione viene attivata di nascosto.
- Il sistema può rifiutare l'avvio del servizio in background. L'app rilascia la risorsa e può riprovare al prossimo evento utile. Nessun ciclo di risveglio. Android documenta gli [eventi Bluetooth che possono raggiungere l'app da chiusa](https://developer.android.com/develop/background-work/background-tasks/broadcasts/broadcast-exceptions) e i [limiti all'avvio dei servizi](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start). Un arresto forzato va rispettato.

**Prima** il controllo del manifest non trovava il ricevitore A2DP e Compose trovava ancora `airpods-open-Setup` nella pagina principale. Le prove del controller simulano profilo freddo, due eventi, riavvio senza Companion, altoparlante, due coppie, auricolari rinominati, revoca durante l'attesa, Stop e Dimentica. La prova del protocollo usa il servizio reale con una connessione simulata.

### A2–A7 · Interfaccia LibrePods

| Voce | Cosa cambia e come controllarlo |
|---|---|
| A2 | «Collega AirPods» è in fondo a Diagnostica. Indietro torna lì. In alto compare lo stato della connessione. Prima la prova non trovava «Collegate». Anche le azioni che aprono Android ora sono in evidenza e in semigrassetto. Quelle bloccate restano attenuate con il motivo. |
| A3 | Il controllo di conversazione usa il titolo. Con le automazioni spente la riga è disabilitata e la spiegazione è nella riga stessa. Il controllo si ripete quando arriva il comando. Prima Compose trovava una riga abilitata. La prova del protocollo verifica anche che da bloccata non parta una scrittura. |
| A4 | Il tratto dell'anello resta dentro la superficie di disegno. Oltre l'80% la carica ottimizzata mostra tutta la percentuale. Se il rilevamento della sessione corrente segnala un auricolare indossato, la vista non mostra la ricarica sugli auricolari. Il protocollo indica primario e secondario, senza garantire il lato fisico. Il dato della custodia e i pacchetti originali restano intatti. Prima la lettura al 97% conservava lo stato 1, in carica, con entrambe le orecchie occupate. |
| A5 | Prima la legenda dipendeva solo dalla scala del carattere. A 296 dp il nome completo era sul comando accessibile, la scritta veniva divisa e troncata. Ora si misurano le parole e si usa la legenda di LibrePods a tutta larghezza se una voce non entra. Il test chiede la misura della scritta italiana. |
| A6 | Prima sorgente, FLAC e karaoke occupavano la stessa posizione in alto sulla copertina. Ora barra, sorgente e badge consumano la propria altezza prima di misurare la copertina. FLAC e karaoke si escludono. Prova di 16 combinazioni con e senza cuffie e badge, titolo normale e lungo, larghezze 320 e 1.000 dp. |
| A7 | Le immagini degli auricolari erano già nella memoria temporanea dell'app. Mancavano i tre PNG delle modalità, decodificati anche per la legenda. Ora condividono la stessa memoria. Niente secondo strato di vetro per il gruppo dentro il foglio. I nomi dei dispositivi abbinati si leggono fuori dal thread grafico solo entrando nella scelta manuale. Il menu aperto ignora volume, elenco e registro, quello chiuso non osserva le cuffie. |

La prova Compose conta quante volte viene eseguito il corpo del menu aperto per cinque cambi del volume del telefono. Prima erano **5**, dopo **0**. La prova grafica controlla anche 72 punti lungo ciascun anello al 97% e al 95%. Il dato dell'S25 resta quello del 15 dicembre, 22,13% di fotogrammi lenti su 976, percentili 11/26/30/48 ms. Per sapere quanto cambia sul telefono occorre ripetere la misura. Il conteggio Compose non misura il tempo della GPU.

## Altro

### O1 · Account Pampa e vetro

Ho controllato il manifest debug generato per `dev.pampa.fluidify.e4`. Nelle query ci sono `com.pampa.store` e `com.pampa.store.debug`. R38 cerca `com.pampa.store.account`, il metadato `dev.pampa.account.HOST = 1` e la stessa firma dell'app. La [prova T4 sul tablet](DIFETTI-TAB.md#t3-t4-e-t5) con 1.9.1, codice 35, elencava due provider e mancava quello dell'account. È la stessa versione indicata sull'S25. La firma della .e4 del PC è di debug. Anche con il provider serve una firma compatibile. Mancano il certificato e l'elenco dei provider letti direttamente dallo Store dell'S25.

**Variante di prova.** L'orchestratore ha ricevuto conferma dal team engine. Ho verificato in R38 che sia `AppPolicy.DEV_SUFFIXES` in `engine-account-host`, sia `AiAssistPolicy.DEV_SUFFIXES` in `engine-ai-bridge`, contengono solo `.debug` e `.dev`. L'hub dell'Account quindi non riconosce `dev.pampa.fluidify.e4` come variante di prova di Fluidify. Anche con un provider funzionante questo può impedire il riconoscimento. L'engine aggiunge `.e4` in R39. Nessuna FY per i suffissi. La verifica della firma e la presenza del provider restano due controlli distinti.

Prima la riga dell'account usava il messaggio «serve Pampa Store» anche quando mancava solo il provider. Le tre prove preesistenti del vetro passavano già. Mostravano che il pacchetto da solo non bastava per ottenere il valore condiviso. Ora l'account chiede di aggiornare lo Store senza provider. Per una firma diversa si indica l'indisponibilità. La riga del vetro conserva l'origine o l'avviso, senza il paragrafo introduttivo. Nessuna modifica alle verifiche di R38. La prova aggiunta distingue anche la firma incompatibile.

### O2–O5 e ritocchi visivi

- **O2** Il titolo hindi della pagina App era «ऐप». Il titolo corto e quello grande sono ora «ऐप की सेटिंग» (impostazioni dell'app). La barra è quella di R38. La prova controlla la riga agganciata dopo lo scorrimento a 360 dp. La sostituzione con puntini vista sul Samsung non è stata riprodotta su quel dispositivo dalla VM.
- **O3** Il codice selezionava esplicitamente Copertina per qualunque pagina diversa da Testo. Anche la prova precedente lo richiedeva. Info ha ora la sua posizione nello stesso selettore. La prova controlla che rimanga una sola scelta e il ritorno a Copertina. Sul tablet resta la barra laterale.
- **O4** I due menu verificavano solo tipo e prefisso Spotify. Ora devono essere confermati proprietario e possibilità di modifica. Servono rete, lettura terminata e una posizione valida. Senza indice un brano duplicato è ambiguo. La prova copre anche proprietario sconosciuto, album, raccolta e doppioni.
- **O5** Con i primi metadati incompleti la prova mostrava il titolo senza «First artist». Ora si leggono anche la voce di coda e i crediti. L'ultimo artista noto si riusa solo per lo stesso identificativo. La prova passa poi a un brano diverso senza artista.
- **Cuore** Prima il cuore del lettore era sempre pieno quando il brano risultava nei preferiti. Ora è vuoto per il comando inattivo e pieno con il colore attivo nei preferiti. Rimane il segno di spunta per un brano già salvato altrove.
- **Esperimento e guida** Il collegamento della scheda usa il colore principale del tema. Una copertina neutra può renderlo grigio. Uso il ripiego cromatico già presente nella barra di Fluidify per le impostazioni, gli anelli e i comandi attivi. Nella guida la piccola icona era parte dello stesso tasto. La goccia usa il riempimento pieno con la freccia di avanzamento dell'engine. Nessun testo di Soloist è cambiato.

### O6 · Testi tolti, per il controllo di Alessio

Prima il controllo dei richiami trovava ancora le note del tema, del vetro e della barra e i riepiloghi di navigazione. Tolte 19 risorse in ciascuna delle otto lingue (en, it, es, fr, de, pt per il Brasile, tr, hi). Qui sono riportate le frasi italiane.

- «Togliendo Fluidify dalle app recenti la musica va avanti. Dalla notifica si ferma come sempre.»
- «Controlli AirPods»
- «Quando parli, Fluidify può mettere in pausa la musica, abbassare il volume o fare entrambe le cose.»
- «Si connette a questo dispositivo in automatico.»
- «Consente la cancellazione del rumore con una sola AirPod nell'orecchio.»
- «Automatica parte dalla stima della connessione e poi segue la musica: un brano che si inceppa o che tarda a partire la fa scendere di un gradino, e diversi brani rapidi di fila la fanno risalire.»
- «Il tuo account, l’applicazione Web API e la disconnessione»
- «Da dove arriva la musica, qualità, download e dissolvenza»
- «Lingua, vetro e barra in basso»
- «Versione, permessi, licenze e sviluppatore»
- «Aggiunge in cima alla libreria uno scaffale con la musica salvata su questo telefono.»
- «La barra in basso si stringe in una pillola mentre scorri. È l'animazione più costosa dell'app: disattivarla è più fluido sui telefoni vecchi.»
- «A che qualità viene tenuto un download. Qui non c'è l'automatico: un download si fa una volta e resta, quindi non deve essere la copia che la connessione permetteva in quel minuto.»
- «Scarica tutto quello a cui hai messo mi piace, e segue ogni cuore che aggiungi o togli.»
- «Riproduci solo ciò che è scaricato, senza chiedere niente a Spotify.»
- «Il chiaro porta la copertina verso la carta, lo scuro la porta verso il buio. È la stessa pagina, letta in due versi.»
- «La copertina dietro, cosa sta suonando, e i tre tasti. Segue il tema dell’app.»
- «Fluidify su Wear OS, aggiornamenti»
- «La luce nel lettore e nel mini player segue la musica.»

La riga che apre una pagina ha ora solo il nome. Anche per Soloist non presenta più il riepilogo «Account, build, lossless e chi suona adesso». Le risorse di Soloist e il testo dell'esperimento restano all'altro agente. Per i componenti dell'engine, senza alterare il sottomodulo, Fluidify non mostra più queste quattro righe.

- «Segue le impostazioni del telefono.»
- «Sfondi neri nel tema scuro, per gli schermi OLED.»
- «Da trasparente, che lascia vedere ciò che c'è dietro, al vetro di serie, più sfocato.»
- «Le scelte fatte in quest'app tornano quelle di Pampa Store.»

Rimangono i dati che cambiano, i motivi di un blocco e gli avvisi utili, fra cui il costo di Canvas, il Wi-Fi, il riavvio richiesto dalla qualità, la conferma di cancellazione e i permessi. L'avviso «Abilita prima le automazioni di Fluidify» ha perso le copie isolate sopra e sotto le schede.

### Prove host aggiornate

- Le catture delle modalità richiedevano quattro etichette sotto le icone con carattere al 100% e al 130%, anche dove non entravano. In 21 combinazioni su 24 di lingua, larghezza e superficie ora si richiede la legenda. Restano compatte in inglese a 412 dp al 100% e sulla pagina italiana a 412 dp al 100%. Dal 150% rimane sempre la legenda. A 360 dp può servire scorrere fino alle ultime voci.

- Le prove di navigazione e contrasto entrano in Diagnostica prima di cercare il pulsante manuale. L'avviso sull'uso di una sola app di controllo precede ancora la scelta. Le catture di fine pagina puntano a Diagnostica.
- Le prove che inviano la configurazione della conversazione accendono prima le automazioni nel dispositivo simulato. Con il comando principale spento la prova cerca il motivo dentro l'interruttore e verifica che la preferenza locale non cambi. Le sequenze di byte richieste al dispositivo sono le stesse.
- La prova di Info richiedeva che Copertina restasse selezionata. Ora controlla la scelta di Info e poi il ritorno esplicito a Copertina.

## Richieste FY da inoltrare

**Store e Fluid Engine · Distinguere Store assente, versione senza Account e firma diversa**

> Sul Galaxy S25 e sul Tab S9 è installato com.pampa.store 1.9.1, codice 35. Sul tablet manca com.pampa.store.account. Nella .e4 di Fluidify, su R38, entrambe le query sono nel manifest ma la riga dell'account propone di installare lo Store e manca il vetro condiviso. Chiediamo al team Store di indicare la prima versione che offre il provider con dev.pampa.account.HOST = 1 e la preferenza del vetro. Chiediamo all'engine di distinguere gli stati assente, installato senza provider e installato con firma incompatibile, preservando il controllo della firma. Nel primo caso proporre l'installazione, nel secondo l'aggiornamento, nel terzo spiegare l'incompatibilità senza inviare dati. Verificare anche la combinazione app debug e Store release. Su una coppia con firme compatibili e provider disponibile, spostare il cursore nello Store deve aggiornare l'app salvo un'eccezione locale. Su 1.9.1 la riga non deve dire che manca il pacchetto.

**Fluid Engine · Integrazione alla FY-82 sul vetro**

> Su Galaxy S25, tema scuro, italiano, carattere 1,0, aprire Impostazioni › Riproduzione e toccare Lossless. Nel foglio Funzioni sperimentali si leggono le righe della pagina dietro il bordo inferiore. Verificare l'attenuazione del contenuto di sfondo sotto bordo e area sicura durante l'ingresso, da fermo e in uscita, con vetro di serie e trasparente. Il testo sottostante deve risultare illeggibile e la scritta sul foglio deve restare nitida. Applicare la correzione al foglio condiviso anche nelle altre app Pampa. Riferimento sul PC dell'operatore, b2-02-lossless-foglio.png.

## Prove sulla VM

Java 21, `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`. Ogni build passa dalla coda gradle-slots e usa `bash gradlew.lf -Pkotlin.daemon.jvmargs=-Xmx4096m --max-workers=2 --no-daemon --no-watch-fs --no-build-cache --continue`. XML contati per modulo, compresi quelli che Gradle giudica già aggiornati.

- Sulla base, 10 prove mirate, 7 rosse e 3 verdi. Le sei nuove prove AirPods e quella di Media3 erano rosse. Per A5 la prima selezione trovava il comando accessibile privo di misura. La prova definitiva cerca proprio il testo disegnato. Per le altre voci il controllo iniziale è stato sul codice e sulle risorse, separato dalle prove automatiche successive. Per O2 e le tinte l'evidenza iniziale è l'osservazione dell'S25. Non ho riprodotto i pixel originali né misurato i tempi del Samsung sulla VM.
- Le prime due ricompilazioni mirate si sono fermate rispettivamente su una graffa nel selettore e sul parametro di navigazione mancante in una prova di Diagnostica. Corretti entrambi. Riavvio della VM durante la successiva corsa, senza esito complessivo. I tre errori visibili nel registro riguardavano la vecchia posizione di Collega e le prove di scrittura della conversazione con automazioni spente. Ho adeguato i casi di prova.
- Prima corsa completa con Soloist, 23 min 55 s. Entrambi gli APK e manifest riusciti. Su 3.492 prove, 21 vecchie aspettative sulla legenda e una prova di Soloist rosse. `SoloistEngineTest` alla riga 667 si aspettava `OTHER_ACCOUNT` e riceveva `NOT_SIGNED_IN`. Il modulo Soloist è rimasto invariato. Le 12 prove S25, comprese la connessione con il servizio e la lettura dei pixel, sono passate.
- Risorse, controllo indipendente su XML. Le stesse 19 chiavi rimosse e una nuova chiave per l'account in tutte le lingue, nessun richiamo XML residuo. Verificato anche il contenuto dei manifest generati, di entrambi gli APK e delle librerie native. Il telefono contiene le 12 librerie di Soloist arm64. Wear contiene il core arm64 e armeabi-v7a.

### Esito finale della corsa con Soloist su `7c3a2be6`

**KO nel solo modulo Soloist.** Il 15 dicembre `air15-con2` ha concluso 3.492 prove in 472 classi. Sono passate 3.491 prove, una è fallita e nessuna è stata saltata. Gradle ha impiegato 19 min 36 s dopo 1 h 7 min 55 s di coda. Il runner ha restituito codice 1. Dei 539 task, 9 sono stati eseguiti e 530 erano aggiornati.

| Modulo | Classi | Superate | Totale |
|---|---:|---:|---:|
| App | 380 | 2.854 | 2.854 |
| Wear | 41 | 204 | 204 |
| Protocollo Wear | 15 | 97 | 97 |
| Core | 16 | 63 | 63 |
| Soloist | 20 | 273 | 274 |
| **Totale** | **472** | **3.491** | **3.492** |

Sono verdi le 12 prove S25, le 21 catture corrette e le 9 prove nelle due classi con «Translation» nel nome. Gli APK debug e il controllo del manifest release con Soloist risultano aggiornati dalla prima corsa. Il log riporta anche una riga di eccezione su `DefaultDispatcher-worker-1` senza dettaglio. Gli XML dell'app non riportano errori.

La prova sull'altro account, rossa al primo giro, è passata. L'unico errore finale è in `SoloistEngineTest.kt`, riga 1348, prova `a control socket that keeps failing is tried again less and less often`. Si aspettava la sequenza di attese in millisecondi `[1000, 2000, 2200, 4000, 8000, 16000]` ed è arrivata `[2200, 1000, 2000, 4000, 8000, 16000]`. Non ho modificato il modulo.

Su indicazione finale dell'orchestratore chiudo con questa corsa. La suite completa senza Soloist non è stata avviata. Le correzioni emerse dalle revisioni sono affidate al giro successivo.

## Come ripetere sul telefono

1. Usare la .e4 del PC con il certificato abituale. Per l'avvio pulito usare un profilo di prova, senza cancellare i dati dell'installazione di Alessio. A cuffie già collegate finire l'introduzione. Dare il permesso una volta. Controllare che compaia la pillola senza aprire Impostazioni. Ripetere negando, riaprire, verificare che non insista e concederlo dalla pagina AirPods.
2. Con l'app in background riporre e reinserire le cuffie. Ripetere a processo terminato normalmente e dopo riavvio e sblocco, anche con una cassa abbinata e l'orologio. Verificare che non compaiano comandi per altri dispositivi, che non parta musica e che Stop e Dimentica resistano al successivo collegamento. Controllare il caso di due coppie, la via manuale e Indietro.
3. Guardare livello e fulmine nelle orecchie e in custodia, con una sola cuffia e con la custodia in carica. Provare la conversazione prima e dopo l'attivazione delle automazioni. Controllare le quattro modalità a carattere normale e grande. Ripetere cinque aperture del menu e cinque del menu del brano, con la stessa traccia e lo stesso periodo di misura del 15 dicembre.
4. Su telefono e tablet provare sorgenti lunghe con e senza AirPods, FLAC e karaoke. Verificare l'accesso alla playlist, Info e Copertina, cuore, artista al primo Play e dopo un cambio traccia. Provare la rimozione in un Daily Mix e una playlist propria. Controllare l'eventuale duplicato.
5. Con la lingua hindi scorrere App fino al titolo compatto. Controllare anche la guida, la freccia e il collegamento dell'esperimento su una copertina grigia. Per lo Store annotare solo versione, disponibilità del provider e compatibilità di firma. Con una coppia compatibile verificare variazione, eccezione e ritorno al vetro condiviso.

## File modificati

Nei percorsi Kotlin, `…` indica `java/dev/lelonio/square`. Per le risorse sono elencate le cartelle di lingua.

- `app/manifest-baseline` — `release-soloist.txt`, `release.txt`.
- `app/src/main` — `AndroidManifest.xml`.
- `app/src/main/res/airpods_strings.xml` — `values-de`, `values-es`, `values-fr`, `values-hi`, `values-it`, `values-pt`, `values-tr`, `values`.
- `app/src/main/res/localization_completion_strings.xml` — `values-hi`, `values-pt`, `values-tr`.
- `app/src/main/res/localization_lint_closure.xml` — `values-de`, `values-es`, `values-fr`.
- `app/src/main/res/strings.xml` — `values-de`, `values-es`, `values-fr`, `values-hi`, `values-it`, `values-pt`, `values-tr`, `values`.
- `app/src/main/res/strings_engine_components.xml` — `values-de`, `values-es`, `values-fr`, `values-hi`, `values-it`, `values-pt`, `values-tr`, `values`.
- `app/src/main/res/strings_riproduzione.xml` — `values-de`, `values-es`, `values-fr`, `values-hi`, `values-it`, `values-pt`, `values-tr`, `values`.
- `app/src/main/…/airpods` — `AirPodsSocket.kt`.
- `app/src/main/…/airpods/runtime` — `AirPodsApplicationStartup.kt`.
- `app/src/main/…/airpods/runtime/android` — `AirPodsAndroidRuntime.kt`, `AirPodsBootReceiver.kt`, `AirPodsDiscovery.kt`, `AndroidPlatform.kt`.
- `app/src/main/…/airpods/runtime/lifecycle` — `AirPodsStartGate.kt`.
- `app/src/main/…/ui` — `SquareApp.kt`, `TabSelectionAccent.kt`.
- `app/src/main/…/ui/airpods` — `AirPodsBattery.kt`, `AirPodsControls.kt`, `AirPodsListeningModeControls.kt`, `AirPodsMainPage.kt`, `AirPodsMainToggle.kt`, `AirPodsNoiseControl.kt`, `AirPodsSetupPages.kt`, `AirPodsUiModel.kt`, `AirPodsUiStrings.kt`.
- `app/src/main/…/ui/airpods/host` — `AirPodsHost.kt`, `AirPodsHostComposition.kt`.
- `app/src/main/…/ui/player` — `PlayerPanel.kt`, `PlayerScreen.kt`, `PlayerState.kt`.
- `app/src/main/…/ui/settings` — `GlassSettings.kt`, `SettingsScreen.kt`.
- `app/src/main/…/ui/soloist` — `SoloistGuideSheet.kt`.
- `app/src/test/…/airpods/runtime/android` — `AirPodsAutomaticReconnectTest.kt`.
- `app/src/test/…/ui/airpods` — `AirPodsC3GesturePagesTest.kt`, `AirPodsC4MainPageTest.kt`, `AirPodsI03OutcomeUiTest.kt`, `AirPodsOnboardingModalTest.kt`, `AirPodsUiReuseTest.kt`, `S25AirPodsTest.kt`.
- `app/src/test/…/ui/player` — `S25LayoutTest.kt`, `S25PlayerTest.kt`, `SaltoPlayerControlsTest.kt`.
- `app/src/test/…/ui/settings` — `SharedGlassControlTest.kt`.
- `app/src/testDebug/…/ui/airpods` — `AirPodsGlassScreenshots.kt`.
- `app/src/testDebug/…/ui/airpods/host` — `AirPodsC4HostCoordinationTest.kt`, `AirPodsScalarHostTest.kt`, `AirPodsScalarHostUiTest.kt`, `HostProtocolFixture.kt`, `S25DiscoveryTest.kt`.
- `docs/piano-4.0/correzioni/AIRPODS-RITOCCHI.md` — questo rapporto.

## Giro 2 dopo le revisioni

Questo giro parte da `b547cec8` con Fluid Engine R38. Aggiorna il primo resoconto, in particolare su nome Bluetooth, selezione, legenda, fulmine e avvisi. I numeri nelle due colonne sono quelli delle revisioni Opus e Astra su `origin/t3/fluidify-4` (`d88abc92`). Le sigle A1–A7 e O1–O6 nel testo sono quelle del rapporto sul Galaxy S25.

### Collegamento automatico e controlli

| Opus | Astra | Riscontro sulla base, modifica e prova |
|---|---|---|
| 1 | 1 | La prova vecchia accettava il nome. Il percorso automatico ora ignora il nome anche se è «AirPods Pro». Richiede abbinamento, audio collegato e servizio AACP oppure una verifica precedente. Con Dual Audio ha la precedenza la coppia verificata, con due nuove coppie non si indovina. `AndroidBluetoothReadinessTest` usa il nome e gli UUID di dispositivi Android simulati. `AirPodsAutomaticReconnectTest` controlla anche che una prova fallita lasci scelta la coppia precedente. |
| 1 | 1 | Prima della risposta la base scriveva scelta e abilitazione. Ora il tentativo tiene solo l'indirizzo in memoria. Sottoscrizione, modello riconosciuto e una lettura indipendente della stessa sessione permettono di salvare in una volta sola verifica, scelta e abilitazione. `S25DiscoveryTest` passa dal servizio, dalla decodifica e dalla memoria del dispositivo simulato. Controlla la pillola prima e dopo la lettura. |
| — | 2 | Il codice all'avvio poteva sostituire la maschera 8 della pressione lunga con 0. Tolta la riscrittura al collegamento. Scrive solo la scelta esplicita. `S25DiscoveryTest` invia 8, aspetta anche il secondo gruppo di pacchetti di apertura e confronta tutte le scritture con i pacchetti ammessi. `I5LongPressRuntimeTest` controlla le modifiche richieste dall'utente. |
| — | 3 | Lo storico mescolava l'arresto B1 e gli arresti successivi. Al primo consenso nell'app visibile si registrano le uscite già note, anche se non ci sono ancora cuffie collegate. La prova inietta due uscite `USER_REQUESTED`, una prima e una dopo. Solo la seconda blocca. Rimangono le prove di Stop, revoca e Dimentica, anche durante il tentativo iniziale. |
| — | 4 | Il primo errore consumava il tentativo per tutta la connessione audio. `appOpened` può ora riprovare una volta per vera riapertura, con gli stessi controlli. La prova simula due riaperture, i duplicati nella stessa apertura e una nuova connessione fisica dopo l'errore. |
| — | 5 | La chiusura del servizio faceva perdere l'evento del manifest. Ora resta in attesa. Quando la chiusura è confermata si ricontrollano coppia collegata, permesso, consenso e possibilità di avvio. Prove con il vecchio servizio distrutto in ritardo, senza Companion, anche revocando il permesso prima della distruzione. |
| — | 6 | Il rifiuto di `startForeground()` salvava uno stop. Ora chiude solo il tentativo che ha ricevuto l'errore. Robolectric fa fallire la promozione del servizio e la riapertura riprova. Una prova distinta rifiuta già `startForegroundService()`. |
| 2 | 14 | Il ricevitore A2DP era sempre acceso. Ora parte spento. Serve il consenso e almeno una verifica o un abbinato con UUID AACP. Si aggiorna anche al cambio di abbinamento e UUID. La prova legge il componente del manifest, aggiunge e toglie l'abbinato, verifica una coppia e poi dà Stop. |
| 7, 8 | 12, 14 | La prova del riavvio chiamava direttamente la scoperta. Ora passa dai ricevitori di riavvio e connessione con un nuovo controller sulla stessa memoria. La vecchia prova relativa a Companion indica che riguarda il solo ricevitore dinamico. `S25AccessTest` monta `AirPodsAccess`, accetta o nega il permesso con il registro dei risultati di Android, ricrea la composizione e torna in primo piano. L'avviso su una sola app di controllo precede il primo tentativo anche col permesso già concesso. Si può annullare, senza scegliere una coppia. |
| — | 7 | Allo scollegamento entrambi i lettori A2DP perdevano il riferimento al proxy. Ora lo chiudono prima di richiederne un altro. Verificati tre cicli lato interfaccia e il ritorno tardivo di una richiesta vecchia lato servizio. |

### Interfaccia, account e testi

| Opus | Astra | Riscontro sulla base, modifica e prova |
|---|---|---|
| 9 | 11 | La pagina manuale caricava solo all'ingresso e dichiarava subito vuoto l'elenco. Ora distingue il primo caricamento dall'elenco vuoto e rilegge gli abbinati a ogni ripresa. Prove Compose in `S25AirPodsTest` e `S25AccessTest`. |
| 10 | 8 | Bastava un auricolare indossato per togliere due fulmini. Ora servono entrambi indossati e un dato delle orecchie successivo alla batteria di quel singolo auricolare. Una lettura più recente della batteria ha la precedenza. Invariati la custodia e i dati originali. Provati i due lati, entrambi, la custodia e l'ordine delle letture. |
| 5 | — | La legenda a quattro righe si vedeva anche sul formato del Samsung. Ora le quattro scritte rimangono sotto le icone, su una o due righe. Si riduce solo il carattere della casella stretta. La parola composta tedesca va a capo fra i due nomi. Prova sulla misura italiana a 296 dp, sulle 24 prove di accessibilità del selettore e sulle 48 combinazioni di lingua, carattere, larghezza e superficie nelle catture. |
| 3, 13 | 15 | A6 usava un testo FLAC finto e una barra isolata. La barra anima la dissolvenza e lo spazio occupato da FLAC e karaoke. La sorgente ha almeno 48 dp. `S25LayoutTest` monta il lettore completo con i badge di produzione a 320 e 1.000 dp, con e senza cuffie, sorgente normale, lunga e hindi. Confronta le posizioni di pillola, sorgente, badge e copertina e misura l'animazione. |
| 4 | 15 | **O2 da verificare sul telefono.** La prima prova usava solo il titolo allungato. Ora prova anche «ऐप» nella barra rimpicciolita a 360 dp con un'attività di abbinamento pubblicata. La barra di Impostazioni non passa una dichiarazione `toolbar`, quindi in R38 il ramo che mette l'attività al posto del titolo non riceve una barra da modificare. Non attribuiamo i «•••» alla lingua o alla pillola senza poterli riprodurre. |
| — | 9 | O4 confrontava il proprietario con `meId`, che restava in memoria dopo il logout. Eliminata la copia dell'identificativo. La riga in memoria e la risposta della rete usano l'account della richiesta corrente. La prova passa da A a B prima del nuovo profilo e copre anche il proprietario assente. |
| — | 10 | O5 dava precedenza all'artista aggregato del brano precedente. Ora legge prima artista e crediti della voce di coda corrente. `S25PlayerTest` prova i crediti nuovi con l'artista vecchio ancora nei metadati e il primo Play con dati parziali. |
| 11, 15 | — | Cambiava l'accento senza ricalcolare il testo sul colore pieno. Verificato il contrasto di almeno 4,5 a 1 sui 256 grigi. In `SoloistGuideSheet.kt` l'unico intervento è in `SoloistPairAction`, dove la goccia usa lo stesso accento e il suo colore di testo. È il punto da guardare all'unione con il lavoro su Soloist. |
| 12 | 17 | O1 partiva da Store assente e poteva aprire il download anche con firma diversa. Finché lo stato è sconosciuto la riga non dà indicazioni né azioni. Se manca lo Store apre il download, se manca il provider apre lo Store installato per aggiornarlo, con firma incompatibile non parte nulla. Per un provider valido decide lo stato dell'account. `SharedGlassControlTest` confronta messaggi e azioni. |
| 14 | 13, 16 | Ripristinati la frase sui download di tutti i preferiti tenuti aggiornati e il sottotitolo di Soloist. Non rimuovo `soloist_page_summary` perché la riga la usa di nuovo. Nessun file `strings_soloist*.xml` modificato. Verificata una risorsa per ciascuna delle otto lingue per i due avvisi e il sottotitolo. |

### Prove sulla VM

Prima delle modifiche ho controllato il codice di `b547cec8` con 29 verifiche sul sorgente, sui collegamenti fra componenti e sulla copertura delle prove. Tutte e 29 hanno mostrato la condizione da cambiare, compresi i test mancanti. Dopo le modifiche le 29 condizioni sono soddisfatte. Questo controllo è distinto dalle prove di comportamento con Gradle. Ho mantenuto una copia separata della base con i nuovi test compatibili per poter eseguire le due versioni sulla VM condivisa.

**Opus 6.** Ho usato Java 21, lingua italiana, i parametri e i task richiesti tramite gradle-slots. La prima attesa della prova sulla base è scaduta prima della partenza. Ho rimesso in coda i due lotti in sessioni indipendenti. Nessun APK della VM installato.

- Base `air2-rosso2`, 9 min 8 s. Su 44 prove mirate dell'app, 27 verdi e 17 rosse. Il nome da solo produceva un avvio invece di zero. Dopo B1 gli avvii erano zero invece di uno. La riapertura e il ricollegamento rapido lasciavano il conteggio a uno invece di due. La promozione rifiutata salvava lo stop. Il servizio scriveva `04 00 04 00 09 00 39 00 00 00 00` dopo avere ricevuto la maschera 8. Il proxy non era stato chiuso nemmeno una volta.
- Sulla stessa base Compose trovava ancora la legenda italiana e il messaggio di elenco vuoto. Al ritorno contava un caricamento invece di due. Mancava l'avviso nel percorso normale. La batteria dava stato 2 invece di 1, il mini player restituiva «First artist» invece di «New artist, Guest». La prima prova del lettore si fermava perché Robolectric lasciava vuoto il percorso delle librerie native. Impostata una cartella temporanea nel test, `air2-rosso-layout` sulla base ha dato due prove verdi e una rossa in 2 min 13 s. La sorgente misurava **29 dp** invece di almeno 48. «ऐप» entrava già nella barra.
- Su `b547cec8` le 54 prove di `SoloistEngineTest` sono passate. Non si sono ripetuti i due errori intermittenti delle righe 667 e 1348. Non ho modificato il modulo.
- Prima corsa completa con Soloist, `air2-con2`, 29 min 29 s. Entrambi gli APK e manifest riusciti. 3.513 prove superate su 3.514. L'unico timeout era nella prova del permesso già concesso, che cambiava l'identificativo del processo simulato dopo aver dato il permesso. Ho spostato la concessione dopo il cambio e verificato lo stato prima di montare la pagina. Nel log anche una riga di eccezione senza dettagli da `DefaultDispatcher-worker-4`, senza un altro errore negli XML.

- Prova mirata dopo la correzione, `air2-permesso`, 8 min 18 s. Verdi le 4 prove di `S25AccessTest` e le 4 di `S25LayoutTest`.
- Prima corsa senza Soloist, `air2-senza1`, 23 min 58 s. Manifest riuscito, 3.079 prove superate su 3.080. Un errore in `I14RecentProjectionTest.kt`, metodo alla riga 67, asserzione alla 78. Al passaggio da B ad A si aspetta un istante con l'elenco dei recenti vuoto. La lettura dell'archivio di A può già essere arrivata. Il test non passa dal codice di proprietà delle playlist. Non ho cambiato né la prova né la cronologia.
- Con Soloist, `air2-con3`, **verde** in 18 min 48 s dopo 32 min 32 s di coda, 473 classi e nessuna prova saltata. Il runner ha restituito 0. Su 539 task, 8 eseguiti e 531 già aggiornati. APK debug telefono e Wear e manifest release già aggiornati dalla prima corsa. Nel manifest debug il ricevitore parte con `enabled=false`. Anche qui una riga di eccezione senza dettagli da `DefaultDispatcher-worker-1`, come nel primo giro, senza errori negli XML.
- Seconda corsa senza Soloist, `air2-senza2`, 17 min 51 s. 3.079 prove superate su 3.080. La prova dei recenti è passata. In `AirPodsHostSnapshotTest` il comando per mostrare un avviso è stato rifiutato come non più attuale alla riga 141. Nella prova ho aspettato che l'interfaccia riceva il primo stato con il permesso Bluetooth e disegni un fotogramma prima del tocco. Restano le due verifiche sul comando accettato e sull'avviso mostrato una sola volta. Nessuna modifica al codice dell'app dopo `64916cac`.

#### Corse finali sul codice `a7567208`

Ho verificato che le copie di `app/src` coincidessero e che `SOLOIST_RUNTIME` generato fosse vero nella prima variante e falso nella seconda. La copia temporanea usata per ripetere la corsa senza Soloist contiene tutti i sorgenti corretti. I totali vengono dagli XML e comprendono anche i moduli già aggiornati.

| Modulo | Con Soloist | Senza Soloist |
|---|---:|---:|
| App | 2.876 / 2.876 | 2.876 / 2.876 |
| Wear | 204 / 204 | 204 / 204 |
| Protocollo Wear | 97 / 97 | — |
| Core | 63 / 63 | — |
| Soloist | 274 / 274 | — |
| **Totale** | **3.514 / 3.514** | **3.080 / 3.080** |

- Con Soloist, `air2-con4`, **verde** in 19 min 56 s dopo 10 min 45 s di coda. 473 classi, 539 task, di cui 8 eseguiti e 531 già aggiornati. APK debug telefono e Wear e manifest release aggiornati.
- Senza Soloist, `air2-senza3`, **verde** in 21 min 53 s dopo 8 min 17 s di coda. 422 classi, 428 task, di cui 4 eseguiti e 424 già aggiornati. Manifest release aggiornato.
- Entrambi i runner hanno restituito 0. Nessuna prova fallita o saltata, comprese le 20 prove S25, le due prove sugli avvisi e sul consenso in `AirPodsHostSnapshotTest` e le quattro della cronologia in `I14RecentProjectionTest`. Entrambi i log riportano ancora una riga «Exception in thread» di `DefaultDispatcher` senza messaggio o traccia, come nel primo giro. Gli XML non la collegano a una prova fallita e non ne ho identificato la causa.

### FY per Fluid Engine sul titolo hindi, se si ripete sull'S25

> Su Fluidify 4.0, R38, Galaxy S25, 420 dpi, tema scuro e carattere 1,0, impostare l'hindi. Aprire Impostazioni › App e scorrere fino a portare il titolo nella barra. Confrontare con la cattura b5-02-hindi-app-su.png del 15 dicembre. Il titolo originale «ऐप» deve restare leggibile anche dopo l'aggancio. Sul Samsung sono stati segnalati tre puntini al suo posto. Con FluidCollapsingTopBar senza toolbar e con un'attività di abbinamento pubblicata, su Robolectric a 360 dp il titolo entra. Chiediamo di ripetere sul dispositivo con «ऐप» e «ऐप की सेटिंग», prima senza attività e poi durante l'abbinamento. Se ricompare, verificare la misura del testo e la scelta tra titolo e attività durante lo scorrimento. Non abbiamo ancora una causa confermata.

### File toccati

- Manifest dell'app e collegamento in `AirPodsAndroidRuntime.kt`, `AirPodsBootReceiver.kt`, `AirPodsComponents.kt`, `AirPodsDiscovery.kt`, `AndroidPlatform.kt`, `AirPodsStartGate.kt` e `AirPodsRuntimeData.kt`.
- Interfaccia in `AirPodsControls.kt`, `AirPodsNoiseControl.kt`, `AirPodsSetupPages.kt`, `AirPodsUiModel.kt`, `AirPodsHost.kt`, `AirPodsHostComposition.kt`, `MainViewModel.kt`, `PlayerScreen.kt`, `PlayerState.kt`, `GlassSettings.kt`, `SettingsScreen.kt` e `SoloistGuideSheet.kt`.
- Risorse in `strings.xml` nelle otto lingue, `airpods_strings.xml` in inglese e italiano, `localization_lint_closure.xml` in tedesco, spagnolo e francese, `localization_completion_strings.xml` in hindi, portoghese brasiliano e turco.
- Prove in `AirPodsAutomaticReconnectTest.kt`, `AndroidBluetoothReadinessTest.kt`, `HostBluetoothObservationTest.kt`, `AirPodsHostSnapshotTest.kt`, `S25AccessTest.kt`, `S25DiscoveryTest.kt`, `S25AirPodsTest.kt`, `AirPodsNoiseLabelTest.kt`, `AirPodsSelectorAccessibilityTest.kt`, `AirPodsGlassScreenshots.kt`, `S25LayoutTest.kt`, `S25PlayerTest.kt` e `SharedGlassControlTest.kt`. Nessun intervento su focus audio, modulo Soloist o sottomodulo engine.

### Cosa guardare sul telefono

1. Con la .e4 del PC ripetere B1 in un profilo di prova, con gli AirPods già connessi. Verificare l'avviso su LibrePods, il permesso chiesto una volta, la comparsa della pillola senza scelta manuale e la pressione lunga invariata. Ripetere negando, poi concedendo dalle Impostazioni.
2. Provare una cassa chiamata «AirPods Pro», anche con Dual Audio. Senza coppie compatibili collegare l'auto a processo spento. Verificare che Fluidify resti chiusa. Con gli AirPods ripetere a processo ricreato, dopo riavvio e sblocco, con riconnessione rapida, dopo Stop, Dimentica e revoca. Verificare in background su Android 14–17, secondo i dispositivi disponibili.
3. Abbinare una seconda coppia dalle impostazioni Android e tornare alla pagina manuale. Guardare l'auricolare in custodia mentre l'altro è indossato, poi entrambi indossati, anelli e nomi delle modalità. Ripetere la misura A7 dei fotogrammi lenti.
4. Su Daily Mix 3 osservare sorgente, copertina e passaggio tra FLAC e karaoke. Controllare anche artista al primo Play, cambio account, menu di rimozione, Store 1.9.1, contrasto di «Inizia il collegamento» con copertina neutra e nota dei download. In hindi ripetere lo scorrimento in Impostazioni › App e confrontare con `b5-02-hindi-app-su.png`, annotando se Soloist è in abbinamento.

## Giro 3

Base `fe279b90`, Fluid Engine R38. Ho confrontato il codice con le due revisioni del giro 2 su `origin/t3/fluidify-4`, commit `e56995f0`. I numeri N sono di Opus, gli altri sono di Astra. La prova sul Galaxy S25 resta da fare.

### Unione con Soloist · Opus N5

Ho confrontato le chiavi dell'app fra `527957f0` e `fe279b90`, lingua per lingua. Mancano le stesse **18 chiavi** in `values`, `values-it`, `values-es`, `values-fr`, `values-de`, `values-pt`, `values-tr` e `values-hi`. Al primo giro erano 19. Il secondo ha rimesso `download_liked_songs_note`. Il terzo non toglie altre risorse.

| File che le usava sotto app/src/main/java/dev/lelonio/square/ui | File XML di origine | Chiavi rimosse |
|---|---|---|
| `settings/SettingsScreen.kt`, enum `SettingsPage` | `strings.xml` | `page_account_summary`, `page_playback_summary`, `page_app_summary`, `page_watch_summary`, `page_about_summary` |
| `settings/SettingsScreen.kt` | `strings.xml` | `quality_auto_note`, `show_local_files_note`, `download_quality_note`, `offline_mode_note`, `theme_note`, `widget_add_note`, `audio_light_note` |
| `settings/SettingsScreen.kt` | `strings_riproduzione.xml` | `keep_playing_on_close_note` |
| `settings/SettingsScreen.kt` | `airpods_strings.xml` per en e it, `localization_lint_closure.xml` per de, es e fr, `localization_completion_strings.xml` per hi, pt e tr | `airpods_feature_quick_title` |
| `settings/GlassSettings.kt` | `strings.xml` | `bar_folds_note` |
| `airpods/AirPodsUiStrings.kt` | `airpods_strings.xml` | `airpods_desc_auto_connection`, `airpods_desc_conversation`, `airpods_desc_one_bud_anc` |

La risorsa `audio_light_note` di Wear usata da `MoreScreen.kt` è separata e resta. Rimane anche `airpods_feature_exclusive_summary`, con il testo aggiornato nel giro 2.

In `origin/t3/fluidify-soloist-giro3` a `53505487`, `SettingsScreen.kt` legge `page.summary` alla riga 315 e cita ancora le cinque chiavi alle righe 703–707. Rimettendo quell'enum mancherebbero cinque riferimenti a `R.string`. All'unione mantenere l'enum di questo ramo con il solo titolo alla riga 756 e il controllo della riga 333 che dà il sottotitolo solo a `SettingsPage.Soloist`. Ho verificato la presenza di `soloist_page_summary` in tutte e otto le lingue su entrambi i rami. Controllare anche la goccia di `SoloistPairAction` in `SoloistGuideSheet.kt`. In questo giro entrambi i file sono invariati.

Ho simulato il confronto a tre sui singoli file contro `c9294a39` del ramo Soloist, senza unire i rami. I file in comune sono tre.

- In `SettingsScreen.kt` ci sono due conflitti. Per entrambi mantenere la parte AirPods, sia la chiamata a `PageRow` sia l'assenza del parametro `summary` nell'enum.
- `SoloistGuideSheet.kt` si combina senza conflitti. Conservare le modifiche della guida del ramo Soloist e l'accento di `SoloistPairAction`.
- In `app/src/test/java/dev/lelonio/square/ui/wrapped/ReviewWrappedShareLifetimeTest.kt` entrambi i rami registrano la sorgente della miniatura. Nel conflitto di `pressingBackWhileTheShareSheetIsOpenClosesOnlyTheSheet` tenere il blocco AirPods che imposta `thumbnailOpened`. L'attesa più sotto controlla quel valore. Basta un solo fornitore del PNG.

La correzione di `I14RecentProjectionTest.kt` è già nel ramo Soloist a `53505487`. Mantenerla all'unione. Controlla lo svuotamento mentre il lettore dell'archivio non può ancora ripubblicare i brani.

### Collegamento automatico e servizio

| Revisioni | Modifica e prova |
|---|---|
| Astra 1, 7 | Android può restituire sia `BOND_NONE` sia zero abbinati quando il servizio non risponde. Con Bluetooth spento, una risposta contraddittoria o un servizio assente lo stato è sconosciuto. Se la lista è vuota da Android 13 controllo anche che il servizio risponda alla richiesta del numero massimo di dispositivi audio. Sulle versioni precedenti aspetto il profilo. Conservo l'ultima abilitazione del ricevitore finché non ho una risposta attendibile. Una verifica vecchia da sola non basta. `AndroidBluetoothReadinessTest` e `AirPodsAutomaticReconnectTest` provano spegnimento, apertura, riaccensione, servizio assente a interruttore acceso e vero disabbinamento. |
| Opus N1, Astra 5 | Annulla, Indietro e tocco fuori chiudono solo l'avviso corrente. Torna alla riapertura, oppure con Accesso Bluetooth dalla pagina AirPods. Continua fa partire la scoperta anche se Android aveva già dato il permesso. `S25AccessTest` monta l'avviso Compose, preme Annulla, usa il tasto Indietro del dialogo e riparte dalla pagina. |
| Opus N2, Astra 8 | Riattiva AirPods può riprendere la scoperta senza scegliere una coppia o abilitare comandi. `AirPodsAutomaticReconnectTest` prova Stop durante la prima sonda, uscita registrata da Android e revoca prima della scelta. Prova anche Dimentica, rilettura della memoria e una seconda coppia con la vecchia ancora collegata. `S25DiscoveryTest` controlla la disponibilità del tasto. |
| Astra 2 | Ricontrollo il permesso a fine attesa, anche su elenco vuoto, rifiuto della richiesta o scadenza. La prova della revoca ora restituisce zero dispositivi e presenta la coppia solo quando il permesso è tornato. |
| Astra 3, 4 | Il ricevitore conserva un solo evento per il collegamento precedente fino a cinque secondi. Rileggo lo stato alla chiusura del servizio. Gestisco anche l'ordine opposto, quando il canale si chiude prima dell'evento e Android non mostra mai lo stato scollegato. Per una sonda già fallita distinguo il passaggio a connesso dalla ripetizione della stessa notifica. Prima di salvare B rifaccio la scelta. Se A verificata è tornata, chiudo B e riprendo A. `AirPodsAutomaticReconnectTest` e `S25DiscoveryTest` controllano i due ordini, la distruzione ritardata del servizio e Dual Audio. |
| Astra 6, Opus N6 | La sonda tiene i valori in memoria solo per la sessione corrente. Li salva dopo la verifica e li scarta alla chiusura. Un'identità non riconosciuta chiude subito il tentativo. La memoria privata in versione 5 esclude dalla scoperta gli indirizzi dimenticati o non riconosciuti. Per riprovare con quello stesso indirizzo serve selezionarlo in Diagnostica. Una semplice riattivazione non lo sblocca. `S25DiscoveryTest` invia INFORMATION, simula fallimento, Dimentica e modello sconosciuto. `AirPodsCleanupPersistenceTest` rilegge anche le versioni da 1 a 4. |
| Astra 9 | Alla prima sessione dopo l'aggiornamento di Android la vecchia verifica identifica la coppia. Per riabilitare i comandi servono sottoscrizione, modello noto e una lettura indipendente della nuova sessione. Aspetto fino a 30 secondi senza chiedere un tocco su Collega. `S25DiscoveryTest` controlla sia la conferma sulla nuova build sia la scadenza, ridotta a due secondi nella prova. |
| Astra 10, Opus N8 | Il servizio tenta subito la promozione, anche se nel frattempo è sparita l'autorizzazione. La prima notifica non offre azioni senza una sessione valida. Se Android ricrea il servizio con intento nullo, rileggo il consenso, gli arresti, il permesso e il collegamento. `S25DiscoveryTest` arriva alla sottoscrizione senza un secondo avvio. `AirPodsAutomaticReconnectTest` e `AirPodsComponentsTest` provano i rifiuti. |
| Opus N9, Astra 14 | Le letture e le scritture del componente avvengono in una sezione separata. Il test intercetta l'accesso a PackageManager e controlla che il thread non tenga il blocco del gate. `C9ExternalProfileObservationTest` conta il rilascio del terzo proxy audio allo scollegamento, a un ritorno tardivo e alla chiusura. |

### Interfaccia e menu

- **Opus N3, Astra 11.** Titolo e pillola si scambiano con una dissolvenza. La riga sorgente si apre e si chiude in altezza. FLAC e karaoke occupano un'unica posizione e il badge cambia a opacità zero. `S25LayoutTest` segue l'altezza della riga e la posizione della copertina, poi controlla ogni fotogramma dei due cambi diretti.
- **Opus N4, Astra 15.** Il carattere delle quattro etichette scende al massimo all'80% di `labelSmall`. Se serve una terza riga, Android spezza il testo originale secondo la lingua. Tolto il caso speciale della parola tedesca. `S25AirPodsTest` legge le risorse tedesche e hindi a 296 dp, al 150% e al 200%, controllando dimensione, righe e testo completo.
- **Astra 12.** Il mini player ricava nome, elenco e URI dalla stessa fonte. La voce in coda ha la precedenza. Se manca, tengo traccia dei vecchi crediti anche dopo il primo aggiornamento. `S25PlayerTest` prova due aggiornamenti vecchi, il nome nuovo coi link ancora vecchi e infine i crediti nuovi.
- **Astra 13.** Per rimuovere un brano serve anche `CatalogPlaylist.editable == true`. I due menu non offrono la rimozione se il permesso specifico è falso o manca. Prima della scrittura controllo di nuovo la pagina e l'eventuale divieto in libreria. `S25LayoutTest` copre le due posizioni del comando e `PlaylistEditsTest` toglie il permesso dopo l'apertura del menu.

### FY per Fluid Engine · titolo compatto in hindi

> Fluidify 4.0, Fluid Engine R38, Galaxy S25 a 420 dpi, tema scuro, testo al 100%. Impostare la lingua hindi. Aprire Impostazioni › App e scorrere in entrambe le direzioni fino a far passare il titolo grande nella barra e poi a farlo tornare grande. Ripetere durante l'abbinamento di Soloist. Nella cattura del 15 dicembre `b5-02-hindi-app-su.png` sul PC dell'operatore sono stati segnalati tre puntini al posto del titolo. Ci aspettiamo di leggere il titolo anche dopo l'aggancio. Verificare sia «ऐप» sia «ऐप की सेटिंग». Con `FluidCollapsingTopBar` senza `toolbar`, larghezza di 360 dp e un'attività di abbinamento pubblicata, su Robolectric entrano entrambi. Se il difetto si ripete sul Samsung, controllare nell'engine la larghezza assegnata al testo e la scelta fra titolo e attività durante il passaggio. Registrare scala del carattere, densità, posizione di scorrimento e fotogramma in cui la scritta scompare. La causa sul telefono è ancora da confermare.

### Prova sul Galaxy S25 del 16 dicembre alle 14

Usare la .e4 del PC con il certificato abituale. Per l'avvio pulito usare un profilo di prova, senza cancellare i dati di Alessio.

1. **Collegamento automatico.** A cuffie già collegate finire l'introduzione. Accettare l'avviso e il permesso. Attendere la pillola senza toccare «Collega». Riprovare a processo chiuso, dopo il riavvio e lo sblocco, a schermo spento e con una riconnessione rapida. Controllare che la pressione lunga delle cuffie resti invariata. In Dual Audio far tornare la coppia nota mentre si collega la seconda.
2. **Avviso.** Provare Annulla, Indietro e un tocco fuori. Non deve partire una sonda. Riaprire l'app, poi riprovare dalla riga Accesso Bluetooth della pagina AirPods. Con permesso già concesso, «Continua» deve bastare. Dopo un rifiuto del permesso, verificare che la richiesta non torni da sola.
3. **Riattiva.** Premere Stop dalla notifica durante il primo tentativo. Ripetere con una revoca, ridare il permesso e usare «Riattiva AirPods» anche senza scelta salvata. Dimenticare la prima coppia e collegarne un'altra. La vecchia deve restare esclusa anche se è ancora abbinata ad Android.
4. **Bluetooth.** Spegnere Bluetooth, aprire l'app, riaccenderlo e verificare la stessa coppia e le sue preferenze. Ripetere a processo ricreato. Separatamente, disabbinare in Android e controllare che la scelta venga rimossa. Se disponibili, provare cuffie AACP di modello non riconosciuto e un telefono appena aggiornato.
5. **Menu delle cuffie.** Controllare i due auricolari e la custodia, gli anelli, la carica e i fulmini con un auricolare indossato e con entrambi. Aprire e chiudere il menu, cambiare modalità, provare tedesco e hindi al 150% e al 200%. Ripetere la misura dei fotogrammi lenti.
6. **Barra del lettore.** Su Daily Mix 3 osservare la copertina mentre entra ed esce la pillola. Toccare la sorgente. Passare da FLAC a karaoke e tornare indietro. Verificare l'artista al primo Play e dopo due cambi, compresi i collegamenti. Confrontare il menu su una playlist propria modificabile e una senza permesso di modifica.
7. **Titolo hindi.** Scorrere Impostazioni › App con e senza abbinamento in corso. Confrontare il titolo compatto con la cattura indicata nella FY.

### Cosa falliva sulla base

Ho ripetuto i casi sulla base dopo il riavvio. In `air3-rosso3` sono passate 78 prove su 113, con **35 errori** in 7 min 22 s dopo 18 min 25 s di coda. Ho controllato i 1.385 file di produzione e di configurazione della copia contro Git. Le prove usano le firme disponibili in `fe279b90`.

| Casi | Risposta prima della correzione |
|---|---|
| Astra 1, 7 | Sia a interruttore spento sia a servizio assente arrivava `NONE` invece di `UNKNOWN`. Il componente risultava abilitato anche senza l'abbinamento verificato. |
| Opus N1, Astra 5 | Dopo Annulla e Indietro l'avviso non ricompariva. Con permesso già concesso la pagina non conteneva Accesso Bluetooth. |
| Opus N2, Astra 2, 8 | Dopo Stop restava un avvio invece di due e mancava Riattiva. Il blocco restava anche dopo Dimentica, revoca o uscita prima della verifica. Revocando mentre Android restituiva l'elenco vuoto, invece, al ritorno del permesso partiva un avvio invece di zero. |
| Astra 3, 4 | Un solo avvio invece di due per entrambi gli ordini e per la distruzione tardiva. Dopo l'arrivo della coppia preferita era stata salvata quella della sonda. |
| Astra 6, Opus N6 | Dopo errore e Dimentica la memoria conteneva ancora letture di INFORMATION. Alla risposta di modello sconosciuto scadeva l'attesa della chiusura immediata. |
| Astra 9, 10, Opus N8 | Dopo l'aggiornamento l'apertura dava zero avvii. Nel percorso dal servizio i comandi tornavano disponibili prima della nuova verifica. Il servizio ricreato restituiva `START_NOT_STICKY` e non registrava la revoca. Con autorizzazione scaduta mancava la promozione. |
| Opus N7, N9, Astra 14 | Nessun gestore degli errori del processo. Accesso al gestore dei componenti con il blocco del gate ancora preso. Zero chiusure del proxy invece di una. |
| Opus N3, Astra 11 | La prima prova della riga non trovava il punto di misura aggiunto nel giro 3. Ho ripetuto la prova sulla sola posizione della copertina. Il bordo passava da 141 a 117 px in un fotogramma, senza posizioni intermedie. Al passaggio diretto a FLAC apparivano entrambi i badge già al primo fotogramma. |
| Opus N4, Astra 15 | La modalità tedesca di cancellazione scendeva a 6,07 sp al 150%. Quella adattiva hindi a 7,44 sp al 200%. Il minimo atteso era 8,8 sp. |
| Astra 12, 13 | Al nuovo aggiornamento tornava «Old» al posto della riga vuota. Mancava il permesso della singola playlist nella pagina. Togliendo quel permesso dopo il tocco sul menu partiva ancora una richiesta di rimozione. |

In `air3-rosso4` ho eseguito sulla base solo la prova del movimento della copertina e quella di Indietro su Wrapped. In 1 min 26 s la prima ha mostrato il salto, la seconda è passata riproducendo sia la riga del dispatcher sia la traccia del flusso non registrato. Questo distingue l'eccezione nel test dal gestore mancante nel controller.

### File toccati nel giro 3

Nei percorsi dell’app, `…` indica `java/dev/lelonio/square`.

- `app/src/main/…/airpods` — `AirPodsRepository.kt`.
- `app/src/main/…/airpods/runtime/android` — `AirPodsAndroidRuntime.kt`, `AirPodsBootReceiver.kt`, `AirPodsComponents.kt`, `AirPodsDiscovery.kt`, `AndroidPlatform.kt`.
- `app/src/main/…/airpods/runtime/android/platform` — `AndroidOrdinaryPorts.kt`.
- `app/src/main/…/airpods/runtime/lifecycle` — `AirPodsStartGate.kt`.
- `app/src/main/…/airpods/runtime/storage` — `AirPodsRuntimeCodec.kt`, `AirPodsRuntimeData.kt`, `AirPodsRuntimeStore.kt`.
- `app/src/main/…/ui` — `MainViewModel.kt`, `SquareApp.kt`.
- `app/src/main/…/ui/airpods` — `AirPodsMainPage.kt`, `AirPodsNoiseControl.kt`, `AirPodsUiModel.kt`.
- `app/src/main/…/ui/airpods/host` — `AirPodsHost.kt`, `AirPodsHostComposition.kt`.
- `app/src/main/…/ui/player` — `PlayerScreen.kt`, `PlayerState.kt`.
- `app/src/main/…/ui/playlist` — `PlaylistEdits.kt`.
- `app/src/test/…/airpods/runtime/android` — `AirPodsAutomaticReconnectTest.kt`, `AirPodsComponentsTest.kt`, `AirPodsForegroundRestoreTest.kt`, `AirPodsOrdinaryWiringTest.kt`, `AndroidBluetoothReadinessTest.kt`.
- `app/src/test/…/airpods/runtime/media` — `C9ExternalProfileObservationTest.kt`, `C9ProfileRequestShadow.java`.
- `app/src/test/…/airpods/runtime/storage` — `AirPodsCleanupPersistenceTest.kt`.
- `app/src/test/…/ui/airpods` — `AirPodsNoiseLabelTest.kt`, `S25AirPodsTest.kt`.
- `app/src/test/…/ui/airpods/host` — `S25AccessTest.kt`.
- `app/src/test/…/ui/player` — `S25LayoutTest.kt`, `S25PlayerTest.kt`.
- `app/src/test/…/ui/playlist` — `PlaylistEditUiTest.kt`, `PlaylistEditsTest.kt`.
- `app/src/test/…/ui/wrapped` — `ReviewWrappedShareLifetimeTest.kt`.
- `app/src/testDebug/…/ui/airpods/host` — `S25DiscoveryTest.kt`.
- `docs/piano-4.0/correzioni/AIRPODS-RITOCCHI.md` — questo rapporto.

### Da dove veniva l'eccezione · Opus N7

Nel registro del giro 2 c'era solo l'inizio «Exception in thread DefaultDispatcher-worker». Ho trovato il resto nello `system-err` dell'XML di `ReviewWrappedShareLifetimeTest`. In `pressingBackWhileTheShareSheetIsOpenClosesOnlyTheSheet` l'URI del PNG era simulato senza registrarne i byte. Il decodificatore nativo di BitmapFactory, chiamato da `FluidImageSample.bounds` per la miniatura del foglio, leggeva `ShadowContentResolver.UnregisteredInputStream`. Robolectric sollevava `UnsupportedOperationException`.

Ho riprodotto il messaggio in `air3-cambio2`, con il solo caso di Indietro per Wrapped e le due classi S25 del lettore e del servizio. Nell'XML di Wrapped c'erano 2.166 caratteri di traccia. Ora la prova fornisce un nuovo flusso sul PNG a ogni lettura e verifica che la miniatura lo apra davvero. Stesso gruppo in `air3-cambio3`, nessuna riga di eccezione e nessuno dei tre XML con errori sul canale standard. Non ho modificato il decodificatore dell'engine.

A parte questo, `processScope` del controller AirPods ha un gestore degli errori. Registra il codice e il tipo di eccezione, senza messaggio, nome o indirizzo Bluetooth. `processWorkersHaveAnExceptionHandler` fa fallire un lavoro e verifica la diagnosi e la sopravvivenza degli altri lavori.

### Corse sulla VM

Java 21, `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`. Per ogni corsa ho usato gradle-slots e `bash gradlew.lf -Pkotlin.daemon.jvmargs=-Xmx4096m --max-workers=2 --no-daemon --no-watch-fs --no-build-cache --continue`. Dopo un esaurimento di memoria del compilatore condiviso ho separato le cartelle di lavoro dei processi Kotlin, mantenendo i 4 GB richiesti. Le due configurazioni finali hanno copie distinte degli stessi sorgenti per separare i prodotti di compilazione e i risultati. Nessun APK installato e nessuna pubblicazione.

- Prima di cambiare l'app ho aggiunto i nuovi casi di prova e controllato i collegamenti nel codice. Su `fe279b90` mancavano 23 condizioni su 23, poi presenti sul ramo. Il controllo del sorgente è separato dalle prove di comportamento. Per ripetere queste ultime ho usato una copia della base con i nuovi test compatibili.
- I primi due tentativi si sono fermati durante la compilazione di `engine-ui` per memoria esaurita. Le corse successive sono state interrotte dal riavvio della VM. Il registro della base conteneva già 17 errori nelle prove di collegamento, abbinamento e rilascio del proxy. Non ho contato queste corse come complete.
- Sul ramo, `air3-mirati3` ha superato 203 prove su 205. Dopo una scelta manuale la prova chiedeva subito una scelta automatica. Ora avvia la verifica manuale e controlla la coppia ammessa. Per la barra leggevo i 48 dp interni anche quando la riga era parzialmente nascosta. Ora misuro lo spazio occupato dalla riga insieme alla posizione della copertina.
- Una ricompilazione si è fermata sulla chiamata a `AnimatedVisibility` dentro un Box. Ho indicato la funzione di Compose senza il ricevitore della colonna. In `air3-cambio2`, 16 prove su 17, la seconda entrata cercava il vecchio nodo della pillola, già uscito. Ora il test legge l'albero corrente per otto fotogrammi in ciascuna direzione. In `air3-cambio3`, **17 su 17** in 1 min 22 s, compresa la miniatura di Wrapped.
- Senza Soloist, `air3-senza2` su `9cb7f19f`, 3.110 prove superate su 3.115 in 20 min 42 s. Tutte le 37 prove S25 erano verdi. I cinque errori erano in `AirPodsOrdinaryWiringTest` con Android 11 simulato. La prova fissava l'abbinamento e lasciava spento l'adattatore. Il nuovo controllo rispondeva `STALE` prima di raggiungere le operazioni audio. Ora la prova accende l'adattatore. Il controllo dell'app resta invariato.

#### Risultati sul codice `edde291e`

Ho confrontato con Git i 1.792 file di sorgenti, prove e configurazione della copia con Soloist. Ho incluso la correzione di `AirPodsOrdinaryWiringTest` prima che Gradle compilasse le prove e verificato anche la chiamata a `setState` nella classe compilata. Ho controllato gli stessi 1.792 file per la ripetizione senza Soloist. Ho verificato il valore generato di `SOLOIST_RUNTIME` nelle due configurazioni.

- Con Soloist, `air3-con1`, **3.549 su 3.549** in 24 min 7 s, dopo 17 min 53 s di coda. 473 classi, nessuna prova saltata, 539 task eseguiti. Runner 0. Manifest release e APK debug telefono e Wear riusciti con `-Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a`. Ho controllato l'integrità dei due archivi e la presenza dei manifest. Nessuna installazione.
- Senza Soloist, `air3-senza3`, 3.114 su 3.115 in 15 min 16 s. Le cinque prove dei comandi audio sono passate. L'unico errore è quello intermittente alla riga 78 di `I14RecentProjectionTest.kt`, già visto al giro 2. Il lettore può ripubblicare i recenti dell'account A prima della verifica della lista vuota. Non ho modificato la cronologia né questa prova sul ramo AirPods. La correzione del ramo Soloist è indicata sopra.
- Senza Soloist, ripetizione `air3-senza4`, **3.115 su 3.115** in 15 min 28 s, senza attesa in coda. 422 classi, nessuna prova saltata, 428 task di cui 4 eseguiti e 424 aggiornati. Runner 0. Manifest release aggiornato. È passata anche la prova dei recenti. Nessun cambiamento ai sorgenti rispetto alla corsa con Soloist.

| Modulo | Con Soloist | Senza Soloist |
|---|---:|---:|
| App | 2.911 / 2.911 | 2.911 / 2.911 |
| Wear | 204 / 204 | 204 / 204 |
| Protocollo Wear | 97 / 97 | — |
| Core | 63 / 63 | — |
| Soloist | 274 / 274 | — |
| **Totale** | **3.549 / 3.549** | **3.115 / 3.115** |

I conteggi vengono dagli XML delle due corse finali. Sono verdi tutte le 37 prove S25 in entrambe le configurazioni. Nei due registri non compare più «Exception in thread» e nell'XML della prova Wrapped non c'è più la traccia del flusso mancante. Restano alcuni avvisi Robolectric su `Surface.release` nelle prove grafiche. La VM non verifica la consegna reale dei messaggi Bluetooth a processo chiuso, i tempi di disegno sul Samsung o il titolo hindi sul dispositivo.

## Giro 4

Base `a4255852`, ramo `t3/fluidify-airpods-giro4`, Fluid Engine R38. Riferimenti per la prova del 16 dicembre e per la numerazione dei rilievi in [Esiti S25, parte A](../ESITI-16-12.md), [Opus](../revisioni/S25/GIRO3-OPUS.md) e [Astra](../revisioni/S25/GIRO3-ASTRA.md).

### Riscontri e prove

- **Immagine nella pagina AirPods.** La pagina lascia 64 dp per la barra e 16 dp per il margine. Il velo superiore Liquid arriva a 110,4 dp oltre la barra di stato. La barra campiona lo sfondo e può coprire i 30,4 dp in cui già si disegnano le cuffie. A 420 dpi sono circa 80 px. In `DeviceHeader` calcolo lo spazio coperto dalle misure pubbliche dell'engine. In `AirPodsPicture` riservo prima l'ingombro originale, poi adatto il PNG intero allo spazio libero, mantenendo le proporzioni. Solo la pagina riceve questo margine. Il menu rapido e la pillola restano come prima.
- **Avviso e permesso, Opus N2 e Astra 10.** Ho tolto la richiesta Bluetooth diretta dal gestore dei permessi multipli. Le righe di accesso della pagina e di Diagnostica aprono lo stesso avviso anche se c'è un vecchio consenso ma manca il permesso. Solo Continua può aprire la richiesta di Android. Se il permesso c'è già, Continua avvia la scoperta. Annulla, Indietro e tocco fuori usano lo stesso gestore. Il controller del processo ricorda la chiusura senza scriverla su disco. La riga permette di riprovare, il successivo avvio a freddo può ripresentare l'avviso. Resta distinto il rifiuto della finestra di Android, che non viene riaperta automaticamente. Se il risultato positivo arriva a `STARTED`, la pagina aspetta `RESUMED`, ricontrolla il permesso e cerca le cuffie anche durante l'introduzione. Non serve premere Collega.
- **Riconnessione, Astra 8.** Un solo evento rimane legato al vecchio canale fino alla sua chiusura. Una notifica duplicata non cancella la transizione già vista. Alla chiusura, anche oltre cinque secondi, il controller ricontrolla il profilo, l'abbinamento, il consenso e il permesso. La chiusura ritira l'evento. `AirPodsAutomaticReconnectTest` fa passare sei secondi sul clock simulato, verifica un unico nuovo avvio e poi un secondo errore senza altri tentativi. Ripete la chiusura con elenco audio vuoto e controlla che non parta nulla.
- **Dispositivo diverso, Astra 9.** Il ricevitore legge il dispositivo dell'evento A2DP. La scelta resta affidata al profilo effettivo, alle verifiche salvate e al servizio AACP. Un indirizzo diverso o assente non dà diritto a un tentativo. `anotherSpeakersConnectionCannotRetryAnUnverifiedPair` fa fallire la sonda di A, collega l'altoparlante B e invia anche un evento privo di dispositivo. Solo la transizione di A può riaprire la sonda. Il ricevitore dinamico non può dichiarare una nuova connessione al posto di quello del manifest.
- **Crediti del mini player, Astra 11.** In `:core` la creazione della coda e la ricostruzione delle voci in librespot aggiungono ai crediti l'identificativo del brano. `PlayerState` privilegia sempre la voce corrente e scarta i metadati associati a un altro brano. Per le sorgenti senza identificativo, un titolo cambiato e coincidente con quello in coda consente di riconoscere lo stesso artista. Se mancano sia l'identificativo sia un titolo che distingua i brani, non riuso i vecchi crediti sulla sola base del nome. `S25PlayerTest` prova i due titoli diversi e il caso con titolo, nome e link identici, una seconda voce vuota e un aggiornamento tardivo del primo brano.
- **Etichette, Opus N5.** Il selettore conserva il minimo dell'80% e le tre righe. Se il testo continua oltre la terza, mostra i puntini. In `S25AirPodsTest` la prova tedesca a 180 dp e carattere al 200% legge i puntini sulla terza riga e il nome completo sul comando accessibile. Restano le prove a 296 dp in italiano, tedesco e hindi.
- **Letture concorrenti, Opus N7 e Astra 12.** Nella base le chiamate `any`, `single` e `filter` di `AirPodsRepositoryTest` iteravano ancora su una lista sincronizzata alla quale l'osservatore poteva aggiungere eventi. Ho usato `CopyOnWriteArrayList` per questi brevi elenchi di prova, compresi quelli del trasferimento audio. Ogni iteratore vede una copia stabile. La prova della generazione ritirata verifica sia l'assenza di eventi vecchi sia l'unico campione di quella nuova. Nessun cambiamento nel repository di produzione.

### Riavvio e ritorno alla build precedente

La pillola resta legata alla sessione. Per una coppia già verificata sulla stessa versione di Android può comparire all'aggancio del servizio, prima di ricevere le percentuali. In memoria persistente resta solo l'ultima carica della custodia, con indicazione di dato vecchio. Anticipare la pillola con quel solo dato potrebbe mostrare una coppia ormai scollegata, fermata o sostituita. Per questo ho lasciato invariato il breve intervallo segnalato sull'S25.

**Opus N6.** Il giro 4 legge e scrive lo schema 5 come il giro 3. La `.e4` del giro 2 (`e9604857`) legge solo gli schemi da 1 a 4. Per tornare al giro 2 usare preferibilmente un profilo di prova pulito. Per riusare lo stesso profilo occorre cancellare i dati della sola `.e4` o disinstallarla e reinstallarla, perdendo anche accessi, abbinamenti dell'app e impostazioni. Non ho eseguito queste operazioni.

### Confini e verifica sul telefono

Nessuna riga modificata in `SquareApp.kt`. La chiamata automatica alla riga 584 rimane condizionata alla fine dell'introduzione. Il recupero del permesso avviene nella pagina che l'ha richiesto. Invariati `PlaybackService.kt`, `soloist/`, `engine/`, manifest di distribuzione, Pathfinder e icona.

Sull'S25 restano da confrontare il bordo del velo reale e il ritardo dopo il riavvio. Con un profilo di prova nuovo aprire AirPods dall'introduzione e toccare Accesso Bluetooth. Controllare l'ordine avviso, Continua, finestra Android, Consenti, collegamento automatico. In una seconda prova annullare, lasciare e riaprire l'app, quindi riprovare dalla riga. A cuffie collegate controllare le due sommità, il coperchio e gli anelli. Ricollegare rapidamente le cuffie a schermo spento e provare anche con un altro dispositivo audio. Le prove sulla VM simulano la consegna Bluetooth e non misurano il disegno della GPU Samsung.

### Verifiche sulla VM

Tutte le corse passano per `gradle-slots` con Java 21, `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"` e `bash gradlew.lf -Pkotlin.daemon.jvmargs=-Xmx4096m --max-workers=2 --no-daemon --no-watch-fs --no-build-cache --continue`.

- **Prima delle modifiche funzionali.** Con i nuovi test e due etichette di misura sulle immagini, gli XML di `air4-base` contengono 115 prove e 9 errori. Un solo avvio invece di due dopo la chiusura lenta, due invece di uno con l'altoparlante, immagini dentro il velo, testo senza puntini, avviso di nuovo visibile dopo Annulla e Indietro, richiesta diretta con vecchia accettazione, attesa scaduta durante l'introduzione e crediti vuoti per il secondo brano. Il terminale si è chiuso con codice 143 mentre il processo Gradle finiva di scrivere i risultati. Non c'è la riga finale del runner per questa prova preliminare.
- **Dopo le correzioni.** `air4-mirati` su `69f9039b` ha superato **146 prove su 146** in 4 min 8 s, dopo 49 s di coda, runner 0. In particolare `S25AccessTest` usa il vero host dell'introduzione e il registro dei risultati di Android simulato. Controlla che l'avviso preceda l'unica richiesta, il ritorno da `STARTED`, due rientri dopo il rifiuto, la riga per riprovare, il permesso già presente e la ricreazione del controller con le stesse preferenze.
- **Misura dell'immagine.** `wholePicturesFitBelowTheTitleAndAboveTheRingsOnS25` monta la pagina AirPods Pro 3 con letture 97%, 98% e 99%, 1080 × 2340 px, 420 dpi, scala del carattere 1,0. Simulo 95 px di barra di stato per riprodurre il limite di 384,8 px indicato nella prova. Il test confronta i rettangoli interi con i limiti visibili della pagina, la fine del velo e i tre anelli. Prima della modifica le immagini partivano da y=316 e y=305. Nelle catture native Robolectric i primi pixel chiari degli auricolari e della custodia passano rispettivamente da y=320 e y=310 a y=399 e y=389. Le differenze fra le due catture sono tutte comprese fra y=309 e y=651. Gli anelli iniziano ancora a y=698. La misura verifica la geometria rispetto al velo, la VM non riproduce direttamente il taglio del compositore Samsung.
- **Codice delle due corse complete.** `552120a5` aggiunge la prova del ricevitore dinamico in primo piano e pulisce due chiamate Kotlin. Ho incluso i tre file aggiornati nella copia senza Soloist mentre Gradle calcolava il grafo dei task, prima della compilazione. Ho confrontato le due cartelle di lavoro, escluso questo rapporto, su 4.191 file del progetto e 5.901 file di R38. Output e directory dei compilatori Kotlin sono separati.

#### Risultati delle due corse complete

| Modulo | Con Soloist | Senza Soloist |
|---|---:|---:|
| App | 2.954 / 2.954 | 2.954 / 2.954 |
| Wear | 204 / 204 | 204 / 204 |
| Protocollo Wear | 97 / 97 | — |
| Core | 63 / 63 | — |
| Soloist | 281 / 281 | — |
| **Totale** | **3.599 / 3.599** | **3.158 / 3.158** |

- **Con Soloist**, `air4-con` con `-Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a`. Runner 0 in 30 min 29 s, coda 6 min 17 s, 475 classi e 539 task, di cui 250 eseguiti. Controllo dei componenti del manifest release riuscito. Entrambi gli APK debug superano la verifica di integrità ZIP e contengono il manifest. Il core è compilato per entrambe le architetture richieste. Wear le include entrambe, il filtro ABI esistente del telefono conserva `libsquarecore.so` solo per `arm64-v8a`. Nessun APK installato o pubblicato.
- **Senza Soloist**, `air4-senza`. Runner 0 in 28 min 57 s, coda 3 min 50 s, 424 classi e 428 task eseguiti. Controllo dei componenti del manifest release riuscito.
- Ho verificato `SOLOIST_RUNTIME` nei due `BuildConfig` generati. Gli XML danno zero fallimenti, errori e prove saltate. Le prove App e Wear coincidono per classe e nome nelle due corse, inclusa `visibleReceiverRejectsAnotherDevicesEventBeforeTheFirstProbe`. Tutte le 44 prove S25 passano in entrambe le configurazioni. La cattura della pagina ha lo stesso SHA-256 nelle due corse complete e in quella mirata.

## Giro 5

Base `5c8310ab` sul ramo `t3/fluidify-airpods-giro5`, Fluid Engine R38. Le revisioni di [Astra](https://github.com/Casual76/Fluidify/blob/b995243d/docs/piano-4.0/revisioni/S25/GIRO4-ASTRA.md) e [Opus](https://github.com/Casual76/Fluidify/blob/b995243d/docs/piano-4.0/revisioni/S25/GIRO4-OPUS.md) sono sul ramo di coordinamento, successive al merge di prova.

### Prove sulla base

Il commit `4acb297b` cambia solo le prove. Nella corsa `air5-base` sulle classi `AirPodsAutomaticReconnectTest`, `S25PlayerTest` e `S25AccessTest` il runner ha restituito 1. Gli XML contengono **54 prove superate e 8 fallite su 62**. Nessun errore di compilazione e nessuna prova saltata.

| Rilievo | Prova | Risultato prima della modifica |
|---|---|---|
| Astra 11 | `bothReceiversDeliveringTheFirstConnectionCannotRetryTheProbe` e `manifestCopyAfterAFastFailureCannotRetryTheSameConnection` | Due avvii del servizio per una sola transizione. Succede sia con chiusura dopo 30 secondi simulati sia con chiusura prima della consegna al manifest. |
| Astra 12 | `notificationPermissionResultKeepsTheNewLinkUntilTheOldChannelCloses` | Un avvio invece di due. Il risultato di un altro permesso cancellava la nuova connessione già osservata. |
| Astra 13 | `newTitleAloneCannotLinkToADifferentArtistWithTheSameName` | Con il titolo del secondo brano, «Alex» conservava `artist:one` sia nel link principale sia nell’elenco degli artisti. |
| Opus 10 | `noCompatibleBondLeavesTheWarningToTheAccessRow`, `unreadableBondsLeaveTheWarningToTheAccessRow`, `warningThenSinglePermissionRequestAndAutomaticProbe` e `denialSurvivesRecompositionAndResume` | Compose trovava già l’avviso prima del tocco sulla riga, anche senza una coppia compatibile, con abbinamenti illeggibili o senza il permesso Bluetooth. |

### Correzioni e limiti

- **Astra 11.** `ConnectionLifetimes` ricorda per ciascuna connessione se un evento A2DP ha già avviato il servizio. Il controllo e l’ammissione avvengono sotto lo stesso blocco. La seconda consegna non prenota un tentativo alla chiusura del canale, anche se il primo tentativo è già fallito. Una disconnessione osservata dal profilo ritira la connessione. Se le letture del profilo risultano sempre connesse, il ricevitore privilegiato può distinguere il nuovo ciclo con `DISCONNECTED` o `CONNECTING` dello stesso dispositivo. Non ci sono scadenze. Due prove precedenti ora specificano lo stato di provenienza della riconnessione. Una notifica senza transizione può far controllare lo stato iniziale, ma da sola non autorizza un altro tentativo.
- **Astra 12.** Con Bluetooth ancora consentito, `permissionsChanged()` conserva l’evento del proprietario valido e quello già passato al servizio in chiusura. Annulla ancora le richieste legate all’apertura precedente. Alla ripartenza si ricontrollano consenso, abbinamento e profilo. La prova della revoca Bluetooth verifica il blocco anche dopo il ripristino del permesso.
- **Astra 13.** Per i metadati senza identificativo un titolo distinto che coincide con quello in coda conferma il nome visualizzato. I link ancora presenti nei crediti precedenti restano esclusi. La prova con gli omonimi ripete due volte l’aggiornamento parziale, poi riceve `artist:two` e un aggiornamento tardivo del primo brano. Restano prioritari i crediti in coda e quelli con l’identificativo del brano corrente, anche quando due brani condividono lo stesso artista.
- **Opus 10.** Al primo ingresso dopo l’introduzione, senza consenso già registrato, l’avviso automatico richiede un abbinamento attuale con servizio AACP oppure una coppia verificata e ancora abbinata. La lettura avviene fuori dal thread dell’interfaccia ed esclude le coppie dimenticate o in attesa di rimozione. Il nome Bluetooth da solo non basta. Senza permesso, con Bluetooth spento o con abbinamenti illeggibili l’app resta silenziosa. Chiedere il permesso per stabilire se mostrare l’avviso disturberebbe proprio chi non usa queste cuffie. La riga «Accesso Bluetooth» permette sempre di aprirlo, anche con consenso e permesso già presenti. Solo Continua può chiedere ad Android il permesso mancante.

Le prove della VM simulano Bluetooth e il ciclo di vita di Android. I riscontri sul telefono riportati qui sotto riguardano il merge del giro 4. Nessuna modifica a `SquareApp.kt`, Soloist, codice nativo, engine, manifest di distribuzione, Pathfinder o icona.

### Ritorno della coppia preferita durante una verifica

L’orchestratore ha segnalato un errore intermittente di `S25DiscoveryTest.verifiedPairReturningDuringProbeRetainsPriority` sul merge `5c8310ab` con Soloist. Ho visto la stessa attesa scaduta nella corsa mirata senza Soloist. Nella ripetizione ordinaria la prova è passata. Il messaggio `stage=CLOSED` proviene dal controller ausiliario di `HostProtocolFixture.await`. Per distinguere un ritardo da un arresto effettivo ho controllato la decisione del controller che stava verificando la coppia.

**Riproduzione controllata.** Il commit `425734f4` aggiunge `preferredPairWaitsForTheLastReadToReturnAfterServiceDestruction`. Dopo i due pacchetti di verifica, una barriera fa entrare il lettore nella terza lettura prima che il profilo segnali il ritorno della coppia preferita. Un’altra trattiene la lettura dopo la chiusura del socket. Il servizio viene distrutto quando il lettore è ancora impegnato. In `air5-lettura-base` fallisce l’unica prova con `Unexpected stop: START_FAILED`. Il controller aveva già scritto un blocco persistente. Allungare l’attesa non avrebbe consentito la ripartenza.

**Correzione in `0d972305`.** La chiusura del socket interrompe la lettura, ma il thread che sta leggendo può uscire dopo il ritorno di `close()`. Il controller interpretava quella breve occupazione come un errore di chiusura. Ora il trasporto notifica il rilascio effettivo dopo l’ultima operazione in corso. Il controller revoca subito il vecchio canale e conserva la richiesta fino al rilascio del trasporto e alla distruzione del servizio. Riconsidera la richiesta fuori dal blocco del trasporto, senza interrogazioni periodiche. Un errore reale di chiusura conserva il trattamento precedente.

La prova originaria mantiene il suo limite di quattro secondi. Le due prove con barriera impongono entrambi gli ordini di completamento. Durante l’attesa arriva anche il risultato di un permesso con Bluetooth ancora autorizzato. Si verificano l’assenza di un avvio prematuro, il ritorno della coppia preferita e la stessa generazione del consenso.

### Verifiche sulla VM

Tutte le corse sono passate per `gradle-slots` con Java 21, `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"` e `bash gradlew.lf -Pkotlin.daemon.jvmargs=-Xmx4096m --max-workers=2 --no-daemon --no-watch-fs --no-build-cache --continue`.

- Su `b6424776`, `air5-mirati` ha superato **137 prove su 139**. Sono scadute l’attesa di Compose alla ricreazione del controller e quella del ritorno della coppia preferita. In `fb2b4515` la prova dell’avviso lascia eseguire il lavoro sul thread dell’interfaccia durante l’attesa, mantenendo il limite di cinque secondi. `air5-riprova` ha superato **74 prove su 74**, compresa la prova intermittente prima di forzare l’ordine dei thread.
- Dopo la riproduzione controllata ho interrotto tramite la coda la prima corsa senza Soloist sul codice precedente (`air5-senza`, uscita 143). L’ho sostituita con una corsa completa sul codice aggiornato.
- Su `0d972305`, `air5-chiusura` ha superato **117 prove su 117** in nove classi, runner 0 in 5 min 20 s. Oltre alle regressioni comprende le prove di arresto, di esclusione fra proprietari, di chiusura differita e di protocollo.
- Per le due configurazioni finali ho confrontato byte per byte i 10.096 file copiati, inclusi i 5.901 file di R38, il wrapper LF e la configurazione locale. Le cartelle di compilazione, i risultati e i processi Kotlin sono separati. Su quel codice la prima corsa completa con Soloist ha superato **3.624 prove su 3.625**, quella senza Soloist **3.179 su 3.182**. Le tre prove della coppia preferita sono passate in entrambe. In `AirPodsGlassScreenshots` Espresso ha esaurito i 60 secondi al primo tentativo, rispettivamente in `pageGateOffDark` e `pageSetup`. Senza Soloist sono fallite anche `backSurvivesResumeEvenWithGrantUntilManualRequest` e `PlaybackServiceReviewTest.failedTrialReclaimsAnActivationSeenBeforeTheCleanup` (zero recuperi invece di uno). Ho ritirato dalla coda una ripetizione sul vecchio codice dopo la segnalazione del telefono.

### Prova dell’S25 del 16 dicembre e ripartenza automatica

**Riscontro dell’operatore, 16:55–17:09, build `5c8310ab`.** Si vedono le cime degli auricolari e il coperchio della custodia, con gli anelli al loro posto. Con Bluetooth revocato, Accesso Bluetooth apre l’avviso prima della finestra di Android. Annulla lo chiude, il rientro nella pagina non lo riapre e la riga permette di riprovare. Con consenso precedente e permesso revocato non è comparso all’avvio a freddo. Dopo l’aggiornamento sul posto e dopo Continua e Consenti, però, serviva ancora Riattiva AirPods. Toccando Riattiva tornavano subito il controllo del rumore, la batteria e la pillola.

**Dove rimaneva il blocco.** `AirPodsStartGate.reconcile` trasformava una voce Android `REASON_USER_REQUESTED` in `USER_REQUESTED_EXIT`, anche se l’uscita riguardava l’intero processo. Quando mancava il permesso, `refresh` registrava `REVOKED`. Entrambi i percorsi scrivevano `start.suppressUntilExplicitResume` e `start.suppressReason` nello stato persistente `airpods_runtime_v1`, chiave `runtime_v1`. Il successivo controllo del profilo si fermava prima della selezione. Il registro della prova sul telefono non permette di stabilire quale valore fosse presente nei due momenti.

**Prima della correzione.** Il commit `3a4ce6c1` aggiunge solo le prove. In `air5-s25-base` erano rosse **4 prove su 5**. Dopo `MY_PACKAGE_REPLACED` la coppia attesa era assente, alla prima apertura dopo il force-stop il servizio non partiva, al ripristino del permesso si contava un solo avvio invece di due e dalla pagina scadeva l’attesa dopo Consenti. Lo Stop esplicito, invece, sopravviveva correttamente a tutti e tre gli eventi.

**Correzione in `1bbfe708`.** Il controllo ordinario registra ancora le uscite del processo nel registro limitato, senza interpretarle come una scelta sulle cuffie. Alla prima apertura, alla sostituzione del pacchetto e alla scoperta successiva a Consenti, il controller ricontrolla il permesso. Se c’è un consenso precedente recupera le sospensioni per revoca o uscita del processo, comprese quelle scritte dalla versione precedente. Un blocco per errore di chiusura può essere recuperato in un processo nuovo, quando il vecchio proprietario non esiste più. Nessun ripristino automatico per Stop, Disabilita o Dimentica. La revoca chiude immediatamente il canale e invalida le richieste precedenti. Il ripristino conserva la generazione del consenso e richiede di nuovo abbinamento e profilo connesso. L’app non tenta di riavviare un pacchetto mentre Android lo tiene fermo.

**Registro.** Con il tag `AirPods` si vedono `Control stopped reason=REVOKED` oppure `Control stopped reason=USER_STOP` al salvataggio del blocco. `Control access restored reason=REVOKED` indica il recupero del consenso esistente. `Control started reason=APP_OPEN`, per esempio, segnala l’ammissione del servizio all’apertura dell’app. La verifica della cuffia e l’arrivo della batteria sono successivi. Le righe contengono solo codici definiti dall’app, senza nomi, indirizzi, dati del processo o pacchetti Bluetooth.

**Dopo la correzione.** `air5-s25-corretti` ha superato **182 prove su 182** in 13 classi, runner 0 in 5 min 46 s. La prova della pagina parte da una coppia verificata, consenso precedente e permesso revocato. Tocca Accesso Bluetooth e Continua, concede il permesso e controlla che il servizio parta senza Riattiva. Restano distinti i permessi diagnostici e le azioni esplicite dell’utente. Sul telefono va ripetuto il percorso con il nuovo codice, controllando anche il ritorno della pillola.

### Prime corse complete dopo la prova sul telefono

Le due configurazioni usano `1bbfe708`. Il confronto dei 10.096 file dopo le modifiche per l’S25 trova una sola differenza, questo rapporto. Ho conservato separatamente gli XML precedenti e contato i casi dei nuovi XML per classe e nome.

- **Con Soloist** (`air5-con-s25`). **3.630 prove su 3.630**. Runner 0 in 22 min 47 s, dopo 5 min 23 s di coda. 539 task, 13 eseguiti. Con `-Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a` sono riusciti gli assemblaggi debug di app e Wear, il controllo dei componenti del manifest release e i test dei cinque moduli. Verificati l’integrità ZIP e il manifest di entrambi gli APK. Il core è compilato per entrambe le architetture. Wear le include entrambe, il filtro del telefono conserva solo arm64. Nessun APK installato o pubblicato dalla VM.
- **Senza Soloist** (`air5-senza-s25`). **3.185 prove su 3.187**. Le 51 prove S25 passano in entrambe le configurazioni. In `SharedGlassWriterTest.aChoiceByHandEndsTheOldGlassMoveBeforeItsWrite` la lista conteneva già la scrittura dopo la scelta manuale. Ho lasciato invariato il codice del vetro. In `AirPodsHostProtocolUiTest.realWriteFailureWithdrawsIntentAndClosesControlsWithoutEcho` l’host mostrava ancora 37 invece del valore ricevuto di 40.

**Sincronizzazione della prova di scrittura fallita.** Lo stesso caso è documentato nella [verifica R36.1](../engine/R36.1.md). Il repository pubblica `SEND_FAILED` prima di chiudere la sessione. La prova aggiorna manualmente l’host e poteva leggerlo fra le due pubblicazioni. In `126afed7` ho modificato solo la prova. Entro gli stessi quattro secondi aspetta anche lo stato `CLOSED` e la fine della sessione attiva prima di aggiornare l’host. Restano tutte le verifiche sul valore di 40, sul singolo tentativo fallito, sulla scomparsa del cursore e sull’assenza di altre scritture.

### Risultati finali del giro 5

Le due corse complete su `126afed7` hanno eseguito tutti i task di test richiesti. Il commit successivo aggiunge soltanto questo rapporto. Ho ricontrollato i file modificati nelle due cartelle di lavoro e i valori di `SOLOIST_RUNTIME` nei rispettivi `BuildConfig`.

| Modulo | Con Soloist | Senza Soloist |
|---|---:|---:|
| App | 2.983 / 2.983 | 2.983 / 2.983 |
| Wear | 204 / 204 | 204 / 204 |
| Protocollo Wear | 97 / 97 | — |
| Core | 63 / 63 | — |
| Soloist | 283 / 283 | — |
| **Totale** | **3.630 / 3.630** | **3.187 / 3.187** |

- **Con Soloist**, `air5-con-verifica`. Runner 0 in 18 min 39 s, coda 22 min 3 s. 539 task, 12 eseguiti. Gradle ha trovato aggiornati i due APK debug e il controllo del manifest release. Ho ricontrollato l’integrità degli APK e le librerie per le due architetture.
- **Senza Soloist**, `air5-senza-verifica`. Runner 0 in 15 min 11 s, coda 35 min 52 s. 428 task, 5 eseguiti. Controllo del manifest release aggiornato.
- Gli XML di entrambe le corse sono successivi all’avvio dei rispettivi lotti. Nessun fallimento, errore o caso saltato. Le prove App e Wear coincidono per classe e nome. In entrambe passano tutte le 51 prove S25, la scrittura fallita, il ritorno della coppia preferita in tutti e tre gli ordini e le prove precedentemente fallite del vetro e della ripresa locale.

## Giro 6

Base `ea864d48` sul ramo `t3/fluidify-airpods-giro6`, Fluid Engine R38. Rilievi di [Opus](https://github.com/Casual76/Fluidify/blob/6327f5f5/docs/piano-4.0/revisioni/S25/GIRO5-AIRPODS-OPUS.md) e [Astra](https://github.com/Casual76/Fluidify/blob/6327f5f5/docs/piano-4.0/revisioni/S25/GIRO5-AIRPODS-ASTRA.md).

### Volontà dell’utente e lettura dei dati esistenti

La chiave privata `airpods_runtime_v1/runtime_v1` resta la stessa. Il formato 6 di `AirPodsRuntimeCodec` salva separatamente `start.userStop` e `start.interruption`. Stop, Disabilita e Dimentica in Fluidify impostano il primo campo. Una revoca, un errore di chiusura o un’uscita di processo possono modificare soltanto il secondo. Possono coesistere. La pagina mostra «Arrestato» per la scelta dell’utente. Il servizio verifica entrambi i campi e la generazione del consenso. Al primo ingresso utile con permesso e consenso validi può ritirare l’interruzione. Deve comunque attendere il rilascio del trasporto, il termine delle operazioni multimediali e la distruzione del servizio precedente.

I formati da 1 a 5 vengono interpretati alla lettura e riscritti nel formato 6 alla successiva modifica. `USER_STOP`, `DISABLED` e `UNPAIRED` restano volontari. Si conservano gli indirizzi esclusi dal Dimentica di Fluidify. `REVOKED`, `UNCLEAN_PROCESS`, `START_FAILED` e **`USER_REQUESTED_EXIT` sono recuperabili**. Quest’ultimo valore nei vecchi dati è ambiguo. Per la decisione di Alessio si recupera anche il raro Stop autentico che il giro 4 aveva già sovrascritto con quel codice. Non esiste un dato con cui riconoscerlo. Per le esclusioni già scritte come Dimentica manca anche l’origine della rimozione. Conservarle protegge le scelte già fatte in Fluidify.

### Rilievi e prove

Le prove usano Android simulato, il controller e il protocollo di produzione. Le nuove prove della base sono in `a4f92cd1`. I nomi senza classe appartengono ad `AirPodsAutomaticReconnectTest`.

| Rilievo | Comportamento e prova |
|---|---|
| Opus 1, Astra 2 | Il ricevitore A2DP resta iscritto durante la revoca. Un aggiornamento può riparare l’iscrizione preesistente. Ogni consegna simulata consulta davvero lo stato del componente. `androidSettingsGrantWakesAColdReceiverWithNoAppOpening`, `liveReceiverRestoresPermissionBeforeAdmission`, `updateRepairsReceiverDisabledByEarlierRevocationWithoutReadingBluetooth`. |
| Opus 2 | Solo la perdita confermata dell’abbinamento Android ritira la selezione. Conserviamo verifica e preferenze per riconoscere la coppia al ritorno, anche prima che Android aggiorni i servizi Bluetooth. Nessuna esclusione o richiesta di eliminare l’associazione. `androidRebondRestartsEvenWithoutCachedUuids`, `forgetThenResumeNeverChoosesTheForgottenAddress`. |
| Opus 3, Astra 5 | Uscita e scadenza concludono la verifica. Il primo tentativo di controllo della stessa connessione resta disponibile. `leavingPairVerificationNeverStopsTheNextLink`, `S25DiscoveryTest.manualExpiryIsNotStop` e `manualVerificationPromotesTheSameAudioConnectionOnce`. |
| Opus 4, Astra 1 | La scelta rimane leggibile anche dopo un errore. `stopSurvivesTechnicalFailureOnDisk`, `stopAndDisableSurviveRebondAndVerification` e `AirPodsCleanupPersistenceTest.oldStopsAndRecoverableInterruptionsAreIndependentAfterUpgrade`. |
| Opus 5, Astra 8 | L’host serializza gli aggiornamenti e rilegge i dati cambiati durante le operazioni sospese. `AirPodsHostSnapshotTest.changingConsentDuringTheLastReadRetriesWithoutAnotherEvent` e `AirPodsHostProtocolTest.refreshSuspendedOnAssociationsCannotPublishAnExpiredValue`. |
| Opus 6 | Cambiare opzioni conserva la riconnessione già osservata. `configurePreservesTheNewLinkAcrossEof`. |
| Astra 3 | Il servizio registra la prenotazione prima di accodare il lavoro. Aggancio, Stop e distruzione riguardano quella prenotazione. La chiusura usa `stopSelfResult(startId)`. `serviceOwnsItsGenerationBeforeTheAttachWorkerRuns`, `receiptOfStopBeforeAttachFencesTheQueuedWorker` e `staleStopAndFinishCannotRetireTheNewStart`. |
| Astra 4 | La richiesta resta in attesa anche oltre dieci secondi fino alla conferma effettiva di `onDestroy()`. `S25DiscoveryTest.delayedReaderDoesNotReplaceDestructionAfterTenSeconds`. |
| Astra 6 | Ogni ingresso che avvia il controllo consuma la stessa connessione. `lateConnectingWorkerAlreadyConsumedTheManifestConnection` e `openingBeforeManifestConsumesTheSameLinkEvenAfterFastEof`. |
| Astra 7 | Alla disconnessione della coppia selezionata il ricevitore rivaluta il profilo e passa all’unica altra coppia verificata, anche a schermo spento. `disconnectHandsOverToTheOnlyOtherVerifiedPairInBackground`. |
| Astra 9 | L’host legge profilo e associazioni su IO dopo il consenso. Prima, la proposta automatica verifica solo la compatibilità degli abbinamenti leggibili. `AirPodsHostSnapshotTest.noProfileBeforeConsentAndProfileRequestedOutsideMain`. |
| Astra 10 | I crediti condivisi mantengono i link validi di B e X. I dati identificati del brano completano una voce parziale. `S25PlayerTest.sharedGuestDoesNotEraseTheNewLeadOrTheGuest`, `currentIdentifiedMetadataCompletesANameOnlyQueueEntry` e `consecutiveTracksByTheSameArtistKeepTheLinkWhenTheNewCreditsArrive`, di nuovo anche senza identificativo. |
| Opus, chiusura lenta | Una chiusura riuscita in oltre due secondi registra `CLEANUP_SLOW`. Un vero errore richiede di concludere la pulizia prima della ripresa, anche nello stesso processo. `S25DiscoveryTest.expiryWithSuccessfulSlowCloseNeverSavesAStop` e `confirmedCleanupRecoversStartFailureInTheSameProcess`. |
| Opus, avviso | Con Bluetooth spento la decisione resta aperta fino a una lettura attendibile. `S25AccessTest.bluetoothOffLeavesTheDecisionOpenUntilTheNextResume`. |
| Opus, diagnostica | Osservare un’uscita durante un controllo ordinario non la riconosce come autorizzata per la diagnostica. `AirPodsQualificationGateTest.platformCheckCannotConsumeExitBeforeDiagnosticAdmission`. |
| Stop volontario a verifica in corso | Riattiva riapre la scoperta anche con selezione ancora priva di verifica. La verifica manuale da sola lascia intatto lo Stop. `explicitResumeRemainsAvailableAfterStoppingAnUnverifiedSelection`. |

### Cause delle due prove intermittenti

**Scadenza dopo aggiornamento, riga 138.** Ho confrontato le stesse condizioni alla scadenza con la classe `S25DiscoveryTest`. La prova originaria osservava la scomparsa dell’ammissione, che può precedere la fine della pulizia. Ora attende la decisione sotto lo stesso blocco del controller e controlla sia la scelta sia la causa tecnica. La prova della lettura trattiene la seconda lettura dopo `close()`. Quella della chiusura lenta fa avanzare di tre secondi l’orologio di Android durante la chiusura riuscita. Non occorre caricare la VM per riprodurre i due casi.

| Caso | Prima di `0d972305`, codice `425734f4` | Giro 5, `ea864d48` | Giro 6 |
|---|---|---|---|
| `missingEvidenceAfterUpdateExpiresWithoutForgetting`, ordine libero | Passa | Passa | Passa |
| `expiryWaitsForReaderWithoutBlockingConsent`, lettore trattenuto | `START_FAILED` | Passa | Passa |
| `expiryWithSuccessfulSlowCloseNeverSavesAStop`, chiusura lenta | Non eseguita | `START_FAILED` | Passa |

La gara chiusa in `0d972305` può quindi spiegare anche il fallimento alla riga 138 sui rami derivati dal giro 4. Il giro 5 aveva inoltre una seconda causa riproducibile, la soglia dei due secondi, rimossa qui. La sola asserzione storica non contiene né durata né ordine di uscita del lettore, quindi non consente di attribuire con certezza quel singolo episodio. Il caso dei dieci secondi è diverso ancora. Si perdeva una richiesta trattenuta se il lettore finiva dopo la scadenza e il servizio era ancora in attesa di distruzione. Ora la prova aspetta il rilascio effettivo della prenotazione prima di verificare che manchi ancora la conferma del servizio.

**Scrittura fallita, correzione della spiegazione di `126afed7`.** Il repository pubblica insieme `SEND_FAILED` e `FAILED`. Il valore effettivo torna subito al 40 ricevuto. Aspettare `CLOSED` nascondeva un aggiornamento obsoleto della pagina. Con la lettura delle associazioni sospesa ho riprodotto il 37 sul vecchio host. Bloccando anche il rilascio dopo il fallimento della scrittura ho registrato le pubblicazioni **37, poi 40**. Il nuovo host pubblica solo 40 in quella fase. `AirPodsHostProtocolUiTest.realWriteFailureWithdrawsIntentAndClosesControlsWithoutEcho` controlla di nuovo il 40 durante `SUBSCRIBED`, prima di consentire la chiusura, poi controlla la fine della sessione, la scomparsa del cursore e l’assenza di altri invii.

### Corse sulla VM

Tutto tramite `gradle-slots`, Java 21, `JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"` e `bash gradlew.lf -Pkotlin.daemon.jvmargs=-Xmx4096m --max-workers=2 --no-daemon --no-watch-fs --no-build-cache --continue`. Le richieste iniziali `air6-base` e `air6-mirati` sono terminate con 143 in coda, prima di eseguire Gradle. Ho atteso la conclusione delle corse sostitutive.

| Lotto | Codice e risultato |
|---|---|
| `air6-base2` | `a4f92cd1`, solo prove sulla base del giro 5. **112 su 142**, 30 fallimenti in nove classi eseguite. Si osservano due avvii per una sola connessione, zero ripartenze dopo il permesso esterno, `START_FAILED` al posto di `USER_STOP`, una promozione mancata e 37 invece di 40. |
| `air6-mirati2` | `4cb2b3a3` con Soloist. **321 su 324** in 28 classi. Passano tutte le 30 regressioni. Tre casi di `AirPodsStopMainGateRegressionTest` si aspettavano ancora che il thread principale si fermasse nel controllo di tracking durante la lettura della pagina. |
| `air6-earlier` | Codice di produzione `425734f4` con le barriere del giro 6. **1 su 3**. Passa la scadenza libera, falliscono la lettura trattenuta e l’osservazione delle pubblicazioni dopo scrittura fallita. |
| `air6-mirati3` | `a0ac4585` con Soloist. **94 su 95**. Con `ce363a42` la pagina deve interrogare le associazioni fuori dal main. La prova crea in parallelo la contesa sul main tramite lo stesso controllo reale, conservando i controlli su proprietario del blocco, stallo e chiusura. Tutti e tre gli ordini passano. Fallisce la nuova prova di Riattiva dopo Stop a verifica in corso, corretta in `ac9b2323`. |

### Corse complete sul commit finale del codice

`ac9b2323` in entrambe le configurazioni. Il commit successivo aggiunge soltanto questa sezione. Prima delle corse ho confrontato il contenuto dei 10.096 file copiati per la seconda configurazione, inclusi R38 e il wrapper LF. Le due cartelle hanno risultati separati. Ho verificato anche i due valori di `SOLOIST_RUNTIME` nei rispettivi `BuildConfig`.

| Modulo | Con Soloist | Senza Soloist |
|---|---:|---:|
| App | 3.012 / 3.012 | 3.012 / 3.012 |
| Wear | 204 / 204 | 204 / 204 |
| Protocollo Wear | 97 / 97 | — |
| Core | 63 / 63 | — |
| Soloist | 283 / 283 | — |
| **Totale** | **3.659 / 3.659** | **3.216 / 3.216** |

- **`air6-con`**, runner 0 in 25 min 16 s, coda 6 min 27 s. Con `-Pfluidify.soloist=true -Pfluidify.coreAbis=arm64-v8a,armeabi-v7a` sono riusciti `:app:assembleDebug`, `:wear:assembleDebug`, `:app:checkReleaseManifestComponents`, `:wear-protocol:test`, `:soloist:testDebugUnitTest`, `:core:testDebugUnitTest`, `:wear:testDebugUnitTest` e `:app:testDebugUnitTest`. 539 task, 234 eseguiti. Verificati integrità ZIP, presenza del manifest e librerie dei due APK. `libsquarecore.so` è presente per entrambe le architetture in Wear e per arm64 nel telefono.
- **`air6-senza`**, runner 0 in 18 min 49 s, coda 13 min 11 s. Sono riusciti `:app:checkReleaseManifestComponents`, `:app:testDebugUnitTest` e `:wear:testDebugUnitTest`. 428 task, 125 eseguiti.
- Ho contato i singoli casi negli XML prodotti dopo l’avvio di ciascun lotto. Le classi e i nomi delle prove App e Wear coincidono. In entrambe passano tutte le 59 prove S25, le 30 regressioni della base e tutti i casi falliti nelle corse intermedie. Nessun errore, fallimento o caso saltato.

### Limiti e prossima prova sull’S25

Tutti i rilievi richiesti hanno una correzione. Nessun cambiamento a `AndroidManifest.xml`, ai manifest di distribuzione, a `SquareApp.kt` o all’engine. Il componente esistente riceve già gli eventi necessari quando è abilitato. Il registro `AirPods` usa solo codici fissi. `bluetoothGrantAfterRevocationRestartsAndLogsOnlyReasons` confronta tutte le righe con l’elenco ammesso.

Il recupero avviene al primo ingresso utile. Se Android non consegna eventi, tiene fermo il pacchetto dopo un arresto forzato o rifiuta l’avvio in background, il solo cambio di permesso non garantisce un risveglio immediato. Una lettura che non termina mai o una distruzione mai confermata trattiene la prenotazione per evitare due canali contemporanei. Senza identificativo del brano, nomi e link identici possono appartenere a metadati in ritardo. Si conservano i crediti coerenti della sorgente che fornisce solo le liste di nomi e link con il titolo corrente. Il solo cambio di titolo con un vecchio URI principale separato non basta a confermare il link di un omonimo.

Nessuna installazione o pubblicazione dalla VM. Sul telefono, in ordine di utilità, restano da provare questi casi.

1. Aggiornare sul posto a cuffie collegate conservando i dati. Prima di aprire Fluidify e senza toccare Riattiva, controllare il ritorno di rumore, batteria e pillola. Confrontare con il primo ingresso nell’app.
2. Revocare e ridare Dispositivi nelle vicinanze dalle Impostazioni di Android ad app chiusa. Riaprire la custodia senza aprire l’app. Ripetere da Accesso Bluetooth → Continua → Consenti. Cercare `Control access restored reason=REVOKED` se la revoca era stata registrata, poi `Control started` e i dati effettivi delle cuffie.
3. Premere Stop dalla notifica con la pagina aperta. Verificare che si aggiorni e che lo Stop resista a nuovo collegamento, aggiornamento, riavvio e cambio di permesso. Ripetere con Disabilita e Dimentica. Verificare Riattiva dopo uno Stop durante la prima verifica.
4. Togliere l’abbinamento dalle impostazioni Bluetooth e rifarlo. La coppia deve ripartire da sola. Dopo Dimentica in Fluidify deve restare esclusa.
5. Con schermo spento chiudere e riaprire rapidamente la custodia, passare al Mac e tornare. Cambiare un’opzione durante la riconnessione. Verificare una sola notifica e provare il suo Stop. Con due coppie verificate, lasciare collegata solo la seconda.
6. Distinguere la morte del processo con audio attivo, l’arresto forzato seguito dall’apertura e il riavvio seguito dallo sblocco. Provare anche Bluetooth inizialmente spento e poi riacceso.
7. In Diagnostica interrompere la verifica con Indietro e Home, poi ripeterla fino alla scadenza con e senza dati completi. Controllare che la verifica riuscita porti ai comandi e che l’interruzione non mostri uno Stop. Nel player controllare i link di due brani con un ospite in comune e di artisti omonimi.

## Giro 7

Base `212335db` sul ramo `t3/fluidify-airpods-giro7`. Chiude i rilievi della [revisione del giro 6](https://github.com/Casual76/Fluidify/blob/t3/fluidify-4/docs/piano-4.0/revisioni/S25/GIRO6-AIRPODS-OPUS.md). Nessuna modifica a `SquareApp.kt`, `playback/`, `soloist/`, `native/`, `ui/settings/`, Libreria, `engine/`, manifest o icona. Nessuna riga nuova nei registri: si riusano i codici fissi esistenti.

Il giro ha due consegne. La prima finisce a `b9d934f5`. La seconda chiude i rilievi del [ricontrollo](https://github.com/Casual76/Fluidify/blob/t3/fluidify-4/docs/piano-4.0/revisioni/S25/GIRO7-AIRPODS-OPUS.md) e finisce a `a71cf0bb`: vedi «Ricontrollo».

### Punti e prove

Le prove senza classe sono in `AirPodsGiro7Test`. Usano controller, archivio, servizio, ricevitore e pagina veri; sono simulati solo la chiusura del socket, lo stato del profilo e l’avvio del servizio da parte di Android.

| Punto | Che cosa succede ora | Prova |
|---|---|---|
| 1. Stop dalla notifica durante la chiusura | Lo Stop si salva subito, senza aspettare il vecchio canale. Vale anche se la sessione è già finita o se il tocco arriva al servizio successivo. | `notificationStopDuringASlowCloseIsTheUsersChoice`, `notificationStopDeliveredToTheNextServiceInstanceIsTheUsersChoice` |
| 2. Stop, Disabilita e Dimentica dalla pagina | Si salvano al tocco e non dipendono più dallo stato del canale né dalla pagina aperta. Valgono anche se Android toglie l’abbinamento un attimo prima. | `pageStopDuringASlowClose`, `pageDisableDuringASlowClose`, `pageForgetDuringASlowClose`, `pageActionsSurviveTheBondDisappearingUnderTheTap` |
| 2. Azioni scartate | Dimentica vale per la coppia sullo schermo e non tocca le altre (vedi anche il punto E). Quando un comando viene scartato, la pagina lo dice con un avviso, non più soltanto in Diagnostica. | `AirPodsHostSnapshotTest.forgettingThePairOnScreenAfterAHandoverLeavesTheOtherAlone`, `anyOtherStaleCommandIsToldToo` |
| 3. Verifica e poi Home | La sessione torna da sola con Home, Home più uscita dalla pagina, servizio ancora in chiusura, canale caduto, canale caduto durante Home ed evento Bluetooth nel mezzo. Se Android rifiuta l’avvio, riparte al collegamento successivo. | `sessionReturnsHoweverTheVerificationEnds`, `androidMayStillRefuseTheReturnAndTheNextConnectionRecovers` |
| 3. Casi vicini | Se la verifica ferma la sessione e poi non parte, la sessione torna. Se si lascia la prima verifica di una coppia nuova, continua quella automatica. | `aCheckThatNeverStartsGivesTheSessionBack`, `leavingTheFirstCheckHandsItToTheAutomaticOne` |
| 4. Scegliere la propria riga | La scelta non spegne più l’automatismo, né con la coppia appena riabbinata (A) né al primo uso (B). Scegliere un’altra coppia verificata e collegata la avvia subito. Una coppia già rimasta spenta per questo difetto riparte da sola. | `choosingTheRepairedPairBeforeItConnectsKeepsItAutomatic`, `choosingAPairAtFirstUseLeavesItACandidateForTheFirstAutomaticCheck`, `choosingAnotherVerifiedConnectedPairStartsItAtOnce`, `aPairLeftOffByAnEarlierSelectionRecoversByItself` |
| 5. Seconda coppia | Il passaggio vale anche se la seconda non è mai stata verificata, purché sia l’unica compatibile. Vale anche se Android toglie l’abbinamento della prima prima dell’audio, oppure mentre la seconda è in verifica. | `disconnectHandsOverToTheOnlyCompatiblePairEvenIfNeverVerified`, `losingTheBondBeforeTheAudioStillHandsOver`, `losingTheBondDuringTheSecondPairsFirstCheckStartsItAgain` |
| 6. Apertura durante una chiusura lunga | L’apertura resta in attesa finché l’app è davanti e parte a chiusura conclusa, anche se intanto si cambia un’opzione. Vale anche con la ricerca che l’app avvia subito dopo (punto B). | `openingDuringALongCloseIsKept` |
| 7. Crediti | I tre passaggi da «A, X» tengono il link di X. Un elenco vecchio non dà mai un link a un nome nuovo. | `S25PlayerTest.aSharedArtistWhoBecomesTheLeadKeepsTheLink`, controllo `anOldListNeverLinksANewName` |
| 8. Chiusura che lancia un errore | Il collegamento già annunciato riparte appena la chiusura riesce. | `aNewLinkSurvivesACloseThatThrows` |
| 8. `recoverableStop` | Un errore tecnico non rende più recuperabile uno Stop che il disco ha rifiutato. | `AirPodsStartGateTest.technicalFailureCannotMakeAnUnsavedStopRecoverable` |
| 8. Piastrella rapida | Nessuna lettura Bluetooth sul thread principale (10 sulla base nella stessa prova). Conta solo l’ultima risposta e i tocchi restano in ordine. | `quickTileNeverReadsBluetoothOnTheMainThread` |

**Sulla base.** Tutte le 24 prove di correzione falliscono con il codice di `212335db`. `anOldListNeverLinksANewName` è un controllo e passa anche lì. La prima corsa sulla base non bastava: un fallimento lasciava occupato il canale e faceva cadere le prove successive. Le 20 di `AirPodsGiro7Test` sono quindi state ripetute ciascuna in un processo separato, e falliscono per il motivo atteso.

### Le sei protezioni senza prove

Tolte una alla volta in una copia, ciascuna in un processo separato. Con tutte attive le sei prove passano.

| Protezione tolta | Prova | Esito senza | Rimessa |
|---|---|---|---|
| Blocco delle ripartenze mentre si elabora lo Stop della notifica | `nothingRestartsWhileTheNotificationStopIsBeingSaved` | Cade: 2 avvii invece di 1 | Passa |
| Passaggio solo se la prima coppia è davvero scollegata | `onlyAConfirmedDisconnectionHandsOver` | Cade: 2 avvii invece di 1 | Passa |
| Stop arrivato mentre Verifica o Riattiva attendono | `stopWhileVerifyOrResumeWaitStaysStop` | Cade in entrambi i casi: Stop cancellato e nuovo avvio | Passa |
| Attesa della chiusura conservata cambiando opzione | `changingAnOptionKeepsTheStartWaitingForTheOldService` | Cade: nessun avvio | Passa |
| Stop della notifica valido a sessione già chiusa | `notificationStopCountsEvenIfTheSessionEndsBeforeItIsSaved` | Cade: nessuno Stop salvato | Passa |
| Ricontrollo dell’abbinamento durante la ricerca | `searchingRechecksTheBondOfTheSelectedPair` | Cade: la seconda coppia non parte | Passa |

La seconda protezione è doppia quando la prima coppia è ancora selezionata: il controllo si ripete subito prima dell’avvio. Togliendone uno solo cade il caso con la selezione già persa, togliendoli entrambi cade anche l’altro.

### Prove esistenti adattate

- `AirPodsStopMainGateRegressionTest` (s2 e s3) tratteneva il salvataggio dello Stop mentre il controllo era bloccato. Ora lo Stop si salva prima di quel blocco, quindi la contesa si crea durante il ritiro della porta. La prova verifica anche che a quel punto lo Stop sia già salvato.
- `AirPodsCleanupRecoveryTest.captureCommitFailureRetainsSelectionAndVerificationAndNeverDisassociates` fa fallire la scrittura successiva alla scelta e controlla che resti comunque uno Stop.
- `AirPodsDeferredIngressTest`, `AirPodsCleanupRecoveryTest` e `AirPodsAutomaticReconnectTest` attendono la fine dei lavori prima della prova successiva. Senza, un controller già chiuso poteva scrivere nell’archivio della prova dopo (un fallimento su 1.506 in `air7-mirati2`).

### Limiti che restano

- **Dati della beta 7.** Un vecchio Disabilita si riconosce e resta tale (punto A). Gli altri casi non si distinguono dai dati salvati e restano come sono. La beta 7 scriveva «permesso revocato» anche sopra uno Stop: dopo l’aggiornamento quello Stop viene annullato. Al contrario, gli Stop scritti da una verifica interrotta o da un abbinamento rimosso restano come volontari e chiedono Riattiva.
- **Dati già riscritti dalle prove dei giri 6 e 7.** Se una di quelle versioni ha già salvato i dati nel formato nuovo, un vecchio Disabilita coperto non si riconosce più. Riguarda solo i telefoni di prova: basta toccare di nuovo Disabilita.
- **Chiusura che fallisce sempre.** Dopo l’unico nuovo tentativo le AirPods restano ferme fino al prossimo evento vero: nuovo collegamento, apertura dell’app o Riattiva.
- **Letture Bluetooth ancora sul thread principale:** comandi della pagina (proprietà, nome, equalizzatore, apparecchio acustico, richiesta informazioni), tracciamento della testa, volume, eventi multimediali e loro pubblicazione, pressione lunga e assistente, associazione Companion. Nessun rallentamento misurato.
- **Android può rifiutare l’avvio** dopo Home o dopo una chiusura di oltre dieci secondi in background. Si riparte al collegamento successivo o riaprendo l’app.
- **Una lettura del socket che non torna mai** blocca ancora le ripartenze fino alla fine del processo. Lo Stop però si salva comunque.
- **Più coppie compatibili collegate e mai verificate:** Fluidify non sceglie da solo, a meno che una non sia stata scelta a mano. Una riga scelta ma non riconosciuta come compatibile chiede ancora Verifica.
- **Crediti:** nome uguale al brano precedente e link identici, senza identificativo del brano, restano senza link. Potrebbero essere di un omonimo.

### Ricontrollo

Ogni prova fallisce su `80230797` e passa dopo. Le prove senza classe sono in `AirPodsGiro7Test`.

| Punto | Che cosa succede ora | Prova |
|---|---|---|
| A. Vecchio Disabilita | Nei dati precedenti al formato 6, una coppia verificata, selezionata e spenta vale come Disabilita, anche se un’uscita o una revoca ne aveva coperto il motivo. Riattiva funziona. | `anOldDisableStaysOffAfterTheUpdate`, `AirPodsCleanupPersistenceTest.aDisableCoveredByAnInterruptionIsStillADisable` |
| B. Apertura dell’app | La ricerca ordinaria che parte subito dopo l’apertura non la sostituisce più nell’attesa. La prova chiama `appOpened()` e `discover()`, nei due ordini e anche cambiando un’opzione. | `theWholeOpeningOfTheAppDuringALongCloseIsKept` |
| C. Pulizia che fallisce sempre | Un solo nuovo tentativo per collegamento in attesa. Sulla base la prova conta 248 chiusure nel primo mezzo secondo e 590 dopo un secondo; ora al massimo quattro in tutto. | `aCloseThatAlwaysThrowsIsRetriedOnceForTheWaitingLink`, `theSameCloseOnMainIsRetriedOnce` |
| C. Caso vicino | Quell’unico tentativo veniva scartato come doppione del collegamento vecchio, quindi non serviva a nulla. Ora parte. | `aLateFailedCloseStillGivesTheWaitingLinkItsOneAttempt`, `aFailedCloseOnMainStillGivesTheLinkItsOneAttempt` |
| D. Coppia mai verificata | La riga scelta, se compatibile, vince anche su una coppia verificata e collegata. Tornando a scegliere la prima, riparte anche quella: prima veniva scartata come doppione. | `choosingANeverVerifiedPairWinsOverTheVerifiedOne` |
| E. Avviso di troppo | Se lo Stop è salvato e fallisce solo la chiusura, la pagina non dice più «azione non riuscita». Diagnostica conserva l’errore. | `aSavedStopIsNotReportedAsFailedWhenOnlyTheCloseThrows` |
| E. Dimentica dopo un passaggio | Dimentica la coppia che era sullo schermo. Selezione, consenso e sessione dell’altra non cambiano. | `forgettingThePairOnScreenAfterAHandoverKeepsTheOtherSession`, `AirPodsHostSnapshotTest.forgettingThePairOnScreenAfterAHandoverLeavesTheOtherAlone` |

`theSameCloseIsRetriedOnceForACompanionLink` e `aLateFailedCloseStillGivesACompanionLinkItsOneAttempt` sono controlli e passano anche sulla base.

**Protezioni.** Tolte una alla volta in una copia, ciascuna in un processo separato. Con tutte attive le prove passano.

| Protezione tolta | Prova | Esito senza | Rimessa |
|---|---|---|---|
| La notifica non trasforma Disabilita in Stop: scelta salvata | `aLateNotificationStopDoesNotReplaceDisable` | Cade: Stop al posto di Disabilita | Passa |
| La stessa, nella chiusura che segue | `aLateNotificationStopDoesNotReplaceDisable` | Cade: Stop al posto di Disabilita | Passa |
| Scelta salvata al tocco, prima del suo turno | `aPageChoiceIsSavedBeforeItsTurnAndOutlivesThePage` | Cade: Stop non salvato | Passa |
| Scelta che sopravvive alla pagina chiusa | `aPageChoiceIsSavedBeforeItsTurnAndOutlivesThePage` | Cade: lo Stop non si conclude | Passa |
| Riattiva valido solo per la schermata vista | `resumeAndVerifyBelongToTheScreenWhereTheyWereTapped` | Cade: parte lo stesso | Passa |
| Verifica valida solo per la schermata vista | `resumeAndVerifyBelongToTheScreenWhereTheyWereTapped` | Cade: parte lo stesso | Passa |
| Scegliere una riga non avvia un’altra coppia | `choosingARowNeverStartsAnotherOneInItsPlace` | Cade: parte la prima | Passa |
| Ripresa dopo una chiusura fallita in ritardo | `aLateFailedCloseStillGivesTheWaitingLinkItsOneAttempt` | Cade: nessun avvio | Passa |

Le ultime due sono di peso medio, in più rispetto a quelle richieste. Le altre di peso medio e basso elencate nel ricontrollo restano senza prova dedicata.

**Prove rese stabili.**

- `choosingAPairAtFirstUseLeavesItACandidateForTheFirstAutomaticCheck` poteva bloccarsi: la ricerca avviata dalla scelta girava insieme all’uscita dall’app, e nella prova i due lavori si attendevano a vicenda. Nell’app non succede, perché usano un altro esecutore. Ora la prova attende quella ricerca.
- `AirPodsCleanupRecoveryTest` pretende `USER_STOP` esatto. `FinishWorkers` attende anche `userChoices` e impedisce a una chiusura rimasta in coda di spegnere il ricevitore della prova successiva.
- **`S25AccessTest.accessAlreadyGranted…` è una gara della prova, non dell’app.** La prova aspettava la decisione di mostrare l’avviso, non l’avviso. Sotto carico il dialogo si disegna un attimo dopo. Ripetendo con 14 lavori di disturbo, l’avviso mancava al primo sguardo in 2 casi su 120 ed era sempre lì subito dopo. Ora la prova attende l’avviso, al massimo cinque secondi: 240 su 240 con lo stesso carico.

### Corse sulla VM

Tutto tramite `gradle-slots`, Java 21, con le stesse opzioni del giro 6.

| Lotto | Codice e risultato |
|---|---|
| `air7-base` | Non valida: mancava `gradlew.lf` nella copia, Gradle non è partito. |
| `air7-base2` | Codice di `212335db` con le prove nuove, un solo processo. 34 su 64. Vale solo per `AirPodsStartGateTest`, `S25PlayerTest` e `AirPodsHostSnapshotTest`, per il motivo scritto sopra. |
| `air7-base4` | Stesso codice, le 26 prove di `AirPodsGiro7Test` ciascuna nel suo processo. **3 su 26.** Cadono le 20 di correzione. Le sei sulle protezioni non sono regressioni della base: tre passano, due usano un campo che lì non esiste e una richiede anche il punto 5. |
| `air7-mirati` | Prima stesura. **1.511 su 1.517.** Due difetti delle nuove correzioni (apertura scartata durante la chiusura, sessione persa se la verifica non parte), un errore nella prova della piastrella, tre prove vecchie da adattare. |
| `air7-mirati2` | `a45a48d5`. **1.505 su 1.506.** Cade `AirPodsDeferredIngressTest.receiverUnpairWithAndWithoutTicketClearsOnlySelectedOwnPair`, per i lavori della prova precedente ancora in corso. |
| `air7-mirati3` | Con l’attesa dei lavori. **931 su 931.** |
| `air7-protezioni`, `air7-base3` | Filtro delle prove sbagliato: la prima non ha eseguito prove, la seconda l’ho fermata. |
| `air7-protezioni2`, `air7-protezioni3` | Sei prove su sei con tutte le protezioni, sette cadute su sette togliendole. Nella seconda corsa la prova su Verifica e Riattiva non dipende più dall’ordine dei lavori. |

Ricontrollo:

| Lotto | Codice e risultato |
|---|---|
| `air7b-base`, `air7b-base4` | Codice di `80230797` con le prove nuove, ciascuna nel suo processo. Cadono tutte quelle dei punti A–E; passano le protezioni e i due controlli. `base2` e `base3` sono stesure intermedie delle stesse prove. |
| `air7b-mirati`, `air7b-mirati2` | Due errori di forma nelle prove nuove: la prima non compila, nella seconda `AirPodsGiro7Test` non parte. |
| `air7b-giro7` | 34 su 37. Mostra i due difetti vicini ai punti C e D. `air7b-giro7b`, dopo la correzione: 103 su 103 con `AirPodsAutomaticReconnectTest`. |
| `air7b-mirati3`, `air7b-mirati4` | 1.517 su 1.518 entrambe. Cade una prova nuova sulla pulizia, prima per un conteggio troppo anticipato, poi per una chiusura della sessione precedente ancora in coda. Solo prova, confermato con `air7b-dbg2`. |
| `air7b-ripeti` | Le prove dei punti C e D ripetute 40 volte. **280 su 280.** |
| `air7b-mirati5` | Codice di `a71cf0bb`. **1.522 su 1.522.** |
| `air7b-protezioni` | Stesso codice. Cinque prove su cinque con tutte le protezioni, otto cadute su otto togliendole. |
| `air7b-gara`, `air7b-gara2`, `air7b-gara3` | `S25AccessTest` ripetuta sotto carico: 449 su 450 prima, 120 su 120 con la misura dell’attesa, 240 su 240 con la prova corretta. |

### Corse complete della prima consegna

`b9d934f5` in entrambe le configurazioni. La seconda configurazione gira in una copia separata, con contenuto confrontato prima della corsa.

| Modulo | Con Soloist | Senza Soloist |
|---|---:|---:|
| App | 3.043 / 3.043 | 3.043 / 3.043 |
| Wear | 204 / 204 | 204 / 204 |
| Protocollo Wear | 97 / 97 | — |
| Core | 63 / 63 | — |
| Soloist | 283 / 283 | — |
| **Totale** | **3.690 / 3.690** | **3.247 / 3.247** |

- **`air7-con`**: runner 0 in 25 min 16 s, coda 9 min 44 s. Riusciti anche i due APK e `:app:checkReleaseManifestComponents`. ZIP integri, `libsquarecore.so` per arm64 nel telefono e per entrambe le architetture in Wear.
- **`air7-senza`**: runner 0 in 18 min 59 s, coda 15 min 54 s.
- Casi contati negli XML prodotti da ciascun lotto. Nessun errore o caso saltato. I nomi delle prove App e Wear coincidono nelle due configurazioni. Le 31 prove in più rispetto al giro 6 sono tutte di questo giro.

### Corse complete sul commit finale del codice

`a71cf0bb` in entrambe le configurazioni, con le stesse regole. Il commit successivo aggiorna solo questa sezione.

| Modulo | Con Soloist | Senza Soloist |
|---|---:|---:|
| App | 3.059 / 3.059 | 3.059 / 3.059 |
| Wear | 204 / 204 | 204 / 204 |
| Protocollo Wear | 97 / 97 | — |
| Core | 63 / 63 | — |
| Soloist | 282 / 283 | — |
| **Totale** | **3.705 / 3.706** | **3.263 / 3.263** |

- **`air7b-con`**: runner 1 in 19 min 52 s, coda 3 min 17 s. Cade soltanto `SoloistNetworkTest.rapidOfflineOnlineOfflineTogglesRespectCurrentPolicyBeforeScheduling`: un rinnovo programmato invece di zero. Il modulo `soloist/` non è stato toccato in questo giro. `air7b-soloist`, stesso commit e solo quel modulo: **283 su 283**. È quindi una caduta intermittente. Non ho stabilito se dipenda dalla prova o dall’app: va guardata da chi segue Soloist.
- Nella stessa corsa sono riusciti i due APK e `:app:checkReleaseManifestComponents`. ZIP integri, `libsquarecore.so` per arm64 nel telefono e per entrambe le architetture in Wear.
- **`air7b-senza`**: runner 0 in 22 min 59 s, coda 5 min 33 s.
- Casi contati negli XML di ciascun lotto, nessuno saltato. I nomi delle prove App e Wear coincidono nelle due configurazioni. Le 16 prove App in più rispetto alla prima consegna sono tutte del ricontrollo.

### Che cosa guardare sull’S25

Nessuna installazione o pubblicazione dalla VM. In ordine di utilità:

1. **Stop mentre le cuffie si scollegano.** Chiudere la custodia e toccare subito Stop nella notifica, poi riaprirla. I controlli devono restare fermi fino a Riattiva. Ripetere dalla pagina con Stop, Disabilita e Dimentica.
2. **Verifica e poi Home.** Avviare la verifica in Diagnostica e premere subito Home. Entro pochi secondi rumore, batteria e pillola devono tornare senza riaprire l’app. Ripetere chiudendo la custodia durante la verifica. Se non tornano, controllare se ripartono alla riapertura della custodia: è il caso in cui Android rifiuta l’avvio.
3. **Togliere l’abbinamento da Android, rifarlo e toccare la propria riga** prima che le cuffie si colleghino. Devono partire da sole.
4. **Seconda coppia mai verificata**, collegata insieme alla prima: scollegare la prima, poi ripetere togliendone l’abbinamento. Deve partire la seconda.
5. **Aprire Fluidify subito dopo aver chiuso e riaperto la custodia**, anche cambiando un’opzione.
6. **Piastrella rapida**: più tocchi ravvicinati, la modalità segue l’ordine dei tocchi.
7. **Avviso in pagina:** se un comando viene scartato deve comparire il messaggio che chiede di ripeterlo. Dopo uno Stop riuscito non deve comparire nulla.
8. **Coppia mai verificata scelta dall’elenco** mentre quella verificata è collegata: deve partire la scelta. Tornando a toccare la prima, deve ripartire la prima.
9. **Aggiornamento dalla beta 7 con Disabilita attivo:** dopo l’aggiornamento le AirPods devono restare ferme fino a Riattiva.

## Giro 8 · due difetti visti sull'S25 il 17 dicembre

Autore: l'orchestratore (Claude Opus 5.5). Ramo `t3/fluidify-airpods-giro8`, da `1644339e`. I difetti sono D6 e D7 di `ESITI-17-12.md`.

| Difetto | Correzione | Prova (cade sul codice di prima) |
|---|---|---|
| D6 · nelle sottopagine le prime righe stanno sotto la testata: il contenuto parte a y=305, la testata copre fino a 385 | `airPodsPageVeil()` dice quanto sporge la testata. Prima lo calcolava solo la pagina principale; ora lo usano tutte le sottopagine e l'avviso in cima alla principale | `S25AirPodsTest.everyInnerPageStartsBelowTheBarOnS25`, tutte le pagine con le misure dell'S25 |
| D7 · il testo della notifica è uguale al tasto, ma toccarlo non fa niente | Il testo dice «Collegate»; un tocco sulla notifica apre la pagina AirPods (`AirPodsControlService.ACTION_OPEN_PAGE`, letto da `MainActivity` come per la notifica di Soloist). Il tasto «Arresta controlli e automazioni» resta al suo posto | `AirPodsAutomaticReconnectTest.theNotificationTextIsNotItsStopButtonAndTheBodyOpensThePage` |

Nessuna stringa nuova. Corsa sul PC con Soloist, tutte le prove delle AirPods: 1.555 su 1.555. Le corse complete si fanno all'unione con il giro 8 di Soloist.

**Da guardare sul telefono:** toccare la notifica a lettore chiuso, a lettore aperto e ad app chiusa; «Diagnostica» e «Collega AirPods» dall'inizio della pagina.

**Dopo la revisione** ([MORPH-AIRPODS8.md](../revisioni/MORPH-AIRPODS8.md)): la pagina aperta dalla notifica ha di nuovo un ritorno, perché si
apre sopra quella che c'è. La riga della notifica segue la sessione (`notificationLine`) e cambia mentre il servizio vive. Si aggiorna solo
sul thread principale e solo se il servizio è ancora quello della sessione, così non può ricomparire dopo lo stop.
