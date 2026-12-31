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
    fun sheetMatchesOnlyTheOpenGroupMemberCurrencyAndBalance() {
        val target = BalanceTarget("g1", "me", "NPR", 0L)
        val sheet = BalanceBreakdown("g1", "Group", "NPR", "me", 0L, emptyList(), emptyList())
        assertTrue(target.matches(sheet))
        assertFalse(target.matches(sheet.copy(groupId = "g2")))
        assertFalse(target.matches(sheet.copy(myMemberId = "someone-else")))
        assertFalse(target.matches(sheet.copy(currencyCode = "USD")))
        assertFalse(target.copy(total = 100L).matches(sheet))
        assertFalse(target.copy(total = 100L).matches(sheet.copy(balance = 100L)))
    }
}
