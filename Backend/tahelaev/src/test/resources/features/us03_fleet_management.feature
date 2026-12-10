@US03 @BR10
Feature: Fleet management
  As a System Admin
  I want to add, edit, find and remove the robots in my hospital's fleet
  So that the platform knows which robots it can dispatch and what each one can carry

  Background:
    Given I am logged in as the System Admin of "Hospital Alfa"

  @US03
  Scenario: Register a new robot
    When I register a robot with name "R-01", model "MedBot M2", type "Refrigerated" and payload capacity 10 kg
    Then "R-01" appears in the fleet list with lifecycle state "Registered"
    And its operational status is "Offline" and its battery level is 100 %

  @US03
  Scenario Outline: Validate payload capacity
    When I register a robot with payload capacity <capacity> kg
    Then the robot is <result>

    Examples:
      | capacity | result                                                  |
      | -1       | rejected with "Payload capacity must be greater than 0" |
      | 0        | rejected with "Payload capacity must be greater than 0" |
      | 0.1      | created                                                 |

  @US03 @BR10
  Scenario: Robot names are unique inside a hospital only
    Given "Hospital Alfa" has a robot named "R-01"
    When the System Admin of "Hospital Beta" registers a robot named "R-01"
    Then the robot is created for "Hospital Beta"
    But registering a second "R-01" in "Hospital Alfa" is rejected

  @US03
  Scenario: Operational status cannot be edited by hand
    Given robot "R-01" has operational status "Idle"
    When I send an update that sets its operational status to "Charging"
    Then the request is rejected with status 400
    And "R-01" is still "Idle"

  @US03
  Scenario: Filter and search the fleet
    Given the fleet has "R-01" (Refrigerated, Idle), "R-02" (Base, Charging) and "R-03" (Base, Idle)
    When I filter by type "Base" and status "Idle"
    Then the list shows only "R-03"

  @US03
  Scenario: Only never-activated robots can be deleted
    Given robot "R-04" is "Registered" and robot "R-01" is "Active"
    When I delete "R-04"
    Then it no longer appears in the fleet list
    But deleting "R-01" is rejected with "Retire this robot instead"

  @US03 @BR10
  Scenario: Another hospital's robot cannot be accessed or modified
    Given "Hospital Beta" has a robot named "R-07"
    When I request robot "R-07" from "Hospital Alfa"
    Then the request is rejected with status 404
