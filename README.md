# MeshCore Chess

Play chess with another person over [MeshCore](https://github.com/meshcore-dev/MeshCore) direct messages, from a
desktop computer (macOS, Windows, Linux) connected by Bluetooth to a MeshCore companion radio.

Each move is one short text message (22 bytes on air). The client retries, resends when the opponent is heard again,
keeps games across restarts and radio reboots, and resynchronises boards that differ. The full message format and
every failure case are in [docs/protocol.md](docs/protocol.md).

**Status:** complete against simulated radios; not yet tried on real hardware.

## Use

You need Java 17; Gradle downloads one if it finds none and a companion radio with firmware 1.10 or later. Disconnect the
phone app from the radio first: it accepts one Bluetooth client at a time.

```
./gradlew run          # find the radio over Bluetooth, then play
./gradlew demo         # two players on simulated radios, nothing transmitted
./gradlew packageApp   # an installer for this system, with its own Java runtime
```

Saved games and a diagnostic log (Help > Show log) are kept in the system's usual app folder. They hold the
opponent's 6-byte key prefix and the moves, never names, keys or chat text.

## Tests

```
./gradlew test
```

Behaviour is described in plain-text scenarios (`specs/scenarios/*.feature`), run by Cucumber against the real client
and a simulated companion radio built from the firmware source. Byte layouts are in `specs/codec/`. Tests on a real
radio are separate (`./gradlew radioTest`, see `RealRadioTest`) and transmit only when asked.

## Licence

MIT, see [LICENSE](LICENSE). Libraries keep their own licences: chesslib (Apache-2.0) and SimpleJavaBLE, whose
releases up to 1.4.0 are under the Business Source License 1.1 (free for non-commercial use). The installers built by
`./gradlew packageApp` include SimpleJavaBLE.
