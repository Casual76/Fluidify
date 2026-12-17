# Impostazioni in vetro · 16 dicembre 2026

**Esito delle revisioni.** Senza Soloist sono passate tutte le 2.972 prove. Con Soloist ne sono passate 2.971 su 2.972. L'unico errore è nella riconnessione AirPods, già corretta su un ramo separato. Tutte le prove del vetro sono passate. Restano da giudicare sull'S25 il bordo in Chiaro, lo sfondo e i colori delle azioni in Scuro.

Nella schermata della foto i due riquadri grigio-lilla ora lasciano vedere il colore della canzone. C'è un vetro per il menu e uno per Account Pampa. I titoli delle sezioni e le note restano sulla pagina. Il menu conserva lo stesso ordine, le stesse azioni e le stesse traduzioni.

La base è `5c8310ab`, con Fluid Engine R38 (`2f13ea06`). Nessun cambiamento nell'engine, nei manifest di pubblicazione o nella riproduzione.

## Dove cambia

| Dove | Prima | Adesso |
| --- | --- | --- |
| Impostazioni | Menu e Account Pampa su due fondi pieni | Due gruppi in vetro. Anche l'avatar, lo stato dell'account e l'invito ad aprire lo Store restano nelle loro righe. |
| Account | Profilo, cronologia, collegamento Web API, guida e uscita su fondi pieni | Vetro sul gruppo. Il campo per l'identificativo resta piatto. Copia resta piatto qui e nel foglio. In Cerca, dove poggia direttamente sulla pagina, ha il suo vetro. |
| Riproduzione | Riquadri pieni per qualità, download, dissolvenza, timer, Canvas, riproduzione alla chiusura, schermo acceso ed effetti | Un vetro per sezione, anche per la qualità su Wi-Fi e rete mobile con Soloist. |
| App | Tema, nero assoluto, cursore del vetro, opzioni del lettore e della barra, luce, widget, file locali, lingua e collegamenti su fondi pieni | Vetro anche nella sezione Aspetto dell'engine e attorno al cursore condiviso con Pampa Store. |
| Orologio | Stato, aggiornamento, installazione e novità su fondi pieni | Vetro anche sulle novità espandibili. Il comando di installazione resta nel gruppo finché è chiuso. I campi aperti e le pillole di errore stanno sulla pagina. I pulsanti sotto il modulo hanno un gruppo a parte. |
| Informazioni | Permessi Spotify, autori, versione, licenze, segnalazioni e aggiornamenti su fondi pieni | Vetro sui gruppi, anche sulle licenze espandibili, quelle di Soloist e dell'engine, e sul canale di aggiornamento. «Segnala un problema» è una riga del gruppo. |
| Soloist | Stato, account, azioni e registro su fondi pieni | Lo stesso vetro delle altre impostazioni. |
| Libreria e pagine di artisti e raccolte | Avvisi di connessione e Web API, ultima uscita e avviso offline su fondi pieni | Vetro sullo sfondo della pagina. Su un artista si vede il suo colore, anche quando si ascolta un altro disco. |
| Laboratorio e Diagnostica | Gruppi grigi dentro App, Informazioni e la pagina dei dati | La pellicola dell'engine lascia vedere la canzone. Con «Riduci trasparenza» o senza sfondo torna il pieno. |
| Cronologia degli ascolti | Elenco con fondo pieno | Tinta del vetro dell'engine (`FluidGroupedMaterial.Tinted`). Fa vedere il fondo, senza calcolare un riflesso per brano. Con «Riduci trasparenza» il fondo torna pieno. Restano le chiavi dei singoli ascolti e il caricamento a pagine. |

## Cosa ho lasciato com'era

- **Primo avvio e guida riaperta da Account.** La guida copre la copertina con il fondo uniforme del tema. Il gruppo di scelte e i messaggi restano pieni per non mostrare la canzone dietro una pagina che la nasconde.
- **Fogli, finestre e menu.** Amici, guida Soloist, collegamento Web API e pannello rapido AirPods hanno già il vetro esterno. I due gruppi rapidi delle cuffie restano pieni. I campi di Amici e Web API hanno già `glass = false`. L'engine disattiva il vetro dei campi anche quando il contenitore lo segnala. Nessun file AirPods modificato.
- **Home, Cerca e Libreria.** Il DJ di Soloist, l'ingresso nella cronologia, le statistiche e le pagine AirPods usavano già il vetro. Le copertine, i testi sui dischi, le righe libere dei risultati e i controlli di ricerca non sono schede grigie da sostituire. L'avviso temporaneo della radio resta pieno perché può sovrapporsi a pagine, barre e lettore diversi.
- **Senza sfondo disponibile** l'engine conserva il suo fondo pieno. L'app continua a passargli il valore scelto in Pampa Store o l'eccezione di Fluidify. Non ho aggiunto preferenze o cambiato il valore salvato.

