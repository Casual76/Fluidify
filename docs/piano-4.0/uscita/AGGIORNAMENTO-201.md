# Aggiornare Fluidify dalla 2.0.1 e dalla beta.7: consegna

**Com'è oggi, la 3.0.0 non può uscire.** Niente viene cancellato dal telefono, ma la musica scaricata sparisce dalla vista. Inoltre un orologio aggiornato da solo non comanda più un telefono ancora alla 2.0.1. L'accesso a Spotify resta. La 3.0.0 (40) viene offerta e accettata da tutte e due le versioni.

Il rapporto completo, con la tabella dato per dato, è [AGGIORNAMENTO-201.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/AGGIORNAMENTO-201.md). I dati li ho scritti col codice vecchio e aperti col nuovo, sotto Robolectric. Suono, rete vera, telefono e orologio non sono provati.

## 1. Da girare alle persone

Valgono **solo con i rimedi 1, 2, 3 e 4 dentro**.

> **Se hai la 2.0.1.** Aggiorna dall'app o da Pampa Store. Resti dentro con il tuo account e ritrovi la musica scaricata, anche senza rete, insieme alla coda, al punto del brano, alle playlist fissate e alle tue impostazioni. La guida iniziale non ricompare. Cambiano poche cose: gli ascolti recenti ripartono da zero, l'ordine dei brani ora si sceglie playlist per playlist, e del vetro resta solo quanto lo volevi trasparente. Se usi le AirPods, le colleghi quando vuoi da Impostazioni; se non le hai, non vedi niente di nuovo. Se hai l'orologio, aggiorna prima il telefono.

> **Se hai la beta.** La 3.0 ti arriva come una beta qualunque, anche se segui il canale Beta. Resti dentro e ritrovi musica, cronologia, ricerche, coda e AirPods. Se la beta ti aveva creato due copie della stessa playlist scaricata, tornano una sola. L'ordine dei brani va scelto di nuovo, playlist per playlist. Se hai le AirPods, all'apertura può comparire un avviso: «Controlla le AirPods da una sola app alla volta». Tocca Continua.

## 2. Che cosa resta e che cosa no

- **Resta (eseguito dalla 2.0.1):** accesso, tema, lingua, qualità, dissolvenza, karaoke, playlist fissate, vista della Libreria, coda, canale degli aggiornamenti, modalità offline.
- **Resta dalla beta:** coda, ricerche e scelte AirPods sono eseguite; per il resto il codice è uguale (letto).
- **Si perde o cambia dalla 2.0.1:** musica scaricata, consenso dei Brani che ti piacciono, chiave personale con nome e foto, ricerche recenti, ascolti recenti, ordine dei brani.
- **Primo avvio:** nessuna guida e nessun permesso chiesto. Senza AirPods non parte nessun servizio e non compare nessuna notifica (eseguito su Android 8, 11 e 14).
- **Solo letti:** widget, scorciatoie, app di musica predefinita, Pampa Store.
- **Tornare indietro:** bisogna disinstallare, e si perde tutto.

## 3. Difetti prima dell'uscita

| n. | Gravità | Che cosa succede | Rimedio |
|---|---|---|---|
| 1 | blocca | La musica scaricata sparisce, compare una domanda col codice dell'account, poi playlist doppie | [Provato](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-aggiornamento/rimedio-download.diff), già a un autore |
| 2 | blocca | L'orologio nuovo dice «Telefono non raggiungibile» a un telefono 2.0.1 | Da scrivere, già a un autore |
| 3 | blocca | La musica tenuta sull'orologio sparisce, e assegnandola pesa il doppio | [Provato](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-aggiornamento/rimedio-orologio-download.diff), già a un autore |
| 4 | media | **Nuovo.** La chiave personale smette di funzionare e lo dice solo in Impostazioni › Account; spariscono nome e foto | [Provato](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-aggiornamento/rimedio-chiave-ricerche-nome.diff), **da assegnare** |
| 5 | bassa | **Nuovo.** Le ricerche recenti della 2.0.1 spariscono | Provato, nello stesso diff del 4 |

Altri tre difetti bassi sono nel rapporto. Quello da guardare: con 2.000 brani scaricati, la prima apertura può avere uno scatto su un telefono lento.

Le prove esistenti che cadono con i rimedi del telefono sono 8 (7 sui download, 1 sulle ricerche). Fissano la regola vecchia e vanno riscritte. Quelle dell'orologio non le ho rifatte.

**Per la lista di pubblicazione:** nel manifest anche `beta` va portata a 3.0.0. Se resta alla beta.7, chi segue il canale Beta non riceve niente (eseguito). Il publisher lo fa già da solo.

## 4. Da provare su un dispositivo vero

I passi completi sono nel rapporto. I tre che contano di più:

1. **2.0.1 pubblica** con musica scaricata, modalità aereo, 3.0.0 installata sopra: la musica deve vedersi **e suonare** subito.
2. **Beta.7** con i doppioni già creati: dopo l'aggiornamento devono sparire.
3. **Solo l'orologio aggiornato**, telefono ancora alla 2.0.1: Play e Pausa devono funzionare.

La mia copia temporanea è tolta. Un errore mio: nella copia comune ho lanciato un `git fetch`, che ha aggiornato solo i riferimenti remoti e nessun file.

---

**Orchestratore (24/12):** 1, 4 e 5 all'autore di `t3/fluidify-vecchi-download-24-12`; 2 e 3 all'autore di `t3/fluidify-orologio-201-24-12`. Tutti prima dell'uscita.
