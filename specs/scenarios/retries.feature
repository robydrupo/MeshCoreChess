Feature: Reliable sending
  A message the radio did not get an ACK for is tried again a few times, then the player is told (protocol §7.1,
  §7.2). The players' radios are neighbours that have each other as contacts, unless a scenario says otherwise.

  Scenario: Nobody hears the move
    Given Rocca and Colle are playing and Colle's radio is out of range
    When Rocca plays a move
    Then after 4 tries Rocca sees "Not delivered" and a Retry button
    And nothing more is sent until Rocca presses Retry

  Scenario: The first try is lost
    Given the next message from Rocca will be lost
    When Rocca plays a move
    Then Rocca sees "Delivered"
    And Colle sees the move once

  Scenario: The direct path is broken
    Given the repeater on the path between Rocca and Colle is gone
    When Rocca plays a move
    Then the last try floods and Rocca sees "Delivered"
    And Rocca's next move uses the new path
