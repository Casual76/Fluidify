# Esiti della prova 4.0 sul Tab S9 (senza Alessio)

Prova notturna dal 14 al 15 dicembre 2026, su `R52X50DKRBW` (SM-X710, Android 17), utente 0. L'ha condotta Claude Opus 5.5 come unico operatore, seguendo `PROVE-TAB-4-0.md`.

- Inizio: 23:57 (via dell'engine). Tablet liberato alle **00:35:47** (`device_close` alle 00:35:4x, poi `device_list` senza dispositivi aperti).
- Catture: `C:\Users\casua\Documents\Fluidify-prove\tab-4-0\`, 64 file, fuori da git. Nessun video: per gli stati è bastata una sequenza di catture, quindi non è stata fatta nessuna analisi con OpenRouter.
- Titoli di brani e playlist omessi. I brani sono indicati con la loro posizione nella coda.

## Esiti per passo

| Passo | Esito | In breve |
|---|---|---|
| T0 | OK | Nessun blocco schermo. La `.e4` è stata aggiornata in posto (stessa firma), l'hash di `base.apk` corrisponde e la sessione Spotify c'è ancora |
| T1 | OK | Dopo 12 minuti di sottofondo Play fa ripartire lo stesso brano, dallo stesso punto, in circa 0,2 s; Avanti passa al brano successivo. A parte, c'è un difetto di Play dopo una pausa arrivata da un altro dispositivo (D1) |
| T2 | OK | Il menu dello stesso brano funziona anche alla seconda apertura, con Vai all'album. I numeri dei fotogrammi sono sotto. Il menu delle cuffie è NV (non c'erano AirPods) |
| T3 | KO | La scheda selezionata si legge su tutte e tre le copertine. In pausa, però, la pillola resta del colore della copertina invece di passare all'accento dell'app |
| T4 | KO | Pampa Store è installato (1.9.1, vc 35), ma la pagina non dice di seguire il vetro dello Store. Il cursore mostra solo una percentuale: non compaiono né «Solo in quest'app» né «Torna a seguire Pampa Store» |
| T5 | KO (parziale) | Mini player: un trascinamento verso l'alto che parte dai tasti apre il lettore invece di scorrere la lista. Karaoke senza stato acceso. Diversi elementi NV, il resto va (dettagli sotto) |
| TR | OK | Tutti i valori di T0 sono stati rimessi e verificati. Il volume era sceso a 0 durante la prova e l'ho riportato a 1 |

## T0 · Partenza

- `isKeyguardShowing=false`, nessun sogno o blocco. Il primo comando (`open` con componente esplicito) è andato a buon fine. Va scritto nella forma `pacchetto/Classe`: un `--activity` con il solo nome della classe fallisce con «adb exited with code 1».
- Valori rilevati: volume multimediale (altoparlante) 1/10, tastiera `dev.pampa.keyboard/.ime.FluidKeyboardService`, `user_rotation=0`, `accelerometer_rotation=1`, `font_scale=1.0`, `ui_night_mode=1` (chiaro), animazioni 1/1/1, densità 340 senza forzature (`display_density_forced` vuoto), `refresh_rate_mode=1` (`peak_refresh_rate` e `min_refresh_rate` null), Non disturbare `zen_mode=1`, Wi-Fi 1, Bluetooth 1. Nei Recenti la `.e4` non c'era: in cima Home, poi app di altri.
- La `.e4` installata prima della prova era la vc 31, con certificato `d7a409a3…497e`, uguale a quello dell'APK. `install -r --user 0` → Success alle 23:57:41. Dopo l'installazione: 2.1.0-beta.7 (31), `base.apk` SHA-256 `20cd0123…887950`, identico all'APK.
- Il manifesto ha due launcher (`SoloistProbeActivity` e `ui.MainActivity`). Ho aperto solo `dev.pampa.fluidify.e4/dev.lelonio.square.ui.MainActivity`.
- La sessione Spotify era valida, con la Home già caricata.

## T1 · Difetto d'avvio

Volume multimediale: era già al minimo diverso da zero (1), quindi non l'ho cambiato.

| Ora | Evento |
|---|---|
| 23:58:25 | Tocco sul brano 1 di una playlist generata: suona |
| 23:58:41 | **Pausa arrivata da fuori**: `connect asked for Pause` dal dispositivo Connect `9c27c3fd…` (non era la `.e4`). Io non avevo toccato nulla |
| 23:58:59 | `device became inactive … active device: none`, poi `the connect device let go of playback` e `engine stopped … queue 0/50 … empty=true` |
| 23:59:08 | Premo Play nel mini player. Parte il **brano 9** (indice 8) da 0:00, non il brano 1 da 0:16 → **D1** |
| 23:59:29 | Pausa data da me (brano 9 a 0:21) |
| 23:59:59 | Un solo Home, senza toccare la schermata Home |
| 00:04:59 | `Spotify network lease revoked`: la sessione si chiude dopo 5 minuti di sottofondo |
| 00:12:06 | La `.e4` viene riaperta col componente esplicito. Riconnessione e accesso in 0,8 s, brano 9 caricato in pausa a 0:21 |
| 00:12:19,8 | Play → `engine playing … at 21218ms` alle 00:12:19,97: **circa 0,2 s, stesso brano, stesso punto** |
| 00:12:42,3 | Avanti → indice 8→9, suona alle 00:12:42,86 (0,56 s). È il brano successivo, non quello dopo ancora |
| 00:13:08,8 | Indietro → indice 9→8, suona alle 00:13:12,65 (**3,85 s**). Nel registro: `the connect device did not move off the track within 2.5s; moving the queue directly and rebuilding the device`, e la sessione viene ricostruita |
| 00:13:44,5 | Avanti → indice 8→9 in 0,18 s |

Registro della sola `.e4` (pid 9748, senza `logcat -c`): Play e Avanti dopo la riapertura non si perdono. Messaggi da segnalare:
- un `retrying load … attempt 2 of 3: Failed` sia alla riapertura sia dopo Indietro, entrambi risolti;
- `couldn't load context info because: context is not available` dopo ogni avvio;
- nessun crash né ANR.

Esito: **OK**. Il difetto da provare non si ripresenta. Restano D1 e la lentezza di Indietro (D2), descritti sotto.

## T2 · Fluidità dei menu

- Sequenza: `gfxinfo reset` alle 00:15:15. Poi 5 aperture e chiusure del menu «…» di un brano in Cerca (Ricerche recenti), 5 del menu di un brano in playlist (con pressione lunga: nelle righe della playlist il «…» non c'è) e il foglio Aggiungi a playlist, aperto e chiuso con Indietro senza aggiungere nulla.
- `dumpsys gfxinfo` alle 00:20:30:

| Misura | Valore |
|---|---|
| Fotogrammi disegnati | 15851 |
| Fotogrammi lenti | 3469 (21,89%); legacy 9043 (57,05%) |
| Percentili 50 / 90 / 95 / 99 | 12 / 22 / 28 / 38 ms |
| Percentili GPU 50 / 90 / 95 / 99 | 5 / 9 / 15 / 20 ms |
| Vsync mancati | 105 |
| Input in ritardo | 7693 |
| Thread UI lento | 465 |
| Comandi di disegno lenti | 2648 |

  Sono quasi 16 000 fotogrammi in circa 5 minuti: l'app ridisegna di continuo anche quando è ferma. Con la frequenza adattiva, la mediana di 12 ms supera il budget di 8,3 ms dei 120 Hz.
- Difetto corretto, riprova: menu dello stesso brano aperto, chiuso e riaperto, poi «Vai all'album». **Funziona**: si apre la pagina dell'album giusto (`t2-vai-album-seconda-apertura.png`).
- Menu delle cuffie nel lettore: **NV**, non c'erano AirPods collegate.

## T3 · Pillola della barra in basso

Colore dell'icona Home misurato sulle catture (pixel più saturo):

| Caso | Cattura | Icona | Leggibile |
|---|---|---|---|
| Copertina chiara | `t3-pillola-chiara.png` | arancio-marrone (142,53,12) | sì |
| Copertina scura (bianco e nero) | `t3-pillola-scura.png` | indaco (80,76,199) | sì |
| Copertina molto colorata (fucsia) | `t3-pillola-colorata.png` | magenta (157,0,78) | sì |
| In pausa, dopo 3 s e dopo 8 s | `t3-pillola-pausa*.png` | **magenta (157,0,78), invariato** | sì |

In tutti e tre i casi la scheda selezionata si distingue: pillola grigio chiaro, icona ed etichetta colorate. Col brano fermo, però, la pillola **non passa all'accento dell'app**. L'indaco (80,76,199), che compare con le copertine grigie e all'avvio in pausa, sembra essere quell'accento. Anche alla riapertura delle 00:12, in pausa, l'icona era arancio (dalla copertina). → **KO**.

Mentre si scorre, la barra si richiude in una pillola compatta: in quella forma la scheda selezionata non si vede più. Per la cattura colorata ho dovuto scorrere un po' indietro.

## T4 · Vetro di Pampa Store

- `com.pampa.store` installato: 1.9.1, vc 35, aggiornato il 4/11. Non l'ho aperto.
- Impostazioni › App: card «Aspetto del vetro», valore «Di serie». **Nessun testo** che dica di seguire Pampa Store.
- Ho spostato il cursore: il valore diventa «64%» e non compare «Solo in quest'app». Non esiste un tasto «Torna a seguire Pampa Store». Ho rimesso il cursore in fondo e la pagina mostra di nuovo «Di serie» (`t4-cursore-ripristinato.png`).
- Ipotesi da verificare: lo Store 1.9.1 forse non pubblica ancora il valore del vetro. Tra i suoi fornitori di contenuti ci sono solo `InitializationProvider` e `pampai.StoreToolHostProvider`. → **KO** (oppure Store troppo vecchio: da controllare con una versione dello Store che condivida il vetro).

## T5 · Giro visivo

| Elemento | Esito | Riscontro |
|---|---|---|
| Home: segnaposto che pulsano | NV | Contenuti già in cache: il caricamento non si è visto |
| Home: volti degli amici | NV | In Home non c'è nessuna sezione amici, nemmeno scorrendo fino a «Riascolta» |
| Cerca: scorrere col pollice sul bordo destro, sopra i «…» | OK | La lista scorre e nessun menu si apre (`t5-cerca-confronto.png`) |
| Cerca: ricerca senza risultati | NV | Spotify restituisce sempre risultati, sia per «azxqvzxqv» sia per una stringa di 20 caratteri: lo stato vuoto non è raggiungibile |
| Playlist, copertina chiara | OK | Indietro e capsula Condividi/«…» leggibili su vetro chiaro |
| Playlist, copertina scura | OK | La capsula passa al vetro scuro con icone bianche. Chiusura dell'intestazione pulita, senza velature (`t5-playlist-scura*.png`) |
| Lettore: Ripeti in tre stati | OK | Spento → tutti (cerchio acceso) → questo brano (cerchio con «1») → spento (`t5-ripeti-confronto.png`). Su sfondo scuro il cerchio è poco contrastato |
| Lettore: Casuale | OK | Acceso e spento. Lasciato spento |
| Lettore: Traduzione | OK | Glifo pieno da acceso, righe tradotte sotto il testo |
| Lettore: Karaoke | **KO** | Il tocco apre una capsula verticale che copre il tasto Traduzione e si richiude da sola in circa 3 s. Il glifo resta vuoto: nessuno stato acceso visibile (`t5-karaoke-confronto.png`) |
| Lettore: Crediti | OK | La pagina Info con Artista e Crediti si apre |
| Mini player: scorrere col pollice su Avanti e Play/Pausa | **KO** | Trascinare verso l'alto partendo da Avanti o da Play apre il lettore a tutta pagina invece di scorrere la lista sotto. La riproduzione non è cambiata (`t5-mini-confronto.png`) |
| Libreria › Statistiche: tessere Ascolti e Minuti | OK | 7 ascolti, 62 minuti |
| Statistiche: Mostra/Nascondi dettagli | OK | «Come leggere il riepilogo» si apre e si chiude |
| Impostazioni: Licenze | OK | Si apre e si chiude (7 voci) |
| Impostazioni: Novità | NV | Non l'ho trovata né in Informazioni né in Orologio. In Informazioni ci sono solo «Già aggiornata» e «Cerca aggiornamenti» |

## Difetti trovati

- **D1 · Play dopo una pausa arrivata da un altro dispositivo riparte dal brano sbagliato.** Un altro dispositivo Connect dell'account mette in pausa la `.e4` e poi la rende inattiva («let go of playback», coda vuota, indice 0). A quel punto Play rifà la coda `50 items at 8` e suona il brano 9 da 0:00. Atteso: il brano 1 da 0:16.
- **D2 · Indietro lento.** Ci vogliono 3,85 s, perché il dispositivo Connect non lascia il brano entro 2,5 s e la `.e4` ricostruisce la sessione. Avanti, invece, richiede 0,2–0,6 s.
- **D3 · In pausa la pillola resta del colore della copertina** (T3).
- **D4 · Il legame del vetro con Pampa Store non compare** (T4).
- **D5 · Il mini player cattura il trascinamento verticale** e apre il lettore (T5).
- **D6 · Karaoke senza stato acceso**: la capsula si apre, copre Traduzione e si richiude da sola (T5).
- **D7 · Ridisegno continuo**: circa 16 000 fotogrammi in 5 minuti, 21,9% lenti, mediana 12 ms (T2).

## Difetti visivi in tutta l'app

Ho guardato tutte le 64 catture (nessun video).

1. **Home, intestazione**: sotto «Fluidify» compare l'identificativo grezzo dell'account Spotify («Spotify · <id di 28 caratteri>») invece del nome. Nell'avatar in alto a destra c'è un glifo grande e tagliato, illeggibile, su un cerchio grigio scuro (`t0-home.png`).
2. **Bordo alto, contenuto sotto il titolo**: scorrendo, il testo della pagina passa sotto il titolo compresso senza essere coperto. In Statistiche si vede la scritta fantasma del brano del mese accanto a «Il tuo mese in musica» (`t5-statistiche-dettagli-aperti.png`). In Cerca i risultati finiscono sotto l'orologio della barra di stato (`t5-cerca-confronto.png`, a destra). In Home i titoli di sezione passano sotto «Fluidify».
3. **Menu del brano in playlist (vetro)**: attraverso il pannello si legge il titolo della riga sottostante, accanto a «Vai all'artista» (`t2-menu-playlist.png`).
4. **Foglio Aggiungi a playlist**: è largo metà schermo e ancorato in basso a sinistra. A destra delle voci si legge il testo della riga sottostante (`t2-foglio-aggiungi.png`).
5. **Barra in basso (vetro)**: dentro la pillola Home si legge il titolo della riga che sta sotto, sfocato (`t3-pillola-*.png`). Nel campo di Cerca compaiono macchie colorate sfocate (`t5-cerca-vuota*.png`).
6. **Testo nel lettore**: con l'app in pausa una parola della riga karaoke resta sollevata sopra la riga (`t5-testo.png`). Nella riga del testo dentro la copertina le righe sono tagliate a metà in alto e in basso (`t5-lettore-canvas.png`).
7. **Lettore, bianco e nero**: sotto i comandi c'è una sfumatura viola che non viene dalla copertina, forse un resto del brano precedente (l'ho vista nel lettore alle 00:22; quella cattura è stata poi sovrascritta da `t3-pillola-colorata.png`).
8. **Info › Crediti**: i ruoli sono in inglese («main artist», «producer») in un'interfaccia italiana. Il segmento attivo, fucsia con testo fucsia scuro, ha poco contrasto. In basso resta evidenziato «Copertina» mentre è aperta la scheda Info (`t5-crediti*.png`).
9. **Statistiche**: tra gli artisti più ascoltati, «Daft Punk, Pharrell Williams, Nile Rodgers» compare come un artista a parte, separato da «Daft Punk». La pillola mobile «Riepilogo parziale» copre l'ultima riga (`t5-statistiche.png`).
10. **Impostazioni › App**: la card «Aspetto del vetro» è attaccata alla card Tema senza spazio. La didascalia sul tema chiaro e scuro sta sotto il cursore del vetro invece che sotto Tema (`t4-app-aspetto.png`).
11. **Impostazioni › Orologio**: le didascalie («Tieni l'orologio vicino…», «Beta: …») hanno un rientro diverso da quello dei titoli. «Canale degli aggiornamenti» ha uno stile diverso dagli altri titoli (`t5-orologio.png`).
12. **Cerca**: l'etichetta «E» dei brani espliciti sta a destra, accanto al «…», mentre nella playlist sta nella riga dell'artista (`t2-cerca.png`). Sopra la barra in basso spunta l'intestazione «PLAYLIST», schiacciata tra il mini player e il campo.
13. **Libreria**: una tessera della griglia è grigia, con una sola barretta verticale al posto della copertina (`t5-libreria.png`).
14. **Playlist**: la riga in pausa mostra ancora l'equalizzatore «in riproduzione» sulla copertina (`t3-pillola-pausa.png`). Scorrendo, la maniglia di scorrimento rapido esce tagliata dal bordo destro (`t5-playlist-scura-chiusura.png`).
15. **Accessibilità**:
    - le righe della lista sotto il lettore aperto restano nell'albero di accessibilità;
    - i tasti Traduzione e Karaoke non hanno etichetta;
    - «Ripeti» non dice in quale stato è;
    - il cursore «Aspetto del vetro» manca dall'albero;
    - gli interruttori delle Impostazioni risultano come testo;
    - «Precedente» a volte manca dall'albero.
16. **Riapertura delle 00:12**: per un istante l'albero di accessibilità mostrava «Riprova» ed «Esci», poi la Home si è caricata normalmente.

## Interferenze esterne

Né io né l'app le abbiamo provocate:
- dispositivo Connect `9c27c3fd-a362-4d69-9b95-ec474f50e031`: **Pausa** alle 23:58:41 e **Avanti** alle 00:23:40. L'Avanti ha fatto saltare un brano durante T3, che ho rifatto;
- volume multimediale **da 1 a 0** alle 00:13:16–18, con 13 `adjustSuggestedStreamVolume(… ADJUST_LOWER …) from android uid:1000` di fila, come un tasto volume tenuto premuto. Io non ho mandato tasti di volume.

Un altro client Spotify dell'account potrebbe essere stato attivo durante la notte.

## Ripristino (TR)

| Valore | T0 | Fine | Differenza |
|---|---|---|---|
| Volume multimediale (altoparlante) | 1 | 1 | Durante la prova era sceso a 0 (vedi sopra). Rimesso a 1 con `cmd media_session volume --stream 3 --set 1` e verificato (`volume_music_speaker=1`, altoparlante 1/10) |
| Tastiera | FluidKeyboardService | uguale | — |
| Rotazione | 0 / auto 1 | uguale | — |
| Dimensione testo | 1.0 | uguale | — |
| Tema | chiaro (1) | uguale | — |
| Animazioni | 1/1/1 | uguale | — |
| Densità | 340, non forzata | uguale | — |
| Frequenza | modo 1, picco null | uguale | — |
| Non disturbare | 1 | uguale | — |
| Wi-Fi / Bluetooth | 1 / 1 | uguale | — |
| Recenti | `.e4` assente | `.e4` assente | Scheda tolta con `cmd activity stack remove` (task 15911). L'ordine è quello di T0 |
| `.e4` | pausa | pausa | — |
| Vetro della `.e4` | Di serie | Di serie | Spostato e rimesso |
| Casuale / Ripeti | spenti | spenti | — |
| Fluidify vero | ultimo aggiornamento 3/12 | invariato | Mai aperto |

Altre note:
- Account Spotify: nessuna modifica. Niente brani salvati, niente playlist toccate, niente messo in coda a mano. La coda è cambiata solo perché ho fatto partire dei brani di due playlist.
- Ricerche: ho scritto «taylor swift» e due stringhe senza senso. Le Ricerche recenti, ricontrollate dopo, non risultano cambiate.
- Pampa Store non è stato aperto.
