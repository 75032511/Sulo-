package com.nebula.suli;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;
import android.util.Log;

// Non-exported host receivers reuse the same loader as the main module.
public class SchoolReceiver extends BroadcastReceiver {
    public static final class Next extends SchoolReceiver {}
    public static final class Today extends SchoolReceiver {}
    public static final class Timeline extends SchoolReceiver {}
    public static final class Week extends SchoolReceiver {}
    @Override public void onReceive(Context context, Intent intent) {
        PendingResult pending=goAsync();
        Context app=context.getApplicationContext();
        PowerManager.WakeLock wakeLock=null;
        try {
            PowerManager pm=app.getSystemService(PowerManager.class);
            if(pm!=null){
                wakeLock=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"solu:school-receiver");
                wakeLock.setReferenceCounted(false);
                wakeLock.acquire(15_000L);
            }
        } catch (Throwable ignored) {}
        final PowerManager.WakeLock lock=wakeLock;
        new Thread(() -> {
        try {
            Class<?> provider = Class.forName("com.nebula.suli.ModuleProvider");
            ClassLoader loader = (ClassLoader) provider.getDeclaredMethod("showerLoader").invoke(null);
            loader.loadClass("com.hualala.linyu.course.SchoolLive").getMethod("update", Context.class,Intent.class)
                .invoke(null,app,intent);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Log.w("School","Cannot refresh schedule", e);
        } finally {
            if(lock!=null){
                try { if(lock.isHeld()) lock.release(); } catch (Throwable ignored) {}
            }
            pending.finish();
        }
        },"solu-course").start();
    }
}