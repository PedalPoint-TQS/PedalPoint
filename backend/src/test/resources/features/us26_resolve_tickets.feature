@epic-6 @US-26 @PDP-62
Feature: Resolve maintenance tickets
  As a technician
  I want to see my tickets by severity and deadline and close them when the work is done
  So that the most urgent repairs are done first and the e-bikes return to service

  Background:
    Given the minimum battery to use an e-bike is 20%
    And the SLA deadlines are:
      | severity | deadline |
      | CRITICAL | 24 hours |
      | NORMAL   | 72 hours |
    And the hubs are:
      | name       | capacity | latitude | longitude |
      | Biblioteca | 8        | 40.6320  | -8.6595   |
    And the e-bike "EB-003" of type "E_BIKE" is at hub "Biblioteca" with state "AVAILABLE" and battery 80%
    And an account exists for "sofia@ua.pt" with role "TECHNICIAN"
    And an account exists for "joao@ua.pt" with role "TECHNICIAN"

  @TEST_PDP-146
  Scenario: Tickets are ordered by severity, then by deadline
    Given these tickets are assigned to "sofia@ua.pt":
      | ticket | severity | deadline         |
      | T-1    | NORMAL   | 2026-12-08 10:00 |
      | T-2    | CRITICAL | 2026-12-08 12:00 |
      | T-3    | CRITICAL | 2026-12-07 18:00 |
    And I am logged in as "sofia@ua.pt" with role "TECHNICIAN"
    When I list my tickets
    Then the tickets are listed in the order "T-3, T-2, T-1"

  @TEST_PDP-144
  Scenario: A technician only sees their own tickets
    Given these tickets are assigned to "sofia@ua.pt":
      | ticket | severity | deadline         |
      | T-1    | NORMAL   | 2026-12-08 10:00 |
    And these tickets are assigned to "joao@ua.pt":
      | ticket | severity | deadline         |
      | T-4    | CRITICAL | 2026-12-08 09:00 |
    And I am logged in as "sofia@ua.pt" with role "TECHNICIAN"
    When I list my tickets
    Then the tickets are listed in the order "T-1"

  @TEST_PDP-145
  Scenario Outline: Closing the last open ticket returns the e-bike to service
    Given the e-bike "EB-005" of type "E_BIKE" is at hub "Biblioteca" with state "AVAILABLE" and battery <battery>%
    And a ticket of type "REPAIR" with severity "CRITICAL" is open for "EB-005" and assigned to "sofia@ua.pt"
    And I am logged in as "sofia@ua.pt" with role "TECHNICIAN"
    And the time is "2026-12-07 15:00"
    When I close the ticket
    Then the ticket is closed at "2026-12-07 15:00"
    And the e-bike "EB-005" has state "<state>" at hub "Biblioteca"

    Examples:
      | battery | state     |
      | 80      | AVAILABLE |
      | 20      | AVAILABLE |
      | 19      | CHARGING  |

  @TEST_PDP-148
  Scenario: The e-bike stays in maintenance while another ticket is open
    Given a ticket of type "REPAIR" with severity "CRITICAL" is open for "EB-003" and assigned to "sofia@ua.pt"
    And a ticket of type "BATTERY_SWAP" with severity "NORMAL" is open for "EB-003" and assigned to "sofia@ua.pt"
    And I am logged in as "sofia@ua.pt" with role "TECHNICIAN"
    When I close the ticket of type "REPAIR" for "EB-003"
    Then the e-bike "EB-003" has state "MAINTENANCE" at hub "Biblioteca"

  @TEST_PDP-147
  Scenario: A technician cannot close a ticket assigned to someone else
    Given a ticket of type "REPAIR" with severity "CRITICAL" is open for "EB-003" and assigned to "joao@ua.pt"
    And I am logged in as "sofia@ua.pt" with role "TECHNICIAN"
    When I close the ticket
    Then the closing is rejected with status 403 and the message "This ticket is not assigned to you"
    And the e-bike "EB-003" has state "MAINTENANCE" at hub "Biblioteca"

  @TEST_PDP-149
  Scenario: A closed ticket cannot be closed again
    Given a ticket of type "REPAIR" with severity "CRITICAL" is open for "EB-003" and assigned to "sofia@ua.pt"
    And I am logged in as "sofia@ua.pt" with role "TECHNICIAN"
    And I closed the ticket
    When I close the ticket
    Then the closing is rejected with status 409 and the message "This ticket is already closed"
