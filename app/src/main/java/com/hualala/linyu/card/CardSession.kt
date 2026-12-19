package com.hualala.linyu.card

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.*

internal fun matrix(text: String) = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 540, 540)
private fun qr(text: String): Bitmap {
    val m = matrix(text)
    val pixels = IntArray(m.width * m.height) {
        if (m[it % m.width, it / m.width]) 0xff000000.toInt() else -1
    }
    return Bitmap.createBitmap(pixels, m.width, m.height, Bitmap.Config.ARGB_8888)
}

internal fun detectDebitCents(receipt: Record?, previousBalance: Long?, currentBalance: Long?): Long? {
    if (receipt != null && receipt.cents > 0) return receipt.cents
    if (previousBalance != null && currentBalance != null && currentBalance < previousBalance) {
        return previousBalance - currentBalance
    }
    return null
}

/**
 * Resolve post-debit balance immediately when turnover confirms a QR payment before the
 * university card endpoint's balance cache catches up.
 */
internal fun effectivePostDebitBalance(
    baselineBalance: Long?,
    serverBalance: Long?,
    debitCents: Long,
    receipt: Record?
): Long? {
    if (serverBalance != null && baselineBalance != null && serverBalance < baselineBalance) {
        return serverBalance
    }
    if (receipt != null && baselineBalance != null && debitCents > 0L) {
        return (baselineBalance - debitCents).coerceAtLeast(0L)
    }
    return serverBalance
}

internal data class RecentDebitSnapshot(
    val account: String,
    val staleBaseline: Long,
    val expectedBalance: Long,
    val confirmedAtElapsedMs: Long
)

internal object RecentDebitGuard {
    private const val WINDOW_MS = 60_000L
    @Volatile private var pending: RecentDebitSnapshot? = null

    fun record(account: String, staleBaseline: Long, expectedBalance: Long, nowElapsedMs: Long) {
        pending = RecentDebitSnapshot(account, staleBaseline, expectedBalance, nowElapsedMs)
    }

    fun clear() { pending = null }

    fun reconcile(account: String, serverBalance: Long?, nowElapsedMs: Long): Long? {
        val snap = pending ?: return serverBalance
        if (snap.account != account || nowElapsedMs < snap.confirmedAtElapsedMs ||
            nowElapsedMs - snap.confirmedAtElapsedMs > WINDOW_MS
        ) {
            if (nowElapsedMs - snap.confirmedAtElapsedMs > WINDOW_MS) pending = null
            return serverBalance
        }
        return when {
            serverBalance == null || serverBalance == snap.staleBaseline -> snap.expectedBalance
            else -> {
                pending = null
                serverBalance
            }
        }
    }
}

internal object CardBalanceBus {
    var version by mutableIntStateOf(0)
        private set
    fun notifyUpdated() { version++ }
}

internal fun pollIntervalMs(elapsedSinceShownMs: Long, active: Boolean): Long = when {
    elapsedSinceShownMs < 25_000L -> if (active) 800L else 1000L
    else -> if (active) 2000L else 2500L
}

internal enum class Page { CODE, LOGIN, BILL, DEMO, MINE }

/** Process-scoped monitor so leaving CampusScreen or locking the phone right after scanning still detects payment and posts the island. */
private object CardPaymentMonitor {
    private const val GRACE_MS = 15_000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    @Volatile private var activeSession: CardSession? = null

    fun cancel(ctx: Context? = null) {
        job?.cancel()
        job = null
        activeSession = null
        if (ctx != null) CardIsland.cancel(ctx)
    }

    fun detach(session: CardSession) {
        if (activeSession === session) activeSession = null
    }

