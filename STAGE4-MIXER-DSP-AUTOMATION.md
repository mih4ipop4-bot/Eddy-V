# DaveCraft – Stage 4: Mixer profesional, efecte DSP și automatizări

## Ce s-a implementat

### 1. Mixer profesional (tab-ul Mixer, existent — extins)
- Channel strip per pistă, cu fader volum, pan, mute/solo, denumire pistă și
  buton **FX** care deschide panoul de efecte al pistei.
- **VU meter real per pistă + master**: nivelurile vin din callback-ul nativ
  Oboe (vârf post-DSP, pre-master pentru piste; post-master pentru master),
  eșantionate de UI de ~10 ori/s. Înainte, VU era un placeholder static
  (`volum * 0.85`), fără legătură cu semnalul real.
- **Solo funcționează acum**: înainte, flagul `solo` era salvat, dar nu afecta
  redarea. Acum, dacă o pistă e pe solo, celelalte sunt reduse la tăcere în
  callback-ul nativ.
- Master fader + mute master, ca înainte, plus VU real pe master bus.

### 2. Efecte DSP per pistă (panou FX, butonul FX din mixer)
Toate efectele sunt procesate real în `core/audio/src/main/cpp/native_audio.cpp`,
în callback-ul Oboe, fără alocări de memorie în callback (bufferele de
delay/reverb se alocă o singură dată la pornirea stream-ului, când se cunoaște
sample rate-ul). Parametrii sunt atomi JNI; volumul, pan-ul, mix-ul de delay
și send-ul de reverb sunt neteziți per-sample (one-pole) ca să nu apară
clicuri/zgomot la mișcarea slidere-lor. Coeficienții EQ se recalculează o dată
pe bloc audio, doar când se schimbă un parametru.

Lanțul de semnal per pistă:
`PCM → EQ 3 benzi → compresor → fader volum/pan → delay (insert) → reverb (send paralel) → bus stereo → master → saturație ușoară (tanh)`

| Efect | Parametri | Detalii |
|---|---|---|
| EQ 3 benzi | Low ±12 dB, Mid ±12 dB, High ±12 dB | Filtre biquad RBJ: low-shelf 200 Hz, peaking 1 kHz (Q=1), high-shelf 4 kHz, per canal |
| Compresor | Threshold −40…0 dB, Ratio 1…20, Makeup 0…24 dB | Envelope stereo-linked, attack 3 ms, release 150 ms |
| Reverb (send) | Send 0…100% | Rețea mono: 4 comb filters cu feedback 0.84 + damping + 2 allpass; wet adăugat în paralel |
| Delay / Echo (insert) | Time 0…600 ms, Feedback 0…80%, Mix 0…100% | Buffer circular per canal, alocat la pornirea stream-ului |

Fiecare efect are bypass individual (switch ON/BYPASS) și buton Reset FX.
Puntea JNI: `NativeAudioEngine.setTrackEq / setTrackCompressor /
setTrackReverb / setTrackDelay / setTrackSolo / getTrackLevel /
getMasterLevel` (nume și semnături verificate față de `native_audio.cpp`).

### 3. Automatizări (tab nou: Auto)
- Lane-uri per pistă pentru **Volume, Pan și Reverb send**, pe toată
  timeline-ul de 32 de bare (64 s), cu puncte editabile.
- Editor vizual: tap pe lane adaugă un punct, tap pe un punct îl selectează;
  punctul selectat se editează cu slidere de timp (0…64 s) și valoare; există
  și listă de puncte + „+ Point at playhead” + „Clear lane”.
- Moduri: **Off** (faderii conduc mixul), **Read** (lane-urile cu puncte
  suprascriu volumul/pan-ul/reverb send în timpul redării — comportament
  standard de DAW; faderul rămâne vizibil la valoarea manuală),
  **Write** (în timpul redării, mișcările de fader volum/pan sunt eșantionate
  la ~4x/s ca puncte noi pe lane; un punct existent la <0,5 s distanță e
  actualizat, nu duplicat).
- Evaluarea are loc în Kotlin, la ~10x/s în timpul redării, și împinge
  valorile efective către motorul nativ (trafic JNI limitat intenționat).
- Badge **AUTO** pe strip-ul pistei când pista are puncte de automatizare.

### 4. Persistență (format proiect v3)
- `davecraft_session.json` trece la `"version": 3` și salvează, per pistă,
  `"effects"` (toți parametrii FX) și `"automation"` (puncte volume/pan/reverb),
  plus `"automationMode"` global.
