package com.hualala.linyu.laundry

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson

object LaundryStateBus {
    var version by mutableIntStateOf(0)
        private set

    fun notifyChanged() {
        version++
    }
}

data class LaundrySnapshot(
    val devices: List<LaundryDevice> = emptyList(),
    val activeOrders: List<LaundryOrder> = emptyList(),
    val historyOrders: List<LaundryOrder> = emptyList(),
    val pendingLaunch: PendingLaundryLaunch? = null,
    val autoSyncEnabled: Boolean = false,
    val leadAlertMinutes: Int = 3
)

object LaundryRepository {
    private const val PREF_NAME = "solu_laundry_v1"
    private const val KEY_SNAPSHOT = "snapshot"
    private const val MAX_HISTORY = 100

    private val lock = Any()
    private val gson = Gson()
    @Volatile private var prefs: SharedPreferences? = null

    private fun store(ctx: Context): SharedPreferences =
        prefs ?: synchronized(lock) {
            prefs ?: ctx.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).also {
                prefs = it
            }
        }

    fun load(ctx: Context): LaundrySnapshot = synchronized(lock) {
        val raw = store(ctx).getString(KEY_SNAPSHOT, null) ?: return LaundrySnapshot()
        runCatching { gson.fromJson(raw, LaundrySnapshot::class.java) }.getOrNull() ?: LaundrySnapshot()
    }

    private fun save(ctx: Context, snapshot: LaundrySnapshot) {
        store(ctx).edit().putString(KEY_SNAPSHOT, gson.toJson(snapshot)).apply()
        LaundryStateBus.notifyChanged()
    }

    fun update(ctx: Context, block: (LaundrySnapshot) -> LaundrySnapshot): LaundrySnapshot = synchronized(lock) {
        val updated = block(load(ctx))
        save(ctx, updated)
        updated
    }

    fun upsertScannedDevice(ctx: Context, parsed: ParsedUjingQr, nowMs: Long = System.currentTimeMillis()): LaundryDevice {
        var result: LaundryDevice? = null
        update(ctx) { state ->
            val existing = state.devices.find { it.code == parsed.deviceCode }
            val updatedDevice = if (existing != null) {
                existing.copy(qrUrl = parsed.qrUrl, lastUsedAtMs = nowMs)
            } else {
                LaundryDevice(
                    code = parsed.deviceCode,
                    qrUrl = parsed.qrUrl,
                    lastUsedAtMs = nowMs
                )
            }
            result = updatedDevice
            val rest = state.devices.filterNot { it.code == parsed.deviceCode }
            state.copy(devices = sortDevices(rest + updatedDevice))
        }
        return result!!
    }

    fun upsertSharedDevice(
        ctx: Context,
        parsed: ParsedAlipayShareLink,
        alias: String = "",
        nowMs: Long = System.currentTimeMillis()
    ): LaundryDevice {
        var result: LaundryDevice? = null
        update(ctx) { state ->
            val existing = state.devices.find { it.code == parsed.deviceId || it.directPage == parsed.directPage }
            val updatedDevice = if (existing != null) {
                existing.copy(
                    directPage = parsed.directPage,
                    directScheme = parsed.directScheme,
                    type = parsed.deviceType,
                    alias = alias.trim().ifBlank { existing.alias },
                    lastUsedAtMs = nowMs
                )
            } else {
                LaundryDevice(
                    code = parsed.deviceId,
                    qrUrl = "",
                    alias = alias.trim(),
                    type = parsed.deviceType,
                    lastUsedAtMs = nowMs,
                    directPage = parsed.directPage,
                    directScheme = parsed.directScheme
                )
            }
            result = updatedDevice
            val rest = state.devices.filterNot { it.code == updatedDevice.code }
            state.copy(devices = sortDevices(rest + updatedDevice))
        }
        return result!!
    }

    fun saveDevice(ctx: Context, device: LaundryDevice): LaundrySnapshot = update(ctx) { state ->
        val rest = state.devices.filterNot { it.code == device.code }
        state.copy(devices = sortDevices(rest + device))
    }

    fun removeDevice(ctx: Context, code: String): LaundrySnapshot = update(ctx) { state ->
        state.copy(devices = state.devices.filterNot { it.code == code })
    }

    fun togglePin(ctx: Context, code: String): LaundrySnapshot = update(ctx) { state ->
        val updated = state.devices.map { if (it.code == code) it.copy(pinned = !it.pinned) else it }
        state.copy(devices = sortDevices(updated))
    }

    fun markQuickLaunch(ctx: Context, nowMs: Long = System.currentTimeMillis()): LaundrySnapshot =
        update(ctx) { state ->
            state.copy(
                pendingLaunch = PendingLaundryLaunch(
                    deviceCode = "",
                    deviceName = "宿舍洗烘机",
                    qrUrl = "",
                    deviceType = LaundryDeviceType.WASHER,
                    launchedAtMs = nowMs
                )
            )
        }

    fun markPendingLaunch(ctx: Context, device: LaundryDevice, nowMs: Long = System.currentTimeMillis()): LaundrySnapshot =
        update(ctx) { state ->
            val updatedDevices = sortDevices(
                state.devices.filterNot { it.code == device.code } + device.copy(lastUsedAtMs = nowMs)
            )
            state.copy(
                devices = updatedDevices,
                pendingLaunch = PendingLaundryLaunch(
                    deviceCode = device.code,
                    deviceName = device.displayName(),
                    qrUrl = device.qrUrl,
                    deviceType = device.type,
                    launchedAtMs = nowMs
                )
            )
        }

    fun clearPendingLaunch(ctx: Context): LaundrySnapshot = update(ctx) { it.copy(pendingLaunch = null) }

    fun setAutoSyncEnabled(ctx: Context, enabled: Boolean): LaundrySnapshot = update(ctx) {
        it.copy(autoSyncEnabled = enabled)
    }

    fun setLeadAlertMinutes(ctx: Context, minutes: Int): LaundrySnapshot = update(ctx) {
        it.copy(leadAlertMinutes = minutes.coerceIn(0, 15))
    }

    fun startOrder(
        ctx: Context,
        deviceCode: String,
        deviceName: String,
        qrUrl: String,
        modeName: String,
        deviceType: LaundryDeviceType,
        durationMinutes: Int,
        amountYuan: Double? = null,
        source: LaundrySource = LaundrySource.MANUAL,
        nowMs: Long = System.currentTimeMillis()
    ): LaundryOrder {
        val safeMinutes = durationMinutes.coerceIn(1, 360)
        val order = LaundryOrder(
            deviceCode = deviceCode,
            deviceName = deviceName.ifBlank { "${deviceType.label} · ${deviceCode.takeLast(4)}" },
            qrUrl = qrUrl,
            modeName = modeName.ifBlank { "洗烘" },
            deviceType = deviceType,
            durationMinutes = safeMinutes,
            startedAtMs = nowMs,
            endsAtMs = nowMs + safeMinutes * 60_000L,
            amountYuan = amountYuan?.takeIf { it > 0.0 },
            source = source
        )
        update(ctx) { state ->
            // Replace active order on the same machine if any, otherwise coexist for multi-machine washing+drying.
            val others = state.activeOrders.filterNot { it.deviceCode == deviceCode && deviceCode.isNotEmpty() }
            state.copy(
                activeOrders = (others + order).sortedBy { it.endsAtMs },
                pendingLaunch = if (state.pendingLaunch?.deviceCode == deviceCode) null else state.pendingLaunch
            )
        }
        return order
    }

    fun extendOrder(ctx: Context, orderId: String, extraMinutes: Int = 5, nowMs: Long = System.currentTimeMillis()): LaundrySnapshot =
        update(ctx) { state ->
            val delta = extraMinutes.coerceIn(1, 120) * 60_000L
            val nextActive = state.activeOrders.map { order ->
                if (order.id == orderId) {
                    val base = maxOf(order.endsAtMs, nowMs)
                    order.copy(
                        endsAtMs = base + delta,
                        durationMinutes = order.durationMinutes + extraMinutes.coerceIn(1, 120),
                        preAlerted = false,
                        doneAlerted = false
                    )
                } else order
            }.sortedBy { it.endsAtMs }
            state.copy(activeOrders = nextActive)
        }

    fun finishOrder(ctx: Context, orderId: String, nowMs: Long = System.currentTimeMillis()): LaundrySnapshot =
        update(ctx) { state ->
            val target = state.activeOrders.find { it.id == orderId } ?: return@update state
            val finished = target.copy(finishedAtMs = nowMs, doneAlerted = true)
            state.copy(
                activeOrders = state.activeOrders.filterNot { it.id == orderId },
                historyOrders = (listOf(finished) + state.historyOrders).take(MAX_HISTORY)
            )
        }

    fun finishPrimaryActive(ctx: Context, nowMs: Long = System.currentTimeMillis()): LaundrySnapshot {
        val current = load(ctx).activeOrders.minByOrNull { it.endsAtMs } ?: return load(ctx)
        return finishOrder(ctx, current.id, nowMs)
    }

    fun extendPrimaryActive(ctx: Context, extraMinutes: Int = 5, nowMs: Long = System.currentTimeMillis()): LaundrySnapshot {
        val current = load(ctx).activeOrders.minByOrNull { it.endsAtMs } ?: return load(ctx)
        return extendOrder(ctx, current.id, extraMinutes, nowMs)
    }

    fun markAlerts(ctx: Context, preAlertIds: Set<String>, doneAlertIds: Set<String>): LaundrySnapshot =
        update(ctx) { state ->
            if (preAlertIds.isEmpty() && doneAlertIds.isEmpty()) return@update state
            state.copy(
                activeOrders = state.activeOrders.map { order ->
                    order.copy(
                        preAlerted = order.preAlerted || order.id in preAlertIds,
                        doneAlerted = order.doneAlerted || order.id in doneAlertIds
                    )
                }
            )
        }

    fun deleteHistory(ctx: Context, orderId: String): LaundrySnapshot = update(ctx) { state ->
        state.copy(historyOrders = state.historyOrders.filterNot { it.id == orderId })
    }

    fun applyNotificationEvent(
        ctx: Context,
        event: LaundryNoticeEvent,
        nowMs: Long = System.currentTimeMillis()
    ): LaundryNoticeApplyResult {
        var applied: LaundryNoticeApplyResult = LaundryNoticeApplyResult.Ignored
        update(ctx) { state ->
            if (!state.autoSyncEnabled) return@update state
            val next = applyEventPure(state, event, nowMs)
            applied = next.second
            next.first
        }
        return applied
    }

    internal fun applyEventPure(
        state: LaundrySnapshot,
        event: LaundryNoticeEvent,
        nowMs: Long
    ): Pair<LaundrySnapshot, LaundryNoticeApplyResult> {
        val active = state.activeOrders.sortedBy { it.endsAtMs }
        return when (event) {
            is LaundryNoticeEvent.Finished -> {
                val target = active.firstOrNull {
                    event.deviceTypeHint == null || it.deviceType == event.deviceTypeHint
                } ?: active.firstOrNull() ?: return state to LaundryNoticeApplyResult.Ignored
                val updatedOrder = target.copy(endsAtMs = minOf(target.endsAtMs, nowMs), doneAlerted = true)
                val updatedList = active.map { if (it.id == target.id) updatedOrder else it }
                state.copy(activeOrders = updatedList) to LaundryNoticeApplyResult.MarkedDone(updatedOrder)
            }
            is LaundryNoticeEvent.Remaining -> {
                val newEnd = nowMs + event.remainingMinutes * 60_000L
                val existing = active.firstOrNull {
                    event.deviceTypeHint == null || it.deviceType == event.deviceTypeHint
                } ?: active.firstOrNull()
                if (existing != null) {
                    val updatedOrder = existing.copy(
                        endsAtMs = newEnd,
                        modeName = event.modeHint ?: existing.modeName,
                        source = LaundrySource.NOTIFICATION,
                        preAlerted = existing.preAlerted && event.remainingMinutes <= state.leadAlertMinutes,
                        doneAlerted = false
                    )
                    val updatedList = active.map { if (it.id == existing.id) updatedOrder else it }.sortedBy { it.endsAtMs }
                    state.copy(activeOrders = updatedList, pendingLaunch = null) to
                        LaundryNoticeApplyResult.Updated(updatedOrder)
                } else {
                    val pending = state.pendingLaunch?.takeIf { it.isFresh(nowMs) }
                    val type = event.deviceTypeHint ?: pending?.deviceType ?: LaundryDeviceType.WASHER
                    val created = LaundryOrder(
                        deviceCode = pending?.deviceCode ?: "",
                        deviceName = pending?.deviceName ?: "U净${type.label}",
                        qrUrl = pending?.qrUrl ?: "",
                        modeName = event.modeHint ?: "洗烘",
                        deviceType = type,
                        durationMinutes = event.remainingMinutes,
                        startedAtMs = nowMs,
                        endsAtMs = newEnd,
                        source = LaundrySource.NOTIFICATION
                    )
                    state.copy(
                        activeOrders = (active + created).sortedBy { it.endsAtMs },
                        pendingLaunch = null
                    ) to LaundryNoticeApplyResult.Started(created)
                }
            }
            is LaundryNoticeEvent.Started -> {
                val pending = state.pendingLaunch?.takeIf { it.isFresh(nowMs) }
                // Avoid duplicating an order just created in the last 2 minutes for the same machine.
                val duplicate = active.firstOrNull {
                    (pending != null && it.deviceCode == pending.deviceCode) ||
                        (nowMs - it.startedAtMs) in 0L..120_000L
                }
                if (duplicate != null) {
                    val updatedOrder = duplicate.copy(
                        modeName = event.modeHint ?: duplicate.modeName,
                        durationMinutes = event.durationMinutes,
                        endsAtMs = duplicate.startedAtMs + event.durationMinutes * 60_000L,
                        source = LaundrySource.NOTIFICATION
                    )
                    val updatedList = active.map { if (it.id == duplicate.id) updatedOrder else it }.sortedBy { it.endsAtMs }
                    state.copy(activeOrders = updatedList, pendingLaunch = null) to
                        LaundryNoticeApplyResult.Updated(updatedOrder)
                } else {
                    val type = event.deviceTypeHint ?: pending?.deviceType ?: LaundryDeviceType.WASHER
                    val created = LaundryOrder(
                        deviceCode = pending?.deviceCode ?: "",
                        deviceName = pending?.deviceName ?: "U净${type.label}",
                        qrUrl = pending?.qrUrl ?: "",
                        modeName = event.modeHint ?: "标准洗",
                        deviceType = type,
                        durationMinutes = event.durationMinutes,
                        startedAtMs = nowMs,
                        endsAtMs = nowMs + event.durationMinutes * 60_000L,
                        source = LaundrySource.NOTIFICATION
                    )
                    state.copy(
                        activeOrders = (active + created).sortedBy { it.endsAtMs },
                        pendingLaunch = null
                    ) to LaundryNoticeApplyResult.Started(created)
                }
            }
        }
    }

    private fun sortDevices(list: List<LaundryDevice>): List<LaundryDevice> =
        list.sortedWith(compareByDescending<LaundryDevice> { it.pinned }.thenByDescending { it.lastUsedAtMs })
}

sealed interface LaundryNoticeApplyResult {
    data object Ignored : LaundryNoticeApplyResult
    data class Started(val order: LaundryOrder) : LaundryNoticeApplyResult
    data class Updated(val order: LaundryOrder) : LaundryNoticeApplyResult
    data class MarkedDone(val order: LaundryOrder) : LaundryNoticeApplyResult
}
