# Lavori che partono dopo i sei lotti in corso

Lista unica, per non perdere niente. Base di partenza: `t3/fluidify-4` dopo l'unione di «coerenza» e «lettore». Per ogni voce vale il rapporto indicato; le scelte sono in [DECISIONI.md](DECISIONI.md).

**Partiti il 23/12 alle 06:1x** da `t3/fluidify-4` (`e08af88b`), sulla Cloud VM, account primario. Ognuno: revisione indipendente, correzioni, unione.

| Lavoro | Ramo | Thread |
|---|---|---|
| Pagine: Home, Cerca, Libreria, playlist, artista (xhigh) | `t3/fluidify-pagine-23-12` | `mcp:launch:b79adc37c159fb942064192bc566fa9b241a32566e7d2cff12365e37679d72fb` |
| Impostazioni, guida, AirPods, Soloist (high) | `t3/fluidify-impostazioni-23-12` | `mcp:launch:2fe5ef5e3dbb8cffe3501a6173513866508f7379b9d243f5bb34f85e7f9b1c4a` |
| Libreria e Home senza rete (high) | `t3/fluidify-senza-rete-23-12` | `mcp:launch:b6aa6c7111b28a64dba8840b5c726e119917ac6714c4f60662ff171758050586` |

## Settimo lotto · Grafica delle pagine del telefono (Opus 5.6 xhigh)

**Regole comuni, prima delle singole voci**
- Titoli di sezione: 28 in Home, 17 in tutte le altre pagine.
- «…» su tutte le righe dei brani, con lo stesso menu della pressione lunga (la lista unica la prepara «coerenza»).
- Riga del brano comune, con brano in corso in grassetto, sfondo leggero e onda (il pezzo comune lo prepara «lettore» in `ui/components`).
- Ordine delle Impostazioni: Account, Riproduzione, Soloist, AirPods, App, Orologio, Informazioni. Nella pagina Informazioni versione e aggiornamenti in cima, permessi in fondo.
- Pagine AirPods: solo titoli e margini come nelle Impostazioni, struttura intatta.
- Artista: «Segui» di vetro, Play unica azione piena. Tessere della Home tutte uguali (152).
- La testata delle playlist arriva con la R40: niente riscrittura prima.

