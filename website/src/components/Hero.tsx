import { useLayoutEffect, useRef, useState } from 'react';
import {
  Smartphone,
  Monitor,
  Laptop,
  CheckCircle2,
  Wifi,
  QrCode,
  FileText,
  ArrowRight,
  ChevronLeft,
  ChevronRight,
} from 'lucide-react';
import { ARTIFACTS, RELEASES_URL, isExternalHref } from '../data/artifacts';

type PreviewPlatform = 'mobile' | 'laptop' | 'macos';

interface HeroProps {
  availability: Record<'android' | 'windows', 'checking' | 'available' | 'unavailable'>;
  reducedMotion: boolean;
}

const PLATFORM_TABS: { id: PreviewPlatform; label: string }[] = [
  { id: 'mobile', label: 'Mobile' },
  { id: 'laptop', label: 'Laptop' },
  { id: 'macos', label: 'macOS' },
];

const PREVIEW_STATES: Record<
  PreviewPlatform,
  {
    badge: string;
    subtitle: string;
    primaryCta: string;
    pairingHint: string;
    controlHint: string;
  }
> = {
  mobile: {
    badge: 'Android App',
    subtitle: 'One-handed single-column queue',
    primaryCta: 'Send to Laptop',
    pairingHint: 'Common Wi-Fi or Camera QR',
    controlHint: 'Open • Remove • Prev / Next',
  },
  laptop: {
    badge: 'Windows WPF',
    subtitle: 'Two-column desktop Drop Workspace',
    primaryCta: 'Send to Pixel Phone',
    pairingHint: 'Common Wi-Fi or QR Link',
    controlHint: 'Ctrl+O Add • Show in Explorer',
  },
  macos: {
    badge: 'macOS Avalonia',
    subtitle: 'Finder drag-and-drop & sidebar hierarchy',
    primaryCta: 'Send to Peer Mac',
    pairingHint: 'Common Wi-Fi or QR Link',
    controlHint: '⌘O Add • Reveal in Finder',
  },
};

const SAMPLE_FILES = [
  { name: 'design-handoff.pdf', ext: 'PDF', size: '18.4 MB' },
  { name: 'release-notes.md', ext: 'MD', size: '42 KB' },
  { name: 'demo-clip.mp4', ext: 'MP4', size: '54.1 MB' },
];

