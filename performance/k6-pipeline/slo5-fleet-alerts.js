import http from 'k6/http';
import { check } from 'k6';
import { BASE_URL, FLEET_ID, VUS, ITERATIONS_PER_VU, login, readHeaders } from './common.js';

export const options = {
  scenarios: {
    warmup: { executor: 'per-vu-iterations', exec: 'warmup', vus: VUS, iterations: 10, maxDuration: '25s' },
    fleet_alerts: { executor: 'per-vu-iterations', startTime: '30s', vus: VUS, iterations: ITERATIONS_PER_VU, maxDuration: '2m' },
  },
  thresholds: {
    'http_req_duration{slo_pipeline:true}': ['p(95)<500'],
    'checks{slo_pipeline:true}': ['rate>0.99'],
  },
};

export function setup() {
  return login();
}

export function warmup(data) {
  http.get(`${BASE_URL}/api/alerts/fleet/${encodeURIComponent(FLEET_ID)}?unacknowledgedOnly=true`, {
    headers: readHeaders(data), tags: { name: 'WARM-UP GET /api/alerts/fleet/{fleetId}' },
  });
}

export default function (data) {
  const response = http.get(`${BASE_URL}/api/alerts/fleet/${encodeURIComponent(FLEET_ID)}?unacknowledgedOnly=true`, {
    headers: readHeaders(data), tags: { name: 'GET /api/alerts/fleet/{fleetId}', slo_pipeline: 'true' },
  });
  let alerts;
  try { alerts = response.json(); } catch { alerts = null; }
  check(response, {
    'fleet alerts returns a valid list': (r) => r.status === 200 && Array.isArray(alerts) && alerts.every((alert) => alert && typeof alert.id === 'string' && typeof alert.type === 'string' && alert.fleetId === FLEET_ID),
  }, { slo_pipeline: 'true' });
}
