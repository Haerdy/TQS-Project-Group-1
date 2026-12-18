# AGENTS.md

Instructions for AI coding agents (Claude Code, Codex, Copilot, Cursor, …) working in this repository.
Humans should read [`README.md`](README.md) first; this file covers what an agent needs to work here safely.

## Project in one paragraph

TäheLaev is a multi-tenant Fleet-as-a-Service platform for autonomous medicine-delivery robots in hospitals
(TQS course, University of Aveiro, Group 1). Three roles: Platform Admin, System Admin (one hospital) and End User.
Each hospital (`Fleet`) is a tenant whose data is fully isolated from the others. Robots are simulated, not real.
The requirements are the user stories US01–US12 and business rules BR1–BR14 in [`docs/`](docs/).

## Repository layout

| Path | What it is |
| :- | :- |
| `Backend/tahelaev/` | Spring Boot 4.2, Java 21, Maven. Layers: `auth`, `controller`, `service`, `geo`, `payment`, `observability`, `repository`, `domain`, `enums`, `dto`, `event`, `exception`, `config`, `fleet/port` (`FleetCommandPort`), `infrastructure/mqtt` (MQTT adapter) |
| `Backend/tahelaev/src/test/` | Unit, slice, integration and Cucumber tests; Gherkin in `src/test/resources/features/` |
| `Simulator/` | Python MQTT fleet simulator (5 Aveiro robots, `scenario.yml`) and its pytest tests; talks to the backend only via the Mosquitto broker |
| `Frontend/` | React 18 + Vite 5 SPA, served by Nginx (`nginx.conf` proxies `/api/` and SSE to the backend) |
| `E2E/` | Playwright for Java + Cucumber browser tests against a running stack (`docker-compose.e2e.yml`, `geocoder-stub/`); CI runs them on pushes to `dev` |
| `performance/k6-pipeline/` | k6 scripts for SLO1–SLO5; CI runs them after each deploy to `dev` |
| `docker/init.sql` | PostgreSQL schema and seed data (2 hospitals, robots, end users, medicine catalogue) |
| `docs/` | Epics, personas, user stories, business rules table, Git & Jira policy, PR template |
| `.github/workflows/ci.yml` | CI (build, tests, coverage, SonarCloud, Xray), CD (deploy `main`/`dev`), then k6 and E2E against `dev` |

## Commands

```bash
# Backend: build, all tests, coverage check (this is what CI runs)
cd Backend/tahelaev && ./mvnw -B clean verify

# Backend: a single test class
cd Backend/tahelaev && ./mvnw -B test -Dtest=ParcelServiceUS08Test

# Simulator unit tests (CI runs them too)
cd Simulator && pip install -r requirements.txt pytest && python -m pytest test_simulator.py

# Whole stack (frontend :80, backend :8080, postgres :5432, plus broker and simulator on the internal network)
docker compose up --build

# Frontend dev server (http://localhost:5173, proxies /api to :8080)
cd Frontend && npm install && npm run dev

# E2E (needs its own stack first: see E2E/README.md)
cd E2E && ./mvnw verify
```

Backend tests run on H2 in PostgreSQL mode with geocoding, background dispatch retry, MQTT and auth turned off
(`src/test/resources/application.properties`); they need no network and no database.
Demo accounts from `docker/init.sql` all use the password `password`.

## Rules you must follow

### Ask the human first
- **Never commit, push, merge, rebase or open/close a PR without explicit approval from the user** in the conversation.
- Never push to `main` or `dev`; they are protected and deploy automatically.
- Never change `.github/workflows/`, `docker-compose.yml` or `docker/init.sql` unless the task asks for it.
- Never add secrets, tokens or real credentials to code, config or tests. CI secrets live in GitHub.

### Traceability (Jira project key `TG`)
- Every change belongs to a Jira issue. Branch: `<type>/TG-<n>-<short-description>`, types `feat`, `fix`, `test`,
  `docs`, `chore` (e.g. `test/TG-231-e2e-playwright`).
- Commit subject: `TG-<n> <type>: <imperative summary>`, at most 72 characters, one logical change per commit
  (e.g. `TG-14 test: add unit tests for duplicate hospital name rejection`).
- PR title: Conventional Commits with the key, e.g. `fix(TG-14): make the order flow server-driven`.
  Fill in [`docs/prTemplate.txt`](docs/prTemplate.txt). Full policy: [`docs/git_and_jira_integration_policy.md`](docs/git_and_jira_integration_policy.md).

### Business rules
- The rules and their exact boundaries are in [`docs/TäheLaev — Business Rules table.docx`](docs/). Do not change a
  threshold (battery 20 %, reserve 10 %, drain 5 %/km, 2.0–8.0 °C, 10-min delay tolerance, pricing rates) without
  the user asking: tests and acceptance criteria depend on them.
- **BR10 (tenant isolation):** another hospital's or another user's record returns **404**; a wrong role returns
  **403**. Enforce it through `SessionAuthInterceptor` / `TenantAccessGuard`, never by trusting IDs from the client.
- Robot operational status is set by the system, never by a client request. Prices are frozen when an order is confirmed.
- Orders are paid through the simulated gateway `payment/SandboxPaymentGateway` (test card `4242424242424242`, no network).
  Never store more than the card's last four digits and the `sbx_` reference; refund the charge if the order is not saved.
  A real provider goes behind `payment/PaymentGateway`.
- Map errors through the existing exceptions and `GlobalExceptionHandler`: `ResourceNotFoundException` → 404,
  `ForbiddenOperationException` → 403, `BusinessRuleViolationException` / `BadRequestException` → 400,
  `ConflictException` / `InvalidStateException` → 409, `InvalidCredentialsException` → 401,
  `PaymentDeclinedException` → 402, `GeocodingUnavailableException` → 503.

### Tests
- Every behaviour change comes with tests. Test business rules **at their boundaries** (e.g. BR1: 19 % refused, 20 % accepted).
- Acceptance tests are Gherkin features tagged with their story and rules, e.g. `@US08 @BR5 @BR10`, with step
  definitions in `src/test/java/.../acceptance/`.
- Link tests to Jira for Xray with `@Requirement("TG-<n>")` where the surrounding tests do.
- Use the injected `Clock` (`config/TimeConfig`) for anything time-based, so tests can fix the time.
- CI fails if JaCoCo line coverage drops below **80 %** or the SonarCloud Quality Gate fails. Run
  `./mvnw -B clean verify` before saying a change is done, and report failures as they are.

### Code style
- Follow the existing layering: controllers stay thin, business logic lives in services, data access in repositories,
  API shapes in `dto/`.
- Keep changes focused on the task; do not reformat or refactor unrelated code.
- Write code, comments, commit messages and docs in English.

## Definition of done

1. The behaviour matches the user story's acceptance criteria and the business rules.
2. Unit/integration tests and, for story behaviour, a tagged Gherkin scenario are added or updated.
3. `./mvnw -B clean verify` passes locally (tests and the 80 % coverage check).
4. Docs (`README.md`, this file, `docs/`) are updated if setup, behaviour or the API changed.
5. A human reviews and approves before anything is merged.
