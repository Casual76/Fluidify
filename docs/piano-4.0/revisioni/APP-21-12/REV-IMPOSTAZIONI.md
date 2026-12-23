# Revisione di Impostazioni, guida, AirPods, Soloist e fine accesso (`e08af88b` → `255409c3`)

## Giudizio: da correggere prima, ma è poco

Il lavoro regge e quasi tutte le voci sono chiuse. Prima di unire servono **quattro ritocchi**, già provati in [rimedio.diff](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-impostazioni/rimedio.diff). Si applica pulito e 69 prove dell'autore passano.

Ho lavorato senza Gradle e senza telefono, sulle classi già compilate dell'autore, con prove mie. Ho aperto 112 immagini sue e una sessantina mie.

Rapporto completo, con le misure: [REV-IMPOSTAZIONI.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-IMPOSTAZIONI.md). Le immagini citate sotto stanno nella cartella `rev-impostazioni/` accanto.

## Blocca l'unione

| | Dove | Che cosa si vede | Rimedio provato |
|---|---|---|---|
| **B-1** media | `OnboardingScreen.kt:189` | Nella guida la freccia Indietro è circa 6,5 dp a sinistra del centro del cerchio, su ogni telefono. Nato in questo ramo ([immagine](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-impostazioni/freccia-guida-e-impostazioni.png)) | Icona `ArrowBackIosNew`, come nelle altre pagine |
| **B-2** media | `SettingsScreen.kt:270`, `AirPodsControls.kt:132, 161`, `OnboardingScreen.kt:178, 223, 282` | Sul tablet le Impostazioni sono larghe 760 dp, AirPods e guida 720. Aprendo AirPods la colonna si stringe ancora: G3-07 non è chiusa ([immagine](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-impostazioni/tablet-colonne-e-lingue.png)) | AirPods e guida a 760 |
| **B-3** media | `SoloistGuideSheet.kt:214` | Telefono girato, guida di Soloist scorsa fino alla chiave: il tasto pieno passa sotto «Più tardi», dello stesso colore, e resta leggibile solo «rdi». Nato in questo ramo ([immagine](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-impostazioni/piu-tardi-coperto-prima-e-rimedio.png)) | Capsula piena dietro «Più tardi» |
| **B-4** bassa | `OnboardingScreen.kt:486` | Sul tablet la fila delle lingue è ancora tagliata, a 260 dp dal bordo (G3b-10) | Margine misurato sulla finestra |

Tutti e quattro certi, visti nelle immagini.

## Può aspettare

- **M-1, media: nomi dei modi AirPods spezzati senza trattino** al 180–200% in inglese, spagnolo, portoghese, francese e hindi.
  - Esempio: «Tran / spar- / ency». Italiano, tedesco e turco sono a posto ([immagine](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-impostazioni/nomi-dei-modi-200-prima-e-rimedio.png)).
  - Rimedio provato. Nel diff c'è «Transparency» per quattro lingue; mancano «Désactivé» e la parola hindi.
- **M-2, bassa: pannello rapido AirPods girato, testo da 130%.** Nomi e percentuali sono tagliati ([immagine](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-impostazioni/pannello-airpods-girato-130-e-200.png)). Rimedio non provato: togliere le figure.
- **M-3, bassa: il rosso di «Elimina diagnostica»** è a 3,83:1 nel caso peggiore; nelle Impostazioni lo stesso rosso sta sempre almeno a 4,5. Rimedio nel diff.
- **M-4, bassa: guida di Soloist tirata giù.** Bastano circa 120 dp e la chiave scritta ma non salvata si perde. Rimedio non provato: foglio fermo finché nel campo c'è qualcosa.
- **M-5, bassa: regole non applicate ovunque.**
  - «Apri dashboard Spotify» esce dall'app ma non ha la freccia obliqua.
  - «Apri impostazioni Bluetooth» in un punto è nera con la punta.
  - Il menu spento ha la seconda riga a 2,1:1.
  - Un tasto torna rientrato al 200%.
  - Se il Wi-Fi cade dopo l'avvio del collegamento, nessuno lo dice (dal codice).

## Le voci

| Esito | Voci |
|---|---|
| **Chiuse** | Ordine e M-2, titoli di sezione, S-3, G3-06, 08, 09, 11 con F-30, 12, 22, 25, 26, 27, 28, 30, 31, 33, M-5, M-6, G3b-09, 11, 17 |
| **Già chiusa prima** | G3-34 (non riprovata) |
| **Quasi** | G3-10, G3-13, G3-32, G3-35, G3b-07 |
| **In parte** | G3-07, G3-46, G3-48, G3b-10, G3b-19 (girato c'è B-3) |
| **A metà, dichiarato dall'autore** | G3-24 (manca la percentuale), G3b-04 (pallini a 2,2:1, dipende dall'engine) |
| **Non chiusa** | G3b-21 (B-1) |

