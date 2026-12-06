import { useState } from 'react';
import { Menu, X } from 'lucide-react';
import { REPO_URL } from '../data/artifacts';
import type { AppRoute } from './DocPages';

interface HeaderProps {
  route: AppRoute;
  onNavigate: (route: AppRoute, anchor?: string) => void;
}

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
          <a
            href="#/#overview"
            className={`nav-link ${route === 'home' ? 'is-current' : ''}`}
            onClick={(e) => {
              e.preventDefault();
              go('home', 'overview');
            }}
          >
            Overview
          </a>
          <a
            href="#/#features"
            className="nav-link"
            onClick={(e) => {
              e.preventDefault();
              go('home', 'features');
            }}
          >
            Features
          </a>
          <a
            href="#/#downloads"
            className="nav-link"
            onClick={(e) => {
              e.preventDefault();
              go('home', 'downloads');
            }}
          >
            Downloads
          </a>
          <a
            href="#/firewall"
            className={`nav-link ${route === 'firewall' || route === 'troubleshooting' || route === 'readme' ? 'is-current' : ''}`}
            onClick={(e) => {
              e.preventDefault();
              go('firewall');
            }}
          >
            Docs
          </a>
          <a
            href={REPO_URL}
            target="_blank"
            rel="noopener noreferrer"
            className="nav-link"
          >
            Source
          </a>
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
          <a
            href="#/#overview"
            className="mobile-nav-link"
            onClick={(e) => {
              e.preventDefault();
              go('home', 'overview');
            }}
          >
            Overview
          </a>
          <a
            href="#/#features"
            className="mobile-nav-link"
            onClick={(e) => {
              e.preventDefault();
              go('home', 'features');
            }}
          >
            Features
          </a>
          <a
            href="#/#downloads"
            className="mobile-nav-link"
            onClick={(e) => {
              e.preventDefault();
              go('home', 'downloads');
            }}
          >
            Downloads
          </a>
          <a
            href="#/firewall"
            className="mobile-nav-link"
            onClick={(e) => {
              e.preventDefault();
              go('firewall');
            }}
          >
            Firewall Guide
          </a>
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
          <a
            href={REPO_URL}
            target="_blank"
            rel="noopener noreferrer"
            className="mobile-nav-link"
            onClick={() => setMobileOpen(false)}
          >
            GitHub Repository ↗
          </a>
        </nav>
      )}
    </header>
  );
}
