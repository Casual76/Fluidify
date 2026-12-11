# AC · Esiti sul Tab S9 dell'11 dicembre 2026

**Esito parziale.** Nei quattro trascinamenti filmati la lista resta oltre il bordo finché il contatto è fermo. In Libreria i due conteggi coincidono. In Impostazioni ci sono due difetti visivi, documentati sotto. Il tablet è stato rilasciato alle **23:15:27 CET**. La lettura dei video sul PC è avvenuta dopo il rilascio, senza riaprire E4.

Il [copione AC](PROVE-TAB-AC.md) aveva una finestra dalle 22:53 alle 23:38. Operatore unico GPT-6.3 Astra, solo Tab S9 in verticale, 1600 × 2560, 340 dpi, utente 0. Il VIA ha escluso rimozioni, cronologia salvata, credenziali, rete, playback, Bluetooth, Soloist, altri dispositivi e contenuti privati. NV significa che manca una verifica diretta del comportamento indicato.

## Difetti visivi in tutta l'app

### AC-V1 · Il titolo si sovrappone alla prima riga della lista corta · priorità media

In Impostazioni, quando tutte le righe entrano sullo schermo, trascinare verso l'alto oltre il fondo. Il tasto Indietro copre l'inizio di «Impostazioni». Proseguendo il trascinamento, «AirPods» si sovrappone al titolo. Rilasciando, la pagina torna leggibile. La sovrapposizione emerge nel video già acquisito. Nessun KO operativo era stato osservato durante l'uso del tablet.

| A riposo | Durante la pausa, 7,026 s | Massimo spostamento, 8,666 s |
|---|---|---|
| ![Titolo a riposo](prove-notte-tab/AC1-impostazioni-f0.png) | ![Indietro copre il titolo](prove-notte-tab/AC1-impostazioni-f175.png) | ![AirPods e titolo sovrapposti](prove-notte-tab/AC1-impostazioni-f238.png) |

