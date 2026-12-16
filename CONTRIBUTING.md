# Contributing to PedalPoint

Short rules for working on this repository. Agent-specific instructions are in `AGENTS.md`. The full quality strategy is in the QA Manual (`docs/`).

## 1. Workflow

Story work goes to `dev`; `main` only receives releases from `dev`.

1. Pick a story that meets the Definition of Ready (section 3) and move it to **In Progress**.
2. Create a branch from an up-to-date `dev`:

   ```bash
   git checkout dev && git pull
   git checkout -b PDP-<number>-<short-description>
   ```

3. Commit often on your branch. Before pushing, run the tests (see section 6).
4. Open a pull request to `dev`, with yourself as Assignee, and fill in the template:

   ```bash
   gh pr create --base dev --assignee @me
   ```

5. Ask a teammate and Copilot to review it.
6. After the merge, delete the branch and move the Jira item to **Done** once the Definition of Done (section 4) is met.

To release, open a pull request from `dev` to `main` titled `Release <iteration>`. Merging it into `main` deploys to the VM.
`dev` and `main` are both protected: nobody pushes to them directly; every change needs a pull request with 1 approval and the required checks `backend`, `frontend` and `simulator` green.
Every pull request has its author as Assignee.

## 2. Naming

| What | Format | Example |
|---|---|---|
| Branch | `PDP-<number>-<short-description>` | `PDP-19-login-ua-email` |
| Commit | `PDP-<number>: <what changed>` | `PDP-19: reject non @ua.pt emails on registration` |
| Pull request title | `PDP-<number>: <story title>` | `PDP-19: Register and log in with a @ua.pt email` |

The Jira key must appear in all three, so the work shows up in Jira. The exceptions are Dependabot pull requests and release pull requests from `dev` to `main` (section 5).

## 3. Definition of Ready

A story can only be added to a sprint and moved to **In Progress** when:

- [ ] it is written as "As a … I want … so that …" and belongs to an epic;
- [ ] it has acceptance criteria in Gherkin, with the happy path and at least one error case;
- [ ] it has story points;
- [ ] if it touches the API, the endpoints are identified (method, path, expected responses);
- [ ] it does not depend on work that is not on `main` yet, or the dependency is written in the story.
## 4. Definition of Done

A story can only be moved to **Done** when:

- [ ] its Gherkin scenarios are automated and pass: with Cucumber for backend behaviour; for Web UI stories, with component tests (Vitest) until Playwright is added in I4;
- [ ] it has the tests of the right type (table below);
- [ ] coverage on new code is at least **80%** and the SonarCloud quality gate passed;
- [ ] CI is green: build, tests, lint (backend, simulator and frontend) and quality gate;
- [ ] if it touches the API, every new or changed endpoint is documented in OpenAPI (description, request, responses and errors) and shows in Swagger UI;
- [ ] the pull request was approved by a teammate and the AI review findings are answered;
- [ ] the pull request is merged into `main`, and, once continuous deployment is in place, the deployment succeeded.
**Tests required by type of change**

| The story changes… | Required tests |
|---|---|
| Business rules | Unit tests (`*Test`), including error cases |
| REST endpoints or the database | Integration tests (`*IT`, Testcontainers) and OpenAPI documentation |
| Behaviour visible to the user (core story) | Acceptance tests: the Gherkin scenarios run by Cucumber |
| Web UI | Component tests (Vitest + React Testing Library); end-to-end test of the main flow with Playwright from I4 |
| Adapters (MQTT, payments) | Integration tests with the container or the provider's test mode |

## 5. Merge policy

This policy applies to pull requests into `dev` and into `main`.

A pull request can only be merged when all required checks are green and:

- [ ] the branch and the title include the Jira key (except release pull requests, see below);
- [ ] the story meets the Definition of Done above;
- [ ] at least one other team member approved it (the author does not count);
- [ ] the AI review findings are listed in the PR as accepted or rejected.
Checks that run in CI (one job each): `backend` (lint, build and tests with `./mvnw -B verify`, SonarCloud quality gate that fails below 80% coverage on new code), `simulator` (lint, build and tests) and `frontend` (lint, tests, build). These three are the required checks on `dev` and `main`: all of them must be green to merge into `dev` or `main` (PDP-45). The SonarCloud quality gate runs inside the `backend` job and covers the backend and the frontend (the frontend job sends its coverage to it), so coverage below 80% on new code of either fails `backend`.

Container images are scanned with Trivy in the `image-scan` job (PDP-56): it builds the backend, frontend and simulator images and fails on a HIGH or CRITICAL vulnerability that has a fix. It is not a required check, but a red `image-scan` must be fixed (update the base image or the package) or accepted in `.trivyignore` with the reason and a review date.

The `dependency-scan` job (PDP-466) runs Trivy on the repository files, so the libraries declared in the `pom.xml` files and in `package-lock.json` are checked on every build, without building an image. Same rules and same `.trivyignore` as `image-scan`; also not a required check. Image builds retry `apt-get` (`Acquire::Retries`), Maven retries failed downloads (`MAVEN_OPTS` in `ci.yml`), and `image-scan` writes the same Docker layer cache as CD, so the dependencies are not downloaded again on every build.

