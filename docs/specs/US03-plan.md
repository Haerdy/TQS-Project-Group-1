# Implementation and Test Plan — US-03 (Jira: TG-10)

Plan written before implementation. The “Current state” section reflects `dev` at that time, not the current state.

## 1. Overview

- **User Story:** `US03 — Fleet management` (repo: `docs/User Stories .docx`)
- **Jira:** `TG-10` — Epic `TG-1 Fleet management`, priority Must *(Jira key follows the `TG-8`–`TG-19` story sequence; confirm in Jira before tagging Xray)*
- **Branch:** `feat/TG-10-fleet-management` (initial implementation merged into `dev` from branch `US3`)
- **Persona:** System Admin | **Priority:** Must
- **Story:** As a System Admin, I want to add, edit, find and remove the robots in my hospital's fleet, so that the platform knows which robots it can dispatch and what each one can carry.

### Acceptance criteria

| # | Scenario | Tags | Expected behaviour |
|---|----------|------|--------------------|
| 1 | Register a new robot | `@US03` | System Admin of `"Hospital Alfa"` registers name `"R-01"`, model `"MedBot M2"`, type `"Refrigerated"`, payload capacity `10 kg` → appears in the fleet list with lifecycle state `Registered`, operational status `Offline`, and battery level `100 %`. |
| 2 | Validate payload capacity | `@US03` | `-1` → rejected with `"Payload capacity must be greater than 0"`; `0` → rejected with `"Payload capacity must be greater than 0"`; `0.1` → created. |
| 3 | Robot names are unique inside a hospital only | `@US03 @BR10` | `"Hospital Alfa"` has `"R-01"`; `"Hospital Beta"` registers `"R-01"` → created for `"Hospital Beta"`; registering a second `"R-01"` in `"Hospital Alfa"` is rejected. |
| 4 | Operational status cannot be edited by hand | `@US03` | Robot `"R-01"` is `Idle`; update setting operational status to `Charging` → rejected with status `400`, and `"R-01"` stays `Idle`. |
| 5 | Filter and search the fleet | `@US03` | Fleet has `"R-01"` (`Refrigerated`, `Idle`), `"R-02"` (`Base`, `Charging`) and `"R-03"` (`Base`, `Idle`); filtering by type `"Base"` and status `"Idle"` → list shows only `"R-03"` (also supports text search by name/model). |
| 6 | Only never-activated robots can be deleted | `@US03` | `"R-04"` (`Registered`) deleted → removed from fleet list; deleting `"R-01"` (`Active`) → rejected with `"Retire this robot instead"`. |

### Business rules
- **BR10:** every request is limited to the caller's hospital and role (another hospital's robot/fleet → `404`; wrong role such as `END_USER` or `PLATFORM_ADMIN` on writes → `403`).
- **Operational status immutability:** operational status (`IDLE`, `EN_ROUTE`, `CHARGING`, `PAUSED`, `OFFLINE`) is read-only for clients and set only by the system/simulator; manual edit attempts return `400`.
- **Deletion guard:** only robots in `REGISTERED` lifecycle (never activated) can be deleted; any other lifecycle returns `409 Conflict` with `"Retire this robot instead"` (linking with BR6 / US04).

### Constraints from the Product Specs Report / Epics
- **k6 Pipeline SLO3 (`performance/k6-pipeline/slo3-robot-list.js`, run automatically in CI after `dev` deploy):** `GET /api/robots/fleet/{fleetId}` p95 < 500 ms and check success rate > 99 % (10 VUs × 5 iterations after warm-up). Avoid N+1 queries on fleet listing.
- **Persona (`docs/Personas.pdf`):** System Admin performs full CRUD on hospital robots (name, model, payload capacity, type, battery level, lifecycle state transitions).
- **Epic 1 in scope:** CRUD for robots (name, model, payload capacity, type base/standard or refrigerated, lifecycle state, read-only operational status, battery level), fleet list with filter and search, robot detail page, tenant scoping (each robot belongs to one hospital).
- **Epic 1 out of scope:** real hardware integration, firmware or OTA updates, maintenance scheduling and work orders, robot rental contracts and provisioning between the platform operator and hospitals.

---

## 2. Current state (on `dev`) and gaps

