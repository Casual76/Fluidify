# Esiti 4.0 · Galaxy S25 con Alessio e AirPods, 16 dicembre 13:08–13:28

Operatore: l'orchestratore (Claude Opus 5.5, account primario), con Alessio presente. Finestra dell'engine dalle 13:10 alle 14:10, chiusa alle 13:28 con il telefono libero. Catture, registri e misure sono in `C:\Users\casua\Documents\Fluidify-prove\16-12\`, fuori da git (`soloist-*.log` contiene il nome dell'account).

## APK

| Build | Contenuto | Uso |
|---|---|---|
| `fluidify-e4-e9604857.apk` (`ca5e1d62…7a36f`) | `t3/fluidify-4` + giri 2 di Soloist e AirPods | La `.e4` di ieri non era più sul telefono: installazione nuova con `install --user 0`, uid 10666, hash di `base.apk` verificato. P1 e P3 |
| `fluidify-e4-40d19a14.apk` (`7dd5120b…9c9db`) | `t3/fluidify-4` + giri 3 (ramo `t3/fluidify-prova-16-12-g3`) | Aggiornamento sul posto con `install -r --user 0`. Login e abbinamento di Soloist sono rimasti. S2, AirPods, ritocchi, riavvio |

Firma `d7a409a3…` per tutte e due. Compilate sul PC: la VM era irraggiungibile, poi è arrivata l'eccezione una tantum dell'engine per la chiave di debug. Nessun crash e nessun ANR in tutto il registro della `.e4`. Nessun `rejecting play request` né `playback_error`.

## Esiti per passo

| Passo | Esito | Riscontro |
|---|---|---|
| P0 | OK | Schermo sbloccato, valori in `baseline-s25.txt`. Alessio ha rifatto l'accesso e ha ricollegato Soloist con la sua chiave. Proton Pass non è comparso |
| P1 · Soloist suona | **OK** | Daily Mix 3 suona negli AirPods (lo conferma Alessio) con il badge FLAC. Una sola richiesta di focus e nessun `handleLoss`: **S1 è chiuso sul telefono**. Avanti funziona, come i salti e la pausa dati da fuori con i comandi Connect |
| P2 · coda ripresa dopo un riavvio | **in parte** | Prima volta, subito dopo l'aggiornamento a `40d19a14`: il Play dal mini player passa dall'adozione di librespot mentre Soloist si riavvia, e il brano resta in pausa. Alessio lo ha fatto partire a mano. Seconda volta (13:25, solo `force-stop` della `.e4`): vedi R1 |
| P3 · pausa e ripresa | **OK** | Pausa a 0:27, ripresa a 0:27 |
| S2 · liste interne | **KO** | Confronto sui risultati di ricerca («Leah Kate»), dettagli in S2 qui sotto. L'interruttore è di nuovo su ON |
| P4 · AirPods | OK con difetti | Dettagli in A qui sotto |
| P5 · testi e ritocchi | OK | Impostazioni senza sottotitoli tranne Soloist («Account, build, lossless e chi suona adesso»). Registro della pagina Soloist in ora locale (`+01:00`), PipeWire come avviso. Mini player con l'artista («Just Another Song, Lucy Hale»). Nel Daily Mix il menu del brano non ha più «Rimuovi dalla playlist» (`p4-08`). Lettore: pillola AirPods, «Playlist · Daily Mix 3» e FLAC su tre righe, senza sovrapposizioni (`p4-07`). Titolo hindi: NV, non c'era tempo per cambiare la lingua |
| PR · ripristino | OK | Valori di fine in `postcheck-s25.txt`, uguali a quelli iniziali: keyguard, densità 420, carattere 1.0, Fluid Keyboard, tema, rotazione, refresh `null`, zen 0, `it-IT,en-US`. Volume musica 9 invece di 12 con gli AirPods collegati; il volume lo tocca Alessio, quindi non l'ho cambiato. Musica in pausa. `dev.pampa.fluidify` intatta (vc 31, `lastUpdateTime=2026-12-12 10:12:03`). **La `.e4` `40d19a14` resta installata** (scelta di Alessio). `device_close(shutdown=false)`, «S25 libero» all'engine alle 13:28 |

## S2 · liste interne: nessuna delle due varianti funziona

Lista dei risultati di ricerca «Leah Kate», brano scelto dalla lista:

| Interruttore | Play inviato | Cosa succede |
|---|---|---|
| ON | `context.uri` = il brano, `url` = `context://<brano>`, lista nella pagina | Soloist suona il brano giusto, ma la sua coda diventa **lo stesso brano tre volte**: il resto della lista va perso |
| OFF | senza `uri` né `url` | Soloist resta `idle` con la coda vuota e non suona niente. Il mini player si svuota (niente titolo né copertina) |

