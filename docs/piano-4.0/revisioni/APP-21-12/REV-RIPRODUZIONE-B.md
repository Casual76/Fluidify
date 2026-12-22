# Revisione Riproduzione, parte B (`12ec8702`)

## Giudizio: non pronto

Prima di unire vanno corretti **B-1, B-2 e B-3**. Ho solo letto il codice: niente Gradle, niente Rust compilato, niente telefono. Le prove che propongo non sono state eseguite. Il testo della prova per B-1 e i dettagli completi sono nella [copia del rapporto](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-RIPRODUZIONE-B.md).

## Difetti gravi

**B-1 · alta · R-3 e R-16 restano aperte quando il brano cambia da solo** · `LibrespotPlayer.kt:3125` e `:2938`
- **Passi:** integrato, brani non scaricati. Il brano A finisce con la rete debole, o caduta da meno di circa 80 secondi. Il brano B non si carica.
- **Causa:** l'app sposta la riga corrente solo quando B suona. «Unavailable B» arriva mentre per l'app il brano è ancora A, e viene scartato. Non parte nessuna riprova, nemmeno quando torna la rete.
- **Effetto:** il cerchio gira senza fine su A. Pausa e Play non servono, «Avanti» sì.
- **Rimedio:** se l'indirizzo è quello che il motore sta caricando e niente suona, spostare prima la riga corrente, poi chiamare `onLoadFailed()`.
- **Certezza:** certo dal codice.

**B-2 · alta · R-11: il volume del telefono può saltare in alto da solo** · `spirc.rs:1838`, `ConnectPhoneVolume.kt:48`
- **Causa:** ogni volta che il telefono diventa il dispositivo attivo, Spirc annuncia il proprio volume. Ora l'app lo prende per una richiesta di un altro dispositivo. Succede al primo Play e a ogni ricollegamento.
- **Passi:** app aperta con l'altoparlante a 13 su 15, infili le cuffie che stanno a 4, premi Play.
- **Effetto:** le cuffie vanno a 13. Il limite di due passi non protegge, perché vale solo nei 5 secondi dopo che un brano è partito.
- **Rimedio:** non mandare l'evento all'attivazione, e ridire il volume all'account quando cambia l'uscita audio.
- **Certezza:** certo dal codice; da provare sul telefono quanto spesso capita.

**B-3 · media-alta · R-12: i download ritentano ogni 16 secondi, per sempre** · `DownloadStore.kt:711` e `:96`, `DownloadQueue.kt:600`
- **Causa:** il conteggio si ferma a 4 e l'attesa si calcola da quel numero, quindi i 5 minuti non arrivano mai.
- **Passi:** playlist da scaricare con una rete presente ma cattiva. Oppure una playlist con brani espliciti e il filtro dei contenuti espliciti acceso: anche quel rifiuto conta come rete.
- **Effetto:** la coda non finisce e la notifica resta. Batteria e dati si consumano.
- **Rimedio:** contare tutti i tentativi, segnando a parte «di rete», e togliere i rifiuti veri dalla rete.
- **Certezza:** certo dal codice.

## Difetti medi

**B-4 · R-3: il telefono può togliere la musica al PC** · `LibrespotPlayer.kt:1536` e `:3114`, `engine.rs:3161`
- **Passi:** il telefono aspetta la rete, tu passi al PC, poi la rete torna al telefono.
- **Causa:** la riprova parte prima che si sappia chi sta suonando. Inoltre `LOCAL_PLAYING` può restare vero e nascondere il PC.
- **Effetto:** il PC si ferma e il telefono suona in tasca.
- **Rimedio:** aspettare il primo quadro dei dispositivi e abbassare `LOCAL_PLAYING` a fine brano.
- **Certezza:** certo l'ordine degli eventi, da provare l'effetto.

**B-5 · R-16: rifiuti veri presi per rete, e il contrario** · `player.rs:1126`, `:1436`, `:1911`
- **Effetto:** due brani espliciti filtrati di fila, o senza alternative disponibili, fermano la coda con «In attesa della rete» a rete perfetta. Un brano rifiutato dal catalogo costa invece circa 6 secondi di silenzio in riprove inutili.
- **Rimedio:** segnare questi rifiuti come definitivi e passare oltre subito.
- **Certezza:** certo dal codice.

**B-6 · R-11: il cursore di «questo telefono» nell'elenco dispositivi abbassa ancora i campioni** · `MainViewModel.kt:706`
- **Effetto:** portato al 30%, la musica resta bassa anche con i tasti al massimo, e ora un comando dal PC non la rialza più.
- **Rimedio:** muovere il volume del telefono.
- **Certezza:** certo dal codice.

**B-7 · R-21: barra trascinata a meno di un secondo dalla fine dell'ultimo brano** · `player.rs:3382`
- **Quando:** dissolvenza accesa, autoplay e Ripeti spenti.
- **Effetto:** la fine vera è scambiata per un doppione. Il brano resta «in riproduzione» muto, e Play e pausa non fanno niente.
- **Rimedio:** annunciare sempre la fine vera dopo quella anticipata.
- **Certezza:** certo dal codice, raro.

