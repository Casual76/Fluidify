# Soloist S8: domande per Alessio

Sono le scelte che toccano a te e che ho lasciato aperte (niente è stato pubblicato). Ogni domanda ha da 2 a 4 risposte: **la prima è quella che consiglio**, con il perché. Il resto del lavoro di S8 è in [S8-LICENZE.md](S8-LICENZE.md).

Per rispondere basta dirmi i numeri («1A, 2A, 3A…»). Le risposte 1 e 2 sono quelle che **fermano la prima release con Soloist**: finché 1 non c'è, il compito `checkSoloistSourcesAddress` blocca `assembleRelease` e `bundleRelease` con Soloist.

---

## 1. Dove mettiamo i sorgenti di glibc e GCC?

**Perché c'è la domanda.** Le librerie di Linux dentro l'APK (glibc, e le due di GCC) hanno licenze che ti obbligano a dare il codice sorgente a chi riceve l'app. È un solo file da 117 MB, già pronto (`C:\Users\casua\Documents\Fluidify-sorgenti-soloist\…tar`). Devo solo sapere **dove** dire che sta: quell'indirizzo va scritto nella schermata delle licenze dell'app.

- **A. Allegato alla release su GitHub, `Casual76/Fluidify` (consigliata).**
  - *Perché:* lo scarichi dallo stesso posto dell'APK, ed è proprio la forma che le licenze (GPLv3 §6(d), LGPL §6(d)) descrivono per un'app scaricata dalla rete. Non costa niente (un allegato può pesare fino a 2 GB), non c'è nessuno che debba rispondere a richieste per anni e non si «perde» finché la release resta.
  - *Cosa serve:* a ogni release con Soloist, rifare l'archivio con l'etichetta della release (un comando) e allegarlo accanto all'APK. Nell'app mettiamo il link alla pagina delle release (`https://github.com/Casual76/Fluidify/releases`, che non cambia a ogni versione). Il repository e le release devono essere **pubblici**.
  - *Il testo:* variante A («allegato a ogni release…»).
- **B. Una cartella sul sito Pampa.**
  - *Perché sì:* se l'APK lo distribuisci anche da lì (Pampa Store), il sorgente sta «vicino» al file, e puoi tenerlo anche se GitHub cambia.
  - *Perché no:* è un posto in più da tenere online **per tutto il tempo in cui l'APK è scaricabile** (e, per la variante B sotto, più a lungo); se l'APK sta su GitHub e il sorgente su Pampa non sono più «nello stesso posto» e il caso è meno solido.
  - *Il testo:* variante A, con l'indirizzo della cartella.
- **C. Offerta scritta («te lo mandiamo se lo chiedi», 3 anni).**
  - *Perché sì:* non c'è niente da allegare a ogni release; basta un contatto.
  - *Perché no:* sei **tu** a dover rispondere e spedire (o mandare il link) per almeno 3 anni da quando **ognuno** riceve la versione, cioè in pratica fino a 3 anni dopo l'ultima volta che la distribuisci, e a tenere l'archivio per tutto quel tempo. È la strada che le licenze prevedono per i CD, meno comoda per un'app scaricata. Serve un indirizzo e-mail (o una pagina di richieste) che sia tuo e che resti in piedi.
  - *Il testo:* variante B («Offerta scritta: per almeno tre anni…»).

**Nota.** Qualunque sia la risposta, l'archivio per la release va **rifatto** (quello di adesso è una prova), e l'APK va controllato una volta contro `glibc/SHA256SUMS` (S8-LICENZE.md, «Cosa manca», punti 2–3).

---

## 2. Il repository dell'engine (`Casual76/fluid-engine`) è pubblico?

**Perché c'è la domanda.** L'engine è un sottomodulo di Fluidify e **finisce dentro l'APK**. Il suo stesso README dice che dalla 3.0 contiene codice GPL-3.0 (LibrePods) e che «un'app che lo distribuisce è distribuita sotto GPL-3.0: i sorgenti a chi riceve l'APK». Quindi il «sorgente corrispondente» dell'APK è Fluidify **più** l'engine, allo stesso tag. Io non ho potuto controllare se il repository è pubblico (non ho contattato GitHub).

- **A. Renderlo pubblico (consigliata).**
  - *Perché:* è la strada più semplice e quella che il README dell'engine già presuppone: chi riceve l'APK può rifare tutto dal tag di Fluidify. Nessun lavoro a ogni release.
  - *Cosa serve:* controllarlo/cambiarlo nelle impostazioni del repository su GitHub, e che il tag di Fluidify punti a un commit dell'engine già pubblicato.
- **B. Tenerlo privato e allegare a ogni release un archivio dell'engine** (al commit esatto usato per l'APK).
  - *Perché sì:* il repository resta tuo.
  - *Perché no:* un altro file da rifare e allegare a ogni release, e rispettare la stessa regola dei 3 anni; più facile da dimenticare.
- **C. Già pubblico, niente da fare.** Se lo è, dimmelo e chiudo la domanda.

---

## 3. Il lettore di codici di Google, nelle build pubbliche

