# MeshCore Chess: game protocol

How two MeshCore Chess clients play a game over MeshCore direct messages: what they send, how big each message is,
and what happens when things go wrong.

Firmware facts below are from `firmware/` at commit 0ec90837 (2026-12-10) unless stated otherwise. Names in examples
are fictional: the two players' radios are **Rocca** and **Colle**.

Status: **draft v1**, nothing implemented yet. Rows marked *(to confirm on radio)* have been read in the firmware
source but not yet seen on a real radio.

---

## 1. Goals

1. **Few packets.** One mesh message per chess move, nothing else in the normal case.
2. **Constant size.** Every message has a fixed maximum size that does not depend on how long the game has been
   going. All normal messages fit in **one AES block** on air.
3. **Both sides agree.** Every message carries the move number and a checksum of the whole game so far, so a
   difference between the two boards is detected at the next message, never silently carried on.
4. **Safe to repeat.** Any message can be received twice (or ten times) without changing the result. Recovery from
   almost every failure is "send your last message again".
5. **No automatic chatter.** The client never transmits on its own except for a bounded number of retries of a
   message the player made. Everything else (nudges, resync) is a player action or a reply to the opponent.

---

## 2. What MeshCore gives us (and what it does not)

| Fact | Consequence for us | Source |
|---|---|---|
| A direct message is sent with `CMD_SEND_TXT_MSG` (2): `[02, txt_type, attempt, timestamp u32 LE, pubkey prefix 6 B, text…]`. | We use `txt_type` = 0 (plain), so the firmware produces an ACK. | `MyMesh.cpp:1117-1160` |
| The radio replies `RESP_CODE_SENT` (6): `[06, flood?, expected_ack u32, est_timeout_ms u32]`. | We keep `expected_ack` per attempt and wait `est_timeout`. | `MyMesh.cpp:1157-1161` |
| When the other radio's ACK arrives: push `PUSH_CODE_SEND_CONFIRMED` (0x82) `[82, ack u32, round_trip_ms u32]`. | This is our "delivered" signal. It is **not** queued: if BLE is down at that moment it is lost. | `MyMesh.cpp:404-425` |
| The ACK proves the **other radio** decrypted the message. It does not prove their **app** saw it. | We need an app-level confirmation too (section 5). | `BaseChatMesh.cpp:249-267` |
| The receiver's radio stores the message in an offline queue of **16 frames** (RAM). If the queue is full and holds no channel messages, **the new message is dropped, but the ACK has already been sent**. A reboot also empties the queue. | "Delivered" can still mean "lost". The waiting player needs a way to ask (section 7.4). | `MyMesh.cpp:225-245`, `MyMesh.h:61-62`, `BaseChatMesh.cpp:251-267` |
| Text is limited to **160 bytes** and must be valid UTF-8; the receiver uses `strlen`, so no 0x00 bytes. | Our messages are plain ASCII. | `BaseChatMesh.h:8`, `BaseChatMesh.cpp:244-253`, `MyMesh.cpp:448` |
| The encrypted part is `timestamp(4) + flags(1) + text`, zero-padded to **16-byte blocks**, plus a 2-byte MAC. | Text of **≤ 11 bytes costs exactly one block**. 12–27 bytes cost two. | `BaseChatMesh.cpp:463-483`, `Utils.cpp:107-145` |
| `attempt` > 3 appends 2 extra bytes (a NUL and the attempt number). | We never use `attempt` > 3, so an 11-byte text stays in one block. | `BaseChatMesh.cpp:466, 476-479` |
| The expected ACK is SHA-256(timestamp, flags incl. `attempt & 3`, text, sender key)[0..4]. | Each attempt has its own ACK value; an ACK for an earlier attempt still proves delivery. | `BaseChatMesh.cpp:473`, `:255` |
| Repeaters and the receiver drop a packet whose hash (type + payload) they have already seen. | A resend with the **same timestamp, attempt and text is silently dropped**. Every transmission uses a fresh timestamp. | `Mesh.cpp:94-142`, `Packet.cpp:41-50` |
| A retry with a different `attempt` is a new packet: if the first one did arrive, the receiving app gets the message **twice**. | The receiver ignores duplicates (section 6). | as above |
| No known path → the radio floods (scoped to the default region if one is set); the reply carries the path back and later messages go direct. `CMD_RESET_PATH` (13, full 32-byte key) forgets the path. | When direct retries fail, the last retry resets the path and floods. | `BaseChatMesh.cpp:485-502, 260-264`, `MyMesh.cpp:1308-1313` |
| Both radios must have each other as **contacts**, otherwise the message cannot be decrypted and no ACK comes back. | A precondition to start a game; the client checks the contact list and says so. | `Mesh.cpp:147-186` |
| `PUSH_CODE_ADVERT` (0x80) `[80, pubkey 32 B]` arrives when a known contact's advert is heard. | A free "the opponent is back" signal: no airtime of ours is used. | `MyMesh.cpp:359-367` |

