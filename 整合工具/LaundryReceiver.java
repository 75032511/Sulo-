package com.nebula.suli;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

// Non-exported host receiver forwarding laundry alarms and Live Island button clicks.
public class LaundryReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        PendingResult pending = goAsync();
        new Thread(() -> {
            try {
                Context app = context.getApplicationContext();
                Class<?> provider = Class.forName("com.nebula.suli.ModuleProvider");
                ClassLoader loader = (ClassLoader) provider.getDeclaredMethod("showerLoader").invoke(null);
                String action = intent != null ? intent.getAction() : null;
                if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                        || Intent.ACTION_BOOT_COMPLETED.equals(action)
                        || Intent.ACTION_USER_UNLOCKED.equals(action)) {
                    loader.loadClass("com.hualala.linyu.laundry.LaundryNoticeBridge")
                        .getMethod("ensureListenerBound", Context.class)
                        .invoke(null, app);
                }
                loader.loadClass("com.hualala.linyu.laundry.LaundryIsland")
                    .getMethod("handleReceiver", Context.class, Intent.class)
                    .invoke(null, app, intent);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                Log.w("Laundry", "Cannot process laundry event", e);
            } finally {
                pending.finish();
            }
        }, "solu-laundry").start();
    }
}
