// Native Node.js SSE integration scenario (k6's HTTP API buffers streaming responses).
// Requires a parcel currently in ASSIGNED status; the scenario commits IN_TRANSIT once.
import { performance } from 'node:perf_hooks';

const BASE_URL = process.env.BASE_URL || 'http://deti-tqs-18:8080';
const PARCEL_ID = process.env.PARCEL_ID || '4';
const EMAIL = process.env.EMAIL || 'sysadmin2@email.com';
const PASSWORD = process.env.PASSWORD || 'password';
const STREAMS = Number(process.env.STREAMS || 20);
const TIMEOUT_MS = Number(process.env.TIMEOUT_MS || 10000);
const RAMP_BATCH_SIZE = Number(process.env.RAMP_BATCH_SIZE || 2);
const RAMP_DELAY_MS = Number(process.env.RAMP_DELAY_MS || 200);
const ALLOW_SLO3_LOAD = process.env.ALLOW_SLO3_LOAD === 'true';
// ParcelStatusChangeDto.changedAt is a zone-less LocalDateTime. Set this to the JVM's zone offset when not UTC.
const CHANGED_AT_OFFSET = process.env.CHANGED_AT_OFFSET || 'Z';

if (!Number.isInteger(STREAMS) || STREAMS !== 20) throw new Error('SLO 3 requires exactly 20 concurrent streams (STREAMS=20).');
if (!Number.isInteger(RAMP_BATCH_SIZE) || RAMP_BATCH_SIZE < 1 || RAMP_BATCH_SIZE > STREAMS) throw new Error('RAMP_BATCH_SIZE must be an integer from 1 to 20.');
if (!ALLOW_SLO3_LOAD) throw new Error('This test opens 20 long-lived streams and changes the order to IN_TRANSIT. Set ALLOW_SLO3_LOAD=true only for an isolated test backend and disposable ASSIGNED order.');
const results = [];

const login = await fetch(`${BASE_URL}/api/auth/login`, {
  method: 'POST', headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify({ email: EMAIL, password: PASSWORD }),
});
const sessionCookie = (login.headers.get('set-cookie') || '').match(/JSESSIONID=([^;]+)/)?.[1];
if (!login.ok || !sessionCookie) throw new Error(`System-admin login failed with HTTP ${login.status}; session cookie present=${Boolean(sessionCookie)}.`);

const authHeaders = { Cookie: `JSESSIONID=${sessionCookie}` };
const before = await fetch(`${BASE_URL}/api/parcels/${encodeURIComponent(PARCEL_ID)}`, { headers: authHeaders });
if (!before.ok) throw new Error(`Preflight order read failed with HTTP ${before.status}; no SSE streams were opened.`);
const initialOrder = await before.json();
if (initialOrder.status !== 'ASSIGNED') throw new Error(`Preflight requires an ASSIGNED order; ${PARCEL_ID} is ${initialOrder.status}. No SSE streams were opened.`);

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

const streamTasks = [];
const streamControllers = [];
const timeout = setTimeout(() => {
  const reason = new Error('SSE scenario timed out');
  for (const streamController of streamControllers) streamController.abort(reason);
}, TIMEOUT_MS);

function withTimeout(promise, message) {
  let timer;
  return Promise.race([
    promise,
    new Promise((_, reject) => { timer = setTimeout(() => reject(new Error(message)), TIMEOUT_MS); }),
  ]).finally(() => clearTimeout(timer));
}

function openStream(index) {
  let markReady;
  let markFailed;
  const ready = new Promise((resolve, reject) => { markReady = resolve; markFailed = reject; });
  const streamController = new AbortController();
  streamControllers.push(streamController);
  const task = (async () => {
    try {
      const response = await fetch(`${BASE_URL}/api/parcels/${encodeURIComponent(PARCEL_ID)}/events`, {
        headers: { Accept: 'text/event-stream', ...authHeaders }, signal: streamController.signal,
      });
      if (!response.ok) throw new Error(`Stream ${index + 1} returned HTTP ${response.status}`);
      markReady();
      return await parseSse(response, (name, data) => {
        if (name !== 'status') return false;
        let change;
        try { change = JSON.parse(data); } catch { return false; }
        if (change.status !== 'IN_TRANSIT' || !change.changedAt) return false;
        const changedAt = new Date(`${change.changedAt}${/[zZ]|[+-]\d\d:\d\d$/.test(change.changedAt) ? '' : CHANGED_AT_OFFSET}`).getTime();
        if (!Number.isFinite(changedAt)) throw new Error(`Unparseable changedAt: ${change.changedAt}`);
        if (!results.some((result) => result.streamIndex === index + 1)) {
          results.push({ latencyMs: Date.now() - changedAt, streamIndex: index + 1, changedAt });
        }
        return true;
      });
    } catch (error) {
      markFailed(error);
      throw error;
    }
  })();
  // Attach a handler immediately; final settlement is still checked below.
  task.catch(() => {});
  return { ready, task };
}

try {
  for (let start = 0; start < STREAMS; start += RAMP_BATCH_SIZE) {
    const batch = Array.from({ length: Math.min(RAMP_BATCH_SIZE, STREAMS - start) }, (_, offset) => openStream(start + offset));
    streamTasks.push(...batch.map((stream) => stream.task));
    await withTimeout(Promise.all(batch.map((stream) => stream.ready)), `SSE ramp stalled at ${start + batch.length}/${STREAMS} streams.`);
    if (start + batch.length < STREAMS) await new Promise((resolve) => setTimeout(resolve, RAMP_DELAY_MS));
  }
  await new Promise((resolve) => setTimeout(resolve, Number(process.env.SUBSCRIBE_WAIT_MS || 250)));
  const update = await fetch(`${BASE_URL}/api/parcels/${encodeURIComponent(PARCEL_ID)}/status`, {
    method: 'PATCH', headers: { 'Content-Type': 'application/json', ...authHeaders }, body: JSON.stringify({ status: 'IN_TRANSIT' }),
  });
  if (!update.ok) throw new Error(`Status change failed for order ${PARCEL_ID} with HTTP ${update.status}: ${await update.text()}`);
  const deadline = performance.now() + TIMEOUT_MS;
  while (results.length < STREAMS && performance.now() < deadline) await new Promise((resolve) => setTimeout(resolve, 25));
  if (results.length !== STREAMS) throw new Error(`Received ${results.length}/${STREAMS} matching SSE events for order ${PARCEL_ID} before timeout.`);
  const latencies = results.map((result) => result.latencyMs).sort((a, b) => a - b);
  const p95 = latencies[Math.ceil(0.95 * latencies.length) - 1];
  console.log(JSON.stringify({ slo: 3, parcelId: PARCEL_ID, streams: STREAMS, status: 'IN_TRANSIT', eventReceiptLatencyMs: latencies, p95Ms: p95, targetMs: 2000, passed: p95 < 2000 }));
  if (p95 >= 2000) process.exitCode = 1;
} finally {
  clearTimeout(timeout);
  for (const streamController of streamControllers) streamController.abort(new Error('SLO 3 stream cleanup'));
  await Promise.allSettled(streamTasks);
}
