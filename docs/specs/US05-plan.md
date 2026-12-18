# Implementation and Test Plan — US-05 (Jira: TG-12)

Plan written before implementation. The “Current state” section reflects `dev` at that time, not the current state.

## 1. Overview

- **User Story:** `US05 — See simulated robot telemetry` (repo: `docs/User Stories .docx`)
- **Jira:** `TG-12` — Epic `TG-2 Robot simulation`, priority Must *(key confirmed in `docs/prTemplate.txt`)*
- **Branch:** `feat/TG-12-robot-simulation` (initial implementation merged into `dev` from branch `US5`)
- **Persona:** System Admin | **Priority:** Must
- **Story:** As a System Admin, I want every active robot to report a simulated position, battery level, operational status and, for refrigerated robots, internal temperature, so that I can operate and test the fleet realistically without physical hardware.

### Acceptance criteria

| # | Scenario | Tags | Expected behaviour |
|---|----------|------|--------------------|
| 1 | A robot follows its route and reports its position | `@US05` | Active robot `"R-01"` assigned order `"O-100"` from `"Pharmacy"` to `"Ward 3"` (`2 km`) → reports status `En route` and a new position at least every `2 seconds`, reaching `"Ward 3"` along the planned route. |
| 2 | Battery drains with distance | `@US05 @BR2` | Robot `"R-01"` starts at `80 %` battery and travels `2 km` → battery level `< 80 %` (BR2 drain `5 %/km` → `70 %`). |
| 3 | An idle robot below the threshold goes to charge | `@US05 @BR8` | Robot `"R-02"` is `Idle` with `19 %` battery → on the next simulation tick reports `Charging` (and raises a low-battery alert); when battery reaches `100 %` reports `Idle`. |
| 4 | Refrigerated temperature is checked against the safe range | `@US05 @BR9` | Refrigerated robot `"R-01"` carrying `"O-100"` reports internal temperature: `1.9 °C` → `out of range`; `2.0 °C` → `in range`; `8.0 °C` → `in range`; `8.1 °C` → `out of range`. |
| 5 | A simulated malfunction takes the robot offline | `@US05` | Robot `"R-02"` is `En route`; simulator injects a malfunction → reports status `Offline`, position stops changing, and a malfunction event with a timestamp is recorded (and triggers BR12 / US10 handling). |
| 6 | Robots that are not Active are not simulated | `@US05` | Robot `"R-05"` is `Out of service` → reports status `Offline` and does not move when simulation runs. |
| 7 | A fixed seed makes a run repeatable | `@US05` | Simulation started twice with seed `42` and the same fleet; after `100` ticks both runs produce identical positions, battery levels, and malfunction events. |

### Business rules
- **BR2:** battery drains at `5 %/km` (reserve `10 %` enforced during dispatch in US09; simulator enforces the same `5 %/km` drain rate).
- **BR8:** low-battery threshold `20 %` (`20 %` no alert / stays `Idle`; `19 %` raises low-battery alert and an `Idle` robot transitions to `Charging`).
- **BR9:** refrigerated compartment safe temperature range `2.0–8.0 °C` inclusive (`1.9 °C` and `8.1 °C` out of range → `TEMP_OUT_OF_RANGE` alert; `2.0 °C` and `8.0 °C` in range → no alert).
- **BR10:** simulation endpoints that target a specific robot or return fleet data must enforce hospital scoping (`404`) and role access (`403`).
- **BR12:** when a robot malfunctions during simulation, `DispatchService.handleRobotMalfunction` requeues `ASSIGNED` orders and marks `IN_TRANSIT` orders as `FAILED`.

### Constraints from the Product Specs Report / Epics
- **Update cadence:** active en-route robots must report a new position at least every **2 seconds** (`tahelaev.simulation.tick-ms=2000` with `@EnableScheduling` on `TahelaevApplication`).
- **Integration with US08 & US11 (SLO6 / live dashboard ≤ 3 s):** simulated leg arrivals (`TO_PICKUP` → `IN_TRANSIT`, `TO_DESTINATION` → `DELIVERED`) must transition orders through `ParcelService.updateStatus` / `changeStatus` so order status history and SSE streams update; simulated telemetry ticks should publish live updates to `FleetLiveUpdatePublisher` so US11 dashboard markers move within 3 s.
- **Determinism & Testability:** fixed-seed `Random(seed)` with deterministic robot ordering per tick (`id`, `name`), plus injectable `Clock` (`config/TimeConfig`) for timestamps.
- **Epic 2 in scope:** simulate routes, real-time location, malfunctions, internal refrigerated temperature, and distance-based battery drain; designed to evolve into a standalone replaceable simulator adapter (`TG-20`, referenced in `README.md` and `E2E/README.md`).
- **Epic 2 out of scope:** real hardware / physical IoT integration.