**Perché c'è la domanda.** Per **entrare** in una Jam si inquadra il QR con `play-services-code-scanner` di Google (ML Kit): è codice **proprietario**, non ha sorgente da dare. Oggi è **solo nelle build con Soloist** (le altre non ne hanno niente), non chiede il permesso della fotocamera e abbiamo tolto l'avvio automatico di ML Kit e la sua telemetria. Square, da cui veniamo, usa la stessa libreria, e Fluidify già usa una libreria di Play services (`play-services-wearable`, per l'orologio): l'engine ha anche il permesso GPLv3 §7 «per le librerie di Google» (`engine/LICENSES/Permesso-librerie-Google.md`), che vale però per il codice tuo, non per quello di Square. **Non ho cambiato né deciso niente.** Non sono un avvocato: è una scelta di principio più che un obbligo chiaro.

- **A. Tenerlo, solo nelle build con Soloist, e dirlo (consigliata).**
  - *Perché:* è come è oggi, come Square, e come per Play services nel resto dell'app; senza non si può entrare in una Jam inquadrando il QR (ma si può avviarne una).
  - *Cosa faccio:* resta com'è; è già scritto in `LICENSES/Square-Soloist.md` e nel documento per gli utenti che il lettore è di Google e solo con Soloist.
- **B. Toglierlo e far entrare in una Jam incollando il link.**
  - *Perché sì:* niente codice proprietario in più; zero dubbi sulle licenze e niente Google Play per questa funzione.
  - *Perché no:* è meno comodo (il link va copiato e incollato) e **è lavoro da fare**: un campo per incollare l'indirizzo e togliere la dipendenza e le sue licenze (una sessione, più prove).
- **C. Due build pubbliche: una con il lettore e una senza.**
  - *Perché sì:* chi non vuole codice proprietario ha la sua.
  - *Perché no:* il doppio dei file da tenere e da spiegare, per una funzione sola. Lo sconsiglio.

---

## 4. I sorgenti delle librerie MPL del core Rust (Symphonia, priority-queue)

**Perché c'è la domanda.** Ho scoperto che `libsquarecore.so` (in **ogni** build, anche senza Soloist) contiene queste librerie sotto la licenza MPL-2.0, e non erano elencate: ora lo sono (schermata Informazioni e `LICENSES/Rust-Core-MPL.md`). L'MPL-2.0 vuole che si dica a chi riceve l'app che il sorgente c'è e dove. Non le abbiamo modificate.

- **A. Indicarle e basta: crates.io e `native/Cargo.lock` (consigliata).**
  - *Perché:* sono prese senza modifiche e crates.io serve esattamente quelle versioni (`Cargo.lock` ha anche i loro hash); è quello che l'MPL chiede, e non c'è niente da fare a ogni release. Le pagine delle versioni già pubblicate su crates.io non spariscono.
  - *Cosa faccio:* già fatto.
- **B. Allegare anche il loro sorgente alla release (un secondo file, o dentro l'archivio di prima).**
  - *Perché sì:* tutto in un posto, anche se crates.io un giorno non li servisse più.
  - *Perché no:* più grosso e più lavoro a ogni release (lo script si può estendere: una sessione piccola).

---

## 5. Dove vanno le segnalazioni di problemi?

**Perché c'è la domanda.** Il documento per gli utenti dice «come segnalare un problema»: in Fluidify, Informazioni → «Segnala un problema» prepara un file e **chi scrive sceglie dove mandarlo** (Copia, Salva in File, altre app). Devo scrivere un posto dove mandarlo.

- **A. I «Problemi» (Issues) di GitHub su `Casual76/Fluidify` (consigliata).**
  - *Perché:* è già dove sta il progetto, tutti vedono lo stato, non scrivi il tuo indirizzo e-mail nei documenti pubblici. È quello che c'è oggi nei due documenti (`https://github.com/Casual76/Fluidify/issues`).
  - *Cosa serve:* controllare che i Problemi siano accesi nel repository, e che chi segnala sappia di non incollare il registro dove lo vedono tutti se non l'ha letto (il documento lo dice; il registro è già senza chiave né nome dell'account).
- **B. Un indirizzo e-mail dedicato** (non il tuo personale).
  - *Perché sì:* chi segnala non deve avere un account GitHub; il registro non finisce in pubblico.
  - *Perché no:* serve creare e leggere una casella; il documento è pubblico e l'indirizzo anche.
- **C. Tutti e due.**
  - *Perché sì:* ognuno usa quello che preferisce.
  - *Perché no:* due posti da guardare.

*Se scegli B o C dimmi l'indirizzo: lo scrivo nei due documenti.*

---

## 6. Il link «Licenze di Square» dentro l'app

**Perché c'è la domanda.** Nell'app, Informazioni → «Licenze di Soloist» → «Licenze di Square» apre un file su GitHub, ma fissato a un commit vecchio (`c893eb39`), che ha ancora il testo senza i sorgenti. Va spostato.

- **A. Su `master` (consigliata).**
  - *Perché:* si legge sempre il testo aggiornato, anche da una versione vecchia dell'app, e non c'è niente da ricordare a ogni release.
  - *Cosa faccio:* cambio una riga (`SOLOIST_LICENCE_URL`), dopo l'unione di questo ramo.
- **B. Sul tag di ogni release.**
  - *Perché sì:* ogni versione dell'app mostra esattamente il testo che aveva allora.
  - *Perché no:* è una riga da cambiare a ogni release, e se ci si dimentica il link punta a un testo vecchio (cioè il difetto di adesso).

---

## In breve

| Domanda | Consiglio | Cosa si sblocca |
|---|---|---|
| 1. Dove i sorgenti di glibc e GCC | **A**, allegato alla release su GitHub | Si scrive l'indirizzo in `SoloistSources.ADDRESS` e il blocco di release sparisce |
| 2. `fluid-engine` pubblico? | **A**, pubblico | Il «sorgente corrispondente» dell'APK è completo |
| 3. Lettore di Google | **A**, tenerlo (solo con Soloist) | Niente da cambiare |
| 4. Sorgenti MPL | **A**, crates.io e `Cargo.lock` | Niente da cambiare |
| 5. Segnalazioni | **A**, Problemi di GitHub | Niente da cambiare (se sono accesi) |
| 6. Link «Licenze di Square» | **A**, su `master` | Una riga, dopo l'unione |