**Already implemented:**
- **Domain & Persistence:** `Robot` (`InheritanceType.JOINED`), `Standard`, `Refrigerated`, `RobotLifecycle`, `RobotStatus`, `RobotRepository` (`findByFleetId`, `findByIdAndFleetId`, `existsByFleetIdAndNameIgnoreCase`, `existsByFleetIdAndNameIgnoreCaseAndIdNot`), `StandardRobotRepository`, `RefrigeratedRobotRepository`, tables in `docker/init.sql`.
- **API & Service:** `RobotController` (`POST /api/robots`, `GET /api/robots/fleet/{fleetId}`, `GET /api/robots/fleet/{fleetId}/{robotId}`, `PUT /api/robots/fleet/{fleetId}/{robotId}`, `DELETE /api/robots/fleet/{fleetId}/{robotId}`), `RobotService` (registration with `BASE`/`STANDARD`/`REFRIGERATED` normalization, payload validation, case-insensitive per-fleet name uniqueness, manual status edit rejection with 400, filter + search, `REGISTERED`-only deletion with 409 `"Retire this robot instead"`, fleet robot count updates).
- **Frontend:** `Frontend/src/pages/Fleet.jsx` + `Frontend/src/api.js` support listing robots, filtering by type/status/lifecycle, registering a robot (`name`, `robotType`, `maxWeight`), and deleting `REGISTERED` robots (with `readOnly` mode for Platform Admin support).
- **Tests & Performance:** `RobotServiceTest`, `RobotControllerTest`, Cucumber `us03_fleet_management.feature` + `FleetManagementSteps`, Playwright E2E `E2E/src/test/resources/features/us03_us04_fleet.feature`, and k6 `performance/k6-pipeline/slo3-robot-list.js`.

