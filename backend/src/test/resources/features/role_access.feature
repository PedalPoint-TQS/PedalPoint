@epic-1 @PDP-36
Feature: Role-based access to the API
  @TEST_PDP-95
  Scenario: Anonymous users cannot use protected endpoints
    When I call GET /api/admin/users without a token
    Then the response status is 401
  @TEST_PDP-93
  Scenario: Users without the right role are refused
    Given I am logged in as "ana@ua.pt" with role "USER"
    When I call GET /api/admin/users
    Then the response status is 403
  @TEST_PDP-94
  Scenario: Admin lists users
    Given I am logged in as an admin
    And an account exists for "ana@ua.pt"
    When I call GET /api/admin/users
    Then the response contains "ana@ua.pt"
  @TEST_PDP-96
  Scenario: Admin changes a user's role
    Given I am logged in as an admin
    And an account exists for "rui@ua.pt" with role "USER"
    When I change the role of "rui@ua.pt" to "OPERATOR"
    Then "rui@ua.pt" has role "OPERATOR"
  @TEST_PDP-97
  Scenario: Public endpoints stay public
    When I call GET /api/hubs without a token
    Then the response status is 200
