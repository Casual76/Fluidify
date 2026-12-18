# Prova 4.0 · Galaxy S25, 18 dicembre (breve)

Scritta il 18/12 alle 03:55. Prova le correzioni nate dalla prova del 17/12: Soloist giro 8, AirPods giro 8 e morph dei tasti, tutti
uniti in `t3/fluidify-4` (`7d35b386`). Durata stimata: 50 minuti. Orario: quando lo dice Alessio, di giorno, con la finestra
dell'engine.

**Operatore: l'orchestratore, via adb** (richiesta di Alessio del 17/12: «se fai da solo evito di fare da slave»). Alessio fa solo
quello che vuole le sue mani: AirPods, custodia, volume, il PC come telecomando di Spotify e l'account Pampa.

**Build:** `C:\Users\casua\Documents\Fluidify-prove\fluidify-e4-7d35b386.apk` (dati e SHA-256 in [STATO.md](STATO.md)), chiave di debug
del PC (`d7a409a3…497e`, la stessa della `.e4` installata), registri nativi compresi. Aggiornamento sul posto della `.e4` con
`install -r --user 0`, senza `-d` né `-g`.

## Regole

Le stesse del 17/12 ([PROVE-17-12-SERA.md](PROVE-17-12-SERA.md), «Regole»), più due nate quel giorno:

- **Prima di ogni Play:** controllare quale dispositivo è attivo e chi suona (`chi.sh`). Il 17/12 un Play nella `.e4` ha fatto suonare il
  Fluidify vero di Alessio.
- **Un esito si dichiara solo a tempo scaduto**, mai mentre lo si aspetta.
- `dev.pampa.fluidify` non si apre, non si tocca e non si chiude. L'autorizzazione del 17/12 a chiuderlo è già usata: ne serve una nuova.

## Prima e dopo

`s25_check.sh prima` e `s25_check.sh dopo`, come il 17/12. Gli esiti vanno all'engine con «S25 libero».

## Passi, in ordine di importanza

| Passo | Chi fa che cosa | Che cosa deve succedere | Da guardare |
|---|---|---|---|
| 1 · Ripeti e PC (R1) | Io: ricerca di 3 brani, Ripeti acceso, Play. Alessio: dal PC sceglie una sua playlist **sul telefono** | Suona la playlist del PC nel suo ordine, e nessun brano della ricerca torna. L'app mostra la coda di Soloist | `somebody else's choice plays, the list here is let go`; mai `leaving Soloist` |
| 2 · Barra (D1) | Io: un brano per 3 minuti, con pausa, salto, testi aperti | La barra e i testi seguono la musica fino in fondo | La posizione salvata, chiudendo |
| 3 · Mix (D2) | Io: un Daily Mix, tocco un brano a metà lista, poi lo stesso brano un'altra volta | Parte il brano toccato, e la coda è quella che poi suona; la seconda volta parte subito | `the device's list differs`, oppure `another song than the one asked started`. **Annotare quanto dura il silenzio** |
| 4 · Ricerche con Ripeti (D5) | Io: ricerca di 3 brani, Ripeti acceso, schermo spento per un giro intero | Resta su Soloist e ricomincia dal primo, senza copie | `queue confirmed`, mai `leaving Soloist` |
| 5 · AirPods | Alessio: AirPods in testa. Io: tocco la notifica ad app chiusa, ad app aperta e a lettore aperto; apro «Diagnostica» e «Collega AirPods» | La notifica dice lo stato vero («Collegate», «Connessione…»); il tocco apre la pagina AirPods, e la sua freccia indietro riporta dov'ero. Le prime righe delle sottopagine non stanno sotto la testata | Catture |
| 6 · Morph dei tasti | Io: Home → Libreria e ritorno; una playlist aperta, scorrere fino a chiuderla e tornare su; una pagina appena aperta mentre arrivano salva, scarica e orologio | La foto resta ferma e «+» e vista escono da lei; Play esce dalla barra colorato e ci rientra; i tasti sulla copertina escono uno dall'altro. **Alessio guarda e dice com'è** | `gfxinfo` della `.e4` prima e dopo lo scorrimento della Home: fotogrammi lenti |
| 7 · Account Pampa | Alessio: le funzioni dell'account Pampa che vuole provare (non le ha ancora provate) | Da annotare con lui | Catture |
| 8 · Piccoli | Io: pausa di un minuto; Cerca, pressione lunga su un brano; casuale acceso e spento su una ricerca; tolgo un brano da una playlist, chiudo e riapro | Nessuna traccia avviata di Fluidify in pausa (`dumpsys audio`); si apre il menu e il brano non parte; l'ordine cambia e poi torna; il brano resta tolto | |

Se manca tempo, servono 1, 3, 5 e 6.

## Da annotare comunque

- Ogni `leaving Soloist reason="…"`, con l'ora.
- Un tipo di evento nuovo dal Soloist vero (`position_sync`, `context_changed`) e la riga `playback_state` con il campo `context`.
- Se `get_queue` dà i nomi oltre la decima riga.
- Se arriva un `playback_error`.
