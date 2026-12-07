/* Froyo: the Quick Search Box screen copied from 2.3.6 (gb-search.js draws it; this module is the host). */
(() => {
  'use strict';
  const st = c => c.ui.qsb ||= {corpus: '', query: '', selecting: false};
  const looksLikeUrl = q => /^[\w-]+(\.[\w-]+)+(\/\S*)?$/.test(q) || /^https?:\/\//.test(q);
  function items(c) {
    const q = st(c), ctx = {lang: c.lang, corpus: q.corpus, query: q.query, selecting: q.selecting, page: '', corpora: c.data.qsbCorpora, webSuggest: c.data.qsbWebSuggest,
      shortcuts: c.data.qsbShortcuts || [], apps: EC.apps.sorted().map(a => [a.id, EC.apps.label(a.id)]), history: [], titleOf: u => u, messages: [], tracks: [],
      contacts: (c.data.contacts || []).map(p => ({...p, phone: p.phone || ''}))};
    ctx.items = GBSearch.suggest(ctx).map(i => i.shortcut ? i : i.kind === 'app' ? {...i, src: 'assets/' + (EC.apps.get(i.id)?.icon || '')} : i.kind === 'contact' ? {...i, src: 'assets/ct-ic_contact_list_picture.png'} : i);
    c.ui.qsbItems = ctx.items;
    return ctx;
  }
  const focusField = (c, root) => setTimeout(() => { const i = (root || document).querySelector('.gbqs-field input'); if (!i || !i.isConnected) return; i.focus(); i.dispatchEvent(new FocusEvent('focusin', {bubbles: true})); }, 30);
  function launch(c, item) {
    if (!item) return;
    if (!item.shortcut) { c.data.qsbShortcuts = [{kind: item.kind, corpus: item.corpus, id: item.id, text1: item.text1, text2: item.text2 || '', icon: item.icon, src: item.src || ''}, ...(c.data.qsbShortcuts || []).filter(s => !(s.kind === item.kind && s.id === item.id))].slice(0, 12); c.save(); }
    c.ui.qsb = null; c.imeBack?.();
    if (item.kind === 'app') { c.open(item.id); return; }
    if (item.kind === 'contact') { c.ui.contactId = Number(item.id); c.open('contact-view'); return; }
    if (item.kind === 'url') { c.ui.browserGo = /^https?:\/\//.test(item.id) ? item.id : 'http://' + item.id; c.open('browser'); return; }
    const S = EC.text('search'), base = AndroidStrings.format(S.t('EnhancedGoogleSearchProvider/google_search_base'), c.lang, c.lang === 'en' ? 'us' : c.lang);
    c.ui.browserGo = `${base}source=android-search-app&q=${encodeURIComponent(item.id).split('%20').join('+')}`; c.open('browser');
  }
  EC.register('qsb', {
    title: 'Quick Search Box',
    render: c => GBSearch.render(items(c)),
    mount(c, root) {
      const form = root.querySelector('form'), input = root.querySelector('.gbqs-field input');
      if (!input) return;
      input.addEventListener('input', () => {
        st(c).query = input.value; const ctx = items(c);
        root.querySelector('.gbqs-list').innerHTML = GBSearch.list(ctx.items); form.classList.toggle('empty', !input.value);
      });
      form.addEventListener('submit', event => {
        event.preventDefault(); const q = input.value.trim(); if (!q) return;
        st(c).query = q; const ctx = items(c);
        if (!st(c).corpus || st(c).corpus === 'web') launch(c, looksLikeUrl(q) ? {kind: 'url', corpus: 'web', id: q, text1: q, icon: 'gb-qsb-globe.png'} : {kind: 'web', corpus: 'web', id: q, text1: q, icon: 'gb-qsb-magnifying_glass.png'});
        else launch(c, ctx.items.find(i => !i.shortcut) || ctx.items[0]);
      });
      if (!st(c).selecting) focusField(c, root);
    },
    action(name, el, event, c) {
      const q = st(c);
      if (name === 'gbqs-corpora') { q.selecting = !q.selecting; c.render(); return true; }
      if (name === 'gbqs-corpora-close') { q.selecting = false; c.render(); return true; }
      if (name === 'gbqs-corpus') { Object.assign(q, {corpus: el.dataset.id || '', selecting: false}); c.render(); return true; }
      if (name === 'gbqs-pick') { launch(c, c.ui.qsbItems?.[Number(el.dataset.id)]); return true; }
      if (name === 'gbqs-voice') { c.ui.qsb = null; c.imeBack?.(); c.open('voice-search'); return true; }
      if (name === 'gbqs-settings') return true;
      return false;
    },
    back(c) { if (c.ui.qsb?.selecting) { c.ui.qsb.selecting = false; c.render(); return true; } c.ui.qsb = null; c.imeBack?.(); return false; }
  });
  EC.quickSearch = c => { c.ui.qsb = {corpus: '', query: '', selecting: false}; if (c.ui.view === 'qsb') c.render(); else c.open('qsb'); };
})();
