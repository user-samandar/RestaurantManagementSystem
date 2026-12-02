/* RestaurantMS web demo — Chef: the kitchen board (new → cooking → ready). */
(function () {
  'use strict';

  const RMS = window.RMS;
  const { fmt, q } = RMS;
  const { esc, icon, attempt } = RMS.ui;
  const { MIN } = RMS.util;

  function ticket(d, o) {
    const v = q.orderView(d, o.id);
    const age = (Date.now() - o.createdAt) / MIN;
    const late = o.status !== 'COMPLETE' && age > 35 ? ' is-late' : o.status !== 'COMPLETE' && age > 20 ? ' is-slow' : '';
    const seats = v.meals.map((m) =>
      '<li><b>Seat ' + m.seatNumber + '</b><ul>' + m.lines.map((l) => '<li><span class="t-qty">' + l.qty + '×</span>' + esc(l.title) + '</li>').join('') + '</ul></li>').join('');
    const btn = o.status === 'RECEIVED'
      ? '<button class="btn btn-small btn-outline" data-act="start" data-id="' + o.id + '">Start cooking</button>' +
        '<button class="btn btn-small btn-primary" data-act="ready" data-id="' + o.id + '">' + icon('check') + 'Ready</button>'
      : o.status === 'PREPARING'
        ? '<button class="btn btn-small btn-primary" data-act="ready" data-id="' + o.id + '">' + icon('check') + 'Mark ready</button>'
        : '<span class="muted small">Waiting for the waiter</span>';
    return '<article class="ticket paper' + late + '" aria-label="Order ' + o.id + ', table ' + esc(v.table.number) + '">' +
      '<header class="t-head"><b>' + esc(v.table.number) + '</b><span>#' + o.id + '</span></header>' +
      '<p class="t-time">' + fmt.time(o.createdAt) + ' · <span data-since="' + o.createdAt + '">' + fmt.elapsed(o.createdAt) + '</span></p>' +
      (seats ? '<ul class="t-seats">' + seats + '</ul>' : '<p class="t-empty">Waiter is still taking the order…</p>') +
      '<footer class="t-foot">' + btn + '</footer></article>';
  }

  RMS.views.kitchen = {
    label: 'Kitchen', icon: 'chef',
    badge: (ctx) => q.ordersOfBranch(RMS.db(), ctx.branchId).filter((o) => o.status === 'RECEIVED').length,
    render(ctx) {
      const d = RMS.db();
      const orders = q.ordersOfBranch(d, ctx.branchId);
      const col = (title, list, cls, hint) =>
        '<section class="k-col ' + cls + '"><h2>' + title + ' <span class="count">' + list.length + '</span></h2>' +
        (list.length ? list.map((o) => ticket(d, o)).join('') : '<p class="empty">' + hint + '</p>') + '</section>';
      const byAge = (a, b) => a.createdAt - b.createdAt || a.id - b.id;
      const fresh = orders.filter((o) => o.status === 'RECEIVED').sort(byAge);
      const cooking = orders.filter((o) => o.status === 'PREPARING').sort(byAge);
      const ready = orders.filter((o) => q.isReady(d, o)).sort(byAge);
      return (
        '<div class="view-head"><div><h1>Kitchen</h1><p class="muted">Oldest tickets first. Marking food ready puts it in the waiter’s “Ready to serve”.</p></div>' +
        '<p class="legend-text small muted"><span class="dot dot-slow"></span>over 20 min · <span class="dot dot-late"></span>over 35 min</p></div>' +
        '<div class="board">' +
        col('New', fresh, 'k-new', 'No new tickets.') +
        col('Cooking', cooking, 'k-cooking', 'Nothing on the stove.') +
        col('Ready to serve', ready, 'k-ready', 'Nothing waiting at the pass.') +
        '</div>'
      );
    },
    actions: {
      start: (el) => attempt(() => RMS.orders.markPreparing(Number(el.dataset.id)), 'Order #' + el.dataset.id + ' is cooking.'),
      ready: (el) => attempt(() => RMS.orders.markComplete(Number(el.dataset.id)), 'Order #' + el.dataset.id + ' is ready — the waiter has been told.'),
    },
  };
})();
