/* BizPOS shared UI helpers. Loaded first on every page. */
(function () {
  'use strict';

  window.App = window.App || {};
  var App = window.App;

  /* ---------- Theme (light / dark) ---------- */
  var THEME_KEY = 'bizpos_theme';

  App.getTheme = function () {
    try {
      return localStorage.getItem(THEME_KEY) === 'dark' ? 'dark' : 'light';
    } catch (err) {
      return 'light';
    }
  };

  App.setTheme = function (theme) {
    var value = theme === 'dark' ? 'dark' : 'light';
    document.documentElement.setAttribute('data-theme', value);
    try { localStorage.setItem(THEME_KEY, value); } catch (err) { /* ignore */ }
    App.refreshThemeButtons();
  };

  App.toggleTheme = function () {
    App.setTheme(App.getTheme() === 'dark' ? 'light' : 'dark');
  };

  App.refreshThemeButtons = function () {
    var dark = App.getTheme() === 'dark';
    document.querySelectorAll('[data-theme-toggle]').forEach(function (btn) {
      var label = App.t ? App.t(dark ? 'Light mode' : 'Dark mode') : (dark ? 'Light mode' : 'Dark mode');
      btn.textContent = (dark ? '\u2600' : '\u263E') + ' ' + label;
      btn.setAttribute('aria-label', label);
      btn.setAttribute('title', label);
    });
  };

  document.documentElement.setAttribute('data-theme', App.getTheme());

  App.state = {
    user: null,
    config: {
      app_name: 'BizPOS',
      business_name: 'BizPOS Store',
      business_address: '',
      business_phone: '',
      business_email: '',
      currency: 'FRW',
      currency_code: 'RWF',
      currency_symbol: 'FRW',
      currency_decimals: 0,
      timezone: 'Africa/Kigali',
      receipt_footer: 'Thank you for your business.',
    },
  };

  App.isAdmin = function () {
    return Boolean(App.state.user && App.state.user.role === 'Admin');
  };

  /** RBAC check used by the frontend. Admin always has every permission. */
  App.can = function (permission) {
    if (App.isAdmin()) return true;
    var perms = App.state.user && App.state.user.permissions;
    return Array.isArray(perms) && perms.indexOf(permission) !== -1;
  };

  App.esc = function (value) {
    if (value === null || value === undefined) return '';
    return String(value)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  };

  App.money = function (value) {
    var n = Number(value);
    if (!isFinite(n)) n = 0;
    var cfg = (App.state && App.state.config) || {};
    var symbol = cfg.currency_symbol || cfg.currency || 'FRW';
    var decimals = Number(cfg.currency_decimals);
    if (!isFinite(decimals) || decimals < 0) decimals = /^RWF$/i.test(cfg.currency_code || '') ? 0 : 2;
    try {
      var text = n.toLocaleString(undefined, {
        minimumFractionDigits: decimals,
        maximumFractionDigits: decimals,
      });
      return symbol + ' ' + text;
    } catch (err) {
      return symbol + ' ' + n.toFixed(decimals);
    }
  };

  App.num = function (value, digits) {
    var n = Number(value);
    if (!isFinite(n)) n = 0;
    var d = digits === undefined ? 2 : digits;
    return n.toLocaleString(undefined, { minimumFractionDigits: 0, maximumFractionDigits: d });
  };

  App.fmtDate = function (iso) {
    if (!iso) return '-';
    var d = new Date(iso);
    if (isNaN(d.getTime())) return '-';
    return d.toLocaleDateString(undefined, { year: 'numeric', month: 'short', day: 'numeric' });
  };

  App.fmtDateTime = function (iso) {
    if (!iso) return '-';
    var d = new Date(iso);
    if (isNaN(d.getTime())) return '-';
    return d.toLocaleString(undefined, {
      year: 'numeric', month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit',
    });
  };

  /* ---------- Toasts ---------- */
  App.toast = function (message, type) {
    var container = document.getElementById('toast-container');
    if (!container) return;
    var el = document.createElement('div');
    el.className = 'toast toast-' + (type || 'info');
    el.setAttribute('role', 'status');
    el.textContent = message;
    container.appendChild(el);
    setTimeout(function () {
      if (el.parentNode) el.parentNode.removeChild(el);
    }, type === 'error' ? 5200 : 3600);
  };

  /* ---------- Inline alerts ---------- */
  App.showAlert = function (el, message, type) {
    if (!el) return;
    el.textContent = message;
    el.className = 'alert alert-' + (type || 'error');
    el.classList.remove('hidden');
  };

  App.hideAlert = function (el) {
    if (!el) return;
    el.classList.add('hidden');
    el.textContent = '';
  };

  /* ---------- Static modals (markup in the page) ---------- */
  App.openModal = function (id) {
    var el = document.getElementById(id);
    if (!el) return;
    el.classList.add('open');
    el.setAttribute('aria-hidden', 'false');
    var focusable = el.querySelector('input, select, textarea, button');
    if (focusable) setTimeout(function () { focusable.focus(); }, 30);
  };

  App.closeModal = function (id) {
    var el = document.getElementById(id);
    if (!el) return;
    el.classList.remove('open');
    el.setAttribute('aria-hidden', 'true');
  };

  /* ---------- Dynamic form modal ---------- */
  /**
   * App.formModal({
   *   title, bodyHtml, submitText, cancelText, danger, wide,
   *   onSubmit: function (formEl) { ... }  // return false to keep it open
   * })
   */
  App.formModal = function (options) {
    var opts = options || {};
    var overlay = document.createElement('div');
    overlay.className = 'modal open';
    overlay.innerHTML =
      '<div class="modal-backdrop" data-fm-close></div>' +
      '<div class="modal-dialog' + (opts.wide ? ' wide' : '') + '" role="dialog" aria-modal="true">' +
        '<div class="modal-header"><h3>' + App.esc(opts.title || '') + '</h3>' +
        '<button type="button" class="modal-close" data-fm-close aria-label="' + App.esc(App.t ? App.t('Close') : 'Close') + '">&times;</button></div>' +
        '<form class="fm-form" novalidate>' +
          '<div class="modal-body">' +
            '<div class="alert hidden fm-alert" role="alert"></div>' +
            (opts.bodyHtml || '') +
          '</div>' +
          '<div class="modal-footer">' +
            '<button type="button" class="btn btn-secondary" data-fm-close>' + App.esc(opts.cancelText || (App.t ? App.t('Cancel') : 'Cancel')) + '</button>' +
            '<button type="submit" class="btn ' + (opts.danger ? 'btn-danger' : 'btn-primary') + '">' + App.esc(opts.submitText || (App.t ? App.t('Save') : 'Save')) + '</button>' +
          '</div>' +
        '</form>' +
      '</div>';
    document.body.appendChild(overlay);

    var form = overlay.querySelector('.fm-form');
    var alertEl = overlay.querySelector('.fm-alert');
    var submitBtn = form.querySelector('button[type="submit"]');
    var closed = false;

    function close() {
      if (closed) return;
      closed = true;
      document.removeEventListener('keydown', onKey);
      if (overlay.parentNode) overlay.parentNode.removeChild(overlay);
    }

    function onKey(e) {
      if (e.key === 'Escape') close();
    }

    overlay.querySelectorAll('[data-fm-close]').forEach(function (btn) {
      btn.addEventListener('click', close);
    });
    document.addEventListener('keydown', onKey);

    form.addEventListener('submit', function (e) {
      e.preventDefault();
      App.hideAlert(alertEl);
      submitBtn.disabled = true;
      var finish = function () {
        submitBtn.disabled = false;
        if (!overlay.isConnected) return;
      };
      Promise.resolve()
        .then(function () { return opts.onSubmit ? opts.onSubmit(form, alertEl) : undefined; })
        .then(function (result) {
          if (result === false) finish();
          else close();
        })
        .catch(function (err) {
          finish();
          var message = (err && err.message) || (App.t ? App.t('Something went wrong.') : 'Something went wrong.');
          App.showAlert(alertEl, message, 'error');
          if (err && err.details && err.details.length > 1) {
            var list = err.details.map(function (d) { return (d.field || '') + ': ' + d.message; }).join(' | ');
            App.showAlert(alertEl, message + ' ' + list, 'error');
          }
        });
    });

    var first = overlay.querySelector('input:not([type="hidden"]), select, textarea');
    if (first) setTimeout(function () { first.focus(); }, 40);
    return { el: overlay, form: form, close: close };
  };

  App.confirm = function (options) {
    var opts = options || {};
    return App.formModal({
      title: opts.title || (App.t ? App.t('Please confirm') : 'Please confirm'),
      bodyHtml: '<p>' + App.esc(opts.message || '') + '</p>',
      submitText: opts.confirmText || (App.t ? App.t('Confirm') : 'Confirm'),
      danger: Boolean(opts.danger),
      onSubmit: function () {
        if (opts.onConfirm) return opts.onConfirm();
        return true;
      },
    });
  };

  /* ---------- Read-only info modal (KPI card details) ---------- */
  App.infoModal = function (options) {
    var opts = options || {};
    var overlay = document.createElement('div');
    overlay.className = 'modal open';
    overlay.innerHTML =
      '<div class="modal-backdrop" data-im-close></div>' +
      '<div class="modal-dialog' + (opts.wide ? ' wide' : '') + '" role="dialog" aria-modal="true">' +
        '<div class="modal-header"><h3>' + App.esc(opts.title || '') + '</h3>' +
        '<button type="button" class="modal-close" data-im-close aria-label="' + App.esc(App.t ? App.t('Close') : 'Close') + '">&times;</button></div>' +
        '<div class="modal-body">' + (opts.bodyHtml || '') + '</div>' +
        '<div class="modal-footer"><button type="button" class="btn btn-secondary" data-im-close>' + App.esc(App.t ? App.t('Close') : 'Close') + '</button></div>' +
      '</div>';
    document.body.appendChild(overlay);

    function close() {
      document.removeEventListener('keydown', onKey);
      if (overlay.parentNode) overlay.parentNode.removeChild(overlay);
    }
    function onKey(e) {
      if (e.key === 'Escape') close();
    }
    overlay.querySelectorAll('[data-im-close]').forEach(function (btn) {
      btn.addEventListener('click', close);
    });
    document.addEventListener('keydown', onKey);
    var closeBtn = overlay.querySelector('.modal-footer button') || overlay.querySelector('.modal-close');
    if (closeBtn) setTimeout(function () { closeBtn.focus(); }, 40);
    return { el: overlay, close: close };
  };

  /* ---------- Print ---------- */
  App.printHtml = function (html) {
    var area = document.getElementById('print-area');
    if (!area) return;
    area.innerHTML = html;
    window.print();
  };

  /* ---------- Misc ---------- */
  App.debounce = function (fn, delay) {
    var timer = null;
    return function () {
      var args = arguments;
      var self = this;
      clearTimeout(timer);
      timer = setTimeout(function () { fn.apply(self, args); }, delay || 250);
    };
  };

  App.jsonBlock = function (value) {
    if (value === null || value === undefined) return '<span class="muted">-</span>';
    var text;
    try {
      text = typeof value === 'string' ? value : JSON.stringify(value);
    } catch (err) {
      text = String(value);
    }
    if (text.length > 60) {
      return '<details class="audit-json"><summary>' + App.esc(App.t ? App.t('View') : 'View') + '</summary><pre class="audit-json">' + App.esc(JSON.stringify(value, null, 1)) + '</pre></details>';
    }
    return '<span class="mono">' + App.esc(text) + '</span>';
  };

  /* ---------- Global close handling for static modals ---------- */
  document.addEventListener('click', function (e) {
    var closer = e.target.closest('[data-close]');
    if (closer) App.closeModal(closer.getAttribute('data-close'));
  });
  document.addEventListener('keydown', function (e) {
    if (e.key !== 'Escape') return;
    document.querySelectorAll('.modal.open').forEach(function (m) {
      m.classList.remove('open');
      m.setAttribute('aria-hidden', 'true');
    });
  });

  /* ---------- Theme buttons + language selector ---------- */
  document.addEventListener('DOMContentLoaded', function () {
    document.querySelectorAll('[data-theme-toggle]').forEach(function (btn) {
      btn.addEventListener('click', App.toggleTheme);
    });
    App.refreshThemeButtons();
    if (App.initLanguageControls) App.initLanguageControls();
  });
})();
