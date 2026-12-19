package com.nebula.suli;

import android.app.Activity;
import android.app.Application;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/** Styles existing dryer views without replacing their bindings or navigation. */
final class WarmDryerUi implements Application.ActivityLifecycleCallbacks {
    private static final String HOST = "com.nebula.ui.activity.";
    private static final int INK = 0xff0d1017;
    private static final int QUIET = 0xff5f6675;
    private static final int ORANGE = 0xff0b5be4;
    private static final int CREAM = 0xffffffff;
    private final Set<Activity> styled = Collections.newSetFromMap(new WeakHashMap<>());
    private final java.util.Map<Activity, ViewTreeObserver.OnGlobalLayoutListener> listWatchers = new WeakHashMap<>();
    private static volatile boolean payDnsWarmed = false;

    private static void warmPayDns() {
        if (payDnsWarmed) return;
        payDnsWarmed = true;
        Thread t = new Thread(() -> {
            try { java.net.InetAddress.getByName("pay.nebulaedu.com"); } catch (Exception ignored) {}
        }, "solu-pay-dns");
        t.setDaemon(true);
        t.start();
    }

    @Override public void onActivityResumed(Activity activity) {
        IslandRuntime.clearIfDryerAccountChanged(activity);
        String name = activity.getClass().getName();
        if (!name.startsWith(HOST)) return;
        if (name.equals(HOST + "AppToPayActivity")) return;
        if (name.equals(HOST + "DeviceListActivity")) {
            View content = activity.findViewById(android.R.id.content);
            if (content != null && !bindDeviceList(activity, content) && !listWatchers.containsKey(activity)) {
                ViewTreeObserver.OnGlobalLayoutListener listener = () -> {
                    if (activity.isDestroyed() || activity.isFinishing() || bindDeviceList(activity, content)) {
                        detachListWatcher(activity);
                    }
                };
                listWatchers.put(activity, listener);
                content.getViewTreeObserver().addOnGlobalLayoutListener(listener);
            }
        }
        if (!styled.add(activity)) return;
        switch (name.substring(HOST.length())) {
            case "LoginActivity":
                warmStatusBar(activity);
                login(activity);
                break;
            case "NearbyDevicesListActivity":
                warmStatusBar(activity);
                nearby(activity);
                break;
            case "Main2Activity":
                warmStatusBar(activity);
                if (activity.getIntent().getBooleanExtra(DryerOrders.EXTRA_SHOW_ORDERS, false)) {
                    DryerOrders.show(activity);
                }
                break;
            case "BlowerModeActivity":
            case "ChoseModeActivity":
            case "MOrderDetailsActivity":
                warmPayDns();
                warmStatusBar(activity);
                break;
            case "InputNumActivity":
            case "RegisterActivity":
            case "ScorePayActivity":
            case "UserSettingActivity":
            case "AccountActivity":
            case "AccountDetailActivity":
            case "PaySuccessActivity":
            case "PayResultActivity":
                warmStatusBar(activity);
                break;
            default:
                // The host has a long tail of secondary dryer pages (QR, device
                // details, recharge and account flows). They still use the
                // original layouts, but must at least share the same immersive
                // status/navigation bars instead of flashing the old blue bars.
                if (name.startsWith(HOST)) warmStatusBar(activity);
                break;
        }
    }

    private boolean bindDeviceList(Activity a, View item) {
        if (!(item instanceof ViewGroup)) return false;
        if (item.getClass().getName().contains("RecyclerView")) {
            return DryerOpen.bind(a, item);
        }
        ViewGroup group = (ViewGroup) item;
        for (int i = 0; i < group.getChildCount(); i++) {
            if (bindDeviceList(a, group.getChildAt(i))) return true;
        }
        return false;
    }

