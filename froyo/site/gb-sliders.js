/* Keeps --pct (how far the orange bar runs) up to date on every slider, and lights the knob while it is held. */
(() => {
  const paint = el => { const min = Number(el.min || 0), max = Number(el.max || 100), v = Number(el.value || 0); el.style.setProperty('--pct', `${max > min ? Math.max(0, Math.min(100, (v - min) * 100 / (max - min))) : 0}%`); };
  const all = root => root.querySelectorAll?.('input[type=range]').forEach(paint);
  document.addEventListener('input', event => { if (event.target.matches?.('input[type=range]')) paint(event.target); }, true);
  document.addEventListener('change', event => { if (event.target.matches?.('input[type=range]')) paint(event.target); }, true);
  const hold = on => event => { if (event.target.matches?.('input[type=range]')) event.target.classList.toggle('gb-held', on); };
  document.addEventListener('pointerdown', hold(true), true); document.addEventListener('touchstart', hold(true), true);
  for (const type of ['pointerup', 'pointercancel', 'touchend', 'touchcancel']) document.addEventListener(type, () => document.querySelectorAll('input[type=range].gb-held').forEach(el => el.classList.remove('gb-held')), true);
  new MutationObserver(mutations => { for (const m of mutations) { for (const n of m.addedNodes) { if (n.nodeType === 1) { if (n.matches?.('input[type=range]')) paint(n); all(n); } } } }).observe(document.documentElement, {childList: true, subtree: true});
  const start = () => all(document); if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start); else start();
  // Programmatic value changes (a slider set by the script) are caught on the next frame.
  setInterval(() => document.querySelectorAll('input[type=range]').forEach(paint), 500);
})();
