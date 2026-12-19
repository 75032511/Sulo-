package com.hualala.linyu.laundry

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.hualala.linyu.MainActivity
import com.hualala.linyu.R
import com.hualala.linyu.course.SchoolLive
import com.hualala.linyu.course.Store
import com.hualala.linyu.utils.IslandNotifier
import org.json.JSONArray
import org.json.JSONObject

const val LAUNDRY_OPEN_ACTION = "com.hualala.linyu.OPEN_LAUNDRY"
const val LAUNDRY_ACTION_WAKE = "com.hualala.linyu.LAUNDRY_WAKE"
const val LAUNDRY_ACTION_FINISH = "com.hualala.linyu.LAUNDRY_FINISH"
const val LAUNDRY_ACTION_EXTEND = "com.hualala.linyu.LAUNDRY_EXTEND"
const val LAUNDRY_EXTRA_ORDER_ID = "laundry_order_id"

object LaundryIsland {
    const val ISLAND_ID = 22470
    const val ALERT_ID = 22471
    private const val WAKE_REQ_CODE = 22472
    private const val FINISH_REQ_CODE = 22473
    private const val EXTEND_REQ_CODE = 22474
    private const val HOST_RECEIVER = "com.nebula.suli.LaundryReceiver"

    private const val ISLAND_CHANNEL = "solu.laundry.live.v1"
    private const val ALERT_CHANNEL = "solu.laundry.alert.v1"
    private const val FOCUS_PARAMS = "miui.focus.param"
    private const val FOCUS_PIC = "miui.focus.pic_laundry"
    private const val FOCUS_ACTION_FINISH = "miui.focus.action_finish_laundry"
    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private val main by lazy { Handler(Looper.getMainLooper()) }
    @Volatile private var currentNotification: Notification? = null

    private fun receiverClassName(ctx: Context): String =
        if (ctx.packageName == "com.hualala.linyu") LaundryAlarmReceiver::class.java.name else HOST_RECEIVER

    private fun receiverIntent(ctx: Context, action: String, orderId: String? = null): Intent =
        Intent(action).setClassName(ctx.packageName, receiverClassName(ctx)).apply {
            if (!orderId.isNullOrBlank()) putExtra(LAUNDRY_EXTRA_ORDER_ID, orderId)
        }

    private fun openLaundryPendingIntent(ctx: Context): PendingIntent =
        PendingIntent.getActivity(
            ctx,
            ISLAND_ID,
            Intent(ctx, MainActivity::class.java)
                .setAction(LAUNDRY_OPEN_ACTION)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            FLAGS
        )

    private fun actionPendingIntent(ctx: Context, reqCode: Int, action: String, orderId: String): PendingIntent =
        PendingIntent.getBroadcast(ctx, reqCode, receiverIntent(ctx, action, orderId), FLAGS)

