import { useState } from 'react';
import { api } from '../api';
import { Alert, Card, Empty, euro, useLoad } from '../components/ui';

/** US01: onboard hospitals (tenants) with their first System Admin. */
export function Hospitals({ user, onSupport }) {
  const { data, error, reload } = useLoad(() => api.fleets(), []);
  const [form, setForm] = useState({ fleetName: '', pickupAddress: '', systemAdminName: '', systemAdminEmail: '', systemAdminPassword: '' });
  const [formError, setFormError] = useState(null);
  const [ok, setOk] = useState(null);
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });

  const submit = async (e) => {
    e.preventDefault();
    setFormError(null);
    setOk(null);
    try {
      const coordinate = (v) => (v === '' || v == null ? null : Number(v));
      const fleet = await api.createFleet({
        ...form,
        pickupLatitude: coordinate(form.pickupLatitude),
        pickupLongitude: coordinate(form.pickupLongitude),
        platformManagerId: user.id,
      });
      setOk(`"${fleet.fleetName}" created.`);
      setForm({ fleetName: '', pickupAddress: '', systemAdminName: '', systemAdminEmail: '', systemAdminPassword: '' });
      reload();
    } catch (err) {
      setFormError(err.message);
    }
  };

  const fleets = data || [];

  return (
    <div className="grid-2">
      <Card title="Hospitals">
        {error && <Alert kind="warn">{error}</Alert>}
        {!fleets.length ? (
          <Empty>No hospitals yet.</Empty>
        ) : (
          <ul className="hospitals">
            {fleets.map((f) => (
              <li key={f.id}>
                <div className="avatar">{f.fleetName.split(' ').map((w) => w[0]).slice(0, 2).join('')}</div>
                <div className="grow">
                  <strong>{f.fleetName}</strong>
                  <div className="muted small">
                    {f.noOfRobots != null ? `${f.noOfActiveRobots}/${f.noOfRobots} robots active` : f.id}
                    {f.systemAdminEmail && ` · ${f.systemAdminEmail}`}
                    {f.pickupAddress && ` · Pickup: ${f.pickupAddress}`}
                  </div>
                </div>
                <span className="badge badge-delivered">Active</span>
                <button className="btn btn-sm" onClick={() => onSupport(f)}>Open support</button>
              </li>
            ))}
          </ul>
        )}
      </Card>
      <Card title="Onboard a hospital">
        <form className="stack-sm" onSubmit={submit}>
          <label className="field"><span>Hospital name</span><input className="input" value={form.fleetName} onChange={set('fleetName')} required /></label>
          <label className="field"><span>Pickup point (pharmacy)</span><input className="input" value={form.pickupAddress} onChange={set('pickupAddress')} required /></label>
          <div className="row">
            <label className="field"><span>Pickup latitude (optional)</span><input className="input" type="number" step="any" value={form.pickupLatitude ?? ''} onChange={set('pickupLatitude')} /></label>
            <label className="field"><span>Pickup longitude (optional)</span><input className="input" type="number" step="any" value={form.pickupLongitude ?? ''} onChange={set('pickupLongitude')} /></label>
          </div>
          <label className="field"><span>System Admin name</span><input className="input" value={form.systemAdminName} onChange={set('systemAdminName')} required /></label>
          <label className="field"><span>System Admin email</span><input className="input" type="email" value={form.systemAdminEmail} onChange={set('systemAdminEmail')} required /></label>
          <label className="field"><span>Initial password</span><input className="input" type="password" value={form.systemAdminPassword} onChange={set('systemAdminPassword')} required /></label>
          <Alert onClose={() => setFormError(null)}>{formError}</Alert>
          <Alert kind="success">{ok}</Alert>
          <button className="btn btn-primary">Create hospital</button>
        </form>
      </Card>
    </div>
  );
}

/** US12: monthly revenue report per hospital. */
export function Reports() {
  const now = new Date();
  // Hospitals come from the server so that ones onboarded through US01 can be reported on too.
  const { data: fleets, error: fleetsError } = useLoad(() => api.fleets(), []);
  const [selectedFleetId, setFleetId] = useState('');
  const fleetId = selectedFleetId || fleets?.[0]?.id || '';
  const [month, setMonth] = useState(`${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`);
  const [report, setReport] = useState(null);
  const [error, setError] = useState(null);

  const load = async (e) => {
    e.preventDefault();
    setError(null);
    setReport(null);
    if (!fleetId) return;
    const [y, m] = month.split('-').map(Number);
    try {
      setReport(await api.monthlyReport(fleetId, y, m));
    } catch (err) {
      setError(err.message);
    }
  };

  return (
    <div className="stack">
      <Card title="Monthly revenue report">
        <form className="row wrap" onSubmit={load}>
          <label className="field">
            <span>Hospital</span>
            <select className="input" value={fleetId} onChange={(e) => setFleetId(e.target.value)} disabled={!fleets?.length}>
              {(fleets || []).map((f) => <option key={f.id} value={f.id}>{f.fleetName}</option>)}
            </select>
          </label>
          <label className="field">
            <span>Month</span>
            <input className="input" type="month" value={month} onChange={(e) => setMonth(e.target.value)} />
          </label>
          <button className="btn btn-primary align-end" disabled={!fleetId}>Generate</button>
        </form>
        {fleetsError && <Alert kind="warn">{fleetsError}</Alert>}
        <Alert onClose={() => setError(null)}>{error}</Alert>
      </Card>
      {report && (
        <div className="stats">
          <div className="stat"><span className="stat-n">{report.robotsUsed}</span><span className="muted">robots used</span></div>
          <div className="stat"><span className="stat-n">{euro(report.robotFees)}</span><span className="muted">robot fees</span></div>
          <div className="stat"><span className="stat-n">{euro(report.platformPercentageRevenue)}</span><span className="muted">platform % revenue</span></div>
          <div className="stat stat-accent"><span className="stat-n">{euro(report.totalAmount)}</span><span>total</span></div>
        </div>
      )}
    </div>
  );
}
