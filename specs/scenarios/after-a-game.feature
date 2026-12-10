Feature: After a game
  A finished game stays to be reviewed until the player closes it; then, or by inviting again, a new game with
  the same player can start (protocol §8.1). Only people can be invited.

  Scenario: Close a finished game
    Given a finished game
    When Rocca closes it
    Then it is gone from Rocca's games and nothing is sent

  Scenario: Rematch the same player
    Given a finished game
    When Rocca invites Colle again
    Then Colle gets the invite

  Scenario: Only people can be invited
    Given Rocca's radio also knows a repeater and a room server
    Then Rocca's contact picker lists only Colle