**Gaps and compliance findings (verified against the specification):**
1. **BR10 tenant isolation bypass on `POST /api/robots`:** `SessionAuthInterceptor.sameTenant` only checks paths containing `/fleet/{fleetId}` or `/api/robots/{id}`, so `POST /api/robots` passes without tenant validation; `RobotController.registerRobot` does not read `@RequestAttribute(AuthenticatedUser.SESSION_ATTRIBUTE)` to enforce or override `request.fleetId` with the authenticated System Admin's fleet (unlike `ParcelController.createParcel`). A System Admin of Hospital Alfa could supply Hospital Beta's `fleetId` in the JSON body.
2. **Duplicate robot name HTTP status mismatch (400 vs 409) & DB constraint:** `RobotService.registerRobot` and `applyNameUpdate` throw `BusinessRuleViolationException` (HTTP `400`), whereas `RobotController` Swagger `@ApiResponse` documents `409 Conflict` (matching `AGENTS.md`: `ConflictException` → `409`). Additionally, `docker/init.sql` has no unique index on `robots (fleet_id, LOWER(name))` to guarantee uniqueness under concurrent inserts.
3. **`GET /api/robots/fleet/{fleetId}` does not verify fleet existence:** `RobotService.getFleetRobots` queries `findByFleetId` directly and returns `200 []` for an unknown `fleetId` instead of `404` (contrary to the controller's OpenAPI spec).
4. **Inconsistent `TenantAccessGuard` wiring in `RobotController`:** `RobotController` instantiates `new TenantAccessGuard()` directly instead of constructor injection and omits guard checks on `POST /api/robots`, `PUT`, and `DELETE` (relying solely on `SessionAuthInterceptor`, which is disabled in tests).
5. **Frontend UI gaps in `Fleet.jsx`:**
   - `RobotForm` omits the **`model`** input field (required by Scenario 1: `model "MedBot M2"`).
   - There is **no search input** in the fleet toolbar (even though backend `GET /api/robots/fleet/{fleetId}?search=...` supports name/model search).
   - There is **no edit robot UI** (`PUT /api/robots/fleet/{fleetId}/{robotId}` is not exposed in `api.js` or `Fleet.jsx`) and **no robot detail view** (Epic 1 scope).
6. **Missing Xray traceability & repository slice tests:** `RobotServiceTest` and `RobotControllerTest` have no `@Requirement("TG-10")` annotations, `us03_fleet_management.feature` has no `@TG-10` tag, and there is no dedicated `@DataJpaTest` for `RobotRepository`.

> ⚠️ **HTTP status for duplicate names:** Confirm whether the team wants `409 Conflict` (`ConflictException`, matching Swagger & `AGENTS.md`) or `400 Bad Request` (currently asserted in `FleetManagementSteps.java` line 133) before changing `RobotService`.

---

## 3. Implementation steps (each step = one `TG-10 ...` commit)

### Step 1 — Domain, repository and schema `[Done on dev; DB index remaining]`
- `Robot` (`JOINED` inheritance) with `Standard` and `Refrigerated` subclasses, `RobotLifecycle` (`REGISTERED`, `ACTIVE`, `OUT_OF_SERVICE`, `RETIRED`), `RobotStatus` (`IDLE`, `EN_ROUTE`, `CHARGING`, `PAUSED`, `OFFLINE`).
- `RobotRepository`: `findByFleetId`, `findByIdAndFleetId`, `existsByFleetIdAndNameIgnoreCase`, `existsByFleetIdAndNameIgnoreCaseAndIdNot`.
- **Remaining:** Add a case-insensitive unique index `(fleet_id, LOWER(name))` on `robots` in `docker/init.sql` (only if DB schema updates are approved).

### Step 2 — Robot registration and validation (`POST /api/robots`) `[Done on dev; BR10 & conflict fix remaining]`
- `RobotCreateRequestDto`: `@NotBlank` name, `@NotNull` fleetId, `@NotBlank` robotType (`BASE`/`STANDARD`/`REFRIGERATED`), `@NotNull @Positive` `maxWeight` with `"Payload capacity must be greater than 0"`.
- `RobotService.registerRobot` (`@Transactional`): validate payload > 0, optional speed/cargo > 0, temperature bounds (`minTempC <= targetTempC <= maxTempC`), load `Fleet` (404), enforce case-insensitive name uniqueness within `fleetId`, initialize `lifecycle = REGISTERED`, `status = OFFLINE`, `battery = 100.0f`, `mileageKm = 0.0f`, `curWeight = 0.0f`, save and update fleet counts. Returns `201 Created`.
- **Fix (BR10):** In `RobotController.registerRobot`, read `AuthenticatedUser` from `@RequestAttribute(AuthenticatedUser.SESSION_ATTRIBUTE, required = false)`; for `SYSTEM_ADMIN`, reject mismatched `request.fleetId` with `ResourceNotFoundException` (`404`) or bind `request.setFleetId(user.fleetId())` (matching `ParcelController.createParcel`).
- **Fix (optional, align with Swagger):** Throw `ConflictException` (`409`) on duplicate robot name and align `FleetManagementSteps` / `RobotServiceTest`.

### Step 3 — Update robot specifications & read-only status guard (`PUT /api/robots/fleet/{fleetId}/{robotId}`) `[Done on dev]`
- Load robot via `findByIdAndFleetId(robotId, fleetId)` → `404` if missing or in another hospital (BR10).
- If `request.getStatus() != null` → throw `BusinessRuleViolationException("Operational status cannot be edited manually")` (`400`) without saving.
- Validate and apply `name` (per-hospital uniqueness excluding self), `model`, positive `maxWeight`/`maxSpeedKm`/`cargoSpaceLiters`, and refrigerated temperature bounds.

### Step 4 — Fleet listing, filtering, search and detail (`GET /api/robots/fleet/{fleetId}[/{robotId}]`) `[Done on dev; 404 check remaining]`
- `getFleetRobots(fleetId, type, status, lifecycle, search)`: filter by type (`BASE`/`STANDARD` vs `REFRIGERATED`), operational `status`, `lifecycle`, and case-insensitive substring match on `name` or `model`.
- `getRobotById(robotId, fleetId)`: tenant-scoped lookup (`404` if another hospital).
- **Fix:** Check `fleetRepository.existsById(fleetId)` in `getFleetRobots` and throw `ResourceNotFoundException` (`404`) when the fleet does not exist; inject `TenantAccessGuard` via constructor.

### Step 5 — Delete never-activated robots (`DELETE /api/robots/fleet/{fleetId}/{robotId}`) `[Done on dev]`
- Tenant-scoped lookup via `findByIdAndFleetId` → `404`.
- If `robot.getLifecycle() != RobotLifecycle.REGISTERED` → throw `ConflictException("Retire this robot instead")` (`409`).
- Delete robot, flush, update fleet robot counts, return `204 No Content`.

### Step 6 — Frontend fleet management UI (`Frontend/src/pages/Fleet.jsx`, `api.js`) `[Partial on dev]`
- Already present: fleet list table, type/status/lifecycle dropdown filters, register form (`name`, `robotType`, `maxWeight`), delete button for `REGISTERED` robots.
- **Remaining:**
  - Add `model` field to `RobotForm` (Scenario 1).
  - Add a text search input wired to `GET /api/robots/fleet/{fleetId}?search=...` (Scenario 5 / Epic 1).
  - Add `updateRobot` in `api.js` and an inline edit modal/drawer + robot detail view in `Fleet.jsx` (Epic 1 CRUD).

---

## 4. Tests (every test method annotated with `@Requirement("TG-10")`)

### 4.1 Unit — `RobotServiceTest` (JUnit 5 + Mockito) `[Exists; add @Requirement("TG-10")]`
- `registerRobot_refrigerated_setsRegisteredOfflineAndFullBattery` (Scenario 1: `REGISTERED`, `OFFLINE`, `100 %`, temp defaults).
- `registerRobot_baseTypeAlias_createsStandardRobot` (`0.1 kg` boundary accepted, `BASE` alias).
- `@ParameterizedTest` payload capacity boundary: `-1.0f` and `0.0f` rejected with `"Payload capacity must be greater than 0"` (Scenario 2).
- `registerRobot_duplicateNameInSameHospital_isRejectedButAllowedInAnotherHospital` (Scenario 3 / BR10).
- `updateRobot_attemptToEditOperationalStatus_isRejectedAndStatusUnchanged` (Scenario 4).
- `updateRobot_validEditableFields_updatesRobot` and refrigerated temp bounds updates.
- `getFleetRobots_filtersByBaseTypeStatusAndSearch` (Scenario 5: `Base` + `IDLE` → only `"R-03"`, plus model search).
- `deleteRobot_registeredRobotIsDeleted_activeRobotIsRejected` (Scenario 6: `"Retire this robot instead"`).
- Cross-hospital `getRobotById`, `updateRobot`, `deleteRobot` → `ResourceNotFoundException` (BR10).

### 4.2 Controller — `RobotControllerTest` (`@WebMvcTest`) `[Exists; add @Requirement("TG-10")]`
- `POST /api/robots` → `201 Created`; `maxWeight = 0` → `400` with `"Payload capacity must be greater than 0"` (**add** explicit `-1` case in controller slice to match `RobotServiceTest`).
- `PUT /api/robots/fleet/{fleetId}/{robotId}` with `{"status": "CHARGING"}` → `400`.
- `GET /api/robots/fleet/{fleetId}` passes `type`, `status`, `lifecycle`, `search` params.
- `GET /api/robots/fleet/{fleetId}/{robotId}` other hospital → `404`.
- `DELETE /api/robots/fleet/{fleetId}/{robotId}`: `REGISTERED` → `204`; `ACTIVE` → `409` `"Retire this robot instead"`.
- **Add (`AuthSmokeIntegrationTest` or new `RobotAuthIntegrationTest` with `app.auth.enabled=true`):** verify System Admin of Hospital Alfa posting to `POST /api/robots` with Hospital Beta's `fleetId` is rejected with `404` (BR10) and `END_USER` / `PLATFORM_ADMIN` receive `403`.

### 4.3 Repository — `RobotRepositoryTest` (`@DataJpaTest`, H2) `[Missing — add]`
- Persist `Standard` and `Refrigerated` robots (joined-table inheritance).
- Verify `existsByFleetIdAndNameIgnoreCase` allows same name across two fleets and blocks case-insensitive duplicates in the same fleet.
- Verify `findByIdAndFleetId` enforces fleet scoping.

### 4.4 Acceptance — Cucumber `features/us03_fleet_management.feature` `[Exists; add @TG-10]`
- Covers all 6 acceptance criteria scenarios + cross-hospital 404 scenario, tagged `@US03 @BR10` (`FleetManagementSteps.java`).

### 4.5 E2E & Performance `[Exists]`
- Playwright E2E: `E2E/src/test/resources/features/us03_us04_fleet.feature` (register without `model`, activate, delete, tenant isolation; extend with filter/search and edit once added to `Fleet.jsx`).
- k6 SLO3: `performance/k6-pipeline/slo3-robot-list.js` (`GET /api/robots/fleet/{fleetId}`, p95 < 500 ms, check rate > 99 %).

---

## 5. Planned commits

*(Steps 1–5 core logic and tests are already on `dev`; the commits below cover the verified compliance gaps and traceability)*
1. `TG-10 fix: enforce session tenant isolation on POST /api/robots (BR10)`
2. `TG-10 fix: validate fleet existence on list and inject TenantAccessGuard`
3. `TG-10 fix: align duplicate robot name status and add DB unique index` *(after confirming 409 vs 400 with the team)*
4. `TG-10 feat: add model field, search input and edit view to Fleet UI`
5. `TG-10 test: add Xray tags, RobotRepositoryTest and BR10 auth tests`
6. `./mvnw -B clean verify` green and JaCoCo ≥ 80 %.
