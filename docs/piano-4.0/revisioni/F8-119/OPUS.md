# Revisione F8.119: parole dei componenti in sei lingue (Opus 5.5 high, account secondario)

6/12, dalle 07:31. Sola lettura del ramo `origin/t3/fluidify-f8-119-parole` (`1eb9e0be`), senza checkout. Ogni chiave è stata confrontata con l'inglese e l'italiano della patch F8.119 e con lo `strings.xml` di `t3/fluidify-4`.

**Cose controllate e a posto in tutte le lingue:**
- **Chiavi:** ci sono tutte le 395 in ogni file.
- **Segnaposto:** dove l'ordine cambia, il significato resta giusto. In turco e in hindi `chart_invalid_sum` scambia correttamente `%2$s` e `%1$s`.
- **Plurali:** le quantità rispettano le regole CLDR. `many` in pt/fr/es va bene, e anche le forme uguali di `one` e `other` in tr e hi.
- **Turco:** «%150» è scritto nel modo giusto.
- **Escape e ellissi:** non ci sono apostrofi da escape. Francese e turco usano l'apostrofo tipografico ’ e tutti i file usano il carattere «…».
- **Registro:** il `du` tedesco, il `sen` turco e il `tú` spagnolo sono quelli che l'app usa già.
- **Varianti:** in pt non ci sono forme europee.

## Giudizio per lingua

- **pt: buono, 7 voci.** Una sola frase fuorviante. Il resto sono ritocchi.
- **fr: buono, 9 voci.** Tutte minori, tranne la fine del brano diversa dall'app e un pulsante troppo lungo.
- **de: da ritoccare, 10 voci.** Una frase fuorviante. Poi «sichern» al posto di «speichern», «Zoom bei» e «Wechseln» per «Go».
- **es: buono, 6 voci.** Due incoerenze con l'app: il fine brano e «Renombrar».
- **tr: buono, 5 voci.** Va rifatta la frase del tempo di riproduzione. «Eşitleme» va bene, perché è comprensibile e breve.
- **hi: buono, 7 voci.** «सेव» va riallineato a «सहेजें» dell'app, e ci sono due frasi da semplificare.

Tutte le parole indicate come dubbie nel rapporto `correzioni/F8-119-PAROLE.md` vanno bene, tranne quelle nella tabella sotto.

## Voci da correggere

