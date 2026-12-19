package com.hualala.linyu.card

import java.math.BigDecimal

// In memory only. The dialog never starts an order or guesses a payment amount.
internal class Checkpoint private constructor(
    private val account: String, val started: Long, val balance: Long, val head: Record?
) {
    fun current(owner: String, now: Long) = owner == account && started > 0 &&
        now >= started && now - started <= WINDOW
    companion object {
        const val WINDOW = 15 * 60 * 1000L
        fun create(card: CampusCard, prior: List<Record>, now: Long) =
            Checkpoint(card.account, now, card.balance ?: throw CardProblem("未获取到当前余额"), prior.firstOrNull())
    }
}

/** Confirm a credit on this card, never infer that a specific payment channel has succeeded. */
internal fun credit(check: Checkpoint, card: CampusCard, rows: List<Record>, now: Long): Record? {
    if (!check.current(card.account,now)) return null
    val r = rows.firstOrNull() ?: return null
    if (r.expense || r.type != "2" || r.cents <= 0 || r.detail.contains(Regex("冲正|撤销|退费|退款|失败|待支付"))) return null
    if ((r.instant ?: return null) !in check.started..now) return null
    if (check.head == null) {
        if (rows.size != 1) return null
    } else {
        if (rows.size < 2 || rows[1] != check.head || r == check.head) return null
    }
    val expected = runCatching { Math.addExact(check.balance,r.cents) }.getOrNull() ?: return null
    return r.takeIf { card.balance == expected }
}

internal fun creditChip(amount: Long): String {
    val chip = "+" + BigDecimal.valueOf(amount,2).stripTrailingZeros().toPlainString()
    return if (chip.length <= 7) chip else "已到账"
}
