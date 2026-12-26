# Fluidify 3.0.2 · bozza delle note

Scritta il 26 dicembre 2026 dal codice, prima di compilare. **Ogni riga va riletta dopo le prove: resta solo quello che si è visto funzionare.** Il testo inglese si scrive allora, dalla versione italiana finale.

## Italiano, da accorciare

Playlist: si toglie proprio il brano toccato, anche con podcast o due copie uguali, e la rimozione finisce anche se esci dalla pagina. Un'aggiunta interrotta riprende da dove era.
Musica: togliendo le cuffie si ferma anche se era partita dal computer. Il timer «A fine brano» si ferma davvero. Dopo una telefonata lunga riprende.
Orologio: la Pausa e le cuffie tolte valgono anche mentre si carica altro. Togliere una playlist libera lo spazio. Le raccolte continuano oltre il centesimo brano.
Casse: telefono e orologio dicono se un comando non è arrivato.
Auto e voce: un titolo chiesto a voce si cerca e parte. All'avvio le playlist non risultano più vuote.
Account: ascolti, cuori e richieste in attesa restano di chi li ha chiesti. Si può rientrare in Spotify senza uscire.
Download: se la scelta sui preferiti non si legge, i brani restano. «Elimina tutti i download» libera anche copertine e video.

## Da dire a chi aggiorna

- Gli ascolti fatti senza rete e non ancora inviati a Spotify si perdono con l'aggiornamento: l'app non può sapere con certezza di chi sono.
- Si toglie il limite della 3.0.1: i brani si possono togliere di nuovo anche dalle playlist con podcast o brani non disponibili.

## Limiti da mettere nella pagina della release

- Quando suona il telefono, se una playlist contiene due volte lo stesso brano, dall'orologio parte la prima copia.
- Una telefonata oltre i dieci minuti può ancora lasciare la musica ferma.
- Se non suona niente, Android può non avvisare che le cuffie sono state tolte.
- In auto, una playlist già aperta e modificata altrove può restare vecchia finché non si riapre.

## Note di lavoro, non per il pubblico

- Ramo `t3/fluidify-302`, `2a7f5fa54`, sopra la 3.0.1 `ea4d62c7`: circa 8.100 righe aggiunte e 1.900 tolte nel codice delle due app e del motore. **È molto per una correzione:** provarla in beta prima di renderla stabile, se Alessio è d'accordo.
- Resoconti sul ramo: `correzioni/UNIONE-302.md` e `correzioni/VOCE-302.md`, coi limiti completi.
- Prove sui dispositivi: [PROVE-3.0.2.md](PROVE-3.0.2.md). Le prime da fare: misure con la playlist usa e getta, cuffie tolte, voce in auto ad app chiusa.
- Versione e codice versione sono ancora quelli della 3.0.1.