| Lingua | Chiave | Testo attuale | Proposta | Gravità | Motivo |
|---|---|---|---|---|---|
| de | `content_states_permission_detail` | Diese Seite benötigt eine deaktivierte Berechtigung. | `Diese Seite benötigt eine Berechtigung, die deaktiviert ist.` | **sbagliato** | Si capisce che serve un permesso disattivato, invece di un permesso che ora è spento. |
| pt | `content_states_permission_detail` | Esta página precisa de uma permissão desativada. | `Esta página precisa de uma permissão que está desativada.` | **sbagliato** | Stessa ambiguità del tedesco. |
| de | `viewer_share_save_to_files`, `viewer_share_saved`, `viewer_share_save_failed`, `viewer_share_saving` | In Dateien sichern / Gesichert / Nicht gesichert / Wird gesichert… | `In Dateien speichern` / `Gespeichert` / `Nicht gespeichert` / `Wird gespeichert…` | da migliorare | L'app e `fluid_label_save` usano «Speichern». «Sichern» è lo stile di iOS. |
| de | `viewer_pages_zoom`, `viewer_grid_zoom`, `viewer_image_viewer_zoom_state` | Zoom bei %1$d %% | `Zoom: %1$d %%` | da migliorare | «bei» non è naturale per un livello di zoom. |
| de | `go`, `viewer_pages_go`, `viewer_text_go`, `viewer_grid_go` | Wechseln | `Los` | da migliorare | «Wechseln» vuol dire «cambiare». Per «Go» Android usa «Los». |
| de | `date_time_overlap` | …Wähle die Abweichung von der koordinierten Weltzeit. | `Diese Uhrzeit kommt zweimal vor. Wähle die Abweichung von UTC.` | da migliorare | Le opzioni mostrano «UTC+1», mentre il nome per esteso è pesante e non corrisponde. |
| tr | `viewer_media_time`, `audio_position_of` | %2$s sürenin %1$s kadarı | `%1$s, toplam %2$s` | da migliorare | Letteralmente è «la quantità %1$s della durata %2$s». Letta da TalkBack suona innaturale. |
| tr | `date_time_overlap` | …Eşgüdümlü Evrensel Saat’e göre saat farkını seç. | `Bu saat iki kez yaşanıyor. UTC farkını seç.` | da migliorare | Stesso caso del tedesco: va usata la sigla che l'utente vede. |
| hi | `date_time_overlap` | …समन्वित सार्वभौमिक समय से अंतर चुनें। | `यह समय दो बार आता है। UTC से अंतर चुनें।` | da migliorare | Il nome per esteso è troppo formale. Le opzioni mostrano «UTC». |
| hi | `viewer_share_save_to_files`, `viewer_share_saved`, `viewer_share_save_failed`, `viewer_share_saving` | फ़ाइलों में सेव करें / सेव हो गया / सेव नहीं हुआ / सेव हो रहा है… | `फ़ाइलों में सहेजें` / `सहेजा गया` / `सहेजा नहीं गया` / `सहेजा जा रहा है…` | da migliorare | L'app e `fluid_label_save` usano sempre «सहेजें». |
| hi | `calendar_hide_month_year` | दिन चुनने पर वापस जाएँ | `दिन चुनने के लिए वापस जाएँ` | da migliorare | La frase attuale suona come «torna quando scegli il giorno». |
| fr | `viewer_media_sleep_end_of_track` | Fin de la piste | `Fin du morceau` | da migliorare | Il timer dell'app usa «Fin du morceau». |
| es | `viewer_media_sleep_end_of_track` | Fin de la pista | `Fin de la canción` | da migliorare | Il timer dell'app usa «Fin de la canción». |
| es | `viewer_frame_rename` | Cambiar nombre | `Renombrar` | da migliorare | L'app usa «Renombrar». |
| fr | `viewer_frame_open_map` | Ouvrir dans une application de cartographie | `Afficher sur une carte` | da migliorare | Con 43 caratteri non entra in un pulsante o in una voce di menu. |
| pt | `live_text_collapsed` | Texto resumido | `Texto recolhido` | da migliorare | «resumido» fa pensare a un riassunto. Così si allinea anche a «Recolher texto». |
| pt | `content_states_empty_detail` | Quando houver algo, você verá aqui. | `Quando houver algo, vai aparecer aqui.` | da migliorare | Manca il complemento («você o verá») e la frase suona monca. |
| de | `audio_position` | Position im Audiotitel | `Audioposition` | minore | «Audiotitel» è una parola insolita. |
| de | `filters_remove_recent` | Aus den zuletzt verwendeten Einträgen entfernen | `Aus den letzten Einträgen entfernen` | minore | È troppo lunga per un menu. L'app usa già «Aus letzten Suchen entfernen». |
| de | `drawer`, `close_drawer` | Seitenleiste / Seitenleiste schließen | `Seitenmenü` / `Seitenmenü schließen` | minore | Ora coincidono con `sidebar` e `close_sidebar`, mentre l'italiano li distingue. |
| de | `viewer_share_show_qr` | Als QR-Code zeigen | `Als QR-Code anzeigen` | minore | Nel resto del file si usa «anzeigen». |
| de | `content_states_no_results_for` | Keine Ergebnisse für „%1$s“ | `Keine Treffer für „%1$s“` | minore | La stessa frase nell'app usa «Keine Treffer». |
| fr | Le 15 stringhe con « : » (`sync_not_updated`, `tab_badge_count`, `chart_invalid_sum`, `chart_largest`, `chart_series_count`, `chart_highest`, `chart_range`, `chart_scale`, `chart_slice_item`, `file_executable`, `live_text_remaining`, `viewer_pages_link_external`, `viewer_share_file_missing`, `viewer_share_file_too_large`, `filters_active_spoken`) | spazio normale prima di «:» | spazio non separabile, cioè ` :` | minore | Con lo spazio normale i due punti possono andare a capo da soli. L'app ha lo stesso difetto. |
| fr | `sync_not_updated` | Non actualisé : %1$s | `Pas à jour : %1$s` | minore | `%1$s` sono sezioni al plurale: «Pas à jour» non si accorda e funziona sempre. |
| fr | `sync_never` | Jamais actualisé | `Jamais mis à jour` | minore | Le altre voci di sincronizzazione usano «Mis à jour». |
| fr | `viewer_text_wrap` | Renvoyer le texte à la ligne | `Retour à la ligne automatique` | minore | È l'etichetta abituale per questa opzione. |
| fr | `more_avatars` | et %1$d de plus | `et %1$d autres` | minore | Suona più naturale. |
| fr | `calendar_hide_month_year` | Revenir au choix du jour | `Revenir aux jours` | minore | Più corta e altrettanto chiara. |
| fr | `chart_no_value` | pas de données | `aucune donnée` | minore | È il registro abituale nelle interfacce. |
| pt | `sync_just_now` | Atualizado agora há pouco | `Atualizado agora mesmo` | minore | La forma attuale è colloquiale e ridondante. |
| pt | `viewer_text_wrap` | Quebrar linhas automaticamente | `Quebrar linhas` | minore | Lunghezza nel menu. |
| pt | `sync_not_updated` | Não atualizado: %1$s | `Sem atualização: %1$s` | minore | Il maschile singolare non si accorda con «seções», che è al plurale. |
| pt | `viewer_share_file_missing` | O arquivo não está mais lá: talvez tenha sido movido ou excluído. | `O arquivo não foi encontrado. Talvez tenha sido movido ou excluído.` | minore | «não está mais lá» è un calco dall'inglese. |
| es | `file_video`, `viewer_share_video` | Archivo de vídeo / Vídeo | `Archivo de video` / `Video` | minore | «vídeo» è spagnolo di Spagna. Per uno spagnolo neutro va «video». |
| es | `calendar_hide_month_year` | Volver a la selección de días | `Volver a los días` | minore | Lunghezza nel pulsante. |
| es | `content_states_no_results_for` | No hay resultados para «%1$s» | `Sin resultados para “%1$s”` | minore | L'app usa questa frase con le virgolette “ ”. |
| es | `viewer_pages_zoom`, `viewer_grid_zoom`, `viewer_image_viewer_zoom_state` | Zoom del %1$d %% | `Zoom al %1$d %%` | minore | «al 150 %» è la forma più comune. |
| tr | `viewer_frame_counter`, `viewer_pages_counter` | %2$d öğeden %1$d. öğe / %2$d sayfadan %1$d. sayfa | `%1$d / %2$d` | minore | Sono contatori a vista e la forma lunga occupa il doppio. `search_counter_spoken`, che è solo letto da TalkBack, resta com'è. |
| tr | `viewer_text_wrap` | Uzun satırları alt satıra kaydır | `Satırları kaydır` | minore | Lunghezza nel menu. |
| tr | `viewer_media_sleep_end_of_track` | Parça sonu | `Parçanın sonu` | minore | L'app usa «Parçanın sonu». |
| hi | `more`, `viewer_frame_more`, `viewer_media_more`, `viewer_pages_more`, `viewer_text_more`, `viewer_grid_more`, `filters_more` | और देखें | `और` | minore | L'app e `viewer_share_more` usano «और». «और देखें» resta solo in `live_text_more`. |
| hi | `search_stop` | बंद करें | `रोकें` | minore | «बंद करें» è già «Chiudi». Per fermare un'azione Android usa «रोकें». |
| hi | `viewer_share_image` | तस्वीर | `इमेज` | minore | `file_image` usa «इमेज». |
| hi | `redo` | फिर से लागू करें | `फिर से करें` | minore | È più corta ed è la forma che usa Android. |

**Nota sul turco:** «Eşitleme» per «sincronizzazione» è corretto e corto, quindi resta. «Senkronizzazyon» è più vicino a Google, ma è quasi il doppio della lunghezza.

**Per chi applica le correzioni:** dove la proposta dice ` ` si può usare anche il carattere letterale, come fanno già i file per lo zoom francese. Nessuna proposta contiene apostrofi da escape.