    fun start(
        session: CardSession,
        app: Context,
        client: CampusApi,
        prefsProvider: () -> SharedPreferences,
        initialCard: CampusCard,
        initialBefore: Deferred<Result<List<Record>>>,
        shownMs: Long,
        deadlineElapsed: Long,
        pendingCheck: Checkpoint?
    ) {
        job?.cancel()
        activeSession = session
        job = scope.launch {
            var prior: List<Record>? = initialBefore.await().getOrNull()
            var baselineBalance = initialCard.balance
            var lastKnownBalance = initialCard.balance
            var pending = pendingCheck

            if (prior != null) {
                activeSession?.onPriorLoaded(prior)
                val incoming = pending?.let { credit(it, initialCard, prior!!, System.currentTimeMillis()) }
                if (incoming != null) {
                    pending = null
                    val creditNote = "充值到账 " + money(incoming.cents) + " · 余额 " + money(initialCard.balance!!)
                    activeSession?.onCreditDetected(creditNote)
                    CardIsland.show(app, result = creditNote, creditAmount = incoming.cents)
                    delay(7000)
                    if (SystemClock.elapsedRealtime() < deadlineElapsed) CardIsland.show(app, deadlineElapsed)
                }
            }

            val hardStop = deadlineElapsed + GRACE_MS
            var firstPoll = true
            while (isActive && SystemClock.elapsedRealtime() < hardStop) {
                val elapsed = (System.currentTimeMillis() - shownMs).coerceAtLeast(0L)
                val uiActive = activeSession?.isUiActive() == true
                delay(if (firstPoll) 400L else pollIntervalMs(elapsed, uiActive))
                firstPoll = false
                try {
                    val (updatedCard, freshBill) = withContext(Dispatchers.IO) {
                        val cardJob = async { runCatching { client.card() } }
                        val billJob = async { runCatching { client.bill(initialCard.account) } }
                        cardJob.await() to billJob.await()
                    }

                    val expired = updatedCard.exceptionOrNull() is Expired || freshBill.exceptionOrNull() is Expired
                    if (expired) {
                        activeSession?.logout(true)
                        CardIsland.cancel(app)
                        break
                    }

                    val updated = updatedCard.getOrNull()?.takeIf { it.account == initialCard.account }
                    val fresh = freshBill.getOrNull()

                    if (updated != null && updated.balance != null && updated.balance != lastKnownBalance) {
                        lastKnownBalance = updated.balance
                        persistBalance(prefsProvider, updated)
                        activeSession?.onBalanceUpdated(updated)
                    }

                    if (prior == null && fresh != null) {
                        prior = fresh
                        activeSession?.onPriorLoaded(fresh)
                    } else if (fresh != null) {
                        activeSession?.onPriorLoaded(fresh)
                    }

                    val receipt = if (prior != null && fresh != null) {
                        confirmed(prior!!, fresh, shownMs, System.currentTimeMillis())
                    } else null

                    val debitCents = detectDebitCents(receipt, baselineBalance, updated?.balance)
                    if (debitCents != null) {
                        val effectiveBal = effectivePostDebitBalance(
                            baselineBalance = baselineBalance,
                            serverBalance = updated?.balance,
                            debitCents = debitCents,
                            receipt = receipt
                        )
                        val serverLagged = baselineBalance != null && effectiveBal != null &&
                            (updated?.balance == null || updated.balance == baselineBalance) &&
                            effectiveBal < baselineBalance
                        if (serverLagged) {
                            RecentDebitGuard.record(
                                account = initialCard.account,
                                staleBaseline = baselineBalance!!,
                                expectedBalance = effectiveBal!!,
                                nowElapsedMs = SystemClock.elapsedRealtime()
                            )
                        }
                        val baseCard = updated ?: initialCard
                        val finalCard = CampusCard(
                            account = baseCard.account,
                            balance = effectiveBal ?: baseCard.balance,
                            state = baseCard.state,
                            expiry = baseCard.expiry,
                            name = baseCard.name,
                            student = baseCard.student
                        )
                        var noteText = "校园卡消费 " + money(debitCents)
                        persistBalance(prefsProvider, finalCard)
                        finalCard.balance?.let { noteText += " · 余额 " + money(it) }
                        val low = activeSession?.onPaymentConfirmed(finalCard, noteText) == true
                        if (low) noteText += " · 余额较低"
                        // Replace the countdown island in-place without calling cancel() first.
                        CardIsland.show(app, result = noteText)

                        // If university card balance endpoint lagged behind turnover, reconcile quietly in background.
                        if (serverLagged) {
                            for (waitMs in listOf(3_000L, 6_000L, 12_000L)) {
                                delay(waitMs)
                                val synced = withContext(Dispatchers.IO) { runCatching { client.card() }.getOrNull() }
                                    ?.takeIf { it.account == initialCard.account }
                                if (synced?.balance != null && synced.balance != baselineBalance) {
                                    RecentDebitGuard.clear()
                                    persistBalance(prefsProvider, synced)
                                    activeSession?.onBalanceUpdated(synced)
                                    break
                                }
                            }
                        }
                        return@launch
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Transient network error; continue polling within the code window + grace period.
                }
            }
            if (activeSession == null || activeSession?.isUiActive() != true) {
                CardIsland.cancel(app)
            }
        }
    }

    private fun persistBalance(prefsProvider: () -> SharedPreferences, card: CampusCard) {
        val bal = card.balance ?: return
        runCatching {
            val id = ownerKey(card.account)
            prefsProvider().edit()
                .putString("book.owner", id)
                .putString("v24.$id.balance", money(bal))
                .apply()
        }
        CardBalanceBus.notifyUpdated()
    }
}

internal class CardSession(private val ctx: Context, private val scope: CoroutineScope, private var initialRoute: Int = 0, private val overviewOnly: Boolean = false) {
    companion object {
        @Volatile private var lastLiveBalanceAt = 0L
    }

