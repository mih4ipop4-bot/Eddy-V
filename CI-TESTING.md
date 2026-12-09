# DaveCraft — Testare automată (CI)

Workflow-ul GitHub Actions este `.github/workflows/android-ci.yml` și rulează
la fiecare push / PR pe `main`, plus manual din tab-ul Actions
(`workflow_dispatch`).

## Ce verifică CI-ul

| Job | Ce face | Unde vezi rezultatul |
|---|---|---|
| `build-and-test` | `gradle :app:assembleDebug`, teste unitare JVM (`:app:testDebugUnitTest`), Android Lint (doar raport, nu pică build-ul) | Tab Actions → run → artifact `app-debug-apk` (APK-ul) și `test-lint-reports` |
| `emulator-smoke` | Pornește un emulator Pixel 6, API 34, instalează APK-ul, lansează `com.davecraft.studio/.MainActivity`, așteaptă 15 s, verifică că procesul e viu și că nu există `FATAL EXCEPTION` în logcat, face screenshot | Artifact `emulator-smoke-evidence`: `smoke-screenshot.png`, `logcat.txt`, `app_pid.txt` |

## Ce NU verifică CI-ul

- **Cum se aude.** Emulatorul rulează cu `-no-audio`, deci EQ, compresor,
  reverb și delay nu pot fi validate cu urechea. Verificarea sunetului
  rămâne pe telefon real — vezi pașii de test din
  `STAGE4-MIXER-DSP-AUTOMATION.md`.
- **Performanța audio / latența** pe dispozitiv real și comportamentul Oboe
  cu microfonul / căști.

## De ce nu se folosește `./gradlew`

Repo-ul nu are încă scriptul `gradlew` (doar
`gradle/wrapper/gradle-wrapper.properties`, Gradle 8.13). Workflow-ul
instalează Gradle 8.13 explicit prin `gradle/actions/setup-gradle`.
Dacă se adaugă `gradlew` mai târziu, pașii `gradle ...` se pot înlocui cu
`./gradlew ...`.

## Rulare locală (aceleași comenzi ca în CI)

```bash
gradle :app:assembleDebug
gradle :app:testDebugUnitTest
gradle :app:lintDebug
```

Necesar local: JDK 17, Android SDK cu platform 36, build-tools 36.0.0,
CMake 3.22.1 și NDK 27.2.12479018.

## Dacă CI-ul pică

1. Deschide run-ul în tab-ul Actions și citește primul pas roșu.
2. `assembleDebug` pică → eroare de compilare Kotlin/C++/CMake; logul
   `--stacktrace` arată fișierul și linia.
3. `testDebugUnitTest` pică → vezi artifact-ul `test-lint-reports`
   (raport HTML cu testul picat).
4. `emulator-smoke` pică → descarcă `emulator-smoke-evidence`, uită-te la
   `smoke-screenshot.png` (ce se vedea pe ecran) și caută `FATAL EXCEPTION`
   în `logcat.txt`.
