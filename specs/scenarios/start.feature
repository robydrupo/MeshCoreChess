Feature: Start a game
  A player invites a contact; the contact accepts or declines (protocol §8.1).
  The players' radios are neighbours that have each other as contacts, unless a scenario says otherwise.

  Scenario: Invite and accept
    Given Rocca and Colle are contacts of each other
    When Rocca invites Colle and chooses White
    And Colle accepts
    Then both see a new game, Rocca plays White
    And it is Rocca's turn

  Scenario: Invite declined
    When Rocca invites Colle
    And Colle declines
    Then Rocca sees "Declined"

  Scenario: Invite expires
    Given Rocca has invited Colle
    When 25 hours pass without an answer
    Then Rocca's invite is closed
    And if Colle accepts later, Colle sees "Invite expired"

  Scenario: Both invite each other at the same time
    When Rocca and Colle invite each other before either invite arrives
    Then exactly one game starts
    And both see the same colours

  Scenario: Already playing
    Given Rocca and Colle are playing a game
    When Rocca invites Colle again
    Then Rocca sees "Busy"

  Scenario: Incompatible client
    Given Colle's client speaks another protocol version
    When Rocca invites Colle
    Then Rocca sees "Colle's client is not compatible"

  Scenario: Not a contact
    Given Rocca's radio does not have Colle as a contact
    Then Rocca cannot invite Colle, and sees why
