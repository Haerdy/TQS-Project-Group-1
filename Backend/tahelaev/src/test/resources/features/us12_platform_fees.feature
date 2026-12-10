@US12 @BR7
Feature: US12 platform fees and revenue reports

  Scenario Outline: Validate the platform percentage
    Given a platform fee policy exists for a hospital
    When I set the platform percentage to <value> percent
    Then the platform fee change is <result>

    Examples:
      | value | result   |
      | -0.1  | rejected |
      | 0     | accepted |
      | 100   | accepted |
      | 100.1 | rejected |

  @US12 @BR14 @BR7
  Scenario: Monthly revenue report excludes cancelled and failed orders
    Given a platform fee policy exists for a hospital
    And the hospital has three delivered November orders with platform fees 100, 100 and 58 euros
    And the hospital has one cancelled and one failed November order
    When I open the November 2026 report for the hospital
    Then the report shows 3 robots used and 3 deliveries
    And the report shows robot fees 150 euros, platform revenue 258 euros and total 408 euros

  @US12
  Scenario: System Admins cannot see platform revenue
    Given a platform fee policy exists for a hospital
    When a System Admin requests the November 2026 revenue report
    Then the revenue request is forbidden
