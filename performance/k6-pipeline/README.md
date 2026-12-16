# Repeatable post-deploy k6 SLO checks

These scripts are intended for a routine post-deploy pipeline against a persistent environment. They issue **GET requests only** after logging in; they do not create orders, change statuses or telemetry, trigger faults, or acknowledge alerts.

Each pipeline script runs with a fixed maximum of 10 virtual users and 5 iterations per VU (50 measured endpoint requests). This is a bounded post-deploy smoke/SLO profile, not a capacity benchmark. The default order and fleet IDs, admin account, and `BASE_URL` match the existing `performance/k6` scripts. Override `BASE_URL`, `FLEET_ID`, `PARCEL_ID`, `EMAIL`, or `PASSWORD` with environment variables when targeting another deployment/fixture set. Keep the configured order ID valid and visible to the system-admin account. The separate SLO2 and SLO4 scripts exercise standard and refrigerated pricing-preview POSTs; they are not included in the read-only pipeline.

All checks require p95 endpoint response time below 500 ms and a check success rate above 99%. Each script runs a warm-up scenario capped at 25 seconds with 10 VUs × 10 requests to its endpoint; the measured scenario starts at 30 seconds, ensuring the scenarios cannot overlap. Warm-up requests are untagged and excluded from the `slo_pipeline` thresholds. Empty fleet order, robot, or alert lists are valid; returned entries are checked for the fields supplied by the corresponding project DTOs.

Run an individual check from the repository root, for example:

```sh
k6 run performance/k6-pipeline/slo1-order-detail.js
```

On pushes to `dev`, the GitHub Actions workflow runs these three checks against `http://deti-tqs-18:18080` after deployment. The check runs on a self-hosted runner so it can reach the dev environment. All three checks run even if an earlier check fails, and any failed check makes the workflow fail. The order-detail, robot-list, and alert checks can also be run manually from the repository root; the command runs every check and returns a failing status if any check fails:

```sh
status=0
for script in performance/k6-pipeline/slo1-order-detail.js performance/k6-pipeline/slo3-robot-list.js performance/k6-pipeline/slo5-fleet-alerts.js; do
  k6 run "$script" || status=1
done
exit "$status"
```

The scripts cover order detail, fleet robot list, and unacknowledged fleet alerts. Login requests are made once in k6 `setup` and are not included in the endpoint latency threshold. Warm-up requests use a separate scenario without the `slo_pipeline` tag, so neither login nor warm-up latency contributes to the SLO threshold.
