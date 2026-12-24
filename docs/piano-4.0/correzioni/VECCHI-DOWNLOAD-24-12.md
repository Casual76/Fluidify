# I brani scaricati con la 2.0.1: correzioni del 24 dicembre 2026

Ramo `t3/fluidify-vecchi-download-24-12`, partito da `ff2b7559`. Blocca l'uscita della 3.0. Parte dal rimedio del revisore
(`rev-aggiornamento/rimedio-download.diff`), riletto e completato.

**Il difetto.** La 2.0.1 teneva i download senza dire di quale account fossero. La versione nuova li metteva da parte e
chiedeva: finché non si rispondeva non si vedeva e non si sentiva niente, senza rete la domanda non arrivava nemmeno, e
chi rispondeva di sì riceveva delle copie ferme, accanto alle playlist vere.

## Che cosa cambia

| Chi | Adesso |
|---|---|
| Dalla 2.0.1, un account | Nessuna domanda. Alla prima apertura, anche in modalità aereo, i brani sono nelle loro playlist, si suonano, e le playlist continuano ad aggiornarsi. «Tieni offline i Brani che ti piacciono» resta acceso se lo era, sempre con «Solo su Wi-Fi» |
| Nessuno dentro | I brani aspettano. Vanno al primo account che entra |
| Dalla beta.7, «Più tardi» o nessuna risposta | Come dalla 2.0.1, ma i vecchi «Brani che ti piacciono» sono una raccolta a parte: nella beta possono essere passate più persone, e non si sa di chi siano |
| Dalla beta.7, già risposto | Le copie tornano playlist vere. Se una playlist era stata riscaricata resta una sola, a meno che la copia vecchia abbia brani in più: allora restano tutte e due |
| Un altro account ha già download suoi | Unico caso con la domanda, una volta sola. «Più tardi», o un tocco fuori, vale per sempre, anche se la rete va e viene o si riapre l'app |
| Chi ha detto «Più tardi» | Impostazioni, Riproduzione: «Download di prima dell'aggiornamento», quanti brani e quanto occupano. Toccando torna la domanda |

La domanda è di due frasi nelle otto lingue: «Di chi sono questi download?», «Erano già sul telefono prima
dell'aggiornamento. Vuoi metterli nell'account di Alba?». Senza un nome vero dice «nell'account con cui sei entrato»: il
codice dell'account non si vede più. Via anche la frase «Non partiranno nuovi download», che non era vera.

**Brani che ti piacciono.** Se il consenso era spento ma i brani c'erano, restano come raccolta a parte: rimessi al loro
posto, la prima sincronizzazione li avrebbe cancellati. Se era acceso, passa a un account solo; il prossimo che entra parte da spento.

## Che cosa mancava nel rimedio

| Caso | Che cosa succedeva | Adesso |
|---|---|---|
| Memoria piena alla prima apertura | L'elenco nuovo non si poteva scrivere e non si vedeva niente | Si vede e si suona tutto; l'elenco si scrive quando c'è posto |
| App chiusa fra la scrittura dell'elenco e quella del consenso | Alla riapertura i brani che ti piacciono sarebbero stati cancellati | Il consenso si controlla di nuovo a ogni avvio |
| Consenso acceso, niente ancora scaricato | Si perdeva | Resta |
| Elenco della 2.0.1 rovinato | I download restavano bloccati per sempre | I brani si ritrovano dalle loro schede (vedi sotto) |
| 2.0.1 chiusa mentre sostituiva il suo elenco | Quello buono, lì accanto, non si guardava | Si usa |
| Brani nell'elenco ma di nessuna playlist | La prima pulizia li cancellava | Vanno fra i brani singoli |
| La rete cade mentre si legge la domanda | La domanda spariva, o la risposta non valeva | Resta, e la risposta vale |

## Dopo la revisione: quando un brano può sparire

**La regola, in un posto solo** (`songsAfterReading`, in `wear-protocol`, usata da telefono e orologio): un brano esce da una
raccolta, e il suo file si cancella, solo se l'elenco letto è **intero** e il brano non c'è. Un elenco non intero può solo
aggiungere brani. Un elenco vuoto non dice niente.

