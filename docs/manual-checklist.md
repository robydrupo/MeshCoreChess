# Manual checklist

Run before each release, by hand. The scenarios cover the logic; this checks that the window shows it. Until the
real radio comes (story 17) it runs on the demo: `./gradlew demo` opens Rocca's and Colle's windows and a control
window. Nothing goes near a real radio.

## Start

- [ ] Both windows say "Connected as Rocca" / "Connected as Colle" within a few seconds.
- [ ] Each contact picker lists the other player.

## Invite

- [ ] Rocca: pick Colle, "Invite as White". Rocca's game box says "Waiting for Colle to answer."
- [ ] Colle's window shows "Rocca invites you to play Black" with Accept and Decline.
- [ ] Accept: both windows show the game; Rocca's board has White below, Colle's has Black below.
- [ ] (Another time) Decline: Rocca gets a notice, no game starts.

## Moves and states

- [ ] Rocca: click a white pawn (it lights up), then a square: the move shows on both boards.
- [ ] Rocca's game box goes "Your last move: Sending", then "Delivered", then "Seen" after Colle's reply.
- [ ] Clicking out of turn, or an illegal square, does nothing.
- [ ] A pawn reaching the last rank asks which piece it becomes.

## Failures (control window)

- [ ] Switch Colle's radio off, Rocca moves: "Sending" for about two minutes, then "Not delivered" and Retry is enabled.
- [ ] Switch Colle's radio on, press Retry: "Delivered".
- [ ] With Rocca's move "Not delivered" and Colle's radio on again, "Hear Colle's advert" on Rocca's row: the move
      goes again by itself, "Delivered". A second advert within 10 minutes sends nothing more.
- [ ] After a delivered move, "+1 hour": Nudge is enabled on the waiting side; pressing it gives "Seen, Colle to move".
- [ ] "Drop Bluetooth" on Rocca: the radio line says "Reconnecting", then "Connected" within a second or two; the game
      is unchanged.
- [ ] "Restart radio" on Rocca: "Reconnecting" for about 5 seconds, then "Connected"; the game is unchanged.

## Endings and chat

- [ ] Offer draw: the other side gets Accept draw and Decline draw; Accept ends the game "Draw by agreement".
- [ ] Resign: both see "<winner> wins by resignation"; the buttons switch off.
- [ ] Checkmate (e.g. f3, e5, g4, Qh4): both see "Checkmate, Black wins".
- [ ] Chat: a line typed in one window appears in the other.
- [ ] After the game, Close game clears Rocca's board (Colle keeps theirs until closing); Invite as White starts a
  rematch, accepted in Colle's window.

## Log (real app, `./gradlew run`)

- [ ] Help > Show log opens the folder with `client.log`; its first line gives the version, system and Java.
- [ ] After a few moves, the log tells each move sent, its ACK wait and its delivery; no node names, keys or chat.
