package com.hualala.linyu.card

import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import com.hualala.linyu.MainActivity
import com.hualala.linyu.R
import com.hualala.linyu.utils.IslandNotifier

internal const val CARD_ACTION = "com.hualala.linyu.OPEN_CAMPUS_CODE"
private const val ID = 22460
private const val CHANNEL = "suli.campus.live"
private fun target(ctx: Context) = Intent(ctx, MainActivity::class.java).setAction(CARD_ACTION)
    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
private fun Context.say(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

internal fun pinCard(ctx: Context) {
    val ok = runCatching {
        val manager = ctx.getSystemService(ShortcutManager::class.java)!!
        manager.isRequestPinShortcutSupported && manager.requestPinShortcut(
            ShortcutInfo.Builder(ctx, "suli.campus.code").setShortLabel("校园付款码")
                .setIcon(IslandNotifier.brandIcon(ctx))
                .setIntent(target(ctx)).build(), null)
    }.getOrDefault(false)
    if (!ok) ctx.say("桌面暂不支持添加快捷方式")
}

internal fun openOriginal(ctx: Context) {
    val pkg = "com.kust.campuscard"
    val hash = "372972dcd6a0383dac5e8829bea70f31d0258f84533a64b3a4a571cea7ac9438"
    val fingerprint = hash.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    runCatching {
        check(Build.VERSION.SDK_INT >= 28 && ctx.packageManager.hasSigningCertificate(
            pkg, fingerprint, PackageManager.CERT_INPUT_SHA256))
        ctx.startActivity(Intent(Intent.ACTION_MAIN).setClassName(pkg, "$pkg.MainActivity")
            .putExtra("page", "code"))
    }.onFailure { ctx.say("请先安装原版昆工卡包，或使用学校小程序") }
}

internal object CardIsland {
    private const val LOW_ID = 22461
    private const val ORIGIN_DISMISS_GRACE_MS = 1200L
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var currentNotification: Notification? = null
    @Volatile private var pendingDismiss: Runnable? = null

    fun cancelLow(ctx: Context) {
        runCatching { ctx.getSystemService(NotificationManager::class.java)?.cancel(LOW_ID) }
    }

    fun low(ctx: Context) {
        runCatching {
            val nm = ctx.getSystemService(NotificationManager::class.java)!!
            if (!nm.areNotificationsEnabled()) return
            val channel = "suli.campus.balance"
            nm.createNotificationChannel(NotificationChannel(channel, "校园卡低余额提醒",
                NotificationManager.IMPORTANCE_LOW).apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            })
            val tap = PendingIntent.getActivity(ctx, LOW_ID, target(ctx),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            nm.notify(LOW_ID, Notification.Builder(ctx, channel).setSmallIcon(R.drawable.ic_widget_card)
                .setContentTitle("校园卡余额较低").setContentText("低于设定金额 · 点按查看校园卡")
                .setContentIntent(tap).setVisibility(Notification.VISIBILITY_PRIVATE)
                .setAutoCancel(true).setOnlyAlertOnce(true).build())
        }
    }

    private fun clearDismissTask() {
        pendingDismiss?.let { main.removeCallbacks(it) }
        pendingDismiss = null
    }

    @Synchronized fun cancel(ctx: Context) {
        clearDismissTask()
        val app = ctx.applicationContext
        val prior = currentNotification
        currentNotification = null
        runCatching {
            val nm = app.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= 36 && IslandNotifier.usesOriginIsland() && prior != null) {
                val dismiss = prior.clone()
                dismiss.flags = dismiss.flags and
                    (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_NO_CLEAR or
                        Notification.FLAG_PROMOTED_ONGOING).inv()
                dismiss.extras.putInt("notification.superx.operation", 2)
                dismiss.extras.putBoolean("android.requestPromotedOngoing", false)
                runCatching { nm.notify(ID, dismiss) }
                main.postDelayed({
                    runCatching { if (currentNotification == null) nm.cancel(ID) }
                    runCatching { com.hualala.linyu.laundry.LaundryIsland.sync(app) }
                }, 400L)
            } else {
                nm.cancel(ID)
                runCatching { com.hualala.linyu.laundry.LaundryIsland.sync(app) }
            }
        }
    }

    @Synchronized fun show(
        ctx: Context,
        until: Long = 0,
        result: String? = null,
        simulation: Boolean = false,
        creditAmount: Long? = null
    ): Boolean {
        val timer = result == null
        val displayMs = if (timer) until - SystemClock.elapsedRealtime() else 7000L
        if (displayMs <= 0) return false
        val origin = Build.VERSION.SDK_INT >= 36 && IslandNotifier.usesOriginIsland()
        val systemTimeoutMs = displayMs + if (!timer && origin) ORIGIN_DISMISS_GRACE_MS else 0L
        val tag = if (simulation) "模拟 · " else ""
        val title = tag + when {
            timer -> "校园卡付款码"
            creditAmount != null -> "充值已到账"
            else -> "校园卡消费"
        }
        val body = result?.removePrefix("校园卡消费 ")?.removePrefix("充值到账 ")
            ?: if (simulation) "测试倒计时，不会扣款" else "倒计时结束前可用 · 点按返回付款码"
        return runCatching {
            val app = ctx.applicationContext
            val nm = app.getSystemService(NotificationManager::class.java)!!
            if (!nm.areNotificationsEnabled()) return false
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "校园卡付款码与收支提醒",
                NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            })
            if (nm.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return false
            val tap = PendingIntent.getActivity(app, ID, target(app),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val brand = IslandNotifier.brandIcon(app)
            val builder = Notification.Builder(app, CHANNEL).setSmallIcon(R.drawable.ic_widget_card)
                .setContentTitle(title).setContentText(body).setContentIntent(tap)
                .setVisibility(Notification.VISIBILITY_PRIVATE).setOnlyAlertOnce(timer)
                .setOngoing(true).setTimeoutAfter(systemTimeoutMs).setShowWhen(timer)
            if (timer) builder.setWhen(System.currentTimeMillis() + displayMs)
                .setUsesChronometer(true).setChronometerCountDown(true)
            if (Build.VERSION.SDK_INT >= 36) {
                if (!timer) builder.setShortCriticalText(when {
                    creditAmount != null -> creditChip(creditAmount)
                    simulation -> "模拟¥12"
                    else -> result!!.substringBefore(" · ").removePrefix("校园卡消费 ").let { if (it.length <= 7) it else "已消费" }
                })
                val extras = Bundle().apply {
                    putBoolean("android.requestPromotedOngoing", true)
                    putCharSequence("android.title.expanded", title)
                    putCharSequence("android.text.expanded", body)
                    if (origin) {
                        putInt("notification.superx.operation", 0)
                        putBoolean("notification.superx.showNotify", true)
                        putInt("notification.superx.template", 1)
                        putParcelable("notification.superx.clickResp", tap)
                        putString("notification.superx.scene", "HEALTH_REGISTER")
                        putBundle("notification.superx.baseInfos", Bundle().apply {
                            putParcelable("notification.superx.baseInfos.icon", brand)
                            putCharSequence("notification.superx.baseInfos.title", title)
                            putCharSequence("notification.superx.baseInfos.content", body)
                        })
                    }
                }
                builder.addExtras(extras)
            }
            com.hualala.linyu.course.SchoolLive.yieldToService(app)
            val built = builder.build()
            clearDismissTask()
            currentNotification = built
            nm.notify(ID, built)
            if (!timer && origin) {
                val task = Runnable {
                    synchronized(this@CardIsland) {
                        if (currentNotification === built) cancel(app)
                    }
                }
                pendingDismiss = task
                main.postDelayed(task, displayMs)
            }
            true
        }.getOrDefault(false)
    }
}
