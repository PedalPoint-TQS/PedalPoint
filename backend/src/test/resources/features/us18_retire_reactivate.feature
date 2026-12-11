@epic-4 @US-18 @PDP-46
Feature: Retire and reactivate e-bikes
  As an operator
  I want to retire e-bikes that leave the fleet and reactivate them when they come back
  So that the fleet in the system matches the real fleet

  Background:
    Given the minimum battery to use an e-bike is 20%
    And the hub "Biblioteca" exists
    And I am logged in as "rui@ua.pt" with role "OPERATOR"

  @TEST_PDP-77
  Scenario Outline: Retire an e-bike that is not being used
    Given the e-bike "EB-101" of type "E_BIKE" is at hub "Biblioteca" with state "<state>" and battery <battery>%
    When I retire the e-bike "EB-101"
    Then the e-bike "EB-101" has state "RETIRED"

    Examples:
      | state       | battery |
      | AVAILABLE   | 80      |
      | CHARGING    | 15      |
      | MAINTENANCE | 80      |

  @TEST_PDP-83
  Scenario: A reserved e-bike cannot be retired
    Given the e-bike "EB-101" of type "E_BIKE" is at hub "Biblioteca" with state "RESERVED" and battery 80%
    When I retire the e-bike "EB-101"
    Then the retirement is rejected with the message "This e-bike is reserved"
    And the e-bike "EB-101" has state "RESERVED"

  @TEST_PDP-81
  Scenario: An e-bike in use cannot be retired
    Given "tiago@ua.pt" has an active trip on the e-bike "EB-101"
    When I retire the e-bike "EB-101"
    Then the retirement is rejected with the message "This e-bike is in use"
    And the e-bike "EB-101" has state "IN_USE"

  @TEST_PDP-78
  Scenario: A retired e-bike is no longer listed for users
    Given the e-bike "EB-101" of type "E_BIKE" is at hub "Biblioteca" with state "AVAILABLE" and battery 80%
    When I retire the e-bike "EB-101"
    And a user lists the e-bikes at hub "Biblioteca"
    Then the e-bike "EB-101" is not listed

  @TEST_PDP-82
  Scenario Outline: Reactivate a retired e-bike
    Given the e-bike "EB-101" of type "E_BIKE" is at hub "Biblioteca" with state "RETIRED" and battery <battery>%
    When I reactivate the e-bike "EB-101"
    Then the e-bike "EB-101" has state "<state>"

    Examples:
      | battery | state     |
      | 80      | AVAILABLE |
      | 20      | AVAILABLE |
      | 19      | CHARGING  |

  @TEST_PDP-80
  Scenario: Only a retired e-bike can be reactivated
    Given the e-bike "EB-101" of type "E_BIKE" is at hub "Biblioteca" with state "AVAILABLE" and battery 80%
    When I reactivate the e-bike "EB-101"
    Then the reactivation is rejected with the message "Only a retired e-bike can be reactivated"

  @TEST_PDP-79
  Scenario: Only operators and admins can retire e-bikes
    Given the e-bike "EB-101" of type "E_BIKE" is at hub "Biblioteca" with state "AVAILABLE" and battery 80%
    And I am logged in as "tiago@ua.pt" with role "USER"
    When I retire the e-bike "EB-101"
    Then the response status is 403
