@US02 @BR10
Feature: Authentication and hospital data isolation
  As a System Admin
  I want to see only my hospital's robots and orders
  So that operational data remains private

  @US02
  Scenario: Log in with valid credentials
    Given a System Admin account "admin@alfa.test" exists for "Hospital Alfa"
    When I log in with the correct password
    Then the login succeeds for the System Admin of "Hospital Alfa"

  @US02
  Scenario: Reject wrong credentials without revealing which field is wrong
    Given a System Admin account "admin@alfa-wrong.test" exists for "Hospital Alfa Wrong"
    When I log in with a wrong password
    Then the login is rejected with "Invalid email or password"

  @US02
  Scenario: Log out
    Given a System Admin account "admin@alfa-logout.test" exists for "Hospital Alfa Logout"
    And I am logged in with the correct password
    When I log out
    Then requesting the fleet page is forbidden

  @US02
  Scenario: Another hospital's robot cannot be reached through the API
    Given the US02 Alfa and Beta fleets have robots
    And I am logged in as the System Admin of "Hospital Alfa API"
    When I request a Beta robot by id
    Then the response status is 404

  @US02
  Scenario: An End User cannot reach fleet management
    Given an End User account exists for "Hospital Alfa End User"
    And I am logged in as that End User
    When I request the fleet management page for "Hospital Alfa End User"
    Then the response status is 403

  @US02
  Scenario: Platform Admin opens a hospital in read-only support mode
    Given a Platform Admin and a support hospital exist
    When the Platform Admin opens the support hospital
    Then the support hospital robots are visible
    And creating a robot in support mode is forbidden
