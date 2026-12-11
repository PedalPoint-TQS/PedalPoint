@epic-2 @US-07 @PDP-38
Feature: End a trip at a hub
  As a student
  I want to end my trip by locking the e-bike at a hub with free docks
  So that I can leave the e-bike at my destination

  Background:
    Given the minimum battery to use an e-bike is 20%
    And the hubs are:
      | name        | capacity | latitude | longitude |
      | Residências | 10       | 40.6280  | -8.6550   |
      | Biblioteca  | 8        | 40.6320  | -8.6595   |
      | Física      | 2        | 40.6330  | -8.6600   |
    And the time is "2026-12-07 09:00"
    And I am logged in as "tiago@ua.pt" with role "USER"
    And I have an active trip on the e-bike "EB-001" that started at hub "Residências"

  @TEST_PDP-68
  Scenario: End the trip at a hub with free docks
    Given the telemetry source publishes for "EB-001":
      | battery | hub        | lock   | faultCode |
      | 60      | Biblioteca | LOCKED |           |
    And the time is "2026-12-07 09:20"
    When I end my trip
    Then the trip ends at hub "Biblioteca" at "2026-12-07 09:20"
    And the e-bike "EB-001" has state "AVAILABLE" at hub "Biblioteca"

  @TEST_PDP-67
  Scenario Outline: An e-bike below the minimum battery is charging at the end of the trip
    Given the telemetry source publishes for "EB-001":
      | battery   | hub        | lock   | faultCode |
      | <battery> | Biblioteca | LOCKED |           |
    When I end my trip
    Then the trip ends at hub "Biblioteca" at "2026-12-07 09:00"
    And the e-bike "EB-001" has state "<state>" at hub "Biblioteca"

    Examples:
      | battery | state     |
      | 20      | AVAILABLE |
      | 19      | CHARGING  |

  @TEST_PDP-71
  Scenario: The trip continues when the battery drops below the minimum
    When the telemetry source publishes battery 10% for "EB-001"
    Then the e-bike "EB-001" has state "IN_USE"
    And my trip is still active

  @TEST_PDP-72
  Scenario: A full hub suggests the nearest hub with free docks
    Given the hub "Física" has 2 parked e-bikes
    And the telemetry source publishes for "EB-001":
      | battery | hub    | lock   | faultCode |
      | 60      | Física | LOCKED |           |
    When I end my trip
    Then the end of the trip is rejected with the message "This hub is full"
    And the hub "Biblioteca" is suggested
    And my trip is still active

  @TEST_PDP-69
  Scenario: Retired e-bikes do not take a dock
    Given the hub "Física" has 1 parked e-bikes
    And the e-bike "EB-050" of type "E_BIKE" is at hub "Física" with state "RETIRED" and battery 90%
    And the telemetry source publishes for "EB-001":
      | battery | hub    | lock   | faultCode |
      | 60      | Física | LOCKED |           |
    When I end my trip
    Then the trip ends at hub "Física" at "2026-12-07 09:00"

  @TEST_PDP-70
  Scenario: The e-bike must be locked
    Given the telemetry source publishes for "EB-001":
      | battery | hub        | lock     | faultCode |
      | 60      | Biblioteca | UNLOCKED |           |
    When I end my trip
    Then the end of the trip is rejected with the message "Lock the e-bike at a hub to end the trip"
    And my trip is still active

  @TEST_PDP-65
  Scenario: A trip cannot end outside a hub
    Given the telemetry source publishes for "EB-001":
      | battery | hub | lock   | faultCode |
      | 60      |     | LOCKED |           |
    When I end my trip
    Then the end of the trip is rejected with the message "Lock the e-bike at a hub to end the trip"
    And my trip is still active

  @TEST_PDP-66
  Scenario: A user cannot end another user's trip
    Given "beatriz@ua.pt" has an active trip on the e-bike "EB-002"
    When I end the trip of "beatriz@ua.pt"
    Then the response status is 403
