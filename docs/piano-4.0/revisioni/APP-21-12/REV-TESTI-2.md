# REV-TESTI-2 · `da7ed262` contro `a24975a9`

## Giudizio: da correggere prima di unire

**Tre frasi sono false**, in otto lingue: poche righe da cambiare. Il codice dell'orologio non blocca, ma ha un difetto da sistemare presto (C-1). Tutto viene dalla lettura del codice: niente Gradle, niente dispositivi.

Copia completa, con tutti i testi pronti nelle otto lingue: [REV-TESTI-2.md](/home/builder/verifiche-private/fluidify-revisione-app-21-12/REV-TESTI-2.md)

---

## Blocca l'unione

### A-1 · `quality_restarts` e `crossfade_restarts` · false · otto lingue
- **Adesso:** «Cambiandola, il brano in corso viene ricaricato.» e «Se cambi la durata, il brano in corso viene ricaricato.»
- **Perché:** il brano in corso non viene toccato, e il codice lo scrive: «nothing is rebuilt… the next track gets the new ones» (`PlaybackService.kt:2749-2772`; `set_quality` in `native/src/engine.rs`; `player.rs:3318`).
- **Origine:** `F.md` dava per vero il ricaricamento (F-35).
- **Proposta:** togliere `crossfade_restarts`, perché `crossfade_note` basta. Cambiare `quality_restarts`, nome compreso:

| lingua | testo proposto |
|---|---|
| EN | Applies from the next song. |
| IT | Vale dal prossimo brano. |
| DE | Gilt ab dem nächsten Titel. |
| ES | Se aplica a partir de la próxima canción. |
| FR | S’applique à partir du prochain titre. |
| HI | अगले गाने से लागू होता है। |
| PT | Vale a partir da próxima música. |
| TR | Sonraki şarkıdan itibaren geçerli olur. |

### A-2 · `onboarding_paste_done` · falsa · otto lingue
- **Adesso:** «Fatto: album e artisti stanno arrivando.» Esce appena collegata la chiave (`OnboardingScreen.kt:412`).
- **Perché:** album e artisti arrivano dall'accesso normale. È lo stesso errore già corretto nelle altre frasi sulla chiave.
- **Proposta:** usare lì `listening_stats_no_imports_detail`, vera e già in otto lingue: «Importa gli ascolti recenti da Impostazioni → Account.» Poi togliere `onboarding_paste_done`.

---

## Può aspettare: testi

| | dove | problema | proposta |
|---|---|---|---|
| B-1 | `wf_i10_artist_requirement`, otto lingue | Dice di collegare la chiave per aprire l'artista. Esce solo senza accesso a Spotify, e senza accesso la chiave non si collega. Rara | «Accedi a Spotify per aprire questo artista.», col tasto per accedere: serve anche codice |
| B-2 | `README.md`, «Getting started» | Dice che ricerca e consigli chiedono la chiave | Dire che è facoltativa; testo nel file. Da fare prima della prossima versione |
| B-3 | `disconnect_key_keeps`, tutte tranne il tedesco | «La musica continua e puoi ricollegarla» sembra riferito alla musica | «La musica continua. Puoi ricollegare la chiave quando vuoi.» |
| B-3 | `airpods_head_play_pause_note`, otto lingue | «può far ripartire per due minuti»: sembra che la musica duri due minuti | «Dopo una pausa hai due minuti per riprendere con il cenno.» |
| B-3 | `onboarding_done_3`, otto lingue | «toccando la tua foto»: senza chiave la foto non c'è | «Puoi rivedere questa guida in Impostazioni → Account.» |
| B-3 | `soloist_cache_error`, francese | `Réessaie`: unico «tu» rimasto | `Réessayez plus tard.` |
| B-3 | `log_out_keeps`, hindi | Il tasto dice `लॉग आउट`, la spiegazione `साइन आउट` | `लॉग आउट` in tutte e due |
| B-3 | `scope_follow_modify`, francese | `Suivre des artistes ou non` | `Suivre ou ne plus suivre des artistes` |
| B-3 | `orologio_drop_text`, turco | `indirilmişti`: «erano stati scaricati» | `%1$d şarkı zaten indirildi` |
| B-4 | orologio, tedesco | La coda ha due nomi: `Warteschlange` e `Als Nächstes` | `Warteschlange` nell'avviso |

