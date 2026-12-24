#!/usr/bin/env bash
# Prova dell'aggiornamento dalla 2.0.1 su un emulatore del PC. Git Bash su Windows (va anche su Linux e Mac).
#   ./prova.sh fluidify-2.0.1.apk fluidify-3.0.0.apk [--seriale emulator-5554] [--casi normale,mille] [--giro calmo|chiuso] [--togli-app]
#   ./prova.sh fluidify-2.0.1.apk --solo-vecchia --casi normale      primo avvio di prova, senza la 3.0.0
# Solo emulatori, solo in modalità aereo, nessun account vero. Il resto è in LEGGIMI.md.
set -u
export MSYS_NO_PATHCONV=1 MSYS2_ARG_CONV_EXCL='*' LC_ALL=C

APP=dev.pampa.fluidify
SHA_201=209323e88ba9b48f0a5b74dd02857a240479879fdac3289b9a9c613e0d4659bf
QUI=$(cd "$(dirname "$0")" && pwd)
DATI=/data/data/$APP
SEGNO=/data/local/tmp/fluidify-prova-201     # lo script l'ha installata lui: può toglierla
VECCHIA= NUOVA= SERIALE= CASI=normale,elenco-sparito,mille,uscito GIRI="calmo chiuso" TOGLI=no SOLO=no
ATTESA=${ATTESA:-100}                          # secondi al massimo per una prima apertura
POSA=${POSA:-12}                               # secondi in cui si guarda lo schermo comunque

ferma() { printf '\nFERMO: %s\n' "$*" >&2; exit 2; }
while [ $# -gt 0 ]; do case $1 in
    --seriale) SERIALE=${2:?}; shift 2;;
    --casi) CASI=${2:?}; shift 2;;
    --giro) GIRI=${2:?}; shift 2;;
    --togli-app) TOGLI=si; shift;;
    --solo-vecchia) SOLO=si GIRI=calmo; shift;;
    -*) ferma "opzione sconosciuta: $1";;
    *) if [ -z "$VECCHIA" ]; then VECCHIA=$1; elif [ -z "$NUOVA" ]; then NUOVA=$1; else ferma "di troppo: $1"; fi; shift;;
esac; done
[ -f "$VECCHIA" ] && { [ $SOLO = si ] || [ -f "$NUOVA" ]; } || ferma "servono i due APK: ./prova.sh fluidify-2.0.1.apk fluidify-3.0.0.apk"
for g in $GIRI; do case $g in calmo|chiuso) ;; *) ferma "giro sconosciuto: $g";; esac; done
for c in ${CASI//,/ }; do [ -f "$QUI/dati/$c.tar" ] && [ -f "$QUI/attesi/$c.txt" ] || ferma "caso sconosciuto: $c"; done
[ "$(sha256sum < "$VECCHIA" | cut -c1-64)" = $SHA_201 ] || ferma "il primo APK non è la 2.0.1 pubblica (SHA-256 diverso)"

ADB=${ADB:-adb}
command -v "$ADB" >/dev/null 2>&1 || ADB="$(cygpath -u "${LOCALAPPDATA:-}" 2>/dev/null)/Android/Sdk/platform-tools/adb.exe"
command -v "$ADB" >/dev/null 2>&1 || ferma "non trovo adb: mettilo nel PATH o in ADB=..."
sul_pc() { if command -v cygpath >/dev/null 2>&1; then cygpath -w "$1"; else printf '%s' "$1"; fi; }
a() { "$ADB" -s "$SERIALE" "$@" </dev/null; }
t() { a shell "$1" 2>/dev/null | tr -d '\r'; }        # un comando sul telefono, senza i ritorni a capo di Windows

# ---------------------------------------------------------------- solo un emulatore, e quello giusto
"$ADB" start-server >/dev/null 2>&1 </dev/null
ELENCO=$("$ADB" devices </dev/null | tr -d '\r' | awk 'NR > 1 && NF >= 2 { print $1 }')
if [ -z "$SERIALE" ]; then
    n=$(printf '%s' "$ELENCO" | grep -c .)
    [ "$n" -eq 1 ] || ferma "dispositivi collegati: $n. Accendi un emulatore solo, o di' quale con --seriale emulator-…"
    SERIALE=$ELENCO
fi
[[ $SERIALE =~ ^emulator-[0-9]+$ ]] || ferma "«$SERIALE» non è un emulatore. Questo script non tocca telefoni veri"
printf '%s\n' "$ELENCO" | grep -qx "$SERIALE" || ferma "$SERIALE non è collegato"
[ "$(a get-state 2>/dev/null | tr -d '\r')" = device ] || ferma "$SERIALE non risponde"
[ "$(t 'getprop ro.kernel.qemu')" = 1 ] || [ "$(t 'getprop ro.boot.qemu')" = 1 ] || ferma "$SERIALE non dice di essere un emulatore (ro.kernel.qemu, ro.boot.qemu)"
case ,$(t 'getprop ro.product.cpu.abilist'), in *,arm64-v8a,*) ;; *) ferma "manca arm64-v8a: serve un'immagine Android 11 o più nuova che traduce le app ARM";; esac
[ "$(t 'getprop sys.boot_completed')" = 1 ] || ferma "l'emulatore si sta ancora accendendo"
SDK=$(t 'getprop ro.build.version.sdk')

