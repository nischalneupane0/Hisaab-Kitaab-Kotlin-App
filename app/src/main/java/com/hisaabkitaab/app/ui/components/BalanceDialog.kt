package com.hisaabkitaab.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
fun BalanceLabel(label: String, tint: Color, compact: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(label, color = tint, fontSize = if (compact) 10.sp else 12.sp, fontWeight = FontWeight.Bold)
        Icon(Icons.Rounded.Info, "Explain balance", tint = tint, modifier = Modifier.size(if (compact) 15.dp else 17.dp))
    }
}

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
    var groups by remember(target, online) { mutableStateOf<List<BalanceBreakdown>?>(null) }
    var failure by remember(target, online) { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(target, online, attempt) {
        failure = null
        try {
            val data = withContext(Dispatchers.IO) {
                target.amounts.keys.chunked(3).flatMap { ids ->
                    ids.map { id ->
                        async {
                            val group = if (online) api.balanceBreakdown(id) else cache.getBreakdown(id)
                            if (group == null || group.groupId != id || group.currencyCode != target.currency ||
                                group.balance != target.amounts[id] || !group.reconciles()
                            ) return@async null
                            if (online) runCatching { cache.saveBreakdown(group) }
                            group
                        }
                    }.awaitAll()
                }
            }
            if (data.any { it == null }) {
                failure = if (online) "This balance has changed. Refresh to see the latest breakdown."
                    else "Connect to load the full breakdown for this balance."
            } else groups = data.filterNotNull()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failure = "Couldn’t load the full payment history. Please try again."
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(24.dp), color = hk.card,
            modifier = Modifier.widthIn(max = 510.dp).fillMaxWidth(.93f).fillMaxHeight(.84f),
        ) {
            Column {
                Row(
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Explain my balance", fontSize = 19.sp, fontWeight = FontWeight.ExtraBold,
                        color = hk.inkPrimary, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "Close", tint = hk.inkSecondary) }
                }
                val loaded = groups
                when {
                    failure != null -> Column(
                        Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(failure.orEmpty(), color = hk.inkSecondary)
                        if (online) TextButton(onClick = { onRefresh(); attempt++ }) {
                            Text("Refresh", color = hk.crimsonText)
                        }
                    }
                    loaded == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = hk.crimsonText)
                    }
                    else -> {
                        val credit = loaded.sumOf { g -> g.lines.sumOf { it.impact.coerceAtLeast(0L) } }
                        val debit = credit - target.total
                        Text(
                            (if (online) "" else "Saved copy · ") + "Expenses and confirmed payments",
                            color = hk.inkSecondary, fontSize = 12.sp,
                            modifier = Modifier.padding(start = 18.dp, bottom = 12.dp),
                        )
                        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                            loaded.forEach { group ->
                                val people = group.members.associateBy { it.id }
                                item {
                                    Row(
                                        Modifier.fillMaxWidth().background(hk.cardAlt).padding(horizontal = 18.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(group.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = hk.inkPrimary,
                                            modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        if (loaded.size > 1) SignedAmount(group.balance, target.currency)
                                    }
                                }
                                items(group.lines) { line ->
                                    BalanceRow(line, group, people)
                                    HorizontalDivider(Modifier.padding(horizontal = 18.dp), color = hk.border)
                                }
                            }
                        }
                        Column(Modifier.fillMaxWidth().background(hk.cardAlt).padding(horizontal = 18.dp, vertical = 14.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f)) {
                                    Text("Added", color = hk.inkSecondary, fontSize = 11.sp)
                                    SignedAmount(credit, target.currency)
                                }
                                Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                                    Text("Deducted", color = hk.inkSecondary, fontSize = 11.sp)
                                    SignedAmount(-debit, target.currency)
                                }
                            }
                            HorizontalDivider(Modifier.padding(vertical = 10.dp), color = hk.border)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(when {
                                    target.total > 0 -> "You are owed"
                                    target.total < 0 -> "You owe"
                                    else -> "All settled"
                                }, fontSize = 14.sp, color = hk.inkPrimary, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f))
                                SignedAmount(target.total, target.currency, true)
                            }
                        }
                    }
                }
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
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(end = 6.dp)) {
                Text(title, color = hk.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(NepaliDateConverter.formatDate(line.date, calendar), color = hk.inkMuted, fontSize = 11.sp)
            }
            SignedAmount(line.impact, group.currencyCode)
        }
        line.payers.forEach { payer ->
            val person = members[payer.id]
            Row(Modifier.padding(top = 7.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                MemberAvatar(label(payer.id), person?.avatarUrl, size = 26.dp)
                if (recipient == null) {
                    Text("${label(payer.id)} paid ${money(payer.amount)}", color = hk.inkSecondary, fontSize = 12.sp)
                } else {
                    Text("${label(payer.id)} → ${label(recipient)}", color = hk.inkSecondary,
                        fontSize = 12.sp, modifier = Modifier.weight(1f, fill = false))
                    MemberAvatar(label(recipient), members[recipient]?.avatarUrl, size = 26.dp)
                }
            }
        }
        if (recipient == null) {
            Text("Your share  ${money(line.share)}", color = hk.inkSecondary, fontSize = 12.sp,
                modifier = Modifier.padding(start = 33.dp, top = 2.dp))
        }
    }
}