---

## 3. Message format

Every game message is one direct message, plain ASCII text, starting with `~`. Anything that does not parse as a
game message is ordinary chat and is shown in the chat panel.

### 3.1 Alphabet

Numbers are written in **base64url** digits, most significant first:

```
ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_
value 0 ........................................................ 63
```

- 1 digit = 0–63, 2 digits = 0–4095.
- A **square** is one digit: a1 = 0, b1 = 1, … h1 = 7, a2 = 8, … h8 = 63.

### 3.2 Common fields

| Field | Size | Meaning |
|---|---|---|
| `~` | 1 | Marks a game message. |
| `T` | 1 | Message type (table below). **Upper case** = normal. **Lower case** = the same message, plus "please confirm" (section 7.4). |
| `GG` | 2 | Game ID, 12 random bits chosen by the inviter. Together with the opponent's key it identifies the game. |
| `SS` | 2 | Ply number, mod 4096. Ply 0 = start position, ply 1 = White's first move. |
| `CC` | 2 | Top 12 bits of the **game chain hash** after this message (section 3.4). |

### 3.3 Message types

| Type | Layout | Text bytes | Meaning |
|---|---|---|---|
| `I` invite | `~I GG col ver` | 6 | Invite to a new game. `col` = `w`/`b`, the colour the **inviter** plays. `ver` = protocol version (`A` = 1). |
| `A` accept | `~A GG ver` | 5 | Invitee accepts. |
| `X` close | `~X GG why` | 5 | Ends an invite or rejects a message. `why`: `d` declined, `c` invite cancelled, `v` version not supported, `u` unknown or finished game, `b` busy (a game with you is already running). |
| `M` move | `~M GG SS from to pro CC` | 11 | A move. `SS` is the ply this move makes. `pro` = `q`/`r`/`b`/`n` for promotion, `-` otherwise. |
| `D` draw | `~D GG SS act CC` | 9 | `act`: `o` offer, `a` accept, `d` decline. `SS` = current ply. |
| `R` resign | `~R GG SS CC` | 8 | Sender resigns at ply `SS`. Also used to abandon a game. |
| `K` status | `~K GG SS CC` | 8 | "I am at ply `SS` with chain `CC`." Only ever sent as a **reply** to a lower-case message. |
| `Q` full state request | `~Q GG SS CC` | 8 | "Our boards differ; send me yours." Sent only after the player confirms. |
| `F` full state | `~F GG SS board CC` | 54 | The whole position in a fixed 46-digit field (section 3.5). Only sent as a reply to `Q`. |

Spaces in the layouts are for reading only; they are not sent. Example move, White plays e2–e4 as ply 1 in game
`Kq`, chain check `3x`: `~MKqABMc-3x` (e2 = 12 = `M`, e4 = 28 = `c`; ply 1 = `AB`).

### 3.4 Game chain hash

Both clients keep a 32-byte running hash of the game. It changes only with moves and full-state resets:

