/* RestaurantMS web demo — Manager: overview, staff, branches, tables, menu. */
(function () {
  'use strict';

  const RMS = window.RMS;
  const { fmt, q } = RMS;
  const { esc, icon, chip, attempt, dialog, confirmAction, val, clear, toast, TABLE_LABEL } = RMS.ui;

  const branchOptions = (d, selected, includeAll) =>
    (includeAll ? '<option value=""' + (!selected ? ' selected' : '') + '>All branches</option>' : '') +
    q.activeBranches(d).map((b) => '<option value="' + b.id + '"' + (b.id === selected ? ' selected' : '') + '>' + esc(b.name) + '</option>').join('');

  /** The branch a manager is looking at (remembered per view). */
  function pickBranch(ctx) {
    const d = RMS.db();
    const active = q.activeBranches(d);
    if (!ctx.state.branchId || !active.some((b) => b.id === ctx.state.branchId)) {
      ctx.state.branchId = (ctx.user.branchId && active.find((b) => b.id === ctx.user.branchId) || active.slice().sort((a, b) => a.id - b.id)[0] || {}).id;
    }
    return ctx.state.branchId;
  }

  const head = (title, sub, extra = '') =>
    '<div class="view-head"><div><h1>' + esc(title) + '</h1><p class="muted">' + esc(sub) + '</p></div>' + extra + '</div>';

  // Pending registrations banner (shared by overview and staff)
  const pendingCount = (d) => d.users.filter((u) => !u.active).length;

  // ── Small floor tile (read-only) ────────────────────────────
  function miniTile(d, t) {
    const open = q.openOrderForTable(d, t.id);
    const v = open && q.orderView(d, open.id);
    const status = open
      ? (v.bill ? 'Bill sent' : RMS.ui.KITCHEN_LABEL[open.status])
      : t.status === 'RESERVED' ? 'Guests due soon' : '';
    return '<div class="mini-tile st-' + t.status.toLowerCase() + '"><b>' + esc(t.number) + '</b><span>' + TABLE_LABEL[t.status] +
      '</span><small>' + esc(status) + '</small></div>';
  }

  // ── Revenue chart (SVG, drawn to scale) ─────────────────────
  function revenueChart(days) {
    const W = 640, H = 250, L = 52, R = 12, T = 26, B = 30;
    const max = Math.max(...days.map((x) => x.total), 1);
    const steps = [10, 20, 25, 50, 100, 200, 250, 500, 1000, 2000, 5000];
    const step = steps.find((s) => max / s <= 4) || 10000;
    const top = Math.ceil(max / step) * step;
    const plotW = W - L - R, plotH = H - T - B;
    const y = (v) => T + plotH - (v / top) * plotH;
    const slot = plotW / days.length;
    const bw = Math.min(46, slot * 0.58);
    let grid = '';
    for (let v = 0; v <= top + 0.001; v += step) {
      grid += '<line class="ch-grid" x1="' + L + '" x2="' + (W - R) + '" y1="' + y(v).toFixed(1) + '" y2="' + y(v).toFixed(1) + '"/>' +
        '<text class="ch-axis" x="' + (L - 8) + '" y="' + (y(v) + 4).toFixed(1) + '" text-anchor="end">$' + v + '</text>';
    }
    const today = RMS.util.startOfDay(Date.now());
    const bars = days.map((dd, i) => {
      const cx = L + slot * i + slot / 2;
      const h = Math.max(dd.total > 0 ? 2 : 0, (dd.total / top) * plotH);
      const isToday = dd.day === today;
      const label = isToday ? 'Today' : fmt.day(dd.day).replace(/ [A-Z][a-z]{2}$/, '');
      return '<g><title>' + fmt.day(dd.day) + ': ' + fmt.money(dd.total) + '</title>' +
        '<rect class="ch-bar' + (isToday ? ' is-today' : '') + '" x="' + (cx - bw / 2).toFixed(1) + '" y="' + (T + plotH - h).toFixed(1) +
        '" width="' + bw.toFixed(1) + '" height="' + h.toFixed(1) + '" rx="4"/>' +
        '<text class="ch-value" x="' + cx.toFixed(1) + '" y="' + (T + plotH - h - 7).toFixed(1) + '" text-anchor="middle">' +
        (dd.total ? '$' + Math.round(dd.total) : '') + '</text>' +
        '<text class="ch-axis' + (isToday ? ' is-today' : '') + '" x="' + cx.toFixed(1) + '" y="' + (H - 9) + '" text-anchor="middle">' + label + '</text></g>';
    }).join('');
    const week = days.reduce((s, x) => s + x.total, 0);
    return '<svg class="chart" viewBox="0 0 ' + W + ' ' + H + '" role="img" aria-label="Revenue for the last 7 days, ' +
      fmt.money(week) + ' in total">' + grid + bars + '</svg>' +
      '<p class="chart-foot muted small">' + fmt.money(week) + ' collected this week · amounts include tax and tips</p>';
  }

  // ── Overview ────────────────────────────────────────────────
  RMS.views.overview = {
    label: 'Overview', icon: 'manager',
    badge: () => 0,
    render(ctx) {
      const d = RMS.db();
      const bid = pickBranch(ctx);
      if (!bid) return head('Overview', 'No active branches yet — add one under Branches.');
      const R = RMS.reports;
      const tables = q.tablesOf(d, bid);
      const occupied = tables.filter((t) => t.status === 'OCCUPIED').length;
      const pending = pendingCount(d);
      const top = R.topItems(bid, 30, 6);
      const maxQty = top.length ? top[0].qty : 1;
      const kpi = (label, value, note, cls = '') =>
        '<div class="kpi ' + cls + '"><span class="kpi-label">' + label + '</span><b class="kpi-value">' + value + '</b>' +
        (note ? '<span class="kpi-note">' + note + '</span>' : '') + '</div>';
      return (
        head('Overview', d.restaurant + ' · ' + fmt.day(Date.now()),
          '<label class="field inline"><span>Branch</span><select id="ov-branch" data-change="branch">' + branchOptions(d, bid) + '</select></label>') +
        (pending ? '<a class="banner" href="#staff">' + icon('users') + '<span><b>' + pending + ' new account' + (pending > 1 ? 's' : '') +
          ' waiting for approval.</b> Review them under Staff.</span></a>' : '') +
        '<div class="kpis">' +
        kpi('Revenue today', fmt.money(R.revenueOn(bid, Date.now())), 'paid bills incl. tax & tips', 'kpi-lead') +
        kpi('Open orders', R.openOrders(bid), 'not paid yet') +
        kpi('Bills waiting', R.unpaidBills(bid), 'at the cashier') +
        kpi('Bookings today', R.bookingsToday(bid), 'confirmed or seated') +
        kpi('Tables occupied', occupied + '<small> / ' + tables.length + '</small>',
          '<span class="meter"><i style="width:' + (tables.length ? Math.round((occupied / tables.length) * 100) : 0) + '%"></i></span>') +
        '</div>' +
        '<div class="split split-wide">' +
        '<section class="panel"><h2>Revenue, last 7 days</h2>' + revenueChart(R.revenueByDay(bid, 7)) + '</section>' +
        '<section class="panel"><h2>Best sellers · 30 days</h2>' +
        (top.length ? '<ol class="rank">' + top.map((t) =>
          '<li><span class="rank-name">' + esc(t.title) + '</span><span class="rank-num">' + t.qty + ' sold</span>' +
          '<span class="rank-bar"><i style="width:' + Math.round((t.qty / maxQty) * 100) + '%"></i></span>' +
          '<span class="rank-rev">' + fmt.money(t.revenue) + '</span></li>').join('') + '</ol>'
          : '<p class="empty">No orders in the last 30 days.</p>') +
        '</section></div>' +
        '<section class="panel"><h2>Floor right now</h2>' +
        (tables.length ? '<div class="mini-floor">' + tables.map((t) => miniTile(d, t)).join('') + '</div>' : '<p class="empty">This branch has no tables yet.</p>') +
        '</section>'
      );
    },
    actions: {
      branch(el, ctx) {
        ctx.state.branchId = Number(el.value);
        RMS.render();
      },
    },
  };

  // ── Staff ───────────────────────────────────────────────────
  const ROLES = ['MANAGER', 'RECEPTIONIST', 'WAITER', 'CHEF', 'CASHIER'];

  RMS.views.staff = {
    label: 'Staff', icon: 'users',
    badge: () => pendingCount(RMS.db()),
    render(ctx) {
      const d = RMS.db();
      const filter = ctx.state.filter || 'all';
      let users = d.users.slice();
      if (filter === 'pending') users = users.filter((u) => !u.active);
      else if (filter !== 'all') users = users.filter((u) => u.branchId === Number(filter));
      users.sort((a, b) => (a.active - b.active) || ROLES.indexOf(a.role) - ROLES.indexOf(b.role) || a.username.localeCompare(b.username));
      const pending = pendingCount(d);
      const rows = users.map((u) => {
        const b = u.branchId ? q.branch(d, u.branchId) : null;
        const self = u.id === ctx.user.id;
        return '<tr class="' + (u.active ? '' : 'row-pending') + '">' +
          '<td><div class="who"><span class="role-dot role-' + u.role.toLowerCase() + '">' + icon(u.role.toLowerCase()) + '</span>' +
          '<span><b>' + esc(u.fullName || u.username) + (self ? ' <small class="muted">(you)</small>' : '') + '</b><small>' + esc(u.username) +
          (u.email ? ' · ' + esc(u.email) : '') + '</small></span></div></td>' +
          '<td>' + fmt.role(u.role) + '</td><td>' + (b ? esc(b.name) : 'All branches') + '</td>' +
          '<td>' + (u.active ? chip('user', 'active', 'Active') : chip('user', 'pending', 'Waiting for approval')) + '</td>' +
          '<td class="row-actions">' +
          (u.active ? '' : '<button class="btn btn-small btn-primary" data-act="approve" data-id="' + u.id + '">' + icon('check') + 'Approve</button>') +
          '<button class="btn btn-small btn-ghost" data-act="edit-user" data-id="' + u.id + '">Edit</button>' +
          '<button class="btn btn-small btn-ghost" data-act="password" data-id="' + u.id + '">Password</button>' +
          (self ? '' : '<button class="btn btn-small btn-ghost btn-danger-text" data-act="delete-user" data-id="' + u.id + '">Delete</button>') +
          '</td></tr>';
      }).join('');
      const filters = '<div class="filters" role="group" aria-label="Filter staff">' +
        '<button class="pill' + (filter === 'all' ? ' is-on' : '') + '" data-act="filter" data-v="all">Everyone</button>' +
        '<button class="pill' + (filter === 'pending' ? ' is-on' : '') + '" data-act="filter" data-v="pending">Waiting for approval' + (pending ? ' · ' + pending : '') + '</button>' +
        q.activeBranches(d).map((b) => '<button class="pill' + (filter === String(b.id) ? ' is-on' : '') + '" data-act="filter" data-v="' + b.id + '">' + esc(b.name) + '</button>').join('') +
        '</div>';
      return (
        head('Staff', 'Approve new accounts, change roles and branches, reset passwords.') +
        filters +
        '<div class="split split-form">' +
        '<section class="panel table-panel"><div class="table-scroll"><table class="data"><thead><tr><th>Person</th><th>Role</th><th>Branch</th><th>Status</th><th><span class="sr-only">Actions</span></th></tr></thead>' +
        '<tbody>' + (rows || '<tr><td colspan="5" class="empty">Nobody here.</td></tr>') + '</tbody></table></div></section>' +
        '<form class="panel form-panel" data-form="create-user" novalidate><h2>Add employee</h2>' +
        '<p class="muted small">Accounts created here are active immediately.</p>' +
        '<label class="field"><span>Branch</span><select id="emp-branch">' + branchOptions(d, ctx.state.empBranch || null) + '</select></label>' +
        '<label class="field"><span>Role</span><select id="emp-role">' + ROLES.slice(1).concat('MANAGER').map((r) => '<option value="' + r + '">' + fmt.role(r) + '</option>').join('') + '</select></label>' +
        '<label class="field"><span>Full name</span><input id="emp-name" autocomplete="off"></label>' +
        '<label class="field"><span>Username</span><input id="emp-user" autocomplete="off"></label>' +
        '<label class="field"><span>Email <small>(optional)</small></span><input id="emp-email" type="email" autocomplete="off"></label>' +
        '<label class="field"><span>Password</span><input id="emp-pass" type="password" autocomplete="new-password" placeholder="8+ characters, a letter and a digit"></label>' +
        '<button class="btn btn-primary" type="submit">' + icon('plus') + 'Create account</button></form>' +
        '</div>'
      );
    },
    actions: {
      filter(el, ctx) {
        ctx.state.filter = el.dataset.v;
        RMS.render();
      },
      approve(el) {
        const u = q.user(RMS.db(), Number(el.dataset.id));
        attempt(() => RMS.admin.approve(u.id), 'Approved ' + u.username + ' — they can sign in now.');
      },
      async 'edit-user'(el, ctx) {
        const d = RMS.db();
        const u = q.user(d, Number(el.dataset.id));
        await dialog({
          title: 'Edit ' + (u.fullName || u.username),
          body:
            '<label class="field"><span>Full name</span><input id="eu-name" value="' + esc(u.fullName || '') + '"></label>' +
            '<label class="field"><span>Role</span><select id="eu-role">' + ROLES.map((r) => '<option value="' + r + '"' + (r === u.role ? ' selected' : '') + '>' + fmt.role(r) + '</option>').join('') + '</select></label>' +
            '<label class="field"><span>Branch</span><select id="eu-branch">' + branchOptions(d, u.branchId, true) + '</select></label>' +
            '<label class="check"><input type="checkbox" id="eu-active"' + (u.active ? ' checked' : '') + '><span>Active (can sign in)</span></label>',
          onSubmit: async () => (await attempt(() => RMS.admin.updateUser(ctx.user.id, u.id, {
            fullName: val('eu-name'), role: val('eu-role'), branchId: Number(val('eu-branch')) || null,
            active: document.getElementById('eu-active').checked,
          }), 'Saved ' + u.username + '.')).ok,
        });
      },
      async password(el) {
        const u = q.user(RMS.db(), Number(el.dataset.id));
        await dialog({
          title: 'New password for ' + u.username,
          body: '<label class="field"><span>New password</span><input id="pw-new" type="password" autocomplete="new-password" placeholder="8+ characters, a letter and a digit"></label>',
          submitLabel: 'Set password',
          onSubmit: async () => (await attempt(() => RMS.admin.setPassword(u.id, val('pw-new')), 'Password updated for ' + u.username + '.')).ok,
        });
      },
      async 'delete-user'(el, ctx) {
        const u = q.user(RMS.db(), Number(el.dataset.id));
        if (await confirmAction('Delete ' + u.username + '?', 'This cannot be undone. Unticking “Active” keeps their history instead.', 'Delete')) {
          attempt(() => RMS.admin.deleteUser(ctx.user.id, u.id), 'Deleted ' + u.username + '.');
        }
      },
      async 'create-user'(form, ctx) {
        ctx.state.empBranch = Number(val('emp-branch'));
        const r = await attempt(() => RMS.admin.createEmployee({
          branchId: val('emp-branch'), role: val('emp-role'), fullName: val('emp-name'),
          username: val('emp-user'), email: val('emp-email'), password: val('emp-pass'),
        }), 'Account created.');
        if (r.ok) clear('emp-name', 'emp-user', 'emp-email', 'emp-pass');
      },
    },
  };

  // ── Branches ────────────────────────────────────────────────
  RMS.views.branches = {
    label: 'Branches', icon: 'store',
    render() {
      const d = RMS.db();
      const rows = d.branches.slice().sort((a, b) => a.id - b.id).map((b) => {
        const tables = d.tables.filter((t) => t.branchId === b.id).length;
        const staff = d.users.filter((u) => u.branchId === b.id).length;
        return '<tr><td><b>' + esc(b.name) + '</b><small class="block muted">' + esc(b.location || '—') + '</small></td>' +
          '<td class="num">' + tables + '</td><td class="num">' + staff + '</td>' +
          '<td>' + (b.active ? chip('user', 'active', 'Active') : chip('user', 'off', 'Inactive')) + '</td>' +
          '<td class="row-actions">' +
          (b.active ? '<button class="btn btn-small btn-ghost" data-act="deactivate" data-id="' + b.id + '">Deactivate</button>'
            : '<button class="btn btn-small btn-ghost" data-act="reactivate" data-id="' + b.id + '">Reactivate</button>') +
          '<button class="btn btn-small btn-ghost btn-danger-text" data-act="delete-branch" data-id="' + b.id + '">Delete</button></td></tr>';
      }).join('');
      return (
        head('Branches', 'Every branch has its own menu, tables and staff.') +
        '<div class="split split-form">' +
        '<section class="panel table-panel"><div class="table-scroll"><table class="data"><thead><tr><th>Branch</th><th class="num">Tables</th><th class="num">Staff</th><th>Status</th><th><span class="sr-only">Actions</span></th></tr></thead>' +
        '<tbody>' + rows + '</tbody></table></div></section>' +
        '<form class="panel form-panel" data-form="add-branch" novalidate><h2>Add branch</h2>' +
        '<label class="field"><span>Name</span><input id="br-name" placeholder="e.g. Riverside"></label>' +
        '<label class="field"><span>Address</span><input id="br-loc" placeholder="Street, city"></label>' +
        '<button class="btn btn-primary" type="submit">' + icon('plus') + 'Add branch</button></form></div>'
      );
    },
    actions: {
      'add-branch': () => attempt(() => RMS.admin.addBranch(val('br-name'), val('br-loc')), 'Branch created.').then((r) => r.ok && clear('br-name', 'br-loc')),
      deactivate: (el) => attempt(() => RMS.admin.setBranchActive(Number(el.dataset.id), false), 'Branch deactivated.'),
      reactivate: (el) => attempt(() => RMS.admin.setBranchActive(Number(el.dataset.id), true), 'Branch reactivated.'),
      async 'delete-branch'(el) {
        const b = q.branch(RMS.db(), Number(el.dataset.id));
        if (await confirmAction('Delete ' + b.name + '?', 'Only empty branches (no tables, no staff) can be deleted. This cannot be undone.', 'Delete')) {
          attempt(() => RMS.admin.deleteBranch(b.id), 'Deleted ' + b.name + '.');
        }
      },
    },
  };

  // ── Tables ──────────────────────────────────────────────────
  RMS.views.tables = {
    label: 'Tables', icon: 'grid',
    render(ctx) {
      const d = RMS.db();
      const bid = pickBranch(ctx);
      const tables = bid ? q.tablesOf(d, bid) : [];
      const tiles = tables.map((t) =>
        '<div class="tile tile-static st-' + t.status.toLowerCase() + '">' +
        '<span class="tile-top"><b class="tile-no">' + esc(t.number) + '</b>' + chip('table', t.status, TABLE_LABEL[t.status]) + '</span>' +
        seatDots(t.capacity) +
        '<span class="tile-meta">' + t.capacity + ' seats · ' + esc(t.location || '—') + '</span>' +
        '<button class="btn btn-small btn-ghost btn-danger-text" data-act="delete-table" data-id="' + t.id + '">Delete</button></div>').join('');
      return (
        head('Tables', 'Seats are created automatically from the capacity.',
          '<label class="field inline"><span>Branch</span><select id="tb-branch" data-change="branch">' + branchOptions(d, bid) + '</select></label>') +
        '<div class="split split-form">' +
        '<section class="panel"><div class="floor">' + (tiles || '<p class="empty">No tables yet — add the first one.</p>') + '</div></section>' +
        '<form class="panel form-panel" data-form="add-table" novalidate><h2>Add table</h2>' +
        '<label class="field"><span>Table number</span><input id="tb-no" placeholder="e.g. T-09"></label>' +
        '<label class="field"><span>Seats</span><input id="tb-cap" type="number" min="1" max="' + RMS.RULES.MAX_TABLE_SEATS + '" placeholder="1–' + RMS.RULES.MAX_TABLE_SEATS + '"></label>' +
        '<label class="field"><span>Location</span><input id="tb-loc" placeholder="e.g. Terrace"></label>' +
        '<button class="btn btn-primary" type="submit">' + icon('plus') + 'Add table</button></form></div>'
      );
    },
    actions: {
      branch(el, ctx) {
        ctx.state.branchId = Number(el.value);
        RMS.render();
      },
      'add-table': (form, ctx) => attempt(() => RMS.admin.addTable(ctx.state.branchId, val('tb-no'), Number(val('tb-cap')), val('tb-loc')),
        'Table added.').then((r) => r.ok && clear('tb-no', 'tb-cap', 'tb-loc')),
      async 'delete-table'(el) {
        const t = q.table(RMS.db(), Number(el.dataset.id));
        if (await confirmAction('Delete table ' + t.number + '?', 'Tables with orders or bookings on record are kept for the history.', 'Delete')) {
          attempt(() => RMS.admin.deleteTable(t.id), 'Deleted table ' + t.number + '.');
        }
      },
    },
  };

  function seatDots(n) {
    return '<span class="seats" aria-hidden="true">' + Array.from({ length: n }, () => '<i></i>').join('') + '</span>';
  }
  RMS.ui.seatDots = seatDots;

  // ── Menu ────────────────────────────────────────────────────
  RMS.views.menu = {
    label: 'Menu', icon: 'menu',
    render(ctx) {
      const d = RMS.db();
      const bid = pickBranch(ctx);
      const menu = bid ? q.menuOf(d, bid) : null;
      const sections = menu ? q.sectionsOf(d, menu.id) : [];
      if (!sections.some((s) => s.id === ctx.state.sectionId)) ctx.state.sectionId = sections.length ? sections[0].id : null;
      const sec = sections.find((s) => s.id === ctx.state.sectionId);
      const items = sec ? q.itemsOf(d, sec.id) : [];
      const secList = sections.map((s) =>
        '<li><button class="sec' + (s.id === ctx.state.sectionId ? ' is-on' : '') + '" data-act="pick-section" data-id="' + s.id + '">' +
        '<b>' + esc(s.title) + '</b><small>' + d.items.filter((i) => i.sectionId === s.id).length + ' dishes</small></button></li>').join('');
      const itemRows = items.map((i) =>
        '<tr class="' + (i.available ? '' : 'row-off') + '"><td><b>' + esc(i.title) + '</b><small class="block muted">' + esc(i.description || '') + '</small></td>' +
        '<td class="num">' + fmt.money(i.price) + '</td>' +
        '<td><label class="switch"><input type="checkbox" id="avail-' + i.id + '" data-change="toggle-item" data-id="' + i.id + '"' + (i.available ? ' checked' : '') +
        '><span>' + (i.available ? 'On the menu' : 'Unavailable') + '</span></label></td>' +
        '<td class="row-actions"><button class="btn btn-small btn-ghost" data-act="edit-item" data-id="' + i.id + '">Edit</button>' +
        '<button class="btn btn-small btn-ghost btn-danger-text" data-act="delete-item" data-id="' + i.id + '">Delete</button></td></tr>').join('');
      return (
        head('Menu', 'Sections and dishes for each branch. Price changes apply to new orders only.',
          '<label class="field inline"><span>Branch</span><select id="mn-branch" data-change="branch">' + branchOptions(d, bid) + '</select></label>') +
        '<div class="menu-grid">' +
        '<section class="panel"><h2>Sections</h2><ul class="sec-list">' + (secList || '<li class="empty">No sections yet.</li>') + '</ul>' +
        '<form class="inline-form" data-form="add-section" novalidate><label class="field"><span>New section</span><input id="sec-title" placeholder="e.g. Breakfast"></label>' +
        '<button class="btn btn-small btn-outline" type="submit">' + icon('plus') + 'Add</button></form>' +
        (sec ? '<div class="sec-tools"><button class="btn btn-small btn-ghost" data-act="rename-section">Rename</button>' +
          '<button class="btn btn-small btn-ghost btn-danger-text" data-act="delete-section">Delete section</button></div>' : '') +
        '</section>' +
        '<section class="panel table-panel"><h2>' + (sec ? esc(sec.title) : 'Dishes') + '</h2>' +
        (sec ? '<div class="table-scroll"><table class="data"><thead><tr><th>Dish</th><th class="num">Price</th><th>Availability</th><th><span class="sr-only">Actions</span></th></tr></thead><tbody>' +
          (itemRows || '<tr><td colspan="4" class="empty">No dishes in this section yet.</td></tr>') + '</tbody></table></div>' +
          '<form class="item-form" data-form="add-item" novalidate><h3>Add a dish to ' + esc(sec.title) + '</h3>' +
          '<div class="form-row"><label class="field"><span>Name</span><input id="it-title"></label>' +
          '<label class="field grow"><span>Description</span><input id="it-desc"></label>' +
          '<label class="field narrow"><span>Price ($)</span><input id="it-price" type="number" step="0.01" min="0.01"></label>' +
          '<button class="btn btn-primary" type="submit">' + icon('plus') + 'Add dish</button></div></form>'
          : '<p class="empty">Add a section first.</p>') +
        '</section></div>'
      );
    },
    actions: {
      branch(el, ctx) {
        ctx.state.branchId = Number(el.value);
        ctx.state.sectionId = null;
        RMS.render();
      },
      'pick-section'(el, ctx) {
        ctx.state.sectionId = Number(el.dataset.id);
        RMS.render();
      },
      'add-section': (form, ctx) => attempt(() => RMS.admin.addSection(ctx.state.branchId, val('sec-title'), ''), 'Section added.').then((r) => {
        if (r.ok) {
          ctx.state.sectionId = r.result;
          clear('sec-title');
          RMS.render();
        }
      }),
      async 'rename-section'(el, ctx) {
        const s = q.byId(RMS.db(), 'sections', ctx.state.sectionId);
        await dialog({
          title: 'Rename section',
          body: '<label class="field"><span>Title</span><input id="rs-title" value="' + esc(s.title) + '"></label>' +
            '<label class="field"><span>Description</span><input id="rs-desc" value="' + esc(s.description || '') + '"></label>',
          onSubmit: async () => (await attempt(() => RMS.admin.renameSection(s.id, val('rs-title'), val('rs-desc')), 'Section saved.')).ok,
        });
      },
      async 'delete-section'(el, ctx) {
        const s = q.byId(RMS.db(), 'sections', ctx.state.sectionId);
        if (await confirmAction('Delete “' + s.title + '”?', 'The section and all its dishes will be removed. Sections with dishes on past orders are kept.', 'Delete')) {
          attempt(() => RMS.admin.deleteSection(s.id), 'Section deleted.');
        }
      },
      'add-item': (form, ctx) => attempt(() => RMS.admin.saveItem({
        sectionId: ctx.state.sectionId, title: val('it-title'), description: val('it-desc'), price: val('it-price'), available: true,
      }), 'Dish added.').then((r) => r.ok && clear('it-title', 'it-desc', 'it-price')),
      'toggle-item'(el) {
        const i = q.byId(RMS.db(), 'items', Number(el.dataset.id));
        attempt(() => RMS.admin.saveItem(Object.assign({}, i, { available: el.checked })),
          i.title + (el.checked ? ' is back on the menu.' : ' is marked unavailable.'));
      },
      async 'edit-item'(el) {
        const i = q.byId(RMS.db(), 'items', Number(el.dataset.id));
        await dialog({
          title: 'Edit ' + i.title,
          body: '<label class="field"><span>Name</span><input id="ei-title" value="' + esc(i.title) + '"></label>' +
            '<label class="field"><span>Description</span><input id="ei-desc" value="' + esc(i.description || '') + '"></label>' +
            '<label class="field"><span>Price ($)</span><input id="ei-price" type="number" step="0.01" min="0.01" value="' + i.price.toFixed(2) + '"></label>' +
            '<p class="muted small">Orders already placed keep the price they were ordered at.</p>',
          onSubmit: async () => (await attempt(() => RMS.admin.saveItem({
            id: i.id, title: val('ei-title'), description: val('ei-desc'), price: val('ei-price'), available: i.available,
          }), 'Dish saved.')).ok,
        });
      },
      async 'delete-item'(el) {
        const i = q.byId(RMS.db(), 'items', Number(el.dataset.id));
        if (await confirmAction('Delete ' + i.title + '?', 'Dishes that appear on past orders are kept — switch them to unavailable instead.', 'Delete')) {
          attempt(() => RMS.admin.deleteItem(i.id), 'Dish deleted.');
        }
      },
    },
  };

  void toast;
})();
