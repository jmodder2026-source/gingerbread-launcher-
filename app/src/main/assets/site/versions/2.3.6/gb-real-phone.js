/* Launcher APK only: the phone's real contacts, call log, text sending and downloads for the 2.3.6 apps.
   - GBRealPhone.contacts() / callLog(): the phone's address book (people with a number) and its call log, once Android
     allows Contacts and Call log (asked once, when Phone, Contacts or Messaging first opens).
   - GBRealPhone.send(address, body): a real text message from Messaging (Android asks once for "Send SMS"); the
     answer arrives as 'sent' or 'failed' (window.gbRealSmsState) and Messaging marks the message.
   - GBRealPhone.downloads(): the files the Browser downloaded with Android's download manager (Download/ folder),
     for the Downloads app; open / remove / retry act on the real files.
   In an ordinary browser every list is empty and active is false. */
(() => {
  'use strict';
  const bridge = window.AndroidLauncher || null;
  const active = !!(bridge && typeof bridge.contacts === 'function');
  const parse = value => { try { const v = JSON.parse(value || '[]'); return Array.isArray(v) ? v : []; } catch (error) { return []; } };
  const call = (name, ...args) => { try { return bridge?.[name]?.(...args); } catch (error) { return undefined; } };
  const listeners = {sms: new Set(), phone: new Set(), downloads: new Set()};
  const emit = (kind, ...args) => listeners[kind].forEach(fn => { try { fn(...args); } catch (error) { /* a listener failed */ } });

  window.gbRealSmsState = (token, state) => emit('sms', String(token || ''), String(state || ''));
  window.gbRealPhoneChanged = () => emit('phone');
  window.gbRealDownloads = finished => emit('downloads', Number(finished));

  let asked = false;
  window.GBRealPhone = {
    active,
    allowed: () => active && !!call('phoneDataAccess'),
    // Android's Contacts / Call log prompt, once per install (Launcher settings can't undo a "Deny").
    askOnce() {
      if (!active || asked || window.GBRealPhone.allowed()) return;
      asked = true;
      try { if (localStorage.getItem('gb-asked-phone-data')) return; localStorage.setItem('gb-asked-phone-data', '1'); } catch (error) { /* no storage */ }
      call('askPhoneData');
    },
    contacts: () => active ? parse(call('contacts')) : [],
    callLog: () => active ? parse(call('callLog')) : [],
    send(address, body) {
      const token = `sms-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`;
      const state = active ? String(call('smsSend', String(address), String(body), token) || 'no') : 'no';
      return {token, state};
    },
    downloads: () => active ? parse(call('downloads')) : [],
    openDownload: id => call('openDownload', String(id)),
    removeDownloads: ids => call('removeDownloads', ids.map(String).join(',')),
    retryDownload: id => call('retryDownload', String(id)),
    on: (kind, fn) => listeners[kind]?.add(fn),
    // The simulator's contact id for a phone number (the same one the real-inbox sync gives a conversation).
    idFor: number => { const d = String(number || '').replace(/\D/g, '').slice(-8); return Number('9' + (d || '0').padStart(8, '0')); },
    digits: value => String(value || '').replace(/[^\d+]/g, '').replace(/^\+/, '').slice(-10)
  };
})();
