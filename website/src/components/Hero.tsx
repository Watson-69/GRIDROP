import { useState } from 'react';
import { Download, Monitor, Smartphone, Laptop, CheckCircle2, Wifi, QrCode, FileText } from 'lucide-react';
import { ARTIFACTS } from '../data/artifacts';

type PreviewPlatform = 'mobile' | 'laptop' | 'macos';

interface HeroProps {
  availability: Record<'android' | 'windows', 'checking' | 'available' | 'unavailable'>;
}

const PREVIEW_META: Record<
  PreviewPlatform,
  {
    label: string;
    subtitle: string;
    primaryCta: string;
    pairingCopy: string;
    shortcutHint: string;
  }
> = {
  mobile: {
    label: 'Mobile (Android)',
    subtitle: 'One-handed touch workflow • Multi-file picker',
    primaryCta: 'Send to Laptop →',
    pairingCopy: 'Common Wi-Fi or Camera QR Scanner',
    shortcutHint: 'Static preview card • Previous / Next pagination',
  },
  laptop: {
    label: 'Laptop (Windows)',
    subtitle: '2-column Drop Workspace • Drag-and-drop',
    primaryCta: 'Send to Pixel-Phone →',
    pairingCopy: 'Common Wi-Fi or Paste QR Link',
    shortcutHint: 'Ctrl+O Add • Ctrl+Enter Send • Show in Explorer',
  },
  macos: {
    label: 'Desktop (macOS)',
    subtitle: 'Mac-native sidebar & Finder drag-and-drop',
    primaryCta: 'Send to Peer →',
    pairingCopy: 'Common Wi-Fi or Paste QR Link',
    shortcutHint: '⌘O Add • ⌘↩ Send • Reveal in Finder',
  },
};

