/* Admin: inventory and misc items / services. */
(function () {
  'use strict';

  var App = window.App;
  var t = App.t;
  var state = { products: [], categories: [], allCategories: [], search: '', category: '', lowStock: false, includeInactive: false };

  function tbody() { return document.querySelector('#prod-table tbody'); }

  function stockCell(p) {
    if (p.is_misc) return '<span class="muted">' + App.esc(t('Not tracked')) + '</span>';
    var text = App.num(p.current_stock, 0);
    if (p.current_stock <= 0) return '<span class="badge badge-danger">' + App.esc(t('Out:')) + ' ' + text + '</span>';
    if (p.low_stock) return '<span class="badge badge-warn">' + App.esc(t('Low:')) + ' ' + text + '</span>';
    return '<span class="badge badge-success">' + text + '</span>';
  }

  function render() {
    if (!state.products.length) {
      tbody().innerHTML = '<tr><td colspan="12" class="empty">' + App.esc(t('No items found. Use "+ Add item" to create the first product or service.')) + '</td></tr>';
      return;
    }
    tbody().innerHTML = state.products.map(function (p) {
      var margin = p.margin_percent !== undefined ? App.num(p.margin_percent, 1) + '%' : '-';
      return '<tr>' +
        '<td class="mono">' + App.esc(p.sku_or_id) + '</td>' +
        '<td class="wrap"><strong>' + App.esc(p.name) + '</strong></td>' +
        '<td>' + App.esc(p.category) + '</td>' +
        '<td>' + (p.is_misc ? '<span class="badge badge-info">' + App.esc(t('Service / Misc')) + '</span>' : '<span class="badge">' + App.esc(t('Stocked')) + '</span>') + '</td>' +
        '<td class="num">' + App.money(p.purchase_price) + '</td>' +
        '<td class="num">' + App.money(p.selling_price) + '</td>' +
        '<td class="num">' + margin + '</td>' +
        '<td>' + stockCell(p) + '</td>' +
        '<td class="num">' + (p.is_misc ? '-' : App.num(p.min_stock_threshold, 0)) + '</td>' +
        '<td class="wrap small">' + (p.supplier ? App.esc(p.supplier) : '<span class="muted">-</span>') + '</td>' +
        '<td>' + (p.is_active ? '<span class="badge badge-success">' + App.esc(t('Active')) + '</span>' : '<span class="badge badge-danger">' + App.esc(t('Inactive')) + '</span>') + '</td>' +
        '<td>' +
          '<div class="btn-row">' +
            '<button type="button" class="btn btn-secondary btn-sm" data-action="edit" data-id="' + p.id + '">' + App.esc(t('Edit')) + '</button>' +
            (p.is_active && !p.is_misc ? '<button type="button" class="btn btn-secondary btn-sm" data-action="stock" data-id="' + p.id + '">' + App.esc(t('Stock')) + '</button>' : '') +
            (p.is_active
              ? '<button type="button" class="btn btn-danger btn-sm" data-action="deactivate" data-id="' + p.id + '">' + App.esc(t('Deactivate')) + '</button>'
              : '<button type="button" class="btn btn-secondary btn-sm" data-action="activate" data-id="' + p.id + '">' + App.esc(t('Reactivate')) + '</button>') +
          '</div>' +
        '</td>' +
      '</tr>';
    }).join('');
  }

  function fillCategories() {
    var select = document.getElementById('prod-category');
    if (!select) return;
    var current = state.category;
    select.innerHTML = '<option value="">' + App.esc(t('All categories')) + '</option>' + state.categories.map(function (c) {
      return '<option value="' + App.esc(c) + '">' + App.esc(c) + '</option>';
    }).join('');
    select.value = state.categories.indexOf(current) !== -1 ? current : '';
  }

  async function load() {
    try {
      var params = [];
      if (state.search) params.push('search=' + encodeURIComponent(state.search));
      if (state.category) params.push('category=' + encodeURIComponent(state.category));
      if (state.lowStock) params.push('low_stock=true');
      if (state.includeInactive) params.push('include_inactive=true');
      var results = await Promise.all([
        App.api('/products' + (params.length ? '?' + params.join('&') : '')),
        App.api('/categories'),
      ]);
      var data = results[0];
      state.products = data.products || [];
      state.categories = data.categories || [];
      state.allCategories = (results[1].categories || []).filter(function (c) { return c.is_active; }).map(function (c) { return c.name; });
      fillCategories();
      render();
    } catch (err) {
      tbody().innerHTML = '<tr><td colspan="12" class="empty">' + App.esc(err.message) + '</td></tr>';
    }
  }

  function productFormHtml(p) {
    var v = p || {};
    var isEdit = Boolean(p);
    var cats = state.allCategories.slice();
    if (v.category && cats.indexOf(v.category) === -1) cats.push(v.category);
    if (!cats.length) cats = ['General'];
    var catOptions = cats.map(function (c) {
      return '<option value="' + App.esc(c) + '"' + (c === (v.category || (isEdit ? '' : 'General')) ? ' selected' : '') + '>' + App.esc(c) + '</option>';
    }).join('');
    return '' +
      '<div class="form-row">' +
        '<div class="field"><label for="pf-sku">' + App.esc(t('SKU or ID')) + '</label><input id="pf-sku" name="sku_or_id" type="text" maxlength="64" required value="' + App.esc(v.sku_or_id || '') + '"></div>' +
        '<div class="field"><label for="pf-category">' + App.esc(t('Category')) + '</label><select id="pf-category" name="category" required>' + catOptions + '</select><p class="help">' + App.esc(t('Add or rename categories in the Categories section.')) + '</p></div>' +
      '</div>' +
      '<div class="field"><label for="pf-name">' + App.esc(t('Name')) + '</label><input id="pf-name" name="name" type="text" maxlength="160" required value="' + App.esc(v.name || '') + '"></div>' +
      '<label class="check"><input type="checkbox" id="pf-misc" name="is_misc"' + (v.is_misc ? ' checked' : '') + '> ' + App.esc(t('Service or misc item (stock is NOT tracked)')) + '</label>' +
      '<div class="form-row mt-sm">' +
        '<div class="field"><label for="pf-cost">' + App.esc(t('Purchase price (unit cost)')) + '</label><input id="pf-cost" name="purchase_price" type="number" min="0" step="0.01" value="' + (v.purchase_price !== undefined ? v.purchase_price : '0') + '"></div>' +
        '<div class="field"><label for="pf-price">' + App.esc(t('Selling price')) + '</label><input id="pf-price" name="selling_price" type="number" min="0" step="0.01" required value="' + (v.selling_price !== undefined ? v.selling_price : '') + '"></div>' +
      '</div>' +
      '<div class="form-row">' +
        (isEdit ? '' : '<div class="field" data-stock-field><label for="pf-stock">' + App.esc(t('Opening stock')) + '</label><input id="pf-stock" name="current_stock" type="number" min="0" step="1" value="' + (v.current_stock || 0) + '"></div>') +
        '<div class="field" data-stock-field><label for="pf-min">' + App.esc(t('Low stock alert at')) + '</label><input id="pf-min" name="min_stock_threshold" type="number" min="0" step="1" value="' + (v.min_stock_threshold !== undefined ? v.min_stock_threshold : 5) + '"></div>' +
        '<div class="field"><label for="pf-supplier">' + App.esc(t('Supplier')) + '</label><input id="pf-supplier" name="supplier" type="text" maxlength="160" value="' + App.esc(v.supplier || '') + '"></div>' +
      '</div>' +
      '<p class="help">' + App.esc(isEdit ? t('To change stock, use the Stock button (it writes an audit log with a reason).') : t('Stock is updated later by purchases, sales, refunds, and stock adjustments.')) + '</p>';
  }

  function wireMiscToggle(modal) {
    var checkbox = modal.form.querySelector('#pf-misc');
    if (!checkbox) return;
    var update = function () {
      modal.form.querySelectorAll('[data-stock-field]').forEach(function (field) {
        field.classList.toggle('hidden', checkbox.checked);
      });
    };
    checkbox.addEventListener('change', update);
    update();
  }

  function openCreate() {
    var modal = App.formModal({
      title: t('Add product or service'),
      wide: true,
      submitText: t('Create item'),
      bodyHtml: productFormHtml(null),
      onSubmit: async function (form) {
        var payload = {
          sku_or_id: form.elements.sku_or_id.value.trim(),
          name: form.elements.name.value.trim(),
          category: form.elements.category.value.trim() || 'General',
          is_misc: form.elements.is_misc.checked,
          purchase_price: Number(form.elements.purchase_price.value || 0),
          selling_price: Number(form.elements.selling_price.value),
          current_stock: form.elements.is_misc.checked ? 0 : Number(form.elements.current_stock.value || 0),
          min_stock_threshold: form.elements.is_misc.checked ? 0 : Number(form.elements.min_stock_threshold.value || 0),
          supplier: form.elements.supplier.value.trim() || null,
        };
        if (form.elements.selling_price.value === '' || !isFinite(payload.selling_price)) {
          throw new Error(t('Enter a valid selling price.'));
        }
        await App.api('/products', { method: 'POST', body: payload });
        App.toast(t('Item created.'), 'success');
        await load();
        return true;
      },
    });
    wireMiscToggle(modal);
  }

  function openEdit(product) {
    var modal = App.formModal({
      title: t('Edit item'),
      wide: true,
      submitText: t('Save changes'),
      bodyHtml: productFormHtml(product),
      onSubmit: async function (form) {
        var payload = {
          sku_or_id: form.elements.sku_or_id.value.trim(),
          name: form.elements.name.value.trim(),
          category: form.elements.category.value.trim() || 'General',
          is_misc: form.elements.is_misc.checked,
          purchase_price: Number(form.elements.purchase_price.value || 0),
          selling_price: Number(form.elements.selling_price.value),
          min_stock_threshold: form.elements.is_misc.checked ? 0 : Number(form.elements.min_stock_threshold.value || 0),
          supplier: form.elements.supplier.value.trim() || null,
        };
        if (form.elements.selling_price.value === '' || !isFinite(payload.selling_price)) {
          throw new Error(t('Enter a valid selling price.'));
        }
        await App.api('/products/' + product.id, { method: 'PUT', body: payload });
        App.toast(t('Item updated. Price changes are in the audit log.'), 'success');
        await load();
        return true;
      },
    });
    wireMiscToggle(modal);
  }

  function openStock(product) {
    App.formModal({
      title: t('Adjust stock: {name}', { name: product.name }),
      submitText: t('Save stock'),
      bodyHtml:
        '<p class="muted">' + App.esc(t('Current stock: {count} units. Low stock alert at {min}.', { count: App.num(product.current_stock, 0), min: App.num(product.min_stock_threshold, 0) })) + '</p>' +
        '<div class="field"><label for="sf-stock">' + App.esc(t('New stock level')) + '</label><input id="sf-stock" name="new_stock" type="number" min="0" step="1" required value="' + product.current_stock + '"></div>' +
        '<div class="field"><label for="sf-reason">' + App.esc(t('Reason')) + '</label><input id="sf-reason" name="reason" type="text" minlength="3" maxlength="255" required placeholder="' + App.esc(t('Stock count correction, damage, expiry...')) + '"></div>' +
        '<p class="help">' + App.esc(t('This adjustment is recorded in the audit log with your name and reason.')) + '</p>',
      onSubmit: async function (form) {
        var newStock = Number(form.elements.new_stock.value);
        var reason = form.elements.reason.value.trim();
        if (!Number.isInteger(newStock) || newStock < 0) throw new Error(t('New stock must be a whole number of 0 or more.'));
        if (reason.length < 3) throw new Error(t('Enter a reason (3 characters or more).'));
        await App.api('/products/' + product.id + '/stock', { method: 'PATCH', body: { new_stock: newStock, reason: reason } });
        App.toast(t('Stock adjusted.'), 'success');
        await load();
        return true;
      },
    });
  }

  function deactivate(product) {
    App.confirm({
      title: t('Deactivate item'),
      message: t('Deactivate "{name}"? It will no longer be sold. Its ledger history stays intact. This is a soft delete.', { name: product.name }),
      confirmText: t('Deactivate'),
      danger: true,
      onConfirm: async function () {
        await App.api('/products/' + product.id, { method: 'DELETE' });
        App.toast(t('Item deactivated.'), 'success');
        await load();
        return true;
      },
    });
  }

  function activateProduct(product) {
    App.confirm({
      title: t('Reactivate item'),
      message: t('Reactivate "{name}"? It will be available for sale again.', { name: product.name }),
      confirmText: t('Reactivate'),
      onConfirm: async function () {
        await App.api('/products/' + product.id + '/activate', { method: 'PATCH' });
        App.toast(t('Item reactivated.'), 'success');
        await load();
        return true;
      },
    });
  }

  function bind() {
    var form = document.getElementById('prod-filters');
    if (form) {
      form.addEventListener('submit', function (e) {
        e.preventDefault();
        state.search = document.getElementById('prod-search').value.trim();
        state.category = document.getElementById('prod-category').value;
        state.lowStock = document.getElementById('prod-low').checked;
        state.includeInactive = document.getElementById('prod-inactive').checked;
        load();
      });
    }
    var search = document.getElementById('prod-search');
    if (search) {
      search.addEventListener('input', App.debounce(function () {
        state.search = search.value.trim();
        load();
      }, 300));
    }
    var category = document.getElementById('prod-category');
    if (category) category.addEventListener('change', function () {
      state.category = category.value;
      load();
    });
    ['prod-low', 'prod-inactive'].forEach(function (id) {
      var el = document.getElementById(id);
      if (el) el.addEventListener('change', function () {
        state.lowStock = document.getElementById('prod-low').checked;
        state.includeInactive = document.getElementById('prod-inactive').checked;
        load();
      });
    });

    var addBtn = document.getElementById('prod-add');
    if (addBtn) addBtn.addEventListener('click', openCreate);

    var table = document.getElementById('prod-table');
    if (table) {
      table.addEventListener('click', function (e) {
        var btn = e.target.closest('[data-action]');
        if (!btn) return;
        var id = Number(btn.getAttribute('data-id'));
        var product = state.products.find(function (p) { return p.id === id; });
        if (!product) return;
        var action = btn.getAttribute('data-action');
        if (action === 'edit') openEdit(product);
        else if (action === 'stock') openStock(product);
        else if (action === 'deactivate') deactivate(product);
        else if (action === 'activate') activateProduct(product);
      });
    }
  }

  App.AdminProducts = { init: bind, refresh: load };
})();
