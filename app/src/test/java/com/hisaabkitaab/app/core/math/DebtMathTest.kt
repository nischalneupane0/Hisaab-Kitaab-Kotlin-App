package com.hisaabkitaab.app.core.math

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class DebtMathTest {
    @Test
    fun equalSplitHandlesOddPaisaDeterministically() {
        val result = SplitCalculator.calculate(
            totalAmount = 10_000L, // Rs. 100.00 split among 3
            splitType = SplitType.EQUAL,
            participants = listOf(
                SplitParticipantInput("c"),
                SplitParticipantInput("a"),
                SplitParticipantInput("b"),
            ),
        )
        assertTrue(result is SplitResult.Success)
        val splits = (result as SplitResult.Success).splits
        assertEquals(10_000L, splits.sumOf { it.amountOwed })
        assertEquals(3334L, splits.first { it.memberId == "a" }.amountOwed)
        assertEquals(3333L, splits.first { it.memberId == "b" }.amountOwed)
        assertEquals(3333L, splits.first { it.memberId == "c" }.amountOwed)
    }

    @Test
    fun smartSplitAndOneGoZeroOutAllBalancesAcross200Simulations() {
        val rng = Random(42)
        repeat(200) {
            val memberCount = rng.nextInt(3, 10)
            val members = (1..memberCount).map { "m$it" }
            val net = members.associateWith { 0L }.toMutableMap()

            repeat(rng.nextInt(3, 15)) {
                val total = rng.nextLong(100L, 250_000L)
                val payer = members[rng.nextInt(members.size)]
                val chosen = members.shuffled(rng).take(rng.nextInt(1, members.size + 1))
                val splitType = SplitType.entries[rng.nextInt(SplitType.entries.size)]
                val inputs = when (splitType) {
                    SplitType.EQUAL -> chosen.map { SplitParticipantInput(it) }
                    SplitType.SHARES -> chosen.map { SplitParticipantInput(it, rng.nextInt(1, 5).toDouble()) }
                    SplitType.PERCENT -> {
                        val raw = chosen.map { rng.nextInt(1, 100) }
                        val sum = raw.sum().toDouble()
                        chosen.mapIndexed { idx, id ->
                            SplitParticipantInput(id, (raw[idx] / sum) * 100.0)
                        }
                    }
                    SplitType.EXACT -> {
                        var rem = total
                        chosen.mapIndexed { idx, id ->
                            val v = if (idx == chosen.lastIndex) rem else rng.nextLong(0L, rem + 1L)
                            rem -= v
                            SplitParticipantInput(id, v.toDouble())
                        }
                    }
                }
                val res = SplitCalculator.calculate(total, splitType, inputs)
                assertTrue(res is SplitResult.Success)
                val splits = (res as SplitResult.Success).splits
                assertEquals(total, splits.sumOf { it.amountOwed })

                net[payer] = net.getValue(payer) + total
                for (s in splits) {
                    net[s.memberId] = net.getValue(s.memberId) - s.amountOwed
                }
            }

            // Sum of all net balances must ALWAYS be 0
            assertEquals(0L, net.values.sum())

            val balances = net.entries.map { MemberBalance(it.key, it.value) }

            // Verify Smart Split clears every member to exactly 0
            val smartTransfers = DebtSimplifier.simplifyDebts(balances)
            val afterSmart = net.toMutableMap()
            for (t in smartTransfers) {
                afterSmart[t.fromMemberId] = afterSmart.getValue(t.fromMemberId) + t.amount
                afterSmart[t.toMemberId] = afterSmart.getValue(t.toMemberId) - t.amount
            }
            assertTrue(afterSmart.values.all { it == 0L })

            // Verify One-Go clears every member to exactly 0
            val oneGo = DebtSimplifier.simplifyDebtsOneGo(balances)
            val afterOneGo = net.toMutableMap()
            for (t in oneGo.transfers) {
                afterOneGo[t.fromMemberId] = afterOneGo.getValue(t.fromMemberId) + t.amount
                afterOneGo[t.toMemberId] = afterOneGo.getValue(t.toMemberId) - t.amount
            }
            assertTrue(afterOneGo.values.all { it == 0L })
        }
    }
}
