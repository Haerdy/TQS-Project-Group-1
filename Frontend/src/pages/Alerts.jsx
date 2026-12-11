import { useEffect, useState } from 'react';
import { api } from '../api';
import { Alert, Card, Empty, dateTime, pretty, useLoad } from '../components/ui';

const ICON = {
  LOW_BATTERY: '🔋',
  ROBOT_FAILURE: '⚠️',
  DELAYED_DELIVERY: '⏱',
  TEMP_OUT_OF_RANGE: '🌡',
  NO_ROBOTS_AVAILABLE: '🚫',
};

/** US11: see and acknowledge alerts. */
export default function Alerts({ user }) {
  const [openOnly, setOpenOnly] = useState(true);
  const [actionError, setActionError] = useState(null);
  const { data, error, loading, reload } = useLoad(
    () => api.alerts(user.fleetId, openOnly),
    [user.fleetId, openOnly]
  );

  useEffect(() => {
    if (!user?.fleetId) return undefined;
    return api.watchFleet(user.fleetId, user, (_payload, eventName) => {
      if (eventName.startsWith('alert-') || eventName === 'dashboard-snapshot') {
        reload();
      }
    });
  }, [user?.fleetId, user?.role, openOnly]);

  const ack = async (id) => {
    setActionError(null);
    try {
      await api.acknowledgeAlert(id, user.id);
      reload();
    } catch (err) {
      setActionError(err.message);
    }
  };

  return (
    <Card
      title="Alerts"
      actions={
        <div className="segmented">
          <button className={openOnly ? 'on' : ''} onClick={() => setOpenOnly(true)}>Open</button>
          <button className={!openOnly ? 'on' : ''} onClick={() => setOpenOnly(false)}>History</button>
        </div>
      }
    >
      <Alert>{error}</Alert>
      <Alert onClose={() => setActionError(null)}>{actionError}</Alert>
      {loading && !data ? (
        <Empty>Loading…</Empty>
      ) : !data?.length && !error ? (
        <Empty>All clear — no alerts. ✨</Empty>
      ) : (
        <ul className="alerts">
          {(data || []).map((a) => (
            <li key={a.id} className={a.acknowledged ? 'acked' : ''}>
              <span className="alert-icon">{ICON[a.type] || '•'}</span>
              <div className="grow">
                <div><strong>{pretty(a.type)}</strong> — {a.message}</div>
                <div className="muted small">
                  {dateTime(a.time)}
                  {a.acknowledged && ` · acknowledged ${dateTime(a.ackTime)}`}
                </div>
              </div>
              {!a.acknowledged && (
                <button className="btn btn-sm" onClick={() => ack(a.id)}>Acknowledge</button>
              )}
            </li>
          ))}
        </ul>
      )}
    </Card>
  );
}