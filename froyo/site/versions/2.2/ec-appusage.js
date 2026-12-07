/* Real per-app bookkeeping for Settings (Running services, Battery use): when an app was started and how long it has been
   in the foreground. Opened apps are the processes still alive; Force stop / Stop service ends one. */
(() => {
  'use strict';
  const usage = EC.appUsage = {};
  setInterval(() => {
    const c = EC.context; if (!c || document.hidden) return;
    for (const id of c.ui.recent || []) usage[id] ||= {since: Date.now(), fg: 0};
    if (usage[c.ui.view]) usage[c.ui.view].fg++;
  }, 1000);
  // Closes an app: gone from the recent list, its process and its battery use.
  EC.stopApp = (c, id) => { c.ui.recent = (c.ui.recent || []).filter(v => v !== id); delete usage[id]; };
})();
