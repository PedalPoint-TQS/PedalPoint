# Iteration 3 user stories

Sprint 3: 27/11 to 4/12. Total: 23 story points in user stories (the technical tasks of the sprint are in Jira).
The acceptance criteria of each core story are written as Gherkin in `backend/src/test/resources/features` (one `.feature` per story, tagged `@US-<n>` and with the Jira key, `@PDP-<n>`, so that Xray can link the scenarios to the story).
All I3 features are tagged `@wip`: their Gherkin is written but they have no step definitions yet. The developer of the story removes the tag when the steps are implemented.
The business rules (R1–R28) are in `docs/PedalPoint_Product_Specification.pdf`.

| Jira | Story | Summary | Epic | SP | Owner | Gherkin |
|---|---|---|---|---|---|---|
| PDP-41 | US-05 | Book an e-bike for a period | 2 · Find and use an e-bike | 5 | QA Engineer | `us05_booking.feature` |
| PDP-38 | US-06, US-07 | Start and end a trip at a hub | 2 · Find and use an e-bike | 5 | Product Owner | `us06_unlock.feature`, `us07_end_trip.feature` |
| PDP-46 | US-17, US-18 | Operator registers e-bikes and activates or retires them | 4 · Fleet and hub configuration | 3 | DevOps Master | `us17_register_ebikes.feature`, `us18_retire_reactivate.feature` |
| PDP-39 | US-28 | Client manager sets the rules of use | 7 · Usage rules | 3 | Product Owner | `us28_usage_rules.feature` |
| PDP-47 | US-01 (web UI) | Web UI: register with a @ua.pt email | 1 · Accounts and roles | 2 | Team Coordinator | in this file (UI, see below) |
| PDP-34 | US-01, US-04 (web UI) | Web UI: log in and see hubs with available e-bikes | 2 · Find and use an e-bike | 5 | Team Coordinator | done in #22 |

Endpoints follow the role prefixes of `SecurityConfig` (PDP-36): `/api/operator/**` for the operator, `/api/client/**` for the university manager. Bookings and trips need a token of any role. The proposed paths are in section 6 of the specification.

## US-05 — Book an e-bike for a period (PDP-41, 5 SP)

As a student, I want to book an e-bike of a given type at a hub for a period, so that I know an e-bike will be there when I need it.

- A booking is for a hub, a bike type and a period (start and end). It starts in the future, at most 7 days ahead, ends after it starts and is not longer than the maximum trip duration (2 hours) (R4).
- It is accepted only if the hub has enough e-bikes of that type for all the bookings that overlap the period (R5). Periods that only touch (one ends at 11:00, the next starts at 11:00) do not overlap.
- E-bikes that count: AVAILABLE, and CHARGING ones that reach the minimum battery by the start, charging at 1% per minute (R23). MAINTENANCE, RESERVED, IN_USE and RETIRED e-bikes do not count.
- At most 1 active booking or trip per user (R7).
- 10 minutes before the start, the e-bike of that type with the most battery is assigned and becomes RESERVED (R6). It is no longer listed (US-04).
- The e-bike can be picked up until 10 minutes after the start; after that the booking is EXPIRED and the e-bike goes back to AVAILABLE (R6).
- The user can cancel the booking while it is CONFIRMED; an assigned e-bike goes back to AVAILABLE. In I3 there is no cost (payments are in epic 3).
- Each user only sees their own bookings (NFR3).
- Booking statuses: CONFIRMED, CANCELLED, EXPIRED, PICKED_UP.
- Limits come from the usage rules (US-28), never hard-coded.
- Out of scope in I3: cargo e-bikes limited to staff (R8, US-29), blocked users (R11, US-09), notifications (US-35), what happens when no e-bike can be assigned (open decision in section 7 of the specification).

## US-06 — Unlock an e-bike and start a trip (PDP-38)

As a student, I want to unlock an e-bike at a hub, with or without a booking, so that I can start my trip right away.

- Without a booking: the e-bike must be AVAILABLE (so at least at the minimum battery) and the user cannot have another active booking or trip (R1, R7).
- With a booking: only the user of the booking can unlock the assigned e-bike; the booking becomes PICKED_UP.
- A CHARGING e-bike cannot be unlocked ("This e-bike is charging"); MAINTENANCE and RETIRED e-bikes cannot either ("This e-bike is not available").
- The e-bike becomes IN_USE, leaves the hub, and the trip records the start hub and time.
- An unknown e-bike returns HTTP 404.

## US-07 — End a trip at a hub (PDP-38)

As a student, I want to end my trip by locking the e-bike at a hub with free docks, so that I can leave the e-bike at my destination.

