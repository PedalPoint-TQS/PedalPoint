@epic-7 @US-28 @PDP-477
Feature: Change the capacity of a hub
  As the university manager
  I want to change how many e-bikes each hub holds
  So that the hubs match the space the university gives

  Background:
    Given the hub "Pavilhão Desportivo" has a capacity of 6
    And the e-bike "CP-001" of type "E_BIKE" is at hub "Pavilhão Desportivo" with state "AVAILABLE" and battery 80%
    And the e-bike "CP-002" of type "CARGO_E_BIKE" is at hub "Pavilhão Desportivo" with state "MAINTENANCE" and battery 50%
    And the e-bike "CP-003" of type "E_BIKE" is at hub "Pavilhão Desportivo" with state "RETIRED" and battery 0%
    And I am logged in as "paulo@ua.pt" with role "CLIENT_MANAGER"

  @TEST_PDP-495
  Scenario: The university manager changes the capacity of a hub
    When I change the capacity of the hub "Pavilhão Desportivo" to 10
    Then the response status is 200
    And the capacity of the hub "Pavilhão Desportivo" is 10

  @TEST_PDP-493
  Scenario: The capacity can go down to the e-bikes at the hub, retired ones not counted
    When I change the capacity of the hub "Pavilhão Desportivo" to 2
    Then the response status is 200
    And the capacity of the hub "Pavilhão Desportivo" is 2

  @TEST_PDP-496
  Scenario: A capacity below the e-bikes at the hub is rejected
    When I change the capacity of the hub "Pavilhão Desportivo" to 1
    Then the response status is 409
    And the response contains "The hub has 2 e-bikes"
    And the capacity of the hub "Pavilhão Desportivo" is 6

  @TEST_PDP-492
  Scenario Outline: A capacity that is not greater than 0 is rejected
    When I change the capacity of the hub "Pavilhão Desportivo" to <capacity>
    Then the response status is 400
    And the response contains "Capacity must be greater than 0"
    And the capacity of the hub "Pavilhão Desportivo" is 6

    Examples:
      | capacity |
      | 0        |
      | -3       |

  @TEST_PDP-494
  Scenario: The capacity of an unknown hub cannot be changed
    When I change the capacity of an unknown hub to 10
    Then the response status is 404

  @TEST_PDP-497
  Scenario Outline: Only the university manager and the admin can change the capacity
    Given I am logged in as "<email>" with role "<role>"
    When I change the capacity of the hub "Pavilhão Desportivo" to 8
    Then the response status is <status>

    Examples:
      | email        | role           | status |
      | gestor@ua.pt | CLIENT_MANAGER | 200    |
      | andre@ua.pt  | ADMIN          | 200    |
      | rui@ua.pt    | OPERATOR       | 403    |
      | joana@ua.pt  | TECHNICIAN     | 403    |
      | tiago@ua.pt  | USER           | 403    |
