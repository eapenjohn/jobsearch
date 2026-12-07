import { NavLink, Outlet } from 'react-router';
import styles from './AppShell.module.css';

const NAV_ITEMS = [
  { to: '/', label: 'New openings', end: true },
  { to: '/applied', label: 'Applied' },
  { to: '/sources', label: 'Sources' },
] as const;

export function AppShell() {
  return (
    <div className={styles.shell}>
      <a className={styles.skipLink} href="#main">
        Skip to content
      </a>
      <header className={styles.header}>
        <div className={styles.headerInner}>
          <NavLink to="/" className={styles.brand} aria-label="Job Tracker home">
            <span className={styles.logo} aria-hidden="true" />
            Job Tracker
          </NavLink>
          <nav aria-label="Main" className={styles.nav}>
            {NAV_ITEMS.map((item) => (
              <NavLink
                key={item.to}
                to={item.to}
                end={'end' in item ? item.end : false}
                className={({ isActive }) =>
                  isActive ? `${styles.navLink} ${styles.active}` : styles.navLink
                }
              >
                {item.label}
              </NavLink>
            ))}
          </nav>
        </div>
      </header>
      <main id="main" className={styles.main} tabIndex={-1}>
        <Outlet />
      </main>
    </div>
  );
}
