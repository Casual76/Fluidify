# Terza revisione Riproduzione (`13ac933c` → `089eb0da`)

## Giudizio: da correggere prima di unire

Blocca **un solo difetto, D-1**, aperto in questo giro dalla correzione di A2-6. È proprio l'uscita di casa a piedi. Si chiude con poche righe, che ho già provato. Il resto può aspettare, ma D-2, D-4 e D-5 costano poche righe e conviene farli insieme.

Ho compilato il ramo in una cartella temporanea, senza Gradle, e ho fatto girare il servizio vero con un Soloist finto. Niente telefono. Alcuni difetti dipendono dalle parole che Soloist dice davvero in un buco: dove è così, lo scrivo.

Copia con i rimedi provati e le prove da aggiungere: [REV-RIPRODUZIONE-3.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-RIPRODUZIONE-3.md)

## Blocca l'unione

### D-1 · alta · Dal Wi-Fi ai dati, la musica può fermarsi e non ripartire più
- **Dove:** `PlaybackService.kt:1536` (`settleStop`), `SoloistPlayer.kt:1475`.
- **Passi:** Soloist, brano non scaricato. Il Wi-Fi non porta più niente e la musica in memoria finisce. Android passa ai dati **senza dire mai «nessuna rete»**, e Soloist dice `paused` o `idle`.
- **Che cosa si sente:** silenzio, con il tasto Play. Non riparte da sola.
- **Perché:** sui dati l'account risponde in meno di 2 s, e l'app ne deduce che qualcuno ha premuto pausa dal PC. Succede anche dopo **20 secondi** di silenzio. In `13ac933c`, dal codice, ripartiva.
- **Certezza:** certa nell'app (4 sequenze su 4). Se Soloist resta su `buffering` non succede mai.
- **Rimedio:** al punto 5.

## Può aspettare

| N | Gravità | Dove | Che cosa succede | Rimedio | Certezza |
|---|---|---|---|---|---|
| **D-2** | media | `SoloistPlayer.kt:2140-2158` | **A2-7 è chiuso a metà.** Musica che suona dalla memoria, chiamata, la rete cambia durante la chiamata, Soloist dice `idle`. Dopo la chiamata: silenzio | Stesso brano e non un Play a mano: `waitInstead` al posto di `abandonResume` | certa nell'app; dipende da `idle` |
| **D-3** | media | `SoloistEngine.kt:711`, `:1601` | Soloist dice «non sono dentro» senza rete. **Appena la rete torna** l'app zittisce la musica ancora in memoria. Se Soloist non rientra entro 5 s lo riavvia, e il brano riprende non lossless. C'era già | Tenere il permesso, e non riavviare, per circa 15 s | certa nell'app; dipende da quella parola. Rimedio non provato |
| **D-4** | media, rara | `SoloistAudio.kt:549` | **Volume.** Con Soloist «fuori» abbassi con i tasti da 13 a 4: a Soloist non viene mai detto. Poi dal PC qualcuno **abbassa** da 87 a 73, e il telefono **sale da 4 a 11 su 15** | `volume.sent(false)` quando il comando non parte | certa, provata |
| **D-5** | media-bassa | `SoloistPlayer.kt:2331` | **Nuovo, da A2-1.** Senza rete, Play e poi Avanti entro 2 s: va al brano dopo ma **in pausa**, anche se è scaricato | Conservare il Play | certa, provata |
| **D-6** | bassa | `SoloistLink.kt:522`, `LibrespotPlayer.kt:486` | **C-5 con Soloist non è chiuso.** Con un PC in pausa il primo Play qui non fa niente, il secondo sì. Il rapporto dice «vale per i due lettori» | `anotherDevicePlays` anche lì | certa, provata |
| **D-7** | bassa | `SoloistPlayer.kt:1505` | Avanti senza rete non preso, e Soloist riprende il brano di prima: **schermo su un brano, suono su un altro** | Seguirlo, se suona da qualche secondo | certa nell'app, improbabile |
| **D-8** | bassa | `SoloistPlayer.kt:2367` | Due Avanti veloci in una lista del PC, rete lenta: parte la copia del primo brano, non del secondo | Contare i passi anche lì | certa, provata |
| **D-9** | bassa | `LibrespotPlayer.kt:2887` | Integrato, fine brano, un PC suona e l'account non risponde in 6 s: il telefono va avanti e può togliergli la musica. Una prova dell'autore lo vuole così | Con una sessione presente, lasciarla al PC | certa dal codice |

Minima: il limite di volume senza l'ora del telefono vale solo per Soloist. `ConnectPhoneVolume.kt:43` usa ancora l'orologio.

## 1 · `mayBeHeard`