- The trip ends only when the telemetry reports the e-bike LOCKED at a hub with free docks (R9). Free docks: capacity minus the e-bikes parked at the hub that are not RETIRED.
- At a full hub, the trip is not ended and the nearest hub with free docks (by the hubs' location) is suggested; the trip continues (R9).
- Not locked or not at a hub: the trip is not ended ("Lock the e-bike at a hub to end the trip").
- The trip records the end hub and time. The e-bike becomes AVAILABLE at that hub, or CHARGING if its battery is below the minimum (R23).
- During a trip the e-bike stays IN_USE even below the minimum battery; the trip is never stopped for low battery (R23).
- A user cannot end another user's trip (HTTP 403, NFR3).
- Out of scope in I3: trip cost (epic 3), late trips and blocking (R10, R11, US-09), trip history page (US-08), theft (R25, US-38).

US-06 and US-07 are one Jira story (PDP-38), with one feature per US so that each feature covers one story.

## US-17 — Register e-bikes (PDP-46)

As an operator, I want to register e-bikes and cargo e-bikes at a hub, so that they can be used in the service.

- An e-bike has a unique code, a type (E_BIKE or CARGO_E_BIKE), a hub and a battery level.
- A new e-bike is AVAILABLE, or CHARGING if its battery is below the minimum (R26).
- It cannot be registered at a full hub ("This hub is full") or with a code that already exists ("E-bike code already exists").
- Invalid data (blank code, unknown type, battery outside 0–100) returns HTTP 400; an unknown hub returns HTTP 404.
- Only OPERATOR and ADMIN (`/api/operator/**`).

## US-18 — Retire and reactivate e-bikes (PDP-46)

As an operator, I want to retire e-bikes that leave the fleet and reactivate them when they come back, so that the fleet in the system matches the real fleet.

- AVAILABLE, CHARGING and MAINTENANCE e-bikes can be retired. RESERVED and IN_USE e-bikes cannot (R27).
- A retired e-bike is not listed (US-04) and does not take a dock.
- A retired e-bike can be reactivated: it becomes AVAILABLE, or CHARGING if its battery is below the minimum (R27, PO decision of 26/11).
- Reactivating takes a dock again, so it is rejected at a full hub ("This hub is full"). The specification does not say this: it keeps the number of e-bikes at a hub within its capacity; to be confirmed with the PO.
- Out of scope in I3: other manual state changes (MAINTENANCE comes with the tickets, epic 6), the state history (`BikeStateChange`, NFR7, needed for the SLA in I4) and the fleet dashboard (US-19).

US-17 and US-18 are one Jira story (PDP-46), with one feature per US.

## US-28 — Set the rules of use (PDP-39, 3 SP)

As the university manager, I want to set the rules of use of the service, so that the e-bikes are used the way the university intends.

- Rules: maximum trip duration, how many days ahead a booking can be made, how long after the start the e-bike can be picked up, minimum battery to use an e-bike, maximum active bookings or trips per user.
- The initial values come from configuration (2 hours, 7 days, 10 minutes, 20%, 1), the values of the specification.
- Zero, negative values and a battery above 100% are rejected (HTTP 400) and the rule keeps its previous value.
- A changed rule only applies to bookings and trips created after the change (R28).
- Only CLIENT_MANAGER and ADMIN (`/api/client/**`).
- Out of scope in I3: hub capacity (epic 7, still set in the database), who can use the service and cargo e-bikes (US-29), late trips and blocking rules (US-09).

## Web UI — Register with a @ua.pt email (PDP-47, 2 SP)

As a student, I want to create my account in the web app, so that I do not need to call the API to start using the service.

- Register page with email, password and profile (STUDENT or STAFF), linked from the login page, using `POST /api/auth/register` (no backend change).
- Empty fields and a password outside 8–72 characters are checked before calling the API.
- The backend messages are shown: "Only @ua.pt emails can register" and "Email already registered".
- After registering, the user goes to the login page with a success message.
- Same conventions as PDP-34: labels on inputs, `role="alert"` on errors, stable ids for the Playwright tests of I4.

The backend rules of US-01 are in `register_login.feature`. The UI scenarios below are covered by component tests (Vitest) in I3 and will run end-to-end with Playwright in I4, like PDP-34:

```gherkin
@epic-1 @US-01 @PDP-47
Feature: Register in the web app

  Scenario: Register with a university email
    Given I am on the register page
    When I register with email "tiago@ua.pt", password "Secret123!" and profile "STUDENT"
    Then I am on the login page
    And I see the message "Account created. You can now log in."

  Scenario Outline: Errors from the API are shown
    Given I am on the register page
    And an account exists for "ana@ua.pt"
    When I register with email "<email>", password "Secret123!" and profile "STUDENT"
    Then I see the error "<message>"

    Examples:
      | email           | message                         |
      | tiago@gmail.com | Only @ua.pt emails can register |
      | ana@ua.pt       | Email already registered        |

  Scenario: Fields are checked before calling the API
    Given I am on the register page
    When I register with email "tiago@ua.pt", password "short" and profile "STUDENT"
    Then I see the error "The password must have between 8 and 72 characters"
    And no request is sent to the API
```

## Not in I3

- Theft (R25, US-38, STOLEN state) moves out of I3: it is not in sprint 3 and depends on deposits (epic 3) and tickets (epic 6).
- Each feature covers one story only. Rules that belong to other stories are tested there: a RESERVED or RETIRED e-bike is not listed (US-04, `us04_available_ebikes.feature`); a CHARGING e-bike cannot be booked (US-05) or unlocked (US-06); the e-bike becomes CHARGING when a trip ends below the minimum (US-07).
