package com.nebula.suli;

import android.content.Context;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Log;

// Optional NotificationListenerService bridge for automatic Alipay/U净 laundry progress sync.
public class LaundryNoticeListener extends NotificationListenerService {
    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null) return;
        String pkg = sbn.getPackageName();
        if (!"com.eg.android.AlipayGphone".equals(pkg) && !"com.midea.vm.washer".equals(pkg)) return;
        try {
            Class<?> provider = Class.forName("com.nebula.suli.ModuleProvider");
            ClassLoader loader = (ClassLoader) provider.getDeclaredMethod("showerLoader").invoke(null);
            loader.loadClass("com.hualala.linyu.laundry.LaundryNoticeBridge")
                .getMethod("onNotificationPosted", Context.class, StatusBarNotification.class)
                .invoke(null, getApplicationContext(), sbn);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Log.w("LaundryNotice", "Cannot forward laundry notification", e);
        }
    }
}
