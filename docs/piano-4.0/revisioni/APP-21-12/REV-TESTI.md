# REV-TESTI: revisione indipendente dei testi

Ramo `origin/t3/fluidify-testi-21-12` fino a `281d7521`, contro la base comune `132f555b`. Ho lavorato in sola lettura, senza Gradle né dispositivi. Le unioni con gli altri rami le ho simulate in una copia temporanea fuori dal progetto.

## Giudizio: pronto con ritocchi

Il gergo è sparito quasi ovunque e le otto lingue sono complete. Prima di unire servono quattro cose:

1. **Dopo l'unione con il ramo AirPods il telefono non compila**: manca `airpods_feature_retry` (sezione 3).
2. **Due prove cadono** dopo l'unione con i rami orologio e riproduzione, per due frasi rimaste senza uso (sezione 3).
3. **Quattro frasi dell'orologio sono diventate false, o più false di prima** (O-1 … O-4).
4. **Cinque frasi dicono che serve la chiave personale dove non serve, o danno la colpa alla chiave** (T-1 … T-5). È l'errore di F-1, riscritto ma non corretto.

`remove_all_downloads_confirm` è falsa finché non arriva la correzione F-3 (`t3/fluidify-coerenza-21-12`, che su origin non c'è ancora). L'autore lo dice: i due rami vanno pubblicati insieme.

Percorsi abbreviati: `ui/…`, `data/…` = `app/src/main/java/dev/lelonio/square/…`; `wear/…` = `wear/src/main/java/dev/pampa/fluidify/wear/…`.

---

## 1. Errori: frasi non vere

### Orologio

**O-1 · `couldnt_load` · grave · certo · otto lingue**
- Com'è: «Telefono non raggiungibile».
- Perché è sbagliata: compare per **qualsiasi** errore di Cerca, Coda, Uscita audio, Home e Libreria. Se il telefono è accanto ma senza rete, è lui a rispondere con un errore (`WearRpcHandler.kt:78-82`). L'orologio scrive lo stesso che non è raggiungibile (`wear/ui/browse/LibraryContent.kt:85`, `SearchScreen.kt:56`, `QueueScreen.kt:50`, `OutputScreen.kt:66`).
- Testo pronto: EN `Couldn’t load` · IT `Caricamento non riuscito` · DE `Laden fehlgeschlagen` · ES `No se pudo cargar` · FR `Chargement impossible` · HI `लोड नहीं हो सका` · PT `Não foi possível carregar` · TR `Yüklenemedi`

**O-2 · `phone_no_answer` · media · certo · otto lingue**
- Com'è: «Telefono non raggiungibile».
- Perché: lo stato `NO_ANSWER` vuol dire il contrario. Il telefono è vicino, il messaggio è partito e Fluidify non ha risposto (`wear/link/PhoneLink.kt:76-77, 248-251`).
- Testo pronto: lo stesso di `error_phone_unavailable`, già in otto lingue: EN `Open Fluidify on your phone` · IT `Apri Fluidify sul telefono`

**O-3 · `key_refused_account` · grave · certo · otto lingue**
- Com'è: «Spotify blocca questo account. Prova un altro Premium.»
- Perché: sembra che l'account sia stato bloccato. Si è perso il limite importante: l'account non suona **in app come Fluidify**, altrove sì. Il telefono lo dice bene (`playback_refused_account`).
- **Inoltre non ci sta**: a 192 dp fa 4 righe in italiano, tedesco, francese e turco, e il messaggio ne mostra 3.
- Testo pronto (3 righe misurate, hindi escluso): EN `This account can’t play here. Try another Premium.` · IT `Questo account qui non funziona. Prova un altro Premium.` · DE `Dieses Konto geht hier nicht. Nimm ein anderes Premium.` · ES `Esta cuenta no suena aquí. Prueba otra Premium.` · FR `Ce compte ne marche pas ici. Essayez-en un autre.` · HI `यह खाता यहाँ नहीं चलता। दूसरा Premium खाता आज़माएँ।` · PT `Esta conta não funciona aqui. Tente outra Premium.` · TR `Bu hesap burada çalışmıyor. Başka Premium dene.`

**O-4 · `now_bar_auto` · media · certo · IT, DE, ES, FR**
- Com'è: «Se manca la musica del telefono».
- Perché: si capisce «quando il telefono non suona». Succede l'opposto: Fluidify compare solo quando il telefono suona e l'orologio non lo mostra già (`NowBarPolicy.kt`, funzione `entry`). EN, HI, PT e TR sono giuste.
- Testo pronto: IT `Se la musica non compare già` · DE `Wenn die Musik sonst nicht erscheint` · ES `Si la música no aparece ya` · FR `Si la musique n’apparaît pas déjà`

**O-5 · `signature_mismatch` · bassa · probabile · otto lingue**
- Com'è: «Reinstalla Fluidify dal telefono».
- Perché: con firme diverse Android rifiuta di installare sopra, quindi prima va tolta. Nella versione pubblicata, poi, il modulo «Installa sull'orologio» si apre solo senza un orologio collegato (`ui/settings/WatchSettings.kt:155`).
- Testo pronto: EN `Uninstall and reinstall Fluidify` · IT `Disinstalla e reinstalla Fluidify` · DE `Fluidify deinstallieren, neu installieren` · ES `Desinstala y reinstala Fluidify` · FR `Désinstallez et réinstallez Fluidify` · HI `Fluidify हटाकर दोबारा इंस्टॉल करें` · PT `Desinstale e reinstale o Fluidify` · TR `Fluidify’ı kaldırıp yeniden yükle`

**O-6 · `key_refused` in tedesco · bassa · certo**: quattro righe a 192 dp. Testo pronto: `Spotify blockiert Songs. Versuch es gleich nochmal.`

### Telefono

**T-1 · `add_failed_permission` · media · certo · otto lingue**
- Com'è: «La tua chiave non può fare questa modifica. Ricollegala in Impostazioni → Account.»
- Perché: esce aggiungendo un album o una playlist intera a una playlist che non puoi modificare (`SquareApplication.kt:396-399`). Quella scrittura passa dalla sessione dell'app, non dalla chiave (`:383`). Può uscire anche a chi una chiave non l'ha mai creata.
- Rimedio: in quel punto usare sempre `add_failed`, già in otto lingue e vera: «Non è stato possibile aggiungere a %1$s. Se la playlist non è tua, non puoi modificarla.»

**T-2 · `needs_your_app` · media · certo dal codice, da vedere sul telefono · otto lingue**
- Com'è: «Per vedere tutti i dispositivi aggiungi la chiave personale in Impostazioni → Account.»
- Perché: l'elenco arriva già senza chiave; il codice dice delle due fonti «it is the same list» (`ui/MainViewModel.kt:496-501, 540-552`). L'avviso esce in rosso anche sopra un elenco già pieno (`ui/player/DevicePicker.kt:105-109`). Era la proposta di F-17: va corretta anche lì.
- Rimedio: nessun avviso se l'elenco non è vuoto. Se è vuoto: EN `No devices yet. Open Spotify on the other device, then refresh.` · IT `Ancora nessun dispositivo. Apri Spotify sull’altro dispositivo e aggiorna.` · DE `Noch keine Geräte. Öffne Spotify auf dem anderen Gerät und aktualisiere.` · ES `Aún no hay dispositivos. Abre Spotify en el otro dispositivo y actualiza.` · FR `Aucun appareil pour l’instant. Ouvrez Spotify sur l’autre appareil, puis actualisez.` · HI `अभी कोई डिवाइस नहीं। दूसरे डिवाइस पर Spotify खोलें, फिर रीफ़्रेश करें।` · PT `Nenhum dispositivo ainda. Abra o Spotify no outro dispositivo e atualize.` · TR `Henüz cihaz yok. Diğer cihazda Spotify’ı aç, sonra yenile.`

**T-3 · `wf_i10_artist_requirement` · media · certo · otto lingue**
- Com'è: «Questa pagina artista richiede la chiave personale…»
- Perché: le pagine artista si aprono senza chiave. La frase esce quando la prima lettura fallisce, per esempio per la rete (`ui/MainViewModel.kt:3986-3996`, `backend/SpotifyBackend.kt:236-238`). Manda a creare una chiave chi doveva solo riprovare.
- Testo pronto: EN `Couldn’t open this artist. Try again.` · IT `Impossibile aprire questo artista. Riprova.` · DE `Dieser Künstler konnte nicht geöffnet werden. Versuche es erneut.` · ES `No se ha podido abrir este artista. Inténtalo de nuevo.` · FR `Impossible d’ouvrir cet artiste. Réessayez.` · HI `यह कलाकार नहीं खुल सका। फिर कोशिश करें।` · PT `Não foi possível abrir este artista. Tente novamente.` · TR `Bu sanatçı açılamadı. Tekrar dene.`

**T-4 · `wf_i10_home_setup`, col suo tasto `wf_i10_setup` · bassa, caso raro · certo · otto lingue**
- Com'è: «Aggiungi la chiave personale per vedere queste proposte.»
- Perché: esce solo se manca **anche** l'accesso a Spotify (`ui/MainViewModel.kt:255-261`). Basta accedere.
- Testo pronto: EN `Sign in to Spotify to see these suggestions.` · IT `Accedi a Spotify per vedere queste proposte.` · DE `Melde dich bei Spotify an, um diese Vorschläge zu sehen.` · ES `Inicia sesión en Spotify para ver estas sugerencias.` · FR `Connectez-vous à Spotify pour voir ces suggestions.` · HI `ये सुझाव देखने के लिए Spotify में साइन इन करें।` · PT `Entre no Spotify para ver estas sugestões.` · TR `Bu önerileri görmek için Spotify’da oturum aç.`
- Il tasto deve portare all'accesso (`log_in_with_spotify`).

**T-5 · `add_friend_unsupported` · bassa · certo · otto lingue**
- Com'è: «Aggiungi la chiave personale per seguire qualcuno.»
- Perché: per seguire la chiave non serve (`ui/MainViewModel.kt:1590-1593`). Lo stato che la mostra non viene mai impostato, quindi nessuno può leggerla.
- Rimedio: toglierla in tutte le lingue, col ramo in `FriendsPanel.kt:166` e la voce dell'enum.

**T-6 · `history_import_error` · bassa · certo · otto lingue**
- Com'è: «Importazione non riuscita. Controlla la chiave personale in Account e riprova.»
- Perché: esce anche senza rete (`data/SpotifyHistoryImport.kt`) e fa controllare una chiave giusta.
- Testo pronto: EN `Import failed. Check your connection and your personal key, then try again.` · IT `Importazione non riuscita. Controlla la rete e la chiave personale, poi riprova.` · DE `Import fehlgeschlagen. Prüfe Verbindung und persönlichen Schlüssel und versuche es erneut.` · ES `La importación ha fallado. Revisa la conexión y tu clave personal e inténtalo de nuevo.` · FR `Échec de l’importation. Vérifiez la connexion et votre clé personnelle, puis réessayez.` · HI `आयात विफल रहा। कनेक्शन और अपनी निजी कुंजी जाँचें, फिर कोशिश करें।` · PT `A importação falhou. Verifique a conexão e sua chave pessoal e tente novamente.` · TR `İçe aktarma başarısız. Bağlantıyı ve kişisel anahtarını kontrol edip tekrar dene.`

**T-7 · frasi vere solo con altri rami**
- `remove_all_downloads_confirm` aspetta F-3.
- `airpods_desc_ear_detection` aspetta il ramo AirPods.
- `airpods_reason_automations_off`, sotto l'interruttore principale delle automazioni, dice ancora di accendere sé stesso (`AirPodsControlPieces.kt:149-150`, F-25 e G3-47).

### Troppo corte o poco chiare

| risorsa | com'è | perché | testo pronto |
|---|---|---|---|
| `airpods_ui_stop`, `airpods_ui_resume` | «Ferma AirPods», «Riprendi AirPods»; FR `Reprendre les AirPods` | «Riprendi» vuol dire «riprenditele». Si fermano i **controlli**, l'audio continua (`AirPodsSetupPages.kt:67-70`) | EN `Stop AirPods controls` / `Resume AirPods controls` · IT `Ferma i controlli AirPods` / `Riprendi i controlli AirPods` · FR `Arrêter les commandes AirPods` / `Réactiver les commandes AirPods` |
| `airpods_feature_stopped` | IT «Fermato», PT `Parado` | è lo stato delle AirPods, accanto a «Collegate» (`AirPodsPresentation.kt:71`) | EN `Controls stopped` · IT `Controlli fermi` · PT `Controles parados` |
| `playlist_edit_check_before_retry` | «Controlla prima di riprovare.» | non dice che cosa controllare | EN `Spotify didn’t confirm. Look in your Library before trying again.` · IT `Spotify non ha confermato. Guarda in Libreria prima di riprovare.` · DE `Spotify hat nicht bestätigt. Sieh in deiner Bibliothek nach, bevor du es erneut versuchst.` · ES `Spotify no lo ha confirmado. Mira en tu biblioteca antes de volver a intentarlo.` · FR `Spotify n’a pas confirmé. Regardez dans votre bibliothèque avant de réessayer.` · HI `Spotify ने पुष्टि नहीं की। फिर कोशिश करने से पहले लाइब्रेरी में देखें।` · PT `O Spotify não confirmou. Veja na sua biblioteca antes de tentar novamente.` · TR `Spotify onaylamadı. Tekrar denemeden önce kitaplığına bak.` |

---

## 2. Errori: stessa cosa con nomi diversi

| dove | che cosa resta | rimedio |
|---|---|---|
| `soloist_activity_pairing` (`ui/soloist/SoloistActivities.kt:77`) | «In attesa di Spotify», mentre la guida dice «In attesa di un altro dispositivo». G3-23 chiedeva una frase sola | usare `salto_soloist_waiting_pc`, già in otto lingue, e togliere l'altra |
| `watch_install_steps` e `watch_install_address` | nella stessa pagina la stessa voce è «Associa nuovo dispositivo» e «Accoppia nuovo dispositivo»; anche in ES, FR, HI, TR | una sola, uguale alla scritta vera dell'orologio, **da leggere sul dispositivo**. Per ora IT `Accoppia nuovo dispositivo` |
| `wf_i09_clear`, `wf_i09_close` contro `wf_i14_clear`, `wf_i14_close_search` | «Cancella ricerca» e «Svuota la ricerca»; «Chiudi ricerca» e «Chiudi la ricerca» | IT `Svuota la ricerca`, `Chiudi la ricerca` |
| regola «Collega» | restano «Connessione automatica», «Riconnessione · comandi sospesi», «Connessione…» | IT `Collegamento automatico`, `Ricollegamento · comandi sospesi`, `Collegamento…` |
| inglese, «song» | «track» resta in 10 frasi: `canvas_note`, `download_artist_confirm`, `playlist_search_loaded_count`, `playlist_search_loading_scope`, `search_downloads_empty`, `search_downloads_network_fallback`, `spotify_links_note`, `watch_downloads_summary`, `wf_i06_queue_failed`, `wf_i06_queue_source_mismatch` | `song` / `songs` |
| portoghese, Ripeti | telefono `Esta faixa`, `Todas as faixas`; orologio `Esta música`, `Todas as músicas` | telefono come l'orologio |
| hindi, orologio | `like` e `unlike` usano `पसंदीदा गानों`; conferma e telefono `पसंद किए गए गानों` | `पसंद किए गए गानों में जोड़ें`, `पसंद किए गए गानों से हटाएँ` |
| turco, orologio | `cellular_question_body` manda a `Daha Fazla`, ma la pagina si chiama `Diğer` | `… Diğer’den değiştirebilirsin.` |
| `listening_stats_entry`, sei lingue | conservano la coda «· lokaler Verlauf», «· historial local»…, assente in inglese e italiano | DE `Dein Musikmonat` · ES `Tu mes en música` · FR `Votre mois en musique` · HI `संगीत में आपका महीना` · PT `Seu mês em música` · TR `Müzikle geçen ayın` |

---

## 3. Frasi tolte e altri rami

Ho simulato l'unione di `281d7521` con ogni ramo, uno alla volta.

**Non compila:**

| risorsa tolta | ramo | dove |
|---|---|---|
| `airpods_feature_retry` | `t3/fluidify-airpods-21-12` | `ui/airpods/AirPodsMainPage.kt:70`, `ui/airpods/AirPodsSetupPages.kt:45`, `AirPodsRevisionPageTest.kt:64, 69` |

L'unione riesce senza conflitti, quindi l'errore si vede solo compilando. Il rimedio più pulito è usare lì `R.string.retry`, che dice la stessa cosa in otto lingue.

**Trovate da `git grep`, ma a posto dopo l'unione:** `airpods_stem_no_command`, `listening_stats_loaded`, `listening_stats_page_title`, `listening_stats_period`, `listening_stats_range`. Nei tre rami stanno solo in righe vecchie, che l'unione sostituisce.

**Frasi che restano senza uso e fanno cadere la prova:**

| ramo | frase | prova |
|---|---|---|
| `t3/fluidify-orologio-21-12` | `wf_i15_headphones` | `WearStringsTest` |
| `t3/fluidify-riproduzione-21-12` | `wf_i06_queue_source_mismatch` | `AppStringsTest` |

Vanno tolte in tutte le lingue al momento dell'unione.

**Altro da sistemare nell'unione:**
- **Orologio:** c'è un conflitto vero in `MoreScreen.kt`, e `orologio_repeat_all` è il doppione di `repeat_all`.
- **Orologio:** «Cancellare dall'orologio?» e «Cancella» vanno contro la regola nuova. Diventano «Eliminare dall'orologio?» e «Elimina».
- **Riproduzione:** `rete_coda_file_davanti` e `rete_coda_spotify_davanti` dicono «file del telefono» anche sul tablet. Diventa «file del dispositivo».

Nel codice, nel manifest, negli XML dei widget e dei riquadri e in `soloist` non serve più nessuna frase tolta. Non ho trovato nomi costruiti a pezzi.

---

## 4. Le altre sei lingue

### Tono sbagliato

**Francese** (danno del «tu» invece del «vous»):

| risorsa | testo pronto |
|---|---|
| `spotify_login_browser_hint` | `Dans le navigateur, choisissez la connexion par e-mail plutôt que « Continuer dans l’application ».` |
| `spotify_login_no_browser` | `Installez ou activez un navigateur pour vous connecter à Spotify.` |
| `spotify_login_port_busy` | `Le port de connexion est occupé. Annulez toute autre connexion à Fluidify, puis réessayez.` |
| `soloist_cache_cleared` | `Cache vidé. Vos téléchargements restent disponibles.` |
| `soloist_cache_busy` | `Soloist est encore actif. Attendez son arrêt ou activez d’abord le mode hors connexion.` |

**Portoghese** (forme del Portogallo):

| risorsa | testo pronto |
|---|---|
| `spotify_login_in_progress` | `Entrando no Spotify` |
| `spotify_login_no_browser` | `Instale ou ative um navegador para entrar no Spotify.` |
| `spotify_login_port_busy` | `A porta de login está ocupada. Cancele qualquer outro login no Fluidify e tente novamente.` |
| `playlist_edit_delete_unconfirmed` | `Exclusão de “%1$s” não confirmada` |

**Turco** (24 frasi del telefono e 1 dell'orologio danno del «siz»):

| risorsa | testo pronto |
|---|---|
| `airpods_c3_press_once` / `_twice` | `Bir kez bas` / `İki kez bas` |
| `glass_store_update` | `Pampa Store’un bu sürümü cam ayarlarını paylaşmıyor. Ortak ayarları kullanmak için mağazayı güncelle.` |
| `legacy_downloads_failed` | `İndirmeler atanamadı. Dosyaların güvende; tekrar dene.` |
| `listening_stats_empty_detail` | `Başka bir ay seç veya geçmiş ayarlarını kontrol et. Bazı dinlemeler eksik olabilir.` |
| `listening_stats_entry` | `Müzikle geçen ayın` |
| `listening_stats_error_detail` | `Kayıtlı dinlemelerini yeniden yüklemeyi dene.` |
| `listening_stats_no_account` | `Müziğini bağla` |
| `listening_stats_no_account_detail` | `Kayıtlı dinlemelerini görmek için Ayarlar’dan Spotify’a bağlan.` |
| `playlist_edit_unavailable` | `Çalma listeleri şu anda düzenlenemiyor. Yeniden denemeden önce bağlantıyı ve oturum açılan hesabı kontrol et.` |
| `watch_install_no_release` | `Henüz yayımlanmış saat sürümü yok: telefonda bir APK seç` |
| `watch_install_timeout`, `watch_update_err_expired` | `Saat zamanında yanıt vermedi: tekrar dene` |
| `watch_looking` | `Saatin aranıyor…` |
| `watch_none_hint` | `Saati yakında tut; Bluetooth açık ve Fluidify yüklü olsun.` |
| `watch_update_auto_off` | `Saatte otomatik güncellemeler kapalı: saatin Diğer sayfasından güncelle` |
| `watch_update_connection_missing` | `Saat Bluetooth ile bağlı değil. Yaklaştır ve tekrar dene.` |
| `watch_update_err_busy` | `Saat başka bir güncellemeyle meşgul: biraz sonra tekrar dene` |
| `watch_update_err_corrupt` | `Güncelleme hasarlı geldi: tekrar dene` |
| `watch_update_err_install` | `Saat güncellemeyi yükleyemedi: saatte Fluidify’ı aç ve tekrar dene` |
| `watch_update_err_interrupted` | `Yükleme yarıda kesildi: tekrar dene` |
| `watch_update_err_transfer` | `Saate aktarım kesildi: yakında tut ve tekrar dene` |
| `watch_update_failed` | `Güncelleme tamamlanamadı: tekrar dene` |
| `watch_update_offer_failed` | `Saatteki Fluidify yanıt vermiyor. Uygulamayı aç ve tekrar dene.` |
| orologio `watch_downloads_legacy_note` | `Eski indirmelerin sahibi bilinmiyor. Bunları bir hesaba atamadan saklayabilir veya bu saatte oturum açılan hesaba atayabilirsin.` |

Quasi tutte queste frasi c'erano già prima.

### Frasi sbagliate o storte

| lingua, risorsa | com'è | perché | testo pronto |
|---|---|---|---|
| DE `history_import_empty`, `listening_stats_receipt_empty` | `Spotify hatte nichts zuletzt Gehörtes.` | non è tedesco corretto | `Spotify hatte keine kürzlich gehörten Titel.` |
| DE `onboarding_done_2` | `… nur einen Tipp entfernt.` | `Tipp` vuol dire «consiglio» | `… nur ein Tippen entfernt.` |
| FR `onboarding_done_2` | `… sont à une touche.` | vuol dire «a un tasto» | `Les paroles et la file sont accessibles d’un geste.` |
| ES `soloist_guide_pairing` | `… elige este en 10 minutos.` | si legge «fra 10 minuti» | `… elige este en menos de 10 minutos.` |
| ES `removed_from` | `Eliminado de %1$s` | da un elenco si dice «Quitar» | `Quitado de %1$s` |
| HI `airpods_feature_setting_aacp_allow_off_option` | `सुनने का मोड बंद करने का विकल्प दें` | dice «spegnere il modo d'ascolto» | `“बंद” मोड की अनुमति दें` |

---

## 5. Lo spazio

- **Messaggi a comparsa dell'orologio (192 dp, testo al 100 %):** ho misurato 22 frasi in sette lingue col carattere vero. Non ci stanno solo O-3 (IT, DE, FR, TR) e O-6 (DE). L'hindi non è misurato, perché quel carattere non lo contiene.
- **Righe e interruttori della pagina Altro:** su questo ramo, da solo, molte spiegazioni si tagliano ancora. Col ramo orologio, che permette tre righe, secondo la mia stima ci stanno tutte.
- **Telefono:** dalla lettura non ho trovato tasti o pillole troppo lunghi. Sul dispositivo va guardata la goccia di Soloist in tedesco e francese (`Warten auf ein anderes Gerät`, `En attente d’un autre appareil`).

---

## 6. Le due prove nuove

Non le ho eseguite con Gradle. Ho letto il codice e riprovato le regole sui segnaposto in uno script, con casi sbagliati.

| caso | presa? |
|---|---|
| frase mancante in una lingua, o senza inglese | sì |
| segnaposto mancante o di tipo diverso | sì |
| frase mai nominata nel codice | sì |
| segnaposto **scambiati** di posto | no; è voluto, l'ordine può cambiare |
| plurale senza la forma «one» | **no** |
| `%1$d%` con un solo `%` (può far chiudere l'app) | **no** |
| frase nominata solo da codice che non gira mai | **no**: passano `add_friend_unsupported` e le frasi di `StemStatusSummary` |
| eccezione diventata inutile, o di una frase che non esiste più | **no**: la lista può solo crescere |

**Lista delle eccezioni (13):**
- **Giustificate:** `wf_root_queue_added`, `wf_root_queue_failed`, `airpods_audio_moved_other_device` (il ramo AirPods la usa; dopo l'unione l'eccezione va tolta).
- **Accettabili per ora:** `airpods_feature_companion_summary`, `airpods_feature_media_access_summary`, `airpods_feature_bluetooth_access_summary`. Nessuno dei tre rami controllati le usa ancora.
- **Non giustificate:**
  - `airpods_host_disconnect`: è tenuta per il ramo AirPods, che non la usa.
  - `airpods_feature_forget_summary`, `airpods_ui_pending`, `airpods_ui_not_confirmed`, `airpods_ui_apply`: restano in otto lingue solo perché delle prove controllano che **non** si vedano.
  - `airpods_call_permission`, `airpods_call_explanation`: le usa solo il banco di prova, che può averle fra le sue risorse.

Da aggiungere: un controllo delle forme «one» e «other», e una prova che cada se un'eccezione è già usata o non esiste.

---

## 7. Preferenze (non errori)

1. `mobile_data_summary` «Usa la rete dell'orologio»: anche il Wi-Fi è dell'orologio. Più utile «Consuma il tuo piano dati».
2. «No» come prima scelta di Timer e Dissolvenza suona secco, ma è la parola decisa.
3. `history_delete_confirm` non dice più che la registrazione continua. L'interruttore è nella stessa sezione.
4. `offline_banner_slow`: «Per ascoltare in streaming scegli una qualità fissa» scorre meglio.
5. Il testo della chiave dice «sito per sviluppatori», il tasto accanto «Apri dashboard Spotify».
6. `airpods_feature_exclusive_summary` nomina ancora Fluidify e LibrePods in sei lingue; inglese e italiano no.
7. `statusLabel()` in `MediaWidgetUpdater.kt:2147-2164` ha frasi solo italiane che nessuno mostra: codice da togliere.

---

## 8. Che cosa ho controllato e trovato giusto

- **Elenco dei cambi, rifatto da zero:** 271 frasi cambiate in inglese o italiano nel telefono, 41 nell'orologio. Nel rapporto manca solo `fluid_appearance_theme_system_detail`, che è giusta. Le frasi tolte sono davvero 91 e 10.
- **Inglese e italiano:** lette tutte le frasi cambiate. Per quelle che descrivono un comando, un errore o una perdita di dati ho aperto il punto del codice. Le etichette semplici le ho controllate dal nome e dall'uso.
- **Seguite nel codice e vere:** `offline_banner_slow`, `history_retention` (uscire dall'account non cancella gli ascolti), `web_api_expired_body`, `library_needs_app`, `onboarding_key_intro`, `soloist_effects_off`, le ricevute delle importazioni, `airpods_ui_gate`, `bluetooth_first_summary`, `speaker_allowed_summary`.
- **Altre sei lingue:** lette **tutte** le frasi cambiate (1061 nel telefono, 182 nell'orologio), più circa 45 non cambiate su account, permessi, pagamenti e dati. Nessuna è rimasta in inglese o in italiano. Non sono madrelingua: hindi e turco meritano una rilettura.
- **Segnaposto e plurali:** nessuna differenza, forme «many» corrette.
- **Nomi citati nelle frasi:** coincidono con le etichette vere in tutte le lingue, salvo il turco `Daha Fazla`.
- **Widget, notifiche, TalkBack:** «Nessun brano», «Nei fissati» e gli stati di Ripeti sono coerenti.
- **Non fatto:** niente visto su un dispositivo, nessuna prova eseguita, unione di tutti i rami insieme non simulata, spazi del telefono non misurati.

Copia del rapporto: [REV-TESTI.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-TESTI.md)

---

**Verifica dell'orchestratore (22/12, 01:2x):** O-1, O-2, T-1, T-2, T-3 e `airpods_feature_retry` ricontrollati nel codice e confermati. Sezioni 1, 2, 4 e 6 rimandate all'autore; la sezione 3 si fa quando gli altri rami sono in `t3/fluidify-4`, perché i testi si uniscono per ultimi, insieme a «coerenza».
