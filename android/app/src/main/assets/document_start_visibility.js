(function () {
  if (window.__lightWutbVisibilityShield) return;
  window.__lightWutbVisibilityShield = true;

  function defineHidden(obj, prop, value) {
    try {
      Object.defineProperty(obj, prop, {
        configurable: true,
        get: function () { return value; }
      });
    } catch (_) {}
  }

  try {
    defineHidden(Document.prototype, 'hidden', false);
    defineHidden(Document.prototype, 'webkitHidden', false);
    defineHidden(Document.prototype, 'visibilityState', 'visible');
    defineHidden(Document.prototype, 'webkitVisibilityState', 'visible');
  } catch (_) {}

  try {
    Document.prototype.hasFocus = function () {
      return true;
    };
  } catch (_) {}

  var blockedTypes = {
    visibilitychange: true,
    webkitvisibilitychange: true,
    pagehide: true,
    freeze: true,
    blur: true
  };

  function swallowEvent(event) {
    try {
      if (!event) return;
      if (blockedTypes[event.type]) {
        event.stopImmediatePropagation();
      }
    } catch (_) {}
  }

  var origAdd = null;
  try {
    origAdd = EventTarget.prototype.addEventListener;
  } catch (_) {}

  function addCapture(target, type) {
    try {
      if (origAdd) origAdd.call(target, type, swallowEvent, true);
      else target.addEventListener(type, swallowEvent, true);
    } catch (_) {}
  }

  // Register our capture blockers first (using original addEventListener).
  try {
    addCapture(window, 'visibilitychange');
    addCapture(document, 'visibilitychange');
    addCapture(window, 'webkitvisibilitychange');
    addCapture(document, 'webkitvisibilitychange');
    addCapture(window, 'pagehide');
    addCapture(document, 'pagehide');
    addCapture(window, 'freeze');
    addCapture(document, 'freeze');
    addCapture(window, 'blur');
  } catch (_) {}

  // Block future listener registration for background-state events.
  // Scoped to YouTube pages only (this script is injected only on YouTube origins).
  try {
    if (origAdd) {
      EventTarget.prototype.addEventListener = function (type, listener, options) {
        try {
          if (blockedTypes[type]) {
            return;
          }
        } catch (_) {}
        return origAdd.call(this, type, listener, options);
      };
    }
  } catch (_) {}

  try {
    // Some players check these directly.
    window.onblur = null;
  } catch (_) {}

  // Block page-initiated pauses while in PiP/miniplayer mode (classes set by Kotlin).
  try {
    if (!window.__lightWutbPauseGuardInstalled) {
      window.__lightWutbPauseGuardInstalled = true;
      window.__lightWutbAllowPause = 0;
      var origPause = HTMLMediaElement.prototype.pause;
      HTMLMediaElement.prototype.pause = function () {
        try {
          var root = document.documentElement;
          var guardActive = !!(root && root.classList &&
            (root.classList.contains('light-wutb-pip') || root.classList.contains('light-wutb-miniplayer')));
          if (guardActive && !window.__lightWutbAllowPause) {
            return;
          }
        } catch (_) {}
        return origPause.apply(this, arguments);
      };
    }
  } catch (_) {}
})();