    private val encrypted by lazy {
        val key = MasterKey.Builder(ctx, "suli.campus.master")
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(ctx, "suli_campus_v1", key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
    }
    private var api: CampusApi? = null
    private var job: Job? = null
    val book = CardBook(ctx) { encrypted }
    private var active = false
    private var deadline = 0L
    private var resultUntil = 0L
    private var initial = true
    private var lastRows: List<Record>? = null
    private var pending: Checkpoint? = null
    private var refreshOnReturn = false
    var rechargeHint by mutableStateOf(false)
        private set
    var page by mutableStateOf(Page.CODE)
    var card by mutableStateOf<CampusCard?>(null)
    var bitmap by mutableStateOf<Bitmap?>(null)
    var seconds by mutableLongStateOf(0L)
    var loading by mutableStateOf(true)
    var refreshingBalance by mutableStateOf(false)
    var error by mutableStateOf("")
    var note by mutableStateOf("")
    var demo by mutableStateOf("")
    var logged by mutableStateOf(false)

    internal fun isUiActive() = active && page == Page.CODE

    internal fun onPriorLoaded(rows: List<Record>) {
        lastRows = rows
    }

    internal fun onCreditDetected(text: String) {
        pending = null
        note = text
    }

    internal fun onBalanceUpdated(updated: CampusCard) {
        card = updated
        book.observe(updated)
        CardBalanceBus.notifyUpdated()
    }

    internal fun onPaymentConfirmed(updated: CampusCard?, text: String): Boolean {
        job?.cancel()
        bitmap = null
        deadline = 0L
        resultUntil = SystemClock.elapsedRealtime() + 7000
        note = text
        return if (updated != null) {
            card = updated
            val low = book.observe(updated, withReceipt = true)
            CardBalanceBus.notifyUpdated()
            low
        } else {
            false
        }
    }

    fun refreshBalanceNow() {
        val client = api ?: return
        if (refreshingBalance) return
        refreshingBalance = true
        scope.launch {
            try {
                val raw = withContext(Dispatchers.IO) { client.card() }
                val reconciled = RecentDebitGuard.reconcile(raw.account, raw.balance, SystemClock.elapsedRealtime())
                val updated = CampusCard(raw.account, reconciled, raw.state, raw.expiry, raw.name, raw.student)
                card = updated
                book.observe(updated)
                CardBalanceBus.notifyUpdated()
            } catch (e: Expired) {
                logout(true)
            } catch (_: Exception) {
                // Keep existing balance when transient error occurs.
            } finally {
                refreshingBalance = false
            }
        }
    }

    fun summary(): String {
        val id = encrypted.getString("book.owner", null) ?: return "登录校园卡查看余额和消费"
        val bal = encrypted.getString("v24.$id.balance", null) ?: "—"
        val history = HistoryCodec.decode(encrypted.getString("v24.$id.history", null))
        val today = java.time.LocalDate.now(zone)
        val expense = if (history.covers(Span(today, today))) money(history.rows.filter { it.expense && it.date == today }.sumOf { it.cents }) else "点此更新账单"
        return "上次余额  " + bal + "     今日消费  " + expense
    }

    /** Fetch live card balance on IO with a short cooldown unless forced. */
    suspend fun refreshSummaryLive(force: Boolean = false): String {
        val now = SystemClock.elapsedRealtime()
        if (force || now - lastLiveBalanceAt >= 1500L) {
            val token = runCatching { encrypted.getString("session", null) }.getOrNull()
            if (!token.isNullOrBlank()) {
                lastLiveBalanceAt = now
                val fetched = runCatching { CampusApi(token).card() }.getOrNull()
                if (fetched != null) {
                    val reconciled = RecentDebitGuard.reconcile(fetched.account, fetched.balance, SystemClock.elapsedRealtime())
                    if (reconciled != null) {
                        val id = ownerKey(fetched.account)
                        runCatching {
                            encrypted.edit()
                                .putString("book.owner", id)
                                .putString("v24.$id.balance", money(reconciled))
                                .apply()
                        }
                        withContext(Dispatchers.Main.immediate) { CardBalanceBus.notifyUpdated() }
                    }
                }
            }
        }
        return summary()
    }

    private fun startPage() {
        val route = initialRoute
        initialRoute = 0
        when (route) { 1 -> bill(); 2 -> mine(); else -> refresh() }
    }

    private fun stop(cancelMonitor: Boolean = true) {
        lastRows = null
        job?.cancel()
        if (cancelMonitor) CardPaymentMonitor.cancel(ctx) else CardPaymentMonitor.detach(this)
        book.syncing = false
        bitmap = null
        deadline = 0
        resultUntil = 0
        loading = false
        error = ""
        note = ""
    }

    fun dispose() {
        active = false
        // Keep CardPaymentMonitor alive when the user navigates away right after scanning.
        stop(cancelMonitor = false)
    }

    fun resume() {
        active = true
        if (initial) {
            initial = false
            job = scope.launch {
                val saved = withContext(Dispatchers.IO) {
                    runCatching {
                        // Discard obsolete browser handoff state from earlier 2.3 builds.
                        if (encrypted.contains("recharge_check")) encrypted.edit().remove("recharge_check").apply()
                        encrypted.getString("session", null)
                    }.getOrNull()
                }
                loading = false
                if (saved != null) {
                    book.restore()
                    api = CampusApi(saved)
                    logged = true
                    if (active) startPage()
                } else if (initialRoute != 0 && active && !overviewOnly) login()
            }
        } else if (overviewOnly) {
            if (logged && page == Page.CODE) startPage()
        } else if (refreshOnReturn && page == Page.CODE && logged) {
            refreshOnReturn = false
            rechargeHint = false
            refresh(force = true)
        } else if (page == Page.CODE && logged && !loading && error.isEmpty()) {
            val now = SystemClock.elapsedRealtime()
            if (resultUntil <= now && deadline <= now) {
                refresh()
            } else {
                // Code is still valid after returning from background; silently refresh balance right away.
                val client = api
                if (client != null) {
                    scope.launch {
                        val raw = withContext(Dispatchers.IO) { runCatching { client.card() }.getOrNull() }
                        if (raw != null && active && page == Page.CODE) {
                            val bal = RecentDebitGuard.reconcile(raw.account, raw.balance, SystemClock.elapsedRealtime())
                            val updated = CampusCard(raw.account, bal, raw.state, raw.expiry, raw.name, raw.student)
                            card = updated
                            book.observe(updated)
                            CardBalanceBus.notifyUpdated()
                        }
                    }
                }
            }
        }
    }

    fun pause() { active = false }

    fun recharge() {
        val current = card ?: return
        if (!logged || page != Page.CODE || current.state != "正常") return
        rechargeHint = true
        refreshOnReturn = true
        pending = lastRows?.let { rows ->
            current.balance?.let { Checkpoint.create(current, rows, System.currentTimeMillis()) }
        }
    }

    fun dismissRecharge() { rechargeHint = false }

    fun home() {
        if (page == Page.CODE) return
        stop(cancelMonitor = true)
        page = Page.CODE
        if (logged) refresh()
    }

    fun login() {
        stop(cancelMonitor = true)
        page = Page.LOGIN
    }

    fun accept(value: String) {
        if (page != Page.LOGIN) return
        page = Page.CODE
        loading = true
        job = scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching { encrypted.edit().putString("session", value).commit() }.getOrDefault(false)
            }
            api = CampusApi(value)
            logged = true
            loading = false
            startPage()
            if (!saved) note = "安全存储不可用，本次登录仅在当前页面有效"
        }
    }

