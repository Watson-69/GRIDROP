import { useState } from 'react';
import { ArrowLeft, Check, Copy, Shield, Wrench, BookOpen, ExternalLink } from 'lucide-react';
import { REPO_URL } from '../data/artifacts';
import { SpotlightCard } from './SpotlightCard';

export type AppRoute = 'home' | 'firewall' | 'troubleshooting' | 'readme';

interface DocPageProps {
  route: Exclude<AppRoute, 'home'>;
  onNavigate: (route: AppRoute, anchor?: string) => void;
}

const POWERSHELL_SNIPPET = `# Allow UDP Discovery (52820)
New-NetFirewallRule -DisplayName "GripDrop Discovery (UDP)" \`
    -Direction Inbound -Protocol UDP -LocalPort 52820 -Action Allow

# Allow TCP Peer Transfer (52821)
New-NetFirewallRule -DisplayName "GripDrop Transfer (TCP)" \`
    -Direction Inbound -Protocol TCP -LocalPort 52821 -Action Allow`;

export function DocPages({ route, onNavigate }: DocPageProps) {
  const [copiedPs, setCopiedPs] = useState(false);

  const handleCopyPs = async () => {
    if (!navigator.clipboard) return;
    try {
      await navigator.clipboard.writeText(POWERSHELL_SNIPPET);
      setCopiedPs(true);
      window.setTimeout(() => setCopiedPs(false), 1800);
    } catch {
      // Clipboard blocked
    }
  };

  return (
    <section className="section doc-section">
      <div className="container">
        <div className="doc-topbar">
          <button
            type="button"
            className="btn btn-secondary btn-sm"
            onClick={() => onNavigate('home', 'downloads')}
          >
            <ArrowLeft size={15} aria-hidden="true" />
            <span>Back to Downloads</span>
          </button>

          <div className="doc-subnav" role="navigation" aria-label="Documentation pages">
            <button
              type="button"
              className={`doc-tab ${route === 'firewall' ? 'is-active' : ''}`}
              onClick={() => onNavigate('firewall')}
            >
              Firewall Guide
            </button>
            <button
              type="button"
              className={`doc-tab ${route === 'troubleshooting' ? 'is-active' : ''}`}
              onClick={() => onNavigate('troubleshooting')}
            >
              Troubleshooting
            </button>
            <button
              type="button"
              className={`doc-tab ${route === 'readme' ? 'is-active' : ''}`}
              onClick={() => onNavigate('readme')}
            >
              README &amp; Architecture
            </button>
          </div>
        </div>

        {route === 'firewall' && (
          <div className="doc-content">
            <div className="section-header">
              <p className="section-kicker">
                <Shield size={13} className="inline-icon" aria-hidden="true" /> NETWORK &amp; FIREWALL
              </p>
              <h1 className="section-title">Firewall &amp; Wi-Fi Setup</h1>
              <p className="section-subtitle">
                GripDrop communicates strictly on your local network without cloud relays. Allow these two local ports when prompted.
              </p>
            </div>

            <div className="doc-grid">
              <SpotlightCard className="doc-card">
                <h2 className="doc-card-title">Required LAN Ports</h2>
                <div className="table-wrap">
                  <table className="doc-table">
                    <thead>
                      <tr>
                        <th>Port</th>
                        <th>Protocol</th>
                        <th>Purpose</th>
                      </tr>
                    </thead>
                    <tbody>
                      <tr>
                        <td><code className="inline-code">52820</code></td>
                        <td>UDP</td>
                        <td>Peer Discovery (Broadcast &amp; mDNS)</td>
                      </tr>
                      <tr>
                        <td><code className="inline-code">52821</code></td>
                        <td>TCP / WS</td>
                        <td>Encrypted P2P File Streams &amp; Control</td>
                      </tr>
                    </tbody>
                  </table>
                </div>
              </SpotlightCard>

              <SpotlightCard className="doc-card">
                <h2 className="doc-card-title">Windows Defender Firewall</h2>
                <p className="feature-desc">
                  GripDrop runs as a standard user (<code className="inline-code">asInvoker</code> manifest — no administrator rights required). On first launch, check <strong>Private networks (home or work)</strong> when Windows Defender Firewall asks for access.
                </p>
                <p className="feature-desc" style={{ marginTop: 10 }}>
                  Both devices must be on the same Wi-Fi subnet. On hotel, campus, or guest Wi-Fi with AP Client Isolation enabled, switch to <strong>Manual IP Entry</strong> in the Join tab.
                </p>
              </SpotlightCard>
            </div>

            <SpotlightCard className="doc-card" >
              <div className="doc-code-header">
                <h2 className="doc-card-title">Manual Firewall Rule (PowerShell Admin)</h2>
                <button type="button" className="copy-btn" onClick={handleCopyPs}>
                  {copiedPs ? <Check size={13} /> : <Copy size={13} />}
                  <span>{copiedPs ? 'Copied' : 'Copy Script'}</span>
                </button>
              </div>
              <pre className="doc-pre"><code>{POWERSHELL_SNIPPET}</code></pre>
            </SpotlightCard>
          </div>
        )}

        {route === 'troubleshooting' && (
          <div className="doc-content">
            <div className="section-header">
              <p className="section-kicker">
                <Wrench size={13} className="inline-icon" aria-hidden="true" /> FAILURE MODES &amp; RECOVERY
              </p>
              <h1 className="section-title">Troubleshooting &amp; Error Recovery</h1>
              <p className="section-subtitle">
                Recognized wire error codes, pairing timeouts, and deterministic recovery paths built into GripDrop.
              </p>
            </div>

            <div className="doc-grid">
              <SpotlightCard className="doc-card">
                <p className="feature-kicker">PAIRING &amp; HANDSHAKE</p>
                <h2 className="doc-card-title">QR / Token Expiry &amp; Rate Limits</h2>
                <ul className="doc-list">
                  <li><strong>10-Minute TTL:</strong> Host pairing tokens expire automatically after 10 minutes (<code className="inline-code">CODE_MISMATCH</code> if expired). Restart Host to generate a fresh QR link.</li>
                  <li><strong>Lockout Protection:</strong> 10 failed authentication attempts lock incoming handshakes until Host restarts.</li>
                  <li><strong>Confirm-Tap Timeout:</strong> Peer confirmation prompts must be accepted within 30 seconds before returning to idle.</li>
                </ul>
              </SpotlightCard>

              <SpotlightCard className="doc-card">
                <p className="feature-kicker">NETWORK &amp; DISCOVERY</p>
                <h2 className="doc-card-title">Peers Not Appearing on Wi-Fi</h2>
                <ul className="doc-list">
                  <li><strong>AP Client Isolation:</strong> Restricted campus/hotel routers often block UDP broadcast (<code className="inline-code">52820</code>). Open <strong>Join → Manual IP</strong> and enter the receiver IP (<code className="inline-code">port 52821</code>) directly.</li>
                  <li><strong>Mid-Transfer Drop (<code className="inline-code">PEER_LEFT</code>):</strong> Transfer pauses safely while keeping the <code className="inline-code">.tmp</code> file offset; reconnect to resume from the last acknowledged chunk.</li>
                </ul>
              </SpotlightCard>

              <SpotlightCard className="doc-card">
                <p className="feature-kicker">STORAGE &amp; INTEGRITY</p>
                <h2 className="doc-card-title">SHA-256 &amp; Storage Guards</h2>
                <ul className="doc-list">
                  <li><strong><code className="inline-code">HASH_MISMATCH</code>:</strong> Corrupted temporary chunks are discarded immediately and never moved to Downloads.</li>
                  <li><strong><code className="inline-code">DISK_FULL</code>:</strong> Rejected cleanly before transmission starts if free storage is below <code className="inline-code">fileSize + 10 MB</code>.</li>
                  <li><strong>Filename Sanitization:</strong> Strips path traversal sequences and quarantines blocked executable names automatically.</li>
                </ul>
              </SpotlightCard>

              <SpotlightCard className="doc-card">
                <p className="feature-kicker">OPTIONAL CAMERA GESTURES</p>
                <h2 className="doc-card-title">Gesture Sidecar Offline</h2>
                <p className="feature-desc">
                  If Python, OpenCV, MediaPipe, or a webcam is unavailable on desktop, GripDrop surfaces a one-line notice and keeps all standard drag-and-drop, file-picker, and button controls 100% functional.
                </p>
              </SpotlightCard>
            </div>
          </div>
        )}

        {route === 'readme' && (
          <div className="doc-content">
            <div className="section-header">
              <p className="section-kicker">
                <BookOpen size={13} className="inline-icon" aria-hidden="true" /> REPOSITORY OVERVIEW
              </p>
              <h1 className="section-title">GripDrop Architecture &amp; Specs</h1>
              <p className="section-subtitle">
                Symmetric peer-to-peer LAN file transfer engineered for Android, Windows, and macOS.
              </p>
            </div>

            <div className="doc-grid">
              <SpotlightCard className="doc-card">
                <h2 className="doc-card-title">Platform Targets</h2>
                <ul className="doc-list">
                  <li><strong>Android:</strong> Kotlin + Jetpack Compose (<code className="inline-code">minSdk 26</code>), CameraX + MediaPipe GPU.</li>
                  <li><strong>Windows:</strong> .NET 8 WPF single-file desktop client + local Python MediaPipe sidecar.</li>
                  <li><strong>macOS:</strong> Avalonia arm64 desktop client sharing <code className="inline-code">GripDrop.Core</code>.</li>
                </ul>
              </SpotlightCard>

              <SpotlightCard className="doc-card">
                <h2 className="doc-card-title">Security Boundaries</h2>
                <ul className="doc-list">
                  <li><strong>No Cloud / Relay:</strong> Zero external servers, no user accounts, no analytics.</li>
                  <li><strong>Session Cryptography:</strong> HKDF-SHA256 session keys + AES-256-GCM chunk framing with monotonic nonce counters (<code className="inline-code">REPLAY_DETECTED</code>).</li>
                  <li><strong>On-Device Vision:</strong> Camera frames stay strictly in RAM to compute 21 hand landmarks.</li>
                </ul>
              </SpotlightCard>
            </div>

            <div className="secondary-note">
              <p>
                Browse the full repository source, specs, and CI workflows on GitHub:{' '}
                <a href={REPO_URL} target="_blank" rel="noopener noreferrer">
                  github.com/Watson-69/GRIDROP <ExternalLink size={13} className="inline-icon" aria-hidden="true" />
                </a>
              </p>
            </div>
          </div>
        )}
      </div>
    </section>
  );
}
