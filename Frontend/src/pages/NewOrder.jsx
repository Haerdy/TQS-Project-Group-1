import { useEffect, useMemo, useState } from 'react';
import { api } from '../api';
import { FLEETS } from '../seed';
import { Alert, Card, euro } from '../components/ui';

/** US06 (build and confirm an order) + US07 (itemized price preview). */
export default function NewOrder({ user, onCreated }) {
  const fleet = FLEETS.find((f) => f.id === user.fleetId);
  const [cart, setCart] = useState({}); // name -> quantity
  // The hospital sets where its robots collect orders; the server ignores any pickup sent by the client.
  const pickup = user.pickupAddress ?? fleet?.pickup ?? fleet?.fleetName ?? '';
  // The typed text, and the address actually priced. The server geocodes the destination and measures
  // the route itself (BR7); Nominatim's policy forbids lookups on every keystroke, so the priced address
  // only changes when the field loses focus.
  const [destinationDraft, setDestinationDraft] = useState(user.address ?? '');
  const [destination, setDestination] = useState(user.address ?? '');
  const [urgent, setUrgent] = useState(false);
  const [search, setSearch] = useState('');
  const [preview, setPreview] = useState(null);
  const [previewError, setPreviewError] = useState(null);
  const [error, setError] = useState(null);
  const [submitting, setSubmitting] = useState(false);
  // Payment sandbox: no real money moves. Prefilled with the test card the sandbox approves.
  const [card, setCard] = useState({ number: '4242 4242 4242 4242', expiry: '12/30', cvc: '123' });
  const setCardField = (field) => (e) => setCard((c) => ({ ...c, [field]: e.target.value }));
  // Prices, weights and cold-chain needs come from the server's catalogue (US07, BR7).
  const [catalogue, setCatalogue] = useState([]);
  const [catalogueError, setCatalogueError] = useState(null);

  useEffect(() => {
    api.medicines().then(setCatalogue).catch((e) => setCatalogueError(e.message));
  }, []);

  const items = useMemo(
    () =>
      Object.entries(cart)
        .filter(([, q]) => q > 0)
        .map(([name, quantity]) => ({ ...catalogue.find((c) => c.name === name), quantity }))
        .filter((i) => i.name),
    [cart, catalogue]
  );
  // The server only needs which medicines and how many; it prices them itself.
  const lines = useMemo(() => items.map(({ name, quantity }) => ({ name, quantity })), [items]);
  const weight = items.reduce((s, i) => s + i.weight * i.quantity, 0);
  const needsCold = items.some((i) => i.isTempSensitive);

  // The preview follows the cart (US07): recalculate whenever it changes.
  useEffect(() => {
    if (!items.length || !destination.trim()) {
      setPreview(null);
      setPreviewError(null);
      return;
    }
    const t = setTimeout(() => {
      api
        .previewPrice({ fleetId: user.fleetId, deliveryAddress: destination, items: lines })
        .then((p) => {
          setPreview(p);
          setPreviewError(null);
        })
        .catch((e) => {
          setPreview(null);
          setPreviewError(e.message);
        });
    }, 250);
    return () => clearTimeout(t);
  }, [lines, destination, user.fleetId]);

  const change = (name, delta) =>
    setCart((c) => ({ ...c, [name]: Math.max(0, (c[name] || 0) + delta) }));

  const submit = async (e) => {
    e.preventDefault();
    setError(null);
    setSubmitting(true);
    try {
      const order = await api.createOrder({
        endUserId: user.id,
        fleetId: user.fleetId,
        deliveryAddress: destinationDraft,
        isUrgent: urgent,
        items: lines,
        payment: toPayment(card),
      });
      setCart({});
      onCreated(order);
    } catch (err) {
      setError(err.message);
    } finally {
      setSubmitting(false);
    }
  };

  const shown = catalogue.filter((c) => c.name.toLowerCase().includes(search.toLowerCase()));

  return (
    <div className="grid-2">
      <Card
        title="Medicines"
        actions={
          <input
            className="input search"
            placeholder="Search…"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />
        }
      >
        {catalogueError && <Alert kind="error">{catalogueError}</Alert>}
        <ul className="catalogue">
          {shown.map((m) => (
            <li key={m.name}>
              <div>
                <div className="med-name">
                  {m.name} {m.isTempSensitive && <span className="chip chip-cold">❄ Cold chain</span>}
                </div>
                <div className="muted small">
                  {euro(m.value)} · {m.weight} kg
                </div>
              </div>
              <div className="stepper">
                <button type="button" onClick={() => change(m.name, -1)} disabled={!cart[m.name]} aria-label={`Remove ${m.name}`}>
                  −
                </button>
                <span>{cart[m.name] || 0}</span>
                <button type="button" onClick={() => change(m.name, 1)} aria-label={`Add ${m.name}`}>
                  +
                </button>
              </div>
            </li>
          ))}
        </ul>
      </Card>

      <form onSubmit={submit} className="stack">
        <Card title="Delivery">
          <div className="field">
            <span>Pickup</span>
            <div className="input" aria-readonly="true" data-testid="pickup-point">{pickup}</div>
            <span className="muted small">Collected at your hospital's pharmacy.</span>
          </div>
          <label className="field">
            <span>Destination</span>
            <input
              className="input"
              value={destinationDraft}
              onChange={(e) => setDestinationDraft(e.target.value)}
              onBlur={() => setDestination(destinationDraft.trim())}
              required
            />
            {preview && <span className="muted small">Route from the pharmacy: {preview.distanceKm} km</span>}
          </label>
          <div className="row">
            <label className="field">
              <span>Priority</span>
              <div className="segmented">
                <button type="button" className={!urgent ? 'on' : ''} onClick={() => setUrgent(false)}>
                  Normal
                </button>
                <button type="button" className={urgent ? 'on urgent' : ''} onClick={() => setUrgent(true)}>
                  Urgent
                </button>
              </div>
            </label>
          </div>
        </Card>

        <Card title="Payment">
          <Alert kind="info">
            Sandbox: no real money is charged. Use 4242 4242 4242 4242 to pay, 4000 0000 0000 0002 for a declined
            card or 4000 0000 0000 9995 for insufficient funds.
          </Alert>
          <label className="field">
            <span>Card number</span>
            <input
              className="input"
              value={card.number}
              onChange={setCardField('number')}
              inputMode="numeric"
              autoComplete="off"
              required
            />
          </label>
          <div className="row">
            <label className="field">
              <span>Expiry (MM/YY)</span>
              <input
                className="input"
                value={card.expiry}
                onChange={setCardField('expiry')}
                pattern="\d{2}/\d{2}"
                title="Month and year as MM/YY, for example 12/30"
                placeholder="MM/YY"
                autoComplete="off"
                required
              />
            </label>
            <label className="field">
              <span>CVC</span>
              <input
                className="input"
                value={card.cvc}
                onChange={setCardField('cvc')}
                inputMode="numeric"
                pattern="\d{3,4}"
                title="The 3 or 4 digits on the back of the card"
                autoComplete="off"
                required
              />
            </label>
          </div>
        </Card>

        <Card title="Summary">
          {needsCold && <Alert kind="info">❄ Refrigerated transport required</Alert>}
          {!items.length ? (
            <p className="empty">Your cart is empty. Add at least one medicine.</p>
          ) : (
            <>
              <ul className="lines">
                {items.map((i) => (
                  <li key={i.name}>
                    <span>
                      {i.quantity}× {i.name}
                    </span>
                    <span>{euro(i.value * i.quantity)}</span>
                  </li>
                ))}
              </ul>
              <div className="muted small">Total weight: {weight.toFixed(2)} kg</div>
            </>
          )}
          {preview && (
            <ul className="lines breakdown">
              <li>
                <span>Medicines</span>
                <span>{euro(preview.medicinesTotal)}</span>
              </li>
              <li>
                <span>
                  Transport ({preview.distanceKm} km × {euro(preview.appliedKmRate)}/km)
                </span>
                <span>{euro(preview.transportCost)}</span>
              </li>
              <li>
                <span>Hospital fee</span>
                <span>{euro(preview.hospitalFee)}</span>
              </li>
              <li>
                <span>Platform fee</span>
                <span>{euro(preview.platformFee)}</span>
              </li>
              <li className="total">
                <span>Total</span>
                <span>{euro(preview.total)}</span>
              </li>
            </ul>
          )}
          <Alert kind="warn">{previewError && `Price preview: ${previewError}`}</Alert>
          <Alert onClose={() => setError(null)}>{error}</Alert>
          <button className="btn btn-primary btn-block" disabled={!items.length || submitting}>
            {submitting ? 'Confirming…' : preview ? `Confirm order · ${euro(preview.total)}` : 'Confirm order'}
          </button>
        </Card>
      </form>
    </div>
  );
}

/** "MM/YY" from the form to the API's card fields. */
function toPayment({ number, expiry, cvc }) {
  const [month, year] = expiry.split('/').map((part) => Number.parseInt(part, 10));
  return { cardNumber: number, expiryMonth: month, expiryYear: 2000 + year, cvc };
}
