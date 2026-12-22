# Seconda revisione dell'orologio, fino a `6000f697`

Copia: [REV-OROLOGIO-2.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-OROLOGIO-2.md) (contiene anche i testi delle prove per i punti 1, 2 e 4)

Sola lettura. **Non ho eseguito prove**: niente Gradle, niente dispositivi. «Certo» vuol dire certo leggendo il codice, comprese le librerie Wear usate dal progetto. Le unioni le ho fatte in una copia temporanea.
Abbreviazioni: `W/` = `wear/src/main/java/dev/pampa/fluidify/wear/`.

## Giudizio: **pronto con ritocchi**

Il difetto che bloccava (dalla Home non si tornava al lettore) è chiuso, e la coda chiesta al telefono ora risponde il vero. **Prima di unire correggerei i punti 1 e 2**, che riguardano l'orologio quando suona da solo. Gli altri sono piccoli.

## Difetti

### 1 · MEDIA · Dopo la pausa lunga, chi sveglia il lettore senza premere Play lo lascia acceso
`W/standalone/LocalControls.kt:121-124, 192-240, 380-390, 468-494`

- **Passi:** l'orologio suona da solo. Metti in pausa e aspetta più di due minuti: il motore si spegne, giusto. Ora aggiungi un brano alla coda, metti un «Mi piace», o cambia Casuale. Non premere Play.
- **Che cosa succede:** il motore si riaccende e non si spegne più da solo.
- **Che cosa vede la persona:** niente sull'orologio. L'orologio resta fra i dispositivi del suo Spotify e, se la rete è il Wi-Fi, lo tiene acceso.
- **Perché:** il conto dei due minuti parte solo quando la musica passa da «suona» a «ferma». Qui non ha mai suonato, quindi non parte.
- **Da quando:** il «Mi piace» lo faceva già. Il ramo lo allarga: ora anche la coda sveglia il motore apposta.
- **Rimedio:** alla fine di `connect()`, se non suona, far partire lo stesso conto. Collegato e raro: se mentre `addToQueue` aspetta il motore il telefono riprende il comando, la riga 486 riaggancia il lettore dell'orologio.
- **Certezza:** certo che non si spegne; quanta batteria costa va misurato.

### 2 · MEDIA · Con Casuale acceso la coda ricordata viene rimescolata
`W/standalone/LocalControls.kt:248-253, 271-281`, con `PlayQueue.kt:118-145` e `LibrespotPlayer.kt:1741-1743, 2025-2028`

- **Passi:** orologio da solo, Casuale acceso. Aggiungi X alla coda: è il prossimo. Pausa di tre minuti, poi Play.
- **Che cosa vede la persona:** brano e secondo sono giusti, ma X non è più il prossimo: può finire in fondo. Tornano in coda anche i brani già sentiti. **E se poi spegne Casuale, la playlist non torna nel suo ordine.**
- **Perché:** si salva la lista già mescolata e la si ridà al lettore con Casuale acceso. Il lettore la mescola di nuovo e la prende per quella originale. Prima si rileggeva la playlist, quindi l'ordine vero restava: **questa parte è una regressione**.
- **Le prove non lo vedono:** in `LocalQueueTest` il lettore finto tiene Casuale come un segno e non mescola niente.
- **Rimedio:** ricordare la lista originale e l'ordine di gioco, e rimetterli con `applyShuffleOrder`, come fa già il telefono.
- **Certezza:** certo.

### 3 · BASSA · Dopo la pausa lunga la pagina Coda dice «Coda vuota»
`W/WearApp.kt:189-207`, `W/standalone/LocalControls.kt:690-695`

- **Passi:** come sopra, ma apri Coda invece di premere Play.
- **Che cosa vede:** «Coda vuota», anche se la coda è salva e con Play torna.
- **Rimedio:** a lettore spento, leggere brani e posizione da `resume`.
- **Certezza:** certo. Il limite c'era già, ma ora contraddice la correzione.

### 4 · BASSA · «Non aggiornato» torna a nascondersi dopo un tocco
`W/ui/common/RoundList.kt:61-80`

- **Passi:** apri Playlist col telefono vicino. Il telefono si allontana. Tira giù per aggiornare: fallisce.
- **Che cosa vede:** compare la riga «Non aggiornato», l'elenco scivola di una riga e il titolo esce in alto. Vale anche in Uscita audio e in Home.
- **Perché:** «qualcuno ha scorso» diventa vero al primo trascinamento, anche se l'elenco non si è mosso, e non torna più falso.
- **Rimedio:** a scorrimento finito ricordare se l'elenco **non è in cima**, invece del solo fatto che un dito l'abbia toccato.
- **Certezza:** meccanismo certo. Lo spostamento è quello già riprodotto dall'autore, ma dopo la tirata non l'ho visto.

