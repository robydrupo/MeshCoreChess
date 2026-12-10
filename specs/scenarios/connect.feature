Feature: Connect to the radio
  The client talks to the player's own companion radio. Connecting only talks to the radio:
  nothing is transmitted on the mesh.

  Scenario: Connecting to a radio sends nothing on air
    Given a radio with contacts "Rocca" and "Colle"
    When the client connects to the radio
    Then the client lists the contacts "Rocca" and "Colle"
    And the air log is empty
