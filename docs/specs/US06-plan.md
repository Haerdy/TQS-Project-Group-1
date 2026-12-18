# Implementation and Test Plan — US-06 (Jira: TG-13)

Plan written before implementation. The “Current state” section reflects `dev` at that time, not the current state.

## 1. Overview

- **User Story:** `US06 — Delivery Order Management` (Drive: *User Stories*; repo: `Documentation/User Stories .docx`)
- **Jira:** `TG-13` — Epic `TG-3 Delivery order management`, 5 story points, priority Highest
- **Branch:** `feat/TG-13-delivery-order-management` (from `origin/dev`)
- **Persona:** End User | **Priority:** Must
- **Story:** As an End User, I want to put several medicines into one order, choose where it is picked up and where it goes, and mark it urgent when I need it fast, so that I get all my medication in one safe delivery without travelling.

### Acceptance criteria

| # | Scenario | Tags | Expected behaviour |
|---|----------|------|--------------------|
| 1 | Create an order with several medicines | `@US06` | 2× "Paracetamol 500 mg" (0.1 kg) + 1× "Ibuprofen 400 mg" (0.1 kg), pickup "Main Pharmacy", destination "Rua das Flores 10, Aveiro", Normal → saved as `CREATED` with total weight `0.3 kg`. |
| 2 | A temperature-sensitive item requires refrigerated transport | `@US06 @BR4` | An order/cart with "Insulin pen" has `needsRefrigeration = true` (the UI shows *Refrigerated transport required*; the backend exposes it as `requiresRefrigeration` in the US-07 preview). |
| 3 | Refrigerated items are refused when the hospital has no refrigerated robot | `@US06 @BR4` | No `ACTIVE` refrigerated robot in the fleet → rejected with `"Refrigerated delivery is not available right now"`. |
| 4 | Order weight must fit the largest robot in the fleet | `@US06 @BR3` | Largest active robot = 10 kg: `10.0` created; `10.1` rejected with `"This order is too heavy for a single robot"`; `0` rejected (BR3). |
| 5 | Required fields | `@US06` | Empty cart → `"Add at least one medicine"`; no destination → `"Destination is required"`. |
| 6 | Mark an order as urgent | `@US06` | An `Urgent` order shows the urgent flag in the End User's order list and in the System Admin's (fleet) order list. |

### Business rules
- **BR3:** order weight `> 0` and `<=` capacity of the largest active robot (10.0 accepted, 10.1 refused, 0 refused).
- **BR4:** one or more temperature-sensitive items → refrigerated robot only.
- **BR10:** every request is limited to the caller's hospital and role (another hospital's/user's record → 404; wrong role → 403).

### Constraints from the Product Specs Report / Epics
- **SLO1:** `POST` order creation p95 < 1 s, error rate < 1 %, 20 concurrent users (k6). Keep creation to a few queries; no heavy work in the request.
- **SLO2:** order list / order by id p95 < 500 ms, 20 concurrent users. Avoid N+1 queries on the list endpoints (fetch items/cost in one query or use a lightweight list DTO).
- **SLO7:** dispatch timing is measured from "the order history", so the `CREATED` timestamp must be recorded (US-08 adds the history; US-06 sets `createdAt`).
- **Epic 3 out of scope:** integration with external hospital systems/inventory, recurring or scheduled orders, multi-stop/batched deliveries, patient-facing notifications.

---

## 2. Current state (on `origin/dev`) and gaps

**Already there:** `Parcel`, `Item`, `ParcelCreateRequestDto` (with `@NotEmpty "Add at least one medicine"` and `@NotBlank "Destination is required"`), `ItemCreateDto`, `ParcelDto`, `ParcelController` (`POST /api/parcels`, `GET /fleet/{id}`, `GET /user/{id}`), `ParcelRepository`, `RobotRepository`, `RefrigeratedRobotRepository.findByFleetIdAndLifecycle`.

**Gaps:**
1. `ParcelService` only has stubs (`UnsupportedOperationException`).
2. No quantity per item (scenario "add 2 Paracetamol") → add `quantity` to `Item` / `ItemCreateDto` / `ItemDto` (+ column in `docker/init.sql`).
3. No `@RestControllerAdvice` or business exceptions. US-10 (`feat/TG-17-...`) plans the same classes — use the **same names** so the branches merge cleanly.
4. No authentication yet (US-02, TG-9); the `endUserId` comes in the request body for now.
5. Lombok + Jackson: the `boolean isUrgent` field is serialised as `"urgent"`. Pin the JSON name with `@JsonProperty("isUrgent")` so the frontend does not guess.
6. There is no medicine catalogue in the backend (the persona "browses medicines", the scenario says "the catalogue has ..."). Items currently arrive with name/value/weight/`isTempSensitive`. Decide with the team whether a `Medicine` catalogue entity + `GET /api/medicines` belongs to this story or to a separate task.

---

