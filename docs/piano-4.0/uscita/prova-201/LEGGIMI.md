# Dalla 2.0.1 alla 3.0.0 su un emulatore del PC

## Prima di tutto: scompattare

Da Git Bash, in una cartella vuota **fuori dal progetto** (i resoconti finiscono accanto allo script):

    sha256sum prova-201.tar.xz        # dev'essere quello scritto nel LEGGIMI fuori dall'archivio
    tar -xJf prova-201.tar.xz

SHA-256 dell'archivio (1,3 MB, 51 MB da aperto):

    dd5d3199b65e50d460b5eae1090948ba7573307caad03b461d6dfec6111f5107

Lo script si lancia dalla cartella scompattata, dove ci sono anche `dati/` e `attesi/`: la copia qui accanto è solo da leggere.

Se risponde che manca `xz`: `python -c "import tarfile; tarfile.open('prova-201.tar.xz').extractall('.')"`.

## Primo avvio di prova, 10 minuti: solo la 2.0.1

Serve a sapere se la 2.0.1, che è solo per ARM, vive su questo emulatore. Se no, la prova dell'aggiornamento lì non vale.

1. Accendere `Fluidify_201` (Android 35, seriale `emulator-5580`) e lasciare acceso l'audio del PC.
2. Lanciare:

       ./prova.sh fluidify-2.0.1.apk --solo-vecchia --casi normale --seriale emulator-5580

3. Leggere le righe e guardare `esiti/<data>/normale-calmo/`:

| Domanda | Riga buona | Se va male |
|---|---|---|
| Parte? | «2.0.1: liste in Libreria: 5», «nessun crash» | `2.0.1.png`, `2.0.1.mp4`, `2.0.1-crash.txt` |
| Il motore Rust regge? | «motore Rust: partito», «ha capito di essere senza rete» | in `2.0.1-da-leggere.txt`: `dlopen failed`, `UnsatisfiedLinkError`, `SIGILL`, `SIGSEGV` |
| Suona dal disco? | «ha aperto un brano scaricato», **e si sente** un bip a note | premere Play a mano; se tace anche così, il suono non si prova qui |

Nel registro, righe `squarecore`, si deve leggere in quest'ordine: `player ready; connecting in the background`, poi `… playing what is on the phone, trying again in … ms`, poi `loaded in … ms, from a download`. Che riprovi a collegarsi ogni tanto è normale. Se in cima c'è «pagine da 16384 byte», l'immagine è di quelle a 16 KB: rifarla con una normale.

Se le prime due domande vanno bene, si passa alla prova intera.

## La prova intera

Con un emulatore solo acceso:

    ./prova.sh fluidify-2.0.1.apk fluidify-3.0.0.apk

Per un pezzo solo: `--casi mille` e `--giro calmo` (oppure `chiuso`). Con più dispositivi: `--seriale emulator-5554`.
La 2.0.1 è quella pubblica (`stable-fluidify-v2.0.1` su GitHub; lo script controlla lo SHA-256). La 3.0.0 deve essere firmata con la chiave di rilascio e chiamarsi `dev.pampa.fluidify`: le build `.e4` non vanno sopra.

**L'emulatore**: immagine **x86_64 «Google APIs»**, Android 11 o più nuova. Con «Google Play» `adb root` non va. Meglio Android 13 o più, dove lo script mette l'app in italiano. Se Fluidify c'è già, lo script si ferma; `--togli-app` la toglie coi suoi dati. Alla fine l'emulatore resta in modalità aereo.

## I dati (`dati/*.tar`)

Vanno in `/data/data/dev.pampa.fluidify/` (`files/` e `shared_prefs/`). Li hanno scritti le classi della 2.0.1, e poi li ha riletti il codice nuovo. Nomi, titoli e account sono inventati. L'audio è un bip a note di 10 o 30 secondi, fatto da noi e cifrato come fa Spotify, con i byte dichiarati nell'elenco. I suoni diversi sono otto per durata, ripetuti.

| Caso | Dentro | Nella 3.0.0, alla prima e alla seconda apertura |
|---|---|---|
| `normale` | 56 brani, 6 copertine, 5 ricerche, coda di 24 | 5 liste: Viaggio lungo 24, Sera tranquilla 20 (10 in comune), Il custode 11, Brani scaricati 2, Brani che ti piacciono 16 |
| `elenco-sparito` | lo stesso, senza `index.json` | 1 lista: Brani scaricati 56. **Una volta sola**: «Ho ritrovato 56 brani scaricati. Sono in Brani scaricati.» |
| `mille` | 1.000 brani, 91 copertine, coda di 150 | 3 liste: Settecento 700, Quattrocento 400 (200 in comune), Brani che ti piacciono 200 |
| `uscito` | come `normale`, dopo «Esci» | pagina d'accesso; i 56 brani restano sul disco, messi da parte |

## Che cosa controlla lo script

Ogni caso si fa due volte, da capo: **calmo**, e **chiuso** (chiusa a forza dopo 0,3 s, appena scrive il suo elenco, dopo 1 s e dopo 2,5 s, poi aperta davvero). In tutti e due:
- la 2.0.1 riconosce i brani, se no la prova non vale;
- file audio e schede uguali byte per byte prima, dopo l'installazione e dopo ogni apertura;
- brani e liste coi numeri della tabella, account giusto, consenso dei Brani che ti piacciono acceso, 5 ricerche;
- mai la domanda «Di chi sono questi download?»; la frase «Ho ritrovato…» solo dove va detta;
- nessun crash e nessun blocco, nel registro e nelle uscite che ricorda Android.

`NO` è un difetto. `GUARDA` è una cosa che lo script non ha potuto decidere. In `esiti/<data>/` ci sono riassunto, filmati, immagini, registri ed elenchi.

**Da guardare a mano**: le copertine nelle liste; la coda (al quinto brano, a 6 secondi); in Impostazioni niente «Download di prima dell'aggiornamento» e niente «Vecchi download non riconosciuti»; un brano scaricato che suona, se con la 2.0.1 suonava.

**Non sono difetti**:
- In `elenco-sparito` le copertine passano da 6 a 0 già con la 2.0.1: senza elenco le cancella lei. Tornano con la rete.
- Nel giro `chiuso` la frase «Ho ritrovato…» può essere passata in un'apertura chiusa a forza.

## Che cosa qui non si può provare

- **I token d'accesso e la chiave personale.** La 2.0.1 li cifra col Keystore del telefono, e da fuori non si preparano. L'accesso finto però basta: senza rete, tutte e due le versioni guardano solo `files/librespot/reusable/credentials.json`, che è in chiaro. Che i token veri sopravvivano va visto su un telefono vero.
- **Chi entra dopo, nel caso `uscito`.** La 3.0.0 accetta un account nuovo solo dopo la risposta di Spotify.
- **La rete.** Con la rete Spotify rifiuterebbe l'accesso finto e l'app uscirebbe. Per questo la modalità aereo è controllata prima di ogni apertura.

## Com'è stato controllato

Lo script **non è mai girato su un emulatore vero**: solo a secco, con un `adb` finto. Otto giri puliti e il primo avvio, e 25 guasti messi apposta, tutti segnalati. Il codice nuovo (con `608b1f9e`) è stato aperto due volte sopra ogni caso su Linux, senza motore nativo: i numeri della tabella vengono da lì. Dopo, i suoni sono stati ridotti a otto per durata: sono cambiati solo chiavi e misure dei file, e i 1.168 brani dei quattro casi sono stati decifrati e ricontrollati uno per uno.
