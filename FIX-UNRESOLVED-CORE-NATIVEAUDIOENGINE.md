# DaveCraft – fix NativeAudioEngine

Am adăugat modulul Android Library `:core:audio`, clasa
`com.davecraft.core.audio.NativeAudioEngine` și dependența proiectului în `:app`.

Modificări:
- `settings.gradle.kts`: include `:core:audio`.
- `build.gradle.kts`: declară pluginul Android Library.
- `app/build.gradle.kts`: adaugă `implementation(project(":core:audio"))`.
- `core/audio/build.gradle.kts`: Kotlin/JVM 17, CMake și Prefab.
- `NativeAudioEngine.kt`: metodele `startTone()` și `stopTone()`.
- `native-lib.cpp`: ton de test 440 Hz prin Oboe.

## Observație despre arhiva primită
Arhiva încărcată conținea `app/src/main/java/com/davecraft/studio/MainActivity.kt`
și namespace `com.davecraft.studio`; nu conținea `com.davecraft.app`,
`NativeAudioEngine` sau `core:audio`. Am adăugat modulul lipsă în arhiva primită.
Dacă Android Studio deschide un alt director/proiect, deschide proiectul extras
 din acest ZIP sau transferă modificările în proiectul activ.

După extragere, sincronizează Gradle și rulează `gradlew :app:assembleDebug`.
Arhiva a fost verificată structural și ZIP-ul este valid; compilarea Android/NDK
nu a putut fi executată în acest mediu. Prima sincronizare va descărca Oboe 1.11.0
și componentele CMake/NDK necesare.
