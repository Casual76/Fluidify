# Telefono 3.0.0 con orologio ancora alla 2.0.1: 25/12/2026

Ramo `t3/fluidify-correzioni-orologio-201`. Prove sul codice di `db22230c`, poi sulle due correzioni (`fe6cb238`).
«Eseguito»: il messaggio lo scrive il codice di oggi e lo rilegge il codice vero della 2.0.1, valore per valore.

## In breve

- **La 2.0.1 legge tutti i messaggi del telefono 3.0.** Dopo la 2.0.1 sono stati aggiunti solo campi con un valore di riserva.
  Nessun campo tolto o cambiato di tipo, nessun valore nuovo negli enum che la 2.0.1 conosce.
- **Il telefono 3.0 però si comportava male in tre casi.** Due sono corretti (download, uscita dall'account); il terzo (album
  tenuto dall'orologio) va nella 3.0.1.
- Due difetti minori, trovati per strada, restano aperti: l'ora dello spegnimento automatico e le richieste di download lasciate
  in coda dal telefono 2.0.1.

## Messaggio per messaggio

| Messaggio | Come | Esito |
|---|---|---|
| Stato: in ascolto, in pausa, in caricamento, senza brano, dopo la chiusura | eseguito, dal ponte vero con un lettore di prova | uguale: titolo, artista, album, copertina, durata, avanzamento, volume, cuore, casuale, ripeti, brano dopo |
| Stato con Soloist | eseguito | la 2.0.1 vede «telefono», come sempre; il motore è un campo nuovo che ignora |
| Podcast e file del telefono | eseguito | uguale; niente cuore; per un file nessun indirizzo di copertina |
| Brano scaricato | non provato a parte | lo stato non ha un campo che lo dica: è un brano come gli altri |
| Batteria degli AirPods e gli altri campi nuovi, tutti pieni | eseguito (dati di prova, codice di oggi) | ignorati, il resto non cambia |
| Che cosa ne fa l'orologio: ordine degli stati, avanzamento, riavvio, «il telefono suona» | eseguito col codice della 2.0.1 | giusto |
| Conferme riuscite: casuale, ripeti, spegnimento a fine brano | eseguito, telecomando vero della 2.0.1 sul ponte vero | giusto |
| Tutti i motivi di errore, compresi i sei nuovi | eseguito | l'orologio torna allo stato di prima e segnala l'errore |
| Frase mostrata per i motivi nuovi | letto | «Non ha funzionato» |
| Album, artisti, elenco vuoto, motivo di elenco non disponibile | eseguito, dalla libreria vera del telefono | uguale |
| Home e ricerca | eseguita la pagina con ogni tipo di riga e scaffale; non eseguito chi la riempie | uguale |
| Playlist e album: schermo, elenco lungo, vuoto, elenco da scaricare | eseguito | uguale; un elenco incompleto non toglie niente |
| Coda (300 brani, vuota) e dispositivi | eseguito, sul ponte vero | uguale |
| Risposta del cuore, copertine piccole, luce a tempo | confrontata la forma, campo per campo | identica |
| Account: stesso, diverso, uscito | eseguito | giusto (vedi correzione 2) |
| Primo accesso dell'orologio | eseguito | rifiutato con «non disponibile», **non** scambiato per un'uscita (già noto) |
| Saluto e canale degli aggiornamenti | eseguito | collegato |
| Offerta e risposta sugli aggiornamenti | eseguito | uguale |
| Richiesta di download | eseguito | si legge (vedi correzione 1) |
| Chiavi e file dei brani | eseguito | rifiutati (già noto) |
| Percorsi, limiti, versione del protocollo, chiavi delle copertine, capability del telefono | eseguito | identici: in `WearPaths.kt` è cambiato solo un commento |
| Risposta troppo grande, compressa | eseguito | si riapre e si legge intera |
| Impostazioni lasciate in `/phone` | letto | la 2.0.1 non le guarda |

## Difetti

### 1. Download chiesti dal telefono: arrivava solo il primo. Corretto
Il telefono 3.0 aspettava una ricevuta che la 2.0.1 non manda. La prima richiesta arrivava ma restava in testa alla coda e
tornava a ogni saluto; le altre, rimozioni comprese, non partivano. La persona chiedeva due playlist e sull'orologio ne vedeva una;
se la toglieva dall'orologio, tornava. Gravità: alta. Con telefono e orologio alla 2.0.1 non c'era.

**Adesso:** da un orologio sotto il codice 26 la ricevuta non si aspetta. Il 26 (`6ea970e5`) è il primo che la manda.

### 2. L'orologio usciva dall'account per un rifiuto momentaneo. Corretto
Se Spotify rifiuta il token salvato, il telefono 3.0 azzera l'account finché il motore non lo riconferma, e intanto diceva
«uscito». La 2.0.1 cancella la sua credenziale e il telefono 3.0 non può ridargliela: niente ascolto da solo e niente download
fino all'aggiornamento dell'orologio. Gravità: alta, ma raro. Con telefono e orologio alla 2.0.1 non c'era.

**Adesso:** a un orologio sotto il 26, o non ancora sentito, non si dice «uscito» finché la credenziale del motore è sul telefono.
Un'uscita chiesta dalla persona arriva subito; una credenziale tolta entro cinque secondi arriva in quel momento, più tardi al
primo saluto o comando, come con la 2.0.1. Un cambio di account arriva subito.

### 3. «Tieni sull'orologio» acceso dall'orologio, per un album. Aperto, 3.0.1
La prima passata non scarica niente: il telefono non può garantire che l'elenco sia completo, e l'orologio gli dice che tiene
quell'album solo a passata finita (`WearLibrarySource.page`, `total + 1`). Riprova di notte sul caricatore, oppure spegnendo e
riaccendendo l'interruttore. Può capitare anche con playlist lunghe, lette in più pagine (letto, non eseguito). Gravità: media.
Quel `total + 1` impedisce alla 2.0.1 di cancellare musica, quindi non va tolto di fretta. Prova pronta e spenta:
`DIFETTO_unAlbumTenutoDallOrologioSiScaricaSubito`.

### 4. Ora dello spegnimento automatico. Aperto, c'era già con la 2.0.1
`PhoneWearBridge.sleepInfo` manda come ora del giorno un tempo contato dall'accensione del telefono (`SleepTimer.endsAt`):
l'orologio mostra un orario sbagliato. La musica si ferma lo stesso quando deve. Gravità: bassa. Correzione: ora attuale più il
tempo che resta. Riguarda anche l'orologio 3.0, che legge lo stesso campo (letto). Prova pronta e spenta:
`DIFETTO_loSpegnimentoAutomaticoDiceLOraGiusta`.

### 5. Richieste lasciate in coda dal telefono 2.0.1. Aperto, letto e non eseguito
La 2.0.1 le teneva sotto `pending`; la 3.0 legge solo `pending/<account>`. Chi ha chiesto un download con l'orologio lontano e poi
ha aggiornato il telefono deve chiederlo di nuovo. Gravità: bassa. Quelle lasciate in coda dalla 3.0.0 (40) invece partono.

### Da sapere
- Se un brano messo in coda non viene confermato in tempo, la 2.0.1 dice «Non ha funzionato» anche se poi il brano entra (letto).
- Lo stato dei download di un orologio 2.0.1 non compare sul telefono 3.0: manca l'account a cui attribuirlo (letto).

## Controprova

Cinque guasti messi insieme e poi tolti (corsa `fy-t300o201-rosso`): 9 prove cadute, almeno una per ogni guasto.

| Guasto | Prova che cade |
|---|---|
| Campo dell'artista rinominato | `aSongPlayingWithEverything` e altre due |
| Valore nuovo in `LibraryKind` | `everyKindOfRow` |
| `QueueWindow.total` da intero a decimale | `theQueueAndARefusal` |
| Percorso delle conferme cambiato | `theSamePathsLimitsAndVersion` |
| Nome dell'account sostituito | `theSameAccountStaysIn`, `theFirstUpdateFrom201KeepsTheWatchSignedIn` |

Le prove dei difetti 1, 2 e 3 sono cadute sul codice di `db22230c` (corsa `fy-t300o201-3`). Quella del timer, scritta da sola dopo,
non è stata eseguita: a cadere è stato lo stesso confronto dentro la prova del brano (corsa `fy-t300o201-verde`).

## Corse

| Corsa | Esito, letto dai file XML |
|---|---|
| `fy-t300o201-3`, codice di `db22230c` | 22 prove, 4 cadute: i tre difetti e una prova da sistemare (ordine casuale nel banco) |
| `fy-corr201-1`, con le due correzioni | PASS: 26 prove, 0 cadute, 2 saltate apposta |
| `fy-corr201-vicine`: ponte, download, account, accesso, aggiornamenti, senza rete | PASS: 73 classi, 473 prove, 0 cadute, 2 saltate apposta |

Le due saltate sono i difetti 3 e 4. Non eseguite: la serie completa, le prove di `:wear` (compilate, con i file nuovi della 2.0.1)
e la versione con Soloist.

## Che cosa resta scoperto senza un orologio vero

- Il passaggio reale dei messaggi fra due app firmate: consegna, ritardi, orologio che si allontana.
- Le schermate della 2.0.1: è stato eseguito il codice che legge, non quello che disegna.
- I download col Wi-Fi e il loro ripiego dopo il rifiuto del Bluetooth (letti).
- Se Spotify cambia la credenziale del motore a ogni collegamento. Con la correzione 2 non farebbe comunque uscire l'orologio 2.0.1.

Il codice della 2.0.1 aggiunto in `tests/versioni-vecchie/v201` è copiato dal tag; `PezziOrologio.kt` contiene solo estratti, ed è
scritto in cima al file.