---

## 2. Current state (on `dev`) and gaps

**Already implemented:**
- **Service:** `SimulationService` with `start`, `stop`, `reset`, `getStatus`, `assignRoute`, `scheduledTick` (`@Scheduled` every `2000 ms`), `tick`, `advanceTicks`, `injectMalfunction`, `reportSimulatedTemperature`, `getMalfunctionHistory`. Supports both explicit manual routes and automatic two-leg parcel delivery (`TO_PICKUP` → `IN_TRANSIT` → `TO_DESTINATION` → `DELIVERED`, using geocoded `deliveryLocation` when available).
- **Controller & DTOs:** `SimulationController` (`POST /api/simulation/start`, `POST /api/simulation/stop`, `GET /api/simulation/status`, `POST /api/simulation/tick`, `POST /api/simulation/robots/{robotId}/route`, `POST /api/simulation/robots/{robotId}/malfunction`), `SimulationStartRequestDto`, `SimulationRouteRequestDto`, `SimulationStatusDto`, `SimulationTickResultDto`, `MalfunctionEventDto`, `RobotTelemetryDto`.
- **Shared telemetry helpers:** `RobotService.isTemperatureInSafeRange(float)` (`2.0–8.0 °C` inclusive) and `RobotService.updateTelemetry` (ignores non-`ACTIVE` robots).
- **Tests:** `SimulationServiceTest` (extensive unit coverage including 100-tick seed determinism and two-leg delivery), `SimulationControllerTest`, `SimulatedDeliveryIntegrationTest`, Cucumber `us05_robot_simulation.feature` + `RobotSimulationSteps`.

**Gaps and compliance findings (verified against the specification):**
1. **Live SSE updates & `lastTelemetryAt` missing in `SimulationService.tick()`:** `tick()` saves robots directly via `robotRepository.save(robot)` without updating `robot.lastTelemetryAt` or calling `liveUpdatePublisher.publishEvent(fleetId, "robot-telemetry", dto)`. As a result, live positions/battery/temperatures produced by the simulator are **not pushed** to US11 SSE dashboard subscribers (`GET /api/fleets/{fleetId}/dashboard/stream`).
2. **Duplicate alerts & locale-dependent formatting:** `SimulationService` (lines 220, 395, 421) calls `alertService.createAlert(...)` directly instead of `alertService.evaluateLowBattery(robot)` / `alertService.evaluateTemperature(robot)`, creating a new duplicate alert on every single tick while battery < 20 % or temperature is out of range (and omitting the `parcel` link). It also calls `String.format(...)` **without `Locale.ROOT`**, which formats `8.1` as `"8,1"` on European/Portuguese JVM locales!
3. **`Clock` not used for malfunction timestamps:** `SimulationService.applyMalfunction` (line 432) uses `LocalDateTime.now()` instead of the injected `Clock` (`config/TimeConfig`), contrary to `AGENTS.md`.
4. **BR10 tenant isolation & role gaps on `/api/simulation/**`:**
   - `SessionAuthInterceptor.sameTenant` does **not** check `/api/simulation/robots/{robotId}/...`, allowing a System Admin of Hospital Alfa to assign routes or inject malfunctions on Hospital Beta's robots.
   - `POST /api/simulation/tick` returns `SimulationTickResultDto.robots` containing robots from **all hospitals** (cross-tenant leak to a System Admin).
   - `SessionAuthInterceptor.allowed` lets `PLATFORM_ADMIN` call mutating `/api/simulation/**` endpoints (`/start`, `/stop`, `/tick`, `/malfunction`), whereas Platform Admin support access is read-only.
5. **Recalled robots (`returningToBase = true`) do not route back to base:** When US11 recalls a robot (`status = EN_ROUTE`, `returningToBase = true`, `currentParcel = null`), `SimulationService.tick()` finds no `RoutePlan` and enters the **free-roaming random walk** branch instead of navigating back to `fleet.pickupLocation` and transitioning to `IDLE` (`returningToBase = false`) on arrival.
6. **Swagger contract mismatches in `SimulationController`:** `POST /api/simulation/start` documents `409 Simulation already running` and `POST /api/simulation/tick` documents `409 Simulation is not running`, but `SimulationService` allows restarting unconditionally and allows `advanceTicks` when `running == false` (tests rely on manual stepping while stopped). Conversely, `POST /api/simulation/robots/{robotId}/route` throws `IllegalStateException` (`409`) for non-active robots, which is omitted from its `@ApiResponses`.
7. **Missing `@Requirement("TG-12")` and BR8 boundary test in US05 tests:** `SimulationServiceTest` and `SimulationControllerTest` have no `@Requirement("TG-12")` annotations; `SimulationServiceTest` tests `19 %` (goes to `CHARGING`) but has no explicit `20 %` boundary test (stays `IDLE`, no alert) inside the simulator tests; `RobotSimulationSteps` Scenario 1 manually posts `/route` (detaching `parcelId`) instead of letting `ensureRouteIfAssignedParcel` drive order `"O-100"`.

