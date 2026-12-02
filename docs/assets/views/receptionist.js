/* RestaurantMS web demo — Receptionist: find a table, reservations, customers, alerts. */
(function () {
  'use strict';

  const RMS = window.RMS;
  const { fmt, q } = RMS;
  const { esc, icon, chip, attempt, dialog, confirmAction, val, clear, TABLE_LABEL, RES_LABEL } = RMS.ui;
  const { MIN, HOUR, startOfDay, sameDay } = RMS.util;

  const head = (title, sub, extra = '') =>
    '<div class="view-head"><div><h1>' + esc(title) + '</h1><p class="muted">' + esc(sub) + '</p></div>' + extra + '</div>';

  function defaultTime() {
    const now = Date.now();
    const evening = new Date(startOfDay(now));
    evening.setHours(19, 0, 0, 0);
    const soonest = Math.ceil((now + 60 * MIN) / (15 * MIN)) * 15 * MIN;
    return Math.max(evening.getTime(), soonest);
  }

  const parseWhen = (date, time) => {
    if (!date || !time) return NaN;
    const [y, m, d] = date.split('-').map(Number);
    const [hh, mm] = time.split(':').map(Number);
    return new Date(y, m - 1, d, hh, mm, 0, 0).getTime();
  };

  const customerOptions = (d, selected) =>
    '<option value="">Select customer</option>' +
    d.customers.slice().sort((a, b) => a.fullName.localeCompare(b.fullName)).map((c) =>
      '<option value="' + c.id + '"' + (c.id === selected ? ' selected' : '') + '>' + esc(c.fullName) + ' · ' + esc(c.phone) + '</option>').join('');

  // ── Find a table ────────────────────────────────────────────
  RMS.views.find = {
    label: 'Find a table', icon: 'search',
    render(ctx) {
      const d = RMS.db();
      const s = ctx.state;
      if (!s.when) {
        const t = defaultTime();
        s.when = { date: fmt.isoDate(t), time: fmt.hhmm(t) };
        s.guests = 2;
        s.mode = 'later';
      }
      const at = s.mode === 'now' ? null : parseWhen(s.when.date, s.when.time);
      let results = [];
      let problem = '';
      try {
        if (s.mode === 'later' && Number.isNaN(at)) problem = 'Choose a date and time.';
        else results = RMS.reservations.findAvailable(ctx.branchId, s.guests, at);
      } catch (e) {
        problem = e.message;
      }
      const label = s.mode === 'now' ? 'right now' : 'at ' + fmt.dateTime(at);
      const tiles = results.map((t) =>
        '<div class="tile tile-static st-' + t.status.toLowerCase() + '">' +
        '<span class="tile-top"><b class="tile-no">' + esc(t.number) + '</b>' + chip('table', t.status, TABLE_LABEL[t.status] + ' now') + '</span>' +
        RMS.ui.seatDots(t.capacity) +
        '<span class="tile-meta">' + t.capacity + ' seats · ' + esc(t.location || '—') + '</span>' +
        (s.mode === 'now'
          ? '<button class="btn btn-small btn-primary" data-act="walk-in" data-id="' + t.id + '">Seat walk-in</button>'
          : '<button class="btn btn-small btn-primary" data-act="book" data-id="' + t.id + '">Book</button>') +
        '</div>').join('');
      return (
        head('Find a table', 'Tables that fit the party and have no booking within ' + RMS.RULES.SEATING_HOURS + ' hours of the time.') +
        '<section class="panel finder">' +
        '<div class="finder-row">' +
        '<div class="field"><span>Guests</span><div class="stepper"><button type="button" class="icon-btn" data-act="guests" data-d="-1" aria-label="Fewer guests">' + icon('minus') + '</button>' +
        '<output id="find-guests" aria-live="polite">' + s.guests + '</output><button type="button" class="icon-btn" data-act="guests" data-d="1" aria-label="More guests">' + icon('plus') + '</button></div></div>' +
        '<div class="field"><span>When</span><div class="seg" role="radiogroup" aria-label="When">' +
        '<button type="button" role="radio" aria-checked="' + (s.mode === 'now') + '" class="seg-btn' + (s.mode === 'now' ? ' is-on' : '') + '" data-act="mode" data-v="now">Walk-in, now</button>' +
        '<button type="button" role="radio" aria-checked="' + (s.mode === 'later') + '" class="seg-btn' + (s.mode === 'later' ? ' is-on' : '') + '" data-act="mode" data-v="later">Booking</button></div></div>' +
        (s.mode === 'later'
          ? '<label class="field"><span>Date</span><input type="date" id="find-date" data-change="when" value="' + s.when.date + '"></label>' +
            '<label class="field"><span>Time</span><input type="time" id="find-time" data-change="when" step="900" value="' + s.when.time + '"></label>'
          : '') +
        '</div>' +
        '<p class="finder-sum">' + (problem ? '<span class="error-text">' + esc(problem) + '</span>'
          : '<b>' + results.length + '</b> table' + (results.length === 1 ? '' : 's') + ' free for <b>' + s.guests + '</b> ' + label + '.') + '</p>' +
        '</section>' +
        '<section class="panel"><div class="floor">' + (tiles || '<p class="empty">No table fits. Try fewer guests or another time.</p>') + '</div></section>'
      );
    },
    actions: {
      guests(el, ctx) {
        ctx.state.guests = Math.min(RMS.RULES.MAX_GUESTS, Math.max(1, ctx.state.guests + Number(el.dataset.d)));
        RMS.render();
      },
      mode(el, ctx) {
        ctx.state.mode = el.dataset.v;
        RMS.render();
      },
      when(el, ctx) {
        ctx.state.when = { date: val('find-date'), time: val('find-time') };
        RMS.render();
      },
      async 'walk-in'(el, ctx) {
        const t = q.table(RMS.db(), Number(el.dataset.id));
        attempt(() => RMS.reservations.seatWalkIn(t.id, ctx.state.guests),
          'Party of ' + ctx.state.guests + ' seated at ' + t.number + '. The waiter can start the order.');
      },
      async book(el, ctx) {
        const d = RMS.db();
        const t = q.table(d, Number(el.dataset.id));
        const at = parseWhen(ctx.state.when.date, ctx.state.when.time);
        await dialog({
          title: 'Book ' + t.number + ' · ' + fmt.dateTime(at),
          body:
            '<p class="muted">' + ctx.state.guests + ' guests · ' + t.capacity + '-seat table, ' + esc(t.location || '') + '</p>' +
            '<label class="field"><span>Customer</span><select id="bk-customer">' + customerOptions(d, ctx.state.lastCustomer) + '</select></label>' +
            '<p class="small"><a class="link" href="#customers">New guest? Register them on the Customers tab.</a></p>' +
            '<label class="field"><span>Notes <small>(optional)</small></span><input id="bk-notes" placeholder="e.g. birthday, high chair"></label>',
          submitLabel: 'Confirm booking',
          onSubmit: async () => {
            const cid = Number(val('bk-customer')) || null;
            ctx.state.lastCustomer = cid;
            const r = await attempt(() => RMS.reservations.book(t.id, cid, ctx.user.id, at, ctx.state.guests, val('bk-notes')),
              (id) => 'Reservation #' + id + ' confirmed for ' + fmt.dateTime(at) + ' at ' + t.number + '.');
            return r.ok;
          },
        });
      },
    },
  };

  // ── Reservations ────────────────────────────────────────────
  function resRow(r, now) {
    const actions = [];
    if (r.status === 'CONFIRMED') {
      if (sameDay(r.time, now)) actions.push('<button class="btn btn-small btn-primary" data-act="checkin" data-id="' + r.id + '">' + icon('check') + 'Check in</button>');
      actions.push('<button class="btn btn-small btn-ghost" data-act="edit-res" data-id="' + r.id + '">Edit</button>');
      if (r.time <= now) actions.push('<button class="btn btn-small btn-ghost" data-act="noshow" data-id="' + r.id + '">No-show</button>');
      actions.push('<button class="btn btn-small btn-ghost btn-danger-text" data-act="cancel-res" data-id="' + r.id + '">Cancel</button>');
    }
    const soon = r.status === 'CONFIRMED' && r.time - now <= RMS.RULES.HOLD_MINUTES * MIN && r.time - now > -RMS.RULES.GRACE_MINUTES * MIN;
    return '<li class="res' + (soon ? ' is-soon' : '') + '">' +
      '<span class="res-time"><b>' + fmt.time(r.time) + '</b><small>' + (soon ? 'due soon' : fmt.day(r.time)) + '</small></span>' +
      '<span class="res-who"><b>' + esc(r.customerName) + '</b><small>' + esc(r.phone || '') + '</small></span>' +
      '<span class="res-table"><b>' + esc(r.tableNumber) + '</b><small>' + r.guests + ' guest' + (r.guests === 1 ? '' : 's') + '</small></span>' +
      '<span class="res-notes">' + (r.notes ? esc(r.notes) : '<span class="muted">—</span>') + '</span>' +
      '<span class="res-status">' + chip('res', r.status, RES_LABEL[r.status]) + '</span>' +
      '<span class="res-actions">' + actions.join('') + '</span></li>';
  }

  RMS.views.reservations = {
    label: 'Reservations', icon: 'calendar',
    badge: (ctx) => RMS.db().reservations.filter((r) => r.status === 'CONFIRMED' && sameDay(r.time, Date.now())
      && q.table(RMS.db(), r.tableId).branchId === ctx.branchId).length,
    render(ctx) {
      const d = RMS.db();
      const s = ctx.state;
      const now = Date.now();
      const query = (s.query || '').trim().toLowerCase();
      let list = d.reservations.map((r) => q.reservationView(d, r)).filter((r) => r.branchId === ctx.branchId);
      if (query) list = list.filter((r) => r.customerName.toLowerCase().includes(query) || (r.phone || '').replace(/\s/g, '').includes(query.replace(/\s/g, '')));
      else if (!s.history) list = list.filter((r) => r.time >= startOfDay(now) && r.status !== 'CANCELED' && r.status !== 'ABANDONED');
      list.sort((a, b) => (query || s.history ? b.time - a.time : a.time - b.time));
      const groups = {};
      list.forEach((r) => {
        const key = sameDay(r.time, now) ? 'Today' : sameDay(r.time, now + 24 * HOUR) ? 'Tomorrow' : r.time > now ? 'Later' : 'Earlier';
        (groups[key] = groups[key] || []).push(r);
      });
      const order = query || s.history ? ['Earlier', 'Today', 'Tomorrow', 'Later'].reverse() : ['Today', 'Tomorrow', 'Later', 'Earlier'];
      const body = order.filter((k) => groups[k]).map((k) =>
        '<h2 class="group-head">' + k + ' <small>' + groups[k].length + '</small></h2><ul class="res-list">' + groups[k].map((r) => resRow(r, now)).join('') + '</ul>').join('');
      return (
        head('Reservations', 'Check guests in when they arrive. Tables are held for an hour before each booking.',
          '<form class="search" data-form="res-search" role="search"><label class="sr-only" for="res-q">Search reservations</label>' +
          '<input id="res-q" type="search" placeholder="Customer name or phone" value="' + esc(s.query || '') + '">' +
          '<button class="btn btn-small btn-outline" type="submit">' + icon('search') + 'Search</button></form>') +
        '<div class="filters"><button class="pill' + (!s.history && !query ? ' is-on' : '') + '" data-act="res-upcoming">Today & upcoming</button>' +
        '<button class="pill' + (s.history && !query ? ' is-on' : '') + '" data-act="res-history">Everything, newest first</button>' +
        (query ? '<button class="pill is-on" data-act="res-clear">“' + esc(s.query) + '” ' + icon('x') + '</button>' : '') + '</div>' +
        '<section class="panel">' + (body || '<p class="empty">No reservations to show.</p>') + '</section>'
      );
    },
    actions: {
      'res-search'(form, ctx) {
        ctx.state.query = val('res-q');
        RMS.render();
      },
      'res-clear'(el, ctx) {
        ctx.state.query = '';
        clear('res-q');
        RMS.render();
      },
      'res-upcoming'(el, ctx) {
        ctx.state.history = false;
        ctx.state.query = '';
        clear('res-q');
        RMS.render();
      },
      'res-history'(el, ctx) {
        ctx.state.history = true;
        ctx.state.query = '';
        clear('res-q');
        RMS.render();
      },
      checkin(el) {
        const r = q.reservationView(RMS.db(), q.byId(RMS.db(), 'reservations', Number(el.dataset.id)));
        attempt(() => RMS.reservations.checkIn(r.id), r.customerName + ' checked in at ' + r.tableNumber + '.');
      },
      async noshow(el) {
        const r = q.reservationView(RMS.db(), q.byId(RMS.db(), 'reservations', Number(el.dataset.id)));
        if (await confirmAction('Mark as no-show?', r.customerName + ' did not arrive for ' + fmt.time(r.time) + '. The table is released.', 'Mark no-show')) {
          attempt(() => RMS.reservations.noShow(r.id), 'Marked as no-show; ' + r.tableNumber + ' is released.');
        }
      },
      async 'cancel-res'(el) {
        const r = q.reservationView(RMS.db(), q.byId(RMS.db(), 'reservations', Number(el.dataset.id)));
        if (await confirmAction('Cancel this reservation?', r.customerName + ' · ' + fmt.dateTime(r.time) + ' · ' + r.tableNumber + '.', 'Cancel reservation')) {
          attempt(() => RMS.reservations.cancel(r.id), 'Reservation #' + r.id + ' cancelled.');
        }
      },
      async 'edit-res'(el) {
        const r = q.reservationView(RMS.db(), q.byId(RMS.db(), 'reservations', Number(el.dataset.id)));
        await dialog({
          title: 'Edit reservation #' + r.id,
          body: '<p class="muted">' + esc(r.customerName) + ' · table ' + esc(r.tableNumber) + '</p>' +
            '<div class="form-row"><label class="field"><span>Date</span><input type="date" id="er-date" value="' + fmt.isoDate(r.time) + '"></label>' +
            '<label class="field"><span>Time</span><input type="time" id="er-time" step="900" value="' + fmt.hhmm(r.time) + '"></label>' +
            '<label class="field narrow"><span>Guests</span><input type="number" id="er-guests" min="1" max="50" value="' + r.guests + '"></label></div>' +
            '<label class="field"><span>Notes</span><input id="er-notes" value="' + esc(r.notes || '') + '"></label>',
          onSubmit: async () => (await attempt(() => RMS.reservations.update(r.id, parseWhen(val('er-date'), val('er-time')),
            Number(val('er-guests')), val('er-notes')), 'Reservation #' + r.id + ' updated.')).ok,
        });
      },
    },
  };

  // ── Customers ───────────────────────────────────────────────
  RMS.views.customers = {
    label: 'Customers', icon: 'users',
    render(ctx) {
      const d = RMS.db();
      const query = (ctx.state.query || '').trim().toLowerCase();
      const list = d.customers.filter((c) => !query || c.fullName.toLowerCase().includes(query)
        || (c.email || '').toLowerCase().includes(query) || c.phone.replace(/\s/g, '').includes(query.replace(/\s/g, '')))
        .sort((a, b) => a.fullName.localeCompare(b.fullName));
      const rows = list.map((c) => {
        const visits = d.reservations.filter((r) => r.customerId === c.id && r.status === 'CHECKED_IN').length;
        const next = d.reservations.filter((r) => r.customerId === c.id && r.status === 'CONFIRMED' && r.time >= Date.now()).sort((a, b) => a.time - b.time)[0];
        return '<tr><td><b>' + esc(c.fullName) + '</b>' + (c.email ? '<small class="block muted">' + esc(c.email) + '</small>' : '') + '</td>' +
          '<td class="nowrap">' + esc(c.phone) + '</td><td class="num">' + visits + '</td>' +
          '<td>' + (next ? fmt.when(next.time) : '<span class="muted">—</span>') + '</td>' +
          '<td>' + (c.lastVisited ? fmt.day(c.lastVisited) : '<span class="muted">—</span>') + '</td></tr>';
      }).join('');
      return (
        head('Customers', 'Register guests before booking them a table.',
          '<form class="search" data-form="cust-search" role="search"><label class="sr-only" for="cust-q">Search customers</label>' +
          '<input id="cust-q" type="search" placeholder="Name, phone or email" value="' + esc(ctx.state.query || '') + '">' +
          '<button class="btn btn-small btn-outline" type="submit">' + icon('search') + 'Search</button></form>') +
        '<div class="split split-form">' +
        '<section class="panel table-panel"><div class="table-scroll"><table class="data"><thead><tr><th>Name</th><th>Phone</th><th class="num">Visits</th><th>Next booking</th><th>Last visit</th></tr></thead>' +
        '<tbody>' + (rows || '<tr><td colspan="5" class="empty">No customers match.</td></tr>') + '</tbody></table></div></section>' +
        '<form class="panel form-panel" data-form="add-customer" novalidate><h2>Register a customer</h2>' +
        '<label class="field"><span>Full name</span><input id="cu-name" autocomplete="off"></label>' +
        '<label class="field"><span>Phone</span><input id="cu-phone" type="tel" placeholder="+998 90 000 11 22" autocomplete="off"></label>' +
        '<label class="field"><span>Email <small>(optional)</small></span><input id="cu-email" type="email" autocomplete="off"></label>' +
        '<button class="btn btn-primary" type="submit">' + icon('plus') + 'Register</button></form></div>'
      );
    },
    actions: {
      'cust-search'(form, ctx) {
        ctx.state.query = val('cust-q');
        RMS.render();
      },
      'add-customer': () => attempt(() => RMS.customers.register({ fullName: val('cu-name'), phone: val('cu-phone'), email: val('cu-email') }),
        'Customer registered.').then((r) => r.ok && clear('cu-name', 'cu-phone', 'cu-email')),
    },
  };

  // ── Alerts ──────────────────────────────────────────────────
  RMS.views.alerts = {
    label: 'Alerts', icon: 'bell',
    badge: () => RMS.db().notifications.filter((n) => Date.now() - n.createdAt < 60 * MIN).length,
    render(ctx) {
      const d = RMS.db();
      const now = Date.now();
      const today = d.notifications.filter((n) => n.createdAt >= startOfDay(now)).sort((a, b) => b.createdAt - a.createdAt);
      const coming = d.reservations.filter((r) => r.status === 'CONFIRMED' && r.time >= now - RMS.RULES.GRACE_MINUTES * MIN && r.time <= now + 2 * HOUR
        && q.table(d, r.tableId).branchId === ctx.branchId).sort((a, b) => a.time - b.time).map((r) => q.reservationView(d, r));
      return (
        head('Alerts', 'Reminders arrive ' + RMS.RULES.REMINDER_MINUTES + ' minutes before each booking; cancellations are listed too.') +
        '<div class="split">' +
        '<section class="panel"><h2>Today’s alerts</h2>' +
        (today.length ? '<ul class="alerts">' + today.map((n) => '<li class="' + (n.content.startsWith('Cancelled') ? 'is-cancel' : 'is-remind') + '"><time>' +
          fmt.time(n.createdAt) + '</time><span>' + esc(n.content) + '</span></li>').join('') + '</ul>'
          : '<p class="empty">No alerts yet today. The next one appears ' + RMS.RULES.REMINDER_MINUTES + ' minutes before a booking.</p>') +
        '</section>' +
        '<section class="panel"><h2>Arriving in the next 2 hours</h2>' +
        (coming.length ? '<ul class="res-list compact">' + coming.map((r) => resRow(r, now)).join('') + '</ul>' : '<p class="empty">Nobody due in the next two hours.</p>') +
        '</section></div>'
      );
    },
    actions: RMS.views.reservations.actions,
  };
})();
