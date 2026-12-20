# Rollbook

An offline Android light meter, roll log and light planner for film photography. Kotlin, Jetpack Compose, Room. No backend, no accounts.

The design doc and mockups live outside this repo; the MVP plan is in the project's plan doc.

## Modules

| Module | What it holds |
| --- | --- |
| `:core` | Pure Kotlin: models, exposure maths (`exposure/`), roll pack writers (`export/`). Unit-tested on the JVM. |
| `:data` | Room database, repositories, the built-in film stock list (`assets/film_stocks.json`), DataStore settings. |
| `:app` | Compose UI in the Helios theme, navigation, CameraX metering. |

## Build

```
./gradlew :core:test          # exposure and export tests, no Android needed
./gradlew :app:assembleDebug  # APK in app/build/outputs/apk/debug/
```

Every push and pull request builds a debug APK on GitHub Actions; download it from the run's artifacts and sideload it.

## Status

- [x] Step 1: skeleton (modules, Helios theme, fonts, tab bar, placeholder screens)
- [x] Step 2: exposure core with tests
- [ ] Step 3: meter screen
- [ ] Step 4: rolls, New roll, Slate, Library
- [ ] Step 5: logging and the Roll screen
- [ ] Step 6: roll pack export

Fonts: PT Sans Narrow and Newsreader, both under the SIL Open Font License (see `licenses/`).
