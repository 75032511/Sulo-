package com.nebula.suli;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Log;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Routes the shared homepage to the original dryer's account and activities.
 * Payment, QR handling and device validation are performed by the original app.
 */
public final class DryerGateway {
    private static final String ACTIVITIES = "com.nebula.ui.activity.";
    private static final String RECENT_DEVICES = "nebula_recent_dryer_display";
    private static boolean restoredAccount;

    private DryerGateway() {}

    public static Bundle snapshot(Activity activity) {
        Bundle result = new Bundle();
        try {
            restoreAccountOnFirstUse(activity);
            Object account = account();
            result.putBoolean("signedIn", account != null);
            if (account == null) return result;
            result.putString("campus", text(account.getClass().getField("school").get(account)));
            Recent recent = recent(activity, account);
            if (recent == null) return result;
            result.putBoolean("hasRecent", true);
            Object parsed = parseAddress(recent.address);
            if (parsed != null) {
                Field number = parsed.getClass().getDeclaredField("number");
                number.setAccessible(true);
                result.putString("number", text(number.get(parsed)));
                Method display = parsed.getClass().getDeclaredMethod("displayAddress");
                display.setAccessible(true);
                result.putString("address", text(display.invoke(parsed)));
            } else {
                result.putString("address", recent.address);
            }
        } catch (ReflectiveOperationException failure) {
            Log.e("SuliDryerGateway", "Could not read dryer homepage state.", failure);
        }
        return result;
    }

    public static boolean open(Activity activity, String action) {
        try {
            restoreAccountOnFirstUse(activity);
            Object account = account();
            if ("login".equals(action) || account == null) {
                start(activity, "LoginActivity");
                return true;
            }
            switch (action) {
                case "scan":
                    start(activity, "ZxingActivity");
                    return true;
                case "nearby":
                    return nearby(activity, account);
                case "recent":
                    Recent recent = recent(activity, account);
                    if (recent == null) return false;
                    DryerOpen.start(activity,null,recent.id);
                    return true;
                case "orders":
                    activity.startActivity(intent(activity, "Main2Activity")
                        .putExtra(DryerOrders.EXTRA_SHOW_ORDERS, true));
                    return true;
                default:
                    return false;
            }
        } catch (ReflectiveOperationException | RuntimeException failure) {
            Log.e("SuliDryerGateway", "Could not open a dryer page.", failure);
            return false;
        }
    }

    private static Object account() throws ReflectiveOperationException {
        Class<?> constants = Class.forName("com.nebula.constants.Constants");
        return constants.getMethod("getCURRENT_USER").invoke(constants.getField("e").get(null));
    }

    static String currentAccountId() {
        try {
            Object item = account();
            return item == null ? "" : text(item.getClass().getField("id").get(item));
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return "";
        }
    }

    static String savedAccountId() {
        try {
            Class<?> preferences = Class.forName("com.nebula.utils.data.Preferences");
            Object companion = preferences.getField("b").get(null);
            Object instance = companion.getClass().getMethod("getInstance").invoke(companion);
            return text(preferences.getMethod("getUserId").invoke(instance));
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return null;
        }
    }

    private static synchronized void restoreAccountOnFirstUse(Context context) throws ReflectiveOperationException {
        if (restoredAccount || account() != null || !DryerOrderGuard.present(savedAccountId())) return;
        restoredAccount = true;
        refreshAccount(context);
    }

    static void refreshAccount(Context context) {
        try {
            Class<?> updater = Class.forName("com.nebula.utils.app.UpdataUserInfo");
            updater.getMethod("b", Context.class)
                .invoke(updater.getDeclaredConstructor().newInstance(), context.getApplicationContext());
        } catch (ReflectiveOperationException failure) {
            Log.w("SuliDryerGateway", "Could not refresh the dryer account.", failure);
        }
    }

    private static boolean nearby(Activity activity, Object account) throws ReflectiveOperationException {
        int schoolId = account.getClass().getField("schoolId").getInt(account);
        Intent intent = intent(activity, "NearbyDevicesListActivity")
            .putExtra("deviceType", "1")
            .putExtra("mSchoolId", Integer.toString(Math.max(0, schoolId)));
        activity.startActivity(intent);
        return true;
    }

    private static void start(Activity source, String name) {
        source.startActivity(intent(source, name));
    }

    private static Intent intent(Activity source, String name) {
        return new Intent().setClassName(source.getPackageName(), ACTIVITIES + name);
    }

    private static Recent recent(Context context, Object account) throws ReflectiveOperationException {
        String owner = text(account.getClass().getField("id").get(account));
        if (owner.isEmpty()) return null;
        SharedPreferences prefs = context.getSharedPreferences(RECENT_DEVICES, Context.MODE_PRIVATE);
        String id = text(prefs.getString(owner + ".id", ""));
        return id.isEmpty() ? null : new Recent(id, text(prefs.getString(owner + ".address", "")));
    }

    private static Object parseAddress(String address) {
        try {
            Method method = Class.forName("com.nebula.ui.presentation.DryerAddress")
                .getDeclaredMethod("parse", String.class);
            method.setAccessible(true);
            return method.invoke(null, address);
        } catch (ReflectiveOperationException unavailable) {
            return null;
        }
    }

    private static String text(Object value) {
        return value instanceof String ? ((String) value).trim() : "";
    }

    private static final class Recent {
        final String id;
        final String address;

        Recent(String id, String address) {
            this.id = id;
            this.address = address;
        }
    }
}
