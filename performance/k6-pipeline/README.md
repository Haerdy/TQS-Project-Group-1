# Repeatable post-deploy k6 SLO checks

These scripts are intended for a routine post-deploy pipeline against a persistent environment. They issue **GET requests only** after logging in; they do not create orders, change statuses or telemetry, trigger faults, or acknowledge alerts.

Each script runs with a fixed maximum of 10 virtual users and 5 iterations per VU (50 measured endpoint requests). This is a bounded post-deploy smoke/SLO profile, not a capacity benchmark. The default order and fleet IDs, admin account, and `BASE_URL` match the existing `performance/k6` scripts. Override `BASE_URL`, `FLEET_ID`, `PARCEL_ID`, `EMAIL`, or `PASSWORD` with environment variables when targeting another deployment/fixture set. Keep the configured order ID valid and visible to the system-admin account.

All checks require p95 endpoint response time below 750 ms and a check success rate above 99%. The higher latency threshold accounts for the slower response times observed when these checks run in the pipeline compared with local runs. Empty fleet order, robot, or alert lists are valid; returned entries are checked for the fields supplied by the corresponding project DTOs.

Run an individual check from the repository root, for example:

```sh
k6 run performance/k6-pipeline/slo1-order-detail.js
```

On pushes to `dev`, the GitHub Actions workflow runs these three checks against `http://deti-tqs-18:18080` after deployment. The check runs on a self-hosted runner so it can reach the dev environment, and any failed check makes the workflow fail. The order-detail, robot-list, and alert checks can also be run manually from the repository root (the first failing SLO stops the step):

```sh
for script in performance/k6-pipeline/slo1-order-detail.js performance/k6-pipeline/slo3-robot-list.js performance/k6-pipeline/slo5-fleet-alerts.js; do
  k6 run "$script" || exit $?
done
```

The scripts cover order detail, fleet robot list, and unacknowledged fleet alerts. Login requests are made once in k6 `setup` and are not included in the endpoint latency threshold.
