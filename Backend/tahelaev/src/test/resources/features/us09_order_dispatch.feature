@US09 @BR3 @BR4
Feature: Automatic order dispatch
  As a System Admin
  I want each new order to be matched automatically to a suitable robot
  So that deliveries start without me assigning every order by hand

  Background:
    Given a hospital fleet "Hospital Alfa" exists for dispatch

  @US09
  Scenario: The closest eligible robot gets the order
    Given dispatch robots "R-01" at 1.0 km and "R-02" at 3.0 km from pickup are both eligible
    When order "O-100" is dispatched
    Then order "O-100" is assigned to robot "R-01"
    And robot "R-01" reports operational status "EN_ROUTE"

  @US09 @BR1
  Scenario Outline: Minimum battery to be booked
    Given a single active idle robot "R-01" with <battery> % battery
    And a dispatch order "O-100" needing a 1.0 km round trip
    When dispatch runs for "O-100"
    Then robot "R-01" assignment result is "<result>"

    Examples:
      | battery | result       |
      | 19      | not assigned |
      | 20      | assigned     |

  @US09 @BR2
  Scenario Outline: Enough battery for the round trip
    Given a single active idle robot "R-01" with 30 % battery
    And a dispatch order "O-100" needing a <km> km round trip
    When dispatch runs for "O-100"
    Then robot "R-01" assignment result is "<result>"

    Examples:
      | km  | result       |
      | 4.0 | assigned     |
      | 4.2 | not assigned |

  @US09 @BR3
  Scenario: Payload capacity beats distance
    Given dispatch robot "R-01" with 5.0 kg capacity at 1.0 km and "R-02" with 10.0 kg capacity at 3.0 km
    And a dispatch order "O-101" weighing 8.0 kg
    When dispatch runs for "O-101"
    Then order "O-101" is assigned to robot "R-02"

  @US09 @BR4
  Scenario: Refrigerated orders go to refrigerated robots
    Given a closer standard robot "R-01" at 1.0 km and a refrigerated robot "R-03" at 3.0 km
    And a refrigerated dispatch order "O-102"
    When dispatch runs for "O-102"
    Then order "O-102" is assigned to robot "R-03"

  @US09
  Scenario: Robots that are not Active are never chosen
    Given an out-of-service robot "R-05" at 0.5 km from pickup
    And a dispatch order "O-103" needing a 1.0 km round trip
    When dispatch runs for "O-103"
    Then robot "R-05" is not assigned any order

  @US09 @BR11
  Scenario: Waiting orders are served by priority, then age
    Given waiting orders "O-1" Normal at "10:00", "O-2" Urgent at "10:05" and "O-3" Normal at "10:02"
    When one eligible robot "R-01" becomes available at a time
    Then the waiting orders are assigned in sequence "O-2", "O-1", "O-3"

  @US09
  Scenario: An order waits when no robot is eligible
    Given no robot is eligible in the fleet
    And a dispatch order "O-104" needing a 1.0 km round trip
    When dispatch runs for "O-104"
    Then order "O-104" stays "CREATED" with message "Waiting for a robot"
    And a "No robots available" alert is raised
