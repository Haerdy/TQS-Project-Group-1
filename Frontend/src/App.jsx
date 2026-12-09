import { useState } from 'react';
import { api } from './api';
import { PERSONAS, ROLE_LABEL, fleetName } from './seed';
import NewOrder from './pages/NewOrder';
import { OrderDetail, OrderList } from './pages/Orders';
import Fleet from './pages/Fleet';
import Alerts from './pages/Alerts';
import { Hospitals, Reports } from './pages/Platform';

const NAV = {
  END_USER: [
    { id: 'new', label: 'New order', icon: '＋' },
    { id: 'orders', label: 'My orders', icon: '☰' },
  ],
  SYSTEM_ADMIN: [
    { id: 'fleet', label: 'Fleet', icon: '◎' },
    { id: 'orders', label: 'Orders', icon: '☰' },
    { id: 'alerts', label: 'Alerts', icon: '!' },
  ],
  PLATFORM_ADMIN: [
    { id: 'hospitals', label: 'Hospitals', icon: '⌂' },
    { id: 'reports', label: 'Revenue', icon: '€' },
  ],
};

const loadUser = () => {
  try {
    return PERSONAS.find((p) => p.id === localStorage.getItem('tl-user')) || null;
  } catch {
    return null;
  }
};

export default function App() {
  const [user, setUser] = useState(loadUser);
  const [page, setPage] = useState(() => (user ? NAV[user.role][0].id : null));
  const [order, setOrder] = useState(null);
  const [flash, setFlash] = useState(null);

  const login = (p) => {
    try { localStorage.setItem('tl-user', p.id); } catch { /* ignore */ }
    setUser(p);
    setPage(NAV[p.role][0].id);
    setOrder(null);
  };
  const logout = () => {
    try { localStorage.removeItem('tl-user'); } catch { /* ignore */ }
    setUser(null);
  };
  const go = (id) => {
    setPage(id);
    setOrder(null);
    setFlash(null);
  };

  if (!user) return <Login onPick={login} />;

  const nav = NAV[user.role];
  const title = order ? 'Order details' : nav.find((n) => n.id === page)?.label;

  let content;
  if (order) {
    content = <OrderDetail initial={order} canCancel={user.role === 'END_USER'} onBack={() => setOrder(null)} />;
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
    content = <OrderList title="My orders" showTrack load={() => api.ordersByUser(user.id)} deps={[user.id]} onOpen={setOrder} />;
  } else if (page === 'orders') {
    content = <OrderList title={`Orders · ${fleetName(user.fleetId)}`} load={() => api.ordersByFleet(user.fleetId)} deps={[user.fleetId]} onOpen={setOrder} />;
  } else if (page === 'fleet') {
    content = <Fleet user={user} />;
  } else if (page === 'alerts') {
    content = <Alerts user={user} />;
  } else if (page === 'hospitals') {
    content = <Hospitals user={user} />;
  } else if (page === 'reports') {
    content = <Reports />;
  }

  return (
    <div className="shell">
      <aside className="sidebar">
        <div className="brand">
          <span className="brand-mark">✦</span> TäheLaev
        </div>
        <nav>
          {nav.map((n) => (
            <button key={n.id} className={`nav-item ${page === n.id && !order ? 'active' : ''}`} onClick={() => go(n.id)}>
              <span className="nav-icon">{n.icon}</span>
              {n.label}
            </button>
          ))}
        </nav>
        <div className="me">
          <div className="avatar">{user.name.split(' ').map((w) => w[0]).slice(0, 2).join('')}</div>
          <div className="grow">
            <div className="me-name">{user.name}</div>
            <div className="muted small">{user.fleetId ? fleetName(user.fleetId) : ROLE_LABEL[user.role]}</div>
          </div>
          <button className="btn btn-ghost btn-sm" onClick={logout} title="Log out" aria-label="Log out">↩</button>
        </div>
      </aside>
      <main className="main">
        <header className="topbar">
          <h1>{title}</h1>
          <span className="role-pill">{ROLE_LABEL[user.role]}</span>
        </header>
        {flash && (
          <div className="notice notice-success">
            <span>✓ {flash}</span>
            <button className="link" onClick={() => setFlash(null)} aria-label="Dismiss">×</button>
          </div>
        )}
        {content}
      </main>
    </div>
  );
}

function Login({ onPick }) {
  const groups = ['END_USER', 'SYSTEM_ADMIN', 'PLATFORM_ADMIN'];
  return (
    <div className="login">
      <div className="login-card">
        <div className="brand big">
          <span className="brand-mark">✦</span> TäheLaev
        </div>
        <p className="muted">Autonomous medicine delivery for hospitals. Choose a demo account to sign in.</p>
        {groups.map((g) => (
          <div key={g} className="login-group">
            <h3>{ROLE_LABEL[g]}</h3>
            {PERSONAS.filter((p) => p.role === g).map((p) => (
              <button key={p.id} className="persona" onClick={() => onPick(p)}>
                <div className="avatar">{p.name.split(' ').map((w) => w[0]).slice(0, 2).join('')}</div>
                <div className="grow">
                  <strong>{p.name}</strong>
                  <div className="muted small">{p.fleetId ? fleetName(p.fleetId) : 'All hospitals'}</div>
                </div>
                <span className="muted">→</span>
              </button>
            ))}
          </div>
        ))}
      </div>
    </div>
  );
}
