import { useState } from 'react';
import { ChevronDown, ChevronUp, Hand } from 'lucide-react';
import { FEATURES } from '../data/artifacts';

export function Features() {
  const [showGestures, setShowGestures] = useState(false);

  return (
    <section id="features" className="section section-alt">
      <div className="container">
        <div className="section-header">
          <p className="section-kicker">VERIFIED ARCHITECTURE</p>
          <h2 className="section-title">Built for fast, private local transfers</h2>
          <p className="section-subtitle">
            Every design choice keeps your files on your own network—with predictable controls across Android, Windows, and macOS.
          </p>
        </div>

        <div className="features-grid">
          {FEATURES.map((feature) => (
            <article key={feature.code} className="feature-card">
              <div className="feature-icon" aria-hidden="true">
                {feature.code}
              </div>
              <h3 className="feature-title">{feature.title}</h3>
              <p className="feature-desc">{feature.description}</p>
            </article>
          ))}
        </div>

        <div className="gesture-drawer">
          <button
            type="button"
            className="gesture-drawer-toggle"
            aria-expanded={showGestures}
            aria-controls="gesture-flow-panel"
            onClick={() => setShowGestures((v) => !v)}
          >
            <span className="gesture-drawer-label">
              <Hand size={16} aria-hidden="true" />
              <span>Optional Hand Gesture Workflow (Open Palm → Fist → Release)</span>
            </span>
            {showGestures ? <ChevronUp size={16} /> : <ChevronDown size={16} />}
          </button>

          {showGestures && (
            <div id="gesture-flow-panel" className="gesture-drawer-body">
              <p className="gesture-drawer-note">
                Hand gestures are strictly optional and off by default. Camera frames stay in local RAM via MediaPipe HandLandmarker; standard buttons and drag-and-drop always remain active.
              </p>
              <img
                src="./assets/gesture-handoff.svg"
                alt="Optional 4-step hand gesture flow: open palm, close fist, carry to peer camera, and open palm to drop"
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
