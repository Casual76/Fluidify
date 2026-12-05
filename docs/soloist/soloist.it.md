# Soloist in Fluidify (beta sperimentale)

**Soloist è una funzione sperimentale e facoltativa.** Spenta di serie: se non la accendi, Fluidify
si comporta come sempre. Leggi anche «I rischi» più sotto prima di accenderla.

## Che cos'è, e cosa ti dà in più

Soloist è il player ufficiale di Spotify «senza schermo»: Spotify lo ha fatto per computer Linux, Mac e
Windows (per esempio un Raspberry Pi che fa da cassa). Su Android non è previsto. Fluidify lo fa
girare dentro l'app, come player del telefono, **al posto del player di Fluidify** (quello che usa di
serie, chiamato librespot). Intorno resta tutto di Fluidify: l'aspetto, i testi, la coda.

Con Soloist hai, così come li dà Spotify:

- **Audio lossless**: la musica senza perdita di qualità (FLAC, fino a 24 bit), se il tuo abbonamento la
  include. Si sente davvero con un cavo o un DAC USB; col Bluetooth il suono viene ricompresso e non è più
  lossless.
- **Mix**: le playlist «Mix» con le transizioni fra un brano e l'altro, come nell'app Spotify.
- **Smart Shuffle** sulle playlist: Spotify aggiunge brani consigliati (nella coda hanno una stellina).
- **Jam**: ascolti insieme agli amici; la avvii da Fluidify (con codice QR e link) o entri in quella di un
  altro inquadrando il QR.
- **DJ**: il DJ di Spotify, che sceglie i brani e parla fra l'uno e l'altro.

È una beta: Jam, DJ e Smart Shuffle sono le parti più nuove e possono avere difetti.

Cosa **non** c'è con Soloist: gli effetti audio di Fluidify (karaoke, dissolvenza) sono spenti mentre suona
Soloist, che suona la musica così com'è, con le transizioni di Spotify. Sull'orologio (Wear OS) Soloist non c'è.

## Cosa serve

- Un **telefono a 64 bit** (ARM a 64 bit, quasi tutti quelli degli ultimi anni). Sugli altri Soloist non viene offerto.
- **Spotify Premium.**
- Una **chiave Soloist**, personale: la crei tu, una volta, sul sito di Spotify per sviluppatori
  (`developer.spotify.com/dashboard/soloist`) con il tuo account Premium. Non darla a nessuno.
- **Un computer o un altro telefono con l'app Spotify**, sulla stessa Wi-Fi, per collegare Soloist la prima volta.
- Una **versione di Fluidify che include Soloist.** Se in Impostazioni → App → Funzioni sperimentali la
  riga Soloist dice «Non incluso in questa versione di Fluidify», hai una versione senza.
- Internet. Soloist non suona senza rete (i brani scaricati e i file del telefono li suona il player di Fluidify).

## Come si accende

1. Impostazioni → **App** → **Funzioni sperimentali** → accendi **Soloist**. Leggi l'avviso e conferma.
   Si apre da sola la guida in tre passi (puoi chiuderla con «Più tardi» e riprenderla dalla pagina di Soloist).
2. **La chiave.** Tocca «Apri il sito di Spotify per sviluppatori», entra col tuo account Premium, crea la
   chiave, copiala e incollala in Fluidify, poi «Salva la chiave». Resta su questo telefono.
3. **Il download.** Tocca «Scarica» (circa 13 MB, direttamente da Spotify).
4. **Il collegamento.** Sul computer o sull'altro telefono apri Spotify, tocca l'icona dei dispositivi e scegli
   **esattamente** il nome che la guida ti mostra (di solito «*il tuo telefono* · Soloist (Fluidify)»).
   Usa lo **stesso account Spotify** con cui sei entrato in Fluidify: se colleghi un altro account, Fluidify
   lo dice, ferma Soloist e ti offre «Dimentica e ricollega».

