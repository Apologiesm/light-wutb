(function () {
  if (window.__lightWutbInjected) return;
  try {
    const root = document.documentElement || document.body;
    if (!root) return;

    // ---- Background playback: don't let YouTube pause itself when the page is hidden ----
    // Primary shield runs at document start (WebViewCompat.addDocumentStartJavaScript).
    // This keeps the defense when document-start scripts are unavailable.
    try {
      Object.defineProperty(Document.prototype, 'hidden', { get: () => false, configurable: true });
      Object.defineProperty(Document.prototype, 'webkitHidden', { get: () => false, configurable: true });
      Object.defineProperty(Document.prototype, 'visibilityState', {
        get: () => 'visible',
        configurable: true,
      });
      Object.defineProperty(Document.prototype, 'webkitVisibilityState', {
        get: () => 'visible',
        configurable: true,
      });
      Document.prototype.hasFocus = function () {
        return true;
      };
    } catch (_) {}
    try {
      const blockedTypes = {
        visibilitychange: true,
        webkitvisibilitychange: true,
        pagehide: true,
        freeze: true,
        blur: true
      };
      const swallowEvent = (e) => {
        try { if (e && blockedTypes[e.type]) e.stopImmediatePropagation(); } catch (_) {}
      };
      const origAdd = EventTarget.prototype.addEventListener;
      // Window capture fires before any document-level listener YouTube registered,
      // so the page never sees a background transition while Light Wutb is hidden.
      window.addEventListener('visibilitychange', swallowEvent, true);
      document.addEventListener('visibilitychange', swallowEvent, true);
      window.addEventListener('webkitvisibilitychange', swallowEvent, true);
      document.addEventListener('webkitvisibilitychange', swallowEvent, true);
      window.addEventListener('pagehide', swallowEvent, true);
      document.addEventListener('pagehide', swallowEvent, true);
      window.addEventListener('freeze', swallowEvent, true);
      document.addEventListener('freeze', swallowEvent, true);
      window.addEventListener('blur', swallowEvent, true);
      if (origAdd && !window.__lightWutbVisibilityShield) {
        window.__lightWutbVisibilityShield = true;
        EventTarget.prototype.addEventListener = function (type, listener, options) {
          try { if (blockedTypes[type]) return; } catch (_) {}
          return origAdd.call(this, type, listener, options);
        };
      }
      window.onblur = null;
    } catch (_) {}

    // ---- PiP/background: block page-initiated pauses while in PiP/miniplayer mode ----
    // Kotlin toggles html.light-wutb-pip / html.light-wutb-miniplayer.
    // In these modes only our own command handler is allowed to pause.
    try {
      if (!window.__lightWutbPauseGuardInstalled) {
        window.__lightWutbPauseGuardInstalled = true;
        window.__lightWutbAllowPause = 0;
        const origPause = HTMLMediaElement.prototype.pause;
        HTMLMediaElement.prototype.pause = function () {
          try {
            const root = document.documentElement;
            const guardActive = !!(root && root.classList &&
              (root.classList.contains('light-wutb-pip') || root.classList.contains('light-wutb-miniplayer')));
            if (guardActive && !window.__lightWutbAllowPause) {
              return;
            }
          } catch (_) {}
          return origPause.apply(this, arguments);
        };
      }
    } catch (_) {}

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

      /* Compact viewport (system PiP / in-app miniplayer): force the active video/player to fill the window. */
      html.light-wutb-pip,
      html.light-wutb-miniplayer,
      html.light-wutb-pip body,
      html.light-wutb-miniplayer body {
        background: #000 !important;
        overflow: hidden !important;
      }
      html.light-wutb-pip #player,
      html.light-wutb-miniplayer #player,
      html.light-wutb-pip #player-container-id,
      html.light-wutb-miniplayer #player-container-id,
      html.light-wutb-pip .player-container,
      html.light-wutb-miniplayer .player-container,
      html.light-wutb-pip ytm-player,
      html.light-wutb-miniplayer ytm-player,
      html.light-wutb-pip #movie_player,
      html.light-wutb-miniplayer #movie_player,
      html.light-wutb-pip .html5-video-player,
      html.light-wutb-miniplayer .html5-video-player {
        position: fixed !important;
        top: 0 !important;
        left: 0 !important;
        right: 0 !important;
        bottom: 0 !important;
        width: 100vw !important;
        height: 100vh !important;
        max-width: 100vw !important;
        max-height: 100vh !important;
        margin: 0 !important;
        padding: 0 !important;
        z-index: 2147483647 !important;
        background: #000 !important;
        transform: none !important;
      }
      html.light-wutb-pip video,
      html.light-wutb-miniplayer video {
        width: 100vw !important;
        height: 100vh !important;
        max-height: 100vh !important;
        object-fit: contain !important;
        background: #000 !important;
      }
    `;
    (document.head || root).appendChild(style);

    // Fast-forward & auto-skip in-stream video ads if one slips past network rules
    function sweepAds() {
      try {
        const skipBtn = document.querySelector(
          '.ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-skip-ad-button, .ytp-ad-skip-button-container button, .ytp-ad-skip-button-slot button'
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

    // ---- MediaSession sync: play/pause state + title <-> LightWutbMedia (Android) ----
    const media = { timer: 0, signature: '' };

    function primaryVideo() {
      try {
        const videos = Array.prototype.slice.call(document.querySelectorAll('video, audio'));
        if (!videos.length) return null;
        return (
          videos.find((v) => !v.paused && !v.ended) ||
          videos.find((v) => v.currentTime > 0) ||
          videos[0]
        );
      } catch (_) {
        return null;
      }
    }

    function isMusicHost() {
      try {
        return location.hostname === 'music.youtube.com';
      } catch (_) {
        return false;
      }
    }

    function currentMediaTitle() {
      try {
        const meta = navigator.mediaSession && navigator.mediaSession.metadata;
        if (meta && meta.title && String(meta.title).trim()) return String(meta.title).trim();
        const el = document.querySelector(
          '.ytp-title-link, .slim-video-information-title, ytm-video-with-context-renderer h2, ytmusic-player-bar .title, .title.ytmusic-player-bar'
        );
        if (el && el.textContent && el.textContent.trim()) return el.textContent.trim();
        const t = (document.title || '').replace(/\s*-\s*YouTube(?: Music)?\s*$/, '').trim();
        if (t && t !== 'YouTube' && t !== 'YouTube Music') return t;
      } catch (_) {}
      return 'Light Wutb';
    }

    function currentMediaArtist() {
      try {
        const meta = navigator.mediaSession && navigator.mediaSession.metadata;
        if (meta && meta.artist && String(meta.artist).trim()) return String(meta.artist).trim();
        const el = document.querySelector(
          'ytmusic-player-bar .byline, .byline.ytmusic-player-bar, ytmusic-player-bar .subtitle, .subtitle.ytmusic-player-bar, .slim-owner-channel-name, #channel-name a'
        );
        if (el && el.textContent && el.textContent.trim()) {
          return String(el.textContent).replace(/\s+/g, ' ').trim();
        }
      } catch (_) {}
      return '';
    }

    function currentMediaArtwork() {
      try {
        const meta = navigator.mediaSession && navigator.mediaSession.metadata;
        if (meta && meta.artwork && meta.artwork.length) {
          const sorted = Array.prototype.slice.call(meta.artwork).sort((a, b) => {
            const sa = parseInt((a.sizes || '0').split('x')[0], 10) || 0;
            const sb = parseInt((b.sizes || '0').split('x')[0], 10) || 0;
            return sb - sa;
          });
          if (sorted[0] && sorted[0].src) return String(sorted[0].src);
        }
        const img = document.querySelector('ytmusic-player-bar img, .thumbnail.ytmusic-player img, .ytp-cued-thumbnail-overlay-image');
        if (img) {
          const src = img.currentSrc || img.src || '';
          if (src && src.indexOf('http') === 0) return src;
        }
      } catch (_) {}
      return '';
    }

    function isFullscreenActive() {
      try {
        if (document.fullscreenElement || document.webkitFullscreenElement) return true;
        const player = document.querySelector('.html5-video-player');
        if (player && typeof player.classList !== 'undefined') {
          if (player.classList.contains('ytp-fullscreen')) return true;
        }
      } catch (_) {}
      return false;
    }

    function reportMediaState(force) {
      try {
        const bridge = window.LightWutbMedia;
        if (!bridge) return;
        const path = location.pathname;
        const onWatch = path === '/watch' || path.indexOf('/shorts/') === 0;
        const musicHost = isMusicHost();
        const video = primaryVideo();
        const hasLoadedMedia = !!(video && (
          (!video.paused && !video.ended) ||
          video.currentTime > 0
        ));
        const hasMedia = !!(video && (onWatch || (musicHost && hasLoadedMedia)));
        const isPlaying = !!(hasMedia && !video.paused && !video.ended);
        const title = hasMedia ? currentMediaTitle() : '';
        const artist = hasMedia ? currentMediaArtist() : '';
        const artwork = hasMedia ? currentMediaArtwork() : '';
        const vw = hasMedia && video && video.videoWidth ? Math.round(video.videoWidth) : 0;
        const vh = hasMedia && video && video.videoHeight ? Math.round(video.videoHeight) : 0;
        const pos = hasMedia && video && isFinite(video.currentTime) ? video.currentTime : 0;
        const fs = !!(hasMedia && isFullscreenActive());
        const signature = (hasMedia ? '1' : '0') + '|' + (isPlaying ? '1' : '0') + '|' + vw + 'x' + vh + '|' + (fs ? '1' : '0') + '|' + title + '|' + artist + '|' + artwork;
        if (!force && signature === media.signature) return;
        media.signature = signature;
        bridge.onMediaState(title, artist, artwork, isPlaying, hasMedia, vw, vh, pos, fs, musicHost);
      } catch (_) {}
    }

    function scheduleMediaReport() {
      if (media.timer) return;
      media.timer = setTimeout(() => {
        media.timer = 0;
        reportMediaState(false);
      }, 120);
    }

    const trackedVideos = new WeakSet();
    function trackVideos() {
      try {
        const videos = document.querySelectorAll('video, audio');
        for (let i = 0; i < videos.length; i++) {
          const v = videos[i];
          if (trackedVideos.has(v)) continue;
          trackedVideos.add(v);
          ['play', 'playing', 'pause', 'ended', 'emptied', 'loadedmetadata', 'durationchange', 'resize', 'webkitpresentationmodechanged'].forEach(
            (evt) => v.addEventListener(evt, scheduleMediaReport)
          );
        }
      } catch (_) {}
    }

    function clickFirst(selectors) {
      for (let i = 0; i < selectors.length; i++) {
        const el = document.querySelector(selectors[i]);
        if (el && typeof el.click === 'function') {
          el.click();
          return true;
        }
      }
      return false;
    }

    // Called from Android via evaluateJavascript("__lightWutbMediaCommand('play'|'pause'|'toggle'|'next'|'previous'|'seekBack'|'seekForward')")
    window.__lightWutbMediaCommand = function (action) {
      try {
        const video = primaryVideo();
        if (action === 'next') {
          if (clickFirst(['.next-button', '.ytp-next-button', 'ytmusic-player-bar .next-button', '[aria-label="Next"]', '[title="Next"]'])) {
            setTimeout(() => reportMediaState(true), 300);
            return;
          }
        }
        if (action === 'previous') {
          if (clickFirst(['.previous-button', '.ytp-prev-button', 'ytmusic-player-bar .previous-button', '[aria-label="Previous"]', '[title="Previous"]'])) {
            setTimeout(() => reportMediaState(true), 300);
            return;
          }
        }
        if (!video) {
          reportMediaState(true);
          return;
        }
        if (action === 'play') {
          const p = video.play();
          if (p && typeof p.catch === 'function') p.catch(() => {});
        } else if (action === 'pause') {
          try { window.__lightWutbAllowPause = (window.__lightWutbAllowPause || 0) + 1; } catch (_) {}
          try { video.pause(); } finally { try { window.__lightWutbAllowPause = Math.max(0, (window.__lightWutbAllowPause || 1) - 1); } catch (_) {} }
        } else if (action === 'toggle') {
          if (video.paused || video.ended) {
            const p = video.play();
            if (p && typeof p.catch === 'function') p.catch(() => {});
          } else {
            try { window.__lightWutbAllowPause = (window.__lightWutbAllowPause || 0) + 1; } catch (_) {}
            try { video.pause(); } finally { try { window.__lightWutbAllowPause = Math.max(0, (window.__lightWutbAllowPause || 1) - 1); } catch (_) {} }
          }
        } else if (action === 'seekBack') {
          const next = Math.max(0, (video.currentTime || 0) - 10);
          video.currentTime = next;
        } else if (action === 'seekForward') {
          const dur = isFinite(video.duration) ? video.duration : ((video.currentTime || 0) + 10);
          const next = Math.min(dur, (video.currentTime || 0) + 10);
          video.currentTime = next;
        }
        setTimeout(() => reportMediaState(true), 150);
      } catch (_) {}
    };

    // Called from Android when entering/leaving PiP or in-app miniplayer compact mode.
    // `enabled` controls the light-wutb-pip class; miniplayer class is managed by Kotlin.
    // Visual compact mode is active when either class is present.
    window.__lightWutbSetPipMode = function (enabled) {
      var wasCompact = false;
      try {
        const rootEl = document.documentElement;
        if (rootEl) {
          wasCompact = rootEl.classList.contains('light-wutb-pip') || rootEl.classList.contains('light-wutb-miniplayer');
          if (enabled) rootEl.classList.add('light-wutb-pip');
          else rootEl.classList.remove('light-wutb-pip');
        }
      } catch (_) {}
      var compactNow = !!enabled;
      try { compactNow = compactNow || !!(document.documentElement && document.documentElement.classList.contains('light-wutb-miniplayer')); } catch (_) {}
      try {
        const vids = Array.from(document.querySelectorAll('video'));
        const v = primaryVideo();
        if (v && vids.indexOf(v) === -1) vids.push(v);
        vids.forEach((video) => {
          try {
            if (compactNow) {
              if (video.dataset.lwPipObjectFit === undefined) video.dataset.lwPipObjectFit = video.style.objectFit || '';
              video.style.objectFit = 'contain';
            } else {
              const prev = video.dataset.lwPipObjectFit;
              if (prev !== undefined) {
                video.style.objectFit = prev;
                delete video.dataset.lwPipObjectFit;
              } else {
                video.style.removeProperty('object-fit');
              }
            }
          } catch (_) {}
        });
      } catch (_) {}
      try {
        // Nudge YouTube layout after compact-mode transitions (enter or leave) so the player reflows.
        // Also run for same-state calls because the host WebView size may have changed (e.g. reparent to miniplayer).
        window.dispatchEvent(new Event('resize'));
        setTimeout(function () { try { window.dispatchEvent(new Event('resize')); } catch (_) {} }, 120);
        setTimeout(function () { try { window.dispatchEvent(new Event('resize')); } catch (_) {} }, 500);
      } catch (_) {}
    };

    // Track unique videos (/watch?v=...), Shorts (/shorts/...), and Music tracks via SPA navigation.
    let lastReportedKey = '';
    let lastReportedUrl = '';
    function reportCurrentRoute() {
      try {
        const href = location.href;
        if (href && href !== lastReportedUrl) {
          lastReportedUrl = href;
          window.LightWutbTracker && window.LightWutbTracker.onRouteChanged(href);
        }
        const u = new URL(href);
        if (u.pathname === '/watch') {
          const vid = u.searchParams.get('v');
          if (vid) {
            if (isMusicHost()) {
              if (lastReportedKey !== 't:' + vid) {
                lastReportedKey = 't:' + vid;
                window.LightWutbTracker && window.LightWutbTracker.onTrackOpened(vid);
              }
            } else if (lastReportedKey !== 'v:' + vid) {
              lastReportedKey = 'v:' + vid;
              window.LightWutbTracker && window.LightWutbTracker.onVideoOpened(vid);
            }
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
        setTimeout(() => {
          reportCurrentRoute();
          scheduleMediaReport();
        }, 80);
        return result;
      };
      const origReplaceState = history.replaceState;
      history.replaceState = function () {
        const result = origReplaceState.apply(this, arguments);
        setTimeout(() => {
          reportCurrentRoute();
          scheduleMediaReport();
        }, 80);
        return result;
      };
    } catch (_) {}
    window.addEventListener('popstate', () => {
      setTimeout(() => {
        reportCurrentRoute();
        scheduleMediaReport();
      }, 80);
    });
    window.addEventListener('yt-navigate-finish', () => {
      setTimeout(() => {
        reportCurrentRoute();
        scheduleMediaReport();
      }, 80);
    });

    let mutationWorkTimer = 0;
    const scheduleMutationWork = () => {
      if (mutationWorkTimer) return;
      mutationWorkTimer = setTimeout(() => {
        mutationWorkTimer = 0;
        sweepAds();
        reportCurrentRoute();
        trackVideos();
        reportMediaState(false);
      }, 250);
    };
    const observer = new MutationObserver(scheduleMutationWork);
    observer.observe(root, { childList: true, subtree: true });
    setInterval(() => {
      sweepAds();
      reportCurrentRoute();
      trackVideos();
      reportMediaState(false);
    }, 600);
    trackVideos();
    reportCurrentRoute();
    reportMediaState(true);
    window.__lightWutbInjected = true;
  } catch (_) {
    // Leave the flag unset so a later injection can retry.
  }
})();