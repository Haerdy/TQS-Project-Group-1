@e2e
Feature: Watch the fleet and act on alerts in the web app
  As a System Admin
  I want to see my hospital's alerts and stop or restart a robot on its way
  So that problems are handled before they delay a delivery

  Background:
    Given I am signed in as "System Admin Aveiro"

  @US11 @BR8
  Scenario: A low-battery alert is shown and acknowledged
    Given an active robot of my hospital reports a battery of 15 %
    When I open the alerts
    Then I see an open "Low battery" alert about that robot, at 15 %
    When I acknowledge the alert about that robot
    Then the alert leaves the open alerts and is in the history as acknowledged by me

  @US11
  Scenario: Pause and resume a robot on its way
    Given one of my hospital's robots is on its way with an order
    When I pause that robot
    Then the fleet shows it as paused, with a way to resume it
    When I resume it
    Then the fleet shows it on its way again
