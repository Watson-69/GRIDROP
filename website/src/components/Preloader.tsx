import { useEffect, useState } from 'react';

interface PreloaderProps {
  reducedMotion: boolean;
  replayKey: number;
}

// 8x5 (40 tiles) staggered center-out peel delays (~450ms wave span + 320ms tile transition)
const COLS = 8;
const ROWS = 5;
const TILES = Array.from({ length: COLS * ROWS }, (_, idx) => {
  const row = Math.floor(idx / COLS);
  const col = idx % COLS;
  const distFromCenter = Math.hypot(col - 3.5, row - 2);
  const jitter = ((row * 7 + col * 13) % 5) * 26;
  return {
    id: idx,
    delayMs: Math.round(distFromCenter * 62 + jitter),
  };
});

const HOLD_BEFORE_PEEL_MS = 1450;
const PEEL_CLEANUP_MS = 820;

export function Preloader({ reducedMotion, replayKey }: PreloaderProps) {
  const [visible, setVisible] = useState<boolean>(() => !reducedMotion);
  const [exiting, setExiting] = useState(false);

  const dismiss = (immediate = false) => {
    setExiting(true);
    window.setTimeout(
      () => setVisible(false),
      reducedMotion || immediate ? 160 : PEEL_CLEANUP_MS
    );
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
      dismiss(true);
      return;
    }

    const startPeelTimer = window.setTimeout(() => {
      setExiting(true);
    }, HOLD_BEFORE_PEEL_MS);

    const hideTimer = window.setTimeout(() => {
      setVisible(false);
    }, HOLD_BEFORE_PEEL_MS + PEEL_CLEANUP_MS);

    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') dismiss(true);
    };
    window.addEventListener('keydown', onKey);

    return () => {
      window.clearTimeout(startPeelTimer);
      window.clearTimeout(hideTimer);
      window.removeEventListener('keydown', onKey);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [visible, reducedMotion, replayKey]);

  if (!visible) return null;

  return (
    <div
      className={`preloader ${exiting ? 'is-exiting' : ''}`}
      aria-hidden="true"
      onClick={() => dismiss(true)}
    >
      <div className="preloader-pixel-grid">
        {TILES.map((tile) => (
          <span
            key={tile.id}
            className="preloader-tile"
            style={{ transitionDelay: exiting ? `${tile.delayMs}ms` : '0ms' }}
          />
        ))}
      </div>

      <div className="preloader-emblem">
        <img src="./assets/gripdrop-icon.svg" alt="" width={44} height={44} className="preloader-mark" />
        <div className="preloader-wordmark">
          <span>GRIPDROP®</span>
          <small>DIRECT LAN P2P • ZERO CLOUD</small>
        </div>
      </div>

      <span className="preloader-skip-hint">CLICK OR PRESS ESC TO SKIP</span>
    </div>
  );
}
