# Revisione dei «vecchi download», `ea6a3b56`: da correggere prima

L'attribuzione dei vecchi brani regge: non sono riuscito a farle perdere un file. Il pericolo viene dopo, dalla sincronizzazione. Se Spotify risponde con un elenco non intero, l'app cancella brani che nessuno ha tolto. C'era già nella 2.0.1, ma questo ramo riporta sotto quella regola tutti i vecchi download, dal primo avvio.

Ho usato dati scritti dal codice vero della 2.0.1 e della beta.7. Non ho provato su telefono, con il suono o con lo Spotify vero.

## Blocca l'uscita (tutti e tre certi, eseguiti)

**V-1 · Un elenco letto male cancella i brani scaricati.** `ui/MainViewModel.kt:4330, 4588, 4741`; `backend/SpotifyBackend.kt:192`; `data/GatewayTracks.kt:23, 25`
- **Passi:** playlist scaricata con la 2.0.1, aggiorni, apri con la rete che va e viene.
- **Che cosa si perde:**
  - **Il motore legge solo parte dei titoli** (senza chiave personale): da 12 brani la playlist resta a 4.
  - **Brani mandati senza dati, o «non ascoltabili qui»:** spariscono anche dai Brani che ti piacciono.
  - **Elenco che finisce prima del totale:** 11 file cancellati su 26.
- **Rimedio:** un brano esce solo se l'elenco completo degli indirizzi è stato letto e il suo non c'è. `rimedio-rete-che-balla.diff`, provato, chiude solo il primo caso.
- **Frequenza:** non so quanto spesso Spotify risponda così.

**V-2 · L'orologio fa lo stesso, e con un elenco vuoto cancella tutto.** `wear/WearLibrarySource.kt:301-318`; sull'orologio `CompleteTrackList.kt` e `WatchDownloadFiles.kt`
- **Restano:** su 12 brani, 4, 9 o 0 secondo la risposta. Gli album sono i più esposti.
- **Rimedio, non scritto:** il telefono risponde «non disponibile» se l'elenco non è intero. Protegge anche un orologio ancora alla 2.0.1, che quella risposta la rispetta già (letto).

**V-3 · La 2.0.1 a volte cancella il proprio elenco, e la 3.0 non mostra più niente.** `data/DownloadStore.kt:318`
- **Quanto succede:** al PC, dopo due salvataggi attaccati, 12 volte su 40 con 300 brani. I file restano, ma invisibili e senza avviso.
- **Rimedio provato:** `rimedio-elenco-sparito.diff`, che hai già. Le otto traduzioni sono da rileggere.

## Può aspettare

- **V-4, media:** se nella 2.0.1 nessuno era dentro e poi entra un'altra persona col consenso acceso, i cuori della prima vengono cancellati. L'autore lo dichiara. Meglio tenerli da parte.
- **V-5, bassa:** Alba dice «Più tardi», poi entra Bruno, l'unico con download suoi: i brani vanno a lui senza domanda.
- **V-6, bassa:** la domanda arriva anche con zero brani in attesa.
- **V-7, bassa:** con memoria piena, account cambiato e app riaperta, i brani vanno al secondo account.
- **V-8, bassa:** chi nella beta aveva cancellato le ricerche recenti rivede quelle della 2.0.1.
- **V-9, bassa:** la copia della beta fissata in alto va fissata di nuovo.
- **V-10, bassa, letto:** in Android Auto, alla prima apertura, può mancare «Download».
- **V-11, bassa, letto:** per una chiave di un altro account l'avviso dice «Sessione scaduta».

**Di chi sono i brani:** chi era dentro nella 2.0.1 li ritrova subito. Se era uscito, la credenziale era già stata cancellata e non si poteva sapere. La scelta dell'autore è accettabile, tranne V-4.

**Limite:** chi ha perso l'elenco passando alla beta.7 non lo ritrova.

## Provato a rompere senza riuscirci

- **Uccisione a ogni scrittura e memoria piena:** 213 prove, nessun file perso.
- **Sequenze a caso sui download:** 2.800 sul ramo e 1.800 col rimedio di V-3. Sono emersi solo V-5 e V-7.
- **Giornate col view model vero, con i file cancellati davvero:** 346 sul ramo, 440 col rimedio di V-3 e 60 sull'unione con tutti e due. Nessuna caduta.
- **Elenco tagliato in ogni punto:** nessun file toccato.
- **Prima sincronizzazione:** risposta vuota, pagina che dà errore, consenso acceso o spento, «Solo su Wi-Fi».
- **Playlist:** cancellata, rinominata, di un altro, aperta senza rete e poi con la rete. Privata e «ogni giorno» non le ho provate a parte.
- **Beta.7 e account:** «Più tardi», «Attribuisci», playlist riscaricata, uscita e rientro con un altro in sei momenti.
- **Chiave personale:** 240 sequenze. Mai nome, foto o chiave sbagliati, mai «Accedi di nuovo» due volte.
- **Domanda e riga in Impostazioni:** otto lingue col testo al 200%.
- **Tempi, 2.000 brani al PC:** 45 ms la prima volta; chi chiede l'account aspetta al massimo 3 ms.
- **Unione con `t3/fluidify-4`**, che contiene già l'orologio: nessun conflitto, 100 prove passate coi due rimedi. L'engine R39.2 non l'ho provato.

**Difetti rimessi:** le prove dell'autore ne vedono 25 su 33. Ne mancano tre che servono: il «no» ai cuori detto nella beta, il rifiuto 4xx sulla chiave, i brani dati al motore senza schermate aperte. Nelle sue prove col view model, poi, il motore finto non cancella i file: per questo V-1 non si vedeva.

## Su un telefono vero, dal più importante

1. **Rete che balla:** playlist da 300 brani, senza chiave personale. Dopo l'aggiornamento togli e rimetti la rete per due minuti: il numero dei brani in Impostazioni non deve scendere.
2. **Modalità aereo:** aggiorna e apri. Niente domande, e i brani si devono sentire.
3. **Orologio:** la stessa prova della rete, con un album e una playlist tenuti al polso.
4. **Elenco sparito**, con una build di prova della 2.0.1: deve dire quanti brani ha ritrovato.
5. **Chiusura forzata** nei primi secondi, con 1.000 o più brani.
6. **Per finire:** chiave personale vera, Android Auto come prima cosa aperta, due account.

Le copie temporanee grandi sono tolte e la copia comune non ha file cambiati. Quando l'autore pubblica, rileggo la differenza.

I file sono in `/home/builder/verifiche-private/fluidify-revisione-app-21-12/`:
- [REV-VECCHI-DOWNLOAD.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-VECCHI-DOWNLOAD.md)
- [rimedio-rete-che-balla.diff](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-vecchi-download/rimedio-rete-che-balla.diff)
- [rimedio-elenco-sparito.diff](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-vecchi-download/rimedio-elenco-sparito.diff)
- [Prove](/home/builder/verifiche-private/fluidify-revisione-app-21-12/rev-vecchi-download/prove/LEGGIMI.md)

---

**Orchestratore (24/12 sera):** V-1, V-2, V-3 e V-4 all'autore, prima dell'uscita; V-5, V-6, V-8 e V-11 nello stesso giro; V-7, V-9 e V-10 solo se di poche righe. Regola: un elenco dalla rete non cancella mai da solo.
