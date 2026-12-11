import http from 'k6/http';
import { check, sleep } from 'k6';
import { Trend } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://deti-tqs-18:8080';
const FLEET_ID = __ENV.FLEET_ID || '22222222-2222-2222-2222-222222222222';
const LOW_BATTERY_ROBOT_ID = __ENV.LOW_BATTERY_ROBOT_ID || '20202020-0002-0000-0000-000000000002';
const TEMP_ROBOT_ID = __ENV.TEMP_ROBOT_ID || '20202020-0004-0000-0000-000000000004';
const FAILURE_ROBOT_ID = __ENV.FAILURE_ROBOT_ID || '20202020-0003-0000-0000-000000000003';
const EMAIL = __ENV.EMAIL || 'sysadmin2@email.com';
const PASSWORD = __ENV.PASSWORD || 'password';
const alertAvailability = new Trend('alert_availability_ms', true);
const cases = [
  { name: 'low_battery', robot: LOW_BATTERY_ROBOT_ID, trigger: (id, params) => http.post(`${BASE_URL}/api/robots/${id}/telemetry`, JSON.stringify({ battery: 10 }), { headers: { ...jsonHeaders.headers, ...params.headers } }) },
  { name: 'temperature_out_of_range', robot: TEMP_ROBOT_ID, trigger: (id, params) => http.post(`${BASE_URL}/api/robots/${id}/telemetry`, JSON.stringify({ currentTempC: 20 }), { headers: { ...jsonHeaders.headers, ...params.headers } }) },
  { name: 'robot_failure', robot: FAILURE_ROBOT_ID, trigger: (id, params) => http.post(`${BASE_URL}/api/simulation/robots/${id}/malfunction?reason=SLO4%20alert%20test`, null, params) },
];
const jsonHeaders = { headers: { 'Content-Type': 'application/json' } };

export const options = {
  scenarios: { alert_checks: { executor: 'per-vu-iterations', vus: 1, iterations: 3, maxDuration: __ENV.MAX_DURATION || '2m' } },
  thresholds: { alert_availability_ms: ['p(95)<5000'] },
};

function alertExists(response, robotId, type) {
  if (response.status !== 200) return false;
  let alerts;
  try { alerts = response.json(); } catch { return false; }
  return Array.isArray(alerts) && alerts.some((a) => a.robotId === robotId && a.type === type);
}

export function setup() {
  const login = http.post(`${BASE_URL}/api/auth/login`, JSON.stringify({ email: EMAIL, password: PASSWORD }), {
    headers: { 'Content-Type': 'application/json' }, tags: { name: 'POST /api/auth/login' },
  });
  const cookie = (login.headers['Set-Cookie'] || '').match(/JSESSIONID=([^;]+)/);
  if (login.status !== 200 || !cookie) throw new Error(`Login failed with HTTP ${login.status}; verify backend availability and EMAIL/PASSWORD for a SYSTEM_ADMIN account.`);
  return { sessionCookie: cookie[1] };
}

export default function (data) {
  const scenario = cases[__ITER];
  if (!scenario.robot) throw new Error(`Set ${scenario.name === 'low_battery' ? 'LOW_BATTERY_ROBOT_ID' : scenario.name === 'temperature_out_of_range' ? 'TEMP_ROBOT_ID' : 'FAILURE_ROBOT_ID'} to a suitable robot UUID.`);
  if ([LOW_BATTERY_ROBOT_ID, TEMP_ROBOT_ID, FAILURE_ROBOT_ID].some((id, index, ids) => id && ids.indexOf(id) !== index)) {
    throw new Error('Use three distinct robot IDs; each injected condition can alter robot state.');
  }
  // IDs must refer to distinct robots; a triggered fault can change robot state and is not reset here.
  const started = Date.now();
  const trigger = scenario.trigger(scenario.robot, { headers: { Cookie: `JSESSIONID=${data.sessionCookie}` } });
  if (trigger.status < 200 || trigger.status >= 300) {
    check(trigger, { [`${scenario.name} condition accepted`]: (r) => r.status >= 200 && r.status < 300 });
    throw new Error(`${scenario.name} trigger failed with HTTP ${trigger.status}; verify the robot is suitable (temperature test requires a refrigerated robot).`);
  }
  const expectedType = scenario.name === 'low_battery' ? 'LOW_BATTERY' : scenario.name === 'temperature_out_of_range' ? 'TEMP_OUT_OF_RANGE' : 'ROBOT_FAILURE';
  let found = false;
  while (!found && Date.now() - started < 5000) {
    const response = http.get(`${BASE_URL}/api/alerts/fleet/${FLEET_ID}?unacknowledgedOnly=true`, {
      headers: { 'X-Fleet-Id': FLEET_ID, 'X-User-Role': 'SYSTEM_ADMIN', Cookie: `JSESSIONID=${data.sessionCookie}` }, tags: { name: 'GET /api/alerts/fleet/{fleetId}' },
    });
    found = alertExists(response, scenario.robot, expectedType);
    if (!found) sleep(0.2);
  }
  alertAvailability.add(Date.now() - started, { condition: scenario.name });
  check(found, { [`${scenario.name} alert available within 5s`]: (value) => value });
}
