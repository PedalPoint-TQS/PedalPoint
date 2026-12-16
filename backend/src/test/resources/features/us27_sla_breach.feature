@epic-6 @US-27 @PDP-62
Feature: Mark SLA breaches
  As the university manager
  I want tickets past their deadline to be marked
  So that I can follow how well the operator meets the SLA

  Background:
    Given the SLA deadlines are:
      | severity | deadline |
      | CRITICAL | 24 hours |
      | NORMAL   | 72 hours |
    And the hubs are:
      | name       | capacity | latitude | longitude |
      | Biblioteca | 8        | 40.6320  | -8.6595   |
    And the e-bike "EB-003" of type "E_BIKE" is at hub "Biblioteca" with state "AVAILABLE" and battery 80%
    And an account exists for "sofia@ua.pt" with role "TECHNICIAN"
    And the time is "2026-12-07 09:00"
    And a ticket of type "REPAIR" with severity "CRITICAL" is open for "EB-003" and assigned to "sofia@ua.pt"

  @TEST_PDP-151
  Scenario Outline: An open ticket is out of the SLA after its deadline
    Given the time is "<now>"
    And I am logged in as "rui@ua.pt" with role "OPERATOR"
    When I list the open tickets
    Then the ticket of "EB-003" is <marked> as out of the SLA

    Examples:
      | now              | marked     |
      | 2026-12-08 09:00 | not marked |
      | 2026-12-08 09:01 | marked     |

  @TEST_PDP-152
  Scenario Outline: A ticket closed after its deadline counts as an SLA breach
    Given I am logged in as "sofia@ua.pt" with role "TECHNICIAN"
    And the time is "<closed at>"
    When I close the ticket
    Then the ticket <counts> as an SLA breach

    Examples:
      | closed at        | counts         |
      | 2026-12-08 09:00 | does not count |
      | 2026-12-08 09:01 | counts         |
