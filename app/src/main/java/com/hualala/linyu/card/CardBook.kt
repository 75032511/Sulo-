package com.hualala.linyu.card

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.*
import java.time.LocalDate
import kotlinx.coroutines.*

internal class CardBook(private val ctx: Context, private val prefs: () -> SharedPreferences) {
    private var owner = ""
    private var cached = false
    var chartLine by mutableStateOf(false)
        private set
    var alerts by mutableStateOf(true)
        private set
    var limit by mutableLongStateOf(1000L)
        private set
    var window by mutableStateOf(period(PeriodTab.MONTH, LocalDate.now(zone), LocalDate.now(zone)))
    var history by mutableStateOf(History())
        private set
    var warning by mutableStateOf("")
    var syncing by mutableStateOf(false)
    var message by mutableStateOf("")
    private var latched = false
    private fun key(name: String) = "v24.$owner.$name"
    private fun save(action: SharedPreferences.Editor.() -> Unit) {
        if (owner.isEmpty()) return
        runCatching { prefs().edit().apply(action).apply() }
            .onFailure { message = "安全存储不可用，设置仅在本次使用中生效" }
    }
    fun restore() {
        runCatching { prefs().getString("book.owner",null) }.getOrNull()?.let { bind(it) }
    }
    private fun bind(id: String) {
        if (owner==id) return
        if (owner.isNotEmpty()) clear()
        owner = id
        cached = false
        history = History()
        message = ""
        warning = ""
        chartLine = false
        alerts = true
        latched = false
        limit = 1000
        runCatching {
            val p = prefs()
            chartLine = p.getBoolean(key("line"),false)
            alerts = p.getBoolean(key("alerts"),true)
            latched = p.getBoolean(key("latched"),false)
            limit = p.getLong(key("limit"),1000L)
        }
    }
    fun selectLine(on: Boolean) {
        chartLine = on
        save { putBoolean(key("line"),on) }
    }
    fun configure(on: Boolean, cents: Long) {
        require(cents > 0)
        alerts = on
        limit = cents
        save { putBoolean(key("alerts"),on).putLong(key("limit"),cents) }
        if (!on) CardIsland.cancelLow(ctx)
    }
    fun isLow(balance: Long?) = alerts && balance != null && balance < limit
    fun observe(card: CampusCard, withReceipt: Boolean = false): Boolean {
        val id = ownerKey(card.account)
        if (owner != id) {
            bind(id)
            save { putString("book.owner",id) }
        }
        save { putString(key("balance"),card.balance?.let{money(it)}) }
        val state = lowState(alerts,limit,latched,card.balance)
        if (state.latched != latched) {
            latched = state.latched
            save { putBoolean(key("latched"),latched) }
            if (!latched) CardIsland.cancelLow(ctx)
        }
        if (state.notifyOnce && !withReceipt) CardIsland.low(ctx)
        return state.notifyOnce
    }
    fun clear() {
        history = History()
        cached = true
        message = if (runCatching {
            if (owner.isNotEmpty()) prefs().edit().remove(key("history")).apply()
        }.isSuccess) "账单缓存已清除" else "未能清除账单缓存，请重试"
    }
    fun forget() {
        clear()
        CardIsland.cancelLow(ctx)
        owner = ""
        val today = LocalDate.now(zone)
        window = period(PeriodTab.MONTH,today,today)
        message = ""
        warning = ""
        cached = false
    }
    suspend fun readCache() {
        if (cached || owner.isEmpty()) return
        val k = key("history")
        history = withContext(Dispatchers.IO) {
            runCatching { HistoryCodec.decode(prefs().getString(k,null)) }.getOrDefault(History())
        }
        cached = true
    }
    suspend fun update(client: CampusApi, account: String) {
        val today = LocalDate.now(zone)
        val target = Span(window.previous(today).start,window.range.end)
        val prior = history
        val result = withContext(Dispatchers.IO) {
            syncHistory(prior,target,System.currentTimeMillis(),false,progress={ part ->
                if (part.rows.size > prior.rows.size) withContext(Dispatchers.Main) { history = part }
            }, fetch={ client.history(account,it) })
        }
        history = result
        val json = withContext(Dispatchers.Default) { HistoryCodec.encode(result) }
        save { putString(key("history"),json) }
    }
}
