package com.hisaabkitaab.app.core.math

import kotlin.math.floor

enum class SplitType {
    EQUAL, EXACT, PERCENT, SHARES
}

data class SplitParticipantInput(
    val memberId: String,
    val value: Double? = null,
)

data class ComputedSplit(
    val memberId: String,
    val amountOwed: Long,
    val shareValue: Double? = null,
)

sealed class SplitResult {
    data class Success(val splits: List<ComputedSplit>) : SplitResult()
    data class Error(val message: String) : SplitResult()
}

object SplitCalculator {
    /**
     * Exact integer-minor-unit split calculator with deterministic Hamilton remainder distribution.
     * Guarantees sum(splits.amountOwed) == totalAmount (zero paisa drift).
     */
    fun calculate(
        totalAmount: Long,
        splitType: SplitType,
        participants: List<SplitParticipantInput>,
    ): SplitResult {
        if (totalAmount <= 0L) return SplitResult.Error("Total amount must be greater than 0")
        if (participants.isEmpty()) return SplitResult.Error("Select at least one participant")

        val unique = LinkedHashMap<String, SplitParticipantInput>()
        for (p in participants) {
            unique[p.memberId] = p
        }
        val list = unique.values.toList()

        return when (splitType) {
            SplitType.EQUAL -> {
                val n = list.size.toLong()
                val base = totalAmount / n
                var rem = totalAmount % n
                val sortedIds = list.map { it.memberId }.sorted()
                val extraSet = sortedIds.take(rem.toInt()).toSet()
                val splits = list.map { p ->
                    val extra = if (extraSet.contains(p.memberId)) 1L else 0L
                    ComputedSplit(p.memberId, base + extra, null)
                }
                SplitResult.Success(splits)
            }

            SplitType.EXACT -> {
                var sum = 0L
                val splits = list.map { p ->
                    val v = (p.value ?: 0.0).toLong()
                    if (v < 0L) return SplitResult.Error("Exact split amounts cannot be negative")
                    sum += v
                    ComputedSplit(p.memberId, v, v.toDouble())
                }
                if (sum != totalAmount) {
                    return SplitResult.Error("Exact split sum ($sum) must equal total ($totalAmount)")
                }
                SplitResult.Success(splits)
            }

            SplitType.PERCENT -> {
                val pctSum = list.sumOf { it.value ?: 0.0 }
                if (kotlin.math.abs(pctSum - 100.0) > 0.01) {
                    return SplitResult.Error("Percentages must add up to 100% (currently ${"%.2f".format(pctSum)}%)")
                }
                distributeByWeights(totalAmount, list.map { it.memberId to (it.value ?: 0.0) })
            }

            SplitType.SHARES -> {
                val totalShares = list.sumOf { it.value ?: 1.0 }
                if (totalShares <= 0.0) return SplitResult.Error("Total shares must be greater than 0")
                distributeByWeights(totalAmount, list.map { it.memberId to (it.value ?: 1.0) })
            }
        }
    }

    private fun distributeByWeights(
        totalAmount: Long,
        weighted: List<Pair<String, Double>>,
    ): SplitResult {
        val totalWeight = weighted.sumOf { it.second }
        if (totalWeight <= 0.0) return SplitResult.Error("Weights must be positive")

        data class RawAlloc(val memberId: String, val weight: Double, val floorAmt: Long, val frac: Double)

        val raws = weighted.map { (id, w) ->
            if (w < 0.0) return SplitResult.Error("Split values cannot be negative")
            val exact = totalAmount.toDouble() * (w / totalWeight)
            val f = floor(exact).toLong()
            RawAlloc(id, w, f, exact - f.toDouble())
        }

        val allocated = raws.sumOf { it.floorAmt }
        val remainder = (totalAmount - allocated).toInt()

        val bonusIds = raws
            .sortedWith(compareByDescending<RawAlloc> { it.frac }.thenBy { it.memberId })
            .take(remainder.coerceAtLeast(0))
            .map { it.memberId }
            .toSet()

        val splits = raws.map { r ->
            val bonus = if (bonusIds.contains(r.memberId)) 1L else 0L
            ComputedSplit(r.memberId, r.floorAmt + bonus, r.weight)
        }
        return SplitResult.Success(splits)
    }
}
