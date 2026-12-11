# MeshCore Chess

A standalone desktop client (macOS, Windows, Linux) to play chess between two players over MeshCore direct
messages, through a companion radio connected by Bluetooth. The common MeshApp rules (`../CLAUDE.md`) apply.

- **Protocol:** [docs/protocol.md](docs/protocol.md) is the reference for every message, size, retry and failure
  case. If in doubt, follow it; if it is wrong, say so and propose a change, don't work around it.
- **Stories:** Linear, workspace "meshcorechess", project "MeshCore Chess v1", team MES. Story *n* = MES-*(n+1)*.
  Reference copy in [docs/stories.md](docs/stories.md).

## Stack

Java 17 (toolchain), Gradle wrapper (`./gradlew`), chesslib (rules), SimpleJavaBLE (Bluetooth), Swing (UI),
JUnit 5 + Cucumber-JVM. Android: Kotlin, Jetpack Compose, Android Gradle Plugin, Robolectric (tests).

## Modules

- `core`: the game, protocol, codec, client and saved-game and log formats, in plain Java with chesslib only. Shared
  by every app. It must not use Swing, AWT, Android or a Bluetooth library (`CoreBoundaryTest`); the apps plug in
  through `RadioLink`, `Scheduler`, `GameStore` and `Log`. Anything an app needs to decide about the game goes here,
  with a scenario, so the apps stay thin.
- `desktop`: the Swing window, SimpleJavaBLE, the app folder and the installers.
- `android`: the Android app (Kotlin, Compose; Android 8.0 and later). Included only where an Android SDK is found
  (`ANDROID_HOME`, or `sdk.dir` in `local.properties`), so the rest builds with Java alone. Its debug build carries a
  demo on `core`'s fakes (both players on one phone, a switch between them); the release build does not. The screen
  draws what `core` decides: `Client.summary`, `Client.actions`, `MoveInput`; the desktop window uses the same.
  Bluetooth too: `core` has the link (`BleRadioLink`) and the scan rules (`Radios`); each app supplies only a
  `BlePeripheral` and a scanner over its own Bluetooth API.
- `core` must run on Android 8.0: `./gradlew test` checks its calls against Android API 26 with desugaring (Animal
  Sniffer). Use `Bytes` for hex and byte ranges; records are fine (Android's build rewrites them).
- `specs/`, `packaging/` and `docs/` stay at the top, shared. Tests run from the top folder.

## Build and test

- `./gradlew test` runs everything, in every module: scenarios, codec tables, integration and unit tests.
- `./gradlew run` starts the client: it scans for the radio over Bluetooth (listening only), then the game window.
  Saved games and the log go to the app folder (`AppFolder`).
- `./gradlew packageApp` builds an installer for the system it runs on (`build/installer`).
- `./gradlew radioTest -Pradio=...` runs the `@radio` tests on the owner's radio; `-Psend=yes -Pcontact=...` also
  transmits (3 messages). Only the owner runs it.
- `./gradlew demo` opens two client windows playing each other over fake radios, with a control window; no real
  radio is used. Before a release, go through `docs/manual-checklist.md` with it.
- `./gradlew screenshots` saves the README's pictures in `docs/screenshots` (fake radios, fictional names); run it
  after a visible change to the window.
- `./gradlew :android:assembleDebug` builds the Android app with its demo (`android/build/outputs/apk/debug`);
  install it on the emulator with `adb install -r` on that APK. The Android unit tests (Robolectric, on its Android
  34 sandbox, which runs on Java 17) are part of `./gradlew test`.
- `./gradlew :android:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.radio=...` runs the
  Android real-radio test on the owner's phone (USB) and radio; nothing is transmitted. Only the owner runs it.
- Real-radio tests are tagged `@radio` and excluded; only the owner runs them.

## Tests

- **Scenarios:** `specs/scenarios/*.feature` (Gherkin). They describe what the player sees and what goes on air,
  never Java classes. Step definitions in `core/src/test/java/meshcorechess/steps` are the only adapter.
- **Integration:** `core/src/test/java/meshcorechess/integration`, the real client against the fake radio.
- **Test doubles:** `core/src/testFixtures/java/meshcorechess/fake` (Gradle test fixtures, used by every module's
  tests): `FakeRadio` (companion firmware at the frame level, each
  behaviour cited from `../firmware`), `SimulatedMesh` (air log with sizes on air), `VirtualScheduler` (virtual
  clock: no sleeps in tests). The fake's frame encoder is written from the firmware, separately from the client's
  codec.
- **Codec tables:** `specs/codec/*.md`. `frames.md` holds rows copied unchanged from MeshMac (a test checks they
  still match); rows MeshMac does not have go in `frames-local.md`. Never edit another app (MeshMac, `../firmware`)
  from this project, not even its tables.
- Test-first, one test at a time: write it, run it and **see it fail for the right reason**, write the minimum
  code, see it pass, refactor.
- `specs/` and existing tests are the owner's contract: changes need the owner's explicit OK and go in their own
  commits. New scenarios follow the text agreed in the Linear story.

## Code

- All client work runs on the `Scheduler` (one task at a time, no locks). Time comes only from the scheduler.
- `RadioLink` is the only seam to the radio.
- Contacts' names and keys stay in memory. Saved games keep only the opponent's 6-byte key prefix. Logs are readable
  ("date time TOPIC words") and may show moves (owner's decision, MES-19), never node names, keys or chat text; this
  project's exception to the shared rule on logs.
