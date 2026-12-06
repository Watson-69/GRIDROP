import { useState } from 'react';
import {
  Check,
  Copy,
  Download,
  ExternalLink,
  AlertTriangle,
  CheckCircle2,
  ChevronDown,
  ChevronUp,
} from 'lucide-react';
import { ARTIFACTS, REPO_URL } from '../data/artifacts';
import { SpotlightCard } from './SpotlightCard';

interface DownloadsProps {
  availability: Record<'android' | 'windows', 'checking' | 'available' | 'unavailable'>;
}

export function Downloads({ availability }: DownloadsProps) {
  const [copiedId, setCopiedId] = useState<string | null>(null);
  const [expandedGuides, setExpandedGuides] = useState<Record<string, boolean>>({});

  const handleCopy = async (id: string, hash: string) => {
    if (!navigator.clipboard) return;
    try {
      await navigator.clipboard.writeText(hash);
      setCopiedId(id);
      window.setTimeout(() => setCopiedId((curr) => (curr === id ? null : curr)), 1800);
    } catch {
      // Clipboard blocked; text remains selectable
    }
  };

  const toggleGuide = (id: string) => {
    setExpandedGuides((prev) => ({ ...prev, [id]: !prev[id] }));
  };

  return (
    <section id="downloads" className="section">
      <div className="container">
        <div className="section-header">
          <p className="section-kicker">DOWNLOADS</p>
          <h2 className="section-title">Get GripDrop v1.0.0</h2>
          <p className="section-subtitle">
            Direct links to the repository build outputs. Checksums below are SHA-256 hashes of the packaged files.
          </p>
        </div>

        <div className="downloads-grid">
          {ARTIFACTS.map((artifact) => {
            const status = availability[artifact.id];
            const isUnavailable = status === 'unavailable';
            const isCopied = copiedId === artifact.id;
            const guideOpen = Boolean(expandedGuides[artifact.id]);

            return (
              <SpotlightCard key={artifact.id} className="download-card">
                <div className="download-card-top">
                  <div>
                    <span className={`platform-tag platform-${artifact.id}`}>
                      {artifact.platformLabel} • {artifact.fileTypeBadge}
                    </span>
                    <h3 className="download-title">{artifact.title}</h3>
                  </div>

                  <span
                    className={`availability-pill ${
                      isUnavailable ? 'availability-missing' : 'availability-ready'
                    }`}
                  >
                    {isUnavailable ? (
                      <>
                        <AlertTriangle size={12} aria-hidden="true" />
                        <span>Check Releases</span>
                      </>
                    ) : (
                      <>
                        <CheckCircle2 size={12} aria-hidden="true" />
                        <span>Ready</span>
                      </>
                    )}
                  </span>
                </div>

                <dl className="artifact-specs">
                  <div className="spec-row">
                    <dt>Version</dt>
                    <dd>{artifact.version}</dd>
                  </div>
                  <div className="spec-row">
                    <dt>Requirements</dt>
                    <dd>{artifact.requirements}</dd>
                  </div>
                  <div className="spec-row">
                    <dt>File Size</dt>
                    <dd>{artifact.sizeBytesLabel}</dd>
                  </div>
                  <div className="spec-row">
                    <dt>SHA-256 Digest</dt>
                    <dd className="hash-cell">
                      <code className="hash-code">{artifact.sha256}</code>
                      <button
                        type="button"
                        className="copy-btn"
                        aria-label={`Copy ${artifact.platformLabel} SHA-256 digest`}
                        onClick={() => handleCopy(artifact.id, artifact.sha256)}
                      >
                        {isCopied ? <Check size={12} /> : <Copy size={12} />}
                        <span>{isCopied ? 'Copied' : 'Copy'}</span>
                      </button>
                    </dd>
                  </div>
                </dl>

                <div className="download-actions">
                  {isUnavailable ? (
                    <span className="btn btn-primary btn-full is-unavailable" aria-disabled="true">
                      Unavailable on this static host
                    </span>
                  ) : (
                    <a
                      href={artifact.primaryHref}
                      download={artifact.primaryDownloadName}
                      className="btn btn-primary btn-full btn-sheen"
                    >
                      <Download size={16} aria-hidden="true" />
                      <span>
                        {artifact.primaryLabel} ({artifact.sizeShort})
                      </span>
                    </a>
                  )}

                  {artifact.secondaryHref && (
                    <a
                      href={artifact.secondaryHref}
                      download={artifact.secondaryExternal ? undefined : artifact.secondaryDownloadName}
                      target={artifact.secondaryExternal ? '_blank' : undefined}
                      rel={artifact.secondaryExternal ? 'noopener noreferrer' : undefined}
                      className="btn btn-outline btn-full"
                    >
                      {artifact.secondaryExternal ? (
                        <ExternalLink size={15} aria-hidden="true" />
                      ) : (
                        <Download size={15} aria-hidden="true" />
                      )}
                      <span>{artifact.secondaryLabel}</span>
                    </a>
                  )}
                </div>

                <p className="install-summary">
                  {isUnavailable && artifact.id === 'windows'
                    ? 'The Windows EXE lives in local GRIDROPwindows/ (gitignored) or GitHub Releases.'
                    : artifact.installSummary}
                </p>

                <button
                  type="button"
                  className="steps-toggle"
                  aria-expanded={guideOpen}
                  aria-controls={`steps-${artifact.id}`}
                  onClick={() => toggleGuide(artifact.id)}
                >
                  <span>Installation guidance</span>
                  {guideOpen ? (
                    <ChevronUp size={15} aria-hidden="true" />
                  ) : (
                    <ChevronDown size={15} aria-hidden="true" />
                  )}
                </button>

                {guideOpen && (
                  <ol id={`steps-${artifact.id}`} className="install-steps">
                    {artifact.installSteps.map((step, i) => (
                      <li key={i}>{step}</li>
                    ))}
                  </ol>
                )}
              </SpotlightCard>
            );
          })}
        </div>

        <div className="secondary-note">
          <p>
            <strong>Repository &amp; macOS bundle:</strong> Source code, tests, and the Apple Silicon{' '}
            <code className="inline-code">GripDrop.app</code> target live at{' '}
            <a href={REPO_URL} target="_blank" rel="noopener noreferrer">
              github.com/Watson-69/GRIDROP
            </a>. When previewing this page locally, serve the repository root (<code className="inline-code">python -m http.server 8080</code>) and open <code className="inline-code">/docs/</code>.
          </p>
        </div>
      </div>
    </section>
  );
}
