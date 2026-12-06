import { RotateCcw } from 'lucide-react';
import { REPO_URL } from '../data/artifacts';
import type { AppRoute } from './DocPages';

interface FooterProps {
  onReplayIntro: () => void;
  onNavigate: (route: AppRoute, anchor?: string) => void;
}

export function Footer({ onReplayIntro, onNavigate }: FooterProps) {
  return (
    <footer className="site-footer">
      <div className="container footer-inner">
        <div className="footer-brand">
          <img src="./assets/gripdrop-icon.svg" alt="" width={22} height={22} />
          <span>
            <strong>GRIPDROP®</strong> v1.0.0 — Direct LAN File Transfer
          </span>
        </div>
        <div className="footer-links">
          <button
            type="button"
            className="footer-action-btn"
            onClick={onReplayIntro}
          >
            <RotateCcw size={13} aria-hidden="true" />
            <span>Replay Intro</span>
          </button>
          <a href={REPO_URL} target="_blank" rel="noopener noreferrer">
            GitHub Repo
          </a>
          <a
            href="#/firewall"
            onClick={(e) => {
              e.preventDefault();
              onNavigate('firewall');
            }}
          >
            Firewall Guide
          </a>
          <a
            href="#/troubleshooting"
            onClick={(e) => {
              e.preventDefault();
              onNavigate('troubleshooting');
            }}
          >
            Troubleshooting
          </a>
          <a
            href="#/readme"
            onClick={(e) => {
              e.preventDefault();
              onNavigate('readme');
            }}
          >
            README
          </a>
        </div>
      </div>
    </footer>
  );
}