- **Vero quando non deve:** non l'ho trovato.
  - Account cambiato, uscita e Soloist riavviato lo rendono falso subito; il disco pieno non conta (letto nel codice).
  - Oltre l'ora, a Soloist arriva una pausa vera.
- **Musica non chiesta, o due insieme:** mai.
- **Torna falso troppo presto** quando torna la rete: è D-3.

## 2 · Volume

- **Eseguiti con Soloist, bene:**
  - cambio di uscita in pausa;
  - stato riletto;
  - cuffie infilate mentre è «fuori»;
  - Soloist riavviato che dice 100 (sale di due passi, da 4 a 6);
  - comando dal PC.
- **Solo letti, bene:** Bluetooth, cassa, passaggio fra i lettori, AirPods che abbassano, tutto l'integrato.
- **Male:** i tasti premuti mentre Soloist è «fuori» (D-4).

## 3 · Chi suona

«Qui» vuol dire che la musica arriva o resta sul telefono.

| Chi ha la musica | Chi chiede | Integrato | Soloist |
|---|---|---|---|
| Nessuno | chiunque | Qui | Qui |
| PC che suona | da solo, l'account risponde | Resta al PC | Resta al PC |
| PC che suona | da solo, account lento | Il brano in attesa aspetta. **Il brano dopo parte qui (D-9)** | Aspetta |
| PC che suona | da solo, senza rete | Solo ciò che è scaricato | Memoria o copia |
| PC che suona | da solo, rete tornata | Resta al PC | Resta al PC |
| PC che suona | Play qui | Resta al PC, e si vede | Uguale |
| PC in pausa, «attivo» | da solo, dopo un buco | Qui | **Resta fermo (D-6)** |
| PC in pausa, «attivo» | Play, schermo sul telefono | Qui | **Al secondo Play (D-6)** |
| PC in pausa, «attivo» | Play, schermo che mostra il PC | Riparte il PC | Uguale |
| Qualsiasi | tocco su un brano qui | Qui | Qui |
| Non si legge **se** suona | da solo, o Play | Resta al PC | Resta al PC |
| Non si legge **chi** ha la musica | da solo, o Play | Qui: vale «nessuno» | Uguale |

L'ultima riga corregge il titolo di `d32cb7b1`. In pratica quella lettura non fallisce quasi mai.

## 4 · Sequenze

Le prove dell'autore che ho eseguito passano: 430 su 430. Le sue sequenze danno l'esito dichiarato, tranne A2-7 (D-2). Le mie:

| Sequenza | Esito |
|---|---|
| Wi-Fi morto, poi dati, stop dopo 3, 9 o 20 s | **D-1** |
| Musica in memoria, chiamata, rete, `idle` | **D-2** |
| «Non sono dentro», poi la rete torna | **D-3** |
| Play e subito Avanti senza rete | **D-5** |
| Play con un PC in pausa | **D-6** |
| Avanti non preso, riprende il vecchio brano | **D-7** |
| Due Avanti: lista dell'app / lista del PC | Bene / **D-8** |
| Soloist riprende dopo 4 s | Bene |
| Pausa e Play tre volte, poi la rete | Bene |
| Pausa a fine brano, Play, rete | Bene |
| Attesa del successivo, chiamata, rete (Soloist attivo o muto) | Bene |
| L'ora che finisce durante una chiamata | Bene |
| Rete che va e viene dieci volte | Bene |
| Ripeti uno, fine nel buco, chiamata | Bene |
| Avanti con comando rifiutato | Bene |
| Avanti su Wi-Fi morto, a inizio lista | Per qualche secondo si vede il nuovo e si sente il vecchio. Non toccato in questo giro |
| Video, Jam, timer | Solo letti, nessun difetto nuovo |

**Sequenze a caso** (rete, chiamate, Play, Pausa, Avanti, account lento): su 660, **42 sono finite nel silenzio con la musica voluta**. Nelle ultime 360 erano 22: 18 per D-2 e 4 per D-1. Con i rimedi, nelle stesse 360: nessuna.

## 5 · A2-6 e il suo rovescio

**Quanto è probabile.** Servono tre cose: brano non scaricato, memoria finita, Soloist che dice `paused` o `idle`. Le prime due sono il racconto di Alessio; la terza la dirà il registro. Un «nessuna rete» più breve di un secondo può sfuggire all'app.

**Un modo semplice e sicuro c'è.** È un buco, e non una pausa, anche quando:
1. **la rete è cambiata da quando è cominciato il brano**;
2. **il silenzio durava già da più di 5 s** quando Soloist si è fermato.

