import http from 'k6/http';

export const BASE_URL = __ENV.BASE_URL || 'http://deti-tqs-18:18080';
export const FLEET_ID = __ENV.FLEET_ID || '22222222-2222-2222-2222-222222222222';
export const PARCEL_ID = __ENV.PARCEL_ID || '4';
export const EMAIL = __ENV.EMAIL || 'sysadmin2@email.com';
export const PASSWORD = __ENV.PASSWORD || 'password';

// Every pipeline check has a hard, deterministic cap: 10 VUs x 5 iterations.
export const VUS = 10;
export const ITERATIONS_PER_VU = 5;

export function login() {
  const response = http.post(`${BASE_URL}/api/auth/login`, JSON.stringify({ email: EMAIL, password: PASSWORD }), {
    headers: { 'Content-Type': 'application/json' },
    tags: { name: 'POST /api/auth/login' },
  });
  const cookie = (response.headers['Set-Cookie'] || '').match(/JSESSIONID=([^;]+)/);
  if (response.status !== 200 || !cookie) {
    throw new Error(`System-admin login failed with HTTP ${response.status}; verify backend availability and EMAIL/PASSWORD.`);
  }
  return { sessionCookie: cookie[1] };
}

// Warm the application and the endpoint-specific JVM/database/cache paths before
// measured iterations begin. These requests intentionally have no slo_pipeline
// tag, so they are excluded from the SLO thresholds.
export function warmUp(url, data, name, requests = 20) {
  const params = {
    headers: readHeaders(data),
    tags: { name: `WARM-UP ${name}` },
  };

  for (let request = 0; request < requests; request += 1) {
    const response = http.get(url, params);
    if (response.status !== 200) {
      throw new Error(`Warm-up request for ${name} failed with HTTP ${response.status}.`);
    }
  }
}

export function readHeaders(data) {
  return {
    Cookie: `JSESSIONID=${data.sessionCookie}`,
    'X-Fleet-Id': FLEET_ID,
    'X-User-Role': 'SYSTEM_ADMIN',
  };
}

export function isObject(value) {
  return value !== null && typeof value === 'object' && !Array.isArray(value);
}
