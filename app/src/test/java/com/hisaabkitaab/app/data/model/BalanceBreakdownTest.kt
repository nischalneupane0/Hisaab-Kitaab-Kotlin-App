package com.hisaabkitaab.app.data.model

import org.junit.Assert.*
import org.junit.Test

class BalanceBreakdownTest {
    @Test
    fun personalExpenseSharesAndBothPaymentDirectionsReconcile() {
        val me = BalanceBreakdown.Payer("me", 10_000)
        val friend = BalanceBreakdown.Payer("a", 20_000)
        val lines = listOf(
            BalanceBreakdown.Line("lunch", "Lunch", "2026-12-30", 20_000, listOf(friend), impact = -20_000),
            BalanceBreakdown.Line("bus", "Bus", "2026-12-30", 7_500, listOf(me, friend), impact = 2_500),
            BalanceBreakdown.Line("sent", "Payment", "2026-12-31", 0, listOf(me), "a", 10_000),
            BalanceBreakdown.Line("received", "Payment", "2026-12-31", 0, listOf(friend), "me", -20_000),
        )
        val data = BalanceBreakdown("g", "Group", "NPR", "me", -27_500, emptyList(), lines)
        assertTrue(data.reconciles())
        assertFalse(data.copy(lines = lines.drop(1)).reconciles())
        assertFalse(data.copy(lines = lines.dropLast(1) + lines.last().copy(recipient = "a")).reconciles())
    }

    @Test
    fun snapshotKeepsSidesAndCurrenciesSeparate() {
        val groups = listOf(
            GroupSummaryDto("g1", "A", myNetBalance = -100),
            GroupSummaryDto("g2", "B", myNetBalance = -200),
            GroupSummaryDto("g3", "C", myNetBalance = 80),
            GroupSummaryDto("g4", "D", currencyCode = "USD", myNetBalance = 700),
        )
        assertEquals(-300L, BalanceTarget.snapshot(groups, "NPR", false).total)
        assertEquals(80L, BalanceTarget.snapshot(groups, "NPR", true).total)
    }
}
