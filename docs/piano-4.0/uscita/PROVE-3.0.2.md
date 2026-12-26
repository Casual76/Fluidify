# Fluidify 3.0.2 · Prove da fare sui dispositivi

Raccolte dagli agenti che hanno scritto e riletto le correzioni (26 dicembre 2026). Tutto è scritto e letto, niente è ancora compilato. Si fanno dopo la serie verde, in finestre date dall'engine; quelle con l'account sono di Alessio, col suo sì.

## Con una playlist usa e getta (solo numeri e sì/no, mai nomi)

Misure che decidono se la correzione delle playlist è giusta:
1. Playlist da più di 1.000 brani: la prima risposta è intera? In una finestra da metà lista ci sono posizione, lunghezza e revisione, ed è uguale alla prima?
2. Dieci brani aggiunti in giorni diversi: la data della pagina e quella del motore coincidono entro un secondo?
3. Una rimozione riuscita: la risposta contiene la lista intera? Per quanti secondi una nuova lettura dà ancora quella vecchia?
4. Posizione giusta e brano sbagliato: Spotify rifiuta?
5. Un brano che Spotify sostituisce con un'altra versione: la fonte principale dice anche l'indirizzo originale?

Nell'app:
1. Con `[episodio, A, B, A]`, togliere la seconda A.
2. Aprire la pagina, togliere e rimettere A dal computer, poi toglierla dal telefono: deve rifiutare.
3. Copiare 150 brani, modalità aereo a metà, tornare in rete e ritoccare la playlist: devono essere 150.
4. Togliere un brano, uscire subito e staccare la rete: l'avviso nomina brano e playlist.

## Cuffie e musica

1. **Cuffie, telefono.** App appena aperta, Soloist spento, mai premuto Play. Musica dal PC, togli le cuffie: pausa. Ripeti con l'app in secondo piano e lo schermo spento.
2. **Cuffie, orologio fermo.** Telefono lontano, collega le cuffie, scegli una playlist scaricata: suona nelle cuffie, con l'altoparlante permesso e vietato.
3. **«Ascolta qui»**, appena compare: parte nelle cuffie. Poi cuffie nella custodia: solo l'avviso, dopo circa 3 secondi. Poi toccalo e metti subito in pausa il telefono: all'arrivo delle cuffie non parte niente.
4. **Altoparlante vietato** sull'orologio, poi Play senza cuffie: silenzio completo, anche all'inizio.
5. **PC e telefono.** Con Ripeti tutto, togli un brano dalla coda sul telefono e subito sceglilo dal PC: la musica continua e il PC comanda ancora. Ripeti con una playlist di oltre 80 brani, mescolata.
6. **«A fine brano» sul telefono**, dissolvenza a 6 secondi: sfuma e si ferma, anche in modalità aereo con brani scaricati. Poi accendilo e spegnilo subito: la dissolvenza deve esserci ancora.
7. **«A fine brano» sull'orologio**, in una playlist e con Ripeti uno.
8. **Telefonata** di 6-7 minuti sul telefono e di 3 sull'orologio: la musica torna.
9. **Coda A, A, B:** Avanti fa sentire la seconda A.
10. **Orologio senza rete** per più di 15 minuti, meglio se dorme, poi rete: silenzio. Play funziona.

## Account

1. Due account: esci con un brano in corso da più di trenta secondi, entra con l'altro, guarda «Ascoltati di recente» nell'app di Spotify. Su telefono e orologio.
2. Rientro con «Accedi di nuovo» e musica in corso: non si ferma, l'orologio si autorizza. Poi con un altro account nel browser. Annotare se Spotify risponde a `/me` per il client del lettore, o se serve la seconda strada.
3. Aggiornamento dalla 3.0.1 con ascolti in attesa e preferiti scaricati.

## Auto, widget, avvisi

1. Riavvia il telefono, collega l'auto e apri subito Playlist. Ripeti in modalità aereo, poi riaccendi la rete: l'elenco arriva da solo.
2. Voce: un titolo vero, uno inventato (la musica resta), «metti un po' di musica». Ripeti ad app chiusa. Poi premi Pausa mentre cerca: la musica resta ferma. Con la musica su una cassa, un titolo chiesto a voce passa al telefono solo quando parte.
3. Download in auto: raccolta scaricata a metà, senza rete. Con migliaia di brani si apre senza attese.
4. Widget: ferma la musica dalla cassa e premi subito Pausa; poi Avanti e Precedente con una cassa.
5. TalkBack col widget alto una riga, o caratteri al 200%.
6. Aggiornamenti spenti sul polso: guarda la tendina del telefono.

7. **Voce e cuffie:** chiedi un titolo all'assistente e togli subito le cuffie: non parte niente dall'altoparlante. Poi, in auto, titolo e Play dal volante: parte il titolo.

## Orologio e casse

1. Playlist di oltre 100 brani e coda lasciata aperta.
2. Togli una playlist mentre si scarica, con telefono 3.0.2 e 3.0.0: i brani spariscono e lo spazio torna.
3. Cassa lenta o spenta: pausa dal polso, dalla notifica e dal telefono; volume e libreria rispondono subito.
4. Tre brani tolti in fretta dalla coda di una cassa, uno annullato.

## Spazio e dati

1. «Elimina tutti i download» con migliaia di brani: tempo, spazio liberato, copertine ancora presenti in Home, Cronologia e Statistiche.
2. Avvio con migliaia di brani scaricati: nessun rallentamento.
3. Indice dei download rovinato apposta su un emulatore: i brani tornano.
