@US01
Feature: End User registration
  As a visitor
  I want to sign up for an account linked to my hospital
  So that I can place delivery orders for my medication

  Background:
    Given a hospital "Hospital Alfa" is on the platform

  @US01
  Scenario: Sign up with a name, email, password and address
    When I register as "Maria Silva" with email "maria@test" and address "Rua 1" for "Hospital Alfa"
    Then the account is created with role "END_USER" and tied to "Hospital Alfa"
    And I can log in as "maria@test"

  @US01
  Scenario: Email must be unique
    Given an End User already exists with email "maria@test"
    When I register as "Someone Else" with email "maria@test" and address "Rua 2" for "Hospital Alfa"
    Then the registration is rejected with "Email already exists"

  @US01
  Scenario: Registration is reachable without being logged in
    When an unauthenticated visitor POSTs the registration form for "new.user@test" at "Hospital Alfa"
    Then the server answers 201 Created
