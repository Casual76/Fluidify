# F8.119 · Le parole dei componenti in Fluidify

| Lingua | Chiavi tradotte | Forme dei quattro plurali |
|---|---:|---|
| Portoghese brasiliano (`pt`) | 395/395 | `one`, `many`, `other` |
| Francese (`fr`) | 395/395 | `one`, `many`, `other` |
| Tedesco (`de`) | 395/395 | `one`, `other` |
| Spagnolo (`es`) | 395/395 | `one`, `many`, `other` |
| Turco (`tr`) | 395/395 | `one`, `other` |
| Hindi (`hi`) | 395/395 | `one`, `other` |

Ogni file ha 391 stringhe e 4 plurali. La patch dell’engine contiene le stesse
395 chiavi in inglese e in italiano. Le quattro voci già lette da `EngineWords.kt`
usano le parole attuali dell’app. Con la R32 anche i fogli Condividi usano direttamente
queste traduzioni riviste di `FluidShareLabels`, allineate al lessico dell’app.
Nei plurali francesi, spagnoli e portoghesi `many` copre anche i multipli esatti di un milione
nelle versioni Android con regole CLDR aggiornate. [Regole CLDR](https://www.unicode.org/cldr/charts/49/supplemental/language_plural_rules.html)

## Parole da ricontrollare nel contesto

| Lingua | Esempi per la revisione |
|---|---|
| `pt` | «Voltar ao topo» (azione TalkBack), «Itens inseridos» (contatore del campo a token), «Aba» (foglio di calcolo), «Sumário» (indice del documento), «Quebrar linhas automaticamente» (a capo), «Forma de onda» (audio), «Arquivo compactado» (tipo di file) |
| `fr` | «Revenir en haut» (azione TalkBack), «Éléments saisis» (campo a token), «Vignettes des pages» (miniature), «Renvoyer le texte à la ligne» (a capo), «Feuille» (foglio di calcolo), «Table des matières» (indice), «Paquet Android» (tipo di file) |
| `de` | «Nach oben springen» (azione TalkBack), «Abschnittsübersicht» (indice delle sezioni), «Eingetragene Elemente» (campo a token), «Sprechernotizen» (slide), «An die Breite anpassen» (zoom), «Wellenform» (audio), «Tabellendatei» (tipo di file) |
| `es` | «Volver arriba» (azione TalkBack), «Elementos introducidos» (campo a token), «Notas del orador» (slide), «Ajustar líneas al ancho» (a capo), «Hoja» (foglio di calcolo), «Tamaño real» (zoom), «Abrir en el mapa» (posizione) |
| `tr` | «Başa dön» (azione TalkBack), «Eşitleme» (sincronizzazione), «Girilen öğeler» (campo a token), «Çalışma sayfası» (foglio di calcolo), «Uzun satırları alt satıra kaydır» (a capo), «Kenar çubuğu» (barra laterale), «Yakınlaştırma» (zoom, con il segno di percentuale prima del numero) |
| `hi` | «ऊपर वापस जाएँ» (azione TalkBack), «सिंक» (sincronizzazione), «दर्ज किए गए आइटम» (campo a token), «विषय-सूची» (indice), «स्पीकर नोट्स» (slide), «बोलकर लिखें» (dettatura), «वेवफ़ॉर्म» (audio) |

## Verifiche sul PC

`FluidLabelsTranslationsTest` trova la radice del checkout risalendo dalla cartella
di esecuzione. Legge XML direttamente anche quando Android scarta le risorse senza
default. Controlla chiavi mancanti, extra e duplicate, tipo, testo vuoto, quantità e
segnaposto. Accetta il riordino degli argomenti posizionali e conserva l’ordine di
quelli senza indice. Conta anche `%%` e segnala le sequenze di formato sconosciute.
Dall’aggancio della R32 il file inglese dell’engine è obbligatorio: se manca o se
manca una traduzione, la prova fallisce direttamente (niente più salto con assunzione).

| Corsa | Esito |
|---|---|
| `fy-parole` su R30 `7b0c4afe` | Gradle **PASS** in 477 s. JUnit ha riportato 1 test saltato con il motivo. AAPT ha scartato 395 risorse con l’avviso `without required default value`. |
| `fy-parole` su R30 con patch F8.119 | Gradle **PASS** in 79 s, 1 test passato e zero saltati. Nessun avviso di default mancante per queste chiavi. |

Le corse usano `:app:testDebugUnitTest` con il filtro su `FluidLabelsTranslationsTest`.
La patch è stata applicata solo al sottomodulo di questo worktree. Il changelog era
fuori dalla prova perché il suo contesto è successivo alla R30. Dopo la corsa il
sottomodulo è tornato pulito a `7b0c4afe`.

Con la patch, il dump di AAPT contiene tutte le 395 risorse per ciascuna delle otto
configurazioni, compresa «Voltar ao topo» in `pt`. La verifica riguarda i file compilati.

## All’aggancio della R32

1. Aggiornare l’engine all’hash R32 e togliere il provider dell’intero insieme
   `LocalFluidLabels` in `EngineWords.kt`. Per eventuali eccezioni partire
   da `LocalFluidLabels.current.copy(…)`.
2. Agganciare le quattro voci `fluid_label_back`, `fluid_label_close`,
   `fluid_label_notification_dismiss` e `fluid_label_clear` ai testi già in uso.
   I sei file contengono già questi nomi. Dove si usano alias, sostituire le rispettive
   definizioni per evitare doppioni e conservare i nomi precedenti se hanno altri chiamanti.
3. Eseguire il test con la R32 e ripetere W2 con TalkBack in portoghese brasiliano.
   Verificare «Voltar ao topo», il cambio lingua, qualche contatore e il ripiego inglese.

## Correzioni dopo la revisione

| Lingua | Voci applicate | Chiavi modificate |
|---|---:|---:|
| `pt` | 7 su 7 | 7 |
| `fr` | 9 su 9 | 22 |
| `de` | 10 su 10 | 19 |
| `es` | 5 su 6 | 7 |
| `tr` | 5 su 5 | 7 |
| `hi` | 6 su 7 | 15 |

Ogni voce corrisponde a una riga della tabella di revisione. In francese lo spazio
non separabile U+00A0 precede i due punti nelle 15 etichette indicate, due volte
in `chart_range`. I tre livelli di zoom lo usavano già prima del simbolo percentuale.

### Proposte non applicate

- `es` · `file_video` mantiene «Archivo de vídeo», coerente con «Ver el vídeo» (`watch_video`).
- `es` · `viewer_share_video` mantiene «Vídeo», coerente con «Cambiar a vídeo» (`switch_to_video`).
- `hi` · `viewer_share_image` mantiene «तस्वीर», che l’app usa anche nel messaggio di errore della condivisione (`wrapped_share_failed`).

### Esito della corsa

`fy-parole-r` su R30 con patch F8.119, applicata senza changelog, ha restituito
`[gradle-slots] FINE fy-parole-r: PASS`, exit 0 in 353 s dopo 128 s in coda.
Con Java 21, `FluidLabelsTranslationsTest` ha riportato 1 test passato, 0 saltati,
0 errori e 0 fallimenti. Nessun avviso di default mancante per le chiavi `fluid_label_*`.
Dopo la corsa la patch è stata rimossa e il sottomodulo è tornato pulito a `7b0c4afe`.
