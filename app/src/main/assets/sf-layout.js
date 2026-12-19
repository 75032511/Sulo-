;(function () {
 'use strict';
 if (window.top !== window || location.origin !== 'https://mcs-mimp-web.sf-express.com') return;
 if (window.HandySfLayout) return;

 var shell = null, backBar = null, source = null;
 var sourceMode = false, active = true, authenticated = false, lastPhase = '';
 var lastVerification = null;
 var lastSignature = '', startedAt = Date.now();
 var observer = null, syncTimer = null, fallbackTimer = null, routeTimer = null;
 var identityZoom = null, darkOverride = null;
 var viewportMeta = null, originalViewport = null, createdViewport = false, viewportObserver = null;
 var cardsViewport = 'width=device-width, initial-scale=1, viewport-fit=cover';

 function isIdentityPath(pathname) {
  var p = (pathname || location.pathname || '').replace(/\/+$/, '').toLowerCase();
  return p.endsWith('/campuszoneid');
 }

 function isLoginPath(pathname) {
  var p = (pathname || location.pathname || '').toLowerCase();
  return p.indexOf('/login') !== -1;
 }

 function isDark() {
  if (darkOverride !== null) return darkOverride;
  if (typeof window.__HC_DARK__ === 'boolean') return window.__HC_DARK__;
  var attr = document.documentElement && document.documentElement.getAttribute('data-hc-theme');
  if (attr === 'dark') return true;
  if (attr === 'light') return false;
  return !!(window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches);
 }

 function setDark(dark) {
  darkOverride = !!dark;
  window.__HC_DARK__ = darkOverride;
  var root = document.documentElement;
  var bg = darkOverride ? '#0f1218' : '#f5f6f8';
  if (root) {
   root.setAttribute('data-hc-theme', darkOverride ? 'dark' : 'light');
   if (!sourceMode && !isLoginPath()) {
    root.style.setProperty('background', bg, 'important');
    root.style.setProperty('background-color', bg, 'important');
   }
  }
  if (document.body && !sourceMode && !isLoginPath()) {
   document.body.style.setProperty('background', bg, 'important');
   document.body.style.setProperty('background-color', bg, 'important');
  }
  return darkOverride;
 }
 window.HandyCodeSetDark = setDark;

 function phase(value) {
  if (lastPhase !== value) {
   lastPhase = value;
   console.info('__HANDYCODE_SF_LAYOUT__:' + value);
  }
 }

 function setCardViewport(enable) {
  if (!viewportMeta) {
   viewportMeta = document.querySelector('meta[name="viewport"]');
   createdViewport = !viewportMeta;
   if (!viewportMeta) {
    viewportMeta = document.createElement('meta');
    viewportMeta.name = 'viewport';
   }
   originalViewport = viewportMeta.getAttribute('content');
   if (typeof MutationObserver === 'function') {
    viewportObserver = new MutationObserver(function (records) {
     if (!sourceMode && (records || []).some(function (r) { return r.target === viewportMeta; })) {
      var val = viewportMeta.getAttribute('content');
      if (val !== cardsViewport) originalViewport = val;
     }
    });
    viewportObserver.observe(viewportMeta, { attributes: true, attributeFilter: ['content'] });
   }
  }
  if (enable) {
   viewportMeta.setAttribute('content', cardsViewport);
   if (!viewportMeta.isConnected && document.head) document.head.appendChild(viewportMeta);
  } else if (createdViewport) {
   viewportMeta.remove();
  } else if (originalViewport === null) {
   viewportMeta.removeAttribute('content');
  } else {
   viewportMeta.setAttribute('content', originalViewport);
  }
 }

 function maskPhone(text) {
  return String(text || '').trim().replace(/(1\d{2})\d{4}(\d{4})/g, '$1****$2');
 }

 function placeholderMarkup() {
  if (window.HandyPickupMotion && typeof window.HandyPickupMotion.loadingMarkup === 'function') {
   return '<div class="hc-sf-placeholder" aria-label="正在加载身份码">' + window.HandyPickupMotion.loadingMarkup() + '</div>';
  }
  return '<div class="hc-sf-placeholder" aria-label="正在加载身份码"><span>正在加载…</span></div>';
 }

 function findBarcodeContainer() {
  var root = document.getElementById('root') || document.body;
  if (!root) return null;
  var svg = root.querySelector('[class*="BarcodeComponent"] .code-content svg')
   || root.querySelector('[class*="CampusZoneId"] .code-content svg')
   || root.querySelector('.bar-code svg');
  if (!svg || !svg.querySelectorAll || svg.querySelectorAll('rect').length <= 5) return null;
  var wrap = svg.closest('[class*="BarcodeComponent"]') || svg.closest('.bar-code') || svg.parentElement;
  return { wrap: wrap, svg: svg };
 }

 function hasVisibleLoginForm() {
  if (isLoginPath()) return true;
  var root = document.getElementById('root') || document.body;
  if (!root) return false;
  var inputs = root.querySelectorAll('input:not([type="hidden"])');
  for (var i = 0; i < inputs.length; i++) {
   var rect = inputs[i].getBoundingClientRect();
   if (rect.width > 40 && rect.height > 16) return true;
  }
  return false;
 }

 function ensureStyles() {
  if (document.getElementById('hc-sf-style')) return;
  var style = document.createElement('style');
  style.id = 'hc-sf-style';
  style.textContent = `
html.hc-sf-card-mode{box-sizing:border-box!important;width:100%!important;min-width:0!important;max-width:100%!important;height:auto!important;min-height:100vh!important;background:#f5f6f8!important;overflow-x:hidden!important;overflow-y:auto!important}
html.hc-sf-card-mode body{box-sizing:border-box!important;width:100%!important;min-width:0!important;max-width:100%!important;display:block!important;height:auto!important;min-height:100vh!important;margin:0!important;padding:12px 10px 24px!important;background:#f5f6f8!important;overflow-x:hidden!important;overflow-y:auto!important;font-size:14px!important;transition:background-color .2s}
html.hc-sf-card-mode:not(.hc-sf-source-mode) body>:not(#hc-sf-shell):not(#hc-sf-back):not([data-hc-sf-source]):not(script):not(style){display:none!important}
html.hc-sf-card-mode:not(.hc-sf-source-mode) [data-hc-sf-source]{position:fixed!important;left:-100000px!important;top:0!important;width:100vw!important;height:100vh!important;transform:translateZ(0)!important;pointer-events:none!important;visibility:hidden!important}
#hc-sf-shell{--hc-action-ink:#536071;--hc-card-surface:#fff;color:#242b37;font:14px/1.5 system-ui,-apple-system,sans-serif;overflow:visible;touch-action:pan-y;font-size:14px}
#hc-sf-shell *{box-sizing:border-box}
.hc-sf-card{margin-bottom:14px;border:1px solid #e9ecf0;border-radius:16px;background:#fff;overflow:visible;transition:background-color .2s,border-color .2s}
.hc-sf-heading{display:flex;align-items:center;justify-content:space-between;height:53px;padding:12px 14px;border-bottom:1px solid #f0f2f5}
.hc-sf-heading h2{margin:0;font-size:16px;font-weight:650;line-height:20px;white-space:nowrap}
.hc-sf-heading-actions{display:flex;align-items:center;gap:12px;white-space:nowrap}
.hc-sf-heading button,.hc-sf-heading a{border:0;background:none;color:var(--hc-action-ink);padding:5px 0;font:inherit;font-size:12px;line-height:16px;text-decoration:none}
.hc-sf-heading button:disabled{color:#8a929f}
.hc-sf-heading-actions :is(button,a):not([hidden]) ~ :is(button,a):not([hidden]){position:relative}
.hc-sf-heading-actions :is(button,a):not([hidden]) ~ :is(button,a):not([hidden])::before{content:'';position:absolute;left:-6px;top:50%;height:10px;border-left:1px solid #d0d7e0;transform:translateY(-50%)}
#hc-sf-identity{position:relative;min-height:var(--hc-identity-height,202px);padding:10px;display:flex;align-items:center;justify-content:center;overflow:visible}
#hc-sf-identity[data-ready] > div{opacity:1}
.hc-sf-code{display:flex;flex-direction:column;align-items:center;width:100%;gap:8px;padding:4px 8px}
.hc-sf-phone{margin:0;font-size:14px;line-height:20px;font-weight:500;text-align:center;color:inherit}
.hc-sf-barcode{display:flex;flex-direction:column;align-items:center;width:100%;background:#fff!important;padding:10px 12px!important;border-radius:10px!important;outline:none}
.hc-sf-barcode svg{display:block!important;width:100%!important;max-width:100%!important;height:96px!important;transform:none!important}
.hc-sf-number{margin:4px 0 0;font-size:14px;line-height:18px;letter-spacing:1.2px;font-weight:600;color:#11192d!important;font-variant-numeric:tabular-nums;text-align:center}
.hc-sf-tips{margin:0;font-size:12px;line-height:18px;color:#697386;text-align:center}
.hc-sf-placeholder{display:flex;flex-direction:column;align-items:center;justify-content:center;height:100%;gap:12px;padding:10px 8px;overflow:hidden}
.hc-sf-fs-bar{padding:0 14px 12px}
.hc-sf-fs-btn{display:flex;align-items:center;justify-content:center;width:100%;min-height:38px;border:0;border-radius:10px;background:#eff6ff;color:#1d4ed8;font:600 13px/1 system-ui,sans-serif}
#hc-logout{display:flex;align-items:center;justify-content:center;width:min(100%,280px);min-height:44px;margin:16px auto 0;padding:8px 14px;border:1px solid #b9c3d0;border-radius:10px;color:#536071;font-size:14px;text-decoration:none}
#hc-sf-back{position:fixed;left:0;right:0;top:0;height:44px;z-index:2147483647;background:#fff;border-bottom:1px solid #e9ecf0;display:flex;align-items:center;padding:0 14px}
#hc-sf-back button{background:none;border:0;color:#536071;font:14px system-ui,sans-serif;padding:6px 0}
html.hc-sf-card-mode[data-hc-theme="dark"],html.hc-sf-card-mode[data-hc-theme="dark"] body,html.hc-sf-card-mode[data-hc-theme="dark"] #hc-sf-shell{background:#0f1218!important;background-color:#0f1218!important;color-scheme:dark}
html[data-hc-theme="dark"] #hc-sf-shell{--hc-card-surface:#181c24;color:#e6eaf2}
html[data-hc-theme="dark"] .hc-sf-card{background:#181c24;border-color:#262c36}
html[data-hc-theme="dark"] .hc-sf-heading{border-bottom-color:#232833;color:#e6eaf2}
html[data-hc-theme="dark"] .hc-sf-heading button,html[data-hc-theme="dark"] .hc-sf-heading a,html[data-hc-theme="dark"] #hc-sf-back button{color:#ff855e}
html[data-hc-theme="dark"] .hc-sf-heading-actions ::before{border-color:#465164}
html[data-hc-theme="dark"] .hc-sf-tips{color:#949eb0}
html[data-hc-theme="dark"] .hc-sf-fs-btn{background:#172554;color:#93c5fd}
html[data-hc-theme="dark"] #hc-logout{border-color:#58657a;color:#bcc6d6}
html[data-hc-theme="dark"] #hc-sf-back{background:#181c24;border-bottom-color:#262c36}
@media(prefers-color-scheme:dark){
 html.hc-sf-card-mode:not([data-hc-theme="light"]),html.hc-sf-card-mode:not([data-hc-theme="light"]) body,html.hc-sf-card-mode:not([data-hc-theme="light"]) #hc-sf-shell{background:#0f1218!important;background-color:#0f1218!important;color-scheme:dark}
 html:not([data-hc-theme="light"]) #hc-sf-shell{--hc-card-surface:#181c24;color:#e6eaf2}
 html:not([data-hc-theme="light"]) .hc-sf-card{background:#181c24;border-color:#262c36}
 html:not([data-hc-theme="light"]) .hc-sf-heading{border-bottom-color:#232833;color:#e6eaf2}
 html:not([data-hc-theme="light"]) .hc-sf-heading button,html:not([data-hc-theme="light"]) .hc-sf-heading a,html:not([data-hc-theme="light"]) #hc-sf-back button{color:#ff855e}
 html:not([data-hc-theme="light"]) .hc-sf-tips{color:#949eb0}
 html:not([data-hc-theme="light"]) .hc-sf-fs-btn{background:#172554;color:#93c5fd}
 html:not([data-hc-theme="light"]) #hc-logout{border-color:#58657a;color:#bcc6d6}
 html:not([data-hc-theme="light"]) #hc-sf-back{background:#181c24;border-bottom-color:#262c36}
}
#hc-sf-shell[hidden],#hc-sf-back[hidden],.hc-sf-fs-bar[hidden]{display:none!important}
html.hc-sf-fullscreen,html.hc-sf-fullscreen body{height:100%!important;overflow:hidden!important}
html.hc-sf-fullscreen #hc-sf-shell{min-height:100%;padding:8px 10px 10px;display:flex;flex-direction:column}
html.hc-sf-fullscreen #hc-logout,html.hc-sf-fullscreen .hc-sf-heading,html.hc-sf-fullscreen .hc-sf-fs-bar{display:none!important}
html.hc-sf-fullscreen .hc-sf-card{flex:1;margin-bottom:0;display:flex;flex-direction:column;border-color:transparent}
html.hc-sf-fullscreen #hc-sf-identity{flex:1}
html.hc-sf-source-mode,html.hc-sf-source-mode body{overflow:hidden!important}
html.hc-sf-source-mode [data-hc-sf-source]{position:fixed!important;left:0!important;top:44px!important;width:100vw!important;height:calc(100vh - 44px)!important;overflow:auto!important;pointer-events:auto!important;visibility:visible!important}
`;
  (document.head || document.documentElement).appendChild(style);
 }

 function ensureShell() {
  if (shell || !document.body) return;
  ensureStyles();
  source = document.getElementById('root');
  if (source) source.setAttribute('data-hc-sf-source', '');

  shell = document.createElement('main');
  shell.id = 'hc-sf-shell';
  shell.hidden = true;
  shell.innerHTML = ''
   + '<section class="hc-sf-card">'
   + ' <div class="hc-sf-heading">'
   + '  <h2>身份码</h2>'
   + '  <div class="hc-sf-heading-actions">'
   + '   <button type="button" data-hc-sf-source-btn="1">原网页</button>'
   + '   <button type="button" data-hc-sf-refresh="identity">刷新</button>'
   + '  </div>'
   + ' </div>'
   + ' <div id="hc-sf-identity">' + placeholderMarkup() + '</div>'
   + ' <div class="hc-sf-fs-bar" hidden><button type="button" class="hc-sf-fs-btn">全屏展示身份码</button></div>'
   + '</section>';

  var logout = document.createElement('a');
  logout.id = 'hc-logout';
  logout.href = 'https://handycode.invalid/actions/logout';
  logout.setAttribute('role', 'button');
  logout.textContent = '退出登录';
  logout.hidden = true;
  shell.appendChild(logout);
  document.body.appendChild(shell);

  backBar = document.createElement('div');
  backBar.id = 'hc-sf-back';
  backBar.hidden = true;
  backBar.innerHTML = '<button type="button">‹ 返回身份码卡片</button>';
  backBar.querySelector('button').addEventListener('click', function () {
   if (sourceMode) {
    sourceMode = false;
    syncPresentation();
   }
  });
  document.body.appendChild(backBar);

  var mount = document.getElementById('hc-sf-identity');
  if (window.HandyPickupMotion && typeof window.HandyPickupMotion.bindZoom === 'function') {
   identityZoom = window.HandyPickupMotion.bindZoom(mount, '.hc-sf-barcode');
  }

  var fsBtn = shell.querySelector('.hc-sf-fs-btn');
  if (fsBtn) {
   fsBtn.addEventListener('click', function () {
    console.info('__HANDYCODE_SF_FULLSCREEN__:open');
   });
  }

  var srcBtn = shell.querySelector('[data-hc-sf-source-btn]');
  if (srcBtn) {
   srcBtn.addEventListener('click', function () {
    sourceMode = true;
    syncPresentation();
   });
  }

  var refreshBtn = shell.querySelector('[data-hc-sf-refresh="identity"]');
  if (refreshBtn) {
   refreshBtn.addEventListener('click', function () {
    refreshBtn.disabled = true;
    refreshBtn.textContent = '刷新中';
    lastSignature = '';
    if (window.HandyPickupMotion && typeof window.HandyPickupMotion.reset === 'function') {
     window.HandyPickupMotion.reset(mount);
    }
    delete mount.dataset.ready;
    mount.innerHTML = placeholderMarkup();
    syncFsBar();
    console.info('__HANDYCODE_SF_REFRESH__:identity');
   });
  }

  var fsTimer = 0;
  window.HandySfSetFullscreen = function (on) {
   var fsOn = !!on;
   clearTimeout(fsTimer);
   document.documentElement.classList.toggle('hc-sf-fullscreen', fsOn);
   if (fsOn) window.scrollTo(0, 0);
   requestAnimationFrame(function () {
    requestAnimationFrame(function () {
     if (identityZoom) identityZoom.setExpanded(fsOn);
     if (fsOn) {
      fsTimer = setTimeout(function () {
       if (document.documentElement.classList.contains('hc-sf-fullscreen') && identityZoom) {
        identityZoom.setExpanded(true);
       }
      }, 140);
     }
    });
   });
  };
 }

 function syncFsBar() {
  if (!shell) return;
  var fsBar = shell.querySelector('.hc-sf-fs-bar');
  var mount = document.getElementById('hc-sf-identity');
  if (!fsBar || !mount) return;
  fsBar.hidden = !(mount.dataset.ready && mount.querySelector('.hc-sf-barcode'));
 }

 function cloneCleanSvg(svg) {
  var clone = svg.cloneNode(true);
  if (!clone.getAttribute('viewBox')) {
   var w = parseFloat(svg.getAttribute('width')) || 0;
   var h = parseFloat(svg.getAttribute('height')) || 0;
   if ((!w || !h) && typeof svg.getBBox === 'function') {
    try {
     var box = svg.getBBox();
     if (box && box.width > 0 && box.height > 0) {
      clone.setAttribute('viewBox', box.x + ' ' + box.y + ' ' + box.width + ' ' + box.height);
     }
    } catch (ignored) {}
   } else if (w > 0 && h > 0) {
    clone.setAttribute('viewBox', '0 0 ' + w + ' ' + h);
   }
  }
  clone.removeAttribute('width');
  clone.removeAttribute('height');
  clone.setAttribute('preserveAspectRatio', 'xMidYMid meet');
  return clone;
 }

 function renderIdentityCard(found) {
  var mount = document.getElementById('hc-sf-identity');
  if (!mount || !found) return false;
  var wrap = found.wrap;
  var mobileEl = wrap ? wrap.querySelector('.mobile') : null;
  var numberEl = wrap ? wrap.querySelector('.number') : null;
  var phoneText = maskPhone(mobileEl ? mobileEl.textContent : '');
  var numberText = numberEl ? numberEl.textContent.trim() : '';
  var svgHtml = found.svg.outerHTML || '';
  var sig = phoneText + '|' + numberText + '|' + svgHtml;
  if (sig === lastSignature && mount.dataset.ready) return true;

  var refreshBtn = shell.querySelector('[data-hc-sf-refresh="identity"]');
  if (refreshBtn) {
   refreshBtn.disabled = false;
   refreshBtn.textContent = '刷新';
  }

  var card = document.createElement('div');
  card.className = 'hc-sf-code';

  if (phoneText) {
   var phone = document.createElement('p');
   phone.className = 'hc-sf-phone';
   phone.textContent = phoneText;
   card.appendChild(phone);
  }

  var barcodeBox = document.createElement('div');
  barcodeBox.className = 'hc-sf-barcode';
  barcodeBox.setAttribute('data-hc-barcode', '1');
  barcodeBox.appendChild(cloneCleanSvg(found.svg));
  if (numberText) {
   var num = document.createElement('p');
   num.className = 'hc-sf-number';
   num.textContent = numberText;
   barcodeBox.appendChild(num);
  }
  card.appendChild(barcodeBox);

  var tips = document.createElement('p');
  tips.className = 'hc-sf-tips';
  tips.textContent = '点击条形码可放大 · 出示给驿站扫描取件';
  card.appendChild(tips);

  if (window.HandyPickupMotion && typeof window.HandyPickupMotion.replace === 'function') {
   window.HandyPickupMotion.replace(mount, card);
  } else {
   mount.replaceChildren(card);
   mount.dataset.ready = 'true';
  }
  lastSignature = sig;
  syncFsBar();
  return true;
 }

 function reportVerification() {
  var selectors = '#tcaptcha_transform,#tcaptcha_iframe,[id*="captcha"],[class*="captcha"],[class*="verify"],[class*="slider"],[class*="nc_"],iframe';
  var nodes = document.querySelectorAll(selectors);
  var visible = false;
  for (var i = 0; i < nodes.length; i++) {
   var el = nodes[i];
   if (!el || (shell && shell.contains(el))) continue;
   var style = getComputedStyle(el);
   if (style.display === 'none' || style.visibility === 'hidden' || Number(style.opacity) === 0) continue;
   var rect = el.getBoundingClientRect();
   if (rect.width > 40 && rect.height > 40) {
    visible = true;
    break;
   }
  }
  if (visible !== lastVerification) {
   lastVerification = visible;
   console.info('__HANDYCODE_SF_VERIFICATION__:' + (visible ? 'open' : 'closed'));
  }
 }

 function syncPresentation() {
  ensureShell();
  reportVerification();
  if (!shell) return;
  if (!source) {
   source = document.getElementById('root');
   if (source) source.setAttribute('data-hc-sf-source', '');
  }

  var onIdentity = isIdentityPath();
  var found = onIdentity ? findBarcodeContainer() : null;
  var loginVisible = hasVisibleLoginForm();
  var root = document.documentElement;

  if (loginVisible || !onIdentity) {
   if (authenticated && isLoginPath()) {
    authenticated = false;
    console.info('__HANDYCODE_SF_AUTH__:signed-out');
   }
   sourceMode = false;
   root.classList.remove('hc-sf-card-mode', 'hc-sf-source-mode', 'hc-sf-fullscreen');
   setCardViewport(false);
   shell.hidden = true;
   if (backBar) backBar.hidden = true;
   if (loginVisible) phase('login');
   else phase('source');
   return;
  }

  if (sourceMode) {
   root.classList.add('hc-sf-card-mode', 'hc-sf-source-mode');
   setCardViewport(false);
   shell.hidden = true;
   if (backBar) backBar.hidden = false;
   phase('source');
   return;
  }

  if (found) {
   root.classList.add('hc-sf-card-mode');
   root.classList.remove('hc-sf-source-mode');
   setCardViewport(true);
   shell.hidden = false;
   if (backBar) backBar.hidden = true;
   setDark(isDark());
   var ready = renderIdentityCard(found);
   var logout = shell.querySelector('#hc-logout');
   if (logout) logout.hidden = false;
   if (!authenticated) {
    authenticated = true;
    console.info('__HANDYCODE_SF_AUTH__:signed-in');
   }
   if (ready) phase('cards');
   return;
  }

  // On /campusZoneId waiting for data or login redirect.
  if (Date.now() - startedAt > 8000) {
   root.classList.remove('hc-sf-card-mode', 'hc-sf-source-mode');
   setCardViewport(false);
   shell.hidden = true;
   if (backBar) backBar.hidden = true;
   phase('source');
  } else {
   root.classList.add('hc-sf-card-mode');
   root.classList.remove('hc-sf-source-mode');
   setCardViewport(true);
   shell.hidden = false;
   if (backBar) backBar.hidden = true;
   setDark(isDark());
   phase('loading');
  }
 }

 function scheduleSync() {
  if (!active || document.hidden) return;
  if (syncTimer) return;
  syncTimer = setTimeout(function () {
   syncTimer = null;
   syncPresentation();
  }, 60);
 }

 function onRouteChange() {
  if (isIdentityPath() && !findBarcodeContainer()) {
   startedAt = Date.now();
  }
  clearTimeout(routeTimer);
  scheduleSync();
  routeTimer = setTimeout(scheduleSync, 260);
 }

 function hookHistory() {
  if (window.__hcSfHistoryHooked) return;
  window.__hcSfHistoryHooked = true;
  ['pushState', 'replaceState'].forEach(function (fn) {
   var orig = history[fn];
   if (typeof orig === 'function') {
    history[fn] = function () {
     var res = orig.apply(this, arguments);
     onRouteChange();
     return res;
    };
   }
  });
  window.addEventListener('popstate', onRouteChange);
  window.addEventListener('hashchange', onRouteChange);
 }

 function setActive(value) {
  active = !!value;
  document.documentElement.toggleAttribute('data-hc-loading-paused', !active);
  if (active && !document.hidden) scheduleSync();
 }

 function back() {
  if (!sourceMode) return false;
  sourceMode = false;
  syncPresentation();
  return true;
 }

 function metrics() {
  if (!shell || shell.hidden) return null;
  var mount = document.getElementById('hc-sf-identity');
  var heading = shell.querySelector('.hc-sf-heading');
  var card = shell.querySelector('.hc-sf-card');
  if (!mount || !heading || !card) return null;
  var ready = !!mount.dataset.ready;
  var settled = !window.HandyPickupMotion || window.HandyPickupMotion.isSettled(mount);
  return {
   width: window.innerWidth || 0,
   top: card.getBoundingClientRect().top,
   body: mount.getBoundingClientRect().height,
   heading: heading.getBoundingClientRect().height,
   ready: ready,
   settled: settled
  };
 }

 function boot() {
  hookHistory();
  ensureShell();
  syncPresentation();
  if (!observer && typeof MutationObserver === 'function') {
   observer = new MutationObserver(scheduleSync);
   observer.observe(document.documentElement || document, { subtree: true, childList: true });
  }
  if (!fallbackTimer) {
   fallbackTimer = setInterval(function () {
    if (active && !document.hidden) syncPresentation();
   }, 500);
  }
  window.addEventListener('pagehide', function () {
   if (observer) observer.disconnect();
   if (viewportObserver) viewportObserver.disconnect();
   clearInterval(fallbackTimer);
   clearTimeout(syncTimer);
   clearTimeout(routeTimer);
  }, { once: true });
 }

 window.HandySfLayout = {
  update: syncPresentation,
  back: back,
  setActive: setActive,
  setDark: setDark,
  metrics: metrics
 };

 if (document.body) boot();
 else document.addEventListener('DOMContentLoaded', boot, { once: true });
})();
