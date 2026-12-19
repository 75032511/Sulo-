package com.nebula.suli;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/** Displays the original order pager in a dedicated Solu校园 page. */
final class DryerOrders {
    static final String EXTRA_SHOW_ORDERS = "com.nebula.suli.SHOW_DRYER_ORDERS";
    private static final String WAVE = "com.nebula.ui.presentation.WaveHome";
    private static final String PAGER = "com.nebula.ui.widget.NoScrollViewPager";
    private static final int HISTORY_PAGE = 1;

    static void show(Activity activity) {
        FrameLayout content = activity.findViewById(android.R.id.content);
        if (content == null || content.getChildCount() == 0) return;
        View original = content.getChildAt(0);
        original.setVisibility(View.INVISIBLE);
        original.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0xffffffff, 0xfff3f6fe, 0xffdde5fb}));
        content.addView(page, new FrameLayout.LayoutParams(-1, -1));
        page.setOnApplyWindowInsetsListener((view, insets) -> {
            applySystemBarPadding(content, page);
            return insets;
        });
        page.post(() -> applySystemBarPadding(content, page));
        page.requestApplyInsets();
        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(activity, 9), 0, dp(activity, 16), 0);
        page.addView(header, new LinearLayout.LayoutParams(-1, dp(activity, 62)));
        TextView back = label(activity, "‹", 34, 0xff0d1017, false);
        back.setGravity(Gravity.CENTER);
        back.setContentDescription("返回吹风首页");
        back.setOnClickListener(view -> activity.finish());
        header.addView(back, new LinearLayout.LayoutParams(dp(activity, 49), -1));
        header.addView(label(activity, "Solu校园", 24, 0xff0d1017, true));
        TextView title = label(activity, "吹风订单", 27, 0xff0d1017, true);
        title.setPadding(dp(activity, 19), dp(activity, 8), 0, dp(activity, 14));
        page.addView(title);
        LinearLayout tabs = new LinearLayout(activity);
        tabs.setPadding(dp(activity, 15), 0, dp(activity, 15), dp(activity, 10));
        TextView current = label(activity, "使用中", 15, 0xff5f6675, true);
        TextView history = label(activity, "历史订单", 15, 0xff0d1017, true);
        for (TextView tab : new TextView[]{current, history}) {
            tab.setGravity(Gravity.CENTER);
            tabs.addView(tab, new LinearLayout.LayoutParams(0, dp(activity, 43), 1));
        }
        selectTab(activity, history, current);
        page.addView(tabs);
        FrameLayout orders = new FrameLayout(activity);
        LinearLayout.LayoutParams region = new LinearLayout.LayoutParams(-1, 0, 1);
        int margin = dp(activity, 15);
        region.setMargins(margin, 0, margin, margin);
        page.addView(orders, region);
        GradientDrawable panel = new GradientDrawable();
        panel.setColor(0xffffffff);
        panel.setCornerRadius(dp(activity, 23));
        panel.setStroke(dp(activity, 1), 0xffffffff);
        orders.setBackground(panel);
        orders.setClipToOutline(true);
        TextView status = label(activity, "正在加载订单…", 15, 0xff5f6675, false);
        status.setGravity(Gravity.CENTER);
        orders.addView(status, new FrameLayout.LayoutParams(-1, -1));
        installBack(activity);
        mountOrders(activity, original, orders, status, current, history, SystemClock.uptimeMillis() + 6000);
    }

    private static void applySystemBarPadding(FrameLayout content, LinearLayout page) {
        WindowInsets insets = content.getRootWindowInsets();
        if (insets == null || content.getHeight() == 0) return;
        int[] origin = new int[2];
        content.getLocationInWindow(origin);
        int top = Math.max(0, insets.getStableInsetTop() - origin[1]);
        int spaceBelow = content.getRootView().getHeight() - origin[1] - content.getHeight();
        int bottom = Math.max(0, insets.getStableInsetBottom() - spaceBelow);
        if (page.getPaddingTop() != top || page.getPaddingBottom() != bottom) {
            page.setPadding(0, top, 0, bottom);
        }
    }

    private static void mountOrders(Activity activity, View original, FrameLayout orders,
                                    TextView status, TextView current, TextView history, long deadline) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        View wave = find(original, WAVE);
        View pager = wave == null ? null : find(wave, PAGER);
        if (pager != null && pager.getParent() instanceof ViewGroup && wave.getParent() instanceof ViewGroup) {
            try {
                Method getAdapter = pager.getClass().getMethod("getAdapter");
                Object adapter = getAdapter.invoke(pager);
                if (adapter != null && (Integer) getAdapter.getReturnType().getMethod("getCount")
                        .invoke(adapter) > HISTORY_PAGE) {
                    Method select = pager.getClass().getMethod("setCurrentItem", int.class);
                    select.invoke(pager, HISTORY_PAGE);
                    ((ViewGroup) pager.getParent()).removeView(pager);
                    ((ViewGroup) wave.getParent()).removeView(wave);
                    pager.setVisibility(View.VISIBLE);
                    pager.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
                    orders.removeView(status);
                    orders.addView(pager, new FrameLayout.LayoutParams(-1, -1));
                    current.setOnClickListener(tab -> showTab(activity, pager, select, 0, current, history));
                    history.setOnClickListener(tab -> showTab(activity, pager, select, HISTORY_PAGE, history, current));
                    return;
                }
            } catch (ReflectiveOperationException failure) {
                Log.w("SuliDryerGateway", "Could not present the original order pager.", failure);
                deadline = 0;
            }
        }
        if (SystemClock.uptimeMillis() < deadline) {
            long retryUntil = deadline;
            orders.postDelayed(() -> mountOrders(activity, original, orders, status, current, history, retryUntil), 180);
        } else {
            status.setText("订单暂时无法加载，点击重试");
            status.setOnClickListener(view -> {
                status.setOnClickListener(null);
                status.setText("正在加载订单…");
                mountOrders(activity, original, orders, status, current, history, SystemClock.uptimeMillis() + 6000);
            });
        }
    }

    private static void showTab(Activity activity, View pager, Method select, int page,
                                TextView selected, TextView other) {
        try {
            select.invoke(pager, page);
            selectTab(activity, selected, other);
        } catch (ReflectiveOperationException failure) {
            Log.w("SuliDryerGateway", "Could not switch between order lists.", failure);
        }
    }

    private static void selectTab(Activity activity, TextView selected, TextView other) {
        GradientDrawable background = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0xff327aff, 0xff0846b8});
        background.setCornerRadius(dp(activity, 23));
        selected.setBackground(background);
        selected.setTextColor(0xffffffff);
        selected.setSelected(true);
        other.setBackground(null);
        other.setTextColor(0xff5f6675);
        other.setSelected(false);
    }

    private static View find(View view, String className) {
        if (view.getClass().getName().equals(className)) return view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View match = find(group.getChildAt(i), className);
            if (match != null) return match;
        }
        return null;
    }

    private static void installBack(Activity activity) {
        if (Build.VERSION.SDK_INT >= 33) BackApi33.register(activity);
        Window window = activity.getWindow();
        Window.Callback original = window.getCallback();
        window.setCallback((Window.Callback) Proxy.newProxyInstance(
            Window.Callback.class.getClassLoader(), new Class<?>[]{Window.Callback.class},
            (proxy, method, args) -> {
                if (method.getName().equals("dispatchKeyEvent") && args[0] instanceof KeyEvent) {
                    KeyEvent event = (KeyEvent) args[0];
                    if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                        if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) activity.finish();
                        return true;
                    }
                }
                try {
                    return method.invoke(original, args);
                } catch (InvocationTargetException failure) {
                    throw failure.getCause();
                }
            }));
    }

    private static final class BackApi33 {
        static void register(Activity activity) {
            activity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_OVERLAY, activity::finish);
        }
    }

    private static int dp(Activity activity, int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    private static TextView label(Activity activity, String text, int size, int color, boolean bold) {
        TextView label = new TextView(activity);
        label.setText(text);
        label.setTextSize(size);
        label.setTextColor(color);
        if (bold) label.setTypeface(Typeface.DEFAULT_BOLD);
        return label;
    }
}
