Feature: What a player reads about a game
  The game summary on the player's screen, the same words in every app (MES-23). "Reads" is that summary; "sees"
  stays the notices and the state of the last move.

  Scenario: Whose move it is and what happened to my last move
    Given Rocca and Colle are playing game "Kq", Rocca is White
    Then Rocca reads "Against Colle, you play White"
    And Rocca reads "Your move"
    When Rocca plays g1-f3
    Then Rocca reads "Colle to move"
    And Rocca reads "Your last move: Delivered"

  Scenario: A finished game says how it ended
    Given Rocca and Colle finished game "Kq" with Colle's checkmate
    Then Rocca reads "Checkmate, Black wins"

  Scenario: Boards that differ
    Given Colle sees "Your board differs from Rocca's"
    Then Colle reads "Your board differs from Rocca's: ask for theirs, or resign."
