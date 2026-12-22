# Lavori che partono dopo i sei lotti in corso

Lista unica, per non perdere niente. Base di partenza: `t3/fluidify-4` dopo l'unione di «coerenza» e «lettore». Per ogni voce vale il rapporto indicato; le scelte sono in [DECISIONI.md](DECISIONI.md).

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

## Richieste all'engine da mandare insieme (dopo le revisioni)

- Orologio: margine in fondo a `FluidWearList` e 48 dp minimi in `FluidWearListRow` toccabile (G3b-01, 02, 13); sillabazione nei titoli delle righe (G3b-12); icona di `FluidWearToggleRow` a 24 invece di 40; nomi per TalkBack della pressione lunga in `FluidGlassDisc`; `enabled` in `FluidWearPill`; parole di dialoghi e «tira per aggiornare» in tutte le lingue.
- Telefono: pomello scuro dell'interruttore su piste chiare (G3b-08); colore della sfumatura in `FluidWelcome` = colore del foglio (G3b-19); riga «Licenze» a 48 dp e in grassetto (G3b-17); titolo del Wrapped su due righe al 200% (B-14).
- ST-07 (R40): la sfumatura della testata deve partire dall'altezza vera del titolo; con titolo su due righe o testo al 200% il contrasto scende fino a 1,0:1 (B-01).

Dal ramo «lettore» (capitolo 10 del suo rapporto): `FluidGlassTabs` senza nessuna scelta accesa; la lente che non segue la scelta fra due schede larghe uguali (`initialized` dev'essere uno stato, `FluidGlassTabs.kt:877`); `FluidReorderState` con partenza e arrivo; azioni di TalkBack ai capi della lista riordinabile; `FluidMarkdown` legge `surfaceVariant` trasparente come pieno (aggiunta alla FY-89); indicatore ad anello.

## Domande per Alessio, da fare di giorno

**Quattro scelte di gusto, con le immagini** (ramo `t3/fluidify-lettore-21-12`, `scelte-alessio/`, `287e58ab`; in arrivo una variante di mezzo per aura e Canvas). Si mostrano le immagini in chat e si chiede col tool delle domande:
1. colore delle parole: più leggibile (A, adesso) o più vicino alla copertina (B);
2. luce dietro al lettore con copertina in tinta unita: com'era, ombre (A), ferma (B), via di mezzo (C, da vedere);
3. pagina con copertina bianca nello scuro: grigio scuro (A) o più chiara (B; parere dell'orchestratore: B);
4. Canvas quasi bianco: com'è (A), più scuro (B), scurito solo dove ci sono le parole (da vedere).

- Canvas quasi bianco col tema scuro: nome della playlist e minuti, fuori dal vetro, si leggono male (2,0–2,5:1). Scurire un po' anche il filmato, o lasciarlo com'è?
- L'attesa della rete dura un'ora: va bene?

## Da guardare sul Tab S9 con la nuova `.e4`

Fila dei filtri in Libreria dopo averne scelto uno; titoli in alto senza fondo in Home e Libreria appena scorse; barra piegata al 200%; fila delle lingue nell'accoglienza; Impostazioni al 200% scorse; widget, notifiche e lettore video, mai disegnati nelle prove.
