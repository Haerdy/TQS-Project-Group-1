@e2e
Feature: Cancel my order in the web app
  As an End User
  I want to cancel an order until a robot picks it up
  So that I do not receive medication I no longer need

  # Ana Pereira's hospital (Coimbra) is not run by the fleet simulator, so her assigned orders wait for the
  # scenario to report the pickup instead of leaving at once.
  Background:
    Given I am signed in as "Ana Pereira"

  @US08 @BR5
  Scenario: Cancel an order that is still waiting for a robot
    Given I have an order waiting for a robot
    When I open the order and cancel it
    Then the order page says the order is cancelled and offers no cancellation
    And the order is stored as cancelled

  @US08 @BR5
  Scenario: Cancelling an order that has a robot frees the robot
    Given I have an order assigned to a robot
    When I open the order and cancel it
    Then the order page says the order is cancelled and offers no cancellation
    And the order is stored as cancelled
    And its robot is available again

  @US08 @BR5
  Scenario: Once the robot picks up my order, its open page stops offering cancellation
    Given I have an order assigned to a robot
    And I have the order's page open
    When the robot picks the order up
    Then within 5 seconds the page shows the order in transit, with the time it was picked up
    And the page no longer offers to cancel the order
    And cancelling it anyway is refused with "Already picked up — contact the hospital"
