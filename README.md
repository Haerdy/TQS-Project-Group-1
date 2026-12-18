# TäheLaev — Fleet-as-a-Service Platform for Autonomous Medicine Delivery

[![CI](https://github.com/Haerdy/TQS-Project-Group-1/actions/workflows/ci.yml/badge.svg)](https://github.com/Haerdy/TQS-Project-Group-1/actions/workflows/ci.yml)
[![SonarCloud Quality Gate](https://sonarcloud.io/api/project_badges/measure?project=Haerdy_TQS-Project-Group-1&metric=alert_status)](https://sonarcloud.io/project/overview?id=Haerdy_TQS-Project-Group-1)

Project developed for the **Software Quality and Testing (TQS)** course at the **University of Aveiro** (Group 1).

---

## Project Team

All team members act as **Developers** (implementing and testing user stories), while also holding the additional roles defined in the project guidelines:

| Name | Student ID | Primary Role | GitHub |
| :--- | :--- | :--- | :--- |
| Arthur Haerdy Monteiro | 122886 | **Team Coordinator** & Developer | [@Haerdy](https://github.com/Haerdy) |
| Pärli Kilusk | 138131 | **Product Owner** & Developer | [@paliku](https://github.com/pakilu) |
| Lisle Faria | 126035 | **QA Engineer** & Developer | [@LisleAFaria](https://github.com/LisleAFaria) |
| Miguel Figueiredo | 125115 | **DevOps Master** & Developer | [@miguelfigueiredomarques](https://github.com/miguelfigueiredomarques) |

---

## Project Bookmarks

| Resource | Link / Location |
| :--- | :--- |
| **GitHub Repository** | [Haerdy/TQS-Project-Group-1](https://github.com/Haerdy/TQS-Project-Group-1) |
| **Static Analysis Dashboard (SonarCloud)** | [SonarCloud — Haerdy_TQS-Project-Group-1](https://sonarcloud.io/project/overview?id=Haerdy_TQS-Project-Group-1) |
| **CI/CD Pipeline (GitHub Actions)** | [CI Workflows](https://github.com/Haerdy/TQS-Project-Group-1/actions/workflows/ci.yml) |
| **Jira Backlog** | [Jira](https://tqs-group1.atlassian.net) |
| **Deployed Application** | [http://deti-tqs-18](http://deti-tqs-18) |
| **API Documentation** | Swagger UI: [main](http://deti-tqs-18/swagger-ui/index.html) *(once merged to `main`)* · [dev](http://deti-tqs-18:8081/swagger-ui/index.html) · Local: `http://localhost:8080/swagger-ui/index.html` (`/v3/api-docs`, `/v3/api-docs.yaml`) |
| **Observability Dashboard** | Grafana: [main](http://deti-tqs-18/grafana/) *(once merged to `main`)* · [dev](http://deti-tqs-18:8081/grafana/) · Local: `http://localhost/grafana/` (or `http://localhost:3000/grafana/`) · Health: `/actuator/health` · Prometheus metrics: `http://localhost:8080/actuator/prometheus` |
| **Project Documentation** | [`docs/`](docs/) folder |

---

## 1. About the Project

### 1.1 Concept and Concretization
Within the **Light-Mobility Fleet-as-a-Service (FaaS)** theme, **TäheLaev** is a multi-tenant platform for managing and operating **autonomous medicine delivery robot fleets** for healthcare institutions (fictional hospitals and clinics such as *Hospital Central de Aveiro* and *Hospital Universitário de Coimbra*).

The platform enables multiple hospitals to operate in complete data isolation, managing both **Standard** and **Refrigerated** robots — essential for temperature-sensitive medicines such as insulin and vaccines — covering fleet registration, delivery order creation, automated dispatch, live fleet monitoring, alerting, and usage-based billing/revenue reporting.

### 1.2 Personas and Access Roles
As specified in [`docs/Personas.pdf`](docs/Personas.pdf), the system supports three user roles with role-based access control (RBAC) and strict tenant isolation:

1. **Platform Admin (*Platform Manager*)**: Onboards new hospitals and their initial System Admin accounts, inspects client instances in read-only support mode, configures platform fee policies (monthly fee per active robot used plus percentage fees on mileage and parcel value), and reviews platform-wide usage and revenue reports.
2. **System Admin (*Fleet & Operations Manager*)**: Manages their hospital's robot fleet and lifecycle transitions, tracks delivery orders, monitors live telemetry and alerts on the fleet dashboard, triggers operational controls (*pause*, *resume*, *recall*), performs manual order reassignments or reprioritizations, and configures institutional pricing policies.
3. **End User (*Patient / Healthcare Customer*)**: Builds a cart with multiple medicines, specifies pickup/delivery addresses and urgency, inspects an itemized cost breakdown before confirming, tracks real-time order status updates, and cancels orders prior to pickup.

### 1.3 Epics and MVP Scope
The product is structured into **7 epics** ([`docs/Epics for TäheLaev.pdf`](docs/Epics%20for%20T%C3%A4heLaev.pdf)) and **12 User Stories** (`US01`–`US12`, detailed in [`docs/User Stories .docx`](docs/User%20Stories%20.docx)):

| # | Epic | Functional Summary | User Stories |
| :---: | :--- | :--- | :--- |
| 1 | **Fleet Management** | Robot CRUD (*Standard* and *Refrigerated*), filtering/search, and allowed lifecycle transitions (`Registered`, `Active`, `Out of service`, `Retired`). | `US03`, `US04` |
| 2 | **Robot Simulation** | Deterministic (seeded) simulation of routes, live positions, battery drain, refrigerated compartment temperature, and malfunctions. | `US05` |
| 3 | **Delivery Order Management** | Multi-item medicine orders, automatic refrigeration detection, itemized price preview, status tracking, and cancellation rules. | `US06`, `US07`, `US08` |
| 4 | **Dispatch & Assignment** | Automatic matching to the closest eligible robot, priority queuing (*Urgent* > *Normal*) with FIFO tie-breaking, failure reassignment, and audited manual overrides. | `US09`, `US10` |
| 5 | **Live Fleet Dashboard** | Real-time operational dashboard with fleet summary, active orders, alerts (*low battery*, temperature, delay, robot failure, no robots available), and robot controls (*pause*, *resume*, *recall*). | `US11` |
| 6 | **Accounts, Roles & Tenancy** | Hospital onboarding, session-based authentication, role-based authorization, and strict tenant isolation across hospitals. | `US01`, `US02` |
| 7 | **Charging, Billing & Reports** | Distance-based transport rates, institutional and platform fees, and monthly hospital usage and revenue reports. | `US07`, `US12` |

> **Out of scope for the MVP:** real hardware/IoT integration or OTA firmware updates, real B2B invoicing or live payment processing (orders are paid through a payment sandbox instead, see below), native mobile apps, external hospital inventory integration, multi-stop or scheduled orders, and camera feeds or remote teleoperation.

#### Payment sandbox
Each order is paid by card when it is confirmed (`POST /api/parcels`, field `payment`). The gateway is simulated
(`payment/SandboxPaymentGateway`): no network, no real money, deterministic outcomes chosen by test card.

| Card number | Result |
| :- | :- |
| `4242 4242 4242 4242` (or any other valid number, Luhn check) | Approved; the order is created and its frozen total charged |
| `4000 0000 0000 0002` | Declined (`402`, "the card was refused"); no order is created |
| `4000 0000 0000 9995` | Declined (`402`, "insufficient funds"); no order is created |
| A number failing the Luhn check, a bad CVC or expiry month | `400`, nothing is charged |

A card is valid until the end of its expiry month. Cancelling an order before pickup (`BR5`) refunds it in full.
If the order is not committed after its card was charged (a failed save, dispatch or commit), the charge is
refunded automatically. Refunds are idempotent per payment reference, so retrying a cancellation whose save failed
never refunds twice.
Only the card's last four digits and the sandbox reference (`sbx_…`) are stored, never the full number or CVC.
A real provider would be added by implementing `payment/PaymentGateway`.

### 1.4 Core Business Rules (`BR1`–`BR14`)
All critical business rules and boundary values are formally documented in [`docs/TäheLaev — Business Rules table.docx`](docs/T%C3%A4heLaev%20%E2%80%94%20Business%20Rules%20table.docx), including:
- **Eligibility & Battery (`BR1`, `BR2`, `BR8`)**: Minimum 20% battery to be booked, minimum 10% battery reserve after the estimated round trip (5%/km drain), and automatic low-battery alert / charging transition below 20%.
- **Payload & Refrigeration (`BR3`, `BR4`, `BR9`)**: Weight must be > 0 kg and within robot capacity; temperature-sensitive items require a refrigerated robot operating within the safe `2.0–8.0 °C` range.
- **Lifecycles & Cancellation (`BR5`, `BR6`, `BR12`)**: Cancellation is only allowed before pickup (`Created`, `Assigned`); `Retired` is terminal; malfunctions or recalls requeue `Assigned` orders and mark `In transit` orders as `Failed`.
- **Pricing, Priority, Delays & Isolation (`BR7`, `BR10`, `BR11`, `BR13`, `BR14`)**: Frozen pricing formula with half-up rounding upon order confirmation; `Urgent` orders dispatched before `Normal` (oldest first within the same priority); delayed-delivery alert after +10 min past ETA; cross-hospital access returns `404` and unauthorized roles return `403`; monthly billing counts only `Delivered` orders and robots with at least one completed delivery.

---

## 2. Objectives

Aligned with the *TQS: Project assignment guidelines*, this project aims to:

1. **Enterprise MVP Architecture**: Specify and deliver a functional MVP applying enterprise architecture patterns with **Spring Boot** and **Java 21** on the backend and a responsive web UI on the frontend.
2. **Software Quality Assurance (SQA)**: Design and apply an SQA strategy from the start, ensuring strong test coverage, requirements-to-tests traceability, and thorough validation of business rules and boundary conditions.
3. **DevOps Practices (CT / CI / CD)**: Automate continuous testing, continuous integration with a blocking Quality Gate (SonarCloud + JaCoCo), dependency vulnerability scanning, and containerized continuous delivery via Docker Compose.
4. **Agile Project Management & Traceability**: Plan and track work in weekly iterations using **Jira** and **Xray**, linking branches, commits, and Pull Requests to their Jira Issue Keys (`TG-*`), as documented in [`docs/git_and_jira_integration_policy.md`](docs/git_and_jira_integration_policy.md).
5. **Intentional & Critical Use of AI**: Use AI assistants and agents under explicit team rules (mandatory human approval on every merge, specification-driven generation from Gherkin scenarios, and critical impact analysis documented in the QA Manual).

---

## 3. Architecture and Project Structure

### 3.1 Architecture Overview
The system follows a **containerized three-tier client-server architecture**, orchestrated through [`docker-compose.yml`](docker-compose.yml):

```mermaid
flowchart LR
    User["Browser / User"] -->|"HTTP :80"| Frontend["Frontend<br/>React 18 + Vite<br/>(Nginx Reverse Proxy)"]
    Frontend -->|"/api/* & SSE"| Backend["Backend<br/>Spring Boot 4.2 / Java 21<br/>(REST API + Auth + Actuator)"]
    Frontend -->|"/grafana/*"| Grafana["Grafana<br/>Provisioned Dashboard"]
    Backend -->|"JPA / Hibernate"| DB[("PostgreSQL 16<br/>tahelaev_db")]
    Backend <-->|"MQTT 5: commands / telemetry, events, responses"| Broker["Mosquitto broker"]
    Simulator["Fleet simulator<br/>Python (Simulator/)"] <-->|"MQTT"| Broker
    Prometheus["Prometheus<br/>Metrics Scraper"] -->|"/actuator/prometheus"| Backend
    Grafana -->|"PromQL"| Prometheus
```

- **Frontend (`Frontend/`)**: **React 18** and **Vite 5** single-page application served in production by **Nginx** (`Frontend/nginx.conf`), proxying `/api/` requests to `backend:8080` with buffering disabled to support real-time **Server-Sent Events (SSE)**.
- **Backend (`Backend/tahelaev/`)**: **Spring Boot 4.2.0** (Java 21, Maven) layered application:
  - `auth/`: Session-based authentication (`BCrypt` via `spring-security-crypto`) and `SessionAuthInterceptor` enforcing session validation, tenant isolation (`404`), and role-based authorization (`403`).
  - `controller/`: REST controllers (`Auth`, `Fleet`, `FleetDashboard`, `Robot`, `Parcel`, `Pricing`, `Alert`, `Simulation`, `User`) protected by `TenantAccessGuard`.
  - `service/`: Business logic, automated dispatch engine (`DispatchService`), pricing and monthly reporting (`PricingService`), alerting (`AlertService`), real-time streaming (`FleetLiveUpdatePublisher`, `ParcelStatusStream` via SSE), and fleet simulation (`SimulationService`).
  - `repository/`: **Spring Data JPA** repositories backed by PostgreSQL.
  - `domain/` & `enums/`: JPA entities with inheritance hierarchies for users (`User` → `PlatformManager`, `SystemAdmin`, `EndUser`) and robots (`Robot` → `Standard`, `Refrigerated`), alongside `Fleet`, `Parcel`, `ParcelStatusChange`, `Item`, `Alert`, `DispatchOverrideLog`, `RobotLifecycleLog`, and pricing policies.
  - `dto/`, `event/`, `exception/`: Request/response DTOs, domain events, and centralized `GlobalExceptionHandler`.
- **Database (`docker/init.sql`)**: **PostgreSQL 16** initialized automatically with the relational schema and representative seed data (2 hospitals, 10 robots, 5 end users, 4 active parcels, and a 20-item pharmaceutical catalog).
- **Observability (`observability/`)**: **Spring Boot Actuator** + **Micrometer Prometheus** exposing `/actuator/health` and `/actuator/prometheus` (HTTP latency histograms, JVM, HikariCP, and custom TäheLaev fleet/order/alert metrics), scraped by **Prometheus** and visualized in a provisioned **Grafana** dashboard (`TäheLaev Observability Overview`).
- **Fleet Telemetry Simulator (`Simulator/`)**: a standalone Python service that plays the robots of the scenario in [`Simulator/scenario.yml`](Simulator/scenario.yml): the **5 seeded robots of Hospital Central de Aveiro** (the Coimbra robots are not simulated). It talks to the backend only through the **Mosquitto** broker, using the JSON Schemas in `Backend/tahelaev/src/main/resources/contracts/schemas/`:
  - it publishes `telemetry` (battery, lock state, position, hub, fault) every `emissionIntervalSeconds`, `events` (`FAULT_RAISED`, `FAULT_CLEARED`) and command `responses`;
  - it executes the backend's commands `unlock` (drive to the delivery address), `lock`, `pause`, `resume`, `return` (recall to the nearest hub, BR12), `repair` and `ping`;
  - battery drains at 5 %/km while driving and charges at a hub; a robot that runs flat raises a `BATTERY_DEPLETED` fault, and after a delivery to a patient it waits `returnToHubDelaySeconds` for a new order and then drives back to the nearest hub to recharge (BR8).
  - On the backend, `infrastructure/mqtt/MqttFleetAdapter` is the only class that knows MQTT: services depend on the `FleetCommandPort` interface, so another simulator or real robots can replace it. With `MQTT_ENABLED=false` the `NoOpFleetCommandAdapter` is used instead. The in-process `SimulationService` / `SimulationController` (`/api/simulation`) remain for seeded, deterministic test runs.

### 3.2 Repository Structure

```text
TQS-Project-Group-1/
├── .github/
│   └── workflows/
│       ├── ci.yml                              # CI/CD pipeline (Build, Tests, JaCoCo, SonarCloud, Xray, Deploy)
│       └── prTemplate.txt                      # Pull Request template
├── Backend/
│   └── tahelaev/
│       ├── Dockerfile                          # Spring Boot backend container image
│       ├── pom.xml                             # Maven dependencies, JaCoCo, SonarCloud, Cucumber, Xray
│       └── src/
│           ├── main/java/com/tahelaev/tahelaev/
│           │   ├── auth/                       # Session auth, password hashing, and multi-tenant interceptor
│           │   ├── config/                     # Clock/time configuration
│           │   ├── controller/                 # REST endpoints and TenantAccessGuard
│           │   ├── domain/                     # JPA entities and value objects
│           │   ├── dto/                        # Request and response DTOs
│           │   ├── enums/                      # Robot, parcel, alert, and size enums
│           │   ├── event/                      # Internal status-change domain events
│           │   ├── exception/                  # Domain exceptions and GlobalExceptionHandler
│           │   ├── observability/              # Custom Micrometer domain gauges and event counters
│           │   ├── repository/                 # Spring Data JPA repositories
│           │   └── service/                    # Business rules, dispatch, SSE streaming, and simulation
│           └── test/
│               ├── java/com/tahelaev/tahelaev/ # Unit, slice, integration, Xray, and Cucumber step tests
│               └── resources/features/         # Gherkin BDD scenarios (US03–US12)
├── Frontend/
│   ├── Dockerfile                              # Vite build + Nginx production image
│   ├── nginx.conf                              # /api/ reverse proxy (SSE-enabled) and SPA fallback
│   ├── package.json                            # React 18 / Vite 5 dependencies
│   └── src/
│       ├── api.js                              # REST API HTTP client
│       ├── components/                         # Reusable UI components
│       └── pages/                              # Screens: Fleet, Orders, NewOrder, Alerts, Platform
├── Simulator/
│   ├── simulator.py                            # MQTT fleet simulator (telemetry, events, command handling)
│   ├── scenario.yml                            # Hubs and the 5 simulated Aveiro robots
│   └── test_simulator.py                       # pytest unit tests (run in CI)
├── docker/
│   └── init.sql                                # PostgreSQL schema and representative seed data
├── observability/
│   ├── prometheus/prometheus.yml               # Prometheus scrape config for backend Actuator metrics
│   └── grafana/                                # Provisioned Prometheus datasource & TäheLaev overview dashboard
├── docs/
│   ├── Epics for TäheLaev.pdf                  # 7 epics and in-scope/out-of-scope definitions
│   ├── Personas.pdf                            # User personas and goals
│   ├── TäheLaev — Business Rules table.docx    # Formal BR1–BR14 specification and boundary values
│   ├── User Stories .docx                      # User Stories (US01–US12) with Gherkin acceptance criteria
│   ├── git_and_jira_integration_policy.md      # Branching, commit, and PR conventions linked to Jira
│   └── prTemplate.txt                          # Pull Request review checklist
├── docker-compose.yml                          # Service orchestration (frontend, backend, postgres, broker, simulator)
└── README.md
```

---

## 4. Testing and Quality Strategy (SQA)

The testing strategy follows the test pyramid and the practices defined in Section 5 of the project guidelines, combining automated verification across multiple layers with direct requirements traceability in Jira/Xray.

### 4.1 Types of Tests

| Test Type | Practice | Tools / Technologies | Purpose and Coverage in the Project |
| :--- | :---: | :--- | :--- |
| **Unit Tests** | `T2` | JUnit 5, Mockito (`@ExtendWith(MockitoExtension.class)`), parameterized tests | Fast, isolated verification of business logic in services (`service/*Test.java`), auth/tenant rules (`SessionAuthInterceptorTest`, `TenantAccessGuardTest`), and all boundary values for `BR1`–`BR14`. |
| **Web Layer Slice Tests** | `T2`/`T3` | `@WebMvcTest`, `MockMvc`, `@MockitoBean` | Verify REST contracts, HTTP status codes, payload validation, and `GlobalExceptionHandler` error responses for each controller (`controller/*ControllerTest.java`) without loading the full application context. |
| **Persistence Slice Tests** | `T3` | `@DataJpaTest`, `TestEntityManager`, H2 (PostgreSQL mode) | Validate JPA entity mappings, relationships, ordering, and tenant/owner filtering in custom repository queries (`repository/*Repository*Test.java`). |
| **Integration Tests** | `T3` | `@SpringBootTest`, `@AutoConfigureMockMvc`, `@Transactional` (with Testcontainers planned) | Verify full-stack *API → Service → Repository → Database* flows (`DispatchIntegrationTest`, `ParcelTrackingIntegrationTest`, `PricingIntegrationTest`, `PricingUS12IntegrationTest`, `RobotLifecycleIntegrationTest`, `Us11LiveFleetIntegrationTest`), including strict tenant isolation (`BR10`). |
| **Acceptance Tests (BDD)** | `T1` | Cucumber (`7.27.2`), Gherkin, `cucumber-spring`, JUnit Platform Suite (`CucumberTest`) | Directly automate user story acceptance criteria stored in `src/test/resources/features/` (10 `.feature` files covering `US03`–`US12`), tagged with `@USxx` and `@BRxx`. |
| **Requirements Traceability** | `PM5` | `xray-junit-extensions`, `mikepenz/xray-action` | Links automated tests to Jira stories via `@Requirement("TG-*")` annotations and imports CI JUnit test results automatically into **Xray**. |
| **End-to-End Tests (Web UI)** | `T4` | Selenium / Playwright *(planned in SQA strategy)* | Validate core end-to-end user flows in the web UI (order creation/cancellation, fleet management, live alerts). Run outside the per-commit build in a dedicated/scheduled workflow. |
| **Non-Functional Tests (Load / SLOs)** | `T5`, `T10` | k6 *(planned in SQA strategy)* | Verify the Service Level Objectives (SLOs) defined in the Product Specification against critical flows (e.g., order creation/dispatch latency and status update responsiveness) using automated thresholds. |
| **Static Analysis & Security** | `Q1`–`Q6` | JaCoCo, SonarCloud, Dependabot / dependency scanning, Peer Review | Line coverage tracked via **JaCoCo** (≥ 80% target), static analysis and a **blocking Quality Gate** on **SonarCloud**, mandatory human peer review on PRs, and dependency vulnerability checks. |

### 4.2 CI/CD Pipeline and Workflow
- **CI (`.github/workflows/ci.yml`)**: Triggered on every push and Pull Request:
  1. Builds and runs tests with Maven (`./mvnw -B clean verify`) on Java 21 (Temurin) with **JaCoCo** coverage reporting.
  2. Runs **SonarCloud** analysis with a blocking Quality Gate (`-Dsonar.qualitygate.wait=true`) on `dev`/`main` pushes and PRs targeting them.
  3. Automatically imports JUnit XML test execution results into **Xray** (project key `TG`).
  4. Uploads Surefire and JaCoCo reports as workflow artifacts.
- **CD**: Pushes to `main` and `dev` automatically deploy the stack via Docker Compose on a self-hosted runner. A merge to protected `main` creates a push to `main`, which triggers its production deployment after CI succeeds.
- **Deployment environments**: `main` uses Compose project `tahelaev` and retains the production ports (`80` frontend, `8080` backend, `3000` Grafana). `dev` uses the isolated `tahelaev-dev` project (`8081` frontend, `18080` backend, `13000` Grafana). PostgreSQL (`5432` for `main`, `15432` for `dev`) and Prometheus (`9090` for `main`, `19090` for `dev`) are published only on the VM loopback interface. Grafana is also reverse-proxied through Nginx at `/grafana/` (`http://deti-tqs-18/grafana/` for `main`, `http://deti-tqs-18:8081/grafana/` for `dev`). Compose project isolation gives each environment its own network and database volume; the frontend reaches its backend and Grafana over that environment's private Compose network. The dev UI is available at `http://<vm-host>:8081` if that port is allowed through the VM/network firewall.
- **Git & Jira Policy**: All contributions follow [`docs/git_and_jira_integration_policy.md`](docs/git_and_jira_integration_policy.md) (one feature branch per story, commit subjects prefixed with `TG-<num>`, mandatory human review, and checklist in [`docs/prTemplate.txt`](docs/prTemplate.txt)).

---

## 5. How to Run Locally

### 5.1 Full Stack with Docker Compose
The fastest way to run the entire stack (**Frontend**, **Backend**, **PostgreSQL** with seed data, the **Mosquitto** broker and the **fleet simulator**, plus **Prometheus** and **Grafana** with a pre-provisioned observability dashboard):

```bash
docker compose up --build
```

- **Frontend (Web UI):** `http://localhost`
- **Backend (REST API):** `http://localhost:8080`
- **Swagger UI (OpenAPI):** `http://localhost/swagger-ui/index.html` (or `http://localhost:8080/swagger-ui/index.html`; raw spec at `/v3/api-docs` and `/v3/api-docs.yaml`)
- **Grafana (Observability Dashboard):** `http://localhost/grafana/` (or `http://localhost:3000/grafana/`, opens directly on the *TäheLaev Observability Overview* dashboard in anonymous viewer mode)
- **Actuator Health & Metrics:** `http://localhost/actuator/health` · `http://localhost:8080/actuator/prometheus`
- **Prometheus (local loopback):** `http://localhost:9090`
- **PostgreSQL:** `localhost:5432` (`tahelaev_db`)
- **MQTT broker and simulator:** internal to the Compose network (no host port). To watch the traffic:
  `docker compose exec broker mosquitto_sub -t 'fleet/#' -v`

> **Demo accounts** (seeded by [`docker/init.sql`](docker/init.sql), all using the password `password`):
> - **Platform Admin:** `plataformmanager@email.com`
> - **System Admin (Aveiro):** `sysadmin@email.com`
> - **System Admin (Coimbra):** `sysadmin2@email.com`
> - **End Users:** `enduser1@email.com` to `enduser5@email.com`

### 5.2 Development Mode

1. **Start PostgreSQL:**
   ```bash
   docker compose up -d postgres
   ```
2. **Start the Backend (Spring Boot):** the broker is not published on the host, so either turn MQTT off
   (robots then only move through `/api/simulation`) or point `MQTT_BROKER_HOST`/`MQTT_BROKER_PORT` at a broker you run.
   ```bash
   cd Backend/tahelaev
   MQTT_ENABLED=false ./mvnw spring-boot:run
   ```
3. **Start the Frontend (React + Vite):**
   ```bash
   cd Frontend
   npm install
   npm run dev
   ```
   The UI runs at `http://localhost:5173` (automatically proxying `/api` to `http://localhost:8080`).

### 5.3 Running Tests and Coverage Reports

```bash
cd Backend/tahelaev
./mvnw clean verify
```

Backend tests use H2 and need no broker (`mqtt.enabled=false` in `src/test/resources/application.properties`).

Simulator tests (also run in CI):

```bash
cd Simulator
pip install -r requirements.txt pytest
python -m pytest test_simulator.py
```

Generated reports:
- **Test reports (Surefire):** `Backend/tahelaev/target/surefire-reports/`
- **Coverage report (JaCoCo HTML):** `Backend/tahelaev/target/site/jacoco/index.html`
