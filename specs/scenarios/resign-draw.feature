Feature: Resign, draw, abandon
  Endings that a player chooses. When two messages cross on the air, both clients apply the same rule (the lower
  ply wins), so the result is the same on both sides (protocol §6.2, §8.3). The players' radios are neighbours that
  have each other as contacts; Rocca plays White.

  Scenario: Resign
    When Rocca resigns
    Then both see "Colle wins by resignation"

  Scenario: Draw offer accepted
    When Rocca offers a draw
    And Colle accepts
    Then both see "Draw by agreement"

  Scenario: Draw offer declined, or answered with a move
    When Rocca offers a draw
    And Colle declines, or plays a move instead
    Then the game goes on and the offer is gone
