@epic-2 @US-05 @PDP-41
Feature: Book an e-bike for a period
  As a student
  I want to book an e-bike of a given type at a hub for a period
  So that I know an e-bike will be there when I need it

  Background:
    Given the usage rules in force are:
      | maxTripDuration       | 2 hours    |
      | maxBookingAdvanceDays | 7 days     |
      | bookingGraceMinutes   | 10 minutes |
      | minBatteryToUse       | 20%        |
      | maxActiveBookings     | 1          |
    And the time is "2026-12-07 09:00"
    And the hub "Biblioteca" exists
    And I am logged in as "tiago@ua.pt" with role "USER"

  @TEST_PDP-125
  Scenario: Book an e-bike type at a hub for a period
    Given the e-bike "EB-001" of type "E_BIKE" is at hub "Biblioteca" with state "AVAILABLE" and battery 80%
    When I book an e-bike of type "E_BIKE" at hub "Biblioteca" from "2026-12-07 10:00" to "2026-12-07 11:00"
    Then the booking is confirmed
    And no e-bike is assigned to my booking yet
    And the e-bike "EB-001" has state "AVAILABLE"

  @TEST_PDP-120
  Scenario Outline: Limits of the booking period
    Given the e-bike "EB-001" of type "E_BIKE" is at hub "Biblioteca" with state "AVAILABLE" and battery 80%
    When I book an e-bike of type "E_BIKE" at hub "Biblioteca" from "<start>" to "<end>"
    Then the booking is confirmed

    Examples:
      | start            | end              |
      | 2026-12-07 09:01 | 2026-12-07 09:30 |
      | 2026-12-14 09:00 | 2026-12-14 10:00 |
      | 2026-12-07 10:00 | 2026-12-07 12:00 |

  @TEST_PDP-116
  Scenario Outline: Invalid booking periods are rejected
    Given the e-bike "EB-001" of type "E_BIKE" is at hub "Biblioteca" with state "AVAILABLE" and battery 80%
    When I book an e-bike of type "E_BIKE" at hub "Biblioteca" from "<start>" to "<end>"
    Then the booking is rejected with the message "<message>"

    Examples:
      | start            | end              | message                                 |
      | 2026-12-07 08:30 | 2026-12-07 09:30 | The booking must start in the future    |
      | 2026-12-14 09:01 | 2026-12-14 10:00 | Bookings can be made up to 7 days ahead |
      | 2026-12-07 11:00 | 2026-12-07 10:00 | The booking must end after it starts    |
      | 2026-12-07 10:00 | 2026-12-07 12:01 | A booking cannot be longer than 2 hours |

  @TEST_PDP-115
  Scenario: A booking is rejected when overlapping bookings take all the e-bikes of that type
    Given the e-bike "EB-001" of type "E_BIKE" is at hub "Biblioteca" with state "AVAILABLE" and battery 80%
    And the e-bike "EB-002" of type "E_BIKE" is at hub "Biblioteca" with state "AVAILABLE" and battery 80%
    And "beatriz@ua.pt" has a booking for an e-bike of type "E_BIKE" at hub "Biblioteca" from "2026-12-07 10:00" to "2026-12-07 11:00"
    And "helena@ua.pt" has a booking for an e-bike of type "E_BIKE" at hub "Biblioteca" from "2026-12-07 10:30" to "2026-12-07 11:30"
    When I book an e-bike of type "E_BIKE" at hub "Biblioteca" from "2026-12-07 10:45" to "2026-12-07 11:15"
    Then the booking is rejected with the message "No e-bikes of this type are free at this hub for this period"

  @TEST_PDP-121
  Scenario: Bookings that do not overlap share the same e-bikes
    Given the e-bike "EB-001" of type "E_BIKE" is at hub "Biblioteca" with state "AVAILABLE" and battery 80%
    And "beatriz@ua.pt" has a booking for an e-bike of type "E_BIKE" at hub "Biblioteca" from "2026-12-07 10:00" to "2026-12-07 11:00"
    When I book an e-bike of type "E_BIKE" at hub "Biblioteca" from "2026-12-07 11:00" to "2026-12-07 12:00"
    Then the booking is confirmed

  @TEST_PDP-119
  Scenario: E-bikes of another type do not count
    Given the e-bike "CG-001" of type "CARGO_E_BIKE" is at hub "Biblioteca" with state "AVAILABLE" and battery 80%
    When I book an e-bike of type "E_BIKE" at hub "Biblioteca" from "2026-12-07 10:00" to "2026-12-07 11:00"
    Then the booking is rejected with the message "No e-bikes of this type are free at this hub for this period"

  @TEST_PDP-114
  Scenario Outline: A charging e-bike counts if it reaches the minimum battery by the start of the period
    Given the e-bike "EB-001" of type "E_BIKE" is at hub "Biblioteca" with state "CHARGING" and battery <battery>%
    When I book an e-bike of type "E_BIKE" at hub "Biblioteca" from "2026-12-07 09:15" to "2026-12-07 10:00"
    Then the booking is <result>

    Examples:
      | battery | result    |
      | 5       | confirmed |
      | 4       | rejected  |

  @TEST_PDP-126
  Scenario Outline: E-bikes that cannot be used do not count
    Given the e-bike "EB-001" of type "E_BIKE" is at hub "Biblioteca" with state "<state>" and battery 90%
    When I book an e-bike of type "E_BIKE" at hub "Biblioteca" from "2026-12-07 10:00" to "2026-12-07 11:00"
    Then the booking is rejected

    Examples:
      | state       |
      | MAINTENANCE |
      | RETIRED     |

  @TEST_PDP-124
  Scenario: Only one active booking or trip per user
    Given the e-bike "EB-001" of type "E_BIKE" is at hub "Biblioteca" with state "AVAILABLE" and battery 80%
    And the e-bike "EB-002" of type "E_BIKE" is at hub "Biblioteca" with state "AVAILABLE" and battery 80%
    And I have a booking for an e-bike of type "E_BIKE" at hub "Biblioteca" from "2026-12-07 10:00" to "2026-12-07 11:00"
    When I book an e-bike of type "E_BIKE" at hub "Biblioteca" from "2026-12-08 10:00" to "2026-12-08 11:00"
    Then the booking is rejected with the message "You already have an active booking or trip"

  @TEST_PDP-127
  Scenario Outline: An e-bike is assigned to the booking 10 minutes before the start
    Given the e-bike "EB-001" of type "E_BIKE" is at hub "Biblioteca" with state "AVAILABLE" and battery 60%
    And the e-bike "EB-002" of type "E_BIKE" is at hub "Biblioteca" with state "AVAILABLE" and battery 90%
    And I have a booking for an e-bike of type "E_BIKE" at hub "Biblioteca" from "2026-12-07 10:00" to "2026-12-07 11:00"
    When the time is "<time>"
    Then <assignment>

    Examples:
      | time             | assignment                                    |
      | 2026-12-07 09:49 | no e-bike is assigned to my booking yet       |
      | 2026-12-07 09:50 | the e-bike "EB-002" is assigned to my booking |

  @TEST_PDP-117
  Scenario: The assigned e-bike is reserved and no longer listed
    Given the e-bike "EB-002" of type "E_BIKE" is at hub "Biblioteca" with state "AVAILABLE" and battery 90%
    And I have a booking for an e-bike of type "E_BIKE" at hub "Biblioteca" from "2026-12-07 10:00" to "2026-12-07 11:00"
    When the time is "2026-12-07 09:50"
    And a user lists the e-bikes at hub "Biblioteca"
    Then the e-bike "EB-002" has state "RESERVED"
    And the e-bike "EB-002" is not listed

  @TEST_PDP-122
  Scenario Outline: A booking expires if the e-bike is not picked up within 10 minutes of the start
    Given the e-bike "EB-002" of type "E_BIKE" is at hub "Biblioteca" with state "AVAILABLE" and battery 90%
    And I have a booking for an e-bike of type "E_BIKE" at hub "Biblioteca" from "2026-12-07 10:00" to "2026-12-07 11:00"
    When the time is "<time>"
    Then my booking has status "<status>"
    And the e-bike "EB-002" has state "<state>"

    Examples:
      | time             | status    | state     |
      | 2026-12-07 10:10 | CONFIRMED | RESERVED  |
      | 2026-12-07 10:11 | EXPIRED   | AVAILABLE |

  @TEST_PDP-123
  Scenario: Cancel a booking before the e-bike is assigned
    Given the e-bike "EB-001" of type "E_BIKE" is at hub "Biblioteca" with state "AVAILABLE" and battery 80%
    And I have a booking for an e-bike of type "E_BIKE" at hub "Biblioteca" from "2026-12-07 10:00" to "2026-12-07 11:00"
    When I cancel my booking
    Then my booking has status "CANCELLED"

  @TEST_PDP-118
  Scenario: Cancelling a booking releases the assigned e-bike
    Given the e-bike "EB-002" of type "E_BIKE" is at hub "Biblioteca" with state "AVAILABLE" and battery 90%
    And I have a booking for an e-bike of type "E_BIKE" at hub "Biblioteca" from "2026-12-07 10:00" to "2026-12-07 11:00"
    And the time is "2026-12-07 09:55"
    When I cancel my booking
    Then my booking has status "CANCELLED"
    And the e-bike "EB-002" has state "AVAILABLE"

  @TEST_PDP-128
  Scenario: Users only see their own bookings
    Given the e-bike "EB-001" of type "E_BIKE" is at hub "Biblioteca" with state "AVAILABLE" and battery 80%
    And the e-bike "EB-002" of type "E_BIKE" is at hub "Biblioteca" with state "AVAILABLE" and battery 80%
    And "beatriz@ua.pt" has a booking for an e-bike of type "E_BIKE" at hub "Biblioteca" from "2026-12-07 10:00" to "2026-12-07 11:00"
    And I have a booking for an e-bike of type "E_BIKE" at hub "Biblioteca" from "2026-12-07 12:00" to "2026-12-07 13:00"
    When I list my bookings
    Then only my booking from "2026-12-07 12:00" to "2026-12-07 13:00" is listed
