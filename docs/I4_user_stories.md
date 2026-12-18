# Iteration 4 user stories

Sprint 4: 4/12 to 11/12. Total: 20 story points in user stories (the technical tasks of the sprint are listed at the end; their details are in Jira).
The acceptance criteria of each core story are written as Gherkin in `backend/src/test/resources/features` (one `.feature` per story, tagged `@US-<n>` and with the Jira key, `@PDP-<n>`, so that Xray can link the scenarios to the story).
The new I4 features are tagged `@wip`: their Gherkin is written but they have no step definitions yet. The developer of the story removes the tag when the steps are implemented, and gives the new scenarios their Xray Test key (`@TEST_PDP-<n>`, see CONTRIBUTING.md).
The business rules (R1–R30) are in `docs/PedalPoint_Product_Specification.pdf`.

| Jira | Story | Summary | Epic | SP | Gherkin |
|---|---|---|---|---|---|
| PDP-48 | US-05, US-06, US-07, US-08 (web UI) | Web UI: my bookings and trips | 2 · Find and use an e-bike | 5 | in the pull request of the story (#38, component tests until Playwright) |
| PDP-51 | US-17, US-18, US-19 (web UI) | Web UI: operator page for e-bikes and tickets | 4 · Fleet and hub configuration | 3 | in the branch of the story (component tests until Playwright) |
| PDP-57 | US-16 | Operator registers hubs | 4 · Fleet and hub configuration | 2 | `us16_register_hubs.feature` |
| PDP-62 | US-25, US-26, US-27 | Maintenance tickets with an SLA deadline | 6 · Repairs and battery swaps within the SLA | 5 | `us25_open_assign_tickets.feature`, `us26_resolve_tickets.feature`, `us27_sla_breach.feature` |
| PDP-63 | US-39, US-12 | Deposit and overtime charge with a simulated gateway | 3 · Passes and pay-per-use | 5 | `us39_deposit.feature`, `us12_overtime.feature` |

Endpoints follow the role prefixes of `SecurityConfig`: `/api/operator/**` for the operator, `/api/technician/**` for the technician. Payments only need a token of any role. The proposed paths are in section 6 of the specification.

## US-16 — Register hubs (PDP-57, 2 SP)

As an operator, I want to register hubs with a location and a capacity, so that e-bikes can be parked, booked and returned there.

- A hub has a unique name (case is ignored), a location (latitude −90 to 90, longitude −180 to 180) and a capacity greater than zero (R29).
- A new hub is listed for users (`GET /api/hubs`) with no e-bikes, and e-bikes can be registered at it (US-17).
- `POST /api/operator/hubs` with `name`, `latitude`, `longitude`, `capacity`: 201 with the hub; 409 "Hub name already exists"; 400 "Capacity must be greater than 0" or "Invalid location"; 403 for other roles.
- The capacity is given when the hub is registered, because a hub without capacity cannot receive e-bikes (R9). Changing the capacity later belongs to the university manager (US-28, epic 7) and is not in I4.
- Out of scope in I4: editing or removing hubs.

## US-25 — Open and assign maintenance tickets (PDP-62)

As an operator, I want to open maintenance tickets with a deadline and assign them to a technician, so that repairs are done within the SLA.

- A ticket has an e-bike, a type (REPAIR or BATTERY_SWAP), a severity (CRITICAL or NORMAL) and an optional description.
- The SLA deadline is the opening time plus 24 hours for CRITICAL and 72 hours for NORMAL (R18). The deadlines come from configuration.
- While the ticket is open, the e-bike is MAINTENANCE and is not listed for users (R19).
- A ticket cannot be opened for an e-bike that is RESERVED, IN_USE or RETIRED (409, "A ticket cannot be opened for an e-bike that is reserved, in use or retired", R30). An e-bike can have more than one open ticket.
- A ticket can only be assigned to an account with the role TECHNICIAN (409, "User is not a technician").
- `POST /api/operator/tickets` with `bikeCode`, `type`, `severity`, `description` (201); `PUT /api/operator/tickets/{id}/technician` with `technicianEmail` (200); `GET /api/operator/tickets?status=OPEN` (200). 404 for an unknown e-bike, ticket or account; 403 for other roles.

## US-26 — Resolve maintenance tickets (PDP-62)

As a technician, I want to see my tickets by severity and deadline and close them when the work is done, so that the most urgent repairs are done first and the e-bikes return to service.

- `GET /api/technician/tickets` lists the open tickets assigned to the logged-in technician: CRITICAL first, then by the nearest deadline.
- `POST /api/technician/tickets/{id}/close` closes a ticket and records the closing time.
- When the last open ticket of the e-bike is closed, the e-bike becomes AVAILABLE, or CHARGING if its battery is below the minimum (R19). With another ticket still open, it stays MAINTENANCE.
- A technician cannot close a ticket assigned to someone else (403, "This ticket is not assigned to you"); a closed ticket cannot be closed again (409, "This ticket is already closed").

## US-27 — Mark SLA breaches (PDP-62)

As an operator, I want tickets past their deadline to be marked, so that I see which repairs are late and can follow the SLA. (The actor was the university manager until I5; the PO changed it to the operator on 15/12, because the operator is the one who sees the mark in the ticket lists. The manager follows the service through the availability in the KPIs, US-33.)

- An open ticket is out of the SLA when the current time is after its deadline (a ticket exactly at its deadline is still within it). The ticket lists show it (`outOfSla`).
- A ticket closed after its deadline counts as an SLA breach (R20) and keeps that mark (`slaBreached`).
- Out of scope in I4: the KPI and the availability over the month (R21, `BikeStateChange`, US-31 to US-33), which need the state history.

US-25, US-26 and US-27 are one Jira story (PDP-62), with one feature per US. Out of scope in I4 (epic 6): automatic tickets from telemetry faults and batteries that do not charge (R2, R3, US-24), problems reported by users (US-23) and damage that keeps the deposit (R15).

## US-39 — Hold and release the deposit (PDP-63)

As an end user, I want the deposit to be held when I start a trip and released when I end it, so that I know what I pay.

This story did not exist: section 7 of the specification asked for a deposit story in epic 3. It gets the next free number, US-39. The wording follows the Jira story of PDP-63 (decided on 9/12): the deposit is held on the card and released, not charged and refunded.

- The deposit (initial value 20.00 EUR, from configuration) is held when the e-bike is unlocked, with or without a booking (R15, pay-per-use). The charge is DEPOSIT with status HELD.
- If the gateway refuses the deposit, the e-bike is not unlocked (409, "The deposit could not be held"), it stays AVAILABLE (or RESERVED for its booking) and the refused deposit is recorded (status FAILED).
- When the trip ends, the deposit is released (status RELEASED). While the trip is active, it stays held.
- Payments go through the `PaymentGateway` interface (NFR4): `hold`, `release` and `charge`. In I4 the only adapter is `SimulatedPaymentAdapter`: it approves every payment, and the tests can make it refuse the next one. The Stripe adapter (R17) comes later without changing the services.
- `GET /api/me/charges` returns only the charges of the logged-in user (NFR3), with type, amount, status, trip and dates, most recent first.

## US-12 — Pay for the minutes over the included time (PDP-63)

As a student, I want each trip to include 45 minutes and to pay only for the extra minutes, so that I know how much a long trip costs.

- Each trip includes 45 minutes; each extra minute costs 0.10 EUR (R12; both values from configuration).
- There are no passes in I4, so this applies to every trip. When passes exist, trips without a pass become pay-per-use (R13, unlock fee plus price per minute).
- Overtime = whole minutes of the trip minus the included minutes, never below zero. Examples: 30 min and 45 min, no charge; 46 min, 0.10 EUR; 55 min, 10 minutes and 1.00 EUR (the example of the Jira story); 70 min, 2.50 EUR; 120 min, 7.50 EUR.
- The overtime is charged when the trip ends (charge type OVERTIME, status CHARGED, with its minutes). A trip without overtime creates no charge.
- If the gateway refuses the overtime, the trip still ends and the refused charge is recorded (status FAILED).
- The trip response includes `overtimeMinutes` and `overtimeCost`.

US-39 and US-12 are one Jira story (PDP-63), with one feature per US.

## Technical tasks of sprint 4

| Jira | Task |
|---|---|
| PDP-29 | Set up Xray and link tests to stories |
| PDP-42 | Xray test plan for I3 with requirements × tests traceability |
| PDP-49 | Jira dashboard for the project |
| PDP-50 | Contributing: dev branch and PR assignees |
| PDP-52 | Dev branch in CI/CD |
| PDP-53 | Representative data in the deployed environment |
| PDP-54 | API documentation reachable on the VM |
| PDP-55 | k6 load test against the SLOs |
| PDP-56 | Container image scanning with Trivy |
| PDP-58 | Xray annotations on JUnit tests and import of JUnit results |
| PDP-59 | End-to-end tests with Playwright |
| PDP-60 | Report frontend coverage to SonarCloud |
| PDP-61 | Accessibility checks with axe |
| PDP-64 | Product specification for I4 (this file and the specification) |

## Not in I4

- Theft (R25, US-38, STOLEN state): it depends on the deposit being kept and on tickets, which arrive in I4.
- Passes and the waiting list (US-10, US-11), pay-per-use prices (US-13), refunds by the operator (US-14) and the Stripe adapter.
- The state history (`BikeStateChange`, NFR7), the monthly statement and the KPIs (epics 8 and 9).
- Each feature covers one story only. Rules that belong to other stories are tested there: an e-bike in MAINTENANCE is not listed (US-25 checks it through the listing of US-04); the deposit in an unlock with a booking follows the same rule as without one (US-39).
