package com.hisaabkitaab.app.data.model

import kotlinx.serialization.Serializable

@Serializable
data class BalanceBreakdown(
    val groupId: String,
    val name: String,
    val currencyCode: String,
    val myMemberId: String,
    val balance: Long,
    val members: List<Person>,
    val lines: List<Line>,
) {
    @Serializable
    data class Person(val id: String, val name: String, val avatarUrl: String? = null)

    @Serializable
    data class Payer(val id: String, val amount: Long)

    @Serializable
    data class Line(
        val id: String,
        val title: String,
        val date: String,
        val share: Long,
        val payers: List<Payer>,
        val recipient: String? = null,
        val impact: Long,
    )

    fun reconciles(): Boolean = lines.sumOf { it.impact } == balance && lines.all { line ->
        val paid = line.payers.sumOf { if (it.id == myMemberId) it.amount else 0L }
        val debit = when (line.recipient) {
            null -> line.share
            myMemberId -> line.payers.sumOf { it.amount }
            else -> 0L
        }
        line.impact == paid - debit
    }
}

data class BalanceTarget(val groupId: String, val memberId: String, val currency: String, val total: Long) {
    fun matches(sheet: BalanceBreakdown): Boolean =
        sheet.groupId == groupId && sheet.myMemberId == memberId && sheet.currencyCode == currency &&
            sheet.balance == total && sheet.reconciles()
}
