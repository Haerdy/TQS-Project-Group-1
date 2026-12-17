import { useEffect, useState } from 'react';
import { api } from '../api';
import { Alert, Card, Empty, StatusBadge, dateTime, euro, useLoad } from '../components/ui';

const FLOW = ['CREATED', 'ASSIGNED', 'IN_TRANSIT', 'DELIVERED'];
const CANCELLABLE = ['CREATED', 'ASSIGNED']; // BR5

/** Order list for a patient (US08) or a hospital admin (US02 / US11). */
export function OrderList({ load, deps, title, onOpen, showTrack = false }) {
  const { data, error, loading, reload } = useLoad(load, deps);
  const [code, setCode] = useState('');
  const [trackError, setTrackError] = useState(null);

  const track = async (e) => {
    e.preventDefault();
    setTrackError(null);
    try {
      onOpen(await api.trackOrder(code.trim()));
    } catch (err) {
      setTrackError(err.status === 404 ? 'No order with that tracking code.' : err.message);
    }
  };

  const orders = [...(data || [])].sort((a, b) => (b.createdAt || '').localeCompare(a.createdAt || ''));

  return (
    <div className="stack">
      {showTrack && (
        <Card>
          <form className="row track" onSubmit={track}>
            <input
              className="input"
              placeholder="Tracking code, e.g. TRK-AVEIRO-STD01"
              value={code}
              onChange={(e) => setCode(e.target.value)}
            />
            <button className="btn" disabled={!code.trim()}>
              Track
            </button>
          </form>
          <Alert onClose={() => setTrackError(null)}>{trackError}</Alert>
        </Card>
      )}
      <Card
        title={title}
        actions={
          <button className="btn btn-ghost" onClick={reload}>
            ↻ Refresh
          </button>
        }
      >
        <Alert>{error}</Alert>
        {loading && !data ? (
          <Empty>Loading…</Empty>
        ) : !orders.length && !error ? (
          <Empty>No orders yet.</Empty>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Tracking</th>
                  <th>Created</th>
                  <th>Destination</th>
                  <th>Status</th>
                  <th className="num">Total</th>
                </tr>
              </thead>
              <tbody>
                {orders.map((o) => (
                  <tr key={o.id} className="clickable" onClick={() => onOpen(o)}>
                    <td>
                      <code>{o.trackingCode}</code>
                      {o.isUrgent && <span className="chip chip-urgent">Urgent</span>}
                      {o.needsRefrigeration && <span className="chip chip-cold">❄</span>}
                    </td>
                    <td>{dateTime(o.createdAt)}</td>
                    <td className="truncate">{o.deliveryAddress}</td>
                    <td>
                      <StatusBadge status={o.status} />
                    </td>
                    <td className="num">{euro(o.deliveryCost?.totalAmount)}</td>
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

/** Order page with live status (US08) and cancellation (BR5). */
export function OrderDetail({ initial, canCancel, onBack }) {
  const [order, setOrder] = useState(initial);
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);

  // The server pushes every status change, so the page updates without reloading (US08 / SLO6).
  useEffect(() => {
    const refresh = () => api.getOrder(initial.id).then(setOrder).catch(() => {});
    return api.watchOrder(initial.id, refresh);
  }, [initial.id]);

  const cancel = async () => {
    if (!confirm('Cancel this order?')) return;
    setBusy(true);
    setError(null);
    try {
      setOrder(await api.cancelOrder(order.id));
    } catch (err) {
      setError(err.message);
    } finally {
      setBusy(false);
    }
  };

  const c = order.deliveryCost || {};
  const step = FLOW.indexOf(order.status);
  const reachedAt = (status) =>
    (order.statusHistory || []).filter((change) => change.status === status).pop()?.changedAt;
  const offFlow = step === -1;

  return (
    <div className="stack">
      <button className="btn btn-ghost back" onClick={onBack}>
        ← Back to orders
      </button>
      <Card
        title={
          <>
            Order <code>{order.trackingCode}</code>
            {order.isUrgent && <span className="chip chip-urgent">Urgent</span>}
          </>
        }
        actions={<StatusBadge status={order.status} />}
      >
        <ol className={`timeline ${offFlow ? 'off' : ''}`}>
          {FLOW.map((s, i) => (
            <li key={s} className={!offFlow && i <= step ? 'done' : ''}>
              <span className="dot" />
              <span>{s === 'IN_TRANSIT' ? 'In transit' : s.charAt(0) + s.slice(1).toLowerCase()}</span>
              {reachedAt(s) && <small className="muted">{dateTime(reachedAt(s))}</small>}
            </li>
          ))}
        </ol>
        {offFlow && (
          <Alert kind="warn">
            This order is <strong>{order.status.toLowerCase()}</strong>.
          </Alert>
        )}

        <dl className="facts">
          <div>
            <dt>Pickup</dt>
            <dd>{order.pickupAddress}</dd>
          </div>
          <div>
            <dt>Destination</dt>
            <dd>{order.deliveryAddress}</dd>
          </div>
          <div>
            <dt>Pickup code</dt>
            <dd>
              <code className="big">{order.pickupCode}</code>
            </dd>
          </div>
          <div>
            <dt>Created</dt>
            <dd>{dateTime(order.createdAt)}</dd>
          </div>
          <div>
            <dt>Weight</dt>
            <dd>
              {order.weight?.toFixed(2)} kg {order.needsRefrigeration && '· ❄ refrigerated'}
            </dd>
          </div>
          <div>
            <dt>Robot</dt>
            <dd>{order.robotId ? <code>{order.robotId.slice(0, 8)}</code> : 'Waiting for a robot'}</dd>
          </div>
          {order.payment && (
            <div>
              <dt>Payment</dt>
              <dd data-testid="payment">
                {euro(order.payment.amount)} · card •••• {order.payment.cardLast4} ·{' '}
                {order.payment.status === 'REFUNDED'
                  ? `refunded ${dateTime(order.payment.refundedAt)}`
                  : `paid ${dateTime(order.payment.paidAt)}`}
              </dd>
            </div>
          )}
        </dl>
      </Card>

      <div className="grid-2">
        <Card title="Medicines">
          <ul className="lines">
            {(order.items || []).map((i) => (
              <li key={i.id || i.name}>
                <span>
                  {i.quantity}× {i.name} {i.isTempSensitive && '❄'}
                </span>
                <span>{euro(i.value * i.quantity)}</span>
              </li>
            ))}
          </ul>
        </Card>
        <Card title="Price (frozen at confirmation)">
          <ul className="lines breakdown">
            <li>
              <span>Medicines</span>
              <span>{euro(c.parcelItemsTotal)}</span>
            </li>
            <li>
              <span>
                Transport ({c.distanceKm} km × {euro(c.appliedKmRate)}/km)
              </span>
              <span>{euro(c.transportCost)}</span>
            </li>
            <li>
              <span>Hospital fee ({c.hospitalPercent}%)</span>
              <span>{euro(c.hospitalFeeAmount)}</span>
            </li>
            <li>
              <span>Platform fee ({c.platformPercent}%)</span>
              <span>{euro(c.platformFeeAmount)}</span>
            </li>
            <li className="total">
              <span>Total</span>
              <span>{euro(c.totalAmount)}</span>
            </li>
          </ul>
        </Card>
      </div>

      {canCancel && CANCELLABLE.includes(order.status) && (
        <Card>
          <Alert onClose={() => setError(null)}>{error}</Alert>
          <div className="row between">
            <span className="muted">You can cancel until a robot picks the order up.</span>
            <button className="btn btn-danger" onClick={cancel} disabled={busy}>
              Cancel order
            </button>
          </div>
        </Card>
      )}
    </div>
  );
}
