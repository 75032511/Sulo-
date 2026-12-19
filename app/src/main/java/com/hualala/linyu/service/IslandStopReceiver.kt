package com.hualala.linyu.service

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.hualala.linyu.R
import com.hualala.linyu.data.ShowerOrderTarget
import com.hualala.linyu.utils.Notifier
import com.hualala.linyu.utils.PrefsHelper

/** Receive the OriginOS island action immediately, then delegate the real stop to the service. */
class IslandStopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Notifier.ACTION_STOP_SHOWER) return
        val target = ShowerOrderTarget.fromIntent(intent)
        val valid = target != null && target.snCode == intent.getStringExtra(ShowerWatchService.EXTRA_SNCODE)
        dispatchStopOnce(valid, {
            val service = Intent(intent).setClass(context, ShowerWatchService::class.java)
            val started = if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(service)
                else context.startService(service)
            started != null
        }) { error ->
            Log.w("IslandStopReceiver", "Stop request was not delivered", error)
            reportUndelivered(context, target.takeIf { valid })
        }
    }

    private fun reportUndelivered(context: Context, target: ShowerOrderTarget?) {
        val title = "停水请求未送达"
        val body = "设备可能仍在用水。请打开Solu校园，确认原订单状态。"
        val posted = runCatching {
            if (target == null || (PrefsHelper.isInitialized && !PrefsHelper.notifyEnabled) ||
                !Notifier.canNotify(context)) return@runCatching false
            val manager = context.getSystemService(NotificationManager::class.java) ?: return@runCatching false
            Notifier.ensureChannels(context)
            if (Build.VERSION.SDK_INT >= 26 &&
                manager.getNotificationChannel(Notifier.CHANNEL_EVENTS)?.importance == NotificationManager.IMPORTANCE_NONE)
                return@runCatching false
            val note = NotificationCompat.Builder(context, Notifier.CHANNEL_EVENTS)
                .setSmallIcon(R.drawable.ic_notify_shower).setContentTitle(title).setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setAutoCancel(true)
                // Pure navigation. MainActivity rechecks owner + original order when the link is opened.
                .setContentIntent(Notifier.openApp(context, 0, target)).build()
            val key = com.hualala.linyu.data.showerReceiptKey(target.owner, target.snCode, target.orderNo, target.startedAtMs)
                ?: return@runCatching false
            manager.notify("stop-undelivered:$key", 1015, note)
            true
        }.getOrDefault(false)
        if (!posted) Toast.makeText(context, "$title。$body", Toast.LENGTH_LONG).show()
    }
}

/** Local delivery only; acceptance is not evidence that the device actually stopped. */
internal inline fun dispatchStopOnce(
    valid: Boolean, start: () -> Boolean, onUndelivered: (RuntimeException?) -> Unit
) {
    if (!valid) {
        onUndelivered(null)
        return
    }
    val accepted = try { start() } catch (e: RuntimeException) {
        onUndelivered(e)
        return
    }
    if (!accepted) onUndelivered(null)
}
