import { useEffect, useState } from 'react';
import { ARTIFACTS } from './data/artifacts';
import { Preloader } from './components/Preloader';
import { Header } from './components/Header';
import { Hero } from './components/Hero';
import { Features } from './components/Features';
import { Downloads } from './components/Downloads';
import { Footer } from './components/Footer';

export function App() {
  const [replayKey, setReplayKey] = useState(0);
  const [reducedMotion, setReducedMotion] = useState<boolean>(() =>
    typeof window !== 'undefined'
      ? window.matchMedia('(prefers-reduced-motion: reduce)').matches
      : false
  );
  const [availability, setAvailability] = useState<
    Record<'android' | 'windows', 'checking' | 'available' | 'unavailable'>
  >({
    android: 'checking',
    windows: 'checking',
  });

  useEffect(() => {
    const mq = window.matchMedia('(prefers-reduced-motion: reduce)');
    const onChange = (ev: MediaQueryListEvent) => setReducedMotion(ev.matches);
    mq.addEventListener('change', onChange);
    return () => mq.removeEventListener('change', onChange);
  }, []);

  useEffect(() => {
    if (!window.location.protocol.startsWith('http')) {
      setAvailability({ android: 'available', windows: 'available' });
      return;
    }

    let cancelled = false;
    ARTIFACTS.forEach(async (artifact) => {
      try {
        const res = await fetch(artifact.primaryHref, { method: 'HEAD' });
        if (!cancelled) {
          setAvailability((prev) => ({
            ...prev,
            [artifact.id]: res.ok ? 'available' : 'unavailable',
          }));
        }
      } catch {
        if (!cancelled) {
          setAvailability((prev) => ({
            ...prev,
            [artifact.id]: 'unavailable',
          }));
        }
      }
    });

    return () => {
      cancelled = true;
    };
  }, []);

  return (
    <>
      <Preloader reducedMotion={reducedMotion} replayKey={replayKey} />
      <a className="skip-link" href="#main-content">
        Skip to main content
      </a>
      <Header />
      <main id="main-content">
        <Hero availability={availability} reducedMotion={reducedMotion} />
        <Features />
        <Downloads availability={availability} />
      </main>
      <Footer onReplayIntro={() => setReplayKey((k) => k + 1)} />
    </>
  );
}
