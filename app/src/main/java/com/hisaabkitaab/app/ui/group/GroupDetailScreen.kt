package com.hisaabkitaab.app.ui.group

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.hisaabkitaab.app.core.date.CalendarSystem
import com.hisaabkitaab.app.core.date.NepaliDateConverter
import com.hisaabkitaab.app.core.math.CurrencyFormatter
import com.hisaabkitaab.app.core.math.DebtSimplifier
import com.hisaabkitaab.app.core.math.MemberBalance
import com.hisaabkitaab.app.core.media.CoverImageCompressor
import com.hisaabkitaab.app.data.local.CachedGroupBundle
import com.hisaabkitaab.app.data.local.LocalCacheStore
import com.hisaabkitaab.app.data.model.*
import com.hisaabkitaab.app.data.remote.ApiClient
import com.hisaabkitaab.app.data.remote.GroupWebSocketClient
import com.hisaabkitaab.app.data.remote.WsConnectionState
import com.hisaabkitaab.app.push.HisaabPushManager
import com.hisaabkitaab.app.push.LedgerSound
import com.hisaabkitaab.app.ui.components.LocalToastController
import com.hisaabkitaab.app.ui.components.ToastKind
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import com.hisaabkitaab.app.ui.components.*
import com.hisaabkitaab.app.ui.theme.HisaabSizes
import com.hisaabkitaab.app.ui.theme.JetBrainsMonoFamily
import com.hisaabkitaab.app.ui.theme.LocalCalendarSystem
import com.hisaabkitaab.app.ui.theme.LocalHisaabColors
import com.hisaabkitaab.app.ui.theme.LocalIsOnline
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private enum class GroupTab { EXPENSES, MEMBERS, SETTLEMENTS, ACTIVITY }
private enum class TxDateFilterMode { ALL, TODAY, DAYS_7, CUSTOM_RANGE }

private enum class ExpenseSortMode(val label: String) {
    LATEST("Latest first"),
    OLDEST("Oldest first"),
    AMOUNT_DESC("Amount: High → Low"),
    AMOUNT_ASC("Amount: Low → High"),
    TITLE_ASC("Name: A → Z"),
    TITLE_DESC("Name: Z → A"),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GroupDetailScreen(
    api: ApiClient,
    cacheStore: LocalCacheStore,
    groupId: String,
    initialReceiptId: String? = null,
    initialTab: String? = null,
    initialExpenseId: String? = null,
    focusNonce: Long = 0L,
    onRefreshNotifications: () -> Unit,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val hk = LocalHisaabColors.current
    val isOnline = LocalIsOnline.current
    val calendarSystem = LocalCalendarSystem.current
    val toast = LocalToastController.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    fun requireOnline(action: String): Boolean {
        if (isOnline) return true
        toast.show(
            title = "Offline mode",
            body = "Connect to the internet to $action.",
            kind = ToastKind.INFO,
        )
        return false
    }

    // Track foreground visibility of this exact group so OS push notifications are suppressed
    // ONLY while the user is actively looking at it (screen-off / backgrounded still receives push!)
    DisposableEffect(lifecycleOwner, groupId) {
        HisaabPushManager.setActiveGroup(groupId)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> HisaabPushManager.setActiveGroup(groupId)
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> HisaabPushManager.setActiveGroup(null)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (HisaabPushManager.isViewingGroup(groupId)) {
                HisaabPushManager.setActiveGroup(null)
            }
        }
    }

    val cachedBundle = remember(groupId) { cacheStore.getGroupBundle(groupId) }
    var loading by remember(groupId) { mutableStateOf(cachedBundle == null) }
    var refreshing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var wsState by remember { mutableStateOf(WsConnectionState.CONNECTING) }

    var detail by remember(groupId) { mutableStateOf(cachedBundle?.detail) }
    var expenses by remember(groupId) { mutableStateOf(cachedBundle?.expenses ?: emptyList()) }
    var settlements by remember(groupId) { mutableStateOf(cachedBundle?.settlements ?: emptyList()) }
    var debounceJob by remember { mutableStateOf<Job?>(null) }

    var selectedTab by remember(groupId, initialTab, focusNonce) {
        mutableStateOf(
            when (initialTab?.lowercase()) {
                "members" -> GroupTab.MEMBERS
                "settlements" -> GroupTab.SETTLEMENTS
                "activity" -> GroupTab.ACTIVITY
                else -> GroupTab.EXPENSES
            }
        )
    }
    var oneGoMode by remember { mutableStateOf(false) }
    var preferredCollectorId by remember { mutableStateOf<String?>(null) }

    var dateFilterMode by remember(groupId) { mutableStateOf(TxDateFilterMode.ALL) }
    var expenseSortMode by remember(groupId) { mutableStateOf(ExpenseSortMode.LATEST) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var filterRangeStart by remember(groupId) { mutableStateOf<LocalDate?>(null) }
    var filterRangeEnd by remember(groupId) { mutableStateOf<LocalDate?>(null) }
    var filterDatePickerOpen by remember { mutableStateOf(false) }

    var expenseDialogOpen by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<ExpenseDto?>(null) }
    var selectedExpenseDetail by remember { mutableStateOf<ExpenseDto?>(null) }
    var expenseToDelete by remember { mutableStateOf<ExpenseDto?>(null) }
    var deletingExpense by remember(groupId) { mutableStateOf(false) }
    var showBalance by remember(groupId) { mutableStateOf(false) }
    var settlementToDispute by remember(groupId) { mutableStateOf<SettlementDto?>(null) }
    var disputingSettlement by remember(groupId) { mutableStateOf(false) }
    var refreshVersion by remember(groupId) { mutableLongStateOf(0L) }
    var inviteDialogOpen by remember { mutableStateOf(false) }
    var receiptSettlement by remember { mutableStateOf<SettlementDto?>(null) }
    var viewingProofId by remember(groupId) { mutableStateOf<String?>(null) }
    var viewingMemberProfile by remember(groupId) { mutableStateOf<GroupMemberDto?>(null) }
    var initialReceiptHandled by remember(groupId, initialReceiptId, focusNonce) { mutableStateOf(false) }
    var initialExpenseHandled by remember(groupId, initialExpenseId, focusNonce) { mutableStateOf(false) }
    var initialScrollHandled by remember(groupId, initialTab, focusNonce) { mutableStateOf(false) }
    var notificationDataLoaded by remember(groupId, focusNonce) { mutableStateOf(false) }

    var settleDialogState by remember {
        mutableStateOf<Triple<String?, String?, Long?>?>(null)
    }
    var settleOneGoFlag by remember { mutableStateOf(false) }

    fun showMessage(
        title: String,
        body: String? = null,
        kind: ToastKind = ToastKind.SUCCESS,
    ) {
        toast.show(title = title, body = body, kind = kind)
    }

    fun loadAll(isPullRefresh: Boolean = false) {
        if (!isOnline) {
            loading = false
            refreshing = false
            if (isPullRefresh) {
                showMessage("Offline mode", "Showing saved data. Reconnect to sync.", ToastKind.INFO)
            }
            return
        }
        val version = ++refreshVersion
        scope.launch {
            if (isPullRefresh) refreshing = true
            try {
                coroutineScope {
                    val d = async { api.getGroupDetail(groupId) }
                    val e = async { api.listExpenses(groupId) }
                    val s = async { api.listSettlements(groupId) }
                    val newDetail = d.await()
                    val newExpenses = e.await().expenses
                    val newSettlements = s.await().settlements
                    if (version != refreshVersion) return@coroutineScope
                    detail = newDetail
                    expenses = newExpenses
                    settlements = newSettlements
                    notificationDataLoaded = true
                    receiptSettlement = receiptSettlement?.let { receipt ->
                        newSettlements.firstOrNull { it.id == receipt.id && it.status == "CONFIRMED" }
                    }
                    cacheStore.saveGroupBundle(
                        groupId,
                        CachedGroupBundle(newDetail, newExpenses, newSettlements),
                    )
                }
                if (version != refreshVersion) return@launch
                error = null
                if (!initialReceiptHandled && !initialReceiptId.isNullOrBlank()) {
                    val match = settlements.firstOrNull { it.id == initialReceiptId && it.status == "CONFIRMED" }
                    if (match != null) {
                        receiptSettlement = match
                        initialReceiptHandled = true
                    }
                }
            } catch (e: Exception) {
                if (detail == null) {
                    error = e.message ?: "Failed to load group"
                }
            } finally {
                loading = false
                refreshing = false
            }
        }
    }

