@e2e
Feature: Monthly revenue report in the web app
  As the Platform Admin
  I want a monthly revenue report per hospital
  So that I know what each hospital owes the platform

  @US12
  Scenario: Generate a hospital's report for the current month
    Given I am signed in as "Platform Admin"
    And Hospital Aveiro delivered an order this month
    When I generate the revenue report of "Hospital Central de Aveiro" for this month
    Then the report shows the robots used, robot fees, platform revenue and total of Hospital Aveiro

  @US01 @US12
  Scenario: A newly onboarded hospital can be picked for a report
    Given I am signed in as "Platform Admin"
    And I onboard a new hospital with its first System Admin
    When I generate the revenue report of the new hospital for this month
    Then the report shows that the new hospital used no robots and owes nothing yet
