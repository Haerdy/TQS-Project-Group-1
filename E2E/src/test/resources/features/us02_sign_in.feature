@e2e
Feature: Sign in to the web app
  As a user of a hospital or of the platform
  I want to sign in with my email and password
  So that I see only what my role and my hospital allow

  @US02
  Scenario: A wrong password is refused
    When "Maria Silva" signs in with the password "not-her-password"
    Then I am told "Invalid email or password" and stay on the sign-in form

  @US02 @BR10
  Scenario Outline: Each role lands on its own pages
    Given I am signed in as "<user>"
    Then I land on "<home>" with the menu "<menu>"

    Examples:
      | user                | home      | menu                   |
      | Maria Silva         | New order | New order, My orders   |
      | System Admin Aveiro | Fleet     | Fleet, Orders, Alerts  |
      | Platform Admin      | Hospitals | Hospitals, Revenue     |

  @US02
  Scenario: The session survives a reload
    Given I am signed in as "Maria Silva"
    When I reload the page
    Then I am still signed in as "Maria Silva"

  @US02
  Scenario: Signing out ends the session
    Given I am signed in as "Maria Silva"
    When I sign out
    And I reload the page
    Then I am on the sign-in form
