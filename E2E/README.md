# TäheLaev end-to-end tests

Browser tests of the web UI for the core use cases (practice T4), written as Gherkin scenarios and run with
Cucumber and [Playwright for Java](https://playwright.dev/java/). They live apart from the backend build, so they
do not run as part of the backend build, which uses an isolated PostgreSQL service. The CI workflow runs them on
pushes to `dev`, after deploying the dev stack and running its performance checks. E2E itself uses a separate,
run-specific Compose stack on the self-hosted runner, with its own database volume and `geocoder-stub/`; it does
not write test data to the shared dev database or send automated geocoding traffic to public Nominatim. The
workflow tears down the stack and volume even when a test step fails. Pull requests and pushes to other branches
do not run the dev performance or E2E jobs.

The self-hosted runner must have Chromium's Linux system libraries installed once by its administrator. CI only
downloads the Chromium browser (`install chromium`); it deliberately does not run Playwright's `--with-deps`,
which would invoke `sudo apt-get` and mutate the shared runner on every push.

## Run

1. From the repository root, start the stack on a fresh database (the scenarios rely on the data seeded by
   `docker/init.sql`). `docker-compose.e2e.yml` makes it a Compose project of its own, so its containers and
   database volume are separate from a development stack's:

   ```bash
   docker compose -p tahelaev-e2e -f docker-compose.yml -f E2E/docker-compose.e2e.yml up --build -d
   ```

   The frontend answers on http://localhost and proxies `/api` to the backend. Stop the development stack first
   if it is running: both use ports 80, 8080 and 5432 (or move one with `FRONTEND_PORT`, `BACKEND_PORT` and
   `POSTGRES_PORT`, and point `e2e.baseUrl` at the frontend). Afterwards, remove the test stack and its data with:

   ```bash
   docker compose -p tahelaev-e2e -f docker-compose.yml -f E2E/docker-compose.e2e.yml down -v
   ```

2. Run the suite from this folder:

   ```bash
   ./mvnw verify
   ```

   The first run downloads Chromium. Reports: `target/cucumber-e2e.html` and `target/cucumber-e2e.xml` (JUnit
   format, for Xray). A failed scenario has a screenshot of the page attached in the HTML report.

Options, as `-D` properties or environment variables:

| Property        | Environment     | Default            | Meaning                                       |
|-----------------|-----------------|--------------------|-----------------------------------------------|
| `e2e.baseUrl`   | `E2E_BASE_URL`  | `http://localhost` | where the frontend runs                       |
| `e2e.headless`  | `E2E_HEADLESS`  | `true`             | `false` opens a browser window                |
| `e2e.slowMo`    | `E2E_SLOW_MO`   | `0`                | milliseconds to wait before each action       |
| `e2e.password`  | `E2E_PASSWORD`  | `password`         | password of the demo accounts in `init.sql`   |

Watch a run: `./mvnw verify -De2e.headless=false -De2e.slowMo=500`. Run one feature:
`./mvnw verify -Dcucumber.features=src/test/resources/features/us06_place_order.feature`.

## How the tests are written

- **Arrange through the back door, act and assert through the front door.** Data a scenario needs but is not
  about (an order that already exists) is created through the REST API (`support/BackDoor`). What the scenario is
  about is done in the browser. A `Then` checks the browser for what the user must see and the API for what must
  have been stored.
- **Page objects** (`pages/`) hold the locators; the steps (`steps/`) read like the scenarios. Users sign in with
  the seeded demo accounts (`support/Persona`), through the form in `SignInPage`.
- **The back door signs in too.** The API needs a session and checks role and hospital (US02, BR10), so each
  call is made as the user allowed to make it: the patient places and reads her orders, her hospital's System
  Admin moves them on.
- **User-facing locators** (role, label, text) first, as a user or a screen reader finds the element.
- **No sleeps.** Playwright waits for elements, and its assertions retry until their timeout.
- **A stand-in for the geocoder.** The backend geocodes every destination with OpenStreetMap Nominatim to measure
  the route it prices (BR7). In the test stack it asks `geocoder-stub/` instead, an nginx with fixed answers, so a
  run sends no automated traffic to the public service and always measures the same routes: an address naming
  Coimbra is near Hospital Coimbra, one naming Porto is outside the delivery area, one naming Nowhere is not
  found, one naming Lourenço Peixinho is a little further from Hospital Aveiro than any other address, which lands
  near it.
- **Isolation.** Every scenario gets a new browser context (no signed-in persona or local storage carried over)
  and creates its own orders, identified by their tracking codes, so scenarios do not depend on their order.
  An order takes a robot as soon as it is placed (US09), so after every scenario `World` cancels (or delivers)
  the orders it left open and their robots are free again. Robots the scenarios register are named `E2E-…` and
  reused by later runs: one never activated is kept for the next scenario that needs one, one that was activated
  is taken out of service (or retired, once it raised an alert). So a run against a shared stack such as dev adds
  at most one robot. Hospitals and patients the scenarios create stay; for a clean slate, recreate the test stack
  (`down -v`, then `up`).
- **A fleet simulator may drive the robots.** Where one runs (TG-20), Hospital Aveiro's robots leave, ride and
  deliver on their own, so the scenarios never assume an order stays where they put it: `BackDoor.advanceTo`
  reports only the steps the simulator has not taken, and a scenario that must hold an order before pickup
  (cancellation, BR5) runs in Hospital Coimbra, whose robots are not simulated. A paused robot is watched for a few
  seconds to check that it really stopped (US11).
- **The server's word is not the expected value.** Prices are worked out by the tests from BR7 and the price
  policies seeded in `docker/init.sql` (`support/Br7`); only the route's length comes from the server. The pickup
  point must be the hospital's seeded pharmacy, and the revenue report must grow by exactly what the delivered
  order adds. A stack whose data drifted from the seed fails these checks on purpose.
- **Tags** link each scenario to its user story and business rules (`@US06`, `@BR4`, …) for Xray; every
  scenario here also carries `@e2e`.
