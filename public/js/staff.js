/* Staff dashboard shell: quick sale POS, price/stock lookup, expense log, own shift summary. */
(function () {
  'use strict';

  var App = window.App;
  var t = App.t;

  var TITLES = {
    pos: 'Point of Sale',
    products: 'Prices & Stock',
    expense: 'Log Expense',
    shift: 'My Shift Today',
  };

  // RBAC: which section needs which permission
  var SECTION_PERMS = {
    pos: 'sales.create',
    products: 'products.view',
    expense: 'expenses.create',
    shift: 'shift.view',
  };

  function allowedSections() {
    return Object.keys(SECTION_PERMS).filter(function (name) { return App.can(SECTION_PERMS[name]); });
  }

  var productState = { search: '', category: '', products: [], categories: [] };

  /* ---------------- Staff price/stock list ---------------- */
  function availabilityBadge(p) {
    if (p.is_misc) return '<span class="badge badge-info">' + App.esc(t('Service / available')) + '</span>';
    if (p.current_stock <= 0) return '<span class="badge badge-danger">' + App.esc(t('Out of stock')) + '</span>';
    if (p.low_stock) return '<span class="badge badge-warn">' + App.esc(t('Low stock:')) + ' ' + App.num(p.current_stock, 0) + '</span>';
    return '<span class="badge badge-success">' + App.esc(t('In stock:')) + ' ' + App.num(p.current_stock, 0) + '</span>';
  }

  function renderProducts() {
    var tbody = document.querySelector('#sp-table tbody');
    if (!tbody) return;
    if (!productState.products.length) {
      tbody.innerHTML = '<tr><td colspan="6" class="empty">' + App.esc(t('No items match these filters.')) + '</td></tr>';
      return;
    }
    tbody.innerHTML = productState.products.map(function (p) {
      return '<tr>' +
        '<td class="mono">' + App.esc(p.sku_or_id) + '</td>' +
        '<td class="wrap"><strong>' + App.esc(p.name) + '</strong></td>' +
        '<td>' + App.esc(p.category) + '</td>' +
        '<td>' + (p.is_misc ? '<span class="badge badge-info">' + App.esc(t('Service / Misc')) + '</span>' : '<span class="badge">' + App.esc(t('Stocked')) + '</span>') + '</td>' +
        '<td class="num">' + App.money(p.selling_price) + '</td>' +
        '<td>' + availabilityBadge(p) + '</td>' +
      '</tr>';
    }).join('');
  }

  async function loadProducts() {
    try {
      var params = [];
      if (productState.search) params.push('search=' + encodeURIComponent(productState.search));
      if (productState.category) params.push('category=' + encodeURIComponent(productState.category));
      var data = await App.api('/products' + (params.length ? '?' + params.join('&') : ''));
      productState.products = data.products || [];
      productState.categories = data.categories || [];
      var select = document.getElementById('sp-category');
      if (select) {
        var current = productState.category;
        select.innerHTML = '<option value="">' + App.esc(t('All categories')) + '</option>' + productState.categories.map(function (c) {
          return '<option value="' + App.esc(c) + '">' + App.esc(c) + '</option>';
        }).join('');
        select.value = productState.categories.indexOf(current) !== -1 ? current : '';
      }
      renderProducts();
    } catch (err) {
      var tbody = document.querySelector('#sp-table tbody');
      if (tbody) tbody.innerHTML = '<tr><td colspan="6" class="empty">' + App.esc(err.message) + '</td></tr>';
    }
  }

  /* ---------------- My shift ---------------- */
  function kpi(label, value, sub, cls) {
    return '<div class="stat' + (cls === 'primary' ? ' primary' : '') + '">' +
      '<div class="label">' + App.esc(label) + '</div>' +
      '<div class="value' + (cls && cls !== 'primary' ? ' value ' + cls : '') + '">' + value + '</div>' +
      (sub ? '<div class="sub">' + sub + '</div>' : '') +
      '</div>';
  }

  function renderShift(shift) {
    var dateEl = document.getElementById('shift-date');
    if (dateEl) dateEl.textContent = t('Shift date:') + ' ' + shift.date + '  |  ' + shift.user.full_name + ' (' + t('Staff') + ')  |  ' + t('Your records only');
    var s = shift.summary;

    var kpis = document.getElementById('shift-kpis');
    if (kpis) {
      kpis.innerHTML =
        kpi(t('My Sales'), App.money(s.sales_total), s.sales_count + ' ' + t('sale record(s)'), 'primary') +
        kpi(t('My Expenses Logged'), App.money(s.expenses_total), s.expenses_count + ' ' + t('expense record(s)')) +
        kpi(t('Refunds on My Sales'), App.money(s.refunds_total), s.refunds_count + ' ' + t('refund(s)')) +
        kpi(t('Net Cash Today'), App.money(s.net_cash), App.esc(t('Sales - Refunds - Expenses')), s.net_cash >= 0 ? 'pos' : 'neg');
    }

    var payBody = document.querySelector('#shift-payment tbody');
    if (payBody) {
      payBody.innerHTML = shift.by_payment_method.length
        ? shift.by_payment_method.map(function (m) {
            return '<tr>' +
              '<td><strong>' + App.esc(t(m.payment_method)) + '</strong></td>' +
              '<td class="num">' + App.money(m.sales) + '</td>' +
              '<td class="num">' + App.money(m.refunds) + '</td>' +
              '<td class="num">' + App.money(m.expenses) + '</td>' +
              '<td class="num ' + (m.net_cash >= 0 ? 'value pos' : 'value neg') + '">' + App.money(m.net_cash) + '</td>' +
            '</tr>';
          }).join('')
        : '<tr><td colspan="5" class="empty">' + App.esc(t('No sales or expenses recorded by you today.')) + '</td></tr>';
    }

    var tbody = document.querySelector('#shift-table tbody');
    if (tbody) {
      tbody.innerHTML = shift.transactions.length
        ? shift.transactions.map(function (tx) {
            return '<tr' + (tx.is_voided ? ' class="voided"' : '') + '>' +
              '<td class="nowrap">' + App.esc(App.fmtDateTime(tx.created_at)) + '</td>' +
              '<td><span class="badge">' + App.esc(t(tx.type)) + '</span></td>' +
              '<td class="wrap">' + App.esc(tx.item_or_service_name) + (tx.reference_note ? '<div class="small muted">' + App.esc(tx.reference_note) + '</div>' : '') + '</td>' +
              '<td class="num">' + App.num(tx.quantity, 0) + '</td>' +
              '<td class="num">' + App.money(tx.unit_price) + '</td>' +
              '<td class="num">' + App.money(tx.total_amount) + '</td>' +
              '<td>' + App.esc(t(tx.payment_method)) + '</td>' +
              '<td>' + (tx.is_voided ? '<span class="badge badge-danger">' + App.esc(t('VOIDED')) + '</span>' : '<span class="badge badge-success">' + App.esc(t('ACTIVE')) + '</span>') + '</td>' +
            '</tr>';
          }).join('')
        : '<tr><td colspan="8" class="empty">' + App.esc(t('You have not recorded any transactions today.')) + '</td></tr>';
    }
  }

  async function loadShift() {
    try {
      var data = await App.api('/reports/my-shift');
      renderShift(data.shift);
    } catch (err) {
      App.toast(err.message, 'error');
    }
  }

  /* ---------------- Navigation ---------------- */
  function showSection(name) {
    var allowed = allowedSections();
    if (!TITLES[name] || allowed.indexOf(name) === -1) name = allowed[0] || 'pos';
    document.querySelectorAll('.section').forEach(function (sec) {
      sec.classList.toggle('active', sec.id === 'section-' + name);
    });
    document.querySelectorAll('#staff-nav .nav-item').forEach(function (btn) {
      btn.classList.toggle('active', btn.getAttribute('data-section') === name);
    });
    var title = document.getElementById('topbar-title');
    if (title) title.textContent = t(TITLES[name]);
    closeSidebar();

    if (name === 'pos' && App.POSInstance) App.POSInstance.refresh();
    else if (name === 'products') loadProducts();
    else if (name === 'shift') loadShift();
  }

  function openSidebar() {
    var sidebar = document.getElementById('sidebar');
    var scrim = document.getElementById('sidebar-scrim');
    if (sidebar) sidebar.classList.add('open');
    if (scrim) scrim.classList.remove('hidden');
    document.body.classList.add('nav-open');
  }

  function closeSidebar() {
    var sidebar = document.getElementById('sidebar');
    var scrim = document.getElementById('sidebar-scrim');
    if (sidebar) sidebar.classList.remove('open');
    if (scrim) scrim.classList.add('hidden');
    document.body.classList.remove('nav-open');
  }

  async function init() {
    await App.loadConfig();
    try {
      var data = await App.api('/auth/me');
      if (!data.user) {
        window.location.replace('/');
        return;
      }
      if (data.user.role !== 'Staff') {
        window.location.replace('/admin.html');
        return;
      }
      App.state.user = data.user;
    } catch (err) {
      if (err.code !== 'ACCOUNT_PENDING') {
        window.location.replace('/');
      }
      return;
    }

    var myTitle = App.state.user.job_title || t('Staff');
    var chip = document.getElementById('user-chip');
    if (chip) chip.textContent = App.state.user.full_name + ' - ' + myTitle;
    var roleFoot = document.querySelector('.sidebar-foot strong');
    if (roleFoot) roleFoot.textContent = myTitle;

    // RBAC: hide the nav items and sections the Admin has not allowed for this account
    var allowed = allowedSections();
    document.querySelectorAll('#staff-nav .nav-item').forEach(function (btn) {
      var sec = btn.getAttribute('data-section');
      var ok = allowed.indexOf(sec) !== -1;
      btn.classList.toggle('hidden', !ok);
      if (!ok) {
        var section = document.getElementById('section-' + sec);
        if (section) section.remove();
      }
    });
    if (!allowed.length) {
      var firstSection = document.getElementById('section-pos');
      if (firstSection) {
        firstSection.classList.add('active');
        firstSection.innerHTML = '<div class="card"><div class="card-body"><h3>' + App.esc(t('No permissions yet')) + '</h3>' +
          '<p class="muted mt-sm">' + App.esc(t('Your account has no permissions. Ask an Admin to set your access.')) + '</p></div></div>';
      }
      var nav = document.getElementById('staff-nav');
      if (nav) nav.classList.add('hidden');
      return;
    }
    showSection(allowed[0]);

    if (App.can('sales.create')) {
      App.POSInstance = App.POS.mount(document.getElementById('pos-app'), {
        onSale: function () {
          productState.products = [];
        },
      });
    }
    if (App.can('expenses.create')) {
      App.Expense.mount(document.getElementById('expense-form'), {
        onSaved: function () {
          var sec = document.getElementById('section-shift');
          if (sec && sec.classList.contains('active')) loadShift();
        },
      });
    }

    var nav = document.getElementById('staff-nav');
    if (nav) {
      nav.addEventListener('click', function (e) {
        var btn = e.target.closest('[data-section]');
        if (btn) showSection(btn.getAttribute('data-section'));
      });
    }
    // Hide controls for sections this account cannot use
    if (!App.can('sales.create') && document.getElementById('section-pos')) {
      document.getElementById('section-pos').classList.remove('active');
    }
    var menuBtn = document.getElementById('menu-btn');
    if (menuBtn) menuBtn.addEventListener('click', openSidebar);
    var scrim = document.getElementById('sidebar-scrim');
    if (scrim) scrim.addEventListener('click', closeSidebar);

    var refreshBtn = document.getElementById('sp-refresh');
    if (refreshBtn) refreshBtn.addEventListener('click', loadProducts);
    var spForm = document.getElementById('sp-filters');
    if (spForm) {
      spForm.addEventListener('submit', function (e) {
        e.preventDefault();
        productState.search = document.getElementById('sp-search').value.trim();
        productState.category = document.getElementById('sp-category').value;
        loadProducts();
      });
    }

    var shiftRefresh = document.getElementById('shift-refresh');
    if (shiftRefresh) shiftRefresh.addEventListener('click', loadShift);

    var logoutBtn = document.getElementById('logout-btn');
    if (logoutBtn) {
      logoutBtn.addEventListener('click', async function () {
        logoutBtn.disabled = true;
        try { await App.api('/auth/logout', { method: 'POST' }); } catch (err) { /* ignore */ }
        window.location.replace('/');
      });
    }
    var pwBtn = document.getElementById('change-password-btn');
    if (pwBtn) pwBtn.addEventListener('click', App.changePasswordModal);
  }

  document.addEventListener('DOMContentLoaded', init);
})();
