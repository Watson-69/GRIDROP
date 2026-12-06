import { useState } from 'react';
import {
  Check,
  Copy,
  Download,
  ExternalLink,
  CheckCircle2,
  ChevronDown,
  ChevronUp,
} from 'lucide-react';
import { ARTIFACTS, RELEASES_URL, isExternalHref } from '../data/artifacts';
import type { ArtifactAvailability } from '../App';
import { useCopyFeedback } from '../hooks/useCopyFeedback';
import { SpotlightCard } from './SpotlightCard';

interface DownloadsProps {
  availability: Record<'android' | 'windows', ArtifactAvailability>;
}

export function Downloads({ availability }: DownloadsProps) {
  const { copiedKey: copiedId, copy: handleCopy } = useCopyFeedback();
  const [expandedGuides, setExpandedGuides] = useState<Record<string, boolean>>({});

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
            const useRemote = status === 'remote';
            const primaryHref = useRemote ? artifact.hostedFallbackHref : artifact.primaryHref;
            const primaryExternal = isExternalHref(primaryHref);
            const secondaryHref =
              useRemote && artifact.secondaryHostedFallbackHref
                ? artifact.secondaryHostedFallbackHref
                : artifact.secondaryHref;
            const secondaryExternal =
              artifact.secondaryExternal || (secondaryHref ? isExternalHref(secondaryHref) : false);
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

                  <span className="availability-pill availability-ready">
                    <CheckCircle2 size={12} aria-hidden="true" />
                    <span>Ready</span>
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
                  <a
                    href={primaryHref}
                    download={primaryExternal ? undefined : artifact.primaryDownloadName}
                    target={primaryExternal ? '_blank' : undefined}
                    rel={primaryExternal ? 'noopener noreferrer' : undefined}
                    className="btn btn-primary btn-full btn-sheen"
                  >
                    <Download size={16} aria-hidden="true" />
                    <span>
                      {artifact.primaryLabel} ({artifact.sizeShort})
                    </span>
                  </a>

                  {secondaryHref && (
                    <a
                      href={secondaryHref}
                      download={secondaryExternal ? undefined : artifact.secondaryDownloadName}
                      target={secondaryExternal ? '_blank' : undefined}
                      rel={secondaryExternal ? 'noopener noreferrer' : undefined}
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

                <p className="install-summary">{artifact.installSummary}</p>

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
            <code className="inline-code">GripDrop.app</code> build live at{' '}
            <a href={RELEASES_URL} target="_blank" rel="noopener noreferrer">
              github.com/Watson-69/GRIDROP/releases
            </a>. When previewing locally, serve the repository root (<code className="inline-code">python -m http.server 8080</code>) and open <code className="inline-code">/docs/</code>.
          </p>
        </div>
      </div>
    </section>
  );
}
