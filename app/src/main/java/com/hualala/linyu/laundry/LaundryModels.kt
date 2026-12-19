package com.hualala.linyu.laundry

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.UUID

enum class LaundryDeviceType(val label: String) {
    WASHER("洗衣机"),
    DRYER("烘干机"),
    COMBO("洗烘一体")
}

enum class LaundrySource(val label: String) {
    MANUAL("快捷计时"),
    NOTIFICATION("通知同步")
}

data class LaundryPreset(
    val name: String,
    val minutes: Int,
    val type: LaundryDeviceType
)

val DefaultLaundryPresets: List<LaundryPreset> = listOf(
    LaundryPreset("快洗", 20, LaundryDeviceType.WASHER),
    LaundryPreset("标准洗", 35, LaundryDeviceType.WASHER),
    LaundryPreset("大物洗", 45, LaundryDeviceType.WASHER),
    LaundryPreset("单脱水", 8, LaundryDeviceType.WASHER),
    LaundryPreset("烘干 30分", 30, LaundryDeviceType.DRYER),
    LaundryPreset("烘干 60分", 60, LaundryDeviceType.DRYER)
)

data class LaundryDevice(
    val code: String,
    val qrUrl: String,
    val alias: String = "",
    val type: LaundryDeviceType = LaundryDeviceType.WASHER,
    val pinned: Boolean = false,
    val lastUsedAtMs: Long = 0L,
    val directPage: String? = null,
    val directScheme: String? = null
) {
    val hasDirectPage: Boolean get() = !directScheme.isNullOrBlank() || !directPage.isNullOrBlank()

    fun displayName(): String = alias.trim().ifBlank {
        val tail = if (code.length >= 4) code.takeLast(4) else code
        "${type.label} · $tail"
    }
}

data class LaundryOrder(
    val id: String = UUID.randomUUID().toString(),
    val deviceCode: String,
    val deviceName: String,
    val qrUrl: String,
    val modeName: String,
    val deviceType: LaundryDeviceType = LaundryDeviceType.WASHER,
    val durationMinutes: Int,
    val startedAtMs: Long,
    val endsAtMs: Long,
    val finishedAtMs: Long? = null,
    val amountYuan: Double? = null,
    val source: LaundrySource = LaundrySource.MANUAL,
    val preAlerted: Boolean = false,
    val doneAlerted: Boolean = false
) {
    val isActive: Boolean get() = finishedAtMs == null

    fun remainingMs(nowMs: Long): Long = (endsAtMs - nowMs).coerceAtLeast(0L)

    fun remainingMinutesCeil(nowMs: Long): Int {
        val rem = remainingMs(nowMs)
        return if (rem <= 0L) 0 else ((rem + 59_999L) / 60_000L).toInt()
    }

    fun progress(nowMs: Long): Float {
        val total = (endsAtMs - startedAtMs).coerceAtLeast(1L)
        return ((nowMs - startedAtMs).toFloat() / total.toFloat()).coerceIn(0f, 1f)
    }

    fun isDueForPreAlert(nowMs: Long, leadMinutes: Int = 3): Boolean {
        if (!isActive || preAlerted || leadMinutes <= 0) return false
        val rem = endsAtMs - nowMs
        return rem in 1L..(leadMinutes * 60_000L)
    }

    fun isDueForFinish(nowMs: Long): Boolean = isActive && !doneAlerted && nowMs >= endsAtMs
}

data class PendingLaundryLaunch(
    val deviceCode: String,
    val deviceName: String,
    val qrUrl: String,
    val deviceType: LaundryDeviceType,
    val launchedAtMs: Long
) {
    fun isFresh(nowMs: Long, ttlMs: Long = 20 * 60_000L): Boolean =
        nowMs >= launchedAtMs && (nowMs - launchedAtMs) <= ttlMs
}

data class ParsedUjingQr(
    val deviceCode: String,
    val qrUrl: String
)

object UjingQrParser {
    private val CODE_REGEX = Regex("^[A-Za-z0-9_-]{6,36}$")
    private val CODE_PARAM_KEYS = listOf("cd", "code", "deviceCode", "device_code", "qrCode", "sn")

