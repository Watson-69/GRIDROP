import { useState } from 'react';
import { ChevronDown, ChevronUp } from 'lucide-react';
import { FEATURES } from '../data/artifacts';
import { SpotlightCard } from './SpotlightCard';

export function Features() {
  const [gesturesExpanded, setGesturesExpanded] = useState(false);

  return (
    <section id="features" className="section section-alt">
      <div className="container">
        <div className="section-header">
          <p className="section-kicker">ARCHITECTURE</p>
          <h2 className="section-title">Designed around your local network</h2>
          <p className="section-subtitle">
            Predictable file queues, clear connection states, and fast LAN streaming without cloud accounts.
          </p>
        </div>

        <div className="features-grid">
          {FEATURES.map((feature) => (
            <SpotlightCard
              key={feature.id}
              className={`feature-card ${feature.accentHighlight ? 'is-featured' : ''}`}
            >
              <p className="feature-kicker">{feature.kicker}</p>
              <h3 className="feature-title">{feature.title}</h3>
              <p className="feature-desc">{feature.description}</p>
            </SpotlightCard>
          ))}
        </div>

        <div className="disclosure-card">
          <button
            type="button"
            className="disclosure-trigger"
            aria-expanded={gesturesExpanded}
            aria-controls="gesture-workflow-panel"
            onClick={() => setGesturesExpanded((v) => !v)}
          >
            <span>Optional Hand Gesture Workflow (MediaPipe On-Device)</span>
            {gesturesExpanded ? (
              <ChevronUp size={16} aria-hidden="true" />
            ) : (
              <ChevronDown size={16} aria-hidden="true" />
            )}
          </button>

          {gesturesExpanded && (
            <div id="gesture-workflow-panel" className="disclosure-body">
              <p className="disclosure-note">
                Off by default in Settings / top bar. Camera landmarks stay strictly in local RAM to detect Open Palm → Fist → Carry → Release; standard buttons and drag-and-drop always work independently.
              </p>
              <img
                src="./assets/gesture-handoff.svg"
                alt="Diagram of the optional 4-step hand gesture flow: open palm, closed fist, carry across devices, and open palm release"
                width={960}
                height={190}
                className="visual-svg"
              />
            </div>
          )}
        </div>
      </div>
    </section>
  );
}