**Un elenco di più pagine deve arrivare uguale due volte di fila** (`TrackList.sure`). Se la playlist cambia fra una pagina e l'altra, un brano
spostato può non stare in nessuna delle due col totale giusto. I brani nuovi entrano subito, quelli tolti escono alla seconda lettura uguale.

**Quando un elenco è intero** (`TrackList.whole`):

| Da dove arriva | Serve | Può togliere brani? |
|---|---|---|
| Lettura normale, playlist e Brani che ti piacciono | Tutte le pagine, nessuna ripetuta; voci arrivate uguali al totale che Spotify dichiara in ogni pagina, contando podcast e file locali; un indirizzo per ogni voce | Sì, se intero |
| La stessa, con voci senza indirizzo | In più, gli indirizzi del motore: tanti brani quanti ne risultano di qua, e quelli già noti nello stesso ordine. Così si sa quali sono le voci vuote | Sì, se tornano i conti e alla seconda lettura uguale, perché il motore può essere rimasto indietro. Per i Piaciuti il motore non risponde, quindi no |
| Chiave personale | Come la prima riga. Una voce vuota o senza indirizzo, o una pagina ripetuta: non è intero | Sì, se intero |
| Motore (`contextTrackUris`): album, artisti, playlist quando il resto non risponde | Non dichiara un totale, quindi manca con che cosa confrontarlo | **Mai** |
| Pagina tenuta in memoria, elenco 2.0.1 già sul telefono | Possono venire da una risposta a metà | **Mai** |

Un brano «non ascoltabile qui» o senza titolo ha il suo indirizzo: è nell'elenco e resta. Lo stesso brano con un altro indirizzo,
quando Spotify dice qual è, non viene scaricato due volte. Se non lo dice, il file vecchio resta finché quello nuovo non è arrivato (si riconoscono da titolo
e artista). Un brano senza nome già sul telefono per un'altra raccolta è anche di questa, e resta quando si toglie la prima.

**Dal lato delle cancellazioni.** Un file va via solo da `pruneOrphans` e `clearAll`. Un brano lascia una raccolta in quattro punti:
`refreshOwner` (la regola), `removeSingle` e `removeOwner` (li chiede la persona, o spegne «Tieni offline i Brani che ti piacciono»),
`forgetOwners` («Elimina tutti i download», che adesso toglie anche i pezzi rimasti a metà). Tenere di nuovo una raccolta, anche di un artista, adesso aggiunge e basta.

**Orologio.** Il telefono manda tutti gli indirizzi, anche dei brani senza titolo, e dice se l'elenco è intero.
- Orologio nuovo: se non lo è, aggiunge e non toglie. Vale anche con un telefono ancora alla 2.0.1, che non lo dice mai.
- **«Intero» vale per l'elenco che si consegna, non per quello che si è letto.** Se anche il telefono tiene la raccolta, manda pure gli indirizzi dei brani
  che non ha perché arrivati senza nome. Prima li saltava dicendo «è tutto», e l'orologio li cancellava.
- Tutte le pagine di una richiesta vengono dalla stessa lettura. Quello che apre intanto una schermata è a parte.
- L'orologio nuovo non cerca un brano che Spotify non dà più: ci avrebbe riprovato per sempre. Se ha già il file, resta.
- Orologio 2.0.1 o beta: il totale mandato è più alto di uno, e il suo codice scarta l'elenco senza toccare niente. Se dichiara di non avere
  ancora niente di quella raccolta, il totale è quello giusto e la scarica. Le pagine aperte dal polso ricevono i dati di prima.

**Elenco della 2.0.1 sparito o rovinato.** I brani si ritrovano dalla scheda che il motore tiene accanto a ogni file, vanno in «Brani scaricati»
e lo si dice una volta: «Ho ritrovato 300 brani scaricati. Sono in Brani scaricati.». Rispetto al rimedio del revisore:
- elenco buono ma vecchio: i brani che voleva e che sono arrivati dopo si vedono; quelli che non voleva no, sono contati e basta;
- brani che la 2.0.1 aveva cancellato, ma che un elenco vecchio nomina ancora: non si riscaricano, e non torna la playlist che aveva solo quelli.
  Si riconoscono perché mancano sia il file sia la scheda, e solo una cancellazione toglie tutti e due;
