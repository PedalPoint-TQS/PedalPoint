@epic-2 @US-06 @PDP-38
Feature: Unlock an e-bike and start a trip
  As a student
  I want to unlock an e-bike at a hub, with or without a booking
  So that I can start my trip right away

  Background:
    Given the minimum battery to use an e-bike is 20%
    And the time is "2026-12-07 09:00"
    And the hub "Residências" exists
    And I am logged in as "tiago@ua.pt" with role "USER"

  Scenario: Unlock an available e-bike without a booking
    Given the e-bike "EB-001" of type "E_BIKE" is at hub "Residências" with state "AVAILABLE" and battery 80%
    When I unlock the e-bike "EB-001"
    Then a trip starts at hub "Residências" at "2026-12-07 09:00"
    And the e-bike "EB-001" has state "IN_USE"

  Scenario Outline: Only an available e-bike can be unlocked
    Given the e-bike "EB-001" of type "E_BIKE" is at hub "Residências" with state "<state>" and battery <battery>%
    When I unlock the e-bike "EB-001"
    Then the unlock is rejected with the message "<message>"
    And the e-bike "EB-001" has state "<state>"

    Examples:
      | state       | battery | message                      |
      | CHARGING    | 15      | This e-bike is charging      |
      | MAINTENANCE | 90      | This e-bike is not available |
      | RETIRED     | 90      | This e-bike is not available |

  # @wip until bookings exist (US-05, PDP-41): the steps of this scenario are written with that story.
  @wip
  Scenario: Unlock the e-bike assigned to my booking
    Given the e-bike "EB-001" of type "E_BIKE" is at hub "Residências" with state "AVAILABLE" and battery 80%
    And I have a booking for an e-bike of type "E_BIKE" at hub "Residências" from "2026-12-07 09:30" to "2026-12-07 10:30"
    And the time is "2026-12-07 09:25"
    When I unlock the e-bike "EB-001"
    Then a trip starts at hub "Residências" at "2026-12-07 09:25"
    And my booking has status "PICKED_UP"
    And the e-bike "EB-001" has state "IN_USE"

  # @wip until bookings exist (US-05, PDP-41): the steps of this scenario are written with that story.
  @wip
  Scenario: Another user cannot unlock an e-bike assigned to a booking
    Given the e-bike "EB-001" of type "E_BIKE" is at hub "Residências" with state "AVAILABLE" and battery 80%
    And "beatriz@ua.pt" has a booking for an e-bike of type "E_BIKE" at hub "Residências" from "2026-12-07 09:30" to "2026-12-07 10:30"
    And the time is "2026-12-07 09:25"
    When I unlock the e-bike "EB-001"
    Then the unlock is rejected with the message "This e-bike is reserved"
    And the e-bike "EB-001" has state "RESERVED"

  Scenario: A user with an active trip cannot unlock another e-bike
    Given I have an active trip on the e-bike "EB-001"
    And the e-bike "EB-002" of type "E_BIKE" is at hub "Residências" with state "AVAILABLE" and battery 80%
    When I unlock the e-bike "EB-002"
    Then the unlock is rejected with the message "You already have an active booking or trip"

  # @wip until bookings exist (US-05, PDP-41): the steps of this scenario are written with that story.
  @wip
  Scenario: A user with a booking cannot unlock a different e-bike
    Given the e-bike "EB-001" of type "E_BIKE" is at hub "Residências" with state "AVAILABLE" and battery 80%
    And the e-bike "EB-002" of type "E_BIKE" is at hub "Residências" with state "AVAILABLE" and battery 80%
    And I have a booking for an e-bike of type "E_BIKE" at hub "Residências" from "2026-12-07 12:00" to "2026-12-07 13:00"
    When I unlock the e-bike "EB-002"
    Then the unlock is rejected with the message "You already have an active booking or trip"

  Scenario: Unknown e-bike
    When I unlock the e-bike "EB-999"
    Then the response status is 404
