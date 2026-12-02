/* RestaurantMS web demo — Waiter: floor plan, per-seat ordering, sending the bill. */
(function () {
  'use strict';

  const RMS = window.RMS;
  const { fmt, q } = RMS;
  const { esc, icon, chip, attempt, confirmAction, TABLE_LABEL, KITCHEN_LABEL } = RMS.ui;

  const BILL_BACK = ' The bill came back from the cashier — send it again when the guests are done.';

  const head = (title, sub, extra = '') =>
    '<div class="view-head"><div><h1>' + esc(title) + '</h1><p class="muted">' + esc(sub) + '</p></div>' + extra + '</div>';

  function tableTile(d, t, selected) {
    const open = q.openOrderForTable(d, t.id);
    const v = open && q.orderView(d, open.id);
    let badge = '';
    if (open) {
      const kitchen = v.bill ? 'Bill sent' : KITCHEN_LABEL[open.status];
      const cls = v.bill ? 'bill' : open.status.toLowerCase();
      badge = '<span class="tile-order k-' + cls + '">' + esc(kitchen) + ' · ' + v.count + ' item' + (v.count === 1 ? '' : 's') + '</span>';
    } else if (t.status === 'RESERVED') {
      const r = d.reservations.find((x) => x.tableId === t.id && x.status === 'CONFIRMED' && Math.abs(x.time - Date.now()) < 2 * RMS.util.HOUR);
      badge = '<span class="tile-order">' + (r ? 'Booked ' + fmt.time(r.time) : 'Held') + '</span>';
    }
    return '<button type="button" class="tile st-' + t.status.toLowerCase() + (selected ? ' is-selected' : '') + '" data-act="pick-table" data-id="' + t.id +
      '" aria-pressed="' + !!selected + '">' +
      '<span class="tile-top"><b class="tile-no">' + esc(t.number) + '</b>' + chip('table', t.status, TABLE_LABEL[t.status]) + '</span>' +
      RMS.ui.seatDots(t.capacity) +
      '<span class="tile-meta">' + t.capacity + ' seats · ' + esc(t.location || '—') + '</span>' + badge + '</button>';
  }

  function orderPanel(d, ctx, t) {
    const s = ctx.state;
    const open = q.openOrderForTable(d, t.id);
    if (!open) {
      const held = t.status === 'RESERVED';
      return '<section class="panel order-panel" id="order-panel"><h2>Table ' + esc(t.number) + '</h2>' +
        '<p class="muted">' + t.capacity + ' seats · ' + esc(t.location || '') + ' · ' + TABLE_LABEL[t.status] + '</p>' +
        (held ? '<p class="note">' + icon('calendar') + 'This table is held for a reservation. The receptionist checks the guests in first.</p>'
          : '<p>No order yet. Open one when the guests are seated.</p>') +
        '<button class="btn btn-primary" data-act="open-order" data-id="' + t.id + '"' + (held ? ' disabled' : '') + '>' + icon('plus') + 'Open order</button></section>';
    }
    const v = q.orderView(d, open.id);
    const seats = q.seatsOf(d, t.id);
    if (!s.seat || s.seat > t.capacity) s.seat = 1;
    const perSeat = {};
    v.meals.forEach((m) => (perSeat[m.seatNumber] = m.lines.reduce((x, l) => x + l.qty, 0)));
    const branchMenu = q.menuOf(d, t.branchId);
    const sections = branchMenu ? q.sectionsOf(d, branchMenu.id) : [];
    if (!sections.some((x) => x.id === s.sectionId)) s.sectionId = sections.length ? sections[0].id : null;
    const dishes = s.sectionId ? q.itemsOf(d, s.sectionId).filter((i) => i.available) : [];

    const seatBtns = seats.map((seat) =>
      '<button type="button" class="seat-btn' + (seat.number === s.seat ? ' is-on' : '') + '" data-act="seat" data-n="' + seat.number + '" aria-pressed="' + (seat.number === s.seat) + '">' +
      'Seat ' + seat.number + (perSeat[seat.number] ? '<small>' + perSeat[seat.number] + '</small>' : '') + '</button>').join('');
    const secTabs = sections.map((x) =>
      '<button type="button" class="pill' + (x.id === s.sectionId ? ' is-on' : '') + '" data-act="section" data-id="' + x.id + '">' + esc(x.title) + '</button>').join('');
    const dishRows = dishes.map((i) =>
      '<li><button type="button" class="dish" data-act="add-dish" data-id="' + i.id + '"><span><b>' + esc(i.title) + '</b><small>' + esc(i.description || '') +
      '</small></span><span class="dish-price">' + fmt.money(i.price) + '</span><span class="dish-add" aria-hidden="true">' + icon('plus') + '</span>' +
      '<span class="sr-only">Add to seat ' + s.seat + '</span></button></li>').join('');
    const lines = v.meals.map((m) =>
      '<li class="seat-group"><h4>Seat ' + m.seatNumber + ' <small>' + fmt.money(m.subtotal) + '</small></h4><ul>' +
      m.lines.map((l) =>
        '<li class="line"><span class="line-name">' + esc(l.title) + '</span>' +
        '<span class="qty"><button type="button" class="icon-btn" data-act="qty" data-id="' + l.id + '" data-q="' + (l.qty - 1) + '" aria-label="One less ' + esc(l.title) + '"' + (l.qty <= 1 ? ' disabled' : '') + '>' + icon('minus') + '</button>' +
        '<b>' + l.qty + '</b><button type="button" class="icon-btn" data-act="qty" data-id="' + l.id + '" data-q="' + (l.qty + 1) + '" aria-label="One more ' + esc(l.title) + '">' + icon('plus') + '</button></span>' +
        '<span class="line-total">' + fmt.money(l.total) + '</span>' +
        '<button type="button" class="icon-btn danger" data-act="remove-line" data-id="' + l.id + '" aria-label="Remove ' + esc(l.title) + '">' + icon('x') + '</button></li>').join('') +
      '</ul></li>').join('');
    const kitchenChip = '<span class="chip chip-kitchen-' + open.status.toLowerCase() + '">Kitchen: ' + KITCHEN_LABEL[open.status] + '</span>';
    return (
      '<section class="panel order-panel" id="order-panel">' +
      '<div class="order-head"><div><h2>Table ' + esc(t.number) + ' · order #' + open.id + '</h2>' +
      '<p class="muted small">Opened ' + fmt.time(open.createdAt) + ' · <span data-since="' + open.createdAt + '">' + fmt.elapsed(open.createdAt) + '</span> ago</p></div>' + kitchenChip + '</div>' +
      '<div class="seat-row" role="group" aria-label="Seat">' + seatBtns + '</div>' +
      '<div class="order-cols">' +
      '<div class="menu-pick"><div class="pills">' + secTabs + '</div>' +
      '<ul class="dishes">' + (dishRows || '<li class="empty">Nothing available in this section.</li>') + '</ul>' +
      '<p class="muted small">Tap a dish to add it to <b>seat ' + s.seat + '</b>. More food on a “Ready” order goes back to the kitchen.</p></div>' +
      '<div class="ticket-wrap"><div class="order-lines">' +
      (lines ? '<ul class="seat-groups">' + lines + '</ul>' : '<p class="empty">No items yet. Pick a seat, then tap dishes.</p>') +
      '<dl class="totals"><div><dt>Subtotal</dt><dd>' + fmt.money(v.subtotal) + '</dd></div><div><dt>Tax (10%)</dt><dd>' + fmt.money(v.tax) + '</dd></div>' +
      '<div class="grand"><dt>Total</dt><dd>' + fmt.money(v.subtotal + v.tax) + '</dd></div></dl>' +
      (v.bill
        ? '<p class="note ok">' + icon('send') + '<span>Bill #' + v.bill.id + ' is with the cashier. If the guests order more, it comes back to you until you send it again.</span></p>'
        : '<div class="order-actions">' +
          '<button class="btn btn-primary" data-act="send-bill" data-id="' + open.id + '"' + (v.count ? '' : ' disabled') + '>' + icon('send') + 'Send bill to cashier</button>' +
          (v.count ? '' : '<button class="btn btn-ghost btn-danger-text" data-act="cancel-order" data-id="' + open.id + '">Cancel empty order</button>') +
          '</div>') +
      '</div></div></div></section>'
    );
  }

  RMS.views.floor = {
    label: 'Floor', icon: 'waiter',
    badge: (ctx) => {
      const d = RMS.db();
      return q.ordersOfBranch(d, ctx.branchId).filter((o) => q.isReady(d, o)).length;
    },
    render(ctx) {
      const d = RMS.db();
      const tables = q.tablesOf(d, ctx.branchId);
      const s = ctx.state;
      const selected = tables.find((t) => t.id === s.tableId) || null;
      const ready = q.ordersOfBranch(d, ctx.branchId).filter((o) => q.isReady(d, o)).sort((a, b) => a.createdAt - b.createdAt);
      const legend = '<div class="legend">' + ['FREE', 'RESERVED', 'OCCUPIED'].map((st) => chip('table', st, TABLE_LABEL[st])).join('') + '</div>';
      return (
        head('Floor', 'Pick a table to open or continue its order.', legend) +
        (ready.length ? '<div class="ready-bar" role="status">' + icon('bell') + '<b>Ready to serve:</b>' +
          ready.map((o) => '<button class="pill pill-ready" data-act="pick-table" data-id="' + o.tableId + '">' + esc(q.table(d, o.tableId).number) +
            ' · #' + o.id + '</button>').join('') + '</div>' : '') +
        '<div class="floor-layout' + (selected ? ' has-panel' : '') + '">' +
        '<section class="panel"><div class="floor">' + tables.map((t) => tableTile(d, t, selected && t.id === selected.id)).join('') + '</div></section>' +
        (selected ? orderPanel(d, ctx, selected) : '<section class="panel order-panel empty-panel"><p>' + icon('waiter') + 'Select a table to see its order.</p></section>') +
        '</div>'
      );
    },
    after(ctx) {
      if (ctx.state.scrollPanel) {
        ctx.state.scrollPanel = false;
        const p = document.getElementById('order-panel');
        if (p && window.innerWidth < 1100) p.scrollIntoView({ behavior: 'smooth', block: 'start' });
      }
    },
    actions: {
      'pick-table'(el, ctx) {
        const id = Number(el.dataset.id);
        if (ctx.state.tableId !== id) ctx.state.seat = 1;
        ctx.state.tableId = id;
        ctx.state.scrollPanel = true;
        RMS.render();
      },
      'open-order'(el, ctx) {
        const t = q.table(RMS.db(), Number(el.dataset.id));
        attempt(() => RMS.orders.startOrResume(t.id, ctx.user.id), (id) => 'Order #' + id + ' opened for ' + t.number + '.');
      },
      seat(el, ctx) {
        ctx.state.seat = Number(el.dataset.n);
        RMS.render();
      },
      section(el, ctx) {
        ctx.state.sectionId = Number(el.dataset.id);
        RMS.render();
      },
      'add-dish'(el, ctx) {
        const d = RMS.db();
        const open = q.openOrderForTable(d, ctx.state.tableId);
        const item = q.byId(d, 'items', Number(el.dataset.id));
        const seat = ctx.state.seat;
        attempt(() => {
          const mealId = RMS.orders.openSeat(open.id, seat);
          return RMS.orders.addItem(open.id, mealId, item.id, 1);
        }, (r) => 'Added ' + item.title + ' to seat ' + seat + '.' + (r.billTakenBack ? BILL_BACK : ''));
      },
      qty(el, ctx) {
        const open = q.openOrderForTable(RMS.db(), ctx.state.tableId);
        attempt(() => RMS.orders.updateQty(open.id, Number(el.dataset.id), Number(el.dataset.q)), (r) => (r.billTakenBack ? BILL_BACK.trim() : null));
      },
      'remove-line'(el, ctx) {
        const open = q.openOrderForTable(RMS.db(), ctx.state.tableId);
        attempt(() => RMS.orders.removeItem(open.id, Number(el.dataset.id)), 'Item removed.');
      },
      'send-bill'(el) {
        const orderId = Number(el.dataset.id);
        attempt(() => RMS.orders.requestBill(orderId), (billId) => {
          const b = q.byId(RMS.db(), 'bills', billId);
          return 'Bill #' + billId + ' sent to the cashier — ' + fmt.money(b.amount + b.tax) + ' incl. tax.';
        });
      },
      async 'cancel-order'(el) {
        if (await confirmAction('Cancel this order?', 'Use this when the guests leave before ordering. The table becomes free.', 'Cancel order')) {
          attempt(() => RMS.orders.cancelOrder(Number(el.dataset.id)), 'Order cancelled; the table is free.');
        }
      },
    },
  };
})();
