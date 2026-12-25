# Le condizioni del telefono all'engine (E-309), 3.0.1: 25/12/2026

Ramo `t3/fluidify-301-condizioni`. Una riga in fondo a `SquareApplication.onCreate`: `EngineConditions.install(this)`. La lettura parte
fuori dal thread principale, una volta per processo (l'app ne ha uno solo). `onTerminate`, che esiste solo nelle prove, la spegne.

## Che cosa cambia
- **La proposta di aggiornamento**, nel foglio all'avvio e **anche nella riga delle Impostazioni** (stesso componente): su rete a consumo,
  in roaming, col risparmio dati, col risparmio energetico senza caricatore o col telefono caldo dice il motivo, e il tasto diventa
  «Aggiorna comunque». Il motivo è già tradotto in tutte e 8 le lingue. Senza rete non cambia niente.
- **Luce del vetro:** si ferma anche col telefono caldo. Risparmio energetico, e aptica continua, come prima.
- **Nient'altro.** Nel codice nostro e nei moduli dell'engine che l'app porta con sé, quei tre punti e la pagina vuota «Offline», che non
  usiamo, sono gli unici a leggere le condizioni. `engine-transfer`, che ferma i suoi download, non è fra i nostri moduli.

## Prove
| Che cosa | Come |
|---|---|
| Con la riga le condizioni diventano note, e finiscono con l'app; senza, cade | eseguito, avvio vero dell'app su Robolectric |
| Motivo e «Aggiorna comunque» nelle 8 lingue, per 4 condizioni; il tasto fa partire l'installatore | eseguito, foglio vero dell'app con un installatore di prova |
| Condizioni tranquille o non lette: il foglio è quello di oggi | eseguito |
| Download di brani: consumo, roaming, risparmio dati ed energetico, caldo, anche se cambiano a metà | eseguito, coda vera con rete di prova: continua; con «solo Wi-Fi» aspetta e dice ancora «Wi-Fi» |
| Musica | non fatta suonare: una prova controlla che nessun file del lettore, dei download o di Soloist legga le condizioni, e cade se un engine nuovo aggiunge un lettore |
| Riga delle Impostazioni e luce col telefono caldo | letto |

## Versione 3.0.1 (42)
In un commit a parte. L'orologio non riceve promesse: il telefono offre solo quello che c'è in `manifest-wear.json`, che oggi si ferma alla
2.0.1. Provato con un orologio 2.0.1 e uno 3.0.0: il telefono 3.0.1 controlla e non propone niente. I manifest non sono cambiati.
**Attenzione:** l'orologio prende gli stessi numeri dalla stessa riga, quindi anche la sua prossima build sarà 3.0.1 (42).

## Corse
| Corsa | Esito, letto dai file XML |
|---|---|
| `fy-cond-rosso`, senza la riga | 4 prove, 1 caduta: quella dell'avvio, come deve |
| `fy-cond-vicine`, codice finale: orologio, download, aggiornamenti, impostazioni, tema, fogli stretti, servizio di riproduzione | PASS: 68 classi, 722 prove, 0 cadute, 1 saltata (non di queste) |

Non eseguite: la serie completa, le prove di `:wear` e la versione con Soloist. Da guardare su un telefono vero: il foglio con i dati mobili
e col risparmio energetico.
