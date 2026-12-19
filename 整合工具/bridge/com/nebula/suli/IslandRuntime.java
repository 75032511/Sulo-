package com.nebula.suli;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.Icon;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
import java.util.UUID;

import org.json.JSONArray;
import org.json.JSONObject;

/** Runtime bridge for the real dryer/shower island notifications. */
public final class IslandRuntime {
    public static final int SHOWER_ID = 1201;
    public static final int DRYER_ID = 1200;
    private static final String CHANNEL = "suli_island_runtime";
    private static final String FOCUS_PARAMS = "miui.focus.param";
    private static final String PICTURE = "miui.focus.pic_service";
    private static final String END_ACTION = "miui.focus.action_finish_shower";
    private static final long DRYER_TIMEOUT_MS = 180_000L;
    static final String DRYER_DISMISS_TOKEN = "com.nebula.suli.dryerDismissToken";
    private static final java.util.Map<Activity, String> paymentOwners =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private static String displayedOwner;
    private static String displayedOrder;
    private static String displayedCode;

    private IslandRuntime() {}

    /** Called by the shower module. The stop PendingIntent already targets the real service. */
    public static void post(Context context, int id, String title, String body, String chip,
                            long startedAtMs, PendingIntent contentIntent,
                            PendingIntent stopIntent, boolean ongoing) {
        if (!canNotify(context)) return;
        postNotification(context, id, title, body, chip, startedAtMs,
                contentIntent, stopIntent, ongoing, null);
    }

    static void captureDryerPaymentOwner(Activity activity) {
        if (!isDryerPaymentScreen(activity.getClass().getSimpleName())) return;
        String owner = DryerGateway.currentAccountId();
        if (DryerOrderGuard.present(owner)) paymentOwners.putIfAbsent(activity, owner);
    }

    private static boolean isDryerPaymentScreen(String name) {
        return name.equals("PaySuccessActivity") || name.equals("PayResultActivity");
    }

    /** Called by host callbacks; publish only for the expected order and current account. */
    public static void onDryerOrder(Activity activity, Object order) {
        if (order == null || activity.isFinishing() || activity.isDestroyed()) return;
        try {
            Class<?> type = order.getClass();
            Integer device = (Integer) type.getMethod("getDeviceType").invoke(order);
            if (device == null || (device != 3 && device != 4 && device != 9)) return;
            String id = (String) type.getMethod("getId").invoke(order);
            if (!DryerOrderGuard.present(id)) return;
            String screen = activity.getClass().getSimpleName();
            boolean paymentScreen = isDryerPaymentScreen(screen);
            String extra = screen.equals("PayResultActivity") ? "orderId" : "mOrderId";
            Intent request = activity.getIntent();
            if (request == null || !id.equals(request.getStringExtra(extra))) return;
            String owner = DryerGateway.currentAccountId();
            String payloadOwner = (String) type.getMethod("getUserId").invoke(order);
            String paymentOwner = paymentScreen ? paymentOwners.get(activity) : null;
            if (!DryerOrderGuard.matchesAccount(owner, payloadOwner, paymentOwner)) return;
            long created = DryerOrderGuard.timestampMillis((Long) type.getMethod("getCreateTime").invoke(order));

            int status = (Integer) type.getMethod("getStatus").invoke(order);
            boolean ready = status == 4 || (status == 5 && paymentScreen);
            if (status == 3) {
                int source = (Integer) type.getMethod("getOrderFrom").invoke(order);
                ready = source != 1 && source != 2;
            }
            String code = ready ? (String) type.getMethod("getDrierPassword").invoke(order) : null;
            final boolean validStatus = ready;
            Context app = activity.getApplicationContext();
            activity.runOnUiThread(() -> {
                if (!owner.equals(DryerGateway.currentAccountId())) return;
                if (!validStatus) {
                    withdrawOrder(app, owner, id);
                } else if (code != null && code.matches("[0-9]{4,8}")) {
                    postDryerCode(app, owner, id, created, code);
                }
            });
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w("SuliDryerIsland", "Could not read dryer order fields");
        }
    }

    private static SharedPreferences watermark(Context context) {
        return context.getSharedPreferences("suli_dryer_notification_watermark", Context.MODE_PRIVATE);
    }

    private static void withdrawOrder(Context context, String owner, String order) {
        SharedPreferences mark = watermark(context);
        if (owner.equals(mark.getString("owner", null)) && order.equals(mark.getString("order", null))) {
            cancel(context, DRYER_ID);
            displayedOwner = displayedOrder = displayedCode = null;
        }
    }

