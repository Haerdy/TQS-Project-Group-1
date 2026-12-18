@e2e
Feature: Onboard a hospital in the web app
  As the Platform Admin
  I want to create a hospital together with its first System Admin
  So that the hospital can start managing its own robots

  @US01
  Scenario: Onboard a hospital whose System Admin can then sign in
    Given I am signed in as "Platform Admin"
    When I onboard a new hospital with its first System Admin
    Then I am told the hospital was created and it is listed with its admin's email and pickup point
    And its System Admin can sign in and finds an empty fleet
    And its System Admin sees the new hospital's name in the menu and on its orders

  @US01 @BR10
  Scenario: Look into a hospital through its read-only support view
    Given I am signed in as "Platform Admin"
    And "Maria Silva" has an order waiting to be delivered
    When I open support for "Hospital Central de Aveiro"
    Then I see its robot "HCA-STD-01" without any way to change it
    And I see "Maria Silva"'s order among its active orders
    And I do not see the other hospital's robot "HUC-STD-01"
