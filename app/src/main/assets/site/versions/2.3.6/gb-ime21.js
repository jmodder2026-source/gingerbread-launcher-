/* Launcher APK: the Android 2.1 keyboard (LatinIME from the 2.1 version, ../2.1/ec-ime.js and its key layouts
   ../2.1/ec-keyboard-data.js) in Android 2.3.6, instead of the phone's own keyboard.
   - Every text field of the simulator is marked inputmode="none", so Android's keyboard stays down.
   - Text fields get the 2.1 QWERTY keyboard (?123 symbols, ALT, sticky / locked shift, sentence caps, the key preview,
     repeating delete and space, the mic key for Voice Search; .com / and @ on address and email fields).
   - Number, phone and PIN fields get a number pad drawn with the same 2.1 keys.
   - It opens when a field gets focus, the screen above shrinks to make room, and Back (or leaving the field) closes it.
   - The lock screen's own PIN / password keyboard is left alone.
   In an ordinary browser (no window.AndroidLauncher) nothing changes. */
(() => {
  'use strict';
  if (!window.AndroidLauncher) return;
  const ROOT = '../2.1/';
  const esc = value => String(value ?? '').replace(/[&<>"']/g, ch => ({'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'})[ch]);
  window.EC = window.EC || {};
  // The 2.1 key layouts (EC.keyboardXml), loaded once.
  const data = new Promise(resolve => {
    if (window.EC.keyboardXml) { resolve(); return; }
    const s = document.createElement('script'); s.src = `${ROOT}ec-keyboard-data.js?v=1`; s.onload = resolve; s.onerror = resolve; document.head.append(s);
  });

  const TEXT = /^(text|search|email|url|password|tel|number)$/;
  const eligible = el => !!el && !!el.closest?.('#screen') && !el.disabled && !el.readOnly &&
    (el.tagName === 'TEXTAREA' || (el.tagName === 'INPUT' && TEXT.test(el.type || 'text'))) &&
    !el.closest('.lock-view, [data-lock-form], .gbkg, .gbkg-password-screen, .credential-entry') && !document.querySelector('#screen .credential-keyboard');
  // Android's keyboard stays down for every field (the attribute is set before a field can take focus).
  const mark = root => {
    const list = root.matches?.('input, textarea') ? [root] : root.querySelectorAll?.('input, textarea') || [];
    for (const el of list) {
      if (el.tagName === 'INPUT' && !TEXT.test(el.type || 'text')) continue;
      if (el.getAttribute('inputmode') === 'none') continue;
      if (el.hasAttribute('inputmode')) el.dataset.imeWas = el.getAttribute('inputmode');
      el.setAttribute('inputmode', 'none');
    }
  };
  const start = () => {
    mark(document);
    new MutationObserver(list => { for (const m of list) for (const n of m.addedNodes) if (n.nodeType === 1) { mark(n); } })
      .observe(document.documentElement, {subtree: true, childList: true});
  };
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start); else start();

  let field = null, layer = null, sheet = 'qwerty', shift = 0, lastShift = 0, preview = null, repeat = 0, numeric = false;
  const screen = () => document.querySelector('#screen');
  const lang = () => (window.i18n?.language || document.documentElement.lang || 'en').slice(0, 2);
  const base = () => lang() === 'de' ? 'qwerty_de' : lang() === 'fr' ? 'qwerty_fr' : 'qwerty';
  const isNumeric = el => el.type === 'number' || el.type === 'tel' || /^(numeric|decimal|tel)$/.test(el.dataset.imeWas || '') || el.dataset.ime === 'phone';
  // The field's keyboardMode (EditorInfo → LatinIME.onStartInputView); voice input is on.
  function mode(el) {
    const kind = el.dataset.ime || (el.type === 'email' ? 'email' : el.type === 'url' || el.closest?.('.rf-edit, .gbbr-edit, [class*="address"]') ? 'url' : 'normal');
    return `id/mode_${kind}_voice`;
  }
  function rows() {
    const x = window.EC.keyboardXml; if (!x) return [];
    const d = x[sheet === 'qwerty' ? base() : sheet] || x.qwerty, want = field ? mode(field) : 'id/mode_normal_voice';
    return d.rows.filter(r => !r.mode || r.mode === want || (!d.rows.some(y => y.mode === want) && r.mode === 'id/mode_normal_voice') || (!d.rows.some(y => y.mode === want || y.mode === 'id/mode_normal_voice') && r.mode === 'id/mode_normal'));
  }
  // The number pad: 2.1's keys in four rows of four.
  const PAD = [[['1'], ['2'], ['3'], ['-5', 'sym_keyboard_delete', 1]], [['4'], ['5'], ['6'], ['.']], [['7'], ['8'], ['9'], ['32', 'sym_keyboard_space', 1]], [['*'], ['0'], ['#'], ['10', 'sym_keyboard_return']]];
  function keyHtml({code, label = '', icon = '', w, gap = 0, sticky = false, on = false, repeatable = false, out = ''}) {
    const bg = sticky ? `btn_keyboard_key_normal_${on ? 'on' : 'off'}` : 'btn_keyboard_key_normal', press = sticky ? `btn_keyboard_key_pressed_${on ? 'on' : 'off'}` : 'btn_keyboard_key_pressed';
    return `<button type="button" class="ecime-key${label.length > 1 ? ' small' : ''}" style="width:${w}%;margin-left:${gap}%" data-code="${esc(code)}" data-out="${esc(out)}"${repeatable ? ' data-repeat="1"' : ''} tabindex="-1"><i class="ec-bg np-lk-${bg}"></i><i class="ec-bg ec-pressed np-lk-${press}"></i>${icon ? `<img src="${ROOT}assets/lk-${icon}.png" alt="">` : `<span>${esc(label)}</span>`}</button>`;
  }
  function draw() {
    if (!layer) return;
    let body = '';
    if (numeric) {
      body = PAD.map(r => `<div class="ecime-row">${r.map(([c, icon, rep]) => icon ? keyHtml({code: c, icon, w: 25, repeatable: !!rep}) : keyHtml({code: String(c.codePointAt(0)), label: c, out: c, w: 25})).join('')}</div>`).join('');
    } else {
      const shifted = sheet === 'qwerty' && shift > 0, x = window.EC.keyboardXml || {};
      body = rows().map(r => `<div class="ecime-row">${r.keys.map(k => {
        const code = k.codes ?? (k.label ? String(k.label.codePointAt(0)) : ''), w = (k.width ?? x.qwerty?.keyWidth ?? 0.1) * 100, gap = (k.gap ?? 0) * 100;
        let icon = k.icon ? k.icon.split('/')[1] : '';
        if (icon === 'sym_keyboard_shift' && shift === 2) icon = 'sym_keyboard_shift_locked';
        const label = k.label ? (shifted && k.label.length === 1 ? k.label.toLocaleUpperCase() : k.label) : '';
        return keyHtml({code, label, icon, w, gap, sticky: !!k.sticky, on: !!k.sticky && shift > 0, repeatable: !!k.repeatable, out: k.output || (label.length === 1 ? label : '')});
      }).join('')}</div>`).join('');
    }
    layer.innerHTML = `<div class="ecime-keys npp-lk-keyboard_background"><i class="ec-bg np-lk-keyboard_background"></i>${body}</div>`;
    fit();
  }
  // adjustResize: the simulator's screen above the keyboard shrinks.
  function fit() {
    const viewport = document.querySelector('#viewport'), s = screen();
    if (!layer || layer.hidden) { s?.classList.remove('ime21-open'); if (viewport) viewport.style.bottom = ''; return; }
    s?.classList.add('ime21-open');
    if (viewport && viewport.parentElement === s) viewport.style.bottom = `${layer.offsetHeight}px`;
    setTimeout(() => field?.scrollIntoView?.({block: 'nearest'}), 60);
  }
  function show(el) {
    const s = screen(); if (!s) return;
    if (field !== el) { sheet = 'qwerty'; shift = 0; }
    field = el; numeric = isNumeric(el);
    if (!layer) {
      layer = document.createElement('div'); layer.className = 'ecime ime21';
      layer.addEventListener('pointerdown', down);
      layer.addEventListener('pointerup', up); layer.addEventListener('pointercancel', up); layer.addEventListener('pointerleave', up);
      layer.addEventListener('mousedown', e => e.preventDefault());
      layer.addEventListener('click', e => { e.preventDefault(); e.stopPropagation(); });
    }
    if (layer.parentNode !== s) s.append(layer);
    layer.hidden = false;
    autoCap();
    data.then(draw);
    draw();
  }
  function hide() {
    if (!layer || layer.hidden) return false;
    layer.hidden = true; field = null; up();
    fit();
    return true;
  }
  // Sentence capitalisation (TextUtils.getCapsMode with CAP_MODE_SENTENCES).
  function autoCap() {
    if (shift === 2 || !field || numeric) return;
    if (/^(email|url|password)$/.test(field.type)) { shift = 0; return; }
    let before = field.value;
    try { before = field.value.slice(0, field.selectionStart ?? field.value.length); } catch (error) { /* no selection on this type */ }
    shift = /^\s*$/.test(before) || /[.!?]\s+$/.test(before) ? 1 : 0;
  }
  const fire = () => field.dispatchEvent(new Event('input', {bubbles: true}));
  function insert(text) {
    if (!field) return;
    let s = null, e = null;
    try { s = field.selectionStart; e = field.selectionEnd; } catch (error) { s = null; }
    if (field.maxLength > 0 && field.value.length - ((e ?? 0) - (s ?? 0)) + text.length > field.maxLength) return;
    if (s == null) field.value += text; else field.setRangeText(text, s, e ?? s, 'end');
    fire();
  }
  function erase() {
    if (!field) return;
    let s = null, e = null;
    try { s = field.selectionStart; e = field.selectionEnd; } catch (error) { s = null; }
    if (s == null) field.value = field.value.slice(0, -1);
    else if (s === e && s > 0) field.setRangeText('', s - 1, s, 'end');
    else if (s !== e) field.setRangeText('', s, e, 'end');
    fire();
  }
  function enter() {
    if (field.tagName === 'TEXTAREA') { insert('\n'); return; }
    const el = field;
    const go = el.dispatchEvent(new KeyboardEvent('keydown', {key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true}));
    el.dispatchEvent(new KeyboardEvent('keyup', {key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true}));
    if (go && el.form) { if (el.form.requestSubmit) el.form.requestSubmit(); else el.form.dispatchEvent(new Event('submit', {bubbles: true, cancelable: true})); }
    el.dispatchEvent(new Event('change', {bubbles: true}));
  }
  function voice() {
    hide(); document.activeElement?.blur?.();
    const b = document.createElement('button'); b.hidden = true; b.dataset.action = 'voice-search';
    screen()?.append(b); b.click(); b.remove();
  }
  function key(btn) {
    const code = Number(btn.dataset.code), out = btn.dataset.out;
    if (code === -1) {   // shift: a tap toggles, a second tap within 400 ms locks (LatinIME.handleShift / double-tap)
      const now = Date.now();
      shift = shift === 1 && now - lastShift < 400 ? 2 : shift ? 0 : 1; lastShift = now;
      if (sheet !== 'qwerty') sheet = sheet === 'symbols' ? 'symbols_shift' : 'symbols';
      draw(); return;
    }
    if (code === -2) { sheet = sheet === 'qwerty' ? 'symbols' : 'qwerty'; shift = 0; if (sheet === 'qwerty') autoCap(); draw(); return; }
    if (code === -5) erase();
    else if (code === -102) { voice(); return; }
    else if (code === 10) { enter(); if (!field || document.activeElement !== field) { hide(); return; } }
    else if (code === 32) insert(' ');
    else if (out) insert(out);
    if (!numeric && sheet === 'qwerty') { if (shift === 1) shift = 0; autoCap(); draw(); }
  }
  function down(event) {
    const btn = event.target.closest('.ecime-key');
    if (!btn) return;
    event.preventDefault();   // keeps the focus in the field
    btn.classList.add('down');
    const span = btn.querySelector('span');
    if (span && span.textContent.length === 1) {
      const s = screen();
      preview ||= Object.assign(document.createElement('div'), {className: 'ecime-preview ime21-preview'});
      preview.innerHTML = `<i class="ec-bg np-fw-keyboard_key_feedback_background"></i><span>${esc(span.textContent)}</span>`;
      s.append(preview); preview.hidden = false;
      const r = btn.getBoundingClientRect(), sr = s.getBoundingClientRect(), pr = preview.getBoundingClientRect();
      preview.style.left = `${r.left + r.width / 2 - pr.width / 2 - sr.left}px`; preview.style.top = `calc(${r.top - sr.top - pr.height}px + 12 * var(--dp))`;
    }
    key(btn);
    if (btn.dataset.repeat) { clearTimeout(repeat); clearInterval(repeat); repeat = setTimeout(() => { repeat = setInterval(() => key(btn), 50); }, 400); }
  }
  function up() {
    clearTimeout(repeat); clearInterval(repeat);
    layer?.querySelectorAll('.down').forEach(b => b.classList.remove('down'));
    if (preview) preview.hidden = true;
  }
  document.addEventListener('focusin', event => { if (eligible(event.target)) show(event.target); }, true);
  document.addEventListener('focusout', () => setTimeout(() => { if (field && document.activeElement !== field && !eligible(document.activeElement)) hide(); }, 0), true);
  // A field that is clicked again (focus kept) brings the keyboard back after Back closed it.
  document.addEventListener('click', event => { const el = event.target.closest?.('input, textarea'); if (eligible(el) && document.activeElement === el && (!layer || layer.hidden)) show(el); }, true);
  // Back closes the keyboard first (InputMethodService.onKeyDown BACK); the APK asks this before its own Back.
  window.apkKeyboardBack = () => { if (!layer || layer.hidden) return false; const el = field; hide(); el?.blur?.(); return true; };
  window.GBIme21 = {show, hide, open: () => !!layer && !layer.hidden};
})();
