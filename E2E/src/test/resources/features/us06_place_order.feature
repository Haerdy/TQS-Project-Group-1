@e2e
Feature: Place a delivery order in the web app
  As an End User
  I want to choose my medicines, see what the delivery costs and confirm the order
  So that I get my medication at home without travelling

  Background:
    Given I am signed in as "Maria Silva"

  @US06 @US07 @US09
  Scenario: Confirm an order with several medicines at the previewed price
    When I add 2 "Paracetamol 500 mg (20 comp)" and 1 "Ibuprofeno 400 mg (20 comp)" to my cart
    And the destination is already my address "Rua da Boavista 12, Aveiro"
    And it will be collected at my hospital's pharmacy "Farmácia Hospitalar Central Aveiro"
    And I confirm the order at the price shown
    Then I see the confirmation with my tracking code and pickup code
    And the order is stored for me with those medicines and that destination, a total weight of 0.22 kg and the price I was shown
    And a robot of my hospital was assigned to it as soon as I confirmed

  @US06
  Scenario: I can have an order delivered somewhere other than my address
    When I add 1 "Ibuprofeno 400 mg (20 comp)" to my cart
    And I have it delivered to "Avenida Lourenço Peixinho 50, Aveiro"
    And I confirm the order at the price shown
    Then I see the confirmation with my tracking code and pickup code
    And the order is stored for me with those medicines and that destination, a total weight of 0.08 kg and the price I was shown

  @US06 @BR4
  Scenario: A temperature-sensitive medicine needs refrigerated transport
    When I add 1 "Insulina Glargina 100 UI/ml" to my cart
    Then I am told "Refrigerated transport required"

  @US07 @BR7
  Scenario Outline: A destination the robots cannot reach is not priced
    When I add 1 "Paracetamol 500 mg (20 comp)" to my cart
    And I have it delivered to "<destination>"
    Then I am told "<reason>"

    Examples:
      | destination                    | reason                                    |
      | Rua de Santa Catarina 1, Porto | This address is outside the delivery area |
      | Rua Nowhere 0                  | We could not find this address            |