```
c0     = SHA-256( "MCC1" | GG | col )                       col = inviter's colour, ASCII
c_n    = SHA-256( c_{n-1} | move )                          move = the 3 ASCII chars  from to pro
c_F    = SHA-256( "MCCF" | GG | SS | board )                after a full-state reset (46 ASCII chars)
CC     = first 12 bits of the current hash, as 2 digits     (byte0 << 4) | (byte1 >> 4)
```

`GG`, `SS`, `move` and `board` are hashed as the ASCII characters sent on air: for e2-e4, `move` is `Mc-`. `col` is
`w` or `b`. `|` means plain concatenation, no separators.

Because each hash includes the previous one, `CC` covers **the whole history**, not just the position: two clients
that agree on `SS` and `CC` have played the same game. The chance that two different histories share a `CC` is 1 in
4096 per message, and a difference that slips through is caught at the next message with probability 4095/4096.

### 3.5 Full-state board (`F`)

46 digits = 276 bits, fixed:

| Bits | Content |
|---|---|
| 256 | 64 squares a1…h8, 4 bits each: 0 empty; 1–6 white P N B R Q K; 9–14 black p n b r q k. |
| 1 | Side to move (0 white, 1 black). Must match `SS` parity; checked. |
| 4 | Castling rights K Q k q. |
| 4 | En-passant file: 0 none, 1–8 = a–h. |
| 8 | Half-move clock (50/75-move rule). |
| 3 | Zero padding. |

What is lost in a full-state reset: the move list before it, so **threefold repetition** only counts positions from
the reset onwards. The client says so on screen.

---

## 4. Sizes

### 4.1 Text and frames

| Message | Text | Encrypted block(s) | BLE frame app→radio (`13 + text`) | BLE frame radio→app (`16 + text`, V3) |
|---|---|---|---|---|
| `I` | 6 | 1 (16 B) | 19 | 22 |
| `A`, `X` | 5 | 1 | 18 | 21 |
| `M` | 11 | 1 | 24 | 27 |
| `D` | 9 | 1 | 22 | 25 |
| `R`, `K`, `Q` | 8 | 1 | 21 | 24 |
| `F` | 54 | 4 (64 B) | 67 | 70 |

All are well under the 176-byte frame limit (`BaseSerialInterface.h:5`). Encrypted size = `16 × ceil((5 + text) / 16)`.

### 4.2 On air

A direct-message packet is `header 1 + [transport codes 4, only on a region-scoped flood] + path_len 1 + path +
dest hash 1 + src hash 1 + MAC 2 + encrypted` (`Packet.cpp:37-63`, `Mesh.cpp:488-510`).

| Packet | Bytes on air (`p` = path bytes) | When |
|---|---|---|
| Game message, one block (all but `F`) | **22 + p** (+4 if region-scoped flood) | every move |
| `F` full state | 70 + p (+4) | only after a disagreement |
| ACK, direct | 8 + p | every delivered message |
| Extra ACK, if the receiver has `multi_acks` on | 9 + p | same, sent 300 ms earlier |
| ACK on a flooded message (path return, carries the path and the ACK) | 22 + p (+4), up to 8 path bytes inside | first message, or after a path reset |

`p` is the path: 0 for neighbours, up to 1–3 bytes per hop depending on the path hash mode. It depends on the route,
**never on the game**.

### 4.3 The game cannot make messages grow

- Every field has a fixed width; the only counter, `SS`, is 2 digits and wraps at 4096 (section 6.3).
- The checksum is a hash of fixed size, not the move list.
- Nothing is ever appended to a message (no move history, no piggy-backed acks).
- `F` is a fixed 46-digit board, not a FEN or a PGN.

Cost of a normal 40-move game (80 plies) on a direct path: 80 game messages of 22 + p bytes and 80 ACKs of 8 + p
bytes, plus the `I` and `A` at the start. The 1st move costs the same as the 80th.

---

## 5. Confirmation levels

The player sees one of these states for the last message they sent:

| State | Meaning | Proof |
|---|---|---|
| **Sending** | Handed to the radio, waiting for the ACK. | `RESP_CODE_SENT` received |
| **Delivered** | The opponent's radio has it. | `PUSH_CODE_SEND_CONFIRMED` for any attempt of this message |
| **Seen** | The opponent's client processed it. | Any later message from the opponent with `SS`/`CC` that includes it (normally their next move; or a `K`) |
| **Not delivered** | All retries ran out without an ACK. | Section 7.1 |

There is **no separate application ACK**: the opponent's next move is the confirmation of mine. This works because
chess alternates strictly, so only one side has something new to say at any time.

---

## 6. Receiving: one set of rules

For a message from contact *P* about game `GG`, with local ply *L* and chain *c*:

1. **Unknown game** (no game `GG` with *P*): an `I` starts an invite (section 8.1); anything else gets one `X GG u`
   reply, at most once per game per hour, then is ignored.
2. **Game over** (locally finished): reply `X GG u` at most once per hour; ignore. Exception: `R`, `D a` and moves
   that decide the result, see 6.2.
3. **`M`:**
   - `SS = L+1`, the opponent is to move, move is legal, chain after applying = `CC` → **apply it**.
   - `SS ≤ L` and the move equals the one already recorded at `SS` → **duplicate, ignore** (it was a retry).
   - `SS ≤ L` but a different move, or `SS = L+1` with an illegal move, or chain mismatch → **out of sync**
     (section 7.6).
   - `SS > L+1` → we are behind (lost local state): **out of sync**.
4. **`D`, `R`:** apply if `SS ≤ L+1` according to 6.2; duplicates are harmless (same result).
5. **`K`:** compare with local state: equal → mark my last message as **seen**; peer one behind → they lost my last
   message, resend it once (section 7.4); anything else → **out of sync**.
6. **Lower-case** message: first handle it like the upper-case one, then reply once (section 7.4).

### 6.1 Duplicates

Duplicates come from retries whose earlier attempt did arrive (the ACK was lost), and from nudges. Rules 3–5 make
every message **idempotent**: processing it twice is the same as processing it once. An upper-case duplicate never
causes a reply, so a lost ACK never causes a second round of messages.

### 6.2 Messages that cross on the air

Both players can send at the same time only in these cases; the rule is always **the event with the lower ply
wins**, and both clients apply the same rule, so they end with the same result:

| Crossing | Result |
|---|---|
| I resign at ply *s* while the opponent's move *s+1* is on its way | Resignation stands; move *s+1* is void (shown but not counted). |
| Opponent accepts my draw offer (`D a`, ply *s*) while my move *s+1* is on its way | Draw stands; my move *s+1* is void. |
| I offer a draw at *s* and the opponent moves *s+1* | The move is an implicit decline. A `D a` whose `SS` ≠ the offer's `SS` is invalid and ignored. |
| Both resign | The lower `SS` resigned first. Equal `SS`: the player who was **to move** at `SS` is recorded as resigning. |
| Both send `I` to each other | Section 8.1. |

### 6.3 Ply wrap

`SS` is ply mod 4096. The client compares plies within ±2048 of its own, so wrap-around is invisible. (FIDE's
75-move rule makes games past 4096 plies practically impossible anyway, but the code does not rely on it.)

---

## 7. Sending, retries and recovery

### 7.1 Sending one message

```
attempt 0 ─ send ─ wait est_timeout + 2 s ─┐ no ACK
attempt 1 ─ send ─ wait ───────────────────┤ no ACK
attempt 2 ─ send ─ wait ───────────────────┤ no ACK
CMD_RESET_PATH, attempt 3 (flood) ─ wait ──┘ no ACK  → "Not delivered"
```

- Each attempt uses a **fresh timestamp** (strictly increasing, radio time), so no copy is dropped as already seen.
- If the contact had no path, attempts 0–2 already flood; attempt 3 then skips the reset.
- An ACK for **any** attempt of this message means delivered; later ACKs are ignored.
- `RESP_CODE_ERR` (e.g. `ERR_CODE_TABLE_FULL`) → wait 5 s and repeat the same attempt, at most 3 times.
- At most **one message in flight per game**. A second one (e.g. a draw offer while a move is still sending) waits.
- Worst case for one move: 4 transmissions by us.