a root >/dev/null 2>&1
for _ in 1 2 3 4 5 6 7 8 9 10; do [ "$(t 'id -u')" = 0 ] && break; sleep 1; done
[ "$(t 'id -u')" = 0 ] || ferma "adb root non va: serve un'immagine «Google APIs», non «Google Play»"
if [ -n "$(t "pm path $APP")" ] && ! t "ls $SEGNO" | grep -q . && [ $TOGLI = no ]; then
    ferma "Fluidify è già su $SERIALE e non l'ha messa questo script. Per toglierla coi suoi dati: --togli-app"
fi

# ---------------------------------------------------------------- senza rete, sempre
aereo() {
    t 'cmd connectivity airplane-mode enable' >/dev/null
    if [ "$(t 'settings get global airplane_mode_on')" != 1 ]; then
        t 'settings put global airplane_mode_on 1; am broadcast -a android.intent.action.AIRPLANE_MODE --ez state true' >/dev/null
    fi
    t 'svc wifi disable; svc data disable' >/dev/null
}
senza_rete() { # prima di ogni apertura: con la rete l'accesso inventato andrebbe a Spotify
    for _ in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15; do
        [ "$(t 'settings get global airplane_mode_on')" = 1 ] && t 'dumpsys connectivity' | grep -q '^ *Active default network: none' && return
        sleep 1
    done
    t "am force-stop $APP" >/dev/null
    ferma "la modalità aereo non è attiva davvero: non apro l'app"
}
aereo; senza_rete
t 'settings put global verifier_verify_adb_installs 0; settings put global window_animation_scale 0; settings put global transition_animation_scale 0; settings put global animator_duration_scale 0; input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; svc power stayon true' >/dev/null

# ---------------------------------------------------------------- i resoconti
ESITI="$QUI/esiti/$(date +%Y%m%d-%H%M%S)"; mkdir -p "$ESITI" || ferma "non scrivo in $ESITI"
TOT_NO=0 TOT_GUARDA=0
riga() { printf '  %-7s %s\n' "$1" "$2" | tee -a "$ESITI/riassunto.txt"; }
bene() { riga ok "$1"; }
male() { riga NO "$1"; TOT_NO=$((TOT_NO + 1)); }
guarda() { riga GUARDA "$1"; TOT_GUARDA=$((TOT_GUARDA + 1)); }
uguale() { if [ "$2" = "$3" ]; then bene "$1: $2"; else male "$1: $2, attesi $3"; fi; }  # cosa, trovato, atteso
att() { sed -n "s/^$1=//p" "$QUI/attesi/$CASO.txt"; }

quanti() { t "find $DATI/files/downloads/$1 -type f 2>/dev/null | wc -l" | tr -d ' '; }
impronta() { t "cd $DATI/files/downloads && find audio meta -type f | sort | xargs md5sum | md5sum" | cut -c1-32; }
conta() { grep -ao -- "$1" "$2" 2>/dev/null | wc -l | tr -d ' '; }
prendi() { t "cat $DATI/$1 2>/dev/null" > "$2"; }
uscite_male() { t "dumpsys activity exit-info $APP" | grep -cE ' reason=(4|5|6) | reason=1 .*status=10'; }
apri() { t "am start -W -n $APP/dev.lelonio.square.ui.MainActivity" | sed -n 's/^TotalTime: //p'; }
chiudi() { t "am force-stop $APP" >/dev/null; }