> ⚠️ **In-memory simulation state:** `activeRoutes`, `malfunctionHistory`, `seed`, and `currentTick` live in memory on `SimulationService` (reset on restart). This is acceptable for the MVP simulator, as long as robot states and `ROBOT_FAILURE` alerts are persisted in PostgreSQL.

---

## 3. Implementation steps (each step = one `TG-12 ...` commit)

### Step 1 — Simulation lifecycle & deterministic RNG (`SimulationService`, `SimulationController`) `[Done on dev; Clock & Swagger fix remaining]`
- Synchronized `start(seed, malfunctionProbability)`, `stop()`, `reset(seed, probability)`, `getStatus()` exposing `running`, `seed`, `currentTick`, `tickIntervalMs` (default `2000 ms`), `malfunctionProbabilityPerTick`, `activeRoutes`, `malfunctionEvents`.
- Validate `0.0 <= malfunctionProbability <= 1.0` (`400 BadRequestException`) and `count >= 1` on `POST /api/simulation/tick`.
- Sort robots deterministically by `(id, name)` on every `tick()` so a fixed seed (`42`) produces identical outcomes across runs.
- **Fix:** Inject `Clock` into `SimulationService` and use `LocalDateTime.now(clock)` for `MalfunctionEventDto.timestamp` and `robot.lastTelemetryAt`; align Swagger `@ApiResponse` annotations with actual behavior.

### Step 2 — Route movement, two-leg delivery & return-to-base `[Done on dev; return-to-base & SSE remaining]`
- Skip any robot where `lifecycle != ACTIVE` (Scenario 6) or `status` is `OFFLINE` / `PAUSED`.
- `assignRoute(robotId, origin, destination, totalDistanceKm)` for explicit routes; `ensureRouteIfAssignedParcel(robot)` for automatic `TO_PICKUP` (`ASSIGNED` → `IN_TRANSIT`) and `TO_DESTINATION` (`IN_TRANSIT` → `DELIVERED`) legs delegating status transitions to `ParcelService.updateStatus`.
- Step `0.25 km` per tick (`DEFAULT_DISTANCE_STEP_KM`) with linear interpolation of `(lat, lon)`, mileage increment, and battery drain of `5.0 %/km` (BR2).
- **Fix (return-to-base):** When `Boolean.TRUE.equals(robot.getReturningToBase())` and no active route exists, create a route from current location to `robot.getFleet().getPickupLocation()` (or default base) and clear `returningToBase = false` + set `IDLE`/`CHARGING` on arrival.
- **Fix (US11 live updates):** On each simulated robot update, set `robot.setLastTelemetryAt(LocalDateTime.now(clock))` and call `liveUpdatePublisher.publishEvent(fleetId, "robot-telemetry", dto)`.

### Step 3 — Battery charging (BR8) and refrigerated temperature simulation (BR9) `[Done on dev; alert deduplication & Locale fix remaining]`
- `IDLE` with battery `< 20.0 %` → raise `LOW_BATTERY` alert and switch to `CHARGING`; `CHARGING` adds `+10.0 %/tick` up to `100.0 %`, then switches back to `IDLE`.
- For `Refrigerated` robots (when not `OFFLINE`): mean-reverting deterministic drift around `targetTempC`; check against safe range `2.0–8.0 °C` inclusive (`RobotService.isTemperatureInSafeRange`).
- **Fix:** Replace direct `alertService.createAlert(...)` calls in `SimulationService` (and `RobotService`) with `alertService.evaluateLowBattery(robot)` and `alertService.evaluateTemperature(robot)` so alerts are deduplicated, linked to `currentParcel`, and formatted with `Locale.ROOT`/`Locale.US`.

### Step 4 — Malfunction injection & random malfunctions `[Done on dev]`
- `injectMalfunction(robotId, reason)` and probabilistic malfunction roll during `EN_ROUTE` ticks: set robot `OFFLINE`, clear active route, delegate to `dispatchService.handleRobotMalfunction(robotId, reason)` (persisting `ROBOT_FAILURE` alert and applying BR12 requeue/fail), and record timestamped `MalfunctionEventDto`.

