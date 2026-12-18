# Implementation and Test Plan — US-11 (Jira: TG-18)

Plan written before implementation. The “Current state” section reflects `dev` at that time, not the current state.

## 1. Overview

- **User Story:** `US11 — Watch the fleet live and act on alerts` (repo: `docs/User Stories .docx`)
- **Jira:** `TG-18` — Epic `TG-5 Live fleet dashboard`, priority Must *(Jira key follows the `TG-8`–`TG-19` story sequence; confirm in Jira before tagging Xray)*
- **Branch:** `feat/TG-18-live-fleet-dashboard` (initial implementation merged into `dev` from branch `US11`)
- **Persona:** System Admin *(field left blank in `User Stories .docx` header, story text specifies System Admin)* | **Priority:** Must
- **Story:** As a System Admin, I want a live map of my fleet with alerts and pause, resume and recall controls, so that I can spot problems and act before a delivery runs late or medication is spoiled.

### Acceptance criteria

| # | Scenario | Tags | Expected behaviour |
|---|----------|------|--------------------|
| 1 | The map shows live positions and statuses | `@US11` | Robot `"R-01"` is `En route` on order `"O-100"` → shown on the fleet dashboard map with status `En route` and order `"O-100"`, and its marker moves within `3 seconds` of each new position. |
| 2 | Summary and active-orders panels | `@US11` | Fleet has `2` `En route`, `1` `Idle`, `1` `Charging`, `1` `Offline` (`0` `Paused`) → summary panel shows all five counts; active-orders panel lists every `Assigned` and `In transit` order with its robot and ETA. |
| 3 | Low-battery alert | `@US11 @BR8` | Robot `"R-01"` reports `20 %` → no low-battery alert; `19 %` → alert `"Low battery: R-01 (19 %)"` is shown. |
| 4 | Delayed-delivery alert | `@US11 @BR13` | Order `"O-100"` has ETA `10:30` and is not delivered → at `10:40` (`+10 min`) no delay alert; at `10:41` (`+11 min`) alert `"Delivery O-100 delayed"` is shown. |
| 5 | Temperature alert for a refrigerated delivery | `@US11 @BR9` | Refrigerated robot `"R-03"` reports `8.1 °C` while carrying order `"O-102"` → alert `"Temperature out of range: R-03 (8.1 °C)"` is shown (`2.0–8.0 °C` inclusive safe; `1.9 °C` and `8.1 °C` out of range). |
| 6 | Pause and resume a robot | `@US11` | Pausing `En route` robot `"R-01"` → stops moving and shows status `Paused`; resuming → returns to `En route`, continues route, and ETA is recalculated. |
| 7 | Recall a robot to base | `@US11 @BR12` | Recalling `"R-01"` (with confirmation) → `"R-01"` heads back to base; if carrying `Assigned` order `"O-100"` → goes back to queue (preserving priority & creation time); if `In transit` → becomes `Failed` with reason `"Recalled by System Admin"`. |
| 8 | Acknowledge an alert | `@US11` | Acknowledging `"Low battery: R-01 (19 %)"` → moves to alert history with the System Admin's identity and acknowledgment timestamp. |