export function Hero({ availability }: HeroProps) {
  const [previewPlatform, setPreviewPlatform] = useState<PreviewPlatform>('laptop');
  const [activeFileIdx, setActiveFileIdx] = useState(0);

  const sampleFiles = [
    { name: 'project-deck.pdf', ext: 'PDF', size: '18.4 MB' },
    { name: 'build-assets.zip', ext: 'ZIP', size: '64.2 MB' },
    { name: 'demo-capture.mp4', ext: 'MP4', size: '42.0 MB' },
  ];

  const androidArtifact = ARTIFACTS.find((a) => a.id === 'android')!;
  const windowsArtifact = ARTIFACTS.find((a) => a.id === 'windows')!;
  const meta = PREVIEW_META[previewPlatform];
  const activeFile = sampleFiles[activeFileIdx];

  return (
    <section id="overview" className="hero section">
      <div className="container hero-grid">
        <div className="hero-copy">
          <div className="eyebrow-pill">
            <span className="status-dot" aria-hidden="true" />
            <span>100% Local Wi-Fi • Peer-to-Peer • Open Source</span>
          </div>

          <h1 className="hero-title">Direct Wi-Fi file transfer, straight from your desk.</h1>
          <p className="hero-subtitle">
            Send photos, videos, documents, and archives between <strong>Android</strong>,{' '}
            <strong>Windows</strong>, and <strong>macOS</strong> on your local network—encrypted
            end-to-end with zero cloud servers and no accounts.
          </p>

          <div className="hero-cta-row">
            <a
              href={androidArtifact.primaryHref}
              download={androidArtifact.primaryDownloadName}
              aria-disabled={availability.android === 'unavailable'}
              className={`btn btn-primary ${availability.android === 'unavailable' ? 'is-unavailable' : ''}`}
            >
              <Smartphone size={18} aria-hidden="true" />
              <span>
                {availability.android === 'unavailable'
                  ? 'Android APK (See Releases)'
                  : 'Download Android APK'}
              </span>
              <span className="btn-meta">{androidArtifact.sizeShort}</span>
            </a>

            <a
              href={windowsArtifact.primaryHref}
              download={windowsArtifact.primaryDownloadName}
              aria-disabled={availability.windows === 'unavailable'}
              className={`btn btn-secondary ${availability.windows === 'unavailable' ? 'is-unavailable' : ''}`}
            >
              <Monitor size={18} aria-hidden="true" />
              <span>
                {availability.windows === 'unavailable'
                  ? 'Windows EXE (See Releases)'
                  : 'Download Windows EXE'}
              </span>
              <span className="btn-meta">{windowsArtifact.sizeShort}</span>
            </a>
          </div>

          <p className="hero-note">
            <Download size={14} className="inline-icon" aria-hidden="true" /> Builds resolve to
            verified repository artifacts. Both devices must share a LAN (
            <code className="inline-code">UDP 52820</code> /{' '}
            <code className="inline-code">TCP 52821</code>).
          </p>
        </div>

        {/* Interactive Workspace Preview */}
        <div className="hero-visual">
          <div className="visual-frame">
            <div className="preview-toolbar" role="tablist" aria-label="Preview by platform">
              <button
                type="button"
                role="tab"
                aria-selected={previewPlatform === 'mobile'}
                className={`preview-tab ${previewPlatform === 'mobile' ? 'is-active' : ''}`}
                onClick={() => setPreviewPlatform('mobile')}
              >
                <Smartphone size={14} aria-hidden="true" />
                <span>Mobile</span>
              </button>
              <button
                type="button"
                role="tab"
                aria-selected={previewPlatform === 'laptop'}
                className={`preview-tab ${previewPlatform === 'laptop' ? 'is-active' : ''}`}
                onClick={() => setPreviewPlatform('laptop')}
              >
                <Monitor size={14} aria-hidden="true" />
                <span>Laptop</span>
              </button>
              <button
                type="button"
                role="tab"
                aria-selected={previewPlatform === 'macos'}
                className={`preview-tab ${previewPlatform === 'macos' ? 'is-active' : ''}`}
                onClick={() => setPreviewPlatform('macos')}
              >
                <Laptop size={14} aria-hidden="true" />
                <span>macOS</span>
              </button>
            </div>

            <div className="mock-workspace" role="tabpanel" aria-label={meta.label}>
              <div className="mock-header">
                <div>
                  <div className="mock-title">Drop Workspace</div>
                  <div className="mock-sub">{meta.subtitle}</div>
                </div>
                <span className="mock-status">
                  <CheckCircle2 size={13} aria-hidden="true" />
                  <span>Connected</span>
                </span>
              </div>

              <div className="mock-file-card">
                <div className="mock-file-badge">{activeFile.ext}</div>
                <div className="mock-file-meta">
                  <div className="mock-file-name">
                    <FileText size={14} aria-hidden="true" />
                    <span>{activeFile.name}</span>
                  </div>
                  <div className="mock-file-size">
                    {activeFile.size} • File {activeFileIdx + 1} of {sampleFiles.length}
                  </div>
                </div>
                <div className="mock-pager">
                  <button
                    type="button"
                    className="mock-pager-btn"
                    aria-label="Previous sample file"
                    onClick={() =>
                      setActiveFileIdx((i) => (i - 1 + sampleFiles.length) % sampleFiles.length)
                    }
                  >
                    ‹
                  </button>
                  <button
                    type="button"
                    className="mock-pager-btn"
                    aria-label="Next sample file"
                    onClick={() => setActiveFileIdx((i) => (i + 1) % sampleFiles.length)}
                  >
                    ›
                  </button>
                </div>
              </div>

              <div className="mock-pair-row">
                <span className="mock-pair-chip">
                  <Wifi size={13} aria-hidden="true" /> Common Wi-Fi
                </span>
                <span className="mock-pair-chip">
                  <QrCode size={13} aria-hidden="true" /> QR Code
                </span>
                <span className="mock-send-cta">{meta.primaryCta}</span>
              </div>
            </div>

            <img
              src="./assets/transfer-flow.svg"
              alt="Diagram illustrating 4 parallel 512 KB AES-256-GCM streams with SHA-256 verification"
              width={960}
              height={220}
              className="visual-svg"
            />

            <div className="visual-caption">
              <span>{meta.pairingCopy}</span>
              <span>{meta.shortcutHint}</span>
            </div>
          </div>
        </div>
      </div>
    </section>
  );
}
