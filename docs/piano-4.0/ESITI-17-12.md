# Esiti 4.0 · Galaxy S25 con Alessio, 17 dicembre 13:57–14:45 (Soloist giro 7, AirPods giro 7, vetro)

Operatore: l'orchestratore (Claude Opus 5.5), che dal passo 2 guida il telefono con adb: Alessio non vuole fare i tocchi. Finestra dell'engine dalle 13:56, fino alle 18:30 al massimo. Alessio è uscito alle 14:07 lasciando il telefono collegato e ha dato il permesso di continuare; è tornato alle 14:34 per le ultime due prove. «S25 libero» all'engine alle 14:45, controllo finale uguale a quello iniziale. Catture, registri e appunti sono in `C:\Users\casua\Documents\Fluidify-prove\17-12-sera\`, fuori da git.

**APK:** `fluidify-e4-cac76caf.apk` (`7ea8ca3f…53bf0`, firma `d7a409a3…`), aggiornata sul posto alle 13:57:42 con `install -r --user 0`. Hash di `base.apk` verificato.

## La risposta che mancava: Soloist accetta `set_queue`

Ricerca «Leah Kate», filtro Brani, primo risultato, 21 secondi senza toccare niente:

```
S2 Play ON index=0 size=9
S2 set_queue sending ours=8 manual=0 rows=58
S2 set_queue delivery=accepted ms=128
S2 queue read connect=58 ws=10 last=autoplay owned=8 ours=8/8 uid=same:8 provider=queue:8 is_queued=true:8 revision=changed after_ms=875
S2 queue confirmed ours=8 manual=0
```

Gli identificativi (UID) restano identici. Tutti gli invii della sessione sono stati accettati, con risposta tra 96 e 208 ms e conferma entro 0,9 s.

## Passi

| Passo | Esito | Riscontro |
|---|---|---|
| 1 · AirPods dopo l'aggiornamento | **OK** | Senza «Riattiva» e senza aprire l'app: `Control started reason=SYSTEM_CONNECTION` alle 13:57:46. Batteria, rumore e gesti presenti |
| 2 · Risposta di Soloist | **OK** | Vedi sopra |
| 3 · Lista | **OK** | Avanti → secondo risultato (`ours=7/7`). Altro brano della lista → coda sostituita (`ours=3/3`). Fine naturale del brano → il successivo parte da solo, senza un nuovo Play |
| 3 · Mix dopo la ricerca | **OK**, con D2 | Mix arrabbiato e Daily Mix 2: i brani rimasti sono tolti (`ours=0`) prima dell'Avanti, anche se arriva dopo 1,5 s. Nessun residuo della ricerca |
| 4 · Coda a mano, playlist da 100 | **OK** | `connect=80 ws=10`: Connect si ferma a 80 righe. Il brano aggiunto suona una volta sola, poi la playlist riprende dal punto giusto, sempre con Soloist |
| Extra · coda a mano dentro la ricerca | **OK** | `set_queue ours=2 manual=1`: prima il brano a mano, poi i due della ricerca. Nessun doppione |
| 5 · Vetro | **OK** | Catture in chiaro e in scuro di Impostazioni, App, Account (solo la parte alta) e Informazioni. Testi, divisori, cursore e interruttore spento si leggono in entrambi i temi. **Alessio: in scuro il rosa chiaro di interruttori e scritte rosse va bene così; in chiaro i riquadri si staccano abbastanza.** Vedi D3 e D4 |
| 6 · Stop | **OK** col tasto vero, con D7 | Tasto «Arresta controlli e automazioni» della notifica aperta: `Control stopped reason=USER_STOP` alle 14:43:01, custodia chiusa e riaperta, nessuna ripartenza, pagina «Arrestato» con «Riattiva AirPods». Riattiva alle 14:44:38: `Control started reason=EXPLICIT_RESUME`. Prima, due tentativi a vuoto: vedi D7 |
| 7 · Verifica e Home | **OK** | Alessio l'ha ripetuta tre volte: ogni volta `Control started reason=VERIFICATION_ENDED` entro 0,1 s e canale riaperto, anche con l'app in sottofondo. «Verifica» sta in Diagnostica › Collega AirPods |
| 8 · Pausa lunga | **OK** | 63 s di pausa, ripresa da 18,2 s |
| 8 · Chiusura e riapertura | **OK**, con D1 | Chiusa con `am stop-app` durante la ricerca. Alla riapertura le AirPods tornano in pochi secondi; Daily Mix e Avanti subito dopo: brano giusto, i 5 rimasti tolti |
| Extra · Ripeti acceso | come da progetto | Con Ripeti tutto la ricerca passa a librespot (`repeat all on an internal list`) e dopo l'ultimo brano ricomincia dal primo. Una playlist riporta Soloist. Vedi D5 |