    private fun ensureChannels(nm: NotificationManager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        nm.createNotificationChannel(
            NotificationChannel(ISLAND_CHANNEL, "洗烘灵动岛", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "洗烘实时倒计时与完成状态"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(ALERT_CHANNEL, "洗烘取衣提醒", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "洗烘即将结束与完成时的取衣提醒"
                enableVibration(true)
                setShowBadge(true)
            }
        )
    }

    private fun isHigherPriorityIslandActive(nm: NotificationManager): Boolean =
        runCatching {
            nm.activeNotifications.any {
                it.id == 1001 || it.id in 1200..1201 || it.id == 1203 || it.id == 22460
            }
        }.getOrDefault(false)

    @Synchronized
    fun sync(ctx: Context, nowMs: Long = System.currentTimeMillis()) {
        val app = ctx.applicationContext
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        ensureChannels(nm)

        val state = LaundryRepository.load(app)
        val active = state.activeOrders.sortedBy { it.endsAtMs }
        if (active.isEmpty()) {
            cancelIsland(app, nm)
            cancelAlarm(app)
            runCatching { nm.cancel(ALERT_ID) }
            // Let course live island resume if a class is active.
            runCatching { SchoolLive.refreshAsync(app, Store.load(app)) }
            return
        }

        // Fire due alerts (pre-alert at leadAlertMinutes & finish alert) even if island yields briefly.
        val preAlertIds = mutableSetOf<String>()
        val doneAlertIds = mutableSetOf<String>()
        for (order in active) {
            if (order.isDueForFinish(nowMs)) {
                doneAlertIds += order.id
                postAlert(
                    app, nm,
                    title = "${order.deviceName} · ${order.modeName}已完成",
                    body = "衣物已洗烘完成，请及时取衣",
                    order = order
                )
            } else if (order.isDueForPreAlert(nowMs, state.leadAlertMinutes)) {
                preAlertIds += order.id
                val mins = order.remainingMinutesCeil(nowMs)
                postAlert(
                    app, nm,
                    title = "${order.deviceName} 即将完成",
                    body = "${order.modeName}还剩约 ${mins} 分钟，准备去取衣吧",
                    order = order
                )
            }
        }
        val latest = if (preAlertIds.isNotEmpty() || doneAlertIds.isNotEmpty()) {
            LaundryRepository.markAlerts(app, preAlertIds, doneAlertIds)
        } else state

        val primary = latest.activeOrders.minByOrNull { it.endsAtMs } ?: return
        val yielded = isHigherPriorityIslandActive(nm)
        if (!yielded && nm.areNotificationsEnabled()) {
            // Laundry has higher priority than course live island.
            runCatching { SchoolLive.yieldToService(app) }
            val notif = buildIslandNotification(app, primary, latest.activeOrders.size, nowMs)
            runCatching {
                nm.notify(ISLAND_ID, notif)
                currentNotification = notif
            }
        } else if (yielded) {
            // Keep background countdown alive; temporarily yield slot to Shower/Card.
            cancelIsland(app, nm)
        }

        scheduleNextWake(app, latest, nowMs, yielded)
    }

    @Synchronized
    fun onExternalTrigger(ctx: Context, intent: Intent?) {
        val app = ctx.applicationContext
        val orderId = intent?.getStringExtra(LAUNDRY_EXTRA_ORDER_ID).orEmpty()
        when (intent?.action) {
            LAUNDRY_ACTION_FINISH -> {
                if (orderId.isNotEmpty()) LaundryRepository.finishOrder(app, orderId)
                else LaundryRepository.finishPrimaryActive(app)
                runCatching { app.getSystemService(NotificationManager::class.java)?.cancel(ALERT_ID) }
                sync(app)
            }
            LAUNDRY_ACTION_EXTEND -> {
                if (orderId.isNotEmpty()) LaundryRepository.extendOrder(app, orderId, 5)
                else LaundryRepository.extendPrimaryActive(app, 5)
                runCatching { app.getSystemService(NotificationManager::class.java)?.cancel(ALERT_ID) }
                sync(app)
            }
            else -> sync(app)
        }
    }

    @JvmStatic
    fun handleReceiver(ctx: Context, intent: Intent?) {
        onExternalTrigger(ctx, intent)
    }

    private fun postAlert(ctx: Context, nm: NotificationManager, title: String, body: String, order: LaundryOrder) {
        if (!nm.areNotificationsEnabled()) return
        val tap = openLaundryPendingIntent(ctx)
        val finishPi = actionPendingIntent(ctx, FINISH_REQ_CODE + 10, LAUNDRY_ACTION_FINISH, order.id)
        val extendPi = actionPendingIntent(ctx, EXTEND_REQ_CODE + 10, LAUNDRY_ACTION_EXTEND, order.id)
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(ctx, ALERT_CHANNEL)
        } else {
            Notification.Builder(ctx)
        }
            .setSmallIcon(R.drawable.ic_notify_shower)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(tap)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .addAction(Notification.Action.Builder(null, "已取衣", finishPi).build())
            .addAction(Notification.Action.Builder(null, "+5分钟", extendPi).build())
        runCatching { nm.notify(ALERT_ID, builder.build()) }
    }

