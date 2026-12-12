@US07 @BR7
Feature: Preview the itemized cost before confirming
  As an End User
  I want to see an itemized price before I confirm
  So that I know exactly what I pay for the medicines, the transport and each fee

  Background:
    Given my hospital charges 1.50 €/km base, 2.00 €/km refrigerated and a 10 % hospital fee
    And the platform fee is 5 %

  @US07 @BR7
  Scenario: Itemized preview for a base delivery
    Given my cart is worth 40.00 € and the route is 2 km
    When I open the price preview
    Then I see medicines 40.00 €, transport 3.00 € at 1.50 €/km, hospital fee 4.00 € and platform fee 2.15 €
    And the total is 49.15 €

  @US07 @BR7 @BR4
  Scenario: The refrigerated rate applies when refrigeration is required
    Given my cart contains "Insulin pen" and is worth 50.00 € and the route is 3 km
    When I open the price preview
    Then I see medicines 50.00 €, transport 6.00 € at 2.00 €/km, hospital fee 5.00 € and platform fee 2.80 €
    And the total is 63.80 €
    And the preview says refrigerated transport is required

  @US07 @BR7
  Scenario: Prices come from the hospital catalogue, not from the request
    Given the catalogue sells "Paracetamol 500 mg" for 40.00 € and the route is 2 km
    When I open the price preview claiming "Paracetamol 500 mg" costs 0.01 € and needs no refrigeration
    Then I see medicines 40.00 €, transport 3.00 € at 1.50 €/km, hospital fee 4.00 € and platform fee 2.15 €
    And the total is 49.15 €

  @US07 @BR7
  Scenario: A medicine that is not in the catalogue cannot be priced
    When I open the price preview for "Homemade remedy"
    Then the preview is rejected with "Unknown medicine: Homemade remedy"

  @US07
  Scenario: The preview follows the cart
    Given my cart has an item worth 30.00 € and an item worth 10.00 € and the route is 2 km
    And the preview shows a total of 49.15 €
    When I remove the item worth 10.00 €
    Then the preview is recalculated to a total of 37.65 €

  @US07 @BR7
  Scenario: The confirmed price is frozen on the order
    Given I confirmed an order worth 40.00 € with a 2 km route and a total of 49.15 €
    When the hospital later changes its base rate to 2.00 €/km
    Then my order still shows a total of 49.15 €