installa() { # apk, descrizione, opzioni
    local esce; esce=$(a install $3 "$(sul_pc "$1")" 2>&1 | tr -d '\r')
    case $esce in *Success*) ;; *) ferma "$2 non si installa: $(printf '%s' "$esce" | tail -1)";; esac
}
versione() { t "dumpsys package $APP" | sed -n 's/.*versionCode=\([0-9]*\).*/\1/p' | head -1; }

metti_dati() {
    local uid etichetta storti
    t "am force-stop $APP" >/dev/null
    a push "$(sul_pc "$QUI/dati/$CASO.tar")" /data/local/tmp/prova-201.tar >/dev/null 2>&1 || ferma "non copio i dati"
    uid=$(t "stat -c %u $DATI"); etichetta=$(t "ls -dZ $DATI" | awk '{ print $1 }')
    [[ $uid =~ ^10[0-9]{3}$ ]] || ferma "proprietario strano per $DATI: «$uid»"
    case $etichetta in u:object_r:*app_data_file:*) ;; *) ferma "contesto SELinux strano per $DATI: «$etichetta»";; esac
    t "cd $DATI && rm -rf files shared_prefs && tar -xf /data/local/tmp/prova-201.tar && chown -R $uid:$uid files shared_prefs \
       && find files shared_prefs -type d -exec chmod 700 {} + && find files shared_prefs -type f -exec chmod 600 {} + \
       && chmod 771 files shared_prefs && chmod 660 shared_prefs/*.xml && chcon -R $etichetta files shared_prefs && echo fatto; rm -f /data/local/tmp/prova-201.tar" \
       | grep -qx fatto || ferma "non sistemo i dati in $DATI"
    storti=$(t "cd $DATI && find files shared_prefs -exec stat -c '%u:%g' {} + | grep -vcx $uid:$uid; find files shared_prefs -exec ls -dZ {} + | grep -vcF '$etichetta '" | awk '{ s += $1 } END { print s + 0 }')
    [ "$storti" = 0 ] || ferma "$storti file con proprietario o contesto sbagliati"
}

