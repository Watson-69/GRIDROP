import { useEffect, useState } from 'react';

interface PreloaderProps {
  reducedMotion: boolean;
}

const PRELOADER_SESSION_KEY = 'gripdrop_intro_seen';

// 4x4 geometric tile delays calibrated for a crisp, calm mask resolve (~320ms total)
const PIXEL_BLOCKS = [
  0, 45, 90, 135,
  45, 90, 135, 180,
  90, 135, 180, 225,
  135, 180, 225, 270,
];

export function Preloader({ reducedMotion }: PreloaderProps) {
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
      // Ignore storage restrictions
    }
    window.setTimeout(() => setVisible(false), reducedMotion ? 80 : 260);
  };

  useEffect(() => {
    if (!visible) return;
    if (reducedMotion) {
      dismiss();
      return;
    }
    const timer = window.setTimeout(dismiss, 360);
    return () => window.clearTimeout(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [reducedMotion]);

  if (!visible) return null;

  return (
    <div
      className={`preloader ${exiting ? 'is-exiting' : ''}`}
      aria-hidden="true"
      onClick={dismiss}
    >
      <div className="preloader-grid">
        {PIXEL_BLOCKS.map((delayMs, idx) => (
          <span
            key={idx}
            className="preloader-tile"
            style={{ transitionDelay: `${delayMs}ms` }}
          />
        ))}
      </div>
      <div className="preloader-emblem">
        <img src="./assets/gripdrop-icon.svg" alt="" width={36} height={36} />
        <span>GRIPDROP</span>
      </div>
    </div>
  );
}
