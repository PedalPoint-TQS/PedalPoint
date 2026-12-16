@epic-6 @US-25 @PDP-62
Feature: Open and assign maintenance tickets
  As an operator
  I want to open maintenance tickets with a deadline and assign them to a technician
  So that repairs are done within the SLA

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
    And an account exists for "tiago@ua.pt" with role "USER"
    And the time is "2026-12-07 09:00"
    And I am logged in as "rui@ua.pt" with role "OPERATOR"

  @TEST_PDP-159
  Scenario Outline: The deadline depends on the severity
    When I open a ticket of type "REPAIR" with severity "<severity>" for the e-bike "EB-003"
    Then the ticket is open with the SLA deadline "<deadline>"
    And the e-bike "EB-003" has state "MAINTENANCE" at hub "Biblioteca"

    Examples:
      | severity | deadline         |
      | CRITICAL | 2026-12-08 09:00 |
      | NORMAL   | 2026-12-10 09:00 |

  @TEST_PDP-155
  Scenario: An e-bike with an open ticket is not listed for users
    When I open a ticket of type "BATTERY_SWAP" with severity "NORMAL" for the e-bike "EB-003"
    And a user lists the e-bikes at hub "Biblioteca"
    Then the e-bike "EB-003" is not listed

  @TEST_PDP-158
  Scenario Outline: A ticket cannot be opened for an e-bike that is reserved, in use or retired
    Given the e-bike "EB-004" of type "E_BIKE" is at hub "Biblioteca" with state "<state>" and battery 80%
    When I open a ticket of type "REPAIR" with severity "CRITICAL" for the e-bike "EB-004"
    Then the ticket is rejected with the message "A ticket cannot be opened for an e-bike that is reserved, in use or retired"
    And the e-bike "EB-004" has state "<state>"

    Examples:
      | state    |
      | RESERVED |
      | IN_USE   |
      | RETIRED  |

  @TEST_PDP-156
  Scenario: Assign a ticket to a technician
    Given I opened a ticket of type "REPAIR" with severity "CRITICAL" for the e-bike "EB-003"
    When I assign the ticket to "sofia@ua.pt"
    Then the ticket is in the ticket list of "sofia@ua.pt"

  @TEST_PDP-157
  Scenario: Tickets are only assigned to technicians
    Given I opened a ticket of type "REPAIR" with severity "CRITICAL" for the e-bike "EB-003"
    When I assign the ticket to "tiago@ua.pt"
    Then the assignment is rejected with the message "User is not a technician"

  @TEST_PDP-154
  Scenario: Only operators open tickets
    Given I am logged in as "sofia@ua.pt" with role "TECHNICIAN"
    When I open a ticket of type "REPAIR" with severity "CRITICAL" for the e-bike "EB-003"
    Then the response status is 403