    fun parse(raw: String?): ParsedUjingQr? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase() ?: return null
        if (host != "q.ujing.com.cn" && !host.endsWith(".ujing.com.cn") && host != "ujing.com.cn") {
            return null
        }
        val query = uri.rawQuery.orEmpty()
        val params = parseQuery(query)
        val code = CODE_PARAM_KEYS.firstNotNullOfOrNull { key ->
            params[key]?.trim()?.takeIf(CODE_REGEX::matches)
        } ?: return null
        return ParsedUjingQr(deviceCode = code, qrUrl = trimmed)
    }

    const val UJING_ALIPAY_APP_ID = "2021002174638299"
    private const val FALLBACK_ENBSV = "0.2.2612041135.3"

    fun buildUjingHomeUri(): String =
        "alipays://platformapi/startapp?appId=$UJING_ALIPAY_APP_ID"

    fun buildAlipayScanUri(qrUrl: String): String {
        val inner = URLEncoder.encode(qrUrl, "UTF-8")
        val query = URLEncoder.encode("qrCode=$inner", "UTF-8")
        return "alipays://platformapi/startapp?appId=$UJING_ALIPAY_APP_ID&page=pages/home/home&query=$query"
    }

    fun buildDirectProgramUri(directPage: String): String {
        val trimmed = directPage.trim()
        val withAppx = if ("__appxPageId=" in trimmed) trimmed
        else if ('?' in trimmed) trimmed.replaceFirst("?", "?__appxPageId=3&")
        else "$trimmed?__appxPageId=3"
        val encodedPage = URLEncoder.encode(withAppx, "UTF-8")
        return "alipays://platformapi/startapp?appId=$UJING_ALIPAY_APP_ID&page=$encodedPage&enbsv=$FALLBACK_ENBSV&chInfo=ch_share__chsub_CopyLink&fxzjshareChinfo=ch_share__chsub_CopyLink&shareBizType=H5App_XCX"
    }

    fun buildAlipayLaunchUri(device: LaundryDevice): String =
        device.directScheme?.takeIf { it.isNotBlank() }
            ?: device.directPage?.takeIf { it.isNotBlank() }?.let(::buildDirectProgramUri)
            ?: buildAlipayScanUri(device.qrUrl)

    internal fun parseQuery(rawQuery: String): Map<String, String> {
        if (rawQuery.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        rawQuery.split('&').forEach { pair ->
            if (pair.isBlank()) return@forEach
            val idx = pair.indexOf('=')
            if (idx <= 0) return@forEach
            val key = runCatching { URLDecoder.decode(pair.substring(0, idx), "UTF-8") }.getOrDefault("")
            val value = runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }.getOrDefault("")
            if (key.isNotEmpty() && key !in map) {
                map[key] = value
            }
        }
        return map
    }
}

sealed interface LaundryNoticeEvent {
    val modeHint: String?
    val deviceTypeHint: LaundryDeviceType?

    data class Started(
        val durationMinutes: Int,
        override val modeHint: String?,
        override val deviceTypeHint: LaundryDeviceType?
    ) : LaundryNoticeEvent

    data class Remaining(
        val remainingMinutes: Int,
        override val modeHint: String?,
        override val deviceTypeHint: LaundryDeviceType?
    ) : LaundryNoticeEvent

    data class Finished(
        override val modeHint: String?,
        override val deviceTypeHint: LaundryDeviceType?
    ) : LaundryNoticeEvent
}

object LaundryNoticeParser {
    const val ALIPAY_PACKAGE = "com.eg.android.AlipayGphone"
    const val UJING_PACKAGE = "com.midea.vm.washer"

    val SUPPORTED_PACKAGES: Set<String> = setOf(ALIPAY_PACKAGE, UJING_PACKAGE)

    private val CONTEXT_KEYWORDS = listOf(
        "u净", "洗衣", "烘干", "洗烘", "脱水", "筒自洁", "取衣", "波轮", "滚筒"
    )
    private val FINISH_KEYWORDS = listOf(
        "已完成", "洗涤完成", "洗衣完成", "烘干完成", "洗烘完成", "脱水完成",
        "已结束", "请及时取衣", "请尽快取衣", "请取衣", "取走衣物"
    )
    private val START_KEYWORDS = listOf(
        "已启动", "开始洗涤", "开始洗衣", "开始烘干", "开始运行", "正在洗涤",
        "正在洗衣", "正在烘干", "运行中", "已开始"
    )
    private val REMAINING_REGEX = Regex("(?:剩余|还有|还剩|约)\\s*(\\d{1,3})\\s*(?:分钟|分)")
    private val DURATION_REGEX = Regex("(?:预计|共|时长|约|需)?\\s*(\\d{1,3})\\s*(?:分钟|分)")

