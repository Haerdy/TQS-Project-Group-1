Feature: Simulated robot telemetry
  As a System Admin
  I want every active robot to report a simulated position, battery level, operational status and, for refrigerated robots, internal temperature
  So that I can operate and test the fleet realistically without physical hardware

  Background:
    Given a hospital fleet "Hospital Alfa" exists for simulation

  @US05
  Scenario: A robot follows its route and reports its position
    Given simulation robot "R-01" is "Active" and assigned order "O-100" from "Pharmacy" to "Ward 3" (2.0 km)
    When the simulation runs along the planned route for "R-01"
    Then simulated robot "R-01" reports status "En route" and a new position at least every 2 seconds
    And simulated robot "R-01" reaches "Ward 3" along the planned route

  @US05 @BR2
  Scenario: Battery drains with distance
    Given simulation robot "R-01" has 80 % battery
    When simulated robot "R-01" travels 2.0 km in simulation
    Then simulated robot "R-01" has battery level below 80 %

  @US05 @BR8
  Scenario: An idle robot below the threshold goes to charge
    Given simulation robot "R-02" is "Idle" with 19 % battery
    When the next simulation tick runs
    Then simulated robot "R-02" reports status "Charging"
    And when simulated robot "R-02" charges to 100 % it reports status "Idle"

  @US05 @BR9
  Scenario Outline: Refrigerated temperature is checked against the safe range
    Given simulated refrigerated robot "R-01" is carrying order "O-100"
    When the simulator reports an internal temperature of <temp> °C for "R-01"
    Then the simulated temperature reading for "R-01" is marked "<state>"

    Examples:
      | temp | state        |
      | 1.9  | out of range |
      | 2.0  | in range     |
      | 8.0  | in range     |
      | 8.1  | out of range |

  @US05
  Scenario: A simulated malfunction takes the robot offline
    Given simulation robot "R-02" is "En route"
    When the simulator injects a malfunction on "R-02"
    Then simulated robot "R-02" reports status "Offline" and its position stops changing
    And a simulation malfunction event with a timestamp is recorded for "R-02"

  @US05
  Scenario: Robots that are not Active are not simulated
    Given simulation robot "R-05" is "Out of service"
    When the simulation advances 5 ticks
    Then simulated robot "R-05" reports status "Offline" and does not move

  @US05
  Scenario: A fixed seed makes a run repeatable
    Given the simulation is prepared for two runs with seed 42 and the same fleet
    When both simulation runs advance 100 ticks
    Then both simulation runs produce identical positions, battery levels and malfunction events
