@epic-3 @US-12 @PDP-63 @wip
Feature: Pay for the minutes over the included time
  As a student
  I want each trip to include 45 minutes and to pay only for the extra minutes
  So that I know how much a long trip costs

  Background:
    Given the minimum battery to use an e-bike is 20%
    And the deposit is 20.00 EUR
    And each trip includes 45 minutes and each extra minute costs 0.10 EUR
    And the hubs are:
      | name        | capacity | latitude | longitude |
      | Residências | 10       | 40.6280  | -8.6550   |
      | Biblioteca  | 8        | 40.6320  | -8.6595   |
    And the time is "2026-12-07 09:00"
    And I am logged in as "tiago@ua.pt" with role "USER"
    And I have an active trip on the e-bike "EB-001" that started at hub "Residências"
    And the telemetry source publishes for "EB-001":
      | battery | hub        | lock   | faultCode |
      | 60      | Biblioteca | LOCKED |           |

  Scenario Outline: Only the minutes over the included time are charged
    Given the time is "<end>"
    When I end my trip
    Then the overtime of the trip is <overtime> minutes and costs <cost> EUR

    Examples:
      | end              | overtime | cost |
      | 2026-12-07 09:30 | 0        | 0.00 |
      | 2026-12-07 09:45 | 0        | 0.00 |
      | 2026-12-07 09:46 | 1        | 0.10 |
      | 2026-12-07 10:10 | 25       | 2.50 |
      | 2026-12-07 11:00 | 75       | 7.50 |

  Scenario: Overtime is charged when the trip ends
    Given the time is "2026-12-07 10:10"
    When I end my trip
    Then my payments include:
      | type     | amount | status    |
      | OVERTIME | 2.50   | CONFIRMED |

  Scenario: A trip within the included time has no overtime payment
    Given the time is "2026-12-07 09:30"
    When I end my trip
    Then I have no payment with type "OVERTIME"

  Scenario: A failed overtime payment does not keep the trip open
    Given the payment gateway declines the next payment
    And the time is "2026-12-07 10:10"
    When I end my trip
    Then the trip ends at hub "Biblioteca" at "2026-12-07 10:10"
    And my payments include:
      | type     | amount | status |
      | OVERTIME | 2.50   | FAILED |

  Scenario: The included time and the price come from the configuration
    Given each trip includes 30 minutes and each extra minute costs 0.20 EUR
    And the time is "2026-12-07 09:40"
    When I end my trip
    Then the overtime of the trip is 10 minutes and costs 2.00 EUR
