// PostCSS plugin: CSS that Android 4.4.2's WebView (Chromium 30) and other old WebViews can lay out.
//  1. var(--dp) -> 100vmin / 320 (the launcher APK's 1 dp is the screen's short side / 320, ec-real.css).
//  2. After every CSS grid rule the old WebView ignores, a .no-grid fallback rule (flexbox / positioning).
//  3. After every flex rule with gap, a .no-flexgap fallback (margins between the items).
// The fallback rules only apply when html carries those classes (legacy-boot.js sets them when the WebView lacks
// grid / flex gap), so newer phones keep exactly the original layout.
const DP = '(100vmin / 320)';

function prefix(sel, cls) {
  return sel.split(',').map(s => {
    s = s.trim();
    if (/^html\b/.test(s)) return s.replace(/^html/, 'html.' + cls);
    if (/^(\.apk-launcher|\.legacy-webview|:root)\b/.test(s)) return s.replace(/^:root/, 'html').replace(/^/, '.' + cls);
    return '.' + cls + ' ' + s;
  }).join(',');
}
function children(sel, cls, tail) {
  return sel.split(',').map(s => prefix(s.trim(), cls) + ' > ' + tail).join(',');
}
const decls = rule => { const o = {}; (rule.nodes || []).forEach(d => { if (d.type === 'decl') o[d.prop] = d.value; }); return o; };
function gaps(v) {
  if (!v) return [null, null];
  const parts = v.match(/calc\([^()]*(?:\([^()]*\)[^()]*)*\)|[^\s]+/g) || [];
  return [parts[0], parts[1] || parts[0]];     // row-gap, column-gap
}
function tracks(v) {
  if (!v) return null;
  let m = /^repeat\(\s*(\d+)\s*,\s*(.+)\)$/.exec(v.trim());
  if (m) return {n: +m[1], size: m[2].trim()};
  const list = v.trim().split(/\s+/);
  if (list.every(x => x === '1fr')) return {n: list.length, size: '1fr'};
  return null;
}
const flexible = size => /fr$|^minmax\(\s*0\s*,\s*1fr\s*\)$/.test(size);

module.exports = () => ({
  postcssPlugin: 'legacy-css',
  Declaration(d) {
    if (d.value.includes('var(--dp)')) {
      // inside calc(): a bracketed term; anywhere else: its own calc()
      const src = d.value; let depth = 0, out = '';
      for (let j = 0; j < src.length; j++) {
        if (src.startsWith('calc(', j)) { depth++; out += 'calc('; j += 4; continue; }
        if (src[j] === '(' && depth) { depth++; out += '('; continue; }
        if (src[j] === ')' && depth) { depth--; out += ')'; continue; }
        if (src.startsWith('var(--dp)', j)) { out += depth ? DP : 'calc' + DP; j += 8; continue; }
        out += src[j];
      }
      d.value = out;
    }
    if (/min\(\s*100vw\s*,\s*100vh\s*\)\s*\/\s*320/.test(d.value)) d.value = d.value.replace(/min\(\s*100vw\s*,\s*100vh\s*\)\s*\/\s*320/, '100vmin / 320');
  },
  RuleExit(rule) {
    if (rule.__legacyDone || (rule.selector || '').includes('.no-grid') || (rule.selector || '').includes('.no-flexgap')) return;
    rule.__legacyDone = true;
    const d = decls(rule), sel = rule.selector, add = [];
    const isGrid = /^(inline-)?grid$/.test((d.display || '').trim());
    // stacked pictures in one cell
    if (/^1\s*\/\s*1$/.test((d['grid-area'] || '').trim()))
      add.push(`${prefix(sel, 'no-grid')}{position:absolute;top:0;right:0;bottom:0;left:0;margin:auto}`);
    if (isGrid) {
      const cols = tracks(d['grid-template-columns']), rows = tracks(d['grid-template-rows']);
      const [rg, cg] = gaps(d.gap || (d['row-gap'] || d['column-gap'] ? `${d['row-gap'] || 0} ${d['column-gap'] || 0}` : null));
      if (!d['grid-template-columns'] && !d['grid-template-rows'] && /center/.test(d['place-items'] || d['align-items'] || ''))
        add.push(`${prefix(sel, 'no-grid')}{display:-webkit-flex;display:flex;-webkit-align-items:center;align-items:center;-webkit-justify-content:center;justify-content:center}`);
      else if (cols && (!d['grid-template-rows'] || rows)) {
        const n = cols.n, w = flexible(cols.size) ? (cg ? `calc((100% - ${n - 1} * ${cg}) / ${n})` : `${100 / n}%`) : cols.size;
        const h = rows && flexible(rows.size) ? (rg ? `calc((100% - ${rows.n - 1} * ${rg}) / ${rows.n})` : `${100 / rows.n}%`)
          : (d['grid-auto-rows'] && !/minmax|fr/.test(d['grid-auto-rows']) ? d['grid-auto-rows'] : null);
        const ac = (d['align-content'] || '').trim(), jc = (d['justify-content'] || '').trim();
        add.push(`${prefix(sel, 'no-grid')}{display:-webkit-flex;display:flex;-webkit-flex-wrap:wrap;flex-wrap:wrap;` +
          `-webkit-align-content:${ac === 'center' ? 'center' : 'flex-start'};align-content:${ac === 'center' ? 'center' : 'flex-start'};` +
          `-webkit-align-items:flex-start;align-items:flex-start${jc === 'center' ? ';-webkit-justify-content:center;justify-content:center' : ''}}`);
        add.push(`${children(sel, 'no-grid', '*')}{-webkit-flex:none;flex:none;box-sizing:border-box;width:${w}${h ? ';height:' + h : ''}}`);
        if (cg && cg !== '0') add.push(`${children(sel, 'no-grid', `*:not(:nth-child(${n}n+1))`)}{margin-left:${cg}}`);
        if (rg && rg !== '0') add.push(`${children(sel, 'no-grid', `*:nth-child(n+${n + 1})`)}{margin-top:${rg}}`);
      }
    } else if (/flex/.test(d.display || '') && (d.gap || d['row-gap'] || d['column-gap'])) {
      const [rg, cg] = gaps(d.gap || `${d['row-gap'] || 0} ${d['column-gap'] || 0}`);
      const col = /column/.test(d['flex-direction'] || '');
      const g = col ? rg : cg;
      if (g && g !== '0') add.push(`${children(sel, 'no-flexgap', '* + *')}{margin-${col ? 'top' : 'left'}:${g}}`);
    }
    if (!add.length) return;
    const postcss = require('postcss');
    let at = rule;
    for (const css of add) { const r = postcss.parse(css).first; r.__legacyDone = true; at.after(r); at = r; }
  }
});
module.exports.postcss = true;
