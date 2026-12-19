package com.hualala.linyu.card

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLDecoder
import java.time.*
import java.util.concurrent.TimeUnit

internal const val HOST = "yktxcx.kust.edu.cn"
internal const val ROOT = "https://$HOST"
internal const val LOGIN = "$ROOT/berserker-auth/cas/redirect/lyCas?targetUrl=https%3A%2F%2Fyktxcx.kust.edu.cn%2Fplat-pc%2F%3Fname%3DloginTransit"
internal val zone: ZoneId = ZoneId.of("Asia/Shanghai")
internal fun money(cents: Long) = "¥" + java.math.BigDecimal.valueOf(cents,2).toPlainString()
internal fun loginHost(url: String): Boolean = runCatching {
    val uri = URI(url)
    uri.scheme == "https" && uri.port in listOf(-1,443) && uri.userInfo == null &&
        (uri.host == HOST || uri.host == "cas.kmust.edu.cn")
}.getOrDefault(false)

// Consume only the university's own login callback. No JS bridge, cookies or pasted credentials.
internal fun callback(url: String): String? = runCatching {
    val u = URI(url)
    if (!loginHost(url) || u.host != HOST || u.path.trimEnd('/') != "/plat-pc") return null
    val pair = listOfNotNull(u.rawQuery, u.rawFragment?.substringAfter('?'))
        .flatMap { it.split('&') }.singleOrNull { it.startsWith("synjones-auth=") } ?: return null
    URLDecoder.decode(pair.substringAfter('='), "UTF-8").takeIf {
        it.length in 8..8192 && it.all { c -> c.code in 33..126 }
    }
}.getOrNull()

internal class Expired : IOException()
internal class CardProblem(val hint: String) : IOException()
private fun JsonObject.s(key: String) = get(key)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
private fun JsonObject.flag(key: String) = s(key).lowercase() in setOf("true","1","yes")
private fun JsonObject.required(key: String) = s(key).takeIf { it.isNotBlank() }
    ?: throw CardProblem("校园卡信息不完整，请重新获取")
internal class CampusCard(val account: String, val balance: Long?, val state: String, val expiry: String,
                          val name: String = "未提供", val student: String = "未提供")
internal class Online(val value: String, val until: Long) {
    fun left(now: Long) = ((until - now).coerceAtLeast(0) + 999) / 1000
}
internal data class Record(val time: String, val detail: String, val type: String, val cents: Long, val expense: Boolean) {
    val instant: Long? get() = runCatching {
        LocalDateTime.parse(time.take(19).replace(' ','T')).atZone(zone).toInstant().toEpochMilli()
    }.getOrNull()
}
private const val CLOCK_SKEW_MS = 15_000L

internal fun confirmed(old: List<Record>, fresh: List<Record>, start: Long, now: Long): Record? {
    if (fresh.isEmpty()) return null
    val window = (start - CLOCK_SKEW_MS)..(now + CLOCK_SKEW_MS)
    val head = old.firstOrNull()
    val added = if (head == null) fresh else fresh.takeWhile { it != head }
    return added.firstOrNull {
        it !in old && it.expense && it.cents > 0 && (it.instant ?: return@firstOrNull false) in window
    }
}

internal object Decode {
    fun data(status: Int, body: String): JsonElement {
        if (status == 401 || status == 403) throw Expired()
        if (status == 429) throw CardProblem("请求频繁，请稍后再试")
        if (status !in 200..299) throw CardProblem("校园卡服务暂不可用（HTTP $status）")
        val root = JsonParser().parse(body).asJsonObject
        when (root.s("code")) {
            "401","403" -> throw Expired()
            "0","200","" -> Unit
            else -> throw CardProblem("校园卡服务暂未返回数据")
        }
        return root.get("data")?.takeUnless { it.isJsonNull } ?: throw CardProblem("暂无可用数据")
    }
    fun card(data: JsonElement): CampusCard {
        val c = data.asJsonObject.getAsJsonArray("card")?.firstOrNull()?.asJsonObject
            ?: throw CardProblem("该账号未查到校园卡")
        val state = when {
            c.flag("lostflag") -> "已挂失"
            c.flag("freezeflag") -> "已冻结"
            // barflag is not a definitive answer for the online QR channel.
            // Let the issuer decide via its pay information and issuance responses.
            else -> "正常"
        }
        return CampusCard(c.required("account"), c.s("elec_accamt").toLongOrNull()
            ?: c.s("db_balance").toLongOrNull(), state, c.s("expdate"),
            hiddenName(c.s("name").ifBlank { c.s("custname") }),
            hiddenNumber(c.s("sno").ifBlank { c.s("studentno") }))
    }
    fun code(data: JsonElement, requested: Long): Online {
        val d = data.asJsonObject
        if (d.s("retcode") != "0") throw CardProblem("学校暂未签发付款码")
        val value = d.getAsJsonArray("barcode")?.firstOrNull()?.takeIf { it.isJsonPrimitive }?.asString
            ?.takeIf { it.length in 8..256 && it.all { c -> c.code in 33..126 } }
            ?: throw CardProblem("返回的付款码不可用")
        val seconds = d.s("expires").ifBlank { "48" }.toLongOrNull()?.takeIf { it in 1..300 }
            ?: throw CardProblem("付款码有效期异常")
        return Online(value, requested + seconds * 1000)
    }
    fun records(data: JsonElement) = data.asJsonObject.getAsJsonArray("records").map {
        val r = it.asJsonObject
        val type = r.s("typeId")
        val expense = type in setOf("1","4") || (type !in setOf("2","3","5") &&
            r.s("turnoverType") in setOf("消费","二维码支付"))
        Record(r.s("jndatetimeStr"), r.s("resume").ifBlank { r.s("payName").ifBlank { "校园卡交易" } },
            type, kotlin.math.abs(r.required("tranamt").toBigDecimal().longValueExact()), expense)
    }
    fun total(data: JsonElement) = data.asJsonObject.entrySet().sumOf { it.value.asBigDecimal.longValueExact() }
}

