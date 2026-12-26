/* Admin: audit log viewer. The log is append-only; there are no edit or delete actions. */
(function () {
  'use strict';

  var App = window.App;
  var t = App.t;
  var state = { page: 1, limit: 25, totalPages: 1, total: 0 };

  function tbody() { return document.querySelector('#audit-table tbody'); }

  function filters() {
    return {
      action: document.getElementById('audit-action').value,
      from: document.getElementById('audit-from').value,
      to: document.getElementById('audit-to').value,
    };
  }

  function render(rows) {
    if (!rows.length) {
      tbody().innerHTML = '<tr><td colspan="7" class="empty">' + App.esc(t('No audit records match these filters.')) + '</td></tr>';
    } else {
      tbody().innerHTML = rows.map(function (log) {
        return '<tr>' +
          '<td class="nowrap">' + App.esc(App.fmtDateTime(log.created_at)) + '</td>' +
          '<td class="wrap small"><strong>' + App.esc(log.user_name || t('System')) + '</strong>' + (log.user_email ? '<div class="muted">' + App.esc(log.user_email) + '</div>' : '') + '</td>' +
          '<td><span class="badge badge-info">' + App.esc(log.action) + '</span></td>' +
          '<td class="small nowrap">' + (log.target_table ? App.esc(log.target_table) : '-') + (log.target_id ? '<div class="muted mono">#' + App.esc(log.target_id.length > 16 ? log.target_id.slice(0, 16) + '...' : log.target_id) + '</div>' : '') + '</td>' +
          '<td>' + App.jsonBlock(log.old_value) + '</td>' +
          '<td>' + App.jsonBlock(log.new_value) + '</td>' +
          '<td class="small muted">' + (log.ip_address ? App.esc(log.ip_address) : '-') + '</td>' +
        '</tr>';
      }).join('');
    }
    var info = document.getElementById('audit-page-info');
    if (info) info.textContent = t('Page {page} of {pages} ({total} records)', { page: state.page, pages: state.totalPages, total: state.total });
    var prev = document.getElementById('audit-prev');
    var next = document.getElementById('audit-next');
    if (prev) prev.disabled = state.page <= 1;
    if (next) next.disabled = state.page >= state.totalPages;
  }

  async function load() {
    try {
      var f = filters();
      var params = ['page=' + state.page, 'limit=' + state.limit];
      if (f.action) params.push('action=' + encodeURIComponent(f.action));
      if (f.from) params.push('from=' + encodeURIComponent(f.from));
      if (f.to) params.push('to=' + encodeURIComponent(f.to));
      var data = await App.api('/audit-logs?' + params.join('&'));
      state.total = data.pagination.total;
      state.totalPages = data.pagination.total_pages;
      if (state.page > state.totalPages) {
        state.page = state.totalPages;
        return load();
      }
      render(data.logs || []);
    } catch (err) {
      tbody().innerHTML = '<tr><td colspan="7" class="empty">' + App.esc(err.message) + '</td></tr>';
    }
  }

  function bind() {
    var form = document.getElementById('audit-filters');
    if (form) {
      form.addEventListener('submit', function (e) {
        e.preventDefault();
        state.page = 1;
        load();
      });
    }
    var prev = document.getElementById('audit-prev');
    if (prev) prev.addEventListener('click', function () {
      if (state.page > 1) { state.page -= 1; load(); }
    });
    var next = document.getElementById('audit-next');
    if (next) next.addEventListener('click', function () {
      if (state.page < state.totalPages) { state.page += 1; load(); }
    });
  }

  App.AdminAudit = { init: bind, refresh: load };
})();
