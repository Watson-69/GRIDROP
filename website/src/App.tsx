import { useEffect, useState } from 'react';
import { ARTIFACTS, THEME_PRESETS, type ThemeKey } from './data/artifacts';
import { Preloader } from './components/Preloader';
import { Header } from './components/Header';
import { Hero } from './components/Hero';
import { Features } from './components/Features';
import { Downloads } from './components/Downloads';
import { Footer } from './components/Footer';

export function App() {
  const [themeKey, setThemeKey] = useState<ThemeKey>('graphite');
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
    const preset = THEME_PRESETS.find((t) => t.key === themeKey) ?? THEME_PRESETS[0];
    const root = document.documentElement.style;
    root.setProperty('--bg', preset.bg);
    root.setProperty('--surface', preset.surface);
    root.setProperty('--elevated', preset.elevated);
    root.setProperty('--border', preset.border);
    root.setProperty('--accent', preset.accent);
    root.setProperty('--sand', preset.sand);
    root.setProperty('--success', preset.success);
  }, [themeKey]);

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
      <Preloader reducedMotion={reducedMotion} />
      <a className="skip-link" href="#main-content">
        Skip to main content
      </a>
      <Header activeTheme={themeKey} onThemeChange={setThemeKey} />
      <main id="main-content">
        <Hero availability={availability} />
        <Features />
        <Downloads availability={availability} />
      </main>
      <Footer />
    </>
  );
}
