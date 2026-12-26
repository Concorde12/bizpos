/* Staff dashboard shell.
   Sections show only when the Admin gave the matching right (RBAC).
   "My Account" always shows the signed-in user's role, job title and rights. */
(function () {
  'use strict';

  var App = window.App;
  var t = App.t;

  var TITLES = {
    account: 'My Account',
    pos: 'Point of Sale',
    prices: 'Prices & Stock',
    products: 'Products & Services',
    categories: 'Categories',
    purchase: 'Record Purchase',
    transactions: 'Transactions',
    expense: 'Log Expense',
    shift: 'My Shift Today',
    reports: 'Reports',
    users: 'Users & Roles',
    audit: 'Audit Log',
    settings: 'Settings',
  };

  // RBAC: which section needs which permission. null = always available.
  var SECTION_PERMS = {
    pos: 'sales.create',
    prices: 'products.view',
    products: 'products.manage',
    categories: 'categories.manage',
    purchase: 'purchases.create',
    transactions: 'transactions.void',
    expense: 'expenses.create',
    shift: 'shift.view',
    reports: 'reports.view',
    users: 'users.manage',
    audit: 'audit.view',
    settings: 'settings.manage',
    account: null,
  };

  function allowedSections() {
    var list = Object.keys(SECTION_PERMS).filter(function (name) {
      var perm = SECTION_PERMS[name];
      return perm === null || App.can(perm);
    });
    // The management screen already shows prices and stock.
    if (list.indexOf('products') !== -1) {
      list = list.filter(function (name) { return name !== 'prices'; });
    }
    // Keep "Point of Sale" first when allowed, then the rest in nav order.
    return list;
  }

  function has(allowed, name) {
    return allowed.indexOf(name) !== -1;
  }

  var productState = { search: '', category: '', products: [], categories: [] };

  /* ---------------- Account: role and rights ---------------- */
  function renderAccount() {
    var body = document.getElementById('account-body');
    if (!body) return;
    var u = App.state.user || {};
    var roleLabel = t(u.role || 'Staff');
    var title = u.job_title || '';
    var details = Array.isArray(u.permission_details) ? u.permission_details : [];
    var perms = Array.isArray(u.permissions) ? u.permissions : [];

    var profile =
      '<div class="card">' +
        '<div class="card-header"><h3>' + App.esc(t('Profile')) + '</h3>' +
          '<span class="badge badge-info">' + App.esc(roleLabel) + '</span></div>' +
        '<div class="card-body">' +
          '<div class="kv">' +
            '<div>' + App.esc(t('Full name')) + '</div><div>' + App.esc(u.full_name || '-') + '</div>' +
            '<div>' + App.esc(t('Email')) + '</div><div>' + App.esc(u.email || '-') + '</div>' +
            '<div>' + App.esc(t('Role')) + '</div><div>' + App.esc(roleLabel) + '</div>' +
            '<div>' + App.esc(t('Job title')) + '</div><div>' + App.esc(title || '-') + '</div>' +
            '<div>' + App.esc(t('Status')) + '</div><div>' + App.esc(t(u.status || 'ACTIVE')) + '</div>' +
          '</div>' +
        '</div>' +
      '</div>';

    var rightsHtml;
    if (u.role === 'Admin' || (!details.length && perms.length >= 12)) {
      rightsHtml = '<div class="alert alert-info">' + App.esc(t('You have full access as Admin.')) + '</div>';
    } else if (!details.length && !perms.length) {
      rightsHtml = '<p class="empty">' + App.esc(t('No rights are assigned to your account yet. Ask an Admin.')) + '</p>';
    } else {
      var items = details.length
        ? details.map(function (p) { return { key: p.key, label: t(p.label) }; })
        : perms.map(function (key) { return { key: key, label: key }; });
      rightsHtml = '<ul class="rights-list">' + items.map(function (p) {
        return '<li><span class="rights-check" aria-hidden="true">&#10003;</span><span>' + App.esc(p.label) + '</span></li>';
      }).join('') + '</ul>';
    }

    var rights =
      '<div class="card mt">' +
        '<div class="card-header"><h3>' + App.esc(t('Your rights')) + '</h3>' +
          '<span class="badge">' + App.num(perms.length, 0) + '</span></div>' +
        '<div class="card-body">' +
          rightsHtml +
          '<p class="help">' + App.esc(t('These are the rights your Admin gave you. They apply as soon as an Admin saves them.')) + '</p>' +
          '<p class="help">' + App.esc(t('An Admin can change your role and rights at any time.')) + '</p>' +
        '</div>' +
      '</div>';

    body.innerHTML = profile + rights;
  }

  /* ---------------- Prices list (read-only) ---------------- */
  function availabilityBadge(p) {
    if (p.is_misc) return '<span class="badge badge-info">' + App.esc(t('Service / available')) + '</span>';
    if (p.current_stock <= 0) return '<span class="badge badge-danger">' + App.esc(t('Out of stock')) + '</span>';
    if (p.low_stock) return '<span class="badge badge-warn">' + App.esc(t('Low stock:')) + ' ' + App.num(p.current_stock, 0) + '</span>';
    return '<span class="badge badge-success">' + App.esc(t('In stock:')) + ' ' + App.num(p.current_stock, 0) + '</span>';
  }

  function renderPrices() {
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

  async function loadPrices() {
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
      renderPrices();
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
  var allowed = [];

  function showSection(name) {
    if (!TITLES[name] || allowed.indexOf(name) === -1) name = allowed[0] || 'account';
    document.querySelectorAll('.section').forEach(function (sec) {
      sec.classList.toggle('active', sec.id === 'section-' + name);
    });
    document.querySelectorAll('#staff-nav .nav-item').forEach(function (btn) {
      btn.classList.toggle('active', btn.getAttribute('data-section') === name);
    });
    var title = document.getElementById('topbar-title');
    if (title) title.textContent = t(TITLES[name]);
    closeSidebar();

    if (name === 'account') renderAccount();
    else if (name === 'pos' && App.POSInstance) App.POSInstance.refresh();
    else if (name === 'prices') loadPrices();
    else if (name === 'products' && App.AdminProducts) App.AdminProducts.refresh();
    else if (name === 'categories' && App.AdminCategories) App.AdminCategories.refresh();
    else if (name === 'purchase' && App.AdminPurchase) App.AdminPurchase.refresh();
    else if (name === 'transactions' && App.AdminTransactions) App.AdminTransactions.refresh();
    else if (name === 'shift') loadShift();
    else if (name === 'reports' && App.AdminReports) App.AdminReports.refresh();
    else if (name === 'users' && App.AdminUsers) App.AdminUsers.refresh();
    else if (name === 'audit' && App.AdminAudit) App.AdminAudit.refresh();
    else if (name === 'settings' && App.AdminSettings) App.AdminSettings.refresh();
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

    var me = App.state.user;
    var roleLabel = t(me.role || 'Staff');
    var myTitle = me.job_title || roleLabel;
    var chip = document.getElementById('user-chip');
    if (chip) chip.textContent = me.full_name + (me.job_title ? ' (' + me.job_title + ')' : '') + ' - ' + roleLabel;
    var roleFoot = document.getElementById('sidebar-role');
    if (roleFoot) roleFoot.textContent = me.job_title ? me.job_title + ' (' + roleLabel + ')' : roleLabel;
    var pill = document.getElementById('role-pill');
    if (pill) pill.textContent = myTitle;

    // RBAC: keep only the nav items and sections this account is allowed to use
    allowed = allowedSections();
    document.querySelectorAll('#staff-nav .nav-item').forEach(function (btn) {
      var sec = btn.getAttribute('data-section');
      if (allowed.indexOf(sec) === -1) {
        btn.remove();
        var section = document.getElementById('section-' + sec);
        if (section) section.remove();
      }
    });

    // Mount the parts this account can use
    if (has(allowed, 'pos')) {
      App.POSInstance = App.POS.mount(document.getElementById('pos-app'), {
        onSale: function () {
          productState.products = [];
        },
      });
    }
    if (has(allowed, 'expense')) {
      App.Expense.mount(document.getElementById('expense-form'), {
        onSaved: function () {
          var sec = document.getElementById('section-shift');
          if (sec && sec.classList.contains('active')) loadShift();
        },
      });
    }
    if (has(allowed, 'products') && App.AdminProducts) App.AdminProducts.init();
    if (has(allowed, 'categories') && App.AdminCategories) App.AdminCategories.init();
    if (has(allowed, 'purchase') && App.AdminPurchase) App.AdminPurchase.init();
    if (has(allowed, 'transactions') && App.AdminTransactions) App.AdminTransactions.init();
    if (has(allowed, 'reports') && App.AdminReports) App.AdminReports.init();
    if (has(allowed, 'users') && App.AdminUsers) App.AdminUsers.init();
    if (has(allowed, 'audit') && App.AdminAudit) App.AdminAudit.init();
    if (has(allowed, 'settings') && App.AdminSettings) App.AdminSettings.init();

    var nav = document.getElementById('staff-nav');
    if (nav) {
      nav.addEventListener('click', function (e) {
        var btn = e.target.closest('[data-section]');
        if (btn) showSection(btn.getAttribute('data-section'));
      });
    }

    var menuBtn = document.getElementById('menu-btn');
    if (menuBtn) menuBtn.addEventListener('click', openSidebar);
    var scrim = document.getElementById('sidebar-scrim');
    if (scrim) scrim.addEventListener('click', closeSidebar);

    var pricesRefresh = document.getElementById('sp-refresh');
    if (pricesRefresh) pricesRefresh.addEventListener('click', loadPrices);
    var spForm = document.getElementById('sp-filters');
    if (spForm) {
      spForm.addEventListener('submit', function (e) {
        e.preventDefault();
        productState.search = document.getElementById('sp-search').value.trim();
        productState.category = document.getElementById('sp-category').value;
        loadPrices();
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
    var accountPw = document.getElementById('account-pw-btn');
    if (accountPw) accountPw.addEventListener('click', App.changePasswordModal);

    // Default view: first allowed work section, or "My Account" when there is none.
    var first = allowed.filter(function (name) { return name !== 'account'; })[0] || 'account';
    showSection(first);
  }

  document.addEventListener('DOMContentLoaded', init);
})();