### 5 · BASSA · La batteria «non aggiornata» sparisce quando un comando fallisce
`W/link/WatchState.kt:58-73`, `W/link/AirPodsBatteryReceipt.kt:126-130`, `W/link/PhoneLink.kt:389-391`

- **Passi:** AirPods collegate e musica in pausa da più di cinque minuti: si legge «20% · non aggiornata». Premi un tasto che il telefono rifiuta, per esempio Successivo a fine coda.
- **Che cosa vede:** la batteria sparisce, e con lei la voce nelle opzioni, finché il telefono manda un nuovo stato. Con un comando riuscito può sparire un attimo.
- **Perché:** ogni risposta del telefono riesamina l'ultimo stato ricevuto e, se ha più di cinque minuti, lo scarta. Ora contraddice la decisione di Alessio.
- **Rimedio:** se lo stato è lo stesso e l'orologio non ha cambiato ora, tenere la ricevuta che c'è.
- **Certezza:** certo.
- **Prova da scrivere:** accettare uno stato, far passare sei minuti, chiamare `observeClock` con l'ora del telefono avanti di sei minuti. La ricevuta deve esserci ancora; oggi è nulla.

### 6 · BASSA · Al 200 % il disco del volume nel lettore perde il «%»
`W/ui/player/VolumeOverlay.kt:72-100`

- **Che cosa si vede:** a 192 e 216 dp c'è scritto «57», spostato a sinistra e senza «%», e sotto «Galax» tagliato (`lettore-volume_192dp_it_200`, `…_216dp_it_200`).
- **Altri due casi al 200 %:** la pagina Volume quando funziona non scorre, e a 192 dp «Lautstärke» finisce sopra l'arco (`volume_192dp_de_200`). L'avviso nella capsula del lettore è tagliato in basso (`lettore-senza-brano-premium_216dp_it_200`).
- **Rimedio:** un limite alla misura del testo in questi tre punti, come già si fa per l'ora.
- **Certezza:** certo, visto. Il disco non è stato toccato da questo ramo.

### 7 · BASSA · Testi: nomi diversi per la stessa cosa

| Dove | Che cosa |
|---|---|
| Tutte le lingue | L'opzione degli aggiornamenti si chiama «Aggiorna l'orologio da solo» sul telefono e **«Installa da solo»** sull'orologio, che dice «Si sceglie sul telefono». Chi la cerca non trova quel nome |
| Tedesco | L'avviso manda a «Warteschlange», ma la voce ora è «Als Nächstes», che è anche il titolo di una sezione dentro la pagina |
| Hindi | Gli avvisi dicono «क्यू», voce e pagina dicono «कतार» |
| Francese | I download sono «Hors ligne»; sul telefono e prima erano «Téléchargements» |
| Tedesco, 192 dp, 130 % | «Erneut versuc…» tagliato nella riga «Nicht aktualisiert» |

- **Rimedio:** «Aggiorna da solo» in italiano; negli avvisi, la stessa parola della voce; un «Riprova» tedesco più corto.
- **Certezza:** certo.

### 8 · BASSA · Due resti piccoli

- **«Riprova» sotto i 48 dp col testo grande.** Le righe «Riprova» e «Non aggiornato» le disegna l'engine senza passare dall'involucro (`FluidWearList.kt:239-263`). Dal 150 % l'icona sparisce e «Riprova» da sola scende a circa 37–43 dp. Certo dal codice, misura stimata. Rimedio: nell'app, una riga `WatchRow` al posto di `failedItem`.
- **«Telefono visto da poco» conta ancora solo l'apertura dell'app** (`W/update/WatchSelfUpdateWorker.kt`, `phone_seen_at`). Chi usa solo il riquadro per una settimana ha un orologio che cerca gli aggiornamenti per conto suo, col telefono accanto. La scelta è rispettata; può solo scaricare due volte la stessa versione. Il dato giusto ora esiste: `phone_heard_at`.

### Prove e immagini che mancano

- **Nessuna immagine degli avvisi brevi** («In coda: …», «Non so se è entrato: guarda la coda»). Hanno tre righe e tagliano senza segno. Dai miei conti a 192 dp e 200 % si perde l'ultima parola: da vedere.
- **Il francese c'è solo per la pagina Volume.** Sulle altre pagine in francese non do giudizi.
- Nessuna prova della coda ricordata con Casuale, né del ritorno al riposo (punti 1 e 2).

