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