    private fun buildIslandNotification(
        ctx: Context,
        order: LaundryOrder,
        totalActive: Int,
        nowMs: Long
    ): Notification {
        val remainingMs = order.remainingMs(nowMs)
        val finished = remainingMs <= 0L
        val mins = order.remainingMinutesCeil(nowMs)
        val multiSuffix = if (totalActive > 1) " (+${totalActive - 1}台)" else ""
        val title = if (finished) {
            "洗烘完成 · ${order.deviceName}$multiSuffix"
        } else {
            "${order.modeName}中 · ${order.deviceName}$multiSuffix"
        }
        val body = if (finished) {
            "已完成，请及时取衣 · 点按打开洗烘"
        } else {
            "剩余约 ${mins} 分钟 · ${order.source.label}"
        }
        val chip = if (finished) "请取衣" else "洗烘 ${mins}分"

        val tap = openLaundryPendingIntent(ctx)
        val finishPi = actionPendingIntent(ctx, FINISH_REQ_CODE, LAUNDRY_ACTION_FINISH, order.id)
        val extendPi = actionPendingIntent(ctx, EXTEND_REQ_CODE, LAUNDRY_ACTION_EXTEND, order.id)

        val originIsland = IslandNotifier.usesOriginIsland()
        val useCountdownChronometer = !finished && (originIsland || Build.VERSION.SDK_INT < 36)

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(ctx, ISLAND_CHANNEL)
        } else {
            Notification.Builder(ctx)
        }
            .setSmallIcon(R.drawable.ic_notify_shower)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(tap)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(false)
            .setVisibility(Notification.VISIBILITY_PRIVATE)

        if (!finished) {
            builder.setShowWhen(true).setWhen(order.endsAtMs)
            if (useCountdownChronometer) {
                builder.setUsesChronometer(true).setChronometerCountDown(true)
            }
        }

