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

  function swallowVisibilityChange(event) {
    try {
      if (!event) return;
      var type = event.type;
      if (type === 'visibilitychange' || type === 'webkitvisibilitychange' || type === 'pagehide' || type === 'freeze') {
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
      if (origAdd) origAdd.call(target, type, swallowVisibilityChange, true);
      else target.addEventListener(type, swallowVisibilityChange, true);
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
  } catch (_) {}

  // Block future visibilitychange listener registration (defense when this runs late).
  // Scoped to YouTube pages only (this script is injected only on YouTube origins).
  try {
    if (origAdd) {
      EventTarget.prototype.addEventListener = function (type, listener, options) {
        try {
          if (type === 'visibilitychange' || type === 'webkitvisibilitychange' || type === 'pagehide' || type === 'freeze') {
            return;
          }
        } catch (_) {}
        return origAdd.call(this, type, listener, options);
      };
    }
  } catch (_) {}
})();
