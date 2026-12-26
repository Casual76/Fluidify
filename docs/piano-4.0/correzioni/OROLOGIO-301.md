# Orologio, tre correzioni per la 3.0.1: 25/12/2026

Ramo `t3/fluidify-301-orologio`, sopra `t3/fluidify-4`. Solo il telefono: `wear/`, `wear-protocol/` e `versionCode` non cambiano.
Sono i difetti 3, 4 e 5 di [TELEFONO-300-OROLOGIO-201.md](TELEFONO-300-OROLOGIO-201.md).

## 1. «Tieni sull'orologio» acceso dal polso

**Riprodotto con album e playlist lunghe:** la prima passata della 2.0.1 non scaricava niente. Un album arriva senza un totale;
una playlist letta in più pagine si crede solo se la lettura dopo è uguale, cioè la notte seguente.

**Adesso.** Lo stato dell'orologio serve solo a sapere che di una raccolta non ha niente, come nella 3.0.0:
- **Album:** il telefono chiede alla discografia dell'artista quanti brani ha l'album. Se il numero è lo stesso, l'elenco è completo
  e il download parte alla prima passata. Se non risponde entro tre secondi o non torna, resta il `total + 1`.
- **Playlist lunga appena tenuta:** dopo la prima lettura il telefono fa ripartire l'orologio 2.0.1 in circa 90 secondi, con una
  richiesta vuota che non cambia niente. Alla seconda passata l'orologio ha già detto di non averne nessun brano, quindi può
  ricevere l'elenco senza perdere niente. Vale anche per i Brani che ti piacciono oltre i 200. Una volta sola per playlist.
- **Playlist lunga già piena** (seconda revisione): la ripartenza le fa ripassare tutte, quindi due letture uguali contano solo se fra la
  prima e la seconda sono passati **almeno dieci minuti**. Quelle più vicine non spostano l'ora della prima. Le letture scritte dalla
  3.0.0, senza ora, valgono come vecchie. Un'ora, come nella prima stesura, era troppo: una playlist che cambia ogni giorno, letta
  due volte a un quarto d'ora, non sarebbe stata creduta mai.
- **Quando la ripartenza non parte:** si decide allo scadere dei 90 secondi, sull'ultima parola dell'orologio. Un telefono appena
  svegliato, come di notte, non ha ancora sentito niente: prima legge quello che l'orologio ha lasciato nel Data Layer. Se lì la
  playlist ha già dei brani, oppure non c'è scritto niente o non si riesce a leggere, si aspetta la notte. Quindi anche il primo
  download in assoluto di un orologio può aspettare la notte, se il suo stato non è ancora arrivato.

**Provato** con una 2.0.1 che ha già i brani e uno stato che non aiuta: nove elenchi incompleti, vecchi o discordi, su album e playlist.
Non sparisce niente.

**Strada scartata:** credere subito a una playlist lunga se due servizi di Spotify danno lo stesso elenco. Era più veloce, ma toglieva
un brano alla prima lettura: due prove già esistenti (`HalfAnswersTest`) sono cadute, e avevano ragione.

**Che cosa resta possibile**
- Se Spotify dà la stessa copia vecchia di una playlist lunga in due letture di fila, i brani aggiunti dopo quella copia spariscono
  dall'orologio finché l'elenco non si aggiorna. Era già così, e ora servono almeno dieci minuti fra le due.
- Una playlist fino a 200 brani arriva in una risposta sola e si crede subito, come nella 3.0.0: una copia vecchia può ancora toglierle
  un brano, e la ripartenza le fa fare una lettura in più. **Limite scelto (26/12):** con due letture anche qui, un brano tolto
  davvero resterebbe sul polso un giro in più, per tutti, per evitare un caso raro.
- Un album da cui Spotify toglie davvero un brano lo perde anche sull'orologio.

**Dove resta lento come nella 3.0.0:** album di artisti vari, edizioni che la discografia non mostra, album oltre i primi 50 di ogni
scaffale dell'artista. Gli orologi con una beta 2.1 non vengono fatti ripartire: per le playlist lunghe aspettano la notte.

## 2. Ora dello spegnimento automatico

Il telefono manda ora attuale più tempo che resta. L'ora resta ferma finché l'orologio del telefono non viene spostato di almeno due
secondi, così lo stato non viene rimandato di continuo. Se qualcuno cambia l'ora col timer acceso, il telefono lo dice subito
all'orologio. Il fuso non conta: si manda un istante, e ogni dispositivo lo scrive nel suo.

Provato leggendo lo stesso messaggio con la 2.0.1, la beta.7 e il codice di oggi. La beta.5 legge questo campo con lo stesso codice
della beta.7 (confrontati i tag).

## 3. Download lasciati in coda dal telefono 2.0.1

Passano nella coda dell'account che era dentro **quando la 2.0.1 è stata sostituita**: la 3.0.0 lo ha già annotato, quindi vale anche
per chi l'ha installata. Lo spostamento è una scrittura sola.
- **Le rimozioni vecchie non partono mai** (seconda revisione): la playlist può essere stata rimessa dal polso, e il telefono non lo sa.
  Chi la vuole togliere lo rifà con un tocco. Se l'ultima parola su una playlist è «togli», non parte nemmeno il «tieni» di prima.
