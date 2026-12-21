# Revisione di tutta l'app, 21 dicembre 2026: mandato comune

Richiesta di Alessio (21/12, sera):

> voglio che fai delle revisioni lungo tutta l'app. Pensavo di farne almeno 4: una sulla grafica e coerenza visiva
> lungo tutta l'app (questa ad effort xhigh, ma deve andare veramente deep e analizzare tutto per bene pk l'app è molto
> grande e ci sono tante cose da controllare), una sul funzionamento della riproduzione normale sia con soloist sia con
> il player integrato, concentrandosi sul mix dei due, una sulle airpods e il loro funzionamento (ora partono
> correttamente, controlliamo comunque possibili miglioramenti vari, e cose come le prestazioni, il funzionamento ecc),
> e infine una sulla coerenza funzionale delle app: le funzioni devono fare quel che dicono lungo l'app, essere
> coerenti, ed essere descritte in maniera minimale ma corretta.

## Che cos'è l'app

Fluidify, lettore Spotify non ufficiale per Android e Wear OS (GPLv3, derivato da Square). Moduli: `app` (telefono e
tablet), `core` (Media3, player librespot in Rust), `soloist` (il player ufficiale di Spotify in un processo separato,
lossless), `wear`, `wear-protocol`. L'interfaccia usa il **Fluid Engine** (sottomodulo `engine`, qui R39.1).

Codice da rivedere: ramo `t3/fluidify-4`. Il codice è lo stesso da `0499f5c7` in poi: dopo cambiano solo documenti.

## Le revisioni

| sigla | area |
|---|---|
| G1 | Grafica: struttura dell'app, Home, Cerca, Libreria, playlist/album/artista, cronologia, statistiche, Wrapped, menu, fogli, componenti e tema |
| G2 | Grafica: lettore, mini lettore, pannello del tablet, testi, coda, dispositivi, Jam, video, widget, notifiche, DJ |
| G3 | Grafica: Impostazioni, accoglienza, account, pagine AirPods, pagine di Soloist, e tutta l'app dell'orologio |
| R | Riproduzione: Soloist, player integrato (librespot), e soprattutto i passaggi fra i due |
| A | AirPods: funzionamento, prestazioni, batteria, miglioramenti |
| F | Coerenza funzionale: ogni funzione fa quello che dice, ovunque allo stesso modo, descritta in modo minimo e giusto |

## Regole

1. **Sola lettura.** Non si cambia un file seguito da git, non si fa commit, push, `git switch`, `git stash`, né si
   sposta il sottomodulo. La copia è in comune con gli altri revisori.
2. **Niente Gradle.** Le immagini le prepara un agente solo (sotto). Se per provare un difetto serve un test, scrivi il
   testo del test nel rapporto: lo eseguiamo noi.
3. Niente pubblicazioni, niente messaggi fuori da qui, niente dispositivi, niente segreti nei rapporti.
4. Il codice dell'engine si legge e non si cambia. Un difetto dell'engine si segna come «richiesta all'engine».
5. **Parti dall'idea che un difetto ci sia.** Il compito è trovare quello che non va, non confermare che va bene. I
   documenti in `docs/` raccontano cosa si voleva fare: si leggono **dopo** aver guardato il codice, per capire se una
   stranezza è voluta. Non sono una prova che funzioni.
6. **Leggi il codice per intero nella tua area**, non a campione. Alla fine elenca i file letti tutti, quelli letti in
   parte e quelli non letti: un buco dichiarato va bene, uno nascosto no.
