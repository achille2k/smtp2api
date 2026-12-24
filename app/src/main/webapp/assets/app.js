(function () {
  'use strict';

  var DEFAULT_PAGE_SECONDS = 10;
  var DEFAULT_REFRESH_SECONDS = 30;

  // Default display order matching Vietcombank website
  var DEFAULT_VCB_CURRENCY_ORDER = [
    'USD', 'EUR', 'GBP', 'JPY', 'AUD', 'SGD', 'THB', 'CAD', 'CHF', 'HKD',
    'CNY', 'DKK', 'INR', 'KRW', 'KWD', 'MYR', 'NOK', 'RUB', 'SAR', 'SEK'
  ];

  var DEFAULT_VCB_INTEREST_ORDER = [
    '1:0', '1:7D', '1:14D', '1:1M', '1:2M', '1:3M', '1:6M', '1:9M',
    '1:12M', '1:24M', '1:36M', '1:48M', '1:60M',
    '2:1M', '2:2M', '2:3M', '2:6M', '2:9M',
    '2:12M', '2:24M', '2:36M', '2:48M', '2:60M'
  ];

  function randomCacheBuster() {
    return Date.now().toString(36) + Math.random().toString(36).slice(2, 10);
  }

  function buildApiUrl(baseUrl) {
    var sep = baseUrl.indexOf('?') === -1 ? '?' : '&';
    return baseUrl + sep + 't=' + encodeURIComponent(randomCacheBuster());
  }

  function getInterestKey(item) {
    return String(item.typeID != null ? item.typeID : '') + ':' + String(item.rateID != null ? item.rateID : '');
  }

  function getCurrencyKey(item) {
    return String(item.ccyCode || '').trim().toUpperCase();
  }

  function applyOrderAndFilter(rawList, savedItems, defaultOrder, keyFn) {
    var hasSaved = Array.isArray(savedItems) && savedItems.length > 0;
    var enabledMap = {};
    var orderMap = {};

    if (hasSaved) {
      for (var i = 0; i < savedItems.length; i++) {
        var entry = savedItems[i];
        var k = String(entry.code || entry.key || '').trim();
        if (!k) continue;
        orderMap[k] = i;
        enabledMap[k] = entry.enabled !== false;
      }
    } else {
      for (var j = 0; j < defaultOrder.length; j++) {
        orderMap[defaultOrder[j]] = j;
      }
    }

    var filtered = [];
    for (var idx = 0; idx < rawList.length; idx++) {
      var item = rawList[idx];
      var key = keyFn(item);
      if (hasSaved && enabledMap[key] === false) {
        continue;
      }
      filtered.push({ item: item, key: key, originalIndex: idx });
    }

    filtered.sort(function (a, b) {
      var oa = Object.prototype.hasOwnProperty.call(orderMap, a.key) ? orderMap[a.key] : 999999;
      var ob = Object.prototype.hasOwnProperty.call(orderMap, b.key) ? orderMap[b.key] : 999999;
      if (oa !== ob) return oa - ob;
      return a.originalIndex - b.originalIndex;
    });

    return filtered.map(function (x) { return x.item; });
  }

  function formatNumber(val) {
    var num = Number(val);
    if (!isFinite(num)) {
      return '0.00';
    }
    return num.toLocaleString('en-US', {
      minimumFractionDigits: 2,
      maximumFractionDigits: 2
    });
  }

  function formatPercent(val) {
    var num = Number(val);
    if (!isFinite(num) || num === 0) {
      return '-';
    }
    return (num * 100).toLocaleString('en-US', {
      minimumFractionDigits: 2,
      maximumFractionDigits: 2
    }) + '%';
  }

  function formatUpdatedDate(isoStr) {
    if (!isoStr) {
      return '';
    }
    var clean = String(isoStr).trim();
    var m = clean.match(/^(\d{4})-(\d{2})-(\d{2})T(\d{2}):?(\d{2}):?(\d{2})/);
    if (m) {
      return m[3] + '/' + m[2] + '/' + m[1] + ' ' + m[4] + ':' + m[5] + ':' + m[6];
    }
    return clean;
  }

  function escapeHtml(text) {
    return String(text == null ? '' : text)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  function initRatesBoard(options) {
    var params = new URLSearchParams(window.location.search);
    var urlApiOverride = params.get('api');
    var urlPageMsOverride = Number(params.get('pageMs')) || 0;
    var urlRefreshMsOverride = Number(params.get('refreshMs')) || 0;

    var apiUrl = urlApiOverride || options.apiUrl;
    var pageIntervalMs = urlPageMsOverride || DEFAULT_PAGE_SECONDS * 1000;
    var refreshIntervalMs = urlRefreshMsOverride || DEFAULT_REFRESH_SECONDS * 1000;
    var serverConfig = null;

    var tbody = document.getElementById('rates-body');
    var tableStage = document.getElementById('table-stage');
    var thead = document.getElementById('rates-head');
    var updatedEl = document.getElementById('updated-time');
    var statusDot = document.getElementById('status-dot');
    var statusText = document.getElementById('status-text');
    var pageLabel = document.getElementById('page-label');
    var pageDots = document.getElementById('page-dots');
    var progressFill = document.getElementById('progress-fill');
    var pagerEl = document.getElementById('pager');

    var records = [];
    var currentPage = 0;
    var rowsPerPage = 10;
    var pageTimer = null;
    var refreshTimer = null;
    var progressAnim = null;

    function calculateRowsPerPage() {
      if (!tableStage || !thead) {
        return 10;
      }
      var stageHeight = tableStage.clientHeight;
      var headerHeight = thead.getBoundingClientRect().height || 56;
      var spacer = 12;
      var available = stageHeight - headerHeight - spacer;

      var rootStyles = getComputedStyle(document.documentElement);
      var tempRow = document.createElement('div');
      tempRow.style.height = rootStyles.getPropertyValue('--row-height').trim() || '56px';
      tempRow.style.position = 'absolute';
      tempRow.style.visibility = 'hidden';
      document.body.appendChild(tempRow);
      var rowHeight = tempRow.getBoundingClientRect().height || 56;
      document.body.removeChild(tempRow);

      var computed = Math.floor(available / rowHeight);
      var isLandscape = window.innerWidth >= window.innerHeight;
      var maxRows = isLandscape ? 10 : 20;
      if (computed < 4) computed = 4;
      if (computed > maxRows) computed = maxRows;
      return computed;
    }

    function getTotalPages() {
      if (!records.length) return 1;
      return Math.max(1, Math.ceil(records.length / rowsPerPage));
    }

    function renderPager(totalPages) {
      if (!pagerEl) return;
      if (totalPages <= 1) {
        pagerEl.style.visibility = 'hidden';
        return;
      }
      pagerEl.style.visibility = 'visible';

      if (pageLabel) {
        pageLabel.textContent = 'Trang ' + (currentPage + 1) + ' / ' + totalPages;
      }

      if (pageDots) {
        var dotsHtml = '';
        for (var i = 0; i < totalPages; i++) {
          dotsHtml += '<span class="page-dot' + (i === currentPage ? ' is-active' : '') + '"></span>';
        }
        pageDots.innerHTML = dotsHtml;
      }
    }

    function restartProgressBar(totalPages) {
      if (!progressFill) return;
      if (progressAnim) {
        cancelAnimationFrame(progressAnim);
        progressAnim = null;
      }
      if (totalPages <= 1) {
        progressFill.style.width = '0%';
        return;
      }
      var start = performance.now();
      function tick(now) {
        var pct = Math.min(100, ((now - start) / pageIntervalMs) * 100);
        progressFill.style.width = pct + '%';
        if (pct < 100) {
          progressAnim = requestAnimationFrame(tick);
        }
      }
      progressAnim = requestAnimationFrame(tick);
    }

    function renderPage(animate) {
      var totalPages = getTotalPages();
      if (currentPage >= totalPages) {
        currentPage = 0;
      }

      var startIdx = currentPage * rowsPerPage;
      var slice = records.slice(startIdx, startIdx + rowsPerPage);

      var renderContent = function () {
        if (!slice.length) {
          tbody.innerHTML =
            '<tr><td colspan="' + options.colSpan + '" class="state-message">Không có dữ liệu hiển thị</td></tr>';
        } else {
          var html = '';
          for (var i = 0; i < slice.length; i++) {
            html += options.renderRow(slice[i]);
          }
          tbody.innerHTML = html;
        }
        renderPager(totalPages);
        restartProgressBar(totalPages);
      };

      if (animate) {
        tbody.classList.add('is-fading');
        setTimeout(function () {
          renderContent();
          tbody.classList.remove('is-fading');
        }, 220);
      } else {
        renderContent();
      }
    }

    function schedulePageRotation() {
      if (pageTimer) {
        clearInterval(pageTimer);
        pageTimer = null;
      }
      var totalPages = getTotalPages();
      if (totalPages <= 1) {
        restartProgressBar(1);
        return;
      }
      pageTimer = setInterval(function () {
        var pages = getTotalPages();
        if (pages <= 1) return;
        currentPage = (currentPage + 1) % pages;
        renderPage(true);
      }, pageIntervalMs);
    }

    function scheduleRefreshTimer() {
      if (refreshTimer) {
        clearInterval(refreshTimer);
      }
      refreshTimer = setInterval(syncAll, refreshIntervalMs);
    }

    function setStatus(ok, message) {
      if (statusDot) {
        statusDot.classList.toggle('is-error', !ok);
      }
      if (statusText) {
        statusText.textContent = message;
      }
    }

    function applyServerConfig(cfg) {
      if (!cfg || typeof cfg !== 'object') return;
      serverConfig = cfg;

      if (!urlApiOverride) {
        if (options.boardType === 'tygia' && cfg.tygiaApiUrl) {
          apiUrl = cfg.tygiaApiUrl;
        } else if (options.boardType === 'laisuat' && cfg.laisuatApiUrl) {
          apiUrl = cfg.laisuatApiUrl;
        }
      }

      if (!urlPageMsOverride && Number(cfg.pageIntervalSeconds) >= 3) {
        var newPageMs = Math.round(Number(cfg.pageIntervalSeconds) * 1000);
        if (newPageMs !== pageIntervalMs) {
          pageIntervalMs = newPageMs;
          schedulePageRotation();
        }
      }

      if (!urlRefreshMsOverride && Number(cfg.refreshIntervalSeconds) >= 5) {
        var newRefreshMs = Math.round(Number(cfg.refreshIntervalSeconds) * 1000);
        if (newRefreshMs !== refreshIntervalMs) {
          refreshIntervalMs = newRefreshMs;
          scheduleRefreshTimer();
        }
      }
    }

    function fetchServerConfig() {
      return fetch(buildApiUrl('api/config'), {
        method: 'GET',
        cache: 'no-store',
        headers: { 'Accept': 'application/json' }
      })
        .then(function (res) {
          if (!res.ok) return null;
          return res.json();
        })
        .then(function (cfg) {
          if (cfg) applyServerConfig(cfg);
          return cfg;
        })
        .catch(function () {
          return null;
        });
    }

    function fetchRatesData() {
      var url = buildApiUrl(apiUrl);
      return fetch(url, {
        method: 'GET',
        cache: 'no-store',
        headers: { 'Accept': 'application/json' }
      })
        .then(function (res) {
          if (!res.ok) {
            throw new Error('HTTP ' + res.status);
          }
          return res.json();
        })
        .then(function (data) {
          var rawList = Array.isArray(data && data.rateList) ? data.rateList : [];
          var list;
          if (options.boardType === 'tygia') {
            list = applyOrderAndFilter(
              rawList,
              serverConfig && serverConfig.currencies,
              DEFAULT_VCB_CURRENCY_ORDER,
              getCurrencyKey
            );
          } else if (options.boardType === 'laisuat') {
            list = applyOrderAndFilter(
              rawList,
              serverConfig && serverConfig.interestRates,
              DEFAULT_VCB_INTEREST_ORDER,
              getInterestKey
            );
          } else {
            list = rawList;
          }

          var prevTotalPages = getTotalPages();
          records = list;
          rowsPerPage = calculateRowsPerPage();

          var newTotalPages = getTotalPages();
          if (currentPage >= newTotalPages) {
            currentPage = 0;
          }

          if (updatedEl && data && data.updatedDate) {
            updatedEl.textContent = 'Cập nhật: ' + formatUpdatedDate(data.updatedDate);
          }

          var nowStr = new Date().toLocaleTimeString('vi-VN', { hour12: false });
          var sec = Math.round(refreshIntervalMs / 1000);
          setStatus(true, 'Đồng bộ lúc ' + nowStr + ' (tự động cập nhật mỗi ' + sec + ' giây)');

          renderPage(false);
          if (!pageTimer || prevTotalPages !== newTotalPages) {
            schedulePageRotation();
          }
        })
        .catch(function (err) {
          var nowStr = new Date().toLocaleTimeString('vi-VN', { hour12: false });
          setStatus(false, 'Lỗi kết nối API lúc ' + nowStr + ' (' + err.message + ')');
          if (!records.length) {
            tbody.innerHTML =
              '<tr><td colspan="' + options.colSpan + '" class="state-message">Không thể tải dữ liệu từ API. Hệ thống sẽ tự động thử lại...</td></tr>';
          }
        });
    }

    function syncAll() {
      fetchServerConfig().then(fetchRatesData);
    }

    var resizeTimer = null;
    window.addEventListener('resize', function () {
      clearTimeout(resizeTimer);
      resizeTimer = setTimeout(function () {
        var newRows = calculateRowsPerPage();
        if (newRows !== rowsPerPage) {
          rowsPerPage = newRows;
          currentPage = 0;
          renderPage(false);
          schedulePageRotation();
        }
      }, 180);
    });

    rowsPerPage = calculateRowsPerPage();
    syncAll();
    scheduleRefreshTimer();
  }

  window.RatesBoard = {
    init: initRatesBoard,
    formatNumber: formatNumber,
    formatPercent: formatPercent,
    escapeHtml: escapeHtml,
    buildApiUrl: buildApiUrl,
    getInterestKey: getInterestKey,
    getCurrencyKey: getCurrencyKey,
    DEFAULT_VCB_CURRENCY_ORDER: DEFAULT_VCB_CURRENCY_ORDER,
    DEFAULT_VCB_INTEREST_ORDER: DEFAULT_VCB_INTEREST_ORDER
  };
})();
