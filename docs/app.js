(() => {
  const prefersReducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  const preloader = document.getElementById('preloader');

  // Dismiss lightweight preloader quickly without blocking content
  const hidePreloader = () => {
    if (preloader) preloader.classList.add('is-done');
  };

  if (prefersReducedMotion) {
    hidePreloader();
  } else {
    window.setTimeout(hidePreloader, 450);
    window.addEventListener('load', () => window.setTimeout(hidePreloader, 250), { once: true });
  }

  // Mobile navigation toggle
  const menuToggle = document.getElementById('menu-toggle');
  const mobileNav = document.getElementById('mobile-nav');
  if (menuToggle && mobileNav) {
    menuToggle.addEventListener('click', () => {
      const expanded = menuToggle.getAttribute('aria-expanded') === 'true';
      menuToggle.setAttribute('aria-expanded', String(!expanded));
      mobileNav.hidden = expanded;
    });
    mobileNav.querySelectorAll('a').forEach((link) => {
      link.addEventListener('click', () => {
        menuToggle.setAttribute('aria-expanded', 'false');
        mobileNav.hidden = true;
      });
    });
  }

  // Subtly reveal sections in viewport when motion is allowed
  if (!prefersReducedMotion && 'IntersectionObserver' in window) {
    document.documentElement.classList.add('js-ready');
    const items = document.querySelectorAll('.reveal');
    const observer = new IntersectionObserver(
      (entries) => {
        entries.forEach((entry) => {
          if (entry.isIntersecting) {
            entry.target.classList.add('is-visible');
            observer.unobserve(entry.target);
          }
        });
      },
      { threshold: 0.1 }
    );
    items.forEach((el) => observer.observe(el));
  }

  // Copy SHA-256 checksum helper
  document.querySelectorAll('.copy-btn').forEach((btn) => {
    btn.addEventListener('click', async () => {
      const targetId = btn.getAttribute('data-copy-target');
      const targetEl = targetId ? document.getElementById(targetId) : null;
      if (!targetEl || !navigator.clipboard) return;
      try {
        await navigator.clipboard.writeText(targetEl.textContent.trim());
        const prev = btn.textContent;
        btn.textContent = 'Copied';
        window.setTimeout(() => { btn.textContent = prev; }, 1600);
      } catch {
        // Clipboard permission denied; leave selectable text intact
      }
    });
  });

  // Honest availability check for HTTP-served artifacts (never leaves a dead fake link)
  if (window.location.protocol.startsWith('http')) {
    const checkArtifact = async (href, btnIds, badgeId, unavailableMsgId) => {
      try {
        const res = await fetch(href, { method: 'HEAD' });
        if (!res.ok) throw new Error(`HTTP ${res.status}`);
      } catch {
        const badge = document.getElementById(badgeId);
        if (badge) {
          badge.textContent = 'Check GitHub Releases';
          badge.classList.remove('availability-ready');
          badge.classList.add('availability-missing');
        }
        btnIds.forEach((id) => {
          const btn = document.getElementById(id);
          if (btn) {
            btn.classList.add('is-unavailable');
            btn.setAttribute('aria-disabled', 'true');
            btn.textContent = 'Unavailable on this host — see Releases';
          }
        });
        if (unavailableMsgId) {
          const note = document.getElementById(unavailableMsgId);
          if (note) {
            note.textContent = 'Artifact is not hosted on this static origin (it is built locally in GRIDROPwindows/ or published via GitHub Releases).';
          }
        }
      }
    };

    checkArtifact('../ANDROIDBUILD/gripdrop-release.apk', ['dl-android-release', 'hero-android-btn'], 'android-availability', null);
    checkArtifact('../GRIDROPwindows/GripDrop.exe', ['dl-windows-exe', 'hero-windows-btn'], 'windows-availability', 'windows-note');
  }
})();
