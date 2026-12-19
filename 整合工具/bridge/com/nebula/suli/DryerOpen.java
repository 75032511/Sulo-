package com.nebula.suli;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.WeakHashMap;

/** Only fetch the device/active-order status asynchronously via host RxJava without blocking threads. */
final class DryerOpen {
    private static final String TAG = "SoluDryer";
    private static final String STATUS = "com.nebula.ui.activity.DeviceStatusKt$";
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final Map<Activity, DryerOpen> pending = new WeakHashMap<>();
    private static final Map<Activity, AlertDialog> retries = new WeakHashMap<>();
    private static final Map<Object, Boolean> bound = new WeakHashMap<>();
    private static final long LIMIT = 10000L;

    // Cached reflection handles to avoid repeated Class.forName / getMethod lookups on the UI thread.
    private static Class<?> rvClass;
    private static Method rvGetAdapter;
    private static Class<?> clickCallbackClass;
    private static Class<?> httpApiClass;
    private static Class<?> arrayMapClass;
    private static Class<?> locationClass;
    private static Method locLng;
    private static Method locLat;
    private static Method httpManageA;
    private static Class<?> action1Class;
    private static Method obsSubscribe;
    private static Method subUnsubscribe;
    private static Constructor<?> detailCtor;
    private static Constructor<?> checkCtor;
    private static Method resultOnNext;

    private final Activity activity;
    private final Object device;
    private final String id, owner;
    private final long started = SystemClock.elapsedRealtime();
    private Object subscription;
    private AlertDialog dialog;
    private final Runnable timeout = () -> fail("查询超时，请检查网络后重试", "timeout");

    private DryerOpen(Activity activity, Object device, String id, String owner) {
        this.activity = activity;
        this.device = device;
        this.id = id;
        this.owner = owner;
    }

    static void cancel(Activity a) {
        DryerOpen old = pending.get(a);
        if (old != null) old.end("cancelled");
        dismissSafely(retries.remove(a));
    }

    private static void dismissSafely(AlertDialog d) {
        if (d == null) return;
        try { if (d.isShowing()) d.dismiss(); } catch (RuntimeException ignored) {}
    }

