Feature: Nudge
  After a long silence the waiting player can nudge: their last message is sent again with "please confirm"
  (lower-case type). The opponent answers once. Any silence ends in a known state within 2 messages (protocol §7.4).
  The players' radios are neighbours that have each other as contacts; Rocca plays White.

  Scenario: The opponent is just thinking
    Given Rocca's move is "Delivered" and Colle has been silent for 1 hour
    When Rocca nudges
    Then Rocca sees "Seen, Colle to move"

  Scenario: My move was acknowledged but lost
    Given Rocca's move was acknowledged by Colle's radio but dropped before Colle's client read it
    When Rocca nudges
    Then Colle's board shows the move
    And Rocca sees "Seen, Colle to move"

  Scenario: The opponent's move never reached me
    Given Colle moved but the move never reached Rocca
    When Rocca nudges
    Then Rocca's board shows Colle's move

  Scenario: The opponent is gone
    Given Colle's radio is off
    When Rocca nudges
    Then Rocca sees "Not delivered"

  Scenario: Nudges are limited
    Then the Nudge button appears only after 1 hour of silence
    And Rocca can nudge at most once every 30 minutes