## Difetti trovati

**D1 · La barra del brano si ferma (grave, si vede sempre).** Con Soloist la posizione avanza per 8 secondi e poi resta lì; si fermano anche il testo e il minutaggio. `MusicClock.writtenAt` (`SoloistPcm.kt:282`) tiene 8 secondi di storia; quando il momento dell'ultima parola di Soloist è più vecchio, restituisce il primo punto rimasto, quindi la posizione diventa «ultima parola + 8 s». Il codice contava su `position_sync`, che il Soloist vero non manda: nei registri non ce n'è nemmeno uno, arrivano solo `playback_state` ai cambi di stato. Misure: 7.553, 7.853 e 7.834 ms in due minuti e mezzo di musica; al cambio di Ripeti la posizione salta a quella vera. Conseguenza: alla riapertura il brano riparte dal punto sbagliato (9,3 s invece di circa 2:20).

**D2 · Nei Mix, Fluidify e Soloist hanno due liste diverse (grave).** Fluidify manda l'indirizzo della playlist e la sua lista; Soloist ignora la lista e usa la versione del server. Nei Mix di Spotify le due non coincidono. Misure, con casuale spento:

| Mix | Solo in Fluidify | Ordine di Soloist, in posizioni di Fluidify |
|---|---|---|
| Mix arrabbiato | 7 su 50 (posizioni 11, 25, 26, 29, 42, 47, 49) | 1, 2, 4, 3, 5, 7… |
| Mix pop rock | 6 su 50 (32, 39, 44, 46, 49, 50) | 1, 2, 3, 5, 4, 8, 7, 9, 6, 10, 15, 21… |

Due conseguenze:
- **Il brano toccato non parte.** In Mix pop rock ho toccato il 50°, «Lose Lose», che Soloist non ha: è partito il **primo** del Mix (14:23:44, `S2 Play context index=49 size=50`, poi `track_changed` sul primo). L'app mostra il brano sbagliato, non si corregge e scrive `queue confirmed`.
- **La coda annunciata non è quella vera.** L'app diceva «Zero Feelings», è partita «Put Your Money Where Your Mouth Is».

La playlist fissa da 100 brani (i più ascoltati del 2026) invece coincide. Da capire perché le due versioni differiscono: la descrizione dello stesso Mix arriva a volte in italiano («e altro») e a volte in inglese («and more»), quindi forse le richieste partono con lingua o cliente diversi.

**D3 · Vetro in Libreria (chiaro).** Su «Cronologia ascolti» e «Statistiche di ascolto» il bordo interno bianco si interrompe prima del lato destro (a x≈685, poi a x≈935) e resta così a schermo fermo. Dietro ai filtri si vede un rettangolo appena più scuro dello sfondo. Nelle Impostazioni il bordo bianco c'è su alcuni riquadri e non su altri (catture 32, 33, 40). Da riguardare con la R39 prima di decidere se è dell'engine.

