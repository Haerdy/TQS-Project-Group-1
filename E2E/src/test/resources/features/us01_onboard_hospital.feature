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