Nel video `AC1-impostazioni.mp4`, tra i fotogrammi 175 e 238, il corpo passa da −186 a −225 px. Il titolo si ferma prima della lista. Conferma statica in [SettingsScreen.kt](../../app/src/main/java/dev/lelonio/square/ui/settings/SettingsScreen.kt#L233). La pagina usa `rememberFluidEdgeOverscroll()` senza il parametro `canScroll`. Nella R36.1 il valore predefinito è sempre vero. La documentazione di `FluidOverscroll.kt` avverte proprio del caso delle pagine corte. `FluidScrollPhysics.kt:295` impedisce il trascinamento oltre il fondo quando `canScroll()` è falso. `FluidScreen.kt:3515–3517` limita la salita del titolo all'altezza della barra.

**Verifica proposta per la correzione in Fluidify.** Usare lo stato della lista come in `FluidScreen.kt:1708`, con `listState.canScrollForward || listState.canScrollBackward`. Riprovare una pagina corta e una lunga in entrambe le direzioni. L'effetto osservato è distinto dal rientro anticipato FY-59. L'attribuzione al punto di integrazione è una diagnosi statica, ancora da confermare con una build corretta.

### AC-V2 · Il titolo «App» perde il margine sinistro al 200% · priorità bassa

| Testo al 100% | Testo al 200% |
|---|---|
| ![App con margine](prove-notte-tab/AC4-app-100.png) | ![App accostato al bordo](prove-notte-tab/AC4-app-200.png) |

Stessa pagina in alto, tema Chiaro. Nel rettangolo originale x 0–404 e y 170–294, il primo pixel del titolo con grigio inferiore a 85 passa da x=44 a x=1. La scheda sottostante conserva il suo margine. La parola è ancora leggibile. Nelle porzioni visibili al 200% le frasi delle impostazioni vanno a capo.

In [SettingsScreen.kt](../../app/src/main/java/dev/lelonio/square/ui/settings/SettingsScreen.kt#L277) il titolo è dentro `bleedHorizontal(20.dp)`, che sposta l'elemento di 43 px a sinistra a questa densità. Il titolo della barra usa l'ancora calcolata con il margine, mentre la copia nella lista appare quando `shouldMorphTitle` esclude la trasformazione da scala 1,3 in poi (`FluidScrollPhysics.kt:129–133`, `FluidScreen.kt:2483–2496`). La differenza misurata è coerente con quel posizionamento. Verificare il titolo nella lista con il margine della pagina e ricontrollare anche il movimento ridotto. Nessuna modifica al codice o all'engine nel collaudo AC.

## AC1 · Misure di FY-59

Contatto singolo di 2 s con 9 campioni di `gesture path`, stessa posizione da 480 a 1.680 ms, poi movimento nella stessa direzione e rilascio. Gli spostamenti della tabella sono verticali, relativi al primo fotogramma. Il segno positivo indica movimento verso il basso. I tempi sono quelli dei video, in secondi.

| Pagina e bordo | Ultima posizione ferma | Primo movimento successivo | Picco | Primo ritorno a zero |
|---|---|---|---|---|
| Impostazioni, alto | +179 px a 2,558 | +181 px a 3,875 | +217 px | 4,717 |
| Impostazioni, fondo | −186 px a 7,250 | −188 px a 8,342 | −225 px | 9,166 |
| App, alto | +170 px a 3,121 | +173 px a 4,430 | +209 px | 5,261 |
| App, fondo | −195 px a 6,822 | −197 px a 7,789 | −235 px | 8,621 |

**Nessun rientro prima della ripresa nei fotogrammi disponibili.** Dopo il picco tutti e quattro i movimenti tornano a zero in 499–509 ms, senza inversioni. Il video Android ha tempi variabili e può omettere i fotogrammi immobili. Per esempio, nella quarta prova lo spostamento di −195 px è già presente a 6,463 s. Il contatto fermo di 1,2 s è quello del comando accettato. La telemetria esportata non contiene eventi, quindi non consente di misurare separatamente il tempo fisico del dito.

Analizzati tutti i 666 fotogrammi dei tre MP4 con i tempi di presentazione di ffprobe. Con OpenCV, per ognuno di tre ritagli del primo fotogramma, ricerca verticale entro ±350 px a x fisso con `TM_CCOEFF_NORMED`. Le tre misure coincidono al pixel su ogni fotogramma. Correlazione minima 0,903. Visti anche i fotogrammi di inizio, pausa, ripresa, massima escursione e rientro.

| File in archivio | Fotogrammi | Ritagli di riferimento (x, y, larghezza, altezza) |
|---|---:|---|
| `AC1-impostazioni.mp4` | 301 | (64,479,311,105), (64,780,385,107), (63,1085,370,116) |
| `AC1-app-chiaro-alto.mp4` | 144 | (65,350,410,110), (64,881,180,69), (68,1439,424,63) |
| `AC1-app-chiaro-fondo.mp4` | 221 | (62,379,424,70), (56,1220,260,68), (61,1810,243,79) |

## Altri riscontri

| Passo | Riscontro sul dispositivo | Limiti |
|---|---|---|
| AC0 | Firma e hash di R34 verificati prima dell'aggiornamento. Aggiornata solo E4 in posto, dati conservati e Libreria accessibile senza login. | Nessun nuovo accesso. |
| AC1 | Gesti singoli eseguiti in alto e in fondo su Home, Libreria in griglia ed elenco e Cerca vuota. Posizioni finali coerenti con quelle iniziali. In Cerca le 11 righe sono rimaste da y=193 a y=1689. Passaggio fra schede e comando di doppio tocco su Home senza arresto. | Nessuna ripresa dei contenuti personali. Tenuta durante il gesto su queste pagine NV. NV anche tocco sul rimbalzo, Statistiche, Cerca con cronologia salvata, due dita e TalkBack. |
| AC2 | Griglia → elenco → griglia. La tendina mostra tre criteri. Passaggio ad «Ordine di Spotify», interruttore decrescente acceso e spento, ritorno ad «Aperte di recente». Filtro «Tutto», 23 elementi a campo vuoto. Con «a» i due conteggi sono 30 e 30, inclusi gli artisti. Con «azxqvzxqv» compaiono 0 elementi e un solo «Nessuna raccolta trovata». Svuotando il campo si torna a 23. | Osservati i controlli nell'albero di accessibilità. Nessuna registrazione di titoli privati. Ordine effettivo delle singole raccolte, continuità del vetro e ricerca dentro una playlist personale NV. |
| AC3 | In verticale, Coda e Aggiungi a una playlist passano da spento ad acceso e di nuovo a spento, con cambio del titolo del pannello. Copertina → Testo → Copertina verificato per selezione. Al 200% entrambe le etichette rientrano nei limiti del gruppo da 695 px. Il comando resta «Riproduci». | Nessun tocco sui brani. Nessuna ripresa del lettore. Verifica visiva del materiale NV. L'operatore T3 disponibile non offre una regolazione dell'orientamento su Android fisico. Orizzontale NV. |
| AC4 | App in chiaro al 100% e al 200%, confronto sopra. | FY-57 escluso per non rimuovere ricerche. FY-58 e avvisi che richiedono dati, dispositivi o collegamenti NV. |

## ACR · Ripristino e consegna

- **Copia E4** aggiornata alle 22:54:29. APK di `f34b430f`, SHA-256 installato `0f9b059e301f9a0b1ae8ad0a8223467da1293d6ed8ba7061401f4b9394c07f51`, uguale al [copione](PROVE-TAB-AC.md). Prima installazione del 5 dicembre e identificativi delle cartelle dati invariati. Nessuna disinstallazione o cancellazione.
- **Interfaccia** riportata a Italiano, tema Sistema, Home, griglia, filtro Tutto, Aperte di recente e decrescente spento. Il primo preset scelto per ingrandire il testo ha impostato temporaneamente 3,2 anziché 2,0. Ripristinato subito a 1,0 senza acquisire immagini, poi usato il preset corretto a 2,0 e riletto 1,0 alla fine. PixelBoard invariata, tastiera nascosta. Rotazione utente 0, automatica 1, densità 340, modalità attiva finale 1, limiti di frequenza invariati.
- **Audio e dispositivo.** E4 in pausa prima della chiusura. Alla fine nessuna sessione E4, volume altoparlante 1/15, valore fine 10. Non disturbare 1, modalità notte 2, Wi-Fi 1, Bluetooth 1, modalità aereo 0. USB 50%, stato termico 0. Schermo acceso e sbloccato.
- **Archivio e Recenti.** Eliminato solo il manifesto del registratore di questa sessione, identificato tramite sessione e ultima registrazione conclusa. 88 voci visibili e 89 totali, come all'inizio. Nessun registratore attivo. L'unica voce E4 nei Recenti è ora MainActivity #15782 al posto della voce storica SoloistProbeActivity #15717. L'engine ha accettato il cambio e chiesto di lasciarla intatta. Nessuna apertura di Recenti o del launcher da parte dell'operatore.
- **Rilascio** con `device_close` senza spegnimento, `device_list` con `open=[]` e comunicazione «tablet libero» all'engine. Nessun altro accesso al dispositivo dopo il rilascio.

I tre filmati, i tre CSV per fotogramma e le due catture originali `AC4-app-chiaro-100.png` e `AC4-app-chiaro-200.png` sono in sola lettura sul PC in `C:\Users\casua\Documents\Fluidify-prove\AC-f34b430f\`. Nel rapporto sono inclusi solo ritagli delle impostazioni, alla risoluzione di origine e senza barra di sistema.
