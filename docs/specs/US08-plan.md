# Implementation and Test Plan — US-08 (Jira: TG-15)

Plan written before implementation. The “Current state” section reflects `dev` at that time, not the current state.

## 1. Overview

- **User Story:** `US08 — Track and cancel my order`
- **Jira:** `TG-15` — Epic `TG-3 Delivery order management`, 5 story points
- **Branch:** `feat/TG-15-track-and-cancel-order` (after US-06 is in `dev`)
- **Persona:** End User | **Priority:** Must
- **Story:** As an End User, I want to follow my order's status and cancel it before it is picked up, so that I know when my medication arrives and can stop an order I no longer need.

### Acceptance criteria

| # | Scenario | Tags | Expected |
|---|----------|------|----------|
| 1 | Follow the order through its statuses | `@US08` | Order page shows `Created`, `Assigned`, `In transit` and `Delivered`, each with a timestamp |
| 2 | Status changes appear without reloading | `@US08` | A change to `In transit` is shown within 5 s |
| 3 | Cancellation depends on the status | `@US08 @BR5` | `CREATED` → `CANCELLED`; `ASSIGNED` → `CANCELLED` and its robot becomes available; `IN_TRANSIT` → `"Already picked up — contact the hospital"`; `DELIVERED` → `"Order already delivered"` |
| 4 | I only see my own orders | `@US08 @BR10` | Another End User's order of the same hospital → **404** |

- **BR5:** an order can be cancelled only before pickup (`CREATED`, `ASSIGNED` allowed; `IN_TRANSIT`, `DELIVERED`, `CANCELLED`, `FAILED` refused).
- **BR10:** another user's/hospital's record → 404; wrong role → 403.

### Constraints from the Product Specs Report / Epics
- **SLO6:** p99 delay from a status change to the new status shown on an open order page ≤ 5 s, with **20 open order pages**; verified with a k6 WebSocket/SSE test or a Playwright test comparing timestamps. → push-based updates (SSE), and the event must carry the change timestamp.
- **SLO2:** order by id / order list p95 < 500 ms with 20 concurrent users → the history must be loaded efficiently (one query, ordered).
- **SLO7:** "timestamps read from the order history" → the status history in this story is also the data source for the dispatch SLO, so every transition (including ones done by US-09/US-10/US-11) must go through the same recording method.
- **SLO4:** robot failure before pickup is measured from history too (US-10) — same requirement.
- **Epic 3 out of scope:** patient-facing notifications (no e-mail/SMS/push), only the order page.

---

## 2. Current state and gaps

**Already there:** `ParcelStatus`, `ParcelController` (`GET /{id}`, `POST /{id}/cancel`, `PATCH /{id}/status`), stubs `cancelParcel`, `updateStatus`, `getParcelById`.

**Gaps:**
1. No status history with timestamps.
2. No real-time update mechanism.
3. No authentication yet (US-02, TG-9): without knowing the caller, BR10 cannot be enforced. Temporary solution: an `X-User-Id` header, replaced by the authenticated user when US-02 lands.
4. Other stories (US-09 dispatch, US-10 reassign, US-05/US-11 telemetry and recall) also change the status — they need one shared entry point that records the history.

---

## 3. Implementation steps

### Step 1 — Status history
- Entity `ParcelStatusChange` (`id`, `parcel` `@ManyToOne`, `status`, `changedAt`) + `ParcelStatusChangeRepository.findByParcelIdOrderByChangedAtAsc`; table in `docker/init.sql`.
- `Parcel.statusHistory` (`@OneToMany(mappedBy, cascade = ALL)`).
- Single method `ParcelService.changeStatus(parcel, newStatus)` that updates the status, appends to the history and publishes a `ParcelStatusChangedEvent` (Spring `ApplicationEventPublisher`). `createParcel` records the initial `CREATED`.
- `ParcelDto.statusHistory` (`List<ParcelStatusChangeDto>` with `status` + `changedAt`).

### Step 2 — Owner-only lookup (BR10)
- `getParcelForEndUser(parcelId, endUserId)`: if the order does not exist **or** `parcel.endUser.id != endUserId` → `ResourceNotFoundException` (404, not 403, so the order's existence is not revealed).
- `GET /api/parcels/{id}` reads `X-User-Id`.

### Step 3 — Cancellation (BR5)
- `cancelParcel(parcelId, endUserId)` (`@Transactional`):
  - `CREATED` → `CANCELLED`.
  - `ASSIGNED` → `CANCELLED`; robot: `currentParcel = null`, `curWeight = 0`, `status = IDLE`; `parcel.robot = null`.
  - `IN_TRANSIT` → `InvalidStateException("Already picked up — contact the hospital")` (409).
  - `DELIVERED` → `InvalidStateException("Order already delivered")` (409).
  - `CANCELLED` / `FAILED` / `RETURNED` → `InvalidStateException("This order can no longer be cancelled")` (409).
- Once US-09 exists, freeing the robot should trigger `processWaitingOrders` (leave a TODO linked to TG-16).

### Step 4 — Real-time updates (SLO6, ≤ 5 s)
- `GET /api/parcels/{id}/events` → `SseEmitter` (owner check as in Step 2); an `@EventListener` for `ParcelStatusChangedEvent` sends `{status, changedAt}` to that order's emitters.
- Keep emitters in a thread-safe map keyed by parcel id; remove them on completion/timeout/error so 20+ open pages do not leak.

### Step 5 — `updateStatus` (used by admin/simulator)
- Validate transitions (`CREATED→ASSIGNED→IN_TRANSIT→DELIVERED`, plus `FAILED`/`CANCELLED`); delegate to `changeStatus`.

---

## 4. Tests (`@Requirement("TG-15")`)

### 4.1 Unit — `ParcelServiceUS08Test`
- `@ParameterizedTest` BR5 over every status (accepted and refused, exact messages).
- Cancelling an `ASSIGNED` order frees the robot (`IDLE`, `currentParcel == null`).
- History collects `CREATED, ASSIGNED, IN_TRANSIT, DELIVERED` with increasing timestamps.
- Another user's order → 404.

### 4.2 Integration — `ParcelTrackingIntegrationTest` (MockMvc, H2)
- `POST /{id}/cancel` → 200 / 409 with the message.
- `GET /{id}` with another user's `X-User-Id` → 404.
- SSE: subscribe, change the status, receive the `IN_TRANSIT` event in < 5 s.

### 4.3 Acceptance — `features/us08_track_and_cancel.feature` tagged `@US08 @BR5 @BR10` (Scenario Outline for cancellation).

### 4.4 Performance (later) — SLO6 with 20 open SSE connections (k6 or Playwright).

---

## 5. Planned commits
1. `TG-15 feat: add parcel status history`
2. `TG-15 feat: restrict order lookup to its owner (BR10)`
3. `TG-15 feat: implement order cancellation rules (BR5)`
4. `TG-15 feat: stream order status changes via SSE`
5. `TG-15 test: add unit, integration and Cucumber tests for US08`
