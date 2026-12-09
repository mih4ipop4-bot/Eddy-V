# Stage 3.2 — WAV import and real PCM playback

## Implemented
- Android system document picker for audio files.
- RIFF/WAVE parser for uncompressed integer PCM, mono/stereo, 8/16/24/32-bit, 8–192 kHz.
- File-size cap of 64 MB and decoded-buffer cap of 8 million interleaved samples.
- Actual 100-point peak waveform preview for imported WAV audio.
- Selected timeline track receives one imported WAV clip; the current prototype supports one imported WAV clip per track.
- Oboe callback now mixes loaded PCM tracks instead of generating the 440 Hz test oscillator.
- Linear sample-rate conversion in the callback, mono-to-stereo handling, track volume/mute/pan and master gain.
- Clip start bar is synchronized with playback; moving an imported clip updates its native start position.
- Play is disabled with an explanatory status until at least one WAV has been imported.

## Supported input
- RIFF/WAVE, integer PCM only.
- 8, 16, 24 or 32-bit samples.
- Mono or stereo.
- 8,000–192,000 Hz.
- Up to 64 MB source file and 8 million decoded interleaved samples.

## Current limitations
- MP3, AAC/M4A, FLAC, compressed WAV and floating-point WAV are not decoded.
- One imported WAV clip per track in this stage. Importing another WAV to that track replaces its previous imported clip.
- The 32-bar timeline is 64 seconds at 120 BPM; longer files can be imported but the current transport/timeline preview is limited to 64 seconds.
- PCM is held in native memory only for the current app session. Project save/load does not yet persist or restore imported audio buffers.
- Recording still writes M4A and is not yet routed into the PCM playback engine.
- This is a first playback implementation; it has not been built or tested on a physical Android device in this environment.

## Integration
- `core/audio/src/main/cpp/native_audio.cpp` replaces the test oscillator with a PCM mixer while retaining the Oboe output stream.
- `NativeAudioEngine.kt` exposes PCM loading, start-position, and track-clear methods.
- `WavPcmDecoder.kt` is new.
- `MainActivity.kt` connects the file picker, selected track, waveform preview and transport.

## Verification
- ZIP integrity and JNI/Kotlin symbol-name consistency checked.
- Full Android Gradle/NDK build and device playback test still required.


> Update Stage 3.4: imported WAV assets are now copied into app-private storage and are referenced by the project session file. See `STAGE3-4-PROJECT-PERSISTENCE.md`.
