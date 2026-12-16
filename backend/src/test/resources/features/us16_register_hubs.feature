@epic-4 @US-16 @PDP-57
Feature: Register hubs
  As an operator
  I want to register hubs with a location and a capacity
  So that e-bikes can be parked, booked and returned there

  Background:
    Given the hubs are:
      | name       | capacity | latitude | longitude |
      | Biblioteca | 8        | 40.6320  | -8.6595   |
    And I am logged in as "rui@ua.pt" with role "OPERATOR"

  @TEST_PDP-167
  Scenario: Register a hub
    When I register the hub "Reitoria" at latitude 40.6303 and longitude -8.6574 with capacity 6
    Then the hub "Reitoria" is listed with capacity 6 and 0 available e-bikes

  @TEST_PDP-168
  Scenario: A new hub can receive e-bikes
    Given I registered the hub "Reitoria" at latitude 40.6303 and longitude -8.6574 with capacity 6
    When I register the e-bike "EB-201" of type "E_BIKE" with battery 100% at hub "Reitoria"
    Then the e-bike "EB-201" has state "AVAILABLE" at hub "Reitoria"

  @TEST_PDP-170
  Scenario Outline: Invalid hubs are rejected
    When I register the hub "<name>" at latitude <latitude> and longitude <longitude> with capacity <capacity>
    Then the hub registration is rejected with status <status> and the message "<message>"

    Examples:
      | name       | latitude | longitude | capacity | status | message                         |
      | Biblioteca | 40.6400  | -8.6500   | 4        | 409    | Hub name already exists         |
      | biblioteca | 40.6400  | -8.6500   | 4        | 409    | Hub name already exists         |
      | Reitoria   | 40.6303  | -8.6574   | 0        | 400    | Capacity must be greater than 0 |
      | Reitoria   | 40.6303  | -8.6574   | -2       | 400    | Capacity must be greater than 0 |
      | Reitoria   | 91.0000  | -8.6574   | 6        | 400    | Invalid location                |
      | Reitoria   | 40.6303  | -181.0000 | 6        | 400    | Invalid location                |

  @TEST_PDP-169
  Scenario: Only operators register hubs
    Given I am logged in as "tiago@ua.pt" with role "USER"
    When I register the hub "Reitoria" at latitude 40.6303 and longitude -8.6574 with capacity 6
    Then the response status is 403
