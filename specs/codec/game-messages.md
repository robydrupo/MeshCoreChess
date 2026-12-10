# Codec table: game message text ↔ meaning

The text of every game message, as it is sent in a MeshCore direct message (`docs/protocol.md` §3), and what it
means. Each row is a test case: the runner decodes `text` and compares the result with `meaning`; for every row that
is not `chat`, it also encodes the meaning and compares the result with `text`. `bytes` is the text's length:
it is fixed per type and never grows during a game. `hex` is the text as UTF-8 bytes, as the radio carries it.

Rows use fictional games. `source` names the protocol section. The rows were generated from protocol.md by a
script written separately from the client's code.

## Meaning vocabulary

The message name, then fields separated by two spaces:

- `game` = the 2-digit game ID as sent; `ply` = the ply number as sent (mod 4096, so ply 4096 reads 0); `check` =
  the 2-digit checksum as sent. The codec does not compute checksums or judge moves: the game does (§3.4, §6).
- squares are `a1`…`h8`; `promotion` = `q`, `r`, `b` or `n`, absent when there is none.
- `inviter` = `white` or `black`, the colour of the player who invites. `version` = protocol version, 1 = digit `A`.
- `reason` (close) = `declined`, `cancelled`, `version`, `unknown_game`, `busy`.
- `action` (draw) = `offer`, `accept`, `decline`.
- `position` (full board) = FEN without the move number: placement, side to move, castling, en passant square (`-`
  or the square behind the pawn), half-move clock. The board digits carry the en passant **file** only (§3.5).
- `confirm` = the lower-case form: "please reply" (§7.4). Only invite, accept, move, draw and resign have it.
- `chat` = not a game message: shown to the player as a chat message.