**D4 · Linea sotto la testata (scuro).** Con la pagina App fatta scorrere, a y≈385 c'è un gradino orizzontale per tutta la larghezza (cattura 36). In chiaro non si vede. Da riguardare con la R39.

**D5 · Ripeti acceso toglie il lossless alle ricerche.** Era una scelta del giro 6, quando `set_queue` non era provato. Alessio tiene Ripeti acceso, quindi nelle sue ricerche Soloist non suonerebbe quasi mai.

**D6 · Sottopagine delle AirPods tagliate in alto.** In «Diagnostica» e «Collega AirPods» le prime righe non si vedono («Collegate», i dati della diagnosi). La testata dell'engine scioglie il contenuto fino a circa 43 dp sotto i tasti (y≈385): la pagina principale ne tiene conto, le sottopagine no. Nostro, in correzione su `t3/fluidify-airpods-giro8`.

**D7 · La notifica delle AirPods inganna.** Il suo testo è «Arresta controlli e automazioni», uguale al tasto, ma è solo testo: toccandolo si vede l'effetto del tocco e non succede niente. Il tasto vero compare solo aprendo la notifica. Alessio ci è cascato due volte. In correzione sullo stesso ramo: il testo dice lo stato e il tocco apre la pagina AirPods. Da sapere: alla chiusura della custodia la notifica sparisce subito (7 ms dopo la fine del collegamento), quindi «chiudere e poi toccare Stop» a mano non è possibile; quel caso resta coperto dalle prove automatiche.

**D8 · Traccia audio avviata in pausa (da verificare).** Dopo lo spegnimento di Soloist per inattività (14:34:26), con la musica in pausa, resta una traccia `state:started` della `.e4` senza dispositivo. Passato al giro 8 di Soloist.

**Minori.** In Cerca la pressione lunga su un brano lo fa partire invece di aprire il menu, come succede nelle playlist. La scheda di Soloist nella pagina App non ha il bordo in vetro: è la richiesta FY-85, già accettata per la R40.

## Cose successe durante la prova

- **Errore dell'operatore, 14:00:48.** Ho toccato «Riproduci» nella `.e4` mentre il dispositivo attivo era il Fluidify vero di Alessio («Galaxy S25 (Fluidify)»): ha iniziato a suonare quello. Ho avvisato subito. Alessio ha autorizzato la chiusura, fatta una volta sola alle 14:02:04, senza toccare i dati. L'app è poi ripartita da sola in sottofondo, senza suonare. **Da qui in poi, prima di ogni Play si guarda il nome del dispositivo attivo e chi sta suonando.**
- **14:04:09, pannello Dispositivi.** Il pannello di questa chat si è aperto durante la prova audio. Chiuso; lo streaming era rimasto acceso ed è stato fermato (solo quel processo). `scrcpy` a 0 dalle 14:05:43.
- **14:06:12, pausa di 9 secondi** a 2:31 del primo brano: era Alessio, nessun difetto.
- **14:40, conclusione affrettata dell'operatore.** Ho scritto che lo Stop aveva tenuto un attimo prima che le AirPods si ricollegassero e i controlli ripartissero, poi che il tocco di Alessio non era arrivato all'app. Aveva ragione lui: il tocco c'era, sul testo invece che sul tasto (D7).
- Cambiati e rimessi: Ripeti (acceso, rimesso alle 14:18:59) e tema della `.e4` («Sistema», rimesso alle 14:17:24).

## Cosa cambia per la seconda parte di Soloist

1. Correggere D1 prima di tutto.
2. `set_queue` resta. Gli UID non cambiano: il registro delle impronte si può togliere.
3. D5: portare Ripeti tutto sulle liste interne anche con Soloist.
4. D2: il brano toccato deve sempre partire, e la coda mostrata deve essere quella che suona.
5. Restano i punti già rinviati nel giro 7 (`correzioni/SOLOIST-SUONO.md`, «Lasciato alla seconda parte»).
