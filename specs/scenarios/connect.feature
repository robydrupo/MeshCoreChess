Feature: Connect to the radio
  The client talks to the player's own companion radio. Connecting only talks to the radio:
  nothing is transmitted on the mesh.

  Scenario: Connecting to a radio sends nothing on air
    Given a radio with contacts "Rocca" and "Colle"
    When the client connects to the radio
    Then the client lists the contacts "Rocca" and "Colle"
    And the air log is empty

  Scenario: Radio firmware too old
    Given a radio whose firmware is older than the client needs
    When the client connects to the radio
    Then the player sees "Radio firmware too old"
    And no game can be started

  Scenario: Another app is connected to the radio
    Given the radio is already connected to another app
    When the client tries to connect
    Then the player sees "Radio busy (another app is connected)"
    And the client tries again later
