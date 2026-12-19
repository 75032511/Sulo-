package com.fairycrane.handycode;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.net.http.SslError;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.webkit.ConsoleMessage;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Collections;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import org.json.JSONException;
import org.json.JSONObject;

/** SF Express campus identity code H5 page matching Pinduoduo's card presentation. */
final class SfPage extends LinearLayout {
    static final String ENTRY = "https://mcs-mimp-web.sf-express.com/origin/a/mimp-member-right/campusZoneId";
    private static final Set<String> SF_SCRIPT_ORIGINS = Collections.singleton("https://mcs-mimp-web.sf-express.com");

    private WebView web;
    private final TextView status;
    private final LinearLayout actions;
    private final FrameLayout content;
    private final PickupLoadingView cover;
    private final Button retryBtn;
    private final Consumer<Boolean> sessionChanged;
    private final Runnable requestLogout;

    private String motionScript;
    private String layoutScript;
    private long navigation;
    private long coverStarted;
    private boolean pageCommitted;
    private boolean coverFading;
    private boolean sourceMode;
    private boolean cardLayout;
    private boolean signedIn;
    private boolean loginVisible;
    private boolean verificationVisible;
    private boolean destroyed;
    private boolean prewarming;
    private boolean dark;
    private Runnable presentationWatch;
    private Runnable onSettled;
    private Runnable onRequestFullscreen;

