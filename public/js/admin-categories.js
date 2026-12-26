/* Admin: product categories management. */
(function () {
  'use strict';

  var App = window.App;
  var t = App.t;
  var state = { categories: [], includeInactive: false };

  function tbody() { return document.querySelector('#cat-table tbody'); }

  function render() {
    if (!tbody()) return;
    if (!state.categories.length) {
      tbody().innerHTML = '<tr><td colspan="5" class="empty">' + App.esc(t('No categories yet. Use "+ Add category".')) + '</td></tr>';
      return;
    }
    tbody().innerHTML = state.categories.map(function (c) {
      return '<tr' + (c.is_active ? '' : ' class="voided"') + '>' +
        '<td class="wrap"><strong>' + App.esc(c.name) + '</strong></td>' +
        '<td class="wrap muted">' + (c.description ? App.esc(c.description) : '-') + '</td>' +
        '<td class="num">' + App.num(c.product_count, 0) + '</td>' +
        '<td>' + (c.is_active ? '<span class="badge badge-success">' + App.esc(t('Active')) + '</span>' : '<span class="badge badge-danger">' + App.esc(t('Inactive')) + '</span>') + '</td>' +
        '<td><div class="btn-row">' +
          '<button type="button" class="btn btn-secondary btn-sm" data-action="edit" data-id="' + c.id + '">' + App.esc(t('Edit')) + '</button>' +
          (c.is_active
            ? '<button type="button" class="btn btn-danger btn-sm" data-action="deactivate" data-id="' + c.id + '">' + App.esc(t('Deactivate')) + '</button>'
            : '<button type="button" class="btn btn-secondary btn-sm" data-action="restore" data-id="' + c.id + '">' + App.esc(t('Restore')) + '</button>') +
        '</div></td>' +
      '</tr>';
    }).join('');
  }

  async function load() {
    try {
      var q = state.includeInactive ? '?include_inactive=true' : '';
      var data = await App.api('/categories' + q);
      state.categories = data.categories || [];
      render();
    } catch (err) {
      if (tbody()) tbody().innerHTML = '<tr><td colspan="5" class="empty">' + App.esc(err.message) + '</td></tr>';
    }
  }

  function openForm(category) {
    var c = category || {};
    var isEdit = Boolean(category);
    App.formModal({
      title: isEdit ? t('Edit category') : t('Add product category'),
      submitText: isEdit ? t('Save changes') : t('Create category'),
      bodyHtml:
        '<div class="field"><label for="cf-name">' + App.esc(t('Category name')) + '</label>' +
        '<input id="cf-name" name="name" type="text" maxlength="80" required value="' + App.esc(c.name || '') + '" placeholder="' + App.esc(t('e.g. Electronics')) + '"></div>' +
        '<div class="field"><label for="cf-desc">' + App.esc(t('Description (optional)')) + '</label>' +
        '<input id="cf-desc" name="description" type="text" maxlength="255" value="' + App.esc(c.description || '') + '" placeholder="' + App.esc(t('Short description')) + '"></div>',
      onSubmit: async function (form) {
        var name = form.elements.name.value.trim();
        var description = form.elements.description.value.trim();
        if (!name) throw new Error(t('Enter a category name.'));
        var body = { name: name, description: description || null };
        if (isEdit) await App.api('/categories/' + c.id, { method: 'PUT', body: body });
        else await App.api('/categories', { method: 'POST', body: body });
        App.toast(t(isEdit ? 'Category updated.' : 'Category created.'), 'success');
        await load();
        if (App.AdminProducts && App.AdminProducts.refresh) App.AdminProducts.refresh();
        return true;
      },
    });
  }

  function setActive(category, active) {
    App.confirm({
      title: active ? t('Restore category') : t('Deactivate category'),
      message: active
        ? t('Restore "{name}"? It will show again in the category lists.', { name: category.name })
        : t('Deactivate "{name}"? Products keep their category, but it will not show in the lists for new items.', { name: category.name }),
      confirmText: active ? t('Restore') : t('Deactivate'),
      danger: !active,
      onConfirm: async function () {
        await App.api('/categories/' + category.id + (active ? '/restore' : ''), { method: active ? 'PATCH' : 'DELETE' });
        App.toast(t(active ? 'Category restored.' : 'Category deactivated.'), 'success');
        await load();
        if (App.AdminProducts && App.AdminProducts.refresh) App.AdminProducts.refresh();
        return true;
      },
    });
  }

  function bind() {
    var add = document.getElementById('cat-add');
    if (add) add.addEventListener('click', function () { openForm(null); });
    var refresh = document.getElementById('cat-refresh');
    if (refresh) refresh.addEventListener('click', load);
    var toggle = document.getElementById('cat-inactive');
    if (toggle) toggle.addEventListener('change', function () {
      state.includeInactive = toggle.checked;
      load();
    });
    var table = document.getElementById('cat-table');
    if (table) {
      table.addEventListener('click', function (e) {
        var btn = e.target.closest('[data-action]');
        if (!btn) return;
        var id = Number(btn.getAttribute('data-id'));
        var category = state.categories.find(function (c) { return c.id === id; });
        if (!category) return;
        var action = btn.getAttribute('data-action');
        if (action === 'edit') openForm(category);
        else if (action === 'deactivate') setActive(category, false);
        else if (action === 'restore') setActive(category, true);
      });
    }
  }

  App.AdminCategories = { init: bind, refresh: load };
})();