## Richieste accettate per Fluid Engine R40

Il ramo usa ancora R38. Fino alla R40, `TintedEngineGroup` sostituisce il grigio con la stessa tinta della cronologia. È una pellicola senza rifrazione. Non c'è un vetro nascosto dietro un riquadro pieno.

1. **FY-85, Laboratorio.** Il parametro per il vetro è previsto su `fluidExperimentsSection` e `FluidExperimentsGroup`. Per ora Fluidify mette titolo e nota attorno al gruppo originale, che conserva le conferme e il collegamento alle impostazioni di Soloist. Se il manifest nasconde tutte le funzioni, spariscono anche titolo e nota. Nel foglio della qualità senza perdita resta il fondo pieno.
2. **FY-86, Diagnostica.** Il parametro servirà al gruppo in Informazioni e alla pagina dei dati. Per ora la tinta si applica al gruppo, alle spiegazioni e all'elenco della pagina. Il foglio del consenso mantiene il suo aspetto.

## Leggibilità

A novembre era tornato il grigio perché sul chiaro il vetro si distingueva poco. Ho provato la stessa soluzione usata nelle pagine AirPods e Statistiche, con due controlli sul testo e sui comandi.

- **Cosa cambia nel tema.** In alto il velo sulla copertina è più leggero. Ho preso come riferimento quel punto, con il caso più sfavorevole per ogni tema e con la tinta dei gruppi dell'engine. Se un sottotitolo scende sotto 4,5 a 1, sale dal 66% all'85% del colore del titolo, come prevede l'engine per un fondo molto colorato. Così resta distinto anche in Scuro. Vale anche per gli avvisi della Libreria e per la cronologia. Nelle impostazioni, se serve, il colore dei comandi e il rosso delle azioni si avvicinano al colore del testo finché si leggono. I pulsanti pieni mantengono la scritta chiara o scura che risalta di più. Dopo la revisione ho lasciato invariati accento e rosso in attesa della prova sull'S25.
- **Titoli di sezione e note.** L'engine usa lo stesso colore per loro e per i sottotitoli. Nelle impostazioni lo controllo sia sul gruppo sia sulla pagina senza vetro. Il contrasto di sistema può rendere più pieno il gruppo ma non protegge la nota fuori. In Scuro, in alto, su una copertina bianca anche il bianco arriva solo a 3,36 a 1. In quel tema ho aggiunto il velo fotografico dell'engine, che sfuma verso il basso. Rende più scura la parte alta della pagina anche con dischi scuri. Il vetro continua a prendere la copertina originale. In Chiaro e Nero assoluto questo velo aggiuntivo non serve.
- **Cosa ho provato.** `SettingsGlassTest` usa il tema dell'app, i gruppi veri, una riga di Account Pampa senza dati personali e i comandi dell'engine. Sono 54 immagini delle righe su Android 15 simulato, in italiano, con larghezza di 360 dp. Tre temi (chiaro, scuro, nero assoluto), sei colori (rosa, panna, blu notte, blu acceso, verde acceso, grigio) e tre posizioni (minimo, metà, massimo). In R38 «Di serie» è già il massimo. Il cursore va da 0 a 0,5 e un vecchio valore più alto vale 0,5.
- **Come riproduco il fondo.** L'app sfoca la copertina e le stende sopra un velo che cambia lungo lo schermo. Il colore dei comandi viene invece dalla tavolozza della copertina, con precedenza alle tinte vive. Uso copertine uniformi, su cui la sfocatura non cambia il colore, e passo la stessa tinta al tema. Il velo è quello di `SquareApp`. Ho controllato anche il contrasto calcolato in alto, al centro e in basso con la pellicola classica e con il ripiego pieno.

### Cosa si vede nelle immagini

