Feature: Boards differ
  If the two clients ever disagree about the game, the checksum catches it at the next message. The board freezes
  and the player decides: ask for the opponent's board, or resign (protocol §7.6). The players' radios are neighbours
  that have each other as contacts; Rocca plays White. A disagreement is made by Rocca's old install (a second radio
  with Rocca's key) sending Colle a move that Rocca's client never sent.

  Scenario: An illegal move arrives
    When Colle receives a move that is illegal on Colle's board
    Then Colle's board is unchanged and frozen
    And Colle sees "Your board differs from Rocca's"
    And Colle's client sends nothing on its own

  Scenario: Take the opponent's board
    Given Colle sees "Your board differs from Rocca's"
    When Colle asks for Rocca's board
    Then both continue from Rocca's position
    And Colle is told that repetitions before this point are not counted

  Scenario: Both ask at once
    When Rocca and Colle both ask for the other's board at the same time
    Then both end on the same board

  Scenario: Resign instead
    Given Colle sees "Your board differs from Rocca's"
    When Colle resigns
    Then both see "Rocca wins by resignation"
