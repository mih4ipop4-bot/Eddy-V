# DaveCraft – Stage 3.4: Salvare și restaurare proiect

## Implementat
- Importul WAV copiază acum fișierul audio în spațiul privat al aplicației (`files/project_audio/`).
- `Save` scrie un proiect JSON versionat, cu piste, clipuri, nume, culori, poziții, lungimi, volum, pan, mute/solo și setările principale ale sesiunii.
- `Load` reconstruiește pistele și clipurile și reîncarcă PCM-ul WAV în motorul Oboe.
- Sunt restaurate selecția, zoom-ul, playhead-ul, tab-ul activ și tema.
- Fișierul JSON este scris întâi într-un fișier temporar pentru a reduce riscul unei salvări parțiale.
- Fișierele audio sunt păstrate în memoria privată a aplicației, deci nu depind de permisiunea temporară a selectorului Android.

## Limitări cunoscute
- Proiectul curent este o singură sesiune locală (`davecraft_session.json`), nu un manager cu mai multe proiecte.
- WAV PCM integer mono/stereo, conform limitelor decoderului existent, este reîncărcat ca audio redabil.
- Înregistrările M4A nu sunt încă integrate în motorul PCM și nu sunt restaurate ca surse redabile.
- Fișierele sunt în spațiul privat al aplicației; dezinstalarea aplicației le șterge. Nu există încă export/import de pachet de proiect.
- Testul final trebuie făcut pe dispozitiv: Save → închide complet aplicația → redeschide → Load → Play.

## Verificare
Arhiva sursă și fișierele modificate au fost verificate static. În mediul de lucru nu este disponibil Android SDK/NDK pentru un build Gradle complet și nu a fost făcut test audio pe dispozitiv.
