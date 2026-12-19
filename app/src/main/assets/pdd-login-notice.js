;(function () {
 'use strict';
 if (window.top !== window || location.origin !== 'https://m.pinduoduo.net' || location.pathname !== '/login.html') return;
 if (window.HandyPddLoginNotice) {window.HandyPddLoginNotice.update();return;}
 var queued=false;
 var phoneTitle='推荐使用扫码登录（双端同时在线）';
 var phoneDesc='拼多多扫码登录仅支持摄像头实拍，不支持相册选图，需要两台设备配合：点击下方「扫码登录」生成二维码后，用另一台已登录拼多多 App 的手机直接打开「扫一扫」对准本机屏幕扫码确认（或将二维码发到电脑/平板屏幕，再用本机拼多多摄像头扫码），不会挤掉本机 App。';
 var message='提示：若身边只有一台手机，可先用小号短信登录后在「待取包裹 → 添加手机号」绑定大号；直接用大号手机号验证码登录会把本机拼多多 App 挤下线（登录态仅保存在本机，不上传个人信息）。';
 var css=`
#hc-pdd-login-notice-style {display:none}
#login .main.hc-pdd-login-surface {height:auto!important;min-height:100%}
#login .main.hc-pdd-login-surface .login-footer {height:auto!important;min-height:0}
#login .container.hc-pdd-login-surface {overflow-y:auto!important}
.hc-pdd-phone-banner {display:block;box-sizing:border-box;margin:12px 16px 8px;padding:10px 14px;border-radius:12px;background:#eff6ff;border:1px solid #bfdbfe;font:400 12px/1.6 -apple-system,BlinkMacSystemFont,"Segoe UI",sans-serif;text-align:left;color:#334155;white-space:normal;word-break:normal;overflow-wrap:anywhere}
.hc-pdd-phone-banner strong {display:block;font-size:13px;font-weight:650;color:#1d4ed8;margin-bottom:2px}
html[data-hc-theme="dark"] .hc-pdd-phone-banner {background:#172554;border-color:#1e3a8a;color:#cbd5e1}
html[data-hc-theme="dark"] .hc-pdd-phone-banner strong {color:#93c5fd}
.hc-pdd-login-notice {display:block;box-sizing:border-box;position:relative;margin:20px auto 24px;padding:0 24px;max-width:540px;font:400 12px/1.7 -apple-system,BlinkMacSystemFont,"Segoe UI",sans-serif;text-align:left;color:#747b86;white-space:normal;word-break:normal;overflow-wrap:anywhere}
html[data-hc-theme="dark"] .hc-pdd-login-notice {color:#a7b0be}
`;
 function update() {
  queued=false;
  if (!document.documentElement || location.pathname !== '/login.html') return;
  if (!document.getElementById('hc-pdd-login-notice-style')) {
   var style=document.createElement('style');style.id='hc-pdd-login-notice-style';style.textContent=css;
   (document.head||document.documentElement).appendChild(style);
  }
  // The landing page and the official phone/SMS form are separate surfaces.
  // Add plain in-flow text under each, without moving or replacing form nodes.
  document.querySelectorAll('#login > .main,#login > .container').forEach(function (surface) {
   surface.classList.add('hc-pdd-login-surface');
   if (!surface.querySelector('.hc-pdd-phone-banner')) {
    var banner=document.createElement('div');banner.className='hc-pdd-phone-banner';
    var strong=document.createElement('strong');strong.textContent=phoneTitle;
    var span=document.createElement('span');span.textContent=phoneDesc;
    banner.appendChild(strong);banner.appendChild(span);
    surface.insertBefore(banner, surface.firstChild);
   }
   if (surface.querySelector('.hc-pdd-login-notice')) return;
   var note=document.createElement('p');note.className='hc-pdd-login-notice';note.textContent=message;
   surface.appendChild(note);
  });
 }
 new MutationObserver(function(records) {
  if (queued || !records.some(function(r){return !r.target.closest || !r.target.closest('.hc-pdd-login-notice,.hc-pdd-phone-banner,#hc-pdd-login-notice-style');})) return;
  queued=true;setTimeout(update,0);
 }).observe(document,{childList:true,subtree:true});
 window.HandyPddLoginNotice={update:update};update();
})();
