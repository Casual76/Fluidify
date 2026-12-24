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
| Dalla beta.7, «Più tardi» | Come dalla 2.0.1 |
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
| Elenco della 2.0.1 rovinato | I download restavano bloccati per sempre | Si riparte da un elenco vuoto, come faceva la 2.0.1, e l'app lo dice. I file restano sul telefono |
| 2.0.1 chiusa mentre sostituiva il suo elenco | Quello buono, lì accanto, non si guardava | Si usa |
| Brani nell'elenco ma di nessuna playlist | La prima pulizia li cancellava | Vanno fra i brani singoli |
| La rete cade mentre si legge la domanda | La domanda spariva, o la risposta non valeva | Resta, e la risposta vale |

## Da sapere

- Se dopo l'aggiornamento si entra con un account **diverso** da quello di prima, senza che nessuno abbia download suoi, i
  brani vanno a lui: la 2.0.1 non scriveva di chi fossero. Poi le playlist e i cuori seguono il suo Spotify, come già
  nella 2.0.1, quindi con il consenso acceso i cuori di prima vengono sostituiti dai suoi.
- Lo stesso vale per i brani tolti da una playlist su Spotify: escono anche dai download, come nella 2.0.1.
- Con l'elenco della 2.0.1 rovinato i file restano ma non si sa più che brani siano: occupano spazio finché non si
  cancellano i dati dell'app.

## Chiave personale, ricerche e gli altri difetti bassi

| | Prima | Adesso |
|---|---|---|
| **Chiave personale della 2.0.1** | Si fermava, e lo diceva solo Impostazioni, Account | Alla prima rete l'app chiede a Spotify di chi è. Se è dello stesso account resta collegata, con nome e foto. Se è di un altro, o Spotify rifiuta di dirlo, non si usa e lo si dice una volta, con «Accedi di nuovo». Se manca la rete non si dice niente e si richiede alla lettura successiva |
| **Protezione** | | Finché la risposta non è scritta la chiave serve solo a chiedere di chi è. Anche nome e foto salvati dalla 2.0.1 aspettano: li aveva letti quella chiave, che poteva essere di un altro account. Qui il rimedio del revisore li mostrava subito |
| **Ricerche recenti** | Sparivano | Vanno al primo account che entra, una volta, dopo quelle già fatte nella beta. Se un altro account ha già ricerche sue restano da parte |
| **Molti brani** | Leggere e scrivere l'elenco teneva fermo chi chiede quale account è dentro, schermate comprese | Lettura, controllo dei file e scrittura stanno fuori da quel blocco e dal filo principale |
| **APK dell'aggiornamento** | Circa 20 MB lasciati nella memoria temporanea a ogni aggiornamento | Tolto al primo avvio della versione nuova |
| **Ordine dei brani** | Torna quello di Spotify | **Lasciato.** L'ordine unico della 2.0.1 oggi non esiste più: rimetterlo a tutte le playlist è una scelta di Alessio, già segnata come aperta in `PreferencesStore.unsortedOrder`. Il valore vecchio è conservato; va detto nelle note |

## Dove

`data/DownloadStore.kt` (`load`, `settle`, `takeLegacy`, `bringBack`, la domanda), `data/DownloadSettingsStore.kt`
(`adoptOldConsent`), `SquareApplication.kt`, `playback/PlaybackService.kt` (l'elenco è letto prima di darlo al motore),
`ui/MainViewModel.kt`, `ui/RootMenus.kt`, `ui/downloads/LegacyDownloadsChoice.kt`, `ui/settings/SettingsScreen.kt`,
`ui/SquareApp.kt`, `res/values*/account_local_data_strings.xml`. Per la chiave `auth/WebApiAccount.kt` (`verifyKept`),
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

**Varianti, dallo stesso punto 2** (su un emulatore si salva lo stato lì e ci si torna ogni volta):

- **Nessuno dentro:** uscire dall'account nella 2.0.1, aggiornare, aprire, entrare con la rete. I brani compaiono dopo l'accesso, senza domanda.
- **Download a metà:** al punto 2 avviare una playlist lunga e chiudere l'app a metà. Dopo l'aggiornamento i brani già
  arrivati ci sono; con la rete arrivano gli altri.
- **Memoria piena:** prima del punto 4 riempire il telefono lasciando il minimo per installare. I brani si vedono lo stesso.
- **La domanda:** serve la beta.7 (`beta-fluidify-v2.1.0-beta.7`) fra le due. Dalla 2.0.1 aggiornare alla beta con
  l'account A, rispondere «Più tardi», uscire, entrare con B, scaricare una playlist, uscire, rientrare con A, aggiornare alla 3.0. Arriva
  la domanda col nome di A. «Più tardi»: non torna né togliendo e rimettendo la rete né riaprendo. In Impostazioni,
  Riproduzione, c'è la riga coi brani in attesa; toccandola torna la domanda; «Mettili qui» li fa comparire.

Se qualcosa manca, prima di toccare altro: `adb logcat -d -s DownloadStore DownloadSettings` e una foto della riga in Impostazioni.

## Prove

- **Corsa larga** (dati, accesso, download, pagine senza rete, Libreria, Impostazioni, orologio lato telefono, `AppStringsTest`,
  `checkReleaseManifestComponents`): 818 prove, 0 cadute. La serie completa non l'ho fatta.
- **Prove nuove:** `data/OldDownloadsTest` (19, con 150 sequenze a caso di chiusure prima e dopo la scrittura, memoria piena, due
  account, uscite, rete e domanda), `ui/offline/OldDownloadsPhoneTest` (7, col view model vero e 12 giornate a caso),
  `ui/offline/KeptKeyPhoneTest` (4), `ui/settings/OldDownloadsUiTest` (7), due in `auth/I10WebApiIdentityTest`.
- **Coi dati scritti dal codice vero di 2.0.1 e beta.7:** le 12 prove del revisore passano tutte. Con 2.000 brani la prima
  apertura legge in 224 ms sul PC, le successive in 41-48, fuori dal filo principale.
- **Prove vecchie riscritte:** le sette dei download e quella delle ricerche. Resta fissato che i dati di un account non passano a un altro.
- **Non provato:** telefono, suono, Spotify vero (anche la sua risposta sulla chiave), APK firmato.