    SfPage(Context context, Consumer<Boolean> sessionChanged, Runnable requestLogout) {
        super(context);
        this.sessionChanged = sessionChanged;
        this.requestLogout = requestLogout;
        setOrientation(VERTICAL);
        dark = AppTheme.systemDefault(context) == AppTheme.MODE_DARK;
        setBackgroundColor(AppTheme.bg(dark));

        actions = new LinearLayout(context);
        actions.setPadding(dp(12), dp(4), dp(12), dp(4));
        actions.setGravity(Gravity.CENTER_VERTICAL);
        status = new TextView(context);
        status.setTextSize(12);
        status.setTextColor(AppTheme.muted(dark));
        status.setText("正在打开顺丰身份码…");
        actions.addView(status, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        retryBtn = action("重试");
        retryBtn.setOnClickListener(view -> reload());
        actions.addView(retryBtn);
        addView(actions);
        actions.setVisibility(View.GONE);

        content = new FrameLayout(context);
        content.setBackgroundColor(AppTheme.bg(dark));
        cover = new PickupLoadingView(context, true, true);
        cover.setDark(dark);
        content.addView(cover, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        addView(content, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));

        setDark(dark);
        try {
            AssetManager assets = context.getAssets();
            motionScript = WebAssets.readText(assets, "pickup-motion.js");
            layoutScript = WebAssets.readText(assets, "sf-layout.js");
        } catch (IOException unavailable) {
            actions.setVisibility(View.VISIBLE);
            status.setText("无法读取顺丰网页兼容资源，请重新安装");
        }
    }

    static boolean isSfAllowed(String raw) {
        URI uri = httpsUri(raw);
        if (uri == null) return false;
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        return "sf-express.com".equals(host) || host.endsWith(".sf-express.com");
    }

    static boolean isSfIdentityUrl(String raw) {
        URI uri = httpsUri(raw);
        if (uri == null || !isSfAllowed(raw)) return false;
        String path = uri.getPath();
        if (path == null) return false;
        while (path.endsWith("/") && path.length() > 1) {
            path = path.substring(0, path.length() - 1);
        }
        return path.toLowerCase(Locale.ROOT).endsWith("/campuszoneid");
    }

    static boolean isSfLoginUrl(String raw) {
        URI uri = httpsUri(raw);
        if (uri == null || !isSfAllowed(raw)) return false;
        String path = uri.getPath();
        return path != null && path.toLowerCase(Locale.ROOT).contains("/login");
    }

    private static URI httpsUri(String raw) {
        if (raw == null || raw.isEmpty() || raw.length() > 8192) return null;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (Character.isISOControl(c) || Character.isWhitespace(c) || c == '\\') return null;
        }
        try {
            URI uri = new URI(raw);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getRawUserInfo() != null
                    || (uri.getPort() != -1 && uri.getPort() != 443)) {
                return null;
            }
            String host = uri.getHost();
            return host == null || host.isEmpty() ? null : uri;
        } catch (URISyntaxException ignored) {
            return null;
        }
    }

    void setOnSettled(Runnable listener) {
        onSettled = listener;
    }

    void setOnRequestFullscreen(Runnable listener) {
        onRequestFullscreen = listener;
    }

    private void notifySettled() {
        Runnable listener = onSettled;
        if (listener != null) listener.run();
    }

    void checkVisibleScanCode(ValueCallback<String> callback) {
        if (web == null || sourceMode || cover.getVisibility() == View.VISIBLE || !pageCommitted) {
            callback.onReceiveValue("false");
            return;
        }
        web.evaluateJavascript(ScanCodeVisibility.SCRIPT, callback);
    }

    void setDark(boolean value) {
        dark = value;
        setBackgroundColor(AppTheme.bg(dark));
        if (content != null) content.setBackgroundColor(AppTheme.bg(dark));
        actions.setBackgroundColor(AppTheme.surface(dark));
        status.setTextColor(AppTheme.muted(dark));
        retryBtn.setTextColor(AppTheme.accentText(dark));
        cover.setDark(dark);
        if (web != null) {
            web.setBackgroundColor(AppTheme.bg(dark));
            syncDark(web);
        }
    }

    static boolean shouldBlockSwipe(boolean signedIn, boolean loginVisible, boolean verificationVisible, String url) {
        return !signedIn || loginVisible || verificationVisible || isSfLoginUrl(url);
    }

    boolean blocksPageSwipe() {
        String currentUrl = web != null ? web.getUrl() : null;
        return shouldBlockSwipe(signedIn, loginVisible, verificationVisible, currentUrl);
    }

    private void syncDark(WebView view) {
        if (view == null || destroyed) return;
        String script = "(function(d){"
                + "window.__HC_DARK__=d;"
                + "var root=document.documentElement;"
                + "if(root)root.setAttribute('data-hc-theme',d?'dark':'light');"
                + "if(typeof window.HandyCodeSetDark==='function')window.HandyCodeSetDark(d);"
                + "})(" + dark + ");";
        view.evaluateJavascript(script, null);
    }

    private String combinedLayoutScript() {
        if (motionScript == null || layoutScript == null) return null;
        return "window.__HC_DARK__=" + dark + ";\n" + motionScript + "\n" + layoutScript;
    }

    private void injectLayout(WebView view) {
        if (view == null || destroyed) return;
        String script = combinedLayoutScript();
        if (script != null) {
            view.evaluateJavascript(script + "\nwindow.HandySfLayout&&window.HandySfLayout.update();", null);
        }
        syncDark(view);
    }

    private Button action(String title) {
        Button button = new Button(getContext());
        button.setText(title);
        button.setTextSize(12);
        button.setAllCaps(false);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        return button;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void showCover() {
        coverStarted = SystemClock.elapsedRealtime();
        stopPresentationWatch();
        coverFading = false;
        cover.animate().cancel();
        cover.resetGeometry();
        cover.setAlpha(1f);
        cover.setVisibility(View.VISIBLE);
        cover.invalidate();
    }

    private void stopPresentationWatch() {
        if (presentationWatch != null) removeCallbacks(presentationWatch);
        presentationWatch = null;
    }

    private void revealPreparedPage(WebView view, boolean morphCard, float width, float top, float body, float heading) {
        if (view == null || web != view || !pageCommitted || coverFading || cover.getVisibility() != View.VISIBLE) return;
        final long expected = navigation;
        view.postVisualStateCallback(expected, new WebView.VisualStateCallback() {
            @Override
            public void onComplete(long requestId) {
                if (destroyed || web != view || navigation != expected || coverFading
                        || cover.getVisibility() != View.VISIBLE) {
                    return;
                }
                coverFading = true;
                stopPresentationWatch();
                if (prewarming) {
                    cover.setAnimating(false);
                    cover.setVisibility(View.GONE);
                    cover.setAlpha(1f);
                    pausePage();
                    notifySettled();
                    return;
                }
                Runnable reveal = () -> {
                    if (destroyed || web != view || navigation != expected) return;
                    cover.animate().alpha(0f).setDuration(PickupLoadingView.FADE_DURATION).withEndAction(() -> {
                        if (!destroyed && navigation == expected) {
                            cover.setVisibility(View.GONE);
                            notifySettled();
                        }
                    }).start();
                };
                if (morphCard) cover.morphIdentityTo(width, top, body, heading, reveal);
                else reveal.run();
            }
        });
    }

    private void revealIdentityCard(WebView view) {
        if (view == null || web != view || destroyed) return;
        syncDark(view);
        if (!pageCommitted || coverFading || cover.getVisibility() != View.VISIBLE) return;
        final long expected = navigation;
        view.evaluateJavascript(
                "(function(){return window.HandySfLayout&&window.HandySfLayout.metrics?window.HandySfLayout.metrics():null;})()",
                result -> {
                    if (destroyed || web != view || navigation != expected || coverFading
                            || cover.getVisibility() != View.VISIBLE) {
                        return;
                    }
                    if (result != null && !"null".equals(result)) {
                        try {
                            JSONObject m = new JSONObject(result);
                            float width = (float) m.optDouble("width", 0);
                            float expectedWidth = view.getWidth() / getResources().getDisplayMetrics().density;
                            boolean ready = m.optBoolean("ready", false);
                            boolean settled = m.optBoolean("settled", false);
                            if (width > 0 && Math.abs(width - expectedWidth) <= 2 && ready && settled) {
                                revealPreparedPage(
                                        view,
                                        true,
                                        width,
                                        (float) m.optDouble("top", 12),
                                        (float) m.optDouble("body", 202),
                                        (float) m.optDouble("heading", 53));
                                return;
                            }
                        } catch (JSONException ignored) {}
                    }
                    if (SystemClock.elapsedRealtime() - coverStarted >= 8500) {
                        revealPreparedPage(view, false, 0, 0, 0, 0);
                    }
                });
    }

    private void watchPresentation(final WebView view) {
        stopPresentationWatch();
        final long expected = navigation;
        presentationWatch = new Runnable() {
            private int attempts;

            @Override
            public void run() {
                if (presentationWatch != this) return;
                if (destroyed || web != view || navigation != expected || coverFading
                        || cover.getVisibility() != View.VISIBLE || attempts++ >= 140) {
                    if (!destroyed && web == view && navigation == expected && !coverFading
                            && cover.getVisibility() == View.VISIBLE) {
                        revealPreparedPage(view, false, 0, 0, 0, 0);
                    }
                    stopPresentationWatch();
                    return;
                }
                if (cardLayout) {
                    revealIdentityCard(view);
                } else if (!isSfIdentityUrl(view.getUrl()) || sourceMode
                        || SystemClock.elapsedRealtime() - coverStarted >= 8500) {
                    revealPreparedPage(view, false, 0, 0, 0, 0);
                } else {
                    injectLayout(view);
                    revealIdentityCard(view);
                }
                if (presentationWatch == this) postDelayed(this, 100);
            }
        };
        postDelayed(presentationWatch, 80);
    }

    void showPage() {
        if (destroyed || motionScript == null || layoutScript == null) return;
        prewarming = false;
        cover.setAnimating(cover.getVisibility() == View.VISIBLE);
        setProjectionActive(true);
        if (web != null) {
            web.onResume();
            syncDark(web);
            return;
        }
        ensureWeb();
    }

    void prewarmPage() {
        if (destroyed || motionScript == null || layoutScript == null || web != null) return;
        prewarming = true;
        cover.setAnimating(false);
        setProjectionActive(true);
        ensureWeb();
    }

    private void ensureWeb() {
        if (web != null) return;
        web = new WebView(getContext());
        web.setBackgroundColor(AppTheme.bg(dark));
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setOnTouchListener((v, event) -> {
            if (event != null && blocksPageSwipe()
                    && (event.getActionMasked() == MotionEvent.ACTION_DOWN
                    || event.getActionMasked() == MotionEvent.ACTION_MOVE)) {
                if (v.getParent() != null) {
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                }
            }
            return false;
        });
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setTextZoom(100);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setSafeBrowsingEnabled(true);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);

        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);

        if (WebViewFeature.isFeatureSupported("DOCUMENT_START_SCRIPT")) {
            String docScript = combinedLayoutScript();
            if (docScript != null) {
                WebViewCompat.addDocumentStartJavaScript(web, docScript, SF_SCRIPT_ORIGINS);
            }
        }

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url = request != null && request.getUrl() != null ? request.getUrl().toString() : "";
                return handleOverrideUrl(view, url, request != null && request.isForMainFrame(),
                        request != null && request.hasGesture());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleOverrideUrl(view, url, true, false);
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap icon) {
                final long expected = ++navigation;
                pageCommitted = false;
                sourceMode = false;
                cardLayout = false;
                loginVisible = isSfLoginUrl(url);
                verificationVisible = false;
                if (loginVisible) {
                    signedIn = false;
                    sessionChanged.accept(false);
                }
                showCover();
                actions.setVisibility(View.GONE);
                if (!isSfAllowed(url)) {
                    view.stopLoading();
                    revealPreparedPage(view, false, 0, 0, 0, 0);
                    actions.setVisibility(View.VISIBLE);
                    status.setText("已阻止非顺丰官方地址，请留在顺丰页面");
                    return;
                }
                status.setText(isSfIdentityUrl(url) ? "正在加载顺丰身份码…" : "请在顺丰官方页面完成登录");
                postDelayed(() -> {
                    if (!destroyed && navigation == expected && cover.getVisibility() == View.VISIBLE
                            && cover.getAlpha() == 1f) {
                        actions.setVisibility(View.VISIBLE);
                        status.setText("页面加载较慢，可点重试");
                    }
                }, 15000);
            }

            @Override
            public void onPageCommitVisible(WebView view, String url) {
                if (destroyed || web != view || !isSfAllowed(url)) return;
                pageCommitted = true;
                injectLayout(view);
                watchPresentation(view);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (destroyed || web != view || !isSfAllowed(url)) return;
                CookieManager.getInstance().flush();
                pageCommitted = true;
                injectLayout(view);
                watchPresentation(view);
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (destroyed || request == null || !request.isForMainFrame()) return;
                cover.setVisibility(View.GONE);
                actions.setVisibility(View.VISIBLE);
                status.setText("顺丰页面未打开，请检查网络后重试");
                if (prewarming) pausePage();
                notifySettled();
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
                if (destroyed || request == null || !request.isForMainFrame()) return;
                cover.setVisibility(View.GONE);
                actions.setVisibility(View.VISIBLE);
                status.setText("顺丰官方网页暂时不可用，请稍后重试");
                if (prewarming) pausePage();
                notifySettled();
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                handler.cancel();
                cover.setVisibility(View.GONE);
                actions.setVisibility(View.VISIBLE);
                status.setText("安全连接验证失败，请检查网络或手机日期");
                if (prewarming) pausePage();
                notifySettled();
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                if (web == view) {
                    stopPresentationWatch();
                    content.removeView(view);
                    view.destroy();
                    web = null;
                    showCover();
                    actions.setVisibility(View.VISIBLE);
                    status.setText("网页组件已停止，请点重试");
                }
                return true;
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(ConsoleMessage message) {
                if (destroyed || message == null || message.message() == null) return false;
                String value = message.message();
                if ("__HANDYCODE_SF_AUTH__:signed-in".equals(value)) {
                    signedIn = true;
                    loginVisible = false;
                    sessionChanged.accept(true);
                    return true;
                }
                if ("__HANDYCODE_SF_AUTH__:signed-out".equals(value)) {
                    signedIn = false;
                    sessionChanged.accept(false);
                    return true;
                }
                if ("__HANDYCODE_SF_VERIFICATION__:open".equals(value)) {
                    verificationVisible = true;
                    return true;
                }
                if ("__HANDYCODE_SF_VERIFICATION__:closed".equals(value)) {
                    verificationVisible = false;
                    return true;
                }
                if ("__HANDYCODE_SF_FULLSCREEN__:open".equals(value)) {
                    post(() -> {
                        if (onRequestFullscreen != null) onRequestFullscreen.run();
                    });
                    return true;
                }
                if ("__HANDYCODE_SF_REFRESH__:identity".equals(value)) {
                    post(() -> reload());
                    return true;
                }
                if (value.startsWith("__HANDYCODE_SF_LAYOUT__:")) {
                    String phase = value.substring("__HANDYCODE_SF_LAYOUT__:".length());
                    sourceMode = "source".equals(phase) || "login".equals(phase);
                    cardLayout = "cards".equals(phase);
                    if ("login".equals(phase)) {
                        loginVisible = true;
                    } else if (cardLayout) {
                        loginVisible = false;
                        verificationVisible = false;
                    }
                    syncDark(web);
                    if (cardLayout || sourceMode) {
                        actions.setVisibility(View.GONE);
                        pageCommitted = true;
                        if (cardLayout) revealIdentityCard(web);
                        else revealPreparedPage(web, false, 0, 0, 0, 0);
                    }
                    return true;
                }
                return false;
            }

            @Override
            public void onPermissionRequest(PermissionRequest request) {
                request.deny();
            }
        });

        content.addView(web, 0, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        web.loadUrl(ENTRY);
    }

    private boolean handleOverrideUrl(WebView view, String url, boolean mainFrame, boolean gesture) {
        if (UrlPolicy.LOCAL_LOGOUT_ACTION.equals(url)) {
            if (mainFrame && gesture && !sourceMode) {
                view.post(() -> {
                    if (!destroyed && view == web && !sourceMode) requestLogout.run();
                });
            }
            return true;
        }
        if (url == null || url.isEmpty()) return false;
        String lower = url.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            // Silently ignore app-scheme deep links (weixin://, sfexpress://, alipays://).
            return true;
        }
        if (!mainFrame || isSfAllowed(url)) return false;
        actions.setVisibility(View.VISIBLE);
        status.setText("已留在顺丰官方页面，请在此完成登录");
        return true;
    }

    private void reload() {
        if (destroyed) return;
        sourceMode = false;
        cardLayout = false;
        if (web == null) {
            showPage();
        } else {
            showCover();
            web.loadUrl(ENTRY);
        }
    }

    boolean goBack() {
        if (sourceMode && web != null && isSfIdentityUrl(web.getUrl())) {
            sourceMode = false;
            web.evaluateJavascript("window.HandySfLayout&&window.HandySfLayout.back()", null);
            return true;
        }
        if (web != null && web.canGoBack()) {
            web.goBack();
            return true;
        }
        return false;
    }

    void setFullscreenIdentity(boolean enabled) {
        if (destroyed || web == null) return;
        Runnable apply = () -> {
            if (!destroyed && web != null) {
                web.evaluateJavascript("window.HandySfSetFullscreen&&window.HandySfSetFullscreen(" + enabled + ")", null);
            }
        };
        if (enabled) postDelayed(apply, 100L);
        else apply.run();
    }

    void scrollFocusedInput() {
        if (web != null) {
            web.evaluateJavascript(
                    "(function(){var e=document.activeElement;if(e&&e.matches('input,textarea'))e.scrollIntoView({block:'center'});})()",
                    null);
        }
    }

    private void setProjectionActive(boolean active) {
        if (web != null) {
            web.evaluateJavascript("window.HandySfLayout&&window.HandySfLayout.setActive(" + active + ")", null);
        }
    }

    void idlePage() {
        prewarming = false;
        cover.setAnimating(false);
        setProjectionActive(false);
    }

    void pausePage() {
        idlePage();
        if (web != null) web.onPause();
    }

    void resumePage(boolean active) {
        if (active) prewarming = false;
        cover.setAnimating(active && cover.getVisibility() == View.VISIBLE);
        if (web != null) web.onResume();
        setProjectionActive(active);
    }

    void resetSessionView() {
        navigation++;
        stopPresentationWatch();
        sessionChanged.accept(false);
        if (web != null) {
            web.stopLoading();
            web.setWebChromeClient(null);
            web.setWebViewClient(new WebViewClient());
            content.removeView(web);
            web.destroy();
            web = null;
        }
        pageCommitted = false;
        sourceMode = false;
        cardLayout = false;
        signedIn = false;
        loginVisible = false;
        verificationVisible = false;
        actions.setVisibility(View.GONE);
        showCover();
        idlePage();
    }

    void destroyPage() {
        destroyed = true;
        stopPresentationWatch();
        cover.setAnimating(false);
        cover.animate().cancel();
        cover.stopMorph();
        if (web != null) {
            content.removeView(web);
            web.destroy();
            web = null;
        }
    }
}
