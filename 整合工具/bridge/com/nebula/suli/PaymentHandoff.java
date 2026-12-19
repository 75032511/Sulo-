package com.nebula.suli;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.widget.Toast;
import java.lang.ref.WeakReference;
import java.util.UUID;

/** Local UI lifecycle gate, not a payment status/verification service. Never stores payment payloads. */
public final class PaymentHandoff {
    private static WeakReference<Activity> owner = new WeakReference<>(null);
    private static WeakReference<BroadcastReceiver> receiver = new WeakReference<>(null);
    private static String orderKey;
    private static int provider;
    private static String wxTransaction;
    private static boolean wxDelivered;

    private PaymentHandoff() {}

    private static boolean alive(Activity a) {
        return a != null && !a.isFinishing() && !a.isDestroyed();
    }

    private static boolean nonempty(String s) { return s != null && !s.trim().isEmpty(); }
    private static void clear() {
        owner.clear(); receiver.clear(); orderKey = null; provider = 0;
        wxTransaction = null; wxDelivered = false;
    }

    public static synchronized boolean begin(Activity a, String id, String number) {
        if (!alive(a) || (!nonempty(id) && !nonempty(number)) || alive(owner.get())) return false;
        clear();
        orderKey = nonempty(id) ? "id:" + id : "no:" + number;
        owner = new WeakReference<>(a);
        return true;
    }

    public static synchronized boolean accepts(Activity a) {
        return alive(a) && a == owner.get() && orderKey != null;
    }

    public static synchronized void bind(Activity a, BroadcastReceiver r) {
        if (accepts(a)) receiver = new WeakReference<>(r);
    }

    // Only one provider may be dispatched for this Activity/immutable order binding.
    public static synchronized boolean dispatch(Activity a, int kind) {
        if (!accepts(a) || provider != 0) return false;
        provider = kind;
        if (kind == 2) wxTransaction = UUID.randomUUID().toString();
        return true;
    }

    public static synchronized String wxTag(Activity a) {
        return accepts(a) && provider == 2 ? wxTransaction : null;
    }

    /** Called from the existing SDK response handler, before sending any in-app event. */
    public static boolean allowSdkResponse(String transaction) {
        Activity a;
        synchronized (PaymentHandoff.class) {
            a = owner.get();
            if (!accepts(a) || provider != 2 || wxDelivered) return false;
            if (nonempty(transaction)) return transaction.equals(wxTransaction);
            clear(); // Uncorrelated SDK response: do not report a payment result.
        }
        unknown(a);
        return false;
    }

    public static synchronized boolean acceptWx(BroadcastReceiver recipient, String transaction) {
        if (!accepts(owner.get()) || recipient != receiver.get() || provider != 2 || wxDelivered
                || !nonempty(transaction) || !transaction.equals(wxTransaction)) return false;
        wxDelivered = true;
        return true;
    }

    public static synchronized boolean finishOnce(Activity a) {
        if (!accepts(a)) return false;
        clear();
        return true;
    }

    public static synchronized void release(Activity a) {
        if (a == owner.get()) clear();
    }

    private static void cancel(Activity a, String message) {
        if (!alive(a)) return;
        a.setResult(Activity.RESULT_CANCELED, null); // no data: the legacy caller defaults missing payCode to success
        Toast.makeText(a, message, Toast.LENGTH_LONG).show();
        a.finish();
    }

    public static void unknown(Activity a) {
        cancel(a, "支付状态尚未确认，请先核对原订单或充值记录，不要重复付款。");
    }

    public static void rejected(Activity a) {
        if (finishOnce(a)) cancel(a, "未能拉起微信支付，请返回核对订单，再选择支付方式。");
    }
}