# Apre e guarda: lo schermo in un filmato e nei testi, il registro, finché l'app ha finito. $1 = nome, $2 = riga attesa nel registro, $3 = file atteso
osserva() {
    local inizio ora ms visto=no; senza_rete
    t 'logcat -b all -c; rm -f /sdcard/prova-201.mp4' >/dev/null
    a shell "screenrecord --bit-rate 3000000 --time-limit 170 /sdcard/prova-201.mp4" >/dev/null 2>&1 &
    local film=$!
    ms=$(apri); inizio=$(date +%s); : > "$QUADERNO/$1-schermo.txt"
    while :; do
        t 'uiautomator dump /sdcard/prova-201.xml >/dev/null 2>&1 && cat /sdcard/prova-201.xml; rm -f /sdcard/prova-201.xml' | tr '<' '\n' >> "$QUADERNO/$1-schermo.txt"
        ora=$(($(date +%s) - inizio))
        if [ $visto = no ]; then
            { [ -z "$2" ] || t 'logcat -d -s SquareUi:*' | grep -q "$2"; } && { [ -z "$3" ] || t "ls $DATI/$3" | grep -q .; } && visto=$ora
        fi
        [ $visto != no ] && [ $ora -ge $((visto + POSA)) ] && break
        [ $ora -ge "$ATTESA" ] && break
        sleep 0.3
    done
    a exec-out screencap -p > "$QUADERNO/$1.png" 2>/dev/null
    t 'pkill -INT screenrecord' >/dev/null; wait $film 2>/dev/null; sleep 1
    a pull /sdcard/prova-201.mp4 "$(sul_pc "$QUADERNO/$1.mp4")" >/dev/null 2>&1; t 'rm -f /sdcard/prova-201.mp4' >/dev/null
    t 'logcat -d' > "$QUADERNO/$1-registro.txt"; t 'logcat -b crash -d' > "$QUADERNO/$1-crash.txt"
    PRONTA=$visto; TEMPO=${ms:-?}
    senza_rete
}
nel_registro() { sed -n 's/.*offline library: \([0-9]*\) downloaded.*/\1/p' "$QUADERNO/$1-registro.txt" | tail -1; }
cadute() { # $1 = apertura, $2 = uscite male prima
    local c n; c=$(cat "$QUADERNO/$1-crash.txt" "$QUADERNO/$1-registro.txt" | grep -cE "Process: $APP|>>> $APP|ANR in $APP|Fatal signal.*fluidify"); n=$(uscite_male)
    if [ "$c" = 0 ] && [ "$n" = "$2" ]; then bene "$1: nessun crash e nessun blocco"; else male "$1: crash o blocco (registro $c, uscite male $((n - $2))): vedi $1-crash.txt"; fi
}
RITROVATI='Ho ritrovato [0-9]* bran\|[0-9]* downloaded songs\? \(are\|is\) back'
DOMANDA='Di chi sono questi download\|A chi appartengono questi download\|Whose downloads are these\|Who do these downloads'
sullo_schermo() { # $1 = apertura, $2 = brani ritrovati attesi (0: la frase non deve esserci)
    local f="$QUADERNO/$1-schermo.txt" letto; letto=$(conta 'node ' "$f")
    if [ "$letto" = 0 ]; then guarda "$1: lo schermo non si legge da qui. Guarda $1.mp4: nessuna domanda sui download$([ "$2" = 0 ] || echo ", e una volta «Ho ritrovato $2 brani scaricati»")"; return; fi
    if grep -q "$DOMANDA" "$f"; then male "$1: è comparsa la domanda sui download"; else bene "$1: nessuna domanda sui download"; fi
    if [ "$2" = 0 ]; then
        if grep -q "$RITROVATI" "$f"; then male "$1: «Ho ritrovato…» non doveva comparire"; else bene "$1: niente «Ho ritrovato…»"; fi
    elif grep -q "Ho ritrovato $2 brani scaricati" "$f"; then bene "$1: «Ho ritrovato $2 brani scaricati»"
    else guarda "$1: «Ho ritrovato $2 brani scaricati» non colta (dura pochi secondi): cercala in $1.mp4"; fi
}
file_intatti() { # $1 = quando, $2 = copertine attese
    uguale "$1: file audio" "$(quanti audio)" "$BRANI"; uguale "$1: schede" "$(quanti meta)" "$BRANI"; uguale "$1: copertine" "$(quanti extras/art)" "$2"
    if [ "$(impronta)" = "$IMPRONTA" ]; then bene "$1: audio e schede identici, byte per byte"; else male "$1: audio o schede cambiati"; fi
}
elenco_nuovo() { # quello che la 3.0.0 ha scritto
    local f="$QUADERNO/$1-elenco.json" chi genere uri n nome; prendi files/downloads/account-index-v1.json "$f"
    [ -s "$f" ] || { male "$1: la nuova non ha scritto il suo elenco"; return; }
    uguale "$1: brani nell'elenco" "$(sed 's/.*"assets":{//; s/"legacy":{.*//' "$f" | grep -ao '"trackId"' | wc -l | tr -d ' ')" "$BRANI"
    while IFS='=' read -r genere uri n nome; do
        [ "$genere" = lista ] && uguale "$1: «$nome»" "$(grep -o "\"$uri\":\[\"spotify:track[^]]*" "$f" | head -1 | grep -o 'spotify:track:' | wc -l | tr -d ' ')" "$n"
    done < "$QUI/attesi/$CASO.txt"
    prendi no_backup/spotify-who-was-there "$QUADERNO/$1-chi.txt"; chi=$(att account)
    prendi shared_prefs/square_downloads.xml "$QUADERNO/$1-consenso.xml"
    if [ -n "$chi" ]; then
        if grep -q "\"legacyAssignedTo\":\"$chi\"" "$f" && [ "$(cat "$QUADERNO/$1-chi.txt")" = "$chi" ]; then bene "$1: i download sono dell'account che c'era"; else male "$1: i download non sono dell'account che c'era"; fi
        if grep -q "liked_songs:v2:$chi\" value=\"true\"" "$QUADERNO/$1-consenso.xml"; then bene "$1: consenso dei Brani che ti piacciono ancora acceso"; else male "$1: consenso dei Brani che ti piacciono perso"; fi
        prendi shared_prefs/square_search_history.xml "$QUADERNO/$1-ricerche.xml"
        uguale "$1: ricerche recenti" "$(grep -a "entries:v3:$chi" "$QUADERNO/$1-ricerche.xml" | grep -ao '&quot;durationMs&quot;' | wc -l | tr -d ' ')" 5
    else
        if grep -q '"leftByNobody":true' "$f" && [ ! -s "$QUADERNO/$1-chi.txt" ]; then bene "$1: messi da parte, di nessuno"; else male "$1: non risultano lasciati da nessuno"; fi
    fi
    if grep -q '"found":' "$f"; then guarda "$1: la frase «Ho ritrovato…» è ancora da dire"; fi
    if grep -q '"strays":' "$f"; then male "$1: ci sono «Vecchi download non riconosciuti»"; fi
}

