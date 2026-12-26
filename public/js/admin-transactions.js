/* Admin: unified transaction ledger (filter, refund, void) and stock purchases. */
(function () {
  'use strict';

  var App = window.App;
  var t = App.t;
  var state = { page: 1, limit: 25, totalPages: 1, total: 0, rows: [], initialized: false };

  function tbody() { return document.querySelector('#tx-table tbody'); }

  function typeBadge(type) {
    var cls = 'badge';
    if (type === 'SALE') cls += ' badge-success';
    else if (type === 'PURCHASE') cls += ' badge-info';
    else if (type === 'EXPENSE') cls += ' badge-warn';
    else if (type === 'REFUND') cls += ' badge-danger';
    return '<span class="' + cls + '">' + App.esc(t(type)) + '</span>';
  }

  function currentFilters() {
    return {
      type: document.getElementById('tx-type').value,
      payment_method: document.getElementById('tx-method').value,
      status: document.getElementById('tx-status').value,
      from: document.getElementById('tx-from').value,
      to: document.getElementById('tx-to').value,
      search: document.getElementById('tx-search').value.trim(),
    };
  }

  function render() {
    var info = document.getElementById('tx-page-info');
    if (!state.rows.length) {
      tbody().innerHTML = '<tr><td colspan="12" class="empty">' + App.esc(t('No transactions match these filters.')) + '</td></tr>';
    } else {
      tbody().innerHTML = state.rows.map(function (tx) {
        var refundable = tx.type === 'SALE' && !tx.is_voided ? tx.quantity - tx.refunded_quantity : 0;
        var actions = '';
        if (!tx.is_voided) {
          if (refundable > 0) {
            actions += '<button type="button" class="btn btn-secondary btn-sm" data-action="refund" data-id="' + tx.id + '">' + App.esc(t('Refund')) + (tx.refunded_quantity > 0 ? ' (' + refundable + ' ' + App.esc(t('left')) + ')' : '') + '</button>';
          }
          actions += '<button type="button" class="btn btn-danger btn-sm" data-action="void" data-id="' + tx.id + '">' + App.esc(t('Void')) + '</button>';
        }
        var profitCell = tx.profit === null || tx.profit === undefined
          ? '<td class="num muted">-</td>'
          : '<td class="num ' + (tx.profit >= 0 ? 'value pos' : 'value neg') + '">' + App.money(tx.profit) + '</td>';
        var statusCell = tx.is_voided
          ? '<span class="badge badge-danger">' + App.esc(t('VOIDED')) + '</span>' + (tx.void_reason ? '<div class="small muted wrap">' + App.esc(tx.void_reason) + '</div>' : '')
          : '<span class="badge badge-success">' + App.esc(t('ACTIVE')) + '</span>';
        return '<tr' + (tx.is_voided ? ' class="voided"' : '') + '>' +
          '<td class="nowrap">' + App.esc(App.fmtDateTime(tx.created_at)) + '</td>' +
          '<td>' + typeBadge(tx.type) + '</td>' +
          '<td class="wrap"><strong>' + App.esc(tx.item_or_service_name) + '</strong><div class="small muted">' + App.esc(tx.category) + (tx.reference_note ? ' - ' + App.esc(tx.reference_note) : '') + '</div></td>' +
          '<td class="num">' + App.num(tx.quantity, 0) + '</td>' +
          '<td class="num">' + App.money(tx.unit_price) + '</td>' +
          '<td class="num"><strong>' + App.money(tx.total_amount) + '</strong></td>' +
          '<td class="num">' + App.money(tx.unit_cost_snapshot) + '</td>' +
          profitCell +
          '<td>' + App.esc(t(tx.payment_method)) + '</td>' +
          '<td class="wrap small">' + App.esc(tx.created_by_name || '-') + '</td>' +
          '<td class="wrap">' + statusCell + '</td>' +
          '<td><div class="btn-row">' + actions + '</div></td>' +
        '</tr>';
      }).join('');
    }
    if (info) info.textContent = t('Page {page} of {pages} ({total} records)', { page: state.page, pages: state.totalPages, total: state.total });
    var prev = document.getElementById('tx-prev');
    var next = document.getElementById('tx-next');
    if (prev) prev.disabled = state.page <= 1;
    if (next) next.disabled = state.page >= state.totalPages;
  }

  async function load() {
    try {
      var f = currentFilters();
      var params = ['page=' + state.page, 'limit=' + state.limit];
      if (f.type) params.push('type=' + encodeURIComponent(f.type));
      if (f.payment_method) params.push('payment_method=' + encodeURIComponent(f.payment_method));
      if (f.status) params.push('status=' + encodeURIComponent(f.status));
      if (f.from) params.push('from=' + encodeURIComponent(f.from));
      if (f.to) params.push('to=' + encodeURIComponent(f.to));
      if (f.search) params.push('search=' + encodeURIComponent(f.search));
      var data = await App.api('/transactions?' + params.join('&'));
      state.rows = data.transactions || [];
      state.total = data.pagination.total;
      state.totalPages = data.pagination.total_pages;
      if (state.page > state.totalPages) {
        state.page = state.totalPages;
        return load();
      }
      render();
      state.initialized = true;
    } catch (err) {
      tbody().innerHTML = '<tr><td colspan="12" class="empty">' + App.esc(err.message) + '</td></tr>';
    }
  }

  function openVoid(tx) {
    App.formModal({
      title: t('Void transaction #{id}', { id: tx.id }),
      submitText: t('Void transaction'),
      danger: true,
      bodyHtml:
        '<p>' + App.esc(t('Void {item} ({type}, {amount})?', { item: tx.item_or_service_name, type: t(tx.type), amount: App.money(tx.total_amount) })) + '</p>' +
        '<p class="muted small">' + App.esc(t('The row stays in the ledger, marked VOIDED, and is left out of reports. Stocked items are returned to stock where it applies.')) + '</p>' +
        '<div class="field"><label for="void-reason">' + App.esc(t('Reason (required)')) + '</label><textarea id="void-reason" name="reason" rows="2" required minlength="3" maxlength="500" placeholder="' + App.esc(t('Wrong entry, customer cancelled...')) + '"></textarea></div>',
      onSubmit: async function (form) {
        var reason = form.elements.reason.value.trim();
        if (reason.length < 3) throw new Error(t('Enter a reason (3 characters or more).'));
        await App.api('/transactions/' + tx.id + '/void', { method: 'POST', body: { reason: reason } });
        App.toast(t('Transaction voided.'), 'success');
        await Promise.all([load(), refreshPurchaseAndPos()]);
        return true;
      },
    });
  }

  function openRefund(tx) {
    var refundable = tx.quantity - tx.refunded_quantity;
    App.formModal({
      title: t('Refund sale #{id}', { id: tx.id }),
      submitText: t('Record refund'),
      bodyHtml:
        '<p><strong>' + App.esc(tx.item_or_service_name) + '</strong> - ' + App.esc(t('sold')) + ' ' + App.num(tx.quantity, 0) + ' x ' + App.money(tx.unit_price) + ' (' + App.esc(t(tx.payment_method)) + ')</p>' +
        '<p class="muted small">' + App.esc(t('Already refunded: {done}. Refundable now: {left}. Stocked items go back into stock automatically.', { done: App.num(tx.refunded_quantity, 0), left: App.num(refundable, 0) })) + '</p>' +
        '<div class="field"><label for="refund-qty">' + App.esc(t('Refund quantity')) + '</label><input id="refund-qty" name="quantity" type="number" min="1" max="' + refundable + '" step="1" value="1" required></div>' +
        '<div class="field"><label for="refund-reason">' + App.esc(t('Reason (optional)')) + '</label><input id="refund-reason" name="reason" type="text" maxlength="500" placeholder="' + App.esc(t('Damaged item, customer return...')) + '"></div>',
      onSubmit: async function (form) {
        var qty = Number(form.elements.quantity.value);
        if (!Number.isInteger(qty) || qty < 1 || qty > refundable) {
          throw new Error(t('Refund quantity must be a whole number from 1 to {max}.', { max: refundable }));
        }
        var reason = form.elements.reason.value.trim();
        await App.api('/transactions/refund', {
          method: 'POST',
          body: { transaction_id: tx.id, quantity: qty, reason: reason || null },
        });
        App.toast(t('Refund recorded:') + ' ' + App.money(qty * tx.unit_price), 'success');
        await Promise.all([load(), refreshPurchaseAndPos()]);
        return true;
      },
    });
  }

  async function refreshPurchaseAndPos() {
    if (App.AdminPurchase && App.AdminPurchase.refresh) await App.AdminPurchase.refresh();
    if (App.POSInstance && App.POSInstance.refresh) await App.POSInstance.refresh();
    if (App.Admin && App.Admin.markOverviewStale) App.Admin.markOverviewStale();
  }

  function bind() {
    var form = document.getElementById('tx-filters');
    if (form) {
      form.addEventListener('submit', function (e) {
        e.preventDefault();
        state.page = 1;
        load();
      });
    }
    var clearBtn = document.getElementById('tx-clear');
    if (clearBtn) {
      clearBtn.addEventListener('click', function () {
        form.reset();
        state.page = 1;
        load();
      });
    }
    var refreshBtn = document.getElementById('tx-refresh');
    if (refreshBtn) refreshBtn.addEventListener('click', load);
    var prev = document.getElementById('tx-prev');
    if (prev) prev.addEventListener('click', function () {
      if (state.page > 1) { state.page -= 1; load(); }
    });
    var next = document.getElementById('tx-next');
    if (next) next.addEventListener('click', function () {
      if (state.page < state.totalPages) { state.page += 1; load(); }
    });
    var table = document.getElementById('tx-table');
    if (table) {
      table.addEventListener('click', function (e) {
        var btn = e.target.closest('[data-action]');
        if (!btn) return;
        var id = Number(btn.getAttribute('data-id'));
        var tx = state.rows.find(function (row) { return row.id === id; });
        if (!tx) return;
        if (btn.getAttribute('data-action') === 'void') openVoid(tx);
        else if (btn.getAttribute('data-action') === 'refund') openRefund(tx);
      });
    }
  }

  /* ---------------- Stock purchase form ---------------- */
  var purchase = { products: [] };

  async function loadPurchaseForm() {
    try {
      var data = await App.api('/products');
      purchase.products = data.products || [];
      var select = document.getElementById('purchase-product');
      if (!select) return;
      var current = select.value;
      select.innerHTML = '<option value="">' + App.esc(t('Select an item...')) + '</option>' + purchase.products.map(function (p) {
        var stockText = p.is_misc ? t('service / not stocked') : t('stock:') + ' ' + p.current_stock;
        return '<option value="' + p.id + '">' + App.esc(p.name) + ' (' + App.esc(p.sku_or_id) + ') - ' + App.esc(stockText) + '</option>';
      }).join('');
      if (purchase.products.some(function (p) { return String(p.id) === current; })) select.value = current;
      updatePurchaseHelp();
    } catch (err) {
      App.showAlert(document.getElementById('purchase-alert'), err.message, 'error');
    }
  }

  function updatePurchaseHelp() {
    var select = document.getElementById('purchase-product');
    var help = document.getElementById('purchase-cost-help');
    if (!select || !help) return;
    var p = purchase.products.find(function (x) { return String(x.id) === select.value; });
    if (!p) {
      help.textContent = t('Select an item to see its current cost and stock.');
      return;
    }
    help.textContent = t('Current cost: {cost}.', { cost: App.money(p.purchase_price) }) + ' ' +
      (p.is_misc ? t('Service / misc item: the latest cost becomes the unit cost.') : t('Stocked: stock rises and unit cost becomes a weighted average.'));
  }

  async function loadRecentPurchases() {
    var tbodyEl = document.querySelector('#purchase-recent tbody');
    if (!tbodyEl) return;
    try {
      var data = await App.api('/transactions?type=PURCHASE&limit=8');
      var rows = data.transactions || [];
      if (!rows.length) {
        tbodyEl.innerHTML = '<tr><td colspan="6" class="empty">' + App.esc(t('No purchases recorded yet.')) + '</td></tr>';
        return;
      }
      tbodyEl.innerHTML = rows.map(function (tx) {
        return '<tr' + (tx.is_voided ? ' class="voided"' : '') + '>' +
          '<td class="nowrap">' + App.esc(App.fmtDateTime(tx.created_at)) + '</td>' +
          '<td class="wrap">' + App.esc(tx.item_or_service_name) + (tx.is_voided ? ' <span class="badge badge-danger">' + App.esc(t('VOIDED')) + '</span>' : '') + '</td>' +
          '<td class="num">' + App.num(tx.quantity, 0) + '</td>' +
          '<td class="num">' + App.money(tx.unit_cost_snapshot) + '</td>' +
          '<td class="num">' + App.money(tx.total_amount) + '</td>' +
          '<td>' + App.esc(t(tx.payment_method)) + '</td>' +
        '</tr>';
      }).join('');
    } catch (err) {
      tbodyEl.innerHTML = '<tr><td colspan="6" class="empty">' + App.esc(err.message) + '</td></tr>';
    }
  }

  async function refreshPurchase() {
    await loadPurchaseForm();
    await loadRecentPurchases();
  }

  function bindPurchase() {
    var select = document.getElementById('purchase-product');
    if (select) select.addEventListener('change', updatePurchaseHelp);
    var form = document.getElementById('purchase-form');
    if (!form) return;
    form.addEventListener('submit', async function (e) {
      e.preventDefault();
      var alertEl = document.getElementById('purchase-alert');
      App.hideAlert(alertEl);
      var productId = Number(form.elements.product_id.value);
      var quantity = Number(form.elements.quantity.value);
      var unitCost = Number(form.elements.unit_cost.value);
      var supplier = form.elements.supplier.value.trim();
      var note = form.elements.reference_note.value.trim();
      if (!productId) {
        App.showAlert(alertEl, t('Select an item.'), 'error');
        return;
      }
      if (!Number.isInteger(quantity) || quantity < 1) {
        App.showAlert(alertEl, t('Quantity must be a whole number of 1 or more.'), 'error');
        return;
      }
      if (!isFinite(unitCost) || unitCost <= 0) {
        App.showAlert(alertEl, t('Unit cost must be greater than 0.'), 'error');
        return;
      }
      var fullNote = [supplier ? 'Supplier: ' + supplier : '', note].filter(Boolean).join(' | ') || null;
      var submit = form.querySelector('button[type="submit"]');
      submit.disabled = true;
      try {
        var data = await App.api('/transactions/purchase', {
          method: 'POST',
          body: {
            product_id: productId,
            quantity: quantity,
            unit_cost: unitCost,
            payment_method: form.elements.payment_method.value,
            reference_note: fullNote,
          },
        });
        var stockText = data.product.current_stock === null
          ? t('{item} now has no tracked stock.', { item: data.product.name })
          : t('{item} now has {count} in stock.', { item: data.product.name, count: data.product.current_stock });
        App.showAlert(alertEl, t(data.message) + ' ' + stockText, 'success');
        form.reset();
        await refreshPurchase();
        if (App.POSInstance && App.POSInstance.refresh) await App.POSInstance.refresh();
        if (App.AdminProducts && App.AdminProducts.refresh && App.Admin && App.Admin.currentSection === 'products') App.AdminProducts.refresh();
        if (App.Admin && App.Admin.markOverviewStale) App.Admin.markOverviewStale();
      } catch (err) {
        App.showAlert(alertEl, err.message, 'error');
      } finally {
        submit.disabled = false;
      }
    });
  }

  App.AdminTransactions = { init: bind, refresh: load };
  App.AdminPurchase = { init: bindPurchase, refresh: refreshPurchase };
})();
