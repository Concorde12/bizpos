/* Admin: financial reports (weekly, monthly, yearly, custom), CSV/PDF export, print. */
(function () {
  'use strict';

  var App = window.App;
  var t = App.t;
  var state = { period: 'monthly', date: '', from: '', to: '', report: null, loaded: false };

  function pad(n) { return n < 10 ? '0' + n : String(n); }
  function localToday() {
    var d = new Date();
    return d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate());
  }

  function buildQuery() {
    var params = new URLSearchParams();
    params.set('period', state.period);
    if (state.period === 'custom') {
      if (state.from) params.set('from', state.from);
      if (state.to) params.set('to', state.to);
    } else if (state.date) {
      params.set('date', state.date);
    }
    return params;
  }

  function updateExportLink() {
    var link = document.getElementById('rep-export');
    var typeSelect = document.getElementById('rep-export-type');
    if (link && typeSelect) {
      var params = buildQuery();
      params.set('type', typeSelect.value);
      link.setAttribute('href', '/api/reports/export?' + params.toString());
    }
    var pdf = document.getElementById('rep-pdf');
    if (pdf) {
      var pdfParams = buildQuery();
      pdfParams.set('lang', App.lang || 'en');
      pdf.setAttribute('href', '/api/reports/pdf?' + pdfParams.toString());
    }
  }

  function kpi(label, value, sub, cls) {
    return '<div class="stat' + (cls === 'primary' ? ' primary' : '') + '">' +
      '<div class="label">' + App.esc(label) + '</div>' +
      '<div class="value' + (cls === 'primary' ? '' : cls ? ' value ' + cls : '') + '">' + value + '</div>' +
      (sub ? '<div class="sub">' + sub + '</div>' : '') +
      '</div>';
  }

  function render() {
    var r = state.report;
    if (!r) return;
    var s = r.summary;

    var label = document.getElementById('rep-label');
    if (label) {
      label.textContent = r.label + '  |  ' + r.from + ' ' + t('to') + ' ' + r.to + '  |  ' + t('Timezone') + ': ' + r.timezone + '  |  ' + t('Generated') + ': ' + App.fmtDateTime(r.generated_at);
    }

    var kpis = document.getElementById('rep-kpis');
    if (kpis) {
      kpis.innerHTML =
        kpi(t('Total Revenue'), App.money(s.total_revenue), App.esc(t('Sales')) + ' ' + App.money(s.sales_total) + ' - ' + App.esc(t('Refunds')) + ' ' + App.money(s.refunds_total), 'primary') +
        kpi(t('Total Sales'), App.money(s.sales_total), App.num(s.counts.sales, 0) + ' ' + App.esc(t('sale(s)')) + (s.units_sold !== undefined ? '  |  ' + App.num(s.units_sold, 0) + ' ' + App.esc(t('item(s) sold')) : '')) +
        kpi(t('Total Purchases'), App.money(s.purchases_total), App.num(s.counts.purchases, 0) + ' ' + App.esc(t('purchase(s)')) + (s.units_purchased !== undefined ? '  |  ' + App.num(s.units_purchased, 0) + ' ' + App.esc(t('item(s) purchased')) : '')) +
        kpi(t('COGS'), App.money(s.cogs), App.esc(t('Cost of items sold (net of refunds)'))) +
        kpi(t('Gross Profit'), App.money(s.gross_profit), App.esc(t('Gross margin')) + ' ' + App.num(s.gross_margin_percent, 1) + '%', s.gross_profit >= 0 ? 'pos' : 'neg') +
        kpi(t('Operating Expenses'), App.money(s.operating_expenses), App.num(s.counts.expenses, 0) + ' ' + App.esc(t('expense record(s)'))) +
        kpi(t('Net Profit / Loss'), App.money(s.net_profit), App.esc(t('Net margin')) + ' ' + App.num(s.net_margin_percent, 1) + '%', s.net_profit >= 0 ? 'pos' : 'neg') +
        kpi(t('Net Cash Flow'), App.money(s.net_cash_flow), App.esc(t('In')) + ' ' + App.money(s.money_in) + ' - ' + App.esc(t('Out')) + ' ' + App.money(s.money_out), s.net_cash_flow >= 0 ? 'pos' : 'neg');
    }

    var catBody = document.querySelector('#rep-category tbody');
    if (catBody) {
      catBody.innerHTML = r.by_category.length
        ? r.by_category.map(function (c) {
            return '<tr>' +
              '<td class="wrap"><strong>' + App.esc(c.category) + '</strong></td>' +
              '<td class="num">' + App.money(c.revenue) + '</td>' +
              '<td class="num">' + App.money(c.cogs) + '</td>' +
              '<td class="num">' + App.money(c.gross_profit) + '</td>' +
              '<td class="num">' + App.money(c.expenses) + '</td>' +
              '<td class="num ' + (c.net_profit >= 0 ? 'value pos' : 'value neg') + '">' + App.money(c.net_profit) + '</td>' +
            '</tr>';
          }).join('')
        : '<tr><td colspan="6" class="empty">' + App.esc(t('No activity in this period.')) + '</td></tr>';
    }

    var payBody = document.querySelector('#rep-payment tbody');
    if (payBody) {
      payBody.innerHTML = r.by_payment_method.length
        ? r.by_payment_method.map(function (p) {
            return '<tr>' +
              '<td><strong>' + App.esc(t(p.payment_method)) + '</strong></td>' +
              '<td class="num">' + App.money(p.sales) + '</td>' +
              '<td class="num">' + App.money(p.refunds) + '</td>' +
              '<td class="num">' + App.money(p.purchases) + '</td>' +
              '<td class="num">' + App.money(p.expenses) + '</td>' +
              '<td class="num ' + (p.net_cash_flow >= 0 ? 'value pos' : 'value neg') + '">' + App.money(p.net_cash_flow) + '</td>' +
            '</tr>';
          }).join('')
        : '<tr><td colspan="6" class="empty">' + App.esc(t('No activity in this period.')) + '</td></tr>';
    }

    var dailyBody = document.querySelector('#rep-daily tbody');
    if (dailyBody) {
      dailyBody.innerHTML = r.daily.length
        ? r.daily.map(function (d) {
            return '<tr>' +
              '<td class="nowrap">' + App.esc(d.date) + '</td>' +
              '<td class="num">' + App.money(d.sales) + '</td>' +
              '<td class="num">' + App.money(d.refunds) + '</td>' +
              '<td class="num">' + App.money(d.purchases) + '</td>' +
              '<td class="num">' + App.money(d.expenses) + '</td>' +
              '<td class="num">' + App.money(d.revenue) + '</td>' +
              '<td class="num ' + (d.net_cash_flow >= 0 ? 'value pos' : 'value neg') + '">' + App.money(d.net_cash_flow) + '</td>' +
            '</tr>';
          }).join('')
        : '<tr><td colspan="7" class="empty">' + App.esc(t('No daily activity in this period.')) + '</td></tr>';
    }

    var bars = document.getElementById('rep-bars');
    if (bars) {
      if (!r.daily.length) {
        bars.innerHTML = '<p class="empty">' + App.esc(t('No daily activity to chart.')) + '</p>';
      } else {
        var max = r.daily.reduce(function (m, d) { return Math.max(m, d.revenue, 0); }, 0);
        bars.innerHTML = r.daily.map(function (d) {
          return '<div class="bar-col" title="' + App.esc(d.date + ': ' + t('Revenue') + ' ' + App.money(d.revenue)) + '">' +
            '<div class="bar" data-value="' + d.revenue + '"></div>' +
            '<div class="bar-label">' + App.esc(d.date.slice(5)) + '</div>' +
          '</div>';
        }).join('');
        bars.querySelectorAll('.bar').forEach(function (bar) {
          var value = Number(bar.getAttribute('data-value'));
          var pct = max > 0 && value > 0 ? Math.max(3, Math.round((value / max) * 100)) : 2;
          bar.style.height = pct + '%';
        });
      }
    }
  }

  async function load() {
    try {
      var query = buildQuery().toString();
      var data = await App.api('/reports/summary?' + query);
      state.report = data.report;
      state.loaded = true;
      render();
      updateExportLink();
    } catch (err) {
      App.toast(err.message, 'error');
      var label = document.getElementById('rep-label');
      if (label) label.textContent = err.message;
    }
  }

  function syncInputs() {
    document.querySelectorAll('#rep-period-tabs .tab').forEach(function (tab) {
      tab.classList.toggle('active', tab.getAttribute('data-period') === state.period);
    });
    var isCustom = state.period === 'custom';
    document.getElementById('rep-date-wrap').classList.toggle('hidden', isCustom);
    document.getElementById('rep-from-wrap').classList.toggle('hidden', !isCustom);
    document.getElementById('rep-to-wrap').classList.toggle('hidden', !isCustom);
  }

  function reportPrintHtml(r) {
    var s = r.summary;
    var rows = function (items, cols) {
      if (!items.length) return '<tr><td colspan="' + (cols.length + 1) + '">' + App.esc(t('No records')) + '</td></tr>';
      return items.map(function (item) {
        var labelText = item.category || item.payment_method || item.date;
        if (item.payment_method) labelText = t(labelText);
        return '<tr><td>' + App.esc(labelText) + '</td>' +
          cols.map(function (c) { return '<td class="num">' + App.money(item[c]) + '</td>'; }).join('') + '</tr>';
      }).join('');
    };
    return '<div class="print-report">' +
      '<div class="pr-head"><div><h1>' + App.esc(App.state.config.business_name) + '</h1><div>' + App.esc(t('Financial Report')) + ' - ' + App.esc(r.label) + '</div></div>' +
      '<div>' + App.esc(t('Period')) + ': ' + App.esc(r.from) + ' ' + App.esc(t('to')) + ' ' + App.esc(r.to) + '<br>' + App.esc(t('Generated')) + ': ' + App.esc(App.fmtDateTime(r.generated_at)) + '</div></div>' +
      '<h2>' + App.esc(t('Summary')) + '</h2><div class="pr-kpis">' +
        '<div class="pr-kpi">' + App.esc(t('Total Revenue')) + '<b>' + App.money(s.total_revenue) + '</b></div>' +
        '<div class="pr-kpi">' + App.esc(t('COGS')) + '<b>' + App.money(s.cogs) + '</b></div>' +
        '<div class="pr-kpi">' + App.esc(t('Gross Profit')) + '<b>' + App.money(s.gross_profit) + '</b> (' + App.num(s.gross_margin_percent, 1) + '%)</div>' +
        '<div class="pr-kpi">' + App.esc(t('Operating Expenses')) + '<b>' + App.money(s.operating_expenses) + '</b></div>' +
        '<div class="pr-kpi">' + App.esc(t('Net Profit / Loss')) + '<b>' + App.money(s.net_profit) + '</b></div>' +
        '<div class="pr-kpi">' + App.esc(t('Net Cash Flow')) + '<b>' + App.money(s.net_cash_flow) + '</b></div>' +
      '</div>' +
      '<h2>' + App.esc(t('Breakdown by category')) + '</h2><table><thead><tr><th>' + App.esc(t('Category')) + '</th><th class="num">' + App.esc(t('Revenue')) + '</th><th class="num">' + App.esc(t('COGS')) + '</th><th class="num">' + App.esc(t('Gross Profit')) + '</th><th class="num">' + App.esc(t('Expenses')) + '</th><th class="num">' + App.esc(t('Net Profit')) + '</th></tr></thead>' +
      '<tbody>' + rows(r.by_category, ['revenue', 'cogs', 'gross_profit', 'expenses', 'net_profit']) + '</tbody></table>' +
      '<h2>' + App.esc(t('Breakdown by payment method')) + '</h2><table><thead><tr><th>' + App.esc(t('Method')) + '</th><th class="num">' + App.esc(t('Sales')) + '</th><th class="num">' + App.esc(t('Refunds')) + '</th><th class="num">' + App.esc(t('Purchases')) + '</th><th class="num">' + App.esc(t('Expenses')) + '</th><th class="num">' + App.esc(t('Net Cash Flow')) + '</th></tr></thead>' +
      '<tbody>' + rows(r.by_payment_method, ['sales', 'refunds', 'purchases', 'expenses', 'net_cash_flow']) + '</tbody></table>' +
      '<h2>' + App.esc(t('Daily totals')) + '</h2><table><thead><tr><th>' + App.esc(t('Date')) + '</th><th class="num">' + App.esc(t('Sales')) + '</th><th class="num">' + App.esc(t('Refunds')) + '</th><th class="num">' + App.esc(t('Purchases')) + '</th><th class="num">' + App.esc(t('Expenses')) + '</th><th class="num">' + App.esc(t('Revenue')) + '</th><th class="num">' + App.esc(t('Net Cash Flow')) + '</th></tr></thead>' +
      '<tbody>' + rows(r.daily, ['sales', 'refunds', 'purchases', 'expenses', 'revenue', 'net_cash_flow']) + '</tbody></table>' +
    '</div>';
  }

  function bind() {
    var dateInput = document.getElementById('rep-date');
    var fromInput = document.getElementById('rep-from');
    var toInput = document.getElementById('rep-to');
    state.date = state.date || localToday();
    state.from = state.from || state.date;
    state.to = state.to || state.date;
    if (dateInput) dateInput.value = state.date;
    if (fromInput) fromInput.value = state.from;
    if (toInput) toInput.value = state.to;
    syncInputs();

    var tabs = document.getElementById('rep-period-tabs');
    if (tabs) {
      tabs.addEventListener('click', function (e) {
        var tab = e.target.closest('.tab');
        if (!tab) return;
        state.period = tab.getAttribute('data-period');
        syncInputs();
        updateExportLink();
        load();
      });
    }

    var form = document.getElementById('rep-form');
    if (form) {
      form.addEventListener('submit', function (e) {
        e.preventDefault();
        state.date = dateInput ? dateInput.value : '';
        state.from = fromInput ? fromInput.value : '';
        state.to = toInput ? toInput.value : '';
        if (!state.date && state.period !== 'custom') {
          App.toast(t('Pick a reference date.'), 'warn');
          return;
        }
        if (state.period === 'custom' && (!state.from || !state.to)) {
          App.toast(t('Pick both a from date and a to date.'), 'warn');
          return;
        }
        load();
      });
    }

    var typeSelect = document.getElementById('rep-export-type');
    if (typeSelect) typeSelect.addEventListener('change', updateExportLink);

    var printBtn = document.getElementById('rep-print');
    if (printBtn) {
      printBtn.addEventListener('click', function () {
        if (!state.report) {
          App.toast(t('Load a report first.'), 'warn');
          return;
        }
        App.printHtml(reportPrintHtml(state.report));
      });
    }
  }

  App.AdminReports = {
    init: bind,
    refresh: function () {
      if (!state.loaded) return load();
      return load();
    },
  };
})();
