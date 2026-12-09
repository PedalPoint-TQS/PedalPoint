@epic-3 @US-39 @PDP-63 @wip
Feature: Pay and get back the deposit
  As a student without a pass
  I want to pay a deposit when I unlock an e-bike and get it back when I end the trip
  So that the operator is covered while I have the e-bike and I pay nothing for a trip without damage

  Background:
    Given the minimum battery to use an e-bike is 20%
    And the deposit is 20.00 EUR
    And the hubs are:
      | name        | capacity | latitude | longitude |
      | Residências | 10       | 40.6280  | -8.6550   |
      | Biblioteca  | 8        | 40.6320  | -8.6595   |
    And the e-bike "EB-001" of type "E_BIKE" is at hub "Residências" with state "AVAILABLE" and battery 80%
    And the time is "2026-12-07 09:00"
    And I am logged in as "tiago@ua.pt" with role "USER"

  Scenario: The deposit is charged when the e-bike is unlocked
    When I unlock the e-bike "EB-001"
    Then the e-bike "EB-001" has state "IN_USE"
    And my payments are:
      | type    | amount | status    |
      | DEPOSIT | 20.00  | CONFIRMED |

  Scenario: The e-bike is not unlocked when the deposit payment fails
    Given the payment gateway declines the next payment
    When I unlock the e-bike "EB-001"
    Then the unlock is rejected with the message "Deposit payment failed"
    And the e-bike "EB-001" has state "AVAILABLE" at hub "Residências"
    And my payments are:
      | type    | amount | status |
      | DEPOSIT | 20.00  | FAILED |

  Scenario: The deposit is refunded when the trip ends
    Given I unlocked the e-bike "EB-001"
    And the telemetry source publishes for "EB-001":
      | battery | hub        | lock   | faultCode |
      | 70      | Biblioteca | LOCKED |           |
    And the time is "2026-12-07 09:20"
    When I end my trip
    Then my payments are:
      | type    | amount | status    |
      | DEPOSIT | 20.00  | CONFIRMED |
      | REFUND  | 20.00  | CONFIRMED |

  Scenario: The deposit is not refunded while the trip is still active
    Given I unlocked the e-bike "EB-001"
    And the telemetry source publishes for "EB-001":
      | battery | hub | lock     | faultCode |
      | 70      |     | UNLOCKED |           |
    When I end my trip
    Then the end of the trip is rejected with the message "Lock the e-bike at a hub to end the trip"
    And my payments are:
      | type    | amount | status    |
      | DEPOSIT | 20.00  | CONFIRMED |

  Scenario: Users only see their own payments
    Given "beatriz@ua.pt" has a confirmed payment of 20.00 EUR with type "DEPOSIT"
    When I call GET /api/payments
    Then the response status is 200
    And I have no payments
