Feature: Hospital onboarding
  As a Platform Admin
  I want to create a hospital with its first System Admin
  So that each new client starts with separate data

  @US01
  Scenario: Create a new hospital tenant
    Given I am logged in as a Platform Admin
    When I create hospital "Hospital Alfa" with System Admin "admin@alfa.test"
    Then the hospital "Hospital Alfa" exists with status "Active"
    And System Admin "admin@alfa.test" belongs to "Hospital Alfa"

  @US01
  Scenario: Reject a duplicate hospital name
    Given the hospital "Hospital Alfa" already exists
    When I create hospital "hospital alfa" with System Admin "other@alfa.test"
    Then no hospital is created by the request
    And I see the error "A hospital with this name already exists"

  @US01 @BR10
  Scenario: A new hospital starts with no fleet or orders
    Given I am logged in as a Platform Admin
    When I create hospital "Hospital Beta" with System Admin "admin@beta.test"
    When System Admin "admin@beta.test" logs in with password "temporary-password"
    Then their fleet list and order list are empty

  @US01 @BR10
  Scenario: Only a Platform Admin can onboard hospitals
    Given I am logged in as a System Admin
    When I request the hospital onboarding page
    Then access is denied with status 403
