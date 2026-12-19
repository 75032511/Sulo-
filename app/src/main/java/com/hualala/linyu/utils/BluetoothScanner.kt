package com.hualala.linyu.utils

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.hualala.linyu.model.NearbyDevice

/** Each scan acquires a live adapter, owns its callback and cannot finish a later scan. */
class BluetoothScanner(
    context: Context,
    private val onDeviceFound: (NearbyDevice) -> Unit,
    private val onScanTimeout: ((ok: Boolean) -> Unit)? = null
) {
    private val bluetoothManager = context.applicationContext.getSystemService(BluetoothManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val attempts = ScanAttemptGate()
    private data class Active(val id: Long, val scanner: BluetoothLeScanner, val callback: ScanCallback)
    private var active: Active? = null
    private var timeoutRunnable: Runnable? = null

    @SuppressLint("MissingPermission")
    internal fun startScan(timeoutMillis: Long = 5_000): ScanStartOutcome {
        return attempts.start(acquire = { bluetoothManager?.adapter?.bluetoothLeScanner }) { scanner, id ->
            val callback = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult) {
                    if (!attempts.owns(id)) return
                    try {
                        val device = result.device
                        val name = device.name ?: return
                        if (name.contains("KLCXKJ-Water", ignoreCase = true)) {
                            onDeviceFound(NearbyDevice(name = name, mac = device.address, rssi = result.rssi))
                        }
                    } catch (_: SecurityException) {
                        finish(id, success = false, notify = true)
                    }
                }
                override fun onScanFailed(errorCode: Int) {
                    finish(id, success = false, notify = true)
                }
            }
            val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
            scanner.startScan(null, settings, callback)
            if (attempts.owns(id)) {
                active = Active(id, scanner, callback)
                timeoutRunnable = Runnable { finish(id, success = true, notify = true) }
                    .also { handler.postDelayed(it, timeoutMillis) }
            }
        }
    }

    fun stopScan() {
        active?.let { finish(it.id, success = false, notify = false) }
    }

    @SuppressLint("MissingPermission")
    private fun finish(id: Long, success: Boolean, notify: Boolean) {
        if (!attempts.end(id)) return
        timeoutRunnable?.let(handler::removeCallbacks)
        timeoutRunnable = null
        val run = active
        active = null
        var ok = success
        if (run != null && run.id == id) {
            try {
                run.scanner.stopScan(run.callback)
            } catch (_: SecurityException) { ok = false }
              catch (_: IllegalStateException) { ok = false }
        }
        if (notify) onScanTimeout?.invoke(ok)
    }
}