    fun parse(packageName: String?, title: String?, body: String?): LaundryNoticeEvent? {
        if (packageName !in SUPPORTED_PACKAGES) return null
        val combined = listOfNotNull(title?.trim(), body?.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" ")
        if (combined.isBlank()) return null
        val lower = combined.lowercase()
        val isUjingApp = packageName == UJING_PACKAGE
        if (!isUjingApp && CONTEXT_KEYWORDS.none { it in lower }) return null

        val modeHint = inferMode(combined)
        val typeHint = inferType(combined, modeHint)

        if (FINISH_KEYWORDS.any { it in combined }) {
            return LaundryNoticeEvent.Finished(modeHint, typeHint)
        }

        val remainingMatch = REMAINING_REGEX.find(combined)
        if (remainingMatch != null) {
            val mins = remainingMatch.groupValues[1].toIntOrNull()
            if (mins != null && mins in 1..240) {
                return LaundryNoticeEvent.Remaining(mins, modeHint, typeHint)
            }
        }

        if (START_KEYWORDS.any { it in combined }) {
            val extracted = DURATION_REGEX.find(combined)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?.takeIf { it in 5..240 }
            val fallback = when {
                modeHint?.contains("脱水") == true -> 8
                modeHint?.contains("快洗") == true -> 20
                modeHint?.contains("大物") == true -> 45
                modeHint?.contains("烘干") == true -> 30
                else -> 35
            }
            return LaundryNoticeEvent.Started(extracted ?: fallback, modeHint, typeHint)
        }

        return null
    }

    private fun inferMode(text: String): String? = when {
        "单脱水" in text || "脱水" in text -> "单脱水"
        "快洗" in text -> "快洗"
        "大物" in text -> "大物洗"
        "标准" in text -> "标准洗"
        "烘干" in text -> "烘干"
        "洗烘" in text -> "洗烘"
        "洗衣" in text || "洗涤" in text -> "标准洗"
        else -> null
    }

    private fun inferType(text: String, modeHint: String?): LaundryDeviceType? = when {
        "洗烘" in text -> LaundryDeviceType.COMBO
        "烘干" in text || modeHint == "烘干" -> LaundryDeviceType.DRYER
        "洗衣" in text || "洗涤" in text || "脱水" in text -> LaundryDeviceType.WASHER
        else -> null
    }
}

data class ParsedAlipayShareLink(
    val appId: String,
    val directPage: String,
    val directScheme: String,
    val deviceId: String,
    val deviceType: LaundryDeviceType
)

sealed interface AlipayShareResolveResult {
    data class Success(val parsed: ParsedAlipayShareLink) : AlipayShareResolveResult
    data class Failure(val reason: String) : AlipayShareResolveResult
}

object AlipayShareLinkParser {
    private val URL_REGEX = Regex("(?:https?://|alipays://)[^\\s\"'<>\\u4e00-\\u9fa5]+")
    private val SHORT_HOSTS = setOf("ur.alipay.com", "qr.alipay.com")
    private val RENDER_HOSTS = setOf("render.alipay.com", "ds.alipay.com")
    private val DEVICE_ID_REGEX = Regex("^[A-Za-z0-9_-]{8,64}$")

    fun extractUrl(rawText: String?): String? =
        rawText?.let { URL_REGEX.find(it)?.value?.trimEnd('.', ',', ';', ')', ']', '】', '。', '，') }

