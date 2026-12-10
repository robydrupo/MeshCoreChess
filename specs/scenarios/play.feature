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

  Scenario Outline: The game ends the same way on both sides with no extra message
    When the players reach <ending>
    Then both see "<result>"
    And no message is sent after the last move

    Examples:
      | ending                | result                        |
      | checkmate             | Checkmate, Black wins         |
      | stalemate             | Draw by stalemate             |
      | insufficient material | Draw by insufficient material |
      | the 50-move rule      | Draw by the 50-move rule      |
      | threefold repetition  | Draw by threefold repetition  |

  Scenario: Messages stay small however long the game is
    Given Rocca and Colle are playing a game
    When they play a 300-ply game with promotions, castling, en passant and draw offers
    Then every game message on air is 22 bytes
    And the first and the last move are the same size
