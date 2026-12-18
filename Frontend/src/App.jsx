import { Fragment, useEffect, useState } from 'react';
import { api } from './api';
import { ROLE_LABEL } from './seed';
import NewOrder from './pages/NewOrder';
import { OrderDetail, OrderList } from './pages/Orders';
import Fleet from './pages/Fleet';
import Alerts from './pages/Alerts';
import { Hospitals, Reports } from './pages/Platform';

// The hospital name comes from the session (/auth/login, /auth/me), so hospitals onboarded through US01 show too.
const hospitalName = (user) => user.fleetName ?? 'Unknown hospital';

const NAV = {
  END_USER: [
    { id: 'new', label: 'New order' },
    { id: 'orders', label: 'My orders' },
  ],
  SYSTEM_ADMIN: [
    { id: 'fleet', label: 'Fleet' },
    { id: 'orders', label: 'Orders' },
    { id: 'alerts', label: 'Alerts' },
  ],
  PLATFORM_ADMIN: [
    { id: 'hospitals', label: 'Hospitals' },
    { id: 'reports', label: 'Revenue' },
  ],
};

export default function App() {
  const [user, setUser] = useState(null);
  const [checking, setChecking] = useState(true);
  const [page, setPage] = useState(null);
  const [order, setOrder] = useState(null);
  const [flash, setFlash] = useState(null);
  const [supportHospital, setSupportHospital] = useState(null);
  // Bumped on every nav click so the page remounts and reloads, even when it is already open.
  const [visit, setVisit] = useState(0);

  useEffect(() => {
    api.me()
      .then((u) => {
        setUser(u);
        setPage(NAV[u.role][0].id);
      })
      .catch(() => {})
      .finally(() => setChecking(false));
    const expire = () => {
      setUser(null);
      setPage(null);
    };
    window.addEventListener('auth-expired', expire);
    return () => window.removeEventListener('auth-expired', expire);
  }, []);

  const login = async (email, password) => {
    const u = await api.login(email, password);
    setUser(u);
    setPage(NAV[u.role][0].id);
    setOrder(null);
  };

  const logout = () => {
    api.logout().catch(() => {});
    setUser(null);
    setPage(null);
    setSupportHospital(null);
  };

  if (checking) return null;
  if (!user) return <Login onLogin={login} />;

  const nav = NAV[user.role];
  let content;

  if (order) {
    content = (
      <OrderDetail
        initial={order}
        user={user}
        canCancel={user.role === 'END_USER'}
        onBack={() => setOrder(null)}
      />
    );
  } else if (page === 'new') {
    content = (
      <NewOrder
        user={user}
        onCreated={(o) => {
          setFlash(`Order ${o.trackingCode} confirmed. Pickup code: ${o.pickupCode}`);
          setOrder(o);
        }}
      />
    );
  } else if (page === 'orders' && user.role === 'END_USER') {
    content = (
      <OrderList
        title="My orders"
        showTrack
        user={user}
        load={() => api.ordersByUser(user.id)}
        deps={[user.id]}
        onOpen={setOrder}
      />
    );
  } else if (page === 'orders') {
    content = (
      <OrderList
        title={`Orders · ${hospitalName(user)}`}
        user={user}
        load={() => api.ordersByFleet(user.fleetId)}
        deps={[user.fleetId]}
        onOpen={setOrder}
      />
    );
  } else if (page === 'fleet') {
    content = <Fleet user={user} />;
  } else if (page === 'alerts') {
    content = <Alerts user={user} />;
  } else if (page === 'hospitals') {
    content = (
      <Hospitals
        user={user}
        onSupport={(f) => {
          setSupportHospital(f);
          setOrder(null);
        }}
      />
    );
  } else if (page === 'reports') {
    content = <Reports />;
  }

  // An order opened from the support view shows its details; Back returns to the support view.
  if (supportHospital && user.role === 'PLATFORM_ADMIN' && !order) {
    const supportUser = { ...user, fleetId: supportHospital.id };
    content = (
      <div className="stack">
        <button
          className="btn btn-ghost"
          onClick={() => {
            setSupportHospital(null);
            setOrder(null);
          }}
        >
          Back to hospitals
        </button>
        <h2>Read-only support · {supportHospital.fleetName}</h2>
        <Fleet user={supportUser} readOnly />
        <OrderList
          title="Active orders"
          user={supportUser}
          load={() =>
            api.ordersByFleet(supportHospital.id).then((orders) =>
              orders.filter((o) => !['DELIVERED', 'CANCELLED', 'FAILED', 'RETURNED'].includes(o.status))
            )
          }
          deps={[supportHospital.id]}
          onOpen={setOrder}
        />
      </div>
    );
  }

  return (
    <div className="shell">
      <aside className="sidebar">
        <div className="brand">✦ TäheLaev</div>
        <nav>
          {nav.map((n) => (
            <button
              key={n.id}
              className={`nav-item ${page === n.id && !order ? 'active' : ''}`}
              onClick={() => {
                setPage(n.id);
                setOrder(null);
                setFlash(null);
                setSupportHospital(null);
                setVisit((v) => v + 1);
              }}
            >
              {n.label}
            </button>
          ))}
        </nav>
        <div className="me">
          <div className="avatar">
            {user.name
              .split(' ')
              .map((w) => w[0])
              .slice(0, 2)
              .join('')}
          </div>
          <div className="grow">
            <div className="me-name">{user.name}</div>
            <div className="muted small">{user.fleetId ? hospitalName(user) : ROLE_LABEL[user.role]}</div>
          </div>
          <button className="btn btn-ghost btn-sm" onClick={logout}>
            Log out
          </button>
        </div>
      </aside>
      <main className="main">
        <header className="topbar">
          <h1>{order ? 'Order details' : nav.find((n) => n.id === page)?.label}</h1>
          <span className="role-pill">{ROLE_LABEL[user.role]}</span>
        </header>
        {flash && <div className="notice notice-success">{flash}</div>}
        <Fragment key={`${page}-${visit}`}>{content}</Fragment>
      </main>
    </div>
  );
}

function Login({ onLogin }) {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState(null);
  const [submitting, setSubmitting] = useState(false);

  const submit = async (event) => {
    event.preventDefault();
    setError(null);
    setSubmitting(true);
    try {
      await onLogin(email, password);
    } catch (e) {
      setError(e.message);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="login">
      <div className="login-card">
        <div className="brand big">✦ TäheLaev</div>
        <p className="muted">Autonomous medicine delivery for hospitals. Sign in with your account.</p>
        <form className="login-form" onSubmit={submit}>
          <label className="field">
            <span>Email</span>
            <input
              className="input"
              type="email"
              autoComplete="username"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              required
            />
          </label>
          <label className="field">
            <span>Password</span>
            <input
              className="input"
              type="password"
              autoComplete="current-password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              required
            />
          </label>
          {error && (
            <div className="notice notice-error" role="alert">
              {error}
            </div>
          )}
          <button className="btn btn-primary btn-block login-submit" type="submit" disabled={submitting}>
            {submitting ? 'Signing in…' : 'Sign in'}
          </button>
        </form>
      </div>
    </div>
  );
}