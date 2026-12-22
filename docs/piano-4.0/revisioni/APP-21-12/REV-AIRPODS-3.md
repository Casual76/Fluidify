# Terza revisione AirPods, stretta (`3f65eee3` → `56112010`)

Copia completa, con tabelle dei conti e testo della prova da aggiungere: [REV-AIRPODS-3.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-AIRPODS-3.md)

**Come ho controllato.** Ho compilato fuori dal progetto le classi vere di coordinatore, nucleo, ricordo del volume, indirizzi e cenni, e le ho eseguite con un telefono finto. Ponte col lettore, Soloist e librespot li ho solo letti, sul ramo della riproduzione a `13ac933c`. Ho rifatto 88 prove, tutte verdi; le 2.289 totali restano un numero dell'autore.

«Coordinatore» = `airpods/runtime/automation/AirPodsAutomationCoordinator.kt`.

## Giudizio: da correggere prima, un punto solo (C-1)

## Blocca l'unione

**C-1 · media · certo nel codice, frequenza da provare — Dopo l'attesa della rete la pausa si perde se l'uscita parte in ritardo**
- **Dove:** Coordinatore:337-342 e 151-154; `playback/PlaybackAirPodsMediaBridge.kt:94-95, 336-337, 382`.
- **Perché:** al «suona» l'app aspetta circa 50 ms e prova la pausa. Se l'uscita non è ancora accesa, il ponte rifiuta. Il motivo è già cancellato e nessuno riprova.
- **Con Soloist:** `resumeStarved()` e `beginResume()` (`SoloistPlayer.kt:1406, 1880-1888`) dicono «suona» prima che Soloist risponda. Se nel buco Soloist aveva messo in pausa l'uscita, il ritardo supera di molto i 50 ms.
- **Passi:** rete assente, togli le cuffie, parli o il Mac prende l'audio; la rete torna.
- **Effetto:** la musica parte a orecchie vuote, mentre parli o riprendendosi l'audio, come in B-6. Con ritardo fino a 40 ms si ferma, da 60 ms in su suona.
- **Rimedio:** tenere il motivo finché la musica è sulle cuffie (`routedToPair`) o la pausa è accettata, con un limite di qualche secondo. L'ho provato senza il limite di tempo: funziona, e le altre prove di volume e pause restano verdi.

## Può aspettare

**C-2 · media · certo nel codice, da provare se il primo elenco può nominare solo il Mac — La pausa falsa può tornare a ogni giro col Mac**
- **Dove:** `airpods/AudioRouting.kt:91-101`.
- **Passi:** primo elenco col solo Mac. Suona il telefono, il Mac ruba l'audio: la nostra musica «va» ancora, quindi l'app conferma di essere il Mac. Il Mac finisce e la musica del telefono si ferma da sola.
- **Effetto:** dopo Play di solito si corregge. Se il Mac riprende l'audio prima del Play si ricomincia, fino a tre pause false in sette mosse.
- **Rimedio:** se la nostra musica va e viene nominato un altro dispositivo dell'elenco prima di ogni conferma, smettere di fidarsi. Provato: zero pause false. Va cambiata `aSourceOnAnotherHostIsALossOnceThisPhoneIsKnown`. Conviene farlo prima della prova col Mac.

**C-3 · media-bassa · conti certi, scala da provare — Anche fermarsi dopo aver camminato vale «sì»**
- **Dove:** `airpods/runtime/android/PinnedHeadGestureDetector.kt:121-122`: la calma si cerca anche **dopo** i passi.
- **Effetto:** con oscillazione da 900 in su, un «sì» quasi certo alla partenza e un altro alla sosta. Con quattro soste al minuto sono fino a 8, non 1.
- **Rimedio:** contare solo la calma prima del primo movimento. Provato: alla sosta zero, e i cenni da fermi non cambiano. Camminando si perdono di più quelli piccoli.

**C-4 · bassa · certo — Una conversazione che inizia durante la risalita non abbassa la musica**
- **Dove:** Coordinatore:710: il nostro gradino vale come volume mosso.
- **Passi:** finisce il navigatore o la chiamata, riparli entro 0,3 secondi.
- **Effetto:** il volume resta a metà finché parli, poi torna giusto.
- **Rimedio:** non contare la nostra scrittura come mossa di altri.

