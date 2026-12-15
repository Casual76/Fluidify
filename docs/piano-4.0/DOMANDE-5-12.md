# Domande per Alessio — 5 dicembre (dalle 14)

Raccolte di mattina mentre eri fuori. Te le faccio in chat con le domande a scelta; qui c'è il perché.

## 1. Come ci fidiamo del programma di Spotify che Soloist scarica

**Il problema** (revisione di sicurezza S8, punto 1, `soloist/S8-SICUREZZA.md`): Soloist scarica da Spotify il suo programma, e lo rinnova circa ogni 90 giorni. Oggi Fluidify controlla il collegamento sicuro (HTTPS) con il server di Spotify, la grandezza del file e il suo formato. Non ha però un elenco di versioni «approvate». Se un giorno qualcuno riuscisse a mettersi al posto del server di Spotify o a manometterlo, Fluidify accetterebbe un programma falso. Quel programma girerebbe con gli stessi permessi di Fluidify: potrebbe leggere i suoi dati e usare la rete.

**Le scelte**:
1. **Elenco firmato da te** (consigliata): Fluidify accetta solo le versioni di Soloist che tu hai approvato, con una firma digitale tua che arriva dal server Pampa (come i flag remoti). Quando Spotify pubblica una versione nuova, finché non la approvi Fluidify continua con quella vecchia, finché è valida, oppure torna a librespot. È la strada più sicura, ma ogni circa 90 giorni c'è un piccolo compito per te (o per un agente con il tuo via). La chiave per firmare resta solo tua.
2. **Fiducia in Spotify, come fa Square**: si accetta quello che arriva dal server di Spotify via HTTPS, e resta il freno a distanza che hai già (puoi bloccare una versione dal server Pampa). È la strada più semplice, nessun compito per te; il rischio residuo va scritto agli utenti.
3. **Prima la 2, poi la 1**: beta con la 2 per pochi tester, e l'elenco firmato prima dell'uscita a tutti.

## 2. Le domande sulle licenze (pronte alle 07:55, dettagli in `soloist/S8-DOMANDE.md`)

1. **Dove stanno i sorgenti di glibc e GCC** (un archivio da 117 MB, già pronto e verificato). **Finché non c'è, ferma la prima release con Soloist.**
   - A: allegato alla release su GitHub `Casual76/Fluidify` (consigliata);
   - B: cartella sul sito Pampa;
   - C: offerta scritta per 3 anni.
2. **`Casual76/fluid-engine` è pubblico?** Finisce nell'APK e contiene codice GPL.
   - A: renderlo pubblico (consigliata);
   - B: tenerlo privato e allegare un archivio dell'engine a ogni release;
   - C: è già pubblico.
3. **Il lettore di QR di Google** (proprietario) nelle build pubbliche con Soloist.
   - A: tenerlo e dirlo (consigliata);
   - B: toglierlo, e per entrare in una Jam si incolla il link;
   - C: due build.
4. **I sorgenti delle librerie MPL del core Rust** (Symphonia, priority-queue).
   - A: indicare crates.io e `Cargo.lock` (consigliata, già fatto);
   - B: allegarli alla release.
5. **Dove vanno le segnalazioni.**
   - A: i Problemi di GitHub (consigliata);
   - B: un indirizzo e-mail dedicato;
   - C: tutti e due.
6. **Il link «Licenze di Square» nell'app** punta a un commit vecchio: spostarlo su `master` (consigliata).

## Risposte di Alessio (5/12, 11:11, domande a scelta)

- **Fiducia nelle build di Soloist**: **fiducia in Spotify, sempre** (come Square). Niente elenco firmato; il punto 1 della revisione di sicurezza è un rischio accettato, da scrivere agli utenti. Resta il freno a distanza delle versioni.
- **Sorgenti di glibc e GCC**: **allegato alle release su GitHub** (`Casual76/Fluidify/releases`), variante di testo A.
- **`Casual76/fluid-engine`**: **già pubblico** (verificato: `public`).
- **Lettore QR di Google**: **si tiene**, solo nelle build con Soloist, dichiarato.
- **Librerie MPL del core Rust**: indicare crates.io e `Cargo.lock`, basta così.
- **Segnalazioni**: **Problemi (Issues) di GitHub** di `Casual76/Fluidify`. Erano spenti: con il sì di Alessio li ho **accesi** alle 11:11.
- **Link «Licenze di Square»** nell'app: su `master`.

Le modifiche (indirizzo dei sorgenti, testo A in 8 lingue, link su `master`, rischio accettato nei documenti) le fa l'agente Sol del giro 2 delle correzioni di sicurezza, sullo stesso ramo.

## 14/12 · Da confermare: le credenziali di Soloist dopo un collegamento a metà

Quando il PC collega Soloist ma Fluidify poi non riesce a parlargli entro 10 minuti, oggi l'app cancella tutto e bisogna ricollegarsi da capo. Ho scelto di **tenerle**: Soloist si ferma e la pagina dice «Collegato, ma Fluidify non riesce a parlare con Soloist» con «Riprova». Si cancellano ancora se esci dall'account, se cambi account o con «Dimentica e ricollega». Se preferisci la regola di prima (cancellare sempre dopo 10 minuti), dimmelo e la rimetto.

Due aggiunte della correzione, da confermare insieme: le credenziali restano anche se chiudi l'app o premi «Smetti di aspettare» **dopo** che il PC si è già collegato (prima chiudere l'app in quei 10 minuti cancellava un collegamento riuscito); e ogni avvio di Soloist non ancora confermato ha di nuovo il suo limite di 10 minuti (prima, dopo un riavvio dell'app, poteva restare acceso senza limite).

## 14/12 sera · Da guardare insieme sul telefono (nessuna urgenza)

- **Volti degli amici in Home.** Con più di 4 amici ora compare un tondo «+N» accanto ai volti. Prima il numero era tolto apposta. Lo vuoi o lo tolgo?
- **Tasto Ripeti nel lettore.** Ora ha tre stati letti da TalkBack (spento, tutti i brani, questo brano). Quando lo premi, il cerchio acceso dietro resta fermo, mentre in Casuale si muove con l'icona. Per farlo muovere serve una piccola aggiunta all'engine. Ti dà fastidio?

## Risposte di Alessio (15/12, 07:2x, domande a scelta)

- **Credenziali di Soloist dopo un collegamento a metà:** «Tenerle». Resta tutto come scritto sopra, comprese le due aggiunte (credenziali tenute se chiudi l'app o smetti di aspettare dopo che il PC si è collegato; 10 minuti per ogni avvio non confermato).
- **Volti degli amici in Home:** «Tenerlo». Il tondo «+N» oltre i 4 volti resta.
- **Tasto Ripeti:** «Va bene così». Il cerchio acceso resta fermo; nessuna richiesta all'engine.
- **Prove:** dalle 14 circa, prima il tablet, poco dopo il telefono e gli AirPods.

## Risposte di Alessio (15/12, durante la prova sull'S25)

- **TalkBack:** «è accessibilità e ho deciso per la prima release di tenerla secondaria». Non si prova adesso.
- **Troppo testo:** giro su tutta l'app. Via le frasi sotto i titoli che non aggiungono niente; restano solo gli avvisi che servono davvero.
- **AirPods:** il collegamento deve essere automatico, anche in background; il tasto «Collega AirPods» non dovrebbe nemmeno vedersi.
- **Copia `.e4`:** resta sul telefono.
- **Correzioni:** subito sulla VM con GPT-6.3 Astra, in due gruppi paralleli, poi revisione Opus e Neon.
