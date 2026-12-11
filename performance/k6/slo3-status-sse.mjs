// Native Node.js SSE integration scenario (k6's HTTP API buffers streaming responses).
// Requires a parcel currently in ASSIGNED status; the scenario commits IN_TRANSIT once.
import { performance } from 'node:perf_hooks';

const BASE_URL = process.env.BASE_URL || 'http://deti-tqs-18:8080';
const PROVIDED_PARCEL_ID = process.env.PARCEL_ID;
const EMAIL = process.env.EMAIL || 'sysadmin2@email.com';
const PASSWORD = process.env.PASSWORD || 'password';
const CUSTOMER_EMAIL = process.env.CUSTOMER_EMAIL || 'enduser5@email.com';
const CUSTOMER_PASSWORD = process.env.CUSTOMER_PASSWORD || 'password';
const CUSTOMER_ID = process.env.CUSTOMER_ID || 'eeeeeeee-eeee-eeee-eeee-eeeeeeeeeee5';
const FLEET_ID = process.env.FLEET_ID || '22222222-2222-2222-2222-222222222222';
const STREAMS = Number(process.env.STREAMS || 20);
const TIMEOUT_MS = Number(process.env.TIMEOUT_MS || 10000);
// ParcelStatusChangeDto.changedAt is a zone-less LocalDateTime. Set this to the JVM's zone offset when not UTC.
const CHANGED_AT_OFFSET = process.env.CHANGED_AT_OFFSET || 'Z';

if (!Number.isInteger(STREAMS) || STREAMS !== 20) throw new Error('SLO 3 requires exactly 20 concurrent streams (STREAMS=20).');
globalThis.slo3Results = [];

const login = await fetch(`${BASE_URL}/api/auth/login`, {
  method: 'POST', headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ email: EMAIL, password: PASSWORD }),
});
const sessionCookie = (login.headers.get('set-cookie') || '').match(/JSESSIONID=([^;]+)/)?.[1];
if (!login.ok || !sessionCookie) throw new Error(`System-admin login failed with HTTP ${login.status}; session cookie present=${Boolean(sessionCookie)}.`);

let parcelId = PROVIDED_PARCEL_ID;
if (!parcelId) {
  const customerLogin = await fetch(`${BASE_URL}/api/auth/login`, {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email: CUSTOMER_EMAIL, password: CUSTOMER_PASSWORD }),
  });
  const customerCookie = (customerLogin.headers.get('set-cookie') || '').match(/JSESSIONID=([^;]+)/)?.[1];
  if (!customerLogin.ok || !customerCookie) throw new Error(`Customer login failed with HTTP ${customerLogin.status}; session cookie present=${Boolean(customerCookie)}.`);
  const createdResponse = await fetch(`${BASE_URL}/api/parcels`, {
    method: 'POST', headers: { 'Content-Type': 'application/json', Cookie: `JSESSIONID=${customerCookie}` },
    body: JSON.stringify({
      endUserId: CUSTOMER_ID, fleetId: FLEET_ID, pickupAddress: 'SLO 3 test pickup',
      deliveryAddress: `SLO 3 SSE test ${Date.now()}`, size: 'M', isUrgent: false, distanceKm: 2,
      items: [{ name: 'SLO SSE test item', value: 3.5, iva: 6, weight: 0.1, quantity: 1, isTempSensitive: false }],
    }),
  });
  if (createdResponse.status !== 201) throw new Error(`Could not create SLO 3 test order (HTTP ${createdResponse.status}): ${await createdResponse.text()}`);
  const created = await createdResponse.json();
  const dispatchResponse = await fetch(`${BASE_URL}/api/parcels/${created.id}/dispatch`, {
    method: 'POST', headers: { Cookie: `JSESSIONID=${sessionCookie}` },
  });
  if (!dispatchResponse.ok) throw new Error(`Could not dispatch SLO 3 test order ${created.id} (HTTP ${dispatchResponse.status}): ${await dispatchResponse.text()}`);
  const assigned = await dispatchResponse.json();
  if (assigned.status !== 'ASSIGNED') throw new Error(`SLO 3 test order ${created.id} did not reach ASSIGNED status.`);
  parcelId = String(assigned.id);
}