I numeri indicano il contrasto più basso osservato nelle 54 immagini, arrotondato a due decimali. Per ogni scritta o simbolo confronto il tratto più netto con il fondo accanto. Più il numero è alto, più il segno si distingue.

| Elemento | Contrasto minimo dopo la correzione |
| --- | ---: |
| Titolo | 5,98 a 1 |
| Sottotitolo | 4,92 a 1 |
| Sottotitolo di Account Pampa | 5,07 a 1 |
| Icona dell'account | 3,74 a 1 |
| Freccia della riga | 3,04 a 1 |
| Spunta | 4,47 a 1 |
| Interruttore acceso | 4,59 a 1 |
| Parte attiva del cursore | 4,91 a 1 |

La prima prova col vetro e i vecchi colori ha misurato il sottotitolo a **3,67 a 1** sulla copertina panna e la spunta a **2,33 a 1** su quella blu, in scuro. Da lì è nata la correzione del tema. La prova ora chiede almeno 4,5 a 1 per le scritte misurate e 3 a 1 per le icone e i comandi attivi. Controlla in tutti i temi che il titolo risalti più del sottotitolo e che i loro colori siano distinguibili. Non è stato necessario superare l'85%.

**Da verificare a occhio.** Il divisore (1,21 a 1), la pista dell'interruttore spento (1,18 a 1) e il tratto vuoto del cursore (1,20 a 1) si vedono ma restano tenui. La prova chiede almeno 1,10 a 1 per cogliere un'eventuale scomparsa. È un controllo contro le regressioni, non una soglia di accessibilità. Non raggiungono 3 a 1. Sono disegnati dall'engine e non hanno una regolazione separata nelle righe. Se sul telefono spariscono, chiederei all'engine di rafforzarli sul vetro, soprattutto quando si alza il contrasto di sistema.

**Altre 63 immagini dopo le revisioni.** In 36 immagini ho misurato intestazione e nota vicino al primo quarto della pagina con le sei tinte, nei tre temi, con contrasto di sistema normale e medio. Il minimo è **5,21 a 1**. Sulla copertina panna, in Scuro e con contrasto medio, ho letto 8,56 a 1 sul titolo di sezione e 8,01 a 1 sulla nota. Il valore di 2,82 a 1 della revisione era una stima sui vecchi colori. Nelle altre 27 immagini ho confrontato i pixel del Laboratorio, della Diagnostica, della pagina dei dati e della Cronologia con la pellicola prevista e con il pieno. Ho provato tutti e tre i temi con la copertina, senza sfondo e con «Riduci trasparenza».

Le immagini sono di pagine di prova con i componenti veri. Non coprono tutte le pagine, i caratteri ingranditi in ogni combinazione o i passaggi tra due canzoni. Robolectric non certifica la lente, i riflessi e l'adattamento del vetro sullo schermo Samsung. Le immagini si rigenerano in `app/build/settings-glass/` durante i test.

## Scorrimento

La lista delle impostazioni carica le sezioni quando servono. Il menu con AirPods e Soloist ha al massimo sette righe nello stesso vetro, entro le otto per pannello consigliate dall'engine. Il materiale di contenuto dell'engine riusa la cattura mentre si scorre. Nelle sezioni espandibili l'engine separa titolo e corpo sullo stesso piano quando le si apre. La cronologia, che può avere migliaia di brani, usa la tinta senza catture. Nelle impostazioni anche i gruppi più lunghi, come Download e Orologio, mescolano campi, note e comandi. L'engine propone `fluidGlassGroups` per lunghe serie di righe uniformi. Per le nove scelte brevi della lingua avrebbe richiesto due pannelli.

Ho usato contatori locali alla prova, attivi anche in release dove `FluidifyTrace` è spento, su due liste identiche di 24 gruppi, una col vecchio fondo e una con `Section` in vetro. All'apertura il primo gruppo è stato composto una volta in entrambe. Dopo sei spostamenti, incluso il ritorno in cima, il corpo della pagina era ancora a una composizione e i contenuti dei gruppi a **30 in entrambi i casi**. Il test copre le righe durante lo scorrimento e l'ingresso di nuovi gruppi. Non misura il tempo di apertura dell'app intera, il lavoro del processore grafico o gli scatti durante un gesto vero.

## Prova sull'S25

