@US10 @BR10
Feature: Reassign orders on failure or by hand
  As a System Admin
  I want orders reassigned automatically when their robot fails before pickup, and to reassign or reprioritize orders myself
  So that a failure or an emergency does not leave medication undelivered

  Background:
    Given a hospital fleet "Hospital Alfa" with a System Admin for US10

  @US10 @BR12
  Scenario: A robot fails before pickup
    Given order "O-100" with priority "Urgent" created at "10:00" is assigned to robot "R-01"
    And eligible robot "R-02" is available in the fleet
    When robot "R-01" malfunctions
    Then order "O-100" keeps priority "Urgent" and its original creation time "10:00"
    And order "O-100" is reassigned to robot "R-02"

  @US10 @BR12
  Scenario: A robot fails after pickup
    Given order "O-100" is "IN_TRANSIT" on robot "R-01"
    When robot "R-01" malfunctions
    Then order "O-100" becomes "FAILED" with reason "Robot malfunction during delivery"
    And the System Admin sees a "Robot failure" alert for robot "R-01"

  @US10
  Scenario: Reassign an order by hand
    Given order "O-100" with priority "Normal" created at "10:00" is assigned to robot "R-01"
    And eligible robot "R-02" is available in the fleet
    When I manually reassign "O-100" to "R-02" with the note "R-01 blocked in corridor"
    Then order "O-100" is assigned to robot "R-02" and "R-01" becomes "IDLE"
    And the override is logged with my user, a timestamp and the note "R-01 blocked in corridor"

  @US10 @BR1
  Scenario: Manual reassignment still respects the business rules
    Given order "O-100" with priority "Normal" created at "10:00" is assigned to robot "R-01"
    And robot "R-04" has 15 % battery
    When I manually reassign "O-100" to "R-04" with the note "Attempt low battery"
    Then the reassignment is refused with "R-04 is below the minimum battery level"

  @US10
  Scenario: An order in transit cannot be reassigned
    Given order "O-100" is "IN_TRANSIT" on robot "R-01"
    And eligible robot "R-02" is available in the fleet
    When I manually reassign "O-100" to "R-02" with the note "Try moving in-transit order"
    Then the reassignment is refused with "The medicines are already on board"

  @US10 @BR11
  Scenario: Reprioritize a waiting order
    Given waiting orders "O-1" Normal at "10:00" and "O-3" Normal at "10:02" exist
    When I change waiting order "O-3" to "Urgent"
    And an eligible robot "R-02" becomes available for waiting orders
    Then order "O-3" is assigned to robot "R-02" while "O-1" remains "CREATED"
