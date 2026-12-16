@epic-3 @US-12 @PDP-63
Feature: Pay for the overtime of a trip
  As an end user
  I want any overtime to be charged when I end a trip
  So that I know what I pay

  Background:
    Given the minimum battery to use an e-bike is 20%
    And the rules allow 45 minutes per trip and overtime costs 0.10 per minute
    And the hubs are:
      | name        | capacity | latitude | longitude |
      | Residências | 10       | 40.6280  | -8.6550   |
      | Biblioteca  | 8        | 40.6320  | -8.6595   |
    And the time is "2026-12-07 10:00"
    And I am logged in as "tiago@ua.pt" with role "USER"

  @TEST_PDP-174
  Scenario: Overtime is charged at the end of a trip
    Given I started a trip 55 minutes ago
    When I end the trip
    Then a charge of 1.00 for 10 minutes of overtime is recorded
    And the deposit is released

  @TEST_PDP-176
  Scenario Outline: Only the minutes over the included time are charged
    Given I started a trip <duration> minutes ago
    When I end the trip
    Then the overtime of the trip is <overtime> minutes and costs <cost>

    Examples:
      | duration | overtime | cost |
      | 30       | 0        | 0.00 |
      | 45       | 0        | 0.00 |
      | 46       | 1        | 0.10 |
      | 70       | 25       | 2.50 |
      | 120      | 75       | 7.50 |

  @TEST_PDP-175
  Scenario: A trip within the included time has no overtime charge
    Given I started a trip 30 minutes ago
    When I end the trip
    Then I have no charge of type "OVERTIME"
    And the deposit is released

  @TEST_PDP-173
  Scenario: A refused overtime charge does not keep the trip open
    Given I started a trip 70 minutes ago
    And the payment gateway refuses my card
    When I end the trip
    Then the trip ends at hub "Biblioteca" at "2026-12-07 10:00"
    And my charges are:
      | type     | amount | status   |
      | DEPOSIT  | 20.00  | RELEASED |
      | OVERTIME | 2.50   | FAILED   |