internal class CampusApi(private val auth: String) {
    companion object {
        private val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .callTimeout(12, TimeUnit.SECONDS).connectTimeout(6, TimeUnit.SECONDS)
            .connectionPool(okhttp3.ConnectionPool(4, 12, TimeUnit.SECONDS))
            .retryOnConnectionFailure(true).build()
        private val issuer = client.newBuilder().retryOnConnectionFailure(false).build()
        private const val TSM = "/berserker-app/ykt/tsm/"
    }
    private fun get(path: String, vararg query: Pair<String,String>): JsonElement {
        val url = ROOT.toHttpUrl().newBuilder().encodedPath(path).apply {
            query.forEach { addQueryParameter(it.first,it.second) }
        }.build()
        val req = Request.Builder().url(url).get().header("Accept","application/json")
            .header("Referer","$ROOT/campus-card-pc/campusCard")
            .header("synjones-auth","bearer $auth")
            .header("Cache-Control","no-cache, no-store")
            .header("Pragma","no-cache").build()
        val issue = path.endsWith("/batchGetBarCodeGet")
        val step = when {
            issue -> "获取付款码"
            path.endsWith("/codebarPayinfo") -> "查询支付方式"
            path.endsWith("/getCampusCards") -> "查询校园卡"
            else -> "查询账单"
        }
        try {
            (if (issue) issuer else client).newCall(req).execute().use {
                if (it.isRedirect) throw Expired()
                return Decode.data(it.code, it.body?.string().orEmpty())
            }
        } catch (e: Expired) { throw e }
          catch (e: CardProblem) { throw CardProblem("$step · " + e.hint) }
          catch (e: SocketTimeoutException) { throw CardProblem("${step}超时，请稍后重试") }
          catch (e: IOException) { throw CardProblem("${step}时网络中断，请重试") }
    }
    private class PayMethod(val account: String, val route: String, val key: String, val until: Long)
    private var method: PayMethod? = null
    fun card() = Decode.card(get(TSM+"getCampusCards","synAccessSource" to "pc","_t" to System.currentTimeMillis().toString()))
    private fun payment(card: CampusCard, now: Long): PayMethod {
        method?.takeIf { it.account == card.account && now < it.until }?.let { return it }
        val pay = get(TSM+"codebarPayinfo","account" to card.account,"synAccessSource" to "pc")
            .asJsonArray.firstOrNull()?.asJsonObject ?: throw CardProblem("暂无可用支付方式")
        return PayMethod(card.account,pay.required("paytype"),pay.required("payacc"),now+120000).also {
            method = it
        }
    }
    fun code(card: CampusCard, clock: () -> Long): Online {
        if (card.state != "正常") throw CardProblem(card.state)
        val args = arrayOf("account" to card.account, "synAccessSource" to "pc")
        val pay = payment(card,clock())
        val start = clock()
        return try {
            Decode.code(get(TSM+"batchGetBarCodeGet", *args,
                "paytype" to pay.route, "payacc" to pay.key), start)
        } catch (failure: Exception) {
            method = null
            throw failure
        }
    }
    fun bill(account: String, page: Int = 1, filter: String = ""): List<Record> {
        val args = mutableListOf(
            "size" to "20",
            "current" to page.toString(),
            "account" to account,
            "_t" to System.currentTimeMillis().toString()
        )
        if (filter.isNotEmpty()) args.add("type" to filter)
        return Decode.records(get("/berserker-search/search/personal/turnover", *args.toTypedArray()))
    }
    fun history(account: String, page: Int): Part {
        val data = get("/berserker-search/search/personal/turnover", "size" to PAGE_SIZE.toString(),
            "current" to page.toString(),"account" to account).asJsonObject
        if (data.s("current").toIntOrNull()?.let { it != page } == true)
            throw CardProblem("学校未返回指定页，请稍后重试")
        return Part(Decode.records(data),data.s("total").toIntOrNull()?.takeIf { it >= 0 })
    }
}