1. In chiaro, mettere una canzone con copertina rosa e aprire Impostazioni dall'avatar. Guardare il bordo dei due gruppi della foto, la freccia e la scritta sotto Account Pampa. Cambiare canzone a pagina aperta e controllare che il colore segua il brano.
2. In App portare il vetro al minimo, a metà e a «Di serie». Provare un disco panna, uno blu notte, uno blu acceso, uno verde acceso e uno grigio. Ripetere in scuro e in nero assoluto. Con lo Store controllare anche «Torna a seguire Pampa Store».
3. In Riproduzione e App confrontare interruttori accesi e spenti, cursore, spunte e divisori. Scorrere velocemente in entrambi i sensi. In Informazioni aprire e chiudere le licenze. Controllare scatti, salti di colore e riquadri neri.
4. Confrontare Copia in Account, nel foglio e in Cerca. In Orologio, se il modulo è disponibile, lasciare vuoti indirizzo e codice e verificare insieme le due pillole, anche col testo al 200%. Guardare il registro lungo di Soloist. Aprire anche Amici, guida Soloist e pannello rapido AirPods. I campi devono restare distinti senza un secondo vetro.
5. In Libreria guardare la cronologia, l'ultima uscita di un artista e gli avvisi offline. Attivare «Riduci trasparenza e sfocatura» e controllare che Cronologia, Laboratorio, Diagnostica e pagina dei dati passino al pieno. Ripristinare la preferenza precedente.
6. In Scuro, con una copertina panna, alzare il contrasto di sistema a medio e controllare le note in alto. Con copertine blu e rosse guardare il rosso di «Esci», il pomello bianco dell'interruttore acceso e la pista sotto di lui.

## Verifiche dopo le due revisioni

Ho aggiornato il ramo a `b1b872d1` e verificato i ritocchi di entrambe le revisioni. Il codice e le prove finali sono in `7d0fa3b1`. Il rapporto è aggiornato a parte.

- `fy-vetro-rev1` si è fermata in compilazione per un import mancante nella prova del cursore. Corretto.
- `fy-vetro-rev2` ha superato 14 prove. Con la scrittura che parte appena è messa in coda, l'ordine è prima «scelta», poi «scrittura». Lo stesso vale per il ritorno allo Store.
- `fy-vetro-rev3` ha superato 28 prove, comprese le pillole di errore al 200%, il modulo aperto fuori dal vetro, i colori della pagina e i fondi quando la trasparenza è ridotta. Ho poi esteso la protezione dei titoli anche alla pagina dei dati, che si apre fuori da Impostazioni.

### Corse finali

| Corsa | Prove riuscite | Manifest |
| --- | --- | --- |
| `fy-vetro-rev-senza`, senza Soloist | **2.972 su 2.972**, 384 classi, nessuna prova saltata, 31 min 20 s | 87 voci conformi |
| `fy-vetro-rev-con`, con Soloist | **2.971 su 2.972**, 384 classi, nessuna prova saltata, 25 min 43 s | 91 voci conformi |

Le due corse hanno usato lo stesso codice, con cartelle separate per evitare che i risultati si sovrascrivessero. Ho verificato la copia temporanea con Soloist rispetto al commit e al sottomodulo, poi l'ho rimossa. Nessun errore per il limite `inotify`. Contrasto e conteggi delle composizioni coincidono nelle due varianti e nella verifica mirata in release.

**Unica prova fallita con Soloist.** `S25DiscoveryTest.verifiedPairReturningDuringProbeRetainsPriority` si è fermata alla riga 171, aspettando che le cuffie preferite tornassero disponibili. Il servizio poteva chiudersi prima che la connessione precedente fosse stata rilasciata. Ho verificato che la correzione `0d972305` è in `origin/t3/fluidify-airpods-giro5` e manca in questo ramo. Come concordato con l'orchestratore, non ho ripetuto la corsa. La verifica con la correzione delle cuffie spetta all'unione dei rami.

**Prova mirata in release.** I contatori locali funzionano anche con il tracciamento disattivato. Per avviare le prove grafiche ho dovuto adattare solo la configurazione locale di questa corsa. Il progetto compila `AirPodsDiagnosticOwnershipTest` anche in release, ma la sua attività di prova esiste solo in debug. Inoltre solo in debug è disponibile l'attività di Compose usata da Robolectric.

