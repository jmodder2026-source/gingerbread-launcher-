/* Old Android WebViews (4.4.2's Chromium 30 and the first 5.x WebViews): the browser features the launcher uses that
   they lack. Each piece is added only when the WebView does not already have it, so newer phones run untouched.
   Written in ES5 on purpose. */
(function () {
  'use strict';
  var EP = Element.prototype, NP = Node.prototype, D = document;

  /* ---- Element / Node ---- */
  if (!EP.matches) EP.matches = EP.webkitMatchesSelector || EP.msMatchesSelector;
  if (!EP.closest) EP.closest = function (sel) {
    var el = this;
    while (el && el.nodeType === 1) { if (el.matches(sel)) return el; el = el.parentElement || el.parentNode; }
    return null;
  };
  function toNodes(args) {
    var frag = D.createDocumentFragment();
    for (var i = 0; i < args.length; i++) {
      var a = args[i];
      frag.appendChild(a instanceof Node ? a : D.createTextNode(String(a)));
    }
    return frag;
  }
  function def(proto, name, fn) { if (!proto[name]) Object.defineProperty(proto, name, {value: fn, configurable: true, writable: true}); }
  [EP, D.constructor.prototype, DocumentFragment.prototype].forEach(function (p) {
    def(p, 'append', function () { this.appendChild(toNodes(arguments)); });
    def(p, 'prepend', function () { this.insertBefore(toNodes(arguments), this.firstChild); });
    def(p, 'replaceChildren', function () { while (this.firstChild) this.removeChild(this.firstChild); this.appendChild(toNodes(arguments)); });
  });
  [EP, CharacterData.prototype, DocumentType.prototype].forEach(function (p) {
    def(p, 'remove', function () { if (this.parentNode) this.parentNode.removeChild(this); });
    def(p, 'before', function () { if (this.parentNode) this.parentNode.insertBefore(toNodes(arguments), this); });
    def(p, 'after', function () { if (this.parentNode) this.parentNode.insertBefore(toNodes(arguments), this.nextSibling); });
    def(p, 'replaceWith', function () { if (this.parentNode) this.parentNode.replaceChild(toNodes(arguments), this); });
  });
  def(EP, 'toggleAttribute', function (name, force) {
    var has = this.hasAttribute(name), want = force === undefined ? !has : !!force;
    if (want && !has) this.setAttribute(name, ''); else if (!want && has) this.removeAttribute(name);
    return want;
  });
  def(EP, 'getAttributeNames', function () { var o = []; for (var i = 0; i < this.attributes.length; i++) o.push(this.attributes[i].name); return o; });
  if (!('isConnected' in NP)) Object.defineProperty(NP, 'isConnected', {configurable: true,
    get: function () { return this.ownerDocument ? this.ownerDocument.documentElement.contains(this) || this === this.ownerDocument : false; }});
  if (DOMTokenList && !DOMTokenList.prototype.replace) DOMTokenList.prototype.replace = function (a, b) {
    if (!this.contains(a)) return false; this.remove(a); this.add(b); return true;
  };
  // scrollTo({top, left, behavior}) / scrollBy({...})
  ['scrollTo', 'scrollBy'].forEach(function (m) {
    var orig = EP[m];
    EP[m] = function (a, b) {
      if (a && typeof a === 'object') {
        if (m === 'scrollTo') { if (a.top != null) this.scrollTop = a.top; if (a.left != null) this.scrollLeft = a.left; }
        else { if (a.top) this.scrollTop += a.top; if (a.left) this.scrollLeft += a.left; }
        return;
      }
      if (orig) return orig.call(this, a, b);
      if (m === 'scrollTo') { this.scrollLeft = a || 0; this.scrollTop = b || 0; } else { this.scrollLeft += a || 0; this.scrollTop += b || 0; }
    };
  });

  /* ---- addEventListener(type, fn, {capture, once, passive}) ---- */
  var supportsOptions = false;
  try { var o = Object.defineProperty({}, 'once', {get: function () { supportsOptions = true; return false; }});
    window.addEventListener('x-test', null, o); window.removeEventListener('x-test', null, o); } catch (e) {}
  if (!supportsOptions) {
    var targets = [window.EventTarget && EventTarget.prototype, NP, Window.prototype, XMLHttpRequest.prototype,
      window.FileReader && FileReader.prototype, window.MediaQueryList && MediaQueryList.prototype].filter(Boolean);
    var seen = [];
    targets.forEach(function (P) {
      if (seen.indexOf(P.addEventListener) >= 0 && P !== targets[0]) return;
      var add = P.addEventListener, rem = P.removeEventListener;
      if (!add || add.__legacy) return;
      seen.push(add);
      var wrapped = function (type, fn, opt) {
        if (!fn) return;
        var capture = typeof opt === 'object' && opt !== null ? !!opt.capture : !!opt;
        if (opt && typeof opt === 'object' && opt.once) {
          var self = this, once = function (e) { rem.call(self, type, once, capture); return typeof fn === 'function' ? fn.call(self, e) : fn.handleEvent(e); };
          fn.__once = fn.__once || {}; fn.__once[type + capture] = once;
          return add.call(this, type, once, capture);
        }
        return add.call(this, type, fn, capture);
      };
      wrapped.__legacy = true;
      P.addEventListener = wrapped;
      P.removeEventListener = function (type, fn, opt) {
        if (!fn) return;
        var capture = typeof opt === 'object' && opt !== null ? !!opt.capture : !!opt;
        if (fn.__once && fn.__once[type + capture]) { rem.call(this, type, fn.__once[type + capture], capture); delete fn.__once[type + capture]; }
        return rem.call(this, type, fn, capture);
      };
    });
  }

  /* ---- KeyboardEvent.key ---- */
  if (window.KeyboardEvent && !('key' in KeyboardEvent.prototype)) {
    var KEYS = {8: 'Backspace', 9: 'Tab', 13: 'Enter', 16: 'Shift', 17: 'Control', 18: 'Alt', 27: 'Escape', 32: ' ', 33: 'PageUp',
      34: 'PageDown', 35: 'End', 36: 'Home', 37: 'ArrowLeft', 38: 'ArrowUp', 39: 'ArrowRight', 40: 'ArrowDown', 46: 'Delete',
      112: 'F1', 113: 'F2', 114: 'F3', 115: 'F4', 116: 'F5', 117: 'F6', 118: 'F7', 119: 'F8', 120: 'F9', 121: 'F10', 122: 'F11', 123: 'F12'};
    Object.defineProperty(KeyboardEvent.prototype, 'key', {configurable: true, get: function () {
      if (this.__key !== undefined) return this.__key;
      var k = this.keyCode || this.which;
      if (KEYS[k]) return KEYS[k];
      if (this.type === 'keypress' && this.charCode) return String.fromCharCode(this.charCode);
      if (k >= 65 && k <= 90) return String.fromCharCode(this.shiftKey ? k : k + 32);
      if (k >= 48 && k <= 57) return String.fromCharCode(k);
      return 'Unidentified';
    }, set: function (v) { this.__key = v; }});
  }

  /* ---- style.transform & co. need the -webkit- names before Chrome 36 ---- */
  var s = D.documentElement.style;
  ['transform', 'transformOrigin', 'transition', 'transitionDuration', 'transitionProperty', 'transitionTimingFunction',
    'transitionDelay', 'animation', 'animationName', 'animationDuration', 'animationDelay', 'animationPlayState',
    'filter', 'userSelect', 'perspective', 'backfaceVisibility', 'transformStyle', 'boxSizing', 'maskImage'].forEach(function (n) {
    var w = 'webkit' + n.charAt(0).toUpperCase() + n.slice(1);
    if (!(n in s) && w in s) Object.defineProperty(CSSStyleDeclaration.prototype, n, {configurable: true,
      get: function () { return this[w]; }, set: function (v) { this[w] = v; }});
  });
  // setProperty('transform', ...) too
  var setProp = CSSStyleDeclaration.prototype.setProperty;
  if (!('transform' in s)) CSSStyleDeclaration.prototype.setProperty = function (name, value, prio) {
    if (/^(transform|transform-origin|animation|animation-.*|filter|user-select|perspective|backface-visibility|transition)$/.test(name)) name = '-webkit-' + name;
    return setProp.call(this, name, value, prio || '');
  };

  /* ---- Pointer events from touch events (Chrome 55 added them) ---- */
  if (!window.PointerEvent) {
    var active = {}, primary = null;
    var make = function (type, t, src, buttons) {
      var e = D.createEvent('Event');
      e.initEvent(type, type !== 'pointerenter' && type !== 'pointerleave', type !== 'pointercancel' && type !== 'pointerenter' && type !== 'pointerleave' && type !== 'gotpointercapture' && type !== 'lostpointercapture');
      var id = t.identifier + 2;
      e.pointerId = id; e.pointerType = 'touch'; e.isPrimary = primary === id; e.width = 1; e.height = 1;
      e.pressure = buttons ? 0.5 : 0; e.button = type === 'pointermove' ? -1 : 0; e.buttons = buttons;
      e.clientX = t.clientX; e.clientY = t.clientY; e.pageX = t.pageX; e.pageY = t.pageY; e.screenX = t.screenX; e.screenY = t.screenY;
      e.offsetX = 0; e.offsetY = 0; e.ctrlKey = src.ctrlKey; e.shiftKey = src.shiftKey; e.altKey = src.altKey; e.metaKey = src.metaKey;
      e.detail = 0; e.timeStamp2 = src.timeStamp; e.getCoalescedEvents = function () { return [e]; };
      return e;
    };
    window.PointerEvent = function PointerEvent(type, init) {
      var e = D.createEvent('Event'); init = init || {};
      e.initEvent(type, init.bubbles !== false, init.cancelable !== false);
      for (var k in init) if (k !== 'bubbles' && k !== 'cancelable') e[k] = init[k];
      return e;
    };
    var fire = function (el, e) { if (el && el.dispatchEvent) el.dispatchEvent(e); return e; };
    D.addEventListener('touchstart', function (ev) {
      for (var i = 0; i < ev.changedTouches.length; i++) {
        var t = ev.changedTouches[i], id = t.identifier + 2, tg = t.target.nodeType === 1 ? t.target : t.target.parentElement;
        if (primary === null || !active[primary]) primary = id;
        active[id] = {target: tg, capture: null};
        fire(tg, make('pointerover', t, ev, 1)); fire(tg, make('pointerenter', t, ev, 1));
        var e = fire(tg, make('pointerdown', t, ev, 1));
        if (e.defaultPrevented) ev.preventDefault();
      }
    }, true);
    D.addEventListener('touchmove', function (ev) {
      for (var i = 0; i < ev.changedTouches.length; i++) {
        var t = ev.changedTouches[i], st = active[t.identifier + 2]; if (!st) continue;
        var e = fire(st.capture || st.target, make('pointermove', t, ev, 1));
        if (e.defaultPrevented) ev.preventDefault();
      }
    }, true);
    var end = function (type) {
      return function (ev) {
        for (var i = 0; i < ev.changedTouches.length; i++) {
          var t = ev.changedTouches[i], id = t.identifier + 2, st = active[id]; if (!st) continue;
          var el = st.capture || st.target;
          fire(el, make(type, t, ev, 0));
          if (st.capture) fire(st.capture, make('lostpointercapture', t, ev, 0));
          fire(el, make('pointerout', t, ev, 0)); fire(el, make('pointerleave', t, ev, 0));
          delete active[id]; if (primary === id) primary = null;
        }
      };
    };
    D.addEventListener('touchend', end('pointerup'), true);
    D.addEventListener('touchcancel', end('pointercancel'), true);
    EP.setPointerCapture = function (id) { var st = active[id]; if (st) { st.capture = this; } };
    EP.releasePointerCapture = function (id) { var st = active[id]; if (st && st.capture === this) st.capture = null; };
    EP.hasPointerCapture = function (id) { var st = active[id]; return !!(st && st.capture === this); };
  }

  /* ---- Intl.DateTimeFormat#formatToParts (Chrome 57) ---- */
  if (window.Intl && Intl.DateTimeFormat && !Intl.DateTimeFormat.prototype.formatToParts) {
    Intl.DateTimeFormat.prototype.formatToParts = function (date) {
      var text = this.format(date), o = this.resolvedOptions(), parts = [];
      // en-US numeric "12/7/2026, 2:05:09 PM": the fields the launcher asks for, in order
      var m = /^(\d+)\/(\d+)\/(\d+),? (\d+):(\d+)(?::(\d+))?(?: ?([AP]M))?/.exec(text);
      if (m) {
        var h = +m[4]; if (m[7] === 'PM' && h < 12) h += 12; if (m[7] === 'AM' && h === 12) h = 0;
        parts = [{type: 'month', value: m[1]}, {type: 'literal', value: '/'}, {type: 'day', value: m[2]}, {type: 'literal', value: '/'},
          {type: 'year', value: m[3]}, {type: 'literal', value: ', '}, {type: 'hour', value: String(h)}, {type: 'literal', value: ':'},
          {type: 'minute', value: m[5]}, {type: 'literal', value: ':'}, {type: 'second', value: m[6] || '0'}];
        return parts;
      }
      if (o.timeZoneName) { var i = text.lastIndexOf(' '); return [{type: 'literal', value: text.slice(0, i + 1)}, {type: 'timeZoneName', value: text.slice(i + 1)}]; }
      return [{type: 'literal', value: text}];
    };
  }

  /* ---- Home screen without CSS grid: the cells (inline grid-area) placed by hand ---- */
  if (!(window.CSS && CSS.supports && CSS.supports('display', 'grid'))) {
    var placeHome = function () {
      var pages = D.querySelectorAll('.eclh-page'); if (!pages.length) return;
      var vw = window.innerWidth, vh = window.innerHeight, dp = Math.min(vw, vh) / 320, land = vw > vh && D.documentElement.className.indexOf('apk-launcher') >= 0;
      var cw = (land ? 106 : 80) * dp, ch = (land ? 74 : 100) * dp;
      for (var i = 0; i < pages.length; i++) {
        var pg = pages[i], cs = getComputedStyle(pg);
        var W = pg.clientWidth - parseFloat(cs.paddingLeft) - parseFloat(cs.paddingRight), H = pg.clientHeight - parseFloat(cs.paddingTop) - parseFloat(cs.paddingBottom);
        if (!W || !H) continue;
        var gx = Math.max(0, (W - 4 * cw) / 3), gy = Math.max(0, (H - 4 * ch) / 3), x0 = parseFloat(cs.paddingLeft), y0 = parseFloat(cs.paddingTop);
        for (var k = 0; k < pg.children.length; k++) {
          var el = pg.children[k], st = el.getAttribute('style') || '', m = /grid-area:\s*(\d+)\s*\/\s*(\d+)(?:\s*\/\s*span\s*(\d+)\s*\/\s*span\s*(\d+))?/.exec(st);
          if (!m) continue;
          var r = +m[1] - 1, c = +m[2] - 1, h = +(m[3] || 1), w = +(m[4] || 1);
          el.style.position = 'absolute';
          el.style.left = (x0 + c * (cw + gx)) + 'px'; el.style.top = (y0 + r * (ch + gy)) + 'px';
          el.style.width = (w * cw + (w - 1) * gx) + 'px'; el.style.height = (h * ch + (h - 1) * gy) + 'px';
          el.style.boxSizing = 'border-box';
        }
      }
    };
    var queued = false, queue = function () { if (queued) return; queued = true; requestAnimationFrame(function () { queued = false; placeHome(); }); };
    var start = function () {
      new MutationObserver(function (list) {
        for (var i = 0; i < list.length; i++) { var t = list[i].target; if (t.nodeType === 1 && (t.className + '').indexOf('ecdr') < 0) { queue(); return; } }
      }).observe(D.body, {childList: true, subtree: true});
      window.addEventListener('resize', queue); queue();
    };
    if (D.body) start(); else D.addEventListener('DOMContentLoaded', start);
  }

  /* ---- navigator.vibrate, requestAnimationFrame, performance.now ---- */
  if (!navigator.vibrate) navigator.vibrate = navigator.webkitVibrate ? navigator.webkitVibrate.bind(navigator) : function () { return false; };
  if (!window.requestAnimationFrame) window.requestAnimationFrame = window.webkitRequestAnimationFrame || function (f) { return setTimeout(function () { f(Date.now()); }, 16); };
  if (!window.cancelAnimationFrame) window.cancelAnimationFrame = window.webkitCancelAnimationFrame || clearTimeout;
  if (!window.AudioContext && window.webkitAudioContext) window.AudioContext = window.webkitAudioContext;
})();
