Feature: Play moves
  Players take turns. Each move is one message; the opponent's next move confirms it (protocol §5, §8.2, §8.3).
  The players' radios are neighbours that have each other as contacts.

  Scenario: A move reaches the opponent in one small packet
    Given Rocca and Colle are playing game "Kq", Rocca is White
    When Rocca plays e2-e4
    Then Colle's board shows e2-e4 and it is Colle's turn
    And Rocca sees the move as "Delivered"
    And the air log shows exactly:
      | from  | kind | route  | bytes |
      | Rocca | DM   | direct | 22    |
      | Colle | ACK  | direct | 8     |

  Scenario: The opponent's move marks mine as seen
    Given Rocca's move e2-e4 is "Delivered"
    When Colle plays e7-e5
    Then Rocca sees e2-e4 as "Seen"

  Scenario: Illegal moves and moving out of turn are refused
    Given it is Colle's turn
    Then Rocca cannot move
    And Colle cannot play an illegal move
