@US06 @BR5 @BR7 @BR10
Feature: Paying for an order (payment sandbox)
  As an End User
  I want to pay for my order with a card when I confirm it
  So that the hospital only delivers orders that are paid for

  The payment gateway is a sandbox: no real money moves. Test card 4242 4242 4242 4242 is approved,
  4000 0000 0000 0002 is declined and 4000 0000 0000 9995 is declined for insufficient funds.

  Background:
    Given I am an End User of "Hospital Alfa" ready to pay for an order

  @US06 @BR7
  Scenario: An approved card pays the frozen total
    When I confirm the order paying with card "4242 4242 4242 4242"
    Then the order is created and paid with the card ending in "4242"
    And the amount paid is the order's frozen total

  @US06
  Scenario Outline: A declined card creates no order
    When I confirm the order paying with card "<card>"
    Then the payment is declined with "<message>"
    And I have no orders

    Examples:
      | card                | message                                |
      | 4000 0000 0000 0002 | Payment declined: the card was refused |
      | 4000 0000 0000 9995 | Payment declined: insufficient funds   |

  @US06
  Scenario: A mistyped card number is rejected before charging
    When I confirm the order paying with card "4242 4242 4242 4241"
    Then the payment is rejected with "Card number is invalid"
    And I have no orders

  @US06
  Scenario: An order cannot be confirmed without payment details
    When I confirm the order without payment details
    Then the payment is rejected with "Payment details are required"
    And I have no orders

  @US08 @BR5
  Scenario: Cancelling before pickup refunds the payment
    Given I paid for an order with card "4242 4242 4242 4242"
    When I cancel the paid order
    Then the payment is refunded in full