# Solo per il primo avvio: il motore Rust della 2.0.1 regge sotto la traduzione ARM? E suona quello che è sul disco?
motore() {
    local f="$QUADERNO/2.0.1-registro.txt" suona=no
    if grep -qE 'dlopen failed|UnsatisfiedLinkError' "$f"; then male "motore Rust: la libreria non si carica (vedi 2.0.1-da-leggere.txt)"; fi
    if grep -q 'player ready; connecting in the background' "$f"; then bene "motore Rust: partito, con l'accesso finto"; else male "motore Rust: nel registro non c'è «player ready»"; fi
    if grep -q 'playing what is on the phone' "$f"; then bene "motore Rust: ha capito di essere senza rete"; else guarda "motore Rust: non ha detto di essere senza rete"; fi
    senza_rete; t 'input keyevent KEYCODE_MEDIA_PLAY' >/dev/null
    for _ in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15; do t 'logcat -d' | grep -q 'loaded in .* from a download' && { suona=si; break; }; sleep 1; done
    if [ $suona = si ]; then sleep 5; bene "motore Rust: ha aperto un brano scaricato. Si deve sentire un bip a note"
    else guarda "nessun brano partito da solo: premi Play a mano e guarda se suona"; fi
    a exec-out screencap -p > "$QUADERNO/2.0.1-suona.png" 2>/dev/null
    t 'logcat -d' > "$f"; t 'logcat -b crash -d' > "$QUADERNO/2.0.1-crash.txt"
    grep -E 'squarecore|PlaybackService|SquareUi|AndroidRuntime|DEBUG|libc |linker|berberis|ndk_translation|dlopen|UnsatisfiedLink' "$f" > "$QUADERNO/2.0.1-da-leggere.txt"
    cadute 2.0.1 0
}