### 7.2 After "Not delivered"

No automatic retry loop. The client resends the pending message (as a new attempt sequence) only when:

- the player presses **Retry**, or
- the opponent is **heard** (an advert push for their key, or any message from them), at most once per 10 minutes.

### 7.3 Before sending: write-ahead

The client saves the game and the pending message to disk **before** handing it to the radio. After a crash or
restart, a pending message is sent again (it is idempotent at the receiver).

### 7.4 Nudge: lower-case messages

A lower-case message is the sender's **last message, resent, with "please confirm"**. The receiver handles it like
the upper-case one (so it is also the delivery of that message if it had been lost) and then replies **once**:

- If the receiver's own last message is **newer** than what the nudge shows (they already moved, but their move was
  lost on the way to us) → resend that last message.
- Otherwise → `K` with its current ply and chain.

So a nudge always ends in a known state within 2 messages:

| Situation behind the silence | Nudge result |
|---|---|
| Opponent is just thinking | `K`, equal → "Seen, opponent to move". |
| My move was ACKed but lost (offline queue full, radio rebooted, app reinstalled before reading it) | The nudge **delivers** the move; `K` confirms. |
| Opponent moved but the move never reached me | I receive their move again. |
| Opponent is gone | No ACK → "Not delivered" (7.2). |

Nudges are **player actions** (button enabled when the opponent has been silent for 1 h after "Delivered"), limited to
one per 30 minutes. The receiver answers a given nudge at most once per 60 s, so a retried nudge does not get two
answers.

### 7.5 Disconnected from the radio (BLE)

| What was happening | On reconnect |
|---|---|
| Nothing pending | Drain the radio's queue (`CMD_SYNC_NEXT_MESSAGE` until `NO_MORE_MESSAGES`), apply messages in order. |
| Our message sent, ACK not yet seen | The `SEND_CONFIRMED` push may have been lost while disconnected. If `est_timeout` has passed: send the message once more as a new attempt (harmless if it was delivered). Otherwise keep waiting. |
| Our message handed over, `RESP_CODE_SENT` not received | We don't know whether the radio sent it: send again. |
| The radio rebooted | Same as above; any unread incoming messages in its RAM queue are lost, recovered by the opponent's nudge or ours. |

Reconnect attempts: 1 s, 2 s, 4 s … up to 60 s, forever, with the state shown. Reconnecting uses BLE only and does
not transmit on the mesh.

### 7.6 Out of sync

Out of sync means the two clients disagree about the game (a bug, a reinstalled client, a corrupted file). There is
no way to know which side is right, so **the player decides**:

1. The client shows "Your board differs from Colle's" and freezes the board. It sends nothing on its own.
2. The player can: **ask for the opponent's position** (`Q`), or **resign/abandon** (`R`).
3. The opponent's client answers `Q` with `F` automatically (it is a reply, not chatter).
4. Receiving `F` replaces the local position and chain; both clients are in sync again at `SS`.

If both players press "ask" at once, both receive the other's `F`: the one with the **higher** `SS` is kept, and with
equal `SS`, the one from the player whose key prefix is lower. Both clients apply the same rule.

---

## 8. The life of a game

### 8.1 Starting

Preconditions, checked by the client before an invite is sent: both radios have each other as contacts (we can only
check our own side: if theirs is missing, the invite is never ACKed), there is no running game with this contact
(one running game per opponent in v1), and the player chose a colour. A finished game stays to be reviewed until the
player closes it (nothing is sent); a new invite with the same player closes it on the inviter's side, and accepting
closes it on the other side. The new game ID always differs from the finished game's, or the invite would be taken
for a late copy of the old one (6.1). Only contacts of type chat (people) can be invited (MES-20).

