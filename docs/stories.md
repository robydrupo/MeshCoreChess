# MeshCore Chess: stories and tests

Tracked in Linear, project "MeshCore Chess v1": story *n* is issue MES-*(n+1)* (story 1 = MES-2 … story 26 =
MES-27). Linear is the place for status; this file is the reference copy.

Each story lists, test-first, in this order:

1. **Scenario**: the user-level behaviour, GIVEN/WHEN/THEN, black box. Lives in `specs/scenarios/*.feature`.
2. **Integration (fake radio)**: the same story run end to end through the real client code, the real companion
   codec and a fake radio, with the faults it must survive and what must be seen on air.
3. **Other tests**: codec-table rows and unit tests.

The protocol is in [protocol.md](protocol.md); section numbers (§) refer to it. No test here talks to a real radio
except where marked **[radio]**: those are run by hand and transmit as little as possible.

---

## Test architecture

```
 scenario (.feature)  ──▶  step definitions  ──▶  Player driver (what a player can see and do)
                                                        │
                                   ┌────────────────────┴────────────────────┐
                              client Rocca                              client Colle        ← real code
                         (game, session, codec)                    (game, session, codec)
                                   │ RadioLink: byte frames                  │
                              FakeRadio Rocca ◀──── SimulatedMesh ────▶ FakeRadio Colle      ← test double
                                                (air log, faults,
                                                 virtual clock)
```

- **RadioLink** is the only seam: `send(frame bytes)` and a callback for frames from the radio. The BLE version
  (SimpleJavaBLE) and the fake both implement it, so everything above it is the code that ships.
- **FakeRadio** behaves like the companion firmware at the frame level, with each behaviour cited from the firmware:
  `APP_START`, `DEVICE_QUERY`, contacts, `SEND_TXT_MSG` → `RESP_CODE_SENT` (expected ACK, `est_timeout`),
  `SEND_CONFIRMED`, the 16-frame offline queue (and its silent drop when full), `MSG_WAITING`, `SYNC_NEXT_MESSAGE`,
  `RESET_PATH`, `ERR_CODE_TABLE_FULL`, advert pushes, the packet-hash duplicate filter.
- **SimulatedMesh** carries packets between the fake radios and computes each packet's **size on air** with the
  firmware formula (§4.2). It records an **air log**: time, from, packet kind (DM, ACK, path return), route
  (flood/direct), attempt, bytes. Faults can be scripted: drop the next DM or ACK, delay, break the direct path,
  reboot a radio, fill a queue, cut BLE.
