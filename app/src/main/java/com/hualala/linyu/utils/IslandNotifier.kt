package com.hualala.linyu.utils

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import com.hualala.linyu.R
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * 真实业务使用的灵动岛通知层。
 *
 * 这不是测试模拟服务：它只负责把Solu校园已有的用水状态转换成灵动岛协议，
 * 停水动作仍然由 ShowerWatchService 处理，结算金额仍然由 SettlementEngine 提供。
 */
internal object IslandNotifier {
    // Match the service's foreground notification ID for live promotion.
    const val ID = 1001
    const val RESULT_ID = 1203
    private const val RESULT_DURATION_MS = 5_000L
    private const val UNRESOLVED_DURATION_MS = 8_000L
    private const val ORIGIN_DISMISS_GRACE_MS = 500L
    val resultId: Int get() = if (usesOriginIsland()) ID else RESULT_ID

    internal const val CHANNEL = "suli_island_runtime"
    private const val RESULT_TOKEN = "com.hualala.linyu.island.SETTLEMENT_TOKEN"
    private val resultHandler = Handler(Looper.getMainLooper())
    private const val FOCUS_PARAMS = "miui.focus.param"
    private const val PICTURE = "miui.focus.pic_service"
    private const val END_ACTION = "miui.focus.action_finish_shower"
    private const val SCENE = "suli_runtime"

    val lane = ShowerNoticeLane()
    // Only the current watchdog may relinquish its own foreground record.
    var releaseServiceSlot: (() -> Unit)? = null
    var refreshServiceSlot: (() -> Unit)? = null

    fun markLive(context: Context): Long {
        val previous = currentResult
        if (previous != null && resultId != ID) cancelCurrentResult(context, previous)
        currentResult = null
        return lane.publishLive()
    }

    private var currentResult: Notification? = null

    /** Build the same notification as a foreground-service notification. */
    fun foregroundInUse(
        context: Context,
        title: String,
        body: String,
        chip: String,
        startedAtMs: Long,
        contentIntent: PendingIntent?,
        stopIntent: PendingIntent?
    ): Notification? = foreground(
        context, title, body, chip, startedAtMs, contentIntent, stopIntent, ongoing = true
    )

    fun foregroundSettling(
        context: Context,
        title: String,
        body: String,
        chip: String,
        contentIntent: PendingIntent?
    ): Notification? = foreground(
        context, title, body, chip, 0L, contentIntent, null, ongoing = true
    )

    private fun foregroundFinished(
        context: Context,
        title: String,
        body: String,
        chip: String,
        contentIntent: PendingIntent?,
        timeoutAfterMs: Long
    ): Notification? = buildNotification(
        context, title, body, chip, 0L, contentIntent, null, true, timeoutAfterMs
    )?.apply { extras.putString(RESULT_TOKEN, UUID.randomUUID().toString()) }

    fun isCurrentResult(context: Context, expected: Notification): Boolean {
        val token = expected.extras.getString(RESULT_TOKEN) ?: return false
        if (!lane.ownsResult(token)) return false
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return manager.activeNotifications.any {
            it.id == resultId && it.notification.extras.getString(RESULT_TOKEN) == token
        }
    }

    fun cancelCurrentResult(context: Context, expected: Notification) {
        if (isCurrentResult(context, expected)) {
            context.getSystemService(NotificationManager::class.java)?.cancel(resultId)
            runCatching { com.hualala.linyu.laundry.LaundryIsland.sync(context.applicationContext) }
        }
    }

    fun showFinished(
        context: Context,
        title: String,
        body: String,
        chip: String,
        contentIntent: PendingIntent?,
        amountReady: Boolean
    ): Notification? {
        val timeout = if (amountReady) RESULT_DURATION_MS else UNRESOLVED_DURATION_MS
        val systemTimeout = timeout + if (usesOriginIsland()) ORIGIN_DISMISS_GRACE_MS else 0L
        val notification = foregroundFinished(context, title, body, chip, contentIntent, systemTimeout) ?: return null
        return if (publishResult(context, notification)) notification else null
    }