- la riga in Impostazioni è «Vecchi download non riconosciuti» e non «senza titolo»: qualcuno un titolo ce l'ha.

**Gli altri rilievi**

| | |
|---|---|
| V-4 | Alla prima partenza della versione nuova, prima che si possa entrare, si scrive chi era dentro (`noBackupFilesDir/spotify-who-was-there`, solo un codice). Se chi entra poi non è quello, i vecchi cuori restano come raccolta a parte, accanto ai suoi. Non dipende da che cosa finisce prima. Si scrive prima dello stato dell'accesso: se l'app muore in mezzo, all'avvio dopo si sa ancora chi era e che si viene dalla 2.0.1. Se prima c'era la beta non si dà per certo nessuno. Vale anche se rientra la stessa persona: vede due raccolte, ma non si riscarica niente |
| V-5 | «Più tardi» vale per chi l'ha detto; al prossimo si chiede |
| V-6 | Con zero brani la domanda non arriva |
| V-8 | Chi ha già un suo elenco di ricerche, anche vuoto, lo ritrova com'è |
| V-10 | Android Auto legge l'elenco prima di rispondere |
| V-11 | L'avviso si intitola «Chiave personale» e dice il motivo |
| V-7, V-9 | Lasciati, nei limiti |

## Limiti

- Chi aveva perso l'elenco **passando alla beta.7** non lo ritrova: lì un elenco vuoto può voler dire «li ho tolti io». I file non si cancellano.
- **Piaciuti con una voce vuota per sempre:** quelli nuovi arrivano, ma un cuore tolto non libera il file finché quella voce resta. Lo stesso vale per una
  playlist se nemmeno il motore sa dire qual è.
- **Playlist o Piaciuti di più pagine:** un brano tolto esce dai download dopo due letture uguali, non subito.
- **Playlist di più pagine che cambia ogni giorno,** letta una volta al giorno e mai aperta: due letture non sono mai uguali e i brani tolti si accumulano, sul
  telefono e sull'orologio (nella prova del revisore 850 invece di 250 in 60 giorni). Aprirla una volta mentre sta ferma li toglie. Per dopo l'uscita, il rimedio più
  semplice: invece dell'impronta di tutto l'elenco, ricordare per ogni raccolta quali brani mancavano all'ultima lettura intera, e togliere solo quelli
  che mancano anche a questa. Sul telefono sono poche righe in `readingOf`. Per il polso il conto va fatto sull'orologio, che sa che cosa ha: quello alla 2.0.1 resta com'è.
- **Una copia vecchia ma coerente, in una pagina sola,** passa per buona alla prima lettura: da qui non si riconosce.
- **Brano tenuto sotto l'indirizzo di riserva:** se quello vero arriva senza nome, o con l'artista scritto diverso, il file va via subito.
- **Album e artisti** non perdono mai brani da soli.
- **Brani con due indirizzi** (la chiave personale dà la copia del proprio Paese): se il telefono tiene la raccolta e ce n'è uno, dal polso non si toglie niente.
- **Album tenuto da un orologio 2.0.1 o beta:** la prima lettura viene scartata. Si scarica alla lettura dopo (di notte in carica), o aggiornando l'orologio.
- **Orologio 2.0.1 o beta** con una raccolta già scaricata e un elenco mai intero: non perde niente, ma non riceve i brani nuovi finché non si aggiorna.
  Con un elenco intero prova anche i brani che Spotify non dà più, e ci riprova.
- **Memoria piena**, account cambiato e app riaperta (V-7): i brani vanno al secondo, perché l'attribuzione non si era potuta scrivere.
- **Copia della beta fissata in alto** (V-9): la playlist vera va fissata di nuovo.
- **Testo al 200%:** l'avviso mostra due righe, il resto si legge toccandolo. Succede a tutti gli avvisi, lo decide l'engine.

## Da sapere

- Se dopo l'aggiornamento si entra con un account **diverso** da quello di prima, senza che nessuno abbia download suoi, i
  brani vanno a lui: la 2.0.1 non scriveva di chi fossero.
- I brani tolti davvero da una playlist su Spotify escono anche dai download, come nella 2.0.1.

## La stessa correzione da sola sulla 2.0.1 (solo stima)

