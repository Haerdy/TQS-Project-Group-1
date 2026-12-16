import http from 'k6/http';
import { check } from 'k6';
import { BASE_URL, FLEET_ID, VUS, ITERATIONS_PER_VU, login, readHeaders } from './common.js';

export const options = {
  scenarios: {
    warmup: { executor: 'per-vu-iterations', exec: 'warmup', vus: VUS, iterations: 10, maxDuration: '25s' },
    robot_list: { executor: 'per-vu-iterations', startTime: '30s', vus: VUS, iterations: ITERATIONS_PER_VU, maxDuration: '2m' },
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
  http.get(`${BASE_URL}/api/robots/fleet/${encodeURIComponent(FLEET_ID)}`, {
    headers: readHeaders(data), tags: { name: 'WARM-UP GET /api/robots/fleet/{fleetId}' },
  });
}

export default function (data) {
  const response = http.get(`${BASE_URL}/api/robots/fleet/${encodeURIComponent(FLEET_ID)}`, {
    headers: readHeaders(data), tags: { name: 'GET /api/robots/fleet/{fleetId}', slo_pipeline: 'true' },
  });
  let robots;
  try { robots = response.json(); } catch { robots = null; }
  check(response, {
    'fleet robot list returns a valid list': (r) => r.status === 200 && Array.isArray(robots) && robots.every((robot) => robot && typeof robot.id === 'string' && typeof robot.status === 'string' && robot.fleetId === FLEET_ID),
  }, { slo_pipeline: 'true' });
}
