import { useCallback, useEffect, useState } from 'react';
import { ARTIFACTS, isExternalHref } from './data/artifacts';
import { Preloader } from './components/Preloader';
import { Header } from './components/Header';
import { Hero } from './components/Hero';
import { Features } from './components/Features';
import { Downloads } from './components/Downloads';
import { DocPages, type AppRoute } from './components/DocPages';
import { Footer } from './components/Footer';

export type ArtifactAvailability = 'checking' | 'local' | 'remote';
function parseHashRoute(hash: string): { route: AppRoute; anchor?: string } {
  const clean = hash.replace(/^#\/?/, '').toLowerCase();
  if (clean === 'firewall') return { route: 'firewall' };
  if (clean === 'troubleshooting') return { route: 'troubleshooting' };
  if (clean === 'readme') return { route: 'readme' };
  if (clean === 'overview' || clean === 'features' || clean === 'downloads') {
    return { route: 'home', anchor: clean };
  }
  return { route: 'home' };
}

export function App() {
  const [replayKey, setReplayKey] = useState(0);
  const [route, setRoute] = useState<AppRoute>(() =>
    typeof window !== 'undefined' ? parseHashRoute(window.location.hash).route : 'home'
  );
  const [reducedMotion, setReducedMotion] = useState<boolean>(() =>
    typeof window !== 'undefined'
      ? window.matchMedia('(prefers-reduced-motion: reduce)').matches
      : false
  );
  const [availability, setAvailability] = useState<
    Record<'android' | 'windows', ArtifactAvailability>
  >({
    android: 'checking',
    windows: 'checking',
  });

  const navigate = useCallback((nextRoute: AppRoute, anchor?: string) => {
    setRoute(nextRoute);
    const targetHash =
      nextRoute === 'home' ? (anchor ? `#${anchor}` : '#/') : `#/${nextRoute}`;
    if (window.location.hash !== targetHash) {
      window.history.pushState(null, '', targetHash);
    }

    window.requestAnimationFrame(() => {
      if (nextRoute === 'home' && anchor) {
        document.getElementById(anchor)?.scrollIntoView({ behavior: 'smooth' });
      } else {
        window.scrollTo({ top: 0, behavior: 'auto' });
      }
    });
  }, []);

  useEffect(() => {
    const onHashChange = () => {
      const parsed = parseHashRoute(window.location.hash);
      setRoute(parsed.route);
      if (parsed.route === 'home' && parsed.anchor) {
        window.requestAnimationFrame(() => {
          document.getElementById(parsed.anchor!)?.scrollIntoView();
        });
      } else {
        window.scrollTo({ top: 0, behavior: 'auto' });
      }
    };
    window.addEventListener('hashchange', onHashChange);
    return () => window.removeEventListener('hashchange', onHashChange);
  }, []);

  useEffect(() => {
    const mq = window.matchMedia('(prefers-reduced-motion: reduce)');
    const onChange = (ev: MediaQueryListEvent) => setReducedMotion(ev.matches);
    mq.addEventListener('change', onChange);
    return () => mq.removeEventListener('change', onChange);
  }, []);

  useEffect(() => {
    if (!window.location.protocol.startsWith('http')) {
      setAvailability({ android: 'local', windows: 'local' });
      return;
    }

    let cancelled = false;
    ARTIFACTS.forEach(async (artifact) => {
      if (isExternalHref(artifact.primaryHref)) {
        if (!cancelled) {
          setAvailability((prev) => ({
            ...prev,
            [artifact.id]: 'local',
          }));
        }
        return;
      }

      try {
        const res = await fetch(artifact.primaryHref, { method: 'HEAD' });
        if (!cancelled) {
          setAvailability((prev) => ({
            ...prev,
            [artifact.id]: res.ok ? 'local' : 'remote',
          }));
        }
      } catch {
        if (!cancelled) {
          setAvailability((prev) => ({
            ...prev,
            [artifact.id]: 'remote',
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
      <Header route={route} onNavigate={navigate} />
      <main id="main-content">
        {route === 'home' ? (
          <>
            <Hero availability={availability} reducedMotion={reducedMotion} />
            <Features />
            <Downloads availability={availability} />
          </>
        ) : (
          <DocPages route={route} onNavigate={navigate} />
        )}
      </main>
      <Footer onReplayIntro={() => setReplayKey((k) => k + 1)} onNavigate={navigate} />
    </>
  );
}
