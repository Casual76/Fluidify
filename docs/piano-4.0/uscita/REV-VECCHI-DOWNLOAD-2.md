# Seconda revisione dei «vecchi download», `25d386ac`

## Giudizio: da correggere prima

La regola nuova è giusta, e i casi della prima revisione non perdono più file. Restano però tre strade in cui sparisce un brano che nessuno ha tolto: due bloccano l'uscita, la terza è rara.

Il rimedio per tutte e tre è in [rimedi.diff](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-vecchi-download-2/rimedi.diff). Con quello passano 110 prove dell'autore sul telefono, 44 sull'orologio e cinque mie nuove, che sul ramo cadono tutte.

Ho usato il view model vero e file cancellati davvero, ma nessun telefono, orologio o Spotify vero.

## Blocca l'uscita

**1 · L'orologio cancella brani ancora nella playlist** · grave · eseguito · `DownloadStore.kt:735, 817, 848`
- **Passi:** la playlist è già sull'orologio, 12 brani. Due diventano «non ascoltabili qui» o arrivano senza dati. La persona la scarica anche sul telefono e riapre l'app.
- **Si vede:** al giro dopo l'orologio ne ha 10. Succede con quello nuovo e con quello 2.0.1; la beta.7 legge allo stesso modo (letto).
- **Perché:** il telefono salta i brani senza nome, ma dice lo stesso «elenco intero».
- **Rimedio provato:** il telefono ricorda quegli indirizzi e li manda.

**2 · V-4 non è chiuso** · grave · eseguito · `MainViewModel.kt:5555`
- **Passi:** nella 2.0.1 la prima persona è uscita, col consenso acceso. Si aggiorna e dalla schermata di accesso entra un'altra persona.
- **Si vede:** spariscono gli 8 preferiti della prima che non erano in altre raccolte.
- **Perché:** la protezione scatta solo se i download si leggono mentre non c'è dentro nessuno, e l'app lì non li legge mai. La prova dell'autore li leggeva a mano.
- **Rimedio provato:** una riga.

## Nello stesso giro, se si può

**3 · Playlist cambiata mentre la si legge** · media, rara · eseguito · `Gateway.kt:386`, `I08SpotifyLibrary.kt:48`, `WearLibrarySource.kt:305`
- **Passi:** playlist oltre i 200 brani. Fra una pagina e l'altra qualcuno sposta un brano in cima: il totale non cambia, quel brano non si vede mai e il file si cancella. Basta un gesto; il resoconto parla di un'uscita e un'entrata insieme.
- **Sull'orologio** succede anche quando le sue pagine vengono da due letture diverse. Questo non è dichiarato.
- **Di solito si ripara da sola** alla lettura dopo.
- **Rimedio provato** su telefono e orologio nuovo: rileggere prima di togliere. Un orologio 2.0.1 resta scoperto.

**4 · L'orologio chiede senza fine un brano che non esiste più** · media · nuovo in questo ramo · `WearLibrarySource.kt:332`
- **Si vede:** «11 di 12» per sempre. L'orologio riprova accendendo il Wi-Fi, con attese fino a cinque ore. La playlist, con il telefono vicino, parte dalla rete e non dal disco.
- **Certezza:** elenco e conteggio eseguiti; tentativi, Wi-Fi e partenza letti.
- **Rimedio provato:** l'orologio non aggiunge un brano nuovo senza nome. Va messo insieme al n. 1, che ne manda di più.

## Può aspettare

| n. | Che cosa succede | Stato |
|---|---|---|
| 5 | Un album tenuto da un orologio 2.0.1 o beta.7 non scarica niente fino alla notte in carica o all'aggiornamento | Lettura eseguita, attesa letta |
| 6 | Un brano senza nome, già sul telefono per un'altra raccolta, non viene segnato nella nuova. Tolta la prima, il file va via | Rimedio provato |
| 7 | Due copie dello stesso brano, lette con la chiave personale: una esce | Rimedio provato |
| 8 | Voce vuota ed elenco vecchio del motore: se i numeri tornano, il brano si cancella | Risposte costruite; rimedio proposto, non provato |
| 9 | Stessa pagina due volte, nei Piaciuti o con la chiave personale: l'elenco passa per intero | Risposte costruite; rimedio solo per la chiave, non provato |
| 10 | Brano tenuto sotto l'indirizzo di riserva: si cancella e si riscarica. Con «Solo su Wi-Fi» manca fino al Wi-Fi | Eseguito, nessun rimedio |
| 11 | «Rimuovi tutti» lascia i pezzi dei download a metà. C'era già (letto) | Eseguito |

