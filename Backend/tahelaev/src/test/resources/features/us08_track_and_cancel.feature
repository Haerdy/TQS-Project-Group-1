@US08 @BR5 @BR10
Feature: Track and cancel my order
  As an End User
  I want to follow my order's status and cancel it before it is picked up
  So that I know when my medication arrives and can stop an order I no longer need

  Background:
    Given I am an End User of "Hospital Alfa" with an order

  @US08
  Scenario: Follow the order through its statuses
    When my order goes through "Assigned", "In transit" and "Delivered"
    Then my order page shows "Created", "Assigned", "In transit" and "Delivered", each with a timestamp

  @US08 @US09
  Scenario: Delivering my order frees its robot for the next order
    Given my order is "Assigned"
    When my order goes through "In transit" and "Delivered"
    Then the robot that carried it is free for the next order
    And my order still shows the robot that delivered it

  @US08
  Scenario: Status changes appear without reloading
    Given my order is "Assigned" and its page is open
    When the robot picks the order up
    Then the page shows "In transit" within 5 seconds

  @US08 @BR5
  Scenario Outline: Cancellation depends on the status
    Given my order is "<status>"
    When I cancel my order
    Then <result>

    Examples:
      | status     | result                                                                       |
      | Created    | my order is cancelled                                                        |
      | Assigned   | my order is cancelled and its robot is available again                       |
      | In transit | the cancellation is refused with "Already picked up — contact the hospital" |
      | Delivered  | the cancellation is refused with "Order already delivered"                   |

  @US08 @BR10
  Scenario: I only see my own orders
    Given another End User of "Hospital Alfa" has an order
    When I open that order
    Then I am told "Order not found"
