import { useState } from 'react';
import { Check, Copy, Download, ExternalLink, AlertTriangle, CheckCircle2 } from 'lucide-react';
import { ARTIFACTS, REPO_URL } from '../data/artifacts';

interface DownloadsProps {
  availability: Record<'android' | 'windows', 'checking' | 'available' | 'unavailable'>;
}

export function Downloads({ availability }: DownloadsProps) {
  const [copiedId, setCopiedId] = useState<string | null>(null);

  const handleCopy = async (id: string, hash: string) => {
    if (!navigator.clipboard) return;
    try {
      await navigator.clipboard.writeText(hash);
      setCopiedId(id);
      window.setTimeout(() => setCopiedId((curr) => (curr === id ? null : curr)), 1800);
    } catch {
      // Clipboard blocked; hash remains selectable
    }
  };

  return (
    <section id="downloads" className="section">
      <div className="container">
        <div className="section-header">
          <p className="section-kicker">OFFICIAL BUILD ARTIFACTS</p>
          <h2 className="section-title">Download GripDrop v1.0.0</h2>
          <p className="section-subtitle">
            Links below point directly to the project’s build outputs. Verify SHA-256 checksums below after downloading.
          </p>
        </div>

        <div className="downloads-grid">
          {ARTIFACTS.map((artifact) => {
            const status = availability[artifact.id];
            const isUnavailable = status === 'unavailable';
            const isCopied = copiedId === artifact.id;

            return (
              <article key={artifact.id} className="download-card">
                <div className="download-card-top">
                  <div>
                    <span className={`platform-tag platform-${artifact.id}`}>
                      {artifact.platformLabel}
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
                        <span>Available</span>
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
                    <dt>SHA-256 Checksum</dt>
                    <dd className="hash-cell">
                      <code className="hash-code">{artifact.sha256}</code>
                      <button
                        type="button"
                        className="copy-btn"
                        aria-label={`Copy ${artifact.title} SHA-256 checksum`}
                        onClick={() => handleCopy(artifact.id, artifact.sha256)}
                      >
                        {isCopied ? <Check size={13} /> : <Copy size={13} />}
                        <span>{isCopied ? 'Copied' : 'Copy'}</span>
                      </button>
                    </dd>
                  </div>
                </dl>

                <div className="download-actions">
                  <a
                    href={artifact.primaryHref}
                    download={artifact.primaryDownloadName}
                    aria-disabled={isUnavailable}
                    className={`btn btn-primary btn-full ${isUnavailable ? 'is-unavailable' : ''}`}
                  >
                    <Download size={17} aria-hidden="true" />
                    <span>
                      {isUnavailable
                        ? 'Not hosted on this origin — see Releases'
                        : `${artifact.primaryLabel} (${artifact.sizeShort})`}
                    </span>
                  </a>

                  {artifact.secondaryHref && (
                    <a
                      href={artifact.secondaryHref}
                      download={artifact.secondaryExternal ? undefined : artifact.secondaryDownloadName}
                      target={artifact.secondaryExternal ? '_blank' : undefined}
                      rel={artifact.secondaryExternal ? 'noopener noreferrer' : undefined}
                      className="btn btn-outline btn-full"
                    >
                      {artifact.secondaryExternal ? (
                        <ExternalLink size={16} aria-hidden="true" />
                      ) : (
                        <Download size={16} aria-hidden="true" />
                      )}
                      <span>{artifact.secondaryLabel}</span>
                    </a>
                  )}
                </div>

                <p className="install-note">
                  <strong>Install guidance:</strong>{' '}
                  {isUnavailable && artifact.id === 'windows'
                    ? 'The Windows binary is generated locally in GRIDROPwindows/ (ignored from static hosting). Download from GitHub Releases or build from source with dotnet publish.'
                    : artifact.installNote}
                </p>
              </article>
            );
          })}
        </div>

        <div className="secondary-note">
          <p>
            <strong>Serving locally or using macOS?</strong> Run{' '}
            <code className="inline-code">python -m http.server 8080</code> at the repository root and visit{' '}
            <code className="inline-code">/docs/</code> so both{' '}
            <code className="inline-code">../ANDROIDBUILD/gripdrop-release.apk</code> and{' '}
            <code className="inline-code">../GRIDROPwindows/GripDrop.exe</code> resolve directly. Source and macOS{' '}
            <code className="inline-code">.app</code> bundle details live at{' '}
            <a href={REPO_URL} target="_blank" rel="noopener noreferrer">
              github.com/Watson-69/GRIDROP
            </a>.
          </p>
        </div>
      </div>
    </section>
  );
}