## 3. Implementation steps (each step = one `TG-13 ...` commit)

### Step 1 — Exceptions and global handler
- Package `com.tahelaev.tahelaev.exception`:
  - `ResourceNotFoundException` → 404
  - `BusinessRuleViolationException` → 400 (weight, refrigeration)
  - `InvalidStateException` → 409 (used by US-08)
- `GlobalExceptionHandler` (`@RestControllerAdvice`): body `{status, message, timestamp}`; `MethodArgumentNotValidException` → 400 with the first field message (for the *Required fields* scenario).

### Step 2 — Domain / DTOs
- `Item.quantity` (`int`, default 1), `ItemCreateDto.quantity` (`@Positive`, default 1), `ItemDto.quantity`; column `quantity INTEGER NOT NULL DEFAULT 1` in `docker/init.sql`.
- `@JsonProperty("isUrgent")` on `ParcelCreateRequestDto` and `ParcelDto`.

### Step 3 — `ParcelService.createParcel` (`@Transactional`)
1. Load `EndUser` (404 if missing) and `Fleet` (404); check `endUser.fleet.id == fleetId` (BR10 → 404).
2. `totalWeight = Σ item.weight × quantity`; if `<= 0` → `BusinessRuleViolationException("Order weight must be greater than zero")`.
3. `needsRefrigeration = any(item.isTempSensitive)`.
4. **BR4:** if `needsRefrigeration` and `refrigeratedRobotRepository.findByFleetIdAndLifecycle(fleetId, ACTIVE)` is empty → `"Refrigerated delivery is not available right now"`.
5. **BR3:** `maxCapacity = max(robot.maxWeight)` over the fleet's `ACTIVE` robots (refrigerated only when `needsRefrigeration`); if `totalWeight > maxCapacity` (or there are no robots) → `"This order is too heavy for a single robot"`.
6. Build the `Parcel`: `status = CREATED`, unique `trackingCode`, 6-digit `pickupCode`, `size` from the request, `isUrgent`, addresses, `items` linked to the parcel, `createdAt = now`.
7. `deliveryCost` is left to US-07 (Step 3 of `US07-plan.md` freezes the price here).
8. Save and return `toDto(parcel)`.
- *Automatic dispatch (`DispatchService.dispatchOrder`) belongs to US-09 (TG-16); do not call it until it is implemented.*

### Step 4 — Reads
- `toDto` (including `items`, `deliveryCost`, `robotId`, `fleetId`, `endUserId`).
- `getParcelsByEndUser(endUserId)` and `getParcelsByFleet(fleetId)` sorted by `createdAt` desc, exposing `isUrgent` (scenario 6), without N+1 queries (SLO2).
- `getParcelById` → 404 if missing (the ownership check is added in US-08).

---

## 4. Tests (every test method annotated with `@Requirement("TG-13")`)

### 4.1 Unit — `ParcelServiceUS06Test` (JUnit 5 + Mockito)
- `createParcel_withSeveralMedicines_savesCreatedWithTotalWeight` (0.3 kg, `CREATED`).
- `createParcel_withTempSensitiveItem_needsRefrigeration`.
- `createParcel_refrigeratedWithoutRefrigeratedRobot_isRejected`.
- `@ParameterizedTest` BR3: `10.0` created, `10.1` rejected, `0` rejected.
- `createParcel_whenEndUserFromOtherFleet_throwsNotFound` (BR10).
- `createParcel_urgent_keepsUrgentFlag`.

### 4.2 Controller — `ParcelControllerUS06Test` (`@WebMvcTest`)
- `POST /api/parcels` → 201; empty cart → 400 `"Add at least one medicine"`; no destination → 400 `"Destination is required"`; rule violation → 400 with its message.

### 4.3 Repository — `@DataJpaTest` (H2)
- Save a `Parcel` with items and quantities; `findByEndUserId` / `findByFleetId`.

### 4.4 Acceptance — Cucumber `features/us06_order_management.feature`
- One scenario per acceptance criterion, tagged `@US06`, `@BR3`, `@BR4` exactly as in the story.
- Needs `cucumber-java`, `cucumber-spring`, `cucumber-junit-platform-engine` in `pom.xml` (branch `feat/TG-8-US1` adds them too — align versions).

### 4.5 Performance (later, with the team's k6 setup)
- SLO1 / SLO2 thresholds for `POST /api/parcels` and the list/by-id endpoints.

---

## 5. Planned commits
1. `TG-13 feat: add domain exceptions and global exception handler`
2. `TG-13 feat: add item quantity and isUrgent JSON name`
3. `TG-13 feat: implement order creation with BR3 and BR4 checks`
4. `TG-13 feat: implement order listing for end user and fleet`
5. `TG-13 test: add unit, controller and repository tests for US06`
6. `TG-13 test: add US06 Cucumber acceptance scenarios`
7. `./mvnw -B clean verify` green and JaCoCo ≥ 80 %.
