# PedalPoint
 
[![CI](https://github.com/PedalPoint-TQS/PedalPoint/actions/workflows/ci.yml/badge.svg)](https://github.com/PedalPoint-TQS/PedalPoint/actions/workflows/ci.yml)
[![E2E](https://github.com/PedalPoint-TQS/PedalPoint/actions/workflows/e2e.yml/badge.svg)](https://github.com/PedalPoint-TQS/PedalPoint/actions/workflows/e2e.yml)
[![CD](https://github.com/PedalPoint-TQS/PedalPoint/actions/workflows/cd.yml/badge.svg)](https://github.com/PedalPoint-TQS/PedalPoint/actions/workflows/cd.yml)
[![CodeQL](https://github.com/PedalPoint-TQS/PedalPoint/actions/workflows/github-code-scanning/codeql/badge.svg)](https://github.com/PedalPoint-TQS/PedalPoint/security/code-scanning)
 
[![Quality Gate Status](https://sonarcloud.io/api/project_badges/measure?project=irisslucas_PedalPoint&metric=alert_status)](https://sonarcloud.io/summary/new_code?id=irisslucas_PedalPoint)
[![Coverage](https://sonarcloud.io/api/project_badges/measure?project=irisslucas_PedalPoint&metric=coverage)](https://sonarcloud.io/summary/new_code?id=irisslucas_PedalPoint)
[![Bugs](https://sonarcloud.io/api/project_badges/measure?project=irisslucas_PedalPoint&metric=bugs)](https://sonarcloud.io/summary/overall?id=irisslucas_PedalPoint)
[![Vulnerabilities](https://sonarcloud.io/api/project_badges/measure?project=irisslucas_PedalPoint&metric=vulnerabilities)](https://sonarcloud.io/summary/overall?id=irisslucas_PedalPoint)
[![Maintainability Rating](https://sonarcloud.io/api/project_badges/measure?project=irisslucas_PedalPoint&metric=sqale_rating)](https://sonarcloud.io/summary/overall?id=irisslucas_PedalPoint)
[![Security Rating](https://sonarcloud.io/api/project_badges/measure?project=irisslucas_PedalPoint&metric=security_rating)](https://sonarcloud.io/summary/overall?id=irisslucas_PedalPoint)
 
## 1. Project abstract
 
**PedalPoint** is an e-bike sharing service for a university campus, run as fleet-as-a-service.
 
PedalPoint Mobility Ltd. runs a fleet of e-bikes and cargo e-bikes for Ria Nova University (both fictional). Students and staff with a @ua.pt account find an e-bike at a campus hub, book it for a period or unlock it on the spot, and return it to any hub with free space, where it charges. A deposit is held while the e-bike is in use, and each trip includes 45 minutes; the extra minutes are charged per minute. The operator handles maintenance tickets with SLA deadlines, and the university sets the rules of use and follows the service through KPIs.
 
Future work: passes (monthly and semester), the monthly statement for the university and reporting stolen e-bikes were planned but are not implemented. The product specification (`docs/PedalPoint_Product_Specification.pdf`) lists all the known limitations.
 
## 2. Project team
 
| Name | Role |
| --- | --- |
| Íris Lucas | Team Coordinator |
| Francisco Baptista | Product Owner |
| Guilherme Gomes | QA Engineer |
| Bohdan Popov | DevOps Master |
 
All members are also developers.
 
## 3. Project bookmarks
 
- Jira backlog: https://pedalpoint.atlassian.net/jira/software/projects/PDP/boards/1/backlog
- API documentation (Swagger UI): http://deti-tqs-21.ua.pt/swagger-ui.html (UA network or VPN); the OpenAPI document is at `/v3/api-docs`. Log in with `POST /api/auth/login`, then press *Authorize* and paste the token to try the protected endpoints.
- Static analysis dashboard (SonarCloud): https://sonarcloud.io/summary/new_code?id=irisslucas_PedalPoint
- Observability dashboard (Grafana, SLOs and alerts): http://deti-tqs-21.ua.pt/grafana/ (UA network or VPN; user `admin`); how it works in [docs/observability.md](docs/observability.md)
- Deployed application: http://deti-tqs-21.ua.pt (UA network or VPN)
 
## Repository structure
 
```
backend/     Spring Boot service (Java 21)
frontend/    Web UI (React + TypeScript), served by Nginx
simulator/   Fleet telemetry simulator (publishes MQTT telemetry, charges docked e-bikes)
infra/       Configuration of the containers (Mosquitto, Prometheus, Grafana) and the deployment script
docs/        Reports (PDF) and presentation
.github/     CI workflows and pull request template
AGENTS.md    Instructions for AI agents (build commands, style, definition of done)
```
 
## Running locally
 
Docker must be running.
 
```
docker compose up --build     # the whole stack
docker compose down -v        # stop it and delete the database volume
```
 
| Service | What it is | Address |
| --- | --- | --- |
| `frontend` | Web UI; Nginx also proxies `/api` to the backend | http://localhost (port `FRONTEND_PORT`, default 80) |
| `backend` | Spring Boot API | http://localhost:8080 |
| `db` | PostgreSQL 16 | `localhost:5432` (`DB_PORT`) |
| `mosquitto` | MQTT broker | `localhost:1883` (`MQTT_PORT`) |
| `simulator` | Publishes the telemetry of the demo e-bikes and charges the docked ones | no port |
| `prometheus` | Collects the metrics of the backend (`/actuator/prometheus`); start it with `docker compose up prometheus grafana` | no port |
| `grafana` | SLO dashboard and alerts (PDP-464, [docs/observability.md](docs/observability.md)) | http://localhost/grafana/ (`admin`/`admin`) |
 
Settings, all optional (environment variables or a `.env` file next to `docker-compose.yml`):
 
| Variable | Default | Meaning |
| --- | --- | --- |
| `POSTGRES_USER`, `POSTGRES_PASSWORD` | `pp`, `pp` | database credentials (development values) |
| `DB_PORT`, `MQTT_PORT`, `FRONTEND_PORT` | `5432`, `1883`, `80` | host ports; change them if one is already in use |
| `SIMULATOR_TICK_SECONDS` | `60` | real seconds per simulated minute; use `5` to see e-bikes charge quickly |
 
The `backend` waits for the database and the broker to be healthy, and the simulator for the broker.
 
Try it:
 
```
curl "localhost:8080/api/hubs"
curl "localhost:8080/api/hubs/1/bikes?type=E_BIKE"
```
 
Then open the Web UI, register with a @ua.pt email and look at a hub. The e-bike `PP-E003` starts at 12% in the `CHARGING` state; it reaches the minimum 20% after 8 simulated minutes and then appears as available (about 16 seconds with `SIMULATOR_TICK_SECONDS=2`).
 
### End-to-end tests (Playwright)
 
The core flows of the web UI (register and log in, hubs and e-bikes, book an e-bike, start and end a trip) run in a
real browser against the whole stack (`frontend/e2e/`, PDP-59). Start the stack **without the simulator** (the tests
send the e-bike telemetry themselves), then run them from `frontend/`:
 
```
docker compose up -d --build frontend    # web UI on :80, backend, database and broker; no simulator
cd frontend && npm ci && npx playwright install chromium
npm run test:e2e                         # report: npx playwright show-report
```
 
`e2e/accessibility.e2e.ts` also checks the login, register, hubs, hub and My activity pages with axe (WCAG 2.1 A and AA, PDP-61): a serious or critical violation fails the test, and every violation found is attached to the report.
The backoffice page (PDP-461) is checked too when the stack has the demo data, which creates `demo-manager@ua.pt`: start the stack with `PEDALPOINT_DEMO_ENABLED=true PEDALPOINT_DEMO_PASSWORD=<password>` and run the tests with `E2E_MANAGER_PASSWORD=<password>`; without it that test is skipped. In GitHub the workflow uses the secret `PEDALPOINT_DEMO_PASSWORD`.

The pages of the staff (PDP-473) are tested with the same demo accounts: `e2e/tickets.e2e.ts` (an operator registers an e-bike, opens a ticket and assigns it to `demo-technician@ua.pt`, who closes it; the e-bike is then retired) and `e2e/backoffice.e2e.ts` (rules of use, capacity of a hub and KPIs; every change is undone at the end of its test). Without `E2E_MANAGER_PASSWORD` they are skipped, except the checks that a user without the role cannot open those pages. `e2e/charges.e2e.ts` (the deposit of a trip, held and then released) needs no demo data.
The tests can run again on the same database (each one registers a new user and leaves the e-bikes as it found them).
In GitHub they run in their own workflow, `.github/workflows/e2e.yml`: every night on `dev`, on release pull requests
into `main`, on a push that changes the E2E tests and by hand (Actions > E2E > Run workflow). If port 80 is taken, set `FRONTEND_PORT` and
`E2E_BASE_URL=http://localhost:<port>`.

Lighthouse (PDP-481) checks the login, hubs and My activity pages with the mobile settings: with the stack up, run `npm run lighthouse` from `frontend/` (it registers a new user for the pages behind the login).
Accessibility or best practices below 0.9 fails the run; performance below 0.8 is only a warning. The HTML reports go to `frontend/lighthouse-report/`, and in GitHub to the `lighthouse-report` artifact of the E2E workflow.

## Tests and checks
 
CI (`.github/workflows/ci.yml`) runs three jobs on every push and pull request: `backend`, `simulator` and `frontend`. The backend job also sends the analysis of the backend and the frontend (with the coverage of both) to SonarCloud and fails if the quality gate fails; the settings are in `sonar-project.properties`. CodeQL (GitHub default setup) also scans the Java, TypeScript and workflow code on every push and pull request; the alerts are in Security > Code scanning. Locally, each part has its own command:
 
```
cd backend   && ./mvnw verify    # unit + integration tests + Cucumber scenarios (needs Docker)
cd simulator && ./mvnw verify    # unit tests + integration test against Mosquitto (needs Docker)
cd frontend  && npm ci && npm run lint && npm test && npm run build
cd frontend  && npm run test:coverage   # coverage report in frontend/coverage (lcov.info is sent to SonarCloud)
```
 
The Gherkin scenarios live in `backend/src/test/resources/features`; after `./mvnw verify` the Cucumber report is in `backend/target/cucumber-reports/` (HTML, plus JSON for Xray).
On every push to `main`, CI imports the feature files into Xray (creating or updating the Tests, linked to the stories by the `@PDP-<n>` tags) and then the Cucumber results as a new Test Execution in project PDP, together with the results of the unit and integration tests linked to their stories by `@Requirement` (JUnit XML in `backend/target/xray-reports/`).
 