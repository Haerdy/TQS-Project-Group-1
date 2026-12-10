@US02
Feature: Log in and out of my account
  As a user of the platform
  I want to sign in with my email and password and sign out when I am done
  So that only I can act on my behalf and my session does not linger on a shared computer

  Background:
    Given an End User "maria@test" exists at "Hospital Alfa" with password "password" and address "Rua 1"

  @US02
  Scenario: Successful login exposes my identity
    When I log in as "maria@test" with password "password"
    Then the server answers 200 OK and the session knows I am "END_USER" at "Hospital Alfa"
    And GET /api/auth/me returns my name, my fleet and my address "Rua 1"

  @US02
  Scenario: Wrong password is rejected the same way as an unknown email
    When I log in as "maria@test" with password "wrong"
    Then the server answers 401 Unauthorized with message "Invalid email or password"
    When I log in as "unknown@test" with password "password"
    Then the server answers 401 Unauthorized with message "Invalid email or password"

  @US02
  Scenario: Logout clears the session
    Given I am logged in as "maria@test"
    When I log out
    Then GET /api/auth/me answers 401 Unauthorized
