/* Admin: business settings (profile, currency, timezone, receipt footer). */
(function () {
  'use strict';

  var App = window.App;
  var t = App.t;
  var state = { loaded: false, currencies: [], timezones: [] };

  function fillSelect(id, items, value) {
    var el = document.getElementById(id);
    if (!el) return;
    el.innerHTML = items.map(function (item) {
      return '<option value="' + App.esc(item.value) + '">' + App.esc(item.label) + '</option>';
    }).join('');
    if (value && items.some(function (i) { return i.value === value; })) el.value = value;
  }

  function render(data) {
    var s = data.settings || {};
    state.currencies = data.currencies || [];
    state.timezones = data.timezones || [];

    var name = document.getElementById('set-business-name');
    if (name) name.value = s.business_name || '';
    var address = document.getElementById('set-address');
    if (address) address.value = s.business_address || '';
    var phone = document.getElementById('set-phone');
    if (phone) phone.value = s.business_phone || '';
    var email = document.getElementById('set-email');
    if (email) email.value = s.business_email || '';

    fillSelect('set-currency', state.currencies.map(function (c) {
      return { value: c.code, label: c.code + ' (' + c.symbol + ') - ' + t(c.name) };
    }), s.currency_code || 'RWF');

    var tzList = state.timezones.slice();
    if (s.timezone && tzList.indexOf(s.timezone) === -1) tzList.push(s.timezone);
    fillSelect('set-timezone', tzList.map(function (tz) { return { value: tz, label: tz }; }), s.timezone);

    var symbol = document.getElementById('set-symbol');
    if (symbol) symbol.value = s.currency_symbol || '';
    var decimals = document.getElementById('set-decimals');
    if (decimals) decimals.value = s.currency_decimals === undefined ? '0' : s.currency_decimals;
    var footer = document.getElementById('set-footer');
    if (footer) footer.value = s.receipt_footer || '';
    var low = document.getElementById('set-low-stock');
    if (low) low.value = s.low_stock_default || '5';
    var shiftCash = document.getElementById('set-shift-cash');
    if (shiftCash) shiftCash.checked = s.shift_cash_control !== 'false';
  }

  function syncCurrencyFields() {
    var select = document.getElementById('set-currency');
    var symbol = document.getElementById('set-symbol');
    var decimals = document.getElementById('set-decimals');
    if (!select) return;
    var found = state.currencies.find(function (c) { return c.code === select.value; });
    if (found) {
      if (symbol) symbol.value = found.symbol;
      if (decimals) decimals.value = found.decimals;
    }
  }

  async function load() {
    try {
      var data = await App.api('/settings');
      render(data);
      state.loaded = true;
    } catch (err) {
      App.toast(err.message, 'error');
    }
  }

  function bind() {
    var currency = document.getElementById('set-currency');
    if (currency) currency.addEventListener('change', syncCurrencyFields);

    var form = document.getElementById('settings-form');
    if (!form) return;
    form.addEventListener('submit', async function (e) {
      e.preventDefault();
      var alertEl = document.getElementById('settings-alert');
      App.hideAlert(alertEl);
      var submit = form.querySelector('button[type="submit"]');
      var payload = {
        business_name: form.elements.business_name.value.trim(),
        business_address: form.elements.business_address.value.trim(),
        business_phone: form.elements.business_phone.value.trim(),
        business_email: form.elements.business_email.value.trim(),
        currency_code: form.elements.currency_code.value,
        currency_symbol: form.elements.currency_symbol.value.trim(),
        currency_decimals: form.elements.currency_decimals.value,
        timezone: form.elements.timezone.value,
        receipt_footer: form.elements.receipt_footer.value.trim(),
        low_stock_default: form.elements.low_stock_default.value,
        shift_cash_control: form.elements.shift_cash.checked ? 'true' : 'false',
      };
      if (!payload.business_name) {
        App.showAlert(alertEl, t('Business name is required.'), 'error');
        return;
      }
      submit.disabled = true;
      try {
        var data = await App.api('/settings', { method: 'PUT', body: payload });
        render({ settings: data.settings, currencies: state.currencies, timezones: state.timezones });
        await App.loadConfig();
        App.toast(t('Settings saved.'), 'success');
      } catch (err) {
        App.showAlert(alertEl, err.message, 'error');
      } finally {
        submit.disabled = false;
      }
    });
  }

  App.AdminSettings = {
    init: bind,
    refresh: function () { return load(); },
    reload: function () { return load(); },
  };
})();
