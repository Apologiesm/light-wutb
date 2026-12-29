(function () {
  if (window.__lightWutbVisibilityShield) return;
  window.__lightWutbVisibilityShield = true;

  function hasActiveMedia() {
    try {
      var nodes = document.querySelectorAll('video, audio');
      for (var i = 0; i < nodes.length; i++) {
        var m = nodes[i];
        if (!m.paused || (m.currentTime > 0 && !m.ended)) return true;
      }
    } catch (_) {}
    return false;
  }

  try {
    Object.defineProperty(Document.prototype, 'hidden', {
      configurable: true,
      get: function () { return false; }
    });
    Object.defineProperty(Document.prototype, 'webkitHidden', {
      configurable: true,
      get: function () { return false; }
    });
    Object.defineProperty(Document.prototype, 'visibilityState', {
      configurable: true,
      get: function () { return 'visible'; }
    });
    Object.defineProperty(Document.prototype, 'webkitVisibilityState', {
      configurable: true,
      get: function () { return 'visible'; }
    });
    var originalHasFocus = Document.prototype.hasFocus;
    Document.prototype.hasFocus = function () {
      try {
        if (hasActiveMedia()) return true;
        // During PiP/background transitions the system may hide the window while media plays.
        // Returning true prevents YouTube from pausing on focus/visibility checks.
        return true;
      } catch (_) {
        try {
          return !!(originalHasFocus && originalHasFocus.call(document));
        } catch (_2) {
          return true;
        }
      }
    };
  } catch (_) {}

  function swallow(e) {
    try {
      e.stopImmediatePropagation();
    } catch (_) {}
  }

  try {
    var capture = true;
    window.addEventListener('visibilitychange', swallow, capture);
    document.addEventListener('visibilitychange', swallow, capture);
    window.addEventListener('webkitvisibilitychange', swallow, capture);
    document.addEventListener('webkitvisibilitychange', swallow, capture);
    window.addEventListener('pagehide', swallow, capture);
    document.addEventListener('pagehide', swallow, capture);
    window.addEventListener('freeze', swallow, capture);
    document.addEventListener('freeze', swallow, capture);
  } catch (_) {}
})();