    private fun publishResult(context: Context, notification: Notification): Boolean {
        val app = context.applicationContext
        val manager = app.getSystemService(NotificationManager::class.java) ?: return false
        if (PrefsHelper.getActiveOrders().isNotEmpty() || !available(app)) return false
        if (runCatching { releaseServiceSlot?.invoke() }.onFailure {
                AppLogger.e("无法交接用水通知，保留当前前台状态", it)
            }.isFailure) return false
        // The VM/widget can publish a live row before the watchdog attaches. Retire only this
        // process's outstanding row, and only when it is not replaced in-place by the result.
        lane.currentLiveToken?.let { prior ->
            if (resultId != ID && PrefsHelper.getActiveOrders().isEmpty() && lane.ownsLive(prior)) {
                manager.cancel(ID)
                lane.clearLive(prior)
            }
        }
        try {
            manager.notify(resultId, notification)
        } catch (_: SecurityException) {
            return false
        }
        currentResult = notification
        lane.publishedResult(notification.extras.getString(RESULT_TOKEN)!!)
        if (!usesOriginIsland()) return true
        resultHandler.postDelayed({
            synchronized(lane) {
              if (PrefsHelper.getActiveOrders().isEmpty() && isCurrentResult(app, notification)) {
                val dismiss = notification.clone()
                dismiss.flags = dismiss.flags and
                    (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_NO_CLEAR or
                        Notification.FLAG_PROMOTED_ONGOING).inv()
                dismiss.extras.putInt("notification.superx.operation", 2)
                dismiss.extras.putBoolean("android.requestPromotedOngoing", false)
                runCatching { manager.notify(resultId, dismiss) }
                resultHandler.postDelayed({
                    synchronized(lane) {
                        if (PrefsHelper.getActiveOrders().isEmpty()) cancelCurrentResult(app, notification)
                    }
                }, ORIGIN_DISMISS_GRACE_MS / 2)
              }
            }
        }, notification.timeoutAfter - ORIGIN_DISMISS_GRACE_MS)
        return true
    }

    @Volatile
    private var cachedBrandBitmap: android.graphics.Bitmap? = null

    fun brandIcon(context: Context): Icon {
        val bmp = cachedBrandBitmap ?: synchronized(this) {
            cachedBrandBitmap ?: runCatching {
                val res = context.applicationContext.resources
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeResource(res, R.drawable.app_logo, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= 128 && bounds.outHeight / (sample * 2) >= 128) sample *= 2
                val raw = android.graphics.BitmapFactory.decodeResource(
                    res, R.drawable.app_logo, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
                ) ?: return@runCatching null
                val scaled = android.graphics.Bitmap.createScaledBitmap(raw, 128, 128, true)
                if (scaled !== raw) raw.recycle()
                scaled
            }.getOrNull()?.also { cachedBrandBitmap = it }
        }
        return if (bmp != null && !bmp.isRecycled) Icon.createWithBitmap(bmp)
        else Icon.createWithResource(context, R.mipmap.ic_launcher)
    }

    private fun foreground(
        context: Context,
        title: String,
        body: String,
        chip: String,
        startedAtMs: Long,
        contentIntent: PendingIntent?,
        stopIntent: PendingIntent?,
        ongoing: Boolean
    ): Notification? {
        if (!available(context)) return null
        val notification = buildNotification(
            context, title, body, chip, startedAtMs, contentIntent, stopIntent, ongoing
        ) ?: return null
        return notification
    }

