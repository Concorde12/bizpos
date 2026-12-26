/* BizPOS Point-of-Sale component (used by the Admin and Staff dashboards). */
(function () {
  'use strict';

  var App = window.App;
  var t = App.t;

  App.POS = {
    mount: function (root, options) {
      if (!root) return null;
      var opts = options || {};
      var isAdmin = App.state.user && App.state.user.role === 'Admin';

      var state = {
        products: [],
        categories: [],
        cart: {}, // product_id -> { product, quantity, unit_price }
        search: '',
        category: '',
        payment: 'Cash',
        receiptData: null,
      };

      root.innerHTML =
        '<div class="pos-layout">' +
          '<div class="card">' +
            '<div class="card-header"><h3>' + App.esc(t('Choose items')) + '</h3><span class="badge badge-info" id="pos-item-count">0 ' + App.esc(t('items')) + '</span></div>' +
            '<div class="card-body">' +
              '<div class="pos-toolbar">' +
                '<div class="field"><label for="pos-search">' + App.esc(t('Search item or service')) + '</label><input id="pos-search" type="search" placeholder="' + App.esc(t('Name or SKU')) + '" maxlength="100" autocomplete="off"></div>' +
                '<div class="field"><label for="pos-category">' + App.esc(t('Category')) + '</label><select id="pos-category"><option value="">' + App.esc(t('All categories')) + '</option></select></div>' +
              '</div>' +
              '<div id="pos-alert" class="alert hidden" role="alert"></div>' +
              '<div class="product-grid" id="pos-grid"></div>' +
            '</div>' +
          '</div>' +
          '<div class="card pos-cart">' +
            '<div class="card-header"><h3>' + App.esc(t('Current sale')) + '</h3><button type="button" class="btn btn-ghost btn-sm" id="pos-clear">' + App.esc(t('Clear')) + '</button></div>' +
            '<div class="card-body">' +
              '<div class="cart-list" id="pos-cart-list"></div>' +
              '<div class="cart-total-row"><span>' + App.esc(t('Total')) + '</span><span id="pos-total">' + App.money(0) + '</span></div>' +
              '<div class="field"><label for="pos-payment">' + App.esc(t('Payment method')) + '</label><select id="pos-payment">' +
                '<option value="Cash">' + App.esc(t('Cash')) + '</option><option value="Mobile Money">' + App.esc(t('Mobile Money')) + '</option><option value="Bank/Card">' + App.esc(t('Bank/Card')) + '</option>' +
              '</select></div>' +
              '<div class="field"><label for="pos-note">' + App.esc(t('Reference note')) + ' <span class="muted">(' + App.esc(t('optional')) + ')</span></label><input id="pos-note" type="text" maxlength="500" placeholder="' + App.esc(t('Customer name, phone, etc.')) + '" autocomplete="off"></div>' +
              '<div id="pos-sale-alert" class="alert hidden" role="alert"></div>' +
              '<button type="button" class="btn btn-primary btn-block" id="pos-submit">' + App.esc(t('Complete sale')) + '</button>' +
              (isAdmin ? '<p class="help">' + App.esc(t('Admin: you can change a unit price or quantity in the cart before you complete the sale.')) + '</p>' : '<p class="help">' + App.esc(t('Prices are fixed for Staff accounts. Ask an Admin if a price is wrong.')) + '</p>') +
            '</div>' +
          '</div>' +
        '</div>';

      var els = {
        search: root.querySelector('#pos-search'),
        category: root.querySelector('#pos-category'),
        grid: root.querySelector('#pos-grid'),
        alert: root.querySelector('#pos-alert'),
        itemCount: root.querySelector('#pos-item-count'),
        cartList: root.querySelector('#pos-cart-list'),
        total: root.querySelector('#pos-total'),
        payment: root.querySelector('#pos-payment'),
        note: root.querySelector('#pos-note'),
        saleAlert: root.querySelector('#pos-sale-alert'),
        submit: root.querySelector('#pos-submit'),
        clear: root.querySelector('#pos-clear'),
      };

      function round2(n) {
        return Math.round((Number(n) + Number.EPSILON) * 100) / 100;
      }

      function stockLabel(p) {
        if (p.is_misc) return t('Service / not stocked');
        if (p.current_stock <= 0) return t('Out of stock');
        if (p.low_stock) return t('Low stock:') + ' ' + p.current_stock;
        return t('In stock:') + ' ' + p.current_stock;
      }

      function cartEntries() {
        return Object.keys(state.cart).map(function (id) { return state.cart[id]; });
      }

      function renderGrid() {
        var list = state.products.filter(function (p) {
          if (state.category && p.category !== state.category) return false;
          if (state.search) {
            var q = state.search.toLowerCase();
            if (p.name.toLowerCase().indexOf(q) === -1 && String(p.sku_or_id).toLowerCase().indexOf(q) === -1) return false;
          }
          return true;
        });
        if (!state.products.length) {
          els.grid.innerHTML = '<p class="empty">' + App.esc(t('No active products or services yet. An Admin must add items first.')) + '</p>';
          return;
        }
        if (!list.length) {
          els.grid.innerHTML = '<p class="empty">' + App.esc(t('No item matches your search.')) + '</p>';
          return;
        }
        els.grid.innerHTML = list.map(function (p) {
          var disabled = !p.is_misc && p.current_stock <= 0;
          return '<button type="button" class="product-tile" data-product-id="' + p.id + '"' + (disabled ? ' disabled' : '') + '>' +
            '<span class="p-cat">' + App.esc(p.category) + '</span>' +
            '<div class="p-name">' + App.esc(p.name) + '</div>' +
            '<div class="p-price">' + App.money(p.selling_price) + '</div>' +
            '<div class="p-meta">' + App.esc(stockLabel(p)) + '</div>' +
          '</button>';
        }).join('');
      }

      function renderCart() {
        var entries = cartEntries();
        els.itemCount.textContent = entries.reduce(function (s, e) { return s + e.quantity; }, 0) + ' ' + t('items');
        if (!entries.length) {
          els.cartList.innerHTML = '<div class="cart-empty">' + App.esc(t('The cart is empty. Tap an item on the left to add it.')) + '</div>';
          els.total.textContent = App.money(0);
          return;
        }
        els.cartList.innerHTML = entries.map(function (e) {
          var p = e.product;
          var lineTotal = round2(e.unit_price * e.quantity);
          var priceField = isAdmin
            ? '<input type="number" class="price-input" data-price-id="' + p.id + '" min="0" step="0.01" value="' + e.unit_price + '" aria-label="' + App.esc(t('Unit price for {name}', { name: p.name })) + '">'
            : '<span class="ci-sub">@ ' + App.money(e.unit_price) + '</span>';
          return '<div class="cart-item">' +
            '<div><div class="ci-name">' + App.esc(p.name) + '</div><div class="ci-sub">' + App.esc(p.is_misc ? t('Service') : stockLabel(p)) + '</div></div>' +
            '<div class="ci-total">' + App.money(lineTotal) + '</div>' +
            '<div class="ci-controls">' +
              '<button type="button" class="qty-btn" data-cart="dec" data-id="' + p.id + '" aria-label="' + App.esc(t('Decrease quantity')) + '">-</button>' +
              '<input type="number" class="qty-input" data-qty-id="' + p.id + '" min="1" step="1" value="' + e.quantity + '" aria-label="' + App.esc(t('Quantity for {name}', { name: p.name })) + '">' +
              '<button type="button" class="qty-btn" data-cart="inc" data-id="' + p.id + '" aria-label="' + App.esc(t('Increase quantity')) + '">+</button>' +
              priceField +
            '</div>' +
            '<div></div>' +
            '<div><button type="button" class="link-btn" data-cart="remove" data-id="' + p.id + '">' + App.esc(t('Remove')) + '</button></div>' +
          '</div>';
        }).join('');
        els.total.textContent = App.money(entries.reduce(function (sum, e) { return sum + e.unit_price * e.quantity; }, 0));
      }

      function maxQuantityFor(product) {
        if (product.is_misc) return 100000;
        return Math.max(0, product.current_stock);
      }

      function addToCart(productId) {
        var product = state.products.find(function (p) { return p.id === productId; });
        if (!product) return;
        var entry = state.cart[productId];
        var current = entry ? entry.quantity : 0;
        var max = maxQuantityFor(product);
        if (!product.is_misc && current + 1 > max) {
          App.toast(product.current_stock <= 0 ? t('This item is out of stock.') : t('No more stock available for {name}.', { name: product.name }), 'warn');
          return;
        }
        if (!entry) {
          state.cart[productId] = { product: product, quantity: 1, unit_price: round2(product.selling_price) };
        } else {
          entry.quantity = current + 1;
        }
        renderCart();
      }

      function setQuantity(productId, quantity) {
        var entry = state.cart[productId];
        if (!entry) return;
        var qty = Math.floor(Number(quantity));
        if (!isFinite(qty) || qty < 1) qty = 1;
        var max = maxQuantityFor(entry.product);
        if (!entry.product.is_misc && qty > max) {
          qty = Math.max(1, max);
          App.toast(t('Only {max} in stock for {name}.', { max: max, name: entry.product.name }), 'warn');
        }
        if (qty > 100000) qty = 100000;
        entry.quantity = qty;
        renderCart();
      }

      function updatePrice(productId, price) {
        var entry = state.cart[productId];
        if (!entry) return;
        var value = Number(price);
        if (!isFinite(value) || value < 0) return;
        entry.unit_price = round2(value);
        var entries = cartEntries();
        els.total.textContent = App.money(entries.reduce(function (sum, e) { return sum + e.unit_price * e.quantity; }, 0));
        var totalEl = els.cartList.querySelector('[data-cart="dec"][data-id="' + productId + '"]');
        if (totalEl) {
          var itemEl = totalEl.closest('.cart-item');
          if (itemEl) itemEl.querySelector('.ci-total').textContent = App.money(round2(entry.unit_price * entry.quantity));
        }
      }

      function clearCart() {
        state.cart = {};
        renderCart();
      }

      function receiptHtml(data) {
        var r = data.receipt;
        var lines = data.transactions.map(function (tx) {
          return '<div class="r-row"><span>' + App.esc(tx.item_or_service_name) + ' x' + tx.quantity + ' @ ' + App.money(tx.unit_price) + '</span><span>' + App.money(tx.total_amount) + '</span></div>';
        }).join('');
        var cfg = App.state.config || {};
        var contact = [cfg.business_address, cfg.business_phone].filter(Boolean).map(function (x) { return App.esc(x); }).join(' | ');
        return '<div class="receipt">' +
          '<div class="r-center"><strong>' + App.esc(cfg.business_name) + '</strong></div>' +
          (contact ? '<div class="r-center">' + contact + '</div>' : '') +
          '<div class="r-center">' + App.esc(t('SALES RECEIPT')) + '</div>' +
          '<hr>' +
          '<div class="r-row"><span>' + App.esc(t('Receipt')) + '</span><span>' + App.esc(String(r.group_id || '').slice(0, 8).toUpperCase()) + '</span></div>' +
          '<div class="r-row"><span>' + App.esc(t('Date')) + '</span><span>' + App.esc(App.fmtDateTime(r.created_at)) + '</span></div>' +
          '<div class="r-row"><span>' + App.esc(t('Cashier')) + '</span><span>' + App.esc(r.cashier) + '</span></div>' +
          '<hr>' + lines + '<hr>' +
          '<div class="r-row r-big"><span>' + App.esc(t('TOTAL')) + '</span><span>' + App.money(r.total_amount) + '</span></div>' +
          '<div class="r-row"><span>' + App.esc(t('Payment')) + '</span><span>' + App.esc(t(r.payment_method)) + '</span></div>' +
          (r.reference_note ? '<div class="r-row"><span>' + App.esc(t('Note')) + '</span><span>' + App.esc(r.reference_note) + '</span></div>' : '') +
          '<hr>' +
          '<div class="r-center">' + App.esc(cfg.receipt_footer || t('Thank you for your business.')) + '</div>' +
        '</div>';
      }

      function showReceipt(data) {
        state.receiptData = data;
        var warnings = '';
        if (data.low_stock_alerts && data.low_stock_alerts.length) {
          warnings = '<div class="alert alert-warn"><strong>' + App.esc(t('Low stock alert:')) + '</strong> ' +
            data.low_stock_alerts.map(function (a) {
              return App.esc(a.name) + ' (' + a.current_stock + ' ' + App.esc(t('left')) + ')';
            }).join(', ') + '. ' + App.esc(t('Tell an Admin to reorder.')) + '</div>';
        }
        var modal = App.formModal({
          title: t('Sale complete'),
          wide: false,
          bodyHtml: warnings +
            '<div class="alert alert-success">' + App.esc(t('Sale saved. Total:')) + ' <strong>' + App.money(data.receipt.total_amount) + '</strong> (' + App.esc(t(data.receipt.payment_method)) + ').</div>' +
            '<div id="pos-receipt-box">' + receiptHtml(data) + '</div>',
          cancelText: t('Close'),
          submitText: t('Print receipt'),
          onSubmit: function () {
            App.printHtml(receiptHtml(state.receiptData));
            return false;
          },
        });
        // Hide the extra submit button row styling: keep modal open after printing
        var printBtn = modal.form.querySelector('button[type="submit"]');
        if (printBtn) printBtn.classList.remove('btn-primary');
        if (printBtn) printBtn.classList.add('btn-secondary');
      }

      async function submitSale() {
        App.hideAlert(els.saleAlert);
        var entries = cartEntries();
        if (!entries.length) {
          App.showAlert(els.saleAlert, t('Add at least one item to the sale.'), 'error');
          return;
        }
        var items = entries.map(function (e) {
          var item = { product_id: e.product.id, quantity: e.quantity };
          if (isAdmin) item.unit_price = e.unit_price;
          return item;
        });
        els.submit.disabled = true;
        els.submit.textContent = t('Saving...');
        try {
          var data = await App.api('/transactions/sale', {
            method: 'POST',
            body: {
              items: items,
              payment_method: state.payment,
              reference_note: els.note.value.trim() || null,
            },
          });
          clearCart();
          els.note.value = '';
          showReceipt(data);
          if (opts.onSale) opts.onSale(data);
          await loadProducts(true);
        } catch (err) {
          App.showAlert(els.saleAlert, err.message, 'error');
        } finally {
          els.submit.disabled = false;
          els.submit.textContent = t('Complete sale');
        }
      }

      async function loadProducts(silent) {
        try {
          var data = await App.api('/products');
          state.products = data.products || [];
          state.categories = data.categories || [];
          // Refresh cart entries with new stock numbers; drop items that became inactive or out of stock
          Object.keys(state.cart).forEach(function (id) {
            var fresh = state.products.find(function (p) { return p.id === Number(id); });
            if (!fresh) {
              delete state.cart[id];
              return;
            }
            state.cart[id].product = fresh;
            if (!fresh.is_misc && state.cart[id].quantity > fresh.current_stock) {
              if (fresh.current_stock <= 0) delete state.cart[id];
              else state.cart[id].quantity = fresh.current_stock;
            }
          });
          var current = els.category.value;
          els.category.innerHTML = '<option value="">' + App.esc(t('All categories')) + '</option>' + state.categories.map(function (c) {
            return '<option value="' + App.esc(c) + '">' + App.esc(c) + '</option>';
          }).join('');
          els.category.value = state.categories.indexOf(current) !== -1 ? current : '';
          state.category = els.category.value;
          renderGrid();
          renderCart();
        } catch (err) {
          if (!silent) App.showAlert(els.alert, err.message, 'error');
        }
      }

      els.grid.addEventListener('click', function (e) {
        var tile = e.target.closest('[data-product-id]');
        if (!tile || tile.disabled) return;
        addToCart(Number(tile.getAttribute('data-product-id')));
      });

      els.cartList.addEventListener('click', function (e) {
        var btn = e.target.closest('[data-cart]');
        if (!btn) return;
        var id = Number(btn.getAttribute('data-id'));
        var action = btn.getAttribute('data-cart');
        var entry = state.cart[id];
        if (!entry) return;
        if (action === 'inc') addToCart(id);
        else if (action === 'dec') setQuantity(id, entry.quantity - 1);
        else if (action === 'remove') {
          delete state.cart[id];
          renderCart();
        }
      });

      els.cartList.addEventListener('change', function (e) {
        if (e.target.matches('[data-qty-id]')) {
          setQuantity(Number(e.target.getAttribute('data-qty-id')), e.target.value);
        } else if (e.target.matches('[data-price-id]')) {
          updatePrice(Number(e.target.getAttribute('data-price-id')), e.target.value);
        }
      });

      els.cartList.addEventListener('input', function (e) {
        if (e.target.matches('[data-price-id]')) {
          updatePrice(Number(e.target.getAttribute('data-price-id')), e.target.value);
        }
      });

      els.search.addEventListener('input', App.debounce(function () {
        state.search = els.search.value.trim();
        renderGrid();
      }, 120));

      els.category.addEventListener('change', function () {
        state.category = els.category.value;
        renderGrid();
      });

      els.payment.addEventListener('change', function () {
        state.payment = els.payment.value;
      });

      els.submit.addEventListener('click', submitSale);
      els.clear.addEventListener('click', function () {
        clearCart();
        App.hideAlert(els.saleAlert);
      });

      renderCart();
      loadProducts(false);

      return {
        refresh: function () { return loadProducts(true); },
        reload: function () { return loadProducts(false); },
      };
    },
  };
})();
