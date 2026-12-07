/* Instant press highlight (2.1 and 2.3.6). Android's web view only applies :active after a touch has been held for a
   moment, so a light, quick tap often ended before the orange pressed look appeared. Every :active rule in the page's
   own style sheets gets a copy keyed to a .gb-touch class, which is set on the touched element and its parents from the
   very first touch and kept for at least 140 ms, so even a light tap shows the highlight. */
(() => {
  'use strict';
  // In the launcher app, switch to its full-screen mode straight away, so the site's top bar and on-screen keys never show.
  if (window.AndroidLauncher) document.documentElement.classList.add('apk-launcher');
  const done = new WeakSet();
  const loaded = new Map();
  const preload = src => { if (loaded.has(src)) return; const i = new Image(); i.decoding = 'sync'; i.src = src; i.decode?.().catch(() => {}); loaded.set(src, i); };
  function mirror() {
    for (const sheet of document.styleSheets) {
      if (done.has(sheet)) continue;
      let rules; try { rules = sheet.cssRules; } catch (error) { continue; }
      if (!rules) continue;
      done.add(sheet);
      const add = [];
      const walk = (list, wrap) => {
        for (const r of list) {
          if (r.cssRules && r.media) { walk(r.cssRules, `@media ${r.media.mediaText}`); continue; }
          if (r.selectorText && /\.gb-(orange|press)\b/.test(r.selectorText)) {
            // Orange states set from script (the search widget's text box, search buttons): their pictures load now too.
            for (const m of r.style.cssText.matchAll(/url\(["']?([^"')]+)["']?\)/g)) preload(new URL(m[1], sheet.href || location.href).href);
          }
          if (!r.selectorText || !r.selectorText.includes(':active')) continue;
          const sel = r.selectorText.split(',').filter(s => s.includes(':active')).map(s => s.replace(/:active/g, '.gb-touch')).join(',');
          add.push(wrap ? `${wrap}{${sel}{${r.style.cssText}}}` : `${sel}{${r.style.cssText}}`);
          // Load the pressed pictures now: a picture fetched only on the first press shows too late for a light tap.
          for (const m of r.style.cssText.matchAll(/url\(["']?([^"')]+)["']?\)/g)) preload(new URL(m[1], sheet.href || location.href).href);
        }
      };
      walk(rules, '');
      if (!add.length) continue;
      const style = document.createElement('style');
      style.dataset.gbTouch = '1';
      style.textContent = add.join('\n');
      document.head.append(style);
      done.add(style.sheet);
    }
  }
  let pressed = [], since = 0, timer = 0;
  const clear = () => { pressed.forEach(el => el.classList.remove('gb-touch')); pressed = []; };
  const press = target => {
    clearTimeout(timer); clear();
    for (let el = target; el && el !== document.body; el = el.parentElement) { el.classList.add('gb-touch'); pressed.push(el); }
    since = Date.now();
  };
  const release = () => { const left = Math.max(0, 140 - (Date.now() - since)); clearTimeout(timer); timer = setTimeout(clear, left); };
  let startY = 0, startX = 0, down = false;
  // Menus and lists are often redrawn right after the touch starts, which drops the class: while the finger is down,
  // any redraw re-lights whatever is under it.
  const relight = new MutationObserver(() => {
    if (!down || pressed.some(el => el.isConnected && el.classList.contains('gb-touch') && el.contains(document.elementFromPoint(startX, startY)))) return;
    const under = document.elementFromPoint(startX, startY);
    if (under) { const keep = since; press(under); since = keep; }
  });
  relight.observe(document.documentElement, {childList: true, subtree: true});
  document.addEventListener('touchstart', ev => { const t = ev.touches[0]; startX = t.clientX; startY = t.clientY; down = true; press(ev.target); }, {capture: true, passive: true});
  document.addEventListener('touchmove', ev => { const t = ev.touches[0]; if (Math.hypot(t.clientX - startX, t.clientY - startY) > 12) { down = false; clearTimeout(timer); clear(); } }, {capture: true, passive: true});
  document.addEventListener('touchend', () => { down = false; release(); }, {capture: true, passive: true});
  document.addEventListener('touchcancel', () => { down = false; clearTimeout(timer); clear(); }, {capture: true, passive: true});
  const start = () => { mirror(); setTimeout(mirror, 1500); setTimeout(mirror, 5000); };
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start); else start();
  window.addEventListener('load', mirror);
})();