    private fun buildNotification(
        context: Context,
        title: String,
        body: String,
        chip: String,
        startedAtMs: Long,
        contentIntent: PendingIntent?,
        stopIntent: PendingIntent?,
        ongoing: Boolean,
        timeoutAfterMs: Long = 0L
    ): Notification? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return null
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Solu校园灵动岛", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "吹风验证码、用水计时和结算结果"
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                }
            )
        }

        val originIsland = usesOriginIsland()
        val originTimer = originIsland && startedAtMs > 0
        val content = if (originTimer) "Solu校园用水进行中" else body
        val channel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) CHANNEL else ""
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, channel)
        } else {
            Notification.Builder(context)
        }
            .setSmallIcon(R.drawable.ic_notify_shower)
            .setContentTitle(title)
            .setContentText(content)
            .setOnlyAlertOnce(true)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .setVisibility(Notification.VISIBILITY_PRIVATE)

        contentIntent?.let { builder.setContentIntent(it) }
        if (startedAtMs > 0) {
            builder.setShowWhen(true).setWhen(startedAtMs)
            if (originTimer || !usesNativeLive()) builder.setUsesChronometer(true)
        }
        if (Build.VERSION.SDK_INT >= 31) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        if (Build.VERSION.SDK_INT >= 36) {
            // OriginOS renders its chronometer on the capsule only without a static short text.
            if (!originTimer) {
                builder.setShortCriticalText(chip)
            }
            if (originIsland) {
                val origin = BundleCompat.bundle()
                origin.putInt("notification.superx.operation", 0)
                origin.putBoolean("notification.superx.showNotify", true)
                origin.putInt("notification.superx.template", 1)
                contentIntent?.let { origin.putParcelable("notification.superx.clickResp", it) }
                origin.putString("notification.superx.scene", "HEALTH_REGISTER")
                origin.putBundle("notification.superx.baseInfos", BundleCompat.bundle().apply {
                    putParcelable("notification.superx.baseInfos.icon", brandIcon(context))
                    putCharSequence("notification.superx.baseInfos.title", title)
                    putCharSequence("notification.superx.baseInfos.content", content)
                })
                origin.putCharSequence("android.title.expanded", title)
                origin.putCharSequence("android.text.expanded", content)
                builder.addExtras(origin)
            } else {
                builder.extras.putCharSequence("android.title.capsule", chip)
                builder.extras.putCharSequence("android.title.expanded", title)
                builder.extras.putCharSequence("android.text.expanded", body)
            }
            builder.extras.putBoolean("android.requestPromotedOngoing", ongoing)
        } else {
            val extras = BundleCompat.bundle()
            val icon = Icon.createWithResource(context, R.drawable.ic_notify_shower)
            val pics = BundleCompat.bundle().apply { putParcelable(PICTURE, icon) }
            extras.putBundle("miui.focus.pics", pics)
            if (stopIntent != null) {
                val action = Notification.Action.Builder(icon, "停水", stopIntent).build()
                builder.addAction(action)
                extras.putBundle("miui.focus.actions", BundleCompat.bundle().apply {
                    putParcelable(END_ACTION, action)
                })
            }
            extras.putString(FOCUS_PARAMS, focusParameters(context, title, body, chip, stopIntent != null))
            builder.addExtras(extras)
        }
        if (stopIntent != null && Build.VERSION.SDK_INT >= 36) {
            val icon = Icon.createWithResource(context, R.drawable.ic_notify_shower)
            if (originIsland) builder.addAction(0, "停水", stopIntent)
            else builder.addAction(Notification.Action.Builder(icon, "停水", stopIntent).build())
        }
        if (timeoutAfterMs > 0 && Build.VERSION.SDK_INT >= 26) builder.setTimeoutAfter(timeoutAfterMs)
        return builder.build()
    }

    fun channelEnabled(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun available(context: Context): Boolean = Notifier.canNotify(context) && channelEnabled(context)

    // Only devices that render a static short label need a process-driven clock.
    fun usesStaticTimerChip(context: Context): Boolean = !usesOriginIsland() &&
        (usesNativeLive() || Build.MANUFACTURER.equals("xiaomi", true) ||
            runCatching { Settings.System.getInt(context.contentResolver, "notification_focus_protocol", 0) > 0 }.getOrDefault(false))

    private fun usesNativeLive(): Boolean = Build.VERSION.SDK_INT >= 36
    fun usesOriginIsland(): Boolean = Build.VERSION.SDK_INT >= 36 &&
        Build.MANUFACTURER.equals("vivo", ignoreCase = true)

    internal fun lessonFocus(context:Context,title:String,body:String,chip:String,action:Notification.Action):android.os.Bundle {
        val key="miui.focus.action_close_lesson"
        return android.os.Bundle().apply {
            putBundle("miui.focus.pics",android.os.Bundle().apply{
                putParcelable(PICTURE,Icon.createWithResource(context,R.drawable.ic_widget_clock))
            })
            putBundle("miui.focus.actions",android.os.Bundle().apply{putParcelable(key,action)})
            putString(FOCUS_PARAMS,focusParameters(context,title,body,chip,true,key,"关闭本节"))
        }
    }

    private fun focusParameters(
        context: Context,
        title: String,
        body: String,
        chip: String,
        hasStop: Boolean, actionKey:String=END_ACTION, actionTitle:String="停水"
    ): String = runCatching {
        val picInfo = JSONObject().put("type", 1).put("pic", PICTURE)
        val textInfo = JSONObject().put("title", chip).put("useHighLight", false)
        val column = JSONObject().put("type", 1).put("picInfo", picInfo).put("textInfo", textInfo)
        val compactColumn = JSONObject().put("type", 6).put("picInfo", picInfo).put("textInfo", textInfo)
        val island = JSONObject()
            .put("islandProperty", if (hasStop) 2 else 1)
            .put("bigIslandArea", JSONObject().put("imageTextInfoLeft", column))
            .put("smallIslandArea", JSONObject().put("imageTextInfoRight", compactColumn))
        val version = JSONObject()
            .put("protocol", 1)
            .put("business", SCENE)
            .put("islandFirstFloat", false)
            .put("enableFloat", false)
            .put("updatable", true)
            .put("filterWhenNoPermission", false)
            .put("baseInfo", JSONObject().put("type", 2).put("title", title).put("content", body))
            .put("param_island", island)
        val protocol = Settings.System.getInt(context.contentResolver, "notification_focus_protocol", 0)
        if (protocol < 3) version.put("ticker", chip).put("tickerPic", PICTURE)
        if (hasStop) {
            val action = JSONObject().put("action", actionKey)
            version.put("actions", JSONArray().put(action))
                .put("hintInfo", JSONObject().put("type", 1).put("title", actionTitle).put("actionInfo", action))
        }
        JSONObject().put("param_v2", version).toString()
    }.getOrDefault("")

    /** Avoid a dependency on androidx core's BundleCompat in this small layer. */
    private object BundleCompat {
        fun bundle() = android.os.Bundle()
    }
}