# ---------------------------------------------------------------- un caso, un giro
prova() {
    CASO=$1 GIRO=$2; QUADERNO="$ESITI/$CASO-$GIRO"; mkdir -p "$QUADERNO"
    BRANI=$(att brani); local riga_log='' male_prima male_2 v s i
    [ "$(att dentro)" = si ] && riga_log='offline library: '
    printf '\n== %s, giro %s\n' "$CASO" "$GIRO" | tee -a "$ESITI/riassunto.txt"

    aereo; senza_rete
    [ -n "$(t "pm path $APP")" ] && a uninstall $APP >/dev/null 2>&1
    t "touch $SEGNO" >/dev/null
    installa "$VECCHIA" "la 2.0.1" ""
    uguale "versione vecchia" "$(versione)" 24
    [ "$SDK" -ge 33 ] && t "pm grant $APP android.permission.POST_NOTIFICATIONS; cmd locale set-app-locales $APP --user 0 --locales it" >/dev/null
    metti_dati; IMPRONTA=$(impronta)
    file_intatti "dati messi" "$(att copertine)"

    # La 2.0.1 li deve vedere, se no la prova dopo non dice niente. La riga del registro conta le liste in Libreria.
    if [ "$(att mostrate_201)" != 0 ]; then osserva 2.0.1 "$riga_log" ''
        uguale "2.0.1: liste in Libreria" "$(nel_registro 2.0.1)" "$(att mostrate_201)"
    else osserva 2.0.1 '' files/downloads
        if [ -z "$(nel_registro 2.0.1)" ]; then bene "2.0.1: nessuna lista, com'è giusto qui"; else male "2.0.1: mostra liste che non dovrebbe avere"; fi
    fi
    if [ $SOLO = si ]; then motore; elif [ "$(uscite_male)" != 0 ]; then guarda "la 2.0.1 stessa è caduta su questo emulatore: vedi 2.0.1-crash.txt"; fi
    chiudi; sleep 1; prendi files/downloads/index.json "$QUADERNO/2.0.1-elenco.json"
    if [ "$CASO" = elenco-sparito ]; then
        if [ -s "$QUADERNO/2.0.1-elenco.json" ]; then guarda "la 2.0.1 ha riscritto index.json: lo tolgo di nuovo"; t "rm -f $DATI/files/downloads/index.json" >/dev/null; fi
    else uguale "2.0.1: brani che riconosce sul disco" "$(conta '"trackId"' "$QUADERNO/2.0.1-elenco.json")" "$BRANI"; fi
    local copertine; copertine=$(quanti extras/art)
    [ "$copertine" = "$(att copertine_dopo_201)" ] || guarda "la 2.0.1 ha lasciato $copertine copertine, di solito $(att copertine_dopo_201)"
    file_intatti "prima dell'aggiornamento" "$copertine"
    [ $SOLO = si ] && return

    installa "$NUOVA" "la nuova sopra la 2.0.1" -r; v=$(versione)
    if [ "$v" = 40 ]; then bene "aggiornata sopra: versione 40"; elif [ "${v:-0}" -gt 24 ]; then guarda "aggiornata sopra, ma la versione è $v e non 40"; else male "la versione è rimasta $v"; fi
    file_intatti "dopo l'installazione" "$copertine"
    male_prima=$(uscite_male)

    if [ "$GIRO" = chiuso ]; then # l'app chiusa a forza nei primi secondi, e una volta appena comincia a scrivere il suo elenco
        for s in 0.3 elenco 1 2.5; do
            senza_rete
            if [ $s = elenco ]; then i="i=0; while ! ls $DATI/files/downloads/ | grep -q account-index && [ \$i -lt 600 ]; do sleep 0.05; i=\$((i+1)); done"
            else i="sleep $s"; fi
            t "am start -n $APP/dev.lelonio.square.ui.MainActivity >/dev/null; n=0; while ! pidof $APP >/dev/null && [ \$n -lt 200 ]; do sleep 0.05; n=\$((n+1)); done; $i; kill -9 \$(pidof $APP); am force-stop $APP" >/dev/null
            if [ "$(quanti audio) $(quanti meta) $(impronta)" = "$BRANI $BRANI $IMPRONTA" ]; then bene "chiusa a forza ($s): nessun file perso"; else male "chiusa a forza ($s): audio $(quanti audio), schede $(quanti meta), attesi $BRANI"; fi
        done
        male_prima=$(uscite_male)
    fi

    osserva prima "$riga_log" files/downloads/account-index-v1.json
    if [ "$PRONTA" = no ]; then male "prima apertura: non pronta in $ATTESA secondi"; else bene "prima apertura: schermata in $TEMPO ms, dati pronti entro $PRONTA s"; fi
    [ "$(att dentro)" = si ] && uguale "prima: liste in Libreria" "$(nel_registro prima)" "$(att mostrate_nuova)"
    [ "$(att dentro)" = no ] && { if grep -q 'Accedi' "$QUADERNO/prima-schermo.txt"; then bene "prima: c'è la pagina d'accesso"; else guarda "prima: in prima.png deve esserci la pagina d'accesso"; fi; }
    if [ "$GIRO" = calmo ]; then sullo_schermo prima "$(att ritrovati)"
    elif [ "$(att ritrovati)" = 0 ]; then sullo_schermo prima 0
    elif grep -q "$DOMANDA" "$QUADERNO/prima-schermo.txt"; then male "prima: è comparsa la domanda sui download"; else bene "prima: nessuna domanda (la frase può essere già passata in un'apertura chiusa)"; fi
    cadute prima "$male_prima"; elenco_nuovo prima; chiudi; sleep 1
    file_intatti "dopo la prima apertura" "$copertine"

    male_2=$(uscite_male); osserva seconda "$riga_log" files/downloads/account-index-v1.json
    [ "$(att dentro)" = si ] && uguale "seconda: liste in Libreria" "$(nel_registro seconda)" "$(att mostrate_nuova)"
    sullo_schermo seconda 0; cadute seconda "$male_2"; elenco_nuovo seconda; chiudi
    file_intatti "dopo la seconda apertura" "$copertine"
}

PAGINE=$(t 'getconf PAGE_SIZE')
printf 'Emulatore %s, Android SDK %s, pagine da %s byte, modalità aereo attiva\n' "$SERIALE" "$SDK" "${PAGINE:-?}" | tee "$ESITI/riassunto.txt"
[ "$PAGINE" = 16384 ] && guarda "immagine con pagine da 16 KB: la 2.0.1 può non partire per questo. Meglio un'immagine normale"
for c in ${CASI//,/ }; do for g in $GIRI; do prova "$c" "$g"; done; done
printf '\nFINITO: %s NO, %s da guardare. Tutto in %s\n' "$TOT_NO" "$TOT_GUARDA" "$ESITI" | tee -a "$ESITI/riassunto.txt"
echo "L'emulatore resta in modalità aereo, con l'app dell'ultimo caso."
[ "$TOT_NO" = 0 ]
