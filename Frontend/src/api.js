// Thin wrapper around the TäheLaev REST API (proxied to :8080 by Vite).

export class ApiError extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

async function request(method, path, body) {
  let res;
  try {
    res = await fetch(`/api${path}`, {
      method,
      headers: body ? { 'Content-Type': 'application/json' } : undefined,
      body: body ? JSON.stringify(body) : undefined,
    });
  } catch {
    throw new ApiError(0, 'Cannot reach the server. Is the backend running on :8080?');
  }
  if (res.status === 204) return null;
  const text = await res.text();
  const data = text ? safeJson(text) : null;
  if (!res.ok) {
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

export const api = {
  login: (email, password) => request('POST', '/auth/login', { email, password }),
  logout: () => request('POST', '/auth/logout'),
  openSupport: (fleetId) => request('POST', `/auth/support/${fleetId}`),
  // Orders (US06, US08)
  createOrder: (order) => request('POST', '/parcels', order),
  getOrder: (id) => request('GET', `/parcels/${id}`),
  trackOrder: (code) => request('GET', `/parcels/track/${encodeURIComponent(code)}`),
  ordersByUser: (userId) => request('GET', `/parcels/user/${userId}`),
  ordersByFleet: (fleetId) => request('GET', `/parcels/fleet/${fleetId}`),
  cancelOrder: (id) => request('POST', `/parcels/${id}/cancel`),

  // Pricing (US07, US12)
  previewPrice: (body) => request('POST', '/pricing/preview', body),
  monthlyReport: (fleetId, year, month) =>
    request('GET', `/pricing/reports/${fleetId}?year=${year}&month=${month}`),

  // Fleet (US01, US03, US04, US11)
  fleets: () => request('GET', '/fleets'),
  createFleet: (body) => request('POST', '/fleets', body),
  robots: (fleetId, filters = {}) => {
    const qs = new URLSearchParams(
      Object.entries(filters).filter(([, v]) => v)
    ).toString();
    return request('GET', `/robots/fleet/${fleetId}${qs ? `?${qs}` : ''}`);
  },
  registerRobot: (body) => request('POST', '/robots', body),
  setLifecycle: (id, lifecycle) => request('PATCH', `/robots/${id}/lifecycle`, { lifecycle }),
  deleteRobot: (id) => request('DELETE', `/robots/${id}`),
  pauseRobot: (id) => request('POST', `/robots/${id}/pause`),
  resumeRobot: (id) => request('POST', `/robots/${id}/resume`),

  // Alerts (US11)
  alerts: (fleetId, unacknowledgedOnly) =>
    request('GET', `/alerts/fleet/${fleetId}${unacknowledgedOnly ? '?unacknowledgedOnly=true' : ''}`),
  acknowledgeAlert: (id, systemAdminId) =>
    request('POST', `/alerts/${id}/acknowledge`, { systemAdminId }),
};