L'ordine delle Impostazioni e quello di Informazioni sono come deciso.

## Differenze rimaste fra le pagine

- **Titolo della pagina:** grande (34) a sinistra nelle Impostazioni e nella guida; piccolo e al centro nelle AirPods, dove al 200% si taglia («Chiamate e mic…»); grande al centro nel foglio di Soloist.
- **Colonna sul tablet:** 760 contro 720.
- **Freccia Indietro:** 46 dp al bordo della finestra; nella guida 48 dp al bordo della colonna.
- **Dati di diagnostica:** titoli grigi maiuscoli, rientrati di 4 dp, riquadri senza bordo. Dipende dall'engine.
- **Qualità dei download:** telefono «Alta, Media, Bassa»; orologio «96, 160, 320 kbps», in ordine contrario.
- **Riquadri della guida:** «Apri il dashboard» è grigio pieno, e «Copia» ha una capsula bianca solo lì.
- **Pagine AirPods:** valore dei menu dopo un punto invece che a destra, tre stili di titolo dentro i riquadri, «Dimentica» è un tasto mentre «Esci» è una riga.

Uguali dappertutto: titoli dei gruppi a 17, 20 dp fra i gruppi, righe di circa 56 dp.

**Scelta per Alessio, non un difetto:** le pagine AirPods devono avere anche il titolo grande a sinistra? È la differenza che si nota di più.

## Unione

Due file in conflitto, gli stessi con `fluidify-4` (`e06807ae`) e con `pagine` (`b0038a59`):

1. **`I10WebApiAccess.kt`:** vince `fluidify-4`, aggiungendo `titled = false` a `WebApiSetup`.
2. **`SettingsScreen.kt`:** frasi di `fluidify-4` (`crossfade_note` e `quality_from_next_song`), tenendo dal ramo `choices = true` e la nota di Soloist. Con le righe del ramo non compila: due frasi non esistono più.

- **Con `fluidify-4`** l'unione risolta compila. Su 391 prove ne passano 386; le 5 di `SoloistSourcesTest` cadono perché nel mio banco non trovano la cartella del progetto.
- **Con `pagine`** ho compilato solo la versione precedente (`c2218109`), senza errori. Di quella attuale ho controllato conflitti e frasi.
- **`SettingsTitle` e `SectionTitle` non sono intercambiabili**, come dice invece il rapporto: 6 e 8 dp contro 22 e 6, più 20 dp ai lati. Possono convivere.

## Fine accesso, frasi e prove

- **Pagina di fine accesso:** a posto in Chrome, chiara e scura, senza script e senza dati dell'accesso.
- **Frasi nuove:** presenti in tutte e otto le lingue. «Riduci rumore» è chiaro, e TalkBack dice sempre il nome intero.
- **Prove nuove:** ho rimesso 18 difetti su sette classi di prove, e ne vedono 5. Sfuggono fra gli altri Soloist fuori ordine e l'avviso del Wi-Fi tolto. Per `showTutorial` in `SquareApp` non ho trovato nessuna prova; la mia, in `RevDue.kt`, passa.
- **Immagini vecchie:** le `a1-principale` sono di prima della correzione dei nomi.

## Che cosa ho provato a rompere senza riuscirci

- La guida ricreata, chiusa, ricreata e riaperta: resta sul passo giusto e non ricompare quando non deve.
- Soloist senza Wi-Fi, in piedi e al 200%.
- «Più tardi» al 200% e su tablet.
- 15 copertine nei tre temi: titoli, note e azioni si leggono sempre.
- Impostazioni al 200% in italiano e tedesco, hindi, tema nero.
- Android 8, 9 e 11.
- Frasi tolte, doppie o mancanti dopo l'unione.

**Non verificato:** telefono e tablet veri, TalkBack a voce, animazioni accese, sfocatura vera, pannello Wi-Fi di Android.

## Da guardare

**Telefono**
1. Guida: la freccia Indietro è al centro?
2. Guida di Soloist girata, scorsa fino alla chiave.
3. Terzo passo di Soloist: Wi-Fi spento prima di iniziare, poi dopo.
4. Pannello rapido AirPods, girato, col testo grande.
5. Pagine AirPods con una copertina vivace: in alto si vede una fascia? Nelle immagini c'era già prima.

**Tablet**
1. Impostazioni › AirPods in orizzontale: la colonna si sposta?
2. Primo passo della guida: la fila delle lingue è intera?
3. Informazioni › Dati di diagnostica accanto alle altre pagine.

Nella copia comune ho fatto solo `git fetch`, e ho tolto i miei file temporanei.

---

**Orchestratore (23/12):** tutto all'autore. Il titolo grande nelle pagine AirPods rientra nella scelta già fatta da Alessio («solo titoli e margini come nelle Impostazioni»).