Si può fare. Per non perdere file bastano circa **9 file e 150-200 righe**, più le prove: sul telefono `GatewayTracks`, `PlaylistContents`, `SavedTracks`,
`Gateway`, `SpotifyBackend`, `MainViewModel` e `DownloadStore`; per l'orologio basta il totale mandato dal telefono (`WearLibrarySource`), senza aggiornare
l'orologio. Un nono punto è il file temporaneo dell'elenco (`DownloadStore.save`): un salvataggio per volta, una decina di righe. Il recupero dalle schede non serve
lì. Va rifatto a mano: quei file sono cambiati troppo per portare la modifica così com'è.

## Chiave personale, ricerche e gli altri difetti bassi

| | Prima | Adesso |
|---|---|---|
| **Chiave personale della 2.0.1** | Si fermava, e lo diceva solo Impostazioni, Account | Alla prima rete l'app chiede a Spotify di chi è. Se è dello stesso account resta collegata, con nome e foto. Se è di un altro, o Spotify rifiuta di dirlo, non si usa e lo si dice una volta, con «Accedi di nuovo». Se manca la rete non si dice niente e si richiede alla lettura successiva |
| **Protezione** | | Finché la risposta non è scritta la chiave serve solo a chiedere di chi è. Anche nome e foto salvati dalla 2.0.1 aspettano: li aveva letti quella chiave, che poteva essere di un altro account. Qui il rimedio del revisore li mostrava subito |
| **Ricerche recenti** | Sparivano | Vanno al primo account che entra, una volta. Se qualcuno ha già un suo elenco restano da parte |
| **Molti brani** | Leggere e scrivere l'elenco teneva fermo chi chiede quale account è dentro, schermate comprese | Lettura, controllo dei file e scrittura stanno fuori da quel blocco e dal filo principale |
| **APK dell'aggiornamento** | Circa 20 MB lasciati nella memoria temporanea a ogni aggiornamento | Tolto al primo avvio della versione nuova |
| **Ordine dei brani** | Torna quello di Spotify | **Lasciato.** L'ordine unico della 2.0.1 oggi non esiste più: rimetterlo a tutte le playlist è una scelta di Alessio, già segnata come aperta in `PreferencesStore.unsortedOrder`. Il valore vecchio è conservato; va detto nelle note |

## Dove

