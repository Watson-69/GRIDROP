import { useState } from 'react';
import { Menu, X } from 'lucide-react';
import { REPO_URL } from '../data/artifacts';

export function Header() {
  const [mobileOpen, setMobileOpen] = useState(false);

  return (
    <header className="site-header">
      <div className="container header-inner">
        <a href="#overview" className="brand" aria-label="GripDrop home">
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
          <a href="#overview" className="nav-link">Overview</a>
          <a href="#features" className="nav-link">Features</a>
          <a href="#downloads" className="nav-link">Downloads</a>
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
          <a href="#downloads" className="btn btn-primary btn-sm">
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
          <a href="#overview" className="mobile-nav-link" onClick={() => setMobileOpen(false)}>
            Overview
          </a>
          <a href="#features" className="mobile-nav-link" onClick={() => setMobileOpen(false)}>
            Features
          </a>
          <a href="#downloads" className="mobile-nav-link" onClick={() => setMobileOpen(false)}>
            Downloads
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
