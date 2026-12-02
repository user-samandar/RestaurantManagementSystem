/* RestaurantMS web demo — Cashier: bills waiting, tip, cash / card / check, receipts. */
(function () {
  'use strict';

  const RMS = window.RMS;
  const { fmt, q } = RMS;
  const { esc, icon, attempt, val } = RMS.ui;
  const { round2, startOfDay } = RMS.util;

  const METHOD_LABEL = { CASH: 'Cash', CREDIT_CARD: 'Card', CHECK: 'Check' };
  /** Reads an amount typed with a dot or a comma ("12,50"). */
  const amount = (v) => Number(String(v || '').trim().replace(',', '.'));
  /** Keeps only what an amount can contain. */
  const cleanAmount = (el) => {
    const clean = el.value.replace(/[^0-9.,]/g, '');
    if (clean !== el.value) el.value = clean;
    return clean;
  };

  function unpaid(d, branchId) {
    return d.bills.filter((b) => !b.paid).map((b) => q.orderView(d, b.orderId))
      .filter((v) => v && v.table.branchId === branchId).sort((a, b) => a.bill.createdAt - b.bill.createdAt);
  }

  function paymentDetail(p) {
    if (p.type === 'CASH') return 'Cash ' + fmt.money(p.cashTendered) + ' · change ' + fmt.money(round2(p.cashTendered - p.amount));
    if (p.type === 'CREDIT_CARD') return (p.nameOnCard || '') + ' · ****' + p.cardLastFour;
    return 'Check #' + p.checkNumber + ' · ' + p.bankName;
  }

  /** The thermal-paper receipt for an order (optionally stamped paid). */
  function receipt(d, v, tip, payment) {
    const total = round2(v.subtotal + v.tax + tip);
    const lines = v.meals.map((m) =>
      '<li class="r-seat">Seat ' + m.seatNumber + '</li>' +
      m.lines.map((l) => '<li class="r-line"><span>' + l.qty + ' × ' + esc(l.title) + '</span><span>' + fmt.money(l.total) + '</span></li>').join('')).join('');
    return '<article class="receipt paper' + (payment ? ' is-paid' : '') + '" aria-label="Receipt for table ' + esc(v.table.number) + '">' +
      '<header class="r-head"><b>' + esc(d.restaurant) + '</b><span>' + esc(q.branch(d, v.table.branchId).name) + ' · ' + esc(q.branch(d, v.table.branchId).location || '') + '</span>' +
      '<span>Table ' + esc(v.table.number) + ' · Order #' + v.order.id + ' · Bill #' + v.bill.id + '</span>' +
      '<span>' + fmt.dateTime(payment ? payment.createdAt : Date.now()) + '</span></header>' +
      '<ul class="r-lines">' + lines + '</ul>' +
      '<dl class="r-sum"><div><dt>Subtotal</dt><dd>' + fmt.money(v.subtotal) + '</dd></div>' +
      '<div><dt>Tax 10%</dt><dd>' + fmt.money(v.tax) + '</dd></div>' +
      '<div><dt>Tip</dt><dd>' + fmt.money(tip) + '</dd></div>' +
      '<div class="r-total"><dt>Total</dt><dd>' + fmt.money(total) + '</dd></div></dl>' +
      (payment ? '<p class="r-paid">PAID · ' + METHOD_LABEL[payment.type] + '<small>' + esc(paymentDetail(payment)) + '</small></p>' : '') +
      '<p class="r-foot">Thank you — see you again!</p></article>';
  }

  RMS.views.checkout = {
    label: 'Checkout', icon: 'cashier',
    badge: (ctx) => unpaid(RMS.db(), ctx.branchId).length,
    render(ctx) {
      const d = RMS.db();
      const s = ctx.state;
      const list = unpaid(d, ctx.branchId);
      if (s.paidPaymentId) {
        // Just paid: show the stamped receipt until the cashier moves on
        const p = q.byId(d, 'payments', s.paidPaymentId);
        const bill = p && q.byId(d, 'bills', p.billId);
        const v = bill && q.orderView(d, bill.orderId);
        if (v) {
          return head(list.length) +
            '<div class="checkout"><section class="panel bill-list">' + billList(list, null) + '</section>' +
            '<section class="pay-area"><div class="receipt-col">' + receipt(d, v, bill.tip, p) + '</div>' +
            '<div class="panel pay-panel done"><h2>' + icon('check') + 'Payment taken</h2><p>' + fmt.money(p.amount) + ' by ' + METHOD_LABEL[p.type].toLowerCase() +
            (p.type === 'CASH' ? '. Give back <b>' + fmt.money(round2(p.cashTendered - p.amount)) + '</b> in change.' : '.') + '</p>' +
            '<p class="muted">Table ' + esc(v.table.number) + ' is free again.</p>' +
            '<button class="btn btn-primary" data-act="next">' + (list.length ? 'Next bill' : 'Done') + '</button></div></section></div>';
        }
        s.paidPaymentId = null;
      }
      if (!list.some((v) => v.bill.id === s.billId)) s.billId = list.length ? list[0].bill.id : null;
      const sel = list.find((v) => v.bill.id === s.billId);
      if (!sel) {
        return head(0) + '<section class="panel empty-panel"><p>' + icon('cashier') + 'No bills waiting. Waiters send bills from the floor.</p></section>';
      }
      if (s.tip === undefined || s.tipFor !== sel.bill.id) {
        s.tip = '';
        s.tipFor = sel.bill.id;
        s.method = s.method || 'CASH';
      }
      const tip = Math.max(0, amount(s.tip) || 0);
      const base = round2(sel.subtotal + sel.tax);
      const total = round2(base + tip);
      const quick = [0, 0.1, 0.15].map((pct) => {
        const value = round2(sel.subtotal * pct);
        const on = Math.abs(value - tip) < 0.005;
        return '<button type="button" class="pill' + (on ? ' is-on' : '') + '" data-act="tip" data-v="' + value.toFixed(2) + '" aria-pressed="' + on + '">' +
          (pct ? Math.round(pct * 100) + '% · ' + fmt.money(value) : 'No tip') + '</button>';
      }).join('');
      const m = s.method;
      const fields = m === 'CASH'
        ? '<label class="field"><span>Cash received</span><input id="pay-cash" type="text" inputmode="decimal" autocomplete="off" placeholder="e.g. ' +
          (Math.ceil(total / 10) * 10).toFixed(2) + '" data-input="cash"></label>' +
          '<div class="quick-cash">' + [Math.ceil(total), Math.ceil(total / 10) * 10, Math.ceil(total / 50) * 50].filter((v, i, a) => a.indexOf(v) === i)
            .map((v) => '<button type="button" class="pill" data-act="cash-amount" data-v="' + v + '">' + fmt.money(v) + '</button>').join('') + '</div>' +
          '<p class="change" id="pay-change">' + changeText(total) + '</p>'
        : m === 'CREDIT_CARD'
          ? '<label class="field"><span>Name on card</span><input id="pay-card-name" autocomplete="off"></label>' +
            '<label class="field"><span>Last 4 digits</span><input id="pay-card-last4" inputmode="numeric" maxlength="4" autocomplete="off" placeholder="1234"></label>'
          : '<label class="field"><span>Bank</span><input id="pay-bank" autocomplete="off"></label>' +
            '<label class="field"><span>Check number</span><input id="pay-check" autocomplete="off"></label>';
      return head(list.length) +
        '<div class="checkout"><section class="panel bill-list">' + billList(list, sel.bill.id) + '</section>' +
        '<section class="pay-area"><div class="receipt-col">' + receipt(d, sel, tip, null) + '</div>' +
        '<form class="panel pay-panel" data-form="pay" novalidate>' +
        '<h2>Take payment</h2>' +
        '<div class="field"><span>Tip</span><div class="pills">' + quick + '</div>' +
        '<input id="pay-tip" type="text" inputmode="decimal" autocomplete="off" placeholder="Other amount" value="' + esc(s.tip) + '" data-input="tip-input" aria-label="Other tip amount"></div>' +
        '<p class="due">Total due <b>' + fmt.money(total) + '</b></p>' +
        '<div class="seg seg-wide" role="radiogroup" aria-label="Payment method">' + ['CASH', 'CREDIT_CARD', 'CHECK'].map((k) =>
          '<button type="button" role="radio" aria-checked="' + (m === k) + '" class="seg-btn' + (m === k ? ' is-on' : '') + '" data-act="method" data-v="' + k + '">' +
          icon(k === 'CREDIT_CARD' ? 'card' : k === 'CASH' ? 'cashier' : 'list') + METHOD_LABEL[k] + '</button>').join('') + '</div>' +
        fields +
        '<button class="btn btn-primary btn-block" type="submit">' + icon('check') + 'Take ' + fmt.money(total) + '</button>' +
        '</form></section></div>';
    },
    actions: {
      pick(el, ctx) {
        ctx.state.billId = Number(el.dataset.id);
        RMS.render();
      },
      tip(el, ctx) {
        ctx.state.tip = Number(el.dataset.v) ? el.dataset.v : '';
        RMS.ui.clear('pay-tip');
        RMS.render();
      },
      'tip-input'(el, ctx) {
        ctx.state.tip = cleanAmount(el);
        RMS.render();
      },
      method(el, ctx) {
        ctx.state.method = el.dataset.v;
        RMS.render();
      },
      cash(input) {
        cleanAmount(input);
        const el = document.getElementById('pay-change');
        const total = currentTotal();
        if (el) el.textContent = changeText(total);
      },
      'cash-amount'(el) {
        const input = document.getElementById('pay-cash');
        if (input) input.value = Number(el.dataset.v).toFixed(2);
        const out = document.getElementById('pay-change');
        if (out) out.textContent = changeText(currentTotal());
      },
      pay(form, ctx) {
        const s = ctx.state;
        const tip = Math.max(0, amount(s.tip) || 0);
        const details = s.method === 'CASH' ? { tendered: amount(val('pay-cash')) }
          : s.method === 'CREDIT_CARD' ? { name: val('pay-card-name').trim(), last4: val('pay-card-last4').trim() }
            : { bank: val('pay-bank').trim(), number: val('pay-check').trim() };
        attempt(() => RMS.orders.pay(s.billId, tip, s.method, details)).then((r) => {
          if (!r.ok) return;
          s.paidPaymentId = r.result;
          s.tip = undefined;
          ['pay-cash', 'pay-card-name', 'pay-card-last4', 'pay-bank', 'pay-check', 'pay-tip'].forEach((id) => RMS.ui.clear(id));
          RMS.ui.toast('Payment taken. The table is free again.');
          RMS.render();
        });
      },
      next(el, ctx) {
        ctx.state.paidPaymentId = null;
        ctx.state.billId = null;
        RMS.render();
      },
    },
  };

  function currentTotal() {
    const due = document.querySelector('.due b');
    return due ? Number(due.textContent.replace(/[^0-9.]/g, '')) : 0;
  }
  function changeText(total) {
    const input = document.getElementById('pay-cash');
    const cash = input ? amount(input.value) : 0;
    if (!cash) return 'Enter the cash received to see the change.';
    if (cash + 0.005 < total) return 'Short by ' + fmt.money(round2(total - cash)) + '.';
    return 'Change: ' + fmt.money(round2(cash - total));
  }

  function head(count) {
    return '<div class="view-head"><div><h1>Checkout</h1><p class="muted">' +
      (count ? count + ' bill' + (count === 1 ? '' : 's') + ' waiting. Oldest first.' : 'Bills arrive here when a waiter sends them.') + '</p></div></div>';
  }

  function billList(list, selectedId) {
    if (!list.length) return '<h2>Waiting</h2><p class="empty">No bills waiting.</p>';
    return '<h2>Waiting</h2><ul class="bills">' + list.map((v) =>
      '<li><button type="button" class="bill-btn' + (v.bill.id === selectedId ? ' is-on' : '') + '" data-act="pick" data-id="' + v.bill.id + '"' +
      (v.bill.id === selectedId ? ' aria-current="true"' : '') + '>' +
      '<b>' + esc(v.table.number) + '</b><span>Bill #' + v.bill.id + ' · ' + v.count + ' items</span>' +
      '<span class="bill-amt">' + fmt.money(v.subtotal + v.tax) + '</span>' +
      '<small>sent ' + fmt.time(v.bill.createdAt) + '</small></button></li>').join('') + '</ul>';
  }

  // ── Today's payments ────────────────────────────────────────
  RMS.views.payments = {
    label: 'Today', icon: 'list',
    render(ctx) {
      const d = RMS.db();
      const today = startOfDay(Date.now());
      const list = d.payments.filter((p) => p.createdAt >= today && RMS.reports.branchOfPayment(d, p) === ctx.branchId)
        .sort((a, b) => b.createdAt - a.createdAt);
      const total = round2(list.reduce((s, p) => s + p.amount, 0));
      const byMethod = ['CASH', 'CREDIT_CARD', 'CHECK'].map((k) => {
        const sub = list.filter((p) => p.type === k);
        return '<div class="kpi"><span class="kpi-label">' + METHOD_LABEL[k] + '</span><b class="kpi-value">' + fmt.money(sub.reduce((s, p) => s + p.amount, 0)) +
          '</b><span class="kpi-note">' + sub.length + ' payment' + (sub.length === 1 ? '' : 's') + '</span></div>';
      }).join('');
      const rows = list.map((p) => {
        const bill = q.byId(d, 'bills', p.billId);
        const v = q.orderView(d, bill.orderId);
        return '<tr><td class="nowrap">' + fmt.time(p.createdAt) + '</td><td>' + esc(v.table.number) + '</td><td>#' + bill.id + '</td>' +
          '<td>' + METHOD_LABEL[p.type] + '</td><td class="muted">' + esc(paymentDetail(p)) + '</td><td class="num">' + fmt.money(bill.tip) + '</td>' +
          '<td class="num"><b>' + fmt.money(p.amount) + '</b></td></tr>';
      }).join('');
      return '<div class="view-head"><div><h1>Today’s payments</h1><p class="muted">' + list.length + ' payments · ' + fmt.money(total) + ' collected</p></div></div>' +
        '<div class="kpis kpis-3">' + byMethod + '</div>' +
        '<section class="panel table-panel"><div class="table-scroll"><table class="data"><thead><tr><th>Time</th><th>Table</th><th>Bill</th><th>Method</th><th>Details</th><th class="num">Tip</th><th class="num">Amount</th></tr></thead>' +
        '<tbody>' + (rows || '<tr><td colspan="7" class="empty">No payments yet today.</td></tr>') + '</tbody>' +
        (rows ? '<tfoot><tr><td colspan="6">Total</td><td class="num"><b>' + fmt.money(total) + '</b></td></tr></tfoot>' : '') + '</table></div></section>';
    },
  };
})();
