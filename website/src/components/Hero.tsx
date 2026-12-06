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
import { ARTIFACTS } from '../data/artifacts';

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
    subtitle: 'Touch-friendly single-column queue',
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
    subtitle: 'Finder drag-and-drop & sidebar navigation',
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

  // Genuine FLIP sliding indicator for the selected platform tab
  const pillRef = useRef<HTMLSpanElement | null>(null);
  const tabRefs = useRef<Record<PreviewPlatform, HTMLButtonElement | null>>({
    mobile: null,
    laptop: null,
    macos: null,
  });
  const prevRectRef = useRef<DOMRect | null>(null);

  useLayoutEffect(() => {
    const targetBtn = tabRefs.current[activePlatform];
    const pill = pillRef.current;
    if (!targetBtn || !pill) return;

    pill.style.width = `${targetBtn.offsetWidth}px`;
    pill.style.height = `${targetBtn.offsetHeight}px`;
    pill.style.left = `${targetBtn.offsetLeft}px`;
    pill.style.top = `${targetBtn.offsetTop}px`;

    const lastRect = pill.getBoundingClientRect();
    const firstRect = prevRectRef.current;
    prevRectRef.current = lastRect;

    if (!firstRect || reducedMotion) return;
    const dx = firstRect.left - lastRect.left;
    const sx = firstRect.width / Math.max(1, lastRect.width);
    if (Math.abs(dx) < 1 && Math.abs(sx - 1) < 0.01) return;

    pill.animate(
      [
        { transform: `translateX(${dx}px) scaleX(${sx})` },
        { transform: 'translateX(0) scaleX(1)' },
      ],
      { duration: 240, easing: 'cubic-bezier(0.22, 1, 0.36, 1)' }
    );
  }, [activePlatform, reducedMotion]);

  const androidArtifact = ARTIFACTS.find((a) => a.id === 'android')!;
  const windowsArtifact = ARTIFACTS.find((a) => a.id === 'windows')!;
  const state = PREVIEW_STATES[activePlatform];
  const file = SAMPLE_FILES[fileIdx];

  return (
    <section id="overview" className="hero section">
      <div className="container hero-grid">
        <div className="hero-copy">
          <div className="eyebrow-pill">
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
            <a
              href={androidArtifact.primaryHref}
              download={androidArtifact.primaryDownloadName}
              aria-disabled={availability.android === 'unavailable'}
              className={`btn btn-primary ${
                availability.android === 'unavailable' ? 'is-unavailable' : ''
              }`}
            >
              <Smartphone size={17} aria-hidden="true" />
              <span>
                {availability.android === 'unavailable'
                  ? 'Android APK Unavailable Here'
                  : 'Download for Android'}
              </span>
              <span className="btn-meta">{androidArtifact.sizeShort}</span>
            </a>

            <a
              href={windowsArtifact.primaryHref}
              download={windowsArtifact.primaryDownloadName}
              aria-disabled={availability.windows === 'unavailable'}
              className={`btn btn-secondary ${
                availability.windows === 'unavailable' ? 'is-unavailable' : ''
              }`}
            >
              <Monitor size={17} aria-hidden="true" />
              <span>
                {availability.windows === 'unavailable'
                  ? 'Windows EXE Unavailable Here'
                  : 'Download for Windows'}
              </span>
              <span className="btn-meta">{windowsArtifact.sizeShort}</span>
            </a>
          </div>

          <p className="hero-note">
            Links point directly to repository build artifacts. Requires peers on the same LAN (
            <code className="inline-code">UDP 52820</code> /{' '}
            <code className="inline-code">TCP 52821</code>).
          </p>
        </div>

        {/* Illustrative Interactive Product Mockup */}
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
                    onClick={() => setActivePlatform(tab.id)}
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

              <div className="mock-file-card">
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

              <div className="mock-pair-row">
                <span className="mock-pair-chip">
                  <Wifi size={12} aria-hidden="true" /> Common Wi-Fi
                </span>
                <span className="mock-pair-chip">
                  <QrCode size={12} aria-hidden="true" /> QR Code
                </span>
                <span className="mock-send-cta">
                  <span>{state.primaryCta}</span>
                  <ArrowRight size={12} aria-hidden="true" />
                </span>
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