        if (Build.VERSION.SDK_INT >= 36) {
            if (!useCountdownChronometer) {
                builder.setShortCriticalText(chip)
            }
            if (originIsland) {
                val origin = Bundle().apply {
                    putInt("notification.superx.operation", 0)
                    putBoolean("notification.superx.showNotify", true)
                    putInt("notification.superx.template", 1)
                    putParcelable("notification.superx.clickResp", tap)
                    putString("notification.superx.scene", "HEALTH_REGISTER")
                    putBundle("notification.superx.baseInfos", Bundle().apply {
                        putParcelable("notification.superx.baseInfos.icon", IslandNotifier.brandIcon(ctx))
                        putCharSequence("notification.superx.baseInfos.title", title)
                        putCharSequence("notification.superx.baseInfos.content", body)
                    })
                    putCharSequence("android.title.expanded", title)
                    putCharSequence("android.text.expanded", body)
                }
                builder.addExtras(origin)
                builder.addAction(0, "已取衣", finishPi)
                builder.addAction(0, "+5分钟", extendPi)
            } else {
                builder.extras.putCharSequence("android.title.capsule", chip)
                builder.extras.putCharSequence("android.title.expanded", title)
                builder.extras.putCharSequence("android.text.expanded", body)
                val icon = Icon.createWithResource(ctx, R.drawable.ic_notify_shower)
                builder.addAction(Notification.Action.Builder(icon, "已取衣", finishPi).build())
                builder.addAction(Notification.Action.Builder(icon, "+5分钟", extendPi).build())
            }
            builder.extras.putBoolean("android.requestPromotedOngoing", true)
        } else {
            val icon = Icon.createWithResource(ctx, R.drawable.ic_notify_shower)
            val finishAction = Notification.Action.Builder(icon, "已取衣", finishPi).build()
            val extendAction = Notification.Action.Builder(icon, "+5分钟", extendPi).build()
            builder.addAction(finishAction)
            builder.addAction(extendAction)
            val extras = Bundle().apply {
                putBundle("miui.focus.pics", Bundle().apply { putParcelable(FOCUS_PIC, icon) })
                putBundle("miui.focus.actions", Bundle().apply { putParcelable(FOCUS_ACTION_FINISH, finishAction) })
                putString(FOCUS_PARAMS, buildMiuiFocusJson(ctx, title, body, chip))
            }
            builder.addExtras(extras)
        }
        return builder.build()
    }

    private fun buildMiuiFocusJson(ctx: Context, title: String, body: String, chip: String): String =
        runCatching {
            val picInfo = JSONObject().put("type", 1).put("pic", FOCUS_PIC)
            val textInfo = JSONObject().put("title", chip).put("useHighLight", false)
            val column = JSONObject().put("type", 1).put("picInfo", picInfo).put("textInfo", textInfo)
            val compactColumn = JSONObject().put("type", 6).put("picInfo", picInfo).put("textInfo", textInfo)
            val island = JSONObject()
                .put("islandProperty", 2)
                .put("bigIslandArea", JSONObject().put("imageTextInfoLeft", column))
                .put("smallIslandArea", JSONObject().put("imageTextInfoRight", compactColumn))
            val action = JSONObject().put("action", FOCUS_ACTION_FINISH)
            val version = JSONObject()
                .put("protocol", 1)
                .put("business", "solu_laundry")
                .put("islandFirstFloat", false)
                .put("enableFloat", false)
                .put("updatable", true)
                .put("filterWhenNoPermission", false)
                .put("baseInfo", JSONObject().put("type", 2).put("title", title).put("content", body))
                .put("param_island", island)
                .put("actions", JSONArray().put(action))
                .put("hintInfo", JSONObject().put("type", 1).put("title", "已取衣").put("actionInfo", action))
            val protocol = Settings.System.getInt(ctx.contentResolver, "notification_focus_protocol", 0)
            if (protocol < 3) version.put("ticker", chip).put("tickerPic", FOCUS_PIC)
            JSONObject().put("param_v2", version).toString()
        }.getOrDefault("")

    private fun cancelIsland(ctx: Context, nm: NotificationManager) {
        val prior = currentNotification
        currentNotification = null
        if (Build.VERSION.SDK_INT >= 36 && IslandNotifier.usesOriginIsland() && prior != null) {
            runCatching {
                val dismiss = prior.clone()
                dismiss.flags = dismiss.flags and
                    (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_NO_CLEAR or
                        Notification.FLAG_PROMOTED_ONGOING).inv()
                dismiss.extras.putInt("notification.superx.operation", 2)
                dismiss.extras.putBoolean("android.requestPromotedOngoing", false)
                nm.notify(ISLAND_ID, dismiss)
                main.postDelayed({ runCatching { if (currentNotification == null) nm.cancel(ISLAND_ID) } }, 400L)
            }
        } else {
            runCatching { nm.cancel(ISLAND_ID) }
        }
    }

    internal fun computeNextWakeMs(
        state: LaundrySnapshot,
        nowMs: Long,
        yielded: Boolean,
        needsMinuteTick: Boolean
    ): Long? {
        if (state.activeOrders.isEmpty()) return null
        val candidates = mutableListOf<Long>()
        if (yielded) candidates += nowMs + 15_000L
        for (order in state.activeOrders) {
            if (!order.doneAlerted && order.endsAtMs > nowMs) {
                candidates += order.endsAtMs
            }
            if (!order.preAlerted && state.leadAlertMinutes > 0) {
                val preAt = order.endsAtMs - state.leadAlertMinutes * 60_000L
                if (preAt > nowMs) candidates += preAt
            }
        }
        if (needsMinuteTick && state.activeOrders.any { it.endsAtMs > nowMs }) {
            candidates += nowMs + 60_000L
        }
        return candidates.minOrNull()
    }

    private fun scheduleNextWake(ctx: Context, state: LaundrySnapshot, nowMs: Long, yielded: Boolean) {
        val alarm = ctx.getSystemService(AlarmManager::class.java) ?: return
        val nextAt = computeNextWakeMs(
            state = state,
            nowMs = nowMs,
            yielded = yielded,
            needsMinuteTick = IslandNotifier.usesStaticTimerChip(ctx)
        )
        if (nextAt == null) {
            cancelAlarm(ctx)
            return
        }
        val pi = PendingIntent.getBroadcast(
            ctx,
            WAKE_REQ_CODE,
            receiverIntent(ctx, LAUNDRY_ACTION_WAKE),
            FLAGS
        )
        val canExact = Build.VERSION.SDK_INT < 31 || alarm.canScheduleExactAlarms()
        if (canExact) {
            try {
                alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextAt, pi)
                return
            } catch (_: SecurityException) {
            }
        }
        runCatching { alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextAt, pi) }
    }

    private fun cancelAlarm(ctx: Context) {
        val alarm = ctx.getSystemService(AlarmManager::class.java) ?: return
        val existing = PendingIntent.getBroadcast(
            ctx,
            WAKE_REQ_CODE,
            receiverIntent(ctx, LAUNDRY_ACTION_WAKE),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        runCatching { alarm.cancel(existing) }
        existing.cancel()
    }
}