**Voci**
- Da `G1.md`: 02, 05, 07, 08, 09, 10 (solo il ponte), 12, 14–18, 21, 23, 24, 26–49 non già assegnate, S4, S5, M1, M2, M4, M5.
- Da `G3.md`, telefono: 06, 07, 08, 09, 10, 11 (con F-30), 12, 13, 22, 24–28, 30–35, 46, 48, M-2, M-5, M-6, S-3.
- Da `G3-bis.md`: 04, 07, 09, 10, 11, 17 (parte dell'app), 19 («Più tardi»), 21 (freccia).
- Da `G1G2-bis.md`: B-01 (rimedio piccolo sulla sfumatura, il resto nella R40), 03, 04, 05, 06, 08, 09, 10, 11, 14.

## Lotto a parte · Libreria senza rete (Opus 5.6 high)

- B-02: con la rete che cade, Home e Libreria già caricate restano dove sono con l'avviso «senza rete»; niente pagina d'errore. Un buco di pochi secondi non deve far ricaricare tutto due volte.
- Nomi e copertine dell'ultima Libreria salvati per account, per vederla anche riaprendo l'app senza rete; cancellati uscendo dall'account.
- Prima volta senza rete: dire che serve la rete per accedere.
- Aprire una playlist già vista senza rete: dire quali brani si possono ascoltare.

## Ordine di unione e ponti fra i rami

1. AirPods (nessun file in comune con gli altri finora).
2. Riproduzione, poi orologio: hanno in comune `wear/PhoneWearBridge.kt`; la conferma della coda (REV-OROLOGIO, punto 2) va riguardata dopo l'unione.
3. Lettore: dopo la riproduzione. **Ponte:** «In attesa della rete» nel lettore, nel mini lettore e nel widget, leggendo `NetworkWait.waiting`.
4. Coerenza **insieme** ai testi: `remove_all_downloads_confirm` è vera solo con F-3. Controllare le frasi tolte e ancora usate dagli altri rami.
5. Poi il settimo lotto e «Libreria senza rete».

**Chiuso solo in parte per scelta dell'autore della riproduzione:** a Spotify arrivano ancora due ascolti parziali quando un brano cambia lettore (R-15); con DAC «bit-perfect» il timer si ferma di colpo (R-20); togliere o spostare brani mentre Soloist si ricollega non ha effetto (R-7).

## Giro breve sull'orologio, dopo l'unione della riproduzione

Da [REV-OROLOGIO-3](REV-OROLOGIO-3.md), nessuno blocca: 1 playlist scaricata scelta a orologio fermo che resta in attesa (medio); 2 brani in coda che passano nella playlist nuova dopo un riposo; 3 conto dei due minuti da far ripartire a ogni richiesta; 4 limite di dieci minuti con Play premuto e nessun suono (pesa di più con l'attesa della rete della riproduzione); 5 posizione persa al secondo riposo senza rete; 6 `headphone_picker_unavailable` più corta in tedesco e portoghese; 7 `last_context` da cancellare al cambio di account. Più una prova che passi dal vero `WatchPlaybackService`.

## Aggancio della R39.2, prima della nuova `.e4`

Pubblicata il 23/12 alle 6:56 col sì di Alessio: tag `v4.0.0-r39.2`, commit `7ee7333c4206df60e6287db381861d1d156572a9`. Nessuna firma tolta. Da guardare nell'app: barra in alto al cambio di zona (M-201), menu che non si chiude quando esce un tasto (M-211), `FluidPillAction` al 200% (P-140): se nell'app ci sono rimedi per questi tre, si tolgono. Si aggancia dopo l'unione dei testi e degli ultimi tre lavori, insieme alla serie completa. Guida: come per la R39.1.

**E-155 (23/12 sera):** l'engine ha corretto il titolo grande che sparisce aprendo la barra laterale; forse esce come R39.3. Se c'è già al momento dell'aggancio si prende quella, altrimenti R39.2 senza aspettare.

## Richieste all'engine, secondo gruppo (mandate il 23/12 alle 23:3x come FY-98…FY-102)

Cerchi non tondi a certe densità (FY-98, difetto); contrasto di filtro scelto, crocetta della ricerca e pallini spenti (FY-99); posto per un marchio nella barra in alto (FY-100, **non serve più a Fluidify**: dal 24/12 la Home usa la barra dell'engine col nome come titolo); pagine Diagnostica, aggiornamenti e licenze con lo stile dell'app (FY-101); piccole, fra cui `held` pubblico (FY-102). Quando si aggancia una versione che le contiene, togliere i rimedi nell'app: `Round`, `ExpandingGroup`, `fluidStatusBarFade` copiata, foglio di Soloist tenuto fermo a mano.

## Richieste all'engine (mandate il 23/12, in lista come FY-93…FY-97)

- Orologio: margine in fondo a `FluidWearList` e 48 dp minimi in `FluidWearListRow` toccabile (G3b-01, 02, 13); sillabazione nei titoli delle righe (G3b-12); icona di `FluidWearToggleRow` a 24 invece di 40; nomi per TalkBack della pressione lunga in `FluidGlassDisc`; `enabled` in `FluidWearPill`; parole di dialoghi e «tira per aggiornare» in tutte le lingue.
- Telefono: pomello scuro dell'interruttore su piste chiare (G3b-08); colore della sfumatura in `FluidWelcome` = colore del foglio (G3b-19); riga «Licenze» a 48 dp e in grassetto (G3b-17); titolo del Wrapped su due righe al 200% (B-14).
- ST-07 (R40): la sfumatura della testata deve partire dall'altezza vera del titolo; con titolo su due righe o testo al 200% il contrasto scende fino a 1,0:1 (B-01).

Dal ramo «lettore» (capitolo 10 del suo rapporto): `FluidGlassTabs` senza nessuna scelta accesa; la lente che non segue la scelta fra due schede larghe uguali (`initialized` dev'essere uno stato, `FluidGlassTabs.kt:877`); `FluidReorderState` con partenza e arrivo; azioni di TalkBack ai capi della lista riordinabile; `FluidMarkdown` legge `surfaceVariant` trasparente come pieno (aggiunta alla FY-89); indicatore ad anello.

## A che cosa serve davvero la chiave personale (per il ramo dei testi)

Letto nel codice dall'autore del ramo «coerenza» (`0cd23100`, 22/12), non ancora visto su un telefono.

- **Telefono, solo con la chiave:** importare gli ascolti recenti; nome e foto del profilo; descrizione delle playlist; generi nella pagina di un artista; gli strumenti dell'assistente che leggono o cambiano le playlist.
- **Telefono, solo riserva** se Spotify non risponde all'accesso normale: album salvati, artisti seguiti, ricerca, Home, elenco e brani delle playlist, pagina artista, seguire e salvare, modificare le playlist.
- **Orologio:** da `b9ec9bb2` Album e Artisti arrivano dalla sessione normale, come sul telefono; la chiave è solo riserva.

Dopo `b9ec9bb2`: `needs_your_app` non è più usata (si toglie in otto lingue); `library_needs_app` esce solo quando Spotify non ha dato l'elenco e la chiave sarebbe un'altra strada, per esempio «Spotify non ha dato l'elenco. Con una chiave personale si può riprovare.»; `connect_app_in_settings` resta solo sull'orologio, nello stesso caso.

Frasi da correggere in otto lingue, perché il codice le smentisce: `onboarding_key_intro`, `library_needs_app`, `web_api_expired_body`, `disconnect_key_keeps`, `needs_your_app`. In più, da REV-COERENZA-A: il doppio «Facoltativo» nella guida; «Sign out?» in inglese; la frase dei «Brani che ti piacciono» detta due volte in «Rimuovi tutti i download»; «telefono»/«dispositivo», «Libreria» maiuscola, virgolette; `soloist_effects_off` e le `effect_quality*` senza più uso.

## Orologio da solo: frasi che mancano (col ramo dei testi, in otto lingue)

Dal rapporto del giro breve (`OROLOGIO-21-12.md`). Il codice comune lo sa già, l'orologio non lo dice:
1. brani tutti non disponibili: la musica si ferma e basta (`onNothingPlayable`, `WearApp`);
2. attesa della rete: «In attesa della rete» (`NetworkWait`);
3. Play con un PC che suona e il motore vuoto: il tasto torna su Play senza spiegazione.
4. `headphone_picker_unavailable` resta tagliata: tedesco «Bluetooth lässt sich nicht öffnen», portoghese «Não abriu os ajustes de Bluetooth».

Alla coerenza, nel costruttore che sta cambiando: `networkPresent = { app.standalone.network.route.value != Route.NONE }`.

## Dopo: ombra dei vetri col taglio dritto

Trovata disegnando le schermate del trailer (24/12). L'ombra di alcuni vetri finisce con un taglio dritto: sotto i tasti della playlist (`PlaylistScreen.kt`, la testata taglia a `:1732`, la dissolvenza a `:1294`) e attorno a «Copertina · Testo · Info» nel lettore, causa non cercata. In Scuro non si vede, in Chiaro appena.

## Dopo: due prove dell'orologio che dipendono da una corsa precedente

In `wear/.../screenshots/PlayerScreenshots`: `ambientLowBitHasNoImage` (riga 112) e `enteringAmbientDimsThePlayerInPlaceAndKeepsTheAppUnderneath` (riga 148) rileggono PNG che una copia pulita non ha, quindi lì cadono senza Roborazzi in registrazione. Devono disegnare da sole quello che confrontano. Trovato il 25/12 dalla prova su Colab.

## OBBLIGATORIO nella prossima versione: il nome utente del PC nella libreria Rust

`libsquarecore.so` porta dentro circa 600 percorsi della macchina che la compila (`C:\Users\<nome>\.cargo\…`): niente chiavi né account, e c'è già nella 2.0.1 e nella beta.7 pubbliche. Rimedio: `--remap-path-prefix` nella compilazione Rust (`core/build.gradle.kts`), attento a non sostituire i parametri che ci sono già (pagine da 16 KB). Lasciato per non rifare la firma il 25/12.

## Dopo: il mini lettore nella pagina di accesso

Chi nella 2.0.1 era uscito dall'account, aprendo la 3.0 vede nella pagina di accesso il mini lettore con l'ultimo brano della coda di prima. Era così anche nella 2.0.1. Con nessuno dentro non dovrebbe esserci (visto sull'emulatore il 25/12, caso `uscito`).

## Dopo: Aria e le playlist

La parte di Fluidify è pronta e resta nel catalogo (conferme vere, `invalid_tracks`, `operationId`). PampAI 2.0.0 non monta creare, rinominare e aggiungere, salvo diversa scelta di Alessio: le sue regole rifiutano le letture che servono prima dell'azione. Quando PampAI le corregge: prova insieme sull'S25 col copione, poi rimettere le azioni nella frase di `routerHint` (`bridge/FluidifyToolHost.kt`).

## Dopo: playlist lunghe che cambiano ogni giorno

Una playlist scaricata di più di 200 brani, che cambia ogni giorno, letta una volta al giorno e mai aperta, non legge mai due volte lo stesso elenco: i brani tolti restano sul telefono (nella prova 850 invece di 250 in 60 giorni). Non si perde niente, si occupa spazio. Rimedio dell'autore, non provato: ricordare quali brani mancavano all'ultima lettura intera e togliere solo quelli che mancano anche a questa. Poche righe sul telefono; per il polso il conto va fatto sull'orologio.

## Dopo: indice dei download rovinato

Rarissimo. Riguarda l'indice della 3.0: quello della 2.0.1, mancante o rovinato, si ricostruisce già dalle schede dei brani (`fromTheCards`, 24/12), e la stessa strada potrebbe bastare qui. Oggi l'app si apre e lo dice, ma non scarica più niente: se ne esce solo cancellando i dati dell'app. Proposta dell'orchestratore: nella pagina dei download un tasto «Ricomincia», con conferma, che toglie indice e brani vecchi insieme, così non restano file che nessuno vede. Con un indice di una versione futura non si offre: basta aggiornare. Non blocca la 4.0.

## Dopo: una parola in più dal motore Rust

Musica passata qui **in pausa** mentre cade la rete: al ritorno può partire da sola. Il motore, quando dice «carico», deve dire anche se poi suonerà o resterà in pausa. Punti e righe in `RIPRODUZIONE-21-12.md`, «La parola che manca dal motore» (`5be7dff2`); la prova c'è già (sequenza 261). Raro, non blocca la 4.0.

## Domande per Alessio, da fare di giorno

Le quattro scelte di gusto con le immagini sono fatte (22/12, in `DECISIONI.md`): A, C, A, C.

- Nessuna in attesa: il 22/12 verso le 16:00 Alessio ha scelto attesa della rete di 15 minuti e titolo lungo che scorre. Sfondo del lettore scelto anch'esso (in `DECISIONI.md`): fatto, Alessio guarda le immagini vere prima dell'unione.

## Da guardare sul Tab S9 con la nuova `.e4`

Fila dei filtri in Libreria dopo averne scelto uno; titoli in alto senza fondo in Home e Libreria appena scorse; barra piegata al 200%; fila delle lingue nell'accoglienza; Impostazioni al 200% scorse; widget, notifiche e lettore video, mai disegnati nelle prove.
