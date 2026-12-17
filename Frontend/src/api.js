// Thin wrapper around the TäheLaev REST API (proxied to :8080 by Vite).

export class ApiError extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

async function request(method, path, body) {
  const headers = {};
  if (body) headers['Content-Type'] = 'application/json';
  let res;
  try {
    res = await fetch(`/api${path}`, {
      method,
      headers,
      credentials: 'include',
      body: body ? JSON.stringify(body) : undefined,
    });
  } catch {
    throw new ApiError(0, 'Cannot reach the server. Is the backend running on :8080?');
  }
  if (res.status === 204) return null;
  const text = await res.text();
  const data = text ? safeJson(text) : null;
  if (!res.ok) {
    if (res.status === 401 && !path.startsWith('/auth/')) window.dispatchEvent(new Event('auth-expired'));
    let message = data?.message || `Request failed (${res.status})`;
    if (res.status >= 500) {
      // Spring answers with a JSON error body; the Vite proxy answers with nothing
      // when the backend is down.
      message = data?.path || data?.error
        ? 'This feature is not available on the server yet.'
        : 'Cannot reach the server. Is the backend running on :8080?';
    }
    throw new ApiError(res.status, message);
  }
  return data;
}

function safeJson(text) {
  try {
    return JSON.parse(text);
  } catch {
    return { message: text };
  }
}

/**
 * Reads a server-sent event stream and calls onEvent with each event's JSON data and event name,
 * reconnecting after 3 s if the connection drops. Returns a function that stops listening.
 */
function watch(path, onEvent, extraHeaders = {}) {
  const controller = new AbortController();
  const listen = async () => {
    while (!controller.signal.aborted) {
      try {
        const res = await fetch(`/api${path}`, {
          headers: { Accept: 'text/event-stream', ...extraHeaders },
          credentials: 'include',
          signal: controller.signal,
        });
        if (!res.ok || !res.body) throw new ApiError(res.status, 'Live updates unavailable');
        const reader = res.body.pipeThrough(new TextDecoderStream()).getReader();
        let buffer = '';
        for (;;) {
          const { value, done } = await reader.read();
          if (done) break;
          buffer += value;
          const events = buffer.split(/\r?\n\r?\n/);
          buffer = events.pop();
          for (const raw of events) {
            let eventName = 'message';
            const dataLines = [];
            for (const line of raw.split(/\r?\n/)) {
              if (line.startsWith('event:')) eventName = line.slice(6).trim();
              else if (line.startsWith('data:')) dataLines.push(line.slice(5).trim());
            }
            if (dataLines.length) {
              onEvent(safeJson(dataLines.join('\n')), eventName);
            }
          }
        }
      } catch {
        if (controller.signal.aborted) return;
      }
      await new Promise((resolve) => setTimeout(resolve, 3000));
    }
  };
  listen();
  return () => controller.abort();
}

export const api = {
  login: (email, password) => request('POST', '/auth/login', { email, password }),
  me: () => request('GET', '/auth/me'),
  logout: () => request('POST', '/auth/logout'),

  // Orders (US06, US08)
  createOrder: (order) => request('POST', '/parcels', order),
  getOrder: (id) => request('GET', `/parcels/${id}`),
  trackOrder: (code) => request('GET', `/parcels/track/${encodeURIComponent(code)}`),
  ordersByUser: (userId) => request('GET', `/parcels/user/${userId}`),
  ordersByFleet: (fleetId) => request('GET', `/parcels/fleet/${fleetId}`),
  cancelOrder: (id) => request('POST', `/parcels/${id}/cancel`),
  watchOrder: (id, onChange) => watch(`/parcels/${id}/events`, onChange),

  // Medicine catalogue (US06): prices are always set by the server
  medicines: () => request('GET', '/medicines'),

  // Live Fleet Stream (US02, US05, US11)
  watchFleet: (fleetId, user, onEvent) =>
    watch(`/fleets/${fleetId}/dashboard/stream`, onEvent, {
      ...(user?.fleetId ? { 'X-Fleet-Id': user.fleetId } : {}),
      ...(user?.role ? { 'X-User-Role': user.role } : {}),
    }),

  // Pricing (US07, US12)
  previewPrice: (body) => request('POST', '/pricing/preview', body),
  monthlyReport: (fleetId, year, month) =>
    request('GET', `/pricing/reports/${fleetId}?year=${year}&month=${month}`),
  monthlyReports: (year, month) => request('GET', `/pricing/reports?year=${year}&month=${month}`),
  updatePlatformFees: (body) => request('PUT', '/pricing/platform-fees', body),

  // Fleet (US01, US03, US04, US11)
  fleets: () => request('GET', '/fleets'),
  createFleet: (body) => request('POST', '/fleets', body),
  robots: (fleetId, filters = {}) => {
    const qs = new URLSearchParams(
      Object.entries(filters).filter(([, v]) => v)
    ).toString();
    return request('GET', `/robots/fleet/${fleetId}${qs ? `?${qs}` : ''}`);
  },
  getRobot: (fleetId, robotId) => request('GET', `/robots/fleet/${fleetId}/${robotId}`),
  registerRobot: (body) => request('POST', '/robots', body),
  setLifecycle: (fleetId, id, lifecycle) => request('PATCH', `/robots/fleet/${fleetId}/${id}/lifecycle`, { lifecycle }),
  deleteRobot: (fleetId, id) => request('DELETE', `/robots/fleet/${fleetId}/${id}`),
  pauseRobot: (fleetId, id) => request('POST', `/robots/fleet/${fleetId}/${id}/pause`),
  resumeRobot: (fleetId, id) => request('POST', `/robots/fleet/${fleetId}/${id}/resume`),

  // Alerts (US11)
  alerts: (fleetId, unacknowledgedOnly) =>
    request('GET', `/alerts/fleet/${fleetId}${unacknowledgedOnly ? '?unacknowledgedOnly=true' : ''}`),
  acknowledgeAlert: (id, systemAdminId) =>
    request('POST', `/alerts/${id}/acknowledge`, { systemAdminId }),
};