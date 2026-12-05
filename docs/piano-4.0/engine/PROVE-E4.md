# Collaudo E4 in una sola sessione

Sessione da organizzare dopo l’unione di A3 e W1. Si provano telefono, tablet e orologio nella stessa finestra. Tempo stimato **90 minuti** a partire dagli APK pronti. Lo stato di ogni punto può essere PASS, FAIL o NV se manca una condizione per provarlo.

## Preparazione della coppia firmata

L’orchestratore lancia questo comando dalla cartella principale dopo l’unione. I due APK `debug` portano il pacchetto `dev.pampa.fluidify.e4`. L’opzione usa la configurazione di firma già presente nella cartella principale.

```powershell
$fyCheckout = 'C:\VibeCoded Projects\Fluidify'
Set-Location -LiteralPath $fyCheckout
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
node 'C:\Users\casua\gradle-mcp\src\runner.ts' --nome fy-e4-sessione-unica --stima 12 --progetto $fyCheckout --attesa-max 600 -- -p $fyCheckout --no-daemon --no-watch-fs --max-workers=2 '-Dorg.gradle.jvmargs=-Xmx3g -XX:MaxMetaspaceSize=768m' '-Pkotlin.compiler.execution.strategy=in-process' --no-build-cache '-PsignDebugWithRelease=true' '-Pfluidify.coreAbis=arm64-v8a,armeabi-v7a' :app:assembleDebug :wear:assembleDebug
```

Le uscite sono `app/build/outputs/apk/debug/app-debug.apk` e `wear/build/outputs/apk/debug/wear-debug.apk`. Prima della sessione verificare pacchetto E4, firma uguale sui due APK e filtri Spotify assenti. Se sul dispositivo c’è già una copia E4 firmata con una chiave diversa, l’orchestratore decide come sostituire quella copia. L’app di uso quotidiano ha il proprio pacchetto.

## Sequenza

| Durata | Dove | Passi ed esito atteso |
|---|---|---|
| 10 min | S25 e orologio | Installare la coppia E4 accanto alle copie già presenti. Provare le tre scorciatoie E4. Aprire `spotify:`, `open.spotify.com` e `link.tospotify.com` da un’altra app e verificare che E4 sia assente dalle opzioni. Alessio accede a Spotify dalla copia E4 con un solo accesso in corso. Riavviare E4 e controllare che l’accesso resti. Se è disponibile un precedente APK E4 con la stessa firma, installare l’aggiornamento E4 e verificare accesso, coda e download già presenti. |
| 15 min | S25 | Con il lettore vuoto e senza preferenze nello Store, verificare Iris su telefono e widget. Aprire lo Store con «Account Pampa». Nello Store aggiornato alla R28, verificare che in «Aspetto» ci sia un solo pallino Iris e che sia selezionato con un indaco salvato prima dell’aggiornamento. Scegliere poi un altro accento e verificare che app e widget lo seguano. Riprodurre due brani con copertine diverse, cambiare brano con un menu aperto e poi svuotare il lettore. Verificare la precedenza della copertina e il ritorno al colore scelto nel widget e nell’app, con tema di sistema, chiaro, scuro e nero assoluto. |
| 10 min | Tab S9 | Alternare Home, Libreria e Cerca e controllare la posizione delle liste. Nella Libreria provare il cambio griglia/elenco con tocco e pressione lunga, il menu con testo grande e il pulsante nuova playlist quando disponibile. Provare pannello laterale del lettore, rotazione, ritorno dal bordo e ritorno di sistema da impostazioni annidate. Con navigazione a tre tasti, aprire un foglio e verificare il fondo fino al bordo. |
| 10 min | S25 o Tab S9 | Aprire «Segnala un problema» e scrivere una frase innocua. Provare la cattura dall’app, l’anteprima di ciò che entra e l’esclusione dello screenshot. Preparare lo ZIP anche offline e provarne sia il salvataggio in File sia l’apertura del foglio Condividi. Aprire lo ZIP salvato. Attivare e disattivare la diagnostica locale, aprire la pagina dei dati, controllare che consenta di cancellarli e che manchi un’azione di invio della diagnostica. Se la build include già una funzione del Laboratorio, verificarne visibilità, conferma e stato dopo riavvio. |
| 15 min | S25 | Con W1b aprire e suonare un artista con il solo accesso Spotify, prima di collegare la Web API personale. Controllare brani principali, «This Is», ascoltatori e fila Nuove uscite quando disponibile. Provare Segui e salvataggio album/playlist e ritrovare le spunte dopo la riapertura. Con Web API collegata creare una playlist di prova e verificarne la visibilità privata, poi rinominarla e verificarne lettura, aggiunta e rimozione via Aria se disponibile. Provare un brano con testo LRCLIB, Canvas, coda e passaggio con Connect. |
| 20 min | S25 e orologio | Con W1a mettere in pausa e passare più brani. La riproduzione deve ripartire dall’inizio del brano indicato. Sul primo brano, avanzare di qualche secondo e provare «Precedente», lo scorrimento verso destra sulla copertina e quello sul mini player. Tutti e tre riportano il brano all’inizio. Sul secondo brano gli stessi comandi tornano al primo. Provare una perdita di rete durante un caricamento e verificare il recupero. Se Spotify rifiuta un brano, verificare che compaia l’avviso. Scaricare un piccolo gruppo, controllare il conteggio della coda corrente, riprodurre offline e tornare online. Provare un file locale con gli effetti di Fluidify. Al polso verificare Iris col lettore vuoto e il colore della copertina nel lettore con un brano. Provare comandi da orologio, Tile, complicazione con copertina e progresso, passaggio al lettore autonomo, download e ascolto con cuffie, anche dopo aver riaperto le app. |
| 10 min | S25, AirPods e Android Auto | Verificare riaggancio AirPods, volume, modalità di ascolto e ripresa. Su Android Auto controllare libreria, ricerca W1b, comandi della sessione e ritorno al telefono. Sul telefono aprire Informazioni e verificare che lo stato del controllo aggiornamenti e il canale siano leggibili. |

Gli accessi li fa Alessio. Il collaudo di W1b copre soltanto i dati già visibili nella pagina artista. Per i casi W1 che dipendono da una risposta rara di Spotify, segnare NV se durante la sessione il caso non si presenta. Registrare su quale dispositivo è avvenuto un eventuale FAIL e come ripeterlo.
