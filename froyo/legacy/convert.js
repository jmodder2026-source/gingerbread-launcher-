// Makes the launcher's web pages run in Android 4.4.2's WebView (Chromium 30) and up:
//  - every .js file and inline <script> -> ES5 (Babel, preset-env, Chrome 30),
//  - every .css file -> PostCSS preset-env for Chrome 30 (inset, :is, logical props, etc.; custom properties kept),
//  - each version's index.html gets core-js, regenerator-runtime and css-vars-ponyfill first in <head>.
// Usage: node convert.js <site dir in> <site dir out> <version>...
const fs = require('fs'), path = require('path');
const babel = require('@babel/core');
const postcss = require('postcss'), presetEnv = require('postcss-preset-env');
const [src, out, ...versions] = process.argv.slice(2);
const TARGET = {chrome: '30'};
const babelOpts = {presets: [[require.resolve('@babel/preset-env'), {targets: TARGET, modules: false}]],
  sourceType: 'script', compact: false, comments: false, babelrc: false, configFile: false};
const css = postcss([require('./legacy-css.js')(), presetEnv({browsers: 'chrome 30', stage: 2, preserve: true,
  features: {'custom-properties': false, 'nesting-rules': false}})]);

let nJs = 0, nCss = 0, errors = [];
function js(code, file) {
  try { return babel.transformSync(code, {...babelOpts, filename: file}).code; }
  catch (e) { errors.push(`${file}: ${e.message.split('\n')[0]}`); return code; }
}
async function walk(dir) {
  for (const name of fs.readdirSync(dir)) {
    const p = path.join(dir, name), rel = path.relative(src, p), o = path.join(out, rel);
    const st = fs.statSync(p);
    if (st.isDirectory()) {
      // only the shared files and the versions we ship
      if (rel.startsWith('versions') && rel.split(path.sep).length === 2 && !versions.includes(name)) continue;
      fs.mkdirSync(o, {recursive: true}); await walk(p); continue;
    }
    if (name.endsWith('.js')) { fs.writeFileSync(o, js(fs.readFileSync(p, 'utf8'), rel)); nJs++; }
    else if (name.endsWith('.css')) {
      try { fs.writeFileSync(o, (await css.process(fs.readFileSync(p, 'utf8'), {from: p})).css); }
      catch (e) { errors.push(`${rel}: ${e.message.split('\n')[0]}`); fs.copyFileSync(p, o); }
      nCss++;
    } else if (name === 'index.html' && rel.startsWith('versions')) {
      let h = fs.readFileSync(p, 'utf8');
      h = h.replace(/<script>([\s\S]*?)<\/script>/g, (m, body) => `<script>${js(body, rel + ' inline')}</script>`);
      const shim = ['legacy-boot.js', 'core-js.min.js', 'regenerator-runtime.js', 'fetch.umd.js', 'legacy-dom.js']
        .map(f => `<script src="../../legacy/${f}"></script>`).join('');
      h = h.replace(/<head>/i, '<head>' + shim);
      // the hand-made grid fallbacks come after every other stylesheet
      h = h.replace(/<\/head>/i, '<link rel="stylesheet" href="../../legacy/legacy-22.css"></head>');
      fs.writeFileSync(o, h);
    } else if (name.endsWith('.gz') && fs.existsSync(p.slice(0, -3))) {
      // Android's build un-gzips .gz assets: the plain file is already there
    } else fs.copyFileSync(p, o);
  }
}
(async () => {
  fs.mkdirSync(out, {recursive: true});
  await walk(src);
  const L = path.join(out, 'legacy'); fs.mkdirSync(L, {recursive: true});
  const nm = path.join(__dirname, 'node_modules');
  fs.copyFileSync(path.join(nm, 'core-js-bundle/minified.js'), path.join(L, 'core-js.min.js'));
  fs.copyFileSync(path.join(nm, 'regenerator-runtime/runtime.js'), path.join(L, 'regenerator-runtime.js'));
  fs.copyFileSync(path.join(__dirname, 'legacy-boot.js'), path.join(L, 'legacy-boot.js'));
  fs.copyFileSync(path.join(__dirname, 'legacy-dom.js'), path.join(L, 'legacy-dom.js'));
  fs.copyFileSync(path.join(__dirname, 'legacy-22.css'), path.join(L, 'legacy-22.css'));
  fs.copyFileSync(path.join(nm, 'whatwg-fetch/dist/fetch.umd.js'), path.join(L, 'fetch.umd.js'));
  console.log('js', nJs, 'css', nCss, 'errors', errors.length); errors.slice(0, 30).forEach(e => console.log(' ', e));
})();
