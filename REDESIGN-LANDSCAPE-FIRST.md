# DaveCraft – Landscape First UI redesign

## Changes in this update
- The Studio opens on the multitrack Timeline by default (existing default tab retained).
- The layout detects the available window dimensions and uses a landscape workstation layout when width exceeds height.
- Landscape layout has a compact top bar, a large timeline area, a contextual clip inspector on the right, and a persistent transport bar at the bottom.
- Mixer is still available from the top bar.
- Portrait remains available automatically; it uses a vertically scrollable compact layout.
- The Activity declares `screenOrientation=unspecified`, so Android can rotate naturally between portrait and landscape.

## Files changed
- `app/src/main/java/com/davecraft/studio/MainActivity.kt` – Compose presentation/layout only.
- `app/src/main/AndroidManifest.xml` – explicit automatic orientation setting.
- `PROJECT_STATUS.md` – milestone tracking.

## Audio engine preservation
No files under `core/audio/` were modified. In particular, `NativeAudioEngine.kt`, `native_audio.cpp`, `native-lib.cpp`, `CMakeLists.txt`, and `core/audio/build.gradle.kts` are preserved from the uploaded source archive. Audio control calls in the Compose activity were also retained.

## Verification
The source ZIP was inspected and the new archive integrity was checked. This environment does not have the Android Gradle build toolchain/SDK configured, so this UI update has not been compiled here. Please open the extracted project in Android Studio, Sync Gradle, then run `:app:assembleDebug`.