| case | text | bytes | hex | meaning | source |
|---|---|---|---|---|---|
| invite, inviter plays White | `~IKqwA` | 6 | 7e 49 4b 71 77 41 | invite  game=Kq  inviter=white  version=1 | §3.3 |
| invite, inviter plays Black | `~IKqbA` | 6 | 7e 49 4b 71 62 41 | invite  game=Kq  inviter=black  version=1 | §3.3 |
| invite again, please confirm (nudge) | `~iKqwA` | 6 | 7e 69 4b 71 77 41 | invite  game=Kq  inviter=white  version=1  confirm | §3.3, §7.4 |
| invite from a newer client (version 2) | `~IKqwB` | 6 | 7e 49 4b 71 77 42 | invite  game=Kq  inviter=white  version=2 | §3.3; the session answers X v |
| accept | `~AKqA` | 5 | 7e 41 4b 71 41 | accept  game=Kq  version=1 | §3.3 |
| accept again, please confirm | `~aKqA` | 5 | 7e 61 4b 71 41 | accept  game=Kq  version=1  confirm | §3.3, §7.4 |
| close: declined | `~XKqd` | 5 | 7e 58 4b 71 64 | close  game=Kq  reason=declined | §3.3 |
| close: cancelled | `~XKqc` | 5 | 7e 58 4b 71 63 | close  game=Kq  reason=cancelled | §3.3 |
| close: version | `~XKqv` | 5 | 7e 58 4b 71 76 | close  game=Kq  reason=version | §3.3 |
| close: unknown game | `~XKqu` | 5 | 7e 58 4b 71 75 | close  game=Kq  reason=unknown_game | §3.3 |
| close: busy | `~XKqb` | 5 | 7e 58 4b 71 62 | close  game=Kq  reason=busy | §3.3 |
| move: White e2-e4, ply 1 | `~MKqABMc-3x` | 11 | 7e 4d 4b 71 41 42 4d 63 2d 33 78 | move  game=Kq  ply=1  from=e2  to=e4  check=3x | §3.3 |
| move: Black e7-e5, ply 2 | `~MKqAC0k-Q_` | 11 | 7e 4d 4b 71 41 43 30 6b 2d 51 5f | move  game=Kq  ply=2  from=e7  to=e5  check=Q_ | §3.3 |
| move: castling is the king's move, e1-g1 | `~MKqAJEG-a0` | 11 | 7e 4d 4b 71 41 4a 45 47 2d 61 30 | move  game=Kq  ply=9  from=e1  to=g1  check=a0 | §3.3 |
| move: promotion to a queen, a7-a8 | `~MKqA9w4qBc` | 11 | 7e 4d 4b 71 41 39 77 34 71 42 63 | move  game=Kq  ply=61  from=a7  to=a8  promotion=q  check=Bc | §3.3 |
| move: promotion to a knight, g2-g1 | `~MKqA-OGn-0` | 11 | 7e 4d 4b 71 41 2d 4f 47 6e 2d 30 | move  game=Kq  ply=62  from=g2  to=g1  promotion=n  check=-0 | §3.3 |
| move: corner squares h8-a1 | `~MKqBk_A-AA` | 11 | 7e 4d 4b 71 42 6b 5f 41 2d 41 41 | move  game=Kq  ply=100  from=h8  to=a1  check=AA | §3.1: a1 = 0, h8 = 63 |
| move: highest ply before the wrap | `~MKq__D7-__` | 11 | 7e 4d 4b 71 5f 5f 44 37 2d 5f 5f | move  game=Kq  ply=4095  from=d1  to=d8  check=__ | §3.2, §6.3 |
| move: ply 4096 is sent as 0 | `~MKqAA7D-zz` | 11 | 7e 4d 4b 71 41 41 37 44 2d 7a 7a | move  game=Kq  ply=0  from=d8  to=d1  check=zz | §3.2, §6.3 (ply mod 4096) |
| move: same from and to is still a move (legality is the engine's job) | `~MKqADMM-3x` | 11 | 7e 4d 4b 71 41 44 4d 4d 2d 33 78 | move  game=Kq  ply=3  from=e2  to=e2  check=3x | §3.3, §6 |
| move again, please confirm (nudge) | `~mKqABMc-3x` | 11 | 7e 6d 4b 71 41 42 4d 63 2d 33 78 | move  game=Kq  ply=1  from=e2  to=e4  check=3x  confirm | §7.4 |
| draw offer | `~DKqAUoHh` | 9 | 7e 44 4b 71 41 55 6f 48 68 | draw  game=Kq  ply=20  action=offer  check=Hh | §3.3 |
| draw accept | `~DKqAUaHh` | 9 | 7e 44 4b 71 41 55 61 48 68 | draw  game=Kq  ply=20  action=accept  check=Hh | §3.3 |
| draw decline | `~DKqAUdHh` | 9 | 7e 44 4b 71 41 55 64 48 68 | draw  game=Kq  ply=20  action=decline  check=Hh | §3.3 |
| draw offer again, please confirm | `~dKqAUoHh` | 9 | 7e 64 4b 71 41 55 6f 48 68 | draw  game=Kq  ply=20  action=offer  check=Hh  confirm | §7.4 |
| resign | `~RKqAh9p` | 8 | 7e 52 4b 71 41 68 39 70 | resign  game=Kq  ply=33  check=9p | §3.3 |
| resign again, please confirm | `~rKqAh9p` | 8 | 7e 72 4b 71 41 68 39 70 | resign  game=Kq  ply=33  check=9p  confirm | §7.4 |
| status | `~KKqAit5` | 8 | 7e 4b 4b 71 41 69 74 35 | status  game=Kq  ply=34  check=t5 | §3.3, §7.4 |
| board request | `~QKqAit5` | 8 | 7e 51 4b 71 41 69 74 35 | board_request  game=Kq  ply=34  check=t5 | §3.3, §7.6 |
| full board: start position | `~FKqAAQjVjJBEREREAAAAAAAAAAAAAAAAAAAAAmZmZmcq966x4AAAb` | 54 | 7e 46 4b 71 41 41 51 6a 56 6a 4a 42 45 52 45 52 45 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 6d 5a 6d 5a 6d 63 71 39 36 36 78 34 41 41 41 62 | full_board  game=Kq  ply=0  position="rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0"  check=Ab | §3.5 |
| full board: after 1.e4 (en passant file e) | `~FKqABQjVjJBERAREAAAAAAAAQAAAAAAAAAAAAmZmZmcq966z6gA3x` | 54 | 7e 46 4b 71 41 42 51 6a 56 6a 4a 42 45 52 41 52 45 41 41 41 41 41 41 41 41 51 41 41 41 41 41 41 41 41 41 41 41 41 6d 5a 6d 5a 6d 63 71 39 36 36 7a 36 67 41 33 78 | full_board  game=Kq  ply=1  position="rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0"  check=3x | §3.5 |
| chat: plain chat | `nice move!` | 10 | 6e 69 63 65 20 6d 6f 76 65 21 | chat | §3 |
| chat: starts with ~ but is not a game message | `~hello` | 6 | 7e 68 65 6c 6c 6f | chat | §3 |
| chat: no ~ in front | `MKqABMc-3x` | 10 | 4d 4b 71 41 42 4d 63 2d 33 78 | chat | §3 |
| chat: one character short | `~MKqABMc-3` | 10 | 7e 4d 4b 71 41 42 4d 63 2d 33 | chat | §3 |
| chat: one character too many | `~MKqABMc-3xx` | 12 | 7e 4d 4b 71 41 42 4d 63 2d 33 78 78 | chat | §3 |
| chat: promotion letter not q, r, b, n or - | `~MKqABMck3x` | 11 | 7e 4d 4b 71 41 42 4d 63 6b 33 78 | chat | §3 |
| chat: a character outside the digits | `~MKqAB*c-3x` | 11 | 7e 4d 4b 71 41 42 2a 63 2d 33 78 | chat | §3 |
| chat: spaces | `~M Kq AB Mc - 3x` | 16 | 7e 4d 20 4b 71 20 41 42 20 4d 63 20 2d 20 33 78 | chat | §3 |
| chat: status has no confirm form | `~kKqAit5` | 8 | 7e 6b 4b 71 41 69 74 35 | chat | §3 |
| chat: board request has no confirm form | `~qKqAit5` | 8 | 7e 71 4b 71 41 69 74 35 | chat | §3 |
| chat: full board has no confirm form | `~fKqAAQjVjJBEREREAAAAAAAAAAAAAAAAAAAAAmZmZmcq966x4AAAb` | 54 | 7e 66 4b 71 41 41 51 6a 56 6a 4a 42 45 52 45 52 45 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 6d 5a 6d 5a 6d 63 71 39 36 36 78 34 41 41 41 62 | chat | §3 |
| chat: close has no confirm form | `~xKqd` | 5 | 7e 78 4b 71 64 | chat | §3 |
| chat: close with an unknown reason | `~XKqz` | 5 | 7e 58 4b 71 7a | chat | §3 |
| chat: invite with an unknown colour | `~IKqgA` | 6 | 7e 49 4b 71 67 41 | chat | §3 |
| chat: draw with an unknown action | `~DKqAUzHh` | 9 | 7e 44 4b 71 41 55 7a 48 68 | chat | §3 |
| chat: full board one digit short | `~FKqAAQjVjJBEREREAAAAAAAAAAAAAAAAAAAAAmZmZmcq966x4AAb` | 53 | 7e 46 4b 71 41 41 51 6a 56 6a 4a 42 45 52 45 52 45 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 6d 5a 6d 5a 6d 63 71 39 36 36 78 34 41 41 62 | chat | §3 |
| chat: full board whose side to move does not match the ply | `~FKqACQjVjJBERAREAAAAAAAAQAAAAAAAAAAAAmZmZmcq966z6gA3x` | 54 | 7e 46 4b 71 41 43 51 6a 56 6a 4a 42 45 52 41 52 45 41 41 41 41 41 41 41 41 51 41 41 41 41 41 41 41 41 41 41 41 41 6d 5a 6d 5a 6d 63 71 39 36 36 7a 36 67 41 33 78 | chat | §3 |
| chat: full board with a square value that is no piece (7) | `~FKqAAcjVjJBEREREAAAAAAAAAAAAAAAAAAAAAmZmZmcq966x4AAAb` | 54 | 7e 46 4b 71 41 41 63 6a 56 6a 4a 42 45 52 45 52 45 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 41 6d 5a 6d 5a 6d 63 71 39 36 36 78 34 41 41 41 62 | chat | §3 |
| chat: lower case letters a-z only as types i a m d r | `~zKqA` | 5 | 7e 7a 4b 71 41 | chat | §3 |
