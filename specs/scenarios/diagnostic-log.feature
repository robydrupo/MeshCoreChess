Feature: Diagnostic log
  The client writes a readable log of what it does, so a player can send it with a problem report. It never
  holds node names, keys or chat text (protocol §11).

  Scenario: The log tells the story of a move
    Given Rocca and Colle are playing game "Kq", Rocca is White
    When Rocca plays e2-e4 and Colle receives it
    Then Rocca's log shows, in order:
      | the move e2-e4 at ply 1 sent                       |
      | the radio's ACK wait                               |
      | the move at ply 1 delivered, with the time it took |

  Scenario: The log tells a lost link and the reconnect
    Given Rocca and Colle are playing
    When the Bluetooth link to Rocca's radio drops and comes back
    Then Rocca's log shows, in order:
      | the link lost                |
      | the wait before reconnecting |
      | the link back                |
