# DaveCraft – Android Digital Audio Workstation

[![Android CI](https://github.com/mih4ipop4-bot/Eddy-V/actions/workflows/android-ci.yml/badge.svg)](https://github.com/mih4ipop4-bot/Eddy-V/actions/workflows/android-ci.yml)

DaveCraft is an independent Android DAW project. This is **Stage 1: project foundation and first UI prototype**.

## Automated testing

GitHub Actions runs on every push / PR to `main`: build, unit tests, lint,
and an emulator smoke test (launch + screenshot + logcat). See
`CI-TESTING.md` for what CI checks and what it cannot check (no audio on
the emulator).

## Included in this archive

- Android Studio project using Kotlin and Jetpack Compose
- Single Android application module (`:app`)
- C++17 native library scaffold built with CMake/NDK
- Dark studio UI with turquoise/cyan accents
- Initial arrangement, track list, transport controls and mixer preview
- Romanian and English Android resource folders
- Apache License 2.0

## Toolchain

- Android Gradle Plugin: 8.13.2
- Gradle: 8.13
- Kotlin: 2.2.21
- JDK: 17
- Compile SDK / Target SDK: 36
- Minimum SDK: 26 (Android 8.0)
- Android NDK and CMake 3.22.1 for the native C++ scaffold

Android Studio may ask to install Android SDK Platform 36, NDK, or CMake. Accept those prompts.

## Open the project

1. Extract `DaveCraft-Android.zip`.
2. In Android Studio choose **Open**.
3. Select the extracted `DaveCraft-Android` folder (the folder containing `settings.gradle.kts`).
4. Set Gradle JDK to **JDK 17** in Android Studio settings.
5. Allow Gradle Sync to finish.
6. Select an Android device or emulator and press **Run**.

The archive includes Gradle wrapper configuration. If your Android Studio installation reports that the wrapper launcher is missing, use Android Studio's Gradle tooling to regenerate the wrapper, or install Gradle 8.13 and run `gradle wrapper`.

## Current status

The app shell and UI prototype are present. The play button currently changes the UI state only; it does not play audio yet. Recording, real-time playback, waveform decoding, MIDI, mixer DSP, project persistence and export are planned for later stages. The C++ library is only a JNI/CMake foundation; Oboe will be integrated when the audio engine is implemented.

## Next stages

1. Low-latency audio engine with Oboe
2. Audio file import, playback and recording
3. Multitrack editing and waveform rendering
4. Mixer, DSP effects and automation
5. MIDI and virtual instruments
6. Project save/load and export

## License

Apache License 2.0. See `LICENSE`.


## Latest implementation
See `STAGE3-2-REAL-WAV-PLAYBACK.md` for WAV import, PCM playback architecture, supported formats and limitations.
