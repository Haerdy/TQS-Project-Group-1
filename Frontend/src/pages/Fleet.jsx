import { useEffect, useRef, useState } from 'react';
import { api } from '../api';
import { Alert, Card, Empty, StatusBadge, pretty, useLoad } from '../components/ui';

// BR6: allowed lifecycle transitions (US04). The UI only offers valid next states.
const NEXT = {
  REGISTERED: ['ACTIVE', 'RETIRED'],
  ACTIVE: ['OUT_OF_SERVICE', 'RETIRED'],
  OUT_OF_SERVICE: ['ACTIVE', 'RETIRED'],
  RETIRED: [],
};

/** US03 (fleet CRUD), US04 (lifecycle) and US11 (pause / resume). */
export default function Fleet({ user, readOnly = false }) {
  const [filters, setFilters] = useState({ type: '', status: '', lifecycle: '' });
  const [showForm, setShowForm] = useState(false);
  const [actionError, setActionError] = useState(null);
  const [liveRobots, setLiveRobots] = useState(null);
  const maxProgressByRobotRef = useRef({});

  const { data, error, loading, reload } = useLoad(
    () => api.robots(user.fleetId, filters),
    [user.fleetId, filters.type, filters.status, filters.lifecycle]
  );

  useEffect(() => {
    setLiveRobots(data);
  }, [data]);

  useEffect(() => {
    if (!user?.fleetId) return undefined;
    return api.watchFleet(user.fleetId, user, (payload, eventName) => {
      if (eventName === 'dashboard-snapshot' && Array.isArray(payload?.robots)) {
        setLiveRobots(payload.robots);
        return;
      }
      const updated = payload?.robot || (payload?.id && payload?.status ? payload : null);
      if (updated) {
        setLiveRobots((prev) => {
          if (!Array.isArray(prev)) return prev;
          const exists = prev.some((r) => r.id === updated.id);
          return exists
            ? prev.map((r) => (r.id === updated.id ? updated : r))
            : [...prev, updated];
        });
      }
    });
  }, [user?.fleetId, user?.role]);

  const act = async (fn) => {
    setActionError(null);
    try {
      await fn();
      reload();
    } catch (err) {
      setActionError(err.message);
    }
  };

  const getStabilizedDistance = (robot) => {
    const raw = Math.max(0, robot.routeDistanceTraveledKm ?? 0);
    const parcelKey = `${robot.id}:${robot.currentParcelId ?? 'none'}`;
    const prevMax = maxProgressByRobotRef.current[parcelKey] ?? 0;

    if (robot.currentParcelId == null) {
      return raw;
    }
    if (robot.status === 'PAUSED') {
      return prevMax > 0 ? prevMax : raw;
    }
    const nextMax = Math.max(prevMax, raw);
    maxProgressByRobotRef.current[parcelKey] = nextMax;
    return nextMax;
  };

  const robots = (liveRobots || []).filter((r) => {
    if (filters.type && r.robotType !== filters.type) return false;
    if (filters.status && r.status !== filters.status) return false;
    if (filters.lifecycle && r.lifecycle !== filters.lifecycle) return false;
    return true;
  });

  const counts = robots.reduce((acc, r) => ({ ...acc, [r.status]: (acc[r.status] || 0) + 1 }), {});

  return (
    <div className="stack">
      <div className="stats">
        {['IDLE', 'EN_ROUTE', 'CHARGING', 'PAUSED', 'OFFLINE'].map((s) => (
          <div key={s} className="stat">
            <span className="stat-n">{counts[s] || 0}</span>
            <StatusBadge status={s} />
          </div>
        ))}
      </div>

      {!readOnly && showForm && <RobotForm fleetId={user.fleetId} onDone={() => { setShowForm(false); reload(); }} />}

      <Card
        title="Robots"
        actions={
          <>
            <select className="input" value={filters.type} onChange={(e) => setFilters({ ...filters, type: e.target.value })}>
              <option value="">All types</option>
              <option value="STANDARD">Standard</option>
              <option value="REFRIGERATED">Refrigerated</option>
            </select>
            <select className="input" value={filters.status} onChange={(e) => setFilters({ ...filters, status: e.target.value })}>
              <option value="">All statuses</option>
              {['IDLE', 'EN_ROUTE', 'PAUSED', 'CHARGING', 'OFFLINE'].map((s) => (
                <option key={s} value={s}>{pretty(s)}</option>
              ))}
            </select>
            <select className="input" value={filters.lifecycle} onChange={(e) => setFilters({ ...filters, lifecycle: e.target.value })}>
              <option value="">Any lifecycle</option>
              {Object.keys(NEXT).map((s) => (
                <option key={s} value={s}>{pretty(s)}</option>
              ))}
            </select>
            {!readOnly && <button className="btn btn-primary" onClick={() => setShowForm((v) => !v)}>
              {showForm ? 'Close' : '+ Register robot'}
            </button>}
          </>
        }
      >
        <Alert>{error}</Alert>
        <Alert onClose={() => setActionError(null)}>{actionError}</Alert>
        {loading && !liveRobots ? (
          <Empty>Loading…</Empty>
        ) : !robots.length && !error ? (
          <Empty>No robots match.</Empty>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Name</th>
                  <th>Type</th>
                  <th>Status &amp; Progress</th>
                  <th>Battery</th>
                  <th>Payload</th>
                  <th>Lifecycle</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {robots.map((r) => (
                  <tr key={r.id}>
                    <td>
                      <strong>{r.name}</strong>
                      {r.currentTempC != null && <div className="muted small">❄ {r.currentTempC} °C</div>}
                    </td>
                    <td>{pretty(r.robotType)}</td>
                    <td>
                      <StatusBadge status={r.status} />
                      {r.routeTotalDistanceKm > 0 && (r.status === 'EN_ROUTE' || r.status === 'PAUSED') && (
                        <RouteProgress
                          traveled={getStabilizedDistance(r)}
                          total={r.routeTotalDistanceKm}
                          paused={r.status === 'PAUSED'}
                        />
                      )}
                    </td>
                    <td><Battery value={r.battery} /></td>
                    <td>{r.maxWeight} kg</td>
                    <td>
                      <select
                        className="input input-sm"
                        value={r.lifecycle}
                        disabled={readOnly || !NEXT[r.lifecycle]?.length}
                        onChange={(e) => act(() => api.setLifecycle(user.fleetId, r.id, e.target.value))}
                      >
                        <option value={r.lifecycle}>{pretty(r.lifecycle)}</option>
                        {(NEXT[r.lifecycle] || []).map((s) => (
                          <option key={s} value={s}>→ {pretty(s)}</option>
                        ))}
                      </select>
                    </td>
                    <td className="actions">
                      {!readOnly && r.status === 'PAUSED' ? (
                        <button className="btn btn-sm" onClick={() => act(() => api.resumeRobot(user.fleetId, r.id))}>Resume</button>
                      ) : !readOnly && r.status === 'EN_ROUTE' ? (
                        <button className="btn btn-sm" onClick={() => act(() => api.pauseRobot(user.fleetId, r.id))}>Pause</button>
                      ) : null}
                      {!readOnly && r.lifecycle === 'REGISTERED' && (
                        <button
                          className="btn btn-sm btn-danger"
                          onClick={() => confirm(`Delete ${r.name}?`) && act(() => api.deleteRobot(user.fleetId, r.id))}
                        >
                          Delete
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>
    </div>
  );
}

function RouteProgress({ traveled, total, paused = false }) {
  const done = Math.max(0, traveled ?? 0);
  const pct = Math.min(100, Math.round((done / total) * 100));
  return (
    <div style={{ marginTop: '0.35rem', minWidth: '120px' }} title={`${done.toFixed(2)} / ${total.toFixed(2)} km (${pct}%)`}>
      <div className="battery-track" style={{ width: '100%' }}>
        <div
          className="battery-fill ok"
          style={{
            width: `${pct}%`,
            transition: paused ? 'none' : 'width 0.4s ease-out',
          }}
        />
      </div>
      <div className="muted small" style={{ marginTop: '0.15rem' }}>
        {done.toFixed(2)} / {total.toFixed(2)} km ({pct}%)
      </div>
    </div>
  );
}

function Battery({ value }) {
  const v = Math.round(value ?? 0);
  const level = v < 20 ? 'low' : v < 50 ? 'mid' : 'ok';
  return (
    <div className="battery" title={`${v}%`}>
      <div className="battery-track">
        <div className={`battery-fill ${level}`} style={{ width: `${v}%` }} />
      </div>
      <span>{v}%</span>
    </div>
  );
}

function RobotForm({ fleetId, onDone }) {
  const [form, setForm] = useState({ name: '', robotType: 'STANDARD', maxWeight: 10 });
  const [error, setError] = useState(null);
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });

  const submit = async (e) => {
    e.preventDefault();
    setError(null);
    try {
      await api.registerRobot({ ...form, fleetId, maxWeight: Number(form.maxWeight) });
      onDone();
    } catch (err) {
      setError(err.message);
    }
  };

  return (
    <Card title="Register a robot">
      <form className="row wrap" onSubmit={submit}>
        <label className="field">
          <span>Name</span>
          <input className="input" value={form.name} onChange={set('name')} placeholder="R-01" required />
        </label>
        <label className="field">
          <span>Type</span>
          <select className="input" value={form.robotType} onChange={set('robotType')}>
            <option value="STANDARD">Standard</option>
            <option value="REFRIGERATED">Refrigerated</option>
          </select>
        </label>
        <label className="field">
          <span>Payload capacity (kg)</span>
          <input className="input" type="number" step="0.1" value={form.maxWeight} onChange={set('maxWeight')} />
        </label>
        <button className="btn btn-primary align-end">Register</button>
      </form>
      <Alert onClose={() => setError(null)}>{error}</Alert>
    </Card>
  );
}