```kotlin
// watchSoloist, prima di settleStop (networkNow = downloadNetwork)
if (uri != song) { song = uri; songNetwork = link.networkNow; networkMoved = false }
else if (link.networkNow != songNetwork) networkMoved = true
// settleStop
if (soloistSawNoNetwork || networkMoved) return front.stopWasTheGap()
// SoloistPlayer.ranOut
else if (!starved && unasked && quiet < 5_000L) stop = Stop(event, SystemClock.elapsedRealtime())
```

Il prezzo: in quei due casi una pausa dal PC va ripetuta. Con questo rimedio D-1 non succede più, e le prove della pausa dal PC restano verdi.

## 6 · C-2, C-3, C-6, C-7

Chiusi, ma solo letti. Che Spotify risponda davvero 404 (C-7) non l'ha visto nessuno, come scrive l'autore.

## 7 · Attesa

L'ora regge, anche con una chiamata in mezzo. La frase finale è vera e sparisce con Play. Il `wake lock` scade sempre, dopo 10 minuti o 1. La notifica si ridisegna.

## 8 · Le prove

Ho rimesso **20 difetti, uno alla volta**: 19 fanno cadere almeno una prova. Sfugge solo C-5 con Soloist (D-6). Mancano prove per D-1…D-5. Delle due sequenze coperte in parte, l'Avanti rifiutato l'ho eseguito e va; timer più notifica l'ho letto e va.

## 9 · Unione

**Con `lettore` (`2fdd881e`), senza conflitto:**
- **Il widget perde gli spostamenti:** `pushWidget` scarta ciò che non cambia brano o stato. Va aggiunto `onPositionDiscontinuity` a `outsideListener`.
- **Non** prendere dal conflitto il loro `addListener(WidgetNews…)`: vale solo per il primo lettore, e con Soloist il widget si ferma di nuovo.

**Con `coerenza` (`04bf3cde`), senza conflitto:**
- **«Annulla» dopo aver tolto un brano**, mentre Soloist si ricollega, lo rimette subito dopo quello che suona e non al suo posto. Serve `refusesEdits()` anche in `putBack`.
- Un `remove()` rifiutato deve restituire `null`, o esce «Tolto» per un brano ancora lì. È nel conflitto, ma facile da perdere.

In tutte e due qualcosa non compila (un parametro, una stringa e alcune funzioni tolte): si vede subito.

## Che cosa ho provato a rompere senza riuscirci

- **Due musiche insieme:** 660 sequenze a caso.
- **Rubare la musica al PC** mentre Soloist è davanti: 480 sequenze.
- **Muto con la musica in memoria** dopo pausa, chiamata breve, Play ripetuti, Soloist lento.
- **Musica che riparte** dopo l'ora, una pausa o le cuffie staccate.
- **Volume:** stato riletto, cuffie in pausa, comando in viaggio, Soloist che dice 100.
- **`mayBeHeard`** vero per un altro account o un processo nuovo.
- **Brano sbagliato** dopo Avanti con le liste dell'app, a fine lista, con Ripeti uno e Ripeti tutto.
- **Fine brano nel buco**, da pochi decimi a 4 secondi dalla fine.
- **Pausa dal PC** mentre suona: mai disfatta.
- **Download** persi con l'app dietro, e un brano preparato in anticipo scambiato per quello che suona (letti).

## Le prime cinque prove sul telefono

Con il registro di Soloist dopo ognuna (righe `gap:`).

1. **Volume, con cautela.** Soloist, altoparlante alto, pausa, cuffie USB-C basse, Play: il cursore non deve muoversi. Dal PC deve muoversi ancora.
2. **Uscita vera a piedi**, brano **non** scaricato. Riparte da sola? Se a fine musica il registro dice `paused` o `idle`, può succedere D-1; con `buffering` no.
3. **Modalità aereo per 20 secondi** a brano ben caricato: nessun vuoto **quando la rete torna**. Con `signed_in=no` D-3 va corretto.
4. **Chiamata mentre si passa dal Wi-Fi ai dati:** dopo deve ripartire (D-2).
5. **Modalità aereo, pausa e Play** (A2-1), poi **Play e subito Avanti** con il successivo scaricato (D-5).

## Limiti

- Non ho eseguito il Rust, le prove dei download, di `:soloist` e dell'orologio.
- Con i rimedi le prove dell'autore passano, tranne `theReplacementPlayOfATransferIsAnOrdinarySelection`: è caduta una volta a macchina molto carica, da sola passa 3 volte su 3.
- Per compilare ho sostituito alcuni testi nuovi con altri già esistenti: le frasi a schermo non le ho controllate.

---

**Orchestratore (22/12, 09:4x):** D-1 ricontrollato nel codice. All'autore D-1…D-6 e D-8, più le sequenze a caso come prova fissa; D-7 e D-9 fra i limiti.
