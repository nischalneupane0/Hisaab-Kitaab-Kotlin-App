package com.hisaabkitaab.app.core.math

import kotlin.math.min

data class MemberBalance(
    val memberId: String,
    val netBalance: Long,
)

data class DebtTransfer(
    val fromMemberId: String,
    val toMemberId: String,
    val amount: Long,
)

data class OneGoPlan(
    val collectorMemberId: String?,
    val transfers: List<DebtTransfer>,
)

object DebtSimplifier {
    /**
     * Greedy minimum-transfer simplifier matching the backend & web algorithm.
     */
    fun simplifyDebts(balances: List<MemberBalance>): List<DebtTransfer> {
        data class Node(val memberId: String, var amount: Long)

        val creditors = balances
            .filter { it.netBalance > 0L }
            .map { Node(it.memberId, it.netBalance) }
            .sortedWith(compareByDescending<Node> { it.amount }.thenBy { it.memberId })
            .toMutableList()

        val debtors = balances
            .filter { it.netBalance < 0L }
            .map { Node(it.memberId, -it.netBalance) }
            .sortedWith(compareByDescending<Node> { it.amount }.thenBy { it.memberId })
            .toMutableList()

        val transfers = mutableListOf<DebtTransfer>()
        var cIdx = 0
        var dIdx = 0

        while (dIdx < debtors.size && cIdx < creditors.size) {
            val debtor = debtors[dIdx]
            val creditor = creditors[cIdx]
            val pay = min(debtor.amount, creditor.amount)
            if (pay > 0L) {
                transfers += DebtTransfer(debtor.memberId, creditor.memberId, pay)
                debtor.amount -= pay
                creditor.amount -= pay
            }
            if (debtor.amount == 0L) dIdx++
            if (creditor.amount == 0L) cIdx++
        }

        return transfers
    }

    /**
     * One-Go (Hub-and-Spoke) Settlement Plan:
     * Every debtor pays their entire debt in 1 single transfer to the chosen collector.
     * The collector then pays any remaining positive creditors (zero split payments for debtors).
     */
    fun simplifyDebtsOneGo(
        balances: List<MemberBalance>,
        preferredCollectorId: String? = null,
    ): OneGoPlan {
        val active = balances.filter { it.netBalance != 0L }
        if (active.isEmpty()) return OneGoPlan(null, emptyList())

        val collector = balances.firstOrNull { it.memberId == preferredCollectorId }
            ?: active.maxWithOrNull(compareBy<MemberBalance> { it.netBalance }.thenBy { it.memberId })
            ?: return OneGoPlan(null, emptyList())

        val transfers = mutableListOf<DebtTransfer>()

        // Every debtor pays collector in 1 transfer
        active
            .filter { it.netBalance < 0L && it.memberId != collector.memberId }
            .sortedWith(compareBy<MemberBalance> { it.netBalance }.thenBy { it.memberId })
            .forEach { d ->
                transfers += DebtTransfer(d.memberId, collector.memberId, -d.netBalance)
            }

        // Collector pays every other creditor
        active
            .filter { it.netBalance > 0L && it.memberId != collector.memberId }
            .sortedWith(compareByDescending<MemberBalance> { it.netBalance }.thenBy { it.memberId })
            .forEach { c ->
                transfers += DebtTransfer(collector.memberId, c.memberId, c.netBalance)
            }

        return OneGoPlan(collector.memberId, transfers)
    }
}