function parseSse(response, onEvent) {
  const reader = response.body.getReader();
  const decoder = new TextDecoder();
  let buffer = '';
  return (async () => {
    while (true) {
      const { value, done } = await reader.read();
      if (done) throw new Error('SSE stream closed before receiving a status event');
      buffer += decoder.decode(value, { stream: true }).replace(/\r\n/g, '\n');
      let boundary;
      while ((boundary = buffer.indexOf('\n\n')) >= 0) {
        const block = buffer.slice(0, boundary);
        buffer = buffer.slice(boundary + 2);
        let eventName = 'message';
        let data = '';
        for (const line of block.split('\n')) {
          if (line.startsWith('event:')) eventName = line.slice(6).trim();
          if (line.startsWith('data:')) data += line.slice(5).trim();
        }
        if (data && onEvent(eventName, data)) {
          await reader.cancel();
          return;
        }
      }
    }
  })();
}

const controller = new AbortController();
const timeout = setTimeout(() => controller.abort(new Error('SSE scenario timed out')), TIMEOUT_MS);
let readyCount = 0;
let signalStreamsReady;
const allStreamsReady = new Promise((resolve) => { signalStreamsReady = resolve; });
const streams = Array.from({ length: STREAMS }, async (_, index) => {
  const response = await fetch(`${BASE_URL}/api/parcels/${encodeURIComponent(parcelId)}/events`, {
    headers: { Accept: 'text/event-stream', Cookie: `JSESSIONID=${sessionCookie}` }, signal: controller.signal,
  });
  if (!response.ok) throw new Error(`Stream ${index + 1} returned HTTP ${response.status}`);
  readyCount += 1;
  if (readyCount === STREAMS) signalStreamsReady();
  return parseSse(response, (name, data) => {
    if (name !== 'status') return false;
    let change;
    try { change = JSON.parse(data); } catch { return false; }
    if (change.status !== 'IN_TRANSIT' || !change.changedAt) return false;
    const changedAt = new Date(`${change.changedAt}${/[zZ]|[+-]\d\d:\d\d$/.test(change.changedAt) ? '' : CHANGED_AT_OFFSET}`).getTime();
    if (!Number.isFinite(changedAt)) throw new Error(`Unparseable changedAt: ${change.changedAt}`);
    if (!globalThis.slo3Results.some((result) => result.streamIndex === index + 1)) {
      globalThis.slo3Results.push({ latencyMs: Date.now() - changedAt, streamIndex: index + 1, changedAt });
    }
    return true;
  });
});

try {
  await Promise.race([allStreamsReady, new Promise((_, reject) => setTimeout(() => reject(new Error('Not all 20 SSE subscriptions opened in time.')), TIMEOUT_MS))]);
  await new Promise((resolve) => setTimeout(resolve, Number(process.env.SUBSCRIBE_WAIT_MS || 250)));
  const update = await fetch(`${BASE_URL}/api/parcels/${encodeURIComponent(parcelId)}/status`, {
    method: 'PATCH', headers: { 'Content-Type': 'application/json', Cookie: `JSESSIONID=${sessionCookie}` }, body: JSON.stringify({ status: 'IN_TRANSIT' }),
  });
  if (!update.ok) throw new Error(`Status change failed for order ${parcelId} with HTTP ${update.status}: ${await update.text()}`);
  const deadline = performance.now() + TIMEOUT_MS;
  while (globalThis.slo3Results.length < STREAMS && performance.now() < deadline) await new Promise((resolve) => setTimeout(resolve, 25));
  if (globalThis.slo3Results.length !== STREAMS) throw new Error(`Received ${globalThis.slo3Results.length}/${STREAMS} matching SSE events for order ${parcelId} before timeout.`);
  const latencies = globalThis.slo3Results.map((result) => result.latencyMs).sort((a, b) => a - b);
  const p95 = latencies[Math.ceil(0.95 * latencies.length) - 1];
  console.log(JSON.stringify({ slo: 3, parcelId, streams: STREAMS, status: 'IN_TRANSIT', eventReceiptLatencyMs: latencies, p95Ms: p95, targetMs: 2000, passed: p95 < 2000 }));
  if (p95 >= 2000) process.exitCode = 1;
} finally {
  clearTimeout(timeout);
  controller.abort();
  await Promise.allSettled(streams);
}
