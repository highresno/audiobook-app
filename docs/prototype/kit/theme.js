// Refined Futurism: theme + accent. Load in <head> (before paint) to avoid a flash.
// Modes cycle system -> light -> dark. Any <button data-rf-theme-toggle> is wired automatically.
(function () {
  var d = document.documentElement, s = localStorage, ORDER = ['system', 'light', 'dark'];
  var LABEL = { system: 'System', light: 'Light', dark: 'Dark' };
  var mode = s.getItem('rf-theme'); if (ORDER.indexOf(mode) < 0) mode = 'system';
  var accent = s.getItem('rf-accent') || 'violet';          // violet | blue | teal | rose | amber
  var mq = matchMedia('(prefers-color-scheme: dark)');
  function sync() {
    document.querySelectorAll('[data-rf-theme-toggle]').forEach(function (b) {
      var next = ORDER[(ORDER.indexOf(mode) + 1) % 3];
      b.setAttribute('aria-label', 'Theme: ' + LABEL[mode] + '. Switch to ' + LABEL[next].toLowerCase());
      b.title = 'Theme: ' + LABEL[mode];
    });
  }
  function apply() {
    d.setAttribute('data-theme-mode', mode);
    d.setAttribute('data-theme', mode === 'system' ? (mq.matches ? 'dark' : 'light') : mode);
    d.setAttribute('data-accent', accent);
    d.style.colorScheme = d.getAttribute('data-theme');
    sync();
  }
  mq.addEventListener('change', apply); apply();
  document.addEventListener('click', function (e) {
    var b = e.target.closest && e.target.closest('[data-rf-theme-toggle]'); if (b) window.RF.cycleTheme();
  });
  document.addEventListener('DOMContentLoaded', sync);
  window.RF = {
    mode: function () { return mode; },
    setTheme: function (m) { mode = ORDER.indexOf(m) < 0 ? 'system' : m; s.setItem('rf-theme', mode); apply(); },
    cycleTheme: function () { window.RF.setTheme(ORDER[(ORDER.indexOf(mode) + 1) % 3]); },
    setAccent: function (a) { accent = a; s.setItem('rf-accent', a); apply(); }
  };
})();