### Business rules
- **BR8:** low-battery alert threshold `20 %` (`20 %` no alert, `19 %` alert; idle robot below `20 %` goes to charge).
- **BR9:** refrigerated compartment safe range `2.0–8.0 °C` inclusive (`1.9 °C` and `8.1 °C` out of range → alert; `2.0 °C` and `8.0 °C` in range → no alert).
- **BR10:** dashboard, controls, and alerts are strictly tenant-scoped (`404` for another hospital's fleet/robot/alert; `403` for `END_USER`, and `403` for `PLATFORM_ADMIN` on write actions like pause/resume/recall/acknowledge).
- **BR12:** when a robot is recalled (or fails), an `Assigned` order is requeued with its original priority and creation time, and an `In transit` order is marked `Failed` (reason `"Recalled by System Admin"` for recalls).
- **BR13:** delayed-delivery alert tolerance `10 min` after ETA (`+10 min` no alert; `+11 min` alert `"Delivery <trackingCode> delayed"`).

### Constraints from the Product Specs Report / Epics
- **Live map update latency:** marker updates within **3 seconds** of each new position → push-based SSE stream (`GET /api/fleets/{fleetId}/dashboard/stream`), with `spring.jpa.open-in-view=false` so open SSE streams never hold JDBC connections (verified by `SseConnectionPoolIntegrationTest`).
- **k6 Pipeline SLO5 (`performance/k6-pipeline/slo5-fleet-alerts.js`, run automatically in CI after `dev` deploy):** `GET /api/alerts/fleet/{fleetId}?unacknowledgedOnly=true` p95 < 500 ms and check success rate > 99 %.
- **Persona (`docs/Personas.pdf`):** System Admin monitors live fleet & telemetry on a map/floor-plan dashboard, responds to alerts (low battery, robot failure, delayed delivery, no robots available, temperature), and controls robots (pause, resume, recall).
- **Epic 5 in scope:** floor-plan or map view with live robot positions/statuses/active deliveries, fleet summary panel, active-orders panel, basic alerts (low battery, robot failure, delayed delivery, temperature out of range, no robots available), operational controls (pause, resume, recall).
- **Epic 5 out of scope:** historical playback, video/camera feeds or remote teleoperation, custom alert rules, mobile-native app, floor-plan editor.

---

## 2. Current state (on `dev`) and gaps

**Already implemented:**
- **Backend Dashboard & SSE:** `FleetDashboardController` (`GET /api/fleets/{fleetId}/dashboard`, `/summary`, `/active-orders`, `/stream`), `FleetDashboardService`, `FleetLiveUpdatePublisher` (`ConcurrentHashMap` of `SseEmitter` per fleet, pushes `"dashboard-snapshot"`, `"robot-telemetry"`, `"robot-paused"`, `"robot-resumed"`, `"robot-recalled"`, `"alert-raised"`, `"alert-updated"`, `"alert-acknowledged"`), `Frontend/nginx.conf` (SSE-ready with `proxy_buffering off`), DTOs (`FleetDashboardDto`, `FleetSummaryDto`, `ActiveOrderDto`).
- **Backend Alerts:** `AlertController` (`GET /api/alerts/fleet/{fleetId}`, `GET /api/alerts/fleet/{fleetId}/history`, `GET /api/alerts/{id}`, `POST /api/alerts/{id}/acknowledge`, `POST /api/alerts/fleet/{fleetId}/check-delays`), `AlertService` (using injected `Clock`, BR13 `+10 min` check with deduplication, acknowledgment with `acknowledgedBy` + `ackTime` + `409` on double-ack), `Alert` entity & `AlertRepository`.
- **Backend Robot Controls:** `RobotController` + `RobotService.pauseRobot` / `resumeRobot` (freezes location/mileage while `PAUSED`, shifts `parcel.eta` by pause duration or estimates from `distanceKm / maxSpeedKm` on resume), `RobotController.recallRobot` + `DispatchService.recallRobotWithDetails` (requires `confirmed: true`, sets `returningToBase = true`, applies BR12 requeue/fail).
- **Frontend (partial):** `Fleet.jsx` shows 5 status summary counters + robot table + Pause/Resume buttons; `Alerts.jsx` shows Open/History toggle + Acknowledge button.
- **Tests & Performance:** `FleetDashboardServiceTest`, `FleetLiveUpdatePublisherTest`, `AlertServiceTest`, `AlertControllerTest`, `RobotServiceTest` (US11 pause/resume/returningToBase), `DispatchServiceTest` (US11 recall/BR12/BR10), `Us11LiveFleetIntegrationTest` (with `MutableClock`), `SseConnectionPoolIntegrationTest`, Cucumber `us11_live_fleet.feature` + `LiveFleetSteps`, Playwright E2E `E2E/src/test/resources/features/us11_live_fleet.feature`, and k6 `performance/k6-pipeline/slo5-fleet-alerts.js`.

**Gaps and compliance findings (verified against the specification):**
1. **BUG — `Parcel.eta` is never calculated on dispatch or seeded:** Neither `ParcelService.createParcel`, `DispatchService.tryDispatch`/`assignParcelToRobot`, nor `docker/init.sql` ever sets `parcel.eta` (`setEta` is only called in `RobotService.resumeRobot`!). In real execution, active orders in the dashboard have `eta: null` (violating Scenario 2) and `AlertService.isDelayed` always returns `false`, so **BR13 delayed-delivery alerts never fire for real dispatched orders** unless the robot was paused and resumed!
2. **BUG — Recalling a robot raises a false `ROBOT_FAILURE` alert:** `DispatchService.recallRobot(robotId, reason)` (line 158) delegates directly to `handleRobotMalfunction(robotId, reason)`, which unconditionally creates an `AlertType.ROBOT_FAILURE` (`"Robot failure: R-01"`). A System Admin recall is an intentional operational control, not a hardware failure. Furthermore, the simulator never navigates `returningToBase = true` robots back to base (see `US05-plan.md`).
3. **BUG — `AlertService.evaluateLowBattery` & `evaluateTemperature` are dead code in production:** `RobotService.applyBatteryTelemetry` / `applyTemperatureTelemetry` and `SimulationService` call `alertService.createAlert(...)` directly instead of `evaluateLowBattery(robot)` / `evaluateTemperature(robot)`. Consequently, low-battery and temperature alerts are **duplicated on every telemetry update/tick** and omit the `parcel` reference (Scenario 5 links to `"O-102"`). Likewise, `DispatchService.tryDispatch` saves `NO_ROBOTS_AVAILABLE` via `alertRepository.save(...)` directly, bypassing SSE broadcast.
4. **BUG — Simulation ticks do not push SSE dashboard events:** `SimulationService.tick()` never invokes `FleetLiveUpdatePublisher.publishEvent(...)`, so simulated movement does not reach `/api/fleets/{fleetId}/dashboard/stream` (only manual `POST /api/robots/{id}/telemetry` calls do). Also, delayed deliveries are only checked lazily on HTTP calls, not on a background `@Scheduled` job pushing SSE alerts.
5. **CRITICAL Frontend UI gaps (`Fleet.jsx`, `Alerts.jsx`, `api.js`):**
   - **No live map / floor-plan view** displaying robot markers, statuses, and active orders (Scenario 1 & Epic 5 core requirement).
   - **No SSE subscription** on the Fleet/Alerts views (`/api/fleets/{fleetId}/dashboard` and `/stream` are not even in `Frontend/src/api.js`!), so positions, statuses, and alerts do not update live without reloading.
   - **No active-orders panel** with robot and ETA on the Fleet dashboard (Scenario 2).
   - **No Recall button + confirmation dialog** in `Fleet.jsx` (Scenario 7).
   - In `Alerts.jsx`: clicking **History** (`openOnly = false`) fetches `GET /api/alerts/fleet/{fleetId}` (returning **both open and acknowledged** alerts) instead of `GET /api/alerts/fleet/{fleetId}/history`, and the row does **not display `acknowledgedByName`** (Scenario 8: *"with my user and the time"*).
6. **BR10 security gaps on `/api/alerts/{id}` and `/acknowledge`:**
   - `SessionAuthInterceptor.sameTenant` does not inspect `/api/alerts/{id}`, so a System Admin of Hospital Alfa with a valid session (and no manual `X-Fleet-Id` header) can call `GET /api/alerts/{hospitalBetaAlertId}` and read another hospital's alert.
   - `AlertController.acknowledgeAlert` trusts `request.getSystemAdminId()` from the JSON body instead of overriding it with `AuthenticatedUser.id()` from the session (a caller supplying Hospital Beta's admin UUID could acknowledge Hospital Beta's alert).
   - `SessionAuthInterceptor.allowed` blocks `PLATFORM_ADMIN` from `GET /api/alerts/**` (`403`), even though `GET /api/fleets/{fleetId}/dashboard` returns `activeAlerts` to `PLATFORM_ADMIN` in read-only support mode.
   - `AlertController` instantiates `new TenantAccessGuard()` directly (instead of Spring injection) and calls `checkReadAccess` on `POST /api/alerts/fleet/{fleetId}/check-delays` (a mutating endpoint that persists delay alerts).
7. **Swagger vs service status-code mismatches:** `RobotController` documents `409 Conflict` for invalid states on `pause`, `resume`, and `recall`, whereas `pauseRobot`/`resumeRobot` silently return `200 OK` no-ops and `recallRobotWithDetails` throws `BusinessRuleViolationException` (`400`). Also, `FleetDashboardController.getActiveOrders` OpenAPI description mentions "waiting" orders while the implementation properly returns only `ASSIGNED` and `IN_TRANSIT` (matching Scenario 2).
8. **Missing Xray `@Requirement("TG-18")` annotations and controller slice tests:** None of the US11 tests carry `@Requirement("TG-18")` (`SseConnectionPoolIntegrationTest` tags the fleet dashboard SSE test with `TG-15`), and there is no `FleetDashboardControllerTest` slice test.

---

## 3. Implementation steps (each step = one `TG-18 ...` commit)

### Step 1 — Dashboard aggregation and SSE publisher `[Done on dev; ETA & simulator SSE fixes remaining]`
- `FleetDashboardService`: `getFleetDashboard(fleetId)`, `getFleetSummary(fleetId)` (all 5 status counts + total), `getActiveOrders(fleetId)` (`ASSIGNED` and `IN_TRANSIT` ordered by urgent desc, createdAt asc, with robot, ETA, delayed flag), `subscribeToLiveUpdates(fleetId)`.
- `FleetLiveUpdatePublisher`: thread-safe `ConcurrentHashMap<UUID, CopyOnWriteArrayList<SseEmitter>>`, sends initial `"dashboard-snapshot"`, removes emitters on completion/timeout/error, with `spring.jpa.open-in-view=false`.
- **Fix (ETA on dispatch):** Inject `Clock` into `DispatchService`, compute and persist `parcel.setEta(now + distanceKm / robot.maxSpeedKm)` in `DispatchService.tryDispatch` and `assignParcelToRobot`, and add initial ETAs to seeded active parcels in `docker/init.sql`.
- **Fix (SSE coverage):** Publish `"robot-telemetry"` from `SimulationService.tick()` and route `NO_ROBOTS_AVAILABLE` alert creation in `DispatchService` through `alertService.createParcelAlert(...)`.

### Step 2 — Alert evaluation, delay checking & acknowledgment (`AlertService`, `AlertController`) `[Done on dev; wiring & BR10 fixes remaining]`
- `evaluateLowBattery(robot)` (BR8: `< 20 %`, exact `"Low battery: <name> (<n> %)"`, updates existing unacknowledged alert).
- `evaluateTemperature(robot)` (BR9: outside `2.0–8.0 °C`, exact `"Temperature out of range: <name> (<t> °C)"` with `Locale.US`, links `currentParcel`, deduplicates).
- `checkDelayedDeliveries(fleetId)` (BR13: `now.isAfter(eta.plusMinutes(10))`, exact `"Delivery <trackingCode> delayed"`, deduplicates per parcel).
- `acknowledgeAlert(alertId, systemAdminId)`: sets `acknowledged = true`, `acknowledgedBy`, `ackTime = LocalDateTime.now(clock)`, `409` if already acknowledged, broadcasts `"alert-acknowledged"`.
- **Fix:** Wire `RobotService` and `SimulationService` to call `alertService.evaluateLowBattery(robot)` and `alertService.evaluateTemperature(robot)`; add optional `@Scheduled` delay scanner so delayed-delivery alerts push over SSE automatically.
- **Fix (BR10):** Enforce tenant check for `/api/alerts/{id}` in `SessionAuthInterceptor.sameTenant`, and bind `systemAdminId` from `AuthenticatedUser` session attribute in `AlertController.acknowledgeAlert` (also inject `TenantAccessGuard` via constructor).

### Step 3 — Operational controls: Pause, Resume, and Recall `[Done on dev; recall alert & state-code fixes remaining]`
- `POST /api/robots/fleet/{fleetId}/{robotId}/pause`: `EN_ROUTE` → `PAUSED`, sets `pausedAt`, freezes movement on telemetry/simulation ticks, publishes `"robot-paused"`.
- `POST /api/robots/fleet/{fleetId}/{robotId}/resume`: `PAUSED` → `EN_ROUTE`, shifts `parcel.eta` by pause duration (or estimates if null), clears `pausedAt`, publishes `"robot-resumed"`.
- `POST /api/robots/fleet/{fleetId}/{robotId}/recall`: requires `confirmed = true` (`400` if false/null), hospital-scoped (`404`), transitions `ACTIVE` (`EN_ROUTE`/`PAUSED`) robot to `returningToBase = true`, `status = EN_ROUTE`, requeues `ASSIGNED` parcel or fails `IN_TRANSIT` parcel with `"Recalled by System Admin"` (BR12), publishes `"robot-recalled"`.
- **Fix (no false failure alert on recall):** Extract shared BR12 order detachment/requeue/fail helper in `DispatchService` so `recallRobot` does **not** raise `AlertType.ROBOT_FAILURE`.
- **Fix (OpenAPI alignment):** Align `409` vs `400`/`200` responses on `pause`, `resume`, and `recall` between `RobotController` Swagger annotations and `RobotService`/`DispatchService`.

### Step 4 — Live Fleet Dashboard & Alerts UI (`Frontend/src/`) `[Partial on dev — remaining]`
- Add dashboard, SSE stream, alert history, and recall endpoints to `Frontend/src/api.js`.
- Upgrade `Frontend/src/pages/Fleet.jsx` (or add a Live Dashboard view) with:
  - Interactive map/floor-plan displaying robot markers with live positions, statuses, and assigned order codes updated via `/api/fleets/{fleetId}/dashboard/stream` SSE (< 3 s).
  - Active-orders panel showing `ASSIGNED` / `IN_TRANSIT` orders with assigned robot, ETA, and delayed indicator.
  - **Recall** button with confirmation modal for `EN_ROUTE` / `PAUSED` robots (hidden in `readOnly` mode).
- Fix `Frontend/src/pages/Alerts.jsx` to call `/api/alerts/fleet/{fleetId}/history` on the **History** tab and render `acknowledgedByName` alongside `ackTime`.

---

## 4. Tests (every test method annotated with `@Requirement("TG-18")`)

### 4.1 Unit — `FleetDashboardServiceTest`, `FleetLiveUpdatePublisherTest`, `AlertServiceTest`, `RobotServiceTest`, `DispatchServiceTest` `[Exists; add @Requirement("TG-18")]`
- `FleetDashboardServiceTest`: 5 status counts (`2 En route`, `1 Idle`, `0 Paused`, `1 Charging`, `1 Offline`), active orders with robot/ETA/delayed flag, SSE subscription registration, `404` on unknown fleet.
- `FleetLiveUpdatePublisherTest`: subscribe, broadcast, dead emitter cleanup, safe no-ops.
- `AlertServiceTest`: BR8 boundary (`20 %` no alert, `19 %` alert, deduplication), BR9 `@ParameterizedTest` (`1.9`, `2.0`, `8.0`, `8.1 °C`), BR13 boundary (`10:40` no alert, `10:41` `"Delivery O-100 delayed"`, delivered parcel ignored), acknowledge recording admin + time, double-ack `409`, other hospital `404`.
- `RobotServiceTest`: pause stops movement & publishes `"robot-paused"`, resume recalculates ETA & publishes `"robot-resumed"`, `returningToBase` clears on `IDLE`.
- `DispatchServiceTest`: recall with `ASSIGNED` parcel requeues preserving priority/timestamp & clears ETA, recall with `IN_TRANSIT` marks `FAILED` with `"Recalled by System Admin"`, unconfirmed recall (`400`), idle/non-active recall rejected, cross-hospital recall (`404`).
- **Add:** Unit test verifying `DispatchService.recallRobotWithDetails` does **not** create a `ROBOT_FAILURE` alert and `DispatchService.tryDispatch` sets a non-null `parcel.eta`.

### 4.2 Controller — `AlertControllerTest` & `FleetDashboardControllerTest` `[Partial — expand & add @Requirement("TG-18")]`
- `AlertControllerTest` currently tests only 2 of 5 endpoints (`getFleetAlerts` and `acknowledgeAlert`); **add** coverage for `getFleetAlertHistory`, `getAlertById`, `checkDelayedDeliveries`, and validation/BR10 errors.
- **Add `FleetDashboardControllerTest` (`@WebMvcTest`):** test `/dashboard`, `/summary`, `/active-orders`, `/stream`, and `TenantAccessGuard` 403/404 responses.

### 4.3 Integration — `Us11LiveFleetIntegrationTest` & `SseConnectionPoolIntegrationTest` `[Exists; add @Requirement("TG-18")]`
- `Us11LiveFleetIntegrationTest` (with `MutableClock`): full end-to-end API flows for Scenarios 1–8 and BR8, BR9, BR10, BR12, BR13.
- `SseConnectionPoolIntegrationTest`: verifies multiple concurrent `/api/fleets/{fleetId}/dashboard/stream` connections do not exhaust HikariCP (tag with `@Requirement("TG-18")`).
- **Add (`AuthSmokeIntegrationTest`):** verify with `app.auth.enabled=true` that `/api/alerts/{otherHospitalAlertId}` returns `404` and `/acknowledge` binds `systemAdminId` from session.

### 4.4 Acceptance — Cucumber `features/us11_live_fleet.feature` `[Exists; add @TG-18]`
- 9 scenarios covering all 8 acceptance criteria + cross-hospital recall `404` (`LiveFleetSteps.java`), tagged `@US11`, `@BR8`, `@BR9`, `@BR10`, `@BR12`, `@BR13`.

### 4.5 E2E & Performance `[Exists; expand E2E after UI updates]`
- Playwright E2E: `E2E/src/test/resources/features/us11_live_fleet.feature` (low-battery alert + acknowledge, pause/resume, hospital orders isolation) — extend with map marker movement, active-orders ETA, and recall scenarios once UI is wired.
- k6 SLO5: `performance/k6-pipeline/slo5-fleet-alerts.js` (`GET /api/alerts/fleet/{fleetId}?unacknowledgedOnly=true`, p95 < 500 ms, check rate > 99 %).

---

## 5. Planned commits

*(Core backend dashboard, alerts, controls and tests are already on `dev`; the commits below fix the verified gaps)*
1. `TG-18 fix: calculate and persist parcel ETA during dispatch (BR13)`
2. `TG-18 fix: stop raising ROBOT_FAILURE alerts on voluntary robot recall`
3. `TG-18 fix: wire AlertService deduplication into telemetry and simulation`
4. `TG-18 fix: enforce BR10 session scoping on alert lookup and acknowledge`
5. `TG-18 feat: add live fleet map, SSE updates, active orders and recall UI`
6. `TG-18 fix: use alert history endpoint and show admin name in Alerts UI`
7. `TG-18 test: add @Requirement("TG-18"), controller slice and auth tests`
8. `./mvnw -B clean verify` green and JaCoCo ≥ 80 %.