Quando ha finito vedi «Collegato. Soloist è pronto.» Da allora Soloist suona da solo quando può.

La pagina **Soloist** (Impostazioni, in fondo all'elenco delle pagine) ti dice chi suona adesso e perché,
se il suono è lossless e bit-perfect, l'account, la versione di Soloist e quanti giorni funziona ancora, e ha
«Riprova», «Aggiorna Soloist ora» e «Dimentica il collegamento». In Impostazioni → Riproduzione scegli la qualità di
Soloist, una per la Wi-Fi e una per i dati mobili: Automatica, Normale, Alta, Molto alta o Lossless (il
lossless consuma circa 600 MB l'ora).

## Come si spegne

Impostazioni → App → Funzioni sperimentali → spegni **Soloist**. Torna subito il player di Fluidify.
«Dimentica il collegamento» (pagina di Soloist) fa uscire Soloist dal tuo account su questo telefono. Per
togliere dal telefono tutto quello che Soloist ha lasciato (programma, chiave, collegamento, cache) serve cancellare i
dati di Fluidify dalle impostazioni di Android, o disinstallare l'app: cancella anche il resto dei dati dell'app.

## Cosa scarica, da dove, ogni quanto

Soloist non è dentro Fluidify: **lo scarica il telefono da Spotify**, dall'indirizzo
`soloist-builds.spotifycdn.com`, e nessun altro. Fluidify controlla il file prima di usarlo (che arrivi da
quell'indirizzo, che non sia troppo grande, che sia davvero un programma per telefoni a 64 bit) e ne
registra l'impronta (SHA-256), che vedi nella pagina di Soloist come «build». Spotify non pubblica firme o
impronte da confrontare, quindi la fiducia è nell'indirizzo e nel collegamento protetto (HTTPS).
Fluidify tiene anche la versione precedente, per tornarci se la nuova non parte.

**Ogni versione di Soloist scade dopo circa 90 giorni.** Fluidify controlla una volta al giorno se Spotify ne ha
una nuova. Se c'è e a quella che usi mancano 7 giorni o meno, una notifica («Soloist va aggiornato») ti chiede di
aggiornare: se non rispondi, Fluidify lo fa da solo 2 giorni prima della scadenza; se è già scaduta, subito. Dalla
pagina di Soloist puoi farlo a mano con «Aggiorna Soloist ora».

Insieme a Soloist, l'app porta le librerie di Linux che gli servono (la glibc e due librerie del compilatore
GCC, di Debian, con qualche modifica a due file). Licenze e sorgenti: Impostazioni → Informazioni → «Licenze di Soloist».

## Quando non va

Fluidify sceglie da solo chi suona, e **torna al player di Fluidify** (librespot) quando Soloist non può:
- Soloist è spento, non è ancora scaricato o collegato, la chiave manca, o hai collegato un altro account;
- non parte: se si ferma due volte di fila appena avviato, Fluidify rinuncia, lo dice con l'ultimo errore e
  propone «Riprova»;
- la sua versione è scaduta (ne arriva una nuova);
- manca la rete: suonano i brani scaricati;
- il brano è **scaricato**, o è un **file del telefono**: li suona sempre il player di Fluidify.

La pagina di Soloist dice sempre chi suona e perché. Il passaggio da uno all'altro non dovrebbe lasciare buchi, ma
è fra le cose più difficili da fare bene: se senti un salto o vedi un brano sbagliato, segnalalo.

## I rischi (detti chiaramente)

- **È un uso non ufficiale del player di Spotify.** Soloist è di Spotify, ma Android non è fra le piattaforme
  che Spotify prevede, e Fluidify lo fa girare in un modo che Spotify non ha pensato. **I termini di Spotify
  potrebbero non permetterlo**: non sono riuscito a trovare una regola che lo vieti né una che lo permetta.
- **C'è un rischio per il tuo account Spotify:** Spotify potrebbe limitarlo o sospenderlo. Non abbiamo notizia
  di casi, ma non possiamo escluderlo, e il resto di Fluidify resta comunque non ufficiale. Se non vuoi correre
  rischi per il tuo account principale, non accendere Soloist.
- **Il programma scade** (ogni ~90 giorni) e si rinnova scaricandone uno nuovo: se Spotify smette di pubblicarlo o
  cambia indirizzo, Soloist si ferma e suona il player di Fluidify. Un aggiornamento di Android o di Soloist
  può romperlo da un giorno all'altro.
- **Solo telefoni a 64 bit.**
- **C'è un servizio in ascolto sulla rete.** Per collegarsi, Soloist apre un piccolo servizio di Spotify sulla
  tua Wi-Fi. Fluidify lo annuncia in rete **solo durante il collegamento** (al massimo 10 minuti) e poi lo ritira,
  ma il programma di Spotify non ha un comando per tenere chiusa quella porta mentre gira: chi è sulla stessa
  rete e la trova potrebbe provare a collegare il proprio account (lo sappiamo dalla documentazione di Spotify, non
  l'abbiamo ancora misurato sul telefono). Se succede, Fluidify di solito se ne accorge e ferma Soloist, ma
  **su una Wi-Fi pubblica o della scuola è meglio tenere Soloist spento**. Dentro il telefono c'è
  anche un canale di comando locale, senza password (Spotify non la prevede), raggiungibile solo dalle app del tuo
  telefono: un'altra app potrebbe comandare la musica o vedere cosa ascolti.
- **Più dati e più batteria**, soprattutto in lossless.
- **Un telefono con il «debug USB» acceso**, collegato a un computer, può vedere la tua chiave Soloist mentre
  Soloist gira (Spotify la vuole per forza fra gli argomenti del programma). Tienilo spento.

## Cosa resta sul telefono e cosa finisce nei log

- **Sul telefono, nella memoria privata dell'app** (fuori dai backup e dal trasferimento da telefono a
  telefono): il programma Soloist e quello di prima, la **chiave Soloist** (chiusa nella cassaforte del telefono,
  mai nei log né nelle segnalazioni), il collegamento al tuo account (la sessione di Soloist, e il nome dell'account
  che la pagina di Soloist mostra), una cache della musica suonata (fino a un decimo dello spazio libero, fra 300 MB e
  2 GB) e le tue scelte.
- **Nei log:** Fluidify tiene in memoria gli ultimi 400 fatti di Soloist (avvii e arresti, errori, download con i
  primi 12 caratteri dell'impronta, formato dell'audio). **Non finisce su disco** e sparisce quando l'app si
  chiude. Non contiene la chiave, il nome dell'account né il nome del telefono. Non lo manda nessuno da solo:
  esce solo se tocchi «Copia il registro» o mandi una segnalazione.
- Soloist, come ogni app Spotify, parla con Spotify: quello che Spotify ne fa è nelle sue regole.

## Come segnalare un problema

Impostazioni → Informazioni → **Segnala un problema**. Scrivi cosa stavi facendo, cosa ti aspettavi e cosa è
successo; puoi aggiungere uno screenshot (coprendo i tuoi dati con il pennarello). Con Soloist acceso, la
segnalazione porta anche il registro di Soloist, ripulito come sopra; «Mostra tutto quello che parte» te lo fa
vedere prima. Fluidify prepara il file e **sei tu a scegliere dove mandarlo** (Copia, Salva in File, Altre app…):
mandalo nelle segnalazioni del progetto, su <https://github.com/Casual76/Fluidify/issues>. Dalla pagina di
Soloist, «Copia il registro» fa la stessa cosa in solo testo.

Dì sempre: il modello del telefono, la versione di Android, la versione di Fluidify, e se la riga «Perché»
della pagina di Soloist dice qualcosa di strano.
