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
