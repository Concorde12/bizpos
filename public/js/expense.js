/* BizPOS expense form (used by the Admin and Staff dashboards). */
(function () {
  'use strict';

  var App = window.App;
  var t = App.t;

  App.Expense = {
    mount: function (form, options) {
      if (!form) return;
      var opts = options || {};
      var alertEl = document.getElementById('expense-alert');
      var submit = form.querySelector('button[type="submit"]');

      form.addEventListener('submit', async function (e) {
        e.preventDefault();
        App.hideAlert(alertEl);
        var payload = {
          category: form.elements.category.value,
          description: form.elements.description.value.trim(),
          total_amount: Number(form.elements.total_amount.value),
          payment_method: form.elements.payment_method.value,
          reference_note: form.elements.reference_note.value.trim() || null,
        };
        if (payload.description.length < 2) {
          App.showAlert(alertEl, t('Describe the expense in at least 2 characters.'), 'error');
          return;
        }
        if (!isFinite(payload.total_amount) || payload.total_amount <= 0) {
          App.showAlert(alertEl, t('Enter an amount greater than 0.'), 'error');
          return;
        }
        submit.disabled = true;
        try {
          var data = await App.api('/transactions/expense', { method: 'POST', body: payload });
          App.toast(t('Expense recorded:') + ' ' + App.money(data.transaction.total_amount), 'success');
          form.reset();
          if (opts.onSaved) opts.onSaved(data);
        } catch (err) {
          App.showAlert(alertEl, err.message, 'error');
        } finally {
          submit.disabled = false;
        }
      });
    },
  };
})();