- `fy-vetro-rev-release` si è fermata compilando quel test AirPods. Nei tentativi `release2` e `release3` le 5 prove del cursore sono passate ma le 5 grafiche non sono partite. Aggiungere l'attività al solo insieme di test non bastava.
- `fy-vetro-rev-release4` ha superato **10 prove su 10** in 4 min 7 s. Con uno script temporaneo ho escluso quel solo file di test AirPods dalla compilazione release e aggiunto `androidx.compose.ui:ui-test-manifest` alla variante release solo per questa esecuzione. Ho rimosso lo script. Le due suite complete e i controlli dei manifest usano il progetto originale senza esclusioni. Non è stato prodotto o distribuito un pacchetto di release.

## Prime verifiche sulla VM, prima delle revisioni

Le suite complete hanno usato lo stesso codice dell'app (`70de7da1`). Il commit successivo (`2be03264`) cambia una sola prova del cursore.

Java 21, `gradle-slots`, `bash gradlew.lf`, lingua italiana (`JAVA_TOOL_OPTIONS="-Duser.language=it -Duser.country=IT"`), `-Pkotlin.daemon.jvmargs=-Xmx4096m --max-workers=2 --no-daemon --no-watch-fs --no-build-cache --continue`. Le due varianti usano `:app:checkReleaseManifestComponents :app:testDebugUnitTest`, con `-Pfluidify.soloist=true` per Soloist. Ho tenuto separati i risultati delle diverse corse.

| Corsa | Esito | Durata |
| --- | --- | --- |
| `fy-vetro-mirati` | 7 su 8. La nuova prova ha rilevato il contrasto insufficiente prima della correzione. | 10 min 4 s |
| `fy-vetro-contrasto` | 8 su 8, incluse le preferenze condivise e i permessi Spotify col testo al 200%. | 4 min 33 s |
| `fy-vetro-senza` | 2.969 su 2.969 senza Soloist, 384 classi, nessuna prova saltata. Manifest conforme, 87 voci. | 26 min 17 s |
| `fy-vetro-con` | 2.968 su 2.969 con Soloist. Un'attesa scaduta nella prova delle cuffie. Manifest conforme, 91 voci. | 31 min 15 s |
| `fy-vetro-con2` | 2.967 su 2.969 con Soloist. È passata la prova precedente. Si sono fermate un'altra prova AirPods e una sul momento in cui il cursore salva la scelta. Manifest conforme, 91 voci. | 20 min 58 s |
| `fy-vetro-con3` | **2.969 su 2.969 con Soloist**, 384 classi, nessuna prova saltata. Manifest conforme, 91 voci. | 16 min 10 s |
| `fy-vetro-senza2` | Richiesta scaduta mentre era in coda, prima di eseguire Gradle. | — |
| `fy-vetro-scrittura` | Senza Soloist, 5 su 5 nella sola classe modificata dopo la suite completa verde. Manifest conforme, 87 voci. | 3 min 18 s |

**Cosa è successo nelle corse da ripetere**

- Nella prima corsa con Soloist la VM ha perso il processo che raccoglieva il risultato. Gradle ha continuato sulla copia temporanea di `70de7da1` con l'engine allo stesso commit del ramo. Ho aspettato che finisse e verificato il registro di Gradle, i risultati JUnit e il rilascio del posto. La copia è stata rimossa.
- In `S25DiscoveryTest` una volta è scaduta l'attesa della coppia preferita (`verifiedPairReturningDuringProbeRetainsPriority`, riga 171). La volta dopo, alla scadenza della verifica dopo un aggiornamento, risultava bloccata la ripresa automatica (`missingEvidenceAfterUpdateExpiresWithoutForgetting`, riga 138). Entrambe erano passate nel terzo tentativo prima delle revisioni. L'esito del nuovo giro è riportato sopra. Non ho modificato quei file.
- In `SharedGlassWriterTest` la scrittura poteva iniziare dopo il tocco ma prima che il test leggesse l'elenco delle azioni. L'ordine era corretto e la prova falliva lo stesso. La prima correzione ha separato i due momenti. Nella revisione la scrittura parte appena viene messa in coda, così la prova vede anche uno scambio nell'ordine delle due operazioni. Il salvataggio nell'app è rimasto identico.
- Nessun errore per il limite `inotify`. Le due suite complete verdi precedenti alle revisioni davano gli stessi risultati per il contrasto e per lo scorrimento. Non ho usato dispositivi né pubblicato pacchetti.