```
Rocca (White)                                     Colle (Black)
  ── ~I Kq w A ───────────────────────────────▶     "Rocca invites you (you play Black)"  [Accept] [Decline]
  ◀────────────────────────────── mesh ACK ──
  ◀──────────────────────────────── ~A Kq A ──     Colle accepts
  ── mesh ACK ─────────────────────────────▶
  ── ~M Kq AB M c - 3x ───────────────────────▶     (1. e4)  ← also confirms Rocca got the accept
```

| Problem | Handling |
|---|---|
| Invite never ACKed | "Not delivered" (7.2). |
| Invite ACKed, no answer | Normal: Colle may be away. The invite expires after **24 h** (setting); Rocca's client then closes it and sends `X Kq c` only if the player chooses. |
| Colle accepts after Rocca's invite expired | Rocca replies `X Kq u`; Colle's client shows "invite expired". |
| `A` lost | The accepter (here Black) sees "Not delivered", and recovers via 7.2. Rocca can nudge with `i` (lower-case invite): Colle's client, having already accepted, answers with `A` again. If the accepter is **White**, its first move also counts as the accept: an `M` for a pending invite = accepted. |
| Invite received twice | Duplicate: ignored, the dialog is shown once. |
| Both players invite each other at the same time | The invite with the **lower `GG`** wins (equal `GG`: the one from the lower key prefix). Both clients apply this rule silently; the losing invite is dropped without any message, and the winner's dialog is shown to its invitee. |
| Invite while a game with this player is running | `X GG b`. |
| Protocol version not supported | `X GG v`. |

### 8.2 Playing

```
Rocca                                                   Colle
  ── ~M Kq AB … ─────▶  state: Sending → Delivered
                                                  (thinking: no traffic at all)
  ◀───── ~M Kq AC … ──  Rocca's move 1 is now Seen; Colle's move 2: Sending → Delivered
```

One mesh message and one mesh ACK per ply. Nothing is sent while a player thinks.

### 8.3 Ending

| Ending | Messages |
|---|---|
| Checkmate, stalemate, insufficient material, 50/75-move, threefold repetition | **None extra.** Both clients see it from the last move. |
| Resign | `R`. The resigner's game is over at once; the opponent's when `R` arrives. Retried like any message. |
| Draw by agreement | `D o`, then `D a` or `D d` (or a move, which declines). |
| Abandon (a player leaves for good) | `R`, so the opponent knows. |
| Opponent gone for good | The player can close the game locally with no message; if the opponent comes back with a move, they get `X GG u`. |

Finished games stay on disk (read-only) for review.

---

## 9. Catalogue of failures

Each row should become a scenario in the test suite (GIVEN/WHEN/THEN, run on the fake radio).

