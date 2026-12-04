# Revisione di W4-U (interfaccia e R26) — critico Muse

- **Cosa**: il ramo `t3/fluidify-interfaccia`, commit `38467a99` confrontato con `e71fadfb`.
- **Chi**: Muse Wonder Full 1.0, sforzo xhigh. È partito il 4/12 alle 17:59.
- **Focus**: l'uso dell'engine, le lingue e l'accessibilità.
- **Letto**:
  - il diff completo e `INTERFACCIA.md`;
  - le schede della skill: storie, condivisione, movimento, tema e manifesto, colori dati, Laboratorio, feedback, regole;
  - i sorgenti della R26 nei punti usati.
- **Prove fatte**: `engine-doctor` («Tutto a posto») e un controllo automatico delle lingue. Nessuna build.
- **Verdetto**: **non ancora**. Prima vanno corretti i punti 1–3; il resto è minore o va guardato sul telefono.

## Tabella

| Criterio | Voto | Perché |
|---|---:|---|
| Correttezza delle voci della parte 1 | 4/5 | Tutte e sei le voci sono fatte. Pesano la corsa della condivisione (2) e la scelta di Soloist (1) |
| Aggancio della R26 | 5/5 | Sottomodulo, `engine.commit` ed `engine.properties` allineati a `68e36130`; `engine-doctor` dà «Tutto a posto»; le etichette sono passate all'host, alla riga e alla sezione |
| Wrapped su `FluidStories` | 3/5 | Migrazione completa e ripieghi tolti; audio e `ON_STOP` intatti. Due buchi nel ciclo di vita della condivisione (2, 3) |
| Dati salvati | 3/5 | Migrazione delle ricerche recenti pulita e provata, ma nascondere Soloist cancella la scelta salvata (1). La chiave di `pureLossless` rimasta è innocua: l'interruttore non è mai stato mostrato |
| Nessuna regressione senza Soloist | 4/5 | A leggere il codice regge; le corse complete sono quelle del rapporto, non ripetute |
| Uso dell'engine secondo la skill | 4/5 | La ricetta delle storie è seguita quasi alla lettera. Scostamenti ai punti 3, 4 e 5 |
| Lingue | 4/5 | Complete in 8 lingue, verificate con un programma; le 30 parole di `shareLabels` sono tutte. Il «vous» francese è coerente. Resta un residuo di portoghese europeo (6) |
| Accessibilità | 4/5 | TalkBack, testo enorme, «Rimuovi animazioni» fino all'aurora ferma e bersaglio di 48 dp a posto. Resta un dubbio sul contrasto con l'aurora (7) |
| I test provano il comportamento | 3/5 | Buoni su ricerche, Laboratorio, feedback in tedesco e coda. Nessuna prova del flusso di condivisione né dell'effetto di `offered()` sulla scelta salvata (9) |
| Privacy e sicurezza | 4/5 | Condivisione solo al tocco, FileProvider dell'engine, nome del file con il solo anno e la storia, log senza dati. Le uscite però non vengono mai pulite (4) |

## Problemi

1. **Medio · verificato · la scelta di Soloist viene cancellata dove Soloist non c'è.**
   - **Dove**: `FluidifyExperiments.kt:81` e `:90`. Il Laboratorio nasce senza Soloist, e l'engine, alla nascita, dimentica le scelte delle funzioni che non sono nella lista (`FluidLab.kt:459`).
   - **Scenario**: Soloist è acceso. Si installa una versione senza Soloist (la copia `.e4` della prova A18, o un domani una variante dello store). Tornando alla versione con Soloist, lo si ritrova spento in silenzio.
   - **Correzione**: Soloist resta sempre nel Laboratorio come «non disponibile», con la scelta conservata; si nascondono solo la sezione e la riga. In alternativa, chiedere all'engine con una FY.
2. **Medio · verificato · il foglio Condividi può aprirsi dopo che le storie sono chiuse.**
   - **Dove**: `WrappedStories.kt:208`. Il lavoro parte in uno scope che sopravvive alla chiusura, e la pausa arriva solo quando l'immagine è pronta.
   - **Scenario**: tocchi «Condividi», poi chiudi con la X, con Indietro o spegnendo lo schermo mentre le copertine si scaricano. Il foglio compare sopra la home.
   - **Correzione**: pausa subito al tocco. Il foglio si apre solo se le storie sono ancora visibili e nella stessa apertura. Il lavoro si annulla quando le storie non sono più visibili.
3. **Medio · verificato · girando il telefono durante la condivisione, il foglio sparisce e la storia resta in pausa.**
   - **Dove**: `WrappedStories.kt:144`. `share` e `pausedForShare` stanno in `remember`, mentre la scheda chiede lo stato salvato con `FluidShareItem.Saver`.
   - **Correzione**: salvare lo stato dell'oggetto da condividere e della pausa, oppure riprendere da sola la storia se il foglio non torna.
4. **Minore · verificato · le uscite della condivisione non vengono mai pulite.**
   - **Il difetto**: nessuna chiamata a `FluidShareFiles.clean`. Immagini del Wrapped e ZIP del feedback restano in `cacheDir/fluid-share`.
   - **Correzione**: pulirle all'avvio, fuori dal thread principale.
5. **Minore · verificato · il tasto tondo delle storie ha `clip` prima di `fluidPressable`.**
   - **Dove**: `WrappedStories.kt:328`. Le regole vogliono l'ordine opposto, come in `FluidStories.kt:847`: così la crescita al tocco viene ritagliata.
6. **Minore · verificato · è rimasto un residuo di portoghese europeo.**
   - **Dove**: `values-pt/playlist_edit_strings.xml:8`, che dice «ligação» e «sessão iniciada». In brasiliano: «conexão» e «conta conectada».
7. **Sospetto · il contrasto delle parole sull'aurora con i colori della storia.**
   - **Il dubbio**: nel centro di un alone (alfa fino a 0,62, colore spostato del 55% verso l'accento) il contrasto può scendere sotto quello del fondo piatto.
   - **Da guardare**: sul telefono, storia per storia, nella prova A19.
8. **Sospetto minore · con il testo enorme, lo scorrimento della pagina può rubare il gesto «trascina giù per chiudere».**
   - **Da guardare**: nella prova A19, a testo grande. X e Indietro restano.
9. **Minore · verificato · mancano prove.**
   - **Il difetto**: nessuna prova per l'apertura del foglio, la pausa e la ripresa, un fallimento o la rotazione. Il test su «dove Soloist non c'è» parte da una memoria vuota, quindi non vede il punto 1.
   - **Correzione**: una prova per ciascuno dei punti 1–3.

**Non è un difetto**: le ricerche recenti senza il menu «…». Ci sono il trascinamento, l'azione «Togli» di TalkBack, «Annulla» e «Cancella».