    /** Returns true once the target DevicesAdapter is bound so callers can detach layout listeners. */
    static boolean bind(Activity a, View view) {
        if (!view.getClass().getName().contains("RecyclerView")) return false;
        try {
            if (rvGetAdapter == null) {
                rvClass = Class.forName("androidx.recyclerview.widget.RecyclerView");
                rvGetAdapter = rvClass.getMethod("getAdapter");
            }
            Object adapter = rvGetAdapter.invoke(view);
            if (adapter == null || !adapter.getClass().getName().equals("com.nebula.ui.adapter.DevicesAdapter")) {
                return false;
            }
            if (bound.containsKey(adapter)) return true;
            if (clickCallbackClass == null) {
                clickCallbackClass = Class.forName("org.eteclab.ui.widget.adapter.HolderAdapter$OnItemClickListener");
            }
            Object click = Proxy.newProxyInstance(clickCallbackClass.getClassLoader(), new Class<?>[]{clickCallbackClass}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "hashCode": return System.identityHashCode(proxy);
                    case "equals": return proxy == args[0];
                    case "toString": return "SoluDeviceClick";
                    case "onItemClick":
                        if (args != null && args.length == 3 && args[1] != null) {
                            try {
                                Object bean = args[1];
                                String key = (String) bean.getClass().getMethod("getId").invoke(bean);
                                start(a, bean, key);
                            } catch (ReflectiveOperationException | RuntimeException e) {
                                Toast.makeText(a, "设备状态已改变，请刷新后重试", Toast.LENGTH_SHORT).show();
                            }
                        }
                        return null;
                    default: return null;
                }
            });
            adapter.getClass().getMethod("setOnItemClickListener", clickCallbackClass).invoke(adapter, click);
            bound.put(adapter, Boolean.TRUE);
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "List integration unavailable; using original listener");
            return false;
        }
    }

    static void start(Activity a, Object device, String id) {
        if (pending.containsKey(a) || a.isFinishing() || a.isDestroyed()) return;
        String owner = DryerGateway.currentAccountId();
        if (owner.isEmpty()) { DryerGateway.open(a, "login"); return; }
        if (id == null || id.isEmpty() || !owner.equals(DryerGateway.savedAccountId())) {
            Toast.makeText(a, "请刷新设备或重新登录吹风账号", Toast.LENGTH_SHORT).show();
            return;
        }
        DryerOpen request = new DryerOpen(a, device, id, owner);
        pending.put(a, request);
        request.launch();
    }

    private void launch() {
        int unit = Math.round(16 * activity.getResources().getDisplayMetrics().density);
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(unit, unit, unit, 0);
        row.addView(new ProgressBar(activity), unit * 2, unit * 2);
        TextView status = new TextView(activity);
        status.setText("正在查询设备状态…");
        status.setTextSize(16);
        status.setPadding(unit, 0, 0, 0);
        row.addView(status);
        try {
            dialog = new AlertDialog.Builder(activity).setView(row)
                .setNegativeButton("取消", (d, i) -> end("cancelled"))
                .setOnCancelListener(d -> end("cancelled")).show();
        } catch (RuntimeException e) {
            end("show_failed");
            return;
        }
        UI.postDelayed(timeout, LIMIT);
        Log.i(TAG, device == null ? "query recent" : "query list");
        try {
            subscription = subscribeAsync();
        } catch (Exception | LinkageError e) {
            fail("暂时无法读取设备状态，请稍后重试", "subscribe_failed");
        }
    }

    private Object subscribeAsync() throws Exception {
        if (httpApiClass == null) httpApiClass = Class.forName("com.nebula.http.HttpApiService");
        if (httpManageA == null) {
            httpManageA = Class.forName("com.nebula.http.HttpManage")
                .getMethod("a", Class.class, String.class, Class[].class, Object[].class);
        }
        if (action1Class == null) action1Class = Class.forName("rx.functions.Action1");
        if (obsSubscribe == null) {
            obsSubscribe = Class.forName("rx.Observable").getMethod("subscribe", action1Class, action1Class);
        }
        String name;
        Class<?>[] types;
        Object[] values;
        if (device == null) {
            name = "getLaundryDetails";
            if (arrayMapClass == null) arrayMapClass = Class.forName("androidx.collection.ArrayMap");
            if (locationClass == null) {
                locationClass = Class.forName("com.nebula.utils.LocationUtil");
                locLng = locationClass.getMethod("getLongitude");
                locLat = locationClass.getMethod("getLatitude");
            }
            @SuppressWarnings("unchecked") Map<String, Object> fields = (Map<String, Object>) arrayMapClass.getConstructor().newInstance();
            fields.put("longitude", locLng.invoke(null));
            fields.put("latitude", locLat.invoke(null));
            fields.put("userId", owner);
            types = new Class<?>[]{String.class, arrayMapClass};
            values = new Object[]{id, fields};
        } else {
            name = "order$recommendOrder";
            types = new Class<?>[]{String.class, String.class};
            values = new Object[]{owner, id};
        }
        Object observable = httpManageA.invoke(null, httpApiClass, name, types, values);
        Object onNext = Proxy.newProxyInstance(action1Class.getClassLoader(), new Class<?>[]{action1Class}, (proxy, method, args) -> {
            if ("call".equals(method.getName())) {
                Object result = (args != null && args.length > 0) ? args[0] : null;
                if (Looper.myLooper() == Looper.getMainLooper()) deliver(result);
                else UI.post(() -> deliver(result));
            }
            return null;
        });
        Object onError = Proxy.newProxyInstance(action1Class.getClassLoader(), new Class<?>[]{action1Class}, (proxy, method, args) -> {
            if ("call".equals(method.getName())) {
                if (Looper.myLooper() == Looper.getMainLooper()) fail("暂时无法读取设备状态，请稍后重试", "query_failed");
                else UI.post(() -> fail("暂时无法读取设备状态，请稍后重试", "query_failed"));
            }
            return null;
        });
        return obsSubscribe.invoke(observable, onNext, onError);
    }

    private boolean current() {
        return pending.get(activity) == this && !activity.isDestroyed() && !activity.isFinishing();
    }

    private void deliver(Object result) {
        if (!current()) return;
        if (!owner.equals(DryerGateway.currentAccountId()) || !owner.equals(DryerGateway.savedAccountId())) {
            end("account_changed");
            return;
        }
        if (SystemClock.elapsedRealtime() - started >= LIMIT) {
            timeout.run();
            return;
        }
        try {
            if (result == null) throw new IllegalStateException("Empty device response");
            Object callback;
            if (device == null) {
                if (detailCtor == null) {
                    detailCtor = Class.forName(STATUS + "getDeviceDetail$1").getDeclaredConstructor(Activity.class, boolean.class);
                    detailCtor.setAccessible(true);
                }
                callback = detailCtor.newInstance(activity, false);
            } else {
                if (checkCtor == null) {
                    checkCtor = Class.forName(STATUS + "checkDevices2$1").getDeclaredConstructor(
                        Activity.class, int.class, Class.forName("com.nebula.model.dto.LaundryBean"));
                    checkCtor.setAccessible(true);
                }
                callback = checkCtor.newInstance(activity, 0, device);
            }
            if (resultOnNext == null) {
                resultOnNext = Class.forName("com.nebula.http.HttpResultCall").getMethod("onNext", Object.class);
            }
            end("response");
            // Keep the host subscriber, including offline, occupied and pending-order branches.
            resultOnNext.invoke(callback, result);
        } catch (Exception | LinkageError e) {
            if (pending.get(activity) == this) fail("无法打开设备，请返回列表刷新", "dispatch_failed");
            else Log.w(TAG, "Host device callback failed after response", e);
        }
    }

    private void fail(String message, String reason) {
        if (!current()) return;
        end(reason);
        if (!owner.equals(DryerGateway.currentAccountId()) || activity.isFinishing() || activity.isDestroyed()) return;
        dismissSafely(retries.remove(activity));
        AlertDialog retry = new AlertDialog.Builder(activity).setTitle("设备查询未完成").setMessage(message)
            .setNegativeButton("返回", null).setPositiveButton("重试", (d, i) -> {
                if (owner.equals(DryerGateway.currentAccountId())) start(activity, device, id);
            }).create();
        retry.setOnDismissListener(d -> { if (retries.get(activity) == d) retries.remove(activity); });
        try {
            retries.put(activity, retry);
            retry.show();
        } catch (RuntimeException e) {
            retries.remove(activity);
        }
    }

    private void end(String state) {
        if (pending.get(activity) != this) return;
        pending.remove(activity);
        UI.removeCallbacks(timeout);
        Object sub = subscription;
        subscription = null;
        if (sub != null) {
            try {
                if (subUnsubscribe == null) subUnsubscribe = Class.forName("rx.Subscription").getMethod("unsubscribe");
                subUnsubscribe.invoke(sub);
            } catch (Exception ignored) {}
        }
        dismissSafely(dialog);
        dialog = null;
        Log.i(TAG, (device == null ? "recent " : "list ") + state + " elapsedMs=" + (SystemClock.elapsedRealtime() - started));
    }
}
