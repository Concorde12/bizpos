/* Admin dashboard shell: session check, navigation, overview. */
(function () {
  'use strict';

  var App = window.App;
  var t = App.t;
  var overviewStale = false;

  var TITLES = {
    overview: 'Overview',
    pos: 'Point of Sale',
    transactions: 'Transactions',
    products: 'Products & Services',
    purchase: 'Record Purchase',
    expense: 'Log Expense',
    categories: 'Categories',
    approvals: 'Users & Roles',
    reports: 'Reports',
    audit: 'Audit Log',
    settings: 'Settings',
  };

  // Last loaded overview data, used by the KPI detail modals
  var last = { report: null, expenses: null };

  // Overview months picker: the Admin can tick one or many months.
  var monthState = { year: new Date().getFullYear(), selected: [] };
  var MONTH_NAMES = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];

  function pad2(n) { return n < 10 ? '0' + n : String(n); }
  function ymKey(year, monthIndex) { return year + '-' + pad2(monthIndex + 1); }

  function monthsCsv() {
    return monthState.selected.slice().sort().join(',');
  }

  function renderMonthPicker() {
    var yearSel = document.getElementById('ov-year');
    var grid = document.getElementById('ov-months');
    if (!yearSel || !grid) return;
    var now = new Date();
    var years = [];
    for (var y = now.getFullYear(); y >= now.getFullYear() - 4; y--) years.push(y);
    monthState.selected.forEach(function (key) {
      var yy = Number(key.slice(0, 4));
      if (years.indexOf(yy) === -1) years.push(yy);
    });
    years.sort(function (a, b) { return b - a; });
    yearSel.innerHTML = years.map(function (yr) {
      return '<option value="' + yr + '">' + yr + '</option>';
    }).join('');
    yearSel.value = String(monthState.year);
    grid.innerHTML = MONTH_NAMES.map(function (name, idx) {
      var key = ymKey(monthState.year, idx);
      var on = monthState.selected.indexOf(key) !== -1;
      return '<label class="month-chip' + (on ? ' on' : '') + '">' +
        '<input type="checkbox" data-month="' + key + '"' + (on ? ' checked' : '') + '>' +
        '<span>' + App.esc(t(name)) + '</span></label>';
    }).join('');
    var count = document.getElementById('ov-month-count');
    if (count) count.textContent = monthState.selected.length + ' ' + t('month(s)');
  }

  function initMonthPicker() {
    if (!monthState.selected.length) {
      var now = new Date();
      monthState.year = now.getFullYear();
      monthState.selected = [ymKey(now.getFullYear(), now.getMonth())];
    }
    renderMonthPicker();
  }

  function overviewQuery() {
    if (monthState.selected.length) {
      return 'months=' + encodeURIComponent(monthsCsv());
    }
    return 'period=monthly';
  }

  App.Admin = {
    currentSection: 'overview',
    markOverviewStale: function () { overviewStale = true; },
    refreshOverview: function () {
      overviewStale = false;
      if (App.Admin.currentSection === 'overview') loadOverview();
    },
  };

  function kpi(label, value, sub, cls, detailKey) {
    var inner =
      '<div class="label">' + App.esc(label) + '</div>' +
      '<div class="value' + (cls && cls !== 'primary' ? ' value ' + cls : '') + '">' + value + '</div>' +
      (sub ? '<div class="sub">' + sub + '</div>' : '') +
      (detailKey ? '<div class="stat-hint">' + App.esc(t('View details')) + ' &rsaquo;</div>' : '');
    if (detailKey) {
      return '<button type="button" class="stat stat-btn' + (cls === 'primary' ? ' primary' : '') + '" data-kpi="' + detailKey + '" aria-label="' + App.esc(label + ' - ' + t('View details')) + '">' + inner + '</button>';
    }
    return '<div class="stat' + (cls === 'primary' ? ' primary' : '') + '">' + inner + '</div>';
  }

  function kv(rows) {
    return '<div class="kv">' + rows.map(function (r) {
      return '<div>' + App.esc(r[0]) + '</div><div>' + r[1] + '</div>';
    }).join('') + '</div>';
  }

  function detailTable(headers, rows, emptyText) {
    if (!rows.length) return '<p class="empty">' + App.esc(emptyText) + '</p>';
    return '<div class="table-wrap"><table class="table"><thead><tr>' +
      headers.map(function (h, i) {
        return '<th' + (h.num ? ' class="num"' : '') + '>' + App.esc(h.label) + '</th>';
      }).join('') + '</tr></thead><tbody>' +
      rows.map(function (cells) {
        return '<tr>' + cells.map(function (c, i) {
          return '<td' + (headers[i] && headers[i].num ? ' class="num"' : '') + '>' + c + '</td>';
        }).join('') + '</tr>';
      }).join('') + '</tbody></table></div>';
  }

  function findKpi(key) { return document.querySelector('#ov-kpis [data-kpi="' + key + '"]'); }

  async function loadPeriodExpenses(report) {
    var key = monthState.selected.length ? 'm:' + monthsCsv() : 'r:' + report.from + ':' + report.to;
    if (last.expenses && last.expenses.key === key) return last.expenses;
    var params = new URLSearchParams();
    params.set('type', 'EXPENSE');
    params.set('status', 'active');
    params.set('limit', '50');
    if (monthState.selected.length) {
      params.set('months', monthsCsv());
    } else {
      params.set('from', report.from);
      params.set('to', report.to);
    }
    var data = await App.api('/transactions?' + params.toString());
    last.expenses = { key: key, rows: data.transactions || [] };
    return last.expenses;
  }

  async function showKpiDetail(key) {
    var report = last.report;
    if (!report) return;
    var s = report.summary;
    var title = '';
    var body = '';

    if (key === 'revenue') {
      title = t('Revenue details');
      body = kv([
        [t('Sales'), App.money(s.sales_total) + ' (' + App.num(s.counts.sales, 0) + ')'],
        [t('Refunds'), App.money(s.refunds_total) + ' (' + App.num(s.counts.refunds, 0) + ')'],
        [t('Total Revenue'), '<strong>' + App.money(s.total_revenue) + '</strong>'],
      ]) +
      '<div class="detail-section"><h4>' + App.esc(t('By payment method')) + '</h4>' +
        detailTable(
          [{ label: t('Method') }, { label: t('Sales'), num: true }, { label: t('Refunds'), num: true }],
          (report.by_payment_method || []).map(function (p) {
            return [App.esc(t(p.payment_method)), App.money(p.sales), App.money(p.refunds)];
          }),
          t('No activity in this period.')) + '</div>' +
      '<div class="detail-section"><h4>' + App.esc(t('Revenue by category')) + '</h4>' +
        detailTable(
          [{ label: t('Category') }, { label: t('Sales'), num: true }, { label: t('Refunds'), num: true }, { label: t('Revenue'), num: true }],
          (report.by_category || []).filter(function (c) { return Number(c.sales) > 0 || Number(c.refunds) > 0; }).map(function (c) {
            return [App.esc(c.category), App.money(c.sales), App.money(c.refunds), App.money(c.revenue)];
          }),
          t('No activity in this period.')) + '</div>' +
      '<p class="detail-note">' + App.esc(t('Total Revenue = Sales - Refunds.')) + '</p>';
    } else if (key === 'gross') {
      title = t('Gross profit details');
      body = kv([
        [t('Total Revenue'), App.money(s.total_revenue)],
        [t('COGS (cost of items sold)'), App.money(s.cogs)],
        [t('Gross Profit'), '<strong>' + App.money(s.gross_profit) + '</strong>'],
        [t('Gross Margin %'), App.num(s.gross_margin_percent, 1) + '%'],
      ]) +
      '<div class="detail-section"><h4>' + App.esc(t('Gross profit by category')) + '</h4>' +
        detailTable(
          [{ label: t('Category') }, { label: t('Revenue'), num: true }, { label: t('COGS'), num: true }, { label: t('Gross profit'), num: true }],
          (report.by_category || []).map(function (c) {
            return [App.esc(c.category), App.money(c.revenue), App.money(c.cogs), App.money(c.gross_profit)];
          }),
          t('No activity in this period.')) + '</div>' +
      '<p class="detail-note">' + App.esc(t('Gross Profit = Total Revenue - COGS.')) + '</p>';
    } else if (key === 'expenses') {
      title = t('Operating expenses details');
      var rows = [];
      try {
        rows = (await loadPeriodExpenses(report)).rows;
      } catch (err) {
        App.toast(err.message, 'error');
      }
      body = kv([
        [t('Operating Expenses'), '<strong>' + App.money(s.operating_expenses) + '</strong>'],
        [t('Expense records'), App.num(s.counts.expenses, 0)],
      ]) +
      '<div class="detail-section"><h4>' + App.esc(t('Expense list')) + '</h4>' +
        detailTable(
          [{ label: t('Date') }, { label: t('Description') }, { label: t('Category') }, { label: t('Payment') }, { label: t('Amount'), num: true }],
          rows.map(function (tx) {
            return [App.esc(App.fmtDate(tx.created_at)), App.esc(tx.item_or_service_name), App.esc(tx.category), App.esc(t(tx.payment_method)), App.money(tx.total_amount)];
          }),
          t('No expenses in this period.')) + '</div>' +
      '<p class="detail-note">' + App.esc(t('Expenses reduce your Net Profit and your Net Cash Flow in reports. Every expense is written to the ledger and the audit log.')) + '</p>';
    } else if (key === 'net') {
      title = t('Net profit details');
      body = kv([
        [t('Gross Profit'), App.money(s.gross_profit)],
        [t('Operating Expenses'), '- ' + App.money(s.operating_expenses)],
        [t('Net Profit / Loss'), '<strong class="' + (s.net_profit >= 0 ? 'value pos' : 'value neg') + '">' + App.money(s.net_profit) + '</strong>'],
        [t('Net Margin %'), App.num(s.net_margin_percent, 1) + '%'],
      ]) +
      '<div class="detail-section"><h4>' + App.esc(t('Net profit by category')) + '</h4>' +
        detailTable(
          [{ label: t('Category') }, { label: t('Gross profit'), num: true }, { label: t('Expenses'), num: true }, { label: t('Net'), num: true }],
          (report.by_category || []).map(function (c) {
            return [App.esc(c.category), App.money(c.gross_profit), App.money(c.expenses), App.money(c.net_profit)];
          }),
          t('No activity in this period.')) + '</div>' +
      '<p class="detail-note">' + App.esc(t('Net Profit = Gross Profit - Operating Expenses.')) + '</p>';
    } else if (key === 'cashflow') {
      title = t('Net cash flow details');
      body = kv([
        [t('Money In (Sales)'), App.money(s.money_in)],
        [t('Purchases'), App.money(s.purchases_total)],
        [t('Operating Expenses'), App.money(s.operating_expenses)],
        [t('Refunds'), App.money(s.refunds_total)],
        [t('Money Out (Purchases + Expenses + Refunds)'), '- ' + App.money(s.money_out)],
        [t('Net Cash Flow'), '<strong class="' + (s.net_cash_flow >= 0 ? 'value pos' : 'value neg') + '">' + App.money(s.net_cash_flow) + '</strong>'],
      ]) +
      '<div class="detail-section"><h4>' + App.esc(t('Net cash flow by payment method')) + '</h4>' +
        detailTable(
          [{ label: t('Method') }, { label: t('Sales'), num: true }, { label: t('Refunds'), num: true }, { label: t('Purchases'), num: true }, { label: t('Expenses'), num: true }, { label: t('Net cash flow'), num: true }],
          (report.by_payment_method || []).map(function (p) {
            return [App.esc(t(p.payment_method)), App.money(p.sales), App.money(p.refunds), App.money(p.purchases), App.money(p.expenses), App.money(p.net_cash_flow)];
          }),
          t('No activity in this period.')) + '</div>' +
      '<p class="detail-note">' + App.esc(t('Net Cash Flow = Sales - (Purchases + Expenses + Refunds).')) + '</p>';
    } else {
      return;
    }

    App.infoModal({
      title: title + ' - ' + report.label,
      wide: true,
      bodyHtml: body +
        '<p class="detail-note">' + App.esc(t('Period')) + ': ' + App.esc(report.from) + ' - ' + App.esc(report.to) + '</p>',
    });
  }

  async function loadOverview() {
    overviewStale = false;
    try {
      var results = await Promise.all([
        App.api('/reports/summary?' + overviewQuery()),
        App.api('/products?low_stock=true'),
        App.api('/users?status=PENDING'),
        App.api('/transactions?limit=8'),
      ]);
      var report = results[0].report;
      last.report = report;
      last.expenses = null;
      var lowStock = results[1].products || [];
      var pending = results[2].users || [];
      var recent = results[3].transactions || [];
      var s = report.summary;

      var rangeEl = document.getElementById('ov-range');
      if (rangeEl) rangeEl.textContent = report.label + ' (' + report.from + ' ' + t('to') + ' ' + report.to + ')';

      var kpis = document.getElementById('ov-kpis');
      if (kpis) {
        kpis.innerHTML =
          kpi(t('Revenue'), App.money(s.total_revenue), App.esc(t('Sales')) + ' ' + App.money(s.sales_total) + ' - ' + App.esc(t('Refunds')) + ' ' + App.money(s.refunds_total), 'primary', 'revenue') +
          kpi(t('Gross Profit'), App.money(s.gross_profit), App.esc(t('Margin')) + ' ' + App.num(s.gross_margin_percent, 1) + '%', s.gross_profit >= 0 ? 'pos' : 'neg', 'gross') +
          kpi(t('Operating Expenses'), App.money(s.operating_expenses), App.num(s.counts.expenses, 0) + ' ' + App.esc(t('expense record(s)')), '', 'expenses') +
          kpi(t('Net Profit / Loss'), App.money(s.net_profit), App.esc(t('Margin')) + ' ' + App.num(s.net_margin_percent, 1) + '%', s.net_profit >= 0 ? 'pos' : 'neg', 'net') +
          kpi(t('Net Cash Flow'), App.money(s.net_cash_flow), App.esc(t('In')) + ' ' + App.money(s.money_in) + ' - ' + App.esc(t('Out')) + ' ' + App.money(s.money_out), s.net_cash_flow >= 0 ? 'pos' : 'neg', 'cashflow');
      }

      var lowCount = document.getElementById('ov-low-count');
      if (lowCount) lowCount.textContent = lowStock.length;
      var lowBody = document.getElementById('ov-low-stock');
      if (lowBody) {
        lowBody.innerHTML = lowStock.length
          ? '<div class="notice-list">' + lowStock.map(function (p) {
              return '<div class="notice-item"><div><strong>' + App.esc(p.name) + '</strong> <span class="muted small">(' + App.esc(p.sku_or_id) + ')</span></div>' +
                '<span class="badge ' + (p.current_stock <= 0 ? 'badge-danger' : 'badge-warn') + '">' + App.num(p.current_stock, 0) + ' ' + App.esc(t('left / min')) + ' ' + App.num(p.min_stock_threshold, 0) + '</span></div>';
            }).join('') + '</div>'
          : '<p class="empty">' + App.esc(t('All stocked items are above their low-stock threshold.')) + '</p>';
      }

      var pendingCount = document.getElementById('ov-pending-count');
      if (pendingCount) pendingCount.textContent = pending.length;
      var pendingBody = document.getElementById('ov-pending');
      if (pendingBody) {
        pendingBody.innerHTML = pending.length
          ? '<div class="notice-list">' + pending.map(function (u) {
              return '<div class="notice-item"><div><strong>' + App.esc(u.full_name) + '</strong><div class="muted small">' + App.esc(u.email) + ' - ' + App.esc(App.fmtDate(u.created_at)) + '</div></div>' +
                '<span class="badge badge-warn">' + App.esc(t('PENDING')) + '</span></div>';
            }).join('') + '</div>'
          : '<p class="empty">' + App.esc(t('No accounts are waiting for approval.')) + '</p>';
      }

      if (App.AdminUsers && App.AdminUsers.updateBadge) App.AdminUsers.updateBadge(pending.length);

      var recentBody = document.querySelector('#ov-recent tbody');
      if (recentBody) {
        recentBody.innerHTML = recent.length
          ? recent.map(function (tx) {
              return '<tr' + (tx.is_voided ? ' class="voided"' : '') + '>' +
                '<td class="nowrap">' + App.esc(App.fmtDateTime(tx.created_at)) + '</td>' +
                '<td><span class="badge">' + App.esc(t(tx.type)) + '</span></td>' +
                '<td class="wrap">' + App.esc(tx.item_or_service_name) + '</td>' +
                '<td class="num">' + App.money(tx.total_amount) + '</td>' +
                '<td>' + App.esc(t(tx.payment_method)) + '</td>' +
                '<td class="wrap small">' + App.esc(tx.created_by_name || '-') + '</td>' +
                '<td>' + (tx.is_voided ? '<span class="badge badge-danger">' + App.esc(t('VOIDED')) + '</span>' : '<span class="badge badge-success">' + App.esc(t('ACTIVE')) + '</span>') + '</td>' +
              '</tr>';
            }).join('')
          : '<tr><td colspan="7" class="empty">' + App.esc(t('No transactions yet.')) + '</td></tr>';
      }
    } catch (err) {
      App.toast(err.message, 'error');
    }
  }

  function showSection(name) {
    if (!TITLES[name]) name = 'overview';
    App.Admin.currentSection = name;
    document.querySelectorAll('.section').forEach(function (sec) {
      sec.classList.toggle('active', sec.id === 'section-' + name);
    });
    document.querySelectorAll('#admin-nav .nav-item').forEach(function (btn) {
      btn.classList.toggle('active', btn.getAttribute('data-section') === name);
    });
    var title = document.getElementById('topbar-title');
    if (title) title.textContent = t(TITLES[name]);
    closeSidebar();

    if (name === 'overview') loadOverview();
    else if (name === 'pos' && App.POSInstance) App.POSInstance.refresh();
    else if (name === 'transactions' && App.AdminTransactions) App.AdminTransactions.refresh();
    else if (name === 'products' && App.AdminProducts) App.AdminProducts.refresh();
    else if (name === 'purchase' && App.AdminPurchase) App.AdminPurchase.refresh();
    else if (name === 'categories' && App.AdminCategories) App.AdminCategories.refresh();
    else if (name === 'approvals' && App.AdminUsers) App.AdminUsers.refresh();
    else if (name === 'reports' && App.AdminReports) App.AdminReports.refresh();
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
      if (!data.user || data.user.role !== 'Admin') {
        window.location.replace('/staff.html');
        return;
      }
      App.state.user = data.user;
    } catch (err) {
      if (err.code !== 'ACCOUNT_PENDING') {
        window.location.replace('/');
      }
      return;
    }

    var myTitle = App.state.user.job_title || t('Admin');
    var chip = document.getElementById('user-chip');
    if (chip) chip.textContent = App.state.user.full_name + ' - ' + myTitle;
    var roleEl = document.getElementById('sidebar-role');
    if (roleEl) roleEl.textContent = myTitle;

    // Components
    App.POSInstance = App.POS.mount(document.getElementById('pos-app'), {
      onSale: function () {
        overviewStale = true;
        if (App.Admin.currentSection === 'transactions') App.AdminTransactions.refresh();
        if (App.Admin.currentSection === 'purchase') App.AdminPurchase.refresh();
      },
    });
    App.Expense.mount(document.getElementById('expense-form'), {
      onSaved: function () {
        overviewStale = true;
        if (App.Admin.currentSection === 'transactions') App.AdminTransactions.refresh();
      },
    });
    App.AdminUsers.init();
    App.AdminProducts.init();
    App.AdminCategories.init();
    App.AdminTransactions.init();
    App.AdminPurchase.init();
    App.AdminReports.init();
    App.AdminAudit.init();
    App.AdminSettings.init();

    // Navigation
    var nav = document.getElementById('admin-nav');
    if (nav) {
      nav.addEventListener('click', function (e) {
        var btn = e.target.closest('[data-section]');
        if (btn) showSection(btn.getAttribute('data-section'));
      });
    }
    document.querySelectorAll('[data-goto]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        showSection(btn.getAttribute('data-goto'));
      });
    });

    // KPI cards open the detail viewer
    var kpiGrid = document.getElementById('ov-kpis');
    if (kpiGrid) {
      kpiGrid.addEventListener('click', function (e) {
        var card = e.target.closest('[data-kpi]');
        if (card) showKpiDetail(card.getAttribute('data-kpi'));
      });
    }

    var menuBtn = document.getElementById('menu-btn');
    if (menuBtn) menuBtn.addEventListener('click', openSidebar);
    var scrim = document.getElementById('sidebar-scrim');
    if (scrim) scrim.addEventListener('click', closeSidebar);

    var refreshBtn = document.getElementById('ov-refresh');
    if (refreshBtn) refreshBtn.addEventListener('click', loadOverview);

    // Overview month picker (multi-select)
    initMonthPicker();
    var yearSel = document.getElementById('ov-year');
    if (yearSel) {
      yearSel.addEventListener('change', function () {
        monthState.year = Number(yearSel.value);
        renderMonthPicker();
      });
    }
    var monthGrid = document.getElementById('ov-months');
    if (monthGrid) {
      monthGrid.addEventListener('change', function (e) {
        if (!e.target.matches('[data-month]')) return;
        var key = e.target.getAttribute('data-month');
        var idx = monthState.selected.indexOf(key);
        if (e.target.checked && idx === -1) {
          monthState.selected.push(key);
        } else if (!e.target.checked && idx !== -1) {
          if (monthState.selected.length === 1) {
            e.target.checked = true;
            App.toast(t('Pick at least one month.'), 'warn');
            return;
          }
          monthState.selected.splice(idx, 1);
        }
        monthState.selected.sort();
        renderMonthPicker();
        loadOverview();
      });
    }
    var thisMonthBtn = document.getElementById('ov-this-month');
    if (thisMonthBtn) {
      thisMonthBtn.addEventListener('click', function () {
        var now = new Date();
        monthState.year = now.getFullYear();
        monthState.selected = [ymKey(now.getFullYear(), now.getMonth())];
        renderMonthPicker();
        loadOverview();
      });
    }
    var allYearBtn = document.getElementById('ov-all-year');
    if (allYearBtn) {
      allYearBtn.addEventListener('click', function () {
        monthState.selected = MONTH_NAMES.map(function (_, idx) { return ymKey(monthState.year, idx); });
        renderMonthPicker();
        loadOverview();
      });
    }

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

    await loadOverview();
    if (overviewStale) loadOverview();
  }

  document.addEventListener('DOMContentLoaded', init);
})();
