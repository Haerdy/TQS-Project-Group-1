import http from 'k6/http';
import { check } from 'k6';
import { Counter, Rate } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://deti-tqs-18:8080';
const FLEET_ID = __ENV.FLEET_ID || '22222222-2222-2222-2222-222222222222';
const USER_ID = __ENV.USER_ID || 'eeeeeeee-eeee-eeee-eeee-eeeeeeeeeee5';
const EMAIL = __ENV.EMAIL || 'enduser5@email.com';
const PASSWORD = __ENV.PASSWORD || 'password';
const unexpectedServerErrors = new Rate('unexpected_server_error_rate');
const unexpectedNonSuccess = new Counter('unexpected_non_success_responses');

export const options = {
  scenarios: { order_creation: { executor: 'constant-vus', vus: 20, duration: __ENV.DURATION || '2m' } },
  thresholds: {
    'http_req_duration{name:POST /api/parcels}': ['p(95)<1000'],
    unexpected_server_error_rate: ['rate<0.01'],
    unexpected_non_success_responses: ['count==0'],
  },
};

export function setup() {
  const login = http.post(`${BASE_URL}/api/auth/login`, JSON.stringify({ email: EMAIL, password: PASSWORD }), {
    headers: { 'Content-Type': 'application/json' }, tags: { name: 'POST /api/auth/login' },
  });
  const cookie = (login.headers['Set-Cookie'] || '').match(/JSESSIONID=([^;]+)/);
  if (login.status !== 200 || !cookie) throw new Error('Login failed; set EMAIL/PASSWORD to a seeded or valid END_USER account.');
  return { sessionCookie: cookie[1] };
}

export default function (data) {
  const payload = JSON.stringify({
    endUserId: USER_ID,
    fleetId: FLEET_ID,
    pickupAddress: 'SLO test pickup',
    deliveryAddress: `SLO test delivery ${__VU}-${__ITER}`,
    size: 'M',
    isUrgent: false,
    distanceKm: 2,
    items: [{ name: `SLO test medicine ${__VU}-${__ITER}`, value: 3.5, iva: 6, weight: 0.1, quantity: 1, isTempSensitive: false }],
  });
  const response = http.post(`${BASE_URL}/api/parcels`, payload, {
    headers: { 'Content-Type': 'application/json', Cookie: `JSESSIONID=${data.sessionCookie}` }, tags: { name: 'POST /api/parcels' },
  });
  const serverError = response.status >= 500;
  // 4xx validation/business-rule outcomes are expected exclusions; 3xx/other non-2xx are not.
  if (response.status < 400 || response.status >= 500) unexpectedServerErrors.add(serverError);
  if (response.status < 200 || response.status >= 300) {
    if (response.status < 400 || response.status >= 500) unexpectedNonSuccess.add(1);
  }
  check(response, {
    'order accepted (201)': (r) => r.status === 201,
    'response contains an order id': (r) => r.status !== 201 || Number.isFinite(Number(r.json('id'))),
  });
}
