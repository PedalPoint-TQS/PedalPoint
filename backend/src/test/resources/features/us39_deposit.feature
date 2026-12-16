@epic-3 @US-39 @PDP-63
Feature: Hold and release the deposit
  As an end user
  I want the deposit to be held when I start a trip and released when I end it
  So that I know what I pay

  Background:
    Given the minimum battery to use an e-bike is 20%
    And the deposit is 20.00
    And the hubs are:
      | name        | capacity | latitude | longitude |
      | Residências | 10       | 40.6280  | -8.6550   |
      | Biblioteca  | 8        | 40.6320  | -8.6595   |
    And the e-bike "EB-001" has battery 80% at hub "Residências"
    And the time is "2026-12-07 09:00"
    And I am logged in as "tiago@ua.pt" with role "USER"

  @TEST_PDP-165
  Scenario: The deposit is held when the e-bike is unlocked
    When I unlock the e-bike "EB-001"
    Then a trip starts at hub "Residências" at "2026-12-07 09:00"
    And my charges are:
      | type    | amount | status |
      | DEPOSIT | 20.00  | HELD   |

  @TEST_PDP-164
  Scenario: The gateway refuses the deposit
    Given the payment gateway refuses my card
    When I unlock the e-bike "EB-001"
    Then the unlock is rejected with the message "The deposit could not be held"
    And the e-bike "EB-001" has state "AVAILABLE" at hub "Residências"
    And my charges are:
      | type    | amount | status |
      | DEPOSIT | 20.00  | FAILED |

  @TEST_PDP-163
  Scenario: The deposit is released when the trip ends
    Given I have an active trip on the e-bike "EB-001" that started at hub "Residências"
    And the telemetry source publishes for "EB-001":
      | battery | hub        | lock   | faultCode |
      | 70      | Biblioteca | LOCKED |           |
    And the time is "2026-12-07 09:20"
    When I end my trip
    Then the trip ends at hub "Biblioteca" at "2026-12-07 09:20"
    And the deposit is released

  @TEST_PDP-161
  Scenario: The deposit stays held while the trip is active
    Given I have an active trip on the e-bike "EB-001" that started at hub "Residências"
    And the telemetry source publishes for "EB-001":
      | battery | hub | lock     | faultCode |
      | 70      |     | UNLOCKED |           |
    When I end my trip
    Then the end of the trip is rejected with the message "Lock the e-bike at a hub to end the trip"
    And my charges are:
      | type    | amount | status |
      | DEPOSIT | 20.00  | HELD   |

  @TEST_PDP-162
  Scenario: Users only see their own charges
    Given "beatriz@ua.pt" has an active trip on the e-bike "EB-002"
    When I list my charges
    Then I have no charges
