Feature: Restart and saved games
  Games survive closing or crashing the client. A move is saved before it is handed to the radio, so it is never
  lost. Saved data about the opponent is kept to the minimum (protocol §7.3, §11). The players' radios are
  neighbours that have each other as contacts; Rocca plays White.

  Scenario: Close and reopen mid-game
    Given Rocca and Colle are playing
    When Rocca closes the client and opens it again
    Then Rocca sees the same board, the same turn and the same state of the last move

  Scenario: Crash right after making a move
    When Rocca plays a move and the client crashes before the radio gets it
    And Rocca opens the client again
    Then the move is sent
    And Colle sees it once

  Scenario: Review a finished game
    Given a finished game
    Then Rocca can review its moves, read-only
