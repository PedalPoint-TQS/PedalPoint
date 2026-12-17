@epic-9 @US-33 @PDP-460
Feature: Business KPIs for the university manager
  As the university manager
  I want to see the service KPIs for a period
  So that I can check the SLA

  The period goes from the start of "from" to the end of "to" (UTC, the zone of the application clock) and is cut at
  the current time. Rates are between 0 and 1 with 3 decimals; the mean time to repair has 1 decimal. A rate is null
  without time in service and the mean time to repair is null without tickets closed in the period.

  Background:
    Given the availability target of the SLA is 90%
    And the hub "Biblioteca" exists
    And the time is "2026-12-10 09:00"
    And I am logged in as "paulo@ua.pt" with role "CLIENT_MANAGER"

  @TEST_PDP-485
  Scenario: Utilization and availability come from the state history of the e-bikes in service
    Given the e-bike "EB-001" at hub "Biblioteca" had these states:
      | from             | state       |
      | 2026-11-30 08:00 | AVAILABLE   |
      | 2026-12-01 10:00 | IN_USE      |
      | 2026-12-01 14:00 | CHARGING    |
      | 2026-12-01 15:00 | AVAILABLE   |
      | 2026-12-02 08:00 | MAINTENANCE |
      | 2026-12-02 20:00 | AVAILABLE   |
    And the e-bike "EB-002" at hub "Biblioteca" had these states:
      | from             | state     |
      | 2026-12-02 00:00 | AVAILABLE |
      | 2026-12-02 06:00 | IN_USE    |
      | 2026-12-02 09:00 | AVAILABLE |
      | 2026-12-02 12:00 | RETIRED   |
    When I request the KPIs from "2026-12-01" to "2026-12-02"
    Then the response status is 200
    And the KPIs are:
      | utilizationRate    | 0.117 |
      | availabilityRate   | 0.800 |
      | availabilityTarget | 0.900 |

  @TEST_PDP-489
  Scenario: A period that ends in the future is cut at the current time
    Given the time is "2026-12-02 12:00"
    And the e-bike "EB-003" at hub "Biblioteca" had these states:
      | from             | state     |
      | 2026-11-30 08:00 | AVAILABLE |
      | 2026-12-02 06:00 | IN_USE    |
    When I request the KPIs from "2026-12-01" to "2026-12-03"
    Then the KPIs are:
      | utilizationRate  | 0.167 |
      | availabilityRate | 1.000 |
    And the trips per day are:
      | date       | count |
      | 2026-12-01 | 0     |
      | 2026-12-02 | 0     |

  @TEST_PDP-490
  Scenario: Trips per day count the trips started on each day, including days without trips
    Given these trips were made with the e-bike "EB-004" from hub "Biblioteca":
      | started at       | ended at         |
      | 2026-11-30 23:59 | 2026-12-01 00:20 |
      | 2026-12-01 09:00 | 2026-12-01 09:15 |
      | 2026-12-01 18:30 | 2026-12-01 19:00 |
      | 2026-12-03 23:59 | 2026-12-04 00:10 |
      | 2026-12-04 00:00 | 2026-12-04 00:30 |
    When I request the KPIs from "2026-12-01" to "2026-12-03"
    Then the trips per day are:
      | date       | count |
      | 2026-12-01 | 2     |
      | 2026-12-02 | 0     |
      | 2026-12-03 | 1     |

  @TEST_PDP-483
  Scenario: The mean time to repair is the average time of the tickets closed in the period
    Given these tickets of the e-bike "EB-005" at hub "Biblioteca":
      | opened at        | closed at        |
      | 2026-12-01 09:00 | 2026-12-01 15:00 |
      | 2026-11-30 20:00 | 2026-12-02 08:00 |
      | 2026-12-05 10:00 | 2026-12-05 10:30 |
      | 2026-12-06 09:00 | 2026-12-08 09:00 |
      | 2026-12-07 11:00 |                  |
    When I request the KPIs from "2026-12-01" to "2026-12-07"
    Then the KPIs are:
      | meanTimeToRepairHours | 14.2 |

  @TEST_PDP-488
  Scenario: A period without data has no rates and lists its days with zero trips
    When I request the KPIs from "2026-10-01" to "2026-10-02"
    Then the response status is 200
    And the KPIs are:
      | utilizationRate       | null  |
      | availabilityRate      | null  |
      | availabilityTarget    | 0.900 |
      | meanTimeToRepairHours | null  |
    And the trips per day are:
      | date       | count |
      | 2026-10-01 | 0     |
      | 2026-10-02 | 0     |

  @TEST_PDP-486
  Scenario: The start of the period cannot be after its end
    When I request the KPIs from "2026-12-03" to "2026-12-01"
    Then the response status is 400
    And the response contains "The start of the period cannot be after its end"

  @TEST_PDP-487
  Scenario: The period cannot be longer than 366 days
    When I request the KPIs from "2025-12-10" to "2026-12-10"
    Then the response status is 200
    When I request the KPIs from "2025-12-09" to "2026-12-10"
    Then the response status is 400
    And the response contains "The period cannot be longer than 366 days"

  @TEST_PDP-482
  Scenario Outline: Only the university manager and the admin can see the KPIs
    Given I am logged in as "<email>" with role "<role>"
    When I request the KPIs from "2026-12-01" to "2026-12-02"
    Then the response status is <status>

    Examples:
      | email        | role           | status |
      | gestor@ua.pt | CLIENT_MANAGER | 200    |
      | andre@ua.pt  | ADMIN          | 200    |
      | rui@ua.pt    | OPERATOR       | 403    |
      | sofia@ua.pt  | TECHNICIAN     | 403    |
      | tiago@ua.pt  | USER           | 403    |

  @TEST_PDP-484
  Scenario: The KPIs need a login
    When I request the KPIs from "2026-12-01" to "2026-12-02" without a token
    Then the response status is 401
