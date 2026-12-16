import http from 'k6/http';
import { check } from 'k6';
import { BASE_URL, PARCEL_ID, VUS, ITERATIONS_PER_VU, login, readHeaders, isObject, warmUp } from './common.js';

export const options = {
  scenarios: { order_detail: { executor: 'per-vu-iterations', vus: VUS, iterations: ITERATIONS_PER_VU, maxDuration: '2m' } },
  thresholds: {
    'http_req_duration{slo_pipeline:true}': ['p(95)<500'],
    'checks{slo_pipeline:true}': ['rate>0.99'],
  },
};

export function setup() {
  const data = login();
  warmUp(`${BASE_URL}/api/parcels/${encodeURIComponent(PARCEL_ID)}`, data, 'GET /api/parcels/{id}');
  return data;
}

export default function (data) {
  const response = http.get(`${BASE_URL}/api/parcels/${encodeURIComponent(PARCEL_ID)}`, {
    headers: readHeaders(data), tags: { name: 'GET /api/parcels/{id}', slo_pipeline: 'true' },
  });
  let order;
  try { order = response.json(); } catch { order = null; }
  check(response, {
    'order detail returns a valid order': (r) => r.status === 200 && isObject(order) && String(order.id) === String(PARCEL_ID) && typeof order.status === 'string' && order.status.length > 0,
  }, { slo_pipeline: 'true' });
}
