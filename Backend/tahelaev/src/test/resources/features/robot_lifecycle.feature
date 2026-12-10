@US04 @BR6 @TG-11
Feature: Robot Lifecycle Management
  As a System Admin
  I want to move a robot through its lifecycle states
  So that operational availability and retirement are enforced

  Scenario: Activate a newly registered robot
    Given a robot "HCA-STD-01" exists in lifecycle state "REGISTERED"
    When the System Admin transitions the robot lifecycle to "ACTIVE" by "admin@alfa.test"
    Then the robot lifecycle state becomes "ACTIVE"
    And the robot operational status becomes "IDLE"
    And an audit log entry is recorded from "REGISTERED" to "ACTIVE" by "admin@alfa.test"

  Scenario Outline: Allowed lifecycle transitions succeed
    Given a robot "HCA-STD-02" exists in lifecycle state "<from>"
    When the System Admin transitions the robot lifecycle to "<to>" by "admin@alfa.test"
    Then the robot lifecycle state becomes "<to>"

    Examples:
      | from           | to             |
      | REGISTERED     | ACTIVE         |
      | REGISTERED     | RETIRED        |
      | ACTIVE         | OUT_OF_SERVICE |
      | OUT_OF_SERVICE | ACTIVE         |
      | ACTIVE         | RETIRED        |
      | OUT_OF_SERVICE | RETIRED        |

  Scenario Outline: Forbidden lifecycle transitions are rejected
    Given a robot "HCA-STD-03" exists in lifecycle state "<from>"
    When the System Admin attempts to transition the robot lifecycle to "<to>"
    Then the transition is rejected with HTTP 409 and message "Transition not allowed"
    And the robot lifecycle state remains "<from>"

    Examples:
      | from           | to             |
      | RETIRED        | ACTIVE         |
      | RETIRED        | OUT_OF_SERVICE |
      | RETIRED        | REGISTERED     |
      | ACTIVE         | REGISTERED     |
      | OUT_OF_SERVICE | REGISTERED     |

  Scenario: Block taking a robot out of service during an active delivery
    Given a robot "HCA-STD-04" is in lifecycle state "ACTIVE" with an active delivery
    When the System Admin attempts to transition the robot lifecycle to "OUT_OF_SERVICE"
    Then the transition is rejected with HTTP 409 and message "Robot has an active delivery"
    And the robot lifecycle state remains "ACTIVE"

  Scenario: Menu exposes only valid next lifecycle states
    Given a robot "HCA-STD-05" exists in lifecycle state "REGISTERED"
    When the System Admin requests the allowed lifecycle transitions
    Then the allowed next states are "ACTIVE, RETIRED"