Con una playlist vera, invece, il Play con le pagine funziona. Al riavvio delle 13:26 Soloist ha ricevuto i 50 brani del Daily Mix: coda giusta («Bathroom Floor» come prossimo) e posizione giusta (`seek_to` 33 s).

**Direzione per il prossimo giro:** usare la variante ON per il brano scelto, poi mandare a Soloist il resto della lista come coda (o come pagine accettate da Soloist), e provarlo sul telefono con una lista interna di almeno 30 brani. Se un Play viene rifiutato, il mini player non deve restare vuoto: deve tornare al brano di prima o a librespot.

## R1 · Play dopo un riavvio dell'app (13:25)

- 13:25:30: Fluidify si riapre e ripristina 50 brani. Librespot si collega.
- 13:25:43: Play dal mini player. Parte subito **librespot** (OGG 320), in posizione 15,8 s.
- 13:26:00: Soloist si accende, **17 s dopo il Play** e 30 s dopo l'apertura. Fluidify gli manda il Play con la lista intera.
- 13:26:01: Soloist suona alla posizione giusta (33,4 s) con la coda giusta.
- 13:26:08: Alessio mette pausa a mano. Soloist e librespot si fermano tutti e due (41,1 s e 41,2 s).

**Rispetto a ieri funziona**, ma ci sono tre cose:

1. Per 17 s suona librespot e non Soloist. Va bene come ripiego, ma Soloist dovrebbe accendersi prima: all'apertura dell'app, se è collegato, non al primo Play.
2. Librespot è rimasto `sounding=true` e in sincrono con Soloist per tutti gli 8 s in cui suonavano entrambi. Alessio non ha sentito un'eco, quindi probabilmente era muto, ma il registro non lo dice. Da verificare: quando Soloist prende il posto, librespot deve fermarsi o tacere, e il registro deve dirlo.
3. La prima volta (dopo l'aggiornamento) il brano è rimasto in pausa: stessa sequenza, ma con Soloist che si riavviava. Da riprodurre nel prossimo giro con il registro.

## A · AirPods (build `40d19a14`)

| Punto | Esito |
|---|---|
| Permesso | Con l'installazione nuova `BLUETOOTH_CONNECT` non c'era. Alessio ha detto sì. «Accesso Bluetooth» porta dritto alla finestra di sistema: **l'avviso «una sola app di controllo» non è comparso** |
| Collegamento automatico | **OK.** Dopo Consenti gli AirPods si collegano da soli in circa 4 s, senza scegliere niente. Nessun tasto «Collega» |
| Batteria | Anelli pieni (97% / 98%, custodia 99%). Pillola in Home accanto al titolo e nel lettore |
| Menu cuffie | Pulito. «Rilevamento conversazione» mostra solo la nota bloccata «Abilita prima le automazioni di Fluidify.», in grigio. «Cancellazione / del rumore» sta su due righe |
| Pagina AirPods | **Difetto:** l'immagine degli auricolari è tagliata in alto |
| Dopo il riavvio | Per qualche secondo il mini player non ha la pillola AirPods, che torna dopo la riconnessione |

## Da fare nel prossimo giro

Insieme ai problemi delle revisioni del giro 3 (`revisioni/S25/GIRO3-OPUS.md`, `GIRO3-ASTRA.md`):

1. **S2:** variante ON più il resto della lista in coda. Mini player che non si svuota dopo un rifiuto.
2. **R1:** Soloist acceso all'apertura dell'app se è collegato. Librespot fermo o muto, con riga di registro, quando Soloist prende il posto. Riprodurre la pausa del primo Play dopo un aggiornamento.
3. **AirPods:** avviso «una sola app di controllo» prima della finestra di sistema (oppure motivare perché non serve). Immagine degli auricolari intera nella pagina.
4. **Revisioni:**
   - Opus N1 = Astra 4 (Avanti e Indietro durante la prova di Soloist);
   - Opus N2 (l'avviso torna a ogni rientro);
   - Astra 1–3 (pulsante che non ferma la musica dopo una riconnessione, ripresa con stato vecchio, attivazione tardiva della prova);
   - Astra 5–11;
   - Opus N3–N7.
