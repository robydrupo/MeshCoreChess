Feature: Nudge
  After a long silence the waiting player can nudge: their last message is sent again with "please confirm"
  (lower-case type). The opponent answers once. Any silence ends in a known state within 2 messages (protocol §7.4).
  The players' radios are neighbours that have each other as contacts; Rocca plays White.

  Scenario: The opponent is just thinking
    Given Rocca's move is "Delivered" and Colle has been silent for 1 hour
    When Rocca nudges
    Then Rocca sees "Seen, Colle to move"
