package com.hualala.linyu.service

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import com.hualala.linyu.api.NetworkModule
import com.hualala.linyu.data.SettlementEngine
import com.hualala.linyu.data.canRetryInBackground
import com.hualala.linyu.utils.AppLogger
import com.hualala.linyu.utils.IslandNotifier
import com.hualala.linyu.utils.Notifier
import com.hualala.linyu.utils.PrefsHelper
import com.hualala.linyu.widget.LinYuWidget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Rechecks delayed bills without depending on an open activity or foreground service. */
class SettlementRetryService : JobService() {
    private var current: JobParameters? = null
    private var worker: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        current = params
        worker = CoroutineScope(Dispatchers.IO).launch {
            val retry = try {
                resolvePending()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("后台结算查询失败", e)
                PrefsHelper.isInitialized && PrefsHelper.isLoggedIn && PrefsHelper.getPendingSettlements().any {
                    it.canRetryInBackground(NetworkModule.session().owner, System.currentTimeMillis())
                }
            }
            withContext(Dispatchers.Main) {
                if (current === params) {
                    current = null
                    worker = null
                    jobFinished(params, retry)
                }
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        if (current === params) cancelWork()
        return true
    }

    override fun onDestroy() {
        cancelWork()
        super.onDestroy()
    }

    private fun cancelWork() {
        current = null
        worker?.cancel()
        worker = null
    }

    private suspend fun resolvePending(): Boolean {
        if (!PrefsHelper.isInitialized) PrefsHelper.init(applicationContext)
        if (!NetworkModule.restoreFromPrefs()) return false
        val owner = NetworkModule.session().owner
        val now = System.currentTimeMillis()
        val pending = PrefsHelper.getPendingSettlements().filter { it.canRetryInBackground(owner, now) }
        var resultExpiresAt = 0L
        val all = PrefsHelper.getPendingSettlements()
        val result = SettlementEngine.reconcilePending(all.filter { it.authOwner == owner }, null, pending.toSet())
        for ((item, amount) in result.confirmed) {
            if (NetworkModule.session().owner != owner) return false
            if (PrefsHelper.completePendingSettlement(item, amount, result.claims.getValue(item), owner, all)) {
                val result = Notifier.showSettlement(this, item, amount,
                    showIsland = PrefsHelper.getActiveOrders().isEmpty())
                if (result != null && IslandNotifier.usesOriginIsland()) {
                    resultExpiresAt = SystemClock.elapsedRealtime() + result.timeoutAfter
                }
                LinYuWidget.refreshAll(this)
            }
        }
        // Keep the job alive until the dismissal can reach the system.
        delay((resultExpiresAt - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
        val completedAt = System.currentTimeMillis()
        return PrefsHelper.getPendingSettlements().any { it.canRetryInBackground(owner, completedAt) }
    }

    companion object {
        private const val JOB_ID = 2014
        private val retryPosted = java.util.concurrent.atomic.AtomicBoolean()
        fun schedule(context: Context) = scheduleOnce(context.applicationContext, true)
        private fun scheduleOnce(context: Context, allowRetry: Boolean) {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            if (scheduler.getPendingJob(JOB_ID) != null) return
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, SettlementRetryService::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setMinimumLatency(4_000L)
                .setBackoffCriteria(10_000L, JobInfo.BACKOFF_POLICY_LINEAR)
                .build()
            val accepted = runCatching { scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS }
                .onFailure { AppLogger.e("无法安排后台账单补查", it) }.getOrDefault(false)
            if (accepted) return
            AppLogger.w("系统未接受后台账单补查，保留待处理记录")
            if (allowRetry && retryPosted.compareAndSet(false, true)) {
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    retryPosted.set(false)
                    if (PrefsHelper.isInitialized && PrefsHelper.isLoggedIn &&
                        PrefsHelper.getPendingSettlements().any {
                            it.canRetryInBackground(NetworkModule.session().owner, System.currentTimeMillis())
                        }) scheduleOnce(context, false)
                }, 10_000L)
            }
        }
    }
}
