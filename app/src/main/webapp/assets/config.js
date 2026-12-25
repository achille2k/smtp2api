(function () {
  'use strict';

  var TOKEN_STORAGE_KEY = 'rates_board_auth_token';
  var rb = window.RatesBoard;

  var authToken = sessionStorage.getItem(TOKEN_STORAGE_KEY) || '';
  var configState = {
    tygiaApiUrl: 'https://rates-api.achille2k.workers.dev/tygia',
    laisuatApiUrl: 'https://rates-api.achille2k.workers.dev/laisuat',
    pageIntervalSeconds: 10,
    refreshIntervalSeconds: 30,
    currencies: [],
    interestRates: []
  };

  var currencyMeta = {};
  var interestMeta = {};

  // Elements
  var loginScreen = document.getElementById('login-screen');
  var adminApp = document.getElementById('admin-app');
  var loginForm = document.getElementById('login-form');
  var passwordInput = document.getElementById('login-password');
  var loginError = document.getElementById('login-error');
  var loginBtn = document.getElementById('login-btn');

  var tygiaApiInput = document.getElementById('cfg-tygia-api');
  var laisuatApiInput = document.getElementById('cfg-laisuat-api');
  var pageIntervalInput = document.getElementById('cfg-page-interval');
  var refreshIntervalInput = document.getElementById('cfg-refresh-interval');
  var changePwdForm = document.getElementById('change-password-form');
  var pwdCurrentInput = document.getElementById('pwd-current');
  var pwdNewInput = document.getElementById('pwd-new');
  var pwdConfirmInput = document.getElementById('pwd-confirm');
  var pwdStatusEl = document.getElementById('pwd-status');
  var pwdSubmitBtn = document.getElementById('pwd-submit-btn');

  var currencyListEl = document.getElementById('currency-list');
  var interestListEl = document.getElementById('interest-list');
  var currencyCountEl = document.getElementById('currency-count');
  var interestCountEl = document.getElementById('interest-count');
  var saveStatusEl = document.getElementById('save-status');
  var saveBtn = document.getElementById('save-btn');

  function setSaveStatus(text, type) {
    saveStatusEl.textContent = text;
    saveStatusEl.className = 'save-status' + (type ? ' is-' + type : '');
  }

  function showLogin(message) {
    authToken = '';
    sessionStorage.removeItem(TOKEN_STORAGE_KEY);
    adminApp.classList.add('hidden');
    loginScreen.classList.remove('hidden');
    loginError.textContent = message || '';
    passwordInput.value = '';
    passwordInput.focus();
  }

  function showAdmin() {
    loginScreen.classList.add('hidden');
    adminApp.classList.remove('hidden');
    loadAllData();
  }

  // Login handling
  loginForm.addEventListener('submit', function (e) {
    e.preventDefault();
    var pwd = passwordInput.value;
    if (!pwd) {
      loginError.textContent = 'Vui lòng nhập mật khẩu';
      return;
    }
    loginError.textContent = '';
    loginBtn.disabled = true;
    loginBtn.textContent = 'Đang xác thực...';

    fetch(rb.buildApiUrl('api/auth'), {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ password: pwd })
    })
      .then(function (res) {
        return res.json().then(function (data) {
          return { ok: res.ok, data: data };
        });
      })
      .then(function (result) {
        if (!result.ok || !result.data.ok || !result.data.token) {
          loginError.textContent = (result.data && result.data.error) || 'Mật khẩu không đúng';
          return;
        }
        authToken = result.data.token;
        sessionStorage.setItem(TOKEN_STORAGE_KEY, authToken);
        showAdmin();
      })
      .catch(function (err) {
        loginError.textContent = 'Lỗi kết nối server: ' + err.message;
      })
      .finally(function () {
        loginBtn.disabled = false;
        loginBtn.textContent = 'Đăng nhập';
      });
  });

  document.getElementById('logout-btn').addEventListener('click', function () {
    showLogin('');
  });

  // Tabs
  var tabButtons = document.querySelectorAll('.tab-btn');
  var tabPanels = document.querySelectorAll('.tab-panel');
  tabButtons.forEach(function (btn) {
    btn.addEventListener('click', function () {
      var target = btn.getAttribute('data-tab');
      tabButtons.forEach(function (b) { b.classList.toggle('is-active', b === btn); });
      tabPanels.forEach(function (p) { p.classList.toggle('hidden', p.id !== 'panel-' + target); });
    });
  });

  // Merge live API list with saved order/enabled and VCB default order
  function mergeItems(savedList, apiItems, defaultOrder, keyFn) {
    var apiKeyMap = {};
    for (var i = 0; i < apiItems.length; i++) {
      apiKeyMap[keyFn(apiItems[i])] = apiItems[i];
    }

    var result = [];
    var seen = {};

    if (Array.isArray(savedList) && savedList.length > 0) {
      for (var s = 0; s < savedList.length; s++) {
        var entry = savedList[s];
        var key = String(entry.code || entry.key || '').trim();
        if (!key || seen[key]) continue;
        seen[key] = true;
        result.push({ key: key, enabled: entry.enabled !== false });
      }
      // Append any new items from API not in savedList
      for (var a = 0; a < apiItems.length; a++) {
        var ak = keyFn(apiItems[a]);
        if (!seen[ak]) {
          seen[ak] = true;
          result.push({ key: ak, enabled: true });
        }
      }
    } else {
      // Default Vietcombank website order
      for (var d = 0; d < defaultOrder.length; d++) {
        var dk = defaultOrder[d];
        if (apiKeyMap[dk] || apiItems.length === 0) {
          seen[dk] = true;
          result.push({ key: dk, enabled: true });
        }
      }
      for (var x = 0; x < apiItems.length; x++) {
        var xk = keyFn(apiItems[x]);
        if (!seen[xk]) {
          seen[xk] = true;
          result.push({ key: xk, enabled: true });
        }
      }
    }
    return result;
  }

  function loadCurrenciesFromApi() {
    var typedUrl = tygiaApiInput.value.trim() || configState.tygiaApiUrl;
    var headers = { 'Accept': 'application/json' };
    if (authToken) headers['X-Auth-Token'] = authToken;
    if (typedUrl) headers['X-Proxy-Url'] = typedUrl;
    return fetch(rb.buildApiUrl('api/tygia'), { cache: 'no-store', headers: headers })
      .then(function (r) { return r.ok ? r.json() : null; })
      .then(function (data) {
        var list = (data && Array.isArray(data.rateList)) ? data.rateList : [];
        currencyMeta = {};
        list.forEach(function (item) {
          currencyMeta[rb.getCurrencyKey(item)] = item;
        });
        configState.currencies = mergeItems(
          configState.currencies,
          list,
          rb.DEFAULT_VCB_CURRENCY_ORDER,
          rb.getCurrencyKey
        );
        renderCurrencyList();
      })
      .catch(function () {
        if (!configState.currencies.length) {
          configState.currencies = rb.DEFAULT_VCB_CURRENCY_ORDER.map(function (c) {
            return { key: c, enabled: true };
          });
        }
        renderCurrencyList();
      });
  }

  function loadInterestFromApi() {
    var typedUrl = laisuatApiInput.value.trim() || configState.laisuatApiUrl;
    var headers = { 'Accept': 'application/json' };
    if (authToken) headers['X-Auth-Token'] = authToken;
    if (typedUrl) headers['X-Proxy-Url'] = typedUrl;
    return fetch(rb.buildApiUrl('api/laisuat'), { cache: 'no-store', headers: headers })
      .then(function (r) { return r.ok ? r.json() : null; })
      .then(function (data) {
        var list = (data && Array.isArray(data.rateList)) ? data.rateList : [];
        interestMeta = {};
        list.forEach(function (item) {
          interestMeta[rb.getInterestKey(item)] = item;
        });
        configState.interestRates = mergeItems(
          configState.interestRates,
          list,
          rb.DEFAULT_VCB_INTEREST_ORDER,
          rb.getInterestKey
        );
        renderInterestList();
      })
      .catch(function () {
        if (!configState.interestRates.length) {
          configState.interestRates = rb.DEFAULT_VCB_INTEREST_ORDER.map(function (k) {
            return { key: k, enabled: true };
          });
        }
        renderInterestList();
      });
  }

  function loadAllData() {
    setSaveStatus('Đang tải cấu hình từ server...', '');
    fetch(rb.buildApiUrl('api/config'), { cache: 'no-store' })
      .then(function (r) { return r.ok ? r.json() : null; })
      .then(function (cfg) {
        if (cfg && typeof cfg === 'object') {
          if (cfg.tygiaApiUrl) configState.tygiaApiUrl = cfg.tygiaApiUrl;
          if (cfg.laisuatApiUrl) configState.laisuatApiUrl = cfg.laisuatApiUrl;
          if (Number(cfg.pageIntervalSeconds) >= 3) configState.pageIntervalSeconds = Number(cfg.pageIntervalSeconds);
          if (Number(cfg.refreshIntervalSeconds) >= 5) configState.refreshIntervalSeconds = Number(cfg.refreshIntervalSeconds);
          if (Array.isArray(cfg.currencies)) {
            configState.currencies = cfg.currencies.map(function (c) {
              return { key: String(c.code || c.key || '').trim().toUpperCase(), enabled: c.enabled !== false };
            }).filter(function (c) { return c.key; });
          }
          if (Array.isArray(cfg.interestRates)) {
            configState.interestRates = cfg.interestRates.map(function (r) {
              return { key: String(r.key || '').trim(), enabled: r.enabled !== false };
            }).filter(function (r) { return r.key; });
          }
        }
        tygiaApiInput.value = configState.tygiaApiUrl;
        laisuatApiInput.value = configState.laisuatApiUrl;
        pageIntervalInput.value = configState.pageIntervalSeconds;
        refreshIntervalInput.value = configState.refreshIntervalSeconds;

        return Promise.all([loadCurrenciesFromApi(), loadInterestFromApi()]);
      })
      .then(function () {
        setSaveStatus('Đã tải cấu hình hiện tại từ server.', '');
      })
      .catch(function (err) {
        setSaveStatus('Không tải được cấu hình: ' + err.message, 'error');
      });
  }

  // Generic drag-and-drop & move binding
  function bindSortableList(container, itemsArray, rerenderFn) {
    var dragIndex = -1;
    var rows = container.querySelectorAll('.sort-item');

    rows.forEach(function (row, idx) {
      row.setAttribute('draggable', 'true');

      row.addEventListener('dragstart', function (e) {
        dragIndex = idx;
        row.classList.add('is-dragging');
        e.dataTransfer.effectAllowed = 'move';
        e.dataTransfer.setData('text/plain', String(idx));
      });

      row.addEventListener('dragend', function () {
        row.classList.remove('is-dragging');
        rows.forEach(function (r) { r.classList.remove('is-drag-over'); });
      });

      row.addEventListener('dragover', function (e) {
        e.preventDefault();
        if (idx !== dragIndex) {
          row.classList.add('is-drag-over');
        }
      });

      row.addEventListener('dragleave', function () {
        row.classList.remove('is-drag-over');
      });

      row.addEventListener('drop', function (e) {
        e.preventDefault();
        row.classList.remove('is-drag-over');
        if (dragIndex < 0 || dragIndex === idx) return;
        var moved = itemsArray.splice(dragIndex, 1)[0];
        itemsArray.splice(idx, 0, moved);
        rerenderFn();
      });

      var upBtn = row.querySelector('.btn-up');
      var downBtn = row.querySelector('.btn-down');
      var toggle = row.querySelector('.toggle-enabled');

      if (upBtn) {
        upBtn.addEventListener('click', function () {
          if (idx <= 0) return;
          var tmp = itemsArray[idx - 1];
          itemsArray[idx - 1] = itemsArray[idx];
          itemsArray[idx] = tmp;
          rerenderFn();
        });
      }

      if (downBtn) {
        downBtn.addEventListener('click', function () {
          if (idx >= itemsArray.length - 1) return;
          var tmp = itemsArray[idx + 1];
          itemsArray[idx + 1] = itemsArray[idx];
          itemsArray[idx] = tmp;
          rerenderFn();
        });
      }

      if (toggle) {
        toggle.addEventListener('change', function () {
          itemsArray[idx].enabled = toggle.checked;
          row.classList.toggle('is-disabled', !toggle.checked);
          updateCounts();
        });
      }
    });
  }

  function updateCounts() {
    var cEnabled = configState.currencies.filter(function (x) { return x.enabled; }).length;
    currencyCountEl.textContent = 'Đang bật ' + cEnabled + ' / ' + configState.currencies.length + ' ngoại tệ';

    var iEnabled = configState.interestRates.filter(function (x) { return x.enabled; }).length;
    interestCountEl.textContent = 'Đang bật ' + iEnabled + ' / ' + configState.interestRates.length + ' kỳ hạn';
  }

  function renderCurrencyList() {
    var html = '';
    for (var i = 0; i < configState.currencies.length; i++) {
      var entry = configState.currencies[i];
      var meta = currencyMeta[entry.key] || {};
      var name = meta.ccyName || entry.key;
      var rateText = meta.sellingTranfer != null
        ? 'Bán: ' + rb.formatNumber(meta.sellingTranfer)
        : '';

      html +=
        '<div class="sort-item' + (entry.enabled ? '' : ' is-disabled') + '">' +
          '<div class="item-left">' +
            '<span class="drag-handle" title="Kéo để sắp xếp">☰</span>' +
            '<span class="order-num">' + (i + 1) + '</span>' +
            '<img class="item-flag" src="assets/flags/' + encodeURIComponent(entry.key) + '.svg" alt="' + rb.escapeHtml(entry.key) + '" onerror="this.style.display=\'none\'">' +
            '<div class="item-main">' +
              '<span class="item-code">' + rb.escapeHtml(entry.key) + '</span>' +
              '<span class="item-name">' + rb.escapeHtml(name) + '</span>' +
              (rateText ? '<span class="rate-preview">' + rateText + '</span>' : '') +
            '</div>' +
          '</div>' +
          '<div class="item-right">' +
            '<button type="button" class="move-btn btn-up" title="Lên"' + (i === 0 ? ' disabled' : '') + '>▲</button>' +
            '<button type="button" class="move-btn btn-down" title="Xuống"' + (i === configState.currencies.length - 1 ? ' disabled' : '') + '>▼</button>' +
            '<label class="switch" title="Bật/Tắt hiển thị">' +
              '<input type="checkbox" class="toggle-enabled"' + (entry.enabled ? ' checked' : '') + '>' +
              '<span class="slider"></span>' +
            '</label>' +
          '</div>' +
        '</div>';
    }
    currencyListEl.innerHTML = html;
    bindSortableList(currencyListEl, configState.currencies, renderCurrencyList);
    updateCounts();
  }

  function renderInterestList() {
    var html = '';
    for (var i = 0; i < configState.interestRates.length; i++) {
      var entry = configState.interestRates[i];
      var meta = interestMeta[entry.key] || {};
      var parts = entry.key.split(':');
      var typeId = meta.typeID || parts[0] || '1';
      var typeName = meta.rateType || (String(typeId) === '2' ? 'Tiền gửi có kỳ hạn' : 'Tiết kiệm');
      var termName = meta.rateName || parts[1] || entry.key;
      var vndText = meta.vndRate != null ? 'VND: ' + rb.formatPercent(meta.vndRate) : '';

      html +=
        '<div class="sort-item' + (entry.enabled ? '' : ' is-disabled') + '">' +
          '<div class="item-left">' +
            '<span class="drag-handle" title="Kéo để sắp xếp">☰</span>' +
            '<span class="order-num">' + (i + 1) + '</span>' +
            '<div class="item-main">' +
              '<span class="type-badge type-' + rb.escapeHtml(typeId) + '">' + rb.escapeHtml(typeName) + '</span>' +
              '<span class="item-name">' + rb.escapeHtml(termName) + '</span>' +
              (vndText ? '<span class="rate-preview">' + vndText + '</span>' : '') +
            '</div>' +
          '</div>' +
          '<div class="item-right">' +
            '<button type="button" class="move-btn btn-up" title="Lên"' + (i === 0 ? ' disabled' : '') + '>▲</button>' +
            '<button type="button" class="move-btn btn-down" title="Xuống"' + (i === configState.interestRates.length - 1 ? ' disabled' : '') + '>▼</button>' +
            '<label class="switch" title="Bật/Tắt hiển thị">' +
              '<input type="checkbox" class="toggle-enabled"' + (entry.enabled ? ' checked' : '') + '>' +
              '<span class="slider"></span>' +
            '</label>' +
          '</div>' +
        '</div>';
    }
    interestListEl.innerHTML = html;
    bindSortableList(interestListEl, configState.interestRates, renderInterestList);
    updateCounts();
  }

  // Toolbar actions — Currencies
  document.getElementById('btn-ccy-all-on').addEventListener('click', function () {
    configState.currencies.forEach(function (x) { x.enabled = true; });
    renderCurrencyList();
  });
  document.getElementById('btn-ccy-all-off').addEventListener('click', function () {
    configState.currencies.forEach(function (x) { x.enabled = false; });
    renderCurrencyList();
  });
  document.getElementById('btn-ccy-vcb-order').addEventListener('click', function () {
    var enabledMap = {};
    configState.currencies.forEach(function (x) { enabledMap[x.key] = x.enabled; });
    var apiItems = Object.keys(currencyMeta).map(function (k) { return currencyMeta[k]; });
    var reordered = mergeItems([], apiItems, rb.DEFAULT_VCB_CURRENCY_ORDER, rb.getCurrencyKey);
    reordered.forEach(function (x) {
      if (Object.prototype.hasOwnProperty.call(enabledMap, x.key)) {
        x.enabled = enabledMap[x.key];
      }
    });
    configState.currencies = reordered;
    renderCurrencyList();
  });
  document.getElementById('btn-ccy-reload').addEventListener('click', function () {
    loadCurrenciesFromApi();
  });

  // Toolbar actions — Interest Rates
  document.getElementById('btn-int-all-on').addEventListener('click', function () {
    configState.interestRates.forEach(function (x) { x.enabled = true; });
    renderInterestList();
  });
  document.getElementById('btn-int-all-off').addEventListener('click', function () {
    configState.interestRates.forEach(function (x) { x.enabled = false; });
    renderInterestList();
  });
  document.getElementById('btn-int-vcb-order').addEventListener('click', function () {
    var enabledMap = {};
    configState.interestRates.forEach(function (x) { enabledMap[x.key] = x.enabled; });
    var apiItems = Object.keys(interestMeta).map(function (k) { return interestMeta[k]; });
    var reordered = mergeItems([], apiItems, rb.DEFAULT_VCB_INTEREST_ORDER, rb.getInterestKey);
    reordered.forEach(function (x) {
      if (Object.prototype.hasOwnProperty.call(enabledMap, x.key)) {
        x.enabled = enabledMap[x.key];
      }
    });
    configState.interestRates = reordered;
    renderInterestList();
  });
  document.getElementById('btn-int-reload').addEventListener('click', function () {
    loadInterestFromApi();
  });

  // Save to server
  saveBtn.addEventListener('click', function () {
    var tygiaUrl = tygiaApiInput.value.trim();
    var laisuatUrl = laisuatApiInput.value.trim();
    var pageSec = parseInt(pageIntervalInput.value, 10);
    var refreshSec = parseInt(refreshIntervalInput.value, 10);

    if (!tygiaUrl || !laisuatUrl) {
      setSaveStatus('Vui lòng nhập đầy đủ URL API tỷ giá và API lãi suất.', 'error');
      return;
    }
    if (!isFinite(pageSec) || pageSec < 3) {
      setSaveStatus('Thời gian chuyển trang phải từ 3 giây trở lên.', 'error');
      return;
    }
    if (!isFinite(refreshSec) || refreshSec < 5) {
      setSaveStatus('Thời gian lấy dữ liệu API phải từ 5 giây trở lên.', 'error');
      return;
    }

    var payload = {
      tygiaApiUrl: tygiaUrl,
      laisuatApiUrl: laisuatUrl,
      pageIntervalSeconds: pageSec,
      refreshIntervalSeconds: refreshSec,
      currencies: configState.currencies.map(function (c) {
        return { code: c.key, enabled: !!c.enabled };
      }),
      interestRates: configState.interestRates.map(function (r) {
        return { key: r.key, enabled: !!r.enabled };
      })
    };

    var headers = {
      'Content-Type': 'application/json',
      'X-Auth-Token': authToken
    };

    saveBtn.disabled = true;
    saveBtn.textContent = 'Đang lưu...';
    setSaveStatus('Đang lưu cấu hình lên server...', '');

    fetch(rb.buildApiUrl('api/config'), {
      method: 'POST',
      headers: headers,
      body: JSON.stringify(payload, null, 2)
    })
      .then(function (res) {
        if (res.status === 401) {
          showLogin('Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.');
          return null;
        }
        return res.json().then(function (data) {
          return { ok: res.ok, data: data };
        });
      })
      .then(function (result) {
        if (!result) return;
        if (!result.ok || !result.data.ok) {
          setSaveStatus((result.data && result.data.error) || 'Lưu cấu hình thất bại.', 'error');
          return;
        }
        var nowStr = new Date().toLocaleTimeString('vi-VN', { hour12: false });
        setSaveStatus('Đã lưu cấu hình lên server lúc ' + nowStr + '.', 'success');
      })
      .catch(function (err) {
        setSaveStatus('Lỗi kết nối khi lưu: ' + err.message, 'error');
      })
      .finally(function () {
        saveBtn.disabled = false;
        saveBtn.textContent = 'Lưu cấu hình lên Server';
      });
  });

  // Change Password Form
  if (changePwdForm) {
    changePwdForm.addEventListener('submit', function (e) {
      e.preventDefault();
      var currentPassword = pwdCurrentInput.value;
      var newPassword = pwdNewInput.value.trim();
      var confirmPassword = pwdConfirmInput.value.trim();

      function setPwdStatus(text, type) {
        pwdStatusEl.textContent = text;
        pwdStatusEl.className = 'save-status' + (type ? ' is-' + type : '');
      }

      if (!currentPassword) {
        setPwdStatus('Vui lòng nhập mật khẩu hiện tại.', 'error');
        return;
      }
      if (newPassword.length < 6) {
        setPwdStatus('Mật khẩu mới phải có ít nhất 6 ký tự.', 'error');
        return;
      }
      if (newPassword !== confirmPassword) {
        setPwdStatus('Xác nhận mật khẩu mới không khớp.', 'error');
        return;
      }

      pwdSubmitBtn.disabled = true;
      pwdSubmitBtn.textContent = 'Đang cập nhật...';
      setPwdStatus('Đang xác thực và cập nhật mật khẩu...', '');

      fetch(rb.buildApiUrl('api/change-password'), {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'X-Auth-Token': authToken
        },
        body: JSON.stringify({
          currentPassword: currentPassword,
          newPassword: newPassword
        })
      })
        .then(function (res) {
          if (res.status === 401) {
            showLogin('Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.');
            return null;
          }
          return res.json().then(function (data) {
            return { ok: res.ok, data: data };
          });
        })
        .then(function (result) {
          if (!result) return;
          if (!result.ok || !result.data.ok) {
            setPwdStatus((result.data && result.data.error) || 'Đổi mật khẩu thất bại.', 'error');
            return;
          }
          pwdCurrentInput.value = '';
          pwdNewInput.value = '';
          pwdConfirmInput.value = '';
          var nowStr = new Date().toLocaleTimeString('vi-VN', { hour12: false });
          setPwdStatus('Đã đổi mật khẩu thành công lúc ' + nowStr + '.', 'success');
        })
        .catch(function (err) {
          setPwdStatus('Lỗi kết nối server: ' + err.message, 'error');
        })
        .finally(function () {
          pwdSubmitBtn.disabled = false;
          pwdSubmitBtn.textContent = 'Cập nhật mật khẩu';
        });
    });
  }

  // Auto-open if token exists in sessionStorage
  if (authToken) {
    showAdmin();
  } else {
    showLogin('');
  }
})();
