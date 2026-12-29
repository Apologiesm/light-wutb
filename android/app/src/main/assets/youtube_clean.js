(function () {
  if (window.__lightWutbInjected) return;
  try {
    const root = document.documentElement || document.body;
    if (!root) return;

    // Hide common mobile YouTube ad slots and promo banners cleanly
    const style = document.createElement('style');
    style.id = 'light-wutb-style';
    style.textContent = `
      ytm-promoted-sparkles-web-renderer,
      ytm-promoted-video-renderer,
      ytm-compact-promoted-item-renderer,
      ytm-ad-slot-renderer,
      ytm-in-feed-ad-layout-renderer,
      ytm-banner-promo-renderer,
      ytm-statement-banner-renderer,
      ytm-mealbar-promo-renderer,
      .ad-showing .video-ads,
      .ytp-ad-module,
      .ytp-ad-overlay-container,
      #player-ads,
      ad-slot-renderer {
        display: none !important;
        height: 0 !important;
        max-height: 0 !important;
        overflow: hidden !important;
      }
    `;
    (document.head || root).appendChild(style);

    // Fast-forward & auto-skip in-stream video ads if one slips past network rules
    function sweepAds() {
      try {
        const skipBtn = document.querySelector(
          '.ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-skip-ad-button, [class*="skip-button"]'
        );
        if (skipBtn && typeof skipBtn.click === 'function') {
          skipBtn.click();
        }

        const player = document.querySelector('.html5-video-player');
        const video = document.querySelector('video');
        if (player && player.classList.contains('ad-showing') && video) {
          video.muted = true;
          if (isFinite(video.duration) && video.duration > 0) {
            video.currentTime = video.duration;
          } else {
            video.playbackRate = 16;
          }
        }
      } catch (_) {}
    }

    // Track unique videos (/watch?v=...) and Shorts/Reels (/shorts/...) via SPA navigation
    let lastReportedKey = '';
    function reportCurrentRoute() {
      try {
        const u = new URL(location.href);
        if (u.pathname === '/watch') {
          const vid = u.searchParams.get('v');
          if (vid && lastReportedKey !== 'v:' + vid) {
            lastReportedKey = 'v:' + vid;
            window.LightWutbTracker && window.LightWutbTracker.onVideoOpened(vid);
          }
        } else if (u.pathname.startsWith('/shorts/')) {
          const sid = u.pathname.replace('/shorts/', '').split('/')[0].split('?')[0];
          if (sid && lastReportedKey !== 's:' + sid) {
            lastReportedKey = 's:' + sid;
            window.LightWutbTracker && window.LightWutbTracker.onShortOpened(sid);
          }
        }
      } catch (_) {}
    }

    try {
      const origPushState = history.pushState;
      history.pushState = function () {
        const result = origPushState.apply(this, arguments);
        setTimeout(reportCurrentRoute, 80);
        return result;
      };
      const origReplaceState = history.replaceState;
      history.replaceState = function () {
        const result = origReplaceState.apply(this, arguments);
        setTimeout(reportCurrentRoute, 80);
        return result;
      };
    } catch (_) {}
    window.addEventListener('popstate', () => setTimeout(reportCurrentRoute, 80));
    window.addEventListener('yt-navigate-finish', () => setTimeout(reportCurrentRoute, 80));

    const observer = new MutationObserver(() => {
      sweepAds();
      reportCurrentRoute();
    });
    observer.observe(root, { childList: true, subtree: true });
    setInterval(() => {
      sweepAds();
      reportCurrentRoute();
    }, 600);
    reportCurrentRoute();
    window.__lightWutbInjected = true;
  } catch (_) {
    // Leave the flag unset so a later injection can retry.
  }
})();