`data/DownloadStore.kt` (`load`, `settle`, `takeLegacy`, `bringBack`, la domanda), `data/DownloadSettingsStore.kt`
(`adoptOldConsent`), `SquareApplication.kt`, `playback/PlaybackService.kt` (l'elenco è letto prima di darlo al motore),
`ui/MainViewModel.kt`, `ui/RootMenus.kt`, `ui/downloads/LegacyDownloadsChoice.kt`, `ui/settings/SettingsScreen.kt`,
`ui/SquareApp.kt`, `res/values*/account_local_data_strings.xml`. Per gli elenchi `wear-protocol/…/logic/KeptSongs.kt` (la regola), `data/TrackList.kt`,
`data/Gateway.kt` (`readAll`), `data/GatewayTracks.kt`, `backend/SpotifyBackend.kt` (`songsIn`), `wear/WearLibrarySource.kt`; sull'orologio
`downloads/CompleteTrackList.kt` e `WatchDownloadFiles.kt`. Per la chiave `auth/WebApiAccount.kt` (`verifyKept`),
`auth/TokenStore.kt`, `auth/SpotifyOAuth.kt`, `ui/MainViewModel.kt` (`verifyKeptKey`); per le ricerche `data/SearchHistoryStore.kt`.

## Come si prova da una 2.0.1 vera

La `.e4` non serve: è un'altra app e non vede i dati della 2.0.1. Serve il pacchetto `dev.pampa.fluidify`, con la **stessa
firma** nelle due versioni, o Android rifiuta l'aggiornamento.

**Quale telefono.** La 2.0.1 pubblica e la build di rilascio hanno solo la parte ARM a 64 bit. Va bene un telefono, o un
emulatore ARM (su un Mac con Apple Silicon o su Linux ARM). Su un emulatore x86 servono le due versioni compilate da qui
col tipo `dev` (`:app:assembleDev`), firmate con la stessa chiave: una dal tag `stable-fluidify-v2.0.1`, una da questo ramo.

**Attenzione: non sul Fluidify che si usa ogni giorno.** L'aggiornamento non si può annullare senza disinstallare, e disinstallando si
perdono accesso e download.

1. Installare la 2.0.1 pubblica (`fluidify-2.0.1.apk` dalla release `stable-fluidify-v2.0.1`): `adb install fluidify-2.0.1.apk`.
2. Entrare con Spotify. Scaricare una playlist di 10-20 brani, due brani singoli, e in Impostazioni accendere
   «Tieni offline i Brani che ti piacciono» (meglio un account con pochi cuori). Aspettare che finiscano. Segnare quanti sono, in Impostazioni.
3. Modalità aereo, Wi-Fi spento. Chiudere l'app dai Recenti.
4. Aggiornare sopra, senza disinstallare: `adb install -r fluidify-3.0.0.apk`. Deve rispondere `Success`.
5. Aprire, sempre in modalità aereo. **Atteso:** nessuna domanda; la playlist è in Libreria una volta sola, col segno
   dei brani scaricati; in Impostazioni lo stesso numero di prima; brani della playlist, singoli e cuori si suonano;
   «Tieni offline i Brani che ti piacciono» è ancora acceso.
6. Chiudere dai Recenti e riaprire, ancora in modalità aereo: uguale.
7. Togliere la modalità aereo. Aspettare un minuto. **Atteso:** nessun doppione, stesso numero di brani. Aggiungere un
   brano a quella playlist da Spotify, riaprirla in Fluidify: il brano arriva e si scarica (in Wi-Fi, se c'è «Solo su Wi-Fi»).
   Se nella 2.0.1 c'era la chiave personale: in Impostazioni, Account, è collegata senza aver fatto niente, e in Home tornano nome e foto.
   In Cerca ci sono le ricerche recenti di prima, anche senza rete.
8. Uscire dall'account in Impostazioni e rientrare con lo stesso: i brani tornano. Con un secondo account non si vedono, e non c'è domanda.

**Poi, dal più importante** (dallo stesso punto 2; su un emulatore si salva lo stato lì e ci si torna ogni volta):

1. **Rete che balla.** 2.0.1 senza chiave personale, playlist da 300 brani scaricata. Aggiornare, aprire, e per due minuti togliere e rimettere la rete,
   anche aprendo la playlist. In Impostazioni il numero dei brani non deve mai scendere.
2. **Modalità aereo:** i passi 3-7 qui sopra. Conta soprattutto che i brani **si sentano**: al PC non si può provare.
3. **Orologio.** Tenere sull'orologio un album e una playlist, poi la prova 1 sul telefono: l'orologio non perde brani. Da provare con l'orologio già aggiornato
   e, prima, con l'orologio ancora alla 2.0.1. Poi togliere un brano dalla playlist su Spotify con la rete buona: dopo un po' sparisce anche dal polso.
4. **Elenco sparito.** Serve una build di prova della 2.0.1 in cui si possa cancellare `files/downloads/index.json` (`adb shell run-as`), poi l'aggiornamento.
   Deve dire una volta quanti brani ha ritrovato, stanno in «Brani scaricati» e devono suonare.
5. **Chiusura forzata** nei primi secondi dopo l'aggiornamento, con 1.000 o più brani: riaprendo c'è tutto.
6. **Chiave personale vera:** resta collegata da sola, con nome e foto. Con la chiave di un altro account compare «Chiave personale» con il motivo, una volta.

Altri casi, se c'è tempo:

- **Nessuno dentro:** uscire dall'account nella 2.0.1, aggiornare, aprire, entrare con la rete. I brani compaiono dopo l'accesso, senza domanda. I vecchi cuori sono una raccolta a parte.
- **Download a metà:** avviare una playlist lunga e chiudere l'app a metà. Dopo l'aggiornamento i brani già arrivati ci sono; con la rete arrivano gli altri.
- **Memoria piena:** prima di aggiornare riempire il telefono lasciando il minimo per installare. I brani si vedono lo stesso.
- **Android Auto** come prima cosa aperta dopo l'aggiornamento: c'è «Download».
- **La domanda:** serve la beta.7 (`beta-fluidify-v2.1.0-beta.7`) fra le due. Dalla 2.0.1 aggiornare alla beta con l'account A, rispondere «Più tardi», uscire,
  entrare con B, scaricare una playlist, uscire, rientrare con A, aggiornare alla 3.0. Arriva la domanda col nome di A. «Più tardi»: non torna né togliendo e
  rimettendo la rete né riaprendo. In Impostazioni, Riproduzione, c'è la riga coi brani in attesa; toccandola torna la domanda; «Mettili qui» li fa comparire.

Se qualcosa manca, prima di toccare altro: `adb logcat -d -s DownloadStore DownloadSettings` e una foto della riga in Impostazioni.

## Prove

- **Corsa larga** con dentro `t3/fluidify-4` (R39.2): 2.304 prove, 0 cadute. Telefono 2.055 (dati, accesso, download, lettori di Spotify,
  pagine, Libreria, playlist, Impostazioni, riproduzione, parte dell'orologio), orologio 145, protocollo 104, più `AppStringsTest` e
  `checkReleaseManifestComponents`. La serie completa non l'ho fatta.
- **Elenchi letti male** (`ui/offline/HalfAnswersTest`, col view model vero e il motore finto che adesso **cancella davvero**): otto modi in cui Spotify può
  lasciare fuori qualcosa (senza dati, non ascoltabili qui, «finito» prima del totale, pagina vuota, rete che cade a metà, motore che legge quattro titoli o
  nessuno, elenco vuoto), ognuno al primo avvio dopo la 2.0.1, al secondo, aprendo la playlist, e su orologio nuovo e vecchio con playlist, album e
  Piaciuti. Nessun file perso. La prova contraria: un brano tolto davvero se ne va, anche con un podcast e un file locale nella playlist.
  Una playlist con una voce morta per sempre continua ad aggiornarsi.
- **Secondo giro:** playlist che cambia fra una pagina e l'altra, brani senza nome visti dall'orologio nuovo e 2.0.1, seconda persona dalla schermata di accesso,
  copia in memoria a metà, artista tenuto di nuovo, Android Auto per primo, indirizzo cambiato, pezzi a metà. Le cinque prove del revisore
  (`SongsStillThereTest`) sono nel progetto; anche le altre sue passano tutte.
- **Difetti rimessi uno per volta:** 72 (i 56 del revisore e 16 su questo giro). Alla prima passata le prove ne vedevano 67; con quelle aggiunte dopo li vedono
  tutti. Le sette prove entrate dopo la corsa larga sono passate con le vicine: 131, 0 cadute.
- **Terzo giro:** 416 prove vicine (telefono 362, orologio 54), 0 cadute. Rimessi i difetti, ognuna delle prove nuove cade. Il passaggio 2.0.1, beta.7, oggi
  è provato anche col codice vero dei download della beta: dentro la stessa persona, un'altra o nessuno, nessun file perso.
- **La regola** ha le sue prove in `KeptSongsTest` (protocollo), `TrackListTest` (che cosa rende intero un elenco, strada per strada) e `CompleteTrackListTest` (orologio).
- **A caso:** `OldDownloadsTest` (150 sequenze, adesso anche con elenco sparito, rovinato, rimasto nel file temporaneo o vecchio, brani di nessuna playlist, schede mancanti) e
  `OldDownloadsPhoneTest` (12 giornate, sempre dalla schermata di accesso, con Spotify che risponde a metà, playlist che cambia mentre la si legge e un brano tolto
  davvero): si contano i file sul disco e i brani su due orologi, uno nuovo e uno 2.0.1. Con numeri più larghi: 2.100 sequenze e 200 giornate, 0 cadute.
- **Coi dati scritti dal codice vero della 2.0.1:** le prove del revisore `RimedioProva`, `Ritrovati`, `Telefono` e `Orologio`.
- **Le tre che mancavano:** il «no» ai cuori detto nella beta, i codici 4xx sulla chiave, i brani dati al motore senza schermate aperte.
- **Disegnate e guardate:** l'avviso e la riga in Impostazioni, chiaro e scuro, telefono stretto, testo al 200%, otto lingue coi plurali.
- **Non provato:** telefono, orologio, suono, Spotify vero, APK firmato. Le risposte a metà le abbiamo costruite noi: quanto spesso arrivino non si sa.
