Feature: Receiving
  Whatever arrives, and however many times, the game stays correct and nothing extra is sent (protocol §6).
  The players' radios are neighbours that have each other as contacts.

  Scenario: The same move arrives twice
    Given Colle has received Rocca's move e2-e4
    When the same move arrives again
    Then Colle's board is unchanged
    And Colle sends nothing
