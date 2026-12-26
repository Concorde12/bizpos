/* Admin: user approvals, job titles, and RBAC permissions. Only Admins can open this section. */
(function () {
  'use strict';

  var App = window.App;
  var t = App.t;
  var state = { status: 'PENDING', users: [], permissions: [], jobTitles: [] };

  function tbody() { return document.querySelector('#users-table tbody'); }
  function titleEl() { return document.getElementById('users-title'); }

  function statusBadge(status) {
    if (status === 'ACTIVE') return '<span class="badge badge-success">' + App.esc(t('ACTIVE')) + '</span>';
    if (status === 'PENDING') return '<span class="badge badge-warn">' + App.esc(t('PENDING')) + '</span>';
    return '<span class="badge badge-danger">' + App.esc(t('REJECTED')) + '</span>';
  }

  function infoText(u) {
    if (u.status === 'ACTIVE') {
      return (u.approved_by_name ? App.esc(t('Approved by')) + ' ' + App.esc(u.approved_by_name) : App.esc(t('Active'))) + (u.approved_at ? ' ' + App.esc(t('on')) + ' ' + App.esc(App.fmtDate(u.approved_at)) : '');
    }
    if (u.status === 'REJECTED') {
      return (u.rejection_reason ? App.esc(t('Reason:')) + ' ' + App.esc(u.rejection_reason) : App.esc(t('Rejected'))) + (u.rejected_at ? ' (' + App.esc(App.fmtDate(u.rejected_at)) + ')' : '');
    }
    return App.esc(t('Waits for Admin review'));
  }

  function permLabel(key) {
    var found = state.permissions.find(function (p) { return p.key === key; });
    return found ? t(found.label) : key;
  }

  function permsCell(u) {
    if (u.role === 'Admin') return '<span class="badge badge-info">' + App.esc(t('Full access')) + '</span>';
    var perms = u.permissions || [];
    if (!perms.length) return '<span class="muted small">' + App.esc(t('No permissions')) + '</span>';
    return '<div class="perm-tags">' + perms.map(function (p) {
      return '<span class="badge" title="' + App.esc(permLabel(p)) + '">' + App.esc(p.replace(/\.(create|view|manage|void)$/, '')) + '</span>';
    }).join('') + '</div>';
  }

  function render() {
    var me = App.state.user ? App.state.user.id : null;
    if (!state.users.length) {
      tbody().innerHTML = '<tr><td colspan="7" class="empty">' + App.esc(t('No accounts in this list.')) + '</td></tr>';
      return;
    }
    tbody().innerHTML = state.users.map(function (u) {
      var isSelf = u.id === me;
      var actions = '';
      if (!isSelf && u.status !== 'ACTIVE') {
        actions =
          '<div class="btn-row">' +
            '<button type="button" class="btn btn-primary btn-sm" data-action="approve" data-id="' + u.id + '">' + App.esc(t('Approve')) + '</button>' +
            (u.status === 'PENDING' ? '<button type="button" class="btn btn-danger btn-sm" data-action="reject" data-id="' + u.id + '">' + App.esc(t('Reject')) + '</button>' : '') +
          '</div>';
      } else if (u.status === 'ACTIVE') {
        actions = '<div class="btn-row"><button type="button" class="btn btn-secondary btn-sm" data-action="edit" data-id="' + u.id + '">' + App.esc(t('Edit title & access')) + '</button></div>' +
          (isSelf ? '<div class="muted small mt-sm">' + App.esc(t('This is you')) + '</div>' : '');
      }
      return '<tr>' +
        '<td class="wrap"><strong>' + App.esc(u.full_name) + '</strong><div class="small muted">' + App.esc(u.email) + '</div></td>' +
        '<td class="wrap">' + (u.job_title ? App.esc(u.job_title) : '<span class="muted">-</span>') + '</td>' +
        '<td>' + statusBadge(u.status) + '</td>' +
        '<td>' + (u.role ? '<span class="badge badge-info">' + App.esc(t(u.role)) + '</span>' : '<span class="muted">-</span>') + '</td>' +
        '<td>' + permsCell(u) + '</td>' +
        '<td class="wrap small muted">' + infoText(u) + '<div>' + App.esc(t('Joined')) + ' ' + App.esc(App.fmtDate(u.created_at)) + '</div></td>' +
        '<td>' + actions + '</td>' +
      '</tr>';
    }).join('');
  }

  function updateBadge(count) {
    var badge = document.getElementById('pending-count');
    if (!badge) return;
    badge.textContent = count;
    badge.classList.toggle('hidden', count <= 0);
  }

  async function loadMeta() {
    if (state.permissions.length) return;
    try {
      var data = await App.api('/settings');
      state.permissions = data.permissions || [];
      state.jobTitles = data.job_titles || [];
    } catch (err) {
      /* non-fatal: keep plain keys */
    }
  }

  async function load() {
    try {
      await loadMeta();
      var query = state.status ? '?status=' + encodeURIComponent(state.status) : '';
      var data = await App.api('/users' + query);
      state.users = data.users || [];
      render();
      if (titleEl()) {
        var label = state.status ? state.status.charAt(0) + state.status.slice(1).toLowerCase() : 'All';
        titleEl().textContent = t('{status} accounts', { status: t(label) });
      }
      if (state.status !== 'PENDING') {
        var pending = await App.api('/users?status=PENDING');
        updateBadge((pending.users || []).length);
      } else {
        updateBadge(state.users.length);
      }
    } catch (err) {
      tbody().innerHTML = '<tr><td colspan="7" class="empty">' + App.esc(err.message) + '</td></tr>';
    }
  }

  function accessFormHtml(user, approveMode) {
    var perms = (user && user.permissions) || [];
    var titles = state.jobTitles.map(function (jt) { return '<option value="' + App.esc(jt) + '"></option>'; }).join('');
    var roleOptions = ['Staff', 'Admin'].map(function (r) {
      var selected = (user && user.role === r) || (!user && r === 'Staff');
      return '<option value="' + r + '"' + (selected ? ' selected' : '') + '>' + App.esc(t(r)) + '</option>';
    }).join('');
    var permBoxes = state.permissions.map(function (p) {
      var checked = perms.indexOf(p.key) !== -1;
      return '<label class="check perm-check"><input type="checkbox" name="permissions" value="' + App.esc(p.key) + '"' + (checked ? ' checked' : '') + '> ' + App.esc(t(p.label)) + '</label>';
    }).join('');
    return '' +
      '<div class="field"><label for="af-title">' + App.esc(t('Job title')) + '</label>' +
        '<input id="af-title" name="job_title" type="text" maxlength="80" list="job-title-list" value="' + App.esc((user && user.job_title) || '') + '" placeholder="' + App.esc(t('e.g. Cashier, Manager')) + '">' +
        '<datalist id="job-title-list">' + titles + '</datalist>' +
        '<p class="help">' + App.esc(t('The title shows next to the user name in the app. It does not change access.')) + '</p></div>' +
      '<div class="field"><label for="af-role">' + App.esc(t('Role')) + '</label>' +
        '<select id="af-role" name="role">' + roleOptions + '</select>' +
        '<p class="help">' + App.esc(t('Admin always has all permissions. Staff uses the permissions below.')) + '</p></div>' +
      '<div class="field" id="af-perm-wrap"><label>' + App.esc(t('Staff permissions (RBAC)')) + '</label>' +
        '<div class="perm-list">' + permBoxes + '</div>' +
        '<p class="help">' + App.esc(t('Tick what this account can do. Changes apply on the next request.')) + '</p></div>';
  }

  function wireAccessForm(modal) {
    var role = modal.form.querySelector('#af-role');
    var wrap = modal.form.querySelector('#af-perm-wrap');
    if (!role || !wrap) return;
    var update = function () { wrap.classList.toggle('hidden', role.value === 'Admin'); };
    role.addEventListener('change', update);
    update();
    // Rights that need the product list also tick "View product prices and stock".
    modal.form.querySelectorAll('input[name="permissions"]').forEach(function (cb) {
      cb.addEventListener('change', function () {
        if (!cb.checked) return;
        if (cb.value === 'products.manage' || cb.value === 'purchases.create' || cb.value === 'transactions.void') {
          var view = modal.form.querySelector('input[name="permissions"][value="products.view"]');
          if (view) view.checked = true;
        }
      });
    });
  }

  function openApprove(user) {
    var modal = App.formModal({
      title: t('Approve account'),
      wide: true,
      submitText: t('Approve account'),
      bodyHtml: '<p>' + App.esc(t('Approve')) + ' <strong>' + App.esc(user.full_name) + '</strong> (' + App.esc(user.email) + ').</p>' + accessFormHtml(user, true),
      onSubmit: async function (form) {
        var role = form.elements.role.value;
        var title = form.elements.job_title.value.trim();
        var perms = Array.prototype.slice.call(form.querySelectorAll('input[name="permissions"]:checked')).map(function (el) { return el.value; });
        await App.api('/users/' + user.id + '/approve', {
          method: 'PATCH',
          body: { role: role, job_title: title || null, permissions: role === 'Admin' ? null : perms },
        });
        App.toast(t('{name} is now an active {role}.', { name: user.full_name, role: t(role) }), 'success');
        await load();
        if (App.Admin && App.Admin.refreshOverview) App.Admin.refreshOverview();
        return true;
      },
    });
    wireAccessForm(modal);
  }

  function openEdit(user) {
    var isSelf = App.state.user && user.id === App.state.user.id;
    var modal = App.formModal({
      title: t('Title & access: {name}', { name: user.full_name }),
      wide: true,
      submitText: t('Save changes'),
      bodyHtml: (isSelf ? '<div class="alert alert-info">' + App.esc(t('You can change your own job title only. Your role and permissions are locked.')) + '</div>' : '') +
        accessFormHtml(user, false),
      onSubmit: async function (form) {
        var title = form.elements.job_title.value.trim();
        var role = form.elements.role.value;
        var perms = Array.prototype.slice.call(form.querySelectorAll('input[name="permissions"]:checked')).map(function (el) { return el.value; });
        var body = { job_title: title };
        if (!isSelf) {
          body.role = role;
          body.permissions = role === 'Admin' ? null : perms;
        }
        await App.api('/users/' + user.id, { method: 'PATCH', body: body });
        App.toast(t('User access updated.'), 'success');
        await load();
        return true;
      },
    });
    if (isSelf) {
      var roleEl = modal.form.querySelector('#af-role');
      var wrap = modal.form.querySelector('#af-perm-wrap');
      if (roleEl) roleEl.disabled = true;
      if (wrap) wrap.classList.add('hidden');
    } else {
      wireAccessForm(modal);
    }
  }

  function reject(user) {
    App.formModal({
      title: t('Reject account'),
      submitText: t('Reject account'),
      danger: true,
      bodyHtml:
        '<p>' + App.esc(t('Reject {name} ({email})?', { name: user.full_name, email: user.email })) + '</p>' +
        '<div class="field"><label for="reject-reason">' + App.esc(t('Reason (optional)')) + '</label><textarea id="reject-reason" name="reason" rows="2" maxlength="255"></textarea></div>',
      onSubmit: async function (form) {
        var reason = form.elements.reason.value.trim();
        await App.api('/users/' + user.id + '/reject', { method: 'PATCH', body: { reason: reason || null } });
        App.toast(t('Account rejected.'), 'success');
        await load();
        if (App.Admin && App.Admin.refreshOverview) App.Admin.refreshOverview();
        return true;
      },
    });
  }

  function bind() {
    var tabs = document.getElementById('users-tabs');
    if (tabs) {
      tabs.addEventListener('click', function (e) {
        var tab = e.target.closest('.tab');
        if (!tab) return;
        tabs.querySelectorAll('.tab').forEach(function (tb) { tb.classList.remove('active'); });
        tab.classList.add('active');
        state.status = tab.getAttribute('data-status') || '';
        load();
      });
    }
    var refreshBtn = document.getElementById('users-refresh');
    if (refreshBtn) refreshBtn.addEventListener('click', load);

    var table = document.getElementById('users-table');
    if (table) {
      table.addEventListener('click', function (e) {
        var btn = e.target.closest('[data-action]');
        if (!btn) return;
        var id = Number(btn.getAttribute('data-id'));
        var user = state.users.find(function (u) { return u.id === id; });
        if (!user) return;
        var action = btn.getAttribute('data-action');
        if (action === 'approve') openApprove(user);
        else if (action === 'reject') reject(user);
        else if (action === 'edit') openEdit(user);
      });
    }
  }

  App.AdminUsers = {
    init: bind,
    refresh: load,
    updateBadge: updateBadge,
  };
})();
