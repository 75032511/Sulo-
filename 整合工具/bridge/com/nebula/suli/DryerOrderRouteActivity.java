package com.nebula.suli;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class DryerOrderRouteActivity extends Activity {
    private static final String OWNER = "com.nebula.suli.DRYER_ROUTE_OWNER";
    private static final String ORDER = "com.nebula.suli.DRYER_ROUTE_ORDER";
    private static final String LOGIN_PENDING = "suli.dryer.route.loginPending";
    private static final String LEGACY = "suli.dryer.route.ordersOnly";
    private static final int LOGIN_REQUEST = 7431;
    private static final long RESTORE_MS = 2_500L;
    private final Handler main = new Handler(Looper.getMainLooper());
    private String owner;
    private String order;
    private boolean legacy;
    private boolean loginPending;
    private boolean restoreRequested;
    private boolean navigated;
    private long restoreUntil;
    private final Runnable refresh = this::resolve;

    static Intent orderIntent(Context context, String owner, String order, String notificationToken) {
        // Data identity distinguishes notification actions; the verification code is never an extra.
        return new Intent(context, DryerOrderRouteActivity.class)
                .setData(Uri.fromParts("suli-dryer-order", notificationToken, null))
                .putExtra(OWNER, owner).putExtra(ORDER, order);
    }

    static Intent ownOrdersIntent(Context context) {
        return new Intent(context, DryerOrderRouteActivity.class).putExtra(LEGACY, true);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        owner = getIntent().getStringExtra(OWNER);
        order = getIntent().getStringExtra(ORDER);
        legacy = getIntent().getBooleanExtra(LEGACY, false);
        loginPending = state != null && state.getBoolean(LOGIN_PENDING);
        if (!legacy && (!DryerOrderGuard.present(owner) || !DryerOrderGuard.present(order))) {
            finish();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (!loginPending) resolve();
    }

    @Override protected void onPause() {
        main.removeCallbacks(refresh);
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putBoolean(LOGIN_PENDING, loginPending);
        super.onSaveInstanceState(out);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != LOGIN_REQUEST) return;
        loginPending = false;
        String current = DryerGateway.currentAccountId();
        // A legacy login screen does not reliably return RESULT_OK; use account state.
        // Do not launch it again after Back/cancellation. If a matching persisted account
        // has arrived but the in-memory user is still loading, resume the bounded restore.
        if (!DryerOrderGuard.present(current) && !matchesSavedAccount()) {
            finish();
        } else {
            restoreRequested = false;
        }
    }

    private boolean matchesSavedAccount() {
        String saved = DryerGateway.savedAccountId();
        return DryerOrderGuard.present(saved) && (legacy || saved.equals(owner));
    }

    private void resolve() {
        if (isFinishing() || isDestroyed() || loginPending || navigated) return;
        String current = DryerGateway.currentAccountId();
        if (DryerOrderGuard.present(current)) {
            if (!legacy && !current.equals(owner)) {
                showMessage("此订单不属于当前吹风账号。", false);
                return;
            }
            navigated = true;
            try {
                if (legacy) {
                    if (!DryerGateway.open(this, "orders")) {
                        throw new IllegalStateException("Order list is unavailable");
                    }
                } else {
                    startActivity(new Intent().setClassName(getPackageName(),
                        "com.nebula.ui.activity.MOrderDetailsActivity").putExtra("mOrderId", order));
                }
                finish();
            } catch (RuntimeException failure) {
                navigated = false;
                showMessage("暂时无法打开吹风订单，请从Solu校园订单页查看。", false);
            }
            return;
        }
        if (matchesSavedAccount()) {
            if (!restoreRequested) {
                restoreRequested = true;
                restoreUntil = SystemClock.elapsedRealtime() + RESTORE_MS;
                showMessage("正在恢复吹风账号…", false);
                DryerGateway.refreshAccount(this);
            }
            if (SystemClock.elapsedRealtime() < restoreUntil) {
                main.removeCallbacks(refresh);
                main.postDelayed(refresh, 100);
                return;
            }
        }
        showMessage("请先登录原吹风账号，再查看订单。", true);
    }

    private void showMessage(String title, boolean offerLogin) {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER);
        int margin = Math.round(24 * getResources().getDisplayMetrics().density);
        page.setPadding(margin, margin, margin, margin);
        TextView text = new TextView(this);
        text.setText(title);
        text.setGravity(Gravity.CENTER);
        text.setTextSize(18);
        page.addView(text, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (offerLogin) {
            Button login = new Button(this);
            login.setText("登录吹风账号");
            login.setOnClickListener(v -> {
                if (loginPending) return;
                loginPending = true;
                try {
                    startActivityForResult(new Intent().setClassName(getPackageName(),
                        "com.nebula.ui.activity.LoginActivity"), LOGIN_REQUEST);
                } catch (RuntimeException failure) {
                    loginPending = false;
                    showMessage("暂时无法打开登录页，请返回Solu校园重试。", false);
                }
            });
            page.addView(login);
        }
        Button close = new Button(this);
        close.setText("返回");
        close.setOnClickListener(v -> finish());
        page.addView(close);
        setContentView(page);
    }
}