### Step 5 — Tenant scoping & authorization on simulation endpoints (BR10) `[Remaining]`
- Update `SessionAuthInterceptor.sameTenant` to validate `/api/simulation/robots/{robotId}/...` against `user.fleetId()` (returning `404` for cross-hospital robot IDs).
- Scope `SimulationTickResultDto.robots` returned to a `SYSTEM_ADMIN` to `user.fleetId()`, and restrict mutating `/api/simulation/**` endpoints appropriately if `PLATFORM_ADMIN` is read-only.

---

## 4. Tests (every test method annotated with `@Requirement("TG-12")`)

### 4.1 Unit — `SimulationServiceTest` (JUnit 5 + Mockito) `[Exists; add @Requirement("TG-12") & BR8 20% boundary]`
- `routeSimulation_robotFollowsRouteAndReachesDestination` (Scenario 1: `tickIntervalMs <= 2000`, intermediate positions, arrival).
- `batteryDrainsWithDistance_bothInSimulationAndTelemetry` (Scenario 2 / BR2: `80 %` → `70 %` over `2 km`).
- `idleRobotBelowThreshold_goesToChargeAndReturnsToIdleAt100Percent` (Scenario 3 / BR8: `19 %` → `CHARGING` → `100 %` `IDLE`) + **add** `20 %` boundary test (stays `IDLE`, no alert).
- `@ParameterizedTest` BR9 temperature boundaries: `1.9` (out), `2.0` (in), `8.0` (in), `8.1` (out) (Scenario 4).
- `simulatedMalfunction_takesRobotOfflineStopsMovementAndRecordsTimestamp` (Scenario 5).
- `nonActiveRobots_areNotSimulatedAndDoNotMove` (Scenario 6: `OUT_OF_SERVICE` untouched).
- `fixedSeed_producesIdenticalPositionsBatteriesAndMalfunctionsOver100Ticks` (Scenario 7: seed `42`, 100 ticks).
- Two-leg order delivery (`ASSIGNED` → `IN_TRANSIT` → `DELIVERED`), geocoded destination, cancelled order route drop, and **add** recalled `returningToBase` route completion + `liveUpdatePublisher.publishEvent` verification.

### 4.2 Controller — `SimulationControllerTest` (`@WebMvcTest`) `[Exists — happy paths only; add error cases & @Requirement("TG-12")]`
- Existing happy-path tests: `POST /api/simulation/start`, `POST /api/simulation/stop`, `GET /api/simulation/status`, `POST /api/simulation/tick?count=5`, `POST /api/simulation/robots/{id}/route`, `POST /api/simulation/robots/{id}/malfunction`.
- **Add:** Validation and error-mapping tests (`400` on invalid probability or `count < 1`, `404` on unknown robot, `409` on non-active route assignment).

### 4.3 Integration — `SimulatedDeliveryIntegrationTest` & Auth tests `[Exists; add BR10 simulation auth test]`
- `SimulatedDeliveryIntegrationTest`: full order creation → automatic dispatch → simulated pickup & delivery → status history `CREATED → ASSIGNED → IN_TRANSIT → DELIVERED` & robot freed.
- **Add:** Verify with `app.auth.enabled=true` that System Admin of Hospital Alfa cannot inject a malfunction or assign a route on Hospital Beta's robot (`404`).

### 4.4 Acceptance — Cucumber `features/us05_robot_simulation.feature` `[Exists; add @TG-12]`
- Covers all 7 scenarios tagged `@US05`, `@BR2`, `@BR8`, `@BR9` (`RobotSimulationSteps.java`).
- **Refine Scenario 1 step:** let `ensureRouteIfAssignedParcel` drive the assigned order `"O-100"` end-to-end instead of overriding it with a manual unlinked route.

---

## 5. Planned commits

*(Core simulator and tests are already on `dev`; the commits below close the verified gaps)*
1. `TG-12 fix: inject Clock and publish SSE telemetry on simulation ticks`
2. `TG-12 fix: deduplicate low-battery and temp alerts with Locale.ROOT`
3. `TG-12 fix: route recalled robots back to hospital base in simulator`
4. `TG-12 fix: enforce BR10 tenant scoping on simulation robot endpoints`
5. `TG-12 test: add @Requirement("TG-12") and BR8 20% boundary tests`
6. `./mvnw -B clean verify` green and JaCoCo ≥ 80 %.