    static void clearIfDryerAccountChanged(Context context) {
        String postedOwner = watermark(context).getString("owner", null);
        if (!DryerOrderGuard.present(postedOwner)) return;
        String active = DryerGateway.currentAccountId();
        if (!DryerOrderGuard.present(active)) active = DryerGateway.savedAccountId();
        // null means host storage could not be read; a known blank means signed out.
        if (active != null && !postedOwner.equals(active)) {
            cancel(context, DRYER_ID);
            displayedOwner = displayedOrder = displayedCode = null;
        }
    }

    private static void postDryerCode(Context context, String owner, String orderId, long created, String code) {
        if (!canNotify(context) || !DryerOrderGuard.fresh(created, System.currentTimeMillis()) ||
                DryerUsedReceiver.wasDismissed(context, owner, orderId)) return;
        SharedPreferences mark = watermark(context);
        if (!DryerOrderGuard.newer(mark.getString("owner", null), mark.getLong("created", 0L), owner, created)) {
            // Without a server revision, two different codes for the same order cannot
            // be ordered safely. Withdraw the card rather than display a possibly stale code.
            if (owner.equals(displayedOwner) && orderId.equals(displayedOrder) && !code.equals(displayedCode)) {
                withdrawOrder(context, owner, orderId);
            }
            return;
        }
        String token = UUID.randomUUID().toString();
        Intent open = DryerOrderRouteActivity.orderIntent(context, owner, orderId, token);
        PendingIntent content = PendingIntent.getActivity(context, DRYER_ID, open, PendingIntent.FLAG_IMMUTABLE);
        Intent used = new Intent(context, DryerUsedReceiver.class)
                .setData(Uri.fromParts("suli-dryer", token, null))
                .putExtra(DryerUsedReceiver.EXTRA_ORDER_ID, orderId)
                .putExtra(DryerUsedReceiver.EXTRA_OWNER, owner);
        PendingIntent dismiss = PendingIntent.getBroadcast(context, DRYER_ID, used, PendingIntent.FLAG_IMMUTABLE);
        if (!postNotification(context, DRYER_ID, "吹风验证码", "启动验证码 " + code, code,
                0L, content, dismiss, true, token)) return;
        mark.edit().putString("owner", owner).putString("order", orderId).putLong("created", created).apply();
        displayedOwner = owner;
        displayedOrder = orderId;
        displayedCode = code;
    }

