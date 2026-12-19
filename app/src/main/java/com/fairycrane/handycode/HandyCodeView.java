package com.fairycrane.handycode;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.ValueCallback;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import com.hualala.linyu.R;
import java.io.IOException;
import java.io.InputStream;
import java.util.function.Consumer;

/**
 * High-fluency embeddable View hosting Pinduoduo and JD pickup/identity WebViews
 * with a top platform switcher, phone-login prompt, and fullscreen identity code mode.
 */
public final class HandyCodeView extends LinearLayout {
    public static final String PLATFORM_PINDUODUO = "pinduoduo";
    public static final String PLATFORM_JD = "jd";
    public static final String PLATFORM_SF = "sf";

    private static final String PDD_PACKAGE = "com.xunmeng.pinduoduo";
    private static final int TAB_PDD = 0;
    private static final int TAB_JD = 1;
    private static final int TAB_SF = 2;
    private static final int PAGE_COUNT = 3;
    private static final int LOGOUT_PAGE_PDD = 2;
    private static final int LOGOUT_PAGE_JD = 3;
    private static final int LOGOUT_PAGE_SF = 4;

    private static final String[] TAB_KEYS = {PLATFORM_PINDUODUO, PLATFORM_JD, PLATFORM_SF};
    private static final String[] TAB_NAMES = {"拼多多", "京东", "顺丰"};
    private static final String PREF_UI = "handycode_ui_state";
    private static final String KEY_LAST_TAB = "last_tab";
    private static final long SCAN_POLL_INTERVAL_MS = 1200L;
    private static final long PREWARM_FALLBACK_DELAY_MS = 3000L;
    private static final long PREWARM_STAGGER_MS = 1000L;
    private static final long PREWARM_SETTLE_DELAY_MS = 600L;

    private final Handler scanHandler = new Handler(Looper.getMainLooper());
    private boolean scanBright;
    private float previousBrightness;
    private int scanGeneration;
    private final Runnable scanWatch = this::checkScanBrightness;

    private final View[] tabItems = new View[PAGE_COUNT];
    private final TextView[] tabLabels = new TextView[PAGE_COUNT];
    private FrameLayout pinduoduoFrame;
    private PddPage pddPage;
    private JdPage jdPage;
    private SfPage sfPage;

    private int selected = TAB_PDD;
    private boolean darkMode;
    private Boolean lastAppliedDark;
    private boolean destroyed;
    private boolean fullscreenCode;
    private boolean loginHintDismissed;
    private Consumer<Boolean> fullscreenListener;

    private LinearLayout tabBarContainer;
    private LinearLayout tabRow;
    private View tabIndicator;
    private int tabIndicatorWidth = -1;

    private LinearLayout fullscreenBar;
    private TextView fullscreenTitle;
    private TextView fullscreenExitButton;

    private View headerDivider;
    private LinearLayout loginHintBanner;
    private TextView loginHintText;
    private TextView loginHintClose;

    private SwipeFrameLayout viewport;
    private View[] platformPages;
    private final boolean[] signedIn = new boolean[PAGE_COUNT];
    private SwitchMotion switchMotion;
    private ValueAnimator switchAnimation;
    private boolean selectionInitialized, pageDragging, hostResumed, observingLogout;
    private final boolean[] opened = new boolean[PAGE_COUNT];
    private float dragStart;
    private final Handler prewarmHandler = new Handler(Looper.getMainLooper());
    private boolean prewarmArmed;
    private final Runnable prewarmNextRunnable = this::prewarmNextTab;
    private ViewTreeObserver.OnWindowFocusChangeListener windowFocusListener;
    private ViewTreeObserver.OnGlobalLayoutListener imeLayoutListener;

