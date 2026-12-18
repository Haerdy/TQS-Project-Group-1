# Implementation and Test Plan — US-07 (Jira: TG-14)

Plan written before implementation. The “Current state” section reflects `dev` at that time, not the current state.

## 1. Overview

- **User Story:** `US07 — Preview the itemized cost before confirming`
- **Jira:** `TG-14` — Epic `TG-3 Delivery order management`, 3 story points
- **Branch:** `feat/TG-14-itemized-price-preview` (create after US-06 is in `dev`, because it uses `createParcel`)
- **Persona:** End User | **Priority:** Must
- **Story:** As an End User, I want to see an itemized price before I confirm, so that I know exactly what I pay for the medicines, the transport and each fee.

**Formula (BR7):** `TOTAL = P + d·r + i·P + p·(P + d·r)`, each line rounded half-up to the cent.
`P` = parcel value, `d` = distance, `r` = hospital rate (base or refrigerated), `i` = hospital fee, `p` = platform fee.

### Acceptance criteria

| # | Scenario | Tags | Expected |
|---|----------|------|----------|
| 1 | Itemized preview for a base delivery | `@US07 @BR7` | P = 40.00, 2 km × 1.50 → transport 3.00, hospital fee 4.00, platform fee 2.15, **total 49.15** |
| 2 | The refrigerated rate applies when refrigeration is required | `@US07 @BR7 @BR4` | "Insulin pen", P = 50.00, 3 km × 2.00 → transport 6.00, hospital fee 5.00, platform fee 2.80, **total 63.80** |
| 3 | The preview follows the cart | `@US07` | Removing a 10.00 € item → a new preview is computed (stateless endpoint) |
| 4 | The confirmed price is frozen on the order | `@US07 @BR7` | Order confirmed at 49.15; hospital changes base rate to 2.00 €/km → order still shows 49.15 |

> ⚠️ **Platform fee value:** the examples (2.15 = 5 % of 43; 2.80 = 5 % of 56) use a **5 % platform fee**. The BR7 table and `docker/init.sql` say **10 %**; US12's own scenario sets the platform percentage to 5 %, and US12's 10 % is marked as a *proposal*. The code reads the rate from `PlatformPricePolicy`; tests use 5 % to match the scenarios. Confirm with the team which value goes in the seed.

### Constraints from the Product Specs Report / Epics
- Persona: the preview shows parcel value, institution mileage rate (base vs refrigerated), institution fee over the parcel, and the platform fee over mileage **and** parcel value — four separate lines, as in `PricePreviewResponseDto`.
- Epic 7: no real payment integration or invoicing — the preview and the frozen cost are values only.
- **SLO1:** order creation p95 < 1 s — computing the cost inside `createParcel` must stay cheap (two policy lookups, no extra round trips).

---

## 2. Current state and gaps

**Already there:** `PricingService` (stubs `calculatePricePreview`, `computeDeliveryCost`), `PricingController` (`POST /api/pricing/preview`), `PricePreviewRequestDto/ResponseDto`, `DeliveryCost` (embedded in `Parcel` with every line), `InstancePricePolicy` (`baseKmFee`, `refrigeratedKmFee`, `parcelPercentFee` — per fleet), `PlatformPricePolicy` (`parcelPercentFee`, `mileagePercentFee` — via `fleet.platformManager`).

**Gaps:**
1. No calculation logic.
2. Percentages are stored as `10.0` (= 10 %) → divide by 100.
3. `float` loses precision → compute with `BigDecimal` (`RoundingMode.HALF_UP`, scale 2) and convert only at the end.
4. `createParcel` (US-06) does not freeze the `DeliveryCost` yet.
5. `ItemCreateDto.quantity` (added in US-06) must count towards `P`.

---

## 3. Implementation steps

### Step 1 — `PricingService.computeDeliveryCost(fleet, distanceKm, items, needsRefrigeration)`
- `P = Σ value × quantity`
- `r = needsRefrigeration ? refrigeratedKmFee : baseKmFee`
- `transport = round(d × r)`; `hospitalFee = round(P × i / 100)`; `platformFee = round(P × pParcel / 100 + transport × pMileage / 100)`; `total = P + transport + hospitalFee + platformFee`.
- Returns a `DeliveryCost` with every line and the applied percentages.
- Fleet without `InstancePricePolicy` or `PlatformPricePolicy` → `BusinessRuleViolationException("Pricing is not configured for this hospital")`.

### Step 2 — `calculatePricePreview(request)`
- Load `Fleet` (404), `needsRefrigeration = any(isTempSensitive)`, reuse `computeDeliveryCost`, map to `PricePreviewResponseDto` (`requiresRefrigeration` also serves the US-06 "Refrigerated transport required" message).

### Step 3 — Freeze the price on the order
- In `ParcelService.createParcel`: `parcel.setDeliveryCost(pricingService.computeDeliveryCost(...))` using `request.distanceKm`.
- `DeliveryCost` is `@Embedded` (a copy of the values), so later policy changes do not touch existing orders.

---

## 4. Tests (`@Requirement("TG-14")`)

### 4.1 Unit — `PricingServiceUS07Test`
- Scenario 1 (base) and scenario 2 (refrigerated) with exact values.
- `@ParameterizedTest` for half-up rounding (e.g. 0.125 → 0.13).
- Quantities count towards `P`.
- Missing policy → exception.

### 4.2 Integration — `PricingIntegrationTest` (`@SpringBootTest` + MockMvc, H2)
- `POST /api/pricing/preview` scenario 1 → JSON with 40.00 / 3.00 / 4.00 / 2.15 / 49.15.
- Scenario 3: two calls in a row (with and without the 10 € item) → different totals.
- Scenario 4: create an order, change `baseKmFee` to 2.00, read it again → total still 49.15.
- Unknown fleet → 404.

### 4.3 Acceptance — `features/us07_price_preview.feature` tagged `@US07 @BR7 @BR4`.

---

## 5. Planned commits
1. `TG-14 feat: compute itemized delivery cost (BR7)`
2. `TG-14 feat: implement price preview endpoint`
3. `TG-14 feat: freeze delivery cost on order creation`
4. `TG-14 test: add unit, integration and Cucumber tests for US07`