| # | What happens | What the players see | What the protocol does | Extra transmissions |
|---|---|---|---|---|
| 1 | Message sent, no repeater or opponent hears it | Sending → Not delivered | 4 attempts (7.1) | ≤ 3 |
| 2 | Message delivered, ACK lost on the way back | Sending… then Delivered or Not delivered | Retries; opponent ignores the duplicate; opponent's next move marks it Seen anyway | ≤ 3 |
| 3 | Direct path broken (a repeater went away) | Sending → Delivered (after the flood) | Attempt 3 resets the path and floods; the reply brings a new path | ≤ 3 |
| 4 | Opponent's radio off / out of range | Not delivered | 7.2: retry on Retry or when the opponent is heard | on demand |
| 5 | Opponent's radio on, app closed | Delivered, not Seen | Radio queues it; their app reads it at next start | 0 |
| 6 | Opponent's queue full or radio rebooted after the ACK (message lost) | Delivered, silence | Nudge delivers it again (7.4) | 2 per nudge |
| 7 | Opponent's move lost on the way to us, they think they are waiting | Both silent | Either player's nudge recovers it | 2 |
| 8 | Opponent doesn't have us as a contact | Not delivered forever | Hint on screen: "make sure Colle has you as a contact" | as 4 |
| 9 | Our BLE link drops while sending | "Radio disconnected" | 7.5 | ≤ 1 |
| 10 | Our app crashes or is closed while a message is pending | On restart: Sending | Write-ahead (7.3), resend | ≤ 4 |
| 11 | Same message received twice (or more) | Nothing | Ignored (6.1) | 0 |
| 12 | Messages arrive out of order (a retry overtakes) | Nothing | Lower plies are duplicates; ply > L+1 cannot happen with one message in flight, else out of sync | 0 |
| 13 | Boards differ (bug, reinstalled client, edited file) | "Boards differ" | 7.6: `Q` → `F`, player decides | 2 |
| 14 | Illegal move received | "Boards differ" | Never applied; 7.6 | 2 |
| 15 | Resign / draw accept crosses a move | Same result on both sides | Lower ply wins (6.2) | 0 |
| 16 | Both players invite each other | One game starts | Lower `GG` wins (8.1) | 0 |
| 17 | Answer to an expired or unknown game | "Invite expired" / "Game not found" | `X GG u`, rate-limited | 1 |
| 18 | Opponent silent for days | "Colle silent since …" | Nudge (manual), Abandon (`R`) or close locally | player's choice |
| 19 | Opponent uses an older/newer client | "Colle's client is not compatible" | `X GG v` | 1 |
| 20 | A human chat message from the opponent, or ours, during the game | Shown in the chat panel | Not parsed as a game message (no `~` + valid type) | 0 |
| 21 | A chat message that happens to look like a game message | Probably "Game not found" | Possible but unlikely; the strict format, `GG` and `CC` checks make a false accept practically impossible | 1 |
| 22 | Radio reports `ERR_CODE_TABLE_FULL` | Sending (a bit longer) | Wait and repeat (7.1) | 0 |
| 23 | Phone app connected to the radio, so we can't connect | "Radio busy (another app is connected)" | Wait, retry connection | 0 |
| 24 | Region-scoped flood doesn't reach the opponent (outside the region) | Not delivered | Same as 1; hint that the region may be the cause | as 1 |
| 25 | Radio clock wrong | Nothing | Timestamps are only used to make packets unique; game timing uses the computer's clock | 0 |
| 26 | Opponent resets their radio / gets a new key | Their messages come from an unknown contact | The game is bound to the old key: it cannot continue; start a new game | 0 |
| 27 | Very long game (> 4096 plies) | Nothing | Ply wrap (6.3) | 0 |
| 28 | The same move is played but the chain differs (histories diverged earlier) | "Boards differ" | `CC` catches it at the first message after the divergence (7.6) | 2 |

---

## 10. Timers and limits (defaults)

| Name | Default | Notes |
|---|---|---|
| ACK wait per attempt | `est_timeout` from the radio + 2 s | |
| Attempts per message | 4 (0–3) | never `attempt` > 3 (2.) |
| Retry on `ERR` | 5 s, 3 times | |
| Auto-resend when opponent heard | at most once per 10 min | only for a "Not delivered" message |
| Invite expiry | 24 h | |
| Nudge allowed after | 1 h of silence after Delivered | |
| Nudge rate | 1 per 30 min | |
| Answer the same nudge | at most once per 60 s | |
| `X GG u` replies | at most once per game per hour | |
| BLE reconnect backoff | 1 s doubling to 60 s | no mesh traffic |

---

## 11. What is stored on disk

Per game (agreed for this project): game ID, the opponent's **6-byte key prefix only** (no name, no full key, no
path), colour, move list, chain hash, the pending message and its delivery state, timers. Nothing else about other
nodes. Logs contain message types, sizes, timings, error codes and the moves (owner's decision, MES-19), never chat text,
keys or names.

---

## 12. To confirm on a real radio

- That an 11-byte message really goes out as a 22-byte packet (one block), e.g. via `PUSH_CODE_LOG_RX_DATA` on a
  second radio of ours. *(to confirm on radio)*
- That `PUSH_CODE_SEND_CONFIRMED` arrives for a retried attempt whose earlier attempt was the one delivered.
  *(to confirm on radio)*
- That the radio's `est_timeout` is a sensible ACK wait on our usual paths. *(to confirm on radio)*
