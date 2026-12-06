import { useCallback, useEffect, useRef, useState } from 'react';

interface PreloaderProps {
  reducedMotion: boolean;
  replayKey: number;
}

// 10x6 (60 tiles) radial center-out pixel peel (~289ms wave span + 380ms GPU transition)
const COLS = 10;
const ROWS = 6;
const TILES = Array.from({ length: COLS * ROWS }, (_, idx) => {
  const row = Math.floor(idx / COLS);
  const col = idx % COLS;
  const distFromCenter = Math.hypot(col - (COLS - 1) / 2, row - (ROWS - 1) / 2);
  const jitter = ((row * 7 + col * 13) % 4) * 14;
  return {
    id: idx,
    delayMs: Math.round(distFromCenter * 48 + jitter),
  };
});

const HOLD_BEFORE_PEEL_MS = 1150;
const PEEL_CLEANUP_MS = 740;
const QUICK_DISMISS_MS = 220;

export function Preloader({ reducedMotion, replayKey }: PreloaderProps) {
  const [visible, setVisible] = useState<boolean>(() => !reducedMotion);
  const [exiting, setExiting] = useState(false);
  const [quickExit, setQuickExit] = useState(false);
  const timersRef = useRef<number[]>([]);
  const rafRef = useRef<number | null>(null);
  const exitingRef = useRef(false);

  const clearScheduled = useCallback(() => {
    timersRef.current.forEach((id) => window.clearTimeout(id));
    timersRef.current = [];
    if (rafRef.current !== null) {
      window.cancelAnimationFrame(rafRef.current);
      rafRef.current = null;
    }
  }, []);

  const dismiss = useCallback(
    (immediate = false) => {
      if (exitingRef.current) return;
      exitingRef.current = true;
      clearScheduled();
      if (immediate) setQuickExit(true);
      setExiting(true);
      const hideId = window.setTimeout(
        () => setVisible(false),
        reducedMotion || immediate ? QUICK_DISMISS_MS : PEEL_CLEANUP_MS
      );
      timersRef.current.push(hideId);
    },
    [clearScheduled, reducedMotion]
  );

  useEffect(() => {
    if (replayKey > 0 && !reducedMotion) {
      clearScheduled();
      exitingRef.current = false;
      setQuickExit(false);
      setExiting(false);
      setVisible(true);
    }
  }, [replayKey, reducedMotion, clearScheduled]);

  useEffect(() => {
    if (!visible) return;
    if (reducedMotion) {
      setVisible(false);
      return;
    }

    exitingRef.current = false;

    const peelId = window.setTimeout(() => {
      rafRef.current = window.requestAnimationFrame(() => {
        exitingRef.current = true;
        setExiting(true);
      });
    }, HOLD_BEFORE_PEEL_MS);

    const hideId = window.setTimeout(() => {
      setVisible(false);
    }, HOLD_BEFORE_PEEL_MS + PEEL_CLEANUP_MS);

    timersRef.current.push(peelId, hideId);

    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') dismiss(true);
    };
    window.addEventListener('keydown', onKey);

    return () => {
      clearScheduled();
      window.removeEventListener('keydown', onKey);
    };
  }, [visible, reducedMotion, replayKey, dismiss, clearScheduled]);

  if (!visible) return null;

  return (
    <div
      className={`preloader ${exiting ? 'is-exiting' : ''} ${quickExit ? 'is-quick-exit' : ''}`}
      aria-hidden="true"
      onClick={() => dismiss(true)}
    >
      <div className="preloader-pixel-grid">
        {TILES.map((tile) => (
          <span
            key={tile.id}
            className="preloader-tile"
            style={{ transitionDelay: quickExit ? '0ms' : `${tile.delayMs}ms` }}
          />
        ))}
      </div>

      <div className="preloader-ambient" />

      <div className="preloader-emblem">
        <div className="preloader-emblem-row">
          <img
            src="./assets/gripdrop-icon.svg"
            alt=""
            width={44}
            height={44}
            className="preloader-mark"
          />
          <div className="preloader-wordmark">
            <span>GRIPDROP®</span>
            <small>DIRECT LAN P2P • ZERO CLOUD</small>
          </div>
        </div>
        <div className="preloader-progress-track">
          <span className="preloader-progress-fill" />
        </div>
      </div>

      <span className="preloader-skip-hint">CLICK OR PRESS ESC TO SKIP</span>
    </div>
  );
}