## I rilievi di prima

| Rilievo | Stato |
|---|---|
| V-1 | Chiuso per tutta la sua tabella; resta il n. 3 |
| V-2 | Chiuso per elenchi a metà e vuoti; restano i n. 1 e 3 |
| V-3 | Chiuso: niente di tolto apposta ritorna o si riscarica |
| V-4 | **Non chiuso** (n. 2) |
| V-5, V-6, V-8 | Chiusi, rieseguiti |
| V-7, V-9 | Aperti, come dichiarato |
| V-10, V-11 | Chiusi (letto). V-10 non ha una prova |

## Che cosa ho provato a rompere senza riuscirci

- **Tutte le cancellazioni,** Kotlin e Rust, telefono e orologio: nessuna parte da un elenco della rete saltando la regola. Cambio di qualità, spazio pieno e uscita dall'account non tolgono brani finiti (letto).
- **2.200 sequenze a caso:** undici modi di rispondere male, app uccisa, disco pieno, due account, letture arrivate tardi. Due cadute, tutte e due il n. 6. Con le letture buone, alla fine i brani nuovi arrivano e quelli tolti se ne vanno.
- **245 giornate** col view model e i due orologi: nessun brano perso. Il n. 1 l'ho trovato leggendo.
- **Le prove della prima revisione:** 600 sequenze e 273 fra uccisioni e dischi pieni, nessuna caduta.
- **Elenchi falsi scoperti bene:** totale zero, mancante o cambiato fra le pagine, pagina ripetuta in una playlist, fine anticipata, brano aggiunto in cima.
- **Il rovescio:** con podcast, file locali, brani non ascoltabili e una voce morta la playlist si aggiorna. Lo spazio cresce solo nei casi già dichiarati.
- **Versioni miste:** il «totale più alto di uno» non arriva alle schermate. Un orologio nuovo con un telefono vecchio aggiunge e non toglie (letto).
- **Due persone,** consenso acceso e spento, rientro della prima: le sole perdite sono quelle del n. 2.
- **Elenco sparito:** ritrovati tutti i brani; «Rimuovi tutti» toglie anche quelli senza scheda.
- **Oltre 2.000 brani:** non eseguito.

**Col rimedio:** 900 sequenze senza cadute. Aggiungendo apposta i n. 3 e 9, restano 2 cadute su 600; sul ramo erano 11 su 500.

## Difetti rimessi

Ne ho rimessi 56 e le prove dell'autore ne vedono 43. La regola di prima fa cadere 11 prove.

Il buco più importante è l'orologio che salta la regola (`WatchDownloadFiles.kt:107`): nessuna prova se ne accorge, perché usano tutte elenchi interi. Gli altri sono nel rapporto.

## Dove sono le cose

- Rapporto completo: [REV-VECCHI-DOWNLOAD-2.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-VECCHI-DOWNLOAD-2.md)
- Prova da mettere subito nel progetto, con Gradle: [SongsStillThereTest.kt](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-vecchi-download-2/prove/SongsStillThereTest.kt)
- Comandi per rilanciare tutto: [LEGGIMI.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-vecchi-download-2/prove/LEGGIMI.md)

Nella copia comune ho fatto solo `git fetch`. Le copie grandi le ho tolte.

---

**Orchestratore (24/12 sera):** 1, 2, 3, 4, 6, 7 e 11 all'autore; 8, 9 e 10 se di poche righe; 5 nei limiti. Poi rilettura della sola differenza e unione.
