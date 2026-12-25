# Pezzi per il film dell'uscita

2880 × 6240 px (7 px per dp), tema Chiaro, disegnati davvero a questa misura. WebP senza perdita; la trasparenza non è premoltiplicata. In ogni JSON: x e y dall'alto a sinistra, tutto in pixel.

1. **Che cosa è un pezzo.** Grande come la schermata, senza vetro e senza ombra: basta sovrapporli a 0,0. `*-intera` è l'app col suo vetro, per confronto. Messi sopra i vetri veri ridanno l'intera, tranne un alone bianco leggerissimo che l'app stende dietro agli orologi e alla scritta in alto: nei pezzi non c'è, i suoi numeri sono nel JSON.
2. **Il fondo.** Le tre macchie tonde sono la luce della copertina com'è nell'app, ferma nello stesso istante in tutti i file. `lettore-verso` e `lettore-testata` («Vento caldo» in alto) sono in più. In `dopo-*` le icone sono le stesse del lettore, col cuore vuoto.
3. **Barra.** La parte piena va da `x_inizio` a `x_inizio + (x_fine − x_inizio) × frazione`. Il pomello è una pastiglia bianca di 280 × 168 px: il centro segue la parte piena, ma si ferma 70 px dentro ai due estremi.
4. **Come si apre il lettore: un numero solo.** t va da 0 a 1 con una molla che non rimbalza (risposta 0,50 s): `t = 1 − (1 + ωs)·e^(−ωs)`, con ω = 12,566 e s in secondi. Vale 0,13 a 50 ms, 0,36 a 100, 0,56 a 150, 0,72 a 200, 0,89 a 300, 0,96 a 400, 0,99 a 530. In chiusura la stessa molla torna a 0.
5. **Che cosa si trasforma.** La capsula di vetro del mini lettore cresce fino a tutto lo schermo: posizione, misure e raggio vanno in linea retta con t; il raggio arriva a quello degli angoli del telefono (196 px se non si conosce).
6. **Prima se ne va il mini lettore** (copertina piccola, scritte e tasti insieme): opacità 1 − t/0,35, scala da 1 a 0,98. Sparito a 100 ms.
7. **Quasi insieme arriva il fondo:** opacità (t − 0,06)/0,49. Comincia a 30 ms, pieno a 150.
8. **Per ultima la pagina** (copertina grande, titolo, comandi, tutto insieme): opacità (t − 0,48)/0,47, da 130 a 380 ms; scala da 0,984 a 1 col perno in basso al centro, mentre sale degli ultimi 370 px.
9. **La copertina piccola non vola in quella grande:** si danno il cambio in dissolvenza. Se nel film vola, è una scelta del film.
10. **Vetro a questa misura:** per stare nella sua memoria l'app prende lo sfondo dietro al vetro a risoluzione più bassa. Filo, lente e ombre risultano uguali alla stessa prova a 1080 × 2340, solo più nitidi. Le distanze cambiano al massimo di 2 dp, per l'arrotondamento dei testi.
