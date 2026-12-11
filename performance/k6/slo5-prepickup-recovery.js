import http from 'k6/http';
import { check, sleep } from 'k6';
import { Rate, Trend } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://deti-tqs-18:8080';
const PARCEL_IDS = (__ENV.PARCEL_IDS || '').split(',').map((v) => v.trim()).filter(Boolean);
const ROBOT_IDS = (__ENV.ROBOT_IDS || '').split(',').map((v) => v.trim()).filter(Boolean);
const EMAIL = __ENV.EMAIL || 'sysadmin2@email.com';
const PASSWORD = __ENV.PASSWORD || 'password';
const CUSTOMER_EMAIL = __ENV.CUSTOMER_EMAIL || 'enduser5@email.com';
const CUSTOMER_PASSWORD = __ENV.CUSTOMER_PASSWORD || 'password';
const FLEET_ID = __ENV.FLEET_ID || '22222222-2222-2222-2222-222222222222';
const CUSTOMER_ID = __ENV.CUSTOMER_ID || 'eeeeeeee-eeee-eeee-eeee-eeeeeeeeeee5';
const recoveredWithinFiveSeconds = new Rate('prepickup_recovered_within_5s');
const recoveryTime = new Trend('prepickup_recovery_ms', true);

export const options = {
  scenarios: { injected_failures: { executor: 'per-vu-iterations', vus: 1, iterations: 1, maxDuration: __ENV.MAX_DURATION || '5m' } },
  thresholds: { prepickup_recovered_within_5s: ['rate>=0.95'] },
};

export function setup() {
  const login = http.post(`${BASE_URL}/api/auth/login`, JSON.stringify({ email: EMAIL, password: PASSWORD }), {
    headers: { 'Content-Type': 'application/json' }, tags: { name: 'POST /api/auth/login' },
  });
  const cookie = (login.headers['Set-Cookie'] || '').match(/JSESSIONID=([^;]+)/);
  if (login.status !== 200 || !cookie) throw new Error(`System-admin login failed with HTTP ${login.status}; verify backend availability and EMAIL/PASSWORD.`);
  let customerCookie;
  if (!PARCEL_IDS.length && !ROBOT_IDS.length) {
    const customerLogin = http.post(`${BASE_URL}/api/auth/login`, JSON.stringify({ email: CUSTOMER_EMAIL, password: CUSTOMER_PASSWORD }), {
      headers: { 'Content-Type': 'application/json' }, tags: { name: 'POST /api/auth/login' },
    });
    const customerSession = (customerLogin.headers['Set-Cookie'] || '').match(/JSESSIONID=([^;]+)/);
    if (customerLogin.status !== 200 || !customerSession) throw new Error(`Customer login failed with HTTP ${customerLogin.status}; verify backend availability and CUSTOMER_EMAIL/CUSTOMER_PASSWORD.`);
    customerCookie = customerSession[1];
  }
  return { sessionCookie: cookie[1], customerCookie };
}

export default function (data) {
  let pairs;
  if (PARCEL_IDS.length || ROBOT_IDS.length) {
    if (!PARCEL_IDS.length || PARCEL_IDS.length !== ROBOT_IDS.length) {
      throw new Error('Set matching comma-separated PARCEL_IDS and ROBOT_IDS. Each pair must be a distinct ASSIGNED order and its currently assigned robot.');
    }
    pairs = PARCEL_IDS.map((parcelId, index) => ({ parcelId, robotId: ROBOT_IDS[index] }));
  } else {
    // The seed has no order for enduser5; create a disposable one, then dispatch it for this test.
    const create = http.post(`${BASE_URL}/api/parcels`, JSON.stringify({
      endUserId: CUSTOMER_ID, fleetId: FLEET_ID, pickupAddress: 'SLO 5 test pickup',
      deliveryAddress: `SLO 5 recovery test ${Date.now()}`, size: 'M', isUrgent: false, distanceKm: 2,
      items: [{ name: 'SLO recovery test item', value: 3.5, iva: 6, weight: 0.1, quantity: 1, isTempSensitive: false }],
    }), { headers: { 'Content-Type': 'application/json', Cookie: `JSESSIONID=${data.customerCookie}` } });
    if (create.status !== 201) throw new Error(`Could not create enduser5 test order (HTTP ${create.status}): ${create.body}`);
    const created = create.json();
    const dispatch = http.post(`${BASE_URL}/api/parcels/${encodeURIComponent(created.id)}/dispatch`, null, {
      headers: { Cookie: `JSESSIONID=${data.sessionCookie}` },
    });
    if (dispatch.status !== 200) throw new Error(`Could not dispatch SLO 5 test order ${created.id} (HTTP ${dispatch.status}): ${dispatch.body}`);
    const assigned = dispatch.json();
    if (assigned.status !== 'ASSIGNED' || !assigned.robotId) throw new Error(`SLO 5 test order ${created.id} was not assigned to a robot.`);
    pairs = [{ parcelId: String(assigned.id), robotId: assigned.robotId }];
  }
  let successes = 0;
  for (const { parcelId, robotId } of pairs) {
    const initial = http.get(`${BASE_URL}/api/parcels/${encodeURIComponent(parcelId)}`, {
      headers: { Cookie: `JSESSIONID=${data.sessionCookie}` }, tags: { name: 'GET /api/parcels/{id}' },
    });
    let before;
    try { before = initial.json(); } catch { before = null; }
    if (initial.status !== 200 || !before || before.status !== 'ASSIGNED' || before.robotId !== robotId) {
      check(false, { [`pair ${parcelId} starts ASSIGNED to robot ${robotId}`]: () => false });
      throw new Error(`Order ${parcelId} must be ASSIGNED to ${robotId} before the fault is injected.`);
    }

    const injectedAt = Date.now();
    const injection = http.post(`${BASE_URL}/api/simulation/robots/${encodeURIComponent(robotId)}/malfunction?reason=SLO5%20recovery%20test`, null, { headers: { Cookie: `JSESSIONID=${data.sessionCookie}` } });
    if (injection.status < 200 || injection.status >= 300) {
      check(injection, { [`failure injected for ${robotId}`]: (r) => r.status >= 200 && r.status < 300 });
      throw new Error(`Failure injection for robot ${robotId} failed with HTTP ${injection.status}.`);
    }

    let recovered = false;
    let elapsed = 0;
    while (Date.now() - injectedAt < 5000) {
      const response = http.get(`${BASE_URL}/api/parcels/${encodeURIComponent(parcelId)}`, {
        headers: { Cookie: `JSESSIONID=${data.sessionCookie}` },
        tags: { name: 'GET /api/parcels/{id}' }, timeout: '1s',
      });
      elapsed = Date.now() - injectedAt;
      try {
        const order = response.json();
        recovered = response.status === 200 && (order.status === 'CREATED' || (order.status === 'ASSIGNED' && order.robotId && order.robotId !== robotId));
      } catch { recovered = false; }
      if (recovered) break;
      if (!recovered) sleep(0.1);
    }
    recoveredWithinFiveSeconds.add(recovered);
    recoveryTime.add(elapsed, { recovered: String(recovered) });
    if (recovered) successes += 1;
    check(recovered, { [`order ${parcelId} recovered within 5s`]: (value) => value });
  }
  check(successes / pairs.length, { 'at least 95% of injected failures recovered': (rate) => rate >= 0.95 });
}
