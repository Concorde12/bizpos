/* BizPOS API client: CSRF token handling, cookies, and error normalisation. */
(function () {
  'use strict';

  var App = window.App;

  function getCookie(name) {
    var parts = document.cookie ? document.cookie.split('; ') : [];
    for (var i = 0; i < parts.length; i++) {
      var idx = parts[i].indexOf('=');
      if (parts[i].slice(0, idx) === name) return decodeURIComponent(parts[i].slice(idx + 1));
    }
    return null;
  }

  function onAuthPage() {
    return /^\/(index\.html|register\.html|pending\.html)?$/.test(window.location.pathname);
  }

  App.ensureCsrf = async function (force) {
    if (!force) {
      var existing = getCookie('csrf_token');
      if (existing && /^[a-f0-9]{64}$/.test(existing)) return existing;
    }
    var res = await fetch('/api/auth/csrf', { credentials: 'same-origin', headers: { Accept: 'application/json' } });
    if (!res.ok) throw new Error('Could not start a secure session. Reload the page.');
    var data = await res.json();
    return data.csrfToken;
  };

  /**
   * Call the API.
   * GET requests need no CSRF token. Other methods add X-CSRF-Token automatically.
   */
  App.api = async function (path, options) {
    var opts = options || {};
    var method = (opts.method || 'GET').toUpperCase();
    var headers = { Accept: 'application/json' };
    var fetchOpts = { method: method, credentials: 'same-origin', headers: headers };

    if (opts.body !== undefined) {
      headers['Content-Type'] = 'application/json';
      fetchOpts.body = JSON.stringify(opts.body);
    }
    if (method !== 'GET' && method !== 'HEAD' && method !== 'OPTIONS') {
      headers['X-CSRF-Token'] = await App.ensureCsrf(false);
    }

    var res;
    try {
      res = await fetch('/api' + path, fetchOpts);
    } catch (networkErr) {
      var netError = new Error('Cannot reach the server. Check your connection.');
      netError.status = 0;
      netError.code = 'NETWORK_ERROR';
      throw netError;
    }

    var data = null;
    var contentType = res.headers.get('content-type') || '';
    if (contentType.indexOf('application/json') !== -1) {
      try { data = await res.json(); } catch (parseErr) { data = null; }
    }

    if (!res.ok) {
      var rawMessage = (data && data.error && data.error.message) || ('Request failed (' + res.status + ').');
      var err = new Error(App.t ? App.t(rawMessage) : rawMessage);
      err.status = res.status;
      err.code = data && data.error ? data.error.code : null;
      err.details = data && data.error ? data.error.details : null;

      var isAuthCall = path.indexOf('/auth/login') === 0 || path.indexOf('/auth/register') === 0 ||
        path.indexOf('/auth/me') === 0 || path.indexOf('/auth/change-password') === 0 || path.indexOf('/auth/csrf') === 0;

      if (err.code === 'CSRF_INVALID') {
        await App.ensureCsrf(true).catch(function () {});
      }
      if (res.status === 401 && !isAuthCall && !onAuthPage()) {
        window.location.replace('/');
        throw err;
      }
      if (err.code === 'ACCOUNT_PENDING' && !isAuthCall && !onAuthPage()) {
        window.location.replace('/pending.html');
        throw err;
      }
      throw err;
    }
    return data;
  };

  /** Shared "Change password" modal for signed-in users. */
  App.changePasswordModal = function () {
    var t = App.t;
    App.formModal({
      title: t('Change password'),
      submitText: t('Change password'),
      bodyHtml:
        '<div class="field"><label for="cp-current">' + App.esc(t('Current password')) + '</label><input id="cp-current" name="current_password" type="password" autocomplete="current-password" required maxlength="128"></div>' +
        '<div class="field"><label for="cp-new">' + App.esc(t('New password')) + '</label><input id="cp-new" name="new_password" type="password" autocomplete="new-password" required minlength="8" maxlength="128"><p class="help">' + App.esc(t('At least 8 characters. Include a letter and a number.')) + '</p></div>' +
        '<div class="field"><label for="cp-confirm">' + App.esc(t('Confirm new password')) + '</label><input id="cp-confirm" name="confirm_password" type="password" autocomplete="new-password" required maxlength="128"></div>',
      onSubmit: async function (form) {
        var current = form.elements.current_password.value;
        var next = form.elements.new_password.value;
        var confirm = form.elements.confirm_password.value;
        if (!current) throw new Error(t('Enter your current password.'));
        if (next.length < 8 || !/[A-Za-z]/.test(next) || !/\d/.test(next)) {
          throw new Error(t('New password must be at least 8 characters and include a letter and a number.'));
        }
        if (next !== confirm) throw new Error(t('The two new passwords do not match.'));
        await App.api('/auth/change-password', {
          method: 'POST',
          body: { current_password: current, new_password: next },
        });
        App.toast(t('Password changed.'), 'success');
        return true;
      },
    });
  };

  /** Load public settings and fill elements marked with data-business-name. */
  App.loadConfig = async function () {
    try {
      var cfg = await App.api('/config');
      App.state.config = Object.assign({}, App.state.config, cfg);
      document.querySelectorAll('[data-business-name]').forEach(function (el) {
        el.textContent = App.state.config.business_name || App.state.config.app_name || 'BizPOS';
      });
      if (App.applyI18n) App.applyI18n(document);
      if (App.refreshThemeButtons) App.refreshThemeButtons();
    } catch (err) {
      /* keep defaults */
    }
  };
})();