    public static void cancel(Context context, int id) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null) manager.cancel(id);
    }

    private static Icon dryerIcon() {
        Bitmap bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.scale(4f, 4f);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(0xffffffff);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f);
        paint.setStrokeJoin(Paint.Join.ROUND);
        Path outline = new Path();
        paint.setStrokeCap(Paint.Cap.ROUND);
        outline.moveTo(3,8);
        outline.lineTo(12,8);
        outline.cubicTo(17,8,15,2,12,3);
        outline.moveTo(2,12);
        outline.lineTo(19,12);
        outline.cubicTo(23,12,22,6,18,7);
        outline.moveTo(5,16);
        outline.lineTo(15,16);
        outline.cubicTo(19,16,17,22,14,21);
        canvas.drawPath(outline,paint);
        return Icon.createWithBitmap(bitmap);
    }

    private static boolean postNotification(Context context, int id, String title, String body,
                                         String chip, long startedAtMs,
                                         PendingIntent contentIntent,
                                         PendingIntent actionIntent, boolean ongoing, String dismissToken) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return false;
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(new NotificationChannel(
                    CHANNEL, "Solu校园灵动岛", NotificationManager.IMPORTANCE_DEFAULT));
            NotificationChannel configured = manager.getNotificationChannel(CHANNEL);
            if (configured != null && configured.getImportance() == NotificationManager.IMPORTANCE_NONE) {
                return false;
            }
        }
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(context, CHANNEL)
                : new Notification.Builder(context);
        Icon icon = id == DRYER_ID ? dryerIcon() : Icon.createWithResource(context, context.getApplicationInfo().icon);
        String actionLabel = id == DRYER_ID ? "我已使用" : "停水";
        builder.setSmallIcon(icon)
                .setContentTitle(title)
                .setContentText(startedAtMs > 0 ? "Solu校园用水进行中" : body)
                .setOnlyAlertOnce(true)
                .setOngoing(ongoing)
                .setAutoCancel(!ongoing)
                .setVisibility(Notification.VISIBILITY_PRIVATE);
        if (contentIntent != null) builder.setContentIntent(contentIntent);
        if (startedAtMs > 0) {
            builder.setWhen(startedAtMs).setShowWhen(true);
            if (Build.VERSION.SDK_INT < 36) builder.setUsesChronometer(true);
        }
        if (Build.VERSION.SDK_INT >= 31) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        if (Build.VERSION.SDK_INT >= 36) {
            builder.setShortCriticalText(chip);
            if (id == DRYER_ID) {
                builder.setShowWhen(false);
            }
            if ("vivo".equalsIgnoreCase(Build.MANUFACTURER)) {
                Bundle origin = builder.getExtras();
                origin.putInt("notification.superx.operation", 0);
                origin.putBoolean("notification.superx.showNotify", true);
                origin.putInt("notification.superx.template", 1);
                if (contentIntent != null) origin.putParcelable("notification.superx.clickResp", contentIntent);
                origin.putString("notification.superx.scene", "HEALTH_REGISTER");
                Bundle base = new Bundle();
                base.putParcelable("notification.superx.baseInfos.icon", icon);
                base.putCharSequence("notification.superx.baseInfos.title", title);
                base.putCharSequence("notification.superx.baseInfos.content", body);
                origin.putBundle("notification.superx.baseInfos", base);
            } else {
                builder.getExtras().putCharSequence("android.title.capsule", chip);
            }
            builder.getExtras().putCharSequence("android.title.expanded", title);
            builder.getExtras().putCharSequence("android.text.expanded", body);
            builder.getExtras().putBoolean("android.requestPromotedOngoing", ongoing);
            if (actionIntent != null) {
                if (id == DRYER_ID && "vivo".equalsIgnoreCase(Build.MANUFACTURER)) {
                    builder.addAction(0, actionLabel, actionIntent);
                } else {
                    builder.addAction(new Notification.Action.Builder(
                            icon, actionLabel, actionIntent).build());
                }
            }
        } else {
            Bundle extras = new Bundle();
            Icon appIcon = icon;
            Bundle pictures = new Bundle();
            pictures.putParcelable(PICTURE, appIcon);
            extras.putBundle("miui.focus.pics", pictures);
            if (actionIntent != null) {
                Notification.Action action = new Notification.Action.Builder(appIcon, actionLabel, actionIntent).build();
                builder.addAction(action);
                Bundle actions = new Bundle();
                actions.putParcelable(END_ACTION, action);
                extras.putBundle("miui.focus.actions", actions);
            }
            extras.putString(FOCUS_PARAMS, focusParameters(
                    context, title, body, chip, actionIntent == null ? null : actionLabel));
            builder.addExtras(extras);
        }
        if (Build.VERSION.SDK_INT >= 26) {
            if (id == DRYER_ID) builder.setTimeoutAfter(DRYER_TIMEOUT_MS);
            else if (!ongoing) builder.setTimeoutAfter(8000L);
        }
        if (dismissToken != null) builder.getExtras().putString(DRYER_DISMISS_TOKEN, dismissToken);
        try {
            manager.notify(id, builder.build());
            if (id == DRYER_ID) Log.i("SuliDryerIsland", "Dryer code notification posted");
            return true;
        } catch (SecurityException ignored) {
            // Permission may be revoked between the check and notify().
            return false;
        }
    }

    private static boolean canNotify(Context context) {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(
                "android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        return manager != null && manager.areNotificationsEnabled();
    }

    private static String focusParameters(Context context, String title, String body,
                                          String chip, String actionLabel) {
        try {
            JSONObject picInfo = new JSONObject().put("type", 1).put("pic", PICTURE);
            JSONObject textInfo = new JSONObject().put("title", chip).put("useHighLight", false);
            JSONObject column = new JSONObject().put("type", 1)
                    .put("picInfo", picInfo).put("textInfo", textInfo);
            JSONObject compact = new JSONObject().put("type", 6)
                    .put("picInfo", picInfo).put("textInfo", textInfo);
            JSONObject island = new JSONObject()
                    .put("islandProperty", actionLabel != null ? 2 : 1)
                    .put("bigIslandArea", new JSONObject().put("imageTextInfoLeft", column))
                    .put("smallIslandArea", new JSONObject().put("imageTextInfoRight", compact));
            JSONObject version = new JSONObject()
                    .put("protocol", 1)
                    .put("business", "suli_runtime")
                    .put("islandFirstFloat", false)
                    .put("enableFloat", false)
                    .put("updatable", true)
                    .put("filterWhenNoPermission", false)
                    .put("baseInfo", new JSONObject().put("type", 2).put("title", title).put("content", body))
                    .put("param_island", island);
            int protocol = Settings.System.getInt(
                    context.getContentResolver(), "notification_focus_protocol", 0);
            if (protocol < 3) version.put("ticker", chip).put("tickerPic", PICTURE);
            if (actionLabel != null) {
                JSONObject action = new JSONObject().put("action", END_ACTION);
                version.put("actions", new JSONArray().put(action));
                version.put("hintInfo", new JSONObject().put("type", 1)
                        .put("title", actionLabel).put("actionInfo", action));
            }
            return new JSONObject().put("param_v2", version).toString();
        } catch (Exception failure) {
            return "";
        }
    }
}