**C-5 · bassa · certo, c'era già — Dopo una fine persa e un Play a mano, togliere e rimettere un solo auricolare non fa ripartire**
- **Dove:** Coordinatore:247 e 272.
- **Rimedio:** il Play della persona cancella anche il motivo «conversazione».

**C-6 · bassa · per scelta, da sapere**
- Un auricolare tolto durante l'attesa ferma il brano anche 50 minuti dopo, con l'altro ancora nell'orecchio.
- «Audio altrove» vale per tutta l'attesa anche se il Mac ha smesso. Il brano si ferma una volta, poi basta Play.

## Le risposte

| Punto | Esito |
|---|---|
| B-1, B-2, B-3, B-7, B-9, B-10, B-11 | chiusi |
| B-5 | chiuso nel codice, da provare con le cuffie |
| B-4 | chiuso in parte (C-2) |
| B-6 | chiuso in parte (C-1) |
| B-8 | chiuso in parte (C-3) |

- **Pause nostre:** mai a conversazione finita né su un'altra uscita. Con le cuffie nelle orecchie solo nel caso C-6. Contro il Play della persona al massimo una pausa, poi il motivo è consumato.
- **Ripartenza dopo la rete:** non viene scambiata per un Play della persona, perché chiama il lettore direttamente. App, notifica, auto, widget, radio e orologio passano da `sessionPlayer` e sono riconosciuti.
- **Al contrario:** Play dal PC, «Suona qui» e un brano scelto dalla coda durante un video non sono riconosciuti. Se un motivo è arrivato durante quel caricamento, il brano si ferma una volta. Raro.
- **Mac che ruba l'audio:** se il telefono si è fatto conoscere da solo, si ferma ogni volta. Se il primo elenco nomina già tutti e due, 0x0E non ferma mai: voluto.
- **Attesa di 3 secondi:** un secondo cenno iniziato entro circa 1,5 secondi dalla fine del primo si perde quasi sempre, senza suono. Da 2,4 secondi passa sempre. Lo trovo accettabile.
- **Altri movimenti:** corsa leggera 1 «sì» al minuto (prima 17-19). Scale con soste fino a 8 (prima 13). Sguardi al telefono quasi zero da fermi e meno di 1 al minuto camminando. Annuire parlando come prima: non fa ripartire, ma può mettere in pausa o saltare un brano.
- **Cenni voluti:** da fermi 100% da ampiezza 1.000, a testa dritta e inclinata. Camminando con oscillazione 700, un «sì» da 1.500 scende dal 99 all'84%.

**Le prove nuove cadrebbero davvero.** Ho spento dodici pezzi dei rimedi, uno alla volta, e ogni volta ne cade almeno una. Quelle di B-5, B-9 e B-11 le ho solo lette. Mancano i casi di C-1, C-2 e C-3.

## Che cosa ho provato a rompere e ha retto

- **Volume, 200.000 sequenze:**
  - mai più di 2 gradini in un colpo a musica accesa, mai una scrittura su un'altra uscita;
  - un solo superamento, col volume mosso e rimesso uguale in 140 ms a sessione chiusa;
  - resta basso solo se uscita, chiamata o distacco arrivano entro mezzo secondo da una nostra scrittura. È il «nel dubbio non si alza».
- **Risalita interrotta** a ogni istante da pausa, cambio brano, caricamento, tasto, distacco o app nascosta: finisce sempre al livello giusto. Due risalite insieme non possono partire.
- **Volume dal PC e da Soloist:** solo letto, nessun rimbalzo.
- **Pause, 200.000 sequenze:** nessuna senza motivo e nessuna ripresa con un motivo valido.
- **Indirizzi:** tutte le sequenze di sette mosse fra telefono e Mac. Nessuna pausa falsa, tranne C-2.
- **Unione:** nessun conflitto di testo con la riproduzione né con `fluidify-4`. Non l'ho compilata.

---

**Orchestratore (22/12, 05:3x):** C-1 blocca; C-1…C-5 rimandati all'autore, C-6 fra i limiti. Poi lettura delle modifiche e unione, senza altri giri.