    private void warmStatusBar(Activity activity) {
        Window window = activity.getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
        } else {
            window.getDecorView().setSystemUiVisibility(
                window.getDecorView().getSystemUiVisibility()
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        window.setStatusBarColor(0x00ffefe0);
        window.setNavigationBarColor(0x00ffefe0);
        if (Build.VERSION.SDK_INT >= 29) window.setNavigationBarContrastEnforced(false);
        View decor = activity.getWindow().getDecorView();
        decor.setSystemUiVisibility(decor.getSystemUiVisibility()
            | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            | (Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0));

        // Legacy host layouts do not all consume edge-to-edge insets. Apply the
        // safe area once at the content root for secondary pages; the dedicated
        // order shell has its own inset calculation and must not be double padded.
        if (!activity.getClass().getName().endsWith("Main2Activity")) {
            View content = activity.findViewById(android.R.id.content);
            if (content != null) {
                content.setOnApplyWindowInsetsListener((view, insets) -> {
                    int top;
                    int bottom;
                    if (Build.VERSION.SDK_INT >= 30) {
                        android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
                        top = bars.top;
                        bottom = bars.bottom;
                    } else {
                        top = insets.getSystemWindowInsetTop();
                        bottom = insets.getSystemWindowInsetBottom();
                    }
                    view.setPadding(view.getPaddingLeft(), top, view.getPaddingRight(), bottom);
                    return insets;
                });
                content.requestApplyInsets();
            }
        }
    }

    private View byName(Activity activity, String name) {
        int id = activity.getResources().getIdentifier(name, "id", activity.getPackageName());
        return id == 0 ? null : activity.findViewById(id);
    }

    private void login(Activity activity) {
        View hero = byName(activity, "view_bg");
        View title = byName(activity, "login_title");
        View tail = byName(activity, "btn_login_regist");
        if (hero == null || !(title instanceof TextView) || tail == null
                || !(hero.getParent() instanceof ViewGroup)) return;
        View root = (View) hero.getParent();
        hero.setBackground(null);
        ((TextView) title).setText("吹风账号登录");
        ((TextView) title).setTextColor(INK);
        ((TextView) title).setTextSize(25);
        for (String name : new String[]{"mPhoneNum", "mPwd"}) {
            View field = byName(activity, name);
            if (field instanceof EditText) {
                ((EditText) field).setHintTextColor(QUIET);
                ((EditText) field).setTextColor(INK);
            }
        }
        View consent = byName(activity, "login_checkbox");
        if (consent instanceof CheckBox) {
            ((CheckBox) consent).setButtonTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}}, new int[]{ORANGE, QUIET}));
        }
        root.setBackgroundColor(0xfff3f6fe);
    }

    private void nearby(Activity activity) {
        View title = byName(activity, "activity_list_title");
        View list = byName(activity, "list");
        if (title == null || list == null || !(title.getParent() instanceof ViewGroup)
                || title.getParent() != list.getParent()
                || !(list.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) return;
        View root = (View) title.getParent();
        int heroHeight = Math.round(155 * root.getResources().getDisplayMetrics().density);
        for (View child : new View[]{list, byName(activity, "no_data")}) {
            if (child == null || !(child.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) continue;
            ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) child.getLayoutParams();
            params.topMargin += heroHeight;
            child.setLayoutParams(params);
        }
        root.setBackgroundColor(0xfff3f6fe);
    }

    @Override public void onActivityPreCreated(Activity activity, Bundle state) {
        IslandRuntime.captureDryerPaymentOwner(activity);
    }

    @Override public void onActivityCreated(Activity activity, Bundle state) {
        IslandRuntime.captureDryerPaymentOwner(activity);
    }
    @Override public void onActivityStarted(Activity activity) {}
    private void detachListWatcher(Activity activity) {
        ViewTreeObserver.OnGlobalLayoutListener listener = listWatchers.remove(activity);
        if (listener == null) return;
        View content = activity.findViewById(android.R.id.content);
        if (content != null && content.getViewTreeObserver().isAlive()) {
            content.getViewTreeObserver().removeOnGlobalLayoutListener(listener);
        }
    }

    @Override public void onActivityPaused(Activity activity) {
        detachListWatcher(activity);
        DryerOpen.cancel(activity);
    }
    @Override public void onActivityStopped(Activity activity) {}
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
    @Override public void onActivityDestroyed(Activity activity) {
        detachListWatcher(activity);
        DryerOpen.cancel(activity);
    }
}
