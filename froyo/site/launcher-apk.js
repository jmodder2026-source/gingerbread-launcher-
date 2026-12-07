if (!window.__apkOnce) { window.__apkOnce = true;
/* Launcher APK, shared by every version it runs: the phone's real apps, which of them the app
   drawer shows (Launcher settings > Apps in the drawer; Files and Claude by default), the Android version and the
   default Home / phone app. The choices live in localStorage under one key, so switching versions keeps them.
   In an ordinary browser window.AndroidLauncher is missing and RealLauncher.active is false. */
(() => {
  'use strict';
  const bridge = window.AndroidLauncher || null;
  const KEY = 'gingerbread-launcher-v1';
  // The versions the launcher offers (Launcher settings > Android version).
  const VERSIONS = [['2.1', 'Android 2.1 Eclair'], ['2.2', 'Android 2.2 Froyo'], ['2.3.6', 'Android 2.3.6 Gingerbread']];
  // The site root (where this file is), so icon addresses work from any page depth.
  const ROOT = (() => { try { return new URL('.', document.currentScript?.src || location.href).href; } catch (error) { return '/'; } })();
  // This launcher's own icon, for the Launcher settings entry of the app drawer.
  const SELF = 'net.gingerbread.launcher/net.gingerbread.launcher.MainActivity';
  const SETTINGS_ID = 'real:@launcher-settings';
  // Files apps of common phones, then Claude: shown in the drawer until the user picks the apps.
  const FILES = ['com.google.android.apps.nbu.files', 'com.google.android.documentsui', 'com.android.documentsui', 'com.sec.android.app.myfiles',
    'com.mi.android.globalFileexplorer', 'com.coloros.filemanager', 'com.oneplus.filemanager', 'com.huawei.filemanager'];
  const CLAUDE = ['com.anthropic.claude'];

  let all = [];
  if (bridge) {
    try { all = (JSON.parse(bridge.apps()) || []).filter(app => app && app.id); } catch (error) { all = []; }
    all.sort((a, b) => String(a.label).localeCompare(String(b.label)));
    document.documentElement.classList.add('apk-launcher');
    // The launcher starts with the version's own boot screen (once each time the app starts; switching versions or
    // reloading the page goes straight to the phone).
    /* An icon the page could not load (/real-icon/ unanswered) is asked for again as a data: address. */
    const fixed = new Set();
    document.addEventListener('error', event => {
      const img = event.target;
      if (!img || img.tagName !== 'IMG') return;
      const match = String(img.currentSrc || img.src || '').match(/real-icon\/([^?#]+)\.png/);
      if (!match || fixed.has(img)) return;
      fixed.add(img);
      try { const data = bridge.iconData?.(decodeURIComponent(match[1]).replace('__', '/')); if (data) img.src = data; } catch (error) { /* keep it */ }
    }, true);
  }
  const pkg = id => String(id).slice(5).split('/')[0];
  const find = packages => { for (const name of packages) { const app = all.find(item => pkg(item.id) === name); if (app) return app.id; } return null; };
  const starters = () => [find(FILES), find(CLAUDE)].filter(Boolean);

  function prefs() {
    let saved = {};
    try { saved = JSON.parse(localStorage.getItem(KEY) || '{}') || {}; } catch (error) { saved = {}; }
    return saved;
  }
  function store(next) { try { localStorage.setItem(KEY, JSON.stringify({...prefs(), ...next})); } catch (error) { /* storage blocked */ } }

  // The ids of the real apps the drawer shows (only apps still installed).
  function shownIds() {
    const chosen = prefs().shown;
    const ids = Array.isArray(chosen) ? chosen : starters();
    return ids.filter(id => all.some(app => app.id === id));
  }


  /* An older Android WebView (before Chrome 105) drops every CSS rule with :has(), and the simulators use it for app
     backgrounds, full-screen views and bars. Here each such rule is rewritten with a class that is kept on the
     elements :has() would match (A:has(B) -> A.apk-has-N, tested with querySelector), so the pages look the same. */
  function hasStandIn() {
    let supported = false;
    try { supported = CSS.supports('selector(:has(*))'); } catch (error) { supported = false; }
    if (supported || !bridge) return;
    const tests = [];
    // querySelectorAll('A:has(B), …') from the pages' scripts: A's matches that contain a B.
    const qsa = Element.prototype.querySelectorAll;
    Element.prototype.querySelectorAll = function (selector) {
      if (!String(selector).includes(':has(')) return qsa.call(this, selector);
      const found = new Set();
      for (const part of split(String(selector))) {
        const m = part.match(/^(.*?):has\((.*)\)$/);
        if (!m) { try { qsa.call(this, part).forEach(n => found.add(n)); } catch (error) { /* skip */ } continue; }
        for (const n of qsa.call(this, m[1] || '*')) { try { if (n.querySelector(m[2].trim().startsWith('>') ? `:scope${m[2]}` : m[2])) found.add(n); } catch (error) { /* skip */ } }
      }
      return [...found];
    };
    // The top-level rules of a stylesheet's text (@media blocks keep their rules inside), with their selectors.
    function rewrite(text) {
      let out = '', i = 0;
      const block = from => { let depth = 0, j = from; for (; j < text.length; j++) { if (text[j] === '{') depth++; else if (text[j] === '}') { depth--; if (!depth) break; } } return j; };
      while (i < text.length) {
        const open = text.indexOf('{', i); if (open < 0) break;
        const prelude = text.slice(i, open).trim(), end = block(open);
        if (prelude.startsWith('@media') || prelude.startsWith('@supports')) { const inner = rewrite(text.slice(open + 1, end)); if (inner) out += `${prelude}{${inner}}`; }
        else if (!prelude.startsWith('@') && prelude.includes(':has(')) {
          const sels = split(prelude).map(convert).filter(Boolean);
          if (sels.length) out += `${sels.join(',')}${text.slice(open, end + 1)}`;
        }
        i = end + 1;
      }
      return out;
    }
    function split(list) { const parts = []; let depth = 0, cur = ''; for (const ch of list) { if (ch === '(') depth++; if (ch === ')') depth--; if (ch === ',' && !depth) { parts.push(cur); cur = ''; } else cur += ch; } parts.push(cur); return parts.map(p => p.trim()).filter(Boolean); }
    function convert(sel) {
      if (!sel.includes(':has(')) return '';
      let guard = 0;
      while (sel.includes(':has(') && guard++ < 4) {
        const at = sel.indexOf(':has(');
        let depth = 1, j = at + 5; for (; j < sel.length && depth; j++) { if (sel[j] === '(') depth++; else if (sel[j] === ')') depth--; }
        const arg = sel.slice(at + 5, j - 1).trim();
        if (arg.includes(':has(') || /^[+~]/.test(arg)) return '';
        // The compound selector :has() is attached to: back to the last combinator outside brackets.
        let k = at - 1, d = 0; for (; k >= 0; k--) { const ch = sel[k]; if (ch === ')' || ch === ']') d++; else if (ch === '(' || ch === '[') d--; else if (!d && /[\s>+~]/.test(ch)) break; }
        const anchor = sel.slice(k + 1, at).replace(/:has\(.*$/, '') || '*';
        const cls = `apk-has-${tests.length}`;
        tests.push({anchor: anchor.replace(/\.apk-has-\d+/g, '') || '*', arg: arg.startsWith('>') ? `:scope${arg}` : `:scope ${arg}`, cls});
        sel = sel.slice(0, at) + '.' + cls + sel.slice(j);
      }
      return sel;
    }
    function apply() {
      for (const test of tests) {
        let nodes; try { nodes = document.querySelectorAll(test.anchor); } catch (error) { continue; }
        for (const node of nodes) { let on = false; try { on = !!node.querySelector(test.arg); } catch (error) { on = false; } if (node.classList.contains(test.cls) !== on) node.classList.toggle(test.cls, on); }
      }
    }
    const links = [...document.querySelectorAll('link[rel="stylesheet"]')];
    Promise.all(links.map(link => fetch(link.href).then(r => r.text()).then(text => {
      const css = rewrite(text.replace(/\/\*[\s\S]*?\*\//g, ''));
      if (!css) return;
      const style = document.createElement('style'); style.textContent = css; link.after(style);
    }).catch(() => {}))).then(() => {
      let frame = 0;
      const schedule = () => { if (!frame) frame = requestAnimationFrame(() => { frame = 0; apply(); }); };
      apply();
      new MutationObserver(schedule).observe(document.documentElement, {subtree: true, childList: true, attributes: true, attributeFilter: ['class', 'hidden', 'open']});
    });
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', hasStandIn); else hasStandIn();


  /* The site's own keyboard in every version instead of the phone's: 2.1, 6.0.1 and 7.1.2 bring a full keyboard of their
     own; 4.4.4 and 5.1.1 draw theirs with KKIme / LPIme; 4.0.4 and 4.3 borrow the 4.4.4 Holo keyboard; 2.3.6 gets
     Gingerbread's keyboard keys (PasswordEntryKeyboardView art). Every text field is marked inputmode="none" so
     Android's own keyboard stays down. */
  function siteKeyboard() {
    const version = (location.pathname.match(/versions\/([\d.]+)\//) || [])[1] || '';
    const OWN = ['2.1', '2.2', '6.0.1', '7.1.2'];   // 2.3.6 types with the phone's own keyboard
    const eligible = el => !!el && el.closest?.('#screen') && !el.closest('#apk-panel') && !el.disabled && !el.readOnly &&
      (el.tagName === 'TEXTAREA' || (el.tagName === 'INPUT' && /^(text|search|email|url|password|tel|number)$/.test(el.type || 'text')));
    const mark = root => { for (const el of root.querySelectorAll?.('input, textarea') || []) if (eligible(el) && el.getAttribute('inputmode') !== 'none') el.setAttribute('inputmode', 'none'); };
    mark(document);
    // Should the phone's own keyboard (or number pad) still come up for a launcher text box, close it at once: the
    // theme's keyboard is the one to type with.
    const hideReal = () => { try { window.GBSms?.hideKeyboard?.(); } catch (error) { /* older APK */ } };
    document.addEventListener('focusin', event => { if (eligible(event.target)) { hideReal(); setTimeout(hideReal, 120); setTimeout(hideReal, 400); } }, true);
    document.addEventListener('pointerup', event => { if (eligible(event.target)) setTimeout(hideReal, 60); }, true);
    new MutationObserver(list => { for (const m of list) for (const n of m.addedNodes) if (n.nodeType === 1) { if (eligible(n) && !n.hasAttribute('inputmode')) n.setAttribute('inputmode', 'none'); mark(n); if (document.activeElement && (n === document.activeElement || n.contains?.(document.activeElement)) && eligible(document.activeElement)) hideReal(); } })
      .observe(document.documentElement, {subtree: true, childList: true});
    // Typing redraws the screen and gives the text box its focus back each time, which let the phone's own keyboard flash
    // up while typing (the Email app's username box, for one): every box is marked inputmode="none" the moment it is
    // focused (before Android looks at it, and also the ones that asked for a number pad), and the phone's keyboard is
    // closed again after every key.
    const nativeFocus = HTMLElement.prototype.focus;
    HTMLElement.prototype.focus = function (...args) {
      try { if (eligible(this) && this.getAttribute('inputmode') !== 'none') this.setAttribute('inputmode', 'none'); } catch (error) { /* keep going */ }
      return nativeFocus.apply(this, args);
    };
    const quiet = event => { if (eligible(event.target)) { if (event.target.getAttribute('inputmode') !== 'none') event.target.setAttribute('inputmode', 'none'); hideReal(); setTimeout(hideReal, 60); } };
    for (const type of ['pointerdown', 'touchstart', 'focusin', 'beforeinput', 'input', 'keydown', 'keyup']) document.addEventListener(type, quiet, true);
    if (OWN.includes(version)) return;
    const style = document.createElement('style');
    style.textContent = '#apk-kb{position:absolute;left:0;right:0;bottom:0;z-index:60;touch-action:none}' +
      '#apk-kb .apk-kb-gb{background:linear-gradient(#4a4a4a,#1c1c1c 12%,#000);padding:calc(3 * var(--dp)) 0 calc(2 * var(--dp))}' +
      '#apk-kb .apk-kb-gb button{height:calc(46 * var(--dp))}';
    document.head.append(style);

    // 4.0.4 and 4.3 borrow the KitKat keyboard (its script, stylesheet and key art from ../4.4.4/).
    const BORROW = ['4.3'].includes(version);
    if (BORROW) {
      const css = document.createElement('link'); css.rel = 'stylesheet'; css.href = '../4.4.4/kk-ime.css'; document.head.append(css);
      const js = document.createElement('script'); js.src = '../4.4.4/kk-ime.js'; document.head.append(js);
    }
    const lang = () => (window.i18n?.language || document.documentElement.lang || 'en').slice(0, 2);
    const state = {field: null, shift: false, symbols: false, more: false};
    let root = null, saved = null;

    function gingerbread(number) {
      const b = (k, label, cls = '') => `<button type="button" class="${cls}" data-apk-key="${k}" aria-label="${k}">${label}</button>`;
      const icon = (k, file, cls = '') => `<button type="button" class="${cls}" data-apk-key="${k}" aria-label="${k}"><img src="assets/gb-${file}.png" alt=""></button>`;
      if (number) return `<div class="gbkb gbkb-numeric apk-kb-gb">${'123456789'.split('').map(k => icon(k, `sym_keyboard_num${k}`)).join('')}${icon('next', 'sym_keyboard_ok')}${icon('0', 'sym_keyboard_num0_no_plus')}${icon('delete', 'sym_keyboard_delete')}</div>`;
      const rows = state.symbols ? ['1234567890', '@#$%&*-=()', '!"\':;/?', ''] : ['1234567890', 'qwertyuiop', 'asdfghjkl', 'zxcvbnm'];
      const letters = row => row.split('').map(k => { const c = state.shift && !state.symbols ? k.toUpperCase() : k; return b(c, c.replace(/[&<>"]/g, x => `&#${x.charCodeAt(0)};`)); }).join('');
      return `<div class="gbkb gbkb-qwerty apk-kb-gb">${rows.map((row, i) => i < 3 ? `<div class="${i === 2 && !state.symbols ? 'gbkb-inset' : ''}">${letters(row)}</div>`
        : `<div>${icon('shift', state.shift ? 'sym_keyboard_shift_locked' : 'sym_keyboard_shift', 'gbkb-wide')}${letters(row)}${row ? '' : '<span class="gbkb-fill"></span>'}${icon('delete', 'sym_keyboard_delete', 'gbkb-wide')}</div>`).join('')}<div>${b('symbols', state.symbols ? 'ABC' : '?123', 'gbkb-double')}${b(',', ',')}${b('-', '-')}${icon('space', 'sym_keyboard_space', 'gbkb-double')}${b('=', '=')}${b('.', '.')}${icon('next', 'sym_keyboard_ok', 'gbkb-double')}</div></div>`;
    }
    function html() {
      const el = state.field, number = el && (el.type === 'number' || el.type === 'tel');
      if (version === '2.3.6') return gingerbread(number);
      const ime = version === '5.1.1' ? window.LPIme : window.KKIme;
      if (!ime) return '';
      let out = ime.render({mode: number ? 'number' : 'alpha', shift: state.shift, symbols: state.symbols, more: state.more, action: el?.form || el?.tagName === 'TEXTAREA' ? 'done' : 'done', lang: lang()});
      out = out.replace(/data-lock-key=/g, 'data-apk-key=');
      if (BORROW) out = out.replace(/src="assets\/kime-/g, 'src="../4.4.4/assets/kime-');
      return out;
    }
    function draw() {
      if (!root) return;
      root.innerHTML = html();
      const viewport = document.querySelector('#viewport');
      if (viewport) viewport.style.bottom = `${root.offsetHeight}px`;
    }
    function open(el) {
      if (state.field !== el) { state.shift = false; state.symbols = false; state.more = false; }
      state.field = el;
      const screen = document.querySelector('#screen'); if (!screen) return;
      // A keyguard draws its own keyboard: leave that one alone.
      if (screen.querySelector('.credential-keyboard, .kime:not(#apk-kb .kime)')) return;
      if (!root) {
        root = document.createElement('div'); root.id = 'apk-kb'; root.className = `apk-kb v${version.replace(/\./g, '')}`;
        root.addEventListener('pointerdown', onKey); root.addEventListener('mousedown', e => e.preventDefault());
        root.addEventListener('click', e => { e.preventDefault(); e.stopPropagation(); });
        screen.append(root);
        const viewport = document.querySelector('#viewport'); saved = viewport ? viewport.style.bottom : null;
      }
      draw();
      setTimeout(() => el.scrollIntoView?.({block: 'nearest'}), 50);
    }
    function close() {
      root?.remove(); root = null; state.field = null;
      const viewport = document.querySelector('#viewport'); if (viewport && saved !== null) viewport.style.bottom = saved; saved = null;
    }
    function fire(el) { el.dispatchEvent(new Event('input', {bubbles: true})); }
    function insert(text) {
      const el = state.field; if (!el) return;
      try {
        const a = el.selectionStart, b = el.selectionEnd;
        if (a == null) throw new Error('no selection');
        el.setRangeText(text, a, b, 'end');
      } catch (error) { el.value += text; }
      fire(el);
    }
    function erase() {
      const el = state.field; if (!el) return;
      try {
        let a = el.selectionStart, b = el.selectionEnd;
        if (a == null) throw new Error('no selection');
        if (a === b) { if (!a) return; a -= 1; }
        el.setRangeText('', a, b, 'end');
      } catch (error) { el.value = el.value.slice(0, -1); }
      fire(el);
    }
    function onKey(event) {
      const key = event.target.closest('[data-apk-key]'); if (!key) return;
      event.preventDefault(); event.stopPropagation();
      const k = key.dataset.apkKey, el = state.field;
      if (k === 'shift') state.shift = state.shift ? (state.shift === true ? 'lock' : false) : true;
      else if (k === 'symbols') { state.symbols = !state.symbols; state.more = false; }
      else if (k === 'more') state.more = !state.more;
      else if (k === 'delete') erase();
      else if (k === 'space') insert(' ');
      else if (k === 'next' || k === 'enter' || k === 'done') {
        if (el?.tagName === 'TEXTAREA') insert('\n');
        else if (el) {
          const down = new KeyboardEvent('keydown', {key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true});
          const go = el.dispatchEvent(down);
          el.dispatchEvent(new KeyboardEvent('keyup', {key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true}));
          if (go && el.form) { if (el.form.requestSubmit) el.form.requestSubmit(); else el.form.dispatchEvent(new Event('submit', {bubbles: true, cancelable: true})); }
          el.dispatchEvent(new Event('change', {bubbles: true}));
          if (document.activeElement === el) el.blur();
          close();
          return;
        }
      } else { insert(k); if (state.shift === true) state.shift = false; }
      draw();
    }
    document.addEventListener('focusin', event => { if (eligible(event.target)) open(event.target); }, true);
    document.addEventListener('focusout', () => setTimeout(() => { if (!eligible(document.activeElement)) close(); }, 0), true);
    // Back closes the keyboard first, as on a phone.
    window.apkKeyboardBack = () => { if (!root) return false; const el = state.field; close(); el?.blur?.(); return true; };
  }
  // Every theme types with its own keyboard again (the owner's choice); the phone's keyboard stays down.
  if (bridge) { if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', siteKeyboard); else siteKeyboard(); }


  /* The phone's camera in every version's Camera app (2.3.6 has its own, gb-real-camera.js): a live <video> over the
     drawn viewfinder while it is on screen, and each shutter press also saves a real picture to the phone's gallery. */
  function liveCamera() {
    const version = (location.pathname.match(/versions\/([\d.]+)\//) || [])[1] || '';
    if (version === '2.3.6' || !navigator.mediaDevices?.getUserMedia) return;
    const PREVIEW = '.camera-preview, .jbcam-preview, .gcam-preview, .mmcm-preview, .ngcm-preview, .eccm-preview, .ecgg-cam';
    const video = document.createElement('video');
    video.className = 'apk-live'; video.muted = true; video.playsInline = true; video.autoplay = true;
    video.setAttribute('playsinline', ''); video.setAttribute('muted', '');
    video.style.cssText = 'position:absolute;inset:0;width:100%;height:100%;object-fit:cover;z-index:1;pointer-events:none;background:#000';
    let stream = null, starting = null, refused = false, facing = 'environment', fxKey = '';
    const stop = () => { stream?.getTracks().forEach(t => t.stop()); stream = null; starting = null; video.srcObject = null; video.remove(); };
    const start = () => {
      if (starting || stream) return;
      starting = navigator.mediaDevices.getUserMedia({audio: false, video: {facingMode: {ideal: facing}, width: {ideal: 1280}, height: {ideal: 960}}})
        .then(s => { if (!starting) { s.getTracks().forEach(t => t.stop()); return; } stream = s; video.srcObject = s; video.play().catch(() => {}); }, () => { refused = true; starting = null; });
    };
    function sync() {
      const preview = !document.hidden && document.querySelector(`#viewport ${PREVIEW.split(', ').join(', #viewport ')}`);
      if (!preview) { if (stream || starting) stop(); return; }
      if (refused) return;
      start(); applyFx();
      // A viewfinder that is itself a drawn picture (2.1's canvas): the video goes beside it, over its place, before
      // the buttons that follow. Otherwise it goes inside the viewfinder.
      const beside = preview.tagName === 'CANVAS' || preview.tagName === 'IMG';
      if (beside) {
        const parent = preview.parentElement;
        if (getComputedStyle(parent).position === 'static') parent.style.position = 'relative';
        let after = preview; while (after.nextElementSibling && /^(svg|CANVAS|IMG)$/i.test(after.nextElementSibling.tagName) && after.nextElementSibling !== video) after = after.nextElementSibling;
        Object.assign(video.style, {inset: 'auto', left: `${preview.offsetLeft}px`, top: `${preview.offsetTop}px`, width: `${preview.offsetWidth}px`, height: `${preview.offsetHeight}px`, zIndex: getComputedStyle(preview).zIndex});
        if (after.nextSibling !== video) { after.after(video); if (video.srcObject) video.play().catch(() => {}); }
      } else {
        Object.assign(video.style, {inset: '0', left: '', top: '', width: '100%', height: '100%', zIndex: '1'});
        if (getComputedStyle(preview).position === 'static') preview.style.position = 'relative';
        if (video.parentNode !== preview) { preview.append(video); if (video.srcObject) video.play().catch(() => {}); }
      }
    }
    // 4.0.4 (media.js keeps its camera settings in window.apkCamState): zoom, front camera, exposure, white balance, flash.
    const WB = {incandescent: 'sepia(.35) saturate(1.1)', daylight: '', fluorescent: 'hue-rotate(8deg) brightness(1.04)', 'cloudy-daylight': 'sepia(.15) saturate(1.1)'};
    function applyFx() {
      const s = window.apkCamState;
      if (!s || !video.isConnected) return;
      const front = !!s.front;
      if (front !== (facing === 'user')) {
        facing = front ? 'user' : 'environment'; stream?.getTracks().forEach(t => t.stop()); stream = null; starting = null; video.srcObject = null; refused = false; start();
      }
      const zoom = Math.max(1, Number(s.zoom) || 1), exp = Number(s.exposure) || 0;
      video.style.transform = `${front ? 'scaleX(-1) ' : ''}scale(${zoom})`;
      video.style.filter = `brightness(${1 + exp * .18}) ${WB[s.balance] || ''}`.trim();
      const torch = s.flash === 'on' && !front, key = String(torch);
      if (stream && key !== fxKey) { fxKey = key; try { stream.getVideoTracks()[0]?.applyConstraints({advanced: [{torch}]}).catch(() => {}); } catch (error) { /* no torch */ } }
    }
    document.addEventListener('input', event => { if (event.target.closest?.('.camera-zoom')) setTimeout(applyFx, 0); }, true);
    let frame = 0;
    new MutationObserver(() => { if (!frame) frame = requestAnimationFrame(() => { frame = 0; sync(); }); }).observe(document.documentElement, {subtree: true, childList: true});
    document.addEventListener('visibilitychange', sync);
    window.addEventListener('pagehide', stop);
    // The shutter: a full picture of the live view to the phone's gallery (the simulator keeps its own copy too).
    const snap = () => {
      if (!stream || !video.videoWidth) return;
      const canvas = document.createElement('canvas'), vw = video.videoWidth, vh = video.videoHeight;
      canvas.width = vw; canvas.height = vh;
      canvas.getContext('2d').drawImage(video, 0, 0, vw, vh);
      try { bridge.savePhoto?.(canvas.toDataURL('image/jpeg', .9)); } catch (error) { /* saving is a bonus */ }
    };
    document.addEventListener('click', event => {
      const el = event.target.closest?.('[data-action]');
      if (el && /(^|-)(shoot|shutter)$/.test(el.dataset.action)) snap();
    }, true);
    // 4.3 and 4.4.4 take the picture on the press itself.
    document.addEventListener('pointerdown', event => { if (event.target.closest?.('[data-jbcam-shutter]')) snap(); }, true);
  }
  if (bridge) { if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', liveCamera); else liveCamera(); }

  /* The microphone on every Google search bar and in the Google app: Android's own speech recognition (the Google
     "Speak now" window), then the words go into the version's search box and are searched. */
  function voiceSearch() {
    const MIC = ['voice-search', 'eclh-voice', 'mmh-voice', 'ngh-voice', 'mmgg-voice', 'ga-voice-listen', 'voice-listen', 'gbw-voice-open'];
    let pending = null, realListening = false;
    // Nothing heard (or an error): the version's own screen shows "No speech heard" on its own after a few seconds.
    window.apkVoiceEnded = () => { realListening = false; window.GBRealVoice?.ended(); };
    document.addEventListener('click', event => {
      const mic = event.target.closest?.('[data-action]');
      if (!mic || !MIC.includes(mic.dataset.action) || !bridge.listen) return;
      if (mic.dataset.apkVoice === 'pass') { delete mic.dataset.apkVoice; return; }
      // 2.3.6 and 2.1: the version's own "Speak now" screen opens as usual, and the phone listens behind it.
      const ownScreen = /versions\/(2\.3\.6|2\.1|2\.2)\//.test(location.pathname) && typeof bridge.recognize === 'function';
      if (ownScreen) { pending = mic; return; }
      event.preventDefault(); event.stopImmediatePropagation();
      pending = mic;
      let ok = false;
      try { ok = !!bridge.listen((navigator.language || 'en').slice(0, 5)); } catch (error) { ok = false; }
      // No speech recognition on the phone: the version's own (simulated) voice search.
      if (!ok) { mic.dataset.apkVoice = 'pass'; mic.click(); }
    }, true);
    const field = () => [...document.querySelectorAll('#screen input[type="search"], #screen input[type="text"], #screen input:not([type]), #screen textarea')]
      .find(el => el.offsetParent && !el.disabled && !el.readOnly);
    function type(el, text) {
      el.focus();
      el.value = text; el.dispatchEvent(new Event('input', {bubbles: true}));
      const enter = new KeyboardEvent('keydown', {key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true});
      if (el.dispatchEvent(enter) && el.form) { if (el.form.requestSubmit) el.form.requestSubmit(); else el.form.dispatchEvent(new Event('submit', {bubbles: true, cancelable: true})); }
      el.dispatchEvent(new Event('change', {bubbles: true}));
      window.apkKeyboardBack?.();
      // The version's own keyboard (6.0.1, 7.1.2, 2.1) goes down with the search.
      window.MM?.ime?.hide?.(); el.blur();
      setTimeout(() => { window.MM?.ime?.hide?.(); if (document.activeElement === el) el.blur(); }, 400);
    }
    window.apkHeard = text => {
      const mic = pending; pending = null;
      text = String(text || '').trim();
      if (!text) return;
      // Heard behind the version's own Voice Search screen: Google's results for the words, as Voice Search did.
      if (window.GBRealVoice?.take()) {
        if (window.RealFrame && window.RealWeb) {
          // Leave the Voice Search screen (the simulator's Home key), then show the results.
          const home = document.createElement('button'); home.hidden = true; home.dataset.action = 'home';
          document.querySelector('#screen')?.append(home); home.click(); home.remove();
          window.RealWeb.open(window.RealWeb.search(text)); return;
        }
      }
      // A search box already on screen (the Google app): fill it in. Otherwise open the bar's search screen first.
      let el = field();
      if (el) { type(el, text); return; }
      const box = mic?.parentElement?.closest('form, [class*="search"], [class*="qsb"], [class*="sbar"], .home-search') || mic?.parentElement;
      const open = box && [...box.querySelectorAll('[data-action]')].find(n => n !== mic && !MIC.includes(n.dataset.action));
      open?.click();
      let tries = 0;
      const wait = setInterval(() => { el = field(); if (el || ++tries > 20) { clearInterval(wait); if (el) type(el, text); } }, 100);
    };
  }
  if (bridge) { if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', voiceSearch); else voiceSearch(); }

  window.RealLauncher = {
    active: !!bridge,
    // Android's own "Uninstall this app?" prompt for the launcher itself.
    uninstall: () => { try { bridge?.uninstallSelf?.(); } catch (error) { /* no bridge */ } },
    VERSIONS,
    all: () => all,
    shown: () => { const ids = shownIds(); return all.filter(app => ids.includes(app.id)); },
    isShown: id => shownIds().includes(id),
    // Hide or unhide one real app in the drawer.
    toggle(id) { const ids = shownIds(); store({shown: ids.includes(id) ? ids.filter(x => x !== id) : [...ids, id]}); },
    setShown(ids) { store({shown: ids.filter(id => all.some(app => app.id === id))}); },
    starters,
    // The icon's full address (served by the APK at <site>/real-icon/<file>).
    iconUrl: app => `${ROOT}real-icon/${encodeURIComponent(String(app?.file || ''))}`,
    iconUrlFor: id => id === SETTINGS_ID ? `${ROOT}real-icon/${SELF.replace('/', '__')}.png` : `${ROOT}real-icon/${encodeURIComponent(String(all.find(app => app.id === id)?.file || String(id).slice(5).replace('/', '__') + '.png'))}`,
    label: id => id === SETTINGS_ID ? 'Launcher settings' : all.find(app => app.id === id)?.label || '',
    // The drawer's real entries: the shown apps, then Launcher settings (versions 4.0.4 and later, launcher-mode.js).
    SETTINGS_ID,
    drawer: () => [...window.RealLauncher.shown(), {id: SETTINGS_ID, label: 'Launcher settings', file: SELF.replace('/', '__') + '.png'}],
    launch: id => { try { bridge?.launch(String(id).slice(5)); } catch (error) { /* the app may have been removed */ } },
    // A real phone call: 'incall' when it shows on the launcher's own call screen (the default phone app).
    call: number => { try { return String(bridge?.call?.(String(number)) ?? ''); } catch (error) { return ''; } },
    version: () => { try { return String(bridge?.version?.() || '2.2'); } catch (error) { return '2.2'; } },
    setVersion: version => { try { bridge?.setVersion?.(version); } catch (error) { /* not in the APK */ } },
    defaults: () => { try { return JSON.parse(bridge?.defaults?.() || '{}'); } catch (error) { return {}; } },
    makeDefault: which => { try { bridge?.makeDefault?.(which); } catch (error) { /* not in the APK */ } }
  };
})();

/* Real web: the launcher's native shell hands every address outside its own pages (any host but
   appassets.androidplatform.net) to Android as a "view this link" request, so a link opened from here lands in the
   phone's real browser, and a Google Maps link in the real Google Maps app. The simulated Browser and Maps apps use
   this for typed addresses, searches, directions and navigation. Both switches default on inside the APK and are kept
   in localStorage; in an ordinary browser window nothing is handed over. */
(() => {
  'use strict';
  const bridge = window.AndroidLauncher || null;
  const KEY = 'gingerbread-real-web';
  const read = () => { try { return JSON.parse(localStorage.getItem(KEY) || '{}') || {}; } catch (error) { return {}; } };
  const write = patch => { try { localStorage.setItem(KEY, JSON.stringify({...read(), ...patch})); } catch (error) { /* storage blocked */ } };
  const flag = name => !!bridge && read()[name] !== false;
  const enc = encodeURIComponent;
  const open = url => {
    if (window.RealFrame) { if (!/google\.[a-z.]+\/maps|maps\.google\./i.test(url) && window.gbRealBrowse) window.gbRealBrowse(url); else window.RealFrame.open(url); return; }
    if (!bridge) { try { window.open(url, '_blank', 'noopener'); } catch (error) { /* blocked */ } return; }
    const a = document.createElement('a');
    a.href = url; a.target = '_self'; a.rel = 'noopener'; a.style.display = 'none';
    (document.body || document.documentElement).append(a); a.click(); a.remove();
  };
  const search = q => `https://www.google.com/search?q=${enc(q)}`;
  // A simulator address (with or without a scheme, or "search:words") → the real address, or null to keep it in the simulator.
  function webUrl(address) {
    const a = String(address ?? '').trim();
    if (!a) return null;
    if (a.startsWith('search:')) return a.length > 7 ? search(a.slice(7)) : null;
    if (/^(mailto|tel|sms|smsto|geo|market|intent|javascript|data|file|content):/i.test(a)) return null;
    let u;
    try { u = new URL(/^[a-z][a-z0-9+.-]*:\/\//i.test(a) ? a : `https://${a}`); } catch (error) { return null; }
    if (!/^https?:$/.test(u.protocol)) return null;
    const host = u.hostname.toLowerCase();
    if (host.endsWith('.example')) return null;                       // the simulator's own made-up sites
    if (/^(www\.)?google\.[a-z.]+$/.test(host)) {
      const q = u.searchParams.get('q');
      if (q) return search(q);
      if (u.pathname === '/' || u.pathname === '/m') return null;     // the simulated Google start page
    }
    return u.href;
  }
  const MODES = {drive: 'driving', driving: 'driving', car: 'driving', walk: 'walking', walking: 'walking', bike: 'bicycling', bicycling: 'bicycling', biking: 'bicycling', transit: 'transit'};
  const MAPS = 'https://www.google.com/maps';
  /* The legacy Google Maps (the classic maps.google.com page in its embedded form): a plain map with the place or route,
     no "open in the app" prompts, so it stays inside the launcher. My Location centres on the phone's position. */
  const LEGACY = 'https://maps.google.com/maps';
  const DIRFLG = {driving: 'd', walking: 'w', bicycling: 'b', transit: 'r'};
  const legacy = {
    search: q => `${LEGACY}?q=${enc(q)}&output=embed`,
    directions: (from, to, mode) => `${LEGACY}?saddr=${enc(from || '')}&daddr=${enc(to)}&dirflg=${DIRFLG[MODES[String(mode || '').toLowerCase()] || 'driving'] || 'd'}&output=embed`,
    navigate: to => `${LEGACY}?saddr=&daddr=${enc(to)}&dirflg=d&output=embed`,
    at: (lat, lng, z = 16) => `${LEGACY}?q=${lat},${lng}&z=${z}&output=embed`,
    world: () => `${LEGACY}?ll=39,35&z=3&output=embed`,
    // The phone's position (a few seconds at most), as a map URL.
    here: () => new Promise(resolve => {
      const done = url => { clearTimeout(timer); resolve(url); };
      const timer = setTimeout(() => done(legacy.last || legacy.world()), 6000);
      try { navigator.geolocation.getCurrentPosition(p => { legacy.last = legacy.at(p.coords.latitude.toFixed(5), p.coords.longitude.toFixed(5)); done(legacy.last); }, () => done(legacy.last || legacy.world()), {enableHighAccuracy: true, timeout: 5500, maximumAge: 60000}); }
      catch (error) { done(legacy.world()); }
    })
  };
  window.RealWeb = {
    active: !!bridge,
    browserOn: () => flag('browser'),
    mapsOn: () => flag('maps'),
    setBrowser: on => write({browser: !!on}),
    setMaps: on => write({maps: !!on}),
    open, webUrl, search,
    // The phone's own browser app (its home page).
    browser: () => { try { bridge?.openBrowser?.(); } catch (error) { /* not in the APK */ } },
    legacy,
    maps: {
      search: q => open(legacy.search(q)),
      directions: (from, to, mode) => open(legacy.directions(from, to, mode)),
      navigate: to => open(legacy.navigate(to)),
      here: () => legacy.here().then(open)
    }
  };
})();

/* The phone's own SMS and email notifications (AndroidLauncher.notifications, kept up to date by the APK's notification
   listener through window.gbRealNotes) for the 2.3.6 and 2.1 status bars and shades. Each is {key, kind: 'sms' |
   'email', app, title, text, when}. Opening one runs its own action (the real Messages / Gmail); Clear dismisses them. */
(() => {
  'use strict';
  const bridge = window.AndroidLauncher || null;
  let list = [], live = new Set();
  const read = value => { try { const v = typeof value === 'string' ? JSON.parse(value || '[]') : value; return Array.isArray(v) ? v.filter(n => n && n.key) : []; } catch (error) { return []; } };
  try { list = read(bridge?.notifications?.()); } catch (error) { list = []; }
  // The launcher clears each one from Android's own shade as it arrives, so the list here keeps every note it has seen
  // until it is opened or cleared in the theme (newest first, at most 30).
  window.gbRealNotes = value => {
    const fresh = read(value), keys = new Set(fresh.map(n => n.key)); live = keys;
    list = [...fresh, ...list.filter(n => !keys.has(n.key))].sort((a, b) => (b.when || 0) - (a.when || 0)).slice(0, 30);
    window.dispatchEvent(new Event('gb-real-notes'));
  };
  // Opening a note Android no longer has: its app opens instead.
  const openApp = note => {
    const pkg = String(note?.app || note?.package || '');
    const L = window.RealLauncher, app = pkg && L?.all?.().find(a => String(a.id).startsWith(`real:${pkg}/`));
    if (app) { try { L.launch(app.id); } catch (error) { /* gone */ } }
  };
  window.GBRealNotes = {
    list: () => list,
    open: key => { const note = list.find(n => n.key === key); list = list.filter(n => n.key !== key); if (live.has(key)) { try { bridge?.openNotification?.(String(key)); } catch (error) { openApp(note); } } else openApp(note); window.dispatchEvent(new Event('gb-real-notes')); },
    clear: () => { list = []; try { bridge?.clearNotifications?.(); } catch (error) { /* no listener */ } window.dispatchEvent(new Event('gb-real-notes')); },
    allowed: () => { try { return !!bridge?.notificationAccess?.(); } catch (error) { return false; } },
    allow: () => { try { bridge?.askNotificationAccess?.(); } catch (error) { /* no bridge */ } }
  };
})();

/* Quick settings for the 2.1 shade (2.3.6 has its own row): the phone's real Wi-Fi, Bluetooth, GPS, Vibrate and Sound
   (AndroidLauncher.settings / setSetting), drawn as five raised buttons that turn pink-red while on. */
(() => {
  'use strict';
  const bridge = window.AndroidLauncher || null;
  if (!bridge?.settings || !bridge?.setSetting) return;
  const GLYPH = {
    wifi: '<path d="M3 9.5a13 13 0 0 1 18 0M6 12.8a8.5 8.5 0 0 1 12 0M9 16a4 4 0 0 1 6 0"/><circle cx="12" cy="19" r="1.6" fill="currentColor" stroke="none"/>',
    bluetooth: '<path d="M7 7.5l10 9-5 4.5V3l5 4.5-10 9"/>',
    gps: '<circle cx="12" cy="12" r="6"/><circle cx="12" cy="12" r="2" fill="currentColor" stroke="none"/><path d="M12 2.5v3.5M12 18v3.5M2.5 12H6M18 12h3.5"/>',
    vibrate: '<rect x="8" y="4" width="8" height="16" rx="1.5"/><path d="M5 8v8M2.5 10v4M19 8v8M21.5 10v4"/>',
    sound: '<path d="M4 9.5h3.5L12 5.5v13l-4.5-4H4z"/><path d="M15 9a4 4 0 0 1 0 6M17.5 6.5a7.5 7.5 0 0 1 0 11"/>'
  };
  const LABEL = {wifi: 'Wi-Fi', bluetooth: 'Bluetooth', gps: 'GPS', vibrate: 'Vibrate', sound: 'Sound'};
  const read = () => { try { return JSON.parse(bridge.settings() || '{}') || {}; } catch (error) { return {}; } };
  function state() {
    const r = read();
    return {wifi: !!r.wifi, bluetooth: !!r.bluetooth, gps: !!r.gps, vibrate: !!r.silent && !!r.vibrate, sound: !r.silent};
  }
  function toggle(id) {
    const now = state();
    try {
      if (id === 'vibrate') bridge.setSetting('ringer', now.vibrate ? 'normal' : 'vibrate');
      else if (id === 'sound') bridge.setSetting('ringer', now.sound ? 'silent' : 'normal');
      else bridge.setSetting(id, String(!now[id]));
    } catch (error) { /* the phone refused */ }
  }
  const markup = (cls, action) => {
    const s = state();
    return `<div class="${cls}">${Object.keys(GLYPH).map(id => `<button type="button" class="${cls}-btn${s[id] ? ' on' : ''}" data-action="${action}" data-id="${id}" aria-pressed="${s[id]}" aria-label="${LABEL[id]}"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">${GLYPH[id]}</svg></button>`).join('')}</div>`;
  };
  window.GBQuick = {state, toggle, markup};
})();

/* The phone's real inboxes for the 2.3.6 / 2.1 Messaging, Email and Gmail apps: GBRealInbox.sms() are the recent texts
   (newest first: {id, address, name, body, date, type 1 received / 2 sent, read}); GBRealInbox.emails() the emails the
   phone has notified about ({key, app, from, subject, body, when}). `version` grows whenever either list changes, so
   an app merges them again only then. Reading texts needs Android's SMS permission (asked once, on opening Messaging). */
(() => {
  'use strict';
  const bridge = window.AndroidLauncher || null;
  if (!bridge?.smsList) return;
  const parse = value => { try { const v = JSON.parse(value || '[]'); return Array.isArray(v) ? v : []; } catch (error) { return []; } };
  let sms = [], emails = [], version = 0, stamp = '';
  function refresh() {
    let nextSms = [], nextMail = [];
    try { nextSms = parse(bridge.smsList()); } catch (error) { nextSms = []; }
    try { nextMail = parse(bridge.emails?.()); } catch (error) { nextMail = []; }
    const key = `${nextSms.length}:${nextSms[0]?.id || ''}:${nextSms[0]?.read || ''}|${nextMail.length}:${nextMail[0]?.key || ''}:${nextMail[0]?.when || ''}`;
    sms = nextSms; emails = nextMail;
    if (key !== stamp) { stamp = key; version++; }
    return version;
  }
  const allowed = () => { try { return !!bridge.smsAccess?.(); } catch (error) { return false; } };
  function askOnce() {
    if (allowed()) return;
    try { if (localStorage.getItem('gb-asked-sms')) return; localStorage.setItem('gb-asked-sms', '1'); } catch (error) { /* no storage */ }
    try { bridge.askSms?.(); } catch (error) { /* no bridge */ }
  }
  const sent = new Map();
  window.gbSmsSent = (id, ok) => {
    const done = sent.get(String(id)); if (!done) return;
    // A long text goes out in parts, each reported: the first failure, or the first success, settles it.
    if (!ok || !done.settled) { done.settled = true; try { done(!!ok); } catch (error) { /* screen gone */ } }
    if (!ok) sent.delete(String(id));
    setTimeout(() => { sent.delete(String(id)); window.gbRealInboxChanged?.(); }, 1500);
  };
  window.gbRealInboxChanged = () => { const before = version; refresh(); if (version !== before) window.dispatchEvent(new Event('gb-real-inbox')); };
  window.GBRealInbox = {
    refresh, allowed, askOnce,
    sms: () => sms, emails: () => emails, get version() { return version; },
    reply: (address, body) => { try { bridge.smsReply?.(String(address), String(body || '')); } catch (error) { /* no bridge */ } },
    // Sending straight from the launcher (GBSms: SmsManager, SEND_SMS). send() gives the message's id ('' when it could not
    // go out); done(ok) runs once the radio reports it (window.gbSmsSent).
    direct: () => !!window.GBSms?.send,
    canSend: () => { try { return !!window.GBSms?.canSend?.(); } catch (error) { return false; } },
    askSend: () => { try { window.GBSms?.askSend?.(); } catch (error) { /* no bridge */ } },
    send(address, body, done) {
      let id = '';
      try { id = String(window.GBSms.send(String(address), String(body || '')) || ''); } catch (error) { id = ''; }
      if (id && done) sent.set(id, done);
      return id;
    },
    digits: value => String(value || '').replace(/[^\d+]/g, '').replace(/^\+/, '').slice(-10),
    isGmail: mail => /^com\.google\.android\.gm/.test(mail.app || '')
  };
  refresh();
})();

/* Voice Search with the phone's real microphone (2.3.6 and 2.1): the version's own Speak now / Listening screen calls
   GBRealVoice.start({level, state, fail}) when it appears. The phone then listens (SpeechRecognizer): level(0-1) follows
   the loudness for the mic icon, state('speech' | 'working') the recognizer, fail() when nothing was understood; the
   words heard become a Google search in the Browser (launcher-apk.js apkHeard). */
(() => {
  'use strict';
  const bridge = window.AndroidLauncher || null;
  const available = !!bridge?.recognize && /versions\/(2\.3\.6|2\.1|2\.2)\//.test(location.pathname);
  let active = null;
  window.apkVoiceLevel = level => { try { active?.level?.(Number(level) || 0); } catch (error) { /* screen gone */ } };
  window.apkVoiceState = state => { try { active?.state?.(String(state)); } catch (error) { /* screen gone */ } };
  window.GBRealVoice = {
    available,
    get listening() { return !!active; },
    start(callbacks) {
      if (!available || active) return false;
      let ok = false;
      try { ok = !!bridge.recognize((navigator.language || 'en').slice(0, 5)); } catch (error) { ok = false; }
      if (ok) active = callbacks || {};
      return ok;
    },
    stop() { if (!active) return; active = null; try { bridge.cancelVoice?.(); } catch (error) { /* no bridge */ } },
    // The words arrived: this listening is over (true when the screen had started it).
    take() { const was = !!active; active = null; return was; },
    ended() { const cb = active; active = null; try { cb?.fail?.(); } catch (error) { /* screen gone */ } }
  };
})();

}
