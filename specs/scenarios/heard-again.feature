Feature: Opponent heard again
  When a move is "Not delivered" and the radio hears the opponent again (their advert, or any message from them),
  the client resends the move once by itself, at most once every 10 minutes (protocol §7.2). The players' radios are
  neighbours that have each other as contacts; Rocca plays White.

  Scenario: The opponent comes back
    Given Rocca's move is "Not delivered"
    When Rocca's radio hears Colle's advert
    Then the move is sent again
    And Rocca sees "Delivered"

  Scenario: The opponent is heard often
    Given Rocca's move is "Not delivered"
    When Rocca's radio hears Colle twice within 5 minutes
    Then the move is sent again only once