Java lint is Checkstyle with the rules in `backend/config/checkstyle.xml` (the simulator has an identical copy: change both together). Run it with `./mvnw checkstyle:check@checkstyle`; `./mvnw verify` runs it too. It checks imports, naming, braces, trailing whitespace, tabs and a line length of 140, in main and test code.

Story pull requests into `dev` use **Squash and merge**, so each story becomes one commit on `dev` with the PR title.
The release pull request from `dev` to `main` uses **Create a merge commit**, so `dev` and `main` do not diverge.

Release pull requests from `dev` to `main` are an exception to the Jira key rule: their title is `Release <iteration>` and the description lists the stories included.

Dependabot pull requests follow the same rules. Do not merge updates that change the Java version (for example, Temurin 25 or 26): the project uses Java 21.

## 6. Running the tests

From `backend/`:

```bash
./mvnw -B test     # unit tests only
./mvnw -B verify   # unit, integration and acceptance tests and coverage (Docker must be running)
```

From `frontend/`:

```bash
npm ci
npm run lint       # ESLint and Prettier
npm test           # Vitest
npm run build
```

From `simulator/`:

```bash
./mvnw -B verify
```

### Xray Test keys

CI imports the feature files into Xray, which creates a Test for each new scenario. The Cucumber results are only
linked to a Test when the scenario has its Test key tag (`@TEST_PDP-<n>`). After a new scenario was imported for the
first time (its first push to `main`), add its key from the repository root and commit the change:

```bash
read -rs -p 'Xray client id: ' XRAY_CLIENT_ID; echo; read -rs -p 'Xray client secret: ' XRAY_CLIENT_SECRET; echo
export XRAY_CLIENT_ID XRAY_CLIENT_SECRET    # typed, not saved in the shell history
infra/xray/tag-features.sh --dry-run        # shows what would change
infra/xray/tag-features.sh
```

The script only adds tags: it never removes a tag or changes a step.

### Xray: unit and integration tests

Every JUnit test (`*Test`, `*IT`) is linked to the story it tests with `@Requirement` (xray-junit-extensions, PDP-58):

```java
@Requirement("PDP-41")
@Test
void aUserWithAConfirmedBookingCannotBookAgain() { ... }
```

Only annotated tests go into the report (`backend/target/xray-reports/`). On every push to `main`, CI adds it to the
Test Execution of the Cucumber results: each test becomes a Generic Test on its first import, linked to its story,
with the result of the run. A test without `@Requirement` is left out of Xray.

## 7. Code style

**Backend**

- Base package `tqs.ua.pedalpoint.backend`, with one sub-package per domain area (`hub`, `bike`, `booking`, ...).
- Constructor injection only. No `@Autowired` on fields.
- Controllers only handle HTTP and return DTOs (Java records), never entities. Business rules live in services.
- The database schema is owned by Flyway: every change is a new migration in `src/main/resources/db/migration`, named `V<n>__description.sql`. Never edit a migration that is already on `main`.
- External systems (telemetry, payments) are only used through their interfaces.
- Document every endpoint for the OpenAPI documentation.
- No secrets in the code. Use environment variables (see `docker-compose.yml`).
- Checkstyle must pass (`./mvnw checkstyle:check@checkstyle`): no unused or star imports, no tabs, braces on every `if`, lines up to 140 characters.
**Tests**

- Unit tests: `*Test.java`, no Spring context, collaborators mocked.
- Integration tests: `*IT.java`, real PostgreSQL through Testcontainers, pinned image versions.
- Test names say what is expected, for example `rejectsBookingWhenBatteryBelowMinimum`.
- Gherkin scenarios of core stories live in `src/test/resources/features/`, one file per story.
**Frontend**

- React + TypeScript. Formatting by Prettier and rules by ESLint: `npm run lint` must pass (`npm run format` fixes formatting).
- Calls to the backend only through `src/api.ts`, with relative `/api` paths.
- Every form field has a label; buttons have text; errors use `role="alert"`.
- Elements used by tests get a stable `id` or `data-testid`.
**Simulator**

- Same Java rules as the backend, including Checkstyle (package `tqs.ua.pedalpoint.simulator`, constructor injection, pinned image versions in tests).
## 8. Review checklist

When reviewing a pull request, check that:

- [ ] the change does what the story asks, and nothing unrelated;
- [ ] the business rules match the specification;
- [ ] there are tests for the new behaviour, including error cases;
- [ ] names are clear and there is no dead or commented-out code;
- [ ] no secrets or personal data were added;
- [ ] new endpoints are documented;
- [ ] AI-generated code was read and understood by the author.
Leave at least one comment on every pull request you review.

## 9. References

- Agent instructions: `AGENTS.md`
- QA Manual and Product Specification: `docs/`
- Jira backlog: https://pedalpoint.atlassian.net/jira/software/projects/PDP/boards/1/backlog