## Può aspettare: codice

**C-1 · media · «In attesa della rete» anche per i brani già sull'orologio** (`WatchPlaybackService.kt:144`)
- **Passi:** orologio da solo, senza rete, playlist scaricata. Premi Avanti o scegli un brano.
- **Che cosa succede:** mentre il file si apre compare «In attesa della rete», poi la musica parte.
- **Rimedio:** non dirlo se il brano è sull'orologio, o aspettare un paio di secondi.
- **Sul telefono:** c'è la stessa condizione (`PlaybackService.kt:1594`). La durata va vista sull'orologio.

**C-2 · bassa · La spiegazione finale sparisce presto** (`WatchPlaybackService.kt:108` e `:124`)
- **Passi:** dopo «La rete non è tornata», a orologio fermo, metti un «Mi piace» o aggiungi un brano alla coda.
- **Che cosa succede:** la frase sparisce senza Play, perché la rete è ascoltata prima che la coda sia rimessa.
- **Rimedio:** spostare la riga 108 dopo la 124.

**C-3 · bassa · Finita l'attesa, l'app del telefono non dice perché si è fermata**
- «La rete non è tornata» e «Il brano non si è caricato» escono solo nella notifica e sulla schermata di blocco. Lettore e widget tornano a Play senza spiegazione; l'orologio invece lo dice.

**Da decidere:** l'orologio aspetta 10 minuti, Alessio ne ha scelti 15. L'autore lo dichiara.

---

## Risposte alle domande

- **La frase resta attaccata?** No: sparisce con Play, Pausa, cambio di brano, cambio di account e ritorno al telefono. Dopo il riposo resta solo l'esito, ed è voluto.
- **`onMusicKeptElsewhere` sul telefono?** Non fa niente.
- **Può scattare senza che nessuno abbia premuto Play?** In un solo caso, raro: la fine di una chiamata con uno «stop» in ritardo. Il messaggio resta vero.
- **`noteWaiting` pesa sulla batteria?** No. Lavora sugli eventi del lettore e sui cambi di rete, non a ogni secondo.
- **La chiave si capisce?** Sì: «Facoltativo» e il tasto per saltare vengono prima di tutto. Di false ne restano due nell'app (A-2, B-1) e una nel README (B-2).

---

## Controllato senza trovare niente

- **Frasi:** confronto rifatto da zero, 105 nuove, 27 cambiate e 10 tolte, lette tutte in otto lingue.
- **Plurali e segnaposto:** forme giuste, nessuno scambio.
- **Tu, voi, Lei:** ricerca in francese, tedesco, spagnolo, portoghese, turco e hindi. Solo il caso indicato.
- **Attesa:** le cinque frasi in comune sono identiche su telefono e orologio in tutte le lingue.
- **Frasi senza uso o non tradotte:** nessuna in `app`, `wear` e `soloist`, oltre alle tre eccezioni dichiarate. `core` non ha frasi.
- **Frasi sulla chiave vere nel codice:** `onboarding_key_optional`, `onboarding_key_intro`, `wf_i10_web_api_explainer`, `library_needs_app`, `connect_app_in_settings`, `web_api_expired_body`, `add_failed_permission`, `history_import_error`.
- **Altre frasi vere nel codice:** `airpods_automations_what`, `bar_folds_wide`, `queue_added_part`, `orologio_music_elsewhere`.
- **Spazio sull'orologio, letto nel codice:** la capsula scorre, gli avvisi rimpiccioliscono, le liste scorrono.
- **Guide:** nell'app non restano velocità, tono e riverbero. In `docs/` solo `wear-qa-checklist.md:175` chiede ancora di provare la velocità.

## Non verificato

- Dispositivi e prove: niente visto e niente eseguito. Gli spazi sono stimati, non misurati.
- `log_out_keeps`: per la verità del contenuto mi sono fidato di REV-COERENZA-D.
- I testi proposti in hindi e turco vanno riletti da un madrelingua.

Nella copia comune non è cambiato niente, a parte `git fetch`.

---

**Orchestratore (23/12, notte):** A, B e C-1, C-2 all'autore dei testi; C-3 all'autore del lettore. Decisione: l'orologio aspetta 15 minuti come il telefono.
