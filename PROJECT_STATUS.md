# DaveCraft – Development status

## Stage 1 – Android Studio foundation
- [x] Project and Gradle structure
- [x] Kotlin + Jetpack Compose application shell
- [x] Initial dark turquoise/cyan studio interface
- [x] C++ / CMake / JNI foundation
- [x] Romanian and English resource folders
- [x] README and Apache 2.0 license

## Stage 2 – Audio engine foundation
- [x] User reports that JVM target compatibility issue was fixed in their local project
- [ ] Oboe runtime playback verified on a physical Android device
- [ ] Recording and stream lifecycle verification

## UI redesign – Landscape First
- [x] Landscape-first adaptive workstation layout
- [x] Portrait remains available through automatic orientation changes
- [x] Timeline multitrack is the default opening screen
- [x] Compact header and persistent transport controls in landscape
- [x] Clip inspector moved to a contextual side panel in landscape
- [x] Audio engine Kotlin/JNI/C++ sources preserved unchanged
- [ ] User build verification of this UI-only redesign

## Stage 3 – Multitrack timeline UI
- [x] 32-bar horizontally scrollable timeline
- [x] Multiple track lanes and track labels
- [x] Zoom in / zoom out controls
- [x] Selectable clip regions with waveform-style preview
- [x] Add track
- [x] Add clip
- [x] Move selected clip left / right by one bar
- [x] Delete selected clip
- [x] Import WAV files and decode real waveforms
- [ ] Synchronize timeline playhead with real audio playback
- [x] Persist project and clip edits (Stage 3.4; WAV assets included)

## Stage 4 – Professional mixer, DSP effects and automation
- [x] Professional mixer tab: per-track channel strips (fader, pan, mute/solo), real per-track + master VU meters from the native Oboe callback.
- [x] Solo now actually silences non-solo tracks (Stage 3 bug fixed: solo was stored but never applied).
- [x] Per-track DSP in native C++ (no allocation in the audio callback): 3-band EQ (200 Hz / 1 kHz / 4 kHz), compressor (threshold/ratio/makeup), parallel-send reverb, insert delay/echo — each with individual bypass.
- [x] Automation lanes for volume, pan and reverb send (Off / Read / Write), editable points on the 32-bar timeline, applied during playback.
- [x] Project format v3: FX settings and automation persisted in versioned JSON, backward compatible with Stage 3.4 (v2) files.
- [ ] User build verification on a physical Android device (no Android SDK/NDK in this environment).

## Automated testing (CI)
- [x] GitHub Actions workflow `.github/workflows/android-ci.yml`: build `assembleDebug`, unit tests, lint report, and an emulator smoke test (install + launch + screenshot + logcat, no-crash check).
- [ ] First CI run observed green on GitHub (workflow added 2026-12-09; not yet run).
- [ ] Instrumented UI tests for mixer / FX / automation (smoke test only checks launch for now).
- Details and limits (emulator has no audio): see `CI-TESTING.md`.

## Not yet implemented
- [ ] Recording integrated into the PCM playback engine
- [ ] MIDI and virtual instruments
- [ ] Multi-project manager and portable project export/import

**Current milestone:** Stage 4 mixer / DSP / automation integrated (static verification only). The uploaded project was not locally compiled in this environment; run Gradle Sync and `:app:assembleDebug` in Android Studio to verify against your installed SDK/NDK.


## Stage 3.2 — WAV import and real PCM playback (implemented; device verification pending)
- Added PCM WAV import and actual waveform peaks.
- Replaced the 440 Hz test oscillator with an Oboe PCM track mixer.
- Added track volume/mute/pan, master gain, resampling, clip start-bar positioning.
- Limitations and test steps: see `STAGE3-2-REAL-WAV-PLAYBACK.md`.


## Stage 3.3 – Rotation state preservation
- [x] Manifest configured to prevent Activity recreation on orientation/screen-size changes.
- [x] Existing Compose session and in-memory native PCM buffers remain alive during Portrait/Landscape rotation.
- [x] User confirmed that the session and imported WAV files remain after rotation.

## Stage 3.4 – Project persistence
- [x] Copy imported WAV assets into app-private project storage.
- [x] Save track/clip/mixer/session metadata to versioned JSON.
- [x] Load metadata and re-decode/reload WAV PCM into Oboe.
- [ ] User verification after force-closing and reopening the app.
- [ ] Recording M4A playback integration and portable project package remain future work.