export function Hero({ availability, reducedMotion }: HeroProps) {
  const [activePlatform, setActivePlatform] = useState<PreviewPlatform>('laptop');
  const [fileIdx, setFileIdx] = useState(0);

  // FLIP 1: Sliding active tab pill indicator
  const pillRef = useRef<HTMLSpanElement | null>(null);
  const tabRefs = useRef<Record<PreviewPlatform, HTMLButtonElement | null>>({
    mobile: null,
    laptop: null,
    macos: null,
  });
  const prevPillRectRef = useRef<DOMRect | null>(null);

  // FLIP 2: Real layout geometry transition on inner workspace cards (stacked on Mobile vs 2-col on Desktop)
  const queueBoxRef = useRef<HTMLDivElement | null>(null);
  const actionBoxRef = useRef<HTMLDivElement | null>(null);
  const prevCardsRectRef = useRef<{ queue?: DOMRect; action?: DOMRect }>({});

  const handlePlatformSwitch = (next: PreviewPlatform) => {
    if (next === activePlatform) return;
    if (queueBoxRef.current && actionBoxRef.current) {
      prevCardsRectRef.current = {
        queue: queueBoxRef.current.getBoundingClientRect(),
        action: actionBoxRef.current.getBoundingClientRect(),
      };
    }
    setActivePlatform(next);
  };

  useLayoutEffect(() => {
    const targetBtn = tabRefs.current[activePlatform];
    const pill = pillRef.current;
    if (targetBtn && pill) {
      pill.style.width = `${targetBtn.offsetWidth}px`;
      pill.style.height = `${targetBtn.offsetHeight}px`;
      pill.style.left = `${targetBtn.offsetLeft}px`;
      pill.style.top = `${targetBtn.offsetTop}px`;

      const lastRect = pill.getBoundingClientRect();
      const firstRect = prevPillRectRef.current;
      prevPillRectRef.current = lastRect;

      if (firstRect && !reducedMotion) {
        const dx = firstRect.left - lastRect.left;
        const sx = firstRect.width / Math.max(1, lastRect.width);
        if (Math.abs(dx) >= 1 || Math.abs(sx - 1) >= 0.01) {
          pill.animate(
            [
              { transform: `translateX(${dx}px) scaleX(${sx})` },
              { transform: 'translateX(0) scaleX(1)' },
            ],
            { duration: 260, easing: 'cubic-bezier(0.22, 1, 0.36, 1)' }
          );
        }
      }
    }

    // Play FLIP on workspace queue & action blocks when switching between 1-col Mobile and 2-col Desktop
    if (!reducedMotion) {
      const pairs: [HTMLDivElement | null, DOMRect | undefined][] = [
        [queueBoxRef.current, prevCardsRectRef.current.queue],
        [actionBoxRef.current, prevCardsRectRef.current.action],
      ];
      pairs.forEach(([el, first]) => {
        if (!el || !first) return;
        const last = el.getBoundingClientRect();
        const dx = first.left - last.left;
        const dy = first.top - last.top;
        const sx = first.width / Math.max(1, last.width);
        const sy = first.height / Math.max(1, last.height);
        if (Math.abs(dx) < 1 && Math.abs(dy) < 1 && Math.abs(sx - 1) < 0.01) return;
        el.animate(
          [
            {
              transformOrigin: 'top left',
              transform: `translate(${dx}px, ${dy}px) scale(${sx}, ${sy})`,
            },
            {
              transformOrigin: 'top left',
              transform: 'translate(0px, 0px) scale(1, 1)',
            },
          ],
          { duration: 290, easing: 'cubic-bezier(0.22, 1, 0.36, 1)' }
        );
      });
    }
    prevCardsRectRef.current = {};
  }, [activePlatform, reducedMotion]);

  const androidArtifact = ARTIFACTS.find((a) => a.id === 'android')!;
  const windowsArtifact = ARTIFACTS.find((a) => a.id === 'windows')!;
  const state = PREVIEW_STATES[activePlatform];
  const file = SAMPLE_FILES[fileIdx];

  return (
    <section id="overview" className="hero section">
      <div className="hero-dot-matrix" aria-hidden="true" />
      <div className="container hero-grid">
        <div className="hero-copy">
          <div className="eyebrow-pill shimmer-pill">
            <span className="status-dot" aria-hidden="true" />
            <span>Local Wi-Fi • Peer-to-Peer • No Cloud</span>
          </div>

          <h1 className="hero-title">
            Send files across your local network, directly.
          </h1>
          <p className="hero-subtitle">
            GripDrop connects your <strong>Android</strong> phone,{' '}
            <strong>Windows</strong> laptop, and <strong>Mac</strong> on the same
            Wi-Fi—with AES-256-GCM encryption, multi-stream chunking, and zero accounts.
          </p>

          <div className="hero-cta-row">
            {[
              {
                artifact: androidArtifact,
                Icon: Smartphone,
                variant: 'btn-primary',
                unavailableLabel: 'Android APK (Releases ↗)',
              },
              {
                artifact: windowsArtifact,
                Icon: Monitor,
                variant: 'btn-secondary',
                unavailableLabel: 'Windows EXE (Releases ↗)',
              },
            ].map(({ artifact, Icon, variant, unavailableLabel }) => {
              const isUnavailable = availability[artifact.id] === 'unavailable';
              const href = isUnavailable ? RELEASES_URL : artifact.primaryHref;
              const external = isUnavailable || isExternalHref(href);
              return (
                <a
                  key={artifact.id}
                  href={href}
                  download={external ? undefined : artifact.primaryDownloadName}
                  target={external ? '_blank' : undefined}
                  rel={external ? 'noopener noreferrer' : undefined}
                  className={`btn ${variant} btn-sheen`}
                >
                  <Icon size={17} aria-hidden="true" />
                  <span>{isUnavailable ? unavailableLabel : artifact.primaryLabel}</span>
                  <span className="btn-meta">
                    {isUnavailable ? 'GitHub' : artifact.sizeShort}
                  </span>
                </a>
              );
            })}
          </div>

          <p className="hero-note">
            Links point directly to repository build outputs. Requires peers on the same LAN (
            <code className="inline-code">UDP 52820</code> /{' '}
            <code className="inline-code">TCP 52821</code>).
          </p>
        </div>

        {/* Illustrative FLIP Product Preview */}
        <div className="hero-visual">
          <div className="visual-frame">
            <div className="preview-toolbar" role="tablist" aria-label="Workspace preview by platform">
              <span ref={pillRef} className="preview-active-pill" aria-hidden="true" />
              {PLATFORM_TABS.map((tab) => {
                const Icon =
                  tab.id === 'mobile'
                    ? Smartphone
                    : tab.id === 'laptop'
                      ? Monitor
                      : Laptop;
                const selected = activePlatform === tab.id;
                return (
                  <button
                    key={tab.id}
                    ref={(el) => {
                      tabRefs.current[tab.id] = el;
                    }}
                    type="button"
                    role="tab"
                    aria-selected={selected}
                    className={`preview-tab ${selected ? 'is-active' : ''}`}
                    onClick={() => handlePlatformSwitch(tab.id)}
                  >
                    <Icon size={14} aria-hidden="true" />
                    <span>{tab.label}</span>
                  </button>
                );
              })}
            </div>

            <div className="mock-workspace" role="tabpanel" aria-label={`${state.badge} preview`}>
              <div className="mock-header">
                <div>
                  <div className="mock-title">Drop Workspace</div>
                  <div className="mock-sub">
                    {state.badge} • {state.subtitle}
                  </div>
                </div>
                <span className="mock-status">
                  <CheckCircle2 size={13} aria-hidden="true" />
                  <span>Connected</span>
                </span>
              </div>

              <div className={`mock-layout layout-${activePlatform}`}>
                <div ref={queueBoxRef} className="mock-file-card">
                  <div className="mock-file-badge">{file.ext}</div>
                  <div className="mock-file-meta">
                    <div className="mock-file-name">
                      <FileText size={14} aria-hidden="true" />
                      <span>{file.name}</span>
                    </div>
                    <div className="mock-file-size">
                      {file.size} • File {fileIdx + 1} of {SAMPLE_FILES.length}
                    </div>
                  </div>
                  <div className="mock-pager">
                    <button
                      type="button"
                      className="mock-pager-btn"
                      aria-label="Previous sample file"
                      onClick={() =>
                        setFileIdx((i) => (i - 1 + SAMPLE_FILES.length) % SAMPLE_FILES.length)
                      }
                    >
                      <ChevronLeft size={14} aria-hidden="true" />
                    </button>
                    <button
                      type="button"
                      className="mock-pager-btn"
                      aria-label="Next sample file"
                      onClick={() => setFileIdx((i) => (i + 1) % SAMPLE_FILES.length)}
                    >
                      <ChevronRight size={14} aria-hidden="true" />
                    </button>
                  </div>
                </div>

                <div ref={actionBoxRef} className="mock-pair-row">
                  <div className="mock-chips">
                    <span className="mock-pair-chip">
                      <Wifi size={12} aria-hidden="true" /> Common Wi-Fi
                    </span>
                    <span className="mock-pair-chip">
                      <QrCode size={12} aria-hidden="true" /> QR Code
                    </span>
                  </div>
                  <span className="mock-send-cta">
                    <span>{state.primaryCta}</span>
                    <ArrowRight size={12} aria-hidden="true" />
                  </span>
                </div>
              </div>
            </div>

            <img
              src="./assets/transfer-flow.svg"
              alt="Illustrative diagram of Drop Workspace sending files across 4 parallel encrypted LAN streams"
              width={960}
              height={220}
              className="visual-svg"
            />

            <div className="visual-caption">
              <span>{state.pairingHint}</span>
              <span>{state.controlHint}</span>
            </div>
          </div>
        </div>
      </div>
    </section>
  );
}
