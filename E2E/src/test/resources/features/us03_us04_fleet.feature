@e2e
Feature: Manage my hospital's robots in the web app
  As a System Admin
  I want to register my hospital's robots and move them through their lifecycle
  So that only robots that are ready take deliveries

  Background:
    Given I am signed in as "System Admin Aveiro"

  @US03
  Scenario: Register a robot
    When I register a "Refrigerated" robot that carries "12" kg
    Then the fleet lists it as a "Refrigerated" robot carrying "12" kg, not yet activated
    And it is stored in my hospital as a registered "REFRIGERATED" robot carrying 12.0 kg

  @US04 @BR6
  Scenario: Activate a registered robot
    Given my hospital has a robot that was registered but never activated
    When I activate it
    Then it is active and can only be taken out of service or retired
    And it can no longer be deleted

  @US03
  Scenario: Delete a robot that was never activated
    Given my hospital has a robot that was registered but never activated
    When I delete it
    Then it is no longer in my fleet

  @US03 @BR10
  Scenario: I see only my own hospital's robots
    When I open the fleet
    Then I see my hospital's robot "HCA-STD-01" but not the other hospital's robot "HUC-STD-01"
