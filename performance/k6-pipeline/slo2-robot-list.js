import http from 'k6/http';
import { check } from 'k6';
import { BASE_URL, FLEET_ID, VUS, ITERATIONS_PER_VU, login, readHeaders, warmUp } from './common.js';

export const options = {
  scenarios: { robot_list: { executor: 'per-vu-iterations', vus: VUS, iterations: ITERATIONS_PER_VU, maxDuration: '2m' } },
  thresholds: {
    'http_req_duration{slo_pipeline:true}': ['p(95)<500'],
    'checks{slo_pipeline:true}': ['rate>0.99'],
  },
};

export function setup() {
  const data = login();
  warmUp(`${BASE_URL}/api/robots/fleet/${encodeURIComponent(FLEET_ID)}`, data, 'GET /api/robots/fleet/{fleetId}');
  return data;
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
