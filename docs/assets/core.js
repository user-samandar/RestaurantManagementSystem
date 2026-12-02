/* RestaurantMS web demo — data layer and business rules.
 *
 * This file is the browser twin of the Java project's DAO + service layers
 * (OrderService, ReservationService, UserDAO …): the same rules, limits and
 * messages, running on a small in-browser database instead of MySQL.
 *
 * Every change runs through RMS.tx(): the work happens on a copy of the
 * database and is committed only if no rule was broken — the same
 * all-or-nothing behaviour as DatabaseUtil.inTransaction() in Java.
 */
(function () {
  'use strict';

  const RMS = (window.RMS = window.RMS || {});

  // ── Rules shared with the Java app ──────────────────────────
  const RULES = (RMS.RULES = {
    TAX_RATE: 0.1,
    MAX_QTY: 50,
    MAX_GUESTS: 50,
    MAX_TABLE_SEATS: 20,
    SEATING_HOURS: 2,       // a party keeps a table this long
    HOLD_MINUTES: 60,       // table held (RESERVED) this long before a booking
    GRACE_MINUTES: 30,      // … and this long after it
    REMINDER_MINUTES: 30,   // receptionist reminder before a booking
    MAX_FAILED_LOGINS: 5,
    LOCK_SECONDS: 30,
    PBKDF2_ITERATIONS: 600000,
  });

  const MIN = 60 * 1000;
  const HOUR = 60 * MIN;

  class RuleError extends Error {
    constructor(message) {
      super(message);
      this.name = 'RuleError';
    }
  }
  RMS.RuleError = RuleError;
  const fail = (message) => {
    throw new RuleError(message);
  };

  // ── Small helpers ───────────────────────────────────────────
  const round2 = (v) => Math.round((v + Number.EPSILON) * 100) / 100;
  const taxFor = (subtotal) => round2(subtotal * RULES.TAX_RATE);
  const startOfDay = (t) => {
    const d = new Date(t);
    d.setHours(0, 0, 0, 0);
    return d.getTime();
  };
  const sameDay = (a, b) => startOfDay(a) === startOfDay(b);
  RMS.util = { round2, taxFor, startOfDay, sameDay, MIN, HOUR };

  const WEEKDAY = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
  const MONTH = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
  const pad = (n) => String(n).padStart(2, '0');
  RMS.fmt = {
    money: (v) => '$' + (Math.round(v * 100) / 100).toFixed(2),
    time: (t) => {
      const d = new Date(t);
      return pad(d.getHours()) + ':' + pad(d.getMinutes());
    },
    day: (t) => {
      const d = new Date(t);
      return WEEKDAY[d.getDay()] + ' ' + d.getDate() + ' ' + MONTH[d.getMonth()];
    },
    dateTime: (t) => RMS.fmt.day(t) + ', ' + RMS.fmt.time(t),
    when: (t, now = Date.now()) => {
      if (sameDay(t, now)) return 'Today ' + RMS.fmt.time(t);
      if (sameDay(t, now + 24 * HOUR)) return 'Tomorrow ' + RMS.fmt.time(t);
      if (sameDay(t, now - 24 * HOUR)) return 'Yesterday ' + RMS.fmt.time(t);
      return RMS.fmt.dateTime(t);
    },
    elapsed: (t, now = Date.now()) => {
      const m = Math.max(0, Math.floor((now - t) / MIN));
      return m < 60 ? m + ' min' : Math.floor(m / 60) + ' h ' + (m % 60) + ' min';
    },
    isoDate: (t) => {
      const d = new Date(t);
      return d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate());
    },
    hhmm: (t) => RMS.fmt.time(t),
    role: (r) => r.charAt(0) + r.slice(1).toLowerCase(),
  };

  // ── Safe browser storage ────────────────────────────────────
  const store = (RMS.store = {
    get(kind, key) {
      try {
        return window[kind].getItem(key);
      } catch (e) {
        return null;
      }
    },
    set(kind, key, value) {
      try {
        window[kind].setItem(key, value);
        return true;
      } catch (e) {
        return false;
      }
    },
    remove(kind, key) {
      try {
        window[kind].removeItem(key);
      } catch (e) {
        /* storage blocked */
      }
    },
  });

  // ── Database ────────────────────────────────────────────────
  const DB_KEY = 'rms.demo.db.v1';
  const COLLECTIONS = ['branches', 'users', 'menus', 'sections', 'items', 'tables', 'seats', 'customers',
    'reservations', 'orders', 'meals', 'mealItems', 'bills', 'payments', 'notifications'];

  let db = null;
  const listeners = new Set();
  RMS.onChange = (fn) => {
    listeners.add(fn);
    return () => listeners.delete(fn);
  };
  const emit = (source) => listeners.forEach((fn) => fn(source));

  const clone = (o) => (typeof structuredClone === 'function' ? structuredClone(o) : JSON.parse(JSON.stringify(o)));

  function emptyDb(now) {
    const d = { meta: { version: 1, seededAt: now }, seq: {}, restaurant: '' };
    COLLECTIONS.forEach((c) => {
      d[c] = [];
      d.seq[c] = 0;
    });
    return d;
  }

  function insert(d, collection, row) {
    d.seq[collection] += 1;
    const rec = Object.assign({ id: d.seq[collection] }, row);
    d[collection].push(rec);
    return rec;
  }

  // Resolve the dataset's relative time specs (see demo-data.js)
  function resolveTime(spec, now) {
    const [kind, a, b] = spec;
    if (kind === 'ago') return now - a * MIN;
    if (kind === 'quarter') return Math.ceil(now / (15 * MIN)) * 15 * MIN + a * MIN;
    if (kind === 'day') {
      const [h, m] = b.split(':').map(Number);
      const d = new Date(startOfDay(now));
      d.setDate(d.getDate() + a);
      d.setHours(h, m, 0, 0);
      return d.getTime();
    }
    throw new Error('Unknown time spec ' + spec);
  }

  /** Builds the demo restaurant from window.RMS_DEMO with times relative to now. */
  function seed(now) {
    const S = window.RMS_DEMO;
    const d = emptyDb(now);
    d.restaurant = S.restaurant;
    const branchId = {};
    S.branches.forEach((b) => {
      branchId[b.key] = insert(d, 'branches', { name: b.name, location: b.address, active: true }).id;
    });
    S.users.forEach((u) => {
      insert(d, 'users', {
        username: u.username, password: u.passwordHash, fullName: u.fullName, email: u.email,
        role: u.role, branchId: u.branch ? branchId[u.branch] : null, active: u.active,
        createdAt: now - 30 * 24 * HOUR,
      });
    });
    const itemIdByTitle = {};
    Object.keys(S.menus).forEach((bkey) => {
      const m = S.menus[bkey];
      const menu = insert(d, 'menus', { branchId: branchId[bkey], title: m.title, description: m.description });
      m.sections.forEach((s) => {
        const sec = insert(d, 'sections', { menuId: menu.id, title: s.title, description: s.description });
        s.items.forEach((it) => {
          const item = insert(d, 'items', { sectionId: sec.id, title: it.title, description: it.description, price: it.price, available: true });
          if (bkey === 'b1') itemIdByTitle[it.title] = item.id;
        });
      });
    });
    const tableId = {};
    Object.keys(S.tables).forEach((bkey) => {
      S.tables[bkey].forEach((t) => {
        const row = insert(d, 'tables', { branchId: branchId[bkey], number: t.number, capacity: t.capacity, location: t.location, status: t.status });
        if (bkey === 'b1') tableId[t.number] = row.id;
        for (let n = 1; n <= t.capacity; n++) insert(d, 'seats', { tableId: row.id, number: n });
      });
    });
    const customerIds = S.customers.map((c) =>
      insert(d, 'customers', {
        fullName: c.fullName, email: c.email, phone: c.phone,
        lastVisited: c.lastVisitedDaysAgo ? startOfDay(now) - c.lastVisitedDaysAgo * 24 * HOUR : null,
        createdAt: now - 60 * 24 * HOUR,
      }).id
    );
    const receptionist = d.users.find((u) => u.username === 'demo.receptionist');
    const waiter = d.users.find((u) => u.username === 'demo.waiter');
    S.reservations.forEach((r) => {
      const time = resolveTime(r.at, now);
      insert(d, 'reservations', {
        tableId: tableId[r.table], customerId: customerIds[r.customer], reservedBy: receptionist.id,
        time, guests: r.guests, status: r.status, notes: r.notes,
        checkinTime: r.status === 'CHECKED_IN' ? time + 5 * MIN : null, createdAt: now - 2 * 24 * HOUR,
      });
    });
    S.orders.forEach((o) => {
      const created = resolveTime(o.at, now);
      const order = insert(d, 'orders', { tableId: tableId[o.table], waiterId: waiter.id, status: o.status, createdAt: created });
      Object.keys(o.seats).forEach((seatNo) => {
        const seat = d.seats.find((s) => s.tableId === order.tableId && s.number === Number(seatNo));
        const meal = insert(d, 'meals', { orderId: order.id, seatId: seat.id });
        o.seats[seatNo].forEach(([title, qty]) => {
          const item = d.items.find((i) => i.id === itemIdByTitle[title]);
          insert(d, 'mealItems', { mealId: meal.id, itemId: item.id, qty, unitPrice: item.price });
        });
      });
      if (o.bill) {
        const b = o.bill;
        const bill = insert(d, 'bills', {
          orderId: order.id, amount: b.amount, tax: b.tax, tip: b.tip || 0, paid: !!b.paid, createdAt: created + b.after * MIN,
        });
        if (b.paid) {
          const p = { billId: bill.id, amount: b.total, type: b.method, createdAt: created + (b.after + 5) * MIN };
          if (b.method === 'CASH') p.cashTendered = b.tendered;
          if (b.method === 'CREDIT_CARD') Object.assign(p, { nameOnCard: b.name, cardLastFour: b.last4 });
          if (b.method === 'CHECK') Object.assign(p, { bankName: b.bank, checkNumber: b.check });
          insert(d, 'payments', p);
        }
      }
    });
    d.meta.seededAt = now;
    return d;
  }

  function save() {
    store.set('localStorage', DB_KEY, JSON.stringify(db));
  }

  /** Loads the saved demo database, or seeds a fresh one (also when it is from an earlier day). */
  RMS.load = function () {
    const now = Date.now();
    let fresh = false;
    const raw = store.get('localStorage', DB_KEY);
    if (raw) {
      try {
        db = JSON.parse(raw);
        if (!db.meta || db.meta.version !== 1 || !sameDay(db.meta.seededAt, now)) db = null;
      } catch (e) {
        db = null;
      }
    }
    if (!db) {
      db = seed(now);
      fresh = !!raw;
      save();
    }
    return { refreshed: fresh };
  };

  RMS.reset = function () {
    db = seed(Date.now());
    save();
    emit('reset');
  };

  /** Another tab changed the demo data → reload it and redraw. */
  window.addEventListener('storage', (e) => {
    if (e.key !== DB_KEY || !e.newValue) return;
    try {
      db = JSON.parse(e.newValue);
      emit('other-tab');
    } catch (err) {
      /* ignore half-written values */
    }
  });

  /**
   * Runs `work` on a copy of the database and commits it only if no rule was
   * broken — like a SQL transaction. Returns whatever `work` returns.
   */
  RMS.tx = function (work) {
    const draft = clone(db);
    const result = work(draft);
    db = draft;
    save();
    emit('local');
    return result;
  };

  /** Read-only access to the current database. */
  RMS.db = () => db;

  // ── Queries (the "DAO" side) ────────────────────────────────
  const Q = (RMS.q = {
    byId: (d, c, id) => d[c].find((r) => r.id === id) || null,
    branch: (d, id) => Q.byId(d, 'branches', id),
    user: (d, id) => Q.byId(d, 'users', id),
    table: (d, id) => Q.byId(d, 'tables', id),
    customer: (d, id) => Q.byId(d, 'customers', id),
    activeBranches: (d) => d.branches.filter((b) => b.active).sort((a, b) => a.name.localeCompare(b.name)),
    tablesOf: (d, branchId) =>
      d.tables.filter((t) => t.branchId === branchId)
        .sort((a, b) => a.number.length - b.number.length || a.number.localeCompare(b.number)),
    seatsOf: (d, tableId) => d.seats.filter((s) => s.tableId === tableId).sort((a, b) => a.number - b.number),
    menuOf: (d, branchId) => d.menus.find((m) => m.branchId === branchId) || null,
    sectionsOf: (d, menuId) => d.sections.filter((s) => s.menuId === menuId).sort((a, b) => a.id - b.id),
    itemsOf: (d, sectionId) => d.items.filter((i) => i.sectionId === sectionId).sort((a, b) => a.title.localeCompare(b.title)),
    billOf: (d, orderId) => d.bills.find((b) => b.orderId === orderId) || null,
    isPaid: (d, orderId) => {
      const b = Q.billOf(d, orderId);
      return !!(b && b.paid);
    },
    isOpen: (d, o) => o.status !== 'CANCELED' && !Q.isPaid(d, o.id),
    /** Kitchen finished, bill not sent yet: the waiter should bring the food (OrderDAO.findReadyByBranch). */
    isReady: (d, o) => o.status === 'COMPLETE' && Q.isOpen(d, o) && !Q.billOf(d, o.id),
    openOrderForTable: (d, tableId) =>
      d.orders.filter((o) => o.tableId === tableId && Q.isOpen(d, o))
        .sort((a, b) => b.createdAt - a.createdAt || b.id - a.id)[0] || null,
    ordersOfBranch: (d, branchId) => d.orders.filter((o) => Q.table(d, o.tableId).branchId === branchId),
    /** Order with its seats and lines, prices as ordered. */
    orderView: (d, orderId) => {
      const o = Q.byId(d, 'orders', orderId);
      if (!o) return null;
      const table = Q.table(d, o.tableId);
      const meals = d.meals.filter((m) => m.orderId === o.id).map((m) => {
        const seat = Q.byId(d, 'seats', m.seatId);
        const lines = d.mealItems.filter((mi) => mi.mealId === m.id).sort((a, b) => a.id - b.id).map((mi) => {
          const item = Q.byId(d, 'items', mi.itemId);
          return { id: mi.id, mealId: m.id, itemId: mi.itemId, title: item ? item.title : 'Removed dish', qty: mi.qty, price: mi.unitPrice, total: round2(mi.qty * mi.unitPrice) };
        });
        return { id: m.id, seatNumber: seat ? seat.number : 0, lines, subtotal: round2(lines.reduce((s, l) => s + l.total, 0)) };
      }).filter((m) => m.lines.length).sort((a, b) => a.seatNumber - b.seatNumber);
      const subtotal = round2(meals.reduce((s, m) => s + m.subtotal, 0));
      const count = meals.reduce((s, m) => s + m.lines.reduce((x, l) => x + l.qty, 0), 0);
      return { order: o, table, meals, subtotal, tax: taxFor(subtotal), count, bill: Q.billOf(d, o.id) };
    },
    reservationView: (d, r) => {
      const c = r.customerId ? Q.customer(d, r.customerId) : null;
      const t = Q.table(d, r.tableId);
      return Object.assign({}, r, { customerName: c ? c.fullName : 'Walk-in', phone: c ? c.phone : '', tableNumber: t ? t.number : '?', branchId: t ? t.branchId : null });
    },
    hasConflict: (d, tableId, time, excludeId) =>
      d.reservations.some((r) => r.tableId === tableId && r.id !== excludeId && (r.status === 'CONFIRMED' || r.status === 'CHECKED_IN')
        && r.time > time - RULES.SEATING_HOURS * HOUR && r.time < time + RULES.SEATING_HOURS * HOUR),
  });

  // ── Input rules (InputRules.java) ───────────────────────────
  const CHECK = (RMS.check = {
    username(v) {
      if (!v) return 'Username is required.';
      if (!/^[A-Za-z0-9._-]{3,30}$/.test(v)) return 'Username must be 3–30 characters: letters, digits, dot, dash or underscore.';
      return null;
    },
    email(v) {
      if (!v) return 'Email is required.';
      if (!/^[^@\s]+@[^@\s]+\.[^@\s]{2,}$/.test(v)) return 'Enter a valid email address, e.g. name@example.com.';
      return null;
    },
    password(v) {
      if (!v) return 'Password is required.';
      if (v.length < 8) return 'Password must be at least 8 characters.';
      if (!/[A-Za-z]/.test(v) || !/[0-9]/.test(v)) return 'Password must contain at least one letter and one digit.';
      return null;
    },
    lastFour: (v) => /^[0-9]{4}$/.test(v || ''),
  });

  // ── Passwords: the same PBKDF2 format as PasswordHasher.java ─
  const enc = new TextEncoder();
  const b64 = (bytes) => btoa(String.fromCharCode.apply(null, Array.from(bytes)));
  const unb64 = (s) => Uint8Array.from(atob(s), (c) => c.charCodeAt(0));

  async function derive(password, salt, iterations) {
    if (!(window.crypto && crypto.subtle)) fail('This browser cannot hash passwords here. Open the demo over https.');
    const key = await crypto.subtle.importKey('raw', enc.encode(password), 'PBKDF2', false, ['deriveBits']);
    const bits = await crypto.subtle.deriveBits({ name: 'PBKDF2', hash: 'SHA-256', salt, iterations }, key, 256);
    return new Uint8Array(bits);
  }

  RMS.password = {
    async hash(password) {
      const salt = crypto.getRandomValues(new Uint8Array(16));
      const dk = await derive(password, salt, RULES.PBKDF2_ITERATIONS);
      return 'pbkdf2_sha256$' + RULES.PBKDF2_ITERATIONS + '$' + b64(salt) + '$' + b64(dk);
    },
    async verify(candidate, stored) {
      const parts = (stored || '').split('$');
      if (parts.length !== 4 || parts[0] !== 'pbkdf2_sha256') return false;
      const expected = unb64(parts[3]);
      const actual = await derive(candidate, unb64(parts[2]), Number(parts[1]));
      if (actual.length !== expected.length) return false;
      let diff = 0;
      for (let i = 0; i < actual.length; i++) diff |= actual[i] ^ expected[i];
      return diff === 0;
    },
  };

  // ── Authentication & registration ───────────────────────────
  const SESSION_KEY = 'rms.session';
  let failed = 0;
  let lockedUntil = 0;
  // Kept in memory too, so signing in still works where browser storage is blocked
  let sessionId = Number(store.get('sessionStorage', SESSION_KEY)) || null;

  RMS.auth = {
    current() {
      const u = sessionId ? Q.user(db, sessionId) : null;
      return u && u.active ? u : null;
    },
    lockRemaining: () => Math.max(0, Math.ceil((lockedUntil - Date.now()) / 1000)),
    async login(username, password) {
      if (RMS.auth.lockRemaining() > 0) fail('Too many failed attempts. Try again in ' + RMS.auth.lockRemaining() + ' s.');
      if (!username || !password) fail('Please enter both username and password.');
      const u = db.users.find((x) => x.username.toLowerCase() === username.trim().toLowerCase());
      // Same cost whether or not the user exists (no hint about which accounts exist)
      const ok = await RMS.password.verify(password, u ? u.password : 'pbkdf2_sha256$600000$AAAAAAAAAAAAAAAAAAAAAA==$AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=');
      if (!u || !ok) {
        failed += 1;
        if (failed >= RULES.MAX_FAILED_LOGINS) {
          failed = 0;
          lockedUntil = Date.now() + RULES.LOCK_SECONDS * 1000;
          fail('Too many failed attempts. Try again in ' + RULES.LOCK_SECONDS + ' s.');
        }
        fail('Incorrect username or password.');
      }
      if (!u.active) fail('This account is not active. New accounts must be approved by a manager; deactivated accounts can be re-activated by a manager.');
      failed = 0;
      sessionId = u.id;
      store.set('sessionStorage', SESSION_KEY, String(u.id));
      return u;
    },
    logout() {
      sessionId = null;
      store.remove('sessionStorage', SESSION_KEY);
    },
    /** The "Register" window: new staff accounts wait for a manager's approval. */
    async register(f) {
      const name = (f.fullName || '').trim();
      const username = (f.username || '').trim();
      const email = (f.email || '').trim();
      if (!name || !username || !email || !f.password || !f.confirm || !f.role || !f.branchId) fail('Please fill in every field.');
      const problem = CHECK.username(username) || CHECK.email(email) || CHECK.password(f.password)
        || (f.password === f.confirm ? null : 'The two passwords do not match.');
      if (problem) fail(problem);
      if (!['WAITER', 'RECEPTIONIST', 'CHEF', 'CASHIER'].includes(f.role)) fail('Choose your job.');
      if (db.users.some((u) => u.username.toLowerCase() === username.toLowerCase())) fail('The username "' + username + '" is already taken.');
      if (db.users.some((u) => (u.email || '').toLowerCase() === email.toLowerCase())) fail('An account with this email already exists.');
      const hash = await RMS.password.hash(f.password);
      return RMS.tx((d) => insert(d, 'users', {
        username, password: hash, fullName: name, email, role: f.role, branchId: Number(f.branchId), active: false, createdAt: Date.now(),
      }));
    },
  };

  // ── Orders: waiter → kitchen → bill → cashier (OrderService) ─
  function requireOrder(d, orderId) {
    const o = Q.byId(d, 'orders', orderId);
    if (!o) fail('Order #' + orderId + ' no longer exists.');
    return o;
  }
  function requireOpen(d, orderId) {
    const o = requireOrder(d, orderId);
    if (o.status === 'CANCELED') fail('Order #' + orderId + ' was cancelled.');
    if (Q.isPaid(d, orderId)) fail('Order #' + orderId + ' is already paid.');
    return o;
  }
  function checkQty(q) {
    if (!Number.isInteger(q) || q < 1 || q > RULES.MAX_QTY) fail('Quantity must be between 1 and ' + RULES.MAX_QTY + '.');
  }
  function sendBackToKitchen(o) {
    if (o.status === 'COMPLETE') o.status = 'RECEIVED';
  }
  /** More food means the guests are not done: a sent bill goes back to the waiter. */
  function withdrawUnpaidBill(d, orderId) {
    const b = Q.billOf(d, orderId);
    if (!b || b.paid) return false;
    d.bills = d.bills.filter((x) => x.id !== b.id);
    return true;
  }
  function refreshUnpaidBill(d, orderId) {
    const b = Q.billOf(d, orderId);
    if (!b || b.paid) return;
    const v = Q.orderView(d, orderId);
    b.amount = v.subtotal;
    b.tax = v.tax;
  }
  function freeTableIfIdle(d, tableId, orderId) {
    const other = d.orders.some((o) => o.tableId === tableId && o.id !== orderId && Q.isOpen(d, o));
    if (!other) Q.table(d, tableId).status = 'FREE';
  }

  RMS.orders = {
    startOrResume: (tableId, waiterId) => RMS.tx((d) => {
      const open = Q.openOrderForTable(d, tableId);
      if (open) return open.id;
      const t = Q.table(d, tableId);
      if (!t) fail('This table no longer exists.');
      if (t.status === 'RESERVED') fail('Table ' + t.number + ' is held for a reservation. Ask the receptionist to check the guests in first.');
      if (t.status === 'OTHER') fail('Table ' + t.number + ' is out of service.');
      const o = insert(d, 'orders', { tableId, waiterId, status: 'RECEIVED', createdAt: Date.now() });
      t.status = 'OCCUPIED';
      return o.id;
    }),
    /** Finds or creates the meal for a seat number. */
    openSeat: (orderId, seatNumber) => RMS.tx((d) => {
      const o = requireOpen(d, orderId);
      const seat = Q.seatsOf(d, o.tableId).find((s) => s.number === seatNumber);
      if (!seat) fail('Table ' + Q.table(d, o.tableId).number + ' has no seat ' + seatNumber + '.');
      const meal = d.meals.find((m) => m.orderId === orderId && m.seatId === seat.id) || insert(d, 'meals', { orderId, seatId: seat.id });
      return meal.id;
    }),
    addItem: (orderId, mealId, itemId, qty) => {
      checkQty(qty);
      return RMS.tx((d) => {
        const o = requireOpen(d, orderId);
        const meal = Q.byId(d, 'meals', mealId);
        if (!meal || meal.orderId !== orderId) fail('That seat does not belong to this order.');
        const item = Q.byId(d, 'items', itemId);
        if (!item || !item.available) fail('That dish is not available.');
        const line = d.mealItems.find((mi) => mi.mealId === mealId && mi.itemId === itemId);
        if (line) {
          checkQty(line.qty + qty);
          line.qty += qty;
        } else {
          insert(d, 'mealItems', { mealId, itemId, qty, unitPrice: item.price });
        }
        sendBackToKitchen(o);
        return { billTakenBack: withdrawUnpaidBill(d, orderId) };
      });
    },
    /** More food goes back to the kitchen and takes back a sent bill; less food re-prices it. */
    updateQty: (orderId, lineId, qty) => {
      checkQty(qty);
      return RMS.tx((d) => {
        const o = requireOpen(d, orderId);
        const line = Q.byId(d, 'mealItems', lineId);
        const meal = line && Q.byId(d, 'meals', line.mealId);
        if (!meal || meal.orderId !== orderId) fail('That item is not on order #' + orderId + '.');
        const more = qty > line.qty;
        line.qty = qty;
        if (more) {
          sendBackToKitchen(o);
          return { billTakenBack: withdrawUnpaidBill(d, orderId) };
        }
        refreshUnpaidBill(d, orderId);
        return { billTakenBack: false };
      });
    },
    removeItem: (orderId, lineId) => RMS.tx((d) => {
      requireOpen(d, orderId);
      const line = Q.byId(d, 'mealItems', lineId);
      const meal = line && Q.byId(d, 'meals', line.mealId);
      if (!meal || meal.orderId !== orderId) fail('That item is not on order #' + orderId + '.');
      d.mealItems = d.mealItems.filter((mi) => mi.id !== lineId);
      if (!d.mealItems.some((mi) => mi.mealId === meal.id)) d.meals = d.meals.filter((m) => m.id !== meal.id);
      refreshUnpaidBill(d, orderId);
    }),
    requestBill: (orderId) => RMS.tx((d) => {
      requireOpen(d, orderId);
      const v = Q.orderView(d, orderId);
      if (v.count === 0) fail('Add at least one item before sending the bill.');
      let b = Q.billOf(d, orderId);
      if (!b) b = insert(d, 'bills', { orderId, amount: v.subtotal, tax: v.tax, tip: 0, paid: false, createdAt: Date.now() });
      else Object.assign(b, { amount: v.subtotal, tax: v.tax });
      return b.id;
    }),
    cancelOrder: (orderId) => RMS.tx((d) => {
      const o = requireOpen(d, orderId);
      if (Q.orderView(d, orderId).count > 0) fail('Only empty orders can be cancelled. Remove the items first.');
      d.bills = d.bills.filter((b) => !(b.orderId === orderId && !b.paid));
      o.status = 'CANCELED';
      freeTableIfIdle(d, o.tableId, orderId);
    }),
    markPreparing: (orderId) => RMS.tx((d) => {
      const o = requireOrder(d, orderId);
      if (o.status !== 'RECEIVED') fail('Order #' + orderId + ' is ' + o.status + '; only RECEIVED orders can be started.');
      o.status = 'PREPARING';
    }),
    markComplete: (orderId) => RMS.tx((d) => {
      const o = requireOrder(d, orderId);
      if (o.status !== 'RECEIVED' && o.status !== 'PREPARING') fail('Order #' + orderId + ' is ' + o.status + '.');
      if (Q.orderView(d, orderId).count === 0) fail('Order #' + orderId + ' has no items yet.');
      o.status = 'COMPLETE';
    }),
    /**
     * Takes a payment: re-prices the bill from the order, adds the tip, records
     * the payment, marks the bill paid and frees the table — all or nothing.
     */
    pay: (billId, tip, method, details) => {
      if (!(tip >= 0)) fail('The tip must be zero or more.');
      return RMS.tx((d) => {
        const b = Q.byId(d, 'bills', billId);
        if (!b) fail('Bill #' + billId + ' no longer exists.');
        if (b.paid) fail('Bill #' + billId + ' is already paid.');
        const o = Q.byId(d, 'orders', b.orderId);
        if (!o || o.status === 'CANCELED') fail('The order for bill #' + billId + ' was cancelled.');
        const v = Q.orderView(d, o.id);
        const total = round2(v.subtotal + v.tax + round2(tip));
        const p = { billId, amount: total, type: method, createdAt: Date.now() };
        if (method === 'CASH') {
          if (!(details.tendered > 0)) fail('Enter the cash amount received.');
          if (details.tendered + 0.005 < total) fail('Cash tendered (' + RMS.fmt.money(details.tendered) + ') is less than the total (' + RMS.fmt.money(total) + ').');
          p.cashTendered = round2(details.tendered);
        } else if (method === 'CREDIT_CARD') {
          if (!details.name) fail('Enter the name on the card.');
          if (!CHECK.lastFour(details.last4)) fail('Enter exactly the last 4 digits of the card.');
          Object.assign(p, { nameOnCard: details.name, cardLastFour: details.last4 });
        } else if (method === 'CHECK') {
          if (!details.bank || !details.number) fail('Enter the bank name and the check number.');
          Object.assign(p, { bankName: details.bank, checkNumber: details.number });
        } else fail('Choose a payment method.');
        Object.assign(b, { amount: v.subtotal, tax: v.tax, tip: round2(tip), paid: true });
        const payment = insert(d, 'payments', p);
        freeTableIfIdle(d, o.tableId, o.id);
        return payment.id;
      });
    },
  };

  // ── Reservations & tables (ReservationService) ──────────────
  function checkGuests(g) {
    if (!Number.isInteger(g) || g < 1 || g > RULES.MAX_GUESTS) fail('Number of guests must be between 1 and ' + RULES.MAX_GUESTS + '.');
  }
  function checkTime(t) {
    if (!t || Number.isNaN(t)) fail('Choose a date and time.');
    if (t < Date.now() - 5 * MIN) fail('That time is in the past. Choose a future time.');
  }
  const inHoldWindow = (t, now = Date.now()) => t >= now - RULES.GRACE_MINUTES * MIN && t <= now + RULES.HOLD_MINUTES * MIN;
  function applyHold(t, time) {
    if (inHoldWindow(time) && t.status === 'FREE') t.status = 'RESERVED';
  }
  function releaseHoldIfUnused(d, tableId, ignoreId) {
    const t = Q.table(d, tableId);
    if (!t || t.status !== 'RESERVED') return;
    const needed = d.reservations.some((r) => r.tableId === tableId && r.id !== ignoreId && r.status === 'CONFIRMED' && inHoldWindow(r.time));
    if (!needed) t.status = 'FREE';
  }
  function requireReservation(d, id) {
    const r = Q.byId(d, 'reservations', id);
    if (!r) fail('Reservation #' + id + ' no longer exists.');
    return r;
  }

  RMS.reservations = {
    /** Tables for `guests` people at `time` (null = a walk-in party right now). */
    findAvailable(branchId, guests, time) {
      checkGuests(guests);
      const now = Date.now();
      const at = time || now;
      const soon = at < now + RULES.SEATING_HOURS * HOUR;
      return Q.tablesOf(db, branchId)
        .filter((t) => t.capacity >= guests && (!soon || t.status === 'FREE') && !Q.hasConflict(db, t.id, at, 0))
        .sort((a, b) => a.capacity - b.capacity || a.number.length - b.number.length || a.number.localeCompare(b.number));
    },
    book(tableId, customerId, receptionistId, time, guests, notes) {
      checkGuests(guests);
      checkTime(time);
      return RMS.tx((d) => {
        const t = Q.table(d, tableId);
        if (!t) fail('This table no longer exists.');
        if (guests > t.capacity) fail('Table ' + t.number + ' seats at most ' + t.capacity + ' guests.');
        if (Q.hasConflict(d, tableId, time, 0)) fail('Table ' + t.number + ' is already booked within ' + RULES.SEATING_HOURS + ' hours of ' + RMS.fmt.dateTime(time) + '.');
        if (time < Date.now() + RULES.SEATING_HOURS * HOUR && t.status === 'OCCUPIED') fail('Table ' + t.number + ' is occupied right now. Pick another table or a later time.');
        if (!customerId) fail('Select a customer (register new ones on the Customers tab).');
        const r = insert(d, 'reservations', {
          tableId, customerId, reservedBy: receptionistId, time, guests, status: 'CONFIRMED',
          notes: (notes || '').trim() || null, checkinTime: null, createdAt: Date.now(),
        });
        applyHold(t, time);
        return r.id;
      });
    },
    seatWalkIn(tableId, guests) {
      checkGuests(guests);
      return RMS.tx((d) => {
        const t = Q.table(d, tableId);
        if (!t) fail('This table no longer exists.');
        if (guests > t.capacity) fail('Table ' + t.number + ' seats at most ' + t.capacity + ' guests.');
        if (t.status !== 'FREE') fail('Table ' + t.number + ' is ' + t.status + ' right now.');
        if (Q.hasConflict(d, tableId, Date.now(), 0)) fail('Table ' + t.number + ' is booked within the next ' + RULES.SEATING_HOURS + ' hours.');
        t.status = 'OCCUPIED';
      });
    },
    update(id, time, guests, notes) {
      checkGuests(guests);
      checkTime(time);
      return RMS.tx((d) => {
        const r = requireReservation(d, id);
        if (r.status !== 'CONFIRMED' && r.status !== 'PENDING') fail('Only confirmed reservations can be changed (this one is ' + r.status + ').');
        const t = Q.table(d, r.tableId);
        if (guests > t.capacity) fail('Table ' + t.number + ' seats at most ' + t.capacity + ' guests.');
        if (Q.hasConflict(d, r.tableId, time, id)) fail('Table ' + t.number + ' is already booked within ' + RULES.SEATING_HOURS + ' hours of ' + RMS.fmt.dateTime(time) + '.');
        Object.assign(r, { time, guests, notes: (notes || '').trim() || null });
        releaseHoldIfUnused(d, t.id, 0);
        applyHold(t, time);
      });
    },
    cancel(id) {
      return RMS.tx((d) => {
        const r = requireReservation(d, id);
        if (r.status === 'CHECKED_IN') fail('The guests are already seated — this reservation can no longer be cancelled.');
        if (r.status === 'CANCELED' || r.status === 'ABANDONED') fail('Reservation #' + id + ' is already closed.');
        r.status = 'CANCELED';
        releaseHoldIfUnused(d, r.tableId, id);
        const v = Q.reservationView(d, r);
        insert(d, 'notifications', {
          reservationId: id, customerId: r.customerId, type: 'SYSTEM', sent: true, createdAt: Date.now(),
          content: 'Cancelled: reservation #' + id + ' for ' + v.customerName + ' (' + r.guests + ' guests, Table ' + v.tableNumber + ') on ' + RMS.fmt.dateTime(r.time) + '.',
        });
      });
    },
    noShow(id) {
      return RMS.tx((d) => {
        const r = requireReservation(d, id);
        if (r.status !== 'CONFIRMED') fail('Only confirmed reservations can be marked as no-show.');
        if (r.time > Date.now()) fail('The reservation time has not come yet.');
        r.status = 'ABANDONED';
        releaseHoldIfUnused(d, r.tableId, id);
      });
    },
    checkIn(id) {
      return RMS.tx((d) => {
        const r = requireReservation(d, id);
        if (r.status !== 'CONFIRMED') fail('Only confirmed reservations can be checked in (this one is ' + r.status + ').');
        if (!sameDay(r.time, Date.now())) fail('This reservation is for ' + RMS.fmt.dateTime(r.time) + ' — only today’s guests can be checked in.');
        const t = Q.table(d, r.tableId);
        if (t.status === 'OCCUPIED') fail('Table ' + t.number + ' is still occupied. Wait until it is paid and free, or rebook on another table.');
        r.status = 'CHECKED_IN';
        r.checkinTime = Date.now();
        t.status = 'OCCUPIED';
        const c = r.customerId && Q.customer(d, r.customerId);
        if (c) c.lastVisited = startOfDay(Date.now());
      });
    },
  };

  /**
   * The background "daemon" (ReservationNotificationService): reminders 30
   * minutes before a booking, plus table holds. Commits only when something changed.
   */
  RMS.tick = function () {
    const now = Date.now();
    const d = db;
    const due = d.reservations.filter((r) => r.status === 'CONFIRMED' && r.time >= now && r.time <= now + RULES.REMINDER_MINUTES * MIN
      && !d.notifications.some((n) => n.reservationId === r.id));
    const toHold = d.reservations.filter((r) => r.status === 'CONFIRMED' && inHoldWindow(r.time, now))
      .map((r) => Q.table(d, r.tableId)).filter((t) => t && t.status === 'FREE');
    const toRelease = d.tables.filter((t) => t.status === 'RESERVED'
      && !d.reservations.some((r) => r.tableId === t.id && r.status === 'CONFIRMED' && inHoldWindow(r.time, now)));
    if (!due.length && !toHold.length && !toRelease.length) return [];
    const created = [];
    RMS.tx((dd) => {
      due.forEach((r) => {
        const v = Q.reservationView(dd, r);
        created.push(insert(dd, 'notifications', {
          reservationId: r.id, customerId: r.customerId, type: 'SYSTEM', sent: true, createdAt: now,
          content: 'Reminder: ' + v.customerName + ' — ' + r.guests + ' guest(s) at Table ' + v.tableNumber + ', ' + RMS.fmt.dateTime(r.time) + ' (reservation #' + r.id + ').',
        }));
      });
      toHold.forEach((t) => (Q.table(dd, t.id).status = 'RESERVED'));
      toRelease.forEach((t) => (Q.table(dd, t.id).status = 'FREE'));
    });
    return created;
  };

  // ── Customers ───────────────────────────────────────────────
  RMS.customers = {
    register(f) {
      const name = (f.fullName || '').trim();
      const phone = (f.phone || '').trim();
      const email = (f.email || '').trim();
      if (!name || !phone) fail('Name and phone are required.');
      if (email && CHECK.email(email)) fail(CHECK.email(email));
      return RMS.tx((d) => {
        if (d.customers.some((c) => c.phone === phone)) fail('A customer with phone ' + phone + ' is already registered.');
        return insert(d, 'customers', { fullName: name, phone, email: email || null, lastVisited: null, createdAt: Date.now() }).id;
      });
    },
  };

  // ── Manager: staff, branches, tables, menu ──────────────────
  const otherActiveManagers = (d, userId) => d.users.filter((u) => u.role === 'MANAGER' && u.active && u.id !== userId).length;

  RMS.admin = {
    approve: (userId) => RMS.tx((d) => {
      const u = Q.user(d, userId);
      if (!u) fail('That account no longer exists.');
      if (u.active) fail(u.username + ' is already active.');
      u.active = true;
    }),
    updateUser: (actorId, userId, f) => RMS.tx((d) => {
      const u = Q.user(d, userId);
      if (!u) fail('That account no longer exists.');
      const self = userId === actorId;
      if (self && !f.active) fail('You cannot deactivate your own account.');
      if (self && f.role !== 'MANAGER') fail('You cannot remove your own manager role.');
      if (!f.branchId && f.role !== 'MANAGER') fail('Staff other than managers must belong to a branch.');
      const removesManager = u.role === 'MANAGER' && u.active && (f.role !== 'MANAGER' || !f.active);
      if (removesManager && otherActiveManagers(d, userId) === 0) fail('This is the last active manager — keep at least one.');
      Object.assign(u, { fullName: (f.fullName || '').trim(), role: f.role, branchId: f.branchId || null, active: !!f.active });
    }),
    async setPassword(userId, password) {
      const problem = CHECK.password(password);
      if (problem) fail(problem);
      const hash = await RMS.password.hash(password);
      return RMS.tx((d) => {
        const u = Q.user(d, userId);
        if (!u) fail('That account no longer exists.');
        u.password = hash;
      });
    },
    deleteUser: (actorId, userId) => RMS.tx((d) => {
      const u = Q.user(d, userId);
      if (!u) fail('That account no longer exists.');
      if (userId === actorId) fail('You cannot delete your own account.');
      if (u.role === 'MANAGER' && u.active && otherActiveManagers(d, userId) === 0) fail('This is the last active manager — keep at least one.');
      d.users = d.users.filter((x) => x.id !== userId);
      d.orders.forEach((o) => { if (o.waiterId === userId) o.waiterId = null; });
    }),
    async createEmployee(f) {
      const username = (f.username || '').trim();
      const email = (f.email || '').trim();
      if (!f.branchId || !username || !f.password || !f.role) fail('Branch, username, password and role are required.');
      const problem = CHECK.username(username) || CHECK.password(f.password) || (email ? CHECK.email(email) : null);
      if (problem) fail(problem);
      if (db.users.some((u) => u.username.toLowerCase() === username.toLowerCase())) fail('The username "' + username + '" is already taken.');
      if (email && db.users.some((u) => (u.email || '').toLowerCase() === email.toLowerCase())) fail('Another account already uses this email.');
      const hash = await RMS.password.hash(f.password);
      return RMS.tx((d) => insert(d, 'users', {
        username, password: hash, fullName: (f.fullName || '').trim(), email: email || null, role: f.role,
        branchId: Number(f.branchId), active: true, createdAt: Date.now(),
      }).id);
    },
    addBranch: (name, location) => {
      if (!name || !name.trim()) fail('Name required.');
      return RMS.tx((d) => insert(d, 'branches', { name: name.trim(), location: (location || '').trim(), active: true }).id);
    },
    setBranchActive: (branchId, active) => RMS.tx((d) => {
      const b = Q.branch(d, branchId);
      if (b.active === active) fail(active ? 'Branch is already active.' : 'Already inactive.');
      b.active = active;
    }),
    deleteBranch: (branchId) => RMS.tx((d) => {
      const b = Q.branch(d, branchId);
      if (d.tables.some((t) => t.branchId === branchId) || d.users.some((u) => u.branchId === branchId)) {
        fail(b.name + ' still has tables or staff (and their history). Deactivate it instead.');
      }
      d.branches = d.branches.filter((x) => x.id !== branchId);
      const menuIds = d.menus.filter((m) => m.branchId === branchId).map((m) => m.id);
      const secIds = d.sections.filter((s) => menuIds.includes(s.menuId)).map((s) => s.id);
      d.items = d.items.filter((i) => !secIds.includes(i.sectionId));
      d.sections = d.sections.filter((s) => !menuIds.includes(s.menuId));
      d.menus = d.menus.filter((m) => m.branchId !== branchId);
    }),
    addTable: (branchId, number, capacity, location) => {
      number = (number || '').trim();
      if (!branchId) fail('Select a branch first.');
      if (!number) fail('Table # and capacity required.');
      if (!Number.isInteger(capacity) || capacity < 1 || capacity > RULES.MAX_TABLE_SEATS) fail('Capacity must be between 1 and ' + RULES.MAX_TABLE_SEATS + '.');
      return RMS.tx((d) => {
        if (d.tables.some((t) => t.branchId === branchId && t.number.toLowerCase() === number.toLowerCase())) {
          fail(Q.branch(d, branchId).name + ' already has a table ' + number + '.');
        }
        const t = insert(d, 'tables', { branchId, number, capacity, location: (location || '').trim(), status: 'FREE' });
        for (let n = 1; n <= capacity; n++) insert(d, 'seats', { tableId: t.id, number: n });
        return t.id;
      });
    },
    deleteTable: (tableId) => RMS.tx((d) => {
      const t = Q.table(d, tableId);
      if (d.orders.some((o) => o.tableId === tableId) || d.reservations.some((r) => r.tableId === tableId)) {
        fail('Table ' + t.number + ' has orders or reservations on record and is kept for the history.');
      }
      d.tables = d.tables.filter((x) => x.id !== tableId);
      d.seats = d.seats.filter((s) => s.tableId !== tableId);
    }),
    addSection: (branchId, title, description) => {
      if (!title || !title.trim()) fail('Title required.');
      return RMS.tx((d) => {
        let menu = Q.menuOf(d, branchId);
        if (!menu) menu = insert(d, 'menus', { branchId, title: 'Main Menu', description: 'Branch menu' });
        return insert(d, 'sections', { menuId: menu.id, title: title.trim(), description: (description || '').trim() }).id;
      });
    },
    renameSection: (sectionId, title, description) => {
      if (!title || !title.trim()) fail('Title required.');
      return RMS.tx((d) => Object.assign(Q.byId(d, 'sections', sectionId), { title: title.trim(), description: (description || '').trim() }));
    },
    deleteSection: (sectionId) => RMS.tx((d) => {
      const s = Q.byId(d, 'sections', sectionId);
      const itemIds = d.items.filter((i) => i.sectionId === sectionId).map((i) => i.id);
      if (d.mealItems.some((mi) => itemIds.includes(mi.itemId))) fail('Dishes in "' + s.title + '" appear on past orders. Mark them unavailable instead.');
      d.items = d.items.filter((i) => i.sectionId !== sectionId);
      d.sections = d.sections.filter((x) => x.id !== sectionId);
    }),
    saveItem: (f) => {
      const title = (f.title || '').trim();
      const price = Number(f.price);
      if (!title || f.price === '' || f.price === null || f.price === undefined) fail('Title and price required.');
      if (!(price > 0) || price > 10000) fail('Price must be between 0.01 and 10000.');
      return RMS.tx((d) => {
        const values = { title, description: (f.description || '').trim(), price: round2(price), available: !!f.available };
        if (f.id) return Object.assign(Q.byId(d, 'items', f.id), values).id;
        if (!f.sectionId) fail('Select a section first.');
        return insert(d, 'items', Object.assign({ sectionId: f.sectionId }, values)).id;
      });
    },
    deleteItem: (itemId) => RMS.tx((d) => {
      const i = Q.byId(d, 'items', itemId);
      if (d.mealItems.some((mi) => mi.itemId === itemId)) fail('"' + i.title + '" appears on past orders. Mark it unavailable instead.');
      d.items = d.items.filter((x) => x.id !== itemId);
    }),
  };

  // ── Reports (ReportDAO) ─────────────────────────────────────
  RMS.reports = {
    branchOfPayment(d, p) {
      const b = Q.byId(d, 'bills', p.billId);
      const o = b && Q.byId(d, 'orders', b.orderId);
      const t = o && Q.table(d, o.tableId);
      return t ? t.branchId : null;
    },
    revenueOn(branchId, day) {
      const d = db;
      return round2(d.payments.filter((p) => sameDay(p.createdAt, day) && RMS.reports.branchOfPayment(d, p) === branchId)
        .reduce((s, p) => s + p.amount, 0));
    },
    revenueByDay(branchId, days) {
      const out = [];
      const today = startOfDay(Date.now());
      for (let i = days - 1; i >= 0; i--) {
        const day = new Date(today);
        day.setDate(day.getDate() - i);
        out.push({ day: day.getTime(), total: RMS.reports.revenueOn(branchId, day.getTime()) });
      }
      return out;
    },
    openOrders: (branchId) => Q.ordersOfBranch(db, branchId).filter((o) => Q.isOpen(db, o)).length,
    unpaidBills: (branchId) => db.bills.filter((b) => !b.paid && Q.table(db, Q.byId(db, 'orders', b.orderId).tableId).branchId === branchId).length,
    bookingsToday: (branchId) => db.reservations.filter((r) => (r.status === 'CONFIRMED' || r.status === 'CHECKED_IN')
      && sameDay(r.time, Date.now()) && Q.table(db, r.tableId).branchId === branchId).length,
    topItems(branchId, days, limit) {
      const since = startOfDay(Date.now()) - (days - 1) * 24 * HOUR;
      const totals = new Map();
      Q.ordersOfBranch(db, branchId).filter((o) => o.status !== 'CANCELED' && o.createdAt >= since).forEach((o) => {
        db.meals.filter((m) => m.orderId === o.id).forEach((m) => {
          db.mealItems.filter((mi) => mi.mealId === m.id).forEach((mi) => {
            const item = Q.byId(db, 'items', mi.itemId);
            const key = item ? item.title : 'Removed dish';
            const t = totals.get(key) || { title: key, qty: 0, revenue: 0 };
            t.qty += mi.qty;
            t.revenue = round2(t.revenue + mi.qty * mi.unitPrice);
            totals.set(key, t);
          });
        });
      });
      return Array.from(totals.values()).sort((a, b) => b.qty - a.qty || b.revenue - a.revenue).slice(0, limit);
    },
  };
})();
