# Domande per Alessio — 5 dicembre (dalle 14)

Raccolte di mattina mentre eri fuori. Te le faccio in chat con le domande a scelta; qui c'è il perché.

## 1. Come ci fidiamo del programma di Spotify che Soloist scarica

**Il problema** (revisione di sicurezza S8, punto 1, `soloist/S8-SICUREZZA.md`): Soloist scarica da Spotify il suo programma, e lo rinnova circa ogni 90 giorni. Oggi Fluidify controlla il collegamento sicuro (HTTPS) con il server di Spotify, la grandezza del file e il suo formato. Non ha però un elenco di versioni «approvate». Se un giorno qualcuno riuscisse a mettersi al posto del server di Spotify o a manometterlo, Fluidify accetterebbe un programma falso. Quel programma girerebbe con gli stessi permessi di Fluidify: potrebbe leggere i suoi dati e usare la rete.

**Le scelte**:
1. **Elenco firmato da te** (consigliata): Fluidify accetta solo le versioni di Soloist che tu hai approvato, con una firma digitale tua che arriva dal server Pampa (come i flag remoti). Quando Spotify pubblica una versione nuova, finché non la approvi Fluidify continua con quella vecchia, finché è valida, oppure torna a librespot. È la strada più sicura, ma ogni circa 90 giorni c'è un piccolo compito per te (o per un agente con il tuo via). La chiave per firmare resta solo tua.
2. **Fiducia in Spotify, come fa Square**: si accetta quello che arriva dal server di Spotify via HTTPS, e resta il freno a distanza che hai già (puoi bloccare una versione dal server Pampa). È la strada più semplice, nessun compito per te; il rischio residuo va scritto agli utenti.
3. **Prima la 2, poi la 1**: beta con la 2 per pochi tester, e l'elenco firmato prima dell'uscita a tutti.

## 2. Altre domande su Soloist

Quelle sulle licenze (dove mettere i sorgenti della glibc, il lettore di QR di Google nelle build pubbliche) le prepara l'agente delle licenze in `soloist/S8-DOMANDE.md`.
