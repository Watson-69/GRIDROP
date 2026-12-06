import { useEffect, useState } from 'react';

interface PreloaderProps {
  reducedMotion: boolean;
}

export function Preloader({ reducedMotion }: PreloaderProps) {
  const [done, setDone] = useState(reducedMotion);

  useEffect(() => {
    if (reducedMotion) {
      setDone(true);
      return;
    }
    const timer = window.setTimeout(() => setDone(true), 420);
    return () => window.clearTimeout(timer);
  }, [reducedMotion]);

  if (done) return null;

  return (
    <div
      className="preloader"
      aria-hidden="true"
      onClick={() => setDone(true)}
    >
      <div className="preloader-card">
        <img
          src="./assets/gripdrop-icon.svg"
          alt=""
          width={40}
          height={40}
          className="preloader-icon"
        />
        <span className="preloader-text">GRIPDROP</span>
      </div>
    </div>
  );
}
