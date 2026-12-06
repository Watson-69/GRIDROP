import { useEffect, useState } from 'react';

interface PreloaderProps {
  reducedMotion: boolean;
  replayKey: number;
}

const PRELOADER_SESSION_KEY = 'gripdrop_intro_seen_v2';

// 8x5 (40 tiles) deterministic staggered reveal wave inspired by pixel-transition masks
const COLS = 8;
const ROWS = 5;
const TILES = Array.from({ length: COLS * ROWS }, (_, idx) => {
  const row = Math.floor(idx / COLS);
  const col = idx % COLS;
  // Center-out + slight pseudo-random offset so blocks peel cleanly without harsh flashing
  const distFromCenter = Math.hypot(col - 3.5, row - 2);
  const jitter = ((row * 7 + col * 13) % 5) * 18;
  return {
    id: idx,
    delayMs: Math.round(distFromCenter * 46 + jitter),
  };
});

export function Preloader({ reducedMotion, replayKey }: PreloaderProps) {
  const [visible, setVisible] = useState<boolean>(() => {
    if (reducedMotion) return false;
    try {
      return window.sessionStorage.getItem(PRELOADER_SESSION_KEY) !== '1';
    } catch {
      return true;
    }
  });
  const [exiting, setExiting] = useState(false);

  const dismiss = () => {
    setExiting(true);
    try {
      window.sessionStorage.setItem(PRELOADER_SESSION_KEY, '1');
    } catch {
      // Ignore restricted storage
    }
    window.setTimeout(() => setVisible(false), reducedMotion ? 60 : 380);
  };

  useEffect(() => {
    if (replayKey > 0 && !reducedMotion) {
      setExiting(false);
      setVisible(true);
    }
  }, [replayKey, reducedMotion]);

  useEffect(() => {
    if (!visible) return;
    if (reducedMotion) {
      dismiss();
      return;
    }
    const timer = window.setTimeout(dismiss, 340);
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') dismiss();
    };
    window.addEventListener('keydown', onKey);
    return () => {
      window.clearTimeout(timer);
      window.removeEventListener('keydown', onKey);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [visible, reducedMotion, replayKey]);

  if (!visible) return null;

  return (
    <div
      className={`preloader ${exiting ? 'is-exiting' : ''}`}
      aria-hidden="true"
      onClick={dismiss}
    >
      <div className="preloader-pixel-grid">
        {TILES.map((tile) => (
          <span
            key={tile.id}
            className="preloader-tile"
            style={{ transitionDelay: `${tile.delayMs}ms` }}
          />
        ))}
      </div>

      <div className="preloader-emblem">
        <img src="./assets/gripdrop-icon.svg" alt="" width={38} height={38} />
        <div className="preloader-wordmark">
          <span>GRIPDROP</span>
          <small>LOCAL LAN P2P</small>
        </div>
      </div>
    </div>
  );
}
