Feature: Restart and saved games
  Games survive closing or crashing the client. A move is saved before it is handed to the radio, so it is never
  lost. Saved data about the opponent is kept to the minimum (protocol §7.3, §11). The players' radios are
  neighbours that have each other as contacts; Rocca plays White.

  Scenario: Close and reopen mid-game
    Given Rocca and Colle are playing
    When Rocca closes the client and opens it again
    Then Rocca sees the same board, the same turn and the same state of the last move
