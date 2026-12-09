# DaveCraft – Oboe + JNI fix

Aceasta este o arhivă de integrare pentru modulul `:core:audio`, nu proiectul Android complet.

## 1. Copiere
Copiază folderul `core/audio` peste modulul existent, păstrând celelalte fișiere ale proiectului dacă ai cod suplimentar.

## 2. Verifică `settings.gradle.kts`
Asigură-te că modulul este inclus:

```kotlin
include(":app")
include(":core:audio")
```

## 3. Verifică `app/build.gradle.kts`
În blocul `dependencies` trebuie să existe:

```kotlin
implementation(project(":core:audio"))
```

## 4. Important despre JNI
Kotlin declară `startTone()` și `stopTone()` în `companion object` cu `@JvmStatic`.
De aceea implementările JNI primesc `jclass` ca al doilea parametru.
Numele pachetului/clasei trebuie să rămână exact:
`com.davecraft.core.audio.NativeAudioEngine`.

## 5. Rezolvarea CMake / Oboe
În `core/audio/build.gradle.kts` sunt activate:
- `buildFeatures { prefab = true }`
- `implementation("com.google.oboe:oboe:1.11.0")`
- configurarea CMake din `src/main/cpp/CMakeLists.txt`

Nu muta dependența Oboe doar în modulul `app`: ea trebuie declarată în modulul Android care execută CMake.

## 6. Compilare
Din directorul rădăcină al proiectului:

```powershell
.\gradlew --stop
.\gradlew clean
.\gradlew --refresh-dependencies
.\gradlew :core:audio:assembleDebug
.\gradlew :app:assembleDebug
```

Dacă Gradle nu găsește `com.google.oboe:oboe:1.11.0`, verifică să existe `google()` în `dependencyResolutionManagement.repositories` din `settings.gradle.kts` sau în `allprojects.repositories`, în funcție de structura proiectului.

## 7. Limitări
Acesta este un test de ton sinusoidal 440 Hz, nu încă motorul DAW complet.
Codul sincronizează operațiile start/stop cu `std::mutex`; callback-ul audio nu ia mutex.
Testarea finală trebuie făcută pe dispozitiv Android real. Arhiva nu pretinde că proiectul a fost compilat pe calculatorul utilizatorului.
