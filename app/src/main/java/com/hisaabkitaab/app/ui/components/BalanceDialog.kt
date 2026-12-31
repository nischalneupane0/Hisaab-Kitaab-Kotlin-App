package com.hisaabkitaab.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hisaabkitaab.app.core.date.NepaliDateConverter
import com.hisaabkitaab.app.core.math.CurrencyFormatter
import com.hisaabkitaab.app.data.local.LocalCacheStore
import com.hisaabkitaab.app.data.model.BalanceBreakdown
import com.hisaabkitaab.app.data.model.BalanceTarget
import com.hisaabkitaab.app.data.remote.ApiClient
import com.hisaabkitaab.app.ui.theme.*
import kotlinx.coroutines.*

@Composable
fun BalanceDialog(
    target: BalanceTarget,
    api: ApiClient,
    cache: LocalCacheStore,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
) {
    val hk = LocalHisaabColors.current
    val online = LocalIsOnline.current
    var sheet by remember(target, online) { mutableStateOf<BalanceBreakdown?>(null) }
    var failure by remember(target, online) { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(target, online, attempt) {
        failure = null
        try {
            val data = withContext(Dispatchers.IO) {
                val group = if (online) api.balanceBreakdown(target.groupId) else cache.getBreakdown(target.groupId)
                if (group == null || !target.matches(group)) return@withContext null
                if (online) runCatching { cache.saveBreakdown(group) }
                group
            }
            if (data == null) {
                failure = if (online) "This balance has changed. Refresh to see the latest breakdown."
                    else "Connect to load the full breakdown for this balance."
            } else sheet = data
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failure = "Couldn’t load the full payment history. Please try again."
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(Modifier.widthIn(max = 510.dp).fillMaxWidth(.94f)) {
            val compact = maxHeight < 530.dp
            Surface(
                shape = RoundedCornerShape(24.dp), color = hk.card,
                modifier = Modifier.fillMaxWidth()
                    .heightIn(max = maxHeight * (if (compact) .95f else .87f)),
            ) {
                Column {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 18.dp, end = 14.dp, top = 10.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Balance Sheet", fontSize = 19.sp, fontWeight = FontWeight.ExtraBold,
                            color = hk.inkPrimary, modifier = Modifier.weight(1f))
                        TextButton(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.textButtonColors(
                                containerColor = hk.crimsonSoft, contentColor = hk.crimsonText,
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Text("Close", fontWeight = FontWeight.Bold)
                        }
                    }
                    val loaded = sheet
                    when {
                        failure != null -> Column(
                            Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(failure.orEmpty(), color = hk.inkSecondary)
                            if (online) TextButton(onClick = { onRefresh(); attempt++ }) {
                                Text("Refresh", color = hk.crimsonText)
                            }
                        }
                        loaded == null -> Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = hk.crimsonText)
                        }
                        else -> {
                            val credit = remember(loaded) {
                                loaded.lines.sumOf { it.impact.coerceAtLeast(0L) }
                            }
                            val people = remember(loaded) {
                                loaded.members.associateBy { it.id }
                            }
                            LazyColumn(
                                Modifier.weight(1f, fill = false).fillMaxWidth(),
                                contentPadding = PaddingValues(bottom = 8.dp),
                            ) {
                                item {
                                    BalanceSummary(target, credit, loaded.name, online)
                                }
                                item {
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            "Transactions (${loaded.lines.size})",
                                            fontSize = 13.sp, fontWeight = FontWeight.Bold, color = hk.inkPrimary,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text("Balance impact", fontSize = 12.sp, color = hk.inkMuted)
                                    }
                                    HorizontalDivider(color = hk.border.copy(alpha = .65f))
                                }
                                items(loaded.lines, key = { it.id }) { line ->
                                    BalanceRow(line, loaded, people)
                                    HorizontalDivider(Modifier.padding(horizontal = 18.dp), color = hk.border.copy(alpha = .52f))
                                }
                                if (loaded.lines.isEmpty()) item {
                                    Text("No transactions yet.", color = hk.inkSecondary, modifier = Modifier.padding(18.dp))
                                }
                                item {
                                    Text(
                                        "Only confirmed payments affect your balance.",
                                        fontSize = 12.sp, lineHeight = 16.sp, color = hk.inkMuted,
                                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                                    )
                                }
                            }
                            if (!compact) {
                                Row(
                                    Modifier.fillMaxWidth().background(hk.cardAlt).padding(horizontal = 18.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Final balance", color = hk.inkPrimary, fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp, modifier = Modifier.weight(1f))
                                    SignedAmount(target.total, target.currency, large = true)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BalanceSummary(target: BalanceTarget, credit: Long, name: String, online: Boolean) {
    val hk = LocalHisaabColors.current
    val positive = target.total > 0
    val settled = target.total == 0L
    val tint = when {
        settled -> hk.inkPrimary
        positive -> hk.settledText
        else -> hk.crimsonText
    }
    val tone = when {
        settled -> hk.cardAlt
        positive -> hk.settledSoft
        else -> hk.crimsonSoft
    }
    val title = when {
        settled -> "All settled"
        positive -> "You are owed"
        else -> "You owe"
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)
            .background(tone, RoundedCornerShape(18.dp))
            .border(1.dp, tint.copy(alpha = .17f), RoundedCornerShape(18.dp))
            .padding(15.dp),
    ) {
        Text(
            (if (online) "" else "Saved copy · ") + name,
            fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = hk.inkSecondary,
        )
        Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = tint,
            modifier = Modifier.padding(top = 7.dp))
        Text(
            CurrencyFormatter.format(kotlin.math.abs(target.total), target.currency),
            fontFamily = JetBrainsMonoFamily, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold,
            lineHeight = 30.sp, color = tint,
        )
        HorizontalDivider(Modifier.padding(vertical = 10.dp), color = tint.copy(alpha = .18f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Added", fontSize = 11.sp, color = hk.inkSecondary)
                SignedAmount(credit, target.currency)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Text("Deducted", fontSize = 11.sp, color = hk.inkSecondary)
                SignedAmount(target.total - credit, target.currency)
            }
        }
    }
}

@Composable
private fun SignedAmount(value: Long, currency: String, large: Boolean = false) {
    val hk = LocalHisaabColors.current
    Text(
        CurrencyFormatter.format(value, currency, showSign = true),
        color = when {
            value > 0 -> hk.settledText
            value < 0 -> hk.crimsonText
            else -> hk.inkMuted
        },
        fontFamily = JetBrainsMonoFamily, fontSize = if (large) 17.sp else 13.sp, fontWeight = FontWeight.Bold,
        textAlign = androidx.compose.ui.text.style.TextAlign.End,
    )
}

@Composable
private fun BalanceRow(
    line: BalanceBreakdown.Line,
    group: BalanceBreakdown,
    members: Map<String, BalanceBreakdown.Person>,
) {
    val hk = LocalHisaabColors.current
    val calendar = LocalCalendarSystem.current
    fun label(id: String) = if (id == group.myMemberId) "You" else members[id]?.name ?: "Former member"
    fun money(amount: Long) = CurrencyFormatter.format(amount, group.currencyCode)
    val recipient = line.recipient
    val title = when (recipient) {
        null -> line.title
        group.myMemberId -> "Payment received"
        else -> "Payment sent"
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 13.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(title, color = hk.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 20.sp)
                Text(NepaliDateConverter.formatDate(line.date, calendar), color = hk.inkMuted, fontSize = 11.sp)
            }
            val background = when {
                line.impact > 0 -> hk.settledSoft
                line.impact < 0 -> hk.crimsonSoft
                else -> hk.cardAlt
            }
            Box(Modifier.background(background, RoundedCornerShape(9.dp)).padding(horizontal = 8.dp, vertical = 5.dp)) {
                SignedAmount(line.impact, group.currencyCode)
            }
        }
        line.payers.forEach { payer ->
            Row(Modifier.fillMaxWidth().padding(top = 9.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MemberAvatar(label(payer.id), members[payer.id]?.avatarUrl, size = 30.dp)
                Column(Modifier.weight(1f)) {
                    Text(
                        if (recipient == null) "${label(payer.id)} paid ${money(payer.amount)}"
                        else "${label(payer.id)} → ${label(recipient)}",
                        color = hk.inkPrimary, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold,
                    )
                    if (recipient == null && line.payers.size == 1) {
                        Text("Your share  ${money(line.share)}", color = hk.inkSecondary, fontSize = 12.sp)
                    }
                }
                if (recipient != null) {
                    MemberAvatar(label(recipient), members[recipient]?.avatarUrl, size = 30.dp, ringColor = hk.settled)
                }
            }
        }
        if (recipient == null && line.payers.size > 1) {
            Text("Your share  ${money(line.share)}", color = hk.inkSecondary, fontSize = 12.sp,
                modifier = Modifier.padding(start = 38.dp, top = 5.dp))
        }
    }
}