- **Virtual clock**: every timer in the client takes time from an injected clock. Tests advance it ("WHEN 25 hours
  pass") and run in milliseconds, with no sleeps.
- **Codec tables** (`specs/codec/*.md`): hex ↔ meaning with fictional data and a source column. The companion
  frames reuse the rows in `MeshMac/Specs/codec/frames.md`; the game messages get their own table.
- **Tools**: Java 21, Gradle, JUnit 5, Cucumber-JVM on the JUnit Platform. `./gradlew test` runs scenarios, codec
  tables and unit tests. Real-radio tests are tagged `@radio` and excluded by default.

A typical scenario reads like this:

```gherkin
Scenario: A move reaches the opponent in one small packet
  Given Rocca and Colle are playing game "Kq", Rocca is White
  When Rocca plays e2-e4
  Then Colle's board shows e2-e4 and it is Colle's turn
  And Rocca sees the move as "Delivered"
  And the air log shows exactly:
    | from  | kind | route  | bytes |
    | Rocca | DM   | direct | 22    |
    | Colle | ACK  | direct | 8     |
```

---

## Stories

Order = build order. Stories 1–3 are foundations; 4–14 are the protocol; 15–17 are the outside world.

### 1. Test harness: fake radio, simulated mesh, virtual clock

Scenario
- GIVEN a fake radio with contacts Rocca and Colle, WHEN the client connects, THEN it lists both contacts and the
  air log is empty.

Integration (fake radio)
- Connecting sends `APP_START`, `DEVICE_QUERY`, `GET_CONTACTS`, `GET_DEVICE_TIME` and nothing on air.

Other tests
- The fake radio's replies match the rows in `MeshMac/Specs/codec/frames.md` (same table, run against the fake).
- Air-log sizes: one-block DM = 22, `F` = 70, direct ACK = 8, multi-ACK = 9, flooded path return = 22 (+4 scoped).

### 2. Companion frame codec

Scenario: none (internal); covered by the codec table.

Integration: story 1's connection passes through the real codec.

Other tests
- Every row of `MeshMac/Specs/codec/frames.md` that the client uses: `SEND_TXT_MSG`, `SENT`, `SEND_CONFIRMED`,
  `CONTACT_MSG_RECV_V3`, `MSG_WAITING`, `SYNC_NEXT_MESSAGE`, `NO_MORE_MESSAGES`, `RESET_PATH`, `ERR`, `ADVERT`,
  contacts, device info.
- Unknown or short frames are rejected without crashing (unit).

### 3. Connect to the radio

Scenarios
- Client connects and shows the radio's contacts.
- Radio firmware too old (version code below the minimum we need) → "Radio firmware too old", no game possible.
- Another app is connected → "Radio busy (another app is connected)", retries the connection with backoff.

Integration
- Fake radio refuses the connection twice, then accepts: backoff 1 s, 2 s, then connected; nothing on air.

Other tests: backoff sequence (unit, virtual clock).

### 4. Game message codec and size guarantee

Scenario: moved to story 7 with the owner's OK (it needs two clients playing over the simulated mesh).

Other tests
- Codec table `specs/codec/game-messages.md`: one row per type, upper and lower case, with the hex of the text and
  its meaning (e.g. `~MKqABMc-3x` = move e2-e4, ply 1, game Kq, check 3x).
- Base64url digits, square numbering a1 = 0 … h8 = 63, ply wrap at 4096 (unit).
- Parser rejects anything not exactly matching a layout (so chat text is never taken for a move).

### 5. Game rules and the chain hash

Scenario: none on its own (story 7 covers it from the user's side).

Other tests
- Engine adapter over chesslib: legal moves, promotion, castling, en passant, endings (mate, stalemate,
  insufficient material, 50-move, threefold) (unit).
- Chain hash: `c0` and `c_n` values for a fixed move list as a codec-style table, so another language can check
  them.
- Full-board encoding (§3.5): round trip for known positions; side-to-move parity check.

### 6. Start a game

Scenarios
- Rocca invites Colle, Colle accepts, Rocca (White) moves first.
- Colle declines → Rocca sees "Declined".
- Invite expires after 24 h → Rocca's invite is closed; a late accept gets "Invite expired".
- Both invite each other at the same time → exactly one game starts, the same on both sides.
- Rocca invites Colle while they already play → "Busy".
- Colle's client speaks another protocol version → "Not compatible".
- Rocca's radio doesn't have Colle as a contact → Rocca can't invite (button disabled, with a reason).

Integration
- Air log for a normal start: `I` DM + ACK, `A` DM + ACK.
- `A` lost, accepter is Black: Rocca's nudge (`i`) brings back `A`.
- Same invite delivered twice (ACK lost): one dialog only.
- Rocca's client lost the game but Colle's still runs it: Rocca's invite gets `X b`, Rocca sees "Busy".
- The first move DM + ACK, and "`A` lost, accepter is White", moved to story 7 with the owner's OK.

Other tests: cross-invite tie rule (lower `GG`, then lower key prefix) (unit).

### 7. Play moves

Scenarios
- A move reaches the opponent; boards agree; turn passes.
- You can't move on the opponent's turn, nor play an illegal move.
- Checkmate, stalemate, insufficient material, 50-move, threefold: both sides show the same result with no extra
  message ("Checkmate, White/Black wins", "Draw by stalemate", "Draw by insufficient material", "Draw by the 50-move
  rule", "Draw by threefold repetition", agreed with the owner).
- States of my last move: Sending → Delivered → Seen (when the opponent moves).

Integration
- Air log: one DM and one ACK per ply, nothing while a player thinks (virtual clock advanced 1 h: no traffic).
- First message floods (in a real game, the invite), the path return brings back the ACK and the path, the next ones
  go direct.
- From story 6: the normal start's air log ends with the first move DM + ACK; `A` lost and the accepter is White:
  the first move alone starts the game on the inviter's side.
- From story 4: GIVEN any game, WHEN any message is sent, THEN its text is at most 11 bytes, except a full board
  which is exactly 54. A scripted 300-ply game (promotions, castling, en passant; draw offers are added with
  story 10) on the fake mesh:
  every DM in the air log is 22 bytes; the first and the last move are the same size.

Other tests: session state machine transitions (unit).

A received move that does not fit shows "Your board differs from Colle's"; recovery is story 12.

### 8. Reliable sending (retries)

Scenarios
- Nobody hears the move → after 4 tries "Not delivered" with a Retry button.
- The first try is lost, the second arrives → "Delivered", the opponent sees the move once.
- The direct path is broken → the last try floods and arrives; the next move uses the new path.

Integration
- Air log: attempts 0, 1, 2 direct, `RESET_PATH`, attempt 3 flood; then stop. Never attempt > 3.
- Every attempt has a different timestamp (no packet dropped as already seen).
- ACK of attempt 0 arrives after attempt 1 was sent → still "Delivered", no attempt 2.
- `ERR_CODE_TABLE_FULL` → same attempt repeated after 5 s, at most 3 times; a 4th refusal → "Not delivered"
  (owner's choice).
- (A draw offer made while a move is still sending waits for it: moved to story 10, where draw offers arrive.)

Other tests: retry timer schedule with `est_timeout` + 2 s (unit, virtual clock).

### 9. Receiving: duplicates, unknown games, chat

Scenarios
- The same move arrives twice → applied once, no reply.
- A move for a game I don't know → one "game not found" reply, then silence for an hour.
- A normal chat message from the opponent → shown in the chat panel, the game is not affected.
- Chat text that looks like a move but isn't valid → shown as chat.

Integration
- ACK lost so the move is retried: the opponent's air log shows two ACKs and no other traffic.
- `X GG u` rate limit: 3 stale moves in 10 minutes → one `X` on air.

Decisions (owner): a move for a finished game also gets one `X GG u` per hour (the `R` / `D a` exceptions come with
story 10); the client refuses chat over 160 bytes; the chat panel shows both sides, in memory only.

### 10. Resign, draw, abandon

Scenarios
- Rocca resigns → both see "Colle wins by resignation".
- Rocca offers a draw, Colle accepts → draw on both sides. Colle declines → game goes on. Colle moves instead →
  the offer lapses.
- Resign crosses a move on the air → both show the resignation (§6.2).
- Draw accept crosses a move → both show the draw.
- Rocca abandons → Colle is told; a later move from Colle gets "game not found".

Integration: crossings built with scripted delays so both messages are on air at the same time.
- From story 8: a draw offer made while a move is still sending waits for it (one message in flight per game).
- From story 7: the scripted 300-ply game gains draw offers; every DM is still 22 bytes.

Decisions (owner): abandon is `R` on air (the opponent sees the resignation); the abandoner's client removes the
game, so a move that crossed the `R` gets "game not found". A move that loses a crossing is shown on both sides as
"not counted". A message waiting behind one that ends "Not delivered" goes after Retry. Draw offers: either player,
either turn, one open offer, lapsing at the next move; a decline shows "Colle declined the draw".

### 11. Nudge

Scenarios (one per row of the table in §7.4)
- Opponent thinking → nudge → "Seen, Colle to move".
- My move was ACKed but dropped (Colle's queue full) → nudge delivers it.
- Colle's move never reached me → nudge brings it back.
- Colle gone → nudge "Not delivered".
- Nudge button only after 1 h of silence; at most one per 30 min.

Integration
- Fill Colle's fake offline queue with 16 DMs from others while Colle's app is closed: Rocca's move is ACKed and
  dropped, exactly as the firmware does. Nudge recovers it: air log = `m` DM + ACK, `K` DM + ACK.
- Nudge retried because its ACK was lost: Colle answers once, not twice.

Decisions (owner): "Seen, Colle to move" is a notice shown when a `K` confirms; the nudge's own delivery is the
state shown; the silence clock starts when my last message is delivered, any message from the opponent resets it,
and a nudge does not. "App closed" in the fake = the app's link drops; on reconnecting, the client reads the radio's
queue (§7.5).

### 12. Boards differ: full-state resync

Scenarios
- An illegal move arrives → board frozen, "Boards differ", nothing sent until the player chooses.
- The player asks for the opponent's board → both continue from it; repetition history note shown.
- Both ask at once → both end on the same board (§7.6 rule).
- The player resigns instead → game ends.

Integration
- Corrupt Colle's saved game between moves: the next message is caught by `CC`; `Q` + `F` on air (8 and 54
  bytes of text, 22 and 70 bytes on air).

Decisions (owner): `F` counts only after I asked with `Q`; a `Q` gets one `F` per 60 s. A frozen game refuses
moves, draw offers and nudges, and ignores moves that arrive; resign, abandon and ask-for-board stay. The client that
answers `Q` also goes on from the board it sent (chain `c_F`). Without saved games yet, the disagreement in tests
comes from a player's old install (a second radio with that player's key).

### 13. Radio connection lost and found

Scenarios
- BLE drops while thinking → reconnects, nothing lost.
- BLE drops while my move waits for its ACK → after reconnecting the move is resent once and "Delivered".
- Moves arrived while disconnected → applied in order after reconnecting.
- The radio rebooted → state recovered by nudge if needed.

Integration
- The `SEND_CONFIRMED` push is lost during the drop (the fake does not queue it, like the firmware).
- `SEND_TXT_MSG` written but `RESP_CODE_SENT` never seen → resent after reconnecting.

Decisions (owner): while the link is down the player sees "Reconnecting". `RadioLink.Events` gains `closed()`. A
message whose `SENT` reply was lost goes again with the same attempt number and a fresh timestamp (a reconnect does
not use up an attempt); one whose retry fell due during the drop goes on reconnect. The client does not set the
radio's clock after a restart (open item). The fake keeps contacts and paths across a restart (flash) and loses its
queue and ACK table (RAM).

### 14. Restart and saved games

Scenarios
- Close the client mid-game, reopen → same board, same turn, same pending state.
- Crash right after making a move → on restart the move is sent (write-ahead).
- Finished games can be reviewed, read-only.

Integration: kill the client between "saved" and "handed to the radio"; restart; air log shows the move once
delivered.

Other tests
- The saved file contains only the 6-byte key prefix of the opponent: no name, no full key, no path (privacy
  check over the file bytes, using the fake contacts' names and keys).
- Log lines contain no text, names or keys (same check over the log output).

Decisions (owner): saved games are versioned text files a person can read, one per game, through a `GameStore`
seam (tests: an in-memory store whose bytes outlive the client). The opponent is found again in the radio's
contacts by the saved 6-byte prefix after the first connection. A message still "Sending" resumes from its saved
attempt with a fresh timestamp; "Not delivered" stays so (Retry). A minimal `Log` seam (codes, sizes, timings);
after every scenario the saved files and log lines are checked for names and keys. Crash tests run the client in a
killable test process.

### 15. Opponent heard again

Scenarios
- My move is "Not delivered"; Colle's advert is heard → the move is resent once, automatically.
- Two adverts in 5 minutes → still one resend (10-minute limit).

Integration: the fake radio pushes `PUSH_CODE_ADVERT` for Colle's key; air log shows one new attempt sequence.

Decisions (owner): heard = the advert push for the opponent's key, or any text from them (game or chat), handled
first. The resend is what Retry does, at most once per 10 minutes per opponent; the limit is in memory only. The
fake pushes the advert for a known contact; the advert itself is not in the air log.

### 16. Basic UI

- Swing board, status line, contact picker, invite dialog, chat panel.
- The UI only talks to the same Player API the scenarios use, so the scenarios cover the logic; the UI itself is
  checked by hand with a short checklist (and a smoke test that the window opens headless-safe).

Decisions (owner): until Bluetooth (story 17), `./gradlew demo` is what runs: two windows on fake radios with a
control window (fast-forward, radio off/on, link drop, restart). The client runs on the Swing thread
(`SwingScheduler`); the window reads the client's state 5 times a second. Tests: a whole game played by clicking
two game panels (headless); a smoke test builds the window without showing it; `docs/manual-checklist.md`.

### 17. Real radio and packaging **[radio]**

- BLE link with SimpleJavaBLE on macOS, Windows, Linux: connect, contacts, one message to a contact of ours.
  Tagged `@radio`, run by hand, minimal transmissions, only with an explicit go.
- Confirm on air (§12): one-block size, ACK of a retried attempt, `est_timeout`.
- `jpackage` builds for the three systems.

  **Decisions (MES-18):** SimpleJavaBLE 1.4.0 (BUSL-1.1; 1.5.0+ is NCSL-1.0, check before upgrading), used only in
  `meshcorechess.ble` behind a small `BlePeripheral` seam. Writes with response (the radio's RX accepts only that).
  At start the app scans 5 s for "MeshCore-…" devices (the firmware's default Bluetooth name) and connects at once
  when there is exactly one; otherwise the player picks, optionally from all devices. Nothing about the radio is
  saved. Games and log in the system's app folder; log capped at 1 MB with one older copy. `./gradlew radioTest`:
  without `-Psend=yes` nothing goes on air; with it, 3 messages in all; block size only with a second radio
  (`-Plistener`). `./gradlew packageApp`: one installer per system, built on that system, unsigned.

### 18. Diagnostic log

- A readable log, "date time TOPIC words": app start (version, system, Java), link, every frame by name and size,
  each message sent (kind, game, ply, attempts, ACK wait, delivered or not), messages received, what the player did,
  games ending or frozen. Help > Show log opens its folder.
- Scenarios: `diagnostic-log.feature`. After every scenario: no names, no keys, no chat text in any log.

  **Decisions (MES-19):** moves may be logged (owner); names in results become "the opponent" / "the player"; chat
  only by its size. The first scenario starts a fresh game so e2-e4 is ply 1 (owner's fix). Protocol §11 and
  `CLAUDE.md` say moves may be logged.

### 19. After a game

- A finished game stays read-only until the player presses Close game (removed here, nothing sent).
- A rematch with the same player: inviting or accepting closes the finished game; the new game ID never equals the
  old one. One running game per opponent stays.
- Only people (contact type chat) are listed for invites.
- Scenarios: `after-a-game.feature`; integration `AfterGameTest`; window test in `PlayThroughTheWindowTest`.

  **Decisions (MES-20):** contacts of other types are dropped when read, so their messages are ignored like any
  unknown node's. Protocol §8.1 updated.

### 20. Shared core

- Gradle modules: `core` (plain Java: protocol, codec, client, games, rules, saved-game and log formats, the
  `RadioLink`, `Scheduler`, `GameStore` and `Log` seams; depends on chesslib only) and `desktop` (Swing,
  SimpleJavaBLE, app folder, jpackage). Nothing changes for players.
- The texts players read stay in `core`, so every app shows the same words.
- Tests: everything passes unchanged, only moved (own commit); a test fails when `core` uses `android.*`,
  `java.awt.*`, `javax.swing.*` or `org.simpleble.*`; `run`, `demo`, `screenshots`, `packageApp`, `radioTest` work
  as before.

  **Decisions (MES-21):** the fakes are `core`'s Gradle test fixtures, shared with `desktop`'s tests (and later
  Android's). Tests run from the top folder, so paths to `specs/` and `../MeshMac` are unchanged;
  `EngineBoundaryTest` now scans `core/src/main/java` (owner's OK). `CoreBoundaryTest` reads `core`'s compiled
  classes. The installer still comes out in `build/installer`. 304 tests and 55 scenarios in `core`, 11 in `desktop`.

### 21. Android app skeleton

- An `android` module (Kotlin, Compose, minimum Android 8.0) using only `core`'s public client interface.
- A demo mode against a simulated opponent on fake radios, nothing transmitted; the fakes are shared unchanged
  (moving them is a test change, own commit). A `Scheduler` on Android's main thread.
- Tests: `:android:assembleDebug` builds; a unit test of the Android scheduler; the demo by hand on the emulator.

  **Decisions (MES-22):** Gradle 9.6.1 and Android Gradle Plugin 9.5.3 (no recent plugin runs on Gradle 9.3.0);
  compileSdk 37.2 (the Compose BOM needs it), targetSdk 36, minSdk 26. The module is included only where an Android
  SDK is found. Animal Sniffer checks `core` against API 26 with desugaring: `HexFormat`, `writeBytes`,
  `Files.readString` and `StringBuilder.isEmpty` replaced (`Bytes`, tested); records allowed, as D8 rewrites them
  (seen in the APK). Robolectric runs its Android 34 sandbox (newer ones need Java 21). The demo's fakes are in the
  debug build only (none in the release APK); its screen is never skipped by Compose, which cannot watch the
  client's plain-Java state. The fakes themselves still use `HexFormat`, so the demo needs Android 14 or later.

### 22. Android game screen

- A touch board in portrait (turned round for Black, promotion choice) and the desktop window's parts: status,
  invitations, actions, chat, notices. No game logic in the screen; anything new goes into `core` with a scenario.
  First move the game description the desktop window builds (`GamePanel.describe`: "Against …, you play …", whose
  move, last move, not counted) into `core`, so both screens show the same words.
- Scenarios: `game-summary.feature` ("reads" is the summary; "sees" stays the notices and move state).

  **Decisions (MES-23):** three things moved from the desktop window into `core`, unchanged, and both screens use
  them: `Client.summary` (the lines the player reads), `Client.actions`/`act` with `Action.label` (which buttons,
  their words), and `MoveInput` (pick, drop, promotion; a promotion waits for `promote`, so a phone can ask in a
  dialog). Tests: the 3 scenarios, `ActionsTest`, `MoveInputTest`, and `GameScreenTest` (Robolectric: two phone
  screens on a tall test screen, a whole game, Accept and Decline, the board turned round, a promotion dialog; each
  went red when its part of the screen was broken). The demo shows Rocca or Colle with a switch, so one phone plays
  both sides; Colle no longer accepts by itself. The fakes use their own `FakeHex` (owner's OK) and the Android 8 check
  covers them, so the demo runs on every supported Android.
- Tests: a whole game by tapping two screens against the fake radios; the manual checklist on the emulator.

### 23. Android Bluetooth **[radio]**

- Permissions with an explanation; a listening-only scan ("MeshCore-…" first, all devices on request, connect at once
  to a single radio); a `RadioLink` over Android's Bluetooth (Nordic UART, RX written with response, MTU, one GATT
  operation at a time, a drop reported once). Nothing about the radio saved.
- Tests: link unit tests behind a seam, as `BleRadioLinkTest`; a tagged test on the owner's phone and radio,
  transmitting nothing unless the owner says so.

  **Decisions (MES-24):** the link logic is shared: `BleRadioLink`, `BlePeripheral` and their test moved into `core`
  (owner's OK), and so did the scan rules (`Radios`: which devices are shown, when to connect at once), which the
  desktop now uses too. Android adds `AndroidBlePeripheral` (each GATT step waits for Android's answer with a time
  limit; a refusal, failure, timeout or drop fails it; asks for 185-byte packets) behind a seam (`GattPort`), and
  thin `AndroidGattPort` and `AndroidRadioScanner` over Android's API, checked on a phone. Permissions: nearby
  devices on Android 12+, declared never for location; location on 8 to 11, which Android needs there to scan. The
  debug build offers its demo or a real radio; the release goes to the radio. Games are saved in the app's private
  storage, the log goes to Android's log. Tests: `AndroidBlePeripheralTest`, `RadiosTest`, `RadioChooserTest`,
  `AppStartTest`; on the emulator, the permission prompt and an empty scan. The hardware test (`RealRadioTest` in
  `android/src/androidTest`) waits for the owner's phone: it transmits nothing, and there is no sending test on
  Android (desktop's covers §12).

### 24. Android background and notifications

- The owner chooses at the start: a foreground service keeping the link open, or catching up when the app opens.
- Notifications for your move, invitations and game endings; no names or chat on the lock screen unless allowed.
  Saved games in the app's private storage, same format as desktop.
- Tests: scenarios for anything new in `core`; by hand on a locked phone.

### 25. Android release

- A signed release APK (key kept out of the repo, how to supply it documented); sharing the log file; README and
  phone screenshots; the manual checklist for the phone; licences of every Android dependency checked.

### 26. Desktop window fixes

- The invitation row hides the Decline button; the window opens too small for the chat and notices.
- Tests: window tests that Decline is visible and works, and that chat and notices show a few lines at the opening
  size; `./gradlew screenshots` without enlarging the window, pictures made again.

  **Decisions (MES-27):** an invitation is two lines (the text, then Accept and Decline side by side), and the New
  game box gives each row its own height. The side column is as tall as its parts: the window opens at about
  834 x 635 (before connecting), within a 768 px screen. When an invitation arrives the window keeps its size, and
  only chat and notices give up room, never below 3 lines each. `WindowLayoutTest` lays the panel out headless at
  the opening size, before and after the invitation (Swing caches layout sizes, and `validate()` does nothing
  without a screen, so the test clears them, as a change does on screen); its first versions passed on a broken
  layout, and were tightened in their own commits. Two invitations at once would push notices below the window.
