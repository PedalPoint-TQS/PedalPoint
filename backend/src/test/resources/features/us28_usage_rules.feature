@epic-7 @US-28 @PDP-39
Feature: Set the rules of use
  As the university manager
  I want to set the rules of use of the service
  So that the e-bikes are used the way the university intends

  Background:
    Given I am logged in as "paulo@ua.pt" with role "CLIENT_MANAGER"

  @TEST_PDP-133
  Scenario: The initial rules are the values of the specification
    When I read the usage rules
    Then the usage rules are:
      | maxTripDuration       | 2 hours    |
      | maxBookingAdvanceDays | 7 days     |
      | bookingGraceMinutes   | 10 minutes |
      | minBatteryToUse       | 20%        |
      | maxActiveBookings     | 1          |

  @TEST_PDP-131
  Scenario: Change the usage rules
    When I set the usage rules to:
      | maxTripDuration       | 90 minutes |
      | maxBookingAdvanceDays | 3 days     |
      | bookingGraceMinutes   | 5 minutes  |
      | minBatteryToUse       | 25%        |
      | maxActiveBookings     | 1          |
    And I read the usage rules
    Then the usage rules are:
      | maxTripDuration       | 90 minutes |
      | maxBookingAdvanceDays | 3 days     |
      | bookingGraceMinutes   | 5 minutes  |
      | minBatteryToUse       | 25%        |
      | maxActiveBookings     | 1          |

  @TEST_PDP-132
  Scenario Outline: Invalid values are rejected
    When I set the usage rule "<rule>" to "<value>"
    Then the response status is 400
    And the usage rule "<rule>" still has its previous value

    Examples:
      | rule                  | value       |
      | maxTripDuration       | 0 minutes   |
      | maxTripDuration       | -10 minutes |
      | maxBookingAdvanceDays | 0 days      |
      | bookingGraceMinutes   | 0 minutes   |
      | minBatteryToUse       | 101%        |
      | minBatteryToUse       | -1%         |
      | maxActiveBookings     | 0           |

  # @wip until bookings exist (US-05, PDP-41): the steps of this scenario are written with that story.
  @wip @TEST_PDP-134
  Scenario: A changed rule only applies to new bookings
    Given the time is "2026-12-07 09:00"
    And the hub "Biblioteca" exists
    And the e-bike "EB-001" of type "E_BIKE" is at hub "Biblioteca" with state "AVAILABLE" and battery 80%
    And the e-bike "EB-002" of type "E_BIKE" is at hub "Biblioteca" with state "AVAILABLE" and battery 80%
    And "tiago@ua.pt" has a booking for an e-bike of type "E_BIKE" at hub "Biblioteca" from "2026-12-07 10:00" to "2026-12-07 11:00"
    When I set the usage rule "bookingGraceMinutes" to "5 minutes"
    And "beatriz@ua.pt" has a booking for an e-bike of type "E_BIKE" at hub "Biblioteca" from "2026-12-07 10:00" to "2026-12-07 11:00"
    Then the e-bike of the booking of "tiago@ua.pt" can be picked up until "2026-12-07 10:10"
    And the e-bike of the booking of "beatriz@ua.pt" can be picked up until "2026-12-07 10:05"

  @TEST_PDP-130
  Scenario Outline: Only the university manager and the admin can change the rules
    Given I am logged in as "<email>" with role "<role>"
    When I set the usage rule "maxActiveBookings" to "1"
    Then the response status is <status>

    Examples:
      | email          | role           | status |
      | gestor@ua.pt   | CLIENT_MANAGER | 200    |
      | andre@ua.pt    | ADMIN          | 200    |
      | rui@ua.pt      | OPERATOR       | 403    |
      | tiago@ua.pt    | USER           | 403    |