### Solo gusto

- Al 200 % molte parole si spezzano: «Riproduzio/ne», «Download/s», «Sleep-Tim/er», «dell'orologio/?». L'autore lo dichiara e chiede le sillabe all'engine.
- A fine elenco, al 200 %, il vuoto in fondo spinge in alto il nome dell'ultima voce («nformazioni»). Basta tornare indietro di poco.
- Un titolo che finisce con una faccina può essere accorciato a metà della faccina.

## Punto per punto

| Punto | Stato | Nota |
|---|---|---|
| Rev. 1 · dalla Home al lettore | **chiuso** | La prova usa il dito |
| Rev. 2 · coda detta riuscita | **chiuso** | File locali, cassa e Soloist rispondono il vero |
| Rev. 3 · coda persa dopo due minuti | **chiuso in parte** | Bene senza Casuale. Punti 1, 2 e 3. Se Wear chiude l'app, la coda si perde ancora: il rapporto non lo dice |
| Rev. 4 · scelta che non arriva | **chiuso** | Resta il conto dei sette giorni (punto 8) |
| Rev. 5 · senza telefono non si sceglie | **chiuso** | |
| Rev. 6 · secondo avviso invisibile | **chiuso** | |
| Rev. 7 · arco senza fine | **chiuso** | |
| Rev. 8 · pagina Volume con avvisi | **chiuso** | Con avviso è a posto a ogni misura; senza avviso vedi punto 6 |
| Prove mancanti (F-27, G3-14, coda, immagine F-38) | **chiuso** | F-30 dichiarata fuori dal ramo |
| G3b-01 · ultima riga | **chiuso** | Intera in tutte le immagini di fine elenco che ho aperto |
| G3b-02 · 48 dp | **chiuso in parte** | Resta «Riprova» col testo grande (punto 8) |
| G3b-03 · dialogo | **chiuso** | |
| G3b-12 · nomi lunghi | **chiuso** | Al 130 %; al 200 % restano parole spezzate, dichiarate |
| G3b-14 · elenco già scorso | **chiuso in parte** | Punto 4 |
| G3b-15 · Cerca vuota | **chiuso** | |
| G3b-16 · artista nel riquadro | **chiuso** | |
| Anelli della batteria | **chiuso** | |
| G-4 · batteria non aggiornata | **chiuso in parte** | Punto 5 |

## Le unioni

| Con | Conflitti | Che cosa sapere |
|---|---|---|
| `riproduzione` (`12ec8702`) | **uno**, di una riga, `PhoneWearBridge.kt` | Come dice l'autore: tenere `queueFailure(refused)` |
| `airpods` (`4f71db6d`) | nessuno | Stessa regola per la batteria vecchia nelle due parti |
| tutti e due insieme | solo quello | Nessuna stringa doppia, nessun metodo doppio |
| `testi` (non richiesto) | **uno**, `MoreScreen.kt`, il nome di «Ripeti» | **Una prova cadrà:** `WearStringsTest` vieta le stringhe senza uso, e questo ramo ne lascia 20. In più `repeat_all` e `orologio_repeat_all` sono la stessa cosa |

- **I due commit presi sono coerenti da soli.** I file sono identici a quelli della punta di `riproduzione`.
- **Prima dell'unione, mentre Soloist si ricollega,** ogni comando di riproduzione dell'orologio viene rifiutato subito con «Soloist si sta ricollegando». Nessuno va perso in silenzio. In sei lingue quella frase è in inglese; la sistema `testi`.
- **Dopo l'unione, coda, spostamento, Casuale e Ripeti restano rifiutati** in quel momento; Play, Pausa, salti e liste passano. È giusto.
- **Effetto sull'orologio:** il lettore interno è lo stesso codice. Dopo l'unione un brano che non si carica viene aspettato e ritentato anche lì, ma l'orologio non dice «In attesa della rete».

## Stringhe rimaste senza uso

