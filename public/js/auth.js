/* Sign in, registration and pending-approval screens. */
(function () {
  'use strict';

  var App = window.App;
  var t = App.t;

  function redirectByRole(role) {
    window.location.replace(role === 'Admin' ? '/admin.html' : '/staff.html');
  }

  /* ---------- Login page ---------- */
  var loginForm = document.getElementById('login-form');
  if (loginForm) {
    App.loadConfig();

    var loginAlert = document.getElementById('login-alert');
    var loginBtn = document.getElementById('login-submit');
    var loginView = document.getElementById('login-view');
    var pendingView = document.getElementById('pending-view');
    var pendingBack = document.getElementById('pending-back');

    // If already signed in, go straight to the right dashboard
    App.api('/auth/me')
      .then(function (data) {
        if (data && data.user) redirectByRole(data.user.role);
      })
      .catch(function (err) {
        if (err.code === 'ACCOUNT_PENDING') window.location.replace('/pending.html');
        else if (err.code === 'ACCOUNT_REJECTED') {
          App.showAlert(loginAlert, err.message, 'error');
        }
      });

    if (pendingBack) {
      pendingBack.addEventListener('click', function () {
        pendingView.classList.add('hidden');
        loginView.classList.remove('hidden');
        App.hideAlert(loginAlert);
      });
    }

    loginForm.addEventListener('submit', async function (e) {
      e.preventDefault();
      App.hideAlert(loginAlert);
      var email = loginForm.elements.email.value.trim();
      var password = loginForm.elements.password.value;
      if (!email || !password) {
        App.showAlert(loginAlert, t('Enter your email and password.'), 'error');
        return;
      }
      loginBtn.disabled = true;
      loginBtn.textContent = t('Signing in...');
      try {
        var data = await App.api('/auth/login', { method: 'POST', body: { email: email, password: password } });
        loginBtn.textContent = t('Opening dashboard...');
        redirectByRole(data.user.role);
      } catch (err) {
        if (err.code === 'ACCOUNT_PENDING' || err.code === 'ACCOUNT_REJECTED') {
          loginView.classList.add('hidden');
          pendingView.classList.remove('hidden');
          var msg = pendingView.querySelector('[data-pending-message]');
          if (msg) msg.textContent = err.message;
        } else {
          App.showAlert(loginAlert, err.message, 'error');
        }
        loginBtn.disabled = false;
        loginBtn.textContent = t('Sign in');
      }
    });
  }

  /* ---------- Register page ---------- */
  var registerForm = document.getElementById('register-form');
  if (registerForm) {
    App.loadConfig();

    var regAlert = document.getElementById('register-alert');
    var regBtn = document.getElementById('register-submit');
    var regView = document.getElementById('register-view');
    var doneView = document.getElementById('register-done');
    var doneEmail = document.getElementById('register-done-email');

    registerForm.addEventListener('submit', async function (e) {
      e.preventDefault();
      App.hideAlert(regAlert);
      var fullName = registerForm.elements.full_name.value.trim();
      var email = registerForm.elements.email.value.trim();
      var password = registerForm.elements.password.value;
      var confirm = registerForm.elements.confirm_password.value;

      if (fullName.length < 2) {
        App.showAlert(regAlert, t('Enter your full name (2 characters or more).'), 'error');
        return;
      }
      if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
        App.showAlert(regAlert, t('Enter a valid email address.'), 'error');
        return;
      }
      if (password.length < 8 || !/[A-Za-z]/.test(password) || !/\d/.test(password)) {
        App.showAlert(regAlert, t('Password must be at least 8 characters and include a letter and a number.'), 'error');
        return;
      }
      if (password !== confirm) {
        App.showAlert(regAlert, t('The two passwords do not match.'), 'error');
        return;
      }

      regBtn.disabled = true;
      regBtn.textContent = t('Creating account...');
      try {
        await App.api('/auth/register', { method: 'POST', body: { full_name: fullName, email: email, password: password } });
        doneEmail.textContent = email.toLowerCase();
        regView.classList.add('hidden');
        doneView.classList.remove('hidden');
      } catch (err) {
        App.showAlert(regAlert, err.message, 'error');
        regBtn.disabled = false;
        regBtn.textContent = t('Create account');
      }
    });
  }

  /* ---------- Pending page ---------- */
  var pendingCheck = document.getElementById('pending-check');
  if (pendingCheck) {
    App.loadConfig();
    var pendingMsg = document.getElementById('pending-msg');

    pendingCheck.addEventListener('click', async function () {
      pendingCheck.disabled = true;
      pendingCheck.textContent = t('Checking...');
      try {
        var data = await App.api('/auth/me');
        if (data && data.user) {
          redirectByRole(data.user.role);
          return;
        }
      } catch (err) {
        if (err.code === 'ACCOUNT_PENDING') {
          App.showAlert(pendingMsg, t('Still waiting. An Admin has not approved your account yet.'), 'info');
        } else if (err.code === 'ACCOUNT_REJECTED') {
          App.showAlert(pendingMsg, t('Your account was rejected by an Admin. Contact the business owner.'), 'error');
        } else {
          App.showAlert(pendingMsg, t('You are not signed in yet. Sign in again after an Admin approves your account.'), 'info');
        }
      }
      pendingCheck.disabled = false;
      pendingCheck.textContent = t('Check status again');
    });
  }
})();
