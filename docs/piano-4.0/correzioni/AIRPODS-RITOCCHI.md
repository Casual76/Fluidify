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
