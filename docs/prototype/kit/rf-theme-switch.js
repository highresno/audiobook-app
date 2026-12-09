/*! <rf-theme-switch> · Refined Futurism theme switch (System / Light / Dark)
 *  Requires tokens.css + components/bundle.css. Works with kit/theme.js (window.RF) or on its own.
 *  Default:            round button that opens to three options on hover, focus or tap. Lives in rf-corner.
 *  variant="labeled":  segmented control with icon + text. Lives in settings.
 *  variant="button":   one round button that cycles System, Light, Dark (the classic rf-theme-toggle).
 *  Attributes: labels="System,Light,Dark"  label="Theme"  size="lg" (44px touch)  expand="left|right"  hotkey="shift+d"
 *  Design system: Refined Futurism (Fanout look). Collapsed = rf-theme-toggle, labeled = rf-segmented, option tooltips = rf-tooltip.
 *  Contract: <html data-theme-mode="system|light|dark" data-theme="light|dark">, localStorage "rf-theme".
 *  Event: document "rf-themechange" { detail: { mode, theme } }
 */
(() => {
  if (customElements.get('rf-theme-switch')) return;

  const ORDER = ['system', 'light', 'dark'];
  const KEY = 'rf-theme';
  const html = document.documentElement;
  const mq = matchMedia('(prefers-color-scheme: dark)');
  const reduced = matchMedia('(prefers-reduced-motion: reduce)');
  const els = new Set();
  let hotkey = null;

  const stored = () => { try { const v = localStorage.getItem(KEY); return ORDER.includes(v) ? v : 'system'; } catch { return 'system'; } };
  const mode = () => (window.RF && RF.mode ? RF.mode() : html.getAttribute('data-theme-mode') || stored());
  const resolve = (m) => (m === 'system' ? (mq.matches ? 'dark' : 'light') : m);
  const token = (n) => getComputedStyle(html).getPropertyValue(n).trim();

  function write(m) {
    if (window.RF && RF.setTheme) return RF.setTheme(m);
    try { localStorage.setItem(KEY, m); } catch {}
    const t = resolve(m);
    html.setAttribute('data-theme-mode', m);
    html.setAttribute('data-theme', t);
    html.style.colorScheme = t;
  }

  function set(m, origin) {
    if (!ORDER.includes(m) || m === mode()) return;
    const from = html.getAttribute('data-theme') || resolve(mode());
    if (from === resolve(m) || !origin || reduced.matches || !document.startViewTransition) return write(m);
    html.classList.add('rf-ts-vt');
    const vt = document.startViewTransition(() => write(m));
    vt.ready.then(() => {
      const { x, y } = origin;
      const r = Math.hypot(Math.max(x, innerWidth - x), Math.max(y, innerHeight - y));
      html.animate(
        { clipPath: [`circle(0px at ${x}px ${y}px)`, `circle(${r}px at ${x}px ${y}px)`] },
        { duration: parseFloat(token('--duration-spatial')) || 380, easing: token('--easing-out') || 'ease-out',
          pseudoElement: '::view-transition-new(root)' });
    }).catch(() => {});
    vt.finished.finally(() => html.classList.remove('rf-ts-vt'));
  }
  const cycle = (o) => set(ORDER[(ORDER.indexOf(mode()) + 1) % 3], o);
  const center = (el) => { const r = el.getBoundingClientRect(); return { x: r.left + r.width / 2, y: r.top + r.height / 2 }; };

  new MutationObserver(() => {
    els.forEach((e) => e.sync());
    document.dispatchEvent(new CustomEvent('rf-themechange', { detail: { mode: mode(), theme: html.getAttribute('data-theme') } }));
  }).observe(html, { attributes: true, attributeFilter: ['data-theme-mode', 'data-theme'] });

  if (!window.RF) {
    mq.addEventListener('change', () => mode() === 'system' && write('system'));
    if (!html.hasAttribute('data-theme-mode')) write(stored());
  }
  addEventListener('storage', (e) => { if (e.key === KEY && ORDER.includes(e.newValue) && e.newValue !== mode()) write(e.newValue); });
  addEventListener('keydown', (e) => {
    if (!hotkey || e.repeat) return;
    const t = e.composedPath()[0];
    if (t && (t.isContentEditable || /^(INPUT|TEXTAREA|SELECT)$/.test(t.tagName))) return;
    if (e.code !== hotkey.code || e.shiftKey !== hotkey.shift || e.altKey !== hotkey.alt || (e.metaKey || e.ctrlKey) !== hotkey.mod) return;
    e.preventDefault();
    cycle(center(hotkey.el));
  });

  // Tabler Icons (outline): device-desktop, sun, moon
  const PATHS = {
    system: '<path d="M3 5a1 1 0 0 1 1 -1h16a1 1 0 0 1 1 1v10a1 1 0 0 1 -1 1h-16a1 1 0 0 1 -1 -1v-10"/><path d="M7 20h10"/><path d="M9 16v4"/><path d="M15 16v4"/>',
    light: '<path d="M8 12a4 4 0 1 0 8 0a4 4 0 1 0 -8 0"/><path d="M3 12h1m8 -9v1m8 8h1m-9 8v1m-6.4 -15.4l.7 .7m12.1 -.7l-.7 .7m0 11.4l.7 .7m-12.1 -.7l-.7 .7"/>',
    dark: '<path d="M12 3c.132 0 .263 0 .393 0a7.5 7.5 0 0 0 7.92 12.446a9 9 0 1 1 -8.313 -12.454l0 .008"/>',
  };
  const icon = (m, sm) => `<svg class="rf-icon${sm ? ' rf-icon--sm' : ''}" viewBox="0 0 24 24" aria-hidden="true">${PATHS[m]}</svg>`;

  const CSS = `
rf-theme-switch{--ts-cell:var(--control-md);display:inline-block;position:relative;vertical-align:middle;flex:none;
 width:var(--ts-cell);height:var(--ts-cell);-webkit-tap-highlight-color:transparent;user-select:none}
rf-theme-switch[size=lg]{--ts-cell:var(--control-lg)}
rf-theme-switch[variant=labeled]{width:auto;height:auto}
.rf-ts{position:relative;display:flex;isolation:isolate}
.rf-ts__opt{all:unset;box-sizing:border-box;position:relative;display:inline-flex;align-items:center;justify-content:center;
 gap:var(--space-2);color:var(--text-muted);cursor:pointer;border-radius:var(--radius-full);
 transition:color var(--duration-micro) var(--easing-out),opacity var(--duration-standard) var(--easing-out)}
.rf-ts__opt:hover,.rf-ts__opt[aria-checked=true]{color:var(--text)}
.rf-ts__opt[aria-checked=true] .rf-icon{color:var(--accent)}
.rf-ts__opt:focus-visible{outline:2px solid var(--focus-ring);outline-offset:2px}
.rf-ts__opt .rf-icon{transition:transform var(--duration-micro) var(--easing-out),color var(--duration-micro) var(--easing-out)}
.rf-ts__opt:active .rf-icon{transform:scale(.92)}
.rf-ts__thumb{position:absolute;z-index:-1;box-sizing:border-box;border-radius:var(--radius-full);background:var(--surface-raised);
 box-shadow:var(--shadow-sm),var(--edge-highlight)}
.rf-ts.is-ready .rf-ts__thumb{transition:transform var(--duration-standard) var(--easing-out),border-color var(--duration-standard) var(--easing-out)}
.rf-ts__hover{position:absolute;z-index:-1;box-sizing:border-box;border-radius:var(--radius-full);background:var(--rf-wash-strong);opacity:0;
 transition:opacity var(--duration-micro) var(--easing-out),transform var(--duration-standard) var(--easing-out)}
.rf-ts.has-hover .rf-ts__hover{opacity:1}
.rf-ts.hover-jump .rf-ts__hover{transition:opacity var(--duration-micro) var(--easing-out)}

rf-theme-switch:not([variant=labeled]) .rf-ts{position:absolute;top:0;right:0;z-index:var(--z-menu);
 --shift:calc((2 - var(--i,0)) * var(--ts-cell));transform:translateX(var(--shift));
 transition:transform var(--duration-standard) var(--easing-out)}
rf-theme-switch[expand=right]:not([variant=labeled]) .rf-ts{right:auto;left:0;--shift:calc(var(--i,0) * var(--ts-cell) * -1)}
rf-theme-switch:not([variant=labeled]) .rf-ts::before{content:"";position:absolute;inset:-4px;z-index:-2;border-radius:var(--radius-full);
 background:var(--rf-glass);-webkit-backdrop-filter:blur(var(--blur-glass)) saturate(1.15);backdrop-filter:blur(var(--blur-glass)) saturate(1.15);
 border:1px solid var(--rf-glass-edge);box-shadow:var(--shadow-md);opacity:0;
 clip-path:inset(-24px calc((2 - var(--i,0)) * var(--ts-cell)) -24px calc(var(--i,0) * var(--ts-cell)) round var(--radius-full));
 transition:opacity var(--duration-standard) var(--easing-out),clip-path var(--duration-standard) var(--easing-out)}
rf-theme-switch:not([variant=labeled]) .rf-ts__opt{width:var(--ts-cell);height:var(--ts-cell)}
rf-theme-switch:not([variant=labeled]) .rf-ts__thumb{top:0;left:0;width:var(--ts-cell);height:var(--ts-cell);border:1px solid var(--border);
 transform:translateX(calc(var(--i,0) * 100%))}
rf-theme-switch:not([variant=labeled]) .rf-ts__hover{top:0;left:0;width:var(--ts-cell);height:var(--ts-cell);transform:translateX(calc(var(--h,0) * 100%))}
rf-theme-switch:not([variant=labeled]) .rf-ts:not(.is-open) .rf-ts__hover{opacity:0}
rf-theme-switch:not([variant=labeled]) .rf-ts__opt[aria-checked=false] .rf-icon{transition:transform var(--duration-panel) var(--easing-out),color var(--duration-micro) var(--easing-out)}
rf-theme-switch:not([variant=labeled]) .rf-ts:not(.is-open) .rf-ts__opt[aria-checked=false]{opacity:0;pointer-events:none}
rf-theme-switch:not([variant=labeled]) .rf-ts:not(.is-open) .rf-ts__opt[aria-checked=false] .rf-icon{transform:scale(.8)}
rf-theme-switch:not([variant=labeled]) .rf-ts.is-open .rf-ts__thumb{background:var(--rf-lit),var(--surface-raised);border-color:var(--rf-lit-edge)}
rf-theme-switch:not([variant=labeled]) .rf-ts:not(.is-open) .rf-ts__opt[aria-checked=true]{color:var(--text-muted)}
rf-theme-switch:not([variant=labeled]) .rf-ts:not(.is-open) .rf-ts__opt[aria-checked=true] .rf-icon{color:inherit}
rf-theme-switch:not([variant=labeled]) .rf-ts:not(.is-open):hover .rf-ts__opt[aria-checked=true]{color:var(--text)}
rf-theme-switch:not([variant=labeled]) .rf-ts:not(.is-open):hover .rf-ts__thumb{border-color:var(--border-control)}
rf-theme-switch:not([variant=labeled]) .rf-ts.is-open{transform:none;transition-duration:var(--duration-panel)}
rf-theme-switch:not([variant=labeled]) .rf-ts.is-open::before{opacity:1;clip-path:inset(-24px round var(--radius-full));
 transition-duration:var(--duration-panel)}
.rf-ts__tip{position:absolute;top:calc(100% + var(--space-3));left:var(--tx,50%);transform:translate(-50%,-2px);white-space:nowrap;
 opacity:0;pointer-events:none;z-index:1;transition:opacity var(--duration-micro) var(--easing-out),transform var(--duration-standard) var(--easing-out),left var(--duration-standard) var(--easing-out)}
.rf-ts__tip.is-jump{transition:opacity var(--duration-micro) var(--easing-out),transform var(--duration-standard) var(--easing-out)}
.rf-ts.is-open .rf-ts__tip.is-on{opacity:1;transform:translate(-50%,0)}

rf-theme-switch[variant=labeled] .rf-ts{display:inline-grid;grid-auto-flow:column;grid-auto-columns:1fr;gap:2px;padding:3px;
 background:var(--surface);border:1px solid var(--border-control);border-radius:var(--radius-full)}
rf-theme-switch[variant=labeled] .rf-ts__opt{height:28px;padding:0 var(--space-3);font:500 13px/18px var(--font-sans)}
rf-theme-switch[variant=labeled] .rf-ts__thumb,rf-theme-switch[variant=labeled] .rf-ts__hover{top:3px;bottom:3px;left:3px;width:calc((100% - 10px) / 3);
 transform:translateX(calc(var(--i,0) * (100% + 2px)))}
rf-theme-switch[variant=labeled] .rf-ts__hover{transform:translateX(calc(var(--h,0) * (100% + 2px)))}
.rf-ts__btip{position:absolute;top:calc(100% + var(--space-2));right:0;white-space:nowrap;z-index:var(--z-menu);pointer-events:none;
 opacity:0;transform:translateY(-2px);transition:opacity var(--duration-micro) var(--easing-out),transform var(--duration-micro) var(--easing-out)}
.rf-ts__btip.is-on{opacity:1;transform:none}
html.rf-ts-vt::view-transition-old(root),html.rf-ts-vt::view-transition-new(root){animation:none;mix-blend-mode:normal}
@media (prefers-reduced-motion:reduce){.rf-ts,.rf-ts::before,.rf-ts *{transition-duration:.01ms!important}}
@media (forced-colors:active){.rf-ts__thumb{border:2px solid Highlight}}`;
  const style = document.createElement('style');
  style.setAttribute('data-rf-theme-switch', '');
  style.textContent = CSS;
  (document.head || html).append(style);

  let uid = 0;
  class RfThemeSwitch extends HTMLElement {
    static observedAttributes = ['variant', 'labels', 'label'];

    connectedCallback() {
      els.add(this);
      const hk = this.getAttribute('hotkey');
      if (hk && !hotkey) {
        const p = hk.toLowerCase().split('+').map((s) => s.trim());
        const k = p.pop();
        const code = /^[a-z]$/.test(k) ? 'Key' + k.toUpperCase() : /^\d$/.test(k) ? 'Digit' + k : null;
        if (code) hotkey = { code, el: this, shift: p.includes('shift'), alt: p.includes('alt'),
          mod: p.includes('mod') || p.includes('ctrl') || p.includes('cmd') };
      }
      this.render();
    }
    disconnectedCallback() {
      els.delete(this);
      this.outside?.();
      if (hotkey?.el === this) hotkey = null;
    }
    attributeChangedCallback() { if (this.isConnected && this.track) this.render(); }

    get labels() {
      const l = (this.getAttribute('labels') || 'System,Light,Dark').split(',').map((s) => s.trim());
      return { system: l[0], light: l[1], dark: l[2] };
    }

    renderButton() {
      // Exact copy of the theme button in Color Picker Lab round 3: rf-theme-toggle, native title, instant switch.
      this.track = null;
      this.innerHTML = `<button type="button" class="rf-theme-toggle">${ORDER.map((m) =>
        `<svg class="rf-ti rf-ti--${m}" viewBox="0 0 24 24" aria-hidden="true">${PATHS[m]}</svg>`).join('')}</button>`;
      const b = (this.btn = this.firstElementChild);
      b.addEventListener('click', () => write(ORDER[(ORDER.indexOf(mode()) + 1) % 3]));
      this.sync();
    }

    render() {
      if (this.getAttribute('variant') === 'button') return this.renderButton();
      this.btn = null;
      const L = this.labels;
      const labeled = this.getAttribute('variant') === 'labeled';
      this.innerHTML = `<div class="rf-ts" role="radiogroup" aria-label="${this.getAttribute('label') || 'Theme'}">
        <span class="rf-ts__hover" aria-hidden="true"></span><span class="rf-ts__thumb" aria-hidden="true"></span>
        ${ORDER.map((m) => `<button type="button" class="rf-ts__opt" role="radio" data-v="${m}" aria-label="${L[m]}">${icon(m, labeled)}${labeled ? `<span aria-hidden="true">${L[m]}</span>` : ''}</button>`).join('')}
        ${labeled ? '' : '<span class="rf-tooltip rf-ts__tip" aria-hidden="true"></span>'}</div>`;
      const track = (this.track = this.querySelector('.rf-ts'));
      track.addEventListener('click', (e) => {
        const b = e.target.closest('.rf-ts__opt');
        if (!b) return;
        if (!labeled && !track.classList.contains('is-open')) { this.open(); return; }
        set(b.dataset.v, e.detail ? { x: e.clientX, y: e.clientY } : center(b));
      });
      track.addEventListener('keydown', (e) => {
        const i = ORDER.indexOf(mode());
        const n = { ArrowRight: i + 1, ArrowDown: i + 1, ArrowLeft: i - 1, ArrowUp: i - 1, Home: 0, End: 2 }[e.key];
        if (n === undefined) return;
        e.preventDefault();
        const b = track.querySelector(`[data-v=${ORDER[(n + 3) % 3]}]`);
        set(b.dataset.v, center(b));
        b.focus();
        this.tip(b);
      });
      track.addEventListener('pointerover', (e) => {
        const b = e.target.closest('.rf-ts__opt');
        if (!b || e.pointerType !== 'mouse') return;
        const fresh = !track.classList.contains('has-hover');
        track.classList.toggle('hover-jump', fresh);
        track.style.setProperty('--h', ORDER.indexOf(b.dataset.v));
        if (fresh) requestAnimationFrame(() => track.classList.add('has-hover'));
      });
      track.addEventListener('pointerleave', () => track.classList.remove('has-hover'));
      if (!labeled) this.wireCollapse(track);
      this.sync();
      requestAnimationFrame(() => requestAnimationFrame(() => track.classList.add('is-ready')));
    }

    wireCollapse(track) {
      let timer;
      this.open = () => { clearTimeout(timer); track.classList.add('is-open'); };
      const close = () => { clearTimeout(timer); track.classList.remove('is-open'); this.tip(null); };
      track.addEventListener('pointerenter', (e) => e.pointerType === 'mouse' && this.open());
      track.addEventListener('pointerleave', (e) => {
        if (e.pointerType !== 'mouse') return;
        this.tip(null);
        timer = setTimeout(() => { if (!track.querySelector(':focus-visible')) close(); }, 220);
      });
      track.addEventListener('pointerover', (e) => { const b = e.target.closest('.rf-ts__opt'); if (b) this.tip(b); });
      track.addEventListener('focusin', (e) => { if (track.querySelector(':focus-visible')) { this.open(); this.tip(e.target); } });
      track.addEventListener('focusout', (e) => { if (!track.contains(e.relatedTarget)) close(); });
      track.addEventListener('keydown', (e) => { if (e.key === 'Escape') close(); });
      this.outside?.();
      const onDoc = (e) => { if (!e.composedPath().includes(this)) close(); };
      document.addEventListener('pointerdown', onDoc);
      this.outside = () => document.removeEventListener('pointerdown', onDoc);
    }

    tip(b) {
      const t = this.querySelector('.rf-ts__tip');
      if (!t) return;
      if (!b) { t.classList.remove('is-on'); return; }
      t.textContent = b.getAttribute('aria-label');
      t.classList.toggle('is-jump', !t.classList.contains('is-on'));
      t.style.setProperty('--tx', b.offsetLeft + b.offsetWidth / 2 + 'px');
      t.classList.add('is-on');
    }

    sync() {
      if (this.btn) {
        const m = mode(), L = this.labels, g = this.getAttribute('label') || 'Theme';
        const next = ORDER[(ORDER.indexOf(m) + 1) % 3];
        this.btn.setAttribute('aria-label', `${g}: ${L[m]}. Switch to ${L[next].toLowerCase()}`);
        this.btn.title = `${g}: ${L[m]}`;
        return;
      }
      if (!this.track) return;
      const m = mode();
      if (this.last && this.last !== m && !reduced.matches) {
        this.track.querySelector(`[data-v=${m}] .rf-icon`)?.animate(
          [{ transform: 'rotate(-45deg) scale(.7)', opacity: 0.3 }, { transform: 'none', opacity: 1 }],
          { duration: parseFloat(token('--duration-panel')) || 260, easing: token('--easing-out') || 'ease-out' });
      }
      this.last = m;
      this.track.style.setProperty('--i', ORDER.indexOf(m));
      this.track.querySelectorAll('.rf-ts__opt').forEach((b) => {
        const on = b.dataset.v === m;
        b.setAttribute('aria-checked', on);
        b.tabIndex = on ? 0 : -1;
      });
    }
  }

  customElements.define('rf-theme-switch', RfThemeSwitch);
  window.RfThemeSwitch = { setIcon(m, svgInner) { if (PATHS[m] === undefined) return; PATHS[m] = svgInner; els.forEach((e) => e.render()); } };
})();
