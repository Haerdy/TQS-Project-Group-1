Feature: Watch the fleet live and act on alerts
  As a System Admin
  I want a live map of my fleet with alerts and pause, resume and recall controls
  So that I can spot problems and act before a delivery runs late or medication is spoiled

  Background:
    Given a hospital fleet "Hospital Alfa" with a System Admin for US11

  @US11
  Scenario: The live dashboard shows robot positions and statuses
    Given live robot "R-01" is "EN_ROUTE" carrying order "O-100" in status "IN_TRANSIT"
    When the System Admin opens the live fleet dashboard
    Then the live dashboard shows robot "R-01" with status "EN_ROUTE" and order "O-100"
    And when robot "R-01" reports position 40.6410 and -8.6610 its live dashboard position updates immediately

  @US11
  Scenario: Summary and active-orders panels
    Given the live fleet has 2 robots "EN_ROUTE", 1 "IDLE", 1 "CHARGING" and 1 "OFFLINE"
    And active orders exist in statuses "ASSIGNED" and "IN_TRANSIT"
    When the System Admin opens the live fleet dashboard
    Then the summary panel shows 2 en route, 1 idle, 0 paused, 1 charging and 1 offline
    And the active-orders panel lists every assigned and in-transit order with its robot and ETA

  @US11 @BR8
  Scenario Outline: Low-battery alert threshold
    Given live robot "R-01" is "EN_ROUTE" carrying order "O-100" in status "IN_TRANSIT"
    When live robot "R-01" reports battery <battery> %
    Then low-battery alert expectation is "<outcome>"

    Examples:
      | battery | outcome                    |
      | 20      | none                       |
      | 19      | Low battery: R-01 (19 %)   |

  @US11 @BR13
  Scenario Outline: Delayed-delivery alert tolerance
    Given live robot "R-01" is "EN_ROUTE" carrying order "O-100" whose ETA was <minutesAgo> minutes ago
    When delayed deliveries are checked for the live fleet
    Then delayed-delivery alert expectation is "<outcome>"

    Examples:
      | minutesAgo | outcome              |
      | 10         | none                 |
      | 11         | Delivery O-100 delayed |

  @US11 @BR9
  Scenario Outline: Temperature alert for a refrigerated delivery
    Given live refrigerated robot "R-03" is "EN_ROUTE" carrying order "O-102"
    When live robot "R-03" reports internal temperature <temp> °C
    Then temperature alert expectation is "<outcome>"

    Examples:
      | temp | outcome                                  |
      | 1.9  | Temperature out of range: R-03 (1.9 °C)  |
      | 2.0  | none                                     |
      | 8.0  | none                                     |
      | 8.1  | Temperature out of range: R-03 (8.1 °C)  |

  @US11
  Scenario: Pause and resume a robot
    Given live robot "R-01" is "EN_ROUTE" carrying order "O-100" in status "IN_TRANSIT"
    When the System Admin pauses live robot "R-01"
    Then live robot "R-01" has status "PAUSED" and stops moving on telemetry updates
    When the System Admin resumes live robot "R-01"
    Then live robot "R-01" returns to status "EN_ROUTE" with a valid ETA

  @US11 @BR12
  Scenario Outline: Recall a robot to base
    Given live robot "R-01" is "EN_ROUTE" carrying order "O-100" in status "<status>"
    When the System Admin recalls live robot "R-01" with confirmation
    Then live robot "R-01" heads back to base
    And recalled order "O-100" ends in status "<expectedStatus>" with failure reason "<expectedReason>"

    Examples:
      | status     | expectedStatus | expectedReason           |
      | ASSIGNED   | CREATED        | none                     |
      | IN_TRANSIT | FAILED         | Recalled by System Admin |

  @US11
  Scenario: Acknowledge an alert
    Given live robot "R-01" is "EN_ROUTE" carrying order "O-100" in status "IN_TRANSIT"
    And live robot "R-01" reports battery 19 %
    When the System Admin acknowledges the active low-battery alert
    Then the alert moves to the live fleet alert history with the System Admin and acknowledgment time

  @US11 @BR10
  Scenario: Recall endpoint enforces hospital scoping via path
    Given live robot "R-01" is "EN_ROUTE" carrying order "O-100" in status "ASSIGNED"
    When another hospital attempts to recall live robot "R-01"
    Then the live fleet request is rejected with status 404
