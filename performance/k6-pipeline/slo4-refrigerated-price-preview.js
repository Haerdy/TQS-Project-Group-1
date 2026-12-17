import http from 'k6/http';
import { check } from 'k6';
import { BASE_URL, FLEET_ID, VUS, ITERATIONS_PER_VU, login, readHeaders, isObject } from './common.js';

const PREVIEW_BODY = {
  fleetId: FLEET_ID,
  deliveryAddress: __ENV.DELIVERY_ADDRESS || 'Rua de São Martinho 88, Coimbra',
  distanceKm: 3,
  items: [{ name: 'Insulina Glargina 100 UI/ml', quantity: 1 }],
};

export const options = {
  scenarios: {
    refrigerated_price_preview: { executor: 'per-vu-iterations', vus: VUS, iterations: ITERATIONS_PER_VU, maxDuration: '2m' },
  },
  thresholds: {
    'http_req_duration{slo_measure:true}': ['p(95)<500'],
    'checks{slo_measure:true}': ['rate>0.99'],
  },
};

export function setup() {
  return login();
}

export default function (data) {
  const response = http.post(`${BASE_URL}/api/pricing/preview`, JSON.stringify(PREVIEW_BODY), {
    headers: { ...readHeaders(data), 'Content-Type': 'application/json' },
    tags: { name: 'POST /api/pricing/preview (refrigerated)', slo_measure: 'true' },
  });
  let preview;
  try { preview = response.json(); } catch { preview = null; }
  check(response, {
    'refrigerated pricing preview returns a valid quote': (r) => r.status === 200 && isObject(preview) && preview.requiresRefrigeration === true && Number.isFinite(preview.total) && preview.total >= 0 && Number.isFinite(preview.distanceKm),
  }, { slo_measure: 'true' });
}
