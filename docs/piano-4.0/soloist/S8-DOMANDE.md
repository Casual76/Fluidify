# Soloist S8 — Risposte di Alessio

Le scelte di questa pagina valgono per le release di Fluidify con Soloist. La correzione e le prove sono in [S8-SICUREZZA.md](S8-SICUREZZA.md) e [S8-LICENZE.md](S8-LICENZE.md).

1. **Sorgenti di glibc e GCC.** Un solo archivio accanto all'APK di ogni release che include Soloist. L'app usa il testo della variante A nelle otto lingue e apre la pagina delle release. [Release di Fluidify](https://github.com/Casual76/Fluidify/releases)
2. **Fluid Engine.** Il repository del sottomodulo è già pubblico. Il tag di Fluidify punta al commit dell'engine incluso nell'APK. [Repository di Fluid Engine](https://github.com/Casual76/fluid-engine)
3. **Lettore QR di Google.** Resta solo nelle build con Soloist, per entrare nelle Jam con il QR. La presenza del lettore è già dichiarata in `LICENSES/Square-Soloist.md` e nei documenti per gli utenti.
4. **Librerie MPL.** Per risalire al sorgente delle versioni usate bastano crates.io e `native/Cargo.lock`. I riferimenti sono in `LICENSES/Rust-Core-MPL.md`.
5. **Segnalazioni.** Alessio ha acceso i Problemi di GitHub nel repository di Fluidify. Entrambi i documenti per gli utenti rimandano lì. [Problemi di Fluidify](https://github.com/Casual76/Fluidify/issues)
6. **Licenze di Square.** Il link della schermata Informazioni apre il file delle licenze su `master`. [Licenze di Square](https://github.com/Casual76/Fluidify/blob/master/LICENSES/Square-Soloist.md)
7. **Origine delle build.** Alessio ha scelto «fiducia in Spotify, sempre» e ha accettato il rischio del punto 1 della revisione. Fluidify si fida del programma scaricato da Spotify e mantiene il blocco a distanza delle versioni. Il rischio è spiegato nei documenti per gli utenti in italiano e inglese.
