# DaveCraft – Stage 3.3: Păstrarea sesiunii la rotirea ecranului

## Modificare
Activitatea principală declară acum gestionarea configurațiilor:
`orientation|screenSize|keyboardHidden`.

La rotirea telefonului Portrait ↔ Landscape, Android nu mai distruge și recreează `MainActivity`. Compoziția Compose existentă rămâne activă și se adaptează la noile dimensiuni prin `BoxWithConstraints`.

## Ce se păstrează la rotire
- lista pistelor și clipurilor;
- WAV-urile deja decodate și încărcate în motorul audio nativ;
- formele de undă și selecția clipului;
- pozițiile clipurilor pe timeline;
- zoom-ul, tab-ul activ și setările mixerului;
- poziția playhead-ului și starea redării.

## Domeniul modificării
- Nu au fost schimbate fișierele Kotlin ale interfeței.
- Nu au fost schimbate fișierele C++ / Oboe.
- Nu s-a schimbat formatul fișierelor WAV.

## Limitare
Această corecție acoperă rotirea ecranului în timpul aceleiași sesiuni a aplicației. Nu este încă un mecanism complet de salvare/restaurare după închiderea forțată a aplicației sau repornirea telefonului. Pentru aceasta va fi necesară persistența proiectului și copierea fișierelor audio în memoria privată a aplicației.
