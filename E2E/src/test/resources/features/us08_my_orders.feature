@e2e
Feature: Follow my orders in the web app
  As an End User
  I want to find the orders I placed and see their details
  So that I know what is coming and how to collect it

  @US08
  Scenario: An order I placed opens with its tracking code, pickup code and medicines
    Given "Maria Silva" has an order with 2 "Paracetamol 500 mg (20 comp)"
    And I am signed in as "Maria Silva"
    When I open "Maria Silva"'s order from my orders
    Then I see the order's tracking code, pickup code and medicines

  @US08 @BR10
  Scenario: Another patient's order is not in my list
    Given "Maria Silva" has an order with 1 "Ibuprofeno 400 mg (20 comp)"
    And "Ana Pereira" has an order with 1 "Paracetamol 500 mg (20 comp)"
    And I am signed in as "Ana Pereira"
    When I open my orders
    Then I see "Ana Pereira"'s order but not "Maria Silva"'s

  @US08
  Scenario: I find my order by its tracking code
    Given "Maria Silva" has an order with 1 "Paracetamol 500 mg (20 comp)"
    And I am signed in as "Maria Silva"
    When I track "Maria Silva"'s order by its tracking code
    Then I see the order's tracking code, pickup code and medicines

  @US08 @BR10
  Scenario: Another patient's tracking code finds nothing
    Given "Maria Silva" has an order with 1 "Paracetamol 500 mg (20 comp)"
    And I am signed in as "Ana Pereira"
    When I track "Maria Silva"'s order by its tracking code
    Then I am told "No order with that tracking code." and the order does not open

  @US06 @US08 @BR10
  Scenario: An order is always placed for the signed-in patient
    Given "Ana Pereira" places an order naming "Maria Silva" as the patient
    And I am signed in as "Ana Pereira"
    When I open my orders
    Then I see that order in my list
    And it is stored as "Ana Pereira"'s order at her own hospital
