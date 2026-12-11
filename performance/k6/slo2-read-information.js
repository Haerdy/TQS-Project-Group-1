import http from 'k6/http';
import { check, group } from 'k6';

const BASE_URL = __ENV.BASE_URL || 'http://deti-tqs-18:8080';
const FLEET_ID = __ENV.FLEET_ID || '22222222-2222-2222-2222-222222222222';
const PARCEL_ID = __ENV.PARCEL_ID || '4';
const EMAIL = __ENV.EMAIL || 'sysadmin2@email.com';
const PASSWORD = __ENV.PASSWORD || 'password';

export const options = {
  scenarios: { fleet_reads: { executor: 'constant-vus', vus: 20, duration: __ENV.DURATION || '2m' } },
  thresholds: { 'http_req_duration{slo2_read:true}': ['p(95)<500'], checks: ['rate>0.99'] },
};

export function setup() {
  const login = http.post(`${BASE_URL}/api/auth/login`, JSON.stringify({ email: EMAIL, password: PASSWORD }), {
    headers: { 'Content-Type': 'application/json' }, tags: { name: 'POST /api/auth/login' },
  });
  const cookie = (login.headers['Set-Cookie'] || '').match(/JSESSIONID=([^;]+)/);
  if (login.status !== 200 || !cookie) throw new Error(`Login failed with HTTP ${login.status}; verify backend availability and EMAIL/PASSWORD for a SYSTEM_ADMIN account.`);
  return { sessionCookie: cookie[1] };
}

function read(path, name, headers = {}) {
  const response = http.get(`${BASE_URL}${path}`, {
    headers, tags: { name, slo2_read: 'true' },
  });
  check(response, { [`${name} returns 200`]: (r) => r.status === 200 });
}

export default function (data) {
  group('SLO 2 order and fleet reads', () => {
    const auth = { Cookie: `JSESSIONID=${data.sessionCookie}` };
    read(`/api/parcels/${encodeURIComponent(PARCEL_ID)}`, 'GET /api/parcels/{id}', auth);
    read(`/api/parcels/fleet/${FLEET_ID}`, 'GET /api/parcels/fleet/{fleetId}', auth);
    read(`/api/robots/fleet/${FLEET_ID}`, 'GET /api/robots/fleet/{fleetId}', auth);
    read(`/api/fleets/${FLEET_ID}/dashboard`, 'GET /api/fleets/{fleetId}/dashboard', auth);
  });
}