    fun logout(expired: Boolean = false) {
        stop(cancelMonitor = true)
        refreshOnReturn = false
        rechargeHint = false
        pending = null
        page = Page.CODE
        api = null
        logged = false
        book.forget()
        card = null
        // apply() updates the current process immediately even when the screen closes.
        val cleared = runCatching { encrypted.edit().remove("session").remove("book.owner").apply() }.isSuccess
        error = when {
            !cleared -> "本机登录记录清除失败，请检查密钥存储"
            expired -> "校园卡登录已过期，请重新认证"
            else -> ""
        }
    }

    private fun failed(e: Exception) {
        when (e) {
            is CancellationException -> throw e
            is Expired -> logout(true)
            is CardProblem -> error = e.hint
            is java.io.IOException -> error = "连接校园卡服务失败，请检查网络后重试"
            else -> error = "暂时无法读取校园卡数据，请稍后重试"
        }
        loading = false
    }

    fun refresh(force: Boolean = false) {
        val client = api ?: return
        if ((loading && !force) || page != Page.CODE) return
        stop(cancelMonitor = true)
        loading = true
        job = scope.launch {
            try {
                val currentRaw = withContext(Dispatchers.IO) { client.card() }
                val reconciledBal = RecentDebitGuard.reconcile(currentRaw.account, currentRaw.balance, SystemClock.elapsedRealtime())
                val current = CampusCard(currentRaw.account, reconciledBal, currentRaw.state, currentRaw.expiry, currentRaw.name, currentRaw.student)
                card = current
                book.observe(current)
                CardBalanceBus.notifyUpdated()
                pending = pending?.takeIf { it.current(current.account, System.currentTimeMillis()) }
                if (current.state != "正常") {
                    loading = false
                    return@launch
                }
                val before = async(Dispatchers.IO) { runCatching { client.bill(current.account) } }
                val (code, image) = withContext(Dispatchers.IO) {
                    val data = client.code(current, SystemClock::elapsedRealtime)
                    data to qr(data.value)
                }
                if (code.left(SystemClock.elapsedRealtime()) == 0L) throw CardProblem("付款码已过期，请刷新")
                val shown = System.currentTimeMillis()
                deadline = code.until
                seconds = code.left(SystemClock.elapsedRealtime())
                bitmap = image
                loading = false
                if (!CardIsland.show(ctx, deadline)) note = "通知未开启，仍可在此页面使用付款码"
                CardPaymentMonitor.start(
                    session = this@CardSession,
                    app = ctx.applicationContext,
                    client = client,
                    prefsProvider = { encrypted },
                    initialCard = current,
                    initialBefore = before,
                    shownMs = shown,
                    deadlineElapsed = deadline,
                    pendingCheck = pending
                )
                while (isActive) {
                    val t = SystemClock.elapsedRealtime()
                    seconds = code.left(t)
                    if (seconds == 0L) break
                    delay((code.until - t).coerceIn(1L, 500L))
                }
                bitmap = null
                if (active) refresh()
            } catch (e: Exception) {
                failed(e)
            }
        }
    }

