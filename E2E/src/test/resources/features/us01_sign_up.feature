@e2e
Feature: A patient who signed up uses the web app
  As a patient who just signed up for an account linked to my hospital
  I want to sign in with the password I chose
  So that I can order my medication to my address

  @US01 @US02
  Scenario: A new patient signs in with the password they chose and orders to their address
    Given a visitor signed up as a patient of "Hospital Aveiro" living at "Rua Nova 5, Aveiro"
    When they sign in with their email and the password they chose
    Then I land on "New order" with the menu "New order, My orders"
    And the destination is already my address "Rua Nova 5, Aveiro"

  @US01 @US02
  Scenario: The demo accounts' password does not open a new patient's account
    Given a visitor signed up as a patient of "Hospital Aveiro" living at "Rua Nova 5, Aveiro"
    When they sign in with their email and the password "password"
    Then I am told "Invalid email or password" and stay on the sign-in form
