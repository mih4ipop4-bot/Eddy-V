# Stage 3 – Timeline UI notes

This milestone adds an interactive arrangement editor UI to the existing single-module project.

## Implemented interactions
- Horizontal scroll through 32 bars.
- Zoom in and zoom out.
- Add an audio track.
- Add a placeholder clip to the first track.
- Select a clip by tapping its region.
- Move the selected clip one bar left or right.
- Delete the selected clip.

## Current limitations
The waveform graphics are deterministic visual placeholders, not decoded audio samples. The transport controls update UI state only. Audio import, real playback, recording, drag-and-drop clip movement and project persistence are future work.

## Build
Open the project root in Android Studio, sync Gradle, then run:

```powershell
.\gradlew :app:assembleDebug
```
