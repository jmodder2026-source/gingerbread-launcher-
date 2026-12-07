// Old WebViews (Android 4.4.2's Chromium 30, early 5.x WebViews): mark what the page has to make up for, before any
// stylesheet applies. no-grid: CSS grid; no-flexgap: gap in flex rows; legacy-webview: no CSS variables.
(function () {
  var h = document.documentElement, S = window.CSS && CSS.supports ? function (a, b) { try { return CSS.supports(a, b); } catch (e) { return false; } } : function () { return false; };
  var add = function (c) { h.className += (h.className ? ' ' : '') + c; };
  if (!S('(--a: 0)')) add('legacy-webview');
  if (!S('display', 'grid')) add('no-grid');
  // flex gap: Chrome 84; there is no CSS.supports test for it, so measure once the body exists
  if (!S('display', 'grid') || !S('translate', '1px')) add('no-flexgap');
  else {
    var t = function () {
      var d = document.createElement('div'); d.style.cssText = 'display:flex;flex-direction:column;row-gap:1px;position:absolute;visibility:hidden';
      d.appendChild(document.createElement('div')); d.appendChild(document.createElement('div'));
      document.body.appendChild(d); var ok = d.scrollHeight === 1; d.parentNode.removeChild(d);
      if (!ok) add('no-flexgap');
    };
    if (document.body) t(); else document.addEventListener('DOMContentLoaded', t);
  }
})();
