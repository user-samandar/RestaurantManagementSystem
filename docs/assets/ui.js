/* RestaurantMS web demo — app shell: sign-in, register, navigation, dialogs, toasts. */
(function () {
  'use strict';

  const RMS = window.RMS;
  const { fmt, q } = RMS;

  // ── DOM helpers ─────────────────────────────────────────────
  const esc = (v) => String(v === null || v === undefined ? '' : v)
    .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;').replace(/'/g, '&#39;');
  const $ = (sel, root = document) => root.querySelector(sel);
  const $$ = (sel, root = document) => Array.from(root.querySelectorAll(sel));
  const val = (id) => {
    const el = document.getElementById(id);
    return el ? el.value : '';
  };
  const clear = (...ids) => ids.forEach((id) => {
    const el = document.getElementById(id);
    if (el) el.value = '';
  });

  // ── Icons (24×24 stroke) ────────────────────────────────────
  const ICON = {
    manager: '<path d="M4 20V11"/><path d="M10 20V5"/><path d="M16 20v-6"/><path d="M21 20H3"/>',
    receptionist: '<rect x="3" y="4.5" width="18" height="16" rx="2"/><path d="M8 2.5v4M16 2.5v4M3 10h18"/><path d="M8 14h3M8 17h6"/>',
    waiter: '<path d="M3 18.5h18"/><path d="M5 18.5a7 7 0 0 1 14 0"/><path d="M12 9.5V8"/><path d="M10.5 8h3"/>',
    chef: '<path d="M7 20.5h10"/><path d="M7.5 16.5h9v4h-9z"/><path d="M7.5 16.5A4 4 0 0 1 6.6 8.6a5.4 5.4 0 0 1 10.8 0 4 4 0 0 1-.9 7.9"/>',
    cashier: '<path d="M6 3h12v18l-2-1.4-2 1.4-2-1.4-2 1.4-2-1.4L6 21z"/><path d="M9 8h6M9 12h6M9 16h3"/>',
    grid: '<rect x="3" y="3" width="7.5" height="7.5" rx="1.5"/><rect x="13.5" y="3" width="7.5" height="7.5" rx="1.5"/><rect x="3" y="13.5" width="7.5" height="7.5" rx="1.5"/><rect x="13.5" y="13.5" width="7.5" height="7.5" rx="1.5"/>',
    users: '<circle cx="9" cy="8" r="3.5"/><path d="M2.5 20a6.5 6.5 0 0 1 13 0"/><path d="M16 4.6a3.5 3.5 0 0 1 0 6.8M18 14.2a6.5 6.5 0 0 1 3.5 5.8"/>',
    store: '<path d="M3.5 9 5 4h14l1.5 5"/><path d="M4.5 9v11h15V9"/><path d="M3.5 9h17"/><path d="M10 20v-5h4v5"/>',
    menu: '<path d="M7 3v8M5 3v4.5a2 2 0 0 0 4 0V3M7 11v10"/><path d="M17 21V3c-2.2 1-3.3 3.6-3 7 .1 1.4 1.3 2.5 3 2.5"/>',
    search: '<circle cx="11" cy="11" r="6.5"/><path d="m20.5 20.5-4.8-4.8"/>',
    calendar: '<rect x="3" y="4.5" width="18" height="16" rx="2"/><path d="M8 2.5v4M16 2.5v4M3 10h18"/>',
    bell: '<path d="M6 9a6 6 0 0 1 12 0c0 6.5 2.5 8 2.5 8h-17S6 15.5 6 9"/><path d="M10 20.5a2 2 0 0 0 4 0"/>',
    card: '<rect x="2.5" y="5" width="19" height="14" rx="2"/><path d="M2.5 10h19M6 15h4"/>',
    list: '<path d="M8 6h13M8 12h13M8 18h13"/><circle cx="4" cy="6" r="1"/><circle cx="4" cy="12" r="1"/><circle cx="4" cy="18" r="1"/>',
    logout: '<path d="M9 20.5H5a2 2 0 0 1-2-2v-13a2 2 0 0 1 2-2h4"/><path d="m15.5 16.5 4.5-4.5-4.5-4.5"/><path d="M20 12H9"/>',
    sun: '<circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/>',
    moon: '<path d="M20.5 14.5A8.5 8.5 0 1 1 9.5 3.5a7 7 0 0 0 11 11"/>',
    plus: '<path d="M12 5v14M5 12h14"/>',
    minus: '<path d="M5 12h14"/>',
    x: '<path d="M6 6l12 12M18 6 6 18"/>',
    check: '<path d="m5 12.5 4.5 4.5L19 7.5"/>',
    clock: '<circle cx="12" cy="12" r="8.5"/><path d="M12 7.5V12l3 2"/>',
    refresh: '<path d="M20 11a8 8 0 0 0-14.5-4.5L4 8"/><path d="M4 3.5V8h4.5"/><path d="M4 13a8 8 0 0 0 14.5 4.5L20 16"/><path d="M20 20.5V16h-4.5"/>',
    send: '<path d="M21 3 10 14"/><path d="M21 3l-7 18-4-7-7-4z"/>',
    github: '<path d="M9 19c-4.3 1.4-4.3-2.5-6-3m12 5v-3.5c0-1 .1-1.4-.5-2 2.8-.3 5.5-1.4 5.5-6a4.6 4.6 0 0 0-1.3-3.2 4.2 4.2 0 0 0-.1-3.2s-1.1-.3-3.5 1.3a12.3 12.3 0 0 0-6.2 0C6.5 2.8 5.4 3.1 5.4 3.1a4.2 4.2 0 0 0-.1 3.2A4.6 4.6 0 0 0 4 9.5c0 4.6 2.7 5.7 5.5 6-.6.6-.6 1.2-.5 2V21"/>',
  };
  const icon = (name, cls = '') =>
    '<svg class="icon ' + cls + '" viewBox="0 0 24 24" aria-hidden="true" focusable="false">' + (ICON[name] || '') + '</svg>';

  // ── Labels & chips ──────────────────────────────────────────
  const TABLE_LABEL = { FREE: 'Free', RESERVED: 'Held', OCCUPIED: 'Occupied', OTHER: 'Out of service' };
  const KITCHEN_LABEL = { RECEIVED: 'New', PREPARING: 'Cooking', COMPLETE: 'Ready', CANCELED: 'Cancelled' };
  const RES_LABEL = { CONFIRMED: 'Confirmed', CHECKED_IN: 'Seated', CANCELED: 'Cancelled', ABANDONED: 'No-show', PENDING: 'Pending', REQUESTED: 'Requested' };
  const chip = (kind, value, label) => '<span class="chip chip-' + kind + '-' + value.toLowerCase() + '">' + esc(label) + '</span>';

  // ── Toasts ──────────────────────────────────────────────────
  const MAX_TOASTS = 3;
  function toast(message, kind = 'ok') {
    const host = $('#toasts');
    if (!host) return;
    while (host.children.length >= MAX_TOASTS) host.firstElementChild.remove();
    const el = document.createElement('div');
    el.className = 'toast toast-' + kind;
    el.setAttribute('role', kind === 'error' ? 'alert' : 'status');
    el.innerHTML = icon(kind === 'error' ? 'x' : kind === 'info' ? 'bell' : 'check') + '<span>' + esc(message) + '</span>';
    host.appendChild(el);
    setTimeout(() => el.classList.add('toast-out'), kind === 'error' ? 6500 : 3600);
    setTimeout(() => el.remove(), kind === 'error' ? 7000 : 4100);
  }
  const clearToasts = () => {
    const host = $('#toasts');
    if (host) host.innerHTML = '';
  };

  /** Runs an action; rule violations become a red toast instead of an exception. */
  async function attempt(fn, success) {
    try {
      const result = await fn();
      const message = typeof success === 'function' ? success(result) : success;
      if (message) toast(message);
      return { ok: true, result };
    } catch (e) {
      if (e instanceof RMS.RuleError) toast(e.message, 'error');
      else {
        console.error(e);
        toast('Something went wrong: ' + e.message, 'error');
      }
      return { ok: false, error: e };
    }
  }

  // ── Dialogs (the viewer blocks window.confirm) ──────────────
  function dialog({ title, body, submitLabel = 'Save', danger = false, onSubmit }) {
    return new Promise((resolve) => {
      const dlg = document.createElement('dialog');
      dlg.className = 'dialog';
      dlg.innerHTML =
        '<form method="dialog" class="dialog-form">' +
        '<h2 class="dialog-title">' + esc(title) + '</h2>' +
        '<div class="dialog-body">' + body + '</div>' +
        '<div class="dialog-actions">' +
        '<button type="button" class="btn btn-ghost" data-close>Cancel</button>' +
        '<button type="submit" class="btn ' + (danger ? 'btn-danger' : 'btn-primary') + '">' + esc(submitLabel) + '</button>' +
        '</div></form>';
      document.body.appendChild(dlg);
      const close = (value) => {
        dlg.close();
        dlg.remove();
        resolve(value);
      };
      dlg.querySelector('[data-close]').addEventListener('click', () => close(false));
      dlg.addEventListener('cancel', (e) => {
        e.preventDefault();
        close(false);
      });
      dlg.querySelector('form').addEventListener('submit', async (e) => {
        e.preventDefault();
        if (onSubmit) {
          const ok = await onSubmit(dlg);
          if (ok === false) return; // keep open, the toast explains why
        }
        close(true);
      });
      dlg.showModal();
      const first = dlg.querySelector('input, select, textarea');
      if (first) first.focus();
    });
  }
  const confirmAction = (title, text, label = 'Confirm', danger = true) =>
    dialog({ title, body: '<p>' + esc(text) + '</p>', submitLabel: label, danger });

  // ── Theme ───────────────────────────────────────────────────
  const THEME_KEY = 'rms.theme';
  function applyTheme(theme) {
    if (theme) document.documentElement.setAttribute('data-theme', theme);
  }
  function currentTheme() {
    const set = document.documentElement.getAttribute('data-theme');
    if (set) return set;
    return window.matchMedia && window.matchMedia('(prefers-color-scheme: light)').matches ? 'light' : 'dark';
  }
  function toggleTheme() {
    const next = currentTheme() === 'dark' ? 'light' : 'dark';
    applyTheme(next);
    RMS.store.set('localStorage', THEME_KEY, next);
    render();
  }
  const themeButton = () =>
    '<button class="icon-btn" data-act="theme" type="button" aria-label="Switch to ' + (currentTheme() === 'dark' ? 'light' : 'dark') +
    ' theme" title="Switch theme">' + icon(currentTheme() === 'dark' ? 'sun' : 'moon') + '</button>';

  // ── Demo accounts ───────────────────────────────────────────
  const DEMO = [
    { role: 'MANAGER', username: 'demo.manager', password: 'Manager#2026', does: 'Revenue, staff approvals, branches, tables and the menu.' },
    { role: 'RECEPTIONIST', username: 'demo.receptionist', password: 'Receptionist#2026', does: 'Finds free tables, books guests, checks them in.' },
    { role: 'WAITER', username: 'demo.waiter', password: 'Waiter#2026', does: 'Takes orders seat by seat and sends the bill.' },
    { role: 'CHEF', username: 'demo.chef', password: 'Chef#2026', does: 'Works the kitchen queue and marks food ready.' },
    { role: 'CASHIER', username: 'demo.cashier', password: 'Cashier#2026', does: 'Takes cash, card or check and prints the receipt.' },
  ];
  RMS.DEMO_ACCOUNTS = DEMO;
  const REPO_URL = 'https://github.com/user-samandar/RestaurantManagementSystem';

  // ── Views registry (filled by the role files) ───────────────
  RMS.views = RMS.views || {};
  const ROLE_VIEWS = {
    MANAGER: ['overview', 'staff', 'branches', 'tables', 'menu'],
    RECEPTIONIST: ['find', 'reservations', 'customers', 'alerts'],
    WAITER: ['floor'],
    CHEF: ['kitchen'],
    CASHIER: ['checkout', 'payments'],
  };

  // Per-view UI state that survives re-renders (selected table, seat, filters …)
  const uiState = {};
  RMS.ui = { esc, $, $$, val, clear, icon, chip, toast, attempt, dialog, confirmAction, TABLE_LABEL, KITCHEN_LABEL, RES_LABEL, state: uiState };

  // ── Routing ─────────────────────────────────────────────────
  const route = () => (location.hash || '').replace(/^#/, '');
  function go(name) {
    if (route() === name) render();
    else location.hash = name;
  }
  RMS.go = go;

  function viewAllowed(user, name) {
    return ROLE_VIEWS[user.role].includes(name);
  }

  // ── Rendering ───────────────────────────────────────────────
  /**
   * Keeps what the user typed, the focus and the scroll position across a
   * re-render of the same screen. A different screen (another view, signing
   * in or out) starts fresh at the top.
   */
  function preserving(root, renderFn, sameScreen) {
    if (!sameScreen) {
      renderFn();
      window.scrollTo(0, 0);
      return;
    }
    const values = {};
    $$('input[id], select[id], textarea[id]', root).forEach((el) => {
      values[el.id] = el.type === 'checkbox' || el.type === 'radio' ? { checked: el.checked } : { value: el.value };
    });
    const active = document.activeElement;
    const focusId = active && root.contains(active) ? active.id : null;
    const sel = focusId && typeof active.selectionStart === 'number' ? [active.selectionStart, active.selectionEnd] : null;
    const scroll = window.scrollY;
    renderFn();
    Object.keys(values).forEach((id) => {
      const el = document.getElementById(id);
      if (!el || el.dataset.fresh !== undefined) return;
      if ('checked' in values[id]) el.checked = values[id].checked;
      else if (el.tagName !== 'SELECT' || Array.from(el.options).some((o) => o.value === values[id].value)) el.value = values[id].value;
    });
    if (focusId) {
      const el = document.getElementById(focusId);
      if (el) {
        el.focus({ preventScroll: true });
        if (sel && typeof el.setSelectionRange === 'function') {
          try { el.setSelectionRange(sel[0], sel[1]); } catch (e) { /* not a text input */ }
        }
      }
    }
    window.scrollTo(0, scroll);
  }

  let lastScreen = null;
  function render() {
    const app = $('#app');
    const user = RMS.auth.current();
    const r = route();
    if (!user) {
      const screen = r === 'register' ? 'register' : 'landing';
      const same = screen === lastScreen;
      lastScreen = screen;
      if (screen === 'register') preserving(app, () => (app.innerHTML = registerPage()), same);
      else preserving(app, () => (app.innerHTML = landingPage()), same);
      document.title = 'RestaurantMS';
      return;
    }
    const views = ROLE_VIEWS[user.role];
    const name = viewAllowed(user, r) ? r : views[0];
    if (name !== r) {
      history.replaceState(null, '', '#' + name);
    }
    const view = RMS.views[name];
    const ctx = { user, branchId: user.branchId || 1, state: (uiState[name] = uiState[name] || {}) };
    const screen = user.id + ':' + name;
    const same = screen === lastScreen;
    lastScreen = screen;
    preserving(app, () => (app.innerHTML = shell(user, name, view.render(ctx))), same);
    if (view.after) view.after(ctx);
    document.title = view.label + ' · RestaurantMS';
  }
  RMS.render = render;

  function shell(user, active, content) {
    const d = RMS.db();
    const branch = user.branchId ? q.branch(d, user.branchId) : null;
    const nav = ROLE_VIEWS[user.role].map((name) => {
      const v = RMS.views[name];
      const badge = v.badge ? v.badge({ user, branchId: user.branchId || 1 }) : 0;
      return '<a class="nav-link' + (name === active ? ' is-active' : '') + '" href="#' + name + '"' +
        (name === active ? ' aria-current="page"' : '') + '>' + icon(v.icon) + '<span>' + esc(v.label) + '</span>' +
        (badge ? '<b class="nav-badge">' + badge + '</b>' : '') + '</a>';
    }).join('');
    const switchOptions = DEMO.map((a) => '<option value="' + a.username + '"' + (a.username === user.username ? ' selected' : '') + '>' +
      fmt.role(a.role) + '</option>').join('');
    const isDemo = DEMO.some((a) => a.username === user.username);
    const solo = ROLE_VIEWS[user.role].length === 1; // waiter, chef: one screen, no side menu
    return (
      '<div class="app">' +
      '<header class="app-bar"><div class="app-bar-in">' +
      '<a class="brand" href="#' + ROLE_VIEWS[user.role][0] + '">' + logo() + '<span>RestaurantMS</span></a>' +
      '<span class="bar-branch">' + icon('store') + esc(d.restaurant) + (branch ? ' · ' + esc(branch.name) : ' · all branches') + '</span>' +
      '<span class="bar-spacer"></span>' +
      '<span class="bar-clock" data-clock>' + icon('clock') + fmt.time(Date.now()) + '</span>' +
      '<span class="bar-user"><span class="role-dot role-' + user.role.toLowerCase() + '">' + icon(user.role.toLowerCase()) + '</span>' +
      '<span class="bar-user-text"><b>' + esc(user.fullName || user.username) + '</b><small>' + fmt.role(user.role) + '</small></span></span>' +
      (isDemo ? '<label class="switch-role"><span class="sr-only">Switch demo role</span><select id="switch-role" data-act="switch-role" title="Switch to another demo role">' +
        switchOptions + '</select></label>' : '') +
      themeButton() +
      '<button class="icon-btn" type="button" data-act="logout" aria-label="Sign out" title="Sign out">' + icon('logout') + '</button>' +
      '</div></header>' +
      '<div class="app-body' + (solo ? ' app-body--solo' : '') + '">' +
      (solo ? '' : '<nav class="app-nav" aria-label="' + fmt.role(user.role) + ' views">' + nav + '</nav>') +
      '<main class="app-main" id="view">' + content + '</main>' +
      '</div></div>'
    );
  }

  const logo = () =>
    '<svg class="logo" viewBox="0 0 32 32" aria-hidden="true"><rect x="1" y="1" width="30" height="30" rx="8" class="logo-bg"/>' +
    '<path class="logo-fg" d="M9 23V9h6.2a4.3 4.3 0 0 1 0 8.6H9M15.2 17.6 21 23"/><circle class="logo-dot" cx="23.5" cy="10.5" r="2.5"/></svg>';

  // ── Landing / sign-in page ──────────────────────────────────
  function landingPage() {
    const lock = RMS.auth.lockRemaining();
    const accounts = DEMO.map((a) =>
      '<li class="acct">' +
      '<span class="role-dot role-' + a.role.toLowerCase() + '">' + icon(a.role.toLowerCase()) + '</span>' +
      '<div class="acct-text"><b>' + fmt.role(a.role) + '</b><span>' + esc(a.does) + '</span>' +
      '<code><span>' + a.username + '</span><span>' + a.password + '</span></code></div>' +
      '<button class="btn btn-small btn-outline" type="button" data-act="demo-login" data-user="' + a.username + '">Sign in</button>' +
      '</li>').join('');
    const steps = [
      ['receptionist', 'Receptionist', 'Finds a free table for the party size and time, books the guests and checks them in. Reminders arrive 30 minutes before each booking.'],
      ['waiter', 'Waiter', 'Opens the table, takes the order seat by seat and sends it to the kitchen.'],
      ['chef', 'Chef', 'Sees the ticket, starts cooking, and marks it ready — the waiter gets it in “Ready to serve”.'],
      ['waiter', 'Waiter', 'Serves, adds dessert if asked, and sends the bill to the cashier.'],
      ['cashier', 'Cashier', 'Adds the tip and takes cash, card or check. The table turns free again.'],
    ].map(([r, name, text], i) =>
      '<li class="step"><span class="step-no">' + (i + 1) + '</span><span class="role-dot role-' + r + '">' + icon(r) + '</span>' +
      '<div><b>' + name + '</b><p>' + esc(text) + '</p></div></li>').join('');
    const team = [
      ['Nursulton Tursunqulov', 'Architect & team lead', 'Manager dashboard, entry point & routing, database connection'],
      ['Hamidullo Tursunboyev', 'Front-of-house UI', 'Waiter and receptionist dashboards'],
      ['Samandar Karimov', 'Back-of-house & admin UI', 'Cashier and chef dashboards, quick setup (admin)'],
      ['Muhammadaziz Mirzakarimov', 'Data access layer', 'Database schema and the DAO classes'],
      ['Shohjahon Abduqahhorov', 'Domain models & services', 'Models, enums, exceptions, reservation notifier'],
    ].map(([n, r, w]) => '<li><b>' + n + '</b><span>' + r + '</span><small>' + w + '</small></li>').join('');

    return (
      '<div class="site">' +
      '<header class="site-head"><div class="wrap site-head-in">' +
      '<a class="brand" href="#">' + logo() + '<span>RestaurantMS</span></a>' +
      '<nav class="head-links"><a href="#how">How it works</a><a href="' + REPO_URL + '" target="_blank" rel="noopener">' + icon('github') + 'Source</a>' +
      themeButton() + '</nav></div></header>' +
      '<main>' +
      '<section class="intro"><div class="wrap intro-grid">' +
      '<div class="intro-copy">' +
      '<p class="eyebrow">Restaurant management system · live demo</p>' +
      '<h1>From the first booking to the last receipt.</h1>' +
      '<p class="lede">Reception, floor, kitchen, cashier and management each get their own workspace on one shared set of data. ' +
      'Sign in as any role and run <b>' + esc(RMS.db().restaurant) + '</b>, the demo restaurant.</p>' +
      '<form class="card signin" id="login-form" novalidate>' +
      '<h2>Sign in</h2>' +
      '<label class="field"><span>Username</span><input id="login-user" name="username" autocomplete="username" required></label>' +
      '<label class="field"><span>Password</span><input id="login-pass" name="password" type="password" autocomplete="current-password" required></label>' +
      '<p class="form-msg" id="login-msg" aria-live="polite">' + (lock ? 'Too many failed attempts. Try again in ' + lock + ' s.' : '') + '</p>' +
      '<div class="signin-actions"><button class="btn btn-primary" id="login-btn" type="submit"' + (lock ? ' disabled' : '') + '>Sign in</button>' +
      '<a class="link" href="#register">New staff member? Create an account</a></div>' +
      '</form></div>' +
      '<aside class="card accounts" aria-labelledby="accounts-title">' +
      '<h2 id="accounts-title">Demo accounts</h2>' +
      '<p class="muted">One per role. Credentials are public — this is a portfolio demo, not a real restaurant.</p>' +
      '<ul class="acct-list">' + accounts + '</ul>' +
      '<div class="accounts-foot"><p class="muted small">Your changes stay in this browser until midnight. Open two tabs — Waiter and Chef — to watch an order move between them.</p>' +
      '<button class="btn btn-small btn-ghost" type="button" data-act="reset-demo">' + icon('refresh') + 'Reset demo data</button></div>' +
      '</aside></div></section>' +
      '<section class="how" id="how"><div class="wrap">' +
      '<h2>How an order moves through the restaurant</h2>' +
      '<ol class="steps">' + steps + '</ol>' +
      '<p class="how-manager"><span class="role-dot role-manager">' + icon('manager') + '</span><span><b>The manager</b> watches revenue, open orders and bookings for each branch, approves new staff accounts, and sets up branches, tables and the menu.</span></p>' +
      '</div></section>' +
      '<section class="desktop"><div class="wrap desktop-grid">' +
      '<div><h2>Also a desktop app</h2><p>The project started as a JavaFX desktop application backed by MySQL, built with Maven as a team project for Computer Programming 2 at New Uzbekistan University. ' +
      'This site runs the same business rules — the same tax, table holds and booking windows — in your browser, so it can be tried without installing anything.</p>' +
      '<ul class="facts"><li><b>Java 21 · JavaFX 21</b><span>MVC + DAO + service layer</span></li><li><b>MySQL / MariaDB</b><span>16 tables, JDBC, transactions</span></li>' +
      '<li><b>Security</b><span>PBKDF2 password hashing, approval for new accounts, login lockout</span></li></ul>' +
      '<a class="btn btn-outline" href="' + REPO_URL + '" target="_blank" rel="noopener">' + icon('github') + 'Read the source code</a></div>' +
      '<figure class="shot"><img src="assets/screens/desktop-manager.png" alt="The JavaFX manager dashboard: revenue cards, a seven-day revenue chart and best sellers." loading="lazy" width="1180" height="780">' +
      '<figcaption>Manager overview in the JavaFX desktop app</figcaption></figure>' +
      '</div></section>' +
      '</main>' +
      '<footer class="site-foot"><div class="wrap">' +
      '<h2>Team Friends</h2><ul class="team">' + team + '</ul>' +
      '<p class="muted small">Computer Programming 2 · New Uzbekistan University · 2026. Demo restaurant, people and phone numbers are fictional.</p>' +
      '</div></footer>' +
      '</div>'
    );
  }

  // ── Register page (week-12 lab, staff version) ──────────────
  function registerPage() {
    const d = RMS.db();
    const branches = q.activeBranches(d).map((b) => '<option value="' + b.id + '">' + esc(b.name) + '</option>').join('');
    return (
      '<div class="site">' +
      '<header class="site-head"><div class="wrap site-head-in"><a class="brand" href="#">' + logo() + '<span>RestaurantMS</span></a>' +
      '<nav class="head-links">' + themeButton() + '</nav></div></header>' +
      '<main class="wrap register-wrap">' +
      '<form class="card register" id="register-form" novalidate>' +
      '<h1>Create a staff account</h1>' +
      '<p class="muted">A manager approves new accounts before the first sign-in. Try it: register here, then sign in as the manager and approve yourself under Staff.</p>' +
      '<div class="form-grid">' +
      '<label class="field"><span>Full name</span><input id="reg-name" autocomplete="name" placeholder="e.g. Aziz Rahimov"></label>' +
      '<label class="field"><span>Username</span><input id="reg-user" autocomplete="username" placeholder="3–30 letters, digits, . _ -"></label>' +
      '<label class="field span-2"><span>Email</span><input id="reg-email" type="email" autocomplete="email" placeholder="name@example.com"></label>' +
      '<label class="field"><span>Password</span><input id="reg-pass" type="password" autocomplete="new-password" placeholder="8+ characters, a letter and a digit"></label>' +
      '<label class="field"><span>Confirm password</span><input id="reg-pass2" type="password" autocomplete="new-password"></label>' +
      '<label class="field"><span>Role</span><select id="reg-role"><option value="">Choose your job</option>' +
      '<option value="WAITER">Waiter</option><option value="RECEPTIONIST">Receptionist</option><option value="CHEF">Chef</option><option value="CASHIER">Cashier</option></select></label>' +
      '<label class="field"><span>Branch</span><select id="reg-branch"><option value="">Choose your branch</option>' + branches + '</select></label>' +
      '</div>' +
      '<p class="form-msg" id="reg-msg" aria-live="polite"></p>' +
      '<div class="signin-actions"><button class="btn btn-primary" type="submit" id="reg-btn">Register</button><a class="link" href="#">Back to sign in</a></div>' +
      '</form></main></div>'
    );
  }

  // ── Events ──────────────────────────────────────────────────
  function setMsg(id, text, ok) {
    const el = document.getElementById(id);
    if (!el) return;
    el.textContent = text;
    el.classList.toggle('is-ok', !!ok);
  }

  async function doLogin(username, password) {
    const btn = $('#login-btn');
    if (btn) {
      btn.disabled = true;
      btn.textContent = 'Signing in…';
    }
    try {
      const u = await RMS.auth.login(username, password);
      Object.keys(uiState).forEach((k) => delete uiState[k]);
      clearToasts();
      location.hash = ROLE_VIEWS[u.role][0];
      render();
      toast('Signed in as ' + (u.fullName || u.username) + ' (' + fmt.role(u.role) + ').');
    } catch (e) {
      if (!$('#login-form')) render();
      setMsg('login-msg', e.message);
      if (btn) {
        btn.disabled = RMS.auth.lockRemaining() > 0;
        btn.textContent = 'Sign in';
      }
      if (RMS.auth.lockRemaining() > 0) {
        const timer = setInterval(() => {
          const left = RMS.auth.lockRemaining();
          setMsg('login-msg', left ? 'Too many failed attempts. Try again in ' + left + ' s.' : '');
          const b = $('#login-btn');
          if (b) b.disabled = left > 0;
          if (!left) clearInterval(timer);
        }, 1000);
      }
      const pass = $('#login-pass');
      if (pass) {
        pass.value = '';
        pass.focus();
      }
    }
  }

  document.addEventListener('submit', async (e) => {
    const form = e.target;
    if (form.id === 'login-form') {
      e.preventDefault();
      doLogin(val('login-user'), val('login-pass'));
    } else if (form.id === 'register-form') {
      e.preventDefault();
      const btn = $('#reg-btn');
      btn.disabled = true;
      setMsg('reg-msg', 'Saving…');
      try {
        const u = await RMS.auth.register({
          fullName: val('reg-name'), username: val('reg-user'), email: val('reg-email'),
          password: val('reg-pass'), confirm: val('reg-pass2'), role: val('reg-role'), branchId: val('reg-branch'),
        });
        setMsg('reg-msg', 'Account created for ' + u.username + '. A manager must approve it before you can sign in.', true);
        setTimeout(() => {
          location.hash = '';
          render();
          const user = $('#login-user');
          if (user) user.value = u.username;
          setMsg('login-msg', 'Account created. You can sign in once a manager approves it.', true);
        }, 2200);
      } catch (err) {
        btn.disabled = false;
        setMsg('reg-msg', err.message);
      }
    } else if (form.dataset.form) {
      e.preventDefault();
      dispatch(form.dataset.form, form, e);
    }
  });

  document.addEventListener('click', (e) => {
    const el = e.target.closest('[data-act]');
    if (!el || el.tagName === 'SELECT') return;
    const act = el.dataset.act;
    if (act === 'theme') return toggleTheme();
    if (act === 'logout') {
      RMS.auth.logout();
      location.hash = '';
      render();
      return;
    }
    if (act === 'demo-login') {
      const a = DEMO.find((x) => x.username === el.dataset.user);
      const userEl = $('#login-user');
      const passEl = $('#login-pass');
      if (userEl) userEl.value = a.username;
      if (passEl) passEl.value = a.password;
      return doLogin(a.username, a.password);
    }
    if (act === 'reset-demo') {
      return confirmAction('Reset demo data?', 'This brings back the original demo restaurant and removes every change made in this browser.', 'Reset').then((ok) => {
        if (ok) {
          RMS.reset();
          toast('Demo data reset.');
        }
      });
    }
    dispatch(act, el, e);
  });

  document.addEventListener('change', (e) => {
    const el = e.target;
    if (el.id === 'switch-role') {
      const a = DEMO.find((x) => x.username === el.value);
      RMS.auth.logout();
      doLogin(a.username, a.password);
      return;
    }
    if (el.dataset && el.dataset.change) dispatch(el.dataset.change, el, e);
  });

  // Live updates while typing (e.g. the cashier's change due)
  document.addEventListener('input', (e) => {
    const el = e.target;
    if (el.dataset && el.dataset.input) dispatch(el.dataset.input, el, e);
  });

  /** Sends a data-act / data-form / data-change / data-input event to the current view's handlers. */
  function dispatch(act, el, e) {
    const user = RMS.auth.current();
    if (!user) return;
    const name = viewAllowed(user, route()) ? route() : ROLE_VIEWS[user.role][0];
    const view = RMS.views[name];
    const handler = view && view.actions && view.actions[act];
    if (!handler) return;
    if (el.tagName === 'A') e.preventDefault();
    handler(el, { user, branchId: user.branchId || 1, state: uiState[name] }, e);
  }

  // ── Boot ────────────────────────────────────────────────────
  function boot() {
    const saved = RMS.store.get('localStorage', THEME_KEY);
    if (saved && !document.documentElement.getAttribute('data-theme')) applyTheme(saved);
    const { refreshed } = RMS.load();
    RMS.onChange(() => render());
    window.addEventListener('hashchange', render);
    render();
    if (refreshed) toast('Demo data refreshed for today.', 'info');
    const tick = () => {
      const created = RMS.tick();
      const user = RMS.auth.current();
      if (user && user.role === 'RECEPTIONIST') created.forEach((n) => toast(n.content, 'info'));
      $$('[data-clock]').forEach((el) => (el.innerHTML = icon('clock') + fmt.time(Date.now())));
      $$('[data-since]').forEach((el) => (el.textContent = fmt.elapsed(Number(el.dataset.since))));
    };
    tick();
    setInterval(tick, 30000);
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', boot);
  else boot();
})();