- **Compatibilitate înapoi**: fișierele Stage 3.4 (v2) se încarcă normal —
  câmpurile lipsă primesc valorile implicite (efecte dezactivate, lane-uri
  goale, mod Read). Toate câmpurile noi sunt citite cu `opt*` + `coerceIn`.
- După Load, efectele sunt împinse către motorul nativ prin `LaunchedEffect`
  (ca și volumul/pan-ul înainte).

## Fișiere noi / modificate
- `core/audio/src/main/cpp/native_audio.cpp` — DSP Stage 4 + JNI noi + solo + VU.
- `core/audio/src/main/java/com/davecraft/core/audio/NativeAudioEngine.kt` — external noi.
- `app/src/main/java/com/davecraft/studio/Stage4Models.kt` (nou) — `TrackEffects`,
  `AutomationPoint`, `AutomationLane`, `AutomationMode`, interpolare, JSON,
  push către engine.
- `app/src/main/java/com/davecraft/studio/FxPanel.kt` (nou) — UI efecte.
- `app/src/main/java/com/davecraft/studio/AutomationUi.kt` (nou) — UI lane-uri.
- `app/src/main/java/com/davecraft/studio/MainActivity.kt` — `AudioTrack`/`AudioClip`
  devin `internal`, FX + automatizare în model, tab Auto, mixer extins, Save/Load v3,
  evaluare automatizare + polling VU în timpul redării.
- `PROJECT_STATUS.md`, acest fișier.

## Limitări cunoscute
- **Nu s-a făcut build Gradle / test pe dispozitiv în acest mediu**
  (nu există Android SDK/NDK sau Java aici). Sintaxa C++ a fost verificată cu
  g++ + stub Oboe și un smoke test de linkare; Kotlin a fost verificat static
  (paranteze, coerență JNI, chei JSON save/load). Build-ul complet trebuie
  făcut în Android Studio.
- Coada de delay/reverb se taie când clipul pistei se termină (efectele
  procesează doar cât timp pista are semnal PCM în fereastra curentă).
- Înregistrările M4A nu sunt încă integrate în restaurare (limitare moștenită
  din 3.4) și nu sunt afectate de efecte.
- Exportul Mixdown rămâne placeholder (4 s de tăcere) — nu face parte din
  Etapa 4; necesită randare offline cu același lanț DSP.
- Write înregistrează doar volum și pan (nu și reverb send); punctele sunt
  eșantionate la ~250 ms, nu per-sample.
- `core/audio/src/main/cpp/native-lib.cpp` (oscilatorul de test 440 Hz) nu e
  compilat de CMake (doar `native_audio.cpp`) și nu a fost atins — e cod mort.
  La fel, `app/src/main/java/com/davecraft/app/MainActivity.kt` e o variantă
  veche nefolosită (manifestul pornește `com.davecraft.studio.MainActivity`).

## Verificare pe dispozitiv (pași recomandați)
1. Deschide proiectul în Android Studio, Gradle Sync, `:app:assembleDebug`, instalează.
2. Importă 2 WAV-uri pe piste diferite, apasă Play.
3. **Mixer**: mișcă faderul/pan-ul pe o pistă; verifică VU real (urcă cu semnalul,
   cade la 0 pe pauză); Mute pe o pistă; Solo pe o pistă (celelalte trebuie să tacă).
4. **FX**: pe o pistă, deschide FX → activează EQ, mișcă Low/Mid/High (se aude
   schimbarea de ton); activează compresorul cu threshold −30 dB, ratio 10
   (semnalul tare trebuie atenuat); activează reverb send 60% (se aude coadă);
   activează delay 300 ms, feedback 40%, mix 50% (se aud repetiții).
   Verifică că bypass-ul fiecărui efect readuce sunetul original, fără clicuri.
5. **Automation**: tab Auto → pistă → lane Volume → adaugă 2 puncte
   (ex. 100% la bar 1, 20% la bar 9) → mod Read → Play: volumul trebuie să
   scadă audibil după bar 9. Mod Write → Play → mișcă faderul de volum în
   mixer → oprește → verifică că au apărut puncte pe lane.
6. **Save/Load**: Save → închide complet aplicația → redeschide → Load →
   verifică că efectele, automatizările și modul Auto s-au restaurat
   (deschide FX și tab-ul Auto). Apoi încarcă un fișier vechi v2 (3.4), dacă
   există — trebuie să se încarce fără eroare, cu efectele dezactivate.
7. **Rotație**: rotește telefonul Portrait ↔ Landscape cu mixerul/FX deschise —
   sesiunea, efectele și automatizările trebuie păstrate (3.3).
