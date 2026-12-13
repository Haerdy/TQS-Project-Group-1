@US06 @BR3 @BR4 @BR10
Feature: Delivery order management
  As an End User
  I want to put several medicines into one order, choose where it goes, and mark it urgent
  So that I get all my medication in one safe delivery without travelling

  Background:
    Given I am logged in as an End User of "Hospital Alfa"
    And "Hospital Alfa" has an active standard robot that carries 10 kg
    And "Hospital Alfa" collects its orders at "Main Pharmacy"

  @US06
  Scenario: Create an order with several medicines
    Given the catalogue has "Paracetamol 500 mg" (0.1 kg, 3.50 €) and "Ibuprofen 400 mg" (0.1 kg, 4.00 €)
    When I add 2 "Paracetamol 500 mg" and 1 "Ibuprofen 400 mg"
    And I set destination "Rua das Flores 10, Aveiro" and priority "Normal"
    And I confirm the order
    Then the order is saved with status "Created" and total weight 0.3 kg
    And the order is picked up at "Main Pharmacy"

  @US06
  Scenario: The pickup point is always the hospital's, whatever the request says
    Given the catalogue has "Paracetamol 500 mg" (0.1 kg, 3.50 €) and "Ibuprofen 400 mg" (0.1 kg, 4.00 €)
    When I add 1 "Paracetamol 500 mg" and 1 "Ibuprofen 400 mg"
    And my request asks for pickup at "Rua Falsa 1, Aveiro"
    And I confirm the order
    Then the order is picked up at "Main Pharmacy"

  @US06 @US09
  Scenario: A confirmed order is given a robot automatically
    Given "Hospital Alfa" has an idle robot ready to deliver
    And the catalogue has "Paracetamol 500 mg" (0.1 kg, 3.50 €) and "Ibuprofen 400 mg" (0.1 kg, 4.00 €)
    When I add 1 "Paracetamol 500 mg" and 1 "Ibuprofen 400 mg"
    And I confirm the order
    Then the order is saved with status "Assigned" and total weight 0.2 kg
    And the order has a robot on its way

  @US06 @BR4
  Scenario: A temperature-sensitive item requires refrigerated transport
    When I add 1 "Insulin pen" (temperature-sensitive) to my cart
    Then the cart shows "Refrigerated transport required"

  @US06 @BR4
  Scenario: Refrigerated items are refused when the hospital has no refrigerated robot
    Given "Hospital Alfa" has no active refrigerated robot
    When I try to confirm an order containing "Insulin pen"
    Then the order is rejected with "Refrigerated delivery is not available right now"

  @US06 @BR3
  Scenario Outline: Order weight must fit the largest robot in the fleet
    Given the largest active robot in "Hospital Alfa" carries 10 kg
    When I confirm an order weighing <weight> kg
    Then the order is <result>

    Examples:
      | weight | result                                                     |
      | 10.0   | created                                                    |
      | 10.1   | rejected with "This order is too heavy for a single robot" |

  @US06
  Scenario Outline: Required fields
    When I confirm an order with <missing>
    Then the order is rejected with "<message>"

    Examples:
      | missing        | message                   |
      | an empty cart  | Add at least one medicine |
      | no destination | Destination is required   |

  @US06
  Scenario: Mark an order as urgent
    When I confirm an order with priority "Urgent"
    Then the order shows the "Urgent" tag in my order list and in the System Admin's order list
