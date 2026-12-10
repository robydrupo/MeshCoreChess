Feature: Radio connection lost and found
  The Bluetooth link to the radio can drop at any moment. The client reconnects by itself and picks up where it was,
  without losing or repeating moves (protocol §7.5). The players' radios are neighbours that have each other as
  contacts; Rocca plays White.

  Scenario: Link drops while thinking
    Given Rocca and Colle are playing
    When Rocca's radio link drops and comes back
    Then Rocca's game is unchanged

  Scenario: Link drops while a move waits for its ACK
    Given Rocca's move is "Sending"
    When Rocca's radio link drops and comes back
    Then the move is sent once more
    And Rocca sees "Delivered"
    And Colle sees the move once

  Scenario: Moves arrive while disconnected
    Given Rocca's radio link is down
    When Colle plays a move
    And Rocca's link comes back
    Then Rocca's board shows Colle's move

  Scenario: The radio restarts
    When Rocca's radio restarts during the game
    Then the game continues; anything lost is recovered by a nudge
