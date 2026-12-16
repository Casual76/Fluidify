# Esiti 4.0 · Galaxy S25 con Alessio e AirPods, 16 dicembre 16:55–17:10 (giro 4)

Operatore: l'orchestratore (Claude Opus 5.5), con Alessio presente. Finestra dell'engine 16:55–17:35, chiusa alle 17:10 con il telefono libero. Il post-check dell'engine è PASS. Catture, registri e copie di `soloist.log` sono in `C:\Users\casua\Documents\Fluidify-prove\16-12-sera\`, fuori da git: `soloist-*.log` contiene il nome dell'account.

**APK:** `fluidify-e4-5c8310ab.apk` (`95b864fa…86de`, firma `d7a409a3…`), dal merge di prova `t3/fluidify-prova-giro4` (giri 4 di Soloist e AirPods). Aggiornata sul posto con `install -r --user 0` alle 16:54:55; hash di `base.apk` verificato. Login e abbinamento di Soloist sono rimasti.

## Esiti per passo

| Passo | Esito | Riscontro |
|---|---|---|
| Q0 | OK | Partenza in `baseline-s25.txt`, densità letta con `settings`. `dev.pampa.fluidify` mai toccata |
| Q1 · avvio di Soloist (R1) | **OK** | All'apertura `R1 Soloist start, warmup=true` dopo 2 s e `ready=true` mezzo secondo dopo. Il Play dal mini player va dritto a Soloist. Senza Play `R1 Soloist idle after warmup, stopping` dopo esattamente 60 s; al Play successivo Soloist è pronto in 0,4 s e suona in circa 1,5 s. Le pause dei primi secondi erano degli AirPods non ancora nelle orecchie (Alessio) |
| Pausa e Play | **OK** | Pausa a 35.271 ms, 37 s di attesa, ripresa a 35.296 ms, con Soloist (problema 4 di Opus non visto) |
| Q2 · S2 ON | **in parte** | Vedi S2 qui sotto: la prima scelta funziona; dalla seconda la coda di Soloist è sporca |
| Q2 · S2 OFF | **KO** | Soloist `idle`; dopo 8 s torna su librespot e il titolo resta, ma il brano parte da 2:24 (posizione vecchia di Soloist) invece che da 0:00 |
| Q3 · salti nella prova di 8 s | NV | Non c'era tempo per provocare il passaggio |
| Q4 · AirPods | OK con un difetto | Immagine intera; avviso prima della finestra di Android; Annulla senza ritorni. **Difetto:** «Arrestato» dopo l'aggiornamento e dopo Consenti (vedi A) |
| QR | OK | Valori uguali alla partenza (`postcheck-s25.txt`): keyguard, densità 420, font 1.0, Fluid Keyboard, tema, rotazione, refresh, zen 0, lingue, volume musica 11. Musica in pausa, interruttore S2 di nuovo acceso, `BLUETOOTH_CONNECT` di nuovo concesso. **La `.e4` `5c8310ab` resta installata** (Alessio). «S25 libero» all'engine alle 17:10 |

**Errore dell'operatore alle 17:06.** Un Back di troppo dalla Home di Fluidify ha portato al launcher, e ho letto l'elenco testuale degli elementi. Ho riaperto subito la `.e4` per componente. L'elenco non è stato salvato in nessun file. Regola dell'engine da qui in poi: sul launcher niente snapshot, nemmeno testuale; riaprire la `.e4` alla cieca.

## S2 · cosa fa il Soloist vero

Lista dei risultati di ricerca «Leah Kate» (filtro Brani, 8 brani; la lista più lunga non c'era).

1. **Prima scelta, brano 5** (`S2 Play ON index=4 size=8`, pagina di un brano solo):
   - Soloist suona il brano e risponde `upcoming=[X,X,X]`;
   - le 3 aggiunte sono accettate, poi `S2 queue confirmed expected=3 received=3`;
   - dopo la conferma: `upcoming=[6,7,8,X,X,X,X,X,X,X]`. Le aggiunte vengono prima, **poi il brano scelto si ripete all'infinito**, perché in Soloist è rimasto attivo il ripeti del contesto. Il «×3» della mattina era questo.
   - Avanti → brano 6, giusto.
2. **Seconda scelta sulla stessa ricerca, brano 2:**
   - le aggiunte di prima **sono ancora nella coda utente** di Soloist: `upcoming=[6,7,8,3,4,…]`;
   - quindi `S2 queue mismatch expected=6 received=80`, poi `return to librespot`, poi **`load failed: another device has playback`** (Soloist era ancora il dispositivo attivo). Non suona niente.
   - Al Play successivo il ciclo si ripete: librespot, prova di Soloist, mismatch, librespot.
3. **Daily Mix dopo la ricerca:** il primo brano è giusto, ma con Avanti parte «Space» di Leah Kate, un brano rimasto dalla ricerca, invece del secondo brano del Daily Mix. È il problema 1 di Opus, confermato.
4. **Dopo un riavvio del processo** Fluidify ha ripristinato «101 tracks at 21»: la sua coda ha copiato quella sporca di Soloist.

**Direzione per il giro 5** (mandata all'agente alle 17:1x):
- prima di ogni nuovo Play, togliere dalla coda utente di Soloist le voci aggiunte da Fluidify, oppure sostituire la coda con `set_queue`;
- mandare in modo esplicito le opzioni di ripetizione e casuale;
- il ritorno a librespot deve prima riprendere la riproduzione su Connect e usare la posizione chiesta;
- la coda di Fluidify non deve copiare i resti di Soloist;
- il finto Soloist deve riprodurre questi comportamenti.

## A · AirPods

| Punto | Esito |
|---|---|
| Immagine | **OK.** Auricolari e custodia interi, anelli al loro posto (`q4-01`) |
| Avviso | **OK.** Col sì di Alessio ho revocato `BLUETOOTH_CONNECT` alla sola `.e4`. All'avvio a freddo, con il consenso vecchio, nessun avviso automatico. La riga «Accesso Bluetooth» apre l'avviso «Usa una sola app alla volta…» prima della finestra di Android (`q4-05`). Annulla lo chiude, e uscendo e rientrando nella pagina non torna. Continua → finestra di Android → Consenti, premuto da Alessio |
| Ricollegamento | **KO.** Dopo l'aggiornamento sul posto la pagina diceva «Arrestato» con «Riattiva AirPods», con gli AirPods già collegati in A2DP. Dopo Consenti di nuovo «Arrestato» (`q4-07`). Riattiva collega subito. Atteso: ricollegamento automatico; solo lo Stop dell'utente lascia «Arrestato». Mandato al giro 5 AirPods |
| Diagnostica | La pagina ha ancora «Collega AirPods»: va bene lì |