- **Chi passa ora dalla 2.0.1:** partono le playlist da tenere, in ordine, e la qualità.
- **Chi ha già la 3.0.0 e lì ha chiesto altro per l'orologio:** partono solo le playlist da tenere, e non quelle su cui aspetta
  una richiesta più nuova. Rimozioni e impostazioni restano ferme: potrebbero cancellare qualcosa richiesto di nuovo.
- **Restano dove sono:** se è dentro un altro account, se non si sa chi c'era (anche per chi viene dalla beta), se fra le richieste
  ci sono i preferiti di un'altra persona, se il testo non si legge.

**Due casi che non si possono distinguere:**
- due persone sullo stesso telefono già con la 2.0.1, che non cancellava la coda all'uscita: le richieste vanno a chi c'era
  all'aggiornamento, come avrebbe fatto la 2.0.1;
- una playlist chiesta di nuovo e poi tolta con la 3.0.0: può tornare sull'orologio.

## Corse, lette dai file XML

| Corsa | Esito |
|---|---|
| `fy-301-rosso`: prove nuove col codice della 3.0.0 | 34 prove, 8 cadute, almeno due per ogni difetto |
| `fy-301-vicine`, prima della revisione: ponte, download, account, accesso, gateway, aggiornamenti, senza rete | PASS: 79 classi, 509 prove, 0 cadute, 0 saltate |
| `fy-301b-rosso`: processo appena nato, con la regola di prima della revisione | 35 prove, 3 cadute, come devono |
| `fy-301b-vicine`, prima della seconda revisione: le stesse classi vicine | PASS: 79 classi, 514 prove, 0 cadute, 0 saltate |

La corsa rossa ha ancora la prima forma delle prove sulla playlist lunga, prima di scartare l'altra strada; le prove della ripartenza
sono venute dopo. I commit sono stati provati insieme, non uno per uno.

**Seconda revisione (26/12)**, codice `ea4d62c7`: `fy-301-orologio`, 8 classi, 91 prove, 0 cadute, 0 saltate. Controprove sulle stesse
91 prove, tolta una correzione alla volta:

| Tolto | Cadute |
|---|---:|
| Le vecchie rimozioni non partono mai | 4 |
| Di ogni raccolta vale solo l'ultima richiesta | 3 |
| Dieci minuti fra due letture, portati a zero | 4 |
| Dieci minuti fra due letture, portati a un'ora | 2 |
| Orologio del telefono rimesso indietro | 1 |
| Seconda richiesta per una playlist appena tenuta | 2 |

## Serie completa della 3.0.1

Codice `ea4d62c7`, 26/12/2026, stessi gruppi della serie della 3.0.0 ([R39.4](../engine/R39.4.md)) più le classi arrivate dopo.

| Modulo | Con Soloist (classi / prove) | Senza Soloist | 3.0.0 |
|---|---:|---:|---:|
| `:app` | 495 / 4.744 | 495 / 4.744 | 486 / 4.653 |
| `:wear` | 58 / 497 | 58 / 497 | 58 / 491 |
| `:soloist` | 20 / 317 | — | 20 / 317 |
| `:wear-protocol` | 16 / 104 | — | 16 / 104 |
| `:core` | 18 / 70 | — | 18 / 70 |
| **Totale** | **607 / 5.732** | **553 / 5.241** | 598 / 5.635 e 544 / 5.144 |

0 cadute. 1 saltata, la stessa della 3.0.0: `SettingsLookTest.soloistsPageIsThirdWhereThereIsOne`, senza Soloist, perché quella pagina
non c'è. Verdi anche gli APK di debug con Soloist, `checkReleaseManifestComponents` nelle due configurazioni e le 13 prove statiche in Python.
Tutte le classi di prova di `:app` compaiono nei risultati, una volta sola per configurazione.

**Limite:** `:app` ha girato in tre processi. Le classi globali in un processo solo, in ordine mescolato, non sono state rifatte per la 3.0.1.

## Per la 3.0.2
- Confermare le assenze brano per brano, e non l'elenco intero: vale così anche per le playlist che cambiano ogni giorno.
- Non fidarsi all'infinito di «non ho niente di questa playlist» dopo averle già dato dei brani.
- Una playlist svuotata davvero resta sull'orologio.

## Non provato

- La catena intera della ripartenza. La decisione e il messaggio sono provati sul ponte vero, le letture con l'orologio 2.0.1 simulato, ma nella
  prova con due playlist la seconda passata la fa partire la prova, non il messaggio.
- Spotify vero: se la discografia dà il numero giusto. Se non torna non si perde niente, ma l'album resta lento come nella 3.0.0.
  **Da provare con un album e una playlist oltre i 200 brani.**
- Android vero: se la ripartenza parte puntuale con il telefono in tasca. Se tarda, tarda anche il download.
- Due dispositivi veri, e la release con R8.
