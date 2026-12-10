# TäheLaev frontend

A small React + Vite web UI for the TäheLaev backend.

## Run

1. Start the database and backend:

   ```bash
   docker compose up -d          # from the repository root
   cd Backend/tahelaev && ./mvnw spring-boot:run
   ```

2. Start the UI:

   ```bash
   cd Frontend
   npm install
   npm run dev                   # http://localhost:5173
   ```

Vite proxies `/api` to `http://localhost:8080`, so the backend needs no CORS setup.
To point at another backend, set `API_URL`, e.g. `API_URL=http://localhost:9090 npm run dev`.

## Screens

There is no login endpoint yet, so the login page lists the accounts seeded by
`docker/init.sql` (`src/seed.js`).

| Role | Screens | Stories |
| --- | --- | --- |
| Patient (End User) | New order with live price preview, My orders, track by code, order page with status and cancel | US06, US07, US08 |
| Hospital admin (System Admin) | Fleet (filter, register, lifecycle, pause/resume, delete), hospital orders, alerts | US03, US04, US11 |
| Platform admin | Hospitals (list and onboard), monthly revenue report | US01, US12 |

The UI only offers valid lifecycle transitions (BR6) and shows the cancel button
only before pickup (BR5). The server still enforces every rule.
Endpoints the backend has not implemented yet show "This feature is not available on the server yet."
