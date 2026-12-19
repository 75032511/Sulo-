package com.hualala.linyu.laundry

import android.app.Notification
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

class LaundryAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        Thread({
            try {
                val app = context.applicationContext
                if (intent?.action in REBIND_ACTIONS) {
                    LaundryNoticeBridge.ensureListenerBound(app)
                }
                LaundryIsland.handleReceiver(app, intent)
            } catch (e: Exception) {
                Log.w("LaundryAlarm", "Failed to process laundry event", e)
            } finally {
                pending.finish()
            }
        }, "solu-laundry-alarm").start()
    }

    private companion object {
        val REBIND_ACTIONS = setOf(
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_USER_UNLOCKED,
        )
    }
}

object LaundryNoticeBridge {
    fun isListenerEnabled(ctx: Context): Boolean {
        val enabled = runCatching {
            Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners")
        }.getOrNull().orEmpty()
        return enabled.split(':').any { entry ->
            entry.startsWith("${ctx.packageName}/")
        }
    }

    fun openListenerSettings(ctx: Context): Boolean = runCatching {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(intent)
        true
    }.getOrDefault(false)

    @JvmStatic
    fun ensureListenerBound(ctx: Context) {
        if (!isListenerEnabled(ctx)) return
        val cls = if (ctx.packageName == "com.hualala.linyu") {
            LaundryNotificationListenerService::class.java.name
        } else {
            "com.nebula.suli.LaundryNoticeListener"
        }
        runCatching {
            NotificationListenerService.requestRebind(ComponentName(ctx.packageName, cls))
        }.onFailure {
            Log.w("LaundryNotice", "Failed to request listener rebind", it)
        }
    }

    @JvmStatic
    fun onNotificationPosted(ctx: Context, sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg !in LaundryNoticeParser.SUPPORTED_PACKAGES) return
        val app = ctx.applicationContext
        if (!LaundryRepository.load(app).autoSyncEnabled) return
        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        val body = listOfNotNull(text, bigText).distinct().joinToString(" ")
        val event = LaundryNoticeParser.parse(pkg, title, body) ?: return
        when (val result = LaundryRepository.applyNotificationEvent(app, event)) {
            is LaundryNoticeApplyResult.Started,
            is LaundryNoticeApplyResult.Updated,
            is LaundryNoticeApplyResult.MarkedDone -> {
                LaundryIsland.sync(app)
            }
            LaundryNoticeApplyResult.Ignored -> Unit
        }
    }
}

class LaundryNotificationListenerService : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        runCatching {
            LaundryNoticeBridge.onNotificationPosted(applicationContext, sbn)
        }.onFailure {
            Log.w("LaundryNotice", "Failed to parse posted notification", it)
        }
    }
}
