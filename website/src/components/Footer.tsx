import { RotateCcw } from 'lucide-react';
import { REPO_URL } from '../data/artifacts';

interface FooterProps {
  onReplayIntro: () => void;
}

export function Footer({ onReplayIntro }: FooterProps) {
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
          <a href="./firewall.md">Firewall Guide</a>
          <a href="./failure-modes.md">Troubleshooting</a>
          <a href="../README.md">README</a>
        </div>
      </div>
    </footer>
  );
}