    fun scheduleDebouncedRefresh() {
        if (!isOnline) return
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(250)
            loadAll()
        }
    }

    LaunchedEffect(groupId, focusNonce, isOnline) {
        loadAll()
    }

    // Pick up corrections made while the socket was suspended or the group was in the background.
    DisposableEffect(lifecycleOwner, groupId, isOnline) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                cacheStore.getGroupBundle(groupId)?.let { detail = it.detail }
                scheduleDebouncedRefresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(selectedTab) {
        if (selectedTab == GroupTab.SETTLEMENTS && !loading) scheduleDebouncedRefresh()
    }

    // Automatically open the exact expense detail when redirected from an expense push/notification
    LaunchedEffect(expenses, initialExpenseId, focusNonce) {
        if (!initialExpenseHandled && !initialExpenseId.isNullOrBlank()) {
            val match = expenses.firstOrNull { it.id == initialExpenseId }
            if (match != null) {
                selectedTab = GroupTab.EXPENSES
                selectedExpenseDetail = match
                initialExpenseHandled = true
            }
        }
    }

    // Automatically open the exact verified payment receipt when redirected from a settlement push/notification
    LaunchedEffect(settlements, initialReceiptId, focusNonce) {
        if (!initialReceiptHandled && !initialReceiptId.isNullOrBlank()) {
            val match = settlements.firstOrNull { it.id == initialReceiptId && it.status == "CONFIRMED" }
            if (match != null) {
                selectedTab = GroupTab.SETTLEMENTS
                receiptSettlement = match
                initialReceiptHandled = true
            }
        }
    }

    DisposableEffect(groupId, isOnline) {
        if (!isOnline) {
            wsState = WsConnectionState.RECONNECTING
            onDispose { debounceJob?.cancel() }
        } else {
            val ws = GroupWebSocketClient(
                api = api,
                scope = scope,
                groupId = groupId,
                onStateChange = { wsState = it },
                onEvent = { ev ->
                    if (ev.type == "NOTIFICATION") {
                        val obj = runCatching { ev.payload?.jsonObject }.getOrNull()
                        val nTitle = obj?.get("title")?.jsonPrimitive?.content
                        val nBody = obj?.get("body")?.jsonPrimitive?.content
                        if (!nTitle.isNullOrBlank()) {
                            if (HisaabPushManager.isViewingGroup(groupId)) {
                                LedgerSound.playInApp(
                                    context,
                                    obj["type"]?.jsonPrimitive?.content.orEmpty(),
                                    obj["id"]?.jsonPrimitive?.content,
                                )
                            }
                            showMessage(nTitle, nBody, ToastKind.INFO)
                        }
                    }
                    if (ev.type == "EXPENSE_DELETED") {
                        cacheStore.invalidateGroupBundle(groupId)
                        onRefreshNotifications()
                    }
                    if (ev.type == "GROUP_DELETED") {
                        cacheStore.removeGroup(groupId)
                        showMessage("Group deleted", "This group was deleted by the admin.", ToastKind.INFO)
                        onBack()
                        return@GroupWebSocketClient
                    }
                    if (ev.type != "CONNECTED" && ev.type != "PONG") {
                        scheduleDebouncedRefresh()
                    }
                },
            )
            ws.start()
            onDispose {
                debounceJob?.cancel()
                ws.close()
            }
        }
    }

    Scaffold(
        containerColor = hk.canvas,
        topBar = {
            Column {
            Surface(
                color = hk.cardAlt,
                shadowElevation = 1.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = onBack,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to Groups",
                            tint = hk.inkPrimary,
                            modifier = Modifier.size(HisaabSizes.iconNav),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Groups",
                            color = hk.inkPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }

                    val liveConnected = isOnline && wsState == WsConnectionState.CONNECTED
                    Surface(
                        color = if (liveConnected) hk.settledSoft else hk.brassSoft,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .border(
                                1.dp,
                                (if (liveConnected) hk.settled else hk.brass).copy(alpha = 0.35f),
                                RoundedCornerShape(999.dp),
                            ),
                    ) {
                        Text(
                            text = when {
                                !isOnline -> "● Offline"
                                wsState == WsConnectionState.CONNECTED -> "● Live Sync"
                                wsState == WsConnectionState.CONNECTING -> "Syncing..."
                                else -> "Reconnecting"
                            },
                            color = if (liveConnected) hk.settledText else hk.brassText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
            }
            OfflineModeBanner(isOnline = isOnline)
            }
        },
        floatingActionButton = {
            if (detail != null) {
                ExtendedFloatingActionButton(
                    onClick = {
                        if (requireOnline("add a new expense")) {
                            editingExpense = null
                            expenseDialogOpen = true
                        }
                    },
                    containerColor = if (isOnline) hk.crimson else hk.inkMuted,
                    contentColor = Color.White,
                    shape = RoundedCornerShape(16.dp),
                    icon = {
                        Icon(
                            if (isOnline) Icons.Rounded.Add else Icons.Rounded.WifiOff,
                            contentDescription = null,
                            modifier = Modifier.size(HisaabSizes.iconButton),
                        )
                    },
                    text = { Text("Add Expense", fontSize = 14.sp, fontWeight = FontWeight.Bold) },
                )
            }
        },
    ) { padding ->
        if (loading && detail == null && isOnline) {
            GroupDetailSkeleton(modifier = Modifier.padding(padding))
            return@Scaffold
        }

        val data = detail
        if (data == null) {
            Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (!isOnline) {
                    Icon(
                        Icons.Rounded.WifiOff,
                        contentDescription = null,
                        tint = hk.brassText,
                        modifier = Modifier.size(40.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Not cached for offline viewing yet",
                        color = hk.inkPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Open this group once while connected to save its expenses and balances offline.",
                        color = hk.inkSecondary,
                        fontSize = 13.sp,
                    )
                } else {
                    Text(error ?: "Group not found", color = hk.crimsonText, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(14.dp))
                Button(onClick = onBack, colors = ButtonDefaults.buttonColors(containerColor = hk.crimson)) {
                    Text("Back", color = Color.White)
                }
            }
            return@Scaffold
        }

        val group = data.group
        val currency = group.currencyCode
        val myMemberId = data.myMemberId
        val myRole = data.myRole
        val memberMap = remember(data.members) { data.members.associateBy { it.id } }
        val activeMembers = remember(data.members) { data.members.filter { it.status != "LEFT" } }
        val myBalance = memberMap[myMemberId]?.netBalance ?: 0L
        if (showBalance) {
            BalanceDialog(
                BalanceTarget(groupId, myMemberId, currency, myBalance), api, cacheStore,
                onRefresh = { loadAll() }, onDismiss = { showBalance = false },
            )
        }
        val coverUrl = api.resolveAssetUrl(group.coverUrl)

        val pendingSettlements = remember(settlements) {
            settlements.filter { it.status == "PENDING" }
        }
        val pendingForMe = remember(pendingSettlements, myMemberId, initialReceiptId) {
            pendingSettlements.filter { it.toMemberId == myMemberId }
                .sortedBy { if (it.id == initialReceiptId) 0 else 1 }
        }
        val myPendingOutgoingTotal = remember(pendingSettlements, myMemberId) {
            pendingSettlements.filter { it.fromMemberId == myMemberId }.sumOf { it.amount }
        }
        val myDebtFullyPending = myBalance < 0L && myPendingOutgoingTotal >= -myBalance
        val myRemainingDebt = if (myBalance < 0L) (-myBalance - myPendingOutgoingTotal).coerceAtLeast(0L) else 0L
        val allTransactionsSettled = remember(activeMembers, settlements) {
            activeMembers.all { it.netBalance == 0L } && settlements.none { it.status == "PENDING" }
        }

        val oneGoPlan = remember(data.members, preferredCollectorId) {
            DebtSimplifier.simplifyDebtsOneGo(
                data.members.map { MemberBalance(it.id, it.netBalance) },
                preferredCollectorId = preferredCollectorId,
            )
        }

        val displayedTransfers = remember(oneGoMode, oneGoPlan, data.simplifiedDebts) {
            if (oneGoMode) {
                oneGoPlan.transfers.map { DebtTransferDto(it.fromMemberId, it.toMemberId, it.amount) }
            } else {
                data.simplifiedDebts
            }
        }

        val topCreditorId = remember(activeMembers, myMemberId) {
            activeMembers.filter { it.id != myMemberId }.maxByOrNull { it.netBalance }?.id
        }
        val topDebtor = remember(activeMembers, myMemberId) {
            activeMembers.filter { it.id != myMemberId && it.netBalance < 0L }.minByOrNull { it.netBalance }
                ?: activeMembers.firstOrNull { it.id != myMemberId }
        }

        // Date filter window: last 3 months up to today (inclusive)
        val todayDate = remember { LocalDate.now() }
        val sevenDaysAgo = remember(todayDate) { todayDate.minusDays(6) }
        val thirtyDaysAgo = remember(todayDate) { todayDate.minusDays(29) }
        val threeMonthsAgo = remember(todayDate) { todayDate.minusMonths(3) }

        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = { loadAll(isPullRefresh = true) },
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
        // Precompute flat @Immutable UI models once (zero DecimalFormat, zero date exceptions, zero Map lookups on scroll)
        val expenseCards = remember(expenses, memberMap, myMemberId, myRole, currency, calendarSystem) {
            expenses.map { exp ->
                val cat = getExpenseCategoryUi(exp.category)
                val formattedDate = NepaliDateConverter.formatDate(exp.expenseDate, calendarSystem)
                val loggedDateTime = NepaliDateConverter.formatDateTime(exp.createdAt, calendarSystem)
                val firstPayer = exp.payers.firstOrNull()
                val firstPayerMember = firstPayer?.let { memberMap[it.memberId] }
                val primaryPayerName = buildString {
                    append(firstPayerMember?.displayName ?: "?")
                    if (firstPayer?.memberId == myMemberId) append(" (You)")
                }
                val extraPayersCount = (exp.payers.size - 1).coerceAtLeast(0)
                val primaryPayerAmount = firstPayer?.let { CurrencyFormatter.format(it.amountPaid, currency) } ?: ""
                val splitTypeLabel = when (exp.splitType.uppercase()) {
                    "EQUAL" -> "Equal"
                    "EXACT" -> "Exact"
                    "PERCENT" -> "Percent"
                    "SHARES" -> "Shares"
                    else -> exp.splitType
                }
                val maxShown = 3
                val splitSummary = buildString {
                    exp.splits.take(maxShown).forEachIndexed { idx, s ->
                        if (idx > 0) append("  ·  ")
                        val m = memberMap[s.memberId]
                        append(m?.displayName?.substringBefore(" ") ?: "?")
                        if (s.memberId == myMemberId) append(" (You)")
                        append(' ')
                        append(CurrencyFormatter.format(s.amountOwed, currency))
                    }
                    val rem = exp.splits.size - maxShown
                    if (rem > 0) {
                        append("  ·  +$rem more")
                    }
                }
                ExpenseCardUi(
                    expense = exp,
                    localDate = NepaliDateConverter.toLocalDate(exp.expenseDate),
                    category = cat,
                    formattedTotal = CurrencyFormatter.format(exp.totalAmount, currency),
                    formattedDate = formattedDate,
                    loggedDateTime = loggedDateTime,
                    primaryPayerName = primaryPayerName,
                    primaryPayerAvatarUrl = firstPayerMember?.avatarUrl,
                    primaryPayerAmount = primaryPayerAmount,
                    extraPayersCount = extraPayersCount,
                    splitCount = exp.splits.size,
                    splitTypeLabel = splitTypeLabel,
                    splitSummary = splitSummary,
                    canEdit = exp.createdByMemberId == myMemberId,
                    canDelete = exp.createdByMemberId == myMemberId || myRole == "ADMIN",
                )
            }
        }

        fun matchesDateFilter(date: LocalDate?): Boolean {
            if (dateFilterMode == TxDateFilterMode.ALL) return true
            if (date == null) return false
            return when (dateFilterMode) {
                TxDateFilterMode.ALL -> true
                TxDateFilterMode.TODAY -> date == todayDate
                TxDateFilterMode.DAYS_7 -> !date.isBefore(sevenDaysAgo) && !date.isAfter(todayDate)
                TxDateFilterMode.CUSTOM_RANGE -> {
                    val start = filterRangeStart ?: return true
                    val end = filterRangeEnd ?: start
                    !date.isBefore(start) && !date.isAfter(end)
                }
            }
        }

        val filteredExpenseCards = remember(expenseCards, dateFilterMode, expenseSortMode, filterRangeStart, filterRangeEnd, todayDate) {
            val base = if (dateFilterMode == TxDateFilterMode.ALL) {
                expenseCards
            } else {
                expenseCards.filter { matchesDateFilter(it.localDate) }
            }
            when (expenseSortMode) {
                ExpenseSortMode.LATEST -> base.sortedWith(
                    compareByDescending<ExpenseCardUi> { it.expense.expenseDate }
                        .thenByDescending { it.expense.createdAt }
                )
                ExpenseSortMode.OLDEST -> base.sortedWith(
                    compareBy<ExpenseCardUi> { it.expense.expenseDate }
                        .thenBy { it.expense.createdAt }
                )
                ExpenseSortMode.AMOUNT_DESC -> base.sortedWith(
                    compareByDescending<ExpenseCardUi> { it.expense.totalAmount }
                        .thenByDescending { it.expense.createdAt }
                )
                ExpenseSortMode.AMOUNT_ASC -> base.sortedWith(
                    compareBy<ExpenseCardUi> { it.expense.totalAmount }
                        .thenByDescending { it.expense.createdAt }
                )
                ExpenseSortMode.TITLE_ASC -> base.sortedWith(
                    compareBy<ExpenseCardUi> { it.expense.title.lowercase() }
                        .thenByDescending { it.expense.createdAt }
                )
                ExpenseSortMode.TITLE_DESC -> base.sortedWith(
                    compareByDescending<ExpenseCardUi> { it.expense.title.lowercase() }
                        .thenByDescending { it.expense.createdAt }
                )
            }
        }
        val filteredSettlements = remember(settlements, dateFilterMode, filterRangeStart, filterRangeEnd, todayDate) {
            if (dateFilterMode == TxDateFilterMode.ALL) settlements
            else settlements.filter { matchesDateFilter(NepaliDateConverter.toLocalDate(it.createdAt)) }
        }
        val activeFilterLabel = remember(dateFilterMode, filterRangeStart, filterRangeEnd, todayDate, calendarSystem) {
            when (dateFilterMode) {
                TxDateFilterMode.ALL -> null
                TxDateFilterMode.TODAY -> "Today (${NepaliDateConverter.formatLocalDate(todayDate, calendarSystem)})"
                TxDateFilterMode.DAYS_7 -> "Last 7 days"
                TxDateFilterMode.CUSTOM_RANGE -> {
                    val start = filterRangeStart
                    val end = filterRangeEnd ?: start
                    if (start == null) null
                    else if (end == null || start == end) {
                        NepaliDateConverter.formatLocalDate(start, calendarSystem)
                    } else {
                        "${NepaliDateConverter.formatLocalDate(start, calendarSystem)} – ${NepaliDateConverter.formatLocalDate(end, calendarSystem)}"
                    }
                }
            }
        }

        val listState = rememberLazyListState()

        // Progressive pagination windows so long groups render instantaneously and scroll at locked 60/120fps
        var visibleExpensesCount by remember(groupId) { mutableIntStateOf(15) }
        var visibleSettlementsCount by remember(groupId) { mutableIntStateOf(15) }
        var visibleActivityCount by remember(groupId) { mutableIntStateOf(20) }

        // Reset tab page windows cleanly when switching tabs or date filters
        LaunchedEffect(selectedTab, groupId, dateFilterMode, filterRangeStart, filterRangeEnd) {
            when (selectedTab) {
                GroupTab.EXPENSES -> if (visibleExpensesCount > 15) visibleExpensesCount = 15
                GroupTab.SETTLEMENTS -> if (visibleSettlementsCount > 15) visibleSettlementsCount = 15
                GroupTab.ACTIVITY -> if (visibleActivityCount > 20) visibleActivityCount = 20
                GroupTab.MEMBERS -> Unit
            }
        }

        val visibleExpenses = remember(filteredExpenseCards, visibleExpensesCount) {
            filteredExpenseCards.take(visibleExpensesCount)
        }
        val visibleSettlements = remember(filteredSettlements, visibleSettlementsCount) {
            filteredSettlements.take(visibleSettlementsCount)
        }
        val visibleActivities = remember(data.activityLogs, visibleActivityCount) {
            data.activityLogs.take(visibleActivityCount)
        }

        val hasMoreExpenses = filteredExpenseCards.size > visibleExpensesCount
        val hasMoreSettlements = filteredSettlements.size > visibleSettlementsCount
        val hasMoreActivity = data.activityLogs.size > visibleActivityCount
        val hasMoreActiveTab = when (selectedTab) {
            GroupTab.EXPENSES -> hasMoreExpenses
            GroupTab.SETTLEMENTS -> hasMoreSettlements
            GroupTab.ACTIVITY -> hasMoreActivity
            GroupTab.MEMBERS -> false
        }

        // Seamless prefetch-ahead pagination: appends next page before the user reaches the bottom (zero pause)
        val nearListEnd by remember(listState, hasMoreActiveTab) {
            derivedStateOf {
                if (!hasMoreActiveTab) return@derivedStateOf false
                val info = listState.layoutInfo
                val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 5
            }
        }

        LaunchedEffect(nearListEnd, selectedTab, visibleExpensesCount, visibleSettlementsCount, visibleActivityCount) {
            if (nearListEnd && hasMoreActiveTab) {
                when (selectedTab) {
                    GroupTab.EXPENSES -> visibleExpensesCount += 15
                    GroupTab.SETTLEMENTS -> visibleSettlementsCount += 15
                    GroupTab.ACTIVITY -> visibleActivityCount += 20
                    GroupTab.MEMBERS -> Unit
                }
            }
        }

        // Smoothly scroll directly to the targeted section when opened from a push/in-app notification
        LaunchedEffect(detail != null, initialTab, focusNonce, pendingForMe.isNotEmpty(), displayedTransfers.size, notificationDataLoaded, isOnline) {
            if (detail != null && !initialScrollHandled && !initialTab.isNullOrBlank()) {
                // Cached payments may predate the notification. Wait for the current list before
                // choosing the confirmation section or the already-handled fallback.
                if (initialTab == "pending" && isOnline && !notificationDataLoaded) return@LaunchedEffect
                delay(180L)
                val planIndex = if (pendingForMe.isNotEmpty()) 2 else 1
                val tabsIndex = planIndex + 1 + displayedTransfers.size
                val targetIndex = when (initialTab.lowercase()) {
                    "pending" -> if (pendingForMe.isNotEmpty()) 1 else tabsIndex
                    "plan" -> planIndex
                    "expenses", "members", "settlements", "activity" -> tabsIndex
                    else -> 0
                }
                if (targetIndex > 0) {
                    listState.scrollToItem(targetIndex)
                }
                initialScrollHandled = true
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Group Header Card with Clean Cover Photo Banner below top bar
            item(key = "group_header", contentType = "header") {
                Surface(
                    color = hk.card,
                    shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp),
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        if (!coverUrl.isNullOrBlank()) {
                            val coverReq = remember(coverUrl) {
                                ImageRequest.Builder(context)
                                    .data(coverUrl)
                                    .size(CoverImageCompressor.PRIMARY_WIDTH, CoverImageCompressor.PRIMARY_HEIGHT)
                                    .crossfade(false)
                                    .build()
                            }
                            var coverReady by remember(coverUrl) { mutableStateOf(false) }
                            var coverFailed by remember(coverUrl) { mutableStateOf(false) }
                            Box(contentAlignment = Alignment.Center) {
                            AsyncImage(
                                model = coverReq,
                                contentDescription = "${group.name} cover",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(CoverImageCompressor.COVER_ASPECT_RATIO)
                                    .background(hk.cardAlt),
                                onSuccess = { coverReady = true },
                                onError = { coverFailed = true },
                            )
                            if (!coverReady && !coverFailed) {
                                CircularProgressIndicator(Modifier.size(30.dp), color = hk.settledText, strokeWidth = 3.dp)
                            }
                            if (coverFailed) Text("Couldn’t load cover photo", color = hk.inkSecondary)
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .background(Brush.horizontalGradient(listOf(hk.crimsonDark, hk.crimson, hk.brass)))
                            )
                        }

                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(group.name, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, color = hk.inkPrimary)
                                    if (group.description.isNotBlank()) {
                                        Text(group.description, fontSize = 13.sp, color = hk.inkSecondary)
                                    }
                                }
                                IconButton(
                                    onClick = onOpenSettings,
                                    modifier = Modifier.size(HisaabSizes.touchTarget),
                                ) {
                                    Icon(
                                        Icons.Rounded.Settings,
                                        contentDescription = "Group settings",
                                        tint = hk.inkSecondary,
                                        modifier = Modifier.size(HisaabSizes.iconNav),
                                    )
                                }
                            }

                            // Clean spacious action buttons row (+ Add Expense lives in the bottom-right FAB)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        if (requireOnline("invite friends")) {
                                            inviteDialogOpen = true
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, hk.border),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = hk.cardAlt,
                                        contentColor = hk.inkPrimary,
                                    ),
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                ) {
                                    Icon(Icons.Rounded.PersonAdd, null, tint = hk.crimsonText, modifier = Modifier.size(HisaabSizes.iconButton))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Invite Friend", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = hk.inkPrimary)
                                }
                                if (myBalance < 0L) {
                                    if (myDebtFullyPending) {
                                        Surface(
                                            color = hk.brassSoft,
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, hk.brass.copy(alpha = 0.65f)),
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                horizontalArrangement = Arrangement.Center,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Schedule,
                                                    contentDescription = "Pending",
                                                    tint = hk.brassText,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    "Pending",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = hk.brassText,
                                                )
                                            }
                                        }
                                    } else {
                                        Button(
                                            onClick = {
                                                if (requireOnline("settle up")) {
                                                    settleOneGoFlag = false
                                                    settleDialogState = Triple(
                                                        myMemberId,
                                                        topCreditorId,
                                                        myRemainingDebt.takeIf { it > 0L } ?: -myBalance,
                                                    )
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = hk.settled, contentColor = Color.White),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.weight(1f),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                        ) {
                                            Text("Settle Up", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                } else if (myBalance > 0L && topDebtor != null) {
                                    Button(
                                        onClick = {
                                            if (requireOnline("mark a payment received")) {
                                                settleOneGoFlag = false
                                                val suggestedAmt = if (topDebtor.netBalance < 0L) {
                                                    kotlin.math.min(-topDebtor.netBalance, myBalance)
                                                } else null
                                                settleDialogState = Triple(topDebtor.id, myMemberId, suggestedAmt)
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = hk.settled, contentColor = Color.White),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                    ) {
                                        Text("Mark Received", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            HorizontalDivider(color = hk.border.copy(alpha = 0.5f))

                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    .clickable(onClickLabel = "Open Balance Sheet") { showBalance = true },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Balance Sheet", color = hk.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.width(5.dp))
                                Icon(Icons.Rounded.Info, null, tint = hk.inkSecondary, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    modifier = Modifier.weight(1f),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                                    text = when {
                                        myBalance == 0L -> "All settled up!"
                                        myBalance > 0L -> "You are owed ${CurrencyFormatter.format(myBalance, currency)}"
                                        else -> "You owe ${CurrencyFormatter.format(-myBalance, currency)}"
                                    },
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 15.sp,
                                    color = when {
                                        myBalance == 0L -> hk.inkMuted
                                        myBalance > 0L -> hk.settledText
                                        else -> hk.crimsonText
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // Pending Incoming Payment Confirmations
            if (pendingForMe.isNotEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 14.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(hk.brassSoft)
                            .border(1.dp, hk.brass, RoundedCornerShape(18.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            "Confirm Incoming Payments (${pendingForMe.size})",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp,
                            color = hk.brassText,
                        )
                        pendingForMe.forEach { s ->
                            val sender = memberMap[s.fromMemberId]
                            Surface(
                                color = hk.card,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        MemberAvatar(name = sender?.displayName ?: "?", avatarUrl = sender?.avatarUrl, size = 32.dp)
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                "${sender?.displayName ?: "Member"} paid you ${CurrencyFormatter.format(s.amount, currency)}",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = hk.inkPrimary,
                                            )
                                            Spacer(Modifier.height(3.dp))
                                            PaymentMethodBadge(s.paymentMethod)
                                        }
                                        val proofUrl = api.resolveAssetUrl(s.proofUrl)
                                        if (!proofUrl.isNullOrBlank()) {
                                            OutlinedButton(
                                                onClick = { viewingProofId = s.id },
                                                shape = RoundedCornerShape(10.dp),
                                                border = BorderStroke(1.dp, hk.border),
                                                colors = ButtonDefaults.outlinedButtonColors(
                                                    containerColor = hk.cardAlt,
                                                    contentColor = hk.inkPrimary,
                                                ),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Image,
                                                    contentDescription = "View proof",
                                                    tint = hk.settledText,
                                                    modifier = Modifier.size(15.dp),
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text("Proof", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                if (!requireOnline("confirm a payment")) return@Button
                                                scope.launch {
                                                    try {
                                                        val res = api.confirmSettlement(groupId, s.id)
                                                        receiptSettlement = s.copy(
                                                            status = "CONFIRMED",
                                                            confirmedAt = res.confirmedAt ?: s.createdAt,
                                                            confirmedByMemberId = res.confirmedByMemberId ?: myMemberId,
                                                        )
                                                        showMessage("Payment confirmed!", "Receipt generated and balances updated.")
                                                        loadAll()
                                                    } catch (e: Exception) {
                                                        showMessage("Could not confirm", e.message ?: "Please try again.", ToastKind.ERROR)
                                                    }
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = hk.settled, contentColor = Color.White),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Text("Confirm Received", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                if (!requireOnline("dispute a settlement")) return@OutlinedButton
                                                scope.launch {
                                                    try {
                                                        api.disputeSettlement(groupId, s.id)
                                                        showMessage("Settlement disputed", "The other member has been notified.", ToastKind.INFO)
                                                        loadAll()
                                                    } catch (e: Exception) {
                                                        showMessage("Could not dispute", e.message ?: "Please try again.", ToastKind.ERROR)
                                                    }
                                                }
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, hk.crimson.copy(alpha = 0.6f)),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                containerColor = hk.crimsonSoft,
                                                contentColor = hk.crimsonText,
                                            ),
                                        ) {
                                            Text("Dispute", color = hk.crimsonText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Simplified Settlement Plan Header (Transfers below are individual LazyColumn items for zero jank)
            item(key = "settlement_plan", contentType = "settlement_plan") {
                Column(
                    modifier = Modifier
                        .padding(horizontal = 14.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(hk.card)
                        .border(1.dp, hk.border, RoundedCornerShape(22.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "Simplified Settlement Plan",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp,
                                color = hk.inkPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "${displayedTransfers.size} ${if (displayedTransfers.size == 1) "transfer" else "transfers"}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = hk.settledText,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(hk.settledSoft)
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }

                        // Full-width segmented toggle with smooth animated selection
                        val smartBg by animateColorAsState(
                            targetValue = if (!oneGoMode) hk.crimson else Color.Transparent,
                            animationSpec = tween(220, easing = FastOutSlowInEasing),
                            label = "smartTabBg",
                        )
                        val smartFg by animateColorAsState(
                            targetValue = if (!oneGoMode) Color.White else hk.inkPrimary,
                            animationSpec = tween(220, easing = FastOutSlowInEasing),
                            label = "smartTabFg",
                        )
                        val oneGoBg by animateColorAsState(
                            targetValue = if (oneGoMode) hk.settled else Color.Transparent,
                            animationSpec = tween(220, easing = FastOutSlowInEasing),
                            label = "oneGoTabBg",
                        )
                        val oneGoFg by animateColorAsState(
                            targetValue = if (oneGoMode) Color.White else hk.inkPrimary,
                            animationSpec = tween(220, easing = FastOutSlowInEasing),
                            label = "oneGoTabFg",
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(hk.cardAlt)
                                .border(1.dp, hk.border.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(smartBg)
                                    .clickable { oneGoMode = false }
                                    .padding(vertical = 8.dp),
                            ) {
                                Text(
                                    "Smart Split",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = smartFg,
                                )
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(oneGoBg)
                                    .clickable { oneGoMode = true }
                                    .padding(vertical = 8.dp),
                            ) {
                                Text(
                                    "One-Go (1 Pay)",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = oneGoFg,
                                )
                            }
                        }
                    }

                    // One-Go Collector Selector (smoothly expands & collapses)
                    AnimatedVisibility(
                        visible = oneGoMode && displayedTransfers.isNotEmpty(),
                        enter = expandVertically(tween(220, easing = FastOutSlowInEasing)) + fadeIn(tween(180)),
                        exit = shrinkVertically(tween(180, easing = FastOutSlowInEasing)) + fadeOut(tween(140)),
                    ) {
                            var collectorMenuOpen by remember { mutableStateOf(false) }
                            var collectorAnchorWidthPx by remember { mutableIntStateOf(0) }
                            val collectorDensity = LocalDensity.current
                            val selectedCollector = oneGoPlan.collectorMemberId?.let { memberMap[it] }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(hk.brassSoft)
                                    .border(1.dp, hk.brass.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    "Single Receiver (One-Go Collector)",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 12.sp,
                                    color = hk.brassText,
                                )
                                Text(
                                    "Everyone who owes pays only this one person in full, with no split payments.",
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    color = hk.inkSecondary,
                                )
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .onGloballyPositioned { collectorAnchorWidthPx = it.size.width }
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(hk.card)
                                            .border(1.dp, hk.brass.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                                            .clickable { collectorMenuOpen = true }
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            MemberAvatar(
                                                name = selectedCollector?.displayName ?: "?",
                                                avatarUrl = selectedCollector?.avatarUrl,
                                                size = 26.dp,
                                                ringColor = hk.brass,
                                            )
                                            Text(
                                                text = buildString {
                                                    append(selectedCollector?.displayName ?: "Choose receiver")
                                                    if (selectedCollector?.id == myMemberId) append(" (You)")
                                                },
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = hk.inkPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Icon(
                                            if (collectorMenuOpen) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = "Choose collector",
                                            tint = hk.inkSecondary,
                                            modifier = Modifier.size(HisaabSizes.iconButton),
                                        )
                                    }
                                    val collectorMenuWidth = if (collectorAnchorWidthPx > 0) with(collectorDensity) { collectorAnchorWidthPx.toDp() } else 260.dp
                                    DropdownMenu(
                                        expanded = collectorMenuOpen,
                                        onDismissRequest = { collectorMenuOpen = false },
                                        containerColor = hk.card,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, hk.border),
                                        shadowElevation = 8.dp,
                                        offset = DpOffset(0.dp, 6.dp),
                                        modifier = Modifier
                                            .width(collectorMenuWidth)
                                            .heightIn(max = 260.dp),
                                    ) {
                                        activeMembers.forEach { m ->
                                            val isSelected = m.id == selectedCollector?.id
                                            DropdownMenuItem(
                                                modifier = Modifier.background(if (isSelected) hk.brassSoft.copy(alpha = 0.65f) else Color.Transparent),
                                                leadingIcon = {
                                                    MemberAvatar(
                                                        name = m.displayName,
                                                        avatarUrl = m.avatarUrl,
                                                        size = 26.dp,
                                                    )
                                                },
                                                text = {
                                                    Text(
                                                        text = if (m.id == myMemberId) "${m.displayName} (You)" else m.displayName,
                                                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                                        color = if (isSelected) hk.brassText else hk.inkPrimary,
                                                        fontSize = 13.sp,
                                                    )
                                                },
                                                trailingIcon = if (isSelected) {
                                                    { Icon(Icons.Rounded.Check, null, tint = hk.brassText, modifier = Modifier.size(HisaabSizes.iconButton)) }
                                                } else null,
                                                onClick = {
                                                    preferredCollectorId = m.id
                                                    collectorMenuOpen = false
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                    }

                    // Quick Settle All in One Go CTA if I owe money
                    if (myBalance < 0L && myDebtFullyPending) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(hk.brassSoft)
                                .border(1.dp, hk.brass.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Schedule,
                                contentDescription = "Pending confirmation",
                                tint = hk.brassText,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "Payment pending confirmation",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = hk.brassText,
                                )
                                Text(
                                    "Waiting for the receiver to accept your ${CurrencyFormatter.format(myPendingOutgoingTotal, currency)} payment.",
                                    fontSize = 11.sp,
                                    color = hk.inkSecondary,
                                )
                            }
                        }
                    } else if (oneGoMode && myBalance < 0L && topCreditorId != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(hk.settledSoft)
                                .border(1.dp, hk.settled.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "Clear ${CurrencyFormatter.format(myRemainingDebt.takeIf { it > 0L } ?: -myBalance, currency)} in 1 transfer",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = hk.settledText,
                                )
                                Text(
                                    "Pay one friend in one go instead of splitting payments.",
                                    fontSize = 11.sp,
                                    color = hk.inkSecondary,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    if (!requireOnline("settle in One-Go")) return@Button
                                    val target = if (oneGoPlan.collectorMemberId != null && oneGoPlan.collectorMemberId != myMemberId) {
                                        oneGoPlan.collectorMemberId
                                    } else topCreditorId
                                    settleOneGoFlag = true
                                    settleDialogState = Triple(
                                        myMemberId,
                                        target,
                                        myRemainingDebt.takeIf { it > 0L } ?: -myBalance,
                                    )
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = hk.settled, contentColor = Color.White),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text("One-Go", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }

                    if (displayedTransfers.isEmpty()) {
                        Text(
                            "Everyone in ${group.name} is completely settled up!",
                            color = hk.settledText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(hk.settledSoft)
                                .padding(14.dp),
                        )
                    }
                }
            }

            // Individual lazy transfer cards so scrolling across large settlement plans never drops frames
            if (displayedTransfers.isNotEmpty()) {
                items(
                    items = displayedTransfers,
                    key = { t -> "transfer_${t.fromMemberId}_${t.toMemberId}_${t.amount}_$oneGoMode" },
                    contentType = { "transfer_card" },
                ) { t ->
                    val fromM = memberMap[t.fromMemberId]
                    val toM = memberMap[t.toMemberId]
                    val isSender = t.fromMemberId == myMemberId
                    val isReceiver = t.toMemberId == myMemberId
                    val isAdminShadow = myRole == "ADMIN" && (fromM?.status == "SHADOW" || toM?.status == "SHADOW")
                    val pendingPairAmount = pendingSettlements
                        .filter { it.fromMemberId == t.fromMemberId && it.toMemberId == t.toMemberId }
                        .sumOf { it.amount }
                    val pendingFromTotal = pendingSettlements
                        .filter { it.fromMemberId == t.fromMemberId }
                        .sumOf { it.amount }
                    val fromDebtAbs = -(fromM?.netBalance ?: 0L).coerceAtMost(0L)
                    val isTransferPending = pendingPairAmount > 0L || (fromDebtAbs > 0L && pendingFromTotal >= fromDebtAbs)
                    TransferRowCard(
                        transfer = t,
                        fromMember = fromM,
                        toMember = toM,
                        currency = currency,
                        isReceiver = isReceiver,
                        canAct = isSender || isReceiver || isAdminShadow,
                        isPending = isTransferPending,
                        oneGoMode = oneGoMode,
                        onRemind = {
                            if (!requireOnline("send a reminder")) return@TransferRowCard
                            scope.launch {
                                try {
                                    api.nudgeMember(groupId, t.fromMemberId, t.amount)
                                    showMessage("Reminder sent!", "${fromM?.displayName ?: "Member"} has been notified.")
                                } catch (e: Exception) {
                                    showMessage("Cannot remind yet", e.message ?: "Please wait before reminding again.", ToastKind.ERROR)
                                }
                            }
                        },
                        onSettle = {
                            if (!requireOnline("record a settlement")) return@TransferRowCard
                            settleOneGoFlag = oneGoMode
                            settleDialogState = Triple(t.fromMemberId, t.toMemberId, t.amount)
                        },
                    )
                }
            }

            // Tab Bar
            item(key = "group_tabs", contentType = "tabs") {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 14.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(hk.card)
                        .border(1.dp, hk.border, RoundedCornerShape(14.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf(
                        GroupTab.EXPENSES to "Expenses (${expenses.size})",
                        GroupTab.MEMBERS to "Members (${activeMembers.size})",
                        GroupTab.SETTLEMENTS to "Settled (${settlements.size})",
                        GroupTab.ACTIVITY to "Activity",
                    ).forEach { (tab, label) ->
                        val active = selectedTab == tab
                        val tabBg by animateColorAsState(
                            targetValue = if (active) hk.crimson else Color.Transparent,
                            animationSpec = tween(220, easing = FastOutSlowInEasing),
                            label = "groupTabBg",
                        )
                        val tabFg by animateColorAsState(
                            targetValue = if (active) Color.White else hk.inkPrimary.copy(alpha = 0.8f),
                            animationSpec = tween(220, easing = FastOutSlowInEasing),
                            label = "groupTabFg",
                        )
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(tabBg)
                                .clickable { selectedTab = tab }
                                .padding(horizontal = 4.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = tabFg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // Transaction Date Filter Bar (last 3 months up to today — shown on Expenses & Settled tabs)
            if (selectedTab == GroupTab.EXPENSES || selectedTab == GroupTab.SETTLEMENTS) {
                item(key = "tx_date_filter", contentType = "filter") {
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 14.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(hk.card)
                            .border(1.dp, hk.border.copy(alpha = 0.8f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            listOf(
                                TxDateFilterMode.ALL to "All",
                                TxDateFilterMode.TODAY to "Today",
                                TxDateFilterMode.DAYS_7 to "7d",
                            ).forEach { (mode, label) ->
                                val active = dateFilterMode == mode
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (active) hk.crimson else hk.cardAlt)
                                        .border(
                                            1.dp,
                                            if (active) hk.crimson else hk.border.copy(alpha = 0.7f),
                                            RoundedCornerShape(10.dp),
                                        )
                                        .clickable {
                                            dateFilterMode = mode
                                            filterRangeStart = null
                                            filterRangeEnd = null
                                        }
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (active) Color.White else hk.inkPrimary,
                                        maxLines = 1,
                                    )
                                }
                            }

                            // Custom Range button (opens 3-month bounded BS/AD date range popup)
                            val customActive = dateFilterMode == TxDateFilterMode.CUSTOM_RANGE && filterRangeStart != null
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (customActive) hk.crimson else hk.cardAlt)
                                    .border(
                                        1.dp,
                                        if (customActive) hk.crimson else hk.border.copy(alpha = 0.7f),
                                        RoundedCornerShape(10.dp),
                                    )
                                    .clickable { filterDatePickerOpen = true }
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.DateRange,
                                    contentDescription = "Custom date range",
                                    tint = if (customActive) Color.White else hk.crimsonText,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "Custom Range",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (customActive) Color.White else hk.inkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        if (selectedTab == GroupTab.EXPENSES) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${filteredExpenseCards.size} ${if (filteredExpenseCards.size == 1) "expense" else "expenses"}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = hk.inkMuted,
                                )
                                Box {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(hk.cardAlt)
                                            .border(1.dp, hk.border.copy(alpha = 0.75f), RoundedCornerShape(10.dp))
                                            .clickable { sortMenuOpen = true }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Sort,
                                            contentDescription = "Sort expenses",
                                            tint = hk.crimsonText,
                                            modifier = Modifier.size(15.dp),
                                        )
                                        Text(
                                            text = expenseSortMode.label,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = hk.inkPrimary,
                                            maxLines = 1,
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = null,
                                            tint = hk.inkSecondary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }

                                    DropdownMenu(
                                        expanded = sortMenuOpen,
                                        onDismissRequest = { sortMenuOpen = false },
                                        containerColor = hk.card,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, hk.border),
                                        shadowElevation = 8.dp,
                                    ) {
                                        ExpenseSortMode.entries.forEach { mode ->
                                            val picked = expenseSortMode == mode
                                            DropdownMenuItem(
                                                modifier = Modifier.background(
                                                    if (picked) hk.crimsonSoft.copy(alpha = 0.55f) else Color.Transparent
                                                ),
                                                text = {
                                                    Text(
                                                        text = mode.label,
                                                        fontSize = 13.sp,
                                                        fontWeight = if (picked) FontWeight.ExtraBold else FontWeight.Medium,
                                                        color = if (picked) hk.crimsonText else hk.inkPrimary,
                                                    )
                                                },
                                                trailingIcon = if (picked) {
                                                    {
                                                        Icon(
                                                            Icons.Rounded.Check,
                                                            contentDescription = null,
                                                            tint = hk.crimsonText,
                                                            modifier = Modifier.size(16.dp),
                                                        )
                                                    }
                                                } else null,
                                                onClick = {
                                                    expenseSortMode = mode
                                                    sortMenuOpen = false
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (activeFilterLabel != null) {
                            val count = if (selectedTab == GroupTab.EXPENSES) filteredExpenseCards.size else filteredSettlements.size
                            val totalMinor = if (selectedTab == GroupTab.EXPENSES) {
                                filteredExpenseCards.sumOf { it.expense.totalAmount }
                            } else {
                                filteredSettlements.sumOf { it.amount }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "$activeFilterLabel · $count ${
                                            if (selectedTab == GroupTab.EXPENSES) {
                                                if (count == 1) "expense" else "expenses"
                                            } else {
                                                if (count == 1) "payment" else "payments"
                                            }
                                        }",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = hk.crimsonText,
                                    )
                                    Text(
                                        text = "Total: ${CurrencyFormatter.format(totalMinor, currency)}",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = hk.inkPrimary,
                                    )
                                }
                                Text(
                                    text = "Clear",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = hk.inkPrimary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(hk.cardAlt)
                                        .border(1.dp, hk.border, RoundedCornerShape(8.dp))
                                        .clickable {
                                            dateFilterMode = TxDateFilterMode.ALL
                                            filterRangeStart = null
                                            filterRangeEnd = null
                                        }
                                        .padding(horizontal = 9.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Tab Content (Progressive Windowed Lists + Skippable Flat Cards)
            when (selectedTab) {
                GroupTab.EXPENSES -> {
                    if (filteredExpenseCards.isEmpty()) {
                        item(key = "empty_expenses", contentType = "empty") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = if (activeFilterLabel != null) {
                                        "No expenses found for $activeFilterLabel."
                                    } else {
                                        "No expenses yet. Tap + Add Expense to log the first one!"
                                    },
                                    color = hk.inkMuted,
                                    fontSize = 13.sp,
                                )
                                if (selectedTab == GroupTab.EXPENSES) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${filteredExpenseCards.size} ${if (filteredExpenseCards.size == 1) "expense" else "expenses"}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = hk.inkMuted,
                                )
                                Box {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(hk.cardAlt)
                                            .border(1.dp, hk.border.copy(alpha = 0.75f), RoundedCornerShape(10.dp))
                                            .clickable { sortMenuOpen = true }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Sort,
                                            contentDescription = "Sort expenses",
                                            tint = hk.crimsonText,
                                            modifier = Modifier.size(15.dp),
                                        )
                                        Text(
                                            text = expenseSortMode.label,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = hk.inkPrimary,
                                            maxLines = 1,
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = null,
                                            tint = hk.inkSecondary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }

                                    DropdownMenu(
                                        expanded = sortMenuOpen,
                                        onDismissRequest = { sortMenuOpen = false },
                                        containerColor = hk.card,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, hk.border),
                                        shadowElevation = 8.dp,
                                    ) {
                                        ExpenseSortMode.entries.forEach { mode ->
                                            val picked = expenseSortMode == mode
                                            DropdownMenuItem(
                                                modifier = Modifier.background(
                                                    if (picked) hk.crimsonSoft.copy(alpha = 0.55f) else Color.Transparent
                                                ),
                                                text = {
                                                    Text(
                                                        text = mode.label,
                                                        fontSize = 13.sp,
                                                        fontWeight = if (picked) FontWeight.ExtraBold else FontWeight.Medium,
                                                        color = if (picked) hk.crimsonText else hk.inkPrimary,
                                                    )
                                                },
                                                trailingIcon = if (picked) {
                                                    {
                                                        Icon(
                                                            Icons.Rounded.Check,
                                                            contentDescription = null,
                                                            tint = hk.crimsonText,
                                                            modifier = Modifier.size(16.dp),
                                                        )
                                                    }
                                                } else null,
                                                onClick = {
                                                    expenseSortMode = mode
                                                    sortMenuOpen = false
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (activeFilterLabel != null) {
                                    Button(
                                        onClick = {
                                            dateFilterMode = TxDateFilterMode.ALL
                                            filterRangeStart = null
                                            filterRangeEnd = null
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = hk.crimson, contentColor = Color.White),
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        Text("Show All Expenses", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    } else {
                        items(visibleExpenses, key = { it.expense.id }, contentType = { "expense_card" }) { ui ->
                            ExpenseRowCard(
                                ui = ui,
                                onClick = { selectedExpenseDetail = ui.expense },
                                onEdit = {
                                    if (requireOnline("edit an expense")) {
                                        editingExpense = ui.expense
                                        expenseDialogOpen = true
                                    }
                                },
                                onDelete = {
                                    if (requireOnline("delete an expense")) {
                                        expenseToDelete = ui.expense
                                    }
                                },
                            )
                        }
                        if (hasMoreExpenses) {
                            item(key = "expenses_load_more", contentType = "load_more") {
                                LoadMoreShimmerCard(
                                    label = "Loading more expenses (${visibleExpenses.size} of ${filteredExpenseCards.size})...",
                                    modifier = Modifier
                                        .padding(horizontal = 14.dp)
                                        .clickable { visibleExpensesCount += 15 },
                                )
                            }
                        }
                    }
                }

                GroupTab.MEMBERS -> {
                    items(activeMembers, key = { it.id }, contentType = { "member_card" }) { m ->
                        MemberRowCard(
                            member = m,
                            myMemberId = myMemberId,
                            currency = currency,
                            onClick = { viewingMemberProfile = m },
                        )
                    }
                }

                GroupTab.SETTLEMENTS -> {
                    if (filteredSettlements.isEmpty()) {
                        item(key = "empty_settlements", contentType = "empty") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = if (activeFilterLabel != null) {
                                        "No settlements found for $activeFilterLabel."
                                    } else {
                                        "No settlements recorded yet."
                                    },
                                    color = hk.inkMuted,
                                    fontSize = 13.sp,
                                )
                                if (selectedTab == GroupTab.EXPENSES) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${filteredExpenseCards.size} ${if (filteredExpenseCards.size == 1) "expense" else "expenses"}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = hk.inkMuted,
                                )
                                Box {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(hk.cardAlt)
                                            .border(1.dp, hk.border.copy(alpha = 0.75f), RoundedCornerShape(10.dp))
                                            .clickable { sortMenuOpen = true }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Sort,
                                            contentDescription = "Sort expenses",
                                            tint = hk.crimsonText,
                                            modifier = Modifier.size(15.dp),
                                        )
                                        Text(
                                            text = expenseSortMode.label,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = hk.inkPrimary,
                                            maxLines = 1,
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = null,
                                            tint = hk.inkSecondary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }

                                    DropdownMenu(
                                        expanded = sortMenuOpen,
                                        onDismissRequest = { sortMenuOpen = false },
                                        containerColor = hk.card,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, hk.border),
                                        shadowElevation = 8.dp,
                                    ) {
                                        ExpenseSortMode.entries.forEach { mode ->
                                            val picked = expenseSortMode == mode
                                            DropdownMenuItem(
                                                modifier = Modifier.background(
                                                    if (picked) hk.crimsonSoft.copy(alpha = 0.55f) else Color.Transparent
                                                ),
                                                text = {
                                                    Text(
                                                        text = mode.label,
                                                        fontSize = 13.sp,
                                                        fontWeight = if (picked) FontWeight.ExtraBold else FontWeight.Medium,
                                                        color = if (picked) hk.crimsonText else hk.inkPrimary,
                                                    )
                                                },
                                                trailingIcon = if (picked) {
                                                    {
                                                        Icon(
                                                            Icons.Rounded.Check,
                                                            contentDescription = null,
                                                            tint = hk.crimsonText,
                                                            modifier = Modifier.size(16.dp),
                                                        )
                                                    }
                                                } else null,
                                                onClick = {
                                                    expenseSortMode = mode
                                                    sortMenuOpen = false
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (activeFilterLabel != null) {
                                    Button(
                                        onClick = {
                                            dateFilterMode = TxDateFilterMode.ALL
                                            filterRangeStart = null
                                            filterRangeEnd = null
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = hk.crimson, contentColor = Color.White),
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        Text("Show All Settlements", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    } else {
                        items(visibleSettlements, key = { it.id }, contentType = { "settlement_card" }) { s ->
                            SettlementRowCard(
                                settlement = s,
                                fromMember = memberMap[s.fromMemberId],
                                toMember = memberMap[s.toMemberId],
                                currency = currency,
                                calendarSystem = calendarSystem,
                                onOpenReceipt = { receiptSettlement = s },
                                onDispute = if (s.status != "DISPUTED" &&
                                    (s.fromMemberId == myMemberId || s.toMemberId == myMemberId || myRole == "ADMIN")
                                ) { { settlementToDispute = s } } else null,
                                onViewProof = api.resolveAssetUrl(s.proofUrl)?.let {
                                    { viewingProofId = s.id }
                                },
                            )
                        }
                        if (hasMoreSettlements) {
                            item(key = "settlements_load_more", contentType = "load_more") {
                                LoadMoreShimmerCard(
                                    label = "Loading more payments (${visibleSettlements.size} of ${filteredSettlements.size})...",
                                    modifier = Modifier
                                        .padding(horizontal = 14.dp)
                                        .clickable { visibleSettlementsCount += 12 },
                                )
                            }
                        }
                    }
                }

                GroupTab.ACTIVITY -> {
                    items(visibleActivities, key = { it.id }, contentType = { "activity_card" }) { log ->
                        ActivityRowCard(
                            log = log,
                            actor = log.actorMemberId?.let { memberMap[it] },
                            calendarSystem = calendarSystem,
                        )
                    }
                    if (hasMoreActivity) {
                        item(key = "activity_load_more", contentType = "load_more") {
                            LoadMoreShimmerCard(
                                label = "Loading earlier activity (${visibleActivities.size} of ${data.activityLogs.size})...",
                                modifier = Modifier
                                    .padding(horizontal = 14.dp)
                                    .clickable { visibleActivityCount += 15 },
                            )
                        }
                    }
                }
            }
        }
        }

        // Modals
        if (expenseDialogOpen) {
            AddEditExpenseDialog(
                api = api,
                groupId = groupId,
                currencyCode = currency,
                members = data.members,
                myMemberId = myMemberId,
                editingExpense = editingExpense,
                onDismiss = {
                    expenseDialogOpen = false
                    editingExpense = null
                },
                onSaved = { wasEdit ->
                    expenseDialogOpen = false
                    editingExpense = null
                    showMessage(if (wasEdit) "Expense updated!" else "Expense added!")
                    loadAll()
                },
            )
        }

        val settleReq = settleDialogState
        if (settleReq != null) {
            SettleUpDialog(
                api = api,
                cacheStore = cacheStore,
                groupId = groupId,
                currencyCode = currency,
                autoConfirm = group.autoConfirmSettlements,
                members = data.members,
                myMemberId = myMemberId,
                myRole = myRole,
                initialFromMemberId = settleReq.first,
                initialToMemberId = settleReq.second,
                initialAmountMinor = settleReq.third,
                oneGoMode = settleOneGoFlag,
                onDismiss = { settleDialogState = null },
                onSettled = { created ->
                    settleDialogState = null
                    if (created.status == "CONFIRMED") {
                        receiptSettlement = created
                        showMessage("Payment confirmed! Receipt generated.")
                    } else {
                        showMessage("Settlement recorded! Waiting for confirmation.")
                    }
                    loadAll()
                },
            )
        }

        if (inviteDialogOpen) {
            InviteDialog(
                api = api,
                groupId = groupId,
                groupName = group.name,
                initialInviteCode = data.invites.firstOrNull()?.code,
                onDismiss = { inviteDialogOpen = false },
                onChanged = { loadAll() },
            )
        }

        val toDelete = expenseToDelete
        if (toDelete != null) {
            AlertDialog(
                onDismissRequest = { if (!deletingExpense) expenseToDelete = null },
                containerColor = hk.card,
                title = { Text("Delete expense?", fontWeight = FontWeight.Bold, color = hk.inkPrimary) },
                text = {
                    Text(
                        "Delete \"${toDelete.title}\" (${CurrencyFormatter.format(toDelete.totalAmount, currency)})? " +
                            "This removes related settlements, including confirmed ones. Shared payments keep the " +
                            "amounts for other expenses. Balances will update. No money will be refunded.",
                        color = hk.inkSecondary,
                        fontSize = 13.sp,
                    )
                },
                confirmButton = {
                    Button(
                        enabled = !deletingExpense,
                        colors = ButtonDefaults.buttonColors(containerColor = hk.crimson, contentColor = Color.White),
                        onClick = {
                            if (deletingExpense) return@Button
                            deletingExpense = true
                            scope.launch {
                                try {
                                    val result = api.deleteExpense(groupId, toDelete.id)
                                    expenses = expenses.filterNot { it.id == toDelete.id }
                                    settlements = result.applyTo(settlements)
                                    cacheStore.invalidateGroupBundle(groupId)
                                    onRefreshNotifications()
                                    expenseToDelete = null
                                    showMessage("Expense deleted", "\"${toDelete.title}\" removed and balances updated.", ToastKind.INFO)
                                    loadAll()
                                } catch (e: Exception) {
                                    showMessage("Delete failed", e.message ?: "Please try again.", ToastKind.ERROR)
                                } finally {
                                    deletingExpense = false
                                }
                            }
                        },
                    ) { Text("Delete", fontWeight = FontWeight.Bold) }
                },
                dismissButton = {
                    TextButton(enabled = !deletingExpense, onClick = { expenseToDelete = null }) {
                        Text("Cancel", color = hk.inkSecondary, fontWeight = FontWeight.SemiBold)
                    }
                },
            )
        }

        val inspectedExpense = selectedExpenseDetail
        if (inspectedExpense != null) {
            val canEditSelected = inspectedExpense.createdByMemberId == myMemberId
            val canDeleteSelected = inspectedExpense.createdByMemberId == myMemberId || myRole == "ADMIN"
            ExpenseDetailDialog(
                expense = inspectedExpense,
                currencyCode = currency,
                memberMap = memberMap,
                myMemberId = myMemberId,
                canEdit = canEditSelected,
                canDelete = canDeleteSelected,
                onEdit = {
                    if (requireOnline("edit an expense")) {
                        selectedExpenseDetail = null
                        editingExpense = inspectedExpense
                        expenseDialogOpen = true
                    }
                },
                onDelete = {
                    if (requireOnline("delete an expense")) {
                        selectedExpenseDetail = null
                        expenseToDelete = inspectedExpense
                    }
                },
                onDismiss = { selectedExpenseDetail = null },
            )
        }

        if (filterDatePickerOpen) {
            CustomDateRangePickerDialog(
                initialStartDate = filterRangeStart ?: sevenDaysAgo,
                initialEndDate = filterRangeEnd ?: todayDate,
                minDate = threeMonthsAgo,
                maxDate = todayDate,
                calendarSystem = calendarSystem,
                onDismiss = { filterDatePickerOpen = false },
                onApply = { start, end ->
                    filterRangeStart = start
                    filterRangeEnd = end
                    dateFilterMode = TxDateFilterMode.CUSTOM_RANGE
                    filterDatePickerOpen = false
                },
            )
        }

        val receipt = receiptSettlement
        settlementToDispute?.let { payment ->
            AlertDialog(
                onDismissRequest = { if (!disputingSettlement) settlementToDispute = null },
                containerColor = hk.card,
                title = { Text("Report a dispute?", color = hk.inkPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    Text(
                        "Dispute this payment of ${CurrencyFormatter.format(payment.amount, currency)}? " +
                            "If confirmed, its effect on the balance will be reversed and the amount will be owed again. " +
                            "The other member will be notified. No money is moved.",
                        color = hk.inkSecondary,
                    )
                },
                confirmButton = {
                    Button(
                        enabled = !disputingSettlement,
                        colors = ButtonDefaults.buttonColors(containerColor = hk.crimson, contentColor = Color.White),
                        onClick = {
                            if (!requireOnline("dispute a settlement") || disputingSettlement) return@Button
                            disputingSettlement = true
                            scope.launch {
                                try {
                                    api.disputeSettlement(groupId, payment.id)
                                    settlements = settlements.map {
                                        if (it.id == payment.id) it.copy(status = "DISPUTED") else it
                                    }
                                    receiptSettlement = null
                                    cacheStore.invalidateGroupBundle(groupId)
                                    settlementToDispute = null
                                    onRefreshNotifications()
                                    loadAll()
                                    showMessage("Payment disputed", "Balances are updating and the other member will be notified.", ToastKind.INFO)
                                } catch (e: Exception) {
                                    showMessage("Could not dispute", e.message ?: "Please try again.", ToastKind.ERROR)
                                } finally {
                                    disputingSettlement = false
                                }
                            }
                        },
                    ) {
                        if (disputingSettlement) {
                            CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(if (disputingSettlement) "Reporting…" else "Report dispute")
                    }
                },
                dismissButton = {
                    TextButton(enabled = !disputingSettlement, onClick = { settlementToDispute = null }) {
                        Text("Cancel", color = hk.inkSecondary)
                    }
                },
            )
        }
        if (receipt != null) {
            PaymentReceiptDialog(
                api = api,
                myMemberId = myMemberId,
                settlement = receipt,
                groupName = group.name,
                currencyCode = currency,
                fromMember = memberMap[receipt.fromMemberId],
                toMember = memberMap[receipt.toMemberId],
                confirmedByMember = receipt.confirmedByMemberId?.let { memberMap[it] },
                onDismiss = { receiptSettlement = null },
            )
        }

        val activeProofUrl = viewingProofId?.let { id ->
            api.resolveAssetUrl(settlements.firstOrNull { it.id == id }?.proofUrl)
        }
        if (!activeProofUrl.isNullOrBlank()) {
            PaymentProofViewerDialog(
                proofUrl = activeProofUrl,
                myMemberId = myMemberId,
                onDismiss = { viewingProofId = null },
            )
        }

        val inspectedMember = viewingMemberProfile
        if (inspectedMember != null) {
            MemberProfileDialog(
                api = api,
                cacheStore = cacheStore,
                groupId = groupId,
                member = inspectedMember,
                myMemberId = myMemberId,
                currencyCode = currency,
                onDismiss = { viewingMemberProfile = null },
            )
        }
    }
}

@Composable
private fun TransferRowCard(
    transfer: DebtTransferDto,
    fromMember: GroupMemberDto?,
    toMember: GroupMemberDto?,
    currency: String,
    isReceiver: Boolean,
    canAct: Boolean,
    isPending: Boolean,
    oneGoMode: Boolean,
    onRemind: () -> Unit,
    onSettle: () -> Unit,
) {
    val hk = LocalHisaabColors.current
    Column(
        modifier = Modifier
            .padding(horizontal = 14.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(hk.card)
            .border(1.dp, hk.border.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MemberAvatar(name = fromMember?.displayName ?: "?", avatarUrl = fromMember?.avatarUrl, size = 28.dp)
                Text(
                    fromMember?.displayName ?: "?",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = hk.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = hk.brassText, modifier = Modifier.size(HisaabSizes.iconInline))
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MemberAvatar(name = toMember?.displayName ?: "?", avatarUrl = toMember?.avatarUrl, size = 28.dp, ringColor = hk.settled)
                Text(
                    toMember?.displayName ?: "?",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = hk.settledText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                CurrencyFormatter.format(transfer.amount, currency),
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp,
                color = hk.inkPrimary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (isPending) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(hk.brassSoft)
                            .border(1.dp, hk.brass.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Schedule,
                            contentDescription = "Pending",
                            tint = hk.brassText,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            "Pending",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = hk.brassText,
                        )
                    }
                } else {
                    if (isReceiver && fromMember?.userId != null) {
                        OutlinedButton(
                            onClick = onRemind,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, hk.border),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = hk.cardAlt,
                                contentColor = hk.inkPrimary,
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.NotificationsActive, null, tint = hk.crimsonText, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Remind", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = hk.inkPrimary)
                        }
                    }
                    if (canAct) {
                        Button(
                            onClick = onSettle,
                            colors = ButtonDefaults.buttonColors(containerColor = hk.settled, contentColor = Color.White),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                when {
                                    isReceiver -> "Mark Received"
                                    oneGoMode -> "Settle in 1 Go"
                                    else -> "Settle"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Immutable
private data class ExpenseCardUi(
    val expense: ExpenseDto,
    val localDate: LocalDate?,
    val category: ExpenseCategoryUi,
    val formattedTotal: String,
    val formattedDate: String,
    val loggedDateTime: String,
    val primaryPayerName: String,
    val primaryPayerAvatarUrl: String?,
    val primaryPayerAmount: String,
    val extraPayersCount: Int,
    val splitCount: Int,
    val splitTypeLabel: String,
    val splitSummary: String,
    val canEdit: Boolean,
    val canDelete: Boolean,
)

@Composable
private fun ExpenseRowCard(
    ui: ExpenseCardUi,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val hk = LocalHisaabColors.current
    val exp = ui.expense
    val cat = ui.category
    val catBg = lerp(cat.lightBg, cat.darkBg, hk.darkProgress)
    val catTint = lerp(cat.lightTint, cat.darkTint, hk.darkProgress)

    Column(
        modifier = Modifier
            .padding(horizontal = 14.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(hk.card)
            .border(1.dp, hk.border.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 1. Top Strip (mirrors SettlementRowCard: Category & Split pills on left, bold Amount on right)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(catBg)
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                ) {
                    Icon(
                        imageVector = cat.icon,
                        contentDescription = null,
                        tint = catTint,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = cat.label,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = catTint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = ui.splitTypeLabel,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = hk.brassText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(hk.brassSoft)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            Text(
                text = ui.formattedTotal,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 17.sp,
                color = hk.inkPrimary,
                maxLines = 1,
            )
        }

        // 2. Title & optional Notes (full width, clean hierarchy)
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = exp.title,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.5.sp,
                lineHeight = 20.sp,
                color = hk.inkPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (exp.notes.isNotBlank()) {
                Text(
                    text = exp.notes,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = hk.inkMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // 3. Structured Paid By & Shared Among rows (mirrors SettlementParty clarity)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MemberAvatar(
                    name = ui.primaryPayerName,
                    avatarUrl = ui.primaryPayerAvatarUrl,
                    size = 30.dp,
                    ringColor = hk.settled,
                )
                Text(
                    text = "Paid by",
                    color = hk.inkMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.widthIn(min = 46.dp),
                )
                Text(
                    text = if (ui.extraPayersCount > 0) {
                        "${ui.primaryPayerName} +${ui.extraPayersCount} more"
                    } else {
                        ui.primaryPayerName
                    },
                    color = hk.settledText,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(hk.cardAlt)
                    .border(1.dp, hk.border.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = "Shared among ${ui.splitCount}",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = hk.inkMuted,
                )
                Text(
                    text = ui.splitSummary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = hk.inkSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        HorizontalDivider(color = hk.border.copy(alpha = 0.55f))

        // 4. Footer (mirrors SettlementRowCard: Expense Date & Logged Time on left, Actions on right)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "Date: ${ui.formattedDate}",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = hk.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = hk.inkMuted,
                        modifier = Modifier.size(12.dp),
                    )
                    Text(
                        text = "Logged ${ui.loggedDateTime}",
                        fontSize = 11.sp,
                        color = hk.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (ui.canEdit || ui.canDelete) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (ui.canEdit) {
                        OutlinedButton(
                            onClick = onEdit,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, hk.border),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = hk.cardAlt,
                                contentColor = hk.settledText,
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(34.dp),
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit", modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Edit", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (ui.canDelete) {
                        OutlinedButton(
                            onClick = onDelete,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, hk.crimsonText.copy(alpha = 0.4f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = hk.crimsonSoft,
                                contentColor = hk.crimsonText,
                            ),
                            contentPadding = PaddingValues(0.dp),
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MemberRowCard(
    member: GroupMemberDto,
    myMemberId: String,
    currency: String,
    onClick: () -> Unit,
) {
    val hk = LocalHisaabColors.current
    val subtitle = remember(member.phoneNumber, member.email, member.inviteEmail) {
        member.phoneNumber?.takeIf { it.isNotBlank() }
            ?: member.email?.takeIf { it.isNotBlank() }
            ?: member.inviteEmail?.takeIf { it.isNotBlank() }
    }
    Row(
        modifier = Modifier
            .padding(horizontal = 14.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(hk.card)
            .border(1.dp, hk.border.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MemberAvatar(name = member.displayName, avatarUrl = member.avatarUrl, size = 40.dp)
        Column(Modifier.weight(1f)) {
            Text(
                text = buildString {
                    append(member.displayName)
                    if (member.id == myMemberId) append(" (You)")
                    if (member.role == "ADMIN") append(" • Admin")
                    if (member.status == "SHADOW") append(" • Guest")
                },
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = hk.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    fontSize = 11.5.sp,
                    color = hk.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = if (member.netBalance == 0L) "Settled" else CurrencyFormatter.format(member.netBalance, currency, showSign = true),
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 14.sp,
                color = when {
                    member.netBalance == 0L -> hk.inkMuted
                    member.netBalance > 0L -> hk.settledText
                    else -> hk.crimsonText
                },
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "View profile",
                tint = hk.inkMuted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SettlementParty(
    label: String,
    member: GroupMemberDto?,
    nameColor: Color,
    ringColor: Color,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val hk = LocalHisaabColors.current
    val name = member?.displayName?.takeIf { it.isNotBlank() } ?: "Former member"
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        MemberAvatar(name, member?.avatarUrl, size = 32.dp, ringColor = ringColor)
        Text(label, color = hk.inkMuted, fontSize = 12.sp, modifier = Modifier.widthIn(min = 34.dp))
        Text(name, color = nameColor, fontSize = 14.sp, lineHeight = 19.sp,
            fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        trailingContent?.invoke()
    }
}

@Composable
private fun SettlementRowCard(
    settlement: SettlementDto,
    fromMember: GroupMemberDto?,
    toMember: GroupMemberDto?,
    currency: String,
    calendarSystem: CalendarSystem,
    onOpenReceipt: () -> Unit,
    onViewProof: (() -> Unit)? = null,
    onDispute: (() -> Unit)? = null,
) {
    val hk = LocalHisaabColors.current
    val settledTime = remember(settlement.createdAt, calendarSystem) {
        NepaliDateConverter.formatDateTime(settlement.createdAt, calendarSystem)
    }
    val statusBg = when (settlement.status) {
        "CONFIRMED" -> hk.settledSoft
        "PENDING" -> hk.brassSoft
        else -> hk.crimsonSoft
    }
    val statusText = when (settlement.status) {
        "CONFIRMED" -> hk.settledText
        "PENDING" -> hk.brassText
        else -> hk.crimsonText
    }
    Column(
        modifier = Modifier
            .padding(horizontal = 14.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(hk.card)
            .border(1.dp, hk.border.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.weight(1f)) {
                Text(
                    settlement.status.lowercase().replaceFirstChar { it.uppercase() },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = statusText,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(statusBg)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            Text(
                CurrencyFormatter.format(settlement.amount, currency),
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 17.sp,
                color = hk.inkPrimary,
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SettlementParty("From", fromMember, hk.inkPrimary, hk.brass)
            SettlementParty("To", toMember, hk.settledText, hk.settled) {
                if (onDispute != null) {
                    OutlinedButton(
                        onClick = onDispute,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, hk.crimsonText.copy(alpha = 0.45f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = hk.crimsonSoft,
                            contentColor = hk.crimsonText,
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Icon(Icons.Rounded.Flag, null, modifier = Modifier.size(HisaabSizes.iconInline))
                        Spacer(Modifier.width(4.dp))
                        Text("Dispute", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
        HorizontalDivider(color = hk.border.copy(alpha = .55f))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PaymentMethodBadge(settlement.paymentMethod)
                Text(settledTime, fontSize = 11.sp, lineHeight = 15.sp, color = hk.inkMuted)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (onViewProof != null) {
                    OutlinedButton(
                        onClick = onViewProof,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, hk.border),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = hk.cardAlt,
                            contentColor = hk.inkPrimary,
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Image,
                            contentDescription = "Payment screenshot",
                            tint = hk.settledText,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Proof", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (settlement.status == "CONFIRMED") {
                    OutlinedButton(
                        onClick = onOpenReceipt,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, hk.settled.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = hk.settledSoft,
                            contentColor = hk.settledText,
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Icon(Icons.Rounded.Receipt, null, tint = hk.settledText, modifier = Modifier.size(HisaabSizes.iconInline))
                        Spacer(Modifier.width(4.dp))
                        Text("Receipt", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = hk.settledText)
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityRowCard(
    log: ActivityLogDto,
    actor: GroupMemberDto?,
    calendarSystem: CalendarSystem,
) {
    val hk = LocalHisaabColors.current
    val prefix = actor?.displayName?.takeIf { log.summary.startsWith(it) }
    val rest = if (prefix != null) log.summary.removePrefix(prefix) else log.summary
    val activityTime = remember(log.createdAt, calendarSystem) {
        NepaliDateConverter.formatDateTime(log.createdAt, calendarSystem)
    }
    Row(
        modifier = Modifier
            .padding(horizontal = 14.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(hk.card)
            .border(1.dp, hk.border.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        MemberAvatar(name = actor?.displayName ?: "?", avatarUrl = actor?.avatarUrl, size = 30.dp)
        Column(Modifier.weight(1f)) {
            Text(
                text = buildAnnotatedString {
                    if (prefix != null) {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = hk.inkPrimary)) {
                            append(prefix)
                        }
                    }
                    append(rest)
                },
                fontSize = 13.sp,
                color = hk.inkSecondary,
            )
            Text(
                activityTime,
                fontSize = 11.sp,
                color = hk.inkMuted,
            )
        }
    }
}