- **Per colpa di questo ramo (20):** `audio_light_title`, `auto_update`, `check_updates`, `download_quality`, `downloads`, `headphone_prompt`, `not_updated`, `now_bar`, `radio`, `recent`, `shuffle`, `sleep_cancel`, `sleep_timer`, `speaker_allowed`, `storage`, `unlike_confirm`, `use_mobile_data`, `watch_account`, `watch_speaker`, `wf_i15_headphones`.
- **C'erano già (10, le toglie `testi`):** `browse`, `command_failed`, `glass_diagnostics_value`, `hide_controls`, `library_soon`, `playing_on`, `radio_on_phone`, `swipe_hint_more`, `watch_face_icon`, `watch_face_icon_summary`.
- **Nel telefono:** `wf_i06_queue_source_mismatch` non serve più. `rete_in_attesa`, `rete_file_non_leggibile` e `rete_motore_non_parte` serviranno dopo l'unione.
- **Doppioni:** in italiano 13 dei nomi nuovi che ho confrontato con la stringa vecchia sono uguali parola per parola. Meglio tenere il nome vecchio e cambiarne il testo dove serve.

## Che cosa ho provato a rompere senza riuscirci

**Elenchi**
- Dato che arriva mentre si scorre col dito o con la ghiera: l'elenco non salta in cima.
- Ritorno in cima infinito: no, si ferma da solo.
- Ritorno da una pagina interna: posizione e «ha già scorso» si salvano insieme.
- TalkBack che scorre: conta come mano, non viene riportato su. Da ascoltare comunque sull'orologio.
- «Rimuovi animazioni» ed elenchi corti: lo spazio in fondo non nasconde niente.

**Home e gesti**
- Scorrere veloce verso la cima non fa cadere nel lettore. La ghiera in Home scorre e basta, come prima.
- Richieste: **al massimo una ogni due minuti** se il telefono risponde, cioè 30 l'ora nel caso peggiore; nell'uso normale poche. Col telefono lontano riprova a ogni ritorno, ma la richiesta non parte.
- Avvio a freddo: «Apri Fluidify sul telefono» non lampeggia.

**Coda dal telefono**
- Due brani insieme: entrano uno dopo l'altro. Una lista scelta nel frattempo fa rifiutare il brano, e lo dice.
- Risposta tardiva: il brano già mandato alla cassa va avanti; quello ancora in fila non parte. «Non so» è vero in tutti e due i casi.
- Riprova dopo «Non so»: il brano può entrare due volte. Non c'è rimedio sicuro; mandare alla coda è la cosa giusta.
- Telefono nuovo con orologio vecchio: frase generica, e il tasto lì non esiste. Telefono vecchio con orologio nuovo: dice ancora «In coda» senza sapere, finché non si aggiorna.

**Orologio da solo**
- Cambio di account, uscita, telefono che riprende il comando, altra playlist: la coda ricordata si butta.
- Ripeti, brano corrente aggiunto a mano, brano presente due volte: tornano giusti.
- Brano tolto dai download durante la pausa: resta in coda e si prova dalla rete.

**Aggiornamenti**
- Ora sbagliata sull'orologio: al peggio compare l'interruttore; da solo non cambia niente.
- Ora del telefono portata indietro: la scelta nuova vince lo stesso. Resta un caso rarissimo: scelta fatta con la data nel futuro e poi app reinstallata.
- Due telefoni: vale quello sentito per ultimo; il dato vecchio dell'altro non torna su.
- Disinstallazione: il dato rimasto non riprende il comando dopo una scelta fatta sull'orologio.
- Primo avvio e passaggio dalla versione di oggi: il telefono pubblica la scelta appena vede un orologio.

**Batteria**
- Dato vecchio dopo uno nuovo: scartato. Riavvio dell'orologio: vuota fino al primo saluto. Cuffie staccate: sparisce. Mai il fulmine su un valore vecchio. Al 200 % il testo va a capo intero.

**Pagina Volume**
- Volume cambiato altrove mentre la guardi: numero e arco seguono. Dispositivo che diventa fisso, o telefono che sparisce: il motivo prende il posto del numero e la ghiera passa a scorrere.

**Testi**
- Otto lingue complete, stessi segnaposto. L'unica stringa mancante (`error_controls_reconnecting`) mancava già.

**Immagini:** aperte circa 440 su 1.584, in fogli da 300 pixel l'una:
- tutte le pagine a 192 dp, 130 e 200 %, italiano e tedesco;
- tutte le francesi a 192 dp (solo Volume);
- 24 pagine per ciascuna di quattro combinazioni a 216 e 240 dp.

Prima e ultima voce si raggiungono intere, e anche i tasti si vedono interi, a volte dopo aver scorso. Fanno eccezione i casi del punto 6.

---

**Verifica dell'orchestratore (22/12, 02:2x):** punti 1 e 2 ricontrollati nel codice e confermati. Tutto rimandato all'autore per l'ultimo giro; poi un controllo dei soli punti 1 e 2 e l'unione.