**B-8 · R-21: con «Ripeti uno» si perdono gli ultimi 6 secondi a ogni giro** · `spirc.rs:1204` e `:1246`
- C'era già prima, ma è lo stesso difetto in un caso più comune, e il rapporto dell'autore non lo dice.
- **Rimedio:** ignorare la fine anticipata anche quando il brano dopo è lo stesso.
- **Certezza:** certo dal codice.

## Difetti bassi

| Id | Che cosa succede | Rimedio | Certezza |
|---|---|---|---|
| B-9 · R-23 · `LibrespotPlayer.kt:2423` | Senza una coda salvata, se il motore non parte: cerchio senza fine e nessun messaggio | Arrendersi anche quando il caricamento è già fallito | certo, raro |
| B-10 · R-3 · `LibrespotPlayer.kt:1523` | «In attesa della rete» anche con la rete presente | Un altro testo | certo |
| B-11 · R-15 · `loadAgain` | Un brano ripreso dalle riprove conta come due ascolti | Tenere lo stesso ascolto | certo |
| B-12 · R-11 · `ConnectPhoneVolume.kt:66` | Con i tasti premuti in fretta, all'account può arrivare per ultimo un valore vecchio | Un filo solo | probabile |
| B-13 · R-11 · `ConnectPhoneVolume.kt:62` | Con un'uscita a volume fisso il PC non cambia niente | Lasciare lì il volume interno | certo, raro |
| B-14 · R-21 · `engine.rs`, `History` | Pausa e ripresa negli ultimi secondi: a Spotify va un secondo ascolto minuscolo | Non riaprire l'ascolto | certo, effetto quasi nullo |
| B-15 · `PlaybackService.kt:3016` | Mentre suona il PC, la sua posizione si salva sul brano del telefono. C'era già prima | Non salvare in quel caso | certo |

## Le voci

| Voce | Esito |
|---|---|
| R-3 | Chiusa in parte (B-1, B-4, B-10) |
| R-11 | **Non chiusa** (B-2, B-6, B-12, B-13) |
| R-12 | Chiusa in parte (B-3) |
| R-15 | Chiusa; resta B-11 |
| R-16 | Chiusa in parte (B-1, B-5) |
| R-18 | Chiusa |
| R-19 | Chiusa |
| R-21 | Chiusa in parte (B-7, B-8, B-14) |
| R-23 | Chiusa in parte (B-9) |
| R-25 | Chiusa |
| R-26 | Chiusa |
| R-4 e R-22, lato widget | Chiuse |

## Le prove

- **Cadrebbero davvero:** le due nuove di Rust sul player, e quelle su coda salvata, file rotti, ascolto unico e widget.
- **Non proteggono:** le due di `not_loaded.rs`, perché la funzione restituisce il suo argomento.
- **Scoperto:** tutta la parte di Spirc (restare sul brano, fine anticipata, volume), proprio dove stanno B-2 e B-8.
- **Guardano solo il caso facile:** `failToLoad()` usa sempre il brano già corrente. `aBadNetworkIsNotTheSongsFault` riporta indietro l'orologio e quindi non vede l'attesa di 16 secondi.
- **Prove vecchie indebolite:** nessuna trovata.
- **R-26 senza prova:** va bene così, è una riga spostata.

## Che cosa ho provato a rompere senza riuscirci

- **Riprove del motore:** pausa, avanti, altro brano o barra spostata a metà; sessione che torna durante l'attesa; modalità offline scelta a mano. Nessun `unwrap` o blocco raggiungibile nel codice nuovo.
- **Coda finale dell'ultimo brano:** pausa, ritorno indietro, brano più corto della dissolvenza, cuffie staccate, brano aggiunto all'ultimo.
- **Kotlin e Rust:** firme allineate, libreria vecchia con app nuova, eventi dopo la chiusura.
- **Volume:** giri infiniti fra telefono e PC, arrotondamenti, volume zero, Non disturbare, permesso negato.
- **Coda salvata:** scritture accavallate, uscita dall'account o processo ucciso a metà, posizione sul brano sbagliato, file rovinato, formato di oggi.
- **Download:** file parziali, spazio finito, annullamento, cambio account, rete a consumo. Nessun file segnato completo senza esserlo.
- **Ascolti:** più cambi di lettore, Ripeti uno, stesso brano scelto da capo.
- **File illeggibili:** tutti rotti con Ripeti tutto o casuale (si ferma a 10), ultimo rotto, errore durante il brano prima.
- **Widget:** passaggi in tutti i versi e uscita dall'account. Si ridisegna qualche volta per brano, non ogni secondo.

---

**Verifica dell'orchestratore (22/12, 01:2x):** B-1, B-2, B-3 e B-8 ricontrollati nel codice e confermati. Tutti i punti, da B-1 a B-15, rimandati all'autore sul ramo `t3/fluidify-riproduzione-21-12`.
