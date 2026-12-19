package com.hualala.linyu.data

import com.hualala.linyu.model.BillItem

enum class SettlementCause { MANUAL, AUTO, UNKNOWN }

internal fun showerReceiptKey(owner: String?, sn: String, orderNo: String, startedAt: Long): String? {
    if (owner.isNullOrBlank() || sn.isBlank()) return null
    val identity = when {
        orderNo.isNotBlank() -> "number:" + orderNo
        startedAt > 0 -> "started:" + startedAt
        else -> return null
    }
    val fields = listOf(owner, sn, identity).joinToString("") { "${it.length}:$it" }
    val bytes = java.security.MessageDigest.getInstance("SHA-256").digest(fields.toByteArray(Charsets.UTF_8))
    val hex = "0123456789abcdef"
    return buildString(bytes.size * 2) {
        for (byte in bytes) { val v = byte.toInt() and 255; append(hex[v ushr 4]); append(hex[v and 15]) }
    }
}

data class PendingSettlement(
    val snCode: String,
    val orderNo: String,
    val startedAt: Long,
    val deviceName: String,
    val createdAt: Long,
    /**
     * 用水时长（秒），登记时就定下来。
     *
     * 事后对账补通知时已经拿不到准确的结束时刻了（服务早就收工、界面也退了），
     * 所以得在这儿存一份，否则补发的通知只能写「消费 ¥x.xx」而写不出用时。
     */
    val elapsedSec: Int = 0,
    val projectId: String? = null,
    val accountId: String? = null,
    val authOwner: String? = null,
    val cause: SettlementCause? = null,
    val firstReceiptKey: String? = null
) {
    val effectiveCause: SettlementCause get() = cause ?: SettlementCause.UNKNOWN

    fun receiptKey(): String? {
        val owner = authOwner?.takeIf(String::isNotBlank) ?: return null
        if (snCode.isBlank() || (orderNo.isBlank() && startedAt <= 0)) return null
        firstReceiptKey?.takeIf { it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } }?.let { return it }
        return showerReceiptKey(owner, snCode, orderNo, startedAt)
    }

    internal fun retainingReceiptFrom(prior: PendingSettlement?): PendingSettlement {
        if (prior == null || !prior.identifies(snCode, orderNo, startedAt, authOwner)) return this
        return copy(firstReceiptKey = prior.receiptKey() ?: receiptKey(),
            cause = prior.cause?.takeUnless { it == SettlementCause.UNKNOWN } ?: cause ?: prior.cause)
    }

    internal fun identifies(sn: String, number: String, start: Long, owner: String?): Boolean {
        if (snCode != sn || authOwner != owner) return false
        if (orderNo.isNotBlank() && number.isNotBlank()) return orderNo == number
        return startedAt > 0L && startedAt == start
    }
}

/** After the order is confirmed closed, a failed bill lookup must retain that exact order. */
internal inline fun <T> settleConfirmedOrDefer(
    item: PendingSettlement,
    defer: (PendingSettlement) -> Unit,
    settle: () -> T
): T? = try {
    settle()
} catch (cancelled: java.util.concurrent.CancellationException) {
    defer(item)
    throw cancelled
} catch (_: Exception) {
    defer(item)
    null
}

internal fun PendingSettlement.canRetryInBackground(owner: String, nowMs: Long): Boolean =
    owner.isNotBlank() && authOwner == owner && nowMs - createdAt in 0..5 * 60 * 1000L

data class SettlementUpdate(
    val snCode: String,
    val amount: Double
)

data class SettlementReconciliation(
    val updates: List<SettlementUpdate>,
    val remaining: List<PendingSettlement>,
    val confirmed: Map<PendingSettlement, Double> = emptyMap(),
    val claims: Map<PendingSettlement, Set<String>> = emptyMap()
)

/** All aliases identify the same server row, within one verified billing account only. */
internal fun BillItem.billKeys(): Set<String> = setOfNotNull(
    consumeBillDTO.orderNo?.takeIf { it.isNotBlank() },
    consumeBillDTO.orderId?.takeIf { it.isNotBlank() }
)

internal fun billingClaimPrefix(owner: String, project: String, account: String) =
    listOf(owner, project, account).joinToString("") { "${it.length}:$it" } + "/"

object SettlementReconciler {
    private const val MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
    private const val TIME_SLACK_MS = 3L * 60 * 1000

    fun reconcile(
        pending: List<PendingSettlement>,
        bills: List<BillItem>,
        nowMs: Long = System.currentTimeMillis(),
        claimed: Set<String> = emptySet()
    ): SettlementReconciliation {
        val live = pending.distinct().filter { nowMs - it.createdAt <= MAX_AGE_MS }
        val rows = bills.distinct()
        val exactNumbers = live.mapNotNull { it.orderNo.takeIf(String::isNotBlank) }.toSet()
        val candidates = live.associateWith { p ->
            rows.filter { bill ->
                val keys = bill.billKeys()
                keys.isNotEmpty() && keys.none(claimed::contains) &&
                    if (p.orderNo.isNotBlank()) p.orderNo in keys
                    else keys.none(exactNumbers::contains) && matchSettlementBill(
                        listOf(bill), "", p.deviceName,
                        if (p.startedAt > 0) p.startedAt - TIME_SLACK_MS else 0L,
                        p.createdAt + TIME_SLACK_MS
                    ) != null
            }
        }
        val updates = mutableListOf<SettlementUpdate>()
        val confirmed = mutableMapOf<PendingSettlement, Double>()
        val claims = mutableMapOf<PendingSettlement, Set<String>>()
        for (item in live) {
            val bill = candidates[item]?.singleOrNull() ?: continue
            val keys = bill.billKeys()
            // Reject both alternatives when either side has multiple plausible orders/bills.
            if (candidates.any { (other, rows) -> other != item && rows.any { row -> row.billKeys().any(keys::contains) } }) continue
            val amount = bill.confirmedSettlementAmount() ?: continue
            updates += SettlementUpdate(item.snCode, amount)
            confirmed[item] = amount
            claims[item] = keys
        }
        val remaining = live.filterNot(confirmed::containsKey)
        return SettlementReconciliation(updates, remaining, confirmed, claims)
    }
}