    fun parseResolvedScheme(urlOrScheme: String?): AlipayShareResolveResult {
        val raw = extractUrl(urlOrScheme) ?: return AlipayShareResolveResult.Failure("未找到有效的支付宝链接")
        val schemeUrl = unwrapRenderScheme(raw)
        val uri = runCatching { URI(schemeUrl) }.getOrNull()
            ?: return AlipayShareResolveResult.Failure("链接格式无法解析")
        if (!uri.scheme.equals("alipays", ignoreCase = true) && !uri.scheme.equals("alipay", ignoreCase = true)) {
            return AlipayShareResolveResult.Failure("请粘贴 U净生活小程序的支付宝分享链接")
        }
        val params = UjingQrParser.parseQuery(uri.rawQuery.orEmpty())
        val appId = params["appId"].orEmpty()
        if (appId != UjingQrParser.UJING_ALIPAY_APP_ID) {
            return AlipayShareResolveResult.Failure("该链接不属于 U净生活小程序")
        }
        val decodedPage = params["page"].orEmpty().trim()
        if (decodedPage.isBlank()) {
            return AlipayShareResolveResult.Failure("链接未包含具体机台页面，请先在 U净生活内扫码进入选档页再复制链接")
        }
        if (decodedPage.contains("scanError", ignoreCase = true)) {
            return AlipayShareResolveResult.Failure("这是「设备运行中/异常」提示页链接，请等机器空闲进入选档支付页后再复制")
        }
        val pagePath = decodedPage.substringBefore('?').trimStart('/')
        val pageQueryRaw = decodedPage.substringAfter('?', "")
        val pageParams = UjingQrParser.parseQuery(pageQueryRaw)
        val deviceId = pageParams["deviceId"]?.trim()?.takeIf(DEVICE_ID_REGEX::matches)
            ?: return AlipayShareResolveResult.Failure("该页面未包含机台 deviceId，请从洗衣机/烘干机选档支付页右上角复制链接")

        val cleanPairs = LinkedHashMap<String, String>()
        pageParams["type"]?.takeIf { it.isNotBlank() }?.let { cleanPairs["type"] = it }
        cleanPairs["deviceId"] = deviceId
        pageParams.forEach { (k, v) ->
            if (k !in cleanPairs && !k.startsWith("__") && v.isNotBlank()) {
                cleanPairs[k] = v
            }
        }
        val canonicalQuery = cleanPairs.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        val canonicalPage = "$pagePath?$canonicalQuery"
        val deviceType = when {
            pagePath.contains("dryer", ignoreCase = true) || pageParams["type"] == "2" -> LaundryDeviceType.DRYER
            else -> LaundryDeviceType.WASHER
        }
        // Preserve Alipay's official enbsv/chInfo/__appxPageId tokens verbatim so NebulaX allows direct subpage launch.
        val preservedScheme = if (params["enbsv"].isNullOrBlank()) {
            UjingQrParser.buildDirectProgramUri(canonicalPage)
        } else {
            schemeUrl
        }
        return AlipayShareResolveResult.Success(
            ParsedAlipayShareLink(
                appId = appId,
                directPage = canonicalPage,
                directScheme = preservedScheme,
                deviceId = deviceId,
                deviceType = deviceType
            )
        )
    }

    fun resolveSync(rawText: String?): AlipayShareResolveResult {
        val candidate = extractUrl(rawText) ?: return AlipayShareResolveResult.Failure("未找到有效的支付宝链接")
        val uri = runCatching { URI(candidate) }.getOrNull()
            ?: return AlipayShareResolveResult.Failure("链接格式无效")
        val host = uri.host?.lowercase().orEmpty()
        if (uri.scheme.equals("https", true) && host in SHORT_HOSTS) {
            val location = runCatching {
                val client = okhttp3.OkHttpClient.Builder()
                    .followRedirects(false)
                    .followSslRedirects(false)
                    .connectTimeout(6, java.util.concurrent.TimeUnit.SECONDS)
                    .readTimeout(6, java.util.concurrent.TimeUnit.SECONDS)
                    .build()
                val req = okhttp3.Request.Builder()
                    .url(candidate)
                    .header("User-Agent", "Mozilla/5.0")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp -> resp.header("Location") }
            }.getOrNull()
            if (location.isNullOrBlank()) {
                return AlipayShareResolveResult.Failure("短链解析失败，请检查网络或确认链接未过期")
            }
            return parseResolvedScheme(location)
        }
        return parseResolvedScheme(candidate)
    }

    private fun unwrapRenderScheme(raw: String): String {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return raw
        val host = uri.host?.lowercase().orEmpty()
        if ((uri.scheme.equals("http", true) || uri.scheme.equals("https", true)) && host in RENDER_HOSTS) {
            val params = UjingQrParser.parseQuery(uri.rawQuery.orEmpty())
            params["scheme"]?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return raw
    }
}