7. Rileggi ogni difetto grave prima di scriverlo, cercando attivamente il motivo per cui potrebbe essere sbagliato
   (un controllo più in alto, un valore dell'engine, un caso che non può accadere).

## Come si scrive un difetto

`sigla-numero` · gravità · `file:riga` · che cosa succede a chi usa l'app, con un esempio concreto · perché (il codice)
· rimedio proposto in una o due frasi · sicurezza (**certo** dal codice, **probabile**, **da vedere sul telefono**).

Gravità: **alta** (non funziona, si perde qualcosa, si vede male subito), **media** (si nota nell'uso normale),
**bassa** (rifinitura). Separa sempre:

- **Difetti**: c'è una regola, una promessa o un pezzo gemello che lo contraddice.
- **Miglioramenti**: funziona, ma si può fare meglio. Pochi, scelti, con il vantaggio e il costo.
- **Scelte di gusto**: da chiedere ad Alessio, con due o tre alternative.

Un «a posto» vale solo con l'elenco di che cosa hai provato a rompere.

## Rapporto

In italiano semplice (Alessio non è uno sviluppatore): prima 5–10 righe con le cose più importanti, poi le tabelle, poi
i file letti. Consegnalo **per intero come messaggio finale**, e salvane una copia in
`/home/builder/verifiche-private/fluidify-revisione-app-21-12/<SIGLA>.md`.

## Griglia della grafica (G1, G2, G3)

Le tre aree compilano la **stessa** griglia coi valori veri letti nel codice (dp, sp, stile, colore, `file:riga`), così
si possono confrontare fra loro. Una riga per schermata, foglio o dialogo; poi le differenze fra gemelli.

| voce | che cosa si scrive |
|---|---|
| Margini e ritmo | margine laterale, distanza fra sezioni, fra righe, spazio in fondo sopra la barra e il mini lettore |
| Raggi | copertine, schede, righe, fogli, tasti: valore, e se i raggi annidati tornano |
| Testi | stile per titolo di pagina, titolo di sezione, riga, sottotitolo, nota; pesi; maiuscole; tagli e a capo |
| Righe | altezza, misura della copertina, posizione di «…», segni (E, scaricato, video), stato «in riproduzione» |
| Tasti | misura del bersaglio (almeno 48 dp), forma, vetro o pieno, gerarchia: una sola azione principale |
| Icone | famiglia, misura, peso, stessa icona per la stessa azione ovunque |
| Colori | ruoli del tema e non valori fissi; contrasto (4,5:1 testo, 3:1 icone e testo grande) chiaro e scuro, e sopra le copertine |
| Vetro | pezzi dell'engine e non copie a mano; niente vetro sopra vetro; leggibilità |
| Movimento | morph dell'engine secondo `docs/piano-4.0/MORPH-TASTI.md`; niente comparse di colpo; durate e molle uguali; «riduci animazioni» |
| Stati | caricamento, vuoto, errore, senza rete, senza accesso, disattivato: ci sono tutti? si somigliano? |
| Fogli, menu, dialoghi | stesso pezzo dell'engine, ordine delle azioni, tasto distruttivo, chiusura |
| Adattamento | tablet, orizzontale, schermo piccolo, testo al 200%, da destra a sinistra, ritaglio della fotocamera |
| Accessibilità | descrizioni, ruoli, ordine, stato letto da TalkBack |

Cerca soprattutto **le incoerenze**: due schermate che fanno la stessa cosa in due modi, valori scritti a mano dove
esiste un pezzo comune, pezzi vecchi rimasti accanto a quelli nuovi.

**Immagini.** Un agente le prepara mentre leggi, in
`/home/builder/verifiche-private/fluidify-revisione-app-21-12/immagini/` (elenco in `INDICE.md`). Nel repository ci sono
già `docs/piano-4.0/prove-notte-tab`, `docs/piano-4.0/revisioni/MORPH-AIRPODS8`, `docs/screenshots` (vecchie: possono non
corrispondere più al codice). Guardale davvero, ingrandendo, e indica quale immagine mostra il difetto. Le immagini di
prova non hanno il vetro vero né le copertine vere: per vetro e sfocature vale il codice. Se alla fine della lettura non
ci sono ancora, consegna quello che hai e scrivi quali ti servono: ti arriveranno in questo stesso thread.

## Già deciso o già annotato: non riaprire

- Morph dei tasti: regola di Alessio in `MORPH-TASTI.md`. La capsula del lettore resta com'è.
- La testata di playlist, album e artisti diventerà un pezzo dell'engine nella R40 (`engine/ST-07.md`):
  `PlaylistScreen.kt` non si riscrive adesso. I difetti si segnano lo stesso.
- Tinte sopra le foto (FY-67): decide Alessio.
- Audio T2, T4, T7, W1, W2: annotati in `revisioni/AUDIO-20-12.md`.
- `requestFocus` avvisa le AirPods anche per un play nostro; «Condividi» sui file del telefono dà un link inutile: noti.
- Soloist segue sempre la normalizzazione dell'app; download con Soloist di serie solo su Wi-Fi: scelte di Alessio.
- Nuovi pezzi R39 non ancora adottati: maniglia della coda, download interrompibili, interruttori e dialoghi
  dell'orologio. Se la tua area ne ha bisogno, scrivi dove.

Se trovi che una di queste scelte causa un danno vero e non previsto, scrivilo: è l'unico motivo per riaprirla.
