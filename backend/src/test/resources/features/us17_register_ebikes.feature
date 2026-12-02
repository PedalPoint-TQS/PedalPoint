@epic-4 @US-17 @PDP-46 @wip
Feature: Register e-bikes
  As an operator
  I want to register e-bikes and cargo e-bikes at a hub
  So that they can be used in the service

  Background:
    Given the minimum battery to use an e-bike is 20%
    And the hubs are:
      | name       | capacity | latitude | longitude |
      | Biblioteca | 3        | 40.6320  | -8.6595   |
    And I am logged in as "rui@ua.pt" with role "OPERATOR"

  Scenario Outline: Register an e-bike
    When I register the e-bike "<code>" of type "<type>" with battery <battery>% at hub "Biblioteca"
    Then the e-bike "<code>" has state "<state>" at hub "Biblioteca"

    Examples:
      | code   | type         | battery | state     |
      | EB-101 | E_BIKE       | 100     | AVAILABLE |
      | CG-101 | CARGO_E_BIKE | 100     | AVAILABLE |
      | EB-102 | E_BIKE       | 20      | AVAILABLE |
      | EB-103 | E_BIKE       | 19      | CHARGING  |

  Scenario: A registered e-bike is listed for users
    When I register the e-bike "EB-101" of type "E_BIKE" with battery 100% at hub "Biblioteca"
    And a user lists the e-bikes at hub "Biblioteca"
    Then the e-bike "EB-101" is listed

  Scenario: E-bike codes are unique
    Given the e-bike "EB-101" of type "E_BIKE" is at hub "Biblioteca" with state "AVAILABLE" and battery 80%
    When I register the e-bike "EB-101" of type "CARGO_E_BIKE" with battery 100% at hub "Biblioteca"
    Then the e-bike registration is rejected with the message "E-bike code already exists"

  Scenario: An e-bike cannot be registered at a full hub
    Given the hub "Biblioteca" has 3 parked e-bikes
    When I register the e-bike "EB-104" of type "E_BIKE" with battery 100% at hub "Biblioteca"
    Then the e-bike registration is rejected with the message "This hub is full"

  Scenario Outline: Invalid e-bike data is rejected
    When I register the e-bike "<code>" of type "<type>" with battery <battery>% at hub "Biblioteca"
    Then the response status is 400

    Examples:
      | code   | type    | battery |
      |        | E_BIKE  | 100     |
      | EB-105 | SCOOTER | 100     |
      | EB-106 | E_BIKE  | 101     |

  Scenario: Unknown hub
    When I register the e-bike "EB-107" of type "E_BIKE" with battery 100% at hub "Reitoria"
    Then the response status is 404

  Scenario: Only operators and admins can register e-bikes
    Given I am logged in as "tiago@ua.pt" with role "USER"
    When I register the e-bike "EB-108" of type "E_BIKE" with battery 100% at hub "Biblioteca"
    Then the response status is 403
