Feature: Receiving
  Whatever arrives, and however many times, the game stays correct and nothing extra is sent (protocol §6).
  The players' radios are neighbours that have each other as contacts.

  Scenario: The same move arrives twice
    Given Colle has received Rocca's move e2-e4
    When the same move arrives again
    Then Colle's board is unchanged
    And Colle sends nothing

  Scenario: A move for a game I don't know
    When Colle receives a move for a game Colle doesn't have
    Then Colle replies "game not found" once
    And further messages for that game get no reply for an hour

  Scenario: Chat from the opponent during a game
    When Rocca sends Colle the text "nice move"
    Then Colle sees it in the chat panel
    And the game is not affected

  Scenario: Chat that looks like a move
    When Rocca sends Colle a text that starts with "~" but is not a valid game message
    Then Colle sees it as chat
