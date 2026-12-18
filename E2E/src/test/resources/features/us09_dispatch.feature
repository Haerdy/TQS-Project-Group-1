@e2e
Feature: Robots are dispatched to orders
  As a System Admin
  I want every robot that finishes a delivery to be ready for the next order
  So that no robot sits idle while orders wait

  Background:
    Given I am signed in as "System Admin Aveiro"

  @US09 @BR11
  Scenario: A robot that delivered its order is free for the next one
    Given one of my hospital's robots is on its way with an order
    When it delivers the order
    Then the fleet shows it idle again, carrying no order
