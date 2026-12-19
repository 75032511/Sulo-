package com.nebula.suli;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.service.notification.StatusBarNotification;

import java.util.Map;

/** Dismisses the displayed code locally, without changing the order. */
public final class DryerUsedReceiver extends BroadcastReceiver {
    static final String EXTRA_ORDER_ID = "com.nebula.suli.dryerOrderId";
    static final String EXTRA_OWNER = "com.nebula.suli.dryerOwner";
    private static final long RETAIN_MS = 24 * 60 * 60 * 1000L;

    @Override public void onReceive(Context context, Intent intent) {
        Uri data = intent.getData();
        String orderId = intent.getStringExtra(EXTRA_ORDER_ID);
        String owner = intent.getStringExtra(EXTRA_OWNER);
        if (data == null || !"suli-dryer".equals(data.getScheme()) ||
                !DryerOrderGuard.present(orderId) || !DryerOrderGuard.present(owner)) return;
        String token = data.getSchemeSpecificPart();
        if (token == null || token.isEmpty()) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return;
        for (StatusBarNotification active : manager.getActiveNotifications()) {
            if (active.getId() == IslandRuntime.DRYER_ID && token.equals(
                    active.getNotification().extras.getString(IslandRuntime.DRYER_DISMISS_TOKEN))) {
                rememberDismissal(context, owner, orderId);
                manager.cancel(IslandRuntime.DRYER_ID);
                return;
            }
        }
    }

    static boolean wasDismissed(Context context, String owner, String orderId) {
        return System.currentTimeMillis() < dismissals(context).getLong(DryerOrderGuard.key(owner, orderId), 0);
    }

    private static void rememberDismissal(Context context, String owner, String orderId) {
        long now = System.currentTimeMillis();
        SharedPreferences preferences = dismissals(context);
        SharedPreferences.Editor update = preferences.edit();
        for (Map.Entry<String, ?> entry : preferences.getAll().entrySet()) {
            if (entry.getValue() instanceof Long && (Long) entry.getValue() <= now) {
                update.remove(entry.getKey());
            }
        }
        update.putLong(DryerOrderGuard.key(owner, orderId), now + RETAIN_MS).apply();
    }

    private static SharedPreferences dismissals(Context context) {
        return context.getSharedPreferences("suli_dryer_island_dismissals", Context.MODE_PRIVATE);
    }
}