    fun mine() {
        if (page == Page.MINE) return
        stop(cancelMonitor = false)
        book.message = ""
        page = Page.MINE
    }

    fun bill(window: Window = book.window) {
        val client = api ?: return
        stop(cancelMonitor = false)
        page = Page.BILL
        book.window = window
        book.warning = ""
        book.syncing = true
        job = scope.launch {
            try {
                book.readCache()
                val fetched = withContext(Dispatchers.IO) { runCatching { client.card() } }
                if (fetched.exceptionOrNull() is Expired) throw Expired()
                val current = fetched.getOrNull() ?: card ?: throw (fetched.exceptionOrNull() ?: java.io.IOException("no card"))
                card = current
                book.observe(current)
                CardBalanceBus.notifyUpdated()
                book.update(client, current.account)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Expired) {
                logout(true)
            } catch (e: Exception) {
                book.warning = (e as? CardProblem)?.hint ?: "暂时无法连接学校"
            } finally {
                if (isActive) book.syncing = false
            }
        }
    }

    fun simulate(resultOnly: Boolean = false) {
        stop(cancelMonitor = true)
        page = Page.DEMO
        demo = "模拟付款码倒计时"
        seconds = 0
        job = scope.launch(Dispatchers.Main.immediate) {
            if (!resultOnly) {
                val end = SystemClock.elapsedRealtime() + 5000
                if (!CardIsland.show(ctx, end, simulation = true)) error = "通知未开启，请检查系统通知权限"
                while (isActive) {
                    seconds = ((end - SystemClock.elapsedRealtime()).coerceAtLeast(0) + 999) / 1000
                    if (seconds == 0L) break
                    delay(200)
                }
                if (SystemClock.elapsedRealtime() - end > 7000L) {
                    demo = "后台倒计时结束，可单独测试消费结果"
                    return@launch
                }
            }
            demo = "模拟消费 ¥12.00 · 余额 ¥86.50"
            if (!CardIsland.show(ctx, result = demo, simulation = true)) error = "通知未开启，请检查系统通知权限"
            delay(7000)
            CardIsland.cancel(ctx)
            demo = "模拟结束，未产生交易"
        }
    }
}
