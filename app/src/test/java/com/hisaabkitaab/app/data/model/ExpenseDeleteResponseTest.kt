package com.hisaabkitaab.app.data.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class ExpenseDeleteResponseTest {
    private val payment = SettlementDto(
        id = "shared", groupId = "g", fromMemberId = "a", toMemberId = "b",
        amount = 100000, status = "CONFIRMED", createdByMemberId = "a",
        createdAt = "2026-12-31", proofUrl = "proof",
    )

    @Test
    fun partialPaymentKeepsStatusAndProof() {
        val result = Json.decodeFromString<ExpenseDeleteResponse>(
            """{"deleted":true,"deletedSettlementIds":["full"],
                "adjustedSettlements":[{"id":"shared","amount":60000}]}""",
        )
        val other = payment.copy(id = "other")
        assertEquals(
            listOf(payment.copy(amount = 60000), other),
            result.applyTo(listOf(payment, payment.copy(id = "full"), other)),
        )
    }

    @Test
    fun olderResponseStillRemovesPendingPayment() {
        val result = Json.decodeFromString<ExpenseDeleteResponse>(
            """{"deleted":true,"deletedPendingSettlementIds":["pending"]}""",
        )
        assertEquals(listOf(payment), result.applyTo(listOf(payment, payment.copy(id = "pending", status = "PENDING"))))
    }
}
