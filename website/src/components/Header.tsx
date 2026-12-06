import { useState } from 'react';
import { Menu, X } from 'lucide-react';
import { REPO_URL } from '../data/artifacts';
import type { AppRoute } from './DocPages';

interface HeaderProps {
  route: AppRoute;
  onNavigate: (route: AppRoute, anchor?: string) => void;
}

interface NavItem {
  label: string;
  mobileLabel?: string;
  href: string;
  route?: AppRoute;
  anchor?: string;
  external?: boolean;
  isActive?: (currentRoute: AppRoute) => boolean;
}

const NAV_ITEMS: NavItem[] = [
  {
    label: 'Overview',
    href: '#/#overview',
    route: 'home',
    anchor: 'overview',
    isActive: (r) => r === 'home',
  },
  {
    label: 'Features',
    href: '#/#features',
    route: 'home',
    anchor: 'features',
  },
  {
    label: 'Downloads',
    href: '#/#downloads',
    route: 'home',
    anchor: 'downloads',
  },
  {
    label: 'Docs',
    mobileLabel: 'Firewall Guide',
    href: '#/firewall',
    route: 'firewall',
    isActive: (r) => r === 'firewall' || r === 'troubleshooting' || r === 'readme',
  },
  {
    label: 'Source',
    mobileLabel: 'GitHub Repository ↗',
    href: REPO_URL,
    external: true,
  },
];

export function Header({ route, onNavigate }: HeaderProps) {
  const [mobileOpen, setMobileOpen] = useState(false);

  const go = (targetRoute: AppRoute, anchor?: string) => {
    setMobileOpen(false);
    onNavigate(targetRoute, anchor);
  };

  return (
    <header className="site-header">
      <div className="container header-inner">
        <a
          href="#/"
          className="brand"
          aria-label="GripDrop home"
          onClick={(e) => {
            e.preventDefault();
            go('home', 'overview');
          }}
        >
          <img
            src="./assets/gripdrop-icon.svg"
            alt="GripDrop mark"
            width={30}
            height={30}
            className="brand-logo"
          />
          <span className="brand-name">
            GRIPDROP<sup className="brand-reg">®</sup>
          </span>
          <span className="version-badge">v1.0.0</span>
        </a>

        <nav className="nav-desktop" aria-label="Primary navigation">
          {NAV_ITEMS.map((item) =>
            item.external ? (
              <a
                key={item.label}
                href={item.href}
                target="_blank"
                rel="noopener noreferrer"
                className="nav-link"
              >
                {item.label}
              </a>
            ) : (
              <a
                key={item.label}
                href={item.href}
                className={`nav-link ${item.isActive?.(route) ? 'is-current' : ''}`}
                onClick={(e) => {
                  e.preventDefault();
                  if (item.route) go(item.route, item.anchor);
                }}
              >
                {item.label}
              </a>
            )
          )}
        </nav>

        <div className="header-actions">
          <a
            href="#/#downloads"
            className="btn btn-primary btn-sm"
            onClick={(e) => {
              e.preventDefault();
              go('home', 'downloads');
            }}
          >
            Downloads
          </a>

          <button
            type="button"
            className="menu-toggle"
            aria-expanded={mobileOpen}
            aria-controls="mobile-nav"
            aria-label={mobileOpen ? 'Close navigation menu' : 'Open navigation menu'}
            onClick={() => setMobileOpen((prev) => !prev)}
          >
            {mobileOpen ? <X size={18} /> : <Menu size={18} />}
          </button>
        </div>
      </div>

      {mobileOpen && (
        <nav id="mobile-nav" className="mobile-nav" aria-label="Mobile navigation">
          {NAV_ITEMS.map((item) =>
            item.external ? (
              <a
                key={item.label}
                href={item.href}
                target="_blank"
                rel="noopener noreferrer"
                className="mobile-nav-link"
                onClick={() => setMobileOpen(false)}
              >
                {item.mobileLabel ?? item.label}
              </a>
            ) : (
              <a
                key={item.label}
                href={item.href}
                className="mobile-nav-link"
                onClick={(e) => {
                  e.preventDefault();
                  if (item.route) go(item.route, item.anchor);
                }}
              >
                {item.mobileLabel ?? item.label}
              </a>
            )
          )}
          <a
            href="#/troubleshooting"
            className="mobile-nav-link"
            onClick={(e) => {
              e.preventDefault();
              go('troubleshooting');
            }}
          >
            Troubleshooting
          </a>
        </nav>
      )}
    </header>
  );
}