    public HandyCodeView(Context context) {
        super(context);
        WebAssets.preload(context.getAssets());
        if ((context.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            WebView.setWebContentsDebuggingEnabled(true);
        }
        darkMode = AppTheme.systemDefault(context) == AppTheme.MODE_DARK;
        selected = initialTab();
        switchMotion = new SwitchMotion(selected, PAGE_COUNT);
        buildUi(context);
        applyTheme();
    }

    public void setOnFullscreenChangeListener(Consumer<Boolean> listener) {
        this.fullscreenListener = listener;
    }

    public void selectPlatform(String platformKey) {
        int index = tabIndexForKey(platformKey);
        if (index < 0 || destroyed) return;
        if (fullscreenCode) setFullscreenCode(false);
        selectPage(index);
    }

    public void setDarkMode(boolean dark) {
        if (destroyed) return;
        if (lastAppliedDark != null && lastAppliedDark == dark) return;
        this.darkMode = dark;
        applyTheme();
    }

    public void onHostResume() {
        if (destroyed) return;
        hostResumed = true;
        if (lastAppliedDark == null || lastAppliedDark != darkMode) {
            applyTheme();
        }
        scanHandler.removeCallbacks(scanWatch);
        scanHandler.post(scanWatch);
        if (SiteDataClearer.isBusy()) {
            updateNavigationEnabled();
            return;
        }
        if (pddPage != null) pddPage.resumePage(selected == TAB_PDD);
        if (jdPage != null) jdPage.resumePage(selected == TAB_JD);
        if (sfPage != null) sfPage.resumePage(selected == TAB_SF);
        if (!opened[selected]) {
            completeSelection(selected);
            return;
        }
        prewarmHandler.removeCallbacks(prewarmNextRunnable);
        if (!prewarmArmed) armPrewarmFallback();
        else prewarmHandler.postDelayed(prewarmNextRunnable, PREWARM_STAGGER_MS);
    }

    public void onHostPause() {
        hostResumed = false;
        if (fullscreenCode) {
            setFullscreenCode(false);
        }
        prewarmHandler.removeCallbacks(prewarmNextRunnable);
        ++scanGeneration;
        scanHandler.removeCallbacks(scanWatch);
        setScanBrightness(false);
        cancelSwitchAnimation();
        pageDragging = false;
        setPagesLayerType(View.LAYER_TYPE_NONE);
        if (switchMotion != null) {
            switchMotion.commit(selected);
            renderSwitchPosition();
        }
        CookieManager.getInstance().flush();
        if (pddPage != null) pddPage.pausePage();
        if (jdPage != null) jdPage.pausePage();
        if (sfPage != null) sfPage.pausePage();
    }

    public void onHostDestroy() {
        if (destroyed) return;
        if (fullscreenCode) {
            setFullscreenCode(false);
        }
        destroyed = true;
        hostResumed = false;
        detachObservers();
        if (observingLogout) {
            SiteDataClearer.removeObserver(logoutListener);
            observingLogout = false;
        }
        prewarmHandler.removeCallbacks(prewarmNextRunnable);
        scanHandler.removeCallbacks(scanWatch);
        ++scanGeneration;
        setScanBrightness(false);
        cancelSwitchAnimation();
        if (pddPage != null) pddPage.destroyPage();
        if (jdPage != null) jdPage.destroyPage();
        if (sfPage != null) sfPage.destroyPage();
    }

    public boolean handleBackPress() {
        if (!isAlive()) return false;
        if (fullscreenCode) {
            setFullscreenCode(false);
            return true;
        }
        if (SiteDataClearer.isBusy()) return true;
        if (switchAnimation != null || pageDragging) {
            cancelSwitchAnimation();
            pageDragging = false;
            setPagesLayerType(View.LAYER_TYPE_NONE);
            switchMotion.commit(selected);
            renderSwitchPosition();
            return true;
        }
        if (selected == TAB_JD && jdPage != null && jdPage.goBack()) {
            return true;
        }
        if (selected == TAB_SF && sfPage != null && sfPage.goBack()) {
            return true;
        }
        if (selected == TAB_PDD && pddPage != null && pddPage.goBack()) {
            return true;
        }
        return false;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (destroyed) return;
        if (!observingLogout) {
            SiteDataClearer.observe(logoutListener);
            observingLogout = true;
        }
        attachObservers();
        if (!selectionInitialized) {
            selectPage(selected);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        detachObservers();
        setScanBrightness(false);
        super.onDetachedFromWindow();
    }

    private void attachObservers() {
        ViewTreeObserver observer = getViewTreeObserver();
        if (!observer.isAlive()) return;
        if (windowFocusListener == null) {
            windowFocusListener = focused -> {
                if (!focused) {
                    ++scanGeneration;
                    setScanBrightness(false);
                }
                if (isVisibleToUser()) {
                    scanHandler.removeCallbacks(scanWatch);
                    scanHandler.post(scanWatch);
                }
            };
            observer.addOnWindowFocusChangeListener(windowFocusListener);
        }
        if (imeLayoutListener == null) {
            imeLayoutListener = () -> {
                if (destroyed || !isAttachedToWindow()) return;
                Rect visible = new Rect();
                getWindowVisibleDisplayFrame(visible);
                int[] position = new int[2];
                getLocationOnScreen(position);
                int overlap = Math.max(0, position[1] + getHeight() - visible.bottom);
                applyKeyboardPadding(overlap);
            };
            observer.addOnGlobalLayoutListener(imeLayoutListener);
        }
    }

    private void detachObservers() {
        ViewTreeObserver observer = getViewTreeObserver();
        if (observer.isAlive()) {
            if (windowFocusListener != null) observer.removeOnWindowFocusChangeListener(windowFocusListener);
            if (imeLayoutListener != null) observer.removeOnGlobalLayoutListener(imeLayoutListener);
        }
        windowFocusListener = null;
        imeLayoutListener = null;
    }

    private static Activity findActivity(Context context) {
        Context cur = context;
        while (cur instanceof ContextWrapper) {
            if (cur instanceof Activity) return (Activity) cur;
            cur = ((ContextWrapper) cur).getBaseContext();
        }
        return null;
    }

    private static int logoutPageForTab(int tab) {
        if (tab == TAB_PDD) return LOGOUT_PAGE_PDD;
        if (tab == TAB_SF) return LOGOUT_PAGE_SF;
        return LOGOUT_PAGE_JD;
    }

    private static int tabForLogoutPage(int logoutPage) {
        if (logoutPage == LOGOUT_PAGE_PDD) return TAB_PDD;
        if (logoutPage == LOGOUT_PAGE_JD) return TAB_JD;
        if (logoutPage == LOGOUT_PAGE_SF) return TAB_SF;
        return -1;
    }

    private final SiteDataClearer.Observer logoutListener = new SiteDataClearer.Observer() {
        @Override public void onStarted(int logoutPage) {
            if (!isAlive()) return;
            if (fullscreenCode) setFullscreenCode(false);
            cancelSwitchAnimation();
            pageDragging = false;
            setPagesLayerType(View.LAYER_TYPE_NONE);
            switchMotion.commit(selected);
            int tab = tabForLogoutPage(logoutPage);
            if (tab >= 0 && tab < PAGE_COUNT) {
                opened[tab] = false;
                signedIn[tab] = false;
            }
            if (tab == TAB_PDD && pddPage != null) {
                pddPage.resetSessionView();
            } else if (tab == TAB_JD && jdPage != null) {
                jdPage.resetSessionView();
            } else if (tab == TAB_SF && sfPage != null) {
                sfPage.resetSessionView();
            }
            prewarmArmed = false;
            prewarmHandler.removeCallbacks(prewarmNextRunnable);
            preparePreview();
            renderSwitchPosition();
            updateNavigationEnabled();
            updateLoginHintVisibility();
        }

        @Override public void onFinished(int logoutPage, boolean success) {
            if (!isAlive()) return;
            updateNavigationEnabled();
            updateLoginHintVisibility();
            if (!success) {
                Toast.makeText(getContext(), "退出未完成，请检查 WebView 更新后重试", Toast.LENGTH_LONG).show();
            }
            if (isVisibleToUser()) completeSelection(selected);
        }
    };

    private boolean isAlive() {
        if (destroyed) return false;
        Activity activity = findActivity(getContext());
        return activity == null || (!activity.isFinishing() && !activity.isDestroyed());
    }

    private boolean isVisibleToUser() {
        return hostResumed && isAlive() && isAttachedToWindow() && getVisibility() == VISIBLE;
    }

    private SharedPreferences uiPrefs() {
        return getContext().getSharedPreferences(PREF_UI, Context.MODE_PRIVATE);
    }

    private boolean isDark() {
        return darkMode;
    }

    private void setScanBrightness(boolean enabled) {
        if (scanBright == enabled) return;
        Activity activity = findActivity(getContext());
        Window window = activity != null ? activity.getWindow() : null;
        if (window == null) {
            scanBright = false;
            return;
        }
        WindowManager.LayoutParams attrs = window.getAttributes();
        if (enabled) previousBrightness = attrs.screenBrightness;
        attrs.screenBrightness = enabled ? 1f : previousBrightness;
        scanBright = enabled;
        window.setAttributes(attrs);
    }

    private boolean canShowScanCode() {
        return isVisibleToUser() && switchMotion != null && hasWindowFocus()
            && !pageDragging && switchAnimation == null
            && Math.abs(switchMotion.position() - selected) < 0.001f
            && !SiteDataClearer.isBusy()
            && signedIn[selected];
    }

    private void checkScanBrightness() {
        scanHandler.removeCallbacks(scanWatch);
        final int generation = ++scanGeneration;
        final int page = selected;
        if (fullscreenCode && isVisibleToUser() && hasWindowFocus()) {
            setScanBrightness(true);
            return;
        }
        if (!canShowScanCode()) {
            setScanBrightness(false);
            if (isVisibleToUser() && signedIn[selected]) scanHandler.postDelayed(scanWatch, SCAN_POLL_INTERVAL_MS);
            return;
        }
        ValueCallback<String> callback = value -> {
            if (generation != scanGeneration) return;
            setScanBrightness(page == selected && canShowScanCode() && "true".equals(value));
            if (isVisibleToUser() && signedIn[selected]) scanHandler.postDelayed(scanWatch, SCAN_POLL_INTERVAL_MS);
        };
        if (page == TAB_PDD && pddPage != null) pddPage.checkVisibleScanCode(callback);
        else if (page == TAB_JD && jdPage != null) jdPage.checkVisibleScanCode(callback);
        else if (page == TAB_SF && sfPage != null) sfPage.checkVisibleScanCode(callback);
        else callback.onReceiveValue("false");
    }

    private int initialTab() {
        int fromSaved = tabIndexForKey(lastTab());
        return fromSaved >= 0 ? fromSaved : TAB_PDD;
    }

    private static int tabIndexForKey(String key) {
        if (key == null) return -1;
        for (int i = 0; i < TAB_KEYS.length; i++) {
            if (TAB_KEYS[i].equals(key)) return i;
        }
        return -1;
    }

    private String lastTab() {
        return uiPrefs().getString(KEY_LAST_TAB, null);
    }

    private void rememberTab(int tab) {
        int clamped = Math.max(0, Math.min(PAGE_COUNT - 1, tab));
        uiPrefs().edit().putString(KEY_LAST_TAB, TAB_KEYS[clamped]).apply();
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private TextView label(Context ctx, String text, int size, int color, boolean bold) {
        TextView view = new TextView(ctx);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setIncludeFontPadding(false);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private GradientDrawable background(int fill, float radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(radiusDp * getResources().getDisplayMetrics().density);
        return shape;
    }

    private LinearLayout.LayoutParams size(int width, int height) {
        return new LinearLayout.LayoutParams(width < 0 ? width : dp(width), height < 0 ? height : dp(height));
    }

    private void buildUi(Context ctx) {
        boolean dark = isDark();
        setOrientation(VERTICAL);
        setBackgroundColor(AppTheme.bg(dark));
        setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        tabBarContainer = new LinearLayout(ctx);
        tabBarContainer.setOrientation(HORIZONTAL);
        tabBarContainer.setGravity(Gravity.CENTER_VERTICAL);
        tabBarContainer.setBackgroundColor(AppTheme.surface(dark));

        FrameLayout tabsWrap = new FrameLayout(ctx);
        tabRow = new LinearLayout(ctx);
        tabRow.setOrientation(HORIZONTAL);
        tabRow.setGravity(Gravity.CENTER_VERTICAL);
        int[] icons = {
            R.drawable.zz_hc_ic_pinduoduo,
            R.drawable.zz_hc_ic_jd,
            0
        };
        for (int i = 0; i < PAGE_COUNT; i++) {
            final int page = i;
            View tab = buildTopTabItem(ctx, i, TAB_NAMES[i], icons[i], dark);
            tab.setOnClickListener(v -> selectPage(page));
            tabItems[i] = tab;
            tabRow.addView(tab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }
        tabsWrap.addView(tabRow, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        tabIndicator = new View(ctx);
        tabIndicator.setBackground(background(AppTheme.ACCENT, 1.5f));
        tabsWrap.addView(tabIndicator, new FrameLayout.LayoutParams(0, dp(3), Gravity.BOTTOM | Gravity.START));
        tabBarContainer.addView(tabsWrap, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        addView(tabBarContainer, size(-1, 48));

        fullscreenBar = new LinearLayout(ctx);
        fullscreenBar.setOrientation(HORIZONTAL);
        fullscreenBar.setGravity(Gravity.CENTER_VERTICAL);
        fullscreenBar.setPadding(dp(16), 0, dp(12), 0);
        fullscreenBar.setBackgroundColor(AppTheme.surface(dark));
        fullscreenBar.setVisibility(GONE);
        fullscreenTitle = label(ctx, "身份码", 16, AppTheme.ink(dark), true);
        fullscreenBar.addView(fullscreenTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        fullscreenExitButton = label(ctx, "退出全屏", 13, Color.WHITE, true);
        fullscreenExitButton.setGravity(Gravity.CENTER);
        fullscreenExitButton.setPadding(dp(14), dp(7), dp(14), dp(7));
        fullscreenExitButton.setClickable(true);
        fullscreenExitButton.setFocusable(true);
        fullscreenExitButton.setBackground(background(AppTheme.ACCENT, 14));
        fullscreenExitButton.setOnClickListener(v -> setFullscreenCode(false));
        fullscreenBar.addView(fullscreenExitButton, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(fullscreenBar, size(-1, 48));

        headerDivider = new View(ctx);
        headerDivider.setBackgroundColor(AppTheme.divider(dark));
        addView(headerDivider, size(-1, 1));

        loginHintBanner = new LinearLayout(ctx);
        loginHintBanner.setOrientation(HORIZONTAL);
        loginHintBanner.setGravity(Gravity.CENTER_VERTICAL);
        loginHintBanner.setPadding(dp(14), dp(7), dp(8), dp(7));
        loginHintText = label(ctx, "提示：首次使用请先使用手机号登录，登录态仅保存在本机", 12,
            dark ? 0xff93c5fd : 0xff1d4ed8, false);
        loginHintText.setLineSpacing(dp(2), 1f);
        loginHintBanner.addView(loginHintText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        loginHintClose = label(ctx, "✕", 13, dark ? 0xff93c5fd : 0xff1d4ed8, true);
        loginHintClose.setPadding(dp(10), dp(4), dp(8), dp(4));
        loginHintClose.setClickable(true);
        loginHintClose.setFocusable(true);
        loginHintClose.setContentDescription("关闭登录提示");
        loginHintClose.setOnClickListener(v -> {
            loginHintDismissed = true;
            updateLoginHintVisibility();
        });
        loginHintBanner.addView(loginHintClose, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(loginHintBanner, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        viewport = new SwipeFrameLayout(ctx);
        viewport.setListener(pageSwipeListener());
        viewport.setCaptureSettlingTouches(true);
        viewport.setBackgroundColor(AppTheme.bg(dark));
        addView(viewport, new LinearLayout.LayoutParams(-1, 0, 1f));

        pinduoduoFrame = new FrameLayout(ctx);
        pddPage = new PddPage(ctx, this::openPinduoduoIdentity, this::openPinduoduoApp,
            value -> setSignedIn(TAB_PDD, value), () -> logoutPage(TAB_PDD));
        pddPage.setOnSettled(() -> onTabSettled(TAB_PDD));
        pddPage.setOnRequestFullscreen(() -> {
            if (selected == TAB_PDD && signedIn[TAB_PDD]) setFullscreenCode(true);
        });
        pinduoduoFrame.addView(pddPage, new FrameLayout.LayoutParams(-1, -1));
        viewport.addView(pinduoduoFrame, new FrameLayout.LayoutParams(-1, -1));

        jdPage = new JdPage(ctx, value -> setSignedIn(TAB_JD, value), () -> logoutPage(TAB_JD));
        jdPage.setOnSettled(() -> onTabSettled(TAB_JD));
        jdPage.setOnRequestFullscreen(() -> {
            if (selected == TAB_JD && signedIn[TAB_JD]) setFullscreenCode(true);
        });
        viewport.addView(jdPage, new FrameLayout.LayoutParams(-1, -1));

        sfPage = new SfPage(ctx, value -> setSignedIn(TAB_SF, value), () -> logoutPage(TAB_SF));
        sfPage.setOnSettled(() -> onTabSettled(TAB_SF));
        sfPage.setOnRequestFullscreen(() -> {
            if (selected == TAB_SF && signedIn[TAB_SF]) setFullscreenCode(true);
        });
        viewport.addView(sfPage, new FrameLayout.LayoutParams(-1, -1));

        platformPages = new View[] {pinduoduoFrame, jdPage, sfPage};

        viewport.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> renderSwitchPosition());
        tabRow.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> renderSwitchPosition());
        updateLoginHintVisibility();
    }

    private View buildTopTabItem(Context ctx, int index, String name, int icon, boolean dark) {
        LinearLayout item = new LinearLayout(ctx);
        item.setOrientation(HORIZONTAL);
        item.setGravity(Gravity.CENTER);
        item.setClickable(true);
        item.setFocusable(true);
        item.setPadding(dp(4), 0, dp(4), 0);
        item.setContentDescription("切换到" + name);

        ImageView image = new ImageView(ctx);
        if (icon != 0) {
            image.setImageResource(icon);
        } else {
            Bitmap sfIcon = loadAssetBitmap(ctx, "zz_hc_ic_sf.png");
            if (sfIcon != null) image.setImageBitmap(sfIcon);
            else image.setImageDrawable(createSfIconDrawable(ctx));
        }
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        image.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(5));
                outline.setAlpha(1f);
            }
        });
        image.setClipToOutline(true);
        LinearLayout.LayoutParams iconLp = size(20, 20);
        iconLp.setMarginEnd(dp(6));
        item.addView(image, iconLp);

        boolean active = index == selected;
        TextView title = label(ctx, name, 15, active ? AppTheme.ink(dark) : AppTheme.muted(dark), active);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        tabLabels[index] = title;
        item.addView(title);
        return item;
    }

    private static Bitmap loadAssetBitmap(Context ctx, String name) {
        try (InputStream in = ctx.getAssets().open(name)) {
            return BitmapFactory.decodeStream(in);
        } catch (IOException ignored) {
            return null;
        }
    }

    private Drawable createSfIconDrawable(Context ctx) {
        final float density = ctx.getResources().getDisplayMetrics().density;
        return new Drawable() {
            private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

            {
                bgPaint.setColor(0xFF1C1F26);
                textPaint.setColor(Color.WHITE);
                textPaint.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
                textPaint.setTextAlign(Paint.Align.CENTER);
                textPaint.setTextSize(10.5f * density);
            }

            @Override
            public void draw(Canvas canvas) {
                Rect bounds = getBounds();
                if (bounds.isEmpty()) return;
                float radius = Math.min(bounds.width(), bounds.height()) * (5f / 28f);
                canvas.drawRoundRect(new RectF(bounds), radius, radius, bgPaint);
                Paint.FontMetrics fm = textPaint.getFontMetrics();
                float y = bounds.exactCenterY() - (fm.ascent + fm.descent) * 0.5f;
                canvas.drawText("SF", bounds.exactCenterX(), y, textPaint);
            }

            @Override public void setAlpha(int alpha) { bgPaint.setAlpha(alpha); textPaint.setAlpha(alpha); }
            @Override public void setColorFilter(ColorFilter colorFilter) { bgPaint.setColorFilter(colorFilter); textPaint.setColorFilter(colorFilter); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    private void applyTheme() {
        if (destroyed) return;
        boolean dark = isDark();
        lastAppliedDark = dark;
        int bg = AppTheme.bg(dark);
        int surface = AppTheme.surface(dark);
        int ink = AppTheme.ink(dark);
        int muted = AppTheme.muted(dark);

        setBackgroundColor(bg);
        if (tabBarContainer != null) tabBarContainer.setBackgroundColor(surface);
        if (fullscreenBar != null) fullscreenBar.setBackgroundColor(surface);
        if (fullscreenTitle != null) fullscreenTitle.setTextColor(ink);
        if (headerDivider != null) headerDivider.setBackgroundColor(AppTheme.divider(dark));
        if (loginHintBanner != null) {
            loginHintBanner.setBackgroundColor(dark ? 0xff172554 : 0xffeff6ff);
            int hintColor = dark ? 0xff93c5fd : 0xff1d4ed8;
            if (loginHintText != null) loginHintText.setTextColor(hintColor);
            if (loginHintClose != null) loginHintClose.setTextColor(hintColor);
        }
        for (int i = 0; i < PAGE_COUNT; i++) {
            if (tabLabels[i] != null) {
                tabLabels[i].setTextColor(i == selected ? ink : muted);
            }
        }

        if (viewport != null) viewport.setBackgroundColor(bg);
        if (pinduoduoFrame != null) pinduoduoFrame.setBackgroundColor(bg);
        if (pddPage != null) pddPage.setDark(dark);
        if (jdPage != null) jdPage.setDark(dark);
        if (sfPage != null) sfPage.setDark(dark);
        updateNavigationEnabled();
    }

    private void setFullscreenCode(boolean enabled) {
        if (fullscreenCode == enabled) return;
        fullscreenCode = enabled;
        if (tabBarContainer != null) tabBarContainer.setVisibility(enabled ? GONE : VISIBLE);
        if (fullscreenBar != null) fullscreenBar.setVisibility(enabled ? VISIBLE : GONE);
        if (fullscreenTitle != null) fullscreenTitle.setText(TAB_NAMES[selected] + "身份码");
        updateLoginHintVisibility();
        updateNavigationEnabled();
        if (fullscreenListener != null) fullscreenListener.accept(enabled);

        if (enabled) {
            setScanBrightness(true);
        } else {
            setScanBrightness(false);
            if (isVisibleToUser() && signedIn[selected]) {
                scanHandler.removeCallbacks(scanWatch);
                scanHandler.postDelayed(scanWatch, 200L);
            }
        }
        if (selected == TAB_PDD && pddPage != null) pddPage.setFullscreenIdentity(enabled);
        else if (selected == TAB_JD && jdPage != null) jdPage.setFullscreenIdentity(enabled);
        else if (selected == TAB_SF && sfPage != null) sfPage.setFullscreenIdentity(enabled);
    }

    private void updateLoginHintVisibility() {
        if (loginHintBanner == null) return;
        boolean show = !fullscreenCode && !loginHintDismissed && !signedIn[selected];
        loginHintBanner.setVisibility(show ? VISIBLE : GONE);
    }

    private void logoutPage(int page) {
        if (!isAlive() || selected != page || !signedIn[page] || SiteDataClearer.isBusy()
                || switchAnimation != null || pageDragging) return;
        if (!SiteDataClearer.isSupported()) {
            Toast.makeText(getContext(), "请先更新 Android System WebView / Chrome，再退出登录",
                Toast.LENGTH_LONG).show();
            return;
        }
        if (fullscreenCode) setFullscreenCode(false);
        SiteDataClearer.start(logoutPageForTab(page));
    }

    private void updateNavigationEnabled() {
        boolean busy = SiteDataClearer.isBusy() || fullscreenCode;
        for (View tab : tabItems) {
            if (tab != null) tab.setEnabled(!busy);
        }
        if (viewport != null) viewport.setSwipeEnabled(!busy && viewport.getPaddingBottom() == 0);
    }

    private void setSignedIn(int page, boolean value) {
        if (value && SiteDataClearer.isBusy()) return;
        if (page >= 0 && page < PAGE_COUNT) {
            boolean was = signedIn[page];
            signedIn[page] = value;
            if (page == selected) {
                updateLoginHintVisibility();
                if (!value && fullscreenCode) setFullscreenCode(false);
                if (value && !was && isVisibleToUser()) {
                    scanHandler.removeCallbacks(scanWatch);
                    scanHandler.post(scanWatch);
                }
            }
        }
    }

    private void applyKeyboardPadding(int padding) {
        if (viewport == null) return;
        if (viewport.getPaddingBottom() == padding) return;
        boolean imeOpen = padding > 0;
        viewport.setSwipeEnabled(!imeOpen && !SiteDataClearer.isBusy() && !fullscreenCode);
        viewport.setPadding(0, 0, 0, padding);
        if (imeOpen && selected == TAB_PDD && pddPage != null) pddPage.post(pddPage::scrollFocusedInput);
        if (imeOpen && selected == TAB_JD && jdPage != null) jdPage.post(jdPage::scrollFocusedInput);
        if (imeOpen && selected == TAB_SF && sfPage != null) sfPage.post(sfPage::scrollFocusedInput);
    }

    private void openPinduoduoIdentity() {
        Context ctx = getContext();
        Intent direct = new Intent(Intent.ACTION_VIEW, Uri.parse(UrlPolicy.PDD_IDENTITY_APP_LINK));
        direct.addCategory(Intent.CATEGORY_BROWSABLE);
        direct.setPackage(PDD_PACKAGE);
        if (!(ctx instanceof Activity)) direct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            ctx.startActivity(direct);
        } catch (android.content.ActivityNotFoundException | SecurityException unavailable) {
            Toast.makeText(ctx, "无法打开身份码，请先安装或更新拼多多 App", Toast.LENGTH_LONG).show();
        }
    }

    private void openPinduoduoApp() {
        Context ctx = getContext();
        Intent scanner = new Intent(Intent.ACTION_VIEW, Uri.parse(UrlPolicy.PDD_QR_SCAN_APP_LINK));
        scanner.addCategory(Intent.CATEGORY_BROWSABLE);
        scanner.setPackage(PDD_PACKAGE);
        scanner.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            ctx.startActivity(scanner);
            Toast.makeText(ctx, "二维码已存相册，请点「相册」选择最新二维码确认", Toast.LENGTH_LONG).show();
            return;
        } catch (android.content.ActivityNotFoundException | SecurityException ignored) {}

        Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(PDD_PACKAGE);
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        } else {
            launch = new Intent(Intent.ACTION_VIEW, Uri.parse("pinduoduo://com.xunmeng.pinduoduo/"));
            launch.addCategory(Intent.CATEGORY_BROWSABLE);
            launch.setPackage(PDD_PACKAGE);
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        try {
            ctx.startActivity(launch);
            Toast.makeText(ctx, "二维码已保存到相册，请在拼多多「扫一扫 → 相册」选择确认", Toast.LENGTH_LONG).show();
        } catch (android.content.ActivityNotFoundException | SecurityException unavailable) {
            Toast.makeText(ctx, "二维码已保存到系统相册，可用其他设备打开拼多多扫码", Toast.LENGTH_LONG).show();
        }
    }

    private void selectPage(int index) {
        if (SiteDataClearer.isBusy() || switchMotion == null) return;
        int target = Math.max(0, Math.min(PAGE_COUNT - 1, index));
        preparePreview();
        if (!selectionInitialized) {
            selectionInitialized = true;
            completeSelection(target);
        } else {
            animateSwitch(target);
        }
    }

    private void preparePreview() {
        if (!opened[TAB_PDD] && pddPage != null) pddPage.idlePage();
        if (!opened[TAB_SF] && sfPage != null) sfPage.idlePage();
    }

    private void setPagesLayerType(int layerType) {
        if (platformPages == null) return;
        for (View page : platformPages) {
            if (page != null && page.getLayerType() != layerType) {
                page.setLayerType(layerType, null);
            }
        }
    }

    private SwipeFrameLayout.Listener pageSwipeListener() {
        return new SwipeFrameLayout.Listener() {
            @Override public boolean allowsSwipe() {
                if (fullscreenCode) return false;
                if (selected == TAB_JD && jdPage != null && jdPage.blocksPageSwipe()) return false;
                if (selected == TAB_SF && sfPage != null && sfPage.blocksPageSwipe()) return false;
                return true;
            }

            @Override public boolean isSettling() {
                return switchAnimation != null;
            }

            @Override public void onDragStarted() {
                cancelSwitchAnimation();
                preparePreview();
                pageDragging = true;
                setPagesLayerType(View.LAYER_TYPE_HARDWARE);
                dragStart = switchMotion.position();
                updateNavigationEnabled();
            }

            @Override public void onDrag(float deltaX) {
                if (!pageDragging || viewport == null) return;
                switchMotion.drag(dragStart, deltaX, viewport.getWidth());
                renderSwitchPosition();
            }

            @Override public void onRelease(boolean cancelled, float velocityX, float distanceX) {
                if (!pageDragging) return;
                pageDragging = false;
                float density = getResources().getDisplayMetrics().density;
                animateSwitch(switchMotion.target(cancelled, velocityX / density, distanceX / density));
            }
        };
    }

    private void cancelSwitchAnimation() {
        ValueAnimator old = switchAnimation;
        switchAnimation = null;
        if (old != null) old.cancel();
    }

    private void animateSwitch(final int target) {
        cancelSwitchAnimation();
        pageDragging = false;
        if (switchMotion == null) return;
        if (switchMotion.position() == target || !ValueAnimator.areAnimatorsEnabled()) {
            completeSelection(target);
            return;
        }
        setPagesLayerType(View.LAYER_TYPE_HARDWARE);
        final ValueAnimator animation = ValueAnimator.ofFloat(switchMotion.position(), target);
        switchAnimation = animation;
        updateNavigationEnabled();
        animation.setDuration(SwitchMotion.duration(target - switchMotion.position()));
        animation.setInterpolator(new DecelerateInterpolator(1.5f));
        animation.addUpdateListener(value -> {
            if (switchMotion == null) return;
            switchMotion.position((float) value.getAnimatedValue());
            renderSwitchPosition();
        });
        animation.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator value) {
                if (switchAnimation != animation) return;
                switchAnimation = null;
                completeSelection(target);
            }
        });
        animation.start();
    }

    private void renderSwitchPosition() {
        if (switchMotion == null || viewport == null || platformPages == null) return;
        float position = switchMotion.position();
        boolean moving = pageDragging || switchAnimation != null || Math.abs(position - Math.round(position)) > 0.001f;
        float width = viewport.getWidth();
        int nearest = Math.round(position);
        for (int i = 0; i < PAGE_COUNT; i++) {
            View page = platformPages[i];
            if (page == null) continue;
            page.setTranslationX(switchMotion.offset(i, width));
            page.setVisibility(opened[i] || (moving && width > 0 && Math.abs(i - position) <= 1.25f) || i == nearest
                ? View.VISIBLE : View.INVISIBLE);
            page.setImportantForAccessibility(!moving && i == selected
                ? View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                : View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
        if (tabIndicator != null && tabRow != null && tabRow.getWidth() > 0) {
            float slotWidth = tabRow.getWidth() / (float) PAGE_COUNT;
            int desiredWidth = Math.max(0, Math.round(slotWidth) - dp(32));
            if (desiredWidth != tabIndicatorWidth) {
                tabIndicatorWidth = desiredWidth;
                ViewGroup.LayoutParams lp = tabIndicator.getLayoutParams();
                lp.width = desiredWidth;
                tabIndicator.setLayoutParams(lp);
            }
            tabIndicator.setTranslationX(position * slotWidth + dp(16));
        }
        if (moving) {
            ++scanGeneration;
            setScanBrightness(false);
            scanHandler.removeCallbacks(scanWatch);
            if (isVisibleToUser() && signedIn[selected]) scanHandler.postDelayed(scanWatch, SCAN_POLL_INTERVAL_MS);
        }
    }

    private void completeSelection(int target) {
        if (!isAlive() || switchMotion == null) return;
        setPagesLayerType(View.LAYER_TYPE_NONE);
        selectionInitialized = true;
        boolean changed = selected != target;
        selected = target;
        rememberTab(target);
        switchMotion.commit(target);
        boolean dark = isDark();
        int activeInk = AppTheme.ink(dark);
        int mutedInk = AppTheme.muted(dark);
        for (int i = 0; i < PAGE_COUNT; i++) {
            boolean active = i == selected;
            if (tabItems[i] != null) tabItems[i].setSelected(active);
            if (tabLabels[i] != null) {
                tabLabels[i].setTypeface(Typeface.DEFAULT, active ? Typeface.BOLD : Typeface.NORMAL);
                tabLabels[i].setTextColor(active ? activeInk : mutedInk);
            }
        }
        renderSwitchPosition();
        updateNavigationEnabled();
        updateLoginHintVisibility();
        if (SiteDataClearer.isBusy()) return;
        if (changed && viewport != null) {
            InputMethodManager keyboard = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (keyboard != null) keyboard.hideSoftInputFromWindow(viewport.getWindowToken(), 0);
        }
        if (selected != TAB_JD && jdPage != null) jdPage.pausePage();
        if (selected != TAB_SF && sfPage != null) sfPage.pausePage();
        try {
            if (selected == TAB_JD) {
                if (pddPage != null) pddPage.idlePage();
                if (jdPage != null) jdPage.showPage();
                opened[TAB_JD] = true;
            } else if (selected == TAB_SF) {
                if (pddPage != null) pddPage.idlePage();
                if (sfPage != null) sfPage.showPage();
                opened[TAB_SF] = true;
            } else {
                if (pddPage != null) pddPage.showPage();
                opened[TAB_PDD] = true;
            }
            armPrewarmFallback();
        } catch (RuntimeException error) {
            Context dialogCtx = findActivity(getContext());
            if (dialogCtx == null) dialogCtx = getContext();
            new AlertDialog.Builder(dialogCtx).setTitle("无法启动网页组件")
                .setMessage("请在手机系统或应用商店更新 Android System WebView / Chrome 后重试。")
                .setPositiveButton("知道了", null).show();
        }
    }

    private void armPrewarmFallback() {
        if (prewarmArmed || !isVisibleToUser() || SiteDataClearer.isBusy()) return;
        prewarmArmed = true;
        prewarmHandler.removeCallbacks(prewarmNextRunnable);
        prewarmHandler.postDelayed(prewarmNextRunnable, PREWARM_FALLBACK_DELAY_MS);
    }

    private void onTabSettled(int tab) {
        if (!isVisibleToUser() || SiteDataClearer.isBusy()) return;
        if (tab == selected) {
            prewarmArmed = true;
            prewarmHandler.removeCallbacks(prewarmNextRunnable);
            prewarmHandler.postDelayed(prewarmNextRunnable, PREWARM_SETTLE_DELAY_MS);
        }
    }

    private void prewarmNextTab() {
        if (!isVisibleToUser() || SiteDataClearer.isBusy()) return;
        int[] order = {TAB_PDD, TAB_JD, TAB_SF};
        for (int tab : order) {
            if (tab == selected || opened[tab]) continue;
            opened[tab] = true;
            renderSwitchPosition();
            if (tab == TAB_PDD && pddPage != null) pddPage.prewarmPage();
            else if (tab == TAB_JD && jdPage != null) jdPage.prewarmPage();
            else if (tab == TAB_SF && sfPage != null) sfPage.prewarmPage();
            prewarmHandler.postDelayed(prewarmNextRunnable, PREWARM_STAGGER_MS);
            return;
        }
    }
}
